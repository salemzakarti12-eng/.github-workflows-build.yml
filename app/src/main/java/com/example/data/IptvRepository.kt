package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.CategoryInfo
import com.example.model.IptvItem
import com.example.model.IptvSource
import com.example.model.IptvType
import com.example.model.ParentsGuideInfo
import com.example.model.ParentsGuideSeverity
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SeriesSeason
import com.example.model.SourceType
import com.example.parser.M3uParser
import com.example.parser.XtreamCodesClient
import com.example.parser.XtreamUrlDetector
import com.example.ui.locale.AppLanguageManager
import com.example.ui.player.EpgManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class CloudResumeEntry(
    val itemId: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

class IptvRepository(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences("hypnostream_prefs", Context.MODE_PRIVATE)
    private val xtreamClient = XtreamCodesClient()
    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val metadataHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val parentsGuideCache = ConcurrentHashMap<String, ParentsGuideInfo>()
    private val originCache = ConcurrentHashMap<String, String>()
    private val arabicTranslationCache = ConcurrentHashMap<String, String>()

    // Firebase Firestore Cloud Sync
    private val firestore: FirebaseFirestore? by lazy {
        try {
            FirebaseFirestore.getInstance()
        } catch (_: Exception) {
            null
        }
    }
    private var cloudSyncListener: ListenerRegistration? = null
    private var activeCloudAccountId: String? = null
    @Volatile
    private var isApplyingCloudUpdate: Boolean = false

    private val _sources = MutableStateFlow<List<IptvSource>>(emptyList())
    val sources: StateFlow<List<IptvSource>> = _sources.asStateFlow()

    private val _activeSource = MutableStateFlow<IptvSource?>(null)
    val activeSource: StateFlow<IptvSource?> = _activeSource.asStateFlow()

    private val _totalLiveCount = MutableStateFlow(0)
    val totalLiveCount: StateFlow<Int> = _totalLiveCount.asStateFlow()

    private val _totalMoviesCount = MutableStateFlow(0)
    val totalMoviesCount: StateFlow<Int> = _totalMoviesCount.asStateFlow()

    private val _totalSeriesCount = MutableStateFlow(0)
    val totalSeriesCount: StateFlow<Int> = _totalSeriesCount.asStateFlow()

    private val _liveCategories = MutableStateFlow<List<CategoryInfo>>(emptyList())
    val liveCategories: StateFlow<List<CategoryInfo>> = _liveCategories.asStateFlow()

    private val _movieCategories = MutableStateFlow<List<CategoryInfo>>(emptyList())
    val movieCategories: StateFlow<List<CategoryInfo>> = _movieCategories.asStateFlow()

    private val _seriesCategories = MutableStateFlow<List<CategoryInfo>>(emptyList())
    val seriesCategories: StateFlow<List<CategoryInfo>> = _seriesCategories.asStateFlow()

    private val liveStreamsByCategory = ConcurrentHashMap<String, MutableList<IptvItem>>()
    private val movieStreamsByCategory = ConcurrentHashMap<String, MutableList<IptvItem>>()
    private val seriesStreamsByCategory = ConcurrentHashMap<String, MutableList<IptvItem>>()

    private val allLiveList = ArrayList<IptvItem>()
    private val allMoviesList = ArrayList<IptvItem>()
    private val allSeriesList = ArrayList<IptvItem>()

    private val _displayedItems = MutableStateFlow<List<IptvItem>>(emptyList())
    val displayedItems: StateFlow<List<IptvItem>> = _displayedItems.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _recentlyWatched = MutableStateFlow<List<IptvItem>>(emptyList())
    val recentlyWatched: StateFlow<List<IptvItem>> = _recentlyWatched.asStateFlow()

    private val watchProgressCache = ConcurrentHashMap<String, CloudResumeEntry>()

    private val _isLoading = MutableStateFlow<Boolean>(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _appLanguage = MutableStateFlow(prefs.getString("app_language", "en") ?: "en")
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()

    private val isAr: Boolean
        get() = _appLanguage.value == "ar"

    private fun favKey(type: IptvType, itemId: String): String = "${type.name}::$itemId"

    private fun isItemFavorite(type: IptvType, itemId: String, favs: Set<String> = _favorites.value): Boolean {
        val scopedKey = favKey(type, itemId)
        if (favs.contains(scopedKey)) return true
        if (!itemId.contains("::") && favs.contains(itemId)) {
            val hasAnyScopedForType = favs.any { it.startsWith("${type.name}::") }
            return !hasAnyScopedForType
        }
        return false
    }

    fun setAppLanguage(lang: String) {
        val supportedCodes = AppLanguageManager.supportedLanguages.map { it.code }.toSet()
        val normalized = lang.lowercase().takeIf { it in supportedCodes } ?: "en"
        _appLanguage.value = normalized
        prefs.edit().putString("app_language", normalized).apply()
    }

    fun toggleAppLanguage() {
        val next = if (_appLanguage.value == "ar") "en" else "ar"
        setAppLanguage(next)
    }

    init {
        loadPersistedState()
    }

    // ==================== AUTOMATIC ARABIC TRANSLATION FOR PLOT ====================

    private fun containsArabicScript(text: String): Boolean {
        return text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' }
    }

    private fun translatePlotToArabicIfNeeded(rawPlot: String?): String? {
        if (rawPlot.isNullOrBlank()) return rawPlot
        if (!isAr) return rawPlot
        val trimmed = rawPlot.trim()
        if (containsArabicScript(trimmed)) return trimmed

        val cacheKey = sha256(trimmed).take(24)
        arabicTranslationCache[cacheKey]?.let { return it }
        prefs.getString("ar_plot_$cacheKey", null)?.takeIf { it.isNotBlank() }?.let { saved ->
            arabicTranslationCache[cacheKey] = saved
            return saved
        }

        return try {
            val encoded = URLEncoder.encode(trimmed.take(1500), "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=ar&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()

            metadataHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.startsWith("[")) {
                        val rootArr = JSONArray(body)
                        val sentencesArr = rootArr.optJSONArray(0)
                        if (sentencesArr != null) {
                            val sb = StringBuilder()
                            for (i in 0 until sentencesArr.length()) {
                                val part = sentencesArr.optJSONArray(i)?.optString(0).orEmpty()
                                sb.append(part)
                            }
                            val translated = sb.toString().trim()
                            if (translated.isNotBlank()) {
                                arabicTranslationCache[cacheKey] = translated
                                prefs.edit().putString("ar_plot_$cacheKey", translated).apply()
                                return translated
                            }
                        }
                    }
                }
            }
            trimmed
        } catch (_: Exception) {
            trimmed
        }
    }

    // ==================== EPISODE WATCH STATUS HELPER ====================

    private fun formatTimeMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val hrs = mins / 60L
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins % 60L, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    private fun computeEpisodeStatusTag(
        seriesTitle: String,
        episode: SeriesEpisode
    ): String? {
        val cleanSeries = seriesTitle
            .substringBefore(" - S")
            .substringBefore(" S0")
            .substringBefore(" S1")
            .substringBefore(" S2")
            .substringBefore(" - ")
            .trim()
            .lowercase(Locale.US)

        val directKey = "${IptvType.SERIES.name}::${episode.id}"
        val smartKey = "SMART_EP::$cleanSeries::S${episode.seasonNumber}E${episode.episodeNumber}"
        val progress = watchProgressCache[directKey] ?: watchProgressCache[smartKey]

        if (progress != null && progress.durationMs > 10_000L) {
            val ratio = progress.positionMs.toFloat() / progress.durationMs.toFloat()
            if (ratio >= 0.90f) {
                return "STATUS:WATCHED"
            } else if (progress.positionMs > 5_000L) {
                return "STATUS:RESUME|${formatTimeMs(progress.positionMs)}"
            }
        }

        val watchedSet = prefs.getStringSet("completed_episodes_set", emptySet()) ?: emptySet()
        if (watchedSet.contains(directKey) || watchedSet.contains(smartKey)) {
            return "STATUS:WATCHED"
        }

        // Check if user moved past this episode in the same series (e.g., watched S1E1 and moved to S1E2)
        val recentSeriesEntry = _recentlyWatched.value.firstOrNull { entry ->
            entry.type == IptvType.SERIES && (
                entry.streamUrl == episode.streamUrl ||
                entry.name.equals(seriesTitle, ignoreCase = true) ||
                (!entry.seriesTitle.isNullOrBlank() && entry.seriesTitle.equals(seriesTitle, ignoreCase = true))
            )
        }
        if (recentSeriesEntry != null) {
            if (recentSeriesEntry.streamUrl == episode.streamUrl && progress == null) {
                return "STATUS:WATCHED"
            }
            val lastS = recentSeriesEntry.seasonNumber ?: 0
            val lastE = recentSeriesEntry.episodeNumber ?: 0
            if (lastS > episode.seasonNumber || (lastS == episode.seasonNumber && lastE > episode.episodeNumber)) {
                return "STATUS:WATCHED"
            }
        }

        return null
    }

    // ==================== CLOUD SYNC ENGINE (FIRESTORE) ====================

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun computeCloudAccountId(source: IptvSource?): String? {
        if (source == null) return null
        val rawIdentity = when (source.type) {
            SourceType.XTREAM_CODES -> {
                val host = normalizeServerUrl(source.serverUrl)
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .lowercase()
                val user = source.username.trim().lowercase()
                if (host.isBlank() || user.isBlank()) return null
                "xtream|$host|$user"
            }
            SourceType.M3U_URL -> {
                val url = source.m3uUrl.trim().lowercase()
                if (url.isBlank()) return null
                "m3u|$url"
            }
            else -> return null
        }
        return "acc_${sha256(rawIdentity).take(32)}"
    }

    private fun attachCloudSyncForSource(source: IptvSource?) {
        val newAccountId = computeCloudAccountId(source)
        if (newAccountId == activeCloudAccountId && cloudSyncListener != null) return

        cloudSyncListener?.remove()
        cloudSyncListener = null
        activeCloudAccountId = newAccountId

        val db = firestore ?: return
        if (newAccountId == null) return

        val docRef = db.collection("hypnostream_users").document(newAccountId)

        cloudSyncListener = docRef.addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
            if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener

            repositoryScope.launch {
                try {
                    isApplyingCloudUpdate = true

                    @Suppress("UNCHECKED_CAST")
                    val cloudFavsList = snapshot.get("favorites") as? List<String>
                    if (cloudFavsList != null) {
                        val cloudFavSet = cloudFavsList.toSet()
                        if (cloudFavSet != _favorites.value) {
                            _favorites.value = cloudFavSet
                            prefs.edit().putStringSet("favorites", cloudFavSet).apply()
                            refreshDisplayedFavorites(cloudFavSet)
                        }
                    }

                    val cloudHistoryJson = snapshot.getString("watchHistoryJson")
                    if (!cloudHistoryJson.isNullOrBlank()) {
                        val parsedHistory = parseHistoryJson(cloudHistoryJson)
                        if (parsedHistory.isNotEmpty() && parsedHistory != _recentlyWatched.value) {
                            _recentlyWatched.value = parsedHistory
                            prefs.edit().putString("watch_history", cloudHistoryJson).apply()
                        }
                    }

                    val cloudProgressJson = snapshot.getString("playbackProgressJson")
                    if (!cloudProgressJson.isNullOrBlank()) {
                        val cloudMap = parseProgressJson(cloudProgressJson)
                        if (cloudMap.isNotEmpty()) {
                            var changed = false
                            for ((k, cloudInfo) in cloudMap) {
                                val localInfo = watchProgressCache[k]
                                if (localInfo == null || cloudInfo.updatedAt > localInfo.updatedAt) {
                                    watchProgressCache[k] = cloudInfo
                                    changed = true
                                }
                            }
                            if (changed) {
                                persistWatchProgressLocal()
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    isApplyingCloudUpdate = false
                }
            }
        }

        docRef.get().addOnSuccessListener { doc ->
            if (!doc.exists()) {
                pushFullStateToCloud()
            }
        }
    }

    private fun pushFullStateToCloud() {
        if (isApplyingCloudUpdate) return
        val db = firestore ?: return
        val accountId = activeCloudAccountId ?: return

        val payload = hashMapOf<String, Any>(
            "favorites" to _favorites.value.toList(),
            "watchHistoryJson" to serializeHistoryToJson(_recentlyWatched.value),
            "playbackProgressJson" to serializeProgressToJson(),
            "updatedAt" to System.currentTimeMillis()
        )
        db.collection("hypnostream_users")
            .document(accountId)
            .set(payload, SetOptions.merge())
    }

    private fun pushFavoritesToCloud(favs: Set<String>) {
        if (isApplyingCloudUpdate) return
        val db = firestore ?: return
        val accountId = activeCloudAccountId ?: return

        db.collection("hypnostream_users")
            .document(accountId)
            .set(
                mapOf(
                    "favorites" to favs.toList(),
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
    }

    private fun pushHistoryToCloud(historyList: List<IptvItem>) {
        if (isApplyingCloudUpdate) return
        val db = firestore ?: return
        val accountId = activeCloudAccountId ?: return

        db.collection("hypnostream_users")
            .document(accountId)
            .set(
                mapOf(
                    "watchHistoryJson" to serializeHistoryToJson(historyList),
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
    }

    private fun pushProgressToCloud() {
        if (isApplyingCloudUpdate) return
        val db = firestore ?: return
        val accountId = activeCloudAccountId ?: return

        db.collection("hypnostream_users")
            .document(accountId)
            .set(
                mapOf(
                    "playbackProgressJson" to serializeProgressToJson(),
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
    }

    private fun buildSmartEpisodeKey(item: IptvItem): String? {
        if (item.type != IptvType.SERIES) return null
        val baseTitle = (item.seriesTitle ?: item.name)
            .substringBefore(" - S")
            .substringBefore(" S0")
            .substringBefore(" S1")
            .substringBefore(" S2")
            .substringBefore(" - ")
            .trim()
            .lowercase(Locale.US)
        val s = item.seasonNumber ?: return null
        val e = item.episodeNumber ?: return null
        if (baseTitle.isBlank()) return null
        return "SMART_EP::$baseTitle::S${s}E${e}"
    }

    fun savePlaybackProgress(item: IptvItem, positionMs: Long, durationMs: Long) {
        if (item.type == IptvType.LIVE_TV || durationMs <= 10_000L) return

        val key = "${item.type.name}::${item.id}"
        val smartKey = buildSmartEpisodeKey(item)

        if (positionMs >= (durationMs * 0.90).toLong()) {
            watchProgressCache.remove(key)
            if (smartKey != null) watchProgressCache.remove(smartKey)

            val completed = (prefs.getStringSet("completed_episodes_set", emptySet()) ?: emptySet()).toMutableSet()
            completed.add(key)
            if (smartKey != null) completed.add(smartKey)
            prefs.edit().putStringSet("completed_episodes_set", completed).apply()
        } else if (positionMs > 5_000L) {
            val entry = CloudResumeEntry(
                itemId = item.id,
                title = item.name,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAt = System.currentTimeMillis()
            )
            watchProgressCache[key] = entry
            if (smartKey != null) {
                watchProgressCache[smartKey] = entry
            }
        } else {
            return
        }

        if (watchProgressCache.size > 200) {
            var oldestKey: String? = null
            var oldestTime = Long.MAX_VALUE
            for ((entryKey, entryVal) in watchProgressCache) {
                if (entryVal.updatedAt < oldestTime) {
                    oldestTime = entryVal.updatedAt
                    oldestKey = entryKey
                }
            }
            if (oldestKey != null) watchProgressCache.remove(oldestKey)
        }

        persistWatchProgressLocal()
        pushProgressToCloud()
    }

    fun getPlaybackProgress(item: IptvItem): CloudResumeEntry? {
        val key = "${item.type.name}::${item.id}"
        watchProgressCache[key]?.let { return it }
        val smartKey = buildSmartEpisodeKey(item)
        if (smartKey != null) {
            return watchProgressCache[smartKey]
        }
        return null
    }

    private fun loadPersistedWatchProgress() {
        val raw = prefs.getString("watch_progress_map", null) ?: return
        watchProgressCache.clear()
        watchProgressCache.putAll(parseProgressJson(raw))
    }

    private fun persistWatchProgressLocal() {
        prefs.edit().putString("watch_progress_map", serializeProgressToJson()).apply()
    }

    private fun serializeProgressToJson(): String {
        val root = JSONObject()
        for ((key, info) in watchProgressCache) {
            root.put(
                key,
                JSONObject().apply {
                    put("itemId", info.itemId)
                    put("title", info.title)
                    put("positionMs", info.positionMs)
                    put("durationMs", info.durationMs)
                    put("updatedAt", info.updatedAt)
                }
            )
        }
        return root.toString()
    }

    private fun parseProgressJson(jsonStr: String): Map<String, CloudResumeEntry> {
        return try {
            val root = JSONObject(jsonStr)
            val result = mutableMapOf<String, CloudResumeEntry>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                result[key] = CloudResumeEntry(
                    itemId = obj.optString("itemId", key),
                    title = obj.optString("title", ""),
                    positionMs = obj.optLong("positionMs", 0L),
                    durationMs = obj.optLong("durationMs", 0L),
                    updatedAt = obj.optLong("updatedAt", 0L)
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun refreshDisplayedFavorites(favs: Set<String>) {
        _displayedItems.value = _displayedItems.value.map {
            val isFav = isItemFavorite(it.type, it.id, favs)
            if (it.isFavorite != isFav) it.copy(isFavorite = isFav) else it
        }
    }

    // ==================== END CLOUD SYNC ENGINE ====================

    // ==================== UNIVERSAL ORIGIN & GLOBAL PARENTS GUIDE ENGINE ====================

    private fun resolveOriginTag(vararg hints: String?): String? {
        val combined = hints.filterNotNull().joinToString(" ").lowercase(Locale.US)
        if (combined.isBlank()) return null

        return when {
            combined.contains("korea") || combined.contains("korean") || combined.contains("k-drama") ||
                combined.contains("kdrama") || combined.contains("كوري") -> "KR"

            combined.contains("india") || combined.contains("indian") || combined.contains("bollywood") ||
                combined.contains("hindi") || combined.contains("tamil") || combined.contains("telugu") ||
                combined.contains("هندي") -> "IN"

            combined.contains("spain") || combined.contains("spanish") || combined.contains("español") ||
                combined.contains("latino") || combined.contains("إسباني") || combined.contains("اسباني") -> "ES"

            combined.contains("japan") || combined.contains("japanese") || combined.contains("anime") ||
                combined.contains("ياباني") || combined.contains("انمي") || combined.contains("أنمي") -> "JP"

            combined.contains("united kingdom") || combined.contains("british") || combined.contains("england") ||
                Regex("""\b(?:uk|gb|bbc|itv)\b""").containsMatchIn(combined) ||
                combined.contains("بريطاني") -> "GB"

            combined.contains("turkey") || combined.contains("turkish") || combined.contains("تركي") -> "TR"

            combined.contains("ethiopia") || combined.contains("ethiopian") || combined.contains("amharic") ||
                combined.contains("إثيوبي") || combined.contains("اثيوبي") || combined.contains("حبشي") -> "ET"

            combined.contains("arabic") || combined.contains("egypt") || combined.contains("saudi") ||
                combined.contains("lebanon") || combined.contains("syria") || combined.contains("gulf") ||
                combined.contains("morocco") || combined.contains("tunisia") || combined.contains("algeria") ||
                combined.contains("kuwait") || combined.contains("jordan") || combined.contains("iraq") ||
                combined.contains("عربي") || combined.contains("مصري") || combined.contains("خليجي") ||
                combined.contains("سوري") || combined.contains("سعودي") || combined.contains("مغربي") -> "AR"

            combined.contains("china") || combined.contains("chinese") || combined.contains("mandarin") ||
                combined.contains("cantonese") || combined.contains("hong kong") || combined.contains("taiwan") ||
                combined.contains("صيني") -> "CN"

            combined.contains("france") || combined.contains("french") || combined.contains("فرنسي") -> "FR"
            combined.contains("germany") || combined.contains("german") || combined.contains("ألماني") -> "DE"
            combined.contains("italy") || combined.contains("italian") || combined.contains("إيطالي") -> "IT"
            combined.contains("mexico") || combined.contains("mexican") || combined.contains("مكسيكي") -> "MX"
            combined.contains("russia") || combined.contains("russian") || combined.contains("روسي") -> "RU"
            combined.contains("thailand") || combined.contains("thai") || combined.contains("تايلاندي") -> "TH"
            combined.contains("pakistan") || combined.contains("pakistani") || combined.contains("urdu") ||
                combined.contains("باكستاني") -> "PK"
            combined.contains("iran") || combined.contains("iranian") || combined.contains("persian") ||
                combined.contains("إيراني") || combined.contains("ايراني") -> "IR"
            combined.contains("brazil") || combined.contains("brazilian") || combined.contains("portuguese") ||
                combined.contains("برازيلي") -> "BR"
            combined.contains("canada") || combined.contains("canadian") || combined.contains("كندي") -> "CA"
            combined.contains("australia") || combined.contains("australian") || combined.contains("أسترالي") -> "AU"

            combined.contains("united states") || combined.contains("american") ||
                Regex("""\b(?:us|usa)\b""").containsMatchIn(combined) ||
                combined.contains("أمريكي") || combined.contains("امريكي") -> "US"

            else -> null
        }
    }

    private fun attachOriginToGenre(cleanGenre: String?, originTag: String?): String? {
        val g = cleanGenre.orEmpty().trim()
        return if (!originTag.isNullOrBlank()) {
            "ORIGIN:$originTag|$g"
        } else {
            g.ifBlank { null }
        }
    }

    private fun extractCleanTitleAndYear(rawTitle: String, fallbackYear: String? = null): Pair<String, String?> {
        val yearRegex = Regex("""[\[\(\-–—]?\s*(19\d{2}|20\d{2})\s*[\]\)]?""")
        val extractedYear = fallbackYear?.take(4)?.takeIf { it.length == 4 }
            ?: yearRegex.find(rawTitle)?.groupValues?.getOrNull(1)

        var cleaned = rawTitle
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""\((?:19|20)\d{2}\)"""), " ")
            .replace(Regex("""[\-–—]\s*(?:19|20)\d{2}\b"""), " ")
            .replace(Regex("""\b(?:4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H265|H264|Multi-Sub|Dubbed|Subbed|Arabic|English)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('-', '–', '—', '|', ':')
            .trim()

        if (cleaned.isBlank()) cleaned = rawTitle.trim()
        return cleaned to extractedYear
    }

    private fun toCommonSenseSlug(title: String): String {
        return title
            .lowercase(Locale.US)
            .replace("&", "and")
            .replace("'", "")
            .replace("’", "")
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')
    }

    private fun scoreToSeverity(score: Int): ParentsGuideSeverity {
        return when {
            score <= 0 -> ParentsGuideSeverity.NONE
            score in 1..2 -> ParentsGuideSeverity.MILD
            score == 3 -> ParentsGuideSeverity.MODERATE
            score >= 4 -> ParentsGuideSeverity.SEVERE
            else -> ParentsGuideSeverity.UNKNOWN
        }
    }

    private fun parseCommonSenseHtml(html: String, fallbackCert: String?): ParentsGuideInfo? {
        if (html.isBlank()) return null

        val isReviewPage = html.contains("content-grid", ignoreCase = true) ||
            html.contains("Violence &amp; Scariness", ignoreCase = true) ||
            html.contains("Violence & Scariness", ignoreCase = true) ||
            html.contains("Drinking, Drugs &amp; Smoking", ignoreCase = true) ||
            html.contains("Drinking, Drugs & Smoking", ignoreCase = true) ||
            html.contains("Sex, Romance &amp; Nudity", ignoreCase = true) ||
            html.contains("Sex, Romance & Nudity", ignoreCase = true)

        if (!isReviewPage) return null

        var ageRating = fallbackCert?.takeIf { it.isNotBlank() }
        if (ageRating.isNullOrBlank()) {
            val ageRegex = Regex("""(?:rating--age|csm-green-age|age\s+)(\d{1,2}\+)""", RegexOption.IGNORE_CASE)
            ageRating = ageRegex.find(html)?.groupValues?.getOrNull(1)
        }

        val normalizedHtml = html
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&#39;", "'")

        fun findCategoryScore(keywords: List<String>): ParentsGuideSeverity {
            for (kw in keywords) {
                val escapedKw = Regex.escape(kw)
                val patterns = listOf(
                    Regex(""""$escapedKw"[^\}]{0,400}"(?:rating|score|value)"\s*:\s*(\d)""", RegexOption.IGNORE_CASE),
                    Regex("""$escapedKw[\s\S]{0,900}?(?:rating-|out of 5[^>]*>|score[^>]*>|data-rating=["']?)(\d)""", RegexOption.IGNORE_CASE),
                    Regex("""(?:rating-|data-rating=["']?)(\d)[\s\S]{0,500}?$escapedKw""", RegexOption.IGNORE_CASE)
                )
                for (regex in patterns) {
                    val m = regex.find(normalizedHtml)
                    val score = m?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (score != null && score in 0..5) {
                        return scoreToSeverity(score)
                    }
                }
            }
            return ParentsGuideSeverity.NONE
        }

        val sex = findCategoryScore(listOf("Sex, Romance & Nudity", "Sex & Nudity", "Sex"))
        val violence = findCategoryScore(listOf("Violence & Scariness", "Violence & Gore", "Violence"))
        val profanity = findCategoryScore(listOf("Language", "Profanity"))
        val alcohol = findCategoryScore(listOf("Drinking, Drugs & Smoking", "Alcohol, Drugs & Smoking", "Substance"))
        val frightening = findCategoryScore(listOf("Scariness", "Frightening", "Violence & Scariness"))

        return ParentsGuideInfo(
            ageRating = ageRating,
            sexAndNudity = sex,
            violenceAndGore = violence,
            profanity = profanity,
            alcoholDrugsSmoking = alcohol,
            frighteningScenes = frightening
        )
    }

    private fun fetchFromCommonSenseMedia(
        cleanTitle: String,
        year: String?,
        isSeries: Boolean,
        fallbackCert: String?
    ): ParentsGuideInfo? {
        val baseSlug = toCommonSenseSlug(cleanTitle)
        if (baseSlug.isBlank()) return null

        val noArticleSlug = baseSlug.removePrefix("the-").removePrefix("a-").removePrefix("an-")
        val section = if (isSeries) "tv-reviews" else "movie-reviews"

        val candidateUrls = buildList {
            add("https://www.commonsensemedia.org/$section/$baseSlug")
            if (noArticleSlug != baseSlug && noArticleSlug.isNotBlank()) {
                add("https://www.commonsensemedia.org/$section/$noArticleSlug")
            }
            if (!year.isNullOrBlank()) {
                add("https://www.commonsensemedia.org/$section/$baseSlug-$year")
                if (noArticleSlug != baseSlug && noArticleSlug.isNotBlank()) {
                    add("https://www.commonsensemedia.org/$section/$noArticleSlug-$year")
                }
            }
            if (cleanTitle.contains(":")) {
                val mainPartSlug = toCommonSenseSlug(cleanTitle.substringBefore(":"))
                val subPartSlug = toCommonSenseSlug(cleanTitle.substringAfter(":"))
                if (mainPartSlug.isNotBlank()) add("https://www.commonsensemedia.org/$section/$mainPartSlug")
                if (subPartSlug.isNotBlank()) add("https://www.commonsensemedia.org/$section/$subPartSlug")
            }
        }.distinct()

        for (url in candidateUrls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()

                metadataHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val parsed = parseCommonSenseHtml(html, fallbackCert)
                        if (parsed != null) return parsed
                    }
                }
            } catch (_: Exception) {}
        }

        try {
            val encodedSearch = URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20")
            val searchUrl = "https://www.commonsensemedia.org/search/$encodedSearch"
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                .header("Accept", "text/html")
                .build()

            var foundReviewPath: String? = null
            metadataHttpClient.newCall(searchReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val searchHtml = resp.body?.string().orEmpty()
                    val linkRegex = Regex("""href="(/(?:movie-reviews|tv-reviews)/[a-z0-9-]+)"""", RegexOption.IGNORE_CASE)
                    foundReviewPath = linkRegex.find(searchHtml)?.groupValues?.getOrNull(1)
                }
            }

            if (!foundReviewPath.isNullOrBlank()) {
                val reviewReq = Request.Builder()
                    .url("https://www.commonsensemedia.org$foundReviewPath")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                    .header("Accept", "text/html")
                    .build()

                metadataHttpClient.newCall(reviewReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val parsed = parseCommonSenseHtml(html, fallbackCert)
                        if (parsed != null) return parsed
                    }
                }
            }
        } catch (_: Exception) {}

        return null
    }

    private fun fetchGlobalRatingFromAppleAndWikidata(
        cleanTitle: String,
        isSeries: Boolean
    ): Pair<String?, String?> {
        var foundRating: String? = null
        var foundOrigin: String? = null

        try {
            val encoded = URLEncoder.encode(cleanTitle, "UTF-8")
            val mediaType = if (isSeries) "tvShow" else "movie"
            val url = "https://itunes.apple.com/search?term=$encoded&media=$mediaType&limit=3"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            metadataHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        val root = JSONObject(body)
                        val results = root.optJSONArray("results")
                        if (results != null && results.length() > 0) {
                            val first = results.optJSONObject(0)
                            val advisory = first?.optString("contentAdvisoryRating", "")?.takeIf { it.isNotBlank() }
                            val country = first?.optString("country", "")?.takeIf { it.isNotBlank() }
                            if (advisory != null) {
                                foundRating = advisory
                            }
                            if (country != null) {
                                foundOrigin = country
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        if (foundOrigin.isNullOrBlank()) {
            try {
                val encoded = URLEncoder.encode(cleanTitle, "UTF-8")
                val wikiUrl = "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$encoded&language=en&format=json&limit=3"
                val req = Request.Builder()
                    .url(wikiUrl)
                    .header("User-Agent", "HypnoStreamIPTV/1.0")
                    .build()

                metadataHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val arr = JSONObject(body).optJSONArray("search")
                        if (arr != null && arr.length() > 0) {
                            for (i in 0 until arr.length()) {
                                val desc = arr.optJSONObject(i)?.optString("description", "").orEmpty()
                                if (desc.contains("film", true) || desc.contains("series", true) ||
                                    desc.contains("drama", true) || desc.contains("television", true)
                                ) {
                                    foundOrigin = desc
                                    break
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        return foundRating to foundOrigin
    }

    private fun analyzeGlobalContentAndStory(
        cleanTitle: String,
        isSeries: Boolean,
        genre: String?,
        plot: String?,
        fallbackCert: String?
    ): Pair<ParentsGuideInfo?, String?> {
        val (globalApiRating, globalOriginHint) = fetchGlobalRatingFromAppleAndWikidata(cleanTitle, isSeries)

        var detectedRating = fallbackCert?.takeIf { it.isNotBlank() } ?: globalApiRating
        var detectedGenres = genre.orEmpty()
        var tvMazeOriginRaw: String? = globalOriginHint

        if (isSeries) {
            try {
                val encoded = URLEncoder.encode(cleanTitle, "UTF-8")
                val url = "https://api.tvmaze.com/singlesearch/shows?q=$encoded"
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()

                metadataHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val obj = JSONObject(body)
                            val lang = obj.optString("language", "")
                            val netCountry = obj.optJSONObject("network")
                                ?.optJSONObject("country")
                                ?.optString("name", "")
                                .orEmpty()
                            val webCountry = obj.optJSONObject("webChannel")
                                ?.optJSONObject("country")
                                ?.optString("name", "")
                                .orEmpty()
                            val combinedTvMazeOrigin = listOf(netCountry, webCountry, lang, globalOriginHint.orEmpty())
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                            if (combinedTvMazeOrigin.isNotBlank()) {
                                tvMazeOriginRaw = combinedTvMazeOrigin
                            }

                            val genresArr = obj.optJSONArray("genres")
                            if (genresArr != null && genresArr.length() > 0) {
                                val list = mutableListOf<String>()
                                for (i in 0 until genresArr.length()) {
                                    list.add(genresArr.optString(i))
                                }
                                detectedGenres = if (detectedGenres.isBlank()) {
                                    list.joinToString(", ")
                                } else {
                                    "$detectedGenres, ${list.joinToString(", ")}"
                                }
                            }
                            if (detectedRating.isNullOrBlank()) {
                                val typeStr = obj.optString("type", "")
                                if (typeStr.equals("Animation", ignoreCase = true) && detectedGenres.contains("Children", true)) {
                                    detectedRating = "TV-G"
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        val gLower = detectedGenres.lowercase(Locale.US)
        val pLower = plot.orEmpty().lowercase(Locale.US)
        val fullContext = "$gLower $pLower"
        val cUpper = detectedRating?.uppercase(Locale.US).orEmpty()

        val hasHeavyViolence = listOf(
            "murder", "kill", "assassin", "cartel", "mafia", "gang", "blood", "gore", "torture", "war", "massacre", "serial killer",
            "قتل", "جريمة", "عصابة", "مافيا", "دم", "دماء", "تعذيب", "حرب", "انتقام", "سفاح", "إرهاب", "مخدرات"
        ).any { fullContext.contains(it) }

        val hasHorrorOrScary = listOf(
            "horror", "slasher", "ghost", "demon", "haunted", "zombie", "curse", "supernatural", "thriller",
            "رعب", "شبح", "أشباح", "جن", "لعنة", "مسكون", "مخيف", "غموض", "إثارة"
        ).any { fullContext.contains(it) }

        val hasAdultRomance = listOf(
            "erotic", "affair", "seduction", "passion", "betrayal", "lust", "escort",
            "خيانة", "إغراء", "علاقة محرمة", "جريء", "للكبار"
        ).any { fullContext.contains(it) }

        val hasSubstances = listOf(
            "drug", "cocaine", "heroin", "cartel", "smuggling", "alcohol", "addict", "mafia",
            "مخدرات", "تهريب", "كحول", "إدمان", "عصابات"
        ).any { fullContext.contains(it) }

        val isFamilyOrKids = listOf(
            "children", "kids", "family", "cartoon", "fairy tale", "disney", "pixar",
            "أطفال", "عائلي", "كرتون", "مغامرات أطفال"
        ).any { gLower.contains(it) } || cUpper in setOf("G", "PG", "TV-G", "TV-Y", "TV-Y7")

        if (detectedRating.isNullOrBlank()) {
            detectedRating = when {
                hasAdultRomance || gLower.contains("horror") || gLower.contains("slasher") -> "18+"
                hasHeavyViolence || gLower.contains("crime") || gLower.contains("thriller") -> "16+"
                isFamilyOrKids -> "PG"
                gLower.contains("drama") || gLower.contains("action") || gLower.contains("mystery") || gLower.contains("sci-fi") -> "13+"
                gLower.contains("comedy") || gLower.contains("adventure") || gLower.contains("animation") -> "PG-13"
                else -> "13+"
            }
        }

        val finalAgeBadge = if (!globalApiRating.isNullOrBlank()) {
            detectedRating
        } else {
            "EST|$detectedRating"
        }

        val sexSeverity = when {
            hasAdultRomance || cUpper in setOf("R", "NC-17", "TV-MA", "18+") -> ParentsGuideSeverity.MODERATE
            gLower.contains("romance") || gLower.contains("drama") && !isFamilyOrKids -> ParentsGuideSeverity.MILD
            else -> ParentsGuideSeverity.NONE
        }

        val violenceSeverity = when {
            gLower.contains("slasher") || gLower.contains("war") || pLower.contains("gore") || pLower.contains("massacre") -> ParentsGuideSeverity.SEVERE
            hasHeavyViolence || gLower.contains("crime") || gLower.contains("action") -> ParentsGuideSeverity.MODERATE
            isFamilyOrKids -> ParentsGuideSeverity.NONE
            else -> ParentsGuideSeverity.MILD
        }

        val profanitySeverity = when {
            cUpper in setOf("R", "NC-17", "TV-MA", "18+") -> ParentsGuideSeverity.MODERATE
            isFamilyOrKids -> ParentsGuideSeverity.NONE
            else -> ParentsGuideSeverity.MILD
        }

        val alcoholSeverity = when {
            hasSubstances -> ParentsGuideSeverity.MODERATE
            isFamilyOrKids -> ParentsGuideSeverity.NONE
            gLower.contains("crime") || gLower.contains("drama") -> ParentsGuideSeverity.MILD
            else -> ParentsGuideSeverity.NONE
        }

        val scarySeverity = when {
            gLower.contains("horror") || gLower.contains("slasher") -> ParentsGuideSeverity.SEVERE
            hasHorrorOrScary || hasHeavyViolence -> ParentsGuideSeverity.MODERATE
            isFamilyOrKids -> ParentsGuideSeverity.NONE
            else -> ParentsGuideSeverity.MILD
        }

        val pgInfo = ParentsGuideInfo(
            ageRating = finalAgeBadge,
            sexAndNudity = sexSeverity,
            violenceAndGore = violenceSeverity,
            profanity = profanitySeverity,
            alcoholDrugsSmoking = alcoholSeverity,
            frighteningScenes = scarySeverity
        )

        return pgInfo to tvMazeOriginRaw
    }

    private suspend fun fetchImdbParentsGuide(
        rawTitle: String,
        releaseDate: String? = null,
        serverAgeRating: String? = null,
        isSeries: Boolean = false,
        genre: String? = null,
        groupName: String? = null,
        serverCountry: String? = null,
        plot: String? = null
    ): Pair<ParentsGuideInfo, String?> = withContext(Dispatchers.IO) {
        val (cleanTitle, year) = extractCleanTitleAndYear(rawTitle, releaseDate)
        val cacheKey = "v13_global_${cleanTitle.lowercase(Locale.US)}|${year.orEmpty()}|$isSeries"

        var detectedOrigin = originCache[cacheKey]
            ?: resolveOriginTag(serverCountry, groupName, rawTitle)

        parentsGuideCache[cacheKey]?.let { cached ->
            val resolvedPg = if (!serverAgeRating.isNullOrBlank() && cached.ageRating.isNullOrBlank()) {
                cached.copy(ageRating = serverAgeRating)
            } else {
                cached
            }
            if (detectedOrigin != null) originCache[cacheKey] = detectedOrigin
            return@withContext resolvedPg to detectedOrigin
        }

        val savedJson = prefs.getString("pg_cache_$cacheKey", null)
        if (!savedJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(savedJson)
                val info = ParentsGuideInfo(
                    ageRating = obj.optString("age", "").ifBlank { serverAgeRating },
                    sexAndNudity = ParentsGuideSeverity.valueOf(obj.optString("sex", "UNKNOWN")),
                    violenceAndGore = ParentsGuideSeverity.valueOf(obj.optString("violence", "UNKNOWN")),
                    profanity = ParentsGuideSeverity.valueOf(obj.optString("profanity", "UNKNOWN")),
                    alcoholDrugsSmoking = ParentsGuideSeverity.valueOf(obj.optString("alcohol", "UNKNOWN")),
                    frighteningScenes = ParentsGuideSeverity.valueOf(obj.optString("frightening", "UNKNOWN"))
                )
                val savedOrigin = obj.optString("origin", "").ifBlank { detectedOrigin }
                if (info.hasAnyData()) {
                    parentsGuideCache[cacheKey] = info
                    if (!savedOrigin.isNullOrBlank()) originCache[cacheKey] = savedOrigin
                    return@withContext info to savedOrigin
                }
            } catch (_: Exception) {}
        }

        val csmResult = fetchFromCommonSenseMedia(
            cleanTitle = cleanTitle,
            year = year,
            isSeries = isSeries,
            fallbackCert = serverAgeRating
        )

        if (csmResult != null && csmResult.hasAnyData()) {
            if (detectedOrigin == null) {
                val (_, tvMazeRaw) = analyzeGlobalContentAndStory(cleanTitle, isSeries, genre, plot, serverAgeRating)
                detectedOrigin = resolveOriginTag(tvMazeRaw, groupName, rawTitle)
            }
            parentsGuideCache[cacheKey] = csmResult
            if (!detectedOrigin.isNullOrBlank()) originCache[cacheKey] = detectedOrigin
            val jsonCache = JSONObject().apply {
                put("age", csmResult.ageRating ?: "")
                put("sex", csmResult.sexAndNudity.name)
                put("violence", csmResult.violenceAndGore.name)
                put("profanity", csmResult.profanity.name)
                put("alcohol", csmResult.alcoholDrugsSmoking.name)
                put("frightening", csmResult.frighteningScenes.name)
                put("origin", detectedOrigin ?: "")
            }.toString()
            prefs.edit().putString("pg_cache_$cacheKey", jsonCache).apply()
            return@withContext csmResult to detectedOrigin
        }

        val (globalInfo, globalOriginRaw) = analyzeGlobalContentAndStory(
            cleanTitle = cleanTitle,
            isSeries = isSeries,
            genre = genre,
            plot = plot,
            fallbackCert = serverAgeRating
        )
        if (detectedOrigin == null) {
            detectedOrigin = resolveOriginTag(globalOriginRaw, groupName, rawTitle)
        }
        if (globalInfo != null && globalInfo.hasAnyData()) {
            parentsGuideCache[cacheKey] = globalInfo
            if (!detectedOrigin.isNullOrBlank()) originCache[cacheKey] = detectedOrigin
            val jsonCache = JSONObject().apply {
                put("age", globalInfo.ageRating ?: "")
                put("sex", globalInfo.sexAndNudity.name)
                put("violence", globalInfo.violenceAndGore.name)
                put("profanity", globalInfo.profanity.name)
                put("alcohol", globalInfo.alcoholDrugsSmoking.name)
                put("frightening", globalInfo.frighteningScenes.name)
                put("origin", detectedOrigin ?: "")
            }.toString()
            prefs.edit().putString("pg_cache_$cacheKey", jsonCache).apply()
            return@withContext globalInfo to detectedOrigin
        }

        ParentsGuideInfo(ageRating = serverAgeRating?.takeIf { it.isNotBlank() }) to detectedOrigin
    }

    // ==================== END PARENTS GUIDE ENGINE ====================

    private fun normalizeServerUrl(raw: String): String {
        var clean = raw.trim().trimEnd('/')
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            clean = "http://$clean"
        }
        return clean
    }

    private fun getCacheFile(sourceId: String): File {
        val safeId = sourceId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(appContext.filesDir, "hypnostream_catalog_$safeId.json.gz")
    }

    private fun saveCatalogCache(
        sourceId: String,
        liveList: List<IptvItem>,
        movList: List<IptvItem>,
        serList: List<IptvItem>
    ) {
        try {
            val root = JSONObject()
            fun serializeList(list: List<IptvItem>): JSONArray {
                val arr = JSONArray()
                for (item in list) {
                    arr.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("n", item.name)
                            put("g", item.group)
                            if (!item.logoUrl.isNullOrBlank()) put("l", item.logoUrl)
                            put("u", item.streamUrl)
                            if (!item.epgChannelId.isNullOrBlank()) put("epg", item.epgChannelId)
                            if (!item.seriesTitle.isNullOrBlank()) put("st", item.seriesTitle)
                            item.seasonNumber?.let { put("sn", it) }
                            item.episodeNumber?.let { put("en", it) }
                            if (!item.rating.isNullOrBlank()) put("r", item.rating)
                        }
                    )
                }
                return arr
            }
            root.put("live", serializeList(liveList))
            root.put("movies", serializeList(movList))
            root.put("series", serializeList(serList))

            val tempFile = File(appContext.filesDir, "hypnostream_catalog_tmp.json.gz")
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(tempFile))).use { out ->
                out.write(root.toString().toByteArray(Charsets.UTF_8))
            }
            val targetFile = getCacheFile(sourceId)
            if (targetFile.exists()) targetFile.delete()
            tempFile.renameTo(targetFile)
        } catch (_: Exception) {}
    }

    private fun loadCatalogCache(sourceId: String): Triple<List<IptvItem>, List<IptvItem>, List<IptvItem>>? {
        val file = getCacheFile(sourceId)
        if (!file.exists() || file.length() == 0L) return null
        return try {
            val jsonStr = GZIPInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            }
            val root = JSONObject(jsonStr)
            val favs = _favorites.value

            fun deserializeList(arr: JSONArray?, type: IptvType): List<IptvItem> {
                if (arr == null) return emptyList()
                val result = ArrayList<IptvItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    result.add(
                        IptvItem(
                            id = id,
                            name = obj.getString("n"),
                            group = obj.optString("g", ""),
                            logoUrl = obj.optString("l", "").ifBlank { null },
                            streamUrl = obj.getString("u"),
                            type = type,
                            epgChannelId = obj.optString("epg", "").ifBlank { null },
                            isFavorite = isItemFavorite(type, id, favs),
                            seriesTitle = obj.optString("st", "").ifBlank { null },
                            seasonNumber = if (obj.has("sn")) obj.optInt("sn") else null,
                            episodeNumber = if (obj.has("en")) obj.optInt("en") else null,
                            rating = obj.optString("r", "").ifBlank { null }
                        )
                    )
                }
                return result
            }

            val lives = deserializeList(root.optJSONArray("live"), IptvType.LIVE_TV)
            val movs = deserializeList(root.optJSONArray("movies"), IptvType.MOVIE)
            val sers = deserializeList(root.optJSONArray("series"), IptvType.SERIES)

            if (lives.isEmpty() && movs.isEmpty() && sers.isEmpty()) null
            else Triple(lives, movs, sers)
        } catch (_: Exception) {
            null
        }
    }

    private fun triggerEpgSyncForXtream(serverUrl: String, username: String, password: String) {
        repositoryScope.launch {
            val epgUrl = EpgManager.buildXtreamEpgUrl(serverUrl, username, password)
            EpgManager.loadEpgFromUrl(epgUrl)
        }
    }

    private fun loadPersistedState() {
        val favStrings = prefs.getStringSet("favorites", emptySet()) ?: emptySet()
        _favorites.value = favStrings

        loadPersistedHistory()
        loadPersistedWatchProgress()

        val sourcesJson = prefs.getString("saved_sources", null)
        val loadedSources = mutableListOf<IptvSource>()
        if (!sourcesJson.isNullOrEmpty()) {
            try {
                val array = JSONArray(sourcesJson)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    loadedSources.add(
                        IptvSource(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            type = SourceType.valueOf(obj.getString("type")),
                            serverUrl = obj.optString("serverUrl", ""),
                            username = obj.optString("username", ""),
                            password = obj.optString("password", ""),
                            m3uUrl = obj.optString("m3uUrl", ""),
                            m3uContent = obj.optString("m3uContent", ""),
                            isActive = obj.optBoolean("isActive", false),
                            channelCount = obj.optInt("channelCount", 0),
                            movieCount = obj.optInt("movieCount", 0),
                            seriesCount = obj.optInt("seriesCount", 0),
                            expirationDate = obj.optString("expirationDate", "").ifBlank { null },
                            accountStatus = obj.optString("accountStatus", "").ifBlank { null },
                            maxConnections = if (obj.has("maxConnections") && !obj.isNull("maxConnections")) obj.optInt("maxConnections") else null,
                            activeConnections = if (obj.has("activeConnections") && !obj.isNull("activeConnections")) obj.optInt("activeConnections") else null
                        )
                    )
                }
            } catch (_: Exception) {}
        }

        if (loadedSources.isEmpty()) {
            val demo = IptvSource(
                id = "demo_source_default",
                name = "HypnoStream Demo Showcase",
                type = SourceType.DEMO,
                isActive = true,
                channelCount = DemoStreams.demoChannels.size,
                movieCount = DemoStreams.demoMovies.size,
                seriesCount = DemoStreams.demoSeries.size,
                expirationDate = "Permanent Demo",
                accountStatus = "Active"
            )
            loadedSources.add(demo)
        }

        _sources.value = loadedSources
        val savedActiveId = prefs.getString("active_source_id", null)
        val active = loadedSources.firstOrNull { it.id == savedActiveId }
            ?: loadedSources.firstOrNull { it.isActive }
            ?: loadedSources.first()
        _activeSource.value = active
        attachCloudSyncForSource(active)

        when (active.type) {
            SourceType.DEMO -> {
                loadDemoContent(active)
            }
            SourceType.XTREAM_CODES -> {
                triggerEpgSyncForXtream(active.serverUrl, active.username, active.password)
                repositoryScope.launch {
                    val cached = loadCatalogCache(active.id)
                    if (cached != null) {
                        val (lives, movs, sers) = cached
                        indexStreams(lives, movs, sers)
                        _statusMessage.value = if (isAr) {
                            "تم تجهيز %,d قناة وفيلم ومسلسل...".format(lives.size + movs.size + sers.size)
                        } else {
                            "Ready! Loaded %,d channels, movies & series...".format(lives.size + movs.size + sers.size)
                        }
                        addOrUpdateXtreamSource(
                            name = active.name,
                            serverUrl = active.serverUrl,
                            username = active.username,
                            password = active.password,
                            isBackgroundRefresh = true
                        )
                    } else {
                        addOrUpdateXtreamSource(
                            name = active.name,
                            serverUrl = active.serverUrl,
                            username = active.username,
                            password = active.password,
                            isBackgroundRefresh = false
                        )
                    }
                }
            }
            SourceType.M3U_URL -> {
                repositoryScope.launch {
                    val cached = loadCatalogCache(active.id)
                    if (cached != null) {
                        val (lives, movs, sers) = cached
                        indexStreams(lives, movs, sers)
                        _statusMessage.value = if (isAr) {
                            "تم تجهيز %,d قناة وفيلم ومسلسل...".format(lives.size + movs.size + sers.size)
                        } else {
                            "Ready! Loaded %,d channels, movies & series...".format(lives.size + movs.size + sers.size)
                        }
                        addOrUpdateM3uSource(
                            name = active.name,
                            m3uUrl = active.m3uUrl,
                            isBackgroundRefresh = true
                        )
                    } else {
                        addOrUpdateM3uSource(
                            name = active.name,
                            m3uUrl = active.m3uUrl,
                            isBackgroundRefresh = false
                        )
                    }
                }
            }
            SourceType.M3U_TEXT -> {
                repositoryScope.launch {
                    addOrUpdateM3uSource(
                        name = active.name,
                        m3uUrl = "",
                        rawContent = active.m3uContent
                    )
                }
            }
        }
    }

    private fun parseHistoryJson(historyJson: String): List<IptvItem> {
        return try {
            val array = JSONArray(historyJson)
            val list = mutableListOf<IptvItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val typeStr = obj.optString("type", IptvType.LIVE_TV.name)
                val type = try { IptvType.valueOf(typeStr) } catch (_: Exception) { IptvType.LIVE_TV }
                if (type == IptvType.LIVE_TV) continue
                list.add(
                    IptvItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        group = obj.optString("group", ""),
                        logoUrl = obj.optString("logoUrl", "").ifBlank { null },
                        streamUrl = obj.getString("streamUrl"),
                        type = type,
                        seriesTitle = obj.optString("seriesTitle", "").ifBlank { null },
                        seasonNumber = if (obj.has("seasonNumber")) obj.optInt("seasonNumber") else null,
                        episodeNumber = if (obj.has("episodeNumber")) obj.optInt("episodeNumber") else null,
                        rating = obj.optString("rating", "").ifBlank { null }
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeHistoryToJson(items: List<IptvItem>): String {
        val array = JSONArray()
        for (item in items) {
            if (item.type == IptvType.LIVE_TV) continue
            val obj = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("group", item.group)
                put("logoUrl", item.logoUrl ?: "")
                put("streamUrl", item.streamUrl)
                put("type", item.type.name)
                put("seriesTitle", item.seriesTitle ?: "")
                item.seasonNumber?.let { put("seasonNumber", it) }
                item.episodeNumber?.let { put("episodeNumber", it) }
                put("rating", item.rating ?: "")
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun loadPersistedHistory() {
        val historyJson = prefs.getString("watch_history", null) ?: return
        _recentlyWatched.value = parseHistoryJson(historyJson)
    }

    private fun persistHistory() {
        val serialized = serializeHistoryToJson(_recentlyWatched.value)
        prefs.edit().putString("watch_history", serialized).apply()
        pushHistoryToCloud(_recentlyWatched.value)
    }

    private fun persistSources() {
        val array = JSONArray()
        for (source in _sources.value) {
            val obj = JSONObject().apply {
                put("id", source.id)
                put("name", source.name)
                put("type", source.type.name)
                put("serverUrl", source.serverUrl)
                put("username", source.username)
                put("password", source.password)
                put("m3uUrl", source.m3uUrl)
                put("m3uContent", source.m3uContent)
                put("isActive", source.isActive)
                put("channelCount", source.channelCount)
                put("movieCount", source.movieCount)
                put("seriesCount", source.seriesCount)
                put("expirationDate", source.expirationDate ?: "")
                put("accountStatus", source.accountStatus ?: "")
                source.maxConnections?.let { put("maxConnections", it) }
                source.activeConnections?.let { put("activeConnections", it) }
            }
            array.put(obj)
        }
        prefs.edit().putString("saved_sources", array.toString()).apply()
    }

    fun toggleFavorite(itemId: String, type: IptvType? = null) {
        val resolvedType = type ?: when {
            allLiveList.any { it.id == itemId } -> IptvType.LIVE_TV
            allMoviesList.any { it.id == itemId } -> IptvType.MOVIE
            allSeriesList.any { it.id == itemId } -> IptvType.SERIES
            else -> IptvType.LIVE_TV
        }
        val scopedKey = favKey(resolvedType, itemId)
        val current = _favorites.value.toMutableSet()
        val nowFav = if (current.contains(scopedKey)) {
            current.remove(scopedKey)
            current.remove(itemId)
            false
        } else {
            current.add(scopedKey)
            current.remove(itemId)
            true
        }
        _favorites.value = current
        prefs.edit().putStringSet("favorites", current).apply()
        pushFavoritesToCloud(current)

        _displayedItems.value = _displayedItems.value.map {
            if (it.id == itemId && it.type == resolvedType) it.copy(isFavorite = nowFav) else it
        }
    }

    fun toggleFavorite(item: IptvItem) {
        toggleFavorite(item.id, item.type)
    }

    fun recordRecentlyWatched(item: IptvItem, parentSeries: IptvItem? = null) {
        if (item.type == IptvType.LIVE_TV) return
        val current = _recentlyWatched.value.toMutableList()

        if (item.type == IptvType.SERIES) {
            val baseSeriesTitle = (parentSeries?.name ?: item.seriesTitle ?: item.name)
                .substringBefore(" - S")
                .substringBefore(" S0")
                .substringBefore(" S1")
                .substringBefore(" S2")
                .substringBefore(" - ")
                .trim()

            val exactCatalogSeries = parentSeries
                ?: allSeriesList.firstOrNull { it.id == item.id }
                ?: allSeriesList.firstOrNull {
                    (it.name.equals(baseSeriesTitle, ignoreCase = true) ||
                     (!it.seriesTitle.isNullOrBlank() && it.seriesTitle.equals(baseSeriesTitle, ignoreCase = true))) &&
                    it.group.equals(item.group, ignoreCase = true)
                }
                ?: allSeriesList.firstOrNull {
                    it.name.equals(baseSeriesTitle, ignoreCase = true) ||
                    (!it.seriesTitle.isNullOrBlank() && it.seriesTitle.equals(baseSeriesTitle, ignoreCase = true))
                }

            val resolvedSeriesId = exactCatalogSeries?.id ?: item.id
            val resolvedGroup = exactCatalogSeries?.group?.takeIf {
                it.isNotBlank() && !it.startsWith("Season", true) && !it.startsWith("الموسم")
            } ?: item.group.takeIf {
                it.isNotBlank() && !it.startsWith("Season", true) && !it.startsWith("الموسم")
            } ?: if (isAr) "مسلسل" else "TV Series"

            current.removeAll { existing ->
                existing.type == IptvType.SERIES && (
                    existing.id == resolvedSeriesId ||
                    existing.id == item.id
                )
            }

            val episodeTag = if (item.seasonNumber != null && item.episodeNumber != null) {
                if (isAr) " • م${item.seasonNumber} ح${item.episodeNumber}" else " • S${item.seasonNumber}E${item.episodeNumber}"
            } else ""

            val seriesCardItem = (exactCatalogSeries ?: item).copy(
                id = resolvedSeriesId,
                name = exactCatalogSeries?.name ?: baseSeriesTitle,
                seriesTitle = exactCatalogSeries?.seriesTitle ?: baseSeriesTitle,
                logoUrl = exactCatalogSeries?.logoUrl?.takeIf { it.isNotBlank() } ?: item.logoUrl,
                streamUrl = item.streamUrl,
                seasonNumber = item.seasonNumber,
                episodeNumber = item.episodeNumber,
                type = IptvType.SERIES,
                group = "$resolvedGroup$episodeTag"
            )
            current.add(0, seriesCardItem)
        } else {
            val catalogMovie = allMoviesList.firstOrNull {
                it.id == item.id || it.streamUrl == item.streamUrl
            }
            val movieCardItem = (catalogMovie ?: item).copy(
                logoUrl = catalogMovie?.logoUrl?.takeIf { it.isNotBlank() } ?: item.logoUrl
            )
            current.removeAll { it.id == item.id || it.streamUrl == item.streamUrl }
            current.add(0, movieCardItem)
        }

        if (current.size > 100) {
            current.removeAt(current.lastIndex)
        }
        _recentlyWatched.value = current
        persistHistory()
    }

    fun removeFromHistory(itemId: String) {
        _recentlyWatched.value = _recentlyWatched.value.filterNot { it.id == itemId }
        persistHistory()
    }

    fun clearHistory() {
        _recentlyWatched.value = emptyList()
        prefs.edit().remove("watch_history").apply()
        pushHistoryToCloud(emptyList())
    }

    fun loadDemoContent(source: IptvSource? = null) {
        val currentFavs = _favorites.value
        val lives = DemoStreams.demoChannels.map { it.copy(isFavorite = isItemFavorite(IptvType.LIVE_TV, it.id, currentFavs)) }
        val movs = DemoStreams.demoMovies.map { it.copy(isFavorite = isItemFavorite(IptvType.MOVIE, it.id, currentFavs)) }
        val sers = DemoStreams.demoSeries.map { it.copy(isFavorite = isItemFavorite(IptvType.SERIES, it.id, currentFavs)) }

        indexStreams(lives, movs, sers)

        val targetSource = source ?: _sources.value.firstOrNull { it.type == SourceType.DEMO }
        targetSource?.let {
            val updated = it.copy(
                isActive = true,
                channelCount = lives.size,
                movieCount = movs.size,
                seriesCount = sers.size,
                accountStatus = "Active",
                statusText = if (isAr) "نشط" else "Active"
            )
            updateActiveSource(updated)
        }
        _statusMessage.value = if (isAr) "تم تشغيل القنوات التجريبية" else "Demo streams ready"
    }

    @Synchronized
    private fun indexStreams(
        liveList: List<IptvItem>,
        movList: List<IptvItem>,
        serList: List<IptvItem>
    ) {
        liveStreamsByCategory.clear()
        movieStreamsByCategory.clear()
        seriesStreamsByCategory.clear()
        allLiveList.clear()
        allMoviesList.clear()
        allSeriesList.clear()

        allLiveList.addAll(liveList)
        allMoviesList.addAll(movList)
        allSeriesList.addAll(serList)

        for (item in liveList) {
            liveStreamsByCategory.getOrPut(item.group) { ArrayList() }.add(item)
        }
        for (item in movList) {
            movieStreamsByCategory.getOrPut(item.group) { ArrayList() }.add(item)
        }
        for (item in serList) {
            seriesStreamsByCategory.getOrPut(item.group) { ArrayList() }.add(item)
        }

        _totalLiveCount.value = liveList.size
        _totalMoviesCount.value = movList.size
        _totalSeriesCount.value = serList.size

        _liveCategories.value = liveStreamsByCategory.map { (cat, items) ->
            CategoryInfo(id = "cat_live_$cat", name = cat, itemCount = items.size, type = IptvType.LIVE_TV)
        }.sortedByDescending { it.itemCount }

        _movieCategories.value = movieStreamsByCategory.map { (cat, items) ->
            CategoryInfo(id = "cat_mov_$cat", name = cat, itemCount = items.size, type = IptvType.MOVIE)
        }.sortedByDescending { it.itemCount }

        _seriesCategories.value = seriesStreamsByCategory.map { (cat, items) ->
            CategoryInfo(id = "cat_ser_$cat", name = cat, itemCount = items.size, type = IptvType.SERIES)
        }.sortedByDescending { it.itemCount }

        val initialBatch = liveList.take(100)
        _displayedItems.value = initialBatch
    }

    fun queryStreams(
        type: IptvType,
        category: String,
        query: String,
        page: Int = 0,
        pageSize: Int = 100
    ): List<IptvItem> {
        val categoryMap = when (type) {
            IptvType.LIVE_TV -> liveStreamsByCategory
            IptvType.MOVIE -> movieStreamsByCategory
            IptvType.SERIES -> seriesStreamsByCategory
        }

        val favs = _favorites.value
        val sourceItems: Sequence<IptvItem> = when {
            category.equals("Favorites", ignoreCase = true) || category == "المفضلة" -> {
                val fullList = when (type) {
                    IptvType.LIVE_TV -> allLiveList
                    IptvType.MOVIE -> allMoviesList
                    IptvType.SERIES -> allSeriesList
                }
                fullList.asSequence().filter { isItemFavorite(type, it.id, favs) }
            }
            category.equals("All", ignoreCase = true) || category == "الكل" -> {
                val fullList = when (type) {
                    IptvType.LIVE_TV -> allLiveList
                    IptvType.MOVIE -> allMoviesList
                    IptvType.SERIES -> allSeriesList
                }
                fullList.asSequence()
            }
            else -> {
                (categoryMap[category] ?: emptyList()).asSequence()
            }
        }

        val filtered = if (query.isBlank()) {
            sourceItems
        } else {
            sourceItems.filter { item ->
                item.name.contains(query, ignoreCase = true) ||
                item.group.contains(query, ignoreCase = true) ||
                (item.seriesTitle?.contains(query, ignoreCase = true) == true)
            }
        }

        val offset = page * pageSize
        return filtered.drop(offset).take(pageSize).map {
            val isFav = isItemFavorite(type, it.id, favs)
            if (it.isFavorite != isFav) it.copy(isFavorite = isFav) else it
        }.toList()
    }

    private fun downloadM3uStream(url: String, silent: Boolean = false): List<IptvItem> {
        var attempts = 0
        var lastException: Exception? = null

        while (attempts < 4) {
            attempts++
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "IPTVSmartersPlayer")
                    .header("Accept", "*/*")
                    .build()

                val resp = httpClient.newCall(req).execute()
                if (!resp.isSuccessful) {
                    resp.close()
                    throw Exception("HTTP ${resp.code}: Failed to download playlist")
                }

                val body = resp.body ?: throw Exception("Empty playlist stream")
                val bufferedReader = body.byteStream().bufferedReader(Charsets.UTF_8)

                bufferedReader.mark(8192)
                val firstLine = bufferedReader.readLine().orEmpty()
                bufferedReader.reset()
                EpgManager.extractM3uEpgUrl(firstLine)?.let { extractedEpgUrl ->
                    repositoryScope.launch {
                        EpgManager.loadEpgFromUrl(extractedEpgUrl)
                    }
                }

                return M3uParser.parseStream(bufferedReader) { progress ->
                    if (!silent) {
                        _statusMessage.value = if (isAr) {
                            "جاري تحميل القنوات... تم العثور على %,d".format(progress.totalCount)
                        } else {
                            "Loading streams... %,d found".format(progress.totalCount)
                        }
                    }
                }
            } catch (e: Exception) {
                lastException = e
                if (attempts < 4) {
                    if (!silent) {
                        _statusMessage.value = if (isAr) {
                            "إعادة محاولة الاتصال ($attempts من 4)..."
                        } else {
                            "Retrying connection ($attempts of 4)..."
                        }
                    }
                    try {
                        Thread.sleep(2000)
                    } catch (_: InterruptedException) {}
                }
            }
        }
        throw lastException ?: Exception("Failed to load stream after 4 attempts")
    }

    suspend fun addOrUpdateXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        isBackgroundRefresh: Boolean = false
    ): Result<IptvSource> = withContext(Dispatchers.IO) {
        if (!isBackgroundRefresh) {
            _isLoading.value = true
        }
        val cleanUrl = normalizeServerUrl(serverUrl)
        val cleanUser = username.trim()
        val cleanPass = password.trim()

        triggerEpgSyncForXtream(cleanUrl, cleanUser, cleanPass)

        if (!isBackgroundRefresh) {
            _statusMessage.value = if (isAr) "جاري الاتصال بسيرفر Xtream..." else "Connecting to Xtream Codes server..."
        }

        try {
            var authResult = xtreamClient.authenticateAndLoad(cleanUrl, cleanUser, cleanPass)
            if (!authResult.isSuccess && cleanUrl.endsWith(":80")) {
                val altUrl = cleanUrl.removeSuffix(":80")
                authResult = xtreamClient.authenticateAndLoad(altUrl, cleanUser, cleanPass)
            }

            val items: List<IptvItem>
            val expDate: String?
            val accStatus: String?
            val maxCons: Int?
            val activeCons: Int?

            if (authResult.isSuccess && authResult.items.isNotEmpty()) {
                items = authResult.items
                expDate = authResult.expirationDate
                accStatus = authResult.status.ifBlank { "Active" }
                maxCons = authResult.maxConnections
                activeCons = authResult.activeConnections
            } else {
                if (!isBackgroundRefresh) {
                    _statusMessage.value = if (isAr) {
                        "جاري التحميل عبر رابط Xtream المباشر..."
                    } else {
                        "Loading Xtream playlist via direct stream..."
                    }
                }
                val fallbackUrls = buildList {
                    add("$cleanUrl/get.php?username=$cleanUser&password=$cleanPass&type=m3u_plus&output=ts")
                    if (cleanUrl.endsWith(":80")) {
                        val noPort = cleanUrl.removeSuffix(":80")
                        add("$noPort/get.php?username=$cleanUser&password=$cleanPass&type=m3u_plus&output=ts")
                    }
                }

                var loadedFallback: List<IptvItem> = emptyList()
                for (fbUrl in fallbackUrls) {
                    try {
                        loadedFallback = downloadM3uStream(fbUrl, silent = isBackgroundRefresh)
                        if (loadedFallback.isNotEmpty()) break
                    } catch (_: Exception) {}
                }

                if (loadedFallback.isEmpty()) {
                    if (!isBackgroundRefresh) {
                        _isLoading.value = false
                        val err = if (isAr) {
                            "فشل تسجيل الدخول إلى سيرفر Xtream. تأكد من الرابط واسم المستخدم وكلمة المرور."
                        } else {
                            authResult.serverMessage ?: "Authentication failed on Xtream Codes server."
                        }
                        _statusMessage.value = err
                    }
                    return@withContext Result.failure(Exception("Xtream sync returned empty"))
                }
                items = loadedFallback
                expDate = null
                accStatus = "Active"
                maxCons = null
                activeCons = null
            }

            val live = items.filter { it.type == IptvType.LIVE_TV }
            val movs = items.filter { it.type == IptvType.MOVIE }
            val sers = items.filter { it.type == IptvType.SERIES }

            val existing = _sources.value.firstOrNull {
                it.type == SourceType.XTREAM_CODES &&
                normalizeServerUrl(it.serverUrl).equals(cleanUrl, ignoreCase = true) &&
                it.username.trim().equals(cleanUser, ignoreCase = true)
            }
            val sourceId = existing?.id ?: UUID.randomUUID().toString()

            val source = IptvSource(
                id = sourceId,
                name = name.trim().ifBlank { existing?.name ?: "Xtream ($cleanUser)" },
                type = SourceType.XTREAM_CODES,
                serverUrl = cleanUrl,
                username = cleanUser,
                password = cleanPass,
                isActive = true,
                channelCount = live.size,
                movieCount = movs.size,
                seriesCount = sers.size,
                expirationDate = expDate ?: existing?.expirationDate,
                accountStatus = accStatus ?: existing?.accountStatus,
                maxConnections = maxCons ?: existing?.maxConnections,
                activeConnections = activeCons ?: existing?.activeConnections,
                statusText = if (isAr) {
                    "متصل (%,d عنصر)".format(live.size + movs.size + sers.size)
                } else {
                    "Connected (${live.size + movs.size + sers.size} items)"
                }
            )

            saveCatalogCache(sourceId, live, movs, sers)

            if (!isBackgroundRefresh || _activeSource.value?.id == sourceId) {
                indexStreams(live, movs, sers)
                updateActiveSource(source)
            }

            if (!isBackgroundRefresh) {
                _isLoading.value = false
            }
            _statusMessage.value = if (isAr) {
                "تم التحديث! %,d قناة، %,d فيلم، %,d مسلسل.".format(live.size, movs.size, sers.size)
            } else {
                "Updated! Loaded %,d channels, %,d movies, %,d series.".format(live.size, movs.size, sers.size)
            }
            Result.success(source)
        } catch (e: Exception) {
            if (!isBackgroundRefresh) {
                _isLoading.value = false
                _statusMessage.value = if (isAr) "خطأ: ${e.localizedMessage}" else "Error: ${e.localizedMessage}"
            }
            Result.failure(e)
        }
    }

    suspend fun addOrUpdateM3uSource(
        name: String,
        m3uUrl: String,
        rawContent: String = "",
        isBackgroundRefresh: Boolean = false
    ): Result<IptvSource> = withContext(Dispatchers.IO) {
        if (!isBackgroundRefresh) {
            _isLoading.value = true
        }
        val cleanM3uUrl = m3uUrl.trim()

        if (cleanM3uUrl.isNotBlank()) {
            val detected = XtreamUrlDetector.detect(cleanM3uUrl)
            if (detected != null) {
                if (!isBackgroundRefresh) {
                    _statusMessage.value = if (isAr) {
                        "تم اكتشاف اشتراك Xtream (${detected.username}). جاري التحميل السريع..."
                    } else {
                        "Detected Xtream Codes IPTV provider (${detected.username}). Loading via fast API..."
                    }
                }
                return@withContext addOrUpdateXtreamSource(
                    name = name.ifBlank { "Xtream (${detected.username})" },
                    serverUrl = detected.serverUrl,
                    username = detected.username,
                    password = detected.password,
                    isBackgroundRefresh = isBackgroundRefresh
                )
            }
        }

        if (!isBackgroundRefresh) {
            _statusMessage.value = if (isAr) "جاري تحميل وقراءة ملف M3U..." else "Streaming & parsing M3U playlist..."
        }

        try {
            val items: List<IptvItem> = if (cleanM3uUrl.isNotBlank()) {
                downloadM3uStream(cleanM3uUrl, silent = isBackgroundRefresh)
            } else {
                if (rawContent.isBlank() || !rawContent.contains("#EXTM3U", ignoreCase = true)) {
                    throw Exception(if (isAr) "ملف M3U غير صالح" else "Invalid M3U playlist (missing #EXTM3U header)")
                }
                val firstLine = rawContent.lineSequence().firstOrNull().orEmpty()
                EpgManager.extractM3uEpgUrl(firstLine)?.let { extractedEpgUrl ->
                    repositoryScope.launch {
                        EpgManager.loadEpgFromUrl(extractedEpgUrl)
                    }
                }
                M3uParser.parse(rawContent)
            }

            if (items.isEmpty()) {
                throw Exception(if (isAr) "لم يتم العثور على قنوات في هذا الرابط" else "No playable streams found in M3U playlist")
            }

            val live = items.filter { it.type == IptvType.LIVE_TV }
            val movs = items.filter { it.type == IptvType.MOVIE }
            val sers = items.filter { it.type == IptvType.SERIES }

            val existing = if (cleanM3uUrl.isNotBlank()) {
                _sources.value.firstOrNull {
                    it.type == SourceType.M3U_URL &&
                    it.m3uUrl.trim().equals(cleanM3uUrl, ignoreCase = true)
                }
            } else null
            val sourceId = existing?.id ?: UUID.randomUUID().toString()

            val source = IptvSource(
                id = sourceId,
                name = name.trim().ifBlank { existing?.name ?: if (cleanM3uUrl.isNotBlank()) "M3U (${cleanM3uUrl.take(25)}...)" else "Custom M3U" },
                type = if (cleanM3uUrl.isNotBlank()) SourceType.M3U_URL else SourceType.M3U_TEXT,
                m3uUrl = cleanM3uUrl,
                m3uContent = if (cleanM3uUrl.isBlank()) rawContent else "",
                isActive = true,
                channelCount = live.size,
                movieCount = movs.size,
                seriesCount = sers.size,
                accountStatus = "Active",
                statusText = if (isAr) "نشط (%,d قناة)".format(items.size) else "Active (%,d streams)".format(items.size)
            )

            saveCatalogCache(sourceId, live, movs, sers)

            if (!isBackgroundRefresh || _activeSource.value?.id == sourceId) {
                indexStreams(live, movs, sers)
                updateActiveSource(source)
            }

            if (!isBackgroundRefresh) {
                _isLoading.value = false
            }
            _statusMessage.value = if (isAr) {
                "تم التحديث! القنوات: %,d | الأفلام: %,d | المسلسلات: %,d".format(live.size, movs.size, sers.size)
            } else {
                "Updated! Found %,d streams (Live: %,d | Movies: %,d | Series: %,d)".format(
                    items.size, live.size, movs.size, sers.size
                )
            }
            Result.success(source)
        } catch (e: Exception) {
            if (!isBackgroundRefresh) {
                _isLoading.value = false
                _statusMessage.value = if (isAr) "خطأ M3U: ${e.localizedMessage}" else "M3U Error: ${e.localizedMessage}"
            }
            Result.failure(e)
        }
    }

    private fun updateActiveSource(source: IptvSource) {
        val current = _sources.value.toMutableList()
        val index = current.indexOfFirst {
            it.id == source.id ||
            (it.type == SourceType.XTREAM_CODES && source.type == SourceType.XTREAM_CODES &&
             normalizeServerUrl(it.serverUrl).equals(normalizeServerUrl(source.serverUrl), ignoreCase = true) &&
             it.username.trim().equals(source.username.trim(), ignoreCase = true)) ||
            (it.type == SourceType.M3U_URL && source.type == SourceType.M3U_URL &&
             source.m3uUrl.isNotBlank() && it.m3uUrl.trim().equals(source.m3uUrl.trim(), ignoreCase = true))
        }
        val updatedSource = source.copy(isActive = true)
        val updatedList = current.map { it.copy(isActive = false) }.toMutableList()
        if (index >= 0) {
            updatedList[index] = updatedSource
        } else {
            updatedList.add(updatedSource)
        }
        _sources.value = updatedList
        _activeSource.value = updatedSource
        prefs.edit().putString("active_source_id", updatedSource.id).apply()
        persistSources()
        attachCloudSyncForSource(updatedSource)
    }

    suspend fun getSeriesDetails(seriesItem: IptvItem): Result<SeriesDetails> = withContext(Dispatchers.IO) {
        val active = _activeSource.value
        if (active != null && active.type == SourceType.XTREAM_CODES) {
            val rawSeriesId = seriesItem.id.removePrefix("xtream_series_")
            val details = xtreamClient.getSeriesInfo(
                serverUrl = active.serverUrl,
                username = active.username,
                password = active.password,
                seriesId = rawSeriesId
            )
            if (details != null && details.seasons.isNotEmpty()) {
                val rawGenreStr = details.genre.orEmpty()
                val extractedCountry = if (rawGenreStr.startsWith("COUNTRY:")) {
                    rawGenreStr.removePrefix("COUNTRY:").substringBefore("|").trim().takeIf { it.isNotBlank() }
                } else null
                val cleanGenreStr = if (rawGenreStr.startsWith("COUNTRY:")) {
                    rawGenreStr.substringAfter("|", "").trim()
                } else rawGenreStr

                val resolvedTitle = details.title.ifBlank { seriesItem.name }
                val translatedPlot = translatePlotToArabicIfNeeded(details.plot)

                val (pg, originTag) = fetchImdbParentsGuide(
                    rawTitle = resolvedTitle,
                    releaseDate = details.releaseDate,
                    serverAgeRating = details.parentsGuide?.ageRating,
                    isSeries = true,
                    genre = cleanGenreStr.ifBlank { seriesItem.group },
                    groupName = seriesItem.group,
                    serverCountry = extractedCountry,
                    plot = details.plot
                )

                val enrichedSeasons = details.seasons.map { season ->
                    season.copy(
                        episodes = season.episodes.map { ep ->
                            val statusTag = computeEpisodeStatusTag(resolvedTitle, ep)
                            ep.copy(
                                duration = statusTag ?: ep.duration
                            )
                        }
                    )
                }

                return@withContext Result.success(
                    details.copy(
                        plot = translatedPlot,
                        genre = attachOriginToGenre(cleanGenreStr.ifBlank { seriesItem.group }, originTag),
                        seasons = enrichedSeasons,
                        parentsGuide = pg
                    )
                )
            }
        }

        val targetTitle = seriesItem.seriesTitle ?: seriesItem.name
        val relatedEpisodes = allSeriesList.filter {
            it.seriesTitle?.equals(targetTitle, ignoreCase = true) == true ||
            it.name.contains(targetTitle, ignoreCase = true)
        }

        val seasonMap = mutableMapOf<Int, MutableList<SeriesEpisode>>()
        val itemsToProcess = if (relatedEpisodes.isNotEmpty()) relatedEpisodes else listOf(seriesItem)

        for (item in itemsToProcess) {
            val seasonNum = item.seasonNumber ?: 1
            val epNum = item.episodeNumber ?: (seasonMap[seasonNum]?.size ?: 0) + 1
            val epList = seasonMap.getOrPut(seasonNum) { mutableListOf() }
            val epTitle = item.name.substringAfter("-").substringAfter(":").trim().ifEmpty { item.name }
            val baseEp = SeriesEpisode(
                id = item.id,
                seriesId = seriesItem.id,
                seasonNumber = seasonNum,
                episodeNumber = epNum,
                title = epTitle,
                streamUrl = item.streamUrl,
                containerExtension = "mp4",
                coverUrl = item.logoUrl,
                plot = if (isAr) "الحلقة $epNum: $epTitle" else "Episode $epNum: $epTitle",
                rating = item.rating
            )
            val statusTag = computeEpisodeStatusTag(targetTitle, baseEp)
            epList.add(baseEp.copy(duration = statusTag))
        }

        val seasons = seasonMap.entries.sortedBy { it.key }.map { (sNum, eps) ->
            SeriesSeason(
                seasonNumber = sNum,
                name = if (isAr) "الموسم $sNum" else "Season $sNum",
                episodes = eps.sortedBy { it.episodeNumber }
            )
        }

        val (pg, originTag) = fetchImdbParentsGuide(
            rawTitle = targetTitle,
            releaseDate = null,
            serverAgeRating = null,
            isSeries = true,
            genre = seriesItem.group,
            groupName = seriesItem.group
        )

        Result.success(
            SeriesDetails(
                seriesId = seriesItem.id,
                title = targetTitle,
                coverUrl = seriesItem.logoUrl,
                backdropUrl = seriesItem.logoUrl,
                plot = if (isAr) "تصفح المواسم والحلقات لمسلسل $targetTitle" else "Stream seasons and episodes for $targetTitle.",
                rating = seriesItem.rating,
                genre = attachOriginToGenre(seriesItem.group, originTag),
                seasons = seasons,
                parentsGuide = pg
            )
        )
    }

    suspend fun getMovieDetails(movieItem: IptvItem): MovieDetailsInfo = withContext(Dispatchers.IO) {
        val active = _activeSource.value
        var resolvedTitle = movieItem.name
        var resolvedCover = movieItem.logoUrl
        var resolvedBackdrop = movieItem.logoUrl
        var resolvedPlot: String? = null
        var resolvedCast: String? = null
        var resolvedDirector: String? = null
        var resolvedGenre: String? = movieItem.group
        var resolvedReleaseDate: String? = null
        var resolvedDuration: String? = null
        var resolvedRating: String? = movieItem.rating
        var serverMpaaRating: String? = null
        var serverCountry: String? = null

        if (active != null && active.type == SourceType.XTREAM_CODES) {
            try {
                val rawVodId = movieItem.id
                    .removePrefix("xtream_movie_")
                    .removePrefix("xtream_vod_")
                    .substringBefore(".")
                    .trim()

                val baseUrl = normalizeServerUrl(active.serverUrl)
                val url = "$baseUrl/player_api.php?username=${active.username.trim()}&password=${active.password.trim()}&action=get_vod_info&vod_id=$rawVodId"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "IPTVSmartersPlayer")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val root = JSONObject(body)
                            val info = root.optJSONObject("info")
                            val movieData = root.optJSONObject("movie_data")

                            if (info != null) {
                                var backdrop: String? = null
                                val backdropArr = info.optJSONArray("backdrop_path")
                                if (backdropArr != null && backdropArr.length() > 0) {
                                    backdrop = backdropArr.optString(0).takeIf { it.isNotBlank() }
                                } else {
                                    backdrop = info.optString("backdrop_path", "").takeIf { it.isNotBlank() && it != "null" }
                                }

                                val cover = info.optString("movie_image", "")
                                    .ifBlank { info.optString("cover_big", "") }
                                    .ifBlank { movieItem.logoUrl ?: "" }
                                    .ifBlank { null }

                                resolvedTitle = movieData?.optString("name", "")?.ifBlank { null }
                                    ?: info.optString("name", "").ifBlank { movieItem.name }
                                resolvedCover = cover
                                resolvedBackdrop = backdrop ?: cover
                                resolvedPlot = info.optString("plot", "")
                                    .ifBlank { info.optString("description", "") }
                                    .ifBlank { null }
                                resolvedCast = info.optString("cast", "")
                                    .ifBlank { info.optString("actors", "") }
                                    .ifBlank { null }
                                resolvedDirector = info.optString("director", "").ifBlank { null }
                                resolvedGenre = info.optString("genre", "").ifBlank { movieItem.group }
                                resolvedReleaseDate = info.optString("releasedate", "")
                                    .ifBlank { info.optString("releaseDate", "") }
                                    .ifBlank { null }
                                resolvedDuration = info.optString("duration", "").ifBlank { null }
                                resolvedRating = info.optString("rating", "").ifBlank { movieItem.rating }
                                serverMpaaRating = info.optString("mpaa_rating", "")
                                    .ifBlank { info.optString("age", "") }
                                    .ifBlank { info.optString("rating_mpaa", "") }
                                    .ifBlank { null }
                                serverCountry = info.optString("country", "")
                                    .ifBlank { info.optString("language", "") }
                                    .ifBlank { null }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        val (parentsGuide, originTag) = fetchImdbParentsGuide(
            rawTitle = resolvedTitle,
            releaseDate = resolvedReleaseDate,
            serverAgeRating = serverMpaaRating,
            isSeries = false,
            genre = resolvedGenre,
            groupName = movieItem.group,
            serverCountry = serverCountry,
            plot = resolvedPlot
        )

        val translatedPlot = translatePlotToArabicIfNeeded(resolvedPlot)

        MovieDetailsInfo(
            movieId = movieItem.id,
            title = resolvedTitle,
            coverUrl = resolvedCover,
            backdropUrl = resolvedBackdrop,
            plot = translatedPlot,
            cast = resolvedCast,
            director = resolvedDirector,
            genre = attachOriginToGenre(resolvedGenre, originTag),
            releaseDate = resolvedReleaseDate,
            duration = resolvedDuration,
            rating = resolvedRating,
            parentsGuide = parentsGuide
        )
    }

    suspend fun switchSource(source: IptvSource, forceRefresh: Boolean = false) {
        if (forceRefresh) {
            try {
                val cacheFile = getCacheFile(source.id)
                if (cacheFile.exists()) cacheFile.delete()
            } catch (_: Exception) {}
        } else {
            val cached = loadCatalogCache(source.id)
            if (cached != null) {
                val (lives, movs, sers) = cached
                indexStreams(lives, movs, sers)
                updateActiveSource(source)
                when (source.type) {
                    SourceType.XTREAM_CODES -> addOrUpdateXtreamSource(
                        name = source.name,
                        serverUrl = source.serverUrl,
                        username = source.username,
                        password = source.password,
                        isBackgroundRefresh = true
                    )
                    SourceType.M3U_URL -> addOrUpdateM3uSource(
                        name = source.name,
                        m3uUrl = source.m3uUrl,
                        isBackgroundRefresh = true
                    )
                    else -> {}
                }
                return
            }
        }

        when (source.type) {
            SourceType.DEMO -> {
                loadDemoContent(source)
            }
            SourceType.XTREAM_CODES -> {
                addOrUpdateXtreamSource(
                    name = source.name,
                    serverUrl = source.serverUrl,
                    username = source.username,
                    password = source.password,
                    isBackgroundRefresh = false
                )
            }
            SourceType.M3U_URL -> {
                addOrUpdateM3uSource(
                    name = source.name,
                    m3uUrl = source.m3uUrl,
                    isBackgroundRefresh = false
                )
            }
            SourceType.M3U_TEXT -> {
                addOrUpdateM3uSource(
                    name = source.name,
                    m3uUrl = "",
                    rawContent = source.m3uContent,
                    isBackgroundRefresh = false
                )
            }
        }
    }

    fun deleteSource(sourceId: String) {
        try {
            val cacheFile = getCacheFile(sourceId)
            if (cacheFile.exists()) cacheFile.delete()
        } catch (_: Exception) {}

        val current = _sources.value.filterNot { it.id == sourceId }
        _sources.value = current
        persistSources()
        if (_activeSource.value?.id == sourceId) {
            current.firstOrNull()?.let {
                loadDemoContent(it)
            }
        }
    }

    fun getAllLiveChannels(): List<IptvItem> = allLiveList
    fun getAllMovies(): List<IptvItem> = allMoviesList
    fun getAllSeries(): List<IptvItem> = allSeriesList
}

data class MovieDetailsInfo(
    val movieId: String,
    val title: String,
    val coverUrl: String? = null,
    val backdropUrl: String? = null,
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val duration: String? = null,
    val rating: String? = null,
    val parentsGuide: ParentsGuideInfo? = null
)

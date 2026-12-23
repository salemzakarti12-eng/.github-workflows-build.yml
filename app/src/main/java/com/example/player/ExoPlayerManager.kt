package com.example.player

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.model.AspectRatioMode
import com.example.model.IptvItem
import com.example.model.IptvType
import com.example.model.PlayerUiState
import com.example.model.StreamFormat
import com.example.model.TrackOption
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(UnstableApi::class)
class ExoPlayerManager(
    private val context: Context,
    private val coroutineScope: CoroutineScope
) {

    // Callback triggered immediately when a Movie reaches STATE_ENDED
    var onMovieEnded: ((IptvItem) -> Unit)? = null

    // Optional hook to push playback progress directly to IptvRepository / Cloud Firestore
    var onProgressSyncToCloud: ((item: IptvItem, positionMs: Long, durationMs: Long) -> Unit)? = null

    // Optional hook to query latest cloud progress directly from IptvRepository
    var onQueryCloudProgress: ((item: IptvItem) -> Long?)? = null

    // Persistent storage for Movie & TV Series resume positions
    private val positionPrefs: SharedPreferences =
        context.getSharedPreferences("hypnostream_playback_positions", Context.MODE_PRIVATE)
    private val appPrefs: SharedPreferences =
        context.getSharedPreferences("hypnostream_prefs", Context.MODE_PRIVATE)

    private var lastCloudSyncTimestampMs: Long = 0L

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("IPTVSmartersPlayer")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12000)
        .setReadTimeoutMs(25000)

    private val renderersFactory = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

    // Gen Z fast-zap buffer tuning: 600ms instant start instead of 1500ms wait
    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            12_000, // minBufferMs
            30_000, // maxBufferMs
            600,    // bufferForPlaybackMs (instant channel lock-in)
            1_500   // bufferForPlaybackAfterRebufferMs
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(context, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
        .setLoadControl(loadControl)
        .build().apply {
            setWakeMode(C.WAKE_MODE_NETWORK)
            setHandleAudioBecomingNoisy(true)
        }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Subtitle timing offset state (compatible with both PlayerUiState and direct calls)
    private val _subtitleOffsetMs = MutableStateFlow(0L)
    val subtitleOffsetMs: StateFlow<Long> = _subtitleOffsetMs.asStateFlow()

    private val _externalSubtitleUri = MutableStateFlow<String?>(null)
    val externalSubtitleUri: StateFlow<String?> = _externalSubtitleUri.asStateFlow()

    private var activeSubtitleConfigs = mutableListOf<MediaItem.SubtitleConfiguration>()

    // Track whether saved language preferences were already applied to the active item
    private var appliedPreferencesForCurrentItem = false

    private var progressJob: Job? = null
    private var controlsHideJob: Job? = null
    private var reconnectJob: Job? = null
    private var retryCount = 0
    private val maxRetries = 4

    init {
        applyPersistedLanguageParameters()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        _uiState.value = _uiState.value.copy(
                            isBuffering = true,
                            errorMessage = null
                        )
                    }
                    Player.STATE_READY -> {
                        retryCount = 0
                        reconnectJob?.cancel()
                        _uiState.value = _uiState.value.copy(
                            isBuffering = false,
                            isPlaying = player.isPlaying,
                            durationMs = player.duration.coerceAtLeast(0L),
                            errorMessage = null
                        )
                        applyFallbackTrackMatchingIfNeeded(player.currentTracks)
                        updateTracksState(player.currentTracks)
                    }
                    Player.STATE_ENDED -> {
                        val endedItem = _uiState.value.currentItem
                        endedItem?.let {
                            clearSavedPosition(it)
                            val dur = player.duration.coerceAtLeast(60_000L)
                            onProgressSyncToCloud?.invoke(it, dur, dur)
                        }
                        _uiState.value = _uiState.value.copy(
                            isBuffering = false,
                            isPlaying = false
                        )
                        if (endedItem != null && endedItem.type == IptvType.MOVIE) {
                            onMovieEnded?.invoke(endedItem)
                        }
                    }
                    Player.STATE_IDLE -> {
                        _uiState.value = _uiState.value.copy(
                            isBuffering = false
                        )
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                if (isPlaying) {
                    startProgressTracker()
                    scheduleControlsAutoHide()
                } else {
                    saveCurrentPlaybackPosition(forceCloudPush = true)
                    stopProgressTracker()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                saveCurrentPlaybackPosition(forceCloudPush = true)
                if (retryCount < maxRetries) {
                    retryCount++
                    _uiState.value = _uiState.value.copy(
                        isBuffering = true,
                        errorMessage = null
                    )
                    reconnectJob?.cancel()
                    reconnectJob = coroutineScope.launch(Dispatchers.Main) {
                        delay(1500L)
                        val item = _uiState.value.currentItem
                        if (item != null) {
                            loadStreamInternal(item, isReconnect = true)
                        }
                    }
                    return
                }

                val errorDetails = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Stream failed after $maxRetries reconnection attempts (Connection timeout)."
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Stream offline after $maxRetries attempts (Server returned HTTP error)."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                        "Stream format unsupported or broken after $maxRetries attempts."
                    else -> "Stream is not working after $maxRetries reconnection attempts."
                }

                _uiState.value = _uiState.value.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = errorDetails
                )
            }

            override fun onTracksChanged(tracks: Tracks) {
                applyFallbackTrackMatchingIfNeeded(tracks)
                updateTracksState(tracks)
            }
        })
    }

    // --- Preferred Audio & Subtitle Language Persistence ---

    fun getPreferredAudioLanguage(): String? =
        appPrefs.getString("pref_audio_lang", null)?.takeIf { it.isNotBlank() }

    fun getPreferredSubtitleLanguage(): String? =
        appPrefs.getString("pref_sub_lang", null)?.takeIf { it.isNotBlank() }

    fun isSubtitlesPreferredOff(): Boolean =
        appPrefs.getBoolean("pref_sub_disabled", false)

    fun setPreferredAudioLanguage(langCode: String?, labelFallback: String? = null) {
        appPrefs.edit()
            .putString("pref_audio_lang", langCode.orEmpty())
            .putString("pref_audio_label", labelFallback.orEmpty())
            .apply()
        applyPersistedLanguageParameters()
    }

    fun setPreferredSubtitleLanguage(langCode: String?, labelFallback: String? = null, disabled: Boolean = false) {
        appPrefs.edit()
            .putString("pref_sub_lang", langCode.orEmpty())
            .putString("pref_sub_label", labelFallback.orEmpty())
            .putBoolean("pref_sub_disabled", disabled)
            .apply()
        applyPersistedLanguageParameters()
    }

    private fun expandLanguageAliases(langCode: String?): Array<String> {
        val clean = langCode?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return emptyArray()
        return when {
            clean.startsWith("ar") -> arrayOf("ar", "ara", "arb")
            clean.startsWith("en") -> arrayOf("en", "eng")
            clean.startsWith("fr") -> arrayOf("fr", "fra", "fre")
            clean.startsWith("es") -> arrayOf("es", "spa")
            clean.startsWith("de") -> arrayOf("de", "deu", "ger")
            clean.startsWith("tr") -> arrayOf("tr", "tur")
            clean.startsWith("pl") -> arrayOf("pl", "pol")
            else -> arrayOf(clean)
        }
    }

    private fun applyPersistedLanguageParameters() {
        val audioAliases = expandLanguageAliases(getPreferredAudioLanguage())
        val subAliases = expandLanguageAliases(getPreferredSubtitleLanguage())
        val subDisabled = isSubtitlesPreferredOff()

        val builder = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subDisabled)

        if (audioAliases.isNotEmpty()) {
            builder.setPreferredAudioLanguages(*audioAliases)
        }
        if (!subDisabled && subAliases.isNotEmpty()) {
            builder.setPreferredTextLanguages(*subAliases)
        }

        player.trackSelectionParameters = builder.build()
    }

    /**
     * Fallback matcher for servers that omit ISO language metadata and only put
     * language names inside track labels (e.g., "Arabic", "عربي", "English").
     */
    private fun applyFallbackTrackMatchingIfNeeded(tracks: Tracks) {
        if (appliedPreferencesForCurrentItem || tracks.groups.isEmpty()) return
        appliedPreferencesForCurrentItem = true

        val savedAudioLang = getPreferredAudioLanguage()
        val savedAudioLabel = appPrefs.getString("pref_audio_label", null)?.takeIf { it.isNotBlank() }
        val savedSubLang = getPreferredSubtitleLanguage()
        val savedSubLabel = appPrefs.getString("pref_sub_label", null)?.takeIf { it.isNotBlank() }
        val subDisabled = isSubtitlesPreferredOff()

        var paramsBuilder = player.trackSelectionParameters.buildUpon()
        var modified = false

        if (!savedAudioLang.isNullOrBlank() || !savedAudioLabel.isNullOrBlank()) {
            val matchedAudio = findMatchingTrackOverride(
                tracks = tracks,
                trackType = C.TRACK_TYPE_AUDIO,
                targetLang = savedAudioLang,
                targetLabel = savedAudioLabel
            )
            if (matchedAudio != null) {
                paramsBuilder = paramsBuilder
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setOverrideForType(matchedAudio)
                modified = true
            }
        }

        if (!subDisabled && activeSubtitleConfigs.isEmpty() && (!savedSubLang.isNullOrBlank() || !savedSubLabel.isNullOrBlank())) {
            val matchedSub = findMatchingTrackOverride(
                tracks = tracks,
                trackType = C.TRACK_TYPE_TEXT,
                targetLang = savedSubLang,
                targetLabel = savedSubLabel
            )
            if (matchedSub != null) {
                paramsBuilder = paramsBuilder
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(matchedSub)
                modified = true
            }
        }

        if (modified) {
            player.trackSelectionParameters = paramsBuilder.build()
        }
    }

    private fun findMatchingTrackOverride(
        tracks: Tracks,
        trackType: Int,
        targetLang: String?,
        targetLabel: String?
    ): TrackSelectionOverride? {
        val aliases = expandLanguageAliases(targetLang)
        val cleanTargetLabel = targetLabel?.substringBefore("•")?.trim()?.lowercase(Locale.US)

        for (group in tracks.groups) {
            if (group.type != trackType) continue
            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val fmtLang = fmt.language?.trim()?.lowercase(Locale.US)
                val fmtLabel = fmt.label?.trim()?.lowercase(Locale.US)

                val langMatches = !fmtLang.isNullOrEmpty() && aliases.any { alias ->
                    fmtLang == alias || fmtLang.startsWith(alias)
                }
                val labelMatches = !cleanTargetLabel.isNullOrEmpty() && !fmtLabel.isNullOrEmpty() && (
                    fmtLabel.contains(cleanTargetLabel) || cleanTargetLabel.contains(fmtLabel)
                )

                if (langMatches || labelMatches) {
                    return TrackSelectionOverride(group.mediaTrackGroup, tIdx)
                }
            }
        }
        return null
    }

    fun isVodOrSeries(item: IptvItem): Boolean {
        return item.type == IptvType.MOVIE ||
                item.type == IptvType.SERIES ||
                item.seasonNumber != null ||
                item.episodeNumber != null ||
                item.group.contains("Movie", ignoreCase = true) ||
                item.group.contains("Film", ignoreCase = true) ||
                item.group.contains("VOD", ignoreCase = true) ||
                item.group.contains("Series", ignoreCase = true) ||
                item.group.contains("Season", ignoreCase = true) ||
                item.group.contains("الموسم", ignoreCase = true) ||
                item.group.contains("أفلام", ignoreCase = true) ||
                item.group.contains("مسلسل", ignoreCase = true) ||
                item.name.contains(Regex("""S\d{1,2}E\d{1,3}""", RegexOption.IGNORE_CASE)) ||
                item.streamUrl.contains("/movie/", ignoreCase = true) ||
                item.streamUrl.contains("/series/", ignoreCase = true)
    }

    fun isCurrentStreamLive(): Boolean {
        val current = _uiState.value.currentItem ?: return true
        return !isVodOrSeries(current)
    }

    private fun positionKey(item: IptvItem): String {
        return "resume_${item.id}_${item.streamUrl.hashCode()}"
    }

    private fun cloudScopedKey(item: IptvItem): String {
        val resolvedType = if (item.type == IptvType.LIVE_TV && isVodOrSeries(item)) {
            if (item.seasonNumber != null || item.episodeNumber != null) IptvType.SERIES else IptvType.MOVIE
        } else {
            item.type
        }
        return "${resolvedType.name}::${item.id}"
    }

    private fun readSyncedCloudPositionFromPrefs(item: IptvItem): Pair<Long, Long>? {
        val raw = appPrefs.getString("watch_progress_map", null) ?: return null
        return try {
            val root = JSONObject(raw)
            val key = cloudScopedKey(item)
            val obj = root.optJSONObject(key)
                ?: root.optJSONObject("${IptvType.MOVIE.name}::${item.id}")
                ?: root.optJSONObject("${IptvType.SERIES.name}::${item.id}")
                ?: return null
            val pos = obj.optLong("positionMs", 0L)
            val updatedAt = obj.optLong("updatedAt", 0L)
            if (pos > 0L) Pair(pos, updatedAt) else null
        } catch (_: Exception) {
            null
        }
    }

    fun getSavedPosition(item: IptvItem): Long {
        if (!isVodOrSeries(item)) return 0L

        val localPos = positionPrefs.getLong(positionKey(item), 0L).coerceAtLeast(0L)
        val localUpdated = positionPrefs.getLong("${positionKey(item)}_ts", 0L)

        // 1. Check direct hook if provided by ViewModel/Repository
        val directCloudPos = onQueryCloudProgress?.invoke(item)?.coerceAtLeast(0L) ?: 0L

        // 2. Check Firestore-synced map stored in shared preferences
        val syncedCloudPair = readSyncedCloudPositionFromPrefs(item)
        val syncedCloudPos = syncedCloudPair?.first ?: 0L
        val syncedCloudUpdated = syncedCloudPair?.second ?: 0L

        return when {
            directCloudPos > 5_000L && syncedCloudUpdated >= localUpdated -> directCloudPos
            syncedCloudPos > 5_000L && syncedCloudUpdated > localUpdated -> syncedCloudPos
            localPos > 5_000L -> localPos
            directCloudPos > 5_000L -> directCloudPos
            syncedCloudPos > 5_000L -> syncedCloudPos
            else -> 0L
        }
    }

    fun clearSavedPosition(item: IptvItem) {
        positionPrefs.edit()
            .remove(positionKey(item))
            .remove("${positionKey(item)}_ts")
            .apply()
    }

    fun saveCurrentPlaybackPosition(forceCloudPush: Boolean = false) {
        val currentItem = _uiState.value.currentItem ?: return
        if (!isVodOrSeries(currentItem)) return

        val pos = player.currentPosition
        val dur = player.duration
        val now = System.currentTimeMillis()

        if (dur > 60_000L && pos >= (dur * 0.95).toLong()) {
            clearSavedPosition(currentItem)
            onProgressSyncToCloud?.invoke(currentItem, dur, dur)
            lastCloudSyncTimestampMs = now
        } else if (pos > 5_000L) {
            positionPrefs.edit()
                .putLong(positionKey(currentItem), pos)
                .putLong("${positionKey(currentItem)}_ts", now)
                .apply()

            // Push to Firestore on Pause/Seek/Stop or every 30 seconds during active playback
            if (forceCloudPush || (now - lastCloudSyncTimestampMs) >= 30_000L) {
                lastCloudSyncTimestampMs = now
                onProgressSyncToCloud?.invoke(currentItem, pos, dur.coerceAtLeast(pos + 60_000L))
            }
        }
    }

    fun playItem(item: IptvItem) {
        saveCurrentPlaybackPosition(forceCloudPush = true)

        retryCount = 0
        reconnectJob?.cancel()
        activeSubtitleConfigs.clear()
        _externalSubtitleUri.value = null
        _subtitleOffsetMs.value = 0L
        appliedPreferencesForCurrentItem = false

        // Reset stale per-item track overrides and apply user's saved language preferences
        applyPersistedLanguageParameters()

        val resumePos = getSavedPosition(item)

        _uiState.value = _uiState.value.copy(
            currentItem = item,
            isBuffering = true,
            isPlaying = true,
            currentPositionMs = resumePos,
            errorMessage = null
        )
        syncSubtitleStateToUiState()
        loadStreamInternal(item, isReconnect = false)
    }

    private fun loadStreamInternal(item: IptvItem, isReconnect: Boolean = false) {
        try {
            val uri = Uri.parse(item.streamUrl.trim())
            val format = item.detectFormat()
            val resumePos = getSavedPosition(item)

            val mediaItemBuilder = MediaItem.Builder().setUri(uri)
            if (activeSubtitleConfigs.isNotEmpty()) {
                mediaItemBuilder.setSubtitleConfigurations(activeSubtitleConfigs.toList())
            }
            val mediaItem = mediaItemBuilder.build()

            val mediaSource = if (activeSubtitleConfigs.isEmpty() &&
                (format == StreamFormat.HLS || item.streamUrl.contains(".m3u8", ignoreCase = true))
            ) {
                HlsMediaSource.Factory(httpDataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            } else {
                DefaultMediaSourceFactory(httpDataSourceFactory)
                    .createMediaSource(mediaItem)
            }

            if (resumePos > 5_000L) {
                player.setMediaSource(mediaSource, resumePos)
                if (!isReconnect) {
                    val isAr = appPrefs.getString("app_language", "en") == "ar"
                    val timeStr = formatResumeTime(resumePos)
                    val msg = if (isAr) "تم استئناف التشغيل من $timeStr" else "Resuming from $timeStr"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            } else {
                player.setMediaSource(mediaSource, true)
            }

            player.prepare()
            player.playWhenReady = true

            scheduleControlsAutoHide()
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isBuffering = false,
                errorMessage = "Failed to load stream: ${e.localizedMessage}"
            )
        }
    }

    private fun formatResumeTime(millis: Long): String {
        val totalSeconds = (millis / 1000).coerceAtLeast(0)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hours = minutes / 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            saveCurrentPlaybackPosition(forceCloudPush = true)
            player.pause()
            showControlsPermanently()
        } else {
            player.play()
            scheduleControlsAutoHide()
        }
    }

    fun seekTo(positionMs: Long) {
        if (isCurrentStreamLive()) return
        val target = positionMs.coerceIn(0L, player.duration.coerceAtLeast(0L))
        player.seekTo(target)
        _uiState.value = _uiState.value.copy(currentPositionMs = target)
        saveCurrentPlaybackPosition(forceCloudPush = true)
    }

    fun seekRelative(deltaMs: Long) {
        if (isCurrentStreamLive()) return
        seekTo(player.currentPosition + deltaMs)
    }

    fun cycleAspectRatio() {
        val current = _uiState.value.aspectRatioMode
        val next = when (current) {
            AspectRatioMode.FIT -> AspectRatioMode.FILL
            AspectRatioMode.FILL -> AspectRatioMode.SIXTEEN_BY_NINE
            AspectRatioMode.SIXTEEN_BY_NINE -> AspectRatioMode.FOUR_BY_THREE
            AspectRatioMode.FOUR_BY_THREE -> AspectRatioMode.ZOOM
            AspectRatioMode.ZOOM -> AspectRatioMode.FIT
        }
        _uiState.value = _uiState.value.copy(aspectRatioMode = next)
        scheduleControlsAutoHide()
    }

    fun toggleControlsVisibility() {
        val next = !_uiState.value.isControlsVisible
        _uiState.value = _uiState.value.copy(isControlsVisible = next)
        if (next && player.isPlaying) {
            scheduleControlsAutoHide()
        }
    }

    fun showControlsPermanently() {
        controlsHideJob?.cancel()
        _uiState.value = _uiState.value.copy(isControlsVisible = true)
    }

    fun showControlsTemporarily() {
        _uiState.value = _uiState.value.copy(isControlsVisible = true)
        scheduleControlsAutoHide()
    }

    fun scheduleControlsAutoHide() {
        controlsHideJob?.cancel()
        controlsHideJob = coroutineScope.launch {
            delay(4000)
            if (isActive && player.isPlaying && !_uiState.value.isQuickChannelListOpen) {
                _uiState.value = _uiState.value.copy(isControlsVisible = false)
            }
        }
    }

    fun toggleQuickChannelList() {
        val next = !_uiState.value.isQuickChannelListOpen
        _uiState.value = _uiState.value.copy(isQuickChannelListOpen = next)
        if (next) {
            controlsHideJob?.cancel()
        } else if (player.isPlaying) {
            scheduleControlsAutoHide()
        }
    }

    fun closeQuickChannelList() {
        _uiState.value = _uiState.value.copy(isQuickChannelListOpen = false)
        if (player.isPlaying) {
            scheduleControlsAutoHide()
        }
    }

    fun retryPlayback() {
        retryCount = 0
        _uiState.value.currentItem?.let { playItem(it) }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = coroutineScope.launch(Dispatchers.Main) {
            var tickCount = 0
            while (isActive && player.isPlaying) {
                _uiState.value = _uiState.value.copy(
                    currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = player.duration.coerceAtLeast(0L)
                )
                tickCount++
                if (tickCount % 3 == 0) {
                    saveCurrentPlaybackPosition(forceCloudPush = false)
                }
                delay(1000)
            }
        }
    }

    private fun stopProgressTracker() {
        progressJob?.cancel()
    }

    // --- External Subtitle & Subtitle Timing Sync Functions ---

    fun loadExternalSubtitle(uri: Uri, label: String = "External Subtitle") {
        val currentItem = _uiState.value.currentItem ?: return
        saveCurrentPlaybackPosition(forceCloudPush = false)
        val currentPos = player.currentPosition.coerceAtLeast(0L)

        try {
            val uriStr = uri.toString().lowercase(Locale.ROOT)
            val mimeType = when {
                uriStr.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                uriStr.endsWith(".ass") || uriStr.endsWith(".ssa") -> MimeTypes.TEXT_SSA
                uriStr.endsWith(".ttml") || uriStr.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.APPLICATION_SUBRIP
            }

            val subConfig = MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(mimeType)
                .setLanguage("ar")
                .setLabel(label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_AUTOSELECT)
                .build()

            activeSubtitleConfigs.clear()
            activeSubtitleConfigs.add(subConfig)
            _externalSubtitleUri.value = uri.toString()
            syncSubtitleStateToUiState()

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(currentItem.streamUrl.trim()))
                .setSubtitleConfigurations(activeSubtitleConfigs.toList())
                .build()

            val mediaSource = DefaultMediaSourceFactory(httpDataSourceFactory)
                .createMediaSource(mediaItem)

            appPrefs.edit().putBoolean("pref_sub_disabled", false).apply()

            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()

            player.setMediaSource(mediaSource, currentPos)
            player.prepare()
            player.playWhenReady = true
            updateTracksState()
        } catch (_: Exception) {}
    }

    fun loadExternalSubtitleUrl(url: String, label: String = "Online Subtitle") {
        val clean = url.trim()
        if (clean.isNotEmpty()) {
            loadExternalSubtitle(Uri.parse(clean), label)
        }
    }

    fun clearExternalSubtitles() {
        activeSubtitleConfigs.clear()
        _externalSubtitleUri.value = null
        syncSubtitleStateToUiState()
    }

    fun adjustSubtitleOffset(deltaMs: Long) {
        val updated = (_subtitleOffsetMs.value + deltaMs).coerceIn(-60_000L, 60_000L)
        _subtitleOffsetMs.value = updated
        syncSubtitleStateToUiState()
    }

    fun setSubtitleOffset(offsetMs: Long) {
        _subtitleOffsetMs.value = offsetMs.coerceIn(-60_000L, 60_000L)
        syncSubtitleStateToUiState()
    }

    fun resetSubtitleOffset() {
        _subtitleOffsetMs.value = 0L
        syncSubtitleStateToUiState()
    }

    private fun syncSubtitleStateToUiState() {
        try {
            val current = _uiState.value
            val cls = current::class.java
            val offsetField = cls.declaredFields.firstOrNull { it.name == "subtitleOffsetMs" }
            val uriField = cls.declaredFields.firstOrNull { it.name == "externalSubtitleUri" }
            if (offsetField != null || uriField != null) {
                offsetField?.let {
                    it.isAccessible = true
                    it.setLong(current, _subtitleOffsetMs.value)
                }
                uriField?.let {
                    it.isAccessible = true
                    it.set(current, _externalSubtitleUri.value)
                }
                _uiState.value = current.copy(isBuffering = current.isBuffering)
            }
        } catch (_: Exception) {}
    }

    fun updateTracksState(tracks: Tracks = player.currentTracks) {
        val audioList = mutableListOf<TrackOption>()
        val subList = mutableListOf<TrackOption>()

        val groups = tracks.groups
        for (gIdx in groups.indices) {
            val group = groups[gIdx]
            val type = group.type
            for (tIdx in 0 until group.length) {
                val format = group.getTrackFormat(tIdx)
                val isSelected = group.isTrackSelected(tIdx)
                val lang = format.language?.let {
                    try { Locale(it).displayLanguage } catch (_: Exception) { it }
                } ?: format.language
                val channels = if (format.channelCount > 0) "${format.channelCount}ch" else null
                val label = listOfNotNull(
                    format.label?.takeIf { it.isNotBlank() },
                    lang?.takeIf { it.isNotBlank() },
                    channels
                ).joinToString(" • ").ifEmpty {
                    if (type == C.TRACK_TYPE_AUDIO) "Audio Track ${audioList.size + 1}" else "Subtitle ${subList.size + 1}"
                }

                val option = TrackOption(
                    groupIndex = gIdx,
                    trackIndex = tIdx,
                    label = label,
                    language = format.language,
                    isSelected = isSelected
                )

                if (type == C.TRACK_TYPE_AUDIO) {
                    audioList.add(option)
                } else if (type == C.TRACK_TYPE_TEXT) {
                    subList.add(option)
                }
            }
        }

        val isSubDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
                subList.none { it.isSelected }

        _uiState.value = _uiState.value.copy(
            audioTracks = audioList,
            subtitleTracks = subList,
            isSubtitleOff = isSubDisabled
        )
        syncSubtitleStateToUiState()
    }

    fun selectAudioTrack(track: TrackOption) {
        val groups = player.currentTracks.groups
        if (track.groupIndex in groups.indices) {
            val group = groups[track.groupIndex]
            val override = TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex)
            val audioAliases = expandLanguageAliases(track.language)

            appPrefs.edit()
                .putString("pref_audio_lang", track.language.orEmpty())
                .putString("pref_audio_label", track.label)
                .apply()

            val builder = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(override)

            if (audioAliases.isNotEmpty()) {
                builder.setPreferredAudioLanguages(*audioAliases)
            }

            player.trackSelectionParameters = builder.build()
            updateTracksState()
        }
    }

    fun selectSubtitleTrack(track: TrackOption) {
        val groups = player.currentTracks.groups
        if (track.groupIndex in groups.indices) {
            val group = groups[track.groupIndex]
            val override = TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex)
            val subAliases = expandLanguageAliases(track.language)

            appPrefs.edit()
                .putString("pref_sub_lang", track.language.orEmpty())
                .putString("pref_sub_label", track.label)
                .putBoolean("pref_sub_disabled", false)
                .apply()

            val builder = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(override)

            if (subAliases.isNotEmpty()) {
                builder.setPreferredTextLanguages(*subAliases)
            }

            player.trackSelectionParameters = builder.build()
            updateTracksState()
        }
    }

    fun disableSubtitles() {
        appPrefs.edit()
            .putBoolean("pref_sub_disabled", true)
            .apply()

        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        updateTracksState()
    }

    fun stop() {
        saveCurrentPlaybackPosition(forceCloudPush = true)
        reconnectJob?.cancel()
        progressJob?.cancel()
        controlsHideJob?.cancel()
        player.stop()
        player.clearMediaItems()
        _uiState.value = PlayerUiState()
    }

    fun release() {
        saveCurrentPlaybackPosition(forceCloudPush = true)
        reconnectJob?.cancel()
        progressJob?.cancel()
        controlsHideJob?.cancel()
        player.release()
    }
}

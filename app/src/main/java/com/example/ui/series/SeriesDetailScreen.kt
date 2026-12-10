package com.example.ui.series

import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.ui.locale.LocalAppLanguage
import com.example.ui.locale.LocalAppStrings
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate850
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import com.example.util.LocalIsTelevision
import java.util.Locale

@Composable
fun SeriesDetailScreen(
    details: SeriesDetails?,
    isLoading: Boolean,
    onPlayEpisode: (SeriesEpisode) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isAr = LocalAppLanguage.current == "ar"
    val isTv = LocalIsTelevision.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || isTv

    val prefs = remember { context.getSharedPreferences("hypnostream_prefs", Context.MODE_PRIVATE) }
    val posPrefs = remember { context.getSharedPreferences("hypnostream_playback_positions", Context.MODE_PRIVATE) }

    var watchedEpisodeIds by remember {
        mutableStateOf(prefs.getStringSet("watched_episodes", emptySet()) ?: emptySet())
    }

    var lastPlayedEpisodeId by remember(details?.seriesId) {
        mutableStateOf(
            details?.seriesId?.let { prefs.getString("last_played_ep_$it", null) }
        )
    }

    fun markEpisodeWatchedAndLastPlayed(episode: SeriesEpisode, seriesId: String) {
        val episodeKey = "${seriesId}_S${episode.seasonNumber}_E${episode.episodeNumber}_${episode.id}"
        val updated = watchedEpisodeIds.toMutableSet().apply { add(episodeKey) }
        watchedEpisodeIds = updated
        lastPlayedEpisodeId = episode.id
        prefs.edit()
            .putStringSet("watched_episodes", updated)
            .putString("last_played_ep_$seriesId", episode.id)
            .apply()
    }

    fun toggleEpisodeWatched(episode: SeriesEpisode, seriesId: String) {
        val episodeKey = "${seriesId}_S${episode.seasonNumber}_E${episode.episodeNumber}_${episode.id}"
        val updated = watchedEpisodeIds.toMutableSet().apply {
            if (contains(episodeKey) || contains(episode.id)) {
                remove(episodeKey)
                remove(episode.id)
            } else {
                add(episodeKey)
            }
        }
        watchedEpisodeIds = updated
        prefs.edit().putStringSet("watched_episodes", updated).apply()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060911))
    ) {
        if (isLoading || details == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = AccentCyan)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = strings.loadingSeriesDetails,
                    color = Slate300,
                    fontSize = 14.sp
                )
            }
        } else {
            val allEpisodes = remember(details) {
                details.seasons.flatMap { it.episodes }
            }

            // تحديد الحلقة المستهدفة للمتابعة (آخر حلقة تم تشغيلها أو أول حلقة غير مشاهدة)
            val resumeEpisode = remember(details, lastPlayedEpisodeId, watchedEpisodeIds) {
                allEpisodes.firstOrNull { it.id == lastPlayedEpisodeId }
                    ?: allEpisodes.firstOrNull { ep ->
                        val key = "${details.seriesId}_S${ep.seasonNumber}_E${ep.episodeNumber}_${ep.id}"
                        !watchedEpisodeIds.contains(key) && !watchedEpisodeIds.contains(ep.id)
                    }
                    ?: allEpisodes.firstOrNull()
            }

            var selectedSeasonNum by remember(details.seriesId) {
                mutableIntStateOf(
                    resumeEpisode?.seasonNumber
                        ?: details.seasons.firstOrNull()?.seasonNumber
                        ?: 1
                )
            }

            LaunchedEffect(details.seasons) {
                if (details.seasons.none { it.seasonNumber == selectedSeasonNum }) {
                    selectedSeasonNum = details.seasons.firstOrNull()?.seasonNumber ?: 1
                }
            }

            val currentSeason = details.seasons.firstOrNull { it.seasonNumber == selectedSeasonNum }
            val episodes = currentSeason?.episodes ?: emptyList()
            val episodeListState = rememberLazyListState()
            val continueFocusRequester = remember { FocusRequester() }
            var seasonMenuExpanded by remember { mutableStateOf(false) }

            LaunchedEffect(details.seriesId) {
                try {
                    continueFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }

            // التمرير التلقائي نحو آخر حلقة تم تشغيلها في الشريط الأفقي
            LaunchedEffect(selectedSeasonNum, lastPlayedEpisodeId) {
                val targetIndex = episodes.indexOfFirst { it.id == lastPlayedEpisodeId }
                if (targetIndex > 0) {
                    episodeListState.scrollToItem((targetIndex - 1).coerceAtLeast(0))
                }
            }

            // 1. خلفية البوستر السينمائية الكاملة (Full-Screen Backdrop)
            val backdropUrl = details.backdropUrl ?: details.coverUrl
            if (!backdropUrl.isNullOrBlank()) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = details.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 2. تدرجات سينمائية داكنة لوضوح النصوص والأزرار
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x88060911),
                                Color(0xB3060911),
                                Color(0xEB060911),
                                Color(0xFF060911)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xD9060911),
                                Color(0x66060911),
                                Color(0x99060911)
                            )
                        )
                    )
            )

            // 3. محتوى الشاشة الموحد (يتكيف بسلاسة مع التلفزيون و DeX والجوال)
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!isLandscape) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(vertical = if (isLandscape) 18.dp else 14.dp)
            ) {
                // --- القسم العلوي: زر الرجوع + عنوان العمل + التقييم + الوصف ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isLandscape) 32.dp else 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CinematicCircleButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.back,
                            onClick = onBack
                        )

                        if (details.seasons.isNotEmpty()) {
                            Surface(
                                color = Color(0x3300E5FF),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = if (isAr) "${details.seasons.size} مواسم" else "${details.seasons.size} SEASONS",
                                    color = AccentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 14.dp else 12.dp))

                    if (isLandscape) {
                        // تخطيط العرض السينمائي (التلفزيون + DeX + الجوال بالعرض)
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // اليسار: العنوان الكبير + شارة اللغة + التقييم
                            Column(modifier = Modifier.weight(1.25f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = details.title,
                                        color = PureWhite,
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 36.sp,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = Color(0x26FFFFFF),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color(0x4DFFFFFF))
                                    ) {
                                        Text(
                                            text = if (isAr) "AR" else "EN",
                                            color = PureWhite,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                MetadataRow(
                                    details = details,
                                    resumeEpisode = resumeEpisode,
                                    isAr = isAr
                                )
                            }

                            Spacer(modifier = Modifier.width(28.dp))

                            // اليمين: القصة + النوع (Genre)
                            Column(
                                horizontalAlignment = Alignment.Start,
                                modifier = Modifier.weight(0.95f)
                            ) {
                                if (!details.plot.isNullOrBlank()) {
                                    Text(
                                        text = details.plot,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                                if (!details.genre.isNullOrBlank()) {
                                    Text(
                                        text = if (isAr) "التصنيف: ${details.genre}" else "Genre: ${details.genre}",
                                        color = Slate300,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        // تخطيط الجوال بالطول (Portrait) بنفس الهوية السينمائية
                        Text(
                            text = details.title,
                            color = PureWhite,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 30.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MetadataRow(
                            details = details,
                            resumeEpisode = resumeEpisode,
                            isAr = isAr
                        )
                        if (!details.plot.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = details.plot,
                                color = Color(0xFFE2E8F0),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!details.genre.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isAr) "التصنيف: ${details.genre}" else "Genre: ${details.genre}",
                                color = AccentCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // --- القسم الأوسط: زر CONTINUE PLAY + قائمة المواسم + أزرار دائرية ---
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isLandscape) 32.dp else 18.dp,
                            vertical = if (isLandscape) 10.dp else 16.dp
                        )
                ) {
                    val targetEp = resumeEpisode ?: episodes.firstOrNull()
                    if (targetEp != null) {
                        val continueLabel = if (isAr) {
                            "متابعة التشغيل S${targetEp.seasonNumber}:E${targetEp.episodeNumber}"
                        } else {
                            "CONTINUE PLAY S${targetEp.seasonNumber}:E${targetEp.episodeNumber}"
                        }

                        CinematicPrimaryButton(
                            text = continueLabel,
                            focusRequester = continueFocusRequester,
                            onClick = {
                                markEpisodeWatchedAndLastPlayed(targetEp, details.seriesId)
                                onPlayEpisode(targetEp)
                            }
                        )
                    }

                    // زر اختيار الموسم المنسدل (SEASON 1/5)
                    if (details.seasons.isNotEmpty()) {
                        Box {
                            val seasonIndex = (details.seasons.indexOfFirst { it.seasonNumber == selectedSeasonNum } + 1).coerceAtLeast(1)
                            val seasonBtnText = if (isAr) {
                                "الموسم $selectedSeasonNum/${details.seasons.size}"
                            } else {
                                "SEASON $selectedSeasonNum/${details.seasons.size}"
                            }

                            CinematicSeasonDropdownButton(
                                text = seasonBtnText,
                                onClick = { seasonMenuExpanded = true }
                            )

                            DropdownMenu(
                                expanded = seasonMenuExpanded,
                                onDismissRequest = { seasonMenuExpanded = false },
                                containerColor = Slate900
                            ) {
                                details.seasons.forEach { season ->
                                    val isSel = season.seasonNumber == selectedSeasonNum
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = if (isAr) {
                                                        "الموسم ${season.seasonNumber} (${season.episodes.size} حلقة)"
                                                    } else {
                                                        "Season ${season.seasonNumber} (${season.episodes.size} eps)"
                                                    },
                                                    color = if (isSel) AccentCyan else PureWhite,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                                                )
                                                if (isSel) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = AccentCyan,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            selectedSeasonNum = season.seasonNumber
                                            seasonMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // زر دائري: إعادة تشغيل من البداية (Restart)
                    if (targetEp != null) {
                        CinematicCircleButton(
                            icon = Icons.Default.Refresh,
                            contentDescription = if (isAr) "إعادة من البداية" else "Restart Episode",
                            onClick = {
                                posPrefs.edit()
                                    .remove(targetEp.id)
                                    .remove(targetEp.streamUrl)
                                    .apply()
                                markEpisodeWatchedAndLastPlayed(targetEp, details.seriesId)
                                onPlayEpisode(targetEp)
                            }
                        )

                        // زر دائري: تحديد الحلقة الحالية كمُشاهدة / غير مُشاهدة
                        val targetKey = "${details.seriesId}_S${targetEp.seasonNumber}_E${targetEp.episodeNumber}_${targetEp.id}"
                        val isTargetWatched = watchedEpisodeIds.contains(targetKey) || watchedEpisodeIds.contains(targetEp.id)
                        CinematicCircleButton(
                            icon = if (isTargetWatched) Icons.Default.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = if (isAr) "حالة المشاهدة" else "Toggle Watched",
                            isActive = isTargetWatched,
                            onClick = {
                                toggleEpisodeWatched(targetEp, details.seriesId)
                            }
                        )
                    }
                }

                // --- القسم السفلي: شريط الحلقات الأفقي (Horizontal Episode Row) ---
                Column(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        state = episodeListState,
                        contentPadding = PaddingValues(horizontal = if (isLandscape) 32.dp else 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(episodes, key = { "${it.id}_${it.seasonNumber}_${it.episodeNumber}" }) { episode ->
                            val episodeKey = "${details.seriesId}_S${episode.seasonNumber}_E${episode.episodeNumber}_${episode.id}"
                            val isWatched = watchedEpisodeIds.contains(episodeKey) || watchedEpisodeIds.contains(episode.id)
                            val isLastPlayed = episode.id == lastPlayedEpisodeId

                            val savedPosMs = remember(episode.id, episode.streamUrl) {
                                val byId = posPrefs.getLong(episode.id, 0L)
                                if (byId > 0L) byId else posPrefs.getLong(episode.streamUrl, 0L)
                            }

                            CinematicEpisodeCard(
                                episode = episode,
                                fallbackCover = details.backdropUrl ?: details.coverUrl,
                                isWatched = isWatched,
                                isLastPlayed = isLastPlayed,
                                savedPosMs = savedPosMs,
                                isAr = isAr,
                                cardWidth = if (isLandscape) 235.dp else 210.dp,
                                onClick = {
                                    markEpisodeWatchedAndLastPlayed(episode, details.seriesId)
                                    onPlayEpisode(episode)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(
    details: SeriesDetails,
    resumeEpisode: SeriesEpisode?,
    isAr: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (resumeEpisode != null) {
            Text(
                text = if (isAr) {
                    "الموسم ${resumeEpisode.seasonNumber} • الحلقة ${resumeEpisode.episodeNumber}"
                } else {
                    "S${resumeEpisode.seasonNumber} E${resumeEpisode.episodeNumber}"
                },
                color = PureWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (!details.rating.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color(0xFFFACC15),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = details.rating,
                    color = PureWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun CinematicPrimaryButton(
    text: String,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
        label = "continueBtnScale"
    )

    Surface(
        color = if (isFocused) PureWhite else Color(0xFF7C3AED),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) AccentCyan else Color(0x66FFFFFF)
        ),
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .scale(scale)
            .height(48.dp)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 20.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = if (isFocused) Slate950 else PureWhite,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                color = if (isFocused) Slate950 else PureWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
private fun CinematicSeasonDropdownButton(
    text: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Surface(
        color = if (isFocused) PureWhite else Color(0x991E293B),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) AccentCyan else Color(0x40FFFFFF)
        ),
        modifier = Modifier
            .height(46.dp)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Text(
                text = text,
                color = if (isFocused) Slate950 else PureWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = if (isFocused) Slate950 else PureWhite,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CinematicCircleButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                when {
                    isFocused -> PureWhite
                    isActive -> AccentEmerald.copy(alpha = 0.25f)
                    else -> Color(0x991E293B)
                }
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    isFocused -> AccentCyan
                    isActive -> AccentEmerald
                    else -> Color(0x40FFFFFF)
                },
                shape = CircleShape
            )
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                isFocused -> Slate950
                isActive -> AccentEmerald
                else -> PureWhite
            },
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CinematicEpisodeCard(
    episode: SeriesEpisode,
    fallbackCover: String?,
    isWatched: Boolean,
    isLastPlayed: Boolean,
    savedPosMs: Long,
    isAr: Boolean,
    cardWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
        label = "epThumbScale"
    )

    Column(
        modifier = Modifier
            .width(cardWidth)
            .scale(scale)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        // بطاقة الصورة المصغرة (Thumbnail Card)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Slate900)
                .border(
                    width = if (isFocused) 2.5.dp else if (isLastPlayed) 1.5.dp else 1.dp,
                    color = when {
                        isFocused -> PureWhite
                        isLastPlayed -> Color(0xFFF59E0B)
                        else -> Color(0x33FFFFFF)
                    },
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            val thumbUrl = episode.coverUrl ?: fallbackCover
            if (!thumbUrl.isNullOrBlank()) {
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000))
                        )
                    )
            )

            // شارة تمت المشاهدة في الزاوية العلوية
            if (isWatched) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(AccentEmerald)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Slate950,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // المدة أو موضع التوقف فوق شريط التقدم
            val bottomInfoText = when {
                savedPosMs > 5_000L && !episode.duration.isNullOrBlank() ->
                    "${formatCompactTime(savedPosMs)} / ${episode.duration}"
                savedPosMs > 5_000L ->
                    formatCompactTime(savedPosMs)
                !episode.duration.isNullOrBlank() ->
                    episode.duration
                else -> ""
            }

            if (bottomInfoText.isNotBlank()) {
                Text(
                    text = bottomInfoText,
                    color = PureWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )
            }

            // شريط التقدم الأزرق أسفل البطاقة (مثل الصورة تماماً)
            val progressFraction = when {
                isWatched && savedPosMs <= 5_000L -> 1f
                savedPosMs > 5_000L -> (savedPosMs / (45f * 60_000f)).coerceIn(0.08f, 0.95f)
                else -> 0f
            }
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x55FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .fillMaxHeight()
                            .background(Color(0xFF38BDF8))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // رقم الحلقة وعنوانها أسفل البطاقة
        Text(
            text = "${episode.episodeNumber}. ${episode.title}",
            color = if (isFocused) AccentCyan else PureWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // شارة LAST PLAYED البرتقالية تحت الحلقة الأخيرة
        if (isLastPlayed) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                color = Color(0x33F59E0B),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, Color(0xFFF59E0B))
            ) {
                Text(
                    text = if (isAr) "آخر تشغيل" else "LAST PLAYED",
                    color = Color(0xFFFBBF24),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private fun formatCompactTime(millis: Long): String {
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

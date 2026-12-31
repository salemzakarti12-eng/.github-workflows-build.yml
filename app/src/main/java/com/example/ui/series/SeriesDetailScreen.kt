package com.example.ui.series

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.MovieDetailsInfo
import com.example.model.IptvItem
import com.example.model.ParentsGuideInfo
import com.example.model.ParentsGuideSeverity
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.ui.locale.LocalAppLanguage
import com.example.ui.locale.LocalAppStrings
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate850
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import kotlinx.coroutines.delay

private val GoldStarColor = Color(0xFFFBBF24)
private val WatchedGreen = Color(0xFF10B981)

private fun extractOriginAndCleanGenre(rawGenre: String?): Pair<String?, String> {
    if (rawGenre.isNullOrBlank()) return null to ""
    return if (rawGenre.startsWith("ORIGIN:")) {
        val code = rawGenre.removePrefix("ORIGIN:").substringBefore("|").trim()
        val clean = rawGenre.substringAfter("|", "").trim()
        code.takeIf { it.isNotBlank() } to clean
    } else {
        null to rawGenre
    }
}

private fun formatOriginLabel(code: String, isAr: Boolean): String? {
    return when (code.uppercase()) {
        "KR" -> if (isAr) "🇰🇷 كوري" else "🇰🇷 Korean"
        "IN" -> if (isAr) "🇮🇳 هندي" else "🇮🇳 Indian"
        "ES" -> if (isAr) "🇪🇸 إسباني" else "🇪🇸 Spanish"
        "JP" -> if (isAr) "🇯🇵 ياباني" else "🇯🇵 Japanese"
        "GB" -> if (isAr) "🇬🇧 بريطاني" else "🇬🇧 British"
        "TR" -> if (isAr) "🇹🇷 تركي" else "🇹🇷 Turkish"
        "ET" -> if (isAr) "🇪🇹 إثيوبي" else "🇪🇹 Ethiopian"
        "AR" -> if (isAr) "عربي" else "Arabic"
        "FR" -> if (isAr) "🇫🇷 فرنسي" else "🇫🇷 French"
        "DE" -> if (isAr) "🇩🇪 ألماني" else "🇩🇪 German"
        "IT" -> if (isAr) "🇮🇹 إيطالي" else "🇮🇹 Italian"
        "MX" -> if (isAr) "🇲🇽 مكسيكي" else "🇲🇽 Mexican"
        "RU" -> if (isAr) "🇷🇺 روسي" else "🇷🇺 Russian"
        "CN" -> if (isAr) "🇨🇳 صيني" else "🇨🇳 Chinese"
        "TH" -> if (isAr) "🇹🇭 تايلاندي" else "🇹🇭 Thai"
        "PK" -> if (isAr) "🇵🇰 باكستاني" else "🇵🇰 Pakistani"
        "IR" -> if (isAr) "🇮🇷 إيراني" else "🇮🇷 Iranian"
        "BR" -> if (isAr) "🇧🇷 برازيلي" else "🇧🇷 Brazilian"
        "CA" -> if (isAr) "🇨🇦 كندي" else "🇨🇦 Canadian"
        "AU" -> if (isAr) "🇦🇺 أسترالي" else "🇦🇺 Australian"
        "US" -> if (isAr) "🇺🇸 أمريكي" else "🇺🇸 American"
        else -> null
    }
}

@Composable
private fun OriginCountryBadge(originCode: String, isAr: Boolean) {
    val label = formatOriginLabel(originCode, isAr) ?: return
    Surface(
        color = Color(0x2E8B5CF6),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.75f))
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFDDD6FE),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SeriesDetailScreen(
    details: SeriesDetails?,
    isLoading: Boolean,
    onPlayEpisode: (SeriesEpisode) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isAr = LocalAppLanguage.current == "ar"

    if (isLoading || details == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Slate950),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = AccentCyan)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (isAr) "جاري تحميل المواسم والحلقات..." else "Loading seasons & episodes...",
                    color = Slate300,
                    fontSize = 14.sp
                )
            }
        }
        return
    }

    var selectedSeasonNumber by remember(details.seriesId) {
        mutableIntStateOf(details.seasons.firstOrNull()?.seasonNumber ?: 1)
    }

    // Track episodes clicked during this session so the badge updates immediately upon return
    val sessionWatchedEpisodes = remember(details.seriesId) {
        mutableStateMapOf<String, Boolean>()
    }

    val currentSeason = details.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: details.seasons.firstOrNull()

    val firstEpisode = currentSeason?.episodes?.firstOrNull()
    val watchFirstFocusRequester = remember { FocusRequester() }
    val (originCode, cleanGenre) = remember(details.genre) {
        extractOriginAndCleanGenre(details.genre)
    }

    LaunchedEffect(details.seriesId) {
        try {
            delay(120L)
            watchFirstFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950)
    ) {
        val backdrop = details.backdropUrl ?: details.coverUrl
        if (!backdrop.isNullOrBlank()) {
            AsyncImage(
                model = backdrop,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x6604070D),
                            Color(0xDD04070D),
                            Slate950,
                            Slate950
                        )
                    )
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 90.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    val isBackFocused by backInteraction.collectIsFocusedAsState()

                    IconButton(
                        onClick = onBack,
                        interactionSource = backInteraction,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isBackFocused) AccentCyan else Slate900.copy(alpha = 0.85f))
                            .border(
                                width = if (isBackFocused) 2.dp else 1.dp,
                                color = if (isBackFocused) PureWhite else Slate700,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.back,
                            tint = if (isBackFocused) Slate950 else PureWhite
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = details.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate300,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        modifier = Modifier
                            .width(135.dp)
                            .aspectRatio(2f / 3f)
                            .border(1.5.dp, Slate700, RoundedCornerShape(16.dp))
                    ) {
                        if (!details.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = details.coverUrl,
                                contentDescription = details.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VideoLibrary,
                                    contentDescription = null,
                                    tint = Slate400,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = details.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = PureWhite,
                            lineHeight = 28.sp
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!details.rating.isNullOrBlank() && details.rating != "0") {
                                Surface(
                                    color = Color(0x33F59E0B),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = GoldStarColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = details.rating,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = GoldStarColor
                                        )
                                    }
                                }
                            }

                            if (!details.releaseDate.isNullOrBlank()) {
                                Surface(
                                    color = Slate850,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Slate700)
                                ) {
                                    Text(
                                        text = details.releaseDate.take(4),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Slate300,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (details.seasons.isNotEmpty()) {
                                Surface(
                                    color = Slate850,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Slate700)
                                ) {
                                    Text(
                                        text = if (isAr) "${details.seasons.size} مواسم" else "${details.seasons.size} Seasons",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AccentCyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            details.parentsGuide?.ageRating?.removePrefix("EST|")?.takeIf { it.isNotBlank() }?.let { cert ->
                                AgeRatingBadge(cert)
                            }

                            if (!originCode.isNullOrBlank()) {
                                OriginCountryBadge(originCode = originCode, isAr = isAr)
                            }
                        }

                        if (cleanGenre.isNotBlank()) {
                            Text(
                                text = cleanGenre,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentCyan
                            )
                        }
                    }
                }
            }

            if (firstEpisode != null) {
                item {
                    val playFirstInteraction = remember { MutableInteractionSource() }
                    val isPlayFirstFocused by playFirstInteraction.collectIsFocusedAsState()

                    Button(
                        onClick = {
                            sessionWatchedEpisodes[firstEpisode.id] = true
                            onPlayEpisode(firstEpisode)
                        },
                        interactionSource = playFirstInteraction,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlayFirstFocused) PureWhite else AccentCyan,
                            contentColor = Slate950
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .focusRequester(watchFirstFocusRequester)
                            .border(
                                width = if (isPlayFirstFocused) 3.dp else 0.dp,
                                color = PureWhite,
                                shape = RoundedCornerShape(14.dp)
                            )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) {
                                "مشاهدة الموسم ${firstEpisode.seasonNumber} - الحلقة ${firstEpisode.episodeNumber}"
                            } else {
                                "Watch S${firstEpisode.seasonNumber} E${firstEpisode.episodeNumber}"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            item {
                ParentsGuideCard(
                    guide = details.parentsGuide ?: ParentsGuideInfo(),
                    isAr = isAr
                )
            }

            if (!details.plot.isNullOrBlank()) {
                item {
                    FocusableInfoCard(
                        title = if (isAr) "القصة" else "Storyline",
                        body = details.plot
                    )
                }
            }

            if (details.seasons.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isAr) "المواسم والحلقات" else "Seasons & Episodes",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = PureWhite
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(details.seasons, key = { it.seasonNumber }) { season ->
                                val isSelected = season.seasonNumber == currentSeason?.seasonNumber
                                val interaction = remember { MutableInteractionSource() }
                                val isFocused by interaction.collectIsFocusedAsState()

                                val bgColor by animateColorAsState(
                                    targetValue = when {
                                        isFocused -> PureWhite
                                        isSelected -> AccentCyan
                                        else -> Slate850
                                    },
                                    label = "seasonBg"
                                )

                                Surface(
                                    color = bgColor,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isFocused || isSelected) 2.dp else 1.dp,
                                        color = if (isFocused || isSelected) PureWhite else Slate700
                                    ),
                                    modifier = Modifier
                                        .focusable(interactionSource = interaction)
                                        .onPreviewKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyUp &&
                                                (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                                            ) {
                                                selectedSeasonNumber = season.seasonNumber
                                                true
                                            } else false
                                        }
                                        .clickable(interactionSource = interaction, indication = null) {
                                            selectedSeasonNumber = season.seasonNumber
                                        }
                                ) {
                                    Text(
                                        text = if (isAr) "الموسم ${season.seasonNumber} (${season.episodes.size})"
                                        else "Season ${season.seasonNumber} (${season.episodes.size})",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isFocused || isSelected) Slate950 else PureWhite,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val episodes = currentSeason?.episodes.orEmpty()
            items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}_${it.id}" }) { episode ->
                val isSessionWatched = sessionWatchedEpisodes[episode.id] == true
                EpisodeRowCard(
                    episode = episode,
                    isSessionWatched = isSessionWatched,
                    isAr = isAr,
                    onClick = {
                        sessionWatchedEpisodes[episode.id] = true
                        onPlayEpisode(episode)
                    }
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: SeriesEpisode,
    isSessionWatched: Boolean,
    isAr: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
        label = "episodeScale"
    )

    val statusRaw = episode.duration.orEmpty()
    val isWatched = isSessionWatched || statusRaw == "STATUS:WATCHED"
    val isResume = !isWatched && statusRaw.startsWith("STATUS:RESUME|")
    val resumeTimestamp = if (isResume) statusRaw.removePrefix("STATUS:RESUME|") else ""

    Surface(
        color = when {
            isFocused -> Slate800
            isWatched -> Color(0xFF0B1C1A)
            else -> Slate900
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = when {
                isFocused -> AccentCyan
                isWatched -> WatchedGreen.copy(alpha = 0.55f)
                isResume -> AccentCyan.copy(alpha = 0.45f)
                else -> Slate800
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .focusable(interactionSource = interaction)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isFocused -> AccentCyan
                            isWatched -> WatchedGreen.copy(alpha = 0.2f)
                            else -> Slate850
                        }
                    )
            ) {
                Icon(
                    imageVector = when {
                        isWatched -> Icons.Default.CheckCircle
                        isResume -> Icons.Default.PauseCircle
                        else -> Icons.Default.PlayArrow
                    },
                    contentDescription = null,
                    tint = when {
                        isFocused -> Slate950
                        isWatched -> WatchedGreen
                        else -> AccentCyan
                    },
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAr) "الحلقة ${episode.episodeNumber}: ${episode.title}"
                    else "E${episode.episodeNumber} • ${episode.title}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!episode.plot.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = episode.plot,
                        fontSize = 12.sp,
                        color = Slate400,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isWatched) {
                Surface(
                    color = WatchedGreen.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WatchedGreen.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = if (isAr) "✓ تمت المشاهدة" else "✓ Watched",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF6EE7B7),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            } else if (isResume) {
                Surface(
                    color = AccentCyan.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = if (isAr) "متابعة $resumeTimestamp" else "Resume $resumeTimestamp",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MovieDetailScreen(
    movie: IptvItem?,
    details: MovieDetailsInfo?,
    isLoading: Boolean,
    isFavorite: Boolean,
    onPlayMovie: (IptvItem) -> Unit,
    onRestartMovie: (IptvItem) -> Unit,
    onToggleFavorite: (IptvItem) -> Unit,
    onBack: () -> Unit
) {
    val isAr = LocalAppLanguage.current == "ar"
    val strings = LocalAppStrings.current

    if (movie == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Slate950),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = AccentCyan)
        }
        return
    }

    val title = details?.title?.takeIf { it.isNotBlank() } ?: movie.name
    val backdropUrl = details?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: details?.coverUrl?.takeIf { it.isNotBlank() }
        ?: movie.logoUrl
    val posterUrl = details?.coverUrl?.takeIf { it.isNotBlank() } ?: movie.logoUrl
    val plot = details?.plot?.takeIf { it.isNotBlank() }
    val cast = details?.cast?.takeIf { it.isNotBlank() }
    val director = details?.director?.takeIf { it.isNotBlank() }
    val rawGenre = details?.genre?.takeIf { it.isNotBlank() } ?: movie.group
    val (originCode, genre) = remember(rawGenre) {
        extractOriginAndCleanGenre(rawGenre)
    }
    val rating = details?.rating?.takeIf { it.isNotBlank() } ?: movie.rating
    val releaseDate = details?.releaseDate?.takeIf { it.isNotBlank() }
    val duration = details?.duration?.takeIf { it.isNotBlank() }
    val parentsGuide = details?.parentsGuide

    val playFocusRequester = remember { FocusRequester() }
    LaunchedEffect(movie.id) {
        try {
            delay(120L)
            playFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate950)
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x6604070D),
                            Color(0xDD04070D),
                            Slate950,
                            Slate950
                        )
                    )
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 90.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    val isBackFocused by backInteraction.collectIsFocusedAsState()

                    IconButton(
                        onClick = onBack,
                        interactionSource = backInteraction,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isBackFocused) AccentCyan else Slate900.copy(alpha = 0.85f))
                            .border(
                                width = if (isBackFocused) 2.dp else 1.dp,
                                color = if (isBackFocused) PureWhite else Slate700,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.back,
                            tint = if (isBackFocused) Slate950 else PureWhite
                        )
                    }

                    val favInteraction = remember { MutableInteractionSource() }
                    val isFavFocused by favInteraction.collectIsFocusedAsState()

                    IconButton(
                        onClick = { onToggleFavorite(movie) },
                        interactionSource = favInteraction,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isFavFocused) PureWhite else Slate900.copy(alpha = 0.85f))
                            .border(
                                width = if (isFavFocused) 2.dp else 1.dp,
                                color = if (isFavFocused) AccentCyan else if (isFavorite) AccentRed else Slate700,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (isFavorite) AccentRed else if (isFavFocused) Slate950 else PureWhite
                        )
                    }
                }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        modifier = Modifier
                            .width(135.dp)
                            .aspectRatio(2f / 3f)
                            .border(1.5.dp, Slate700, RoundedCornerShape(16.dp))
                    ) {
                        if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = Slate400,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = PureWhite,
                            lineHeight = 28.sp
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!rating.isNullOrBlank() && rating != "0") {
                                Surface(
                                    color = Color(0x33F59E0B),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B))
                                ) {
                                    Text(
                                        text = "★ $rating",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = GoldStarColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (!releaseDate.isNullOrBlank()) {
                                Surface(
                                    color = Slate850,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Slate700)
                                ) {
                                    Text(
                                        text = releaseDate.take(4),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Slate300,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (!duration.isNullOrBlank()) {
                                Surface(
                                    color = Slate850,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Slate700)
                                ) {
                                    Text(
                                        text = duration,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Slate300,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            parentsGuide?.ageRating?.removePrefix("EST|")?.takeIf { it.isNotBlank() }?.let { cert ->
                                AgeRatingBadge(cert)
                            }

                            if (!originCode.isNullOrBlank()) {
                                OriginCountryBadge(originCode = originCode, isAr = isAr)
                            }
                        }

                        if (genre.isNotBlank()) {
                            Text(
                                text = genre,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentCyan
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val playInteraction = remember { MutableInteractionSource() }
                    val isPlayFocused by playInteraction.collectIsFocusedAsState()

                    Button(
                        onClick = { onPlayMovie(movie) },
                        interactionSource = playInteraction,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlayFocused) PureWhite else AccentCyan,
                            contentColor = Slate950
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp)
                            .focusRequester(playFocusRequester)
                            .border(
                                width = if (isPlayFocused) 3.dp else 0.dp,
                                color = PureWhite,
                                shape = RoundedCornerShape(14.dp)
                            )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "مشاهدة الفيلم" else "Watch Movie",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    val restartInteraction = remember { MutableInteractionSource() }
                    val isRestartFocused by restartInteraction.collectIsFocusedAsState()

                    OutlinedButton(
                        onClick = { onRestartMovie(movie) },
                        interactionSource = restartInteraction,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isRestartFocused) 2.5.dp else 1.dp,
                            color = if (isRestartFocused) AccentCyan else Slate700
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isRestartFocused) Slate800 else Slate900,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAr) "من البداية" else "Restart",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (isLoading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            color = AccentCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isAr) "جاري جلب تفاصيل الفيلم والرقابة الأبوية..." else "Loading movie details & parents guide...",
                            fontSize = 13.sp,
                            color = Slate400
                        )
                    }
                }
            } else {
                item {
                    ParentsGuideCard(
                        guide = parentsGuide ?: ParentsGuideInfo(),
                        isAr = isAr
                    )
                }
            }

            if (!plot.isNullOrBlank()) {
                item {
                    FocusableInfoCard(
                        title = if (isAr) "القصة" else "Storyline",
                        body = plot
                    )
                }
            }

            if (!director.isNullOrBlank() || !cast.isNullOrBlank()) {
                item {
                    FocusableCastDirectorCard(
                        director = director,
                        cast = cast,
                        isAr = isAr
                    )
                }
            }
        }
    }
}

@Composable
private fun AgeRatingBadge(cert: String) {
    val cleanCert = cert.removePrefix("EST|").uppercase()
    val isMature = cleanCert in setOf("R", "NC-17", "TV-MA", "18+", "18", "17+", "16+")
    val badgeColor = if (isMature) Color(0xFFEF4444) else AccentCyan

    Surface(
        color = badgeColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.7f))
    ) {
        Text(
            text = cleanCert,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            color = if (isMature) Color(0xFFFCA5A5) else AccentCyan,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParentsGuideCard(
    guide: ParentsGuideInfo,
    isAr: Boolean
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()

    val isEstimated = guide.ageRating?.startsWith("EST|") == true
    val cleanAgeRating = guide.ageRating?.removePrefix("EST|")?.takeIf { it.isNotBlank() }

    val familySuitability = remember(guide, isAr) {
        val maxSeverity = listOf(
            guide.sexAndNudity,
            guide.violenceAndGore,
            guide.profanity,
            guide.alcoholDrugsSmoking,
            guide.frighteningScenes
        ).maxByOrNull {
            when (it) {
                ParentsGuideSeverity.SEVERE -> 4
                ParentsGuideSeverity.MODERATE -> 3
                ParentsGuideSeverity.MILD -> 2
                ParentsGuideSeverity.NONE -> 1
                ParentsGuideSeverity.UNKNOWN -> 0
            }
        } ?: ParentsGuideSeverity.UNKNOWN

        when (maxSeverity) {
            ParentsGuideSeverity.SEVERE -> if (isAr) "غير مناسب للمشاهدة العائلية" else "Not Suitable for Family"
            ParentsGuideSeverity.MODERATE -> if (isAr) "ينصح بالحذر مع العائلة" else "Parental Guidance Advised"
            ParentsGuideSeverity.MILD -> if (isAr) "مناسب غالباً مع إشراف خفيف" else "Mostly Family Friendly"
            ParentsGuideSeverity.NONE -> if (isAr) "آمن ومناسب للعائلة" else "Family Safe"
            ParentsGuideSeverity.UNKNOWN -> ""
        }
    }

    val categories = remember(guide, isAr) {
        listOf(
            Triple(
                if (isAr) "مشاهد غير لائقة" else "Sex & Nudity",
                guide.sexAndNudity,
                "🔞"
            ),
            Triple(
                if (isAr) "العنف والدموية" else "Violence & Gore",
                guide.violenceAndGore,
                "⚔️"
            ),
            Triple(
                if (isAr) "الألفاظ النابية" else "Profanity",
                guide.profanity,
                "💬"
            ),
            Triple(
                if (isAr) "الكحول والمخدرات" else "Alcohol & Drugs",
                guide.alcoholDrugsSmoking,
                "🍷"
            ),
            Triple(
                if (isAr) "مشاهد مخيفة ومفزعة" else "Frightening Scenes",
                guide.frighteningScenes,
                "😱"
            )
        ).filter { it.second != ParentsGuideSeverity.UNKNOWN }
    }

    val cardHeaderTitle = when {
        categories.isEmpty() -> if (isAr) "الرقابة الأبوية • Parents Guide" else "Parents Guide"
        isEstimated -> if (isAr) "الرقابة الأبوية • تقدير حسب التصنيف" else "Parents Guide • Genre Estimate"
        else -> if (isAr) "الرقابة الأبوية • مراجعة موثقة" else "Parents Guide • Verified Review"
    }

    Surface(
        color = if (isFocused) Slate850 else Slate900.copy(alpha = 0.88f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) AccentCyan else Slate800
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusable(interactionSource = interaction)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = cardHeaderTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                }

                if (familySuitability.isNotBlank() || !cleanAgeRating.isNullOrBlank()) {
                    val headerTag = listOfNotNull(
                        cleanAgeRating?.let { if (isAr) "التصنيف: $it" else "Rated $it" },
                        familySuitability.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")

                    Text(
                        text = headerTag,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Slate300
                    )
                }
            }

            if (categories.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    categories.forEach { (label, severity, emoji) ->
                        ParentsGuidePill(
                            emoji = emoji,
                            label = label,
                            severity = severity,
                            isAr = isAr
                        )
                    }
                }
            } else {
                Text(
                    text = if (isAr) "لم يتوفر تقييم رقابة أبوية مفصل لهذا العمل بعد." else "Detailed parents guide is not available for this title yet.",
                    fontSize = 13.sp,
                    color = Slate400
                )
            }
        }
    }
}

@Composable
private fun ParentsGuidePill(
    emoji: String,
    label: String,
    severity: ParentsGuideSeverity,
    isAr: Boolean
) {
    val (bgColor, borderColor, textColor, severityText) = when (severity) {
        ParentsGuideSeverity.NONE -> Quadruple(
            Color(0x2610B981),
            Color(0xFF10B981),
            Color(0xFF6EE7B7),
            if (isAr) "لا يوجد" else "None"
        )
        ParentsGuideSeverity.MILD -> Quadruple(
            Color(0x26EAB308),
            Color(0xFFEAB308),
            Color(0xFFFDE047),
            if (isAr) "خفيف" else "Mild"
        )
        ParentsGuideSeverity.MODERATE -> Quadruple(
            Color(0x29F97316),
            Color(0xFFF97316),
            Color(0xFFFDBA74),
            if (isAr) "متوسط" else "Moderate"
        )
        ParentsGuideSeverity.SEVERE -> Quadruple(
            Color(0x2EEF4444),
            Color(0xFFEF4444),
            Color(0xFFFCA5A5),
            if (isAr) "مرتفع" else "Severe"
        )
        ParentsGuideSeverity.UNKNOWN -> Quadruple(
            Slate850,
            Slate700,
            Slate300,
            ""
        )
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.75f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            Text(text = emoji, fontSize = 13.sp)
            Text(
                text = "$label:",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = PureWhite
            )
            Text(
                text = severityText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                color = textColor
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

@Composable
private fun FocusableInfoCard(
    title: String,
    body: String
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()

    Surface(
        color = if (isFocused) Slate850 else Slate900.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) AccentCyan else Slate800
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusable(interactionSource = interaction)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AccentCyan
            )
            Text(
                text = body,
                fontSize = 14.sp,
                color = Slate300,
                lineHeight = 22.sp
            )
        }
    }
}

@Composable
private fun FocusableCastDirectorCard(
    director: String?,
    cast: String?,
    isAr: Boolean
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()

    Surface(
        color = if (isFocused) Slate850 else Slate900.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) AccentCyan else Slate800
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusable(interactionSource = interaction)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            if (!director.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAr) "المخرج" else "Director",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                    Text(
                        text = director,
                        fontSize = 14.sp,
                        color = PureWhite
                    )
                }
            }

            if (!cast.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAr) "طاقم التمثيل" else "Cast",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                    Text(
                        text = cast,
                        fontSize = 14.sp,
                        color = Slate300,
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }
}

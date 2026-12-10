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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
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

    val currentSeason = details.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: details.seasons.firstOrNull()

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
                    .height(280.dp)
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
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Slate900.copy(alpha = 0.85f))
                            .border(1.dp, Slate700, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.back,
                            tint = PureWhite
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = details.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        modifier = Modifier
                            .width(115.dp)
                            .aspectRatio(2f / 3f)
                            .border(1.dp, Slate700, RoundedCornerShape(14.dp))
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
                                    modifier = Modifier.size(38.dp)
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
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = PureWhite,
                            lineHeight = 26.sp
                        )

                        if (!details.rating.isNullOrBlank() && details.rating != "0") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = GoldStarColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = details.rating,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GoldStarColor
                                )
                            }
                        }

                        if (!details.plot.isNullOrBlank()) {
                            Text(
                                text = details.plot,
                                fontSize = 13.sp,
                                color = Slate300,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }

            if (details.seasons.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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

            val episodes = currentSeason?.episodes.orEmpty()
            items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}_${it.id}" }) { episode ->
                EpisodeRowCard(
                    episode = episode,
                    isAr = isAr,
                    onClick = { onPlayEpisode(episode) }
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: SeriesEpisode,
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

    Surface(
        color = if (isFocused) Slate800 else Slate900,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) AccentCyan else Slate800
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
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
                    .background(if (isFocused) AccentCyan else Slate850)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = if (isFocused) Slate950 else AccentCyan,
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
    val genre = details?.genre?.takeIf { it.isNotBlank() } ?: movie.group
    val rating = details?.rating?.takeIf { it.isNotBlank() } ?: movie.rating
    val releaseDate = details?.releaseDate?.takeIf { it.isNotBlank() }
    val duration = details?.duration?.takeIf { it.isNotBlank() }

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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Slate900.copy(alpha = 0.85f))
                        .border(1.dp, Slate700, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.back,
                        tint = PureWhite
                    )
                }

                IconButton(
                    onClick = { onToggleFavorite(movie) },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Slate900.copy(alpha = 0.85f))
                        .border(1.dp, if (isFavorite) AccentRed else Slate700, CircleShape)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) AccentRed else PureWhite
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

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

            Spacer(modifier = Modifier.height(20.dp))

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

            Spacer(modifier = Modifier.height(22.dp))

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = AccentCyan,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (isAr) "جاري جلب تفاصيل الفيلم..." else "Loading movie details...",
                        fontSize = 13.sp,
                        color = Slate400
                    )
                }
            }

            if (!plot.isNullOrBlank()) {
                Surface(
                    color = Slate900.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Slate800),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = if (isAr) "القصة" else "Storyline",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan
                        )
                        Text(
                            text = plot,
                            fontSize = 14.sp,
                            color = Slate300,
                            lineHeight = 22.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (!director.isNullOrBlank() || !cast.isNullOrBlank()) {
                Surface(
                    color = Slate900.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Slate800),
                    modifier = Modifier.fillMaxWidth()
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

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

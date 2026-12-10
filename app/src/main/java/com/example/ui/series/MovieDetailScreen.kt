package com.example.ui.movies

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.data.MovieDetailsInfo
import com.example.model.IptvItem
import com.example.ui.locale.LocalAppLanguage
import com.example.ui.locale.LocalAppStrings
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import com.example.util.LocalIsTelevision
import java.util.Locale

private val MovieAccent = Color(0xFF9D4EDD)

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
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isAr = LocalAppLanguage.current == "ar"
    val isTv = LocalIsTelevision.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || isTv

    val posPrefs = remember { context.getSharedPreferences("hypnostream_playback_positions", Context.MODE_PRIVATE) }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(movie?.id) {
        try {
            playFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060911))
    ) {
        if (movie == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MovieAccent)
            }
        } else {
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

            val savedPosMs = remember(movie.id, movie.streamUrl) {
                val byId = posPrefs.getLong(movie.id, 0L)
                if (byId > 0L) byId else posPrefs.getLong(movie.streamUrl, 0L)
            }
            val hasResume = savedPosMs > 5_000L

            // 1. خلفية البوستر السينمائية الكاملة
            if (!backdropUrl.isNullOrBlank()) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 2. التدرجات الداكنة لوضوح النصوص
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x88060911),
                                Color(0xB8060911),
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
                                Color(0xE0060911),
                                Color(0x88060911),
                                Color(0xB3060911)
                            )
                        )
                    )
            )

            // 3. محتوى الصفحة السينمائي
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (isLandscape) 34.dp else 18.dp,
                        vertical = if (isLandscape) 20.dp else 14.dp
                    )
            ) {
                // الشريط العلوي: زر الرجوع + شارة MOVIE
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MovieCircleButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.back,
                        onClick = onBack
                    )

                    Surface(
                        color = Color(0x339D4EDD),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MovieAccent.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = if (isAr) "فيلم" else "MOVIE",
                            color = Color(0xFFD8B4FE),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }

                    if (isLoading) {
                        CircularProgressIndicator(
                            color = MovieAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isLandscape) 18.dp else 14.dp))

                if (isLandscape) {
                    // تخطيط التلفزيون و DeX والجوال بالعرض
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // بوستر الفيلم الجانبي
                        MoviePosterCard(
                            posterUrl = posterUrl,
                            title = title,
                            savedPosMs = savedPosMs,
                            modifier = Modifier
                                .width(175.dp)
                                .aspectRatio(2f / 3f)
                        )

                        // تفاصيل الفيلم + الأزرار + الممثلين والقصة
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = title,
                                    color = PureWhite,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 35.sp,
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

                            MovieMetadataRow(
                                releaseDate = releaseDate,
                                duration = duration,
                                rating = rating,
                                genre = genre
                            )

                            // شريط أزرار التشغيل والمفضلة
                            MovieActionButtonsRow(
                                movie = movie,
                                hasResume = hasResume,
                                savedPosMs = savedPosMs,
                                isFavorite = isFavorite,
                                isAr = isAr,
                                playFocusRequester = playFocusRequester,
                                onPlay = { onPlayMovie(movie) },
                                onRestart = { onRestartMovie(movie) },
                                onToggleFavorite = { onToggleFavorite(movie) }
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // القصة والممثلين والمخرج
                            MovieStoryAndCastSection(
                                plot = plot,
                                cast = cast,
                                director = director,
                                isAr = isAr
                            )
                        }
                    }
                } else {
                    // تخطيط الجوال بالطول (Portrait)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            MoviePosterCard(
                                posterUrl = posterUrl,
                                title = title,
                                savedPosMs = savedPosMs,
                                modifier = Modifier
                                    .width(115.dp)
                                    .aspectRatio(2f / 3f)
                            )

                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = title,
                                    color = PureWhite,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 26.sp
                                )

                                MovieMetadataRow(
                                    releaseDate = releaseDate,
                                    duration = duration,
                                    rating = rating,
                                    genre = genre
                                )
                            }
                        }

                        MovieActionButtonsRow(
                            movie = movie,
                            hasResume = hasResume,
                            savedPosMs = savedPosMs,
                            isFavorite = isFavorite,
                            isAr = isAr,
                            playFocusRequester = playFocusRequester,
                            onPlay = { onPlayMovie(movie) },
                            onRestart = { onRestartMovie(movie) },
                            onToggleFavorite = { onToggleFavorite(movie) }
                        )

                        MovieStoryAndCastSection(
                            plot = plot,
                            cast = cast,
                            director = director,
                            isAr = isAr
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MoviePosterCard(
    posterUrl: String?,
    title: String,
    savedPosMs: Long,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Slate900)
            .border(1.5.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp))
    ) {
        if (!posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = posterUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Movie,
                contentDescription = null,
                tint = Slate400,
                modifier = Modifier.size(48.dp)
            )
        }

        if (savedPosMs > 5_000L) {
            val progress = (savedPosMs / (110f * 60_000f)).coerceIn(0.08f, 0.95f)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color(0x66000000))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(Color(0xFF38BDF8))
                )
            }
        }
    }
}

@Composable
private fun MovieMetadataRow(
    releaseDate: String?,
    duration: String?,
    rating: String?,
    genre: String?
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!releaseDate.isNullOrBlank()) {
            Text(
                text = releaseDate.take(10),
                color = Slate300,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (!duration.isNullOrBlank()) {
            Text(
                text = "• $duration",
                color = Slate300,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!rating.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color(0xFFFACC15),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = rating,
                    color = PureWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (!genre.isNullOrBlank()) {
            Text(
                text = genre,
                color = Color(0xFFD8B4FE),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MovieActionButtonsRow(
    movie: IptvItem,
    hasResume: Boolean,
    savedPosMs: Long,
    isFavorite: Boolean,
    isAr: Boolean,
    playFocusRequester: FocusRequester,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val playLabel = when {
            hasResume && isAr -> "متابعة المشاهدة (${formatMovieTime(savedPosMs)})"
            hasResume -> "CONTINUE PLAY (${formatMovieTime(savedPosMs)})"
            isAr -> "تشغيل الفيلم"
            else -> "PLAY MOVIE"
        }

        MoviePrimaryButton(
            text = playLabel,
            focusRequester = playFocusRequester,
            onClick = onPlay
        )

        if (hasResume) {
            MovieCircleButton(
                icon = Icons.Default.Refresh,
                contentDescription = if (isAr) "من البداية" else "Start from Beginning",
                onClick = onRestart
            )
        }

        MovieCircleButton(
            icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = if (isAr) "المفضلة" else "Favorite",
            iconTint = if (isFavorite) AccentRed else PureWhite,
            isActive = isFavorite,
            onClick = onToggleFavorite
        )
    }
}

@Composable
private fun MovieStoryAndCastSection(
    plot: String?,
    cast: String?,
    director: String?,
    isAr: Boolean
) {
    Surface(
        color = Color(0x880B1120),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0x26FFFFFF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            if (!plot.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAr) "القصة" else "Storyline",
                        color = Color(0xFFD8B4FE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = plot,
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            if (!director.isNullOrBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isAr) "المخرج:" else "Director:",
                        color = Color(0xFFD8B4FE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = director,
                        color = PureWhite,
                        fontSize = 13.sp
                    )
                }
            }

            if (!cast.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAr) "الممثلون (Cast)" else "Cast & Stars",
                        color = Color(0xFFD8B4FE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = cast,
                        color = Slate300,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            if (plot.isNullOrBlank() && director.isNullOrBlank() && cast.isNullOrBlank()) {
                Text(
                    text = if (isAr) "اضغط على تشغيل الفيلم لبدء المشاهدة بجودة عالية." else "Press Play Movie to start streaming.",
                    color = Slate300,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun MoviePrimaryButton(
    text: String,
    focusRequester: FocusRequester,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
        label = "moviePlayScale"
    )

    Surface(
        color = if (isFocused) PureWhite else MovieAccent,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) AccentCyan else Color(0x66FFFFFF)
        ),
        modifier = Modifier
            .focusRequester(focusRequester)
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
            modifier = Modifier.padding(horizontal = 22.dp)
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
private fun MovieCircleButton(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color = PureWhite,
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
                    isActive -> Color(0x33EF4444)
                    else -> Color(0x991E293B)
                }
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    isFocused -> AccentCyan
                    isActive -> AccentRed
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
            tint = if (isFocused) Slate950 else iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun formatMovieTime(millis: Long): String {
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

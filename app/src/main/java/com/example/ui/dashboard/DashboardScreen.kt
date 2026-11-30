package com.example.ui.dashboard

import android.content.Context
import android.widget.ImageView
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.model.IptvItem
import com.example.model.IptvSource
import com.example.model.IptvType
import com.example.ui.DonationDialog
import com.example.ui.Screen
import com.example.ui.SupportDeveloperIconChip
import com.example.ui.components.LanguageToggleButton
import com.example.ui.locale.LocalAppLanguage
import com.example.ui.locale.LocalAppStrings
import com.example.ui.locale.LocalMiniPlayerActive
import com.example.ui.locale.isRtlLanguage
import com.example.ui.sources.SubscriptionExpiryDialog
import com.example.ui.sources.SubscriptionReminderManager
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate850
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import java.util.Locale

// Ambient Glow Accent Colors for Dark Glassmorphism
private val LiveTvAccent = Color(0xFFFF6B35)
private val MoviesAccent = Color(0xFF8B5CF6)
private val SeriesAccent = Color(0xFF00E5FF)
private val HistoryAccent = Color(0xFF10B981)

@Composable
fun DashboardScreen(
    activeSource: IptvSource?,
    liveCount: Int,
    moviesCount: Int,
    seriesCount: Int,
    favorites: List<IptvItem>,
    recentlyWatched: List<IptvItem>,
    onNavigate: (Screen) -> Unit,
    onPlayItem: (IptvItem) -> Unit,
    onToggleLanguage: () -> Unit = {},
    onSelectLanguage: ((String) -> Unit)? = null,
    isRefreshing: Boolean = false,
    statusMessage: String? = null,
    onRefreshSource: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val currentLanguage = LocalAppLanguage.current
    val isAr = currentLanguage == "ar"
    val isRtl = isRtlLanguage(currentLanguage)
    val context = LocalContext.current
    val isMiniPlayerActive = LocalMiniPlayerActive.current
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    var showDonationDialog by remember { mutableStateOf(false) }

    var activeReminder by remember(activeSource?.id, activeSource?.expirationDate) {
        mutableStateOf(SubscriptionReminderManager.checkReminder(context, activeSource))
    }

    val positionPrefs = remember {
        context.getSharedPreferences("hypnostream_playback_positions", Context.MODE_PRIVATE)
    }

    val continueWatchingItems = remember(recentlyWatched) {
        recentlyWatched.filter { it.type != IptvType.LIVE_TV }.take(12)
    }

    val historyCount = remember(recentlyWatched) {
        recentlyWatched.count { it.type != IptvType.LIVE_TV }
    }

    val historyTitle = strings.historyTitle
    val historySubtitle = strings.historySubtitle
    val historyCountText = "%,d %s".format(Locale.US, historyCount, strings.savedTitles)
    val historyBadge = strings.historyBadge

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF060B16),
                            Slate950,
                            Color(0xFF03060E)
                        )
                    )
                )
        ) {
            val isTv = com.example.util.LocalIsTelevision.current
            val isWideScreen = maxWidth >= 600.dp || isTv

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("dashboard_screen"),
                contentPadding = PaddingValues(bottom = if (isMiniPlayerActive) 160.dp else 80.dp)
            ) {
                item {
                    DashboardHeader(
                        activeSource = activeSource,
                        onOpenSources = { onNavigate(Screen.SOURCES) },
                        onOpenDonation = { showDonationDialog = true },
                        onToggleLanguage = onToggleLanguage,
                        onSelectLanguage = onSelectLanguage
                    )
                }

                item {
                    SourceInfoBanner(
                        activeSource = activeSource,
                        isRefreshing = isRefreshing,
                        statusMessage = statusMessage,
                        onRefreshSource = onRefreshSource,
                        onSwitchSource = { onNavigate(Screen.SOURCES) }
                    )
                }

                item {
                    Text(
                        text = strings.exploreEntertainment,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = Slate400,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }

                if (isWideScreen) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(236.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                GlassAmbientCard(
                                    title = strings.liveTv,
                                    subtitle = strings.liveTvSubtitle,
                                    countText = "%,d %s".format(Locale.US, liveCount, strings.channelsAvailable),
                                    icon = Icons.Default.LiveTv,
                                    accentColor = LiveTvAccent,
                                    testTag = "card_tv_channels",
                                    badgeText = strings.liveStreamingBadge,
                                    isLandscapeCard = true,
                                    isHeroCard = true,
                                    customHeight = 236.dp,
                                    onClick = { onNavigate(Screen.LIVE_CHANNELS) },
                                    modifier = Modifier.weight(1.15f)
                                )

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    GlassAmbientCard(
                                        title = strings.movies,
                                        subtitle = strings.moviesSubtitle,
                                        countText = "%,d %s".format(Locale.US, moviesCount, strings.vodTitles),
                                        icon = Icons.Default.Movie,
                                        accentColor = MoviesAccent,
                                        testTag = "card_movies",
                                        badgeText = strings.cinemaVodBadge,
                                        isLandscapeCard = true,
                                        customHeight = 111.dp,
                                        onClick = { onNavigate(Screen.MOVIES) },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    GlassAmbientCard(
                                        title = strings.series,
                                        subtitle = strings.seriesSubtitle,
                                        countText = "%,d %s".format(Locale.US, seriesCount, strings.showsCatalog),
                                        icon = Icons.Default.VideoLibrary,
                                        accentColor = SeriesAccent,
                                        testTag = "card_series",
                                        badgeText = strings.episodicTvBadge,
                                        isLandscapeCard = true,
                                        customHeight = 111.dp,
                                        onClick = { onNavigate(Screen.SERIES) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            GlassAmbientCard(
                                title = historyTitle,
                                subtitle = historySubtitle,
                                countText = historyCountText,
                                icon = Icons.Default.History,
                                accentColor = HistoryAccent,
                                testTag = "card_history",
                                badgeText = historyBadge,
                                isLandscapeCard = true,
                                customHeight = 84.dp,
                                isCompactStrip = true,
                                onClick = { onNavigate(Screen.HISTORY) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    item {
                        GlassAmbientCard(
                            title = strings.liveTv,
                            subtitle = strings.liveTvSubtitle,
                            countText = "%,d %s".format(Locale.US, liveCount, strings.channelsAvailable),
                            icon = Icons.Default.LiveTv,
                            accentColor = LiveTvAccent,
                            testTag = "card_tv_channels",
                            badgeText = strings.liveStreamingBadge,
                            isLandscapeCard = false,
                            isHeroCard = true,
                            customHeight = 152.dp,
                            onClick = { onNavigate(Screen.LIVE_CHANNELS) }
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlassAmbientCard(
                                title = strings.movies,
                                subtitle = strings.moviesSubtitle,
                                countText = "%,d %s".format(Locale.US, moviesCount, strings.vodTitles),
                                icon = Icons.Default.Movie,
                                accentColor = MoviesAccent,
                                testTag = "card_movies",
                                badgeText = strings.cinemaVodBadge,
                                isLandscapeCard = true,
                                customHeight = 132.dp,
                                onClick = { onNavigate(Screen.MOVIES) },
                                modifier = Modifier.weight(1f)
                            )

                            GlassAmbientCard(
                                title = strings.series,
                                subtitle = strings.seriesSubtitle,
                                countText = "%,d %s".format(Locale.US, seriesCount, strings.showsCatalog),
                                icon = Icons.Default.VideoLibrary,
                                accentColor = SeriesAccent,
                                testTag = "card_series",
                                badgeText = strings.episodicTvBadge,
                                isLandscapeCard = true,
                                customHeight = 132.dp,
                                onClick = { onNavigate(Screen.SERIES) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        GlassAmbientCard(
                            title = historyTitle,
                            subtitle = historySubtitle,
                            countText = historyCountText,
                            icon = Icons.Default.History,
                            accentColor = HistoryAccent,
                            testTag = "card_history",
                            badgeText = historyBadge,
                            isLandscapeCard = false,
                            customHeight = 84.dp,
                            isCompactStrip = true,
                            onClick = { onNavigate(Screen.HISTORY) }
                        )
                    }
                }

                // Continue Watching Rail
                if (continueWatchingItems.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        SectionHeader(
                            icon = Icons.Default.History,
                            title = strings.continueWatching,
                            count = continueWatchingItems.size,
                            accentColor = AccentCyan,
                            actionLabel = if (isAr) "عرض الكل" else "View All",
                            onActionClick = { onNavigate(Screen.HISTORY) }
                        )
                        HorizontalItemList(
                            items = continueWatchingItems,
                            showProgress = true,
                            getSavedPositionMs = { item ->
                                positionPrefs.getLong("resume_${item.id}_${item.streamUrl.hashCode()}", 0L)
                            },
                            onPlayItem = onPlayItem
                        )
                    }
                }

                // Favorites Row
                if (favorites.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        SectionHeader(
                            icon = Icons.Default.Favorite,
                            title = strings.favoriteChannelsAndShows,
                            count = favorites.size,
                            accentColor = Color(0xFFEF4444)
                        )
                        HorizontalItemList(
                            items = favorites,
                            onPlayItem = onPlayItem
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(70.dp))
                }
            }

            if (showDonationDialog) {
                DonationDialog(
                    onDismiss = { showDonationDialog = false }
                )
            }

            activeReminder?.let { reminder ->
                activeSource?.let { src ->
                    SubscriptionExpiryDialog(
                        source = src,
                        reminder = reminder,
                        onDismiss = {
                            SubscriptionReminderManager.dismissReminder(context, src, reminder)
                            activeReminder = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun DashboardHeader(
    activeSource: IptvSource?,
    onOpenSources: () -> Unit,
    onOpenDonation: () -> Unit = {},
    onToggleLanguage: () -> Unit = {},
    onSelectLanguage: ((String) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val strings = LocalAppStrings.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .displayCutoutPadding()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(ctx.packageManager.getApplicationIcon(ctx.applicationInfo))
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "HypnoStream",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = PureWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.modernIptvPlayer,
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate400,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SupportDeveloperIconChip(
                onClick = onOpenDonation
            )

            LanguageToggleButton(
                onToggleLanguage = onToggleLanguage,
                onSelectLanguage = onSelectLanguage
            )

            IconButton(
                onClick = onOpenSources,
                interactionSource = interactionSource,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) AccentCyan else Slate900.copy(alpha = 0.85f))
                    .border(
                        width = if (isFocused) 2.5.dp else 1.dp,
                        color = if (isFocused) PureWhite else Slate700.copy(alpha = 0.7f),
                        shape = CircleShape
                    )
                    .focusable(interactionSource = interactionSource)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            onOpenSources()
                            true
                        } else false
                    }
                    .testTag("btn_sources_config")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = strings.settings,
                    tint = if (isFocused) Slate950 else AccentCyan,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun SourceInfoBanner(
    activeSource: IptvSource?,
    isRefreshing: Boolean = false,
    statusMessage: String? = null,
    onRefreshSource: () -> Unit = {},
    onSwitchSource: () -> Unit
) {
    val switchInteraction = remember { MutableInteractionSource() }
    val isSwitchFocused by switchInteraction.collectIsFocusedAsState()

    val refreshInteraction = remember { MutableInteractionSource() }
    val isRefreshFocused by refreshInteraction.collectIsFocusedAsState()

    val strings = LocalAppStrings.current
    val currentLanguage = LocalAppLanguage.current
    val isAr = currentLanguage == "ar"
    val isRtl = isRtlLanguage(currentLanguage)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0x33FFFFFF),
                        Slate800,
                        Color(0x2200E5FF)
                    )
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("source_info_banner"),
        color = Color(0xCC0D1424),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSwitchSource() }
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (activeSource != null) AccentEmerald else Slate600)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = activeSource?.name ?: strings.disconnected,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isRefreshing -> statusMessage ?: if (isAr) "جاري تحديث القائمة..." else "Updating playlist..."
                            !statusMessage.isNullOrBlank() -> statusMessage
                            else -> activeSource?.statusText ?: strings.noActiveSourceHint
                        },
                        fontSize = 11.sp,
                        color = if (isRefreshing) AccentCyan else Slate400,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeSource != null) {
                    Surface(
                        onClick = { if (!isRefreshing) onRefreshSource() },
                        enabled = !isRefreshing,
                        interactionSource = refreshInteraction,
                        color = if (isRefreshFocused) AccentCyan else AccentCyan.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isRefreshFocused) 2.dp else 1.dp,
                            color = if (isRefreshFocused) PureWhite else AccentCyan.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp &&
                                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                                ) {
                                    if (!isRefreshing) onRefreshSource()
                                    true
                                } else false
                            }
                            .testTag("btn_refresh_active_source")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp,
                                    color = if (isRefreshFocused) Slate950 else AccentCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = strings.updatePlaylist,
                                    tint = if (isRefreshFocused) Slate950 else AccentCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = strings.updatePlaylist,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRefreshFocused) Slate950 else AccentCyan
                            )
                        }
                    }
                }

                Surface(
                    onClick = onSwitchSource,
                    interactionSource = switchInteraction,
                    color = if (isSwitchFocused) AccentCyan else Color(0xFF151F34),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSwitchFocused) 2.dp else 1.dp,
                        color = if (isSwitchFocused) PureWhite else Color(0x28FFFFFF)
                    ),
                    modifier = Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                            ) {
                                onSwitchSource()
                                true
                            } else false
                        }
                        .testTag("btn_switch_active_source")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (activeSource != null) strings.switchSource else strings.configure,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSwitchFocused) Slate950 else AccentCyan
                        )
                        Icon(
                            imageVector = if (isRtl) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = if (isSwitchFocused) Slate950 else AccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GlassAmbientCard(
    title: String,
    subtitle: String,
    countText: String,
    icon: ImageVector,
    accentColor: Color,
    testTag: String,
    badgeText: String,
    isLandscapeCard: Boolean,
    isHeroCard: Boolean = false,
    isCompactStrip: Boolean = false,
    customHeight: Dp? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isRtl = isRtlLanguage(LocalAppLanguage.current)

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.032f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "glassCardScale"
    )

    val cardHeight = customHeight ?: if (isLandscapeCard) 150.dp else 134.dp
    val paddingModifier = if (isLandscapeCard) {
        modifier
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    }

    val glassBaseGradient = Brush.linearGradient(
        colors = listOf(
            Color(0xE611192E),
            Color(0xF20A101F),
            Color(0xFA070B16)
        )
    )

    val borderBrush = if (isFocused) {
        Brush.linearGradient(
            colors = listOf(PureWhite, accentColor, PureWhite)
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.50f),
                Color(0x26FFFFFF),
                accentColor.copy(alpha = 0.22f)
            )
        )
    }

    Card(
        modifier = paddingModifier
            .height(cardHeight)
            .scale(scale)
            .shadow(
                elevation = if (isFocused) 20.dp else 6.dp,
                shape = RoundedCornerShape(22.dp),
                spotColor = if (isFocused) accentColor else Color(0x66000000),
                ambientColor = if (isFocused) accentColor else Color.Transparent
            )
            .border(
                width = if (isFocused) 2.5.dp else 1.2.dp,
                brush = borderBrush,
                shape = RoundedCornerShape(22.dp)
            )
            .clip(RoundedCornerShape(22.dp))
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
            .testTag(testTag),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(glassBaseGradient)
                .drawBehind {
                    // Primary ambient radial glow from top-end corner
                    val glowRadius = size.maxDimension * (if (isHeroCard) 0.78f else 0.68f)
                    val glowCenter = Offset(
                        x = if (isRtl) size.width * 0.14f else size.width * 0.86f,
                        y = size.height * 0.22f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isFocused) 0.36f else 0.22f),
                                accentColor.copy(alpha = if (isFocused) 0.12f else 0.06f),
                                Color.Transparent
                            ),
                            center = glowCenter,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = glowCenter
                    )

                    // Subtle secondary bottom-start ambient tint
                    val secondaryCenter = Offset(
                        x = if (isRtl) size.width * 0.88f else size.width * 0.12f,
                        y = size.height * 0.92f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.10f),
                                Color.Transparent
                            ),
                            center = secondaryCenter,
                            radius = size.maxDimension * 0.45f
                        ),
                        radius = size.maxDimension * 0.45f,
                        center = secondaryCenter
                    )
                }
                .padding(if (isCompactStrip) 14.dp else if (isHeroCard) 22.dp else 16.dp)
        ) {
            // Subtle watermark icon in background
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.copy(alpha = if (isFocused) 0.14f else 0.08f),
                modifier = Modifier
                    .size(if (isCompactStrip) 64.dp else if (isHeroCard) 136.dp else 86.dp)
                    .align(Alignment.CenterEnd)
            )

            if (isCompactStrip) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$countText • $subtitle",
                                fontSize = 11.sp,
                                color = Slate300,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .border(1.dp, accentColor.copy(alpha = 0.40f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                        }
                        Icon(
                            imageVector = if (isRtl) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                            contentDescription = "Open",
                            tint = if (isFocused) PureWhite else accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isHeroCard) 48.dp else 38.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(accentColor.copy(alpha = 0.18f))
                                    .border(
                                        width = 1.dp,
                                        color = accentColor.copy(alpha = 0.50f),
                                        shape = RoundedCornerShape(13.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(if (isHeroCard) 26.dp else 20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = title,
                                    fontSize = if (isHeroCard) 23.sp else 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = PureWhite,
                                    letterSpacing = 0.3.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = countText,
                                    fontSize = if (isHeroCard) 12.sp else 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accentColor,
                                    maxLines = 1
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .border(1.dp, accentColor.copy(alpha = 0.40f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            if (isHeroCard) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AccentRed)
                                )
                            }
                            Text(
                                text = badgeText,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = subtitle,
                            fontSize = if (isHeroCard) 12.sp else 10.5.sp,
                            color = Slate300,
                            maxLines = if (isHeroCard) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(if (isHeroCard) 34.dp else 26.dp)
                                .clip(CircleShape)
                                .background(if (isFocused) accentColor else accentColor.copy(alpha = 0.18f))
                                .border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isRtl) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                                contentDescription = "Open",
                                tint = if (isFocused) Slate950 else PureWhite,
                                modifier = Modifier.size(if (isHeroCard) 20.dp else 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    icon: ImageVector,
    title: String,
    count: Int,
    accentColor: Color,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val actionInteraction = remember { MutableInteractionSource() }
    val isActionFocused by actionInteraction.collectIsFocusedAsState()
    val isRtl = isRtlLanguage(LocalAppLanguage.current)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PureWhite
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Slate800)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$count",
                    fontSize = 11.sp,
                    color = Slate300,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (actionLabel != null && onActionClick != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActionFocused) AccentCyan else Slate850)
                    .border(
                        width = if (isActionFocused) 2.dp else 1.dp,
                        color = if (isActionFocused) PureWhite else Slate700,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .focusable(interactionSource = actionInteraction)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            onActionClick()
                            true
                        } else false
                    }
                    .clickable(interactionSource = actionInteraction, indication = null, onClick = onActionClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActionFocused) Slate950 else AccentCyan
                )
                Icon(
                    imageVector = if (isRtl) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = if (isActionFocused) Slate950 else AccentCyan,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun HorizontalItemList(
    items: List<IptvItem>,
    showProgress: Boolean = false,
    getSavedPositionMs: ((IptvItem) -> Long)? = null,
    onPlayItem: (IptvItem) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(items, key = { it.id }) { item ->
            val savedPosMs = remember(item.id, showProgress) {
                if (showProgress) getSavedPositionMs?.invoke(item) ?: 0L else 0L
            }
            ItemMiniCard(
                item = item,
                showProgress = showProgress,
                savedPositionMs = savedPosMs,
                onClick = { onPlayItem(item) }
            )
        }
    }
}

@Composable
fun ItemMiniCard(
    item: IptvItem,
    showProgress: Boolean = false,
    savedPositionMs: Long = 0L,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
        label = "itemMiniScale"
    )

    val progressFraction = remember(savedPositionMs, item.type) {
        if (savedPositionMs <= 5_000L) {
            0.18f
        } else {
            val estimatedTotalMs = if (item.type == IptvType.SERIES) 45 * 60_000L else 110 * 60_000L
            (savedPositionMs.toFloat() / estimatedTotalMs.toFloat()).coerceIn(0.08f, 0.94f)
        }
    }

    val resumeTimeBadge = remember(savedPositionMs) {
        if (savedPositionMs > 5_000L) {
            val totalSeconds = savedPositionMs / 1000L
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            val hours = minutes / 60L
            if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60L, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        } else null
    }

    Card(
        modifier = Modifier
            .width(170.dp)
            .height(118.dp)
            .scale(scale)
            .shadow(
                elevation = if (isFocused) 12.dp else 2.dp,
                shape = RoundedCornerShape(14.dp),
                spotColor = if (isFocused) AccentCyan else Color.Transparent
            )
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (isFocused) 3.dp else 1.dp,
                color = if (isFocused) PureWhite else Slate800,
                shape = RoundedCornerShape(14.dp)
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
            .testTag("mini_card_${item.id}"),
        colors = CardDefaults.cardColors(containerColor = Slate900),
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!item.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.logoUrl,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC090D16), Slate950)
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Slate850)
                )
            }

            if (showProgress && resumeTimeBadge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC030917))
                        .border(1.dp, AccentCyan.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "▶ $resumeTimeBadge",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) AccentCyan else Color(0x99000000))
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = if (isFocused) Slate950 else PureWhite,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = if (showProgress) 10.dp else 8.dp)
            ) {
                Text(
                    text = item.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.group,
                    fontSize = 10.sp,
                    color = Slate300,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showProgress) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Slate800)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .fillMaxHeight()
                            .background(AccentCyan)
                    )
                }
            }
        }
    }
}

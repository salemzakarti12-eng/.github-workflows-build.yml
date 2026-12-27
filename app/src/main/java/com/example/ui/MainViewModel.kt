package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.IptvRepository
import com.example.data.MovieDetailsInfo
import com.example.model.CategoryInfo
import com.example.model.IptvItem
import com.example.model.IptvSource
import com.example.model.IptvType
import com.example.model.PlayerUiState
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SourceType
import com.example.parser.XtreamCodesClient
import com.example.player.ExoPlayerManager
import com.example.ui.locale.getAppStrings
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Screen {
    DASHBOARD,
    LIVE_CHANNELS,
    EPG_GUIDE,
    MOVIES,
    MOVIE_DETAIL,
    SERIES,
    SERIES_DETAIL,
    SOURCES,
    HISTORY,
    PLAYER,
    MULTI_VIEW
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository = IptvRepository(application)
    val playerManager = ExoPlayerManager(application, viewModelScope)
    private val xtreamStatusChecker = XtreamCodesClient()
    private var connectionCheckJob: Job? = null

    private val _currentScreen = MutableStateFlow(Screen.DASHBOARD)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _lastBrowseScreen = MutableStateFlow(Screen.DASHBOARD)
    val lastBrowseScreen: StateFlow<Screen> = _lastBrowseScreen.asStateFlow()

    private val _screenHistory = mutableListOf<Screen>()

    private val _multiViewInitialChannel = MutableStateFlow<IptvItem?>(null)
    val multiViewInitialChannel: StateFlow<IptvItem?> = _multiViewInitialChannel.asStateFlow()

    private val _connectionWarningMessage = MutableStateFlow<String?>(null)
    val connectionWarningMessage: StateFlow<String?> = _connectionWarningMessage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _isCategoryItemsOpen = MutableStateFlow(false)
    val isCategoryItemsOpen: StateFlow<Boolean> = _isCategoryItemsOpen.asStateFlow()

    private val _displayLimit = MutableStateFlow(120)
    val displayLimit: StateFlow<Int> = _displayLimit.asStateFlow()

    val sources: StateFlow<List<IptvSource>> = repository.sources
    val activeSource: StateFlow<IptvSource?> = repository.activeSource
    val totalLiveCount: StateFlow<Int> = repository.totalLiveCount
    val totalMoviesCount: StateFlow<Int> = repository.totalMoviesCount
    val totalSeriesCount: StateFlow<Int> = repository.totalSeriesCount

    val liveCategories: StateFlow<List<CategoryInfo>> = repository.liveCategories
    val movieCategories: StateFlow<List<CategoryInfo>> = repository.movieCategories
    val seriesCategories: StateFlow<List<CategoryInfo>> = repository.seriesCategories

    val favorites: StateFlow<Set<String>> = repository.favorites
    val recentlyWatched: StateFlow<List<IptvItem>> = repository.recentlyWatched
    val isLoading: StateFlow<Boolean> = repository.isLoading
    val statusMessage: StateFlow<String?> = repository.statusMessage
    val playerUiState: StateFlow<PlayerUiState> = playerManager.uiState
    val currentLanguage: StateFlow<String> = repository.appLanguage

    init {
        playerManager.onMovieEnded = { endedMovie ->
            onMoviePlaybackCompleted(endedMovie)
        }

        playerManager.onProgressSyncToCloud = { item, positionMs, durationMs ->
            repository.savePlaybackProgress(item, positionMs, durationMs)
        }
        playerManager.onQueryCloudProgress = { item ->
            repository.getPlaybackProgress(item)?.positionMs
        }

        viewModelScope.launch {
            var lastCheckedError: String? = null
            var lastEndedMovieId: String? = null
            playerUiState.collect { state ->
                val err = state.errorMessage
                if (err != null && err != lastCheckedError) {
                    lastCheckedError = err
                    verifyConcurrentUsage(isMultiView = false, delayMs = 250L)
                } else if (err == null) {
                    lastCheckedError = null
                }

                val current = state.currentItem
                if (current == null || state.isPlaying) {
                    lastEndedMovieId = null
                } else if (
                    current.type == IptvType.MOVIE &&
                    err == null &&
                    !state.isBuffering &&
                    state.durationMs > 10_000L &&
                    state.currentPositionMs >= (state.durationMs - 1_200L) &&
                    lastEndedMovieId != current.id
                ) {
                    lastEndedMovieId = current.id
                    onMoviePlaybackCompleted(current)
                }
            }
        }
    }

    fun onMoviePlaybackCompleted(movie: IptvItem) {
        val movieItem = movie.copy(type = IptvType.MOVIE)
        _selectedMovie.value = movieItem
        playerManager.stop()
        _connectionWarningMessage.value = null
        if (_currentScreen.value == Screen.PLAYER) {
            _screenHistory.removeLastOrNull()
        }
        _currentScreen.value = Screen.MOVIE_DETAIL
    }

    fun dismissConnectionWarning() {
        _connectionWarningMessage.value = null
    }

    private fun verifyConcurrentUsage(isMultiView: Boolean = false, delayMs: Long = 1600L) {
        val src = activeSource.value ?: return
        if (src.type != SourceType.XTREAM_CODES) return
        val strings = getAppStrings(currentLanguage.value)

        if (isMultiView && src.maxConnections == 1) {
            _connectionWarningMessage.value = strings.singleConnectionNoticeDesc
            return
        }

        connectionCheckJob?.cancel()
        connectionCheckJob = viewModelScope.launch {
            delay(delayMs)
            val status = xtreamStatusChecker.checkConnectionStatus(
                serverUrl = src.serverUrl,
                username = src.username,
                password = src.password
            ) ?: return@launch

            val isOverLimit = if (isMultiView) {
                status.activeConnections > status.maxConnections || status.maxConnections <= 1
            } else {
                status.activeConnections > status.maxConnections
            }

            if (isOverLimit) {
                _connectionWarningMessage.value = String.format(
                    Locale.US,
                    strings.concurrentConnectionWarningFormat,
                    status.activeConnections,
                    status.maxConnections
                )
            }
        }
    }

    fun setLanguage(lang: String) {
        repository.setAppLanguage(lang)
    }

    fun toggleLanguage() {
        repository.toggleAppLanguage()
    }

    fun removeFromHistory(itemId: String) {
        repository.removeFromHistory(itemId)
    }

    fun clearHistory() {
        repository.clearHistory()
    }

    private val _selectedMovie = MutableStateFlow<IptvItem?>(null)
    val selectedMovie: StateFlow<IptvItem?> = _selectedMovie.asStateFlow()

    private val _movieDetails = MutableStateFlow<MovieDetailsInfo?>(null)
    val movieDetails: StateFlow<MovieDetailsInfo?> = _movieDetails.asStateFlow()

    private val _isMovieLoading = MutableStateFlow(false)
    val isMovieLoading: StateFlow<Boolean> = _isMovieLoading.asStateFlow()

    private val _selectedSeries = MutableStateFlow<IptvItem?>(null)
    val selectedSeries: StateFlow<IptvItem?> = _selectedSeries.asStateFlow()

    private val _seriesDetails = MutableStateFlow<SeriesDetails?>(null)
    val seriesDetails: StateFlow<SeriesDetails?> = _seriesDetails.asStateFlow()

    private val _isSeriesLoading = MutableStateFlow(false)
    val isSeriesLoading: StateFlow<Boolean> = _isSeriesLoading.asStateFlow()

    val currentSeriesEpisodes: StateFlow<List<IptvItem>> = combine(
        _seriesDetails,
        _selectedSeries,
        currentLanguage
    ) { details, series, lang ->
        val isAr = lang == "ar"
        if (details != null && details.seasons.isNotEmpty()) {
            val seriesTitle = details.title.ifBlank { series?.seriesTitle ?: series?.name ?: if (isAr) "مسلسل" else "TV Series" }
            details.seasons.flatMap { season ->
                val seasonLabel = if (isAr) "الموسم ${season.seasonNumber}" else "Season ${season.seasonNumber}"
                season.episodes.map { ep ->
                    ep.toIptvItem(seriesTitle = seriesTitle, group = seasonLabel).copy(
                        type = IptvType.SERIES,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber
                    )
                }
            }
        } else if (series != null) {
            val targetTitle = (series.seriesTitle ?: series.name)
                .substringBefore(" - S")
                .substringBefore(" S0")
                .substringBefore(" S1")
                .trim()
            repository.getAllSeries().filter {
                it.seriesTitle?.equals(targetTitle, ignoreCase = true) == true ||
                it.name.contains(targetTitle, ignoreCase = true)
            }.map { it.copy(type = IptvType.SERIES) }
        } else {
            emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentCategories: StateFlow<List<CategoryInfo>> = combine(
        _currentScreen,
        _lastBrowseScreen,
        repository.liveCategories,
        repository.movieCategories,
        repository.seriesCategories
    ) { screen, lastBrowse, liveCats, movCats, serCats ->
        val effectiveScreen = if (screen == Screen.PLAYER || screen == Screen.SERIES_DETAIL || screen == Screen.MOVIE_DETAIL || screen == Screen.MULTI_VIEW) {
            lastBrowse
        } else {
            screen
        }
        when (effectiveScreen) {
            Screen.LIVE_CHANNELS, Screen.EPG_GUIDE -> liveCats
            Screen.MOVIES -> movCats
            Screen.SERIES -> serCats
            else -> emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _dataRefreshTrigger = combine(
        repository.totalLiveCount,
        repository.totalMoviesCount,
        repository.totalSeriesCount,
        repository.favorites
    ) { live, mov, ser, favs ->
        listOf(live, mov, ser, favs)
    }

    val currentFilteredItems: StateFlow<List<IptvItem>> = combine(
        _currentScreen,
        _lastBrowseScreen,
        _selectedCategory,
        _searchQuery,
        combine(_displayLimit, _dataRefreshTrigger) { limit, _ -> limit }
    ) { screen, lastBrowse, category, query, limit ->
        val effectiveScreen = if (screen == Screen.PLAYER || screen == Screen.SERIES_DETAIL || screen == Screen.MOVIE_DETAIL || screen == Screen.MULTI_VIEW) {
            lastBrowse
        } else {
            screen
        }
        val type = when (effectiveScreen) {
            Screen.LIVE_CHANNELS, Screen.EPG_GUIDE -> IptvType.LIVE_TV
            Screen.MOVIES -> IptvType.MOVIE
            Screen.SERIES -> IptvType.SERIES
            else -> IptvType.LIVE_TV
        }
        repository.queryStreams(
            type = type,
            category = category,
            query = query,
            page = 0,
            pageSize = limit
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setCategoryItemsOpen(isOpen: Boolean) {
        _isCategoryItemsOpen.value = isOpen
        if (!isOpen) {
            _searchQuery.value = ""
        }
    }

    fun navigateTo(screen: Screen, preserveCategoryState: Boolean = false) {
        if (_currentScreen.value != screen) {
            val previousScreen = _currentScreen.value
            _screenHistory.add(previousScreen)
            _currentScreen.value = screen

            val isMainBrowseTab = screen == Screen.LIVE_CHANNELS ||
                screen == Screen.EPG_GUIDE ||
                screen == Screen.MOVIES ||
                screen == Screen.SERIES ||
                screen == Screen.DASHBOARD ||
                screen == Screen.SOURCES ||
                screen == Screen.HISTORY
            if (isMainBrowseTab && screen != _lastBrowseScreen.value) {
                _lastBrowseScreen.value = screen
                if (!preserveCategoryState) {
                    _searchQuery.value = ""
                    _selectedCategory.value = "All"
                    _isCategoryItemsOpen.value = false
                    _displayLimit.value = 120
                }
            }
        }
    }

    fun openMultiView(initialChannel: IptvItem? = null) {
        playerManager.stop()
        _multiViewInitialChannel.value = initialChannel
        navigateTo(Screen.MULTI_VIEW)
        verifyConcurrentUsage(isMultiView = true)
    }

    fun handleBackPress(): Boolean {
        if (_currentScreen.value == Screen.MULTI_VIEW) {
            _connectionWarningMessage.value = null
            val previous = _screenHistory.removeLastOrNull() ?: Screen.LIVE_CHANNELS
            _currentScreen.value = if (previous == Screen.PLAYER) Screen.LIVE_CHANNELS else previous
            return true
        }

        if (_currentScreen.value == Screen.PLAYER) {
            if (playerUiState.value.isQuickChannelListOpen) {
                playerManager.closeQuickChannelList()
                return true
            }
            _connectionWarningMessage.value = null
            val previous = _screenHistory.removeLastOrNull() ?: _lastBrowseScreen.value
            _currentScreen.value = previous
            return true
        }

        if (_screenHistory.isNotEmpty()) {
            val prev = _screenHistory.removeLast()
            _currentScreen.value = prev
            if (prev == Screen.LIVE_CHANNELS ||
                prev == Screen.EPG_GUIDE ||
                prev == Screen.MOVIES ||
                prev == Screen.SERIES ||
                prev == Screen.DASHBOARD ||
                prev == Screen.SOURCES ||
                prev == Screen.HISTORY
            ) {
                _lastBrowseScreen.value = prev
            }
            return true
        }
        return false
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        _displayLimit.value = 120
    }

    fun setSelectedCategory(cat: String) {
        _selectedCategory.value = cat
        _isCategoryItemsOpen.value = true
        _displayLimit.value = 120
    }

    fun loadMoreItems() {
        _displayLimit.value += 120
    }

    fun playStream(item: IptvItem) {
        val resolvedType = when {
            item.type == IptvType.MOVIE || item.type == IptvType.SERIES -> item.type
            _currentScreen.value == Screen.MOVIES || _currentScreen.value == Screen.MOVIE_DETAIL || _lastBrowseScreen.value == Screen.MOVIES -> IptvType.MOVIE
            _currentScreen.value == Screen.SERIES || _currentScreen.value == Screen.SERIES_DETAIL || _lastBrowseScreen.value == Screen.SERIES -> IptvType.SERIES
            item.group.contains("Series", ignoreCase = true) ||
            item.group.contains("مسلسل", ignoreCase = true) ||
            item.name.contains(Regex("""S\d{1,2}E\d{1,3}""", RegexOption.IGNORE_CASE)) -> IptvType.SERIES
            item.group.contains("Movie", ignoreCase = true) ||
            item.group.contains("Film", ignoreCase = true) ||
            item.group.contains("VOD", ignoreCase = true) ||
            item.group.contains("أفلام", ignoreCase = true) -> IptvType.MOVIE
            else -> item.type
        }

        val normalizedItem = item.copy(type = resolvedType)

        if (resolvedType == IptvType.MOVIE) {
            playerManager.closeQuickChannelList()
        }

        if (resolvedType == IptvType.SERIES && _seriesDetails.value == null) {
            _selectedSeries.value = normalizedItem
            viewModelScope.launch {
                val result = repository.getSeriesDetails(normalizedItem)
                _seriesDetails.value = result.getOrNull()
            }
        }

        val activeSeriesParent = if (resolvedType == IptvType.SERIES) _selectedSeries.value else null
        repository.recordRecentlyWatched(normalizedItem, activeSeriesParent)
        playerManager.playItem(normalizedItem)
        navigateTo(Screen.PLAYER)
        verifyConcurrentUsage(isMultiView = false)
    }

    fun openMovieDetail(item: IptvItem) {
        val movieItem = item.copy(type = IptvType.MOVIE)
        _selectedMovie.value = movieItem
        _movieDetails.value = null
        _isMovieLoading.value = true
        navigateTo(Screen.MOVIE_DETAIL)
        viewModelScope.launch {
            _movieDetails.value = repository.getMovieDetails(movieItem)
            _isMovieLoading.value = false
        }
    }

    fun openSeriesDetail(item: IptvItem) {
        val seriesItem = item.copy(type = IptvType.SERIES)
        _selectedSeries.value = seriesItem
        _seriesDetails.value = null
        _isSeriesLoading.value = true
        navigateTo(Screen.SERIES_DETAIL)
        viewModelScope.launch {
            val result = repository.getSeriesDetails(seriesItem)
            _seriesDetails.value = result.getOrNull()
            _isSeriesLoading.value = false
        }
    }

    fun playEpisode(episode: SeriesEpisode) {
        val series = _selectedSeries.value
        val isAr = currentLanguage.value == "ar"
        val seriesTitle = _seriesDetails.value?.title ?: series?.seriesTitle ?: series?.name ?: if (isAr) "مسلسل" else "TV Series"
        val group = if (isAr) "الموسم ${episode.seasonNumber}" else "Season ${episode.seasonNumber}"
        val item = episode.toIptvItem(seriesTitle, group).copy(
            type = IptvType.SERIES,
            seasonNumber = episode.seasonNumber,
            episodeNumber = episode.episodeNumber
        )
        playStream(item)
    }

    fun dismissMiniPlayer() {
        playerManager.stop()
    }

    fun playNextChannel() {
        val current = playerUiState.value.currentItem ?: return
        when (current.type) {
            IptvType.LIVE_TV -> {
                val list = currentFilteredItems.value.ifEmpty { repository.getAllLiveChannels() }
                if (list.isEmpty()) return
                val currentIndex = list.indexOfFirst { it.id == current.id }
                val nextIndex = if (currentIndex in 0 until list.lastIndex) currentIndex + 1 else 0
                playStream(list[nextIndex])
            }
            IptvType.SERIES -> {
                val eps = currentSeriesEpisodes.value
                if (eps.isEmpty()) return
                val currentIndex = eps.indexOfFirst { it.id == current.id || it.streamUrl == current.streamUrl }
                val nextIndex = if (currentIndex in 0 until eps.lastIndex) currentIndex + 1 else 0
                playStream(eps[nextIndex])
            }
            IptvType.MOVIE -> {
                playerManager.seekTo(playerUiState.value.currentPositionMs + 10_000L)
            }
        }
    }

    fun playPreviousChannel() {
        val current = playerUiState.value.currentItem ?: return
        when (current.type) {
            IptvType.LIVE_TV -> {
                val list = currentFilteredItems.value.ifEmpty { repository.getAllLiveChannels() }
                if (list.isEmpty()) return
                val currentIndex = list.indexOfFirst { it.id == current.id }
                val prevIndex = if (currentIndex > 0) currentIndex - 1 else list.lastIndex
                playStream(list[prevIndex])
            }
            IptvType.SERIES -> {
                val eps = currentSeriesEpisodes.value
                if (eps.isEmpty()) return
                val currentIndex = eps.indexOfFirst { it.id == current.id || it.streamUrl == current.streamUrl }
                val prevIndex = if (currentIndex > 0) currentIndex - 1 else eps.lastIndex
                playStream(eps[prevIndex])
            }
            IptvType.MOVIE -> {
                playerManager.seekTo(playerUiState.value.currentPositionMs - 10_000L)
            }
        }
    }

    fun toggleFavorite(item: IptvItem) {
        repository.toggleFavorite(item.id, item.type)
    }

    fun connectXtream(serverUrl: String, user: String, pass: String, name: String) {
        viewModelScope.launch {
            repository.addOrUpdateXtreamSource(
                name = name.trim(),
                serverUrl = serverUrl.trim(),
                username = user.trim(),
                password = pass.trim()
            )
        }
    }

    fun loadM3u(url: String, content: String, name: String) {
        viewModelScope.launch {
            repository.addOrUpdateM3uSource(
                name = name.trim(),
                m3uUrl = url.trim(),
                rawContent = content
            )
        }
    }

    fun loadDemoShowcase() {
        repository.loadDemoContent()
    }

    fun switchActiveSource(source: IptvSource) {
        viewModelScope.launch {
            repository.switchSource(source)
        }
    }

    fun refreshActiveSource() {
        val current = activeSource.value ?: return
        viewModelScope.launch {
            repository.switchSource(current)
        }
    }

    fun deleteSource(sourceId: String) {
        repository.deleteSource(sourceId)
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.release()
    }
}

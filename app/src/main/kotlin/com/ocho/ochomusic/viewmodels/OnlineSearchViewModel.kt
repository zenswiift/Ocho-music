// OnlineSearchViewModel.kt

package com.ocho.ochomusic.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.backend.ServiceIntegrationBackend
import com.ocho.ochomusic.constants.HideExplicitKey
import com.ocho.ochomusic.constants.HideVideoSongsKey
import com.ocho.ochomusic.constants.HideYoutubeShortsKey
import com.ocho.ochomusic.extensions.toMediaItem
import com.ocho.ochomusic.importer.ImportMatches
import com.ocho.ochomusic.importer.ImportSource
import com.ocho.ochomusic.importer.TrackMatcher
import com.ocho.ochomusic.models.ItemsPage
import com.ocho.ochomusic.models.toMediaMetadata
import com.ocho.ochomusic.module.IntegrationArtist
import com.ocho.ochomusic.module.IntegrationSearchResult
import com.ocho.ochomusic.module.IntegrationTrack
import com.ocho.ochomusic.module.ServiceIds
import com.ocho.ochomusic.module.catalog.SearchSummaryPage
import com.ocho.ochomusic.module.catalog.filterExplicit
import com.ocho.ochomusic.module.catalog.filterVideoSongs
import com.ocho.ochomusic.module.catalog.filterYoutubeShorts
import com.ocho.ochomusic.playback.PlayerConnection
import com.ocho.ochomusic.playback.queues.ListQueue
import com.ocho.ochomusic.playback.queues.YouTubeQueue
import com.ocho.ochomusic.ui.component.TopToaster
import com.ocho.ochomusic.utils.dataStore
import com.ocho.ochomusic.utils.get
import com.ocho.ochomusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ocho.ochomusic.modules.graph.AppRoutes
import com.ocho.ochomusic.modules.graph.SlotItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    // navigation already decoded it, decoding again turned a typed + into a space
    val query = savedStateHandle.get<String>("query").orEmpty()
    val filter = MutableStateFlow<com.ocho.ochomusic.module.catalog.SearchFilter?>(null)
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
    var summaryFailed by mutableStateOf(false)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
    val failedFilters = mutableStateMapOf<String, Boolean>()

    /** non-null when an installed service module (Spotify, Apple Music, etc.) is replacing Ocho Search */
    var activeServiceId by mutableStateOf<String?>(null)
        private set
    var activeServiceName by mutableStateOf<String?>(null)
        private set
    var serviceResult by mutableStateOf<IntegrationSearchResult?>(null)
        private set
    var serviceSearching by mutableStateOf(false)
        private set

    // the service ask itself failed, which is not the same as it finding nothing
    var serviceFailed by mutableStateOf(false)
        private set
    var serviceBusyTrackKey by mutableStateOf<String?>(null)
        private set

    /** every source search can switch between, from the app graph's search stack, the first one being where it opens */
    val sources: List<Pair<String, String>> = AppRoutes.searchSources().map { id -> id to sourceName(id) }

    var selectedSource by mutableStateOf(sources.firstOrNull()?.first ?: SlotItems.Catalog)
        private set

    private var searchJob: Job? = null

    init {
        start(selectedSource)
    }

    /** runs the same search on another source from the stack, the chips above the results */
    fun selectSource(id: String) {
        if (id == selectedSource) return
        selectedSource = id
        serviceResult = null
        serviceFailed = false
        summaryPage = null
        summaryFailed = false
        viewStateMap.clear()
        failedFilters.clear()
        start(id)
    }

    private fun sourceName(id: String): String =
        if (AppRoutes.isService(id)) ServiceIntegrationBackend.module(id)?.info?.name ?: id
        else CatalogBackend.activeProviderName.value ?: "YouTube Music"

    private fun start(source: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val activeMod = if (AppRoutes.isService(source)) ServiceIntegrationBackend.module(source) else null
            if (activeMod != null) {
                activeServiceId = activeMod.serviceId
                activeServiceName = activeMod.info.name
                serviceSearching = true
                serviceFailed = false
                val res = withContext(Dispatchers.IO) {
                    runCatching { activeMod.search(query, limit = 25) }
                }
                res.onFailure { reportException(it) }
                serviceFailed = res.isFailure
                // a service that lists the same track twice would also collide list keys
                serviceResult = res.getOrDefault(IntegrationSearchResult()).let { result ->
                    result.copy(
                        tracks = result.tracks.distinctBy { it.id ?: "${it.title}|${it.artist}" },
                        albums = result.albums.distinctBy { it.id },
                        artists = result.artists.distinctBy { it.id },
                        playlists = result.playlists.distinctBy { it.id },
                    )
                }
                serviceSearching = false
                return@launch
            }
            activeServiceId = null
            activeServiceName = null

            filter.collect { activeFilter ->
                loadFilter(activeFilter)
            }
        }
    }

    fun retry() {
        if (activeServiceId != null) {
            start(selectedSource)
            return
        }
        val activeFilter = filter.value
        if (activeFilter == null) {
            summaryFailed = false
        } else {
            failedFilters[activeFilter.value] = false
        }
        viewModelScope.launch {
            loadFilter(activeFilter)
        }
    }

    private suspend fun loadFilter(activeFilter: com.ocho.ochomusic.module.catalog.SearchFilter?) {
        if (activeFilter == null) {
            if (summaryPage != null || summaryFailed) return
            CatalogBackend
                .searchSummary(query)
                .onSuccess {
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    summaryFailed = false
                    summaryPage =
                        it.filterExplicit(
                            hideExplicit,
                        ).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts).withoutRepeats()
                }.onFailure {
                    summaryFailed = true
                    reportException(it)
                }
        } else {
            val key = activeFilter.value
            if (viewStateMap[key] != null || failedFilters[key] == true) return
            CatalogBackend
                .search(query, activeFilter)
                .onSuccess { result ->
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    failedFilters[key] = false
                    viewStateMap[key] =
                        ItemsPage(
                            result.items
                                .distinctBy { it.id }
                                .filterExplicit(
                                    hideExplicit,
                                )
                                .filterVideoSongs(hideVideoSongs)
                                .filterYoutubeShorts(hideYoutubeShorts),
                            result.continuation,
                        )
                }.onFailure {
                    failedFilters[key] = true
                    reportException(it)
                }
        }
    }

    // youtube sometimes lists the same song twice in one section, and two rows with one key closed the app
    private fun SearchSummaryPage.withoutRepeats() =
        copy(summaries = summaries.map { section -> section.copy(items = section.items.distinctBy { it.id }) })

    fun loadMore() {
        if (activeServiceId != null) return
        val filter = filter.value?.value
        viewModelScope.launch {
            if (filter == null) return@launch
            val viewState = viewStateMap[filter] ?: return@launch
            val continuation = viewState.continuation
            if (continuation != null) {
                val searchResult =
                    CatalogBackend.searchContinuation(continuation).getOrNull() ?: return@launch
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                val newItems = searchResult.items
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filter] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            }
        }
    }

    fun playServiceTrack(track: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val importSource = importSourceOf(serviceId)
        val key = trackKey(track)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val songItem = try {
                    ServiceHomeProvider.toPlayableSongItem(track, serviceId, matcher)
                } finally {
                    matcher?.flush()
                }
                withContext(Dispatchers.Main) {
                    if (CatalogBackend.isAvailable.value && !songItem.id.startsWith("svc:")) {
                        playerConnection.playQueue(YouTubeQueue.radio(songItem.toMediaMetadata()))
                    } else {
                        playerConnection.playQueue(
                            ListQueue(title = track.title, items = listOf(songItem.toMediaItem())),
                        )
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startServiceRadio(seed: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = trackKey(seed)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedTracks = listOfNotNull(seed.id),
                    limit = 16,
                )
                val candidates = (listOf(seed) + recs).distinctBy { it.id ?: "${it.title}|${it.artist}" }
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        candidates.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${seed.title} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started $serviceName Radio (${items.size} tracks)", thumbnail = seed.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startArtistRadio(artist: IntegrationArtist, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = "artist:${artist.id}"
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedArtists = listOf(artist.id),
                    limit = 16,
                )
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        recs.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${artist.name} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started ${artist.name} Radio ($serviceName)", thumbnail = artist.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun trackKey(track: IntegrationTrack): String = "${track.id ?: track.title}|${track.artist}"

    private fun importSourceOf(serviceId: String): ImportSource = when (serviceId) {
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        ServiceIds.NAVIDROME -> ImportSource.NAVIDROME
        else -> ImportSource.OTHER
    }
}

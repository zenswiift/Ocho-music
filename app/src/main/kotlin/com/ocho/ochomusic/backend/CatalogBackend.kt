// source-agnostic catalog, stream, and sync router: zero built-in backends; delegates only to an active .ochopck catalog module

package com.ocho.ochomusic.backend

import com.ocho.ochomusic.module.CatalogModule
import com.ocho.ochomusic.module.CatalogSessionConfig
import com.ocho.ochomusic.module.catalog.AccountInfo
import android.util.Log
import com.ocho.ochomusic.module.catalog.AlbumItem
import com.ocho.ochomusic.module.catalog.ArtistItem
import com.ocho.ochomusic.module.catalog.PlaylistItem
import com.ocho.ochomusic.module.catalog.AlbumPage
import com.ocho.ochomusic.module.catalog.ArtistItemsContinuationPage
import com.ocho.ochomusic.module.catalog.ArtistItemsPage
import com.ocho.ochomusic.module.catalog.ArtistPage
import com.ocho.ochomusic.module.catalog.BackendAudioStream
import com.ocho.ochomusic.module.catalog.BackendVideoStreams
import com.ocho.ochomusic.module.catalog.ReplayMarker
import com.ocho.ochomusic.module.catalog.BrowseEndpoint
import com.ocho.ochomusic.module.catalog.BrowseResult
import com.ocho.ochomusic.module.catalog.CaptionCue
import com.ocho.ochomusic.module.catalog.CaptionTrackInfo
import com.ocho.ochomusic.module.catalog.CatalogLocale
import com.ocho.ochomusic.module.catalog.ChartsPage
import com.ocho.ochomusic.module.catalog.ExplorePage
import com.ocho.ochomusic.module.catalog.HistoryPage
import com.ocho.ochomusic.module.catalog.HomePage
import com.ocho.ochomusic.module.catalog.IpVersion
import com.ocho.ochomusic.module.catalog.LibraryContinuationPage
import com.ocho.ochomusic.module.catalog.LibraryPage
import com.ocho.ochomusic.module.catalog.MediaInfo
import com.ocho.ochomusic.module.catalog.MoodAndGenres
import com.ocho.ochomusic.module.catalog.NextResult
import com.ocho.ochomusic.module.catalog.PlaylistContinuationPage
import com.ocho.ochomusic.module.catalog.PlaylistPage
import com.ocho.ochomusic.module.catalog.RelatedPage
import com.ocho.ochomusic.module.catalog.SearchFilter
import com.ocho.ochomusic.module.catalog.SearchResult
import com.ocho.ochomusic.module.catalog.SearchSuggestions
import com.ocho.ochomusic.module.catalog.SearchSummaryPage
import com.ocho.ochomusic.module.catalog.SongItem
import com.ocho.ochomusic.module.catalog.StreamTrackingInfo
import com.ocho.ochomusic.module.catalog.VideoCaptionsInfo
import com.ocho.ochomusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.Proxy
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

/** thrown when a caller asks for online catalog data while no catalog .ochopck is installed */
class NoBackendInstalledException(
    message: String = "No source pack (.ochopck) installed. Ocho is running in local offline mode.",
) : IOException(message)

/** thrown when the pack was asked and came back empty handed, so playback can tell that apart from a broken connection */
class NoPackAnswerException : IOException("No answer from source pack")

/** thrown when a caller asks for network media while offline mode is active */
class OfflineModeException(
    message: String = "Offline mode is enabled",
) : IOException(message)

/** single runtime gateway for catalog, search, browse, radio, audio/video streams, and sync */
object CatalogBackend {

    private const val TAG = "OchoRelated"

    @Volatile
    private var activeModule: CatalogModule? = null

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _activeProviderName = MutableStateFlow<String?>(null)
    val activeProviderName: StateFlow<String?> = _activeProviderName.asStateFlow()

    private val _queueMoodsSupported = MutableStateFlow(false)
    val queueMoodsSupported: StateFlow<Boolean> = _queueMoodsSupported.asStateFlow()

    private val _queueMoodsEnabled = MutableStateFlow(false)
    val queueMoodsEnabled: StateFlow<Boolean> = _queueMoodsEnabled.asStateFlow()

    @Volatile
    var onSetQueueMoodsEnabled: ((Boolean) -> Unit)? = null

    fun setQueueMoodsEnabled(enabled: Boolean) {
        onSetQueueMoodsEnabled?.invoke(enabled)
    }

    val activeModuleId: String?
        get() = activeModule?.info?.id

    @Volatile
    var locale: CatalogLocale = CatalogLocale("US", "en")
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var cookie: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var visitorData: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var dataSyncId: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var authUser: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var pageId: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var useLoginForBrowse: Boolean = false
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var offline: Boolean = false
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var ipVersion: IpVersion = IpVersion.AUTO
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var proxy: Proxy? = null

    @Volatile
    var proxyAuth: String? = null

    @Volatile
    var streamEngine: String = "innertubex"
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var accountIsPremium: Boolean? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var onPremiumDetected: ((Boolean) -> Unit)? = null

    val hasSessionToken: Boolean
        get() = activeModule?.hasSessionToken() == true

    /** called by ModuleRegistry whenever active modules or .ochopck packs change */
    fun setActive(module: CatalogModule?, picks: Map<String, String> = emptyMap()) {
        activeModule = module
        _isAvailable.value = module != null
        _activeProviderName.value = module?.info?.name
        val supportsMoods = module?.choices?.any { it.id == "queue_moods" } == true
        _queueMoodsSupported.value = supportsMoods
        _queueMoodsEnabled.value = supportsMoods && picks["queue_moods"] == "on"
        if (module != null) {
            pushConfig()
            module.currentVisitorData()?.takeIf { it.isNotBlank() }?.let { visitorData = it }
        }
    }

    private fun pushConfig() {
        val m = activeModule ?: return
        runCatching {
            m.configureSession(
                CatalogSessionConfig(
                    locale = locale,
                    cookie = cookie,
                    visitorData = visitorData,
                    dataSyncId = dataSyncId,
                    useLoginForBrowse = useLoginForBrowse,
                    offline = offline,
                    ipVersion = ipVersion,
                    streamEngine = streamEngine,
                    accountIsPremium = accountIsPremium,
                    authUser = authUser,
                    pageId = pageId,
                ),
            )
        }
    }

    // a pack that hangs (a bot check, a stuck web view) used to hang the caller with it:
    // home, search and the song being resolved waited forever and no retry ever fired.
    // the wait now has a deadline; the pack call itself is asked to stop, and if it is
    // stuck in code that never checks, the caller still gets its answer on time
    private suspend fun <T> withBackend(
        timeoutMs: Long = CatalogTimeoutMs,
        block: suspend (CatalogModule) -> T,
    ): Result<T> {
        if (offline) return Result.failure(IOException("Offline mode is enabled"))
        val module = activeModule ?: return Result.failure(NoBackendInstalledException())
        return try {
            // a child scope of our own, so giving up on the wait doesn't wait for a
            // pack call that is stuck somewhere cancellation can't reach
            val answer = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))
                .async { Result.success(block(module)) }
            val value = withTimeoutOrNull(timeoutMs) { answer.await() }
            if (value == null) {
                answer.cancel()
                Result.failure(IOException("Source pack did not answer in time"))
            } else {
                value
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun <T> withBackendNonNull(
        timeoutMs: Long = CatalogTimeoutMs,
        block: suspend (CatalogModule) -> T?,
    ): Result<T> = withBackend(timeoutMs, block).mapCatching { it ?: throw NoPackAnswerException() }

    fun clearGuestSession() {
        visitorData = null
        dataSyncId = null
        activeModule?.clearGuestSession()
    }

    suspend fun refreshVisitorData(): Result<String> = withBackendNonNull { it.refreshVisitorData() }.onSuccess { visitorData = it }

    suspend fun prewarm() {
        if (!offline) activeModule?.let { runCatching { it.prewarm() } }
    }

    fun trimMemory() {
        activeModule?.let { runCatching { it.trimMemory() } }
    }

    suspend fun releaseWebViews() {
        activeModule?.let { runCatching { it.releaseWebViews() } }
    }

    fun forceRefreshStream(itemId: String) {
        activeModule?.let { runCatching { it.forceRefreshStream(itemId) } }
    }

    fun newPlaybackNonce(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return CharArray(16) { alphabet[Random.nextInt(alphabet.length)] }.concatToString()
    }

    // ---- search and suggestions ----

    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> =
        withBackend(SuggestionsTimeoutMs) { it.searchSuggestions(query) }

    suspend fun searchSummary(query: String): Result<SearchSummaryPage> =
        withBackend { it.searchSummary(query) }

    suspend fun search(query: String, filter: SearchFilter, timeoutMs: Long = CatalogTimeoutMs): Result<SearchResult> =
        withBackend(timeoutMs) { it.search(query, filter) }

    suspend fun searchContinuation(continuation: String): Result<SearchResult> =
        withBackend { it.searchContinuation(continuation) }

    // ---- home, explore, charts, browse ----

    suspend fun home(continuation: String? = null, params: String? = null): Result<HomePage> =
        withBackend { it.home(continuation, params) }

    suspend fun explore(): Result<ExplorePage> =
        withBackend { it.explore() }

    suspend fun getChartsPage(continuation: String? = null): Result<ChartsPage> =
        withBackend { it.charts(continuation) }

    suspend fun moodAndGenres(): Result<List<MoodAndGenres>> =
        withBackend { it.moodAndGenres() }

    suspend fun newReleaseAlbums(): Result<List<AlbumItem>> =
        withBackend { it.newReleaseAlbums() }

    suspend fun browse(browseId: String, params: String? = null): Result<BrowseResult> =
        withBackend { it.browse(browseId, params) }

    // ---- entities ----

    suspend fun artist(browseId: String, timeoutMs: Long = CatalogTimeoutMs): Result<ArtistPage> =
        withBackendNonNull(timeoutMs) { it.artist(browseId) }

    suspend fun artistItems(endpoint: BrowseEndpoint): Result<ArtistItemsPage> =
        withBackendNonNull { it.artistItems(endpoint) }

    suspend fun artistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage> =
        withBackendNonNull { it.artistItemsContinuation(continuation) }

    suspend fun album(browseId: String, withSongs: Boolean = true): Result<AlbumPage> =
        withBackendNonNull { it.album(browseId, withSongs) }

    suspend fun albumSongs(playlistId: String): Result<List<SongItem>> =
        withBackend { it.albumSongs(playlistId) }

    suspend fun playlist(playlistId: String): Result<PlaylistPage> =
        withBackendNonNull { it.playlist(playlistId) }

    suspend fun playlistContinuation(continuation: String): Result<PlaylistContinuationPage> =
        withBackendNonNull { it.playlistContinuation(continuation) }

    suspend fun getMediaInfo(videoId: String): Result<MediaInfo> =
        withBackendNonNull { it.mediaInfo(videoId) }

    suspend fun getChannelId(browseId: String): String =
        withBackend { it.channelId(browseId).orEmpty() }.getOrDefault("")

    // ---- queues and radio ----

    suspend fun next(
        endpoint: WatchEndpoint,
        continuation: String? = null,
        timeoutMs: Long = CatalogTimeoutMs,
    ): Result<NextResult> = withBackendNonNull(timeoutMs) { it.next(endpoint, continuation) }
        .also { result ->
            // one line per answer so a dry queue can be told apart from a broken pack in logs
            val value = result.getOrNull()
            if (value == null || value.items.size <= 1) {
                Log.w(
                    TAG,
                    "next(video=${endpoint.videoId}, playlist=${endpoint.playlistId}) -> " +
                        "items=${value?.items?.size}, relatedEndpoint=${value?.relatedEndpoint?.browseId}, " +
                        "error=${result.exceptionOrNull()?.message}",
                )
            }
        }

    suspend fun related(endpoint: BrowseEndpoint, timeoutMs: Long = CatalogTimeoutMs): Result<RelatedPage> =
        withBackendNonNull(timeoutMs) { it.related(endpoint) }

    // recommendations for one song, with a way out when the pack's next() answer carries
    // no related endpoint (a legacy-pack field mismatch used to bail every caller here,
    // so the hero card lost its swipe pages and autoplay stayed empty): related page
    // first, then the song's own radio, then the artist's tracks
    suspend fun relatedForSong(
        songId: String,
        artistId: String? = null,
        title: String? = null,
        artistName: String? = null,
    ): Result<RelatedPage> {
        // each step gets a short deadline: these fallbacks run in sequence while a queue
        // is dry, and four 20s waits used to starve up next long past the song's end
        val nextResult = next(WatchEndpoint(videoId = songId), timeoutMs = RelatedStepTimeoutMs)
        val seedItem = nextResult.getOrNull()?.items?.firstOrNull { it.id == songId }
        val endpoint = nextResult.getOrNull()?.relatedEndpoint
        if (endpoint != null && endpoint.browseId.isNotBlank()) {
            val page = related(endpoint, timeoutMs = RelatedStepTimeoutMs)
            val found = page.getOrNull()
            if (found != null && (found.songs.isNotEmpty() || found.albums.isNotEmpty() ||
                    found.artists.isNotEmpty() || found.playlists.isNotEmpty())
            ) {
                Log.d(TAG, "related page for $songId: ${found.songs.size} songs")
                return page
            }
            Log.w(TAG, "related page empty/failed for $songId: ${page.exceptionOrNull()?.message}")
        } else {
            Log.w(
                TAG,
                "next() gave no related endpoint for $songId " +
                    "(next ok=${nextResult.isSuccess}, items=${nextResult.getOrNull()?.items?.size}, " +
                    "error=${nextResult.exceptionOrNull()?.message})",
            )
        }
        // the song's radio station is the same suggestions by another door
        val radioSongs = next(
            WatchEndpoint(videoId = songId, playlistId = "RDAMVM$songId"),
            timeoutMs = RelatedStepTimeoutMs,
        ).getOrNull()?.items.orEmpty()
            .filter { it.id != songId }
            .distinctBy { it.id }
        if (radioSongs.isNotEmpty()) {
            Log.d(TAG, "radio fallback for $songId: ${radioSongs.size} songs")
            return Result.success(RelatedPage(songs = radioSongs))
        }
        // the artist's own page, flattened into a related-shaped answer
        val artist = artistId?.takeIf { it.isNotBlank() }
            ?: seedItem?.artists?.firstNotNullOfOrNull { it.id }
        var artistPageName: String? = null
        if (artist != null) {
            val artistPage = artist(artist, timeoutMs = RelatedStepTimeoutMs).getOrNull()
            artistPageName = artistPage?.artist?.title
            val items = artistPage?.sections.orEmpty().flatMap { it.items }
            val page = RelatedPage(
                songs = items.filterIsInstance<SongItem>().filter { it.id != songId }.distinctBy { it.id },
                albums = items.filterIsInstance<AlbumItem>().distinctBy { it.id },
                artists = items.filterIsInstance<ArtistItem>().distinctBy { it.id },
                playlists = items.filterIsInstance<PlaylistItem>().distinctBy { it.id },
            )
            if (page.songs.isNotEmpty() || page.albums.isNotEmpty() ||
                page.artists.isNotEmpty() || page.playlists.isNotEmpty()
            ) {
                Log.d(TAG, "artist fallback for $songId: ${page.songs.size} songs")
                return Result.success(page)
            }
        }
        // search is a different door than next(): when the pack's radio and related
        // answers come back empty (a signed out session gets exactly that), searching
        // the artist still returns their songs, so up next never has to stay empty
        var seedTitle = title?.takeIf { it.isNotBlank() } ?: seedItem?.title?.takeIf { it.isNotBlank() }
        var seedArtist = artistName?.takeIf { it.isNotBlank() }
            ?: seedItem?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: artistPageName?.takeIf { it.isNotBlank() }
        if (seedTitle == null && seedArtist == null) {
            // some tap paths queue a bare video id with no metadata at all, and
            // with no title or artist the search fallback had nothing to ask:
            // one media-info lookup gives it both
            val info = withBackendNonNull(RelatedStepTimeoutMs) { it.mediaInfo(songId) }.getOrNull()
            seedTitle = info?.title?.takeIf { it.isNotBlank() }
            seedArtist = info?.author?.takeIf { it.isNotBlank() }
        }
        val queries = listOfNotNull(
            seedArtist,
            listOfNotNull(seedArtist, seedTitle).joinToString(" ").takeIf { it.isNotBlank() },
            seedTitle,
        ).distinct()
        for (query in queries) {
            val found = search(query, SearchFilter.FILTER_SONG, timeoutMs = RelatedStepTimeoutMs)
                .getOrNull()?.items.orEmpty()
                .filterIsInstance<SongItem>()
                .filter { it.id != songId && it.id.isNotBlank() }
                .distinctBy { it.id }
            Log.d(TAG, "search fallback '$query' for $songId: ${found.size} songs")
            if (found.isNotEmpty()) return Result.success(RelatedPage(songs = found))
        }
        Log.w(TAG, "no recommendations found for $songId (related, radio, artist and search fallbacks empty)")
        return Result.success(RelatedPage())
    }

    suspend fun queue(videoIds: List<String>? = null, playlistId: String? = null): Result<List<SongItem>> =
        withBackend { it.queue(videoIds, playlistId) }

    // ---- audio and video stream resolution ----

    suspend fun resolveAudioStream(
        videoId: String,
        playlistId: String? = null,
        quality: String = "AUTO",
        networkMetered: Boolean = false,
        preferVideo: Boolean = false,
        preferStudio: Boolean = false,
        preferMp4: Boolean = false,
    ): Result<BackendAudioStream> = withBackendNonNull(ResolveTimeoutMs) {
        it.resolveAudioStream(videoId, playlistId, quality, networkMetered, preferVideo, preferStudio, preferMp4)
    }.onSuccess { stream ->
        if (stream.isPremium && accountIsPremium != true) {
            accountIsPremium = true
            onPremiumDetected?.invoke(true)
        }
    }

    suspend fun resolveVideoStreams(videoId: String): Result<BackendVideoStreams> =
        withBackendNonNull(ResolveTimeoutMs) { it.resolveVideoStreams(videoId) }

    // ---- captions and transcripts ----

    suspend fun captions(videoId: String): Result<String> =
        withBackendNonNull { it.captions(videoId) }

    suspend fun videoCaptions(videoId: String): Result<VideoCaptionsInfo> =
        withBackendNonNull { it.videoCaptions(videoId) }

    suspend fun captionCues(captions: VideoCaptionsInfo, track: CaptionTrackInfo): Result<List<CaptionCue>> =
        withBackend { it.captionCues(captions, track) }

    suspend fun transcript(videoId: String): Result<String> =
        withBackendNonNull { it.transcript(videoId) }

    suspend fun mostReplayed(videoId: String): Result<List<ReplayMarker>> =
        withBackendNonNull { it.mostReplayed(videoId) }

    // ---- account and playlist sync ----

    suspend fun accountInfo(): Result<AccountInfo> =
        withBackendNonNull { it.accountInfo() }

    suspend fun musicHistory(hlOverride: String? = null, maxRequests: Int = 1): Result<HistoryPage> =
        withBackendNonNull { it.musicHistory(hlOverride, maxRequests) }

    suspend fun library(browseId: String, tabIndex: Int = 0): Result<LibraryPage> =
        withBackendNonNull { it.library(browseId, tabIndex) }

    suspend fun libraryContinuation(continuation: String): Result<LibraryContinuationPage> =
        withBackendNonNull { it.libraryContinuation(continuation) }

    suspend fun likeVideo(videoId: String, like: Boolean): Result<Unit> =
        withBackend { if (!it.likeVideo(videoId, like)) throw IOException("Like failed") }

    suspend fun likePlaylist(playlistId: String, like: Boolean): Result<Unit> =
        withBackend { if (!it.likePlaylist(playlistId, like)) throw IOException("Like playlist failed") }

    suspend fun subscribeChannel(channelId: String, subscribe: Boolean): Result<Unit> =
        withBackend { if (!it.subscribeChannel(channelId, subscribe)) throw IOException("Subscribe failed") }

    suspend fun toggleSongLibrary(songId: String, addToLibrary: Boolean): Result<Unit> =
        withBackend { if (!it.toggleSongLibrary(songId, addToLibrary)) throw IOException("Library toggle failed") }

    suspend fun feedback(tokens: List<String>): Result<Unit> =
        withBackend { if (!it.feedback(tokens)) throw IOException("Feedback failed") }

    suspend fun createPlaylist(title: String): String =
        withBackendNonNull { it.createPlaylist(title) }.getOrThrow()

    suspend fun renamePlaylist(playlistId: String, name: String): Result<Unit> =
        withBackend { if (!it.renamePlaylist(playlistId, name)) throw IOException("Rename failed") }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> =
        withBackend { if (!it.deletePlaylist(playlistId)) throw IOException("Delete failed") }

    suspend fun addToPlaylist(playlistId: String, videoId: String): Result<Unit> =
        withBackend { if (!it.addToPlaylist(playlistId, videoId)) throw IOException("Add to playlist failed") }

    suspend fun addVideosToPlaylist(playlistId: String, videoIds: List<String>): Result<Unit> =
        withBackend { if (!it.addVideosToPlaylist(playlistId, videoIds)) throw IOException("Add videos failed") }

    suspend fun addVideosToPlaylistWithSetVideoIds(playlistId: String, videoIds: List<String>): Result<List<Pair<String, String>>> =
        withBackend { it.addVideosToPlaylistWithSetVideoIds(playlistId, videoIds) }

    suspend fun addPlaylistToPlaylist(playlistId: String, addPlaylistId: String): Result<Unit> =
        withBackend { if (!it.addPlaylistToPlaylist(playlistId, addPlaylistId)) throw IOException("Add playlist failed") }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): Result<Unit> =
        withBackend { if (!it.removeFromPlaylist(playlistId, videoId, setVideoId)) throw IOException("Remove from playlist failed") }

    suspend fun moveSongPlaylist(playlistId: String, setVideoId: String, successorSetVideoId: String?): Result<Unit> =
        withBackend { if (!it.moveSongPlaylist(playlistId, setVideoId, successorSetVideoId)) throw IOException("Move song failed") }

    suspend fun playbackTracking(videoId: String, playlistId: String? = null): Result<StreamTrackingInfo> =
        withBackendNonNull { it.playbackTracking(videoId, playlistId) }

    suspend fun registerPlayback(tracking: StreamTrackingInfo, cpn: String): Result<Unit> =
        withBackend { if (!it.registerPlayback(tracking, cpn)) throw IOException("Playback registration failed") }

    suspend fun reportAtr(tracking: StreamTrackingInfo, cpn: String): Result<Unit> =
        withBackend { if (!it.reportAtr(tracking, cpn)) throw IOException("ATR report failed") }

    suspend fun reportWatchtime(
        tracking: StreamTrackingInfo,
        cpn: String,
        playedSeconds: Double,
        totalSeconds: Double,
        startSeconds: Double = 0.0,
        isFinal: Boolean = false,
    ): Result<Unit> =
        withBackend {
            if (!it.reportWatchtime(tracking, cpn, playedSeconds, totalSeconds, startSeconds, isFinal)) {
                throw IOException("Watchtime report failed")
            }
        }
}

// generous deadlines: a slow network still answers, a hung pack no longer holds the app
private const val CatalogTimeoutMs = 20_000L
// one step of the recommendations fallback chain; the chain has up to five steps
private const val RelatedStepTimeoutMs = 8_000L
private const val SuggestionsTimeoutMs = 8_000L
private const val ResolveTimeoutMs = 30_000L

private const val MAX_CONTINUATION_PAGES = 500
private const val MAX_CONSECUTIVE_EMPTY_PAGES = 3

private suspend fun <T> fetchContinuationWithRetry(block: suspend () -> Result<T>): T? {
    var waitMs = 600L
    repeat(3) { attempt ->
        val res = block()
        if (res.isSuccess) return res.getOrNull()
        if (attempt < 2) {
            delay(waitMs)
            waitMs *= 2
        }
    }
    return null
}

/** walks continuation pages of a playlist until exhausted or the safety cap is reached */
@JvmName("completedPlaylistPage")
suspend fun Result<PlaylistPage>.completed(): Result<PlaylistPage> = try {
    val page = getOrThrow()
    val songs = page.songs.toMutableList()
    var continuation = page.songsContinuation
    val seen = HashSet<String>()
    var requests = 0
    var emptyStreak = 0
    while (continuation != null && requests < MAX_CONTINUATION_PAGES && seen.add(continuation)) {
        val token = continuation
        requests++
        val next = fetchContinuationWithRetry { CatalogBackend.playlistContinuation(token) } ?: break
        if (next.songs.isEmpty()) {
            emptyStreak++
            if (emptyStreak >= MAX_CONSECUTIVE_EMPTY_PAGES) break
        } else {
            emptyStreak = 0
            songs += next.songs
        }
        continuation = next.continuation
    }
    Result.success(page.copy(songs = songs, songsContinuation = continuation))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/** walks continuation pages of a library shelf until exhausted or the safety cap is reached */
@JvmName("completedLibraryPage")
suspend fun Result<LibraryPage>.completed(): Result<LibraryPage> = try {
    val page = getOrThrow()
    val items = page.items.toMutableList()
    var continuation = page.continuation
    val seen = HashSet<String>()
    var requests = 0
    var emptyStreak = 0
    while (continuation != null && requests < MAX_CONTINUATION_PAGES && seen.add(continuation)) {
        val token = continuation
        requests++
        val next = fetchContinuationWithRetry { CatalogBackend.libraryContinuation(token) } ?: break
        if (next.items.isEmpty()) {
            emptyStreak++
            if (emptyStreak >= MAX_CONSECUTIVE_EMPTY_PAGES) break
        } else {
            emptyStreak = 0
            items += next.items
        }
        continuation = next.continuation
    }
    Result.success(page.copy(items = items, continuation = continuation))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

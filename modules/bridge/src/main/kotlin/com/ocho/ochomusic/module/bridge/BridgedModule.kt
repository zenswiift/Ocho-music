// ocho's side of the bridge: wraps any code module or .ochopck provider so every call crosses safely as json

package com.ocho.ochomusic.module.bridge

import com.ocho.ochomusic.module.AccountState
import com.ocho.ochomusic.module.CanvasModule
import com.ocho.ochomusic.module.CatalogModule
import com.ocho.ochomusic.module.CatalogSessionConfig
import com.ocho.ochomusic.module.CoverModule
import com.ocho.ochomusic.module.DiagnosticStep
import com.ocho.ochomusic.module.ExtendedMetadataModule
import com.ocho.ochomusic.module.IntegrationAlbum
import com.ocho.ochomusic.module.IntegrationCapability
import com.ocho.ochomusic.module.IntegrationCategory
import com.ocho.ochomusic.module.IntegrationHistoryEntry
import com.ocho.ochomusic.module.IntegrationPlaylist
import com.ocho.ochomusic.module.IntegrationProfile
import com.ocho.ochomusic.module.IntegrationSearchResult
import com.ocho.ochomusic.module.IntegrationShelf
import com.ocho.ochomusic.module.IntegrationTopStats
import com.ocho.ochomusic.module.IntegrationTrack
import com.ocho.ochomusic.module.ItemListModule
import com.ocho.ochomusic.module.ItemsAdded
import com.ocho.ochomusic.module.LicenseServer
import com.ocho.ochomusic.module.LookModule
import com.ocho.ochomusic.module.LyricsModule
import com.ocho.ochomusic.module.MODULE_API_VERSION
import com.ocho.ochomusic.module.ModuleArt
import com.ocho.ochomusic.module.ModuleChoice
import com.ocho.ochomusic.module.ModuleField
import com.ocho.ochomusic.module.ModuleFields
import com.ocho.ochomusic.module.ModuleIdentity
import com.ocho.ochomusic.module.ModuleHost
import com.ocho.ochomusic.module.ModuleItem
import com.ocho.ochomusic.module.ModuleServer
import com.ocho.ochomusic.module.MultiLyricsModule
import com.ocho.ochomusic.module.ResolveResult
import com.ocho.ochomusic.module.ResolvedLinkResult
import com.ocho.ochomusic.module.ServerListModule
import com.ocho.ochomusic.module.ServerProblem
import com.ocho.ochomusic.module.ServiceIntegrationModule
import com.ocho.ochomusic.module.SourceModule
import com.ocho.ochomusic.module.TrackMetadata
import com.ocho.ochomusic.module.TrackQuery
import com.ocho.ochomusic.module.bridge.shared.BridgeReply
import com.ocho.ochomusic.module.bridge.shared.BridgeResponse
import com.ocho.ochomusic.module.bridge.shared.HostBridge
import com.ocho.ochomusic.module.bridge.shared.ModuleBridge
import com.ocho.ochomusic.module.bridge.shared.SurfaceBridge
import com.ocho.ochomusic.module.catalog.AccountInfo
import com.ocho.ochomusic.module.catalog.AlbumItem
import com.ocho.ochomusic.module.catalog.AlbumPage
import com.ocho.ochomusic.module.catalog.ArtistEditorial
import com.ocho.ochomusic.module.catalog.ArtistItemsContinuationPage
import com.ocho.ochomusic.module.catalog.ArtistItemsPage
import com.ocho.ochomusic.module.catalog.ArtistPage
import com.ocho.ochomusic.module.catalog.BackendAudioStream
import com.ocho.ochomusic.module.catalog.BackendVideoStreams
import com.ocho.ochomusic.module.catalog.BrowseEndpoint
import com.ocho.ochomusic.module.catalog.BrowseResult
import com.ocho.ochomusic.module.catalog.CanvasArtwork
import com.ocho.ochomusic.module.catalog.CaptionCue
import com.ocho.ochomusic.module.catalog.CaptionTrackInfo
import com.ocho.ochomusic.module.catalog.ChartsPage
import com.ocho.ochomusic.module.catalog.CoverCandidate
import com.ocho.ochomusic.module.catalog.ExplorePage
import com.ocho.ochomusic.module.catalog.HistoryPage
import com.ocho.ochomusic.module.catalog.HomePage
import com.ocho.ochomusic.module.catalog.LibraryContinuationPage
import com.ocho.ochomusic.module.catalog.LibraryPage
import com.ocho.ochomusic.module.catalog.LyricsProviderDescriptor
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
import com.ocho.ochomusic.module.catalog.SongDetailBundle
import com.ocho.ochomusic.module.catalog.SongItem
import com.ocho.ochomusic.module.catalog.StreamTrackingInfo
import com.ocho.ochomusic.module.catalog.VideoCaptionsInfo
import com.ocho.ochomusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64

// core features plus byos pack capabilities (catalog, multi-lyrics, cover, canvas, extended metadata) are gated by adds and about flags
open class BridgedModule private constructor(private val bridge: ModuleBridge, about: Wire.About) :
    SourceModule,
    LyricsModule,
    MultiLyricsModule,
    LookModule,
    ExtendedMetadataModule,
    CatalogModule,
    CoverModule,
    CanvasModule,
    ServiceIntegrationModule,
    ModuleArt,
    ModuleFields,
    ModuleIdentity {

    override val info = about.info
    override val adds = about.adds
    override val signIn = about.signIn
    override val icon = about.icon
    override val banner = about.banner
    override val category = about.category
    override val subcategory = about.subcategory
    override val flairs = about.flairs
    val itemsLabel: String = about.itemsLabel
    val itemsAbout: String = about.itemsAbout

    val supportsCatalog: Boolean = about.isCatalog
    val supportsMultiLyrics: Boolean = about.isMultiLyrics
    val supportsCover: Boolean = about.isCover
    val supportsCanvas: Boolean = about.isCanvas
    val supportsExtendedMetadata: Boolean = about.isExtendedMetadata
    val supportsServiceIntegration: Boolean = about.isServiceIntegration
    override val integrationCapabilities: Set<IntegrationCapability> = about.integrationCapabilities

    /** live framebuffer surface when the zip's code implements SurfaceModule; null for older or non-surface zips */
    val surface: SurfaceBridge? = (bridge as? SurfaceBridge)?.takeIf { runCatching { it.hasSurface() }.getOrDefault(false) }

    private val callIds = AtomicLong()

    override fun attach(host: ModuleHost) = bridge.attach(HostEnd(host))

    // a pack whose sandbox died or got muddled can't say, so it reads as wanting a new sign in rather than crashing whoever asked
    override fun accountState(): AccountState =
        runCatching { Wire.accountFrom(ask("accountState")) }.getOrElse { AccountState.Expired(StoppedAnswering) }

    override fun onSignInHeader(name: String, value: String, url: String): Boolean = runCatching {
        (ask("onSignInHeader", buildJsonObject {
            put("name", name)
            put("value", value)
            put("url", url)
        }) as? JsonPrimitive)?.contentOrNull == "true"
    }.getOrDefault(false)

    override suspend fun verifyAccount(): AccountState = Wire.accountFrom(call("verifyAccount"))

    override fun signOut() {
        runCatching { ask("signOut") }
    }

    override val choices: List<ModuleChoice> get() = runCatching { Wire.choicesFrom(ask("choices")) }.getOrDefault(emptyList())

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        Wire.resultFrom(call("resolve", songArgs(track, picks)), ::license)

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult =
        Wire.resultFrom(call("diagnose", songArgs(track, picks)) { report(Wire.stepFrom(Wire.objectOf(it))) }, ::license)

    override suspend fun lyrics(track: TrackQuery): String? =
        (call("lyrics", buildJsonObject { put("track", Wire.trackToJson(track)) }) as? JsonPrimitive)?.contentOrNull

    override val lyricsProviders: List<LyricsProviderDescriptor>
        get() = if (!supportsMultiLyrics) emptyList() else runCatching {
            Wire.decodeOrDefault<List<LyricsProviderDescriptor>>(ask("lyricsProviders"), emptyList())
        }.getOrDefault(emptyList())

    override suspend fun lyricsFrom(providerId: String, track: TrackQuery): String? =
        (call("lyricsFrom", buildJsonObject {
            put("providerId", providerId)
            put("track", Wire.trackToJson(track))
        }) as? JsonPrimitive)?.contentOrNull

    override suspend fun metadata(track: TrackQuery): TrackMetadata? =
        Wire.metadataFrom(call("metadata", buildJsonObject { put("track", Wire.trackToJson(track)) }))

    override suspend fun songDetailBundle(track: TrackQuery): SongDetailBundle? =
        if (!supportsExtendedMetadata) null else Wire.decodeOrNull(call("songDetailBundle", buildJsonObject { put("track", Wire.trackToJson(track)) }))

    override suspend fun albumAbout(albumTitle: String, artistName: String?): String? =
        if (!supportsExtendedMetadata) null else (call("albumAbout", buildJsonObject {
            put("albumTitle", albumTitle)
            put("artistName", artistName)
        }) as? JsonPrimitive)?.contentOrNull

    override suspend fun artistGenre(artistName: String): String? =
        if (!supportsExtendedMetadata) null else (call("artistGenre", buildJsonObject { put("artistName", artistName) }) as? JsonPrimitive)?.contentOrNull

    override val look: Map<String, String> get() = runCatching { Wire.mapFrom(ask("look")) }.getOrDefault(emptyMap())

    override val fields: List<ModuleField> get() = runCatching { Wire.fieldsFrom(ask("fields")) }.getOrDefault(emptyList())

    override fun onFields(values: Map<String, String>) {
        runCatching { ask("onFields", buildJsonObject { put("values", Wire.mapToJson(values)) }) }
    }

    // ---- cover and canvas ----

    override suspend fun searchCovers(track: TrackQuery): List<CoverCandidate> =
        if (!supportsCover) emptyList() else Wire.decodeOrDefault(call("searchCovers", buildJsonObject { put("track", Wire.trackToJson(track)) }), emptyList())

    override suspend fun resolveArtistImage(artistName: String, artistId: String?): String? =
        if (!supportsCover) null else (call("resolveArtistImage", buildJsonObject {
            put("artistName", artistName)
            put("artistId", artistId)
        }) as? JsonPrimitive)?.contentOrNull

    override suspend fun canvasForTrack(
        track: TrackQuery,
        preferredOrder: List<String>,
        allowSpotify: Boolean,
        storefront: String,
    ): CanvasArtwork? = if (!supportsCanvas) null else Wire.decodeOrNull(
        call("canvasForTrack", buildJsonObject {
            put("track", Wire.trackToJson(track))
            put("preferredOrder", Wire.strings(preferredOrder))
            put("allowSpotify", allowSpotify)
            put("storefront", storefront)
        }),
    )

    override suspend fun artistEditorial(artistName: String): ArtistEditorial? =
        if (!supportsCanvas) null else Wire.decodeOrNull(call("artistEditorial", buildJsonObject { put("artistName", artistName) }))

    override suspend fun artistVideoCanvas(track: TrackQuery): CanvasArtwork? =
        if (!supportsCanvas) null else Wire.decodeOrNull(call("artistVideoCanvas", buildJsonObject { put("track", Wire.trackToJson(track)) }))

    override fun warmUpCanvas() {
        if (supportsCanvas) runCatching { ask("warmUpCanvas") }
    }

    override fun forgetCanvasSession() {
        if (supportsCanvas) runCatching { ask("forgetCanvasSession") }
    }

    override fun hasSpotifyCanvasSession(): Boolean =
        supportsCanvas && runCatching { (ask("hasSpotifyCanvasSession") as? JsonPrimitive)?.booleanOrNull == true }.getOrDefault(false)

    override fun trimCanvasMemory() {
        if (supportsCanvas) runCatching { ask("trimCanvasMemory") }
    }

    // ---- catalog backend ----

    override fun configureSession(config: CatalogSessionConfig) {
        if (supportsCatalog) runCatching { ask("configureSession", buildJsonObject { put("config", Wire.encode(config)) }) }
    }

    override fun currentVisitorData(): String? =
        if (!supportsCatalog) null else runCatching { (ask("currentVisitorData") as? JsonPrimitive)?.contentOrNull }.getOrNull()

    override fun hasSessionToken(): Boolean =
        supportsCatalog && runCatching { (ask("hasSessionToken") as? JsonPrimitive)?.booleanOrNull == true }.getOrDefault(false)

    override suspend fun refreshVisitorData(): String? =
        if (!supportsCatalog) null else (call("refreshVisitorData") as? JsonPrimitive)?.contentOrNull

    override fun clearGuestSession() {
        if (supportsCatalog) runCatching { ask("clearGuestSession") }
    }

    override suspend fun prewarm() {
        if (supportsCatalog) runCatching { call("prewarm") }
    }

    override fun trimMemory() {
        if (supportsCatalog) runCatching { ask("trimMemory") }
        if (supportsServiceIntegration) runCatching { ask("trimIntegrationMemory") }
    }

    // ---- service integration ----

    override fun profile(): IntegrationProfile? =
        if (!supportsServiceIntegration) null else runCatching { Wire.decodeOrNull<IntegrationProfile>(ask("integrationProfile")) }.getOrNull()

    override fun shareUrlFor(kind: String, id: String): String? =
        if (!supportsServiceIntegration) null else runCatching {
            (ask("integrationShareUrlFor", buildJsonObject {
                put("kind", kind)
                put("id", id)
            }) as? JsonPrimitive)?.contentOrNull
        }.getOrNull()

    override suspend fun playlists(limit: Int): List<IntegrationPlaylist> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationPlaylists", buildJsonObject { put("limit", limit) }),
            emptyList(),
        )

    override suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationPlaylistTracks", buildJsonObject { put("playlist", Wire.encode(playlist)) }),
            emptyList(),
        )

    override suspend fun savedAlbums(limit: Int): List<IntegrationAlbum> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationSavedAlbums", buildJsonObject { put("limit", limit) }),
            emptyList(),
        )

    override suspend fun albumTracks(album: IntegrationAlbum): List<IntegrationTrack> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationAlbumTracks", buildJsonObject { put("album", Wire.encode(album)) }),
            emptyList(),
        )

    override suspend fun listeningHistory(limit: Int): List<IntegrationHistoryEntry> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationListeningHistory", buildJsonObject { put("limit", limit) }),
            emptyList(),
        )

    override suspend fun resolveLink(url: String): ResolvedLinkResult? =
        if (!supportsServiceIntegration) null else Wire.decodeOrNull(
            call("integrationResolveLink", buildJsonObject { put("url", url) }),
        )

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult =
        if (!supportsServiceIntegration) IntegrationSearchResult() else Wire.decodeOrDefault(
            call("integrationSearch", buildJsonObject {
                put("query", query)
                put("limit", limit)
            }),
            IntegrationSearchResult(),
        )

    override suspend fun personalizedShelves(): List<IntegrationShelf> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationPersonalizedShelves"),
            emptyList(),
        )

    override suspend fun categories(): List<IntegrationCategory> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationCategories"),
            emptyList(),
        )

    override suspend fun recommendations(
        seedTracks: List<String>,
        seedArtists: List<String>,
        limit: Int,
    ): List<IntegrationTrack> =
        if (!supportsServiceIntegration) emptyList() else Wire.decodeOrDefault(
            call("integrationRecommendations", buildJsonObject {
                put("seedTracks", Wire.strings(seedTracks))
                put("seedArtists", Wire.strings(seedArtists))
                put("limit", limit)
            }),
            emptyList(),
        )

    override suspend fun topStats(timeRange: String, limit: Int): IntegrationTopStats =
        if (!supportsServiceIntegration) IntegrationTopStats(timeRange) else Wire.decodeOrDefault(
            call("integrationTopStats", buildJsonObject {
                put("timeRange", timeRange)
                put("limit", limit)
            }),
            IntegrationTopStats(timeRange),
        )

    override suspend fun matchTrackLink(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        isrc: String?,
    ): String? =
        if (!supportsServiceIntegration) null else (call("integrationMatchTrackLink", buildJsonObject {
            put("title", title)
            put("artists", Wire.strings(artists))
            album?.let { put("album", it) }
            durationMs?.let { put("durationMs", it) }
            isrc?.let { put("isrc", it) }
        }) as? JsonPrimitive)?.contentOrNull

    override suspend fun setTrackLiked(trackId: String, liked: Boolean): Boolean =
        supportsServiceIntegration && (call("integrationSetTrackLiked", buildJsonObject {
            put("trackId", trackId)
            put("liked", liked)
        }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun createServicePlaylist(name: String, description: String?): IntegrationPlaylist? =
        if (!supportsServiceIntegration) null else Wire.decodeOrNull(
            call("integrationCreatePlaylist", buildJsonObject {
                put("name", name)
                description?.let { put("description", it) }
            }),
        )

    override suspend fun renameServicePlaylist(playlistId: String, newName: String): Boolean =
        supportsServiceIntegration && (call("integrationRenamePlaylist", buildJsonObject {
            put("playlistId", playlistId)
            put("newName", newName)
        }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>): Boolean =
        supportsServiceIntegration && (call("integrationAddTracksToPlaylist", buildJsonObject {
            put("playlistId", playlistId)
            put("trackIds", Wire.strings(trackIds))
        }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>): Boolean =
        supportsServiceIntegration && (call("integrationRemoveTracksFromPlaylist", buildJsonObject {
            put("playlistId", playlistId)
            put("trackIds", Wire.strings(trackIds))
        }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun releaseWebViews() {
        if (supportsCatalog) runCatching { call("releaseWebViews") }
    }

    override fun forceRefreshStream(itemId: String) {
        if (supportsCatalog) runCatching { ask("forceRefreshStream", buildJsonObject { put("itemId", itemId) }) }
    }

    override suspend fun searchSuggestions(query: String): SearchSuggestions =
        Wire.decodeOrDefault(call("searchSuggestions", buildJsonObject { put("query", query) }), SearchSuggestions())

    override suspend fun searchSummary(query: String): SearchSummaryPage =
        Wire.decodeOrDefault(call("searchSummary", buildJsonObject { put("query", query) }), SearchSummaryPage())

    override suspend fun search(query: String, filter: SearchFilter): SearchResult =
        Wire.decodeOrDefault(call("search", buildJsonObject { put("query", query); put("filter", filter.value) }), SearchResult())

    override suspend fun searchContinuation(continuation: String): SearchResult =
        Wire.decodeOrDefault(call("searchContinuation", buildJsonObject { put("continuation", continuation) }), SearchResult())

    override suspend fun home(continuation: String?, params: String?): HomePage =
        Wire.decodeOrDefault(call("home", buildJsonObject { put("continuation", continuation); put("params", params) }), HomePage())

    override suspend fun explore(): ExplorePage =
        Wire.decodeOrDefault(call("explore"), ExplorePage())

    override suspend fun charts(continuation: String?): ChartsPage =
        Wire.decodeOrDefault(call("charts", buildJsonObject { put("continuation", continuation) }), ChartsPage())

    override suspend fun moodAndGenres(): List<MoodAndGenres> =
        Wire.decodeOrDefault(call("moodAndGenres"), emptyList())

    override suspend fun newReleaseAlbums(): List<AlbumItem> =
        Wire.decodeOrDefault(call("newReleaseAlbums"), emptyList())

    override suspend fun browse(browseId: String, params: String?): BrowseResult =
        Wire.decodeOrDefault(call("browse", buildJsonObject { put("browseId", browseId); put("params", params) }), BrowseResult())

    override suspend fun artist(browseId: String): ArtistPage? =
        Wire.decodeArtistPage(call("artist", buildJsonObject { put("browseId", browseId) }))

    override suspend fun artistItems(endpoint: BrowseEndpoint): ArtistItemsPage? =
        Wire.decodeOrNull(call("artistItems", buildJsonObject { put("endpoint", Wire.encode(endpoint)) }))

    override suspend fun artistItemsContinuation(continuation: String): ArtistItemsContinuationPage? =
        Wire.decodeOrNull(call("artistItemsContinuation", buildJsonObject { put("continuation", continuation) }))

    override suspend fun album(browseId: String, withSongs: Boolean): AlbumPage? =
        Wire.decodeOrNull(call("album", buildJsonObject { put("browseId", browseId); put("withSongs", withSongs) }))

    override suspend fun albumSongs(playlistId: String): List<SongItem> =
        Wire.decodeOrDefault(call("albumSongs", buildJsonObject { put("playlistId", playlistId) }), emptyList())

    override suspend fun playlist(playlistId: String): PlaylistPage? =
        Wire.decodeOrNull(call("playlist", buildJsonObject { put("playlistId", playlistId) }))

    override suspend fun playlistContinuation(continuation: String): PlaylistContinuationPage? =
        Wire.decodeOrNull(call("playlistContinuation", buildJsonObject { put("continuation", continuation) }))

    override suspend fun mediaInfo(videoId: String): MediaInfo? =
        Wire.decodeOrNull(call("mediaInfo", buildJsonObject { put("videoId", videoId) }))

    override suspend fun channelId(browseId: String): String? =
        (call("channelId", buildJsonObject { put("browseId", browseId) }) as? JsonPrimitive)?.contentOrNull

    override suspend fun next(endpoint: WatchEndpoint, continuation: String?): NextResult? =
        Wire.decodeNextResult(call("next", buildJsonObject { put("endpoint", Wire.encode(endpoint)); put("continuation", continuation) }))

    override suspend fun related(endpoint: BrowseEndpoint): RelatedPage? =
        Wire.decodeRelatedPage(call("related", buildJsonObject { put("endpoint", Wire.encode(endpoint)) }))

    override suspend fun queue(videoIds: List<String>?, playlistId: String?): List<SongItem> =
        Wire.decodeOrDefault(call("queue", buildJsonObject {
            videoIds?.let { put("videoIds", Wire.strings(it)) }
            put("playlistId", playlistId)
        }), emptyList())

    override suspend fun resolveAudioStream(
        videoId: String,
        playlistId: String?,
        quality: String,
        networkMetered: Boolean,
        preferVideo: Boolean,
        preferStudio: Boolean,
        preferMp4: Boolean,
    ): BackendAudioStream? = Wire.decodeOrNull(
        call("resolveAudioStream", buildJsonObject {
            put("videoId", videoId)
            put("playlistId", playlistId)
            put("quality", quality)
            put("networkMetered", networkMetered)
            put("preferVideo", preferVideo)
            put("preferStudio", preferStudio)
            put("preferMp4", preferMp4)
        }),
    )

    override suspend fun resolveVideoStreams(videoId: String): BackendVideoStreams? =
        Wire.decodeOrNull(call("resolveVideoStreams", buildJsonObject { put("videoId", videoId) }))

    override suspend fun captions(videoId: String): String? =
        (call("captions", buildJsonObject { put("videoId", videoId) }) as? JsonPrimitive)?.contentOrNull

    override suspend fun videoCaptions(videoId: String): VideoCaptionsInfo? =
        Wire.decodeOrNull(call("videoCaptions", buildJsonObject { put("videoId", videoId) }))

    override suspend fun captionCues(captions: VideoCaptionsInfo, track: CaptionTrackInfo): List<CaptionCue> =
        Wire.decodeOrDefault(call("captionCues", buildJsonObject {
            put("captions", Wire.encode(captions))
            put("track", Wire.encode(track))
        }), emptyList())

    override suspend fun transcript(videoId: String): String? =
        (call("transcript", buildJsonObject { put("videoId", videoId) }) as? JsonPrimitive)?.contentOrNull

    override suspend fun accountInfo(): AccountInfo? =
        Wire.decodeOrNull(call("accountInfo"))

    override suspend fun musicHistory(hlOverride: String?, maxRequests: Int): HistoryPage? =
        Wire.decodeOrNull(call("musicHistory", buildJsonObject {
            put("hlOverride", hlOverride)
            put("maxRequests", maxRequests)
        }))

    override suspend fun library(browseId: String, tabIndex: Int): LibraryPage? =
        Wire.decodeOrNull(call("library", buildJsonObject { put("browseId", browseId); put("tabIndex", tabIndex) }))

    override suspend fun libraryContinuation(continuation: String): LibraryContinuationPage? =
        Wire.decodeOrNull(call("libraryContinuation", buildJsonObject { put("continuation", continuation) }))

    override suspend fun likeVideo(videoId: String, like: Boolean): Boolean =
        (call("likeVideo", buildJsonObject { put("videoId", videoId); put("like", like) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun likePlaylist(playlistId: String, like: Boolean): Boolean =
        (call("likePlaylist", buildJsonObject { put("playlistId", playlistId); put("like", like) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun subscribeChannel(channelId: String, subscribe: Boolean): Boolean =
        (call("subscribeChannel", buildJsonObject { put("channelId", channelId); put("subscribe", subscribe) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun toggleSongLibrary(songId: String, addToLibrary: Boolean): Boolean =
        (call("toggleSongLibrary", buildJsonObject { put("songId", songId); put("addToLibrary", addToLibrary) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun feedback(tokens: List<String>): Boolean =
        (call("feedback", buildJsonObject { put("tokens", Wire.strings(tokens)) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun createPlaylist(title: String): String? =
        (call("createPlaylist", buildJsonObject { put("title", title) }) as? JsonPrimitive)?.contentOrNull

    override suspend fun renamePlaylist(playlistId: String, name: String): Boolean =
        (call("renamePlaylist", buildJsonObject { put("playlistId", playlistId); put("name", name) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun deletePlaylist(playlistId: String): Boolean =
        (call("deletePlaylist", buildJsonObject { put("playlistId", playlistId) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun addToPlaylist(playlistId: String, videoId: String): Boolean =
        (call("addToPlaylist", buildJsonObject { put("playlistId", playlistId); put("videoId", videoId) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun addVideosToPlaylist(playlistId: String, videoIds: List<String>): Boolean =
        (call("addVideosToPlaylist", buildJsonObject { put("playlistId", playlistId); put("videoIds", Wire.strings(videoIds)) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun addVideosToPlaylistWithSetVideoIds(playlistId: String, videoIds: List<String>): List<Pair<String, String>> =
        Wire.decodeOrDefault<List<List<String>>>(
            call("addVideosToPlaylistWithSetVideoIds", buildJsonObject { put("playlistId", playlistId); put("videoIds", Wire.strings(videoIds)) }),
            emptyList(),
        ).mapNotNull { pair -> if (pair.size >= 2) pair[0] to pair[1] else null }

    override suspend fun addPlaylistToPlaylist(playlistId: String, addPlaylistId: String): Boolean =
        (call("addPlaylistToPlaylist", buildJsonObject { put("playlistId", playlistId); put("addPlaylistId", addPlaylistId) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): Boolean =
        (call("removeFromPlaylist", buildJsonObject { put("playlistId", playlistId); put("videoId", videoId); put("setVideoId", setVideoId) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun moveSongPlaylist(playlistId: String, setVideoId: String, successorSetVideoId: String?): Boolean =
        (call("moveSongPlaylist", buildJsonObject { put("playlistId", playlistId); put("setVideoId", setVideoId); put("successorSetVideoId", successorSetVideoId) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun playbackTracking(videoId: String, playlistId: String?): StreamTrackingInfo? =
        if (!supportsCatalog) null else Wire.decodeOrNull(call("playbackTracking", buildJsonObject {
            put("videoId", videoId)
            put("playlistId", playlistId)
        }))

    override suspend fun registerPlayback(tracking: StreamTrackingInfo, cpn: String): Boolean =
        supportsCatalog && (call("registerPlayback", buildJsonObject { put("tracking", Wire.encode(tracking)); put("cpn", cpn) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun reportAtr(tracking: StreamTrackingInfo, cpn: String): Boolean =
        supportsCatalog && (call("reportAtr", buildJsonObject { put("tracking", Wire.encode(tracking)); put("cpn", cpn) }) as? JsonPrimitive)?.booleanOrNull == true

    override suspend fun reportWatchtime(
        tracking: StreamTrackingInfo,
        cpn: String,
        playedSeconds: Double,
        totalSeconds: Double,
        startSeconds: Double,
        isFinal: Boolean,
    ): Boolean =
        supportsCatalog && (call("reportWatchtime", buildJsonObject {
            put("tracking", Wire.encode(tracking))
            put("cpn", cpn)
            put("playedSeconds", playedSeconds)
            put("totalSeconds", totalSeconds)
            put("startSeconds", startSeconds)
            put("isFinal", isFinal)
        }) as? JsonPrimitive)?.booleanOrNull == true

    // ---- servers and items ----

    val servers: List<ModuleServer> get() = runCatching { Wire.serversFrom(ask("servers")) }.getOrDefault(emptyList())

    suspend fun addServer(link: String): ServerProblem? = Wire.serverProblemFrom(call("addServer", buildJsonObject { put("link", link) }))

    fun removeServer(url: String) {
        ask("removeServer", buildJsonObject { put("url", url) })
    }

    val items: List<ModuleItem> get() = runCatching { Wire.itemsFrom(ask("items")) }.getOrDefault(emptyList())

    suspend fun addZip(fileName: String, bytes: ByteArray): ItemsAdded =
        Wire.addedFrom(call("addZip", buildJsonObject { put("fileName", fileName) }, data = bytes))

    suspend fun addLink(link: String): ItemsAdded = Wire.addedFrom(call("addLink", buildJsonObject { put("link", link) }))

    fun removeItem(id: String) {
        ask("removeItem", buildJsonObject { put("id", id) })
    }

    fun close() = bridge.close()

    private fun ask(method: String, args: JsonObject = Wire.Empty): JsonElement = Wire.parse(bridge.ask(method, args.toString()))

    private suspend fun call(method: String, args: JsonObject = Wire.Empty, data: ByteArray? = null, onStep: (String) -> Unit = {}): JsonElement {
        val id = callIds.incrementAndGet()
        // a page the pack never answers would load forever; page loads get a limit, slow work like adding a zip doesn't
        val limit = if (method in PageCalls) PageCallLimitMs else Long.MAX_VALUE
        val answer = withTimeoutOrNull(limit) { suspendCancellableCoroutine<String> { continuation ->
            continuation.invokeOnCancellation { bridge.cancel(id) }
            bridge.start(id, method, args.toString(), data, object : BridgeReply {
                override fun step(json: String) = onStep(json)
                override fun done(json: String) = continuation.resume(json)
                override fun failed(message: String) = continuation.resumeWithException(IOException(message))
            })
        } } ?: throw IOException("The pack didn't answer in time")
        return Wire.parse(answer)
    }

    private fun songArgs(track: TrackQuery, picks: Map<String, String>) = buildJsonObject {
        put("track", Wire.trackToJson(track))
        put("picks", Wire.mapToJson(picks))
    }

    private fun license(id: String) = LicenseServer { challenge ->
        val answer = ask("license", buildJsonObject {
            put("id", id)
            put("challenge", Base64.encode(challenge))
        })
        Base64.decode((answer as? JsonPrimitive)?.contentOrNull ?: throw IOException("The module gave no license"))
    }

    private class HostEnd(private val host: ModuleHost) : HostBridge {
        override fun get(key: String): String? = host.storage.get(key)

        override fun set(key: String, value: String?) = host.storage.set(key, value)

        override fun http(head: String, body: ByteArray?): BridgeResponse {
            val response = host.http(Wire.requestFrom(Wire.objectOf(head), body))
            return BridgeResponse(response.code, Wire.mapToJson(response.headers).toString(), response.body)
        }

        override fun log(message: String) = host.log(message)

        override fun folder(): String = host.folder.path

        override fun platformContext(): Any? = host.platformContext
    }

    private class WithServers(bridge: ModuleBridge, about: Wire.About) : BridgedModule(bridge, about), ServerListModule

    private class WithItems(bridge: ModuleBridge, about: Wire.About) : BridgedModule(bridge, about), ItemListModule

    private class WithBoth(bridge: ModuleBridge, about: Wire.About) : BridgedModule(bridge, about), ServerListModule, ItemListModule

    companion object {
        const val ModuleSideClass = "com.ocho.ochomusic.module.bridge.ModuleSide"

        // packs built before the rename carry the bridge under the old package name; they still load,
        // because only the shared interfaces cross and BridgeOnlyParent maps those to ocho's own
        private const val LegacyModuleSideClass = "com.mochyy.mochymusic.module.bridge.ModuleSide"

        /** a fresh module-side bridge from a pack or zip class loader, old package name included */
        fun loadModuleSide(loader: ClassLoader): ModuleBridge {
            // the pack's own module side first: its api, wire and serializers are one self-consistent
            // copy inside the pack dex, and only the shared interfaces cross to ocho. the dex now
            // loads from memory, so the old file-loading refusal no longer applies
            var failure: Throwable? = null
            for (name in listOf(LegacyModuleSideClass, ModuleSideClass)) {
                val bridge = runCatching {
                    // the pack's own code looks its services up through the thread context
                    // class loader; left as ocho's, those lookups find ocho's copies (or
                    // nothing) and the pack bridge dies before it can open a provider
                    withPackLoader(loader) {
                        val side = loader.loadClass(name)
                        // the bridge must be the pack's own copy, defined by the pack loader.
                        // a host-loaded ModuleSide looks provider entry classes up in ocho's
                        // loader, where pack classes like EssentialsMetadataModule do not
                        // exist, and every provider dies with ClassNotFoundException
                        check(side.classLoader === loader) {
                            "$name was loaded by ${side.classLoader}, not the pack loader"
                        }
                        // hand it the pack loader explicitly, so opening a provider never
                        // depends on which loader happened to define ModuleSide
                        // pre-rename packs only have the no-arg constructor; their
                        // ModuleSide then uses its own defining loader, checked above
                        val withLoader = runCatching {
                            side.getDeclaredConstructor(ClassLoader::class.java)
                        }.getOrNull()
                        val instance = withLoader?.newInstance(loader)
                            ?: side.getDeclaredConstructor().newInstance()
                        when (instance) {
                            // a pre-rename pack implements the shared interfaces under
                            // their old names; adapt it to ocho's set
                            is com.mochyy.mochymusic.module.bridge.shared.ModuleBridge ->
                                LegacyBridgeAdapter(instance)
                            is ModuleBridge -> instance
                            else -> throw IllegalStateException(
                                "$name implements neither bridge interface",
                            )
                        }
                    }
                }.onFailure { if (failure == null) failure = it }.getOrNull()
                if (bridge != null) return PackThreadBridge(bridge, loader)
            }
            // no silent fallback: the host module side cannot cast pack providers to ocho's api,
            // so surface why the pack's own bridge refused to load instead of masking it
            throw IllegalStateException(
                "pack bridge load failed: ${failure?.javaClass?.simpleName}: ${failure?.message}" +
                    (failure?.cause?.let { " caused by ${it.javaClass.simpleName}: ${it.message}" } ?: ""),
                failure,
            )
        }

        // shown after "Sign in again ·" when a pack can't answer what its account is doing
        private const val StoppedAnswering = "it stopped answering"

        private const val PageCallLimitMs = 30_000L
        private val PageCalls = setOf(
            "artist", "artistItems", "artistItemsContinuation", "album", "albumSongs",
            "playlist", "playlistContinuation", "browse", "home", "explore", "charts",
            "moodAndGenres", "newReleaseAlbums", "related",
        )

        private fun rebrandLegacyAbout(about: Wire.About): Wire.About {
            val legacy = about.info.id.startsWith("mochy.") ||
                about.info.name.contains("Mochy", ignoreCase = true)
            if (!legacy) return about
            val info = about.info.copy(
                id = about.info.id.replace("mochy.", "ocho."),
                name = about.info.name.replace("Mochy", "Ocho"),
                description = about.info.description.replace("Mochy", "Ocho"),
            )
            return Wire.About(
                info = info,
                adds = about.adds,
                signIn = about.signIn,
                servers = about.servers,
                items = about.items,
                itemsLabel = about.itemsLabel,
                itemsAbout = about.itemsAbout,
                icon = about.icon,
                banner = about.banner,
                isCatalog = about.isCatalog,
                isMultiLyrics = about.isMultiLyrics,
                isCover = about.isCover,
                isCanvas = about.isCanvas,
                isExtendedMetadata = about.isExtendedMetadata,
                isServiceIntegration = about.isServiceIntegration,
                integrationCapabilities = about.integrationCapabilities,
                category = about.category,
                subcategory = about.subcategory,
                flairs = about.flairs,
            )
        }

        /** builds a bridged module for entry on the far side of bridge; accepts api v3 (legacy zips) and v4 (byos packs) */
        fun open(bridge: ModuleBridge, entry: String): BridgedModule {
            val about = rebrandLegacyAbout(Wire.aboutFrom(Wire.objectOf(bridge.open(entry))))
            val version = about.info.apiVersion
            if (version != MODULE_API_VERSION && version != 3) {
                throw IOException("It's made for module API $version, this Ocho has $MODULE_API_VERSION")
            }
            if (about.info.id.isBlank()) throw IOException("It doesn't say what it is")
            return when {
                about.servers && about.items -> WithBoth(bridge, about)
                about.servers -> WithServers(bridge, about)
                about.items -> WithItems(bridge, about)
                else -> BridgedModule(bridge, about)
            }
        }
    }
}

/** runs [block] with the pack's class loader as the thread context loader, then restores ocho's */
internal inline fun <T> withPackLoader(loader: ClassLoader, block: () -> T): T {
    val thread = Thread.currentThread()
    val previous = thread.contextClassLoader
    thread.contextClassLoader = loader
    try {
        return block()
    } finally {
        thread.contextClassLoader = previous
    }
}

/**
 * a pre-rename pack's bridge, adapted to ocho's shared interfaces. the pack implements
 * com.mochyy...shared.ModuleBridge and calls back through the matching legacy HostBridge
 * and BridgeReply, so each crossing converts between the two identical sets
 */
internal class LegacyBridgeAdapter(
    private val delegate: com.mochyy.mochymusic.module.bridge.shared.ModuleBridge,
) : ModuleBridge, SurfaceBridge {

    private val surface: com.mochyy.mochymusic.module.bridge.shared.SurfaceBridge?
        get() = delegate as? com.mochyy.mochymusic.module.bridge.shared.SurfaceBridge

    // answers carry sealed-type tags under the pack's old package name; retag them to
    // ocho's, and ocho's questions back to the pack's, or every page of songs fails to read
    private fun fromPack(json: String) = Wire.retagTypes(json, LegacyPackage, OchoPackage)

    private fun toPack(json: String) = Wire.retagTypes(json, OchoPackage, LegacyPackage)

    override fun open(entry: String): String = fromPack(delegate.open(entry))

    override fun attach(host: HostBridge) {
        delegate.attach(object : com.mochyy.mochymusic.module.bridge.shared.HostBridge {
            override fun get(key: String): String? = host.get(key)
            override fun set(key: String, value: String?) = host.set(key, value)
            override fun http(
                head: String,
                body: ByteArray?,
            ): com.mochyy.mochymusic.module.bridge.shared.BridgeResponse {
                val answer = host.http(head, body)
                return com.mochyy.mochymusic.module.bridge.shared.BridgeResponse(
                    answer.code,
                    answer.headers,
                    answer.body,
                )
            }
            override fun log(message: String) = host.log(message)
            override fun folder(): String = host.folder()
            override fun platformContext(): Any? = host.platformContext()
        })
    }

    override fun ask(method: String, args: String): String = fromPack(delegate.ask(method, toPack(args)))

    override fun start(id: Long, method: String, args: String, data: ByteArray?, reply: BridgeReply) {
        delegate.start(
            id,
            method,
            toPack(args),
            data,
            object : com.mochyy.mochymusic.module.bridge.shared.BridgeReply {
                override fun step(json: String) = reply.step(fromPack(json))
                override fun done(json: String) = reply.done(fromPack(json))
                override fun failed(message: String) = reply.failed(message)
            },
        )
    }

    override fun cancel(id: Long) = delegate.cancel(id)

    override fun close() = delegate.close()

    override fun hasSurface(): Boolean = surface?.hasSurface() ?: false
    override fun surfaceStart(assetPath: String, dataDir: String, extraPaths: Array<String>?): Int =
        surface?.surfaceStart(assetPath, dataDir, extraPaths) ?: -1
    override fun surfaceSize(): IntArray = surface?.surfaceSize() ?: intArrayOf(0, 0)
    override fun surfaceTick(): Boolean = surface?.surfaceTick() ?: false
    override fun surfaceCopyFrame(pixels: IntArray, lastSeq: Long): Long =
        surface?.surfaceCopyFrame(pixels, lastSeq) ?: -1L
    override fun surfaceSetPaused(paused: Boolean) = surface?.surfaceSetPaused(paused) ?: Unit
    override fun surfaceKey(keyCode: Int, pressed: Boolean) =
        surface?.surfaceKey(keyCode, pressed) ?: Unit
    override fun surfaceTurn(delta: Int) = surface?.surfaceTurn(delta) ?: Unit
    override fun surfaceLastError(): String = surface?.surfaceLastError() ?: ""

    private companion object {
        const val LegacyPackage = "com.mochyy.mochymusic."
        const val OchoPackage = "com.ocho.ochomusic."
    }
}

/**
 * a pack bridge that always enters pack code with the pack's own class loader in place:
 * service lookups inside the pack (http engine, script engine, coroutines) resolve against
 * the pack dex instead of ocho's, on every call and not just the first
 */
private class PackThreadBridge(
    private val delegate: ModuleBridge,
    private val loader: ClassLoader,
) : ModuleBridge, SurfaceBridge {
    override fun open(entry: String): String = withPackLoader(loader) { delegate.open(entry) }
    override fun attach(host: HostBridge) = withPackLoader(loader) { delegate.attach(host) }
    override fun ask(method: String, args: String): String = withPackLoader(loader) { delegate.ask(method, args) }
    override fun start(id: Long, method: String, args: String, data: ByteArray?, reply: BridgeReply) =
        withPackLoader(loader) { delegate.start(id, method, args, data, reply) }
    override fun cancel(id: Long) = withPackLoader(loader) { delegate.cancel(id) }
    override fun close() = withPackLoader(loader) { delegate.close() }

    private val surface: SurfaceBridge? get() = delegate as? SurfaceBridge
    override fun hasSurface(): Boolean = withPackLoader(loader) { surface?.hasSurface() ?: false }
    override fun surfaceStart(assetPath: String, dataDir: String, extraPaths: Array<String>?): Int =
        withPackLoader(loader) { surface?.surfaceStart(assetPath, dataDir, extraPaths) ?: -1 }
    override fun surfaceSize(): IntArray = withPackLoader(loader) { surface?.surfaceSize() ?: intArrayOf(0, 0) }
    override fun surfaceTick(): Boolean = withPackLoader(loader) { surface?.surfaceTick() ?: false }
    override fun surfaceCopyFrame(pixels: IntArray, lastSeq: Long): Long =
        withPackLoader(loader) { surface?.surfaceCopyFrame(pixels, lastSeq) ?: -1L }
    override fun surfaceSetPaused(paused: Boolean) { withPackLoader(loader) { surface?.surfaceSetPaused(paused) } }
    override fun surfaceKey(keyCode: Int, pressed: Boolean) { withPackLoader(loader) { surface?.surfaceKey(keyCode, pressed) } }
    override fun surfaceTurn(delta: Int) { withPackLoader(loader) { surface?.surfaceTurn(delta) } }
    override fun surfaceLastError(): String = withPackLoader(loader) { surface?.surfaceLastError() ?: "" }
}

/** parent of a module or .ochopck class loader: only java/android boot classes and the bridge shared package cross */
class BridgeOnlyParent(private val ocho: ClassLoader) : ClassLoader(String::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
        name.startsWith(SharedPackage) -> ocho.loadClass(name)
        // a pack built before the rename asks for the shared interfaces under the old
        // package name. ocho carries those exact names itself (LegacyShared.kt) and
        // hands over its own copies under the name asked for: android refuses an
        // interface that resolves to a differently named class, so mapping the old
        // name onto ocho's renamed interfaces makes the pack's ModuleSide unloadable
        name.startsWith(LegacySharedPackage) -> ocho.loadClass(name)
        // everything else stays the pack's own copy: its module api (under the old
        // com.mochyy name in a pre-rename pack), its wire serializers and its kotlin
        // libraries are one self-consistent set inside the pack dex, and only json
        // crosses the shared interfaces. mapping the api or kotlin to ocho's copies
        // mixes two sets whose class names and versions do not line up, and provider
        // entry classes then fail to load at all
        else -> super.loadClass(name, resolve)
    }

    private companion object {
        val SharedPackage = ModuleBridge::class.java.name.substringBeforeLast('.') + "."
        const val LegacySharedPackage = "com.mochyy.mochymusic.module.bridge.shared."
    }
}

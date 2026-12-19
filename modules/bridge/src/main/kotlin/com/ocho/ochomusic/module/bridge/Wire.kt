// the module api as json both ways for the bridge; anything missing reads as its default so older and newer packs stay compatible

package com.ocho.ochomusic.module.bridge

import com.ocho.ochomusic.module.AccountState
import com.ocho.ochomusic.module.CanvasModule
import com.ocho.ochomusic.module.CatalogModule
import com.ocho.ochomusic.module.CoverModule
import com.ocho.ochomusic.module.DiagnosticStep
import com.ocho.ochomusic.module.ExtendedMetadataModule
import com.ocho.ochomusic.module.FieldKind
import com.ocho.ochomusic.module.HttpRequest
import com.ocho.ochomusic.module.IntegrationCapability
import com.ocho.ochomusic.module.ItemListModule
import com.ocho.ochomusic.module.ItemProblem
import com.ocho.ochomusic.module.ItemsAdded
import com.ocho.ochomusic.module.LicenseServer
import com.ocho.ochomusic.module.MatchedTrack
import com.ocho.ochomusic.module.OchoModule
import com.ocho.ochomusic.module.ModuleArt
import com.ocho.ochomusic.module.ModuleChoice
import com.ocho.ochomusic.module.ModuleFeature
import com.ocho.ochomusic.module.ModuleField
import com.ocho.ochomusic.module.ModuleIdentity
import com.ocho.ochomusic.module.ModuleInfo
import com.ocho.ochomusic.module.ModuleItem
import com.ocho.ochomusic.module.ModuleServer
import com.ocho.ochomusic.module.MultiLyricsModule
import com.ocho.ochomusic.module.ResolveResult
import com.ocho.ochomusic.module.ServerListModule
import com.ocho.ochomusic.module.ServerProblem
import com.ocho.ochomusic.module.ServiceIntegrationModule
import com.ocho.ochomusic.module.SignInSpec
import com.ocho.ochomusic.module.SourceStream
import com.ocho.ochomusic.module.StreamDrm
import com.ocho.ochomusic.module.StreamFormat
import com.ocho.ochomusic.module.StreamOption
import com.ocho.ochomusic.module.TrackMetadata
import com.ocho.ochomusic.module.TrackQuery
import com.ocho.ochomusic.module.catalog.AlbumItem
import com.ocho.ochomusic.module.catalog.ArtistItem
import com.ocho.ochomusic.module.catalog.ArtistPage
import com.ocho.ochomusic.module.catalog.ArtistSection
import com.ocho.ochomusic.module.catalog.BrowseEndpoint
import com.ocho.ochomusic.module.catalog.CatalogItem
import com.ocho.ochomusic.module.catalog.NextResult
import com.ocho.ochomusic.module.catalog.PlaylistItem
import com.ocho.ochomusic.module.catalog.RelatedPage
import com.ocho.ochomusic.module.catalog.SearchResult
import com.ocho.ochomusic.module.catalog.SongItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

internal object Wire {

    /** what a module says about itself once it's made */
    class About(
        val info: ModuleInfo,
        val adds: Set<ModuleFeature>,
        val signIn: SignInSpec?,
        val servers: Boolean,
        val items: Boolean,
        val itemsLabel: String,
        val itemsAbout: String,
        val icon: String? = null,
        val banner: String? = null,
        val isCatalog: Boolean = false,
        val isMultiLyrics: Boolean = false,
        val isCover: Boolean = false,
        val isCanvas: Boolean = false,
        val isExtendedMetadata: Boolean = false,
        val isServiceIntegration: Boolean = false,
        val integrationCapabilities: Set<IntegrationCapability> = emptySet(),
        val category: String? = null,
        val subcategory: String? = null,
        val flairs: List<String> = emptyList(),
    )

    val Empty = JsonObject(emptyMap())

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    inline fun <reified T> encode(value: T): JsonElement = json.parseToJsonElement(json.encodeToString(value))

    // the last pack answer that wouldn't read, kept where diagnostics can find it:
    // a mismatch like this once emptied home and search with nothing to show for it
    @Volatile
    var lastDecodeError: String? = null

    inline fun <reified T> decodeOrNull(element: JsonElement?): T? {
        if (element == null || element is JsonNull) return null
        // an answer that doesn't fit the model used to vanish into "no answer from source pack"; say why so it can be fixed
        return runCatching { json.decodeFromString<T>(element.toString()) }
            .onFailure {
                lastDecodeError = it.message?.take(500)
                System.err.println("Wire: couldn't read the pack's answer: $lastDecodeError")
            }
            .getOrNull()
    }

    inline fun <reified T> decodeOrDefault(element: JsonElement?, default: T): T = decodeOrNull<T>(element) ?: default

    // a related page used to die whole if one album or song in it didn't fit the model,
    // and the hero card and autoplay just came back empty: read each list on its own
    // and drop only the entries that won't read
    fun decodeRelatedPage(element: JsonElement?): RelatedPage? {
        decodeOrNull<RelatedPage>(element)?.let { return it }
        val obj = element as? JsonObject ?: return null
        fun <T> items(key: String, read: (JsonElement) -> T?): List<T> =
            (obj[key] as? JsonArray).orEmpty().mapNotNull(read)
        val page = RelatedPage(
            songs = items("songs") { decodeOrNull<SongItem>(it) },
            albums = items("albums") { decodeOrNull<AlbumItem>(it) },
            artists = items("artists") { decodeOrNull<ArtistItem>(it) },
            playlists = items("playlists") { decodeOrNull<PlaylistItem>(it) },
        )
        return page.takeIf {
            it.songs.isNotEmpty() || it.albums.isNotEmpty() || it.artists.isNotEmpty() || it.playlists.isNotEmpty()
        }
    }

    // same for next(): one unreadable queue item must not take the related endpoint
    // down with it, or every recommendation caller bails on a null endpoint
    fun decodeNextResult(element: JsonElement?): NextResult? {
        decodeOrNull<NextResult>(element)?.let { return it }
        val obj = element as? JsonObject ?: return null
        val trimmed = JsonObject(obj - "items" - "chips")
        val base = decodeOrNull<NextResult>(trimmed) ?: return null
        val items = (obj["items"] as? JsonArray).orEmpty().mapNotNull { decodeOrNull<SongItem>(it) }
        return base.copy(items = items)
    }

    // same for the artist page: it is the last-resort source of up next songs, and
    // one unreadable section item used to kill the whole page and empty the queue
    fun decodeArtistPage(element: JsonElement?): ArtistPage? {
        decodeOrNull<ArtistPage>(element)?.let { return it }
        val obj = element as? JsonObject ?: return null
        val base = decodeOrNull<ArtistPage>(JsonObject(obj - "sections")) ?: return null
        val sections = (obj["sections"] as? JsonArray).orEmpty().mapNotNull { entry ->
            val section = entry as? JsonObject ?: return@mapNotNull null
            val items = (section["items"] as? JsonArray).orEmpty()
                .mapNotNull { decodeOrNull<CatalogItem>(it) }
            if (items.isEmpty()) return@mapNotNull null
            ArtistSection(
                title = (section["title"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                items = items,
                moreEndpoint = decodeOrNull<BrowseEndpoint>(section["moreEndpoint"]),
            )
        }
        return base.copy(sections = sections)
    }

    // same for search: the recommendations fallback searches by artist when radio
    // and related come back empty, and one unreadable item used to empty the whole
    // answer, so up next stayed dry even though the pack had found songs
    fun decodeSearchResult(element: JsonElement?): SearchResult {
        decodeOrNull<SearchResult>(element)?.let { return it }
        val obj = element as? JsonObject ?: return SearchResult()
        val items = (obj["items"] as? JsonArray).orEmpty()
            .mapNotNull { decodeOrNull<CatalogItem>(it) }
        val continuation = (obj["continuation"] as? JsonPrimitive)?.contentOrNull
        return SearchResult(items = items, continuation = continuation)
    }

    fun parse(text: String): JsonElement = runCatching { json.parseToJsonElement(text) }.getOrDefault(JsonNull)

    /**
     * sealed types cross the bridge with their full class name as the "type" tag, so a
     * pre-rename pack tags every song com.mochyy.mochymusic...SongItem and ocho's decoder
     * knows no such type: the whole page failed to read and home and search came back
     * empty even though the pack had answered. retag between the two package names,
     * leaving every other string (titles, urls, lyrics) exactly as it was
     */
    fun retagTypes(text: String, from: String, to: String): String {
        if (!text.contains(from)) return text
        val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return text
        fun walk(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.mapValues { (key, value) ->
                val tag = (value as? JsonPrimitive)?.contentOrNull
                if (key == "type" && tag != null && tag.startsWith(from)) {
                    val rest = tag.removePrefix(from)
                    JsonPrimitive(
                        to + if (from.contains("mochyy")) {
                            rest.replace("MochyModule", "OchoModule")
                        } else {
                            rest.replace("OchoModule", "MochyModule")
                        },
                    )
                } else {
                    walk(value)
                }
            })
            is JsonArray -> JsonArray(element.map(::walk))
            else -> element
        }
        return walk(parsed).toString()
    }

    fun objectOf(text: String): JsonObject = parse(text) as? JsonObject ?: Empty

    // ---- the module itself ----

    fun aboutToJson(module: OchoModule): JsonObject = buildJsonObject {
        put("info", infoToJson(module.info))
        put("adds", strings(module.adds.map { it.name }))
        module.signIn?.let { put("signIn", signInToJson(it)) }
        put("servers", module is ServerListModule)
        if (module is ItemListModule) {
            put("items", true)
            put("itemsLabel", module.itemsLabel)
            put("itemsAbout", module.itemsAbout)
        }
        if (module is ModuleArt) {
            put("icon", module.icon)
            put("banner", module.banner)
        }
        put("isCatalog", module is CatalogModule)
        put("isMultiLyrics", module is MultiLyricsModule)
        put("isCover", module is CoverModule)
        put("isCanvas", module is CanvasModule)
        put("isExtendedMetadata", module is ExtendedMetadataModule)
        if (module is ServiceIntegrationModule) {
            put("isServiceIntegration", true)
            put("integrationCapabilities", strings(module.integrationCapabilities.map { it.name }))
        } else {
            put("isServiceIntegration", false)
        }
        if (module is ModuleIdentity) {
            put("category", module.category)
            put("subcategory", module.subcategory)
            put("flairs", strings(module.flairs))
        }
    }

    fun aboutFrom(o: JsonObject) = About(
        info = infoFrom(o.obj("info")),
        adds = o.strings("adds").mapNotNull { enumOrNull<ModuleFeature>(it) }.toSet(),
        signIn = (o["signIn"] as? JsonObject)?.let(::signInFrom),
        servers = o.bool("servers"),
        items = o.bool("items"),
        itemsLabel = o.text("itemsLabel").orEmpty(),
        itemsAbout = o.text("itemsAbout").orEmpty(),
        icon = o.text("icon"),
        banner = o.text("banner"),
        isCatalog = o.bool("isCatalog"),
        isMultiLyrics = o.bool("isMultiLyrics"),
        isCover = o.bool("isCover"),
        isCanvas = o.bool("isCanvas"),
        isExtendedMetadata = o.bool("isExtendedMetadata"),
        isServiceIntegration = o.bool("isServiceIntegration"),
        integrationCapabilities = o.strings("integrationCapabilities").mapNotNull { enumOrNull<IntegrationCapability>(it) }.toSet(),
        // an older zip never sends these, so they read as missing and ocho works them out itself
        category = o.text("category"),
        subcategory = o.text("subcategory"),
        flairs = o.strings("flairs"),
    )

    private fun infoToJson(info: ModuleInfo) = buildJsonObject {
        put("id", info.id)
        put("name", info.name)
        put("version", info.version)
        put("description", info.description)
        put("apiVersion", info.apiVersion)
        put("sourceUrl", info.sourceUrl)
        put("author", info.author)
    }

    private fun infoFrom(o: JsonObject) = ModuleInfo(
        id = o.text("id").orEmpty(),
        name = o.text("name").orEmpty(),
        version = o.text("version").orEmpty(),
        description = o.text("description").orEmpty(),
        apiVersion = o.long("apiVersion")?.toInt() ?: 0,
        sourceUrl = o.text("sourceUrl"),
        author = o.text("author"),
    )

    private fun signInToJson(spec: SignInSpec) = buildJsonObject {
        put("startUrl", spec.startUrl)
        put("origins", strings(spec.origins))
        put("sessionOrigins", strings(spec.sessionOrigins))
        put("desktopSite", spec.desktopSite)
        put("title", spec.title)
        put("subtitle", spec.subtitle)
    }

    private fun signInFrom(o: JsonObject) = SignInSpec(
        startUrl = o.text("startUrl").orEmpty(),
        origins = o.strings("origins"),
        sessionOrigins = o.strings("sessionOrigins").toSet(),
        desktopSite = o.bool("desktopSite"),
        title = o.text("title").orEmpty(),
        subtitle = o.text("subtitle").orEmpty(),
    )

    fun accountToJson(state: AccountState) = buildJsonObject {
        when (state) {
            AccountState.SignedOut -> put("state", "signedOut")
            is AccountState.SignedIn -> {
                put("state", "signedIn")
                put("text", state.label)
            }
            is AccountState.Expired -> {
                put("state", "expired")
                put("text", state.reason)
            }
        }
    }

    fun accountFrom(element: JsonElement): AccountState {
        val o = element as? JsonObject ?: return AccountState.SignedOut
        val text = o.text("text").orEmpty()
        return when (o.text("state")) {
            "signedIn" -> AccountState.SignedIn(text)
            "expired" -> AccountState.Expired(text)
            else -> AccountState.SignedOut
        }
    }

    fun choicesToJson(choices: List<ModuleChoice>) = JsonArray(
        choices.map { choice ->
            buildJsonObject {
                put("id", choice.id)
                put("label", choice.label)
                put("options", JsonArray(choice.options.map { option ->
                    buildJsonObject {
                        put("id", option.id)
                        put("label", option.label)
                        put("description", option.description)
                    }
                }))
            }
        },
    )

    fun choicesFrom(element: JsonElement): List<ModuleChoice> = element.objects().map { o ->
        ModuleChoice(
            id = o.text("id").orEmpty(),
            label = o.text("label").orEmpty(),
            options = o["options"].objects().map { StreamOption(it.text("id").orEmpty(), it.text("label").orEmpty(), it.text("description").orEmpty()) },
        )
    }

    fun fieldsToJson(fields: List<ModuleField>) = JsonArray(
        fields.map { field ->
            buildJsonObject {
                put("id", field.id)
                put("label", field.label)
                put("kind", field.kind.name)
                put("default", field.default)
                put("hint", field.hint)
                put("description", field.description)
                put("options", JsonArray(field.options.map { option ->
                    buildJsonObject {
                        put("id", option.id)
                        put("label", option.label)
                        put("description", option.description)
                    }
                }))
            }
        },
    )

    fun fieldsFrom(element: JsonElement): List<ModuleField> = element.objects().mapNotNull { o ->
        val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        ModuleField(
            id = id,
            label = o.text("label").orEmpty().ifBlank { id },
            kind = enumOrNull<FieldKind>(o.text("kind").orEmpty()) ?: FieldKind.Text,
            options = o["options"].objects().map { StreamOption(it.text("id").orEmpty(), it.text("label").orEmpty(), it.text("description").orEmpty()) },
            default = o.text("default").orEmpty(),
            hint = o.text("hint").orEmpty(),
            description = o.text("description").orEmpty(),
        )
    }

    fun metadataToJson(metadata: TrackMetadata?): JsonElement = if (metadata == null) JsonNull else buildJsonObject {
        put("album", metadata.album)
        put("releaseDate", metadata.releaseDate)
        put("genres", strings(metadata.genres))
        put("writers", strings(metadata.writers))
        put("producers", strings(metadata.producers))
        put("label", metadata.label)
        put("about", metadata.about)
        put("coverUrl", metadata.coverUrl)
        put("isrc", metadata.isrc)
    }

    fun metadataFrom(element: JsonElement): TrackMetadata? {
        val o = element as? JsonObject ?: return null
        return TrackMetadata(
            album = o.text("album"),
            releaseDate = o.text("releaseDate"),
            genres = o.strings("genres"),
            writers = o.strings("writers"),
            producers = o.strings("producers"),
            label = o.text("label"),
            about = o.text("about"),
            coverUrl = o.text("coverUrl"),
            isrc = o.text("isrc"),
        )
    }

    // ---- songs ----

    fun trackToJson(track: TrackQuery) = buildJsonObject {
        put("title", track.title)
        put("artists", strings(track.artists))
        put("album", track.album)
        put("durationMs", track.durationMs)
        put("isrc", track.isrc)
        put("videoId", track.videoId)
    }

    fun trackFrom(o: JsonObject) = TrackQuery(
        title = o.text("title").orEmpty(),
        artists = o.strings("artists"),
        album = o.text("album"),
        durationMs = o.long("durationMs"),
        isrc = o.text("isrc"),
        videoId = o.text("videoId"),
    )

    fun resultToJson(result: ResolveResult, licenseId: (LicenseServer) -> String) = buildJsonObject {
        when (result) {
            is ResolveResult.Found -> put("found", streamToJson(result.stream, licenseId))
            is ResolveResult.NotFound -> put("notFound", result.reason)
            is ResolveResult.Unavailable -> put("unavailable", result.reason)
        }
    }

    fun resultFrom(element: JsonElement, license: (String) -> LicenseServer): ResolveResult {
        val o = element as? JsonObject ?: return ResolveResult.Unavailable(NoAnswer)
        (o["found"] as? JsonObject)?.let { return ResolveResult.Found(streamFrom(it, license)) }
        o.text("notFound")?.let { return ResolveResult.NotFound(it) }
        return ResolveResult.Unavailable(o.text("unavailable") ?: NoAnswer)
    }

    private fun streamToJson(stream: SourceStream, licenseId: (LicenseServer) -> String) = buildJsonObject {
        put("url", stream.url)
        put("format", stream.format.name)
        put("headers", mapToJson(stream.headers))
        (stream.drm as? StreamDrm.Widevine)?.let { drm ->
            put("widevine", buildJsonObject {
                put("license", licenseId(drm.license))
                put("initData", strings(drm.initData.map { Base64.encode(it) }))
            })
        }
        put("sourceLabel", stream.sourceLabel)
        put("qualityLabel", stream.qualityLabel)
        put("matched", buildJsonObject {
            put("id", stream.matched.id)
            put("title", stream.matched.title)
            put("artist", stream.matched.artist)
            put("album", stream.matched.album)
            put("durationMs", stream.matched.durationMs)
            put("confidence", stream.matched.confidence)
        })
        put("codec", stream.codec)
        put("sampleRateHz", stream.sampleRateHz)
    }

    private fun streamFrom(o: JsonObject, license: (String) -> LicenseServer): SourceStream {
        val matched = o.obj("matched")
        val widevine = o["widevine"] as? JsonObject
        return SourceStream(
            url = o.text("url").orEmpty(),
            format = o.text("format")?.let { enumOrNull<StreamFormat>(it) } ?: StreamFormat.Progressive,
            headers = mapFrom(o["headers"]),
            drm = widevine?.let { StreamDrm.Widevine(license(it.text("license").orEmpty()), it.strings("initData").map { data -> Base64.decode(data) }) },
            sourceLabel = o.text("sourceLabel").orEmpty(),
            qualityLabel = o.text("qualityLabel").orEmpty(),
            matched = MatchedTrack(
                id = matched.text("id").orEmpty(),
                title = matched.text("title").orEmpty(),
                artist = matched.text("artist").orEmpty(),
                album = matched.text("album"),
                durationMs = matched.long("durationMs"),
                confidence = matched.text("confidence")?.toFloatOrNull() ?: 0f,
            ),
            codec = o.text("codec"),
            sampleRateHz = o.long("sampleRateHz")?.toInt(),
        )
    }

    fun stepToJson(step: DiagnosticStep) = buildJsonObject {
        put("name", step.name)
        put("ok", step.ok)
        put("detail", step.detail)
    }

    fun stepFrom(o: JsonObject) = DiagnosticStep(o.text("name").orEmpty(), (o["ok"] as? JsonPrimitive)?.booleanOrNull, o.text("detail").orEmpty())

    // ---- servers and items ----

    fun serversToJson(servers: List<ModuleServer>) = JsonArray(
        servers.map {
            buildJsonObject {
                put("url", it.url)
                put("name", it.name)
                put("builtIn", it.builtIn)
            }
        },
    )

    fun serversFrom(element: JsonElement) = element.objects().map { ModuleServer(it.text("url").orEmpty(), it.text("name").orEmpty(), it.bool("builtIn")) }

    fun serverProblemFrom(element: JsonElement): ServerProblem? =
        (element as? JsonPrimitive)?.contentOrNull?.let { enumOrNull<ServerProblem>(it) ?: ServerProblem.NotAServer }

    fun itemsToJson(items: List<ModuleItem>) = JsonArray(
        items.map {
            buildJsonObject {
                put("id", it.id)
                put("name", it.name)
                put("detail", it.detail)
                put("icon", it.icon)
                it.working?.let { working -> put("working", working) }
            }
        },
    )

    fun itemsFrom(element: JsonElement) = element.objects().map {
        ModuleItem(
            it.text("id").orEmpty(),
            it.text("name").orEmpty(),
            it.text("detail").orEmpty(),
            icon = it.text("icon"),
            working = (it["working"] as? JsonPrimitive)?.booleanOrNull,
        )
    }

    fun addedToJson(added: ItemsAdded) = buildJsonObject {
        when (added) {
            is ItemsAdded.Added -> put("added", strings(added.names))
            is ItemsAdded.Problem -> put("problem", added.problem.name)
        }
    }

    fun addedFrom(element: JsonElement): ItemsAdded {
        val o = element as? JsonObject ?: return ItemsAdded.Problem(ItemProblem.Broken)
        if (o["added"] is JsonArray) return ItemsAdded.Added(o.strings("added"))
        return ItemsAdded.Problem(o.text("problem")?.let { enumOrNull<ItemProblem>(it) } ?: ItemProblem.Broken)
    }

    // ---- what the module reaches through ocho ----

    fun requestToJson(request: HttpRequest) = buildJsonObject {
        put("url", request.url)
        put("method", request.method)
        put("headers", mapToJson(request.headers))
        put("contentType", request.contentType)
    }

    fun requestFrom(o: JsonObject, body: ByteArray?) = HttpRequest(
        url = o.text("url").orEmpty(),
        method = o.text("method") ?: "GET",
        headers = mapFrom(o["headers"]),
        body = body,
        contentType = o.text("contentType"),
    )

    fun mapToJson(map: Map<String, String>) = JsonObject(map.mapValues { JsonPrimitive(it.value) })

    fun mapFrom(element: JsonElement?): Map<String, String> =
        (element as? JsonObject)?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }?.toMap().orEmpty()

    fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    fun JsonObject.obj(key: String): JsonObject = this[key] as? JsonObject ?: Empty

    fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.longOrNull?.toInt()

    fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

    fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonElement?.objects(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    fun strings(values: Iterable<String>) = JsonArray(values.map(::JsonPrimitive))

    private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? = enumValues<T>().firstOrNull { it.name == name }

    private const val NoAnswer = "The module gave no answer"
}

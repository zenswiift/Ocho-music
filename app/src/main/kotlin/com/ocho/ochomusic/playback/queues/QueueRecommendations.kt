// fills up next from the app graph's queue stack: the catalog's radio, a service's stations, or ocho's own picks from your library; the first with songs wins

package com.ocho.ochomusic.playback.queues

import android.content.Context
import androidx.media3.common.MediaItem
import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.backend.ServiceIntegrationBackend
import com.ocho.ochomusic.db.MusicDatabase
import com.ocho.ochomusic.extensions.toMediaItem
import com.ocho.ochomusic.importer.ImportMatches
import com.ocho.ochomusic.importer.ImportSource
import com.ocho.ochomusic.importer.TrackMatcher
import com.ocho.ochomusic.models.MediaMetadata
import com.ocho.ochomusic.module.ServiceIds
import com.ocho.ochomusic.modules.graph.AppRoutes
import com.ocho.ochomusic.modules.graph.ProviderStats
import com.ocho.ochomusic.modules.graph.Slot
import com.ocho.ochomusic.modules.graph.SlotItems
import com.ocho.ochomusic.viewmodels.ServiceHomeProvider
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

object QueueRecommendations {

    /** [keep] drops songs already queued or unwanted; [catalog] is the catalog's own radio, only run when it's the catalog's turn */
    suspend fun next(
        context: Context,
        database: MusicDatabase,
        seed: MediaMetadata?,
        keep: (List<MediaItem>) -> List<MediaItem>,
        catalog: suspend () -> List<MediaItem>,
    ): List<MediaItem> = coroutineScope {
        // library picks are always the last resort, even when the graph stack
        // doesn't list them: a dry queue must never stay dry for want of a row
        val routed = AppRoutes.queueSources()
        // a saved graph whose queue stack lost the catalog row (built before the
        // pack was in, or edited) must not starve radio forever: while a catalog
        // provider is actually loaded, it still gets asked before local picks
        val withCatalog = if (SlotItems.Catalog in routed || !CatalogBackend.isAvailable.value) {
            routed
        } else {
            listOf(SlotItems.Catalog) + routed
        }
        val sources = if (SlotItems.Local in withCatalog) withCatalog else withCatalog + SlotItems.Local
        Timber.tag(Tag).w("up next sources=%s catalogAvailable=%s seed=%s", sources, CatalogBackend.isAvailable.value, seed?.id)
        // library picks are read while the catalog is still being asked, so a slow or
        // hung catalog branch can't starve them: they used to sit behind it in the
        // stack and up next stayed empty until every catalog wait had timed out
        val localPicks: Deferred<List<MediaItem>>? = if (SlotItems.Local in sources) {
            async { runCatching { keep(fromLibrary(database, seed)) }.getOrDefault(emptyList()) }
        } else {
            null
        }
        for (source in sources) {
            val found = runCatching {
                when (source) {
                    // the catalog deadline must outlast its own fallback chain
                    // (radio, related, artist, search at up to 8s a step): an 8s
                    // cap here cancelled it before the search step ever ran, so
                    // up next stayed empty while every fallback sat unreached
                    SlotItems.Catalog -> withTimeoutOrNull(CatalogTimeoutMs) { catalog() }.orEmpty()
                    SlotItems.Local -> localPicks?.await().orEmpty()
                    else -> keep(fromService(context, source, seed))
                }
            }.onFailure { Timber.tag(Tag).w(it, "%s had nothing for up next", source) }.getOrDefault(emptyList())
            ProviderStats.record(Slot.Queue, source, found.isNotEmpty())
            if (found.isNotEmpty()) {
                localPicks?.cancel()
                return@coroutineScope found
            }
        }
        emptyList()
    }

    // songs by the same artists you keep in your library, then what you've been playing lately, in a light shuffle so it doesn't loop the same order
    private suspend fun fromLibrary(database: MusicDatabase, seed: MediaMetadata?): List<MediaItem> = withContext(Dispatchers.IO) {
        val byArtist = seed?.artists.orEmpty().mapNotNull { it.id }.take(2).flatMap { id ->
            runCatching { database.artistSongsByPlayTimeAsc(id).first() }.getOrDefault(emptyList())
        }
        val recent = runCatching { database.quickPicks().first() }.getOrDefault(emptyList())
        (byArtist.shuffled() + recent.shuffled())
            .filter { it.id != seed?.id }
            .distinctBy { it.id }
            .take(LocalBatch)
            .map { it.toMediaItem() }
    }

    // the service's own radio seeded by the song playing, matched back to songs ocho can play
    private suspend fun fromService(context: Context, serviceId: String, seed: MediaMetadata?): List<MediaItem> = withContext(Dispatchers.IO) {
        val module = ServiceIntegrationBackend.module(serviceId) ?: return@withContext emptyList()
        val song = seed ?: return@withContext emptyList()
        val link = runCatching {
            module.matchTrackLink(
                title = song.title,
                artists = song.artists.map { it.name },
                album = song.album?.title,
                durationMs = song.duration.takeIf { it > 0 }?.times(1000L),
            )
        }.getOrNull()
        val seedId = link?.let(com.ocho.ochomusic.backend.ServiceLinkResolver::trackIdOf)
        val tracks = runCatching { module.recommendations(seedTracks = listOfNotNull(seedId), limit = ServiceBatch) }.getOrDefault(emptyList())
        if (tracks.isEmpty()) return@withContext emptyList()
        val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSourceOf(serviceId)) else null
        val gate = Semaphore(4)
        coroutineScope {
            tracks.map { track ->
                async { gate.withPermit { runCatching { ServiceHomeProvider.toPlayableSongItem(track, serviceId, matcher) }.getOrNull() } }
            }.awaitAll()
        }.filterNotNull().distinctBy { it.id }.map { it.toMediaItem() }
    }

    private fun importSourceOf(serviceId: String): ImportSource = when (serviceId) {
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        ServiceIds.NAVIDROME -> ImportSource.NAVIDROME
        else -> ImportSource.OTHER
    }

    private const val Tag = "QueueRecommendations"
    private const val CatalogTimeoutMs = 50_000L
    private const val LocalBatch = 25
    private const val ServiceBatch = 20
}

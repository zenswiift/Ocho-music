// hands each backend the modules the app graph lets it use, in the graph's order; an unplugged slot gets none

package com.ocho.ochomusic.modules.graph

import com.ocho.ochomusic.backend.CanvasBackend
import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.backend.CoverBackend
import com.ocho.ochomusic.backend.ExtendedMetadataBackend
import com.ocho.ochomusic.backend.ServiceIntegrationBackend
import com.ocho.ochomusic.lyrics.LyricsProviderRegistry
import com.ocho.ochomusic.lyrics.ModuleLyricsProvider
import com.ocho.ochomusic.lyrics.PackLyricsProvider
import com.ocho.ochomusic.module.CanvasModule
import com.ocho.ochomusic.module.CatalogModule
import com.ocho.ochomusic.module.CoverModule
import com.ocho.ochomusic.module.ExtendedMetadataModule
import com.ocho.ochomusic.module.LyricsModule
import com.ocho.ochomusic.module.MetadataModule
import com.ocho.ochomusic.module.ModuleFeature
import com.ocho.ochomusic.module.MultiLyricsModule
import com.ocho.ochomusic.module.bridge.BridgedModule
import com.ocho.ochomusic.modules.ModuleEntry
import com.ocho.ochomusic.modules.ModuleMetadata

object RoutePublisher {

    fun publish(list: List<ModuleEntry>, plan: RoutePlan) {
        val active = list.filter { it.active }
        val catalogEntry = activeCatalogEntry(active, plan)
        CatalogBackend.setActive(catalogEntry?.second, catalogEntry?.first?.picks.orEmpty())
        publishLyrics(active, plan)
        CoverBackend.setProviders(
            plan.arrange(Slot.Covers, active.filter { SlotCandidates.isCover(it.module) }) { it.id }.mapNotNull { it.module as? CoverModule },
        )
        CanvasBackend.setProviders(
            if (!plan.isLive(Slot.Canvas)) emptyList() else active.filter { SlotCandidates.isCanvas(it.module) }.mapNotNull { it.module as? CanvasModule },
        )
        publishArtist(active, plan)
        val info = plan.arrange(Slot.Info, active.filter { SlotCandidates.isInfo(it.module) }) { it.id }
        ExtendedMetadataBackend.setProviders(
            info.mapNotNull { entry ->
                when (val m = entry.module) {
                    is BridgedModule -> m.takeIf { it.supportsExtendedMetadata }
                    is ExtendedMetadataModule -> m
                    else -> null
                }
            },
        )
        ModuleMetadata.sources = info.filter { it.adds(ModuleFeature.Metadata) }.mapNotNull { it.module as? MetadataModule }
        // an integration that's switched off can't sync, search or show up anywhere; its page finds it through the registry to sign in
        ServiceIntegrationBackend.setModules(list.filter { it.enabled }.mapNotNull { SlotCandidates.integration(it.module) })
    }

    // the catalog stays loaded while anything that leans on it is plugged in, so album and artist pages keep working
    private fun activeCatalogEntry(active: List<ModuleEntry>, plan: RoutePlan): Pair<ModuleEntry, CatalogModule>? {
        val needed = listOf(Slot.Search, Slot.Home, Slot.Queue, Slot.Stream, Slot.Download, Slot.Accounts).any(plan::isLive)
        if (!needed) return null
        return active.firstNotNullOfOrNull { entry ->
            val mod = when (val m = entry.module) {
                is BridgedModule -> m.takeIf { it.supportsCatalog }
                is CatalogModule -> m
                else -> null
            }
            mod?.let { entry to it }
        }
    }

    // the artist page's parts: banner, motion, logo and bio from the artist node's stack, photos and album notes from their own
    private fun publishArtist(active: List<ModuleEntry>, plan: RoutePlan) {
        CanvasBackend.setArtistProviders(
            plan.arrange(Slot.Artist, active.filter { SlotCandidates.isCanvas(it.module) }) { it.id }.mapNotNull { it.module as? CanvasModule },
        )
        CoverBackend.setArtistProviders(
            plan.arrange(Slot.ArtistPhoto, active.filter { SlotCandidates.isCover(it.module) }) { it.id }.mapNotNull { it.module as? CoverModule },
        )
        ExtendedMetadataBackend.setAlbumProviders(
            plan.arrange(Slot.AlbumInfo, active.filter { SlotCandidates.isAlbumInfo(it.module) }) { it.id }.mapNotNull { entry ->
                when (val m = entry.module) {
                    is BridgedModule -> m.takeIf { it.supportsExtendedMetadata }
                    is ExtendedMetadataModule -> m
                    else -> null
                }
            },
        )
    }

    private fun publishLyrics(active: List<ModuleEntry>, plan: RoutePlan) {
        if (!plan.isLive(Slot.Lyrics)) {
            LyricsProviderRegistry.setModuleProviders(emptyList(), emptyList())
            return
        }
        val withLyrics = active.filter { it.adds(ModuleFeature.Lyrics) }
        val single = withLyrics.mapNotNull { entry ->
            when (val m = entry.module) {
                is BridgedModule -> if (!m.supportsMultiLyrics) ModuleLyricsProvider(m) else null
                is MultiLyricsModule -> null
                is LyricsModule -> ModuleLyricsProvider(m)
                else -> null
            }
        }
        val pack = active.flatMap { entry ->
            val multi: MultiLyricsModule = when (val m = entry.module) {
                is BridgedModule -> m.takeIf { it.supportsMultiLyrics }
                is MultiLyricsModule -> m
                else -> null
            } ?: return@flatMap emptyList()
            multi.lyricsProviders.map { desc -> PackLyricsProvider(multi, desc) }
        }
        // paused sources stay listed so the lyrics sheet can show and unpause them; the lyrics helper skips them
        LyricsProviderRegistry.setModuleProviders(single, pack)
    }
}

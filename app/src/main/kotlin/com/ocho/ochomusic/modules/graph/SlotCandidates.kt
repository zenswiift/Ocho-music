// which installed modules could sit in each slot, read off what each one says it can do

package com.ocho.ochomusic.modules.graph

import com.ocho.ochomusic.module.CanvasModule
import com.ocho.ochomusic.module.CatalogModule
import com.ocho.ochomusic.module.CoverModule
import com.ocho.ochomusic.module.ExtendedMetadataModule
import com.ocho.ochomusic.module.IntegrationCapability
import com.ocho.ochomusic.module.OchoModule
import com.ocho.ochomusic.module.ModuleFeature
import com.ocho.ochomusic.module.ServiceIntegrationModule
import com.ocho.ochomusic.module.bridge.BridgedModule
import com.ocho.ochomusic.modules.AudioModule
import com.ocho.ochomusic.modules.ModuleEntry

object SlotCandidates {

    // a bridged module implements every interface, so only its own flags say what it really does
    fun isCatalog(module: OchoModule): Boolean = when (module) {
        is BridgedModule -> module.supportsCatalog
        else -> module is CatalogModule
    }

    fun integration(module: OchoModule): ServiceIntegrationModule? = when (module) {
        is BridgedModule -> module.takeIf { it.supportsServiceIntegration }
        is ServiceIntegrationModule -> module
        else -> null
    }

    fun isCover(module: OchoModule): Boolean = when (module) {
        is BridgedModule -> module.supportsCover
        else -> module is CoverModule
    }

    fun isCanvas(module: OchoModule): Boolean = when (module) {
        is BridgedModule -> module.supportsCanvas
        else -> module is CanvasModule
    }

    fun isInfo(module: OchoModule): Boolean = ModuleFeature.Metadata in module.adds || when (module) {
        is BridgedModule -> module.supportsExtendedMetadata
        else -> module is ExtendedMetadataModule
    }

    // album notes come from the extended metadata modules only, plain song info can't answer them
    fun isAlbumInfo(module: OchoModule): Boolean = when (module) {
        is BridgedModule -> module.supportsExtendedMetadata
        else -> module is ExtendedMetadataModule
    }

    fun isFx(module: OchoModule): Boolean = ModuleFeature.AudioProcessor in module.adds || (module as? AudioModule)?.audio != null

    private fun caps(module: OchoModule): Set<IntegrationCapability> = integration(module)?.integrationCapabilities.orEmpty()

    // what makes an account worth syncing to: something ocho can write back or keep in step
    private val SyncCaps = setOf(IntegrationCapability.WriteLibrary, IntegrationCapability.WritePlaylists, IntegrationCapability.History)

    /** per slot, every id that could sit in it; the provider-order slots read their own settings instead */
    fun installed(entries: List<ModuleEntry>): Map<Slot, Set<String>> {
        val modules = entries.map { it.module }
        val hasCatalog = modules.any(::isCatalog)
        fun ids(filter: (OchoModule) -> Boolean) = modules.filter(filter).map { it.info.id }
        fun withCatalog(list: List<String>) = (if (hasCatalog) listOf(SlotItems.Catalog) else emptyList()) + list
        return mapOf(
            Slot.Search to withCatalog(ids { IntegrationCapability.Search in caps(it) }),
            Slot.Home to withCatalog(ids { IntegrationCapability.MadeForYou in caps(it) }),
            Slot.Queue to withCatalog(ids { caps(it).any { cap -> cap == IntegrationCapability.Radio || cap == IntegrationCapability.Recommendations } }) + SlotItems.Local,
            Slot.Info to ids(::isInfo),
            Slot.Covers to ids(::isCover),
            // an artist's banner, motion, logo and bio come from the canvas modules, their photo from the cover ones
            Slot.Artist to ids(::isCanvas),
            Slot.ArtistPhoto to ids(::isCover),
            Slot.AlbumInfo to ids(::isAlbumInfo),
            Slot.Accounts to withCatalog(ids { integration(it) != null }),
            Slot.Sync to withCatalog(ids { caps(it).any(SyncCaps::contains) }),
            Slot.Import to withCatalog(ids { IntegrationCapability.Playlists in caps(it) }),
            Slot.Share to withCatalog(ids { IntegrationCapability.LinkCopy in caps(it) }),
            Slot.Fx to ids(::isFx),
        ).mapValues { (_, list) -> list.toSet() }
    }
}

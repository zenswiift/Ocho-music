// a module added from a zip with no service behind it: a look, a player, a font, a glass, pages, menu rows, nothing that ever reaches the network

package com.ocho.ochomusic.modules.local

import com.ocho.ochomusic.module.AccountState
import com.ocho.ochomusic.module.LookModule
import com.ocho.ochomusic.module.ModuleArt
import com.ocho.ochomusic.module.ModuleIdentity
import com.ocho.ochomusic.module.ModuleFeature
import com.ocho.ochomusic.module.ModuleField
import com.ocho.ochomusic.module.ModuleFields
import com.ocho.ochomusic.module.ModuleHost
import com.ocho.ochomusic.module.ModuleInfo
import com.ocho.ochomusic.module.NO_ACCOUNT_LABEL
import com.ocho.ochomusic.modules.AudioModule
import com.ocho.ochomusic.modules.ModuleAudio
import com.ocho.ochomusic.modules.skin.ModuleSkin
import com.ocho.ochomusic.modules.skin.SkinGlass
import com.ocho.ochomusic.modules.skin.SkinParser
import com.ocho.ochomusic.modules.skin.SkinSource
import com.ocho.ochomusic.modules.skin.appliedLook
import com.ocho.ochomusic.modules.web.FieldRange
import com.ocho.ochomusic.modules.web.FieldRanges
import com.ocho.ochomusic.modules.web.ManifestSettings
import com.ocho.ochomusic.modules.web.WebModuleManifest
import com.ocho.ochomusic.modules.web.resolveModuleArt
import java.io.File

internal class LocalModule(private val manifest: WebModuleManifest, files: File?) : LookModule, ModuleArt, ModuleFields, ModuleIdentity, SkinSource, FieldRanges, AudioModule {

    override val info = ModuleInfo(
        id = idFor(manifest),
        name = manifest.name.ifBlank { manifest.id },
        version = manifest.version.ifBlank { "1" },
        description = manifest.description.ifBlank { "Added from a file" },
        author = manifest.author,
    )

    override val skin: ModuleSkin? = SkinParser.parse(
        info.id, info.name, manifest.player, manifest.font, manifest.pages, files, base = null,
        manifest.actions, manifest.glass, manifest.players, manifest.bar, manifest.mini,
        floating = manifest.floating, background = manifest.background, appBackground = manifest.appBackground,
        sheet = manifest.sheet, menu = manifest.menu, sheets = manifest.sheets, theme = manifest.theme,
        lockScreen = manifest.lockScreen, lockScreens = manifest.lockScreens,
    )

    // a zip of effects alone is no look, so it isn't listed among them
    override val adds: Set<ModuleFeature> = buildSet {
        if (manifest.changesLook || !manifest.bringsAudio) add(ModuleFeature.Look)
        if (manifest.bringsAudio) add(ModuleFeature.AudioProcessor)
    }

    override val audio: ModuleAudio? = manifest.audio?.let { ModuleAudio(info.id, info.name, it, files, nativeDir = null) }

    override val icon: String? = resolveModuleArt(manifest.icon, files, base = null)

    override val banner: String? = resolveModuleArt(manifest.banner, files, base = null)

    override val category: String? = manifest.categoryName

    override val subcategory: String? = manifest.subcategoryName

    override val flairs: List<String> = manifest.flairNames

    private val settings = ManifestSettings(manifest)

    override val fields: List<ModuleField> get() = settings.fields

    override val ranges: Map<String, FieldRange> get() = settings.ranges

    override fun onFields(values: Map<String, String>) {
        settings.values = values
    }

    // the base look with the picked settings laid over it, so changing an option on the page changes the look
    override val look: Map<String, String> get() = appliedLook(settings.look(manifest.lookValues), skin)

    override val glass: SkinGlass? get() = settings.glass(skin?.glass)

    override fun attach(host: ModuleHost) = Unit

    // there's no server to ask, it lives on this phone
    override suspend fun verifyAccount(): AccountState = AccountState.SignedIn(NO_ACCOUNT_LABEL)

    companion object {
        // local. in front, so a file can never take the place of a built-in module or one added from a link
        fun idFor(manifest: WebModuleManifest): String =
            "local." + manifest.id.ifBlank { manifest.name }.lowercase().replace(Regex("[^a-z0-9._-]"), "-")
    }
}

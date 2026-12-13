// pairs a signed code module with its manifest's look, player, settings and art so a code zip can ship a custom player and live surface

package com.ocho.ochomusic.modules.code

import com.ocho.ochomusic.module.AccountState
import com.ocho.ochomusic.module.DiagnosticStep
import com.ocho.ochomusic.module.LookModule
import com.ocho.ochomusic.module.LyricsModule
import com.ocho.ochomusic.module.MetadataModule
import com.ocho.ochomusic.module.OchoModule
import com.ocho.ochomusic.module.ModuleArt
import com.ocho.ochomusic.module.ModuleIdentity
import com.ocho.ochomusic.module.ModuleChoice
import com.ocho.ochomusic.module.ModuleFeature
import com.ocho.ochomusic.module.ModuleField
import com.ocho.ochomusic.module.ModuleFields
import com.ocho.ochomusic.module.ModuleHost
import com.ocho.ochomusic.module.ModuleInfo
import com.ocho.ochomusic.module.ResolveResult
import com.ocho.ochomusic.module.SignInSpec
import com.ocho.ochomusic.module.SourceModule
import com.ocho.ochomusic.module.TrackMetadata
import com.ocho.ochomusic.module.TrackQuery
import com.ocho.ochomusic.module.bridge.BridgedModule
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
import com.ocho.ochomusic.ui.player.styles.SurfaceSession
import java.io.File

internal class CodeSkinModule private constructor(
    private val inner: BridgedModule,
    private val manifest: WebModuleManifest,
    files: File?,
    nativeDir: File?,
) : SourceModule, LyricsModule, LookModule, MetadataModule, ModuleArt, ModuleFields, ModuleIdentity, SkinSource, FieldRanges, AudioModule, AutoCloseable {

    override val info: ModuleInfo get() = inner.info

    override val skin: ModuleSkin? = SkinParser.parse(
        inner.info.id, inner.info.name, manifest.player, manifest.font, manifest.pages,
        files, base = null, manifest.actions, manifest.glass, manifest.players, manifest.bar, manifest.mini,
        surface = inner.surface, floating = manifest.floating, background = manifest.background,
        appBackground = manifest.appBackground, sheet = manifest.sheet, menu = manifest.menu, sheets = manifest.sheets,
        theme = manifest.theme, lockScreen = manifest.lockScreen, lockScreens = manifest.lockScreens,
    )

    override val adds: Set<ModuleFeature> = buildSet {
        addAll(inner.adds)
        if (skin != null || manifest.lookValues.isNotEmpty()) add(ModuleFeature.Look)
        if (manifest.bringsAudio) add(ModuleFeature.AudioProcessor)
    }

    // its own code may bring a native library of effects as well as scripts
    override val audio: ModuleAudio? = manifest.audio?.let { ModuleAudio(inner.info.id, inner.info.name, it, files, nativeDir) }

    override val signIn: SignInSpec? get() = inner.signIn

    override val choices: List<ModuleChoice> get() = inner.choices

    override val icon: String? = resolveModuleArt(manifest.icon, files, base = null) ?: inner.icon

    override val banner: String? = resolveModuleArt(manifest.banner, files, base = null) ?: inner.banner

    /** its own code draws a live surface, which is what a minigame is */
    val hasSurface: Boolean get() = inner.surface != null

    // the zip's manifest speaks first, then whatever its own code says about itself
    override val category: String? = manifest.categoryName ?: inner.category

    override val subcategory: String? = manifest.subcategoryName ?: inner.subcategory

    override val flairs: List<String> = manifest.flairNames.ifEmpty { inner.flairs }

    private val settings = ManifestSettings(manifest)

    override val fields: List<ModuleField> get() = settings.fields.ifEmpty { inner.fields }

    override val ranges: Map<String, FieldRange> get() = settings.ranges

    override fun onFields(values: Map<String, String>) {
        settings.values = values
        inner.onFields(values)
    }

    override val look: Map<String, String>
        get() = appliedLook(inner.look + settings.look(manifest.lookValues), skin)

    override val glass: SkinGlass? get() = settings.glass(skin?.glass)

    override fun attach(host: ModuleHost) = inner.attach(host)

    override fun accountState(): AccountState = inner.accountState()

    override fun onSignInHeader(name: String, value: String, url: String): Boolean = inner.onSignInHeader(name, value, url)

    override suspend fun verifyAccount(): AccountState = inner.verifyAccount()

    override fun signOut() = inner.signOut()

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult = inner.resolve(track, picks)

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult =
        inner.diagnose(track, picks, report)

    override suspend fun lyrics(track: TrackQuery): String? = inner.lyrics(track)

    override suspend fun metadata(track: TrackQuery): TrackMetadata? = inner.metadata(track)

    override fun close() {
        SurfaceSession.release(inner.surface)
        inner.close()
    }

    companion object {
        /** returns [inner] untouched when the manifest has no skin, look or art of its own (so older code zips like js modules stay as-is) */
        fun wrap(inner: BridgedModule, manifest: WebModuleManifest?, files: File?, nativeDir: File? = null): OchoModule {
            if (manifest == null) return inner
            val hasExtras = manifest.changesLook || manifest.icon != null || manifest.banner != null || manifest.settings.isNotEmpty() || manifest.bringsAudio ||
                manifest.categoryName != null || manifest.flairNames.isNotEmpty()
            return if (hasExtras) CodeSkinModule(inner, manifest, files, nativeDir) else inner
        }
    }
}

// runtime manager for .ochopck binary packs: sha-256 verification, official vs community trust checks, read-only extraction, and hosting their code (community code only ever in the sandbox)

package com.ocho.ochomusic.modules.pack

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import com.ocho.ochomusic.module.MODULE_API_VERSION
import com.ocho.ochomusic.module.bridge.BridgeOnlyParent
import com.ocho.ochomusic.module.bridge.BridgedModule
import com.ocho.ochomusic.module.bridge.shared.ModuleBridge
import com.ocho.ochomusic.modules.code.CodeModules
import com.ocho.ochomusic.modules.pack.sandbox.PackSandbox
import com.ocho.ochomusic.modules.pack.sandbox.SandboxBridge
import com.ocho.ochomusic.modules.security.ModuleSanitizer
import com.ocho.ochomusic.pack.BundledModuleRules
import com.ocho.ochomusic.pack.BundledZipCheck
import com.ocho.ochomusic.pack.OchoPackConstants
import com.ocho.ochomusic.pack.OchoPackHeader
import com.ocho.ochomusic.pack.OchoPackIndex
import com.ocho.ochomusic.pack.OchoPackReader
import com.ocho.ochomusic.pack.PackInspectResult
import com.ocho.ochomusic.pack.PackModuleEntry
import com.ocho.ochomusic.pack.PackProviderEntry
import com.ocho.ochomusic.pack.PackVerifyResult
import dalvik.system.DexClassLoader
import dalvik.system.InMemoryDexClassLoader
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipFile

/** persisted summary of one installed .ochopck pack */
data class InstalledPackInfo(
    val packId: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val packSha256: String,
    val signerSha256: String?,
    val official: Boolean,
    val folder: String,
    val fileName: String,
    val capabilities: Long,
    val providerIds: List<String>,
    val installedAt: Long,
    val iconPath: String?,
    /** it came inside ocho's own apk, so it can be switched off but not removed */
    val preinstalled: Boolean = false,
)

/** a verified .ochopck waiting in cache for user confirmation before installation */
data class PreparedPack(
    val header: OchoPackHeader,
    val index: OchoPackIndex,
    val packSha256: String,
    val signerSha256: String?,
    val official: Boolean,
    val fileName: String,
    val stagedFile: File,
    val alreadyInstalled: Boolean,
    /** the modules it brings along, each with the reason it can't be added when the phone's own check turned it away */
    val bundled: List<BundledModule> = emptyList(),
    val preinstalled: Boolean = false,
)

/** one module a pack brings, as the add sheet shows it */
data class BundledModule(val entry: PackModuleEntry, val problem: String? = null)

/** result of inspecting and verifying a candidate .ochopck file */
sealed interface PackCheckOutcome {
    data class Ready(val prepared: PreparedPack) : PackCheckOutcome
    data class Invalid(val reason: String) : PackCheckOutcome
}

/** live bridged providers loaded from one installed .ochopck sharing a single classloader */
class LoadedPack(
    val info: InstalledPackInfo,
    val providers: List<LoadedPackProvider>,
)

class LoadedPackProvider(
    val module: BridgedModule,
    val spec: PackProviderEntry,
    val pack: InstalledPackInfo,
)

internal object OchoPackManager {

    /** last pack failure in plain words, shown on the home offline card so a broken pack never fails silently */
    @Volatile var lastError: String? = null


    private const val Tag = "OchoPackManager"
    private const val PacksKey = "installed_ocho_packs"
    private const val PackFileName = "pack.ochopck"
    private const val MaxPackBytes = OchoPackConstants.MAX_PAYLOAD_BYTES + OchoPackConstants.MAX_INDEX_BYTES

    /** quick magic check on a uri before falling back to regular zip module inspection */
    fun isPackUri(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            OchoPackReader.hasMagic(stream)
        } ?: false
    }.getOrDefault(false)

    /** copies a candidate .ochopck into cache, verifies every sha-256 hash, and checks official vs community signing */
    fun check(
        context: Context,
        uri: Uri,
        fileName: String,
        installedPackIds: Set<String>,
    ): PackCheckOutcome = check(context, fileName, installedPackIds, preinstalled = false) { context.contentResolver.openInputStream(uri) }

    /** the same checks for a pack inside ocho's own apk, which is trusted like ocho's own code whatever key signed it */
    fun checkPreinstalled(context: Context, assetPath: String, installedPackIds: Set<String>): PackCheckOutcome =
        check(context, assetPath.substringAfterLast('/'), installedPackIds, preinstalled = true) { context.assets.open(assetPath) }

    private fun check(
        context: Context,
        fileName: String,
        installedPackIds: Set<String>,
        preinstalled: Boolean,
        open: () -> InputStream?,
    ): PackCheckOutcome {
        lastError = null
        // a folder of its own for the preinstalled one, and one per check by hand, so several packs picked at once each keep their file until added
        val stageDir = if (preinstalled) {
            File(context.cacheDir, "pack_preinstall").apply {
                deleteRecursively()
                mkdirs()
            }
        } else {
            val root = File(context.cacheDir, "pack_check").apply { mkdirs() }
            // checks nobody added or cancelled are cleared once they're an hour old
            val stale = System.currentTimeMillis() - 60 * 60 * 1000L
            root.listFiles()?.filter { it.lastModified() < stale }?.forEach { it.deleteRecursively() }
            File(root, java.util.UUID.randomUUID().toString()).apply { mkdirs() }
        }
        val stagedFile = File(stageDir, "candidate.ochopck")
        val copied = runCatching {
            open()?.use { input -> copyCapped(input, stagedFile, MaxPackBytes) } ?: false
        }.getOrDefault(false)
        if (!copied) {
            stagedFile.delete()
            lastError = "pack file could not be read"
            return PackCheckOutcome.Invalid("File couldn't be read or exceeds size limit")
        }

        val verified = when (val result = OchoPackReader.verify(stagedFile, expectedApiVersion = MODULE_API_VERSION)) {
            is PackVerifyResult.Verified -> result
            is PackVerifyResult.Invalid -> {
                stagedFile.delete()
                lastError = result.reason
                return PackCheckOutcome.Invalid(result.reason)
            }
        }
        val index = rebrandLegacyEssentials(verified.index)

        if (index.providers.isEmpty()) {
            stagedFile.delete()
            return PackCheckOutcome.Invalid("Pack declares no providers")
        }
        if (index.codePath.isBlank()) {
            stagedFile.delete()
            return PackCheckOutcome.Invalid("Pack declares no compiled code payload")
        }

        // inspect apk signing cert to distinguish official ocho-signed packs from community packs
        var official = false
        var signerSha256: String? = verified.index.signerSha256
        var dexCount = 0
        var bundled = index.modules.map { BundledModule(it) }
        val tempDir = File(stageDir, "sig_probe").apply { mkdirs() }
        val probe = runCatching {
            val extracted = OchoPackReader.extractPayload(stagedFile, verified.header, tempDir)
            val apk = extracted[index.codePath]
                ?: throw IOException("Compiled code payload is missing: ${index.codePath}")
            if (!apk.isFile) throw IOException("Compiled code payload is not a file")
            dexCount = dexEntries(apk).size
            if (dexCount == 0) throw IOException("Compiled code APK contains no DEX files")

            // the apk's own signature already covers a pack inside it, and debug builds aren't signed with the release key
            official = preinstalled || CodeModules.signedLikeOcho(context, apk)
            signerSha256 = CodeModules.signerFingerprints(context, apk).firstOrNull() ?: signerSha256

            // the compiler already ran these rules, but a pack can be made without it, so the phone runs them again
            bundled = bundled.map { b ->
                val zip = b.entry.zipPath?.let { extracted[it] } ?: return@map b
                b.copy(problem = (BundledModuleRules.check(zip) as? BundledZipCheck.Refused)?.reason)
            }
        }
        tempDir.deleteRecursively()
        probe.exceptionOrNull()?.let { error ->
            stagedFile.delete()
            lastError = "Pack payload inspection failed: ${error.message ?: error.javaClass.simpleName}".take(300)
            Timber.tag(Tag).w(error, "Couldn't inspect payload for pack %s", index.packId)
            return PackCheckOutcome.Invalid(lastError!!)
        }

        // community code only runs in the sandbox, so turn away what the sandbox can't hold before anyone says yes
        if (!official) {
            val reason = when {
                !PackSandbox.isSupported -> "Community packs need Android 8 or newer"
                verified.index.nativeAbis.isNotEmpty() -> "Community packs can't bring native libraries, only packs signed by Ocho can"
                dexCount == 0 -> "Pack has no code in it"
                dexCount > 1 && Build.VERSION.SDK_INT < 27 -> "This pack needs Android 8.1 or newer"
                else -> null
            }
            if (reason != null) {
                stagedFile.delete()
                return PackCheckOutcome.Invalid(reason)
            }
        }

        return PackCheckOutcome.Ready(
            PreparedPack(
                header = verified.header,
                index = index,
                packSha256 = verified.packSha256,
                signerSha256 = signerSha256,
                official = official,
                fileName = fileName,
                stagedFile = stagedFile,
                alreadyInstalled = index.packId in installedPackIds,
                bundled = bundled,
                preinstalled = preinstalled,
            ),
        )
    }

    /** extracts a verified pack permanently, saves its approved sha-256 trust record, and starts its providers */
    fun install(context: Context, prefs: SharedPreferences, prepared: PreparedPack): LoadedPack? {
        val index = rebrandLegacyEssentials(prepared.index)
        val safePack = ModuleSanitizer.safeSegment(index.packId)
        val stamp = System.currentTimeMillis().toString()
        val folder = "$safePack/$stamp"
        val dir = ModuleSanitizer.safeChild(root(context), safePack, stamp) ?: return null
        dir.mkdirs()

        val savedPack = File(dir, PackFileName)
        if (!prepared.stagedFile.renameTo(savedPack)) {
            runCatching { prepared.stagedFile.copyTo(savedPack, overwrite = true) }.onFailure {
                dir.deleteRecursively()
                return null
            }
            prepared.stagedFile.delete()
        }
        savedPack.setReadOnly()

        val payloadDir = File(dir, "payload")
        val extracted = runCatching {
            OchoPackReader.extractPayload(savedPack, prepared.header, payloadDir)
        }.onFailure {
            Timber.tag(Tag).w(it, "Failed to extract payload for %s", index.packId)
            dir.deleteRecursively()
        }.getOrNull() ?: return null

        val iconDest = unpackPackIcon(context, index, extracted)
        val now = System.currentTimeMillis()
        val info = InstalledPackInfo(
            packId = index.packId,
            name = index.name,
            version = index.version,
            author = index.author,
            description = index.description,
            packSha256 = prepared.packSha256,
            signerSha256 = prepared.signerSha256,
            official = prepared.official,
            folder = folder,
            fileName = prepared.fileName,
            capabilities = index.capabilities,
            providerIds = index.providers.map { it.id },
            installedAt = now,
            iconPath = iconDest,
            preinstalled = prepared.preinstalled,
        )

        val loaded = loadPack(context, info)
        if (loaded == null || loaded.providers.isEmpty()) {
            loaded?.providers?.forEach { runCatching { it.module.close() } }
            dir.deleteRecursively()
            return null
        }

        // persist approved pack record and seed default enabled switches for newly installed providers
        val remaining = savedPacks(prefs).filter { it.packId != info.packId && it.packId != "mochy.essentials" }
        prefs.edit {
            putString(PacksKey, encodePacks(remaining + info))
            putString("pack_trust_${info.packId}", info.packSha256)
            if (index.packId == "ocho.essentials") {
                putString("pack_trust_mochy.essentials", info.packSha256)
                for (provider in index.providers) {
                    val legacyId = provider.id.replace("ocho.", "mochy.")
                    if (legacyId != provider.id) {
                        if (!prefs.contains("enabled_${provider.id}") && prefs.contains("enabled_$legacyId")) {
                            putBoolean("enabled_${provider.id}", prefs.getBoolean("enabled_$legacyId", provider.enabledByDefault))
                        }
                        if (!prefs.contains("added_${provider.id}") && prefs.contains("added_$legacyId")) {
                            putLong("added_${provider.id}", prefs.getLong("added_$legacyId", now))
                        }
                        if (!prefs.contains("installed_${provider.id}") && prefs.contains("installed_$legacyId")) {
                            putLong("installed_${provider.id}", prefs.getLong("installed_$legacyId", now))
                        }
                    }
                }
            }
            for (provider in index.providers) {
                if (!prefs.contains("enabled_${provider.id}")) {
                    putBoolean("enabled_${provider.id}", provider.enabledByDefault)
                }
                if (!prefs.contains("added_${provider.id}")) {
                    putLong("added_${provider.id}", now)
                }
                putLong("installed_${provider.id}", now)
            }
        }
        tidy(context, (remaining + info).map { it.folder }.toSet())
        return loaded
    }

    /** loads every previously approved pack from private storage after verifying its stored sha-256 */
    fun loadAll(context: Context, prefs: SharedPreferences): List<LoadedPack> {
        val saved = savedPacks(prefs)
        tidy(context, saved.map { it.folder }.toSet())
        return saved.mapNotNull { info ->
            val trustedHash = prefs.getString("pack_trust_${info.packId}", null)
                ?: legacyPackTrustHash(prefs, info.packId)
            if (trustedHash == null || !trustedHash.equals(info.packSha256, ignoreCase = true)) {
                Timber.tag(Tag).w("Skipping pack %s: missing trust record", info.packId)
                return@mapNotNull null
            }
            loadPack(context, info)
        }
    }

    fun savedPacks(prefs: SharedPreferences): List<InstalledPackInfo> = runCatching {
        val raw = prefs.getString(PacksKey, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            decodePack(arr.optJSONObject(i) ?: return@mapNotNull null)?.let(::rebrandLegacyEssentials)
        }
    }.getOrDefault(emptyList())

    /** deletes a pack's extracted files, code cache, and saved trust record */
    fun removePack(context: Context, prefs: SharedPreferences, packId: String): InstalledPackInfo? {
        val all = savedPacks(prefs)
        val victim = all.firstOrNull { it.packId == packId } ?: return null
        val safePack = ModuleSanitizer.safeSegment(packId)
        ModuleSanitizer.safeChild(root(context), safePack)?.deleteRecursively()
        File(context.filesDir, "module_files/pack_$safePack").deleteRecursively()
        prefs.edit {
            putString(PacksKey, encodePacks(all.filter { it.packId != packId }))
            remove("pack_trust_$packId")
            for (pid in victim.providerIds) {
                remove("enabled_$pid")
                remove("added_$pid")
                remove("installed_$pid")
            }
        }
        return victim
    }

    private fun loadPack(context: Context, info: InstalledPackInfo): LoadedPack? = runCatching {
        val parts = info.folder.split('/')
        if (parts.size != 2) return null
        val dir = ModuleSanitizer.safeChild(root(context), parts[0], parts[1]) ?: return null
        val packFile = File(dir, PackFileName)
        if (!packFile.isFile) return null

        // confirm pack bytes still match the exact sha-256 the user approved at install time
        val actualPackSha = sha256File(packFile)
        if (!actualPackSha.equals(info.packSha256, ignoreCase = true)) {
            Timber.tag(Tag).w("Skipping pack %s: on-disk checksum mismatch", info.packId)
            return null
        }

        val inspected = OchoPackReader.inspect(packFile) as? PackInspectResult.Valid ?: return null
        val index = rebrandLegacyEssentials(inspected.index)
        if (inspected.header.moduleApiVersion != MODULE_API_VERSION) {
            Timber.tag(Tag).w("Skipping pack %s: built for API %d, Ocho expects %d", info.packId, inspected.header.moduleApiVersion, MODULE_API_VERSION)
            return null
        }

        val apk = File(File(dir, "payload"), index.codePath)
        if (!apk.isFile) return null
        if (index.codeSha256.isNotBlank() && !sha256File(apk).equals(index.codeSha256, ignoreCase = true)) {
            Timber.tag(Tag).w("Skipping pack %s: extracted code apk checksum mismatch", info.packId)
            return null
        }
        apk.setReadOnly()

        val bridges: List<() -> ModuleBridge> = when {
            info.official -> inProcessBridgeSuppliers(context, dir, parts[0], apk)
            // community code never runs in ocho's own process, where it could read every file and key ocho has
            !PackSandbox.isSupported || index.nativeAbis.isNotEmpty() -> return null
            else -> listOf(sandboxBridges(context, "${info.packId}@${info.packSha256}", apk))
        }

        val providers = mutableListOf<LoadedPackProvider>()
        for (spec in index.providers) {
            var opened: LoadedPackProvider? = null
            var lastFailure: Throwable? = null
            for (bridge in bridges) {
                val attempt = runCatching {
                    val module = BridgedModule.open(bridge(), spec.entryClass)
                    // a community provider has to be what the add sheet said it was, so it can't pose as another module
                    if (!ModuleSanitizer.isValidModuleId(module.info.id) || (!info.official && module.info.id != spec.id)) {
                        module.close()
                        null
                    } else {
                        LoadedPackProvider(module, spec, info)
                    }
                }
                attempt.onFailure { lastFailure = it }
                opened = attempt.getOrNull()
                if (opened != null) break
            }
            if (opened == null && lastFailure != null && lastError == null) {
                // keep the first provider failure: later ones are the same root cause and
                // overwriting it hid which attempt actually failed
                lastError = "provider ${spec.id}: ${lastFailure.javaClass.simpleName}: ${lastFailure.message}".take(300)
                Timber.tag(Tag).w(lastFailure, "Failed to open provider %s (%s) in pack %s", spec.id, spec.entryClass, info.packId)
            }
            if (opened != null) providers += opened
        }
        LoadedPack(info, providers)
    }.onFailure {
        if (lastError == null) lastError = "load pack: ${it.javaClass.simpleName}: ${it.message}".take(300)
        Timber.tag(Tag).w(it, "Couldn't load pack %s", info.packId)
    }.getOrNull()

    // packs signed with ocho's own key share ocho's process, like they always have
    private fun inProcessBridgeSuppliers(
        context: Context,
        dir: File,
        safePack: String,
        apk: File,
    ): List<() -> ModuleBridge> {
        val parent = BridgeOnlyParent(OchoPackManager::class.java.classLoader!!)
        val suppliers = mutableListOf<() -> ModuleBridge>()
        // Prefer on-disk DexClassLoader: multi-dex in-memory loaders fail to resolve provider
        // entry classes on some devices even when the class exists in classes.dex.
        runCatching {
            val diskLoader = loadDexFromDisk(context, dir, safePack, apk, parent)
            suppliers += { BridgedModule.loadModuleSide(diskLoader) }
        }.onFailure {
            Timber.tag(Tag).w(it, "APK-backed dex loading failed for pack")
        }
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            runCatching {
                val dexBuffers = dexEntries(apk).map { bytes ->
                    ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { rewind() }
                }.toTypedArray()
                if (dexBuffers.isEmpty()) throw IOException("No DEX files found in pack APK")
                val memoryLoader = PackInMemoryDexClassLoader(dexBuffers, parent)
                suppliers += { BridgedModule.loadModuleSide(memoryLoader) }
            }.onFailure {
                Timber.tag(Tag).w(it, "In-memory dex loading failed for pack")
            }
        }
        return suppliers
    }

    private fun loadDexFromDisk(
        context: Context,
        dir: File,
        safePack: String,
        apk: File,
        parent: ClassLoader,
    ): ClassLoader {
        val nativeDir = CodeModules.unpackNativeLibs(apk, dir)
        val optimized = File(context.codeCacheDir, "ocho_packs/$safePack").apply { mkdirs() }
        return PackDexClassLoader(apk.path, optimized.path, nativeDir?.path, parent)
    }

    private fun isPackImpl(name: String): Boolean =
        name.startsWith("com.mochyy.pack.") || name.startsWith("com.ocho.pack.")

    /**
     * Child-first for pack implementation packages so provider entry classes are taken from the
     * pack dex instead of being lost in parent-first delegation through the host ClassLoader.
     */
    private class PackDexClassLoader(
        dexPath: String,
        optimizedDirectory: String,
        librarySearchPath: String?,
        parent: ClassLoader,
    ) : DexClassLoader(dexPath, optimizedDirectory, librarySearchPath, parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name.startsWith("com.mochyy.pack.") || name.startsWith("com.ocho.pack.")) {
                findLoadedClass(name)?.let { return it }
                return try {
                    findClass(name).also { if (resolve) resolveClass(it) }
                } catch (e: ClassNotFoundException) {
                    super.loadClass(name, resolve)
                }
            }
            return super.loadClass(name, resolve)
        }
    }

    private class PackInMemoryDexClassLoader(
        dexBuffers: Array<ByteBuffer>,
        parent: ClassLoader,
    ) : InMemoryDexClassLoader(dexBuffers, parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name.startsWith("com.mochyy.pack.") || name.startsWith("com.ocho.pack.")) {
                findLoadedClass(name)?.let { return it }
                return try {
                    findClass(name).also { if (resolve) resolveClass(it) }
                } catch (e: ClassNotFoundException) {
                    super.loadClass(name, resolve)
                }
            }
            return super.loadClass(name, resolve)
        }
    }

    // each provider gets its own line into the sandbox, and the pack's dex is read from disk whenever the sandbox needs it again
    private fun sandboxBridges(context: Context, packKey: String, apk: File): () -> ModuleBridge =
        { SandboxBridge(context, packKey) { dexEntries(apk) } }

    // classes.dex, classes2.dex and on, in the order android itself reads them
    private fun dexEntries(apk: File): List<ByteArray> = ZipFile(apk).use { zip ->
        zip.entries().asSequence()
            .filter { !it.isDirectory && DexName.matches(it.name) }
            .sortedBy { it.name.removePrefix("classes").removeSuffix(".dex").ifEmpty { "0" }.toIntOrNull() ?: 0 }
            .map { entry -> zip.getInputStream(entry).use { it.readBytes() } }
            .toList()
    }

    /** a zip a pack brought along, from its unpacked payload, only while it still matches the hash in the pack's index */
    fun bundledZip(context: Context, prefs: SharedPreferences, packId: String, zipPath: String): File? = runCatching {
        val info = savedPacks(prefs).firstOrNull { it.packId == packId } ?: return null
        val parts = info.folder.split('/')
        if (parts.size != 2) return null
        val dir = ModuleSanitizer.safeChild(root(context), parts[0], parts[1]) ?: return null
        val index = (OchoPackReader.inspect(File(dir, PackFileName)) as? PackInspectResult.Valid)?.index ?: return null
        if (index.modules.none { it.zipPath == zipPath }) return null
        val expected = index.files.firstOrNull { it.path == zipPath } ?: return null
        val payload = File(dir, "payload").canonicalFile
        val zip = File(payload, zipPath).canonicalFile
        if (!zip.path.startsWith(payload.path + File.separator) || !zip.isFile) return null
        zip.takeIf { sha256File(it).equals(expected.sha256, ignoreCase = true) }
    }.getOrNull()

    private fun unpackPackIcon(context: Context, index: OchoPackIndex, extracted: Map<String, File>): String? {
        val rel = index.iconPath?.takeIf { it.isNotBlank() } ?: return null
        val src = extracted[rel] ?: return null
        val safePack = ModuleSanitizer.safeSegment(index.packId)
        val targetDir = File(context.filesDir, "module_files/pack_$safePack").apply { mkdirs() }
        val ext = src.extension.takeIf { it.matches(Regex("[A-Za-z0-9]{1,5}")) } ?: "png"
        val dest = File(targetDir, "icon.$ext")
        return runCatching {
            src.copyTo(dest, overwrite = true)
            dest.canonicalPath
        }.getOrNull()
    }

    private fun tidy(context: Context, keep: Set<String>) {
        root(context).listFiles()?.forEach { packDir ->
            packDir.listFiles()?.forEach { copy ->
                if ("${packDir.name}/${copy.name}" !in keep) copy.deleteRecursively()
            }
            if (packDir.list().isNullOrEmpty()) packDir.delete()
        }
    }

    private fun root(context: Context): File = File(context.filesDir, "ocho_packs")

    private fun rebrandLegacyEssentials(index: OchoPackIndex): OchoPackIndex {
        if (index.packId != "mochy.essentials") return index
        return index.copy(
            packId = "ocho.essentials",
            name = index.name.replace("Mochy", "Ocho"),
            description = index.description,
            providers = index.providers.map { provider ->
                provider.copy(
                    id = provider.id.replace("mochy.", "ocho."),
                    name = provider.name.replace("Mochy", "Ocho"),
                    displayName = provider.displayName.replace("Mochy", "Ocho"),
                    description = provider.description,
                )
            },
        )
    }

    private fun rebrandLegacyEssentials(info: InstalledPackInfo): InstalledPackInfo {
        if (info.packId != "mochy.essentials") return info
        return info.copy(
            packId = "ocho.essentials",
            name = info.name.replace("Mochy", "Ocho"),
            providerIds = info.providerIds.map { it.replace("mochy.", "ocho.") },
        )
    }

    private fun legacyPackTrustHash(prefs: SharedPreferences, packId: String): String? =
        if (packId == "ocho.essentials") prefs.getString("pack_trust_mochy.essentials", null) else null

    private val DexName = Regex("^classes\\d*\\.dex$")

    private fun copyCapped(input: InputStream, target: File, maxBytes: Long): Boolean {
        var total = 0L
        val buf = ByteArray(64 * 1024)
        target.outputStream().use { out ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) return true
                total += read
                if (total > maxBytes) break
                out.write(buf, 0, read)
            }
        }
        target.delete()
        return false
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun encodePacks(packs: List<InstalledPackInfo>): String {
        val arr = JSONArray()
        for (p in packs) {
            arr.put(
                JSONObject()
                    .put("packId", p.packId)
                    .put("name", p.name)
                    .put("version", p.version)
                    .put("author", p.author)
                    .put("description", p.description)
                    .put("packSha256", p.packSha256)
                    .put("signerSha256", p.signerSha256)
                    .put("official", p.official)
                    .put("folder", p.folder)
                    .put("fileName", p.fileName)
                    .put("capabilities", p.capabilities)
                    .put("providerIds", JSONArray(p.providerIds))
                    .put("installedAt", p.installedAt)
                    .put("iconPath", p.iconPath)
                    .put("preinstalled", p.preinstalled),
            )
        }
        return arr.toString()
    }

    private fun decodePack(obj: JSONObject): InstalledPackInfo? {
        val packId = obj.optString("packId").takeIf { it.isNotBlank() } ?: return null
        val folder = obj.optString("folder").takeIf { it.isNotBlank() } ?: return null
        val sha = obj.optString("packSha256").takeIf { it.isNotBlank() } ?: return null
        val providersArr = obj.optJSONArray("providerIds")
        val providerIds = if (providersArr != null) {
            (0 until providersArr.length()).mapNotNull { providersArr.optString(it).takeIf { s -> s.isNotBlank() } }
        } else {
            emptyList()
        }
        return InstalledPackInfo(
            packId = packId,
            name = obj.optString("name", packId),
            version = obj.optString("version", "1.0.0"),
            author = obj.optString("author", ""),
            description = obj.optString("description", ""),
            packSha256 = sha,
            signerSha256 = obj.optString("signerSha256").takeIf { it.isNotBlank() },
            official = obj.optBoolean("official", false),
            folder = folder,
            fileName = obj.optString("fileName", "$packId.ochopck"),
            capabilities = obj.optLong("capabilities", 0L),
            providerIds = providerIds,
            installedAt = obj.optLong("installedAt", 0L),
            iconPath = obj.optString("iconPath").takeIf { it.isNotBlank() },
            preinstalled = obj.optBoolean("preinstalled", false),
        )
    }
}

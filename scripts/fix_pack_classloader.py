#!/usr/bin/env python3
"""Make official pack loading child-first for com.mochyy.pack.* classes."""
from pathlib import Path

path = Path("app/src/main/kotlin/com/ocho/ochomusic/modules/pack/OchoPackManager.kt")
text = path.read_text()

old = '''    // packs signed with ocho's own key share ocho's process, like they always have
    private fun inProcessBridgeSuppliers(
        context: Context,
        dir: File,
        safePack: String,
        apk: File,
    ): List<() -> ModuleBridge> {
        val parent = BridgeOnlyParent(OchoPackManager::class.java.classLoader!!)
        val suppliers = mutableListOf<() -> ModuleBridge>()
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            runCatching {
                val dexBuffers = dexEntries(apk).map { bytes ->
                    ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { rewind() }
                }.toTypedArray()
                if (dexBuffers.isEmpty()) throw IOException("No DEX files found in pack APK")
                val memoryLoader = InMemoryDexClassLoader(dexBuffers, parent)
                suppliers += { BridgedModule.loadModuleSide(memoryLoader) }
            }.onFailure {
                Timber.tag(Tag).w(it, "In-memory dex loading failed for pack")
            }
        }
        // The APK is stored in Ocho's private files directory and marked read-only before
        // reaching this point. Keep a DexClassLoader fallback for devices where the in-memory
        // loader cannot resolve classes from a multi-dex payload.
        runCatching {
            val diskLoader = loadDexFromDisk(context, dir, safePack, apk, parent)
            suppliers += { BridgedModule.loadModuleSide(diskLoader) }
        }.onFailure {
            Timber.tag(Tag).w(it, "APK-backed dex loading failed for pack")
        }
        return suppliers
    }

    private fun loadDexFromDisk(
        context: Context,
        dir: File,
        safePack: String,
        apk: File,
        parent: ClassLoader,
    ): DexClassLoader {
        val nativeDir = CodeModules.unpackNativeLibs(apk, dir)
        val optimized = File(context.codeCacheDir, "ocho_packs/$safePack").apply { mkdirs() }
        return DexClassLoader(apk.path, optimized.path, nativeDir?.path, parent)
    }'''

new = '''    // packs signed with ocho's own key share ocho's process, like they always have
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
            if (isPackImpl(name)) {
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
            if (isPackImpl(name)) {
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

    private companion object {
        fun isPackImpl(name: String): Boolean =
            name.startsWith("com.mochyy.pack.") || name.startsWith("com.ocho.pack.")
    }'''

if old not in text:
    raise SystemExit('inProcessBridgeSuppliers block not found')
text = text.replace(old, new)

# Fix dex sort so classes.dex is primary (index 0)
old_sort = '''            .sortedBy { it.name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: 1 }'''
new_sort = '''            .sortedBy { it.name.removePrefix("classes").removeSuffix(".dex").ifEmpty { "0" }.toIntOrNull() ?: 0 }'''
if old_sort in text:
    text = text.replace(old_sort, new_sort)

path.write_text(text)
assert 'PackDexClassLoader' in text
assert 'isPackImpl' in text
print('Pack classloader child-first fix applied')

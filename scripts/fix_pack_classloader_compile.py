#!/usr/bin/env python3
from pathlib import Path

path = Path("app/src/main/kotlin/com/ocho/ochomusic/modules/pack/OchoPackManager.kt")
text = path.read_text()

# Drop in-memory path that subclasses final InMemoryDexClassLoader; disk PackDexClassLoader is enough.
old_mem = '''        if (android.os.Build.VERSION.SDK_INT >= 27) {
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
'''

if old_mem not in text:
    raise SystemExit('memory loader block not found')
text = text.replace(old_mem, '')

old_class = '''    private class PackInMemoryDexClassLoader(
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
'''

if old_class not in text:
    raise SystemExit('PackInMemoryDexClassLoader class not found')
text = text.replace(old_class, '')

# remove unused isPackImpl if present
old_helper = '''    private fun isPackImpl(name: String): Boolean =
        name.startsWith("com.mochyy.pack.") || name.startsWith("com.ocho.pack.")

'''
text = text.replace(old_helper, '')

path.write_text(text)
assert 'PackInMemoryDexClassLoader' not in text
assert 'PackDexClassLoader' in text
print('Compile fix applied: only PackDexClassLoader remains')

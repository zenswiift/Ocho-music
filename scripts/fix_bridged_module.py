#!/usr/bin/env python3
"""One-shot fix for BridgedModule pack loading after Mochy -> Ocho rebrand."""
from pathlib import Path

path = Path("modules/bridge/src/main/kotlin/com/ocho/ochomusic/module/bridge/BridgedModule.kt")
text = path.read_text()

old_load_start = "        const val ModuleSideClass = \"com.ocho.ochomusic.module.bridge.ModuleSide\""
old_load_end = "        private const val StoppedAnswering"

i0 = text.find(old_load_start)
i1 = text.find(old_load_end)
if i0 < 0 or i1 < 0 or i1 <= i0:
    raise SystemExit("loadModuleSide block markers not found")

new_load = (
    "        /** host ModuleSide pointed at the pack class loader so entry classes load from the pack dex */\n"
    "        fun loadModuleSide(loader: ClassLoader): ModuleBridge =\n"
    "            // always use ocho's ModuleSide; the pack only supplies the entry provider classes.\n"
    "            // BridgeOnlyParent maps legacy module API packages so pack classes implement ocho interfaces.\n"
    "            // PackThreadBridge keeps the pack loader as thread context for services inside the pack.\n"
    "            PackThreadBridge(ModuleSide(loader), loader)\n\n"
    "        // shown after \"Sign in again ·\" when a pack can't answer what its account is doing\n"
)

text = text[:i0] + new_load + text[i1:]

old_parent_start = "/** parent of a module or .ochopck class loader:"
old_parent_end = "        const val LegacySharedPackage = \"com.mochyy.mochymusic.module.bridge.shared.\"\n    }\n}\n"

j0 = text.find(old_parent_start)
j1 = text.find(old_parent_end)
if j0 < 0 or j1 < 0 or j1 <= j0:
    raise SystemExit("BridgeOnlyParent block markers not found")
j1 = j1 + len(old_parent_end)

new_parent = '''/** parent of a module or .ochopck class loader: only java/android boot classes and the bridge shared package cross */
class BridgeOnlyParent(private val ocho: ClassLoader) : ClassLoader(String::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
        name.startsWith(SharedPackage) -> ocho.loadClass(name)
        // shared bridge interfaces under the old package name
        name.startsWith(LegacySharedPackage) ->
            ocho.loadClass(SharedPackage + name.removePrefix(LegacySharedPackage))
        // module API under the old package name (interfaces the pack implements)
        name.startsWith(LegacyModulePackage) -> ocho.loadClass(mapLegacy(name))
        else -> super.loadClass(name, resolve)
    }

    private fun mapLegacy(name: String): String {
        val rest = name.removePrefix(LegacyModulePackage)
        val renamed = when {
            rest == "MochyModule" || rest.startsWith("MochyModule$") ->
                "OchoModule" + rest.removePrefix("MochyModule")
            rest.startsWith("Mochy") -> "Ocho" + rest.removePrefix("Mochy")
            else -> rest
        }
        return ModulePackage + renamed
    }

    private companion object {
        val SharedPackage = ModuleBridge::class.java.name.substringBeforeLast('.') + "."
        const val LegacySharedPackage = "com.mochyy.mochymusic.module.bridge.shared."
        const val ModulePackage = "com.ocho.ochomusic.module."
        const val LegacyModulePackage = "com.mochyy.mochymusic.module."
    }
}
'''

text = text[:j0] + new_parent + text[j1:]
path.write_text(text)

assert "PackThreadBridge(ModuleSide(loader), loader)" in text
assert "LegacyModulePackage" in text
assert "pack bridge load failed" not in text
print("Fixed BridgedModule.kt", len(text))

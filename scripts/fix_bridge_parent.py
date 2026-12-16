#!/usr/bin/env python3
"""Fix BridgeOnlyParent: use app ClassLoader as parent so pack deps resolve."""
from pathlib import Path

path = Path("modules/bridge/src/main/kotlin/com/ocho/ochomusic/module/bridge/BridgedModule.kt")
text = path.read_text()

old = '''/** parent for pack code: host API interfaces are shared, provider implementations stay in pack dex */
class BridgeOnlyParent(private val ocho: ClassLoader) : ClassLoader(String::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
        name.startsWith(SharedPackage) -> ocho.loadClass(name)
        // Keep old bridge transport interfaces binary-identical to Ocho's host interfaces.
        name.startsWith(LegacySharedPackage) ->
            ocho.loadClass(SharedPackage + name.removePrefix(LegacySharedPackage))
        // Legacy provider bytecode implements Mochy's module API. Resolve those interface names
        // to Ocho's corresponding host types so casts in ModuleSide and the registry succeed.
        name.startsWith(LegacyModulePackage) -> ocho.loadClass(mapLegacy(name))
        else -> super.loadClass(name, resolve)
    }'''

new = '''/** parent for pack code: host API + app libs resolve here; provider classes stay in pack dex */
class BridgeOnlyParent(private val ocho: ClassLoader) : ClassLoader(ocho) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
        // Keep old bridge transport interfaces binary-identical to Ocho's host interfaces.
        name.startsWith(LegacySharedPackage) ->
            ocho.loadClass(SharedPackage + name.removePrefix(LegacySharedPackage))
        // Legacy provider bytecode implements Mochy's module API. Resolve those interface names
        // to Ocho's corresponding host types so casts in ModuleSide and the registry succeed.
        name.startsWith(LegacyModulePackage) -> ocho.loadClass(mapLegacy(name))
        // Everything else (kotlin, android, app, and SharedPackage) comes from the app ClassLoader
        // via normal parent delegation. Pack entry classes are found by the child dex loader.
        else -> super.loadClass(name, resolve)
    }'''

if old not in text:
    # try alternate comment from earlier fix
    old2 = '''/** parent of a module or .ochopck class loader: only java/android boot classes and the bridge shared package cross */
class BridgeOnlyParent(private val ocho: ClassLoader) : ClassLoader(String::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
        name.startsWith(SharedPackage) -> ocho.loadClass(name)
        // shared bridge interfaces under the old package name
        name.startsWith(LegacySharedPackage) ->
            ocho.loadClass(SharedPackage + name.removePrefix(LegacySharedPackage))
        // module API under the old package name (interfaces the pack implements)
        name.startsWith(LegacyModulePackage) -> ocho.loadClass(mapLegacy(name))
        else -> super.loadClass(name, resolve)
    }'''
    new2 = new
    if old2 not in text:
        raise SystemExit('BridgeOnlyParent block not found')
    text = text.replace(old2, new2)
else:
    text = text.replace(old, new)

path.write_text(text)
assert 'ClassLoader(ocho)' in text
assert 'ClassLoader(String::class.java.classLoader)' not in text
print('BridgeOnlyParent parent fixed to app ClassLoader')

package com.ocho.ochomusic.module.bridge

import com.ocho.ochomusic.module.ModuleHost
import com.ocho.ochomusic.module.OchoModule
import com.ocho.ochomusic.module.WebCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LegacyApiCompatibilityTest {

    @Test
    fun legacyModuleApiNamesResolveToOchoTypes() {
        val parent = BridgeOnlyParent(WebCheck::class.java.classLoader!!)

        assertSame(
            OchoModule::class.java,
            parent.loadClass("com.mochyy.mochymusic.module.MochyModule"),
        )
        assertSame(
            WebCheck::class.java,
            parent.loadClass("com.mochyy.mochymusic.module.WebCheck"),
        )
    }

    @Test
    fun legacyModuleHostWebCheckSignatureRemainsAvailable() {
        val method = ModuleHost::class.java.getMethod("webCheck", WebCheck::class.java)

        assertEquals(String::class.java, method.returnType)
    }
}

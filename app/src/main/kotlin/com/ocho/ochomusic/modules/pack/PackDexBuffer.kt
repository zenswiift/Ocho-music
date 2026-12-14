package com.ocho.ochomusic.modules.pack

import java.nio.ByteBuffer

/** InMemoryDexClassLoader requires direct buffers; heap buffers can leave pack classes unavailable. */
internal object PackDexBuffer {
    fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).apply {
        put(bytes)
        flip()
    }
}

// the bridge shared interfaces under their pre-rename names, kept in ocho itself so a
// pack built before the rename can implement them. android refuses a class whose
// interface resolves to a differently named class ("initiating class loader returned
// class com.ocho..."), so handing a legacy pack ocho's renamed shared interfaces can
// never load its ModuleSide. these mirror com.ocho.ochomusic.module.bridge.shared
// exactly, and BridgedModule adapts between the two sets; only text and bytes cross

package com.mochyy.mochymusic.module.bridge.shared

/** the module's end, as a pre-rename pack implements it */
interface ModuleBridge {
    fun open(entry: String): String

    fun attach(host: HostBridge)

    fun ask(method: String, args: String): String

    fun start(id: Long, method: String, args: String, data: ByteArray?, reply: BridgeReply)

    fun cancel(id: Long)

    fun close()
}

/** ocho's end, as a pre-rename pack calls it */
interface HostBridge {
    fun get(key: String): String?

    fun set(key: String, value: String?)

    fun http(head: String, body: ByteArray?): BridgeResponse

    fun log(message: String)

    fun folder(): String

    fun platformContext(): Any? = null
}

/** how a slow call answers, pre-rename name */
interface BridgeReply {
    fun step(json: String)

    fun done(json: String)

    fun failed(message: String)
}

/** an http answer on its way back to a pre-rename module */
class BridgeResponse(val code: Int, val headers: String, val body: ByteArray)

/** optional live framebuffer bridge, pre-rename name */
interface SurfaceBridge {
    fun hasSurface(): Boolean

    fun surfaceStart(assetPath: String, dataDir: String, extraPaths: Array<String>?): Int

    fun surfaceSize(): IntArray

    fun surfaceTick(): Boolean

    fun surfaceCopyFrame(pixels: IntArray, lastSeq: Long): Long

    fun surfaceSetPaused(paused: Boolean)

    fun surfaceKey(keyCode: Int, pressed: Boolean)

    fun surfaceTurn(delta: Int)

    fun surfaceLastError(): String
}

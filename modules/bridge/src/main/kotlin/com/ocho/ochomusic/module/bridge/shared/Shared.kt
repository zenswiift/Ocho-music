// the only classes ocho and a zip module or .ochopck share at runtime: just text, bytes, and these few interfaces cross so kotlin or r8 versions can never collide

package com.ocho.ochomusic.module.bridge.shared

/** the module's end, ocho loads it from the pack or zip code and calls it */
interface ModuleBridge {
    /** makes the module from its class name and says what it is, as json */
    fun open(entry: String): String

    /** hands over ocho's end, before anything else is asked */
    fun attach(host: HostBridge)

    /** a call that answers straight away, json in and json out */
    fun ask(method: String, args: String): String

    /** a call that takes a while: it answers through reply from any thread, and id is how ocho cancels it */
    fun start(id: Long, method: String, args: String, data: ByteArray?, reply: BridgeReply)

    fun cancel(id: Long)

    /** the module is being removed or replaced, so its work stops and what it holds is let go */
    fun close()
}

/** ocho's end, everything the module can reach */
interface HostBridge {
    fun get(key: String): String?

    fun set(key: String, value: String?)

    /** http through ocho's own client, blocking; head is the request without its body, as json */
    fun http(head: String, body: ByteArray?): BridgeResponse

    fun log(message: String)

    fun folder(): String

    /** optional android application context handed to user-trusted .ochopck modules for webview/cookie features */
    fun platformContext(): Any? = null
}

/** how a slow call answers */
interface BridgeReply {
    /** one step of a check while it runs, as json */
    fun step(json: String)

    fun done(json: String)

    fun failed(message: String)
}

/** an http answer on its way back to the module, its headers as json */
class BridgeResponse(val code: Int, val headers: String, val body: ByteArray)

/** optional live framebuffer bridge a code module implements when it drives a live player surface */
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

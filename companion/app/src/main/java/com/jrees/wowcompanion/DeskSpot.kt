package com.jrees.wowcompanion

import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * THE PC AFTER A STREAM (Safety dr2; a player ended the stream and played on at the PC: vendor, mail and room windows stayed invisible
 * until a /reload). Only DS Forever Desktop can say the goodbye when the connection breaks, so it is told beforehand WHERE: "pad_spot" =
 * the pad row [ROW]'s cells [MARK], [MARK2], [HERE] and [GONE] in the pad's own game px, the add-on's load ("boot") and whether the picture is up.
 * Desktop then clicks [MARK], [MARK2], [HERE] now and then while this handheld streams, and [MARK], [MARK2], [GONE] once it has gone (PadGone.cs).
 * Sent only to a Desktop whose welcome says [CAP], when something of it changed or the connection is new; nothing in Local.
 */
object DeskSpot {
    const val CAP = "pad_spot"
    const val ROW = "pnav"
    const val MARK = 38
    const val MARK2 = 37
    const val HERE = 16
    const val GONE = 17

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "desk-spot").apply { isDaemon = true } }
    private var pad: JSONObject? = null
    private var boot = 0L
    private var up = false
    private var saidText: String? = null
    private var saidOn: DeskClicks.Link? = null

    /** the message (pure), null while the pad does not describe the four cells */
    fun message(pad: JSONObject?, boot: Long, up: Boolean): JSONObject? {
        val c = listOf(MARK, HERE, GONE, MARK2).map { DeskClicks.cellPoint(pad, ROW, it) ?: return null }
        return JSONObject().put("t", CAP).put("boot", boot).put("up", up)
            .put("pw", pad!!.optDouble("pw")).put("ph", pad.optDouble("ph")).put("y", c[0].gy)
            .put("mark", c[0].gx).put("here", c[1].gx).put("gone", c[2].gx).put("mark2", c[3].gx)
    }

    /** a current hub document's pad */
    fun pad(p: JSONObject?, b: Long) { synchronized(this) { if (p != null) { pad = p; boot = b } }; tell() }
    /** the picture came up / went (StreamTop: a bottom screen kept while away has no ticks that could notice) */
    fun stream(on: Boolean) { synchronized(this) { up = on }; tell() }
    /** Desktop's welcome on a new connection */
    fun linked() = tell()

    @Synchronized private fun tell() {
        val l = DeskClicks.link ?: return
        if (CAP !in DeskClicks.desktopCaps) return
        val t = message(pad, boot, up)?.toString() ?: return
        if (t == saidText && l === saidOn) return
        saidText = t; saidOn = l
        io.execute { runCatching { l.send(t) } }                // never the main thread: a socket write
    }

    @Synchronized fun reset() { pad = null; boot = 0L; up = false; saidText = null; saidOn = null }
}

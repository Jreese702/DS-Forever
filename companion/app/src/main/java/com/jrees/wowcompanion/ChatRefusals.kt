package com.jrees.wowcompanion

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ISSUE 708 (chat "Not sent" while streaming from a PC): every chat send the Chat room gave up on, as ONE short line (the WCCHAT log
 * line and the problem report's "Chat sends refused"). Only facts about the send: the reason code, the chat type (SAY / PARTY / GUILD
 * ...; a channel is just CHANNEL, never its name), the step it stopped at, the full re-types, ms since the tap, stream or local. NEVER
 * the text, the whisper person or the game's own reason (it can name a player). The last [KEEP] stay for the report. Pure for the tests.
 */
object ChatRefusals {
    const val KEEP = 5

    private val last = ArrayDeque<String>()
    @Volatile var total = 0; private set

    /** the chat type as logged: the known types only (a "CHANNEL:2" is CHANNEL), anything else "OTHER" */
    fun kind(type: String): String {
        val t = type.substringBefore(":").uppercase(Locale.US)
        return if (t in ChatStream.TYPES.keys || t == "FIELD") t else "OTHER"
    }

    /** the one line for [r] on chat [type] at [atMs] (wall clock) */
    fun line(r: ChatStream.Refusal, type: String, atMs: Long): String {
        val clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(atMs))
        return "$clock ${kind(type)} ${r.reason} step=${r.step} checks=${r.asked} retypes=${r.retypes} ms=${r.sinceTapMs} " +
            if (r.streaming) "stream" else "local"
    }

    /** one refusal: kept (the last [KEEP]), its line returned for the log */
    @Synchronized fun note(r: ChatStream.Refusal, type: String, atMs: Long = System.currentTimeMillis()): String {
        val l = line(r, type, atMs)
        total++
        last.addLast(l)
        while (last.size > KEEP) last.removeFirst()
        return l
    }

    @Synchronized fun reset() { last.clear(); total = 0 }

    /** the problem report's lines: a heading, then the last [KEEP] (newest last); one line when there were none */
    @Synchronized fun reportLines(): List<String> {
        if (total == 0) return listOf("Chat sends refused: none this run")
        val head = "Chat sends refused: $total this run" + if (total > last.size) " (the last ${last.size}):" else ":"
        return listOf(head) + last.map { "  $it" }
    }
}

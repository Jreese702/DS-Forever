package com.jrees.wowcompanion

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ISSUE 709 (a player hit errors on the loot roll window and could not Need / Greed; the problem report's logcat had rolled past the
 * moment, the WCBLOCK lines were not kept as important and our Lua errors reached the app only in the login probe): what broke, kept for
 * the WHOLE game run (this process), for the problem report's "Blocked actions and Lua errors this run" and "Loot rolls this run".
 * - [block]: a WCBLOCK line (ActionBar onBlocked's `hudBlocked`, as the host logs it).
 * - [luaErr]: Chat.lua's capped `luaErr` { msg (its first 200 bytes), addon (the one its path names), n } -> the WCLUAERR line.
 * - [roll]: Dialogs d38's `roll` probe { ev, id, kind, ok, asked, pad, res, n } -> the WCROLL line: roll ids and our own words only,
 *   never an item or a character name.
 * The host also writes each line to DiagLog. The newest [KEEP] of each kind stay. Pure for the tests.
 */
object RunErrors {
    const val KEEP = 30

    private val errors = ArrayDeque<String>()
    private val rolls = ArrayDeque<String>()
    @Volatile var errorTotal = 0; private set
    @Volatile var rollTotal = 0; private set

    private fun clean(s: String, max: Int) = s.replace('\n', ' ').replace('\r', ' ').trim().take(max)

    /** the WCLUAERR line of a `luaErr` object: "<addon>: <message> (<n> this load)"; [redact] runs over the message first (the host
     *  passes Redact's known names: a Lua error can quote a player's or a character's name) */
    fun luaErrLine(o: JSONObject, redact: (String) -> String = { it }): String {
        val addon = clean(o.optString("addon"), 60).ifEmpty { "?" }
        val msg = clean(o.optString("msg"), 200).let { m -> runCatching { redact(m) }.getOrDefault(m) }
        return "$addon: $msg (${o.optInt("n", 0)} this load)"
    }

    /** the WCROLL line of a `roll` probe: "roll <id> <ev>[ <kind>][ confirmed| not confirmed][ asked first][ pad=<who>][: <res>]" */
    fun rollLine(o: JSONObject): String {
        val sb = StringBuilder("roll ")
        sb.append(if (o.has("id")) o.optLong("id").toString() else "-").append(' ').append(clean(o.optString("ev"), 12).ifEmpty { "?" })
        clean(o.optString("kind"), 10).takeIf { it.isNotEmpty() }?.let { sb.append(' ').append(it) }
        if (o.optString("ev") == "answer") sb.append(if (o.optInt("ok", 0) == 1) " confirmed" else " not confirmed")
        if (o.optInt("asked", 0) == 1) sb.append(" asked first")
        clean(o.optString("pad"), 24).takeIf { it.isNotEmpty() }?.let { sb.append(" pad=").append(it) }
        clean(o.optString("res"), 40).takeIf { it.isNotEmpty() }?.let { sb.append(": ").append(it) }
        return sb.toString()
    }

    private fun stamp(atMs: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(atMs))

    @Synchronized private fun keep(q: ArrayDeque<String>, line: String) { q.addLast(line); while (q.size > KEEP) q.removeFirst() }

    /** a WCBLOCK line, kept */
    @Synchronized fun block(line: String, atMs: Long = System.currentTimeMillis()) {
        errorTotal++; keep(errors, "${stamp(atMs)} blocked: ${clean(line, 200)}")
    }

    /** a `luaErr` object: kept, its WCLUAERR line returned */
    @Synchronized fun luaErr(o: JSONObject, atMs: Long = System.currentTimeMillis(), redact: (String) -> String = { it }): String {
        val l = luaErrLine(o, redact)
        errorTotal++; keep(errors, "${stamp(atMs)} Lua error: $l")
        return l
    }

    /** a `roll` probe: kept, its WCROLL line returned */
    @Synchronized fun roll(o: JSONObject, atMs: Long = System.currentTimeMillis()): String {
        val l = rollLine(o)
        rollTotal++; keep(rolls, "${stamp(atMs)} $l")
        return l
    }

    @Synchronized fun reset() { errors.clear(); rolls.clear(); errorTotal = 0; rollTotal = 0 }

    /** the problem report's lines: two headings, each with its newest [KEEP] (newest last); one line each when there were none */
    @Synchronized fun reportLines(): List<String> = buildList {
        if (errorTotal == 0) add("Blocked actions and Lua errors this run: none")
        else {
            add("Blocked actions and Lua errors this run: $errorTotal" + if (errorTotal > errors.size) " (the last ${errors.size}):" else ":")
            errors.forEach { add("  $it") }
        }
        if (rollTotal == 0) add("Loot rolls this run: none")
        else {
            add("Loot rolls this run: $rollTotal lines" + if (rollTotal > rolls.size) " (the last ${rolls.size}):" else ":")
            rolls.forEach { add("  $it") }
        }
    }
}

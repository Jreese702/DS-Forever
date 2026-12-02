package com.jrees.wowcompanion

import org.json.JSONObject
import java.util.Locale

/**
 * HOME'S DAMAGE METER, the data (a player, 2026-11-08: they play with EllesmereUIDamageMeters on the PC and asked for the Thor's bottom
 * screen to show (1) their own DPS live in a fight and (2) the group's breakdown after it). Fed by the Character add-on's `dmeter`
 * document (the damage meter block at the end of WowCompanionCharacter/Auras.lua, a9 / d5), which reads the game's own meter, C_DamageMeter:
 *  - st "fight": your place in the game's list (`me` r / n) and the fight's length (`dur`). In a fight the game hides every name and
 *    number from add-ons, YOUR OWN TOO (measured on a Thor, 2026-11-28; d5), so on this client a fight has no DPS to show; a client
 *    that reads your row plain also sends your numbers (`me` d / t / hd / ht);
 *  - st "done": the last fight, out of combat: `g` damage and `h` healing rows (largest first, at most ten, yours among them), each
 *    with its share of the WHOLE list (`s`, worked out by the add-on, which sees every row; absent while any row is still hidden);
 *  - st "none": nothing in the meter (Home shows no module); st "off": the game has no meter here (no module either).
 * Pure (org.json only), so the off-device tests read real documents; [DamageMeterView] draws it, HomeLayoutSolver places it (its
 * column's foot: HomeLayout.meter, Edit Home's widget) at [height], cut to what the column can spare.
 */
object DamageMeter {
    enum class State { FIGHT, DONE, NONE, OFF }
    /** the list the module shows after a fight (a tap steps through them, [next]) */
    enum class Page { DAMAGE, HEALING }

    /** one row: [place] in the game's list (1 = the most), [perSec] DPS or HPS, [share] whole percent of the list or null */
    data class Row(val place: Int, val name: String, val cls: String?, val perSec: Long, val total: Long, val me: Boolean, val share: Int?)

    /** your own numbers: damage (DPS, total, your [place] [of] the sources) and healing (null when you healed nothing) */
    data class Me(val dps: Long?, val total: Long?, val hps: Long?, val healTotal: Long?, val place: Int?, val of: Int?)

    data class Doc(val state: State, val me: Me? = null, val damage: List<Row> = emptyList(), val healing: List<Row> = emptyList(),
                   val hidden: Int = 0, val seconds: Int? = null, val why: String? = null, val v: String = "")

    /** a `dmeter` document, or null when it is not one */
    fun parse(msg: JSONObject): Doc? {
        if (msg.optString("type") != "dmeter") return null
        val state = when (msg.optString("st")) {
            "fight" -> State.FIGHT; "done" -> State.DONE; "none" -> State.NONE; "off" -> State.OFF
            else -> return null
        }
        val me = msg.optJSONObject("me")?.let { m ->
            Me(m.long("d"), m.long("t"), m.long("hd"), m.long("ht"), m.int("r"), m.int("n"))
        }
        return Doc(state, me, rows(msg.optJSONArray("g")), rows(msg.optJSONArray("h")), msg.optInt("hid", 0).coerceAtLeast(0),
            msg.int("dur"), msg.optString("why").ifEmpty { null }, msg.optString("v"))
    }

    private fun JSONObject.long(k: String): Long? = if (has(k) && !isNull(k)) optDouble(k, Double.NaN).takeIf { !it.isNaN() }?.toLong() else null
    private fun JSONObject.int(k: String): Int? = long(k)?.toInt()

    private fun rows(a: org.json.JSONArray?): List<Row> {
        if (a == null) return emptyList()
        val out = ArrayList<Row>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val cls = o.optString("c").ifEmpty { null }
            out += Row(o.int("r") ?: (i + 1), name(o.optString("n"), player = cls != null), cls, o.long("d") ?: 0L, o.long("t") ?: 0L,
                o.optBoolean("me", false), o.int("s"))
        }
        return out
    }

    /** a player's name without its realm (the meter keeps "Name-Realm" for another realm's player; a player's name has no hyphen) */
    fun name(raw: String, player: Boolean): String {
        val n = raw.trim()
        if (n.isEmpty()) return "?"
        return if (player) n.substringBefore('-').ifEmpty { n } else n
    }

    /** a meter number the game's way, short: 845, 12.3k, 123k, 1.2M */
    fun short(n: Long): String = when {
        n < 0 -> "-" + short(-n)
        n < 1_000 -> n.toString()
        n < 100_000 -> String.format(Locale.US, "%.1fk", n / 1_000.0)
        n < 1_000_000 -> "${(n + 500) / 1_000}k"
        n < 100_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
        else -> "${(n + 500_000) / 1_000_000}M"
    }

    /** the fight's length as the game's meter writes it: 0:42, 3:05 */
    fun clock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

    /** a place in the list in the page's language ([lang] Tr's): "1st", "2nd", "11th"; Spanish "2.º"; French "1er", "2e" */
    fun ordinal(n: Int, lang: String = "en"): String = when (lang) {
        "es" -> "$n.º"
        "fr" -> if (n == 1) "1er" else "${n}e"
        else -> {
            val t = n % 100
            val suffix = if (t in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
            "$n$suffix"
        }
    }

    /** your place among [of] sources, "2nd of 5", in [lang] (said here, not by a Tr template: the ordinal is each language's own, and
     *  a "%s of %s" template would catch every other "x of y" the app draws) */
    fun place(n: Int, of: Int, lang: String = "en"): String = when (lang) {
        "es" -> "${ordinal(n, lang)} de $of"
        "fr" -> "${ordinal(n, lang)} sur $of"
        else -> "${ordinal(n)} of $of"
    }

    /** your place, "2nd of 5", or null when there is nothing to rank against: solo, "1st of 1" says nothing */
    fun placeOf(me: Me?, lang: String = "en"): String? {
        val p = me?.place ?: return null
        val of = me.of ?: return null
        return if (of > 1) place(p, of, lang) else null
    }

    /** the words a fight line (or the folded head) shows on its right: your DPS where the add-on could read it (not on the Thor: d5),
     *  your place ([placeOf]), your HPS when you heal; [dps] / [hps] are the page's words for the units */
    fun ownWords(me: Me?, lang: String = "en", dps: String = "DPS", hps: String = "HPS"): String = listOfNotNull(
        me?.dps?.let { "${short(it)} $dps" },
        placeOf(me, lang),
        me?.hps?.let { "${short(it)} $hps" },
    ).joinToString("  ·  ")

    /** the list [page] means for [doc] (Healing only while someone healed: else Damage) */
    fun pageOf(doc: Doc, page: Page): Page = if (page == Page.HEALING && doc.healing.isNotEmpty()) Page.HEALING else Page.DAMAGE
    fun list(doc: Doc, page: Page): List<Row> = if (pageOf(doc, page) == Page.HEALING) doc.healing else doc.damage

    /**
     * A TAP ON THE MODULE (the focused quest card's way: "Tap it to fold it"): after a fight, Damage -> Healing (only when someone
     * healed) -> folded -> Damage. In a fight it is one line, so a tap changes nothing. Returns the page and the fold to show.
     */
    fun next(doc: Doc?, page: Page, folded: Boolean): Pair<Page, Boolean> {
        if (doc == null || doc.state != State.DONE) return page to folded
        if (folded) return Page.DAMAGE to false
        return if (pageOf(doc, page) == Page.DAMAGE && doc.healing.isNotEmpty()) Page.HEALING to false else Page.DAMAGE to true
    }

    // ------------------------------------------------------------------------------------------------ the module's size (Home's px)

    /** the well's inner padding (UiKit.MODULE_PAD), its head line, one row */
    const val PAD = 14f
    const val LINE = 52f
    const val ROW = 46f
    /** one line: a fight, the fold, Edit Home's stand-in while the game's meter has nothing yet - and the least the module is laid at */
    const val ONE = PAD + LINE + PAD
    /** rows shown at most (a party; a raid's top four and you) */
    const val MAX_SHOWN = 5

    /** the rows the module shows for [all]: the first [max], yours last in place of the [max]th when it ranks below them */
    fun shown(all: List<Row>, max: Int = MAX_SHOWN): List<Row> {
        if (all.size <= max) return all
        val top = all.take(max)
        if (top.any { it.me }) return top
        val mine = all.firstOrNull { it.me } ?: return top
        return top.take(max - 1) + mine
    }

    /** the module's height for [doc]: 0 = no module (no fight in the meter yet, no meter); one line in a fight or folded */
    fun height(doc: Doc?, page: Page, folded: Boolean): Float = when (doc?.state) {
        null, State.NONE, State.OFF -> 0f
        State.FIGHT -> ONE
        State.DONE -> {
            val n = if (folded) 0 else shown(list(doc, page)).size
            ONE + n * ROW
        }
    }

    /**
     * the height Home asks the solver for: none while Settings' switch is Off ([on]); else [height] - and in Edit Home ([editing]) one
     * line at the least, so the widget stands where it goes even before the game's meter has a fight in it
     */
    fun wanted(on: Boolean, doc: Doc?, page: Page, folded: Boolean, editing: Boolean, rows: Int = Int.MAX_VALUE): Float {
        if (!on) return 0f
        // HOME MODULES: the module's size caps its rows (S: none - its one line; M 5, L 10: HomeModules.meterRows)
        val h = minOf(height(doc, page, folded || rows <= 0), ONE + rows.coerceAtLeast(0).coerceAtMost(1000) * ROW)
        return if (editing) maxOf(h, ONE) else h
    }

    /** the rows that fit a module [h] px tall */
    fun rowsFit(h: Float): Int = ((h - ONE + 0.5f) / ROW).toInt().coerceAtLeast(0)
}

/**
 * The meter Home shows, kept between documents. A replayed FIGHT document is never taken (the app's start reads the log again: an old
 * fight line would stand there as if the fight went on); a replayed result is (the last fight of this game session). A new fight goes
 * back to the Damage list.
 */
class DamageMeterLive {
    var doc: DamageMeter.Doc? = null
        private set
    var page = DamageMeter.Page.DAMAGE

    /** true when what Home shows changed */
    fun note(msg: JSONObject, current: Boolean): Boolean {
        val d = DamageMeter.parse(msg) ?: return false
        if (!current && d.state == DamageMeter.State.FIGHT) return false
        if (d.state == DamageMeter.State.FIGHT && doc?.state != DamageMeter.State.FIGHT) page = DamageMeter.Page.DAMAGE
        if (d == doc) return false
        doc = d
        return true
    }
}

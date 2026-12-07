package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE PLAYER MENU ON THE BOTTOM SCREEN (the user, 2026-10-16, via tracking: "no not the menu on the top screen, I want a replication
 * of the menu on the bottom screen basically that the controller still drives"). The game's own menu for the player's portrait, as
 * Quests.lua q41 reads it ({"type":"pmenu"}): its entries in the game's words and order, greyed where the game greys them (or where
 * the companion may not run them: focus), checked where it checks them, with their sub-menus. Pure (no Android types), driven by the
 * map module: the D-pad walks the rows, A opens a sub-menu or runs an entry (the menu closes, as the game's does), B goes back a
 * level or closes. A title row (the game's own heading, the player's name) is no stop.
 */
class PlayerMenu(private val runs: Boolean = RUNS, private val greyKeys: Set<String> = emptySet()) {
    /** [confirm]: the question the game would ask first (asked here, on the bottom screen); [secure]: a column of the add-on's secure
     *  row [secureRow] (Quests' "pfocus": Set / Clear Focus; Party mode's "party": Set Focus on that member, q49 `scr`) instead of an
     *  [id]; [app]: what the APP does after the entry runs (q49 `ap`: "whisper" = the Chat room, replying to the member);
     *  [icon]: a game icon's fileDataID for the entry (Quests q56 `ic`: the pet's actions carry their spell's icon);
     *  [auto] (Quests q62 `au`, the user 2026-11-16: "hunters need to be able to visually see when their pets abilities are active like
     *  growl, and a way to turn it off from those radials"): a pet ability that may cast itself - 1 it does, 0 it does not (null = not
     *  one); [autoSlot] its pet bar slot (`as`, PetAuto's key), [autoCell] its toggle on the pfocus row (`ac`; null = none built now) */
    data class Entry(val text: String, val id: Int?, val enabled: Boolean, val checked: Boolean?, val title: Boolean, val sub: List<Entry>?,
                     val confirm: String? = null, val secure: Int? = null, val secureRow: String = "pfocus", val app: String? = null,
                     val key: String? = null, val icon: Int? = null, val auto: Int? = null, val autoSlot: Int? = null,
                     val autoCell: Int? = null,
                     /** Quests q69: why a greyed entry is greyed, said when it is picked (`wy`: "Can't rename this pet", "Not in combat") */
                     val why: String? = null)

    sealed class Do {
        object None : Do()
        object Close : Do()
        /** run entry [id] (the add-on's two digit taps); [app] = the app's own step after it ("whisper"); [id] -1 = nothing to tap */
        data class Run(val id: Int, val text: String, val app: String? = null) : Do()
        /** a tap on the add-on's secure row [row] ("pfocus" / "party"), column [col] */
        data class Secure(val col: Int, val text: String, val row: String = "pfocus") : Do()
        data class Refused(val why: String) : Do()
    }

    var open = false
        private set
    /** waiting for the game's answer to the read */
    var loading = false
        private set
    /** the game had no menu this build can read (or nothing to show) */
    var empty = false
        private set
    private var root: List<Entry> = emptyList()
    private val path = ArrayList<Int>()          // the sub-menus opened, by their row in the level above
    private val sels = arrayListOf(0)            // the selected row of each level

    /** the entry whose question is asked now (its Yes / No stand in for the level's rows) */
    private var asking: Entry? = null
    private var askSel = 0

    fun openReading() { open = true; loading = true; empty = false; asking = null; path.clear(); sels.clear(); sels.add(0) }
    fun close() { open = false; loading = false; asking = null; path.clear(); sels.clear(); sels.add(0) }

    /** the game's document; the open levels stay where they are while they still exist */
    fun onDoc(d: JSONObject) {
        root = parse(d.optJSONArray("items"), greyKeys)
        loading = false
        empty = root.none { !it.title }
        while (path.isNotEmpty() && level(path.size).isEmpty()) { path.removeAt(path.size - 1); sels.removeAt(sels.size - 1) }
        val rows = rows()
        sels[sels.size - 1] = firstStop(rows, sels.last())
    }

    /** the rows of the level shown now */
    fun rows(): List<Entry> = asking?.let { listOf(Entry("Yes", it.id, true, null, false, null), Entry("No", null, true, null, false, null)) }
        ?: level(path.size)
    /** the heading over the level shown now: the game's title row on top, a sub-menu's own words below it, a question while asking */
    fun heading(): String? = asking?.confirm
        ?: if (path.isEmpty()) root.firstOrNull { it.title }?.text else level(path.size - 1).getOrNull(path.last())?.text
    val sel: Int get() = if (asking != null) askSel else sels.last()
    val depth: Int get() = path.size

    private fun level(n: Int): List<Entry> {
        var l = root
        for (k in 0 until n) l = l.getOrNull(path[k])?.sub ?: return emptyList()
        return l
    }

    private fun firstStop(rows: List<Entry>, from: Int): Int {
        if (rows.isEmpty()) return 0
        val i = from.coerceIn(0, rows.size - 1)
        if (!rows[i].title) return i
        return (i until rows.size).firstOrNull { !rows[it].title } ?: (0 until i).lastOrNull { !rows[it].title } ?: i
    }

    /** a touch on row [i]: it is selected and chosen at once */
    fun touch(i: Int): Do {
        val rows = rows()
        if (i !in rows.indices || rows[i].title) return Do.None
        if (asking != null) askSel = i else sels[sels.size - 1] = i
        return key("PAD1")
    }

    /** one press while the menu is open (every key is the menu's) */
    fun key(k: String): Do {
        if (!open) return Do.None
        asking?.let { q ->
            when (k) {
                "PAD2" -> asking = null
                "PADDUP" -> askSel = 0
                "PADDDOWN" -> askSel = 1
                "PAD1" -> {
                    if (askSel != 0) { asking = null; return Do.None }
                    close()
                    // Quests q77: the leader's Uninvite / Promote are secure cells that ask first too
                    q.secure?.let { col -> return Do.Secure(col, q.text, q.secureRow) }
                    return Do.Run(q.id ?: return Do.None, q.text)
                }
            }
            return Do.None
        }
        val rows = rows()
        when (k) {
            "PAD2" -> {
                if (path.isEmpty()) { close(); return Do.Close }
                path.removeAt(path.size - 1); sels.removeAt(sels.size - 1)
                return Do.None
            }
            "PADDUP", "PADDDOWN" -> {
                val step = if (k == "PADDDOWN") 1 else -1
                var i = sel + step
                while (i in rows.indices && rows[i].title) i += step
                if (i in rows.indices) sels[sels.size - 1] = i
                return Do.None
            }
            "PAD1" -> {
                val e = rows.getOrNull(sel) ?: return Do.None
                if (e.title) return Do.None
                if (!e.enabled) return Do.Refused("Not available now")
                if (e.sub != null) {
                    if (e.sub.none { !it.title }) return Do.Refused("Nothing in it now")
                    path.add(sel); sels.add(firstStop(e.sub, 0))
                    return Do.None
                }
                if (!runs) return Do.Refused("Not available yet")
                if (e.secure != null && e.confirm != null) { asking = e; askSel = 1; return Do.None }   // q77: a secure entry that asks
                e.secure?.let { col -> close(); return Do.Secure(col, e.text, e.secureRow) }
                if (e.id == null && e.app != null) { close(); return Do.Run(-1, e.text, e.app) }
                val id = e.id ?: return Do.Refused("Not available yet")
                if (e.confirm != null) { asking = e; askSel = 1; return Do.None }     // the game asks first: No is where the cursor starts
                close()
                return Do.Run(id, e.text, e.app)
            }
        }
        return Do.None
    }

    companion object {
        /**
         * Entries run (q43: the add-on does each with the game's plain engine call, never Blizzard's menu code, after test10's taint;
         * Focus through its secure row). False = the menu shows read-only, every entry saying "Not available yet".
         */
        const val RUNS = true

        /** an entry's id as the add-on's two digit taps: the first digit's column, then the second's (Quests.lua q41: 33 - digit).
         *  Equal digits (0, 9, ..., 63) tap one cell twice: TapBridge spaces them (TapSpacing.ROWS holds GuestPad.ROW), else TapPad's
         *  0.25 s repeat guard drops the second and the run never starts (fix/abandon-runs, Quests q70) */
        fun digitCols(id: Int): List<Int> = listOf(33 - (id / 8) % 8, 33 - id % 8)

        /** how long after a run its refusal still names the entry (Quests q70 answers within RUN_WAIT 2 s, a re-resolved run at once) */
        const val RUN_NAME_MS = 5_000L

        /** fix/abandon-runs (the user: Abandon Pet "Nothing after Yes"): a refused run's short note - the entry's label (when the run
         *  went out less than [RUN_NAME_MS] ago) and the add-on's reason ("Release: In combat"); never silent */
        fun refusalLine(text: String?, sentAt: Long, now: Long, why: String?): String {
            val w = why?.trim().orEmpty().ifEmpty { "The game did not do it" }
            val t = text?.trim().orEmpty()
            return if (t.isEmpty() || now - sentAt > RUN_NAME_MS || now < sentAt) w else "$t: $w"
        }

        /** Party mode's menu (q49 which = PARTY): Inspect is greyed (Blizzard's InspectUnit taints) */
        val PARTY_GREY = setOf("Inspect", "InspectUnit")

        fun parse(a: JSONArray?, greyKeys: Set<String> = emptySet()): List<Entry> {
            if (a == null) return emptyList()
            val out = ArrayList<Entry>(a.length())
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val t = o.optString("t", "")
                if (t.isEmpty()) continue
                val k = o.optString("k", "").ifEmpty { null }
                val grey = k != null && k in greyKeys || greyKeys.isNotEmpty() && t in greyKeys
                out.add(Entry(t, if (o.has("i")) o.optInt("i") else null, o.optInt("en", 1) == 1 && !grey,
                    if (o.has("ck")) o.optInt("ck") == 1 else null, o.optInt("ttl", 0) == 1,
                    if (o.has("sub")) parse(o.optJSONArray("sub"), greyKeys) else null,
                    o.optString("cf", "").ifEmpty { null }, if (o.has("sc")) o.optInt("sc") else null,
                    o.optString("scr", "").ifEmpty { "pfocus" }, o.optString("ap", "").ifEmpty { null }, k,
                    o.optInt("ic", 0).takeIf { it > 0 },
                    if (o.has("au")) o.optInt("au").coerceIn(0, 1) else null, o.optInt("as", 0).takeIf { it in 1..10 },
                    if (o.has("ac")) o.optInt("ac") else null, o.optString("wy", "").ifEmpty { null }))
            }
            return out
        }
    }
}

package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * QUEST LOG FULL (Interact i175; the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that
 * pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that
 * are low level"): the add-on's doc.qfull read for InteractView's screen, pure (the JVM tests run it). The add-on sorts (grey first, then
 * the level against the player's); this only reads: the rows with the game's difficulty tier (HomeQuests.tier, the Quests room's rule),
 * a row's progress hint, the strip's words after an abandon. i176 (the user's pick: "Confirm like delete-item"): the abandon is A HELD
 * 1 s on the quest, Make Space's hold - the add-on's hold (which row) and its count of short presses (the hint) are read here.
 */
object QuestFull {
    const val TITLE = "Quest log full"
    /** the strip's button (Make Space's "Hold to delete") and the hint a short press shows */
    const val HOLD = "Hold to abandon"
    val HINT: String get() = Glyphs.say("Hold %s to abandon", "a")
    /** Make Space's hold: a finger or A held this long abandons */
    const val HOLD_MS = 1000L
    /** the hint stays this long after a short press */
    const val HINT_MS = 2500L

    enum class Said { STILL, GONE, DONE }

    data class Row(val id: Int, val title: String, val level: Int?, val tier: QuestTier, val zone: String, val hint: String,
                   val ready: Boolean, val failed: Boolean, val slot: Int)

    data class Screen(val questId: Int?, val questTitle: String?, val npc: String?, val via: String, val count: Int, val max: Int?,
                      val rows: List<Row>, val kept: Int, val holdId: Int?, val hint: Int, val waitTitle: String?,
                      val said: Said?, val saidTitle: String?, val windowOpen: Boolean, val combat: Boolean, val back: Int,
                      /** the quest whose abandon is under way (the add-on's wait), fix/hold-delete-anim: its burn plays from then */
                      val waitId: Int? = null)

    private fun str(o: JSONObject?, k: String): String? = if (o != null && o.has(k) && !o.isNull(k)) o.optString(k).ifEmpty { null } else null
    private fun int(o: JSONObject?, k: String): Int? = if (o != null && o.has(k) && !o.isNull(k)) o.optInt(k) else null

    /** a row's small progress hint: ready / failed, the next objective as the game words it, else done of all */
    fun hint(o: JSONObject): String {
        if (o.optBoolean("ready")) return "Ready to turn in"
        if (o.optBoolean("failed")) return "Failed"
        str(o, "step")?.let { return it }
        val ob = o.optJSONArray("ob")
        if (ob != null && ob.length() >= 2 && ob.optInt(1) > 0) return "${ob.optInt(0)} of ${ob.optInt(1)} objectives done"
        return ""
    }

    fun parse(o: JSONObject): Screen {
        val plv = int(o, "plv")
        val triv = int(o, "trivRange") ?: 5
        val rows = ArrayList<Row>()
        o.optJSONArray("list")?.let { a ->
            for (i in 0 until a.length()) {
                val r = a.optJSONObject(i) ?: continue
                val lv = int(r, "lv")
                rows += Row(r.optInt("id"), str(r, "title") ?: "Quest ${r.optInt("id")}", lv, HomeQuests.tier(lv, plv, triv, r.optBoolean("triv")),
                    str(r, "zone") ?: "", hint(r), r.optBoolean("ready"), r.optBoolean("failed"), int(r, "slot") ?: -1)
            }
        }
        val q = o.optJSONObject("quest")
        val said = o.optJSONObject("said")
        val act = o.optJSONObject("act")
        return Screen(int(q, "id"), str(q, "title"), str(o, "npc"), str(o, "via") ?: "ours", o.optInt("n", rows.size), int(o, "max"),
            rows, o.optInt("kept", 0), idOf(str(o.optJSONObject("hold"), "id")), o.optInt("hint", 0), str(o.optJSONObject("wait"), "title"),
            when (str(said, "k")) { "still" -> Said.STILL; "gone" -> Said.GONE; "done" -> Said.DONE; else -> null }, str(said, "title"),
            o.optBoolean("open"), o.optBoolean("combat"), int(act, "back") ?: -1, int(o.optJSONObject("wait"), "id")?.takeIf { it > 0 })
    }

    /** the log is still at the game's limit (unknown limit: as full, the game said so) */
    fun full(s: Screen): Boolean = s.max == null || s.count >= s.max

    fun countLine(s: Screen): String = if (s.max != null) "${s.count} of ${s.max} quests" else "${s.count} quests"

    /** a row's command ("qfdel <id>": the controller's cursor, the hold, the row's cell) -> the quest id */
    fun idOf(cmd: String?): Int? = cmd?.takeIf { it.startsWith("qfdel ") }?.removePrefix("qfdel ")?.toIntOrNull()

    fun waiting(s: Screen): Boolean = s.waitTitle != null

    /** the abandon is over and there is nothing left to do here: Okay closes */
    fun done(s: Screen): Boolean = s.said == Said.GONE || s.said == Said.DONE

    fun stripLine(s: Screen): String = when {
        s.waitTitle != null -> "Abandoning ${s.waitTitle}..."
        s.said == Said.STILL -> "${s.saidTitle ?: "The quest"} is still in your quest log"
        s.said == Said.GONE -> if (s.npc != null && s.questTitle != null)
            "Abandoned ${s.saidTitle ?: "the quest"}. Talk to ${s.npc} again to accept ${s.questTitle}"
            else "Abandoned ${s.saidTitle ?: "the quest"}. Talk to the quest giver again to accept the quest"
        s.said == Said.DONE -> "Abandoned ${s.saidTitle ?: "the quest"}."
        else -> "Choose a quest to abandon to make room"
    }

    /** the row the controller's cursor is on ("qfdel <id>"), -1 for none */
    fun rowOf(s: Screen, cur: String?): Int {
        val id = idOf(cur) ?: return -1
        return s.rows.indexOfFirst { it.id == id }
    }
}

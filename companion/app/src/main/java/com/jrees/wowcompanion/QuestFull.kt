package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * QUEST LOG FULL (Interact i175; the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that
 * pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that
 * are low level"): the add-on's doc.qfull read for InteractView's screen, pure (the JVM tests run it). The add-on sorts (grey first, then
 * the level against the player's) and arms; this only reads: the rows with the game's difficulty tier (HomeQuests.tier, the Quests
 * room's rule), a row's progress hint, the box's question about the quest the ADD-ON armed, the strip's words after an abandon.
 */
object QuestFull {
    const val TITLE = "Quest log full"

    enum class Said { STILL, GONE, DONE }

    data class Row(val id: Int, val title: String, val level: Int?, val tier: QuestTier, val zone: String, val hint: String,
                   val ready: Boolean, val failed: Boolean, val slot: Int)

    data class Screen(val questId: Int?, val questTitle: String?, val npc: String?, val via: String, val count: Int, val max: Int?,
                      val rows: List<Row>, val kept: Int, val askId: Int?, val askTitle: String?, val waitTitle: String?,
                      val said: Said?, val saidTitle: String?, val windowOpen: Boolean, val combat: Boolean,
                      val yes: Int, val no: Int, val back: Int)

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
        val ask = o.optJSONObject("ask")
        val said = o.optJSONObject("said")
        val act = o.optJSONObject("act")
        return Screen(int(q, "id"), str(q, "title"), str(o, "npc"), str(o, "via") ?: "ours", o.optInt("n", rows.size), int(o, "max"),
            rows, o.optInt("kept", 0), int(ask, "id"), str(ask, "title"), str(o.optJSONObject("wait"), "title"),
            when (str(said, "k")) { "still" -> Said.STILL; "gone" -> Said.GONE; "done" -> Said.DONE; else -> null }, str(said, "title"),
            o.optBoolean("open"), o.optBoolean("combat"), int(act, "yes") ?: -1, int(act, "no") ?: -1, int(act, "back") ?: -1)
    }

    /** the log is still at the game's limit (unknown limit: as full, the game said so) */
    fun full(s: Screen): Boolean = s.max == null || s.count >= s.max

    fun countLine(s: Screen): String = if (s.max != null) "${s.count} of ${s.max} quests" else "${s.count} quests"

    /** the box's question: the quest the add-on armed, by its own name */
    fun askLine(s: Screen): String = "Abandon ${s.askTitle ?: rows(s, s.askId)?.title ?: "this quest"}?"

    /** the armed quest's colour (its row's), the plain one when it has no row */
    fun askTier(s: Screen): QuestTier = rows(s, s.askId)?.tier ?: QuestTier.UNKNOWN

    private fun rows(s: Screen, id: Int?): Row? = s.rows.firstOrNull { it.id == id }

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

    /** the row the controller's cursor is on ("qfask <id>"), -1 for none */
    fun rowOf(s: Screen, cur: String?): Int {
        val id = cur?.removePrefix("qfask ")?.takeIf { cur.startsWith("qfask ") }?.toIntOrNull() ?: return -1
        return s.rows.indexOfFirst { it.id == id }
    }
}

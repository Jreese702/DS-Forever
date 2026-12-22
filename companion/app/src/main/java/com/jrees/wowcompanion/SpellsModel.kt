package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * The Spells room's data: the addon's `spells` document (WowCompanionSpells s1) turned into the book the
 * way THIS client's own window (PlayerSpellsFrame, camelot) shows it. Pure logic, no drawing, so
 * tools/spells_test runs the real file off the device.
 *
 * What the game does, read from blizzard_playerspells (2026-09-28), and mirrored here:
 * - tabs: one per skill line that is not hidden, in the game's order (General first), then Pet while a pet
 *   with a book is out;
 * - filter: passives hidden when the player's own setting says so, lower ranks hidden unless "show all
 *   ranks" is on, and with a controller the flyout is shown and the loose spells inside it are not;
 * - a spell not yet known is "Available at level N" above the player's level, "Trainable" at or below it.
 */
object SpellsModel {

    enum class Kind { SPELL, FUTURE, PET_ACTION, FLYOUT, OTHER }
    enum class Status { KNOWN, LEVEL, TRAINABLE }

    data class Entry(
        val slot: Int,
        val pet: Boolean,
        val kind: Kind,
        val actionId: Int,
        val spellId: Int?,
        val name: String,
        val rank: String?,          // the game's sub-name: "Rank 2", "Racial"; null when none
        val icon: Int,              // fileID, 0 when unknown
        val passive: Boolean,
        val lowRank: Boolean,
        val flyoutMember: Boolean,
        val levelLearned: Int?,     // only for a spell not known yet
        val line: Int?,
        val desc: String?,
        val castMs: Int?,           // 0 = instant; null = unknown
        val rangeMin: Int?,         // yards; null = none
        val rangeMax: Int?,
        val cost: List<Cost>,
        val reagents: Need? = null,
        val tools: Need? = null,
        val bars: List<Int>,        // action-bar storage slots holding it
        val pad: List<PadSlot>,     // the same slots that are controller buttons, named
        val autoCastAllowed: Boolean,
        val autoCastOn: Boolean,
        val padColumn: Int?,        // an OLDER add-on's tap-pad column of row `spells` that opens Bind for it (before Book b38)
        val prof: String? = null,   // s3: a PROFESSION's spell (the game's Professions book), the profession's name; it closes the General tab
        /** Book b38 (b-druid-forms-bind): the spell's NUMBER on the `spells` row's two taps (its group, then its offset); see [bindCells] */
        val padNumber: Int? = null,
        /** Spells s10 (#234, the user: "build it"): a PET's entry that is one of its commands (Attack, Follow, Stay, a stance): never bound */
        val command: Boolean = false,
        /** Spells s10: a pet's SPELL the Bind box takes (not a passive, not a command); false from an older add-on (it bound no pet spell) */
        val petBind: Boolean = false,
        /** Spells s10: the pet's spell is on the pet bar (the game's own "not missing from the bars" for a pet action) */
        val onPetBar: Boolean = false,
    )

    /** Who holds the controller for the Spellbook, and where the gold glow is (`spellsctl`, addon Book.lua). */
    data class Ctl(
        val on: Boolean,
        val via: String?,           // "button" (the game's Spellbook button) or "touch"
        val line: Int?,             // the tab, as the skill line's index
        val page: Int,
        val pages: Int,
        val idx: Int,               // 1-based on the page, row by row
        val onTabs: Boolean,        // the glow is on the tab row
        val selected: Int?,         // the spell under the glow
        val binding: Int?,          // the spell the Bind box waits for, when it is open
        val note: String?,
        val mode: String = "book",  // "book", "bind" (the box waits), "result" (the box shows the answer), "confirm" (Book b42: A keeps, B undoes)
        val talentsPage: Boolean = false,   // the controller drives the room's Talents page (Book.lua b3 `pg`)
        val legacyPage: Boolean = false,    // feat/legacy-room: the controller drives the Legacy room's page (Book.lua b104 `pg` "legacy")
        val backSelect: Boolean = false,    // the box's way back is SELECT (capture v4; the user 2026-09-30), B a place for a spell
        val ctrlTab: Boolean = false,       // the book's CONTROLLER TAB is lit or entered (Book.lua b4 `ctrl`)
        val croom: Boolean = false,         // b17: the hold is the CONTROLLER ROOM's (its own room on Home's bar), not the Spellbook's
        val tog: Int? = null,               // b17: the controller's cursor on the room's toggles row (b20: 1 toolbar, [radial], combat, attack)
        val tn: Int? = null,                // b20: presses of A on the Radial plate since the room opened (the app flips its setting)
        val pn: Int? = null,                // b33: presses of X there (the wheels' PICK, A / Release: the app flips that setting)
        val rank: Int? = null,              // b23: the rank on show, its place in the spell's rank family (1 = the highest); null = no family
        val ranks: Int? = null,             // b23: how many ranks the family has
        val bindFight: Boolean = false,     // b37: the Bind box puts the spell on the In combat layout (b-bind-combat-toggle)
        val bindForm: Int? = null,          // b43: the In combat bind goes to this form's own set (its spell id); null = the caster's
        val bindCb: Int? = null,            // b56 (GitHub #43 cb3): the Bind box's Cast bar tab is shown, its cursor on this slot (1-8, cb6)
        val bindCbFight: Boolean = false,   // b70: that tab is In combat + Tap to cast (the bar's in-combat layer)
        val bindParty: Boolean = false,     // b71: the Party mode situation, its controller (`bpm`)
        val bindCbParty: Boolean = false,   // b71: the Party mode situation, its bar (`bcp`: the bar's party layer)
        val cbOn: Int? = null,              // b70: A on a Tap to cast tab with the bar Off, counted (the app turns the bar on)
        val bindSel: Int? = null,           // Book b89 (fix/hold-tweaks): Select in the Bind box, counted (the app: controller <-> bar)
        /** Book b59 (the user, 2026-11-13: "when doing bind to a button from bags it should open the normal spell binding menu"): the box
         *  is open for this BAG ITEM (hosted by the Bags room: `via` "bags"); null = a spell's box */
        val bindItem: BoxItem? = null,
    ) {
        val bindOpen get() = binding != null
        /** Book b59: a hosted box (Bags holds the controller and hands it the presses); Book b63: the Macros room hosts one too;
         *  bags-gear1 (Character c19): the Character room hosts one for a worn piece with a use effect */
        val hosted get() = via == "bags" || via == "macros" || via == "character"
    }

    /** Book b59: the bag item a Bind box is for: its id, name and icon (a fileID, 0 = unknown); Book b63: [mac] = one of the player's
     *  macros (id = its index, the name the player's own) */
    data class BoxItem(val id: Int, val name: String, val icon: Int, val mac: Boolean = false)

    /** The answer to a Bind press (`spellsack`). [why]: "combat", "reserved", "unknown", "failed". */
    data class BindResult(val spellId: Int, val ok: Boolean, val why: String?, val pad: PadSlot?,
                          /** b37: it went on as that button's FIGHT spell (no game slot of its own: storage 0) */
                          val fight: Boolean = false,
                          /** Book b59: the box was a bag item's ([spellId] is the item's id) */
                          val item: Boolean = false,
                          /** Book b59 (issue #213's rule): the press CLEARED the item from that button (it was on it already) */
                          val cleared: Boolean = false,
                          /** Book b78 HOLD TO CAST: the button was HELD, so the spell went on as its hold spell (no game slot) */
                          val hold: Boolean = false)

    fun parseCtl(msg: JSONObject): Ctl? {
        if (msg.optString("type") != "spellsctl") return null
        val c = msg.optJSONObject("ctl") ?: return null
        return Ctl(
            on = c.optBoolean("on", false),
            via = c.optString("via", "").takeIf { it.isNotEmpty() },
            line = c.optInt("line", 0).takeIf { it > 0 },
            page = c.optInt("page", 1).coerceAtLeast(1),
            pages = c.optInt("pages", 1).coerceAtLeast(1),
            idx = c.optInt("idx", 1).coerceAtLeast(1),
            onTabs = c.optBoolean("tabs", false),
            selected = c.optInt("sel", 0).takeIf { it > 0 },
            binding = if (c.optString("mode") == "bind") c.optInt("bind", 0).takeIf { it > 0 } else null,
            bindForm = c.optInt("bform", 0).takeIf { it > 0 },
            bindCb = c.optInt("bcb", 0).takeIf { it in 1..CastStripModel.SLOTS },
            bindCbFight = c.optInt("bcf", 0) == 1,
            bindParty = c.optInt("bpm", 0) == 1, bindCbParty = c.optInt("bcp", 0) == 1,
            cbOn = if (c.has("cbon")) c.optInt("cbon", 0) else null,
            bindSel = if (c.has("bsel")) c.optInt("bsel", 0) else null,
            note = c.optString("note", "").takeIf { it.isNotEmpty() },
            mode = c.optString("mode", "book").ifEmpty { "book" },
            talentsPage = c.optString("pg", "book") == "talents",
            legacyPage = c.optString("pg", "book") == "legacy",
            backSelect = c.optString("bk", "") == "select",
            ctrlTab = c.optBoolean("ctrl", false),
            croom = c.optBoolean("croom", false),
            tog = c.optInt("tog", 0).takeIf { it in 1..4 },
            tn = if (c.has("tn")) c.optInt("tn", 0) else null,
            pn = if (c.has("pn")) c.optInt("pn", 0) else null,
            rank = c.optInt("rk", 0).takeIf { it > 0 },
            ranks = c.optInt("rks", 0).takeIf { it > 1 },
            bindFight = c.optBoolean("bf", false),
            bindItem = c.optJSONObject("bitem")?.let { bi ->
                val id = bi.optInt("id", 0)
                if (id > 0) BoxItem(id, bi.optString("n", ""), bi.optInt("i", 0), mac = bi.optBoolean("mac", false)) else null
            },
        )
    }

    /** issues #18 / #20 / #31 ("Trying to bind an attack, doesnt show up on bottom screen"; "Any modifier key binding doesn't work"; "i cant
     *  bind new spells to anything"): the reports carried no word of what the Bind box did, so every bind answer is one log line: the
     *  answer, where it went, how the add-on read the triggers (probe src / pad / padSrc / game / slotSrc / shift) and what the app's
     *  own controller reader saw ([app]: raw ms since LT / RT were last held, and the set held within [APP_TRIG_WINDOW_MS] before the ack,
     *  or "app reader off" when the Cast room's reader has the pad). Raw numbers, no verdict: the ack arrives after the press */
    data class AppTrig(val readerOn: Boolean, val ltAgoMs: Long?, val rtAgoMs: Long?)
    const val APP_TRIG_WINDOW_MS = 1500L

    /** a refusal the add-on's box keeps waiting after (Book.lua b50 bindPress: reserved / unsure / form-unknown / dpad bar): the player
     *  presses again, so the new-spell flow must not go Home on it. Every other answer ends the box */
    fun bindFinal(r: BindResult): Boolean = r.ok || r.why !in setOf("reserved", "unsure", "form-unknown", "dpad bar")

    /** the new-spell flow's Bind box, step by step. The user (2026-11-12, "Wait for keep/undo"): after a bind took, the box asks keep /
     *  undo (Book b42 mode "confirm"); the flow must not go Home meanwhile, only once the player keeps it or the box closes.
     *  WAIT = the box waits for a button (keep going, no timeout of its own); CONFIRM = a bind took, the box's answer is coming / asking
     *  keep or undo (the app arms a timeout); DONE = the box is over (go Home as before) */
    enum class BindStep { WAIT, CONFIRM, DONE }

    /** a bind answer (spellsack op "bind"): one that took waits for the box's keep / undo (or its 1.5 s result close); a refusal the box
     *  keeps waiting after waits; any other refusal ends it */
    fun bindStepAck(r: BindResult): BindStep = when { r.ok -> BindStep.CONFIRM; bindFinal(r) -> BindStep.DONE; else -> BindStep.WAIT }

    /** a spellsctl while the flow's box is open; [confirming] = a bind took and keep / undo is awaited. null = no change. The add-on's
     *  own notes (Book b42): bind-kept / bind-cancel / result-closed end it; bind-undone puts the box back to waiting for a button
     *  ("b removes it and let's you keep binding"). While confirming, the controller let go or the box back on the book (any other
     *  close) also ends it */
    fun bindStepCtl(c: Ctl, confirming: Boolean): BindStep? = when {
        c.note == "bind-kept" || c.note == "bind-cancel" || c.note == "result-closed" -> BindStep.DONE
        c.note == "bind-undone" -> BindStep.WAIT
        confirming && (!c.on || c.mode == "book") -> BindStep.DONE
        else -> null
    }

    fun bindLogLine(msg: JSONObject, app: AppTrig): String {
        val p = msg.optJSONObject("pad")
        val pr = msg.optJSONObject("probe")
        fun o(j: JSONObject?, k: String): String = if (j != null && j.has(k) && !j.isNull(k)) j.opt(k).toString() else "-"
        fun recent(a: Long?) = a != null && a <= APP_TRIG_WINDOW_MS
        val appLt = recent(app.ltAgoMs); val appRt = recent(app.rtAgoMs)
        val appSet = when { appLt && appRt -> 4; appRt -> 3; appLt -> 2; else -> 1 }
        val ok = msg.optBoolean("ok", false)
        val head = if (ok) "ok" else "refused ${msg.optString("why", "failed").ifEmpty { "failed" }}"
        val at = if (p == null) "-" else "s=${o(p, "s")} pg=${o(p, "pg")} b=${o(p, "b")} p=${o(p, "p")}${if (p.optBoolean("fight", false)) " fight" else ""}"
        val appPart = if (!app.readerOn) "app reader off"
            else "app lt=${app.ltAgoMs?.let { "${it}ms" } ?: "-"} rt=${app.rtAgoMs?.let { "${it}ms" } ?: "-"} recent set=$appSet"
        return "spells bind: ${msg.optString("v", "?")} id=${msg.optInt("id", 0)} $head at $at; read src=${o(pr, "src")} pad=${o(pr, "pad")} " +
            "padSrc=${o(pr, "padSrc")} game=${o(pr, "game")} over=${o(pr, "over")} slotSrc=${o(pr, "slotSrc")} shift=${o(pr, "shift")} " +
            "held=${o(pr, "held")}; $appPart"
    }

    fun parseBind(msg: JSONObject): BindResult? {
        if (msg.optString("type") != "spellsack" || msg.optString("op") != "bind") return null
        val id = msg.optInt("id", 0).takeIf { it > 0 } ?: return null
        val p = msg.optJSONObject("pad")
        val pad = p?.let {
            val st = it.optInt("s", 0); val pg = it.optInt("pg", 0); val b = it.optInt("b", 0); val ps = it.optInt("p", 0)
            val fight = it.optBoolean("fight", false)                       // b37: an In combat bind has no game slot
            val hold = it.optBoolean("hold", false)                         // Book b78: a hold spell has none either
            // Book b57: L3 / R3 (9 / 10) have no bar slot (PadMap m157: the stick's own button)
            if ((st > 0 || fight || hold || PadMapModel.isStick(ps)) && pg in 1..3 && b in 1..4 && ps in 1..10) PadSlot(st, pg, b, ps) else null
        }
        val ok = msg.optBoolean("ok", false) && pad != null
        return BindResult(id, ok, if (ok) null else msg.optString("why", "failed").ifEmpty { "failed" }, pad,
            p?.optBoolean("fight", false) == true, item = msg.optBoolean("item", false), cleared = ok && msg.optBoolean("clr", false),
            hold = ok && p?.optBoolean("hold", false) == true)
    }

    /**
     * A controller-bar slot, named the way the game's own diagram does (actionbindingutil.lua): [page] 1..3,
     * [bar] 1 = no trigger, 2 = LT, 3 = RT, 4 = LT + RT, [pos] 1..4 = D-pad left / up / right / down,
     * 5..8 = the face buttons left / top / right / bottom by POSITION (the Cast room's layout names them).
     */
    data class PadSlot(val storage: Int, val page: Int, val bar: Int, val pos: Int, val form: String? = null)

    /** A reagent or tool line in the game's own words ("Reagents: Soul Shard"); [missing] = the game writes it red. */
    data class Need(val text: String, val missing: Boolean)

    /** One power cost: [amount] (null when only a percentage), [token] the game's power token ("MANA", "FOCUS"). */
    data class Cost(val amount: Int?, val minAmount: Int?, val percent: Double?, val perSec: Double?, val type: Int?, val token: String?)

    /** [prof]: s5, the room's own Professions line (k 100), sent after the class's lines (the user 2026-10-07: "instead of putting professions on a second page of general, give those buttons their own tab") */
    data class Line(val index: Int, val name: String, val icon: Int, val hidden: Boolean, val prof: Boolean = false)

    /** [sect]: in the General tab, how many entries come before the PROFESSIONS, which start on a page of their own (null = none) */
    data class Tab(val key: String, val name: String, val icon: Int, val entries: List<Entry>, val sect: Int? = null, val prof: Boolean = false)

    data class News(val nid: Int, val spellId: Int, val line: Int?, val at: Double?)
    data class Pushed(val nid: Int, val spellId: Int, val slot: Int?, val page: Int?, val at: Double?)
    /** Spells s8 (PadMap m143, the user 2026-11-12: a prompt to rank up spells already on a bar): a just-learned TOP rank [spellId] whose
     *  lower ranks sit on [count] buttons (bars, the spell radial, In-combat entries) an A would upgrade; [kept] = picked lower on purpose */
    data class RankUp(val spellId: Int, val count: Int, val kept: Int)

    data class Book(
        val version: String,
        val level: Int,
        val hidePassives: Boolean,
        val showAllRanks: Boolean,
        val combat: Boolean,
        val lines: List<Line>,
        val items: List<Entry>,
        val petName: String?,
        val petIcon: Int,
        val petHasBook: Boolean,
        val petItems: List<Entry>,
        val news: List<News>,
        val pushed: List<Pushed>,
        val introOff: Boolean?,     // null = the client could not say
        val secret: Int,
        val threw: Int,
        val pad: JSONObject? = null, // the tap pad's geometry (TapBridge aims row `spells` with it)
        /** Book b12 (s2): the room's way in and out on the `spells` row: "open" (the Spellbook face), "topen" (the Talents face),
         *  "close" -- secure clicks on the game's own buttons; empty from an older addon */
        val win: Map<String, Int> = emptyMap(),
        /** Spells s8: the rank-up candidates among the news (empty from an older add-on: no rank-up prompt then) */
        val rankUps: List<RankUp> = emptyList(),
    )

    /** The `spells` message (the whole document, `type` = "spells"); null when it is not one. */
    fun parse(msg: JSONObject): Book? {
        if (msg.optString("type") != "spells") return null
        val s = msg.optJSONObject("s") ?: return null
        val lines = objects(s.optJSONArray("lines")).mapNotNull { o ->
            val k = o.optInt("k", 0)
            if (k <= 0) null else Line(k, o.optString("n", ""), o.optInt("i", 0), o.optBoolean("hide", false), o.optBoolean("prof", false))
        }
        val pet = s.optJSONObject("pet")
        val sec = s.optJSONObject("sec")
        return Book(
            version = msg.optString("v", "?"),
            level = s.optInt("lvl", 0),
            hidePassives = s.optBoolean("pas", false),
            showAllRanks = s.optBoolean("ranks", false),
            combat = s.optBoolean("combat", false),
            lines = lines,
            items = objects(s.optJSONArray("items")).mapNotNull { entry(it, false) },
            petName = pet?.let { p -> p.optString("n", "").takeIf { it.isNotEmpty() } },
            petIcon = pet?.optInt("i", 0) ?: 0,
            petHasBook = pet?.optBoolean("book", false) ?: false,
            petItems = objects(pet?.optJSONArray("items")).mapNotNull { entry(it, true) },
            news = objects(s.optJSONArray("news")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                if (id <= 0) null else News(o.optInt("nid", 0), id, o.optInt("ln", 0).takeIf { it > 0 }, num(o, "at"))
            },
            pushed = objects(s.optJSONArray("pushed")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                if (id <= 0) null else Pushed(o.optInt("nid", 0), id, o.optInt("slot", 0).takeIf { it > 0 },
                    o.optInt("page", 0).takeIf { it > 0 }, num(o, "at"))
            },
            introOff = if (s.has("introOff")) s.optBoolean("introOff", false) else null,
            secret = sec?.optInt("s", 0) ?: 0,
            threw = sec?.optInt("t", 0) ?: 0,
            pad = s.optJSONObject("pad"),
            win = s.optJSONObject("win")?.let { w ->
                // b17: "croom" = the Controller room's own way in (ControllerView.enterRoom); dropping it sent b47 to the old tab fallback
                // b37: "bfon" / "bfoff" the Bind box's Normal / In combat by touch
                // b38: "vb0".."vb12" / "vo0".."vo12" a spell's two taps (bindCells)
                // issue 695: "cast" the Cast pick on `spells`, "tc" the cast cell on `tcast` (castCells)
                // b113: "back" right before a room's own way in: entered again after a loot or NPC window (backCells)
                (listOf("open", "close", "topen", "croom", "bfon", "bfoff", "cast", "tc", "back") + (0 until PV_GROUPS).map { "vb$it" } +
                    (0 until PV_PER).map { "vo$it" }).mapNotNull { k -> if (w.has(k)) w.optInt(k, -1).takeIf { it in 0..39 }?.let { k to it } else null }.toMap()
            } ?: emptyMap(),
            rankUps = objects(s.optJSONArray("rk")).mapNotNull { o ->
                val id = o.optInt("id", 0); val n = o.optInt("n", 0)
                if (id <= 0 || n <= 0) null else RankUp(id, n, o.optInt("kept", 0))
            },
        )
    }

    /** The book's tabs in the game's order, each holding the entries the game would show. */
    fun tabs(book: Book): List<Tab> {
        val out = ArrayList<Tab>()
        for (line in book.lines) {
            if (line.hidden) continue
            // s3: the professions (the game's Professions book) close the General tab, on pages of their own (Book.lua b23 alike)
            val entries = book.items.filter { it.line == line.index && visible(book, it) }.sortedBy { if (it.prof != null) 1 else 0 }
            val before = entries.count { it.prof == null }
            out += Tab("line:${line.index}", line.name, line.icon, entries, before.takeIf { it < entries.size && it > 0 }, prof = line.prof)
        }
        // the game: HasPetSpells() and PetHasSpellbook()
        if (book.petItems.isNotEmpty() && book.petHasBook) {
            out += Tab("pet", book.petName ?: "Pet", book.petIcon, book.petItems.filter { visible(book, it) })
        }
        return out
    }

    // ---------------------------------------------------------------- b23: pages with a section, rank families

    /** how many pages tab [t] fills, [per] entries a page; the professions section starts a page of its own (Book.lua's pagesOf) */
    fun pagesOf(t: Tab, per: Int): Int {
        val n = t.entries.size; val s = t.sect
        if (s == null || s <= 0 || s >= n) return maxOf(1, (n + per - 1) / per)
        return (s + per - 1) / per + (n - s + per - 1) / per
    }

    /** the entries on page [page] of tab [t] (Book.lua's pageSpan) */
    fun pageOf(t: Tab, page: Int, per: Int): List<Entry> {
        val n = t.entries.size; val s = t.sect
        if (s == null || s <= 0 || s >= n) return t.entries.drop((page - 1) * per).take(per)
        val g = (s + per - 1) / per
        return if (page <= g) t.entries.subList(0, s).drop((page - 1) * per).take(per)
               else t.entries.drop(s + (page - g - 1) * per).take(per)
    }

    /** true when page [page] of tab [t] is one of the professions section's */
    fun inSection(t: Tab, page: Int, per: Int): Boolean {
        val s = t.sect ?: return false
        return s in 1 until t.entries.size && page > (s + per - 1) / per
    }

    /** the rank number in a sub-name ("Rank 3"), null without one */
    fun rankNo(s: String?): Int? = s?.let { Regex("(\\d+)").find(it)?.value?.toIntOrNull() }

    /** b23 THE RANK FAMILY of [e] (the user 2026-10-07 picked "B: a rank picker on each spell"): the line's known spells of its name,
     *  the lower ranks too (shown or not), highest first; empty when it has no other rank. Book.lua's `ranks` alike. */
    fun ranksOf(book: Book, e: Entry): List<Entry> {
        if (e.pet || e.kind != Kind.SPELL || e.passive || e.prof != null) return emptyList()
        val f = book.items.filter {
            it.line == e.line && it.name == e.name && it.kind == Kind.SPELL && !it.passive && it.prof == null
        }
        if (f.size < 2) return emptyList()
        return f.sortedWith(compareByDescending<Entry> { rankNo(it.rank) ?: 0 }.thenByDescending { it.slot })
    }

    /** The game's ShouldDisplaySpellBookItem, as it runs with the controller UI on and no search. */
    fun visible(book: Book, e: Entry): Boolean {
        if (book.hidePassives && e.passive) return false
        if (!book.showAllRanks && e.lowRank) return false
        // 2026-11-04 (the user: "it just says Aspect and I cant bind the skill"; picked "List each spell"): a fly-out group is not shown,
        // its members are, each a spell of its own (Book.lua b48 lists the same)
        if (e.kind == Kind.FLYOUT) return false
        return true
    }

    fun status(book: Book, e: Entry): Status = when {
        e.kind != Kind.FUTURE -> Status.KNOWN
        (e.levelLearned ?: 0) > book.level -> Status.LEVEL
        else -> Status.TRAINABLE
    }

    // ---------------------------------------------------------------- what the room writes (UI Art's SPEC 2.3 / 2.4)

    /** The line under an entry's name: the rank, "Passive", or the game's own words for a spell not known yet
     *  ("Level %d" = SPELLBOOK_AVAILABLE_AT, "See your trainer" = SPELLBOOK_TRAINABLE). null when there is none. */
    fun sub(book: Book, e: Entry): String? = when (status(book, e)) {
        Status.LEVEL -> "Level ${e.levelLearned}"
        Status.TRAINABLE -> "See your trainer"
        // s3: a profession's spell says its profession ("Find Minerals" - Mining), unless it IS the profession ("First Aid" - its rank)
        Status.KNOWN -> if (e.prof != null && e.prof != e.name) e.prof else e.rank ?: if (e.passive) "Passive" else null
    }

    /** false for a KNOWN spell on no bar at all (the game's gold glow). A keyboard-only slot is still "on a bar". */
    fun onBar(book: Book, e: Entry): Boolean =
        if (e.pet) !bindable(book, e) || e.onPetBar || e.bars.isNotEmpty()
        else e.kind == Kind.FLYOUT || status(book, e) != Status.KNOWN || e.passive || e.bars.isNotEmpty()
    // (a flyout is not bound in the first build: it never glows. Spells s10: a pet's SPELL glows like the game's when it is on no bar
    // and not on the pet bar - the game's GetActionBarStatusForPetAction; a command, a passive, an older add-on's pet entry never)

    /** A pet's spell and auto-cast, as the kit draws it (UiKit.spell / bookEntry `autoCast`): 0 = it cannot cast itself, 1 = it may
     *  (the game's quiet gold corners), 2 = it does (bright corners and the ring). Hunter pets and warlock demons alike. */
    fun autoCast(e: Entry): Int = when {
        !e.pet || !e.autoCastAllowed -> 0
        e.autoCastOn -> 2
        else -> 1
    }

    /** Bind is offered for a known, active spell of the player's own book, and (Spells s10 / Book b63, #234: "build it") for a pet's
     *  SPELL - never its passives, never its commands (Attack / Follow / Stay have their homes: the Controller room's Extra tab) */
    fun bindable(book: Book, e: Entry): Boolean =
        if (e.pet) e.petBind && !e.passive && !e.command && e.spellId != null
        else e.kind == Kind.SPELL && !e.passive

    /** Spells s10: the Pet tab's line as the add-on's controller reports it (`spellsctl` line), the room's "pet" tab */
    const val PET_LINE = 101

    /** the room's tab key for the add-on's `line` (Book b63: 101 = the Pet tab) */
    fun tabKeyOfLine(line: Int): String = if (line == PET_LINE) "pet" else "line:$line"

    /**
     * THE TAPS THAT OPEN BIND FOR [e] by touch on the `spells` row (b-druid-forms-bind, a player: "they don't have the ability to bind
     * change form as a druid"). Book b38: a fresh GROUP pick then the OFFSET of the spell's number, ONE batch (one column per spell ran
     * out at 26: a druid's forms had none and the touch did nothing). An older add-on's own column still works; null = no touch way.
     */
    fun bindCells(book: Book, e: Entry): List<Pair<String, Int>>? {
        e.padNumber?.let { n ->
            val g = book.win["vb${n / PV_PER}"]; val k = book.win["vo${n % PV_PER}"]
            if (g != null && k != null) return listOf("spells" to g, "spells" to k)
        }
        return e.padColumn?.let { listOf("spells" to it) }
    }
    /**
     * Issue 695 CAST FROM THE SPELLBOOK (a player: portals and teleports from the book, outside of combat): ONE batch - the Cast pick on
     * `spells`, the spell's own taps ([bindCells]: they ARM the add-on's cast cell with it instead of opening Bind), then the cast cell on
     * `tcast` (its tap casts it: one finger press, one cast). A known, active spell of the player's own (never a pet's); null = no Cast
     * (an older add-on without the cells, or a spell that cannot be cast this way)
     */
    fun castCells(book: Book, e: Entry): List<Pair<String, Int>>? {
        val pick = book.win["cast"] ?: return null
        val cell = book.win["tc"] ?: return null
        if (e.pet || status(book, e) != Status.KNOWN || !bindable(book, e)) return null
        val spell = bindCells(book, e) ?: return null
        return listOf("spells" to pick) + spell + listOf("tcast" to cell)
    }

    /** Book b113: the word before a room's own way in - the room stayed on screen under a loot or NPC window (RoomBack), so its cursor comes
     *  back to its place. Empty for an ordinary opening and with an older add-on: the room starts as ever */
    fun backCells(win: Map<String, Int>?, back: Boolean): List<Pair<String, Int>> =
        win?.get("back")?.takeIf { back }?.let { listOf("spells" to it) } ?: emptyList()

    /** Book b38: thirteen groups of thirteen numbers (the row's 26 free columns) */
    private const val PV_GROUPS = 13
    private const val PV_PER = 13

    /** The Controller tab's Spells list: the book's spells that can go on a button, in the book's own order, each once (the addon's
     *  `spellsBindableList` walks the same lines the same way; the controller's row is matched by spell id). */
    fun tabSpells(book: Book): List<Entry> =
        tabs(book).flatMap { it.entries }.filter { status(book, it) == Status.KNOWN && bindable(book, it) }.distinctBy { it.spellId ?: it.actionId }

    /** p11 / p14 (the user 2026-10-07: "in the controller menu, when assigning a spell, the spell menu needs some tabs. start on spells, then general (including professions), then extra"): the chooser's Spells tab ([general] false: the class's lines) or its General tab (true: the book's
     *  General line, its professions too). The addon's rows split the same way (Book b24 `gen`). */
    fun tabSpells(book: Book, which: String): List<Entry> =
        tabs(book).filter { t -> when (which) { "general" -> t.key == "line:1"; "professions" -> t.prof; else -> t.key != "line:1" && !t.prof } }
            .flatMap { it.entries }
            .filter { status(book, it) == Status.KNOWN && bindable(book, it) }.distinctBy { it.spellId ?: it.actionId }

    /** The tooltip's first line: "15 Mana   100 yd range   Instant" (three spaces between the parts, SPEC 2.4). */
    fun facts(e: Entry): String? {
        val parts = ArrayList<String>()
        e.cost.firstOrNull()?.let { c ->
            val word = when (c.token) {
                "MANA" -> "Mana"; "RAGE" -> "Rage"; "ENERGY" -> "Energy"; "FOCUS" -> "Focus"
                "RUNIC_POWER" -> "Runic Power"; null -> null
                else -> c.token.lowercase().replaceFirstChar { it.uppercase() }
            }
            when {
                c.amount != null && c.amount > 0 && word != null -> parts += "${c.amount} $word"
                c.percent != null && c.percent > 0 && word != null -> parts += "${fmt(c.percent)}% of base $word"
            }
        }
        val lo = e.rangeMin; val hi = e.rangeMax
        when {
            hi == null -> {}
            hi <= 5 -> parts += "Melee Range"
            lo != null && lo > 0 -> parts += "$lo - $hi yd range"
            else -> parts += "$hi yd range"
        }
        // a passive has no cast time in the game's tooltip
        if (!e.passive) e.castMs?.let { ms -> parts += if (ms <= 0) "Instant" else "${fmt(ms / 1000.0)} sec cast" }
        return if (parts.isEmpty()) null else parts.joinToString("   ")
    }

    private fun fmt(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

    /** The pad style the Settings room chose, as the kit's glyph sets name it. */
    enum class PadStyle(val prefix: String) { REV("rev"), LTR("ltr"), SHP("shp") }

    /** A controller button as glyph names for `UiKit.pad`: the triggers held (0, 1 or 2) and the button. */
    data class Combo(val triggers: List<String>, val button: String)

    /**
     * [p] drawn as the game names it for the bars. D-pad = the "gen" set; a face button by the KEY the game gives it
     * (position 5 left = PAD3 "x", 6 top = PAD4 "y", 7 right = PAD2 "b", 8 bottom = PAD1 "a"; the PlayStation set's
     * shapes stand for the same keys), in the chosen style. On a Nintendo pad the key "a" is the button printed A.
     */
    fun combo(p: PadSlot, style: PadStyle): Combo {
        val set = style.prefix
        val triggers = when (p.bar) {
            2 -> listOf("${set}_ltrigger"); 3 -> listOf("${set}_rtrigger"); 4 -> listOf("${set}_ltrigger", "${set}_rtrigger")
            else -> emptyList()
        }
        val key = when (p.pos) { 5 -> "x"; 6 -> "y"; 7 -> "b"; 8 -> "a"; else -> null }
        val button = when {
            PadMapModel.isStick(p.pos) -> PadMapModel.stickGlyph(p.pos)          // m150: L3 / R3 (the Controller tab's stick buttons)
            p.pos in 1..4 -> "gen_" + arrayOf("left", "up", "right", "down")[p.pos - 1]
            style == PadStyle.SHP -> "shp_" + mapOf("x" to "square", "y" to "triangle", "b" to "circle", "a" to "cross").getValue(key!!)
            else -> "${set}_$key"
        }
        return Combo(triggers, button)
    }

    /** the two trigger words in a style (Glyphs.name, the one choke point for button words) */
    fun triggerNames(style: PadStyle): Pair<String, String> {
        val set = when (style) { PadStyle.REV -> CastSettings.ButtonLayout.NINTENDO; PadStyle.LTR -> CastSettings.ButtonLayout.XBOX
            PadStyle.SHP -> CastSettings.ButtonLayout.PLAYSTATION }
        return Glyphs.name("ltrigger", set) to Glyphs.name("rtrigger", set)
    }

    /** The trigger names for the Bind box's "which set" line, in the chosen style (SPEC 4). */
    fun heldLine(lt: Boolean, rt: Boolean, style: PadStyle): String {
        val (l, r) = triggerNames(style)
        return when {
            lt && rt -> "$l + $r held"; lt -> "$l held"; rt -> "$r held"; else -> "No trigger held"
        }
    }

    /** The first page (1-based) and index on it (1..perPage) of an entry in a tab, or null. */
    fun placeOf(tab: Tab, spellId: Int, perPage: Int = 10): Pair<Int, Int>? {
        val i = tab.entries.indexOfFirst { it.spellId == spellId || it.actionId == spellId }
        return if (i < 0) null else (i / perPage + 1) to (i % perPage + 1)
    }

    /** The first KNOWN entry's index on a page (0-based within the page), or 0 (SPEC 2.3: a new page chooses it). */
    fun firstKnown(book: Book, onPage: List<Entry>): Int = onPage.indexOfFirst { status(book, it) == Status.KNOWN }.coerceAtLeast(0)

    /** Learned spells the room has not shown yet, oldest first. */
    fun newSince(book: Book, seenNid: Int): List<News> = book.news.filter { it.nid > seenNid }.sortedBy { it.nid }

    /** Where the game put a spell it pushed onto a bar, if it did (the newest push for that spell). */
    fun pushedFor(book: Book, spellId: Int): Pushed? = book.pushed.filter { it.spellId == spellId }.maxByOrNull { it.nid }

    fun find(book: Book, spellId: Int): Entry? =
        book.items.firstOrNull { it.spellId == spellId || it.actionId == spellId }
            ?: book.petItems.firstOrNull { it.spellId == spellId || it.actionId == spellId }

    /** The tab a spell sits in, e.g. to open the book at a new spell. */
    fun tabOf(book: Book, e: Entry): String? =
        if (e.pet) "pet" else e.line?.let { l -> if (book.lines.any { it.index == l && !it.hidden }) "line:$l" else null }

    // ---------------------------------------------------------------- parsing helpers

    private fun entry(o: JSONObject, pet: Boolean): Entry? {
        val name = o.optString("n", "")
        if (name.isEmpty()) return null
        val kind = when (o.optInt("t", 0)) {
            1 -> Kind.SPELL; 2 -> Kind.FUTURE; 3 -> Kind.PET_ACTION; 4 -> Kind.FLYOUT; else -> Kind.OTHER
        }
        val bars = ArrayList<Int>()
        o.optJSONArray("bars")?.let { a -> for (i in 0 until a.length()) a.optInt(i).takeIf { it > 0 }?.let { bars += it } }
        // the plain bars first, a form's bar after them (UI Art: "the plain one is shown and +1 after it")
        val pad = objects(o.optJSONArray("pad")).mapNotNull { w ->
            val st = w.optInt("s", 0); val pg = w.optInt("pg", 0); val b = w.optInt("b", 0); val ps = w.optInt("p", 0)
            val form = w.optString("form", "").takeIf { it.isNotEmpty() }
            if (st > 0 && pg in 1..3 && b in 1..4 && ps in 1..8) PadSlot(st, pg, b, ps, form) else null
        }.sortedBy { if (it.form == null) 0 else 1 }
        fun need(k: String) = o.optJSONObject(k)?.let { n ->
            n.optString("t", "").takeIf { it.isNotEmpty() }?.let { Need(it, n.optBoolean("miss", false)) }
        }
        return Entry(
            slot = o.optInt("sl", 0),
            pet = pet,
            kind = kind,
            actionId = o.optInt("a", 0),
            spellId = o.optInt("id", 0).takeIf { it > 0 },
            name = name,
            rank = o.optString("sub", "").takeIf { it.isNotEmpty() },
            icon = o.optInt("i", 0),
            passive = o.optBoolean("pas", false),
            lowRank = o.optBoolean("low", false),
            flyoutMember = o.optBoolean("fm", false),
            levelLearned = o.optInt("lvl", 0).takeIf { it > 0 },
            line = o.optInt("ln", 0).takeIf { it > 0 },
            desc = o.optString("d", "").takeIf { it.isNotEmpty() },
            castMs = if (o.has("ct")) o.optInt("ct", 0) else null,
            rangeMin = o.optInt("rmin", 0).takeIf { it > 0 },
            rangeMax = o.optInt("rmax", 0).takeIf { it > 0 },
            cost = objects(o.optJSONArray("cost")).map { c ->
                Cost(if (c.has("c")) c.optInt("c", 0) else null, if (c.has("m")) c.optInt("m", 0) else null,
                    num(c, "pct"), num(c, "ps"), if (c.has("t")) c.optInt("t", 0) else null,
                    c.optString("tok", "").takeIf { it.isNotEmpty() })
            },
            bars = bars,
            pad = pad,
            autoCastAllowed = o.optBoolean("ac", false),
            autoCastOn = o.optBoolean("ae", false),
            padColumn = if (o.has("pc")) o.optInt("pc", -1).takeIf { it in 2..39 } else null,
            padNumber = if (o.has("pv")) o.optInt("pv", -1).takeIf { it >= 0 } else null,
            reagents = need("rg"),
            tools = need("tl"),
            prof = o.optString("pf", "").takeIf { it.isNotEmpty() },
            command = pet && o.optBoolean("cmd", false),
            petBind = pet && o.optBoolean("bind", false),
            onPetBar = pet && o.optBoolean("pb", false),
        )
    }

    private fun objects(a: JSONArray?): List<JSONObject> {
        if (a == null) return emptyList()
        val out = ArrayList<JSONObject>(a.length())
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { out += it }
        return out
    }

    private fun num(o: JSONObject, k: String): Double? = if (o.has(k)) o.optDouble(k).takeIf { !it.isNaN() } else null
}

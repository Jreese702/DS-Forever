package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * The Professions room's data and rules, with NO drawing: the look waits for UI Art's design and the
 * user's pick (user, 2026-09-28: "Yes, build offline now" for the part with no look).
 *
 * WHAT THE USER RULED (2026-09-28, AGENT_LOG "Professions: THE USER'S ANSWERS"):
 *  - missing reagents "like the game": each reagent as have / need for the chosen count, short ones red;
 *  - what can be made now "like the game": a count on every recipe row, and the game's "can make now" filter;
 *  - a profession closed in the game shows its recipes AS LAST SEEN, with the counts kept live from the bags;
 *    to craft, one tap opens the profession in the game, then Create;
 *  - actions: Open, Track, Create (a count chosen first) and Create All. Nothing else.
 *
 * WHERE THE NUMBERS COME FROM: the addon's `prof` and `profrec` documents (WowCompanionProfessions),
 * and the Bags room's section of the `full` document for what is in the bags (bags 0-4, never the bank).
 * While a profession is open in the game, "can make now" is the game's own count; otherwise it is worked
 * out here from the bags, which is the same sum for the plain reagents this game's recipes use.
 */
object ProfessionsModel {

    /** make:1 .. make:26 on the addon's control row; a bigger count is Create All */
    const val MAKE_MAX = 26

    /** the pad rows the addon registers (TapPad.lua, the shared pad) */
    const val ROW_CTL = "prof"
    const val ROW_SEL = "profsel"
    /** the SECURE row: one cell per profession casting its own spell (user's answer 2026-09-28 23:12: "The game's own way, clicked securely") */
    const val ROW_OPEN = "profopen"

    // the Safety kernel's sentinels (secret / absent / threw) are control characters
    private fun real(s: String?) = !s.isNullOrEmpty() && s[0].code > 3
    private fun JSONObject.str(k: String): String? = if (has(k)) optString(k).takeIf { real(it) } else null
    private fun JSONObject.int(k: String): Int? = if (has(k)) optInt(k) else null

    // ---------------------------------------------------------------- the documents

    /**
     * One of the game's spell buttons on a book card (user ruling 2026-09-30, "Copy the game"): the camelot book draws each
     * profession's spells as square buttons. [opens] = the one the secure open cell casts (it has a recipe window); every other
     * button is shown but INERT in the room (the user's "no spell casting" ruling: Fishing, Find Minerals).
     *
     * p28 (issue 87's follow-up; the player, 2026-11-23: "is there any to enable herb/ore tracking? Option seems greyed out in my
     * professions tab"; the developer: "Yeah I can turn that back on"): EXCEPT a TRACKING button (Find Herbs, Find Minerals, any other
     * of the game's minimap tracking types the character has). [trk] = 1 on / 0 off (null = no tracking: inert, greyed); [ton] / [toff]
     * = its ON / OFF cells on the secure open row (no secure action: the add-on's tap calls the game's own C_Minimap.SetTracking).
     */
    class Btn(val name: String, val icon: Int, val rec: Boolean, val opens: Boolean,
              val trk: Int? = null, val ton: Int? = null, val toff: Int? = null) {
        /** a tracking the character has (p28): shown live, its state [on] */
        val tracking: Boolean get() = trk != null
        val on: Boolean get() = trk == 1
    }

    class Profession(val pos: Int, val id: Int, val name: String, val icon: Int, val rank: Int, val max: Int,
                     val mod: Int, val main: Boolean, val craft: Boolean,
                     /** its cell on the secure open row; published only while the cell really casts its spell */
                     val oslot: Int?,
                     /** the card's buttons, in the game's order (at most two) */
                     val btn: List<Btn> = emptyList()) {
        /**
         * A card on the Overview. The game's camelot book draws FIVE (the two main professions, First Aid,
         * Fishing, Cooking: its code reads five of GetProfessions' returns) while its window takes tabs for
         * seven, so a sixth or seventh line (a rogue's Poisons) is a tab only, as in the game.
         */
        val onBook: Boolean get() = pos in 1..5
    }

    /** crafting: [castMs] / [castEl] = the game's cast for the current item (its length, how far in it was when sent), or null */
    class Busy(val id: Int, val n: Int, val made: Int, val left: Int?, val castMs: Int? = null, val castEl: Int? = null)

    /**
     * How full the room's crafting bar is (0..1): the items made, plus how far the current item's cast is, like the game's own
     * cast bar (the user, 2026-09-30: "the actual crafting timer did not fill at all"). [sinceSent] = ms since the document came.
     */
    fun craftFill(b: Busy, sinceSent: Long): Float {
        val n = b.n.coerceAtLeast(1)
        val done = b.made.coerceIn(0, n)
        val d = b.castMs ?: 0
        val part = if (d > 0 && b.castEl != null) ((b.castEl + sinceSent).toFloat() / d).coerceIn(0f, 1f) else 0f
        return ((done + part) / n).coerceIn(0f, 1f)
    }

    /** the `prof` document: always sent */
    class Overview(val list: List<Profession>, val open: Int?, val foreign: Boolean, val sel: Int?,
                   val selName: String?, val busy: Busy?, val combat: Boolean,
                   val ctl: Map<String, Int>, val padRows: Set<String>,
                   /** rows the addon could not register because the shared pad was full */
                   val padFull: Set<String> = emptySet(),
                   /** the open line's name, and whether the game lists it (a class line it opens here may not be) */
                   val openName: String? = null, val openListed: Boolean = true,
                   /** the game's own words for the room (the addon's `str`: title, search, create, ...) */
                   val str: Map<String, String> = emptyMap(),
                   /** the room holds the controller (a guest of the shared capture), or why it could not take it */
                   val held: Boolean = false, val heldWhy: String? = null,
                   /** "book" / "page": what the addon holds the controller for; [back] = B is the game's own close button */
                   val mode: String? = null, val back: Boolean = false,
                   /** the close cell's column on the secure row (leaving by touch closes the profession), once the game loaded it */
                   val cslot: Int? = null,
                   /** LB / RB reach the room (capture version 4): they change the tabs, as in the game */
                   val shoulders: Boolean = false,
                   /** the game's professions window is shown (its book or a page), and the book cell's column (its Professions button) */
                   val win: Boolean = false, val bslot: Int? = null,
                   /** B cancels the craft now (addon p12: while a craft runs, B is the game's own /stopcasting and the room stays) */
                   val bstop: Boolean = false,
                   /** add-on p32: a companion add-on's buttons (LevelSmith's Guide tab): key -> its cell's column on the secure row */
                   val gkeys: Map<String, Int> = emptyMap(),
                   /** the add-on keeps B the room's (ctl `kbd`): what it was last told, as it says it back */
                   val kbd: Boolean = false,
                   /** the add-on's own version ("p33" = 33); 0 = it did not say */
                   val addon: Int = 0) {
        /** add-on p34: B can be given to the room for an open category or recipe apart from the keyboard ([levelTap]): while a craft runs B is
         *  its cancel all the same, and the room's again when it ends */
        val stopsInLevels: Boolean get() = addon >= 34
        /** the game's word for [key], or [fallback] (English) when the addon did not send it */
        fun word(key: String, fallback: String): String = str[key] ?: fallback
        /** the tabs, in the game's order: every listed line with a crafting page (class-only lines only for their class) */
        val tabs: List<Profession> get() = list.filter { it.craft }
        /** the Overview's cards (the game's book: five places) */
        val cards: List<Profession> get() = list.filter { it.onBook }
    }

    class Output(val item: Int, val name: String?, val icon: Int, val quality: Int, val min: Int, val max: Int)
    class Reagent(val item: Int, val need: Int, val name: String?, val icon: Int, val quality: Int, val currency: Int)
    class Requirement(val name: String, val met: Boolean)
    /** one line of the game's tooltip for what a recipe makes (addon p13): [t] left text, [c] its colour "rrggbb"; [r] / [rc] the
     *  right text and its colour on a two-sided line ("Chest" ... "Leather") */
    class Tip(val t: String, val c: String?, val r: String?, val rc: String?)
    class Category(val id: Int, val name: String, val parent: Int?, val ord: Int)

    class Recipe(val id: Int, val name: String, val cat: Int, val icon: Int,
                 /** 0 orange, 1 yellow, 2 green, 3 grey (the game's relative difficulty); -1 unknown */
                 val diff: Int, val ups: Int, val multi: Boolean, val ench: Boolean,
                 val disabled: Boolean, val why: String?,
                 /** the game's own "can make now", only meaningful while the book is live */
                 val gameCount: Int?,
                 val tracked: Boolean, val req: List<Requirement>, val cooldown: Int,
                 val desc: String?, val out: Output?, val reag: List<Reagent>, val slot: Int?,
                 /** the game's sort keys inside a category: the level where it turns grey, the item level */
                 val triv: Int = 0, val ilvl: Int = 0,
                 /** what it makes, in the game's own tooltip lines (addon p13; empty until the addon has read them) */
                 val tip: List<Tip> = emptyList())

    /** the `profrec` document: one profession's recipe book */
    /** [fav] (add-on p29): the recipes this character marked as favorites in this profession */
    /** [itemTips] (add-on p31; a player's report on 1.0.60, "profession tooltips dont appear"): the reagents' own tooltip lines by item
     *  id, for the card a reagent shows when it is tapped or the cursor is on it; [tipWait] = how many tooltips the add-on is still
     *  reading (made items and reagents; 0 = all in, or an older add-on) */
    class Book(val id: Int, val name: String, val rank: Int, val max: Int, val mod: Int, val foreign: Boolean,
               val cats: List<Category>, val recipes: List<Recipe>, val waiting: Boolean, val fav: Set<Int> = emptySet(),
               val itemTips: Map<Int, List<Tip>> = emptyMap(), val tipWait: Int = 0) {
        private val byId = recipes.associateBy { it.id }
        fun recipe(id: Int?): Recipe? = id?.let { byId[it] }
        /** how many recipes have their made item's lines */
        val withTip: Int get() = recipes.count { it.tip.isNotEmpty() }
    }

    /** the game's tooltip lines as the add-on sends them ([t] / [c], [r] / [rc]) */
    private fun tipLines(ta: JSONArray?): List<Tip> {
        val tip = ArrayList<Tip>()
        if (ta == null) return tip
        for (k in 0 until ta.length()) {
            val l = ta.optJSONObject(k) ?: continue
            tip.add(Tip(l.str("t") ?: continue, l.str("c"), l.str("r"), l.str("rc")))
        }
        return tip
    }

    fun parseOverview(p: JSONObject): Overview {
        val list = ArrayList<Profession>()
        val a = p.optJSONArray("list") ?: JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val id = o.int("id") ?: continue
            val btn = ArrayList<Btn>()
            o.optJSONArray("btn")?.let { b ->
                for (k in 0 until b.length()) {
                    val x = b.optJSONObject(k) ?: continue
                    btn.add(Btn(x.str("n") ?: "", x.optInt("icon"), x.optBoolean("rec"), x.optBoolean("o"), x.int("trk"), x.int("ton"), x.int("toff")))
                }
            }
            list.add(Profession(o.optInt("pos"), id, o.str("name") ?: "", o.optInt("icon"), o.optInt("rank"),
                o.optInt("max"), o.optInt("mod"), o.optBoolean("main"), o.optBoolean("craft"), o.int("oslot"), btn))
        }
        val ctl = HashMap<String, Int>()
        p.optJSONObject("ctl")?.let { c -> for (k in c.keys()) ctl[k] = c.optInt(k) }
        val rows = HashSet<String>()
        p.optJSONObject("pad")?.optJSONObject("rows")?.let { r -> for (k in r.keys()) rows.add(k) }
        val gkeys = HashMap<String, Int>()
        p.optJSONObject("gkeys")?.let { g -> for (k in g.keys()) g.int(k)?.let { gkeys[k] = it } }
        val busy = p.optJSONObject("busy")?.let { b ->
            val cast = b.optJSONObject("cast")
            Busy(b.optInt("id"), b.optInt("n"), b.optInt("made"), b.int("left"), cast?.int("d"), cast?.int("el"))
        }
        val full = HashSet<String>()
        p.optJSONArray("padFull")?.let { f -> for (i in 0 until f.length()) full.add(f.optString(i)) }
        val words = HashMap<String, String>()
        p.optJSONObject("str")?.let { o -> for (k in o.keys()) o.str(k)?.let { words[k] = it } }
        return Overview(list, p.int("open"), p.optBoolean("foreign"), p.int("sel"), p.str("selName"), busy,
            p.optBoolean("cb"), ctl, rows, full, p.str("openName"), if (p.has("openListed")) p.optBoolean("openListed") else true, words,
            p.optBoolean("held"), p.str("heldWhy"), p.str("mode"), p.optBoolean("back"), p.int("cslot"), p.optBoolean("tabs"),
            p.optBoolean("win"), p.int("bslot"), p.optBoolean("bstop"), gkeys, p.optBoolean("kbd"),
            p.str("v")?.removePrefix("p")?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0)
    }

    fun parseBook(p: JSONObject): Book {
        val cats = ArrayList<Category>()
        val ca = p.optJSONArray("cats") ?: JSONArray()
        for (i in 0 until ca.length()) {
            val o = ca.optJSONObject(i) ?: continue
            cats.add(Category(o.optInt("id"), o.str("name") ?: "", o.int("parent"), o.optInt("ord")))
        }
        val recipes = ArrayList<Recipe>()
        val ra = p.optJSONArray("r") ?: JSONArray()
        for (i in 0 until ra.length()) {
            val o = ra.optJSONObject(i) ?: continue
            val reag = ArrayList<Reagent>()
            val ga = o.optJSONArray("reag") ?: JSONArray()
            for (k in 0 until ga.length()) {
                val g = ga.optJSONObject(k) ?: continue
                reag.add(Reagent(g.optInt("item"), g.optInt("need", 1), g.str("name"), g.optInt("icon"),
                    g.optInt("q", 1), g.optInt("cur")))
            }
            val req = ArrayList<Requirement>()
            val qa = o.optJSONArray("req") ?: JSONArray()
            for (k in 0 until qa.length()) {
                val q = qa.optJSONObject(k) ?: continue
                req.add(Requirement(q.str("name") ?: continue, q.optBoolean("met")))
            }
            val out = o.optJSONObject("out")?.let { u ->
                Output(u.optInt("item"), u.str("name"), u.optInt("icon"), u.optInt("q", 1), u.optInt("min", 1), u.optInt("max", 1))
            }
            val tip = tipLines(o.optJSONArray("tip"))
            recipes.add(Recipe(o.optInt("id"), o.str("name") ?: "?", o.optInt("cat"), o.optInt("icon"),
                o.int("diff") ?: -1, o.optInt("ups", 1), o.optBoolean("multi"), o.optBoolean("ench"),
                o.optBoolean("dis"), o.str("why"), o.int("n"), o.optBoolean("track"), req, o.optInt("cd"),
                o.str("desc"), out, reag, o.int("slot"), o.optInt("triv"), o.optInt("ilvl"), tip))
        }
        return Book(p.optInt("id"), p.str("name") ?: "", p.optInt("rank"), p.optInt("max"), p.optInt("mod"),
            p.optBoolean("foreign"), cats, recipes, p.optBoolean("waiting"),
            p.optJSONArray("fav")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it > 0 }.toSet() } ?: emptySet(),
            itemTips(p.optJSONObject("rtip")), p.optInt("tipw"))
    }

    /** p31's `rtip`: item id (a string key) -> lines; a key that is no item id, or no lines, is left out */
    private fun itemTips(o: JSONObject?): Map<Int, List<Tip>> {
        if (o == null) return emptyMap()
        val out = HashMap<Int, List<Tip>>()
        for (k in o.keys()) {
            val id = k.toIntOrNull()?.takeIf { it > 0 } ?: continue
            tipLines(o.optJSONArray(k)).takeIf { it.isNotEmpty() }?.let { out[id] = it }
        }
        return out
    }

    /** the tooltip a reagent's card shows: its lines from the book, else none yet (the card then shows its name alone) */
    fun reagentTip(book: Book, g: Reagent): List<Tip> = if (g.item > 0) book.itemTips[g.item] ?: emptyList() else emptyList()

    /** the room's one WCPROF line per book (p31): recipes / with the made item's tooltip / reagent tooltips / still being read */
    fun tipLog(book: Book): String =
        "book ${book.id}: ${book.recipes.size} recipes, ${book.withTip} with tip, ${book.itemTips.size} reagent tips, ${book.tipWait} waiting"

    /** the tip lines the page shows: the first line left out when it is the name the page already shows above them */
    fun tipShown(r: Recipe): List<Tip> {
        val name = r.out?.name ?: r.name
        return if (r.tip.isNotEmpty() && r.tip[0].t == name) r.tip.drop(1) else r.tip
    }

    // ---------------------------------------------------------------- counting

    /** item id -> how many are in the bags, from the Bags room's section (`items[].id`, `.count`) */
    fun bagCounts(bags: JSONObject?): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val its = bags?.optJSONArray("items") ?: return out
        for (i in 0 until its.length()) {
            val o = its.optJSONObject(i) ?: continue
            val id = o.optInt("id")
            if (id <= 0) continue
            val n = if (o.has("count")) o.optInt("count") else 1
            out[id] = (out[id] ?: 0) + maxOf(n, 1)
        }
        return out
    }

    fun have(g: Reagent, counts: Map<Int, Int>): Int = if (g.item > 0) counts[g.item] ?: 0 else 0

    /** how many the bags allow; a recipe with no reagents, or a currency reagent, counts 0 here */
    fun fromBags(r: Recipe, counts: Map<Int, Int>): Int {
        if (r.reag.isEmpty() || r.reag.any { it.item <= 0 || it.need <= 0 }) return 0
        return r.reag.minOf { have(it, counts) / it.need }
    }

    /** "can make now": the game's own count while the book is live, the bags' otherwise */
    fun canMake(r: Recipe, counts: Map<Int, Int>, live: Boolean): Int =
        if (live && r.gameCount != null) r.gameCount else fromBags(r, counts)

    /** one reagent line of the details, for a chosen count (user: "like the game", with the shortfall) */
    class Line(val reagent: Reagent, val have: Int, val need: Int) {
        val short: Int get() = maxOf(0, need - have)
    }

    fun lines(r: Recipe, count: Int, counts: Map<Int, Int>): List<Line> =
        r.reag.map { Line(it, have(it, counts), it.need * maxOf(count, 1)) }

    /** the count box: 1 .. min(can make, 28); at least 1 so the box always reads a number */
    fun countRange(canMake: Int): IntRange = 1..maxOf(1, minOf(canMake, MAKE_MAX))

    // ---------------------------------------------------------------- the list, in the game's structure

    sealed class Row {
        class Header(val cat: Category, val depth: Int, val collapsed: Boolean) : Row()
        class Item(val recipe: Recipe, val canMake: Int, val depth: Int) : Row()
    }

    class Filter(val query: String = "", val onlyMakeable: Boolean = false, val onlySkillUp: Boolean = false)

    private fun matches(r: Recipe, q: String): Boolean {
        if (q.isEmpty()) return true
        if (r.name.lowercase().contains(q)) return true
        if (r.out?.name?.lowercase()?.contains(q) == true) return true
        return r.reag.any { it.name?.lowercase()?.contains(q) == true }
    }

    /** the game's order inside a category (its SortCategoryData): grey-level higher first, item level higher, then the name */
    private val recipeOrder = compareByDescending<Recipe> { it.triv }.thenByDescending { it.ilvl }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    private val catOrder = compareBy<Category> { it.ord }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

    /**
     * Headers and recipes as the game's list has them (Professions.GenerateCraftingDataProvider):
     *  - NOT searching: every category without a recipe of its own is dropped (the game's "root" headers),
     *    so the list is one level of headers, in the game's order (`ord`, then the name);
     *  - searching: the whole tree is kept, each sub-category under its parent.
     * Recipes inside a category in the game's order (see [recipeOrder]). A header shows only when something
     * under it survives the filter; a collapsed header hides what is under it.
     */
    fun rows(book: Book, counts: Map<Int, Int>, live: Boolean, filter: Filter, collapsed: Set<Int>): List<Row> {
        val q = filter.query.trim().lowercase()
        val kept = book.recipes.filter { r ->
            val n = canMake(r, counts, live)
            matches(r, q) && (!filter.onlyMakeable || n > 0) && (!filter.onlySkillUp || (r.diff in 0..2))
        }
        val byCat = kept.groupBy { it.cat }.mapValues { (_, v) -> v.sortedWith(recipeOrder) }
        val cats = book.cats.associateBy { it.id }
        val out = ArrayList<Row>()
        fun items(c: Category, depth: Int) {
            for (r in byCat[c.id] ?: emptyList()) out.add(Row.Item(r, canMake(r, counts, live), depth))
        }
        if (q.isEmpty()) {
            for (c in book.cats.filter { byCat.containsKey(it.id) }.sortedWith(catOrder)) {
                val shut = c.id in collapsed
                out.add(Row.Header(c, 0, shut))
                if (!shut) items(c, 1)
            }
        } else {
            val children = book.cats.groupBy { it.parent }
            fun hasAny(c: Category): Boolean =
                byCat.containsKey(c.id) || (children[c.id] ?: emptyList()).any { hasAny(it) }
            fun walk(c: Category, depth: Int) {
                if (!hasAny(c)) return
                val shut = c.id in collapsed
                out.add(Row.Header(c, depth, shut))
                if (shut) return
                items(c, depth + 1)
                for (sub in (children[c.id] ?: emptyList()).sortedWith(catOrder)) walk(sub, depth + 1)
            }
            for (c in book.cats.filter { it.parent == null || !cats.containsKey(it.parent) }.sortedWith(catOrder)) walk(c, 0)
        }
        // recipes whose category never arrived: at the end, without a header, never lost
        val placed = out.filterIsInstance<Row.Item>().map { it.recipe.id }.toHashSet()
        val shutAll = book.cats.filter { it.id in collapsed }.map { it.id }.toHashSet()
        for (r in kept.sortedWith(recipeOrder)) if (r.id !in placed && !isUnder(r.cat, shutAll, cats) && !cats.containsKey(r.cat))
            out.add(Row.Item(r, canMake(r, counts, live), 0))
        return out
    }

    // ---------------------------------------------------------------- THE CATEGORY RAIL
    // feat/professions-pass (the user, 2026-12-07: "I HATE the collapsible tabs that we use in professions", then option A of three
    // mockups: "a but also let me mark favorites"): the categories down a rail at the left, nothing folds; the chosen one's recipes at
    // the right. "Favorites" first: the recipes this character marked here (add-on p29 `fav`); it stays on the rail with none (a hint)

    /** the rail's Favorites entry */
    const val FAVORITES = -1
    /** recipes whose category never arrived: one "Other" entry at the end, never lost */
    const val OTHER = -2
    /**
     * feat/levelsmith-hide (the user, 2026-12-10: "Level smith opens a window on the top screen. it should not do that it should be hidden
     * and integrated into a tab on the bottom screen"; the pick "Hide it + a Guide tab"): LevelSmith's guide as the rail's first entry,
     * only while its `lsguide` is here for this page. Its page is the current step in full (no recipes of its own)
     */
    const val GUIDE = -3

    class RailEntry(val id: Int, val name: String, val count: Int)

    // ---------------------------------------------------------------- THE PAGE IN THREE LEVELS
    // issue 752 (a player: the professions window needs some love; the owner: "a menu that like, starts larger and shifts smaller to the
    // left as each level is open"): the entries own the page, then their recipes, then one recipe. The first page by type (the rail above)
    // or by skill ("the first page of categories might need to also be able to sort by crafting level"), his pick of 2026-12-24

    /** the one entry of a book too short for a first page ([shortBook]): every recipe */
    const val ALL = -4
    /** while something is searched: the hits from every category */
    const val SEARCH = -5
    /** the groups by skill: SKILL - diff, so -10 orange .. -13 grey, -14 = the game has not said it */
    const val SKILL = -10
    fun isSkill(id: Int) = id in SKILL - 4..SKILL
    fun skillGroup(diff: Int): Int = SKILL - (if (diff in 0..3) diff else 4)
    /** what a recipe of each colour does for the skill; the short words are the slim column's */
    val SKILL_WORDS = listOf("Gives a point", "Likely gives a point", "Sometimes gives a point", "No more points")
    val SKILL_SHORT = listOf("Gives a point", "Likely", "Sometimes", "No more points")

    /** a book of up to this many recipes opens on them, all in one list (the owner's pick: "Yes, up to 20 recipes") */
    const val SHORT_BOOK = 20
    /** ... never with LevelSmith's Guide: it is an entry of the first page */
    fun shortBook(book: Book, guide: Guide?): Boolean = guide == null && book.recipes.size <= SHORT_BOOK

    /** the first page by skill: LevelSmith's Guide, the four groups (always all four, one order), and "Other" only for recipes whose
     *  difficulty the game has not said, so none is lost. [keep] = the open entry: it stays at 0 ([rail]) */
    fun skillRail(book: Book, counts: Map<Int, Int>, live: Boolean, filter: Filter, guide: Guide? = null, keep: Int? = null): List<RailEntry> {
        val n = kept(book, counts, live, filter).groupingBy { skillGroup(it.diff) }.eachCount()
        return listOfNotNull(guide?.let { RailEntry(GUIDE, "Guide", 0) }) + SKILL_WORDS.mapIndexed { d, w -> RailEntry(SKILL - d, w, n[SKILL - d] ?: 0) } +
            listOfNotNull((n[SKILL - 4] ?: 0.takeIf { keep == SKILL - 4 && book.recipes.any { r -> skillGroup(r.diff) == keep } })?.let { RailEntry(SKILL - 4, "Other", it) })
    }

    /** the highest skill the game's trainers teach to: at it no trainer raises the limit any more */
    const val TOP_SKILL = 300
    /** the skill stands at its limit and a trainer raises it: nothing gives a point before. False whenever rank or limit is not known */
    fun needsTrainer(s: Skill): Boolean = s.max in 1 until TOP_SKILL && s.rank >= s.max

    private fun kept(book: Book, counts: Map<Int, Int>, live: Boolean, filter: Filter): List<Recipe> {
        val q = filter.query.trim().lowercase()
        return book.recipes.filter { r ->
            val n = canMake(r, counts, live)
            matches(r, q) && (!filter.onlyMakeable || n > 0) && (!filter.onlySkillUp || (r.diff in 0..2))
        }
    }

    /**
     * The rail: Favorites (always; its count the marked recipes the filter keeps), then every category with a recipe the filter keeps,
     * in the game's order (`ord`, then the name; the game's own list drops categories with no recipe of their own the same way).
     * [keep] = the entry that is open now: it stays, at 0, when the filter leaves nothing in it, or another one would open by itself
     */
    fun rail(book: Book, counts: Map<Int, Int>, live: Boolean, filter: Filter, guide: Guide? = null, keep: Int? = null): List<RailEntry> {
        val kept = kept(book, counts, live, filter)
        val byCat = kept.groupBy { it.cat }
        val out = ArrayList<RailEntry>()
        if (guide != null) out.add(RailEntry(GUIDE, "Guide", 0))                    // LevelSmith's step, first (feat/levelsmith-hide)
        out.add(RailEntry(FAVORITES, "Favorites", kept.count { it.id in book.fav }))
        val known = book.cats.associateBy { it.id }
        for (c in book.cats.filter { byCat.containsKey(it.id) || (it.id == keep && book.recipes.any { r -> r.cat == keep }) }.sortedWith(catOrder))
            out.add(RailEntry(c.id, c.name, byCat[c.id]?.size ?: 0))
        val other = kept.count { !known.containsKey(it.cat) }
        if (other > 0 || (keep == OTHER && book.recipes.any { !known.containsKey(it.cat) })) out.add(RailEntry(OTHER, "Other", other))
        return out
    }

    /** the recipes of the rail entry [cat] (Favorites: the marked ones, from every category), in the game's order */
    fun railItems(book: Book, cat: Int, counts: Map<Int, Int>, live: Boolean, filter: Filter): List<Row.Item> {
        val known = book.cats.associateBy { it.id }
        return kept(book, counts, live, filter).filter { r ->
            if (isSkill(cat)) skillGroup(r.diff) == cat
            else when (cat) { ALL, SEARCH -> true; FAVORITES -> r.id in book.fav; OTHER -> !known.containsKey(r.cat); else -> r.cat == cat }
        }.sortedWith(recipeOrder).map { Row.Item(it, canMake(it, counts, live), 0) }
    }

    /**
     * The rail entry to show: [current] while the rail still has it (Favorites even when empty: its hint); else the chosen recipe's
     * category [chosenCat]; else LevelSmith's Guide when the rail has it (feat/levelsmith-hide: the page opens on the step, where
     * LevelSmith's own window used to come up beside the game's); else the first category with recipes (never an empty Favorites);
     * Favorites when nothing else is left
     */
    fun railPick(rail: List<RailEntry>, current: Int?, chosenCat: Int?): Int {
        if (current != null && rail.any { it.id == current }) return current
        if (chosenCat != null && rail.any { it.id == chosenCat }) return chosenCat
        if (rail.any { it.id == GUIDE }) return GUIDE
        return rail.firstOrNull { it.id != FAVORITES && it.count > 0 }?.id ?: rail.firstOrNull { it.count > 0 }?.id ?: FAVORITES
    }

    /** p29: mark / unmark the selected recipe as a favorite (Select, or a finger held on it). null = an older add-on */
    fun favTap(ov: Overview?): Tap? = ov?.let { ctlTap(it, "fav") }

    private fun isUnder(cat: Int, shut: Set<Int>, cats: Map<Int, Category>): Boolean {
        var c: Int? = cat
        var guard = 0
        while (c != null && guard++ < 16) {
            if (c in shut) return true
            c = cats[c]?.parent
        }
        return false
    }

    // ---------------------------------------------------------------- the words the picked pictures show

    /** the Overview card's recipe line (UI Art's P1): how many, none (no crafting page), or not known yet */
    sealed class CardRecipes {
        class Count(val n: Int) : CardRecipes()
        object None : CardRecipes()          // "No recipes": a gathering profession or Fishing
        object Unseen : CardRecipes()        // a crafting profession never opened while the companion ran
    }

    fun cardRecipes(p: Profession, seen: Book?): CardRecipes = when {
        !p.craft -> CardRecipes.None
        seen == null -> CardRecipes.Unseen
        else -> CardRecipes.Count(seen.recipes.size)
    }

    /** "seen 2 h ago" beside the title of a book that is not live (UI Art's P2, seen); null while live */
    /** a page header's skill: rank, max, modifier */
    data class Skill(val rank: Int, val max: Int, val mod: Int)

    /**
     * THE PAGE'S SKILL BAR (issue 669, the player: "My proffessions are not advancing. its stuck on 194 but its actually above 225"):
     * the open book's own line while it is live (the game's crafting window's bar), else the overview's - the game's
     * GetProfessionInfo, read again on every SKILL_LINES_CHANGED. A book kept from an earlier visit never sets it: its rank is the
     * day it was last seen. An overview with no rank (an older add-on, nothing read yet) leaves the kept book's.
     */
    fun pageSkill(prof: Profession, book: Book?, live: Boolean): Skill =
        if (book != null && (live || prof.rank <= 0)) Skill(book.rank, book.max, book.mod) else Skill(prof.rank, prof.max, prof.mod)

    fun seenAgo(now: Long, seenAt: Long, live: Boolean): String? {
        if (live || seenAt <= 0L) return null
        val min = maxOf(0L, now - seenAt) / 60_000L
        return when {
            min < 1 -> "seen just now"
            min < 60 -> "seen $min min ago"
            min < 48 * 60 -> "seen ${min / 60} h ago"
            else -> "seen ${min / (24 * 60)} days ago"
        }
    }

    /** the game's templates ("Requires: %s", "%s [%d]"): each %s / %d takes the next argument, in order */
    fun fill(template: String, vararg args: Any): String {
        val out = StringBuilder()
        var k = 0; var i = 0
        while (i < template.length) {
            val ch = template[i]
            if (ch == '%' && i + 1 < template.length && template[i + 1] in "sd" && k < args.size) {
                out.append(args[k++].toString()); i += 2
            } else { out.append(ch); i++ }
        }
        return out.toString()
    }

    /** "2 days 3 hrs" style, for a cooldown in seconds */
    fun duration(secs: Int): String {
        val d = secs / 86400; val h = (secs % 86400) / 3600; val m = (secs % 3600) / 60
        return when {
            d > 0 -> "$d day${if (d > 1) "s" else ""}" + (if (h > 0) " $h hr${if (h > 1) "s" else ""}" else "")
            h > 0 -> "$h hr${if (h > 1) "s" else ""}" + (if (m > 0) " $m min" else "")
            else -> "${maxOf(m, 1)} min"
        }
    }

    /** the foot's line beside Open (UI Art's P2, seen) */
    fun notOpenLine(p: Profession): String = "${p.name} is not open in the game"

    // ---------------------------------------------------------------- the ONE action (select, then one action)

    /** a tap on the shared pad: the row's name and the column */
    class Tap(val row: String, val col: Int)

    /** ENCHANT (#541): an Enchanting recipe - cast once, then the item picked in the Bags room's "Choose an item" */
    enum class Kind { NONE, OPEN, CREATE, ENCHANT }

    /** what the room's single action place shows, and what a press sends */
    class Action(val kind: Kind, val enabled: Boolean, val why: String?, val tap: Tap?)

    /** why a pad row cannot be used: the pad was full when the addon loaded, or it is simply not there */
    private fun missing(ov: Overview, row: String) = if (row in ov.padFull) "the tap pad is full" else "unavailable"

    private fun ctlTap(ov: Overview, key: String): Tap? =
        if (ROW_CTL in ov.padRows) ov.ctl[key]?.let { Tap(ROW_CTL, it) } else null

    /** add-on p32: one press of LevelSmith's Guide tab ([key]: "opt:2", "trainer", "shop:1", ...); null = an older add-on, or LevelSmith's
     *  bridge has no such key. No game action: LevelSmith changes what it shows and sends its guide again */
    fun guideTap(ov: Overview?, key: String): Tap? =
        if (ov != null && ROW_OPEN in ov.padRows) ov.gkeys[key]?.let { Tap(ROW_OPEN, it) } else null

    /** p24 (voice): the app's search keyboard up ([on]) / down: B the room's while it is up (no game action); null = an older add-on */
    fun kbdTap(ov: Overview?, on: Boolean): Tap? = ov?.let { ctlTap(it, if (on) "kbd" else "nokbd") }
    /** B the room's because something is open on its page, not its keyboard: add-on p34's `page` while it holds; an older one has only `kbd` */
    fun levelTap(ov: Overview?): Tap? = ov?.let { if (it.stopsInLevels) ctlTap(it, "page") else null } ?: kbdTap(ov, true)

    /** is [book] the profession open in the game right now, and the player's own */
    fun isLive(ov: Overview?, book: Book?): Boolean =
        ov != null && book != null && ov.open == book.id && !ov.foreign && !book.foreign

    /**
     * The tap that makes the ADDON select [recipe] (no game action), or null when it already has.
     * The room sends it when the player picks a row of the live book; Create stays disabled until the
     * addon's `sel` comes back as that recipe, so the confirm the player reads is the addon's own.
     * [again] = also when `sel` already says it: another recipe's tap is still on its way, so that `sel` is about to be old.
     */
    fun selectTap(ov: Overview?, book: Book?, recipe: Recipe?, again: Boolean = false): Tap? {
        if (ov == null || recipe == null || !isLive(ov, book) || (ov.sel == recipe.id && !again)) return null
        val col = recipe.slot ?: return null
        return if (ROW_SEL in ov.padRows) Tap(ROW_SEL, col) else null
    }

    /**
     * Open while the viewed profession is closed in the game; Create once it is open (user's Q3 answer).
     * [count] is the count box's value.
     */
    fun action(ov: Overview?, viewed: Profession?, book: Book?, recipe: Recipe?, count: Int,
               counts: Map<Int, Int>): Action {
        if (ov == null || viewed == null || !viewed.craft) return Action(Kind.NONE, false, null, null)
        if (ov.open != viewed.id) {
            // Open = ONE tap on the profession's SECURE cell: the game casts its spell and opens its window in its own code
            val tap = viewed.oslot?.let { if (ROW_OPEN in ov.padRows) Tap(ROW_OPEN, it) else null }
            return Action(Kind.OPEN, tap != null, if (tap == null) missing(ov, ROW_OPEN) else null, tap)
        }
        if (ov.foreign || book?.foreign == true) return Action(Kind.NONE, false, "not your own profession", null)
        // an enchant's button is Enchant (#541), whatever stops it
        val kind = if (recipe?.ench == true) Kind.ENCHANT else Kind.CREATE
        fun no(why: String) = Action(kind, false, why, null)
        if (recipe == null) return no("pick a recipe")
        if (ov.sel != recipe.id) return no(when {
            // without the select row the addon can never confirm the recipe: say so, never wait forever
            ROW_SEL !in ov.padRows -> missing(ov, ROW_SEL)
            recipe.slot == null -> "unavailable"
            else -> "waiting for the game"
        })
        ov.busy?.let { return no("crafting") }
        if (recipe.cooldown > 0) return no("cooldown")
        recipe.req.filter { !it.met }.takeIf { it.isNotEmpty() }?.let { m ->
            return no("requires " + m.joinToString(", ") { it.name })
        }
        val can = canMake(recipe, counts, isLive(ov, book))
        if (can < 1) return no("missing reagents")
        // ENCHANT, THEN PICK THE ITEM (#541, "cant enchant": every enchant used to be refused here, "needs an item to enchant"): one
        // cast (add-on p27's ctl ench), the game asks for its item, and the Bags room's "Choose an item" answers it. One at a time:
        // the count box does not apply. An older add-on without the key says so
        if (recipe.ench) {
            if (ROW_CTL !in ov.padRows) return no(missing(ov, ROW_CTL))
            val tap = ctlTap(ov, "ench") ?: return no("needs the add-on update")
            return Action(Kind.ENCHANT, true, null, tap)
        }
        if (count !in countRange(can)) return no("too many")
        val tap = ctlTap(ov, "make:$count") ?: return no(missing(ov, ROW_CTL))
        return Action(Kind.CREATE, true, null, tap)
    }

    /** Create All: the same checks as Create, for every one that can be made */
    fun createAll(ov: Overview?, viewed: Profession?, book: Book?, recipe: Recipe?, counts: Map<Int, Int>): Action {
        val one = action(ov, viewed, book, recipe, 1, counts)
        // an enchant goes on one item at a time (#541): no Create All
        if (one.kind == Kind.ENCHANT) return Action(Kind.ENCHANT, false, one.why ?: "one item at a time", null)
        if (one.kind != Kind.CREATE || !one.enabled || ov == null) return Action(one.kind, false, one.why, null)
        val tap = ctlTap(ov, "all") ?: return Action(Kind.CREATE, false, missing(ov, ROW_CTL), null)
        return Action(Kind.CREATE, true, null, tap)
    }

    /** the Track check box: one explicit tap to [want] (never a toggle), only on the live book */
    fun trackTap(ov: Overview?, book: Book?, recipe: Recipe?, want: Boolean): Tap? {
        if (ov == null || recipe == null || !isLive(ov, book) || ov.sel != recipe.id) return null
        if (recipe.tracked == want) return null
        return ctlTap(ov, if (want) "track" else "untrack")
    }

    /**
     * The room holds the controller while it shows, in the mode of what it shows: "book" (B there is the game's own close button
     * while a profession is open: the game closes its window in its own code) or "page" (B = back to the book). No game action.
     * Nothing in the room ever closes the game's window by a call (user's answer 23:12).
     */
    fun modeTap(ov: Overview?, book: Boolean): Tap? {
        if (ov == null) return null
        val mode = if (book) "book" else "page"
        return if (ov.held && ov.mode == mode) null else ctlTap(ov, mode)
    }
    fun freeTap(ov: Overview?): Tap? = if (ov != null) ctlTap(ov, "free") else null

    /**
     * p29 (feat/professions-pass): back from the Disenchant grid that Make Space's Disenchant button opened, the room asks again: room
     * now = its recipe with Create ready (the player's A crafts), still full = Make Space again. Never a craft. null = an older add-on
     */
    fun spaceTap(ov: Overview?): Tap? = ov?.let { ctlTap(it, "space") }

    /**
     * FORGET (add-on p23; the user, 2026-11-09: "buttons to forget professions", the pick "Forget, then Tap again"): the tap that
     * forgets the MAIN profession [p] (the game's own Unlearn exists only on the two main cards). Null: not a main profession, or an
     * add-on without the key. The room asks twice before it sends it.
     */
    fun forgetTap(ov: Overview?, p: Profession?): Tap? =
        if (ov != null && p != null && p.main && p.pos in 1..2) ctlTap(ov, "forget:${p.pos}") else null

    /**
     * #541: entering the room again after the enchant's item pick keeps the page it left on ([viewed], its recipe, search and scroll)
     * instead of the entry's book: only when the pick left the game's window open ([pickOpen]) and the game still shows that profession
     * ([Overview.open]); else the usual entry on the book
     */
    fun keepsPickPage(pickOpen: Boolean, viewed: Int, ov: Overview?): Boolean = pickOpen && viewed != 0 && ov != null && ov.open == viewed

    /**
     * Entering the room on its book (addon p19, the order every room uses since R1): the `enter` key, with which the addon answers
     * "open now" and takes the controller one frame after the game's window has shown. An older addon without the key: the old
     * hold (`book`). Nothing while the room already holds on its book.
     */
    fun enterTap(ov: Overview?, book: Boolean): Tap? {
        if (ov == null || !book) return modeTap(ov, book)
        if (ov.held && ov.mode == "book") return null
        return ctlTap(ov, "enter") ?: modeTap(ov, book)
    }

    /**
     * A LIVE press reached the addon for this room while the room is NOT on screen: the addon still holds the controller (the
     * app was killed while it held, 2026-09-30). The player's own press gives it back: ONE `free` (no game action), at most one
     * every [wait] ms. Never from a document alone.
     */
    fun orphanFree(ov: Overview?, now: Long, lastSent: Long, wait: Long = 3000L): Tap? =
        if (ov != null && ov.held && now - lastSent >= wait) freeTap(ov) else null

    // ---------------------------------------------------------------- copying the game's window (user ruling 2026-09-30)

    /**
     * Selecting [p] (its tab, or its recipe button on the book) does what the game's tab and button do: ONE cast of its spell by
     * the secure cell, unless it is already the profession open in the game (the game then only shows its page). Null = no tap.
     */
    fun openTap(ov: Overview?, p: Profession?): Tap? {
        if (ov == null || p == null || !p.craft || ov.open == p.id) return null
        val col = p.oslot ?: return null
        return if (ROW_OPEN in ov.padRows) Tap(ROW_OPEN, col) else null
    }

    /**
     * An open that the game never answered (the lost-release race after a controller press: the secure open button acts on
     * the finger's release): ONE more tap, only when the addon did not answer the first ([answered]) AND the game still does not
     * have [p] open (openTap is null once it does). The first tap did nothing in the game, so this is still one open per press.
     */
    fun retryOpen(ov: Overview?, p: Profession?, answered: Boolean): Tap? = if (answered) null else openTap(ov, p)

    /**
     * Leaving the room by touch closes the game's window: ONE secure click on its own close button (null = it is not shown).
     * [bookJustSent]: the room itself opened the window a moment ago and the addon's report may not have arrived yet (on the Thor
     * 2026-09-30 15:40:43 a leave 0.4 s after entering sent `free` and left the window showing); the taps go in order, so the
     * close lands after the open. On a window that did not open, the game's close button does nothing.
     */
    fun closeTap(ov: Overview?, bookJustSent: Boolean = false): Tap? {
        if (ov == null || (ov.open == null && !ov.win && !bookJustSent)) return null
        val col = ov.cslot ?: return null
        return if (ROW_OPEN in ov.padRows) Tap(ROW_OPEN, col) else null
    }

    /**
     * p28 GATHERING TRACKING (issue 87's follow-up): the tap that switches the game's own tracking [b] (Find Herbs, Find Minerals...) to
     * [want] - ONE explicit cell, never a toggle; null when it is already so, the button is no tracking, its cell is not on the row yet,
     * or the row is missing. The add-on refuses it in a fight (the room says "After the fight" first).
     */
    fun gatherTap(ov: Overview?, b: Btn?, want: Boolean): Tap? {
        if (ov == null || b == null || !b.tracking || b.on == want) return null
        val col = (if (want) b.ton else b.toff) ?: return null
        return if (ROW_OPEN in ov.padRows) Tap(ROW_OPEN, col) else null
    }

    /** p28: a tracking button the room can switch now (both its cells on the row): drawn live, the glow stops on it */
    fun gatherLive(ov: Overview?, b: Btn?): Boolean =
        ov != null && b != null && b.tracking && b.ton != null && b.toff != null && ROW_OPEN in ov.padRows

    /**
     * p28: the line by a tracking button (terse; issue 87: add-ons cannot read the herb / ore dots, so they show on the game's own
     * minimap on the TOP screen, never on our bottom map) and where that minimap is turned on: Settings > Top screen > Minimap, its
     * On mode, or its Tracking mode (shown while Find Herbs, Minerals or Treasure is on: LATER 25)
     */
    const val GATHER_NOTE = "Dots show on the top screen's minimap, not on our map."
    const val GATHER_WHERE = "Settings > Top screen > Minimap: On or Tracking"

    /**
     * The game's own Professions button (the book cell): ONE click opens the game's window on its BOOK, the way that readies its
     * tab bar (the fix for the game's TabIndicators error window). Only while the window is NOT shown: the game's button toggles.
     */
    fun bookTap(ov: Overview?): Tap? {
        if (ov == null || ov.win || ov.open != null) return null
        val col = ov.bslot ?: return null
        return if (ROW_OPEN in ov.padRows) Tap(ROW_OPEN, col) else null
    }

    /**
     * The game opened a profession: does the room come up on its page? Only for a change seen between TWO CURRENT documents.
     * A document replayed from the log's backlog (the app just started) or the first one after a start says what WAS, not what
     * the player just did. LOCK (2026-09-30, Home's integ-home20 finding): a backlog "open" made the restarted app enter the room
     * and tap the game with no touch. [current] = GameInput.note()'s answer for this document; [prevCurrent] = for the last one.
     */
    fun follows(was: Int?, ov: Overview?, current: Boolean, prevCurrent: Boolean): Boolean =
        current && prevCurrent && ov != null && ov.open != null && ov.open != was && ov.openListed && !ov.foreign

    /**
     * The page the room lands on when it is entered (0 = the book). feat/professions-pass (the user, 2026-12-07: "when opening
     * leatherworking its opening the base professions tab instead of the specific tradeskill window"): the game opened a profession
     * (its spellbook, a key, the Spellbook room) and the host showed the room for it, but the entry, a frame later, always went to the
     * book. Now, copying the game: a profession open in the game that the room can show (listed, the player's own, a tab of its own) is
     * the page; nothing open is the book. [closing] = the room's own close tap is still on its way (left and entered again at once): the
     * window it closes is not the page.
     */
    fun entryPage(ov: Overview?, closing: Boolean = false): Int {
        val open = ov?.open ?: return 0
        if (closing || !ov.openListed || ov.foreign) return 0
        return if (ov.tabs.any { it.id == open }) open else 0
    }

    /** the tabs as the game's tab indicators cycle them: the book (0), then every profession with a recipe window */
    fun tabOrder(ov: Overview?): List<Int> = listOf(0) + (ov?.tabs?.map { it.id } ?: emptyList())

    /** LB / RB: the tab next to [viewed], no wrapping (the game's indicators stop at the ends); null at an end */
    fun nextTab(ov: Overview?, viewed: Int, step: Int): Int? {
        val order = tabOrder(ov)
        val i = order.indexOf(viewed)
        return order.getOrNull((if (i < 0) 0 else i) + step)
    }

    // ---------------------------------------------------------------- the LevelSmith guide (add-on "LevelSmith: DS Forever", lsds1)

    /**
     * LEVELSMITH'S GUIDE (the add-on LevelSmith_DSForever, document `{"type":"lsguide","v":"lsds1"}`): what LevelSmith says to craft
     * next for one profession, the materials it still needs, and the next training. Shown as a card at the top of that profession's
     * recipe list; its recipe row is marked. Kept in memory only: the add-on repeats it every 15 s.
     */
    class GuideMat(val item: Int, val name: String?, val need: Int, val have: Int)
    class GuideTrain(val rank: String, val status: String, val at: Int, val level: Int, val trainer: String?, val zone: String?,
                     val how: String?,
                     /** [more]: another trainer teaches it too; [spot]: where this one stands, for a pin on our map */
                     val more: Boolean = false, val spot: GuideSpot? = null)
    /** a place: world yards on continent [cont] ([wx], [wy]) and 0..1 on zone map [map] ([x], [y]), as [CustomPin.Pin] keeps them */
    class GuideSpot(val cont: Int, val wx: Double, val wy: Double, val map: Int, val x: Double, val y: Double)
    /** a recipe the step can be done with: [n] = its key ("opt:n"), its own for as long as it is listed, [guide] the route's own, [cur] the
     *  one the step uses now, [tag] LevelSmith's few words on it, [can] how many can be made now */
    class GuideOpt(val n: Int, val rid: Int, val name: String, val tag: String?, val diff: String?, val can: Int?, val guide: Boolean, val cur: Boolean)
    /** LevelSmith's shopping list (`lsshop`), sent only while it is open here */
    class ShopRow(val item: Int, val name: String?, val n: Int, val vendor: Boolean, val cost: Long?)
    class Shop(val who: String, val prof: String, val toNext: Boolean, val until: Int, val cost: Long, val unpriced: Int, val more: Int,
               val rows: List<ShopRow>)

    /** an `lsshop` message, or null when the list is closed (`off`) or it is not one this room understands */
    fun parseShop(msg: JSONObject): Shop? {
        val p = msg.optJSONObject("p") ?: return null
        if (msg.optString("type") != "lsshop" || p.optBoolean("off")) return null
        val rows = ArrayList<ShopRow>()
        p.optJSONArray("rows")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                rows.add(ShopRow(o.int("id") ?: 0, o.str("name"), o.int("n") ?: continue, o.optBoolean("vendor"),
                    if (o.has("cost")) o.optDouble("cost", 0.0).toLong() else null))
            }
        }
        return Shop(msg.str("who") ?: "", p.str("prof") ?: return null, p.str("scope") == "rank", p.int("until") ?: 300,
            p.optDouble("cost", 0.0).toLong(), p.int("unp") ?: 0, p.int("more") ?: 0, rows)
    }

    /** the shopping list for guide [g]'s page: the same profession and, when both say, the same character */
    fun shopFor(s: Shop?, g: Guide?): Shop? =
        s?.takeIf { g != null && it.prof.equals(g.prof, ignoreCase = true) && (it.who.isEmpty() || g.who.isEmpty() || it.who == g.who) }

    class Guide(val who: String, val prof: String, val skill: Int, val total: Int, val done: Boolean, val stepNo: Int, val steps: Int,
                val recipe: String?, val rid: Int?, val crafts: Int, val to: Int, val learned: Boolean, val get: String?,
                val mats: List<GuideMat>, val train: GuideTrain?,
                /** the game shows the step's recipe grey already (no more points): [alt] = LevelSmith's live advice */
                val grey: Boolean = false, val alt: String? = null,
                /** the step's skill range starts here (0 = not said); [diff] its difficulty word ("orange", "yellow", ...) */
                val from: Int = 0, val diff: String? = null,
                /** the recipes the step can be done with (empty: only the guide's own); [advice] = LevelSmith picks among them by itself
                 *  (null: an older bridge) */
                val opts: List<GuideOpt> = emptyList(), val advice: Boolean? = null)

    /** an `lsguide` message, or null when it is not one this room understands */
    fun parseGuide(msg: JSONObject): Guide? {
        if (msg.optString("type") != "lsguide") return null
        val p = msg.optJSONObject("p") ?: return null
        val prof = p.str("prof") ?: return null
        val step = p.optJSONObject("step")
        val mats = ArrayList<GuideMat>()
        val ma = p.optJSONArray("mats")
        if (ma != null) for (i in 0 until ma.length()) {
            val m = ma.optJSONObject(i) ?: continue
            val need = m.int("need") ?: continue
            mats.add(GuideMat(m.int("id") ?: 0, m.str("name"), need, m.int("have") ?: 0))
        }
        val t = p.optJSONObject("train")
        val train = t?.str("rank")?.let { rank ->
            GuideTrain(rank, t.str("st") ?: "", t.int("at") ?: 0, t.int("lvl") ?: 0, t.str("who"), t.str("zone"), t.str("how"),
                t.optBoolean("more"), t.optJSONObject("pos")?.let { o ->
                    fun d(k: String) = o.optDouble(k, Double.NaN).takeIf { !it.isNaN() }
                    GuideSpot(o.int("c") ?: return@let null, d("wx") ?: return@let null, d("wy") ?: return@let null, o.int("m") ?: return@let null,
                        d("x") ?: return@let null, d("y") ?: return@let null)
                })
        }
        val opts = ArrayList<GuideOpt>()
        p.optJSONArray("opts")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                opts.add(GuideOpt(o.int("k") ?: continue, o.int("id") ?: continue, o.str("name") ?: continue, o.str("tag"), o.str("diff"), o.int("can"),
                    o.optBoolean("guide"), o.optBoolean("cur")))
            }
        }
        return Guide(msg.str("who") ?: "", prof, p.int("skill") ?: 0, p.int("total") ?: 300, p.optBoolean("done"),
            p.int("n") ?: 0, p.int("of") ?: 0, step?.str("name"), step?.int("rid")?.takeIf { it > 0 }, step?.int("n") ?: 0,
            step?.int("to") ?: 0, step?.optBoolean("learned", true) ?: true, step?.str("get"), mats, train,
            step?.optBoolean("grey") ?: false, step?.str("alt"), step?.int("from") ?: 0, step?.str("diff"),
            opts, if (p.has("adv")) p.optBoolean("adv") else null)
    }

    /** the guide for [prof]'s page: same profession (by name) and, when both say, the same character */
    fun guideFor(g: Guide?, prof: Profession?, who: String): Guide? {
        if (g == null || prof == null) return null
        if (!g.prof.equals(prof.name, ignoreCase = true)) return null
        if (g.who.isNotEmpty() && who.isNotEmpty() && g.who != who) return null
        return g
    }

    /** the guide's recipe in [book], or null (not learned yet, or not matched) */
    fun guideRecipe(g: Guide?, book: Book?): Recipe? {
        if (g == null || book == null) return null
        g.rid?.let { id -> book.recipe(id)?.let { return it } }
        val name = g.recipe ?: return null
        return book.recipes.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    /** the card's lines: heading, what to craft, materials, training (the last two may be null) */
    class GuideLines(val head: String, val main: String, val mats: String?, val matsShort: Boolean, val train: String?, val trainNow: Boolean)

    /**
     * The card's words go through [Tr] (es / fr: whole sentences, as plain words or templates, so a translation can reorder them);
     * the heading is short (terse page text): "LevelSmith · Step 12/40 · 150/300".
     */
    fun guideLines(g: Guide): GuideLines {
        val head = if (g.steps > 0 && !g.done) "LevelSmith  ·  " + Tr.t("Step ${g.stepNo}/${g.steps}") + "  ·  ${g.skill}/${g.total}"
                   else "LevelSmith  ·  ${g.skill}/${g.total}"
        val main = when {
            g.done -> Tr.t("Route complete")
            g.recipe == null -> Tr.t("Next step not matched yet")
            g.crafts > 0 && g.to > 0 -> Tr.t("Craft ${g.recipe} ×${g.crafts} (to ${g.to})")
            g.crafts > 0 -> Tr.t("Craft ${g.recipe} ×${g.crafts}")
            else -> Tr.t("Craft ${g.recipe}")
        }
        val short = g.mats.filter { it.have < it.need }
        val mats = when {
            g.grey && !g.done -> g.alt ?: Tr.t("Grey now: no more points from this")
            g.done || g.mats.isEmpty() -> null
            short.isEmpty() -> Tr.t("Materials ready")
            else -> Tr.t("Need " + short.joinToString(", ") { "${it.need - it.have} ${it.name ?: Tr.t("item ${it.item}")}" })
        }
        val t = g.train
        val train = t?.let {
            val where = listOfNotNull(it.trainer, it.zone).joinToString(", ")
            val what = it.how ?: Tr.t("Train ${it.rank}")
            when (it.status) {
                "ready" -> if (where.isNotEmpty()) Tr.t("$what now: $where") else Tr.t("$what now")
                "level" -> Tr.t("$what at level ${it.level}")
                else -> Tr.t("$what at skill ${it.at}")
            }
        }
        val mainShown = when {
            !g.learned && !g.done && g.recipe != null -> Tr.t("$main (not learned)")
            g.grey && !g.done -> Tr.t("$main (grey)")
            else -> main
        }
        return GuideLines(head, mainShown, mats, short.isNotEmpty() || (g.grey && !g.done), train, t?.status == "ready")
    }

    // ---------------------------------------------------------------- the Guide tab (feat/levelsmith-hide)

    /**
     * THE GUIDE TAB's words (the rail's Guide entry: the current step in full; LevelSmith's own window stays off the top screen, Hub
     * hub98). Every line through [Tr] (es / fr); null = not shown. [craft] how many more to make, [range] the step's skill range,
     * [learn] the recipe is not learned yet (where to get it), [grey] + [alt] the game shows it grey already (LevelSmith's own advice
     * in its words), [train] the next training as the card says it
     */
    class GuidePage(val step: String?, val craft: String?, val range: String?, val learn: String?, val grey: String?, val alt: String?,
                    val train: String?, val trainNow: Boolean)

    fun guidePage(g: Guide): GuidePage {
        val lines = guideLines(g)
        val live = !g.done
        val step = if (g.steps > 0 && live) Tr.t("Step ${g.stepNo}/${g.steps}") else null
        val craft = when {
            !live -> Tr.t("Route complete")
            g.recipe == null -> Tr.t("Next step not matched yet")
            g.crafts > 0 -> Tr.t("Craft ${g.crafts} more")
            else -> null
        }
        val range = when {
            !live || g.to <= 0 -> null
            g.from > 0 -> Tr.t("Skill ${g.from} to ${g.to}")
            else -> Tr.t("Until skill ${g.to}")
        }
        val learn = if (live && !g.learned && g.recipe != null) (g.get?.let { Tr.t("Learn it first: $it") } ?: Tr.t("Learn it first")) else null
        val grey = if (live && g.grey) Tr.t("Grey now: no more points from this") else null
        val alt = if (live && g.grey) g.alt else null
        return GuidePage(step, craft, range, learn, grey, alt, lines.train, lines.trainNow)
    }
}

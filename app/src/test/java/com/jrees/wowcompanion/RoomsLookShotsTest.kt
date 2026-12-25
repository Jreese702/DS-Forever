package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * THE ROOMS' LOOK (issue 752, a player: "the proffesions, lfg, talents window need some love"): Professions, Group Finder and Talents FULL
 * of sample data as the add-on sends it, each tab, the empty states and one with the controller's cursor, beside the Character, Spellbook
 * and Quests rooms for the comparison. Drawn off-device at 1240 x (1080 - the bar) in Classic, one of each target room in OLED Bronze.
 *
 * A render only (no assertion), and only when ROOMS_SHOTS_DIR is set; ROOMS_ART_ROOT = an art root laid out like the app's (ui/kit, fonts,
 * icons.pak). ROOMS_LANG = en (default), es or fr. The pictures are the game's art: they are never committed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RoomsLookShotsTest {
    private val out: File? = System.getenv("ROOMS_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var padN = 0

    @Before fun art() {
        assumeTrue(out != null)
        System.getenv("ROOMS_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root
        }
        Tr.init(app); Settings.init(app); Tr.setChoice(app, System.getenv("ROOMS_LANG") ?: "en"); Theme.use("classic")
        ProfessionsStore.init(app)
    }

    @After fun done() { Theme.use("classic"); Tr.setChoice(app, "auto") }

    // ---------------------------------------------------------------- drawing

    private fun frame(v: View, b: Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        System.currentTimeMillis().let { GameInput.gate.note(it - 11_000L); GameInput.gate.note(it) }   // the game is live
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        ShadowSystemClock.advanceBy(Duration.ofMillis(400L))
        ShadowLooper.idleMainLooper()
        return b
    }

    /** a few frames (icons decode off the UI thread, motions end), then the picture */
    private fun shot(name: String, v: View) {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0..3) { frame(v, b); Thread.sleep(120); ShadowLooper.idleMainLooper() }
        frame(v, b)
        out!!.mkdirs()
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun f(o: Any, name: String) = o.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun set(o: Any, name: String, value: Any?) = f(o, name).set(o, value)
    /** a room's private cursor place: its Fk [name], with [arg] for the ones that carry one */
    private fun fk(room: String, name: String, arg: Any? = null): Any {
        val k = Class.forName("com.jrees.wowcompanion.$room\$Fk\$$name")
        return if (arg == null) k.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        else k.declaredConstructors.first { it.parameterCount == 1 }.apply { isAccessible = true }.newInstance(arg)
    }

    private fun arr(vararg o: Any) = JSONArray().also { a -> o.forEach { a.put(it) } }
    private fun obj(vararg kv: Pair<String, Any?>) = JSONObject().also { o -> kv.forEach { (k, v) -> if (v != null) o.put(k, v) } }

    // ---------------------------------------------------------------- Professions

    private val WHO = "Tharn-Realm"
    private val SMITH = 164; private val MINING = 186; private val COOKING = 185

    private val words = obj("title" to "Professions", "first" to "First Profession", "second" to "Second Profession",
        "missing" to "Professions can be learned from trainers.", "cookName" to "Cooking", "cookMissing" to "Visit a trainer to learn cooking.",
        "fishName" to "Fishing", "fishMissing" to "Visit a trainer to learn fishing.", "faidName" to "First Aid",
        "faidMissing" to "Visit a trainer to learn first aid.  First aid lets you turn cloth into bandages.",
        "reagents" to "Reagents:", "requires" to "Requires: %s", "create" to "Create", "createAll" to "Create All", "createAllFmt" to "%s [%d]",
        "search" to "Search", "makeable" to "Have Materials", "skillUp" to "Has skill up", "track" to "Track")

    private fun profDoc(open: Int, sel: Int?, learned: Boolean = true, mode: String = "page"): JSONObject {
        val list = JSONArray()
        if (learned) {
            list.put(obj("pos" to 1, "id" to SMITH, "name" to "Blacksmithing", "icon" to 136241, "rank" to 128, "max" to 150, "main" to true,
                "craft" to true, "oslot" to 2, "btn" to arr(obj("n" to "Blacksmithing", "icon" to 136241, "rec" to true, "o" to true))))
            list.put(obj("pos" to 2, "id" to MINING, "name" to "Mining", "icon" to 136248, "rank" to 141, "max" to 150, "main" to true, "craft" to true,
                "oslot" to 3, "btn" to arr(obj("n" to "Smelting", "icon" to 135811, "rec" to true, "o" to true),
                    obj("n" to "Find Minerals", "icon" to 136025, "trk" to 1, "ton" to 7, "toff" to 8))))
            list.put(obj("pos" to 3, "id" to 129, "name" to "First Aid", "icon" to 135966, "rank" to 95, "max" to 150, "craft" to true, "oslot" to 4,
                "btn" to arr(obj("n" to "First Aid", "icon" to 135966, "rec" to true, "o" to true))))
            list.put(obj("pos" to 4, "id" to 356, "name" to "Fishing", "icon" to 136245, "rank" to 62, "max" to 75,
                "btn" to arr(obj("n" to "Fishing", "icon" to 136245))))
            list.put(obj("pos" to 5, "id" to COOKING, "name" to "Cooking", "icon" to 133971, "rank" to 71, "max" to 75, "craft" to true, "oslot" to 5,
                "btn" to arr(obj("n" to "Cooking", "icon" to 133971, "rec" to true, "o" to true), obj("n" to "Basic Campfire", "icon" to 135805))))
        }
        val ctl = JSONObject()
        for (i in 1..26) ctl.put("make:$i", i - 1)
        ctl.put("all", 26).put("track", 27).put("untrack", 28).put("book", 29).put("page", 30).put("free", 31).put("forget:1", 32).put("forget:2", 33)
            .put("space", 38).put("fav", 39).put("kbd", 36).put("nokbd", 37).put("ench", 35)
        return obj("type" to "prof", "v" to "p34", "who" to WHO, "list" to list, "open" to open.takeIf { it != 0 }, "openListed" to true,
            "held" to true, "mode" to mode, "tabs" to true, "sel" to sel, "ctl" to ctl, "str" to words, "win" to true,
            "pad" to obj("rows" to obj("prof" to 0, "profsel" to 1, "profopen" to 2)))
    }

    /** one recipe: "Bronze Bar x6" reagents by name out of [goods] */
    private class R(val id: Int, val name: String, val cat: Int, val diff: Int, val icon: Int, val q: Int, val n: Int, val reag: String,
                    val req: String = "Blacksmith Hammer,Anvil", val tip: JSONArray? = null, val makes: Int = 1,
                    /** the skill at which it turns grey, as the game sends it (0 = a made-up one, by its place in the list) */
                    val grey: Int = 0,
                    /** what it requires is not here (no anvil); a cooldown in seconds; an enchant */
                    val unmet: Boolean = false, val cd: Int = 0, val ench: Boolean = false)

    private val goods = mapOf(
        "Copper Bar" to (2840 to 133216), "Bronze Bar" to (2841 to 133227), "Silver Bar" to (2842 to 133215), "Iron Bar" to (3575 to 133232),
        "Tin Bar" to (3576 to 133219), "Copper Ore" to (2770 to 134566), "Tin Ore" to (2771 to 134579), "Silver Ore" to (2775 to 135242), "Iron Ore" to (2772 to 134572),
        "Rough Stone" to (2835 to 135232), "Coarse Stone" to (2836 to 135234), "Heavy Stone" to (2838 to 135237),
        "Rough Grinding Stone" to (3470 to 135243), "Coarse Grinding Stone" to (3478 to 135244), "Weak Flux" to (2880 to 134327),
        "Linen Cloth" to (2589 to 132889), "Wool Cloth" to (2592 to 132911), "Light Leather" to (2318 to 134252), "Medium Leather" to (2319 to 134254),
        "Tigerseye" to (818 to 134104), "Shadowgem" to (1210 to 134116), "Moss Agate" to (1206 to 134106),
        "Stringy Wolf Meat" to (2672 to 133970), "Boar Ribs" to (2677 to 133974), "Mild Spices" to (2678 to 133849), "Crawler Meat" to (2674 to 134007),
        "Clam Meat" to (5503 to 134007), "Small Egg" to (6889 to 132832))

    private fun line(t: String, c: String = "ffffff", r: String? = null) = obj("t" to t, "c" to c, "r" to r, "rc" to if (r != null) "ffffff" else null)

    private val smithCats = listOf("Stones", "Weapons", "Chest", "Legs", "Belts", "Boots", "Gloves", "Bracers", "Rods")
    private val smith by lazy { listOf(
        R(2660, "Rough Sharpening Stone", 1, 3, 135248, 1, 14, "Rough Stone x1", ""),
        R(2665, "Coarse Sharpening Stone", 1, 2, 135249, 1, 8, "Coarse Stone x1", ""),
        R(3326, "Coarse Grinding Stone", 1, 1, 135244, 1, 4, "Coarse Stone x2", ""),
        R(3116, "Coarse Weightstone", 1, 2, 135256, 1, 6, "Coarse Stone x1,Wool Cloth x1", ""),
        R(3491, "Big Bronze Knife", 2, 0, 135640, 2, 2, "Bronze Bar x6,Medium Leather x4,Rough Grinding Stone x2,Tigerseye x1",
            tip = arr(line("Big Bronze Knife", "1eff00"), line("Binds when equipped"), line("One-Hand", r = "Dagger"), line("17 - 32 Damage", r = "Speed 2.00"),
                line("(12.3 damage per second)"), line("+3 Agility"), line("+2 Stamina"), line("Requires Level 20"))),
        R(3296, "Heavy Bronze Mace", 2, 0, 133476, 2, 0, "Bronze Bar x8,Moss Agate x1,Shadowgem x1,Rough Grinding Stone x2,Medium Leather x2"),
        R(6518, "Iridescent Hammer", 2, 0, 133042, 2, 0, "Bronze Bar x10,Moss Agate x1,Coarse Grinding Stone x2"),
        R(3492, "Hardened Iron Shortsword", 2, 0, 135346, 2, 0, "Iron Bar x6,Coarse Grinding Stone x2,Medium Leather x3"),
        R(2740, "Bronze Mace", 2, 1, 133477, 1, 3, "Bronze Bar x6,Medium Leather x1"),
        R(2741, "Bronze Axe", 2, 1, 132393, 1, 2, "Bronze Bar x7,Medium Leather x1"),
        R(2742, "Bronze Shortsword", 2, 2, 135321, 1, 3, "Bronze Bar x5,Medium Leather x2"),
        R(9986, "Bronze Greatsword", 2, 1, 135343, 1, 1, "Bronze Bar x12,Medium Leather x2"),
        R(3292, "Heavy Copper Broadsword", 2, 3, 135328, 2, 1, "Copper Bar x14,Rough Grinding Stone x2,Tigerseye x2,Medium Leather x2"),
        R(2738, "Copper Axe", 2, 3, 132392, 1, 5, "Copper Bar x6,Linen Cloth x1"),
        R(2673, "Silvered Bronze Breastplate", 3, 0, 132741, 2, 1, "Bronze Bar x10,Silver Bar x2,Rough Grinding Stone x2"),
        R(2670, "Rough Bronze Cuirass", 3, 1, 132740, 1, 2, "Bronze Bar x7"),
        R(3321, "Copper Chain Vest", 3, 3, 132624, 1, 6, "Copper Bar x2,Linen Cloth x1"),
        R(2668, "Rough Bronze Leggings", 4, 2, 134583, 1, 3, "Bronze Bar x6"),
        R(2662, "Copper Chain Pants", 4, 3, 134584, 1, 7, "Copper Bar x4"),
        R(2666, "Runed Copper Belt", 5, 3, 132493, 2, 3, "Copper Bar x10"),
        R(7817, "Rough Bronze Boots", 6, 2, 132535, 1, 2, "Bronze Bar x6,Rough Grinding Stone x2"),
        R(3333, "Silvered Bronze Gauntlets", 7, 0, 132938, 2, 1, "Bronze Bar x8,Silver Bar x1,Rough Grinding Stone x2"),
        R(2672, "Patterned Bronze Bracers", 8, 1, 132602, 2, 1, "Bronze Bar x5,Coarse Grinding Stone x2"),
        R(7818, "Silver Rod", 9, 3, 135138, 1, 2, "Silver Bar x1,Rough Grinding Stone x2")) }

    private val mining by lazy { listOf(
        R(2657, "Smelt Copper", 1, 3, 133216, 1, 18, "Copper Ore x1", "Forge"),
        R(3304, "Smelt Tin", 1, 3, 133219, 1, 6, "Tin Ore x1", "Forge"),
        R(2659, "Smelt Bronze", 1, 2, 133227, 1, 9, "Copper Bar x1,Tin Bar x1", "Forge", makes = 2),
        R(2658, "Smelt Silver", 1, 1, 133215, 2, 2, "Silver Ore x1", "Forge"),
        R(3307, "Smelt Iron", 1, 0, 133232, 1, 0, "Iron Ore x1", "Forge")) }

    private val cooking by lazy { listOf(
        R(2540, "Charred Wolf Meat", 1, 3, 133974, 1, 4, "Stringy Wolf Meat x1", "Cooking Fire"),
        R(8604, "Herb Baked Egg", 1, 2, 132834, 1, 2, "Small Egg x1,Mild Spices x1", "Cooking Fire"),
        R(2541, "Coyote Steak", 1, 1, 133974, 1, 0, "Stringy Wolf Meat x1", "Cooking Fire"),
        R(2795, "Beer Basted Boar Ribs", 1, 2, 134004, 1, 1, "Boar Ribs x1,Mild Spices x1", "Cooking Fire"),
        R(6501, "Clam Chowder", 1, 0, 132804, 1, 0, "Clam Meat x1,Mild Spices x1", "Cooking Fire"),
        R(2544, "Crab Cake", 1, 0, 133950, 1, 3, "Crawler Meat x1,Mild Spices x1", "Cooking Fire")) }

    private fun bookDoc(id: Int, name: String, rank: Int, max: Int, cats: List<String>, rs: List<R>, fav: List<Int>, catIds: List<Int> = cats.indices.map { it + 1 }): JSONObject {
        val ca = JSONArray(); val ra = JSONArray()
        cats.forEachIndexed { i, n -> ca.put(obj("id" to catIds[i], "name" to n, "ord" to i)) }
        rs.forEachIndexed { k, r ->
            val reag = JSONArray()
            for (g in r.reag.split(",")) {
                val n = g.substringBeforeLast(" x"); val (item, icon) = goods.getValue(n)
                reag.put(obj("item" to item, "need" to g.substringAfterLast(" x").toInt(), "name" to n, "icon" to icon, "q" to 1))
            }
            val req = JSONArray()
            r.req.split(",").filter { it.isNotEmpty() }.forEach { req.put(obj("name" to it, "met" to !r.unmet)) }
            ra.put(obj("id" to r.id, "name" to r.name, "cat" to r.cat, "icon" to r.icon, "diff" to r.diff, "ups" to 1, "n" to r.n, "multi" to true,
                "slot" to k + 1, "triv" to (if (r.grey > 0) r.grey else 300 - k), "cd" to r.cd, "ench" to r.ench, "req" to req, "reag" to reag, "tip" to r.tip,
                "out" to obj("item" to r.id + 100000, "name" to r.name.removePrefix("Smelt ").let { if (r.name.startsWith("Smelt")) "$it Bar" else it },
                    "icon" to r.icon, "q" to r.q, "min" to r.makes, "max" to r.makes)))
        }
        return obj("type" to "profrec", "who" to WHO, "id" to id, "name" to name, "rank" to rank, "max" to max, "cats" to ca, "r" to ra, "fav" to JSONArray(fav))
    }

    private fun bags(): JSONObject {
        val have = mapOf("Copper Bar" to 31, "Bronze Bar" to 19, "Silver Bar" to 2, "Rough Stone" to 14, "Coarse Stone" to 8, "Rough Grinding Stone" to 5,
            "Coarse Grinding Stone" to 2, "Linen Cloth" to 22, "Wool Cloth" to 6, "Medium Leather" to 9, "Tigerseye" to 2, "Shadowgem" to 1,
            "Copper Ore" to 18, "Tin Ore" to 6, "Tin Bar" to 9, "Silver Ore" to 2, "Stringy Wolf Meat" to 4, "Small Egg" to 2, "Mild Spices" to 7,
            "Boar Ribs" to 1, "Crawler Meat" to 3)
        val items = JSONArray()
        have.forEach { (n, c) -> items.put(obj("id" to goods.getValue(n).first, "count" to c)) }
        return obj("items" to items)
    }

    /** the real room: [open] the profession shown (0 = the Overview), [chosen] its recipe */
    private fun professions(open: Int, chosen: Int? = null, level: Int = 3): ProfessionsView {
        val now = System.currentTimeMillis()
        // every book seen while its profession was open (their counts on the Overview's cards), the last one is open now
        ProfessionsStore.onProf(profDoc(SMITH, null), now)
        ProfessionsStore.onBook(bookDoc(SMITH, "Blacksmithing", 128, 150, smithCats, smith, listOf(3491, 2673, 2665)), now)
        ProfessionsStore.onBook(bookDoc(MINING, "Mining", 141, 150, listOf("Smelting"), mining, emptyList()), now)
        ProfessionsStore.onBook(bookDoc(COOKING, "Cooking", 71, 75, listOf("Food"), cooking, listOf(2544)), now)
        ProfessionsStore.onProf(profDoc(open, chosen, mode = if (open == 0) "book" else "page"), now)
        ProfessionsStore.onBags(bags())
        val v = ProfessionsView(app)
        v.tapSink = { true }                                  // a render: nothing reaches a game
        frame(v)
        if (open != 0) {
            ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, open)
            @Suppress("UNCHECKED_CAST")
            if (chosen != null) (f(v, "chosen").get(v) as HashMap<Int, Int>)[open] = chosen
            // issue 752: the page's levels (3 = the recipe open, 2 = its category's list, 1 = the categories)
            if (chosen != null && level > 1) v.showRecipe(open, chosen, entering = false)
            if (level == 2) f(v, "level").setInt(v, 2)
        }
        v.refresh(); frame(v)
        return v
    }

    private fun profCursor(v: ProfessionsView, name: String, arg: Any? = null) {
        frame(v); set(v, "focus", fk("ProfessionsView", name, arg))
        ProfessionsView::class.java.getDeclaredMethod("keepInView").apply { isAccessible = true }.invoke(v)   // as a D-pad step does
    }

    @Test fun professionsShots() {
        shot("professions_1_recipe_selected", professions(SMITH, 3491).also { profCursor(it, "Create") })
        shot("professions_2_cursor_on_recipe", professions(SMITH, 2742, 2).also { profCursor(it, "Rec", 2742) })
        shot("professions_3_overview", professions(0))
        shot("professions_4_mining", professions(MINING, 2659).also { profCursor(it, "Tab", MINING) })
        shot("professions_5_cooking", professions(COOKING, 2795, 2).also { profCursor(it, "Rec", 2795) })
        shot("professions_6_cursor_on_category", professions(SMITH, 2665, 1).also { profCursor(it, "Cat", 1) })
        ProfessionsStore.onProf(profDoc(0, null, learned = false, mode = "book"), System.currentTimeMillis())
        shot("professions_7_empty_none_learned", ProfessionsView(app).also { it.tapSink = { true } })
        // First Aid was never opened in the game: its page has no recipes to show yet
        professions(0)
        ProfessionsStore.onProf(profDoc(0, null), System.currentTimeMillis())
        shot("professions_8_empty_not_seen_yet", ProfessionsView(app).also { v ->
            v.tapSink = { true }; frame(v)
            ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 129)
        })
        Theme.use("oled_bronze")
        shot("professions_1_recipe_selected_oled_bronze", professions(SMITH, 3491).also { profCursor(it, "Create") })
    }

    // ---- the same menu for professions of another shape. The recipes named here, the skill at which each turns grey and its colour are the
    // game's own (this client's SkillLineAbility); THE CATEGORIES' NAMES AND COUNTS ARE SAMPLES (their name table is not at hand)

    /** a profession to show instead of the sample's Blacksmithing (or with its own place on the character: First Aid, Cooking) */
    private class Trade(val id: Int, val name: String, val icon: Int, val rank: Int, val max: Int, val cats: List<String>, val recipes: List<R>,
                        val fav: List<Int> = emptyList(), val catIds: List<Int> = cats.indices.map { it + 1 })

    /** a recipe that turns yellow at [low] and grey at [grey]: its colour at skill [rank] as the game works it out */
    private fun at(rank: Int, id: Int, name: String, cat: Int, low: Int, grey: Int, icon: Int, q: Int = 1, n: Int = 0, reag: String = "Linen Cloth x1", req: String = "") =
        R(id, name, cat, when { rank >= grey -> 3; rank * 2 >= low + grey -> 2; rank >= low -> 1; else -> 0 }, icon, q, n, reag, req, grey = grey)

    /** a category of [n] recipes of which the picture shows only the first one's icon and the count */
    private fun kind(cat: Int, n: Int, icon: Int) = (0 until n).map { R(700000 + cat * 100 + it, "Sample ${it + 1}", cat, 1, icon, 1, 0, "Linen Cloth x1", "", grey = 200 - it) }

    /** the sample's Blacksmithing recipes with the game's own colours at 128 */
    private val smithTrue by lazy {
        val low = mapOf(2660 to (15 to 55), 2665 to (40 to 55), 3326 to (50 to 75), 3116 to (40 to 55), 3491 to (110 to 140), 3296 to (135 to 165), 6518 to (145 to 175),
            3492 to (160 to 185), 2740 to (115 to 145), 2741 to (120 to 150), 2742 to (125 to 155), 9986 to (135 to 165), 3292 to (110 to 150), 2738 to (60 to 100),
            2673 to (135 to 165), 2670 to (120 to 150), 3321 to (70 to 110), 2668 to (120 to 150), 2662 to (50 to 90), 2666 to (85 to 125), 7817 to (100 to 130),
            3333 to (140 to 170), 2672 to (125 to 155), 7818 to (80 to 85))
        smith.map { r -> val (l, g) = low.getValue(r.id); R(r.id, r.name, r.cat, at(128, 0, "", 0, l, g, 0).diff, r.icon, r.q, r.n, r.reag, r.req, r.tip, r.makes, g) }
    }
    private val smithing by lazy { Trade(SMITH, "Blacksmithing", 136241, 128, 150, smithCats, smithTrue, listOf(3491, 2673, 2665)) }

    private val tailoring by lazy {
        val c = listOf(Triple("Cloth", 4, 132893), Triple("Chest", 14, 132664), Triple("Legs", 7, 134587), Triple("Belts", 5, 132494), Triple("Boots", 8, 132543),
            Triple("Gloves", 7, 132951), Triple("Bracers", 3, 132606), Triple("Shoulders", 6, 135033), Triple("Hats", 5, 133131), Triple("Cloaks", 5, 133764),
            Triple("Shirts", 11, 135009), Triple("Dresses", 3, 132665), Triple("Bags", 6, 133628), Triple("Reagent Bags", 3, 133634))
        Trade(197, "Tailoring", 136249, 212, 225, c.map { it.first }, c.flatMapIndexed { i, k -> kind(i + 1, k.second, k.third) }, listOf(700100, 701300))
    }
    /** the categories' numbers are the game's, so the room's own pictures for them show; an enchant's icon is always the same one */
    private val enchanting by lazy {
        val c = listOf(Triple("Weapon", 5, 2502), Triple("Two-Handed Weapon", 4, 2501), Triple("Shield", 4, 2503), Triple("Chest", 7, 2495), Triple("Cloak", 7, 2506),
            Triple("Bracers", 11, 2496), Triple("Gloves", 3, 2497), Triple("Boots", 4, 2500), Triple("Wands", 3, 2512), Triple("Rods", 2, 2491))
        Trade(333, "Enchanting", 136244, 172, 225, c.map { it.first }, c.flatMapIndexed { i, k ->
            kind(k.third, k.second, when (k.third) { 2512 -> 135469; 2491 -> 135225; else -> 135913 }) }, listOf(949600), c.map { it.third })
    }
    private val alchemy by lazy {
        val c = listOf(Triple("Healing and Mana", 9, 134831), Triple("Potions", 11, 134797), Triple("Elixirs", 14, 134812), Triple("Oils and Dyes", 4, 134806), Triple("Transmutation", 2, 133216))
        Trade(171, "Alchemy", 136240, 226, 300, c.map { it.first }, c.flatMapIndexed { i, k -> kind(i + 1, k.second, k.third) }, listOf(700100, 700300, 700301))
    }
    private val cook by lazy {
        val f = "Cooking Fire"
        Trade(COOKING, "Cooking", 133971, 71, 75, listOf("Meat", "Fish", "Eggs"), listOf(
            at(71, 2542, "Goretusk Liver Pie", 1, 90, 130, 133952, n = 0, reag = "Boar Ribs x1,Mild Spices x1", req = f),
            at(71, 2541, "Coyote Steak", 1, 90, 130, 133974, n = 0, reag = "Stringy Wolf Meat x1", req = f),
            at(71, 6499, "Boiled Clams", 2, 90, 130, 133966, n = 0, reag = "Clam Meat x1", req = f),
            at(71, 2795, "Beer Basted Boar Ribs", 1, 60, 100, 134004, n = 1, reag = "Boar Ribs x1,Mild Spices x1", req = f),
            at(71, 2539, "Spiced Wolf Meat", 1, 50, 90, 134021, n = 4, reag = "Stringy Wolf Meat x1,Mild Spices x1", req = f),
            at(71, 2538, "Charred Wolf Meat", 1, 45, 85, 133974, n = 4, reag = "Stringy Wolf Meat x1", req = f),
            at(71, 2540, "Roasted Boar Meat", 1, 45, 85, 133970, n = 1, reag = "Boar Ribs x1", req = f),
            at(71, 7751, "Brilliant Smallfish", 2, 45, 85, 133889, n = 0, reag = "Crawler Meat x1", req = f),
            at(71, 8604, "Herb Baked Egg", 3, 45, 85, 132834, n = 2, reag = "Small Egg x1,Mild Spices x1", req = f)), listOf(2795))
    }
    /** the same cook later: more recipes than the short list takes, so the first page comes */
    private val cookLater by lazy {
        val c = listOf(Triple("Meat", 14, 134003), Triple("Fish", 6, 133889), Triple("Soups and Stews", 5, 134020), Triple("Eggs", 3, 132834), Triple("Drinks", 2, 132802))
        Trade(COOKING, "Cooking", 133971, 178, 225, c.map { it.first }, c.flatMapIndexed { i, k -> kind(i + 1, k.second, k.third) }, listOf(700100))
    }
    private val firstAid by lazy {
        Trade(129, "First Aid", 135966, 95, 150, listOf("Bandages", "Antidotes"), listOf(
            at(95, 3277, "Wool Bandage", 1, 80, 150, 133684, n = 6, reag = "Wool Cloth x1"),
            at(95, 7934, "Anti-Venom", 2, 80, 150, 132801, n = 0, reag = "Small Egg x1"),
            at(95, 3276, "Heavy Linen Bandage", 1, 50, 100, 133688, n = 11, reag = "Linen Cloth x2"),
            at(95, 3275, "Linen Bandage", 1, 30, 60, 133685, n = 22, reag = "Linen Cloth x1")))
    }

    /** a longer book: the mace takes SIX reagents and names what it is, so a long page and short reagents can be judged */
    private val smithLong by lazy { smith.map { if (it.id != 3296) it else R(3296, "Heavy Bronze Mace", 2, 0, 133476, 2, 0,
        "Bronze Bar x8,Moss Agate x1,Shadowgem x1,Rough Grinding Stone x2,Medium Leather x2,Weak Flux x2",
        tip = arr(line("Heavy Bronze Mace", "1eff00"), line("Binds when equipped"), line("Main Hand", r = "Mace"), line("25 - 47 Damage", r = "Speed 2.60"),
            line("(13.8 damage per second)"), line("+4 Strength"), line("+3 Stamina"), line("Requires Level 20"))) } }

    /** eight reagents: the detail must hold them without scrolling */
    private val smithEight by lazy { smithLong.map { if (it.id != 3296) it else R(3296, "Heavy Bronze Mace", 2, 0, 133476, 2, 0,
        "Bronze Bar x8,Moss Agate x1,Shadowgem x1,Rough Grinding Stone x2,Medium Leather x2,Weak Flux x2,Coarse Grinding Stone x1,Silver Bar x1", tip = it.tip) } }


    /** the room on the page of [t] at [level], by skill or by type, [chosen] its recipe; [edit] changes what the game says */
    private fun trade(t: Trade, level: Int, chosen: Int? = null, skill: Boolean = false, edit: (JSONObject) -> Unit = {}): ProfessionsView {
        professions(0)                                                         // the other books and the bags
        app.getSharedPreferences(ProfessionsView.PREFS, 0).edit().putBoolean(ProfessionsView.BY_SKILL, skill).commit()
        val now = System.currentTimeMillis()
        val doc = profDoc(t.id, chosen)
        val list = doc.getJSONArray("list")
        val slot = (0 until list.length()).firstOrNull { list.getJSONObject(it).getInt("id") == t.id } ?: 0
        list.getJSONObject(slot).put("id", t.id).put("name", t.name).put("icon", t.icon).put("rank", t.rank).put("max", t.max)
        edit(doc)
        ProfessionsStore.onProf(doc, now)
        ProfessionsStore.onBook(bookDoc(t.id, t.name, t.rank, t.max, t.cats, t.recipes, t.fav, t.catIds), now)
        val v = ProfessionsView(app)
        v.tapSink = { true }
        frame(v)
        call(v, "goTo", t.id)
        if (chosen != null && level > 1) v.showRecipe(t.id, chosen, entering = false)
        if (chosen != null && level == 2) { f(v, "level").setInt(v, 2); call(v, "layoutSearch") }
        v.refresh(); frame(v)
        return v
    }
    private fun call(v: ProfessionsView, name: String, arg: Int? = null): Any? =
        if (arg == null) ProfessionsView::class.java.getDeclaredMethod(name).apply { isAccessible = true }.invoke(v)
        else ProfessionsView::class.java.getDeclaredMethod(name, Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, arg)
    private fun pad(v: ProfessionsView, k: String) { v.onPad(obj("type" to "profpad", "k" to k, "n" to ++padN)); frame(v) }
    private fun words(v: ProfessionsView, t: String) { (f(v, "search").get(v) as android.widget.EditText).setText(t); frame(v) }

    private fun level(name: String, t: Trade, level: Int, chosen: Int?, cursor: String, arg: Any? = null, skill: Boolean = false,
                      edit: (JSONObject) -> Unit = {}, then: (ProfessionsView) -> Unit = {}) =
        shot(name, trade(t, level, chosen, skill, edit).also { profCursor(it, cursor, arg); then(it) })

    /** three of five being made, the third half cast; B is its cancel */
    private fun crafting(id: Int): (JSONObject) -> Unit = { d ->
        d.put("busy", obj("id" to id, "n" to 5, "made" to 2, "cast" to obj("d" to 60_000, "el" to 30_000))).put("bstop", true) }
    private fun with(t: Trade, vararg rs: R, rank: Int = t.rank) =
        Trade(t.id, t.name, t.icon, rank, t.max, t.cats, t.recipes.map { o -> rs.firstOrNull { it.id == o.id } ?: o }, t.fav, t.catIds)

    /** a long text (made up: what a trinket with many lines looks like) */
    private val longKnife by lazy { R(3491, "Big Bronze Knife of the Patient Quartermaster", 2, 0, 135640, 2, 2,
        "Bronze Bar x6,Medium Leather x4,Rough Grinding Stone x2,Tigerseye x1", grey = 140,
        tip = arr(line("Big Bronze Knife of the Patient Quartermaster", "1eff00"), line("Binds when equipped"), line("Unique"), line("One-Hand", r = "Dagger"),
            line("17 - 32 Damage", r = "Speed 2.00"), line("(12.3 damage per second)"), line("+3 Agility"), line("+2 Stamina"), line("Durability 50 / 50"),
            line("Classes: Warrior, Rogue, Hunter"), line("Requires Level 20"),
            line("Equip: Sample text that runs over several lines, so that the words of a long item can be judged in their place.", "1eff00"),
            line("Use: A second sample text, also long, with a few numbers such as 15 seconds and 2 minutes in it.", "1eff00"),
            line("\"Sharp enough.\"", "ffd100"), line("Sample Set (0/5)", "ffd100"), line("Sample Helmet", "808080"), line("Sample Gloves", "808080"),
            line("(2) Set: A sample bonus of 5.", "808080"))) }

    private fun guide(grey: Boolean = false) {
        val names = mapOf(2742 to "Bronze Shortsword", 2741 to "Bronze Axe", 2668 to "Rough Bronze Leggings")
        fun opt(n: Int, id: Int, tag: String?) = obj("k" to n, "id" to id, "name" to names[id], "cur" to (id == 2742), "tag" to tag, "guide" to (tag == null))
        ProfessionsStore.onGuide(obj("type" to "lsguide", "v" to "lsds1", "who" to "", "p" to obj("prof" to "Blacksmithing", "skill" to 128, "total" to 300, "done" to false,
            "n" to 6, "of" to 31, "step" to obj("n" to 8, "from" to 125, "to" to 140, "learned" to true, "rid" to 2742, "name" to "Bronze Shortsword", "grey" to grey),
            "mats" to arr(obj("id" to 2841, "name" to "Bronze Bar", "need" to 40, "have" to 19), obj("id" to 2319, "name" to "Medium Leather", "need" to 16, "have" to 9)),
            "train" to obj("rank" to "Expert", "st" to "ready", "who" to "Sample Trainer", "zone" to "Ironforge", "more" to true,
                "pos" to obj("c" to 0, "wx" to 10.0, "wy" to 20.0, "m" to 1455, "x" to 0.5, "y" to 0.4)),
            "adv" to false, "opts" to arr(opt(1, 2742, null), opt(2, 2741, "Guaranteed \u00b7 you can make 2 now"), opt(3, 2668, "Yellow \u00b7 usually a point")))))
    }
    private val guideKeys = listOf("opt:1", "opt:2", "opt:3", "adv:1", "adv:0", "trainer", "picker", "shop:1", "shop:0", "scope:rank", "scope:all")
    private fun noGuide() { for (n in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(n).apply { isAccessible = true }.set(ProfessionsStore, null) }

    /** issue 752: the page's three levels, both sorts, every state a player can come to */
    @Test fun professionsLevelShots() {
        noGuide()
        level("professions_L1_by_type", smithing, 1, null, "Cat", 2)
        level("professions_L1_by_skill", smithing, 1, null, "Cat", ProfessionsModel.SKILL, skill = true)
        level("professions_L2_category", smithing, 2, 3491, "Rec", 3491)
        level("professions_L2_last_rows", smithing, 2, 2738, "Rec", 2738)
        level("professions_L2_by_skill", smithing, 2, 3492, "Rec", 3492, skill = true)
        level("professions_L2_by_skill_grey", smithing, 2, 2666, "Rec", 2666, skill = true)
        level("professions_L3_recipe", smithing, 3, 3491, "Create")
        level("professions_L3_by_skill", smithing, 3, 3492, "Rec", 3492, skill = true)
        level("professions_L3_reagent_card", smithing, 3, 3491, "Reag", 1)
        // crafting: B is Cancel, on every level
        level("professions_craft_L1", smithing, 1, 3491, "Cat", 2, edit = crafting(3491))
        level("professions_craft_L2", smithing, 2, 3491, "Rec", 3491, edit = crafting(3491))
        level("professions_craft_L3", smithing, 3, 3491, "Create", edit = crafting(3491))
        // Create grey, and why
        level("professions_grey_L2_missing", smithing, 2, 3296, "Rec", 3296)
        level("professions_grey_L3_missing_eight_reagents", with(smithing, smithEight.first { it.id == 3296 }), 3, 3296, "Create")
        level("professions_grey_L3_missing_six_reagents", with(smithing, smithLong.first { it.id == 3296 }), 3, 3296, "Create")
        level("professions_grey_L2_no_anvil", with(smithing, R(2742, "Bronze Shortsword", 2, 2, 135321, 1, 3, "Bronze Bar x5,Medium Leather x2", unmet = true, grey = 155)), 2, 2742, "Rec", 2742)
        level("professions_grey_L3_no_anvil", with(smithing, R(2742, "Bronze Shortsword", 2, 2, 135321, 1, 3, "Bronze Bar x5,Medium Leather x2", unmet = true, grey = 155)), 3, 2742, "Create")
        level("professions_grey_L3_cooldown", with(smithing, R(2742, "Bronze Shortsword", 2, 2, 135321, 1, 3, "Bronze Bar x5,Medium Leather x2", cd = 5400, grey = 155)), 3, 2742, "Create")
        level("professions_long_text", with(smithing, longKnife), 3, 3491, "Text")
        level("professions_long_text_scrolled", with(smithing, longKnife), 3, 3491, "Text") { v -> repeat(12) { if (f(v, "focus").get(v) == fk("ProfessionsView", "Text")) pad(v, "PADDDOWN") }; profCursor(v, "Text") }
        // the search and the filter
        level("professions_search", smithing, 1, null, "Search") { v -> words(v, "bronze"); profCursor(v, "Rec", 2741) }
        level("professions_search_nothing", smithing, 1, null, "Search") { v -> words(v, "zzz"); profCursor(v, "Search") }
        level("professions_search_recipe", smithing, 1, null, "Search") { v -> words(v, "bronze"); profCursor(v, "Rec", 2741); pad(v, "PAD1") }
        level("professions_filter_L1", smithing, 1, null, "Filter") { v -> pad(v, "PAD1") }
        level("professions_filter_L2_on", smithing, 2, 2740, "Filter") { v -> pad(v, "PAD1"); pad(v, "PADDDOWN"); pad(v, "PAD1") }
        level("professions_filter_L3", smithing, 3, 2740, "Filter") { v -> pad(v, "PAD1") }
        val none = Trade(smithing.id, smithing.name, smithing.icon, 128, 150, smithing.cats, smithing.recipes)
        level("professions_no_favorites", none, 1, null, "Cat", ProfessionsModel.FAVORITES) { v -> pad(v, "PAD1") }
        // at the cap: a trainer first
        level("professions_cap_reached", Trade(smithing.id, smithing.name, smithing.icon, 150, 150, smithing.cats, smithing.recipes, smithing.fav), 1, null, "Cat",
            ProfessionsModel.SKILL - 1, skill = true)
        // as last seen: not open in the game
        level("professions_not_open_L1", smithing, 1, null, "Cat", 2, edit = { it.remove("open") })
        level("professions_not_open_L3", smithing, 3, 3491, "Rec", 3491, edit = { it.remove("open") })
    }

    /** the other professions' shapes, and LevelSmith's Guide */
    @Test fun professionsOtherShots() {
        noGuide()
        professions(0)                                                       // a book never opened in the game
        shot("professions_never_opened", ProfessionsView(app).also { v -> v.tapSink = { true }; frame(v); call(v, "goTo", 129) })
        level("professions_first_aid", firstAid, 2, 3277, "Rec", 3277)
        level("professions_first_aid_recipe", firstAid, 3, 3277, "Create")
        level("professions_cooking_short", cook, 2, 2795, "Rec", 2795)
        level("professions_enchanting", enchanting, 1, null, "Cat", 2502)
        val rune = R(700000 + 2502 * 100, "Enchant Weapon - Minor Striking", 2502, 1, 135913, 1, 3, "Mild Spices x2,Shadowgem x1", "Runed Copper Rod", ench = true, grey = 200)
        level("professions_enchanting_category", with(enchanting, rune), 2, rune.id, "Rec", rune.id)
        level("professions_enchanting_recipe", with(enchanting, rune), 3, rune.id, "Create")
        level("professions_many_categories", tailoring, 1, null, "Cat", 2)
        level("professions_many_categories_end", tailoring, 1, null, "Cat", 14)
        level("professions_many_categories_open", tailoring, 2, 701300, "Rec", 701300)
        level("professions_alchemy", alchemy, 1, null, "Cat", 1)
        shot("professions_mining", professions(MINING, 2659, 2).also { profCursor(it, "Rec", 2659) })
        shot("professions_overview", professions(0))
        guide()
        val keys: (JSONObject) -> Unit = { d -> d.put("gkeys", JSONObject().also { g -> guideKeys.forEachIndexed { i, k -> g.put(k, 40 + i) } }) }
        level("professions_guide_card", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, edit = keys)
        level("professions_guide_card_by_skill", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, skill = true, edit = keys)
        level("professions_guide_page", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, edit = keys) { v -> pad(v, "PAD1") }
        level("professions_guide_page_down", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, edit = keys) { v -> pad(v, "PAD1"); repeat(8) { pad(v, "PADDDOWN") } }
        level("professions_guide_shopping", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, edit = keys) { v ->
            val rows = listOf("Bronze Bar" to 84, "Medium Leather" to 40, "Coarse Thread" to 12, "Coarse Grinding Stone" to 22, "Iron Bar" to 60, "Weak Flux" to 9)
            ProfessionsStore.onShop(obj("type" to "lsshop", "v" to "lsds1", "who" to "", "p" to obj("prof" to "Blacksmithing", "scope" to "rank", "until" to 150, "cost" to 123456, "unp" to 2,
                "rows" to JSONArray().also { a -> rows.forEachIndexed { i, (n, c) -> a.put(obj("id" to 100 + i, "name" to n, "n" to c, "vendor" to (n == "Weak Flux"), "cost" to 1250)) } })),
                android.os.SystemClock.uptimeMillis())
            pad(v, "PAD1"); repeat(12) { pad(v, "PADDDOWN") } }
        ProfessionsStore.onShop(obj("type" to "lsshop", "p" to obj("off" to true)), 0L)
        level("professions_guide_recipe", smithing, 1, null, "Cat", ProfessionsModel.GUIDE, edit = keys) { v -> pad(v, "PAD1"); pad(v, "PAD1") }
        noGuide()
        Theme.use("oled_bronze")
        level("professions_L1_by_type_oled_bronze", smithing, 1, null, "Cat", 2)
        level("professions_L1_by_skill_oled_bronze", smithing, 1, null, "Cat", ProfessionsModel.SKILL, skill = true)
        level("professions_L2_category_oled_bronze", smithing, 2, 3491, "Rec", 3491)
        level("professions_L3_recipe_oled_bronze", smithing, 3, 3491, "Create")
        level("professions_first_aid_oled_bronze", firstAid, 2, 3277, "Rec", 3277)
    }

    // ---- the slide between two levels: only a hardware canvas shows it, so the room is recorded into a render node and drawn through a
    // renderer onto an image

    private fun board(v: ProfessionsView): Any = f(v, "board").get(v)!!
    private fun record(v: View, n: android.graphics.RenderNode) {
        n.setPosition(0, 0, W, H)
        val c = n.beginRecording(W, H)
        try { c.drawColor(Theme.ink); v.draw(c) } finally { n.endRecording() }
    }
    /** (the picture and its reader are never given back: on Windows Robolectric's release of one does not return) */
    private fun hardwareShot(name: String, v: View) {
        val reader = android.media.ImageReader.newInstance(W, H, android.graphics.PixelFormat.RGBA_8888, 2)
        val node = android.graphics.RenderNode("shot"); val r = android.graphics.HardwareRenderer()
        record(v, node)
        r.setSurface(reader.surface); r.setContentRoot(node); r.start()
        r.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val p = reader.acquireNextImage().planes[0]; val wide = p.rowStride / p.pixelStride
        val b = Bitmap.createBitmap(wide, H, Bitmap.Config.ARGB_8888); b.copyPixelsFromBuffer(p.buffer)
        kept.add(reader)
        out!!.mkdirs()
        File(out, "$name.png").outputStream().use { Bitmap.createBitmap(b, 0, 0, W, H).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val kept = ArrayList<Any>()
    /** the level changed by [go] with the page before it kept, as [Board.snap] does on a device; the slide has not moved yet */
    private fun slideStart(v: ProfessionsView, from: Int, to: Int, node: android.graphics.RenderNode, go: () -> Unit) {
        val b = board(v); val cl = b.javaClass
        val s = Class.forName("com.jrees.wowcompanion.ProfessionsView\$LevelSlide").declaredConstructors.first { it.parameterCount == 0 }.apply { isAccessible = true }.newInstance()
        val page = listOf("paint", "searchBox").map { cl.getDeclaredMethod(it, Canvas::class.java).apply { isAccessible = true } }
        s.javaClass.declaredMethods.first { it.name == "before" }.apply { isAccessible = true }
            .invoke(s, from > to, W, H, { c: Canvas -> page.forEach { it.invoke(b, c) } })
        go()
        set(b, "slide", s); f(b, "slideFrom").setInt(b, from)
        record(v, node)                                                          // the first frame: the new page recorded once
    }
    private fun slideAt(v: ProfessionsView, k: Float) { val b = board(v); f(b, "slideAt").setLong(b, android.os.SystemClock.uptimeMillis() - (k * 150f).toLong()) }

    @Test fun professionsSlideShots() {
        noGuide()
        val node = android.graphics.RenderNode("page")
        fun three(name: String, v: ProfessionsView) {
            for (k in listOf(10, 50, 85)) { slideAt(v, k / 100f); hardwareShot("professions_slide_${name}_$k", v) }
        }
        val v = trade(smithing, 1, null); profCursor(v, "Cat", 2)
        repeat(4) { frame(v); Thread.sleep(120) }
        slideStart(v, 1, 2, node) { v.onPad(obj("type" to "profpad", "k" to "PAD1", "n" to ++padN)) }; three("1_to_2", v)
        slideAt(v, 2f); repeat(3) { frame(v); Thread.sleep(120) }
        slideStart(v, 2, 3, node) { v.onPad(obj("type" to "profpad", "k" to "PAD1", "n" to ++padN)) }; three("2_to_3", v)
        slideAt(v, 2f); repeat(3) { frame(v); Thread.sleep(120) }
        slideStart(v, 3, 2, node) { v.onPad(obj("type" to "profpad", "k" to "PAD2", "n" to ++padN)) }; three("3_to_2", v)
    }

    /**
     * What the app's own thread does for one frame: the room recorded into a render node (a device's GPU then draws it). Not a device's
     * numbers, but the slide against a full page, and what is made again per frame.
     */
    @Test fun professionsTimes() {
        noGuide()
        val said = StringBuilder()
        val node = android.graphics.RenderNode("page")
        // (the JVM's own count of what a thread has made: Android's class path does not know it)
        val mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val made = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        fun time(name: String, v: ProfessionsView, each: () -> Unit = {}) {
            repeat(400) { each(); record(v, node) }
            val t = LongArray(400); val me = Thread.currentThread().id
            val a = made.invoke(mx, me) as Long
            for (i in t.indices) { each(); val s = System.nanoTime(); record(v, node); t[i] = System.nanoTime() - s }
            val kb = ((made.invoke(mx, me) as Long) - a) / t.size / 1024.0
            t.sort()
            said.append("%-26s median %.2f ms, 95%% %.2f ms, %.1f KB made per frame\n".format(name, t[200] / 1e6, t[380] / 1e6, kb))
        }
        for (l in 1..3) time("crafting, level $l", trade(smithing, l, 3491, edit = crafting(3491)).also { if (l == 1) profCursor(it, "Cat", 2) else profCursor(it, "Rec", 3491) })
        time("crafting, by skill", trade(smithing, 1, null, skill = true, edit = crafting(3491)).also { profCursor(it, "Cat", ProfessionsModel.SKILL) })
        time("many categories", trade(tailoring, 1, null, edit = crafting(1)).also { profCursor(it, "Cat", 2) })
        time("a reagent's card", trade(smithing, 3, 3491, edit = crafting(3491)).also { profCursor(it, "Reag", 1) })
        val v = trade(smithing, 1, null); profCursor(v, "Cat", 2); frame(v)
        slideStart(v, 1, 2, node) { v.onPad(obj("type" to "profpad", "k" to "PAD1", "n" to ++padN)) }
        time("a frame of the slide", v) { slideAt(v, 0.5f) }
        out!!.mkdirs(); File(out, "times.txt").writeText(said.toString())
    }

    // ---------------------------------------------------------------- Group Finder

    private fun gfCatalogue(): JSONObject {
        val dungeons = JSONArray()
        // id, name, suggested levels, group (the Scarlet Monastery's wings)
        for ((id, n, lv) in listOf(Triple(10, "Ragefire Chasm", 13 to 18), Triple(11, "Wailing Caverns", 17 to 24), Triple(12, "The Deadmines", 17 to 26),
            Triple(13, "Shadowfang Keep", 22 to 30), Triple(14, "Blackfathom Deeps", 24 to 32), Triple(15, "The Stockade", 24 to 32),
            Triple(16, "Gnomeregan", 29 to 38), Triple(17, "Razorfen Kraul", 29 to 38)))
            dungeons.put(obj("id" to id, "n" to n, "smin" to lv.first, "smax" to lv.second, "min" to lv.first - 3, "max" to 5, "dt" to 1, "sv" to (id == 13)))
        for ((k, w) in listOf("Graveyard" to (28 to 38), "Library" to (33 to 40), "Armory" to (36 to 42), "Cathedral" to (38 to 44)).withIndex())
            dungeons.put(obj("id" to 20 + k, "n" to w.first, "smin" to w.second.first, "smax" to w.second.second, "max" to 5, "dt" to 1, "g" to 1))
        fun cat(id: Int, n: String, slot: Int, dt: Int, max: Int, vararg acts: String) = obj("id" to id, "n" to n, "slot" to slot, "acts" to JSONArray().also { a ->
            acts.forEachIndexed { i, x -> a.put(obj("id" to id * 10 + i, "n" to x, "max" to max, "dt" to dt)) } })
        return obj("type" to "gfcat", "c" to obj("v" to "gf11", "lvl" to 30, "cats" to arr(
            obj("id" to 2, "n" to "Dungeons", "slot" to 1, "acts" to dungeons, "grp" to arr(obj("id" to 1, "n" to "Scarlet Monastery", "o" to 1))),
            cat(114, "Raids", 2, 0, 40, "Molten Core", "Onyxia's Lair", "Zul'Gurub"),
            cat(116, "Quests & Zones", 3, 4, 5, "Duskwood", "Hillsbrad Foothills", "Stranglethorn Vale"),
            cat(118, "PvP", 4, 4, 10, "Warsong Gulch", "Arathi Basin"),
            cat(120, "Custom", 5, 5, 5, "Custom").put("auto", true))))
    }

    private fun mem(n: String, lvl: Int, cls: String, cn: String, role: String, lead: Boolean = false) =
        obj("n" to n, "lvl" to lvl, "cls" to cls, "cn" to cn, "role" to role, "lead" to lead)
    private fun group(id: Int, acts: List<Int>, npf: Boolean, age: Int, vararg m: JSONObject): JSONObject {
        val l = m.first(); fun n(r: String) = m.count { it.optString("role") == r }
        // the places left by role: a party's 1 / 1 / 3, a raid's of 40 taken as 4 / 10 / 26
        val (t, h, d) = if (acts.any { it >= 1140 }) Triple(4, 10, 26) else Triple(1, 1, 3)
        return obj("id" to id, "leader" to l.optString("n"), "n" to m.size, "acts" to JSONArray(acts), "npf" to npf, "note" to true, "age" to age,
            "lvl" to l.optInt("lvl"), "cls" to l.optString("cls"), "cn" to l.optString("cn"), "mem" to arr(*m),
            "have" to obj("t" to n("TANK"), "h" to n("HEALER"), "d" to n("DAMAGER")),
            "need" to obj("t" to (t - n("TANK")), "h" to (h - n("HEALER")), "d" to (d - n("DAMAGER"))))
    }
    private fun solo(id: Int, n: String, lvl: Int, cls: String, cn: String, acts: List<Int>, roles: String, npf: Boolean = false) =
        obj("id" to id, "leader" to n, "n" to 1, "acts" to JSONArray(acts), "lvl" to lvl, "cls" to cls, "cn" to cn, "npf" to npf, "inv" to true, "slot" to id,
            "r" to obj("t" to ('t' in roles), "h" to ('h' in roles), "d" to ('d' in roles)))

    private fun results() = arr(
        group(1, listOf(13), true, 240, mem("Brannock", 27, "WARRIOR", "Warrior", "TANK", true), mem("Mirelle", 26, "PRIEST", "Priest", "HEALER"),
            mem("Ysolde", 25, "MAGE", "Mage", "DAMAGER"), mem("Fennick", 28, "ROGUE", "Rogue", "DAMAGER")),
        group(2, listOf(14, 15), false, 610, mem("Oswin", 30, "PALADIN", "Paladin", "HEALER", true), mem("Kethra", 29, "HUNTER", "Hunter", "DAMAGER")),
        group(3, listOf(20), false, 95, mem("Darrowe", 33, "WARLOCK", "Warlock", "DAMAGER", true), mem("Sennah", 34, "DRUID", "Druid", "TANK"),
            mem("Pellam", 32, "MAGE", "Mage", "DAMAGER")),
        solo(4, "Korvash", 29, "SHAMAN", "Shaman", listOf(13, 14), "hd", true),
        solo(5, "Liriel", 31, "DRUID", "Druid", listOf(16), "th"),
        solo(6, "Tobrin", 27, "ROGUE", "Rogue", listOf(12, 13, 14, 15), "d"),
        solo(7, "Hestia", 30, "PRIEST", "Priest", listOf(15), "h"))

    /** the long ones: a player with six activities; [raid]: a group of eight */
    private fun soloLong() = arr(solo(4, "Korvash", 29, "SHAMAN", "Shaman", listOf(12, 13, 14, 15, 16, 17), "hd", true), solo(5, "Liriel", 31, "DRUID", "Druid", listOf(16), "th"))
    private fun raid() = arr(group(1, listOf(1140), true, 300, mem("Brannock", 60, "WARRIOR", "Warrior", "TANK", true), mem("Mirelle", 60, "PRIEST", "Priest", "HEALER"),
        mem("Ysolde", 60, "MAGE", "Mage", "DAMAGER"), mem("Fennick", 59, "ROGUE", "Rogue", "DAMAGER"), mem("Oswin", 60, "PALADIN", "Paladin", "HEALER"),
        mem("Kethra", 60, "HUNTER", "Hunter", "DAMAGER"), mem("Darrowe", 58, "WARLOCK", "Warlock", "DAMAGER"), mem("Sennah", 60, "DRUID", "Druid", "TANK")))

    private val classNames = listOf("WARRIOR" to "Warrior", "PALADIN" to "Paladin", "HUNTER" to "Hunter", "ROGUE" to "Rogue", "PRIEST" to "Priest",
        "SHAMAN" to "Shaman", "MAGE" to "Mage", "WARLOCK" to "Warlock", "DRUID" to "Druid")
    private fun who(asked: Boolean): JSONObject {
        val classes = JSONArray(); val races = JSONArray(); val list = JSONArray()
        classNames.forEachIndexed { i, (k, n) -> classes.put(obj("id" to i + 1, "n" to n, "cls" to k, "on" to true, "slot" to 10 + i)) }
        listOf("Human", "Dwarf", "Night Elf", "Gnome").forEachIndexed { i, n -> races.put(obj("id" to i + 1, "n" to n, "on" to true, "slot" to 20 + i)) }
        if (asked) listOf(listOf("Aldwen", "Night Watch", 30, "Human", 1, "Duskwood"), listOf("Brindlebeard", "Stoneforge", 29, "Dwarf", 2, "Duskwood"),
            listOf("Caelith", null, 31, "Night Elf", 8, "Duskwood"), listOf("Dorrin", "Night Watch", 28, "Gnome", 6, "Duskwood"),
            listOf("Elowen", "Silver Dawnguard", 32, "Human", 4, "Duskwood"), listOf("Garrick", null, 30, "Human", 0, "Duskwood"),
            listOf("Isara", "Moonwardens", 27, "Night Elf", 3, "Duskwood"), listOf("Jorund", "Stoneforge", 31, "Dwarf", 1, "Duskwood"),
            listOf("Nimble", null, 28, "Gnome", 7, "Duskwood")).forEachIndexed { i, p ->
            val (k, cn) = classNames[p[4] as Int]
            list.put(obj("n" to p[0], "guild" to p[1], "lvl" to p[2], "race" to p[3], "cls" to k, "cn" to cn, "zone" to p[5], "slot" to 25 + i))
        }
        return obj("f" to obj("lvl" to asked, "zone" to asked, "lr" to "27-32", "zn" to "Duskwood", "classes" to classes, "races" to races,
            "keys" to obj("ws" to 0, "wl" to 1, "wz" to 2, "wca" to 3, "wcu" to 4, "wra" to 5, "wru" to 6)),
            "none" to !asked, "n" to list.length(), "total" to list.length(), "list" to list, "at" to 12.0)
    }

    private fun gfState(draftCat: Int? = null, ticked: List<Int> = emptyList(), listed: Boolean = false, search: JSONObject? = null, asked: Boolean = false,
                        edit: (JSONObject) -> Unit = {}): JSONObject {
        val keys = obj("c2" to 1, "c114" to 2, "c116" to 3, "c118" to 4, "c120" to 5, "rt" to 6, "rh" to 7, "rd" to 8, "ln" to 9, "lp" to 10)
        val ticks = JSONArray()
        for ((i, id) in ((10..17) + (20..23)).withIndex()) ticks.put(obj("id" to id, "slot" to 11 + i))
        val g = obj("v" to "gf11", "on" to true, "can" to true, "inv" to true, "roles" to obj("t" to true, "h" to false, "d" to true),
            "ctl" to obj("held" to true, "cap" to true, "lr" to true), "dslot" to 20,
            "keys" to obj("d" to 20, "sm" to 21, "h" to 22, "f" to 23), "pad" to obj("rows" to obj("gf" to 1, "gfl" to 2, "gfw" to 3, "gfclose" to 4)),
            "me" to if (listed) obj("on" to true, "lead" to true, "acts" to JSONArray(ticked), "npf" to true, "dur" to 5400) else null,
            "draft" to obj("cat" to draftCat, "acts" to JSONArray(ticked), "npf" to true, "dirty" to (ticked.isNotEmpty() && !listed), "keys" to keys,
                "ticks" to ticks, "gticks" to arr(obj("g" to 1, "slot" to 30)), "max" to 10, "desc" to false),
            "search" to (search ?: obj("st" to "idle")), "who" to who(asked))
        edit(g)
        return obj("type" to "gf", "g" to g)
    }

    /** the real room on [tab] (0 Create Listing, 1 Group Browser, 2 Who List) */
    private fun finder(tab: Int, st: JSONObject?): GroupFinderView {
        val v = GroupFinderView(app)
        if (st != null) { v.onDoc(gfCatalogue()); v.onDoc(st) }
        v.onShown()
        GroupFinderView::class.java.getDeclaredMethod("showTab", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, tab)
        frame(v)
        return v
    }
    private fun gfCursor(v: GroupFinderView, name: String, arg: Any? = null) { set(v, "pendingFocus", null); set(v, "focus", fk("GroupFinderView", name, arg)) }
    private fun found(res: JSONArray, cat: Int = 2) = obj("st" to "done", "cat" to cat, "total" to res.length(), "res" to res)

    @Test fun groupFinderShots() {
        shot("groupfinder_1_listing_categories", finder(0, gfState()).also { gfCursor(it, "Cat", 2) })
        shot("groupfinder_2_listing_activities", finder(0, gfState(2, listOf(13, 14))).also { gfCursor(it, "Act", "a14") })
        shot("groupfinder_3_listing_posted", finder(0, gfState(2, listOf(13, 14), listed = true)).also { gfCursor(it, "Tab", 0) })
        val browse = { finder(1, gfState(search = found(results()))) }
        shot("groupfinder_4_browse_group_selected", browse().also { set(it, "chosen", "Brannock"); gfCursor(it, "Line", "Brannock") })
        shot("groupfinder_5_browse_player_selected", browse().also { set(it, "chosen", "Korvash"); gfCursor(it, "Line", "Hestia") })
        shot("groupfinder_6_browse_activity_filter", browse().also { set(it, "ticked", setOf(13, 14)); set(it, "open", "activity"); gfCursor(it, "MenuRow", 3) })
        shot("groupfinder_7_who_selected", finder(2, gfState(asked = true)).also { set(it, "whoChosen", "Brindlebeard"); gfCursor(it, "WhoLine", "Brindlebeard") })
        shot("groupfinder_8_empty_browse_nothing_chosen", finder(1, gfState()).also { gfCursor(it, "Tab", 1) })
        shot("groupfinder_9_empty_browse_none_found", finder(1, gfState(search = found(JSONArray()))).also { gfCursor(it, "Search") })
        shot("groupfinder_10_empty_who", finder(2, gfState()).also { gfCursor(it, "WhoFilter") })
        shot("groupfinder_11_empty_waiting", finder(0, null))
        shot("groupfinder_12_empty_level_too_low", finder(0, gfState { it.put("can", false).put("cannot", "LEVEL_TOO_LOW") }))
        Theme.use("oled_bronze")
        shot("groupfinder_4_browse_group_selected_oled_bronze", browse().also { set(it, "chosen", "Brannock"); gfCursor(it, "Line", "Brannock") })
    }

    @Test fun groupFinderLongShots() {
        fun browse(res: JSONArray, cat: Int, who: String) = finder(1, gfState(search = found(res, cat))).also { set(it, "chosen", who); gfCursor(it, "Line", who) }
        // a category of several groups: their headings fold, the ones that do not suit the level start shut
        shot("groupfinder_2b_listing_groups_fold", finder(0, gfState(2, listOf(20))).also {
            val cat = gfCatalogue(); val d = cat.getJSONObject("c").getJSONArray("cats").getJSONObject(0); val acts = d.getJSONArray("acts")
            for (i in 0 until 8) acts.getJSONObject(i).put("g", if (i < 3) 2 else 3)
            d.put("grp", arr(obj("id" to 1, "n" to "Scarlet Monastery", "o" to 1), obj("id" to 2, "n" to "Low Level Dungeons", "o" to 2), obj("id" to 3, "n" to "Classic Dungeons", "o" to 3)))
            it.onDoc(cat); set(it, "foldedFor", null); gfCursor(it, "Act", "g2") })
        // the game's counts of the roles still wanted were never checked against a live list: without them the free places stay plain
        shot("groupfinder_4c_browse_wanted_roles_unknown", browse(results().also { a -> for (i in 0 until a.length()) a.getJSONObject(i).remove("need") }, 2, "Brannock"))
        shot("groupfinder_4b_browse_group_of_eight", browse(raid(), 114, "Brannock"))
        // the longest pane there is: ten members, several activities, newcomers welcome and a description
        shot("groupfinder_4e_browse_group_of_ten", browse(raid().also { it.getJSONObject(0).put("n", 10).put("npf", true).put("note", true).put("acts", arr(13, 14, 15)).getJSONArray("mem")
            .put(mem("Tobrin", 60, "ROGUE", "Rogue", "DAMAGER")).put(mem("Hestia", 60, "PRIEST", "Priest", "HEALER")) }, 2, "Brannock"))
        // Players folded by a tap: the cursor stays on its heading
        shot("groupfinder_4d_players_folded", browse(results(), 2, "Brannock").also {
            @Suppress("UNCHECKED_CAST") (f(it, "folded").get(it) as MutableSet<Boolean>).add(true); gfCursor(it, "Heading", true) })
        shot("groupfinder_5b_browse_player_six_activities", browse(soloLong(), 2, "Korvash"))
    }

    // ---------------------------------------------------------------- Talents: a level 42 warrior (33 points: 27 Arms, 5 Fury, 1 left)

    /** a talent: its place, points / maximum, icon, and the one its arrow leads to */
    private class T(val id: Int, val c: Int, val r: Int, val rk: Int, val max: Int, val n: String, val icon: Int, val to: Int = 0)

    private val arms = listOf(
        T(101, 0, 0, 3, 3, "Improved Heroic Strike", 132282), T(102, 1, 0, 5, 5, "Deflection", 132269), T(103, 2, 0, 0, 3, "Improved Rend", 132155),
        T(104, 0, 1, 2, 2, "Improved Charge", 132337), T(105, 1, 1, 5, 5, "Tactical Mastery", 136031, 108), T(106, 3, 1, 0, 3, "Improved Thunder Clap", 132326),
        T(107, 0, 2, 2, 2, "Improved Overpower", 135275), T(108, 1, 2, 1, 1, "Anger Management", 135881), T(109, 2, 2, 3, 3, "Deep Wounds", 132090, 111),
        T(110, 1, 3, 3, 5, "Two-Handed Weapon Specialization", 132400), T(111, 2, 3, 2, 2, "Impale", 132312),
        T(112, 0, 4, 0, 5, "Axe Specialization", 132397), T(113, 1, 4, 1, 1, "Sweeping Strikes", 132306, 118), T(114, 2, 4, 0, 5, "Mace Specialization", 133476),
        T(115, 3, 4, 0, 5, "Sword Specialization", 135328), T(116, 0, 5, 0, 5, "Polearm Specialization", 135562), T(117, 2, 5, 0, 3, "Improved Hamstring", 132316),
        T(118, 1, 6, 0, 1, "Mortal Strike", 132355))
    private val fury = listOf(
        T(201, 1, 0, 0, 5, "Booming Voice", 136075), T(202, 2, 0, 5, 5, "Cruelty", 132292), T(203, 1, 1, 0, 5, "Improved Demoralizing Shout", 132366),
        T(204, 2, 1, 0, 5, "Unbridled Wrath", 136097), T(205, 0, 2, 0, 3, "Improved Cleave", 132338), T(206, 1, 2, 0, 1, "Piercing Howl", 136147),
        T(207, 2, 2, 0, 3, "Blood Craze", 136218), T(208, 3, 2, 0, 5, "Improved Battle Shout", 132333), T(209, 0, 3, 0, 5, "Dual Wield Specialization", 132147),
        T(210, 1, 3, 0, 2, "Improved Execute", 135358), T(211, 2, 3, 0, 5, "Enrage", 136224, 216), T(212, 0, 4, 0, 5, "Improved Slam", 132340),
        T(213, 1, 4, 0, 1, "Death Wish", 136146, 217), T(214, 3, 4, 0, 2, "Improved Intercept", 132307), T(215, 0, 5, 0, 2, "Improved Berserker Rage", 136009),
        T(216, 2, 5, 0, 5, "Flurry", 132152), T(217, 1, 6, 0, 1, "Bloodthirst", 136012))
    private val protection = listOf(
        T(301, 1, 0, 0, 5, "Shield Specialization", 134952, 307), T(302, 2, 0, 0, 5, "Anticipation", 136056), T(303, 0, 1, 0, 2, "Improved Bloodrage", 132277),
        T(304, 2, 1, 0, 5, "Toughness", 135892), T(305, 3, 1, 0, 5, "Iron Will", 135995), T(306, 0, 2, 0, 1, "Last Stand", 135871),
        T(307, 1, 2, 0, 3, "Improved Shield Block", 132110), T(308, 2, 2, 0, 3, "Improved Revenge", 132353), T(309, 3, 2, 0, 5, "Defiance", 132347),
        T(310, 0, 3, 0, 3, "Improved Sunder Armor", 132363), T(311, 1, 3, 0, 3, "Improved Disarm", 132343), T(312, 2, 3, 0, 2, "Improved Taunt", 136080),
        T(313, 0, 4, 0, 2, "Improved Shield Wall", 132362), T(314, 1, 4, 0, 1, "Concussion Blow", 132325, 317), T(315, 2, 4, 0, 2, "Improved Shield Bash", 132357),
        T(316, 2, 5, 0, 5, "One-Handed Weapon Specialization", 135321), T(317, 1, 6, 0, 1, "Shield Slam", 134951))

    /** the document of that build; [staged] = points put on (or, below 0, taken out) and not applied yet; [low] = level 6, nothing learnt */
    private fun talentDoc(staged: Map<Int, Int> = emptyMap(), low: Boolean = false, named: Map<String, String> = emptyMap()): TalentsModel.Tree {
        val nodes = JSONArray(); val groups = JSONArray()
        val have = if (low) 0 else 1 + 2 - staged.values.sum()
        for ((g, s) in listOf(Triple("Arms", 132292, arms), Triple("Fury", 132347, fury), Triple("Protection", 134952, protection)).withIndex()) {
            val all = s.third
            fun rank(t: T) = if (low) 0 else t.rk + (staged[t.id] ?: 0)
            val spent = all.sumOf { rank(it) }
            groups.put(obj("id" to 500 + g, "n" to (named[s.first] ?: s.first), "i" to s.second, "spent" to spent))
            for (t in all) {
                val rk = rank(t); val from = all.firstOrNull { it.to == t.id }
                val open = !low && t.r * 5 <= spent && (from == null || rank(from) == from.max)
                val st = when { rk == t.max -> "full"; rk > 0 -> "part"; open && have > 0 -> "open"; else -> "locked" }
                nodes.put(obj("id" to t.id, "g" to g + 1, "c" to t.c, "r" to t.r, "rk" to rk, "a" to (if (low) 0 else t.rk), "max" to t.max, "st" to st,
                    "cp" to (open && have > 0 && rk < t.max), "cr" to ((staged[t.id] ?: 0) > 0), "n" to (named[t.n] ?: t.n), "i" to t.icon, "pend" to staged[t.id]?.let { if (it > 0) "+" else "-" },
                    "to" to if (t.to != 0) arr(t.to) else null, "lit" to if (t.to != 0) arr(rk == t.max) else null))
            }
        }
        return TalentsModel.parse(obj("type" to "talents", "v" to "t10", "t" to obj("lvl" to (if (low) 6 else 44), "use" to !low, "unlock" to 10,
            "lockw" to if (low) "This feature becomes available at level 10." else null, "g" to 1, "ng" to 2, "cls" to "WARRIOR", "edit" to true,
            "staged" to staged.isNotEmpty(), "pool" to obj("have" to have, "max" to 51, "spent" to if (low) 0 else 32), "groups" to groups, "nodes" to nodes)))!!
    }

    private fun talents(school: Int, sel: JSONObject?, staged: Map<Int, Int> = emptyMap(), ctl: JSONObject = obj("focus" to "grid", "tab" to school),
                        named: Map<String, String> = emptyMap()): TalentsView {
        val v = TalentsView(app) { _, _ -> }
        frame(v)
        v.held = true
        val tree = talentDoc(staged, named = named)
        v.update(tree)
        val msg = obj("type" to "talentsel", "sch" to school, "sel" to (sel ?: JSONObject()))
        if (sel != null) TalentsModel.find(tree, sel.optInt("id"))!!.let { n ->
            sel.put("n", n.name).put("i", n.icon).put("rk", n.rank).put("max", n.max).put("cp", n.canAdd).put("cr", n.canRemove).put("st", n.state.name.lowercase())
        }
        v.onDetail(TalentsModel.parseSel(msg)!!)
        v.onCtl(TalentsModel.parseCtl(obj("type" to "talentsctl", "c" to ctl))!!)
        return v
    }

    private val twoHanded get() = obj("id" to 110, "d" to "Increases the damage you deal with two-handed melee weapons by 3%.",
        "dn" to "Increases the damage you deal with two-handed melee weapons by 4%.")
    private val mortal get() = obj("id" to 118, "d" to "A vicious strike that deals weapon damage plus 85 and wounds the target, reducing the effectiveness of any healing by 50% for 10 sec.",
        "req" to arr(obj("t" to "Requires 30 points in Arms", "met" to false), obj("t" to "Requires 1 point in Sweeping Strikes", "met" to true)),
        "from" to arr(obj("id" to 113, "n" to "Sweeping Strikes", "met" to true)))
    private val flurry get() = obj("id" to 216, "d" to "Increases your attack speed by 10% for your next 3 swings after dealing a melee critical strike.",
        "req" to arr(obj("t" to "Requires 25 points in Fury", "met" to false), obj("t" to "Requires 5 points in Enrage", "met" to false)),
        "from" to arr(obj("id" to 211, "n" to "Enrage", "met" to false)))
    private val shield get() = obj("id" to 301, "d" to "Increases your chance to block attacks with a shield by 1% and has a 20% chance to generate 1 rage when a block occurs.")

    @Test fun talentsShots() {
        shot("talents_1_arms_selected", talents(1, twoHanded))
        shot("talents_2_arms_locked_selected", talents(1, mortal))
        shot("talents_3_arms_points_staged", talents(1, twoHandedFull, mapOf(110 to 2)))
        shot("talents_4_fury_arrows", talents(2, flurry))
        shot("talents_5_protection_cursor_on_tab", talents(3, shield, ctl = obj("focus" to "schools", "tab" to 3)))
        shot("talents_6_apply_box", talents(1, twoHandedFull, mapOf(110 to 2), obj("focus" to "foot", "foot" to 3, "box" to "apply")))
        shot("talents_7_empty_low_level", TalentsView(app) { _, _ -> }.also { it.held = true; it.update(talentDoc(low = true)) })
        shot("talents_8_empty_waiting", TalentsView(app) { _, _ -> })
        Theme.use("oled_bronze")
        shot("talents_1_arms_selected_oled_bronze", talents(1, twoHanded))
    }

    /** a talent at its last rank: no next one */
    private val impale get() = obj("id" to 111, "d" to "Increases the critical strike damage bonus of your abilities in Battle, Defensive, and Berserker stance by 20%.",
        "req" to arr(obj("t" to "Requires 3 points in Deep Wounds", "met" to true)), "from" to arr(obj("id" to 109, "n" to "Deep Wounds", "met" to true)))

    @Test fun talentsLongShots() {
        shot("talents_1b_arms_full_rank", talents(1, impale))
        shot("talents_7_cursor_on_undo", talents(1, twoHandedFull, mapOf(110 to 2), obj("focus" to "foot", "foot" to 1)))
        shot("talents_8_undo_box", talents(1, twoHandedFull, mapOf(110 to 2), obj("focus" to "foot", "foot" to 1, "box" to "undo")))
        // the app updated, the game not reloaded: the old add-on's cursor on Reset
        shot("talents_10_old_addon_reload", talents(1, twoHandedFull, mapOf(110 to 2), obj("focus" to "foot", "foot" to 2)))
        Tr.setChoice(app, "es")
        shot("talents_9_spanish_points_staged", talents(1, twoHandedFull, mapOf(110 to 2)))
        Tr.setChoice(app, "fr")                                                    // long words (sample texts, not the game's own)
        shot("talents_5_french_long_words", talents(1, twoHandedFr, named = frenchNames))
        shot("talents_5b_french_points_staged", talents(1, twoHandedFr, mapOf(110 to 1), named = frenchNames))
        Tr.setChoice(app, System.getenv("ROOMS_LANG") ?: "en")
    }

    /** the two staged points in: the text of the rank on show, no next one */
    private val twoHandedFull get() = obj("id" to 110, "d" to "Increases the damage you deal with two-handed melee weapons by 5%.")
    private val twoHandedFr get() = obj("id" to 110, "d" to "Augmente de 3% les points de dégâts que vous infligez avec les armes de mêlée à deux mains.",
        "dn" to "Augmente de 4% les points de dégâts que vous infligez avec les armes de mêlée à deux mains.")
    private val frenchNames = mapOf("Arms" to "Armes", "Fury" to "Fureur", "Two-Handed Weapon Specialization" to "Spécialisation Arme à deux mains")

    // ---------------------------------------------------------------- the reference rooms: Character, Spellbook, Quests

    private fun stats(h: String, vararg r: Pair<String, String>) = obj("h" to h, "r" to JSONArray().also { a ->
        r.forEachIndexed { i, (l, v) -> a.put(obj("k" to "$h$i", "l" to l, "v" to v)) } })
    private fun worn(slot: Int, name: String, item: String? = null, icon: Int = 0, q: Int = 1, tip: JSONArray? = null) = obj("slot" to slot, "name" to name,
        "id" to if (item != null) 900 + slot else null, "item" to item, "icon" to icon, "quality" to q, "dur" to 100, "tip" to tip)

    private fun character(): CharacterView {
        val v = CharacterView(app)
        val slots = arr(worn(1, "Head", "Iron Helmet", 133069, 2), worn(2, "Neck", "Heavy Copper Pendant", 133289, 2), worn(3, "Shoulder", "Bronze Pauldrons", 135041, 2),
            worn(4, "Shirt", "Red Linen Shirt", 135029), worn(5, "Chest", "Silvered Bronze Breastplate", 132741, 2), worn(6, "Waist", "Runed Copper Belt", 132493, 2),
            worn(7, "Legs", "Rough Bronze Leggings", 134583, 1), worn(8, "Feet", "Silvered Bronze Boots", 132535, 2), worn(9, "Wrist", "Patterned Bronze Bracers", 132602, 2),
            worn(10, "Hands", "Silvered Bronze Gauntlets", 132938, 2), worn(11, "Finger 1", "Seal of Wrynn", 133345, 3), worn(12, "Finger 2", "Band of Thorns", 133347, 2),
            worn(13, "Trinket 1"), worn(14, "Trinket 2"), worn(15, "Back", "Sentry Cloak", 133763, 2),
            worn(16, "Main Hand", "Bronze Greatsword", 135343, 2, arr(line("Bronze Greatsword", "1eff00"), line("Soulbound"), line("Two-Hand", r = "Sword"),
                line("50 - 76 Damage", r = "Speed 3.10"), line("(20.3 damage per second)"), line("+9 Strength"), line("+4 Stamina"), line("Durability 85 / 85"),
                line("Requires Level 25"))),
            worn(17, "Off Hand"), worn(18, "Ranged", "Hunting Rifle", 135610, 1), worn(19, "Tabard"))
        v.updateBags(obj("freeGeneral" to 9, "equipped" to obj("slots" to slots, "rangedShown" to true)))
        fun bar(c: Int, m: Int, st: String, col: String) = obj("cur" to c, "max" to m, "st" to st, "p" to "$c / $m", "col" to col, "kind" to "")
        fun fac(id: Int, n: String, b: JSONObject, ch: Boolean = true, war: Boolean = false) = obj("id" to id, "n" to n, "ch" to ch, "bar" to b, "war" to war,
            "cw" to true, "ci" to true, "desc" to "The people of $n keep a close eye on those who help them.")
        v.update(obj("type" to "character", "combat" to false, "c" to obj(
            "who" to obj("name" to "Tharn", "lvl" to 44, "line" to "Level 44 Dwarf Warrior", "cls" to "Warrior", "clsFile" to "WARRIOR", "race" to "Dwarf", "faction" to "Alliance"),
            "st" to arr(stats("Attributes", "Strength" to "118", "Agility" to "64", "Stamina" to "121", "Intellect" to "27", "Spirit" to "49", "Armor" to "2143"),
                stats("Melee", "Damage" to "112 - 141", "Attack Power" to "346", "Attack Speed" to "3.10", "Critical Strike" to "8.4%", "Hit" to "+2%"),
                stats("Defenses", "Defense" to "220", "Dodge" to "6.1%", "Parry" to "10.0%", "Block" to "5.0%")),
            "rep" to arr(obj("h" to true, "n" to "Classic"), obj("h" to true, "ch" to true, "n" to "Alliance"),
                fac(72, "Stormwind", bar(8210, 12000, "Honored", "6")), fac(47, "Ironforge", bar(1430, 21000, "Revered", "7")),
                fac(69, "Darnassus", bar(3110, 6000, "Friendly", "5")), fac(54, "Gnomeregan Exiles", bar(5100, 6000, "Friendly", "5")),
                obj("h" to true, "ch" to true, "n" to "Steamwheedle Cartel"), fac(21, "Booty Bay", bar(900, 3000, "Neutral", "4")),
                fac(87, "Bloodsail Buccaneers", bar(2100, 36000, "Hated", "1"), war = true)),
            "win" to obj("open" to false, "ctl" to true))))
        set(v, "active", true)
        frame(v)
        return v
    }

    private fun spells(): SpellbookView {
        val items = JSONArray(); var sl = 0
        fun spell(ln: Int, id: Int, n: String, icon: Int, sub: String? = null, d: String? = null, rage: Int? = null, pad: Int? = null, lvl: Int? = null, pas: Boolean = false) {
            items.put(obj("sl" to ++sl, "t" to if (lvl != null) 2 else 1, "a" to id, "id" to id, "n" to n, "i" to icon, "sub" to sub, "ln" to ln, "pv" to sl, "ct" to 0,
                "d" to d, "lvl" to lvl, "pas" to pas, "rmax" to if (rage != null) 5 else null, "cost" to rage?.let { arr(obj("c" to it, "t" to 1, "tok" to "RAGE")) },
                "pad" to pad?.let { arr(obj("s" to it, "pg" to 1, "b" to 1, "p" to it)) }, "bars" to pad?.let { arr(it) }))
        }
        spell(1, 6603, "Attack", 135328, pad = 1); spell(1, 2764, "Throw", 132324)
        spell(2, 78, "Heroic Strike", 132282, "Rank 6", "A strong attack that increases melee damage by 111 and causes a high amount of threat.", 15, 5)
        spell(2, 100, "Charge", 132337, "Rank 2", "Charge an enemy, generate 12 rage, and stun it for 1 sec. Cannot be used in combat.", null, 6)
        spell(2, 772, "Rend", 132155, "Rank 5", "Wounds the target causing them to bleed for 98 damage over 21 sec.", 10, 7)
        spell(2, 6343, "Thunder Clap", 136105, "Rank 4", "Blasts nearby enemies, slowing their attacks.", 20)
        spell(2, 1715, "Hamstring", 132316, "Rank 2", "Maims the enemy and slows its movement.", 10, 8)
        spell(2, 7384, "Overpower", 132223, "Rank 3", "Instantly overpower the enemy after it dodges.", 5)
        spell(2, 2457, "Battle Stance", 132349, "Stance"); spell(2, 694, "Mocking Blow", 132350, "Rank 3", rage = 10)
        spell(2, 20230, "Retaliation", 132336, lvl = 20); spell(2, 12294, "Mortal Strike", 132355, lvl = 45)
        spell(3, 5308, "Execute", 135358, "Rank 3", rage = 15); spell(3, 6673, "Battle Shout", 132333, "Rank 4", rage = 10); spell(3, 845, "Cleave", 132338, "Rank 3", rage = 20)
        spell(4, 7386, "Sunder Armor", 132363, "Rank 3", rage = 15); spell(4, 355, "Taunt", 136080); spell(4, 2565, "Shield Block", 132110, rage = 10)
        val win = obj("open" to 0, "close" to 1, "cast" to 6, "tc" to 39)
        for (g in 0 until 13) win.put("vb$g", 14 + g)
        for (k in 0 until 13) win.put("vo$k", 27 + k)
        val v = SpellbookView(app, onBind = { })
        v.onCast = { }
        frame(v)
        fun ln(k: Int, n: String, i: Int) = obj("k" to k, "n" to n, "i" to i)
        v.update(SpellsModel.parse(obj("type" to "spells", "v" to "s17", "s" to obj("lvl" to 44, "combat" to false, "win" to win, "items" to items,
            "lines" to arr(ln(1, "General", 133739), ln(2, "Arms", 132292), ln(3, "Fury", 132347), ln(4, "Protection", 134952)))))!!)
        v.openAt(772)
        return v
    }

    private fun quests(): QuestsView {
        fun o(t: String, h: Int, n: Int) = obj("t" to "$t: $h/$n", "have" to h, "need" to n, "f" to (h >= n))
        fun q(id: Int, t: String, z: String, lv: Int, slot: Int, vararg ob: JSONObject) = obj("id" to id, "title" to t, "zone" to z, "lv" to lv, "slot" to slot, "obj" to arr(*ob))
        fun it(n: String, ic: Int, q: Int, id: Int, c: Int = 1) = obj("n" to n, "ic" to ic, "q" to q, "id" to id, "c" to c, "u" to true)
        val a = arr(
            q(101, "The Night Watch", "Duskwood", 29, 1, o("Skeletal Warrior slain", 8, 8), o("Skeletal Mage slain", 4, 6)).put("focus", true).put("watch", 1)
                .put("desc", "The dead will not stay in their graves, and the watch is spread thin. Clear the cemetery east of town and report back before nightfall.")
                .put("rw", obj("m" to 4500, "xp" to 2150, "ch" to arr(it("Watcher's Boots", 132535, 2, 2032), it("Night Watch Gauntlets", 132938, 2, 2033),
                    it("Sentry Cloak", 133763, 2, 2034)), "it" to arr(it("Healing Potion", 134831, 1, 117, 3)))),
            q(102, "Wolves at Our Heels", "Duskwood", 27, 2, o("Black Ravager slain", 12, 12)).put("ready", true).put("watch", 1).put("rw", obj("m" to 2100, "xp" to 1600)),
            q(103, "Raven Hill's Secret", "Duskwood", 31, 3, o("Old History Book", 0, 1)),
            q(201, "Crocolisk Hunting", "The Wetlands", 28, 4, o("Wetlands Crocolisk slain", 5, 9)), q(202, "The Lost Pilot", "The Wetlands", 25, 5, o("Pilot's Remains found", 0, 1)),
            q(301, "Dungeon: Into the Keep", "Shadowfang Keep", 30, 6, o("Book of Ur", 0, 1)))
        return QuestsView(app, { null }, { }).also { v -> v.update(obj("list" to a, "plv" to 30, "maxQ" to 25, "rwMode" to "id",
            "pad" to obj("rows" to obj("qpick" to 1, "qact" to 2)))) }
    }

    /** every other place that draws the plain heading: Skills, Currency, Statistics, PvP, and the pet's page */
    private fun characterTabs(): CharacterView = character().also { v ->
        fun h(n: String, d: Int = 0, id: Int = 0, fold: Boolean = false) = obj("h" to true, "n" to n, "d" to d, "id" to id, "fold" to fold)
        fun sk(id: Int, n: String, rank: Int, max: Int, d: String, w: JSONObject? = null) = obj("id" to id, "n" to n, "rank" to rank, "max" to max, "bt" to "$rank / $max", "desc" to d, "w" to w)
        fun cur(id: Int, n: String, q: Int, icon: Int, d: Int = 1) = obj("id" to id, "n" to n, "q" to q, "qt" to "$q", "icon" to icon, "d" to d, "disc" to true,
            "desc" to "Traded in for goods and supplies.", "rows" to arr(obj("l" to "Total:", "v" to "$q"), obj("l" to "Weekly maximum:", "v" to "120 / 500")))
        fun st(n: String, value: String, d: Int = 1) = obj("n" to n, "v" to value, "d" to d)
        v.update(obj("type" to "character", "combat" to false, "c" to obj(
            "sk" to arr(h("Professions"), sk(164, "Blacksmithing", 212, 225, "Allows a blacksmith to make weapons and armor."), sk(186, "Mining", 187, 225, "Allows a miner to dig up ore."),
                h("Secondary Skills"), sk(185, "Cooking", 96, 150, "Allows a cook to make meals."), sk(129, "First Aid", 140, 150, "Allows the making of bandages."),
                h("Weapon Skills"), sk(55, "Two-Handed Swords", 214, 220, "Higher weapon skill increases your chance to hit.", obj("h1" to "Chance to hit",
                    "same" to "Same level: 94.6%", "h2" to "Higher level", "boss" to "Boss: 86.0%")), sk(95, "Defense", 218, 220, "Higher defense makes you harder to hit."),
                h("Languages", fold = true)),
            "cur" to arr(h("Dungeon and Raid"), cur(1, "Emblem of the Vanguard", 34, 133784), cur(2, "Badge of Service", 0, 133785),
                h("Player vs. Player"), cur(3, "Honor", 1250, 132486), h("Miscellaneous", fold = true)),
            "sx" to arr(h("Character", 0, 1), st("Total deaths", "41"), st("Quests completed", "318"), h("Wealth", 1, 2), st("Total gold acquired", "214g 80s", 2), st("Gold from quest rewards", "96g 12s", 2),
                h("Combat", 0, 3), st("Total damage done", "4,812,604"), st("Total kills", "6,120"), h("Dungeons", 0, 4, true)),
            "petinfo" to obj("name" to "Ashfang", "family" to "Wolf", "lvl" to 43, "line" to "Level 43 Wolf", "hunter" to true, "icon" to 132203, "xp" to 8200, "xpMax" to 14600,
                "xpText" to "8200 / 14600", "loyalty" to "(Loyalty Level 5) Faithful", "happy" to 3, "happyText" to "Happy", "dmgText" to "Pet is doing 125% damage",
                "loyaltyNote" to "Gaining Loyalty", "diet" to "Meat"),
            "pet" to arr(stats("Attributes", "Strength" to "84", "Agility" to "62", "Stamina" to "103", "Armor" to "2410"), stats("Melee", "Damage" to "48 - 63", "Attack Power" to "212")))))
        v.pvpDrawer = PvpRankTab::draw
    }
    private fun rank() = PvpModel.update(obj("pvp" to obj("v" to "p3", "rank" to obj("ok" to true, "faction" to "Alliance", "level" to 3, "earned" to 250, "threshold" to 1000, "max" to 14,
        "seasonEndsText" to "Season ends in 40 Days", "title" to "Sergeant", "lines" to obj("season" to "Season 1", "rank" to "Rank 3: Sergeant", "progress" to "Rank Points: |cffffffff250 / 1000|r",
            "number" to "Rank 3", "desc" to "Win battlegrounds to earn rank points and climb the ranks of your faction.", "weeklyCap" to "Weekly: 250 / 2000"),
        "next" to obj("rank" to 5, "header" to "Next reward at Rank 5", "rewards" to arr(obj("icon" to 133763, "description" to "A cloak from the faction's quartermaster"))),
        "vendor" to "Spend honor at the quartermaster in Stormwind."))))

    @Test fun characterTabShots() {
        try {
            rank()
            for (theme in listOf("classic", "oled_bronze")) {
                Theme.use(theme); val end = if (theme == "classic") "" else "_$theme"
                val v = characterTabs()
                fun tab(name: String, t: CharTab, chosen: String? = null) {
                    v.model.tab = t; v.invalidate(); frame(v)
                    chosen?.let { set(v, "focusKey", it) }
                    shot("character_$name$end", v)
                }
                tab("1_skills", CharTab.SKILLS); tab("2_currency", CharTab.CURRENCY); tab("3_statistics", CharTab.STATISTICS); tab("4_pvp", CharTab.PVP)
                v.model.side = CharSide.PET; tab("5_pet", CharTab.CHARACTER)
                v.model.side = CharSide.STATS; tab("6_reputation", CharTab.REPUTATION)
            }
        } finally { PvpModel.reset() }
    }

    /** the main states of the two new rooms in the dark theme */
    @Test fun oledShots() {
        Theme.use("oled_bronze")
        shot("groupfinder_2_listing_activities_oled_bronze", finder(0, gfState(2, listOf(13, 14))).also { gfCursor(it, "Act", "a14") })
        shot("groupfinder_5_browse_player_selected_oled_bronze", finder(1, gfState(search = found(results()))).also { set(it, "chosen", "Korvash"); gfCursor(it, "Line", "Hestia") })
        shot("groupfinder_8_empty_browse_nothing_chosen_oled_bronze", finder(1, gfState()).also { gfCursor(it, "Tab", 1) })
        shot("talents_3_arms_points_staged_oled_bronze", talents(1, twoHandedFull, mapOf(110 to 2)))
        shot("talents_6_apply_box_oled_bronze", talents(1, twoHandedFull, mapOf(110 to 2), obj("focus" to "foot", "foot" to 3, "box" to "apply")))
    }

    /** the Group Finder's menus and the pages that say why there is nothing */
    @Test fun groupFinderMenuShots() {
        fun browse() = finder(1, gfState(search = found(results())))
        shot("groupfinder_13_category_menu", browse().also { set(it, "open", "category"); gfCursor(it, "MenuRow", 1) })
        shot("groupfinder_14_who_menu", finder(2, gfState(asked = true)).also { set(it, "open", "wfilter"); gfCursor(it, "MenuRow", 1) })
        shot("groupfinder_15_in_a_fight", finder(1, gfState { it.put("lock", true).put("cb", true) }))
        shot("groupfinder_16_search_failed", finder(1, gfState(search = obj("st" to "failed", "cat" to 2))))
        shot("groupfinder_17_delisted", finder(1, gfState(search = found(results().also { it.getJSONObject(0).put("del", true) }))).also { set(it, "chosen", "Brannock") })
    }

    /** the plain heading under the controller's cursor */
    @Test fun headingShots() {
        character().let { v ->
            v.model.tab = CharTab.REPUTATION; v.invalidate(); frame(v)
            set(v, "focusKey", "head:" + v.model.reputation.entries.first { it.header }.key)
            shot("reference_character_4_cursor_on_heading", v)
        }
    }

    @Test fun referenceShots() {
        character().let { v ->
            shot("reference_character_1", v)
            set(v, "chosenSlot", 16); set(v, "focusKey", "slot:16"); v.invalidate()
            shot("reference_character_2_item", v)
            v.model.tab = CharTab.REPUTATION; v.invalidate(); frame(v)
            shot("reference_character_3_reputation", v)
        }
        shot("reference_spellbook", spells())
        shot("reference_quests", quests())
    }
}

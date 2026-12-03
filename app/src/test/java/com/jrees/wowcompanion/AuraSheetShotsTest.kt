package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
 * THE AURA SHEET ON THE REAL [HomeView] (the user, 2026-12-03: "I also want to rework the buffs pop up list, its really hard to see what im
 * doing in it and get a good basis of what I am looking at"; their picks: a big solid sheet over most of Home with big rows and a side
 * pane with the chosen aura's full text; the buffs and debuffs together, the Debuffs first; a time-left bar; grouped by kind; the whole
 * tooltip). Pinned on the laid page: the sheet's place (under the band, over most of the page), the debuffs' rows before the buffs', a
 * finger's choice, the pad's walk through both sections and into the side pane, a long tooltip scrolled in the pane, B closing it, the
 * greyed "Before the fight" state, a fight closing it, the open map's A opening it. With AURA_SHEET_SHOTS set (and HOME_LAYOUT_ART = an
 * art root) the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AuraSheetShotsTest {
    private val out: File? = System.getenv("AURA_SHEET_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()
    private var padN = 0

    @After fun down() { HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout()) }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }

    private val LONG_TIP = listOf("Increases Stamina by 54 for 1 hour.", "Each of your party and raid members within 100 yards gains the same.",
        "While this lasts, your health regenerates 2% faster out of combat.", "Stacks with every other Stamina effect except Prayer of Fortitude.",
        "A priest's blessing of endurance.", "If the priest leaves your party, the effect remains until it ends.",
        "It is removed on death.", "Shown in the game's buff frame at the top right of the screen.",
        "Right-click the icon in the game to cancel it.", "This aura is visible to your party members.",
        "Its rank depends on the priest's level.", "Rank 6.", "Mana cost: 1,525.", "Range: 30 yards.")
    /** the add-on's a10 document: debuffs of three dispel types and none, buffs of each kind (yours, another's, food, a flask, an
     *  enchant, a permanent aura), a long tooltip on Fortitude */
    private fun doc(debuffs: Boolean = true, lock: Boolean = false): JSONObject {
        fun a(id: Int, n: String, i: Int, dur: Double, left: Double?, me: Boolean? = null, k: String? = null, t: String? = null,
              tip: List<String> = listOf("A short line about $n.")) = JSONObject().put("id", id).put("n", n).put("i", i).put("dur", dur)
            .apply { left?.let { put("exp", 100.0 + it) }; me?.let { put("me", it) }; k?.let { put("k", it) }; t?.let { put("t", it) }
                put("tip", JSONArray(tip)); put("slot", id) }
        val b = JSONArray()
            .put(a(1, "Aspect of the Hawk", 136076, 0.0, null, me = true))
            .put(a(2, "Power Word: Fortitude", 135987, 3600.0, 1700.0, me = false, tip = LONG_TIP))
            .put(a(3, "Mark of the Wild", 136078, 1800.0, 1400.0, me = false))
            .put(a(4, "Rapid Fire", 132208, 15.0, 12.0, me = true))
            .put(a(5, "Well Fed", 136000, 3600.0, 800.0, me = true, k = "food"))
            .put(a(6, "Flask of the Titans", 134842, 7200.0, 5400.0, me = true, k = "flask"))
            .put(a(7, "Blessing of Might", 135908, 600.0, 420.0, me = false))
        val d = JSONArray()
        if (debuffs) {
            d.put(a(90, "Weakened Soul", 135871, 15.0, 12.0, t = "Magic"))
            d.put(a(91, "Deadly Poison", 132290, 12.0, 9.0, t = "Poison"))
            d.put(a(92, "Curse of Agony", 136139, 24.0, 20.0, t = "Curse"))
            d.put(a(93, "Rend", 132155, 21.0, 9.0))
        }
        val e = JSONArray().put(JSONObject().put("slot", 16).put("i", 135225).put("exp", 100.0 + 1500.0))
        return JSONObject().put("type", "auras").put("v", "a10").put("now", 100.0).put("e", e).put("b", b).put("d", d)
            .put("pad", JSONObject().put("rows", JSONObject().put("aurapick", 3).put("auracancel", 4)))
            .apply { if (lock) put("lock", true) }
    }

    private class Page(val home: HomeView, val strip: Strip)

    private fun page(d: JSONObject = doc()): Page {
        System.getenv("HOME_LAYOUT_ART")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        homes += home
        home.forceLive = true
        home.borrow()
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", JSONObject().put("c", false).put("g", 5000.0))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab), true)
        cast.update(ab)
        home.onAuras(d, true)
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        val strip = Strip(app) { }
        strip.active = Room.HOME
        home.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        return Page(home, strip)
    }

    private fun shot(p: Page, name: String) {
        val o = out ?: return
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(p.home, "clockText", "10:07 AM"); setField(p.home, "batteryPct", 85)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink)
            p.home.draw(c)
            p.strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            p.strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); p.strip.draw(c); c.restore()
            if (pass == 0) settle(10)
        }
        File(o, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    /** one draw of the page (the sheet's boxes are what it last drew) */
    private fun draw(p: Page) {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        lay(p.home); p.home.draw(Canvas(b)); b.recycle()
    }
    private fun key(p: Page, k: String) { p.home.auraPad(JSONObject().put("n", ++padN).put("k", k)); draw(p) }
    private fun tap(p: Page, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(t, t, a, x, y, 0); p.home.dispatchTouchEvent(e); e.recycle()
        }
        settle(2); draw(p)
    }
    private fun state(p: Page) = p.home.auraSheetState()

    @Test fun theSheetCoversMostOfHomeWithTheDebuffsFirst() {
        val p = page()
        assertNull("closed: no sheet", p.home.auraSheetBox())
        p.home.openAuras(false, 2); settle(4); draw(p)                  // (the buffs' list: the weapon enchant first, then 1, 2)
        val box = p.home.auraSheetBox()!!
        assertTrue("most of the page's width ($box)", box.width() >= W * 0.95f)
        assertTrue("most of its height ($box)", box.height() >= H * 0.6f)
        assertTrue("under the band", box.top >= p.home.barsBottom())
        val rows = p.home.auraSheetRows().map { it.second }
        assertEquals("the debuffs first (Magic, Poison, Curse, then the rest), then the buffs", listOf(90, 91, 92, 93), rows.take(4))
        assertTrue("every buff and the weapon enchant listed", rows.containsAll(listOf(1, 2, 3, 4, 5, 6, 7, 100_016)))
        // the aura the sheet was opened on is the chosen one, shown in the side pane
        assertEquals(2, state(p)["sel"])
        val b = p.home.auraSheetBoxes()
        assertTrue("the side pane right of the list", b.getValue("pane").left > b.getValue("list").right)
        assertFalse("Remove for a removable buff", b.getValue("remove").isEmpty)
        // opened on the first debuff (a tap on the map's debuff row): the sheet from its top
        p.home.closeAuras(); p.home.openAuras(true, 0); settle(4); draw(p)
        assertEquals(0f, state(p)["scroll"])
        shot(p, "02_debuffs_and_buffs")
    }

    @Test fun buffsOnly() {
        val p = page(doc(debuffs = false))
        p.home.openAuras(false, 1); settle(4); draw(p)
        assertEquals("yours, from others, the enchant, food & flasks", listOf(1, 4, 2, 3, 7, 100_016, 5, 6), p.home.auraSheetRows().map { it.second })
        shot(p, "01_buffs_only")
    }

    @Test fun aFingerChoosesAndTheLongTooltipScrolls() {
        val p = page()
        p.home.openAuras(false, 0); settle(4); draw(p)
        val sheet = p.home.auraSheetBox()!!
        // a whole row in view other than the chosen one: a finger's choice
        val (row, id) = p.home.auraSheetRows().first { it.first.height() > AuraSheet.ROW_H - 2f && it.second != state(p)["sel"] }
        tap(p, sheet.left + row.centerX(), sheet.top + row.centerY())
        assertEquals("a finger's choice", id, state(p)["sel"])
        // Fortitude's long tooltip (opened on it: the buffs' list is the enchant, then 1, 2)
        p.home.openAuras(false, 2); settle(4); draw(p)
        assertEquals(2, state(p)["sel"])
        assertTrue("the long tooltip runs past its box: the pane scrolls (${state(p)["tipMax"]})", (state(p)["tipMax"] as Float) > 0f)
        shot(p, "03_selected_long_tooltip")
        // the pad: Right into the pane, Down scrolls the tooltip
        p.home.previewAuraPad(); draw(p)
        key(p, "PADDRIGHT"); assertEquals(true, state(p)["pane"])
        key(p, "PADDDOWN"); assertTrue("scrolled", (state(p)["tip"] as Float) > 0f)
        shot(p, "03b_long_tooltip_scrolled")
        // a tap on Close shuts it
        val c = p.home.auraSheetBoxes().getValue("close")
        tap(p, sheet.left + c.centerX(), sheet.top + c.centerY())
        assertNull(p.home.auraSheetBox())
    }

    @Test fun thePadWalksBothSectionsThenIntoTheSidePane() {
        val p = page()
        p.home.openAuras(true, 0); settle(4)
        p.home.previewAuraPad(); draw(p)
        val rows = AuraSheet.rows(AuraSheet.lines(HomeAuras().apply { update(doc(), true, 0L) }.shownBuffs,
            HomeAuras().apply { update(doc(), true, 0L) }.shownDebuffs)).map { it.aura.id }
        assertEquals(rows, p.home.auraSheetRows().map { it.second })
        val seen = arrayListOf(state(p)["cur"] as Int)
        repeat(rows.size) { key(p, "PADDDOWN"); if (seen.last() != state(p)["cur"]) seen += state(p)["cur"] as Int }
        assertEquals("down through every row of both sections", rows, seen)
        assertEquals("the chosen one follows the cursor", seen.last(), state(p)["sel"])
        // up to Fortitude (a removable buff), then Right: the side pane, its Remove wearing the A
        while (state(p)["cur"] != 2) key(p, "PADDUP")
        key(p, "PADDRIGHT")
        assertEquals(true, state(p)["pane"])
        shot(p, "04_pad_cursor_on_remove")
        key(p, "PADDLEFT"); assertEquals(false, state(p)["pane"])
        key(p, "PAD2")
        assertNull("B closes it", p.home.auraSheetBox())
    }

    @Test fun beforeTheFightGreyedAndAFightClosesIt() {
        val p = page()
        p.home.openAuras(false, 1); settle(4); draw(p)
        // an encounter's aura lock: the last lists, greyed, "Before the fight"
        p.home.onAuras(doc(lock = true).put("now", 101.0).put("b", JSONArray().put(JSONObject().put("id", 2))), true)
        settle(2); draw(p)
        assertNotNull("still open, greyed", p.home.auraSheetBox())
        shot(p, "05_combat_greyed")
        // a fight (a8 hide): nothing shows, the sheet closes
        p.home.onAuras(JSONObject().put("type", "auras").put("v", "a10").put("now", 102.0).put("b", JSONArray()).put("d", JSONArray())
            .put("e", JSONArray()).put("hide", true).put("combat", true), true)
        settle(4); draw(p); settle(4)
        assertNull("a fight closes it", p.home.auraSheetBox())
    }

    @Test fun theOpenMapsAOpensTheSheet() {
        val p = page()
        p.home.previewMapAuraList(); settle(4); draw(p)
        assertNotNull("A on an aura of the open map: the sheet", p.home.auraSheetBox())
    }
}

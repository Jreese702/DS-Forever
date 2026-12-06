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
 * doing in it and get a good basis of what I am looking at"; their picks: a big solid sheet over most of Home; the buffs and debuffs
 * together, the Debuffs first; a time-left bar; grouped by kind; the whole tooltip; then "I do want to be able to see them all at once"
 * and the pick "the icon grid on top with details below"). Pinned on the laid page: the sheet's place (under the band, over most of the
 * page), every icon shown at once (the debuffs' first), smaller icons for many auras, the details under the grid, a finger's choice, the
 * pad's four directions in the grid and Down into the details, a long tooltip scrolled there, B back and B closing it, the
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
    private fun doc(debuffs: Boolean = true, lock: Boolean = false, many: Int = 0): JSONObject {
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
        // many auras (a raid's worth): yours, others', food: icons from the same few the pictures have
        val icons = listOf(136076, 135987, 136078, 132208, 136000, 134842, 135908)
        for (k in 0 until many) b.put(a(200 + k, "Raid buff ${k + 1}", icons[k % icons.size], 1800.0, 60.0 + 47.0 * k,
            me = k % 3 == 0, k = if (k % 7 == 6) "food" else null))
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

    /** every icon whole inside the grid's box (none clipped: the grid shows them all at once) */
    private fun allShown(p: Page) {
        val g = p.home.auraSheetBoxes().getValue("grid")
        val cells = p.home.auraSheetRows()
        val h = cells.maxOf { it.first.height() }
        for ((r, id) in cells) assertTrue("$id whole in the grid ($r in $g)", r.top >= g.top - 0.5f && r.bottom <= g.bottom + 0.5f && r.height() > h - 0.5f)
    }

    @Test fun theGridShowsEveryAuraAtOnceTheDetailsUnderIt() {
        val p = page()
        assertNull("closed: no sheet", p.home.auraSheetBox())
        p.home.openAuras(false, 2); settle(4); draw(p)                  // (the buffs' list: the weapon enchant first, then 1, 2)
        val box = p.home.auraSheetBox()!!
        assertTrue("most of the page's width ($box)", box.width() >= W * 0.95f)
        assertTrue("most of its height ($box)", box.height() >= H * 0.6f)
        assertTrue("under the band", box.top >= p.home.barsBottom())
        val ids = p.home.auraSheetRows().map { it.second }
        assertEquals("the debuffs first (Magic, Poison, Curse, then the rest), then the buffs", listOf(90, 91, 92, 93), ids.take(4))
        assertTrue("every buff and the weapon enchant", ids.containsAll(listOf(1, 2, 3, 4, 5, 6, 7, 100_016)))
        assertEquals(12, ids.size)
        allShown(p)
        assertEquals("the big icons", 64f, state(p)["size"])
        // the aura the sheet was opened on is the chosen one, its details under the grid
        assertEquals(2, state(p)["sel"])
        val b = p.home.auraSheetBoxes()
        assertTrue("the details under the grid", b.getValue("pane").top >= b.getValue("grid").bottom)
        assertTrue("the details' width the sheet's", b.getValue("pane").width() > box.width() * 0.9f)
        assertFalse("Remove for a removable buff", b.getValue("remove").isEmpty)
        assertTrue("Remove at the bottom right", b.getValue("remove").right > b.getValue("pane").right - 60f &&
            b.getValue("remove").bottom > b.getValue("pane").bottom - 40f)
        // opened on the first debuff (a tap on the map's debuff row): chosen; nothing scrolls away
        p.home.closeAuras(); p.home.openAuras(true, 0); settle(4); draw(p)
        assertEquals(90, state(p)["sel"]); assertEquals(0f, state(p)["scroll"])
        shot(p, "02_debuffs_and_buffs")
    }

    @Test fun buffsOnly() {
        val p = page(doc(debuffs = false))
        p.home.openAuras(false, 1); settle(4); draw(p)
        assertEquals("yours, from others, the enchant, food & flasks", listOf(1, 4, 2, 3, 7, 100_016, 5, 6), p.home.auraSheetRows().map { it.second })
        allShown(p)
        shot(p, "01_buffs_only")
    }

    @Test fun manyAurasShrinkTheIconsAndStillShowThemAll() {
        val p = page(doc(many = 20))
        p.home.openAuras(false, 0); settle(4); draw(p)
        assertEquals(32, p.home.auraSheetRows().size)
        assertTrue("a smaller icon (${state(p)["size"]})", (state(p)["size"] as Float) < 64f)
        allShown(p)
        assertEquals("no scroll", 0f, state(p)["scroll"])
        shot(p, "03_many_auras_smaller_icons")
    }

    @Test fun aFingerChoosesAndTheLongTooltipScrolls() {
        val p = page()
        p.home.openAuras(false, 0); settle(4); draw(p)
        val sheet = p.home.auraSheetBox()!!
        // an icon other than the chosen one: a finger's choice
        val (cell, id) = p.home.auraSheetRows().first { it.second != state(p)["sel"] }
        tap(p, sheet.left + cell.centerX(), sheet.top + cell.centerY())
        assertEquals("a finger's choice", id, state(p)["sel"])
        // Fortitude's long tooltip (opened on it: the buffs' list is the enchant, then 1, 2)
        p.home.openAuras(false, 2); settle(4); draw(p)
        assertEquals(2, state(p)["sel"])
        assertTrue("the long tooltip runs past its box: it scrolls (${state(p)["tipMax"]})", (state(p)["tipMax"] as Float) > 0f)
        shot(p, "04_chosen_long_tooltip")
        // a drag on the text scrolls it
        val tip = p.home.auraSheetBoxes().getValue("tip")
        val t = SystemClock.uptimeMillis()
        val x = sheet.left + tip.centerX(); val y0 = sheet.top + tip.bottom - 10f
        for ((k, yy) in listOf(MotionEvent.ACTION_DOWN to y0, MotionEvent.ACTION_MOVE to y0 - 60f, MotionEvent.ACTION_MOVE to y0 - 120f,
                MotionEvent.ACTION_UP to y0 - 120f)) { val e = MotionEvent.obtain(t, t, k, x, yy, 0); p.home.dispatchTouchEvent(e); e.recycle() }
        draw(p)
        assertTrue("dragged", (state(p)["tip"] as Float) > 0f)
        // a tap on Close shuts it
        val c = p.home.auraSheetBoxes().getValue("close")
        tap(p, sheet.left + c.centerX(), sheet.top + c.centerY())
        assertNull(p.home.auraSheetBox())
    }

    @Test fun thePadWalksTheGridThenIntoTheDetails() {
        val p = page(doc(many = 14))
        p.home.openAuras(true, 0); settle(4)
        p.home.previewAuraPad(); draw(p)
        val cells = p.home.auraSheetRows()
        val ids = cells.map { it.second }
        assertEquals(90, state(p)["cur"])
        // Right along the order, through every icon (across the rows and the groups); Left back
        val seen = arrayListOf(state(p)["cur"] as Int)
        repeat(ids.size + 1) { key(p, "PADDRIGHT"); if (seen.last() != state(p)["cur"]) seen += state(p)["cur"] as Int }
        assertEquals("Right walks every icon", ids, seen)
        assertEquals("the chosen one follows the cursor", seen.last(), state(p)["sel"])
        key(p, "PADDLEFT"); assertEquals(ids[ids.size - 2], state(p)["cur"])
        // Up / Down: the nearest icon of the row above / below
        val box = { id: Int -> cells.first { it.second == id }.first }
        while (box(state(p)["cur"] as Int).top > cells.minOf { it.first.top } + 1f) key(p, "PADDUP")
        val top = state(p)["cur"] as Int
        key(p, "PADDDOWN")
        val below = state(p)["cur"] as Int
        assertTrue("Down: the row below", box(below).top > box(top).top + 10f)
        assertEquals("near the same column", box(top).centerX(), box(below).centerX(), 80f)
        // on to Fortitude (a removable buff) with Right / Left, the cursor on its icon
        while (state(p)["cur"] != 2) key(p, if ((state(p)["cur"] as Int) in ids.takeWhile { it != 2 }) "PADDRIGHT" else "PADDLEFT")
        assertEquals(false, state(p)["pane"])
        shot(p, "05_pad_cursor_on_icon")
        // Down to the last row and on: the details (their gold box); Down scrolls the long tooltip, Up at its top back to the grid
        repeat(8) { if (state(p)["pane"] == false) key(p, "PADDDOWN") }
        assertEquals("Down from the last row: the details", true, state(p)["pane"])
        val chosen = state(p)["sel"]
        if ((state(p)["tipMax"] as Float) > 0f) { key(p, "PADDDOWN"); assertTrue((state(p)["tip"] as Float) > 0f); key(p, "PADDUP") }
        key(p, "PADDUP"); assertEquals("Up at the text's top: the grid", false, state(p)["pane"])
        assertEquals(chosen, state(p)["sel"])
        // B in the details: back to the grid; B in the grid closes the sheet (the details of a long tooltip: the few auras' page,
        // Fortitude's row the last there or one Down from it)
        val q = page()
        q.home.openAuras(false, 2); settle(4); q.home.previewAuraPad(); draw(q)
        while (state(q)["pane"] == false) key(q, "PADDDOWN")
        shot(q, "06_pad_in_details")
        key(q, "PAD2"); assertEquals(false, state(q)["pane"]); assertNotNull(q.home.auraSheetBox())
        key(q, "PAD2")
        assertNull("B in the grid closes it", q.home.auraSheetBox())
        // and on the many auras' page too
        p.home.openAuras(false, 2); settle(4); p.home.previewAuraPad(); draw(p)
        while (state(p)["pane"] == false) key(p, "PADDDOWN")
        key(p, "PAD2"); assertEquals(false, state(p)["pane"]); assertNotNull(p.home.auraSheetBox())
        key(p, "PAD2")
        assertNull("B in the grid closes it", p.home.auraSheetBox())
    }

    /**
     * THE D-PAD ON THE DEVICE (the user, 2026-12-06, test 1603: "In the buff menu the d pad doesn't move the cursor"). The presses
     * come as the device sends them: the game's answer to the sheet's hold (no preview shortcut), then each press as the host's
     * DirectPad route makes it (CompanionHost's synth for the guest "home": n counting down) or as the add-on relays it (n counting
     * up), into [HomeView.auraPad]. Home paints the sheet ITSELF over its page (dispatchDraw; drawChild skips the sheet view), so on
     * the device's hardware-drawn screen a change shows only when Home itself is invalidated: the sheet view's own invalidate re-records
     * only its own node, which nothing draws. Each press must move the cursor AND redraw Home; drawing the page with nothing new must
     * not ask for another frame (no endless redraw while the sheet is open).
     */
    @Test fun theDevicesDpadMovesTheCursorAndRedrawsHome() {
        val p = page()
        p.home.openAuras(false, 2); settle(4); draw(p)
        p.home.auraGuestAck(JSONObject().put("type", "guestack").put("id", "home").put("op", "hold").put("ok", true))
        draw(p)
        assertEquals(2, state(p)["cur"])
        BottomFrames.reset(); BottomFrames.on = true
        try {
            fun homeRedrawn(): Boolean { BottomFrames.drawn(); return BottomFrames.part().contains("HomeView") }
            homeRedrawn()                                                           // nothing pending before the first press
            var directN = 0; var relayN = 100
            fun press(k: String, direct: Boolean) = p.home.auraPad(JSONObject().put("type", "guestpad").put("id", "home").put("k", k)
                .put("n", if (direct) --directN else ++relayN))
            for ((k, direct) in listOf("PADDRIGHT" to true, "PADDLEFT" to false, "PADDDOWN" to true, "PADDUP" to false)) {
                val before = state(p)["cur"] to state(p)["pane"]
                press(k, direct)
                assertTrue("$k (${if (direct) "direct" else "relayed"}) moved the cursor", before != (state(p)["cur"] to state(p)["pane"]))
                assertTrue("$k redraws Home (the sheet is Home's own paint)", homeRedrawn())
                draw(p)
                assertFalse("$k: the draw itself asks no further frame", homeRedrawn())
            }
            assertEquals("the chosen aura follows the cursor", state(p)["cur"], state(p)["sel"])
        } finally { BottomFrames.reset() }
    }

    @Test fun beforeTheFightGreyedAndAFightClosesIt() {
        val p = page()
        p.home.openAuras(false, 1); settle(4); draw(p)
        // an encounter's aura lock: the last lists, greyed, "Before the fight"
        p.home.onAuras(doc(lock = true).put("now", 101.0).put("b", JSONArray().put(JSONObject().put("id", 2))), true)
        settle(2); draw(p)
        assertNotNull("still open, greyed", p.home.auraSheetBox())
        shot(p, "07_combat_greyed")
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

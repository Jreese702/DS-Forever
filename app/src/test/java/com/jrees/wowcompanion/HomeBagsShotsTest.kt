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
 * HOME'S BAGS WIDGET ON THE REAL [HomeView] (a player, relayed by the user 2026-12-08: "user has requested a new home screen widget that
 * acts as bags"; the user's redesign after 1611: "I dont want both rows to always show, I think I actually want it to all just be one
 * row, when selecting a bag it opens everything in it to its right and hides the other bags. clicking it again closes the bag"). Pinned on
 * the laid page: the widget off Home by default; at the chat's foot (and the map's) its one row, closed; a bag opened alone with its
 * items to its right (sliding); the strip scrolled; the bag closed again; a finger on an item placing the cursor and the glyphs (never a
 * use: the item stays, nothing is tapped); Y's tooltip over the page; the controller's keys; Edit Home's "+" adding it lifted. With BAGS_WIDGET_SHOTS set (and HOME_LAYOUT_ART = an art root) the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeBagsShotsTest {
    private val out: File? = System.getenv("BAGS_WIDGET_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()

    @After fun down() {
        for (h in homes) runCatching { h.editCancel() }
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    private fun quests(): JSONObject {
        val focused = JSONObject().put("id", 60).put("title", "Kobold Candles").put("zone", "Elwynn Forest").put("lv", 7).put("slot", 1)
            .put("watch", 1).put("focus", true)
            .put("obj", JSONArray().put(JSONObject().put("t", "Wax Candles: 3/8").put("have", 3).put("need", 8)))
        return JSONObject().put("plv", 7).put("focus", 60).put("rwMode", "id").put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", false)
    }
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.", "party" to "[Party] Brannoc: pulling next pack")

    // the bags: the backpack and three worn bags; the backpack's strip longer than the widget
    private fun it(bag: Int, slot: Int, id: Int, icon: Int, name: String, q: Int = 1, count: Int = 1, extra: (JSONObject) -> Unit = {}) =
        JSONObject().put("bag", bag).put("slot", slot).put("id", id).put("icon", icon).put("count", count).put("quality", q).put("name", name)
            .put("itype", "Consumable").apply(extra)
    private fun bagsDoc(): JSONObject {
        val items = JSONArray()
        val icons = listOf(134873, 136000, 135987, 132161, 136076, 132208, 135130, 132266, 136078, 135898, 135908, 132329)
        for (s in 1..12) items.put(it(0, s, 1000 + s, icons[s - 1], "Thing $s", q = if (s % 4 == 0) 2 else if (s == 7) 0 else 1,
            count = if (s % 3 == 0) 5 else 1) { o -> if (s != 7) o.put("use", true) })
        items.put(it(0, 13, 2489, 135130, "Two-Handed Sword", q = 3) { o -> o.put("equip", "INVTYPE_2HWEAPON").put("itype", "Weapon") })
        items.put(it(0, 14, 1076, 136078, "Band of Thorns", q = 2) { o -> o.put("equip", "INVTYPE_FINGER").put("itype", "Armor") })
        items.put(it(1, 1, 4865, 132266, "Ruined Pelt", q = 0, count = 3))
        items.put(it(2, 2, 929, 134873, "Healing Potion", count = 4) { o -> o.put("use", true) })
        items.put(it(2, 5, 2287, 136000, "Haunch of Meat", count = 12) { o -> o.put("use", true) })
        val rows = JSONObject(); for (b in 0..3) rows.put("bag$b", 20 + b)
        return JSONObject().put("money", 123456).put("free", 30).put("total", 58)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 2))
                .put(JSONObject().put("bag", 1).put("slots", 14).put("free", 13).put("icon", 133633))
                .put(JSONObject().put("bag", 2).put("slots", 14).put("free", 12).put("icon", 133634))
                .put(JSONObject().put("bag", 3).put("slots", 14).put("free", 14).put("icon", 133635)))
            .put("items", items).put("pad", JSONObject(PAD.toString()).put("rows", rows))
    }

    private class Page(val home: HomeView, val strip: Strip, val cast: CastView)

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private fun page(layout: HomeLayout): Page {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        homes += home
        home.forceLive = true
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":0,"gsw":1}}}"""))!!)
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", JSONObject().put("c", false).put("g", 5000.0))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab).put("bags", bagsDoc()), true)
        cast.update(ab)
        val q = quests()
        QuestItem.Cd.onQuests(q, true); map.onQuests(q); home.onQuests(q, true)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        val strip = Strip(app) { }
        strip.active = Room.HOME
        home.onEditChrome = { v ->
            strip.editRibbon = v?.let { ev -> { c: Canvas, w: Float, top: Float, g0: Float, g1: Float -> ev.drawRibbon(c, w, top, g0, g1) } }
            strip.editTick = v != null
            strip.editBar = v?.let { ev -> { c: Canvas, layer: Int -> ev.drawBar(c, layer) } }
            strip.editPose = v?.let { ev -> { r: Room, o: FloatArray -> ev.roomPose(r, o) } }
            strip.editApps = v?.apps()
        }
        home.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        return Page(home, strip, cast)
    }

    /** draws the page twice, the shared tooltip's fade waited out between (the tooltip's window is known after it) */
    private fun paint(p: Page) {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) { lay(p.home); p.home.draw(Canvas(b)); if (pass == 0) settle(30) }
        b.recycle()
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
            if (pass == 0) settle(30)                                        // the shared tooltip's quarter second and fade
        }
        File(o, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    private fun bagsAt(d: HomeLayout.ModDock) =
        HomeLayout(cast = HomeLayout.CastDock.ACROSS).withMod(HomeLayout.ModId.BAGS, HomeLayout.Mod(HomeLayout.ModId.BAGS, d))
    /** a finger's quick tap at Home's ([x], [y]) */
    private fun tap(home: HomeView, x: Float, y: Float) {
        val t0 = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x, y, 0); home.dispatchTouchEvent(d); d.recycle()
        settle(3)
        val u = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0); home.dispatchTouchEvent(u); u.recycle()
        settle(3)
    }
    /** the widget drawn once (its cells and chips are its last drawing's, as on the device: it is drawn before a finger reaches it) */
    private fun drawn(v: HomeBagsView): HomeBagsView {
        val b = Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); b.recycle()
        return v
    }
    /** the widget's box on Home and the place of its item [i] (Home's px) */
    private fun itemCentre(p: Page, i: Int): Pair<Float, Float> {
        val b = boxes(p.home).getValue("BAGS")
        val v = p.home.bagsWidget()
        val x = b.left + HomeBags.stripLeft() + i * HomeBags.STEP - v.state.scroll + HomeBags.ITEM / 2f
        return x to b.top + HomeBags.rowTop() + HomeBags.ITEM / 2f
    }
    /** a finger on bag cell [k] of the row as it is now (closed: bag k; open: the open bag alone), the slide waited out */
    private fun tapBag(p: Page, k: Int) {
        val b = boxes(p.home).getValue("BAGS")
        val cell = drawn(p.home.bagsWidget()).bagCells()[k]
        tap(p.home, b.left + cell.centerX(), b.top + cell.centerY())
        drawn(p.home.bagsWidget()); settle(30); drawn(p.home.bagsWidget())
    }

    // ---------------------------------------------------------------- ACTION-BAR SIZE (the user after test 1615)

    /** the face button (slot 4: face left) the bars band draws now, in Home's px: CastView's own slot box ([CastView.bandSlot]) */
    private fun faceSlot(p: Page): RectF {
        val out = FloatArray(3)
        CastView::class.java.getDeclaredMethod("bandSlot", Int::class.javaPrimitiveType, FloatArray::class.java)
            .apply { isAccessible = true }.invoke(p.cast, 4, out)
        val bars = boxes(p.home).getValue("BARS")
        val ox = bars.left + p.cast.left + p.cast.translationX; val oy = bars.top + p.cast.top + p.cast.translationY
        return RectF(ox + out[0] - out[2] / 2f, oy + out[1] - out[2] / 2f, ox + out[0] + out[2] / 2f, oy + out[1] + out[2] / 2f)
    }
    /** the page drawn as [shot] draws it */
    private fun pageBitmap(p: Page): Bitmap {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(p.home, "clockText", "10:07 AM"); setField(p.home, "batteryPct", 85)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink)
            p.home.draw(c)
            p.strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            p.strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); p.strip.draw(c); c.restore()
            if (pass == 0) settle(30)
        }
        return b
    }
    /**
     * The size match, side by side: the whole page ([name]) and a close-up ([name]_compare): the Bags widget cut out of the page with the
     * bars band's face button (cut out of the same page) set beside it, and two gold lines across both at the bag button's top and foot
     */
    private fun sizeShot(p: Page, name: String) {
        val o = out ?: return
        val page = pageBitmap(p)
        File(o, "$name.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val bags = boxes(p.home).getValue("BAGS"); val face = faceSlot(p)
        val cell = drawn(p.home.bagsWidget()).bagCells().first()
        val m = 16
        val fw = face.width().toInt() + 2 * m
        val outW = bags.width().toInt() + 24 + fw; val outH = maxOf(bags.height().toInt(), face.height().toInt() + 2 * m) + 40
        val cmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(cmp); c.drawColor(Theme.ink)
        val src = android.graphics.Rect(bags.left.toInt(), bags.top.toInt(), bags.right.toInt(), bags.bottom.toInt())
        c.drawBitmap(page, src, android.graphics.Rect(0, 20, src.width(), 20 + src.height()), null)
        val fx = bags.width().toInt() + 24
        val fy = (20 + cell.top - m).toInt()
        val fs = android.graphics.Rect(face.left.toInt() - m, face.top.toInt() - m, face.right.toInt() + m, face.bottom.toInt() + m)
        c.drawBitmap(page, fs, android.graphics.Rect(fx, fy, fx + fs.width(), fy + fs.height()), null)
        val gold = android.graphics.Paint().apply { color = Theme.gold; strokeWidth = 1f }
        for (y in listOf(20 + cell.top, 20 + cell.bottom)) c.drawLine(0f, y, outW.toFloat(), y, gold)
        val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Theme.gold; textSize = 16f }
        c.drawText("bag button ${"%.1f".format(cell.width())} px   |   band face button ${"%.1f".format(face.width())} px", 8f, 15f, tp)
        File(o, "${name}_compare.png").outputStream().use { cmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cmp.recycle(); page.recycle()
    }

    /** the user after test 1615: "These bags still looking small as fuck. It needs to be FULL SIZE PLEASE", the pick "Bag buttons =
     *  action-bar size": on the real page the bag buttons and the open bag's item slots are exactly the side the bars band draws its
     *  face buttons, and the widget holds them whole; the shots closed, a bag open, the cursor and Edit Home's "+" list with Bags */
    @Test fun theBagButtonsAreTheActionBarsSizeOnThePage() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = p.home.bagsWidget()
        val face = faceSlot(p)
        val bags = boxes(p.home).getValue("BAGS")
        sizeShot(p, "a1_closed")
        val closed = drawn(v).bagCells()
        tapBag(p, 0)
        sizeShot(p, "a2_bag_open")
        val open = drawn(v).bagCells()
        val (x, y) = itemCentre(p, 1)
        tap(p.home, x, y); drawn(v)
        sizeShot(p, "a3_cursor")
        val q = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(q.home.editOpen(EditStop.CHAT)); settle(40)
        q.home.editAct { it.openPicker() }; settle(10)
        val offered = q.home.editModel()!!.picker.any { it.stop == EditStop.BAGS }
        q.home.editAct { m -> m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.BAGS }); emptyList() }; settle(10)
        shot(q, "a4_edit_home_add_list")
        // (asserted after the shots: the same test draws the before pictures on the old build)
        assertTrue("\"+\" lists Bags", offered)
        for (cell in closed + open) {
            assertEquals("a bag button as wide as the band's face button: $cell / $face", face.width(), cell.width(), 0.5f)
            assertEquals("and as tall", face.height(), cell.height(), 0.5f)
            assertTrue("inside the widget: $cell / $bags", cell.top >= 0f && cell.bottom <= bags.height())
        }
        assertEquals("an item slot the same size", face.width(), v.cursorBox.width(), 0.5f)
        assertEquals(face.height(), v.cursorBox.height(), 0.5f)
        assertTrue("the glyphs under the row, inside the widget", v.chips().all { it.first.top >= open[0].bottom - 6f && it.first.bottom <= bags.height() + 6f })
    }

    // ----------------------------------------------------------------

    @Test fun offHomeByDefault() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertNull(boxes(p.home)["BAGS"])
        assertNotNull("the document is read all the same", p.home.bagsWidget().doc)
    }

    @Test fun oneClosedRowAtTheChatsFootAndTheMaps() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val b = boxes(p.home).getValue("BAGS"); val chat = boxes(p.home).getValue("CHAT")
        assertEquals("one row tall", HomeBags.H, b.height(), 0.5f)
        assertTrue("under the chat: $b / $chat", chat.bottom <= b.top + 0.5f && kotlin.math.abs(chat.left - b.left) < 0.5f)
        val v = p.home.bagsWidget()
        assertEquals(4, v.doc!!.bags.size)
        assertFalse("closed at first", v.state.isOpen); assertFalse(v.state.on)
        assertEquals("every bag in the row", listOf(0, 1, 2, 3), drawn(v).bagCellIds())
        assertTrue("no glyphs while the cursor is out (their strip's room kept: Home does not move)", v.chips().isEmpty())
        // full-sized bag buttons (the user after 1614: "make them full sized buttons"): a finger's cell is the drawn button, the row's
        // whole height, square, an item slot's size
        for (cell in v.bagCells()) {
            assertEquals("the row's whole height: $cell", HomeBags.ITEM, cell.height(), 0.5f)
            assertEquals("square: $cell", cell.height(), cell.width(), 0.5f)
            assertEquals(HomeBags.rowTop(), cell.top, 0.5f)
        }
        shot(p, "01_closed_row_chat_foot")
        val q = page(bagsAt(HomeLayout.ModDock.FOOT_MAP))
        val bm = boxes(q.home).getValue("BAGS"); val map = boxes(q.home).getValue("MAP")
        assertTrue(map.bottom <= bm.top + 0.5f)
        assertEquals(HomeBags.H, bm.height(), 0.5f)
        shot(q, "02_closed_row_map_foot")
    }

    @Test fun aBagOpensAloneItsItemsToItsRightScrollsAndClosesAgain() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = p.home.bagsWidget()
        val b = boxes(p.home).getValue("BAGS")
        // a finger on the backpack: it opens alone at the row's left edge (the others hide), its items to its right; it slides
        val cell = drawn(v).bagCells()[0]
        tap(p.home, b.left + cell.centerX(), b.top + cell.centerY())
        assertEquals(0, v.state.open); assertFalse("no cursor: only open", v.state.on)
        drawn(v)
        assertTrue("it slides (smooth, not a jump)", v.sliding)
        settle(30); drawn(v)
        assertFalse(v.sliding)
        assertEquals("the open bag alone", listOf(0), v.bagCellIds())
        assertEquals(HomeBags.rowLeft(), v.bagCells()[0].left, 0.5f)
        assertEquals("the open bag's button as big as its items", HomeBags.ITEM, v.bagCells()[0].width(), 0.5f)
        shot(p, "03_bag_open_items_right")
        // the strip swiped left by a finger
        val y = b.top + HomeBags.rowTop() + HomeBags.ITEM / 2f
        val t0 = SystemClock.uptimeMillis()
        fun ev(a: Int, x: Float) { val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); p.home.dispatchTouchEvent(e); e.recycle(); settle(1) }
        ev(MotionEvent.ACTION_DOWN, b.right - 40f)
        for (k in 1..8) ev(MotionEvent.ACTION_MOVE, b.right - 40f - k * 40f)
        ev(MotionEvent.ACTION_UP, b.right - 360f)
        assertTrue("scrolled: ${v.state.scroll}", v.state.scroll > 100f)
        assertFalse("a swipe places no cursor", v.state.on)
        assertEquals("a swipe opens nothing else", 0, v.state.open)
        shot(p, "04_strip_scrolled")
        // the open bag tapped again: it closes, every bag back (sliding)
        tapBag(p, 0)
        assertFalse(v.state.isOpen)
        assertEquals(listOf(0, 1, 2, 3), v.bagCellIds())
        shot(p, "05_bag_closed_again")
        // another bag: it opens alone (its two items)
        tapBag(p, 2)
        assertEquals(2, v.state.open); assertEquals(listOf(2), v.bagCellIds())
        assertEquals(2, v.doc!!.itemsOf(v.state.open).size)
    }

    @Test fun aTapPlacesTheCursorWithGlyphsAndTheControllerWalksTheRow() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = p.home.bagsWidget()
        tapBag(p, 0)
        val before = boxes(p.home)
        val (x, y) = itemCentre(p, 2)
        tap(p.home, x, y)
        drawn(v)
        assertTrue(v.state.on); assertEquals(HomeBags.Row.ITEMS, v.state.row); assertEquals(2, v.state.item)
        assertEquals("the cursor coming in moves nothing on Home", before, boxes(p.home))
        assertTrue("Home holds the controller for it", p.home.homeOwnGuestWanted())
        assertEquals("A, Y and B as the finger's chips, left to right", listOf("PAD1", "PAD4", "PAD2"), v.chips().sortedBy { it.first.left }.map { it.second })
        assertTrue("the chips in the thin strip under the row, never in it", v.chips().all { it.first.top >= HomeBags.rowTop() + HomeBags.ITEM - 6f })
        assertEquals("the item strip keeps the row's whole width with the cursor in", HomeBags.stripW(v.width.toFloat()), v.stripW(), 0.5f)
        shot(p, "06_cursor_glyphs")
        // the controller walks right (the strip follows), Y shows the tooltip (the compare under it), B shuts it
        for (k in 0 until 8) p.home.previewBagsKey("PADDRIGHT")
        assertEquals(10, v.state.item)
        assertTrue(v.state.scroll > 0f)
        p.home.previewBagsKey("PAD4"); settle(30)                // the shared tooltip's quarter second and fade
        assertTrue(v.state.tip)
        shot(p, "07_tooltip_on_y")
        p.home.previewBagsKey("PAD2"); assertFalse(v.state.tip); assertTrue(v.state.on); assertTrue(v.state.isOpen)
        // RB: the next bag's items in its place (the cursor on its first item), then the next
        p.home.previewBagsKey("PADRSHOULDER"); assertEquals(1, v.state.open); assertEquals(HomeBags.Row.ITEMS, v.state.row); assertEquals(0, v.state.item)
        p.home.previewBagsKey("PADRSHOULDER"); assertEquals(2, v.state.open); assertEquals(HomeBags.Row.ITEMS, v.state.row)
        drawn(v); settle(30)
        shot(p, "08_rb_next_bags_items")
        // B: the bag closes (the cursor on its cell in the closed row), then B leaves
        p.home.previewBagsKey("PAD2"); assertFalse(v.state.isOpen); assertTrue(v.state.on); assertEquals(2, v.state.bag)
        drawn(v); settle(30)
        shot(p, "09_cursor_on_closed_row")
        // Left / A: the bag before opens
        p.home.previewBagsKey("PADDLEFT"); assertEquals(1, v.state.bag)
        p.home.previewBagsKey("PAD1"); assertEquals(1, v.state.open)
        p.home.previewBagsKey("PAD2"); p.home.previewBagsKey("PAD2")
        assertFalse(v.state.on); assertFalse(p.home.homeOwnGuestWanted())
    }

    @Test fun aGlyphChipsAUsesOnlyAnItemHomeCanUse() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = p.home.bagsWidget()
        // the ring (two places to go): A refused, its word dimmed, a note instead of a tap
        val ring = v.doc!!.itemsOf(0).indexOfFirst { it.id == 1076 }
        v.state.openBag(0, v.doc!!, v.stripW()); v.state.touchItem(ring, v.doc!!, v.stripW()); v.invalidate(); settle(30)
        assertEquals(HomeBags.NOTE_SLOT, HomeBags.use(v.state.current(v.doc)!!, v.doc!!).why)
        p.home.previewBagsKey("PAD1")
        @Suppress("UNCHECKED_CAST")
        val notes = field(p.home, "padNotes") as ArrayDeque<String>
        assertTrue(notes.toString(), HomeBags.NOTE_SLOT in notes)
        shot(p, "10_ring_refused")
    }

    @Test fun editHomeAddsItLifted() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.CHAT)); settle(40)
        p.home.editAct { it.openPicker() }; settle(10)
        assertTrue(p.home.editModel()!!.picker.any { it.stop == EditStop.BAGS })
        p.home.editAct { m -> m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.BAGS }); m.pick(EditStop.BAGS) }; settle(30)
        assertEquals(EditStop.BAGS, p.home.editModel()!!.lifted)
        assertNotNull(boxes(p.home)["BAGS"])
        shot(p, "11_edit_home_lifted")
        p.home.editAct { it.drop() }; p.home.editAct { it.done() }; settle(30)
        assertEquals(HomeLayout.Mod(HomeLayout.ModId.BAGS, HomeLayout.ModDock.FOOT_CHAT), HomeSettings.layout.mod(HomeLayout.ModId.BAGS))
    }
    /** the user's pick 2026-12-08, "Yes, full tooltip": Y on an item the Bags room never opened (nothing kept) shows its name and type at
     *  once, asks the add-on (Bags.lua bags-htip1), and the bags doc's answer (htip) turns it into the game's full tooltip - the same
     *  shared tooltip (TipStack), the same key (no second fade) */
    @Test fun yShowsTheFullTooltipForAnItemTheBagsRoomNeverOpened() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = p.home.bagsWidget()
        assertNull("the Bags room kept nothing for it", v.keptTip?.invoke(0, 13))
        tapBag(p, 0)
        val (x, y) = itemCentre(p, 2)
        drawn(v); tap(p.home, x, y); drawn(v)
        for (k in 0 until 10) p.home.previewBagsKey("PADDRIGHT")         // the sword, scrolled into view
        drawn(v)
        assertEquals(2489, v.state.current(v.doc!!)!!.id)
        p.home.previewBagsKey("PAD4"); settle(30)
        assertTrue(v.state.tip)
        val sword = v.state.current(v.doc!!)!!
        val before = v.tipOf(sword)
        assertTrue("before the answer: the basic lines", before.optBoolean("basic"))
        assertTrue("the add-on can be asked on this pad", HomeBags.tipAsk(JSONObject(PAD.toString()).put("rows", JSONObject().put("bmvq", 5)
            .put("bmv", 6).put("bagsort", 7)).put("sizes", JSONObject().put("bagsort", 40)), sword) != null)
        shot(p, "12_tooltip_basic_before_the_answer")
        // the add-on's answer arrives in the next bags doc
        fun l(t: String, c: String = "ffffff", r: String? = null) = JSONObject().put("t", t).put("c", c).apply { if (r != null) put("r", r) }
        val lines = JSONArray().put(l("Two-Handed Sword", "0070dd")).put(l("Binds when equipped")).put(l("Two-Hand", r = "Sword"))
            .put(l("34 - 52 Damage", r = "Speed 3.40")).put(l("(12.6 damage per second)")).put(l("+8 Strength")).put(l("+5 Stamina"))
            .put(l("Durability 75 / 75")).put(l("Requires Level 20")).put(l("Equip: Improves your chance to get a critical strike by 1%.", "00ff00"))
            .put(JSONObject().put("t", "Sell Price:").put("c", "ffffff").put("m", 2311))
        val answered = bagsDoc().put("htip", JSONObject().put("bag", 0).put("slot", 13).put("id", 2489)
            .put("tip", JSONObject().put("key", "bag 0 13 2489").put("lines", lines)
                .put("cmp", JSONArray().put(JSONObject().put("lines", JSONArray().put(l("Old Greatsword")).put(l("+3 Strength", "00ff00")))))))
        p.home.previewBags(answered); settle(30)
        val full = v.tipOf(v.state.current(v.doc!!)!!)
        assertFalse("the full tooltip now", full.optBoolean("basic"))
        assertEquals("Equip: Improves your chance to get a critical strike by 1%.", full.getJSONArray("lines").getJSONObject(9).getString("t"))
        assertEquals("the same tooltip key: no second fade", before.getString("key"), full.getString("key"))
        assertTrue(v.state.tip)
        shot(p, "13_full_tooltip_on_y")
        // another item: the answer is not its (it shows its own basic lines until its own answer)
        p.home.previewBagsKey("PADDLEFT"); p.home.previewBagsKey("PAD4"); settle(30)
        assertTrue(v.tipOf(v.state.current(v.doc!!)!!).optBoolean("basic"))
    }
    // ---------------------------------------------------------------- the follow-ups for the build after 1611

    private fun l(t: String, c: String = "ffffff", r: String? = null) = JSONObject().put("t", t).put("c", c).apply { if (r != null) put("r", r) }
    private fun stat(k: String, n: String, v: Int) = JSONObject().put("k", k).put("n", n).put("v", v)

    /** the sword (bag 0 slot 13) answered with [lines] and the game's stat changes against the worn two-hander */
    private fun answeredDoc(lines: JSONArray): JSONObject {
        val game = JSONObject().put("slot", 16).put("dn", 3).put("lines", JSONArray().put(l("Old Greatsword")).put(l(" "))
            .put(l("If you replace this item, the following stat changes will occur:", "ffd100"))
            .put(l("+3 Strength", "00ff00")).put(l("+2 Stamina", "00ff00")).put(l("-1 Agility", "ff2020")))
        return bagsDoc().put("equipped", JSONObject().put("slots", JSONArray().put(JSONObject().put("slot", 16).put("id", 3191)
                .put("name", "Old Greatsword").put("stats", JSONArray().put(stat("ITEM_MOD_STRENGTH_SHORT", "Strength", 5))))))
            .put("htip", JSONObject().put("bag", 0).put("slot", 13).put("id", 2489)
                .put("tip", JSONObject().put("key", "bag 0 13 2489").put("lines", lines).put("cmp", JSONArray().put(game))))
    }
    private fun swordLines(extra: Int): JSONArray {
        val a = JSONArray().put(l("Two-Handed Sword", "0070dd")).put(l("Binds when equipped")).put(l("Two-Hand", r = "Sword"))
            .put(l("34 - 52 Damage", r = "Speed 3.40")).put(l("(12.6 damage per second)")).put(l("+8 Strength")).put(l("+5 Stamina"))
            .put(l("Durability 75 / 75")).put(l("Requires Level 20"))
        for (k in 1..extra) a.put(l("Equip: A long line of set text number $k, the kind that makes a tooltip tall.", "00ff00"))
        return a.put(JSONObject().put("t", "Sell Price:").put("c", "ffffff").put("m", 2311))
    }
    private fun onSword(p: Page): HomeBagsView {
        val v = p.home.bagsWidget()
        tapBag(p, 0)
        val (x, y) = itemCentre(p, 2)
        drawn(v); tap(p.home, x, y); drawn(v)
        for (k in 0 until 10) p.home.previewBagsKey("PADDRIGHT")
        drawn(v)
        assertEquals(2489, v.state.current(v.doc!!)!!.id)
        return v
    }

    /** "Always shown under it": the stat changes the add-on's answer carries go at the foot of the tooltip, green and red */
    @Test fun theCompareIsAlwaysShownUnderTheTooltip() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = onSword(p)
        p.home.previewBags(answeredDoc(swordLines(0)))
        p.home.previewBagsKey("PAD4"); paint(p)
        val t = v.tipOf(v.state.current(v.doc!!)!!)
        val a = t.getJSONArray("lines")
        val last = (a.length() - 4 until a.length()).map { a.getJSONObject(it).getString("t") }
        assertEquals(listOf("If you replace this item, the following stat changes will occur:", "+3 Strength", "+2 Stamina", "-1 Agility"), last)
        assertFalse("no Compare plate: nothing beside it", t.has("cmp"))
        assertFalse("it fits: not cut", p.home.bagsTipCut())
        shot(p, "14_compare_under_tooltip")
    }

    /** "Fix next build": a finger drag on the widget's cut tooltip scrolls it (TipScroll's down / move / up), nothing under it is pressed;
     *  while it is cut the right stick is the tooltip's, never the map controls' zoom */
    @Test fun aFingerDragScrollsTheCutTooltipAndTheMapZoomWaits() {
        val p = page(bagsAt(HomeLayout.ModDock.FOOT_CHAT))
        val v = onSword(p)
        val map = field(p.home, "mapView") as MapView
        assertTrue("no tooltip: the map's right stick zooms", map.zoomClaim())
        p.home.previewBags(answeredDoc(swordLines(14)))
        p.home.previewBagsKey("PAD4"); paint(p)
        assertTrue("a long tooltip is cut at the cap", p.home.bagsTipCut())
        val (box, win) = p.home.bagsTipBoxes()
        assertNotNull(box); assertNotNull(win)
        assertTrue("its window is the cap or less: ${win!!.height()}", win.height() <= TipCap.MAX_H + 0.5f)
        assertFalse("while it is cut the map's zoom waits (the stick scrolls the tooltip)", map.zoomClaim())
        shot(p, "15_cut_tooltip_top")
        // a finger drag up on it: it scrolls; the widget's cursor stays where it was (nothing under the tooltip was pressed)
        val item = v.state.item; val open = v.state.open
        val x = win.centerX(); val y0 = win.bottom - 60f
        val t0 = SystemClock.uptimeMillis()
        fun ev(a: Int, y: Float) { val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); p.home.dispatchTouchEvent(e); e.recycle(); settle(1) }
        ev(MotionEvent.ACTION_DOWN, y0)
        for (k in 1..10) ev(MotionEvent.ACTION_MOVE, y0 - k * 30f)
        ev(MotionEvent.ACTION_UP, y0 - 300f)
        val (px, max) = p.home.bagsTipScroll()
        assertTrue("dragged 300 px up: scrolled ${px} of ${max}", px > 250f || px == max)
        assertTrue(v.state.tip); assertEquals(item, v.state.item); assertEquals(open, v.state.open)
        shot(p, "16_cut_tooltip_dragged")
        // the tooltip shut (B): the zoom is the map's again
        p.home.previewBagsKey("PAD2"); paint(p)
        assertFalse(p.home.bagsTipCut())
        assertTrue(map.zoomClaim())
    }
}

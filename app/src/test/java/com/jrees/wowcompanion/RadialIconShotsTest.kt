package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
 * A SPELL RADIAL'S BUTTONS WEAR ITS PICKED SPELL (Radial.lua q9, PadMap m210, ActionBar cb19; the user: "My spell radials show books
 * instead of the picked spell icon on the action bars and tap to cast"), drawn by Robolectric's native graphics: Home's spell circle
 * (radial 1's command on the bare D-pad's Down) with its tap-to-cast bar (radial 1's command on slot 1), and the Controller room's
 * controller (the same button). BEFORE = no radial list read (as 1.0.44 drew it: the book), AFTER = the add-on's list with the pick
 * (Healing Wave), PICK = the app's own wheel cast of Lightning Bolt (every surface at once). The checks always run; the PNGs only when
 * RADIAL_SHOTS_DIR is set (RADIAL_ART_ROOT = an art root laid out like the app's: ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RadialIconShotsTest {
    private val out: File? = System.getenv("RADIAL_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val book = 133741

    @Before fun setUp() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        HomeSettings.init(app)
        System.getenv("RADIAL_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        RadialMeta.init(app)
        RadialMeta.onSpellRadials(list())
    }
    @After fun down() {
        RadialMeta.onSpellRadials(list())
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        HomeSettings.init(app); HomeSettings.castBarSide = CastStripModel.Side.OFF
    }

    private fun item(id: Int, icon: Int) = JSONObject().put("id", id).put("i", icon).put("n", "s$id").put("col", id % 40)
    private fun list(vararg r: JSONObject) =
        JSONObject().put("type", "sradial").put("v", "q9").put("r", JSONObject().put("list", JSONArray().apply { r.forEach { put(it) } }))
    /** the add-on's list: radial 1 = Lightning Bolt, Healing Wave, Lightning Shield, Healing Wave last cast from its wheel */
    private val picked = list(JSONObject().put("u", 1).put("p", 331)
        .put("items", JSONArray().put(item(403, 136048)).put(item(331, 136052)).put(item(324, 136051))))

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle() {
        ShadowLooper.idleMainLooper()
        val ex = CastView::class.java.getDeclaredField("ART_EXEC").apply { isAccessible = true }.get(null) as java.util.concurrent.ExecutorService
        repeat(3) { ex.submit { }.get(10, java.util.concurrent.TimeUnit.SECONDS); ShadowLooper.idleMainLooper() }
    }
    private fun draw(v: View, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (pass in 0..2) { val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c); if (pass < 2) settle() }
        return b
    }
    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun same(a: Bitmap, b: Bitmap): Boolean = a.width == b.width && a.height == b.height &&
        IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
            .contentEquals(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })

    // ---------------------------------------------------------------- the documents (shaped as the add-ons send them)

    /** Home's base set: D-pad Left Lightning Shield, Up Ghost Wolf, Right Rockbiter, Down EMPTY (radial 1's command is the overlay
     *  there); X Lightning Bolt, Y Healing Wave, A Earth Shock; B the game's Back */
    private fun hud(): JSONObject {
        val n = JSONArray()
        fun sp(p: Int, id: Int, icon: Int) = JSONObject().put("p", p).put("s", p).put("k", "spell").put("id", id).put("i", icon)
        n.put(sp(1, 324, 136051)).put(sp(2, 2645, 136095)).put(sp(3, 8017, 136086)).put(JSONObject().put("p", 4))
            .put(sp(5, 548, 136048)).put(sp(6, 547, 136052)).put(JSONObject().put("p", 7).put("k", "fixed").put("fx", "back"))
            .put(sp(8, 8044, 136026))
        return JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", n)))
    }
    /** the padmap: radial 1's command on the bare Down (PadMap m210's slot: `sid` / `i` as the add-on sends them is NOT relied on -
     *  the 1.0.44 add-on sent the book there; the app's own pick decides) */
    private fun padmap(): PadMapModel.Map {
        val slots = JSONArray()
        fun sl(pos: Int, id: Int, n: String, i: Int) = JSONObject().put("pos", pos).put("s", pos).put("kind", "spell").put("id", id).put("n", n).put("i", i)
        slots.put(sl(1, 324, "Lightning Shield", 136051)).put(sl(2, 2645, "Ghost Wolf", 136095)).put(sl(3, 8017, "Rockbiter Weapon", 136086))
            .put(JSONObject().put("pos", 4).put("s", 4).put("kind", "command").put("key", "DSSRADIAL").put("n", "Spell Radial").put("i", book).put("ov", true))
            .put(sl(5, 548, "Lightning Bolt", 136048)).put(sl(6, 547, "Healing Wave", 136052))
            .put(JSONObject().put("pos", 7).put("kind", "fixed").put("n", "Back")).put(sl(8, 8044, "Earth Shock", 136026))
        val commands = JSONArray().put(JSONObject().put("key", "DSSRADIAL").put("n", "Spell Radial").put("i", book).put("made", true))
        return PadMapModel.parse(JSONObject().put("type", "padmap").put("v", "m210").put("m", JSONObject().put("page", 1)
            .put("sets", JSONArray().put(JSONObject().put("set", 1).put("slots", slots))).put("commands", commands)))!!
    }
    /** the tap-to-cast bar: radial 1's command on slot 1 (the book, as 1.0.44's add-on sent it), spells on 2-4 */
    private val castDoc = JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"pick":8,"pp":[39,19],"e":[
        {"s":1,"k":"command","key":"DSSRADIAL","n":"Spell Radial","i":$book,"c":0},{"s":2,"id":915,"i":136048,"c":1},
        {"s":3,"id":547,"i":136052,"c":2},{"s":4,"id":324,"i":136051,"c":3}]}""")

    // ---------------------------------------------------------------- the surfaces

    private fun homeShot(): Bitmap {
        HomeSettings.init(app)
        HomeSettings.castBarSide = CastStripModel.Side.LEFT
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.borrow()
        lay(home, 1240, 1080 - Strip.HEIGHT)
        cast.update(hud())
        home.onPadMap(padmap())
        val bar = CastStripModel.parse(castDoc)!!
        CastStripModel.Live.set(bar)
        home.onCastBar(bar)
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home, 1240, 1080 - Strip.HEIGHT)
        return draw(home, 1240, 1080 - Strip.HEIGHT)
    }
    private fun controllerShot(): Bitmap {
        val v = ControllerView(app, { true })
        v.onPadMap(padmap())
        v.onPadTabCtl(PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("c", JSONObject().put("on", true).put("set", 1)
            .put("pos", 4)))!!)
        lay(v, 1240, 960)
        return draw(v, 1240, 960)
    }

    // ---------------------------------------------------------------- the checks

    @Test fun everySurfaceWearsThePickedSpellNotTheBook() {
        // settle the art (an earlier class may leave the kit loading off the main thread) before the reference shots
        var prev = homeShot(); controllerShot()
        for (i in 0 until 40) { settle(); val next = homeShot(); if (same(prev, next)) break; prev = next }
        val homeBefore = homeShot(); val ctlBefore = controllerShot()
        RadialMeta.onSpellRadials(picked)
        val homeAfter = homeShot(); val ctlAfter = controllerShot()
        RadialMeta.picked(1, 403, 136048)                                   // the app's own wheel cast of Lightning Bolt
        val homePick = homeShot(); val ctlPick = controllerShot()
        save(homeBefore, "home_before.png"); save(homeAfter, "home_after.png"); save(homePick, "home_after_new_pick.png")
        save(ctlBefore, "controller_before.png"); save(ctlAfter, "controller_after.png"); save(ctlPick, "controller_after_new_pick.png")
        assertFalse("Home (the spell circle and the tap-to-cast bar) changes from the book to the pick", same(homeBefore, homeAfter))
        assertFalse("Home follows a new pick at once", same(homeAfter, homePick))
        assertFalse("the Controller room changes from the book to the pick", same(ctlBefore, ctlAfter))
        assertFalse("the Controller room follows a new pick at once", same(ctlAfter, ctlPick))
    }

    @Test fun theTapToCastBarAloneWearsThePick() {
        HomeSettings.castBarSide = CastStripModel.Side.LEFT
        val v = CastStripView(app) { }
        val bar = CastStripModel.parse(castDoc)!!
        CastStripModel.Live.set(bar)
        v.update(bar)
        lay(v, 600, 120)
        val before = draw(v, 600, 120)
        RadialMeta.onSpellRadials(picked)
        val after = draw(v, 600, 120)
        save(before, "tap_to_cast_before.png"); save(after, "tap_to_cast_after.png")
        assertFalse("the tap-to-cast slot changes from the book to the pick", same(before, after))
        assertEquals(136052, CastStripModel.radialFaced(bar.slots[0])!!.icon)
        assertTrue("the spell slots are untouched", CastStripModel.radialFaced(bar.slots[1]) == bar.slots[1])
    }
}

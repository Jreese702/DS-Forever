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
 * HUNTER PET BUFFS ON THE REAL [HomeView] (the user, 2026-11-30, a hunter: "For hunters don't show the pet name in the party section in
 * the bottom, in the middle between the hunter and the pet put the buffs that are currently in the map. I want to see how that works in
 * practice"). Pinned on the laid page: a hunter with a pet out - the party's first row is you | the buffs | the pet's portrait, and the
 * small map draws no buff row (its debuffs stay); a tap on the strip opens the map's buff list on that buff; the switch
 * (HomeSettings.petBuffs, Settings > Bottom screen > Home > "Hunter pet buffs") off, a warlock's pet, a hunter with no pet: as before
 * (the buffs on the map, the pet's name). With PET_BUFFS_SHOTS set (and HOME_LAYOUT_ART = an art root) the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PartyPetBuffsShotsTest {
    private val out: File? = System.getenv("PET_BUFFS_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    @After fun down() { setField(PartyModel.live, "party", null); HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout()) }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }

    private val players = mapOf(
        "HUNTER" to """{"u":"player","i":0,"n":"Varrok","c":"HUNTER","role":"DAMAGER","pt":"MANA","lv":24,"dead":false,"off":false,"col":"ffaad372"}""",
        "WARLOCK" to """{"u":"player","i":0,"n":"Mordessa","c":"WARLOCK","role":"DAMAGER","pt":"MANA","lv":24,"dead":false,"off":false,"col":"ff8788ee"}""")
    private val pets = mapOf(
        "HUNTER" to """{"u":"pet","i":5,"n":"Grimfang","role":"NONE","pt":"FOCUS","lv":24,"dead":false,"off":false,"ic":132266}""",
        "WARLOCK" to """{"u":"pet","i":5,"n":"Kezrak","role":"NONE","pt":"MANA","lv":24,"dead":false,"off":false,"ic":136218}""")
    private val mates = listOf(
        """{"u":"party1","i":1,"n":"Brannoc","c":"WARRIOR","role":"TANK","pt":"RAGE","lv":25,"dead":false,"off":false,"col":"ffc69b6d"}""",
        """{"u":"party2","i":2,"n":"Seraphine","c":"MAGE","role":"DAMAGER","pt":"MANA","lv":24,"dead":false,"off":false,"col":"ff3fc7eb"}""")

    private fun partyDoc(cls: String, pet: Boolean, group: Int): JSONObject {
        val m = JSONArray().put(JSONObject(players.getValue(cls)))
        if (pet) m.put(JSONObject(pets.getValue(cls)))
        for (r in mates.take(group)) m.put(JSONObject(r))
        return JSONObject().put("type", "party").put("v", "m77").put("rs", 1)
            .put("p", JSONObject().put("on", false).put("box", 1).put("fight", false).put("grp", group > 0).put("sel", "bound").put("m", m))
    }

    /** the hunter's buffs (a weapon enchant first, as the game lists them) and a debuff; [n] buffs in all */
    private val buffPool = listOf(
        Triple("Aspect of the Hawk", 136076, null), Triple("Trueshot Aura", 132329, 1500.0), Triple("Power Word: Fortitude", 135987, 1700.0),
        Triple("Mark of the Wild", 136078, 1400.0), Triple("Arcane Intellect", 135932, 900.0), Triple("Blessing of Might", 135908, 420.0),
        Triple("Well Fed", 136000, 800.0), Triple("Thorns", 136104, 300.0), Triple("Rapid Fire", 132208, 145.0),
        Triple("Elixir of Agility", 134873, 3000.0), Triple("Divine Spirit", 135898, 1600.0), Triple("Shadow Protection", 136121, 500.0),
        Triple("Rallying Cry", 134400, 50.0), Triple("Songflower", 135932, 3500.0))
    private fun auras(n: Int): JSONObject {
        val b = JSONArray()
        for (k in 0 until n - 1) {
            val a = buffPool[k % buffPool.size]
            val o = JSONObject().put("id", k + 1).put("n", a.first).put("i", a.second)
            a.third?.let { o.put("exp", 100.0 + it) }
            if (k == 1) o.put("s", 3)
            b.put(o)
        }
        val e = JSONArray().put(JSONObject().put("slot", 16).put("n", "Sharpened (+3 Damage)").put("i", 135248).put("exp", 100.0 + 1700.0))
        return JSONObject().put("type", "auras").put("now", 100.0).put("e", e).put("b", b)
            .put("d", JSONArray().put(JSONObject().put("id", 99).put("n", "Weakened Soul").put("i", 135871).put("exp", 112.0)))
    }

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private fun page(cls: String, pet: Boolean, switch: Boolean = true, group: Int = 0, buffs: Int = 4): HomeView {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(HomeLayout())
        HomeSettings.petBuffs = switch
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        setField(PartyModel.live, "party", null)
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc(cls, pet, group))!!, true, System.currentTimeMillis())
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.pageZoomOn = false
        home.borrow()
        lay(home)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))), true)
        home.onAuras(auras(buffs), true)
        home.partyChanged()
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        return home
    }

    @Suppress("UNCHECKED_CAST")
    private fun views(home: HomeView): Map<String, View> = (field(home, "views") as Map<Any, View>).entries.associate { it.key.toString() to it.value }
    private fun pv(home: HomeView) = views(home).getValue("PARTY") as PartyModuleView
    private fun pane(home: HomeView) = views(home).getValue("AURAS")
    /** the small map's buff row as last drawn (empty = none) */
    private fun mapBuffRow(home: HomeView): RectF = field(pane(home), "buffBox") as RectF
    private fun mapDebuffRow(home: HomeView): RectF = field(pane(home), "debuffBox") as RectF

    /** the page drawn; [name] saved when PET_BUFFS_SHOTS is set */
    private fun render(home: HomeView, name: String) {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(home, "clockText", "9:51 AM"); setField(home, "batteryPct", 98)
            lay(home)
            val c = Canvas(b); c.drawColor(Theme.ink); home.draw(c)
            val st = Strip(app) { }
            st.active = Room.HOME
            st.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            st.layout(0, 0, W, Strip.HEIGHT)
            c.translate(0f, H.toFloat()); st.draw(c)
            if (pass == 0) { Thread.sleep(200); ShadowLooper.idleMainLooper() }
        }
        out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // the party section alone, larger (the sheet's close-up)
        out?.let { d ->
            val v = pv(home)
            val r = RectF(v.left + v.translationX, v.top + v.translationY, v.right + v.translationX, v.top + v.translationY + v.module().well.b)
            val crop = Bitmap.createBitmap(b, r.left.toInt().coerceAtLeast(0), r.top.toInt().coerceAtLeast(0),
                r.width().toInt().coerceAtMost(W - r.left.toInt()), (r.height().toInt() + 8).coerceAtMost(1080 - r.top.toInt()))
            File(d, "${name}_party.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        b.recycle()
    }

    @Test fun aHunterWithAPetHasTheBuffsBetween() {
        val home = page("HUNTER", pet = true)
        assertTrue(home.petBuffsHere())
        render(home, "01_hunter_pet_4buffs")
        val m = pv(home).module()
        val z = m.buffs
        assertNotNull("the strip between you and your pet", z)
        assertTrue(m.cells[0].r < z!!.l && z.r < m.cells[1].l)
        assertEquals("the pet's cell is its portrait's", PartyLayout.petCellW(m.cells[1].h, pv(home).mode, false), m.cells[1].w, 0.5f)
        assertTrue("the map draws no buff row", mapBuffRow(home).isEmpty)
        assertFalse("the map keeps its debuffs", mapDebuffRow(home).isEmpty)
    }

    @Test fun manyBuffsWrapAndCount() {
        val home = page("HUNTER", pet = true, group = 2, buffs = 30)
        render(home, "02_hunter_pet_group_30buffs")
        val m = pv(home).module()
        val st = PartyLayout.buffStrip(m.buffs!!, 30)
        assertEquals(2, st.lines); assertTrue(st.more > 0)
        assertTrue(mapBuffRow(home).isEmpty)
    }

    @Test fun aFewBuffsOnOneLine() {
        val home = page("HUNTER", pet = true, buffs = 7)
        render(home, "03_hunter_pet_7buffs")
        assertTrue(mapBuffRow(home).isEmpty)
    }

    @Test fun aTapOnTheStripOpensTheMapsBuffList() {
        val home = page("HUNTER", pet = true)
        render(home, "04a_hunter_before_tap")
        val v = pv(home)
        val m = v.module()
        val st = PartyLayout.buffStrip(m.buffs!!, 4)
        val cell = st.cells[2]
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, cell.cx, cell.cy, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, cell.cx, cell.cy, 0))
        val pane = pane(home)
        assertEquals("the buffs' list is open", false, pane.javaClass.getMethod("getOpen").invoke(pane))
        assertEquals("on the tapped buff", 2, field(pane, "sel"))        // ids: the enchant 100016, then 1, 2, 3 ...
        render(home, "04b_hunter_tap_opens_list")
    }

    @Test fun theSwitchOffPutsThemBack() {
        val home = page("HUNTER", pet = true, switch = false)
        assertFalse(home.petBuffsHere())
        render(home, "05_hunter_switch_off")
        assertNull(pv(home).module().buffs)
        assertFalse("the map's buff row is back", mapBuffRow(home).isEmpty)
    }

    @Test fun aWarlocksPetChangesNothing() {
        val home = page("WARLOCK", pet = true)
        assertFalse(home.petBuffsHere())
        render(home, "06_warlock_pet")
        assertNull(pv(home).module().buffs)
        assertFalse(mapBuffRow(home).isEmpty)
    }

    @Test fun aHunterWithNoPetChangesNothing() {
        val home = page("HUNTER", pet = false)
        assertFalse(home.petBuffsHere())
        render(home, "07_hunter_no_pet")
        assertNull(pv(home).module().buffs)
        assertFalse(mapBuffRow(home).isEmpty)
    }
}

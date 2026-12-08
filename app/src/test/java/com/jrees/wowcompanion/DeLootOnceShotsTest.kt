package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * fix/de-loot-once (the user, 2026-12-08, on test 1610: "the loot window still flashes twice when disenchanting, once to show the loot and
 * another blank window after including the loot all button on it."). The frame sequence of ONE disenchant's loot, off-device on the bottom
 * screen: the Disenchant grid (the real [BagsView]) with the Interact overlay (the real [InteractView]) over it, each fed the documents
 * the add-ons send at that moment -
 *  1. the loot shown: the grid's own loot window (bulk.lw), Disenchant greyed; the interact document carries no loot (the grid's "own" pass);
 *  2. taken: every slot cleared, LOOT_CLOSED on its way - the grid lists no window (Bags de5), and the interact document of that gap
 *     (1610's Interact sent its loot window here, empty) is drawn as NOTHING ([LootShown]); Disenchant still greyed;
 *  3. closed: nothing; Disenchant lit again.
 * Plus 0_before_1610_blank.png: the empty compact window 1610 drew in frame 2 (the user's blank window with its Loot All), for comparison.
 * The checks run always; the pictures when DE_LOOT_SHOTS_DIR is set (DE_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DeLootOnceShotsTest {
    private val out: File? = System.getenv("DE_LOOT_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1007

    private fun art() {
        System.getenv("DE_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }
    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    // ---------------------------------------------------------------- the documents

    private data class It(val bag: Int, val slot: Int, val id: Int, val icon: Int, val q: Int, val name: String, val equip: String)
    private val gear = listOf(
        It(0, 2, 5001, 135274, 2, "Brutish Sword", "INVTYPE_WEAPON"), It(0, 3, 5002, 132723, 3, "Glimmering Mail Breastplate", "INVTYPE_CHEST"),
        It(0, 5, 5003, 132539, 2, "Ridge Cleaver", "INVTYPE_2HWEAPON"), It(0, 7, 5005, 132938, 2, "Rawhide Gloves", "INVTYPE_HAND"),
        It(0, 9, 5006, 132512, 2, "Bandit Boots", "INVTYPE_FEET"), It(0, 10, 5007, 133071, 2, "Durable Hat", "INVTYPE_HEAD"))

    /** Bags.lua DE.doc's shape: the grid (mode "bulk"); [loot] = a loot window is open (bulk.loot), [lw] = OUR window's slots (bulk.lw) */
    private fun bagsDoc(loot: Boolean, lw: JSONObject?): JSONObject {
        val items = JSONArray()
        val list = JSONArray()
        gear.forEach { g ->
            items.put(JSONObject().put("bag", g.bag).put("slot", g.slot).put("id", g.id).put("icon", g.icon).put("count", 1).put("quality", g.q)
                .put("name", g.name).put("equip", g.equip).put("itype", "Armor"))
            list.put(JSONObject().put("b", g.bag).put("s", g.slot).put("id", g.id).put("q", g.q))
        }
        val bulk = JSONObject().put("list", list).put("sel", 1).put("n", "Disenchant").put("i", 132853).put("ct", 3000).put("back", "grid")
        if (loot) bulk.put("loot", true)
        if (lw != null) bulk.put("lw", lw)
        val ctl = JSONObject().put("on", true).put("mode", "bulk").put("seq", 7).put("sid", 1)
            .put("cur", JSONObject().put("bag", 0).put("slot", 2)).put("bulk", bulk)
        return JSONObject().put("free", 6).put("total", 16).put("money", 482310)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16)))
            .put("items", items).put("ctl", ctl)
            .put("de", JSONObject().put("n", "Disenchant").put("i", 132853).put("ct", 3000).put("col", 9))
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30).put("bagsort", 6).put("bmv", 55)))
    }
    private fun lw() = JSONObject().put("own", true).put("items", JSONArray()
        .put(JSONObject().put("s", 1).put("i", 132871).put("n", "Strange Dust").put("c", 3).put("q", 1))
        .put(JSONObject().put("s", 2).put("i", 132874).put("n", "Lesser Magic Essence").put("c", 1).put("q", 2)))

    private fun gameNow(v: InteractView): Long =
        InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(v) as Long

    /** Interact's document: [loot] = its loot window (null = none), the grid holding the pad ([holder]) */
    private fun interactDoc(v: InteractView, loot: JSONObject?, holder: String = "bags"): JSONObject {
        val d = JSONObject().put("type", "interact").put("iv", "i190").put("mode", true).put("holder", holder).put("_gt", gameNow(v))
            .put("pad", JSONObject().put("rows", JSONObject().put("ibuy", 15).put("iact", 14).put("ipick", 13)))
        if (loot != null) d.put("loot", loot).put("nav", JSONObject().put("on", true).put("cur", "loot 1"))
        return d
    }
    private fun lootItems(vararg names: String) = JSONObject().put("free", 6).put("act", JSONObject().put("all", 26).put("back", 27))
        .put("items", JSONArray().also { a ->
            names.forEachIndexed { k, n -> a.put(JSONObject().put("i", k + 1).put("icon", 132871 + 3 * k).put("name", n).put("count", 1).put("q", 1)) }
        })

    // ---------------------------------------------------------------- the frames

    private val bags by lazy { BagsView(app) }
    private val iv by lazy { InteractView(app).also { it.dryRun = true } }

    private fun frame(name: String, bd: JSONObject, id: JSONObject?, frames: Int = 3, extra: ((Canvas) -> Unit)? = null) {
        bags.update(bd, true)
        if (id != null) iv.update(id, true)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until frames) {
            lay(bags, W, H); lay(iv, W, H)
            val c = Canvas(b)
            c.drawColor(Theme.ink)
            bags.draw(c)
            if (iv.showing()) iv.draw(c)
            extra?.invoke(c)
            ShadowSystemClock.advanceBy(Duration.ofMillis(400))
            ShadowLooper.idleMainLooper(); Thread.sleep(120); ShadowLooper.idleMainLooper()
        }
        val dir = out ?: return
        dir.mkdirs()
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun aLootWindowWithNothingInItIsNoWindow() {
        assertFalse("no loot", LootShown.drawn(null))
        assertFalse("a loot window with zero items is never drawn", LootShown.drawn(lootItems()))
        assertFalse("... nor one with no items list at all", LootShown.drawn(JSONObject().put("free", 3)))
        assertTrue("one item: drawn", LootShown.drawn(lootItems("Strange Dust")))
        assertTrue("Make Space (bags full: its items stay) is always drawn",
            LootShown.drawn(JSONObject().put("items", JSONArray()).put("space", JSONObject())))
    }

    @Test fun oneDisenchantShowsOneLootWindowThenNothing() {
        art(); Tr.init(app); Tr.setChoice(app, "en")
        bags.update(JSONObject(bagsDoc(false, null).toString()).put("ctl", JSONObject().put("on", false)), true)   // the baseline
        // 1. the loot shown: ours, in the grid; Interact's document has none (the grid's "own" pass)
        frame("1_loot_shown.png", bagsDoc(true, lw()), interactDoc(iv, null))
        assertEquals("1: the grid's loot window, its two cards", 2, bags.deGeom.cards)
        assertFalse("1: Disenchant greyed while the loot is open", bags.deGeom.aOn)
        assertFalse("1: no Interact loot window over it", iv.showing())
        // 2. taken: the grid lists no window (Bags de5), and the gap's interact document as 1610 sent it (the loot window, EMPTY)
        frame("2_taken_nothing.png", bagsDoc(true, null), interactDoc(iv, lootItems()))
        assertEquals("2: the grid draws no loot window", 0, bags.deGeom.cards)
        assertTrue("2: ... none at all", bags.deGeom.loot.isEmpty)
        assertFalse("2: Disenchant still greyed (the game's window not closed yet)", bags.deGeom.aOn)
        assertFalse("2: the empty loot window is NOT drawn (no blank window with Loot All)", iv.showing())
        // 3. closed: nothing; Disenchant lit
        frame("3_closed_nothing.png", bagsDoc(false, null), interactDoc(iv, null))
        assertEquals(0, bags.deGeom.cards)
        assertTrue("3: Disenchant lit again", bags.deGeom.aOn)
        assertFalse("3: nothing over the grid", iv.showing())
        // for comparison: the window 1610 drew in frame 2 (the compact window, nothing in it, its Loot All)
        if (out != null) {
            val before = InteractView(app).also { it.dryRun = true }
            before.update(interactDoc(before, lootItems("x")), true)
            lay(before, W, H)
            val cl = InteractView::class.java.getDeclaredMethod("compactLoot", Canvas::class.java, RectF::class.java, JSONObject::class.java,
                Long::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            frame("0_before_1610_blank.png", bagsDoc(true, null), null, frames = 1) { c ->
                cl.invoke(before, c, RectF(0f, 0f, W.toFloat(), H.toFloat()), lootItems(), System.currentTimeMillis() + 5_000L, false)
            }
        }
    }

    @Test fun anOrdinaryLootStillShowsOnceAndClosesWhenEmptied() {
        art(); Tr.init(app)
        val v = InteractView(app).also { it.dryRun = true }
        lay(v, W, H)
        v.update(interactDoc(v, lootItems("Linen Cloth", "Light Leather"), holder = "npc"), true)
        assertTrue("a mob's loot: its window shows", v.showing())
        v.update(interactDoc(v, lootItems("Light Leather"), holder = "npc"), true)
        assertTrue("one taken: the same window, one card left", v.showing())
        // the last slot cleared, LOOT_CLOSED not yet: the close plays (from the last window that had items), never a reopen
        v.update(interactDoc(v, lootItems(), holder = "npc"), true)
        Thread.sleep(Motion.MODULE_CLOSE + 150L)
        v.update(interactDoc(v, lootItems(), holder = "npc"), true)
        assertFalse("emptied: no window (its close has played)", v.showing())
        v.update(interactDoc(v, null, holder = "npc"), true)
        assertFalse("LOOT_CLOSED: still nothing (no second close, no blank window)", v.showing())
    }
}

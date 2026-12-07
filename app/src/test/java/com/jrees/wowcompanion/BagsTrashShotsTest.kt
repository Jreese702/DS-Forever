package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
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
 * bags-trash1 (the user, 2026-12-07: "the quest Items in my bags are taking up a TON of space. when looking at a quest Item I want to be
 * able to see what quest that its for (and that quest needs to be color coded so I know if its a low level quest. When deleting Items from
 * my bag, it opens a list for some reason even though I selected destroy on that specific Item? I want to remove the sort button in the
 * bags room in favor of a trash can that enters a destroy mode or lets me drag garbage up to it."): the Bags room drawn off-device on a
 * 1240 x 1007 room from made-up bags documents -
 *  1. the cursor on a quest item: its tooltip names the quests it is for, each in the game's difficulty colour (bags `qs`, `plv`, `qtr`);
 *  2. the Y menu on that item, Destroy chosen;
 *  3. what A on Destroy brings: the add-on before bags-trash1 sent the Destroy picker (its Suggested list); now the confirm for that item;
 *  4. the D-pad's cursor up on the strip, on the old Clean Up / the new trash can;
 *  5. destroy mode (ctl.trash): the can lit, each item's A = Destroy;
 *  6. an item dragged by touch up onto the can: it shrinks into the can's mouth (the Controller binds' trash can, feat/binds-castbar).
 * BAGS_TRASH_TAG names the set ("before" / "after"; default "after"); the files go under BAGS_SHOTS_DIR/<tag>. Runs only when
 * BAGS_SHOTS_DIR is set; BAGS_ART_ROOT = an art root laid out like the app's (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BagsTrashShotsTest {
    private val tag = System.getenv("BAGS_TRASH_TAG") ?: "after"
    private val after = tag != "before"
    private val out: File? = System.getenv("BAGS_SHOTS_DIR")?.let { File(it, tag) }
    private val w = 1240
    private val h = 1007

    private fun artRoot() {
        val root = System.getenv("BAGS_ART_ROOT") ?: return
        val f = ArtHarvest::class.java.getDeclaredField("rootDir")
        f.isAccessible = true
        f.set(null, File(root))
    }

    private fun l(t: String, c: String = "ffffff") = JSONObject().put("t", t).put("c", c)
    private fun arr(vararg o: JSONObject) = JSONArray().also { a -> o.forEach { a.put(it) } }
    private fun q(id: Int, t: String, lv: Int, tv: Boolean = false) =
        JSONObject().put("id", id).put("t", t).put("lv", lv).also { if (tv) it.put("tv", true) }

    private fun item(slot: Int, id: Int, name: String, icon: Int, q: Int = 1, count: Int = 1, itype: String = "Miscellaneous") =
        JSONObject().put("bag", 0).put("slot", slot).put("id", id).put("icon", icon).put("count", count).put("quality", q).put("name", name)
            .put("itype", itype).put("isub", if (itype == "Quest") "Quest" else "Junk")
            .put("cls", if (itype == "Quest") 12 else 15).put("sub", 0)

    private val PAWS = 2
    private val TAG = 3
    private val SCRAPS = 5

    /** the backpack: a hearthstone, two quest items (one for two quests), grey junk, cloth, potions */
    private fun items(): JSONArray {
        val a = JSONArray()
        a.put(item(1, 6948, "Hearthstone", 134414).put("use", true).put("cls", 0))
        a.put(item(PAWS, 752, "Red Burlap Bandana", 133693, count = 6, itype = "Quest").put("quest", true)
            .put("qs", JSONArray().put(q(18, "Brotherhood of Thieves", 4)).put(q(153, "Red Leather Bandanas", 15))))
        a.put(item(TAG, 1946, "Mary's Looking Glass", 134144, itype = "Quest").put("quest", true)
            .put("qs", JSONArray().put(q(87, "Goldtooth", 9))))
        a.put(item(4, 2589, "Linen Cloth", 132889, count = 12).put("cls", 7).put("itype", "Trade Goods").put("isub", "Cloth"))
        a.put(item(SCRAPS, 4865, "Ruined Pelt", 134356, q = 0, count = 3).put("cls", 15))
        a.put(item(6, 118, "Minor Healing Potion", 134829, count = 4).put("use", true).put("cls", 0))
        a.put(item(7, 2672, "Stringy Wolf Meat", 133970, count = 5).put("cls", 7).put("itype", "Trade Goods"))
        a.put(item(8, 3300, "Rabbit's Foot", 133854, q = 0).put("cls", 15))
        return a
    }

    private val tips = mapOf(
        PAWS to (752 to arr(l("Red Burlap Bandana"), l("Quest Item"), l("Max Stack: 20"))),
        TAG to (1946 to arr(l("Mary's Looking Glass"), l("Quest Item"), l("Unique"))),
        SCRAPS to (4865 to arr(l("Ruined Pelt", "9d9d9d"), l("Sell Price: 1 Copper"))),
        8 to (3300 to arr(l("Rabbit's Foot", "9d9d9d"), l("Sell Price: 2 Copper"))),
    )

    private fun doc(slot: Int, mode: String = "grid"): JSONObject {
        val ctl = JSONObject().put("on", true).put("mode", mode).put("seq", 5).put("sid", 1).put("open", true)
            .put("cur", JSONObject().put("bag", 0).put("slot", slot))
        if (after) ctl.put("trash", false)
        tips[slot]?.let { (id, lines) -> ctl.put("tip", JSONObject().put("key", "bag 0 $slot $id").put("lines", lines)) }
        return JSONObject().put("free", 8).put("total", 16).put("money", 10234).put("plv", 12).put("qtr", 5)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 8).put("fam", 0)))
            .put("items", items()).put("ctl", ctl)
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30).put("bmv", 29).put("bagsort", 28)))
    }

    private var last: Bitmap? = null

    /** the room in an activity's window, so its views' screen places (getLocationOnScreen: the strip's cursor, a drag) are drawn ones */
    private fun view(d: JSONObject): BagsView {
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = BagsView(act)
        act.setContentView(v, ViewGroup.LayoutParams(w, h))
        v.update(JSONObject(d.toString()).put("ctl", JSONObject().put("on", false)), true)   // the baseline (no replayed requests)
        v.update(d, true)
        return v
    }

    private fun draw(v: BagsView, frames: Int = 4, each: (Int) -> Unit = {}) {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (pass in 0 until frames) {
            v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            v.layout(0, 0, w, h)
            each(pass)
            val c = Canvas(b)
            c.drawColor(Theme.ink)
            v.draw(c)
            ShadowSystemClock.advanceBy(Duration.ofMillis(400))              // past the first tooltip's quarter second and its fade
            ShadowLooper.idleMainLooper()
            Thread.sleep(150)                                                 // icons decode off the UI thread
            ShadowLooper.idleMainLooper()
        }
        last = b
    }

    private fun save(name: String) {
        val dir = out ?: return
        dir.mkdirs()
        File(dir, name).outputStream().use { last!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(name: String, d: JSONObject) { draw(view(d)); save(name) }

    private fun field(o: Any, name: String): Any {
        val f = o.javaClass.getDeclaredField(name); f.isAccessible = true
        return f.get(o)
    }

    /** the strip's box the drag aims at (the trash can; before: Clean Up), in the room's coordinates */
    private fun aim(v: BagsView): RectF {
        val bar = field(v, "bar") as View
        val m = bar.javaClass.getDeclaredMethod(if (after) "trashRect" else "sortRect").apply { isAccessible = true }
        val r = m.invoke(bar) as RectF
        val at = IntArray(2); bar.getLocationOnScreen(at)
        val room = IntArray(2); v.getLocationOnScreen(room)
        return RectF(r.left + at[0] - room[0], r.top + at[1] - room[1], r.right + at[0] - room[0], r.bottom + at[1] - room[1])
    }

    @Test fun shots() {
        artRoot()
        Tr.init(RuntimeEnvironment.getApplication())
        // 1. a quest item's tooltip: the quests it is for, in their difficulty colours (before: no such lines)
        shot("1_quest_item_tooltip.png", doc(PAWS))
        shot("1b_quest_item_one_quest.png", doc(TAG))
        // 2. Y on the grey pelt: the menu with Destroy chosen
        shot("2_menu_destroy.png", doc(SCRAPS, "menu").also { d ->
            d.getJSONObject("ctl").put("menu", "destroy").put("menus", JSONArray(listOf("split", "bind", "compare", "destroy")))
                .put("usable", JSONArray(listOf(true, true, false, true)))
        })
        // 3. A on Destroy: before, the add-on opened the Destroy picker (its Suggested list, the item last); now that item's confirm
        if (after) shot("3_destroy_confirm.png", doc(SCRAPS, "destroy").also { d ->
            d.getJSONObject("ctl").put("dest", JSONObject().put("bag", 0).put("slot", SCRAPS))
        })
        else shot("3_destroy_picker.png", doc(SCRAPS, "dpick").also { d ->
            val list = JSONArray()
                .put(JSONObject().put("bag", 0).put("slot", 8).put("id", 3300).put("v", 2).put("why", "junk").put("sec", "s"))
                .put(JSONObject().put("bag", 0).put("slot", SCRAPS).put("id", 4865).put("v", 3).put("why", "junk").put("sec", "s"))
                .put(JSONObject().put("bag", 0).put("slot", 7).put("id", 2672).put("v", 20).put("why", "cheap").put("sec", "s"))
            d.getJSONObject("ctl").put("dpick", JSONObject().put("list", list).put("sel", 2))
        })
        // 4. the D-pad up on the strip: Clean Up (before) / the trash can (after; bags-trash2: right of Clean Up, which stays)
        shot("4_strip_cursor.png", doc(PAWS).also { d ->
            d.getJSONObject("ctl").put("bar", JSONObject().put("k", if (after) "trash" else "sort"))
        })
        if (after) {
            shot("4b_strip_cursor_clean_up.png", doc(PAWS).also { d -> d.getJSONObject("ctl").put("bar", JSONObject().put("k", "sort")) })
        }
        if (after) {
            // 5. destroy mode: the can lit, the cursor's item says A Destroy; and its confirm (B there = back into the mode)
            shot("5_destroy_mode.png", doc(SCRAPS).also { d -> d.getJSONObject("ctl").put("trash", true) })
            shot("5b_destroy_mode_on_can.png", doc(SCRAPS).also { d ->
                d.getJSONObject("ctl").put("trash", true).put("bar", JSONObject().put("k", "trash"))
            })
            shot("5c_destroy_mode_confirm.png", doc(8, "destroy").also { d ->
                d.getJSONObject("ctl").put("trash", true).put("dest", JSONObject().put("bag", 0).put("slot", 8))
            })
            // bags-trash2: Y in destroy mode = the Suggested list (the gold row on the cursor's item); nothing to suggest = a note
            shot("5d_destroy_mode_suggested.png", doc(SCRAPS, "dpick").also { d ->
                val list = JSONArray()
                    .put(JSONObject().put("bag", 0).put("slot", 8).put("id", 3300).put("v", 2).put("why", "junk").put("sec", "s"))
                    .put(JSONObject().put("bag", 0).put("slot", SCRAPS).put("id", 4865).put("v", 3).put("why", "junk").put("sec", "s"))
                    .put(JSONObject().put("bag", 0).put("slot", 7).put("id", 2672).put("v", 20).put("why", "cheap").put("sec", "s"))
                d.getJSONObject("ctl").put("trash", true).put("dpick", JSONObject().put("list", list).put("sel", 2))
            })
            shot("5e_destroy_mode_nothing_suggested.png", doc(SCRAPS).also { d ->
                d.getJSONObject("ctl").put("trash", true).put("note", "dpick-none")
            })
        }
        // 6. a finger drags the pelt up onto the can (before: over Clean Up): it shrinks into the can's mouth
        val v = view(doc(SCRAPS))
        draw(v, frames = 1)
        val st = field(v, "state") as BagsView.State
        val target = aim(v)
        val room = IntArray(2); v.getLocationOnScreen(room)
        val item = st.items[st.key(0, SCRAPS)]!!
        draw(v, frames = 7) { pass ->
            val k = minOf(1f, (pass + 1) / 4f)
            val x = room[0] + target.centerX() - 160f * (1f - k); val y = room[1] + target.bottom + 260f * (1f - k) - 10f * k
            if (pass == 0) st.beginDrag(BagsView.State.Drag(0, SCRAPS, item, x, y))
            st.onDragMove(x, y)
        }
        save("6_drag_onto_can.png")
    }
}

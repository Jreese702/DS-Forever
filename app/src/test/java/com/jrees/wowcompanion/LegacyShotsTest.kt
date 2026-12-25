package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * THE LEGACY ROOM, DRAWN (feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the
 * picks: "Own room" with Trees / Challenges / Rewards, greyed until unlocked, a door in the Talents room). Each page, and spending:
 * a talent chosen, then staged (+1) with the Apply box naming the change, the Undo box; the locked cover; the Talents room's door.
 *
 * The touch checks always run. The pictures only when LEGACY_SHOTS_DIR is set (LEGACY_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LegacyShotsTest {
    private val out: File? = System.getenv("LEGACY_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun artRoot() {
        val root = System.getenv("LEGACY_ART_ROOT") ?: return
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }

    private fun settle() { ShadowLooper.idleMainLooper(); Thread.sleep(200); ShadowLooper.idleMainLooper() }

    private fun save(name: String, v: View) {
        val dir = out ?: return
        dir.mkdirs()
        lay(v)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0..2) {
            val c = Canvas(b); c.drawColor(Theme.ink)
            v.draw(c)
            if (pass < 2) { settle(); lay(v) }
        }
        File(dir, "legacy_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class Rig(val v: LegacyView, val taps: MutableList<Pair<String, Int>>, var opens: Int)

    private fun rig(held: Boolean = true): Rig {
        val taps = ArrayList<Pair<String, Int>>()
        lateinit var r: Rig
        val v = LegacyView(app, { row, col -> taps.add(row to col) }, { r.opens++ })
        r = Rig(v, taps, 0)
        v.held = held
        lay(v)
        return r
    }

    private fun LegacyView.room(s: String) = update(LegacyModel.parse(JSONObject(s))!!)
    private fun LegacyView.sel(id: Int) = onDetail(LegacyModel.parseSel(JSONObject(LegacyFixture.detail(id)))!!)
    private fun LegacyView.ctl(s: String) = onCtl(LegacyModel.parseCtl(JSONObject(s))!!)

    @Test fun shotsOfEveryPage() {
        assumeTrue(out != null)
        artRoot()
        // Trees: the cursor on a talent that can take a point (before the spend)
        rig().v.apply { room(LegacyFixture.room(1, staged = false)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("grid")); save("1_trees", this) }
        // spending: the talent staged (+1, the pool one lower), Undo / Apply lit
        rig().v.apply { room(LegacyFixture.room(1, staged = true)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("grid")); save("2_trees_staged", this) }
        // applying: the Apply box names what changes
        rig().v.apply { room(LegacyFixture.room(1, staged = true)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("foot", foot = 3, box = "apply")); save("3_apply_box", this) }
        // the Undo box (the game's own line)
        rig().v.apply { room(LegacyFixture.room(1, staged = true)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("foot", foot = 1, box = "undo")); save("4_undo_box", this) }
        // the second tree
        rig().v.apply { room(LegacyFixture.room(1, tree = 2, sel = null)); ctl(LegacyFixture.ctl("trees")); save("5_tree_adventure", this) }
        // the app updated, the game not reloaded: the old add-on's cursor on Reset
        rig().v.apply { room(LegacyFixture.room(1, staged = true)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("foot", foot = 2)); save("11_old_addon_reload", this) }
        // Challenges: categories (one open parent) and the chosen one's list
        rig().v.apply { room(LegacyFixture.room(2)); ctl(LegacyFixture.ctl("list", sec = 2, item = 2)); save("6_challenges", this) }
        // Rewards: the track and its cards
        rig().v.apply { room(LegacyFixture.room(3)); ctl(LegacyFixture.ctl("cards", sec = 3, card = 2)); save("7_rewards", this) }
        // locked: the game's line over the room
        rig().v.apply { room(LegacyFixture.locked()); save("8_locked", this) }
        // in a fight: the room says so, nothing can change
        rig().v.apply { room(LegacyFixture.room(1, staged = true, combat = true)); sel(LegacyFixture.STAGED_ID); ctl(LegacyFixture.ctl("grid")); save("9_combat", this) }
        // waiting for the add-on's first document
        rig().v.apply { save("0_waiting", this) }
        // the Talents room's door (the controller's cursor on it)
        TalentsView(app) { _, _ -> }.apply {
            held = true
            onCtl(TalentsModel.parseCtl(JSONObject("""{"type":"talentsctl","c":{"focus":"specs","spec":3}}"""))!!)
            save("10_talents_door", this)
        }
        assertTrue(File(out!!, "legacy_1_trees.png").isFile)
    }

    @Test fun touchBeforeTheRoomIsHeldOnlyAsksToOpen() {
        val r = rig(held = false)
        r.v.room(LegacyFixture.room(1))
        r.v.tap(W / 2f, H / 2f)
        assertTrue("no pad tap while the guest is elsewhere", r.taps.isEmpty())
        assertEquals(1, r.opens)
    }

    // the room's buttons on the 1240-wide base (LegacyView: split 700, x0 = 726, x1 = width - 22, the foot at height - 118)
    private val ADD = 840f to 670f
    private val REMOVE = 1100f to 670f
    private val UNDO = 776f to (H - 68f)
    private val APPLY = 1090f to (H - 68f)
    private fun Rig.touch(p: Pair<Float, Float>) = v.tap(p.first, p.second)

    @Test fun aFightStagesButApplyWaits() {
        // the user's pick 2026-12-08: "Allow staging, block Apply"
        val r = rig()
        r.v.room(LegacyFixture.room(1, staged = true, combat = true)); r.v.sel(LegacyFixture.STAGED_ID); r.v.ctl(LegacyFixture.ctl("grid"))
        r.touch(ADD)
        assertEquals("Add stages in a fight", listOf(TalentsModel.ROW_ACTIONS to LegacyModel.OP_ADD), r.taps)
        r.taps.clear(); r.touch(REMOVE)
        assertEquals("Remove of a point not yet applied unstages it", listOf(TalentsModel.ROW_ACTIONS to LegacyModel.OP_REMOVE), r.taps)
        r.taps.clear(); r.touch(APPLY)
        assertEquals("Apply asks the add-on, which refuses with the combat answer (no box)", listOf(TalentsModel.ROW_ACTIONS to LegacyModel.OP_APPLY), r.taps)
        r.taps.clear(); r.touch(UNDO)
        assertTrue("Undo opens its box (no tap until its A)", r.taps.isEmpty())
        // an APPLIED point: Remove is greyed and asks nothing, in a fight and out of it (the user, 2026-12-24: it comes out "only at a trainer")
        val q = rig()
        q.v.room(LegacyFixture.room(1, staged = true, combat = true, sel = 101)); q.v.sel(101); q.v.ctl(LegacyFixture.ctl("grid"))
        q.touch(REMOVE)
        assertTrue(q.taps.isEmpty())
        q.v.room(LegacyFixture.room(1, staged = true, sel = 101)); q.touch(REMOVE)
        assertTrue(q.taps.isEmpty())
        // out of a fight Apply opens the room's own box first
        val o = rig()
        o.v.room(LegacyFixture.room(1, staged = true)); o.v.sel(LegacyFixture.STAGED_ID); o.v.ctl(LegacyFixture.ctl("grid"))
        o.touch(APPLY)
        assertTrue("out of a fight: the Apply box, no tap yet", o.taps.isEmpty())
    }

    @Test fun touchOnTheSectionsUsesTheTalentsRow() {
        val r = rig()
        r.v.room(LegacyFixture.room(1))
        r.v.shoulder(right = true)
        assertEquals(listOf(TalentsModel.ROW_ACTIONS to LegacyModel.OP_SECTION_1 + 1), r.taps)
        r.taps.clear()
        r.v.room(LegacyFixture.room(1, combat = false).replace("\"u\":true", "\"u\":false"))
        r.v.shoulder(right = true)
        assertTrue("locked: no section move", r.taps.isEmpty())
    }
}

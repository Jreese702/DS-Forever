package com.jrees.wowcompanion

import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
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

/**
 * fix/attack-start-set (ActionBar cb23; the user on 1.0.49: "When I start my attack but don't actually enter combat yet my tap to cast
 * bar shows in combat which is good but casts the out of combat stuff which is bad"): the app half of "what is shown is what is cast".
 * The real [HomeView] fed an auto-attack armed BEFORE the pull (hudS aa = true, c = false: no lockdown yet) shows the In-combat set
 * (Show in combat On) and a slot with a set fight thing taps ITS FIGHT CELL (9 + slot), which the add-on now casts as the fight thing
 * whether the game's lockdown holds yet or not; a slot with no fight thing keeps its own cell; the attack stopped with no fight = the
 * slots' own cells again; the fight's end while still swinging keeps the fight cells. Plus the WC log words.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastBarAttackStartTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun down() {
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        HomeSettings.init(app); HomeSettings.castBarCombat = CastStripModel.Combat.HIDE; HomeSettings.castBarSide = CastStripModel.Side.OFF
    }

    // slot 1: Lightning Bolt, its fight slot Healing Wave (cell 9); slot 2: Healing Wave, no fight thing; Show in combat on
    private val doc = JSONObject("""{"type":"castbar","v":"cb23","n":8,"pick":8,"pp":[39,19],"show":1,"fl":1,"e":[
        {"s":1,"id":403,"i":136048,"c":0},{"s":2,"id":331,"i":136052,"c":1}],
        "f":[{"s":1,"id":331,"i":136052,"c":9}]}""")
    private val bar get() = CastStripModel.parse(doc)!!

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun page(): HomeView {
        HomeSettings.init(app)
        HomeSettings.castBarSide = CastStripModel.Side.LEFT
        HomeSettings.castBarCombat = CastStripModel.Combat.STAY
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.borrow()
        lay(home, 1240, 1080 - Strip.HEIGHT)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        CastStripModel.Live.set(bar)
        home.onCastBar(bar)
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home, 1240, 1080 - Strip.HEIGHT)
        return home
    }

    /** the add-on's state part: [c] = the game's lockdown (hudS c), [aa] = the auto-attack armed (PLAYER_ENTER_COMBAT) */
    private fun state(home: HomeView, c: Boolean, aa: Boolean) {
        home.onFull(JSONObject().put("type", "full").put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))
            .put("hudS", JSONObject().put("c", c).put("aa", aa))), true)
        home.tick()
        ShadowLooper.idleMainLooper()
    }

    private fun strip(home: HomeView): CastStripView {
        val f = HomeView::class.java.getDeclaredField("castStrip"); f.isAccessible = true
        return f.get(home) as CastStripView
    }

    /** the cell Home's castStripTap sends for slot [i] now (the same call) */
    private fun cellOf(home: HomeView, i: Int): Int? {
        val s = strip(home)
        return CastStripModel.tapCell(CastStripModel.Live.bar, i, s.fightNow, s.partyNow)?.second
    }

    @Test fun anAttackBeforeThePullShowsAndTapsTheFightSet() {
        val home = page()
        assertFalse("at rest: the out-of-combat set", strip(home).fightNow)
        assertEquals(0, cellOf(home, 0)); assertEquals(1, cellOf(home, 1))
        state(home, c = false, aa = true)                                   // the attack starts, no combat yet
        assertTrue("the attack armed: the bar shows the In-combat set", strip(home).fightNow)
        assertEquals("an attack armed, no combat yet", strip(home).fightWhy)
        assertEquals("slot 1 taps its fight cell (cast as the fight thing by cb23)", 9, cellOf(home, 0))
        assertEquals("slot 2 (no fight thing) keeps its own cell", 1, cellOf(home, 1))
        assertEquals("f", CastStripModel.shownLayer(CastStripModel.Live.bar, 0, true, false))
        state(home, c = true, aa = true)                                    // the pull a split second later: nothing changes
        assertTrue(strip(home).fightNow); assertEquals(9, cellOf(home, 0))
        state(home, c = false, aa = true)                                   // the fight ends while still swinging
        assertTrue("still swinging: still the In-combat set", strip(home).fightNow); assertEquals(9, cellOf(home, 0))
        state(home, c = false, aa = false)                                  // the target died: the attack stops, no fight
        assertFalse("the attack over: the out-of-combat set again", strip(home).fightNow)
        assertEquals(0, cellOf(home, 0))
    }

    @Test fun anAttackStoppedWithNoFightGoesBackToTheOwnSet() {
        val home = page()
        state(home, c = false, aa = true)
        assertEquals(9, cellOf(home, 0))
        state(home, c = false, aa = false)
        assertFalse(strip(home).fightNow); assertEquals(0, cellOf(home, 0))
    }

    /** cb23 (b) "Bar decides always": a slot's own cell casts its own thing even in combat, so the bar must switch at the fight's
     *  start at once - the ONE state document that says c (PLAYER_REGEN_DISABLED's edge, sent outside the state window) does it */
    @Test fun combatStartSwitchesTheBarOnTheFirstFightWord() {
        val home = page()
        assertEquals("before the fight word reaches the app: the own cell (the add-on casts the own thing, as shown)", 0, cellOf(home, 0))
        state(home, c = true, aa = false)                                   // a mob pulls: no attack of ours, the fight word only
        assertTrue("the first fight word: the In-combat set at once", strip(home).fightNow)
        assertEquals(9, cellOf(home, 0)); assertEquals(1, cellOf(home, 1))
        assertEquals("the fight word (combat)", strip(home).fightWhy)
        state(home, c = false, aa = false)
        assertFalse(strip(home).fightNow); assertEquals(0, cellOf(home, 0))
    }

    /** the add-on's padmap (PadMap m252): [start] = its `face.start` ("attack" / "combat"; null = an add-on before m252), [fight] its switch */
    private fun padmap(home: HomeView, start: String?, fight: Boolean = false, combat: Boolean = false) {
        val face = JSONObject().put("cc", true).also { if (start != null) it.put("start", start) }
        home.onPadMap(PadMapModel.parse(JSONObject().put("type", "padmap").put("v", "m252").put("m", JSONObject().put("page", 1)
            .put("sets", JSONArray()).put("face", face).also { if (fight) it.put("fight", true); if (combat) it.put("combat", true) }))!!)
        ShadowLooper.idleMainLooper()
    }

    /** m252 COMBAT BARS START, Only in combat: the attack before the pull changes nothing on Home or the bar; the fight word does; the
     *  fight's end goes back even while still swinging */
    @Test fun onlyInCombatWaitsForTheFight() {
        val home = page()
        padmap(home, "combat")
        state(home, c = false, aa = true)
        assertFalse("an attack before the pull: the bar keeps its own set", strip(home).fightNow)
        assertFalse(home.fightShown())
        assertEquals(0, cellOf(home, 0))
        padmap(home, "combat", fight = true, combat = true)
        state(home, c = true, aa = true)
        assertTrue("the fight: the In-combat set", strip(home).fightNow); assertEquals(9, cellOf(home, 0))
        padmap(home, "combat")
        state(home, c = false, aa = true)
        assertFalse("the fight over, still swinging: its own set again", strip(home).fightNow); assertEquals(0, cellOf(home, 0))
    }

    /** Only in combat, IN a fight: B shrinks the big controller; the attack started again brings it back (the add-on casts the In combat
     *  spells again by then). A fight's own word sent again does not, nor does an attack before the pull */
    @Test fun onlyInCombatAnAttackStartedAgainInTheFightGrowsItBack() {
        val now = 1_000L
        for (only in listOf(false, true)) {
            val g = HomeGrow()
            g.noteStart(only, switched = false, now = now)
            g.noteFight(true, true, now); g.noteAttack(true, true, now)
            assertTrue(g.shown(now))
            assertTrue(g.minimize(now))                                     // B: small, the red reminder
            g.noteAttack(true, true, now + 1); g.noteFight(true, true, now + 1)
            assertFalse("the same attack going on is no start (only=$only)", g.shown(now + 1))
            g.noteAttack(false, true, now + 2)                              // B's /stopattack
            assertFalse(g.shown(now + 2)); assertTrue(g.red(now + 2))
            g.noteAttack(true, true, now + 3)
            assertTrue("attacking again in the same fight (only=$only)", g.shown(now + 3)); assertFalse(g.red(now + 3))
            g.noteFight(false, true, now + 4)
            assertEquals("the fight over, still swinging (only=$only)", !only, g.shown(now + 4))
        }
        val g = HomeGrow()
        g.noteStart(true, switched = false, now = now)
        g.noteAttack(true, true, now)
        assertFalse("before the pull: no start", g.shown(now))
    }

    /** a change while the attack runs counts at once, both ways, with no further word on the attack */
    @Test fun aChangeDuringAnAttackCountsAtOnce() {
        val home = page()
        padmap(home, "attack", fight = true)
        state(home, c = false, aa = true)
        assertTrue(strip(home).fightNow)
        padmap(home, "combat")
        assertFalse("Only in combat: back at once", home.fightShown()); assertFalse(strip(home).fightNow)
        padmap(home, "attack", fight = true)
        assertTrue("When you attack: up again at once", home.fightShown()); assertTrue(strip(home).fightNow)
        padmap(home, "combat")
        padmap(home, "attack", fight = false)
        assertFalse("an attack the add-on no longer counts brings nothing up", home.fightShown())
    }

    /** an add-on before m252 says nothing: the attack grows Home as ever, and Settings has no tile */
    @Test fun anOlderAddOnIsAsBefore() {
        val home = page()
        padmap(home, null, fight = true)
        state(home, c = false, aa = true)
        assertTrue(strip(home).fightNow); assertEquals(9, cellOf(home, 0))
        val old = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m251","m":{"page":1,"sets":[],"face":{"cc":true}}}"""))!!
        assertEquals(null, old.fightStart); assertEquals(null, PadMapModel.startDoc(old))
        val now = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m252","m":{"page":1,"sets":[],"combat":true,"face":{"start":"combat"}}}"""))!!
        assertEquals(PadMapModel.StartDoc(only = true, combat = true), PadMapModel.startDoc(now))
        val p4 = listOf(39, 38, 0, 37).map { PadMapModel.ROW_PADTAB to it }
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 28), PadMapModel.fightStartCells(false))
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 29), PadMapModel.fightStartCells(true))
    }

    @Test fun theWcLogWords() {
        assertEquals("In-combat set", CastStripModel.layerWord("f"))
        assertEquals("Party mode set", CastStripModel.layerWord("p"))
        assertEquals("own set", CastStripModel.layerWord(null))
        assertTrue(CastStripModel.swapLine(true).startsWith("cast bar: shows the In-combat set"))
        assertTrue(CastStripModel.swapLine(false).startsWith("cast bar: shows the out-of-combat set"))
        assertTrue(CastStripModel.swapLine(true, "the fight word (combat)").endsWith(" - the fight word (combat)"))
        assertEquals("the fight word (combat)", CastStripModel.fightWhy(fightWord = true, takeover = true))
        assertEquals("an attack armed, no combat yet", CastStripModel.fightWhy(fightWord = false, takeover = true))
        assertEquals("no fight", CastStripModel.fightWhy(fightWord = false, takeover = false))
    }
}

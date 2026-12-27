package com.jrees.wowcompanion

import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * ISSUE 765 (a player: attacked in the Talents room, B closed it, and the next B gave the combat buttons away): the REAL HomeView. A fight
 * starts while another room shows; back on Home the big controller stands; a B just after the room leaves it alone while the add-on keeps
 * the combat buttons (PadMap m255), and it comes down when the add-on gives them back. With no room before it, B shrinks it as ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeRoomLeftTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080 - Strip.HEIGHT, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080 - Strip.HEIGHT)
    }

    private fun home(): HomeView {
        HomeSettings.init(app)
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        return HomeView(app, map, cast, chat) { }
    }

    private fun set(h: HomeView, name: String, v: Any) = HomeView::class.java.getDeclaredField(name).apply { isAccessible = true }.set(h, v)
    private fun big(h: HomeView): Boolean {
        val flow = HomeView::class.java.getDeclaredField("flow").apply { isAccessible = true }.get(h) as HomeFlow
        return flow.takeover
    }
    private fun b(h: HomeView) { HomeView::class.java.getDeclaredMethod("onB").apply { isAccessible = true }.invoke(h) }
    private fun switch(h: HomeView, was: Boolean, now: Boolean) {
        set(h, "fightNow", now)
        HomeView::class.java.getDeclaredMethod("roomFollow", Boolean::class.java, Boolean::class.java).apply { isAccessible = true }.invoke(h, was, now)
    }
    private fun fight(h: HomeView, on: Boolean) = h.onQuests(JSONObject().put("list", JSONArray()).put("cb", on), true)

    /** Home shown, another room over it, the fight starts there, back on Home */
    private fun attackedInARoom(): HomeView {
        val h = home()
        h.borrow(); lay(h); h.tick()
        assertFalse("no fight yet", big(h))
        h.giveBack()
        fight(h, true); set(h, "fightNow", true)
        h.borrow(); lay(h); h.tick()
        set(h, "grewAt", System.currentTimeMillis() - 5_000L)               // (the grow's own B grace is long over, as in the report)
        return h
    }

    @Test fun backOnHomeTheBigControllerStands() {
        assertTrue("the fight began in the room: Home shows the combat look", big(attackedInARoom()))
    }

    @Test fun bJustAfterTheRoomLeavesItAlone() {
        val h = attackedInARoom()
        h.leftRoomInFight()
        b(h)
        assertTrue("the add-on keeps the combat buttons: so does the picture", big(h))
        switch(h, was = true, now = false)
        assertFalse("the add-on gave them back: the picture follows", big(h))
    }

    @Test fun withNoRoomBeforeItBShrinksAsEver() {
        val h = attackedInARoom()
        b(h)
        assertFalse(big(h))
    }

    @Test fun longAfterTheRoomBShrinksAsEver() {
        val h = attackedInARoom()
        h.leftRoomInFight(); set(h, "roomLeftAt", System.currentTimeMillis() - HomeBKeep.FOLLOW_MS - 1)
        b(h)
        assertFalse(big(h))
    }
}

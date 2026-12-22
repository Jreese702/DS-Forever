package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Issue 744 (out of combat, after a spell radial "I have to hit B" before the character moves again): the wheel took the controller and,
 * closed by a FINGER with the sticks at rest, never gave it back. The real [HomeRadialView] in a window, the shared reader fed as the
 * launcher feeds it, every guest tap recorded (Quests' qact columns: the guest "radial" holds on 20, lets go on 21) and answered as the
 * game does: every way to close it sends exactly one release; a reopen in the same turn none; a held stick still delays it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RadialFingerFreeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val HOLD = 20
    private val FREE = 21
    private val W = 1240
    private val H = 1080
    private val A = 1 shl PadInput.SLOT_FACE_BOTTOM
    private val B = 1 shl PadInput.SLOT_FACE_RIGHT
    private val pad = JSONObject("""{"rows":{"qact":3}}""")
    private val spells = JSONObject("""{"type":"sradial","v":"q2","r":{"list":[{"u":1,"items":[
        {"id":403,"col":0,"n":"Lightning Bolt","i":136048},{"id":331,"col":1,"n":"Healing Wave","i":136052},
        {"id":8042,"col":2,"n":"Earth Shock","i":136026}]}],"max":6,"per":8,"row":"sradial","cells":40,"pad":true}}""")

    /** the holds and frees asked for, in order */
    private val sent = ArrayList<Int>()
    private fun frees() = sent.count { it == FREE }

    @Before fun up() {
        RootPolicy.allowed = false                          // as inside the launcher: no reader of our own, PadFeed feeds it
        rest()
        HomeSettings.init(app)
        HomeSettings.spellTap = true; HomeSettings.spellPickA = true
    }
    @After fun down() { rest(); RootPolicy.allowed = true; HomeSettings.spellTap = true; HomeSettings.spellPickA = true }

    // the shared controller (PadHub), as the launcher feeds it
    private fun hub(name: String, vararg a: Any) {
        val c = Class.forName("com.jrees.wowcompanion.PadHub")
        c.declaredMethods.first { it.name == name && it.parameterCount == a.size }.apply { isAccessible = true }
            .invoke(c.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null), *a)
    }
    private fun buttons(mask: Int) = hub("feedButtons", mask)
    private fun stick(x: Float, y: Float) = hub("feedVector", 1, x, y)
    private fun rest() { buttons(0); stick(0f, 0f); hub("feedVector", 0, 0f, 0f) }

    private fun wheel(): HomeRadialView {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val v = HomeRadialView(act, Strip(act) { }, { pad }) { cells -> cells?.forEach { sent += it.second }; cells != null }
        act.setContentView(FrameLayout(act).apply { addView(v, FrameLayout.LayoutParams(W, H)) })
        v.onDoc(spells)
        ShadowLooper.idleMainLooper()
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        return v
    }

    /** [ms] go by; the game answers each hold and each release once (Quests' guestack) */
    private var answered = 0
    private fun wait(v: HomeRadialView, ms: Long) {
        var left = ms
        while (left > 0) {
            ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); left -= 20
            while (answered < sent.size) {
                val op = if (sent[answered++] == FREE) "free" else "hold"
                v.onGuestAck(JSONObject().put("type", "guestack").put("id", "radial").put("op", op).put("ok", true))
            }
        }
    }

    /** the spell wheel open (a finger on the tap-to-cast bar: no button in it), the controller taken */
    private fun open(v: HomeRadialView) {
        v.open("sradial", 1)
        assertTrue(v.isOpen)
        wait(v, 400)
        assertEquals("the wheel took the controller", listOf(HOLD), sent)
    }

    /** a finger down and up on slice [slice] (UiKit.CR_HUB = the hub) */
    private fun finger(v: View, slice: Int) {
        val r = RectF(0f, 0f, W.toFloat(), H.toFloat())
        val p = (0 until H step 8).firstNotNullOf { y -> (0 until W step 8).firstOrNull { x ->
            UiKit.consumableRadialHit(r, x.toFloat(), y.toFloat(), null, 3) == slice }?.let { x -> PointF(x.toFloat(), y.toFloat()) } }
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val t = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(t, t, a, p.x, p.y, 0)
            v.dispatchTouchEvent(e); e.recycle()
        }
    }

    // ---------------------------------------------------------------- a finger, the sticks at rest (the bug)

    @Test fun aFingerOnASpellLetsTheControllerGoOnce() {
        val v = wheel(); open(v)
        finger(v, 0)
        assertFalse("the wheel is gone at once", v.isOpen)
        wait(v, 5_000)
        assertEquals("one release: $sent", 1, frees())
        assertEquals(listOf(HOLD, FREE), sent)
    }

    @Test fun aFingerOnTheHubLetsTheControllerGoOnce() {
        val v = wheel(); open(v)
        finger(v, UiKit.CR_HUB)
        assertFalse(v.isOpen)
        wait(v, 5_000)
        assertEquals(listOf(HOLD, FREE), sent)
    }

    /** a radial set to Hold closes at once when a finger opens it (no key is held): what it took goes back */
    @Test fun aHoldWheelOpenedByAFingerLetsTheControllerGo() {
        HomeSettings.spellTap = false
        val v = wheel()
        v.open("sradial", 1)
        assertFalse("nothing holds it open", v.isOpen)
        wait(v, 5_000)
        assertEquals(listOf(HOLD, FREE), sent)
    }

    // ---------------------------------------------------------------- as before: the controller, the reopen, the held stick

    @Test fun aAndBStillLetItGoOnce() {
        for (key in listOf(A, B)) {
            sent.clear(); answered = 0
            val v = wheel(); open(v)
            stick(1f, 0f); wait(v, 100); stick(0f, 0f)       // a slice aimed at, the stick let go: it stays lit for A
            buttons(key)
            assertFalse("key $key closes it at once", v.isOpen)
            wait(v, 100)
            assertEquals("not while the button is down (its tap would stray)", 0, frees())
            buttons(0)
            wait(v, 5_000)
            assertEquals("key $key: one release: $sent", listOf(HOLD, FREE), sent)
        }
    }

    @Test fun closedAndOpenedAgainInOneTurnKeepsTheController() {
        val v = wheel(); open(v)
        finger(v, UiKit.CR_HUB)
        v.open("sradial", 1)                                  // before the looper runs again
        wait(v, 5_000)
        assertTrue(v.isOpen)
        assertEquals("no release: the open wheel needs the controller: $sent", 0, frees())
        // and its own close still lets go, once
        finger(v, UiKit.CR_HUB)
        wait(v, 5_000)
        assertEquals("$sent", 1, frees())
    }

    /** the October rule: a stick still pushed at the pick stays the wheel's until it is back in the middle */
    @Test fun aHeldStickStillDelaysTheRelease() {
        val v = wheel(); open(v)
        stick(1f, 0f)
        finger(v, 0)
        assertFalse(v.isOpen)
        wait(v, 3_000)
        assertEquals("the stick is still pushed", 0, frees())
        stick(0f, 0f)
        wait(v, 5_000)
        assertEquals(listOf(HOLD, FREE), sent)
    }

    /** a release the game never answered is asked for again, as before (4 times at most) */
    @Test fun anUnansweredReleaseIsAskedForAgain() {
        val v = wheel(); open(v)
        finger(v, 0)
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
        assertEquals("$sent", 5, frees())
    }
}

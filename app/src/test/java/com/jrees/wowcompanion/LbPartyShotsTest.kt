package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/** DESIGN RENDER of the LB party targeting picture (LbPartyView) on the 1240 x 1080 bottom screen; runs when TRADE_SHOTS_DIR is set */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LbPartyShotsTest {
    private val out: File? = System.getenv("TRADE_SHOTS_DIR")?.let { File(it) }

    private fun artRoot() {
        val root = System.getenv("TRADE_ART_ROOT") ?: return
        val f = ArtHarvest::class.java.getDeclaredField("rootDir")
        f.isAccessible = true
        f.set(null, File(root))
    }

    private fun shot(v: LbPartyView, name: String) {
        val b = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(20, 24, 32))
        v.draw(c)
        val o = out ?: return                                            // drawn either way: a finger only finds bars that were drawn
        o.mkdirs()
        File(o, "$name.png").outputStream().use { s -> b.compress(Bitmap.CompressFormat.PNG, 100, s) }
    }

    /** the live party is shared by every test in this process: left as found */
    @org.junit.After fun forget() {
        for ((name, v) in listOf("party" to null, "cfg" to null, "lastBox" to null, "currentParty" to false, "currentCfg" to false, "box" to 1))
            PartyModel.State::class.java.getDeclaredField(name).apply { isAccessible = true }.set(PartyModel.live, v)
    }

    @Test
    fun lbPicture() {
        artRoot()
        val doc = JSONObject("""{"p":{"box":1,"fight":false,"grp":true,"m":[
            {"c":"SHAMAN","col":"ff0070dd","dead":false,"lv":20,"i":0,"n":"Korvash","off":false,"pt":"MANA","role":"NONE","u":"player"},
            {"c":"WARRIOR","col":"ffc69b6d","dead":false,"lv":21,"i":1,"n":"Brannoc","off":false,"pt":"RAGE","role":"TANK","u":"party1"},
            {"c":"MAGE","col":"ff3fc7eb","dead":false,"lv":20,"i":2,"n":"Iselle","off":false,"pt":"MANA","role":"DAMAGER","u":"party2"},
            {"c":"PRIEST","col":"ffffffff","dead":true,"lv":19,"i":3,"n":"Aldric","off":false,"pt":"MANA","role":"HEALER","u":"party3"}],
            "on":false,"sel":"bound"},"rs":2,"type":"party","v":"m104"}""")
        val p = PartyModel.parseParty(doc)!!
        PartyModel.live.onParty(p, true, System.currentTimeMillis())
        LbMap.update(JSONObject("""{"type":"lbmap","mod":"CTRL","self":"PAD1","p1":"PADDUP","p2":"PADDRIGHT","p3":"PADDDOWN","p4":"PADDLEFT","tap":"TARGETNEARESTFRIEND","tapn":"Target Nearest Friend"}"""))
        val v = LbPartyView(RuntimeEnvironment.getApplication())
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080)
        v.lb(true)
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        shot(v, "lb_open")
        v.buttons(1 shl PadInput.SLOT_DPAD_UP)
        shot(v, "lb_press_up")
        // issue 768: a finger on a bar while LB is held = Party mode's Touch action on that member; the empty place and Home stay Home's
        v.canTap = { true }
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        shot(v, "lb_touch_target")
        PartyModel.live.onCfg(PartyModel.parseCfg(JSONObject("""{"type":"partycfg","v":"m259","c":{"slots":{},"touch":{"id":8004,"n":"Lesser Healing Wave","i":136043,"k":true},
            "spells":[],"sy":{"on":false,"list":[],"known":[],"pick":{}},"pad":{"row":"party","pick":0,"now":[8,9,37,38,39]}}}"""))!!, true)
        shot(v, "lb_touch_spell")
        val got = ArrayList<Int>()
        v.onTap = { got += it }
        fun ev(a: Int, b: LbFit.Box) = android.view.MotionEvent.obtain(0L, 0L, a, (b.l + b.r) / 2f, (b.t + b.b) / 2f, 0).let { e -> v.onTouchEvent(e).also { e.recycle() } }
        fun tap(b: LbFit.Box) = ev(android.view.MotionEvent.ACTION_DOWN, b).also { if (it) ev(android.view.MotionEvent.ACTION_UP, b) }
        val bars = LbFit.bars(LbFit.Place(620f, maxOf(236f, UiKit.pauseBarsBottom + 16f), 1f, 340f, 340f))
        org.junit.Assert.assertTrue(tap(bars.getValue("PADDRIGHT"))); org.junit.Assert.assertTrue(tap(bars.getValue("PAD1")))
        org.junit.Assert.assertFalse("the empty place", tap(bars.getValue("PADDLEFT")))
        org.junit.Assert.assertFalse("Home beside the bars", tap(LbFit.Box(10f, 900f, 60f, 950f)))
        org.junit.Assert.assertEquals(listOf(2, 0), got)
        v.lb(false)
        org.junit.Assert.assertFalse("LB let go", tap(bars.getValue("PADDRIGHT")))
        v.lb(true); v.canTap = { false }; ShadowSystemClock.advanceBy(Duration.ofMillis(500)); shot(v, "lb_old_addon")
        org.junit.Assert.assertFalse("no cells", tap(bars.getValue("PADDRIGHT")))
    }
}

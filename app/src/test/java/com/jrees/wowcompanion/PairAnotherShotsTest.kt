package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import com.jrees.wowcompanion.stream.Diagnosis
import com.jrees.wowcompanion.stream.StatusView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Issue 688 (the player on 1.0.48: "cannot stream from a computer after connecting to different pc. Just says it cannot find my PC and
 * gives no option to put in a code"; their Test connection: "PC found: FAILED (The PC isn't answering)"). With a remembered PC that is
 * off, the top screen sat on "Connecting to ..." / "Checking the connection..." with no buttons at all, and the problem screen's way out
 * was named "Pair again". Now Pair another PC (X) shows on every one of those screens and opens the code entry at once.
 * PNGs when PAIR_ANOTHER_SHOTS is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PairAnotherShotsTest {
    private val out: File? = System.getenv("PAIR_ANOTHER_SHOTS")?.let { File(it) }
    private val activity by lazy { org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get() }
    private var pairs = 0

    private fun status(): Pair<FrameLayout, StatusView> {
        val v = StatusView(activity, onRetry = {}, onPairAgain = { pairs++ }, onQuality = {}, onBack = {})
        val dp = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(v, FrameLayout.LayoutParams((760 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        activity.setContentView(root)
        return root to v
    }

    private fun render(root: View, name: String) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun shown(v: View): List<String> {
        val words = ArrayList<String>()
        fun walk(x: View) {
            if (x.visibility != View.VISIBLE) return
            if (x is Button) words.add(x.text.toString())
            if (x is android.view.ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i))
        }
        walk(v)
        return words
    }

    @Test fun connectingToAnOffPcStillOffersAnotherPc() {
        val (root, v) = status()
        v.show("Connecting to OFFICE-PC…", "", "", withButtons = false, pairOnly = true)
        render(root, "688_1_connecting")
        assertEquals(listOf("Pair another PC (X)", "Back (B)"), shown(v))
        v.show("Checking the connection…", "", "", withButtons = false, pairOnly = true)
        render(root, "688_2_checking")
        assertEquals(listOf("Pair another PC (X)", "Back (B)"), shown(v))
    }

    @Test fun theProblemScreenSaysPairAnotherPc() {
        val (root, v) = status()
        val r = Diagnosis.Reason.PC_OFF
        v.show(r.title, r.detail, "Trying again in 8 s")
        render(root, "688_3_pc_off")
        assertEquals(listOf("Retry (A)", "Pair another PC (X)", "Stream quality (Y)", "Back (B)"), shown(v))
        // a touch on it is the same as X
        fun find(x: View): Button? = if (x is Button && x.text == "Pair another PC (X)") x
            else (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        find(v)!!.performClick()
        assertEquals(1, pairs)
    }

    /** the panel is 760 dp: with "Triangle" and in es / fr the words are longer; every button whole, on one line of its own */
    @Test fun longButtonNamesStayWhole() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        try {
            for (l in listOf("en", "es", "fr")) for (g in CastSettings.ButtonLayout.values()) {
                if (l != "en") listOf("../companion/app/src/main/assets/companion/i18n/$l.json", "companion/app/src/main/assets/companion/i18n/$l.json")
                    .map { File(it) }.first { it.canRead() }.let { Tr.load(l, it.readText()) }
                Tr.setChoice(app, l)
                CastSettings.init(activity); CastSettings.buttonLayout = g
                val (root, v) = status()
                v.show("PC off", "It does not answer", "Trying again in 8 s")
                render(root, "row_${l}_$g")
                val all = ArrayList<Button>()
                fun walk(x: View) { if (x is Button) all.add(x); if (x is android.view.ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i)) }
                walk(v)
                assertEquals(4, all.size)
                for (b in all) {
                    val row = b.parent as View
                    assertEquals("$l $g ${b.text}: one line", 1, b.lineCount)
                    org.junit.Assert.assertTrue("$l $g ${b.text}: inside", b.left >= 0 && b.right <= row.width && b.bottom <= row.height)
                    org.junit.Assert.assertTrue("$l $g ${b.text}: whole", b.layout.getLineWidth(0) <= b.width - b.compoundPaddingLeft - b.compoundPaddingRight + 1)
                    for (o in all) if (o !== b) org.junit.Assert.assertFalse("$l $g ${b.text} / ${o.text}", o.left < b.right && b.left < o.right && o.top < b.bottom && b.top < o.bottom)
                }
            }
        } finally { Tr.setChoice(app, "en"); CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO }
    }

    @Test fun aScreenWithNoWayOutStaysBare() {
        // the PC restarting its host / the stream closing: nothing to press there, as before
        val (root, v) = status()
        v.show("Closing the stream…", "", "", withButtons = false)
        render(root, "688_4_closing")
        assertEquals(emptyList<String>(), shown(v))
    }
}

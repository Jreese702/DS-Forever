package com.jrees.wowcompanion.fork

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowManager

/**
 * THE BOTTOM ANCHOR's activity ([BottomAnchor]; fix/duo-bottom-anchor): black, empty, display 2's top task under our bottom
 * Presentation while the game runs on a two-screen device that is not the Thor, so the device's own bottom launcher stays stopped there
 * (killed, it is not started again) and the top resumed activity, if Android ever moves it to display 2, is still DS Forever's.
 *
 * Only [DsForeverScreen] starts it ([DsForeverScreen.anchorAdopt]: one nobody asked for closes at once) and finishes it. Its window is
 * never focusable (the controller's keys never stop here); whenever it becomes the top resumed activity the game's task goes back to the
 * front ([DsForeverScreen.anchorTop]). Its own task (taskAffinity "": never part of the game's task, so moveTaskToFront of the game is
 * unaffected), out of Recents, no animation, every configuration change kept (never made again by Android for a change of display 2).
 */
class BottomAnchorActivity : Activity() {
    private var screen: DsForeverScreen? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)                     // never a saved state: DsForeverScreen asks for a fresh one each time
        noTransition()
        @Suppress("DEPRECATION") val here = windowManager.defaultDisplay.displayId
        val s = DsForeverScreen.current
        if (s == null || !s.anchorAdopt(this, here)) {
            finishAndRemoveTask()
            noTransition()
            return
        }
        screen = s
        window.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        )
        // a Back that ever reached it never closes it (only DsForeverScreen does); Android 16 calls no onBackPressed for API 36
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { }
        }
    }

    /** the anchor became the top resumed activity (display 2 the top focused display): the controller back to the game */
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) screen?.anchorTop(this)
    }

    /** covered by another app's activity on display 2 (not ours: they come over it on purpose): logged, never fought */
    override fun onStop() {
        super.onStop()
        if (!isFinishing) screen?.anchorCovered(this)
    }

    override fun onDestroy() {
        screen?.anchorReleased(this)
        screen = null
        super.onDestroy()
    }

    @Deprecated("Activity.onBackPressed")
    override fun onBackPressed() {}

    @Suppress("DEPRECATION")
    private fun noTransition() { runCatching { overridePendingTransition(0, 0) } }

    override fun finish() { super.finish(); noTransition() }
}

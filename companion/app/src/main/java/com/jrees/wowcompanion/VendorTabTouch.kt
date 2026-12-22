package com.jrees.wowcompanion

/**
 * THE VENDOR'S TAB, A FINGER'S AND THE CONTROLLER'S (issue 748, a player: "when you switch the merchants tab with tactile controls and
 * then use the arrow to navigate, it switches back to the previous tab"). The add-on has the one tab (nav.tab; Interact i204). A finger's
 * tab shows at once and goes to the add-on ([sent]), which counts it (nav.tt); until that count is in, a document may still say the tab
 * from before the touch, and [take] holds it back. A touch that never arrived ends after [WAIT_MS]: the add-on's tab counts again. Pure.
 */
class VendorTabTouch {
    private var owed = 0                // taps the add-on has not counted yet
    private var sentAt = 0L
    private var count = -1              // nav.tt as last seen
    private var last: String? = null    // the add-on's tab as last taken; null = whatever the next document says is news

    /** another window */
    fun reset() { owed = 0; count = -1; last = null }

    fun sent(now: Long) { owed++; sentAt = now }

    /** the add-on stands on another tab than [tab] (a touch that never arrived): a finger on the open tab tells it again */
    fun differs(tab: String): Boolean = owed == 0 && last != null && last != tab

    /**
     * A document: the add-on's tab [tab], its count [tt], [press] = a controller press since the last one. The tab to show, or null = keep
     * the one shown (nothing new, or a finger's is on its way). With no press only a CHANGED tab is news: without a cell for the tabs the
     * app's own tab stays until the controller moves.
     */
    fun take(tab: String, tt: Int, press: Boolean, now: Long): String? {
        if (count in 0 until tt) owed = maxOf(0, owed - (tt - count))
        count = tt
        if (owed > 0 && now - sentAt < WAIT_MS) { last = null; return null }
        owed = 0
        val news = press || tab != last
        last = tab
        return if (news) tab else null
    }

    companion object {
        /** a tap waits for the controller's buttons to be let go (TapQuiet: 3.7 s at most); usually it is back within half a second */
        const val WAIT_MS = 2_000L
    }
}

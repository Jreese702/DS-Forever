package com.jrees.wowcompanion

/**
 * THE BOTTOM SCREEN'S DRAWN FRAMES, SPLIT (fix/bottom-idle; TEST BUILDS ONLY, the Stutter lab's "sys" line). The 1585 lab on the Thor
 * (2026-12-05): the bottom screen drew ~300 frames per 5 s in the world with nothing moving, and the game ran 36 -> 41 fps with it parked.
 * The user's rule (firm, 2026-12-05): nothing that moves is throttled - every animation runs every frame from its first frame - and when
 * NOTHING on the bottom screen changes it draws nothing. This counts whether that holds:
 *
 *  - [ask] (tag = the view): a view asked for its NEXT frame because it is animating (its postInvalidateOnAnimation / FramePace's gate,
 *    the living Home disc's tick, the cast bar's sweep tick). A drawn frame with an ask since the last frame is an ANIMATING frame.
 *  - [poke] (tag = the view): the view's own invalidate() (a document, a press, a state change). A drawn frame with no ask since the last
 *    frame is an IDLE frame (an event's redraw), counted against the views that invalidated (none of the hooked ones: "other").
 *  - [drawn]: the bottom screen's draw (CompanionHost's OnDrawListener, the same as the lab's "bottom N frames").
 *
 * Standing still with nothing cooling, "idle" should be ~0 and "anim" only the views that really move. Per 5 s sample, [part]:
 * "bottom split anim 75 (Strip 75), idle 2 (MapView 2)" - each view's count is the frames it asked for (or poked), one per frame.
 * A release build: [on] false, every hook returns at its first test. Pure (no Android): BottomFramesTest.
 */
object BottomFrames {
    /** counting (a test build's lab: CompanionHost sets it with its draw listener) */
    @Volatile var on = false

    private val askedNow = LinkedHashSet<String>()
    private val pokedNow = LinkedHashSet<String>()
    private val asks = LinkedHashMap<String, Int>()
    private val idles = LinkedHashMap<String, Int>()
    private var anim = 0
    private var idle = 0

    /** [tag] asked for its next frame (it animates) */
    fun ask(tag: String) { if (!on) return; synchronized(this) { askedNow.add(tag) } }

    /** [tag] invalidated itself (an event's redraw) */
    fun poke(tag: String) { if (!on) return; synchronized(this) { pokedNow.add(tag) } }

    /** the bottom screen drew a frame */
    fun drawn() {
        if (!on) return
        synchronized(this) {
            if (askedNow.isNotEmpty()) {
                anim++
                for (t in askedNow) asks[t] = (asks[t] ?: 0) + 1
            } else {
                idle++
                if (pokedNow.isEmpty()) idles[OTHER] = (idles[OTHER] ?: 0) + 1
                else for (t in pokedNow) idles[t] = (idles[t] ?: 0) + 1
            }
            askedNow.clear(); pokedNow.clear()
        }
    }

    /** the animating / idle frames since the last call, as the lab's line part (and cleared for the next sample) */
    fun part(): String = synchronized(this) {
        "bottom split anim $anim" + who(asks) + ", idle $idle" + who(idles)
    }.also { clear() }

    /** the counts since the last [part] (tests) */
    fun animFrames(): Int = synchronized(this) { anim }
    fun idleFrames(): Int = synchronized(this) { idle }

    @Synchronized fun clear() { asks.clear(); idles.clear(); anim = 0; idle = 0 }

    /** tests: as at the process's start */
    @Synchronized fun reset() { clear(); askedNow.clear(); pokedNow.clear(); on = false }

    const val OTHER = "other"

    /** " (MapView 12, Strip 75)": the busiest first, at most [TOP] named */
    private fun who(m: Map<String, Int>): String {
        if (m.isEmpty()) return ""
        val top = m.entries.sortedByDescending { it.value }.take(TOP)
        return " (" + top.joinToString(", ") { "${it.key} ${it.value}" } + (if (m.size > TOP) ", ..." else "") + ")"
    }
    private const val TOP = 5
}

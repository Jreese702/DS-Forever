package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.CornerPathEffect
import android.graphics.DashPathEffect
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The CAST room: a faithful replica of WoW: Forever's gamepad Controller UI ("camelot" HUD), so
 * the game's own HUD can be hidden from the top screen (user ruling: layout A, ONE compact bar).
 *
 * DATA (all inside the hub's `actionbar` object, see hud_spec.md):
 *  - `hud`  = the LAYOUT: 7 layers x 8 buttons for the current page, overrides already resolved,
 *            page chips, the hide/show keys and the gamepad CVars. Slow-changing.
 *  - `hudS` = the STATE: usable / mana / range / cooldown / glow / checked / counts for the four
 *            trigger layers, stamped with the game clock. Small and frequent.
 *  - `slots` = the legacy keyboard-slot mirror, drawn only until the first `hud` arrives.
 *  [update] MERGES: each part replaces only itself, so a state-only doc never wipes the layout.
 *
 * LAYERS are chosen LOCALLY from the physical controller ([PadInput], read-only), never from the
 * log: RT -> rt, LT -> lt, both -> lr; else LB -> friendly, RB -> hostile, both -> shortcuts
 * (the shoulders swap with GamepadSwapTargetModifiers); else the base layer.
 *
 * HIDING THE GAME'S OWN HUD is NOT this view's job: the hub's GameUi owns it (element `hud`, the
 * user's three modes On / Off / Dynamic, driven through the `ui` tap-pad row into the addon's
 * WC.hudHide / WC.hudShow). This view sends NOTHING to the game. Taps on buttons show a pressed
 * look only; firing a button (the tap pad's secure row) comes later. [onCast] is kept for that.
 *
 * GEOMETRY is Blizzard's own (ActionBarStyles.lua, expanded bar), in UI units with y UP and the
 * origin at the bar centre, scaled by [k] px per unit from the view size.
 *
 * ART is Blizzard's own, cut from the user's client by wow-companion/tools/icons/extract_cast_art.py
 * and pushed to /sdcard/WowCompanion/ui/cast/ (never shipped in the APK, never committed): button
 * rings (normal / pressed / selected / hover / disabled), empty-slot art, focus shadows, the focus
 * section, shoulder badges, page chips and the preset's glyph tiles (face, D-pad, shoulders,
 * triggers, sticks). The files are decoded on a background thread; every piece falls back to the
 * old vector drawing while it loads or when its file is missing, so the room still works before
 * the art is pushed. Out-of-range glyphs use Blizzard's Disabled glyph art.
 *
 * PRESS FEEDBACK: [PadInput] reports the D-pad and face buttons by PHYSICAL position (the same
 * 0..7 order as the slots here). While one is held its slot shows Blizzard's pushed look (2 units
 * down, pressed ring, pressed glyph) plus a short flash on the press. Read-only, like the triggers.
 */
class CastView(context: Context, private val onCast: (String) -> Unit) : View(context) {

    // 1529 PERFORMANCE MODE (FramePace): this view's animation frames, paced to ~30 Hz while the player moves or fights on Home. The
    // field is nullable on purpose: View's constructor runs before it is set
    private val pace: FramePace.Gate? = FramePace.gate(this) { vsyncFrame() }
    private fun vsyncFrame() = super.postInvalidateOnAnimation()
    override fun postInvalidateOnAnimation() { pace?.frame() ?: super.postInvalidateOnAnimation() }
    /** fix/bottom-idle: the lab's split of the bottom screen's frames (BottomFrames: an event's redraw, not an animation's) */
    override fun invalidate() { BottomFrames.poke("CastView"); super.invalidate(); TopWings.poke() }  // feat/app-wings: the top layer redraws with the band

    // =================================================================== model

    private class Btn {
        /** m232 B BOUND: this is B's binding (its hold is Back): "Hold B Back" under it */
        var holdBack = false
        var p = 0                  // 1..8: D-pad left/up/right/down, face left/top/right/bottom
        var s = 0                  // storage slot (0 = reserved / scripted)
        var k = ""                 // spell | item | macro | flyout | pet | fixed | "" (empty)
        var id = 0
        var icon = 0               // texture fileDataID, 0 = none
        var art: String? = null    // "atlas:<name>" / "tex:<path>" when the icon is not a fileID
        var fx: String? = null     // interact | inspect | back | jump (scripted face buttons)
        var e = true               // button:IsEnabled()
        var ct = -1                // b-cast-bar-late: its spell's cast time in ms (0 instant, -1 unknown)
        var key: String? = null    // legacy slots only: the keybind shown in the glyph
        var special = SP_NONE      // vector stand-in when there is no loadable icon
        var unable = false         // an "Unable..." cursor / crosshair: drawn faded
        var c = -1                 // 1.0.19: the add-on's touch-cast cell on row "tcast" (-1 = none)
        var ds = false             // holds one of the companion's "DS Bar ..." macros (drives the bottom screen)
        var swapped = false        // p75: the melee / range swap's picture (the press casts the swap now): its reach mark
        var kit: String? = null    // a UiKit picture drawn in the slot (the D-pad toolbar's map / chat / Home swirl)
        var kitScale = 0.62f       // ... its size inside the slot
        var wheel = false          // the D-pad toolbar's consumables radial: a mini radial wheel
        var kitCut = false         // draw only the swirl cut out of the kit picture (the Home tile)
        var kitRot = 0f            // Party mode: the kit picture turned (the gold arrow up / down)
        var drawAlpha = 255        // Party mode: the whole slot faded (an Empty place: the ring alone at 45 %)
        var kitAlpha = 255         // Party mode: the kit picture alone faded (an arrow the box cannot take: 28 %)
        var noBadge = false        // Party mode: the D-pad slots are emptied (no glyph badge, no toolbar mark)
        var talk = false           // the D-pad toolbar's Chat: hold to talk's microphone shows on it ([talk])
        var rk = 0                 // #471: an override's spell id for its rank badge (a fight face / D-pad / trigger fight spell; 0 = [id])
        var bmp: Bitmap? = null
        var shader: BitmapShader? = null
        val empty get() = k.isEmpty()
        fun same(o: Btn?) = o != null && o.s == s && o.k == k && o.id == id
    }

    private class St {
        var u = 1; var m = 0; var r = -1; var cd = 0; var g = 0     // g: b-bar-gcd, this slot is on the GCD
        var st = Double.NaN; var du = Double.NaN
        var ch = -1; var cnt = -1
        var gl = 0; var chk = 0; var eq = 0
        var countText: String? = null
        fun reset() {
            u = 1; m = 0; r = -1; cd = 0; g = 0; st = Double.NaN; du = Double.NaN
            ch = -1; cnt = -1; gl = 0; chk = 0; eq = 0; countText = null
        }
        /** round 1533: [o]'s state (the takeover draws a copy of the hold spell's, checked) */
        fun copyFrom(o: St?) {
            if (o == null) { reset(); return }
            u = o.u; m = o.m; r = o.r; cd = o.cd; g = o.g; st = o.st; du = o.du
            ch = o.ch; cnt = o.cnt; gl = o.gl; chk = o.chk; eq = o.eq; countText = o.countText
        }
    }

    private class Hud {
        var ok = false
        var page = 1
        val pages = BooleanArray(3)
        var hidden = false
        /** false for the addon's error layout `{v=1, ok=false}`, which says nothing about the HUD */
        var hiddenKnown = false
        var swapT = false
        val layers = Array(LAYERS) { arrayOfNulls<Btn>(8) }
        val indexOfPos = Array(LAYERS) { IntArray(8) { it } }   // state index for position p-1
        val ov = arrayOfNulls<String>(STATE_LAYERS)
        /** the class-only radials (hud.ca): left = LB+LT, right = RB+RT; null for classes without one */
        var caL: Radial? = null; var caR: Radial? = null
        /** b-game-wheel-shut: the "classr" cell whose tap hides the GAME's own gamepad wheels (hud.ca.gf); null = not built */
        var caGf: Int? = null
    }

    /** one class radial: its 8 PLACES as the game lays them out (0 = top, clockwise; f-class-radial: a pet command keeps its fixed
     *  place, 4 empty), each with the add-on's touch cell on row "classr" ([cell]) and, for a pet spell, its autocast cell ([auto]) */
    private class Radial {
        val has = BooleanArray(8); val names = arrayOfNulls<String>(8); val icons = IntArray(8); val lit = BooleanArray(8)
        /** m71: each place's spell id (0 = none): the out-of-mana look */
        val ids = IntArray(8)
        val cell = arrayOfNulls<Int>(8); val auto = arrayOfNulls<Int>(8)
        /** ActionBar pa1 / Quests q62 (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities are
         *  active like growl, and a way to turn it off from those radials"): a pet command's mode on ([act]: the gold ring); a pet
         *  spell that MAY cast itself ([autoA]: the game's corners), that does ([autoOn]: the marching shine), its pet bar [slot] */
        val act = BooleanArray(8); val autoA = BooleanArray(8); val autoOn = BooleanArray(8); val slot = IntArray(8)
        /** ClassPetKeys (the user, 2026-11-16: "use the face buttons without having to select the attack to toggle the attack on and
         *  off"; 2026-11-16 again: "the glyph locations on this bar should match where they actually are on the controller"): the place
         *  on each wheel spot (top / right / bottom / left, -1 none; all -1 = no pet ability that may cast itself: not a class pet
         *  wheel) - the face button physically there toggles it; [at] = when this layout came (uptime ms): a PetAuto document after it
         *  says what changed since */
        var keys: IntArray = IntArray(ClassPetKeys.SPOTS) { -1 }; var at = 0L
        /** b-class-radial-slots: the places it HAS, in order: only these are drawn, evenly round the wheel */
        val order: List<Int> get() = (0 until 8).filter { has[it] }
        /** place [i]'s angle on the wheel (degrees, 0 = the top, clockwise) */
        fun angle(i: Int): Double { val o = order; return ClassChord.evenAngle(o.indexOf(i).coerceAtLeast(0), o.size) }
    }

    private var hud: Hud? = null
    private val state = Array(STATE_LAYERS) { Array(8) { St() } }
    private var hasState = false
    /** false while a window owns the pad (hudS.bu = 0): the game collapses its HUD and ignores LT/RT/LB/RB */
    private var barsUsable = true
    /**
     * A FIGHT'S BUTTONS LOOK THE SAME WHEREVER IT STARTED (the user on test 1706, 2026-12-28: "it like uses just blatantly different icons
     * without the glyphs. I dont understand why you arent just using the same shit"): Home shows the fight now. A window of the game open
     * behind a room (every room opens one) keeps [barsUsable] false, and the band - so the top screen's pieces too - drew the game's
     * collapsed look: smaller, no glyphs, no holds, no trigger layers. In a fight every key is our router's whatever window is open
     * (PadMap m134), so the collapsed look is wrong then: [collapsed] is false while this holds.
     */
    var fightLook = false
        set(v) { if (field != v) { field = v; setLayer(computeLayer()); invalidate() } }
    private fun collapsed(): Boolean = !barsUsable && !fightLook
    /** set for the duration of one onDraw from [barsUsable] */
    private var drawCollapsed = false
    /** the right stick's eighth (0 = top, clockwise), -1 at rest: the radial's pointed-at place */
    private var stickSector = -1
    /** b-class-radial-slots: the aiming stick as a vector (x right +, y down +), for the evenly spaced class wheel; f-class-wheel-sticks
     *  (the user 2026-11-16: "I think that either stick should work those wheels."): EITHER stick's, by [classAim]'s rule (0, 0 = none) */
    private val classAim = ClassAim(CLASS_NEUTRAL)
    private val stickX get() = classAim.aimX
    private val stickY get() = classAim.aimY
    /** the place of [r] the right stick points at now (its evenly spaced slices), -1 = none */
    private fun pointedPlace(r: Radial): Int {
        previewPointed?.let { return it }
        val o = r.order
        val deg = ClassChord.stickDeg(stickX, stickY) ?: return -1
        return o.getOrNull(ClassChord.nearest(deg, o.size)) ?: -1
    }
    private var autoAttack = false
    /** f-settings-previews: the place a preview lights (the stage's own CastView only), null = the stick's */
    private var previewPointed: Int? = null

    /** f-settings-previews: the class radial on that side fitted into [vw] x [vh], place [pointed] lit (the order's index); false = none */
    fun drawClassPreview(c: Canvas, vw: Float, vh: Float, left: Boolean, pointed: Int): Boolean {
        val r = (if (left) hud?.caL else hud?.caR) ?: return false
        previewPointed = if (pointed >= 0) r.order.getOrNull(pointed % maxOf(1, r.order.size)) ?: -1 else -1
        try { drawRadial(c, r, vw / 2f, vh / 2f, vw, vh, min(vw, vh) / 520f) } finally { previewPointed = null }
        return true
    }
    /** the swing timer (hudS.sw, combat only): which swing (0 main, 1 off, 2 ranged), its start on the
     *  app's elapsedRealtime clock in ms (NaN = none) and its length */
    private var swingKind = -1
    private var swingStartMs = Double.NaN
    private var swingDurMs = 0.0
    /** sw-dual (the user, 2026-11-16: "Dual weilding needs split swing timers for each weapon"): the OFF hand's swing (hudS.so, sent
     *  only while dual wielding; hudS.sw is then the main hand's) on the same clock, NaN = none; [offFlashAt] its own restart flash */
    private var offStartMs = Double.NaN
    private var offDurMs = 0.0
    private var offFlashAt = 0L
    /** the cast bar: start / end on the app clock in ms (NaN = no cast), channel = drains instead of fills */
    private var castStartMs = Double.NaN
    private var castEndMs = 0.0
    private var castChannel = false
    /** f-cast-bar-art: the running cast cannot be interrupted (hudS.cs.n): the game's grey "uninterruptable" fill, no pip glow */
    private var castNi = false
    /** f-cast-name: the running cast's name (hudS.cs.nm, any player cast); kept through its finish. b-cast-bar-size (the user: "A
     *  except remove the icon from the bottom"): no spell icon anywhere, the name only */
    private var castName: String? = null
    /** fix/cast-glow: the running cast's spell (hudS.cs.id, ActionBar nbar37; 0 = not said) and icon (hudS.cs.i; 0 = none): the
     *  normal buttons' casting outline ([castOn]) */
    private var castSpellId = 0
    private var castIcon = 0
    /** the finish being played is a CHANNEL's (hudS.ce.h): the channel's full bar, glow and sparkles */
    private var finishChannel = false
    private var castEndSeen = Double.NaN
    /** the bar's one-shot flash: which (FLASH_x) and when (elapsedRealtime) */
    private var flashKind = 0
    private var flashAtMs = 0L

    private fun flash(kind: Int) { flashKind = kind; flashAtMs = SystemClock.elapsedRealtime(); invalidate(); onLine?.invoke() }

    /**
     * Home sets this while it shows the band in combat: the view then draws the line along its own
     * bottom edge that divides the controller area from the page, and that line IS the swing timer
     * (user, 2026-09-29). While a swing runs, a gold fill grows along it; otherwise it is the plain kit
     * divider, so the page always has one line. Only drawn in the band layouts.
     */
    var bottomLine = false
        set(v) { if (field != v) { field = v; invalidate(); onCastState?.invoke() } }   // feat/wk-itemcast: the rooms' bar re-asks [ownCastBarShown]
    /**
     * b-cast-any (the user on test9: "the cast bar doesn't play when like, opening container or using the hearthstone"): out of the
     * combat takeover the line is the CAST BAR ONLY - drawn while one of the player's casts (any: an item, an object, a profession)
     * or its finish runs, nothing otherwise (no divider, no swing), so the band's rest look is unchanged
     */
    /** b-cast-bar-size: Home's fight takeover is up: the cast bar goes along the top edge (else the strip under the buttons) */
    var castTop = false
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    var castOnly = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** p-swing-timer, batch 12 (the user: "swing timer also turned off cast bar, they should be seperate"): false = the bottom line shows
     *  no SWING (its fill and its restart flash); the CAST bar and its flashes stay (Settings > Home "Swing timer") */
    var swingOn = true
        set(v) { if (field != v) { field = v; invalidate() } }
    /** P4 (the user's ruling 2026-11-22): Home's edit mode previews the fight look - with no swing of the game's running, a stand-in swing
     *  loops along the line ([PREVIEW_SWING_MS]) so Swing timer On / Off shows; false (always outside edit mode) = nothing changes */
    var swingPreview = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Edit Home (the user, 2026-11-23: "I was just meaning to declutter it in that mode we can hide them"; then "Hide them too" for the
     *  ZL / ZR chips): the band's L / R shoulder plates' and ZL / ZR trigger chips' strength (Party mode's trigger plates too, a held
     *  trigger's glow with them), 1 = drawn as ever, 0 = not drawn (Home fades it with edit mode's chrome). Their room stays: nothing
     *  else moves */
    var platesAlpha = 1f
        set(v) { val a = v.coerceIn(0f, 1f); if (field != a) { field = a; invalidate() } }

    /** P1 (edit mode's top bar pieces): slot [pos]'s box (0..3 the D-pad L / U / R / D, 4..7 the faces) in this view's px into [out] */
    fun slotRect(pos: Int, out: RectF) {
        bandSlot(pos, slotRectBox)
        val h = slotRectBox[2] / 2f
        out.set(slotRectBox[0] - h, slotRectBox[1] - h, slotRectBox[0] + h, slotRectBox[1] + h)
    }
    private val slotRectBox = FloatArray(3)

    /**
     * DIAMONDS only (Home's band; LATER 16 + 18, UI Art's HARMONY_SPEC): ZL / ZR wells low under the LB / RB plates
     * (they slide together with a "+" when both are held), lit while held (the game's trigger glow) and dimmed otherwise, so the
     * triggers read as modifiers. Collapsed (a window owns the pad: the game ignores them) = both dimmed.
     */
    var triggerStrip = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /**
     * IN FIGHTS = TOP SCREEN (TopSlide): Home's band slid up off the bottom screen for the fight (the add-on's Wings hold the controls on
     * the top screen). The view stays VISIBLE - its pad reader keeps running (B, the radial, the triggers come through it) - but draws
     * nothing and runs no frame clock, and its cast bar is not shown ([ownCastBarShown]: the rooms' bar takes the cast). Set by Home at
     * the up-slide's end, cleared at the down-slide's start
     */
    var away = false
        set(v) { if (field != v) { field = v; invalidate(); onCastState?.invoke() } }
    /**
     * THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23: "When the controller moves to the top, the cast bar should still
     * show across the top of the bottom screen ... Same thing with the swing timer"): Home's fight strip (HomeLayoutSolver.hasFightStrip,
     * FightCastStripView) carries this view's line - the cast bar, the swing timer, both hands - while the band is away and through its
     * slide: the band draws no line of its own, the strip paints it ([drawFightStrip]), and the cast stays Home's ([ownCastBarShown]:
     * the rooms' bar leaves it out). Set by Home
     */
    var lineAway = false
        set(v) { if (field != v) { field = v; invalidate(); onCastState?.invoke(); onLine?.invoke() } }
    /** the line's state moved (a hud state document, a flash, a predicted cast): Home's fight strip redraws */
    var onLine: (() -> Unit)? = null
    // feat/top-castbar: Cast bar in fights = Top screen in the takeover is [lineAway] with no strip (TopCombatBar.lineAt's TOP: the
    // add-on's own bar above the HUD has the cast and the swing) - the 1523 lineTop (the game's own casting bar) and stripNoCast (the
    // strip's swing alone while the game's swing timer was off) are gone with that path

    /** while true the band draws NO presses (no push-down, no flash): Home's Select cursor owns the pad then
     *  (user 2026-09-30, LATER item 23a). Layers and the triggers still follow the pad. */
    var quietPresses = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * FIGHT FACE BUTTONS (user 2026-10-01, Spellbook's PadMap m7): in a fight, the base set's fixed face buttons show the
     * spell the user gave them for fights: game position 5 = X / face-left (Interact), 6 = Y / face-top (Inspect),
     * 8 = A / face-bottom (Jump) -> that spell's icon fileID; B (7) never has one. The host fills it from the padmap
     * document (Slot.fight); positions without a fight spell keep their game look. Drawn only while [fightFaceOn]
     * (default OFF). No combat gate of its own any more (user 2026-10-01: "follow the exact same logic as the controller
     * expanding, using the start attack"): the host's fightFaceOn + the ARMED positions in fightFace decide, and Spellbook
     * arms the keys on start attack OR combat.
     */
    var fightFace: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; fightBtns.fill(null); invalidate() } }
    var fightFaceOn = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fightBtns = arrayOfNulls<Btn>(8)

    // =================================================================== PARTY MODE'S STRIP (PARTY_BUILD.md 4.3)

    /**
     * Home sets this while Party mode is on and routing (at rest, and in a fight: there is no takeover then). Off = today's strip,
     * untouched. The pictures come from [PartyStrip] over [PartyModel.live]; the held trigger from this view's own reader (padLt / padRt).
     */
    var partyStrip = false
        set(v) { if (field != v) { field = v; partyBtns.clear(); invalidate() } }
    /** the trigger plates' top in this view's px (Home: frame y 124 less the band's own top) */
    var partyPlateTop = 116f
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Home's fight state for the strip's Y (the in-combat action only shows in a fight) */
    var partyFight = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val partyBtns = HashMap<String, Btn>()

    /** something Party mode draws changed (a cfg, the box, a roster): the strip redraws */
    fun partyChanged() { if (partyStrip) invalidate() }

    private fun partyOverride(h: Hud, src: Int): Btn? {
        if (!partyStrip) return null
        val live = PartyModel.live
        val party = live.party
        val cfg = live.cfg
        if (src < 4) {
            // the D-pad: emptied, the game's gold arrow inside, a direction the box cannot go dimmed to 28 %
            val dir = when (src) { 0 -> PartyModel.Dir.LEFT; 1 -> PartyModel.Dir.UP; 2 -> PartyModel.Dir.RIGHT; else -> PartyModel.Dir.DOWN }
            val lit = PartyStrip.arrows(party?.n ?: 1, live.box, party?.pet == true)[dir] == true
            return partyBtns.getOrPut("d$src$lit") {
                Btn().apply {
                    p = src + 1; k = "fixed"; e = true
                    kit = if (src == 0) "move_arrow_left" else "move_arrow_right"
                    kitRot = when (src) { 1 -> -90f; 3 -> 90f; else -> 0f }
                    kitScale = 0.66f; noBadge = true
                    kitAlpha = if (lit) 255 else (255 * 0.28f).toInt()
                }
            }
        }
        val face = when (src) { 4 -> "x"; 5 -> "y"; 6 -> "b"; else -> "a" }
        val pic = PartyStrip.face(face, PartyStrip.layer(padLt, padRt), cfg, party, live.box, partyFight)
        return when (pic.kind) {
            // the game's own Y (Inspect) and its red Back: the game's base buttons, whatever layer is held
            PartyStrip.Kind.INSPECT, PartyStrip.Kind.BACK -> h.layers[N][src] ?: partyBtns.getOrPut("f$src") {
                Btn().apply { p = src + 1; k = "fixed"; e = true; fx = if (pic.kind == PartyStrip.Kind.BACK) "back" else "inspect"; classify(this) }
            }
            PartyStrip.Kind.EMPTY -> partyBtns.getOrPut("e$src") { Btn().apply { p = src + 1; k = ""; e = true; drawAlpha = (255 * 0.45f).toInt() } }
            // m132: Y in a fight with nothing armed targets the member: the friendly reticle
            PartyStrip.Kind.TARGET -> partyBtns.getOrPut("t$src") {
                Btn().apply { p = src + 1; k = "fixed"; e = true; fx = "target"; classify(this); special = SP_RETICLE_FRIENDLY }
            }
            PartyStrip.Kind.SPELL, PartyStrip.Kind.SMART -> {
                val s = pic.spell!!
                val b = partyBtns.getOrPut("s$src:${s.i}:${pic.lit}") {
                    Btn().apply { p = src + 1; k = "spell"; id = s.id; icon = s.i; e = true; classify(this); unable = !pic.lit; holdBack = src == 6 }
                }
                if (b.icon > 0 && b.shader == null) resolve(b, true)
                b
            }
        }
    }

    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val plateRect = RectF()
    private val plateMatrix = android.graphics.Matrix()

    /** the ZL / ZR plates (v13): 126 x 78 in Home's well look, the trigger's glyph 50 px 34 in, the chord spells 30 px round, 33 apart */
    private fun drawPartyPlates(c: Canvas) {
        for (left in booleanArrayOf(true, false)) drawPartyPlate(c, left)
    }
    /** one of Party mode's ZL / ZR trigger plates ([drawPartyPlates]; feat/app-wings: the top screen's chip piece in Party mode) */
    private fun drawPartyPlate(c: Canvas, left: Boolean) {
        val ps = width / FRAME_W
        val cfg = PartyModel.live.cfg
        run {
            val l = if (left) 14f * ps else width - 140f * ps
            plateRect.set(l, partyPlateTop, l + 126f * ps, partyPlateTop + 78f * ps)
            val lit = PartyStrip.plateLit(left, padLt, padRt)
            UiKit.module(c, plateRect, scale = ps)
            if (lit) {
                platePaint.style = Paint.Style.FILL; platePaint.color = UiKit.SOFT_GOLD; platePaint.alpha = 120
                platePaint.maskFilter = android.graphics.BlurMaskFilter(6f * ps, android.graphics.BlurMaskFilter.Blur.NORMAL)
                c.drawRoundRect(plateRect.left + 6f * ps, plateRect.top + 6f * ps, plateRect.right - 6f * ps, plateRect.bottom - 6f * ps,
                    8f * ps, 8f * ps, platePaint)
                platePaint.maskFilter = null; platePaint.alpha = 255
            }
            UiKit.pad(c, "${padSet()}_${if (left) "ltrigger" else "rtrigger"}", plateRect.left + 34f * ps, plateRect.centerY(), 50f * ps)
            for ((i, s) in PartyStrip.plateIcons(cfg, left).withIndex()) {
                val r = 15f * ps
                val cx = plateRect.left + 66f * ps + r + 33f * ps * i
                val cy = plateRect.centerY()
                val bmp = Icons.get(s.i)
                if (bmp != null) {
                    val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    plateMatrix.setScale(2f * r / bmp.width, 2f * r / bmp.height); plateMatrix.postTranslate(cx - r, cy - r)
                    sh.setLocalMatrix(plateMatrix)
                    platePaint.style = Paint.Style.FILL; platePaint.shader = sh
                    platePaint.alpha = if (s.k) 255 else 130
                    c.drawCircle(cx, cy, r, platePaint)
                    platePaint.shader = null; platePaint.alpha = 255
                } else {
                    platePaint.style = Paint.Style.FILL; platePaint.color = Color.rgb(60, 52, 40)
                    c.drawCircle(cx, cy, r, platePaint)
                }
            }
        }
    }

    /**
     * THE ROOM BAR on the D-pad (user 2026-10-02: "I want this to work just like the in combat bar, and have its own group
     * page that is on the default layer out of combat"). Spellbook's router makes the bare D-pad drive Home's room bar OUT
     * of combat; the host mirrors it here: [roomBar] = D-pad game position 1..4 (left / up / right / down) -> what it does
     * ("left" / "right" = move, "open", "back", anything else = a dot), and [roomBarOn] while that mode is live (the host
     * turns it off in fights, when the game's D-pad is back). The base layer's D-pad then draws as its own "Room bar" group.
     */
    var roomBar: Map<Int, String>? = null
        set(v) { if (field != v) { roomMotionStart(field, v); field = v; roomBtns.fill(null); invalidate() } }
    var roomBarOn = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /**
     * fix/loot-dpad-bar (the user on test 1603, 2026-12-06: "When looting the dpad shows the default buttons under the toolbar which should
     * basically never show at all when ds toolbar is on"): the toolbar's want (the padmap's dpad.want). A loot window (any game window)
     * makes the router step aside for it - dpad.on false, aside = the window - so [roomBarOn] fell and the game's D-pad slots 1-4 showed;
     * while a window owns the pad ([barsUsable] false) the game's D-pad never fires those slots, so the toolbar keeps the D-pad then
     */
    var roomBarWant = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the toolbar's pictures on the bare D-pad: the router holds it, or it is wanted and a window owns the pad (never the slots under it) */
    fun roomBarLive(): Boolean = roomBarOn || (roomBarWant && !barsUsable)
    private val roomBtns = arrayOfNulls<Btn>(4)

    /**
     * movable Home fix round 1 (SPEC section 10): the toolbar's Left / Right pictures never jump. A SWAP (Left <-> Right: edit mode's
     * draft preview, Save's mirror) slides each picture from the other slot to its own over [roomSlideMs] on the page's curve, crossing
     * in the gap between Up and Down; any other change of Left / Right cross-fades over ROOM_FADE_MS. Only while the room bar is drawn.
     */
    var roomSlideMs: Long = Motion.MODULE_OPEN
    private val roomPrev = arrayOfNulls<Btn>(4)
    private var roomMotionAt = 0L
    private var roomMotionMs = 0L
    private var roomSwap = false
    private var roomFadeNext = false
    /** [roomBar] = [v] with the cross-fade even for a swap (fix round 3: Home's Save hold given up, the pictures go back to `d`) */
    fun roomBarFade(v: Map<Int, String>?) { roomFadeNext = true; try { roomBar = v } finally { roomFadeNext = false } }
    private fun roomMotionStart(old: Map<Int, String>?, new: Map<Int, String>?) {
        roomMotionMs = 0L
        if (!roomBarLive() || old == null || new == null || layout == Layout.FULL) return
        if (old[1] == new[1] && old[3] == new[3]) return
        roomSwap = !roomFadeNext && old[1] == new[3] && old[3] == new[1]
        for (i in 0 until 4) roomPrev[i] = roomBtns[i]
        roomMotionAt = SystemClock.elapsedRealtime()
        roomMotionMs = if (roomSwap) roomSlideMs else ROOM_FADE_MS
    }
    /** the room bar's motion now (0 .. 1 on the curve), null = none running */
    fun roomMotionK(now: Long = SystemClock.elapsedRealtime()): Float? {
        if (roomMotionMs <= 0L) return null
        val u = (now - roomMotionAt).toFloat() / roomMotionMs
        if (u >= 1f || u < 0f) { roomMotionMs = 0L; for (i in 0 until 4) roomPrev[i] = null; return null }
        return roomCurve.getInterpolation(u)
    }
    val roomMotionSwap: Boolean get() = roomSwap
    private val roomCurve by lazy { Motion.curve() }

    /**
     * p35 (the user 2026-11-10: "change the left and right D-pad button Icons to move the bar left or right. until the home bar is
     * closed"): while Home's room bar is open (the toolbar's Down, or the Home Bar command on any button), the bare D-pad's Left / Right
     * show the bar's arrows (the bar holds the controller then: they move it)
     */
    var barArrows = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val barBtns = arrayOfNulls<Btn>(2)

    /**
     * HOLD TO TALK ON THE TOOLBAR'S CHAT (the user, 2026-11-16: "usage and chat indicated by a mic symbol on the toolbar and the color of
     * the chat is the mic"; [HoldTalk]): null = the switch off (the Chat picture alone). [TalkFace.Mode.READY] = a small microphone on the
     * picture's corner in the last used chat's colour; LISTEN = a big microphone in its place, a halo following the voice's level; WORK
     * = the words being worked out (dimmed); NO_VOICE = no voice model (dimmed, the line says where to get one). The host sets it.
     */
    data class TalkFace(val mode: Mode, val colour: Int, val level: Float = 0f) { enum class Mode { READY, LISTEN, WORK, NO_VOICE } }
    var talk: TalkFace? = null
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * HOLD TO TALK'S LINE under the D-pad: the chat's header ([prefix], "Party: ") in its [colour], the [words]; [ask] = "Show, then A
     * sends": the A and B glyphs at its end (A sends, B drops); a [note] (sent, refused, no voice) in plain words; [alpha] its fade
     */
    data class TalkLine(val prefix: String, val colour: Int, val words: String, val ask: Boolean = false, val note: Boolean = false,
                        val alpha: Int = 255)
    var talkLine: TalkLine? = null
        set(v) {
            if (field == v) return
            field = v
            if (v == null) talkLineBox.setEmpty()
            // Home draws the line over its page, under this band (HomeView.dispatchDraw): the page redraws
            var p = parent
            while (p is View) { p.invalidate(); p = p.parent }
        }
    /** where the line was last drawn, in the drawing page's px (the tests; empty = none) */
    val talkLineBox = RectF()

    /**
     * HOLD TO TALK'S POP-UP (the user, 2026-11-17: "on the push to talk, I want to add some pop up tabs to press L or R to change what
     * chat that its for. lets give it its own pop up UI around it."): a Home module under the D-pad while the hold lasts and its words
     * wait - the chats usable now as tabs ([tabs], [sel] chosen; TalkTabs) with the gold arrows and L / R on the row's ends, the big
     * microphone in the chosen chat's colour ([face]: its halo follows the voice), the words under it after the chat's header
     * ([prefix]); [ask] = A sends / B drops; [alpha] the wait's fade. Drawn instead of [talkLine] while set.
     */
    data class TalkPanel(val tabs: List<TalkTabs.Tab>, val sel: Int, val face: TalkFace, val prefix: String, val words: String,
                         val ask: Boolean = false, val alpha: Int = 255,
                         /** the words are going out: B alone at the end (it gives them up), where it stood while they waited */
                         val stop: Boolean = false)
    var talkPanel: TalkPanel? = null
        set(v) {
            if (field == v) return
            field = v
            if (v == null) { talkPanelBox.setEmpty(); talkTabBoxes = emptyList() }
            var p = parent
            while (p is View) { p.invalidate(); p = p.parent }
        }
    /** where the panel was last drawn, in the drawing page's px (touch, the tests; empty = none) */
    val talkPanelBox = RectF()
    /** the panel's tabs as last drawn (page px) with their keys: a finger picks one ([onTalkTab]) */
    var talkTabBoxes: List<Pair<String, RectF>> = emptyList(); private set
    /** a finger on one of the panel's tabs (the host picks it) */
    var onTalkTab: ((String) -> Unit)? = null
    private val talkGaps = UiKit.TabGaps(vertical = false)
    private val pTalkWords by lazy { UiKit.bodyPaint(30f) }

    /** a touch at page px ([x], [y]): true = the panel's (a tab hit picks it) */
    fun talkPanelTouch(x: Float, y: Float): Boolean {
        if (talkPanel == null || !talkPanelBox.contains(x, y)) return false
        talkTabBoxes.firstOrNull { it.second.contains(x, y) }?.let { onTalkTab?.invoke(it.first) }
        return true
    }

    /**
     * the panel, drawn by the page this band stands in (as [drawTalkLine]): under the band's D-pad, the page's width, so it never covers
     * the D-pad's Left being held; [host] asks for the tab gaps' next frames
     */
    fun drawTalkPanel(c: Canvas, ox: Float, oy: Float, maxRight: Float, host: View?) {
        talkPanelBox.setEmpty()
        val p = talkPanel ?: return
        if (p.alpha <= 0 || hud == null || layout == Layout.FULL || k <= 0f || p.tabs.isEmpty()) { talkTabBoxes = emptyList(); return }
        var bot = 0f
        for (pos in 0 until 4) { bandSlot(pos, bandBox); bot = max(bot, oy + bandBox[1] + bandBox[2] / 2f) }
        val box = RectF(14f, bot + 10f, maxRight - 14f, bot + 10f + TALK_PANEL_H)
        talkPanelBox.set(box)
        val layer = if (p.alpha < 255) c.saveLayerAlpha(RectF(box.left - 4f, box.top - 4f, box.right + 4f, box.bottom + 4f), p.alpha) else -1
        // SINGLE SCREEN MODE's vision (docs/SINGLE_SCREEN_VISION.md: "SHEET 200 - short-lived plates (the hint plate, hold to talk's
        // pop-up)"): over the game the panel is the SHEET glass with the ink edge, not the bottom screen's opaque well
        if (SingleVision.on) UiKit.glass(c, box, SingleVision.Surface.SHEET) else UiKit.module(c, box)
        // the tabs: the Chat room's row (TabGaps, the hanging tabs, one label size that fits, each in its chat's colour)
        val sel = p.sel.coerceIn(0, p.tabs.size - 1)
        val rects = talkGaps.row(p.tabs.size, box.left + 10f, box.right - 10f, box.top + 14f, 68f, 210f, sel, host)
        val fitW = (rects.minOfOrNull { it.width() } ?: 0f) - 44f
        // the vision's type scale: one size (SMALL 22) over the game, a long label cut with an ellipsis below - no shrink-to-fit
        val probe = UiKit.bodyPaint(if (SingleVision.on) SingleType.SMALL else 28f, Color.WHITE)
        val labels = p.tabs.filter { it.key != "WHISPER" }.map { Tr.t(it.label) }
        if (!SingleVision.on) while (labels.any { probe.measureText(it) > fitW } && probe.textSize > 18f) probe.textSize -= 1f
        val hits = ArrayList<Pair<String, RectF>>(p.tabs.size)
        for ((i, t) in p.tabs.withIndex()) {
            val r = rects[i]
            UiKit.tab(c, r, "", i == sel, onTop = false)
            val col = if (i == sel) t.colour else Color.argb(170, Color.red(t.colour), Color.green(t.colour), Color.blue(t.colour))
            val tp = UiKit.bodyPaint(probe.textSize, col).apply { textAlign = Paint.Align.CENTER }
            val label = android.text.TextUtils.ellipsize(Tr.t(t.label), android.text.TextPaint(tp), fitW,
                android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(label, r.centerX(), r.centerY() + 10f, tp)
            hits += t.id to RectF(r)                 // a whisper by its person (TalkTabs.Tab.id)
        }
        talkTabBoxes = hits
        UiKit.moveArrows(c, rects[sel], left = p.tabs.size > 1, right = p.tabs.size > 1, words = false)     // "Wrap around" (2026-11-17)
        talkGaps.badges(c)
        // the microphone: the toolbar's big one, in the chosen chat's colour, its halo on the voice
        val micY = box.top + 14f + 68f + 96f
        drawTalkBig(c, box.centerX(), micY, 210f, p.face, SystemClock.uptimeMillis())
        // the words under it after the chat's header; A sends / B drops at the end while they wait
        val glyph = 44f
        val tail = if (p.ask || p.stop) 2 * (glyph + 10f) + 8f else 0f
        val pre = p.prefix
        pTalkWords.color = p.face.colour
        val preW = pTalkWords.measureText(pre)
        val room = box.width() - 48f - tail - preW
        var words = p.words
        if (pTalkWords.measureText(words) > room) {
            val n = pTalkWords.breakText(words, true, (room - pTalkWords.measureText("…")).coerceAtLeast(0f), null)
            words = words.substring(0, n).trimEnd() + "…"
        }
        val lineW = preW + pTalkWords.measureText(words) + tail
        val base = box.bottom - 30f
        var tx = box.centerX() - lineW / 2f
        c.drawText(pre, tx, base, pTalkWords); tx += preW
        c.drawText(words, tx, base, pTalkWords); tx += pTalkWords.measureText(words)
        if (p.ask || p.stop) {
            val gy = base - (pTalkWords.descent() - pTalkWords.ascent()) / 2f + pTalkWords.descent()
            if (p.ask) UiKit.pad(c, aGlyphName(), tx + 8f + glyph / 2f, gy, glyph)
            UiKit.pad(c, UiKit.backGlyph(), tx + 8f + glyph * 1.5f + 10f, gy, glyph)
        }
        if (layer >= 0) c.restoreToCount(layer)
        if (p.face.mode == TalkFace.Mode.LISTEN) host?.redrawIn(33L)
    }

    private val pTalk by lazy { UiKit.bodyPaint(26f) }
    private val pTalkDisc = Paint(Paint.ANTI_ALIAS_FLAG)

    /** the big microphone in the Chat slot's place (not [TalkFace.Mode.READY]); returns the next frame's delay */
    private fun drawTalkBig(c: Canvas, cx: Float, cy: Float, size: Float, t: TalkFace, now: Long): Long {
        val listen = t.mode == TalkFace.Mode.LISTEN
        if (listen) {
            // the halo: the voice's level, and a slow breath so a quiet room still shows it listens
            val breath = 0.5f + 0.5f * sin(2.0 * Math.PI * (now % 1200L) / 1200.0).toFloat()
            val r = size * (0.30f + 0.10f * t.level.coerceIn(0f, 1f) + 0.03f * breath)
            pTalkDisc.style = Paint.Style.FILL
            pTalkDisc.color = t.colour; pTalkDisc.alpha = (70 + 110 * t.level.coerceIn(0f, 1f)).toInt()
            c.drawCircle(cx, cy, r, pTalkDisc)
        }
        pTalkDisc.style = Paint.Style.FILL; pTalkDisc.color = Color.argb(200, 8, 6, 4)
        c.drawCircle(cx, cy, size * 0.27f, pTalkDisc)
        val a = when (t.mode) { TalkFace.Mode.LISTEN -> 255; TalkFace.Mode.WORK -> 150; else -> 95 }
        VoiceUi.mic(c, cx, cy + size * 0.02f, size * 0.42f, t.colour, alpha = a)
        return if (listen) 33L else Long.MAX_VALUE
    }

    /** READY: the small microphone on the Chat picture's lower-left corner, in the chat's colour */
    private fun drawTalkBadge(c: Canvas, cx: Float, cy: Float, iconHalf: Float, t: TalkFace) {
        val r = iconHalf * 0.40f
        val bx = cx - iconHalf * 0.58f; val by = cy + iconHalf * 0.58f
        pTalkDisc.style = Paint.Style.FILL; pTalkDisc.color = Color.argb(230, 8, 6, 4)
        c.drawCircle(bx, by, r, pTalkDisc)
        pTalkDisc.style = Paint.Style.STROKE; pTalkDisc.strokeWidth = maxOf(1.5f, r * 0.12f); pTalkDisc.color = Theme.bronze
        c.drawCircle(bx, by, r, pTalkDisc)
        VoiceUi.mic(c, bx, by + r * 0.06f, r * 1.25f, t.colour)
    }

    /**
     * the line under the D-pad, drawn by the page this band stands in (Home: over its chat, under the band; this view is only as tall as
     * its buttons): [ox] / [oy] = this view's place on [c], [maxRight] the page's right edge
     */
    fun drawTalkLine(c: Canvas, ox: Float, oy: Float, maxRight: Float) {
        talkLineBox.setEmpty()
        val l = talkLine ?: return
        if (l.alpha <= 0 || hud == null || layout == Layout.FULL || k <= 0f) return
        var bot = 0f; var left = Float.MAX_VALUE
        for (pos in 0 until 4) {
            bandSlot(pos, bandBox); val hs = bandBox[2] / 2f
            bot = max(bot, oy + bandBox[1] + hs); left = min(left, ox + bandBox[0] - hs)
        }
        val h = TALK_LINE_H
        val glyph = h * 0.66f
        val pad = 16f
        val icon = h * 0.62f
        val pre = l.prefix                         // the chat's own header, in the app's language already (ChatView.prefixFor)
        val preW = if (l.note) 0f else pTalk.measureText(pre)
        val tail = if (l.ask) 2 * (glyph + 8f) + 6f else 0f
        val x = maxOf(12f, left)
        val maxW = maxRight - 12f - x
        var words = if (l.note) Tr.t(l.words) else l.words
        val room = maxW - pad * 2 - icon - 10f - preW - tail
        if (pTalk.measureText(words) > room) {
            val n = pTalk.breakText(words, true, (room - pTalk.measureText("…")).coerceAtLeast(0f), null)
            words = words.substring(0, n).trimEnd() + "…"
        }
        val w = pad * 2 + icon + 10f + preW + pTalk.measureText(words) + tail
        val y = bot + 10f
        val box = RectF(x, y, x + w, y + h)
        talkLineBox.set(box)
        val layer = l.alpha < 255
        if (layer) c.saveLayerAlpha(RectF(box.left - 4f, box.top - 4f, box.right + 4f, box.bottom + 4f), l.alpha)
        if (SingleVision.on) UiKit.glass(c, box, SingleVision.Surface.SHEET)      // the vision: the SHEET glass over the game
        else {
            pTalkDisc.style = Paint.Style.FILL; pTalkDisc.color = Color.argb(245, 6, 6, 10)
            c.drawRect(box.left + 4f, box.top + 4f, box.right - 4f, box.bottom - 4f, pTalkDisc)
            UiKit.border(c, box, "border_tooltip", 18f, Color.rgb(120, 120, 120))
        }
        VoiceUi.mic(c, box.left + pad + icon / 2f, box.centerY(), icon, l.colour, alpha = if (l.note) 170 else 255)
        val base = box.centerY() - (pTalk.ascent() + pTalk.descent()) / 2f
        var tx = box.left + pad + icon + 10f
        if (!l.note) { pTalk.color = l.colour; c.drawText(pre, tx, base, pTalk); tx += preW }
        pTalk.color = if (l.note) Theme.textDim else l.colour
        c.drawText(words, tx, base, pTalk)
        if (l.ask) {
            val gx = box.right - pad / 2f - glyph / 2f
            UiKit.pad(c, UiKit.backGlyph(), gx, box.centerY(), glyph)
            UiKit.pad(c, aGlyphName(), gx - glyph - 8f, box.centerY(), glyph)
        }
        if (layer) c.restore()
    }

    private fun aGlyphName(): String = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> "ltr_a"; CastSettings.ButtonLayout.PLAYSTATION -> "shp_cross"; else -> "rev_a"
    }

    private fun roomOverride(li: Int, src: Int): Btn? {
        if (barArrows && li == N && (src == 0 || src == 2)) {
            val i = src / 2
            return barBtns[i] ?: Btn().apply { p = src + 1; k = "fixed"; e = true; special = if (i == 0) SP_ARROW_L else SP_ARROW_R }
                .also { barBtns[i] = it }
        }
        if (!roomBarLive() || li != N || src > 3) return null
        val what = roomBar?.get(src + 1) ?: return null
        roomBtns[src]?.let { if (it.icon > 0 && it.shader == null) resolve(it, false); return it }
        val b = Btn().apply {
            p = src + 1; k = "fixed"; e = true
            // PadMap m29 ("DS WoW toolbar", the user's D-pad layout): the same pictures as Home's bar
            when (what) {
                "map" -> kit = "ricon_map"
                "chat" -> { kit = "ricon_chat"; talk = true }
                // the Home disc's swirl, as the Home button draws it, filling the tile (user 10-06: "made a bit larger")
                "home" -> { kit = "home_stone_rough"; kitCut = true; kitScale = 0.95f }   // the bar Home button's own face, 1:1 (user 10-06)
                // the consumables radial (user 10-06: "should look like a little mini Radial wheel")
                "radial" -> wheel = true
                else -> special = when (what) {
                    "left" -> SP_ARROW_L; "right" -> SP_ARROW_R; "open" -> SP_ARROW_U; "back", "close" -> SP_ARROW_D
                    else -> SP_DOT
                }
            }
        }
        if (b.icon > 0) resolve(b, false)
        roomBtns[src] = b
        return b
    }

    /**
     * A FIGHT FACE'S COOLDOWN (user 2026-10-01: "when I use earthshock it does not look like it goes on cooldown at all").
     * The host (Spellbook's data: the real cooldown when readable, else the tooltip's cooldown, and the GCD after a
     * successful cast) calls this with the start on SystemClock.elapsedRealtime() and the length; the face then draws a
     * cooldown over its icon until it runs out. A new call replaces the old one (a longer cooldown after a GCD, a reset).
     * [pos] = game position 5 / 6 / 8. durMs <= 0 clears it. [gcd]: it is only the global cooldown (issue 720).
     */
    // ================================================================ p75 THE MELEE / RANGE SWAP (PadMap m240; the user, 2026-12-13: "I
    // want you to really think about how to integrate this for all classes and build it into our settings and controller menus in an
    // intuitive way", then "No wrong this needs to be in combat ONLY"): while the swap is on (the add-on's `swap` word: in a fight, the
    // target in melee range) a place with an In melee spell wears its picture and the reach mark - the press casts it now, as the router
    // does (p76: and that spell's own skill alert, SkillAlert.forPlace's In melee look)
    /** every place's swap (PadMapModel.swapRefs: layer * 8 + position - 1, the tab the press takes now); null = none / Off */
    var swapRefs: Map<Int, PadMapModel.Ref>? = null
        set(v) { if (field != v) { field = v; swapBtns.fill(null); invalidate() } }
    /** the swap is on now (the add-on's `swap` word) */
    var swapLive = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val swapBtns = arrayOfNulls<Btn>(32)
    private fun swapOverride(li: Int, src: Int): Btn? {
        if (!swapLive || li !in 0 until STATE_LAYERS || src == 6) return null
        if (li == N && ((barArrows && (src == 0 || src == 2)) || (roomBarLive() && src <= 3))) return null   // the room bar's (no swap there)
        val at = li * 8 + src
        val r = swapRefs?.get(at) ?: return null
        val icon = r.icon.takeIf { it > 0 } ?: return null
        val cached = swapBtns[at]
        if (cached != null && cached.icon == icon) { if (cached.shader == null) resolve(cached, src >= 4); return cached }
        val b = Btn().apply { p = src + 1; k = if (r.item || r.layer == "item") "item" else "spell"; this.icon = icon; e = true; id = r.stateId ?: 0; swapped = true }
        classify(b)
        resolve(b, src >= 4)
        b.rk = r.spellId ?: 0
        swapBtns[at] = b
        return b
    }

    // ================================================================ m190 HOLD TO CAST (the user's pick 2026-11-24, "A: corner badge")
    /** every place's hold spell (PadMapModel.holdRefs: layer * 8 + position - 1); the button wears it as a corner badge (HoldArt) */
    var holdRefs: Map<Int, PadMapModel.Ref>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    private val holdCdStart = LongArray(32)
    private val holdCdDur = LongArray(32)
    /** every CURRENT `holdcd` (PadMap m190, the whole state): each hold spell's cooldown onto its badge's sweep, on the app's clock */
    fun holdCooldowns(cds: Map<Int, PadMapModel.FaceCd>, arrivalMs: Long) {
        holdCdDur.fill(0L)
        for ((key, cd) in cds) if (key in 0..31) { holdCdStart[key] = PadMapModel.cdStartMs(cd, arrivalMs); holdCdDur[key] = PadMapModel.cdDurMs(cd) }
        invalidate()
    }
    /**
     * ActionBar tcd1 (GitHub issues 602 / 630: "Please make the ZL/ZR actions show cooldowns"; "Please add the cooldown timers on L2/R2
     * bars"): the trigger layers' places (key layer * 8 + position - 1, layers 1-3) - their In-combat spells and bar slots - with a
     * cooldown or GCD running, as the add-on reads them in a fight (the learned length; the bar slots' own times are secret there).
     * Drawn as the bare layer's fight faces are ([fightCd] in [drawSlot]: the same dark sweep, the GCD the same way). Issue 720 (tcd2):
     * the bare layer's (0) own slots too, for the time their state hides in a fight ([timeHidden]: the bare D-pad's with the toolbar off
     * had the 50 % dim alone), and each place's GCD word ([trigCdGcd])
     */
    private val trigCdStart = LongArray(32)
    private val trigCdDur = LongArray(32)
    private val trigCdGcd = BooleanArray(32)
    /** when a place's OWN cooldown left the document (its end, or the add-on's "not cooling" before it): [cdJustOver] */
    private val trigCdOver = LongArray(32)
    /** every CURRENT `trigcd` (the whole state) on the app's clock */
    fun trigCooldowns(cds: Map<Int, PadMapModel.FaceCd>, arrivalMs: Long) {
        for (key in 0..31) if (trigCdDur[key] > 0L && !trigCdGcd[key] && key !in cds) trigCdOver[key] = min(arrivalMs, trigCdStart[key] + trigCdDur[key])
        trigCdDur.fill(0L)
        for ((key, cd) in cds) if (key in 0..31) {
            trigCdStart[key] = PadMapModel.cdStartMs(cd, arrivalMs); trigCdDur[key] = PadMapModel.cdDurMs(cd); trigCdGcd[key] = cd.gcd
        }
        invalidate()
    }
    /** remaining fraction of place [key]'s cooldown (`trigcd`), or -1 (none) */
    private fun trigCdLeft(key: Int, now: Long): Float {
        val d = trigCdDur.getOrNull(key) ?: return fcNone()
        if (d <= 0L) return fcNone()
        val left = trigCdStart[key] + d - now
        return if (left > 0L) fcSaid(left, d, (left.toFloat() / d).coerceIn(0f, 1f), trigCdGcd[key]) else fcNone()
    }
    /**
     * issue 720 (2026-12-21): place [key]'s own cooldown is over by `trigcd` and no state document has come since ([STATE_LAG_MS]
     * for one read just before the end). In a fight the state is paced, up to half a second behind, so it still says "cooling" with no time -
     * the 50 % dim: the icon went half dark just as its pie ran out and the spell was ready. That old word draws nothing; a newer one does
     * (the length was too short), and so does a cooldown whose time was never known (the GCD's own entry says nothing about it)
     */
    private fun cdJustOver(key: Int, now: Long): Boolean {
        val end = if (trigCdDur[key] > 0L && !trigCdGcd[key]) trigCdStart[key] + trigCdDur[key] else trigCdOver[key]
        return end in 1L..now && fightStatesAt < end + STATE_LAG_MS
    }
    /**
     * COOLDOWN NUMBERS ([CdNumbers]; the user, 2026-12-05): a fight cooldown is handed to [drawSlot] as a fraction ([fightCd]); each helper
     * that answers one ([trigCdLeft], [radialCmdCd], [holdCdLeft], [fightCdLeft]) also says its milliseconds left and in all here, so the
     * slot can write its seconds, and (issue 720) whether it is only the GLOBAL cooldown ([fcGcd]: the documents' `g` - it was parsed and
     * dropped, so every cast lit a spell that can't be used). Plain fields (nothing made per frame); read by [drawSlot] only when its
     * fightCd came from one of them
     */
    private var fcLeftMs = -1L
    private var fcDurMs = -1L
    private var fcGcd = false
    private fun fcSaid(leftMs: Long, durMs: Long, frac: Float, gcd: Boolean = false): Float { fcLeftMs = leftMs; fcDurMs = durMs; fcGcd = gcd; return frac }
    private fun fcSaidS(leftS: Double, lenS: Double, frac: Float): Float = fcSaid((leftS * 1000.0).toLong(), (lenS * 1000.0).toLong(), frac)
    private fun fcNone(): Float { fcLeftMs = -1L; fcDurMs = -1L; fcGcd = false; return -1f }
    /** tcd2 (issue 720): the bare layer's own slot at [src] cools and its state has no time for it (a fight: secret). Out of one the
     *  state's own times are exact and stay the picture, and the GCD is the state's too (its `g`) */
    private fun timeHidden(src: Int, now: Long): Boolean {
        val h = hud ?: return false
        return hasState && state[N][h.indexOfPos[N][src]].cd == 1 && !(now / 1000.0 < exStart[src] + exDur[src])      // (none kept: NaN)
    }
    /** tcd1: the fight-cooldown fraction for the slot drawn at layer [li], position [src] with override [fb]: the bare layer's fight
     *  faces (facecd), else a trigger layer's own slot or In-combat spell (trigcd; tcd2: the bare layer's own slot where its time is
     *  hidden); nothing for a command / Party mode / toolbar picture */
    private fun slotFightCd(li: Int, src: Int, fb: Btn?, now: Long): Float = when {
        fb != null && fb.swapped -> swapCdLeft(li * 8 + src, now)              // the 1667 review: the In melee spell's own, never its Press's
        fb != null && isRadialCmd(fb) -> radialCmdCd(fb.id, li, src, now)
        fb != null && fb.k == "spell" && !isTrigFight(fb) -> fightCdLeft(src, now)
        li == N && fb == null -> if (timeHidden(src, now)) trigCdLeft(src, now) else -1f
        li in 1 until STATE_LAYERS && (fb == null || isTrigFight(fb)) -> trigCdLeft(li * 8 + src, now)
        else -> -1f
    }

    /** q9: a command button wearing a spell radial's shown spell ([commandSpells]) */
    private fun isRadialCmd(b: Btn) = b.k == "command" && b.id > 0
    /** q9: a spell radial's button's cooldown: its spell's as the radial counts it ([RadialModel.Cd], the add-on's `sradialcd` after a
     *  cast from the wheel), else a trigger layer's own (trigcd: ActionBar nbar37 resolves the place to the same spell) */
    private fun radialCmdCd(id: Int, li: Int, src: Int, now: Long): Float {
        val len = RadialModel.Cd.len(id)
        if (len > 0.0) RadialModel.Cd.left(id).let { l -> return fcSaidS(l, len, (l / len).toFloat().coerceIn(0f, 1f)) }
        return if (li in 1 until STATE_LAYERS) trigCdLeft(li * 8 + src, now) else fcNone()
    }

    /** PadMap m243 (the user, 2026-12-14: "finish those other things"): every CURRENT `holdcd`'s `x` - each place's In melee spell's own
     *  cooldown (a spell, a macro's spell now) on the app's clock, the key as [swapRefs]' */
    private val swapCdStart = LongArray(32)
    private val swapCdDur = LongArray(32)
    fun swapCooldowns(cds: Map<Int, PadMapModel.FaceCd>, arrivalMs: Long) {
        swapCdDur.fill(0L)
        for ((key, cd) in cds) if (key in 0..31) { swapCdStart[key] = PadMapModel.cdStartMs(cd, arrivalMs); swapCdDur[key] = PadMapModel.cdDurMs(cd) }
        invalidate()
    }
    /** the 1667 review: the face wearing the In melee spell ([swapOverride]) never shows its PRESS's cooldown (facecd / trigcd are the
     *  press's place's); the In melee spell's own: m243 a spell's from `holdcd`'s `x` ([swapCooldowns]), an item's (or a macro's item
     *  now) from the `itemcd` document, as a bag item's hold has - else none */
    private fun swapCdLeft(key: Int, now: Long): Float {
        val r = swapRefs?.get(key) ?: return fcNone()
        val d = swapCdDur.getOrNull(key) ?: 0L
        if (d > 0L) {
            val left = swapCdStart[key] + d - now
            if (left > 0L) return fcSaid(left, d, (left.toFloat() / d).coerceIn(0f, 1f))
        }
        val item = when {
            r.layer == "item" -> r.key?.removePrefix("i:")?.toIntOrNull()
            r.item -> r.id
            else -> r.mt
        } ?: return fcNone()
        val len = ItemCd.len(item); val l = ItemCd.left(item)
        return if (len > 0.0 && l > 0.0) fcSaidS(l, len, (l / len).toFloat().coerceIn(0f, 1f)) else fcNone()
    }

    private fun holdCdLeft(key: Int, now: Long): Float {
        val d = holdCdDur.getOrNull(key) ?: return fcNone()
        if (d <= 0L) {
            val item = holdRefs?.get(key)?.takeIf { it.layer == "item" }?.key?.removePrefix("i:")?.toIntOrNull() ?: return fcNone()
            val len = ItemCd.len(item); val l = ItemCd.left(item)                // a bag item's hold: the item's own cooldown
            return if (len > 0.0 && l > 0.0) fcSaidS(l, len, (l / len).toFloat().coerceIn(0f, 1f)) else fcNone()
        }
        val left = holdCdStart[key] + d - now
        return if (left > 0L) fcSaid(left, d, (left.toFloat() / d).coerceIn(0f, 1f)) else fcNone()
    }

    /**
     * The hold spell's BADGE on the button just drawn (the canvas at its centre, the slot's scale), on the cluster's outer side: the hold
     * spell with its own sweep and (m195, the user on test 1529: "they look like they are ready to cast in conditions that they are not
     * like when mana is low or its out of range") its state by spell id (the add-on's hudS.fs, as the fight spells' - not enough mana
     * blue, not usable grey, out of range red; round 1533, the user: "The red outline is an eyesore we should just shade the ability like
     * we do with the glyphs" - ONE shade of its icon, HoldArt.stateFilter, no red ring); THE CHARGE RING round it ("after like .25s of
     * holding I want a charge up circle to appear around the little hold icon"; round 1533: "it should be a glowing ring around the
     * skill" - HoldCast.watch, the app's own reading of the pad, for a place the add-on keeps now on this layer - from 0.25 s filling to
     * the fire point, where the hold casts and the takeover has it); while the hold has taken the big face
     * ([drawTakeover]) the badge wears the TAP spell. [drawn] the slot drawn (0..3 the D-pad, 4..7 the faces), [src] its game position
     * - 1, [b] the button.
     */
    private fun drawHold(c: Canvas, drawn: Int, src: Int, li: Int, circle: Boolean, b: Btn?, now: Long): Long {
        if (li !in 0 until STATE_LAYERS || drawCollapsed || quietPresses) return Long.MAX_VALUE
        val key = li * 8 + src
        val ref = holdRefs?.get(key) ?: return Long.MAX_VALUE
        val up = SystemClock.uptimeMillis()
        val pos = src + 1
        val w = HoldCast.watch
        val heldHere = w.layerOf(pos) == li
        val ch = if (heldHere) w.charge(pos, up) else -1f
        val charged = ch >= 0f && w.charged(pos, up)
        // feat/hold-morph (the user, 2026-11-27: "I want the button hold to transition that small circle into the big one and then back
        // after the cast is complete or canceled"): the takeover's morph here (ruling A: a trigger let go keeps it; a ghost going home)
        val tm = HoldCast.takeover.morphAt(pos, li, now)
        val half = (if (circle) 38f else 40f) * k / 2f
        val iconHalf = half - 3f * k
        var next = if (heldHere) 16L else Long.MAX_VALUE                 // held: the ring may appear / fill on the next frames
        val (ox, oy) = HoldArt.outer(drawn)
        val cbx = ox * (if (circle) 0.703f else 0.662f) * iconHalf
        val cby = oy * (if (circle) 0.581f else 0.727f) * iconHalf
        val cr = (if (circle) 0.486f else 0.468f) * iconHalf
        // the MOVING CIRCLE: from the badge's corner into the big face's middle, growing to its size (its glowing ring with it)
        val bx = cbx * (1f - tm)
        val by = cby * (1f - tm)
        val r = cr + (iconHalf - cr) * tm
        // round 1533 (the user on test 1532: "When using hold to cast it will show the button glyph as red if the original spell was not
        // usable, I want that to also shift with the ability that its showing casting so its not confusing"): always the HOLD spell on its
        // badge, in its own shade; the tap spell is never on it (m195's swap retired; the top screen's nbar25 does the same).
        // feat/hold-morph: the badge IS the moving circle - it hands its look over to the checked big face ([drawTakeover], drawn under
        // it at the same place and size) as it grows, and takes it back on the way home
        val ba = 1f - HoldMorph.faceShare(tm)
        val icon = Icons.get(ref.icon)
        val hst = ref.stateId?.let { fightStates[it] }
        val sw = holdCdLeft(key, now)
        // THE ALTERNATE'S ALERT (the user on test 1636: "I set one up on my alternate for my y button ... the small circle for my Y
        // button did not [light]"): the hold's own look (its place and side, SkillAlert.forPlace alt) round this small circle, sized for
        // it, under the badge - while the hold spell is ready (its state's usable bit, off its own cooldown) or its buff check is missing
        val alk = if (ba > 0.004f) SkillAlert.forPlace(li + 1, pos, alt = true, id = ref.stateId ?: 0,
            usable = hst == null || hst.u == 1, cooling = (hst != null && hst.cd == 1) || sw > 0f) else null
        if (alk != null) next = min(next, 33L)
        // fix/hold-ring-full THE BEAT (the user on 1667: "the charging effect does not go 100% around the icon, it stops short"): from the
        // fire the complete ring stays STILL round the badge at its corner, the badge's picture in it, then fades
        // (HoldCast.Watch.flashAlpha) - the morph below runs from the fire as ever, out of it (the casting look never waits)
        val fl = if (heldHere) w.flashAlpha(pos, up) else 0f
        if (fl > 0f) {
            holdBeat(c, cbx, cby, cr, icon, fl, hst?.let { HoldArt.stateFilter(it.u, it.m, it.r) })
            next = min(next, 16L)
        }
        if (ba > 0.004f) {
            val lr = if (alk != null) SkillAlert.SMALL_GLOW * r else 2f * r
            val bs = if (ba < 1f) c.saveLayerAlpha(bx - lr, by - lr, bx + lr, by + lr, (255 * ba).toInt()) else -1
            alk?.let { SkillAlert.draw(c, bx, by, r, true, it, now, small = true) }
            HoldArt.badge(c, bx, by, r, icon, sw, lit = ch >= 0f, filter = hst?.let { HoldArt.stateFilter(it.u, it.m, it.r) })
            if (bs >= 0) c.restoreToCount(bs)
        }
        // fix/charge-ring (the user on test 1540: "So for some reason with the new hold to cast animation we removed the charge up
        // circle?"): THE CHARGE RING IS THE HOLD'S, not the morph's (1540 drew it inside the badge's fade and faded it by the morph: with
        // the button's last takeover still on the big face the badge is that face - no ring at all while held again). While the press
        // FILLS it is drawn round the badge's corner at its own size in full - int/1539's look, whatever the morph is doing; from the
        // fill (charged, and the takeover THIS press's fill started: not a previous one still on the face) it rides the moving circle
        // and hands its gold to the checked face's ring as that fades in (1 - its share, [HoldMorph.faceShare])
        if (ch >= 0f && fl <= 0f) {
            val t = HoldCast.takeover
            val own = charged && t.pos == pos && t.startedAt >= now - (up - w.pressedAt(pos))
            if (!own) HoldArt.chargeRing(c, cbx, cby, cr, ch, charged)
            else if (ba > 0.004f) {
                val rs = if (ba < 1f) c.saveLayerAlpha(bx - 2f * r, by - 2f * r, bx + 2f * r, by + 2f * r, (255 * ba).toInt()) else -1
                HoldArt.chargeRing(c, bx, by, r, ch, true)
                if (rs >= 0) c.restoreToCount(rs)
            }
        }
        if (sw > 0f) next = min(next, 33L)
        if (tm > 0f || HoldCast.takeover.morphing(now)) next = min(next, HoldCast.takeover.morphNextMs(now))
        return next
    }

    /** fix/hold-ring-full THE BEAT: the complete charge ring round a still copy of the badge at ([x], [y]) radius [r], at alpha [a] */
    private fun holdBeat(c: Canvas, x: Float, y: Float, r: Float, icon: android.graphics.Bitmap?, a: Float, filter: android.graphics.ColorFilter? = null) {
        val lr = 2.2f * r
        val s = if (a < 1f) c.saveLayerAlpha(x - lr, y - lr, x + lr, y + lr, (255 * a).toInt()) else -1
        HoldArt.badge(c, x, y, r, icon, -1f, lit = true, filter = filter)
        HoldArt.chargeRing(c, x, y, r, 1f, true)
        if (s >= 0) c.restoreToCount(s)
    }

    /** feat/hold-morph: the morph over the tap's slot at [src] on layer [li] now (0 = none: the tap as ever) - only where a takeover's
     *  face is really drawn (the same gates and fired spell as [drawTakeover]) */
    private fun tapMorph(src: Int, li: Int, now: Long): Float {
        if (li !in 0 until STATE_LAYERS || drawCollapsed || quietPresses) return 0f
        val t = HoldCast.takeover
        val ghost = t.ghostAt(src + 1, li)
        val m = t.morphAt(src + 1, li, now)
        if (m <= 0f) return 0f
        val key = (if (ghost) t.ghostLayer else t.layer) * 8 + src
        return if (takeRefOf(if (ghost) t.ghostStarted else t.startedAt, key) != null) m else 0f
    }

    /** the 1532 audit: the takeover's fired spell, taken at its first frame ([drawTakeover]) */
    private var takeRef: PadMapModel.Ref? = null
    private var takeRefAt = Long.MIN_VALUE
    private var takeRefKey = -1
    /** m195: the hold spell's picture for the takeover (a button of its own, so the big face is drawn as any spell's: ring, glyph, tints) */
    private val takeBtns = arrayOfNulls<Btn>(32)
    private fun takeoverBtn(key: Int, src: Int, ref: PadMapModel.Ref): Btn {
        val cached = takeBtns[key]
        if (cached != null && cached.icon == ref.icon && cached.id == (ref.id ?: 0)) { if (cached.shader == null) resolve(cached, src >= 4); return cached }
        val b = Btn().apply { p = src + 1; k = "spell"; id = ref.id ?: 0; this.icon = ref.icon; e = true }
        classify(b)
        resolve(b, src >= 4)
        takeBtns[key] = b
        return b
    }

    /**
     * m195 THE TAKEOVER (the user on test 1529: "When casting a hold spell its not clear, I think it needs to take over the main spell circle
     * until the [GCD] completes following it or if its canceled for whatever reason"): while HoldCast.takeover holds this button (its
     * position and layer) the big face is the HOLD spell - its icon, its state's tints, its own cooldown or the GCD after it as the
     * face's sweep - over the tap spell, easing back when it ends. Drawn after the tap's own slot, before the badge. ROUND 1533 (the
     * user: "When the ability is casting it should show the ability with a golden ring, a great example of this is raptor strikes normal
     * behavior"): the face is drawn CHECKED - the game's own gold checked ring (frame_*_selected, 4 units beyond the button: the art a
     * queued Raptor Strike wears on the game's gamepad bar) - and the hold spell's checked state as the state document reads it goes to
     * the takeover (HoldCast.Takeover.chk: a queue whose end word was lost)
     */
    private fun drawTakeover(c: Canvas, pos: Int, src: Int, li: Int, circle: Boolean, now: Long): Long {
        if (li !in 0 until STATE_LAYERS || drawCollapsed || quietPresses) return Long.MAX_VALUE
        val t = HoldCast.takeover
        // RULING A (the user's pick 2026-11-25, "Stay until it ends"): on its fired layer, and on a layer that only lacks its triggers -
        // LT + X's hold stays on the bare layer's main circle after LT is let go (HoldCast.Takeover.showsOn)
        // feat/hold-morph: or the GHOST - a takeover a newer one on another button replaced, morphing home to its badge
        val ghost = t.ghostAt(src + 1, li)
        if (!ghost && (t.pos != src + 1 || !t.showsOn(li))) return Long.MAX_VALUE
        if (!ghost && !gcdStartS.isNaN() && !gcdDurS.isNaN()) t.gcd((gcdStartS * 1000.0).toLong(), (gcdDurS * 1000.0).toLong())
        val a = if (ghost) 1f else t.alpha(now)                             // (its clock: the takeover lets go at the end of its ease)
        if (a <= 0f) return Long.MAX_VALUE
        val m = t.morphAt(src + 1, li, now)
        if (m <= 0f) return if (ghost || t.pos < 0) Long.MAX_VALUE else t.morphNextMs(now)
        val key = (if (ghost) t.ghostLayer else t.layer) * 8 + src          // the FIRED layer's hold spell, not the shown layer's
        // the 1532 audit: the spell that FIRED, kept by the takeover's start - a fight the hold's own cast starts hands the band In combat's
        // hold refs (another spell, or none, on that place) while the takeover still runs
        val ref = takeRefOf(if (ghost) t.ghostStarted else t.startedAt, key) ?: return Long.MAX_VALUE
        val tb = takeoverBtn(key, src, ref)
        val gl = if (ghost || gcdDurS.isNaN()) -1f else t.gcdLeft(now, (gcdDurS * 1000.0).toLong())
        val own = holdCdLeft(key, now)
        val sweep = maxOf(gl, own)
        if (gl > own) fcGcd = true                                          // issue 720: the pie is the GCD's, not the hold spell's own
        val half = (if (circle) 38f else 40f) * k / 2f
        val iconHalf = half - 3f * k
        // round 1533: the hold spell's own state, CHECKED (the game's gold ring); its read of "checked" goes to the takeover - only a
        // state document that came after the takeover started (an older one's chk says nothing of this queue)
        val hst = ref.stateId?.let { fightStates[it] }
        if (!ghost && hst != null && fightStatesAt >= t.startedAt) t.chk(hst.chk, now)
        takeSt.copyFrom(hst); takeSt.chk = 1
        // feat/hold-morph: the checked face rides the MOVING CIRCLE ([drawHold]'s: from the badge's corner and size into the middle at
        // full size) - its gold ring and glow with it - and takes the circle's look over from the badge as it grows ([HoldMorph.faceShare])
        val fa = HoldMorph.faceShare(m)
        if (fa <= 0.004f) return t.morphNextMs(now)
        val (ox, oy) = HoldArt.outer(pos)
        val cr = (if (circle) 0.486f else 0.468f) * iconHalf
        val ms = (cr + (iconHalf - cr) * m) / iconHalf
        val layerSave = c.save()
        if (m < 1f) {
            c.translate(ox * (if (circle) 0.703f else 0.662f) * iconHalf * (1f - m), oy * (if (circle) 0.581f else 0.727f) * iconHalf * (1f - m))
            c.scale(ms, ms)
        }
        if (fa < 1f) c.saveLayerAlpha(-60f * k, -60f * k, 60f * k, 60f * k, (255 * fa).toInt())
        drawSlot(c, pos, 0f, 0f, circle, tb, takeSt, -1, now, false, 0f, null, sweep)
        // its masked picture is built off the UI thread on first use: until it lands, the icon straight from the cache (never a dark face)
        if (tb.shader == null) {
            HoldArt.bigFace(c, 0f, 0f, iconHalf, Icons.get(ref.icon), circle, sweep = sweep,
                filter = if (takeSt.m == 1) cfMana else if (takeSt.u != 1) HoldArt.cfUnusable else null, own = !fcGcd)   // issue 720: its shade too
            drawChecked(c, circle)
            // the glyph over it, as drawSlot draws it (red out of range only)
            drawGlyphBadge(c, 11.5f * k, -(if (circle) 8.5f else 11.5f) * k, pos, null, takeSt.r == 0, false)
        }
        c.restoreToCount(layerSave)
        return t.morphNextMs(now)
    }
    /** feat/hold-morph: the fired spell of the takeover that started at [startedAt] (the current one's, or the ghost's) - kept from its
     *  first frame (the 1532 audit: a fight's In combat tab may change the hold refs while it runs); two kept, newest first */
    private fun takeRefOf(startedAt: Long, key: Int): PadMapModel.Ref? {
        if (takeRefAt == startedAt && takeRefKey == key) return takeRef
        if (ghostRefAt == startedAt && ghostRefKey == key) return ghostRef
        ghostRef = takeRef; ghostRefAt = takeRefAt; ghostRefKey = takeRefKey
        takeRefAt = startedAt; takeRefKey = key; takeRef = holdRefs?.get(key)
        return takeRef
    }
    private var ghostRef: PadMapModel.Ref? = null
    private var ghostRefAt = Long.MIN_VALUE
    private var ghostRefKey = -1
    /** round 1533: the takeover's copy of the hold spell's state (drawn checked) */
    private val takeSt = St()
    /** round 1533: the tap slot's state under a takeover (no halo, no count, the hold spell's range for its glyph); a hold that is no
     *  spell: neutral */
    private val tapUnder = St()
    private val neutralSt = St()
    /**
     * round 1533: the state the takeover's face shows over the tap's slot at [src] on layer [li] now - the fired hold spell's (the state
     * document's fs, as [drawTakeover] draws it), neutral for a hold that is no spell - or null when no takeover is drawn there (the same
     * gates as [drawTakeover]; its GCD read first, as there)
     */
    private fun takeoverStateOver(src: Int, li: Int, now: Long): St? {
        if (li !in 0 until STATE_LAYERS || drawCollapsed || quietPresses) return null
        val t = HoldCast.takeover
        if (t.pos != src + 1 || !t.showsOn(li)) return null
        if (!gcdStartS.isNaN() && !gcdDurS.isNaN()) t.gcd((gcdStartS * 1000.0).toLong(), (gcdDurS * 1000.0).toLong())
        if (t.alpha(now) <= 0f) return null
        val key = t.layer * 8 + src
        val ref = takeRefOf(t.startedAt, key) ?: return null
        return ref.stateId?.let { fightStates[it] } ?: neutralSt.also { it.reset() }
    }
    /** the game's checked ring round the slot at the canvas's centre (drawSlot's own, for the cache's face drawn over it) */
    /** the game's checked ring (frame_*_selected, 4 units beyond the button) or its vector stand-in */
    private fun checkedRing(c: Canvas, fr: FrameArt, cx: Float, cy: Float, sizeU: Float, half: Float, corner: Float, circle: Boolean) {
        val sel = fr.selected
        if (sel != null) drawCentered(c, sel, cx, cy, sizeU + 8f, sizeU + 8f)
        else {
            pStroke.color = RING_CHECKED; pStroke.strokeWidth = 1.5f * k
            shape(c, cx, cy, half + 1.6f * k, corner * 1.2f, circle, pStroke)
        }
    }

    /** fix/cast-glow: [b]'s spell is the cast running now (hudS.cs: its id, else its icon) */
    private fun castOn(b: Btn, now: Long): Boolean {
        if (castStartMs.isNaN() || now >= castEndMs + CAST_GRACE_MS) return false
        return castMatch(if (b.k == "spell") b.id else 0, b.rk, b.icon, castSpellId, castIcon)
    }

    private fun drawChecked(c: Canvas, circle: Boolean) {
        val fr = if (circle) ci else sq
        val sizeU = if (circle) 38f else 40f
        val sel = fr.selected
        if (sel != null) drawCentered(c, sel, 0f, 0f, sizeU + 8f, sizeU + 8f)
        else {
            val half = sizeU * k / 2f
            pStroke.color = RING_CHECKED; pStroke.strokeWidth = 1.5f * k
            shape(c, 0f, 0f, half + 1.6f * k, sizeU * k / 7f * 1.2f, circle, pStroke)
        }
    }

    fun fightCooldown(pos: Int, startMs: Long, durMs: Long, gcd: Boolean = false) {
        if (pos !in 1..8) return
        fightCdStart[pos - 1] = startMs; fightCdDur[pos - 1] = durMs; fightCdGcd[pos - 1] = gcd
        invalidate()
    }
    /** the fight cooldown's look: false = the game's dark sweep (as a real cooldown), true = the dashed estimate arc */
    var fightCdDashed = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fightCdStart = LongArray(8)
    /** b-bar-gcd: the running GCD (app seconds) the bar slots flagged g = 1 sweep with */
    private var gcdStartS = Double.NaN
    private var gcdDurS = Double.NaN
    private val fightCdDur = LongArray(8)
    /** issue 720: ... it is only the global cooldown (facecd's `g`) */
    private val fightCdGcd = BooleanArray(8)

    /** remaining fraction of fight face [src]'s cooldown, or -1. PadMap m165: a macro using an ITEM there ([fightItems]) has the
     *  item's cooldown from the `itemcd` document ([ItemCd]: the same sweep the bags and the item wheel draw) */
    private fun fightCdLeft(src: Int, now: Long): Float {
        val d = fightCdDur[src]
        if (d <= 0L) {
            val item = fightItems?.get(src + 1) ?: return fcNone()
            val len = ItemCd.len(item); val l = ItemCd.left(item)
            return if (len > 0.0 && l > 0.0) fcSaidS(l, len, (l / len).toFloat().coerceIn(0f, 1f)) else fcNone()
        }
        val left = fightCdStart[src] + d - now
        return if (left > 0L) fcSaid(left, d, (left.toFloat() / d).coerceIn(0f, 1f), fightCdGcd[src]) else fcNone()
    }

    /**
     * PadMap m165 (the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when using it"): base-set
     * game position 1..8 -> the item a macro drawn there as a fight thing uses now (HomeFightFace.items); its sweep is the item's own
     */
    var fightItems: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    init { context.atHostEnd(ItemCd.onChange(weakly(this) { v -> v.postInvalidate() })) }       // weakly: [weakly]

    /**
     * THE D-PAD'S IN-COMBAT SPELLS (Track C; the user after test15: "The DS toolbar buttons are still not changing in combat like they
     * should... the Dpad specifically"): base-layer D-pad position (1..4) -> its In-combat spell's icon, set by the host ONLY while the
     * game is in a fight (PadMap m44: in fights such a D-pad press casts it). Drawn over DS Forever's D-pad layout then; a direction
     * without one keeps the layout's picture (it still does chat / radial / map / Home).
     */
    var fightDpad: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; dpadFightBtns.fill(null); invalidate() } }
    private val dpadFightBtns = arrayOfNulls<Btn>(4)

    private fun dpadFightOverride(li: Int, src: Int): Btn? {
        if (li != N || src > 3) return null
        val icon = fightDpad?.get(src + 1)?.takeIf { it > 0 } ?: return null
        val cached = dpadFightBtns[src]
        if (cached != null && cached.icon == icon) { if (cached.shader == null) resolve(cached, false); cached.rk = fightRanks?.get(src + 1) ?: 0; return cached }
        val b = Btn().apply { p = src + 1; k = "spell"; this.icon = icon; e = true }
        classify(b)
        resolve(b, false)
        b.rk = fightRanks?.get(src + 1) ?: 0
        dpadFightBtns[src] = b
        return b
    }

    /**
     * THE COMPANION'S COMMANDS (Track C, after test17: "The button was not there"): HomeFightFace.cmdKey(set, pos) -> the command's icon.
     * A command is the router's overlay, so the game's own slot under it is empty; it is drawn over that slot on the trigger layers
     * (none / LT / RT / LT+RT = sets 1..4), in and out of fights.
     */
    var commands: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; cmdBtns.fill(null); invalidate() } }
    private val cmdBtns = arrayOfNulls<Btn>(32)
    /** q9 ([HomeFightFace.commandSpells]): a spell radial's command place -> the spell it wears (the button's [Btn.id]: its state by
     *  spell id, its cooldown, its rank badge) */
    var commandSpells: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; cmdBtns.fill(null); invalidate() } }

    /**
     * PadMap m188 SHOW WHAT'S ON TOP (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button"; the user's pick
     * "Mark a slot on Home and in the Controller room when an In combat spell or our command sits over a macro"): the cells
     * ([HomeFightFace.cmdKey] = layer * 8 + position) where one of our overlays sits over the player's own macro
     * ([PadMapModel.overMacroKeys]); each wears [UiKit.overMark] in its lower-left corner, in and out of fights
     */
    var overMacro: Set<Int>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** m188 review: [b] stands for the game's slot (its own button, or one of our overlays on it) - not Party mode's strip (it takes
     *  every press while it routes), the DS WoW toolbar's room bar or its page arrows (those presses open rooms) */
    private fun overSlotDrawn(b: Btn?): Boolean =
        !partyStrip && (b == null || (roomBtns.none { it === b } && barBtns.none { it === b }))

    /** [HomeFightFace.trigFights]: in a fight, the trigger sets' In-combat spells by [HomeFightFace.cmdKey] -> (icon, spell id) */
    var trigFights: Map<Int, Pair<Int, Int>>? = null
        set(v) { if (field != v) { field = v; trigBtns.fill(null); invalidate() } }
    private val trigBtns = arrayOfNulls<Btn>(32)

    private fun trigFightOverride(li: Int, src: Int): Btn? {
        if (li !in 1 until STATE_LAYERS) return null
        val at = li * 8 + src
        val icon = trigFights?.get(at)?.first?.takeIf { it > 0 } ?: return null
        val cached = trigBtns[at]
        if (cached != null && cached.icon == icon) { if (cached.shader == null) resolve(cached, src >= 4); cached.rk = trigRanks?.get(at) ?: 0; return cached }
        val b = Btn().apply { p = src + 1; k = "spell"; this.icon = icon; e = true }
        classify(b)
        resolve(b, src >= 4)
        b.rk = trigRanks?.get(at) ?: 0
        trigBtns[at] = b
        return b
    }

    private fun isTrigFight(fb: Btn?) = fb != null && trigBtns.any { it === fb }

    private fun commandOverride(li: Int, src: Int): Btn? {
        if (li !in 0 until STATE_LAYERS) return null
        val at = li * 8 + src
        val icon = commands?.get(at)?.takeIf { it > 0 || it == HOME_SWIRL || it in KIT_CMDS } ?: return null
        val cached = cmdBtns[at]
        // m170: push to talk / the Polestar menu draw their kit pictures (PadMapModel.kitArt), as the band's toolbar pictures do
        KIT_CMDS[icon]?.let { art ->
            return cached?.takeIf { it.kit == art } ?: Btn().apply { p = src + 1; k = "command"; e = true; kit = art }.also { cmdBtns[at] = it }
        }
        if (icon == HOME_SWIRL) {                                          // p35: the Home Bar command, the bar Home button's own face
            return cached?.takeIf { it.kit == "home_stone_rough" } ?: Btn().apply { p = src + 1; k = "command"; e = true; kit = "home_stone_rough"; kitCut = true; kitScale = 0.95f }
                .also { cmdBtns[at] = it }
        }
        val sid = commandSpells?.get(at) ?: 0                              // q9: a spell radial's shown spell
        if (cached != null && cached.icon == icon && cached.id == sid) { if (cached.shader == null) resolve(cached, src >= 4); return cached }
        val b = Btn().apply { p = src + 1; k = "command"; this.icon = icon; e = true; id = sid }
        classify(b)
        resolve(b, src >= 4)
        cmdBtns[at] = b
        return b
    }

    /**
     * b-combat-bar-states (the user on 1.0.8-test2: "The combat bars are not showing when an ability does not have enough mana, or if it
     * was selected for casting like the normal bars do"): base-set GAME position 1..8 -> the spell id of the In-combat spell drawn there
     * (X / Y / A's fight spells, the D-pad's overlay ones; HomeFightFace.ids), and their state by spell id from the add-on (hudS.fs).
     * A fight override is drawn with that state - not enough mana blue, unusable dark, out of range red, selected for casting checked -
     * as the game's own buttons are.
     */
    var fightIds: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** #471: base-set game position 1..8 -> the SPELL id of the fight picture there (HomeFightFace.rankIds), for its rank badge */
    var fightRanks: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** #471: [trigFights]' buttons ([HomeFightFace.cmdKey]) -> the SPELL id there (HomeFightFace.trigRankIds) */
    var trigRanks: Map<Int, Int>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fightStates = HashMap<Int, St>()
    /** when [fightStates] was last read (the band's clock) */
    private var fightStatesAt = Long.MIN_VALUE
    private val fightCt = HashMap<Int, Int>()
    private fun fightStateOf(fb: Btn?, src: Int): St? {
        if (fb != null && isRadialCmd(fb)) return fightStates[fb.id]             // q9: a spell radial's command: its shown spell's
        // the 1667 review: the face wearing the In melee spell takes THAT spell's state by its id (hudS.fs lists the In melee spells:
        // PadMap's padMapFightSpells, m240), as a hold's badge does - it was drawn with none (never tinted), and never the press's
        if (fb != null && fb.swapped) return fb.id.takeIf { it > 0 }?.let { fightStates[it] }
        if (fb == null || fb.k != "spell") return null
        val ti = trigBtns.indexOfFirst { it === fb }
        if (ti >= 0) return trigFights?.get(ti)?.second?.takeIf { it > 0 }?.let { fightStates[it] }
        if (fb !== fightBtns.getOrNull(src) && fb !== dpadFightBtns.getOrNull(src)) return null
        val id = fightIds?.get(src + 1) ?: return null
        return fightStates[id]
    }

    /**
     * 1.0.10-test2 (the user, a druid: "my Wrath ability on my Y button never shows when it's too low mana to cast"): ONE WCLOG line per
     * change of where X / Y / A (game positions 5 / 6 / 8) take their state from - the fight spell's by id (hudS.fs) or the game's slot -
     * and whether that state says usable / not enough mana; "none" = drawn with no state (never tinted)
     */
    private var faceStateSaid = ""
    private fun faceStateLog() {
        val h = hud ?: return
        val words = listOf(5 to "X", 6 to "Y", 8 to "A").joinToString(" ") { (pos, name) ->
            val src = pos - 1
            val fightPic = fightFaceOn && (fightFace?.get(pos) ?: 0) > 0
            if (fightPic) {
                val id = fightIds?.get(pos)
                val st = id?.let { fightStates[it] }
                "$name=fight:${id ?: "?"}:" + (st?.let { "u${it.u}m${it.m}" } ?: "none")
            } else {
                val b = h.layers.getOrNull(N)?.getOrNull(src)
                val st = if (hasState) state[N][h.indexOfPos[N][src]] else null
                "$name=slot:${b?.k ?: "?"}${b?.id?.takeIf { it != 0 }?.let { ":$it" } ?: ""}:" + (st?.let { "u${it.u}m${it.m}" } ?: "none")
            }
        }
        if (words == faceStateSaid) return
        faceStateSaid = words
        android.util.Log.i("WCLOG", "bar states: $words")
    }

    /**
     * m59 FISHING ON X (the user: "When the fishing pole is equipped I want to change X from the auto attack / interact to be fishing /
     * interact"): the player's Fishing spell ([fishIcon], [fishName]; the host's, from the padmap) on the base layer's X (game position 5)
     * while a pole is in the main hand. While Fishing channels (the bobber is out) X is the game's Interact again, and so is its picture
     */
    var fishIcon = 0
        set(v) { if (field != v) { field = v; fishBtn = null; invalidate() } }
    var fishName: String? = null
    private var fishBtn: Btn? = null
    /** m61 Smart Y: the bag's food / drink a bare Y uses now, on the base layer's Y (game position 6); 0 = the game's own Y */
    var smartYIcon = 0
        set(v) { if (field != v) { field = v; smartYBtn = null; invalidate() } }
    private var smartYBtn: Btn? = null

    private fun fishOverride(li: Int, src: Int): Btn? {
        if (li == N && src == 5 && smartYIcon > 0) {
            smartYBtn?.let { if (it.shader == null) resolve(it, true); return it }
            val b = Btn().apply { p = 6; k = "item"; icon = smartYIcon; e = true }
            classify(b)
            resolve(b, true)
            smartYBtn = b
            return b
        }
        if (li != N || src != 4 || fishIcon <= 0) return null
        if (castChannel && !castStartMs.isNaN() && fishName != null && castName == fishName) return null      // the bobber is out: Interact
        fishBtn?.let { if (it.shader == null) resolve(it, true); return it }
        val b = Btn().apply { p = 5; k = "spell"; icon = fishIcon; e = true }
        classify(b)
        resolve(b, true)
        fishBtn = b
        return b
    }

    /** the fight spell drawn over base-layer face slot [src] (0-based), or null to draw the game's own button */
    private fun fightOverride(li: Int, src: Int): Btn? {
        if (!fightFaceOn || li != N || src < 4) return null                  // m232: B (src 6) too, while its binding is live
        val icon = fightFace?.get(src + 1) ?: return null
        if (icon <= 0) return null
        val cached = fightBtns[src]
        if (cached != null && cached.icon == icon) { if (cached.shader == null) resolve(cached, true); cached.rk = fightRanks?.get(src + 1) ?: 0; return cached }
        val b = Btn().apply { p = src + 1; k = "spell"; this.icon = icon; e = true; holdBack = src == 6 }
        classify(b)
        resolve(b, true)
        b.rk = fightRanks?.get(src + 1) ?: 0
        fightBtns[src] = b
        return b
    }

    /**
     * Painted right after the ink ground and BEFORE every piece (Home's red combat glow: "behind everything",
     * user 2026-09-29). The host draws whatever it likes into (0, 0, w, h); null = nothing. Set it to a new
     * lambda (or null) to repaint.
     */
    var groundPainter: ((c: Canvas, w: Int, h: Int) -> Unit)? = null
        set(v) { field = v; invalidate() }

    private var legacy: Array<Btn> = emptyArray()
    private var legacyState: Array<St> = emptyArray()

    private var lastRxMs = 0L           // elapsedRealtime of the last hud / hudS / legacy doc
    private var layoutAtMs = 0L

    // ---- cooldown memory, per (state layer, position): app-clock seconds
    private val exStart = DoubleArray(STATE_LAYERS * 8) { Double.NaN }
    private val exDur = DoubleArray(STATE_LAYERS * 8) { Double.NaN }
    private val estStart = DoubleArray(STATE_LAYERS * 8) { Double.NaN }
    private val estDur = DoubleArray(STATE_LAYERS * 8) { Double.NaN }
    private val prevCd = IntArray(STATE_LAYERS * 8) { -1 }
    private val lastDu = HashMap<Int, Double>()        // spell id (items: -id) -> last plain duration

    // ---- game clock -> app clock: app = game + clockOff (min over receipts = least latency)
    private var clockOff = Double.NaN
    private var clockHighStreak = 0

    // ---- controller (PadInput) and layer
    private var padLt = false; private var padRt = false
    /** p-grow-glitch: ZL or ZR held now (this view's own controller reader): a B then is a layer's ability, not "shrink" */
    fun triggerHeld(): Boolean = padLt || padRt
    private var padLb = false; private var padRb = false
    private var padOk = true
    private var layer = N
    private var focusAtMs = -10_000L
    /** D-pad + face buttons held, as PadInput slot bits (bit n = drawn position n) */
    private var held = 0
    /** elapsedRealtime of each position's last physical press (drives the press flash) */
    private val pressAtMs = LongArray(8) { -10_000L }

    // ---- touch (pressed look only; nothing is injected in v1)
    private var pressedPos = -1
    private var pressedUntilMs = 0L

    // ---- room visibility (drives the controller reader only)
    private var roomVisible = false
    private var winVisible = false
    private val visCheck = Runnable { checkVisible() }

    // ---- settings
    private var preset = CastSettings.ButtonLayout.NINTENDO
    private var estimate = false
    private var nameLb = "L"; private var nameRb = "R"
    private var nameLt = "ZL"; private var nameRt = "ZR"
    private val layerLabel = arrayOf("Base", "ZL", "ZR", "ZL+ZR", "Friendly", "Enemy", "Shortcuts")
    private var faceLetters = NINTENDO_LETTERS
    /** f-abxy-split: the action (0 X, 1 Y, 2 B, 3 A) drawn at face position 0 left / 1 top / 2 right / 3 bottom */
    private val faceAct = intArrayOf(1, 0, 3, 2)
    /** which Blizzard position each drawn slot shows: identity, or the Nintendo face swap */
    private var srcOf = IDENTITY

    private val ready: Boolean
    private val pad: PadInput
    private val settingsListener: () -> Unit = { refreshSettings() }

    // =================================================================== geometry (px)

    /**
     * How the bar is arranged. FULL = the Cast room (today). ROW / TAKEOVER = the Home page's bars band
     * (wow-companion-design/home/SPEC.md part 5): ROW at rest (LB, 4 D-pad, 4 face, RB in one line, display
     * only), TAKEOVER in combat (the diamonds at the room's size, LB / RB in the top corners, no LT / RT: user
     * ruling). In both band layouts the slots are placed by the spec's pixel tables; while Home animates the
     * view's rect between the two, every slot is interpolated by the view's HEIGHT (112 px ROW .. 354 px
     * TAKEOVER), so the unfold is Home's rect animation and nothing is rebuilt per frame.
     */
    /** DIAMONDS: the TAKEOVER arrangement scaled UNIFORMLY to the view (fits height and width, centred), for
     *  any size: small diamonds in Home's top band at rest, a bit bigger in combat (user, 2026-09-29). */
    enum class Layout { FULL, ROW, TAKEOVER, DIAMONDS }
    var layout: Layout = Layout.FULL
        set(v) {
            if (v == field) return
            field = v
            if (width > 0 && height > 0) applyGeometry(width, height)
            invalidate()
            onCastState?.invoke()                       // feat/wk-itemcast: FULL draws no cast bar: the rooms' bar re-asks [ownCastBarShown]
        }

    private var k = 0f          // px per Blizzard UI unit
    private var ox = 0f         // bar origin
    private var oy = 0f
    private var margin = 0f

    private var maskSqTight: Bitmap? = null
    private var maskSqWide: Bitmap? = null
    private var maskCiTight: Bitmap? = null
    private var maskCiWide: Bitmap? = null

    // =================================================================== Blizzard art (null = vector)

    /** one piece of art and its opaque box in bitmap px (alpha >= [INK_ALPHA]), measured once */
    private class Art(val bmp: Bitmap) {
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        var inkL = 0f; var inkT = 0f; var inkR = w; var inkB = h
        init {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var b = -1
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
                if ((px[y * bmp.width + x] ushr 24) < INK_ALPHA) continue
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
            }
            if (r >= 0) { inkL = l.toFloat(); inkT = t.toFloat(); inkR = r + 1f; inkB = b + 1f }
        }
        val inkW get() = inkR - inkL
        val inkH get() = inkB - inkT
        /** the same tile with only its LETTER red (the user, 2026-11-08: "I also only wanted the letter part of the glyph to show red"):
         *  the glyph's symbol is the bright neutral (white / grey) ink; the gold ring, the dark disc and the shadow keep their colours */
        val letterRed: Art by lazy { Art(redLetter(bmp)) }
    }


    /** a button shape's rings and shadows (ActionBarButton.lua SetShapeToSquare / SetShapeToCircle) */
    private class FrameArt {
        var normal: Art? = null      // NormalTexture
        var pressed: Art? = null     // PushedTexture
        var disabled: Art? = null
        var selected: Art? = null    // CheckedTexture, 4 units beyond the button
        var hover: Art? = null       // HighlightTexture / SpellHighlightTexture
        var border: Art? = null      // Border (equipped: green 0.35)
        var focus: Art? = null       // *ShadowFocus, 13 units beyond the button
    }

    // main thread only; the decoding itself runs on ART_EXEC (see loadArt)
    private val artCache = HashMap<String, Art>()
    private val artMissing = HashSet<String>()      // no such file: not retried, like Icons.ui
    private val artLoading = HashSet<String>()      // handed to ART_EXEC, not back yet
    private var artWant: ArrayList<String>? = null  // set only while loadArt lists what is missing
    /** THEMES (2026-11-12): the art's metal is the theme's (UiKit.recolour, decoded on ART_EXEC); a change bumps the generation, so a
     *  decode started in the old theme is dropped when it comes back, and [themeArt] decodes everything again in the new one */
    private var artGen = 0
    private var artTheme: ThemeSpec = Theme.cur
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sq = FrameArt()
    private val ci = FrameArt()
    private var aFocusSection: Art? = null
    private var aRadBase: Art? = null; private var aRadBack: Art? = null; private var aRadNormal: Art? = null
    private var aRadSel: Art? = null; private var aRadHi: Art? = null
    // by drawn position 0..7 (D-pad L U R D, face L T R B), for the current preset
    private val aSlot = arrayOfNulls<Art>(8)
    private val aSlotP = arrayOfNulls<Art>(8)
    private val aGlyph = arrayOfNulls<Art>(8)
    private val aGlyphP = arrayOfNulls<Art>(8)
    private val aGlyphD = arrayOfNulls<Art>(8)      // Disabled: the slot's action is out of range
    private var aLb: Art? = null; private var aLbP: Art? = null
    private var aRb: Art? = null; private var aRbP: Art? = null
    private var aLt: Art? = null; private var aRt: Art? = null
    private var aL3: Art? = null; private var aR3: Art? = null
    private var aPlus: Art? = null
    private var aTrigL: Art? = null; private var aTrigR: Art? = null
    private var aTrigLGlow: Art? = null; private var aTrigRGlow: Art? = null
    private var aTrigBehind: Art? = null
    // the game's own cast bar (camelot c60 atlas, UI Art's SHEET_castbar): groove, gold flame, channel fill, spark,
    // the finish (full bar + its glow) and the interrupted bar
    private var aBarGroove: Art? = null; private var aBarFill: Art? = null; private var aBarChan: Art? = null
    private var aBarPip: Art? = null; private var aBarFull: Art? = null; private var aBarGlow: Art? = null
    private var aBarFail: Art? = null
    // f-cast-bar-art: the rest of the game's casting bar (castingbarframe.xml): its frame, the other fills, the pip's glow, the finish
    private var aBarFrame: Art? = null; private var aBarNi: Art? = null; private var aBarFullChan: Art? = null
    private var aBarGlowChan: Art? = null; private var aBarPipGlow: Art? = null
    private var aBarPipShadow: Art? = null; private var aBarGlowLine: Art? = null; private var aBarWisp: Art? = null
    private var aBarWispBase: Art? = null; private var aBarIntGlow: Art? = null
    private val aBarFlakes = arrayOfNulls<Art>(3)
    private val aBarSparkles = arrayOfNulls<Art>(2)
    private var aBadgeBgL: Art? = null; private var aBadgeBgR: Art? = null
    private var aBadgeHeldL: Art? = null; private var aBadgeHeldR: Art? = null
    private var aBadgeFr: Art? = null; private var aBadgeHo: Art? = null; private var aBadgeSc: Art? = null
    private val aPage = arrayOfNulls<Art>(9)       // page i: [i*3] selected, [+1] normal, [+2] disabled
    private var aPageSBg: Art? = null; private var aPageSFrame: Art? = null

    // =================================================================== paints (reused)

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val pIcon = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pArt = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pMask = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pFocusBg = Paint()
    private val pBadgeFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBadgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT
    }
    private val pLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); color = Theme.gold
    }
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val pGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER
    }
    private val pCount = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT; color = Color.WHITE
    }
    private val pCountEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT; color = Color.BLACK
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND
    }
    /** cooldown numbers ([CdNumbers]): the count's look, centred - white over a black edge */
    private val pCdn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; color = Color.WHITE
    }
    private val pCdnEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; color = Color.BLACK
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND
    }
    /** stale stream or inactive gamepad HUD: the whole bar goes grey */
    private val greyFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private val pGrey = Paint().apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        alpha = 150
    }

    // icon tints (Blizzard's vertex colours), with and without the 50% combat-cooldown dim; not usable: HoldArt.cfUnusable / cfUnusableDim
    // (issue 720: one grey on every bar)
    private val cfMana = LightingColorFilter(0x8080FF, 0)            // 0.5, 0.5, 1.0
    private val cfDim = LightingColorFilter(0x808080, 0)             // 0.5
    private val cfManaDim = LightingColorFilter(0x404080, 0)
    /** Border:SetVertexColor(0, 1, 0, 0.35) for an equipped item (alpha set on the paint) */
    private val cfEquipped = LightingColorFilter(0x00FF00, 0)
    /**
     * out of range with no Disabled glyph art loaded: the glyph goes red. An app stand-in; the HUD
     * itself switches the glyph to its Disabled art (drawn instead whenever it is on the device).
     */

    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private val shaderCache = HashMap<Int, BitmapShader>()   // fileID * 2 + circle

    // normalized vector art, built once (drawn with canvas translate + scale)
    private val pathArrow = Array(4) { Path() }
    private val pathPsTri = Path()
    private val pathJumpTri = Path()
    private val pathJumper = Path()
    private val pathHand = Path()
    private val pathSack = Path()
    private val pathStar = Path()
    private val pathBadgeL = Path()
    private val pathBadgeR = Path()
    private val pathPad = Path()

    /** the next timed frame (a sweep, a flash): an animation's frame for the lab's split (BottomFrames) */
    private val tick = Runnable { BottomFrames.ask("CastView"); invalidate() }
    private val staleTick = Runnable { invalidate() }
    private val iconRetry = Runnable { resolveIcons(); invalidate() }

    init {
        CastSettings.init(context)
        buildPaths()
        // a theme picked in Settings: the toolbar's metal follows (a weak hold: a CastView that is gone is never kept for this)
        val me = java.lang.ref.WeakReference(this)
        context.atHostEnd(Theme.onChange { me.get()?.let { v -> v.mainHandler.post { v.themeArt(); v.invalidate() } } })
        pad = PadInput(
            onPad = { lt, rt, lb, rb -> onPad(lt, rt, lb, rb) },
            onStatus = { ok, _ -> padOk = ok; invalidate() },
            onButtons = { mask -> onButtons(mask) },
            onStick = { sec -> if (sec != stickSector) { stickSector = sec; invalidate() } },
            // b-class-radial-stick: Home's class layer is another view: it is told too (it was redrawn only at the open / close)
            // f-class-wheel-sticks (the user 2026-11-16, pick: "Both sticks aim, no walking"): both sticks reach the class wheel
            onStickVector = { st, x, y -> classStick(st, x, y) },
        )
        ready = true
        refreshSettings()
    }

    // =================================================================== data in

    /** The hub's `actionbar` object. Merges hud / hudS / legacy slots; main thread. */
    fun update(actionbar: JSONObject?) {
        if (actionbar == null) return
        if (Looper.myLooper() != Looper.getMainLooper()) { post { update(actionbar) }; return }
        val now = SystemClock.elapsedRealtime()
        var fresh = false
        actionbar.optJSONObject("hud")?.let { parseHud(it, now); fresh = true }
        actionbar.optJSONObject("hudS")?.let { parseState(it); fresh = true }
        // the legacy keyboard slots only matter until the first layout; ignored after that
        if (hud == null) actionbar.optJSONArray("slots")?.let { parseLegacy(it); fresh = true }
        else if (legacy.isNotEmpty()) { legacy = emptyArray(); legacyState = emptyArray() }
        if (fresh) {
            lastRxMs = now
            beatKeptSaid = false
            removeCallbacks(staleTick)
            postDelayed(staleTick, STALE_MS + 50)
        }
        invalidate()
    }

    /**
     * b-face-away-grey (build 1587, the user: "when I stand there in combat and turn away it turns gray when I dont input anything"):
     * the add-on's in-fight heartbeat (Core.lua core2: `{"type":"beat"}` every 15 s instead of the full snapshot, which is owed until
     * the fight ends) says the stream is LIVE. In a fight the bar's state document goes out only when something on the bar changes; a
     * player standing still facing away (the swings fail with "You are facing the wrong way!": no PLAYER_SWING, no new swing in hudS,
     * no press, no GCD) changes nothing for 20 s and [STALE_MS] greyed the whole bar - both Wings and the band - as a dead stream.
     * A beat keeps it live for [CastStale.BEAT_LIVE_MS]; a stream that really stops (no beat either) still greys. Main thread.
     */
    fun beat() {
        if (Looper.myLooper() != Looper.getMainLooper()) { post { beat() }; return }
        val now = SystemClock.elapsedRealtime()
        // the probe for the next Thor read: once a stretch, the beat that kept a bar which would have greyed before (no bar document
        // for over STALE_MS) - our own clock only
        if (!beatKeptSaid && lastRxMs != 0L && now - lastRxMs > STALE_MS) {
            beatKeptSaid = true
            android.util.Log.i("WCLOG", "bar live: fight beat, no bar document ${now - lastRxMs} ms (was grey before 1588)")
        }
        val was = CastStale.stale(now, lastRxMs, lastBeatMs)
        lastBeatMs = now
        removeCallbacks(staleTick)
        postDelayed(staleTick, CastStale.BEAT_LIVE_MS + 50)
        if (was) invalidate()
    }
    private var lastBeatMs = 0L         // elapsedRealtime of the add-on's last in-fight beat (0 = none)
    private var beatKeptSaid = false

    private fun parseHud(o: JSONObject, now: Long) {
        val h = Hud()
        h.ok = jb(o.opt("ok"), false)
        h.page = ji(o.opt("page"), 1)
        o.optJSONArray("pages")?.let { a -> for (i in 0 until min(3, a.length())) h.pages[i] = jb(a.opt(i), false) }
        val hid = jbOrNull(o.opt("hidden"))
        h.hidden = hid == true
        h.hiddenKnown = hid != null
        o.optJSONObject("cv")?.let { cv -> h.swapT = jb(cv.opt("swapT"), false) }
        o.optJSONObject("L")?.let { l ->
            for (li in 0 until LAYERS) {
                val arr = l.optJSONArray(LAYER_KEYS[li]) ?: continue
                for (j in 0 until min(8, arr.length())) {
                    val bo = arr.optJSONObject(j) ?: continue
                    val b = parseBtn(bo, j + 1)
                    if (b.p !in 1..8) continue
                    h.layers[li][b.p - 1] = b
                    if (li < STATE_LAYERS) h.indexOfPos[li][b.p - 1] = j
                }
            }
        }
        o.optJSONObject("ov")?.let { ov -> for (li in 0 until STATE_LAYERS) h.ov[li] = str(ov.opt(LAYER_KEYS[li])) }
        o.optJSONObject("ca")?.let { ca -> h.caL = parseRadial(ca.optJSONObject("l")); h.caR = parseRadial(ca.optJSONObject("r"))
            h.caGf = if (ca.has("gf")) ca.optInt("gf", -1).takeIf { it >= 0 } else null }
        // f-class-radial: the game's stance / pet bar placement, read only (Settings > Home shows it)
        o.optJSONObject("bars")?.let { b -> GameBars.note(b.optJSONObject("st"), b.optJSONObject("ps")) }

        // a position whose action changed forgets its cooldown memory
        val old = hud
        for (li in 0 until STATE_LAYERS) for (pos in 0 until 8) {
            val nb = h.layers[li][pos]
            if (nb == null || !nb.same(old?.layers?.get(li)?.get(pos))) clearMemory(li * 8 + pos)
        }
        val swapWas = old?.swapT
        hud = h
        if (swapWas != h.swapT) onSwapTargets?.invoke(h.swapT)
        layoutAtMs = now
        applyLive()                 // the layout carries the live buttons bare; re-dress them
        resolveIcons()
        setLayer(computeLayer())
    }

    /**
     * hudS.F: the live look of the scripted buttons that follow the target / soft target / auras
     * (n5 Interact, n6 Inspect, fr6/ho6 marker, fr7/ho7 assist, sc6 buffs), keyed "<layer><p>" =
     * {e: 0|1, i?: icon}. The addon keeps them OUT of the layout so a tab-target costs a small state
     * doc instead of a full snapshot; the layout sends them as fixed, enabled and icon-less.
     */
    private var liveF: JSONObject? = null

    private fun applyLive() {
        val h = hud ?: return
        val f = liveF ?: return
        val keys = f.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val cut = key.indexOfFirst { it.isDigit() }
            if (cut <= 0) continue
            val li = LAYER_KEYS.indexOf(key.substring(0, cut))
            val p = key.substring(cut).toIntOrNull() ?: continue
            if (li < 0 || p !in 1..8) continue
            val b = h.layers[li][p - 1] ?: continue
            val o = f.optJSONObject(key) ?: continue
            b.e = ji(o.opt("e"), 1) == 1
            if (o.has("i")) {
                var icon = 0; var art: String? = null
                when (val i = o.opt("i")) {
                    is Number -> icon = i.toInt()
                    is String -> if (i.startsWith("atlas:") || i.startsWith("tex:")) art = i else icon = i.toIntOrNull() ?: 0
                }
                if (icon != b.icon || art != b.art) {
                    b.icon = icon; b.art = art; b.bmp = null; b.shader = null
                }
            }
            classify(b)
        }
    }

    private fun parseRadial(o: JSONObject?): Radial? {
        val arr = o?.optJSONArray("e") ?: return null
        val r = Radial()
        for (j in 0 until min(8, arr.length())) {
            val e = arr.optJSONObject(j) ?: continue
            val i = (ji(e.opt("p"), j + 1) - 1).takeIf { it in 0..7 } ?: continue      // an older add-on: in order
            r.has[i] = true
            r.names[i] = str(e.opt("n")) ?: ""
            r.icons[i] = when (val ic = e.opt("i")) { is Number -> ic.toInt(); else -> 0 }
            r.ids[i] = if (str(e.opt("k")) == "spell") ji(e.opt("id"), 0) else 0
            // a pet command whose mode is on, or a pet spell that casts itself: lit (the chord's icon, ClassChord.iconOf)
            r.lit[i] = ji(e.opt("act"), 0) == 1 || ji(e.opt("auto"), 0) == 1
            r.cell[i] = ji(e.opt("c"), -1).takeIf { it in 0..39 }
            r.auto[i] = ji(e.opt("ac"), -1).takeIf { it in 0..39 }
            // pa1: the mode's gold ring (UI Art) for a command; a pet spell's autocast in the game's own look
            val pet = str(e.opt("k")) == "petspell"
            r.act[i] = ji(e.opt("act"), 0) == 1
            r.autoOn[i] = pet && ji(e.opt("auto"), 0) == 1
            r.autoA[i] = pet && (ji(e.opt("aa"), 0) == 1 || r.autoOn[i])
            r.slot[i] = ji(e.opt("slot"), 0)
        }
        r.keys = ClassPetKeys.spots(r.has, r.autoA)
        r.at = SystemClock.uptimeMillis()
        return r
    }

    private fun parseBtn(o: JSONObject, defP: Int): Btn {
        val b = Btn()
        b.p = ji(o.opt("p"), defP)
        b.s = ji(o.opt("s"), 0)
        b.k = str(o.opt("k")) ?: ""
        b.id = ji(o.opt("id"), 0)
        when (val i = o.opt("i")) {
            is Number -> b.icon = i.toInt()
            is String -> if (i.startsWith("atlas:") || i.startsWith("tex:")) b.art = i else b.icon = i.toIntOrNull() ?: 0
        }
        b.fx = str(o.opt("fx"))
        b.ct = ji(o.opt("ct"), -1)
        b.c = ji(o.opt("c"), -1)
        b.e = jb(o.opt("e"), true)
        // the companion's own D-pad commands (Spellbook places "DS Bar Left / Open / Right" in EMPTY LT+RT slots,
        // user pick 2026-10-02): marked so the player sees which buttons drive the bottom screen
        b.ds = b.k == "macro" && (str(o.opt("n")) ?: "").startsWith(DS_MACRO_PREFIX)
        classify(b)
        return b
    }

    /**
     * The bar Home button's swirl WITHOUT its stone (user 10-06: "remove the stone circle from the swirl but keep it looking just
     * like it does now"): the same picture, with every pixel's alpha keyed on how blue OR how bright it is, so the dark stone
     * goes and the painted swirl, its glow and its rotation stay exactly as on the bar. Made once per picture, then cached.
     */
    private fun swirlCut(name: String): Bitmap? {
        swirlCache[name]?.let { return it }
        val src = UiKit.tex(name) ?: return null
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            val blue = ((bl - max(r, g) - 8) * 5).coerceIn(0, 255)
            val lum = (((r * 30 + g * 59 + bl * 11) / 100 - 70) * 4).coerceIn(0, 255)
            val na = max(blue, lum) * a / 255
            px[i] = (na shl 24) or (p and 0xFFFFFF)
        }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        swirlCache[name] = out
        return out
    }
    private val swirlCache = HashMap<String, Bitmap>()
    init { context.atHostEnd(MemWatch.source("cast") { swirlCache.values.sumOf { it.byteCount.toLong() } + iconReady.values.sumOf { it.byteCount.toLong() } }) }

    /** the companion mark on a "DS Bar" slot: a dark gold-rimmed disc with two small stacked screens in it */
    /** p75: the melee / range swap's mark (the Controller room's badge, small): a dark disc, a gold dashed reach ring, the foe's red dot */
    private val swapDash = android.graphics.DashPathEffect(floatArrayOf(3f, 2.4f), 0f)
    private fun drawSwapMark(c: Canvas, cx: Float, cy: Float, r: Float) {
        pFill.color = Color.argb(230, 20, 16, 10)
        c.drawCircle(cx, cy, r, pFill)
        pStroke.color = Theme.gold; pStroke.strokeWidth = max(1f, r * 0.14f)
        pStroke.pathEffect = swapDash
        c.drawCircle(cx, cy, r * 0.7f, pStroke)
        pStroke.pathEffect = null
        pFill.color = Color.rgb(200, 50, 36)
        c.drawCircle(cx + r * 0.16f, cy - r * 0.1f, r * 0.24f, pFill)
    }
    private fun drawDsMark(c: Canvas, cx: Float, cy: Float, r: Float) {
        pFill.color = Color.argb(230, 20, 16, 10)
        c.drawCircle(cx, cy, r, pFill)
        pStroke.color = Theme.gold; pStroke.strokeWidth = max(1f, r * 0.14f)
        c.drawCircle(cx, cy, r, pStroke)
        // two screens, top and bottom (the Thor), the lower one filled: "this drives the bottom screen"
        val w = r * 1.0f; val h = r * 0.42f; val g = r * 0.12f
        pStroke.strokeWidth = max(1f, r * 0.11f)
        rect.set(cx - w / 2f, cy - g / 2f - h, cx + w / 2f, cy - g / 2f)
        c.drawRect(rect, pStroke)
        pFill.color = Theme.gold
        rect.set(cx - w / 2f, cy + g / 2f, cx + w / 2f, cy + g / 2f + h)
        c.drawRect(rect, pFill)
    }

    /** pick the vector stand-in for a button whose art is an atlas / path we cannot load */
    private fun classify(b: Btn) {
        val a = b.art?.lowercase() ?: ""
        b.unable = a.contains("unable")
        b.special = when (b.fx) {
            "inspect" -> SP_INSPECT
            "back" -> SP_BACK
            "jump" -> SP_JUMP
            "interact" -> if (a.contains("loot")) SP_LOOT else SP_HAND
            else -> when {
                a.isEmpty() -> SP_NONE
                a.contains("hostile") -> SP_RETICLE_HOSTILE
                a.contains("friendly") -> SP_RETICLE_FRIENDLY
                a.contains("shortcut") -> SP_SHORTCUTS
                a.contains("raidtarget") || a.contains("marker") -> SP_STAR
                a.contains("quest") -> SP_BANG
                a.contains("left") -> SP_ARROW_L
                a.contains("right") -> SP_ARROW_R
                a.contains("down") -> SP_ARROW_D
                a.contains("-up") || a.contains("_up") || a.contains("arrowup") -> SP_ARROW_U
                a.contains("loot") -> SP_LOOT
                a.contains("jump") -> SP_JUMP
                a.contains("exit") -> SP_BACK
                a.contains("inspect") -> SP_INSPECT
                else -> SP_DOT
            }
        }
    }

    private fun parseState(o: JSONObject) {
        val g = jd(o.opt("g"))
        noteGameClock(g)
        // b-combat-bar-states: the In-combat spells' state by spell id (hudS.fs; absent = none known)
        fightStates.clear()
        fightStatesAt = HoldCast.bandClock()                            // round 1533: when (the takeover reads its hold spell's chk)
        o.optJSONArray("fs")?.let { arr ->
            for (j in 0 until arr.length()) {
                val so = arr.optJSONObject(j) ?: continue
                val id = ji(so.opt("i"), 0).takeIf { it > 0 } ?: continue
                fightStates[id] = St().apply { u = ji(so.opt("u"), 1); m = ji(so.opt("m"), 0); r = ji(so.opt("r"), -1); chk = ji(so.opt("chk"), 0) }
                fightCt[id] = ji(so.opt("ct"), -1)
            }
        }
        // cb18: the tap-to-cast bar's slots wear the same states (the add-on puts the bar's spells in fs: WC.castBarStateSpells)
        CastStripModel.States.put(fightStates.mapValues { (_, s) -> CastStripModel.State(s.u, s.m, s.r) })
        autoAttack = jb(o.opt("aa"), false)
        val sw = o.optJSONObject("sw")
        val ss = if (sw != null) toApp(jd(sw.opt("s"))) else Double.NaN
        if (sw == null || ss.isNaN()) { swingKind = -1; swingStartMs = Double.NaN }
        else {
            val ns = ss * 1000.0
            // a NEW swing while the last one had filled: the restart flash (grey)
            if (!swingStartMs.isNaN() && ns > swingStartMs + 1.0) flash(FLASH_SWING)
            swingKind = ji(sw.opt("k"), 0); swingStartMs = ns; swingDurMs = jd(sw.opt("d")) * 1000.0
        }
        // sw-dual: the off hand's own swing (absent = one hand: one line, as before)
        val so = o.optJSONObject("so")
        val os = if (so != null) toApp(jd(so.opt("s"))) else Double.NaN
        if (so == null || os.isNaN()) offStartMs = Double.NaN
        else {
            val ns = os * 1000.0
            if (!offStartMs.isNaN() && ns > offStartMs + 1.0) offFlashAt = SystemClock.elapsedRealtime()
            offStartMs = ns; offDurMs = jd(so.opt("d")) * 1000.0
        }
        // the cast bar (hudS.cs while a cast / channel runs; hudS.ce = how it ended, 2 s)
        val wasStart = castStartMs; val wasEnd = castEndMs; val wasFlash = flashAtMs
        val cs = o.optJSONObject("cs")
        val cs0 = if (cs != null) toApp(jd(cs.opt("s"))) else Double.NaN
        val cs1 = if (cs != null) toApp(jd(cs.opt("e"))) else Double.NaN
        if (cs == null || cs0.isNaN() || cs1.isNaN()) { castStartMs = Double.NaN }
        else {
            castChannel = str(cs.opt("k")) == "h"; castStartMs = cs0 * 1000.0; castEndMs = cs1 * 1000.0
            castNi = ji(cs.opt("n"), 0) == 1
            castName = str(cs.opt("nm"))
            castSpellId = ji(cs.opt("id"), 0); castIcon = ji(cs.opt("i"), 0)
            // b-cast-bar-late: the game's start lands; the predicted bar (if any) hands over; press -> real start, logged once
            val pressAt = predPressAt
            if (pressAt > 0L) {
                val now = SystemClock.elapsedRealtime()
                runCatching { DiagLog.event("cast", "bar: press -> real start ${now - pressAt} ms (${if (predOn) "predicted at the press" else "no prediction"})") }
                predPressAt = 0L
            }
            predOn = false
        }
        o.optJSONObject("ce")?.let { ce ->
            val t = jd(ce.opt("t"))
            if (!t.isNaN() && t != castEndSeen) {
                castEndSeen = t
                val at = toApp(t)
                val age = if (at.isNaN()) 0.0 else SystemClock.elapsedRealtime() - at * 1000.0
                finishChannel = ji(ce.opt("h"), 0) == 1
                if (age < 800.0) flash(if (ji(ce.opt("x"), 1) == 1) FLASH_CAST else FLASH_FAIL)
            }
            castStartMs = Double.NaN
        }
        // feat/wk-itemcast: a cast that began, moved, ended or flashed redraws the rooms' bar (its cast band, [drawRoomCast])
        if (wasStart.compareTo(castStartMs) != 0 || wasEnd.compareTo(castEndMs) != 0 || wasFlash != flashAtMs) { onCastState?.invoke(); onInfoShrink?.invoke() }
        onLine?.invoke()                                                     // the fight strip: the swing / cast as this document says
        val bu = ji(o.opt("bu"), 1) != 0
        if (bu != barsUsable) { barsUsable = bu; setLayer(computeLayer()) }
        liveF = o.optJSONObject("F")
        if (hud != null) { applyLive(); resolveIcons() }
        // b-bar-gcd (the user, 2026-11-10: the GCD on every button): the running GCD, one start / length for every flagged slot
        val gdo = o.optJSONObject("gd")
        if (gdo != null) {
            val gs = toApp(jd(gdo.opt("s"))); val gdu = jd(gdo.opt("d"))
            if (!gs.isNaN() && !gdu.isNaN() && gdu > 0.0) { gcdStartS = gs; gcdDurS = gdu }
        }
        val l = o.optJSONObject("L")
        val h = hud
        for (li in 0 until STATE_LAYERS) {
            val arr = l?.optJSONArray(LAYER_KEYS[li])
            for (j in 0 until 8) {
                val st = state[li][j]
                st.reset()
                val so = arr?.optJSONObject(j) ?: continue
                st.u = ji(so.opt("u"), 1)
                st.m = ji(so.opt("m"), 0)
                st.r = ji(so.opt("r"), -1)
                st.cd = ji(so.opt("cd"), 0)
                st.g = ji(so.opt("g"), 0)
                st.st = jd(so.opt("st"))
                st.du = jd(so.opt("du"))
                st.ch = ji(so.opt("ch"), -1)
                st.cnt = ji(so.opt("cnt"), -1)
                st.gl = ji(so.opt("gl"), 0)
                st.chk = ji(so.opt("chk"), 0)
                st.eq = ji(so.opt("eq"), 0)
            }
            // cooldown memory, walked by POSITION so it lines up with the layout
            for (pos in 0 until 8) {
                val j = h?.indexOfPos?.get(li)?.get(pos) ?: pos
                val st = state[li][j]
                val b = h?.layers?.get(li)?.get(pos)
                st.countText = countText(st, b)
                val key = li * 8 + pos
                if (st.cd == 1) {
                    if (!st.st.isNaN() && !st.du.isNaN() && st.du > 0.0) {
                        // plain timing: the real sweep, exact
                        exStart[key] = toApp(st.st); exDur[key] = st.du
                        estStart[key] = Double.NaN
                        if (b != null && b.id != 0) lastDu[durKey(b)] = st.du
                    } else if (prevCd[key] == 0 && !g.isNaN()) {
                        // the timing is secret: remember when it started (for the optional estimate)
                        estStart[key] = toApp(g)
                        estDur[key] = if (b != null && b.id != 0) lastDu[durKey(b)] ?: Double.NaN else Double.NaN
                    }
                } else {
                    exStart[key] = Double.NaN; estStart[key] = Double.NaN
                }
                prevCd[key] = st.cd
            }
        }
        faceStateLog()
        hasState = true
    }

    private fun countText(st: St, b: Btn?): String? = when {
        st.cnt >= 0 -> if (st.cnt > 9999) "*" else st.cnt.toString()
        st.ch >= 0 && (b == null || b.k != "item") -> st.ch.toString()
        else -> null
    }

    private fun durKey(b: Btn) = if (b.k == "item") -b.id else b.id

    private fun clearMemory(key: Int) {
        exStart[key] = Double.NaN; exDur[key] = Double.NaN
        estStart[key] = Double.NaN; estDur[key] = Double.NaN
        prevCd[key] = -1
    }

    /** the pre-HUD addon's keyboard slots 1-12, shown only until the first `hud` arrives */
    private fun parseLegacy(a: JSONArray) {
        val bs = ArrayList<Btn>(); val ss = ArrayList<St>()
        for (i in 0 until min(12, a.length())) {
            val o = a.optJSONObject(i) ?: continue
            val b = Btn()
            b.p = 1
            b.k = str(o.opt("kind")) ?: "spell"
            b.id = ji(o.opt("id"), 0)
            b.icon = ji(o.opt("icon"), 0)
            b.key = str(o.opt("key"))
            bs.add(b)
            ss.add(St().apply { u = if (jb(o.opt("usable"), true)) 1 else 0 })
        }
        legacy = bs.toTypedArray(); legacyState = ss.toTypedArray()
        resolveIcons()
    }

    /** game time -> app time; min(app - game) over receipts is the offset with the least latency */
    private fun noteGameClock(g: Double) {
        if (g.isNaN()) return
        val off = SystemClock.elapsedRealtime() / 1000.0 - g
        when {
            clockOff.isNaN() || off < clockOff -> { clockOff = off; clockHighStreak = 0 }
            off - clockOff > CLOCK_REBASE_S -> {
                // several late-looking docs in a row: the game clock itself restarted
                if (++clockHighStreak >= 3) { clockOff = off; clockHighStreak = 0 }
            }
            else -> clockHighStreak = 0
        }
    }

    private fun toApp(gameT: Double) = if (clockOff.isNaN()) Double.NaN else gameT + clockOff

    /** fetch bitmaps and build masked-icon shaders (never in onDraw) */
    private fun resolveIcons() {
        removeCallbacks(iconRetry)
        var missing = false
        val h = hud
        if (h != null) {
            for (li in 0 until LAYERS) for (pos in 0 until 8) {
                val b = h.layers[li][pos] ?: continue
                if (!resolve(b, pos >= 4)) missing = true
            }
        }
        for (b in legacy) if (!resolve(b, false)) missing = true
        // the pack may not be on the device yet: Icons retries it itself, we re-ask
        if (missing && !Icons.ready()) postDelayed(iconRetry, 5000)
        if (!Icons.ready()) iconAbsent.clear()
    }

    /** the pack was rebuilt since the icons were last asked for: what it lacked then may be in it now (D's test18 proof) */
    private var iconGen = -1
    private fun iconGenCheck() {
        val g = Icons.generation
        if (g != iconGen) { iconGen = g; iconAbsent.clear() }
    }

    // ---- icons decoded off the UI thread (Icons.get is thread-safe: synchronized LruCache + pack, a duplicated buffer)
    // memory work #56 (D2, the user's yes 2026-11-19): never cleared before (3 - 10 MB and growing over a session); now the least recently
    // drawn go past the Thor's icon budget (LowMemCuts.iconsKept); one drawn again is asked of Icons again (its own LRU, or the pack)
    private val iconBudget = LowMemCuts.iconsKeptNow()
    private val iconReady = LowMemCuts.SizedLru<Int, Bitmap> { iconBudget }      // main thread
    private val iconAbsent = HashSet<Int>()             // main thread: the pack has no such icon (retried with the pack)
    private val iconWanted = LinkedHashSet<Int>()       // main thread: queued for the next batch
    private var iconBatchQueued = false

    private fun requestIcon(id: Int) {
        iconGenCheck()
        if (id in iconAbsent || !iconWanted.add(id) || iconBatchQueued) return
        iconBatchQueued = true
        mainHandler.post {                              // one batch per main-loop turn (not View.post: runs detached too)
            iconBatchQueued = false
            val ids = iconWanted.toIntArray(); iconWanted.clear()
            if (ids.isEmpty()) return@post
            ART_EXEC.execute {
                val got = arrayOfNulls<Bitmap>(ids.size)
                for (i in ids.indices) got[i] = try { Icons.get(ids[i]) } catch (_: Throwable) { null }
                mainHandler.post {
                    var any = false
                    for (i in ids.indices) {
                        val bmp = got[i]
                        if (bmp != null) { iconReady[ids[i]] = bmp; any = true }
                        else if (Icons.ready()) iconAbsent.add(ids[i])   // the pack is up and lacks it
                    }
                    if (any) { resolveIcons(); fightBtns.fill(null); roomBtns.fill(null); cmdBtns.fill(null); dpadFightBtns.fill(null); trigBtns.fill(null); invalidate() }
                }
            }
        }
    }

    /** false when the icon exists but could not be loaded yet */
    private fun resolve(b: Btn, circle: Boolean): Boolean {
        if (b.icon <= 0 || b.empty) return true
        if (b.bmp == null) {
            // NEVER decode on the UI thread (Map's ANR 2026-10-02: a replayed document backlog decoded every icon in
            // MainActivity.handleMessage). A decoded icon is taken from [iconReady]; a missing one is queued for
            // ART_EXEC and the view re-resolves when it lands. An icon the pack doesn't have stays missing.
            val got = iconReady[b.icon]
            if (got != null) b.bmp = got
            else { requestIcon(b.icon); return true }
        }
        val bmp = b.bmp ?: return false
        if (b.shader == null && k > 0f) {
            val ck = b.icon * 2 + if (circle) 1 else 0
            b.shader = shaderCache.getOrPut(ck) {
                BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                    // icon art carries a baked square bevel; action buttons sample only the inner
                    // 0.07..0.93 of it (the standard texcoord trim), then the square / circle mask
                    val iconPx = ((if (circle) 38f else 40f) - 6f) * k
                    val cropX = bmp.width * ICON_CROP
                    val cropY = bmp.height * ICON_CROP
                    shaderMatrix.setScale(iconPx / (bmp.width - 2f * cropX), iconPx / (bmp.height - 2f * cropY))
                    shaderMatrix.preTranslate(-cropX, -cropY)
                    it.setLocalMatrix(shaderMatrix)
                }
            }
        }
        return true
    }

    // =================================================================== controller -> layer

    /** 1.0.18: LB / RB held, for Home's LB party picture (LbPartyView). fix/lbrb-wheels: each one ALONE of the triggers and of an open
     *  class wheel (LB + LT / RB + RT are the class wheels' chords), so the picture can follow the game's friendly bumper either way */
    var onShoulders: ((lb: Boolean, rb: Boolean) -> Unit)? = null
    /** fix/lbrb-wheels (a tester: "LB ... is now target enemy for me"): the game swaps its target bumpers (GamepadSwapTargetModifiers,
     *  the hud document's cv.swapT, read only) - RB is the friendly one; before the first hud document, the lbmap document's word */
    fun swapTargets(): Boolean = hud?.swapT ?: (LbMap.swap == true)
    /** fix/lbrb-wheels: [swapTargets] changed with a hud document (the LB picture's bumper follows) */
    var onSwapTargets: ((swapped: Boolean) -> Unit)? = null
    /** 1.0.18: a second listener on the held buttons (the LB picture's press feedback) */
    var onButtonsAlso: ((held: Int) -> Unit)? = null

    /** feat/clock-extras-v2: ZL / ZR held changed (Home's clock band fades out while a trigger is held) */
    var onTriggers: ((lt: Boolean, rt: Boolean) -> Unit)? = null

    private fun onPad(lt: Boolean, rt: Boolean, lb: Boolean, rb: Boolean) {
        if (lt != padLt || rt != padRt || lb != padLb || rb != padRb) shoulderAt = SystemClock.elapsedRealtime()   // b-class-free-gap
        val trig = lt != padLt || rt != padRt
        padLt = lt; padRt = rt; padLb = lb; padRb = rb
        noteClassRadial()                                                 // f-class-radial: Home's mirror
        // 1.0.20 (the user: "the LB and class radial on L and L2 are conflicting and overlapping"): LB + a trigger is the class radial's
        // chord, so the LB picture shows for LB ALONE - never with LT / RT held or a class radial open
        onShoulders?.invoke(lb && !lt && !rt && !classOpen, rb && !lt && !rt && !classOpen)
        noteJoin(SystemClock.elapsedRealtime())
        setLayer(computeLayer())
        invalidate()
        if (trig) onTriggers?.invoke(lt, rt)
        onInfoShrink?.invoke()
    }

    /**
     * feat/home-info-block (the user, 2026-11-19: "these (block, battery gold and menu choices) need to fill out that space and shrink
     * when a cast bar pops up or L+R"): Home's centre info block is small now - a cast (its bar, its prediction or its finish) shows,
     * LB + RB are held (the shortcuts layer) or ZL + ZR are (their join in the middle). [onInfoShrink] = something here may have changed it.
     */
    fun infoShrink(now: Long = SystemClock.elapsedRealtime()): Boolean = castHoldLeft(now) > 0L || (padLb && padRb) || (padLt && padRt)
    var onInfoShrink: (() -> Unit)? = null

    /**
     * fix/badges-cast (the user on 1523, 2026-11-23: "The shift back also doesn't happen correctly when completing a cast"): how long from
     * [now] a cast keeps Home's info block small with nothing new said, ms (0 = no cast does): its bar (to its end + the bar's own 100 ms
     * tail, then [CastFx.END_WAIT_MS] for its end word), its prediction, its finish or interrupt - the name fades with the bar and is gone
     * exactly when that ends ([CastFx.FINISH_MS] / [CastFx.FAIL_MS]). None of these ends comes with an event, so Home looks again at this
     * very moment (its old 100 ms look-again was armed only from Home's own draw, which the cast bar's frames never run: the block stayed
     * small until something else redrew Home, then jumped back late). Covers [castShowing] whole.
     */
    fun castHoldLeft(now: Long = SystemClock.elapsedRealtime()): Long {
        var left = 0.0
        if (!castStartMs.isNaN()) left = maxOf(left, castEndMs + maxOf(100.0, CastFx.END_WAIT_MS.toDouble()) - now)
        if (predOn && predPressAt > 0L) left = maxOf(left, (predPressAt + CastPredict.CONFIRM_MS - now).toDouble())
        if (flashKind == FLASH_CAST || flashKind == FLASH_FAIL) {
            val fa = now - flashAtMs
            if (fa >= 0) left = maxOf(left, ((if (flashKind == FLASH_FAIL) CastFx.FAIL_MS else CastFx.FINISH_MS) - fa).toDouble())
        }
        return if (left > 0.0) kotlin.math.ceil(left).toLong() else 0L
    }

    /**
     * fix/badges-cast (the user on 1523: "The icons shift smaller when casting but still overlap with the cast text instead of shifting
     * up"): at rest the cast's name stands ON the bar in its TextBox plate, centred in the gap between the two button groups and at most
     * that gap wide ([drawCastLine]); this is that lane - for any name, short or long - down to the view's bottom (the bar under it), into
     * [out] in this view's px. false = no such plate here now (the fight's bar along the top edge, the fight strip carrying the line, the
     * full room, a gap too narrow for the plate: the name inside the bar's strip, which the clock's spot clears already).
     */
    fun restNameLane(out: RectF): Boolean {
        if (!bottomLine || lineAway || castTop || layout == Layout.FULL || width <= 0 || height <= 0) return false
        val s = width / FRAME_W
        if (!restGap(s)) return false
        val barTop = height - (CastBarPlace.GAP + CastBarPlace.BAR) * s
        out.set(gapL, barTop - 2f * s - CastBarPlace.PLATE_H * s, gapR, height.toFloat())
        return true
    }

    /** feat/clock-extras-v2: where Home's clock band goes (CastBarPlace.clockSpot) in this view's px; null = not the diamonds band */
    fun clockSpot(): FloatArray? =
        if (layout != Layout.DIAMONDS || width <= 0 || height <= 0) null
        else CastBarPlace.clockSpot(width.toFloat(), height.toFloat() - topPx(), stripH()).also { if (topPx() > 0f) for (i in 1 until it.size - 1 step 2) it[i] += topPx() }

    /**
     * Read-only listener on the SAME controller reader (for Home's B: one getevent, not two). Called on the
     * main thread with PadInput's slot mask (bit n = PadInput.SLOT_x held) on every change, only while this
     * view's reader runs (the view attached and shown). Nothing is sent to the game.
     */
    var onPadButtons: ((held: Int) -> Unit)? = null

    /** PadInput: the D-pad / face buttons held, bit n = drawn position n; main thread, on change */
    /** b-class-takeover: the right stick while the class wheel is open: the pointed slice follows; back in the middle = Tap + Release's
     *  cast; a wheel already closed lets the controller go once the stick is back. f-class-wheel-sticks (the user 2026-11-16: "I think
     *  that either stick should work those wheels."): EITHER stick ([ClassAim]: the one moved last aims; one held since before the open
     *  waits for the middle; a hand-over to the other stick casts nothing); the free waits for the right stick only (a held walk stick walks on) */
    private fun classStick(st: Int, x: Float, y: Float) {
        val ended = classAim.move(st, x, y)
        if (chordSide == ClassChord.NONE) {
            if (classHeld && classAim.freeOk()) { removeCallbacks(freeLater); freeLater.run() }
            return
        }
        invalidate(); onClassStick?.invoke()
        val p = pointedNow()
        if (p >= 0) { if (p != classLastPointed) classLine = null; classLastPointed = p; return }   // aiming elsewhere: its name again
        if (!ended) return
        val r = chordRadial()
        val was = classLastPointed; classLastPointed = -1
        if (was >= 0) classAct(classFlow.stickBack(::pickAOf, was), r)
    }

    private fun onButtons(mask: Int) {
        onPadButtons?.invoke(mask)
        onButtonsAlso?.invoke(mask)
        val down = mask and held.inv()
        // b-class-takeover: the presses while the class wheel is open are the wheel's (the guest keeps the eight buttons from the game)
        val wheel = chordSide != ClassChord.NONE
        if (wheel && down != 0) {
            val r = chordRadial()
            val keys = r?.keys ?: NO_KEYS
            val swap = CastSettings.faceSwap
            // B (the action, wherever the ABXY location puts it) goes back - except on a class pet wheel with an ability on B's
            // spot, where B is that ability's toggle (ClassPetKeys.backToggles)
            if (PadInput.isHeld(down, ClassPetKeys.BACK_BIT) && !ClassPetKeys.backToggles(keys, swap)) classAct(classFlow.b(), r)
            else {
                // PET AUTOCAST ON THE FACE BUTTONS (the user, 2026-11-16: "use the face buttons without having to select the attack to
                // toggle the attack on and off? ... just flat out playing the animation or turning it off when toggling"; "Class pet
                // wheel only"; 2026-11-16 again: "the glyph locations on this bar should match where they actually are on the
                // controller" - "mainly whatever controller setting the user is currently using. where I am using nintento what you
                // described wouldnt be right"): on a class pet wheel the face button PHYSICALLY on an ability's spot (top / right /
                // bottom / left, under the ABXY location) toggles it at once - no aiming, the wheel stays open, nothing cast
                // (ClassPetKeys.press); the D-pad nothing
                val p = ClassPetKeys.press(keys, down, swap)
                for (place in p.toggles) classAutoToggle(r, place)
                // A: the pointed slice's cast (where the side picks with A) unless A's spot holds an ability; X: the pointed pet spell's
                // autocast (pa1 / q62) only on a wheel with no pet ability of its own - a pet wheel's X is its spot's ability or nothing
                if (p.aPick) classAct(classFlow.a(::pickAOf, pointedNow()), r)
                else if (p.xPointed) classAutoToggle(r, pointedNow())
            }
        }
        if (down != 0) {
            val now = SystemClock.elapsedRealtime()
            // a press the open class wheel took (a toggle, a pick, B) never starts the predicted cast bar: it never reached the game's
            // bars (and a pick that closed the wheel must not look like a bar press either)
            for (pos in 0 until 8) if (down and (1 shl pos) != 0) { pressAtMs[pos] = now; if (!wheel) predictCast(pos, now) }
        }
        holdWatch(mask, down, wheel)
        held = mask and 0xFF
        invalidate()
    }

    /** PadMap m194: the presses and releases of the eight onto HoldCast.watch (the gold arc, the hold's flash): the held bit IS the game
     *  position under the thumb (bit src = position src + 1, as the band's own pressed look reads it), on the layer the triggers make at
     *  the press; a press the class wheel takes is not the game's (no arc). Display only: nothing here reaches the game */
    private fun holdWatch(mask: Int, down: Int, wheel: Boolean) {
        val up = held and mask.inv() and 0xFF
        if (down == 0 && up == 0) return
        val now = SystemClock.uptimeMillis()
        val layer = (if (padLt) 1 else 0) + (if (padRt) 2 else 0)
        for (p in 0 until 8) {
            val pos = p + 1
            if (up and (1 shl p) != 0) HoldCast.watch.release(pos, now)
            if (down and (1 shl p) != 0 && !wheel) HoldCast.watch.press(pos, layer, now)
        }
    }

    // ---------------------------------------------------------------- b-cast-bar-late: the predictive cast bar
    /** the user on 1.0.8-test2: "The cast bar starts really delayed at like 25%, is there a way that we can like predictivly start it up
     *  and see if it failed so that its not starting late?" A press of a button whose spell has a cast time starts the bar AT ONCE in a
     *  pending look; the game's real start (hudS.cs) takes over; no start within [CastPredict.CONFIRM_MS] drops it quietly (a fail
     *  shows the game's own red flash, hudS.ce). Instant spells never start one. */
    private var predOn = false
    private var predPressAt = 0L
    private var predStartMs = 0.0
    private var predEndMs = 0.0
    /** b-cast-predict-menus: the host's say whether a press goes to the game's bars now (CastPredict.reaches); true = no host */
    var pressesReachGame: () -> Boolean = { true }
    private fun predictCast(pos: Int, now: Long) {
        val h = hud ?: return
        if (!barsUsable || !bottomLine) return
        if (quietPresses || chordRadial() != null || !pressesReachGame()) return
        val src = srcOf[pos]
        val li = layer
        // b-cast-predict-toolbar (the user on 1.0.9-test20: "The predictive cast bar is triggering outside of combat when clicking on ds toolbar
        // options"): the slot as it is DRAWN decides (the same order as the bar): a D-pad toolbar button (map / chat / the wheel / the bar
        // cursor: the router's, not the game's slot under it) or a companion command is no spell - no prediction. Only the toolbar's
        // in-fight spells (dpadFightOverride) and the game's own slots go on
        val dfo = dpadFightOverride(li, src)
        if (dfo == null && roomOverride(li, src) != null) return
        val fo = fightOverride(li, src)
        if (dfo == null && fo == null && commandOverride(li, src) != null) return
        val fb = dfo ?: fo
        val ct: Int; val usable: Boolean
        if (fb != null) {
            val id = fightIds?.get(src + 1) ?: return
            ct = fightCt[id] ?: -1
            val st = fightStates[id]
            usable = st == null || (st.u == 1 && st.m == 0)
        } else {
            val b = h.layers.getOrNull(li)?.getOrNull(src) ?: return
            if (b.k != "spell" && b.k != "macro") return
            ct = b.ct
            val st = if (li < STATE_LAYERS && hasState) state[li][h.indexOfPos[li][src]] else null
            usable = st == null || (st.u == 1 && st.m == 0 && st.cd == 0)
        }
        val casting = !castStartMs.isNaN() && now < castEndMs
        if (ct > 0) predPressAt = now                                     // the latency line, predicted or not
        if (!CastPredict.start(ct, casting, usable)) return
        predOn = true; predStartMs = now.toDouble(); predEndMs = now.toDouble() + ct
        onInfoShrink?.invoke()
        android.util.Log.i("WCLOG", "cast predict: start (layer $li, slot ${src + 1}, ${ct} ms${if (fb != null) ", fight spell" else ""})")
        invalidate()
    }

    private fun computeLayer(): Int {
        // a window (NPC dialog, bags, any menu) owns the pad: the game ignores the modifiers
        // (holdbindings.lua IsLeft/RightModifierDown, targeting) and shows the base bar collapsed
        if (collapsed()) return N
        // hold to talk's pop-up: LB / RB are its chat tabs, not the band's shoulder layers
        if (talkPanel != null) return N
        val swap = hud?.swapT == true
        return when {
            padLt && padRt -> LR
            padLt -> LT
            padRt -> RT
            padLb && padRb -> SC
            padLb -> if (swap) HO else FR
            padRb -> if (swap) FR else HO
            else -> N
        }
    }

    private fun setLayer(l: Int) {
        if (l == layer) return
        layer = l
        focusAtMs = SystemClock.elapsedRealtime()
        pressedPos = -1
    }

    // =================================================================== settings

    private fun refreshSettings() {
        if (!ready) return
        preset = CastSettings.buttonLayout
        estimate = CastSettings.combatCooldowns == CastSettings.CombatCooldowns.ESTIMATE
        pad.triggerSwap = CastSettings.triggerSwap
        nameLb = Glyphs.name("lshoulder", preset); nameRb = Glyphs.name("rshoulder", preset)
        nameLt = Glyphs.name("ltrigger", preset); nameRt = Glyphs.name("rtrigger", preset)
        // f-abxy-split: the ABXY LOCATION decides where each face action is drawn (the Nintendo arrangement: Jump under A on the
        // right, Back under B at the bottom, Interact under X on top, Inspect under Y on the left); the BUTTON GLYPHS only which
        // picture each action wears. The D-pad, the game and every binding stay exactly as they are.
        srcOf = if (CastSettings.faceSwap) NINTENDO_FACE_SWAP else IDENTITY
        for (i in 0 until 4) faceAct[i] = srcOf[4 + i] - 4
        faceLetters = Array(4) { ACTION_LETTERS[faceAct[it]] }
        layerLabel[LT] = nameLt
        layerLabel[RT] = nameRt
        layerLabel[LR] = "$nameLt+$nameRt"
        loadArt()
        invalidate()
    }

    // =================================================================== art loading (off the main thread)

    /**
     * A cached piece of art, or null. Never decodes: while [loadArt] is listing ([artWant] set), a
     * name that is neither cached, known missing nor already loading is noted for the loader.
     */
    private fun art(name: String): Art? {
        artCache[name]?.let { return it }
        if (name !in artMissing && name !in artLoading) artWant?.add(name)
        return null
    }

    /**
     * Assign what is cached now (the rest draws as vector), then decode what is not on [ART_EXEC]:
     * about 80 PNGs from /sdcard plus an ink scan each, too slow for the main thread. The results
     * come back on the main thread, where the art is assigned again and the view redrawn. Icons.ui
     * is not used here: its caches are main-thread only (the Bags room shares them).
     */
    private fun loadArt() {
        val want = ArrayList<String>()
        artWant = want
        try { applyArt() } finally { artWant = null }
        if (want.isEmpty()) return
        decode(want)
    }

    /** [want] decoded on ART_EXEC in the current theme's metal, then cached (and drawn) on the main thread, unless the theme changed */
    private fun decode(want: List<String>) {
        artLoading.addAll(want)
        val gen = artGen
        val metal = artTheme.metal
        ART_EXEC.execute {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Throwable) {}
            val got = arrayOfNulls<Art>(want.size)
            for (i in want.indices) got[i] = decodeArt(want[i], metal)
            mainHandler.post {
                if (gen != artGen) return@post             // decoded in a theme that is gone: [themeArt] asked for them again
                for (i in want.indices) {
                    artLoading.remove(want[i])
                    val a = got[i]
                    if (a != null) artCache[want[i]] = a else artMissing.add(want[i])
                }
                applyArt()
                invalidate()
            }
        }
    }

    /**
     * A THEME CHANGE (Settings > System > Theme): every piece decoded again in the new metal, OFF the main thread; the old pieces keep
     * drawing until the new ones are back (no flash of the vector stand-ins). Main thread.
     */
    private fun themeArt() {
        if (artTheme === Theme.cur) return
        artTheme = Theme.cur
        artGen++
        artLoading.clear()
        val again = artCache.keys.filter { ThemePresets.isCastMetal(it) }
        if (again.isNotEmpty()) decode(again)
        loadArt()                                       // and what an old-theme decode was still bringing (dropped when it came back)
    }

    private fun loadFrame(f: FrameArt, shape: String) {
        f.normal = art("frame_${shape}_normal")
        f.pressed = art("frame_${shape}_pressed")
        f.disabled = art("frame_${shape}_disabled")
        f.selected = art("frame_${shape}_selected")
        f.hover = art("frame_${shape}_hover")
        f.border = art("frame_${shape}_iconborder")
        f.focus = art("frame_${shape}_focus")
    }

    /**
     * The preset picks the glyph set and the face slot art. Face files are listed by PHYSICAL
     * position (left, top, right, bottom). Nintendo's slot art is Blizzard's "Reverse" set: the
     * Xbox letter art swapped (left y, top x, right a, bottom b), matching the Y/X/A/B print.
     * Main thread; assigns cached art only (see [loadArt]).
     */
    private fun applyArt() {
        loadFrame(sq, "square")
        loadFrame(ci, "circle")
        aFocusSection = art("frame_focus_section")
        val pk: String; val faces: Array<String>; val slots: Array<String>
        // f-abxy-split: each face position wears the picture of the ACTION drawn there ([faceAct], from the location), in the chosen
        // glyph set (today's Nintendo = the swapped location + Nintendo glyphs gives exactly the old arrays)
        when (preset) {
            CastSettings.ButtonLayout.NINTENDO -> {
                pk = "nintendo"; faces = Array(4) { XBOX_NAMES[faceAct[it]] }; slots = Array(4) { "xbox_" + XBOX_NAMES[faceAct[it]] }
            }
            CastSettings.ButtonLayout.XBOX -> {
                pk = "xbox"; faces = Array(4) { XBOX_NAMES[faceAct[it]] }; slots = Array(4) { "xbox_" + XBOX_NAMES[faceAct[it]] }
            }
            CastSettings.ButtonLayout.PLAYSTATION -> {
                pk = "playstation"; faces = Array(4) { PS_NAMES[faceAct[it]] }; slots = Array(4) { "ps_" + PS_NAMES[faceAct[it]] }
            }
        }
        for (i in 0 until 4) {
            aSlot[i] = art("slot_dpad_${DPAD_NAMES[i]}")
            aSlotP[i] = art("slot_dpad_${DPAD_NAMES[i]}_pressed")
            // the Thor has a CROSS D-pad and the game's HUD draws crosses: Switch's Joy-Con dots never
            val dk = if (preset == CastSettings.ButtonLayout.NINTENDO) "xbox" else pk
            aGlyph[i] = art("glyph_${dk}_dpad_${DPAD_NAMES[i]}")
            aGlyphP[i] = art("glyph_${dk}_dpad_${DPAD_NAMES[i]}_pressed")
            aGlyphD[i] = art("glyph_${dk}_dpad_${DPAD_NAMES[i]}_disabled")
            aSlot[4 + i] = art("slot_face_${slots[i]}")
            aSlotP[4 + i] = art("slot_face_${slots[i]}_pressed")
            aGlyph[4 + i] = art("glyph_${pk}_${faces[i]}")
            aGlyphP[4 + i] = art("glyph_${pk}_${faces[i]}_pressed")
            aGlyphD[4 + i] = art("glyph_${pk}_${faces[i]}_disabled")
        }
        aLb = art("glyph_${pk}_lb"); aLbP = art("glyph_${pk}_lb_pressed")
        aRb = art("glyph_${pk}_rb"); aRbP = art("glyph_${pk}_rb_pressed")
        aLt = art("glyph_${pk}_lt"); aRt = art("glyph_${pk}_rt")
        aL3 = art("glyph_${pk}_l3"); aR3 = art("glyph_${pk}_r3")
        aPlus = art("glyph_common_plus")
        aTrigL = art("trig_${pk}_lt"); aTrigR = art("trig_${pk}_rt")
        aTrigLGlow = art("trig_${pk}_lt_glow"); aTrigRGlow = art("trig_${pk}_rt_glow")
        aTrigBehind = art("trig_glow_behind")
        aBarGroove = art("castbar_background"); aBarFill = art("castbar_filling_standard")
        aBarChan = art("castbar_filling_channel"); aBarPip = art("castbar_pip")
        aBarFull = art("castbar_full_standard"); aBarGlow = art("castbar_full_glow_standard")
        aBarFail = art("castbar_interrupted")
        aBarTextBox = art("castbar_textbox")
        aBarFrame = art("castbar_frame"); aBarNi = art("castbar_uninterruptable"); aBarFullChan = art("castbar_full_channel")
        aBarGlowChan = art("castbar_full_glow_channel")
        aBarPipGlow = art("castbar_pipglow_standard"); aBarPipShadow = art("castbar_pipshadow_channel")
        aBarGlowLine = art("castbar_glowline"); aBarWisp = art("castbar_wispglow"); aBarWispBase = art("castbar_wispglow_base")
        aBarIntGlow = art("castbar_interrupt_glow")
        for (i in 0 until 3) aBarFlakes[i] = art("castbar_flakes${i + 1}")
        for (i in 0 until 2) aBarSparkles[i] = art("castbar_sparkles${i + 1}")
        // The shoulder plates stay the ORIGINAL vector plates (user ruling 14:1x: Blizzard's plate art came out
        // distorted; "keep the old ones and just swap the sides"). See drawShoulders.
        aBadgeBgL = null; aBadgeBgR = null; aBadgeHeldL = null; aBadgeHeldR = null
        aBadgeFr = art("badge_friendly"); aBadgeHo = art("badge_hostile"); aBadgeSc = art("badge_shortcuts")
        for (i in 0 until 3) {
            aPage[i * 3] = art("page_${i + 1}_selected")
            aPage[i * 3 + 1] = art("page_${i + 1}_normal")
            aPage[i * 3 + 2] = art("page_${i + 1}_disabled")
        }
        aPageSBg = art("page_s_bg"); aPageSFrame = art("page_s_frame")
        aRadBase = art("radial_base"); aRadBack = art("radial_backdrop"); aRadNormal = art("radial_normal")
        aRadSel = art("radial_selected"); aRadHi = art("radial_highlight")
    }

    // =================================================================== visibility + hide/show

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        CastSettings.onChange(settingsListener)
        refreshSettings()
        winVisible = windowVisibility == VISIBLE
        checkVisible()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(visCheck)
        setRoomVisible(false)          // app closing: stop the controller reader
        CastSettings.removeOnChange(settingsListener)
        removeCallbacks(tick); removeCallbacks(staleTick); removeCallbacks(iconRetry)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (!ready) return
        if (changedView === this) {
            // A room switch. The hub's show() sets EVERY room GONE and then the chosen one VISIBLE
            // in one call, so re-tapping Cast flips this view GONE -> VISIBLE. Decide once, after
            // the call: a flip is then no change at all (no show + hide pair, no reader restart).
            removeCallbacks(visCheck)
            post(visCheck)
        } else {
            // an ancestor (the activity stopping): decide now
            checkVisible()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (!ready) return
        winVisible = visibility == VISIBLE
        checkVisible()
    }

    private fun checkVisible() = setRoomVisible(isAttachedToWindow && ((winVisible && isShown) || readAway))

    /**
     * SINGLE SCREEN MODE WHILE PLAYING (CompanionHost's PLAY wiring, SingleLook's PLAY state): Home's rest is the game, so this band is
     * not drawn (its window hidden) - but its controller reader runs on, as on Home with two screens: Party mode's D-pad box and Select,
     * LB's party picture, the class wheel's chords and Home's B read it ([onPadButtons], [onButtonsAlso]). False on two screens (always)
     */
    var readAway = false
        set(v) { if (field == v) return; field = v; if (ready) checkVisible() }

    private fun setRoomVisible(v: Boolean) {
        if (v == roomVisible) return
        roomVisible = v
        if (v) {
            pad.start()
        } else {
            pad.stop()                  // also drops the layer back to base and releases the buttons
            pressedPos = -1
            held = 0
        }
        invalidate()
    }

    // =================================================================== touch (pressed look only)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pos = hitTest(e.x, e.y)
                if (pos >= 0) {
                    pressedPos = pos
                    pressedUntilMs = SystemClock.elapsedRealtime() + PRESS_MS
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    // =================================================================== touch cast (1.0.19)
    // The user, 2026-11-09: "When touching the top controller stuff I don't want it to open the old controller room ... the buttons
    // should touch cast the skills". Home hands its touches on the bars here (view coordinates): the press shows, and a release on the
    // same button presses the game's own action through the add-on's "tcast" cell ([onTouchCast]). Only what the game's bar itself
    // holds: a button showing one of our pictures over it (Party mode, an In-combat spell, a room's own command...) does nothing.
    var onTouchCast: ((cell: Int) -> Unit)? = null
    private var touchPos = -1
    fun touchDown(x: Float, y: Float) {
        touchPos = hitTest(x, y)
        if (touchPos >= 0) {
            pressedPos = touchPos
            pressedUntilMs = SystemClock.elapsedRealtime() + PRESS_MS
            invalidate()
        }
    }
    fun touchUp(x: Float, y: Float) {
        val pos = hitTest(x, y)
        if (pos >= 0 && pos == touchPos) touchCellAt(pos).takeIf { it >= 0 }?.let { onTouchCast?.invoke(it) }
        touchPos = -1
    }
    private fun touchCellAt(pos: Int): Int {
        val h = hud ?: return -1
        val li = layer
        if (li >= STATE_LAYERS || pos !in 0 until 8) return -1
        val src = srcOf[pos]
        val fb = partyOverride(h, src) ?: swapOverride(li, src) ?: dpadFightOverride(li, src) ?: roomOverride(li, src) ?: fightOverride(li, src) ?: trigFightOverride(li, src) ?: commandOverride(li, src) ?: fishOverride(li, src)
        if (fb != null) return -1
        return h.layers[li][src]?.c ?: -1
    }

    /** HOLD TO EDIT HOME: ([x], [y]) in this view's px is one of the band's buttons (its touch-cast, at the release, a slow one too) -
     *  never Home's hold */
    fun touchButtonAt(x: Float, y: Float): Boolean = hitTest(x, y) >= 0

    private fun hitTest(x: Float, y: Float): Int {
        if (k <= 0f) return -1
        if (layout != Layout.FULL && hud != null) {
            for (pos in 0 until 8) {
                bandSlot(pos, bandBox)
                val half = bandBox[2] / 2f
                val hit = if (pos >= 4) hypot(x - bandBox[0], y - bandBox[1]) <= half
                          else Math.abs(x - bandBox[0]) <= half && Math.abs(y - bandBox[1]) <= half
                if (hit) return pos
            }
            return -1
        }
        val slop = 2f * k
        if (hud != null) {
            for (pos in 0 until 8) {
                val px = if (!barsUsable) COL_POS_X[pos] else POS_X[pos]
                val py = if (!barsUsable) COL_POS_Y[pos] else POS_Y[pos]
                val cx = ox + px * k; val cy = oy - py * k
                val half = (if (pos >= 4) 19f else 20f) * k + slop
                val hit = if (pos >= 4) hypot(x - cx, y - cy) <= half
                          else Math.abs(x - cx) <= half && Math.abs(y - cy) <= half
                if (hit) return pos
            }
            return -1
        }
        for (i in legacy.indices) {
            val cx = legacyX(i); val cy = legacyY(i)
            val half = 20f * k + slop
            if (Math.abs(x - cx) <= half && Math.abs(y - cy) <= half) return i
        }
        return -1
    }

    // =================================================================== layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        applyGeometry(w, h)
    }

    private fun applyGeometry(w: Int, h: Int) {
        margin = w * 0.028f
        val nk: Float
        if (layout == Layout.FULL) {
            // the cluster spans x -153..153 (shoulder badges included) and y -47..+85, plus a label
            // row above and a legend row below
            nk = min((w - 2f * margin) / 306f, (h - 2f * margin) / 176f)
            ox = w / 2f
            oy = h / 2f + 19f * nk          // centres the y -47..+85 box
        } else {
            // band layouts draw every slot at this fixed scale and scale the CANVAS to the slot's box:
            // a resize (Home's 200 ms unfold) changes no mask, shader or paint
            nk = BAND_K
            ox = 0f; oy = 0f
        }
        if (layout == Layout.FULL || nk != k) rebuildScale(nk)   // FULL: as before (its shader carries ox/oy)
    }

    /** everything whose pixels depend on [k]: masks, shaders, dashes, text sizes. Only when k changes. */
    private fun rebuildScale(nk: Float) {
        k = nk
        maskSqTight = buildMask(40f * k, false, 4f * k)
        maskSqWide = buildMask(40f * k, false, 13f * k)
        maskCiTight = buildMask(38f * k, true, 4f * k)
        maskCiWide = buildMask(38f * k, true, 13f * k)
        // gamepad-actionbar-focus-bg-section: 512x160 units, alpha 0.375, centred on the bar
        pFocusBg.shader = RadialGradient(0f, 0f, 256f * k,
            Color.argb(96, 70, 52, 22), Color.argb(0, 70, 52, 22), Shader.TileMode.CLAMP).also {
            it.setLocalMatrix(Matrix().apply { setScale(1f, 160f / 512f); postTranslate(ox, oy) })
        }
        pDash.pathEffect = DashPathEffect(floatArrayOf(2.4f * k, 1.8f * k), 0f)
        pBadgeFill.pathEffect = CornerPathEffect(4f)
        pBadgeStroke.pathEffect = CornerPathEffect(4f)
        pLabel.textSize = 9f * k
        pText.textSize = 7f * k
        pGlyph.textSize = 10f * k
        pCount.textSize = 13f * k
        pCountEdge.textSize = 13f * k
        pCountEdge.strokeWidth = 0.9f * k
        // shaders carry a size-dependent matrix: rebuild them
        shaderCache.clear()
        hud?.let { h2 -> for (l in h2.layers) for (b in l) b?.shader = null }
        for (b in legacy) b.shader = null
        for (b in fightBtns) b?.shader = null
        for (b in trigBtns) b?.shader = null
        for (b in cmdBtns) b?.shader = null           // the host-driven faces / toolbar carry the old matrix too
        for (b in dpadFightBtns) b?.shader = null
        for (b in roomBtns) b?.shader = null
        for (b in setFightBtns.values) b.shader = null
        resolveIcons()
    }

    /** a soft ALPHA_8 halo around a button shape, tinted by the paint colour when drawn */
    private fun buildMask(sizePx: Float, circle: Boolean, extentPx: Float): Bitmap {
        val dim = ceil(sizePx + 4f * extentPx).toInt().coerceAtLeast(4)
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ALPHA_8)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            maskFilter = BlurMaskFilter(max(1f, extentPx * 0.6f), BlurMaskFilter.Blur.NORMAL)
        }
        val c = dim / 2f
        val half = sizePx / 2f + extentPx * 0.45f
        if (circle) cv.drawCircle(c, c, half, p)
        else cv.drawRoundRect(c - half, c - half, c + half, c + half, sizePx / 7f, sizePx / 7f, p)
        return bmp
    }

    private fun legacyCols() = min(max(legacy.size, 1), 6)
    private fun legacyX(i: Int): Float {
        val cols = legacyCols()
        val row = i / 6
        val inRow = if (row == (legacy.size - 1) / 6) legacy.size - row * 6 else cols
        return ox + ((i % 6) - (inRow - 1) / 2f) * 46f * k
    }
    private fun legacyY(i: Int): Float {
        val rows = (legacy.size + 5) / 6
        return height / 2f + ((i / 6) - (rows - 1) / 2f) * 46f * k
    }

    // =================================================================== draw

    /** the game's type (UI art, fonts step). Set where the paints are USED: the kit can reach the
     *  device after this view is built, and a paint keeps the font it was given. */
    private fun fonts() {
        UiKit.asBody(pLabel); UiKit.asBody(pText)
        // counts have their own black edge (pCountEdge). pGlyph stays: it stands in for button art
        UiKit.asNumber(pCount, shadow = false); UiKit.asNumber(pCountEdge, shadow = false)
    }

    override fun onDraw(c: Canvas) {
        if (away) return                                                   // off the page: no paint, no next frame asked for
        fonts()
        c.drawColor(Theme.ink)
        groundPainter?.invoke(c, width, height)
        if (k <= 0f) return
        val now = SystemClock.elapsedRealtime()
        var next = Long.MAX_VALUE
        val h = hud
        val stale = CastStale.stale(now, lastRxMs, lastBeatMs)

        if (h == null) {
            if (legacy.isEmpty()) {
                pLabel.textAlign = Paint.Align.CENTER
                pLabel.color = Theme.dim
                c.drawText(Tr.t("Waiting"), width / 2f, height / 2f, pLabel)
                pLabel.textAlign = Paint.Align.LEFT
                pLabel.color = Theme.gold
                return
            }
            if (stale) c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), pGrey)
            drawLabel(c, "Base")
            for (i in legacy.indices) {
                val pressed = i == pressedPos && now < pressedUntilMs
                next = min(next, drawSlot(c, i, legacyX(i), legacyY(i), false, legacy[i],
                    legacyState[i], -1, now, pressed, 0f, legacy[i].key ?: ""))
            }
            if (stale) c.restore()
            if (pressedPos >= 0 && now < pressedUntilMs) next = min(next, pressedUntilMs - now)
            schedule(next)
            return
        }

        // p-bars-grey (a player, a druid: "action bars stay greyed out on bottom screen. They work, just always grey?"): the whole bar
        // greys only when the stream is dead or the add-on sent no bar at all. "Not ok" alone (the game's main gamepad frame not shown,
        // e.g. while a form's or a stance's bar stands over it) with a full layout is a working bar. And a grey band still animates: it
        // used to stop scheduling, so the swing / cast line moved only when an input redrew it (p-swing-timer)
        val empty = h.layers.all { l -> l.all { it == null || it.empty } }
        val grey = stale || (!h.ok && empty)
        // p-bars-grey (1.0.8, the user's yes): what this decision saw, for a problem report (CastDiag.line)
        CastDiag.note(grey, if (lastRxMs == 0L) -1L else now - lastRxMs, h.ok, empty, barsUsable, diagEOff(h), diagUOff())
        if (grey) c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), pGrey)

        drawCollapsed = collapsed()
        if (layout != Layout.FULL) {
            val nb = drawBand(c, h, now)
            if (grey) c.restore()
            schedule(nb)
            return
        }
        // focus background (gamepad-actionbar-focus-bg-section, 512x160 units, alpha 0.375); a collapsed
        // bar has none (actionbar.lua HideHighlight)
        val fs = aFocusSection
        if (!drawCollapsed) {
            if (fs != null) drawCentered(c, fs, ox, oy, 512f, 160f, 96)
            else c.drawRect(ox - 256f * k, oy - 80f * k, ox + 256f * k, oy + 80f * k, pFocusBg)
        }

        val li = layer
        // stance watermark (gamepad-actionbar-stance-backing, 250x115 at (0,-10))
        if (li < STATE_LAYERS && h.ov[li] == "stance") {
            pFill.color = Color.argb(204, 17, 16, 16)
            c.drawRoundRect(ox - 125f * k, oy - 47.5f * k, ox + 125f * k, oy + 67.5f * k, 10f * k, 10f * k, pFill)
        }

        drawLayerLabel(c, li, h)
        // like the game: the page tracker shows only while LB+RB is held (user ruling)
        if (padLb && padRb && !drawCollapsed) drawPageChips(c, h)
        drawShoulders(c, h)

        // the trigger glyph's glow sits under the buttons; the glyph itself is drawn after them
        val trig = li == LT || li == RT || li == LR
        if (trig) drawTriggers(c, li, now, true)

        var flashing = false
        for (pos in 0 until 8) {
            val src = srcOf[pos]                 // drawn at slot pos, taken from Blizzard position src
            val fb = swapOverride(li, src) ?: dpadFightOverride(li, src) ?: fightOverride(li, src) ?: trigFightOverride(li, src) ?: commandOverride(li, src) ?: fishOverride(li, src)
            val b = fb ?: h.layers[li][src]
            val st = if (fb == null && li < STATE_LAYERS && hasState) state[li][h.indexOfPos[li][src]] else fightStateOf(fb, src)
            // pushed: a touch on the replica, or the PHYSICAL button at this position held
            // A controller press lights the PICTURE of the action the game received, not a guessed
            // physical spot: the pad reports the button by its code (A/B/X/Y = the game's Xbox slot),
            // and that slot is drawn at srcOf^-1. On Nintendo the Thor reports the printed letter, so
            // A lights Jump on the right, B Back at the bottom, X attack on top, Y Inspect on the left
            // (user report 14:1x: the physical-spot guess lit the wrong ones). Identity on other presets.
            // round 1533 (D3): a hold fired at its fill is UP for the game while still held - drawn as the game has it (popped up)
            val pressed = !quietPresses && ((pos == pressedPos && now < pressedUntilMs) || ((held and (1 shl src)) != 0 && !HoldCast.forced(src + 1)))
            val since = now - pressAtMs[src]
            val flash = if (!quietPresses && since >= 0L && since < PRESS_FLASH_MS) 1f - since.toFloat() / PRESS_FLASH_MS else 0f
            if (flash > 0f) flashing = true
            val px = if (drawCollapsed) COL_POS_X[pos] else POS_X[pos]
            val py = if (drawCollapsed) COL_POS_Y[pos] else POS_Y[pos]
            alertSet = if (li < STATE_LAYERS) li + 1 else 0; pos0 = src          // m231: the place drawn (its own alert)
            next = min(next, drawSlot(c, pos, ox + px * k, oy - py * k, pos >= 4,
                b, st, if (li < STATE_LAYERS) li * 8 + src else -1, now, pressed, flash, null,
                slotFightCd(li, src, fb, now)))                           // tcd1 / issue 720: every place's cooldown, as Home's band ([drawBandSlot])
            alertSet = 0
        }
        if (trig) drawTriggers(c, li, now, false)
        drawLegend(c, h)
        // the class-only radial while LB+LT or RB+RT is held (Blizzard camelot; not while a window has the pad)
        if (!drawCollapsed) {
            val left = chordSide == ClassChord.LEFT                          // b-radial-exclusive: the latched side only
            val rad = when { left -> h.caL; chordSide == ClassChord.RIGHT -> h.caR; else -> null }
            if (rad != null) {
                drawRadial(c, rad, ox + (if (left) -75f else 70f) * k, oy, width.toFloat(), height.toFloat())
                if (radialLive(rad)) next = min(next, now + 33L)               // q62: the autocast shine marches
            }
        }

        if (grey) c.restore()
        if (!padOk && roomVisible) drawPadOff(c)

        if (grey) next = Long.MAX_VALUE          // a dead stream does not animate
        // layer-switch effects: focus shadows 0.33 s, trigger glow 0.5 s; the press flash
        val animLeft = (if (trig) GLOW_BOTTOM_MS else FOCUS_MS) - (now - focusAtMs)
        if (animLeft > 0 || flashing) next = 0
        if (pressedPos >= 0 && now < pressedUntilMs) next = min(next, pressedUntilMs - now)
        schedule(next)
    }

    // =================================================================== art drawing (no allocation)

    /** the whole bitmap stretched over a px box */
    private fun drawBox(c: Canvas, a: Art, l: Float, t: Float, r: Float, b: Float,
                        alpha: Int = 255, cf: ColorFilter? = null) {
        pArt.alpha = alpha.coerceIn(0, 255)
        pArt.colorFilter = cf
        rect.set(l, t, r, b)
        c.drawBitmap(a.bmp, null, rect, pArt)
        pArt.alpha = 255
        pArt.colorFilter = null
    }

    /** the whole bitmap as a wU x hU unit box centred on (cx, cy) */
    private fun drawCentered(c: Canvas, a: Art, cx: Float, cy: Float, wU: Float, hU: Float,
                             alpha: Int = 255, cf: ColorFilter? = null) {
        val hw = wU * k / 2f; val hh = hU * k / 2f
        drawBox(c, a, cx - hw, cy - hh, cx + hw, cy + hh, alpha, cf)
    }

    /**
     * A glyph tile scaled so its OPAQUE box is inkU units tall, that box centred on (cx, cy): the
     * tiles carry ~15 px of empty margin and an offset drop shadow, so the tile centre is not the
     * glyph centre. Returns the drawn ink width in px.
     */
    private fun drawInk(c: Canvas, a: Art, cx: Float, cy: Float, inkU: Float,
                        alpha: Int = 255, cf: ColorFilter? = null): Float {
        val s = inkU * k / a.inkH
        val l = cx - (a.inkL + a.inkW / 2f) * s
        val t = cy - (a.inkT + a.inkH / 2f) * s
        drawBox(c, a, l, t, l + a.w * s, t + a.h * s, alpha, cf)
        return a.inkW * s
    }

    private fun inkWidth(a: Art, inkU: Float) = a.inkW * inkU * k / a.inkH

    /**
     * The modifier glyph 35 units under the bar centre on the LT / RT / LT+RT bars (PageUnit
     * LeftIcon / RightIcon / CenteredIcons), with Blizzard's two focus glows: GlowBottom
     * (fx-trigger-behind, 88x88, alpha 0.7 -> 0.2 over 0.5 s, stays) under it and GlowTop
     * (fx-trigger{L,R}-top, 62x62, alpha 1 -> 0 over 0.3 s) over it. [under] draws only the
     * bottom glow (behind the buttons); the second call draws the glyphs and the top glow.
     */
    private fun drawTriggers(c: Canvas, li: Int, now: Long, under: Boolean) {
        val cy = oy + 35f * k
        val l = aTrigL; val r = aTrigR
        if (l == null || r == null) {
            if (!under) drawPill(c, ox, cy, layerLabel[li], 12f)
            return
        }
        val t = (now - focusAtMs).toFloat()
        val topA = (1f - t / GLOW_TOP_MS).coerceIn(0f, 1f)
        val botA = 0.7f - 0.5f * (t / GLOW_BOTTOM_MS).coerceIn(0f, 1f)
        if (li == LR) {
            val wl = inkWidth(l, TRIG_INK); val wr = inkWidth(r, TRIG_INK)
            val plus = aPlus
            val gap = 2f * k
            val wp = if (plus != null) inkWidth(plus, PLUS_INK) + 2f * gap else gap
            val x0 = ox - (wl + wp + wr) / 2f
            drawTrigger(c, l, aTrigLGlow, x0 + wl / 2f, cy, under, topA, botA)
            drawTrigger(c, r, aTrigRGlow, x0 + wl + wp + wr / 2f, cy, under, topA, botA)
            if (!under && plus != null) drawInk(c, plus, x0 + wl + wp / 2f, cy, PLUS_INK)
        } else {
            val right = li == RT
            drawTrigger(c, if (right) r else l, if (right) aTrigRGlow else aTrigLGlow, ox, cy, under, topA, botA)
        }
    }

    private fun drawTrigger(c: Canvas, a: Art, glow: Art?, cx: Float, cy: Float, under: Boolean,
                            topA: Float, botA: Float) {
        if (under) {
            aTrigBehind?.let { drawCentered(c, it, cx, cy, 88f, 88f, (botA * 255f).toInt()) }
            return
        }
        drawInk(c, a, cx, cy, TRIG_INK)
        if (topA > 0f && glow != null) drawCentered(c, glow, cx, cy, 62f, 62f, (topA * 255f).toInt())
    }

    /** one timer for every animation; <= a frame goes through the animation clock */
    private val pSwing = Paint().apply { style = Paint.Style.FILL }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** the swing's grey: the gold flame without colour, a touch darker (UI Art: saturation 0, brightness 0.85) */
    private val greyFill = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(0f); postConcat(ColorMatrix().apply { setScale(0.85f, 0.85f, 0.85f, 1f) })
    })

    private fun schedule(delayMs: Long) {
        removeCallbacks(tick)
        if (delayMs == Long.MAX_VALUE) return
        if (delayMs <= 16) postInvalidateOnAnimation() else postDelayed(tick, delayMs)
    }

    private fun drawLabel(c: Canvas, text: String) {
        pLabel.color = Theme.gold
        c.drawText(Tr.t(text), margin, margin - pLabel.ascent(), pLabel)
    }

    /**
     * One button, bottom to top: focus shadow, proc halo, well or empty-slot art, masked icon
     * (tinted), cooldown sweep, press flash, ring (normal / pushed / disabled), equipped border,
     * checked ring, proc ring, count and the glyph badge. Blizzard art where it is loaded, vector
     * otherwise. Returns the ms until it next needs a frame.
     *
     * [pressed] = Blizzard's PUSHED style (ApplyExtraButtonStyles): the button drops 2 units and the
     * ring swaps to *-border-pressed; an expanded button keeps its size. [flash] (1 -> 0) is the
     * short bright flash right after a physical press.
     */
    /** m231: the controller place the band's slot being drawn is ([alertSet] 1-4, 0 = not a place; [pos0] its Blizzard position 0-7) */
    private var alertSet = 0
    private var pos0 = 0
    private fun drawSlot(c: Canvas, pos: Int, cx: Float, cyIn: Float, circle: Boolean, b: Btn?,
                         st: St?, memKey: Int, now: Long, pressed: Boolean, flash: Float,
                         keyText: String?, fightCd: Float = -1f): Long {
        val next = drawSlot0(c, pos, cx, cyIn, circle, b, st, memKey, now, pressed, flash, keyText, fightCd)
        if (b?.holdBack == true && !drawCollapsed && keyText == null && bBackDt()) drawBackDt(c, cx, cyIn, b.p)   // m242: ... on a double tap
        if (b?.holdBack == true && !drawCollapsed && keyText == null) return min(next, drawHoldBack(c, cx, cyIn, b.p))  // m232: B's hold badge: the red Home swirl
        return next
    }
    private fun drawSlot0(c: Canvas, pos: Int, cx: Float, cyIn: Float, circle: Boolean, b: Btn?,
                         st: St?, memKey: Int, now: Long, pressed: Boolean, flash: Float,
                         keyText: String?, fightCd: Float = -1f): Long {
        var next = Long.MAX_VALUE
        val cy = if (pressed) cyIn + 2f * k else cyIn         // pressed: 2 units down
        // collapsed (a window owns the pad): 32 / 30 units (actionbarstyles.lua collapsed sizes)
        val sizeU = if (drawCollapsed && keyText == null) (if (circle) 30f else 32f) else (if (circle) 38f else 40f)
        val size = sizeU * k
        val half = size / 2f
        val corner = size / 7f
        val iconHalf = half - 3f * k
        val empty = b == null || b.empty
        val enabled = b?.e ?: false
        val hudPos = keyText == null && pos < 8               // a Controller-UI slot, not a legacy key
        val fr = if (circle) ci else sq
        val ringNormal = fr.normal

        // ---- focus shadow (*ShadowFocus, 13 units beyond, alpha 1 -> 0.4 over 0.33 s after a
        // layer switch); the vector fallback keeps its drop shadow + warm halo
        val ft = ((now - focusAtMs).toFloat() / FOCUS_MS).coerceIn(0f, 1f)
        val fa = 0.4f + 0.6f * (1f - ft)
        val focus = fr.focus
        if (focus != null) {
            drawCentered(c, focus, cx, cy, sizeU + 26f, sizeU + 26f, (fa * 255f).toInt())
        } else {
            drawMask(c, if (circle) maskCiTight else maskSqTight, cx, cy + 1.5f * k, Color.argb(150, 0, 0, 0))
            drawMask(c, if (circle) maskCiWide else maskSqWide, cx, cy, Color.argb((fa * 70f).toInt(), 255, 196, 90))
        }
        // proc glow halo sits BEHIND the button (its ring is drawn on top, below)
        val glowing = st != null && st.gl == 1 && !empty
        val pulse = if (glowing) 0.7f + 0.3f * sin(2.0 * Math.PI * (now % 1000L) / 1000.0).toFloat() else 0f
        if (glowing) {
            drawMask(c, if (circle) maskCiWide else maskSqWide, cx, cy, Color.argb((pulse * 230f).toInt(), 255, 214, 60))
            next = 33L
        }
        // m230 THE SKILL ALERT (feat/ctl-skill-gear; the user, 2026-12-09: "visually alerts the player when the skill is ready, and
        // usable"): in a fight, the button's spell (a fight face's own override, else its spell) with an alert set in the Controller
        // room's In combat page wears its look while usable and off its cooldown (the add-on's plain flags; not the GCD), or - a buff's
        // check - while the buff was missing at the fight's start (SkillAlert)
        if (!empty && b != null) {
            val sid = if (b.rk > 0) b.rk else if (b.k == "spell") b.id else 0
            // the 1667 review: the In melee spell's face is ready by ITS state ([fightStateOf]) and its own cooldown ([swapCdLeft]), as
            // a hold's badge is - never its Press's. Issue 720's review (2026-12-22): every fight face so ([Btn.rk] its spell; an In melee macro has none) - an In combat
            // spell's state has no "cooling" either, only the document handed in as [fightCd] says it, and its look stayed on while it cooled
            // (not the GCD's: [fcGcd]). A slot of the game's own has the state's word: a cooldown reset early is over there at once
            val usable = st == null || st.u == 1; val cooling = (st != null && st.cd == 1) || ((b.swapped || b.rk > 0) && fightCd > 0f && !fcGcd)
            // m231 each button its own: a controller place's own look (the band's layer and position). The side (test 1636): the big
            // face wears its PRESS's look only - a hold's look is its small circle's ([drawHold]); not a place (a takeover's face, a legacy
            // key): none - never by spell (another button with the same spell is not this one)
            val lkNow = if (alertSet > 0) SkillAlert.forPlace(alertSet, pos0 + 1, alt = false, id = sid, usable = usable, cooling = cooling) else null
            lkNow?.let { lk ->
                SkillAlert.draw(c, cx, cy, half, circle, lk, now)
                next = min(next, 33L)
            }
        }
        // fix/cast-glow (the user: "on the not hold to cast buttons they don't glow at all when casting either and I want them to"): the
        // button whose spell is the cast running now wears hold to cast's casting gold - the checked ring (below) - over a steady soft
        // gold glow behind it, until the cast ends
        val castHere = !empty && b != null && castOn(b, now)
        if (castHere) {
            drawMask(c, if (circle) maskCiWide else maskSqWide, cx, cy, CAST_GLOW)
            next = min(next, (castEndMs - now).toLong().coerceIn(16L, 1000L))
        }

        // ---- well, or the empty slot's own art (SlotArt: D-pad arrow / face letter or shape)
        val slotArt = if (empty && hudPos) (if (pressed) aSlotP[pos] ?: aSlot[pos] else aSlot[pos]) else null
        if (slotArt != null) {
            drawCentered(c, slotArt, cx, cy, sizeU, sizeU, if (enabled) 255 else 150)
        } else {
            pFill.color = WELL
            shape(c, cx, cy, half, corner, circle, pFill)
        }

        // ---- cooldown resolution
        var sweep = -1f           // remaining fraction of a REAL sweep
        var est = -1f             // remaining fraction of the ESTIMATE
        var dim = false
        var own = false           // issue 720: what runs is the button's OWN cooldown (the add-on's cd bit, a document without `g`), not the GCD
        var cdLeftS = -1.0        // cooldown numbers: the seconds left and in all of what the sweep shows (the GCD's: none)
        var cdTotS = 0.0
        if (st != null && st.cd == 1 && !empty) {
            own = true
            val nowS = now / 1000.0
            if (memKey >= 0) {
                val es = exStart[memKey]; val ed = exDur[memKey]
                if (!es.isNaN() && ed > 0.0 && nowS < es + ed) {
                    sweep = ((es + ed - nowS) / ed).toFloat().coerceIn(0f, 1f)
                    next = min(next, sweepFrameMs(ed))
                    cdLeftS = es + ed - nowS; cdTotS = ed
                }
            }
            if (sweep < 0f) {
                dim = memKey < 0 || !cdJustOver(memKey, now)     // cooling down, timing unknown (combat or secret): dim 50%
                if (estimate && memKey >= 0) {
                    val s0 = estStart[memKey]; val d0 = estDur[memKey]
                    if (!s0.isNaN() && !d0.isNaN() && d0 > 0.0 && nowS < s0 + d0) {
                        est = ((s0 + d0 - nowS) / d0).toFloat().coerceIn(0f, 1f)
                        next = min(next, sweepFrameMs(d0))
                        cdLeftS = s0 + d0 - nowS; cdTotS = d0
                    }
                }
            }
        }

        // b-bar-gcd: a bar slot on the GCD with no cooldown of its own drawn: the GCD's sweep (a run-out one draws nothing)
        if (sweep < 0f && est < 0f && fightCd <= 0f && st != null && st.g == 1 && !empty && !gcdStartS.isNaN()) {
            val nowS = now / 1000.0
            val endS = gcdStartS + gcdDurS
            if (nowS < endS && gcdDurS > 0.0) {
                sweep = ((endS - nowS) / gcdDurS).toFloat().coerceIn(0f, 1f)
                next = min(next, 33L)
            }
        }
        // a fight face's cooldown (fightCooldown): the chosen look, and the icon dimmed as a cooling spell
        if (fightCd > 0f) {
            if (fightCdDashed) est = fightCd else sweep = fightCd
            dim = fightCdDashed
            own = !fcGcd
            cdLeftS = fcLeftMs / 1000.0; cdTotS = fcDurMs / 1000.0                    // its helper said them (and the GCD) as it answered
            // (issue 720: the bare layer's own slots come this way in a fight, on show all through it - a trinket's or a potion's minutes
            // turn a degree a redraw like a slot's own times, not 30 redraws a second; the last redraw at its very end)
            next = min(next, if (fcLeftMs > 0L) min(sweepFrameMs(cdTotS), fcLeftMs) else sweepFrameMs(cdTotS))
        }
        // COOLDOWN NUMBERS (CastSettings.cdNumbers, off by default): the seconds over a cooling button - not the GCD's, not an empty
        // one; since issue 720 a not-usable one cooling its own cooldown too; the words kept by CdNumbers, the redraws the sweep's own
        val cdWords = if (cdLeftS > 0.0 && CoolingLook.numbers(own, CastSettings.cdNumbers)) CdNumbers.words(cdLeftS, cdTotS) else null

        // ---- content
        if (empty) {
            if (slotArt == null) {
                pStroke.color = if (enabled) EMPTY_INNER else EMPTY_INNER_OFF
                pStroke.strokeWidth = 0.8f * k
                shape(c, cx, cy, half * 0.36f, corner * 0.5f, circle, pStroke)
            }
        } else if (b != null) {
            // issue 720 (2026-12-21) LAYER 1, THE CONDITION: the game's own answer alone - no cooldown, its own or the global one, changes it
            // (CoolingLook); not enough power is its own word and wins as before (blue: the game says not usable for that too)
            val usable = st == null || st.u == 1
            val mana = st != null && st.m == 1
            val filter: ColorFilter? = when {
                mana -> if (dim) cfManaDim else cfMana
                // p-bars-grey: IsEnabled says nothing about an ACTION (IsUsableAction does: `u`); a form / stance bar's buttons can read
                // disabled while they work. Only a fixed (scripted) or empty button is darkened for it
                !usable || (!enabled && (b.k.isEmpty() || b.k == "fixed")) -> if (dim) HoldArt.cfUnusableDim else HoldArt.cfUnusable
                dim -> cfDim
                else -> null
            }
            val sh = b.shader
            if (sh != null) {
                pIcon.shader = sh
                pIcon.colorFilter = filter
                pIcon.alpha = if (b.unable) 130 else 255
                c.save()
                c.translate(cx - iconHalf, cy - iconHalf)
                // SquareMask is a plain square (the art ring hides its corners); the vector ring is rounder
                if (circle) c.drawCircle(iconHalf, iconHalf, iconHalf, pIcon)
                else if (ringNormal != null) c.drawRect(0f, 0f, 2f * iconHalf, 2f * iconHalf, pIcon)
                else c.drawRoundRect(0f, 0f, 2f * iconHalf, 2f * iconHalf, corner * 0.7f, corner * 0.7f, pIcon)
                c.restore()
                pIcon.shader = null
                pIcon.colorFilter = null
            } else if (b.special != SP_NONE) {
                drawSpecial(c, b.special, cx, cy, iconHalf, if (b.unable || !enabled) 0.45f else if (dim) 0.5f else 1f)
            } else {
                pFill.color = if (usable) PLATE else PLATE_OFF
                shape(c, cx, cy, iconHalf, corner * 0.7f, circle, pFill)
            }

            // auto-attack flash (the Interact button, and Attack itself), on/off every 0.4 s
            if (autoAttack && (b.fx == "interact" || (b.k == "spell" && b.id == ATTACK_SPELL))) {
                val phase = now % (2 * FLASH_MS)
                if (phase < FLASH_MS) {
                    pFill.color = Color.argb(110, 255, 20, 10)
                    shape(c, cx, cy, iconHalf, corner * 0.7f, circle, pFill)
                }
                next = min(next, FLASH_MS - phase % FLASH_MS)
            }

            // real sweep: a dark pie over the remaining time, clockwise from 12 o'clock (issue 720 LAYER 2, over whatever layer 1 is); the
            // light line on its moving edge on a not-usable (grey) icon whose OWN cooldown it is
            if (sweep > 0f) {
                pFill.color = SWEEP
                val start = -90f + 360f * (1f - sweep)
                val edge = CoolingLook.edge(!usable && !mana, own)
                if (circle) {
                    rect.set(cx - iconHalf, cy - iconHalf, cx + iconHalf, cy + iconHalf)
                    c.drawArc(rect, start, 360f * sweep, true, pFill)
                    if (edge) HoldArt.cdEdge(c, cx, cy, iconHalf, sweep, 2f * iconHalf)
                } else {
                    c.save()
                    c.clipRect(cx - iconHalf, cy - iconHalf, cx + iconHalf, cy + iconHalf)
                    val r = iconHalf * 1.45f
                    rect.set(cx - r, cy - r, cx + r, cy + r)
                    c.drawArc(rect, start, 360f * sweep, true, pFill)
                    if (edge) HoldArt.cdEdge(c, cx, cy, r, sweep, 2f * iconHalf)
                    c.restore()
                }
            }
            // estimate: a DASHED pale arc, deliberately unlike the real sweep
            if (est > 0f) {
                pDash.color = ESTIMATE
                pDash.strokeWidth = 1.6f * k
                val r = iconHalf * 0.74f
                rect.set(cx - r, cy - r, cx + r, cy + r)
                c.drawArc(rect, -90f + 360f * (1f - est), 360f * est, false, pDash)
            }
            // cooldown numbers: the seconds in the middle of the icon, white over a dark edge, sized from the icon
            if (cdWords != null) {
                pCdn.textSize = iconHalf * 0.9f
                pCdnEdge.textSize = pCdn.textSize
                pCdnEdge.strokeWidth = iconHalf * 0.16f
                val y = cy - (pCdn.ascent() + pCdn.descent()) / 2f
                c.drawText(cdWords, cx, y, pCdnEdge)
                c.drawText(cdWords, cx, y, pCdn)
            }
        }

        // ---- the D-pad toolbar's pictures (host-driven, PadMap m29): under the ring and the glyph badge
        if (b != null && b.wheel) UiKit.miniWheel(c, cx, cy, size * 0.4f)
        // hold to talk: while held (or working, or with no voice) the big microphone stands in the Chat picture's place
        val talkNow = if (b?.talk == true) talk else null
        if (talkNow != null && talkNow.mode != TalkFace.Mode.READY) next = min(next, drawTalkBig(c, cx, cy, size, talkNow, now))
        b?.kit?.takeIf { talkNow == null || talkNow.mode == TalkFace.Mode.READY }?.let { name ->
            val bmp = if (b.kitCut) swirlCut(name) else UiKit.tex(name)
            if (bmp != null) {
                val hs = size * b.kitScale / 2f
                val ar = bmp.width.toFloat() / bmp.height
                val hw = if (ar >= 1f) hs else hs * ar; val hh = if (ar >= 1f) hs / ar else hs
                rect.set(cx - hw, cy - hh, cx + hw, cy + hh)
                if (b.kitRot != 0f) { c.save(); c.rotate(b.kitRot, cx, cy) }
                val pa = pArt.alpha
                if (b.kitAlpha < 255) pArt.alpha = b.kitAlpha
                c.drawBitmap(bmp, null, rect, pArt)
                pArt.alpha = pa
                if (b.kitRot != 0f) c.restore()
            }
        }

        // ---- press flash: a quick bright wash over the face of the button
        if (flash > 0f) {
            pFill.color = Color.argb((flash * 120f).toInt(), 255, 246, 220)
            shape(c, cx, cy, iconHalf, if (ringNormal != null) 0f else corner * 0.7f, circle, pFill)
        }

        // ---- ring (NormalTexture / PushedTexture / disabled), equipped, checked
        if (ringNormal != null) {
            val ring = when {
                pressed -> fr.pressed
                empty && !enabled -> fr.disabled
                else -> null
            } ?: ringNormal
            drawCentered(c, ring, cx, cy, sizeU, sizeU)
            if (flash > 0f) fr.hover?.let { drawCentered(c, it, cx, cy, sizeU, sizeU, (flash * 255f).toInt()) }
        } else {
            pStroke.strokeWidth = 1.1f * k
            pStroke.color = when {
                pressed -> RING_PRESSED
                empty && !enabled -> RING_OFF
                else -> Theme.bronze
            }
            shape(c, cx, cy, half - 0.55f * k, corner, circle, pStroke)
            if (flash > 0f) {
                pStroke.color = withAlpha(RING_PRESSED, (flash * 255f).toInt())
                pStroke.strokeWidth = 1.8f * k
                shape(c, cx, cy, half + 0.4f * k, corner, circle, pStroke)
            }
        }
        if (st != null && !empty) {
            if (st.eq == 1) {
                val bd = fr.border
                if (bd != null) drawCentered(c, bd, cx, cy, sizeU, sizeU, 89, cfEquipped)
                else {
                    pStroke.color = Color.argb(150, 0, 255, 0); pStroke.strokeWidth = 1.4f * k
                    shape(c, cx, cy, half - 1.8f * k, corner, circle, pStroke)
                }
            }
            if (st.chk == 1 || castHere) checkedRing(c, fr, cx, cy, sizeU, half, corner, circle)
            if (glowing) {
                val hv = fr.hover
                if (hv != null) drawCentered(c, hv, cx, cy, sizeU, sizeU, (pulse * 255f).toInt())
                else {
                    pStroke.color = Color.argb((pulse * 255f).toInt(), 255, 226, 110)
                    pStroke.strokeWidth = 1.6f * k
                    shape(c, cx, cy, half + 0.6f * k, corner * 1.1f, circle, pStroke)
                }
            }
            // count: white, bold, black outline, bottom-right
            st.countText?.let { t ->
                val x = cx + half - 5f * k
                val y = cy + half - 5f * k
                c.drawText(Tr.t(t), x, y, pCountEdge)
                c.drawText(Tr.t(t), x, y, pCount)
            }
        }

        // ---- glyph badge, 15 units, top-right (squares (+11.5,+11.5), circles (+11.5,+8.5))
        val gx = cx + 11.5f * k
        val gy = cy - (if (circle) 8.5f else 11.5f) * k
        // RED GLYPH (the user, 2026-11-07: "When something is out of range or there's not enough mana the glyph text should be red"):
        // out of range (r 0) only: the user's ruling 2026-11-10 ("Red for range only") - not enough mana shows the game's blue icon tint alone
        val outOfRange = st != null && !empty && st.r == 0
        // a collapsed bar hides its prompts (mainactionbarframe.lua HideButtonIcons)
        if (!(drawCollapsed && keyText == null) && b?.noBadge != true) drawGlyphBadge(c, gx, gy, pos, keyText, outOfRange, pressed)
        // the companion mark: a small gold "two screens" tag in the lower-left corner (the slot drives the bottom screen)
        // PadMap m188: our overlay over the player's own macro takes that corner (the two never meet: an overlay is not a DS Bar slot)
        // m188 review: not over a picture that is not the game's slot's at all (Party mode's strip, the DS WoW toolbar's room bar /
        // its page arrows): the press goes to Party mode / the room there, never to the slot's macro or our overlay on it
        val over = memKey >= 0 && overMacro?.contains(memKey) == true && !(drawCollapsed && keyText == null) && overSlotDrawn(b)
        if (over) UiKit.overMark(c, cx - iconHalf * 0.62f, cy + iconHalf * 0.62f, iconHalf * 0.36f)
        else if (b != null && b.swapped && !(drawCollapsed && keyText == null)) drawSwapMark(c, cx - iconHalf * 0.62f, cy + iconHalf * 0.62f, iconHalf * 0.34f)
        else if (b != null && b.ds) drawDsMark(c, cx - iconHalf * 0.62f, cy + iconHalf * 0.62f, iconHalf * 0.34f)
        // #471 the rank badge, top LEFT (the glyph is top right, a reagent count bottom right, the DS mark a macro's): a ranked spell only
        if (b != null && !empty && (b.k == "spell" || isRadialCmd(b)) && !(drawCollapsed && keyText == null)) SpellRanks.of(if (b.rk > 0) b.rk else b.id)?.let { rb ->
            rect.set(cx - iconHalf, cy - iconHalf, cx + iconHalf, cy + iconHalf)
            UiKit.spellRank(c, rect, rb)
        }
        if (talkNow != null && talkNow.mode == TalkFace.Mode.READY) drawTalkBadge(c, cx, cy, iconHalf, talkNow)
        return next
    }

    /**
     * A sweep redraws the whole view, and the game runs on the same SoC: about one degree per
     * redraw, never faster than 30 fps (only the short layer-switch glows and the press flash use
     * the animation clock).
     */
    private fun sweepFrameMs(durS: Double): Long = (durS * 1000.0 / 360.0).toLong().coerceIn(33L, 500L)

    private fun shape(c: Canvas, cx: Float, cy: Float, half: Float, corner: Float, circle: Boolean, p: Paint) {
        if (circle) c.drawCircle(cx, cy, half, p)
        else c.drawRoundRect(cx - half, cy - half, cx + half, cy + half, corner, corner, p)
    }

    private fun drawMask(c: Canvas, m: Bitmap?, cx: Float, cy: Float, color: Int) {
        m ?: return
        pMask.color = color
        c.drawBitmap(m, cx - m.width / 2f, cy - m.height / 2f, pMask)
    }

    private fun drawGlyphBadge(c: Canvas, gx: Float, gy: Float, pos: Int, keyText: String?,
                               outOfRange: Boolean, pressed: Boolean) {
        // the preset's real glyph tile, its disc BADGE_INK units across: pressed art while held,
        // Blizzard's Disabled art while out of range (the red tint only stands in until that art
        // is on the device)
        // the user's red (2026-11-07) over Blizzard's grey Disabled art: the slot's own glyph, tinted red while it cannot reach / be paid for
        if (keyText == null && pos < 8) {
            val a = (if (pressed) aGlyphP[pos] else null) ?: aGlyph[pos]
            if (a != null) {
                drawInk(c, if (outOfRange && !pressed) a.letterRed else a, gx, gy, BADGE_INK, 255)
                return
            }
        }
        val r = 7.5f * k
        // red is the letter's alone (the disc and its edge stay)
        pFill.color = BADGE
        c.drawCircle(gx, gy, r, pFill)
        pStroke.color = BADGE_EDGE
        pStroke.strokeWidth = 0.6f * k
        c.drawCircle(gx, gy, r, pStroke)
        val ink = if (outOfRange) GLYPH_RED else GLYPH_INK
        if (keyText != null) {
            if (keyText.isEmpty()) return
            pGlyph.color = ink
            val ts = pGlyph.textSize
            if (keyText.length > 1) pGlyph.textSize = ts * 0.75f
            c.drawText(Tr.t(keyText), gx, gy - (pGlyph.ascent() + pGlyph.descent()) / 2f, pGlyph)
            pGlyph.textSize = ts
            return
        }
        if (pos < 4) {
            // D-pad: an arrow
            pFill.color = ink
            c.save(); c.translate(gx, gy); c.scale(3.9f * k, 3.9f * k)
            c.drawPath(pathArrow[pos], pFill)
            c.restore()
            return
        }
        val face = pos - 4          // 0 left, 1 top, 2 right, 3 bottom
        if (preset == CastSettings.ButtonLayout.PLAYSTATION) {
            pStroke.color = ink
            val s = 3.4f * k
            pStroke.strokeWidth = 0.9f * k
            when (faceAct[face]) {    // f-abxy-split: the ACTION's shape (X square, Y triangle, B circle, A cross), wherever it sits
                0 -> c.drawRect(gx - s * 0.8f, gy - s * 0.8f, gx + s * 0.8f, gy + s * 0.8f, pStroke)   // square
                1 -> {                                                                                // triangle
                    c.save(); c.translate(gx, gy + 0.3f * k); c.scale(s, s)
                    pStroke.strokeWidth = 0.9f / 3.4f
                    c.drawPath(pathPsTri, pStroke)
                    c.restore()
                }
                2 -> c.drawCircle(gx, gy, s * 0.9f, pStroke)                                          // circle
                else -> {                                                                             // cross
                    val d = s * 0.8f
                    c.drawLine(gx - d, gy - d, gx + d, gy + d, pStroke)
                    c.drawLine(gx - d, gy + d, gx + d, gy - d, pStroke)
                }
            }
            return
        }
        pGlyph.color = ink
        c.drawText(Tr.t(faceLetters[face]), gx, gy - (pGlyph.ascent() + pGlyph.descent()) / 2f, pGlyph)
    }

    /** code-drawn stand-ins for atlas art we cannot load; r = the icon's half size */
    private fun drawSpecial(c: Canvas, kind: Int, cx: Float, cy: Float, r: Float, alpha: Float) {
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        c.save()
        c.translate(cx, cy)
        c.scale(r, r)
        when (kind) {
            SP_INSPECT -> {
                pStroke.color = withAlpha(Color.rgb(200, 190, 170), a)
                pStroke.strokeWidth = 0.1f
                c.drawCircle(0f, 0f, 0.5f, pStroke)
                c.drawLine(-0.8f, 0f, -0.26f, 0f, pStroke); c.drawLine(0.26f, 0f, 0.8f, 0f, pStroke)
                c.drawLine(0f, -0.8f, 0f, -0.26f, pStroke); c.drawLine(0f, 0.26f, 0f, 0.8f, pStroke)
            }
            SP_BACK -> {
                pFill.color = withAlpha(Color.rgb(150, 20, 16), a)
                c.drawCircle(0f, 0f, 0.86f, pFill)
                pStroke.color = withAlpha(Color.rgb(255, 210, 60), a)
                pStroke.strokeWidth = 0.2f
                c.drawLine(-0.42f, -0.42f, 0.42f, 0.42f, pStroke)
                c.drawLine(-0.42f, 0.42f, 0.42f, -0.42f, pStroke)
            }
            SP_JUMP -> {
                pFill.color = withAlpha(Color.rgb(240, 196, 40), a)
                c.drawPath(pathJumpTri, pFill)
                pStroke.color = withAlpha(Color.rgb(34, 26, 10), a)
                pStroke.strokeWidth = 0.075f
                c.drawPath(pathJumper, pStroke)
                pFill.color = pStroke.color
                c.drawCircle(0.06f, -0.3f, 0.075f, pFill)
            }
            SP_HAND -> {
                pFill.color = withAlpha(Color.rgb(226, 206, 160), a)
                c.drawPath(pathHand, pFill)
            }
            SP_LOOT -> {
                pFill.color = withAlpha(Color.rgb(176, 132, 70), a)
                c.drawPath(pathSack, pFill)
                pStroke.color = withAlpha(Color.rgb(255, 209, 0), a)
                pStroke.strokeWidth = 0.09f
                c.drawLine(-0.24f, -0.2f, 0.24f, -0.2f, pStroke)
            }
            SP_RETICLE_FRIENDLY, SP_RETICLE_HOSTILE, SP_SHORTCUTS -> {
                c.scale(1f / 9f, 1f / 9f)
                drawReticle(c, 0f, 0f, kind, a)
            }
            SP_STAR -> {
                pFill.color = withAlpha(Color.rgb(255, 214, 60), a)
                c.drawPath(pathStar, pFill)
            }
            SP_BANG -> {
                pFill.color = withAlpha(Theme.gold, a)
                c.drawRoundRect(-0.12f, -0.68f, 0.12f, 0.22f, 0.1f, 0.1f, pFill)
                c.drawCircle(0f, 0.5f, 0.13f, pFill)
            }
            SP_ARROW_L, SP_ARROW_U, SP_ARROW_R, SP_ARROW_D -> {
                pFill.color = withAlpha(Color.rgb(220, 205, 170), a)
                c.scale(0.55f, 0.55f)
                c.drawPath(pathArrow[kind - SP_ARROW_L], pFill)
            }
            else -> {
                pFill.color = withAlpha(Theme.bronze, a)
                c.rotate(45f)
                c.drawRect(-0.22f, -0.22f, 0.22f, 0.22f, pFill)
            }
        }
        c.restore()
    }

    /** a shoulder-badge icon in UNIT space: ring + four diamond ticks, or the shortcuts grid */
    private fun drawReticle(c: Canvas, x: Float, y: Float, kind: Int, a: Int) {
        if (kind == SP_SHORTCUTS) {
            pFill.color = withAlpha(Theme.gold, a)
            for (i in 0 until 4) {
                val dx = if (i % 2 == 0) -3.2f else 0.8f
                val dy = if (i < 2) -3.2f else 0.8f
                c.drawRoundRect(x + dx, y + dy, x + dx + 2.4f, y + dy + 2.4f, 0.6f, 0.6f, pFill)
            }
            return
        }
        val col = if (kind == SP_RETICLE_FRIENDLY) FRIENDLY else HOSTILE
        pFill.color = withAlpha(Color.rgb(58, 52, 46), a)
        c.drawCircle(x, y, 5.2f, pFill)
        pStroke.color = withAlpha(col, a)
        pStroke.strokeWidth = 1.5f
        c.drawCircle(x, y, 6.6f, pStroke)
        pFill.color = withAlpha(col, a)
        for (i in 0 until 4) {
            c.save()
            c.translate(x, y)
            c.rotate(90f * i)
            c.translate(0f, -6.6f)
            c.rotate(45f)
            c.drawRect(-1.3f, -1.3f, 1.3f, 1.3f, pFill)
            c.restore()
        }
    }

    private fun badgeArt(kind: Int): Art? = when (kind) {
        SP_RETICLE_FRIENDLY -> aBadgeFr
        SP_RETICLE_HOSTILE -> aBadgeHo
        else -> aBadgeSc
    }

    /**
     * The targeting badges above the diamonds (PageUnit LeftShoulderBackground / Right...): plates
     * at native atlas size 50x45 units, BOTTOMRIGHT at (-108,+42) and BOTTOMLEFT at (+108,+42) from
     * the bar centre, the layer's icon centred on each and the -pressed overlay while held.
     */
    // =================================================================== the class-only radial

    /**
     * UI Art's LOOK 1 (user pick 2026-09-28): the game's radial over the held side's group. The room goes to
     * 35 % (65 % black over it); Blizzard's ring 512 px across (room at 1240 wide); eight places on a 168 px
     * circle, the first at the top, clockwise; backdrop + normal frame 157 px + the icon cut round at 98 px;
     * the right stick's place gets the selected frame + highlight and its name in the middle; a lit entry
     * (pet mode on / pet spell autocasting) wears a 4 px gold ring 112 px across; empty places at 45 %.
     * Display only: a touch does nothing (several of these actions are protected; tap-to-fire is parked).
     */
    private fun drawRadial(c: Canvas, r: Radial, cx: Float, cy: Float, vw: Float, vh: Float, fitSc: Float = 0f) {
        // fitSc > 0: Home's wheel slot (f-class-radial rework): fitted to its box, no dimming of the page
        val sc = if (fitSc > 0f) fitSc else vw / 1240f
        if (fitSc <= 0f) {
            pFill.color = Color.argb(166, 0, 0, 0)
            c.drawRect(0f, 0f, vw, vh, pFill)
        }
        aRadBase?.let { a -> val hw = 256f * sc; drawBox(c, a, cx - hw, cy - hw, cx + hw, cy + hw) }
        val slot = 157f * sc
        // b-class-radial-slots: only the places it has, evenly round the wheel; the stick points among those
        val pointed = pointedPlace(r)
        for (i in r.order) {
            val a = Math.toRadians(r.angle(i))
            val px = cx + (sin(a) * 168.0).toFloat() * sc
            val py = cy - (kotlin.math.cos(a) * 168.0).toFloat() * sc
            val has = r.has[i]
            val sel = has && i == pointed
            aRadBack?.let { b -> val bw = slot * 82f / 112f / 2f; val bh = slot * 84f / 112f / 2f
                drawBox(c, b, px - bw, py - bh, px + bw, py + bh, if (has) 255 else 115) }
            val frame = if (sel) aRadSel ?: aRadNormal else aRadNormal
            frame?.let { f -> val hw = slot / 2f; drawBox(c, f, px - hw, py - hw, px + hw, py + hw, if (has) 255 else 115) }
            // the icon sits ON the place's frame (its centre is solid), under the highlight
            if (has) {
                (iconReady[r.icons[i]] ?: run { requestIcon(r.icons[i]); null })?.let { bmp ->
                    val ir = 49f * sc
                    c.save()
                    litClip.reset(); litClip.addCircle(px, py, ir, Path.Direction.CW); c.clipPath(litClip)
                    val w = bmp.width.toFloat(); val hh = bmp.height.toFloat()
                    srcRect.set((w * 0.07f).toInt(), (hh * 0.07f).toInt(), (w * 0.93f).toInt(), (hh * 0.93f).toInt())
                    rect.set(px - ir, py - ir, px + ir, py + ir)
                    c.drawBitmap(bmp, srcRect, rect, pArt)
                    if (NoMana.has(r.ids[i])) UiKit.manaTint(c, rect)        // m71: the game's out-of-mana blue
                    c.restore()
                }
            }
            if (sel) aRadHi?.let { hl -> val hw = slot / 2f; drawBox(c, hl, px - hw, py - hw, px + hw, py + hw) }
            // #471: a ranked spell's badge, bottom left inside the round icon (its inscribed square: the key glyphs sit outside the icon)
            if (has) SpellRanks.of(r.ids[i])?.let { rb ->
                val q = 49f * sc * 0.74f
                rect.set(px - q, py - q, px + q, py + q)
                UiKit.spellRank(c, rect, rb, UiKit.RANK_BOTTOM_LEFT)
            }
            // pa1 / q62: a pet spell that may cast itself: the game's corners, the marching shine while it does (live: PetAuto, then
            // the layout's word); a command whose mode is on: the gold ring (UI Art)
            if (has && r.autoA[i]) UiKit.autoCastRing(c, px, py, 56f * sc, classAutoOn(r, i))
            else if (has && r.lit[i]) {
                pStroke.color = Theme.gold; pStroke.strokeWidth = 4f * sc
                c.drawCircle(px, py, 56f * sc, pStroke)
            }
            // ClassPetKeys (the user, 2026-11-16: "the glyph locations on this bar should match where they actually are on the
            // controller"): the button physically on this ability's spot, its glyph (the BUTTON GLYPHS set's picture of the action the
            // ABXY location puts there) on every slice that has one - pointing no longer matters - on the SAME side of the icon as
            // the spot (top: above, right: right ...); faint while a press would be refused
            val k = r.keys.indexOf(i)
            if (has && k >= 0) {
                val off = CLASS_KEY_OFF * sc
                val gx = px + off * CLASS_KEY_DX[k]; val gy = py + off * CLASS_KEY_DY[k]
                classKeyGlyph(c, ClassPetKeys.glyph(k, CastSettings.faceSwap), gx, gy, CLASS_KEY_GLYPH * sc,
                    if (previewPointed == null && classAutoRefusal(r, i) != null) 115 else 255)
            }
        }
        // a toggle's refusal (q62's words) in the middle for a moment, else the pointed place's name; never in a Settings preview
        val la = if (previewPointed == null) classLineAlpha() else 0f
        val line = classLine
        if (la > 0f && line != null) {
            val p = radialName ?: UiKit.bodyPaint(30f, Color.WHITE).also { it.textAlign = Paint.Align.CENTER; radialName = it }
            p.textSize = 30f * sc; p.alpha = (255 * la).toInt()
            c.drawText(Tr.t(line), cx, cy + p.textSize / 3f, p)
            p.alpha = 255
        } else if (pointed in 0..7) {
            val p = radialName ?: UiKit.bodyPaint(30f, Color.WHITE).also { it.textAlign = Paint.Align.CENTER; radialName = it }
            p.textSize = 30f * sc
            c.drawText(Tr.t(r.names[pointed] ?: ""), cx, cy + p.textSize / 3f, p)
        }
    }

    /** ClassPetKeys: a button's glyph [size] across at ([x], [y]): the game's face discs, the BUTTON GLYPHS set's */
    private fun classKeyGlyph(c: Canvas, name: String, x: Float, y: Float, size: Float, alpha: Int) = UiKit.pad(c, name, x, y, size, alpha)

    /** p-bars-grey (CastDiag): the layer on show's buttons with something on them that the add-on calls not enabled */
    private fun diagEOff(h: Hud): Int {
        val l = h.layers.getOrNull(layer) ?: return 0
        var n = 0
        for (b in l) if (b != null && !b.empty && !b.e) n++
        return n
    }
    /** p-bars-grey (CastDiag): the layer on show's states the add-on calls not usable (u = 0) */
    private fun diagUOff(): Int {
        if (!hasState || layer !in 0 until STATE_LAYERS) return 0
        var n = 0
        for (st in state[layer]) if (st.u == 0) n++
        return n
    }

    // ---------------------------------------------------------------- f-class-radial: the mirror on Home (HomeView's layer)

    /** the class radial the held chord opens in the game right now (LB+LT the left, RB+RT the right; not while a window has the pad) */
    private fun chordRadial(): Radial? {
        val h = hud ?: return null
        // a window owning the pad blocks the OPEN (noteClassRadial); once open the wheel holds the controller itself (b-class-takeover)
        return when (chordSide) { ClassChord.LEFT -> h.caL; ClassChord.RIGHT -> h.caR; else -> null }
    }
    /** Home's layer: the chord opened a radial (true) or closed it (false); main thread, on change */
    var onClassRadial: ((Boolean) -> Unit)? = null
    /** b-radial-exclusive: another overlay is up (the host's list): no class radial opens ([ClassChord.latch]) */
    var overlayOpen: (() -> Boolean)? = null
    /** b-class-radial-stick: the right stick moved while a class radial is open (Home redraws its class layer) */
    var onClassStick: (() -> Unit)? = null
    /** b-class-radial-stick: a WCLOG line per chord (opened, or held but blocked), with the host's state ([String] = its words) */
    var onClassChordLog: ((String) -> Unit)? = null
    private var chordLogged = ClassChord.NONE
    /** the side the class radial opened on (ClassChord), latched while its chord is held */
    private val classFlow = ClassChord.Flow()
    private val chordSide get() = classFlow.side
    /** b-class-takeover: the app holds the controller for the class wheel (true) / lets it go (false); the host's guest "class" */
    var onClassHold: ((Boolean) -> Unit)? = null
    /** b-class-takeover: cast the class radial's cell [col] on the add-on's "classr" row (the host's tap) */
    var onClassPick: ((Int) -> Unit)? = null
    private var classHeld = false
    private var classLastPointed = -1
    private val freeLater = Runnable { freeClass() }
    /** the last change of LB / LT / RB / RT (elapsedRealtime) */
    private var shoulderAt = 0L
    /** b-class-free-gap (the user 2026-11-10: "when opening my left class radial its locking up my right stick inputs until I press the
     *  radial open again"): the left chord is LB + LT, the game's Ctrl + Shift here, and the free went out the moment the chord was let
     *  go - inside the tap-timing rule's window (no tap within ~150 ms of a controller change), where the click can be lost; nothing
     *  sent it again, so the add-on's stick catch kept the right stick until the next open + close. Now the free waits out the gap
     *  (the host also checks it landed: [classHolding]) */
    private fun freeClass() {
        if (!classHeld || chordSide != ClassChord.NONE) return
        val wait = CLASS_TAP_GAP_MS - (SystemClock.elapsedRealtime() - shoulderAt)
        if (wait > 0) { removeCallbacks(freeLater); postDelayed(freeLater, wait); return }
        classHeld = false; onClassHold?.invoke(false)
    }
    /** b-game-wheel-shut: the cell that hides the game's own wheel (null = the add-on has none built) */
    fun gameWheelShutCol(): Int? = hud?.caGf
    /** the app holds the controller for a class wheel now (its free not sent yet) */
    fun classHolding(): Boolean = classHeld
    private fun tapOf(side: Int) = if (side == ClassChord.LEFT) HomeSettings.classTapL else HomeSettings.classTapR
    /** the side picks with A (Settings > Controller) - except on a class pet wheel with an ability on A's spot (ClassPetKeys.pickToggles,
     *  under the ABXY location): there A never casts and the pick is Release's (Hold: letting the chord go casts the pointed slice;
     *  Tap: the stick back in the middle) */
    private fun pickAOf(side: Int) = (if (side == ClassChord.LEFT) HomeSettings.classPickAL else HomeSettings.classPickAR) &&
        !ClassPetKeys.pickToggles(sideRadial(side)?.keys ?: NO_KEYS, CastSettings.faceSwap)
    private fun sideRadial(side: Int): Radial? = when (side) { ClassChord.LEFT -> hud?.caL; ClassChord.RIGHT -> hud?.caR; else -> null }
    /** the open side's radial and the place the stick points at in it now */
    private fun pointedNow(): Int = chordRadial()?.let { pointedPlace(it) } ?: -1
    /** an act of the flow: a pick taps its cell (read before the close: [r] is the side's radial), then the open state follows */
    private fun classAct(a: ClassChord.Flow.Act, r: Radial?) {
        if (a is ClassChord.Flow.Act.Pick) {
            val col = r?.cell?.getOrNull(a.place)
            android.util.Log.i("WCLOG", "class radial: cast place ${a.place + 1} -> classr ${col ?: "none"}")
            if (col != null) onClassPick?.invoke(col)
        }
        noteClassOpen()
    }
    /** the open state changed: Home's mirror, the controller's hold (its free waits for the stick to come back, as the item wheel's) */
    private fun noteClassOpen() {
        val open = chordRadial() != null
        // f-class-wheel-sticks: a stick held from before the open neither aims nor casts until back in the middle once
        if (open && !classOpen) { classAim.open(); classLastPointed = -1 }
        if (!open) classLine = null                                       // a refusal never outlives its wheel
        if (open != classOpen) { classOpen = open; onClassRadial?.invoke(open) }
        removeCallbacks(freeLater)
        if (open && !classHeld) { classHeld = true; onClassHold?.invoke(true) }
        if (!open && classHeld) {
            if (classAim.freeOk()) freeLater.run() else postDelayed(freeLater, CLASS_FREE_MS)
        }
        invalidate()
    }
    private var classOpen = false
    private fun noteClassRadial() {
        val blocked = overlayOpen?.invoke() == true || !barsUsable
        val raw0 = ClassChord.side(padLt, padRt, padLb, padRb)
        val r0 = chordRadial()
        val act = classFlow.chord(if (raw0 != ClassChord.NONE && (if (raw0 == ClassChord.LEFT) hud?.caL else hud?.caR) == null &&
            chordSide == ClassChord.NONE) ClassChord.NONE else raw0, blocked, ::tapOf, ::pickAOf, pointedNow())
        // the device log for the stick that turned the camera (the user, 1.0.9-test16): which chord, and what held the controller then
        val raw = ClassChord.side(padLt, padRt, padLb, padRb)
        if (raw != chordLogged) {
            chordLogged = raw
            if (raw != ClassChord.NONE) onClassChordLog?.invoke("chord ${if (raw == ClassChord.LEFT) "LB+LT" else "RB+RT"}: " +
                (if (chordSide == raw) "opened" else "not opened") + " (blocked=$blocked barsUsable=$barsUsable radial=${chordRadial() != null})")
        }
        classAct(act, r0)
    }
    /** the scale that fits the radial (its base art 512 units; places to 168 + 157 / 2) into a [vw] x [vh] box */
    private fun fitScale(vw: Float, vh: Float) = min(vw, vh) / 520f
    /** the radial's place centre in a [vw] x [vh] box (the same geometry [drawRadial] uses, fitted and centred) */
    private fun placeAt(r: Radial, i: Int, vw: Float, vh: Float, out: FloatArray) {
        val sc = fitScale(vw, vh)
        val a = Math.toRadians(r.angle(i))
        out[0] = vw / 2f + (sin(a) * 168.0).toFloat() * sc
        out[1] = vh / 2f - (kotlin.math.cos(a) * 168.0).toFloat() * sc
    }
    /** draw the open class radial fitted into a [vw] x [vh] box (Home's wheel slot); false = none open */
    fun drawClassRadial(c: Canvas, vw: Float, vh: Float, closing: Boolean = false): Boolean {
        // 1.0.9 (the user, a druid: "When the form bar slides out, It disappears instead of sliding back behind"): letting go of the
        // chord (a pick, B, a plain release) ends the game's radial BEFORE Home's slide-back runs, so the wheel had nothing to draw.
        // [closing]: Home's wheel is sliding back under the chat - the last radial drawn, frozen as it was, rides it out
        val r = chordRadial()?.also { lastClassRadial = it } ?: (if (closing) lastClassRadial else null) ?: return false
        drawRadial(c, r, vw / 2f, vh / 2f, vw, vh, fitScale(vw, vh))
        return true
    }
    /** the class radial last drawn by [drawClassRadial] (for its slide-back after the chord is let go) */
    private var lastClassRadial: Radial? = null
    /** the chord's side now: true = LB + LT (the left radial), false = RB + RT */
    fun classRadialLeft(): Boolean = chordSide != ClassChord.RIGHT
    /** the place under ([x], [y]) in that canvas: 0..7, or -1 (none, or an empty place) */
    fun classRadialHit(x: Float, y: Float, vw: Float, vh: Float): Int {
        val r = chordRadial() ?: return -1
        val half = 157f * fitScale(vw, vh) / 2f
        val pt = FloatArray(2)
        for (i in 0 until 8) {
            if (!r.has[i]) continue
            placeAt(r, i, vw, vh, pt)
            if (kotlin.math.abs(x - pt[0]) <= half && kotlin.math.abs(y - pt[1]) <= half) return i
        }
        return -1
    }
    /** place [i]'s cell on the add-on's "classr" row: its cast / pet action, or with [auto] its autocast toggle; null = none */
    fun classRadialCell(i: Int, auto: Boolean): Int? {
        val r = chordRadial() ?: return null
        if (i !in 0..7) return null
        // q62: Home's long press: the flip shows at once (review: only when a cell will really be tapped); the buttons' answers when
        // it cannot be (ClassPetKeys: the same toggle by touch or by button)
        if (auto && r.has[i] && r.autoA[i]) {
            classAutoRefusal(r, i)?.let { classSay(it); return null }
            classAutoPressed(r, i)
        }
        return if (auto) r.auto[i] else r.cell[i]
    }

    /** pa1 / q62: place [i] of [r] casts itself, as shown now: a press not yet answered or the pet's live document (PetAuto), else the
     *  class layout's word */
    private fun classAutoOn(r: Radial, i: Int): Boolean =
        r.slot[i].takeIf { it in 1..10 }?.let { PetAuto.on(it, r.names[i], SystemClock.uptimeMillis()) } ?: r.autoOn[i]

    private fun classAutoPressed(r: Radial, i: Int) {
        val s = r.slot[i].takeIf { it in 1..10 } ?: return
        // review: the flip on THIS spell's slot (by its name), never on another pet's ability that now sits in the slot
        val at = PetAuto.find(s, r.names[i])?.slot ?: (if (PetAuto.has(s)) return else s)
        PetAuto.pressed(at, classAutoOn(r, i), SystemClock.uptimeMillis())
        invalidate(); onClassStick?.invoke()
    }

    /** pa1 / q62: place [p]'s autocast toggled on the open class wheel - its button (ClassPetKeys: the one on its spot) or, on a wheel
     *  with no pet ability of its own, X on the pointed place - through its classr autocast cell (16-23); the wheel stays open */
    private fun classAutoToggle(r: Radial?, p: Int) {
        if (r == null || p !in 0..7 || !r.has[p] || !r.autoA[p]) return
        val col = r.auto[p]
        android.util.Log.i("WCLOG", "class radial: autocast place ${p + 1} -> classr ${col ?: "none"}")
        classAutoRefusal(r, p)?.let { classSay(it); return }
        if (col == null) return
        classAutoPressed(r, p)
        onClassPick?.invoke(col)
    }

    /** q62's answers, as the pet's own wheel gives them (TargetRadialView.toggle): a PetAuto document newer than the wheel's layout says
     *  the pet is gone or dead ("Not available here"), or no longer has the ability (another pet); no toggle cell built for it (a fight
     *  changed the pet: "Not in combat"). Null = place [i] can be toggled */
    private fun classAutoRefusal(r: Radial, i: Int): String? {
        if (PetAuto.gone(r.at)) return "Not available here"
        val lost = r.slot[i] in 1..10 && PetAuto.lost(r.slot[i], r.names[i], r.at)
        if (lost || r.auto[i] == null) return if (PetAuto.fight) "Not in combat" else "Not available here"
        return null
    }

    /** a toggle's refusal in the wheel's middle (in place of the pointed name): HomePauseView's line, its time and its fade */
    private var classLine: String? = null
    private var classLineAt = 0L
    private fun classSay(s: String) { classLine = s; classLineAt = SystemClock.uptimeMillis(); invalidate(); onClassStick?.invoke() }
    /** the refusal's alpha now (0..1), 0 = none showing */
    private fun classLineAlpha(now: Long = SystemClock.uptimeMillis()): Float {
        if (classLine == null) return 0f
        val t = now - classLineAt
        if (t < 0L || t > HomePauseView.LINE_MS + HomePauseView.LINE_FADE_MS) { classLine = null; return 0f }
        return if (t <= HomePauseView.LINE_MS) 1f else 1f - (t - HomePauseView.LINE_MS).toFloat() / HomePauseView.LINE_FADE_MS
    }

    /** a class wheel is open now: its guest keeps the eight buttons from the game and the presses are the wheel's (the D-pad does
     *  nothing there), so Home's Party mode box must not move on the D-pad meanwhile */
    fun classRadialOpen(): Boolean = chordRadial() != null
    /** the open class wheel's B (PadInput SLOT_FACE_RIGHT, wherever the ABXY location puts it) is the toggle of the pet ability on its
     *  spot (ClassPetKeys.backToggles), not back: Home's B leaves it alone */
    fun classBToggles(): Boolean = ClassPetKeys.backToggles(chordRadial()?.keys ?: NO_KEYS, CastSettings.faceSwap)

    /** the open class wheel shows a marching autocast shine or a refusal's fade (Home's layer keeps redrawing it) */
    fun classRadialLive(): Boolean = chordRadial()?.let { radialLive(it) } == true
    private fun radialLive(r: Radial): Boolean =
        (0 until 8).any { r.has[it] && r.autoA[it] && classAutoOn(r, it) } || PetAuto.waiting(SystemClock.uptimeMillis()) ||
            classLineAlpha() > 0f
    /** a class radial exists for that chord (Home's hint while a module holds the controller) */
    fun hasClassRadial(left: Boolean): Boolean = (if (left) hud?.caL else hud?.caR) != null

    /** f-chord-icons: the buttons wearing the radial icon now (ClassChord.iconsOn); none while a window has the pad */
    private fun chordIconsOn(): Int {
        val h = hud ?: return 0
        if (!barsUsable) return 0
        return ClassChord.iconsOn(padLt, padRt, padLb, padRb, h.caL != null, h.caR != null)
    }
    /** that side's radial icon, loaded (null = none, or still loading: the normal icon shows meanwhile) */
    private fun chordIcon(left: Boolean): Bitmap? {
        val r = (if (left) hud?.caL else hud?.caR) ?: return null
        val id = ClassChord.iconOf(r.has, r.icons, r.lit)
        if (id <= 0) return null
        return iconReady[id] ?: run { requestIcon(id); null }
    }
    /** the icon in a circle of radius [ir] at ([cx], [cy]) with a gold edge (the radial's own look) */

    private fun drawChordIcon(c: Canvas, bmp: Bitmap, cx: Float, cy: Float, ir: Float, alpha: Int = 255) {
        c.save()
        litClip.reset(); litClip.addCircle(cx, cy, ir, Path.Direction.CW); c.clipPath(litClip)
        val w = bmp.width.toFloat(); val hh = bmp.height.toFloat()
        srcRect.set((w * 0.07f).toInt(), (hh * 0.07f).toInt(), (w * 0.93f).toInt(), (hh * 0.93f).toInt())
        rect.set(cx - ir, cy - ir, cx + ir, cy + ir)
        val a0 = pArt.alpha; pArt.alpha = alpha
        c.drawBitmap(bmp, srcRect, rect, pArt)
        pArt.alpha = a0
        c.restore()
        pStroke.color = withAlpha(Theme.gold, alpha); pStroke.strokeWidth = ir * 0.14f
        c.drawCircle(cx, cy, ir, pStroke)
    }
    private var radialName: Paint? = null

    // =================================================================== the Home page's bars band

    /** 0 = ROW, 1 = TAKEOVER, in between while Home animates the view's height between the two */
    private fun bandT(): Float = if (layout == Layout.DIAMONDS) 1f
        else ((bandH() - BAND_ROW_H) / (BAND_TAKE_H - BAND_ROW_H)).coerceIn(0f, 1f)
    /** b-cast-bar-size: the buttons' own height (the view less the cast bar's room) */
    private fun bandH(): Float = height - stripH() - topPx()

    /** frame px -> view px: ROW / TAKEOVER scale by width; DIAMONDS scales the TAKEOVER band uniformly and centres it */
    private fun bandScale(): Float = if (layout == Layout.DIAMONDS) bandH() / BAND_TAKE_H else width / FRAME_W

    /** DIAMONDS: the trigger strip's height at the bottom of the view (0 when off); the diamonds fit above it */
    private fun stripH(): Float = if (bottomLine && !castTop) CastBarPlace.REST_STRIP * width / FRAME_W else 0f   // the bar's strip at rest
    /** b-cast-bar-size: in a fight the buttons sit just under the top-edge cast bar (the LB / RB plates stay in their corners) */
    private fun topPx(): Float = if (bottomLine && castTop) CastBarPlace.TOP_STRIP * width / FRAME_W else 0f
    private fun bandXo(): Float = 0f
    private fun bandYo(): Float = topPx()
    /** DIAMONDS: each group grows around its own centre (D-pad x 333, face x 888 in frame px), placed by width */
    private fun groupCx(pos: Int) = if (pos < 4) 333f else 888f

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** slot [pos]'s box in view px for the current band: (centre x, centre y, side) into [out] */
    private fun bandSlot(pos: Int, out: FloatArray) {
        val t = bandT()
        val sx = bandScale(); val xo = bandXo(); val yo = bandYo()
        CastBarPlace.slot(pos, layout == Layout.DIAMONDS, t, sx, xo, yo, width.toFloat(), out)
    }
    private val bandBox = FloatArray(3)
    private val roomFromBox = FloatArray(3)

    /** feat/app-wings: one of the band's 8 slots ([drawBand]'s own body, shared with the top screen's Wings: [drawWing]); the next
     *  redraw delay; [slotFlashing] set when its press flash runs */
    private var slotFlashing = false
    private fun drawBandSlot(c: Canvas, h: Hud, pos: Int, li: Int, now: Long): Long {
        var next = Long.MAX_VALUE
        val src = srcOf[pos]
        // in a fight a D-pad In-combat spell beats DS Forever's layout picture (that press casts it)
        // PARTY MODE first (PARTY_BUILD.md 4.3): its pictures beat every other override while it is on
        val fb = partyOverride(h, src) ?: swapOverride(li, src) ?: dpadFightOverride(li, src) ?: roomOverride(li, src) ?: fightOverride(li, src) ?: trigFightOverride(li, src) ?: commandOverride(li, src) ?: fishOverride(li, src)
        if (fb != null && fb.icon > 0 && fb.shader == null) resolve(fb, pos >= 4)   // built now, at this frame's scale
        val b = fb ?: h.layers[li][src]
        val st = if (fb == null && li < STATE_LAYERS && hasState) state[li][h.indexOfPos[li][src]] else fightStateOf(fb, src)
        // round 1533 (D3): a hold fired at its fill is UP for the game while still held - drawn as the game has it (popped up)
        val pressed = !quietPresses && ((pos == pressedPos && now < pressedUntilMs) || ((held and (1 shl src)) != 0 && !HoldCast.forced(src + 1)))
        val since = now - pressAtMs[src]
        val flash = if (!quietPresses && since >= 0L && since < PRESS_FLASH_MS) 1f - since.toFloat() / PRESS_FLASH_MS else 0f
        if (flash > 0f) slotFlashing = true
        bandSlot(pos, bandBox)
        val circle = pos >= 4
        val scale = bandBox[2] / ((if (circle) 38f else 40f) * k)
        // fix round 1: the toolbar's Left / Right picture in motion (a swap slides it in from the other slot, a change cross-fades)
        val rk = if (fb != null && fb === roomBtns.getOrNull(src) && (src == 0 || src == 2)) roomMotionK(now) else null
        var cx = bandBox[0]; var cy = bandBox[1]
        if (rk != null) {
            next = 0L
            if (roomSwap) { bandSlot(2 - pos, roomFromBox); cx = lerp(roomFromBox[0], cx, rk); cy = lerp(roomFromBox[1], cy, rk) }
            else roomPrev[src]?.let { pb ->
                val ps = c.save(); c.translate(cx, cy); c.scale(scale, scale)
                c.saveLayerAlpha(-60f * k, -60f * k, 60f * k, 60f * k, (255 * (1f - rk)).toInt())
                drawSlot(c, pos, 0f, 0f, circle, pb, fightStateOf(pb, src), -1, now, false, 0f, null, -1f)
                c.restoreToCount(ps)
            }
        }
        val slotSave = c.save()
        c.translate(cx, cy)
        c.scale(scale, scale)
        if (rk != null && !roomSwap) c.saveLayerAlpha(-60f * k, -60f * k, 60f * k, 60f * k, (255 * rk).toInt())
        if (fb != null && fb.drawAlpha < 255) c.saveLayerAlpha(-60f * k, -60f * k, 60f * k, 60f * k, fb.drawAlpha)
        // round 1533 (the user on test 1532: "When using hold to cast it will show the button glyph as red if the original spell was not
        // usable, I want that to also shift with the ability that its showing casting so its not confusing"): under a takeover the tap's
        // slot says nothing of its own - no proc halo round the hold's face, no count, its glyph in the HOLD spell's range (the takeover's
        // face drawn over it has the rest: the hold spell's icon, shade and glyph)
        val over = takeoverStateOver(src, li, now)
        val stDraw = if (over != null) tapUnder.also { it.copyFrom(st); it.gl = 0; it.r = over.r; it.countText = null } else st
        // feat/hold-morph: the TAP spell's art shrinks and fades as the hold spell's grows into the big face, and comes back with it
        val tm = tapMorph(src, li, now)
        val tapSave = if (tm > 0.001f) c.save() else -1
        if (tm > 0.001f) {
            val ts = HoldMorph.tapScale(tm); c.scale(ts, ts)
            if (tm >= 0.999f) c.clipRect(0f, 0f, 0f, 0f)                                       // all gone: drawn into nothing
            else c.saveLayerAlpha(-60f * k, -60f * k, 60f * k, 60f * k, (255 * HoldMorph.tapAlpha(tm)).toInt())
        }
        // the 1636 fix: Home's band is a place too (its own alert by place and side; it used to fall back to the by-spell list, which
        // lit every button showing a spell some other place's hold had an alert on)
        alertSet = if (li < STATE_LAYERS) li + 1 else 0; pos0 = src
        next = min(next, drawSlot(c, pos, 0f, 0f, circle, b, stDraw,
            if (li < STATE_LAYERS) li * 8 + src else -1, now, pressed, flash, null,
            slotFightCd(li, src, fb, now)))                               // tcd1: a trigger layer's own (trigcd) too
        alertSet = 0
        if (tapSave >= 0) c.restoreToCount(tapSave)
        next = min(next, drawTakeover(c, pos, src, li, circle, now))     // m195: a fired hold has the big face until its GCD ends
        next = min(next, drawHold(c, pos, src, li, circle, b, now))         // m190 / m195: the hold spell's badge, its charge ring
        c.restoreToCount(slotSave)
        return next
    }

    /**
     * SPEC part 5: the 8 slots at their table positions, each drawn by [drawSlot] at the fixed [BAND_K]
     * scale with the canvas scaled to its box, and the LB / RB plates. No label, page chips, legend or
     * trigger glyphs (the user: only LB and RB). Layers, collapse and presses behave as in the room.
     */
    private fun drawBand(c: Canvas, h: Hud, now: Long): Long {
        var next = Long.MAX_VALUE
        val li = layer
        var flashing = false
        slotFlashing = false
        for (pos in 0 until 8) next = min(next, drawBandSlot(c, h, pos, li, now))
        if (slotFlashing) flashing = true
        // Edit Home: the L / R plates (and their bumper glyphs) and the ZL / ZR chips fade out with the chrome, at 0 not drawn at all
        val plateA = (platesAlpha * 255f + 0.5f).toInt()
        val plateSave = if (plateA in 1..254) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), plateA) else c.save()
        if (plateA > 0) for (side in 0..1) drawBandPlate(c, h, side)
        // Party mode: the ZL / ZR trigger PLATES (v13) in place of today's trigger words
        if (plateA > 0) {
            if (partyStrip && layout == Layout.DIAMONDS) drawPartyPlates(c)
            else if (triggerStrip && layout == Layout.DIAMONDS) next = min(next, drawTriggerStrip(c, now))
        }
        c.restoreToCount(plateSave)
        if (bottomLine && !lineAway) next = min(next, drawSwingLine(c, now))      // (the fight strip carries it: [lineAway])
        val focusLeft = FOCUS_MS - (now - focusAtMs)
        if (focusLeft > 0 || flashing) next = 0
        if (pressedPos >= 0 && now < pressedUntilMs) next = min(next, pressedUntilMs - now)
        return next
    }

    /** the band's L / R plate [side] (0 = L) and (Diamonds' trigger strip) its bumper glyph ([drawBand]'s, shared with [drawWing]) */
    private fun drawBandPlate(c: Canvas, h: Hud, side: Int) {
        plateAt(side, plateBuf)
        val px = plateBuf[0]; val py = plateBuf[1]; val unit = plateBuf[2]
        drawPlate(c, h, side, px, py, unit)
        if (layout == Layout.DIAMONDS && triggerStrip) {
            // the bumper's own glyph at the plate's inner bottom corner (section 5): LB (right - 10, bottom - 9)
            val ps = width / FRAME_W
            val half = 19.5f * unit
            val pb = py + 15.5f * unit
            val gx = if (side == 0) px + half - 10f * ps else px - half + 10f * ps
            UiKit.pad(c, if (side == 0) "${padSet()}_lshoulder" else "${padSet()}_rshoulder", gx, pb - 9f * ps, BUMPER_GLYPH * ps)
        }
    }

    // ================================================================ feat/app-wings: THE BAND'S PIECES ON THE TOP SCREEN (TopWings)
    /**
     * THE APP DRAWS BOTH HALVES (the user, 2026-12-05: "I want the icons to literally look like they shift from the exact spots and size
     * of the bottom screen to the top"; the pick "App draws both"): the top screen's Wings are THIS view's pieces - the D-pad's and the
     * faces' diamonds (slots 0-3 / 4-7, [drawBandSlot]), the L / R plates ([drawBandPlate]) and the ZL / ZR chips (Party mode: its trigger
     * plates) - painted into the top layer's canvas by the same code, bitmaps and state as the band itself (the cooldown sweeps and
     * numbers, the proc glow, range red, the charge ring, the hold-cast takeover, the badges, usable / dim, presses). [wingSrc] = a
     * piece's box on the band at rest (this view's px, the room its glow and badges draw into); [drawWing] maps that box onto [dst] at
     * ONE scale (no stretch) and paints it. Draw only, main thread; the next redraw's delay as [drawBand]'s (0 = every frame,
     * Long.MAX_VALUE = nothing runs)
     */
    fun wingSrc(p: WingsPlan.Piece, out: RectF): Boolean {
        if (hud == null || layout == Layout.FULL || width <= 0 || height <= 0) { out.setEmpty(); return false }
        when (p) {
            WingsPlan.Piece.DPAD, WingsPlan.Piece.FACE -> {
                val from = if (p == WingsPlan.Piece.DPAD) 0 else 4
                out.setEmpty()
                for (pos in from until from + 4) {
                    bandSlot(pos, bandBox)
                    // a slot's focus glow, its badges and the hold's big face reach past its box: 0.75 of its side each way
                    val r = bandBox[2] * WING_SLOT_REACH
                    if (out.isEmpty) out.set(bandBox[0] - r, bandBox[1] - r, bandBox[0] + r, bandBox[1] + r)
                    else out.union(bandBox[0] - r, bandBox[1] - r, bandBox[0] + r, bandBox[1] + r)
                }
            }
            WingsPlan.Piece.PLATE_L -> shoulderPlateRect(0, out)
            WingsPlan.Piece.PLATE_R -> shoulderPlateRect(1, out)
            WingsPlan.Piece.CHIP_L -> return triggerChipRect(0, out)
            WingsPlan.Piece.CHIP_R -> return triggerChipRect(1, out)
        }
        return !out.isEmpty
    }
    private val wingBox = RectF()
    /** feat/app-wings: a band slot's side (view px; the D-pad's first), 0 = no band now (TopWings.diamondScale) */
    fun wingSlotSide(): Float {
        if (hud == null || layout == Layout.FULL || width <= 0 || height <= 0) return 0f
        bandSlot(0, bandBox)
        return bandBox[2]
    }

    fun drawWing(c: Canvas, p: WingsPlan.Piece, dst: RectF, now: Long = SystemClock.elapsedRealtime()): Long {
        val h = hud ?: return Long.MAX_VALUE
        if (!wingSrc(p, wingBox) || dst.width() <= 0f || wingBox.width() <= 0f) return Long.MAX_VALUE
        fonts()
        val stale = CastStale.stale(now, lastRxMs, lastBeatMs)
        val empty = h.layers.all { l -> l.all { it == null || it.empty } }
        val grey = stale || (!h.ok && empty)
        drawCollapsed = collapsed()
        var next = Long.MAX_VALUE
        val save = c.save()
        try {
            c.translate(dst.left, dst.top)
            val sc = dst.width() / wingBox.width()
            c.scale(sc, sc)
            c.translate(-wingBox.left, -wingBox.top)
            if (grey) c.saveLayer(wingBox, pGrey)
            when (p) {
                WingsPlan.Piece.DPAD, WingsPlan.Piece.FACE -> {
                    val from = if (p == WingsPlan.Piece.DPAD) 0 else 4
                    val li = layer
                    slotFlashing = false
                    for (pos in from until from + 4) next = min(next, drawBandSlot(c, h, pos, li, now))
                    if (slotFlashing) next = 0L
                }
                WingsPlan.Piece.PLATE_L -> drawBandPlate(c, h, 0)
                WingsPlan.Piece.PLATE_R -> drawBandPlate(c, h, 1)
                WingsPlan.Piece.CHIP_L, WingsPlan.Piece.CHIP_R -> {
                    val left = p == WingsPlan.Piece.CHIP_L
                    if (partyStrip) drawPartyPlate(c, left) else drawWingChip(c, left)
                }
            }
        } finally { c.restoreToCount(save) }
        if (grey) return Long.MAX_VALUE                                      // a dead stream does not animate (as the band)
        if (FOCUS_MS - (now - focusAtMs) > 0) next = 0L
        if (pressedPos >= 0 && now < pressedUntilMs) next = min(next, pressedUntilMs - now)
        return next
    }

    /** one ZL / ZR chip at its rest spot under its bumper ([drawTriggerStrip]'s look), lit while held; on the top screen each chip stays
     *  its own piece (the band's both-held join into the middle is the band's alone) */
    private fun drawWingChip(c: Canvas, left: Boolean) {
        val ps = width / FRAME_W
        val cy = height - stripH() - TRIG_BOTTOM * ps
        val hw = TRIG_W * ps / 2f; val hh = TRIG_H * ps / 2f
        val cx = if (left) TRIG_X * ps else width - TRIG_X * ps
        val on = chordIconsOn()
        chipRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        if (left) triggerOrIcon(c, "${padSet()}_ltrigger", !collapsed() && padLt, 255, if ((on and ClassChord.ICON_ZL) != 0) chordIcon(true) else null)
        else triggerOrIcon(c, "${padSet()}_rtrigger", !collapsed() && padRt, 255, if ((on and ClassChord.ICON_ZR) != 0) chordIcon(false) else null)
    }

    /**
     * feat/app-wings: the top layer redraws when the band would ([TopWings.poke]: a new document, a press, a held trigger - every
     * invalidate of this view), so the top screen's pieces show the same state the band does, in the same frame
     */
    // (the one invalidate override is at the top of the class: the lab's count, then TopWings.poke)

    /** the band's L / R shoulder plate [side] (0 = L): (centre x, centre y, scale of its 39 x 31 unit plate) in view px into [out] */
    private fun plateAt(side: Int, out: FloatArray) {
        val t = bandT()
        val top = lerp(BAND_ROW_TOP, BAND_TAKE_TOP, t)
        val wFrame = lerp(118f, 124f, t)
        val hFrame = wFrame * 31f / 39f
        val cyFrame = lerp(64f, 16f + hFrame / 2f, t)
        if (layout == Layout.DIAMONDS) {
            // the plates stay in the top corners at ONE size, whatever the height (user, 17:44: the
            // bumpers shrinking at rest looked goofy): the takeover's size, by width
            val ps = width / FRAME_W
            val half = wFrame * ps / 2f
            out[0] = if (side == 0) 14f * ps + half else width - 14f * ps - half
            out[1] = (cyFrame - top) * ps; out[2] = wFrame * ps / 39f
        } else {
            val sx = bandScale()
            val left = lerp(if (side == 0) 16f else 1106f, if (side == 0) 14f else 1102f, t)
            out[0] = bandXo() + (left + wFrame / 2f) * sx; out[1] = bandYo() + (cyFrame - top) * sx; out[2] = wFrame * sx / 39f
        }
    }
    private val plateBuf = FloatArray(3)
    /** the off-device checks: plate [side]'s box (0 = L) in this view's px, with its bumper glyph's box (Diamonds' trigger strip) */
    fun shoulderPlateRect(side: Int, out: RectF) {
        plateAt(side, plateBuf)
        val px = plateBuf[0]; val py = plateBuf[1]; val unit = plateBuf[2]
        out.set(px - 19.5f * unit, py - 15.5f * unit, px + 19.5f * unit, py + 15.5f * unit)
        if (layout == Layout.DIAMONDS && triggerStrip) {
            // as drawBand lays it: centred (inner edge -+ 10, bottom - 9), BUMPER_GLYPH tall and wide at most
            val ps = width / FRAME_W
            val gx = if (side == 0) out.right - 10f * ps else out.left + 10f * ps
            val gy = out.bottom - 9f * ps
            val g = BUMPER_GLYPH * ps / 2f
            out.union(gx - g, gy - g, gx + g, gy + g)
        }
    }

    /** the off-device checks: the ZL / ZR chip [side]'s box (0 = ZL) at rest under its bumper in this view's px (Party mode: its trigger
     *  plate's), false (and [out] emptied) when the band draws none (the Thin row, no strip) */
    fun triggerChipRect(side: Int, out: RectF): Boolean {
        val ps = width / FRAME_W
        when {
            layout != Layout.DIAMONDS -> { out.setEmpty(); return false }
            partyStrip -> { val l = if (side == 0) 14f * ps else width - 140f * ps; out.set(l, partyPlateTop, l + 126f * ps, partyPlateTop + 78f * ps) }
            triggerStrip -> {
                val cy = height - stripH() - TRIG_BOTTOM * ps
                val cx = if (side == 0) TRIG_X * ps else width - TRIG_X * ps
                out.set(cx - TRIG_W * ps / 2f, cy - TRIG_H * ps / 2f, cx + TRIG_W * ps / 2f, cy + TRIG_H * ps / 2f)
            }
            else -> { out.setEmpty(); return false }
        }
        return true
    }

    /** the line along the bottom edge: the swing timer while a swing runs, the plain divider otherwise */
    /**
     * The triggers (see [triggerStrip]), UI Art's HARMONY_SPEC sections 2 + 5 (user picks 2026-10-01): ONE rule, the positions
     * follow the band's bottom, nothing shrinks. ZL / LT is the glyph alone (UiKit.triggerChip, no well; 84 x 56 box at 1240
     * wide) centred at (76, bottom - 60) under LB, ZR / RT at (w - 76, bottom - 60) under RB; one held = it lights in place.
     * Both held: a CROSS-FADE, no slide ("I want them to fade from their current spots and fade in to the middle"): the pair
     * under the bumpers fades out while the lit pair + the gold "+" fade in at (w/2 -+ 64, same y) / (w/2, y), FastOutSlowIn
     * on the alpha over 180 ms; let go = the same backwards in 150 ms.
     */
    private fun drawTriggerStrip(c: Canvas, now: Long): Long {
        val ps = width / FRAME_W
        noteJoin(now)
        val k = joinValue(now)
        val cy = height - stripH() - TRIG_BOTTOM * ps
        val hw = TRIG_W * ps / 2f; val hh = TRIG_H * ps / 2f
        val set = padSet()
        val gl = "${set}_ltrigger"; val gr = "${set}_rtrigger"
        val restA = ((1f - k) * 255f).toInt(); val midA = (k * 255f).toInt()
        // under the bumpers (fading out while both are held)
        if (restA > 0) {
            val litL = !collapsed() && padLt; val litR = !collapsed() && padRt
            val on = chordIconsOn()
            chipRect.set(TRIG_X * ps - hw, cy - hh, TRIG_X * ps + hw, cy + hh)
            triggerOrIcon(c, gl, litL, restA, if ((on and ClassChord.ICON_ZL) != 0) chordIcon(true) else null)
            chipRect.set(width - TRIG_X * ps - hw, cy - hh, width - TRIG_X * ps + hw, cy + hh)
            triggerOrIcon(c, gr, litR, restA, if ((on and ClassChord.ICON_ZR) != 0) chordIcon(false) else null)
        }
        // the joined pair at the bottom centre (fading in), always lit, and the "+"
        if (midA > 0) {
            val l = width / 2f - TRIG_JOIN * ps; val r = width / 2f + TRIG_JOIN * ps
            chipRect.set(l - hw, cy - hh, l + hw, cy + hh); UiKit.triggerChip(c, chipRect, gl, true, midA)
            chipRect.set(r - hw, cy - hh, r + hw, cy + hh); UiKit.triggerChip(c, chipRect, gr, true, midA)
            UiKit.triggerPlus(c, width / 2f, cy, TRIG_PLUS * ps, 1f, midA)
        }
        val busy = (now - joinAtMs).toFloat() < (if (joinTarget) TRIG_IN_MS else TRIG_OUT_MS)
        return if (busy) 0L else Long.MAX_VALUE
    }

    /**
     * f-chord-icons: a trigger at rest in [chipRect]: its glyph, or (its bumper held, a radial on that side) the radial's icon with the
     * trigger's glyph small at its lower inner corner, so the button stays named
     */
    private fun triggerOrIcon(c: Canvas, glyph: String, lit: Boolean, alpha: Int, icon: Bitmap?) {
        if (icon == null) { UiKit.triggerChip(c, chipRect, glyph, lit, alpha); return }
        val ir = chipRect.height() * 0.42f
        drawChordIcon(c, icon, chipRect.centerX(), chipRect.centerY(), ir, alpha)
        val gx = if (glyph.endsWith("ltrigger")) chipRect.centerX() + ir * 0.95f else chipRect.centerX() - ir * 0.95f
        UiKit.pad(c, glyph, gx, chipRect.centerY() + ir * 0.75f, chipRect.height() * 0.42f, alpha)
    }

    /** the button layout's glyph set in the kit (rev_ = Nintendo names, gen_ = LT / RT / LB / RB, shp_ = PlayStation) */
    private fun padSet(): String = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> "gen"
        CastSettings.ButtonLayout.PLAYSTATION -> "shp"
        else -> "rev"
    }

    // the ZL + ZR join: 0 = under the bumpers, 1 = joined in the middle (eased on the alpha; FastOutSlowIn)
    private var joinTarget = false
    private var joinFrom = 0f
    private var joinAtMs = 0L
    private val chipRect = RectF()
    private val joinCurve = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)

    /** start the fade the moment the pair changes (called from the pad callback and from the draw) */
    private fun noteJoin(now: Long) {
        val both = !collapsed() && padLt && padRt
        if (both == joinTarget) return
        joinFrom = joinValue(now)
        joinTarget = both; joinAtMs = now
    }

    private fun joinValue(now: Long): Float {
        val dur = if (joinTarget) TRIG_IN_MS else TRIG_OUT_MS
        val f = ((now - joinAtMs).toFloat() / dur).coerceIn(0f, 1f)
        val e = joinCurve.getInterpolation(f)
        val to = if (joinTarget) 1f else 0f
        return joinFrom + (to - joinFrom) * e
    }

    /**
     * The ONE bar along the bottom edge (user 2026-09-30, LATER item 21; look = UI Art's SHEET_castbar, user pick):
     * the game's own cast bar, 14 px tall at 1240 wide, the full width. A cast fills it with the game's gold flame
     * and its spark (a channel drains with the channel fill); the finish is the game's own: the bright full bar
     * under its gold glow, fading (exp, 0.15 s). A SWING is the same bar in grey; at its restart the grey full bar
     * fades while a white glint runs back to the start (0.25 s). An interrupt / failure shows the game's
     * interrupted bar, fading. Nothing running: the plain kit divider. Missing art falls back to flat colours.
     */
    /**
     * b-cast-bar-size (the user's pick: "A except remove the icon from the bottom"): IN A FIGHT the cast bar runs along the very top
     * edge between the L / R plates, twice as tall, the name in the game's TextBox plate hanging from its middle into the gap between the
     * D-pad's Up and the faces' top button (the buttons sit just under the bar); AT REST it is the thin line in its own strip right
     * under the buttons, the name centred in it. No spell icon anywhere. Nothing covers a button (CastBarPlace, checked off-device).
     */
    private fun drawSwingLine(c: Canvas, now: Long): Long {
        val g = CastBarPlace.bar(castTop, width.toFloat(), height.toFloat())
        curBh = g[3] - g[1]; curPlate = castTop
        if (dualShown(now)) return drawDualLines(c, now, g)
        c.save(); c.translate(g[0], g[3] - height)
        val r = drawSwingLineIn(c, now, g[2] - g[0])
        c.restore()
        return r
    }
    private var curBh = 0f
    private var curPlate = false

    /**
     * sw-dual (the user, 2026-11-16: "Dual weilding needs split swing timers for each weapon"): while dual wielding (hudS.so) and no cast
     * shows, the bar's own box holds TWO swing lines - the main hand's on top, the off hand's a thinner, slightly dimmer line right under
     * it ([SwingLine.rows]), each its own fill, spark, wait and restart flash, the same art. The box itself is unchanged, so nothing new
     * covers a button (CastBarPlace's rule) and Home's layout never moves when the off hand comes or goes. A cast takes the whole box as
     * before (both lines wait under it).
     */
    private fun dualShown(now: Long): Boolean {
        val predicted = castStartMs.isNaN() && predOn && CastPredict.alive(predPressAt, now)
        val fa = now - flashAtMs
        val castFx = predicted || ((flashKind == FLASH_CAST || flashKind == FLASH_FAIL) && fa >= 0 &&
            fa < (if (flashKind == FLASH_FAIL) CastFx.FAIL_MS else CastFx.FINISH_MS))
        return SwingLine.dual(swingOn && !castOnly && !roomPass && !(into && !intoSwing), now.toDouble(), castStartMs, castEndMs, castFx,
            offStartMs, offDurMs, SWING_GRACE)
    }
    /** true for the length of the off hand's line: [drawCastBar] draws hudS.so's swing (and its own flash), never a cast */
    private var offPass = false

    private fun drawDualLines(c: Canvas, now: Long, g: FloatArray): Long {
        val w = g[2] - g[0]
        val r = SwingLine.rows(g[1], g[3], width / FRAME_W)
        val full = curBh
        curBh = r[1] - r[0]
        c.save(); c.translate(g[0], r[1] - height)
        var next = try { drawCastBar(c, now, w, Double.NaN, 0.0) } finally { c.restore() }
        curBh = r[3] - r[2]
        val save = c.save()
        try {
            c.translate(g[0], r[3] - height)
            c.saveLayerAlpha(-8f, height - curBh - 8f, w + 8f, height + 8f, SwingLine.OFF_ALPHA)
            offPass = true
            next = min(next, drawCastBar(c, now, w, Double.NaN, 0.0))
        } finally { offPass = false; c.restoreToCount(save); curBh = full }
        return next
    }

    // ---------------------------------------------------------------- bags-de1: THE CAST BAR, PAINTED INTO ANOTHER ROOM
    /**
     * bags-de1 (the Disenchant grid; the user's list 2026-11-16: "The disenchant cast bar is visible"; the design: "Extract CastView's bar
     * drawing into one painter fed by the same actionbar document ... Build it once"): Home's own cast bar - the same state (hudS.cs / ce,
     * the predicted bar, the finish and interrupt flashes), the same art and the same drawing code - painted into [r] of someone else's
     * canvas (the Bags room's Disenchant grid foot), as [drawSet] paints the bar's buttons for the Spellbook. The cast only: no swing, the
     * name inside the bar. Home's own draw is unchanged ([into] false: the view's own width / height, pixel for pixel - CastBarGuardShotsTest).
     * Returns the next redraw delay (0 = every frame, Long.MAX_VALUE = nothing runs). Draw only; main thread.
     */
    fun drawCastInto(c: Canvas, r: RectF, now: Long = SystemClock.elapsedRealtime()): Long {
        if (r.width() <= 0f || r.height() <= 0f) return Long.MAX_VALUE
        val bh0 = curBh; val pl0 = curPlate
        into = true; intoW = r.width(); intoH = r.height()
        curBh = r.height(); curPlate = false
        val save = c.save()
        try {
            c.translate(r.left, r.top)
            return drawSwingLineIn(c, now, r.width())
        } finally {
            c.restoreToCount(save)
            into = false; curBh = bh0; curPlate = pl0
        }
    }

    /** bags-de1: a cast this long ([ctMs]) starts NOW from a press the host saw elsewhere (the Disenchant grid's A): the pending bar at once,
     *  the game's real start takes over, never confirmed = dropped ([CastPredict]); false = no prediction (instant, or a cast runs) */
    fun predictFrom(ctMs: Int, now: Long = SystemClock.elapsedRealtime()): Boolean {
        val casting = !castStartMs.isNaN() && now < castEndMs
        if (ctMs > 0) predPressAt = now
        if (!CastPredict.start(ctMs, casting, true)) return false
        predOn = true; predStartMs = now.toDouble(); predEndMs = now.toDouble() + ctMs
        onInfoShrink?.invoke()
        invalidate()
        return true
    }

    /** a cast, its prediction or its finish shows now (the host redraws a room's painted bar while true) */
    fun castShowing(now: Long = SystemClock.elapsedRealtime()): Boolean {
        if (!castStartMs.isNaN() && now < castEndMs + 100.0) return true
        if (predOn && CastPredict.alive(predPressAt, now)) return true
        val fa = now - flashAtMs
        return (flashKind == FLASH_CAST || flashKind == FLASH_FAIL) && fa >= 0 && fa < (if (flashKind == FLASH_FAIL) CastFx.FAIL_MS else CastFx.FINISH_MS)
    }

    /**
     * THE FIGHT STRIP'S PAINT (see [lineAway]): this view's whole line - the cast bar (its name inside it), the swing timer, the dual
     * wield's two lines, the finish and restart flashes, the predicted cast, edit mode's stand-in swing - into [r] of Home's strip
     * ([FightCastStripView]'s canvas), the same state, art and code as the band's own line. Draw only; returns the next redraw delay
     * (0 = every frame, Long.MAX_VALUE = nothing runs)
     */
    fun drawFightStrip(c: Canvas, r: RectF, now: Long = SystemClock.elapsedRealtime()): Long {
        if (r.width() <= 0f || r.height() <= 0f) return Long.MAX_VALUE
        val bh0 = curBh; val pl0 = curPlate
        into = true; intoSwing = true; intoW = r.width(); intoH = r.height()
        curPlate = false
        val save = c.save()
        try {
            if (dualShown(now)) {
                // sw-dual's two lines in the strip's box: the main hand's on top, the off hand's thinner and dimmer under it
                val rows = SwingLine.rows(0f, r.height(), r.width() / FRAME_W)
                curBh = rows[1] - rows[0]
                c.save(); c.translate(r.left, r.top + rows[1] - intoH)
                var next = try { drawCastBar(c, now, r.width(), Double.NaN, 0.0) } finally { c.restore() }
                curBh = rows[3] - rows[2]
                val s2 = c.save()
                try {
                    c.translate(r.left, r.top + rows[3] - intoH)
                    c.saveLayerAlpha(-8f, intoH - curBh - 8f, r.width() + 8f, intoH + 8f, SwingLine.OFF_ALPHA)
                    offPass = true
                    next = min(next, drawCastBar(c, now, r.width(), Double.NaN, 0.0))
                } finally { offPass = false; c.restoreToCount(s2) }
                return next
            }
            curBh = r.height()
            c.translate(r.left, r.top)
            return drawSwingLineIn(c, now, r.width())
        } finally {
            c.restoreToCount(save)
            into = false; intoSwing = false; curBh = bh0; curPlate = pl0
        }
    }
    /** [drawFightStrip] is painting: the swing comes too ([drawCastInto] paints the cast only) */
    private var intoSwing = false

    /** [drawCastInto] is painting: the box's own size stands in for the view's (Home's draw: false, the view's own) */
    private var into = false
    private var intoW = 0f
    private var intoH = 0f
    private fun barW(): Float = if (into) intoW else width.toFloat()
    private fun barH(): Float = if (into) intoH else height.toFloat()

    private fun drawSwingLineIn(c: Canvas, now: Long, w: Float): Long {
        // b-cast-bar-late: no real cast yet, a fresh prediction: the bar from the press, in its pending look
        val predicted = castStartMs.isNaN() && predOn && CastPredict.alive(predPressAt, now)
        if (predOn && !predicted && castStartMs.isNaN()) predOn = false               // never confirmed: dropped quietly
        val cStart = if (predicted) predStartMs else castStartMs
        val cEnd = if (predicted) predEndMs else castEndMs
        if (predicted) c.saveLayerAlpha(-barW(), -barH(), 2f * barW(), 2f * barH(), CastPredict.PENDING_ALPHA)
        val nextPred = drawCastLine(c, now, w, cStart, cEnd, if (predicted) null else castName)
        if (predicted) c.restore()
        return if (predicted) 0L else nextPred
    }

    /** the bar, then the cast's name: in its plate under the bar (in a fight), or centred in the bar (at rest); white, the game's shadow */
    private fun drawCastLine(c: Canvas, now: Long, w: Float, castStartMs: Double, castEndMs: Double, name: String?): Long {
        val next = drawCastBar(c, now, w, castStartMs, castEndMs)
        val fa = now - flashAtMs
        val shown = (!castStartMs.isNaN() && now < castEndMs + 100.0) ||
            ((flashKind == FLASH_CAST || flashKind == FLASH_FAIL) && fa >= 0 && fa < (if (flashKind == FLASH_FAIL) CastFx.FAIL_MS else CastFx.FINISH_MS))
        if (name == null || !shown) return next
        val s = barW() / FRAME_W
        val bh = curBh; val u = bh / 13f
        // the whole cast fades with the bar's finish (the game's FadeOutAnim)
        val a = if (flashKind == FLASH_CAST || flashKind == FLASH_FAIL) {
            if (!castStartMs.isNaN() && now < castEndMs) 1f else CastFx.barAlpha(flashKind == FLASH_FAIL, fa)
        } else 1f
        val ai = (a * 255f).toInt()
        val tp = castNamePaint ?: UiKit.bodyPaint(20f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }.also { castNamePaint = it }
        if (curPlate) {
            tp.textSize = CastBarPlace.NAME_PX * s
            tp.setShadowLayer(2f * s, s, s, Color.BLACK); tp.alpha = ai
            val pg = CastBarPlace.plate(castTop, w, barH(), tp.measureText(CastFx.fit(name, (CastBarPlace.PLATE_MAX - CastBarPlace.PLATE_PAD) * s) { tp.measureText(it) }), s)
            val text = CastFx.fit(name, (CastBarPlace.PLATE_MAX - CastBarPlace.PLATE_PAD) * s) { tp.measureText(it) }
            val tb = aBarTextBox
            if (tb != null) drawBox(c, tb, pg[0], pg[1], pg[2], pg[3], ai)
            else { pSwing.color = Color.argb((200 * a).toInt(), 0, 0, 0); c.drawRoundRect(pg[0], pg[1], pg[2], pg[3], 8f * s, 8f * s, pSwing) }
            c.drawText(Tr.t(text), (pg[0] + pg[2]) / 2f, (pg[1] + pg[3]) / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        } else if (!into && restGap(s)) {
            // the user (test42): "when casting out of combat could we make the spell text appear above the bar with the same font size as in
            // combat?": the fight's TextBox plate and type, standing on the bar, centred in the free gap between the two button groups
            // (never over a button: the plate is at most the gap's width; the gap measured from the band's own slot boxes)
            tp.textSize = CastBarPlace.NAME_PX * s
            tp.setShadowLayer(2f * s, s, s, Color.BLACK); tp.alpha = ai
            val maxW = minOf(gapR - gapL - 8f * s, CastBarPlace.PLATE_MAX * s)
            val text = CastFx.fit(name, maxW - CastBarPlace.PLATE_PAD * s) { tp.measureText(it) }
            val pw = minOf(tp.measureText(text) + CastBarPlace.PLATE_PAD * s, maxW)
            val mx = (gapL + gapR) / 2f
            val b0 = barH() - bh - 2f * s; val t0 = b0 - CastBarPlace.PLATE_H * s
            val tb = aBarTextBox
            if (tb != null) drawBox(c, tb, mx - pw / 2f, t0, mx + pw / 2f, b0, ai)
            else { pSwing.color = Color.argb((200 * a).toInt(), 0, 0, 0); c.drawRoundRect(mx - pw / 2f, t0, mx + pw / 2f, b0, 8f * s, 8f * s, pSwing) }
            c.drawText(Tr.t(text), mx, (t0 + b0) / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        } else {
            tp.textSize = bh * CastFx.NAME_SIZE
            tp.setShadowLayer(1.5f * u, u, u, Color.BLACK); tp.alpha = ai
            val text = CastFx.fit(name, w - 2f * CastFx.NAME_PAD * s) { tp.measureText(it) }
            c.drawText(Tr.t(text), w / 2f, barH() - bh / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        }
        return next
    }
    private var castNamePaint: Paint? = null

    // ---------------------------------------------------------------- feat/wk-itemcast: the cast bar in the rooms
    /**
     * THE CAST BAR IN THE ROOMS (the user, 2026-11-16: "the cast bar for using Items from my bag or applying enchants is not visible"):
     * this view is Home's; while a room shows it is parked out of sight, so a cast started from a room - an item used from Bags, the
     * Character room's Enchant / kit pick / Feed Pet, a Spellbook or Macros cast, any item-target spell - had no bar on the bottom
     * screen. The rooms' bar ([Strip]) draws it in its tracking band through [roomCastState] / [drawRoomCast]: the same hudS.cs / ce,
     * the same art and motion (groove, gold fill and spark, a channel's drain, the uninterruptible fill, the finish glow, the
     * interrupted bar and its shake), the CAST only (never the swing), the cast's name in the bar. Draw only, as [drawSet]: no input,
     * no state change.
     */
    var onCastState: (() -> Unit)? = null
    /** true for the length of one [drawRoomCast]: the bar leaves the swing out */
    private var roomPass = false
    private var roomNamePaint: Paint? = null

    /** Home draws this cast bar itself now (on screen, its band layout, a layout to draw): the rooms' bar leaves it out */
    fun ownCastBarShown(): Boolean = isShown && (!away || lineAway) && bottomLine && layout != Layout.FULL && hud != null && k > 0f && width > 0

    /**
     * review fix: when this view leaves the screen or comes back (a room opens, a Home module covers the band, Home returns) the answer
     * of [ownCastBarShown] changes with no cast event, and the rooms' bar only redraws on one ([onCastState]) or on its own clock - which
     * stops when the living Home disc is not drawn. Told here (with [layout] / [bottomLine]) so a cast already running moves to the
     * rooms' bar at once, never left on neither.
     */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        onCastState?.invoke()
    }

    /** the rooms' cast band: 0 = nothing, 1 = a cast / channel runs, 2 = its finish or its interrupt plays (the bar fading out) */
    fun roomCastState(now: Long = SystemClock.elapsedRealtime()): Int = RoomCast.state(now.toDouble(), castStartMs, castEndMs,
        flashKind == FLASH_CAST || flashKind == FLASH_FAIL, now - flashAtMs, if (flashKind == FLASH_FAIL) CastFx.FAIL_MS else CastFx.FINISH_MS)

    /**
     * The bar into [bar] (someone else's canvas, its px), the cast's name centred between [nameL] and [nameR] inside it (the game's
     * Classic bar carries its name in the bar). Returns the next frame's delay in ms (0 = every frame), or -1 when there is nothing to draw.
     */
    fun drawRoomCast(c: Canvas, bar: RectF, nameL: Float, nameR: Float): Long {
        val now = SystemClock.elapsedRealtime()
        val st = roomCastState(now)
        if (st == RoomCast.NONE || bar.width() <= 0f || bar.height() <= 0f) return -1L
        val keepBh = curBh
        val save = c.save()
        roomPass = true; curBh = bar.height()
        // drawCastBar lays the bar against this view's own bottom edge: moved so that edge is [bar]'s bottom
        c.translate(bar.left, bar.bottom - height)
        val next = try { drawCastBar(c, now, bar.width(), castStartMs, castEndMs) } finally {
            c.restoreToCount(save); roomPass = false; curBh = keepBh
        }
        val name = castName
        if (name != null && nameR - nameL > bar.height()) {
            val fa = now - flashAtMs
            val a = if (st == RoomCast.FINISH) CastFx.barAlpha(flashKind == FLASH_FAIL, fa) else 1f
            val tp = roomNamePaint ?: UiKit.bodyPaint(20f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }.also { roomNamePaint = it }
            tp.textSize = bar.height() * RoomCast.NAME_SIZE
            val u = bar.height() / 13f
            tp.setShadowLayer(1.5f * u, u, u, Color.BLACK); tp.alpha = (a * 255f).toInt().coerceIn(0, 255)
            // the game's own text (the spell's name): never through Tr.t (DSF translation = menus only)
            val text = CastFx.fit(name, nameR - nameL) { tp.measureText(it) }
            c.drawText(text, (nameL + nameR) / 2f, bar.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
        }
        return if (next == Long.MAX_VALUE) 0L else next.coerceAtLeast(0L)
    }
    /** the free gap between the D-pad group's right edge and the face group's left edge (view px), set by [restGap] */
    private var gapL = 0f
    private var gapR = 0f
    /** at rest: is the gap between the two button groups wide enough for the name plate (120 frame px)? Sets [gapL] / [gapR] */
    private fun restGap(s: Float): Boolean {
        var l = 0f; var r = width.toFloat()
        for (pos in 0 until 8) {
            bandSlot(pos, bandBox)
            val half = bandBox[2] / 2f
            if (pos < 4) l = maxOf(l, bandBox[0] + half) else r = minOf(r, bandBox[0] - half)
        }
        gapL = l; gapR = r
        return r - l >= 120f * s
    }
    private var aBarTextBox: Art? = null

    private fun drawCastBar(c: Canvas, now: Long, w: Float, castStartMs: Double, castEndMs: Double): Long {
        fun xAt(p: Float) = w * p
        val bh = curBh
        val y0 = barH() - bh; val y1 = barH()
        var next = Long.MAX_VALUE
        // sw-dual: the off hand's pass reads hudS.so and its own restart flash only (no cast, no cast flash)
        val fa = if (offPass) now - offFlashAt else now - flashAtMs
        val fk = if (!offPass) flashKind else if (offFlashAt > 0L && fa >= 0 && fa < SWING_FLASH_MS) FLASH_SWING else 0
        val flashLen = when (fk) { FLASH_SWING -> SWING_FLASH_MS; FLASH_FAIL -> CastFx.FAIL_MS; else -> CastFx.FINISH_MS }
        // P4: edit mode's fight preview with no real swing: the stand-in loops (the main hand's line only)
        val standIn = swingPreview && !offPass && swingStartMs.isNaN()
        val parts = SwingLine.parts(swingOn && !castOnly && !roomPass && !(into && !intoSwing), now.toDouble(), castStartMs, castEndMs,
            if (standIn) (now - now % PREVIEW_SWING_MS).toDouble() else if (offPass) offStartMs else swingStartMs,
            if (standIn) PREVIEW_SWING_MS.toDouble() else if (offPass) offDurMs else swingDurMs, SWING_GRACE,
            fk != 0, fk == FLASH_SWING, fa, flashLen)
        if (standIn && swingOn) postInvalidateOnAnimation()
        val flashing = parts.flash
        val casting = parts.cast
        val swingP = parts.swing
        val ahead = parts.wakeMs
        if (!casting && swingP < 0 && !flashing) {
            // no idle divider: the bar has its own room now (nothing to separate) - b-cast-bar-size
            return ahead
        }
        // f-cast-bar-art: the game's bar in its own units (castingbarframe.xml): the Background is 13 units tall, the fill 11 inside it
        val u = bh / 13f
        val cy = (y0 + y1) / 2f
        val inset = u
        // a finish fades the WHOLE bar as the game's FadeOutAnim / HoldFadeOutAnim do; an interrupt shakes it (InterruptShakeAnim)
        val finishing = flashing && !casting && swingP < 0 && fk != FLASH_SWING
        val barA = if (finishing) CastFx.barAlpha(fk == FLASH_FAIL, fa) else 1f
        val layered = barA < 1f
        if (layered) c.saveLayerAlpha(0f, y0 - 30f * u, w, y1, (barA * 255f).toInt())
        val shook = finishing && fk == FLASH_FAIL
        if (shook) { val sh = CastFx.shake(fa); c.save(); c.translate(sh[0] * u, -sh[1] * u) }
        // the user (test42): "Is there any way that we could make the sides of the cast bar more rounded?": the whole bar - groove, fill,
        // spark, glows, the game's border - is cut to a pill (its ends a half-circle of the bar's own height), the art kit's pieces as before
        // test43 (the user: "It still looks blocky on the right side. Can you smooth the left side some more?", then "Both ends should
        // match"): the pill now lies wholly INSIDE the view (it ran 1 unit past both edges, so at rest - a full-width bar - its round caps
        // were cut square by the view's edges), and it is an ANTI-ALIASED mask (the whole bar drawn in a layer, then kept only under the
        // smooth pill, DST_IN), not a hard path clip (jagged). Both caps the same half-circle, mirror images; the rim follows the curve
        pillR.set(PILL_MARGIN, y0 - u, w - PILL_MARGIN, y1 + u)
        val pillRad = pillR.height() / 2f
        val pillLayer = c.saveLayer(pillR.left - 2f, pillR.top - 2f, pillR.right + 2f, pillR.bottom + 2f, null)
        // the groove
        val groove = aBarGroove
        // drawn past both ends: its own square end pieces fall outside the pill, which alone shapes the caps (both the same)
        if (groove != null) drawBox(c, groove, -PILL_OVER * u, y0, w + PILL_OVER * u, y1)
        else { pSwing.color = Color.rgb(24, 20, 16); pSwing.alpha = 230; c.drawRect(0f, y0, w, y1, pSwing) }
        fun fill(a: Art?, p: Float, cf: ColorFilter?, flat: Int) {
            if (p <= 0f) return
            c.save(); c.clipRect(0f, y0, xAt(p), y1)
            if (a != null) drawBox(c, a, 0f, y0 + inset, w, y1 - inset, 255, cf)
            else { pSwing.color = flat; pSwing.alpha = 255; c.drawRect(0f, y0 + inset, w, y1 - inset, pSwing) }
            c.restore()
        }
        fun spark(x: Float, cf: ColorFilter?) {
            // Spark: 8 x 20 units centred on the fill's edge
            val pw = 8f * u; val ph = 20f * u
            val pip = aBarPip
            if (pip != null) drawBox(c, pip, x - pw / 2f, cy - ph / 2f, x + pw / 2f, cy + ph / 2f, 255, cf)
            else { pSwing.color = Color.WHITE; pSwing.alpha = 220; c.drawRect(x - 2f, y0 - 2f, x + 2f, y1 + 2f, pSwing) }
        }
        if (casting) {
            val p = ((now - castStartMs) / (castEndMs - castStartMs)).coerceIn(0.0, 1.0).toFloat()
            if (castChannel) {
                val x = xAt(1f - p)
                fill((if (castNi) aBarNi else null) ?: aBarChan ?: aBarFill, 1f - p, null, Theme.gold)
                // ChannelShadow: 11 x 11 units, its right edge 1 unit inside the Spark's left (not on an uninterruptible bar)
                if (!castNi && p < 1f) aBarPipShadow?.let { sd -> barClip(c, y0, y1, w) {
                    drawBox(c, sd, x - 4f * u + u - 11f * u, cy - 5.5f * u, x - 4f * u + u, cy + 5.5f * u) } }
                if (p < 1f) spark(x, null)
            } else {
                val x = xAt(p)
                fill((if (castNi) aBarNi else null) ?: aBarFill, p, null, Theme.gold)
                // StandardGlow (ADD): 37 x 12 units trailing the Spark, its right edge 2 units inside the Spark's left; masked to the bar
                if (!castNi && p > 0.001f) aBarPipGlow?.let { gl -> barClip(c, y0, y1, w) {
                    addBox(c, gl, x - 2f * u - 37f * u, cy - 6f * u, x - 2f * u, cy + 6f * u, 255) } }
                if (p > 0.001f && p < 0.999f) spark(x, null)
            }
            next = 0L
        } else if (swingP >= 0) {
            val p = min(1.0, swingP).toFloat()
            c.saveLayerAlpha(0f, y0 - bh, w, y1, if (swingP > 1.0) 110 else 255)   // waiting on the next swing: faded
            fill(aBarFill, p, greyFill, SWING_GREY)
            if (p < 0.999f) spark(xAt(p), greyFilter)
            c.restore()
            // p-swing-timer: on its own clock, ~30 frames a second (a 2-3 s bar needs no more; every vsync re-drew the whole band)
            next = SWING_FRAME_MS
        }
        if (flashing) {
            when (fk) {
                FLASH_CAST -> {
                    val ch = finishChannel
                    // the bar's FULL texture, then the Flash (the full glow, ADD) in over 0.2 s (FlashAnim)
                    val full = if (ch) aBarFullChan ?: aBarFull else aBarFull
                    if (full != null) drawBox(c, full, 0f, y0 + inset, w, y1 - inset)
                    else { pSwing.color = Theme.gold; pSwing.alpha = 255; c.drawRect(0f, y0 + inset, w, y1 - inset, pSwing) }
                    val glow = if (ch) aBarGlowChan ?: aBarGlow else aBarGlow
                    glow?.let { addBox(c, it, -u, y0, w + u, y1, (CastFx.flashAlpha(fa) * 255f).toInt()) }
                    if (ch) drawChannelFinish(c, fa, u, y0, y1, w) else drawStandardFinish(c, fa, u, y0, y1, w)
                }
                FLASH_FAIL -> {
                    // the interrupted bar, full, and the InterruptGlow fading over 1 s
                    val fail = aBarFail
                    if (fail != null) drawBox(c, fail, 0f, y0 + inset, w, y1 - inset)
                    else { pSwing.color = Color.rgb(220, 40, 30); pSwing.alpha = 255; c.drawRect(0f, y0, w, y1, pSwing) }
                    aBarIntGlow?.let { g ->
                        val gw = w * CastFx.INT_GLOW_W / CastFx.BAR_W; val gh = CastFx.INT_GLOW_H * u
                        addBox(c, g, w / 2f - gw / 2f, cy - gh / 2f, w / 2f + gw / 2f, cy + gh / 2f, (CastFx.interruptGlow(fa) * 255f).toInt())
                    }
                }
                else -> {                                       // a swing restart: grey full bar fades, a glint runs back
                    val k = fa.toFloat() / SWING_FLASH_MS
                    aBarFull?.let { drawBox(c, it, 0f, y0, w, y1, ((1f - 0.8f * k) * 255f).toInt(), greyFilter) }
                    val gx = w * (1f - k)
                    val r = 60f * w / FRAME_W
                    glintPaint.shader = RadialGradient(gx, cy, r, Color.argb(150, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    c.save(); c.scale(1f, (bh + 12f) / (2f * r), gx, cy)
                    c.drawCircle(gx, cy, r, glintPaint)
                    c.restore()
                }
            }
            next = 0L
        }
        // the Border over everything (2 units beyond the fill: 1 beyond the Background)
        // test43, again (the user: "This doesn't look finished to me"): NOTHING of the bar outside the pill - everything in the layer
        // that lies outside it is cut away (the layer's box minus the pill, even-odd, anti-aliased, DST_OUT; a DST_IN pill alone left the
        // outside untouched), so only the band behind shows past the caps. The game's square border art is not drawn: ONE continuous
        // rim in its metal tone follows the pill all the way round, the straight edges flowing into the caps
        pillCut.reset(); pillCut.fillType = Path.FillType.EVEN_ODD
        pillCut.addRect(pillR.left - 3f, pillR.top - 3f, pillR.right + 3f, pillR.bottom + 3f, Path.Direction.CW)
        pillCut.addRoundRect(pillR, pillRad, pillRad, Path.Direction.CW)
        c.drawPath(pillCut, pPillCut)
        c.restoreToCount(pillLayer)
        val rimW = 1.5f * u
        pPillRim.strokeWidth = rimW; pPillRim.alpha = 255
        pillRim.set(pillR.left + rimW / 2f, pillR.top + rimW / 2f, pillR.right - rimW / 2f, pillR.bottom - rimW / 2f)
        c.drawRoundRect(pillRim, pillRad - rimW / 2f, pillRad - rimW / 2f, pPillRim)
        if (shook) c.restore()
        if (layered) c.restore()
        return next
    }

    // ---------------------------------------------------------------- hub81: the breath bar in the cast bar's own look
    /**
     * THE BREATH BAR'S PAINT (Hub hub81, [BreathBarView]; the user on test 1545: "It should show below the cast and swing bar"): one mirror
     * timer into [r] (any canvas: Home's layer, single screen mode's top window) in this bar's own look - the same groove, the standard fill
     * art tinted [tint] (blue breath, yellow-orange fatigue, grey feign death: its colour taken out, the tint laid on), the spark on its
     * edge, the same anti-aliased pill and metal rim - [frac] full, the game's [label] on the left and the [time] left on the right ([warn]:
     * the time light red, under 25 %), all at [alpha]. Draw only.
     */
    fun drawMirrorBar(c: Canvas, r: RectF, frac: Float, tint: Int, label: String, time: String, alpha: Float, warn: Boolean, textK: Float = 1f) {
        val w = r.width(); val bh = r.height()
        if (w <= 8f || bh <= 2f || alpha <= 0.01f) return
        val save = c.saveLayerAlpha(r.left - 4f, r.top - 4f, r.right + 4f, r.bottom + 4f, (alpha * 255f).toInt().coerceIn(0, 255))
        try {
            c.translate(r.left, r.top)
            val u = bh / 13f
            val pr = RectF(PILL_MARGIN, 0f, w - PILL_MARGIN, bh)
            val rad = pr.height() / 2f
            val layer = c.saveLayer(pr.left - 2f, pr.top - 2f, pr.right + 2f, pr.bottom + 2f, null)
            val groove = aBarGroove
            if (groove != null) drawBox(c, groove, -PILL_OVER * u, 0f, w + PILL_OVER * u, bh)
            else { pSwing.color = Color.rgb(24, 20, 16); pSwing.alpha = 230; c.drawRect(0f, 0f, w, bh, pSwing) }
            val p = frac.coerceIn(0f, 1f)
            if (p > 0f) {
                c.save(); c.clipRect(0f, 0f, w * p, bh)
                val fill = aBarFill
                if (fill != null) drawBox(c, fill, 0f, u, w, bh - u, 255, mirrorTint(tint))
                else { pSwing.color = tint; pSwing.alpha = 255; c.drawRect(0f, u, w, bh - u, pSwing) }
                c.restore()
                if (p < 0.999f) {
                    val x = w * p
                    val pip = aBarPip
                    val pw = 8f * u; val ph = 20f * u
                    if (pip != null) drawBox(c, pip, x - pw / 2f, bh / 2f - ph / 2f, x + pw / 2f, bh / 2f + ph / 2f, 255, greyFilter)
                    else { pSwing.color = Color.WHITE; pSwing.alpha = 200; c.drawRect(x - 1.5f * u, 0f, x + 1.5f * u, bh, pSwing) }
                }
            }
            mirrorCut.reset(); mirrorCut.fillType = Path.FillType.EVEN_ODD
            mirrorCut.addRect(pr.left - 3f, pr.top - 3f, pr.right + 3f, pr.bottom + 3f, Path.Direction.CW)
            mirrorCut.addRoundRect(pr, rad, rad, Path.Direction.CW)
            c.drawPath(mirrorCut, pPillCut)
            c.restoreToCount(layer)
            val rimW = 1.5f * u
            pPillRim.strokeWidth = rimW; pPillRim.alpha = 255
            val rim = RectF(pr.left + rimW / 2f, pr.top + rimW / 2f, pr.right - rimW / 2f, pr.bottom - rimW / 2f)
            c.drawRoundRect(rim, rad - rimW / 2f, rad - rimW / 2f, pPillRim)
            val tp = mirrorPaint ?: Paint(Paint.ANTI_ALIAS_FLAG).also { mirrorPaint = it }
            BreathBarView.mirrorWords(c, RectF(0f, 0f, w, bh), label, time, 255, warn, tp, textK)
        } finally {
            c.restoreToCount(save)
        }
    }
    private val mirrorCut = Path()
    private var mirrorPaint: Paint? = null
    private val mirrorTints = HashMap<Int, ColorFilter>()
    /** the fill art's colour taken out and [tint] laid on (a touch brighter: the art's flame is mid-grey once desaturated) */
    private fun mirrorTint(tint: Int): ColorFilter = mirrorTints.getOrPut(tint) {
        val k = 1.35f / 255f
        ColorMatrixColorFilter(ColorMatrix().apply {
            setSaturation(0f)
            postConcat(ColorMatrix().apply { setScale(Color.red(tint) * k, Color.green(tint) * k, Color.blue(tint) * k, 1f) })
        })
    }

    private val pillR = RectF()
    private val pillRim = RectF()
    /** the cut: everything of the bar's layer outside the pill goes (anti-aliased) */
    private val pPillCut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
    }
    private val pillCut = Path()
    /** the pill's distance from the view's sides (px): the caps whole on screen, the same at both ends */
    private val PILL_MARGIN = 2f
    /** the rim: the game border's own metal tone, all round the pill (so the curve shows the same line as the long edges) */
    private val pPillRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(132, 124, 108) }
    /** how far (bar units) the groove and the border run past the pill's ends, so their square end pieces are never seen */
    private val PILL_OVER = 8f

    /** f-cast-bar-art: draw [body] clipped to the bar (the game's BorderMask: its effects show only inside the bar) */
    private inline fun barClip(c: Canvas, y0: Float, y1: Float, w: Float, body: () -> Unit) {
        c.save(); c.clipRect(0f, y0, w, y1); body(); c.restore()
    }
    /** an ADD-blended piece (the game's alphaMode="ADD") */
    private fun addBox(c: Canvas, a: Art, l: Float, t: Float, r: Float, b: Float, alpha: Int) {
        if (alpha <= 0) return
        pAdd.alpha = alpha.coerceIn(0, 255)
        rect.set(l, t, r, b)
        c.drawBitmap(a.bmp, null, rect, pAdd)
    }
    private val pAdd = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }

    /**
     * StandardFinish (REPEAT while the bar fades): the EnergyGlow line sweeps up through the bar and the three Flakes rise through it,
     * all ADD and masked to the bar. The game's bar is [CastFx.BAR_W] units wide; this one spans the band, so the flakes repeat once per
     * game-bar width across it (each at the game's own size), every copy on the same clock as the game's one.
     */
    private fun drawStandardFinish(c: Canvas, fa: Long, u: Float, y0: Float, y1: Float, w: Float) {
        val cy = (y0 + y1) / 2f
        barClip(c, y0, y1, w) {
            aBarGlowLine?.let { g ->
                val gy = cy - CastFx.standardY(CastFx.GLOW_LINE, fa) * u
                val gh = CastFx.GLOW_LINE_H * u
                addBox(c, g, 0f, gy - gh / 2f, w, gy + gh / 2f, 255)
            }
            val n = CastFx.copies(w, u)
            for (i in 0 until 3) {
                val f = aBarFlakes[i] ?: continue
                val fy = cy - CastFx.standardY(CastFx.FLAKES1 + i, fa) * u
                val fw = CastFx.FLAKE_W[i] * u; val fh = CastFx.FLAKE_H[i] * u
                for (j in 0 until n) {
                    val fx = (j + 0.5f) * w / n
                    addBox(c, f, fx - fw / 2f, fy - fh / 2f, fx + fw / 2f, fy + fh / 2f, 255)
                }
            }
        }
    }

    /** ChannelFinish: at the bar's LEFT end (a channel drains to it) the BaseGlow widens, the WispGlow flares, two Sparkles fly and turn */
    private fun drawChannelFinish(c: Canvas, fa: Long, u: Float, y0: Float, y1: Float, w: Float) {
        val cy = (y0 + y1) / 2f
        barClip(c, y0, y1, w) {
            aBarWispBase?.let { g ->
                val (al, sx) = CastFx.channelBase(fa)
                val gw = 21f * u; val gh = 11f * u
                c.save(); c.scale(sx, 1f, gw / 2f, cy)
                addBox(c, g, 0f, cy - gh / 2f, gw, cy + gh / 2f, (al * 255f).toInt())
                c.restore()
            }
            aBarWisp?.let { g -> addBox(c, g, 25f * u, cy - 8f * u, 25f * u + 52f * u, cy + 8f * u, (CastFx.wispAlpha(fa) * 255f).toInt()) }
            for (i in 0 until 2) {
                val sp = aBarSparkles[i] ?: continue
                val st = CastFx.sparkle(i, fa)
                val sw = CastFx.SPARKLE_W[i] * u; val sh = CastFx.SPARKLE_H[i] * u
                val scx = sw / 2f + st[0] * u
                c.save(); c.rotate(-st[1], scx, cy)
                rect.set(scx - sw / 2f, cy - sh / 2f, scx + sw / 2f, cy + sh / 2f)
                pArt.alpha = (st[2] * 255f).toInt().coerceIn(0, 255)
                c.drawBitmap(sp.bmp, null, rect, pArt)
                pArt.alpha = 255
                c.restore()
            }
        }
    }

    // =================================================================== the Spellbook's Bind box (read-only)

    /**
     * Draws ONE trigger set of the controller bar into someone else's canvas (the Spellbook's "Bind to
     * Action Bar" box, wow-companion-design/spells/SPEC.md part 4): the D-pad cross fitted into [dpad] and
     * the face diamond into [face], each slot as the Cast room draws it (art, icons, the preset's glyphs, the
     * Nintendo picture swap), from the state this view already holds. Draw only: no input, no taps, no
     * state change. [set]: 1 none, 2 LT, 3 RT, 4 LT+RT. [lit]: a GAME position 1..8 (1-4 D-pad L/U/R/D,
     * 5-8 face X/Y/B/A = left/top/right/bottom) to highlight, drawn with [litIcon] in it when given.
     * Main thread. Returns false when no layout has arrived yet (the caller keeps its stand-ins).
     * [fight] (the Bind box's In combat tab, the user on batch8: "when on the in combat tab the spells should all change to show what's
     * bound for in combat"): GAME position 1..8 -> the icon of that button's IN COMBAT spell for [set] (null = none). Given, every slot
     * shows that instead of the bar: the fight spell drawn as this view draws a fight face (the same Btn road), the gold crossed swords
     * on it; a slot without one is an empty slot. Same frame, glyphs and size as the bar's own picture: only the spells change.
     */
    fun drawSet(c: Canvas, set: Int, dpad: RectF, face: RectF, lit: Int? = null, litIcon: Bitmap? = null,
                fight: ((Int) -> Int?)? = null, hold: ((Int) -> Int?)? = null, holdLit: Int? = null): Boolean {
        val h = hud ?: return false
        if (k <= 0f) rebuildScale(BAND_K)
        val li = when (set) { 2 -> LT; 3 -> RT; 4 -> LR; else -> N }
        val now = SystemClock.elapsedRealtime()
        val savedCollapsed = drawCollapsed
        drawCollapsed = false
        for (group in 0..1) {
            val r = if (group == 0) dpad else face
            // the cluster in Blizzard units: D-pad x -139..-11, face x 13..127; both y -43..43
            val cxU = if (group == 0) -75f else 70f
            val wU = if (group == 0) 128f else 114f
            val s = min(r.width() / wU, r.height() / 86f)       // px per unit inside this box
            for (pos in group * 4 until group * 4 + 4) {
                val src = srcOf[pos]
                val fi = fight?.invoke(src + 1)
                val b = if (fight != null) setFightBtn(src, fi, pos >= 4) else h.layers[li][src]
                val st = if (fight == null && li < STATE_LAYERS && hasState) state[li][h.indexOfPos[li][src]] else null
                val px = r.centerX() + (POS_X[pos] - cxU) * s
                val py = r.centerY() - POS_Y[pos] * s
                c.save()
                c.translate(px, py)
                c.scale(s / k, s / k)
                drawSlot(c, pos, 0f, 0f, pos >= 4, b, st, if (fight == null && li < STATE_LAYERS) li * 8 + src else -1,
                    now, false, 0f, null)
                // the In combat mark (the Controller room's In combat tab: the game's gold crossed swords, bottom left on the slot)
                if (b != null && fight != null) UiKit.tex("combat_swords")?.let { sw ->
                    rect.set(-19f * k, 3f * k, -3f * k, 18f * k); c.drawBitmap(sw, null, rect, pArt)
                }
                // fix/hold-tweaks (the Bind box: "I also cant see the current hold spells in each menu"): the slot's HOLD spell as Home's
                // badge, on the cluster's outer side ([drawHold]'s place and size)
                // (fix/hold-tweaks: a hold just placed in the Bind box - [holdLit] its position - wears the bound thing, lit, on its BADGE)
                if (holdLit == src + 1) drawSetHold(c, pos, pos >= 4, 0, litIcon)
                else hold?.invoke(src + 1)?.let { hi -> drawSetHold(c, pos, pos >= 4, hi) }
                c.restore()
                if (lit != null && src == lit - 1) {
                    c.save(); c.translate(px, py); c.scale(s / k, s / k)
                    drawLitOverlay(c, pos >= 4, litIcon)
                    // the slot's glyph badge stays on top of the highlight
                    drawGlyphBadge(c, 11.5f * k, -(if (pos >= 4) 8.5f else 11.5f) * k, pos, null, false, false)
                    c.restore()
                }
            }
        }
        drawCollapsed = savedCollapsed
        return true
    }

    /** fix/hold-tweaks: [drawSet]'s hold badge for the slot drawn at [drawn] (the canvas at its centre, the band's scale) */
    private fun drawSetHold(c: Canvas, drawn: Int, circle: Boolean, icon: Int, litIcon: Bitmap? = null) {
        val half = (if (circle) 38f else 40f) * k / 2f
        val iconHalf = half - 3f * k
        val (ox, oy) = HoldArt.outer(drawn)
        val bx = ox * (if (circle) 0.703f else 0.662f) * iconHalf
        val by = oy * (if (circle) 0.581f else 0.727f) * iconHalf
        val r = (if (circle) 0.486f else 0.468f) * iconHalf
        if (litIcon != null) {
            UiKit.glow(c, RectF(bx - r * 1.35f, by - r * 1.35f, bx + r * 1.35f, by + r * 1.35f), Color.rgb(255, 209, 0), 0.9f)
            HoldArt.badge(c, bx, by, r, litIcon, -1f, lit = true)
        } else HoldArt.badge(c, bx, by, r, Icons.get(icon) ?: UiKit.icon(icon), -1f, lit = false)
    }

    /** drawSet's In combat slots: a fight spell as a Btn (fightOverride's road), kept per position and icon */
    private val setFightBtns = HashMap<Long, Btn>()
    private fun setFightBtn(src: Int, icon: Int?, circle: Boolean): Btn? {
        if (icon == null || icon <= 0) return null
        val key = src * 1_000_000_000L + icon
        setFightBtns[key]?.let { if (it.shader == null) resolve(it, circle); return it }
        val b = Btn().apply { p = src + 1; k = "spell"; this.icon = icon; e = true }
        classify(b)
        resolve(b, circle)
        setFightBtns[key] = b
        return b
    }

    /** the highlighted slot: the bound spell's icon masked into the slot, and a gold ring */
    private fun drawLitOverlay(c: Canvas, circle: Boolean, icon: Bitmap?) {
        val half = (if (circle) 19f else 20f) * k
        val inner = half - 3f * k
        if (icon != null) {
            c.save()
            val clip = litClip; clip.reset()
            if (circle) clip.addCircle(0f, 0f, inner, Path.Direction.CW)
            else clip.addRoundRect(-inner, -inner, inner, inner, inner / 5f, inner / 5f, Path.Direction.CW)
            c.clipPath(clip)
            val w = icon.width.toFloat(); val hh = icon.height.toFloat()
            rect.set(-inner, -inner, inner, inner)
            // trim the baked bevel like every other icon here (7% each side)
            srcRect.set((w * 0.07f).toInt(), (hh * 0.07f).toInt(), (w * 0.93f).toInt(), (hh * 0.93f).toInt())
            c.drawBitmap(icon, srcRect, rect, pArt)
            c.restore()
        }
        pStroke.color = Theme.gold; pStroke.strokeWidth = 2.2f * k
        if (circle) c.drawCircle(0f, 0f, half + 1.5f * k, pStroke)
        else c.drawRoundRect(-half - 1.5f * k, -half - 1.5f * k, half + 1.5f * k, half + 1.5f * k, half / 5f, half / 5f, pStroke)
    }
    private val srcRect = android.graphics.Rect()
    private val litClip = Path()

    /**
     * UI Art's METAL RING on a bumper plate (RC7b, the user: "almost a metalic finish ... like the rings on the combat buttons"): the game's
     * own ring art (kit ring_square) laid along the plate's sides and its cut corner (buildPaths: R's cut (-9,-15.5)->(-19.5,-5), L's
     * (9,-15.5)->(19.5,-5)); the drawn edge (RC7) only while the picture is missing. [unit] = the plate's scale
     */
    private val plateBounds = RectF(-19.5f, -15.5f, 19.5f, 15.5f)
    private val cutRA = android.graphics.PointF(-9f, -15.5f); private val cutRB = android.graphics.PointF(-19.5f, -5f)
    private val cutLA = android.graphics.PointF(9f, -15.5f); private val cutLB = android.graphics.PointF(19.5f, -5f)
    private fun plateRing(c: Canvas, side: Int, unit: Float, lit: Boolean) {
        val path = if (side == 0) pathBadgeR else pathBadgeL
        if (!UiKit.ringShape(c, path, plateBounds, if (side == 0) cutRA else cutLA, if (side == 0) cutRB else cutLB, unit, lit = lit))
            UiKit.ringEdge(c, path, UiKit.RING_W / unit, lit = lit)
    }

    /** one shoulder plate (the original vector plates, sides swapped per the user) at a px centre and scale */
    private fun drawPlate(c: Canvas, h: Hud, side: Int, cx: Float, cy: Float, scale: Float) {
        var left = SP_RETICLE_FRIENDLY; var right = SP_RETICLE_HOSTILE
        when (layer) {
            FR -> { left = SP_RETICLE_FRIENDLY; right = SP_SHORTCUTS }
            HO -> { left = SP_SHORTCUTS; right = SP_RETICLE_HOSTILE }
            SC -> { left = SP_SHORTCUTS; right = SP_SHORTCUTS }
        }
        if (h.swapT) { val tt = left; left = right; right = tt }
        val heldNow = if (side == 0) padLb else padRb
        c.save()
        c.translate(cx, cy)
        c.scale(scale, scale)
        pBadgeFill.color = if (heldNow) BADGE_BG_HELD else BADGE_BG
        c.drawPath(if (side == 0) pathBadgeR else pathBadgeL, pBadgeFill)
        plateRing(c, side, scale, heldNow)              // the reticle / glyph drawn after it
        // f-chord-icons: the other half of the chord held = the radial's icon instead of the reticle
        val ci = if ((chordIconsOn() and (if (side == 0) ClassChord.ICON_L else ClassChord.ICON_R)) != 0) chordIcon(side == 0) else null
        if (ci != null) drawChordIcon(c, ci, 0f, -1f, 10f) else drawReticle(c, 0f, -1f, if (side == 0) left else right, 255)
        c.restore()
    }

    private fun drawShoulders(c: Canvas, h: Hud) {
        // icons per layer, as Blizzard's SetShoulderIcons(left, right), swapped by swapT
        var left = SP_RETICLE_FRIENDLY; var right = SP_RETICLE_HOSTILE
        when (layer) {
            FR -> { left = SP_RETICLE_FRIENDLY; right = SP_SHORTCUTS }
            HO -> { left = SP_SHORTCUTS; right = SP_RETICLE_HOSTILE }
            SC -> { left = SP_SHORTCUTS; right = SP_SHORTCUTS }
        }
        if (h.swapT) { val t = left; left = right; right = t }
        val on = chordIconsOn()
        for (side in 0..1) {
            val held = if (side == 0) padLb else padRb
            val kind = if (side == 0) left else right
            // f-chord-icons: the other half of the chord held = the radial's icon instead of the reticle
            val ci = if ((on and (if (side == 0) ClassChord.ICON_L else ClassChord.ICON_R)) != 0) chordIcon(side == 0) else null
            val plate = if (side == 0) aBadgeBgL else aBadgeBgR
            if (plate != null) {
                val pcx = ox + (if (side == 0) -133f else 133f) * k
                val pcy = oy - 64.5f * k
                drawCentered(c, plate, pcx, pcy, 50f, 45f)
                val icon = badgeArt(kind)
                if (ci != null) drawChordIcon(c, ci, pcx, pcy, 12f * k)
                else if (icon != null) drawCentered(c, icon, pcx, pcy, 50f, 45f)
                else {
                    c.save(); c.translate(pcx, pcy); c.scale(k, k)
                    drawReticle(c, 0f, 0f, kind, 255)
                    c.restore()
                }
                if (held) (if (side == 0) aBadgeHeldL else aBadgeHeldR)?.let { drawCentered(c, it, pcx, pcy, 50f, 45f) }
                continue
            }
            val bx = ox + (if (side == 0) -132f else 132f) * k
            val by = oy - 65f * k
            c.save()
            c.translate(bx, by)
            c.scale(k, k)
            pBadgeFill.color = if (held) BADGE_BG_HELD else BADGE_BG
            // sides swapped (user ruling): the plate cut at its top-LEFT sits on the left, as in the game
            c.drawPath(if (side == 0) pathBadgeR else pathBadgeL, pBadgeFill)
            plateRing(c, side, k, held)
            if (ci != null) drawChordIcon(c, ci, 0f, -1f, 10f) else drawReticle(c, 0f, -1f, kind, 255)
            c.restore()
        }
    }

    /**
     * The page tracker (pageunit.lua): 30-unit slots 30 apart, centred above the bar at +65.
     * Pages 1-3 are numericalpage-{n}-selected (current) / -normal (has actions) / -disabled
     * (empty), drawn 10 units beyond the slot; the special possess page is an "S" text slot.
     */
    private fun drawPageChips(c: Canvas, h: Hud) {
        val n = if (h.page == 4) 4 else 3
        val cy = oy - 65f * k
        val half = 11f * k
        for (i in 0 until n) {
            val cx = ox + (i - (n - 1) / 2f) * 30f * k
            val current = h.page == i + 1
            val filled = i < 3 && h.pages[i]
            if (i < 3) {
                val a = aPage[i * 3 + when { current -> 0; filled -> 1; else -> 2 }]
                if (a != null) { drawCentered(c, a, cx, cy, 50f, 50f); continue }
            } else {
                val bg = aPageSBg
                if (bg != null) {
                    drawCentered(c, bg, cx, cy, 30f, 30f)
                    if (current) aPageSFrame?.let { drawCentered(c, it, cx, cy, 30f, 30f) }
                    // GameFontNormalHuge: gold when it is the current page, white otherwise
                    pLabel.textSize = 16f * k
                    pLabel.textAlign = Paint.Align.CENTER
                    pLabel.color = if (current) Theme.gold else Color.WHITE
                    c.drawText(Tr.t(PAGE_TEXT[i]), cx, cy - (pLabel.ascent() + pLabel.descent()) / 2f, pLabel)
                    pLabel.textAlign = Paint.Align.LEFT
                    pLabel.textSize = 9f * k
                    continue
                }
            }
            pGlyph.textSize = 12f * k
            pFill.color = when { current -> CHIP_CURRENT; filled -> CHIP_FILLED; else -> CHIP_EMPTY }
            c.drawRoundRect(cx - half, cy - half, cx + half, cy + half, 3f * k, 3f * k, pFill)
            pStroke.strokeWidth = 0.8f * k
            pStroke.color = when { current -> Theme.gold; filled -> Theme.bronzeDim; else -> CHIP_EMPTY_EDGE }
            c.drawRoundRect(cx - half, cy - half, cx + half, cy + half, 3f * k, 3f * k, pStroke)
            pGlyph.color = when { current -> Theme.gold; filled -> Theme.textDim; else -> CHIP_EMPTY_TEXT }
            c.drawText(Tr.t(PAGE_TEXT[i]), cx, cy - (pGlyph.ascent() + pGlyph.descent()) / 2f, pGlyph)
            pGlyph.textSize = 10f * k
        }
    }

    /** a dark pill with a controller name (the vector fallback for a glyph tile) */
    private fun drawPill(c: Canvas, cx: Float, cy: Float, text: String, heightU: Float): Float {
        val ph = heightU * k
        pText.textSize = ph * 0.62f
        val w = max(pText.measureText(text) + ph * 0.8f, ph * 1.3f)
        pFill.color = BADGE
        c.drawRoundRect(cx - w / 2f, cy - ph / 2f, cx + w / 2f, cy + ph / 2f, ph / 2f, ph / 2f, pFill)
        pStroke.color = BADGE_EDGE; pStroke.strokeWidth = 0.5f * k
        c.drawRoundRect(cx - w / 2f, cy - ph / 2f, cx + w / 2f, cy + ph / 2f, ph / 2f, ph / 2f, pStroke)
        pText.color = GLYPH_INK
        pText.textAlign = Paint.Align.CENTER
        c.drawText(Tr.t(text), cx, cy - (pText.ascent() + pText.descent()) / 2f, pText)
        pText.textAlign = Paint.Align.LEFT
        return w
    }

    private fun pillWidth(text: String, heightU: Float): Float {
        val ph = heightU * k
        pText.textSize = ph * 0.62f
        return max(pText.measureText(text) + ph * 0.8f, ph * 1.3f)
    }

    /** a glyph tile (inkU units tall) left-aligned at x, or its name in a pill; returns the width */
    private fun drawGlyphAt(c: Canvas, a: Art?, name: String, x: Float, cy: Float, inkU: Float): Float {
        if (a != null) {
            val w = inkWidth(a, inkU)
            drawInk(c, a, x + w / 2f, cy, inkU)
            return w
        }
        val w = pillWidth(name, inkU * 0.85f)
        drawPill(c, x + w / 2f, cy, name, inkU * 0.85f)
        return w
    }

    /**
     * The layer name, top left: the word alone for Base, the modifier glyph(s) for the trigger
     * layers, and glyph + word for the shoulder layers (the shoulder that opens them, per swapT).
     */
    private fun drawLayerLabel(c: Canvas, li: Int, h: Hud) {
        if (li == N) { drawLabel(c, layerLabel[N]); return }
        val lb = aLb; val rb = aRb
        val g1: Art?; val g2: Art?; val n1: String; val n2: String?; val word: String?
        when (li) {
            LT -> { g1 = aLt; n1 = nameLt; g2 = null; n2 = null; word = null }
            RT -> { g1 = aRt; n1 = nameRt; g2 = null; n2 = null; word = null }
            LR -> { g1 = aLt; n1 = nameLt; g2 = aRt; n2 = nameRt; word = null }
            FR -> { g1 = if (h.swapT) rb else lb; n1 = if (h.swapT) nameRb else nameLb; g2 = null; n2 = null; word = layerLabel[FR] }
            HO -> { g1 = if (h.swapT) lb else rb; n1 = if (h.swapT) nameLb else nameRb; g2 = null; n2 = null; word = layerLabel[HO] }
            else -> { g1 = lb; n1 = nameLb; g2 = rb; n2 = nameRb; word = layerLabel[SC] }
        }
        // no art yet: the old text label
        if (g1 == null || (n2 != null && g2 == null)) { drawLabel(c, layerLabel[li]); return }
        val cy = margin + LABEL_INK * k / 2f
        var x = margin + drawGlyphAt(c, g1, n1, margin, cy, LABEL_INK)
        if (n2 != null) {
            val plus = aPlus
            x += 2f * k
            if (plus != null) x += drawInk(c, plus, x + inkWidth(plus, PLUS_INK) / 2f, cy, PLUS_INK) + 2f * k
            x += drawGlyphAt(c, g2, n2, x, cy, LABEL_INK)
        }
        if (word != null) {
            pLabel.color = Theme.gold
            c.drawText(Tr.t(word), x + 4f * k, cy - (pLabel.ascent() + pLabel.descent()) / 2f, pLabel)
        }
    }

    /** replaces the game's hint panel (GamepadPersistentInputLegend): glyph + one word */
    private fun drawLegend(c: Canvas, h: Hud) {
        val cy = height - margin - LEGEND_INK * k / 2f
        var x = margin
        for (i in 0 until 4) {
            val name = when (i) { 0 -> nameLb; 1 -> nameRb; 2 -> "R3"; else -> "L3" }
            // the shoulder glyphs show their pressed art while that shoulder is held
            val a = when (i) {
                0 -> if (padLb) aLbP ?: aLb else aLb
                1 -> if (padRb) aRbP ?: aRb else aRb
                2 -> aR3
                else -> aL3
            }
            val word = when (i) {
                0 -> if (h.swapT) "Enemy" else "Friendly"
                1 -> if (h.swapT) "Friendly" else "Enemy"
                2 -> "Ping"
                else -> "Run"
            }
            val gw = if (a != null) {
                val w = inkWidth(a, LEGEND_INK)
                drawInk(c, a, x + w / 2f, cy, LEGEND_INK)
                w
            } else {
                val w = pillWidth(name, 11f)
                drawPill(c, x + w / 2f, cy, name, 11f)
                w
            }
            pText.textSize = 7f * k
            pText.color = Theme.text
            val tx = x + gw + 3f * k
            c.drawText(Tr.t(word), tx, cy - (pText.ascent() + pText.descent()) / 2f, pText)
            x = tx + pText.measureText(word) + 10f * k
        }
    }

    /** m232 B BOUND: under B's binding the cue that its hold is Back ("Hold B Back", where B's red Back showed) */
    /** m232 B BOUND (the user on test 1634: "For the hold b back it should show the little red home spiral as its hold icon"): B's hold
     *  badge, as any button's hold spell wears it ([drawSetHold]'s corner and size), with the bar Home button's red swirl in it */
    /** fix/hold-ring-full (test 1668; the user on 1667: "the charging hold effect is missing on the B button"): B's charge ring round its
     *  swirl while B's press is kept for its hold (HoldCast.watch: the holdmap's bare:7, B's Back on HOLD - a double tap draws none, the
     *  watch's own check), filling to the moment letting go surely runs Back, full ("charged") from there while held, gone AT the
     *  release (the 1668 review: no beat after it). Its big face never changes (Back is no spell: no takeover is drawn). The ms to the
     *  next frame it needs */
    private fun drawHoldBack(c: Canvas, cx: Float, cy: Float, drawn: Int): Long {
        val s = c.save()
        c.translate(cx, cy)
        val iconHalf = 38f * k / 2f - 3f * k
        val (ox, oy) = HoldArt.outer(drawn)
        val bx = ox * 0.703f * iconHalf; val by = oy * 0.581f * iconHalf; val br = 0.486f * iconHalf
        val w = HoldCast.watch
        val up = SystemClock.uptimeMillis()
        val pos = HoldRelease.posOfCtl(HoldRelease.B)
        // the 1668 review: only while B is HELD - gone at the release (no beat after it: Back has run, nothing is left to show), and
        // full ("charged") while still held after B's own fire at F (its Back ran then)
        val mine = w.pressedAt(pos) >= 0L && !w.waiting(pos, up)               // (let go and waiting for its fire: up, gone)
        val fh = mine && w.firedHeld(pos)
        val ch = if (!mine) -1f else if (fh) 1f else w.charge(pos, up)
        HoldArt.badge(c, bx, by, br, HoldArt.bBackIcon(), -1f, lit = ch >= 0f)
        if (ch >= 0f) HoldArt.chargeRing(c, bx, by, br, ch, fh || w.charged(pos, up))
        c.restoreToCount(s)
        return if (mine) 16L else Long.MAX_VALUE
    }

    /** PadMap m242 B'S BACK ON A DOUBLE TAP (the user, 2026-12-14: "I want to be able to change the B buttons back from hold to double tap
     *  as an option"): the holdmap's md says the bare B's Back is a double tap now (fights and Party mode: [HoldCast.modes], bare:7 d 1) */
    private fun bBackDt(): Boolean = HoldCast.modes[HoldCast.key(0, 7)]?.dbl == true
    private val pBDt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    /** m242: B's cue on a double tap ([DT_B_BACK]: "2x" beside the red swirl badge - double-tap B for Back), never a ring there */
    private fun drawBackDt(c: Canvas, cx: Float, cy: Float, drawn: Int) {
        val iconHalf = 38f * k / 2f - 3f * k
        val (ox, oy) = HoldArt.outer(drawn)
        val r = 0.486f * iconHalf
        val bx = cx + ox * 0.703f * iconHalf
        val by = cy + oy * 0.581f * iconHalf
        val word = Tr.t(DT_B_BACK)
        pBDt.textSize = r * 1.15f
        // left of the badge (below it runs off the band's bottom), its middle on the badge's
        val tx = bx - r - pBDt.measureText(word) / 2f - 2f * k
        val ty = by + pBDt.textSize * 0.36f
        pBDt.style = Paint.Style.STROKE; pBDt.strokeWidth = 2.6f * k / 3f + 1.5f; pBDt.color = 0xFF14100C.toInt()
        c.drawText(word, tx, ty, pBDt)
        pBDt.style = Paint.Style.FILL; pBDt.color = Theme.parchment
        c.drawText(word, tx, ty, pBDt)
    }

    /** the controller reader is down: a small crossed-out pad, top right */
    private fun drawPadOff(c: Canvas) {
        c.save()
        c.translate(width - margin - 8f * k, margin + 5f * k)
        c.scale(k, k)
        pStroke.color = Theme.dim
        pStroke.strokeWidth = 0.9f
        c.drawPath(pathPad, pStroke)
        pStroke.color = Theme.warn
        c.drawLine(-7f, -5f, 7f, 5f, pStroke)
        c.restore()
    }

    // =================================================================== vector art (unit space)

    private fun buildPaths() {
        // D-pad arrows: left, up, right, down
        pathArrow[0].apply { moveTo(-1f, 0f); lineTo(0.6f, -1f); lineTo(0.6f, 1f); close() }
        pathArrow[1].apply { moveTo(0f, -1f); lineTo(1f, 0.6f); lineTo(-1f, 0.6f); close() }
        pathArrow[2].apply { moveTo(1f, 0f); lineTo(-0.6f, 1f); lineTo(-0.6f, -1f); close() }
        pathArrow[3].apply { moveTo(0f, 1f); lineTo(-1f, -0.6f); lineTo(1f, -0.6f); close() }
        pathPsTri.apply { moveTo(0f, -1f); lineTo(0.95f, 0.72f); lineTo(-0.95f, 0.72f); close() }
        pathJumpTri.apply { moveTo(0f, -0.78f); lineTo(0.78f, 0.6f); lineTo(-0.78f, 0.6f); close() }
        // a running, leaping figure inside the jump triangle (head drawn separately)
        pathJumper.apply {
            moveTo(0.03f, -0.2f); lineTo(-0.06f, 0.14f)                        // body
            moveTo(-0.24f, -0.06f); lineTo(0.02f, -0.12f); lineTo(0.22f, -0.2f) // arms
            moveTo(-0.06f, 0.14f); lineTo(-0.26f, 0.26f); lineTo(-0.32f, 0.44f) // back leg
            moveTo(-0.06f, 0.14f); lineTo(0.12f, 0.28f); lineTo(0.08f, 0.46f)   // front leg
        }
        // an open hand: palm, four fingers, thumb
        pathHand.apply {
            addRoundRect(-0.34f, -0.02f, 0.3f, 0.56f, 0.16f, 0.16f, Path.Direction.CW)
            addRoundRect(-0.34f, -0.46f, -0.2f, 0.1f, 0.07f, 0.07f, Path.Direction.CW)
            addRoundRect(-0.17f, -0.6f, -0.03f, 0.1f, 0.07f, 0.07f, Path.Direction.CW)
            addRoundRect(0.0f, -0.56f, 0.14f, 0.1f, 0.07f, 0.07f, Path.Direction.CW)
            addRoundRect(0.17f, -0.42f, 0.3f, 0.1f, 0.07f, 0.07f, Path.Direction.CW)
            moveTo(0.26f, 0.12f); lineTo(0.56f, -0.12f); lineTo(0.64f, -0.02f); lineTo(0.3f, 0.34f); close()
        }
        // a loot sack
        pathSack.apply {
            addOval(-0.5f, -0.12f, 0.5f, 0.66f, Path.Direction.CW)
            moveTo(-0.2f, -0.18f); lineTo(0.2f, -0.18f); lineTo(0.34f, -0.52f)
            lineTo(0.1f, -0.4f); lineTo(0f, -0.56f); lineTo(-0.1f, -0.4f); lineTo(-0.34f, -0.52f); close()
        }
        // a five-point star (raid marker stand-in)
        pathStar.apply {
            for (i in 0 until 10) {
                val ang = Math.PI / 2 + i * Math.PI / 5
                val rr = if (i % 2 == 0) 0.7 else 0.3
                val x = (Math.cos(ang) * rr).toFloat(); val y = (-Math.sin(ang) * rr).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        // shoulder badges, 39x31 units, the inner top corner cut like the game's plates
        pathBadgeL.apply {
            moveTo(-19.5f, -15.5f); lineTo(9f, -15.5f); lineTo(19.5f, -5f)
            lineTo(19.5f, 15.5f); lineTo(-19.5f, 15.5f); close()
        }
        pathBadgeR.apply {
            moveTo(19.5f, -15.5f); lineTo(-9f, -15.5f); lineTo(-19.5f, -5f)
            lineTo(-19.5f, 15.5f); lineTo(19.5f, 15.5f); close()
        }
        // a small gamepad outline, 16x10 units
        pathPad.apply {
            addRoundRect(-8f, -4f, 8f, 4f, 3f, 3f, Path.Direction.CW)
            addCircle(-4.2f, 0f, 1.2f, Path.Direction.CW)
            addCircle(4.2f, 0f, 1.2f, Path.Direction.CW)
        }
    }

    companion object {
        /** fix/cast-glow: a button casts the running cast - its spell (or its rank badge's override) is the cast's id, or (no id said, a
         *  macro's / an item's button, a talent's override) its picture is the cast's icon */
        fun castMatch(spell: Int, rk: Int, icon: Int, castId: Int, castIcon: Int): Boolean =
            (castId > 0 && (spell == castId || rk == castId)) || (castIcon > 0 && icon == castIcon)
        /** fix/cast-glow: the casting glow behind the button (the hold-to-cast casting gold, soft) and how long past the cast's end */
        private val CAST_GLOW = Color.argb(150, 246, 214, 56)
        private const val CAST_GRACE_MS = 150.0
        /** [cdJustOver]: a state document read just before a cooldown's end lands this much after it at most */
        private const val STATE_LAG_MS = 250L
        /** bright, unsaturated pixels -> red (by their brightness); everything else as it was */
        fun redLetter(src: Bitmap): Bitmap {
            val w = src.width; val h = src.height
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            for (i in px.indices) {
                val c = px[i]
                val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
                val bright = ((mn - 70) / 70f).coerceIn(0f, 1f)
                val neutral = (1f - (mx - mn - 12) / 30f).coerceIn(0f, 1f)
                val wgt = bright * neutral
                if (wgt <= 0f) continue
                val tr = minOf(255, mx + 20); val tg = (mx * 0.22f).toInt(); val tb = (mx * 0.18f).toInt()
                px[i] = (c and 0xFF000000.toInt()) or
                    ((r + (tr - r) * wgt).toInt() shl 16) or ((g + (tg - g) * wgt).toInt() shl 8) or (b + (tb - b) * wgt).toInt()
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }
        /** b-class-takeover: the stick counts as back in the middle under this; a closed wheel lets the controller go then, or after [CLASS_FREE_MS] */
        const val CLASS_NEUTRAL = 0.3f
        const val CLASS_FREE_MS = 1_500L
        /** b-class-free-gap: the free's tap waits this long after the last bumper / trigger change (the tap-timing rule, as LB's 180) */
        const val CLASS_TAP_GAP_MS = 180L
        /** ClassPetKeys: a pet ability's button glyph on the class wheel, in the wheel's units (the icon is 98 across, the autocast ring
         *  56 + 6 %): its size, and its centre's distance from the slot's centre toward the spot's side (CLASS_KEY_DX / DY: top, right,
         *  bottom, left) - out past the ring, still inside the wheel's 520 box on the outer side */
        const val CLASS_KEY_GLYPH = 46f
        const val CLASS_KEY_OFF = 70f
        private val CLASS_KEY_DX = floatArrayOf(0f, 1f, 0f, -1f)
        private val CLASS_KEY_DY = floatArrayOf(-1f, 0f, 1f, 0f)
        private val NO_KEYS = IntArray(ClassPetKeys.SPOTS) { -1 }
        // layers: the four trigger layers carry state, the three shoulder layers do not
        private const val N = 0; private const val LT = 1; private const val RT = 2; private const val LR = 3
        /** the toolbar's Left / Right pictures cross-fade on a change that is not a swap (SPEC section 10: after Save, the new `d`) */
        const val ROOM_FADE_MS = 120L
        private const val FR = 4; private const val HO = 5; private const val SC = 6
        private const val LAYERS = 7
        private const val STATE_LAYERS = 4
        /** PadMap m242: B's cue when its Back is a double tap (two taps: Back) */
        const val DT_B_BACK = "2x"
        private val LAYER_KEYS = arrayOf("n", "lt", "rt", "lr", "fr", "ho", "sc")

        // ActionBarStyles.lua, expanded bar: D-pad squares 40u (L, U, R, D), face circles 38u (L, T, R, B)
        private val POS_X = floatArrayOf(-119f, -75f, -31f, -75f, 32f, 70f, 108f, 70f)
        private val POS_Y = floatArrayOf(0f, 23f, 0f, -23f, 0f, 23f, 0f, -23f)
        // ---- the Home page's bars band (wow-companion-design/home/SPEC.md part 5), frame px, y from the frame top
        private const val FRAME_W = 1240f
        /** p-swing-timer: the swing line's frame time (~30 fps) */
        private const val SWING_FRAME_MS = 33L
        private const val BAND_K = 4.05f                 // 162 px TAKEOVER square / 40 units
        private const val BAND_ROW_TOP = CastBarPlace.ROW_TOP; private const val BAND_TAKE_TOP = CastBarPlace.TAKE_TOP
        private const val BAND_ROW_H = 112f; private const val BAND_TAKE_H = 354f
        /** per slot (0..3 D-pad L/U/R/D, 4..7 face left/top/right/bottom): left x, top y, side */
        private val ROW_SLOT = CastBarPlace.ROW_SLOT
        private val TAKE_SLOT = CastBarPlace.TAKE_SLOT
        /** collapsed bar (a window owns the pad): squares 32 at L(-92,0) U(-58,17) R(-24,0) D(-58,-17),
         *  circles 30 at X(25,0) Y(55,18) B(85,0) A(55,-18) -- actionbarstyles.lua collapsed style */
        private val COL_POS_X = floatArrayOf(-92f, -58f, -24f, -58f, 25f, 55f, 85f, 55f)
        private val COL_POS_Y = floatArrayOf(0f, 17f, 0f, -17f, 0f, 18f, 0f, -18f)

        // face glyph letters (vector fallback), by position left / top / right / bottom
        private val NINTENDO_LETTERS = arrayOf("Y", "X", "A", "B")  // Nintendo = the Thor's print
        /** f-abxy-split: by ACTION (Blizzard's face 5..8 = Xbox X / Y / B / A): its letter, its art name, its PlayStation shape */
        private val ACTION_LETTERS = arrayOf("X", "Y", "B", "A")
        private val XBOX_NAMES = arrayOf("x", "y", "b", "a")
        private val PS_NAMES = arrayOf("square", "triangle", "circle", "cross")
        private val IDENTITY = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7)
        /** slots 4..7 = face left / top / right / bottom; Blizzard's 5..8 are Xbox X / Y / B / A there */
        private val NINTENDO_FACE_SWAP = intArrayOf(0, 1, 2, 3, 5, 4, 7, 6)
        private val PAGE_TEXT = arrayOf("1", "2", "3", "S")

        private const val SP_NONE = 0
        private const val SP_INSPECT = 1
        private const val SP_BACK = 2
        private const val SP_JUMP = 3
        private const val SP_HAND = 4
        private const val SP_LOOT = 5
        /** p35: [commands]' picture for the Home Bar command (HomeFightFace): the bar Home button's own face */
        const val HOME_SWIRL = -2
        /** PadMap m170's commands: their kit pictures in [commands] (HomeFightFace.commandIcons) */
        const val KIT_PTT = -3
        const val KIT_PS_MENU = -4
        val KIT_CMDS = mapOf(KIT_PTT to UiKit.CMD_PTT_ART, KIT_PS_MENU to "ricon_quests")
        private const val SP_ARROW_L = 6        // L, U, R, D must stay consecutive
        private const val SP_ARROW_U = 7
        private const val SP_ARROW_R = 8
        private const val SP_ARROW_D = 9
        private const val SP_RETICLE_FRIENDLY = 10
        private const val SP_RETICLE_HOSTILE = 11
        private const val SP_SHORTCUTS = 12
        private const val SP_STAR = 13
        private const val SP_BANG = 14
        private const val SP_DOT = 15


        private const val ATTACK_SPELL = 6603
        private const val STALE_MS = CastStale.STALE_MS
        /** hold to talk's line under the D-pad, px tall */
        const val TALK_LINE_H = 64f
        /** hold to talk's pop-up: the tabs, the big microphone, the words */
        const val TALK_PANEL_H = 360f
        private const val TRIG_X = 76f           // frame px (1240 wide): a chip's centre under its bumper (UI Art)
        private const val TRIG_BOTTOM = 60f      // ... and its centre this far above the band's bottom
        private const val TRIG_W = 84f; private const val TRIG_H = 56f
        /** feat/app-wings: a slot's drawn reach past its centre (its focus glow, badges, the hold's big face), a share of its side */
        private const val WING_SLOT_REACH = 0.75f
        private const val TRIG_JOIN = 64f        // both held: each chip this far from the centre
        private const val TRIG_PLUS = 30f        // the "+" between them
        private const val TRIG_IN_MS = 180f; private const val TRIG_OUT_MS = 150f
        private const val BUMPER_GLYPH = 46f     // L / R on the bumper plates (UI Art, section 5)
        private const val STRIP_DIM = 89         // alpha 0.35: a trigger that is not held
        private const val SWING_H = 4f           // px: the swing fill along the bottom edge
        private val SWING_GREY = Color.rgb(150, 146, 138)   // the swing fill (the game's grey timer bar)
        private const val FLASH_SWING = 1; private const val FLASH_CAST = 2; private const val FLASH_FAIL = 3
        private const val SWING_FLASH_MS = 250L
        private const val BAR_H = 14f                  // the bar's height at 1240 wide (UI Art)
        private const val DS_MACRO_PREFIX = "DS Bar"   // Spellbook's companion macros: DS Bar Left / Open / Right
        private const val SWING_GRACE = 0.5      // swing lengths the line waits dimmed for the next swing
        /** P4: the fight preview's stand-in swing (ms; edit mode only: [swingPreview]) */
        const val PREVIEW_SWING_MS = 2600L
        private const val FOCUS_MS = 330L          // *ShadowFocus alpha 1 -> 0.4
        private const val GLOW_TOP_MS = 300f       // trigger GlowTop alpha 1 -> 0
        private const val GLOW_BOTTOM_MS = 500L    // trigger GlowBottom alpha 0.7 -> 0.2
        private const val PRESS_MS = 150L
        private const val PRESS_FLASH_MS = 180L    // the bright flash after a physical press

        // art: sizes are the OPAQUE part of a glyph tile, in UI units
        private const val INK_ALPHA = 160
        private const val BADGE_INK = 15f          // button prompt glyph (15x15, ActionBarStyles.lua)
        private const val TRIG_INK = 21f           // modifier glyph: fills the 62x62 GlowTop outline
        private const val PLUS_INK = 7f
        private const val LABEL_INK = 13f
        private const val LEGEND_INK = 13f
        /** action-button texcoord trim: the icon art's baked bevel lives outside 0.07..0.93 */
        private const val ICON_CROP = 0.07f
        private val DPAD_NAMES = arrayOf("left", "up", "right", "down")
        private const val FLASH_MS = 400L
        private const val CLOCK_REBASE_S = 10.0

        private val WELL = Color.rgb(10, 8, 6)
        private val PLATE = Color.rgb(43, 35, 18)
        private val PLATE_OFF = Color.rgb(28, 23, 13)
        private val EMPTY_INNER = Color.rgb(60, 50, 34)
        private val EMPTY_INNER_OFF = Color.rgb(34, 28, 20)
        private val RING_OFF = Color.rgb(110, 92, 58)
        private val RING_PRESSED = Color.rgb(255, 232, 170)
        private val RING_CHECKED = Color.rgb(255, 236, 140)
        private val SWEEP = Color.argb(185, 0, 0, 0)
        private val ESTIMATE = Color.argb(230, 170, 205, 255)
        private val BADGE = Color.rgb(30, 27, 24)
        private val BADGE_EDGE = Color.rgb(150, 140, 120)
        /** a key name's letters when the slot is out of range / short of mana (the game's red hotkey text) */
        private val GLYPH_RED = Color.rgb(255, 72, 56)
        private val GLYPH_INK = Color.rgb(230, 225, 215)
        private val BADGE_BG = Color.rgb(28, 22, 15)
        private val BADGE_BG_HELD = Color.rgb(58, 46, 26)
        private val FRIENDLY = Color.rgb(96, 214, 80)
        private val HOSTILE = Color.rgb(235, 60, 50)
        private val CHIP_CURRENT = Color.rgb(40, 32, 18)
        private val CHIP_FILLED = Color.rgb(22, 18, 12)
        private val CHIP_EMPTY = Color.rgb(16, 13, 10)
        private val CHIP_EMPTY_EDGE = Color.rgb(40, 33, 22)
        private val CHIP_EMPTY_TEXT = Color.rgb(80, 72, 58)

        private fun withAlpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

        /** one background thread for every CastView's art decoding (see loadArt) */
        private val ART_EXEC: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread({ BgThreads.lower(); r.run() }, "cast-art").apply { isDaemon = true }   // fix/app-contention: background priority (BgThreads), the game and our UI first
        }

        /** one art file, decoded, its metal in the theme's ([metal]; ThemePresets.isCastMetal) and ink-measured; ART_EXEC only; null
         *  when missing or unreadable */
        private fun decodeArt(name: String, metal: Metal?): Art? = try {
            val f = ArtHarvest.file("ui/cast/$name.png")
            if (f.canRead()) BitmapFactory.decodeFile(f.path)?.let { b ->
                Art(if (metal != null && ThemePresets.isCastMetal(name)) UiKit.recolour(b, metal) else b)
            } else null
        } catch (t: Throwable) {
            null
        }

        // ---- tolerant JSON readers: Safety.lua sends control-character sentinels for secret /
        // absent / failed values, and empty Lua tables arrive as [] rather than {}
        private fun isSentinel(s: String) = s.isEmpty() || s[0].code <= 3

        private fun jb(v: Any?, def: Boolean): Boolean = when (v) {
            is Boolean -> v
            is Number -> v.toDouble() != 0.0
            is String -> when {
                isSentinel(v) -> def
                v == "true" || v == "1" -> true
                v == "false" || v == "0" -> false
                else -> def
            }
            else -> def
        }

        private fun ji(v: Any?, def: Int): Int = when (v) {
            is Number -> v.toInt()
            is Boolean -> if (v) 1 else 0
            is String -> if (isSentinel(v)) def else v.toDoubleOrNull()?.toInt() ?: def
            else -> def
        }

        private fun jd(v: Any?): Double = when (v) {
            is Number -> v.toDouble()
            is String -> if (isSentinel(v)) Double.NaN else v.toDoubleOrNull() ?: Double.NaN
            else -> Double.NaN
        }

        /** a clean boolean, or null when the value is absent, a sentinel or anything else */
        private fun jbOrNull(v: Any?): Boolean? = when (v) {
            is Boolean -> v
            is Number -> v.toDouble() != 0.0
            "true", "1" -> true
            "false", "0" -> false
            else -> null
        }

        private fun str(v: Any?): String? = if (v is String && !isSentinel(v)) v else null
    }
}

/**
 * p-swing-timer (batch 12, the user: "swing timer also turned off cast bar, they should be seperate"): what Home's bottom line shows,
 * pure. [swingOn] false hides the SWING (its fill, its restart flash, its wake-up), never the CAST bar or a cast's flash. Times on the
 * app's clock in ms; NaN = none. [wakeMs]: when a swing that starts ahead begins (Long.MAX_VALUE = nothing to wake for).
 */
/**
 * f-cast-bar-art (the user, 15 Oct: "The cast bar right now is boring, can we use the in game art on it with the glow and the sparkles?"):
 * the game's own casting bar's TIMINGS and SIZES, read from blizzard_uipanels_game/mainline/castingbarframe.xml and
 * shared/castingbarframe.lua, in the game's units (y up). Pure, so the look is checked off-device.
 */
internal object CastFx {
    /** a finish: FlashAnim 0.2 s while FadeOutAnim waits 0.2 s, then fades the whole bar over 0.3 s */
    const val FINISH_MS = 500L
    /** an interrupt / failure: HoldFadeOutAnim holds 1.0 s, then fades over 0.3 s */
    const val FAIL_MS = 1300L
    /** fix/badges-cast: a cast run past its end with no end word yet keeps Home's info block small this long after its end (the bar's own
     *  100 ms tail, then the word's wait: a late word's finish shows with no grow-and-shrink-again in between; no word at all, back then) */
    const val END_WAIT_MS = 400L
    /** StandardFinish loops: its longest piece (Flakes03) starts 0.25 s in and runs 0.5 s */
    const val LOOP_MS = 750L
    /** the game's bar width in units (the outer glow is 222 = 208 + its 7-unit halo each side) */
    const val BAR_W = 208f
    const val INT_GLOW_W = 222f; const val INT_GLOW_H = 25f
    const val GLOW_LINE = 0; const val FLAKES1 = 1
    /** Cast_Standard_GlowLine 483 x 244 at scale 0.51 */
    const val GLOW_LINE_H = 244f * 0.51f
    /** Cast_Standard_Flakes01-03 at scale 0.5 */
    val FLAKE_W = floatArrayOf(109.5f, 128f, 102.5f); val FLAKE_H = floatArrayOf(23f, 37f, 17.5f)
    /** Cast_Channel_Sparkles_01 / 02 at scale 0.5 */
    val SPARKLE_W = floatArrayOf(24f, 32.5f); val SPARKLE_H = floatArrayOf(7.5f, 8.5f)

    /** the name's size (a share of the thin bar's height) and its margin, frame px */
    const val NAME_SIZE = 0.86f; const val NAME_PAD = 12f

    /** [name] cut to [room] px with an ellipsis ([width] measures), whole when it fits */
    fun fit(name: String, room: Float, width: (String) -> Float): String {
        if (width(name) <= room) return name
        var n = name.length
        while (n > 1 && width(name.substring(0, n).trimEnd() + "\u2026") > room) n--
        return name.substring(0, n).trimEnd() + "\u2026"
    }

    /** the whole bar's alpha [t] ms into a finish ([fail]: the interrupt's hold) */
    fun barAlpha(fail: Boolean, t: Long): Float {
        val hold = if (fail) 1000L else 200L
        return if (t <= hold) 1f else (1f - (t - hold) / 300f).coerceIn(0f, 1f)
    }
    /** the Flash (the full glow) in over 0.2 s */
    fun flashAlpha(t: Long): Float = (t / 200f).coerceIn(0f, 1f)
    /** InterruptGlow: 1 at once, to 0 over 1 s */
    fun interruptGlow(t: Long): Float = (1f - t / 1000f).coerceIn(0f, 1f)
    /** InterruptShakeAnim, in units (x, y up): 0.1 s still, then a step every 0.05 s: (-1,1), (1,-2), (1,2), (-1,-1) cumulative */
    fun shake(t: Long): FloatArray = when {
        t < 150L -> floatArrayOf(0f, 0f)
        t < 200L -> floatArrayOf(-1f, 1f)
        t < 250L -> floatArrayOf(0f, -1f)
        t < 300L -> floatArrayOf(1f, 1f)
        else -> floatArrayOf(0f, 0f)
    }

    private fun easeIn(f: Float) = f * f
    private fun easeOut(f: Float) = 1f - (1f - f) * (1f - f)
    private fun easeInOut(f: Float) = if (f < 0.5f) 2f * f * f else 1f - 2f * (1f - f) * (1f - f)
    private fun prog(t: Long, delay: Long, dur: Long) = ((t - delay).toFloat() / dur).coerceIn(0f, 1f)

    /** StandardFinish: a piece's centre (units above the bar's centre) [t] ms into the finish; each holds its end until the loop restarts */
    fun standardY(piece: Int, t: Long): Float {
        val tl = t % LOOP_MS
        return when (piece) {
            GLOW_LINE -> -100f + 220f * prog(tl, 0, 500)
            FLAKES1 -> -25f + 100f * easeIn(prog(tl, 0, 500))
            FLAKES1 + 1 -> -45f + 90f * easeOut(prog(tl, 0, 500))
            else -> -25f + 25f * easeIn(prog(tl, 250, 500))
        }
    }

    /** how many game-bar widths of flakes a [w] px bar of unit [u] px holds (at least one) */
    fun copies(w: Float, u: Float): Int = if (u <= 0f) 1 else maxOf(1, kotlin.math.round(w / (BAR_W * u)).toInt())

    /** ChannelFinish's BaseGlow: (alpha, x scale): 0 -> 0.5 over 0.3 s and 1 -> 4 wide over 0.5 s, then 0.5 -> 0 over 0.2 s */
    fun channelBase(t: Long): Pair<Float, Float> {
        val a = if (t < 600L) 0.5f * prog(t, 0, 300) else 0.5f * (1f - prog(t, 600, 200))
        return a to (1f + 3f * prog(t, 0, 500))
    }
    /** WispGlow: 1 at once, fading over 0.5 s after the first 0.6 s (the order-1 pieces' end) */
    fun wispAlpha(t: Long): Float = 1f - prog(t, 600, 500)
    /** Sparkles [i]: (x offset units, degrees, alpha): 01 +40 and 45 deg in 0.5 s (IN); 02 after 0.1 s +20 and -45 deg (IN_OUT) */
    fun sparkle(i: Int, t: Long): FloatArray = if (i == 0)
        floatArrayOf(40f * easeIn(prog(t, 0, 500)), 45f * prog(t, 0, 500), 1f - prog(t, 600, 500))
    else floatArrayOf(20f * easeInOut(prog(t, 100, 500)), -45f * prog(t, 100, 500), 1f - prog(t, 600, 500))
}

/**
 * b-cast-bar-size (the user's pick A, then "It cannot overlap with the buttons at all" and "There is waaay to much blank space"): WHERE the
 * cast bar and its name plate go, and where the band's buttons are, in view px. Pure (no android.*), so the zero-overlap rule is checked
 * off-device against the real slot table. The band is 1240 frame px wide; [s] = view px per frame px.
 */
internal object CastBarPlace {
    const val FRAME_W = 1240f
    const val ROW_TOP = 8f; const val TAKE_TOP = 10f
    const val ROW_H = 112f; const val TAKE_H = 354f
    /** the bar 1x (at rest) and 2x (in a fight), a hair each side */
    const val BAR = 14f; const val GAP = 2f
    /** in a fight: the buttons move down this much (just past the 2x bar: the slots keep their own 8 px margin) */
    const val TOP_STRIP = 26f
    /** at rest: the strip under the buttons */
    const val REST_STRIP = GAP + BAR + GAP
    /** the bar's ends in a fight: inside the LB / RB plates (14 + 124 wide each, a gap) */
    const val TOP_INSET = 150f
    /** the name plate: its height, its widest (the gap between the D-pad's Up and the faces' top button), its text's room and size */
    const val PLATE_H = 30f; const val PLATE_MAX = 300f; const val PLATE_PAD = 44f; const val NAME_PX = 20f

    /** per slot (0..3 D-pad L/U/R/D, 4..7 face left/top/right/bottom): left x, top y, side (frame px) */
    val ROW_SLOT = floatArrayOf(
        160f, 14f, 100f,   266f, 14f, 100f,   478f, 14f, 100f,   372f, 14f, 100f,
        662f, 14f, 100f,   768f, 14f, 100f,   980f, 14f, 100f,   874f, 14f, 100f)
    val TAKE_SLOT = floatArrayOf(
        84f, 106f, 162f,   252f, 18f, 162f,   420f, 106f, 162f,  252f, 194f, 162f,
        664f, 110f, 156f,  810f, 22f, 156f,   956f, 110f, 156f,  810f, 198f, 156f)

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    /** DIAMONDS: each group grows around its own centre (D-pad x 333, face x 888 in frame px) */
    private fun groupCx(pos: Int) = if (pos < 4) 333f else 888f

    /** slot [pos]'s box (centre x, centre y, side) in view px into [out]: [t] ROW 0 .. TAKEOVER 1, [sx] the scale, [xo] / [yo] offsets */
    fun slot(pos: Int, diamonds: Boolean, t: Float, sx: Float, xo: Float, yo: Float, width: Float, out: FloatArray) {
        val top = lerp(ROW_TOP, TAKE_TOP, t)
        val size = lerp(ROW_SLOT[pos * 3 + 2], TAKE_SLOT[pos * 3 + 2], t)
        val x = lerp(ROW_SLOT[pos * 3], TAKE_SLOT[pos * 3], t)
        val y = lerp(ROW_SLOT[pos * 3 + 1], TAKE_SLOT[pos * 3 + 1], t)
        if (diamonds) {
            // height sets the size; each group stays centred where the band puts it across the width
            val gc = groupCx(pos)
            out[0] = gc * width / FRAME_W + (x + size / 2f - gc) * sx
        } else out[0] = xo + (x + size / 2f) * sx
        out[1] = yo + (y - top + size / 2f) * sx
        out[2] = size * sx
    }

    /** the ZL + ZR join's centre above the band's bottom strip (frame px; CastView.drawTriggerStrip) */
    const val JOIN_BOTTOM = 60f
    /** the clock band's clearance from the buttons round it (frame px) */
    const val CLOCK_PAD = 4f

    /**
     * THE CLOCK BAND'S SPOT (feat/clock-extras-v2, the user: "center them where the ZR and LR appear"): Home's DIAMONDS band [w] x [h] at
     * rest with its bottom strip [strip] px: (left, top, right, bottom, centre x, the join's centre y) in view px. Centred on the join
     * (the band's middle); as wide as the gap between the D-pad's and the faces' BOTTOM buttons, from under the buttons above that gap
     * (the D-pad's Right, the faces' left) to the strip, so no item ever stands on a button.
     */
    fun clockSpot(w: Float, h: Float, strip: Float): FloatArray {
        val s = w / FRAME_W
        val sx = (h - strip) / TAKE_H
        val box = FloatArray(3)
        fun edges(pos: Int): FloatArray { slot(pos, true, 1f, sx, 0f, 0f, w, box); val r = box[2] / 2f
            return floatArrayOf(box[0] - r, box[1] - r, box[0] + r, box[1] + r) }
        val left = edges(3)[2] + CLOCK_PAD * s
        val right = edges(7)[0] - CLOCK_PAD * s
        var top = 0f
        for (p in 0 until 8) if (p != 3 && p != 7) {
            val e = edges(p)
            if (e[2] > left && e[0] < right) top = maxOf(top, e[3])
        }
        top += CLOCK_PAD * s
        val bottom = h - strip - GAP * s
        // review: then every button's box (left, top, right, bottom; 6 + 4 * pos) and the clearance, so a row narrow enough to pass
        // between the D-pad's Right and the faces' Y rises onto the join itself (ClockBand.rowTop)
        val out = FloatArray(6 + 4 * 8 + 1)
        floatArrayOf(left, top, right, bottom, w / 2f, h - strip - JOIN_BOTTOM * s).copyInto(out)
        for (p in 0 until 8) edges(p).copyInto(out, 6 + 4 * p)
        out[out.size - 1] = CLOCK_PAD * s
        return out
    }

    /** the bar (left, top, right, bottom) in a [w] x [h] band: [top] = in a fight (along the top edge), else the strip at the bottom */
    fun bar(top: Boolean, w: Float, h: Float): FloatArray {
        val s = w / FRAME_W
        return if (top) floatArrayOf(TOP_INSET * s, GAP * s, w - TOP_INSET * s, (GAP + 2f * BAR) * s)
        else floatArrayOf(0f, h - (GAP + BAR) * s, w, h - GAP * s)
    }

    /** the name plate in the bar's own coordinates (the bar [barW] wide, its bottom at [h]): centred, hanging from its middle */
    fun plate(top: Boolean, barW: Float, h: Float, textW: Float, s: Float): FloatArray {
        val pw = minOf(textW + PLATE_PAD * s, PLATE_MAX * s)
        val mx = barW / 2f; val t = h - 2f * s
        return floatArrayOf(mx - pw / 2f, t, mx + pw / 2f, t + PLATE_H * s)
    }
}

/**
 * feat/wk-itemcast (the user, 2026-11-16: "the cast bar for using Items from my bag or applying enchants is not visible"): the rooms'
 * cast band - WHEN it shows and WHERE it sits in the rooms' bar ([Strip]'s tracking band). Pure, checked off-device.
 * Only while a cast or channel runs and through the game's own finish / interrupt (the bar fading out), never for a swing.
 */
internal object RoomCast {
    const val NONE = 0; const val RUNNING = 1; const val FINISH = 2
    /** the bar's height in the 34 px tracking band (a slim bar: the band's panel shows round it), its margin from the screen's sides */
    const val BAR_H = 24f; const val SIDE = 8f
    /** the name: a share of the bar's height; its margin from the bar's ends and from HOME's disc */
    const val NAME_SIZE = 0.76f; const val NAME_PAD = 14f
    /** frames while the bar moves (the swing timer's pace, the bar redrawn with the rooms' pictures) */
    const val FRAME_MS = 33L

    fun state(now: Double, castStart: Double, castEnd: Double, flashCast: Boolean, flashAge: Long, flashLen: Long): Int = when {
        !castStart.isNaN() && castEnd > castStart && now < castEnd + 100.0 -> RUNNING
        flashCast && flashAge >= 0 && flashAge < flashLen -> FINISH
        else -> NONE
    }

    /**
     * The bar in the tracking band ([top] its top, [tracks] its height, [w] the bar's width) as (left, top, right, bottom), and the name's
     * span (left, right): the left of HOME's disc ([discL] = the disc's left edge with its ring), the bar running on behind the disc as
     * the experience bar does.
     */
    fun place(w: Float, top: Float, tracks: Float, discL: Float): FloatArray {
        val t = top + (tracks - BAR_H) / 2f
        return floatArrayOf(SIDE, t, w - SIDE, t + BAR_H, SIDE + NAME_PAD, discL - NAME_PAD)
    }
}

internal object SwingLine {
    data class Parts(val cast: Boolean, val swing: Double, val flash: Boolean, val wakeMs: Long)

    fun parts(swingOn: Boolean, now: Double, castStart: Double, castEnd: Double, swingStart: Double, swingDur: Double, grace: Double,
              flashKindSet: Boolean, flashIsSwing: Boolean, flashAge: Long, flashLen: Long): Parts {
        val cast = !castStart.isNaN() && now < castEnd + 100.0 && castEnd > castStart
        var swing = -1.0
        if (!cast && swingOn && !swingStart.isNaN() && swingDur > 0.0) {
            val p = (now - swingStart) / swingDur
            if (p >= 0.0 && p <= 1.0 + grace) swing = p
        }
        val flash = flashKindSet && (swingOn || !flashIsSwing) && flashAge >= 0 && flashAge < flashLen
        val wake = if (!cast && swingOn && swing < 0 && !swingStart.isNaN() && swingDur > 0.0 && now < swingStart)
            (swingStart - now).toLong().coerceAtLeast(1L) else Long.MAX_VALUE
        return Parts(cast, swing, flash, wake)
    }

    /** sw-dual: the off hand's line, a little dimmer than the main hand's (0..255) */
    const val OFF_ALPHA = 200
    /** sw-dual: the off hand's share of the box (after the gap) and the gap between the two lines, frame px */
    const val OFF_SHARE = 0.4f
    const val DUAL_GAP = 2f

    /**
     * sw-dual (the user, 2026-11-16: "Dual weilding needs split swing timers for each weapon"): two lines while an off-hand swing
     * (hudS.so) is known and not long over, the swing line is on ([swingOn]) and no cast, its prediction or its finish / interrupt
     * ([castFx]) shows; otherwise today's one line.
     */
    fun dual(swingOn: Boolean, now: Double, castStart: Double, castEnd: Double, castFx: Boolean, offStart: Double, offDur: Double,
             grace: Double): Boolean {
        if (!swingOn || castFx) return false
        if (!castStart.isNaN() && now < castEnd + 100.0 && castEnd > castStart) return false
        if (offStart.isNaN() || offDur <= 0.0) return false
        return (now - offStart) / offDur <= 1.0 + grace
    }

    /** sw-dual: the bar's box [top]..[bottom] split in two: (main top, main bottom, off top, off bottom); [s] = view px per frame px */
    fun rows(top: Float, bottom: Float, s: Float): FloatArray {
        val gap = DUAL_GAP * s
        val off = (bottom - top - gap) * OFF_SHARE
        return floatArrayOf(top, bottom - off - gap, bottom - off, bottom)
    }
}

/**
 * f-class-radial / p-druid-lt-lb: which of the game's class radials the held buttons open - LEFT = LB + LT (a druid's forms, a
 * paladin's auras, a hunter / warlock's pet commands), RIGHT = RB + RT (a warrior's stances, the pet's spells); the game reads the RAW
 * shoulders and triggers (blizzard_gamepadactionbars/classactionflyout.lua), so does Home's mirror. Pure.
 */
internal object ClassChord {
    const val NONE = 0; const val LEFT = 1; const val RIGHT = 2
    fun side(lt: Boolean, rt: Boolean, lb: Boolean, rb: Boolean): Int = when {
        lb && lt -> LEFT
        rb && rt -> RIGHT
        else -> NONE
    }

    /**
     * b-radial-exclusive (1.0.9, the user: "if I use a class radial while the other one is open, they get weird and overlap. I think that
     * while another overlay is open, a player should not be able to acutally open the class radials"): ONE OVERLAY AT A TIME. The side
     * open [was] stays while its own chord is held, whatever the other side does (the other chord never takes over or opens beside it);
     * once let go, a side opens only from nothing and only when no other overlay is up ([blocked]: the item / spell wheel, the pause
     * menu, the Keyboard & Trackpad, the new-spell prompt, a Home module full screen, a dialog / window).
     */
    /**
     * b-class-radial-slots (1.0.9, the user: "all of the empty slots imply they will all eventually be filled ... I want it to only show
     * the number of slots that it has available and they should offset each other equally depending on how many the player has"): the
     * [k]th of [n] places sits at k x 360 / n degrees (0 = the top, clockwise)
     */
    fun evenAngle(k: Int, n: Int): Double = if (n <= 0) 0.0 else k * 360.0 / n
    /** the place (0 until [n]) nearest a stick pointing at [deg] degrees (0 = up, clockwise); -1 for none */
    fun nearest(deg: Double, n: Int): Int {
        if (n <= 0) return -1
        val step = 360.0 / n
        val a = ((deg % 360.0) + 360.0) % 360.0
        return ((a + step / 2.0) / step).toInt() % n
    }
    /** the right stick ([x] right +, [y] DOWN +, -1..1) as degrees (0 = up, clockwise), or null inside [dead] */
    fun stickDeg(x: Float, y: Float, dead: Float = 0.5f): Double? {
        if (kotlin.math.hypot(x, y) < dead) return null
        val a = Math.toDegrees(kotlin.math.atan2(x.toDouble(), (-y).toDouble()))
        return if (a < 0) a + 360.0 else a
    }

    /**
     * b-class-takeover (1.0.9-test17, the user: "Stick still moves screen", with no holder of ours when the chord is held: the game's own
     * class radial does not take the stick on this client; the user's pick: "our wheel taking over"): OUR wheel runs the class radial.
     * While it is open the app holds the controller (the guest "class": the chord's buttons and Start kept from the game, the camera
     * held still by Spells' stick catch), aims with the right stick, and casts the pointed slice itself through the "classr" row. Each
     * side has its own open (Tap / Hold) and pick (A / Release) (Settings > Controller, f-radial-settings; the defaults Hold + Release
     * are the game's own way: hold the chord, aim, let the chord go).
     *   Hold + Release  open while the chord is held; letting it go casts the pointed slice (none pointed: nothing)
     *   Hold + A        open while held; A casts the pointed slice and closes; letting the chord go closes
     *   Tap + Release   the chord opens it and it STAYS; the stick going back to the middle casts what it pointed at
     *   Tap + A         stays; A casts the pointed slice
     * B closes, and in Tap the same chord again closes. One overlay at a time ([latch]'s rule): it opens only from nothing, never
     * under another overlay, and a closed wheel waits for its chord to be let go before it can open again.
     */
    class Flow {
        sealed class Act { object None : Act(); object Close : Act(); data class Pick(val place: Int) : Act() }
        var side = NONE; private set
        /** Tap: the chord was let go and the wheel stayed */
        var latched = false; private set
        private var needFree = false
        private var lastRaw = NONE

        /** the chord now ([raw]: [side]'s answer for the four buttons); [pointed] = the place the stick points at, -1 none */
        fun chord(raw: Int, blocked: Boolean, tap: (Int) -> Boolean, pickA: (Int) -> Boolean, pointed: Int): Act {
            lastRaw = raw
            if (side == NONE) {
                if (raw == NONE) needFree = false
                if (!needFree && !blocked && raw != NONE) { side = raw; latched = false }
                return Act.None
            }
            if (!latched) {
                if (raw == side) return Act.None
                if (tap(side)) { latched = true; return Act.None }
                return end(if (!pickA(side) && pointed >= 0) Act.Pick(pointed) else Act.Close)
            }
            return if (raw == side) end(Act.Close) else Act.None
        }
        /** A pressed: casts the pointed slice where A picks */
        fun a(pickA: (Int) -> Boolean, pointed: Int): Act =
            if (side != NONE && pickA(side) && pointed >= 0) end(Act.Pick(pointed)) else Act.None
        /** B pressed: closes */
        fun b(): Act = if (side != NONE) end(Act.Close) else Act.None
        /** the stick went back to the middle after pointing at [pointed]: Tap + Release casts it */
        fun stickBack(pickA: (Int) -> Boolean, pointed: Int): Act =
            if (side != NONE && latched && !pickA(side) && pointed >= 0) end(Act.Pick(pointed)) else Act.None
        /** the app left the screen: shut, no cast */
        fun reset() { side = NONE; latched = false; needFree = false }
        private fun end(a: Act): Act { side = NONE; latched = false; needFree = lastRaw != NONE; return a }
    }

    fun latch(was: Int, lt: Boolean, rt: Boolean, lb: Boolean, rb: Boolean, blocked: Boolean): Int = when (was) {
        LEFT -> if (lb && lt) LEFT else NONE
        RIGHT -> if (rb && rt) RIGHT else NONE
        else -> if (blocked) NONE else side(lt, rt, lb, rb)
    }

    /**
     * f-chord-icons (the user 15 Oct: "when holding the Trigger we need to change the L or R buttons Icons from those cross hair things
     * to instead show the form/stance ... radial Icon. the invers is also true if holding L or r then the radial icon should show up on
     * ZR or LR (if applicable on that character)"): which buttons wear the radial's icon now, as bits [ICON_L] [ICON_ZL] [ICON_R]
     * [ICON_ZR]. A held trigger puts it on its bumper, a held bumper on its trigger - only on a side that has a radial ([hasL] /
     * [hasR]: a Shaman has neither, so nothing changes). Raw buttons, as the game's chord reads them.
     */
    const val ICON_L = 1; const val ICON_ZL = 2; const val ICON_R = 4; const val ICON_ZR = 8
    fun iconsOn(lt: Boolean, rt: Boolean, lb: Boolean, rb: Boolean, hasL: Boolean, hasR: Boolean): Int {
        var m = 0
        if (hasL && lt) m = m or ICON_L
        if (hasL && lb) m = m or ICON_ZL
        if (hasR && rt) m = m or ICON_R
        if (hasR && rb) m = m or ICON_ZR
        return m
    }

    /** the radial's icon for its buttons: the form / stance / aura (or pet mode) on now, else its first place's; 0 = none */
    fun iconOf(has: BooleanArray, icons: IntArray, lit: BooleanArray): Int {
        for (i in has.indices) if (has[i] && lit[i] && icons[i] > 0) return icons[i]
        for (i in has.indices) if (has[i] && icons[i] > 0) return icons[i]
        return 0
    }
}

/**
 * PET AUTOCAST ON THE FACE BUTTONS (the user, 2026-11-16: "Turning off the Pet attack is not immediately obvious. I wonder if we should
 * just use the face buttons without having to select the attack to toggle the attack on and off? like there can only be up to2 3 pet
 * attacks I think so using Y/X/A as the toggles for them? just flat out playing the animation or turning it off when toggling"; the
 * picks: "Class pet wheel only"; the 4th, 2026-11-16: "B still makes a lot of sense to use here"). Pure.
 *
 * BUTTON BY WHEEL SPOT (the user, 2026-11-16: "the glyph locations on this bar should match where they actually are on the controller";
 * asked to pick, "I think the first option but mainly whatever controller setting the user is currently using. where I am using
 * nintento what you described wouldnt be right"). Pet bar order no longer decides: WHERE an ability sits on the wheel does. The
 * ability on the wheel's top spot takes the face button PHYSICALLY on top, the right spot the physically right one, bottom bottom,
 * left left. Which button that is follows the ABXY LOCATION setting (CastSettings.abxyLocation, as the bar draws its faces: CastView's
 * srcOf): Xbox = Y top / B right / A bottom / X left; Nintendo (the Thor's print) = X top / A right / B bottom / Y left. Its glyph is
 * that button's (the BUTTON GLYPHS set's picture of the action, UiKit.pad), drawn on the SAME side of the icon as its spot.
 *
 * WHICH SPOT (deterministic): only abilities that MAY cast themselves (ActionBar pa1 `aa`) take one. Every (ability, spot) pair is
 * ranked by the angle between the ability's slice and the spot (0 = the slice on the spot), then the slice's own angle (0 = the top,
 * clockwise: the earlier slice first), then a TIE between two spots equally near (a slice exactly on a diagonal, 45 / 135 ...) goes
 * to the spot reached turning CLOCKWISE from the slice (45 -> right, 135 -> bottom, 225 -> left, 315 -> top); the pairs are taken in
 * that order, each ability and spot once. A 5th or more such ability gets no button (the long press still toggles it).
 *
 * A press of an ability's button toggles its autocast at once: no aiming, the flip shows (PetAuto.pressed), the wheel stays open,
 * nothing is cast (no predicted cast bar), a held button toggles once. The class wheel's own two buttons are the ACTIONS B (back,
 * PadInput bit SLOT_FACE_RIGHT) and A (pick, SLOT_FACE_BOTTOM) wherever the location setting puts them:
 *   back  closes the wheel unless an ability claims its spot; then it is that ability's toggle and never closes - the wheel closes
 *         as Release's does (Hold: letting the chord go; Tap: the stick back in the middle after pointing - casting the pointed
 *         slice - or the same chord again, no cast). Home's own B (shrink the big controller, close a module) leaves it alone.
 *   pick  keeps its job (casts the pointed slice where the side picks with A, Settings > Controller) unless an ability claims its
 *         spot; then it never casts there and that wheel picks as Release does (Hold: letting the chord go casts the pointed slice;
 *         Tap: the stick back in the middle).
 *   X, Y with no ability on their spot do nothing on a pet wheel; the D-pad nothing.
 * A wheel with no such ability (a warrior's stances, a druid's forms, the pet's commands) is exactly as before: A picks where the
 * side picks with A, X toggles the pointed slice's autocast (none there: nothing), B goes back. The pet's own wheels
 * (TargetRadialView: the target wheel on your pet, Party mode's pet slot) keep aim + X and the long press.
 */
internal object ClassPetKeys {
    /** the wheel's four spots, clockwise from the top (a spot's angle = its index x 90 degrees, as ClassChord's) */
    const val TOP = 0; const val RIGHT = 1; const val BOTTOM = 2; const val LEFT = 3
    const val SPOTS = 4
    /** the class wheel's back (Flow.b) and pick (Flow.a): the ACTIONS B and A (PadInput's bits are the game's Xbox slots) */
    const val BACK_BIT = PadInput.SLOT_FACE_RIGHT
    const val PICK_BIT = PadInput.SLOT_FACE_BOTTOM
    private const val X_BIT = PadInput.SLOT_FACE_LEFT
    /** each spot's drawn face position (PadInput SLOT_FACE_x, 4..7 = left / top / right / bottom) */
    private val POS = intArrayOf(PadInput.SLOT_FACE_TOP, PadInput.SLOT_FACE_RIGHT, PadInput.SLOT_FACE_BOTTOM, PadInput.SLOT_FACE_LEFT)
    /** the action of each PadInput face bit 4..7 (Blizzard's face 5..8 = Xbox X / Y / B / A) */
    private val ACTION = arrayOf("x", "y", "b", "a")

    /** the PadInput bit the button PHYSICALLY at [spot] sets, under the ABXY location ([nintendo] = CastSettings.faceSwap): the bar's
     *  srcOf - Xbox identity; Nintendo swaps left / top and right / bottom (X on top, Y left, A right, B bottom) */
    fun bit(spot: Int, nintendo: Boolean): Int {
        val pos = POS[spot]
        if (!nintendo) return pos
        return when (pos) {
            PadInput.SLOT_FACE_LEFT -> PadInput.SLOT_FACE_TOP; PadInput.SLOT_FACE_TOP -> PadInput.SLOT_FACE_LEFT
            PadInput.SLOT_FACE_RIGHT -> PadInput.SLOT_FACE_BOTTOM; else -> PadInput.SLOT_FACE_RIGHT
        }
    }
    /** the spot whose button sets PadInput bit [b] (-1: not a face bit) */
    fun spotOf(b: Int, nintendo: Boolean): Int = (0 until SPOTS).firstOrNull { bit(it, nintendo) == b } ?: -1
    /** the action ("a" "b" "x" "y") of the button at [spot] */
    fun action(spot: Int, nintendo: Boolean): String = ACTION[bit(spot, nintendo) - PadInput.SLOT_FACE_LEFT]
    /** its glyph for UiKit.pad (the BUTTON GLYPHS setting's picture of that action, Glyphs.translate) */
    fun glyph(spot: Int, nintendo: Boolean): String = "rev_" + action(spot, nintendo)

    /** the place on each spot ([SPOTS] long, -1 = none) of a wheel whose places are [has], [autoA] = may cast itself; the places sit
     *  as the wheel draws them (ClassChord.evenAngle over the places it has). All -1 = no pet wheel */
    fun spots(has: BooleanArray, autoA: BooleanArray): IntArray {
        val order = (0 until minOf(has.size, 8)).filter { has[it] }
        val angle = HashMap<Int, Double>()
        for ((k, i) in order.withIndex()) if (i < autoA.size && autoA[i]) angle[i] = ClassChord.evenAngle(k, order.size)
        class Pair(val place: Int, val spot: Int, val dist: Long, val at: Double, val cw: Boolean)
        val pairs = ArrayList<Pair>()
        for ((i, a) in angle) for (s in 0 until SPOTS) {
            val turn = ((s * 90.0 - a) % 360.0 + 360.0) % 360.0          // clockwise from the slice to the spot
            val d = minOf(turn, 360.0 - turn)
            pairs += Pair(i, s, Math.round(d * 1000.0), a, turn <= 180.0)
        }
        pairs.sortWith(compareBy<Pair>({ it.dist }, { it.at }, { if (it.cw) 0 else 1 }))
        val out = IntArray(SPOTS) { -1 }
        val placed = HashSet<Int>()
        for (p in pairs) if (out[p.spot] < 0 && p.place !in placed) { out[p.spot] = p.place; placed += p.place }
        return out
    }

    /** a class pet wheel: at least one ability on a spot */
    fun isPet(spots: IntArray): Boolean = spots.any { it >= 0 }
    /** the pick button's spot holds an ability: it toggles and never casts on that wheel */
    fun pickToggles(spots: IntArray, nintendo: Boolean): Boolean = spots.getOrElse(spotOf(PICK_BIT, nintendo)) { -1 } >= 0
    /** the back button's spot holds an ability: it toggles and never goes back on that wheel */
    fun backToggles(spots: IntArray, nintendo: Boolean): Boolean = spots.getOrElse(spotOf(BACK_BIT, nintendo)) { -1 } >= 0

    /** what a press of the buttons newly down in [down] (PadInput's mask) does on a wheel of [spots], back aside (the caller closes on
     *  [BACK_BIT] unless [backToggles]): the places toggled (one per button pressed, spot order); [aPick] the pick button goes to the
     *  wheel's pick (Flow.a); [xPointed] X toggles the pointed slice (a wheel with no pet ability only) */
    data class Press(val toggles: List<Int>, val aPick: Boolean, val xPointed: Boolean)
    fun press(spots: IntArray, down: Int, nintendo: Boolean): Press {
        fun on(b: Int) = (down shr b) and 1 != 0
        val t = ArrayList<Int>()
        for (s in 0 until SPOTS) if (on(bit(s, nintendo)) && spots.getOrElse(s) { -1 } >= 0) t += spots[s]
        return Press(t, on(PICK_BIT) && !pickToggles(spots, nintendo), on(X_BIT) && !isPet(spots))
    }
}

/**
 * b-face-away-grey (1588): when the bars count the add-on's stream as dead (the whole bar greyed, a dead stream does not animate). The
 * bar's own state document ([lastRxMs]) older than [STALE_MS] AND no in-fight beat ([lastBeatMs], Core.lua's `beat`: sent every 15 s
 * while InCombatLockdown holds the full heartbeat back) within [BEAT_LIVE_MS]. Out of a fight the heartbeat re-sends the bar's state
 * every 15 s itself, so the bar's own clock decides there as before. Times are elapsedRealtime ms; 0 = never. Pure: CastStaleTest.
 */
internal object CastStale {
    const val STALE_MS = 20_000L
    /** a beat keeps the bar live this long: two of Core's 15 s beats with room (and the stutter lab's half-rate 30 s beat) */
    const val BEAT_LIVE_MS = 35_000L

    fun stale(now: Long, lastRxMs: Long, lastBeatMs: Long): Boolean =
        lastRxMs != 0L && now - lastRxMs > STALE_MS && (lastBeatMs == 0L || now - lastBeatMs > BEAT_LIVE_MS)
}

/**
 * p-bars-grey (1.0.8; the user: "would need a user submited recording to troubleshoot further", then yes to "add that line"): what
 * Home's bars decided at their last draw, as ONE line for the problem report's "Settings and state", e.g.
 *     castview8: g=0 s=1200 o=1 m=0 b=1 d=0 u=3
 * g = the whole bar greyed (1 / 0); s = ms since the last bar document (-1 none yet); o = the add-on's hud.ok; m = no button on any
 * layer (missing); b = the bars usable (no game window owns the pad); d / u = buttons of the layer on show the add-on calls not
 * enabled (disabled) / not usable. Nothing personal, and built so the privacy pass can never touch it: the tag carries a digit and
 * every key is ONE letter (the pass replaces whole-word names of 2+ letters: a character, realm or guild named "Grey" or "Empty"
 * would have eaten readable keys). Set from the draw (cheap: no string).
 */
internal object CastDiag {
    @Volatile private var have = false
    @Volatile private var grey = false; @Volatile private var staleMs = -1L; @Volatile private var ok = false
    @Volatile private var empty = false; @Volatile private var bu = false; @Volatile private var eOff = 0; @Volatile private var uOff = 0

    internal fun note(grey: Boolean, staleMs: Long, ok: Boolean, empty: Boolean, bu: Boolean, eOff: Int, uOff: Int) {
        this.grey = grey; this.staleMs = staleMs; this.ok = ok; this.empty = empty; this.bu = bu; this.eOff = eOff; this.uOff = uOff
        have = true
    }

    /** the report's line, or null before the bars have drawn once */
    fun line(): String? = if (!have) null else format(grey, staleMs, ok, empty, bu, eOff, uOff)

    fun format(grey: Boolean, staleMs: Long, ok: Boolean, empty: Boolean, bu: Boolean, eOff: Int, uOff: Int): String {
        fun b(v: Boolean) = if (v) 1 else 0
        return "castview8: g=${b(grey)} s=$staleMs o=${b(ok)} m=${b(empty)} b=${b(bu)} d=$eOff u=$uOff"
    }
}

/**
 * b-cast-bar-late: the predictive cast bar's rule, pure. A press starts one only for a spell with a cast time ([ctMs] > 0; instant
 * spells never), while no cast runs, and when the button is usable (no cooldown, mana enough). It lives [CONFIRM_MS] waiting for the
 * game's real start; then it is dropped quietly.
 */
internal object CastPredict {
    // 700 ms (the 1530 audit; was 500): test build 1529's lighter add-ons flush every 0.3 s in a fight (Sink sink2, the walking ticker
    // lands it 0.3 or 0.4 s after the last) and the log is read every 50 ms, so a fight's slowest real start reaches us ~530 ms after
    // the press - past 500 the predicted bar dropped and the real one came in part-way (Audit1530Test keeps the margin)
    const val CONFIRM_MS = 700L
    const val PENDING_ALPHA = 150
    fun start(ctMs: Int, casting: Boolean, usable: Boolean): Boolean = ctMs > 0 && !casting && usable
    fun alive(pressAt: Long, now: Long): Boolean = pressAt > 0L && now - pressAt in 0 until CONFIRM_MS

    /**
     * b-cast-predict-menus (the user on 1.0.9: "the predictive cast is triggering when I am navigating menus"): a press reaches a bar
     * slot only when nobody else holds the pad - no guest of the add-on ([holder]: a DS room, Home's chat / map / aura list, the
     * pause wheel, the Keyboard & Trackpad, Interact's windows), none of Home's own ([homeGuest]), the pause wheel not open, the bar
     * cursor not up, no pop-up / NPC window / Spellbook overlay over the screen ([overlay]), Home on screen, the game's own windows
     * not owning the pad ([barsUsable], hudS.bu) and no class radial open (its presses pick on the wheel)
     */
    fun reaches(holder: String, onHome: Boolean, homeGuest: Boolean, pauseOpen: Boolean, barCursor: Boolean, overlay: Boolean,
                barsUsable: Boolean, radialOpen: Boolean): Boolean =
        holder.isEmpty() && onHome && !homeGuest && !pauseOpen && !barCursor && !overlay && barsUsable && !radialOpen
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * THE SPELLBOOK'S CONTROLLER TAB (the user 2026-09-30: "Pick a button, then what goes on it"; the game's commands "as small macros the
 * companion makes", General macros; Clear at the end of the Change list; ZL / ZR held shows that set, and the set buttons work by touch).
 * Every size is UI Art's `wow-companion-design/spells/PADTAB_SPEC.md` (the sample `tools/kitpreview/PadTabSample.kt`). [SpellbookView] draws
 * the book's frame and the sixth tab, and hands its pages to this while the tab is open.
 *
 * THE DATA: what is on every button comes from the addon's `padmap` ([PadMapModel.Map]); where the controller is, from `padtabctl`
 * ([PadMapModel.Ctl]). The controller wins: a controller document puts the chosen set and button where the addon has them, and closes the
 * app's own chooser or box. A finger's pick is sent at once as a no-action tap (the addon then acts on the same button), and a short echo
 * guard keeps an older document from moving the choice back.
 *
 * ONE ACTION: Change opens the chooser (app only); a row asks its box first (Replace, then Make or "full"; Clear), and the box's first button
 * is the ONE game action: a command or Clear is one tap on the `talents` row, a spell one tap on its own Bind column. A spell on an empty
 * button goes straight on. In combat nothing changes and no box opens.
 *
 * THE TRIGGERS: while the tab shows, the Thor's controller is READ (PadInput, read-only, one reader at a time) so that holding ZL / ZR shows
 * that set, as the game's own bar does.
 *
 * THE COMBAT PAGE (the user 2026-10-01: "Per button, as small character macros"; UI Art's padtab_combat / padtab_normal): an "Out of combat /
 * In combat" row over the sets. In combat, a button may get a combat spell: the addon makes ONE character macro "/cast [combat] X; Y" and the
 * GAME swaps at the press. Buttons that change carry the game's gold crossed swords; in the combat view the others are dimmed (stays the same).
 * A touch in the combat view sends the one-shot "combat layer" pick (talentn 39) before its ONE action.
 *
 * THE BASE X / Y / A IN FIGHTS (the user 2026-10-01 "Yes, per button"; PadMap m7): in the combat view the base set's Interact / Inspect / Jump
 * take a spell for fights, with no macro (the companion's own secure button, bound only while the game says [combat]); ZL / ZR + the button
 * keep their own layers; B stays the game's Back. Their box says it plainly ("In a fight, A will cast X instead of Jump").
 *
 * p9 THE CONTROLLER ROOM'S TABS AND MOVE (the user 2026-10-07; PadTabCtl p9 / PadMap m32): the tab (WoW Defaults "normal" / "ds" / In
 * combat "combat") is the addon's, drawn by [ControllerView] (the DS tab's pages too); this page draws WoW Defaults and In combat. No views
 * row, no legend; the set row is ZL / ZR / ZL + ZR with their glyphs (no "None": the lit one again = the base set). On a button: an empty one
 * A = Choose, one that holds something A = Change and X = MOVE; carrying (the addon's `carry`), A places, or SWAPS with what is there (a
 * short swap animation at the cursor), B puts it back. A combat spell may go on any button (m32): a spell or an item stays for outside
 * fights, anything else is replaced after its Replace box.
 *
 * p16 THE SPELL RADIAL's TAB (the user's picks 2026-10-07: "A: You choose" -- up to 8 per page, 3 pages, filled in the Controller room like buttons): UI Art's design (MOCK_radial_editor): the page plates "Page 1 / 2 / 3"
 * where the set plates are (the open page raised), under them THE WHEEL ITSELF (UiKit.radialPreview: the wheel the player opens, the
 * cursor's slice lit; on the plates no slice is lit: one gold box); the right page the slice's spell, "Slice 3, page 1", X Move, A Change.
 * The chooser has Spells / General / Professions; Clear in it. The slices are the addon's (SpellRadial.lua through PadTabCtl p16: `rpage`,
 * `rad`); a finger's slice / page is the same talents picks as a button / a bar page, a spell the same Bind column (Book: touchSpell).
 *
 * m146 (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell""): the In combat tab's right page is the
 * header, then the assigned spell's one row (Move / Change combat spell as before). m160 SMART RANGE IS GONE (the user, 2026-11-13:
 * "Lets scrap the smart ranged attack"): its plate, Melee / Range halves, hint, Bind and the padtab 39 codes 0-4 are removed; the
 * add-on (PadMap m160) cleans up the saved macros it made, once per character.
 *
 * p53 THE CAST BAR TAB (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can
 * assign anything from the 5 tabs"; PadTabCtl p53, ActionBar cb9): view "castbar" draws the tap-to-cast bar's 8 slots as one row in
 * the bar's own well (the kit's slots; an item's count), the right page the slot's thing with Move (X) / Choose or Change (A); the
 * chooser is the eight's with all five tabs (the game bindings left out: a key is no cast). The slots come from the `castbar`
 * document ([CastStripModel.Live]); every tap is the eight's own route (a slot = button code 1-8, the spell's Bind taps, the "extra"
 * row, Clear, padtab 3 / 4 / 5): the add-on puts it on the cast bar's slot.
 *
 * p55 CONTROLLER | TAP TO CAST (the user, 2026-11-19, the approved proposal; PadTabCtl p55, ActionBar cb14): "castbar" is WoW Defaults >
 * Tap to cast and "cbfight" In combat > Tap to cast (the bar's in-combat layer, [CastStripModel.Bar.fslots]): an empty fight slot draws
 * blank (2026-11-23, see p56), a set one carries the crossed swords. The host's sub-tab row (and In combat's check boxes) sit above the
 * left page's content, which moves down [leftDy] (the right page does not). Show in combat off: In combat > Tap to cast is locked
 * (its slots grey, "Hidden in fights", no Change / Move). The bar Off in Settings: both Tap to cast pages dimmed, "Bar is off" and a
 * "Turn on" button ([onTurnOn]: the host sets the setting, D2).
 *
 * p56 SITUATIONS FIRST (the user, 2026-11-20, Option C; PadTabCtl p56, ActionBar cb15): no sub-tabs. Each situation's page shows BOTH
 * devices ([SituationPage]): the section "Controller" with the controller at 0.8 (the normal layers' own geometry through one canvas
 * transform; a finger's place is turned back into it), then the section "Tap-to-cast bar" with the situation's layer of the bar -
 * Out of combat the bar's own slots, In combat its fight layer, Party mode its party layer ("pbar"; the host draws Party mode's
 * controller): a set slot of the layer wears its badge (the swords, the party), an empty one draws blank, as an empty Out of combat
 * slot (the user, 2026-11-23: "just show them blank and be consistent like the controller bar out of combat"; what it casts still
 * falls through, Party > In combat > own, and Home's strip in a fight still shows that). ONE cursor (the add-on's): on the
 * controller (a controller view) or on a slot (a bar view: "castbar", "cbfight", "pbar").
 * A finger on a slot from the controller sends the bar view's pick first (39 then 29 / 1, or 39, 38 then 1), on the controller from
 * the bar the situation's tab first. Locks: Show in combat off = In combat's bar veiled "Hidden in fights", Bar in Party mode off =
 * Party mode's bar veiled "Off in Party mode", the bar Off = veiled "Bar is off" with ONE "Turn on" on the right page.
 */
class PadTabPage(
    private val host: View,
    /** the tab's cells on spells' own rows, in order: no-action picks, then at most ONE action */
    private val tap: (List<Pair<String, Int>>) -> Unit,
    /** a spell's Bind column (the tab open: the spell goes onto the chosen button) */
    private val tapSpell: (SpellsModel.Entry) -> Unit,
    /** another view reads the controller now (one reader at a time) */
    private val otherReader: () -> Boolean,
    /** the controller's cursor stands on the book's tab row (item 19: where it starts): no cursor is drawn on this page then */
    private val cursorOnTabs: () -> Boolean = { false },
    /** b-druid-forms-bind: a spell's Bind taps on the `spells` row (Book b38: its group, then its offset); null = no touch way */
    private val cellsOf: (SpellsModel.Entry) -> List<Pair<String, Int>>? = { e -> e.padColumn?.let { listOf("spells" to it) } },
    /** p34: the DS WoW toolbar's switch as the room SHOWS it (a finger's flip at the tap); null = the add-on's own word */
    private val toolbarShown: (() -> Boolean)? = null,
    /** p55 (D2): a finger on "Turn on" (the bar Off in Settings): the host turns the bar on */
    private val onTurnOn: () -> Unit = {},
) {
    /** p55: how far the left page's content stands below its own place (the host's sub-tab row above it); set by the host each frame */
    var leftDy = 0f
    private sealed class Thing {
        class Spell(val e: SpellsModel.Entry) : Thing()
        class Command(val c: PadMapModel.Command, val index: Int) : Thing()
        // p12 the Extra tab's mounts and bag items ([index] = 0-based in the whole Extra list), and its group headings (not a choice)
        class Mount(val x: PadMapModel.Extra, val index: Int) : Thing()
        class Item(val x: PadMapModel.Extra, val index: Int) : Thing()
        class Header(val text: String) : Thing()
        /** p58: Extra's folding category [key] (ChooserTabs.CATS), [open] or folded, [n] entries under it (not a choice: A folds it) */
        class Cat(val key: String, val open: Boolean, val n: Int) : Thing()
        /** p58: one of the player's saved macros ([index] 0-based in the padmap doc's `macs`: its touch page counts by it) */
        class Macro(val x: PadMapModel.Mac, val index: Int) : Thing()
        class Binding(val b: PadMapModel.Bind, val index: Int) : Thing()   // m34: a game binding (Jump, Interact, Auto Run, Walk / Run)
        object Clear : Thing()
        object Uncombat : Thing()       // take a button's combat spell away (its Otherwise spell comes back)
        object Unface : Thing()         // take a base X / Y / A's fight spell away (it is the game's own again in fights)
        object Unhold : Thing()         // p59 HOLD TO CAST: take the button's hold spell away
        object Unswap : Thing()         // p75 THE MELEE / RANGE SWAP: take the button's swap away
    }

    private class Box(val kind: String, val thing: Thing)

    private var map: PadMapModel.Map? = null
    private var ctl: PadMapModel.Ctl? = null
    private var set = 1
    private var pos = 1
    private var pickUntil = 0L                  // the echo guard: a finger's pick wins over documents older than it
    private var pageWant: Int? = null
    private var pageUntil = 0L
    /** p16 the spell radial's page on show (1-3): the addon's; a finger's plate wins for [ECHO_MS] */
    private var rpage = 1
    private var rpageUntil = 0L
    /** p16 a slice chosen or cleared by touch, shown AT THE TAP (page, slice, spell id; 0 = cleared) until the addon's `rad` agrees */
    private var radWant: Triple<Int, Int, Int>? = null
    private var radWantUntil = 0L
    /** p16 the spell the carried slice holds (its page may not be on show) */
    private var radCarryId = 0
    private var lt = false
    private var rt = false
    private var reader: PadInput? = null

    // the app's own chooser and box (touch); the controller's come from `ctl`
    private var tChooser: String? = null       // p11: "spells" / "general" / "extra"
    /** b-bind-hold-triggers (the user 2026-10-13): the set a finger's chooser was opened on (a trigger held then), kept until it is done */
    private var tLock: Int? = null
    /** p11 the chooser's tabs, the gaps (and LB / RB) round the open one (UI Art's TabGaps) */
    // p35 (the user 2026-11-10: "the choosers tabs are all squished narrow"): the gap only as wide as the gold arrow it holds, and none of
    // the row's end room for L / R badges (the chooser draws none: LB / RB are the room's tabs) - five tabs about 64 px wide, not 37
    private val cGaps = UiKit.TabGaps(vertical = false, gap = 40f, rest = 8f)
    private var tBox: Box? = null
    /** p58: Extra's open categories as a finger left them (the add-on's `xo` wins once [foldUntil] has passed) */
    private var openLocal: Set<String> = emptySet()
    private var foldUntil = 0L
    /** p70: General's folded sections as a finger left them (the add-on's `gf` wins once [genFoldUntil] has passed) */
    private var genShutLocal: Set<String> = emptySet()
    private var genFoldUntil = 0L
    /** p58: the chooser tab a finger picked while the CONTROLLER's chooser is open (shown until the add-on's document agrees) */
    private var cTabWant: String? = null
    private var cTabUntil = 0L
    private val tilePaints = BagsView.Paints()
    private var scroll = 0f
    private var scrollMax = 0f
    private var lastCtlRow: String? = null
    private var flash: String? = null
    private var flashUntil = 0L
    /** the TAB on show (p9): "normal" (WoW Defaults), "ds" or "combat" (In combat): the addon's; a finger's tab pick wins for [ECHO_MS] */
    private var view = "normal"
    private var viewUntil = 0L
    /** the swap / move animation (p9): two pictures crossing, from the addon's "moved" / "swapped" */
    private class Fly(val a: Bitmap?, val fromA: RectF, val toA: RectF, val b: Bitmap?, val fromB: RectF?, val toB: RectF?, val start: Long)
    private var fly: Fly? = null

    /** PRESS FEEDBACK (the user 2026-10-07, Interact's recipe): a finger's tap keeps its button DOWN 160 ms; the controller's A / B / X
     *  pushes the button it works AT ONCE (the trigger reader below also hands over the held face buttons; display only) */
    private val press = PressFeedback(host).also { it.padTarget = { key -> padButton(key) } }
    private fun isDown(k: Int) = down == k || press.isDown(k)

    /** LOCAL FIRST (the user on b116, 2026-10-07: "the button push is delayed a moment after I push it, its working but it feels slow and laggy"): Move and Cancel are picks (no game action),
     *  so the room shows what they do AT THE PRESS, a finger's or the controller's; the addon's `carry` takes over at its echo (it agrees, or its
     *  note says what became of the carry: a refusal shows at once), or after [ECHO_MS] */
    private var carryLocal: PadMapModel.Carry? = null
    private var carryUntil = 0L
    private fun carryNow(): PadMapModel.Carry? =
        if (SystemClock.uptimeMillis() < carryUntil) carryLocal else ctl?.takeIf { it.on }?.carry

    private fun localFirst(k: Int) {
        if (ctl?.on != true || map?.combat != false) return                // closed, or a fight (the addon refuses there)
        when (k) {
            DOWN_MOVE -> {
                carryLocal = if (view == "radial") PadMapModel.Carry(1, pos, rpage) else PadMapModel.Carry(shown(), pos, page())
                if (view == "radial") radCarryId = radId(pos)
            }
            DOWN_CANCEL -> carryLocal = null
            else -> return
        }
        carryUntil = SystemClock.uptimeMillis() + ECHO_MS
        host.invalidate()
    }

    /** the controller's X / B, NEW presses only, after [press] has pushed the button in: the same local first as a finger's */
    private var padHeld = 0
    private fun padFirst(mask: Int) {
        val fresh = mask and padHeld.inv()
        padHeld = mask
        if (PadInput.isHeld(fresh, PadInput.SLOT_FACE_TOP) && padButton("PAD4") == DOWN_TALK) talkY()
        if (fresh != 0) padLed = true                                   // p74b: the pad leads the pane's buttons now
        if (PadInput.isHeld(fresh, PadInput.SLOT_FACE_LEFT) && padButton("PAD3") == DOWN_MOVE) localFirst(DOWN_MOVE)
        if (PadInput.isHeld(fresh, PadInput.SLOT_FACE_RIGHT) && padButton("PAD2") == DOWN_CANCEL) localFirst(DOWN_CANCEL)
    }

    /** the button controller key [key] presses right now (the addon's state: its box, its carry, its focus), or null */
    private fun padButton(key: String): Int? {
        val k = ctl?.takeIf { it.on } ?: return null
        val m = map ?: return null
        if (tBox != null || ctlBox() != null) {
            val single = (tBox?.kind ?: ctlBox()?.kind).let { it == "full" || it == "cfull" }
            return when (key) { "PAD1" -> DOWN_YES; "PAD2" -> if (single) null else DOWN_NO; else -> null }
        }
        if (chooserList() != null || view == "ds") return null
        if (carryNow() != null) return when (key) { "PAD1" -> DOWN_PLACE; "PAD2" -> DOWN_CANCEL; else -> null }
        if (key == "PAD4" && k.focus == "buttons" && talkKind() != TALK_NONE) return DOWN_TALK          // m170: the talk rows (fights too)
        // p74 THE SKILLS: A binds the skill under the cursor (p75: krow 3 the In melee row's chooser); on the buttons A selects and, p76
        // (the user, 2026-12-13: "move the move button out of that menu and above the select button before pressing A and put it on x"),
        // X moves the button; the skills' X / Y do nothing
        if (k.focus == "skills" && !m.combat) {
            return when (key) {
                "PAD1" -> if (k.krow == 3) DOWN_SWAP else if (k.krow == 2) (if (holdButtonShown(m)) DOWN_HOLD else null) else DOWN_CHANGE
                else -> null
            }
        }
        if (k.focus != "buttons" || m.combat) return null
        if (view == "normal" || view == "combat") return when (key) {
            "PAD1" -> if (padPane(m) == PP_SELECT) DOWN_SELECT else null
            "PAD3" -> if (xMovable(slotOf(m, shown(), pos))) DOWN_MOVE else null      // (an add-on before p76: nothing, [xMoveOn])
            else -> null
        }
        if (toolAt(shown(), pos) != null) return null                                       // p34: the toolbar's
        if (view == "radial") return when (key) { "PAD1" -> DOWN_CHANGE; "PAD3" -> if (radId(pos) != 0) DOWN_MOVE else null; else -> null }   // p16
        val sl = slotOf(m, shown(), pos) ?: return null
        val fixed = sl.kind == PadMapModel.Kind.FIXED
        val filled = sl.kind != PadMapModel.Kind.NONE && !fixed && sl.kind != PadMapModel.Kind.BIND     // m34: a binding never moves
        return when (key) {
            "PAD1" -> if (!fixed || (PadMapModel.isFace(sl) && view == "combat")) DOWN_CHANGE else null
            "PAD3" -> if (filled) DOWN_MOVE else null
            else -> null
        }
    }


    // ---------------------------------------------------------------- p34 THE DS WOW TOOLBAR ON THE BARE D-PAD
    // (the user 2026-11-10: "when its selected replace those buttons with the DS WoW toolbar buttons, when uncheck it goes back to the
    // normal D-pad skills"): while the toolbar is on, WoW Defaults' bare D-pad shows what the toolbar does there (p36, the user 2026-11-10:
    // "The ds toolbar is overwriting my combat bar and it shouldn't, i should still be able to assign combat keys with it on": In combat's
    // D-pad stays the player's fight spells, which win in a fight as PadMap m44 always did; an empty one does the toolbar's action); the
    // player's own buttons stay underneath and come back when it is off. Nothing goes on them meanwhile (PadTabCtl p34 / PadMap refuse it).
    private class Tool(val word: String, val art: String?, val what: String, val wheel: Boolean = false)
    /** [tools]' words in the router's own language (PadMap's `d`), in [tools]' order */
    private val TOOL_WORDS = listOf("chat", "radial", "map", "home")
    private val tools = listOf(
        Tool("Chat", "ricon_chat", "Opens the Chat room."),
        Tool("Radial", null, "Opens the radial of the consumables in your bags.", wheel = true),   // the toolbar's own mini wheel
        Tool("Map", "ricon_map", "Opens Home's map."),
        Tool("Home bar", "home_live_base", "Puts the bar's cursor on the Home swirl: pick a room, ${Glyphs.name("a")} opens it."),
    )
    private fun toolbarOn(): Boolean = toolbarShown?.invoke() ?: (map?.dpad?.want == true)
    /** the toolbar's place on button [p] of set [s] in the tab on show, or null (the player's own button) */
    private fun toolAt(s: Int, p: Int): Tool? =
        if (s == 1 && p in 1..4 && cv() == "normal" && toolbarOn() && (!castBar() || drawingCtl))     // p36: never In combat's (its own spells)
            tools[TOOL_WORDS.indexOf(toolWord(map?.dpad?.dirs, p)).takeIf { it >= 0 } ?: (p - 1)] else null
    private fun toolArt(t: Tool) = t.art?.let { UiKit.tex(it) }
    private fun drawTool(c: Canvas, t: Tool, l: Float, tp: Float, size: Float) {
        UiKit.spell(c, toolArt(t), l, tp, size, UiKit.Spell.KNOWN)
        if (t.wheel) UiKit.miniWheel(c, l + size / 2f, tp + size / 2f, size * 0.4f)
    }
    /** the right page for a toolbar button: what it does, and how to have the button back */
    private fun drawToolRight(c: Canvas, t: Tool, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        drawTool(c, t, x0 + 36f, top + 16f, 96f)
        val pn = UiKit.inkPaint(40f, heading = true)
        c.drawText(Tr.t(t.word), x0 + 158f, top + 30f - pn.ascent() - 4f, pn)
        val dim = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        c.drawText(Tr.t("DS WoW toolbar"), x0 + 160f, top + 30f + pn.textSize + 28f, dim)
        val cy = top + 166f
        val pOn = UiKit.inkPaint(28f).apply { color = Theme.parchmentInkDim }
        c.drawText(Tr.t("On"), x0 + 8f, cy - 2f - (pOn.ascent() + pOn.descent()) / 2f, pOn)
        UiKit.padCombo(c, null, SpellsModel.combo(SpellsModel.PadSlot(0, 1, 1, pos), style()).button,
            maxOf(x0 + 66f, x0 + 20f + pOn.measureText(Tr.t("On"))), cy, 56f, Theme.parchmentInk, shadow = false)   // es / fr: after the word
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 204f, x1, top + 215f), PBMP) }
        // the Chat's hold to talk rows (the user, 2026-11-17: "I want the push to talk settings added to the chat button inside of the
        // controller binding room"), its help under them
        val helpY = if (talkKind() == TALK_CHAT) drawTalkRows(c, w, top + 236f) + 18f else top + 236f
        // two sentences, each its own words (a joined line has no translation of its own)
        val help = Tr.t(t.what) + " " + Tr.t("Turn the DS WoW toolbar off (Out of combat) to put your own spell here; it comes back as you left it.")
        val lay = StaticLayout.Builder.obtain(Tr.span(help), 0, Tr.span(help).length, TextPaint(UiKit.inkPaint(24f)), (x1 - x0 - 16f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build()
        c.save(); c.translate(x0 + 8f, helpY); lay.draw(c); c.restore()
        flash?.takeIf { SystemClock.uptimeMillis() < flashUntil }?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), actRect(w, h).centerX(), actRect(w, h).top - 64f, pw)
        }
    }

    // ---------------------------------------------------------------- m170 HOLD TO TALK ON THE CHAT BUTTON (the user, 2026-11-17: "I want the
    // push to talk settings added to the chat button inside of the controller binding room"): where WoW Defaults' chosen button IS the
    // Chat that holds to talk - the toolbar's Chat on the bare D-pad Left, or the DS Chat command on the bare Left (HoldTalk.leftIsChat's
    // own places) - its right page carries the SAME per-character settings as Settings > Bottom screen > Home (HomeSettings: one store,
    // two places; a change in either shows in both at once): "Hold to talk" Off / On and, while On, "On release". A button carrying
    // "Push to talk (hold)" (PadMap m170) carries "On release" (its hold works whatever the switch says). A finger taps a row; the
    // controller's Y (the add-on does nothing with Y here, PadTabCtl p54) steps Off -> On (Show, A sends) -> On (Send now) -> Off on
    // the Chat, and flips "On release" on push to talk. App settings only: no game action, in a fight too.

    /** which talk rows the chosen button carries now */
    private fun talkKind(): Int {
        if (view != "normal" || chooserList() != null || boxOpenNow() != null || carryNow() != null) return TALK_NONE
        val m = map ?: return TALK_NONE
        val s = shown()
        toolAt(s, pos)?.let { return if (it.word == "Chat") TALK_CHAT else TALK_NONE }
        val sl = slotOf(m, s, pos) ?: return TALK_NONE
        if (sl.kind != PadMapModel.Kind.COMMAND) return TALK_NONE
        return when (PadMapModel.commandOn(m, sl)?.key ?: sl.key) {
            HoldTalk.CHAT_KEY -> if (s == 1 && pos == HoldTalk.LEFT) TALK_CHAT else TALK_NONE
            PadMapModel.PTT_KEY -> TALK_PTT
            else -> TALK_NONE
        }
    }
    /** the character the settings are kept for (GameUi.character; the renders set their own) */
    var talkWho: () -> String? = { GameUi.character }
    private fun talkRow(i: Int, w: Float, y0: Float) = RectF(SPLIT + 40f, y0 + i * TALK_ROW_STEP, w - 56f, y0 + i * TALK_ROW_STEP + TALK_ROW_H)
    /** the rows on show: (press id, rect) */
    private fun talkRows(w: Float, y0: Float): List<Pair<Int, RectF>> = when (talkKind()) {
        TALK_CHAT -> listOf(DOWN_TALK to talkRow(0, w, y0)) +
            (if (HomeSettings.holdTalk(talkWho())) listOf(DOWN_TALK_REL to talkRow(1, w, y0)) else emptyList())
        TALK_PTT -> listOf(DOWN_TALK_REL to talkRow(0, w, y0))
        else -> emptyList()
    }
    /** the rows from [y0]; the bottom of the last */
    private fun drawTalkRows(c: Canvas, w: Float, y0: Float): Float {
        val who = talkWho()
        val rows = talkRows(w, y0)
        for ((i, row) in rows.withIndex()) {
            val (id, r) = row
            val label = if (id == DOWN_TALK) "${Tr.t(HomeSettingsSection.TALK_ROW)}: ${Tr.t(if (HomeSettings.holdTalk(who)) "On" else "Off")}"
                else "${Tr.t(HomeSettingsSection.RELEASE_ROW)}: ${Tr.t(if (HomeSettings.talkSendNow(who)) "Send now" else HoldTalk.SHOW_SENDS)}"
            val st = when { who == null -> UiKit.Button.DISABLED; isDown(id) -> UiKit.Button.DOWN; else -> UiKit.Button.UP }
            // Y on the first row (it steps the whole choice)
            if (i == 0) UiKit.button(c, r, label, glyph(6), st) else UiKit.button(c, r, label, st)
        }
        return rows.lastOrNull()?.second?.bottom ?: y0
    }
    /** the rows' place on the page on show (the right page's own y; the toolbar's Chat and a command page alike) */
    private fun talkRowsAt(w: Float): List<Pair<Int, RectF>> = talkRows(w, 188f + 236f)
    /** a finger on row [id] */
    private fun talkTap(id: Int) {
        val who = talkWho() ?: return
        when (id) {
            DOWN_TALK -> HomeSettings.setHoldTalk(who, !HomeSettings.holdTalk(who))
            DOWN_TALK_REL -> HomeSettings.setTalkSendNow(who, !HomeSettings.talkSendNow(who))
        }
        host.invalidate()
    }
    /** the controller's Y: the Chat's three steps, push to talk's flip */
    private fun talkY() {
        val who = talkWho() ?: return
        when (talkKind()) {
            TALK_CHAT -> {
                val (on, now) = HoldTalk.nextSetting(HomeSettings.holdTalk(who), HomeSettings.talkSendNow(who))
                HomeSettings.setTalkSendNow(who, now); HomeSettings.setHoldTalk(who, on)
            }
            TALK_PTT -> HomeSettings.setTalkSendNow(who, !HomeSettings.talkSendNow(who))
        }
        host.invalidate()
    }

    /** the tab on show, for [ControllerView] */
    fun currentView(): String = view
    /**
     * BottomSync round 3 (the review, 2026-11-26: "the Spellbook / Controller tab ... come back without their state" on the bottom-grid
     * return, a rebuild; the add-on's padtabctl is never kept by DocMemory): the tab, the set, the chosen button and the radial's page,
     * for a host made again. Laid back as the add-on's own (no echo window, no tap: the game's window is still on them, and the add-on's
     * next document wins as always)
     */
    fun keepUi(): Map<String, String> = mapOf("view" to view, "set" to set.toString(), "pos" to pos.toString(), "rpage" to rpage.toString())
    fun restoreUi(k: Map<String, String>) {
        k["view"]?.takeIf { it.isNotEmpty() }?.let { view = it; viewUntil = 0L }
        k["set"]?.toIntOrNull()?.let { set = it }
        k["pos"]?.toIntOrNull()?.let { pos = it }
        k["rpage"]?.toIntOrNull()?.let { rpage = it }
        host.invalidate()
    }
    /** cb20 (Home's + on an empty cast bar slot): the chooser opens on [view]'s slot [p] once the add-on's echo has the room on it (a
     *  finger's Choose, as if pressed there; the room's put then goes on that slot); given up after [CHOOSER_WAIT_MS] */
    private var chooserWant: Pair<String, Int>? = null
    private var chooserWantUntil = 0L
    fun chooserOnEcho(view: String, p: Int) {
        chooserWant = view to p; chooserWantUntil = SystemClock.uptimeMillis() + CHOOSER_WAIT_MS
        pick(1, p)
    }
    private fun chooserEcho(c: PadMapModel.Ctl, now: Long) {
        val (v, p) = chooserWant ?: return
        if (now >= chooserWantUntil || (c.note == "leave")) { chooserWant = null; return }
        if (!c.on || c.view != v || c.pos != p) return
        chooserWant = null
        fingerOnButton = true
        fingerChooser(null)
        host.invalidate()
    }

    /**
     * p69 A FINGER'S BIND (the user, 2026-12-07: "when opening controller binds, and selecting bind, the D pad seems to not move over to
     * the side of the window to move around the binds selection, instead moving on the left side basically closing the binding. I
     * noticed when trying to apply a tap to cast bind."): the chooser a finger opens (Bind, Home's + on an empty tap-to-cast slot) is
     * shown at once, and while the room holds the controller the add-on's OWN chooser is opened on the same button (Book b102's page-4
     * code 2, as its A) - so the D-pad walks the chooser, A picks and B backs out. It was the app's alone: the add-on's cursor stayed on
     * the buttons, the D-pad walked the left page and its echo closed the app's chooser. The add-on's echo ("chooser") takes over.
     */
    private fun fingerChooser(lock: Int?) {
        tLock = lock; tChooser = "spells"; scroll = 0f
        if (ctl?.on == true) tap(PadMapModel.chooseCells())
    }

    /** a finger chose a tab: shown at once; the addon's echo (its padtab pick) follows */
    fun showTabLocal(v: String) {
        view = v; viewUntil = SystemClock.uptimeMillis() + ECHO_MS; tChooser = null; tBox = null
        if (v != "normal" && PadMapModel.isStick(pos)) pos = if (pos == PadMapModel.POS_L3) 4 else 8     // m150: the sticks are WoW Defaults'
        host.invalidate()
    }
    /** m150 STICK BUTTONS (GitHub #78): L3 / R3 are WoW Defaults' only (In combat, the radial and Party show the eight) */
    private fun sticksShown() = cv() == "normal"
    /** p56: the situation's CONTROLLER view (the page draws it whether the cursor is on the controller or on the bar) */
    private fun cv(): String = when (view) { "castbar", "castbar2", "castbar3" -> "normal"; "cbfight" -> "combat"; "pbar" -> "party"; else -> view }
    /** the chosen button is a stick (p52: its chooser is the eight's, all five tabs; no Move: no bar slot) */
    private fun stickHere() = sticksShown() && PadMapModel.isStick(pos)

    // ---------------------------------------------------------------- data in

    fun onMap(m: PadMapModel.Map) {
        map = m
        if (pageWant == m.page) pageWant = null
        host.invalidate()
    }

    fun onCtl(c: PadMapModel.Ctl) {
        val now = SystemClock.uptimeMillis()
        val was = ctl
        // p9: the carried button landed -- the two pictures cross (the map is still the old one: it follows the move)
        val from = was?.carry ?: carryLocal?.takeIf { now < carryUntil }
        if ((c.note == "moved" || c.note == "swapped") && from != null && c.view != "radial") startFly(from, c.pos, c.shown, c.note == "swapped")
        ctl = c
        // a finger's (or the controller's) Move / Cancel shown at the press: the addon's word ends it
        if (now >= carryUntil || (c.carry == null) == (carryLocal == null) || c.note in CARRY_NOTES || !c.on) { carryUntil = 0L; carryLocal = null }
        if (now >= pickUntil || (c.set == set && c.pos == pos)) { set = c.set; pos = c.pos; pickUntil = 0L }
        if (c.view == "radial") {                                           // p16: the radial's page, its slices, the carried spell
            if (now >= rpageUntil || c.rpage == rpage) { rpage = c.rpage; rpageUntil = 0L }
            radWant?.let { (pg, p, id) -> if (now >= radWantUntil || (c.rpage == pg && c.rad.getOrNull(p - 1) == id)) radWant = null }
            val cr = c.carry
            if (cr == null) radCarryId = 0
            else if (radCarryId == 0 && cr.page == c.rpage) radCarryId = c.rad.getOrNull(cr.pos - 1) ?: 0
            radialEvents(c, was)
        }
        if (!PadMapModel.touchNote(c.note)) { tChooser = null; tBox = null }
        chooserEcho(c, now)                                                  // cb20: Home's + asked for the chooser on this slot
        // the tab is the addon's (p9); a finger's own pick wins until its echo
        if (now >= viewUntil || c.view == view) { view = c.view; viewUntil = 0L }
        // feat/ctl-sheet-front: the cursor left a finger's page's place: the page closes (it never comes back with the place)
        if (touchSheet != 0 && touchSheetKey != sheetKey()) { touchSheet = 0; touchSheetKey = "" }
        // p74b: the add-on's cursor moved by the pad (any note but a finger's "touch-..."): the pad leads the pane's buttons
        if (c.note?.startsWith("touch") != true && (c.note == "move" || c.focus != (was?.focus ?: c.focus) || c.krow != (was?.krow ?: c.krow))) padLed = true
        if (c.note == "combat") say(COMBAT)
        if (c.note == "spell-not-in-book") say("That spell is not in the book now")
        if (c.note == "stays-back") say("${buttonWord(7)} stays the game's Back")
        if (c.note == "fixed") say("The game keeps that button for itself out of combat")
        if (c.note == "locked") say("The game keeps that button for itself")
        if (c.note == "b-bound-hold" || c.note == "touch-b-bound-hold") say(B_HOLD_HELP)   // issue 725 (p80): a binding put on B moves Back to the hold
        if (c.note == "b-bound-dt" || c.note == "touch-b-bound-dt") say(B_DT_HELP)         // ... or to the double tap (B's gear)
        if (c.note == "hold-b") say(B_HOLD_LOCKED)                       // p74: A on B's locked Hold row
        if (c.note == "nothing-to-move") say("Nothing on this button to move")
        if (c.note == "move-x") say(MOVE_X)                                  // p76: X on the button moves it, never the skills
        if (c.note == "swap-combat-tab") say(SWAP_COMBAT_TAB)                // p76: the In melee row is the In combat tab's
        if (c.note == "swap-off") say(SWAP_OFF_LINE)
        // m34 / p15: a binding where the router cannot reach, and a binding never moves
        if (c.note == "bind-layer") say("Only on a button with no trigger, or with ${setWord(2)}")
        if (c.note == "bind-dpad bar") say("The DS WoW toolbar has the plain D-pad")
        if (c.note == "dpad-bar") say("The DS WoW toolbar has this button: turn it off to use it")    // p34
        if (c.note == "bind-fixed") say("The game keeps that button for itself")
        if (c.note == "bind-form") say("A form's set has no game key of its own")                  // p43
        if (c.note == "bind-move") say("It rides the key, not the bar: clear it and choose it where you want it")
        if (c.note == "stick-binds") say("Game keys only")                                          // m150 / p49
        if (c.note == "stick-normal") say("L3 / R3 are set on Out of combat")                        // p52: no fight layer on a stick
        if (c.note == "cb-bind") say("Game keys only on buttons")                                   // p53: the cast bar casts
        if (c.note == "cb-hidden") say(HIDDEN_LINE)                                                 // p55 (D5): Show in combat off
        if (c.note == "cb-phidden") say(PARTY_OFF_LINE)                                             // p56: Bar in Party mode off
        if (c.note == "cb-off") say("Bar is off")                                                   // p55 (D2)
        if (c.note == "cb-one-bar") say("Turn on More bars to switch bars")                          // p79: Y with bar 1 the only bar on
        if (c.note == "move-refused") say("The game did not move it")
        if (c.note == "not-on-radial") say("The spell radial takes spells only")
        if (c.note == "paused") say(PAUSED_LINE)                            // m40 / p18
        host.invalidate()
    }

    /** the carried button [from] went onto [to] (in set [toSet]); [swap]: what was there went back to [from]'s place */
    private fun startFly(from: PadMapModel.Carry, to: Int, toSet: Int, swap: Boolean) {
        val m = map ?: return
        val a = viewIcon(m, at(m, from.set, from.pos), from.pos)
        val toR = square(to)
        val fromA = carriedRect(toR)
        val b = if (swap) viewIcon(m, at(m, toSet, to), to) else null
        val back = if (swap && from.set == toSet) square(from.pos) else null
        fly = Fly(a, fromA, toR, b, if (swap) toR else null, back, SystemClock.uptimeMillis())
        host.invalidate()
    }

    /** p12: what the last Extra touch meant (a command key or an id), to check the addon's answer against (the pad owner's rule) */
    private var extraSent: String? = null

    fun onAck(a: PadMapModel.Ack) {
        if (a.op == "extra") {
            val meant = extraSent
            extraSent = null
            if (a.ok && meant != null && a.what != null && a.what != meant) say("Put ${a.name ?: "something else"} instead: check the button")
            else if (!a.ok) say(when (a.why) {
                "combat" -> COMBAT
                "fixed" -> "The game keeps that button for itself"
                "no page picked" -> "The tap did not arrive: tap it again"
                "no entry" -> "That one is gone from the list: look again"
                "room not open" -> "Open the Controller room first"
                "paused" -> PAUSED_LINE
                else -> "The game did not take it" + (a.why?.let { " ($it)" } ?: "")
            })
            host.invalidate()
            return
        }
        if (!a.ok) say(when (a.why) {
            "combat" -> COMBAT
            "fixed" -> "The game keeps that button for itself"
            "no macro slot" -> "All General Macros are in use"
            "no char macro slot" -> "All Character Macros are in use"
            "not a spell" -> "Put a spell on this button first (Out of combat)"
            "not a face button" -> "${buttonWord(7)} stays the game's Back"
            "paused" -> PAUSED_LINE                                         // m40
            // m41 / m43: the plain D-pad is the DS toolbar's while it is on; a game binding rides that key
            "dpad bar" -> "The DS toolbar has the plain D-pad: hold a trigger, or turn the toolbar off"
            "bind" -> "A game key rides this button: clear it first"
            "stick taken" -> "The game took the stick back"                                       // m150
            "layer" -> "Only on a button with no trigger, or with ${setWord(2)}"                     // m157: ZR / ZL + ZR + a stick
            else -> "The game did not take it" + (a.why?.let { " ($it)" } ?: "")
        })
        host.invalidate()
    }

    /** the layout the addon moves by is not the app's: the next touch-open tells it (a no-action pick) */
    fun needsLayout(): Boolean = ctl?.swap != swap()
    fun layoutCell(): Pair<String, Int> = PadMapModel.ROW_LAYOUT to PadMapModel.colLayout(swap())

    /** the tab is shown (true) or not: the triggers are read only while it is, and nothing of the app's own stays open after it */
    fun setActive(on: Boolean) {
        touchSheet = 0; touchSheetKey = ""                                  // feat/ctl-sheet-front: the room opened / left closes a page
        if (on && reader == null && !otherReader()) {
            reader = PadInput(onPad = { l, r, lb, _ ->
                // p40: ZL / ZR are the game's Shift / Ctrl (never the add-on's presses): the keyboard's Backspace / Shift, the grid's page
                if (editorOpen() && view == "radial") {
                    if (l && !lt) host.post { editorKey(if (edName != 0) "PADLTRIGGER" else "PAD4") }
                    if (r && !rt) host.post { editorKey(if (edName != 0) "PADRTRIGGER" else "PAD3") }
                }
                if (l != lt || r != rt) { lt = l; rt = r; host.invalidate() }
                lbEdge(lb)
            }, onStatus = { _, _ -> }, onButtons = { m -> press.onHeld(m); padFirst(m) }).also {
                it.triggerSwap = CastSettings.triggerSwap
                it.start()
            }
        } else if (!on) {
            reader?.stop(); reader = null; lt = false; rt = false
            tChooser = null; tBox = null
        }
    }

    /** p13 / b27 LB FROM THE APP (the user on b124: "the main tabs in the controller room move right with R but wont move back left with L"):
     *  on this device LB is the game's emulated Ctrl (GamePadEmulateCtrl = PADLSHOULDER, measured 2026-09-28), so the capture never hears it.
     *  The shared reader sees the bumper (read-only); on its RELEASE (the game's Ctrl up again), while the addon's room holds the
     *  controller, ONE tap on padtab 9 does what LB does (the chooser's tab before, or the room's). The room's tab shows at once. */
    private var lbHeld = false
    private fun lbEdge(lb: Boolean) {
        if (lb == lbHeld) return
        lbHeld = lb
        if (lb || ctl?.on != true) return
        if (boxOpenNow() == null && lrOnChooser()) {
            // PadTabCtl p66: the chooser open = LB is ITS tab before (no wrap), shown at once as a finger's tab is (until the add-on agrees)
            val keys = map?.let { chooserTabs(it) }.orEmpty()
            val i = keys.indexOf(chooserList()) - 1
            if (i >= 0) { cTabWant = keys[i]; cTabUntil = SystemClock.uptimeMillis() + ECHO_MS; scroll = 0f; host.invalidate() }
        } else if (boxOpenNow() == null) {
            // p53: the tab before among those shown (the DS tab never; Party mode only while it is allowed); p56: the situations' row
            // order (Out of combat, In combat, Party mode, Spell radial), the device kept (a bar's slot: the situation's bar before)
            val row = SITUATIONS.filter { it != "party" || GameUi.partyModeOn() }
            val i = row.indexOf(top()) - 1
            if (i >= 0) showTabLocal(if (castBar()) PadMapModel.barOf(row[i]) ?: row[i] else row[i])
        }
        // the tap-timing rule: no tap within ~150 ms of a controller change
        host.postDelayed({ if (ctl?.on == true && host.isShown) tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.COL_LB)) }, LB_TAP_MS)
    }

    // ---------------------------------------------------------------- what is shown

    private fun style(): SpellsModel.PadStyle = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> SpellsModel.PadStyle.LTR
        CastSettings.ButtonLayout.PLAYSTATION -> SpellsModel.PadStyle.SHP
        CastSettings.ButtonLayout.NINTENDO -> SpellsModel.PadStyle.REV
    }
    private fun swap() = CastSettings.faceSwap                          // f-abxy-split: the ABXY LOCATION, not the glyphs

    /** the set on show: a held trigger's (as the game's bar), else the one chosen; while a chooser or its box is up, the set it opened on */
    private fun shown(): Int = lockedSet() ?: when { lt && rt -> 4; lt -> 2; rt -> 3; else -> set }
    /** b-bind-hold-triggers (the user 2026-10-13: "the layer should stay held until the bind completes, even if the triggers are released"):
     *  the controller's chooser is latched by the add-on (PadTabCtl p26, its `shown`); a finger's by [tLock] */
    private fun lockedSet(): Int? = when {
        view == "radial" -> null
        tChooser != null || tBox != null -> tLock
        ctlChooser() != null || ctlBox() != null -> ctl?.shown
        else -> null
    }
    /** the chooser's layout: the tab's (In combat = fight spells). batch5, the user's pick "No flip in the chooser": its Normal | In
     *  combat pair is gone (the Spellbook's Bind box has the switch) */
    private fun fight(): Boolean = view == "combat"

    // ---------------------------------------------------------------- p29 (f-combat-forms, PadMap m55): the In combat tab's FORM row
    /** the form whose own set the room shows now (the In combat tab, a form chosen; PadMap m204: every set); null = the caster's */
    private fun formNow(): Int? = ctl?.form?.takeIf { cv() == "combat" && (map?.forms?.any { f -> f.id == it } == true) }
    /** the button as the room shows it: with a form chosen, the bare set's positions are that form's own In-combat spells (empty = the
     *  caster's spell fights there); B (7) stays the game's Back */
    private fun slotOf(m: PadMapModel.Map, s: Int, p: Int): PadMapModel.Slot? {
        if (castBar()) return cbSlot(p)                                     // p53
        return ctlSlotOf(m, s, p)
    }
    /** p56: the controller's button [p] as drawn (the cursor on the bar or not) */
    private fun ctlSlotOf(m: PadMapModel.Map, s: Int, p: Int): PadMapModel.Slot? {
        val f = formNow() ?: return PadMapModel.slot(m, s, p)
        return PadMapModel.formSlot(m, f, s, p) ?: PadMapModel.slot(m, s, p)         // PadMap m204: that form's own on every set
    }
    /** the form row: Caster, then the forms (between the set row and the buttons) */
    private fun formRect(i: Int) = PadDiamonds.rect(PadDiamonds.formRect(i))

    // ---------------------------------------------------------------- p53 THE CAST BAR TAB
    /** the cursor is on a situation's bar (p55: WoW Defaults > Tap to cast or In combat > Tap to cast; p56: Party mode's too) */
    private fun castBar() = PadMapModel.isBar(view)
    /** p56: the situation on show and its bar's layer ("castbar" own, "cbfight" the fight layer, "pbar" Party mode's) */
    private fun top() = PadMapModel.topOf(view)
    /** (MORE BARS, issue 653: a More bar's page - "castbar2" / "castbar3" - is its own bar view) */
    private fun barView(): String? = if (CastStripModel.barOfView(view) > 1) view else PadMapModel.barOf(top())
    /** MORE BARS: the bar (1-3) the section shows */
    private fun barNo(): Int = barView()?.let { CastStripModel.barOfView(it) } ?: 1
    /** MORE BARS: the More bars on (the add-on has them: xl) - the section's bar chips while any is on (Out of combat only) */
    private fun moreOn(): Int = if (top() == "normal") CastStripModel.moreBarsNow(HomeSettings.moreBars, CastStripModel.Live.bar) else 0
    /** the slots of bar [b] (bar 1: its layer for the situation; a More bar: its one set) */
    private fun barSlots(bv: String): List<CastStripModel.Slot>? {
        val bar = CastStripModel.Live.bar
        val b = CastStripModel.barOfView(bv)
        return if (b > 1) CastStripModel.xbar(bar, b)?.slots else when (bv) { "cbfight" -> bar?.fslots; "pbar" -> bar?.pslots; else -> bar?.slots }
    }
    /** MORE BARS: chip [b]'s place on the section's heading line (bars 1 to 1 + [moreOn]), right-aligned to the rule's end */
    private fun barChip(b: Int, n: Int): RectF {
        val w = 64f; val g = 10f
        val x1 = SituationPage.RULE_X1 - (n - b) * (w + g)
        return RectF(x1 - w, SituationPage.BAR_HEAD_Y - 24f, x1, SituationPage.BAR_HEAD_Y + 24f)
    }
    /** a finger on bar chip [b]: that bar's page (bar 1 by padtab 39 then 29; a More bar by page-4 code 15 then 30) */
    private fun tapBarChip(b: Int): Boolean {
        if (!CastStripModel.ctlTab(CastStripModel.Live.bar)) return false
        val v = CastStripModel.xView(b)
        fingerOnButton = true
        tap(if (b > 1) CastStripModel.xOpenCells(b, 1, false) else CastStripModel.ctlTabCells())
        showTabLocal(v)
        return true
    }
    /** p55: In combat > Tap to cast, the bar's in-combat layer (p56: In combat's bar, the cursor there or not) */
    private fun cbFight() = barView() == "cbfight"
    /** p56: Party mode's bar */
    private fun cbParty() = barView() == "pbar"
    /** p55 (D2): the bar is Off in Settings: the bar veiled, "Turn on" */
    private fun barOffNow() = !HomeSettings.castBarOnAnyTab                 // (edit tabs: Off on every tab of Home - the review)
    private fun cbOff() = castBar() && barNo() == 1 && barOffNow()      // (MORE BARS: bars 2 and 3 never lock, as the add-on)
    /** p55 (D5): Show in combat off: In combat's bar is locked ("Hidden in fights"); p56: Bar in Party mode off: Party mode's */
    private fun barHidden() = (cbFight() && !CastStripModel.showOf(HomeSettings.castBarCombat)) || (cbParty() && !HomeSettings.castBarPartyShow)
    private fun cbHidden() = castBar() && barHidden()
    /** the veil's one word */
    private fun hiddenWord() = if (cbParty()) PARTY_OFF_LINE else HIDDEN_LINE
    /** p55: the page takes nothing now */
    private fun cbLocked() = cbOff() || cbHidden()
    /** cast bar slot [p] (1-8) as one of the page's slots (a storage of its own: Change / Move work on it as on a button) */
    private fun cbSlot(p: Int): PadMapModel.Slot {
        val s = barView()?.let { barSlots(it) }?.getOrNull(p - 1)        // p55 / p56: the layer's (MORE BARS: a More bar's own set)
        if (s == null || !s.filled) return PadMapModel.Slot(p, p, PadMapModel.Kind.NONE, null, null, 0)
        val kind = when (s.kind) {
            CastStripModel.Kind.SPELL -> PadMapModel.Kind.SPELL; CastStripModel.Kind.ITEM -> PadMapModel.Kind.ITEM
            CastStripModel.Kind.MOUNT -> PadMapModel.Kind.OTHER; CastStripModel.Kind.COMMAND -> PadMapModel.Kind.COMMAND
            CastStripModel.Kind.MACRO -> PadMapModel.Kind.MACRO                                          // cb13 (#553)
        }
        val name = s.name ?: if (s.kind == CastStripModel.Kind.SPELL) lastBook?.let { b -> SpellsModel.tabSpells(b)
            .firstOrNull { it.spellId == s.id || it.actionId == s.id }?.name } else null
        return PadMapModel.Slot(p, p, kind, s.id, name ?: if (s.kind == CastStripModel.Kind.SPELL) "Spell" else null, s.icon ?: 0, key = s.key)
    }
    /** the slot as the page shows it (the cast bar's, else the bar's) */
    private fun at(m: PadMapModel.Map, s: Int, p: Int): PadMapModel.Slot? = if (castBar()) cbSlot(p) else PadMapModel.slot(m, s, p)
    /** what a put on the chosen place replaces (PadMapModel.replaces; the cast bar's slot on its tab) */
    private fun replacesHere(m: PadMapModel.Map): PadMapModel.Slot? =
        at(m, shown(), pos)?.takeIf { it.kind != PadMapModel.Kind.NONE && it.kind != PadMapModel.Kind.FIXED }
    /** slot [p]'s tile: one row of 8 in the bar's well, across the left page (p56: under the controller, [SituationPage]) */
    private fun cbTile(p: Int): RectF = SituationPage.tile(p)
    private fun cbWell() = SituationPage.well()
    /** p56 THE BAR'S SECTION of the situation on show: its heading, its well, the layer's 8 (a set one with its badge, an empty one
     *  blank as on Out of combat: the user, 2026-11-23), the numbers; the cursor only while it is on the bar; veiled while locked */
    fun drawBar(c: Canvas) {
        val m = map ?: return
        val bv = barView() ?: return
        if (!CastStripModel.ctlTab(CastStripModel.Live.bar)) return                      // an older add-on: no bar here
        val onBar = castBar()
        val k = ctl?.takeIf { it.on }
        val open = chooserList() != null || tBox != null || ctlBox() != null
        // MORE BARS (issue 653; the user's pick 2026-12-15: "Yes, Y switches bars"): with More bars on, the heading names the bar and the
        // bars' chips (1 2 3) stand on its line - a finger picks one, Y steps them (the add-on's own walk: code 15's 25-27 told it how many)
        val more = moreOn()
        val bn = barNo()
        val head = if (more > 0) "Tap-to-cast bar $bn" else "Tap-to-cast bar"
        val chipsAt = if (more > 0) barChip(1, 1 + more).left - 12f else SituationPage.RULE_X1
        SituationPage.section(c, head, SituationPage.Icon.TAP, SituationPage.BAR_HEAD_Y, x1 = chipsAt, lit = onBar)
        if (more > 0) {
            for (b in 1..1 + more) UiKit.choice(c, barChip(b, 1 + more), b.toString(), b == bn)
            val ph = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim; textAlign = Paint.Align.RIGHT }
            if (onBar) c.drawText(Tr.t(NEXT_BAR_HINT), SituationPage.RULE_X1, SituationPage.NUM_Y + 34f, ph)
        }
        UiKit.module(c, cbWell())
        val pn = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim; textAlign = Paint.Align.CENTER }
        val locked = (barOffNow() || barHidden()) && bn == 1
        val layer = barSlots(bv)
        for (p in 1..8) {
            val r = cbTile(p)
            val bs = layer?.getOrNull(p - 1)?.takeIf { it.filled }
            val spent = bs?.kind == CastStripModel.Kind.ITEM && bs.count == 0
            // p55 / p56: a set one wears its layer's badge (the crossed swords, the party). An empty slot of a layer still falls
            // through when cast (Party > In combat > own) but draws blank, exactly as an empty Out of combat slot (the user,
            // 2026-11-23: "No caption needed, just show them blank and be consistent like the controller bar out of combat")
            UiKit.slot(c, bs?.let { cbIcon(it) }, r.left, r.top, r.width(), count = bs?.countShown ?: 0,
                dim = locked || spent || bs?.queued == true)
            if (bs != null && !locked) {
                if (bv == "cbfight") swords(c, r.right - 6f, r.top + 6f, 30f)
                else if (bv == "pbar") Icons2.draw(c, SituationPage.Icon.PARTY, r.right - 6f, r.top + 6f, 30f)
            }
            if (onBar && p == pos && chooserList() != null) UiKit.checkedGlow(c, RectF(r))
            c.drawText(p.toString(), r.centerX(), SituationPage.NUM_Y, pn)
        }
        if (locked) SituationPage.veil(c, if (barOffNow()) "Bar is off" else hiddenWord())
        if (!onBar) return
        val carry = carryNow()
        if (carry != null) {
            val r = cbTile(carry.pos)
            c.drawRoundRect(RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f), 6f, 6f, PGHOST)
            if (carry.pos != pos && cbSlot(pos).kind != PadMapModel.Kind.NONE) swapMark(c, cbTile(pos))
        }
        val quiet = SystemClock.uptimeMillis() >= pickUntil
        if (cursorOnTabs() && !open) {}
        else if (k != null && (k.focus == "tabs" || k.focus == "switches" || k.focus == "subtabs") && !open && quiet) {}
        else if (chooserList() != null) {}
        else UiKit.slotFocus(c, cbTile(pos))
        if (carry != null) UiKit.carried(c, carryIcon(m, carry), cbTile(pos))
        drawFly(c)
    }
    /** p55: a cast bar slot's own picture (q9: a spell radial's command wears its picked spell) */
    private fun cbIcon(s0: CastStripModel.Slot): android.graphics.Bitmap? {
        val s = CastStripModel.radialFaced(s0) ?: s0
        return if (s.kind == CastStripModel.Kind.COMMAND && PadMapModel.kitArt(s.key) != null) UiKit.tex(PadMapModel.kitArt(s.key)!!)
        else (s.icon ?: CastStripView.MACRO_QMARK.takeIf { s.kind == CastStripModel.Kind.MACRO })?.let { Icons.get(it) ?: UiKit.icon(it) }
    }
    /** the form row shows: In combat (a character with forms), or out of combat while the game lays a form bar (PadMap m57, the user's A) */
    private fun formsShown(m: PadMapModel.Map) = m.forms.isNotEmpty() && (cv() == "combat" || (cv() == "normal" && m.stance != null))
    /** p56: the form row's note, drawn on screen under the controller (outside its 0.8 picture) */
    private var formNote: String? = null
    private fun drawForms(c: Canvas, m: PadMapModel.Map, book: SpellsModel.Book?) {
        formNote = null
        if (!formsShown(m)) return
        val chosen = ctl?.form ?: 0
        val list = listOf<PadMapModel.Form?>(null) + m.forms.take(10)
        for ((i, f) in list.withIndex()) {
            val r = formRect(i)
            if (r.right > SPLIT - 20f) break
            UiKit.choice(c, r, "", (f?.id ?: 0) == chosen)
            // the user on test20: "I don't like the *caster* for forms, it should just be the class Icon": the caster's tab wears the
            // class's own icon (the book's class line, as the chooser's General tab), no word; the word only until the book has come
            val classBmp = if (f == null) book?.lines?.firstOrNull { it.index == 1 }?.let { Icons.get(it.icon) } else null
            if (f == null && classBmp == null) UiKit.choice(c, r, "Caster", 0 == chosen)
            (if (f != null) Icons.get(f.icon) else classBmp)?.let { bmp ->
                val sz = 54f
                c.drawBitmap(bmp, null, RectF(r.centerX() - sz / 2f, r.centerY() - sz / 2f, r.centerX() + sz / 2f, r.centerY() + sz / 2f), PBMP)
            }
        }
        val k = ctl?.takeIf { it.on }
        if (k != null && k.focus == "forms" && SystemClock.uptimeMillis() >= pickUntil) UiKit.focus(c, formRect((k.fcur ?: 0).coerceIn(0, list.size - 1)), onPaper = true)
        // out of combat: the game's own form bar is known only once the player has been in that form (PadMap m57 learns it there)
        val fo = m.forms.firstOrNull { it.id == chosen }
        if (cv() == "normal" && fo != null && !fo.bar) {
            val p = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
            p.textAlign = Paint.Align.CENTER
            // m155: under the sticks' pair (it was at 806, where L3 / R3 now sit), over the page arrows
            p.textSize = 22f
            c.save(); c.restore()
            formNote = Tr.t("Shift into ${fo.name} once: the game then shows its bar here")
        }
    }
    private fun page(): Int {
        val want = pageWant
        return if (want != null && SystemClock.uptimeMillis() < pageUntil) want else map?.page ?: 1
    }

    private fun triggers(): Pair<String, String> = SpellsModel.triggerNames(style())
    private fun setWord(s: Int): String = triggers().let { (l, r) -> when (s) { 2 -> l; 3 -> r; 4 -> "$l + $r"; else -> "None" } }
    private fun buttonWord(p: Int): String = when (p) {
        1 -> "D-pad Left"; 2 -> "D-pad Up"; 3 -> "D-pad Right"; 4 -> "D-pad Down"
        PadMapModel.POS_L3, PadMapModel.POS_R3 -> PadMapModel.stickWord(p)                            // m150
        else -> {
            val key = when (p) { 5 -> "x"; 6 -> "y"; 7 -> "b"; else -> "a" }
            if (style() == SpellsModel.PadStyle.SHP)
                mapOf("x" to "Square", "y" to "Triangle", "b" to "Circle", "a" to "Cross").getValue(key)
            else key.uppercase()
        }
    }
    /** a button's words ("LT + X"); the Controller room's clean-up box names its buttons with it */
    fun comboWord(s: Int, p: Int) = if (castBar()) "slot $p" else (if (s == 1) "" else setWord(s) + " + ") + buttonWord(p)   // p53
    /** p56: the compact page arrows on the "Controller" heading's line (the bar's pages 1-3) */
    private fun pageArrow(i: Int): RectF { val cx = PAGE_CX + (if (i < 0) -PAGE_DX else PAGE_DX); return RectF(cx - 24f, SituationPage.CTL_HEAD_Y - 24f, cx + 24f, SituationPage.CTL_HEAD_Y + 24f) }
    private fun drawPaging(c: Canvas, pages: Int) {
        if (pages <= 1) return
        val pg = page()
        UiKit.arrow(c, "left", pageArrow(-1).centerX(), SituationPage.CTL_HEAD_Y, 44f, if (pg > 1) UiKit.Button.UP else UiKit.Button.DISABLED)
        UiKit.arrow(c, "right", pageArrow(1).centerX(), SituationPage.CTL_HEAD_Y, 44f, if (pg < pages) UiKit.Button.UP else UiKit.Button.DISABLED)
        val p = UiKit.inkPaint(24f).apply { textAlign = Paint.Align.CENTER }
        c.drawText(Tr.t("$pg / $pages"), PAGE_CX, SituationPage.CTL_HEAD_Y - (p.ascent() + p.descent()) / 2f, p)
    }
    private fun glyph(p: Int) = SpellsModel.combo(SpellsModel.PadSlot(0, 1, 1, p), style()).button


    private fun chooserList(): String? = tChooser ?: ctl?.takeIf { it.on }?.chooser?.let { ch ->
        cTabWant?.takeIf { SystemClock.uptimeMillis() < cTabUntil && it != ch.list } ?: ch.list.also { cTabWant = null } }
    private fun ctlChooser(): PadMapModel.Chooser? = if (tChooser != null) null else ctl?.takeIf { it.on }?.chooser
    private fun ctlBox(): PadMapModel.Box? = if (tBox != null) null else ctl?.takeIf { it.on }?.box

    private fun say(text: String) { flash = text; flashUntil = SystemClock.uptimeMillis() + FLASH_MS; host.postDelayed({ host.invalidate() }, FLASH_MS + 50) }

    /** m34: Jump and Interact wear the room's own fixed pictures (the game's gamepad art, UI Art), the others their fileID */
    private fun bindIcon(key: String?, icon: Int) = when (key) {
        "JUMP" -> UiKit.tex("fixed_jump"); "INTERACTTARGET" -> UiKit.tex("fixed_interact"); else -> Icons.get(icon)
    }

    /** m34 / p43 why the chosen button cannot take a game binding (PadMap's rule, ChooserTabs.bindBlock), or null when it can */
    private fun bindBlock(m: PadMapModel.Map): String? =
        ChooserTabs.bindBlock(shown(), pos, toolbar = m.dpad?.want == true, form = formNow() != null && (shown() != 1 || pos != 7))

    private fun bindWhy(m: PadMapModel.Map): String? = when (bindBlock(m)) {
        "form" -> "A form's set has no game key of its own"                // p43 (PadMap m141)
        "fixed" -> "The game keeps that button for itself"
        "layer" -> "Only on a button with no trigger, or with ${setWord(2)}: the game keeps ${setWord(3)} to itself"
        "dpad bar" -> "The DS WoW toolbar has the plain D-pad: turn it off, or use ${setWord(2)}"
        else -> null
    }

    /** m34 the same, as the end of one short line under the chooser ("Jump" + it) */
    private fun bindShort(m: PadMapModel.Map): String? = when (bindBlock(m)) {
        "form" -> "cannot go on a form's set"
        "fixed" -> "cannot go on the game's own button"
        "layer" -> "works on buttons without a trigger, or with ${setWord(2)}"
        "dpad bar" -> "needs the DS WoW toolbar off, or ${setWord(2)}"
        else -> null
    }

    /** the chosen button's name on the right page (tests: m155's game binding on an empty stick) */
    fun shownName(): String? = map?.let { m -> nameOf(m, slotOf(m, shown(), pos)) }
    /** (tests, the 1667 review: a chosen form's place) the chosen button's pane now - its gears (1 Press, 2 Hold, 3 In melee), the
     *  page open (0 none), the Hold row, the alert of side 1-3 and the open chooser's pinned row (its id: "unswap", "unhold", ...) */
    fun gearsShown(): List<Int> = map?.let { m -> gearsOf(m, slotOf(m, shown(), pos)) } ?: emptyList()
    fun sheetShown(): Int = map?.let { m -> sheetNow(m, slotOf(m, shown(), pos)) } ?: 0
    fun holdRowShown(): Boolean = map?.let { m -> holdRowDrawn(m, slotOf(m, shown(), pos)) } == true
    fun alertShown(side: Int): SkillAlert.Look? = map?.let { m -> alertNow(slotOf(m, shown(), pos), side) }
    fun pinnedShown(): String? = map?.let { m -> pinned(m)?.let { idOf(it) } }
    /** (tests) the controller key [key] ("PAD1" A, "PAD3" X ...) pushes one of the page's buttons at its press now */
    fun padPredicts(key: String): Boolean = padButton(key) != null
    /** m155 (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default"): the game's own binding on an
     *  empty stick (WoW Defaults only), or null: one of ours wins, and the eight never have one */
    private fun gameOn(sl: PadMapModel.Slot?) = sl?.game?.takeIf { sticksShown() && sl.kind == PadMapModel.Kind.NONE && sl.stick != null }

    private fun iconOf(m: PadMapModel.Map, sl: PadMapModel.Slot?, p: Int) = when {
        gameOn(sl) != null -> gameOn(sl)!!.let { g -> bindIcon(g.key, g.icon) }        // m155
        sl == null || sl.kind == PadMapModel.Kind.NONE -> null
        sl.kind == PadMapModel.Kind.BIND -> bindIcon(sl.key, sl.icon)
        sl.kind == PadMapModel.Kind.FIXED -> UiKit.tex(FIXED_ART[(p - 5).coerceIn(0, 3)])
        else -> PadMapModel.commandOn(m, sl)?.let { cmdIcon(it) } ?: Icons.get(sl.icon)
    }

    /** #471: the rank badge of what [sl] holds as a SPELL (its own, no command / game binding over it); null for anything else */
    private fun slotRank(m: PadMapModel.Map, sl: PadMapModel.Slot?): SpellRanks.Badge? =
        if (sl == null || sl.kind != PadMapModel.Kind.SPELL || gameOn(sl) != null || PadMapModel.commandOn(m, sl) != null) null
        else SpellRanks.of(sl.id)
    /** #471: the badge of the spell [viewIcon] draws for [sl] in this view (a fight spell in the combat view, Otherwise out of it) */
    private fun viewRank(m: PadMapModel.Map, sl: PadMapModel.Slot?): SpellRanks.Badge? = when {
        view == "combat" -> when {
            sl?.kind == PadMapModel.Kind.COMBAT && sl.ov -> SpellRanks.of(sl.combat?.spellId)
            sl?.fight != null && PadMapModel.isFace(sl) -> SpellRanks.of(sl.fight.spellId)
            else -> null
        }
        sl?.kind == PadMapModel.Kind.COMBAT -> SpellRanks.of(sl.otherwise?.spellId)
        else -> slotRank(m, sl)
    }

    private fun nameOf(m: PadMapModel.Map, sl: PadMapModel.Slot?): String = when {
        gameOn(sl) != null -> gameOn(sl)!!.name                                          // m155: the game's own
        sl == null || sl.kind == PadMapModel.Kind.NONE -> "Empty"
        else -> PadMapModel.commandOn(m, sl)?.name ?: sl.name ?: "Set in the game"
    }

    /** spells only (the addon's onlySpells, PadTabCtl p43): the radial, and out of combat a combat button. Every In combat button has all
     *  five tabs (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button") */
    private fun onlySpells(m: PadMapModel.Map): Boolean = !holdChooser() && !swapChooser() &&
        ChooserTabs.spellsOnly(view, combatButton = slotOf(m, shown(), pos)?.kind == PadMapModel.Kind.COMBAT)
    /** p59 HOLD TO CAST: the chooser open now puts the button's HOLD spell (the add-on's `hold`) */
    private fun holdChooser(): Boolean = ctl?.takeIf { it.on }?.chooser?.hold == true     // (a finger's takeover keeps the add-on's chooser)
    /** p75 THE MELEE / RANGE SWAP: the chooser open now puts the button's SWAP (the add-on's `swap`: its In melee row, p76) */
    private fun swapChooser(): Boolean = ctl?.takeIf { it.on }?.chooser?.swap == true

    /** p11 the chooser's tabs (the user 2026-10-07: "in the controller menu, when assigning a spell, the spell menu needs some tabs. start on spells, then general (including professions), then extra"); a fight spell's chooser has no Extra */
    private fun chooserTabs(m: PadMapModel.Map) = ChooserTabs.keys(onlySpells(m), stick = stickHere(), mountsTab = mountsTab(), merged = merged())   // p52: a stick: all five  // p14; p34: the DS tab ("dstool"); p39: In combat too
    /** p34 (the user 2026-11-10: "add a 4th skill assignment category where we can add the DS toolbar buttons to any button slot"): DS
     *  Forever's own commands (keys "DS..."), the chooser's DS tab, out of Extra; each keeps its place in the padmap doc's list (the
     *  "extra" pad row counts by it) */
    private fun dsCommand(c: PadMapModel.Command) = c.key.startsWith("DS")
    /** p35 (the user 2026-11-10): the room bar's Left / Right / Open are in no picker (Home Bar opens it; the D-pad moves it) */
    private fun commandRows(m: PadMapModel.Map, ds: Boolean) =
        m.commands.mapIndexed { i, c -> Thing.Command(PadMapModel.dress(c), i + 1) }.filter { dsCommand(it.c) == ds && !it.c.key.startsWith("DSBAR") }
    /** p35 (the user: "the Home bar button should have the normal swirl Icon"): a command's picture; Home Bar wears the bar's own swirl */
    private fun cmdIcon(c: PadMapModel.Command?) = PadMapModel.kitArt(c?.key)?.let { UiKit.tex(it) } ?: c?.let { Icons.get(it.icon) }     // p35 / m170: the kit's

    /** PadTabCtl p67 (feat/wheel-game-windows; the owner, 2026-12-02: "Also mounds should be options in controller bindings"): the
     *  chooser's own Mounts tab (an older add-on: Mounts stays Extra's category) */
    private fun mountsTab(): Boolean = ctl?.mountsTab ?: true
    /** PadTabCtl p70 (the user, 2026-12-07: "maybe we should combine the general, professions and mounts into one tab similar to the
     *  other menu?", then "Yes, build it"): General holds General's spells, the professions and the mounts as folding sections (an older
     *  add-on: the three tabs) */
    private fun merged(): Boolean = ctl?.merged ?: true
    /** p70: an older tab word ("professions", "mounts") is General's section now */
    private fun mergedList(list: String) = if (merged() && (list == "professions" || list == "mounts")) "general" else list
    /** the character's mounts as the "extra" row counts them (after the commands and the bindings) */
    private fun mountRows(m: PadMapModel.Map): List<Thing> = (m.commands.size + m.binds.size).let { n0 -> m.mounts.mapIndexed { j, x -> Thing.Mount(x, n0 + j) } }
    /** the tabs that are not spells (a fight spell's chooser shows the spell tabs instead) */
    private fun wholeList(list: String) = list == "extra" || list == "macros" || list == "mounts"

    private fun rowsOf(list0: String, book: SpellsModel.Book?, m: PadMapModel.Map): List<Thing> {
        val list = mergedList(if (list0 == "dstool") "extra" else list0)    // p58: the DS tab is Extra's DS Forever category
        if (list == "general" && merged()) return generalSections(book, m)
        // p52 (PadMap m157): a stick lists what the eight list (p49's four-bindings list is gone)
        if (!wholeList(list) || onlySpells(m) || (list == "mounts" && !mountsTab())) {
            val which = if (wholeList(list)) "spells" else list
            // the combat view leaves out the spells already on the button (the same spell in and out of a fight only spends a macro)
            val skip = if (fight() && !holdChooser() && !swapChooser()) PadMapModel.onButton(slotOf(m, shown(), pos)) else emptySet()
            val spells = book?.let { b -> SpellsModel.tabSpells(b, which).filter { (it.spellId ?: it.actionId) !in skip }.map { Thing.Spell(it) } }
                ?: emptyList()
            // (m45 / p24: no "suggestion" row - the user: nothing is ever suggested; the add-on's chooser has none either, so rows line up)
            return spells
        }
        if (list == "macros") return m.macs.mapIndexed { i, x -> Thing.Macro(x, i) }      // p58 (PadMap m177): the player's macros
        // p67: the character's mounts, a tab of their own (the "extra" row still counts them after the commands and the bindings)
        if (list == "mounts") return mountRows(m)
        // p12 (the user's picks 2026-10-07: the ready-made commands, "Any Item from a bag (mount hearthstone etc)") / p58: under FOLDING
        // CATEGORIES (the AH's), each with entries: a header always, its entries while it is open (PadTabCtl CG.CATS, the same order)
        val by = HashMap<String, List<Thing>>()
        by["cmd"] = commandRows(m, false)                                    // m40: none while paused
        by["ds"] = commandRows(m, true)                                      // p34: DS Forever's own (the old 5th tab)
        // m34: the game's bindings (the router points the button's key at them); p53: the cast bar takes none (a key, not a cast)
        by["bind"] = if (castBar() || holdChooser() || swapChooser()) emptyList() else m.binds.mapIndexed { j, b -> Thing.Binding(b, m.commands.size + j) }   // p59: no hold
        val n0 = m.commands.size + m.binds.size
        if (!mountsTab()) by["mount"] = m.mounts.mapIndexed { j, x -> Thing.Mount(x, n0 + j) }     // p67: the Mounts tab has them
        by["item"] = m.items.mapIndexed { j, x -> Thing.Item(x, n0 + m.mounts.size + j) }
        val open = openCats()
        val out = ArrayList<Thing>()
        for (k in ChooserTabs.cats(mountsTab())) {
            val xs = by[k].orEmpty()
            if (xs.isEmpty()) continue
            out += Thing.Cat(k, k in open, xs.size)
            if (k in open) out += xs
        }
        return out
    }
    /** p70 GENERAL'S SECTIONS (PadTabCtl rows' "general"): General's spells, the professions, the mounts (none in a spells-only chooser),
     *  each under its header while it has any, its entries while it is open (all open until folded) - the add-on's order exactly, so
     *  the controller's row and the finger's agree */
    private fun generalSections(book: SpellsModel.Book?, m: PadMapModel.Map): List<Thing> {
        val skip = if (fight() && !holdChooser() && !swapChooser()) PadMapModel.onButton(slotOf(m, shown(), pos)) else emptySet()
        fun spells(which: String) = book?.let { b -> SpellsModel.tabSpells(b, which).filter { (it.spellId ?: it.actionId) !in skip }.map { Thing.Spell(it) } }
            ?: emptyList()
        val by = mapOf("gen" to spells("general"), "prof" to spells("professions"), "mount" to if (onlySpells(m)) emptyList() else mountRows(m))
        val shut = genShut()
        val out = ArrayList<Thing>()
        for (k in ChooserTabs.GCATS) {
            val xs = by[k].orEmpty()
            if (xs.isEmpty()) continue
            out += Thing.Cat(k, k !in shut, xs.size)
            if (k !in shut) out += xs
        }
        return out
    }
    /** p70: General's folded sections: a finger's fold for [ECHO_MS], else the add-on's (`gf`), else the finger's */
    private fun genShut(): Set<String> {
        if (SystemClock.uptimeMillis() < genFoldUntil) return genShutLocal
        return ctl?.takeIf { it.on }?.gf ?: genShutLocal
    }
    /** p70: a General section folded / opened by touch: shown at once, and the add-on's list follows (Book b103: page-4 codes 3-5) */
    private fun toggleGen(key: String) {
        val now = genShut()
        genShutLocal = if (key in now) now - key else now + key
        genFoldUntil = SystemClock.uptimeMillis() + ECHO_MS
        ChooserTabs.GCATS.indexOf(key).takeIf { it >= 0 }?.let { tap(PadMapModel.genFoldCells(it + 1)) }
        host.invalidate()
    }
    /** p58: Extra's open categories: a finger's fold for [ECHO_MS], else the add-on's (`xo`), else the finger's */
    private fun openCats(): Set<String> {
        if (SystemClock.uptimeMillis() < foldUntil) return openLocal
        return ctl?.takeIf { it.on }?.xo ?: openLocal
    }
    /** p58: a category opened / folded by touch: shown at once, and the add-on's list follows (padtab 39, 38 then 14 + k) */
    private fun toggleCat(key: String) {
        val now = openCats()
        openLocal = if (key in now) now - key else now + key
        foldUntil = SystemClock.uptimeMillis() + ECHO_MS
        ChooserTabs.cats(mountsTab()).indexOf(key).takeIf { it >= 0 }?.let { tap(PadMapModel.foldCells(it + 1)) }
        host.invalidate()
    }
    /** the row pinned under the list: "Clear combat spell" (combat view, a combat button), "Clear this button" (out of combat, filled) */
    private fun pinned(m: PadMapModel.Map): Thing? {
        if (view == "radial") return if (radId(pos) != 0) Thing.Clear else null            // p16: "Clear this slice"
        val sl = slotOf(m, shown(), pos)
        if (swapChooser()) return if (sl?.swapOf(true) != null) Thing.Unswap else null      // p75: the In melee spell's own Clear (In combat's)
        if (holdChooser()) return if (sl?.holdOf(fight()) != null) Thing.Unhold else null   // p59: the hold's own Clear (the tab's)
        return if (fight()) when {
            sl?.kind == PadMapModel.Kind.COMBAT -> Thing.Uncombat
            PadMapModel.isFace(sl) && sl!!.fight != null -> Thing.Unface
            else -> null
        }
        else if (replacesHere(m) != null) Thing.Clear else null
    }

    private fun idOf(t: Thing): String = when (t) {
        is Thing.Spell -> (t.e.spellId ?: t.e.actionId).toString()
        is Thing.Command -> t.c.key
        is Thing.Mount -> "m:" + t.x.id
        is Thing.Item -> "i:" + t.x.id
        is Thing.Header -> "h:" + t.text
        is Thing.Cat -> "h:" + t.key
        is Thing.Macro -> "mc:" + t.x.name
        is Thing.Binding -> t.b.key
        Thing.Clear -> "clear"
        Thing.Uncombat -> "uncombat"
        Thing.Unface -> "uncface"
        Thing.Unhold -> "unhold"
        Thing.Unswap -> "unswap"
    }

    private fun thingName(t: Thing): String = when (t) {
        is Thing.Spell -> t.e.name
        is Thing.Command -> t.c.name
        is Thing.Mount -> t.x.name
        is Thing.Item -> t.x.name
        is Thing.Header -> t.text
        is Thing.Cat -> ChooserTabs.catWord(t.key)
        is Thing.Macro -> t.x.name
        is Thing.Binding -> t.b.name
        Thing.Clear -> "Clear"
        Thing.Uncombat, Thing.Unface -> "Clear combat spell"
        Thing.Unhold -> if (dtHere()) UNHOLD_DT else "Clear hold spell"
        Thing.Unswap -> UNSWAP_NEAR
    }

    /** the thing a CONTROLLER box is about, found in the app's own lists */
    private fun thingOf(b: PadMapModel.Box, book: SpellsModel.Book?, m: PadMapModel.Map): Thing? = when (b.thing) {
        "clear" -> Thing.Clear
        "uncombat" -> Thing.Uncombat
        "uncface" -> Thing.Unface
        "unhold" -> Thing.Unhold
        "unswap" -> Thing.Unswap
        "combat", "otherwise", "cface" -> book?.let { bk -> SpellsModel.tabSpells(bk).firstOrNull { idOf(Thing.Spell(it)) == b.what } }?.let { Thing.Spell(it) }
        "command" -> m.commands.indexOfFirst { it.key == b.what }.takeIf { it >= 0 }?.let { Thing.Command(PadMapModel.dress(m.commands[it]), it + 1) }
        "mount", "item", "bind" -> (extraAll(book, m) + mountRows(m)).firstOrNull { idOf(it) == b.what }
        "macro" -> m.macs.indexOfFirst { it.name == b.what }.takeIf { it >= 0 }?.let { Thing.Macro(m.macs[it], it) }      // p58
        "spell", "rspell" -> book?.let { bk -> SpellsModel.tabSpells(bk).firstOrNull { idOf(Thing.Spell(it)) == b.what } }?.let { Thing.Spell(it) }
        else -> null
    }

    /** p58: every Extra entry, its categories all open (a controller box names one that may sit in a folded category) */
    private fun extraAll(book: SpellsModel.Book?, m: PadMapModel.Map): List<Thing> {
        val keep = openLocal; val until = foldUntil
        openLocal = ChooserTabs.LEGACY_CATS.toSet(); foldUntil = Long.MAX_VALUE
        try { return rowsOf("extra", book, m) } finally { openLocal = keep; foldUntil = until }
    }

    // ---------------------------------------------------------------- geometry (SPEC 3-6)

    /** p9: the set row is ZL / ZR / ZL + ZR (sets 2-4; [i] 0-2), their glyphs, no "None" (PadDiamonds: shared with Party mode's tab) */
    private fun setRect(i: Int) = PadDiamonds.rect(PadDiamonds.setRect(i))
    private fun square(p: Int) = if (castBar()) cbTile(p) else PadDiamonds.rect(PadDiamonds.square(p, swap()))   // p53: the bar's tiles
    /** p56: the controller's place [p] in its own (local, unscaled) frame, the cursor on the bar or not */
    private fun ctlSquare(p: Int) = PadDiamonds.rect(PadDiamonds.square(p, swap()))
    private fun actRect(w: Float, h: Float) = RectF(SPLIT + 40f, h - 141f, w - 56f, h - 30f)
    /** p9: the second button, over the first: X = Move (or, carrying, B = Cancel) */
    private fun moveRect(w: Float, h: Float) = RectF(SPLIT + 40f, h - 252f, w - 56f, h - 160f)
    private fun chooserBox(w: Float, h: Float) = RectF(SPLIT + 10f, 166f, w - 16f, h - 12f)
    /** p16 the radial's page plates (where the switches / set plates stand) and its wheel under them, as large as the page allows (UI Art: 540) */
    /** p40: the radials' plates (up to 6 + New) where the set plates are */
    private fun plateRect(i: Int) = RectF(40f + i * 98f, 192f, 40f + i * 98f + 88f, 272f)
    private fun wheelD(h: Float) = minOf(540f, h - 300f - 24f)
    private fun wheelCy(h: Float) = 296f + wheelD(h) / 2f
    /** where slice [p] (1-8) stands on the wheel: a button-sized square on its picture (the carried spell rides it) */
    private fun sliceRect(p: Int, h: Float): RectF {
        val d = wheelD(h); val r = 161.5f * d / 540f; val half = 40f * d / 540f
        val a = Math.toRadians(RadialModel.evenCenter(p - 1, radShown()))
        val x = WHEEL_CX + r * kotlin.math.sin(a).toFloat(); val y = wheelCy(h) - r * kotlin.math.cos(a).toFloat()
        return RectF(x - half, y - half, x + half, y + half)
    }
    private fun dialogRect(w: Float) = RectF((w - 1040f) / 2f, 250f, (w + 1040f) / 2f, 640f)
    private fun yesRect(w: Float, r: RectF, single: Boolean) =
        if (single) RectF(w / 2f - 190f, r.bottom - 161f, w / 2f + 190f, r.bottom - 50f)
        else RectF(w / 2f - 14f - 380f, r.bottom - 161f, w / 2f - 14f, r.bottom - 50f)
    private fun noRect(w: Float, r: RectF) = RectF(w / 2f + 14f, r.bottom - 161f, w / 2f + 14f + 380f, r.bottom - 50f)
    private fun listTop(box: RectF) = box.top + TABS_TOP + 98f
    private fun clearTop(box: RectF) = box.bottom - 196f
    private fun listBottom(box: RectF, withClear: Boolean) = if (withClear) clearTop(box) - 8f else box.bottom - 112f

    // ---------------------------------------------------------------- drawing

    fun draw(c: Canvas, w: Float, h: Float, book: SpellsModel.Book?) {
        val m = map
        if (m == null) {
            val p = UiKit.inkPaint(28f).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t("Waiting for the game's buttons"), SPLIT / 2f, 520f, p)
            return
        }
        if (view == "radial") { drawRadial(c, m, w, h, book); return }
        lastBook = book ?: lastBook
        if (top() == "party") { drawBar(c); if (castBar()) drawBarRight(c, w, h, book); return }   // p56: the host draws Party mode's controller
        // p56: BOTH devices on the page - the controller (its section, then its picture at 0.8), then the situation's bar
        // feat/ctl-sheet-front (the user on test 1637, 2026-12-10: "the button settings menu is too cramped, let's have it sit in front of
        // the main controller buttons area since. Thats dead while in this menu anyways"): a skill's page open takes the left page too
        if (!sheetOpenHere(m)) {
            SituationPage.section(c, "Controller", SituationPage.Icon.PAD, SituationPage.CTL_HEAD_Y, x1 = if (m.pages > 1) PAGE_CX - PAGE_DX - 34f else SituationPage.RULE_X1,
                lit = !castBar())
            drawPaging(c, m.pages.coerceIn(1, 3))
            drawController(c, m, book)
            formNote?.let {
                val p = UiKit.inkPaint(20f).apply { color = Theme.parchmentInkDim; textAlign = Paint.Align.CENTER }
                c.drawText(it, SPLIT / 2f, FORM_NOTE_Y, p)
            }
            drawBar(c)
        }
        if (castBar()) { drawBarRight(c, w, h, book); return }
        val s = shown()
        drawRight(c, m, s, w, h)
        chooserList()?.let { drawChooser(c, m, book, s, it, w, h) }
        drawBox(c, m, book, s, w)
    }

    /** p56: the right page of a bar view (the slot under the cursor, or the lock / Turn on), its chooser and its boxes */
    fun drawBarRight(c: Canvas, w: Float, h: Float, book: SpellsModel.Book?) {
        val m = map ?: return
        lastBook = book ?: lastBook
        if (cbLocked()) drawCbLockedRight(c, w, h) else drawRight(c, m, 1, w, h)
        chooserList()?.let { drawChooser(c, m, book, 1, it, w, h) }
        drawBox(c, m, book, 1, w)
    }

    /** p56: the controller's picture at 0.8 (the normal layers' own geometry, one transform) */
    private fun drawController(c: Canvas, m: PadMapModel.Map, book: SpellsModel.Book?) {
        val s = shown()
        val k = ctl?.takeIf { it.on }
        val open = chooserList() != null || tBox != null || ctlBox() != null
        val onBar = castBar()
        drawingCtl = true
        c.save(); SituationPage.ctl(c)                                      // p56: local -> screen (0.8)
        // p9: ZL / ZR / ZL + ZR, the trigger glyphs on the game's buttons (no words); the lit one is the set on show
        val trig = SpellsModel.combo(SpellsModel.PadSlot(0, 4, 4, 1), style()).triggers
        for (i in 0..2) {
            val r = setRect(i)
            UiKit.choice(c, r, "", i + 2 == s)
            val g = when (i) { 0 -> listOf(trig[0]); 1 -> listOf(trig[1]); else -> trig }
            if (g.size == 1) UiKit.pad(c, g[0], r.centerX(), r.centerY(), 56f)
            else { UiKit.pad(c, g[0], r.centerX() - 32f, r.centerY(), 52f); UiKit.pad(c, g[1], r.centerX() + 32f, r.centerY(), 52f) }
        }
        drawForms(c, m, book)
        val carry = carryNow()
        val places = if (sticksShown()) (1..8) + PadMapModel.STICKS else (1..8).toList()       // m150: L3 / R3 on WoW Defaults
        for (p in places) drawButton(c, m, s, p)
        // the glyphs over ALL the buttons: drawn with its own button, the bottom face button's was half hidden by the next one's frame
        // (it read as a lowercase "b"; UI Art 2026-10-01)
        for (p in places) ctlSquare(p).let { r ->                           // m155: the sticks' glyph to their size
            val k = r.width() / 80f
            UiKit.pad(c, glyph(p), r.centerX() + 36f * k, r.centerY() - 36f * k, 40f * k)
        }
        // m190 HOLD TO CAST: a button with a hold spell wears it as a small round badge at its top left (the study's room mockup)
        if (!onBar && cv() != "party" && cv() != "radial" && m.holdOn == true) for (p in 1..8) if (p != 7) PadMapModel.slot(m, s, p)?.holdOf(cv() == "combat")?.let { hr ->
            val r = ctlSquare(p); val k = r.width() / 80f
            HoldArt.badge(c, r.left + 12f * k, r.top + 12f * k, 15f * k, Icons.get(hr.icon), -1f, lit = false)
        }
        // p75 THE MELEE / RANGE SWAP: a button with an In melee spell wears it as a small round badge at its bottom left, inside a dashed
        // reach ring (p76: the In combat tab's, in combat only)
        if (!onBar && cv() == "combat" && m.swapOn) for (p in 1..8) if (p != 7) PadMapModel.slot(m, s, p)?.swapOf(true)?.let { xr ->
            val r = ctlSquare(p); val k = r.width() / 80f
            swapBadge(c, r.left + 12f * k, r.bottom - 12f * k, 15f * k, Icons.get(xr.icon))
        }
        // m232: B bound on the In combat tab: its hold is Back - the red Home swirl on its badge (the user on test 1634)
        if (!onBar && cv() == "combat" && s == 1) PadMapModel.slot(m, 1, 7)?.takeIf { PadMapModel.fightRef(it) != null }?.let {
            val r = ctlSquare(7); val k = r.width() / 80f
            HoldArt.badge(c, r.left + 12f * k, r.top + 12f * k, 15f * k, HoldArt.bBackIcon(), -1f, lit = false)
        }
        // p9 CARRYING: the place it left, a faint ghost; what is under the cursor shows the game's swap mark when it is taken
        if (carry != null && carry.set == s && !onBar) {
            val r = square(carry.pos)
            c.drawRoundRect(RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f), 6f, 6f, PGHOST)
        }
        if (carry != null && !onBar && !(carry.set == s && carry.pos == pos)) {
            val under = PadMapModel.slot(m, s, pos)
            if (under != null && under.kind != PadMapModel.Kind.NONE && under.kind != PadMapModel.Kind.FIXED) swapMark(c, square(pos))
        }
        // ONE cursor: on the set buttons, or on the chosen button (the controller's or a finger's); the tabs and the switches are the room's
        // (p56: none here while it is on the bar)
        val quiet = SystemClock.uptimeMillis() >= pickUntil
        if (cursorOnTabs() && !open) {}
        else if (onBar) {}
        else if (k != null && k.focus == "sets" && !open && quiet) UiKit.focus(c, setRect((k.scur - 2).coerceIn(0, 2)), onPaper = true)
        else if (k != null && (k.focus == "tabs" || k.focus == "switches" || k.focus == "subtabs") && !open && quiet) {}
        else if (chooserList() != null) {}                                  // the edited button wears its checked mark (drawButton)
        else UiKit.slotFocus(c, square(pos))
        // the carried picture rides the cursor
        if (carry != null && !onBar) UiKit.carried(c, carryIcon(m, carry), square(pos))
        if (!onBar) drawFly(c)
        c.restore()
        drawingCtl = false
    }
    /** p56: the controller's picture is being drawn (its toolbar places show while the cursor is on the bar too) */
    private var drawingCtl = false

    /** p55 / p56: the right page of a bar that takes nothing: the bar's picture and its state (Mock C4) - "Show tap-to-cast: Off" (Show in
     *  combat off), "Bar in Party mode: Off", or "Tap-to-cast bar: Off" with the ONE "Turn on" (the bar Off in Settings, D2) */
    private fun drawCbLockedRight(c: Canvas, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        UiKit.spell(c, null, x0 + 36f, top + 16f, 96f, UiKit.Spell.KNOWN)
        Icons2.draw(c, SituationPage.Icon.TAP, x0 + 84f, top + 64f, 80f)
        val title = when { cbOff() -> "Tap-to-cast bar"; cbParty() -> "Bar in Party mode"; else -> "Show tap-to-cast" }
        val pn = UiKit.inkPaint(40f, heading = true)
        val nameLeft = x0 + 158f
        while (pn.textSize > 24f && pn.measureText(Tr.t(title)) > x1 - nameLeft) pn.textSize -= 1f
        c.drawText(Tr.t(title), nameLeft, top + 30f - pn.ascent() - 4f, pn)
        val dim = UiKit.inkPaint(26f).apply { color = Theme.parchmentInkDim }
        c.drawText(Tr.t("Off"), nameLeft + 2f, top + 30f + pn.textSize + 30f, dim)
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 204f, x1, top + 215f), PBMP) }
        if (cbOff()) UiKit.button(c, actRect(w, h), "Turn on", glyph(8), if (isDown(DOWN_TURNON)) UiKit.Button.DOWN else UiKit.Button.UP)
        flash?.takeIf { SystemClock.uptimeMillis() < flashUntil && it != HIDDEN_LINE && it != PARTY_OFF_LINE && it != "Bar is off" }?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), (x0 + x1) / 2f, top + 270f, pw)
        }
    }

    // ---------------------------------------------------------------- p16 the spell radial's tab

    /** the spell on slice [p] (1-8) of the radial's page on show, 0 = empty: a touch's choice at once, else the addon's `rad` */
    private fun radId(p: Int): Int {
        radWant?.takeIf { SystemClock.uptimeMillis() < radWantUntil && it.first == rpage }?.let { (_, wp, wid) ->
            if (wp == p) return wid
            if (wid != 0 && ctl?.rad?.getOrNull(p - 1) == wid) return 0                      // one place per spell: it left this slice
        }
        return ctl?.takeIf { it.view == "radial" && it.rpage == rpage }?.rad?.getOrNull(p - 1) ?: 0
    }

    private var radBook: SpellsModel.Book? = null
    private var radIndex: Map<Int, SpellsModel.Entry> = emptyMap()
    /** a spell of the book by its id (a lower rank the picker showed too), for a slice's name and picture */
    private fun radEntry(book: SpellsModel.Book?, id: Int): SpellsModel.Entry? {
        if (book == null || id == 0) return null
        if (book !== radBook) {
            val all = SpellsModel.tabSpells(book)
            radIndex = (all + all.flatMap { SpellsModel.ranksOf(book, it) }).associateBy { it.spellId ?: it.actionId }
            radBook = book
        }
        return radIndex[id]
    }
    private fun radIcon(book: SpellsModel.Book?, id: Int) = radEntry(book, id)?.let { Icons.get(it.icon) }
    private fun radName(book: SpellsModel.Book?, id: Int) = radEntry(book, id)?.name ?: if (id == 0) "Empty" else "A spell not in the book now"
    private fun sliceWord(p: Int, pg: Int) = "Place $p"

    // ---------------------------------------------------------------- p40 SEVERAL SPELL RADIALS (Radial.lua q2; the user's picks 2026-11-08)
    // The plates = the character's radials (each its own picture) + New; the wheel = the shown radial's spells, evenly spread, + a "+"
    // while it has fewer than 8; the right page = its SETTINGS (Name / Icon / Opening / Delete) while the cursor is off the wheel, the
    // place's spell while on it. Name and Icon open the app's own keyboard and icon grid over the page (the controller's presses come as
    // the add-on's events while its box is open); Opening flips RadialMeta's Hold / Tap; Delete asks once more ("Tap again").

    /** the radials that exist (the add-on's slots), the radial on show */
    private fun rSlots(): List<Int> = ctl?.takeIf { it.view == "radial" }?.rslots ?: emptyList()
    /** its spells now: a touch's choice at once, else the add-on's (no gaps) */
    private fun radIds(): List<Int> {
        val out = (ctl?.takeIf { it.view == "radial" && it.rpage == rpage }?.rad ?: emptyList()).toMutableList()
        radWant?.takeIf { SystemClock.uptimeMillis() < radWantUntil && it.first == rpage }?.let { (_, wp, wid) ->
            if (wid == 0) { if (wp in 1..out.size) out.removeAt(wp - 1) }
            else { out.remove(wid); if (wp - 1 in 0..out.size) out.add(minOf(wp - 1, out.size), wid) else out += wid }
        }
        return out.take(8)
    }
    /** the wheel's places: the spells + the "+" while there is room */
    private fun radShown(): Int = radIds().size.let { n -> n + if (n < 8) 1 else 0 }
    /** a radial's picture: its own icon, else its first spell's, else the spell radial command's */
    private fun radialPicture(book: SpellsModel.Book?, slot: Int): Bitmap? {
        RadialMeta.icon(slot).takeIf { it > 0 }?.let { return Icons.get(it) }
        if (slot == rpage) radIds().firstOrNull()?.let { id -> radIcon(book, id)?.let { return it } }
        RadialMeta.pick(slot)?.icon?.takeIf { it > 0 }?.let { i -> Icons.get(i)?.let { return it } }      // q9: its shown spell, not the book
        return Icons.get(RADIAL_ICON)
    }
    /** the plates' entries: each radial's slot, then 0 = New while fewer than 6 */
    private fun plates(): List<Int> = rSlots().let { if (it.size < 6) it + 0 else it }
    private fun plateAt(x: Float, y: Float): Int = plates().indices.firstOrNull { plateRect(it).contains(x, y) } ?: -1

    /** the right page shows the radial's settings (the cursor off the wheel), not the place's spell */
    private var radRight = "settings"
    private fun settingsShown(): Boolean = view == "radial" && carryNow() == null && radRight == "settings"

    /** UI Art's MOCK_radial_editor: the radials' plates, the wheel itself (the cursor's place lit), the settings / the place on the right */
    private fun drawRadial(c: Canvas, m: PadMapModel.Map, w: Float, h: Float, book: SpellsModel.Book?) {
        val k = ctl?.takeIf { it.on }
        val open = chooserList() != null || tBox != null || ctlBox() != null
        val pl = plates()
        for ((i, slot) in pl.withIndex()) {
            val r = plateRect(i)
            val shownHere = slot == rpage && slot != 0
            UiKit.button(c, r, "", if (shownHere) UiKit.Button.UP else UiKit.Button.DOWN)
            if (slot == 0) {
                val pp = UiKit.bodyPaint(56f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
                c.drawText("+", r.centerX(), r.centerY() - (pp.ascent() + pp.descent()) / 2f, pp)
            } else radialPicture(book, slot)?.let { b ->
                val s2 = 52f
                c.drawBitmap(b, null, RectF(r.centerX() - s2 / 2f, r.centerY() - s2 / 2f, r.centerX() + s2 / 2f, r.centerY() + s2 / 2f), PBMP)
            }
            // the radial on show: a gold bar under its plate
            if (shownHere) { pShownBar.color = Theme.gold; c.drawRoundRect(RectF(r.left + 10f, r.bottom + 6f, r.right - 10f, r.bottom + 12f), 3f, 3f, pShownBar) }
        }
        val carry = carryNow()
        val onPlates = k != null && k.focus == "rpages" && !open
        val offWheel = onPlates || (k != null && (k.focus == "tabs" || k.focus == "switches" || k.focus == "rset") && !open)
        if (rpage != 0) {
            val ids = radIds()
            val n = radShown()
            val items = (1..n).map { p ->
                val id = ids.getOrNull(p - 1) ?: 0
                // the carried place rides the cursor: its own place shows empty
                if (id == 0 || (carry != null && carry.page == rpage && carry.pos == p)) null else UiKit.RadialItem(radIcon(book, id), radName(book, id), -1,
                    rank = SpellRanks.of(id))
            }
            UiKit.radialPreview(c, WHEEL_CX, wheelCy(h), wheelD(h), items, if (offWheel) -1 else pos - 1, even = n,
                plusSlot = if (ids.size < 8) ids.size else -1)
        } else {
            val pp = UiKit.inkPaint(28f).apply { textAlign = Paint.Align.CENTER; color = Theme.parchmentInkDim }
            c.drawText(Tr.t("No spell radials: make one with +"), WHEEL_CX, wheelCy(h), pp)
        }
        if (onPlates) UiKit.focus(c, plateRect((k?.rplate ?: 1) - 1), onPaper = true)
        if (carry != null && !offWheel) UiKit.carried(c, radIcon(book, radCarryId), sliceRect(pos, h))
        when {
            carry != null -> drawRadialMove(c, m, carry, w, h, book)
            settingsShown() -> drawRadialSettings(c, m, w, h, book)
            else -> drawRadialRight(c, m, w, h, book)
        }
        chooserList()?.let { drawChooser(c, m, book, 1, it, w, h) }
        drawBox(c, m, book, 1, w)
        drawEditor(c, w, h, book)
    }

    private val pShownBar = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun settingRect(i: Int, w: Float) = RectF(SPLIT + 40f, 330f + (i - 1) * 96f, w - 56f, 330f + (i - 1) * 96f + 80f)

    /** the right page off the wheel: the radial's picture and name, then Name / Icon / Opening / Delete (the cursor on the add-on's row) */
    private fun drawRadialSettings(c: Canvas, m: PadMapModel.Map, w: Float, h: Float, book: SpellsModel.Book?) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val k = ctl?.takeIf { it.on }
        val onNew = k != null && k.focus == "rpages" && plates().getOrNull(k.rplate - 1) == 0
        if (rpage == 0 || onNew) {
            val pn = UiKit.inkPaint(40f, heading = true)
            c.drawText(Tr.t("New radial"), x0 + 8f, top + 30f - pn.ascent() - 4f, pn)
            // terse page text (the user's rule): the title only; how it works is in the spec
            return
        }
        UiKit.spell(c, radialPicture(book, rpage), x0 + 8f, top + 4f, 96f, UiKit.Spell.KNOWN)
        val name = RadialMeta.name(rpage)
        val pn = UiKit.inkPaint(40f, heading = true)
        while (pn.textSize > 28f && pn.measureText(name) > x1 - x0 - 140f) pn.textSize -= 1f
        c.drawText(Tr.t(TextUtils.ellipsize(name, TextPaint(pn), x1 - x0 - 140f, TextUtils.TruncateAt.END).toString()), x0 + 130f, top + 30f - pn.ascent() - 4f, pn)
        val dim = UiKit.inkPaint(26f).apply { color = Theme.parchmentInkDim }
        val n = radIds().size
        c.drawText(Tr.t(if (n == 1) "1 spell" else "$n spells"), x0 + 132f, top + 30f + pn.textSize + 34f, dim)
        val rows = listOf("Name" to name, "Icon" to "", "Opening" to (if (RadialMeta.tap(rpage)) "Tap" else "Hold"), "Delete" to "")
        val cur = if (k != null && k.focus == "rset") k.rrow else -1
        val delAsk = (k?.rdel == true) || SystemClock.uptimeMillis() < delAskUntil
        for ((i, row) in rows.withIndex()) {
            val r = settingRect(i + 1, w)
            // the button's own words: the setting, and its value after a colon (the icon row shows the picture at its right end)
            val label = when {
                i == 3 && delAsk -> "Tap again"
                i == 0 -> "${Tr.t("Name")}: ${TextUtils.ellipsize(row.second, TextPaint(UiKit.bodyPaint(28f)), r.width() * 0.6f, TextUtils.TruncateAt.END)}"
                i == 2 -> "${Tr.t("Opening")}: ${Tr.t(row.second)}"
                else -> row.first
            }
            UiKit.button(c, r, label, if (isDown(DOWN_RSET + i + 1)) UiKit.Button.DOWN else UiKit.Button.UP, textSize = 30f)
            if (i == 1) radialPicture(book, rpage)?.let { b -> c.drawBitmap(b, null, RectF(r.right - 84f, r.top + 12f, r.right - 28f, r.bottom - 12f), PBMP) }
            if (i + 1 == cur) UiKit.focus(c, r, onPaper = true)
        }
        flash?.takeIf { SystemClock.uptimeMillis() < flashUntil }?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), (x0 + x1) / 2f, settingRect(4, w).bottom + 44f, pw)
        }
        drawHelp(c, "\"$name\" is its own button: put it on your bars (Out of combat: Change, Extra).", x0, x1, settingRect(4, w).bottom + 70f)
    }

    private fun drawHelp(c: Canvas, help: String, x0: Float, x1: Float, y: Float) {
        val pd = TextPaint(UiKit.inkPaint(24f))
        val sp = Tr.span(help)
        val lay = StaticLayout.Builder.obtain(sp, 0, sp.length, pd, (x1 - x0 - 16f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setMaxLines(4).build()
        c.save(); c.translate(x0 + 8f, y); lay.draw(c); c.restore()
    }

    /** a settings row tapped (the right page off the wheel): Name / Icon open the editors, Opening flips, Delete asks once more */
    private fun radialSettingsTap(x: Float, y: Float, w: Float, m: PadMapModel.Map): Boolean {
        if (rpage == 0) return false
        val i = (1..4).firstOrNull { settingRect(it, w).contains(x, y) } ?: return false
        when (i) {
            1 -> openName(rpage, byTouch = true)
            2 -> openIcon(rpage, byTouch = true)
            3 -> { RadialMeta.setTap(rpage, !RadialMeta.tap(rpage)); say(if (RadialMeta.tap(rpage)) "Tap" else "Hold") }
            4 -> when {
                m.combat -> say(COMBAT)
                SystemClock.uptimeMillis() < delAskUntil -> { delAskUntil = 0L; RadialMeta.forget(rpage); radialOp(10) }
                else -> { delAskUntil = SystemClock.uptimeMillis() + DEL_ASK_MS; host.postDelayed({ host.invalidate() }, DEL_ASK_MS + 50) }
            }
        }
        press.finger(null)
        host.invalidate()
        return true
    }
    private var delAskUntil = 0L

    /** a radial op by touch (PadTabCtl p49 / Book b53): the one-shot pick (padtab 39) and code [RADIAL_CODE] + op, in one touch */
    private fun radialOp(op: Int) = tap(listOf(PadMapModel.ROW_PADTAB to RADIAL_PREFIX, PadMapModel.ROW_PADTAB to RADIAL_CODE + op))

    /** the add-on's events (numbered: each acted on once) and the radials that still exist (their settings kept, the rest forgotten) */
    private var lastRevn = -1
    private fun radialEvents(c: PadMapModel.Ctl, was: PadMapModel.Ctl?) {
        if (c.rslots.isNotEmpty() || c.note == "rdeleted") RadialMeta.keepOnly(c.rslots)
        // the right page follows the add-on's cursor: on the wheel = the place, off it = the settings
        if (c.on && (was == null || was.focus != c.focus || was.view != "radial")) radRight = if (c.focus == "buttons") "slice" else "settings"
        if (lastRevn < 0) { lastRevn = c.revn; return }                       // the first word: an old event is not acted on
        if (c.revn == lastRevn) {
            // the add-on's box went (its leave, a reset) while ours shows: ours goes too, nothing saved
            if (c.rbox == null && editorOpen() && SystemClock.uptimeMillis() > edOpenedAt + ECHO_MS) closeEditor(false, tell = false)
            return
        }
        lastRevn = c.revn
        val ev = c.rev ?: return
        when {
            ev == "name" -> openName(c.rpage, byTouch = false)
            ev == "icon" -> openIcon(c.rpage, byTouch = false)
            ev == "mode" -> if (c.rpage != 0) {
                RadialMeta.setTap(c.rpage, !RadialMeta.tap(c.rpage))
                say(if (RadialMeta.tap(c.rpage)) "Tap" else "Hold")
            }
            ev.startsWith("key:") -> editorKey(ev.removePrefix("key:"))
        }
    }

    // ---------------------------------------------------------------- the Name keyboard and the Icon grid (over the whole page)
    private var edName = 0
    private var edText = ""
    private var edIcon = 0
    private var edOpenedAt = 0L
    private var icList: IntArray = IntArray(0)
    private var icCur = 0
    private var icTop = 0
    private fun editorOpen() = edName != 0 || edIcon != 0
    private val kb by lazy {
        // VOICE on the name too (the user's pick 2026-11-16, "radial names"): X here (A types the keys) speaks the name, which replaces
        // the old one; B on the voice page comes back to these keys
        ChatKeyboard(host.context, swap = false, voice = true).apply {
            sendWord = "Save"
            text = { edText }
            onText = { t -> edText = t.take(RadialMeta.NAME_MAX); host.invalidate() }
            onSend = { closeEditor(true) }
            onClose = { closeEditor(false) }
            voiceAppend = false
            voiceMax = RadialMeta.NAME_MAX
            onVoice = { host.invalidate() }
            learn = false                                   // feat/text-input: a radial's name is not the player's chat words
        }
    }
    /** where the name box's X / microphone was drawn (a finger on it = X) */
    private var edMic: RectF? = null

    private fun openName(slot: Int, byTouch: Boolean) {
        if (slot == 0) return
        edIcon = 0; edName = slot; edText = RadialMeta.get(slot).name ?: ""
        edOpenedAt = SystemClock.uptimeMillis()
        kb.open()
        if (byTouch) radialOp(11)
        host.invalidate()
    }

    private fun openIcon(slot: Int, byTouch: Boolean) {
        if (slot == 0) return
        edName = 0; edIcon = slot
        edOpenedAt = SystemClock.uptimeMillis()
        val first = LinkedHashSet<Int>()
        RadialMeta.icon(slot).takeIf { it > 0 }?.let { first += it }
        val book = lastBook
        for (id in radIds()) radEntry(book, id)?.icon?.takeIf { it > 0 }?.let { first += it }
        book?.let { b -> for (e in SpellsModel.tabSpells(b)) e.icon.takeIf { it > 0 }?.let { first += it } }
        val all = Icons.allIds()
        icList = (first.toList() + all.filter { it !in first }).toIntArray()
        icCur = 0; icTop = 0
        if (byTouch) radialOp(12)
        host.invalidate()
    }

    /** the editor closes: [save] = the typed name / nothing more for the icon (a pick saves itself); the add-on's box is told it is done */
    private fun closeEditor(save: Boolean, tell: Boolean = true) {
        if (edName != 0) kb.stopVoice()                    // words not accepted never go into the name
        if (edName != 0 && save) RadialMeta.setName(edName, edText)
        val was = editorOpen()
        edName = 0; edIcon = 0
        if (was && tell) radialOp(13)
        host.invalidate()
    }

    // the grid's geometry over a page w x h
    private fun icCols(w: Float) = ((w - 80f) / IC_STEP).toInt().coerceAtLeast(1)
    private fun icRows(h: Float) = ((h - IC_TOP - 30f) / IC_STEP).toInt().coerceAtLeast(1)
    private fun icX0(w: Float) = (w - icCols(w) * IC_STEP + (IC_STEP - IC_CELL)) / 2f
    private fun icRect(i: Int, w: Float): RectF {
        val cols = icCols(w)
        val r = i / cols - icTop; val col = i % cols
        val x = icX0(w) + col * IC_STEP; val y = IC_TOP + r * IC_STEP
        return RectF(x, y, x + IC_CELL, y + IC_CELL)
    }
    private var lastW = 1240f
    private var lastH = 1080f
    private var lastBook: SpellsModel.Book? = null
    private fun icShow(w: Float, h: Float) {
        val cols = icCols(w); val rows = icRows(h)
        val r = icCur / cols
        if (r < icTop) icTop = r
        if (r >= icTop + rows) icTop = r - rows + 1
        val maxTop = ((icList.size + cols - 1) / cols - rows).coerceAtLeast(0)
        icTop = icTop.coerceIn(0, maxTop)
    }
    private fun icPick(i: Int) {
        val id = icList.getOrNull(i) ?: return
        RadialMeta.setIcon(edIcon, id)
        closeEditor(true)
    }

    /** one controller press while an editor shows (the add-on's event): the keyboard's, or the grid's (D-pad / A pick / B back / X Y page) */
    private fun editorKey(key: String) {
        if (edName != 0) {
            kb.press(key)
            host.invalidate(); host.postDelayed({ host.invalidate() }, 420)
            return
        }
        if (edIcon == 0) return
        val cols = icCols(lastW); val rows = icRows(lastH)
        val n = icList.size
        when (key) {
            "PADDLEFT" -> icCur = (icCur - 1).coerceAtLeast(0)
            "PADDRIGHT" -> icCur = (icCur + 1).coerceAtMost(n - 1)
            "PADDUP" -> icCur = (icCur - cols).coerceAtLeast(icCur % cols)
            "PADDDOWN" -> icCur = (icCur + cols).coerceAtMost(n - 1)
            "PAD4" -> icCur = (icCur - cols * rows).coerceAtLeast(0)
            "PAD3" -> icCur = (icCur + cols * rows).coerceAtMost(n - 1)
            "PAD1" -> { icPick(icCur); return }
            "PAD2" -> { closeEditor(false); return }
        }
        icShow(lastW, lastH)
        host.invalidate()
    }

    private val pDim = Paint().apply { color = Color.argb(236, 12, 10, 8) }
    private fun drawEditor(c: Canvas, w: Float, h: Float, book: SpellsModel.Book?) {
        lastW = w; lastH = h; lastBook = book
        if (!editorOpen()) return
        c.drawRect(0f, 0f, w, h, pDim)
        val title = UiKit.bodyPaint(36f, Theme.gold)
        val hint = UiKit.bodyPaint(24f, Theme.dim)
        if (edName != 0) {
            c.drawText(Tr.t("Name this radial"), 48f, 92f, title)
            val box = RectF(48f, 130f, w - 48f, 230f)
            UiKit.menu(c, box, solid = true)
            val pt = UiKit.bodyPaint(40f, Color.WHITE)
            val tx = box.left + 28f; val ty = box.centerY() - (pt.ascent() + pt.descent()) / 2f
            if (edText.isEmpty()) {
                pt.alpha = 110
                c.drawText(RadialMeta.defaultName(edName), tx, ty, pt)
                if ((SystemClock.uptimeMillis() / 500) % 2 == 0L) { pt.alpha = 255; c.drawRect(tx, ty + pt.ascent(), tx + 3f, ty + pt.descent(), pt) }
            } else {
                // feat/text-input: the words around the caret; a finger on the box places it (and follows a drag)
                kb.drawField(c, "name", edText, tx, ty, pt, box.width() - 120f, box, ty + pt.ascent(), ty + pt.descent())
            }
            if (!kb.voiceShown) c.drawText(Tr.t("${Glyphs.name("a")} types · Start saves · ${Glyphs.name("b")} cancels"), 48f, 270f, hint)
            // X and the microphone on the name box while the keys show (the voice design: a finger on it = X)
            edMic = if (!kb.voiceShown && VoiceUi.micShown(host.context)) VoiceUi.micGlyph(c, box.right - 24f, box.centerY(), 44f) else null
            kb.scaleOverride = ChatKeyboard.scaleOf(host)        // never attached: the host's screen (#557)
            kb.measure(View.MeasureSpec.makeMeasureSpec(w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val kh = kb.measuredHeight
            kb.layout(0, 0, w.toInt(), kh)
            c.save(); c.translate(0f, h - kh); c.clipRect(0f, 0f, w, kh.toFloat()); kb.draw(c); c.restore()
            // the voice page's ripples move on every frame (this board is drawn here, never attached: its own redraw can't)
            if (kb.voiceAnimating) host.postInvalidateOnAnimation() else host.redrawIn(250)
            return
        }
        c.drawText(Tr.t("Choose an icon for ${RadialMeta.name(edIcon)}"), 48f, 72f, title)
        c.drawText(Tr.t("${Glyphs.name("a")} chooses · ${Glyphs.name("b")} back · ${Glyphs.name("x")} / ${Glyphs.name("y")} a page down / up"), 48f, 112f, hint)
        if (icList.isEmpty()) {
            c.drawText(Tr.t("The game's icons are not on the device yet"), 48f, IC_TOP + 60f, UiKit.bodyPaint(28f, Color.WHITE))
            return
        }
        icShow(w, h)
        val cols = icCols(w); val rows = icRows(h)
        val chosen = RadialMeta.icon(edIcon)
        var decoded = 0
        var missing = false
        val from = icTop * cols
        val to = minOf(icList.size, from + cols * rows)
        for (i in from until to) {
            val r = icRect(i, w)
            val id = icList[i]
            val b = Icons.peek(id) ?: if (decoded < IC_DECODES) { decoded++; Icons.get(id) } else { missing = true; null }
            pIc.color = Color.argb(255, 30, 26, 20); c.drawRect(r, pIc)
            b?.let { c.drawBitmap(it, null, r, PBMP) }
            if (id == chosen) { pIcEdge.color = Theme.gold; c.drawRect(r, pIcEdge) }
        }
        if (missing || decoded >= IC_DECODES) host.postInvalidateOnAnimation()
        if (icCur in from until to) UiKit.focus(c, icRect(icCur, w))
    }
    private val pIc = Paint()
    private val pIcEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f }

    /** a finger while an editor shows: the keyboard's keys; the grid scrolls (a drag) and a tap chooses; outside the board nothing */
    private var edDownY = 0f
    private var edLastY = 0f
    private var edDrag = false
    private var edAcc = 0f
    private fun editorTouch(ev: MotionEvent, w: Float, h: Float) {
        if (edName != 0) {
            val kh = kb.measuredHeight.toFloat()
            val top = h - kh
            if (ev.actionMasked == MotionEvent.ACTION_UP && edMic?.contains(ev.x, ev.y) == true && !kb.voiceShown) {
                kb.startVoice(fromKeys = true); host.invalidate(); return
            }
            if (edMic?.contains(ev.x, ev.y) != true && ev.y < top && kb.fieldTouch(ev)) { host.invalidate(); return }     // feat/text-input
            if (ev.y >= top || ev.actionMasked != MotionEvent.ACTION_DOWN) {
                val e2 = MotionEvent.obtain(ev); e2.offsetLocation(0f, -top)
                kb.dispatchTouchEvent(e2); e2.recycle()
            }
            host.invalidate(); host.postDelayed({ host.invalidate() }, 420)
            return
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { edDownY = ev.y; edLastY = ev.y; edDrag = false; edAcc = 0f }
            MotionEvent.ACTION_MOVE -> {
                if (!edDrag && abs(ev.y - edDownY) > SLOP) edDrag = true
                if (edDrag) {
                    edAcc += edLastY - ev.y; edLastY = ev.y
                    val steps = (edAcc / IC_STEP).toInt()
                    if (steps != 0) {
                        edAcc -= steps * IC_STEP
                        val cols = icCols(w)
                        val maxTop = ((icList.size + cols - 1) / cols - icRows(h)).coerceAtLeast(0)
                        icTop = (icTop + steps).coerceIn(0, maxTop)
                        icCur = icCur.coerceIn(icTop * cols, minOf(icList.size - 1, (icTop + icRows(h)) * cols - 1))
                        host.invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP -> if (!edDrag) {
                if (ev.y < IC_TOP - 20f) { closeEditor(false); return }               // the header: back
                val cols = icCols(w)
                val from = icTop * cols
                val to = minOf(icList.size, from + cols * icRows(h))
                (from until to).firstOrNull { icRect(it, w).contains(ev.x, ev.y) }?.let { icPick(it) }
            }
        }
    }

    /** the right page: the slice's spell, "Slice 3, page 1", X Move, A Change ("Choose a spell for this slice." when empty) */
    private fun drawRadialRight(c: Canvas, m: PadMapModel.Map, w: Float, h: Float, book: SpellsModel.Book?) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val id = radId(pos)
        UiKit.spell(c, radIcon(book, id), x0 + 36f, top + 16f, 96f, UiKit.Spell.KNOWN, rank = SpellRanks.of(id))
        val name = radName(book, id)
        val nameLeft = x0 + 158f; val nameW = x1 - nameLeft
        val pn = UiKit.inkPaint(40f, heading = true)
        while (pn.textSize > 28f && pn.measureText(name) > nameW) pn.textSize -= 1f
        c.drawText(Tr.t(TextUtils.ellipsize(name, TextPaint(pn), nameW, TextUtils.TruncateAt.END).toString()), nameLeft, top + 30f - pn.ascent() - 4f, pn)
        val dim = UiKit.inkPaint(26f).apply { color = Theme.parchmentInkDim }
        c.drawText(Tr.t(sliceWord(pos, rpage)), nameLeft + 2f, top + 30f + pn.textSize + 34f, dim)
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 150f, x1, top + 161f), PBMP) }
        // terse page text (the user's rule): no help paragraph; each radial's Opening (RadialMeta) is on its settings page
        val act = actRect(w, h)
        val filled = id != 0
        val above = if (filled) moveRect(w, h).top else act.top
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat) COMBAT else null
        note?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), act.centerX(), above - 30f, pw)
        }
        if (filled) UiKit.button(c, moveRect(w, h), "Move", glyph(5), when {
            m.combat -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        UiKit.button(c, act, "Bind", glyph(8), when {
            m.combat || !changeHere() -> UiKit.Button.DISABLED; isDown(DOWN_CHANGE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
    }

    /** carrying a slice (the button room's Move page): what moves, from where; what goes back on a swap; A Place / Swap, B Cancel */
    private fun drawRadialMove(c: Canvas, m: PadMapModel.Map, carry: PadMapModel.Carry, w: Float, h: Float, book: SpellsModel.Book?) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val pt = UiKit.inkPaint(40f, heading = true)
        c.drawText(Tr.t("Move"), x0 + 8f, top + 30f - pt.ascent() - 4f, pt)
        val same = carry.page == rpage && carry.pos == pos
        val under = if (same) 0 else radId(pos)
        val pl = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }
        val ps = UiKit.inkPaint(30f)
        val rows = mutableListOf(Triple(radIcon(book, radCarryId), radName(book, radCarryId), "from " + sliceWord(carry.pos, carry.page).lowercase()))
        if (under != 0) rows += Triple(radIcon(book, under), radName(book, under), "goes to " + sliceWord(carry.pos, carry.page).lowercase())
        for ((i, row) in rows.withIndex()) {
            val y = top + 96f + i * 100f
            UiKit.spell(c, row.first, x0 + 8f, y + 8f, 72f, UiKit.Spell.KNOWN)
            c.drawText(Tr.t(TextUtils.ellipsize(row.second, TextPaint(ps), x1 - x0 - 110f, TextUtils.TruncateAt.END).toString()), x0 + 100f, y + 38f, ps)
            c.drawText(Tr.t(row.third), x0 + 100f, y + 70f, pl)
        }
        val help = when { same -> "Choose the slice it goes on (Up: another page)."; under != 0 -> "The two swap places."; else -> "On an empty slice it just moves." }
        val lay = StaticLayout.Builder.obtain(Tr.span(help), 0, Tr.span(help).length, TextPaint(UiKit.inkPaint(23f)), (x1 - x0 - 16f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setMaxLines(3).build()
        c.save(); c.translate(x0 + 8f, top + 316f); lay.draw(c); c.restore()
        flash?.takeIf { SystemClock.uptimeMillis() < flashUntil }?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), actRect(w, h).centerX(), moveRect(w, h).top - 26f, pw)
        }
        UiKit.button(c, moveRect(w, h), "Cancel", glyph(7), if (isDown(DOWN_CANCEL)) UiKit.Button.DOWN else UiKit.Button.UP)
        UiKit.button(c, actRect(w, h), if (under != 0) "Swap" else "Place", glyph(8), when {
            m.combat || same -> UiKit.Button.DISABLED; isDown(DOWN_PLACE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
    }

    /**
     * What a button shows in the view on show. IN COMBAT ONLY THE PLAYER'S OWN IN-COMBAT SETTINGS (the user after test14: "if I was
     * someone logging in new this should be blank"): an overlay fight spell (m43 `ov`) or a base X / Y / A's fight spell - never a game
     * action slot's contents, never an old macro's spell: anything else is BLANK. Out of combat: a combat button's Otherwise, else the slot.
     */
    private fun viewIcon(m: PadMapModel.Map, sl: PadMapModel.Slot?, p: Int, fightPic: Boolean = view == "combat") = when {
        fightPic -> when {
            sl?.kind == PadMapModel.Kind.COMBAT && sl.ov -> sl.combat?.let { Icons.get(it.icon) }
            sl?.fight != null && PadMapModel.isFace(sl) -> Icons.get(sl.fight.icon)
            else -> null
        }
        sl?.kind == PadMapModel.Kind.COMBAT -> sl.otherwise?.let { Icons.get(it.icon) }
        else -> iconOf(m, sl, p)
    }
    /** the button changes in a fight: the player's own overlay fight spell, or a base X / Y / A with a fight spell (an old macro: no) */
    private fun changesInFight(sl: PadMapModel.Slot?) = (sl?.kind == PadMapModel.Kind.COMBAT && sl.ov) || (PadMapModel.isFace(sl) && sl!!.fight != null)

    private fun drawButton(c: Canvas, m: PadMapModel.Map, s: Int, p: Int) {
        val r = ctlSquare(p)                                                // p56: the controller's own place, the cursor on the bar or not
        toolAt(s, p)?.let { t ->                                            // p34: the toolbar's own picture
            drawTool(c, t, r.left, r.top, 80f)
            if (p == pos && chooserList() != null && !castBar()) UiKit.checkedGlow(c, RectF(r.left, r.top, r.left + 80f, r.top + 80f))
            return
        }
        val sl = ctlSlotOf(m, s, p)
        val fixed = sl?.kind == PadMapModel.Kind.FIXED
        val changes = changesInFight(sl)
        val fv = cv() == "combat"                                           // p56: In combat's page, the cursor on its bar too
        // the base X / Y / A can change in the combat view: no lock there (B keeps it: it stays the game's Back)
        val locked = fixed && !(fv && PadMapModel.isFace(sl))
        val icon = viewIcon(m, sl, p, fv)
        val sz = r.width()                                                  // m155: 80, a stick 64
        val game = gameOn(sl)                                               // m155: an empty stick's game binding: the game's own look
        UiKit.spell(c, icon, r.left, r.top, sz, if ((fixed && !(fv && changes)) || game != null) UiKit.Spell.LEVEL else UiKit.Spell.KNOWN,
            rank = viewRank(m, sl))                                         // #471
        // m155: a game binding with no picture of its own: its name, small, in the tile (two lines at most)
        if (game != null && icon == null) {
            val tp = TextPaint(UiKit.inkPaint(15f)).apply { color = Theme.parchmentInkDim }
            val nm = Tr.span(game.name)
            val lay = StaticLayout.Builder.obtain(nm, 0, nm.length, tp, (sz - 10f).toInt().coerceAtLeast(1)).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
            c.save(); c.translate(r.left + 5f, r.centerY() - lay.height / 2f); lay.draw(c); c.restore()
        }
        // UI Art (the b128 frames): ONE gold box -- while the chooser is open it is the chooser's; the button being edited wears the game's
        // CHECKED action-button mark round its frame (UiKit.checkedGlow, kit picture slot_checked), not a box
        if (p == pos && chooserList() != null && !castBar()) UiKit.checkedGlow(c, RectF(r.left, r.top, r.left + sz, r.top + sz))
        // in combat, a button without a combat spell keeps its normal one: dimmed (UI Art: ink 150 / 255 over it)
        if (fv && !changes && icon != null) c.drawRoundRect(RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f), 6f, 6f, PDIM)
        if (locked) UiKit.tex("talent_lock")?.let { c.drawBitmap(it, null, RectF(r.right - 20f, r.bottom - 30f, r.right - 2f, r.bottom - 4f), PBMP) }
        if (changes) swords(c, r.left + 8f, r.bottom - 10f, 34f)
        // PadMap m188 SHOW WHAT'S ON TOP: one of ours over the player's own macro - the mark in the lower-right corner (the swords keep
        // the left; a locked button holds no macro), on WoW Defaults and In combat alike; the right page's line says what
        if (!castBar() && PadMapModel.overMacro(sl) != null) UiKit.overMark(c, r.right - 4f, r.bottom - 6f, 13f * sz / 80f)
    }

    /** m188: the "over your macro" line - the mark, then the words (translated, three lines at most: es / fr run longer), from [y] */
    private fun drawOverLine(c: Canvas, words: String, x0: Float, x1: Float, y: Float) {
        UiKit.overMark(c, x0 + 22f, y + 16f, 14f)
        val pd = TextPaint(UiKit.inkPaint(22f))
        val t = Tr.span(words)
        val prose = StaticLayout.Builder.obtain(t, 0, t.length, pd, (x1 - x0 - 56f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END).build()
        c.save(); c.translate(x0 + 46f, y); prose.draw(c); c.restore()
    }

    /** where [UiKit.carried] draws a carried picture over [slot] (the same numbers) */
    private fun carriedRect(slot: RectF): RectF {
        val sz = slot.width() * 0.74f
        val x = slot.left + slot.width() * 0.52f; val y = slot.top + slot.height() * 0.52f
        return RectF(x, y, x + sz, y + sz)
    }

    /** the game's swap mark on a taken target (UI Art's kit picture; two gold arrows until it is on the device) */
    private fun swapMark(c: Canvas, r: RectF) {
        val t = UiKit.tex("ctl_swap") ?: UiKit.tex("battlebar_swappeticon")
        if (t != null) { c.drawBitmap(t, null, RectF(r.right - 34f, r.top - 6f, r.right + 6f, r.top + 34f), PBMP); return }
        // two gold arrows drawn as lines (no font glyph: the game's font may not have one)
        val cx = r.right - 14f; val cy = r.top + 14f
        PSWAP.color = Theme.gold
        c.drawLine(cx - 12f, cy - 5f, cx + 12f, cy - 5f, PSWAP); c.drawLine(cx + 12f, cy - 5f, cx + 6f, cy - 11f, PSWAP)
        c.drawLine(cx + 12f, cy + 5f, cx - 12f, cy + 5f, PSWAP); c.drawLine(cx - 12f, cy + 5f, cx - 6f, cy + 11f, PSWAP)
    }

    /** the two pictures crossing after a move / swap (FLY_MS), then gone */
    private fun drawFly(c: Canvas) {
        val f = fly ?: return
        val t = ((SystemClock.uptimeMillis() - f.start).toFloat() / FLY_MS).coerceIn(0f, 1f)
        if (t >= 1f) { fly = null; return }
        val e = 1f - (1f - t) * (1f - t)                                    // ease out
        fun lerp(a: RectF, b: RectF) = RectF(a.left + (b.left - a.left) * e, a.top + (b.top - a.top) * e,
                                              a.right + (b.right - a.right) * e, a.bottom + (b.bottom - a.bottom) * e)
        f.a?.let { c.drawBitmap(it, null, lerp(f.fromA, f.toA), PBMP) }
        if (f.b != null && f.fromB != null) {
            val to = f.toB ?: carriedRect(f.fromB)
            PBMP.alpha = if (f.toB == null) (255 * (1f - e)).toInt() else 255
            c.drawBitmap(f.b, null, lerp(f.fromB, to), PBMP)
            PBMP.alpha = 255
        }
        host.postInvalidateOnAnimation()
    }

    /** the game's gold crossed swords (UI Art's kit picture combat_swords), centred at ([cx], [cy]) */
    private fun swords(c: Canvas, cx: Float, cy: Float, size: Float) {
        UiKit.tex("combat_swords")?.let { c.drawBitmap(it, null, RectF(cx - size / 2f, cy - size * 0.47f, cx + size / 2f, cy + size * 0.47f), PBMP) }
    }

    private fun drawRight(c: Canvas, m: PadMapModel.Map, s: Int, w: Float, h: Float) {
        val slc = slotOf(m, s, pos)
        carryNow()?.let { drawMoveRight(c, m, s, it, w, h); return }
        toolAt(s, pos)?.let { drawToolRight(c, it, w, h); return }         // p34
        if (holdHere(m) && talkKind() == TALK_NONE) { drawHoldPane(c, m, s, slc, w, h); return }     // m190: Press + Hold, the user's two rows
        if (view == "combat" || slc?.kind == PadMapModel.Kind.COMBAT) { drawCombatRight(c, m, s, slc, w, h); return }
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val sl = slc
        val fixed = sl?.kind == PadMapModel.Kind.FIXED
        val cmd = sl?.let { PadMapModel.commandOn(m, it) }
        UiKit.spell(c, iconOf(m, sl, pos), x0 + 36f, top + 16f, 96f, if (fixed) UiKit.Spell.LEVEL else UiKit.Spell.KNOWN, rank = slotRank(m, sl))

        // the name: 40 px, smaller down to 28 to stay on one line, then two lines (as the book's own right page)
        val name = nameOf(m, sl)
        val nameLeft = x0 + 158f; val nameW = x1 - nameLeft
        val pn = UiKit.inkPaint(40f, heading = true)
        while (pn.textSize > 28f && pn.measureText(name) > nameW) pn.textSize -= 1f
        val nameBottom: Float
        if (pn.measureText(name) <= nameW) {
            c.drawText(Tr.t(name), nameLeft, top + 30f - pn.ascent() - 4f, pn)
            nameBottom = top + 30f + pn.textSize
        } else {
            val lay = StaticLayout.Builder.obtain(Tr.span(name), 0, Tr.span(name).length, TextPaint(pn), nameW.toInt().coerceAtLeast(1))
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
            c.save(); c.translate(nameLeft, top + 30f - 4f); lay.draw(c); c.restore()
            nameBottom = top + 30f - 4f + lay.height
        }
        val kind = when (sl?.kind) {
            PadMapModel.Kind.SPELL -> if (sl.startsAttack) "Spell, starts the attack" else "Spell"
            PadMapModel.Kind.ITEM -> "Item"
            PadMapModel.Kind.MACRO -> cmd?.body?.let { "Macro: $it" } ?: "Macro"
            PadMapModel.Kind.FIXED -> "Set by the game"
            PadMapModel.Kind.BIND -> "The game's own key"
            PadMapModel.Kind.COMMAND -> if (castBar()) "Command" else "Command (no macro)"                 // m41: the overlay
            PadMapModel.Kind.OTHER -> if (castBar()) "Mount" else "Set in the game"                            // p53
            else -> if (gameOn(sl) != null) "Set by the game" else null          // m155: a stick's game binding
        }
        val dim = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        // smaller to fit the page ("Spell, starts the attack", a command's line): never past the page's edge
        kind?.let { while (dim.measureText(it) > x1 - x0 - 160f && dim.textSize > 18f) dim.textSize -= 1f }
        kind?.let { c.drawText(Tr.t(TextUtils.ellipsize(it, TextPaint(dim), x1 - x0 - 160f, TextUtils.TruncateAt.END).toString()), x0 + 160f, nameBottom + 28f, dim) }

        // On: the set's trigger(s) + the button, as the game names it
        val cy = top + 166f
        val pOn = UiKit.inkPaint(28f).apply { color = Theme.parchmentInkDim }
        if (castBar()) c.drawText(Tr.t(if (cbFight()) "Tap slot $pos, in combat" else if (cbParty()) "Tap slot $pos, Party mode" else "Tap slot $pos"), x0 + 8f,     // p53; p55 / p56: its words
            cy - 2f - (pOn.ascent() + pOn.descent()) / 2f, pOn)
        else {
        c.drawText(Tr.t("On"), x0 + 8f, cy - 2f - (pOn.ascent() + pOn.descent()) / 2f, pOn)
        val combo = SpellsModel.combo(SpellsModel.PadSlot(0, 1, s, pos), style())
        var x = maxOf(x0 + 66f, x0 + 20f + pOn.measureText(Tr.t("On")))     // es / fr: after the word
        val trigger = when (combo.triggers.size) {
            2 -> { UiKit.pad(c, combo.triggers[0], x + 28f, cy, 56f); x += 62f; combo.triggers[1] }
            1 -> combo.triggers[0]
            else -> null
        }
        UiKit.padCombo(c, trigger, combo.button, x, cy, 56f, Theme.parchmentInk, shadow = false)
        }
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 204f, x1, top + 215f), PBMP) }

        // one line of help
        val (l, r) = triggers()
        val help = when {
            fixed && sl?.fight != null -> "Out of combat the game keeps this button for itself. In a fight it casts ${sl.fight.name} (In combat, above)."
            PadMapModel.isFace(sl) -> "Out of combat the game keeps this button for itself. In combat (above) it can cast a spell in fights."
            fixed -> "The game keeps this button for itself in the base set: it cannot change. Hold $l or $r for buttons you can set."
            cbParty() && sl?.kind == PadMapModel.Kind.SPELL -> "Casts on your pick"                   // p56: Party mode's soft target
            castBar() -> "Spells, items, mounts and commands"                                        // p53 (terse)
            PadMapModel.overMacro(sl) != null -> PadMapModel.overMacro(sl)!!                          // m188: our command over the macro
            else -> "Bind puts a spell from your book, or one of the game's commands, on this button."
        }
        if (talkKind() != TALK_NONE) drawTalkRows(c, w, top + 236f)                    // m170: the talk rows in the help's place
        else if (cbParty() && sl?.kind == PadMapModel.Kind.SPELL) drawPickList(c, x0, x1, top + 236f)   // p56: "Casts on your pick"
        else {
        val pd = TextPaint(UiKit.inkPaint(24f))
        val lay = StaticLayout.Builder.obtain(Tr.span(help), 0, Tr.span(help).length, pd, (x1 - x0 - 16f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build()
        c.save(); c.translate(x0 + 8f, top + 236f); lay.draw(c); c.restore()
        }

        // p9 THE VERBS: an empty button A = Choose; one that holds something A = Change and X = Move; and the macro slots (always in sight)
        val act = actRect(w, h)
        val filled = sl != null && sl.kind != PadMapModel.Kind.NONE && !fixed
        val above = if (filled) moveRect(w, h).top else act.top
        // m41: no macro count any more: nothing here spends one of the player's macros (the user's no-trace ruling 2026-10-09)
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat && !fixed) COMBAT
            else if (sl?.taken == true) "The game keeps this key" else null                          // m150: a stick taken back
        note?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), act.centerX(), above - 64f, pw)
        }
        val off = m.combat || (sl?.storage == null && sl?.stick == null)                       // m150: a stick has no bar slot
        val moveOff = off || sl?.kind == PadMapModel.Kind.BIND || sl?.stick != null          // m34: a binding rides the key; p52: a stick too
        if (filled) UiKit.button(c, moveRect(w, h), "Move", glyph(5), when {
            moveOff -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        if (!fixed) UiKit.button(c, act, "Bind", glyph(8), when {
            off || !changeHere() -> UiKit.Button.DISABLED
            isDown(DOWN_CHANGE) -> UiKit.Button.DOWN
            else -> UiKit.Button.UP
        })
    }

    // ---------------------------------------------------------------- m190 HOLD TO CAST (the user's picks 2026-11-24, and the follow-up:
    // "it should just be like the spell assigned and then the hold spell"; the In combat / Otherwise pair was "cluttered and confusing")
    /** the hold pane belongs on this page: WoW Defaults / In combat's eight buttons (never a bar page, the radial, Party mode, a stick); an
     *  add-on before m190 (no `hold` in its padmap) keeps the pages as they were */
    private fun holdHere(m: PadMapModel.Map): Boolean = m.holdOn != null && !castBar() && cv() != "party" && view != "radial" && pos in 1..8
    /** hold to cast works now (the add-on's word; PadMap m194: always, no probe) */
    private fun holdOn(m: PadMapModel.Map): Boolean = m.holdOn == true
    /** the Hold spell button is on the page now: the pane's, nothing carried, the toolbar not on the button */
    private fun holdButtonShown(m: PadMapModel.Map): Boolean =
        holdHere(m) && holdOn(m) && talkKind() == TALK_NONE && carryNow() == null && toolAt(shown(), pos) == null && chooserList() == null
            && PadMapModel.holdable(slotOf(m, shown(), pos))
    /** the Bind hold button: in Move's place (the user, 2026-11-24: "the bind hold should be under the move"), so the order is X Move,
     *  Y Bind hold, A Bind; with no Move (a base face) it sits right above Bind */
    private fun holdRect(m: PadMapModel.Map, w: Float, h: Float): RectF =
        moveRect(w, h).let { mv -> if (splitMoveHold(m)) RectF(mv.centerX() + SPLIT_GAP / 2f, mv.top, mv.right, mv.bottom) else mv }
    /** Move's place on the page now: one step above the Bind hold button while that shows, else its own (p75: beside it, on its
     *  left, while the swap's row takes the room above) */
    private fun moveAt(w: Float, h: Float): RectF {
        val mv = moveRect(w, h)
        if (map?.let { holdButtonShown(it) } != true) return mv
        if (map?.let { splitMoveHold(it) } == true) return RectF(mv.left, mv.top, mv.centerX() - SPLIT_GAP / 2f, mv.bottom)
        val step = actRect(w, h).top - mv.top
        return RectF(mv.left, mv.top - step, mv.right, mv.bottom - step)
    }

    // ---------------------------------------------------------------- feat/button-modes (Book b101, PadMap m226; the user, 2026-12-06:
    // "Each of these settings should be on the button menu on the right in the controller menu for each button")
    /** a chip's echo: (the place, its settings as tapped) until the add-on's padmap says them or [ECHO_MS] */
    private var modeWant: Pair<String, ButtonModes.Mode?>? = null
    private var modeUntil = 0L
    private fun modeKey(fightTab: Boolean) = "${shown()}:$pos:$fightTab"
    /** the settings of the hold entry on show: a chip's echo, else the padmap's */
    private fun modeNow(sl: PadMapModel.Slot?, fightTab: Boolean): ButtonModes.Mode? {
        val e = modeWant
        if (e != null && e.first == modeKey(fightTab) && SystemClock.uptimeMillis() < modeUntil) return e.second
        if (sl?.pos == 7) return map?.bBack                                 // m242: B's Back (one choice per character)
        return sl?.holdOf(fightTab)?.mode
    }
    /** the user, 2026-12-07 ("If it set to tap then the button saying "bind hold" don't make sense. Make it consistent"): the chosen
     *  place's second action is Double tap on the tab on show - its hold is named double tap (Y's button, the hold chooser's Clear) */
    private fun dtHere(): Boolean = map?.let { m -> modeNow(slotOf(m, shown(), pos), view == "combat")?.dt } == true
    /** the place is the game's own Jump (the bare A): its main is on the press as before (PadMap m225); the 1667 review: by the PLACE's
     *  own fight spell (PadMap holdModeStep's faceStore), a chosen form's entry or not */
    private fun modeJump(sl: PadMapModel.Slot?, fightTab: Boolean): Boolean {
        val place = map?.let { PadMapModel.slot(it, shown(), pos) } ?: sl
        return shown() == 1 && pos == 8 && !(fightTab && place?.fight != null)
    }
    // ---------------------------------------------------------------- feat/ctl-skill-gear (PadTabCtl p71, PadMap m230, Book b108; the
    // user, 2026-12-09: "in the controller room I want to add a little settings gear next to each skill so that we can have more space for
    // the individual settings on both the main skill as well as the alternate (hold or double click) skills"): the Press row and the Hold
    // row each wear a gear; a gear opens that skill's own page over the pane - the main's On press / On release, the second action's Hold /
    // Double tap and its time (feat/button-modes' chips, moved here), and on the In combat tab the skill alert. The controller's cursor is
    // the add-on's (focus "modes" = the gears, "sheet" = the page: Ctl.sheet / srow); a finger opens it here ([touchSheet]) and Back closes
    /** the gears on the pane now: 1 the Press row's (a hold, or the In combat tab: its alert), 2 the Hold row's (a hold), 3 the In melee
     *  row's (p76: once it has its spell - its page is that spell's skill alert); PadTabCtl's gearRows, the same rule */
    private fun gearsOf(m: PadMapModel.Map, sl: PadMapModel.Slot?): List<Int> {
        if (!holdHere(m) || !holdOn(m) || talkKind() != TALK_NONE || carryNow() != null || toolAt(shown(), pos) != null || chooserList() != null) return emptyList()
        // m232 B BOUND: the bare B on the In combat tab has the one gear (its page: the locked Hold: Back, then the alert)
        if (sl != null && sl.pos == 7) return if (view == "combat" && shown() == 1 && sl.kind == PadMapModel.Kind.FIXED) listOf(1) else emptyList()
        if (sl == null || sl.stick != null) return emptyList()
        val hold = PadMapModel.holdable(sl) && sl.holdOf(view == "combat") != null
        val base = if (hold) listOf(1, 2) else if (view == "combat") listOf(1) else emptyList()
        return if (swapRowShown(m, sl) && sl.swapOf(true) != null) base + 3 else base
    }
    /** (press id, rect) of each gear: at the right end of its row */
    private fun gearRects(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): List<Pair<Int, RectF>> {
        val x1 = w - 56f
        val r1 = 188f + PANE_ROW1
        return gearsOf(m, sl).map { g ->
            val ry = if (g == 3) swapRowY(m, sl, w) else r1 + (g - 1) * PANE_ROW_STEP     // p76: the In melee row's, at its row's top
            gearDown(g) to RectF(x1 - GEAR_W + 6f, ry + 14f, x1, ry + 14f + GEAR_W - 6f)
        }
    }
    /** gear [g]'s press id (1 the Press row's, 2 the Hold row's, 3 the In melee row's) */
    private fun gearDown(g: Int) = when (g) { 1 -> DOWN_GEAR_PRESS; 2 -> DOWN_GEAR_HOLD; else -> DOWN_GEAR_MELEE }
    // ---------------------------------------------------------------- p75 THE MELEE / RANGE SWAP -> p76 THE IN MELEE ROW (PadMap m240,
    // PadTabCtl p76, Book b110; the user, 2026-12-13: "I want you to really think about how to integrate this for all classes and build it
    // into our settings and controller menus in an intuitive way", then "No wrong this needs to be in combat ONLY" and, after two tabs
    // were tried, "The three buttons except we still need a settings button on the melee one"): on the In combat tab the button's third
    // skill, under Press and Hold - "In melee", what the button casts while the target is in melee range in a fight (none: its Press).
    // Its gear, once it has a spell, at the row's right end as the other rows' (its page: that spell's skill alert, sheet 3); a finger
    // on the row itself opens the add-on's swap chooser (Book's code 37 then 22; the controller walks it); the controller's cursor
    // reaches it as the skills' third row (krow 3). Every button but B, a binding or a stick; Settings > Controller's In melee
    // spells Off = no row
    /** the In melee row is on the pane now (the In combat tab's) */
    private fun swapRowShown(m: PadMapModel.Map, sl: PadMapModel.Slot?): Boolean =
        m.swapOn && view == "combat" && holdHere(m) && talkKind() == TALK_NONE && carryNow() == null && toolAt(shown(), pos) == null &&
            chooserList() == null && sl != null && sl.pos != 7 && sl.kind != PadMapModel.Kind.BIND && sl.stick == null
    /** the Hold row is drawn above it (drawHoldPane's rule) */
    private fun holdRowDrawn(m: PadMapModel.Map, sl: PadMapModel.Slot?): Boolean = holdOn(m) && PadMapModel.holdable(sl)
    /** the In melee row's top: the row after Press (and Hold, its hint's own line under it when the hint takes one) */
    private fun swapRowY(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): Float {
        val r1 = 188f + PANE_ROW1
        if (!holdRowDrawn(m, sl)) return r1 + PANE_ROW_STEP
        return r1 + 2f * PANE_ROW_STEP + (if (holdHintLine(m, sl, w)) SWAP_BELOW_HINT else 0f)
    }
    /** the Hold row's hint takes its own line under the hold spell's name (holdHint's rule, as drawHoldPane draws it) */
    private fun holdHintLine(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): Boolean {
        val md = modeNow(sl, view == "combat")
        if (md?.dt == true) return false
        val word = if (md?.hn != null) ButtonModes.timeWord(md, CastSettings.holdTime.ticks) else HoldCast.holdWord()
        val pl = UiKit.inkPaint(24f); val pd = UiKit.inkPaint(24f)
        val holdWord = Tr.t("Hold")
        val gears = gearsOf(m, sl)
        return holdHint(Tr.t(HOLD_POINT.replace("%s", word)), pd, pl.measureText(holdWord), if (2 in gears) w - GEAR_W else w).dy > 34f
    }
    /** the In melee row's own rect, left of its gear's place: a finger on it opens the swap chooser (p76: the row's right end is its
     *  gear's, as on the other rows, and a Bind chip there no longer fits beside it - es / fr - so the row itself is its Bind) */
    private fun swapRowRect(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): RectF? {
        if (!swapRowShown(m, sl) || sheetNow(m, sl) != 0) return null
        val y = swapRowY(m, sl, w)
        return RectF(SPLIT + 40f, y, w - 56f - GEAR_W - 8f, y + 100f)
    }
    private fun swapRowHit(m: PadMapModel.Map, w: Float, x: Float, y: Float): Boolean =
        swapRowRect(m, slotOf(m, shown(), pos), w)?.contains(x, y) == true
    /** the user's pick on test 1666 ("Yes, all three rows": "Tap any row to bind it; the Bind buttons stay as well"): the Press row's
     *  and the Hold row's own rects, left of their gears' places as the In melee row's - a finger on one does what its Bind / Bind hold
     *  button does; null where that button is not on the page (a fixed button's Press, B's locked Hold, a skill's page open) */
    private fun pressRowRect(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): RectF? {
        if (sl == null || !holdHere(m) || talkKind() != TALK_NONE || carryNow() != null || toolAt(shown(), pos) != null ||
            chooserList() != null || sheetNow(m, sl) != 0) return null
        if (sl.kind == PadMapModel.Kind.FIXED && !(PadMapModel.isFace(sl) && view == "combat")) return null
        // where its Bind is off for want of a bar slot the row is no Bind either - no tint, nothing sent (the 1667 review); test 1669: a
        // chosen form's own place binds by touch as the pad's A does ([formBindable])
        if (sl.kind != PadMapModel.Kind.FIXED && sl.storage == null && !stickHere() && !formBindable(sl)) return null
        val y = 188f + PANE_ROW1
        return RectF(SPLIT + 40f, y, w - 56f - GEAR_W - 8f, y + 100f)
    }
    private fun holdRowRect(m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float): RectF? {
        if (sl == null || sl.pos == 7 || !holdButtonShown(m) || sheetNow(m, sl) != 0) return null
        val y = 188f + PANE_ROW1 + PANE_ROW_STEP
        return RectF(SPLIT + 40f, y, w - 56f - GEAR_W - 8f, y + 100f + (if (holdHintLine(m, sl, w)) SWAP_BELOW_HINT else 0f))
    }
    private fun pressRowHit(m: PadMapModel.Map, w: Float, x: Float, y: Float): Boolean =
        pressRowRect(m, slotOf(m, shown(), pos), w)?.contains(x, y) == true
    private fun holdRowHit(m: PadMapModel.Map, w: Float, x: Float, y: Float): Boolean =
        holdRowRect(m, slotOf(m, shown(), pos), w)?.contains(x, y) == true
    /** a finger's press darkens its row (each of the three) */
    private fun rowTint(c: Canvas, row: RectF) {
        pRange.style = Paint.Style.FILL; pRange.color = Color.argb(40, 60, 30, 10)
        c.drawRoundRect(RectF(row.left - 4f, row.top, row.right, row.bottom), 10f, 10f, pRange)
    }
    /** Move and Bind hold stand side by side (the In melee row takes the room above them) */
    private fun splitMoveHold(m: PadMapModel.Map): Boolean {
        val sl = slotOf(m, shown(), pos)
        return holdButtonShown(m) && swapRowShown(m, sl) && sl != null && sl.kind != PadMapModel.Kind.NONE && sl.kind != PadMapModel.Kind.FIXED
    }
    /** the In melee row: its spell's icon (an empty frame while none), "In melee" and the reach mark, its spell's name (or the dim
     *  "Same as Press"); its gear (once it has a spell) at the right end, drawGears'; a finger's press darkens the row */
    private fun drawSwapRow(c: Canvas, m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float) {
        val row = swapRowRect(m, sl, w) ?: return
        val x0 = SPLIT + 40f
        val y = row.top
        val xr = sl?.swapOf(true)
        if (isDown(DOWN_SWAP) && !m.combat) rowTint(c, row)
        UiKit.spell(c, xr?.let { Icons.get(it.icon) }, x0 + 8f, y + 8f, 80f, UiKit.Spell.KNOWN, rank = SpellRanks.of(xr?.spellId))
        val pl = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        val room = row.right - (x0 + 112f)                                  // (clear of the gear's place)
        val word = UiKit.fitEnd(Tr.t(SWAP_NEAR), pl, room)
        c.drawText(word, x0 + 112f, y + 34f, pl)
        val markX = x0 + 112f + pl.measureText(word) + 20f
        if (markX + 14f <= w - 56f - GEAR_W - 18f) rangeMark(c, markX, y + 26f)     // (a long word: no mark; clear of the cursor's bar)
        if (xr != null) {
            val ps = UiKit.inkPaint(32f)
            c.drawText(TextUtils.ellipsize(Tr.t(xr.name), TextPaint(ps), room, TextUtils.TruncateAt.END).toString(), x0 + 112f, y + 80f, ps)
        } else {
            val pd = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
            c.drawText(TextUtils.ellipsize(Tr.t(SWAP_NONE), TextPaint(pd), room, TextUtils.TruncateAt.END).toString(), x0 + 112f, y + 76f, pd)
        }
    }
    private val pRange = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    /** the left page's In melee badge: the hold's round badge with the In melee spell's icon, a dashed reach ring round it */
    private fun swapBadge(c: Canvas, cx: Float, cy: Float, r: Float, icon: Bitmap?) {
        HoldArt.badge(c, cx, cy, r, icon, -1f, lit = false)
        pRange.style = Paint.Style.STROKE; pRange.strokeWidth = r * 0.16f; pRange.color = Color.rgb(226, 190, 110)
        pRange.pathEffect = android.graphics.DashPathEffect(floatArrayOf(r * 0.32f, r * 0.24f), 0f)
        c.drawCircle(cx, cy, r * 1.3f, pRange); pRange.pathEffect = null
    }
    /** the row's mark (as Hold's ring): a dot inside its reach ring */
    private fun rangeMark(c: Canvas, cx: Float, cy: Float) {
        pRange.style = Paint.Style.STROKE; pRange.strokeWidth = 2.4f; pRange.color = HOLD_MARK
        pRange.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 3f), 0f)
        c.drawCircle(cx, cy, 10f, pRange); pRange.pathEffect = null
        pRange.style = Paint.Style.FILL
        c.drawCircle(cx, cy, 3f, pRange)
        c.drawCircle(cx + 5f, cy - 4f, 4f, pRange.apply { color = Color.rgb(170, 50, 36) })
    }
    private fun drawGears(c: Canvas, m: PadMapModel.Map, sl: PadMapModel.Slot?, gears: List<Pair<Int, RectF>>) {
        for ((id, r) in gears) gear(c, r, isDown(id))
        // the controller's cursor on a gear (focus "modes": p76 the doc's mg - 1 the Press row's, 2 the Hold row's, 3 the In melee row's;
        // an older add-on's mrow, its place in the list)
        ctl?.takeIf { it.on && it.focus == "modes" }?.let { k ->
            (if (k.mg in 1..3) gears.firstOrNull { it.first == gearDown(k.mg) } else gears.getOrNull(k.mrow - 1))?.let { UiKit.focus(c, it.second, onPaper = true) } }
    }
    private val pGear = Paint(Paint.ANTI_ALIAS_FLAG)
    /** the gear: the kit's gold settings gear (ricon_settings), else a drawn one in the room's bronze */
    private fun gear(c: Canvas, r: RectF, down: Boolean) {
        val inset = if (down) 4f else 0f
        val box = RectF(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
        UiKit.tex("ricon_settings")?.let { c.drawBitmap(it, null, box, PBMP); return }
        val cx = box.centerX(); val cy = box.centerY(); val rad = box.width() / 2f
        pGear.style = Paint.Style.FILL; pGear.color = Theme.bronze
        for (i in 0 until 8) {
            val a = i * Math.PI / 4.0
            val tx = cx + (rad * 0.78f) * cos(a).toFloat(); val ty = cy + (rad * 0.78f) * sin(a).toFloat()
            c.drawCircle(tx, ty, rad * 0.2f, pGear)
        }
        c.drawCircle(cx, cy, rad * 0.72f, pGear)
        pGear.color = Theme.parchment
        c.drawCircle(cx, cy, rad * 0.28f, pGear)
    }

    /** a finger's open page: (which, for the place it was opened on) */
    private var touchSheet = 0
    private var touchSheetKey = ""
    private fun sheetKey() = "${shown()}:$pos:$view"
    /** the page on show: the controller's (focus "sheet"), else a finger's on this place; 0 none (or no such gear here) */
    private fun sheetNow(m: PadMapModel.Map, sl: PadMapModel.Slot?): Int {
        // feat/ctl-sheet-front (the user on test 1637: "The button settings menu stays open when returning to the controller menu on
        // that button. It should close thay menu when you leave it"): a finger's page is forgotten once its place is left (first: a
        // place with no gear is a place left too)
        if (touchSheet != 0 && touchSheetKey != sheetKey()) { touchSheet = 0; touchSheetKey = "" }
        val g = gearsOf(m, sl)
        if (g.isEmpty()) return 0
        val k = ctl
        val want = if (k != null && k.on && k.focus == "sheet") k.sheet else if (touchSheetKey == sheetKey()) touchSheet else 0
        return if (want in g) want else 0
    }
    /** feat/ctl-sheet-front: a skill's page is open on the controller's normal pages (it takes both pages) */
    private fun sheetOpenHere(m: PadMapModel.Map): Boolean =
        view != "radial" && !castBar() && chooserList() == null && sheetNow(m, slotOf(m, shown(), pos)) != 0
    private fun sheetRowsOf(m: PadMapModel.Map, sl: PadMapModel.Slot?, sheet: Int): List<String> =
        sheetRows(sheet, 2 in gearsOf(m, sl), view == "combat", b = sl?.pos == 7, bDt = sl?.pos == 7 && modeNow(sl, view == "combat")?.dt == true)
    /** the page's rows' rects (a header's room above the alert's first row) */
    private fun sheetRowRects(rows: List<String>, w: Float): List<RectF> {
        val x0 = SHEET_L0; val x1 = SPLIT - 40f                          // the user's pick 2026-12-10: the settings on the LEFT page
        var y = SHEET_TOP
        return rows.map { r ->
            if (r == SkillAlert.ROW_ON) y += SHEET_HEAD
            val hh = SHEET_ROW_H + (if (r in HELP_ROWS) SHEET_HELP_H else 0f)
            RectF(x0, y, x1, y + hh).also { y += hh }
        }
    }
    /** feat/ctl-sheet-choices: a row's choices' strip (right of its word, the row's top part; a help line under it) */
    private fun sheetChip(r: RectF) = RectF(r.left + SHEET_LABEL_W, r.top + 6f, r.right, r.top + SHEET_ROW_H - 6f)
    /** the [n] choices' rects of row [r], side by side */
    private fun segRects(r: RectF, n: Int): List<RectF> {
        val chip = sheetChip(r)
        val w = (chip.width() - SEG_GAP * (n - 1)) / n
        return (0 until n).map { j -> RectF(chip.left + j * (w + SEG_GAP), chip.top, chip.left + j * (w + SEG_GAP) + w, chip.bottom) }
    }
    /** one choice: its word and the value it sends (a ButtonModes value for the button's rows, an alert op for the alert's) */
    private class Seg(val word: String, val v: Int, val off: Boolean = false)
    /** feat/ctl-sheet-choices (the user, 2026-12-10: "A bunch of buttons with words like dont mean anything and tapping to cycle
     *  through options sucks"; their pick: every choice side by side, the current one lit): row [row]'s choices and the lit one */
    private fun segsOf(row: String, md: ButtonModes.Mode?, lk: SkillAlert.Look?, sl: PadMapModel.Slot?): Pair<List<Seg>, Int> {
        val v = lk ?: SkillAlert.Look()
        return when (row) {
            ROW_MAIN -> listOf(Seg("On press", ButtonModes.V_PRESS), Seg("On release", ButtonModes.V_RELEASE)) to
                (if (ButtonModes.onPress(md, modeJump(sl, view == "combat"))) 0 else 1)
            ROW_SECOND -> listOf(Seg("Hold", ButtonModes.V_HOLD), Seg("Double tap", ButtonModes.V_DOUBLE, off = modeNoDouble(md))) to
                (if (md?.dt == true) 1 else 0)
            ROW_BHOLD -> listOf(Seg("Hold", ButtonModes.V_HOLD), Seg("Double tap", ButtonModes.V_DOUBLE, off = bDtOld() && md?.dt != true)) to
                (if (md?.dt == true) 1 else 0)                                // p78 (dim on a pre-p78 add-on: it refuses B)
            ROW_TIME, ROW_BTIME -> if (md?.dt == true) {
                val cur = ButtonModes.window(md)
                val shown = (SEG_WINDOWS + cur).distinct().sorted()
                shown.map { ms -> Seg(secs(ms), ButtonModes.V_WINDOW_0 + ButtonModes.WINDOWS.indexOf(ms)) } to shown.indexOf(cur)
            } else {
                val cur = ButtonModes.looks(md, CastSettings.holdTime.ticks)
                (ButtonModes.LOOKS_MIN..ButtonModes.LOOKS_MAX).map { n -> Seg(secs((n - 1) * 200), ButtonModes.V_LOOKS_0 + n - ButtonModes.LOOKS_MIN) } to
                    (cur - ButtonModes.LOOKS_MIN)
            }
            SkillAlert.ROW_ON -> listOf(Seg("Off", 0), Seg("On", 1)) to (if (lk != null) 1 else 0)
            SkillAlert.ROW_STYLE -> SkillAlert.STYLE_WORDS.mapIndexed { i, w -> Seg(w, 2 + i) } to (v.st - 1)
            SkillAlert.ROW_INTENSITY -> SkillAlert.INTENSITY_WORDS.mapIndexed { i, w -> Seg(w, 12 + i) } to (v.i - 1)
            SkillAlert.ROW_SPEED -> SkillAlert.SPEED_WORDS.mapIndexed { i, w -> Seg(w, 15 + i) } to (v.sp - 1)
            SkillAlert.ROW_TRIGGER -> listOf(Seg("Ready", 18), Seg("Buff missing", 19)) to (if (v.buff) 1 else 0)
            else -> emptyList<Seg>() to -1
        }
    }
    /** a choice's word size: the page's, smaller till it fits [r] */
    private fun segText(word: String, r: RectF): Float {
        val p = UiKit.inkPaint(SHEET_TEXT)
        var t = SHEET_TEXT
        while (t > 15f) { p.textSize = t; if (p.measureText(word) <= r.width() - 12f) break; t -= 1f }
        return t
    }
    private fun secs(ms: Int) = String.format(java.util.Locale.US, if (ms % 100 == 0) "%.1fs" else "%.2fs", ms / 1000.0)
    /** the help line under row [row] (what the lit choice does), null = none */
    private fun helpOf(row: String, md: ButtonModes.Mode?, lk: SkillAlert.Look?, sl: PadMapModel.Slot?): String? {
        val holdName = sl?.holdOf(view == "combat")?.name
        return when (row) {
            ROW_MAIN -> Tr.t(if (ButtonModes.onPress(md, modeJump(sl, view == "combat"))) "Casts as soon as you press the button." else "Casts when you let go of the button.")
            ROW_SECOND -> if (holdName == null) null else String.format(Tr.t(if (md?.dt == true) "Double-tap to cast %s." else "Hold the button to cast %s."), Tr.t(holdName))
            ROW_TIME -> Tr.t(if (md?.dt == true) "The most time between your two taps." else "How long to hold before it casts.")
            ROW_BHOLD -> Tr.t(if (md?.dt == true) B_DT_HELP else B_HOLD_HELP)                               // p78
            ROW_BTIME -> Tr.t("The most time between your two taps.")
            SkillAlert.ROW_TRIGGER -> Tr.t(if ((lk ?: SkillAlert.Look()).buff) "Lights up while the buff is missing." else "Lights up when the spell is ready to cast.")
            else -> null
        }
    }
    private fun swatchRects(r: RectF): List<RectF> {
        val chip = sheetChip(r)
        val gap = 5f
        val sw = (chip.width() - gap * 5f) / 6f
        return (0 until 6).map { i -> RectF(chip.left + i * (sw + gap), chip.top + 2f, chip.left + i * (sw + gap) + sw, chip.bottom - 2f) }
    }

    /** an alert's echo: (the place's side, its look as tapped) until the add-on's padmap says it or [ECHO_MS] */
    private var alertWant: Pair<String, SkillAlert.Look?>? = null
    private var alertUntil = 0L
    /** an alert's side: 1 the Press skill's, 2 the Hold skill's, 3 the In melee spell's (p76) - its page's number */
    private fun alertKey(side: Int) = "${shown()}:$pos:$side"
    private fun alertNow(sl: PadMapModel.Slot?, side: Int): SkillAlert.Look? {
        val e = alertWant
        if (e != null && e.first == alertKey(side) && SystemClock.uptimeMillis() < alertUntil) return e.second
        return sl?.alertOfSide(side)
    }

    /** THE SKILL'S PAGE: the button and the tab, the skill (its picture wearing its alert's look), its rows (a label, the value's chip;
     *  the colour's six swatches), B Back */
    private fun drawSheet(c: Canvas, m: PadMapModel.Map, s: Int, sl: PadMapModel.Slot?, w: Float, h: Float, sheet: Int) {
        // feat/ctl-sheet-front (the user, 2026-12-10: "I want the preview on the right and all of the settings on the left"): the rows on
        // the LEFT page (over the controller's picture); the title, the skill and the alert's big preview on the right, over Back
        val x0 = SHEET_L0; val x1 = SPLIT - 40f
        val lx0 = SPLIT + 40f; val lx1 = w - 56f; val top = SHEET_R_TOP
        val fightTab = view == "combat"
        val alt = sheet == 2
        val melee = sheet == 3                                              // p76: the In melee row's page (its spell's alert)
        val shortButton = if (pos <= 4) arrayOf("Left", "Up", "Right", "Down")[pos - 1] else buttonWord(pos)
        val title = Tr.t((if (s == 1) "" else setWord(s) + " + ") + shortButton)
        val pt = UiKit.inkPaint(36f)
        c.drawText(title, lx0 + 8f, top + 46f, pt)
        val pd = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        val tabWord = Tr.t(if (fightTab) "In combat" else "Out of combat")
        c.drawText(tabWord, lx0 + 8f + pt.measureText(title) + 22f, top + 46f, pd)
        if (fightTab) swords(c, lx0 + 8f + pt.measureText(title) + 22f + pd.measureText(tabWord) + 24f, top + 38f, 28f)
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(lx0, top + 70f, lx1, top + 81f), PBMP) }
        // the skill: its picture (its alert's look round it, animated), what it is (Press / Hold / Double tap) and its name
        val md = modeNow(sl, fightTab)
        val ref = if (melee) sl?.swapOf(true) else if (alt) sl?.holdOf(fightTab)
            else (if (fightTab) PadMapModel.fightRef(sl) else if (sl?.kind == PadMapModel.Kind.COMBAT) sl.otherwise else null)
        val icon = ref?.let { Icons.get(it.icon) } ?: if (!alt && !melee) iconOf(m, sl, pos) else null
        val name = ref?.name ?: if (!alt && !melee) nameOf(m, sl) else "Nothing"
        val iy = top + 92f
        // the rows (asked here: the alert's PREVIEW takes the skill row's right end when the page has the alert)
        val rows = sheetRowsOf(m, sl, sheet)
        val preview = fightTab && SkillAlert.ROW_ON in rows
        UiKit.spell(c, icon, lx0 + 8f, iy, 64f, UiKit.Spell.KNOWN, rank = SpellRanks.of(ref?.spellId))
        val kindWord = Tr.t(if (sl?.pos == 7) (if (md?.dt == true) "Press" else "Tap") else if (melee) SWAP_NEAR else if (!alt) "Press" else if (md?.dt == true) "Double tap" else "Hold")
        c.drawText(kindWord, lx0 + 90f, iy + 24f, pd)
        gear(c, RectF(lx0 + 90f + pd.measureText(kindWord) + 12f, iy + 2f, lx0 + 90f + pd.measureText(kindWord) + 40f, iy + 30f), false)
        val ps = UiKit.inkPaint(30f)
        c.drawText(TextUtils.ellipsize(Tr.t(name), TextPaint(ps), lx1 - lx0 - 98f, TextUtils.TruncateAt.END).toString(), lx0 + 90f, iy + 60f, ps)
        // the alert's preview: a big box under the skill, centred on the right page
        if (preview) {
            val pcx = (lx0 + lx1) / 2f; val pTop = iy + 100f
            drawAlertPreview(c, m, sl, sheet, RectF(pcx - PREVIEW_BIG_W / 2f, pTop, pcx + PREVIEW_BIG_W / 2f, pTop + PREVIEW_BIG_H), PREVIEW_BIG_HALF)
        }
        // the rows
        val rects = sheetRowRects(rows, w)
        val pl = UiKit.inkPaint(SHEET_TEXT + 2f)
        for ((i, row) in rows.withIndex()) {
            val r = rects[i]
            if (row == SkillAlert.ROW_ON) {
                val ph = UiKit.inkPaint(26f)
                c.drawText(Tr.t("Skill alert"), x0 + 8f, r.top - 12f, ph)
                c.drawText(TextUtils.ellipsize(Tr.t(SHEET_ALERT_NOTE), TextPaint(pd).apply { textSize = 18f }, x1 - x0 - ph.measureText(Tr.t("Skill alert")) - 30f,
                    TextUtils.TruncateAt.END).toString(), x0 + 8f + ph.measureText(Tr.t("Skill alert")) + 16f, r.top - 12f, Paint(pd).apply { textSize = 18f })
            }
            val chip = sheetChip(r)
            c.drawText(UiKit.fitEnd(Tr.t(sheetLabel(row, md)), pl, chip.left - x0 - 18f), x0 + 8f, chip.centerY() + 8f, pl)
            val lk = if (row in SkillAlert.ROWS) alertNow(sl, sheet) else null
            if (row == SkillAlert.ROW_COLOUR) {
                for ((ci, sr) in swatchRects(r).withIndex()) {
                    pGear.style = Paint.Style.FILL; pGear.color = SkillAlert.COLOURS[ci]
                    if (lk == null) pGear.alpha = 90
                    c.drawRoundRect(sr, 5f, 5f, pGear)
                    pGear.alpha = 255
                    if (lk != null && lk.c == ci + 1) {
                        pGear.style = Paint.Style.STROKE; pGear.strokeWidth = 3f; pGear.color = Theme.ink
                        c.drawRoundRect(RectF(sr.left - 3f, sr.top - 3f, sr.right + 3f, sr.bottom + 3f), 6f, 6f, pGear)
                        pGear.style = Paint.Style.FILL
                    }
                }
            } else {
                // feat/ctl-sheet-choices: every choice side by side, the lit one the red plate; the others plain on the paper
                val (segs, lit) = segsOf(row, md, lk, sl)
                val dim = m.combat || (lk == null && row in SkillAlert.ROWS && row != SkillAlert.ROW_ON)
                for ((j, sr) in segRects(r, segs.size).withIndex()) {
                    val sg = segs[j]
                    val down = isDown(DOWN_SEG + i * 16 + j)
                    if (j == lit && !dim) UiKit.choiceButton(c, sr, Tr.t(sg.word), if (down) UiKit.Button.DOWN else UiKit.Button.UP, segText(Tr.t(sg.word), sr))
                    else {
                        pGear.style = Paint.Style.FILL; pGear.color = if (down) Color.argb(60, 60, 30, 10) else Color.argb(22, 60, 30, 10)
                        c.drawRoundRect(sr, 7f, 7f, pGear)
                        pGear.style = Paint.Style.STROKE; pGear.strokeWidth = if (j == lit) 3f else 1.5f
                        pGear.color = if (j == lit) Theme.ink else Theme.parchmentInkDim
                        c.drawRoundRect(sr, 7f, 7f, pGear); pGear.style = Paint.Style.FILL
                        val sp = UiKit.inkPaint(segText(Tr.t(sg.word), sr)).apply {
                            textAlign = Paint.Align.CENTER; color = if (sg.off || dim) Theme.parchmentInkDim else Theme.ink
                            if (sg.off || dim) alpha = 150 }
                        c.drawText(Tr.t(sg.word), sr.centerX(), sr.centerY() + sp.textSize * 0.35f, sp)
                    }
                }
                helpOf(row, md, lk, sl)?.let { hl ->
                    val hp = UiKit.inkPaint(19f).apply { color = Theme.parchmentInkDim }
                    c.drawText(TextUtils.ellipsize(hl, TextPaint(hp), r.right - chip.left, TextUtils.TruncateAt.END).toString(), chip.left, r.bottom - 6f, hp)
                }
            }
        }
        // the controller's cursor on a row (focus "sheet", srow)
        ctl?.takeIf { it.on && it.focus == "sheet" }?.let { k -> rects.getOrNull(k.srow - 1)?.let { UiKit.focus(c, it, onPaper = true) } }
        // a note over Back: a fight, LT + RT's double tap, or where the alert lives (Out of combat)
        val act = actRect(w, h)
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat) COMBAT else null
        val dimNote = when {
            note != null -> null
            ROW_BHOLD in rows && bDtOld() && md?.dt != true -> B_DT_OLD          // the 1668 recheck: why B's Double tap is dim, standing
            ROW_SECOND in rows && modeNoDouble(md) -> MODE_LTRT
            !fightTab -> SHEET_COMBAT_TAB
            else -> null
        }
        (note ?: dimNote)?.let {
            val pw = UiKit.inkPaint(22f).apply { color = if (note == null) Theme.parchmentInkDim else Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            // the 1668 recheck: fitted to the right page's own width (Back's), smaller or on two lines - never over the spine, never cut
            val nf = sheetNote(Tr.t(it), pw, act.width())
            pw.textSize = nf.size
            for ((k, line) in nf.lines.withIndex()) c.drawText(line, act.centerX(), act.top - 18f - (nf.lines.size - 1 - k) * nf.size * 1.25f, pw)
        }
        UiKit.button(c, act, "Back", glyph(7), if (isDown(DOWN_SHEET_BACK)) UiKit.Button.DOWN else UiKit.Button.UP)
    }
    /**
     * THE ALERT'S PREVIEW (the user on test 1636, 2026-12-09: "the alerts are hard to know what it looks like in the the settings without an
     * example"): in [box], on Home's dark ground, the button as Home's band draws it - the D-pad's square or the face's round button
     * with the press's spell - wearing the alert AS SET NOW (the echo of a tap at once, else the padmap's): on the Press page round the
     * big face, on the Hold / Double tap page round the button's SMALL hold circle (the hold spell's badge on its cluster's outer side),
     * at the band's proportions, animated by the same painter (SkillAlert.draw). Drawn here only: nothing is sent, the real band and the
     * top screen are not lit (they light in a fight alone). Off: the button plain. [side] the page's: 1 Press, 2 Hold, 3 In melee (p76: the
     * big face shows the In melee spell, as Home's band does while the swap is on)
     */
    private fun drawAlertPreview(c: Canvas, m: PadMapModel.Map, sl: PadMapModel.Slot?, side: Int, box: RectF, half: Float = PREVIEW_HALF) {
        val now = SystemClock.uptimeMillis()
        val alt = side == 2
        val look = alertNow(sl, side)
        pGear.style = Paint.Style.FILL; pGear.color = Theme.ink
        c.drawRoundRect(box, 10f, 10f, pGear)
        pGear.style = Paint.Style.STROKE; pGear.strokeWidth = 2f; pGear.color = Theme.bronze
        c.drawRoundRect(box, 10f, 10f, pGear)
        pGear.style = Paint.Style.FILL
        val circle = pos >= 5
        val iconHalf = half - 3f * (half / 19f)                     // the band's 38-unit button, its icon 3 units in
        val cx = box.centerX(); val cy = box.top + (box.height() - 24f) / 2f + 4f
        val faceRef = if (side == 3) sl?.swapOf(true) else PadMapModel.fightRef(sl)
        val faceIcon = faceRef?.let { Icons.get(it.icon) } ?: iconOf(m, sl, pos)
        // the press's look: round the big face (a halo under it, an outline over it, as the band draws it)
        if (look != null && !alt && look.st != 4) SkillAlert.draw(c, cx, cy, half, circle, look, now)
        pGear.color = 0xFF14100C.toInt()
        if (circle) c.drawCircle(cx, cy, half, pGear) else c.drawRoundRect(RectF(cx - half, cy - half, cx + half, cy + half), half / 7f, half / 7f, pGear)
        HoldArt.bigFace(c, cx, cy, iconHalf, faceIcon, circle)
        pGear.style = Paint.Style.STROKE; pGear.strokeWidth = 2.5f; pGear.color = Theme.bronze
        if (circle) c.drawCircle(cx, cy, iconHalf + 1f, pGear) else c.drawRoundRect(RectF(cx - iconHalf - 1f, cy - iconHalf - 1f, cx + iconHalf + 1f, cy + iconHalf + 1f), half / 7f, half / 7f, pGear)
        pGear.style = Paint.Style.FILL
        if (look != null && !alt && look.st == 4) SkillAlert.draw(c, cx, cy, half, circle, look, now)
        // the hold's small circle (the Hold / Double tap page, or any button with a hold): the band's badge at its place and size
        val hold = sl?.holdOf(true)
        if (alt || (hold != null && side != 3)) {                         // (the In melee preview: its spell alone)
            val (ox, oy) = HoldArt.outer(pos - 1)
            val bx = cx + ox * (if (circle) 0.703f else 0.662f) * iconHalf
            val by = cy + oy * (if (circle) 0.581f else 0.727f) * iconHalf
            val r = (if (circle) 0.486f else 0.468f) * iconHalf
            if (look != null && alt) SkillAlert.draw(c, bx, by, r, true, look, now, small = true)
            HoldArt.badge(c, bx, by, r, hold?.let { Icons.get(it.icon) }, -1f, lit = false)
        }
        val pc = UiKit.bodyPaint(if (half > 40f) 20f else 15f, if (look != null) Theme.parchment else Theme.dim).apply { textAlign = Paint.Align.CENTER }
        c.drawText(UiKit.fitEnd(Tr.t(if (look != null) "Preview" else "Off"), pc, box.width() - 8f), box.centerX(), box.bottom - 8f, pc)
        if (look != null) host.postInvalidateDelayed(33L)
    }
    private fun sheetLabel(row: String, md: ButtonModes.Mode?): String = when (row) {
        ROW_MAIN -> "Casts"
        ROW_BHOLD -> "Back"                                                   // p78: B's Back (Hold | Double tap)
        ROW_BTIME -> "Taps within"
        ROW_SECOND -> "Second spell"                                          // feat/ctl-sheet-choices: plain words
        ROW_TIME -> if (md?.dt == true) "Taps within" else "Hold for"
        SkillAlert.ROW_ON -> "Alert"
        SkillAlert.ROW_STYLE -> "Look"
        SkillAlert.ROW_COLOUR -> "Colour"
        SkillAlert.ROW_INTENSITY -> "Strength"
        SkillAlert.ROW_SPEED -> "Speed"
        else -> "When"
    }
    private fun sheetValue(row: String, md: ButtonModes.Mode?, lk: SkillAlert.Look?, sl: PadMapModel.Slot?): String {
        val v = lk ?: SkillAlert.Look()
        return when (row) {
            ROW_MAIN -> if (ButtonModes.onPress(md, modeJump(sl, view == "combat"))) "On press" else "On release"
            ROW_BHOLD, ROW_SECOND -> if (md?.dt == true) "Double tap" else "Hold"
            ROW_BTIME -> ButtonModes.timeWord(md, CastSettings.holdTime.ticks)
            ROW_TIME -> ButtonModes.timeWord(md, CastSettings.holdTime.ticks)
            SkillAlert.ROW_ON -> if (lk != null) "On" else "Off"
            SkillAlert.ROW_STYLE -> SkillAlert.STYLE_WORDS[v.st - 1]
            SkillAlert.ROW_INTENSITY -> SkillAlert.INTENSITY_WORDS[v.i - 1]
            SkillAlert.ROW_SPEED -> SkillAlert.SPEED_WORDS[v.sp - 1]
            SkillAlert.ROW_TRIGGER -> if (v.buff) "Buff missing" else "Ready"
            else -> ""
        }
    }

    /** the press id under ([x], [y]) while a page is open (DOWN_NONE: the page takes the pane), null = no page */
    private fun sheetPressAt(m: PadMapModel.Map, x: Float, y: Float, w: Float, h: Float): Int? {
        val sl = slotOf(m, shown(), pos)
        val sheet = sheetNow(m, sl)
        if (sheet == 0) return null
        if (actRect(w, h).contains(x, y)) return DOWN_SHEET_BACK
        val rows = sheetRowsOf(m, sl, sheet)
        val rects = sheetRowRects(rows, w)
        for ((i, r) in rects.withIndex()) {
            if (!r.contains(x, y)) continue
            if (rows[i] == SkillAlert.ROW_COLOUR) return swatchRects(r).indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { DOWN_SWATCH + it + 1 } ?: DOWN_NONE
            // feat/ctl-sheet-choices: the choice under the finger
            val lk = if (rows[i] in SkillAlert.ROWS) alertNow(sl, sheet) else null
            val n = segsOf(rows[i], modeNow(sl, view == "combat"), lk, sl).first.size
            return segRects(r, n).indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { DOWN_SEG + i * 16 + it } ?: DOWN_NONE
        }
        return DOWN_NONE
    }
    /** a finger lifted on the page or a gear ([was] its press): true = the page / gear took it */
    private fun sheetTap(m: PadMapModel.Map, x: Float, y: Float, w: Float, h: Float, was: Int): Boolean {
        val sl = slotOf(m, shown(), pos)
        if (was == DOWN_GEAR_PRESS || was == DOWN_GEAR_HOLD || was == DOWN_GEAR_MELEE) {
            if (gearRects(m, sl, w).any { it.first == was && it.second.contains(x, y) }) {
                touchSheet = when (was) { DOWN_GEAR_PRESS -> 1; DOWN_GEAR_HOLD -> 2; else -> 3 }; touchSheetKey = sheetKey(); host.invalidate()
            }
            return true
        }
        val sheet = sheetNow(m, sl)
        if (sheet == 0) return false
        val side = sheet                                                     // the alert's side: the page's number (p76: 3 In melee)
        if (was == DOWN_SHEET_BACK) {
            if (actRect(w, h).contains(x, y)) {
                if (ctl?.let { it.on && it.focus == "sheet" } == true) say(SHEET_B) else { touchSheet = 0; host.invalidate() }
            }
            return true
        }
        val rows = sheetRowsOf(m, sl, sheet)
        val rects = sheetRowRects(rows, w)
        if (was in DOWN_SWATCH + 1..DOWN_SWATCH + 6) {
            val ci = rows.indexOf(SkillAlert.ROW_COLOUR)
            if (ci >= 0 && swatchRects(rects[ci]).getOrNull(was - DOWN_SWATCH - 1)?.contains(x, y) == true) {
                if (m.combat) say(COMBAT) else alertTap(sl, side, SkillAlert.ROW_COLOUR, 5 + (was - DOWN_SWATCH))
            }
            return true
        }
        // feat/ctl-sheet-choices: a choice picked: its own value, at once (never "the next one round")
        val si = (was - DOWN_SEG) / 16; val sj = (was - DOWN_SEG) % 16
        if (was >= DOWN_SEG && si in rows.indices) {
            val row = rows[si]
            val fightTab = view == "combat"
            val md = modeNow(sl, fightTab)
            val lk = if (row in SkillAlert.ROWS) alertNow(sl, side) else null
            val (segs, lit) = segsOf(row, md, lk, sl)
            val sr = segRects(rects[si], segs.size).getOrNull(sj) ?: return true
            if (!sr.contains(x, y)) return true
            if (m.combat) { say(COMBAT); return true }
            val sg = segs[sj]
            if (sg.off) { say(if (row == ROW_BHOLD) B_DT_OLD else MODE_LTRT); return true }
            if (row in SkillAlert.ROWS) {
                // an alert that is off: a choice in its rows turns it on first (as its rows' chips did)
                if (row != SkillAlert.ROW_ON && lk == null) alertTap(sl, side, SkillAlert.ROW_ON, 1)
                else if (sj != lit || row == SkillAlert.ROW_ON) alertTap(sl, side, row, sg.v)
            } else if (sj != lit) {
                tap(PadMapModel.holdModeCells(sg.v))
                modeWant = modeKey(fightTab) to ButtonModes.apply(md, sg.v); modeUntil = SystemClock.uptimeMillis() + ECHO_MS
                host.invalidate()
            }
        }
        return true
    }
    /** a finger on an alert row [row] of side [side] (1 Press, 2 Hold, 3 In melee; or a swatch: [opIn]): the op to the add-on (Book
     *  b108; p76: b110's side 3), shown at once */
    private fun alertTap(sl: PadMapModel.Slot?, side: Int, row: String, opIn: Int?) {
        val cur = alertNow(sl, side)
        val op = opIn ?: when {
            row == SkillAlert.ROW_ON -> if (cur != null) 0 else 1
            cur == null -> 1
            else -> cur.opFor(row)
        }
        val next = if (op == 0) null else (cur ?: SkillAlert.Look()).apply(op)
        tap(PadMapModel.alertSideCells(side, op))
        alertWant = alertKey(side) to next; alertUntil = SystemClock.uptimeMillis() + ECHO_MS
        host.invalidate()
    }
    /** LT + RT (ZL + ZR): both triggers held, none free for the launcher's code - no double tap there (the coordinator, 2026-12-07:
     *  "For those buttons, grey out Double tap with a short note") */
    private fun modeNoDouble(md: ButtonModes.Mode?): Boolean = shown() == 4 && md?.dt != true
    /** the review of 1668: the add-on's PadTabCtl is older than p78 (its holdMode refuses B: the pick would snap back with no word) -
     *  B's Double tap is dim and says why; an unknown version (no padtabctl yet) is taken as new */
    private fun bDtOld(): Boolean = ctl?.cv?.let { it < 78 } == true
    /** a finger on chip [id]: its next value to the add-on, shown at once */
    private fun modeTap(id: Int, m: PadMapModel.Map) {
        if (m.combat) { say(COMBAT); return }
        val fightTab = view == "combat"
        val sl = slotOf(m, shown(), pos)
        val cur = modeNow(sl, fightTab)
        if (id == DOWN_MODE_SECOND && modeNoDouble(cur)) { say(MODE_LTRT); return }
        val v = when (id) {
            DOWN_MODE_MAIN -> ButtonModes.mainNext(cur, modeJump(sl, fightTab))
            DOWN_MODE_SECOND -> ButtonModes.secondNext(cur)
            else -> ButtonModes.timeNext(cur, CastSettings.holdTime.ticks)
        }
        tap(PadMapModel.holdModeCells(v))
        modeWant = modeKey(fightTab) to ButtonModes.apply(cur, v); modeUntil = SystemClock.uptimeMillis() + ECHO_MS
        host.invalidate()
    }

    /**
     * THE SELECTED BUTTON'S PANE (the user's follow-up, 2026-11-24: "it should just be like the spell assigned and then the hold spell"):
     * the button and the tab as its title, then TWO rows - PRESS, what the button casts on this tab (WoW Defaults: its own; In combat: its
     * In combat entry, else its own; a base X / Y / B / A: the game's own, or its In combat action), and HOLD, its hold spell (an empty
     * row when none; while hold to cast is not available, that line instead). Under them the buttons, top to bottom (the user, 2026-11-24:
     * "the bind hold should be under the move", "Use the word bind instead of change"): X Move, Y Bind hold, A Bind. What the old In combat / Otherwise pair said now lives on the grid: the swords mark on a slot with an In combat entry and
     * the corner mark on one over the player's own macro (left page and Home's bars), and the In combat tab's Press row. A real problem
     * (the game not taking key changes, no key on a base face) is the red line over the buttons.
     */
    private fun drawHoldPane(c: Canvas, m: PadMapModel.Map, s: Int, sl: PadMapModel.Slot?, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val fightTab = view == "combat"
        // feat/ctl-skill-gear: a skill's page open (the controller's, or a finger's) takes the pane
        val sheet = sheetNow(m, sl)
        if (sheet != 0) { drawSheet(c, m, s, sl, w, h, sheet); return }
        val gears = gearRects(m, sl, w)
        val fixed = sl?.kind == PadMapModel.Kind.FIXED
        val face = PadMapModel.isFace(sl)
        val isCombat = sl?.kind == PadMapModel.Kind.COMBAT
        // the title: the button ("ZL + Y") and the tab
        val shortButton = if (pos <= 4) arrayOf("Left", "Up", "Right", "Down")[pos - 1] else buttonWord(pos)
        val title = Tr.t((if (s == 1) "" else setWord(s) + " + ") + shortButton)
        val pt = UiKit.inkPaint(36f)                                         // (plain ink: the heading face draws its capitals as initials)
        c.drawText(title, x0 + 8f, top + 46f, pt)
        val pd = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        val tabWord = Tr.t(if (fightTab) "In combat" else "Out of combat")
        c.drawText(tabWord, x0 + 8f + pt.measureText(title) + 22f, top + 46f, pd)
        if (fightTab) swords(c, x0 + 8f + pt.measureText(title) + 22f + pd.measureText(tabWord) + 24f, top + 38f, 28f)
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 70f, x1, top + 81f), PBMP) }
        // PRESS: what the button casts on this tab
        val entry = if (fightTab) PadMapModel.fightRef(sl) else if (isCombat) sl!!.otherwise else null
        val pressIcon: Bitmap?; val pressName: String; val pressRank: SpellRanks.Badge?; val pressLevel: Boolean
        when {
            entry != null -> { pressIcon = Icons.get(entry.icon); pressName = entry.name; pressRank = SpellRanks.of(entry.spellId); pressLevel = false }
            !fightTab && isCombat -> { pressIcon = null; pressName = "Nothing"; pressRank = null; pressLevel = false }
            else -> { pressIcon = iconOf(m, sl, pos); pressName = nameOf(m, sl); pressRank = slotRank(m, sl); pressLevel = fixed }
        }
        val pl = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        val ps = UiKit.inkPaint(32f)
        val r1 = top + PANE_ROW1
        // p74 THE SKILLS (the user on test 1642: "make it so that the cursor highlights the skills ... a prompt should show up for a to
        // bind or y to move"): the controller's cursor on a skill row - the gold bar under it, the prompt at its right (clear of the gear)
        val skillK = ctl?.takeIf { it.on && it.focus == "skills" && !m.combat }?.krow ?: 0
        if (skillK == 3) swapRowY(m, sl, w).let { y -> UiKit.focus(c, RectF(x0 - 4f, y, x1 - GEAR_W - 18f, y + 100f), onPaper = true) }   // p75 / p76: the In melee row's
        else if (skillK != 0) UiKit.focus(c, RectF(x0 - 4f, r1 + (skillK - 1) * PANE_ROW_STEP, x1 - GEAR_W - 18f, r1 + (skillK - 1) * PANE_ROW_STEP + 100f), onPaper = true)
        if (!m.combat) {                                                    // test 1666: a finger's press on the Press / Hold row
            if (isDown(DOWN_ROW_PRESS)) pressRowRect(m, sl, w)?.let { rowTint(c, it) }
            if (isDown(DOWN_ROW_HOLD)) holdRowRect(m, sl, w)?.let { rowTint(c, it) }
        }
        UiKit.spell(c, pressIcon, x0 + 8f, r1 + 8f, 80f, if (pressLevel) UiKit.Spell.LEVEL else UiKit.Spell.KNOWN, rank = pressRank)
        val pressWord = Tr.t("Press")
        c.drawText(pressWord, x0 + 112f, r1 + 34f, pl)
        if (fightTab && entry != null) swords(c, x0 + 112f + pl.measureText(pressWord) + 22f, r1 + 26f, 28f)
        c.drawText(TextUtils.ellipsize(Tr.t(pressName), TextPaint(ps), x1 - x0 - 128f - (if (gears.any { it.first == DOWN_GEAR_PRESS }) GEAR_W else 0f), TextUtils.TruncateAt.END).toString(), x0 + 112f, r1 + 80f, ps)
        // HOLD: its hold spell (an empty row when none), or the line while hold to cast is not available
        val r2 = r1 + PANE_ROW_STEP
        if (holdOn(m) && PadMapModel.holdable(sl)) {                      // (an empty button: no Hold row, no Bind hold)
            val hr = sl?.holdOf(fightTab)                                   // PER TAB: this tab's own hold (the user on 1528)
            UiKit.spell(c, hr?.let { Icons.get(it.icon) }, x0 + 8f, r2 + 8f, 80f, UiKit.Spell.KNOWN, rank = SpellRanks.of(hr?.spellId))
            // feat/button-modes: the place's own settings (the chips under the row); a double tap's row says so, no fill hint
            val md = modeNow(sl, fightTab)
            val holdWord = if (md?.dt == true) Tr.t("Double tap") else Tr.t("Hold")
            c.drawText(holdWord, x0 + 112f, r2 + 34f, pl)
            val markX = x0 + 112f + pl.measureText(holdWord) + 22f
            if (md?.dt != true) HoldArt.mark(c, markX, r2 + 26f, 11f, HOLD_MARK)      // (no ring to fill on a double tap)
            // round 1533: the fire point ("0.7 s, casts when full": the hold spell casts the moment the ring fills, while still held);
            // the int/1533 review: fitted into the pane (es / fr ran past the view's edge, cut mid-word; en over the page margin) -
            // after the mark while it fits there, else on its own line under the hold spell's name (feat/button-modes: not under
            // the chips - their time says it)
            if (md?.dt != true) {
                val word = if (md?.hn != null) ButtonModes.timeWord(md, CastSettings.holdTime.ticks) else HoldCast.holdWord()
                val hint = holdHint(Tr.t(HOLD_POINT.replace("%s", word)), pd, pl.measureText(holdWord), if (gears.any { it.first == DOWN_GEAR_HOLD }) w - GEAR_W else w)   // (clear of the gear)
                c.drawText(hint.text, hint.x, r2 + hint.dy, Paint(pd).apply { textSize = hint.size })
            }
            if (hr != null) c.drawText(TextUtils.ellipsize(Tr.t(hr.name), TextPaint(ps), x1 - x0 - 128f - (if (gears.any { it.first == DOWN_GEAR_HOLD }) GEAR_W else 0f), TextUtils.TruncateAt.END).toString(), x0 + 112f, r2 + 80f, ps)
        }
        // p74 (the user on test 1642: "if somthing is bount to B I want it to vcery clearly show the alt skill as back to home and cant be
        // changed"): B bound on the In combat tab - its Hold row: the red Home swirl, "Back to Home"
        // (p78: the lock is gone - the row names B's Back as set, its gear changes it)
        if (sl?.pos == 7 && fightTab && shown() == 1 && entry != null) {
            val hb = HoldArt.bBackIcon()
            UiKit.spell(c, hb, x0 + 8f, r2 + 8f, 80f, UiKit.Spell.KNOWN)
            // PadMap m242 / p78 (the user, 2026-12-14: "I want to be able to change the B buttons back from hold to double tap as an
            // option"): the row names B's Back as set - Hold or Double tap (its gear's page sets it; the Back itself stays)
            val holdWord = Tr.t(if (modeNow(sl, true)?.dt == true) "Double tap" else "Hold")
            c.drawText(holdWord, x0 + 112f, r2 + 34f, pl)
            c.drawText(Tr.t(B_BACK_HOME), x0 + 112f, r2 + 80f, ps)
            val bg = bGearHint(Tr.t(B_BACK_GEAR), pd, w)                    // (the review of 1668: es / fr shrink to fit, not cut)
            c.drawText(bg.text, bg.x, r2 + bg.dy, Paint(pd).apply { textSize = bg.size })
        }
        drawSwapRow(c, m, sl, w)                                            // p75 / p76: the In melee row (the In combat tab's)
        drawGears(c, m, sl, gears)
        // the red line over the buttons: a note (a refusal, a fight), else a real problem of a base face
        val act = actRect(w, h)
        val filled = sl != null && sl.kind != PadMapModel.Kind.NONE && !fixed
        val holdBtn = holdButtonShown(m)
        val above = if (filled) moveAt(w, h).top else if (holdBtn) holdRect(m, w, h).top else act.top
        val problem = if (face && (fightTab || sl?.fight != null)) when {
            m.faceRefused -> "Fight buttons unavailable: the game is not taking key changes right now"
            PadMapModel.faceUnbound(m, sl) -> "The game has no key on ${buttonWord(pos)} now: check the game's controller keys"
            else -> null
        } else null
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat && (!fixed || face)) COMBAT
            else if (sl?.taken == true) "The game keeps this key" else problem ?: unlearnedForm(m, sl)?.let { UNLEARNED_BIND.replace("%s", it.name) }
        note?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            val rn = redNote(Tr.t(it), pw, w)                                // (the 1670 review: fitted to the pane, not spilt over the fold)
            c.drawText(rn.text, act.centerX(), above - 22f, Paint(pw).apply { textSize = rn.size })
        }
        // the buttons: Y Hold spell / Change hold, X Move, A Change (the kit's red buttons, one size)
        padPane(m)?.let { pp -> drawPadPane(c, m, sl, pp, w, h); return }
        val gHold: String? = null; val gMove: String? = null; val gBind: String? = null      // the touch set: no pad glyphs
        if (holdBtn) padBtn(c, holdRect(m, w, h), if (dtHere()) HOLD_BIND_DT else HOLD_BIND, gHold, when {
            m.combat -> UiKit.Button.DISABLED; isDown(DOWN_HOLD) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        val moveOff = touchMoveOff(m, sl)
        if (filled) padBtn(c, moveAt(w, h), "Move", gMove, when {
            moveOff -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        val canChange = if (face && fightTab) !m.combat else !fixed && (sl?.storage != null || formBindable(sl)) && !m.combat && !(fightTab && m.paused)
        if (!fixed || (face && fightTab)) padBtn(c, act, if (fightTab) "Bind combat spell" else "Bind", gBind, when {
            !canChange || !changeHere() -> UiKit.Button.DISABLED
            isDown(DOWN_CHANGE) -> UiKit.Button.DOWN
            else -> UiKit.Button.UP
        })
    }

    /** the touch set's Move off (drawn DISABLED): a fight, a binding, or no bar slot - but the 1667 review: a chosen form's own In combat
     *  entry has none (storage null), yet PadTabCtl's carryStart carries it (p65: the carry names the form) - lit, as X's Move is
     *  (xMovable); a tap always sent the carry */
    private fun touchMoveOff(m: PadMapModel.Map, sl: PadMapModel.Slot?): Boolean {
        val formOwn = view == "combat" && sl?.kind == PadMapModel.Kind.COMBAT && sl.storage == null && sl.stick == null
        return m.combat || (sl?.storage == null && !formOwn) || sl?.kind == PadMapModel.Kind.BIND
    }
    /** test 1669 (the user, 2026-12-14: "finish those other things and include them too"; MELEE_SET_PLAN's "Not in this build": "On touch,
     *  a chosen form's own In combat entry cannot be bound (its Bind is off); the pad's A can"): a chosen form's own place on the In
     *  combat tab (its own entry, or none yet - no bar slot of its own: storage null) binds by touch as the pad's A does - Bind and its
     *  Press row send Book's page-4 code 2 ([fingerChooser]: PadTabCtl's chooseOpen runs bindMain, the A that opens the chooser on the
     *  place with the form named; out of combat only, as every bind). Only while the room holds the controller (chooseOpen needs it);
     *  never B on the bare set (the game's Back), a stick, a binding or a base face */
    private fun formBindable(sl: PadMapModel.Slot?): Boolean =
        sl != null && ctl?.on == true && view == "combat" && formNow() != null && sl.storage == null && sl.stick == null &&
            (sl.kind == PadMapModel.Kind.COMBAT || sl.kind == PadMapModel.Kind.NONE) && !(shown() == 1 && pos == 7)
    /** issue 705's follow-up (the 12-14 review: "on the Out of combat tab, a stance whose bar was never learned stays grey with only the
     *  small 'Shift into X once' note"): the Out of combat tab with a stance / form chosen whose own bar the game has never shown (PadMap
     *  m57: no slots known until the player has been in it once) - the set the stance bar lies over has no bar slot there, so Bind is off;
     *  the form it is ([UNLEARNED_BIND] says why on the red line over Bind, the touch set's and the pad's pane alike), null anywhere else */
    private fun unlearnedForm(m: PadMapModel.Map, sl: PadMapModel.Slot?): PadMapModel.Form? {
        if (view != "normal" || sl == null || sl.kind == PadMapModel.Kind.FIXED || sl.storage != null || stickHere()) return null
        val st = m.stance ?: return null
        if (st.page != page() || st.set != shown()) return null
        val fo = m.forms.firstOrNull { it.id == (ctl?.form ?: 0) } ?: return null
        return fo.takeIf { !it.bar }
    }
    /** (tests) the reason the red line over Bind gives now for an unlearned stance's place (issue 705), null none */
    fun unlearnedBindNote(): String? = map?.let { m -> unlearnedForm(m, slotOf(m, shown(), pos))?.let { UNLEARNED_BIND.replace("%s", it.name) } }
    /** (tests) the touch set's Bind lit now */
    fun touchBindLit(): Boolean = map?.let { m ->
        val sl = slotOf(m, shown(), pos); val fixed = sl?.kind == PadMapModel.Kind.FIXED
        !fixed && (sl?.storage != null || formBindable(sl)) && !m.combat && !(view == "combat" && m.paused) && changeHere()
    } == true
    /** (tests) the touch set's Move lit now */
    fun touchMoveLit(): Boolean = map?.let { m -> !touchMoveOff(m, slotOf(m, shown(), pos)) } == true

    /** p74b (the user on test 1643: "The bind or move glyphs above the buttons is redundant also the hind combat spell button under at the
     *  bottom seems redundant. I just wanted it to say select and have the a glyph and then disappear and show the other two when
     *  highlighting an ability and not the settings"): while the pad leads ([padLed]) the pane's buttons follow its cursor - on the
     *  buttons "Select" (A) and, p76 (the user, 2026-12-13: "move the move button out of that menu and above the select button before
     *  pressing A and put it on x"), "Move" (X) above it; on a skill Bind (A); on a gear / its page none; a finger brings the touch set
     *  back */
    private var padLed = false
    private fun padPane(m: PadMapModel.Map): Int? {
        val k = ctl?.takeIf { it.on && padLed } ?: return null
        if (carryNow() != null || chooserList() != null || talkKind() != TALK_NONE || toolAt(shown(), pos) != null || !holdHere(m)) return null
        return when (k.focus) { "buttons" -> PP_SELECT; "skills" -> PP_SKILL; "modes", "sheet" -> PP_GEAR; else -> null }
    }
    /** p76: X on the button picks it up now - what PadTabCtl's carryStart carries, the same rule: something of its own on the tab on
     *  show (the In combat tab: its In combat entry, p65 - a chosen form's own entry too, which has no bar slot of its own: the carry
     *  names the form), never an empty place, a base face, a binding, a stick or the toolbar's place. The 1667 review: a form's entry
     *  was refused here (no storage) while the add-on carried it; and only from an add-on with X = Move ([xMoveOn]) */
    private fun xMovable(sl: PadMapModel.Slot?): Boolean =
        xMoveOn() && sl != null && sl.stick == null && toolAt(shown(), pos) == null && sl.kind != PadMapModel.Kind.NONE &&
            sl.kind != PadMapModel.Kind.FIXED && sl.kind != PadMapModel.Kind.BIND && (view != "combat" || sl.kind == PadMapModel.Kind.COMBAT)
    /** the 1667 review: X = Move on the buttons is PadTabCtl p76's (the user, 2026-12-13: "move the move button out of that menu and
     *  above the select button before pressing A and put it on x"); an older add-on's X there does nothing (p74 dropped the buttons'
     *  X / Y), so its pane keeps Select alone and X predicts nothing */
    private fun xMoveOn(): Boolean = (ctl?.cv ?: 0) >= 76
    /** p74b: the pad's pane buttons ([padPane] not null) */
    private fun drawPadPane(c: Canvas, m: PadMapModel.Map, sl: PadMapModel.Slot?, pp: Int, w: Float, h: Float) {
        val act = actRect(w, h)
        when (pp) {
            PP_SELECT -> {
                // p76: X Move over A Select (the user: "above the select button before pressing A and put it on x")
                if (xMovable(sl)) UiKit.button(c, moveRect(w, h), "Move", glyph(5), when {
                    m.combat -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
                UiKit.button(c, act, "Select", glyph(8), if (isDown(DOWN_SELECT)) UiKit.Button.DOWN else UiKit.Button.UP)
            }
            PP_SKILL -> {
                val k = ctl?.krow ?: 1
                if (k == 3) { if (swapRowShown(m, sl)) UiKit.button(c, act, "Bind", glyph(8), when {          // p75: the In melee row's chooser
                    m.combat -> UiKit.Button.DISABLED; isDown(DOWN_SWAP) -> UiKit.Button.DOWN; else -> UiKit.Button.UP }) }
                else if (k == 2) { if (sl?.pos != 7) UiKit.button(c, act, "Bind", glyph(8), when {
                    m.combat -> UiKit.Button.DISABLED; isDown(DOWN_HOLD) -> UiKit.Button.DOWN; else -> UiKit.Button.UP }) }
                else {
                    val fixed = sl?.kind == PadMapModel.Kind.FIXED
                    val face = PadMapModel.isFace(sl)
                    val canChange = if (face && view == "combat") !m.combat else !fixed && (sl?.storage != null || formBindable(sl)) && !m.combat && !(view == "combat" && m.paused)
                    if (!fixed || (face && view == "combat")) UiKit.button(c, act, "Bind", glyph(8), when {
                        !canChange -> UiKit.Button.DISABLED; isDown(DOWN_CHANGE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
                }
            }
        }
    }
    /** p74b: a finger on the pad's pane buttons (what [drawPadPane] shows) */
    private fun padPaneAt(m: PadMapModel.Map, pp: Int, x: Float, y: Float, w: Float, h: Float): Int {
        val sl = slotOf(m, shown(), pos)
        if (pp == PP_SELECT) return when {
            actRect(w, h).contains(x, y) -> DOWN_SELECT
            moveRect(w, h).contains(x, y) && xMovable(sl) && !m.combat -> DOWN_MOVE                // p76: X Move
            else -> DOWN_NONE
        }
        if (pp != PP_SKILL) return DOWN_NONE
        if (actRect(w, h).contains(x, y)) return when {
            m.combat -> DOWN_NONE
            ctl?.krow == 3 -> if (swapRowShown(m, sl)) DOWN_SWAP else DOWN_NONE                  // p75
            ctl?.krow == 2 -> if (sl?.pos == 7 || !holdButtonShown(m)) DOWN_NONE else DOWN_HOLD
            else -> DOWN_CHANGE
        }
        return DOWN_NONE
    }

    /** p74: a pane button with the pad's glyph where the pad does it now, plain where it does not */
    private fun padBtn(c: Canvas, r: RectF, label: String, g: String?, state: UiKit.Button) =
        if (g != null) UiKit.button(c, r, label, g, state) else UiKit.button(c, r, Tr.t(label), state)
    /** p56 (Mock C3): a Party mode slot's spell casts on Party mode's pick: the line, then the party as plates (class icon, name in its
     *  class colour), the pick lit gold; you alone with no party */
    private fun drawPickList(c: Canvas, x0: Float, x1: Float, y0: Float) {
        val ph = UiKit.inkPaint(26f)
        c.drawText(Tr.t("Casts on your pick"), x0 + 8f, y0 + 6f - ph.ascent(), ph)
        val p = PartyModel.live.party ?: return
        val rows = p.view.take(5)
        val pick = (p.box ?: 1) - 1
        for ((i, mb) in rows.withIndex()) {
            val r = RectF(x0, y0 + 48f + i * 50f, x1, y0 + 48f + i * 50f + 44f)
            c.drawRoundRect(r, 8f, 8f, PPLATE)
            UiKit.tex("classicon_" + mb.c.lowercase())?.let { c.drawBitmap(it, null, RectF(r.left + 6f, r.top + 4f, r.left + 42f, r.bottom - 4f), PBMP) }
            val pn = UiKit.bodyPaint(26f, Theme.classColourOf(mb.c))
            c.drawText(mb.n, r.left + 54f, r.centerY() - (pn.ascent() + pn.descent()) / 2f, pn)       // a player's name: never Tr.t
            if (i == pick && p.onLive) UiKit.focus(c, r, onPaper = true)
        }
    }

    /** what a carry shows: the carried button's picture */
    private fun carryIcon(m: PadMapModel.Map, carry: PadMapModel.Carry) = viewIcon(m, at(m, carry.set, carry.pos), carry.pos)

    /** p9 CARRYING (UI Art's ctl_move): what moves, from where; what goes back on a swap; A Place (or Swap), B Cancel */
    private fun drawMoveRight(c: Canvas, m: PadMapModel.Map, s: Int, carry: PadMapModel.Carry, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val pt = UiKit.inkPaint(40f, heading = true)
        c.drawText(Tr.t("Move"), x0 + 8f, top + 30f - pt.ascent() - 4f, pt)
        val src = at(m, carry.set, carry.pos)
        val under = at(m, s, pos)
        val same = carry.set == s && carry.pos == pos
        val swap = !same && under != null && under.kind != PadMapModel.Kind.NONE && under.kind != PadMapModel.Kind.FIXED
        val pl = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }
        val ps = UiKit.inkPaint(30f)
        val rows = mutableListOf(Triple(carryIcon(m, carry), nameOf(m, src), "from " + comboWord(carry.set, carry.pos)))
        if (swap) rows += Triple(viewIcon(m, under, pos), nameOf(m, under), "goes to " + comboWord(carry.set, carry.pos))
        for ((k, row) in rows.withIndex()) {
            val y = top + 96f + k * 100f
            UiKit.spell(c, row.first, x0 + 8f, y + 8f, 72f, UiKit.Spell.KNOWN)
            c.drawText(Tr.t(TextUtils.ellipsize(row.second, TextPaint(ps), x1 - x0 - 110f, TextUtils.TruncateAt.END).toString()), x0 + 100f, y + 38f, ps)
            c.drawText(Tr.t(row.third), x0 + 100f, y + 70f, pl)
        }
        val help = when {
            same -> "Choose the button it goes on."
            under?.kind == PadMapModel.Kind.FIXED -> "The game keeps that button for itself: choose another."
            swap -> "The two swap places."
            else -> "On an empty button it just moves."
        }
        val pd = TextPaint(UiKit.inkPaint(23f))
        val lay = StaticLayout.Builder.obtain(Tr.span(help), 0, Tr.span(help).length, pd, (x1 - x0 - 16f).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setMaxLines(3).build()
        c.save(); c.translate(x0 + 8f, top + 316f); lay.draw(c); c.restore()
        flash?.takeIf { SystemClock.uptimeMillis() < flashUntil }?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), actRect(w, h).centerX(), moveRect(w, h).top - 26f, pw)
        }
        UiKit.button(c, moveRect(w, h), "Cancel", glyph(7), if (isDown(DOWN_CANCEL)) UiKit.Button.DOWN else UiKit.Button.UP)
        UiKit.button(c, actRect(w, h), if (swap) "Swap" else "Place", glyph(8), when {
            m.combat || same || under?.kind == PadMapModel.Kind.FIXED || toolAt(s, pos) != null -> UiKit.Button.DISABLED   // p34
            isDown(DOWN_PLACE) -> UiKit.Button.DOWN
            else -> UiKit.Button.UP
        })
    }

    /** UI Art's combat right page: the spell of the view, "ZR + Up, in combat", then In combat / Otherwise and the macro that makes it */
    private fun drawCombatRight(c: Canvas, m: PadMapModel.Map, s: Int, sl: PadMapModel.Slot?, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f; val top = 188f
        val inCombat = view == "combat"
        val isCombat = sl?.kind == PadMapModel.Kind.COMBAT
        val fixed = sl?.kind == PadMapModel.Kind.FIXED
        val face = PadMapModel.isFace(sl)
        val fight = if (face) sl!!.fight else null
        val ref = if (isCombat) (if (inCombat) sl!!.combat else sl!!.otherwise) else null
        val bigIcon = when { isCombat -> ref?.let { Icons.get(it.icon) }; inCombat && fight != null -> Icons.get(fight.icon); else -> iconOf(m, sl, pos) }
        val bigRank = when { isCombat -> SpellRanks.of(ref?.spellId); inCombat && fight != null -> SpellRanks.of(fight.spellId); else -> slotRank(m, sl) }
        UiKit.spell(c, bigIcon, x0 + 36f, top + 16f, 96f, if (fixed && !(inCombat && fight != null)) UiKit.Spell.LEVEL else UiKit.Spell.KNOWN, rank = bigRank)
        val name = when { isCombat -> ref?.name ?: "Nothing"; inCombat && fight != null -> fight.name; else -> nameOf(m, sl) }
        val nameLeft = x0 + 158f; val nameW = x1 - nameLeft
        val pn = UiKit.inkPaint(40f, heading = true)
        while (pn.textSize > 28f && pn.measureText(name) > nameW) pn.textSize -= 1f
        // one line when it fits; else two (the game's long words, "Interact With Target"), as the normal page does
        var nameH = pn.textSize
        if (pn.measureText(name) <= nameW) c.drawText(Tr.t(name), nameLeft, top + 30f - pn.ascent() - 4f, pn)
        else {
            val lay = StaticLayout.Builder.obtain(Tr.span(name), 0, Tr.span(name).length, TextPaint(pn), nameW.toInt().coerceAtLeast(1))
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
            c.save(); c.translate(nameLeft, top + 30f - 4f); lay.draw(c); c.restore()
            nameH = lay.height - 4f
        }
        // "ZR + Up, in combat" (UI Art's words: the D-pad's short names here, the line set smaller to fit; the help says what stays)
        val dim = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        val shortButton = if (pos <= 4) arrayOf("Left", "Up", "Right", "Down")[pos - 1] else buttonWord(pos)
        val sub = (if (s == 1) "" else setWord(s) + " + ") + shortButton + ", " + (if (inCombat) "in combat" else "out of combat")
        while (dim.measureText(sub) > nameW && dim.textSize > 18f) dim.textSize -= 1f
        c.drawText(Tr.t(TextUtils.ellipsize(sub, TextPaint(dim), nameW, TextUtils.TruncateAt.END).toString()), x0 + 160f, top + 34f + nameH + 24f, dim)
        UiKit.tex("book_divider")?.let { c.drawBitmap(it, null, RectF(x0, top + 150f, x1, top + 161f), PBMP) }
        if (inCombat) { drawFightBody(c, m, sl, w, h); return }           // m146: no Otherwise row on the In combat tab (the user's ruling)
        val pd = TextPaint(UiKit.inkPaint(23f))
        if (face && fight != null) {
            // In combat: the fight spell / Otherwise: the game's own (Jump), its picture
            val pl = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }
            val ps = UiKit.inkPaint(30f)
            for (k in 0..1) {
                val y = top + 186f + k * 96f
                val label = if (k == 0) "In combat" else "Otherwise"
                UiKit.spell(c, if (k == 0) Icons.get(fight.icon) else iconOf(m, sl, pos), x0 + 8f, y + 8f, 64f,
                    if (k == 0) UiKit.Spell.KNOWN else UiKit.Spell.LEVEL, rank = if (k == 0) SpellRanks.of(fight.spellId) else null)
                c.drawText(Tr.t(label), x0 + 92f, y + 28f, pl)
                if (k == 0) swords(c, x0 + 92f + pl.measureText(label) + 22f, y + 20f, 28f)
                val word = if (k == 0) fight.name else nameOf(m, sl)
                c.drawText(Tr.t(TextUtils.ellipsize(word, TextPaint(ps), x1 - x0 - 100f, TextUtils.TruncateAt.END).toString()), x0 + 92f, y + 66f, ps)
            }
            // m43 (the user 2026-10-09: "the description under the spell in the combat tab feels unnecessary and confusing"): no
            // description; only a real problem is said (m16: the game refusing key changes; no key on the button)
            val why = when {
                m.faceRefused -> "Fight buttons unavailable: the game is not taking key changes right now, so ${buttonWord(pos)} stays ${nameOf(m, sl)} in fights."
                PadMapModel.faceUnbound(m, sl) -> "The game has no key on ${buttonWord(pos)} now, so this spell will not cast. Check the game's controller keys."
                else -> null
            }
            why?.let {
                val prose = StaticLayout.Builder.obtain(Tr.span(it), 0, Tr.span(it).length, pd, (x1 - x0 - 16f).toInt().coerceAtLeast(1))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setMaxLines(3).build()
                c.save(); c.translate(x0 + 8f, top + 386f); prose.draw(c); c.restore()
            }
        } else if (isCombat) {
            // the two lines: In combat / Otherwise, each with its spell
            val pl = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }
            val ps = UiKit.inkPaint(30f)
            for ((k, row) in listOf("In combat" to sl!!.combat, "Otherwise" to sl.otherwise).withIndex()) {
                val y = top + 186f + k * 96f
                UiKit.spell(c, row.second?.let { Icons.get(it.icon) }, x0 + 8f, y + 8f, 64f, UiKit.Spell.KNOWN, rank = SpellRanks.of(row.second?.spellId))
                c.drawText(Tr.t(row.first), x0 + 92f, y + 28f, pl)
                if (k == 0) swords(c, x0 + 92f + pl.measureText(row.first) + 22f, y + 20f, 28f)
                c.drawText(Tr.t(TextUtils.ellipsize(row.second?.name ?: "Nothing", TextPaint(ps), x1 - x0 - 100f, TextUtils.TruncateAt.END).toString()),
                    x0 + 92f, y + 66f, ps)
            }
            // m43: the two rows say it all (no description); the plain D-pad under the DS toolbar is refused when chosen
            // m188 SHOW WHAT'S ON TOP: the In combat entry over the player's own macro is said (the user: "In combat wins")
            PadMapModel.overMacro(sl)?.let { drawOverLine(c, it, x0, x1, top + 386f) }
        }
        // m43: any other button: no description under the spell (the user 2026-10-09)
        val act = actRect(w, h)
        val filled = sl != null && sl.kind != PadMapModel.Kind.NONE && !fixed
        val above = if (filled) moveRect(w, h).top else act.top
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat && (!fixed || face)) COMBAT else null
        note?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), act.centerX(), above - 64f, pw)
        }
        // m32: any button takes a combat spell (no "spell first" gate any more)
        val canChange = if (face) inCombat && !m.combat else !fixed && sl?.storage != null && !m.combat && !m.paused   // m40
        if (filled) UiKit.button(c, moveRect(w, h), "Move", glyph(5), when {
            m.combat || sl?.storage == null -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        if (!fixed || (face && inCombat)) UiKit.button(c, act, if (inCombat) "Bind combat spell" else "Bind", glyph(8), when {
            !canChange || !changeHere() -> UiKit.Button.DISABLED
            isDown(DOWN_CHANGE) -> UiKit.Button.DOWN
            else -> UiKit.Button.UP
        })
    }

    // ---------------------------------------------------------------- the In combat tab's right page
    // m160 (the user, 2026-11-13: "Lets scrap the smart ranged attack"): m146's Smart Range plate and its Melee / Range halves are gone;
    // the page keeps m146's ruling of 2026-11-12 ("remove the "Otherwise spell""): the header, then the assigned spell's one row

    /** under the header: the assigned spell's row (no Otherwise row) and Move / Change combat spell */
    private fun drawFightBody(c: Canvas, m: PadMapModel.Map, sl: PadMapModel.Slot?, w: Float, h: Float) {
        val x0 = SPLIT + 40f; val x1 = w - 56f
        val face = PadMapModel.isFace(sl)
        val fixed = sl?.kind == PadMapModel.Kind.FIXED
        val entry = PadMapModel.fightRef(sl)
        entry?.let { e ->
            val y = FIGHT_ROW_Y
            val pl = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }
            val ps = UiKit.inkPaint(30f)
            UiKit.spell(c, Icons.get(e.icon), x0 + 8f, y + 8f, 64f, UiKit.Spell.KNOWN, rank = SpellRanks.of(e.spellId))
            val label = Tr.t("In combat")
            c.drawText(label, x0 + 92f, y + 28f, pl)
            swords(c, x0 + 92f + pl.measureText(label) + 22f, y + 20f, 28f)
            c.drawText(TextUtils.ellipsize(Tr.t(e.name), TextPaint(ps), x1 - x0 - 100f, TextUtils.TruncateAt.END).toString(), x0 + 92f, y + 66f, ps)
        }
        // m147 (review): a base X / Y / A's real problem is still said here (m16 / m43: the game refusing key changes; no key on the
        // button), under the row and clear of the note over Move / Change
        val why = if (face && entry != null) when {
            m.faceRefused -> "Fight buttons unavailable: the game is not taking key changes right now, so ${buttonWord(pos)} stays ${nameOf(m, sl)} in fights."
            PadMapModel.faceUnbound(m, sl) -> "The game has no key on ${buttonWord(pos)} now, so this spell will not cast. Check the game's controller keys."
            else -> null
        } else null
        why?.let {
            val pd = TextPaint(UiKit.inkPaint(22f))
            val prose = StaticLayout.Builder.obtain(Tr.span(it), 0, Tr.span(it).length, pd, (x1 - x0 - 16f).toInt().coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END).build()
            c.save(); c.translate(x0 + 8f, FIGHT_ROW_Y + 94f); prose.draw(c); c.restore()
        }
        // m188 SHOW WHAT'S ON TOP: this entry casts over the player's own macro in fights (a face's problem line keeps its place)
        val over = if (why == null) PadMapModel.overMacro(sl) else null
        over?.let { drawOverLine(c, it, x0, x1, FIGHT_ROW_Y + 94f) }
        val act = actRect(w, h)
        val moveShown = sl != null && sl.kind != PadMapModel.Kind.NONE && !fixed
        val above = if (moveShown) moveRect(w, h).top else act.top
        val note = flash?.takeIf { SystemClock.uptimeMillis() < flashUntil } ?: if (m.combat && (!fixed || face)) COMBAT else null
        note?.let {
            val pw = UiKit.inkPaint(24f).apply { color = Color.rgb(150, 30, 20); textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(it), act.centerX(), above - (if (why != null || over != null) 14f else 40f), pw)
        }
        // m32: any button takes a combat spell (no "spell first" gate any more)
        val canChange = if (face) !m.combat else !fixed && sl?.storage != null && !m.combat && !m.paused   // m40
        if (moveShown) UiKit.button(c, moveRect(w, h), "Move", glyph(5), when {
            m.combat || sl?.storage == null -> UiKit.Button.DISABLED; isDown(DOWN_MOVE) -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        if (!fixed || face) UiKit.button(c, act, "Bind combat spell", glyph(8), when {
            !canChange || !changeHere() -> UiKit.Button.DISABLED
            isDown(DOWN_CHANGE) -> UiKit.Button.DOWN
            else -> UiKit.Button.UP
        })
    }

    /** p58: what the chooser shows now - the tab on show, its rows, grid or list, the list's view and every row's box in it */
    private class Lay(val shown: String, val rows: List<Thing>, val grid: Boolean, val view: RectF, val boxes: List<ChooserGrid.Box>,
                      val pin: Thing?, val sections: Boolean = false)
    private fun chooserLay(m: PadMapModel.Map, book: SpellsModel.Book?, list: String, w: Float, h: Float): Lay {
        val box = chooserBox(w, h)
        val inner = RectF(box.left + 10f, box.top + 10f, box.right - 10f, box.bottom - 10f)      // UiKit.menu's inside
        val shown = mergedList(if (list == "dstool") "extra" else list).let { if (wholeList(it) && onlySpells(m)) "spells" else it }
        val rows = rowsOf(list, book, m)
        val sections = shown == "general" && merged()                       // p70: General's folding sections, each an icon grid
        val grid = !sections && shown in ChooserTabs.GRID_TABS
        val pin = pinned(m)
        val view = RectF(inner.left, listTop(box), inner.right, listBottom(box, pin != null))
        val heads = rows.map { it is Thing.Cat }
        val boxes = when {
            sections -> ChooserGrid.sections(heads, view.width())
            grid -> ChooserGrid.grid(rows.size, view.width())
            else -> ChooserGrid.list(heads, view.width())
        }
        return Lay(shown, rows, grid, view, boxes, pin, sections)
    }

    private fun drawChooser(c: Canvas, m: PadMapModel.Map, book: SpellsModel.Book?, s: Int, list: String, w: Float, h: Float) {
        c.drawRect(SPLIT + 2f, 158f, w - 8f, h - 4f, PFILL)
        val box = chooserBox(w, h)
        val inner = UiKit.menu(c, box, solid = true)
        val lay = chooserLay(m, book, list, w, h)
        val rows = lay.rows
        val keys = chooserTabs(m)
        val cur = keys.indexOf(lay.shown).coerceAtLeast(0)
        val cc = ctlChooser()
        val ccTabs = cc?.tabs == true
        val sel = cc?.id?.takeIf { !ccTabs && cTabWant == null }              // p11: ONE gold box: on the tab row the rows show none
        val selThing = sel?.let { id -> rows.firstOrNull { idOf(it) == id } ?: lay.pin?.takeIf { idOf(it) == id } }
        // p58 THE HEADER LINE (the user: "the spell Icon matchs the spell and so we can put the name above the tabs"): the highlighted
        // thing's name (the game's own words, untranslated) and its rank while ranks show; nothing highlighted = the open tab's word, dim
        drawChooserHead(c, box, inner, selThing, lay.shown)
        // p11 / p14: the tabs, the game's SMALL ICON tabs (UI Art: the book's own language), each square in its slot (p39)
        val classIcon = book?.lines?.firstOrNull { it.index == 1 }?.let { Icons.get(it.icon) }
        // PadTabCtl p66: room for the L / R glyphs at the row's ends (LR_END each, inside the menu: the tabs a little smaller), whether
        // they show or not, so the tabs never change size when a finger's chooser becomes the controller's
        val tr = cGaps.row(keys.size, inner.left + 8f - UiKit.TAB_END_W + LR_END, inner.right - 8f + UiKit.TAB_END_W - LR_END, box.top + TABS_TOP,
            84f, 84f, cur, host)
            .map { PadDiamonds.rect(ChooserTabs.square(it.left, it.top, it.right, it.bottom)) }
        for (i in keys.indices) {
            val icon = when (keys[i]) {
                "spells" -> UiKit.tex("ricon_spellbook"); "general" -> classIcon
                "professions" -> UiKit.tex("ricon_professions")
                "macros" -> UiKit.tex("ricon_macros") ?: Icons.get(MACRO_ICON)       // p58: the Macros room's own, else the game's macro "?"
                // p67: the pause wheel's Collections picture (the game's mount journal lives there), else the first mount's own icon
                "mounts" -> UiKit.tex("ricon_collections") ?: m.mounts.firstOrNull()?.let { Icons.get(it.icon) }
                else -> UiKit.tex("ricon_controller")
            }
            UiKit.smallTab(c, tr[i], icon, i == cur, cursor = ccTabs && i == cur)
        }
        // PadTabCtl p66 (the user on test 1550, 2026-12-01: "when binding a spell L and R should shift to the new bottom tabs until a
        // spell is selected, after leaving that menu then it can return to the top tabs"): while the controller's chooser is open LB / RB
        // step THESE tabs, so the L / R glyphs stand at this row's ends (ControllerView leaves them off the situations' row meanwhile)
        if (lrOnChooser()) UiKit.tabEnds(c, tr.first(), tr.last(), room = LR_END, size = LR_END - 2f)
        // the game's gold arrows beside the open tab: D-pad Left / Right page these tabs too (PadTabCtl p30; p58: past a grid row's end
        // too). Dimmer while the cursor is down in the list
        UiKit.moveArrows(c, tr[cur], left = cur > 0, right = cur < keys.size - 1, alpha = if (ccTabs) 255 else 150, words = false)

        val view = lay.view
        val content = ChooserGrid.height(lay.boxes)
        scrollMax = maxOf(0f, content - view.height())
        // the controller's place, kept in sight when it moves (AhSellGrid.follow: as little as possible)
        if (cc != null && sel != lastCtlRow) {
            val i = rows.indexOfFirst { idOf(it) == sel }
            if (i >= 0) scroll = ChooserGrid.follow(lay.boxes[i], scroll, view.height())
        }
        lastCtlRow = sel
        scroll = scroll.coerceIn(0f, scrollMax)
        val dim = m.combat
        c.save(); c.clipRect(view)
        var curBox: RectF? = null
        for ((i, t) in rows.withIndex()) {
            val b = lay.boxes[i]
            val rr = RectF(view.left + b.left, view.top + b.top - scroll, view.left + b.right, view.top + b.bottom - scroll)
            if (rr.bottom < view.top || rr.top > view.bottom) continue
            val on = sel != null && idOf(t) == sel
            when {
                lay.grid || (lay.sections && t !is Thing.Cat) -> { drawTile(c, rr, t, dim); if (on) curBox = rr }
                t is Thing.Cat -> drawCat(c, rr, t, on)
                else -> {
                    val made = t is Thing.Command && t.c.made
                    UiKit.menuRow(c, rr, thingName(t), on, enabled = !dim && (t !is Thing.Binding || bindWhy(m) == null),
                        mark = if (made) "icon_check" else null, size = ROW_TEXT)
                    val icon = thingIcon(t)
                    val ir = RectF(rr.left + 18f, rr.centerY() - 30f, rr.left + 78f, rr.centerY() + 30f)
                    icon?.let {
                        PBMP.alpha = if (dim) 110 else 255
                        c.drawBitmap(it, null, ir, PBMP)
                        PBMP.alpha = 255
                    }
                }
            }
        }
        curBox?.let { UiKit.slotFocus(c, it) }                             // the AH Sell grid's gold box, over its neighbours
        c.restore()
        if (rows.isEmpty()) {
            val p = UiKit.bodyPaint(28f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(when (lay.shown) { "extra" -> "No commands"; "macros" -> "No macros yet"; else -> "No spell to put on a button yet" }),
                box.centerX(), view.top + 60f, p)
        }
        val pin = lay.pin
        if (pin != null) {
            val ct = clearTop(box)
            UiKit.divider(c, inner.left + 16f, ct - 4f, inner.right - 16f, ct - 4f)
            UiKit.menuRow(c, RectF(inner.left, ct, inner.right, ct + ROW_H), clearWord(pin), sel == idOf(pin), Theme.unusable,
                art = "icon_redx", enabled = !dim, size = ROW_TEXT)
        }
        // m34 (UI Art): the controller resting on a DIM binding row says why, one short line over the hints (the game's greyed entries say it
        // in their tooltip)
        rows.firstOrNull { it is Thing.Binding && sel != null && idOf(it) == sel }?.let { t ->
            bindShort(m)?.let { why ->
                val pw = UiKit.bodyPaint(22f, Theme.dim)
                c.drawText(Tr.t(TextUtils.ellipsize("${thingName(t)} $why", TextPaint(pw), inner.width() - 48f, TextUtils.TruncateAt.END).toString()),
                    inner.left + 24f, box.bottom - 84f, pw)
            }
        }
        // p58: on a category header A opens / folds it (the AH's), else A chooses
        val aWord = if (selThing is Thing.Cat) (if (selThing.open) "Close" else "Open") else "Choose"
        UiKit.hints(c, box.right - 28f, box.bottom - 50f, glyph(8) to aWord, glyph(7) to "Back")
    }

    /** the pinned row's words: "Clear this button / slot / slice", or "Clear combat spell" */
    private fun clearWord(pin: Thing) = thingName(if (pin == Thing.Uncombat || pin == Thing.Unface || pin == Thing.Unhold || pin == Thing.Unswap) pin else Thing.Clear)
        .let { if (it == "Clear") (if (view == "radial") "Clear this slice" else if (castBar()) "Clear this slot" else "Clear this button") else it }

    /** a thing's picture (its icon; a command's kit art; a binding's) */
    private fun thingIcon(t: Thing): Bitmap? = when (t) {
        is Thing.Spell -> Icons.get(t.e.icon); is Thing.Command -> cmdIcon(t.c)
        is Thing.Mount -> Icons.get(t.x.icon); is Thing.Item -> Icons.get(t.x.icon)
        is Thing.Binding -> bindIcon(t.b.key, t.b.icon)
        is Thing.Macro -> Icons.getOrUnknown(t.x.icon.takeIf { it > 0 } ?: MACRO_ICON)
        else -> null
    }

    /** p58 THE HEADER LINE over the chooser's tabs: the highlighted thing's name, its rank words at the right (while ranks show) */
    private fun drawChooserHead(c: Canvas, box: RectF, inner: RectF, t: Thing?, tab: String) {
        val name = when (t) { null -> null; is Thing.Clear, Thing.Uncombat, Thing.Unface -> Tr.t(clearWord(t)); is Thing.Cat -> Tr.t(thingName(t)); else -> thingName(t) }
        // the rank words only where the tile wears its badge: SpellRanks.of answers null while "Spell rank badges" is Off (the default)
        val e = (t as? Thing.Spell)?.e
        val hd = ChooserGrid.header(name, Tr.t(ChooserTabs.tabWord(tab)), e?.rank, rankShown = e != null && SpellRanks.of(e.spellId) != null)
        val cy = box.top + HEAD_CY
        val x0 = inner.left + 22f; val x1 = inner.right - 22f
        val rp = UiKit.bodyPaint(24f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
        val rw = hd.rank?.let { rp.measureText(it) + 18f } ?: 0f
        val np = UiKit.bodyPaint(if (hd.dim) 28f else 32f, if (hd.dim) Theme.dim else Theme.gold)
        val words = TextUtils.ellipsize(hd.text, TextPaint(np), x1 - x0 - rw, TextUtils.TruncateAt.END).toString()
        c.drawText(words, x0, cy - (np.ascent() + np.descent()) / 2f, np)
        hd.rank?.let { c.drawText(it, x1, cy - (rp.ascent() + rp.descent()) / 2f, rp) }
        UiKit.divider(c, inner.left + 16f, box.top + HEAD_LINE_Y, inner.right - 16f, box.top + HEAD_LINE_Y)
    }

    /** p58: a grid tile - the Bags grid's empty-slot well, the icon in it (its rank badge while ranks show); a macro's name under it */
    private fun drawTile(c: Canvas, r: RectF, t: Thing, dim: Boolean) {
        BagsView.drawSlot(c, r, null, tilePaints)
        val ir = RectF(r.left + 5f, r.top + 5f, r.right - 5f, r.bottom - 5f)
        val icon = thingIcon(t) ?: Icons.getOrUnknown(null)
        icon?.let {
            PBMP.alpha = if (dim) 110 else 255
            c.drawBitmap(it, null, ir, PBMP)
            PBMP.alpha = 255
        }
        if (t is Thing.Spell) SpellRanks.of(t.e.spellId)?.let { rb -> UiKit.spellRank(c, ir, rb, alpha = if (dim) 110 else 255) }
        if (t is Thing.Macro) {
            // a macro's icon rarely says which one it is (many wear the "?"): its name on a dark band at the tile's foot
            val band = RectF(ir.left, ir.bottom - 26f, ir.right, ir.bottom)
            TILE_BAND.alpha = if (dim) 110 else 190
            c.drawRect(band, TILE_BAND)
            val p = UiKit.bodyPaint(17f, if (dim) Theme.dim else Color.WHITE).apply { textAlign = Paint.Align.CENTER }
            c.drawText(TextUtils.ellipsize(t.x.name, TextPaint(p), band.width() - 8f, TextUtils.TruncateAt.END).toString(),
                band.centerX(), band.centerY() - (p.ascent() + p.descent()) / 2f, p)
        }
    }

    /** p58: an Extra category header, as the AH's folds: its triangle (right = folded, down = open), the word, the count; the cursor's gold box */
    private fun drawCat(c: Canvas, r: RectF, t: Thing.Cat, on: Boolean) {
        val rr = RectF(r.left + 6f, r.top, r.right - 6f, r.bottom)
        UiKit.ahNav(c, rr, "", selected = false)                             // ONE gold box: an open header is told by its arrow, white words
        val ax = rr.left + 30f; val ay = rr.centerY()
        val path = android.graphics.Path()
        if (!t.open) { path.moveTo(ax - 7f, ay - 11f); path.lineTo(ax + 8f, ay); path.lineTo(ax - 7f, ay + 11f) }
        else { path.moveTo(ax - 11f, ay - 7f); path.lineTo(ax + 11f, ay - 7f); path.lineTo(ax, ay + 8f) }
        path.close()
        CAT_ARROW.color = Theme.gold
        c.drawPath(path, CAT_ARROW)
        val np = UiKit.bodyPaint(28f, if (t.open) Color.WHITE else Theme.gold)
        val cp = UiKit.numberPaint(24f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
        val n = t.n.toString()
        val words = TextUtils.ellipsize(Tr.t(thingName(t)), TextPaint(np), rr.width() - 96f - cp.measureText(n), TextUtils.TruncateAt.END).toString()
        c.drawText(words, rr.left + 54f, rr.centerY() - (np.ascent() + np.descent()) / 2f, np)
        c.drawText(n, rr.right - 22f, rr.centerY() - (cp.ascent() + cp.descent()) / 2f, cp)
        if (on) UiKit.focus(c, rr)
    }

    private fun drawBox(c: Canvas, m: PadMapModel.Map, book: SpellsModel.Book?, s: Int, w: Float) {
        val (kind, thing) = tBox?.let { it.kind to it.thing } ?: ctlBox()?.let { b -> thingOf(b, book, m)?.let { b.kind to it } } ?: return
        val sl = slotOf(m, s, pos)
        val isCombat = sl?.kind == PadMapModel.Kind.COMBAT
        val face = PadMapModel.isFace(sl)
        val here = if (isCombat) "${sl!!.combat?.name ?: "?"} / ${sl.otherwise?.name ?: "Nothing"}" else nameOf(m, sl)
        val g = m.general
        val ch = m.character
        val (line1, line2, yes) = when {
            view == "radial" && kind == "replace" -> Triple("${radName(book, radId(pos))} is on ${sliceWord(pos, rpage).lowercase()}.",
                "Replace it with ${thingName(thing)}?", "Replace")
            view == "radial" && kind == "clear" -> Triple("${radName(book, radId(pos))} is on ${sliceWord(pos, rpage).lowercase()}.",
                "Clear this slice?", "Clear")
            kind == "cface" -> Triple("In a fight, ${buttonWord(pos)} will cast ${thingName(thing)} instead of ${nameOf(m, sl)}.",
                "Out of combat it stays ${nameOf(m, sl)}. Set it?", "Set")
            kind == "replace" && face -> Triple("${sl!!.fight?.name ?: "?"} is ${buttonWord(pos)}'s combat spell.", "Replace it with ${thingName(thing)}?", "Replace")
            kind == "clear" && thing == Thing.Unhold -> Triple("${sl?.holdOf(fight())?.name ?: "?"} is ${comboWord(s, pos)}'s ${if (dtHere()) "double tap" else "hold"} spell.",
                "Clear it?", "Clear")
            kind == "clear" && thing == Thing.Unswap -> Triple("${sl?.swapOf(true)?.name ?: "?"} is ${comboWord(s, pos)}'s in melee spell.",
                "Clear it?", "Clear")
            kind == "clear" && thing == Thing.Unface -> Triple("${sl?.fight?.name ?: "?"} is ${buttonWord(pos)}'s combat spell.",
                "Clear it? ${buttonWord(pos)} is ${nameOf(m, sl)} again in fights.", "Clear")
            kind == "make" -> Triple("This uses one of your General Macros (${(g?.n ?: 0) + 1} of ${g?.max ?: "?"}).", "Make ${thingName(thing)}?", "Make")
            kind == "cmake" -> Triple("This uses one of your Character Macros (${(ch?.n ?: 0) + 1} of ${ch?.max ?: "?"}).",
                "Make ${thingName(thing)} this button's combat spell?", "Make")
            // PadTabCtl p41 / PadMap m132 (the user, 2026-11-11: "Build a fight-only layer"): a command / binding / mount / item from In
            // combat goes on the FIGHT LAYER only; the box names only the fight-layer entry it replaces
            kind == "replace" && fight() && whole(thing) -> ChooserTabs.fightLayerBox(comboWord(s, pos), thingName(thing), sl?.combat?.name)
            kind == "replace" && isCombat && fight() -> Triple("${sl!!.combat?.name ?: "?"} is this button's combat spell.",
                "Replace it with ${thingName(thing)}?", "Replace")
            kind == "replace" && isCombat -> Triple("${sl!!.otherwise?.name ?: "Nothing"} is on ${comboWord(s, pos)} out of combat.",
                "Replace it with ${thingName(thing)}?", "Replace")
            kind == "replace" && fight() && !isCombat && !face ->
                Triple("$here is on ${comboWord(s, pos)}. It cannot stay with a fight spell.", "Replace it with ${thingName(thing)}?", "Replace")
            kind == "replace" -> Triple("$here is on ${comboWord(s, pos)}.", "Replace it with ${thingName(thing)}?", "Replace")
            kind == "clear" && thing == Thing.Uncombat -> Triple("${sl?.combat?.name ?: "?"} is this button's combat spell.",
                "Clear it?" + (sl?.otherwise?.let { " ${it.name} stays out of combat." } ?: ""), "Clear")
            kind == "clear" -> Triple("$here is on ${comboWord(s, pos)}.", if (castBar()) "Clear this slot?" else "Clear this button?", "Clear")
            kind == "cfull" -> Triple("All ${ch?.max ?: 30} Character Macros are in use.", "Delete one in the game's macro window first.", "Okay")
            else -> Triple("All ${g?.max ?: 120} General Macros are in use.", "Delete one in the game's macro window first.", "Okay")
        }
        UiKit.cover(c, RectF(0f, 0f, w, host.height.toFloat()))
        val r = dialogRect(w)
        UiKit.dialog(c, r)
        val p1 = UiKit.bodyPaint(28f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
        while (p1.measureText(line1) > r.width() - 80f && p1.textSize > 20f) p1.textSize -= 1f
        c.drawText(Tr.t(line1), w / 2f, r.top + 100f, p1)
        val p2 = UiKit.bodyPaint(34f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
        while (p2.measureText(line2) > r.width() - 80f && p2.textSize > 24f) p2.textSize -= 1f
        c.drawText(Tr.t(line2), w / 2f, r.top + 160f, p2)
        val single = kind == "full" || kind == "cfull"
        UiKit.button(c, yesRect(w, r, single), yes, glyph(8), if (isDown(DOWN_YES)) UiKit.Button.DOWN else UiKit.Button.UP)
        if (!single) UiKit.button(c, noRect(w, r), "Cancel", glyph(7), if (isDown(DOWN_NO)) UiKit.Button.DOWN else UiKit.Button.UP)
    }

    // ---------------------------------------------------------------- touch (SPEC 8)

    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    private var dragging = false
    private var down = DOWN_NONE

    /** a touch on the tab's pages (the tab row is SpellbookView's) */
    fun onTouch(ev: MotionEvent, w: Float, h: Float, book: SpellsModel.Book?): Boolean {
        if (view == "radial" && editorOpen()) { editorTouch(ev, w, h); return true }     // p40: the keyboard / the icon grid
        val m = map
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; lastY = ev.y; dragging = false
                padLed = false                                          // p74b: a finger: the pane's touch buttons
                down = pressedAt(ev.x, ev.y, w, h, m)
                press.finger(if (down != DOWN_NONE) down else null)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && (abs(ev.x - downX) > SLOP || abs(ev.y - downY) > SLOP)) {
                    dragging = true
                    if (down != DOWN_NONE) { down = DOWN_NONE; host.invalidate() }
                    press.finger(null)
                }
                if (dragging && chooserList() != null && boxOpenNow() == null && chooserBox(w, h).contains(downX, downY)) {
                    scroll = (scroll - (ev.y - lastY)).coerceIn(0f, scrollMax)
                    lastY = ev.y
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val was = down
                down = DOWN_NONE
                press.lift(!dragging && was != DOWN_NONE)
                if (!dragging && m != null) tapAt(ev.x, ev.y, w, h, m, book, was)
                dragging = false
                host.invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { down = DOWN_NONE; dragging = false; press.finger(null); host.invalidate() }
        }
        return true
    }

    private fun boxOpenNow(): Any? = tBox ?: ctlBox()
    /** p11: the chooser is open */
    fun chooserOpen(): Boolean = chooserList() != null
    /**
     * PadTabCtl p66: LB / RB step the CHOOSER's tabs now, not the room's situations: the controller's own chooser (the add-on's, with
     * the room holding the controller) is open with no box over it, and it is a tabbed one (Party mode's one-list chooser keeps the
     * room's LB / RB). A finger's chooser (app only) leaves LB / RB the room's. [ControllerView] moves the L / R glyphs here meanwhile
     */
    fun lrOnChooser(): Boolean {
        val c = ctl?.takeIf { it.on } ?: return false
        val ch = c.chooser ?: return false
        return tChooser == null && boxOpenNow() == null && c.view != "party" && ch.list !in PartyModel.CTL_LISTS
    }
    /** the chooser's open tab ("spells", "extra", ...), null = closed (tests: p52's stick chooser) */
    fun chooserTab(): String? = chooserList()
    /** the open chooser's rows by id (tests: p53's Cast bar chooser lists no game binding); empty when none is open */
    fun chooserRowIds(book: SpellsModel.Book?): List<String> {
        val list = chooserList() ?: return emptyList()
        val m = map ?: return emptyList()
        return rowsOf(list, book, m).map { idOf(it) }
    }
    /** p70 (tests): where the chooser's row [id] stands on the page [w] x [h] now (its box in the list's view, scrolled); null = not shown */
    fun chooserRowRect(book: SpellsModel.Book?, id: String, w: Float, h: Float): RectF? {
        val list = chooserList() ?: return null
        val m = map ?: return null
        val lay = chooserLay(m, book, list, w, h)
        val i = lay.rows.indexOfFirst { idOf(it) == id }.takeIf { it >= 0 } ?: return null
        val b = lay.boxes[i]
        return RectF(lay.view.left + b.left, lay.view.top + b.top - scroll, lay.view.left + b.right, lay.view.top + b.bottom - scroll)
    }

    private fun pressedAt(x: Float, y: Float, w: Float, h: Float, m: PadMapModel.Map?): Int {
        if (m == null) return DOWN_NONE
        if (boxOpenNow() != null) {
            val r = dialogRect(w)
            val single = (tBox?.kind ?: ctlBox()?.kind).let { it == "full" || it == "cfull" }
            return when {
                yesRect(w, r, single).contains(x, y) -> DOWN_YES
                !single && noRect(w, r).contains(x, y) -> DOWN_NO
                else -> DOWN_NONE
            }
        }
        if (view == "radial" && settingsShown() && chooserList() == null) {
            return (1..4).firstOrNull { settingRect(it, w).contains(x, y) }?.let { DOWN_RSET + it } ?: DOWN_NONE
        }
        if (castBar() && cbLocked() && chooserList() == null) {          // p55: only "Turn on" (the bar Off) answers on the right page
            return if (cbOff() && actRect(w, h).contains(x, y)) DOWN_TURNON else DOWN_NONE
        }
        if (chooserList() == null) {
            talkRowsAt(w).firstOrNull { it.second.contains(x, y) }?.let { return it.first }      // m170: the talk rows
            val carrying = carryNow() != null
            if (toolAt(shown(), pos) != null) {                             // p34: the toolbar's button takes nothing
                if (actRect(w, h).contains(x, y) || moveRect(w, h).contains(x, y)) {
                    if (carrying && moveRect(w, h).contains(x, y)) return DOWN_CANCEL
                    say("The DS WoW toolbar has this button: turn it off to use it")
                }
                return DOWN_NONE
            }
            sheetPressAt(m, x, y, w, h)?.let { return it }                     // feat/ctl-skill-gear: the skill's page takes the pane
            gearRects(m, slotOf(m, shown(), pos), w).firstOrNull { it.second.contains(x, y) }?.let { return it.first }   // the gears (p76: before the chip under one)
            if (swapRowHit(m, w, x, y)) return if (m.combat) DOWN_NONE else DOWN_SWAP                                   // p75 / p76: the In melee row
            if (pressRowHit(m, w, x, y)) return if (m.combat || !changeHere()) DOWN_NONE else DOWN_ROW_PRESS             // test 1666: the Press row
            if (holdRowHit(m, w, x, y)) return if (m.combat) DOWN_NONE else DOWN_ROW_HOLD                              // and the Hold row
            map?.let { mm -> padPane(mm) }?.let { pp ->                        // p74b: the pad's pane buttons (a finger turns padLed off first)
                gearRects(m, slotOf(m, shown(), pos), w).firstOrNull { it.second.contains(x, y) }?.let { return it.first }
                return padPaneAt(m, pp, x, y, w, h)
            }
            if (map?.let { holdButtonShown(it) } == true && holdRect(map!!, w, h).contains(x, y)) return if (map?.combat == true) DOWN_NONE else DOWN_HOLD   // m190
            gearRects(m, slotOf(m, shown(), pos), w).firstOrNull { it.second.contains(x, y) }?.let { return it.first }   // the gears
            if (actRect(w, h).contains(x, y)) return if (carrying) DOWN_PLACE else if (changeHere()) DOWN_CHANGE else DOWN_NONE
            if (moveAt(w, h).contains(x, y)) return if (carrying) DOWN_CANCEL else DOWN_MOVE
        }
        return DOWN_NONE
    }

    private fun tapAt(x: Float, y: Float, w: Float, h: Float, m: PadMapModel.Map, book: SpellsModel.Book?, was: Int) {
        // a box: only its buttons answer
        tBox?.let { b ->
            if (was == DOWN_YES && yesRect(w, dialogRect(w), b.kind == "full" || b.kind == "cfull").contains(x, y)) confirm(b, m)
            else if (was == DOWN_NO && noRect(w, dialogRect(w)).contains(x, y)) tBox = null
            return
        }
        ctlBox()?.let { b ->
            val single = b.kind == "full" || b.kind == "cfull"
            if (was == DOWN_YES && yesRect(w, dialogRect(w), single).contains(x, y)) ctlYes(b, m, book)
            else if (was == DOWN_NO && noRect(w, dialogRect(w)).contains(x, y)) closeController()
            return
        }
        // the chooser, over the right page
        val list = chooserList()
        if (list != null) {
            val box = chooserBox(w, h)
            if (!box.contains(x, y)) {
                // outside it: closed (the controller's too), then the touch counts on the left page
                if (tChooser != null) tChooser = null else closeController()
                tapLeft(x, y, h, m)
                return
            }
            if (y >= box.top + TABS_TOP - 8f && y <= box.top + TABS_TOP + 92f) {    // p14: the small icon tabs
                // p11: the tab under the finger (its rect from the last frame)
                val keys = chooserTabs(m)
                // the user, 2026-11-20 ("when touching a tab in the controller menu and pressing down after it goes back to the last tab
                // that was open and goes down"): the controller's chooser is told the tab too (PadTabCtl p57), so its next press goes on
                // there; p58: it stays the CONTROLLER's chooser (its gold box walks on), the finger's tab shown until the add-on agrees
                cGaps.rects.indexOfFirst { x >= it.left && x <= it.right }.takeIf { it in keys.indices }?.let { i ->
                    scroll = 0f
                    val cells = if (tChooser == null && ctlChooser() != null) ChooserTabs.touchCells(keys[i], keys) else null
                    if (cells != null) {
                        cTabWant = keys[i]; cTabUntil = SystemClock.uptimeMillis() + ECHO_MS
                        tap(cells)
                    } else tChooser = keys[i]
                }
                return
            }
            val lay = chooserLay(m, book, list, w, h)
            if (lay.pin != null && y >= clearTop(box) && y <= clearTop(box) + ROW_H) { choose(lay.pin, m); return }
            if (lay.view.contains(x, y)) {
                val i = ChooserGrid.hit(lay.boxes, x - lay.view.left, y - lay.view.top + scroll)
                lay.rows.getOrNull(i)?.let { choose(it, m) }
            }
            return
        }
        if (x < SPLIT && !sheetOpenHere(m)) { tapLeft(x, y, h, m); return }      // feat/ctl-sheet-front: an open page's rows are on the left
        if (castBar() && cbLocked()) {                                      // p55: Turn on (D2: the host sets the bar on), else said
            if (was == DOWN_TURNON && cbOff() && actRect(w, h).contains(x, y)) onTurnOn() else if (cbHidden()) say(hiddenWord())
            return
        }
        if (view == "radial" && settingsShown()) { radialSettingsTap(x, y, w, m); return }      // p40: the settings rows
        // p9 carrying: Place / Swap (the ONE game action, on the addon's chosen button = this one) or Cancel (a pick)
        if (was == DOWN_PLACE && actRect(w, h).contains(x, y)) {
            if (m.combat) say(COMBAT) else tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.COL_PLACE))
            return
        }
        if (was == DOWN_CANCEL && moveRect(w, h).contains(x, y)) {
            tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.COL_CANCEL)); localFirst(DOWN_CANCEL); return
        }
        // m190: Y Hold spell by touch: the add-on's hold chooser for the button the cursor is on (Book b80 page-3 code 28; no game action)
        if (was == DOWN_HOLD && holdButtonShown(m) && holdRect(m, w, h).contains(x, y)) {
            if (m.combat) say(COMBAT) else tap(PadMapModel.holdCells())
            return
        }
        // p75 THE MELEE / RANGE SWAP -> p76 THE IN MELEE ROW: a finger on the row (or the pad's pane's Bind on the third row): the add-on's
        // swap chooser for the button the cursor is on (Book b109: code 37 then 22; no game action)
        if (was == DOWN_SWAP && (swapRowHit(m, w, x, y) ||
                (map?.let { padPane(it) } == PP_SKILL && ctl?.krow == 3 && actRect(w, h).contains(x, y)))) {
            if (m.combat) say(COMBAT) else tap(PadMapModel.swapOpenCells())
            return
        }
        // the user's pick on test 1666 ("Yes, all three rows"): a finger on the Hold row = Bind hold, on the Press row = Bind
        if (was == DOWN_ROW_HOLD && holdRowHit(m, w, x, y)) {
            if (m.combat) say(COMBAT) else tap(PadMapModel.holdCells())
            return
        }
        if (was == DOWN_ROW_PRESS && pressRowHit(m, w, x, y)) { bindTap(m); return }
        // feat/ctl-skill-gear: the skill's page (its rows step their settings: Book b101 / b108's code 37; no game action) and the gears
        if (sheetTap(m, x, y, w, h, was)) return
        // Move: pick it up (a pick; the addon carries the chosen button)
        if (view == "radial" && was == DOWN_MOVE && radId(pos) == 0) return                     // p16: an empty slice has no Move
        if (view == "radial" && was == DOWN_CHANGE && actRect(w, h).contains(x, y)) {
            if (m.combat) say(COMBAT) else fingerChooser(null)
            return
        }
        if (was == DOWN_MOVE && moveAt(w, h).contains(x, y) && slotOf(m, shown(), pos).let { it?.kind == PadMapModel.Kind.BIND || it?.stick != null }) {
            say("It rides the key, not the bar: clear it and choose it where you want it"); return
        }
        if ((was == DOWN_TALK || was == DOWN_TALK_REL) && talkRowsAt(w).any { it.first == was && it.second.contains(x, y) }) { talkTap(was); return }
        if (was == DOWN_MOVE && moveAt(w, h).contains(x, y)) {
            if (m.combat) say(COMBAT) else { tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.COL_CARRY)); localFirst(DOWN_MOVE) }
            return
        }
        // Choose / Change
        if (was == DOWN_CHANGE && actRect(w, h).contains(x, y)) bindTap(m)
    }

    /** Bind (Choose / Change) for the button the cursor is on: the touch set's Bind button, and (test 1666) its Press row */
    private fun bindTap(m: PadMapModel.Map) {
        val sl = slotOf(m, shown(), pos)
        when {
            sl == null -> {}
            sl.kind == PadMapModel.Kind.FIXED && !(view == "combat" && PadMapModel.isFace(sl)) -> {}
            m.combat -> say(COMBAT)
            stickHere() -> fingerChooser(shown())                                             // p52: the eight's chooser
            sl.kind != PadMapModel.Kind.FIXED && sl.storage == null && !formBindable(sl) -> {}     // test 1669: a form's own place binds
            view == "combat" && m.paused && !PadMapModel.isFace(sl) -> say(PAUSED_LINE)              // m40
            // b-bind-hold-triggers: the set on show NOW (a trigger held) is the one it goes on, released or not
            else -> fingerChooser(shown())                                                    // p69: the add-on's too
        }
    }

    /** the left page: a set, a button, the page arrows (picks: no game action) */
    /** p56: a finger on the bar's slot [p] of the situation on show: from the controller, the bar view's pick first (39 then 29 / 1, or
     *  39, 38 then 1), then the slot (button code p, a pick: no game action) */
    fun tapBar(p: Int): Boolean {
        val bv = barView() ?: return false
        if (!CastStripModel.ctlTab(CastStripModel.Live.bar)) return false
        // MORE BARS: a More bar's slot from the controller - its page opened on that slot (page-4 code 15, 30), no pick after it
        val xb = CastStripModel.barOfView(bv)
        if (xb > 1 && !castBar()) { fingerOnButton = true; pick(1, p); tap(CastStripModel.xOpenCells(xb, p, false)); showTabLocal(bv); return true }
        val open = if (castBar()) emptyList() else when (bv) {
            "cbfight" -> CastStripModel.ctlFightCells(); "pbar" -> CastStripModel.ctlPartyCells(); else -> CastStripModel.ctlTabCells() }
        if (!castBar()) showTabLocal(bv)
        fingerOnButton = true
        pick(1, p); tap(open + listOf(PadMapModel.ROW to PadMapModel.colPos(p)))
        return true
    }

    private fun tapLeft(xs: Float, y0: Float, h: Float, m: PadMapModel.Map) {
        if (view != "radial") {
            // MORE BARS: the bars' chips on the section's heading line
            val more = moreOn()
            if (more > 0) for (b in 1..1 + more) if (barChip(b, 1 + more).let { r -> xs >= r.left && xs <= r.right && y0 >= r.top - 8f && y0 <= r.bottom + 8f }) {
                tapBarChip(b); return
            }
            val bp = SituationPage.barHit(xs, y0)                            // p56: the bar's slots (screen), then the controller (local)
            if (bp > 0) { tapBar(bp); return }
            if (abs(y0 - SituationPage.CTL_HEAD_Y) <= 30f && m.pages > 1) {      // p56: the page arrows on the heading's line
                val pg = page()
                val to = when { pageArrow(-1).contains(xs, y0) -> pg - 1; pageArrow(1).contains(xs, y0) -> pg + 1; else -> 0 }
                if (to in 1..m.pages.coerceIn(1, 3)) {
                    pageWant = to; pageUntil = SystemClock.uptimeMillis() + ECHO_MS
                    tap(listOf(PadMapModel.ROW to PadMapModel.colPage(to)))
                }
                return
            }
        }
        if (castBar()) {
            // p56: from the bar onto the controller: the situation's own tab first (its padtab column), then the controller's pick below
            val lx = SituationPage.toLocalX(xs); val ly = SituationPage.toLocalY(y0)
            val hit = (1..8).any { ctlSquare(it).let { r -> lx >= r.left - 10f && lx <= r.right + 10f && ly >= r.top - 10f && ly <= r.bottom + 10f } } ||
                (0..2).any { setRect(it).contains(lx, ly) } || (sticksShownFor(cv()) && PadMapModel.STICKS.any { ctlSquare(it).contains(lx, ly) })
            if (!hit) return
            val back = cv()
            tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.colTab(PadMapModel.tabOf(back))))
            showTabLocal(back)
        }
        val y = if (view == "radial") y0 else SituationPage.toLocalY(y0)    // p56: the controller's own (0.8) frame
        val x = if (view == "radial") xs else SituationPage.toLocalX(xs)
        if (view == "radial") {
            // p40: a radial's plate (a pick: it shows; the right page its settings), + (New: ONE action), a place on the wheel (a pick)
            val pi = plateAt(x, y)
            if (pi >= 0) {
                val slot = plates()[pi]
                if (slot == 0) { if (m.combat) say(COMBAT) else radialOp(6) }
                else { rpage = slot; rpageUntil = SystemClock.uptimeMillis() + ECHO_MS; radRight = "settings"; radialOp(slot - 1) }
                host.invalidate(); return
            }
            if (rpage == 0) return
            val sl = UiKit.radialPreviewHit(WHEEL_CX, wheelCy(h), wheelD(h), x, y, even = radShown())
            if (sl >= 0) { fingerOnButton = true; radRight = "slice"; pick(set, sl + 1); tap(listOf(PadMapModel.ROW to PadMapModel.colPos(sl + 1))) }
            return
        }
        // p29: the form row (In combat): Caster, then the forms; a pick (padtab 15 + k)
        if (formsShown(m)) for (i in 0..minOf(10, m.forms.size)) if (formRect(i).contains(x, y)) {
            fingerOnButton = false
            tap(listOf(PadMapModel.ROW_PADTAB to PadMapModel.colForm(i))); host.invalidate(); return
        }
        // p9: ZL / ZR / ZL + ZR; the lit one again = the base set (no "None")
        for (i in 0..2) if (setRect(i).contains(x, y)) {
            val to = if (set == i + 2) 1 else i + 2
            fingerOnButton = false
            pick(to, pos); tap(listOf(PadMapModel.ROW to PadMapModel.colSet(to))); return
        }
        for (p in 1..8) {
            val r = ctlSquare(p)
            if (x >= r.left - 10f && x <= r.right + 10f && y >= r.top - 10f && y <= r.bottom + 10f) {
                fingerOnButton = true
                pick(set, p); tap(listOf(PadMapModel.ROW to PadMapModel.colPos(p))); return
            }
        }
        // m150: L3 / R3 (WoW Defaults): the one-shot talentn 38 pick + the button code, a pick (no game action)
        if (sticksShown()) for (p in PadMapModel.STICKS) {
            val r = ctlSquare(p)
            if (x >= r.left - 10f && x <= r.right + 10f && y >= r.top - 10f && y <= r.bottom + 10f) {
                fingerOnButton = true
                pick(set, p); tap(PadMapModel.stickCells(p)); return
            }
        }
    }
    private fun sticksShownFor(v: String) = v == "normal"

    /** L (the user on batch2: "the change button should only be selectable when highlighting a button to change"): Choose / Change
     *  works only while the cursor stands on a button (or a slice): the controller's focus, or a finger's last pick of a button */
    private var fingerOnButton = false
    private fun changeHere(): Boolean {
        val k = ctl?.takeIf { it.on } ?: return true                    // touch only: a button is always the chosen one
        return k.focus == "buttons" || k.focus == "skills" || (fingerOnButton && SystemClock.uptimeMillis() < pickUntil)
    }

    private fun pick(s: Int, p: Int) {
        set = s; pos = p
        pickUntil = SystemClock.uptimeMillis() + ECHO_MS
    }

    /** a row chosen by touch: its box first (SPEC 6), or straight on */
    private fun choose(t: Thing, m: PadMapModel.Map) {
        if (t is Thing.Header) return                                       // p12: a heading is no choice
        if (t is Thing.Cat) { if (merged() && t.key in ChooserTabs.GCATS) toggleGen(t.key) else toggleCat(t.key); return }   // p58 / p70: a header folds (no game action)
        if (t is Thing.Binding) bindWhy(m)?.let { say(it); return }          // m34: where the router cannot reach, said
        if (m.combat) { say(COMBAT); return }
        val k = boxFor(t, m, false)
        if (k != null) tBox = Box(k, t) else act(t)
    }

    /** A whole-button thing (PadTabCtl act's `whole`): on the In combat tab it goes on the button's FIGHT LAYER only (PadMap m132) */
    private fun whole(t: Thing) = t is Thing.Command || t is Thing.Binding || t is Thing.Mount || t is Thing.Item || t is Thing.Macro

    private fun boxFor(t: Thing, m: PadMapModel.Map, afterReplace: Boolean): String? {
        // p75 (and p59's hold, as the add-on's boxFor: a finger's pick asked "Replace" there): the hold / swap chooser's pick goes
        // straight on (nothing leaves the button), its Clear asks
        if (holdChooser() || swapChooser()) return if (t == Thing.Unhold || t == Thing.Unswap) "clear" else null
        if (t is Thing.Clear || t is Thing.Uncombat || t is Thing.Unface) return "clear"
        if (castBar()) return if (!afterReplace && replacesHere(m) != null) "replace" else null   // p53: no macro is ever made
        if (view == "radial") return if (!afterReplace && radId(pos) != 0) "replace" else null       // p16: PadTabCtl's boxFor
        val here = slotOf(m, shown(), pos)
        if (fight() && t is Thing.Spell && PadMapModel.isFace(here)) {
            // a base X / Y / A: its own box the first time (it changes every fight), Replace after; no macro
            return if (here!!.fight != null) (if (!afterReplace) "replace" else null) else "cface"
        }
        if (fight() && t is Thing.Spell) {
            // m43 (PadTabCtl p22): the overlay: no macro is made and nothing leaves the button; Replace only names a fight spell there
            val k = slotOf(m, shown(), pos)?.kind
            return if (k == PadMapModel.Kind.COMBAT && !afterReplace) "replace" else null
        }
        // PadTabCtl p41 (PadMap m132, the fight-only layer): on the In combat tab a whole-button thing goes on the fight layer only, so
        // Replace asks only when the fight layer holds something there (a combat button); an empty fight layer: straight on
        // p43: a base X / Y / A's fight action counts too
        if (fight() && whole(t)) return if (!afterReplace && (here?.kind == PadMapModel.Kind.COMBAT || (PadMapModel.isFace(here) && here!!.fight != null))) "replace" else null
        if (!afterReplace && replacesHere(m) != null) return "replace"
        if (t is Thing.Command && !t.c.made) return if (PadMapModel.macrosFull(m)) "full" else "make"
        return null
    }

    private fun confirm(b: Box, m: PadMapModel.Map) {
        if (b.kind == "full" || b.kind == "cfull") { tBox = null; return }
        if (b.kind == "replace") boxFor(b.thing, m, true)?.let { tBox = Box(it, b.thing); return }
        // (a face's "cface" box: its Set is the ONE action)
        act(b.thing)
    }

    /** A in a box the CONTROLLER opened, by touch: the same answer the addon would give */
    private fun ctlYes(b: PadMapModel.Box, m: PadMapModel.Map, book: SpellsModel.Book?) {
        val t = thingOf(b, book, m)
        when {
            b.kind == "full" || b.kind == "cfull" || t == null -> closeController()
            b.kind == "replace" -> {
                val next = boxFor(t, m, true)
                if (next != null) { val s = shown(); closeController(); tLock = s; tBox = Box(next, t) } else act(t)
            }
            else -> act(t)
        }
    }

    /** THE ONE GAME ACTION (the addon acts on its chosen button, which the picks keep equal to this one); its own box closes with it */
    private fun act(t: Thing) {
        // b-bind-hold-triggers / b-bind-combat-toggle: read before the chooser closes. A finger's latched set the add-on does not know
        // goes first as a set pick (no action), so a released trigger cannot send it to the base set
        val f = fight()
        val pre = tLock?.takeIf { view != "radial" && (tChooser != null || tBox != null) && it != set }
            ?.let { s -> pick(s, pos); listOf(PadMapModel.ROW to PadMapModel.colSet(s)) } ?: emptyList()
        tBox = null; tChooser = null; tLock = null
        if (view == "radial") {                                             // p16: the slice shows it at the tap; the addon's `rad` follows
            val id = when { t is Thing.Spell && cellsOf(t.e) != null -> t.e.spellId ?: t.e.actionId; t == Thing.Clear -> 0; else -> null }
            if (id != null) { radWant = Triple(rpage, pos, id); radWantUntil = SystemClock.uptimeMillis() + ECHO_MS }
        }
        val combatPick = PadMapModel.ROW_LAYOUT to PadMapModel.COL_COMBAT_LAYER
        when (t) {
            // in the combat view the spell's own Bind column follows the one-shot "combat layer" pick, in the same touch
            is Thing.Spell -> when {
                cellsOf(t.e) == null -> say("This spell has no touch cell yet: use the controller")
                f -> tap(pre + combatPick + cellsOf(t.e)!!)
                pre.isNotEmpty() -> tap(pre + cellsOf(t.e)!!)
                else -> tapSpell(t.e)
            }
            // p12: every Extra entry by the "extra" row, its page pick first (the pad owner's rule); the answer is checked (onAck)
            // p41 (PadMap m132): on In combat the "combat layer" pick goes first, so the add-on puts it on the FIGHT LAYER only
            is Thing.Command -> { extraSent = t.c.key; tap(pre + layerPick(f, combatPick) + PadMapModel.extraCells(t.index - 1)) }
            is Thing.Mount -> { extraSent = t.x.id.toString(); tap(pre + layerPick(f, combatPick) + PadMapModel.extraCells(t.index)) }
            is Thing.Item -> { extraSent = t.x.id.toString(); tap(pre + layerPick(f, combatPick) + PadMapModel.extraCells(t.index)) }
            is Thing.Binding -> { extraSent = t.b.key; tap(pre + layerPick(f, combatPick) + PadMapModel.extraCells(t.index)) }
            // p58 (Book b73): a macro by its page pick (padtab 39, 38 then 6 + page) and the "extra" row's column; the answer names it
            is Thing.Macro -> { extraSent = t.x.name; tap(pre + layerPick(f, combatPick) + PadMapModel.macroCells(t.index)) }
            is Thing.Header, is Thing.Cat -> {}
            Thing.Clear -> tap(pre + listOf(PadMapModel.ROW to PadMapModel.COL_CLEAR))
            Thing.Uncombat, Thing.Unface -> tap(pre + listOf(combatPick, PadMapModel.ROW to PadMapModel.COL_CLEAR))
                ?: say(Glyphs.say("Use the controller: %s on %s, then the first row", "x", "a"))
            Thing.Unhold -> tap(pre + listOf(PadMapModel.ROW to PadMapModel.COL_CLEAR))     // p59: the add-on's hold chooser's Clear
            Thing.Unswap -> tap(pre + listOf(PadMapModel.ROW to PadMapModel.COL_CLEAR))     // p75: the add-on's swap chooser's Clear
        }
    }

    /** p41: the one-shot "combat layer" pick before an Extra / DS entry put from In combat (the add-on's touchExtra reads it) */
    private fun layerPick(fight: Boolean, pick: Pair<String, Int>): List<Pair<String, Int>> = if (fight) listOf(pick) else emptyList()

    /** a finger takes the controller's chooser over (its tabs): its latched set comes along */
    private fun takeOver() {
        if (tChooser != null) return
        val cc = ctlChooser() ?: return
        tLock = ctl?.shown; tChooser = cc.list
    }

    /** close what the controller has open (its chooser and box): leave the tab and come back in, two no-action picks */
    private fun closeController() {
        tap(listOf(PadMapModel.ROW to PadMapModel.COL_LEFT, PadMapModel.ROW to PadMapModel.COL_OPENED))
    }

    companion object {
        /** cb20: how long Home's + waits for the room's echo before it gives the chooser up */
        const val CHOOSER_WAIT_MS = 4_000L
        private const val SPLIT = 740f
        /** p53: the Cast bar tab's tiles (one row of 8 across the left page, in the bar's well) */
        /** p56: the compact page arrows' middle and their distance from it, on the "Controller" heading's line */
        private const val PAGE_CX = 628f
        private const val PAGE_DX = 58f
        /** p56: the situations in the room's row order (PadTabCtl's ROW) */
        val SITUATIONS = listOf("normal", "combat", "party", "radial")
        /** p56: Party mode's bar veiled (Bar in Party mode off) */
        const val PARTY_OFF_LINE = "Off in Party mode"
        /** m155: the form note's baseline, below the sticks' pair (PadDiamonds.STICK_CY + 32 = 822) and above the page arrows (854) */
        const val FORM_NOTE_Y = 714f                                        // p56: on screen, under the 0.8 controller, over the bar
        /** p16 the wheel's centre: the left page's middle */
        private const val WHEEL_CX = (8f + SPLIT) / 2f
        private const val ROW_H = 92f
        /** p17: the chooser's icon tabs from its top (the header line above them is gone) */
        private const val TABS_TOP = 78f
        /** p58: the header line's middle and the rule under it, from the chooser's top */
        private const val HEAD_CY = 40f
        private const val HEAD_LINE_Y = 72f
        /** p58: the game's macro question mark (INV_Misc_QuestionMark): a macro with no icon, the Macros tab without the kit's */
        private const val MACRO_ICON = 134400
        /** every chooser row one size, Clear included; a long command name takes two lines (UI Art's menuRow `size`, PADTAB_SPEC 5) */
        private const val ROW_TEXT = 30f
        private const val SLOP = 18f
        private const val ECHO_MS = 1500L
        /** PadTabCtl p66: the room an L / R glyph takes at each end of the chooser's tab row (smaller than UiKit.TAB_END_W: the menu is narrow) */
        private const val LR_END = 42f
        /** p49: padtab's one-shot pick for the radial ops (Book b53: 39, then code 5 + op; 38 is rank up now), a settings row's press id
         *  base, Delete's "Tap again" time */
        const val RADIAL_PREFIX = 39
        const val RADIAL_CODE = 5
        private const val DOWN_RSET = 900
        /** m170: the talk rows (press ids), what the chosen button carries, their size */
        private const val DOWN_TALK = 950
        private const val DOWN_TALK_REL = 951
        private const val TALK_NONE = 0
        private const val TALK_CHAT = 1
        private const val TALK_PTT = 2
        private const val TALK_ROW_H = 76f
        private const val TALK_ROW_STEP = 88f
        private const val DEL_ASK_MS = 3000L
        /** the spell radial command's own icon (PadMap's DSSRADIAL) */
        private const val RADIAL_ICON = 133741
        /** the icon grid: a cell, its step, the grid's top, at most this many icons decoded per frame (the rest the next frames) */
        private const val IC_CELL = 76f
        private const val IC_STEP = 88f
        private const val IC_TOP = 150f
        private const val IC_DECODES = 14
        private const val LB_TAP_MS = 180L
        /** the addon's notes that say what became of a carry (PadTabCtl p9 / p10): each ends a Move / Cancel shown at the press */
        private val CARRY_NOTES = setOf("carry", "carry-cancel", "moved", "swapped", "move-refused", "nothing-to-move", "nothing-carried",
                                        "locked", "combat", "tab", "enter", "leave")
        private const val FLASH_MS = 3000L
        private const val COMBAT = "Not while in combat"
        /** m40 S0: what a paused feature says (the user's ruling 2026-10-09: no trace in the player's setup) */
        private const val PAUSED_LINE = "Paused: this comes back with the new controller layer"
        private const val DOWN_NONE = 0; private const val DOWN_CHANGE = 1; private const val DOWN_YES = 2; private const val DOWN_NO = 3
        /** p55 (D2): "Turn on" on a Tap to cast page while the bar is Off */
        private const val DOWN_TURNON = 960
        /** p55 (D5): the one terse line of a locked In combat > Tap to cast */
        const val HIDDEN_LINE = "Hidden in fights"
        /** MORE BARS: the bar section's hint while More bars are on (Y steps the bars: the add-on's walk) */
        val NEXT_BAR_HINT: String get() = Glyphs.say("(%s) Next bar", "y")
        private const val DOWN_MOVE = 4; private const val DOWN_PLACE = 5; private const val DOWN_CANCEL = 6
        private const val FLY_MS = 280L
        /** the base set's fixed face buttons (positions 5-8: the game's PAD3 / PAD4 / PAD2 / PAD1), the game's own pictures */
        private val FIXED_ART = arrayOf("fixed_interact", "fixed_inspect", "square_exit_up", "fixed_jump")
        private val PBMP = Paint(Paint.FILTER_BITMAP_FLAG)
        private val TILE_BAND = Paint().apply { color = Color.BLACK }
        private val CAT_ARROW = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val PFILL by themed { Paint().apply { color = if (Theme.classic) Color.rgb(18, 14, 9) else Theme.raised } }
        /** UI Art's "stays the same" dimming, ink 150 / 255 */
        private val PDIM = Paint().apply { color = Color.argb(150, 14, 10, 6) }
        /** p9: the swap mark's stand-in while the game's picture is not on the device */
        private val PSWAP = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        /** p9: the carried button's empty place, a faint ghost */
        private val PGHOST = Paint().apply { color = Color.argb(170, 40, 30, 18) }
        private val PPLATE = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 30, 24, 19) }
        /** the In combat tab's assigned-spell row (m160: where Smart Range's plate was; the first row of the page before m146) */
        private const val FIGHT_ROW_Y = 374f
        /** m190: the pane's two rows (under its title), the hold mark's colour, its words */
        private const val PANE_ROW1 = 104f
        private const val PANE_ROW_STEP = 116f
        private val HOLD_MARK = Color.rgb(150, 110, 40)
        /** the user, 2026-11-24: "Use the word bind instead of change" - one word for the button, set or not */
        const val HOLD_BIND = "Bind hold"
        /** feat/button-modes: Y's button and the hold chooser's Clear on a Double tap place */
        const val HOLD_BIND_DT = "Bind double tap"
        const val UNHOLD_DT = "Clear double tap spell"
        /** m194 / round 1533: the Hold row's hint - the fire point, and that the hold spell casts there (the ring full, still held) */
        const val HOLD_POINT = "%s, casts when full"
        /** the Hold row's hint at its smallest before it is cut (the pane's dim 24 px is its size) */
        const val HOLD_HINT_MIN_PX = 16f
        /** ... and its smallest after the Hold mark: smaller than this, it takes its own line */
        const val HOLD_HINT_INLINE_MIN_PX = 20f
        /** its own line's baseline below the Hold row's top (under the hold spell's name, r2 + 80; above the red note line) */
        const val HOLD_HINT_LINE = 118f

        /** where the Hold row's hint is drawn: [text] as fitted, at x [x], [dy] below the row's top, [size] px */
        data class HoldHint(val text: String, val x: Float, val dy: Float, val size: Float)

        /**
         * THE HOLD ROW'S HINT (the int/1533 review: es "se lanza al llenarse" and fr "se lance une fois plein" ran past the view's edge,
         * cut mid-word - the one line saying the hold casts when full was lost; en ran over the page margin): [text] after the Hold
         * mark ([holdW] = the Hold word's width in the row's 24 px) while it fits there at [HOLD_HINT_INLINE_MIN_PX] or more, else on its
         * own line under the hold spell's name (x0 + 112, the name's column) at its size or smaller down to [HOLD_HINT_MIN_PX], cut with
         * an ellipsis only past that. [base] is the row's dim paint (its size the most), [w] the view's width
         */
        fun holdHint(text: String, base: Paint, holdW: Float, w: Float): HoldHint {
            val x0 = SPLIT + 40f; val x1 = w - 56f
            val hx = x0 + 112f + holdW + 22f + 22f
            val p = Paint(base)
            if (shrinkTo(text, p, x1 - hx, HOLD_HINT_INLINE_MIN_PX)) return HoldHint(text, hx, 34f, p.textSize)
            val lx = x0 + 112f
            p.textSize = base.textSize
            shrinkTo(text, p, x1 - lx, HOLD_HINT_MIN_PX)
            return HoldHint(UiKit.fitEnd(text, p, x1 - lx), lx, HOLD_HINT_LINE, p.textSize)
        }
        /** [p] a pixel smaller at a time, not below [minPx], until [text] fits [maxW]; true = it fits */
        private fun shrinkTo(text: String, p: Paint, maxW: Float, minPx: Float): Boolean {
            while (p.measureText(text) > maxW && p.textSize > minPx) p.textSize = maxOf(minPx, p.textSize - 1f)
            return p.measureText(text) <= maxW
        }
        /** the red line over Bind at its smallest before it is cut */
        const val RED_NOTE_MIN_PX = 18f
        /** the red line over Bind as drawn: [text] as fitted, at [size] px */
        data class RedNote(val text: String, val size: Float)
        /**
         * THE RED LINE OVER BIND (the 1670 review: issue 705's "Switch to Berserker Stance once so the game shows its bar" needed about
         * 630 px of the pane's 404, so a device cut it mid-word and the reason was lost; the test's renderer does not cut, so it ran over
         * the page fold and off the view): [text] across the pane (x0 to x1, Bind's width) at [base]'s size or smaller down to
         * [RED_NOTE_MIN_PX], cut with an ellipsis only past that. [w] the view's width
         */
        fun redNote(text: String, base: Paint, w: Float): RedNote {
            val maxW = (w - 56f) - (SPLIT + 40f)
            val p = Paint(base)
            shrinkTo(text, p, maxW, RED_NOTE_MIN_PX)
            return RedNote(UiKit.fitEnd(text, p, maxW), p.textSize)
        }
        /** p78: the pane's line under B's "Back to Home" ([B_BACK_GEAR]) - on its own line under the name, its size or smaller down to
         *  [HOLD_HINT_MIN_PX] so the es / fr words keep their end (where to change it), cut only past that (the review of 1668) */
        fun bGearHint(text: String, base: Paint, w: Float): HoldHint {
            val x0 = SPLIT + 40f; val x1 = w - 56f
            val p = Paint(base)
            shrinkTo(text, p, x1 - x0 - 128f, HOLD_HINT_MIN_PX)
            return HoldHint(UiKit.fitEnd(text, p, x1 - x0 - 128f), x0 + 112f, HOLD_HINT_LINE, p.textSize)
        }
        /** the gear page's note over Back at its smallest on one line (and on each of two) */
        const val SHEET_NOTE_MIN_PX = 18f
        /** where the gear page's note over Back is drawn: [lines] (one or two, centred on Back, the last on the note's line) at [size] px */
        data class SheetNote(val lines: List<String>, val size: Float)
        /**
         * THE GEAR PAGE'S NOTE OVER BACK (the 1668 recheck: B_DT_OLD was centred on the right page's Back but cut to the LEFT page's width,
         * so en / es / fr ran over the spine and off the view, es / fr losing "/reload"): [text] on one line at [base]'s size or smaller down
         * to [SHEET_NOTE_MIN_PX]; else on two lines (split at the space that balances them best) at [base]'s size or smaller; only past
         * that is the FIRST line cut, the second (the note's end - what to do) always kept whole. [maxW] Back's width (the right page's)
         */
        fun sheetNote(text: String, base: Paint, maxW: Float): SheetNote {
            val p = Paint(base)
            if (shrinkTo(text, p, maxW, SHEET_NOTE_MIN_PX)) return SheetNote(listOf(text), p.textSize)
            val cuts = text.indices.filter { text[it] == ' ' }
            fun split(i: Int) = listOf(text.substring(0, i).trimEnd(), text.substring(i + 1).trimStart())
            p.textSize = base.textSize
            while (true) {
                val best = cuts.map(::split).filter { l -> l.all { it.isNotEmpty() && p.measureText(it) <= maxW } }
                    .minByOrNull { l -> maxOf(p.measureText(l[0]), p.measureText(l[1])) }
                if (best != null) return SheetNote(best, p.textSize)
                if (p.textSize <= SHEET_NOTE_MIN_PX) break
                p.textSize = maxOf(SHEET_NOTE_MIN_PX, p.textSize - 1f)
            }
            // too long for two lines at the least: the longest end that fits keeps line 2, the head is cut
            val tail = cuts.map(::split).firstOrNull { p.measureText(it[1]) <= maxW } ?: return SheetNote(listOf(UiKit.fitEnd(text, p, maxW)), p.textSize)
            return SheetNote(listOf(UiKit.fitEnd(tail[0], p, maxW), tail[1]), p.textSize)
        }
        /** m190: the Hold spell button (touch: Book b80's page-3 code 28 opens the add-on's hold chooser) */
        private const val DOWN_HOLD = 970
        /** p75 THE MELEE / RANGE SWAP: its row's Bind chip (press id), the chip's size, the row's words, the room the Hold hint's own
         *  line takes above it, the gap between Move and Bind hold while they stand side by side */
        private const val DOWN_SWAP = 977
        /** p76: the In melee row's gear */
        private const val DOWN_GEAR_MELEE = 978
        /** a finger on the Press row and on the Hold row (the user's pick on test 1666, "Yes, all three rows") */
        private const val DOWN_ROW_PRESS = 962
        private const val DOWN_ROW_HOLD = 963
        const val SWAP_NEAR = "In melee"
        const val SWAP_NONE = "Same as Press"
        const val UNSWAP_NEAR = "Clear in melee spell"
        /** p76: the add-on's notes - Move is X on the button (the skills' X / Y), the In melee row on the Out of combat tab, the row Off */
        val MOVE_X: String get() = Glyphs.say("Move is %s on the button", "x")
        const val SWAP_COMBAT_TAB = "In melee spells go on the In combat tab"
        const val SWAP_OFF_LINE = "In melee spells are off: Settings, Controller"
        private const val SWAP_BELOW_HINT = 36f
        private const val SPLIT_GAP = 12f
        /** feat/button-modes: the three chips (press ids), their row under the Hold row, their size */
        private const val DOWN_MODE_MAIN = 971
        private const val DOWN_MODE_SECOND = 972
        private const val DOWN_MODE_TIME = 973
        /** the greyed Double tap's note on LT + RT */
        val MODE_LTRT: String get() = Glyphs.say("No double tap on %s + %s", "ltrigger", "rtrigger")
        // ---- feat/ctl-skill-gear: the gears (press ids), the page's rows (+ index), its Back, the colour swatches (+ colour 1-6)
        private const val DOWN_GEAR_PRESS = 974
        private const val DOWN_GEAR_HOLD = 975
        private const val DOWN_SHEET_BACK = 976
        private const val DOWN_SWATCH = 1000
        const val GEAR_W = 64f
        const val SHEET_ROW_H = 54f
        private const val SHEET_CHIP_W = 206f
        /** feat/ctl-sheet-choices: the rows' words' column, the choices' gap, a help line's room, the rows with one */
        private const val SHEET_LABEL_W = 190f
        private const val SEG_GAP = 6f
        const val SHEET_HELP_H = 24f
        private val HELP_ROWS = setOf(ROW_MAIN, ROW_SECOND, ROW_TIME, ROW_BHOLD, ROW_BTIME, SkillAlert.ROW_TRIGGER)
        /** the double tap's windows shown (its own, if another, joins them) */
        private val SEG_WINDOWS = listOf(200, 250, 300, 350, 400, 500)
        private const val DOWN_SEG = 2000
        private const val SHEET_TEXT = 24f
        private const val SHEET_TOP = 250f
        private const val SHEET_HEAD = 50f
        /** feat/ctl-sheet-front: the rows' left page (over the controller's picture) and the right page's header (title, skill, preview) */
        private const val SHEET_L0 = 60f
        private const val SHEET_R_TOP = 188f
        const val PREVIEW_BIG_W = 300f
        const val PREVIEW_BIG_H = 300f
        const val PREVIEW_BIG_HALF = 80f
        /** the alert's preview box (the skill row's right end) and its button's half size (the band's button at about its size on Home) */
        const val PREVIEW_W = 104f
        const val PREVIEW_H = 92f
        const val PREVIEW_HALF = 26f
        const val SHEET_ALERT_NOTE = "In fights, on this skill's buttons"
        const val SHEET_COMBAT_TAB = "Skill alerts are on the In combat tab"
        val SHEET_B: String get() = Glyphs.say("Press %s to go back", "b")
        const val ROW_MAIN = "main"
        /** m232: B's page's first row - its Back (PadTabCtl p72's "bhold"); PadMap m242 / p78 (the user, 2026-12-14: "I want to be able
         *  to change the B buttons back from hold to double tap as an option"): Hold | Double tap, the window ([ROW_BTIME]) under it on a
         *  double tap - one choice per character, used by B in fights and in Party mode */
        const val ROW_BHOLD = "bhold"
        /** p78: B's double tap's window (PadTabCtl's "btime") */
        const val ROW_BTIME = "btime"
        /** p74 / p78: A on B's Hold skill row (its Back is set on its gear's page) */
        val B_HOLD_LOCKED: String get() = Glyphs.say("%s's Back: Hold or Double tap, on its gear's page", "b")
        /** p78: B's Back's help lines (its page) and its pane row's hint */
        val B_HOLD_HELP: String get() = Glyphs.say("Hold %s to go Back. A tap casts it.", "b")
        /** issue 705: the red line over an unlearned stance's grey Bind (Out of combat); "%s" the stance / form's name */
        const val UNLEARNED_BIND = "Switch to %s once first"
        val B_DT_HELP: String get() = Glyphs.say("Double-tap %s to go Back. A press casts it at once.", "b")
        const val B_BACK_GEAR = "Hold or Double tap: its gear"
        /** the review of 1668: B's Double tap picked while the add-ons are older than this app's (PadTabCtl before p78) */
        val B_DT_OLD: String get() = Glyphs.say("%s's double tap needs the new add-ons: /reload", "b")
        /** p74: B bound - its Hold row */
        const val B_BACK_HOME = "Back to Home"
        /** p74b: the pad's pane buttons */
        private const val PP_SELECT = 1; private const val PP_SKILL = 2; private const val PP_GEAR = 3
        private const val DOWN_SELECT = 961
        const val ROW_SECOND = "second"
        const val ROW_TIME = "time"

        /** p71 THE SKILL'S PAGE's rows (PadTabCtl's sheetRows, the same order): the Press page ([sheet] 1) its main's On press / On
         *  release, the Hold page (2) the second action and the time - both only with a hold [hold] on the tab; on the In combat tab
         *  ([fight]) then the skill alert's six ([SkillAlert.ROWS]; the Hold page's only with a hold) */
        fun sheetRows(sheet: Int, hold: Boolean, fight: Boolean, b: Boolean = false, bDt: Boolean = false): List<String> {
            val out = ArrayList<String>()
            // m232: B's own page; p78: its Back's Hold | Double tap, the window on a double tap ([bDt])
            if (b) { if (sheet == 1 && fight) { out += ROW_BHOLD; if (bDt) out += ROW_BTIME; out += SkillAlert.ROWS }; return out }
            if (sheet == 3) { if (fight) out += SkillAlert.ROWS; return out }                              // p76: the In melee spell's alert
            if (sheet == 1) { if (hold) out += ROW_MAIN } else if (hold) { out += ROW_SECOND; out += ROW_TIME }
            if (fight && (sheet == 1 || hold)) out += SkillAlert.ROWS
            return out
        }
    }
}

/** MOVABLE HOME (SPEC section 6 item 8): what the DS WoW toolbar does on the bare D-pad position [p] (1 Left .. 4 Down), by the router's
 *  WORD (`dirs`, PadMap's `d`: after a swap Left is "map"), the router's default when it said nothing. Pure (PadTabPageToolAtTest) */
internal fun toolWord(dirs: Map<Int, String>?, p: Int): String? = dirs?.get(p) ?: HoldTalk.DEFAULT_DIRS[p]

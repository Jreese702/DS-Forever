package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences

/**
 * The Cast room's own settings (SharedPreferences "cast"). Same pattern as [Settings]: one object,
 * read anywhere, listeners fire on the main thread after every write.
 *
 * The Settings room renders these as three rows (requested via AGENT_LOG; SettingsView is not
 * ours). The API it needs:
 *
 *   CastSettings.init(context)
 *   CastSettings.buttonLayout      : ButtonLayout      (NINTENDO | XBOX | PLAYSTATION)
 *   CastSettings.combatCooldowns   : CombatCooldowns   (ONOFF | ESTIMATE)
 *   CastSettings.triggerSwap       : Boolean
 *   CastSettings.onChange(l) / removeOnChange(l)
 *
 * Every value has a [label] for the row, a single capitalised word.
 */
object CastSettings {

    /**
     * Which controller's glyph art the Cast room draws. NINTENDO is the default: the Thor's buttons
     * are printed Nintendo-style (Y left, X top, A right, B bottom). There is no separate Thor preset
     * any more; a stored "THOR" from an older build reads back as NINTENDO.
     */
    enum class ButtonLayout(val label: String) {
        NINTENDO("Nintendo"), XBOX("Xbox"), PLAYSTATION("PlayStation")
    }

    /**
     * What a cooldown looks like in combat, where the client makes its timing secret.
     * ONOFF: the button only dims while it is cooling down. ESTIMATE: it also shows a dashed
     * sweep timed from the last real duration seen for that spell (an estimate, drawn so it can
     * never be mistaken for the real sweep).
     */
    enum class CombatCooldowns(val label: String) {
        ONOFF("Dim"), ESTIMATE("Estimate")
    }

    private var prefs: SharedPreferences? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun init(c: Context) {
        if (prefs == null) prefs = c.applicationContext.getSharedPreferences("cast", Context.MODE_PRIVATE)
    }

    /** the BUTTON GLYPHS (f-abxy-split: the pictures only; never what a button does) */
    var buttonLayout: ButtonLayout
        get() = enumOr(prefs?.getString("buttonLayout", null), ButtonLayout.NINTENDO)
        set(v) { prefs?.edit()?.putString("buttonLayout", v.name)?.apply(); changed() }

    /**
     * f-abxy-split (the user 2026-10-15: "users have button mods and need the same swap. I need to seperate this into two different
     * settings, one for ABXY location (literally swapping which button is where like with the nintendo layout) and one for button
     * layout to just change the glyphs"). WHERE each face action sits: XBOX = A bottom, B right, X left, Y top; NINTENDO = A right,
     * B bottom, X top, Y left (the Thor's print). It moves the pictures to where the buttons are and the add-on's cursor with them; the
     * glyph set is [buttonLayout]. Any combination works.
     */
    enum class AbxyLocation(val label: String) { XBOX("Xbox"), NINTENDO("Nintendo") }

    /** before the split one setting did both: no stored location = today's look kept (Nintendo glyphs = the Nintendo location) */
    var abxyLocation: AbxyLocation
        get() = locationFor(prefs?.getString(KEY_LOCATION, null), prefs?.getString("buttonLayout", null))
        set(v) { prefs?.edit()?.putString(KEY_LOCATION, v.name)?.apply(); changed() }

    /** the face buttons are drawn (and moved among) in the Nintendo arrangement */
    val faceSwap: Boolean get() = abxyLocation == AbxyLocation.NINTENDO

    /** the migration, pure: a stored location wins; else the old single setting decides (no setting at all = Nintendo, the default) */
    fun locationFor(storedLocation: String?, storedLayout: String?): AbxyLocation {
        AbxyLocation.values().firstOrNull { it.name == storedLocation }?.let { return it }
        val layout = enumOr(storedLayout, ButtonLayout.NINTENDO)
        return if (layout == ButtonLayout.NINTENDO) AbxyLocation.NINTENDO else AbxyLocation.XBOX
    }
    private const val KEY_LOCATION = "abxyLocation"

    // FIXED (Settings rework, user 2026-10-06: "useless to me"): always Dim, whatever an older build saved; the row is gone
    // from Settings, and the setter is kept only so older callers still compile (it changes nothing)
    var combatCooldowns: CombatCooldowns
        get() = CombatCooldowns.ONOFF
        @Suppress("UNUSED_PARAMETER") set(v) {}

    /**
     * Swap which physical trigger counts as LT and which as RT. The evdev mapping (BTN_TL2 /
     * ABS_BRAKE = LT, BTN_TR2 / ABS_GAS = RT) is ASSUMED until calibrated on the device.
     */
    // FIXED (Settings rework, 2026-10-06): never swapped, whatever was saved; the setter changes nothing
    var triggerSwap: Boolean
        get() = false
        @Suppress("UNUSED_PARAMETER") set(v) {}

    /**
     * HOLD TO CAST'S HOLD TIME (the Settings row "Hold time"; Normal by default). PadMap m194 (the user's pick on test 1529: "Yes, rebuild
     * it that way"): the add-on decides at the RELEASE, by the game's 0.2 s state-driver looks counted while the press was kept - [ticks]
     * looks = the hold: Short 2 (a hold from 0.2 - 0.4 s held), Normal 3 (0.4 - 0.6 s), Long 4 (0.6 - 0.8 s); the phase of the game's
     * clock decides inside each range (HoldCast's timing note). The stored names are test 1528's (its 0.3 / 0.4 / 0.55 s): each keeps its
     * place, so a kept SHORT / NORMAL / LONG reads as 2 / 3 / 4 looks with nothing to convert
     */
    enum class HoldTime(val label: String, val ticks: Int) {
        SHORT("Short", 2), NORMAL("Normal", 3), LONG("Long", 4)
    }
    var holdTime: HoldTime
        get() = enumOr(prefs?.getString("holdTime", null), HoldTime.NORMAL)
        set(v) { prefs?.edit()?.putString("holdTime", v.name)?.apply(); changed() }

    /**
     * COOLDOWN NUMBERS (the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action
     * bar. My preference is that it hides but others may want it"): Settings > Controller > Buttons "Cooldown numbers", OFF by default,
     * app-wide. On = the seconds left on each cooling button of the tap-to-cast bar and the controller bar ([CdNumbers]), and the add-on's
     * top-screen bar too (CompanionHost sends it as PadMap m221's fourth-page code 35 / 36). Kept in memory once read: the bars ask on
     * every redraw
     */
    @Volatile private var cdNumbersKept: Boolean? = null
    var cdNumbers: Boolean
        get() = cdNumbersKept ?: prefs?.getBoolean(KEY_CD_NUMBERS, CD_NUMBERS_DEFAULT)?.also { cdNumbersKept = it } ?: CD_NUMBERS_DEFAULT
        set(v) { prefs?.edit()?.putBoolean(KEY_CD_NUMBERS, v)?.apply(); cdNumbersKept = v; changed() }
    const val CD_NUMBERS_DEFAULT = false
    /** a Reset settings run cleared the file under us ([ResetPlan]): the kept value read again, the bars told */
    fun resetDone() { cdNumbersKept = null; changed() }
    private const val KEY_CD_NUMBERS = "cdNumbers"

    fun onChange(l: () -> Unit): () -> Unit { if (l !in listeners) listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds
    fun removeOnChange(l: () -> Unit) { listeners.remove(l) }

    private fun changed() { for (l in listeners.toTypedArray()) l() }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        if (name == null) def else enumValues<E>().firstOrNull { it.name == name } ?: def
}

/**
 * f-abxy-split: EVERY glyph follows the BUTTON GLYPHS setting. Many rooms name their glyphs in one fixed set ("rev_a" = Nintendo's A,
 * "rev_minus" ...); [translate] turns a face / shoulder / trigger / Select glyph of ANY set into the chosen set's, by the ACTION it
 * stands for (a, b, x, y = Xbox's A / B / X / Y; PlayStation's cross / circle / square / triangle). Names it does not know (the D-pad's
 * arrows, the sticks, the "gen_" set) are kept. Pure.
 */
object Glyphs {
    private val PREFIX = mapOf(CastSettings.ButtonLayout.NINTENDO to "rev", CastSettings.ButtonLayout.XBOX to "ltr",
        CastSettings.ButtonLayout.PLAYSTATION to "shp")
    /** a set's key -> the action ("a" "b" "x" "y", or a shoulder / trigger / "select") */
    private val TO_ACTION = mapOf(
        "a" to "a", "b" to "b", "x" to "x", "y" to "y",
        "cross" to "a", "circle" to "b", "square" to "x", "triangle" to "y",
        "lshoulder" to "lshoulder", "rshoulder" to "rshoulder", "ltrigger" to "ltrigger", "rtrigger" to "rtrigger",
        "minus" to "select", "view" to "select", "share" to "select")
    /** the action -> the chosen set's key */
    private fun keyOf(action: String, layout: CastSettings.ButtonLayout): String = when (layout) {
        CastSettings.ButtonLayout.PLAYSTATION -> when (action) { "a" -> "cross"; "b" -> "circle"; "x" -> "square"; "y" -> "triangle"
            "select" -> "share"; else -> action }
        CastSettings.ButtonLayout.XBOX -> if (action == "select") "view" else action
        CastSettings.ButtonLayout.NINTENDO -> if (action == "select") "minus" else action
    }
    /**
     * f-abxy-split, WORDS FOLLOW TOO (the user 2026-10-15: "Text names match the chosen glyph set everywhere"): the name the chosen
     * set gives an action in text - "a" "b" "x" "y", "lshoulder" "rshoulder", "ltrigger" "rtrigger", "select", "lstick" "rstick".
     * The one choke point for button words, as UiKit.pad is for the pictures; an unknown action comes back as it is.
     */
    fun name(action: String, layout: CastSettings.ButtonLayout = CastSettings.buttonLayout): String =
        (when (layout) {
            CastSettings.ButtonLayout.NINTENDO -> NIN_NAMES
            CastSettings.ButtonLayout.XBOX -> XBOX_NAMES
            CastSettings.ButtonLayout.PLAYSTATION -> PS_NAMES
        })[action] ?: action
    /** a sentence with a button's name at each %s, in the chosen set: say("Press %s to go back", "b"). Read where it is drawn (never kept),
     *  so it follows the setting; [pattern] is its key among the translations' templates, so Tr.t knows it with every set's names */
    fun say(pattern: String, vararg actions: String): String = actions.fold(pattern) { s, a -> s.replaceFirst("%s", name(a)) }
    /** the names a translation has a word of its own for (Tr puts it in the sentence); the letters stay */
    val TRANSLATED = setOf("Minus", "View", "Share", "Cross", "Circle", "Square", "Triangle", "L Stick", "R Stick")
    private val STICKS = mapOf("lstick" to "L Stick", "rstick" to "R Stick")
    private val NIN_NAMES = mapOf("a" to "A", "b" to "B", "x" to "X", "y" to "Y", "lshoulder" to "L", "rshoulder" to "R",
        "ltrigger" to "ZL", "rtrigger" to "ZR", "select" to "Minus") + STICKS
    private val XBOX_NAMES = mapOf("a" to "A", "b" to "B", "x" to "X", "y" to "Y", "lshoulder" to "LB", "rshoulder" to "RB",
        "ltrigger" to "LT", "rtrigger" to "RT", "select" to "View") + STICKS
    private val PS_NAMES = mapOf("a" to "Cross", "b" to "Circle", "x" to "Square", "y" to "Triangle", "lshoulder" to "L1",
        "rshoulder" to "R1", "ltrigger" to "L2", "rtrigger" to "R2", "select" to "Share") + STICKS

    /** "gen_rstickupdown" / "gen_lstickupdown" (a stick pushed up or down; the game has each alone, UiKit.pad draws the two as one):
     *  the game's up and down glyphs, else null */
    fun upDown(name: String): Pair<String, String>? =
        Regex("^gen_([lr])stickupdown$").find(name)?.let { m -> val s = m.groupValues[1]; "gen_${s}stickup" to "gen_${s}stickdown" }

    /** "gen_lstick" / "gen_rstick" (the stick alone, no arrow: the user, 2026-11-17, "the 'Move' glyph should just have the left stick
     *  without the up and down arrows"): the game's "up" glyph, its arrow cut off (UiKit.pad draws it below the arrow's 17 rows), else null */
    fun plainStick(name: String): String? = Regex("^gen_([lr])stick$").find(name)?.let { m -> "gen_${m.groupValues[1]}stickup" }

    /**
     * fix/filter-glyphs (the user, test 1504: "the filters on both the map and the chat both have a backwards arrow instead of the
     * appropiate button glyph for my controller"): Select's glyph in the chosen set - Nintendo's Minus, Xbox's View, PlayStation's
     * Share. Never the generic pad's gen_back (a back arrow, the same on every set).
     */
    fun select(layout: CastSettings.ButtonLayout = CastSettings.buttonLayout): String = PREFIX.getValue(layout) + "_" + keyOf("select", layout)

    /** Start's glyph in the chosen set: Nintendo's Plus; the generic Start ("gen_forward") for the others, as ControllerPictures has it */
    fun start(layout: CastSettings.ButtonLayout = CastSettings.buttonLayout): String =
        if (layout == CastSettings.ButtonLayout.NINTENDO) "rev_plus" else "gen_forward"

    /** one key for a button whatever set its glyph was named in ("shp_circle", "ltr_b", "rev_b": "rev_b"): the rooms' pressed looks */
    fun key(name: String): String = if (name.startsWith("rev_")) name else translate(name, CastSettings.ButtonLayout.NINTENDO)
    /** a pad key's ("PAD1" - "PAD4"), else "" */
    fun keyOfPad(k: String): String = when (k) { "PAD1" -> "rev_a"; "PAD2" -> "rev_b"; "PAD3" -> "rev_x"; "PAD4" -> "rev_y"; else -> "" }

    fun translate(name: String, layout: CastSettings.ButtonLayout): String {
        val us = name.indexOf('_')
        if (us <= 0) return name
        val pre = name.substring(0, us)
        if (pre != "rev" && pre != "ltr" && pre != "shp") return name
        val action = TO_ACTION[name.substring(us + 1)] ?: return name
        return PREFIX.getValue(layout) + "_" + keyOf(action, layout)
    }
}

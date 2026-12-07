package com.jrees.wowcompanion

/**
 * THE CONTROLLER ROOM'S CHOOSER TABS, PURE (PadTabCtl p39). The user, 2026-11-11, on 1428: "The in combat tab of the controller bindings
 * is missing all 5 pages of options, it only shows the first 3. The icons for those 5 tabs look weird being narrowed".
 *
 * Which tabs (PadTabCtl p43; the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every
 * button"): all five (Spells, General, Professions, Extra, DS) on WoW Defaults AND on EVERY In combat button - a base X / Y / A, a
 * form's own set, the bare D-pad with or without the DS WoW toolbar, every page and ZL / ZR / ZL + ZR set. An Extra / DS entry chosen
 * there goes on that button's FIGHT LAYER only (PadMap m132 / m141); its WoW Defaults assignment never changes. Only the three spell tabs
 * where nothing but a spell can go: the spell radial, and out of combat a combat button (its Otherwise spell). PadTabCtl's onlySpells()
 * is the same rule on the same inputs (the controller's tab row and the finger's must match: the "extra" pad row counts by them).
 *
 * How they look: five tabs share the narrow chooser (about 64 px each, the row 84 high); each tab is drawn SQUARE in its slot (the
 * frame and its icon), never stretched to 64 x 84. Three tabs keep their 84 x 84.
 */
object ChooserTabs {
    val SPELL_TABS = listOf("spells", "general", "professions")
    /** p58 (the user, 2026-11-20: "the 5th tab could easily be a category in tab 4, we also need to add macros here as an option"): the
     *  DS tab ("dstool") is Extra's DS Forever category now, and the fifth tab is MACROS (the player's own saved macros) */
    /** feat/wheel-game-windows (the owner, 2026-12-02, issue 651: "Also mounds should be options in controller bindings"): MOUNTS is a
     *  tab of its own beside the spell tabs (PadTabCtl p67: its CTABS, the same order), out of Extra's fold; [LEGACY_TABS] = an add-on
     *  before p67 (no Mounts tab: the lists must match the add-on's, the "extra" row and the tab codes count by them) */
    val ALL_TABS = listOf("spells", "general", "professions", "mounts", "extra", "macros")
    /** PadTabCtl p70 (the user, 2026-12-07: "the binding menu in general is feeling congested, maybe we should combine the general,
     *  professions and mounts into one tab similar to the other menu?", then "Yes, build it"): FOUR tabs - General holds General's spells,
     *  the professions and the mounts as folding sections ([GCATS]) as Extra holds its categories; the add-on's CTABS, the same order */
    val MERGED_TABS = listOf("spells", "general", "extra", "macros")
    /** p70: a spells-only chooser (a combat button's Otherwise, the radial): Spells and General (its General and Professions sections) */
    val MERGED_SPELL_TABS = listOf("spells", "general")
    /** p70: General's sections in their order (PadTabCtl CG.GCATS; Book b103's codes 3-5 fold / open section k) */
    val GCATS = listOf("gen", "prof", "mount")
    /** the add-on's PadTabCtl version from its doc's `v`: p70 and on merge General, Professions and Mounts */
    fun merged(ctlVersion: Int?): Boolean = (ctlVersion ?: MERGED_V) >= MERGED_V
    const val MERGED_V = 70
    val LEGACY_TABS = listOf("spells", "general", "professions", "extra", "macros")
    /** p58: the tabs drawn as an icon grid (the rest, Extra, a list under folding categories) */
    val GRID_TABS = setOf("spells", "general", "professions", "macros")
    /** p58: Extra's folding categories in their order (PadTabCtl CG.CATS; padtab 39, 38, 37 then 3 + k folds category k: Book b73) */
    val CATS = listOf("cmd", "ds", "bind", "item")
    /** an add-on before p67: Mounts is still Extra's fourth category */
    val LEGACY_CATS = listOf("cmd", "ds", "bind", "mount", "item")
    fun cats(mountsTab: Boolean) = if (mountsTab) CATS else LEGACY_CATS
    fun catWord(k: String) = when (k) { "cmd" -> "Commands"; "ds" -> "DS Forever"; "bind" -> "Controller"; "mount" -> "Mounts"
        "gen" -> "General"; "prof" -> "Professions"; else -> "Items" }
    /** p58: the open tab's own word (the header line while nothing is highlighted) */
    fun tabWord(k: String) = when (k) { "general" -> "General"; "professions" -> "Professions"; "mounts" -> "Mounts"; "extra" -> "Extra"; "macros" -> "Macros"; else -> "Spells" }
    /** the add-on's PadTabCtl version from its doc's `v` ("p67"): p67 and on have the Mounts tab */
    fun mountsTab(ctlVersion: Int?): Boolean = (ctlVersion ?: MOUNTS_TAB_V) >= MOUNTS_TAB_V
    const val MOUNTS_TAB_V = 67

    /** the user, 2026-11-20 ("when touching a tab in the controller menu and pressing down after it goes back to the last tab that was
     *  open and goes down"): a finger on the controller's chooser tab [key] tells the add-on's chooser too - padtab 39, 38 then 5 + its
     *  place in [ALL_TABS] (Book b73 / PadTabCtl p58: that list, its first row, the cursor on the tab); null = not a chooser tab */
    fun touchCells(key: String, tabs: List<String> = ALL_TABS): List<Pair<String, Int>>? = when (val i = tabs.indexOf(key)) {
        in 0..4 -> CastStripModel.page2(CastStripModel.P2_CHOOSER_TAB0 + i + 1)
        // Book b96: the sixth tab has no second-page code left (11-34 are the Spellbook room's): padtab 39, 38, 0 then 34 (the fourth page)
        5 -> PadMapModel.page4(PadMapModel.P4_CHOOSER_TAB6)
        else -> null
    }

    /** [view] the room's tab ("normal", "combat", "radial", ...); [combatButton] the button carries a fight spell (WoW Defaults' Otherwise) */
    fun spellsOnly(view: String, combatButton: Boolean): Boolean = when (view) {
        "radial" -> true
        "combat" -> false
        else -> combatButton
    }

    /** p43 the bindings' grey (PadMap m34 bindAllowed + m141; PadTabCtl bindHere): why a game binding cannot go on [set] / [pos], as the
     *  add-on's reason ("form" a form's own set on show, "fixed" the base X / Y / A / B, "layer" ZR / ZL + ZR, "dpad bar" the bare
     *  D-pad while [toolbar] holds it), or null. The rows stay in the list (the "extra" row counts them), drawn dim with the reason */
    fun bindBlock(set: Int, pos: Int, toolbar: Boolean, form: Boolean): String? = when {
        PadMapModel.isStick(pos) -> if (set == 1 || set == 2) null else "layer"      // m150: L3 / R3, bare or ZL (PadMap bindAllowed)
        form -> "form"
        set == 1 && pos >= 5 -> "fixed"
        set == 3 || set == 4 -> "layer"
        set == 1 && toolbar -> "dpad bar"
        else -> null
    }

    fun keys(spellsOnly: Boolean, stick: Boolean = false, mountsTab: Boolean = true, merged: Boolean = true): List<String> = when {
        merged -> if (spellsOnly && !stick) MERGED_SPELL_TABS else MERGED_TABS       // p70
        stick -> if (mountsTab) STICK_TABS else LEGACY_TABS                // p52: a stick takes what the eight take
        spellsOnly -> SPELL_TABS
        else -> if (mountsTab) ALL_TABS else LEGACY_TABS
    }
    /** PadTabCtl p52 / PadMap m157 (the user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells
     *  and stuff to these, so any of those 5 controller tabs should be able to bind here"): L3 / R3's chooser has all five tabs, as the
     *  eight's (p49's Extra-alone list of the four game bindings is gone) */
    val STICK_TABS = ALL_TABS

    /** PadTabCtl p41 / PadMap m132 THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; p40's "replace both" box
     *  retired): a command / binding / mount / item from the In combat tab goes on [combo]'s FIGHT LAYER only - what the button does out of
     *  combat (WoW Defaults) is not touched, so the box names only the fight-layer entry it replaces, [fight] (a fight spell or another
     *  whole-button entry). An empty fight layer has no box (it goes straight on) */
    fun fightLayerBox(combo: String, thing: String, fight: String?): Triple<String, String, String> =
        Triple("${fight ?: "?"} is $combo's In combat entry.", "Replace it with $thing?", "Replace")

    /** the tab's own square in its slot ([l]..[r] x [t]..[b]): as wide as the slot, centred on its height (never taller than it) */
    fun square(l: Float, t: Float, r: Float, b: Float): PartyLayout.Box {
        val s = minOf(r - l, b - t)
        val cx = (l + r) / 2f; val cy = (t + b) / 2f
        return PartyLayout.Box(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
    }
}

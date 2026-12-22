-- WowCompanionSpells / PadTabCtl.lua
-- The CONTROLLER ROOM's controller half (UI Art's PADTAB_SPEC section 8; the user's picks 2026-09-30: "Pick a button, then what goes on
-- it", the game's commands as small General macros, Clear at the end of the Change list, ZL / ZR held shows that set).
--
-- It holds NO controller of its own: Book.lua's guest holds it for the room (b17 "croom") and hands every press here first. press(key)
-- answers true when it used the press, false to let Book.lua do its own (B: Home).
--
-- p9 (the user 2026-10-07, the Controller room): THREE TABS, "WoW Defaults" | "DS" | "In combat" (LB / RB, or the tab row above), each with
-- its own switches ("as drawn": DS = the DS WoW toolbar; In combat = Combat controls, Start attack on cast). The set row has no "None": ZL /
-- ZR / ZL + ZR, A shows that set and A again goes back to the base one (holding a trigger shows its set, as before). On a button:
--   * an EMPTY one: A = choose what goes on it (the Change list);
--   * one that holds something: A = Change, X = MOVE (pick it up);
--   * carrying: A on an empty button PLACES, A on a taken one SWAPS (PadMap.move: ONE game action), B puts it back.
-- The DS tab shows the D-pad toolbar (left Chat, up Radial, right Map, down the Home bar); A on Up flips the radial's Hold / Tap.
--
-- WHERE THE CURSOR LIVES: the tab row, the tab's switches, the set buttons, the eight buttons (the D-pad's diamond, then the face diamond)
-- or the DS tab's D-pad, the chooser, the boxes. In the chooser A chooses a row, B goes back; in a box A is its ONE game action, B cancels.
--
-- THE BOXES (SPEC 6): a button that holds something asks "Replace" first; a command whose macro is not made yet then asks "Make" (or, with no
-- General macro left, says so: "full"); Clear asks. A spell or a made command on an EMPTY button goes straight on (ONE game action).
-- p9 (m32): a combat spell may go on ANY button: a spell or an item stays for outside fights; a macro, a mount, a flyout is REPLACED, and
-- the Replace box names it first.
--
-- THE LAYOUT (the Cast room's rule, proven on the Thor): on a Nintendo print the face diamond is DRAWN swapped, X (the game's PAD3, position 5)
-- on top, Y (PAD4, 6) on the left, A (PAD1, 8) on the right, B (PAD2, 7) at the bottom; Xbox / PlayStation draw 5-8 as left / top / right /
-- bottom. The D-pad moves among the buttons AS DRAWN, so it follows the app's layout: the app says it with a no-action pick (`talentn` column
-- 36 = plain, 37 = Nintendo), remembered in WowCompanionSpellsDB; Nintendo until told (the Thor's print, the app's default).
--
-- Nothing here touches a game window or runs the game's UI code: it moves a cursor and calls WC.padMap (PadMap.lua), whose actions are each the
-- game's cursor road, out of combat, and Book.lua's switches (WC.spellsToggle).

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.send) ~= "function" or type(WC.encode) ~= "function" then return end

-- p42 (int/1429): ctl-sets p39-p41 (the In combat chooser's five tabs, the fight-only layer) merged with party-combat / combat-nav
local CV = "p82"                -- bump on every change; p82 THE ROOM KEEPS ITS PLACE OVER A LOOT OR NPC WINDOW: enter("back") (Book b113, the app's re-entry) leaves the tab, the view, the row and the button as they were (a chooser, a box or a carry stays closed); p81 A LONG RESTORE KEEPS ITS WORD (the review of test 1690, 2026-12-22): keepOn() ended 60 s after the restore began, so one of 39 spells or more was no restore any more at its end (the Talents page then took its taps for the spec tabs): 60 s after its last button now; p80 B'S BACK MOVES, SAID AT THE PUT (a player's report on 1.0.61; the user's pick 2026-12-19 "Quick bugs: 733 + 723 + 725"): a binding put on the bare B of the In combat tab (the controller's chooser, its Replace box, a finger's spell) answers the note "b-bound-hold" / "b-bound-dt" (B's Back now a hold / a double tap, per B's gear) instead of "put"; the review: a finger's put says it as a touch note, "touch-b-bound-hold" / "touch-b-bound-dt", so the app keeps its open chooser as on "put"; p79 MORE TAP-TO-CAST BARS (ActionBar cb24, Book b111, issue 653; the user, 2026-12-15: "I want to entertain that user request for multiple tap to cast bars", then "Yes, Y switches bars"): the views "castbar2" / "castbar3" (bars 2 / 3: 8 slots, one set each, the layer 2 / 3; hidden tabs, Out of combat's, never locked); on a bar page of Out of combat Y steps castbar -> castbar2 -> castbar3 among the bars the app has ON (its More bars count: Book b111's page-4 code 15 then 25-27 = 0-2, in memory only, never saved; the doc's `cbm`); touchCbBarOpen(bar, slot, chooser) opens a bar's page by touch (Book b111's code 15, a global slot, then 30 / 31); p78 B'S BACK, HOLD OR DOUBLE TAP (PadMap m242; the user 2026-12-14: "I want to be able to change the B buttons back from hold to double tap as an option"): B's page (its gear on the In combat tab) leads with its Back row ("bhold": Hold | Double tap, Left / Right the choice beside, A the other) and, on a double tap, its window ("btime": OV.hold.DW, as the other places' time row) - WC.padMap.holdModeStep at B (which 2 / 3); WC.padTabCtl.holdMode takes B there too (a finger on its page: Book b101's code 37 then 3 / 4 / 10-19); one choice per character, used by B in fights and in Party mode; p77 B'S ALERT BY TOUCH (PadMap m241; the 1666 review): WC.padTabCtl.alertSet no longer refuses B (tc.pos 7) - WC.padMap.alertSet keeps B to its press's alert (w 1) - so a finger on the bare B's alert rows (Book's code 37, then 20, then the op) is stored and answered as the controller's A on the same row is; p76 THE IN MELEE ROW, ITS GEAR, MOVE ON X, IN COMBAT ONLY (PadMap m240, Book b110; the user, 2026-12-13: "No wrong this needs to be in combat ONLY", then, after two tabs were tried, "I actually think the way that you originally had it makes so much more sense. The three buttons except we still need a settings button on the melee one and then move the move button out of that menu and above the select button before pressing A and put it on x"): p75's third row back (krow 3, the In melee row: A its chooser) on the room's In combat tab only, with its own gear once it has a spell (Right; its page, sheet 3, is that spell's skill alert: WC.padMap.alertStep side 3; the doc's `xr` says the row); a page opens by its gear's own number (sheet = the gear, not its place in the list); X on the buttons is Move again, the skills' X / Y move nothing ("move-x"); p75 THE MELEE / RANGE SWAP (PadMap m240, Book b109; the user, 2026-12-13: "I want you to really think about how to integrate this for all classes and build it into our settings and controller menus in an intuitive way"): the button's skills gain a third row, krow 3 - what the button casts In melee (or At range: the character's way round, Settings > Controller's; Off = no row) - on every button but B, both tabs, any layer (PTX.rowThere, the doc's `xr`); A on it opens THE SWAP CHOOSER (the hold's lists, its rows carry `swap`, the doc's chooser.swap; Clear pinned, "unswap"); by touch Book b109's fourth-page code 37 then 22 (swapOpen); the put / clear: WC.padMap.putSwap / clearSwap on the tab on show; p74 THE SKILLS (A selects a button, the cursor on its skills: A bind, Y move, Right the gear); p72 B BOUND (PadMap m232: the bare B on the In combat tab takes a binding, its hold is Back - locked; Party mode's B too); p71 THE SKILL GEAR (feat/ctl-skill-gear; PadMap m230, Book b108; the user, 2026-12-09: "a little settings gear next to each skill so that we can have more space for the individual settings on both the main skill as well as the alternate (hold or double click) skills"): focus "modes" is the two gears now (mrow 1 the Press row's, 2 the Hold row's), A / Right opens that skill's page (focus "sheet", tc.sheet, tc.srow: PT_SHEET rows), B back to its gear; the In combat tab's pages carry the skill alert (WC.padMap.alertStep); p70 GENERAL, PROFESSIONS AND MOUNTS AS ONE TAB (Book b103; the user, 2026-12-07: "the binding menu in general is feeling congested, maybe we should combine the general, professions and mounts into one tab similar to the other menu?", then "Yes, build it"): CTABS = Spells, General, Extra, Macros; General lists its three sections under FOLDING HEADERS as Extra does (CG.GCATS gen / prof / mount: a header always, its entries while it is open; all open at first, tc.gshut the folded ones, the doc's `gf`), each section an icon grid of CG.COLS a row walked as drawn (CG.mstep: a header is a row of its own), A on a header folds / opens it, by touch Book b103's fourth-page codes 3-5 (touchGenFold); a spells-only chooser shows General and Professions, no Mounts; an older word ("professions", "mounts") lands on General; p69 A FINGER'S BIND (Book b102; the user, 2026-12-07: "when opening controller binds, and selecting bind, the D pad seems to not move over to the side of the window to move around the binds selection, instead moving on the left side basically closing the binding"): chooseOpen() = what A does on the button (or bar slot) the cursor is on - THIS chooser opens, so the D-pad walks it, A picks, B backs out (the app's Bind and Home's + used to open a chooser of the app's own the cursor knew nothing of); never with a chooser, a box or a carry up, nor on a locked bar (no Turn on count), refused in a fight; p68 BUTTON MODES (PadMap m226, Book b101): holdMode(col) = the app's setting for the chosen button's hold entry on the tab on show (WC.padMap.holdMode; out of combat; said back in padack "holdmode"); THE CHIPS BY THE D-PAD (the coordinator, 2026-12-07: "Make the new buttons reachable with the D-pad, the same way as the rest of the room's controls"): Right past the grid's right edge on a place with a hold = focus "modes" (the doc's mrow: 1 the main, 2 the second action, 3 the time), Up / Down / Left / Right among them, Left off the row's left end and B back to the grid, A the next value (WC.padMap.holdModeStep), refused in a fight; p67 MOUNTS, A TAB OF THEIR OWN (feat/wheel-game-windows; the owner, 2026-12-02, issue 651: "Also mounds should be options in controller bindings"): CTABS = Spells, General, Professions, MOUNTS, Extra, Macros (the app's ChooserTabs.ALL_TABS, same order); the Mounts tab lists the character's mounts (PadMap m33's list, its padmap order: the "extra" row counts them as before, a mount bound exactly as from Extra: the mount's spell on the button, no binding, macro or CVar) and Extra's categories lose "mount" (CG.CATS = cmd, ds, bind, item: fold codes 4-7); the sixth tab by touch = Book b96's fourth-page code 34; p66 L / R STEP THE CHOOSER'S TABS WHILE IT IS OPEN (the user on test 1550, 2026-12-01: "when binding a spell L and R should shift to the new bottom tabs until a spell is selected, after leaving that menu then it can return to the top tabs"): LB / RB (and the app's LB tap, touchShoulder) step the chooser's own tabs, no wrap, as D-pad Left / Right; a pick or B closes it and LB / RB are the situations again; Party mode's one-list chooser keeps the room's; p65 A SWAP MOVES ONLY THE TAB'S OWN SPELLS (PadMap m208; the user's ruling 2026-11-27): the carry keeps its tab (and its form); the In combat tab moves the In-combat entries only (PadMap move "combat" / moveFormFight), the Out of combat tab the bar only (move "normal"); a button with nothing on its fight layer is nothing to move on the In combat tab; p64 A FORM'S OWN IN-COMBAT SET ON EVERY LAYER (PadMap m204; a Druid's field report, 2026-11-26: "Regardless of which tab I'm on for each form changing them on one form changes it on everything"): with a form chosen on the In combat tab, ZL / ZR / ZL + ZR show and change THAT form's own set too (PadMap putCombatForm / clearCombatForm / formFight / putFight with the set), never the caster's fight spell the other forms share; the bare set as before (B stays the game's Back there; on a trigger set B is a place like any other); the caster chosen = the caster's own, which every form without its own entry keeps; p63 THE 1531 MERGE OF feat/hold-cast's REBUILD (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons", then "Yes, rebuild it that way"; test 1531 = the 1530 build (int/1529) with feat/hold-cast's rebuild merged in): p62 (no probe, no hold where a game binding sits) and p61 (the 1528b per-tab holds, B says why not) both kept, their notes below; nothing else changed; p62 HOLD TO CAST IN THE GAME (PadMap m194; after 1529's p61): no probe any more, so Y's hold chooser is there whenever the button can take a hold; a button whose press is a game binding (Bind's "a binding on a button": its chord is the game's own command, the router never hears it) has no hold - Y says "hold-bind" and nothing opens; p61 THE 1528b MERGE OF feat/hold-cast's PER-TAB HOLDS (the user on test 1528: "Wait the hold buttons are showing on my out of combat bar? It should be seperate"; and "I want to remove the hold option on B it conflicts too hard and does weird shit"): Y Bind hold picks the hold of the tab on show (PadMap m193), and on B it says why not (report "hold-b"); p60 THE HOLD SPELL BUTTON (the user's follow-up 2026-11-24: "Y on a hold to cast button by the bind button"): holdOpen = Y on the button the cursor is on (the app's touch: Book b80 page-3 code 28; was b79's 26, which is the swing's in 1528); the room's pane shows the button's Press and Hold rows only (the app); p59 HOLD TO CAST (PadMap m190; the user, 2026-11-24: "give another option in the controller menu to "hold to cast" on a button"): Y on a button = its HOLD chooser (every button incl. B, out of combat; the same five tabs, no game binding; Clear pinned), a finger on a row while it is open puts the hold too; the doc's chooser says `hold`; p58 THE CHOOSER AS A GRID (the user, 2026-11-20: "when assigning skills in the controller mode I dont like the list for the skills, can we make it better? maybe a grid similar to the AH ... the 5th tab could easily be a category in tab 4, we also need to add macros here as an option"; Book b73, PadMap m177): the chooser's tabs are Spells | General | Professions | Extra | Macros (CTABS): the three spell tabs and Macros are ICON GRIDS of CG.COLS (4) a row, walked as drawn (Up / Down a row - the same column or the row's last; Left / Right a cell, past a row's end the neighbour tab; Up off the first row the tab row; Down off the last row the pinned Clear); Extra keeps its list, its entries under FOLDING CATEGORY headers like the AH's (Commands, DS Forever = the old 5th tab "dstool", Controller, Mounts, Items: CG.CATS; all folded at first, A on a header opens or folds it, tc.xopen kept while the game runs; the doc says `xo`); MACROS: the player's own saved macros by name (PadMap m177 macList: ours left out), a pick goes on as a macro - a bar slot by the game's own cursor road (PadMap putMacro), the fight layer / a form / a base X / Y / A by putFight "macro" (m163), L3 / R3 their stick (m163), the tap-to-cast bar as ActionBar cb13 "macro" on the layer shown; never on the radial or where only spells go. By touch (Book b73's THIRD page, padtab 39, 38, 37 then N): 0-3 = the macro page pick (from 0 / 40 / 80 / 120) before the "extra" row's column (touchExtra), 4-8 = category k folded / opened; a chooser tab by touch is p57's touchChooserTab (CTABS' order, so k = 5 is Macros now); p56 SITUATIONS FIRST (the user, 2026-11-20, the Controller room's Option C; ActionBar cb15, Book b71): ONE row of situation tabs in the user's order, Out of combat ("normal") | In combat | Party mode | Spell radial (ROW: LB / RB and the tab row step it; TABS keeps every padtab number); NO SUB-TABS: each situation's page holds BOTH devices, the controller and under it the tap-to-cast bar (BARV: "castbar", "cbfight", and the new "pbar" = Party mode's bar, the layer "p"), and ONE cursor walks down from the controller into the bar (the rows per situation: ORDER, the new row "bar"): Down from a controller place with nothing under it = the bar's slot under its column, Up from a slot = the controller place over it (the bottom row first); LB / RB keep the device (on the bar: the next situation's bar at the same slot); B one step back (the chooser / box -> the page -> the tabs -> Home). Party mode's page: "Bar in Party mode" (cbpshow, the app's castBarPartyShow; A counted in `cbpn`, the add-on's copy WC.castBarPartyShow flips at once), its bar locked "cb-phidden" while it is off; padtab 39, 38 then 1 opens Party mode's bar by touch (Book b71); p55 CONTROLLER | TAP TO CAST (the user, 2026-11-19, the approved proposal D1-D10; ActionBar cb14, Book b70): the top row is WoW Defaults | In combat | Spell radial | Party mode (the Cast bar tab is no top tab any more, D1); WoW Defaults and In combat each have SUB-TABS, Controller | Tap to cast (SUBS): "castbar" = WoW Defaults > Tap to cast (p53's page as it was), "cbfight" = In combat > Tap to cast, the bar's new IN-COMBAT LAYER (CB.put / clear / move with the layer "f": a set fight slot replaces the slot in fights, an empty one keeps it). The cursor: the top tabs, then on WoW Defaults the sub-tabs and its page, on In combat the check boxes (Combat controls, Start attack on cast, Show tap-to-cast = the app's castBarCombat: each A counted in `cbsn`, the app flips it and tells the add-on 39 then 2 / 3), the sub-tabs, then the page; landing on a sub-tab opens it (gold arrows), each top tab remembers its sub-tab while the room is open (a fresh open: Controller); LB / RB the top tabs only; B one level back (the chooser / box, the page, the sub-tabs, the top tabs, then Home). The bar Off in the app (castBarTab nil): the Tap to cast pages show dimmed, A = "Turn on" (`cbon` counted, the app turns the bar on), nothing else. Show in combat off: In combat > Tap to cast is locked - A / X and every touch put answer one red pulse and "cb-hidden", its slots kept; padtab 39 then 1 opens In combat > Tap to cast by touch; p54 SMART RANGE IS GONE (the user, 2026-11-13: "Lets scrap the smart ranged attack"): p46-p48 are out - the In combat tab's box, Y's flip (Y does nothing on the tab again, as before p46), A's Melee / Range picker, the half chooser / Clear / Move, the padtabctl doc's srp / srh and the carry's h; padtab 39's codes 0-4 (touchSr) are gone and stay unused, the one-shot pick itself (srPick / srWants / srDrop) stays for the radial ops (5-18) and the cast bar (19-31); p53 THE CAST BAR TAB (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can assign anything from the 5 tabs"): a 6th tab "castbar" (shown only while the app's Tap-to-cast bar setting is not Off: Book b60's padtab 39 then 30 / 31 say so, kept in WowCompanionSpellsDB.castBarTab; 39 then 29 opens it by touch): its 8 slots in one row (Left / Right, Up the tab row), A = the chooser with all five tabs (the game bindings left out: a key is no cast), a pick puts it on the slot (ActionBar cb9 CB.put), Clear empties it, X moves it (CB.move: a swap onto a filled slot); the touch routes are the eight's own (button codes 1-8 = slots 1-8, the spell's two taps, the "extra" row, Clear, padtab 3 / 4 / 5); p52 p52 STICKS TAKE ANYTHING (the user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells and stuff to these, so any of those 5 controller tabs should be able to bind here"): L3 / R3 on WoW Defaults open the chooser with all five tabs (Spells, General, Professions, Extra, DS), the same rows as the eight, and every put goes on the stick (PadMap m157: its own secure button); X (Move) still refused (no bar slot: "bind-move"); a fight-layer pick by touch onto a stick is refused ("stick-normal": the sticks are WoW Defaults' only); p51 STICKS APART (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default, I also want those to be slightly smaller and moved away from the other two cross's to make it clear what they are."): L3 / R3 sit as a small pair of their own, centred below and between the two diamonds (the app draws them 64 px at 323 / 423, 790); their grid places follow (GRIDS 9 / 10 = { 2.2, 3 } / { 2.8, 3 }: the drawn x on the grid's columns, the 166 px between the diamonds one column): Down from the D-pad's Down = L3, Down from the face diamond's bottom = R3, L3 / R3 Left / Right between them; p50 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/multi-radial-v2's p49b next to p49, both kept; p49b: SEVERAL SPELL RADIALS back (feat/multi-radial-v2; p40 of 1.0.18): the plates = the radials + New, A on one = its settings (Name / Icon / Opening / Delete), the wheel = its spells + "+", no pages; the radial ops ride Book's padtab 39 + code 5-18 (38 / 39 are rank up / Smart Range now); p48 SMART RANGE: WHO HAS IT (PadMap m148; the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Y / A / touch offer Smart Range only where PadMap's srWhere says (the class; a Druid's Bear Form set, its form passed on to srToggle / srPut / srClear: the "sr-class" / "sr-bear" / "sr-form" notes elsewhere); the Melee half's chooser lists only the next-swing attacks the character knows; a form set's button carries its halves and box (here); no Move of a form's half; p47 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"): a Smart Range half's Clear goes straight off like its put (no box: the Clear box named the button's other half and said the wrong result); the box flip and the Melee / Range pick are refused while a button is carried (a stray tap on the Move page changed the hidden target button: "sr-carry"); p46 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): on the In combat tab Y (PAD4) flips the button's Smart Range box (PadMap m146 srToggle); with it on, A first asks Melee or Range (the small picker, `srp`), then the chooser opens for that half (spells only; its Clear row clears that half); X moves the picked half (onto the target's same half, PadMap srMove); the picked half is `srh` in the doc; by touch padtab 39 is the one-shot Smart Range pick and the padtab column after it says what (0 the box, 1 Melee, 2 Range, 3 the box on: the restore); p45 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): keepOn() for PadMap m144 (a backup restore's puts never mark a rank "picked on purpose"); p44 (review): the auto form only while the game SHOWS a stance bar (PadMap stanceShown: Ghost Wolf / Travel Form / an aura keep the plain set); a fresh open forgets ANY pick (form, cursor, auto); p44: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): until the player picks a form in the row (tc.formPicked), WoW Defaults' form is the one the player is in while the game lays a stance bar over a set (PadMap m142's OV.fe follows), so that set shows and edits the bar the game presses; the caster picked on purpose stays the caster; In combat keeps the caster until a pick (as before); a fresh room open forgets the pick; p43: ALL FIVE TABS ON EVERY In combat BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): a base X / Y / A, a form's own set and the bare D-pad with the DS WoW toolbar on too; an Extra / DS entry there goes on the fight layer (PadMap m141 putFight: the face store, the form's set, the slot), WoW Defaults untouched; a binding where no chord of ours can go (a base face, a form's set, the toolbar's D-pad) is refused with its reason (bind-fixed / bind-form / bind-dpad bar); spells only on the radial and out of combat's combat button; p41: THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; PadMap m132): an Extra / DS entry on the In combat tab goes on the button's fight layer only (PadMap.putFight), the WoW Defaults assignment stays out of combat; its box is a plain Set / Replace on the fight layer (Replace only when a fight spell / fight-layer entry is there, naming it; p40's "replace both" retired); Clear combat spell removes it; p40: an Extra / DS entry on the In combat tab always asks first (Replace, an empty button too): it changes the button out of combat as well, and the box says so; p39: THE IN COMBAT TAB'S CHOOSER HAS ALL FIVE TABS (the user, 2026-11-11, on 1428: "The in combat tab of the controller bindings is missing all 5 pages of options, it only shows the first 3"): Extra and DS on In combat too (a command, binding, mount or item goes on the button itself, a fight spell there gives way); the three spell tabs only where nothing but a fight spell can go (a base X / Y / A, a form's own set, the bare D-pad the DS WoW toolbar holds, the radial; out of combat a combat button, as before); p38: THE D-PAD'S LEFT / RIGHT MOVE THE PICK TOO (the user, 2026-11-11, the party grid: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate" - PadMap m131 moves the pick over the rows with all four directions): Left / Right are locked "moves the pick" places like Up / Down (note locked), no longer kept for raids; p37: THE PARTY MODE TAB ON THE NORMAL LAYERS' PICTURE (party_design.md B, the user's decisions 2026-11-11): the set row (ZL / ZR; ZL + ZR locked), the Touch row (Touch; Hold locked), the two diamonds (Up / Down move the pick, locked; Left / Right kept for raids, locked; A / X / Y as set; B locked) - ppos = the router's 8 positions, pset, ptouch, pfocus tabs / sets / touch / diam / right; the tab only while Party mode is allowed (WC.partyOk); p36: the DS WoW toolbar claims only WoW Defaults' bare D-pad, never In combat's (the user 2026-11-10: "The ds toolbar is overwriting my combat bar and it shouldn't, i should still be able to assign combat keys with it on"; PadMap m44 already casts them in fights); p35: the room bar's Left / Right / Open in no picker (the user 2026-11-10: "the home bar right left and open should be removed"; a button that has one keeps it); p34: the DS tab folded into WoW Defaults (its switch there, the toolbar's four on the bare D-pad; the tab kept for its padtab numbers, never shown) and the chooser's DS tab ("dstool": DS Forever's own commands, out of Extra); p33: the 5th tab, PARTY MODE (PARTY_BUILD.md 4.4: its cursor, chooser and puts); p32: the form row on the out-of-combat tab too (the game's own form bars); p49 STICK BUTTONS (GitHub #78; PadMap m150): WoW Defaults shows L3 / R3 (positions 9 / 10, under the diamonds, between them: GRIDS 9 / 10) for the game bindings only; A on one opens the chooser on Extra with the bindings alone (its only tab), Clear at the end; no Move, no spell, no command (said: "stick-binds"); In combat, the radial and Party never show them (the cursor walks 1-8 there; a tab change off WoW Defaults puts the cursor back on a button); by touch the one-shot talentn 38 pick before a button code 1 / 2 = L3 / R3; p48 SMART RANGE: WHO HAS IT (PadMap m148; the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Y / A / touch offer Smart Range only where PadMap's srWhere says (the class; a Druid's Bear Form set, its form passed on to srToggle / srPut / srClear: the "sr-class" / "sr-bear" / "sr-form" notes elsewhere); the Melee half's chooser lists only the next-swing attacks the character knows; a form set's button carries its halves and box (here); no Move of a form's half; p47 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"): a Smart Range half's Clear goes straight off like its put (no box: the Clear box named the button's other half and said the wrong result); the box flip and the Melee / Range pick are refused while a button is carried (a stray tap on the Move page changed the hidden target button: "sr-carry"); p46 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): on the In combat tab Y (PAD4) flips the button's Smart Range box (PadMap m146 srToggle); with it on, A first asks Melee or Range (the small picker, `srp`), then the chooser opens for that half (spells only; its Clear row clears that half); X moves the picked half (onto the target's same half, PadMap srMove); the picked half is `srh` in the doc; by touch padtab 39 is the one-shot Smart Range pick and the padtab column after it says what (0 the box, 1 Melee, 2 Range, 3 the box on: the restore); p45 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): keepOn() for PadMap m144 (a backup restore's puts never mark a rank "picked on purpose"); p44 (review): the auto form only while the game SHOWS a stance bar (PadMap stanceShown: Ghost Wolf / Travel Form / an aura keep the plain set); a fresh open forgets ANY pick (form, cursor, auto); p44: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): until the player picks a form in the row (tc.formPicked), WoW Defaults' form is the one the player is in while the game lays a stance bar over a set (PadMap m142's OV.fe follows), so that set shows and edits the bar the game presses; the caster picked on purpose stays the caster; In combat keeps the caster until a pick (as before); a fresh room open forgets the pick; p43: ALL FIVE TABS ON EVERY In combat BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): a base X / Y / A, a form's own set and the bare D-pad with the DS WoW toolbar on too; an Extra / DS entry there goes on the fight layer (PadMap m141 putFight: the face store, the form's set, the slot), WoW Defaults untouched; a binding where no chord of ours can go (a base face, a form's set, the toolbar's D-pad) is refused with its reason (bind-fixed / bind-form / bind-dpad bar); spells only on the radial and out of combat's combat button; p41: THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; PadMap m132): an Extra / DS entry on the In combat tab goes on the button's fight layer only (PadMap.putFight), the WoW Defaults assignment stays out of combat; its box is a plain Set / Replace on the fight layer (Replace only when a fight spell / fight-layer entry is there, naming it; p40's "replace both" retired); Clear combat spell removes it; p40: an Extra / DS entry on the In combat tab always asks first (Replace, an empty button too): it changes the button out of combat as well, and the box says so; p39: THE IN COMBAT TAB'S CHOOSER HAS ALL FIVE TABS (the user, 2026-11-11, on 1428: "The in combat tab of the controller bindings is missing all 5 pages of options, it only shows the first 3"): Extra and DS on In combat too (a command, binding, mount or item goes on the button itself, a fight spell there gives way); the three spell tabs only where nothing but a fight spell can go (a base X / Y / A, a form's own set, the bare D-pad the DS WoW toolbar holds, the radial; out of combat a combat button, as before); p38: THE D-PAD'S LEFT / RIGHT MOVE THE PICK TOO (the user, 2026-11-11, the party grid: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate" - PadMap m131 moves the pick over the rows with all four directions): Left / Right are locked "moves the pick" places like Up / Down (note locked), no longer kept for raids; p37: THE PARTY MODE TAB ON THE NORMAL LAYERS' PICTURE (party_design.md B, the user's decisions 2026-11-11): the set row (ZL / ZR; ZL + ZR locked), the Touch row (Touch; Hold locked), the two diamonds (Up / Down move the pick, locked; Left / Right kept for raids, locked; A / X / Y as set; B locked) - ppos = the router's 8 positions, pset, ptouch, pfocus tabs / sets / touch / diam / right; the tab only while Party mode is allowed (WC.partyOk); p36: the DS WoW toolbar claims only WoW Defaults' bare D-pad, never In combat's (the user 2026-11-10: "The ds toolbar is overwriting my combat bar and it shouldn't, i should still be able to assign combat keys with it on"; PadMap m44 already casts them in fights); p35: the room bar's Left / Right / Open in no picker (the user 2026-11-10: "the home bar right left and open should be removed"; a button that has one keeps it); p34: the DS tab folded into WoW Defaults (its switch there, the toolbar's four on the bare D-pad; the tab kept for its padtab numbers, never shown) and the chooser's DS tab ("dstool": DS Forever's own commands, out of Extra); p33: the 5th tab, PARTY MODE (PARTY_BUILD.md 4.4: its cursor, chooser and puts); p32: the form row on the out-of-combat tab too (the game's own form bars)p57 A FINGER ON A CHOOSER TAB IS THE CURSOR'S TAB (the user, 2026-11-20: "when touching a tab in the controller menu and pressing down after it goes back to the last tab that was open and goes down"): a finger on the chooser's Spells / General / Professions / Extra / DS tab changed only the app's picture, so Down went on in the list the cursor held. touchChooserTab(k) (Book b72: padtab 39, 38 then 5 + k) opens CTABS[k] at its first row with the cursor ON ITS TAB (Down = the first row, Left / Right the neighbours: the controller's own state); a tab the chooser does not show (a spells-only chooser's Extra / DS) or Party mode's one-list chooser takes nothing; p56 SITUATIONS FIRST (the user, 2026-11-20, the Controller room's Option C; ActionBar cb15, Book b71): ONE row of situation tabs in the user's order, Out of combat ("normal") | In combat | Party mode | Spell radial (ROW: LB / RB and the tab row step it; TABS keeps every padtab number); NO SUB-TABS: each situation's page holds BOTH devices, the controller and under it the tap-to-cast bar (BARV: "castbar", "cbfight", and the new "pbar" = Party mode's bar, the layer "p"), and ONE cursor walks down from the controller into the bar (the rows per situation: ORDER, the new row "bar"): Down from a controller place with nothing under it = the bar's slot under its column, Up from a slot = the controller place over it (the bottom row first); LB / RB keep the device (on the bar: the next situation's bar at the same slot); B one step back (the chooser / box -> the page -> the tabs -> Home). Party mode's page: "Bar in Party mode" (cbpshow, the app's castBarPartyShow; A counted in `cbpn`, the add-on's copy WC.castBarPartyShow flips at once), its bar locked "cb-phidden" while it is off; padtab 39, 38 then 1 opens Party mode's bar by touch (Book b71); p55 CONTROLLER | TAP TO CAST (the user, 2026-11-19, the approved proposal D1-D10; ActionBar cb14, Book b70): the top row is WoW Defaults | In combat | Spell radial | Party mode (the Cast bar tab is no top tab any more, D1); WoW Defaults and In combat each have SUB-TABS, Controller | Tap to cast (SUBS): "castbar" = WoW Defaults > Tap to cast (p53's page as it was), "cbfight" = In combat > Tap to cast, the bar's new IN-COMBAT LAYER (CB.put / clear / move with the layer "f": a set fight slot replaces the slot in fights, an empty one keeps it). The cursor: the top tabs, then on WoW Defaults the sub-tabs and its page, on In combat the check boxes (Combat controls, Start attack on cast, Show tap-to-cast = the app's castBarCombat: each A counted in `cbsn`, the app flips it and tells the add-on 39 then 2 / 3), the sub-tabs, then the page; landing on a sub-tab opens it (gold arrows), each top tab remembers its sub-tab while the room is open (a fresh open: Controller); LB / RB the top tabs only; B one level back (the chooser / box, the page, the sub-tabs, the top tabs, then Home). The bar Off in the app (castBarTab nil): the Tap to cast pages show dimmed, A = "Turn on" (`cbon` counted, the app turns the bar on), nothing else. Show in combat off: In combat > Tap to cast is locked - A / X and every touch put answer one red pulse and "cb-hidden", its slots kept; padtab 39 then 1 opens In combat > Tap to cast by touch; p54 SMART RANGE IS GONE (the user, 2026-11-13: "Lets scrap the smart ranged attack"): p46-p48 are out - the In combat tab's box, Y's flip (Y does nothing on the tab again, as before p46), A's Melee / Range picker, the half chooser / Clear / Move, the padtabctl doc's srp / srh and the carry's h; padtab 39's codes 0-4 (touchSr) are gone and stay unused, the one-shot pick itself (srPick / srWants / srDrop) stays for the radial ops (5-18) and the cast bar (19-31); p53 THE CAST BAR TAB (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can assign anything from the 5 tabs"): a 6th tab "castbar" (shown only while the app's Tap-to-cast bar setting is not Off: Book b60's padtab 39 then 30 / 31 say so, kept in WowCompanionSpellsDB.castBarTab; 39 then 29 opens it by touch): its 8 slots in one row (Left / Right, Up the tab row), A = the chooser with all five tabs (the game bindings left out: a key is no cast), a pick puts it on the slot (ActionBar cb9 CB.put), Clear empties it, X moves it (CB.move: a swap onto a filled slot); the touch routes are the eight's own (button codes 1-8 = slots 1-8, the spell's two taps, the "extra" row, Clear, padtab 3 / 4 / 5); p52 p52 STICKS TAKE ANYTHING (the user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells and stuff to these, so any of those 5 controller tabs should be able to bind here"): L3 / R3 on WoW Defaults open the chooser with all five tabs (Spells, General, Professions, Extra, DS), the same rows as the eight, and every put goes on the stick (PadMap m157: its own secure button); X (Move) still refused (no bar slot: "bind-move"); a fight-layer pick by touch onto a stick is refused ("stick-normal": the sticks are WoW Defaults' only); p51 STICKS APART (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default, I also want those to be slightly smaller and moved away from the other two cross's to make it clear what they are."): L3 / R3 sit as a small pair of their own, centred below and between the two diamonds (the app draws them 64 px at 323 / 423, 790); their grid places follow (GRIDS 9 / 10 = { 2.2, 3 } / { 2.8, 3 }: the drawn x on the grid's columns, the 166 px between the diamonds one column): Down from the D-pad's Down = L3, Down from the face diamond's bottom = R3, L3 / R3 Left / Right between them; p50 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/multi-radial-v2's p49b next to p49, both kept; p49b: SEVERAL SPELL RADIALS back (feat/multi-radial-v2; p40 of 1.0.18): the plates = the radials + New, A on one = its settings (Name / Icon / Opening / Delete), the wheel = its spells + "+", no pages; the radial ops ride Book's padtab 39 + code 5-18 (38 / 39 are rank up / Smart Range now); p48 SMART RANGE: WHO HAS IT (PadMap m148; the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Y / A / touch offer Smart Range only where PadMap's srWhere says (the class; a Druid's Bear Form set, its form passed on to srToggle / srPut / srClear: the "sr-class" / "sr-bear" / "sr-form" notes elsewhere); the Melee half's chooser lists only the next-swing attacks the character knows; a form set's button carries its halves and box (here); no Move of a form's half; p47 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"): a Smart Range half's Clear goes straight off like its put (no box: the Clear box named the button's other half and said the wrong result); the box flip and the Melee / Range pick are refused while a button is carried (a stray tap on the Move page changed the hidden target button: "sr-carry"); p46 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): on the In combat tab Y (PAD4) flips the button's Smart Range box (PadMap m146 srToggle); with it on, A first asks Melee or Range (the small picker, `srp`), then the chooser opens for that half (spells only; its Clear row clears that half); X moves the picked half (onto the target's same half, PadMap srMove); the picked half is `srh` in the doc; by touch padtab 39 is the one-shot Smart Range pick and the padtab column after it says what (0 the box, 1 Melee, 2 Range, 3 the box on: the restore); p45 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): keepOn() for PadMap m144 (a backup restore's puts never mark a rank "picked on purpose"); p44 (review): the auto form only while the game SHOWS a stance bar (PadMap stanceShown: Ghost Wolf / Travel Form / an aura keep the plain set); a fresh open forgets ANY pick (form, cursor, auto); p44: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): until the player picks a form in the row (tc.formPicked), WoW Defaults' form is the one the player is in while the game lays a stance bar over a set (PadMap m142's OV.fe follows), so that set shows and edits the bar the game presses; the caster picked on purpose stays the caster; In combat keeps the caster until a pick (as before); a fresh room open forgets the pick; p43: ALL FIVE TABS ON EVERY In combat BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): a base X / Y / A, a form's own set and the bare D-pad with the DS WoW toolbar on too; an Extra / DS entry there goes on the fight layer (PadMap m141 putFight: the face store, the form's set, the slot), WoW Defaults untouched; a binding where no chord of ours can go (a base face, a form's set, the toolbar's D-pad) is refused with its reason (bind-fixed / bind-form / bind-dpad bar); spells only on the radial and out of combat's combat button; p41: THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; PadMap m132): an Extra / DS entry on the In combat tab goes on the button's fight layer only (PadMap.putFight), the WoW Defaults assignment stays out of combat; its box is a plain Set / Replace on the fight layer (Replace only when a fight spell / fight-layer entry is there, naming it; p40's "replace both" retired); Clear combat spell removes it; p40: an Extra / DS entry on the In combat tab always asks first (Replace, an empty button too): it changes the button out of combat as well, and the box says so; p39: THE IN COMBAT TAB'S CHOOSER HAS ALL FIVE TABS (the user, 2026-11-11, on 1428: "The in combat tab of the controller bindings is missing all 5 pages of options, it only shows the first 3"): Extra and DS on In combat too (a command, binding, mount or item goes on the button itself, a fight spell there gives way); the three spell tabs only where nothing but a fight spell can go (a base X / Y / A, a form's own set, the bare D-pad the DS WoW toolbar holds, the radial; out of combat a combat button, as before); p38: THE D-PAD'S LEFT / RIGHT MOVE THE PICK TOO (the user, 2026-11-11, the party grid: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate" - PadMap m131 moves the pick over the rows with all four directions): Left / Right are locked "moves the pick" places like Up / Down (note locked), no longer kept for raids; p37: THE PARTY MODE TAB ON THE NORMAL LAYERS' PICTURE (party_design.md B, the user's decisions 2026-11-11): the set row (ZL / ZR; ZL + ZR locked), the Touch row (Touch; Hold locked), the two diamonds (Up / Down move the pick, locked; Left / Right kept for raids, locked; A / X / Y as set; B locked) - ppos = the router's 8 positions, pset, ptouch, pfocus tabs / sets / touch / diam / right; the tab only while Party mode is allowed (WC.partyOk); p36: the DS WoW toolbar claims only WoW Defaults' bare D-pad, never In combat's (the user 2026-11-10: "The ds toolbar is overwriting my combat bar and it shouldn't, i should still be able to assign combat keys with it on"; PadMap m44 already casts them in fights); p35: the room bar's Left / Right / Open in no picker (the user 2026-11-10: "the home bar right left and open should be removed"; a button that has one keeps it); p34: the DS tab folded into WoW Defaults (its switch there, the toolbar's four on the bare D-pad; the tab kept for its padtab numbers, never shown) and the chooser's DS tab ("dstool": DS Forever's own commands, out of Extra); p33: the 5th tab, PARTY MODE (PARTY_BUILD.md 4.4: its cursor, chooser and puts); p32: the form row on the out-of-combat tab too (the game's own form bars); p49 STICK BUTTONS (GitHub #78; PadMap m150): WoW Defaults shows L3 / R3 (positions 9 / 10, under the diamonds, between them: GRIDS 9 / 10) for the game bindings only; A on one opens the chooser on Extra with the bindings alone (its only tab), Clear at the end; no Move, no spell, no command (said: "stick-binds"); In combat, the radial and Party never show them (the cursor walks 1-8 there; a tab change off WoW Defaults puts the cursor back on a button); by touch the one-shot talentn 38 pick before a button code 1 / 2 = L3 / R3; p48 SMART RANGE: WHO HAS IT (PadMap m148; the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Y / A / touch offer Smart Range only where PadMap's srWhere says (the class; a Druid's Bear Form set, its form passed on to srToggle / srPut / srClear: the "sr-class" / "sr-bear" / "sr-form" notes elsewhere); the Melee half's chooser lists only the next-swing attacks the character knows; a form set's button carries its halves and box (here); no Move of a form's half; p47 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"): a Smart Range half's Clear goes straight off like its put (no box: the Clear box named the button's other half and said the wrong result); the box flip and the Melee / Range pick are refused while a button is carried (a stray tap on the Move page changed the hidden target button: "sr-carry"); p46 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): on the In combat tab Y (PAD4) flips the button's Smart Range box (PadMap m146 srToggle); with it on, A first asks Melee or Range (the small picker, `srp`), then the chooser opens for that half (spells only; its Clear row clears that half); X moves the picked half (onto the target's same half, PadMap srMove); the picked half is `srh` in the doc; by touch padtab 39 is the one-shot Smart Range pick and the padtab column after it says what (0 the box, 1 Melee, 2 Range, 3 the box on: the restore); p45 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): keepOn() for PadMap m144 (a backup restore's puts never mark a rank "picked on purpose"); p44 (review): the auto form only while the game SHOWS a stance bar (PadMap stanceShown: Ghost Wolf / Travel Form / an aura keep the plain set); a fresh open forgets ANY pick (form, cursor, auto); p44: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): until the player picks a form in the row (tc.formPicked), WoW Defaults' form is the one the player is in while the game lays a stance bar over a set (PadMap m142's OV.fe follows), so that set shows and edits the bar the game presses; the caster picked on purpose stays the caster; In combat keeps the caster until a pick (as before); a fresh room open forgets the pick; p43: ALL FIVE TABS ON EVERY In combat BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): a base X / Y / A, a form's own set and the bare D-pad with the DS WoW toolbar on too; an Extra / DS entry there goes on the fight layer (PadMap m141 putFight: the face store, the form's set, the slot), WoW Defaults untouched; a binding where no chord of ours can go (a base face, a form's set, the toolbar's D-pad) is refused with its reason (bind-fixed / bind-form / bind-dpad bar); spells only on the radial and out of combat's combat button; p41: THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; PadMap m132): an Extra / DS entry on the In combat tab goes on the button's fight layer only (PadMap.putFight), the WoW Defaults assignment stays out of combat; its box is a plain Set / Replace on the fight layer (Replace only when a fight spell / fight-layer entry is there, naming it; p40's "replace both" retired); Clear combat spell removes it; p40: an Extra / DS entry on the In combat tab always asks first (Replace, an empty button too): it changes the button out of combat as well, and the box says so; p39: THE IN COMBAT TAB'S CHOOSER HAS ALL FIVE TABS (the user, 2026-11-11, on 1428: "The in combat tab of the controller bindings is missing all 5 pages of options, it only shows the first 3"): Extra and DS on In combat too (a command, binding, mount or item goes on the button itself, a fight spell there gives way); the three spell tabs only where nothing but a fight spell can go (a base X / Y / A, a form's own set, the bare D-pad the DS WoW toolbar holds, the radial; out of combat a combat button, as before); p38: THE D-PAD'S LEFT / RIGHT MOVE THE PICK TOO (the user, 2026-11-11, the party grid: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate" - PadMap m131 moves the pick over the rows with all four directions): Left / Right are locked "moves the pick" places like Up / Down (note locked), no longer kept for raids; p37: THE PARTY MODE TAB ON THE NORMAL LAYERS' PICTURE (party_design.md B, the user's decisions 2026-11-11): the set row (ZL / ZR; ZL + ZR locked), the Touch row (Touch; Hold locked), the two diamonds (Up / Down move the pick, locked; Left / Right kept for raids, locked; A / X / Y as set; B locked) - ppos = the router's 8 positions, pset, ptouch, pfocus tabs / sets / touch / diam / right; the tab only while Party mode is allowed (WC.partyOk); p36: the DS WoW toolbar claims only WoW Defaults' bare D-pad, never In combat's (the user 2026-11-10: "The ds toolbar is overwriting my combat bar and it shouldn't, i should still be able to assign combat keys with it on"; PadMap m44 already casts them in fights); p35: the room bar's Left / Right / Open in no picker (the user 2026-11-10: "the home bar right left and open should be removed"; a button that has one keeps it); p34: the DS tab folded into WoW Defaults (its switch there, the toolbar's four on the bare D-pad; the tab kept for its padtab numbers, never shown) and the chooser's DS tab ("dstool": DS Forever's own commands, out of Extra); p33: the 5th tab, PARTY MODE (PARTY_BUILD.md 4.4: its cursor, chooser and puts); p32: the form row on the out-of-combat tab too (the game's own form bars)
-- the eight on a grid for the D-pad (the SPEC's two diamonds side by side): column, row; positions 1-4 the D-pad's left / up / right / down
local GRIDS = {
    plain = { { 0, 1 }, { 1, 0 }, { 2, 1 }, { 1, 2 }, { 3, 1 }, { 4, 0 }, { 5, 1 }, { 4, 2 }, { 2.2, 3 }, { 2.8, 3 } },   -- 5-8 left / top / right / bottom; p51: 9 / 10 the sticks, below
    swap  = { { 0, 1 }, { 1, 0 }, { 2, 1 }, { 1, 2 }, { 4, 0 }, { 3, 1 }, { 4, 2 }, { 5, 1 }, { 2.2, 3 }, { 2.8, 3 } },   -- Nintendo: 5 top, 6 left, 7 bottom, 8 right
}
-- p49 (PadMap m150): positions 9 / 10 = L3 / R3, on WoW Defaults only (the In combat tab, the radial, Party: the eight)
GRIDS.STICK = { [9] = true, [10] = true }
local function db()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    return _G.WowCompanionSpellsDB
end
local function layout() return db().padLayout == "plain" and "plain" or "swap" end
local DIRS = { PADDUP = { 0, -1 }, PADDDOWN = { 0, 1 }, PADDLEFT = { -1, 0 }, PADDRIGHT = { 1, 0 } }

-- p9 THE TABS, in the user's order; "normal" = WoW Defaults (the name the app has always read), "combat" = In combat
-- p16 THE SPELL RADIAL's tab (the user's picks 2026-10-07: "A: You choose" -- up to 8 per page, 3 pages, filled in the Controller room like buttons): its 3 pages on the
-- page plates ("rpages", where the set plates are), its 8 slices drawn AS THE WHEEL ITSELF (UI Art 2026-10-07: slice 1 up, clockwise, as
-- Home's wheel; Left / Right step round it counter-clockwise / clockwise, Up goes to the page plates, Down does nothing), filled through
-- SpellRadial.lua (WC.spellRadial: put / clear / move). Its chooser: Spells / General / Professions (no Extra: a radial casts spells).
-- p33 PARTY MODE (PARTY_BUILD.md 4.4): the 5th tab, "party" (PadMap m77's slots, Y's In combat action, Touch, Smart Y's party list)
local TABS = { "normal", "ds", "combat", "radial", "party", "castbar", "cbfight", "pbar", "castbar2", "castbar3" }   -- p79: 9 / 10, bars 2 / 3   -- p53: the 6th, the Cast bar (ActionBar cb9); p55: the 7th, In combat > Tap to cast; p56: the 8th, Party mode's bar
-- p55: each view's TOP tab (its situation); p56: the sub-tabs are gone - a situation's bar view is the cursor on its bar
local TOP = { normal = "normal", ds = "normal", castbar = "normal", combat = "combat", cbfight = "combat", radial = "radial", party = "party",
              pbar = "party", castbar2 = "normal", castbar3 = "normal" }           -- p79: bars 2 / 3 are Out of combat's pages
local function top(v) return TOP[v] or "normal" end
-- p56 THE SITUATIONS' ROW (the user's Option C order): LB / RB and the tab row step it; the tab numbers (tcur) stay TABS' own
local ROW = { "normal", "combat", "party", "radial" }
-- p56: each situation's controller view and its bar view (the bar's layer: nil, "f", "p")
local CTLV = { normal = "normal", combat = "combat", party = "party" }
local BARV = { normal = "castbar", combat = "cbfight", party = "pbar" }
-- each tab's switches ("as drawn"); "rmode" (the radial's Hold / Tap) is A on the DS tab's Up
-- p34 (the user 2026-11-10: "consolidate the Controller menu. move the DS wow toolbar check box to the Wow defaults tab, when its
-- selected replace those buttons with the DS WoW toolbar buttons, when uncheck it goes back to the normal D-pad skills"): the switch is
-- WoW Defaults' own; "ds" stays in TABS (every padtab column keeps its number) but is never shown or stepped onto
local SWITCHES = { normal = { "dpad" }, ds = { "dpad" }, combat = { "cc", "sa", "cbshow" }, radial = {}, party = { "cbpshow" }, castbar = { "dpad" },
                   cbfight = { "cc", "sa", "cbshow" }, pbar = { "cbpshow" }, castbar2 = { "dpad" }, castbar3 = { "dpad" } }   -- p79  -- p55 (D5c): Show tap-to-cast with the In combat checks; p56: Bar in Party mode
-- the rows from the top, per tab
-- p19: the DS tab's "cleanup" row (PadMap m41 S1, the user's pick 2026-10-09: "a 'Clean up this character' button in the Controller
-- room's DS tab lists exactly what goes; one yes per character"): under the D-pad, only while the plan has something
-- p21: "shared" (PadMap m42, the user's answer 2026-10-09 "Last, separately"): the shared DS macros' own button, beside the clean-up's on
-- the left page's bottom (shared left, cleanup right); Left / Right between the two, Up back to the D-pad
-- p29 (f-combat-forms): the In combat tab's "forms" row (Caster | the character's forms / stances), only while it has forms
-- p32 (the user's pick A on test20): the out-of-combat tab's form row too, the GAME's own form bars (PadMap m57), while the game puts one
-- p55: WoW Defaults' sub-tabs right under the top tabs; In combat's under its check boxes (the user: "under the check boxes")
-- p56: per SITUATION (a bar view walks its situation's rows): the settings chips, the controller's rows, then "bar" (the bar's 8)
local ORDER = { normal = { "tabs", "switches", "forms", "sets", "buttons", "bar" }, ds = { "tabs", "switches", "dpad" },
                combat = { "tabs", "switches", "forms", "sets", "buttons", "bar" },
                radial = { "tabs", "rpages", "buttons" }, party = { "tabs", "switches", "psets", "ptouch", "pdiam", "bar" } }   -- p37: the party tab's rows
local HOME_FOCUS = { normal = "buttons", ds = "dpad", combat = "buttons", radial = "rpages", party = "pdiam", castbar = "buttons", cbfight = "buttons",
                     pbar = "buttons", castbar2 = "buttons", castbar3 = "buttons" }   -- p79
-- p53 THE CAST BAR TAB: ActionBar cb9's bar (WC.castBar: at / put / clear / move); its 8 slots = tc.pos 1-8, one row
local CB_N = 8
local function CBAR() return (type(WC.castBar) == "table" and type(WC.castBar.put) == "function") and WC.castBar or nil end
local function SR() return type(WC.spellRadial) == "table" and WC.spellRadial or nil end
-- p40 SEVERAL SPELL RADIALS (the user's picks 2026-11-08: "create new radial on that tab ... select them from a list to edit each"; "A on its
-- plate": the settings; "no empty slots ... evenly distributed"): the plates row = the character's radials (slots, Radial.lua q2) + "New"
-- (while fewer than 6); the cursor LANDING on a radial shows it (p10's rule); A on a radial = its settings on the right page (focus "rset":
-- 1 Name, 2 Icon, 3 Opening (Hold / Tap), 4 Delete; Up / Down, A acts, B back to the plates); A on New makes one. The wheel = the
-- radial's spells in order + a "+" place while fewer than 8 (Left / Right round it, Up the plates). Name, Icon and Opening are the APP's
-- (per character, per radial): A on Name / Icon opens a box ("rname" / "ricon") whose presses go to the app as events (`rev`), until the
-- app says it is done (touch radial op 13); A on Opening is an event the app acts on. Delete: A, then A again within DEL_S.
local DEL_S = 3
local function rSlots() local sr = SR(); return (sr and type(sr.slots) == "function") and sr.slots() or {} end
local function rCount(r) local sr = SR(); return (sr and type(sr.count) == "function") and sr.count(r) or 0 end
-- the wheel's places: its spells, then the "+" while there is room
local function rShown(r) local n = rCount(r); return n + ((n < 8) and 1 or 0) end
-- the plates' entries: each radial's slot, then "new" while there is room
local function rPlates() local out = rSlots(); if #out < 6 then out[#out + 1] = "new" end return out end

-- `view`: the tab ("normal" = WoW Defaults, "ds", "combat" = In combat)
local tc = { on = false, focus = "buttons", set = 1, pos = 1, chooser = nil, box = nil, note = nil, view = "normal",
             tcur = 1, sw = 1, scur = 2, dpos = 2, carry = nil, rpage = 1, form = 0, fcur = 0, formPicked = false, ppos = 8, pright = 1, pset = 1, ptouch = 1,
             rplate = 1, rrow = 1, revn = 0, mrow = 1, srow = 1,
             cbsn = 0, cbon = 0, cbpn = 0, cpos = 8, bpos = 1, xopen = {}, gshut = {}, cbmore = 0 }   -- p79: the app's More bars (0-2)   -- p58: Extra's open categories      -- p55: Show / Turn on counts; p56: Bar in Party mode's, the controller's and the bar's places
local PT = {}                   -- p33: the Party tab's functions (filled at the end of this file)
local PTX = {}                  -- p75 / p76: the button's In melee row (PadMap m240; filled below)
-- p58 THE CHOOSER AS A GRID: the grid tabs and their columns (the app's ChooserGrid.COLS), Extra's folding categories in their order
local CG = { COLS = 4, GRID = { spells = true, macros = true },
             CATS = { "cmd", "ds", "bind", "item" },      -- p67: "mount" is the Mounts tab now
             GCATS = { "gen", "prof", "mount" } }          -- p70: the General tab's three sections (General, Professions, Mounts)
local function cbView(v) v = v or tc.view; return v == "castbar" or v == "cbfight" or v == "pbar" or v == "castbar2" or v == "castbar3" end   -- p79: bars 2 / 3
-- p79: the bar pages Y steps through on Out of combat (bar 1, then bars 2 / 3 while the app has them on); a view's bar number
local XBAR = { castbar = 1, castbar2 = 2, castbar3 = 3 }
local XVIEW = { "castbar", "castbar2", "castbar3" }
local function xOn(v) local b = XBAR[v]; return b ~= nil and b - 1 <= (tc.cbmore or 0) end      -- p55: a Tap to cast page; p56: Party mode's
local PFOCUS = { tabs = "tabs", psets = "sets", ptouch = "touch", pdiam = "diam", pright = "right", switches = "sw" }      -- p37: the doc's pfocus; p56: the chip
-- p25 THE KEEP MODE (Book b36's quiet enter; test22 device: two of the restore's taps were lost, the "combat layer" pick among them, so
-- the In-combat spell went onto the GAME's bar slot as a plain spell): while the app restores its backup, a spell is ONLY ever an
-- In-combat setting (the overlay / a face's fight spell), and only right after a FRESH set AND button pick; nothing else acts
local keep = { on = false, set = false, pos = false, at = 0 }
local KEEP_S = 60               -- a lost leave tap never leaves the keep mode on: it ends by itself
local function keepOn() if keep.on and GetTime() - keep.at > KEEP_S then keep.on = false end return keep.on end
local EXTRA_PICK_S = 2          -- p12: an extra tap's page pick is fresh this long (the pad owner's PICK_SECONDS)
local COMBAT_PICK_S = 3         -- a touch's "combat layer" pick (talentn 39) counts for the action that follows within this many seconds

local function PM() return type(WC.padMap) == "table" and WC.padMap or nil end
local function inCombat()
    local ok, v = pcall(function() return InCombatLockdown() end)
    return ok and v == true
end
local function tabIndex(v) for i, t in ipairs(TABS) do if t == v then return i end end return 1 end
-- p34: the tabs the room shows; LB / RB / the tab row step over the hidden one
-- p55: the sub-views ("castbar", "cbfight") are never TOP tabs: their top tab's sub-tab row reaches them
local HIDDEN = { ds = true, castbar = true, cbfight = true, pbar = true, castbar2 = true, castbar3 = true }   -- p79
-- p37 (party_design.md B): the Party mode tab shows only while Party mode is allowed (Hub's experimental switch: WC.partyOk)
local function hidden(v)
    return HIDDEN[v] == true or (v == "party" and WC.partyOk ~= true)
end
-- p55: the app's bar is Off (Book b60's 39 then 31; on = 30): the Tap to cast pages are dimmed, A = "Turn on"
local function cbOff() return db().castBarTab == false end
-- p55 (D5): Show in combat (the app's castBarCombat; Book b70's 39 then 2 / 3, kept by ActionBar cb14)
local function cbShowOn() local cb = CBAR(); return cb ~= nil and type(cb.show) == "function" and cb.show() == true end
-- p56: Bar in Party mode (the app's castBarPartyShow; ActionBar cb15 keeps the add-on's copy: on unless told off)
local function cbPShowOn() local cb = CBAR(); return cb ~= nil and type(cb.pshow) == "function" and cb.pshow() == true end
-- p55: why a Tap to cast page takes nothing now: "cb-off" (the bar is Off), "cb-hidden" (In combat > Tap to cast, Show off); nil = free
local function cbLock()
    if not cbView() then return nil end
    if tc.view == "castbar2" or tc.view == "castbar3" then return nil end         -- p79: bars 2 / 3 are never locked (ActionBar cb24)
    if cbOff() then return "cb-off" end
    if tc.view == "cbfight" and not cbShowOn() then return "cb-hidden" end
    if tc.view == "pbar" and not cbPShowOn() then return "cb-phidden" end         -- p56: Bar in Party mode off
    return nil
end
-- the layer a Tap to cast page edits (ActionBar cb14): "f" = the in-combat layer; p56 (cb15): "p" = Party mode's
local function cbLayer() return tc.view == "cbfight" and "f" or tc.view == "pbar" and "p" or tc.view == "castbar2" and 2 or tc.view == "castbar3" and 3 or nil end   -- p79: 2 / 3
local shownSet                  -- below
-- p56: the situation after / before [v]'s on the row (LB / RB, the tab row), over the hidden one; its TABS number (nil = an end)
local function tabStep(i, d)
    local at = 1
    for k, t in ipairs(ROW) do if t == top(TABS[i] or "normal") then at = k end end
    local j = at + d
    while ROW[j] and hidden(ROW[j]) do j = j + d end
    if not ROW[j] then return nil end
    for k, t in ipairs(TABS) do if t == ROW[j] then return k end end
    return nil
end
-- p34: the bare D-pad is the DS WoW toolbar's while it is on (WoW Defaults and In combat show its four there): nothing goes on it
local function toolbarHas(pos)
    if tc.view ~= "normal" or pos > 4 or shownSet() ~= 1 then return false end      -- p36: In combat's D-pad takes fight spells
    local pm = PM()
    local ok, st = pcall(function() return pm and type(pm.dpadState) == "function" and pm.dpadState() end)
    return ok and type(st) == "table" and st.want == true
end

-- the set a press is in: a held trigger's (the game's active set) wins over the one chosen by touch or the set buttons
-- p26 (b-bind-hold-triggers, the user 2026-10-13: "after choosing Bind while holding ZL / ZR, the layer should stay held until the bind
-- completes, even if the triggers are released"): the set is LATCHED when the chooser opens (tc.lock) and kept while the chooser or its
-- box is up; releasing the trigger no longer drops the spell onto the base set
shownSet = function()
    if tc.lock and (tc.chooser or tc.box) then return tc.lock end
    if type(WC.spellsActiveSet) == "function" then
        local ok, a = pcall(WC.spellsActiveSet)
        if ok and type(a) == "number" and a >= 2 and a <= 4 then return a end
    end
    return tc.set
end

local rows                      -- below: the chooser's rows (the report names the one under the cursor)
local fightView     -- p26 below: the chooser's layout (p28: the tab's own; the user's pick "No flip in the chooser")
-- p40 the radial on show (tc.rpage = its slot): its spells in order
local function radialPage()
    local sr = SR()
    return (sr and type(sr.ids) == "function" and sr.has(tc.rpage)) and sr.ids(tc.rpage) or {}
end
local formList                  -- below
-- p44 (issue #179): no form picked yet = WoW Defaults shows the ACTIVE form's bar while the game lays a stance bar over a set
-- (tc.formAuto = the form put there this way; In combat and out of every stance it goes back to the caster's)
local function formAuto()
    if tc.formPicked then return end
    local want, at = 0, 0
    local pm = PM()
    local shown = (tc.view == "normal" and pm and type(pm.stanceShown) == "function") and pm.stanceShown() or nil
    if shown then
        for k, f in ipairs(formList()) do if f.id == shown then want, at = f.id, k end end
    end
    if tc.form ~= 0 and tc.form ~= tc.formAuto then return end          -- a form set some other way counts as a pick
    if want ~= tc.form then tc.form, tc.fcur = want, at end
    tc.formAuto = want ~= 0 and want or nil
end
-- p40 keep the radial cursor on things that exist: the slot shown, the plate cursor, the wheel place
local function rFix()
    local sr = SR()
    if not sr or type(sr.has) ~= "function" then return end
    if not sr.has(tc.rpage) then tc.rpage = rSlots()[1] or 0 end
    local plates = rPlates()
    if tc.rplate < 1 or tc.rplate > #plates then
        tc.rplate = 1
        for i, v in ipairs(plates) do if v == tc.rpage then tc.rplate = i end end
    end
    if tc.rpage == 0 and (tc.focus == "buttons" or tc.focus == "rset") then tc.focus = "rpages" end
    tc.pos = math.max(1, math.min(tc.pos, math.max(1, rShown(tc.rpage))))
end
-- an event for the app (`rev`: what, numbered so the same one twice is two)
local function rEvent(what) tc.revn = (tc.revn or 0) + 1; tc.rev = what end
local function report(note)
    tc.note = note or tc.note
    formAuto()
    if tc.view == "radial" then rFix() end
    local pm = PM()
    -- p32: the form chosen on the out-of-combat tab is the one whose own bar the room shows and edits (PadMap m57); else the caster's
    if pm and type(pm.formEdit) == "function" then
        pcall(pm.formEdit, (tc.on and tc.view == "normal" and tc.form and tc.form ~= 0) and tc.form or 0)
    end
    local box = tc.box and { kind = tc.box.kind, what = tc.box.thing and (tc.box.thing.key or tc.box.thing.id) or nil,  -- p12: a mount / item's key
                             thing = tc.box.thing and tc.box.thing.kind or nil } or nil
    -- the row under the chooser's cursor, by what it is (a spell id, a command key, "clear"): the app finds it in ITS list by that
    local ch = nil
    if tc.chooser then
        local r = rows()[tc.chooser.row]
        -- a mount / an item row is named by its key ("m:<id>" / "i:<id>"): a mount and an item may share a number
        -- p58: a macro by "mc:<name>", a category header by "h:<cat>"
        local rid = r and ((r.kind == "mount" or r.kind == "item") and r.key or r.kind == "macro" and ("mc:" .. r.key)
            or r.kind == "head" and ("h:" .. r.key) or (r.id or r.key or r.kind)) or nil
        ch = { list = tc.chooser.list, row = tc.chooser.row, id = rid, tabs = tc.chooser.tabs or nil, hold = tc.chooser.hold or nil,   -- p59
               swap = tc.chooser.swap or nil }                                                 -- p75: the In melee row's chooser
    end
    WC.send(WC.encode({ type = "padtabctl", v = CV, c = {
        on = tc.on or nil, focus = tc.focus, set = tc.set, shown = shownSet(), pos = tc.pos, page = pm and pm.page() or 1,
        chooser = ch, box = box, lay = layout(), view = tc.view, note = tc.note, xo = CG.open(), gf = CG.gshutStr(),
        tcur = tc.tcur, sw = tc.sw, scur = tc.scur, dpos = tc.dpos,
        carry = tc.carry and { set = tc.carry.set, pos = tc.carry.pos, page = tc.carry.page } or nil,
        rpage = tc.view == "radial" and tc.rpage or nil, rad = tc.view == "radial" and radialPage() or nil,
        -- p40: the radials (slots), the plate cursor, the settings row, an open Name / Icon box, the last event, a Delete waiting
        rslots = tc.view == "radial" and rSlots() or nil, rplate = tc.view == "radial" and tc.rplate or nil,
        rrow = tc.view == "radial" and tc.rrow or nil,
        krow = tc.focus == "skills" and tc.krow or nil,                -- p74: the skill under the cursor (1 Press, 2 Hold)
        -- p75 / p76: the chosen button has the In melee row (its skills' krow 3; the In combat tab only)
        xr = (PTX.meleeThere and PTX.meleeThere()) and 1 or nil,
        mrow = tc.focus == "modes" and tc.mrow or nil,                 -- p71: the gear under the cursor (its place in the gears' list)
        mg = tc.focus == "modes" and PTX.gearId and PTX.gearId() or nil,   -- p76: that gear's row (1 Press, 2 Hold, 3 In melee)
        sheet = tc.focus == "sheet" and tc.sheet or nil, srow = tc.focus == "sheet" and tc.srow or nil,   -- p71: the skill's page, its row
        rbox = (tc.view == "radial" and tc.box and (tc.box.kind == "rname" or tc.box.kind == "ricon")) and tc.box.kind or nil,
        revn = tc.view == "radial" and tc.revn or nil, rev = tc.view == "radial" and tc.rev or nil,
        rdel = (tc.view == "radial" and tc.rdel and GetTime() - tc.rdel <= DEL_S) and true or nil,
        form = tc.form ~= 0 and tc.form or nil, fcur = tc.view == "combat" and tc.fcur or nil,
        ppos = tc.view == "party" and tc.ppos or nil, pright = tc.view == "party" and (tc.pright - 1) or nil,   -- 0-based (the app's)
        -- p37: the party tab's places (the router's 8 positions), its layer on show, the Touch row's tile, where the cursor is
        pset = tc.view == "party" and PT.shown and PT.shown() or nil, ptouch = tc.view == "party" and tc.ptouch or nil,
        pfocus = tc.view == "party" and (PFOCUS[tc.focus] or "diam") or nil,
        -- p55: the top tab, the Show / Turn on counts, Show in combat and the bar Off (the add-on's copies of the app's settings)
        top = top(tc.view), cbsn = tc.cbsn or 0, cbon = tc.cbon or 0, cbs = cbShowOn() and 1 or nil, cboff = cbOff() and 1 or nil,
        -- p56: Bar in Party mode's count and the add-on's copy of it; Party mode's bar shows the party page's left side too
        cbpn = tc.cbpn or 0, cbps = cbPShowOn() and 1 or nil,
        cbm = (tc.cbmore or 0) > 0 and tc.cbmore or nil,                -- p79: the app's More bars as the add-on has it (Y's bars)
        pbar = tc.view == "pbar" and { ppos = tc.ppos, pset = PT.shown and PT.shown() or 1 } or nil } }))
    WC.push()
end

local function here()
    if cbView() then                                                -- p53: the cast bar's slot pos (ActionBar cb9); p55: the fight layer's
        local cb = CBAR()
        local e = cb and cb.at(tc.pos, cbLayer()) or nil
        return { kind = e and e.k or "none", id = e and e.id or nil, key = e and e.key or nil, castbar = true, s = tc.pos,
                 fight = tc.view == "cbfight" or nil, party = tc.view == "pbar" or nil, b = XBAR[tc.view] ~= 1 and XBAR[tc.view] or nil }   -- p79: b = bar 2 / 3
    end
    if tc.view == "radial" then                                     -- p40: place pos on the radial shown (the "+" after its spells)
        local sr = SR()
        local id = sr and sr.has(tc.rpage) and sr.get(tc.rpage, tc.pos) or nil
        return { kind = id and "spell" or "none", id = id, s = tc.pos, r = tc.rpage, radial = true, add = id == nil }
    end
    local pm = PM()
    if not pm then return nil end
    -- p29: a FORM chosen on the In combat tab: the bare set's buttons are that form's own In-combat spells (B stays the game's Back)
    -- p64 (PadMap m204): every set's - ZL / ZR / ZL + ZR are that form's own too (B there a place like any other)
    local fset = shownSet()
    if tc.view == "combat" and tc.form ~= 0 and (fset ~= 1 or tc.pos ~= 7) and tc.pos <= 8 and type(pm.formFight) == "function" then
        local e = pm.formFight(tc.form, tc.pos, fset)
        return { kind = e and "combat" or "none", form = tc.form, pos = tc.pos, set = fset,
                 c = e and { id = (e.t == nil) and e.id or nil, n = e.n, i = e.i, t = e.t, key = e.key } or nil }   -- p43: `t` / `key`
    end
    return pm.slotAt(pm.page(), shownSet(), tc.pos)
end
local function filled(slot) return slot and slot.kind ~= "none" and slot.kind ~= "fixed" end
local function changeable(slot) return slot and slot.kind ~= "fixed" and not inCombat() end
local function isCombat(slot) return slot and slot.kind == "combat" end
-- m32: what a combat spell keeps for outside fights (a spell, an item, nothing); anything else it replaces, and Replace names it first
local function keeps(slot) return slot and (slot.kind == "none" or slot.kind == "spell" or slot.kind == "item") end
-- p26 / p28: the chooser's layout is the tab's (In combat = fight spells); p26's Y / "-" flip is gone (the user's pick on batch5: "No flip
-- in the chooser": the room's own In combat tab makes fight spells; the Spellbook's Bind box has Normal | In combat)
fightView = function()
    if tc.chooser and tc.chooser.fight ~= nil then return tc.chooser.fight end
    return tc.view == "combat"
end
-- the base set's X / Y / A (PadMap m7, the user 2026-10-01 "Yes, per button"): in the combat view they take a spell for fights (no macro);
-- B (7) stays the game's Back
local function isFace(slot) return slot and slot.kind == "fixed" and slot.face == true end
-- p39 (the user 2026-11-11, on 1428: "The in combat tab of the controller bindings is missing all 5 pages of options, it only shows the
-- first 3") and p43 (the user 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"):
-- the In combat tab's chooser has ALL FIVE tabs on EVERY button - a base X / Y / A, a form's own set, the bare D-pad with or without the
-- DS WoW toolbar, every page and ZL / ZR / ZL + ZR set. An Extra / DS entry goes on that button's FIGHT LAYER only (PadMap putFight,
-- m132 / m141); its WoW Defaults assignment never changes. Only three spell tabs where nothing but a spell can go: the radial (it casts
-- spells) and, out of combat, a combat button (its Otherwise spell). The app's ChooserTabs.spellsOnly is this same rule, same inputs
local function onlySpells()
    if tc.chooser and (tc.chooser.hold or tc.chooser.swap) then return false end   -- p59: a hold takes what the fight layer takes (p75: a swap too)
    if tc.view == "radial" then return true end
    if fightView() then return false end
    return isCombat(here())
end

-- p11 THE CHOOSER'S TABS (the user 2026-10-07: "in the controller menu, when assigning a spell, the spell menu needs some tabs. start on spells, then general
-- (including professions), then extra"): Spells (the class's lines), General (the book's General tab, its professions too), Extra (the commands).
-- LB / RB, or its tab row (Up from the first row; Left / Right OPEN the tab the cursor lands on, p10's rule; Down / A back to the rows). A
-- fight spell's chooser has no Extra: a command is no fight spell.
-- p14 (the user 2026-10-07: "instead of putting professions on a second page of general, give those buttons their own tab"): Professions is a tab of the chooser too
-- p34 (the user 2026-11-10: "add a 4th skill assignment category where we can add the DS toolbar buttons to any button slot"): "dstool",
-- DS Forever's own commands (the toolbar's Chat / Radial / Map / Home bar, the spell radial, the room bar's), out of Extra; the same
-- commands by the same "extra" row (the app counts them in the padmap doc's own order), so only the lists split
local CTABS = { "spells", "general", "extra", "macros" }      -- p58: "dstool" is Extra's DS Forever category now; Macros; p67: Mounts; p70: General holds Professions and Mounts
local function dsKey(k) return type(k) == "string" and k:sub(1, 2) == "DS" end
-- p35: the room bar's own three (the Home Bar command opens the bar and the D-pad moves it, as the toolbar's Down does)
local function barKey(k) return type(k) == "string" and k:sub(1, 5) == "DSBAR" end
local function ctabs()
    if onlySpells() then return { "spells", "general" } end
    return CTABS
end
local function ctabIndex(list)
    for i, v in ipairs(ctabs()) do if v == list then return i end end
    return 1
end

-- the chooser's rows: the book's spells or the commands, then "Clear this button" on a filled button
-- in the COMBAT view: spells only (the combat spell), then "Clear combat spell" on a combat button; out of combat on a COMBAT button: spells
-- only (its "Otherwise" spell), then "Clear this button" (both go)
rows = function()
    if tc.view == "party" and PT.rows then return PT.rows() end         -- p33
    local out = {}
    -- p52 (PadMap m157): L3 / R3 list what the eight list (p49's bindings-only list is gone)
    local h = here()
    local hold = tc.chooser and tc.chooser.hold or nil                  -- p59: the hold chooser (its rows carry `hold`)
    local swap = tc.chooser and tc.chooser.swap or nil                  -- p75: the swap chooser (its rows carry `swap`; as a hold's)
    local spellKind = (hold or swap) and "spell" or tc.view == "radial" and "rspell"
        or fightView() and (isFace(h) and "cface" or "combat") or (isCombat(h) and "otherwise" or "spell")
    -- the combat view leaves out the spells already on the button (its own spell, its combat and its otherwise spell): the same spell
    -- in and out of combat would only spend a macro
    local skip = {}
    if fightView() and h then
        if h.kind == "spell" and h.id then skip[h.id] = true end
        if h.c and h.c.id then skip[h.c.id] = true end
        if h.o and h.o.id and not h.o.item then skip[h.o.id] = true end
        if h.cf and h.cf.id then skip[h.cf.id] = true end
    end
    -- (p24: p8's class "suggestion" row is gone - the user: nothing is ever suggested; the chooser is the player's own spells only)
    local list = tc.chooser and tc.chooser.list or "spells"
    if list == "dstool" then list = "extra" end                         -- p58: an older word for Extra's DS Forever category
    if list == "professions" or list == "mounts" then list = "general" end   -- p70: General's sections now
    if (list == "extra" or list == "macros") and onlySpells() then list = "spells" end
    if list == "general" then
        -- p70 ONE TAB, THREE SECTIONS (the AH's folds, as Extra): General's spells, the professions, the character's mounts (PadMap
        -- m33's list in the padmap's order); a header always, its entries while it is open (all open until folded: tc.gshut)
        local by = { gen = {}, prof = {}, mount = {} }
        if type(WC.spellsBindableList) == "function" then
            for _, e in ipairs(WC.spellsBindableList()) do
                local cat = e.prof and "prof" or e.gen and "gen" or nil
                if cat and (hold or swap or not skip[e.id]) then table.insert(by[cat], { kind = spellKind, id = e.id, slot = e.slot, hold = hold, swap = swap }) end
            end
        end
        if not onlySpells() then
            local pm = PM()
            for _, x in ipairs(pm and type(pm.extraList) == "function" and pm.extraList() or {}) do
                if x.kind == "mount" then table.insert(by.mount, { kind = "mount", id = x.id, key = "m:" .. tostring(x.id), n = x.n, hold = hold, swap = swap }) end
            end
        end
        for _, cat in ipairs(CG.GCATS) do
            if #by[cat] > 0 then
                out[#out + 1] = { kind = "head", key = cat, gen = true }
                if not tc.gshut[cat] then for _, r in ipairs(by[cat]) do out[#out + 1] = r end end
            end
        end
    elseif list == "mounts" then
        -- p67: the character's mounts (PadMap m33's list in the padmap's order: the app's Mounts tab counts the same rows)
        local pm = PM()
        for _, x in ipairs(pm and type(pm.extraList) == "function" and pm.extraList() or {}) do
            if x.kind == "mount" then out[#out + 1] = { kind = "mount", id = x.id, key = "m:" .. tostring(x.id), n = x.n, hold = hold, swap = swap } end
        end
    elseif list == "macros" then
        -- p58: the player's own saved macros (PadMap m177 macList, by name; ours are left out), the grid's cells
        local pm = PM()
        local ml = pm and type(pm.macList) == "function" and pm.macList() or {}
        for _, m in ipairs(ml) do out[#out + 1] = { kind = "macro", key = m.n, hold = hold, swap = swap } end
    elseif list ~= "extra" then
        if type(WC.spellsBindableList) == "function" then
            for _, e in ipairs(WC.spellsBindableList()) do
                local tab = e.prof and "professions" or e.gen and "general" or "spells"
                if (hold or swap or not skip[e.id]) and tab == list then
                    out[#out + 1] = { kind = spellKind, id = e.id, slot = e.slot, hold = hold, swap = swap }
                end
            end
        end
    else
        -- p12 EXTRA (the user's picks 2026-10-07): the commands, then the character's mounts, then the bags' usable items (PadMap m33's
        -- extraList: the padmap doc carries the same three lists in the same order, so the app and the "extra" pad row count alike)
        local pm = PM()
        local list = pm and type(pm.extraList) == "function" and pm.extraList() or {}
        if #list == 0 then for _, c in ipairs(pm and pm.commands() or {}) do list[#list + 1] = { kind = "command", key = c.key } end end
        -- p58: under FOLDING CATEGORY headers (CG.CATS), as the AH's: a header always, its entries only while it is open (tc.xopen)
        local by = {}
        for _, x in ipairs(list) do
            local cat = x.kind == "command" and (dsKey(x.key) and "ds" or "cmd") or x.kind      -- p34: DS Forever's own commands
            local r
            if (x.kind == "command" and barKey(x.key)) or (x.kind == "bind" and (cbView() or hold or swap)) then   -- p53: a game binding is a key, not a cast (p59: no hold)
            elseif x.kind == "command" or x.kind == "bind" then r = { kind = x.kind, key = x.key, hold = hold, swap = swap }     -- p15: the game's bindings
            else r = { kind = x.kind, id = x.id, key = (x.kind == "mount" and "m:" or "i:") .. tostring(x.id), n = x.n, hold = hold, swap = swap } end
            if r then by[cat] = by[cat] or {}; table.insert(by[cat], r) end
        end
        for _, cat in ipairs(CG.CATS) do
            if by[cat] then
                out[#out + 1] = { kind = "head", key = cat }
                if tc.xopen[cat] then for _, r in ipairs(by[cat]) do out[#out + 1] = r end end
            end
        end
    end
    if swap then                                                        -- p75: Clear the swap (pinned), only where there is one
        local pm = PM()
        local at = pm and pm.swapAt
        if type(at) == "function" and at(pm.page(), shownSet(), tc.pos, "combat") then out[#out + 1] = { kind = "unswap", swap = true } end
        return out
    end
    if hold then                                                        -- p59: Clear the hold (pinned), only where there is one
        local pm = PM()
        if pm and type(pm.holdAt) == "function" and pm.holdAt(pm.page(), shownSet(), tc.pos, fightView() and "combat" or "normal") then out[#out + 1] = { kind = "unhold", hold = true } end
        return out
    end
    if fightView() then
        if isCombat(h) then out[#out + 1] = { kind = "uncombat" }
        elseif isFace(h) and h.cf then out[#out + 1] = { kind = "uncface" } end
    elseif filled(here()) then out[#out + 1] = { kind = "clear" } end
    return out
end

-- ---------------------------------------------------------------- doing it

local SPELLISH = { spell = true, combat = true, cface = true, otherwise = true }
local function act(thing, fightTouch)
    if cbView() then                                                -- p53: ActionBar cb9 (it answers with a castbarack); p55: its layer
        local cb, L = CBAR(), cbLayer()
        if cb then
            if thing.kind == "clear" or thing.kind == "uncombat" or thing.kind == "uncface" then cb.clear(tc.pos, L)
            elseif SPELLISH[thing.kind] then cb.put(tc.pos, "spell", thing.id, L)
            elseif thing.kind == "command" then cb.put(tc.pos, "command", thing.key, L)
            elseif thing.kind == "macro" then cb.put(tc.pos, "macro", thing.key, L)         -- p58: ActionBar cb13, by name
            elseif thing.kind == "item" or thing.kind == "mount" then cb.put(tc.pos, thing.kind, thing.id, L) end
        end
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    if tc.view == "radial" then                                     -- p16: the spell radial's slice (SpellRadial.lua)
        local sr, h = SR(), here()
        if sr and h and sr.has(h.r) then
            local ok, why = true, nil
            if thing.kind == "rspell" then ok, why = sr.put(h.r, math.min(h.s, sr.count(h.r) + 1), thing.id)
            elseif thing.kind == "clear" then ok, why = sr.clear(h.r, h.s) end
            if not ok and why then tc.note = "radial-" .. tostring(why) end
        end
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    local pm = PM()
    if not pm then return end
    local page, set, pos = pm.page(), shownSet(), tc.pos
    -- p75 THE MELEE / RANGE SWAP (PadMap m240): the place's In melee spell / thing - the In combat tab's (p76: In combat only; putSwap
    -- / clearSwap answer with padack "swap" / "unswap"); back on the buttons, as every bind
    if thing.swap then
        if thing.kind == "unswap" then pm.clearSwap(page, set, pos, "combat")
        elseif SPELLISH[thing.kind] then pm.putSwap(page, set, pos, "spell", thing.slot, "combat")
        elseif thing.kind == "command" or thing.kind == "macro" then pm.putSwap(page, set, pos, thing.kind, thing.key, "combat")
        elseif thing.kind == "item" or thing.kind == "mount" then pm.putSwap(page, set, pos, thing.kind, thing.id, "combat") end
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    -- p59 HOLD TO CAST (PadMap m190): the place's hold spell / thing (putHold / clearHold answer with padack "hold" / "unhold")
    if thing.hold then
        local htab = fightView() and "combat" or "normal"               -- PER TAB (the user on 1528): the tab on show's own hold
        if thing.kind == "unhold" then pm.clearHold(page, set, pos, htab)
        elseif SPELLISH[thing.kind] then pm.putHold(page, set, pos, "spell", thing.slot, htab)
        elseif thing.kind == "command" or thing.kind == "macro" then pm.putHold(page, set, pos, thing.kind, thing.key, htab)
        elseif thing.kind == "item" or thing.kind == "mount" then pm.putHold(page, set, pos, thing.kind, thing.id, htab) end
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    -- p29: with a form chosen (the In combat tab, the bare set) a fight spell is THAT form's own (PadMap m55)
    local h = here()
    local whole = thing.kind == "command" or thing.kind == "bind" or thing.kind == "item" or thing.kind == "mount" or thing.kind == "macro"
    -- p43 (the user 2026-11-12: "All 5 on every button"): a form's set / a base X / Y / A take the fight layer's whole-button thing too
    -- (PadMap m141: putFight with the form, or set 1's face position)
    if whole and (fightView() or fightTouch) and h and (h.form or isFace(h)) and type(pm.putFight) == "function" then
        pm.putFight(page, set, pos, thing.kind, (thing.kind == "command" or thing.kind == "bind" or thing.kind == "macro") and thing.key or thing.id, h.form)
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    if h and h.form and type(pm.putCombatForm) == "function" then
        if thing.kind == "combat" or thing.kind == "cface" then pm.putCombatForm(h.form, pos, thing.slot, set)   -- p64: the set too
        elseif thing.kind == "uncombat" or thing.kind == "uncface" then pm.clearCombatForm(h.form, pos, set) end
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    -- p41 THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"; PadMap m132): an Extra / DS entry put on the In combat
    -- tab goes on the button's FIGHT LAYER only (PadMap.putFight); its WoW Defaults assignment stays as it is out of combat, and a fight
    -- spell there gives way (one fight-layer entry per button: the newer wins)
    if whole and (fightView() or fightTouch) and type(pm.putFight) == "function" then
        pm.putFight(page, set, pos, thing.kind, (thing.kind == "command" or thing.kind == "bind" or thing.kind == "macro") and thing.key or thing.id)
        tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
        return
    end
    if thing.kind == "spell" then pm.putSpell(page, set, pos, thing.slot)
    elseif thing.kind == "command" then pm.putCommand(page, set, pos, thing.key)
    elseif thing.kind == "item" then pm.putItem(page, set, pos, thing.id)            -- p12: the bags' items (PadMap m33)
    elseif thing.kind == "bind" then pm.putBind(page, set, pos, thing.key)            -- p15: a game binding (PadMap m34)
    elseif thing.kind == "mount" then pm.putMount(page, set, pos, thing.id)          -- p12: the Mount Journal's
    elseif thing.kind == "macro" then pm.putMacro(page, set, pos, thing.key)         -- p58 (PadMap m177): the player's macro by name
    elseif thing.kind == "clear" then pm.clear(page, set, pos)
    elseif thing.kind == "combat" then pm.putCombat(page, set, pos, thing.slot)
    elseif thing.kind == "otherwise" then pm.putOtherwise(page, set, pos, thing.slot)
    elseif thing.kind == "uncombat" then pm.clearCombat(page, set, pos)
    elseif thing.kind == "cface" then pm.putCombatFace(pos, thing.slot)
    elseif thing.kind == "uncface" then pm.clearCombatFace(pos) end
    tc.box, tc.chooser, tc.focus = nil, nil, "buttons"
end

-- the box a thing needs before it goes on, in the SPEC's order; nil = straight on
local function boxFor(thing, afterReplace)
    if thing.hold then return thing.kind == "unhold" and "clear" or nil end        -- p59: a hold goes straight on; its Clear asks
    if thing.swap then return thing.kind == "unswap" and "clear" or nil end        -- p75: a swap as a hold
    if cbView() then                                    -- p53: Clear asks; a filled slot asks Replace; no macro is ever made
        if thing.kind == "clear" then return "clear" end
        return (not afterReplace and filled(here())) and "replace" or nil
    end
    if thing.kind == "clear" or thing.kind == "uncombat" or thing.kind == "uncface" then return "clear" end
    -- a face button's fight spell: its own box the first time (it changes what X / Y / A do in every fight), Replace after
    if thing.kind == "cface" then
        local h = here()
        if h and h.cf then return (not afterReplace) and "replace" or nil end
        return "cface"
    end
    if thing.kind == "otherwise" then return (not afterReplace) and "replace" or nil end
    if thing.kind == "combat" then
        -- p22 (PadMap m43): the overlay: nothing on the button is replaced and no macro is made; Replace only names a fight spell there
        local h = here()
        if isCombat(h) then return (not afterReplace) and "replace" or nil end
        return nil
    end
    -- p41 (the user, 2026-11-11: "Build a fight-only layer"; p40's "replace both" box retired): on the In combat tab an Extra / DS
    -- entry goes on the fight layer only, so it asks only when the fight layer already holds something there (a fight spell or another
    -- whole-button entry: Replace names that one); on an empty fight layer it goes straight on
    local whole = thing.kind == "command" or thing.kind == "bind" or thing.kind == "item" or thing.kind == "mount" or thing.kind == "macro"
    if whole and fightView() then
        local h = here()                                                -- p43: a base X / Y / A's fight action (cf) counts too
        return (not afterReplace and (isCombat(h) or (isFace(h) and h.cf ~= nil))) and "replace" or nil
    end
    if not afterReplace and filled(here()) then return "replace" end
    local pm = PM()
    if thing.kind == "command" and pm and not pm.made(thing.key) then return pm.macrosFull() and "full" or "make" end
    return nil
end

-- capture v8: a refusal because of the fight pulses Home's red flash (Book.lua's helper)
local function refusedCombat()
    report("combat")
    if type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
end

-- p15: may the chosen button take this binding (PadMap m34's rule: no trigger on the D-pad, or ZL)? Said when not
local function bindHere(thing)
    if thing.kind ~= "bind" then return true end
    if thing.hold then report("hold-bind") return false end                    -- p59: a press cannot hold a key binding
    if thing.swap then report("swap-bind") return false end                    -- p75: nor swap to one (the router casts a swap)
    if cbView() then report("cb-bind") return false end           -- p53 (p55: both Tap to cast pages)
    local pm = PM()
    local ok, why = true, nil
    local h = here()
    if h and h.form then ok, why = false, "form"                         -- p43 (PadMap m141): a form's set has no key of its own
    elseif pm and type(pm.bindAllowed) == "function" then ok, why = pm.bindAllowed(shownSet(), tc.pos) end
    if not ok then report("bind-" .. tostring(why)) end
    return ok
end

-- p55: a Tap to cast page that takes nothing now (cbLock): "cb-hidden" pulses red as a fight's refusal does; "cb-off" says it
local function cbRefuse(why)
    report(why)
    if (why == "cb-hidden" or why == "cb-phidden") and type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
end
-- p80 B'S BACK MOVES, SAID AT THE PUT (a player's report on 1.0.61: "controller room allows assigning a button to B in combat mode which
-- clashes with exiting combat mode"; the user's pick 2026-12-19 "Quick bugs: 733 + 723 + 725"): a binding put on the bare B of the In
-- combat tab makes B's tap cast it and moves B's Back to a hold (m232's ruling, unchanged) or, with B's gear set so, a double tap (m242)
-- - nothing said that before. The put's note is then "b-bound-hold" / "b-bound-dt" instead of "put" (the app says the one line: "Hold B
-- to go Back. A tap casts it." / its double tap's); every other put says "put" as before. Read before the put (the chooser's tab)
local function putNote(thing)
    if not (tc.pos == 7 and not cbView() and tc.view ~= "radial" and fightView() and shownSet() == 1) then return "put" end
    if thing.hold or thing.swap or thing.kind == "clear" or thing.kind == "uncombat" or thing.kind == "uncface" or thing.kind == "unhold"
        or thing.kind == "unswap" then return "put" end
    local pm = PM()
    local ok, dt = false, false
    if pm and type(pm.bBack) == "function" then ok, dt = pcall(pm.bBack) end
    return (ok and dt == true) and "b-bound-dt" or "b-bound-hold"
end
local function choose(thing)
    if inCombat() then refusedCombat() return end
    local lk = cbLock()
    if lk then cbRefuse(lk) return end
    if not bindHere(thing) then return end
    local kind = boxFor(thing, false)
    if kind then tc.box = { kind = kind, thing = thing }; report("box-" .. kind)
    else local n = putNote(thing); act(thing); report(n) end
end

local function confirm()
    local b = tc.box
    if not b then return end
    if b.kind == "cleanup" then                                         -- p19: the clean-up, the player's one yes (PadMap m41 S1)
        tc.box = nil
        local pm = PM()
        local ok = pm and type(pm.cleanupRun) == "function" and pm.cleanupRun()
        if tc.focus == "cleanup" then tc.focus = "dpad" end
        report(ok and "cleaned" or "clean-refused")
        return
    end
    if b.kind == "cleanshared" then                                     -- p21: the shared DS macros, their own yes (PadMap m42)
        tc.box = nil
        local pm = PM()
        local ok = pm and type(pm.sharedRun) == "function" and pm.sharedRun()
        if tc.focus == "shared" then tc.focus = "dpad" end
        report(ok and "shared-cleaned" or "shared-refused")
        return
    end
    if b.kind == "full" or b.kind == "cfull" then tc.box = nil; report("box-closed") return end
    if b.kind == "replace" then
        local nextKind = boxFor(b.thing, true)
        if nextKind then tc.box = { kind = nextKind, thing = b.thing }; report("box-" .. nextKind) return end
    end
    local n = b.kind ~= "clear" and putNote(b.thing) or "cleared"       -- p80
    act(b.thing)
    report(n)
end

-- ---------------------------------------------------------------- p9: tabs, switches, Move

local function setTab(v)
    -- p34: an old padtab 1 (the DS tab) opens WoW Defaults; p55: the bar views are no top tabs but open (cbView: the bar's add-on half)
    if v == "ds" or (TOP[v] == "party" and hidden("party")) or (cbView(v) and CBAR() == nil) or not TOP[v] then v = "normal" end
    local was = tc.view
    -- p56: the controller's place and the bar's slot are each kept while the cursor is on the other device
    if cbView(v) and not cbView(was) then tc.cpos = tc.pos; tc.pos = math.max(1, math.min(CB_N, tc.bpos or 1)) end
    if not cbView(v) and cbView(was) then tc.bpos = tc.pos; tc.pos = tc.cpos or tc.pos end
    tc.view = v
    if v ~= "normal" and GRIDS.STICK[tc.pos] then tc.pos = tc.pos == 9 and 4 or 8 end     -- p49: the sticks are WoW Defaults' only
    tc.carry, tc.chooser, tc.box = nil, nil, nil
    tc.tcur = tabIndex(top(v))
    if top(v) ~= top(was) then tc.sw = 1 end
    -- the cursor stays on the tabs or the situation's chips it changed the page from; else the page's own place
    if tc.focus ~= "tabs" and not (tc.focus == "switches" and top(v) == top(was)) then tc.focus = HOME_FOCUS[v] end
    report("tab")
end
-- p56: a SITUATION (LB / RB, the tab row): the device is kept - the cursor on a bar slot lands on the next situation's bar (the same
-- slot), else on its controller
local function setTop(t)
    if cbView() and tc.focus == "buttons" and BARV[t] and CBAR() ~= nil and not hidden(t) then setTab(BARV[t]) else setTab(t) end
end

-- one row up / down in the tab's ORDER (the carried button stays among the sets and the buttons)
-- p19 / p21: the DS tab's bottom rows are there only while they have something to do
formList = function()
    local pm = PM()
    return (pm and type(pm.forms) == "function") and pm.forms() or {}
end
local function rowThere(f)
    local pm = PM()
    if not pm then return false end
    if f == "forms" then                                                -- p29: a class without forms has no form row
        if #formList() == 0 then return false end
        -- p32: on the out-of-combat tab only while the game lays a form bar over a set (its Controller setting is not "None")
        return tc.view ~= "normal" or (type(pm.stance) == "function" and pm.stance() ~= nil)
    end
    -- p24: the clean-up rows are gone (the user after test14: "I dont understand why we have a cleanup button"; PadMap m45 removes
    -- our own old macros by itself)
    if f == "cleanup" or f == "shared" then return false end
    if f == "switches" then return #(SWITCHES[tc.view] or {}) > 0 and (top(tc.view) ~= "party" or CBAR() ~= nil) end   -- p56
    if f == "bar" then return BARV[top(tc.view)] ~= nil and CBAR() ~= nil end                                         -- p56
    return true
end

-- p56 THE ONE CURSOR ACROSS BOTH DEVICES: a controller place's column (its drawn x on the grid, 0-5) -> the bar's slot under it, and a
-- bar slot -> the controller place over it (the nearest by column, the lower row first: the sticks on Out of combat, else the bottoms)
local function slotUnder(gx) return math.max(1, math.min(CB_N, math.floor(gx / 5 * (CB_N - 1) + 0.5) + 1)) end
local function placeOver(s, n)
    local grid = GRIDS[layout()]
    local bx = (s - 1) * 5 / (CB_N - 1)
    local maxY = 0
    for i = 1, n do maxY = math.max(maxY, grid[i][2]) end
    local best, bs
    for i = 1, n do
        local g = grid[i]
        local sc = math.abs(g[1] - bx) + (maxY - g[2])
        if not bs or sc < bs - 1e-6 or (math.abs(sc - bs) <= 1e-6 and g[2] > grid[best][2]) then best, bs = i, sc end
    end
    return best or 8
end
-- the row the cursor is on: a bar view's 8 = "bar"
local function rowNow() if cbView() and tc.focus == "buttons" then return "bar" end return tc.focus end
local function toBar()
    local t = top(tc.view)
    local b = BARV[t]
    if not b or CBAR() == nil then return false end
    local g = GRIDS[layout()][t == "party" and tc.ppos or tc.pos] or GRIDS[layout()][8]
    tc.cpos = tc.pos
    tc.view, tc.pos, tc.focus = b, slotUnder(g[1]), "buttons"
    report("to-bar")
    return true
end

local function step(dir)
    local order = ORDER[tc.view] or ORDER[top(tc.view)] or ORDER.normal        -- p56: a bar view walks its situation's rows
    local cur = rowNow()
    local i = 1
    for k, f in ipairs(order) do if f == cur then i = k end end
    local j = i + dir
    -- p19 / p21: the clean-up's and the shared macros' rows only while they are there; a missing one is stepped over (p56: the chips
    -- and the bar too)
    while order[j] == "cleanup" or order[j] == "shared" or order[j] == "forms" or order[j] == "switches" or order[j] == "bar" do
        if rowThere(order[j]) then break end
        j = j + dir
    end
    if j < 1 or j > #order then return false end
    if tc.carry then
        if tc.carry.castbar then return false end                       -- p56: a carried slot stays on its bar
        if order[j] ~= "sets" and order[j] ~= "rpages" and order[j] ~= "buttons" and order[j] ~= "pdiam" then return false end
    end
    if order[j] == "bar" then return toBar() end
    if cbView() then                                                    -- p56: up off the bar: the situation's controller
        local s = tc.pos
        tc.bpos = s
        tc.view = CTLV[top(tc.view)] or "normal"
        if order[j] == "buttons" then tc.pos = placeOver(s, tc.view == "normal" and #GRIDS[layout()] or 8)
        elseif order[j] == "pdiam" then tc.ppos = placeOver(s, 8); tc.pos = tc.cpos or 8
        else tc.pos = tc.cpos or 8 end
    end
    tc.focus = order[j]
    if tc.focus == "tabs" then tc.tcur = tabIndex(top(tc.view)) end
    if tc.focus == "sets" then tc.scur = (tc.set >= 2 and tc.set) or 2 end
    if tc.focus == "psets" then tc.scur = ((tc.pset or 1) >= 2 and tc.pset) or 2 end           -- p37
    if tc.focus == "switches" then tc.sw = math.min(math.max(tc.sw or 1, 1), math.max(1, #(SWITCHES[tc.view] or {}))) end
    report("to-" .. tc.focus)
    return true
end

-- a switch: Book.lua does it (each refuses in a fight with one red pulse; idempotent)
-- p55: "cbshow" (Show tap-to-cast) is the APP's castBarCombat: the add-on counts the presses (`cbsn`, the app flips its setting once per
-- count and tells the add-on 39 then 2 / 3); the add-on's own copy flips at once so the In combat > Tap to cast lock follows the press
local function flip(k)
    if k == "cbpshow" then                                              -- p56: Bar in Party mode (the app's castBarPartyShow)
        tc.cbpn = (tc.cbpn or 0) + 1
        if type(WC.castBarPartyShow) == "function" then pcall(WC.castBarPartyShow, not cbPShowOn()) end
        report("switch-cbpshow")
        return
    end
    if k == "cbshow" then
        tc.cbsn = (tc.cbsn or 0) + 1
        if type(WC.castBarShow) == "function" then pcall(WC.castBarShow, not cbShowOn()) end
        report("switch-cbshow")
        return
    end
    if type(WC.spellsToggle) == "function" then pcall(WC.spellsToggle, k) end
    report("switch-" .. k)
end

-- pick up the button under the cursor (X; touch's padtab 3)
local function carryStart()
    local h = here()
    if h and h.castbar then                                         -- p53: a cast bar slot is picked up (no game action)
        local lk = cbLock()
        if lk then cbRefuse(lk) return end                         -- p55: the bar Off, or the fight layer hidden
        if h.kind == "none" then report("nothing-to-move") return end
        if inCombat() then refusedCombat() return end
        tc.carry = { castbar = true, page = 1, set = 1, pos = tc.pos, view = tc.view }
        report("carry")
        return
    end
    if h and h.radial then                                          -- p16: a slice is picked up (no game action)
        if h.kind == "none" then report("nothing-to-move") return end
        if inCombat() then refusedCombat() return end
        tc.carry = { radial = true, s = h.s, r = tc.rpage, page = tc.rpage, set = 1, pos = tc.pos }
        report("carry")
        return
    end
    if h and (h.kind == "bind" or h.stick) then report("bind-move") return end   -- p15: a binding rides the key, not the bar; p52: a stick
    if not filled(h) then report(h and h.kind == "fixed" and "locked" or "nothing-to-move") return end
    -- p65 (PadMap m208; the user's ruling 2026-11-27: "a swap moves ONLY the spells of the tab it's done on"): the In combat tab carries
    -- the button's In-combat entry only, so a button with nothing on its fight layer is nothing to move there
    if tc.view == "combat" and h.kind ~= "combat" then report("nothing-to-move") return end
    if inCombat() then refusedCombat() return end
    local pm = PM()
    tc.carry = { page = pm and pm.page() or 1, set = shownSet(), pos = tc.pos, view = tc.view,
                 form = (tc.view == "combat" and h.form) or nil }
    report("carry")
end

-- put it down on the button under the cursor: an empty one gets it, a taken one SWAPS (ONE game action: PadMap.move)
local function carryPlace()
    local c = tc.carry
    if not c then report("nothing-carried") return end
    if c.castbar then                                               -- p53: onto another slot (a filled one SWAPS: ActionBar CB.move)
        local cb, h = CBAR(), here()
        if tc.view ~= (c.view or "castbar") or not cb or not h then tc.carry = nil; report("carry-cancel") return end
        if c.pos == tc.pos then tc.carry = nil; report("carry-cancel") return end
        if inCombat() then refusedCombat() return end
        local swap = h.kind ~= "none"
        local ok = cb.move(c.pos, tc.pos, cbLayer())
        tc.carry = nil
        report(ok and (swap and "swapped" or "moved") or "move-refused")
        return
    end
    if c.radial then                                                -- p16: a slice onto another (a taken one SWAPS)
        local h, sr = here(), SR()
        if not (h and sr) then return end
        if h.s == c.s or h.r ~= c.r or h.kind == "none" then tc.carry = nil; report("carry-cancel") return end    -- p40: onto the "+": back
        if inCombat() then refusedCombat() return end
        local swap = true
        local ok = sr.move(c.r, c.s, h.s)
        tc.carry = nil
        report(ok and (swap and "swapped" or "moved") or "move-refused")
        return
    end
    local pm = PM()
    if not pm then return end
    local h = here()
    if not h then return end
    if h.kind == "fixed" then report("locked") return end
    if h.kind == "bind" or h.stick then report("bind-move") return end    -- p15; p49: nothing is carried onto a stick
    local page, set = pm.page(), shownSet()
    if c.page == page and c.set == set and c.pos == tc.pos then tc.carry = nil; report("carry-cancel") return end
    -- p65: put down on the tab (and the form) it was picked up on; a change of either drops it
    local layer = (c.view == "combat") and "combat" or "normal"
    local hform = (tc.view == "combat" and h.form) or nil
    if (c.view or "normal") ~= tc.view or c.form ~= hform then tc.carry = nil; report("carry-cancel") return end
    local function mv()
        if c.form then return pm.moveFormFight(c.form, c.set, c.pos, set, tc.pos) end
        return pm.move(c.page, c.set, c.pos, page, set, tc.pos, layer)
    end
    if inCombat() then mv(); refusedCombat() return end              -- refused, answered; still carried
    local swap = h.kind ~= "none"
    local ok = mv()
    tc.carry = nil
    report(ok and (swap and "swapped" or "moved") or "move-refused")
end

-- ---------------------------------------------------------------- presses

local function nearest(key, n)
    local d = DIRS[key]
    local grid = GRIDS[layout()]
    local cur = grid[n == 4 and tc.dpos or tc.pos]
    local best, bestScore
    for i = 1, n or (tc.view == "normal" and #grid or 8) do             -- p49: the sticks (9 / 10) on WoW Defaults only
        local g = grid[i]
        if i ~= (n == 4 and tc.dpos or tc.pos) then
            local dx, dy = g[1] - cur[1], g[2] - cur[2]
            local along = dx * d[1] + dy * d[2]
            if along > 0 then
                local score = along + 2 * (math.abs(dx * d[2]) + math.abs(dy * d[1]))
                if not bestScore or score < bestScore then best, bestScore = i, score end
            end
        end
    end
    return best
end

-- p68 THE CHIPS -> p71 THE SKILL GEAR: the right page's Press row and Hold row each wear a gear; the cursor walks them (focus "modes",
-- mrow 1 the Press row's, 2 the Hold row's) and A / Right opens that skill's page (focus "sheet"). The Press gear shows while the place
-- has a hold (its main's On press / On release lives on the hold entry) or on the In combat tab (its skill alert); the Hold gear while it
-- has a hold. The page's rows (PT_SHEET, the app's PadTabPage.sheetRows in the same order): the Press page the main, the Hold page the
-- second action and the time; on the In combat tab both then the skill alert's six (on, style, colour, intensity, speed, trigger)
local PT_SHEET = { main = 1, second = 2, time = 3, bhold = 2, btime = 3 }     -- p78: B's Back row and its window
local PT_ALERT = { "aon", "ast", "acol", "aint", "aspd", "atrig" }
local function holdThere()
    local pm = PM()
    if not (pm and type(pm.holdAt) == "function") then return false end
    local ok, e = pcall(pm.holdAt, pm.page(), shownSet(), tc.pos, fightView() and "combat" or "normal")
    return ok and e ~= nil and e ~= false
end
-- p76: the In melee row's spell there (the In combat tab's swap at the place)
local function mpressThere()
    local pm = PM()
    if not (pm and type(pm.swapAt) == "function") then return false end
    local ok, e = pcall(pm.swapAt, pm.page(), shownSet(), tc.pos, "combat")
    return ok and e ~= nil and e ~= false
end
-- p72 B BOUND (PadMap m232): the bare B on the In combat tab has its gear too - its page's first row the locked "Hold: Back", then
-- the alert's rows (no hold, no double tap, no press mode: its hold is always Back)
-- p78 (PadMap m242): its first row is its Back's Hold | Double tap now ("bhold"), the window ("btime") under it on a double tap
local function bHere() return tc.pos == 7 and fightView() and shownSet() == 1 end
local function bDt()
    local pm = PM()
    if not (pm and type(pm.bBack) == "function") then return false end
    local ok, on = pcall(pm.bBack)
    return ok and on == true
end
local function modesThere()
    if cbView() or (tc.view ~= "normal" and tc.view ~= "combat") or GRIDS.STICK[tc.pos] or tc.carry then return false end
    if tc.pos == 7 then return bHere() and PM() ~= nil end
    local pm = PM()
    if not (pm and type(pm.holdModeStep) == "function") then return false end
    return holdThere() or fightView()
end
-- the gears there now, in the rows' order, each its row's number: 1 the Press row's (a hold, or the In combat tab: its alert), 2 the Hold
-- row's (a hold), 3 the In melee row's (p76: once it has a spell - its page is that spell's skill alert)
local function gearRows()
    local out = {}
    if holdThere() then out = { 1, 2 } elseif fightView() then out = { 1 } end
    if PTX.meleeThere and PTX.meleeThere() and mpressThere() then out[#out + 1] = 3 end
    return out
end
local function sheetRows(sheet)
    local out = {}
    if tc.pos == 7 then
        if sheet ~= 1 then return out end
        out[1] = "bhold"
        if bDt() then out[2] = "btime" end                              -- p78: the double tap's window
        for _, r in ipairs(PT_ALERT) do out[#out + 1] = r end
        return out
    end
    if sheet == 3 then                                                  -- p76: the In melee row's page: its spell's skill alert
        if fightView() and PTX.meleeThere() and mpressThere() then for _, r in ipairs(PT_ALERT) do out[#out + 1] = r end end
        return out
    end
    local h = holdThere()
    if sheet == 1 then if h then out[#out + 1] = "main" end
    elseif h then out[#out + 1] = "second"; out[#out + 1] = "time" end
    if fightView() and (sheet == 1 or h) then for _, r in ipairs(PT_ALERT) do out[#out + 1] = r end end
    return out
end
-- p74 THE SKILLS (the user on test 1642: "make it an A to select the button and then the cursor moves over to the right, make it so
-- that the cursor highlights the skills, and make the settings gear a button that can clearly be moved to, when highlighting the
-- skills, a prompt should show up for a to bind or y to move"; their pick: the old X / Y shortcuts on the buttons dropped): A on a
-- button = its skills on the right (krow 1 Press, 2 Hold); Up / Down between them, Right the row's gear, A binds that skill, Y moves
-- the button's spell (then the D-pad and A put it down, as before), B / Left back to the button; p76: krow 3 In melee (the In combat
-- tab), and Move is X on the button again (the user: "above the select button before pressing A and put it on x")
local function skillView() return (tc.view == "normal" or tc.view == "combat") and not cbView() end
local function skillsThere()
    return skillView() and not tc.carry and not GRIDS.STICK[tc.pos] and not toolbarHas(tc.pos) and here() ~= nil
end
local function holdRowThere()
    if tc.pos == 7 then return bHere() end                         -- B bound: its Hold row is Back to Home (locked)
    local pm = PM()
    if not (pm and type(pm.holdOn) == "function" and pm.holdOn() and type(pm.holdOk) == "function") then return false end
    local h = here()
    if h and h.kind == "bind" then return false end
    return pm.holdOk(pm.page(), shownSet(), tc.pos) and true or false
end
local function bindMain()
    local h = here()
    if not h then return end
    if h.kind == "fixed" then
        if tc.view == "combat" and isFace(h) then
            if not inCombat() then tc.lock = shownSet(); tc.chooser = { list = "spells", row = 1 }; report("chooser") else refusedCombat() end
        else report(tc.view == "combat" and "stays-back" or "locked") end
        return
    end
    -- p22 (PadMap m43): a fight spell on any button is the overlay now (no macro): the p18 "paused" stop is gone
    if changeable(h) then tc.lock = shownSet(); tc.chooser = { list = ctabs()[1], row = 1 }; report("chooser")   -- p26: latched; p52: a stick's too
    elseif inCombat() then refusedCombat() end                          -- Change during a fight: said, and pulsed
end
-- p59 HOLD TO CAST (PadMap m190): the HOLD chooser - what the button casts when it is held; every button but B, out of combat; not a
-- stick; a game binding on the button: "hold-bind" (its press never reaches the router)
local function bindHold()
    if GRIDS.STICK[tc.pos] then report("hold-stick") return end
    if tc.pos == 7 then report("hold-b") return end                     -- never on B (the user, 2026-11-24): its hold is Back
    if toolbarHas(tc.pos) then report("dpad-bar") return end
    local pm = PM()
    if not (pm and type(pm.holdOn) == "function" and pm.holdOn()) then report("hold-off") return end
    if inCombat() then refusedCombat() return end
    -- the user, 2026-11-24: "You should only be able to bind a hold on a button that has something already"
    local hv = pm and type(pm.slotAt) == "function" and (function() local ok, v = pcall(pm.slotAt, pm.page(), shownSet(), tc.pos); return ok and v or nil end)() or nil
    if type(hv) == "table" and hv.kind == "bind" then report("hold-bind") return end
    if not (pm and type(pm.holdOk) == "function" and pm.holdOk(pm.page(), shownSet(), tc.pos)) then report("hold-empty") return end
    tc.lock = shownSet(); tc.chooser = { list = "spells", row = 1, hold = true }; report("chooser")
end
-- p75 THE MELEE / RANGE SWAP (PadMap m240) -> p76 THE IN MELEE ROW (the user, 2026-12-13, after two tabs were tried: "I actually think
-- the way that you originally had it makes so much more sense. The three buttons except we still need a settings button on the melee
-- one"; and "No wrong this needs to be in combat ONLY"): on the room's In combat tab the chosen button's skills are Press, Hold and IN
-- MELEE (krow 3: what the button casts while the target is in melee range, in a fight; none = its Press) - A its chooser (the hold's
-- lists, Clear pinned), Right its gear once it has a spell (its page: that spell's skill alert, sheet 3). On every button but B, a
-- stick, the DS WoW toolbar's place or a binding; an empty button keeps it; Settings > Controller's Off = no row
function PTX.meleeThere()
    if tc.view ~= "combat" then return false end
    if not skillsThere() or tc.pos == 7 or GRIDS.STICK[tc.pos] or toolbarHas(tc.pos) then return false end
    local h = here()
    if h and h.kind == "bind" then return false end
    local pm = PM()
    return pm ~= nil and type(pm.swapWayNow) == "function" and pm.swapWayNow() ~= "off"
end
-- the In melee row's Bind: the swap chooser (the hold's lists; Clear pinned)
function PTX.bind()
    if GRIDS.STICK[tc.pos] then report("swap-stick") return end
    if tc.pos == 7 then report("swap-b") return end                     -- never on B: its Back on every layer
    if toolbarHas(tc.pos) then report("dpad-bar") return end
    local h = here()
    if h and h.kind == "bind" then report("swap-bind") return end      -- a game binding's key never reaches the router
    local pm = PM()
    if not (pm and type(pm.putSwap) == "function" and type(pm.swapWayNow) == "function") then return end
    if pm.swapWayNow() == "off" then report("swap-off") return end
    if tc.view ~= "combat" then report("swap-combat-tab") return end    -- p76: the In combat tab's only
    if inCombat() then refusedCombat() return end
    tc.lock = shownSet(); tc.chooser = { list = "spells", row = 1, swap = true }; report("chooser")
end
-- the skill rows there now, in order: 1 Press, 2 Hold (where a hold may go), 3 In melee (where the row is)
function PTX.rows()
    local out = { 1 }
    if holdRowThere() then out[#out + 1] = 2 end
    if PTX.meleeThere() then out[#out + 1] = 3 end
    return out
end
-- the row of the gear under the cursor (1 Press, 2 Hold, 3 In melee; nil: none)
function PTX.gearId() return gearRows()[tc.mrow] end
-- gear [id]'s place in the gears' list (1 when it is not there)
function PTX.gearAt(id)
    for i, g in ipairs(gearRows()) do if g == id then return i end end
    return 1
end
local function pressSkills(key)
    if not skillsThere() then tc.focus = "buttons"; report("to-buttons") return true end
    local list = PTX.rows()
    local at = 1
    for i, r in ipairs(list) do if r == tc.krow then at = i end end
    tc.krow = list[at]
    if key == "PADDUP" then if at > 1 then tc.krow = list[at - 1]; report("krow") end
    elseif key == "PADDDOWN" then if at < #list then tc.krow = list[at + 1]; report("krow") end
    elseif key == "PADDRIGHT" then                                      -- the row's own gear
        if modesThere() then
            for i, g in ipairs(gearRows()) do if g == tc.krow then tc.focus, tc.mrow = "modes", i; report("to-modes") return true end end
        end
    elseif key == "PADDLEFT" or key == "PAD2" then tc.focus = "buttons"; report("to-buttons")
    elseif key == "PAD1" then
        if tc.krow == 3 then PTX.bind() elseif tc.krow == 2 then bindHold() else bindMain() end   -- p75: krow 3 the In melee row's
    elseif key == "PAD3" or key == "PAD4" then
        report("move-x")                                                -- p76: Move is X on the buttons (the user: "put it on x")
    end
    return true
end

local function pressModes(key)
    if not modesThere() then tc.focus = "buttons"; report("to-buttons") return true end
    local g = gearRows()
    if tc.mrow > #g then tc.mrow = #g end
    if key == "PADDUP" then if tc.mrow > 1 then tc.mrow = tc.mrow - 1; report("mrow") end
    elseif key == "PADDDOWN" then if tc.mrow < #g then tc.mrow = tc.mrow + 1; report("mrow") end
    elseif key == "PADDLEFT" or key == "PAD2" then tc.focus, tc.krow = "skills", g[tc.mrow] or 1; report("to-skills")   -- p74
    elseif key == "PAD1" or key == "PADDRIGHT" then
        local sh = g[tc.mrow] or 1                                      -- p76: the gear's own page (1 Press, 2 Hold, 3 In melee)
        local rows = sheetRows(sh)
        if #rows == 0 then return true end
        tc.focus, tc.sheet, tc.srow = "sheet", sh, 1
        report("sheet")
    end
    return true
end
-- p71 THE SKILL'S PAGE: Up / Down its rows, A / Right the next value, Left the one before (the alert's rows; a setting of two the
-- other one), B back to its gear; out of combat only (as the chips were)
-- p73: Left / Right the choice beside (the row's ends stop it), A the next value round
local function pressSheet(key)
    if not modesThere() then tc.focus, tc.sheet = "buttons", nil; report("to-buttons") return true end
    local rows = sheetRows(tc.sheet)
    if #rows == 0 then tc.focus, tc.mrow, tc.sheet = "modes", 1, nil; report("to-modes") return true end
    if tc.srow > #rows then tc.srow = #rows end
    if key == "PADDUP" then if tc.srow > 1 then tc.srow = tc.srow - 1; report("srow") end
    elseif key == "PADDDOWN" then if tc.srow < #rows then tc.srow = tc.srow + 1; report("srow") end
    elseif key == "PAD2" then tc.focus, tc.mrow, tc.sheet = "modes", PTX.gearAt(tc.sheet or 1), nil; report("to-modes")
    elseif key == "PAD1" or key == "PADDRIGHT" or key == "PADDLEFT" then
        if inCombat() then refusedCombat() return true end
        local pm = PM()
        local row = rows[tc.srow]
        local ok, why
        -- p73 (feat/ctl-sheet-choices: every choice side by side): Left / Right walk the row's choices, stopping at its ends; A the next round
        local dir = (key == "PADDLEFT" and -1) or (key == "PADDRIGHT" and 1) or nil
        if PT_SHEET[row] then
            ok, why = pm.holdModeStep(pm.page(), shownSet(), tc.pos, fightView() and "combat" or "normal", PT_SHEET[row], dir)
            report(ok and "holdmode" or ("holdmode-" .. tostring(why)))
        elseif type(pm.alertStep) == "function" then
            ok, why = pm.alertStep(pm.page(), shownSet(), tc.pos, tc.sheet, row, dir or 1, dir == nil)   -- (p76: sheet 3 = side 3)
            report(ok and "alert" or ("alert-" .. tostring(why)))
        end
    end
    return true
end

local function pressButtons(key)
    if cbView() and DIRS[key] then                                  -- p53: along the one row of 8; Up = the row above (p55: the sub-tabs)
        if key == "PADDLEFT" or key == "PADDRIGHT" then
            local p = math.max(1, math.min(CB_N, tc.pos + (key == "PADDLEFT" and -1 or 1)))
            if p ~= tc.pos then tc.pos = p; report("move") end
        elseif key == "PADDUP" then step(-1) end
        return true
    end
    if tc.view == "radial" and DIRS[key] then                       -- p40: round the wheel (its places, wrapping); Up = the plates
        if key == "PADDLEFT" or key == "PADDRIGHT" then
            local n = math.max(1, rShown(tc.rpage))
            tc.pos = (tc.pos - 1 + (key == "PADDLEFT" and -1 or 1)) % n + 1
            report("move")
        elseif key == "PADDUP" then step(-1) end
        return true
    end
    if DIRS[key] then
        local nxt = nearest(key)
        if nxt then tc.pos = nxt; report("move")
        elseif key == "PADDRIGHT" and skillsThere() then tc.focus, tc.krow = "skills", 1; report("to-skills")   -- p74: the skills
        elseif key == "PADDUP" then step(-1)
        elseif key == "PADDDOWN" then step(1) end                      -- p56: down into the bar (nothing under this place)
        return true
    end
    if (key == "PAD1" or key == "PAD3") and toolbarHas(tc.pos) then report("dpad-bar") return true end   -- p34
    -- p55: a Tap to cast page that takes nothing now: the bar Off = A turns it on (the app's setting: `cbon` counted); the fight layer
    -- hidden (Show in combat off) = A / X answer one red pulse, "cb-hidden"
    if (key == "PAD1" or key == "PAD3") and cbView() and not tc.carry then
        local lk = cbLock()
        if lk == "cb-off" and key == "PAD1" then tc.cbon = (tc.cbon or 0) + 1; report("cb-turn-on") return true end
        if lk then cbRefuse(lk) return true end
    end
    if key == "PAD1" then                               -- A: carrying -> place / swap; p74: else the button's skills (the others: Change)
        if tc.carry then carryPlace() return true end
        if skillsThere() then tc.focus, tc.krow = "skills", 1; report("to-skills") return true end
        bindMain()
        return true
    end
    if key == "PAD3" then                               -- X: MOVE (pick up what is on the button); p76: on both tabs again (the
        -- user, 2026-12-13: "move the move button out of that menu and above the select button before pressing A and put it on x")
        if not tc.carry then carryStart() end
        return true
    end
    -- p59 HOLD TO CAST (PadMap m190; the study's hint line "(Y) Hold spell"): Y on a button opens its HOLD chooser - what the button casts
    -- when it is held (Settings' hold time); every button but B, the base set's too, out of combat; not a stick (no hold there), not
    -- the cast bar / radial / Party mode pages. p62: no probe (PadMap m194: holdOn is always true; "hold-off" only for an older PadMap);
    -- a game binding on the button: "hold-bind" (its press never reaches the router), nothing opens
    -- p79 Y SWITCHES BARS (the user's pick "Yes, Y switches bars"): on Out of combat's bar pages, castbar -> castbar2 -> castbar3 and
    -- round, over the bars the app has on; the slot is kept. Not while carrying (a carried slot stays on its bar). No game action
    if key == "PAD4" and XBAR[tc.view] and not tc.carry then
        local at = XBAR[tc.view]
        for k = 1, 2 do
            local v = XVIEW[(at - 1 + k) % 3 + 1]
            if xOn(v) then setTab(v); report("cb-bar") return true end
        end
        report("cb-one-bar")
        return true
    end
    if key == "PAD4" then return true end               -- p74: the skills' rows bind (A on the Hold row); p76: X moves, here
    return false
end

local function pressTabs(key)
    -- p10 (the user 2026-10-07: "the character tabs auto open to the tab that the cursor is on- I REALLY like this and want to make the other
    -- tabs consistent with this behavior"): the cursor LANDING on a tab opens it at once and stays on it (once per landing: the wall opens
    -- nothing; no game action: the room's own page). LB / RB as before.
    if key == "PADDLEFT" or key == "PADDRIGHT" then
        local i = tabStep(tc.tcur, key == "PADDLEFT" and -1 or 1)       -- p34: over the hidden tab; p56: the situations' row
        if i and i ~= tc.tcur then setTop(TABS[i]) end
    elseif key == "PAD1" then
        if TABS[tc.tcur] ~= top(tc.view) then setTop(TABS[tc.tcur]) end -- open already (the landing did it)
    elseif key == "PADDDOWN" then step(1)
    elseif key == "PAD2" then return false
    end
    return true
end

-- p56 B ONE STEP BACK (the user: "B steps back once, then Home"; no sub-tabs): the chooser / box -> the page (their own B), the page
-- (either device) -> the situation tabs, the tabs -> Home (false: Book's B)
local function backOne()
    if tc.focus == "tabs" then return false end
    tc.focus = "tabs"; tc.tcur = tabIndex(top(tc.view))
    report("back-" .. tc.focus)
    return true
end

local function pressSwitches(key)
    local list = SWITCHES[tc.view] or {}
    if key == "PADDLEFT" then tc.sw = math.max(1, tc.sw - 1); report("switch-cursor")
    elseif key == "PADDRIGHT" then tc.sw = math.min(math.max(1, #list), tc.sw + 1); report("switch-cursor")
    elseif key == "PAD1" then if list[tc.sw] then flip(list[tc.sw]) end
    elseif key == "PADDUP" then step(-1)
    elseif key == "PADDDOWN" then step(1)
    elseif key == "PAD2" then return backOne()
    end
    return true
end

-- p29 the form row: Caster, then the character's forms in the game's order; LANDING on one shows its set (p10's rule, no A needed)
local function pressForms(key)
    local list = formList()
    if key == "PADDLEFT" or key == "PADDRIGHT" then
        tc.fcur = math.min(#list, math.max(0, (tc.fcur or 0) + (key == "PADDLEFT" and -1 or 1)))
        tc.form = tc.fcur == 0 and 0 or (list[tc.fcur] and list[tc.fcur].id or 0)
        tc.formPicked = true                                            -- p44
        report("form")
    elseif key == "PADDUP" then step(-1)
    elseif key == "PADDDOWN" then step(1)
    elseif key == "PAD2" then return false
    end
    return true
end

local function pressSets(key)
    if key == "PADDLEFT" then tc.scur = math.max(2, tc.scur - 1); report("set-cursor")
    elseif key == "PADDRIGHT" then tc.scur = math.min(4, tc.scur + 1); report("set-cursor")
    elseif key == "PAD1" then tc.set = (tc.set == tc.scur) and 1 or tc.scur; report("set")      -- p9: no "None": A again = the base set
    elseif key == "PADDDOWN" then step(1)
    elseif key == "PADDUP" then step(-1)
    elseif key == "PAD2" then return false
    end
    return true
end

-- p40 the radials' plates: the cursor LANDING on a radial shows it (p10's rule); A on it = its settings, A on New makes one; Down its wheel
local function rSelect(r)
    if tc.rpage ~= r then tc.rpage = r; tc.pos = 1 end
end
local function rNew()
    local sr = SR()
    if not sr or type(sr.new) ~= "function" then return false end
    if tc.carry then tc.carry = nil end
    local r, why = sr.new()
    if not r then
        if why == "combat" then refusedCombat() else report("radial-" .. tostring(why)) end
        return false
    end
    tc.rpage, tc.pos = r, 1
    for i, v in ipairs(rPlates()) do if v == r then tc.rplate = i end end
    tc.focus = "buttons"
    report("rnew")
    return true
end
local function pressRpages(key)
    local plates = rPlates()
    if key == "PADDLEFT" or key == "PADDRIGHT" then
        local i = math.min(#plates, math.max(1, tc.rplate + (key == "PADDLEFT" and -1 or 1)))
        if i ~= tc.rplate then
            tc.rplate = i
            if plates[i] ~= "new" and not tc.carry then rSelect(plates[i]) end
            report("rplate")
        end
    elseif key == "PAD1" then
        local v = plates[tc.rplate]
        if v == "new" then rNew()
        elseif v then rSelect(v); tc.focus, tc.rrow, tc.rdel = "rset", 1, nil; report("to-rset") end
    elseif key == "PADDDOWN" then if tc.rpage ~= 0 then step(1) end
    elseif key == "PADDUP" then step(-1)
    elseif key == "PAD2" then return false
    end
    return true
end
-- p40 the radial's settings (the right page): 1 Name, 2 Icon, 3 Opening, 4 Delete; B back to the plates
local function rDrop()
    local sr = SR()
    if inCombat() then refusedCombat() return end
    local ok, why = false, "radial"
    if sr then ok, why = sr.drop(tc.rpage) end
    tc.rdel = nil
    if not ok then report("radial-" .. tostring(why)) return end
    tc.rpage = rSlots()[1] or 0
    tc.rplate, tc.pos, tc.focus = 1, 1, "rpages"
    for i, v in ipairs(rPlates()) do if v == tc.rpage then tc.rplate = i end end
    report("rdeleted")
end
local function pressRset(key)
    if key == "PADDUP" then
        tc.rdel = nil
        if tc.rrow > 1 then tc.rrow = tc.rrow - 1; report("rrow") else tc.focus = "rpages"; report("to-rpages") end
    elseif key == "PADDDOWN" then
        tc.rdel = nil
        if tc.rrow < 4 then tc.rrow = tc.rrow + 1; report("rrow") end
    elseif key == "PAD1" then
        if tc.rrow == 1 then tc.box = { kind = "rname" }; rEvent("name"); report("rbox")
        elseif tc.rrow == 2 then tc.box = { kind = "ricon" }; rEvent("icon"); report("rbox")
        elseif tc.rrow == 3 then rEvent("mode"); report("rmode")
        elseif tc.rdel and GetTime() - tc.rdel <= DEL_S then rDrop()
        else tc.rdel = GetTime(); report("rdel-ask") end
    elseif key == "PAD2" then tc.rdel = nil; tc.focus = "rpages"; report("to-rpages")
    end
    return true
end

-- the DS tab's D-pad (left Chat, up Radial, right Map, down the Home bar): Up's A flips the radial's Hold / Tap (the app's setting)
local function pressDpad(key)
    if DIRS[key] then
        local nxt = nearest(key, 4)
        if nxt then tc.dpos = nxt; report("ds-move")
        elseif key == "PADDUP" then step(-1)
        elseif key == "PADDDOWN" then step(1) end                      -- p19: down to the clean-up row (when there is one)
        return true
    end
    if key == "PAD1" then
        if tc.dpos == 2 then flip("rmode") else report("ds-info") end
        return true
    end
    -- p23 (Home 2026-10-09: two settings for every wheel, open Tap / Hold and pick A / Release): X on the Radial flips the PICK half
    if key == "PAD3" then
        if tc.dpos == 2 then flip("rpick") else report("ds-info") end
        return true
    end
    if key == "PAD2" then return false end
    return true
end

-- p58 THE GRID'S WALK: [list] the rows (the grid's cells, then the pinned Clear / Clear combat spell when there is one), [r] the cursor.
-- Returns the row to go to, or nil + why ("tabs" Up off the first row, "prev" / "next" the neighbour tab past a row's end)
local PINNED = { clear = true, uncombat = true, uncface = true, unhold = true, unswap = true }
function CG.step(list, r, key, ch)
    local n = #list
    local pin = n > 0 and PINNED[list[n].kind] and n or nil
    local cells = pin and n - 1 or n
    local C = CG.COLS
    if pin and r == pin then
        if key == "PADDUP" then
            if cells == 0 then return nil, "tabs" end
            local last0 = math.floor((cells - 1) / C) * C              -- the last row's first cell - 1
            return math.min(cells, last0 + (ch.gcol or 1))
        end
        return nil
    end
    if cells == 0 then
        if key == "PADDUP" then return nil, "tabs" end
        if key == "PADDDOWN" then return pin end
        return nil, key == "PADDLEFT" and "prev" or key == "PADDRIGHT" and "next" or nil
    end
    r = math.max(1, math.min(r, cells))
    local col = (r - 1) % C
    if key == "PADDLEFT" then
        if col > 0 then return r - 1 end
        return nil, "prev"
    elseif key == "PADDRIGHT" then
        if col < C - 1 and r < cells then return r + 1 end
        return nil, "next"
    elseif key == "PADDUP" then
        if r - C >= 1 then return r - C end
        return nil, "tabs"
    elseif key == "PADDDOWN" then
        if r + C <= cells then return r + C end
        local lastRow0 = math.floor((cells - 1) / C) * C
        if r <= lastRow0 then return cells end                            -- the row below is short: its last cell
        if pin then ch.gcol = col + 1; return pin end
        return nil
    end
end
-- p58: Extra's category [cat] opened or folded (the cursor stays on its header)
function CG.fold(cat)
    tc.xopen[cat] = not tc.xopen[cat] or nil
    if tc.chooser then
        for i, r in ipairs(rows()) do if r.kind == "head" and r.key == cat then tc.chooser.row = i end end
    end
end
-- p70: General's section [cat] folded or opened (the cursor stays on its header)
function CG.gfold(cat)
    tc.gshut[cat] = not tc.gshut[cat] or nil
    if tc.chooser then
        for i, r in ipairs(rows()) do if r.kind == "head" and r.key == cat then tc.chooser.row = i end end
    end
end
-- p70: General's folded sections for the doc ("prof,mount"), nil when none
function CG.gshutStr()
    local o = {}
    for _, c in ipairs(CG.GCATS) do if tc.gshut[c] then o[#o + 1] = c end end
    return #o > 0 and table.concat(o, ",") or nil
end
-- p70 THE SECTIONS' WALK (General): the rows as drawn - a header a row of its own, each section's entries CG.COLS a row - then the
-- pinned Clear. The same answers as CG.step: the row to go to, or nil + why ("tabs" / "prev" / "next")
function CG.mrows(list, cells)
    local vr, cur = {}, nil
    for i = 1, cells do
        if list[i].kind == "head" then vr[#vr + 1] = { i }; cur = nil
        else
            if not cur or #cur >= CG.COLS then cur = {}; vr[#vr + 1] = cur end
            cur[#cur + 1] = i
        end
    end
    return vr
end
function CG.mstep(list, r, key, ch)
    local n = #list
    local pin = n > 0 and PINNED[list[n].kind] and n or nil
    local cells = pin and n - 1 or n
    local vr = CG.mrows(list, cells)
    if pin and r == pin then
        if key == "PADDUP" then
            if #vr == 0 then return nil, "tabs" end
            local last = vr[#vr]
            return last[math.min(#last, ch.gcol or 1)]
        end
        return nil
    end
    if #vr == 0 then
        if key == "PADDUP" then return nil, "tabs" end
        if key == "PADDDOWN" then return pin end
        return nil, key == "PADDLEFT" and "prev" or key == "PADDRIGHT" and "next" or nil
    end
    local ri, ci = 1, 1
    for i, row in ipairs(vr) do for j, x in ipairs(row) do if x == r then ri, ci = i, j end end end
    local row = vr[ri]
    if key == "PADDLEFT" then
        if ci > 1 then return row[ci - 1] end
        return nil, "prev"
    elseif key == "PADDRIGHT" then
        if ci < #row then return row[ci + 1] end
        return nil, "next"
    elseif key == "PADDUP" then
        if ri > 1 then local up = vr[ri - 1]; return up[math.min(#up, ci)] end
        return nil, "tabs"
    elseif key == "PADDDOWN" then
        if ri < #vr then local dn = vr[ri + 1]; return dn[math.min(#dn, ci)] end
        if pin then ch.gcol = ci; return pin end
        return nil
    end
end
-- p58: the open categories for the doc ("cmd,ds"), nil when none
function CG.open()
    local o = {}
    for _, c in ipairs(CG.CATS) do if tc.xopen[c] then o[#o + 1] = c end end
    return #o > 0 and table.concat(o, ",") or nil
end

local function pressChooser(key)
    local list = rows()
    local T = ctabs()
    -- p11: the neighbour tab, opened at its first row (no wrap); the cursor stays where it was (the tab row or the rows)
    local function nextTab(d)
        local i = ctabIndex(tc.chooser.list) + d
        if T[i] then tc.chooser.list, tc.chooser.row = T[i], 1; report("list") end
    end
    -- p66 (the user on test 1550, 2026-12-01: "when binding a spell L and R should shift to the new bottom tabs until a spell is
    -- selected, after leaving that menu then it can return to the top tabs"; p30's "LB / RB stay the room's tabs" reversed): while the
    -- chooser is open LB / RB step ITS tabs (Spells, General, Professions, Extra, Macros), as D-pad Left / Right do: no wrap, the
    -- neighbour tab at its first row, the cursor where it was (the tab row or the rows). A pick or B closes the chooser and LB / RB
    -- are the room's situations again (press). Party mode's chooser has no tabs (one list): there they stay the room's (PT.pressChooser)
    if tc.view == "party" and PT.pressChooser then return PT.pressChooser(key) end   -- p33: the party chooser (one list, no tabs)
    if key == "PADLSHOULDER" or key == "PADRSHOULDER" then
        nextTab(key == "PADLSHOULDER" and -1 or 1)
        return true
    end
    if tc.chooser.tabs then                                 -- the cursor on the chooser's tab row
        if key == "PADDLEFT" or key == "PADDRIGHT" then nextTab(key == "PADDLEFT" and -1 or 1)
        elseif key == "PADDDOWN" or key == "PAD1" then tc.chooser.tabs = nil; report("to-rows")
        elseif key == "PAD2" then tc.chooser = nil; report("chooser-closed") end
        return true
    end
    -- p58 AN ICON GRID (the spell tabs, Macros): walked as drawn, CG.COLS a row, the pinned Clear under its last row
    local shownList = tc.chooser.list == "dstool" and "extra" or tc.chooser.list
    if shownList == "professions" or shownList == "mounts" then shownList = "general" end    -- p70
    local sections = shownList == "general"
    if (CG.GRID[shownList] or sections) and (key == "PADDUP" or key == "PADDDOWN" or key == "PADDLEFT" or key == "PADDRIGHT") then
        local to, why = (sections and CG.mstep or CG.step)(list, tc.chooser.row, key, tc.chooser)
        if why == "tabs" then tc.chooser.tabs = true; report("to-tabs")
        elseif why == "prev" or why == "next" then nextTab(why == "prev" and -1 or 1)
        elseif to then tc.chooser.row = to; report("row") end
        return true
    end
    if key == "PADDUP" then
        if tc.chooser.row <= 1 then tc.chooser.tabs = true; report("to-tabs")
        else tc.chooser.row = tc.chooser.row - 1; report("row") end
    elseif key == "PADDDOWN" then tc.chooser.row = math.min(math.max(1, #list), tc.chooser.row + 1); report("row")
    elseif key == "PADDLEFT" or key == "PADDRIGHT" then nextTab(key == "PADDLEFT" and -1 or 1)
    elseif key == "PAD1" then
        local thing = list[tc.chooser.row]
        if thing and thing.kind == "head" then (thing.gen and CG.gfold or CG.fold)(thing.key) report("fold")     -- p58 / p70: a header opens / folds (no game action)
        elseif thing then choose(thing) end
    elseif key == "PAD2" then tc.chooser = nil; report("chooser-closed")
    end
    return true
end

local function pressBox(key)
    -- p40: the app's Name keyboard / Icon grid: every press is the app's (an event), until it says the box is done
    if tc.box.kind == "rname" or tc.box.kind == "ricon" then rEvent("key:" .. tostring(key)); report("rkey") return true end
    if key == "PAD1" then confirm()
    elseif key == "PAD2" then tc.box = nil; report("box-cancel") end
    return true
end

WC.padTabCtl = {
    version = 2,                -- p9: tabs, switches, Move
    -- the room opened: the cursor on the tab's own place (the buttons; the DS tab's D-pad); the tab is the last one shown.
    -- p17 `where` = "tabs" (the Controller ROOM's open, Book b30; the user 2026-10-07: "the tabs at the top of the controller menu should
    -- have the arrows side to side when highlighted, and be changed by the Dpad. when opening the room the cursor should start on the top
    -- left tab"): the cursor ON THE TAB ROW, on the first tab (WoW Defaults), which it opens (p10: landing opens)
    -- p82 `where` = "back" (Book b113): the room stayed on screen under a loot or NPC window: the cursor where it was, if it is still there
    enter = function(where)
        tc.on, tc.chooser, tc.box, tc.carry, tc.rdel = true, nil, nil, nil, nil     -- (rdel: a "press again to delete" is over)
        local back = where == "back"
        if back then
            local there = tc.form == 0
            for _, f in ipairs(formList()) do if f.id == tc.form then there = true end end
            if not there then back = false end                          -- (another character's form: a fresh page)
        end
        local view = tc.view
        if not back then
            tc.form, tc.fcur, tc.formAuto, tc.formPicked = 0, 0, nil, false  -- p44: a fresh open forgets the pick, starts on the shown stance bar
        end
        if where == "tabs" then tc.view = TABS[1]; tc.cpos, tc.bpos = tc.cpos or 8, 1 end   -- p56: a fresh open: Out of combat, the controller
        if hidden(top(tc.view)) or (cbView() and CBAR() == nil) then tc.view = "normal" end      -- p53: the bar turned off since (p56: or Party mode)
        if XBAR[tc.view] and not xOn(tc.view) then tc.view = "castbar" end                          -- p79: bar 2 / 3 turned off since
        if not back or tc.view ~= view or ((tc.focus == "switches" or tc.focus == "forms") and not rowThere(tc.focus)) then
            tc.focus = where == "tabs" and "tabs" or HOME_FOCUS[tc.view] or "buttons"
        end
        tc.tcur = tabIndex(top(tc.view))
        local pm = PM()
        if pm then pm.emit(true) end
        report("enter")
    end,
    leave = function()
        tc.on, tc.chooser, tc.box, tc.carry = false, nil, nil, nil
        report("leave")
    end,
    isOn = function() return tc.on end,
    -- p60: the app's "Hold spell" button by touch (Book b79): what Y does on the button the cursor is on (its hold chooser; said why not)
    holdOpen = function()
        if not tc.on or tc.chooser or tc.box or tc.carry then return end
        tc.focus = "buttons"
        bindHold()                                                      -- p74: Y no longer does it on the buttons
    end,
    -- p75: the In melee row's chooser by touch (Book b109's fourth-page code 37 then 22: the row's Bind chip), the cursor on that row
    swapOpen = function()
        if not tc.on or tc.chooser or tc.box or tc.carry then return end
        if PTX.meleeThere() then tc.focus, tc.krow = "skills", 3 end
        PTX.bind()
    end,
    -- p69 A FINGER'S BIND (Book b102's fourth-page code 2): A's chooser on the button the cursor is on (the app's Bind, Home's + on an
    -- empty tap-to-cast slot), so the controller walks the chooser the finger opened. Never over a chooser, a box or a carry (A would
    -- place a carry: a game action); a locked bar is refused as A / X are, never its "Turn on" count; Party mode's page has its own
    -- chooser (PT). A fight: pressButtons refuses and says so. No game action.
    chooseOpen = function()
        if not tc.on or tc.chooser or tc.box or tc.carry or tc.view == "party" then return end
        if cbView() then local lk = cbLock(); if lk then cbRefuse(lk) return end end
        tc.focus = "buttons"
        if skillView() then bindMain() else pressButtons("PAD1") end   -- p74: A selects there now; the finger's Bind binds
    end,
    -- p68 BUTTON MODES (Book b101, PadMap m226): the app's setting [col] for the button the cursor is on, on the tab on show (its hold
    -- entry: the main On release / On press, Hold / Double tap, the hold's looks, the double tap's window - WC.padMap.holdMode); never
    -- with a chooser, a box or a carry up; not the cast bar / radial / Party mode pages or a stick; p78: B only on its page (its Back)
    holdMode = function(col)
        if not tc.on or tc.chooser or tc.box or tc.carry then return false end
        if cbView() or tc.view == "radial" or tc.view == "party" or GRIDS.STICK[tc.pos] then return false end
        if tc.pos == 7 and not bHere() then return false end            -- p78: B's Back (its page: the In combat tab's bare B)
        local pm = PM()
        if not (pm and type(pm.holdMode) == "function") then return false end
        return pm.holdMode(pm.page(), shownSet(), tc.pos, fightView() and "combat" or "normal", col)
    end,
    -- p71 THE SKILL ALERT (PadMap m230): the app's op [op] for side [w] (1 the In combat press, 2 its hold / double tap) of the button the
    -- cursor is on (WC.padMap.alertSet); the same guards as holdMode, but B: p77, its press's alert (WC.padMap.alertSet takes the bare
    -- B's side 1 only, as the controller's A on its page does)
    alertSet = function(w, op)
        if not tc.on or tc.chooser or tc.box or tc.carry then return false end
        if cbView() or tc.view == "radial" or tc.view == "party" or GRIDS.STICK[tc.pos] then return false end
        local pm = PM()
        if not (pm and type(pm.alertSet) == "function") then return false end
        return pm.alertSet(pm.page(), shownSet(), tc.pos, w, op)
    end,
    -- the room is shown but not entered: its chosen set / button / page are sent, so the app shows (and touch changes) the same button
    sync = function() report("sync") end,
    -- a chooser, a box or a carried button: B goes back inside the room, not Home; p55: so does any place below the top tabs
    boxOpen = function() return tc.chooser ~= nil or tc.box ~= nil or tc.carry ~= nil or (tc.on and tc.focus ~= "tabs") end,
    state = function() return tc end,
    chooserRows = function() return tc.chooser and rows() or {} end,     -- p58: the chooser's rows as the cursor counts them (tests)
    press = function(key)
        if not tc.on then return false end
        if tc.box then return pressBox(key) end
        if tc.chooser then return pressChooser(key) end
        if key == "PADLSHOULDER" or key == "PADRSHOULDER" then                    -- p9: LB / RB = the tabs
            local i = tabStep(tabIndex(top(tc.view)), key == "PADLSHOULDER" and -1 or 1)     -- p34: over the hidden tab; p56: the situations
            if i then setTop(TABS[i]) end
            return true
        end
        if tc.carry and key == "PAD2" then tc.carry = nil; report("carry-cancel") return true end
        -- p55: B one level back (the radial's settings and the party tab's right page keep their own B: one step inside the page first)
        if key == "PAD2" and tc.focus ~= "tabs" and tc.focus ~= "rset" and tc.focus ~= "pright" and tc.focus ~= "modes"
            and tc.focus ~= "sheet" and tc.focus ~= "skills" then return backOne() end
        -- p31 (the user on test20: "We can use the select button to cycle these tabs"): Select cycles the form row, the caster then each
        -- form, round, wherever the cursor is (Book b43 keeps Select for the room)
        if key == "PADBACK" then
            if tc.view == "party" then return true end                  -- p33: no form row on the Party tab
            local list = formList()
            if (tc.view == "combat" or (tc.view == "normal" and rowThere("forms"))) and #list > 0 then
                tc.fcur = ((tc.fcur or 0) + 1) % (#list + 1)
                tc.form = tc.fcur == 0 and 0 or list[tc.fcur].id
                tc.formPicked = true                                    -- p44
                report("form")
            end
            return true
        end
        if tc.focus == "tabs" then return pressTabs(key) end
        if tc.focus == "subtabs" then tc.focus = "tabs"; return pressTabs(key) end      -- p56: no sub-tabs (an old cursor: the tabs)
        if tc.focus == "switches" then return pressSwitches(key) end
        if tc.focus == "sets" then return pressSets(key) end
        if tc.focus == "forms" then return pressForms(key) end
        if tc.focus == "rpages" then return pressRpages(key) end
        if tc.focus == "rset" then return pressRset(key) end
        if tc.focus == "skills" then return pressSkills(key) end       -- p74
        if tc.focus == "modes" then return pressModes(key) end         -- p68
        if tc.focus == "sheet" then return pressSheet(key) end         -- p71
        if tc.focus == "dpad" then return pressDpad(key) end
        if tc.focus == "psets" and PT.pressSets then return PT.pressSets(key) end      -- p37
        if tc.focus == "ptouch" and PT.pressTouch then return PT.pressTouch(key) end
        if tc.focus == "pdiam" and PT.pressDiam then return PT.pressDiam(key) end
        if tc.focus == "pright" and PT.pressRight then return PT.pressRight(key) end
        if tc.focus == "cleanup" or tc.focus == "shared" then           -- p19 / p21: A asks (a box that names it all), Up the D-pad, B Home
            if key == "PAD1" then
                local k = tc.focus == "cleanup" and "cleanup" or "cleanshared"
                tc.box = { kind = k }; report("box-" .. k) return true
            end
            if key == "PADDUP" then tc.focus = "dpad"; report("to-dpad") return true end
            local other = tc.focus == "cleanup" and "shared" or "cleanup"
            if (key == "PADDLEFT" and other == "shared") or (key == "PADDRIGHT" and other == "cleanup") then
                if rowThere(other) then tc.focus = other; report("to-" .. other) end
                return true
            end
            if key == "PAD2" then return false end
            return true
        end
        return pressButtons(key)
    end,
    -- TOUCH (the app's own boxes asked first): picks and the ONE actions on the chosen button
    -- a finger's pick moves the cursor with it (item 19: one cursor, where the last choice was made)
    -- p25: Book's quiet enter / leave
    keepMode = function(on) keep.on, keep.set, keep.pos, keep.at = on and true or false, false, false, GetTime() end,
    keepOn = function() return keepOn() end,                                -- p45: PadMap m144 reads it (read only)
    touchSet = function(k)
        if tc.view == "radial" and not keepOn() then report("not-on-radial") return end  -- p16: the radial has no sets
        if cbView() then report("cb-no-sets") return end                                -- p53: the cast bar has no sets
        if k >= 1 and k <= 4 then
            if keepOn() then keep.set = true end
            tc.set = k
            if k >= 2 then tc.scur = k end
            if tc.on and not tc.chooser and not tc.box and not tc.carry then tc.focus = "sets" end
            report("touch-set")
        end
    end,
    touchPos = function(k)
        -- p49: right after the one-shot talentn 38 pick (the app sends it in the same touch), button codes 1 / 2 are L3 / R3 (9 / 10)
        if tc.from12 and GetTime() - tc.from12 <= 3 and (k == 1 or k == 2) and tc.view == "normal" then k = k + 8 end
        tc.from12 = nil
        if GRIDS.STICK[k] and tc.view == "normal" then
            tc.pos = k
            if tc.on and not tc.chooser and not tc.box then tc.focus = "buttons" end
            report("touch-pos")
            return
        end
        if tc.view == "radial" and k > rShown(tc.rpage) then report("touch-pos-none") return end     -- p40: past the "+"
        if k >= 1 and k <= 8 then
            if keepOn() then keep.pos, keep.at = true, GetTime() end
            tc.pos = k
            if tc.on and not tc.chooser and not tc.box then tc.focus = "buttons" end
            report("touch-pos")
        end
    end,
    touchPage = function(k)
        if tc.view == "radial" then report("not-on-radial") return end          -- p40: no pages (the radials are radial ops)
        if cbView() then report("cb-no-sets") return end                                -- p53: nor pages
        local pm = PM(); if pm and pm.showPage(k) then report("touch-page") end
    end,
    -- p9 (the padtab row): the tab (1-3, a pick), Move's pick-up (a pick), its PLACE / SWAP (ONE game action), its cancel (a pick)
    touchTab = function(k) if TABS[k] then setTab(TABS[k]) end end,
    -- p57 (Book b72: padtab 39, 38 then 5 + k): a finger on the chooser's tab k (CTABS' order): that list, its first row, the cursor on
    -- the tab (as the controller's own Left / Right there), so Down lands on its first row
    touchChooserTab = function(k)
        local key = CTABS[k]
        if not tc.on or not tc.chooser or tc.view == "party" or not key then return end
        for _, v in ipairs(ctabs()) do
            if v == key then
                tc.chooser.list, tc.chooser.row, tc.chooser.tabs = key, 1, true
                report("list")
                return
            end
        end
    end,
    -- p53 (Book b60): the app's Tap-to-cast bar setting (padtab 39 then 30 on / 31 off; kept), and the tab by touch (39 then 29; [slot] =
    -- the cursor's slot, the try prompt's slot 1). p55 (D2): Off no longer hides the page: it shows dimmed with "Turn on"
    touchCbTab = function(on)
        db().castBarTab = on and true or false     -- p55: false = told Off (nil = never told: not Off)
        if tc.on then report("cb-tab") end
    end,
    touchCbOpen = function(slot)
        if CBAR() == nil then report("cb-tab-off") return end
        if type(slot) == "number" and slot >= 1 and slot <= CB_N then tc.bpos = slot; if cbView() then tc.pos = slot end end
        if tc.focus ~= "switches" then tc.focus = "buttons" end
        setTab("castbar")
    end,
    -- p79 (Book b111: page-4 code 15, a global slot 9-24, then 30 / 31): bar [b]'s (2 / 3) page by touch at [slot] (1-8), [chooser] =
    -- its chooser open on that slot too (Home's +); the app opens only a bar it has on, so its More bars count is at least that far
    touchCbBarOpen = function(b, slot, chooser)
        if CBAR() == nil or (b ~= 2 and b ~= 3) then report("cb-tab-off") return end
        if (tc.cbmore or 0) < b - 1 then tc.cbmore = b - 1 end
        if type(slot) == "number" and slot >= 1 and slot <= CB_N then tc.bpos = slot; if cbView() then tc.pos = slot end end
        if tc.focus ~= "switches" then tc.focus = "buttons" end
        setTab(b == 2 and "castbar2" or "castbar3")
        if chooser then WC.padTabCtl.chooseOpen() end
    end,
    -- p79 (Book b111: page-4 code 15 then 25-27 = 0-2): the app's More bars - how many extra bars are on (Y's bars); in memory only. A bar page
    -- of a bar now off goes back to bar 1's
    touchCbMore = function(n)
        if type(n) ~= "number" or n < 0 or n > 2 then return end
        tc.cbmore = n
        if tc.on and XBAR[tc.view] and not xOn(tc.view) then setTab("castbar") elseif tc.on then report("cb-more") end
    end,
    cbMore = function() return tc.cbmore or 0 end,
    -- p55 (Book b70: padtab 39 then 1): In combat > Tap to cast by touch (the room open)
    touchCbFightOpen = function(slot)
        if CBAR() == nil then report("cb-tab-off") return end
        if type(slot) == "number" and slot >= 1 and slot <= CB_N then tc.bpos = slot end
        if tc.focus ~= "switches" then tc.focus = "buttons" end
        setTab("cbfight")
    end,
    -- p56 (Book b71: padtab 39, 38 then 1): Party mode's bar by touch (the room open; Party mode allowed)
    touchCbPartyOpen = function(slot)
        if CBAR() == nil or hidden("party") then report("cb-tab-off") return end
        if type(slot) == "number" and slot >= 1 and slot <= CB_N then tc.bpos = slot end
        if tc.focus ~= "switches" then tc.focus = "buttons" end
        setTab("pbar")
    end,
    -- p55 (Book b70: padtab 39 then 2 / 3, after ActionBar took it): the app's Show in combat changed; the page says it
    touchCbShow = function()
        if tc.on then report("cb-show") end
    end,
    -- p56 (Book b71: padtab 39, 38 then 2 / 3, after ActionBar took it): the app's Bar in Party mode changed; the page says it
    touchCbPShow = function()
        if tc.on then report("cb-pshow") end
    end,
    -- p29: a finger on the form row (padtab 15 = Caster, 16-25 = the forms in the game's order): a pick, no game action
    touchForm = function(k)
        local list = formList()
        if k == 0 or list[k] then
            tc.fcur = k; tc.form = k == 0 and 0 or list[k].id; tc.formPicked = true      -- p44
            if tc.on and not tc.chooser and not tc.box then tc.focus = "forms" end
            report("touch-form")
        end
    end,
    touchCarry = function() if not tc.carry then carryStart() end end,
    -- p40 / p49 RADIAL OPS BY TOUCH (Book b53: padtab 39, the one-shot pick, then code 5 + c = radial op c): 0-5 show radial
    -- slot c + 1 (a pick), 6 New, 7 its settings (a pick), 10 DELETE the radial shown (the app asked "Tap again" first), 11 / 12 the
    -- Name / Icon box opened by a finger (the controller's presses go to the app), 13 that box done (the controller back)
    touchRadial = function(c)
        if tc.view ~= "radial" then report("not-radial") return end
        local sr = SR()
        if not sr then return end
        if c >= 0 and c <= 5 then
            if sr.has(c + 1) then
                rSelect(c + 1)
                for i, v in ipairs(rPlates()) do if v == c + 1 then tc.rplate = i end end
                if tc.on and not tc.chooser and not tc.box then tc.focus = "rpages" end
                report("touch-rplate")
            end
        elseif c == 6 then rNew()
        elseif c == 7 then
            if sr.has(tc.rpage) then tc.focus, tc.rrow, tc.rdel = "rset", 1, nil; report("touch-rset") end
        elseif c == 10 then
            if sr.has(tc.rpage) then rDrop() end
        elseif c == 11 or c == 12 then
            tc.box = { kind = c == 11 and "rname" or "ricon" }; tc.focus = "rset"; tc.rrow = c == 11 and 1 or 2; report("rbox")
        elseif c == 13 then
            if tc.box and (tc.box.kind == "rname" or tc.box.kind == "ricon") then tc.box = nil end
            report("rbox-done")
        end
    end,
    touchPlace = function() carryPlace() end,
    -- p20: a finger's Cancel also closes the controller's clean-up box (the room draws that box over the DS tab; nothing done)
    touchCancel = function()
        if tc.carry then tc.carry = nil; report("carry-cancel")
        elseif tc.box and (tc.box.kind == "cleanup" or tc.box.kind == "cleanshared") then tc.box = nil; report("box-closed") end
    end,
    -- p19 (padtab 11 / 12, Book b31): the clean-up's list (its "padclean" document) and the run after the app's own box named it all
    touchCleanList = function() local pm = PM(); if pm and type(pm.cleanupDoc) == "function" then pm.cleanupDoc("ask") end end,
    touchCleanRun = function()
        local pm = PM()
        local ok = pm and type(pm.cleanupRun) == "function" and pm.cleanupRun()
        if tc.box and tc.box.kind == "cleanup" then tc.box = nil end     -- p20: the controller's box, answered by a finger
        if tc.focus == "cleanup" then tc.focus = "dpad" end
        report(ok and "cleaned" or "clean-refused")
    end,
    -- p21 (padtab 13, Book b32): the shared DS macros' run, after the app's own box named them
    touchSharedRun = function()
        local pm = PM()
        local ok = pm and type(pm.sharedRun) == "function" and pm.sharedRun()
        if tc.box and tc.box.kind == "cleanshared" then tc.box = nil end
        if tc.focus == "shared" then tc.focus = "dpad" end
        report(ok and "shared-cleaned" or "shared-refused")
    end,
    -- the touch's one-shot "combat layer" pick (talentn 39, the app sends it in the same touch, before the ONE action)
    combatLayer = function() tc.combatAt = GetTime() end,
    -- p46 THE ONE-SHOT PICK BY TOUCH (Book b52): padtab 39 = the pick (fresh 2 s); the padtab column after it is its code (Book: the
    -- radial ops 5-18, the cast bar 19-31). p54: Smart Range's codes 0-4 (touchSr) are gone; those numbers stay unused
    srPick = function() tc.srAt = GetTime() end,
    srWants = function() return tc.srAt ~= nil and GetTime() - tc.srAt <= 2 end,
    srDrop = function() tc.srAt = nil end,
    touchClear = function()
        if keepOn() then report("keep-refused") return end                                 -- p25: a restore never clears
        if tc.chooser and tc.chooser.swap then                                            -- p75: the swap chooser's Clear
            tc.combatAt = nil
            if inCombat() then refusedCombat() return end
            local pm = PM()
            local at = pm and pm.swapAt
            if type(at) == "function" and at(pm.page(), shownSet(), tc.pos, "combat") then act({ kind = "unswap", swap = true }); report("cleared") end
            return
        end
        if tc.chooser and tc.chooser.hold then                                            -- p59: the hold chooser's Clear
            tc.combatAt = nil
            if inCombat() then refusedCombat() return end
            local pm = PM()
            if pm and type(pm.holdAt) == "function" and pm.holdAt(pm.page(), shownSet(), tc.pos, fightView() and "combat" or "normal") then act({ kind = "unhold", hold = true }); report("cleared") end
            return
        end
        local combat = tc.combatAt and GetTime() - tc.combatAt <= COMBAT_PICK_S
        tc.combatAt = nil
        local h = here()
        if cbView() then                                                                    -- p55: the slot's own Clear (its layer)
            local lk = cbLock()
            if lk then cbRefuse(lk) return end
            if filled(h) then act({ kind = "clear" }); report("cleared") end
            return
        end
        if combat then
            if isCombat(h) then act({ kind = "uncombat" }); report("cleared")
            elseif isFace(h) and h.cf then act({ kind = "uncface" }); report("cleared") end
        elseif filled(h) then act({ kind = "clear" }); report("cleared") end
    end,
    -- by touch too, the view the app shows (a no-action pick is not needed: the action's own pick says it); the controller's view is the addon's
    view = function() return tc.view end,
    -- command k (1-11 by the talents row's codes 16-26); right after the one-shot pick `commandsFrom12` (talentn 38, the app sends it in the
    -- same touch) k counts from command 12: the talents row has no column left for more commands
    commandsFrom12 = function() tc.from12 = GetTime() end,
    touchCommand = function(k)
        local pm = PM()
        local now = GetTime()
        if tc.from12 and now - tc.from12 <= 3 then k = k + 11 end
        tc.from12 = nil
        if keepOn() then report("keep-refused") return end                                 -- p25: a restore puts spells only
        if tc.view == "radial" then report("not-on-radial") return end                 -- p16: a radial casts spells
        local lk = cbLock()
        if lk then tc.combatAt = nil; cbRefuse(lk) return end                         -- p55
        if tc.combatAt and now - tc.combatAt <= COMBAT_PICK_S then tc.combatAt = nil; report("not-in-combat-view") return end
        local c = pm and pm.commands()[k]
        if c then act({ kind = "command", key = c.key }); report("put") end
    end,
    touchSpell = function(id)
        if tc.view == "party" and PT.touchSpell then return PT.touchSpell(id) end      -- p33: the picked party slot's spell
        if tc.chooser and tc.chooser.swap and not keepOn() then                          -- p75: a finger on the swap chooser
            tc.combatAt = nil
            if inCombat() then refusedCombat() return end
            local slot = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(id)
            if not slot then report("spell-not-in-book") return end
            act({ kind = "spell", id = id, slot = slot, swap = true }); report("put")
            return
        end
        if tc.chooser and tc.chooser.hold and not keepOn() then                          -- p59: a finger on the hold chooser
            tc.combatAt = nil
            if inCombat() then refusedCombat() return end
            local slot = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(id)
            if not slot then report("spell-not-in-book") return end
            act({ kind = "spell", id = id, slot = slot, hold = true }); report("put")
            return
        end
        local combat = tc.combatAt and GetTime() - tc.combatAt <= COMBAT_PICK_S
        tc.combatAt = nil
        if keepOn() then
            -- p25: in the keep mode a spell is ALWAYS an In-combat setting, and only after a fresh set and button pick (a lost pick must
            -- never put it on a wrong button or the game's bar); the picks are used up by this put
            local fresh = keep.set and keep.pos
            keep.set, keep.pos = false, false
            if not fresh then report("keep-no-pick") return end
            if tc.view == "radial" then report("keep-refused") return end
            combat = true
        end
        if GRIDS.STICK[tc.pos] and (combat or tc.view ~= "normal") then report("stick-normal") return end    -- p52: WoW Defaults' only
        local lk = cbLock()
        if lk then cbRefuse(lk) return end                                                -- p55: the bar Off, the fight layer hidden
        local slot = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(id)
        if not slot then report("spell-not-in-book") return end
        local h = here()
        if h and h.kind == "fixed" and not (combat and isFace(h)) then report(isFace(h) and "fixed" or "stays-back") return end
        local kind = tc.view == "radial" and "rspell"
            or combat and (isFace(h) and "cface" or "combat") or (isCombat(h) and "otherwise" or "spell")
        if kind == "rspell" and inCombat() then refusedCombat() return end              -- p16: the cells freeze in a fight
        local th = { kind = kind, id = id, slot = slot }
        -- p80: a finger's put on B says it too - as a TOUCH note ("touch-b-bound-hold" / "touch-b-bound-dt", the review): the app keeps
        -- its open chooser / box on a touch note (PadMapModel.touchNote), as it did on this put's "put"
        local n = putNote(th)
        if n ~= "put" then n = "touch-" .. n end
        act(th); report(n)
    end,
    -- p12 THE "extra" PAD ROW (the pad owner's YES 2026-10-07, with ONE mandatory rule): every extra tap needs a FRESH page pick first
    -- (padtab 6 / 7 / 8 = entries from 0 / 40 / 80; one-shot, stale after PICK_S), so a lost pick never puts a wrong entry. The tap then puts
    -- Extra entry page + col + 1 on the chosen button: ONE put out of combat (refused in a fight before any pickup); the answer names it.
    -- p13 THE LEFT BUMPER FROM THE APP (the user on b124: "the main tabs in the controller room move right with R but wont move back left
    -- with L"): on this device LB is the game's emulated Ctrl (GamePadEmulateCtrl = PADLSHOULDER, MEASURED 2026-09-28, AGENT_LOG "BUTTON
    -- TEST ANSWERED"), so the game never hands it to the capture; the app reads the bumper itself (getevent, read-only) and taps padtab 9
    -- on its release. It does what LB does: a box open, nothing; the chooser open, its tab before (p66); else the room's tab before.
    touchShoulder = function(d)
        if not tc.on or tc.box then return end
        local key = d < 0 and "PADLSHOULDER" or "PADRSHOULDER"
        if tc.chooser then pressChooser(key) return end
        local i = tabStep(tabIndex(top(tc.view)), d < 0 and -1 or 1)       -- p34: over the hidden tab; p56: the situations
        if i then setTop(TABS[i]) end
    end,
    touchExtraPage = function(base) tc.xpage = { base = base, at = GetTime() } end,
    -- p58 (Book b73): the MACRO page pick (one-shot, as the extra page's): the "extra" row's column that follows is macro base + col + 1
    touchMacroPage = function(base) tc.xpage = { base = base, at = GetTime(), mac = true } end,
    -- p58: a finger on Extra's category k (CG.CATS) folds / opens it, the controller's list too
    touchFold = function(k)
        if not tc.on or not CG.CATS[k] then return end
        CG.fold(CG.CATS[k]); report("fold")
    end,
    -- p70 (Book b103: padtab 39, 38, 0 then 2 + k): a finger on General's section k (CG.GCATS) folds / opens it, the controller's list too
    touchGenFold = function(k)
        if not tc.on or not CG.GCATS[k] then return end
        CG.gfold(CG.GCATS[k]); report("fold")
    end,
    touchExtra = function(col)
        local pick = tc.xpage
        tc.xpage = nil
        -- p41: the touch's one-shot "combat layer" pick before it (the app on In combat) = the entry is for the fight layer
        local combat = tc.combatAt and GetTime() - tc.combatAt <= COMBAT_PICK_S or nil
        tc.combatAt = nil
        if not pick or GetTime() - pick.at > EXTRA_PICK_S then return false, "no page picked" end
        if tc.view == "radial" then report("not-on-radial") return false, "radial" end   -- p16
        local holdNow = tc.chooser and tc.chooser.hold or nil                          -- p59: a finger on the hold chooser
        local swapNow = tc.chooser and tc.chooser.swap or nil                          -- p75: a finger on the swap chooser
        if inCombat() then refusedCombat() return false, "combat" end
        local lk = cbLock()
        if lk then cbRefuse(lk) return false, lk end                                      -- p55
        local pm = PM()
        local list = pm and type(pm.extraList) == "function" and pm.extraList() or {}
        if pick.mac then                                                    -- p58: the player's macros (PadMap m177 macList)
            list = {}
            for _, m in ipairs(pm and type(pm.macList) == "function" and pm.macList() or {}) do list[#list + 1] = { kind = "macro", key = m.n } end
        end
        local idx = pick.base + col + 1
        local x = list[idx]
        if not x then return false, "no entry", idx end
        local h = here()
        if swapNow then
            local thing = (x.kind == "command" or x.kind == "bind" or x.kind == "macro") and { kind = x.kind, key = x.key, swap = true }
                or { kind = x.kind, id = x.id, swap = true }
            if not bindHere(thing) then return false, "bind not here", idx, x end
            act(thing); report("put")
            return true, nil, idx, x
        end
        if holdNow then
            local thing = (x.kind == "command" or x.kind == "bind" or x.kind == "macro") and { kind = x.kind, key = x.key, hold = true }
                or { kind = x.kind, id = x.id, hold = true }
            if not bindHere(thing) then return false, "bind not here", idx, x end
            act(thing); report("put")
            return true, nil, idx, x
        end
        -- p43: on In combat a base X / Y / A takes it on its fight layer (B stays the game's Back)
        if h and h.kind == "fixed" and not ((fightView() or combat) and isFace(h)) then
            report(isFace(h) and "fixed" or "stays-back") return false, "fixed", idx, x
        end
        if (fightView() or combat) and onlySpells() then report("spells-only") return false, "spells only", idx, x end
        if GRIDS.STICK[tc.pos] and combat then report("stick-normal") return false, "stick normal", idx, x end   -- p52: anything, WoW Defaults' only
        if not bindHere(x) then return false, "bind not here", idx, x end
        act((x.kind == "command" or x.kind == "bind" or x.kind == "macro") and { kind = x.kind, key = x.key } or { kind = x.kind, id = x.id }, combat)
        report("put")
        return true, nil, idx, x
    end,
    -- the app's layout (a no-action pick): true = Nintendo's swapped face diamond
    setLayout = function(swap)
        db().padLayout = swap and "swap" or "plain"
        if tc.on then report("layout") end
    end,
    layout = layout,
    place = { under = slotUnder, over = placeOver },      -- p56: the controller <-> bar columns (tools/test_controller_situations.py)
}

-- ---------------------------------------------------------------- p33 THE PARTY MODE TAB (PARTY_BUILD.md 4.4; PadMap m77 holds the settings)
-- p37 (party_design.md B and the user's decisions 2026-11-11): the tab is drawn on the normal layers' own picture, and the cursor walks
-- it as it walks them: the SET ROW (ZL, ZR; ZL + ZR locked: nothing happens with both held), the TOUCH ROW (Touch: the second tap's
-- action; Hold: the player menu, locked), the two DIAMONDS (the D-pad: all four directions move the pick, locked - p38, the user's
-- adaptive rows 2026-11-11; the faces: A, X, Y as set, B the red Back, locked).
-- ZL / ZR (chosen on the set row, or held) show that layer's A / X / Y. A on a place = the right page; there A = its ONE red action
-- (Change: the chooser; with Smart Y on, Y's page: Remove a party buff / Add one / Change the In combat action), B = back.
-- By touch (Book's padtab): 26 the tab, 27-36 a slot pick (fresh 2 s), 37 the picked slot's no-spell value, Book's two-tap spell.
-- Every setting is PadMap's (WC.padMap.party.put / padd / pbRemove, each answered with a partyack); nothing here touches the game.
local function partyTab()
    -- the slot on (set, position): position 8 A, 5 X, 6 Y (the router's numbers, as the normal page); set 1 base, 2 ZL, 3 ZR
    local FACE = { [8] = "a", [5] = "x", [6] = "y", [7] = "b" }
    local function slotAt(set, pos)
        local f = FACE[pos]
        if not f or set == 4 then return nil end
        if f == "b" then return set == 1 and "b" or nil end            -- p72: the bare B's binding (its hold: Party mode off)
        if set == 1 then return f == "y" and "yc" or f end
        return (set == 2 and "zl" or "zr") .. f
    end
    -- padtab 27-36: slot k -> where the cursor goes (PartyModel.PICKS' order)
    local PICK = { { 1, 8 }, { 1, 5 }, { 1, 6 }, "touch", { 2, 8 }, { 2, 5 }, { 2, 6 }, { 3, 8 }, { 3, 5 }, { 3, 6 } }
    local NONE = { yc = "inspect", touch = "target" }      -- the chooser's no-spell row (else "empty")
    local PICK_S = 2
    local function party() local pm = PM(); return pm and type(pm.party) == "table" and pm.party or nil end
    local function cfg() local p = party(); if not p then return nil end; local ok, c = pcall(p.cfg); return ok and c or nil end
    -- the layer on show: a held trigger (the game's active set) wins over the one chosen on the set row
    local function shownP()
        if type(WC.spellsActiveSet) == "function" then
            local ok, a = pcall(WC.spellsActiveSet)
            if ok and type(a) == "number" and a >= 2 and a <= 4 then return a end
        end
        return tc.pset or 1
    end
    PT.shown = shownP
    -- the slot under the cursor (the Touch row's Touch, a face on the layer on show), else nil (a locked place)
    local function curSlot()
        if tc.focus == "ptouch" or (tc.focus == "pright" and tc.pfrom == "touch") then return tc.ptouch == 1 and "touch" or nil end
        return slotAt(shownP(), tc.ppos)
    end
    PT.curSlot = curSlot
    -- the right page's rows: one (Change), or for Y with Smart Y on the party list's rows, the Add row, then "In combat" (Change)
    local function rightRows()
        if curSlot() ~= "yc" then return { { kind = "change" } } end
        local c = cfg()
        if not (c and c.sy and c.sy.on) then return { { kind = "change" } } end
        local out = {}
        for k, e in ipairs(c.sy.list or {}) do out[#out + 1] = { kind = "remove", k = k, id = e.id } end
        out[#out + 1] = { kind = "add" }
        out[#out + 1] = { kind = "change" }
        return out
    end
    PT.rightRows = rightRows
    -- the chooser's rows: "party" = the no-spell row, then partycfg.spells by id; "pbuff" = the party buffs known and not listed yet
    PT.rows = function()
        local out = {}
        if not tc.chooser then return out end
        local c = cfg() or {}
        if tc.chooser.list == "pbuff" then
            local listed = {}
            for _, e in ipairs(c.sy and c.sy.list or {}) do listed[e.id] = true end
            for _, e in ipairs(c.sy and c.sy.known or {}) do if not listed[e.id] then out[#out + 1] = { kind = "pbuff", id = e.id } end end
            return out
        end
        out[1] = { kind = "pnone", key = NONE[tc.chooser.slot] or "empty" }
        for _, e in ipairs(c.spells or {}) do out[#out + 1] = { kind = "pspell", id = e.id } end
        return out
    end
    local function put(slot, v)
        local p = party()
        if not p then return false end
        if inCombat() then refusedCombat() end           -- PadMap answers partyack why "combat": nothing changes in a fight
        local ok = p.put(slot, v)
        return ok == true
    end
    local function openChooser(list)
        if inCombat() then refusedCombat() return end
        tc.chooser = { list = list, row = 1, slot = curSlot() }
        report("chooser")
    end
    PT.pressChooser = function(key)
        local list = PT.rows()
        if key == "PADLSHOULDER" or key == "PADRSHOULDER" then
            local i = tabStep(tabIndex(top(tc.view)), key == "PADLSHOULDER" and -1 or 1)     -- p34: over the hidden tab; p55
            if i then setTop(TABS[i]) end
            return true
        end
        if key == "PADDUP" then tc.chooser.row = math.max(1, tc.chooser.row - 1); report("row")
        elseif key == "PADDDOWN" then tc.chooser.row = math.min(math.max(1, #list), tc.chooser.row + 1); report("row")
        elseif key == "PAD1" then
            local r, ch = list[tc.chooser.row], tc.chooser
            if not r then return true end
            if inCombat() then refusedCombat() return true end
            local p, ok = party(), false
            if r.kind == "pbuff" then ok = p and p.padd(r.id) == true
            elseif r.kind == "pnone" then ok = put(ch.slot, false)
            else ok = put(ch.slot, r.id) end
            tc.chooser = nil
            report(ok and "put" or "put-refused")
        elseif key == "PAD2" then tc.chooser = nil; report("chooser-closed") end
        return true
    end
    local function toRight(from)
        tc.pfrom, tc.focus, tc.pright = from, "pright", 1
        report("to-pright")
    end
    -- the set row: ZL / ZR shown by A (A again: the base layer); ZL + ZR locked
    PT.pressSets = function(key)
        if key == "PADDLEFT" then tc.scur = math.max(2, tc.scur - 1); report("set-cursor")
        elseif key == "PADDRIGHT" then tc.scur = math.min(4, tc.scur + 1); report("set-cursor")
        elseif key == "PAD1" then
            if tc.scur == 4 then report("locked") return true end
            tc.pset = (tc.pset == tc.scur) and 1 or tc.scur; report("set")
        elseif key == "PADDDOWN" then step(1)
        elseif key == "PADDUP" then step(-1)
        elseif key == "PAD2" then return backOne()
        end
        return true
    end
    -- the Touch row: 1 Touch (the picked plate's second tap), 2 Hold (the player menu, locked)
    PT.pressTouch = function(key)
        if key == "PADDLEFT" then tc.ptouch = 1; report("ptouch")
        elseif key == "PADDRIGHT" then tc.ptouch = 2; report("ptouch")
        elseif key == "PADDUP" then step(-1)
        elseif key == "PADDDOWN" then step(1)
        elseif key == "PAD1" then
            if tc.ptouch ~= 1 then report("locked") return true end
            toRight("touch")
        elseif key == "PAD2" then return false
        end
        return true
    end
    -- the diamonds (as drawn: the layout's grid, as the normal page); Up from the top row = the Touch row
    PT.pressDiam = function(key)
        local d = DIRS[key]
        if d then
            local grid = GRIDS[layout()]
            local cur = grid[tc.ppos]
            local best, bestScore
            for i = 1, 8 do
                local g = grid[i]
                if i ~= tc.ppos then
                    local dx, dy = g[1] - cur[1], g[2] - cur[2]
                    local along = dx * d[1] + dy * d[2]
                    if along > 0 then
                        local score = along + 2 * (math.abs(dx * d[2]) + math.abs(dy * d[1]))
                        if not bestScore or score < bestScore then best, bestScore = i, score end
                    end
                end
            end
            if best then tc.ppos = best; report("pmove")
            elseif key == "PADDUP" then step(-1)
            elseif key == "PADDDOWN" then step(1) end                  -- p56: down into Party mode's bar
            return true
        end
        if key == "PAD1" then
            if not curSlot() then report("locked") return true end                      -- p38: the D-pad moves the pick; B; ZL + ZR
            toRight("diam")
            return true
        end
        if key == "PAD2" then return false end
        return true
    end
    -- the right page: its rows (Y with Smart Y on) and the ONE red action for the row under the cursor
    PT.pressRight = function(key)
        local rr = rightRows()
        if key == "PADDUP" then tc.pright = math.max(1, tc.pright - 1); report("pright")
        elseif key == "PADDDOWN" then tc.pright = math.min(#rr, tc.pright + 1); report("pright")
        elseif key == "PAD2" then tc.focus = tc.pfrom == "touch" and "ptouch" or "pdiam"; report("to-prows")
        elseif key == "PAD1" then
            local r = rr[math.min(tc.pright, #rr)]
            if not r then return true end
            if r.kind == "remove" then
                if inCombat() then refusedCombat() return true end
                local p = party()
                local ok = p and p.pbRemove(r.k) == true
                tc.pright = math.max(1, math.min(tc.pright, #rightRows()))
                report(ok and "removed" or "remove-refused")
            elseif r.kind == "add" then openChooser("pbuff")
            else openChooser("party") end
        end
        return true
    end
    -- TOUCH: padtab 27-36 = a slot pick (fresh PICK_S; the cursor moves with it), 37 = its no-spell value, the spell = Book's two taps
    WC.padTabCtl.touchPartySlot = function(k)
        local where = PICK[k]
        if not where then return end
        local slot
        if where == "touch" then
            tc.ptouch, tc.pfrom, slot = 1, "touch", "touch"
            if tc.on and not tc.chooser and tc.view == "party" then tc.focus = "ptouch" end
        else
            tc.pset, tc.ppos = where[1], where[2]
            slot = slotAt(where[1], where[2])
            if tc.on and not tc.chooser and tc.view == "party" then tc.focus = "pdiam" end
        end
        tc.ppick = { slot = slot, at = GetTime() }
        report("touch-pslot")
    end
    local function fresh()
        local p = tc.ppick
        tc.ppick = nil
        if not p or GetTime() - p.at > PICK_S then return nil end
        return p.slot
    end
    WC.padTabCtl.touchPartyNone = function()
        local s = fresh()
        if not s then report("pslot-no-pick") return end
        report(put(s, false) and "put" or "put-refused")
    end
    PT.touchSpell = function(id)
        local s = fresh()
        if not s then report("pslot-no-pick") return end     -- a lost pick never puts a spell on a wrong slot
        report(put(s, id) and "put" or "put-refused")
    end
end
partyTab()

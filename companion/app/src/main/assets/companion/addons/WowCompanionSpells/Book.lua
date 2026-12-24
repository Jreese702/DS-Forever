-- WowCompanionSpells / Book.lua
-- The SPELLBOOK room's controller half: who holds the controller, where the gold glow is, and Bind.
--
-- USER RULINGS (2026-09-28, relayed as the user's answers): two rooms; the Spellbook's first build is "see + put on a button" (select a
-- spell, then press the controller button you want it on, the game's own way); the game's own Spellbook button opens the room on the
-- bottom screen and B hands the controller back; the room is also opened from the bottom bar (touch). UI Art's arrangement B: the
-- spells on the left page, two columns, ten a page, row by row.
--
-- HOW IT HOLDS THE CONTROLLER: as a guest of interact's SHARED CAPTURE (WowCompanion.capture, versions 1-3). The guest receives only the
-- eight buttons: the D-pad on the press, A / B / X / Y on the release. So the game's "LB / RB = tab" cannot be mirrored: the tab row is
-- in the D-pad's reach instead (up from the top row). b25 (the user 2026-10-07: "on the spell book, we need to have x/Y change spell rank and A to bind"): A = Bind, X = a rank lower,
-- Y = a rank higher.
--
-- TAINT RULE (pad owner's caution after the 11:06 freeze): this file NEVER opens or closes PlayerSpellsFrame. It hooks the frame's own
-- OnShow / OnHide, hides it by ALPHA through the capture (spec.hide), and reads a few of its fields. Touch-open takes the capture with no
-- game window at all. Closing the game's book on B is asked of the capture (spec.back, requested from interact); until it exists, B
-- only hands the controller back.
--
-- BIND = what the game's own GamepadActionBarBindingUtil.AssignActionToGamepadStandardSlot does: ClearCursor, pick the spell up from
-- the book, PlaceAction(storage slot), and the cursor tells whether it took. Out of combat only (the capture is never held in combat).
-- WHICH trigger set the press was made in is read from the game's own active bar (GamepadMainActionBarFrame.PageUnit, read only) and,
-- as a cross-check for the first device run, from the controller's own state (LT is the game's Shift on this device); both travel
-- in the answer (`probe`) until the device has said which one is right.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

local BV = "b114"              -- bump on every change; b114 COMBAT BARS START (PadMap m252, issue 757): fourth-page code 37, then 28 = When you attack, 29 = Only in combat; b113 A ROOM ENTERED AGAIN AFTER A LOOT OR NPC WINDOW KEEPS ITS PLACE (the app's RoomBack): the spells row's "suggest" column right before "croom" / "open" / "topen" = the app's word for that re-entry (its column goes out as `win.back`; any other opening starts as ever); onLost keeps the place in ctl.was; b112 also: the app's ABXY location without a room opened (after code 33: 13 Nintendo, 14 Xbox; PadMap m250 padPosTo); b112 THE GAME'S BOOK OPENS ONLY WHEN IT CAN BE HIDDEN, never in a fight (CAST.target), and the room takes the controller again after a loot or NPC window (Interact i203; the user, 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"); b111 MORE TAP-TO-CAST BARS (ActionBar cb24, PadTabCtl p79, issue 653; the user, 2026-12-15: "I want to entertain that user request for multiple tap to cast bars"): the fourth page's code 15 (b100) takes a GLOBAL slot 1-24 (1-8 bar 1, 9-16 bar 2, 17-24 bar 3), then 20 = off the bar, 21-28 = a move / swap within the SAME bar, 30 = the Controller room on that bar's page at that slot, 31 = the same with its chooser open (Home's +); or its FIRST column 25-27 alone = the app's More bars 0-2 (how many extra bars are on: Y's bars in the room, in memory only; page-4 codes 7-10 stay the Collections room's); b110 THE IN MELEE ROW (PadMap m240, PadTabCtl p76; the user, 2026-12-13: back to the three rows, with "a settings button on the melee one"; In combat only): the fourth page's code 37 then 27 = the In melee row's skill alert, its op the NEXT column (as 20 / 21: pt.alertSet side 3), 23 / 26 = the character's In melee row On / Off (WC.padMap.swapWay; 24 / 25, an older app's In melee / At range: On); b109 THE MELEE / RANGE SWAP (PadMap m240, PadTabCtl p75): the fourth page's code 37 then 22 = the swap chooser on the room's chosen button (pt.swapOpen), 23-26 = the character's way round (WC.padMap.swapWay: the class's own, In melee, At range, Off); b108 THE SKILL ALERT (feat/ctl-skill-gear; PadMap m230): code 37 then 20 / 21 (the In combat press / its hold) then the op; b107 THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll; the user, 2026-12-08: "contextual, hold the camera if the tooltip calls for it"): fourth-page code 39, the NEXT padtab column 1 = hold the right stick / 0 = let go (Interact i190's WC.tipStickHold, a lease). b106 TEST 1610 WITHOUT THE DUNGEON ATLAS (the user's pick, 2026-12-08: "Build 1610 without the atlas"): feat/dungeon-atlas's Encounter Journal probe (code 39) is gone with the atlas; Legacy keeps code 6, Collections 7-10, 39 is free again. b105 THE 1610 TEST BUILD MERGE: 1.0.48's b101 (the bind's placements through the gate) next to test 1609's b101-b103 and two b104s (feat/collections-room's door on page-4 codes 7 / 8, feat/legacy-room's page on code 6); all kept, their notes below
--   b104 THE COLLECTIONS ROOM'S DOOR (feat/collections-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the codes, the user: "Legacy gives back 4"): fourth-page codes 7 / 8 = the Collections room shows / was left (WowCompanionCharacter's WC.collections.open / close: it takes / gives back the controller, no game action); 9-10 kept for that room (older notes as above)
--   b104 THE LEGACY PAGE (Talents t9 / TalentsCtl c5, feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages", picks "Own room" and "All 3 pages, in steps"): pg "legacy" is a third page of the room (WC.legacyCtl gets the presses first, as the Talents page's WC.talentsCtl); fourth-page code 6, the NEXT padtab column (fresh 2 s) = the Legacy room's op (WC.legacy.op: 0 open by touch, 1 close, 2-13 its actions and picks, 14 the test build's first-run probe); codes 7-10 stay free (the user's pick "Legacy gives back 4": the Collections room's); no local added (older notes as above)
--   b103 GENERAL'S SECTIONS BY TOUCH (PadTabCtl p70; the user, 2026-12-07: "combine the general, professions and mounts into one tab similar to the other menu"): fourth-page codes 3-5 = a finger on General's section k (General, Professions, Mounts) folds / opens it (pt.touchGenFold), the room held only, no game action; b102 A FINGER'S BIND (PadTabCtl p69; the user, 2026-12-07: "selecting bind, the D pad seems to not move over to the side of the window"): fourth-page code 2 = the Controller room's chooser on the cursor's button, as A there (WC.padTabCtl.chooseOpen; the room held only; no game action); b101 BUTTON MODES (PadMap m226, PadTabCtl p68; the user, 2026-12-06: "Each of these settings should be on the button menu on the right in the controller menu for each button"): fourth-page code 37, the NEXT padtab column (fresh 2 s) is the value for the room's chosen button (WC.padTabCtl.holdMode: 1 / 2 the main On release / On press, 3 / 4 Hold / Double tap, 5-9 the hold's looks 2-6, 10-19 the double tap's window); no local added; b100 THE CAST BAR'S OWN EDITS FROM HOME (the app's CastBarArrange; the user, 2026-12-06: "The tap + add skill and hold to move a skill"): fourth-page code 15, then the slot (1-8), then 20 = off the bar or 20 + the slot it goes to (21-28): WC.castBar.clear / move on the out-of-combat bar; b99 THE APP DRAWS THE TOP WINGS (PadMap m224, ActionBar nbar45; the user's pick 2026-12-05 "App draws both"): fourth-page code 33, the NEXT padtab column (fresh 2 s) 1 = the app draws the top screen's Wings itself (a lease: WC.padMap.appWings, in memory only, display only; ActionBar hides its own Wings' look), 0 = the add-on draws them as before; no local added; b98 COOLDOWN NUMBERS (PadMap m221, ActionBar nbar42; the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action bar"): fourth-page codes 35 / 36 = the app's "Cooldown numbers" off / on (WC.padMap.cdNumbers, in memory only, display only); no local added; b97 THE FIGHT'S EDGES LIGHTER (the stutter work, 2026-12-04): storageFor keeps each place's slot (the game's constants never move); a fight's start / end sets the secure "spells" row again only when the close cell would move or a refresh was refused in the fight; b96 THE CHOOSER'S SIXTH TAB BY TOUCH (b95 is feat/fsg-presets' on int/1557; this one sits above it) (feat/wheel-game-windows, PadTabCtl p67: Mounts is a chooser tab of its own): fourth-page code 34 = touchChooserTab(6); b95 THE OPEN WORLD / CITY PRESETS (Hub hub91, feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just have 2 options. Open world / City"): fourth-page codes 30 / 31 now carry the Open world / City preset - the next FOUR padtab columns (the target fps, then the lowest render %, each in two base-16 digits, the first of each pair on 0-15, the second on 16-31) to WC.fsg.cmd "ow" / "city" as target * 256 + floor; 32 = Measure this spot (the next column 0 stop / 1 start / 2 start with frame generation on); 33 (b94's save) maps nothing; no local added; b94 SMART GRAPHICS' MENU (Hub hub90; the user, 2026-12-02: "we need to build menus for this into our addon"): fourth-page codes 29-33 hand the app's Settings > Performance commands for Forever Smart Graphics to WC.fsg.cmd - 29 smart mode (the NEXT padtab column, fresh 2 s: 0 off / 1 on), 30 / 31 the FPS target / the lowest render % (the next TWO columns: a value in two base-16 digits, the first on 0-15, the second on 16-31), 32 Find my best settings (the next column: 0 start / 1 finish / 2 stop), 33 save this place's data as a city profile (test builds); no local added; b93 THE WINGS' FADE (PadMap m215; the user, 2026-12-01: "When a menu opens the Wings fade out, not lift"): fourth-page code 28, then the NEXT padtab column (fresh 2 s) = 1 a menu is up over the game / 0 none - WC.padMap.menuFade, in memory only, display only; no room, no controller needed; nothing else changed; b92 THE int/1549 MERGE (test build 1549): fix/radial-icons' b91 (page-4 codes 16-21, a radial's chosen icon) and feat/single-layout-editor's b91 (the Wings' six values, page-4 codes 22-27 here - 20-25 on its branch, which overlapped 20 / 21) both kept, one tag above every branch's; nothing else changed; b91 SINGLE SCREEN MODE'S LAYOUT EDITOR (PadMap m210; the user, 2026-11-30: "give me a home layout and combat layout to configure by hand"): the fourth page's codes 22-27 (int/1549: were 20-25, over fix/radial-icons' 16-21) pick one of the Wings' six values for single screen mode and the NEXT padtab column (fresh 2 s) is the value 0-39 (WC.padMap.wingsSet: in memory only, display only; no room, no controller); nothing else changed; b91 A RADIAL'S CHOSEN ICON BY TOUCH (Radial q10): page-4 codes 16-21 = radial 1-6's icon, its file id in the six taps that follow (base 16, digit k on columns 0-15 for k odd, 16-31 for k even: never the same column twice in a row), each within 2 s (WC.spellRadial.setIcon; display only, no room needed); b90 THE 1535 MERGE (test build 1535, 2026-11-26; PadMap m205): fix/druid-combat-forms and fix/hold-tweaks both took b89, both kept, their notes below as each wrote them, the Druid's first: the Bind box's In combat tab with a form chosen edits only that form's set on every layer, and Select (bsel) now moves between the controller and the tap-to-cast bar, so the form row is a finger's pick only; nothing else changed; b89 A FORM'S OWN IN-COMBAT SET ON EVERY LAYER (PadMap m204; a Druid's field report, 2026-11-26): the Bind box's In combat tab with a form chosen puts the spell / item / macro on THAT form's own set for ZL / ZR / ZL + ZR too (PadMap putCombatForm / formFight / putFight / clearCombatForm with the set), never on the caster's fight spell every form shares; B's undo puts it back on the same set; the bare set as before (B never: the game's Back); b89 THE BIND BOX'S SELECT AND THE HOLD'S CONFIRMATION (fix/hold-tweaks, 1535; the user on test 1533, 2026-11-26: "The L and R in the bind menu is really confusing when it cycles to the tap to cast bar. Instead I want select to cycle to the tap to cast and l and r to keep swapping tabs. I also cant see the current hold spells in each menu and it doesn't have a confirmation on the hold spell"): Select in the box is counted (`bsel`: the app moves the box between the situation's controller and its bar; LB / RB only step the situations now, the app's own reader) - b43's form cycling on Select is gone from the box (a finger on the form row still picks), the Controller room keeps its own; a hold placed by a long press asks Keep / Undo as a tap bind does (UNDO.holdPlace keeps what the place held: PadMap m204 holdRestore puts it back, or clearHold); and THE RING AND THE CAST AGREE (fix/hold-tweaks, 1535; PadMap m204): the Bind box's hold time is PadMap's holdSecs, now the ring's full point R (Normal 0.37 s at 60 fps, was F 0.68), and its fallback when PadMap cannot say it 0.37 s (was 0.65); nothing else changed; b88 THE int/1533 REVIEW, ROUND 2 (PadMap m203, test build 1533, 2026-11-26): the app's session bump moves from the fourth page's codes 2-5 to 11-14 - a swallowed fourth-page pick (TapPad's 0.25 s repeat guard: a column-0 tab touch just before the batch's 0) left 39, 38, 2 + k for the SECOND page, whose 2 / 3 turn (and save) Bar in Party mode; the second page's 11-14 are the Spellbook room's tab touches, which act only with that room on its book (never in the Controller room, where column 0 is touched); nothing else changed; b87 THE int/1533 REVIEW (PadMap m202): the fourth page's codes 2-5 = the app's session bump after a SHORT hold fire, 0-3 steps of 34 ms (WC.padMap.holdBump: in memory only, display only - the ring fills when the hold casts); nothing else changed; b86 SINGLE SCREEN MODE (PadMap m199; the user, 2026-11-25: "a single screen mode where the game shifts to the top screen when a button is pushed. We need to rebuild all of our menus and features to work on the top screen when single screen mode is selected"): a FOURTH page of one-shot codes - padtab 39, 38, 0, then N (the second page's 0 is its pick; the third page's 0-39 are all taken): 0 / 1 = the app's single screen mode off / on (WC.padMap.singleSet: in memory only, display only - ActionBar nbar25 shows our top cast bar for every cast, the Wings and the bar in fights, the saved flags untouched); no room, no controller; b85 EDIT HOME'S TOP-SCREEN PREVIEW (PadMap m198; the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should also display the top screen ui so that its easy to visualize"): the third page's codes 32-39 = Edit Home's preview none / In combat (the Wings; + our top cast bar; + its swing) / Party mode (a full party; + the Wings; + the cast bar; + the swing) - WC.padMap.editPreview; no room, no controller; nothing saved; the page's last free codes (0-39 all taken now); b84 THE 1531 MERGE OF feat/hold-cast's REBUILD (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons", then "Yes, rebuild it that way"; test 1531 = the 1530 build (int/1529) with feat/hold-cast's rebuild merged in): both sides kept - b82 (the Bind box times its own held press, the hold time on page-3 codes 29 / 30 / 31) and b83 (the 1530 merge), each note below as written; the page-3 codes stay apart: 26 / 27 the swing, 28 the hold chooser, 29-31 the hold time; nothing else changed; b82 HOLD TO CAST IN THE GAME (PadMap m194; the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons"; after 1529's b80 / b81): (1) the Bind box times its own held press (no marker any more): a watch, only while the box waits, notes when each of its buttons went down (add-on code's read of the controller, padButtons); a face button comes to the box on its release, so its hold is known then; the D-pad comes on its press, so the box waits for its release or the hold time before it decides; held for the hold time (WC.padMap.holdSecs) on a button that has something = its hold spell (UNDO.holdPlace), shorter = the press binds as always; (2) the third page's codes 29 / 30 / 31 = the hold time Short / Normal / Long (PadMap holdTicks: 2 / 3 / 4 looks of the hold clock); no room, no controller; b83 THE 1530 MERGE OF TEST 1529 (b82 is feat/hold-cast's rebuild of hold to cast, made meanwhile on its branch, so this merge sits above it; the user on test 1529, 2026-11-24: "Where's my edit mode tabs?"; test 1529 = int/1528b, the 1530 build = int/1529 (Edit Home tabs, performance, the sign-in Menu) with it merged in): both sides took b80 for the same move (the hold chooser off the swing's 26 to the third page's code 28), and test 1529's b81 (per-tab holds, never on B) came on top; no code clash (both have P3[28] = holdOpen, the swing keeps 26 / 27); all notes kept below as each wrote them (1529's b80 after 1528b's); nothing else changed; b81 THE 1528b MERGE OF feat/hold-cast's PER-TAB HOLDS (the user on test 1528: "Wait the hold buttons are showing on my out of combat bar? It should be seperate"; and "I want to remove the hold option on B it conflicts too hard and does weird shit"): a hold is the tab's own (Out of combat / In combat; Party mode has none for now), never on B (PadMap m193, PadTabCtl p61, ActionBar nbar20); the branch moved its hold button to code 28 too, so b80's 28 stands; nothing else changed here; b80 THE 1528b TEST BUILD MERGE (feat/hold-cast's Controller room follow-ups): its b79 took the third page's code 26 for the hold chooser, but 1528's feat/top-castbar has 26 / 27 = the swing with our top cast bar off / on, so the hold chooser is code 28 (PadMapModel.P3_HOLD; PadTabCtl p60 holdOpen); a held press on an empty button no longer places a hold (PadMap m192 holdOk); both b79s kept, their notes below as each wrote them (the hold button's 26 is now 28); b80 THE 1529 TEST BUILD MERGE: feat/hold-cast's b79 (the hold spell button by touch) and the 1528 merge's b79 both took b79; the hold chooser's third-page code moves off 26 (feat/top-castbar's swing line off, b78) to 28, unused (PadMapModel.P3_HOLD); nothing else changed; b79 THE HOLD SPELL BUTTON BY TOUCH (PadMap m190; the user's follow-up 2026-11-24: "Y on a hold to cast button by the bind button"): the third page's code 26 = the Controller room's hold chooser for the button the cursor is on (PadTabCtl p60 holdOpen; the room open, out of combat; no game action); b79 THE 1528 TEST BUILD MERGE: feat/top-castbar's b78 (the third page's codes 26 / 27, the swing with our top cast bar) and feat/hold-cast's b78 (hold to cast in the Bind box) both took b78; both kept, their notes below as each wrote them; no code clash (hold-cast adds no third-page code); nothing else changed; b78 THE SWING WITH OUR TOP CAST BAR (the user, 2026-11-24, PadMap m190): the third page's codes 26 / 27 = this character's swing line with our top cast bar off / on (PadMap combatCastSwing: the app's Settings > Home "Swing timer", sent out of combat with "Cast bar in fights: Top screen"); no room, no controller needed; b78 HOLD TO CAST IN THE BIND BOX (PadMap m190; the study's "Place as hold"): in this box the pressed button IS the place, so HOLDING it for the hold time places the spell as that button's hold spell (UNDO.holdPlace; the app's gate sends the held press with its marker); b77 THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23, PadMap m187): the third page's codes 24 / 25 = this character's "Cast bar in fights" Bottom screen / Top screen (PadMap combatCastTop; the app sends them out of combat with In fights = Top screen, re-sent until `cc` says it); no room, no controller; b76 THE 1515 MERGE INTO MOVABLE HOME (test build 1515's sticky realm question keeps the third page's 9 = "a new character" and 10-19 = the saved settings 1-10, WC.charKeyPick; movable Home's codes move off them: 20 / 21 = the DS toolbar's mirror bit off / on (PadMap dpadMirror), 22 / 23 = the top-screen combat bar's flag off / on (PadMap combatTop); both histories kept, Home's b75 / b74 and 1515's b74); Home's: b75 THE COMBAT BAR ON THE TOP SCREEN (movable Home phase 3, SPEC.txt sections 11 / 12, the user's D1: opt-in): the third page's codes 11 / 12 = this character's top-screen combat bar flag off / on (PadMap m179 combatTop; the app sends them out of combat for "In fights: Top screen", re-sent until `ct` says it); b74 MOVABLE HOME'S SWAP (the user's rulings 2026-11-20, SPEC.txt section 6 / 12): the third page's codes 9 / 10 = the DS toolbar's mirror bit off / on for this character (PadMap m178 dpadMirror; the app sends them out of combat, re-sent until `d` says it); 1515's: b74 THE STICKY REALM'S QUESTION (Safety k10, the user 2026-11-20: a name is one character, the realm only where its settings live; ambiguous = "the bottom screen asks ONCE"): the THIRD PAGE's 9 = "a new character", 10-19 = the saved settings 1-10 the padmap's who.pk lists (WC.charKeyPick: this GUID's record; logged in, out of combat; no game action, no room needed); b73 THE CHOOSER AS A GRID (the user, 2026-11-20: "maybe a grid similar to the AH ... we also need to add macros here as an option"; PadTabCtl p58, PadMap m177): a THIRD PAGE of one-shot codes - padtab 39, 38, 37, then N (the second page's 37 is its pick; 6-36 are b72's tab touches): 0-3 = the MACRO page pick (the "extra" row's column that follows is the player's macro from 0 / 40 / 80 / 120: PadTabCtl touchMacroPage), 4-8 = Extra's category 1-5 folded / opened (Commands, DS Forever, Controller, Mounts, Items: touchFold); no game action, the room open; b72 A FINGER ON A TAB MOVES THE CURSOR'S TAB TOO (the user, 2026-11-20: "when touching a tab in the controller menu and pressing down after it goes back to the last tab that was open and goes down"): a finger's tab was the app's alone, so the controller's next press went on in the tab the cursor still held. The SECOND PAGE (padtab 39, 38 then N) gets the tabs: 6-10 = the Controller room's chooser tab Spells / General / Professions / Extra / DS (PadTabCtl p57 touchChooserTab: the chooser open), 11-34 = the Spellbook room's tab of skill line 1-24, 35 = its Professions tab (line 100), 36 = its Pet tab (line 101): ctl.tab on that tab, its first page and entry, the cursor ON THE TAB ROW (Down = its first entry, as the controller's own Left / Right there), only while the room holds the controller on the book (no Bind box up); b71 SITUATIONS FIRST (the user, 2026-11-20, Option C; PadTabCtl p56, ActionBar cb15): a SECOND PAGE of one-shot codes, padtab 39 then 38 then N (39 alone had none left): 1 = the Controller room's Party mode bar (the room open), 2 / 3 = the app's "Bar in Party mode" on / off (WC.castBarPartyShow; any time), 4 = the Bind box's Party mode situation on its controller (ctl.bind.party: A / X / Y, with ZL / ZR held, put the box's SPELL on Party mode's slot - WC.padMap.party.put; the D-pad, B with a trigger and ZL + ZR locked: one red pulse, "bind-party-locked"; an item or a macro: "bind-party-spells"), 5 = its Party mode bar (the box's thing on the bar's PARTY layer, cb15 "p"; refused "bind-cb-phidden" with one red pulse while Bar in Party mode is off). The report says `bpm` / `bcp`. bf-on / bf-off and 39 then 26 / 4 leave the Party situation; b70 CONTROLLER | TAP TO CAST (the user, 2026-11-19, the approved proposal; PadTabCtl p55, ActionBar cb14): padtab 39 then 1 = the Controller room's In combat > Tap to cast (the room open), 2 / 3 = the app's "Show in combat" on / off (WC.castBarShow; any time, no room needed), 4 = the Bind box's fourth tab, In combat + Tap to cast (ctl.bind.cb with cbf: the D-pad / A / padtab 39 then 20-25, 27-28 put the box's thing on the bar's IN-COMBAT layer; refused "cb-hidden" with one red pulse while Show in combat is off); 26 stays Out of combat + Tap to cast (cbf off). D8: a BAG ITEM's box gets the Tap to cast tabs too (b59's "spells only" is gone: the bar has taken items since cb9): the item goes on the slot as ActionBar CB.put "item" (its own slot again = off it, as a spell's). The bar Off in the app (castBarTab nil): A on a Tap to cast tab counts `cbon` (the app turns the bar on), nothing is put. spellsctl says `bcf` = 1 on the fight tab and `cbon`. (0 stays b68's pet recall: the retired Smart Range codes 1-4 are the four new ones); b69 A MACRO ONTO THE CAST BAR (GitHub #553, a player: "I cannot assign macros to the bottom screen cast bar"): the Macros room's Bind box (b63) gets the Cast bar tab too (padtab 39 then 26; its D-pad / A and padtab 39 then 20-25 / 27-28 as a spell's), and the pick puts the player's macro BY NAME on that slot (its own slot again = off it, as a spell's; UNDO.macCastBar: the b63 checks "missing" / "taken" first, then ActionBar cb13 WC.castBarMacro); only while ActionBar takes macros (WC.castBarMacro); a bag item's box stays spells-only (b59); nothing of the player's written; b68 PET RECALL ONLY (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious"): padtab 39 then 36 = B: pet recall off, 37 = on with Home free, 0 = on with Home busy (only the fight's give-back B recalls; never the pet's attack any more) - WC.padMap.petRecall(on, bfree), PadMap m174; b67 SMART PET (the user, 2026-11-17: "to be clear I think this should just be a smart pet feature that includes both of those settings in one"): padtab 39 then 36 = Smart pet off, 37 = on with Home free (B's pet follow + the pet's attack), 0 = on with Home busy (the pet's attack only) - WC.padMap.smartPet(on, bfree), PadMap m172; b66 B: PET FOLLOW (the user, 2026-11-16: "I want a pet class specific option where pressing B in the out of combat home menu basically stops the pet attacking"): padtab 39 then 36 / 37 = the app's word off / on (WC.padMap.petFollowB, PadMap m165; no room, no controller); nothing else changed; b65 THE SHARED ROW (the 1.0.32 test build, code 1472; TapPad pad21, Spells s12: the Macros room's row "mac" is the guest of the Calendar room's row "cal"): padtab 39 then 35 = the Calendar's row back on its place (WC.pad.lease("cal"); out of combat, in a fight at its end; no room, no controller), asked by the Calendar room when it shows and finds its row missing; 39 then 34 stays the Macros room's ask; b64 THE 1.0.32 TEST BUILD MERGE (code 1472): feat/macro-room and feat/pet-spell-binding both tagged b63, both kept (A macro in the Bind box = b63, Pet spells = b63p, its review = b63a; the pet branch's Spells s10 / PadMap m163 are s10p / m163p in its notes); b63 A MACRO IN THE BIND BOX (the Macros room, Spells s10; the user, 2026-11-13: "Lets scrap the smart ranged attack and start building a macro room. ... Use the room slot for macros."; the picks D3 "X puts it on a button" and D5 "the game's own action bar only when the player picks that slot in the Bind box, B undoes it"); b63 REVIEW (same branch, same tag; the user's "start building a macro room"): the box's macro is the room's own INDEX while it holds the name (two macros may share one), and a press whose name finds another macro first is refused "taken" (the bar's read back, a stick and the fight layer go by name);WC.spellsBindMacro(name, host) opens THIS box for one of the player's macros, HOSTED by the Macros room exactly as Bags hosts a bag item (b59: the host keeps the controller and hands every press on, WC.spellsBindHosted); the same tabs (Normal | In combat; no Cast bar tab: spells only), the same keep / undo, the same refusals and "missing" when no macro has that name now; Normal = the game's own PickupMacro + PlaceAction on the slot the press names, read back (UNDO.macPlace), L3 / R3 = WC.padMap.putMacro (PadMap m163: the stick's own button, the macro's text by name), In combat = WC.padMap.putFight(..., "macro", name, form); pressing the button the macro is on already CLEARS it (issue #213's rule); spellsctl carries bitem { id = the macro's index, n, i, mac = true } and via "macros"; padtab 39 then 34 = the Macros room's lazy pad row (WC.macroRoom.ensure: no room, no controller); b63a (review of feat/pet-spell-binding, #234, the user: "build it"): the Bind box's IN COMBAT tab checks a pet spell is still at its place in the pet's book before the put, as Normal and L3 / R3 do - another pet or demon out since the box opened answers "unknown" and never puts that pet's spell on the button; b63p PET SPELLS (#234, the user: "build it"): the Spellbook room gets the game's own PET TAB (SpellBookPetCategoryMixin: shown while HasPetSpells() and PetHasSpellbook(), bank Pet; a hunter's pet and a warlock's demon alike), k = Spells' SPELLS_PET_LINE (101), after the Professions tab, its entries the feed's own reading (WC.spellsPetBook): the D-pad reaches it, A binds its SPELLS (never a passive, never a command: Attack / Follow / Stay have their homes); the same Bind box: Normal = the game's own way (its gamepad edit frame's BindSpellBookItem: C_SpellBook.PickupSpellBookItem(slot, Pet) + PlaceAction), In combat / L3 / R3 = PadMap's puts with the pet slot as it travels (5000 + k), Cast bar = the spell's id (ActionBar casts it by name); the spell's two taps (its `pv`) open the box by touch; B's undo puts a pet spell back from the pet's book; the Controller room's chooser lists the pet's spells at the end of its Spells tab (spellsBindableList, `pet`); b62 THE 1.0.32 TEST BUILD MERGE (code 1471): fix/pause-radial-dup and chore/remove-smart-range both tagged b61, both kept (Pause menu over game windows = b61, Smart Range gone = b61b); b61 (the user's pick, 2026-11-13: "Make it a setting toggle defaulted to our wheel"): padtab 39 then 32 / 33 = the app's "Pause menu: over game windows" Our wheel / Game's wheel (PadMap m161 WC.padMap.startOver; no room, no controller); b61b SMART RANGE IS GONE (the user, 2026-11-13: "Lets scrap the smart ranged attack"): b52's Smart Range refusal words on the Bind box's In combat put are gone, and padtab 39's codes 0-4 (PadTabCtl touchSr) are no longer routed - those numbers stay unused (after the pick they are spent like any other tap); 39 stays the one-shot pick for the radial ops (5-18) and the cast bar (19-31); b60 THE CONTROLLER ROOM'S CAST BAR TAB (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can assign anything from the 5 tabs"): padtab 39 then 29 opens the room's Cast bar tab (the room open), 30 / 31 = the app's Tap-to-cast bar setting on / off (the tab shown or not; any time, no room needed: PadTabCtl p53); b59 b59 AN ITEM IN THE BIND BOX (the user, 2026-11-13: "when doing bind to a button from bags it should open the normal spell binding menu"): WC.spellsBindItem(itemID, host) opens THIS box for a bag item, HOSTED by the room that holds the controller (Bags keeps its capture and hands every press on: WC.spellsBindHosted.press; the extra keys Select / L3 / R3 are asked under the host's name, host.extra); same tabs (Normal | In combat; no Cast bar tab: spells only), same keep / undo, same refusals; Normal = the game's own PickupItem + PlaceAction on the slot the press names (forms / stances as for a spell), L3 / R3 = WC.padMap.putItem (PadMap m157's stick entry, "/use item:<id>"), In combat = WC.padMap.putFight(..., "item", id, form); pressing the button the item is already on CLEARS it (issue #213's rule, the answer's clr = true), keep / undo as for a bind; the box ending (kept, cancelled, its answer closed) hands back to the host (host.done) and the room is where it was; spellsctl carries bitem { id, n, i } and via "bags"; b58 THE 1.0.30 TEST BUILD MERGE (code 1463): feat/castbar-8 and feat/sticks-bind-any both tagged b57, both kept (cast bar = b57, sticks = b57b); b57 EIGHT CAST BAR SLOTS (the user, 2026-11-13: "only see 6 slots instead of 8 when using both, I think that you misunderstood and kept 6 total slots on both side even with the slide for more."; the pick: "8 total, 4 per side"; ActionBar cb6): padtab 39 then 27-28 = slot 7-8 (20-25 stay slot 1-6, 26 the box's tab: no code moved), the Bind box's Cast bar tab walks all 8 with the D-pad left / right; b57b L3 / R3 IN THE BIND BOX (the user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells and stuff to these, so any of those 5 controller tabs should be able to bind here"): while the box is up the capture also hands us L3 / R3 (its extra keys); on the Normal tab L3 / R3 (bare or ZL) take the spell (PadMap m157: the stick's own button, WC.padMap.putSpell on position 9 / 10), the answer's pad names the stick (p = 9 / 10, no bar slot), B's undo puts back what the stick held (stickSaved / stickRestore); ZR / ZL + ZR + a stick: "layer", the box waits; the In combat tab: "stick-normal" (the sticks are no fight layer), the box waits; b56b (review): the Cast bar tab hands the bar the book item's action id (`a`, as the spell's two taps do), not its spell id; b56 THE BIND BOX'S CAST BAR TAB (the user, 2026-11-13: "to assign to the bar, in the bind menu, where there is the L and R tabs, we will add a third tab if this setting is turned on, showing the 6 slots on that bar"; ActionBar cb3): padtab 39 then 26 = the box's third tab (ctl.bind.cb: the D-pad left / right walks the 6 slots, A puts the spell there, B backs out, no button is bound meanwhile); 39 then 20-25 = slot 1-6 (WC.castBarPick(slot)): with the box waiting, its spell goes there at once and the box closes; bf-on / bf-off leave the tab; the box's `bcb` = the slot the cursor is on; b55 THE LAZY CAST BAR ROW (1.0.30 code 1454, ActionBar cb2): padtab 39 then 19 = the cast bar's pick (WC.castBarPick), so the Spellbook's "Cast bar" works before the castbar row exists; b54 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/multi-radial-v2's b53b next to b53, both kept; b53b SEVERAL SPELL RADIALS back (feat/multi-radial-v2; b49 of 1.0.18): the radial ops ride Smart Range's pick: padtab 39 then code 5-18 = radial op 0-13 (PadTabCtl p49 touchRadial; 38 is rank up now, so b49's prefix 38 is gone); b52 SMART RANGE (the user, 2026-11-12: "when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): padtab column 39 is the one-shot Smart Range pick (PadTabCtl p46 srPick, fresh 2 s) and the padtab column right after it is its code (0 the box, 1 Melee, 2 Range, 3 the box on, 4 off), in the room or the restore's quiet enter; b51 RANK UP (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): padtab column 38 is the rank-up pick (PadMap m143 WC.rankUpPick), the spell's two taps after it upgrade that spell's lower copies (WC.rankUpSpell); a Bind that places a rank below the top remembers it as picked on purpose (WC.rankPicked: never upgraded); b50 b50: THE BARE D-PAD IS THE DS WoW TOOLBAR'S IN THE BIND BOX TOO (issues #18 / #20, 1.0.15: "Trying to bind an attack, doesnt show up on bottom screen and or the button display for attacks on the buton layout"; a second player on #20: "When I disabled the DS shortcuts (dpad) it allowed me to bind abilities to the Dpad. But only there. Any modifier key binding doesn't work."; #31, 1.0.16: "i cant bind new spells to anything"): with the toolbar on (PadMap dpadWant), a bare D-pad press placed the spell on the plain D-pad slot the router's toolbar keys cover, so it never cast and Home drew the toolbar there; now it answers "dpad bar" (nothing placed, the box keeps waiting) as the Controller room does (PadTabCtl p34 toolbarHas); the In combat tab's bare D-pad still takes a fight spell (p36); b49 (review): the default is the active form only while the game SHOWS its stance bar (WC.padMap.stanceShown); a form with no bar (Ghost Wolf, Travel Form, an aura) keeps the caster path; b49: A STANCE-COVERED BUTTON BINDS TO THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): a Warrior in Battle Stance bound Charge on ZR + B page 1, the game lays the stance bar over RT there, the box's form defaulted to the caster and the plain RT slot (199) took it while the game, the router and Home read the stance bar's; now the box's form is "not chosen" (nil) until the player picks one, and then the active form's bar is the default (bform reports it, so the app's form row lights it); 0 = the caster picked on purpose (the old path); the ack's probe.slotSrc says where the slot came from (stance / form / game / button / formula); b48: fly-out groups not listed, their members are (Aspect of the Monkey ...); b47: padtab 26-37, the Controller room's Party mode tab by touch (PARTY_BUILD.md 2.3); b46: a spell picked for Smart buffs (PadMap m62) goes there; b45: a finger picks the Bind box's form (a lone "vo<k>" while the box waits); b53 THE TAP-TO-CAST BAR (GitHub #43; ActionBar cb1): the castbar row's pick (cell 12, fresh 2 s) just before a spell's two taps puts that spell on the character's cast bar or takes it off (WC.castBarSpell), first of every pick, in a fight too (ActionBar queues it); b52 SMART RANGE (the user, 2026-11-12: "when enabled I want two selectable buttons, one for melee and one for range, and after selecting that button then the bind and move (if applicable) appear ... this should be per button/ button modifier combo"): padtab column 39 is the one-shot Smart Range pick (PadTabCtl p46 srPick, fresh 2 s) and the padtab column right after it is its code (0 the box, 1 Melee, 2 Range, 3 the box on, 4 off), in the room or the restore's quiet enter; b51 RANK UP (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): padtab column 38 is the rank-up pick (PadMap m143 WC.rankUpPick), the spell's two taps after it upgrade that spell's lower copies (WC.rankUpSpell); a Bind that places a rank below the top remembers it as picked on purpose (WC.rankPicked: never upgraded); b50 b50: THE BARE D-PAD IS THE DS WoW TOOLBAR'S IN THE BIND BOX TOO (issues #18 / #20, 1.0.15: "Trying to bind an attack, doesnt show up on bottom screen and or the button display for attacks on the buton layout"; a second player on #20: "When I disabled the DS shortcuts (dpad) it allowed me to bind abilities to the Dpad. But only there. Any modifier key binding doesn't work."; #31, 1.0.16: "i cant bind new spells to anything"): with the toolbar on (PadMap dpadWant), a bare D-pad press placed the spell on the plain D-pad slot the router's toolbar keys cover, so it never cast and Home drew the toolbar there; now it answers "dpad bar" (nothing placed, the box keeps waiting) as the Controller room does (PadTabCtl p34 toolbarHas); the In combat tab's bare D-pad still takes a fight spell (p36); b49 (review): the default is the active form only while the game SHOWS its stance bar (WC.padMap.stanceShown); a form with no bar (Ghost Wolf, Travel Form, an aura) keeps the caster path; b49: A STANCE-COVERED BUTTON BINDS TO THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): a Warrior in Battle Stance bound Charge on ZR + B page 1, the game lays the stance bar over RT there, the box's form defaulted to the caster and the plain RT slot (199) took it while the game, the router and Home read the stance bar's; now the box's form is "not chosen" (nil) until the player picks one, and then the active form's bar is the default (bform reports it, so the app's form row lights it); 0 = the caster picked on purpose (the old path); the ack's probe.slotSrc says where the slot came from (stance / form / game / button / formula); b48: fly-out groups not listed, their members are (Aspect of the Monkey ...); b47: padtab 26-37, the Controller room's Party mode tab by touch (PARTY_BUILD.md 2.3); b46: a spell picked for Smart buffs (PadMap m62) goes there; b45: a finger picks the Bind box's form (a lone "vo<k>" while the box waits)
--   b101 THE BIND'S PLACEMENTS THROUGH THE GATE (fix/1047-freeze: WC.slotPlace / WC.slotPickup, never in a fight) (older notes as above)
local COLS, ROWS = 2, 5         -- arrangement B: the left page holds two columns of five
local PER_PAGE = COLS * ROWS

-- b23 THE PAGES of a tab: PER_PAGE entries each; in the General tab the PROFESSIONS start on a page of their own (the user 2026-10-07: "I have no way to bind profession skills. they should appear in a section of the general tab of the spell book";
-- `sect` = how many entries come before them). The app's SpellbookView pages alike.
local function pagesOf(cur)
    local n, s = #cur.list, cur.sect
    if not s or s <= 0 or s >= n then return math.max(1, math.ceil(n / PER_PAGE)) end
    return math.ceil(s / PER_PAGE) + math.ceil((n - s) / PER_PAGE)
end
-- a page's first entry (0-based in the list) and how many entries it holds
local function pageSpan(cur, page)
    local n, s = #cur.list, cur.sect
    if not s or s <= 0 or s >= n then
        local f = (page - 1) * PER_PAGE
        return f, math.max(0, math.min(PER_PAGE, n - f))
    end
    local g = math.ceil(s / PER_PAGE)
    if page <= g then
        local f = (page - 1) * PER_PAGE
        return f, math.max(0, math.min(PER_PAGE, s - f))
    end
    local f = s + (page - g - 1) * PER_PAGE
    return f, math.max(0, math.min(PER_PAGE, n - f))
end
local function entryAt(cur, page, idx)
    local f, c = pageSpan(cur, page)
    if idx >= 1 and idx <= c then return cur.list[f + idx] end
end
-- a list index (1-based) -> its page and its place on that page
local function placeOf(cur, li)
    local s = cur.sect
    if not s or s <= 0 or s >= #cur.list or li <= s then return math.floor((li - 1) / PER_PAGE) + 1, (li - 1) % PER_PAGE + 1 end
    local j = li - s - 1
    return math.ceil(s / PER_PAGE) + math.floor(j / PER_PAGE) + 1, j % PER_PAGE + 1
end
local NS = "spell"              -- the pad row's namespace (pad owner's YES, AGENT_LOG "Pad owner -> spells")
local GUEST = "spells"          -- our name at the shared capture
local BOOK_BANK = 0             -- Enum.SpellBookSpellBank.Player (only the player's book is bound in the first build)

-- the eight, by the position the game's diagram gives them (actionbindingutil.lua): D-pad left / up / right / down = 1..4, then the face
-- buttons left / top / right / bottom = 5..8. PAD1 = the bottom face button (A on an Xbox pad), PAD2 right, PAD3 left, PAD4 top.
local POS = { PADDLEFT = 1, PADDUP = 2, PADDRIGHT = 3, PADDDOWN = 4, PAD3 = 5, PAD4 = 6, PAD2 = 7, PAD1 = 8 }
-- b57 (PadMap m157): L3 / R3 in the Bind box, positions 9 / 10 (the Controller tab's numbers); hash fields: no new main-chunk local
POS.PADLSTICK, POS.PADRSTICK = 9, 10
local FIRST_RESERVED = 5        -- the base set's four face buttons: Interact, Inspect, Back, Jump (no storage)

local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
local function TN(fn) local v = S(fn); if type(v) == "number" then return v end end
local function TB(fn) local v = S(fn); if type(v) == "boolean" then return v end end
local function TS(fn) local v = S(fn); if type(v) == "string" and real(v) then return v end end

local function capture()
    local c = WC.capture
    if type(c) == "table" and (c.version or 0) >= 1 and type(c.take) == "function" and type(c.release) == "function" then return c end
end

-- ---------------------------------------------------------------- the book as the room shows it
-- The same tabs and the same filter as the app's SpellsModel (the game's ShouldDisplaySpellBookItem with the controller UI on): the
-- lines that are not hidden, in order; passives out when the player hides them; lower ranks out unless all ranks are shown; loose
-- flyout members out. b63: the Pet tab is visited and bound too (its spells; see tabs()).
local function cvar(name)
    if type(GetCVarBool) == "function" then return TB(function() return GetCVarBool(name) end) end
end

-- a spell that can go on a button: known (not a future spell), not passive, a spell (not a flyout)
local T_SPELL, T_FLYOUT = 1, 4
do
    local ok, kinds = CALL(function() return Enum.SpellBookItemType end)
    if ok and type(kinds) == "table" then
        T_SPELL = SN(function() return kinds.Spell end) or T_SPELL
        T_FLYOUT = SN(function() return kinds.Flyout end) or T_FLYOUT
    end
end

-- b23 the rank number in a sub-name ("Rank 3"), nil without one
local function rankNo(s) return type(s) == "string" and tonumber(s:match("(%d+)")) or nil end

-- b23 every entry of a RANK FAMILY (the line's known spells of one name, the lower ranks too, shown or not) carries `ranks`, highest first;
-- the room's rank picker (the user 2026-10-07, picked "B: a rank picker on each spell" over the game's Show All Spell Ranks) steps through it. The
-- PROFESSIONS close the General tab (line 1) with `sect` = the entries before them, each with `prof` (Spells.lua s3 reads the same slots).
local tabs
do -- fb1: the reader and its cache in one block (Book's main chunk adds no local: the test_fsg_menu A3 count)
    local TABS = { gen = 0, MAX_S = 5 }
    local function tabsRead()
    local out = {}
    local inLines = {}
    local n = TN(function() return C_SpellBook.GetNumSpellBookSkillLines() end) or 0
    local hidePas, allRanks = cvar("spellBookHidePassives"), cvar("ShowAllSpellRanks")
    for k = 1, math.min(n, 24) do
        local ok, li = CALL(function() return C_SpellBook.GetSpellBookSkillLineInfo(k) end)
        if ok and type(li) == "table" and not TB(function() return li.shouldHide end) then
            local o = TN(function() return li.itemIndexOffset end)
            local c = TN(function() return li.numSpellBookItems end)
            local list, fam = {}, {}
            if o and c then
                for slot = o + 1, o + c do
                    inLines[slot] = true
                    local oki, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(slot, BOOK_BANK) end)
                    if oki and type(info) == "table" then
                        local pas = TB(function() return info.isPassive end)
                        local low = TB(function() return C_SpellBook.IsSpellBookItemLowRank(slot, BOOK_BANK) end)
                        local fm = TB(function() return C_SpellBook.IsSpellBookItemLooseFlyoutMember(slot, BOOK_BANK) end)
                        local e = { slot = slot, id = TN(function() return info.spellID end), a = TN(function() return info.actionID end),
                                    t = TN(function() return info.itemType end), pas = pas }
                        -- b48 (the user, 2026-11-04: "my spell book ... just says Aspect and I cant bind the skill"; picked "List each
                        -- spell"): a FLYOUT group is not listed, its loose members are (each its own bindable spell); the app's
                        -- SpellsModel.visible says the same
                        if not (hidePas and pas) and not (not allRanks and low) and e.t ~= T_FLYOUT then list[#list + 1] = e end
                        local name = TS(function() return info.name end)
                        if name and e.t == T_SPELL and not pas then
                            local sub = TS(function() return info.subName end)
                            if (not sub or sub == "") and e.id then sub = TS(function() return C_Spell.GetSpellSubtext(e.id) end) end
                            e.rn = rankNo(sub)
                            fam[name] = fam[name] or {}
                            table.insert(fam[name], e)
                        end
                    end
                end
            end
            for _, f in pairs(fam) do
                if #f > 1 then
                    table.sort(f, function(x, y)
                        if (x.rn or 0) ~= (y.rn or 0) then return (x.rn or 0) > (y.rn or 0) end
                        return x.slot > y.slot
                    end)
                    for _, m in ipairs(f) do m.ranks = f end
                end
            end
            out[#out + 1] = { k = k, list = list }
        end
    end
    -- b28 the PROFESSIONS, A TAB OF THEIR OWN after the class's lines (the user 2026-10-07: "instead of putting professions on a second page of general, give those buttons their own tab"): k = Spells.lua's PROF_LINE
    if type(WC.spellsProfessions) == "function" then
        local gen = { k = WC.SPELLS_PROF_LINE or 100, list = {} }
        local okp, profs = pcall(WC.spellsProfessions)
        for _, p in ipairs(okp and type(profs) == "table" and profs or {}) do
            for slot = p.o + 1, p.o + p.c do
                if not inLines[slot] then
                    inLines[slot] = true
                    local oki, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(slot, BOOK_BANK) end)
                    if oki and type(info) == "table" then
                        local pas = TB(function() return info.isPassive end)
                        local fm = TB(function() return C_SpellBook.IsSpellBookItemLooseFlyoutMember(slot, BOOK_BANK) end)
                        if not (hidePas and pas) and not fm then
                            gen.list[#gen.list + 1] = { slot = slot, id = TN(function() return info.spellID end),
                                                        a = TN(function() return info.actionID end),
                                                        t = TN(function() return info.itemType end), pas = pas, prof = p.n or "Professions" }
                        end
                    end
                end
            end
        end
        if #gen.list > 0 then out[#out + 1] = gen end
    end
    -- b63 THE PET TAB (#234, the user: "build it"): the game's own (SpellBookPetCategoryMixin:IsAvailable = HasPetSpells() and
    -- PetHasSpellbook()), last, k = Spells.lua's PET_LINE; the player's two settings filter it as they filter every tab. Each entry is
    -- Spells.lua's own reading (WC.spellsPetBook: `vs` its slot as it travels, `bind` a spell, `cmd` a command), so the feed's `pv`
    -- numbers, the room and the controller agree. A tab with every entry filtered out stays (the app draws it while the book is there)
    if type(WC.spellsPetBook) == "function" then
        local okb, plist, _, hasBook = pcall(WC.spellsPetBook)
        if okb and type(plist) == "table" and #plist > 0 and hasBook == true then
            local pt = { k = WC.SPELLS_PET_LINE or 101, list = {}, pet = true }
            for _, e in ipairs(plist) do
                if not (hidePas and e.pas) and not (not allRanks and e.low) then pt.list[#pt.list + 1] = e end
            end
            out[#out + 1] = pt
        end
    end
    return out
end

-- fb1 (fix/addon-frame-budget): the book's tabs KEPT (every caller only reads them): read again after the book or its filters changed
-- (SPELLS_CHANGED and the other events below bump TABS.gen), and at most TABS.MAX_S old whatever happens. Smart Y's book check, the
-- Controller tab's chooser and the Spellbook room's every press used to walk the whole book each time.
    tabs = function()
    local now = GetTime()
    if TABS.v and TABS.vgen == TABS.gen and (now - TABS.at) < TABS.MAX_S then return TABS.v end
    TABS.v, TABS.vgen, TABS.at = tabsRead(), TABS.gen, now
    return TABS.v
end
do
    local tf = CreateFrame("Frame")
    for _, e in ipairs({ "SPELLS_CHANGED", "LEARNED_SPELL_IN_TAB", "LEARNED_SPELL_IN_SKILL_LINE", "PLAYER_LEVEL_UP", "CVAR_UPDATE",
                         "UNIT_PET", "PET_BAR_UPDATE", "SKILL_LINES_CHANGED", "SPELL_TEXT_UPDATE", "PLAYER_ENTERING_WORLD",
                         "PLAYER_TALENT_UPDATE", "UPDATE_SHAPESHIFT_FORMS", "TRADE_SKILL_LIST_UPDATE" }) do
        pcall(tf.RegisterEvent, tf, e)
    end
    tf:SetScript("OnEvent", function() TABS.gen = TABS.gen + 1 end)
end
end

-- b63: a pet's SPELL too (Spells' `bind`: not a passive, not a command, a spell id); a player's flyout / future spell / passive never
local function bindable(e) return e and ((e.pet and e.bind == true) or (not e.pet and e.t == T_SPELL and not e.pas)) end

-- ---------------------------------------------------------------- state and reports

-- `pg`: which page of the Spells room the controller drives, "book" (this file) or "talents" (TalentsCtl.lua gets the presses first)
-- or (b104) "legacy" (the Legacy room: TalentsCtl.lua's Legacy block, WC.legacyCtl, gets them first)
-- `ctrlTab`: the book's CONTROLLER TAB is lit (the tab after the last skill line; PadTabCtl.lua gets its presses first)
local ctl = { on = false, via = nil, tab = 1, page = 1, idx = 1, onTabs = false, mode = "book", bind = nil, note = nil, pg = "book",
              ctrlTab = false, croom = false, tog = 1 }
-- b17 THE CONTROLLER ROOM's three toggles, in order (the user 2026-10-05: "DS WoW toolbar on/off", "Combat controls on/off", "Start attack
-- on cast"); in that room the tab row is this row
local TOGS = { "dpad", "cc", "sa" }
-- b20 (the user 2026-10-06: the radial's way, Hold / Tap, under the toolbar while it is on): "rmode" right after "dpad" while the toolbar is
-- on -- an APP setting (Home's HomeSettings.radialTap), so A on it only counts (tn) and the app flips it; the same order as ControllerView
local function togList()
    local pm = WC.padMap
    local ok, st = false, nil
    if type(pm) == "table" and type(pm.dpadState) == "function" then ok, st = pcall(pm.dpadState) end
    if ok and type(st) == "table" and st.want == true then return { "dpad", "rmode", "cc", "sa" } end
    return TOGS
end
local toggle                    -- b17: below (A on a toggle)
local SELECT = "PADBACK"        -- capture v4: the Select button, the Bind box's way back (see extraFor)
local extraOn = false           -- the capture delivers Select to us now

-- a box of the Talents page is open (Apply / Undo): B cancels it, so B does not lead Home
local function talentsBox()
    if ctl.pg == "legacy" then return type(WC.legacyCtl) == "table" and WC.legacyCtl.boxOpen() == true end     -- b104: the Legacy page's
    return ctl.pg == "talents" and type(WC.talentsCtl) == "table" and WC.talentsCtl.boxOpen() == true
end
-- the Controller tab's chooser or a box of it is open: B goes back inside the tab
local function padTabBox()
    return ctl.pg == "book" and ctl.ctrlTab and not ctl.onTabs and type(WC.padTabCtl) == "table" and WC.padTabCtl.boxOpen() == true
end
local function roomBox() return talentsBox() or padTabBox() end

-- b23 the RANK on show for entry [e] (ctl.rkSlot, the picker's choice, when it is one of e's family), and its place in the family
local function picked(e)
    if not (e and e.ranks) then return e, nil end
    local own = 1
    for i, m in ipairs(e.ranks) do
        if m.slot == ctl.rkSlot then return m, i end
        if m == e then own = i end
    end
    return e, own
end

-- WHERE THE NEXT B LEADS (capture version 3, interact's bnext): "back" while the Bind box or its answer shows (B cancels or closes it),
-- "home" in the book (B leaves, and the app goes Home). The app shows B on the Home button for "home" (user, 2026-09-29 09:23). The
-- capture starts every fresh take at "home"; this tells it only the changes. Versions 1 and 2 have no bnext: nothing is told.
local toldB = nil
local function tellB()
    if not ctl.on then toldB = nil return end           -- b59: a hosted box tells nothing (the host's own B rules)
    local cap = capture()
    if not cap or (cap.version or 0) < 3 or type(cap.bnext) ~= "function" then return end
    -- opened from a TRAINER (the user 2026-09-30: "Y opens the Spellbook room; B comes back"): the last B leads back to it, not Home
    local top = ctl.via == "trainer" and "back" or "home"
    local want = (ctl.mode == "book" and not roomBox()) and top or "back"
    if toldB == want then return end
    local ok, got = pcall(cap.bnext, GUEST, want)
    if ok and got then toldB = want end
end

-- b49 (issue #179): the form the player is in now (its spell id) WHILE the game lays its stance bar over a set (PadMap's stanceShown:
-- in a form, its bonus bar up, the game's first slot named); nil = the caster, no form, or a form with no bar (Ghost Wolf, Travel Form,
-- a Paladin's aura: the set stays the plain one)
local function activeFormId()
    local pm = WC.padMap
    if type(pm) ~= "table" or type(pm.stanceShown) ~= "function" then return nil end
    local ok, sid = pcall(pm.stanceShown)
    if ok and type(sid) == "number" and sid > 0 then return sid end
end
-- b49: the Bind box's form as the box shows it: the player's pick (0 = the caster), else - Normal only, while the game lays a stance bar
-- over a set - the active form (its bar is what that set shows and presses); nil = the caster's
local function bindFormNow()
    if ctl.bindForm ~= nil then return ctl.bindForm end
    if not ctl.bind or ctl.bind.fight then return nil end
    local pm = WC.padMap
    if type(pm) ~= "table" or type(pm.stance) ~= "function" then return nil end
    local okS, st = pcall(pm.stance)
    if not (okS and st) then return nil end
    return activeFormId()
end

local function report(note)
    tellB()
    ctl.note = note or ctl.note
    local T = tabs()
    if ctl.tab > #T then ctl.tab = math.max(1, #T) end
    local cur = T[ctl.tab]
    local e = cur and entryAt(cur, ctl.page, ctl.idx)
    local p, ri = picked(e)
    local bi = ctl.boxItem
    WC.send(WC.encode({ type = "spellsctl", v = BV, ctl = {
        on = ctl.on or (ctl.host ~= nil), via = ctl.host and ctl.host.name or ctl.via,   -- b59: a hosted box (an item from Bags)
        bitem = bi and (ctl.mode == "bind" or ctl.mode == "confirm" or ctl.mode == "result") and { id = bi.id, n = bi.n, i = bi.i, mac = bi.mac } or nil, line = cur and cur.k or nil, page = ctl.page, idx = ctl.idx, tabs = ctl.onTabs or nil,
        pages = cur and pagesOf(cur) or 1,
        rk = ri, rks = e and e.ranks and #e.ranks or nil,
        sel = p and (p.id or p.a) or nil, mode = ctl.mode, bind = ctl.bind and ctl.bind.id or nil, pg = ctl.pg, ctrl = ctl.ctrlTab or nil,
        bf = ctl.bind and ctl.bind.fight or nil,                    -- b37: the Bind box puts it on the In combat layout
        bcb = ctl.bind and ctl.bind.cb and (not ctl.bind.mac or type(WC.castBarMacro) == "function") and (ctl.bind.cbSlot or 1) or nil,   -- b69: a macro's box too   -- b56: the box's Cast bar tab, its cursor's slot (b57: 1-8); b70: an item's too
        bcf = ctl.bind and ctl.bind.cb and ctl.bind.cbf and 1 or nil,     -- b70: the In combat + Tap to cast tab (the bar's in-combat layer)
        bpm = ctl.bind and ctl.bind.party and not ctl.bind.cb and 1 or nil,  -- b71: the Party mode situation, its controller
        bcp = ctl.bind and ctl.bind.cb and ctl.bind.cbp and 1 or nil,     -- b71: the Party mode situation, its bar (the bar's party layer)
        cbon = ctl.cbon,                                                  -- b70: A on a Tap to cast tab with the bar Off (the app turns it on)
        bsel = ctl.bsel or 0,                                             -- b89: Select in the Bind box, counted (the app: controller <-> bar)
        bform = (function() local f = bindFormNow(); return (f and f ~= 0) and f or nil end)(),   -- b43 / b49: the chosen (or default) form
        bk = extraOn and "select" or nil, croom = ctl.croom or nil,
        tn = ctl.croom and (ctl.tn or 0) or nil, pn = ctl.croom and (ctl.pn or 0) or nil, note = ctl.note } }))
    WC.push()
end

-- capture contract v8 (Interact i74, the user 2026-10-01: a room keeps the controller through a fight and flashes red): every refusal of
-- the Spells rooms BECAUSE OF THE FIGHT tells the capture, which pulses Home's red flash once. Harmless out of a fight or when another
-- room holds ("no fight" / "not the holder"). One name for the Spellbook, Talents and the Controller tab: our guest name.
WC.spellsRefusedCombat = function()
    -- b59: a hosted box's refusal is the HOST's (it holds the controller: the capture flashes for its holder only)
    local who = (ctl.host and ctl.host.name) or GUEST
    if type(WC.capture) == "table" and type(WC.capture.refused) == "function" then pcall(WC.capture.refused, who) end
end

local function ack(ok, id, why, pad, probe, clr)
    -- b59: `item` = the box is a bag item's (id = the item's id), `clr` = the press cleared the item from that button (issue #213's rule)
    local item = (ctl.bind and (ctl.bind.item or ctl.bind.mac)) and true or nil                -- b63: a macro's box too
    WC.send(WC.encode({ type = "spellsack", op = "bind", v = BV, id = id, ok = ok and true or false, why = why, pad = pad, probe = probe,
                        item = item, clr = clr and true or nil }))
    WC.push()
end

-- keep the glow on an entry that exists after the book changed (a spell learned, a filter changed)
local function clamp()
    local T = tabs()
    if #T == 0 then ctl.tab, ctl.page, ctl.idx = 1, 1, 1 return T end
    ctl.tab = math.min(math.max(ctl.tab, 1), #T)
    ctl.page = math.min(math.max(ctl.page, 1), pagesOf(T[ctl.tab]))
    local _, onPage = pageSpan(T[ctl.tab], ctl.page)
    ctl.idx = math.min(math.max(ctl.idx, 1), math.max(onPage, 1))
    return T
end

-- ---------------------------------------------------------------- navigation (the eight, D-pad on the press)

local function move(key)
    local T = clamp()
    local cur = T[ctl.tab]
    if not cur then return end
    if ctl.onTabs then
        if ctl.ctrlTab then
            if key == "PADDLEFT" then ctl.ctrlTab = false
            elseif key == "PADDDOWN" then
                ctl.onTabs = false
                if type(WC.padTabCtl) == "table" then pcall(WC.padTabCtl.enter) end
            end
            return
        end
        if key == "PADDLEFT" and ctl.tab > 1 then ctl.tab, ctl.page, ctl.idx = ctl.tab - 1, 1, 1
        elseif key == "PADDRIGHT" and ctl.tab < #T then ctl.tab, ctl.page, ctl.idx = ctl.tab + 1, 1, 1
        -- b19: no Controller tab after the last line any more -- the page is its own room (b17, proven on b48: the user "Both work")
        elseif key == "PADDDOWN" then ctl.onTabs = false end
        return
    end
    local _, onPage = pageSpan(cur, ctl.page)
    local i = ctl.idx - 1                               -- 0-based on the page, row by row
    local row, col = math.floor(i / COLS), i % COLS
    if key == "PADDUP" then
        if row == 0 then ctl.onTabs = true else ctl.idx = ctl.idx - COLS end
    elseif key == "PADDDOWN" then
        if i + COLS < onPage then ctl.idx = ctl.idx + COLS end
    elseif key == "PADDLEFT" then
        if col > 0 then ctl.idx = ctl.idx - 1
        elseif ctl.page > 1 then                        -- turn back: land on the same row's last column
            ctl.page = ctl.page - 1
            ctl.idx = row * COLS + COLS
        end
    elseif key == "PADDRIGHT" then
        if col < COLS - 1 and i + 1 < onPage then ctl.idx = ctl.idx + 1
        elseif ctl.page < pagesOf(cur) then             -- turn over: the next page's same row, first column
            ctl.page = ctl.page + 1
            local _, next = pageSpan(cur, ctl.page)
            ctl.idx = math.min(row * COLS + 1, next)
        end
    end
    clamp()
end

-- ---------------------------------------------------------------- Bind

-- which trigger set the press was made in: 1 none, 2 LT, 3 RT, 4 LT + RT (the Cast replica's order), and the bar the game has ACTIVE for
-- it. In a form or stance (a warrior's stances, a druid's forms, a rogue's stealth) the active bar can be the STANCE BAR (or the possess
-- bar), an override bar laid over one of the four with storage slots of its own (blizzard_gamepadactionbars/pageunit.lua, stancebar.lua):
-- the set is then the pageable bar it overrides.
local function activeFromGame()
    local pu = _G.GamepadMainActionBarFrame and _G.GamepadMainActionBarFrame.PageUnit
    if not pu then return nil end
    local oka, active = CALL(function() return pu:GetActiveBar() end)
    local okb, bars = CALL(function() return pu:GetPageableActionBarsInIndexOrder() end)
    if not (oka and okb and type(bars) == "table" and active) then return nil end
    for i, b in ipairs(bars) do if b == active then return i, active, false end end
    for i, b in ipairs(bars) do
        local ok, yes = CALL(function() return active:IsBarActivelyOverridingActionBar(b) end)
        if ok and yes == true then return i, active, true end
    end
end

-- the storage slot of the active bar's button at [pos], as the game's own bind reads it (actionbareditframe.lua AttemptBindDown:
-- GetActionButtonByIndex(i):GetID()); 0 = a button the game does not bind (Interact, Inspect, Back, Jump); nil = cannot tell
local function storageFromGame(active, pos)
    local ok, btn = CALL(function() return active:GetActionButtonByIndex(pos) end)
    if not ok or type(btn) ~= "table" then return nil end
    return TN(function() return btn:GetID() end)
end

local function gamePage()
    local pu = _G.GamepadMainActionBarFrame and _G.GamepadMainActionBarFrame.PageUnit
    local p = pu and TN(function() return pu:GetCurrentPage() end)
    return p or 1
end

-- b16, MEASURED 2026-10-05 21:23-21:24 (the user's bind test, WoW Forever): while a room holds the controller the game's own trigger layer
-- does NOT change -- every press read the base set (the active bar 1, Shift / both modifiers false), so ZL + X answered "reserved" and one
-- ZL + D-pad press was placed on the BASE D-pad. The controller's own state DOES see the triggers (the router reads it: ZR + A -> the RT
-- bar, 21:25:29), so the set comes from it: 1 none, 2 LT, 3 RT, 4 both; nil = cannot read it (then the game's reading, as before).
local function padIdx(name)
    local ok, v = pcall(function() return C_GamePad.ButtonBindingToIndex(name) end)
    v = ok and tonumber(v) or nil
    return (v and v >= 0) and math.floor(v) + 1 or nil
end
-- b18, MEASURED on b47 (2026-10-05 22:32-22:33, 10 bind presses): padSet() never answered from addon code -- GetGamePadState is the
-- SECURE snippets' helper (the router reads it there), not addon code's. The controller's own state for addon code is
-- C_GamePad.GetDeviceMappedState(<the active device>) (ControllerForever's readHeldLayer does the same; the buttons indexed as the
-- router's, ButtonBindingToIndex + 1). Both are tried; what answered rides the bind answer's probe (padSrc, dev, held).
local padLast = {}
local function padButtons()
    if type(GetGamePadState) == "function" then
        local ok, st = pcall(GetGamePadState)
        if ok and type(st) == "table" and type(st.buttons) == "table" then return st.buttons, "gps" end
    end
    local gp = C_GamePad
    if type(gp) ~= "table" or type(gp.GetDeviceMappedState) ~= "function" then return nil, "none" end
    local dev
    if type(gp.GetActiveDeviceID) == "function" then local ok, v = pcall(gp.GetActiveDeviceID); if ok and WC.isPlain(v) then dev = v end end
    if dev == nil and type(gp.GetCombinedDeviceID) == "function" then
        local ok, v = pcall(gp.GetCombinedDeviceID); if ok and WC.isPlain(v) then dev = v end
    end
    padLast.dev = dev
    if dev == nil then return nil, "nodev" end
    local ok, st = pcall(gp.GetDeviceMappedState, dev)
    if ok and type(st) == "table" and type(st.buttons) == "table" then return st.buttons, "mapped" end
    return nil, "nostate"
end
local function padSet()
    local bt, src = padButtons()
    padLast.src = src
    padLast.held = nil
    if not bt then return nil end
    local held = {}
    for i, v in pairs(bt) do if v == true and type(i) == "number" and #held < 8 then held[#held + 1] = i end end
    table.sort(held)
    padLast.held = held
    local li, ri = padIdx("PADLTRIGGER"), padIdx("PADRTRIGGER")
    padLast.li, padLast.ri = li, ri
    if not li or not ri then return nil end
    local lt, rt = bt[li] == true, bt[ri] == true
    if lt and rt then return 4 elseif lt then return 2 elseif rt then return 3 end
    return 1
end

local function padProbe()
    local p = { shift = TB(function() return IsShiftKeyDown() end), ctrl = TB(function() return IsControlKeyDown() end) }
    -- the game's own reading of the two modifiers that pick the bars (pageunit.lua ActionBarModKeyDownStateCheck)
    local GM = _G.GamepadMode
    if type(GM) == "table" then
        p.lmod = TB(function() return GM.IsLeftModifierDown() end)
        p.rmod = TB(function() return GM.IsRightModifierDown() end)
    end
    local ok, st = CALL(function() return C_GamePad.GetDeviceMappedState() end)
    if ok and type(st) == "table" and type(st.axes) == "table" then
        p.axes = {}
        for i, v in ipairs(st.axes) do
            if i > 8 then break end
            local n = SN(function() return v end)
            p.axes[i] = n and math.floor(n * 100 + 0.5) / 100 or false
        end
    end
    return p
end

-- the inverse of the feed's naming: page + set + position -> storage slot, the game's own formula (actionbindingutil.lua), with the
-- client's constants
local function storageFor(page, set, pos)
    local first = TN(function() return C_GamepadUI.GetFirstGamepadActionStorageSlotIndex() end)
    local K = Constants and Constants.GamepadActionBarConstants
    local perBar = K and SN(function() return K.NUM_SLOTS_PER_GAMEPAD_ACTION_BAR end)
    local perPage = K and SN(function() return K.NUM_PAGEABLE_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT_STANDARD_PAGE end)
    local reserved = K and SN(function() return K.NUM_RESERVED_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT end)
    if not (first and perBar and perPage and reserved) then return nil end
    local uid = (set - 1) * perBar + pos
    local slot = perPage * (page - 1) + first + (uid - 1) - reserved * (page - 1)
    if uid >= FIRST_RESERVED then slot = slot - reserved end
    return slot
end

-- the storage slot of (page, set, position) by the game's own formula (proven on the Thor 2026-09-30): the Controller tab (PadMap.lua) uses it too
WC.spellsStorageFor = storageFor

-- what is on the game's cursor, as one comparable string (internal only, never sent); nil = nothing on it
local function cursorKey()
    local ok, a, b, c, d = CALL(function() return GetCursorInfo() end)
    if not ok then return "?" end
    local kind = S(function() return a end)
    if kind == WC.ABSENT then return nil end
    return table.concat({ tostring(kind), tostring(S(function() return b end)),
                          tostring(S(function() return c end)), tostring(S(function() return d end)) }, "|")
end

-- b42 THE CONFIRMATION (the user on 1.0.9-test21: "When binding spells in the spell book there needs to be a confirmation, a confirm and it
-- closes, b removes it and let's you keep binding"): a bind that took leaves the box in mode "confirm"; A keeps it (the box closes to the
-- book), B puts back what the place held before (UNDO.put) and the box waits for a button again. UNDO.read is taken just before the place.
local UNDO = {}
-- a bar slot's content: { kind = "none" | "spell" | "item" | "macro" | "mount" | "other", id }
function UNDO.read(storage)
    local ok, kind, id, sub = CALL(function() return GetActionInfo(storage) end)
    if not ok or type(kind) ~= "string" or not WC.isPlain(kind) then return { kind = "none" } end
    id = (type(id) == "number" and WC.isPlain(id)) and id or nil
    -- b63: a pet spell on a bar reads "spell", id, "pet" (actionbareditframe.lua): B puts it back from the pet's book
    if kind == "spell" and sub == "pet" then return { kind = "spell", id = id, pet = true } end
    if kind == "spell" or kind == "item" then return { kind = kind, id = id } end
    if kind == "summonmount" then return { kind = "mount", id = id } end
    if kind == "macro" then
        -- by NAME (this client reports a macro's SPELL here, PadMap's readSlot)
        local name = TS(function() return GetActionText(storage) end)
        local mi = name and TN(function() return GetMacroIndexByName(name) end)
        return { kind = (mi and mi > 0) and "macro" or "other", id = mi }
    end
    return { kind = "other" }
end
-- put [was] back on [storage] (out of combat); true = the slot holds it again
function UNDO.put(u)
    if TB(function() return InCombatLockdown() end) then return false, "combat" end
    if u.hold then                                                      -- b89: a hold placed by a long press: the hold that was there, or none
        local pm = WC.padMap
        if type(pm) ~= "table" then return false, "failed" end
        local okp, ok
        if u.prev and type(pm.holdRestore) == "function" then okp, ok = pcall(pm.holdRestore, u.page, u.set, u.pos, u.tab, u.prev)
        elseif not u.prev and type(pm.clearHold) == "function" then okp, ok = pcall(pm.clearHold, u.page, u.set, u.pos, u.tab)
        else return false, "failed" end
        return okp and ok and true or false, (not (okp and ok)) and "failed" or nil
    end
    if u.stick then                                                     -- b57: L3 / R3: what the stick held, back (PadMap m157)
        local pm = WC.padMap
        if type(pm) ~= "table" or type(pm.stickRestore) ~= "function" then return false, "failed" end
        local okp, ok = pcall(pm.stickRestore, u.set, u.pos, u.was)
        return okp and ok and true or false, (not (okp and ok)) and "failed" or nil
    end
    if u.fight then
        -- the In combat tab: the fight spell that was there (by its book place), or none
        local pm = WC.padMap
        if type(pm) ~= "table" then return false, "failed" end
        local okp, ok
        if u.prevT then
            -- b59: a whole-button thing was there (an item, a command, a mount, a binding): back by PadMap's own fight-layer put
            if type(pm.putFight) ~= "function" then return false, "failed" end
            okp, ok = pcall(pm.putFight, u.page or 1, u.set or 1, u.pos, u.prevT, u.prevV, u.form)
        elseif u.prevFight then
            local bs = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(u.prevFight) or nil
            if not bs then return false, "failed" end
            if u.form then okp, ok = pcall(pm.putCombatForm, u.form, u.pos, bs, u.set)          -- b89: its set
            elseif u.face then okp, ok = pcall(pm.putCombatFace, u.pos, bs) else okp, ok = pcall(pm.putCombat, u.page, u.set, u.pos, bs) end
        else
            if u.form then okp, ok = pcall(pm.clearCombatForm, u.form, u.pos, u.set)
            elseif u.face then okp, ok = pcall(pm.clearCombatFace, u.pos) else okp, ok = pcall(pm.clearCombat, u.page, u.set, u.pos) end
        end
        return okp and ok and true or false, (not (okp and ok)) and "failed" or nil
    end
    local was, s = u.was, u.storage
    CALL(function() return ClearCursor() end)
    if was.kind == "none" then
        CALL(function() return (WC.slotPickup or PickupAction)(s) end)                     -- the spell comes off: the place is empty again
        CALL(function() return ClearCursor() end)
        return UNDO.read(s).kind == "none", nil
    end
    if was.kind == "spell" and was.id and was.pet then
        -- b63: a pet spell comes from the pet's book (its slot now; the pet no longer has it: nothing to put back)
        local vs = type(WC.spellsPetSlotOf) == "function" and WC.spellsPetSlotOf(was.id) or nil
        if not vs then return false, "failed" end
        UNDO.pickup({ slot = vs, pet = true })
    elseif was.kind == "spell" and was.id then CALL(function() return C_Spell.PickupSpell(was.id) end)
    elseif was.kind == "item" and was.id then CALL(function() if type(PickupItem) == "function" then return PickupItem(was.id) end return C_Item.PickupItem(was.id) end)
    elseif was.kind == "macro" and was.id then CALL(function() return PickupMacro(was.id) end)
    elseif was.kind == "mount" and was.id and type(WC.padMap) == "table" and type(WC.padMap.putMount) == "function" then
        local okp, ok = pcall(WC.padMap.putMount, u.page, u.set, u.pos, was.id)
        return okp and ok and true or false, nil
    else return false, "failed" end
    if cursorKey() == nil then return false, "failed" end
    CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
    CALL(function() return ClearCursor() end)
    local now = UNDO.read(s)
    return now.kind == was.kind, nil
end

-- b63 THE BOX'S BOOK PLACE (hash fields of UNDO: no new main-chunk local): the spell at the bind's place now (the player's book, or for a
-- pet spell the pet's: Spells.lua's WC.spellsPetAt reads the slot as it travels), and its pickup, the game's own (C_SpellBook, its bank)
function UNDO.idAt(b)
    if b.pet then
        local okp, id = pcall(WC.spellsPetAt, b.slot)
        return (okp and type(id) == "number") and id or nil
    end
    local ok, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(b.slot, BOOK_BANK) end)
    return ok and type(info) == "table" and (TN(function() return info.spellID end) or TN(function() return info.actionID end)) or nil
end
function UNDO.pickup(b)
    local slot, bank = b.slot, BOOK_BANK
    if b.pet and type(WC.spellsBankSlot) == "function" then slot, bank = WC.spellsBankSlot(b.slot) end
    CALL(function() return C_SpellBook.PickupSpellBookItem(slot, bank) end)
end

-- ---------------------------------------------------------------- b59: A BAG ITEM IN THE BIND BOX (hash fields of UNDO: no new main-chunk local)
-- what a fight-layer reference holds, for B's undo: (kind, value) for a whole-button thing (PadMap's putFight takes it back), or
-- (nil, nil, spell id) for a fight spell (its book slot at undo time, as before)
function UNDO.thing(r)
    if type(r) ~= "table" then return nil end
    local t = r.t
    if t == nil then return nil, nil, (type(r.id) == "number" and r.id or nil) end
    if t == "item" or t == "mount" then
        local id = type(r.id) == "number" and r.id or tonumber(type(r.key) == "string" and r.key:match("^[im]:(%d+)$") or "")
        if id then return t, id end
        return nil
    end
    if (t == "command" or t == "bind") and type(r.key) == "string" then return t, r.key end
    if t == "macro" then                                                 -- b63: a player's macro, by name (PadMap m163's key "mc:<name>")
        local n = (type(r.n) == "string" and r.n) or (type(r.key) == "string" and r.key:match("^mc:(.+)$"))
        if n then return "macro", n end
    end
end
-- L3 / R3 (bare or ZL): the item onto the stick (PadMap m157's stick entry, "/use item:<id>"), or OFF it when it is already there
function UNDO.itemStick(b, set, pos, probe)
    local pm = WC.padMap
    if type(pm.putItem) ~= "function" or type(pm.stickRestore) ~= "function" then ack(false, b.id, "failed", nil, probe) return "failed" end
    local okw, was = pcall(pm.stickSaved, set, pos)
    was = (okw and type(was) == "table") and was or {}
    local pad = { pg = gamePage(), b = set, p = pos }
    if type(was.e) == "table" and was.e.t == "item" and was.e.id == b.item then
        local okc, ok = pcall(pm.stickRestore, set, pos, {})              -- {} = nothing there: the stick's entry goes
        if okc and ok then
            ctl.undo = { stick = true, set = set, pos = pos, was = was, bind = b, clr = true }
            ack(true, b.id, nil, pad, probe, true) return nil
        end
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    local okp, ok, why = pcall(pm.putItem, gamePage(), set, pos, b.item)
    if okp and ok then
        ctl.undo = { stick = true, set = set, pos = pos, was = was, bind = b }
        ack(true, b.id, nil, pad, probe) return nil
    end
    why = okp and why or nil
    local w = (why == "combat" or why == "layer") and why or "failed"
    ack(false, b.id, w, nil, probe) return w
end
-- the In combat tab: the item becomes that button's FIGHT thing (PadMap m132 / m141 putFight: the overlay, a base X / Y / A's fight
-- action, a chosen form's own set), or comes OFF it when it is already there; what was there is B's undo
function UNDO.itemFight(b, set, pos, probe)
    local pm = WC.padMap
    if type(pm.putFight) ~= "function" then ack(false, b.id, "failed", nil, probe) return "failed" end
    if set == 1 and pos == 7 then ack(false, b.id, "reserved", nil, probe) return "reserved" end      -- B alone stays the game's Back
    local page = gamePage()
    local form = ctl.bindForm
    if not (form and form ~= 0) then form = nil end                     -- b89: a form's own on every set (PadMap m204)
    local face = form == nil and set == 1 and pos >= FIRST_RESERVED
    local prev
    if form then
        local okw, w = pcall(pm.formFight, form, pos, set)
        prev = okw and type(w) == "table" and w or nil
    else
        local okv, v = pcall(pm.slotAt, page, set, pos)
        prev = okv and type(v) == "table" and ((face and v.cf) or (not face and v.kind == "combat" and v.c)) or nil
    end
    local pt, pv, pf = UNDO.thing(prev)
    local u = { fight = true, form = form, face = face, page = page, set = set, pos = pos, prevT = pt, prevV = pv, prevFight = pf, bind = b }
    local pad = { pg = page, b = set, p = pos, fight = true, form = form }
    if pt == "item" and pv == b.item then
        local okc, ok
        if form then okc, ok = pcall(pm.clearCombatForm, form, pos, set)
        elseif face then okc, ok = pcall(pm.clearCombatFace, pos)
        else okc, ok = pcall(pm.clearCombat, page, set, pos) end
        if okc and ok then
            u.clr, u.prevT, u.prevV, u.prevFight = true, "item", b.item, nil         -- B's undo puts the item back
            ctl.undo = u; ack(true, b.id, nil, pad, probe, true) return nil
        end
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    local okp, ok, why = pcall(pm.putFight, page, set, pos, "item", b.item, form)
    if okp and ok then ctl.undo = u; ack(true, b.id, nil, pad, probe) return nil end
    why = okp and why or nil
    local w = (why == "combat" or why == "bind" or why == "dpad bar" or why == "reserved") and why or "failed"
    ack(false, b.id, w, nil, probe) return w
end
-- Normal: the game's own way onto the slot the press names (PadMap m33's putItem road: pick it up by its id, place, read the slot
-- back), or OFF it when the slot holds this item already; what was there is B's undo (UNDO.put picks an item up by its id too)
function UNDO.itemPlace(b, storage, page, set, pos, probe)
    local was = UNDO.read(storage)
    local pad = { s = storage, pg = page, b = set, p = pos }
    CALL(function() return ClearCursor() end)
    if was.kind == "item" and was.id == b.item then
        CALL(function() return (WC.slotPickup or PickupAction)(storage) end)
        CALL(function() return ClearCursor() end)
        if UNDO.read(storage).kind ~= "none" then ack(false, b.id, "failed", nil, probe) return "failed" end
        ctl.undo = { storage = storage, was = was, page = page, set = set, pos = pos, bind = b, clr = true }
        ack(true, b.id, nil, pad, probe, true) return nil
    end
    CALL(function() if type(PickupItem) == "function" then return PickupItem(b.item) end return C_Item.PickupItem(b.item) end)
    if cursorKey() == nil then
        CALL(function() return ClearCursor() end)
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    CALL(function() return (WC.slotPlace or PlaceAction)(storage) end)
    CALL(function() return ClearCursor() end)
    local now = UNDO.read(storage)
    if not (now.kind == "item" and now.id == b.item) then ack(false, b.id, "failed", nil, probe) return "failed" end
    ctl.undo = { storage = storage, was = was, page = page, set = set, pos = pos, bind = b }
    ack(true, b.id, nil, pad, probe)
    return nil
end

-- ---------------------------------------------------------------- b63: A MACRO IN THE BIND BOX (hash fields of UNDO: no new main-chunk local)
-- the macro's index NOW, by its name (a rename or a delete elsewhere: nil = "missing"). b63 review: the box's own index first while
-- it still holds that name; and the second answer is false when the name now finds ANOTHER macro first (two share it: the bar's read
-- back, a stick and the fight layer all go by name, so such a press is refused "taken")
function UNDO.macIndex(b)
    local function nameAt(i) local ok, n = CALL(function() return GetMacroInfo(i) end); return ok and type(n) == "string" and WC.isPlain(n) and n or nil end
    local first = TN(function() return GetMacroIndexByName(b.mac) end)
    first = (first and first > 0) and first or nil
    local i = (type(b.id) == "number" and nameAt(b.id) == b.mac) and b.id or first
    if i then return i, first == i end
end
-- b63 review: the press's check: the macro's index, or nil + the reason (answered here): "missing" (no macro of that name now),
-- "taken" (another macro of the same name comes first: our by-name buttons would hold the wrong one)
function UNDO.macCheck(b, probe)
    local mi, sole = UNDO.macIndex(b)
    if not mi then ack(false, b.id, "missing", nil, probe) return nil, "missing" end
    if not sole then ack(false, b.id, "taken", nil, probe) return nil, "taken" end
    return mi
end
-- L3 / R3 (bare or ZL): the macro onto the stick (PadMap m163: the stick's own button runs its text), or OFF it when it is there already
function UNDO.macStick(b, set, pos, probe)
    local pm = WC.padMap
    if type(pm.putMacro) ~= "function" or type(pm.stickRestore) ~= "function" then ack(false, b.id, "failed", nil, probe) return "failed" end
    local mi, why0 = UNDO.macCheck(b, probe)
    if not mi then return why0 end
    local okw, was = pcall(pm.stickSaved, set, pos)
    was = (okw and type(was) == "table") and was or {}
    local pad = { pg = gamePage(), b = set, p = pos }
    if type(was.e) == "table" and was.e.t == "macro" and was.e.n == b.mac then
        local okc, ok = pcall(pm.stickRestore, set, pos, {})
        if okc and ok then
            ctl.undo = { stick = true, set = set, pos = pos, was = was, bind = b, clr = true }
            ack(true, b.id, nil, pad, probe, true) return nil
        end
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    local okp, ok, why = pcall(pm.putMacro, gamePage(), set, pos, b.mac)
    if okp and ok then
        ctl.undo = { stick = true, set = set, pos = pos, was = was, bind = b }
        ack(true, b.id, nil, pad, probe) return nil
    end
    why = okp and why or nil
    local w = (why == "combat" or why == "layer" or why == "missing") and why or "failed"
    ack(false, b.id, w, nil, probe) return w
end
-- the In combat tab: the macro becomes that button's FIGHT thing (PadMap m163 putFight "macro": its text by name), or comes OFF it
-- b78 HOLD TO CAST (PadMap m190; the study's "Place as hold", the user's picks 2026-11-24): a press the app sent WITH ITS MARKER (the
-- button held for the hold time: the Guide button held at the press, WC.padMap.holdMarked) puts the box's spell / bag item / macro on
-- that button as its HOLD spell - every button incl. B (ZL / ZR / both: that layer), not a stick; the same on every situation tab (a
-- hold works in and out of fights). Out of combat only (PadMap.putHold refuses in a fight). No undo box: the Controller room's Hold row
-- and its Clear take it off
function UNDO.holdPlace(b, key, probe)
    local pos = POS[key]
    if not pos then return "unsure" end
    local set = padSet() or activeFromGame() or 1
    local pm = WC.padMap
    if type(pm) ~= "table" or type(pm.putHold) ~= "function" then ack(false, b.id, "failed", nil, probe) return "failed" end
    local kind, v = "spell", b.slot
    if b.item then kind, v = "item", b.item elseif b.mac then kind, v = "macro", b.mac end
    local tab = b.fight and "combat" or "normal"
    -- b89 (the user: "it doesn't have a confirmation on the hold spell"): what the place held before (its hold entry, a copy), so B can
    -- put it back - the same Keep / Undo question as a tap bind (UNDO.bindAfter: ctl.undo set = "confirm")
    local prev = nil
    if type(pm.holdAt) == "function" then
        local okh, e = pcall(pm.holdAt, gamePage(), set, pos, tab)
        if okh and type(e) == "table" then prev = {}; for k2, v2 in pairs(e) do prev[k2] = v2 end end
    end
    local okp, ok, why = pcall(pm.putHold, gamePage(), set, pos, kind, v, tab)   -- PER TAB: the box's tab
    if okp and ok then
        if not probe then ctl.undo = { hold = true, page = gamePage(), set = set, pos = pos, tab = tab, prev = prev, bind = b } end
        ack(true, b.id, nil, { pg = gamePage(), b = set, p = pos, hold = true }, probe)
        return nil
    end
    why = okp and why or "failed"
    ack(false, b.id, (why == "combat" or why == "unavailable") and why or "failed", nil, probe)
    return why == "combat" and "combat" or "failed"
end
function UNDO.macFight(b, set, pos, probe)
    local pm = WC.padMap
    if type(pm.putFight) ~= "function" then ack(false, b.id, "failed", nil, probe) return "failed" end
    if set == 1 and pos == 7 then ack(false, b.id, "reserved", nil, probe) return "reserved" end
    local mi, why0 = UNDO.macCheck(b, probe)
    if not mi then return why0 end
    local page = gamePage()
    local form = ctl.bindForm
    if not (form and form ~= 0) then form = nil end                     -- b89: a form's own on every set (PadMap m204)
    local face = form == nil and set == 1 and pos >= FIRST_RESERVED
    local prev
    if form then
        local okw, w = pcall(pm.formFight, form, pos, set)
        prev = okw and type(w) == "table" and w or nil
    else
        local okv, v = pcall(pm.slotAt, page, set, pos)
        prev = okv and type(v) == "table" and ((face and v.cf) or (not face and v.kind == "combat" and v.c)) or nil
    end
    local pt, pv, pf = UNDO.thing(prev)
    local u = { fight = true, form = form, face = face, page = page, set = set, pos = pos, prevT = pt, prevV = pv, prevFight = pf, bind = b }
    local pad = { pg = page, b = set, p = pos, fight = true, form = form }
    if pt == "macro" and pv == b.mac then
        local okc, ok
        if form then okc, ok = pcall(pm.clearCombatForm, form, pos, set)
        elseif face then okc, ok = pcall(pm.clearCombatFace, pos)
        else okc, ok = pcall(pm.clearCombat, page, set, pos) end
        if okc and ok then
            u.clr, u.prevT, u.prevV, u.prevFight = true, "macro", b.mac, nil
            ctl.undo = u; ack(true, b.id, nil, pad, probe, true) return nil
        end
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    local okp, ok, why = pcall(pm.putFight, page, set, pos, "macro", b.mac, form)
    if okp and ok then ctl.undo = u; ack(true, b.id, nil, pad, probe) return nil end
    why = okp and why or nil
    local w = (why == "combat" or why == "bind" or why == "dpad bar" or why == "reserved" or why == "missing") and why or "failed"
    ack(false, b.id, w, nil, probe) return w
end
-- Normal (D5): the game's own "bind to the gamepad action bar" road onto the slot the press names (PickupMacro, PlaceAction, read back),
-- or OFF it when the slot holds this macro already; what was there is B's undo (UNDO.put picks a macro up by its index too)
function UNDO.macPlace(b, storage, page, set, pos, probe)
    local mi, why0 = UNDO.macCheck(b, probe)
    if not mi then return why0 end
    local was = UNDO.read(storage)
    local pad = { s = storage, pg = page, b = set, p = pos }
    CALL(function() return ClearCursor() end)
    if was.kind == "macro" and was.id == mi then
        CALL(function() return (WC.slotPickup or PickupAction)(storage) end)
        CALL(function() return ClearCursor() end)
        if UNDO.read(storage).kind ~= "none" then ack(false, b.id, "failed", nil, probe) return "failed" end
        ctl.undo = { storage = storage, was = was, page = page, set = set, pos = pos, bind = b, clr = true }
        ack(true, b.id, nil, pad, probe, true) return nil
    end
    CALL(function() return PickupMacro(mi) end)
    if cursorKey() == nil then
        CALL(function() return ClearCursor() end)
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    CALL(function() return (WC.slotPlace or PlaceAction)(storage) end)
    CALL(function() return ClearCursor() end)
    local now = UNDO.read(storage)
    if not (now.kind == "macro" and now.id == mi) then ack(false, b.id, "failed", nil, probe) return "failed" end
    ctl.undo = { storage = storage, was = was, page = page, set = set, pos = pos, bind = b }
    ack(true, b.id, nil, pad, probe)
    return nil
end

-- the press that answers the Bind box. Returns nil when the spell was placed, else the reason (the answer is sent here).
local function bindPress(key, setAt)
    local b = ctl.bind
    if not b then return "none" end
    local probe = padProbe()
    local gameSet, activeBar, isOverride = activeFromGame()
    probe.game = gameSet
    probe.over = isOverride or nil
    if TB(function() return InCombatLockdown() end) then ack(false, b.id, "combat", nil, probe); WC.spellsRefusedCombat() return "combat" end
    local pos = POS[key]
    -- b16: the controller's own trigger state first (MEASURED: the game's layer does not move while the capture holds)
    local pset = padSet()
    if setAt then pset = setAt end                                  -- b82: the D-pad decided after a wait: the set at its press
    probe.pad = pset
    -- b18: where the controller's state came from, the device, the held buttons and the trigger indexes (the proof for the next run)
    probe.padSrc, probe.dev, probe.held, probe.li, probe.ri = padLast.src, padLast.dev, padLast.held, padLast.li, padLast.ri
    local set = pset or gameSet or (probe.shift and 2 or 1)
    probe.src = pset and "pad" or (gameSet and "game" or "shift")
    -- without the controller's state: when the game's two readings clearly disagree about LT (Shift held, yet the game shows a set
    -- without LT), refuse and say so instead of guessing (a wrong set would REPLACE what another button holds)
    if not pset and gameSet and probe.shift == true and (gameSet == 1 or gameSet == 3) then
        ack(false, b.id, "unsure", nil, probe) return "unsure"
    end
    -- b57 L3 / R3 (PadMap m157; the user, 2026-11-13: "any of those 5 controller tabs should be able to bind here"): the spell goes on
    -- the stick (bare or ZL; its own secure button, no bar slot); ZR / ZL + ZR have no stick chord ("layer"); the sticks are WoW
    -- Defaults' only, so the In combat tab says so ("stick-normal"); both keep the box waiting
    if pos and pos >= 9 then
        if b.fight then ack(false, b.id, "stick-normal", nil, probe) return "stick-normal" end
        if set ~= 1 and set ~= 2 then ack(false, b.id, "layer", nil, probe) return "layer" end
        local pm = WC.padMap
        if type(pm) ~= "table" or type(pm.putSpell) ~= "function" or type(pm.stickSaved) ~= "function" then
            ack(false, b.id, "failed", nil, probe) return "failed"
        end
        if b.item then return UNDO.itemStick(b, set, pos, probe) end                -- b59: a bag item
        if b.mac then return UNDO.macStick(b, set, pos, probe) end                  -- b63: a macro
        if UNDO.idAt(b) ~= b.id then ack(false, b.id, "unknown", nil, probe) return "unknown" end     -- b63: the pet's book too
        local okw, was = pcall(pm.stickSaved, set, pos)
        local okp, ok, why = pcall(pm.putSpell, gamePage(), set, pos, b.slot)
        if okp and ok then
            ctl.undo = { stick = true, set = set, pos = pos, was = (okw and type(was) == "table") and was or {}, bind = b }
            ack(true, b.id, nil, { pg = gamePage(), b = set, p = pos }, probe) return nil
        end
        why = okp and why or nil
        ack(false, b.id, (why == "combat" or why == "layer") and why or "failed", nil, probe)
        return (why == "combat" or why == "layer") and why or "failed"
    end
    -- b37 IN COMBAT (b-bind-combat-toggle, the user on batch2: "when binding I dont see this option at all from the spell book"): the
    -- spell becomes that button's FIGHT spell - PadMap's overlay (m43, no macro, the button itself untouched) or a base X / Y / A's fight
    -- spell (m7); B alone stays the game's Back
    if b.fight then
        local pm = WC.padMap
        if type(pm) ~= "table" then ack(false, b.id, "failed", nil, probe) return "failed" end
        if b.item then return UNDO.itemFight(b, set, pos, probe) end                -- b59: a bag item
        if b.mac then return UNDO.macFight(b, set, pos, probe) end                  -- b63: a macro
        -- b63a (review): a pet spell still at its place in the pet's book (another pet / demon out since the box opened: never ITS spell)
        if b.pet and UNDO.idAt(b) ~= b.id then ack(false, b.id, "unknown", nil, probe) return "unknown" end
        local okp, ok, fwhy
        -- b43 (the user: "We need to add this to the actual bind pop up in the spell book"): a FORM chosen in the box's form row = that
        -- form's own In-combat set (PadMap m55: the bare set, B never); its spell there before is B's undo
        -- b89 (PadMap m204): ZL / ZR / ZL + ZR too - that form's own set for that layer (B there a place like any other)
        local form = ctl.bindForm
        if form and form ~= 0 and type(pm.putCombatForm) == "function" then
            if set == 1 and pos == 7 then ack(false, b.id, "reserved", nil, probe) return "reserved" end
            local okw, was = pcall(pm.formFight, form, pos, set)
            local prevF = okw and type(was) == "table" and type(was.id) == "number" and was.id or nil
            okp, ok, fwhy = pcall(pm.putCombatForm, form, pos, b.slot, set)
            if okp and ok then
                ctl.undo = { fight = true, form = form, set = set, pos = pos, prevFight = prevF, bind = b }
                ack(true, b.id, nil, { pg = gamePage(), b = set, p = pos, fight = true, form = form }, probe) return nil
            end
            local why = okp and fwhy or nil
            ack(false, b.id, (why == "combat") and why or "failed", nil, probe)
            return why == "combat" and "combat" or "failed"
        end
        -- b42: the fight spell there before (PadMap's view: a combat slot's `c`, a base face button's `cf`), for B's undo
        local face = set == 1 and pos >= FIRST_RESERVED
        local okv, v = pcall(pm.slotAt, gamePage(), set, pos)
        local prev = okv and type(v) == "table" and ((face and v.cf) or (v.kind == "combat" and v.c)) or nil
        prev = type(prev) == "table" and type(prev.id) == "number" and prev.id or nil
        if face then
            if pos == 7 then ack(false, b.id, "reserved", nil, probe) return "reserved" end
            okp, ok, fwhy = pcall(pm.putCombatFace, pos, b.slot)
        else
            okp, ok, fwhy = pcall(pm.putCombat, gamePage(), set, pos, b.slot)
        end
        if okp and ok then
            ctl.undo = { fight = true, face = face, page = gamePage(), set = set, pos = pos, prevFight = prev, bind = b }
            ack(true, b.id, nil, { pg = gamePage(), b = set, p = pos, fight = true }, probe) return nil
        end
        local why = okp and fwhy or nil
        ack(false, b.id, (why == "combat" or why == "bind" or why == "dpad bar") and why or "failed", nil, probe)
        return why == "combat" and "combat" or "failed"
    end
    -- b50 (issues #18 / #20 / #31): the bare D-pad is the DS WoW toolbar's while it is wanted (the router's Chat / Radial / Map / Home bar
    -- keys sit on it): a spell placed under it would never cast nor show on Home. Refused, as the Controller room does (PadTabCtl p34)
    if set == 1 and pos and pos <= 4 and type(WC.padMap) == "table" and type(WC.padMap.dpadState) == "function" then
        local okd, st = pcall(WC.padMap.dpadState)
        if okd and type(st) == "table" and st.want == true then ack(false, b.id, "dpad bar", nil, probe) return "dpad bar" end
    end
    local page = gamePage()
    -- b44 (the user's pick A): a FORM chosen in the box's row, pressed in the set the game lays the form bar over = that form's own slot
    -- b49 (issue #179, "buttons do not stay mapped on ZR +FACE buttons"): no form picked yet (nil) = the ACTIVE form, so a stance-covered
    -- button takes the spell on the bar the game, the router and Home show there; 0 = the caster picked on purpose (the plain set's slot)
    local fslot, fsrc = nil, nil
    local pmf = WC.padMap
    local form, auto = ctl.bindForm, false
    if form == nil then form = activeFormId(); auto = form ~= nil end
    if form and form ~= 0 and pos and type(pmf) == "table" and type(pmf.stance) == "function" then
        local st = pmf.stance()
        if st and st.b == set and st.pg == page then
            if type(pmf.formLearn) == "function" then pcall(pmf.formLearn) end          -- the active form's first slot, kept
            fslot = type(pmf.formSlot) == "function" and pmf.formSlot(form, pos) or nil
            if fslot then fsrc = auto and "stance" or "form"
            elseif form == activeFormId() then                                       -- not kept (no character key): the game's own word
                local first = TN(function() return C_GamepadUI.GetFirstGamepadActionBarStorageSlotIndexForActiveStance() end)
                if first and first > 0 then fslot, fsrc = first + pos - 1, "game" end
            end
            if not fslot then ack(false, b.id, "form-unknown", nil, probe) return "unsure" end
        end
    end
    -- the slot: from the game's own button when it is the set the press was made in (right in a form or stance as well); else the
    -- standard-page formula for that set (b16: the trigger held while the game still shows the base bar)
    local storage = fslot or (activeBar and (not pset or pset == gameSet) and storageFromGame(activeBar, pos))
    probe.slotSrc = fsrc or (storage and "button" or "formula")
    if storage == 0 then ack(false, b.id, "reserved", nil, probe) return "reserved" end
    if not storage then
        if set == 1 and pos >= FIRST_RESERVED then ack(false, b.id, "reserved", nil, probe) return "reserved" end
        storage = storageFor(page, set, pos)
        local valid = storage and TB(function() return C_GamepadUI.IsValidGamepadActionStorageSlotIndex(storage) end)
        if not valid then ack(false, b.id, "failed", nil, probe) return "failed" end
    end
    if b.item then return UNDO.itemPlace(b, storage, page, set, pos, probe) end     -- b59: a bag item (no book place)
    if b.mac then return UNDO.macPlace(b, storage, page, set, pos, probe) end       -- b63: a macro (no book place)
    -- the spell must still be at that place in the book (a spell learned meanwhile moves the slots)
    -- b63: a pet spell the game's own way too (its gamepad edit frame: PickupSpellBookItem(slot, Pet) + PlaceAction on the standard slot)
    if UNDO.idAt(b) ~= b.id then ack(false, b.id, "unknown", nil, probe) return "unknown" end
    local was = UNDO.read(storage)                                       -- b42: what B puts back
    CALL(function() return ClearCursor() end)
    UNDO.pickup(b)
    local before = cursorKey()
    if before == nil then
        CALL(function() return ClearCursor() end)
        ack(false, b.id, "failed", nil, probe) return "failed"
    end
    CALL(function() return (WC.slotPlace or PlaceAction)(storage) end)
    local after = cursorKey()
    CALL(function() return ClearCursor() end)
    if after == before then ack(false, b.id, "failed", nil, probe) return "failed" end
    -- b51 (PadMap m143, "Never touch those"): a rank below the top placed on purpose is remembered for this slot; the top forgets it
    if not b.pet and type(WC.rankPicked) == "function" then pcall(WC.rankPicked, storage, b.id) end      -- b63: a pet's has no rank pick
    ctl.undo = { storage = storage, was = was, page = page, set = set, pos = pos, bind = b }
    ack(true, b.id, nil, { s = storage, pg = page, b = set, p = pos }, probe)
    return nil
end

-- SELECT = BACK IN THE BIND BOX (the user 2026-09-30, relayed by tracking: "spell book works great, EXCEPT binding to the B button closes the
-- bind menu instead of binding" / "in that menu lets just use the select button for back"). With capture VERSION 4 (interact's `extra`: a
-- button beyond the eight delivered to the guest) the box asks for Select while it or its answer shows; B is then a button a spell can go on
-- (with LT / RT / both: B alone is the base set's reserved Back and answers "reserved", like A / X / Y alone). With an older capture NOTHING
-- changes: B cancels, as before.
-- b22 (the user 2026-10-07, the Controller room's tabs): LB / RB are asked for too while the Controller room holds, as Professions does
-- for its tabs -- never a shoulder the player's setup uses as its emulated Shift / Ctrl / Alt (taking it would break that modifier)
local selWant = false           -- the Bind box (or its answer) wants Select
local extraSent = nil           -- the list last asked for (a string), nil = nothing asked
local function shoulders()
    if not ctl.croom then return {} end
    local used = {}
    for _, cv in ipairs({ "GamePadEmulateShift", "GamePadEmulateCtrl", "GamePadEmulateAlt" }) do
        local v = TS(function() return C_CVar.GetCVar(cv) end)
        if v then used[v] = true end
    end
    local out = {}
    for _, k in ipairs({ "PADLSHOULDER", "PADRSHOULDER" }) do if not used[k] then out[#out + 1] = k end end
    return out
end
local function extraApply()
    local h = ctl.host
    if h then                                           -- b59: a hosted box: the holder asks the capture under its own name
        local want = selWant and { SELECT, "PADLSTICK", "PADRSTICK" } or {}
        local key = table.concat(want, ",")
        if key == extraSent then return end
        local ok, got = pcall(h.extra, want)
        if ok and got then extraSent = key; extraOn = selWant elseif not selWant then extraOn = false; extraSent = nil end
        return
    end
    local cap = capture()
    if not (ctl.on and cap and (cap.version or 0) >= 4 and type(cap.extra) == "function") then extraOn = false; extraSent = nil return end
    local list = {}
    -- b43 (the user on test20: "We can use the select button to cycle these tabs"): the Controller room keeps Select too (its form tabs)
    if selWant or ctl.croom then list[#list + 1] = SELECT end
    if selWant then list[#list + 1] = "PADLSTICK"; list[#list + 1] = "PADRSTICK" end     -- b57: L3 / R3 are places in the Bind box
    for _, k in ipairs(shoulders()) do list[#list + 1] = k end
    local key = table.concat(list, ",")
    if key == extraSent then return end
    local ok, got = pcall(cap.extra, GUEST, list)
    if ok and got then extraSent = key; extraOn = selWant elseif not selWant then extraOn = false end
end
local function extraFor(boxOpen)
    selWant = boxOpen and true or false
    extraApply()
end
local function backKey() return extraOn and SELECT or "PAD2" end
-- b16 (the user 2026-10-05, reversing 09-30's "select button for back": "I think B is fine, because I would never be able to bind by just
-- the plain B button, but it should not work when holding any of the trigger combinations"): a PLAIN B (no trigger held) backs out of the
-- Bind box and closes its answer -- it could never take a spell there (the base set's reserved Back); B with ANY trigger combination held
-- binds to that combination. Select stays a second way back. "Plain" = the game's active bar is the base set (a stance / form bar laid
-- over it counts as the base) and LT (the game's Shift on this device) is not down.
local function plainNow()
    local p = padSet()
    if p then return p == 1 end
    local set = activeFromGame()
    local shift = TB(function() return IsShiftKeyDown() end) == true
    return (set == nil or set == 1) and not shift
end

local function startBind(e)
    if not bindable(e) then report("bind-not-bindable") return false end
    if TB(function() return InCombatLockdown() end) then report("bind-combat") return false end
    ctl.bind = { slot = e.slot, id = e.id or e.a, a = e.a }  -- b56b: [a] the book item's action id, the cast bar's id (Spells' pad numbers)
    -- b63: a pet spell's box: its slot as it travels (Spells' PET_SLOT0 + k: PadMap's puts read it back), its spell id for the cast bar
    if e.pet then ctl.bind = { slot = e.vs, id = e.id, a = e.id, pet = true } end
    ctl.bindForm = nil                                  -- b49: not chosen yet (the active stance's bar by default; 0 = the caster on purpose)
    ctl.mode = "bind"
    extraFor(true)                                      -- capture v4: Select is the way back, asked for before the box says so
    report("bind-wait")
    return true
end

-- ---------------------------------------------------------------- the capture

local frameBack = nil       -- set when spec.back is honoured by the capture (the game's close button presses itself)

-- the Talents page goes away (a let-go, the Spellbook page): its box closes, its tree stops riding the heartbeat
local function leavePage()
    if ctl.pg == "talents" and type(WC.talentsCtl) == "table" then pcall(WC.talentsCtl.leave) end
    if ctl.pg == "legacy" and type(WC.legacyCtl) == "table" then pcall(WC.legacyCtl.leave) end      -- b104
    ctl.pg = "book"
    if ctl.ctrlTab and type(WC.padTabCtl) == "table" then pcall(WC.padTabCtl.leave) end
    ctl.ctrlTab = false
    local wasCroom = ctl.croom
    ctl.croom = false                                 -- b17: the Controller room ends with the hold
    if wasCroom and ctl.on then extraApply() end      -- b22: LB / RB back to the game
end

local wantBack = false          -- a fight let go of the room while the game's window stayed up: taken again when it ends
local fightNow = false          -- b13: from PLAYER_REGEN_DISABLED (before the lockdown) to PLAYER_REGEN_ENABLED
local refreshCells              -- below: the secure cells' attributes follow the window and the hold
-- b21 (the user 2026-10-06: "Talents and spell book b button home didn't work, I had to manually touch the home button"): IsShown is a
-- frame's OWN flag. The game's close (HideUIPanel, from its close button, its own B or Escape) hides only the WINDOW, PlayerSpellsFrame;
-- the face it showed keeps its flag. Asking the face alone took a closed window for an open one: B closed it, the hide check saw it
-- "still up" and never let go (the room stuck, every later B a close of a closed window), and the next open did not press the game's
-- button. A face is UP only while the window shows too (read-only).
local function faceUp(key)
    return TB(function() return PlayerSpellsFrame:IsShown() end) == true
        and TB(function() return PlayerSpellsFrame[key]:IsShown() end) == true
end
local function windowShown() return faceUp("SpellBookFrame") or faceUp("TalentsFrame") end
local function onLost(why)
    -- (b112: after an NPC or loot window the APP enters the room on its screen again, RoomBack.kt. Done here it came back over Home, over Bags)
    if why == "combat" and windowShown() then wantBack = true end
    ctl.was = { pg = ctl.pg, croom = ctl.croom, onTabs = ctl.onTabs }    -- b113: for the app's re-entry, if one comes
    extraOn, extraSent, selWant = false, nil, false
    leavePage()
    ctl.on, ctl.via, ctl.mode, ctl.bind, ctl.onTabs, ctl.back = false, nil, "book", nil, false, nil
    report("lost-" .. tostring(why))
    if refreshCells then refreshCells() end
end

-- why = "B" when the player left with B: the capture (version 2) and the app then go to Home (user, 2026-09-28: "Pressing be to leave the
-- cursor should take me back to the home by default for everything"); nil = any other leaving (a touch elsewhere, the room closed)
-- THE LAST B: Home (the KIT's rule), or back to the trainer that lent the controller (why "trainer": Context Menus takes it back for its window)
local release
local function leaveB()
    if ctl.via == "trainer" then release("left-trainer", "trainer") else release("left-B", "B") end
end

release = function(note, why)
    extraOn, extraSent, selWant = false, nil, false
    ctl.was = nil                                     -- b113: left on purpose
    local cap = capture()
    if cap and ctl.on then pcall(cap.release, GUEST, why) end
    leavePage()
    ctl.on, ctl.via, ctl.mode, ctl.bind, ctl.onTabs, ctl.back = false, nil, "book", nil, false, nil
    report(note or "released")
    if refreshCells then refreshCells() end
end

-- THE CAPTURE'S SPEC. Opened by the game's button, the game's book is hidden by alpha, and with capture VERSION 2 (interact's answer,
-- AGENT_LOG 43c5476) B is the game's own close button pressed through a binding: the game closes its book in its own code and our
-- OnHide hook lets go. Inside the Bind box B must CANCEL instead, so the spec is taken again without `back` while the box waits
-- (the holder may call take again) and with it once the box is gone. Version 1, or opened by touch: B reaches us and we let go.
local CLOSE_BUTTON = "PlayerSpellsFrameCloseButton"     -- the frame's own $parentCloseButton
local onPress
local function specFor(via, withBack)
    local spec = { press = function(k) onPress(k) end, lost = onLost }
    if via == "button" then
        spec.hide = { "PlayerSpellsFrame" }
        local cap = capture()
        local v = cap and (cap.version or 0) or 0
        if withBack and v >= 2 and _G[CLOSE_BUTTON] then spec.back = CLOSE_BUTTON end
        -- capture v9 (Interact i78): the generic / fight leave clicks the game's own close; a take made because the GAME's window opened
        -- pre-empts the holding room (never in a fight: take() refuses there)
        if v >= 9 and _G[CLOSE_BUTTON] then spec.leave = CLOSE_BUTTON; spec.window = true end
    end
    return spec
end

local setPage                   -- below: it needs backFor
local function take(via, pg)
    if ctl.on then setPage(pg or "book") return true end
    local cap = capture()
    if not cap then report("take-skip-nocapture") return false end
    -- b13 (the room step, SPEC items 4 / 9): no gate of ours in a fight. The capture decides: v10 (Interact i81) holds the take PENDING
    -- until the app taps its ENTER cell (then the router carries the keys into the room); an older capture refuses "combat"
    local fighting = TB(function() return InCombatLockdown() end) == true
    local spec = specFor(via, true)
    local ok, got, why = pcall(cap.take, GUEST, spec)
    if ok and got then
        ctl.on, ctl.via, ctl.mode, ctl.bind, ctl.back, ctl.pg = true, via, "book", nil, spec.back ~= nil, "book"
        -- LATER item 19 (the user 2026-09-30): a page that opens with a tab already selected starts the cursor ON that tab; Down enters it
        ctl.onTabs, ctl.ctrlTab = true, false
        clamp()
        wantBack = false
        report(fighting and "taken-pending" or "taken")
        if pg == "talents" or pg == "legacy" then setPage(pg) end           -- b104: the Legacy page too
        if refreshCells then refreshCells() end
        return true
    end
    report("take-refused-" .. tostring(ok and why or "error"))
    return false
end

-- the Bind box opens / closes: B changes meaning (cancel inside the box, the game's close outside it); with capture v4, Select is asked for
local function backFor(boxOpen)
    extraFor(boxOpen and (ctl.mode == "bind" or ctl.mode == "result" or ctl.mode == "confirm"))    -- Select: the Bind box only (the Talents boxes keep B)
    if not (ctl.on and ctl.via == "button") then return end
    local want = not boxOpen
    if ctl.back == want then return end
    local cap = capture()
    if not cap or (cap.version or 0) < 2 then return end
    local spec = specFor("button", want)
    local ok, got = pcall(cap.take, GUEST, spec)
    if ok and got then ctl.back = spec.back ~= nil end
end

-- b59 THE BOX FOR A BAG ITEM, HOSTED (the user, 2026-11-13: "when doing bind to a button from bags it should open the normal spell binding
-- menu"). The room that holds the controller (Bags) stays the holder: it hands each press on (WC.spellsBindHosted.press) and the box
-- asks the capture for Select / L3 / R3 through it (host.extra(list) -> true when asked). host = { name = "bags", extra = fn(list),
-- done = fn(note) }: done runs once when the box ends (kept, cancelled, its answer closed), so the host's room is back where it was.
-- The box's end, for a hosted box: the host gets the room back (one report first: the box is gone for the app)
function UNDO.closed(note)
    local h = ctl.host
    if not h then report(note) return end
    ctl.host, ctl.boxItem, ctl.undo, ctl.bind = nil, nil, nil, nil
    extraSent, extraOn, selWant = nil, false, false
    report(note)
    pcall(h.done, note)
end
WC.spellsBindItem = function(itemID, host)
    if type(itemID) ~= "number" or type(host) ~= "table" or type(host.extra) ~= "function" or type(host.done) ~= "function" then
        return false, "bad"
    end
    if ctl.on or ctl.host then return false, "busy" end           -- the Spells rooms hold the controller, or a box is up already
    if TB(function() return InCombatLockdown() end) then report("bind-combat") return false, "combat" end
    local n = TS(function() return C_Item.GetItemNameByID(itemID) end)
    if not n then return false, "no item" end
    local i = TN(function() return C_Item.GetItemIconByID(itemID) end)
    ctl.host = { name = type(host.name) == "string" and host.name or "bags", extra = host.extra, done = host.done }
    ctl.boxItem = { id = itemID, n = n, i = i }
    ctl.bind = { item = itemID, id = itemID }
    ctl.bindForm, ctl.undo = nil, nil
    ctl.mode = "bind"
    extraSent = nil
    extraFor(true)
    report("bind-wait")
    return true
end
-- b63: THE BOX FOR ONE OF THE PLAYER'S MACROS, HOSTED by the Macros room (as b59's bag item): by its NAME (the index can move); its
-- index is re-read at every press ("missing" when no macro has that name now). b63 review: [index] = the room's own selection, used
-- while it holds that name (the game lets two macros share one), else the first of the name
WC.spellsBindMacro = function(name, host, index)
    if type(name) ~= "string" or not WC.isPlain(name) or type(host) ~= "table" or type(host.extra) ~= "function"
        or type(host.done) ~= "function" then
        return false, "bad"
    end
    if ctl.on or ctl.host then return false, "busy" end
    if TB(function() return InCombatLockdown() end) then report("bind-combat") return false, "combat" end
    local mi = nil
    if type(index) == "number" and WC.isPlain(index) and index > 0 then
        local okn, n0 = CALL(function() return GetMacroInfo(index) end)
        if okn and type(n0) == "string" and WC.isPlain(n0) and n0 == name then mi = index end
    end
    mi = mi or TN(function() return GetMacroIndexByName(name) end)
    if not mi or mi <= 0 then return false, "missing" end
    local okm, _, ic = CALL(function() return GetMacroInfo(mi) end)
    ctl.host = { name = type(host.name) == "string" and host.name or "macros", extra = host.extra, done = host.done }
    ctl.boxItem = { id = mi, n = name, i = (okm and type(ic) == "number" and WC.isPlain(ic)) and ic or 134400, mac = true }
    ctl.bind = { mac = name, id = mi }
    ctl.bindForm, ctl.undo = nil, nil
    ctl.mode = "bind"
    extraSent = nil
    extraFor(true)
    report("bind-wait")
    return true
end
-- the host's half: its presses while the box shows (true = the box took it); abort = the host lost the controller (the box goes quietly)
WC.spellsBindHosted = {
    up = function() return ctl.host ~= nil end,
    press = function(key)
        if not ctl.host then return false end
        onPress(key)
        return true
    end,
    abort = function(why)
        local h = ctl.host
        if not h then return false end
        if selWant then pcall(h.extra, {}) end                 -- the host may still hold: Select / L3 / R3 back to the game
        ctl.host, ctl.boxItem, ctl.undo, ctl.bind, ctl.mode = nil, nil, nil, nil, "book"
        extraSent, extraOn, selWant = nil, false, false
        report("bind-lost-" .. tostring(why))
        return true
    end,
}

-- b69: ActionBar takes a player's macro on the cast bar (cb13)
function UNDO.macCbOk() return type(WC.castBarMacro) == "function" end
-- b69 A MACRO ONTO THE CAST BAR (#553): the box's macro onto slot [slot], by name (already on that slot: off it, as a spell) (b63's checks first: "missing" / "taken" answered
-- there and the box ends), then the box closes back to its host as a spell's does. Our own cell runs the macro's text (ActionBar cb13)
function UNDO.macCastBar(b, slot)
    local mi, why = UNDO.macCheck(b, padProbe())
    local cb = WC.castBar
    local okA, cur = false, nil
    if mi and type(cb) == "table" and type(cb.at) == "function" then okA, cur = pcall(cb.at, slot) end
    if mi and okA and type(cur) == "table" and cur.k == "macro" and cur.n == b.mac and type(cb.clear) == "function" then
        pcall(cb.clear, slot)                                            -- already there: off it (as a spell's pick on its own slot)
    elseif mi then pcall(WC.castBarMacro, slot, b.mac) end
    ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed(mi and "castbar-placed" or ("castbar-" .. tostring(why)))
    return true
end
-- b56 THE BIND BOX'S CAST BAR TAB: the box's spell onto cast bar slot [slot] (ActionBar cb3's slot pick, then the spell, as the padtab
-- route's two taps would hand it), then the box closes back to the book. ActionBar queues an edit made in a fight (the box never opens in one)
-- b70: the bar Off in the app = nothing is put (the app turns it on: `cbon`); the In combat + Tap to cast tab with Show in combat off =
-- refused with one red pulse ("bind-cb-hidden"), the box keeps waiting
local function cbBarOff()
    local db = rawget(_G, "WowCompanionSpellsDB")
    return type(db) == "table" and db.castBarTab == false        -- told Off (PadTabCtl p55); never told = not Off
end
local function cbFightHidden()
    local cb = WC.castBar
    return not (type(cb) == "table" and type(cb.show) == "function" and cb.show() == true)
end
-- b71: Bar in Party mode off (ActionBar cb15's copy of the app's castBarPartyShow)
local function cbPartyHidden()
    local cb = WC.castBar
    return not (type(cb) == "table" and type(cb.pshow) == "function" and cb.pshow() == true)
end
-- b70: the box's thing onto the bar's slot [slot] of [layer] ("f" = the in-combat layer) by ActionBar's own put (its own slot again =
-- off it, as the Spellbook's pick does); then the box closes back to the book (or its host)
local function bindPutLayer(b, slot, layer)
    local cb = WC.castBar
    if type(cb) ~= "table" or type(cb.put) ~= "function" then report("castbar-none") return false end
    local kind, v
    if b.mac then
        local mi, why = UNDO.macCheck(b, padProbe())
        if not mi then ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed("castbar-" .. tostring(why)) return true end
        kind, v = "macro", b.mac
    elseif b.item then kind, v = "item", b.id
    else kind, v = "spell", (type(b.a) == "number" and b.a > 0 and not b.pet) and b.a or b.id end
    local okA, cur = false, nil
    if type(cb.at) == "function" then okA, cur = pcall(cb.at, slot, layer) end
    local same = okA and type(cur) == "table" and cur.k == kind and ((kind == "macro" and cur.n == v) or (kind ~= "macro" and cur.id == v))
    if same and type(cb.clear) == "function" then pcall(cb.clear, slot, layer) else pcall(cb.put, slot, kind, v, layer) end
    ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed("castbar-placed")
    return true
end
local function bindToCastBar(slot)
    local b = ctl.bind
    if ctl.mode == "bind" and b and b.cb then
        if cbBarOff() then ctl.cbon = (ctl.cbon or 0) + 1; report("bind-cb-on") return true end        -- b70: A = Turn on (the app's)
        if b.cbf then                                                                                  -- b70: the in-combat layer
            if cbFightHidden() then report("bind-cb-hidden"); WC.spellsRefusedCombat() return true end
            return bindPutLayer(b, slot, "f")
        end
        if b.cbp then                                                                                  -- b71: Party mode's layer
            if cbPartyHidden() then report("bind-cb-phidden"); WC.spellsRefusedCombat() return true end
            return bindPutLayer(b, slot, "p")
        end
    end
    if ctl.mode == "bind" and b and b.item and not b.mac then return bindPutLayer(b, slot, nil) end    -- b70 (D8): a bag item
    if ctl.mode == "bind" and b and b.mac and not b.item and UNDO.macCbOk() then return UNDO.macCastBar(b, slot) end   -- b69: a macro
    if ctl.mode ~= "bind" or not b or type(b.id) ~= "number" or b.item or b.mac then return false end   -- b59 / b63: spells only
    if type(WC.castBarPick) ~= "function" or type(WC.castBarSpell) ~= "function" then report("castbar-none") return false end
    pcall(WC.castBarPick, slot)
    -- b56b (review): the id the spell's own two taps hand the bar (Spells numbers `a`, the action id): an overridden spell's two ids
    -- would otherwise sit on two slots, and the app's slot / hasEntry reads both
    pcall(WC.castBarSpell, (type(b.a) == "number" and b.a > 0 and not b.pet) and b.a or b.id)          -- b63: a pet spell by its spell id
    ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed("castbar-placed")
    return true
end
local function castBarSlots() return (type(WC.castBarSlots) == "number" and WC.castBarSlots) or 6 end

-- show a page of the Spells room: the Talents page takes the presses (TalentsCtl.lua), the Spellbook page is this file's
setPage = function(pg)
    if pg ~= "talents" and pg ~= "legacy" then pg = "book" end           -- b104: "legacy", the Legacy room's page
    if ctl.pg == pg then return end
    if ctl.pg == "talents" or ctl.pg == "legacy" then leavePage() end
    -- the book page comes up (from the Talents page) with the cursor ON the selected tab, at once (item 19; the user: the cursor "should
    -- already be there")
    if pg == "book" then ctl.onTabs = true end
    if pg ~= "book" and ctl.ctrlTab then                -- the Controller tab is the book page's: left on the way out (b104: Legacy too)
        if type(WC.padTabCtl) == "table" then pcall(WC.padTabCtl.leave) end
        ctl.ctrlTab = false
    end
    ctl.pg = pg
    if pg == "talents" then
        ctl.mode, ctl.bind = "book", nil                -- no Bind box across pages
        if type(WC.talentsCtl) == "table" then pcall(WC.talentsCtl.enter) end
    end
    if pg == "legacy" then                              -- b104: the Legacy room's page
        ctl.mode, ctl.bind = "book", nil
        if ctl.croom then ctl.croom = false; if ctl.on then extraApply() end end   -- from the Controller room (as the book's open does)
        if type(WC.legacyCtl) == "table" then pcall(WC.legacyCtl.enter) end
    end
    backFor(roomBox())
    report("page-" .. pg)
end

-- b82: what the box does once its press is decided (bound / placed / refused): the old tail of the Bind box's press, shared with
-- the D-pad's wait (UNDO.hwPoll)
function UNDO.bindAfter(why)
    if why == "reserved" or why == "unsure" or why == "dpad bar" or why == "layer" or why == "stick-normal" then report("bind-" .. why) return end   -- b57: a stick's two    -- the box keeps waiting (SPEC 4; b50 the toolbar's D-pad)
    -- b42: it took: the box asks (A keeps, B undoes); B must reach the room meanwhile
    if not why and ctl.undo then ctl.bind, ctl.mode = nil, "confirm"; backFor(true); report("bound") return end
    -- placed, or refused for good: the box shows the answer for 1.5 s, then the book; B closes it at once (SPEC 4)
    ctl.bind, ctl.mode = nil, "result"
    ctl.resultN = (ctl.resultN or 0) + 1
    local n = ctl.resultN
    report(why and ("bind-" .. why) or "bound")
    C_Timer.After(1.5, function()
        if (ctl.on or ctl.host) and ctl.mode == "result" and ctl.resultN == n then ctl.mode = "book"; backFor(false); UNDO.closed("result-closed") end
    end)
end
-- b82 THE BIND BOX'S OWN HOLD TIMING (PadMap m194: no marker): out of combat, add-on code has the game's clock. While the box waits a
-- watch notes when each of its buttons went down and up (add-on code's read of the controller, padButtons: the router's numbering); a
-- face button reaches the box on its RELEASE (the capture's contract), so how long it was held is known then; the D-pad reaches it on
-- its PRESS, so a D-pad press on a button that can take a hold waits here for its release (the normal bind) or the hold time (its hold
-- spell). Only while the box waits (its OnUpdate does nothing otherwise); nothing of the game's is touched
UNDO.hw = { at = {}, up = {}, dn = {}, pend = nil, f = nil,
            KEYS = { "PAD1", "PAD3", "PAD4", "PADDLEFT", "PADDUP", "PADDRIGHT", "PADDDOWN" },
            DPAD = { PADDLEFT = true, PADDUP = true, PADDRIGHT = true, PADDDOWN = true } }
-- the hold time in seconds (PadMap's: the hold clock's looks x (0.2 s + a frame), where its hold is sure; Normal 0.65 s). b89: PadMap
-- m204's ring full point R = (looks - 1) x 0.2 s - a frame - 10 ms (Normal 0.37 s), where the ring is full: the box's long press too
function UNDO.hwSecs()
    local pm = WC.padMap
    local ok, v = false, nil
    if type(pm) == "table" and type(pm.holdSecs) == "function" then ok, v = pcall(pm.holdSecs) end
    return (ok and type(v) == "number" and v > 0) and v or 0.37
end
-- [key] is down now (the controller's state [bt], read now when not given), false when not, nil when it cannot be read
function UNDO.hwDown(key, bt)
    if bt == nil then bt = padButtons() end
    local i = padIdx(key)
    if type(bt) ~= "table" or not i then return nil end
    return bt[i] == true
end
-- how long [key]'s last press was held (to its release, or to now while it is still down); 0 when the watch never saw it go down
function UNDO.hwHeldFor(key)
    local d = UNDO.hw.at[key]
    if not d then return 0 end
    return (UNDO.hw.up[key] or GetTime()) - d
end
function UNDO.hwPoll()
    local w = UNDO.hw
    if ctl.mode ~= "bind" then
        if w.pend or next(w.dn) then w.pend = nil; w.at = {}; w.up = {}; w.dn = {} end
        return
    end
    local now = GetTime()
    local bt = padButtons()                                         -- one read of the controller per frame
    for _, k in ipairs(w.KEYS) do
        local d = UNDO.hwDown(k, bt)
        if d == true and not w.dn[k] then w.dn[k] = true; w.at[k] = now; w.up[k] = nil
        elseif d == false and w.dn[k] then w.dn[k] = nil; w.up[k] = now end
    end
    local p = w.pend
    if not p then return end
    local d = UNDO.hwDown(p.key, bt)
    local long = now - p.t0 >= UNDO.hwSecs()
    if d == true and not long then return end
    w.pend = nil
    w.at[p.key] = nil
    if not ctl.bind then return end
    local why
    if long and d == true then
        if TB(function() return InCombatLockdown() end) then ack(false, ctl.bind.id, "combat"); WC.spellsRefusedCombat() why = "combat"
        else why = UNDO.holdPlace(ctl.bind, p.key, nil) end
    else
        why = bindPress(p.key, p.set)
    end
    UNDO.bindAfter(why)
end
do
    local f = CreateFrame("Frame")
    UNDO.hw.f = f
    f:SetScript("OnUpdate", function() pcall(UNDO.hwPoll) end)
end

onPress = function(key)
    if not ctl.on and not ctl.host then return end
    -- b59: a hosted box (an item from Bags): only the box's own presses; nothing of the book's
    if ctl.host and not (ctl.mode == "bind" or ctl.mode == "confirm" or ctl.mode == "result") then return end
    -- THE TALENTS PAGE: its controller half first; a press it does not use is B, and B hands the controller back (Home)
    -- b104: the LEGACY page the same, with its own controller half (WC.legacyCtl)
    if ctl.pg == "talents" or ctl.pg == "legacy" then
        local tcl = ctl.pg == "legacy" and WC.legacyCtl or WC.talentsCtl
        local ok, used = false, false
        if type(tcl) == "table" and type(tcl.press) == "function" then ok, used = pcall(tcl.press, key) end
        if ok and used then
            backFor(talentsBox())                       -- a box open: B must reach the room (cancel), not the game's close button
            tellB()
            return
        end
        if key == "PAD2" then leaveB() end
        return
    end
    if ctl.mode == "bind" then
        -- b40 (the user on batch5, their pick): Normal | In combat are TABS the APP switches with LB / RB (its own reader: the game never
        -- hears LB here, it is the emulated Ctrl) or a tap, through the bf-on / bf-off columns. A plain B is the way back (b39: Back shows
        -- B); neither SELECT nor a shoulder is ever a place for a spell
        -- b43: Select cycles the form row (the In combat tab, a character with forms): the caster, then each form, round
        -- b44: Normal too, while the game lays a form bar over a set (PadMap m57's stance)
        local stOk = type(WC.padMap) == "table" and type(WC.padMap.stance) == "function" and WC.padMap.stance() ~= nil
        -- b89 (the user, 2026-11-26: "Instead I want select to cycle to the tap to cast and l and r to keep swapping tabs"): Select is the
        -- device toggle - counted for the app (`bsel`), which moves the box between the situation's controller and its tap-to-cast bar
        -- (its own taps, as LB / RB's); b43's form cycling left the box's Select (a finger on the form row still picks a form)
        if key == SELECT and ctl.bind then
            ctl.bsel = (ctl.bsel or 0) + 1
            report("bind-select")
            return
        end
        local _ = stOk
        if key == SELECT or key == "PADLSHOULDER" or key == "PADRSHOULDER" then return end
        if (key == "PAD2" and plainNow()) or (key == backKey() and key ~= SELECT) then
            ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed("bind-cancel") return
        end
        -- b71 THE PARTY MODE SITUATION, its controller: A / X / Y (ZL / ZR held: that layer) put the box's spell on Party mode's slot
        if ctl.bind and ctl.bind.party and not ctl.bind.cb then
            local b = ctl.bind
            local pos = POS[key]
            local set = padSet() or activeFromGame() or 1
            local face = (pos == 8 and "a") or (pos == 5 and "x") or (pos == 6 and "y") or nil
            if not face or set == 4 then report("bind-party-locked"); WC.spellsRefusedCombat() return end       -- the D-pad, B, ZL + ZR
            local slot = set == 1 and (face == "y" and "yc" or face) or ((set == 2 and "zl" or "zr") .. face)
            if b.item or b.mac or b.pet then report("bind-party-spells"); WC.spellsRefusedCombat() return end
            local pm = WC.padMap
            local party = type(pm) == "table" and type(pm.party) == "table" and pm.party or nil
            if not party or type(party.put) ~= "function" then report("bind-party-none") return end
            local okp, ok, why = pcall(party.put, slot, b.id)
            if okp and ok then
                ctl.bind, ctl.mode = nil, "book"; backFor(false); UNDO.closed("party-placed")
            else
                report("bind-party-" .. tostring(okp and why or "failed")); WC.spellsRefusedCombat()
            end
            return
        end
        -- b56: the Cast bar tab: the D-pad left / right walks the slots, A puts the spell on the lit one; nothing else binds meanwhile
        if ctl.bind and ctl.bind.cb then
            local n, at = castBarSlots(), ctl.bind.cbSlot or 1
            if key == "PADDLEFT" and at > 1 then ctl.bind.cbSlot = at - 1; report("bind-cb")
            elseif key == "PADDRIGHT" and at < n then ctl.bind.cbSlot = at + 1; report("bind-cb")
            elseif key == "PAD1" then bindToCastBar(at) end
            return
        end
        ctl.undo = nil
        -- b78 / b82 HOLD TO CAST: the button HELD for the hold time = place as that button's hold spell (the box's own timing, UNDO.hw)
        -- (the user, 2026-11-24: "only ... a button that has something already": an EMPTY button held takes the spell as its press)
        if UNDO.hw.pend then return end                                 -- a D-pad press waits for its release: nothing else meanwhile
        local hset = padSet() or activeFromGame() or 1
        local pmh = WC.padMap
        local canHold = POS[key] ~= nil and POS[key] ~= 7 and type(pmh) == "table" and type(pmh.holdOk) == "function"
            and pmh.holdOk(gamePage(), hset, POS[key]) == true
        if canHold and UNDO.hw.DPAD[key] and UNDO.hwDown(key) then
            UNDO.hw.pend = { key = key, t0 = UNDO.hw.at[key] or GetTime(), set = hset }
            return
        end
        local why
        if canHold and UNDO.hwHeldFor(key) >= UNDO.hwSecs() then
            if TB(function() return InCombatLockdown() end) then ack(false, ctl.bind.id, "combat"); WC.spellsRefusedCombat() why = "combat"
            else why = UNDO.holdPlace(ctl.bind, key, nil) end
        else
            why = bindPress(key)
        end
        UNDO.hw.at[key] = nil
        UNDO.bindAfter(why)
        return
    end
    if ctl.mode == "confirm" then
        local u = ctl.undo
        if key == "PAD1" then
            ctl.undo, ctl.mode = nil, "book"; backFor(false); UNDO.closed("bind-kept") return
        end
        if (key == "PAD2" and plainNow()) or key == backKey() then
            if not u then ctl.mode = "book"; backFor(false); UNDO.closed("bind-kept") return end
            local ok, why = UNDO.put(u)
            if ok then
                ctl.undo, ctl.bind, ctl.mode = nil, u.bind, "bind"; backFor(true)
                WC.send(WC.encode({ type = "spellsack", op = "unbind", v = BV, id = u.bind and u.bind.id, ok = true }))
                report("bind-undone")
            else
                -- nothing changed: the box stays on the question (in a fight A still keeps it)
                WC.send(WC.encode({ type = "spellsack", op = "unbind", v = BV, id = u.bind and u.bind.id, ok = false, why = why or "failed" }))
                report("bind-undo-" .. (why or "failed"))
            end
            WC.push()
        end
        return
    end
    if ctl.mode == "result" then
        if key == backKey() or (key == "PAD2" and plainNow()) then ctl.mode = "book"; backFor(false); UNDO.closed("result-closed") end
        return
    end
    -- THE CONTROLLER TAB: its half first; "up" = back to the tab row; a press it does not use is B (Home)
    if ctl.ctrlTab and not ctl.onTabs then
        local pt = WC.padTabCtl
        local ok, used = false, false
        if type(pt) == "table" and type(pt.press) == "function" then ok, used = pcall(pt.press, key) end
        if ok and used == "up" then                     -- b22: the Controller ROOM has no row above its own (its tabs are inside)
            if not ctl.croom then ctl.onTabs = true; report("to-tabs") end
            return
        end
        if ok and used then backFor(roomBox()); tellB() return end
        if key == "PAD2" then leaveB() end
        return
    end
    if key == "PADDUP" or key == "PADDDOWN" or key == "PADDLEFT" or key == "PADDRIGHT" then
        local was = ctl.tab .. ":" .. ctl.page .. ":" .. ctl.idx .. ":" .. tostring(ctl.onTabs)
        move(key)
        if was ~= ctl.tab .. ":" .. ctl.page .. ":" .. ctl.idx .. ":" .. tostring(ctl.onTabs) then ctl.rkSlot = nil end   -- b23
        report("move")
    elseif ctl.ctrlTab and (key == "PAD1" or key == "PAD3" or key == "PAD4") then    -- the lit Controller tab: nothing (Down enters it)
        return
    elseif key == "PAD1" then                           -- b25: A = BIND (the user 2026-10-07: "on the spell book, we need to have x/Y change spell rank and A to bind"), the rank on show
        local T = clamp()
        local cur = T[ctl.tab]
        local e = cur and not ctl.onTabs and entryAt(cur, ctl.page, ctl.idx)
        if startBind((picked(e))) then backFor(true) end
    elseif key == "PAD3" or key == "PAD4" then          -- b25: X = a rank LOWER, Y = a rank HIGHER (the rank picker, no wrap; no game action)
        local T = clamp()
        local cur = T[ctl.tab]
        local e = cur and not ctl.onTabs and entryAt(cur, ctl.page, ctl.idx)
        if e and e.ranks then
            local _, i = picked(e)
            local j = key == "PAD3" and math.min(#e.ranks, i + 1) or math.max(1, i - 1)
            if j ~= i then ctl.rkSlot = e.ranks[j].slot; report("rank") end
        end
    elseif key == "PAD2" then                           -- B: back (with capture version 2 and the game's book, B never gets here)
        leaveB()
    end
end

-- ---------------------------------------------------------------- b17: THE CONTROLLER ROOM
-- The user 2026-10-05: "the controller page really seems to be important so I feel like it should actually be a home tab instead of a
-- spellbook tab" (Home puts it on the bar in Chat's place). The Controller tab's page as a room of its own: the spells row's "croom" column
-- takes the controller by touch (NO game window: the game has none for this page) and goes straight onto the page; the tab row is the
-- three toggles (Up from the page's top; Left / Right; A flips; Down back to the page); B leaves to Home. The app's ControllerView draws it.
-- b113: [back] = the app's word that this room stayed on screen under a loot or NPC window: the cursor comes back to its place
local function enterCroom(back)
    if back and ctl.on and ctl.croom then report("croom") return end    -- (an earlier try was granted meanwhile)
    local was = back and ctl.was and ctl.was.croom
    local held = ctl.on or take("touch")
    if held or not was then ctl.was = nil end                -- (refused: the app asks once more, the place is kept)
    if held and ctl.pg ~= "book" then setPage("book") end
    ctl.croom, ctl.tog, ctl.tn = true, ctl.tog or 1, 0      -- b20: tn counts A on the Radial plate from 0 in this room
    ctl.pn = 0                                              -- b33: pn counts X there (the wheels' PICK half, the app's setting)
    ctl.ctrlTab, ctl.onTabs = true, false
    local pt = WC.padTabCtl
    -- b30: the cursor starts on the room's tab row, its first tab (PadTabCtl p17; the user 2026-10-07: "start on the top left tab")
    if type(pt) == "table" and type(pt.enter) == "function" then pcall(pt.enter, was and "back" or "tabs") end
    extraApply()                                            -- b22: LB / RB for the tabs
    report(held and "croom" or "croom-nopad")
    if refreshCells then refreshCells() end
end
-- A on a switch: PadMap does it (each refuses in a fight with one red pulse; idempotent). b22: by its key, from the room's tabs (PadTabCtl p9)
toggle = function(k)
    local pm = WC.padMap
    if k == "rmode" then                                             -- b20: the app's setting; said by the count
        ctl.tn = (ctl.tn or 0) + 1
        report("tog-rmode")
        return
    end
    if k == "rpick" then                                             -- b33: the wheels' pick (A / Release), the app's too
        ctl.pn = (ctl.pn or 0) + 1
        report("tog-rpick")
        return
    end
    if type(pm) ~= "table" or not k then return end
    if k == "dpad" and type(pm.dpadState) == "function" and type(pm.dpadBar) == "function" then
        local ok, st = pcall(pm.dpadState)
        pcall(pm.dpadBar, not (ok and type(st) == "table" and st.want == true))
    elseif k == "cc" and type(pm.setCombat) == "function" and type(pm.combatOn) == "function" then
        local ok, on = pcall(pm.combatOn)
        pcall(pm.setCombat, not (ok and on))
    elseif k == "sa" and type(pm.setAttack) == "function" and type(pm.attackOn) == "function" then
        local ok, on = pcall(pm.attackOn)
        pcall(pm.setAttack, not (ok and on))
    end
    report("tog-" .. k)
end
WC.spellsToggle = function(k) toggle(k) end

-- ---------------------------------------------------------------- the game's own Spellbook button

local hooked = false
local function bookShown() return faceUp("SpellBookFrame") end

-- EVERY ROOM THE SAME (the user 2026-10-01 via Home: "Every room opens the game's own window behind it, as Professions does"; "it should
-- act the EXACT same for all rooms and be no different"): every way in now opens the game's window (the secure cells below), so the hold
-- is the window's. A hold taken by touch before the window came up becomes the window's when it shows (the button spec: hidden by alpha,
-- B = the game's close); the trainer's lend stays as it is (the game's book never opens over the trainer window).
local function toWindow()
    local cap = capture()
    if not (cap and ctl.on and ctl.via == "touch") then return end
    local spec = specFor("button", not roomBox())
    local ok, got = pcall(cap.take, GUEST, spec)
    if ok and got then ctl.via, ctl.back = "button", spec.back ~= nil; report("touch-to-window") end
end
local function onFaceShow(pg)
    if ctl.on then
        toWindow()
        setPage(pg)
    else
        take("button", pg ~= "book" and pg or nil)
    end
    if refreshCells then refreshCells() end
end
-- a face hid: the WINDOW closed only when no face shows a frame later (switching faces hides one and shows the other in the same call).
-- B (the game's close, clicked by the capture's binding) = leaving with B, so Home. The close CELL lets go "closed" in its own post-click,
-- which runs in the same click, before this check. Someone else's leave (the capture's generic / fight leave) has let go already.
local function onFaceHide()
    if refreshCells then refreshCells() end
    if not (ctl.on and ctl.via == "button") then return end
    C_Timer.After(0, function()
        if not (ctl.on and ctl.via == "button") or windowShown() then return end
        local cap = capture()
        if cap and type(cap.state) == "function" then
            local okS, st = pcall(cap.state)
            if okS and type(st) == "table" and st.holder ~= nil and st.holder ~= GUEST then onLost("gone") return end
        end
        leaveB()
    end)
end
local function onBookShow() onFaceShow("book") end
local function onBookHide() onFaceHide() end

-- THE GAME'S OWN TALENTS BUTTON (the same window's talents face, PlayerSpellsFrame.TalentsFrame): the room comes up on its Talents page.
-- Either face closing while we hold the controller through the game's button is leaving with B (the game's close button, the capture's
-- `back`), so Home, whichever page the room shows.
local function talentsFrame()
    local f = _G.PlayerSpellsFrame
    local tf = type(f) == "table" and rawget(f, "TalentsFrame") or (type(f) == "table" and f.TalentsFrame) or nil
    if type(tf) == "table" and type(tf.HookScript) == "function" then return tf end
end
local function onTalentsShow() onFaceShow("talents") end
local function onTalentsHide() onFaceHide() end

local talentsHooked = false
local function hookBook()
    local f = _G.PlayerSpellsFrame
    local tf = talentsFrame()
    if tf and not talentsHooked then
        talentsHooked = true
        pcall(tf.HookScript, tf, "OnShow", onTalentsShow)
        pcall(tf.HookScript, tf, "OnHide", onTalentsHide)
        if TB(function() return tf:IsShown() end) then onTalentsShow() end
    end
    if hooked then return end
    local book = f and f.SpellBookFrame
    if not book or type(book.HookScript) ~= "function" then return end
    hooked = true
    pcall(book.HookScript, book, "OnShow", onBookShow)
    pcall(book.HookScript, book, "OnHide", onBookHide)
    if bookShown() then onBookShow() end
end

do
    local hf = CreateFrame("Frame")
    pcall(function() hf:RegisterEvent("ADDON_LOADED") end)
    pcall(function() hf:RegisterEvent("PLAYER_LOGIN") end)
    pcall(function() hf:RegisterEvent("SPELLS_CHANGED") end)
    pcall(function() hf:RegisterEvent("PLAYER_REGEN_ENABLED") end)
    pcall(function() hf:RegisterEvent("PLAYER_REGEN_DISABLED") end)
    local function retake(n)
        if ctl.on or not windowShown() then wantBack = false return end
        local pg = faceUp("TalentsFrame") and "talents" or nil
        if take("button", pg) then return end
        if n < 2 then C_Timer.After(n == 0 and 0.5 or 1.0, function() retake(n + 1) end) end
    end
    hf:SetScript("OnEvent", function(_, event, name)
        if event == "PLAYER_REGEN_DISABLED" then                     -- before the lockdown: the close cell goes idle for the fight
            fightNow = true
            if refreshCells then refreshCells() end
            return
        end
        if event == "PLAYER_REGEN_ENABLED" then
            fightNow = false
            if wantBack then retake(0) end
            if refreshCells then refreshCells() end
            return
        end
        if event == "ADDON_LOADED" and name ~= "Blizzard_PlayerSpells" then return end
        if event == "SPELLS_CHANGED" then
            if ctl.on then clamp() end
            return
        end
        hookBook()
        if refreshCells then refreshCells() end
    end)
end

-- ---------------------------------------------------------------- the pad row (touch)
-- Pad owner's YES (AGENT_LOG "Pad owner -> spells"): row `spells`, namespace `spell`, columns 0..39. "open" and "close" are claimed
-- FIRST so they get 0 and 1; "giveback" next (2: Home's B that shrank the controller out of a fight gives A / X / Y back, the user
-- 2026-10-01; PadMap.lua acts, the column rides the padmap as face.gb), "sa-on" / "sa-off" (3 / 4: Home's Settings room, start attack on
-- cast; padmap sa.cols); each bindable spell then gets a stable column (5..39), `pc`.
-- THE ROW IS SECURE (b12, the user's "every room the same"): a plain row runs as addon code, which may never open or close a game window,
-- so the cells that press the GAME's own buttons are SecureActionButtonTemplate cells (TapPad pad.secureRow; the pad is full, so this row
-- itself turned secure, same name, same columns): "open" = a secure click on SpellbookMicroButton, "topen" on TalentMicroButton (the same
-- window's Talents face), "close" on PlayerSpellsFrameCloseButton. The game's buttons TOGGLE, so each open cell does nothing while its face
-- already shows, and close only while Spells holds the window (set out of combat on every show / hide / take / release; in a fight a cell
-- keeps what it was at its start). Every other cell has no secure action and runs on the PRESS (pad6b's onPress; an older pad: the release).
-- A tap is a mouse click: the game runs a secure action on the RELEASE, then the cell's post-click (onCell) runs.
local MICRO_BOOK, MICRO_TALENTS = "SpellbookMicroButton", "TalentMicroButton"
local CELLS = 40
local pad = WC.pad
local colKey = {}               -- column -> key: the fixed keys, then each spell's column (pad.slotFor in the namespace "spell")
local fixedCols = {}
-- b15: THE fixed keys, in claim order (claimed once, kept by WC.spellsPadColumns' retain: b14 left "suggest" out of that keep list, so the
-- pad freed its column and a later spell could take it). "dpad-on" / "dpad-off" (b15): Home's Settings row, the D-pad home bar (PadMap m24)
-- b37: "bf-on" / "bf-off" the Bind box's Normal / In combat by touch (two columns, so a repeat is harmless; only while the box waits)
-- b38 A SPELL BY TWO TAPS (b-druid-forms-bind, a player: "they don't have the ability to bind change form as a druid"): one column per
-- spell ran out (40 cells, 14 fixed: 26 spells, every rank counted, in book order), so a druid's Feral line - the forms - got none and
-- its touch Bind did nothing. Now every spell has a stable NUMBER (0..V_MAX-1, kept while the spell is in the book, quarantined when it
-- goes) and a touch is a fresh GROUP pick ("vb0".."vb12": numbers from 0 / 13 / ... / 156) then its OFFSET ("vo0".."vo12") in ONE batch,
-- the "extra" row's rule: a lost or stale group pick (older than V_PICK_S) never puts a wrong spell
local V_GROUPS, V_PER, V_PICK_S, V_QUARANTINE = 13, 13, 2, 10     -- 26 columns: 169 numbers
local V_MAX = V_GROUPS * V_PER
local FIXED_KEYS = { "open", "close", "giveback", "sa-on", "sa-off", "topen", "suggest", "dpad-on", "dpad-off", "croom", "cc-on", "cc-off",
                     "bf-on", "bf-off" }
for g = 0, V_GROUPS - 1 do FIXED_KEYS[#FIXED_KEYS + 1] = "vb" .. g end
for k = 0, V_PER - 1 do FIXED_KEYS[#FIXED_KEYS + 1] = "vo" .. k end
local VIDX = { byId = {}, byIdx = {}, freedAt = {}, pick = nil }
-- issue 695 CAST FROM THE SPELLBOOK: the retired "suggest" column is the Cast PICK (a no-action pick, fresh for V_PICK_S); the spell's
-- two taps that follow it ARM ActionBar's cast cell (row "tcast", WC.touchCastArm) with that spell instead of opening Bind, and the
-- app's tap on that cell casts it: one finger press, one cast, out of combat only. No pick, a stale one, or a fight: nothing is armed
local CAST = { pick = nil }
-- b112 (Interact i203; the user, 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"): the two open cells
-- press the game's button only while the capture can keep its window dark (WC.roomWindowOk: the proof there, the app here, no fight). Else
-- the tap takes the controller without the window ("touch"), as an old client's did. In a fight the window stood on the top screen until
-- the app's ENTER, and again after the fight. CAST.arm = these two cells alone, for the fight's edges (no row rebuild there)
CAST.win = {}
function CAST.target(key)
    if fightNow or (type(WC.roomWindowOk) == "function" and not WC.roomWindowOk()) then return nil end
    if key == "open" then return not faceUp("SpellBookFrame") and _G[MICRO_BOOK] or nil end      -- b21: a closed window's face keeps its flag
    return not faceUp("TalentsFrame") and _G[MICRO_TALENTS] or nil
end
function CAST.arm()
    if InCombatLockdown() then return end
    for key, btn in pairs(CAST.win) do
        local cb = CAST.target(key)
        if type(cb) ~= "table" then cb = nil end
        pcall(function() btn:SetAttribute("type", cb and "click" or nil); btn:SetAttribute("clickbutton", cb) end)
    end
end
WC.roomArms = type(WC.roomArms) == "table" and WC.roomArms or {}
WC.roomArms[#WC.roomArms + 1] = CAST.arm
local secureRowOk = type(pad) == "table" and type(pad.secureRow) == "function"
local onCell
local function cellInit(btn, col)
    local key = colKey[col]
    local cb = nil
    if key == "open" or key == "topen" then
        CAST.win[key] = btn
        cb = CAST.target(key)                                             -- b112
    elseif key == "close" then
        -- b13: in a fight the room's way out is Interact's leave (B through the router, or the app's tap on its leave cell): ours is idle
        if not fightNow and ctl.on and ctl.via == "button" and windowShown() then cb = _G[CLOSE_BUTTON] end
    end
    if type(cb) ~= "table" then cb = nil end
    btn:SetAttribute("type", cb and "click" or nil)
    btn:SetAttribute("clickbutton", cb)
end
refreshCells = function()
    if secureRowOk then pcall(pad.secureRow, "spells", CELLS, cellInit, function(col) onCell(col) end, { onPress = true }) end
end
if type(pad) == "table" and type(pad.slotFor) == "function" and (secureRowOk or type(pad.op) == "function") then
    for _, k in ipairs(FIXED_KEYS) do
        local c = pad.slotFor(NS, k)
        if c then colKey[c], fixedCols[k] = k, c end
    end
    WC.spellsGiveBackCol = fixedCols.giveback
    -- b34: "suggest" stays only as a RESERVED column key (the claim order must not shift); its "Use these" is gone (no suggestions)
    WC.spellsDpadCols = { on = fixedCols["dpad-on"], off = fixedCols["dpad-off"] }   -- b15: the D-pad home bar (padmap dpad.cols)
    WC.spellsCcCols = { on = fixedCols["cc-on"], off = fixedCols["cc-off"] }           -- b17: combat controls (padmap face.ccCols)
    -- Home's Settings room: START ATTACK ON CAST on / off (the user 2026-10-01); two columns, so a repeat is harmless (PadMap acts)
    WC.spellsAttackCols = { on = fixedCols["sa-on"], off = fixedCols["sa-off"] }
    -- the room's way in and out, for the app (SpellbookView.enterRoom / leaveRoom): the spells doc carries them as `win`
    WC.spellsWinCols = { open = fixedCols.open, close = fixedCols.close, topen = fixedCols.topen, croom = fixedCols.croom, back = fixedCols.suggest,
                         bfon = fixedCols["bf-on"], bfoff = fixedCols["bf-off"] }
    for g = 0, V_GROUPS - 1 do WC.spellsWinCols["vb" .. g] = fixedCols["vb" .. g] end      -- b38: the two taps' columns
    for k = 0, V_PER - 1 do WC.spellsWinCols["vo" .. k] = fixedCols["vo" .. k] end
    -- issue 695: the Cast pick's column and the cast cell's column on "tcast" (none = an older core: the app shows no Cast)
    if type(WC.touchCastBookCol) == "number" then WC.spellsWinCols.cast, WC.spellsWinCols.tc = fixedCols.suggest, WC.touchCastBookCol end
    local function handle(key)
        if key == nil then report("pad-unknown") return end
        -- b113: the app's word right before a room's own way in = entered again after a loot or NPC window
        local back = false
        if key == "open" or key == "topen" or key == "croom" then back = CAST.pick ~= nil and GetTime() - CAST.pick <= V_PICK_S; CAST.pick = nil end
        -- OPEN (the Spellbook / Talents face): the secure click has opened the window (its OnShow took the controller as the window's);
        -- the cell did nothing when that face already showed: the hold is taken now; no window at all (an old client): the touch hold
        if key == "open" or key == "topen" then
            local pg = key == "topen" and "talents" or "book"
            if ctl.croom then                                            -- b17: the Spellbook room replaces the Controller room
                if ctl.ctrlTab and type(WC.padTabCtl) == "table" then pcall(WC.padTabCtl.leave) end
                ctl.croom, ctl.ctrlTab = false, false
            end
            if ctl.on then if ctl.via == "touch" and windowShown() then toWindow() end; setPage(pg); report("open-" .. pg)
            elseif windowShown() then take("button", pg ~= "book" and pg or nil)
            else take("touch", pg ~= "book" and pg or nil) end
            local was = back and ctl.was and not ctl.was.croom and ctl.was.pg == pg and ctl.was or nil
            if ctl.on or not was then ctl.was = nil end
            if was and ctl.on and ctl.pg == pg then                      -- b113: back on the spell / talent, not on the tab row
                if pg == "book" then ctl.onTabs = was.onTabs; clamp(); report("open-back")
                elseif type(WC.talentsCtl) == "table" and type(WC.talentsCtl.back) == "function" then pcall(WC.talentsCtl.back) end
            end
            if refreshCells then refreshCells() end
            return
        end
        -- CLOSE: the secure click has closed the window (when Spells held it); its post-click lets go "closed" at once, before the hide's
        -- frame-later check (which would say B). Not Spells' window, or no window: only our own guest is let go (the "free again" self-heal).
        if key == "close" then
            if fightNow then report("close-fight-leave") return end       -- b13: Interact's leave does it in a fight; never a second close
            WC.spellsRoom.close()
            return
        end
        -- Home's B shrank the big controller out of a fight: A / X / Y back to the game's (a no-action note; idempotent, refused in combat)
        if key == "croom" then enterCroom(back) return end                    -- b17: the CONTROLLER ROOM (Home's bar, Chat's old place)
        if key == "cc-on" or key == "cc-off" then                       -- b17: combat controls on / off (refused in a fight; idempotent)
            if type(WC.padMap) == "table" and type(WC.padMap.setCombat) == "function" then pcall(WC.padMap.setCombat, key == "cc-on") end
            return
        end
        if key == "dpad-on" or key == "dpad-off" then                   -- b15: the D-pad home bar on / off (refused in a fight; idempotent)
            if type(WC.padMap) == "table" and type(WC.padMap.dpadBar) == "function" then pcall(WC.padMap.dpadBar, key == "dpad-on") end
            return
        end
        if key == "suggest" then CAST.pick = GetTime() return end         -- b34: retired; issue 695: the Cast pick (see CAST)
        -- b38: a spell by two taps: the group (a pick, fresh for V_PICK_S), then the offset = the spell's number
        if type(key) == "string" and key:match("^vb%d+$") then VIDX.pick = { g = tonumber(key:sub(3)), at = GetTime() } return end
        if type(key) == "string" and key:match("^vo%d+$") then
            local p = VIDX.pick
            VIDX.pick = nil
            -- b45 (the user, via tracking: "a FINGER must be able to pick a form"): the pad's 40 columns are all taken, so while the Bind box
            -- waits (it covers the book: no spell's two taps can come) a LONE offset tap - no fresh group pick before it - is the box's
            -- form row: vo0 = the caster (the class icon), vo<k> = the k-th form in the game's order (Select's cycle, by touch)
            if (not p or GetTime() - p.at > V_PICK_S) and ctl.mode == "bind" and ctl.bind and type(WC.padMap) == "table"
                and type(WC.padMap.forms) == "function" then
                local okf, list = pcall(WC.padMap.forms)
                local k = tonumber(key:sub(3))
                if okf and type(list) == "table" and k and (k == 0 or list[k]) then
                    ctl.bindForm = k == 0 and 0 or list[k].id
                    report("bind-form")
                end
                return
            end
            if not p or GetTime() - p.at > V_PICK_S then report("pad-no-group") return end
            local id = VIDX.byIdx[p.g * V_PER + tonumber(key:sub(3))]
            if id == nil then report("pad-unknown") return end
            key = id                                                     -- on as that spell's own tap
        end
        if key == "bf-on" or key == "bf-off" then                       -- b37: the Bind box's Normal / In combat by touch
            if ctl.mode == "bind" and ctl.bind then ctl.bind.fight = (key == "bf-on") or nil; ctl.bind.cb, ctl.bind.cbf, ctl.bind.cbp, ctl.bind.party = nil, nil, nil, nil; report("bind-fight") end   -- b56: off the Cast bar tab; b71: off Party mode
            return
        end
        if key == "giveback" then
            if type(WC.padMap) == "table" and type(WC.padMap.giveBack) == "function" then pcall(WC.padMap.giveBack) end
            return
        end
        if key == "sa-on" or key == "sa-off" then
            if type(WC.padMap) == "table" and type(WC.padMap.setAttack) == "function" then pcall(WC.padMap.setAttack, key == "sa-on") end
            return
        end
        -- a spell: Bind by touch. The controller is taken for the press if the room does not hold it yet.
        if type(key) ~= "number" then report("pad-unknown") return end
        -- issue 695: a fresh Cast pick before this spell's taps: arm the cast cell with it (a known, non-passive spell of the player's own)
        local castPick = CAST.pick
        CAST.pick = nil
        if castPick and GetTime() - castPick <= V_PICK_S then
            if fightNow or TB(function() return InCombatLockdown() end) then report("cast-combat") return end
            if type(WC.touchCastArm) ~= "function" then report("cast-no-cell") return end
            for _, t in ipairs(clamp()) do
                for _, e in ipairs(t.list) do
                    local m = nil
                    if (e.a or e.id) == key or e.id == key then m = e end
                    if not m and e.ranks then for _, r in ipairs(e.ranks) do if (r.a or r.id) == key or r.id == key then m = r end end end
                    if m then
                        if m.pet or not bindable(m) or type(m.id) ~= "number" then report("cast-not-castable") return end
                        local okA, armed = pcall(WC.touchCastArm, m.id)
                        report((okA and armed) and "cast-armed" or "cast-not-armed")
                        return
                    end
                end
            end
            report("cast-not-in-book")
            return
        end
        -- b53: the Spellbook's "Cast bar" picked the castbar row's pick cell just before (its fresh pick): on or off the cast bar (ActionBar cb1)
        if type(WC.castBarWants) == "function" and WC.castBarWants() then pcall(WC.castBarSpell, key) return end
        -- b51: Home's rank-up prompt picked padtab 38 just before (its fresh pick): that spell's lower copies become it (PadMap m143)
        if type(WC.rankUpWants) == "function" and WC.rankUpWants() then pcall(WC.rankUpSpell, key) return end
        -- b46: Settings' Smart buffs picked "add" / "add or" / "take out" just before (its fresh pick): the spell goes there, nothing else
        if type(WC.smartYWants) == "function" and WC.smartYWants() then pcall(WC.smartYSpell, key) return end
        -- while the CONTROLLER TAB is open (the pad owner's YES: the same column), the spell goes onto the tab's chosen button
        if ctl.ctrlTab and type(WC.padTabCtl) == "table" then
            pcall(WC.padTabCtl.touchSpell, key)                -- by touch: no controller needed
            return
        end
        local T = clamp()
        local function hit(x) return x and ((x.a or x.id) == key or x.id == key) end
        for ti, t in ipairs(T) do
            for li, e in ipairs(t.list) do
                local m = hit(e) and e or nil
                if not m and e.ranks then for _, r in ipairs(e.ranks) do if hit(r) then m = r end end end   -- b23: a rank the picker showed
                if m then
                    if not ctl.on and not take("touch") then return end
                    ctl.tab, ctl.onTabs = ti, false
                    ctl.page, ctl.idx = placeOf(t, li)
                    ctl.rkSlot = (m ~= e) and m.slot or nil
                    if startBind(m) then backFor(true) end
                    return
                end
            end
        end
        report("pad-not-in-book")
    end
    onCell = function(col) handle(colKey[col]) end
    WC._spellsBookKey = function(key) handle(key) end                    -- b51: the harness (a key as the row would hand it)
    if secureRowOk then
        refreshCells()
    else
        pad.op("spells", NS, function(key) handle(key) end)            -- an old pad without secure rows: the plain row, as before
    end
end

-- read-only views for the Controller tab's half (PadTabCtl.lua): the set the game has ACTIVE (a trigger held), the book's spells that can go on a
-- button (the book's order, known, not passive), and a spell's book slot
WC.spellsActiveSet = function() local i = activeFromGame(); return i end
WC.spellsBindableList = function()
    local out, seen = {}, {}
    for _, t in ipairs(tabs()) do
        for _, e in ipairs(t.list) do
            local id = e.id or e.a
            if bindable(e) and id and not seen[id] then
                seen[id] = true
                -- b24: `gen` = the General tab's (line 1); b28: `prof` = the Professions tab's: the Controller room's chooser has a tab for each
                -- b63: `pet` = the Pet tab's (the chooser's Spells tab, after the class's; `slot` = its slot as it travels, 5000 + k)
                out[#out + 1] = { id = id, slot = e.vs or e.slot, gen = (t.k == 1) or nil, prof = (t.k == (WC.SPELLS_PROF_LINE or 100)) or nil,
                                  pet = e.pet or nil }
            end
        end
    end
    return out
end
WC.spellsBookSlotOf = function(id)
    for _, e in ipairs(WC.spellsBindableList()) do if e.id == id then return e.slot end end
end

-- THE CONTROLLER TAB BY TOUCH: the pad owner's YES (2026-09-30): its codes ride the `talents` row, columns 11-39 (code k = column - 11):
--   0-3 show set 1-4, 4-11 choose button 1-8, 12-14 the bar's page 1-3 (picks); 15 clear, 16-26 command 1-11 (ONE action each, after the room's
--   own box); 27 the tab opened by touch, 28 the tab left by touch (picks)
WC.padTabTouch = function(k)
    local pt = WC.padTabCtl
    if type(k) ~= "number" or type(pt) ~= "table" then return false end
    if k == 27 then
        -- the controller is taken if it can be; TOUCH works without it (the user 2026-09-30: assigning failed while another room kept the
        -- controller): the tab's picks and its ONE actions are the game's cursor road, they never needed the controller
        local held = ctl.on or take("touch")
        if held and ctl.pg ~= "book" then setPage("book") end
        -- the tab lit with the cursor ON it (item 19: the selected tab is where the cursor starts); Down enters its page. Its state is sent
        -- at once, so the app shows the very button the addon would change.
        if not ctl.ctrlTab then
            ctl.ctrlTab, ctl.onTabs = true, true
            if type(pt.sync) == "function" then pcall(pt.sync) end
        end
        report(held and "ctrl-touch" or "ctrl-touch-nopad")
        return true
    end
    if k == 28 then
        if ctl.keep then ctl.keep = false; if type(pt.keepMode) == "function" then pcall(pt.keepMode, false) end end   -- b36
        if ctl.ctrlTab then pcall(pt.leave); ctl.ctrlTab = false; report("ctrl-left") end
        return true
    end
    if not ctl.ctrlTab then return false end                 -- picks and actions count only on the open tab
    if k <= 3 then pt.touchSet(k + 1)
    elseif k <= 11 then pt.touchPos(k - 3)
    elseif k <= 14 then pt.touchPage(k - 11)
    elseif k == 15 then pt.touchClear()
    elseif k <= 26 then pt.touchCommand(k - 15)
    else return false end
    return true
end

-- b22 THE PADTAB ROW (the pad owner's YES 2026-10-07, Quests): the Controller room's tabs and Move by touch. A PLAIN row: it fires on the
-- press and runs insecure code, so column 4 (place / swap: ONE game action) is refused in a fight with an ack (PadMap.move answers
-- "combat"); 0-3 and 5 only move the room's own state; an unused column, or a tap while the room is not open, answers a refusal and does
-- nothing.   0-2 show the tab WoW Defaults / DS / In combat, 3 pick up the chosen button (Move), 4 PLACE / SWAP on the chosen button,
-- 5 put the carried button back
local PADTAB = {
    [0] = function(pt) pt.touchTab(1) end, [1] = function(pt) pt.touchTab(2) end, [2] = function(pt) pt.touchTab(3) end,
    [3] = function(pt) pt.touchCarry() end, [4] = function(pt) pt.touchPlace() end, [5] = function(pt) pt.touchCancel() end,
    -- b26: the "extra" row's page picks (one-shot, the same touch): entries from 0 / 40 / 80
    [6] = function(pt) pt.touchExtraPage(0) end, [7] = function(pt) pt.touchExtraPage(40) end, [8] = function(pt) pt.touchExtraPage(80) end,
    -- b27: LB, tapped by the app (LB is the game's Ctrl on this device: the capture never hears it; PadTabCtl p13)
    [9] = function(pt) pt.touchShoulder(-1) end,
    -- b29: the 4th tab, the SPELL RADIAL (PadTabCtl p16; the pad owner's YES 2026-10-07: "padtab col 10 = the 4th tab"; 11-39 refused)
    [10] = function(pt) pt.touchTab(4) end,
    -- b31: the clean-up (PadTabCtl p19 / PadMap m41 S1): 11 its list, 12 the run after the app's box (13-39 refused)
    [11] = function(pt) pt.touchCleanList() end, [12] = function(pt) pt.touchCleanRun() end,
    -- b32: 13 the shared DS macros' run (PadTabCtl p21 / PadMap m42; 14-39 refused)
    [13] = function(pt) pt.touchSharedRun() end,
    -- b41 (f-combat-forms, PadTabCtl p29): 15 the In combat tab's Caster, 16-25 its forms in the game's order (a pick; 14 is b35's)
    [15] = function(pt) if type(pt.touchForm) == "function" then pt.touchForm(0) end end,
}
for k = 1, 10 do PADTAB[15 + k] = function(pt) if type(pt.touchForm) == "function" then pt.touchForm(k) end end end
-- b47 PARTY MODE (PadTabCtl p33; PARTY_BUILD.md 2.3, the lead's contract): 26 the 5th tab (Party mode), 27-36 pick party slot k = col - 26
-- (1 a, 2 x, 3 yc, 4 touch, 5 zla, 6 zlx, 7 zly, 8 zra, 9 zrx, 10 zry; a no-action pick, fresh 2 s), 37 ONE action: the picked slot's
-- no-spell value (Empty; Inspect for yc; Target for touch). A spell for it = the spells row's two taps (it reaches pt.touchSpell). 38 the rank-up pick (b51), 39 the one-shot pick (b52; b61: Smart Range's codes 0-4 unused)
PADTAB[26] = function(pt) pt.touchTab(5) end
for k = 1, 10 do PADTAB[26 + k] = function(pt) if type(pt.touchPartySlot) == "function" then pt.touchPartySlot(k) end end end
PADTAB[37] = function(pt) if type(pt.touchPartyNone) == "function" then pt.touchPartyNone() end end
-- b71 THE SECOND PAGE OF ONE-SHOT CODES (padtab 39, then 38, then N; 39's own codes are all taken): 1 Party mode's bar (the room open),
-- 2 / 3 Bar in Party mode on / off (any time), 4 / 5 the Bind box's Party mode situation: its controller / its bar (the box waiting)
local P2 = {}
P2[1] = function(pt) if ctl.croom and type(pt.touchCbPartyOpen) == "function" then pt.touchCbPartyOpen() end end
P2[2] = function(pt)
    if type(WC.castBarPartyShow) == "function" then pcall(WC.castBarPartyShow, true) end
    if type(pt.touchCbPShow) == "function" then pt.touchCbPShow() end
    if ctl.mode == "bind" and ctl.bind and ctl.bind.cbp then report("bind-cb-pshow") end
end
P2[3] = function(pt)
    if type(WC.castBarPartyShow) == "function" then pcall(WC.castBarPartyShow, false) end
    if type(pt.touchCbPShow) == "function" then pt.touchCbPShow() end
    if ctl.mode == "bind" and ctl.bind and ctl.bind.cbp then report("bind-cb-pshow") end
end
P2[4] = function()
    if ctl.mode == "bind" and ctl.bind then
        ctl.bind.party, ctl.bind.cb, ctl.bind.cbf, ctl.bind.cbp, ctl.bind.fight = true, nil, nil, nil, nil; report("bind-party")
    end
end
P2[5] = function()
    if ctl.mode == "bind" and ctl.bind and (not ctl.bind.mac or UNDO.macCbOk()) and type(WC.castBar) == "table" then
        ctl.bind.party, ctl.bind.cb, ctl.bind.cbp, ctl.bind.cbf, ctl.bind.fight = true, true, true, nil, nil
        ctl.bind.cbSlot = ctl.bind.cbSlot or 1; report("bind-cb")
    end
end
-- b72: the chooser's tabs by touch (6-10 = PadTabCtl's CTABS 1-5), the Spellbook room's tabs by touch (11-34 lines 1-24, 35 the
-- Professions tab, 36 the Pet tab): the same state the controller's own presses move
for k = 1, 5 do
    P2[5 + k] = function(pt) if ctl.croom and type(pt.touchChooserTab) == "function" then pt.touchChooserTab(k) end end
end
local function touchBookTab(line)
    if not ctl.on or ctl.croom or ctl.ctrlTab or ctl.pg ~= "book" or ctl.mode ~= "book" then return end
    local T = clamp()
    for ti, t in ipairs(T) do
        if t.k == line then
            ctl.tab, ctl.page, ctl.idx, ctl.onTabs, ctl.rkSlot = ti, 1, 1, true, nil
            report("touch-tab")
            return
        end
    end
end
for k = 1, 24 do P2[10 + k] = function() touchBookTab(k) end end
P2[35] = function() touchBookTab(WC.SPELLS_PROF_LINE or 100) end
P2[36] = function() touchBookTab(WC.SPELLS_PET_LINE or 101) end
-- b73 THE THIRD PAGE (PadTabCtl p58): 37 after the second page's pick = the third page's pick (fresh 2 s); its next column is the code:
-- 0-3 the macro page (0 / 40 / 80 / 120), 4-8 Extra's category 1-5 (the room open)
local P3 = {}
P2[37] = function() P2.p3 = GetTime() end
for k = 0, 3 do P3[k] = function(pt) if ctl.croom and type(pt.touchMacroPage) == "function" then pt.touchMacroPage(40 * k) end end end
for k = 1, 5 do P3[3 + k] = function(pt) if ctl.croom and type(pt.touchFold) == "function" then pt.touchFold(k) end end end
-- b74 THE STICKY REALM'S QUESTION (Safety k10): 9 = a new character, 10-19 = the padmap's who.pk 1-10 (any room, no controller; Safety
-- refuses it in a fight, before the login or when nothing is asked)
P3[9] = function() if type(WC.charKeyPick) == "function" then pcall(WC.charKeyPick, 0) end end
for k = 1, 10 do P3[9 + k] = function() if type(WC.charKeyPick) == "function" then pcall(WC.charKeyPick, k) end end end
-- b74 (PadMap m178): the DS toolbar's mirror bit off / on (b76: codes 20 / 21; were 9 / 10) (movable Home's swap: D-pad Left = the map); no room, no controller needed
for k = 0, 1 do P3[20 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.dpadMirror) == "function" then pcall(pm.dpadMirror, k == 1) end end end
-- b75 (PadMap m179): the top-screen combat bar's flag off / on (b76: codes 22 / 23; were 11 / 12) (ActionBar nbar7's Wings); no room, no controller needed
for k = 0, 1 do P3[22 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.combatTop) == "function" then pcall(pm.combatTop, k == 1) end end end
-- b77 (PadMap m187): "Cast bar in fights" Bottom screen / Top screen for this character, codes 24 / 25 (ActionBar nbar13, Hub hub76); no room, no controller needed
for k = 0, 1 do P3[24 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.combatCastTop) == "function" then pcall(pm.combatCastTop, k == 1) end end end
-- b78 (PadMap m190): the swing line with our top cast bar off / on for this character, codes 26 / 27 (ActionBar nbar18); no room, no controller needed
for k = 0, 1 do P3[26 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.combatCastSwing) == "function" then pcall(pm.combatCastSwing, k == 1) end end end
-- b79 (PadMap m190, PadTabCtl p60): the Controller room's "Hold spell" button by touch, code 28 = its hold chooser (b80: was 26, feat/top-castbar's swing off) (as Y there)
P3[28] = function(pt) if type(pt) == "table" and type(pt.holdOpen) == "function" then pcall(pt.holdOpen) end end
-- b82 (PadMap m194): the hold time, codes 29 / 30 / 31 = Short / Normal / Long (2 / 3 / 4 looks of the hold clock); no room, no
-- controller needed (the clock takes it out of combat; a fight: at its end)
for k = 0, 2 do P3[29 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.holdTicks) == "function" then pcall(pm.holdTicks, 2 + k) end end end
-- b85 (PadMap m198): Edit Home's top-screen preview, codes 32-39 = none / In combat's three / Party mode's four (display only, in memory
-- only, refused in a fight); no room, no controller needed
for k = 0, 7 do P3[32 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.editPreview) == "function" then pcall(pm.editPreview, 32 + k) end end end
-- b86 THE FOURTH PAGE (PadMap m199, single screen mode): 0 after the second page's pick = the fourth page's pick (fresh 2 s); its next
-- column is the code: 0 / 1 = the app's single screen mode off / on (WC.padMap.singleSet: in memory only, display only); no room, no
-- controller needed (the codes' table lives on P2: no new local in this chunk)
P2.P4 = {}
P2[0] = function() P2.p4 = GetTime() end
for k = 0, 1 do P2.P4[k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.singleSet) == "function" then pcall(pm.singleSet, k == 1) end end end
-- b87 (PadMap m202, the int/1533 review): the app's session bump after a SHORT hold fire, 0-3 steps of 34 ms (WC.padMap.holdBump:
-- in memory only, display only - our ring fills to the launcher's own fire point); no room, no controller needed. b88 THE int/1533
-- REVIEW, ROUND 2: codes 11-14 (b87's 2-5): a swallowed fourth-page pick (TapPad's 0.25 s repeat guard: a column-0 tab touch just
-- before the batch's 0) leaves 39, 38, code for the SECOND page - its 2 / 3 turn and save Bar in Party mode, its 11-14 are the
-- Spellbook room's tab touches (touchBookTab: nothing unless that room is on its book, never in the Controller room)
for k = 0, 3 do P2.P4[11 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.holdBump) == "function" then pcall(pm.holdBump, k) end end end
-- b91 A RADIAL'S CHOSEN ICON (Radial q10; the user: "My spell radials show books instead of the picked spell icon on the action bars and tap
-- to cast"): codes 16-21 = radial 1-6's icon; the next six padtab taps are its file id, base 16, most significant first - the 1st, 3rd and
-- 5th digit on columns 0-15, the 2nd, 4th and 6th on 16-31 (no two taps on one column: TapPad's repeat guard), each within 2 s of the last
-- (a late or foreign tap ends it, and is its own). Display only (our saved table), no room, no controller. A swallowed page pick leaves
-- 39, 38, 16-21 for the SECOND page: the Spellbook room's tab touches (nothing outside that room on its book). The state lives on P2.
for k = 1, 6 do P2.P4[15 + k] = function() P2.dig = { r = k, v = 0, n = 0, at = GetTime() } end end
function P2.digit(col)
    local d = P2.dig
    if not d then return false end
    local lo = (d.n % 2 == 0) and 0 or 16
    if GetTime() - d.at > 2 or type(col) ~= "number" or col < lo or col > lo + 15 then P2.dig = nil return false end
    d.v, d.n, d.at = d.v * 16 + (col - lo), d.n + 1, GetTime()
    if d.fsg and d.n == d.need then                                   -- b94 / b95: Smart Graphics' value (its digits: b95's presets four)
        P2.dig = nil
        local fs = WC.fsg
        if type(fs) == "table" and type(fs.cmd) == "function" then pcall(fs.cmd, d.fsg, d.v) end
        return true
    end
    if d.n == 6 then
        P2.dig = nil
        local sr = WC.spellRadial
        local ok = type(sr) == "table" and type(sr.setIcon) == "function" and select(2, pcall(sr.setIcon, d.r, d.v)) == true
        WC.send(WC.encode({ type = "padack", v = BV, op = "ricon", ok = ok and true or false, r = d.r, i = d.v }))
        WC.push()
    end
    return true
end
-- b91 SINGLE SCREEN MODE'S LAYOUT EDITOR (PadMap m210): codes 22-27 pick one of the Wings' six values for single screen mode (the app's
-- SingleLayout.wingsWire: Home layout's spread / lift / scale, then Combat layout's); the NEXT padtab column (fresh 2 s) is the value
-- 0-39 (20 = the add-on's own place) - WC.padMap.wingsSet, in memory only, display only; no room, no controller needed. A swallowed pick
-- leaves 39, 38, code: the second page's 22-27 are the Spellbook room's tab touches (nothing outside that room)
-- (int/1549: 22-27, were 20-25 on feat/single-layout-editor - fix/radial-icons' codes 16-21 above took 20 / 21)
for k = 0, 5 do P2.P4[22 + k] = function() P2.p4w = { f = k + 1, at = GetTime() } end end
-- b93 THE WINGS' FADE (PadMap m215; the user, 2026-12-01: "When a menu opens the Wings fade out, not lift"): code 28 picks it, the NEXT
-- padtab column (fresh 2 s) is the value - 1 = a menu of the app's is up over the game (ActionBar nbar40 fades our Wings out), 0 = none.
-- WC.padMap.menuFade, in memory only, display only, single screen mode only; no room, no controller. A swallowed pick leaves 39, 38, 28
-- for the second page: its 28 is the Spellbook room's tab touch (nothing outside that room)
P2.P4[28] = function() P2.p4f = GetTime() end
-- b94 SMART GRAPHICS' MENU (Hub hub90, WC.fsg.cmd; the user, 2026-12-02: "the main one for now is enabling the smart mode, setting a FPS
-- target and render scale minimum"): the app's Settings > Performance block for Forever Smart Graphics. 29 = smart mode, the NEXT padtab
-- column (fresh 2 s) 0 off / 1 on; 30 / 31 = the FPS target (20-240) / the lowest render scale in % (33-100), the next TWO columns its
-- value in base 16, most significant first - the first digit on columns 0-15, the second on 16-31 (never one column twice in a row:
-- TapPad's repeat guard), each within 2 s of the last (P2.dig, the radial icons' reader, with its own count and owner); 32 = Find my
-- best settings, the next column 0 start / 1 finish / 2 stop (test builds); 33 = save this place's Smart Graphics data as a city
-- profile (test builds; nothing follows). Smart Graphics does every graphics write through its own functions; this file writes none.
-- No room, no controller. A swallowed page pick leaves 39, 38, 29-33 for the second page: the Spellbook room's tab touches (nothing
-- outside that room on its book)
P2.P4[29] = function() P2.p4g = { op = "mode", at = GetTime() } end
-- b95 (Hub hub91, feat/fsg-presets): 30 / 31 = the Open world / City preset, the next FOUR columns (the target fps and the lowest render %,
-- two base-16 digits each, first digit of each pair on 0-15, second on 16-31) - WC.fsg.cmd("ow" / "city", target * 256 + floor);
-- 32 = Measure this spot (test builds), the next column 0 stop / 1 start / 2 start with frame generation on; 33 maps nothing now
P2.P4[30] = function() P2.dig = { r = 0, v = 0, n = 0, at = GetTime(), need = 4, fsg = "ow" } end
P2.P4[31] = function() P2.dig = { r = 0, v = 0, n = 0, at = GetTime(), need = 4, fsg = "city" } end
P2.P4[32] = function() P2.p4g = { op = "measure", at = GetTime() } end
-- b96 THE CHOOSER'S SIXTH TAB BY TOUCH (PadTabCtl p67, feat/wheel-game-windows: Mounts became a tab of its own, so CTABS has six; the
-- second page's 6-10 hold tabs 1-5 and 11-34 the Spellbook room's): code 34 = PadTabCtl's CTABS[6] (the room open); a swallowed page
-- pick leaves 39, 38, 34 for the second page: the Spellbook room's tab touch (nothing outside that room on its book)
P2.P4[34] = function(pt) if ctl.croom and type(pt) == "table" and type(pt.touchChooserTab) == "function" then pt.touchChooserTab(6) end end
-- b102 A FINGER'S BIND (PadTabCtl p69; the user, 2026-12-07: "when opening controller binds, and selecting bind, the D pad seems to not
-- move over to the side of the window to move around the binds selection"): code 2 = the room's chooser on the cursor's button (its
-- A, pt.chooseOpen), so the controller walks the very chooser the finger opened. The room held only; no game action
P2.P4[2] = function(pt) if ctl.croom and type(pt) == "table" and type(pt.chooseOpen) == "function" then pt.chooseOpen() end end
-- b103 (PadTabCtl p70): codes 3-5 = a finger on the chooser's General section k (CG.GCATS: General, Professions, Mounts) folds /
-- opens it, the controller's list too. The room held only; no game action
for k = 0, 2 do P2.P4[3 + k] = function(pt) if ctl.croom and type(pt) == "table" and type(pt.touchGenFold) == "function" then pt.touchGenFold(k + 1) end end end
-- b98 COOLDOWN NUMBERS (PadMap m221, ActionBar nbar42; the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both
-- the tap to cast bar and action bar. My preference is that it hides but others may want it"): codes 35 / 36 = the app's Settings >
-- Controller > Buttons "Cooldown numbers" off / on (WC.padMap.cdNumbers: in memory only, display only; no CVar); no room, no controller.
-- A swallowed page pick leaves 39, 38, 35 / 36 for the second page: the Spellbook room's profession / pet tab touches (nothing outside
-- that room on its book)
for k = 0, 1 do P2.P4[35 + k] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.cdNumbers) == "function" then pcall(pm.cdNumbers, k == 1) end end end
-- b99 THE APP DRAWS THE TOP WINGS (PadMap m224, ActionBar nbar45; the user's pick 2026-12-05 "App draws both"): code 33 picks it, the
-- NEXT padtab column (fresh 2 s) is the value - 1 = the app's own layer draws the top screen's Wings (WC.padMap.appWings: a lease the
-- app renews, in memory only, display only; ActionBar hides its Wings' look while it holds), 0 = the add-on's Wings as before. In fights
-- too (no game action, nothing protected). A swallowed page pick leaves 39, 38, 33 for the second page: the Spellbook room's tab touch
-- (nothing outside that room on its book)
P2.P4[33] = function() P2.p4a = GetTime() end
-- b101 BUTTON MODES (PadMap m226, PadTabCtl p68; the user, 2026-12-06: "I want to set eat main button to trigger on tap or release like
-- with the jump, I want an option to change hold to cast to be double tap to cast and then a option to set the hold or double tap gap
-- time. Each of these settings should be on the button menu on the right in the controller menu for each button"): code 37 picks it, the
-- NEXT padtab column (fresh 2 s) is the value for the room's chosen button on the tab on show (WC.padTabCtl.holdMode -> WC.padMap.holdMode:
-- 1 / 2 its main action On release / On press, 3 / 4 its second action on a Hold / a Double tap, 5-9 the hold's looks 2-6, 10-19 the double
-- tap's window). Out of combat only (padack "holdmode" says why not); our own saved data only: no CVar, binding or macro. A swallowed
-- page pick leaves 39, 38, 37 for the second page: the Spellbook room's tab touch (nothing outside that room on its book)
P2.P4[37] = function() P2.p4m = GetTime() end
-- feat/button-modes THE LT / RT PROBE (TEST BUILDS ONLY; the user's pick 2026-12-07: "Probe it on the Thor first"): code 38 = PadMap's
-- read-only probe (WC.padMap.ltrtProbe: 60 s of "WCPROBE LTRT" log lines, non-saving overrides cleared at its end). Only the app's
-- test build sends it (LtRtProbe.kt); nothing written: no CVar, saved binding or macro
P2.P4[38] = function() local pm = WC.padMap; if type(pm) == "table" and type(pm.ltrtProbe) == "function" then pcall(pm.ltrtProbe) end end
-- b107 THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll; the user, 2026-12-08: "I think that there should be a limit on Item tooltip size,
-- where the right stick needs to take over to scroll the whole thing", then "contextual, hold the camera if the tooltip calls for it"):
-- code 39 picks it, the NEXT padtab column (fresh 2 s) 1 = a room's item tooltip is cut at the app's cap and the right stick scrolls it
-- (the app reads the stick), so the camera must not turn; 0 = let go. Interact i190's WC.tipStickHold: its stick catch, a lease the
-- app renews every 4 s (gone 10 s after the last 1). No binding, no CVar, nothing saved. No room, no controller needed. A swallowed
-- page pick leaves 39, 38, 39 for the SECOND page: nothing there (P2[39] is unset)
P2.P4[39] = function() P2.p4t = GetTime() end
-- b100 THE CAST BAR'S OWN EDITS FROM HOME (the app's CastBarArrange; the user, 2026-12-06: "The tap + add skill and hold to move a
-- skill"; the picks: "Hold, then drag to a new slot ... the two swap places. Dropping it off the bar removes it from the bar", "Out of
-- combat only"): code 15 picks it, the NEXT padtab column (fresh 2 s) is the lifted slot 1-8, the one after it (fresh 2 s) 20 = off the
-- bar (ActionBar CB.clear) or 20 + the slot it was dropped on, 21-28 (CB.move: a swap when that slot holds something, else a move).
-- The out-of-combat bar only (no layer); ActionBar answers with its castbarack and sends the bar again; a fight's edit waits in its
-- queue as the room's always did (the app refuses in a fight itself). Nothing written but the bar's own store: no CVar, binding or
-- macro. No room, no controller. A late or foreign column ends it and is its own. A swallowed page pick leaves 39, 38, 15 for the
-- second page: the Spellbook room's tab touch (nothing outside that room on its book), then plain padtab columns (refused: no room)
P2.P4[15] = function() P2.p4e = { at = GetTime() } end
-- b111 THE APP'S MORE BARS (ActionBar cb24, PadTabCtl p79; the user's pick "Yes, Y switches bars"): code 15 again (P2.cbEdit below),
-- its FIRST operand 25 / 26 / 27 = how many extra tap-to-cast bars the app has on, 0 / 1 / 2 (PadTabCtl's touchCbMore: Y steps among
-- those bars on the room's Out of combat bar pages); ONE operand, no second. Slots stay 1-24, so an older app (slots 1-8) never sends
-- 25-27 there. In memory only, never saved; no room, no controller needed; nothing written, no game action. Codes 7-10 stay the
-- Collections room's (the user: "Legacy gives back 4")
-- b104 THE LEGACY ROOM (feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages"): code 6
-- picks it, the NEXT padtab column (fresh 2 s) is the Legacy room's op (Talents.lua's Legacy block, WC.legacy.op): 0 open (the controller
-- taken by touch, the Legacy page; no game window), 1 close, 2-13 its actions and picks (each action ONE C_Traits call, refused in a fight),
-- 14 the test build's first-run probe (read-only "wcprobe" lines; a release app never sends it). Codes 7-10 are the Collections room's (the
-- user: "Legacy gives back 4"; the 1610 merge: its door is 7 / 8 below). A swallowed page pick leaves 39, 38, 6 for the second page:
-- the Controller room's chooser tab (nothing outside that room)
P2.P4[6] = function() P2.p4l = GetTime() end
-- b104 THE COLLECTIONS ROOM'S DOOR (the user: "Legacy gives back 4"): code 7 = the room came on the screen, 8 = it was left. Its own
-- add-on (WowCompanionCharacter, WC.collections) takes / gives back the controller; no game action. A swallowed page pick leaves
-- 39, 38, 7 / 8 for the SECOND page: the Controller room's chooser tabs (nothing outside that room)
for k = 0, 1 do P2.P4[7 + k] = function() local C = WC.collections; if type(C) == "table" then pcall(k == 0 and C.open or C.close) end end end
function P2.cbEdit(col)
    local e = P2.p4e
    if not e then return false end
    if GetTime() - e.at > 2 or type(col) ~= "number" then P2.p4e = nil return false end
    if not e.a then
        if col >= 1 and col <= 24 then e.a, e.at = col, GetTime() return true end   -- b111: a global slot (bars 2 / 3: 9-24)
        P2.p4e = nil
        if col >= 25 and col <= 27 then                                 -- b111: the app's More bars count 0-2 (one operand)
            local pt = WC.padTabCtl
            if type(pt) == "table" and type(pt.touchCbMore) == "function" then pcall(pt.touchCbMore, col - 25) end
            return true
        end
        return false
    end
    P2.p4e = nil
    -- b111: [e.a] a GLOBAL slot (1-8 bar 1, 9-16 bar 2, 17-24 bar 3): that bar's slot s, its layer (nil = bar 1, 2 / 3)
    local b, s = math.floor((e.a - 1) / 8) + 1, (e.a - 1) % 8 + 1
    local layer = b > 1 and b or nil
    if col == 30 or col == 31 then                                      -- b111: the room on that bar's page (31: its chooser too)
        local pt = WC.padTabCtl
        if not (ctl.croom and type(pt) == "table") then return true end
        if b == 1 then
            if type(pt.touchCbOpen) == "function" then pcall(pt.touchCbOpen, s) end
            if col == 31 and type(pt.chooseOpen) == "function" then pcall(pt.chooseOpen) end
        elseif type(pt.touchCbBarOpen) == "function" then pcall(pt.touchCbBarOpen, b, s, col == 31) end
        return true
    end
    if col < 20 or col > 28 then return false end
    local cb = WC.castBar
    if type(cb) ~= "table" then return true end
    if col == 20 then
        if type(cb.clear) == "function" then pcall(cb.clear, s, layer) end
    elseif type(cb.move) == "function" then pcall(cb.move, s, col - 20, layer) end
    return true
end
if type(pad) == "table" and type(pad.op) == "function" then
    pcall(pad.op, "padtab", "padtab", function(_, col)
        if P2.dig and P2.digit(col) then return end                       -- b91: a radial icon's digits
        local fn = type(col) == "number" and PADTAB[col]
        local pt = WC.padTabCtl
        -- b35 THE QUIET ENTER (the user's ruling after test20, "Both": the app re-applies a character's In-combat settings from its backup
        -- at login, out of combat, by the Controller tab's own touch picks and ONE actions): column 14 opens the tab for touch WITHOUT the
        -- room and WITHOUT taking the controller (the player keeps playing); talents code 28 leaves it as before. Refused in a fight.
        -- b51 RANK UP (PadMap m143): column 38 is the pick for the spell's two taps that follow (no room, no controller needed)
        -- b71 THE SECOND PAGE: 38 right after the one-shot pick (39) = the second page's pick (fresh 2 s); the next column is its code
        if col == 38 and type(pt) == "table" and type(pt.srWants) == "function" and pt.srWants() then
            if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
            P2.at = GetTime()
            return
        end
        if P2.p4l and GetTime() - P2.p4l <= 2 then                       -- b104: the Legacy room's op after its pick
            P2.p4l = nil
            if type(WC.legacy) == "table" and type(WC.legacy.op) == "function" then pcall(WC.legacy.op, col) end
            return
        end
        P2.p4l = nil
        if P2.p4g and GetTime() - P2.p4g.at <= 2 then                    -- b94 / b95: Smart Graphics' mode / Measure this spot value
            local g = P2.p4g
            P2.p4g = nil
            local fs = WC.fsg
            if type(fs) == "table" and type(fs.cmd) == "function" then pcall(fs.cmd, g.op, col) end
            return
        end
        P2.p4g = nil
        if P2.p4f and GetTime() - P2.p4f <= 2 then                       -- b93: the Wings' fade's value after its pick
            P2.p4f = nil
            local pm = WC.padMap
            if type(pm) == "table" and type(pm.menuFade) == "function" then pcall(pm.menuFade, col == 1) end
            return
        end
        P2.p4f = nil
        if P2.p4t and GetTime() - P2.p4t <= 2 then                       -- b107: the tooltip's stick hold after its pick
            P2.p4t = nil
            if type(WC.tipStickHold) == "function" then pcall(WC.tipStickHold, col == 1) end
            return
        end
        P2.p4t = nil
        if P2.p4a and GetTime() - P2.p4a <= 2 then                       -- b99: the app's top Wings' value after its pick
            P2.p4a = nil
            -- THE GLYPH SET (issue 699): 10 / 11 / 12 after code 33 = the app's Button glyphs (Nintendo / Xbox / PlayStation), kept by
            -- PadMap (WC.padMap.glyphSetTo; WC.padGlyphsPlain reads it); display only, nothing protected
            if col == 10 or col == 11 or col == 12 then
                local gm = WC.padMap
                if type(gm) == "table" and type(gm.glyphSetTo) == "function" then pcall(gm.glyphSetTo, col - 10) end
                return
            end
            -- b112 THE POSITIONS TOO (a player, 2026-12-22: "the orientation of the bars gets twisted b/a get swapped"): 13 / 14 = the
            -- app's ABXY location (Nintendo / Xbox), kept by PadMap (padPosTo); where the faces are drawn and the cursor's walk only
            if col == 13 or col == 14 then
                local gm = WC.padMap
                if type(gm) == "table" and type(gm.padPosTo) == "function" then pcall(gm.padPosTo, col - 13) end
                return
            end
            local pm = WC.padMap
            if type(pm) == "table" and type(pm.appWings) == "function" then pcall(pm.appWings, col == 1) end
            return
        end
        P2.p4a = nil
        if P2.p4al and GetTime() - P2.p4al.at <= 2 then                   -- b108: the skill alert's op after its side
            local w = P2.p4al.w
            P2.p4al = nil
            if type(pt) == "table" and type(pt.alertSet) == "function" then pcall(pt.alertSet, w, col) end
            return
        end
        P2.p4al = nil
        if P2.p4m and GetTime() - P2.p4m <= 2 then                       -- b101: the chosen button's setting after its pick
            P2.p4m = nil
            -- b108 THE SKILL ALERT (feat/ctl-skill-gear, PadMap m230): 20 / 21 = the side (the In combat press / its hold), the NEXT
            -- column (fresh 2 s) is the op (PadMap OV.alert.OPS)
            if col == 20 or col == 21 then P2.p4al = { w = col - 19, at = GetTime() } return end
            if col == 27 then P2.p4al = { w = 3, at = GetTime() } return end   -- b110: the In melee row's skill alert (PadMap side 3)
            -- b109 THE MELEE / RANGE SWAP (PadMap m240, PadTabCtl p75): 22 = the swap chooser on the room's chosen button (the app's
            -- Bind in melee / Bind at range); 23-26 = this character's way round (Settings > Controller): 23 the class's own, 24 In
            -- melee, 25 At range, 26 Off
            if col == 22 then
                if type(pt) == "table" and type(pt.swapOpen) == "function" then pcall(pt.swapOpen) end
                return
            end
            if col >= 23 and col <= 26 then                              -- b110: 23 On, 26 Off (24 / 25: On)
                local pm = WC.padMap
                if type(pm) == "table" and type(pm.swapWay) == "function" then pcall(pm.swapWay, col == 26 and "off" or nil) end
                return
            end
            -- b114 COMBAT BARS START (PadMap m252; Settings > Controller > Combat helpers): 28 When you attack, 29 Only in combat, for
            -- this character; no room needed. (Codes 9 / 10 of the page stay the Collections room's, so it rides 37 as 23 / 26 do)
            if col == 28 or col == 29 then
                local pm = WC.padMap
                if type(pm) == "table" and type(pm.setFightStart) == "function" then pcall(pm.setFightStart, col == 29) end
                return
            end
            if type(pt) == "table" and type(pt.holdMode) == "function" then pcall(pt.holdMode, col) end
            return
        end
        P2.p4m = nil
        if P2.p4e and P2.cbEdit(col) then return end                     -- b100: the cast bar's edit from Home (its slot, then where it went)
        if P2.p4w and GetTime() - P2.p4w.at <= 2 then                    -- b91: the Wings' value after its pick
            local w = P2.p4w
            P2.p4w = nil
            local pm = WC.padMap
            if type(pm) == "table" and type(pm.wingsSet) == "function" then pcall(pm.wingsSet, w.f, col) end
            return
        end
        P2.p4w = nil
        if P2.p4 and GetTime() - P2.p4 <= 2 then                         -- b86: the fourth page's code
            P2.p4 = nil
            local f = P2.P4[col]
            if f then pcall(f, pt) end
            return
        end
        P2.p4 = nil
        if P2.p3 and GetTime() - P2.p3 <= 2 then                         -- b73: the third page's code
            P2.p3 = nil
            local f = P3[col]
            if f then pcall(f, pt) end
            return
        end
        P2.p3 = nil
        if P2.at and GetTime() - P2.at <= 2 then
            P2.at = nil
            if col == 33 then P2.g33 = GetTime() end                     -- b112: maybe code 33 with its page's 0 swallowed: its value follows
            local f = P2[col]
            if f then pcall(f, pt) end
            return
        end
        P2.at = nil
        if col == 38 then
            if type(WC.rankUpPick) == "function" then pcall(WC.rankUpPick) end
            return
        end
        -- b52 THE ONE-SHOT PICK (PadTabCtl p46): 39 = the pick; the next column is its code (b61: Smart Range's 0-4 are gone, unused)
        if col == 39 and type(pt) == "table" and type(pt.srPick) == "function" then pcall(pt.srPick) return end
        if type(pt) == "table" and type(pt.srWants) == "function" and pt.srWants() then
            -- b55 THE CAST BAR'S PICK (ActionBar cb2): code 19 after the pick = the Spellbook's "Cast bar" pick, the spell's two taps
            -- that follow go on or off the cast bar (no room, no controller; the castbar pad row is registered only once the bar has a spell)
            if col == 19 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if type(WC.castBarPick) == "function" then pcall(WC.castBarPick) end
                return
            end
            -- b56 THE BIND BOX'S CAST BAR TAB (ActionBar cb3): 20-25 after the pick = slot 1-6 (the box waiting: its spell goes there at
            -- once; else the spell's two taps that follow do); 26 = the box's Cast bar tab (only while the box waits)
            -- b57 (ActionBar cb6, 8 slots): 27-28 after the pick = slot 7-8 (the same as 20-25; 26 stays the tab)
            -- b60 (PadTabCtl p53): 29 = the Controller room's Cast bar tab (the room open), 30 / 31 = the app's bar setting on / off
            -- b61: 32 / 33 = the app's "Pause menu: over game windows" Our wheel / Game's wheel (PadMap m161; no room needed)
            -- b63: 34 = the Macros room's lazy pad row "mac" (Spells s10 WC.macroRoom.ensure: out of combat; no room, no controller)
            if col == 34 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if type(WC.macroRoom) == "table" and type(WC.macroRoom.ensure) == "function" then pcall(WC.macroRoom.ensure) end
                return
            end
            -- b65 THE SHARED ROW (TapPad pad21): 35 = the Calendar room's row "cal" back on its place from the Macros room, its guest
            -- (WC.pad.lease("cal"): out of combat, in a fight at its end; no room, no controller). The Calendar room asks it when it
            -- comes on the screen and finds its row missing
            if col == 35 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                local pad = WC.pad
                if type(pad) == "table" and type(pad.lease) == "function" and type(pad.rows) == "table" and pad.rows.cal then pcall(pad.lease, "cal") end
                return
            end
            if col == 32 or col == 33 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if type(WC.padMap) == "table" and type(WC.padMap.startOver) == "function" then pcall(WC.padMap.startOver, col == 33 and "game" or nil) end
                return
            end
            -- b66: 36 / 37 = the app's "B: pet follow" word off / on (PadMap m165: its setting for this character AND Home with nothing
            -- of its own open; no room needed, no controller)
            -- b67 / b68 B: PET RECALL (PadMap m174; m172's attack half gone): the setting's word - 36 off, 37 on with Home free (B's rest
            -- layout too), 0 on with Home busy (the fight's give-back B only); 0 was Smart Range's (b61: unused since)
            if col == 36 or col == 37 or col == 0 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if type(WC.padMap) == "table" and type(WC.padMap.petRecall) == "function" then pcall(WC.padMap.petRecall, col ~= 36, col == 37) end
                return
            end
            -- b70 (PadTabCtl p55, ActionBar cb14): 1 = In combat > Tap to cast (the room open); 2 / 3 = the app's Show in combat on /
            -- off (any time, no room needed); 4 = the Bind box's In combat + Tap to cast tab (only while the box waits)
            if col == 1 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if ctl.croom and type(pt.touchCbFightOpen) == "function" then pcall(pt.touchCbFightOpen) end
                return
            end
            if col == 2 or col == 3 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if type(WC.castBarShow) == "function" then pcall(WC.castBarShow, col == 2) end
                if type(pt.touchCbShow) == "function" then pcall(pt.touchCbShow) end
                if ctl.mode == "bind" and ctl.bind and ctl.bind.cbf then report("bind-cb-show") end
                return
            end
            if col == 4 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if ctl.mode == "bind" and ctl.bind and (not ctl.bind.mac or UNDO.macCbOk()) and type(WC.castBar) == "table" then
                    ctl.bind.cb, ctl.bind.cbf, ctl.bind.fight = true, true, nil; ctl.bind.cbp, ctl.bind.party = nil, nil
                    ctl.bind.cbSlot = ctl.bind.cbSlot or 1; report("bind-cb")
                end
                return
            end
            if col == 29 or col == 30 or col == 31 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if col == 29 then
                    if ctl.croom and type(pt.touchCbOpen) == "function" then pcall(pt.touchCbOpen) end
                elseif type(pt.touchCbTab) == "function" then pcall(pt.touchCbTab, col == 30) end
                return
            end
            local cbSlot = (col >= 20 and col <= 25 and col - 19) or ((col == 27 or col == 28) and col - 20) or nil
            if cbSlot then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if cbSlot <= castBarSlots() and not bindToCastBar(cbSlot) and type(WC.castBarPick) == "function" then pcall(WC.castBarPick, cbSlot) end
                return
            end
            if col == 26 then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                if ctl.mode == "bind" and ctl.bind and (not ctl.bind.mac or UNDO.macCbOk()) and type(WC.castBarPick) == "function" then   -- b69: a macro too; b70: an item too
                    ctl.bind.cb, ctl.bind.cbf, ctl.bind.fight = true, nil, nil; ctl.bind.cbp, ctl.bind.party = nil, nil
                    ctl.bind.cbSlot = ctl.bind.cbSlot or 1; report("bind-cb")
                end
                return
            end
            -- b61: Smart Range's old codes 0-4 stay reserved and unused - after the pick (the room open, or the restore's keep mode)
            -- the tap only spends the pick, as before; it never becomes its plain self there (a tab change)
            if col <= 4 and (ctl.croom or (type(pt.keepOn) == "function" and pt.keepOn())) then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                return
            end
            -- b53 SEVERAL SPELL RADIALS (PadTabCtl p49): codes 5-18 after the pick = radial op code - 5 (0-5 show radial op + 1, 6 New,
            -- 7 its settings, 10 delete it, 11 / 12 the Name / Icon box opened by a finger, 13 that box done), the room open only. A lost
            -- pick lets the code tap be its plain self; a lost code lets the pick expire (2 s)
            if col >= 5 and col <= 18 and ctl.croom and type(pt.touchRadial) == "function" then
                if type(pt.srDrop) == "function" then pcall(pt.srDrop) end
                pcall(pt.touchRadial, col - 5)
                return
            end
            if type(pt.srDrop) == "function" then pcall(pt.srDrop) end    -- any other tap: the pick is spent, the tap is its own
        end
        -- b112: the Xbox positions' 14 left over from a swallowed pick (39, 38, 33, 14) is not the quiet enter; the app asks again
        if col == 14 and P2.g33 and GetTime() - P2.g33 <= 2 then P2.g33 = nil return end
        P2.g33 = nil
        if col == 14 and type(pt) == "table" then
            local fight = InCombatLockdown and InCombatLockdown()
            if not fight and not ctl.ctrlTab then
                ctl.ctrlTab, ctl.onTabs, ctl.keep = true, true, true
                if type(pt.keepMode) == "function" then pcall(pt.keepMode, true) end                  -- b36 / p25: In-combat puts only
                if type(pt.sync) == "function" then pcall(pt.sync) end
            end
            WC.send(WC.encode({ type = "padack", v = BV, op = "keep-enter", ok = not fight, why = fight and "combat" or nil }))
            WC.push()
            return
        end
        if not fn or type(pt) ~= "table" or not ctl.croom then
            WC.send(WC.encode({ type = "padack", v = BV, op = "padtab", ok = false, col = col,
                                why = fn and "room not open" or "unknown column" }))
            WC.push()
            return
        end
        pcall(fn, pt)
    end)
    -- b26 THE "extra" ROW (the pad owner's YES 2026-10-07: plain, 40 fixed columns, 44 of 48): the Controller room's Extra tab by touch, the
    -- entry = the page picked just before (padtab 6-8, REQUIRED) + the column. Every tap answers with a padack naming what was put.
    pcall(pad.op, "extra", "extra", function(_, col)
        local pt = WC.padTabCtl
        local ok, why, idx, x = false, "room not open", nil, nil
        if type(pt) == "table" and type(pt.touchExtra) == "function" and ctl.croom and type(col) == "number" then
            local okc, a, b, c, d = pcall(pt.touchExtra, col)
            if okc then ok, why, idx, x = a, b, c, d else why = "error" end
        end
        WC.send(WC.encode({ type = "padack", v = BV, op = "extra", ok = ok and true or false, col = col, why = why, idx = idx,
                            what = x and (x.key or x.id) or nil, kind = x and x.kind or nil, n = x and x.n or nil }))
        WC.push()
    end)
end

-- THE SPELLS ROOM'S PAGES for the Talents pad row (Talents.lua: column 0 open, 1 close): open the Talents page, taking the controller
-- by touch when the room does not hold it yet (as `spells` 0 does, NO game window); close = let go.
WC.spellsRoom = {
    -- `from` = "trainer": Context Menus' trainer pop-up lends the controller on Y (the user's ruling); the room's last B goes back to it
    open = function(pg, from)
        if from == "trainer" then
            if ctl.on then ctl.via = "trainer"; setPage(pg or "book"); report("from-trainer") return true end
            return take("trainer", pg)
        end
        return take("touch", pg)
    end,
    -- the room was left (by touch, or the app's self-heal "free again", Home's one rule for every room): let go of the shared capture
    -- WHATEVER our own flag says (the capture frees only its holder, so this is safe), and leave the Controller tab
    close = function()
        if ctl.on then release("closed") return end
        local cap = capture()
        if cap and type(cap.release) == "function" then pcall(cap.release, GUEST, "closed") end
        leavePage()
        report("closed-free")
    end,
    page = function() return ctl.pg end,
    -- the Talents page's door back (UI Art, AGENT_LOG 8978431): the book page, the controller kept
    setPage = function(pg) if ctl.on then setPage(pg) end end,
}

-- The feed asks for the NUMBERS of the spells it lists (Spells.lua; b38: two taps, not a column each): stable while the spell stays in
-- the book; a number let go waits V_QUARANTINE s before another spell gets it (a document still on its way never reaches a new spell)
function WC.spellsPadNumbers(ids)
    local now = GetTime()
    local present = {}
    for _, id in ipairs(ids) do present[id] = true end
    for id, v in pairs(VIDX.byId) do
        if not present[id] then VIDX.byId[id] = nil; VIDX.byIdx[v] = nil; VIDX.freedAt[v] = now end
    end
    local out = {}
    for _, id in ipairs(ids) do
        local v = VIDX.byId[id]
        if v == nil then
            for i = 0, V_MAX - 1 do
                if VIDX.byIdx[i] == nil and (not VIDX.freedAt[i] or now - VIDX.freedAt[i] > V_QUARANTINE) then
                    v = i; VIDX.byId[id], VIDX.byIdx[i], VIDX.freedAt[i] = i, id, nil
                    break
                end
            end
        end
        out[id] = v
    end
    return out
end

-- for the harness
WC._spellsBook = { ctl = ctl, press = function(k) onPress(k) end, hw = UNDO.hw, take = take, release = release, tabs = tabs, colKey = colKey,
                   storageFor = storageFor, hook = hookBook, bindPress = function(k) return bindPress(k) end, startBind = startBind, setPage = function(pg) setPage(pg) end }

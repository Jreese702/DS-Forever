-- WowCompanionSpells / PadMap.lua
-- The Spellbook's CONTROLLER TAB, its data and actions: what is on every controller button, and putting a spell or a game command there.
--
-- USER RULINGS (2026-09-30, relayed by tracking): "I want to add a tab to the spell book for Controller based inputs to bind"; "Pick a button,
-- then what goes on it"; "I was actually meaning for buttons like jump or interact or any of those kinds of special commands that aren't spells";
-- commands "As small macros the companion makes". Tracking: show clearly that a macro uses one of the user's macro slots; ask before replacing.
--
-- WHAT THE GAME ALLOWS (read in its code, blizzard_gamepadactionbars): the eight controller buttons press the ACTIVE bar's button, i.e. a storage
-- SLOT holding a spell, an item or a macro. The base set's four face buttons are the game's FIXED ones ("NonBindable": X Interact, Y Inspect,
-- B Back, A Jump): shown, never changed. A command reaches a button only as a MACRO; movement, jump, camera and auto-run cannot be macros, so they
-- are not offered. The commands' names are the game's own key-binding words (BINDING_NAME_*), read at run time.
--
-- ACTIONS, each out of combat only, each the game's own cursor road (the one Book.lua's Bind has used on the Thor since 2026-09-30):
--   put a spell   ClearCursor, C_SpellBook.PickupSpellBookItem, PlaceAction(slot), ClearCursor
--   (a command is the router's overlay since m41: no macro is made; m247 removed the old maker, commandMacro)
--   clear         ClearCursor, PickupAction(slot), ClearCursor
-- The room asks first (replace / make a macro / clear); these run after the yes. No game window is opened, closed, shown or hidden.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

-- m140 (int/1429): ONE tag over party-combat m132-m134 (party mode in fights, the player / pet row), combat-nav m134-m136 (combat-proof
-- input, room-mode B, the pull close), ctl-sets m132-m133 (the fight-only layer's chords) and ps-noloc-guide m132 (the Polestar starter
-- item on Y, reading the one "row holds" word WC.pnav.psOn)
-- m155 (the user, 2026-11-13, on the target plates: "the enemy name plate arrow and glyph replacement seems to sit in front of the main
-- target bar however, that main target bar should be the top most layer"; "the button glyph size on the target bar should be about the
-- same size as the name plate one, the name plate one should be slightly smaller"): the floating Y glyph (WowCompanionTargetY) in
-- OV.tg.LAYER (MEDIUM, level 5: under Hub's target bar, uf22 TB.STRATA / TB.LVL) and sized by Hub's WC.uf.yPlate (0.85 of the bar's glyph),
-- OV.tg.SIZE without Hub.
local PV = "m251"               -- bump on every change; m251 THE GOODBYE (Safety dr2; R.bye): every key and chord the router holds given back, the fight layer disarmed, the app's leases ended; bound again at the next hello, and routerCheck rests while idle; m250 also: THE Y OVER THE TARGET IN PLAYSTATION'S SHAPE (ActionBar nbar59's one glyph rule) (a player, 2026-12-22: "when i target a boar i see "Y" even though i made the buttons ps style and it should be a triangle"), and THE ABXY LOCATION TOLD WITHOUT A ROOM OPENED (R.padPosTo, dpadState's `pl`; the same player: "the orientation of the bars gets twisted b/a get swapped"); m250 A FIGHT FACE'S COOLDOWN ENDS WHEN THE GAME SAYS SO (the review of test 1690, 2026-12-22): a landed cast's count stood to its learned end although the game said "not cooling" - a reset, a charge left, a length a talent had shortened: only for 2 s now, then the game's word; and a spell whose button a form's or stance's own spell had meanwhile goes on from its own start when it is back, not from its full length (OV.cdWas); a form's own and the D-pad's In combat spells have their length in the first fight (OV.tcdKnown). Read only; m249 THE COMBAT BAR FIXES OF 1.0.61 (one player's three reports, a warrior; the user's picks 2026-12-19 "727 Charge stance fix", "Quick bugs: 733 + 723 + 725" and the ruling "Let go after ~4 s"): (a) out of combat an attack (or auto-repeat) that has not become a fight about 4 s after the switch came on (its start, a fight's end, or m21's re-arm after a give-back) lets the SWITCH go - wc-pre dropped, the padmap sent, the attack itself not stopped - and so does a melee target out of range for about 2 s (R.aaCheck, R.aaArm; a real pull turns into a fight inside the window and stays on); every let-go says itself (faceswap "attack-nofight" / "attack-far", also after a give-back and re-arm); (b) the start-attack lines (wc-sa-<slot>, the fight texts) only in a stance where the spell works: [stance:N] from the spell's tooltip "Requires" line matched against the forms' names, else a classic warrior table (OV.saCond / OV.saLines), none when the character has no such stance; read only, nothing written; the review: a cast or channel of the player's holds both clocks of (a) (a caster's opener: the fight comes when the bolt lands), every tooltip "Requires" line is read (a weapon's or a shield's can come before the stance's), the forms read once a frame for the fight texts; m248 THE STALE FIGHT SWITCH LETS GO (issue 719, the user's pick 2026-12-17 "719 bar stuck in combat": the bar stayed in its In combat layout after a fight and X stayed the fight spell, so nothing could be looted): out of combat, at the fight's end (+0.5 s), a target change, LOOT_READY and a 1 s check that runs only while face.aa / face.ar is on, face.aa lets go when the game says Auto Attack is not running, face.ar when no auto-repeat shot runs (Auto Shot, Shoot, Shoot Bow / Gun / Crossbow, Throw), and both after about 2 s with no living enemy targeted; a real pull stays on; nothing in a fight; m247 THE DEAD MACRO AND BINDING MAKERS GONE (the user's pick 2026-12-15 "Delete it", after the macro / CVar audit: "Remove the dead macro and binding makers; keep only what recognises old macros so the clean-up still finds them. No change for players."): attackOne, attackRefresh, attackBack, attackSlots, freeChar, attackCombatBodies, commandMacro, bindProbe (and its probe key), slotName / heldElsewhere, attackBody / combatBody, the conversion in attackApply / attackAfter / the login, putOtherwise's EditMacro (a combat button's Otherwise answers "paused", as it has since m40) and the PAUSED switch with its WC_TEST seam: none of it could run since m40 (2026-10-09). Kept: what RECOGNISES our old macros (isAttackName / parseAttack / ATTACK_PREFIX, isCombatName / parseCombat, COMMANDS[].mn / .body) and what removes them (CLEAN.auto / run / sharedRun, dropIfUnused, OV.srx, faceRestore); m246 THE GIVE-BACK IS NOT HELD (the dr1 review: m244 held the Advanced Combat Logging give-back for the hello and ran it once a load, so a plain PC session kept a value of ours, and a hello in a fight lost it for that load): at every world entry again, as before m244, hello or not (a put-back, never a set); m245 THE IN MELEE SWAP WAITS FOR THE HELLO TOO (the dr1 review: OV.ms, armed from the saved In melee spells WowSvSync brings to the PC, wrote SoftTargetWithLocked in every fight of a plain PC session): OV.ms.arm arms nothing before the hello (WC.driven), a give-back of a value of ours still runs; armed at the hello (WC.onDriven; in a fight at its end, as ever); m244 IDLE UNTIL HELLO (a player, 2026-12-15: "When I switch to my pc I notice my controls are messed up until I disable wow ds forever"; the user's pick "Idle until DS Forever", Safety dr1): routerBind binds NOTHING (A / X / Y, B, Start, the D-pad, the chords, the fight layer, a fight's start) before this session's hello; at the hello faceSetup runs as at a login (in a fight: face.pending, the fight's end binds, as before); the login's Advanced Combat Logging give-back waits for it too. faceRestore (old swap records put back) runs at the login as before; m243 THE IN MELEE LEFTOVERS (test 1669, OV.ms; the user 2026-12-14 on test 1668: "finish those other things and include them too then I will test"): the holdcd document's `x` carries each place's In melee spell's own cooldown (In combat's; a spell, a macro's spell now; read as the holds' are: OV.hold.cdOne), so Home's swapped face sweeps by its own, never the Press's; a hunter's dead zone (closer than the shots' minimum, beyond melee reach) stays NOT in melee: the ranged spell shows and casts there as in m242 (the user's choice 2026-12-14: "I actually think that it should just show the ranged stuff to be consistant"; the range read unchanged); m242 B'S BACK ON A DOUBLE TAP (test 1668, OV.bdt; the user 2026-12-14 on test 1667: "I want to be able to change the B buttons back from hold to double tap as an option"; their picks "Cast B's spell at once" and "Fights and Party mode"): the bound B's Back (m232) is a Hold (the default, as before) or a Double tap - one choice per character (WowCompanionSpellsDB.bBackBy, { dt, dw }), used by B in fights and in Party mode; on a double tap B's binding casts on the press at once and a second B press inside the window (300 ms by default, OV.hold.DW; the hold clock's looks as m234, the header's "wc-bdt") goes Back (the fight's give-back and /stopattack, Party mode off) without casting again; never with a trigger, in a room or unbound (B as today); set out of combat by WC.padMap.holdMode / holdModeStep at B (pos 7: 3 / 4 Hold / Double tap, 10-19 the window; PadTabCtl p78 B's page rows, Book b101's code 37 by touch); the padmap's and partycfg's bd, the holdmap's md bare:7 (p 1, d 1, w: no ring for B; placeRing says dbl); m241 THE IN MELEE ROW'S REVIEW (test 1667, OV.ms; the 1666 review of m240): the read counts only the melee spells the stance / form can use now (usable, or only short of rage / energy / mana) and any of them in range is melee (Sunder Armor first; none counted = the interact distance); /wcms off and a stand-down in a fight hold "0" while the header still holds the rule, given back at the fight's end (the chat says so); the two-tabs build's Melee holds inert (kept as saved, read nowhere); armed only with Combat controls on (armed again when they change); a give-back the game refused is kept and tried again (our own value never taken for the player's); the press that re-arms after B stays the attack it is; the interact distance's block known by a flag around our own call; in a fight the held value looked at on every look and written again when something moved it: the game's own value (its "1", put back on a mouse / pad switch, or the player's own) at once (0.2 s apart at least) and never counted, any other value once a second at most and three of those in one fight = down for that fight (said once; /wcms says "off for this fight; on again after it"); the quiet "0" (/wcms off, a stand-down) kept the same way while the header holds the rule and a living enemy is targeted, and a stand-down writes it over whatever the game shows (the 1667 review: three input switches stood the swap down, and that "0" was written once, never kept); the 1667 second review: quiet with no living enemy targeted ours is given back (as the swap's own path; never a "0" with a corpse or a friend targeted), the game's own value put back at a machine's pace (more than 12 writes over it in 4 s) = down for that fight (no write war), a fight's own write the game refused is tried again a second later, the original is the value read out of the fight (another add-on's write at the pull never given back as the player's own), a pull's third refused write holds "0" (the fight's line); the 1667 third review: another writer's value written over OV.ms.DRIFTS times in a fight at most, quiet too (no write war; the stand-down line and /wcms say a press may still swap until the fight ends, the game's own value's stop too), the swap texts follow armed as the rule does (a pull inside arm's 0.3 s kept them), a give-back refused when leaving the world tried once more at once; the 1667 fourth review: only real moves counted (our own value left by a refused write or give-back, or a value outlasting a refused rewrite, written again uncounted - refusals alone never stop the look nor stand the swap down for the fight; the player's own value known by the value read out of the fight when nothing of ours is recorded), a stand-down inside a look ends it (no "2" written, Home never told ON while stood down); /wcms on reads afresh (in a fight the swap back at the next steady read, not at the next band change); WC.padMap.putSwapHold refused "unused"; PadTabCtl p77 takes B's press alert by touch; m240 THE IN MELEE ROW, IN COMBAT ONLY (OV.ms; the user 2026-12-13: "Plan our own version", "Allow it", "Hunters first", "I want you to really think about how to integrate this for all classes and build it into our settings and controller menus in an intuitive way", then two tabs tried ("I dont really like the in melee specific bind. Maybe if after selecting the controller button there are two tabs? The all range one being default and then melee being the alternate/optional tab and then like a L/r toggle between them, that way they can have their own alert settings and hold buttons"), then "No wrong this needs to be in combat ONLY" and "I actually think the way that you originally had it makes so much more sense. The three buttons except we still need a settings button on the melee one"): any button but B (every layer, an empty one too) has, on the In combat tab, an In melee spell (swapBy.combat: putSwap / clearSwap / swapAt) cast while the target is in melee range in a fight (none = its Press), with its own skill alert (alertBy xm: alertSet / alertStep side 3; the Controller room's In melee row and its gear, PadTabCtl p76); a Melee hold (swapBy.hcombat: putSwapHold, side 4 xa) stays in the store and the router, though no room offers it now; every class the same; Settings > Controller turns it On / Off per character (Book b110's code 37 then 23 / 26); in fights only, through the one temporary setting allowed (SoftTargetWithLocked by SetTempCVar, never saved, given back); the `swap` word tells Home (on each change, every 5 s while armed; on only in a fight); /wcms off | on; m239 THE SET FOR Hub hub98 (LevelSmith hidden) and Quests q85 (the Dungeon Journal); m238 THE SET FOR PadTabCtl p74 (the skills: A selects a button, A bind / Y move on its skills); m237 THE DOUBLE TAP WINDOW ONE LOOK LONGER (test 1641: the second tap reached the game 0.25 s after the release, the window shut at 0.2); m236 THE SKILL PAGE CHOICES SIDE BY SIDE (alertStep / holdModeStep take Left / Right: the choice beside, stopping at the row ends; A the next round); m235 A NEW SKILL ALERT PULSES (OV.alert.DEF st 2; the user on test 1637: "the pulse should be the default not the glow"); m234 THE DOUBLE TAP TIMED IN THE GAME (OV.hold.routerCode + 64 x the window looks, wc-dt-o; the hold clock shuts the window; the user's pick 2026-12-10 "Both actions"); m233 THE TRIGGER READ, SAID (wc-ax, read only: the facecast / keep word ax); m232 B BOUND (the bare B takes an In combat binding and Party mode's B one: its tap casts it, its hold is Back - in a fight today's, in Party mode Party mode off; the user 2026-12-09); m231 EACH BUTTON ITS OWN ALERT (OV.alert.places; the user's pick 2026-12-09); m230 THE SKILL ALERT (feat/ctl-skill-gear, OV.alert below); m229 A MACRO'S EDIT REACHES EVERY COPY (fix/macro-save, OV.macEdited below); m228 THE 1610 TEST BUILD MERGE: 1.0.48's m226 (every placement through the gate) next to test 1609's m225-m227; both kept, their notes below
--   m227 THE 1609 TEST BUILD MERGE: feat/single-next's m225 (pods pause Party mode) next to m226 (button modes); both kept, their notes below
--   m226 BUTTON MODES (feat/button-modes; the user, 2026-12-06: "I want to set eat main button to trigger on tap or release like with the jump, I want an option to change hold to cast to be double tap to cast and then a option to set the hold or double tap gap time"): three settings on each place's hold entry, per character, per tab (WC.padMap.holdMode, Book b101's fourth-page code 37 and its value): fm the main action On release / On press (none = as before: the Jump on the press, m225, every other kept press on its release), dt the second action on a Double tap (none = Hold), hn the hold's own looks 2-6 (none = Settings' hold time), dw the double tap's window in ms (none = 300; the app's launcher times it); the router reads the place's number (OV.hold.modeCode, "wc-htx-<slot>" / "wc-hfx-<pos>") at the press; the holdmap's md and the keep word's need / dt / dw tell the app; nothing new is written (no binding, CVar or macro); m225 JUMP ON THE PRESS (fix/jump-hold-instant; the user, 2026-12-06: "When setting a hold to cast on jump it feels gross when just trying to jump. I want that button to still fire immidiatly when pressed"): a kept press (m194) whose press is the game's own Jump button (the bare A on the top anchor's first bar, "native") no longer waits for its release: its key-down clicks the Jump button down AT ONCE (the same "/click <it> LeftButton 1" as with no hold) and is still kept ("wc-hk-j"), so the release decides as before - a tap only lets the Jump button go, a hold lets it go AND runs the hold text (the app's fire at the fill the same); every other kept press is kept whole, the bare A mounted / flying / swimming still has no hold (m194); nothing new is written (no binding, CVar or macro); m224 THE APP DRAWS THE TOP WINGS (Book b99's fourth-page code 33 and its value, ActionBar nbar45; the user's pick 2026-12-05 "App draws both"): R.appWings(on) - a lease (R.AW_TTL 900 s, held through a fight), in memory only, display only - said back in dpadState's `aw`; ActionBar hides its own top Wings' look while it holds (WC.padMap.appWingsOn); m223 (int/1586): ONE tag over fix/edge-now's m222 / m221 (the edge word, the edges at once) and feat/cd-numbers' m221 (cooldown numbers, Book b98's codes 35 / 36 -> ActionBar nbar42's WC.cdnSet; ActionBar now nbar44): both branches' code and notes kept whole; m222 THE EDGE WORD (fix/edge-now round 2; the user approved "one extra burst of about 5-10 ms", not the 15-40 ms of a whole build): at a fight's edge (R.edgeEmit: the REGEN pair, the auto-attack / repeat switch, the B give-back) the edge's frame sends only Sink.lua sink11's edge word (WC.edgeWord: sw = the router's switch, the padmap's `fight`; pc = the fight, its `combat`), and the padmap follows as the padmap job at the TOP priority (Spells s21: a sure slice a frame), flushed past the throttle when sent (WC.pushNow); m221 THE EDGES AT ONCE (fix/edge-now; the user, 2026-12-05: "Edges go at once"; 1585 measured 260-400 ms from the band's start to "padmap fight 1"): the fight's edge padmap (R.edgeEmit: the REGEN pair, the auto-attack / auto-repeat switch, the B give-back in and out of a fight) is built WHOLE (emit) in the edge's own frame through Sink.lua sink9's edge lane (WC.edgeNow), the log flushed whole with it; a waiting padmap job is dropped (its force kept), a running one sends nothing (OV.pmGen); every other padmap stays the job; m221 COOLDOWN NUMBERS (the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action bar. My preference is that it hides but others may want it"): Book b98's fourth-page codes 35 off / 36 on = the app's Settings > Controller > Buttons "Cooldown numbers" (off by default) - R.cdNumbers, IN MEMORY ONLY (no saved variable, binding, attribute or CVar), handed at once to ActionBar nbar42 (WC.cdnSet); `cn` in dpadState says it (1 / 0), a /reload says 0 and the app sends it again; m220 THE FRAME BUDGET (the stutter work, 2026-12-04; the 1579 lab: PadMap/after 29-39 calls over 10 ms a window out of a fight, 6-14 in one, the fight start's handler 13-17 ms): the padmap is built and encoded as a job (OV.pmJob, Spells j1's WC.spellsJob: slot by slot, at most its budget a frame) for soon(), the fight's edge (R.edgeEmit) and every event / ticker resend (routerCheck, the B give-back, the face swap, Smart Y, the quest item, fishing); an action's own answer stays a plain emit, which wins over an older job; the mount / item copies and the Macros grid encoded only when their kept lists change (OV.pmLists / OV.pmMemo); routerMacrosSoon is a job and the start-attack walk is kept like m218's macro walk (R.saWalk / R.saKept, by the slot / macro generation R.mtGen and the room's form), so the fight's start reads no action slot when nothing changed; the fight's start reads no game window (routerBind: only the game menu counts then); WC.padMap.later; the documents are byte for byte the same; m219 THE int/1577 MERGE (test build 1577): fix/combat-edge-stutter's m218 OV.lc and fix/addon-frame-budget's OV.fbList kept the same mount / item lists twice: ONE cache now (OV.fbList; m218's refresh rules: their own events or 60 s of age, never rebuilt in a fight or the second after one, OV.fbHold), collectPadMap, extraList and R.edgeEmit's padmap read it; fb1's party ride is a snapshot rider; m218 THE FIGHT'S EDGE, LIGHTER (issue 657, fix/combat-edge-stutter: one padmap per edge, collected the frame after (R.edgeEmit), no soon() at an edge; the mount / item lists kept (OV.lc); the fight start's 360-slot macro walk kept (R.mtScan); lbmap once per UPDATE_BINDINGS burst); m217 THE int/1552 MERGE (test build 1552): fix/pet-call-first's m215 / m216 (Smart Y pets and the party pet tile: Call Pet first) and feat/single-layout-polish's m215 (the Wings' fade) both took m215, both kept as each wrote them (the pet branch's first), one tag above every branch's; nothing else changed; m216 THE PARTY PET TILE LIKE SMART Y (the user, 2026-12-01: "Yes, same as Smart Y: Call Pet first after login; Revive only once the game says dead"): with no pet out the pet tile offers Call Pet (its cell's wc-pgone, PM.petGoneSpell), Revive Pet only while Smart Y's session belief OV.petM says dead; m151's kept petDeadBy no longer read (dropped once); the entry carries k = "call" / "revive"; m215 CALL PET FIRST (the user on test build 1550, 2026-12-01: "revive pet gets an error when I log in and my pet hasnet been called yet"): Smart Y's pet belief is this session's only and moves only on what the game says (a dead pet unit, its "your pet is dead" answer to Call Pet): after a login or a /reload with no pet out, Y offers Call Pet, then Revive Pet once the game says dead (OV.petMind, at "m215 CALL PET FIRST" below); m211's stored petNoneBy no longer read (dropped); m215 THE WINGS' FADE (Book b93; the user, 2026-12-01: "When a menu opens the Wings fade out, not lift"): R.menu, the app's word that one of its menus is up over the game in single screen mode (menuFade, in memory only, display only), read by ActionBar nbar40 (menuUp: only while single screen mode is on), said in dpadState's `mu`; nothing else changed; m214 THE int/1549 MERGE (test build 1549): feat/smarty-pets' m210 / m211 (in 1548), feat/smarty-thresholds' m212, fix/radial-icons' m213 (and its own "m210 THE PICKED SPELL" below) and feat/single-layout-editor's m210 (the Wings' place: Book b92's page-4 codes 22-27, were 20-25) all kept as each wrote them, one tag above every branch's; nothing else changed; m210 SINGLE SCREEN MODE'S LAYOUT EDITOR (Book b91; the user, 2026-11-30: "give me a home layout and combat layout to configure by hand"): R.wp, the Wings' place for single screen mode (six values 0-39, 20 = ActionBar's own), set by Book b91's fourth-page codes 22-27 (int/1549: were 20-25) (wingsSet), in memory only, said in dpadState's `wp`, read by ActionBar nbar37 (wingsPlace); nothing else changed; m213 THE CHOSEN ICON (Radial q10): a radial command wears the icon chosen for its radial in the Controller room (OV.srShown: the icon, with `sid` only when one of the radial's spells wears it - else the icon alone, no state), else its first spell; m210 THE PICKED SPELL ON A RADIAL'S BUTTON (Radial q9; the user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast"): a spell radial's command on a button (its view: cmdSlot, slotAt; the padmap's slots) and on the cast bar (castBarCmd) carries the spell its radial shows (`sid`, OV.srShown: the last cast from its wheel, else its first) and wears that spell's icon (`i`); an In-combat entry over it keeps it in its Otherwise (`o.sid`); padMapFightSpells lists those spells (their states by spell id); display only, nothing written; m212 SMART Y'S % MISSING (the user: "On smart y food and water i want to be able to adjust the % missing"): the Food and Water rows each carry their own "% missing" (10 - 90 in steps of 10; the default 20 = the old "under 80 %" rule), set from the list by the row's pick, Or's cell (28, on Food / Water the % mode) and a select cell (sel0 + n = (n + 1) * 10 %), kept per character in the list's entry (foodAt / drinkAt); Water by the real mana when readable, Food by the health model when health is secret (each hidden hit 6 % of the max, the fight's hits once more at its end, half at most); read only, nothing protected (at "m212 SMART Y'S % MISSING" below); m211 THE PET ROWS ON TOP (the user's picks, 2026-11-30): a Hunter's list gets Revive Pet then Call Pet at its TOP (once; moved or removed: the player's choice kept), and the game's "no pet" answer to a pet spell (UI_ERROR_MESSAGE, read only) holds Call Pet until a pet is seen out again (at "m211 NO PET" below); m210 SMART Y'S PET ROWS (the user, a hunter, 2026-11-30: "I dont see the revive pet in my smart y list, I also want the call pet to be an option if my pet is alive and not summoned"): two kind rows, "revive" (Revive Pet, due when the pet is dead) and "callpet" (Call Pet, due when it is alive but not out), a Hunter's list only (added once at its end, removable, Add brings them back by select cells sel0 + 4 / + 5); armed out of combat, cast by name with no unit, never mounted at the press (at "m210 SMART Y'S PET ROWS" below); m209 MANNERS' MODULE CHOOSER PUT AWAY (the user on test 1545: "After updating manners there is a top screen window that is popping up", gone in a fight; a new install too): Manners 1.12.5+ opens its options window MannersOptions on the module chooser once per profile, 1 s after the login (Modules.lua, moduleWelcome1125); while that window is up BECAUSE of the chooser (MannersAPI:ModuleWelcomeOpen()), out of combat, it is closed the way its own Done and Esc close it (MannersAPI:DismissModuleWelcome(), then Hide on the plain window); a window the player opened is left alone (at "m209 MANNERS" below); m208 A SWAP MOVES ONLY THE TAB'S OWN SPELLS (the 1.0.39 report; the user's ruling 2026-11-27: "a swap moves ONLY the spells of the tab it's done on. In combat moves only the In combat spells; Out of combat moves only the Out of combat spells"): move takes the tab's layer ("combat": the fight-layer entries alone, no game cursor; "normal": the bar and our commands, the fight layer stays put), moveFormFight swaps a chosen form's own entries; m207 THE D-PAD'S IN-COMBAT SPELLS FROM THE ATTACK'S START (the 1.0.40 report: an attack started with X switched X / Y and Home's D-pad picture, but the D-pad cast its Out of combat spell until the fight began): a D-pad position with an In-combat spell (any page / set, a form's own too) is the router's on its bare key out of combat (R.ftPos, routerBind's m41 own-set), so it switches on the attack's start (wc-pre) as A / X / Y; m206 THE FIRE AT THE LOOK (test 1536, 2026-11-26; the user: "The immediate cast after the hold is delayed and feels like shit. It should just happen"): the router button's clock count says two words the moment they happen (OV.hold.looked) - facecast hk "look" at its FIRST look (dt = the seconds since the keep: the app's ring and the top ring fill to where the need-th look can first come, the clock's real phase) and hk "ready" at the need-th (the app lets the kept press go at once: the hold casts in the next frame, not at F); padMap.holdLookAt(pos) gives both times to the top bar; a kept press's release that ran the TAP tells the top bar (WC.holdTapped: its casting look shown at the fill goes quietly). Words and display only: no attribute, no binding, no CVar, no saved data; m205 THE 1535 MERGE (test build 1535, 2026-11-26: fix/druid-combat-forms and fix/hold-tweaks both took m204, both kept, their notes below as each wrote them, the Druid's first): the router's form lookup for the layer of the press (fown) and the hold's fire mark (wc-axl / wc-axr / wc-hmc, the keep word's mk, holdSecs = the ring's full point R, fireSecs = F) are untouched by each other - a kept press's hold text is the place's hold whatever the form, its tap the form's own text for that layer; nothing else changed; m204 PER-FORM IN-COMBAT SETS ON EVERY LAYER (a Druid's field report, forwarded 2026-11-26: "in combat bindings do not work. Regardless of which tab I'm on for each form changing them on one form changes it on everything", then "per form Z+R stays the caster bar in combat ... I tried assigning per form stuff to the bare set and those bindings persisted in the combat keybindings page but still don't seem to appear when combat starts"): (1) a form's own In-combat set is no longer the bare set only - formFightBy[name-realm][form][key] keys a trigger set's place by set * 10 + position (ZL 21-28, ZR 31-38, ZL + ZR 41-48; the bare set keeps 1-8, so saved sets stand), putCombatForm / clearCombatForm / formFight take the set (none = the bare set), putFight with a form keys by its set, and B is a place like any other on a trigger set (never on the bare one); the router reads "wc-ff-<form index>-<key>" for the layer the press is on (a state driver on [form:N] gives the form, in fights too), the chord flip (OV.fbSnip) reads the same, runs again when the form changes, and a WoW Defaults binding under a form's own entry flips too (OV.fbPlan); a form with nothing of its own on a place keeps the caster's fight text there, as before; (2) a bare Y with a form's own fight text casts it - a target no longer opens the target radial in its place (the caster's Y fight spell or Smart Y on arms the radial); (3) the padmap's ff entries carry `b` (the set; none = the bare set). Out of combat only, nothing of the player's written; m204 THE RING AND THE CAST AGREE (fix/hold-tweaks, 1535; the user on test 1533, 2026-11-26: "The hold to cast is triggering when releasing before the hold completes. The normal hold time to cast should be about half what it currently is"): our clock's need-th look can come (need - 1) x 0.2 s after the keep (the game's throttle may run out in the keep's own frame), so a release before F ran the hold while the ring (filling to F) was not full; holdSecs is now THE RING'S FULL POINT R = (need - 1) x 0.2 - f - 0.010 (OV.hold.ringSecs: Normal 0.373 s at 60 fps, was F 0.678) - before it the router always runs the tap; the app's launcher holds a release from R on down for the game to F (where the hold casts, as held on); ActionBar's ring and the Bind box's hold time follow it; fireSecs (F + the bump) stays the launcher's fire point (the SHORT check, m203); THE FIRE'S MARK (the user's pick "Cast at the fill"): the app's launcher writes a code on a FREE trigger's analog axis (below the game's trigger button; GetGamePadState's mapped axes, read in the router's PRE): 3 while an A / X / Y / D-pad press is held ("armed"), 6 + the control (A 0, X 1, Y 2, Up 3, Right 4, Down 5, Left 6) in the write that lets a kept press go at its ring's full point R - the router runs the hold on that up when it carries its own control's code (wc-hmc) OR its clock has the looks (as before: so a fire without the mark, at F, still casts); a release before R carries neither (no look can have come, the launcher never marks a player's up) and stays the tap; at the keep the router notes whether the armed code reached it (wc-hm) and the keep word says it (mk): only then does the app fire at R, else at F as m204 first did. The triggers' axis numbers (wc-axl / wc-axr, C_GamePad.AxisIndexToConfigName) and the code (wc-hmc) are put on the router's buttons out of combat; nothing else is written; holdRestore (Book b89: the Bind box's Undo of a hold placed by a long press puts the place's old hold entry back); m203 THE int/1533 REVIEW, ROUND 2 (test build 1533, 2026-11-26): THE BUMP IN A FIGHT TOO - the app sends its session bump only out of a fight, so after a SHORT fire in a fight our fire point (the ring, the only one in single screen mode) stayed up to 0.1 s ahead of the cast until the fight's end; we now see a SHORT ourselves (a kept press's release that ran the tap ONE look short, hn = need - 1, at or after the moment the need-th look was due: the keep's frozen F less one frame and 10 ms - the launcher's early fire whose up beat a late look, as the app's HoldRelease.short() counts it) and step our bump as the app steps its own (+1, up to 3; OV.hold.shortSeen, the keep's F frozen in OV.hold.keptAt by the keep word), in memory only; the app's own steps still win out of a fight (it sends them while hold.hb differs: Book b88's fourth-page codes, now 11-14); a /reload in a fight still starts at 0 until the fight's end; nothing else changed; m202 THE int/1533 REVIEW, THE RING FILLS WHEN THE HOLD CASTS (test build 1533, 2026-11-25; the user: "I also want this to cast right when the hold bar is filled"): after a SHORT fire (the launcher let a kept press go before the n-th look and the router ran the tap) the app lets every later kept press go 34 ms later, up to 102 ms, for the rest of its session - our fire point now holds that bump too (OV.hold.bump, 0-3 steps, in memory only: Book b87's fourth-page codes 2-5, WC.padMap.holdBump; the padmap's hold.hb says what it has, so the app sends it again after a /reload), so holdSecs = F + the bump and ActionBar's ring (the only one in single screen mode) is full when the hold casts, not up to 0.1 s before; nothing else changed; m201 THE 1533 MERGE OF feat/single-screen (test build 1533, 2026-11-25: hold to cast round 1533 and single screen mode ship together): both branches' notes below, hold to cast's m199 first, then single screen mode's m200 and its own m199 (the two m199s are the two branches' - m201 is above both); the hold's keep word / holdkeep, holdSecs and the fire's `ok` and single screen mode's `ss`, R.singleOn's lease (SS_TTL) and its soon() at a lapse are untouched by each other; the tap channel's codes are Book b86's (page 3's 32-39 the preview, page 4 the mode); nothing else changed; m199 HOLD TO CAST ROUND 1533, THE FIRE AT THE THRESHOLD (the user on test 1532, 2026-11-25: "I also want this to cast right when the hold bar is filled, not when its released"; "When the ability is casting it should show the ability with a golden ring, a great example of this is raptor strikes normal behavior ... with instant cast abilities if I dont instantly get a [gcd] then [don't] linger on it"): (1) THE KEEP WORD - a kept key-down now says so, facecast { hk = "keep", kind = "holdkeep", pos, lay, key, t, need, hid } with a push (both post-click hooks; no `down`, so the press log ignores it, nothing else runs on it): DS Forever's launcher writes that press's RELEASE to the game at its fire point while the button is still held, so the release path below runs the hold text in the secure click exactly as before, the moment the ring fills; a tap (released before) and every press with no hold are untouched; (2) the clock's REAL need (`cn` = its wc-hn) and the game's longest recent frame (`ft`: our plain frame's OnUpdate, the longest elapsed over two 1 s buckets, 17 / 20 / 25 / 34 / 50 ms, raised at once, lowered 5 s after the last long frame, shown only while the holdmap says on) in the holdmap and the padmap's hold; holdSecs = the fire point F = cn x (0.2 s + ft) + ft + 10 ms (Normal 0.678 s at 60 fps; 0.710 s with ft unknown); (3) the rel word's hn (the looks counted), need and sl (the seconds from the need-th look to the release: an insecure OnAttributeChanged hook on our own router buttons, made out of combat, notes when wc-hk-t reaches the need); (4) holdcast's new states: "q" (the hold spell is CURRENT at the fire: queued for the next swing - Raptor Strike, Heroic Strike, Cleave, Maul - or waiting for its target / ground cursor; the follow waits up to 30 s, the queue's end (CURRENT_SPELL_CAST_CHANGED / PLAYER_SWING with it no longer current) is "ok" when its SUCCEEDED came, else "fail" 0.2 s later), "gcd" (gl = the GCD the fire started, seconds left: the first SPELL_UPDATE_COOLDOWN that shows it), "none" (0.15 s after the fire no GCD, no cast, not current: the takeover goes at once; a spell with a cast time waits up to 0.5 s for its START); OV.hold.spellOf split out of follow. Reads only: no new secure attribute, CVar, binding or macro; m199's FIX PASS (two reviews of round 1533): the fired hold's first words (q / gcd) are said AFTER the press's rel word (both post-click hooks: Home starts the takeover of a release before the fire point on that word, a q before it was lost); a hold that WENT OFF with no cast is ok only with a GCD of its own, else none (an instant off the GCD whose SUCCEEDED beat the none check, a next-swing ability that landed); ft's buckets go on to 67 / 84 / 100 / 134 ms (no cap at 50: a sustained 12 fps took the tap) and the frame meter runs whenever a hold exists on either tab (no loading screen), so ft is current at a fight's first press; m200 THE SINGLE SCREEN LEASE SAID (the review of single screen mode, 2026-11-25: "the lease runs out and the Wings and top cast bar are missing in the next fight"): R.singleOn sends the padmap (soon()) when it lets a lapsed lease go, so the app hears `ss` 0 at once and sends the mode again before the next fight (the app also renews a lease it did not send at once: SingleTop); nothing else changed; m199 SINGLE SCREEN MODE (the user, 2026-11-25: "a single screen mode where the game shifts to the top screen when a button is pushed"; the pick for "While playing": in fights the Wings and our top cast bar, the cast bar out of fights too): the app's mode set by Book b86's fourth page (0 off / 1 on), IN MEMORY ONLY (R.single, a lease of SS_TTL s renewed by the app, gone at a /reload; never in WowCompanionSpellsDB); while on, combatTopOn / combatCastTopOn answer true for ActionBar (the Wings, our top bar in fights) and single() is ActionBar nbar25's word (our bar for every cast); `ss` in dpadState says it (1 / 0); the padmap's ct / cc keep saying the SAVED flags; m198 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should also display the top screen ui so that its easy to visualize. Likewise the party mode should show a full party on the top screen"): Book b85's page-3 codes 32-39 set the preview Edit Home asks for (R.editPreview / WC.padMap.preview(), `pv` in the dpad state) - in memory only, display only, refused in a fight, dropped when one starts, a PV_TTL lease; read by ActionBar nbar23, Hub hub79, Trail prd25 (at "m198 EDIT HOME'S TOP-SCREEN PREVIEW" below); m197 THE 1531 MERGE OF feat/hold-cast's REBUILD (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons", then "Yes, rebuild it that way"; test 1531 = the 1530 build (int/1529) with feat/hold-cast's rebuild merged in): m194 / m195 (the router keeps the press, the hold clock counts it, the release decides; the hold spell's state, its cast followed, WC.padMapKept) and m196 (the 1530 merge) both kept, their notes below as each wrote them; the holds stay per tab (Out of combat / In combat), none in Party mode or room mode, never on B; the 1531 follow-up: Smart Y's Sit by the fire knows WoW Forever's camp buff, Campfire Nearby (spell 1283391; OV.FIRE_IDS); the 1531 audit: Smart Y's fight buff on a Y with a hold is worked out for the kept press too (its tap casts it at the release, a hold leaves it for the next press: wc-hs-cb), and Y's sit / Manners' post-clicks follow the press that acted (OV.hold.edge: a kept Y's release); m195 THE HOLD SPELL TAKES THE BUTTON (the user on test 1529, 2026-11-24: "When casting a hold spell its not clear, I think it needs to take over the main spell circle until the [GCD] completes following it or if its canceled for whatever reason. Also they look like they are ready to cast in conditions that they are not like when mana is low or its out of range"; "after like .25s of holding I want a charge up circle to appear around the little hold icon"; "that also needs to appear on the top screen ui"): (1) the hold spells of both tabs ride WC.padMapFightSpells, so ActionBar's hudS.fs carries their usable / not enough mana / range state by spell id (the badges' tints, read-only, in fights too); (2) a kept press's release that ran its hold (OV.hold.fired) is followed through the player's own cast events for that spell (UNIT_SPELLCAST_START / CHANNEL_START / SUCCEEDED / FAILED / INTERRUPTED / CHANNEL_STOP, read only): `holdcast` { pos, lay, st = cast / ok / fail, d = the cast's seconds left } to the app and WC.holdCast to the top bar, which keep the hold spell on the button until its cast and the GCD after it end (fail: at once); (3) WC.padMapKept(pos): the router button at [pos] keeps a press now (its wc-hk; a read, for the top bar's charge ring); m194 HOLD TO CAST IN THE GAME (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons"; the pick "Yes, rebuild it that way"; after 1529's m191-m193): the app's launcher gate, its Guide marker and the probe are gone - every press reaches the game as it is made; the router KEEPS the press of a place whose tab has a hold text (nothing acts on the key-down), the hold clock (a secure state driver the game looks at every 0.2 s, in fights too) counts while it is kept, and the click acts on the RELEASE: OV.hold.ticks() looks (Short 2 / Normal 3 / Long 4, Book b82's page-3 codes 29-31) or more = the hold text, else the press the snippet worked out (the tap); every other press acts on the key-down exactly as before; the padmap's hold says n and lk; no hold where a game binding sits; facecast hk; m196 THE 1530 MERGE OF TEST 1529 (m194 and m195 are feat/hold-cast's rebuild of hold to cast, made meanwhile on its branch, so this merge sits above them; the user on test 1529, 2026-11-24: "Where's my edit mode tabs?"; test 1529 = int/1528b, the 1530 build = int/1529 (Edit Home tabs, performance, the sign-in Menu) with it merged in): both sides took m192 for feat/hold-cast's Bind follow-up (a hold only on a button that has something), and test 1529's m193 (per-tab holds, never on B) came on top; the code is one (the same follow-up on both sides); all notes kept below as each wrote them (1529's m192 after 1528b's); nothing else changed; m193 THE 1528b MERGE OF feat/hold-cast's PER-TAB HOLDS (the user on test 1528: "Wait the hold buttons are showing on my out of combat bar? It should be seperate"; and "I want to remove the hold option on B it conflicts too hard and does weird shit"): a hold belongs to its tab (the store's normal / combat; Party mode none), holdAt / holdTab read the tab on show, test 1528's flat holds move onto In combat at their read, and B (position 7) never takes a hold (ack hold false "b"); m192 THE 1528b TEST BUILD MERGE: feat/hold-cast's follow-up (the user, 2026-11-24: "You should only be able to bind a hold on a button that has something already"): OV.hold.has / holdOk = a place takes a hold only with a press of its own or as a base face, the hold place refuses an empty one (ack hold false "empty"), OV.hold.sweep drops a hold whose button has nothing any more (out of combat, once the bars are loaded); the app's Hold spell touch is Book b80's page-3 code 28; nothing else changed; m192 THE 1529 TEST BUILD MERGE: feat/hold-cast's Bind follow-up (a hold only on a button that has something: OV.hold.has, putHold refuses "empty", holdOk, OV.hold.sweep at the login / once the bars are loaded) came without a tag of its own over m190, merged into the 1528 merge's m191; the hold chooser's touch is Book b80's page-3 code 28 (26 on its branch, which is feat/top-castbar's swing off); nothing else changed; m191 THE 1528 TEST BUILD MERGE: three branches took m190 at once, all kept, their notes below as each wrote them: feat/top-castbar's m190 (the swing with our top cast bar: ctsw / `cs`), feat/smarty-campfire's m190 (Smart Y's Sit by the fire row: kind "fire", fireOff) and feat/hold-cast's m190 (hold to cast: holdBy, the router's hold texts, the holdmap, holdcd, `h` / hold.on); the app reads m191 as all of them (each read is a field of its own, none keyed on one number); nothing else changed; m190 THE SWING WITH OUR TOP CAST BAR (the user, 2026-11-24: our own cast bar above the HUD with the swing over it): this character's ctsw flag (Book b78's page-3 codes 26 / 27, `cs` in dpadState, combatCastSwingOn for ActionBar nbar18; the Layouts reset clears it); m188's read of the game's own swing timer (`gsw`, gameSwingOn) removed; m190 SIT BY THE FIRE (the user, 2026-11-24: "I want to add a smart y option to sit when the player has the nearby campfire buff"): a Smart Y row of its own (kind "fire", Add's select cell sel0 + 3), added once at the end of every list (removable: fireOff; never while the list is full); due out of combat while the player wears Cozy Fire (by spell id: 7353 Basic Campfire, 7358 Bright Campfire; by the names those ids give only when an aura's id is not readable), stands (our seat tracker: Y's own sit, an eating / drinking aura, the game's sit / stand / jump, a move, a cast, a fight, a mount), is not mounted / on a taxi / in a vehicle / flying / swimming / moving / casting / dead; Y then runs the client's own sit emote command as a secure macro (type macro, the command armed out of combat; mounted / swimming / channeling at the press: never); nothing saved but our list, no macro, binding or CVar written; m190 HOLD TO CAST (the user, 2026-11-24: "give another option in the controller menu to "hold to cast" on a button so that we can have 2 spells per button"; OV.hold below: the app times the press, the Guide button is its marker, the router runs the place's hold text; the probe first); m189 THE 1523 TEST BUILD MERGE: five branches took the next numbers from m186 at once, all kept, their notes below as each wrote them: feat/stream-smooth's m187 (the saved-settings pack only after a change), fix/lbrb-wheels' m187 (the friendly bumper: lbmap swap / fb), fix/ltrt-stancebar's m187 + m188 (the router follows the game's Stance / Possess Bar; the LT / RT macro fixes: the press log, the over-macro marks) and feat/fight-castbar's m187 + m188 (the cast bar in a Top-screen fight: ctcb / cc; the B rule and the game's swing timer: fightSw / gsw); the app reads m189 as all of them (each read is a field of its own, none keyed on one number); nothing else changed; m187 THE SAVED-SETTINGS PACK ONLY AFTER A CHANGE (stream smoothness, a tester's "stutters every few seconds" while streaming, the user's pick 2026-11-23): m51's svkeep serialized and sorted ALL of both saved tables every 5 s whatever happened - a few ms each time inside the PC's game, a hitch at 120 fps (8 ms a frame). Now the 5 s tick packs only when something may have changed since the last pack: a tap from the app (TapPad's landed count, WC.pad.rx.n: every room's action is one), a mouse click in the game (GLOBAL_MOUSE_UP), a fight's end (the work a fight queued), a new world or a spec change; never in a fight (it waits for the fight's end, then packs); and once every 30 s out of combat whatever happened (the net for a write by any other route); send(true) (login, a reset) is unchanged, and so is the "only when the text changed" rule. Nothing of the game's is written (no CVar, binding, macro); m187 THE FRIENDLY BUMPER (fix/lbrb-wheels, a tester 2026-11-23 with the game's target bumpers swapped: "LB ... is now target enemy for me"): the lbmap document follows GamepadSwapTargetModifiers (read only) - the party-target buttons are read under the FRIENDLY bumper's modifier (RB while swapped; LB's when no GamePadEmulate* CVar names RB), its tap is that bumper's binding, the document says swap / fb ("LB" / "RB") and OV.lbmap.last.fb tells Hub's party frames the word; a change of the swap CVar resends it (the CVAR_UPDATE filter is case-blind now); nothing of the game's is written; m188 THE LT / RT MACRO FIXES (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button, kept saying invalid target or cant cast when moving"; the user's picks: "Re-read the controller", "Say what was pressed", "Show what's on top", and "In combat wins" - the fight order is kept): (1) GAME_PAD_CONNECTED / GAME_PAD_DISCONNECTED / GAME_PAD_CONFIGS_CHANGED wire every routed button again and GAME_PAD_ACTIVE_CHANGED does when the triggers' button numbers differ from the ones wired (R.padEvent, R.trWired; Party mode's pad too; out of combat, a fight waits for PLAYER_REGEN_ENABLED; read only); (2) each routed key-down's facecast also says the two triggers as the snippet read them (tr: "L1R0", "-" = no button number, "none" = no controller state), the press's way (path: slotfight / slotmacro / native / command / room / none) and om (one of ours ran over the player's own macro on that slot); a slotfight names its bar now (not "ours"); (3) the padmap's combat and command views carry um (the slot holds the player's own macro under our In combat entry / command: Home and the Controller room mark it); m187 THE ROUTER FOLLOWS THE GAME'S STANCE / POSSESS BAR (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button, kept saying invalid target or cant cast when moving"; the user's question: a WoW setting for LT + RT): the game's Gamepad settings Stance Bar / Possess Bar move that bar to the LT / RT / LT + RT layer at once, and the router kept its last wiring until a form change or a fight's end - now GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED / GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED and CVAR_UPDATE for GamepadStanceBarOverride / GamepadPossessBarOverride / GamepadUseCompactActionBar wire every routed button again (R.rewireAll: out of combat; in a fight at PLAYER_REGEN_ENABLED; read only, nothing written), and each routed press's facecast says its layer (lay: bare / lt / rt / ltrt), the bar it clicked (bar: page<N> / stance / possess / override / ours / room / none) and that button's slot (OV.pressAt; the app's PressLog); (feat/fight-castbar's follow-up may take m187 too: the integration renumbers); m188 THE B RULE AND THE GAME'S SWING TIMER (the user, 2026-11-23: "The controller bar top grow is working off of being in combat again instead of our combat ruls where we press B and it grows back downwards"; the swing pick "Keep ours on the bottom"): WC.padMap.fightSw - the router's own switch (fightNow.now: the fight or an attack / auto-repeat armed, nothing given back by B over every router button), read by ActionBar nbar14's Wings so B hands them back in a fight too; WC.padMap.gameSwingOn + dpadState `gsw` - the game's own swing timer shown (Edit Mode's account setting ShowSwingTimer, read-only, out of combat, kept), so the Wings and the app's strip keep the swing in one place; nothing written; m187 THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23: "When the controller moves to the top, the cast bar should still show across the top of the bottom screen. We can add a setting ... to have the cast bar be on the top or the bottom. If its on the top we should really just turn back on the cast bar for the top screen dynamically ... Same thing with the swing timer"): a second per-character flag beside ctop, WowCompanionSpellsDB.ctcb[name-realm] = 1 (Top screen) / 0 (Bottom screen, the default; none = off), set by Book b77's page-3 codes 24 off / 25 on, read ONLY by ActionBar nbar13 (the Wings' swing lines and the fight's word to Hub hub76, which shows the game's own casting bar for the fight) - display only, no binding, no attribute, nothing secure: remembered at once, in a fight too; `cc` in dpadState says it (nil while no key, as `ct`); the Layouts reset clears it with ctop; m186 START WITH THE TOOLBAR OFF (issue 588, the user's ruling 2026-11-23, reversing m38's Q7 "(a) Follow toolbar switch"): Start opens Home's pause wheel whether the DS WoW toolbar is on or off, by the same rules (R.startWanted: the Game Menu, the game's radial, a guest and "Game's wheel" over a game window keep it the game's / the guest's), and menuArm works with it off too; start.why is never "toolbar" now (the app reads m186+ as "Start follows the settings with the toolbar off"); and (issue 555's side finding) svkeep leaves out smartModel, Smart Y's 10 s reload estimate, so it no longer sends the table every 10 s; m185 THE WINGS' PARTY LAYER (ActionBar nbar12, the user's ruling C 2026-11-22: "It should stay at the top in party mode"): PM.sendCfg keeps the partycfg it sent (PM.cfgLast) and the party export hands it out (WC.padMap.party.cfgLast) - the top-screen Wings draw Party mode's spells from it in a fight, never calling cfg() / PM.resolve there (the spellbook walk); a table of ours, read only; (m184, the D-pad order, shipped in test build 1518 and is WITHDRAWN here: the user had the D-pad swap removed - 1519 rebuilds on m183's content, no rbp, and takes the next tag); m183 THE 1515 MERGE INTO MOVABLE HOME (feat/home-docks onto test build 1515's sticky
--   m225 PODS PAUSE PARTY MODE (feat/single-next; the user's pick 2026-12-07 "Show where uncovered"): in single screen mode a pod room's capture (Quests "pad:quests", the Map "pad:map" / "map", Bags "bags": PM.POD_HOLDERS) only suspends Party mode, as a prompt does (PM.takerNow / PM.podHolds) - it is on again when the pod lets go; two screens unchanged; m224 THE APP DRAWS THE TOP WINGS (Book b99's fourth-page code 33 and its value, ActionBar nbar45; the user's pick 2026-12-05 "App draws both"): R.appWings(on) - a lease (R.AW_TTL 900 s, held through a fight), in memory only, display only - said back in dpadState's `aw`; ActionBar hides its own top Wings' look while it holds (WC.padMap.appWingsOn); m223 (int/1586): ONE tag over fix/edge-now's m222 / m221 (the edge word, the edges at once) and feat/cd-numbers' m221 (cooldown numbers, Book b98's codes 35 / 36 -> ActionBar nbar42's WC.cdnSet; ActionBar now nbar44): both branches' code and notes kept whole; m222 THE EDGE WORD (fix/edge-now round 2; the user approved "one extra burst of about 5-10 ms", not the 15-40 ms of a whole build): at a fight's edge (R.edgeEmit: the REGEN pair, the auto-attack / repeat switch, the B give-back) the edge's frame sends only Sink.lua sink11's edge word (WC.edgeWord: sw = the router's switch, the padmap's `fight`; pc = the fight, its `combat`), and the padmap follows as the padmap job at the TOP priority (Spells s21: a sure slice a frame), flushed past the throttle when sent (WC.pushNow); m221 THE EDGES AT ONCE (fix/edge-now; the user, 2026-12-05: "Edges go at once"; 1585 measured 260-400 ms from the band's start to "padmap fight 1"): the fight's edge padmap (R.edgeEmit: the REGEN pair, the auto-attack / auto-repeat switch, the B give-back in and out of a fight) is built WHOLE (emit) in the edge's own frame through Sink.lua sink9's edge lane (WC.edgeNow), the log flushed whole with it; a waiting padmap job is dropped (its force kept), a running one sends nothing (OV.pmGen); every other padmap stays the job; m221 COOLDOWN NUMBERS (the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action bar. My preference is that it hides but others may want it"): Book b98's fourth-page codes 35 off / 36 on = the app's Settings > Controller > Buttons "Cooldown numbers" (off by default) - R.cdNumbers, IN MEMORY ONLY (no saved variable, binding, attribute or CVar), handed at once to ActionBar nbar42 (WC.cdnSet); `cn` in dpadState says it (1 / 0), a /reload says 0 and the app sends it again; m220 THE FRAME BUDGET (the stutter work, 2026-12-04; the 1579 lab: PadMap/after 29-39 calls over 10 ms a window out of a fight, 6-14 in one, the fight start's handler 13-17 ms): the padmap is built and encoded as a job (OV.pmJob, Spells j1's WC.spellsJob: slot by slot, at most its budget a frame) for soon(), the fight's edge (R.edgeEmit) and every event / ticker resend (routerCheck, the B give-back, the face swap, Smart Y, the quest item, fishing); an action's own answer stays a plain emit, which wins over an older job; the mount / item copies and the Macros grid encoded only when their kept lists change (OV.pmLists / OV.pmMemo); routerMacrosSoon is a job and the start-attack walk is kept like m218's macro walk (R.saWalk / R.saKept, by the slot / macro generation R.mtGen and the room's form), so the fight's start reads no action slot when nothing changed; the fight's start reads no game window (routerBind: only the game menu counts then); WC.padMap.later; the documents are byte for byte the same; m219 THE int/1577 MERGE (test build 1577): fix/combat-edge-stutter's m218 OV.lc and fix/addon-frame-budget's OV.fbList kept the same mount / item lists twice: ONE cache now (OV.fbList; m218's refresh rules: their own events or 60 s of age, never rebuilt in a fight or the second after one, OV.fbHold), collectPadMap, extraList and R.edgeEmit's padmap read it; fb1's party ride is a snapshot rider; m218 THE FIGHT'S EDGE, LIGHTER (issue 657, fix/combat-edge-stutter: one padmap per edge, collected the frame after (R.edgeEmit), no soon() at an edge; the mount / item lists kept (OV.lc); the fight start's 360-slot macro walk kept (R.mtScan); lbmap once per UPDATE_BINDINGS burst); m217 THE int/1552 MERGE (test build 1552): fix/pet-call-first's m215 / m216 (Smart Y pets and the party pet tile: Call Pet first) and feat/single-layout-polish's m215 (the Wings' fade) both took m215, both kept as each wrote them (the pet branch's first), one tag above every branch's; nothing else changed; m216 THE PARTY PET TILE LIKE SMART Y (the user, 2026-12-01: "Yes, same as Smart Y: Call Pet first after login; Revive only once the game says dead"): with no pet out the pet tile offers Call Pet (its cell's wc-pgone, PM.petGoneSpell), Revive Pet only while Smart Y's session belief OV.petM says dead; m151's kept petDeadBy no longer read (dropped once); the entry carries k = "call" / "revive"; m215 CALL PET FIRST (the user on test build 1550, 2026-12-01: "revive pet gets an error when I log in and my pet hasnet been called yet"): Smart Y's pet belief is this session's only and moves only on what the game says (a dead pet unit, its "your pet is dead" answer to Call Pet): after a login or a /reload with no pet out, Y offers Call Pet, then Revive Pet once the game says dead (OV.petMind, at "m215 CALL PET FIRST" below); m211's stored petNoneBy no longer read (dropped); m215 THE WINGS' FADE (Book b93; the user, 2026-12-01: "When a menu opens the Wings fade out, not lift"): R.menu, the app's word that one of its menus is up over the game in single screen mode (menuFade, in memory only, display only), read by ActionBar nbar40 (menuUp: only while single screen mode is on), said in dpadState's `mu`; nothing else changed; m214 THE int/1549 MERGE (test build 1549): feat/smarty-pets' m210 / m211 (in 1548), feat/smarty-thresholds' m212, fix/radial-icons' m213 (and its own "m210 THE PICKED SPELL" below) and feat/single-layout-editor's m210 (the Wings' place: Book b92's page-4 codes 22-27, were 20-25) all kept as each wrote them, one tag above every branch's; nothing else changed; m210 SINGLE SCREEN MODE'S LAYOUT EDITOR (Book b91; the user, 2026-11-30: "give me a home layout and combat layout to configure by hand"): R.wp, the Wings' place for single screen mode (six values 0-39, 20 = ActionBar's own), set by Book b91's fourth-page codes 22-27 (int/1549: were 20-25) (wingsSet), in memory only, said in dpadState's `wp`, read by ActionBar nbar37 (wingsPlace); nothing else changed; m213 THE CHOSEN ICON (Radial q10): a radial command wears the icon chosen for its radial in the Controller room (OV.srShown: the icon, with `sid` only when one of the radial's spells wears it - else the icon alone, no state), else its first spell; m210 THE PICKED SPELL ON A RADIAL'S BUTTON (Radial q9; the user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast"): a spell radial's command on a button (its view: cmdSlot, slotAt; the padmap's slots) and on the cast bar (castBarCmd) carries the spell its radial shows (`sid`, OV.srShown: the last cast from its wheel, else its first) and wears that spell's icon (`i`); an In-combat entry over it keeps it in its Otherwise (`o.sid`); padMapFightSpells lists those spells (their states by spell id); display only, nothing written; m212 SMART Y'S % MISSING (the user: "On smart y food and water i want to be able to adjust the % missing"): the Food and Water rows each carry their own "% missing" (10 - 90 in steps of 10; the default 20 = the old "under 80 %" rule), set from the list by the row's pick, Or's cell (28, on Food / Water the % mode) and a select cell (sel0 + n = (n + 1) * 10 %), kept per character in the list's entry (foodAt / drinkAt); Water by the real mana when readable, Food by the health model when health is secret (each hidden hit 6 % of the max, the fight's hits once more at its end, half at most); read only, nothing protected (at "m212 SMART Y'S % MISSING" below); m211 THE PET ROWS ON TOP (the user's picks, 2026-11-30): a Hunter's list gets Revive Pet then Call Pet at its TOP (once; moved or removed: the player's choice kept), and the game's "no pet" answer to a pet spell (UI_ERROR_MESSAGE, read only) holds Call Pet until a pet is seen out again (at "m211 NO PET" below); m210 SMART Y'S PET ROWS (the user, a hunter, 2026-11-30: "I dont see the revive pet in my smart y list, I also want the call pet to be an option if my pet is alive and not summoned"): two kind rows, "revive" (Revive Pet, due when the pet is dead) and "callpet" (Call Pet, due when it is alive but not out), a Hunter's list only (added once at its end, removable, Add brings them back by select cells sel0 + 4 / + 5); armed out of combat, cast by name with no unit, never mounted at the press (at "m210 SMART Y'S PET ROWS" below); m209 MANNERS' MODULE CHOOSER PUT AWAY (the user on test 1545: "After updating manners there is a top screen window that is popping up", gone in a fight; a new install too): Manners 1.12.5+ opens its options window MannersOptions on the module chooser once per profile, 1 s after the login (Modules.lua, moduleWelcome1125); while that window is up BECAUSE of the chooser (MannersAPI:ModuleWelcomeOpen()), out of combat, it is closed the way its own Done and Esc close it (MannersAPI:DismissModuleWelcome(), then Hide on the plain window); a window the player opened is left alone (at "m209 MANNERS" below); m208 A SWAP MOVES ONLY THE TAB'S OWN SPELLS (the 1.0.39 report; the user's ruling 2026-11-27: "a swap moves ONLY the spells of the tab it's done on. In combat moves only the In combat spells; Out of combat moves only the Out of combat spells"): move takes the tab's layer ("combat": the fight-layer entries alone, no game cursor; "normal": the bar and our commands, the fight layer stays put), moveFormFight swaps a chosen form's own entries; m207 THE D-PAD'S IN-COMBAT SPELLS FROM THE ATTACK'S START (the 1.0.40 report: an attack started with X switched X / Y and Home's D-pad picture, but the D-pad cast its Out of combat spell until the fight began): a D-pad position with an In-combat spell (any page / set, a form's own too) is the router's on its bare key out of combat (R.ftPos, routerBind's m41 own-set), so it switches on the attack's start (wc-pre) as A / X / Y; m206 THE FIRE AT THE LOOK (test 1536, 2026-11-26; the user: "The immediate cast after the hold is delayed and feels like shit. It should just happen"): the router button's clock count says two words the moment they happen (OV.hold.looked) - facecast hk "look" at its FIRST look (dt = the seconds since the keep: the app's ring and the top ring fill to where the need-th look can first come, the clock's real phase) and hk "ready" at the need-th (the app lets the kept press go at once: the hold casts in the next frame, not at F); padMap.holdLookAt(pos) gives both times to the top bar; a kept press's release that ran the TAP tells the top bar (WC.holdTapped: its casting look shown at the fill goes quietly). Words and display only: no attribute, no binding, no CVar, no saved data; m205 THE 1535 MERGE (test build 1535, 2026-11-26: fix/druid-combat-forms and fix/hold-tweaks both took m204, both kept, their notes below as each wrote them, the Druid's first): the router's form lookup for the layer of the press (fown) and the hold's fire mark (wc-axl / wc-axr / wc-hmc, the keep word's mk, holdSecs = the ring's full point R, fireSecs = F) are untouched by each other - a kept press's hold text is the place's hold whatever the form, its tap the form's own text for that layer; nothing else changed; m204 PER-FORM IN-COMBAT SETS ON EVERY LAYER (a Druid's field report, forwarded 2026-11-26: "in combat bindings do not work. Regardless of which tab I'm on for each form changing them on one form changes it on everything", then "per form Z+R stays the caster bar in combat ... I tried assigning per form stuff to the bare set and those bindings persisted in the combat keybindings page but still don't seem to appear when combat starts"): (1) a form's own In-combat set is no longer the bare set only - formFightBy[name-realm][form][key] keys a trigger set's place by set * 10 + position (ZL 21-28, ZR 31-38, ZL + ZR 41-48; the bare set keeps 1-8, so saved sets stand), putCombatForm / clearCombatForm / formFight take the set (none = the bare set), putFight with a form keys by its set, and B is a place like any other on a trigger set (never on the bare one); the router reads "wc-ff-<form index>-<key>" for the layer the press is on (a state driver on [form:N] gives the form, in fights too), the chord flip (OV.fbSnip) reads the same, runs again when the form changes, and a WoW Defaults binding under a form's own entry flips too (OV.fbPlan); a form with nothing of its own on a place keeps the caster's fight text there, as before; (2) a bare Y with a form's own fight text casts it - a target no longer opens the target radial in its place (the caster's Y fight spell or Smart Y on arms the radial); (3) the padmap's ff entries carry `b` (the set; none = the bare set). Out of combat only, nothing of the player's written; m204 THE RING AND THE CAST AGREE (fix/hold-tweaks, 1535; the user on test 1533, 2026-11-26: "The hold to cast is triggering when releasing before the hold completes. The normal hold time to cast should be about half what it currently is"): our clock's need-th look can come (need - 1) x 0.2 s after the keep (the game's throttle may run out in the keep's own frame), so a release before F ran the hold while the ring (filling to F) was not full; holdSecs is now THE RING'S FULL POINT R = (need - 1) x 0.2 - f - 0.010 (OV.hold.ringSecs: Normal 0.373 s at 60 fps, was F 0.678) - before it the router always runs the tap; the app's launcher holds a release from R on down for the game to F (where the hold casts, as held on); ActionBar's ring and the Bind box's hold time follow it; fireSecs (F + the bump) stays the launcher's fire point (the SHORT check, m203); THE FIRE'S MARK (the user's pick "Cast at the fill"): the app's launcher writes a code on a FREE trigger's analog axis (below the game's trigger button; GetGamePadState's mapped axes, read in the router's PRE): 3 while an A / X / Y / D-pad press is held ("armed"), 6 + the control (A 0, X 1, Y 2, Up 3, Right 4, Down 5, Left 6) in the write that lets a kept press go at its ring's full point R - the router runs the hold on that up when it carries its own control's code (wc-hmc) OR its clock has the looks (as before: so a fire without the mark, at F, still casts); a release before R carries neither (no look can have come, the launcher never marks a player's up) and stays the tap; at the keep the router notes whether the armed code reached it (wc-hm) and the keep word says it (mk): only then does the app fire at R, else at F as m204 first did. The triggers' axis numbers (wc-axl / wc-axr, C_GamePad.AxisIndexToConfigName) and the code (wc-hmc) are put on the router's buttons out of combat; nothing else is written; holdRestore (Book b89: the Bind box's Undo of a hold placed by a long press puts the place's old hold entry back); m203 THE int/1533 REVIEW, ROUND 2 (test build 1533, 2026-11-26): THE BUMP IN A FIGHT TOO - the app sends its session bump only out of a fight, so after a SHORT fire in a fight our fire point (the ring, the only one in single screen mode) stayed up to 0.1 s ahead of the cast until the fight's end; we now see a SHORT ourselves (a kept press's release that ran the tap ONE look short, hn = need - 1, at or after the moment the need-th look was due: the keep's frozen F less one frame and 10 ms - the launcher's early fire whose up beat a late look, as the app's HoldRelease.short() counts it) and step our bump as the app steps its own (+1, up to 3; OV.hold.shortSeen, the keep's F frozen in OV.hold.keptAt by the keep word), in memory only; the app's own steps still win out of a fight (it sends them while hold.hb differs: Book b88's fourth-page codes, now 11-14); a /reload in a fight still starts at 0 until the fight's end; nothing else changed; m202 THE int/1533 REVIEW, THE RING FILLS WHEN THE HOLD CASTS (test build 1533, 2026-11-25; the user: "I also want this to cast right when the hold bar is filled"): after a SHORT fire (the launcher let a kept press go before the n-th look and the router ran the tap) the app lets every later kept press go 34 ms later, up to 102 ms, for the rest of its session - our fire point now holds that bump too (OV.hold.bump, 0-3 steps, in memory only: Book b87's fourth-page codes 2-5, WC.padMap.holdBump; the padmap's hold.hb says what it has, so the app sends it again after a /reload), so holdSecs = F + the bump and ActionBar's ring (the only one in single screen mode) is full when the hold casts, not up to 0.1 s before; nothing else changed; m201 THE 1533 MERGE OF feat/single-screen (test build 1533, 2026-11-25: hold to cast round 1533 and single screen mode ship together): both branches' notes below, hold to cast's m199 first, then single screen mode's m200 and its own m199 (the two m199s are the two branches' - m201 is above both); the hold's keep word / holdkeep, holdSecs and the fire's `ok` and single screen mode's `ss`, R.singleOn's lease (SS_TTL) and its soon() at a lapse are untouched by each other; the tap channel's codes are Book b86's (page 3's 32-39 the preview, page 4 the mode); nothing else changed; m199 HOLD TO CAST ROUND 1533, THE FIRE AT THE THRESHOLD (the user on test 1532, 2026-11-25: "I also want this to cast right when the hold bar is filled, not when its released"; "When the ability is casting it should show the ability with a golden ring, a great example of this is raptor strikes normal behavior ... with instant cast abilities if I dont instantly get a [gcd] then [don't] linger on it"): (1) THE KEEP WORD - a kept key-down now says so, facecast { hk = "keep", kind = "holdkeep", pos, lay, key, t, need, hid } with a push (both post-click hooks; no `down`, so the press log ignores it, nothing else runs on it): DS Forever's launcher writes that press's RELEASE to the game at its fire point while the button is still held, so the release path below runs the hold text in the secure click exactly as before, the moment the ring fills; a tap (released before) and every press with no hold are untouched; (2) the clock's REAL need (`cn` = its wc-hn) and the game's longest recent frame (`ft`: our plain frame's OnUpdate, the longest elapsed over two 1 s buckets, 17 / 20 / 25 / 34 / 50 ms, raised at once, lowered 5 s after the last long frame, shown only while the holdmap says on) in the holdmap and the padmap's hold; holdSecs = the fire point F = cn x (0.2 s + ft) + ft + 10 ms (Normal 0.678 s at 60 fps; 0.710 s with ft unknown); (3) the rel word's hn (the looks counted), need and sl (the seconds from the need-th look to the release: an insecure OnAttributeChanged hook on our own router buttons, made out of combat, notes when wc-hk-t reaches the need); (4) holdcast's new states: "q" (the hold spell is CURRENT at the fire: queued for the next swing - Raptor Strike, Heroic Strike, Cleave, Maul - or waiting for its target / ground cursor; the follow waits up to 30 s, the queue's end (CURRENT_SPELL_CAST_CHANGED / PLAYER_SWING with it no longer current) is "ok" when its SUCCEEDED came, else "fail" 0.2 s later), "gcd" (gl = the GCD the fire started, seconds left: the first SPELL_UPDATE_COOLDOWN that shows it), "none" (0.15 s after the fire no GCD, no cast, not current: the takeover goes at once; a spell with a cast time waits up to 0.5 s for its START); OV.hold.spellOf split out of follow. Reads only: no new secure attribute, CVar, binding or macro; m199's FIX PASS (two reviews of round 1533): the fired hold's first words (q / gcd) are said AFTER the press's rel word (both post-click hooks: Home starts the takeover of a release before the fire point on that word, a q before it was lost); a hold that WENT OFF with no cast is ok only with a GCD of its own, else none (an instant off the GCD whose SUCCEEDED beat the none check, a next-swing ability that landed); ft's buckets go on to 67 / 84 / 100 / 134 ms (no cap at 50: a sustained 12 fps took the tap) and the frame meter runs whenever a hold exists on either tab (no loading screen), so ft is current at a fight's first press; m200 THE SINGLE SCREEN LEASE SAID (the review of single screen mode, 2026-11-25: "the lease runs out and the Wings and top cast bar are missing in the next fight"): R.singleOn sends the padmap (soon()) when it lets a lapsed lease go, so the app hears `ss` 0 at once and sends the mode again before the next fight (the app also renews a lease it did not send at once: SingleTop); nothing else changed; m199 SINGLE SCREEN MODE (the user, 2026-11-25: "a single screen mode where the game shifts to the top screen when a button is pushed"; the pick for "While playing": in fights the Wings and our top cast bar, the cast bar out of fights too): the app's mode set by Book b86's fourth page (0 off / 1 on), IN MEMORY ONLY (R.single, a lease of SS_TTL s renewed by the app, gone at a /reload; never in WowCompanionSpellsDB); while on, combatTopOn / combatCastTopOn answer true for ActionBar (the Wings, our top bar in fights) and single() is ActionBar nbar25's word (our bar for every cast); `ss` in dpadState says it (1 / 0); the padmap's ct / cc keep saying the SAVED flags; m198 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should also display the top screen ui so that its easy to visualize. Likewise the party mode should show a full party on the top screen"): Book b85's page-3 codes 32-39 set the preview Edit Home asks for (R.editPreview / WC.padMap.preview(), `pv` in the dpad state) - in memory only, display only, refused in a fight, dropped when one starts, a PV_TTL lease; read by ActionBar nbar23, Hub hub79, Trail prd25 (at "m198 EDIT HOME'S TOP-SCREEN PREVIEW" below); m197 THE 1531 MERGE OF feat/hold-cast's REBUILD (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons", then "Yes, rebuild it that way"; test 1531 = the 1530 build (int/1529) with feat/hold-cast's rebuild merged in): m194 / m195 (the router keeps the press, the hold clock counts it, the release decides; the hold spell's state, its cast followed, WC.padMapKept) and m196 (the 1530 merge) both kept, their notes below as each wrote them; the holds stay per tab (Out of combat / In combat), none in Party mode or room mode, never on B; the 1531 follow-up: Smart Y's Sit by the fire knows WoW Forever's camp buff, Campfire Nearby (spell 1283391; OV.FIRE_IDS); the 1531 audit: Smart Y's fight buff on a Y with a hold is worked out for the kept press too (its tap casts it at the release, a hold leaves it for the next press: wc-hs-cb), and Y's sit / Manners' post-clicks follow the press that acted (OV.hold.edge: a kept Y's release); m195 THE HOLD SPELL TAKES THE BUTTON (the user on test 1529, 2026-11-24: "When casting a hold spell its not clear, I think it needs to take over the main spell circle until the [GCD] completes following it or if its canceled for whatever reason. Also they look like they are ready to cast in conditions that they are not like when mana is low or its out of range"; "after like .25s of holding I want a charge up circle to appear around the little hold icon"; "that also needs to appear on the top screen ui"): (1) the hold spells of both tabs ride WC.padMapFightSpells, so ActionBar's hudS.fs carries their usable / not enough mana / range state by spell id (the badges' tints, read-only, in fights too); (2) a kept press's release that ran its hold (OV.hold.fired) is followed through the player's own cast events for that spell (UNIT_SPELLCAST_START / CHANNEL_START / SUCCEEDED / FAILED / INTERRUPTED / CHANNEL_STOP, read only): `holdcast` { pos, lay, st = cast / ok / fail, d = the cast's seconds left } to the app and WC.holdCast to the top bar, which keep the hold spell on the button until its cast and the GCD after it end (fail: at once); (3) WC.padMapKept(pos): the router button at [pos] keeps a press now (its wc-hk; a read, for the top bar's charge ring); m194 HOLD TO CAST IN THE GAME (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because of how its delayed for the normal spell buttons"; the pick "Yes, rebuild it that way"; after 1529's m191-m193): the app's launcher gate, its Guide marker and the probe are gone - every press reaches the game as it is made; the router KEEPS the press of a place whose tab has a hold text (nothing acts on the key-down), the hold clock (a secure state driver the game looks at every 0.2 s, in fights too) counts while it is kept, and the click acts on the RELEASE: OV.hold.ticks() looks (Short 2 / Normal 3 / Long 4, Book b82's page-3 codes 29-31) or more = the hold text, else the press the snippet worked out (the tap); every other press acts on the key-down exactly as before; the padmap's hold says n and lk; no hold where a game binding sits; facecast hk; m196 THE 1530 MERGE OF TEST 1529 (m194 and m195 are feat/hold-cast's rebuild of hold to cast, made meanwhile on its branch, so this merge sits above them; the user on test 1529, 2026-11-24: "Where's my edit mode tabs?"; test 1529 = int/1528b, the 1530 build = int/1529 (Edit Home tabs, performance, the sign-in Menu) with it merged in): both sides took m192 for feat/hold-cast's Bind follow-up (a hold only on a button that has something), and test 1529's m193 (per-tab holds, never on B) came on top; the code is one (the same follow-up on both sides); all notes kept below as each wrote them (1529's m192 after 1528b's); nothing else changed; m193 THE 1528b MERGE OF feat/hold-cast's PER-TAB HOLDS (the user on test 1528: "Wait the hold buttons are showing on my out of combat bar? It should be seperate"; and "I want to remove the hold option on B it conflicts too hard and does weird shit"): a hold belongs to its tab (the store's normal / combat; Party mode none), holdAt / holdTab read the tab on show, test 1528's flat holds move onto In combat at their read, and B (position 7) never takes a hold (ack hold false "b"); m192 THE 1528b TEST BUILD MERGE: feat/hold-cast's follow-up (the user, 2026-11-24: "You should only be able to bind a hold on a button that has something already"): OV.hold.has / holdOk = a place takes a hold only with a press of its own or as a base face, the hold place refuses an empty one (ack hold false "empty"), OV.hold.sweep drops a hold whose button has nothing any more (out of combat, once the bars are loaded); the app's Hold spell touch is Book b80's page-3 code 28; nothing else changed; m192 THE 1529 TEST BUILD MERGE: feat/hold-cast's Bind follow-up (a hold only on a button that has something: OV.hold.has, putHold refuses "empty", holdOk, OV.hold.sweep at the login / once the bars are loaded) came without a tag of its own over m190, merged into the 1528 merge's m191; the hold chooser's touch is Book b80's page-3 code 28 (26 on its branch, which is feat/top-castbar's swing off); nothing else changed; m191 THE 1528 TEST BUILD MERGE: three branches took m190 at once, all kept, their notes below as each wrote them: feat/top-castbar's m190 (the swing with our top cast bar: ctsw / `cs`), feat/smarty-campfire's m190 (Smart Y's Sit by the fire row: kind "fire", fireOff) and feat/hold-cast's m190 (hold to cast: holdBy, the router's hold texts, the holdmap, holdcd, `h` / hold.on); the app reads m191 as all of them (each read is a field of its own, none keyed on one number); nothing else changed; m190 THE SWING WITH OUR TOP CAST BAR (the user, 2026-11-24: our own cast bar above the HUD with the swing over it): this character's ctsw flag (Book b78's page-3 codes 26 / 27, `cs` in dpadState, combatCastSwingOn for ActionBar nbar18; the Layouts reset clears it); m188's read of the game's own swing timer (`gsw`, gameSwingOn) removed; m190 SIT BY THE FIRE (the user, 2026-11-24: "I want to add a smart y option to sit when the player has the nearby campfire buff"): a Smart Y row of its own (kind "fire", Add's select cell sel0 + 3), added once at the end of every list (removable: fireOff; never while the list is full); due out of combat while the player wears Cozy Fire (by spell id: 7353 Basic Campfire, 7358 Bright Campfire; by the names those ids give only when an aura's id is not readable), stands (our seat tracker: Y's own sit, an eating / drinking aura, the game's sit / stand / jump, a move, a cast, a fight, a mount), is not mounted / on a taxi / in a vehicle / flying / swimming / moving / casting / dead; Y then runs the client's own sit emote command as a secure macro (type macro, the command armed out of combat; mounted / swimming / channeling at the press: never); nothing saved but our list, no macro, binding or CVar written; m190 HOLD TO CAST (the user, 2026-11-24: "give another option in the controller menu to "hold to cast" on a button so that we can have 2 spells per button"; OV.hold below: the app times the press, the Guide button is its marker, the router runs the place's hold text; the probe first); m189 THE 1523 TEST BUILD MERGE: five branches took the next numbers from m186 at once, all kept, their notes below as each wrote them: feat/stream-smooth's m187 (the saved-settings pack only after a change), fix/lbrb-wheels' m187 (the friendly bumper: lbmap swap / fb), fix/ltrt-stancebar's m187 + m188 (the router follows the game's Stance / Possess Bar; the LT / RT macro fixes: the press log, the over-macro marks) and feat/fight-castbar's m187 + m188 (the cast bar in a Top-screen fight: ctcb / cc; the B rule and the game's swing timer: fightSw / gsw); the app reads m189 as all of them (each read is a field of its own, none keyed on one number); nothing else changed; m187 THE SAVED-SETTINGS PACK ONLY AFTER A CHANGE (stream smoothness, a tester's "stutters every few seconds" while streaming, the user's pick 2026-11-23): m51's svkeep serialized and sorted ALL of both saved tables every 5 s whatever happened - a few ms each time inside the PC's game, a hitch at 120 fps (8 ms a frame). Now the 5 s tick packs only when something may have changed since the last pack: a tap from the app (TapPad's landed count, WC.pad.rx.n: every room's action is one), a mouse click in the game (GLOBAL_MOUSE_UP), a fight's end (the work a fight queued), a new world or a spec change; never in a fight (it waits for the fight's end, then packs); and once every 30 s out of combat whatever happened (the net for a write by any other route); send(true) (login, a reset) is unchanged, and so is the "only when the text changed" rule. Nothing of the game's is written (no CVar, binding, macro); m187 THE FRIENDLY BUMPER (fix/lbrb-wheels, a tester 2026-11-23 with the game's target bumpers swapped: "LB ... is now target enemy for me"): the lbmap document follows GamepadSwapTargetModifiers (read only) - the party-target buttons are read under the FRIENDLY bumper's modifier (RB while swapped; LB's when no GamePadEmulate* CVar names RB), its tap is that bumper's binding, the document says swap / fb ("LB" / "RB") and OV.lbmap.last.fb tells Hub's party frames the word; a change of the swap CVar resends it (the CVAR_UPDATE filter is case-blind now); nothing of the game's is written; m188 THE LT / RT MACRO FIXES (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button, kept saying invalid target or cant cast when moving"; the user's picks: "Re-read the controller", "Say what was pressed", "Show what's on top", and "In combat wins" - the fight order is kept): (1) GAME_PAD_CONNECTED / GAME_PAD_DISCONNECTED / GAME_PAD_CONFIGS_CHANGED wire every routed button again and GAME_PAD_ACTIVE_CHANGED does when the triggers' button numbers differ from the ones wired (R.padEvent, R.trWired; Party mode's pad too; out of combat, a fight waits for PLAYER_REGEN_ENABLED; read only); (2) each routed key-down's facecast also says the two triggers as the snippet read them (tr: "L1R0", "-" = no button number, "none" = no controller state), the press's way (path: slotfight / slotmacro / native / command / room / none) and om (one of ours ran over the player's own macro on that slot); a slotfight names its bar now (not "ours"); (3) the padmap's combat and command views carry um (the slot holds the player's own macro under our In combat entry / command: Home and the Controller room mark it); m187 THE ROUTER FOLLOWS THE GAME'S STANCE / POSSESS BAR (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button, kept saying invalid target or cant cast when moving"; the user's question: a WoW setting for LT + RT): the game's Gamepad settings Stance Bar / Possess Bar move that bar to the LT / RT / LT + RT layer at once, and the router kept its last wiring until a form change or a fight's end - now GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED / GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED and CVAR_UPDATE for GamepadStanceBarOverride / GamepadPossessBarOverride / GamepadUseCompactActionBar wire every routed button again (R.rewireAll: out of combat; in a fight at PLAYER_REGEN_ENABLED; read only, nothing written), and each routed press's facecast says its layer (lay: bare / lt / rt / ltrt), the bar it clicked (bar: page<N> / stance / possess / override / ours / room / none) and that button's slot (OV.pressAt; the app's PressLog); (feat/fight-castbar's follow-up may take m187 too: the integration renumbers); m188 THE B RULE AND THE GAME'S SWING TIMER (the user, 2026-11-23: "The controller bar top grow is working off of being in combat again instead of our combat ruls where we press B and it grows back downwards"; the swing pick "Keep ours on the bottom"): WC.padMap.fightSw - the router's own switch (fightNow.now: the fight or an attack / auto-repeat armed, nothing given back by B over every router button), read by ActionBar nbar14's Wings so B hands them back in a fight too; WC.padMap.gameSwingOn + dpadState `gsw` - the game's own swing timer shown (Edit Mode's account setting ShowSwingTimer, read-only, out of combat, kept), so the Wings and the app's strip keep the swing in one place; nothing written; m187 THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23: "When the controller moves to the top, the cast bar should still show across the top of the bottom screen. We can add a setting ... to have the cast bar be on the top or the bottom. If its on the top we should really just turn back on the cast bar for the top screen dynamically ... Same thing with the swing timer"): a second per-character flag beside ctop, WowCompanionSpellsDB.ctcb[name-realm] = 1 (Top screen) / 0 (Bottom screen, the default; none = off), set by Book b77's page-3 codes 24 off / 25 on, read ONLY by ActionBar nbar13 (the Wings' swing lines and the fight's word to Hub hub76, which shows the game's own casting bar for the fight) - display only, no binding, no attribute, nothing secure: remembered at once, in a fight too; `cc` in dpadState says it (nil while no key, as `ct`); the Layouts reset clears it with ctop; m186 START WITH THE TOOLBAR OFF (issue 588, the user's ruling 2026-11-23, reversing m38's Q7 "(a) Follow toolbar switch"): Start opens Home's pause wheel whether the DS WoW toolbar is on or off, by the same rules (R.startWanted: the Game Menu, the game's radial, a guest and "Game's wheel" over a game window keep it the game's / the guest's), and menuArm works with it off too; start.why is never "toolbar" now (the app reads m186+ as "Start follows the settings with the toolbar off"); and (issue 555's side finding) svkeep leaves out smartModel, Smart Y's 10 s reload estimate, so it no longer sends the table every 10 s; m185 THE WINGS' PARTY LAYER (ActionBar nbar12, the user's ruling C 2026-11-22: "It should stay at the top in party mode"): PM.sendCfg keeps the partycfg it sent (PM.cfgLast) and the party export hands it out (WC.padMap.party.cfgLast) - the top-screen Wings draw Party mode's spells from it in a fight, never calling cfg() / PM.resolve there (the spellbook walk); a table of ours, read only; (m184, the D-pad order, shipped in test build 1518 and is WITHDRAWN here: the user had the D-pad swap removed - 1519 rebuilds on m183's content, no rbp, and takes the next tag); m183 THE 1515 MERGE INTO MOVABLE HOME (feat/home-docks onto test build 1515's sticky
--   m226 EVERY PLACEMENT THROUGH THE GATE (fix/1047-freeze: WC.slotPlace / WC.slotPickup, the automatic ones by OV.gateLater, the padmap's pg) (older notes as above)
                                -- realm key, Safety k12): every Home store here (rbm, ctop) is still read and written ONLY under whoKey() = WC.charKey(), which is nil
                                -- while the add-on ASKS (one name holding settings under 2+ realms) and while the Spells table is unseen: nothing read, nothing
                                -- written, `ct` absent; the answer (Book b76's third page 9 / 10-19, WC.charKeyPick) locks the key and the next padmap says that
                                -- key's own rbm / ct (the router re-binds the sides out of combat). Book b76 moves Home's page-3 codes off the question's 9-19:
                                -- 20 / 21 = dpadMirror off / on, 22 / 23 = combatTop off / on. Both histories kept: Home's (m181 / m180 / m179 / m178 below) and
                                -- 1515's (m182 / m181 / m180, "1515's"); Home m181 THE 1514 MERGE INTO MOVABLE HOME (feat/home-docks onto test build 1514's one character key):
                                -- the mirror bit (rbm) and the top-screen flag (ctop) are read and written ONLY under whoKey() = Safety's WC.charKey() (nil: nothing read - the
                                -- default table / off - and nothing written, "no character"; never "Name-" / "Name-?" / "_"); nothing of them is cached, so a key that arrives
                                -- late is read again at once (the router's check re-binds when R.rbTable ~= R.roomBar(), out of combat); the dpad state's `ct` / `m` say
                                -- the character's own values only once the key is known; the Home branch's history (m180 / m179 / m178 below, "Home") and 1514's (m179 / m178,
                                -- "1514") both kept; Home m180 the mirror bit and the top-screen flag store an explicit 0 for off (the Local / Streaming sync's merge never brings a deleted entry back); m179 THE COMBAT BAR ON THE TOP SCREEN (movable Home phase 3, SPEC.txt section 11; the user's rulings 2026-11-20: D1 opt-in, D7 Wings): a per-character flag (WowCompanionSpellsDB.ctop, Book b75's page-3 codes 11 / 12) the app sets for "In fights: Top screen"; ActionBar nbar7 shows the Nintendo bar as Wings around our HUD in fights while it is on; `ct` in the dpad state says it (the app re-sends until it does); display only - no binding, no secure frame, nothing of the game's written; m178 MOVABLE HOME'S SWAP (the user's rulings 2026-11-20 on the Home layout spec, SPEC.txt section 6 item 4): the DS toolbar's Left / Right follow the app's chat / map sides - a per-character mirror bit (WowCompanionSpellsDB.rbm, Book b74's page-3 codes 9 / 10), ROOMBAR mirrored, re-bound OUT OF COMBAT only, `d` from the table last bound (+ `m`); 1514 1515's: m182 (Safety k12, the k10 review round 2): the padmap's who also carries ad (1 = a fresh key nobody chose: the app may put this name's In-combat backup under another realm into it; never after the key question's answer); m181 (Safety k11, the k10 review round 1): the padmap's who also carries ls (the add-on login's stamp, a number: the app's "Later" on the key question lasts until the next login, a /reload included); m180 THE STICKY REALM (Safety k10, the user 2026-11-20: "Realms work different in wow forever"): the padmap's who.r is the realm of the key the settings already live under (never the reported one when it differs), rs one of "guid" / "guid-id" / "sticky" / "live" / "hint" / "picked" / "new" / "ask" / "none", and for the app's "character key" line rr ("reported" / "empty"), nc / uc (counts), gs ("same" / "server-changed" / "id-changed" / "new" / "unknown"); while the key is ambiguous pk = the bottom screen's one-time question (each saved realm and how many settings it holds: the player's own screen only, never logged); 1514's: m179 THE KEPT REALM'S DIAGNOSTICS (Safety k7, the k6 review): the padmap's who also carries rh ("present" / "none": the game's realm hint, GetNormalizedRealmName / UnitFullName, for the app's "character key" line; never a name) and c (the class token: the app's In-combat backup refuses a backup of another class); m178 NO PARTIAL CHARACTER KEY (the user, 2026-11-20, test build 1513: "what happened to my combat bars on my hunter? they are gone?"; GetRealmName() answered "" all session, so every store here was read and written under "Name-" and the fight faces / overlays / D-pad looked empty): who() / whoKey() are Safety k6's WC.charKey() - nil until the realm is known (each store's own "no character yet" branch), the game's realm or the one the character already holds settings under; the padmap's `who` carries the realm only when known, and `rs` = where it came from ("live" / "kept" / "none": no name); the orphan stores fold away in Safety k6 (WC.realmFix); m177 MACROS IN THE CONTROLLER ROOM'S CHOOSER (the user, 2026-11-20: "we also need to add macros here as an option"; PadTabCtl p57, Book b72): WC.padMap.macList() = the player's own saved macros, General then this character's, by NAME with the icon our buttons show (OV.macLook: a #showtooltip macro's spell), the ones with no text left out, and never ours ("DS Combat ", "DS Attack ", m146's "DSF ..."); the padmap doc carries them as `macs` ({ n, i }), the order the chooser's Macros grid and its touch page (Book b72's macro page pick) count; putMacro onto a BAR SLOT now (it refused anything but L3 / R3): the game's own cursor road as putItem's - PickupMacro(its index by name) + PlaceAction, read back (no macro written, made or edited; the slot holds the player's macro as the game's own macro window would put it); "missing" when no macro has that name now; m176 THE TAP-TO-CAST BAR'S LAYERS RESET WITH SKILLS (ActionBar cb14 / cb15, the user's Option C, 2026-11-20): the Skills reset clears castBarFight (the in-combat layer, missed by m175) and castBarParty (Party mode's layer) with castBar, per character as the app's ResetPlan lists them; m175 RESET TO DEFAULTS (the user, 2026-11-19: "DS Forever needs reset to defaults buttons, split into four"): WC.dsfReset(col) - the app's Settings > General > Reset as ONE pause-row tap (Radial pr3, columns 20-27): this character's (or every character's) layouts / skills stores and the account-wide Top screen switches back to their defaults, out of combat only, our tables sent at once (m51), the answer {type = "dsfreset"}; the app then presses the game's own Reload; nothing of the game's own touched; m174 PET RECALL ONLY (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious"): m172's attack half is GONE - no "/petattack" in any press's text (the start-attack slot lines, X's Interact, the player's own macros as the router runs them, our Start Attack, the faces' fight spells, the fight layer, the stick chords, the party pad's Start Attack), no WC.padMap.smartPetOn / smartPetCast / smartPetCmd, no OV.spResync; every one of those texts is m171's again, byte for byte. Nothing of it was ever saved (no macro, binding or CVar), so nothing is left behind. The recall half is unchanged: the word (Book b68) is padtab 39 then 36 = off, 37 = on with Home free (B's pet follow on the rest layout, m165 / m171, and the fight's give-back B, m173), 0 = on with Home busy (only the fight's give-back B: "wc-prc", was "wc-spet"); an add-on told 0 / 37 by an older app is recall only. WC.padMap.petRecall(on, bfree) (was smartPet); pf drops `sp`; m173 SMART PET: ONE B DOES BOTH (the user's picks, 2026-11-17: "Off as picked" - Smart pet stays off by default; "One B does both"): with Smart pet on, the first B in a fight (the one that gives the bars back and stops the attack) also runs the game's own /petfollow when the pet is out, alive and at something (the same [@pet,exists,nodead] / [@pettarget,exists,nodead] guard), inside the secure snippet, Pet Follow first (petf .. bmacro); Smart pet off: unchanged; the add-on set not bumped; m172 SMART PET (the user, 2026-11-17: "The pet follow on B thing works, but its not attacking the next thing that I target and attack. I feel like maybe it needs to be a full smart pet feature where it stops on b and then starts attacking whatever that I target and start attack on"; then "to be clear I think this should just be a smart pet feature that includes both of those settings in one"): ONE app setting "Smart pet" (per character, a pet class only, off by default) replaces "B: pet follow" and is both: B calls the attacking pet back (m165 / m171 as before) AND the pet attacks your target when you start attacking (our Start Attack, the start-attack lines, X's Interact on a foe) or cast a harmful spell (Auto Shot / Shoot included). The game's own secure "/petattack [pet,harm,nodead]" goes into the press's OWN text (the router's slot / fight / face / stick texts, the party pad's Start Attack, ActionBar's and Radial's touch cells), after the soft-enemy target line for a spell; built out of combat, a change in a fight at its end; a Passive pet is sent too; nothing saved (the "DS Attack" bodies as before), no new binding, no CVar. The word: padtab 39 then 36 off / 37 on with Home free (B too) / 0 on with Home busy (Book b67); pf gains bf / sp; m172 REVIEW (same branch, same tag): a lower rank with no rank text yet stays the plain exact-rank cell until the text is in (OV.rkMiss rebuilds through OV.spResync: the touch cells too); the player's own macro gets the pet line only (no target line of ours) and only while it stays within 255; X carries the pet line only while a pet is out (UNIT_PET builds again); m171 B'S PET FOLLOW ON OUR OUT-OF-COMBAT RULE (the user, 2026-11-17: "the pet follow on b does not work out of combat, I wonder if we made this as an actual out of combat function instead of our 'Out of combat' rule that basically changes the action bar size and combat mode"): it was - the snippet also asked the game's [nocombat], and a pet that attacks keeps its owner in combat, so it almost never fired. Now only OUR rule decides (the rest layout: no fight switch, or the bars given back by B), a live pet at something as before; the first B on the fight layout stays the give-back + stop attack, the next one (the small bars) runs /petfollow too. Nothing protected changes in the lockdown: B is already carried at the fight's start and /petfollow is a secure slash command in the press's own macro text; m170 PUSH TO TALK AND THE POLESTAR MENU ON ANY BUTTON (the user's picks, 2026-11-17: two new bindable DS commands, "Push to talk (hold)" and "Polestar menu"): DSPTT "Push to talk (hold)" and DSPSMENU "Polestar menu", right after the Polestar step commands (the DS tab, every tab that lists our commands; WoW Defaults, In combat, sticks, cast bar alike, the fight switch as any command), Hub hub58's plain buttons WowCompanionPadTalk / WowCompanionPadPolestarMenu; the app holds to talk while the button stays down and opens the Polestar menu; m169 POLESTAR NEXT / PREVIOUS STEP ON ANY BUTTON (the user, 2026-11-16: "The polestar previous or next options should be able to be bound to keys in the controller bindings menus"): two DS Forever commands, DSPSNEXT "Polestar: next step" / DSPSPREV "Polestar: previous step" (the DS tab, every tab that lists our commands), Hub's plain buttons WowCompanionPadPolestarNext / Prev (hub57: a barcmd psnext / psprev); the app runs Polestar's own Engine.Next / Engine.Prev through the Map room's one PolestarMenu (Map.lua pg2 ops 24 / 25, stamped with the guide), only on the press, in a fight too; the gold arrows (UI Art's room-bar pair, in no picker); m168 THE PET'S Y (the user, 2026-11-16: "pressing y on a pet in party mode does not open its radial"): Y on the pet out of combat opens its wheel as Y on a player does (wc-pmenu, k "menu"); a dead pet: nothing; m167 THE 1.0.33 TEST BUILD MERGE (code 1475): feat/wk-macrofix (m165, m166) and feat/wk-b-pet-follow both tagged m165, both kept (a macro's look and cooldown = m165, its review = m166; B: pet follow = m165b, its review = m165b REVIEW); m166 (review of feat/wk-macrofix; the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when using it"): a macro's look also follows a /castsequence step (the player's cast landing, UNIT_SPELLCAST_SUCCEEDED), [pet] (UNIT_PET), [stealth] (UPDATE_STEALTH) and [equipped] / a worn item's /use (PLAYER_EQUIPMENT_CHANGED) - the game's own macro button follows those too; m165 A MACRO'S LOOK AND COOLDOWN ON OUR BUTTONS (the user, 2026-11-16: "the macro room needs some work- for starters when using show tooltip on a macro it doesn't actually show the GCD when using it"): a player's macro on one of OUR buttons (X / Y / A's and the D-pad's In-combat layer, a form's own, LT / RT's fight layer, L3 / R3) shows what the game's own macro button shows: its icon, or with the question mark ("#showtooltip") the icon of what it would cast NOW (OV.macLook: GetMacroSpell, else GetMacroItem; read only, a read that is not plain keeps the last plain look), carried as the refs' `i` with `ms` (the spell id) / `mt` (the item id) - never `id`, so nothing takes a macro for a spell; its COOLDOWN and GCD wherever a fight spell's are drawn (the base set's X / Y / A and D-pad) by the fight faces' own road (OV.fightAt: a macro is the spell it casts now -> facecd, isActive / isOnGCD inside SPELL_UPDATE_COOLDOWN, learned lengths in a fight, the cast landing; never a secret read), its state by that spell's id (WC.padMapFightSpells: hudS.fs), an item's on the itemcd road (the app, by `mt`); its look followed on the events that change it (OV.macWatch: [mod], the target, a fight, a form, the bags, UPDATE_MACROS) - a change sends the padmap and drops a face's cooldown of the spell it no longer casts. A macro on the game's own bar slot (the Bind box's Normal) needs nothing: the game's GetActionTexture / GetActionCooldown already answer for it (ActionBar); m165b B: PET FOLLOW (the user, 2026-11-16: "I want a pet class specific option where pressing B in the out of combat home menu basically stops the pet attacking"; the picks: the game's own Pet Follow, a Settings row on the Controller tab, on by default for a pet class, hidden for the others, per character): the router's B (WowCompanionFaceB) carries B out of combat while OV.pf.want holds - the app's word (padtab 39 then 36 / 37, Book b66: its setting for this character AND Home with nothing of its own open; in memory only, off until said), a pet class (PET_CLASSES), a live pet, nothing holding (the router's aside) - and its snippet adds the game's own /petfollow before what B does today (Forever's Back: stop casting / targeting, clear the target; or B's bmacro / slot macro) for a bare B on the rest layout out of combat with a live pet ([nocombat,@pet,exists,nodead]; the rest layout read before the press's own give-back); a fight (and the fight layout) keeps B's fight rules unchanged; the padmap's `pf` (on / cls / pet / b) and the facecast's `pf`; nothing saved, no macro, no CVar; m165b REVIEW (same branch, same tag; the user's "basically stops the pet attacking"): Pet Follow only while the pet is at something ([@pettarget,exists,nodead]: a following or Stay-parked pet is never moved by B), and a pet class is PET_CLASSES only (a pet bar seen this session, a Priest's Mind Control, no longer shows the row on by default); m164 THE 1.0.32 TEST BUILD MERGE (code 1472): feat/macro-room and feat/pet-spell-binding both tagged m163, both kept (A macro on our own buttons = m163, Pet spells = m163p, its review = m163a; the pet branch's Spells s10 / Book b63 are s10p / b63p in its notes); m163 A MACRO ON OUR OWN BUTTONS (the Macros room, Spells s10; the user, 2026-11-13: "Lets scrap the smart ranged attack and start building a macro room. ... Use the room slot for macros."; the pick D3 "X puts it on a button"): the fight layer and the sticks take a player's macro BY NAME (OV.FT_WHOLE.macro, t = "macro"): its own text, read live by name, is the router's fight text / the stick button's macrotext (no saved-macro attribute: Smart Range's m160b rule holds), re-armed out of combat when the macros change (UPDATE_MACROS: routerMacrosSoon, OV.stk.stale); a macro gone = nothing armed there ("missing" in the room); putFight(..., "macro", name), putMacro(page, set, pos, name) = L3 / R3 (a bar slot is Book b63's own cursor road), macroRenamed / macroDeleted = our stored binds follow the room's rename and drop on its delete (OV.macRename: this character's for a Character macro, every character's for a General one); m163a (review of feat/pet-spell-binding, #234, the user: "build it"): a pet spell's In-combat entry is told by its OWN id and icon (OV.petRef / OV.petIcon: the base X / Y / A's `cf`, the fight layer's and the forms' icons) - never by a name lookup, which only finds a pet's spell while that pet is out, so a dismissed pet's X spell kept its name and lost its id and picture (the room's skip, B's undo, Home's picture); m163p PET SPELLS (#234, the user: "build it"): a book slot may be a PET slot as it travels (Spells s10p: 5000 + k; bookSpell reads it back through WC.spellsPetAt, its pickup OV.pick through WC.spellsBankSlot), so the Bind box's and the Controller room's puts take the pet's spells: putSpell (the game's own PickupSpellBookItem(slot, Pet) + PlaceAction), the In combat layer (putCombat / putCombatFace / putCombatForm) and L3 / R3 (OV.stk.make) store them marked `pet`, never a rank pick (`lo`); our secure buttons cast a pet spell BY NAME (OV.castId / OV.castName: CastSpellByName, the call the game's own /cast makes; the pet's best rank), never with Start attack on cast's lines (OV.ftBody, the router, attackOne: a pet's spell is the pet's attack); a slot holding one reads `pet` (GetActionInfo's "pet"); the no-mana check, party mode's book and the rank-up copies leave pet spells out; m162 THE 1.0.32 TEST BUILD MERGE (code 1471): fix/pause-radial-dup and chore/remove-smart-range both tagged m160, both kept (Start over a game window = m160, with its setting m161; Smart Range gone = m160b); m161 START OVER GAME WINDOWS, A SETTING (the user's pick, 2026-11-13: "Make it a setting toggle defaulted to our wheel"): Settings > Controller's "Pause menu: over game windows" Our wheel (m160, the default) / Game's wheel; Game's wheel = a game window open with no room holding leaves Start to the game's own radial (start.why "window") and the app opens none of its own; the app's choice by Book b61's padtab 39 then 32 / 33 (WC.padMap.startOver), kept account-wide (WowCompanionSpellsDB.startOver), told back as start.over; m160 START OVER A GAME WINDOW (the user relaying a player, 2026-11-13: "the pause radial is appearing on the top and bottom. They have some ui elements showing on the top and I think that the problem is linked"): the router stepped aside for ANY game window it saw (a vendor, a pop-up, a panel, any frame of the controller manager) and left Start to the game, whose OPENRADIAL is in its Core binding set (always live), while the app opened Home's wheel on the same press: both radials, over the game window on top. Start is now ours over every game window too (R.startWanted), except the Game Menu and the game's own radial (the game's, as before) and a guest (it binds Start itself, q35); the padmap's `start` says why it is not bound (`why`: "toolbar" / "menu" / "radial" / "guest" / "combat" / "refused") and the app opens its wheel only while it is; m160b SMART RANGE IS GONE (the user, 2026-11-13: "Lets scrap the smart ranged attack"): m146-m149 are removed (the box, the Melee / Range pair, its saved "DSF <button>" macro, the hidden DSFSR0 / DSFSR1 buttons and their error-sound flip, the router's saved-macro attributes, the doc's sr / sro / ffsr); a ONE-TIME CLEAN-UP per character (OV.srx, out of combat, once the macros are loaded) deletes only the macros that are provably ours (our name AND our exact body), strips the stored entries' Smart Range fields and drops the srBy / srMacros records; its counts are the doc's `srx`; m159 THE CAST BAR TAKES ANY KIND (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can assign anything from the 5 tabs"): WC.padMap.castBarCmd(key) hands ActionBar cb9 a command's name, icon and line (read only: the line goes on the cast bar's OWN cell, no macro); m158 m158 THE 1.0.30 TEST BUILD MERGE (code 1463): fix/b-and-pet-hold and feat/sticks-bind-any both tagged m157, both kept (held wheels = m157, sticks = m157b); m157 PARTY MODE'S HELD WHEELS (the user on build 1462: "pressing B in a player inspect radial opened from party mode does not close the radial as it should." and "holding on the pet bar does not open the pet inspect"): party row col 6 = MENU HOLD (a secure click: the pad's menu sub-state while Party mode is on, so a wheel opened by a hold on a plate gets every press as its `key`, B = the wheel's back / close, never Party mode off; MENU DONE ends it), col 7 = the pet's menu read (WC.pmenu.read("pet", "party")); partycfg.pad gains mhold / pmenu; m157b STICKS TAKE ANYTHING (the user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells and stuff to these, so any of those 5 controller tabs should be able to bind here"): L3 / R3 (bare and ZL) take what the eight take from all five chooser tabs (Spells, General, Professions, Extra, DS): a spell, a command, an item, a mount, as well as the four game bindings; a spell / command / item / mount is this character's stickBy entry ("set:pos", one thing per stick: a binding there goes, and back), run by the stick's OWN secure button (WowCompanionStick*, type macro, its line armed out of combat: "/cast <name>" (the exact rank only when kept below the top on purpose), the command's line, "/use item:<id>", "/cast <mount spell>"), the chord pointed at it with SetOverrideBindingClick on the router's header (bindPlan / routerBind: out of combat, carried into fights, never saved); the same rules as the bindings: a room holding the pad (Map's L3 pin, Bags) and Party mode step aside, the game taking the key back twice = "taken"; an empty stick still shows the game's own; WC.padMap.stickSaved / stickRestore for the Bind box's undo (Book b57); m156 THE 1.0.30 MERGE: fix/plates-feedback and feat/stick-tiles-v2 both tagged m155, both kept (plates = m155, sticks = m155b); m155b STICKS SHOW THE GAME'S OWN (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default, I also want those to be slightly smaller and moved away from the other two cross's to make it clear what they are."): a stick with no binding of ours carries what the GAME has on that key (OV.stk.game: GetBindingAction(chord, false, the gamepad context), then the plain layer; overrides left out, so never ours; read out of combat, the last read kept in fights; READ ONLY): the doc's none stick gets gd (the action), gn (its name: BINDING_NAME_, else ours, else the action) and gi (an icon when the action is one of ours); nothing there = no gd (empty as before); m155 THE PLATE GLYPH UNDER THE TARGET BAR, 0.85 OF ITS SIZE; m154 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/item-cooldowns's m151c next to m153, both kept; m151c: SMART BUFFS' WHEEL SENDS NO COUNT (feat/item-cooldowns; the user 2026-11-13: "spells never show a count (fix the spell-wheel \"1\")"): its smartor items carry no `c`; m150: SEVERAL SPELL RADIALS back (feat/multi-radial-v2; m105 of 1.0.18): a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand), rank up walks every radial (Radial.lua q3); m149 SMART RANGE WITHOUT THE SCRIPT PROMPT (the user, 2026-11-12: "What the hell is this custom script pop up? I dont remember us talking about that"): the game asks before a macro runs a /run script line, so our macro's two lines are now "/click DSFSR0" / "/click DSFSR1" on our own hidden plain buttons (a plain macro command, no prompt); a macro made with the old /run lines is still ours and is rewritten; m148 SMART RANGE: WHO HAS IT (the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Smart Range is offered by the player's CLASS (UnitClass's file token: OV.SR_CLASSES) - Warrior and Hunter on their buttons, a Druid ONLY on the Bear Form fight set (formFightBy[who][Bear Form / Dire Bear Form], "DSF Bear <button>", run by the router as the form's "wc-ffm-<form>-<pos>"); every other class and place: no box, srToggle / srPut / srClear / srMove refused ("class" / "bear" / "form"); the padmap doc's `sro` (c = the caster sets, f = the forms, sw = the next-swing attacks the character knows: the Melee chooser lists only those), the ff entries carry the halves and `ffsr` the checked empty form boxes; m147 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"; the m146 ruling "Hide text and sound"): DSF_SR0 / DSF_SR1 keep and give back the error SOUND too (Sound_EnableSFX: an error that plays a sound kit, not the voice), each the player's own value; the base X / Y / A are re-armed whenever the macro sync changes what is made (a renamed / missing "DSF Y" never left on the face); no macro is made, renamed or deleted before the game has loaded the macros (the first UPDATE_MACROS, or any macro counted), and a second copy of one of ours is deleted; m146 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range ... this should be per button/ button modifier combo"; "I am completely fine with saving macros for the addon"): a button's In-combat entry may hold a Melee half (a next-swing attack only, OV.srSwing) and a Range half; both = ONE saved character macro per button ("DSF ZR+Up": SR0, melee, range, SR1; OV.srSync, out of combat only, only our own macros touched), the router runs it by name ("wc-ftm-<slot>", the faces' "wc-fight-mname"); one half = that spell, the plain press; DSF_SR0 / DSF_SR1 keep and give back the player's own error-speech value ("Hide text and sound", the one CVar exception); the documents carry sr / h / rg / mn / se and the slot's `sr` box (m145 was the unmerged pair-proof branch); m144 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): rankSync follows the top rank again for every In-combat entry EXCEPT one picked on purpose (`lo`) and one whose new rank is still this load's rank-up prompt (Spells s9 WC.spellsNewsHas; run a moment after SPELLS_CHANGED so the news is in), so a missed prompt never leaves a fight button on the old rank; `lo` is set only by the player's own puts (a backup restore, PadTabCtl p45 keepOn, keeps the entry's earlier mark, never a fresh one) and no longer needs the rank text (any other id of the same name than the top is lower); the router's spell attribute casts the entry's numeric id (the exact rank with no rank text needed); a macro body built while a lower rank's text had not loaded is rebuilt out of combat on SPELL_TEXT_UPDATE / the fight's end; m143 RANK UP ON THE BUTTONS (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): OV.rkRun upgrades every lower copy at the player's A (padtab 38 + the spell's two taps), WC.rankUpList feeds Spells s8 `rk`, Book's deliberate lower ranks (OV.lowdb, `lo`) are never touched; "Keep the exact rank": In-combat spells cast as "Name(Rank N)" (OV.castName) and rankSync no longer repoints an entry whose own id is still a rank of that spell; m142 m142 (review): the default follows a SHOWN stance bar only (OV.barForm: in a form, the game's bonus bar up and its ForActiveStance first slot; Ghost Wolf / Travel Form / a Paladin aura lay no bar, so the plain set stays), formLearn keeps only a shown bar's slot, WC.padMap.stanceShown for Book / PadTabCtl, a stance change with the room open re-syncs it; m142: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): WC.padMap.formLearn for Book b49's bind (the active form's first slot kept before the place); OV.feSlot takes the game's own ForActiveStance first slot for the ACTIVE form when it is not kept yet (formSlot stays the kept one: Book's own fallback names itself `game`); PadTabCtl p44 defaults the room's form to the active one; m141: THE FIGHT LAYER ON EVERY BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): putFight takes the base X / Y / A (their fight store faceBy: the router's face button runs the command / item / mount's fight text as its fight action, OV.ftBody) and a form's own set (`form`: formFightBy, "wc-ff-<form>-<pos>" = its fight text); a binding there is refused ("fixed" / "form": no chord of ours); their WoW Defaults untouched; the documents' `cf` / `ff` carry `t` / `key`; OV.fightAt / the rank sync / the state list leave them out (no spell); m140: int/1429, the five branches above in one file; m132 (ps-noloc-guide): AN ITEM THAT STARTS THE POLESTAR STEP'S QUEST ON Y (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): while the app's light blue Polestar row is picked (Map.lua WC.pnav.picked) and Polestar's step is an item-started quest's accept with the item in the bags (pstep it / ih), that item is Y's quest item (wc-qitem-u "bag": used from the bags on a bare Y out of a fight with nothing targeted, no unit - with a target Y keeps the target radial and its glyph; a target's own quest item first); m133 (ctl-sets): THE FIGHT LAYER'S CHORDS FOLLOW THE LIVE SLOT, B AND PARTY MODE (review of m132, 2026-11-11; the user's ruling the same day: "Build a fight-only layer"): one secure body (OV.fbSnip) decides each chord from what the router would do with the press now - the live slot under the chord (its page: "wc-fbs-<slot>" a fight-layer binding, "wc-ft-<slot>" a fight text) and B's give-back; a page with no fight-layer entry and a give-back leave the WoW Defaults binding (Jump) on the chord, never the action button it hides; Party mode (also switched on mid-fight) gives every chord to the router its pad reads (the m77 rule); run by the header's [combat] snippet, at the fight's start (SecureHandlerExecute), on every router key-down, the give-back / re-arm buttons and PARTYFLIP; always the header's own override bindings; m132 (ctl-sets): THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"): the In combat tab's command / binding / item / mount applies ONLY in fights, the button's WoW Defaults assignment stays as it is out of combat; one fight-layer entry per button (fightBy[slot], per character: a fight spell OR a whole-button thing, `t` = command / bind / item / mount, the newer wins); a command / item / mount is the router's pre-armed per-slot fight text (OV.ftBody, "wc-ft-<slot>", switched by the [combat] attribute driver as the fight spells); a binding, and a WoW Defaults binding under a fight-layer entry, flip their CHORD in the header's ONFIGHT state snippet from attributes armed out of combat (OV.fbPlan / fbArm, "wc-fb-*"); putFight, putCombat over a binding allowed, OV.ftRef in the documents (`c.t`, `c.key`, no id); m136: COMBAT NAV STEP 5b (combat_nav_design.md, the user 2026-11-11): a game window open at a fight's start with nothing of ours holding it (not a prompt, not the game menu) gets its NAMED close on B ("wc-pull-close", routerBind): the first bare B is /click <close> then /stopattack and the snippet spends the name; m135: COMBAT NAV STEP 4 (combat_nav_design.md, the user 2026-11-11): in room mode B is the room's own B (Interact's sink, PAD2: the app's B chain), and LT + RT + B is the secure escape - the snippet sends it to "wc-esc" (Interact's leave button), which clears the room mode itself; m134 (combat-nav): COMBAT NAV STEP 2 (combat_nav_design.md; the user's decision 1, 2026-11-11: "those scenarios should be built on the bottom screen. If we are in the game menu though ... it should be locked until the game menu closes. That's the only valid example"): a fight's start carries every key whatever is open (a room, loot, a pop-up, a ready check, a loot roll); only the game menu (R.menuOpen) keeps the router aside then; routerCheck waits from PLAYER_REGEN_DISABLED to the lockdown (fightNow.on), so Interact's fight-start capture change no longer clears the carried keys when PadMap's handler ran first; m134 (party-combat): PLAYER / PET ROW AND HIGHLIGHTING = TARGETING (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player and not have the green dot. Also the a button glyph on them needs to be removed since highlighting it should target and a will be whatever spell is bound"): with a pet out you and the pet share the FIRST row (the pet on the right), the party members fill the rows under it by the adaptive rule among themselves (1-2 full rows, 3: the bottom two share, 4: 2x2); no pet: you full width (OV.partyNav(n, box, dir, pet) = the PARTY-NAV snippet body = the app's PartyModel.nav); a D-pad move of the pick and a plate's pick TARGET the new unit in the same secure click (type target, in fights too), the picked plate's tap is the Touch spell, else Target again; the pet's portrait icon (GetPetIcon, plain only) in its member entry (ic); m133: REVIEW OF m132: Smart Y's party pick casts once a fight per member (wc-pb-<unit> cleared by the secure Y, and the party picks by a roster change in a fight; PM.picksSync tells the app); PM.fightKeys counts a pet out, and a fight's start ignores game windows only then (solo with Party mode off keeps the window's navigation); PM.PROMPTS + the controller roll frame and GroupLootFrame2-4, and Interact's "dialogs" capture is a prompt (PM.PROMPT_HOLDERS); m132: PARTY MODE USABLE IN FIGHTS (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): a fight's start with Party mode allowed never steps the router aside for a game window (a loot roll / popup at the pull: every key and Select carried), binds Select solo and with an invite waiting too (PM.selWant), and keeps the player's own m34 chords off the party layers while grouped or on (PM.fightKeys); nothing in a fight turns Party mode off (the fight-taker note and its PLAYER_REGEN_ENABLED switch-off gone); out of combat a prompt (GroupLootFrame1, StaticPopup1-4, ReadyCheckFrame: PM.PROMPTS) only suspends it; in a fight Y never opens the player menu: the In combat action, else Smart Y's party buff armed before the fight (wc-pb-<unit>), else Target; partycfg's Smart Y picks in fights too; m131: PARTY MODE'S ADAPTIVE ROWS AND THE PET (the user, 2026-11-11: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate", "WHEN NO PET MAKE THE PLAYER FULL SIZED", "MAKE THE PET A BIT SMALLER"): the pick runs over you, your pet (only while one plainly exists; [@pet,exists] in the secure code) and party1..4 (PM.units, the pick index, the roster's count and its new pet driver, every snippet's unit walk); the D-pad moves the pick GEOMETRICALLY over min(n, 3) rows whose bottom max(0, n - 3) rows hold two cells (Up / Down between rows, Left / Right inside a shared row, no wrap; OV.partyNav = the PARTY-NAV snippet body = the app's PartyModel.nav); the pet's own pick cell (party row col 5), casts / Target / Touch on unit "pet"; the roster's driver keeps the picked unit when it is still there (a pet coming out no longer moves the pick to another person), else clamps; m130: A PLATE'S TAP DECIDES ONCE A PRESS, ON THE CELL ITSELF (review, 2026-11-11): the PARTYPICK snippet is wrapped on the party row's own cells 0-4 (no WowCompanionPartyPick buttons behind a "click" relay, whose own Target / spell could miss its edge), the first edge of a press decides and the later ones re-use it (wc-pdec), one partybox a press (wc-pseq); m129: PARTY MODE, ONE PICK AND ONE COLUMN (party_design.md and the user's decisions 2026-11-11): wc-box is the only pick and every writer sets wc-box + wc-u together (PARTYFLIP on clamps it and sets wc-u; a state driver re-clamps it after a roster change, in fights too; the bottom's plates pick through the hidden WowCompanionPartyPick1..5 buttons, party cols 0-4); the D-pad's Up / Down move the pick in a straight line, Left / Right do nothing (the user: "this will need to support raids at some point" - kept for raid navigation, never assignable); range from ONE place (UnitInRange, checked plainly true: WC.padMap.party.rng, Hub reads it too); NO HEALTH OR MANA FOR THE BOTTOM: the drawn-fill read (m86), the estimate and the hit / cast counts (m79 / m96 / m98), the party UNIT_HEALTH / UNIT_COMBAT registrations and the combat log (m92 / m95-97 / m112) retired - only the give-back of the Advanced Combat Logging we turned on stays (aclOurs / aclReset1); m128: THE MODEL'S EATING / DRINKING RATE FOLLOWS WHAT Y USES (the user's 2026-11-11 order rule, review): OV.smartItem came from the old fixed food-then-drink pick, so with Water above Food Y drank while the drink aura took the FOOD item's (absent) mana rate and an early-stopped drink gave no mana; now each kind keeps the item Y last armed for it (OV.smartEat), and the why line names the step the walk chose; m127: SMART Y v2 (the user, 2026-11-11): TRACKING NEVER ON Y ("I dont think that I want to have the tracking abilities to be selectable here": OV.isTracking, in Manners' pick and press, the Add list and the add, Party mode's chooser); MANNERS A ROW OF ITS OWN that only buffs OTHER players (never you, a bare /use or tracking; at the pick and at the press); ONE ORDERED LIST ("it shouldnt hardcode food and water as first and second, let people move spell priorities above them": typed rows food / drink / manners / { ids }, walked top to bottom by OV.smartWalk; the v2 saved-variable migration in sbdb); m126: THE HIT RULE LOWERS THE MODEL, NOT A 90 S FLOOR (the user, 2026-11-11: "I am consistently getting a food recommendation long after sitting at full hp for a long long while"; the log: "hp 50% via hit rule ... picked food" for 90 s after every fight with a hit): a fight's end with hits takes about 6 % a hit (at most half) off the model's health once; the model's own regen brings it back, and food stops at the 80 % line (plain facts only: the hit count, the class / Spirit regen); m125: A COOLDOWN THAT HAS RUN OUT IS GONE (the user, 2026-11-10: "about 50% of the time when I press a skill and I know it should show a gcd its still not showing a gcd"): a held GCD / cooldown was dropped only by a SPELL_UPDATE_COOLDOWN saying "not active", which the game often skips at the GCD's end; the stale entry then matched the next GCD (same kind, and in a fight no plain time to compare) and the new one was never sent. An entry past its end now counts as none, so every press starts a fresh one; m124: THE IN-COMBAT SPELLS FOLLOW THE RANK THAT CASTS (the user, 2026-11-10: Serpent Sting "its casting but not triggering a gcd or looking like it cast visually and also it doesn't show range properly which seems to be an issue on my shaman as well"; the Thor's log: the entry kept Rank 1's id 1978 while "/cast Serpent Sting" fires Rank 2, 13549): at login and on every SPELLS_CHANGED each entry's id / icon is set to the spell its NAME casts, so the cooldown, cast and range pictures read the rank that fires; m123: Y opens the target radial in a fight too (the user, 2026-11-10: "pressing y in combat is opening the context menu on the top screen. this should open on the bottom screen and hide on top"): the GROW no longer sends a bare Y to the game's Inspect menu; a fight spell / Smart Y on Y still wins, the Y glyph keeps the GROW rule; m122: the "soft" document retired (the LB picture shows no line over you: the user, "Scrap the soft target bit" ... "remove the L target"); m121: the LB picture's top line - what LB ALONE is bound to (lbmap tap / tapn, read from the game) and what you soft-target now (the "soft" document: soft enemy / friend / interact names, on change); m120: the Y in the layout's own glyph set (Nintendo = the white Gamepad_Rev_Y; the user: "why is the Y yellow when im using the nintendo glyphs?"); the game's X over an NPC trumps the Y also when the game will not say it is the same unit (secret reads count as the same); m119: the inspect glyph is the game's Y on every layout (the user: "the inspect glyph is Y not X"); m118: the target bar wears Hub's OWN prompt right of the bar (the user: "it needs to be to the right with our custom Icon"): Spells only says the letter (WC.tgPrompt), no glyph of ours on the bar; m117: the Y glyph over the nameplate again AND a smaller one beside the target bar's name (the user: "the glyphs still need to appear over the name plates"); the GROW rule alone for Hub's nameplate hiding (WC.tgGrown; "the hide name plate needs to have the same rules as the hide glyph"); m116 is the hunt build's; m115: the Y glyph beside the name on Hub's target bar while the bar shows (the user: "it should have the button glyph"); m112: the combat log (m92 / m95-97) ONLY while Party mode is allowed (WC.partyOk; the user, 2026-11-09: "Only while Party mode is on"); our Advanced Combat Logging given back when it is not (aclOurs; once for 1.0.17 / 1.0.18, aclReset1); m111 is the hunt build's; m110: Party mode's picked unit and the LB map for Hub's own party frames (WC.padMap.party.box / .lb, read only); m108: the several spell radials (m105) taken out of 1.0.18 (bisect test21: with them the loot window's close ran SetPreferredGamepadInteractTarget tainted by this add-on); one radial as in 1.0.17; m107: Manners' PreClick / PostClick are never run from our code (its code ran as ours: the taint log's buff frame / gamepad binding stack blamed on WowCompanionSpells); its armed prompt is only read; m106: the Y glyph over the target is OUR texture with the game's atlas (no Blizzard InputIconTextureFrameTemplate: its code ran tainted and tainted the gamepad UI -> SetPreferredGamepadInteractTarget forbidden; the taint log, 2026-11-08); m105: a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand); m104: the LB party-target map ("lbmap": which LB + button targets you / party1..4, read from the game's own bindings) for the app's LB view; m103: the game's X (interact) glyph over an NPC target trumps our Y glyph (the user, 2026-11-07); Trail's friendly nameplates now follow a friendly target; m102: the target radial and its Y glyph follow the controller's GROW (the user: "I want it to go away when I /startattack, same rules as the button grow animation"): gone while a fight or an attack is on and not given back by B, back after B; m101: THE TARGET RADIAL (the user, 2026-11-07): out of a fight, a bare Y with a target opens the app's radial (wc-kind "tradial", no game action; Quests q51 reads the target's menu) and the game's own Y glyph shows over the target (its nameplate, else beside the target frame); m100: Party mode EXPERIMENTAL, off by default (Hub hub25 WC.partyOk): Select stays the game's key and Party mode ends (out of combat) while it is not allowed; m99: B in a fight - the first press gives the bars back AND stops the attack (the target kept), the next one clears the target; Smart Y's fight buff only when it was missing at the fight's start, once a fight; m98: each member's live CAST count (cs, UNIT_SPELLCAST_SUCCEEDED) for the app's mana estimate (the user: "The mana bars always show 100%"); m97: the combat log's stop and start a moment APART (in the same instant the game wrote nothing - test12 measured 2.5 min late again), a "clog" tick report every 12 stops; m96: each member's live HIT COUNTS (cw wounds, cc crits, ch heals: UNIT_COMBAT, amounts hidden) for the app's calibrated estimate; the combat log written out every 5 s OUT of a fight (in a fight the game ignores it - measured); m95: in a fight the combat log is stopped and started every 3 s (the game writes it only every ~5 min otherwise; the user picked "Try the restart trick"), its chat lines hidden; m94: m93's snippet comment held the word f-u-n-c-t-i-o-n, which the game's secure checker refuses even in a comment - every A / X / Y / B / D-pad press did nothing (the user, test9); m93: SMART Y IN A FIGHT - with no fight spell on Y (or given back by B), Y casts the top buff of your Smart buff list (wc-smarty-cb, armed out of combat); m92: each party member's GUID (g) for the app's combat-log health; Advanced Combat Logging and the combat log switched on at login (the user's ruling 2026-11-07); m91: the party row's column 36 is a secure /startattack cell (WC.atkCell: Hub's Start attack on hostile target); m90: after a fight with hits taken, food is due (90 s, until eating) - the game's eating rule; m89: a hit with a hidden amount counts as 6 % of the max health (Smart Y food by hits taken); m88: UNIT_COMBAT seen / hidden-amount counts in the why line (uc); m87: Y is routed while Smart Y is on, even with no In-combat spell on Y (Smart Y never heard a bare Y before); m86: health read from the DRAWN bar fill (texture width / bar width) when the value is secret; your own cell from the player frame first; m85: a party member's error no longer drops the party document (reported once, probe partyerr); Manners' prompt always hidden; m84: your own party cell takes a plain reading before the vitals' estimate (hs vit:<src>); m83: party members found by the party count / name too (UnitExists may be secret); m82: the party roster looked at again 2 / 5 / 10 s after a login (tokens come late); m81: a fight spell's cooldown starts when its cast lands (UNIT_SPELLCAST_SUCCEEDED: Raptor Strike's swing) and stands against GCD / inactive reads; a failed tooltip cooldown read is tried again; m80: a party member out of range by the game's UnitInRange when no spell answers (rng); m79: party health read through any plain reader (the unit, its percent, the game's party bars) before the estimate, its source in the document (hs); m78: MANNERS ON SMART Y (after food / water and your buffs; its prompt hidden); m77: PARTY MODE (PARTY_BUILD.md: the party pad, Select, the party row and documents); m76: Smart Y On / Off per character (off by default: Y as before Smart Y); m75: Smart Y's buff before food / drink when the mana covers it; every fight spell's cooldown; m74: Smart Y uses a quest's item on its objective target; m73: WC.vitals() for other add-ons (HUD mode's resource bar); m72: the vitals diagnostic removed (its secure snippet errored on every load); m71: the not-enough-mana set for the app's spell pictures; m70: Smart Y's health / mana MODEL where every reader is secret (UNIT_COMBAT, cast costs, regen); m69: the diagnostic round 5 (events: regen rate, UNIT_COMBAT, the combat log, food auras); m68: the diagnostic round 4 (GUID percent, the calculator by name, the secure env); m67: the diagnostic round 3 (heal prediction, curves, a status bar); m66: the diagnostic in short lines, the queries with arguments; m65: the vitals DIAGNOSTIC (one read-only cap line per load: what is secret and why); m64: Smart Y reads health / mana through whatever this client leaves plain (secret values); m63: Smart Y's food / drink found by the item's class too, and why nothing was picked; m62: Smart buffs (the player's buff rows after food / water, OR rows by a wheel); m61: Smart Y (food / drink from the bags out of combat, nothing targeted); m60: a pole in hand, X still interacts when there is something to interact with; m59: a fishing pole in the main hand makes a bare X Fishing / Interact; m58: the forms' own In-combat spells get their state too (mana / range tint); m153 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/multi-radial-v2's m150c next to m152, both kept; m150c: SEVERAL SPELL RADIALS back (feat/multi-radial-v2; m105 of 1.0.18): a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand), rank up walks every radial (Radial.lua q3); m149 SMART RANGE WITHOUT THE SCRIPT PROMPT (the user, 2026-11-12: "What the hell is this custom script pop up? I dont remember us talking about that"): the game asks before a macro runs a /run script line, so our macro's two lines are now "/click DSFSR0" / "/click DSFSR1" on our own hidden plain buttons (a plain macro command, no prompt); a macro made with the old /run lines is still ours and is rewritten; m148 SMART RANGE: WHO HAS IT (the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Smart Range is offered by the player's CLASS (UnitClass's file token: OV.SR_CLASSES) - Warrior and Hunter on their buttons, a Druid ONLY on the Bear Form fight set (formFightBy[who][Bear Form / Dire Bear Form], "DSF Bear <button>", run by the router as the form's "wc-ffm-<form>-<pos>"); every other class and place: no box, srToggle / srPut / srClear / srMove refused ("class" / "bear" / "form"); the padmap doc's `sro` (c = the caster sets, f = the forms, sw = the next-swing attacks the character knows: the Melee chooser lists only those), the ff entries carry the halves and `ffsr` the checked empty form boxes; m147 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"; the m146 ruling "Hide text and sound"): DSF_SR0 / DSF_SR1 keep and give back the error SOUND too (Sound_EnableSFX: an error that plays a sound kit, not the voice), each the player's own value; the base X / Y / A are re-armed whenever the macro sync changes what is made (a renamed / missing "DSF Y" never left on the face); no macro is made, renamed or deleted before the game has loaded the macros (the first UPDATE_MACROS, or any macro counted), and a second copy of one of ours is deleted; m146 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range ... this should be per button/ button modifier combo"; "I am completely fine with saving macros for the addon"): a button's In-combat entry may hold a Melee half (a next-swing attack only, OV.srSwing) and a Range half; both = ONE saved character macro per button ("DSF ZR+Up": SR0, melee, range, SR1; OV.srSync, out of combat only, only our own macros touched), the router runs it by name ("wc-ftm-<slot>", the faces' "wc-fight-mname"); one half = that spell, the plain press; DSF_SR0 / DSF_SR1 keep and give back the player's own error-speech value ("Hide text and sound", the one CVar exception); the documents carry sr / h / rg / mn / se and the slot's `sr` box (m145 was the unmerged pair-proof branch); m144 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): rankSync follows the top rank again for every In-combat entry EXCEPT one picked on purpose (`lo`) and one whose new rank is still this load's rank-up prompt (Spells s9 WC.spellsNewsHas; run a moment after SPELLS_CHANGED so the news is in), so a missed prompt never leaves a fight button on the old rank; `lo` is set only by the player's own puts (a backup restore, PadTabCtl p45 keepOn, keeps the entry's earlier mark, never a fresh one) and no longer needs the rank text (any other id of the same name than the top is lower); the router's spell attribute casts the entry's numeric id (the exact rank with no rank text needed); a macro body built while a lower rank's text had not loaded is rebuilt out of combat on SPELL_TEXT_UPDATE / the fight's end; m143 RANK UP ON THE BUTTONS (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): OV.rkRun upgrades every lower copy at the player's A (padtab 38 + the spell's two taps), WC.rankUpList feeds Spells s8 `rk`, Book's deliberate lower ranks (OV.lowdb, `lo`) are never touched; "Keep the exact rank": In-combat spells cast as "Name(Rank N)" (OV.castName) and rankSync no longer repoints an entry whose own id is still a rank of that spell; m142 m142 (review): the default follows a SHOWN stance bar only (OV.barForm: in a form, the game's bonus bar up and its ForActiveStance first slot; Ghost Wolf / Travel Form / a Paladin aura lay no bar, so the plain set stays), formLearn keeps only a shown bar's slot, WC.padMap.stanceShown for Book / PadTabCtl, a stance change with the room open re-syncs it; m142: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): WC.padMap.formLearn for Book b49's bind (the active form's first slot kept before the place); OV.feSlot takes the game's own ForActiveStance first slot for the ACTIVE form when it is not kept yet (formSlot stays the kept one: Book's own fallback names itself `game`); PadTabCtl p44 defaults the room's form to the active one; m141: THE FIGHT LAYER ON EVERY BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): putFight takes the base X / Y / A (their fight store faceBy: the router's face button runs the command / item / mount's fight text as its fight action, OV.ftBody) and a form's own set (`form`: formFightBy, "wc-ff-<form>-<pos>" = its fight text); a binding there is refused ("fixed" / "form": no chord of ours); their WoW Defaults untouched; the documents' `cf` / `ff` carry `t` / `key`; OV.fightAt / the rank sync / the state list leave them out (no spell); m140: int/1429, the five branches above in one file; m132 (ps-noloc-guide): AN ITEM THAT STARTS THE POLESTAR STEP'S QUEST ON Y (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): while the app's light blue Polestar row is picked (Map.lua WC.pnav.picked) and Polestar's step is an item-started quest's accept with the item in the bags (pstep it / ih), that item is Y's quest item (wc-qitem-u "bag": used from the bags on a bare Y out of a fight with nothing targeted, no unit - with a target Y keeps the target radial and its glyph; a target's own quest item first); m133 (ctl-sets): THE FIGHT LAYER'S CHORDS FOLLOW THE LIVE SLOT, B AND PARTY MODE (review of m132, 2026-11-11; the user's ruling the same day: "Build a fight-only layer"): one secure body (OV.fbSnip) decides each chord from what the router would do with the press now - the live slot under the chord (its page: "wc-fbs-<slot>" a fight-layer binding, "wc-ft-<slot>" a fight text) and B's give-back; a page with no fight-layer entry and a give-back leave the WoW Defaults binding (Jump) on the chord, never the action button it hides; Party mode (also switched on mid-fight) gives every chord to the router its pad reads (the m77 rule); run by the header's [combat] snippet, at the fight's start (SecureHandlerExecute), on every router key-down, the give-back / re-arm buttons and PARTYFLIP; always the header's own override bindings; m132 (ctl-sets): THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"): the In combat tab's command / binding / item / mount applies ONLY in fights, the button's WoW Defaults assignment stays as it is out of combat; one fight-layer entry per button (fightBy[slot], per character: a fight spell OR a whole-button thing, `t` = command / bind / item / mount, the newer wins); a command / item / mount is the router's pre-armed per-slot fight text (OV.ftBody, "wc-ft-<slot>", switched by the [combat] attribute driver as the fight spells); a binding, and a WoW Defaults binding under a fight-layer entry, flip their CHORD in the header's ONFIGHT state snippet from attributes armed out of combat (OV.fbPlan / fbArm, "wc-fb-*"); putFight, putCombat over a binding allowed, OV.ftRef in the documents (`c.t`, `c.key`, no id); m136: COMBAT NAV STEP 5b (combat_nav_design.md, the user 2026-11-11): a game window open at a fight's start with nothing of ours holding it (not a prompt, not the game menu) gets its NAMED close on B ("wc-pull-close", routerBind): the first bare B is /click <close> then /stopattack and the snippet spends the name; m135: COMBAT NAV STEP 4 (combat_nav_design.md, the user 2026-11-11): in room mode B is the room's own B (Interact's sink, PAD2: the app's B chain), and LT + RT + B is the secure escape - the snippet sends it to "wc-esc" (Interact's leave button), which clears the room mode itself; m134 (combat-nav): COMBAT NAV STEP 2 (combat_nav_design.md; the user's decision 1, 2026-11-11: "those scenarios should be built on the bottom screen. If we are in the game menu though ... it should be locked until the game menu closes. That's the only valid example"): a fight's start carries every key whatever is open (a room, loot, a pop-up, a ready check, a loot roll); only the game menu (R.menuOpen) keeps the router aside then; routerCheck waits from PLAYER_REGEN_DISABLED to the lockdown (fightNow.on), so Interact's fight-start capture change no longer clears the carried keys when PadMap's handler ran first; m134 (party-combat): PLAYER / PET ROW AND HIGHLIGHTING = TARGETING (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player and not have the green dot. Also the a button glyph on them needs to be removed since highlighting it should target and a will be whatever spell is bound"): with a pet out you and the pet share the FIRST row (the pet on the right), the party members fill the rows under it by the adaptive rule among themselves (1-2 full rows, 3: the bottom two share, 4: 2x2); no pet: you full width (OV.partyNav(n, box, dir, pet) = the PARTY-NAV snippet body = the app's PartyModel.nav); a D-pad move of the pick and a plate's pick TARGET the new unit in the same secure click (type target, in fights too), the picked plate's tap is the Touch spell, else Target again; the pet's portrait icon (GetPetIcon, plain only) in its member entry (ic); m133: REVIEW OF m132: Smart Y's party pick casts once a fight per member (wc-pb-<unit> cleared by the secure Y, and the party picks by a roster change in a fight; PM.picksSync tells the app); PM.fightKeys counts a pet out, and a fight's start ignores game windows only then (solo with Party mode off keeps the window's navigation); PM.PROMPTS + the controller roll frame and GroupLootFrame2-4, and Interact's "dialogs" capture is a prompt (PM.PROMPT_HOLDERS); m132: PARTY MODE USABLE IN FIGHTS (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): a fight's start with Party mode allowed never steps the router aside for a game window (a loot roll / popup at the pull: every key and Select carried), binds Select solo and with an invite waiting too (PM.selWant), and keeps the player's own m34 chords off the party layers while grouped or on (PM.fightKeys); nothing in a fight turns Party mode off (the fight-taker note and its PLAYER_REGEN_ENABLED switch-off gone); out of combat a prompt (GroupLootFrame1, StaticPopup1-4, ReadyCheckFrame: PM.PROMPTS) only suspends it; in a fight Y never opens the player menu: the In combat action, else Smart Y's party buff armed before the fight (wc-pb-<unit>), else Target; partycfg's Smart Y picks in fights too; m131: PARTY MODE'S ADAPTIVE ROWS AND THE PET (the user, 2026-11-11: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate", "WHEN NO PET MAKE THE PLAYER FULL SIZED", "MAKE THE PET A BIT SMALLER"): the pick runs over you, your pet (only while one plainly exists; [@pet,exists] in the secure code) and party1..4 (PM.units, the pick index, the roster's count and its new pet driver, every snippet's unit walk); the D-pad moves the pick GEOMETRICALLY over min(n, 3) rows whose bottom max(0, n - 3) rows hold two cells (Up / Down between rows, Left / Right inside a shared row, no wrap; OV.partyNav = the PARTY-NAV snippet body = the app's PartyModel.nav); the pet's own pick cell (party row col 5), casts / Target / Touch on unit "pet"; the roster's driver keeps the picked unit when it is still there (a pet coming out no longer moves the pick to another person), else clamps; m130: A PLATE'S TAP DECIDES ONCE A PRESS, ON THE CELL ITSELF (review, 2026-11-11): the PARTYPICK snippet is wrapped on the party row's own cells 0-4 (no WowCompanionPartyPick buttons behind a "click" relay, whose own Target / spell could miss its edge), the first edge of a press decides and the later ones re-use it (wc-pdec), one partybox a press (wc-pseq); m129: PARTY MODE, ONE PICK AND ONE COLUMN (party_design.md and the user's decisions 2026-11-11): wc-box is the only pick and every writer sets wc-box + wc-u together (PARTYFLIP on clamps it and sets wc-u; a state driver re-clamps it after a roster change, in fights too; the bottom's plates pick through the hidden WowCompanionPartyPick1..5 buttons, party cols 0-4); the D-pad's Up / Down move the pick in a straight line, Left / Right do nothing (the user: "this will need to support raids at some point" - kept for raid navigation, never assignable); range from ONE place (UnitInRange, checked plainly true: WC.padMap.party.rng, Hub reads it too); NO HEALTH OR MANA FOR THE BOTTOM: the drawn-fill read (m86), the estimate and the hit / cast counts (m79 / m96 / m98), the party UNIT_HEALTH / UNIT_COMBAT registrations and the combat log (m92 / m95-97 / m112) retired - only the give-back of the Advanced Combat Logging we turned on stays (aclOurs / aclReset1); m128: THE MODEL'S EATING / DRINKING RATE FOLLOWS WHAT Y USES (the user's 2026-11-11 order rule, review): OV.smartItem came from the old fixed food-then-drink pick, so with Water above Food Y drank while the drink aura took the FOOD item's (absent) mana rate and an early-stopped drink gave no mana; now each kind keeps the item Y last armed for it (OV.smartEat), and the why line names the step the walk chose; m127: SMART Y v2 (the user, 2026-11-11): TRACKING NEVER ON Y ("I dont think that I want to have the tracking abilities to be selectable here": OV.isTracking, in Manners' pick and press, the Add list and the add, Party mode's chooser); MANNERS A ROW OF ITS OWN that only buffs OTHER players (never you, a bare /use or tracking; at the pick and at the press); ONE ORDERED LIST ("it shouldnt hardcode food and water as first and second, let people move spell priorities above them": typed rows food / drink / manners / { ids }, walked top to bottom by OV.smartWalk; the v2 saved-variable migration in sbdb); m126: THE HIT RULE LOWERS THE MODEL, NOT A 90 S FLOOR (the user, 2026-11-11: "I am consistently getting a food recommendation long after sitting at full hp for a long long while"; the log: "hp 50% via hit rule ... picked food" for 90 s after every fight with a hit): a fight's end with hits takes about 6 % a hit (at most half) off the model's health once; the model's own regen brings it back, and food stops at the 80 % line (plain facts only: the hit count, the class / Spirit regen); m125: A COOLDOWN THAT HAS RUN OUT IS GONE (the user, 2026-11-10: "about 50% of the time when I press a skill and I know it should show a gcd its still not showing a gcd"): a held GCD / cooldown was dropped only by a SPELL_UPDATE_COOLDOWN saying "not active", which the game often skips at the GCD's end; the stale entry then matched the next GCD (same kind, and in a fight no plain time to compare) and the new one was never sent. An entry past its end now counts as none, so every press starts a fresh one; m124: THE IN-COMBAT SPELLS FOLLOW THE RANK THAT CASTS (the user, 2026-11-10: Serpent Sting "its casting but not triggering a gcd or looking like it cast visually and also it doesn't show range properly which seems to be an issue on my shaman as well"; the Thor's log: the entry kept Rank 1's id 1978 while "/cast Serpent Sting" fires Rank 2, 13549): at login and on every SPELLS_CHANGED each entry's id / icon is set to the spell its NAME casts, so the cooldown, cast and range pictures read the rank that fires; m123: Y opens the target radial in a fight too (the user, 2026-11-10: "pressing y in combat is opening the context menu on the top screen. this should open on the bottom screen and hide on top"): the GROW no longer sends a bare Y to the game's Inspect menu; a fight spell / Smart Y on Y still wins, the Y glyph keeps the GROW rule; m122: the "soft" document retired (the LB picture shows no line over you: the user, "Scrap the soft target bit" ... "remove the L target"); m121: the LB picture's top line - what LB ALONE is bound to (lbmap tap / tapn, read from the game) and what you soft-target now (the "soft" document: soft enemy / friend / interact names, on change); m120: the Y in the layout's own glyph set (Nintendo = the white Gamepad_Rev_Y; the user: "why is the Y yellow when im using the nintendo glyphs?"); the game's X over an NPC trumps the Y also when the game will not say it is the same unit (secret reads count as the same); m119: the inspect glyph is the game's Y on every layout (the user: "the inspect glyph is Y not X"); m118: the target bar wears Hub's OWN prompt right of the bar (the user: "it needs to be to the right with our custom Icon"): Spells only says the letter (WC.tgPrompt), no glyph of ours on the bar; m117: the Y glyph over the nameplate again AND a smaller one beside the target bar's name (the user: "the glyphs still need to appear over the name plates"); the GROW rule alone for Hub's nameplate hiding (WC.tgGrown; "the hide name plate needs to have the same rules as the hide glyph"); m116 is the hunt build's; m115: the Y glyph beside the name on Hub's target bar while the bar shows (the user: "it should have the button glyph"); m112: the combat log (m92 / m95-97) ONLY while Party mode is allowed (WC.partyOk; the user, 2026-11-09: "Only while Party mode is on"); our Advanced Combat Logging given back when it is not (aclOurs; once for 1.0.17 / 1.0.18, aclReset1); m111 is the hunt build's; m110: Party mode's picked unit and the LB map for Hub's own party frames (WC.padMap.party.box / .lb, read only); m108: the several spell radials (m105) taken out of 1.0.18 (bisect test21: with them the loot window's close ran SetPreferredGamepadInteractTarget tainted by this add-on); one radial as in 1.0.17; m107: Manners' PreClick / PostClick are never run from our code (its code ran as ours: the taint log's buff frame / gamepad binding stack blamed on WowCompanionSpells); its armed prompt is only read; m106: the Y glyph over the target is OUR texture with the game's atlas (no Blizzard InputIconTextureFrameTemplate: its code ran tainted and tainted the gamepad UI -> SetPreferredGamepadInteractTarget forbidden; the taint log, 2026-11-08); m105: a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand); m104: the LB party-target map ("lbmap": which LB + button targets you / party1..4, read from the game's own bindings) for the app's LB view; m103: the game's X (interact) glyph over an NPC target trumps our Y glyph (the user, 2026-11-07); Trail's friendly nameplates now follow a friendly target; m102: the target radial and its Y glyph follow the controller's GROW (the user: "I want it to go away when I /startattack, same rules as the button grow animation"): gone while a fight or an attack is on and not given back by B, back after B; m101: THE TARGET RADIAL (the user, 2026-11-07): out of a fight, a bare Y with a target opens the app's radial (wc-kind "tradial", no game action; Quests q51 reads the target's menu) and the game's own Y glyph shows over the target (its nameplate, else beside the target frame); m100: Party mode EXPERIMENTAL, off by default (Hub hub25 WC.partyOk): Select stays the game's key and Party mode ends (out of combat) while it is not allowed; m99: B in a fight - the first press gives the bars back AND stops the attack (the target kept), the next one clears the target; Smart Y's fight buff only when it was missing at the fight's start, once a fight; m98: each member's live CAST count (cs, UNIT_SPELLCAST_SUCCEEDED) for the app's mana estimate (the user: "The mana bars always show 100%"); m97: the combat log's stop and start a moment APART (in the same instant the game wrote nothing - test12 measured 2.5 min late again), a "clog" tick report every 12 stops; m96: each member's live HIT COUNTS (cw wounds, cc crits, ch heals: UNIT_COMBAT, amounts hidden) for the app's calibrated estimate; the combat log written out every 5 s OUT of a fight (in a fight the game ignores it - measured); m95: in a fight the combat log is stopped and started every 3 s (the game writes it only every ~5 min otherwise; the user picked "Try the restart trick"), its chat lines hidden; m94: m93's snippet comment held the word f-u-n-c-t-i-o-n, which the game's secure checker refuses even in a comment - every A / X / Y / B / D-pad press did nothing (the user, test9); m93: SMART Y IN A FIGHT - with no fight spell on Y (or given back by B), Y casts the top buff of your Smart buff list (wc-smarty-cb, armed out of combat); m92: each party member's GUID (g) for the app's combat-log health; Advanced Combat Logging and the combat log switched on at login (the user's ruling 2026-11-07); m91: the party row's column 36 is a secure /startattack cell (WC.atkCell: Hub's Start attack on hostile target); m90: after a fight with hits taken, food is due (90 s, until eating) - the game's eating rule; m89: a hit with a hidden amount counts as 6 % of the max health (Smart Y food by hits taken); m88: UNIT_COMBAT seen / hidden-amount counts in the why line (uc); m87: Y is routed while Smart Y is on, even with no In-combat spell on Y (Smart Y never heard a bare Y before); m86: health read from the DRAWN bar fill (texture width / bar width) when the value is secret; your own cell from the player frame first; m85: a party member's error no longer drops the party document (reported once, probe partyerr); Manners' prompt always hidden; m84: your own party cell takes a plain reading before the vitals' estimate (hs vit:<src>); m83: party members found by the party count / name too (UnitExists may be secret); m82: the party roster looked at again 2 / 5 / 10 s after a login (tokens come late); m81: a fight spell's cooldown starts when its cast lands (UNIT_SPELLCAST_SUCCEEDED: Raptor Strike's swing) and stands against GCD / inactive reads; a failed tooltip cooldown read is tried again; m80: a party member out of range by the game's UnitInRange when no spell answers (rng); m79: party health read through any plain reader (the unit, its percent, the game's party bars) before the estimate, its source in the document (hs); m78: MANNERS ON SMART Y (after food / water and your buffs; its prompt hidden); m77: PARTY MODE (PARTY_BUILD.md: the party pad, Select, the party row and documents); m76: Smart Y On / Off per character (off by default: Y as before Smart Y); m75: Smart Y's buff before food / drink when the mana covers it; every fight spell's cooldown; m74: Smart Y uses a quest's item on its objective target; m73: WC.vitals() for other add-ons (HUD mode's resource bar); m72: the vitals diagnostic removed (its secure snippet errored on every load); m71: the not-enough-mana set for the app's spell pictures; m70: Smart Y's health / mana MODEL where every reader is secret (UNIT_COMBAT, cast costs, regen); m69: the diagnostic round 5 (events: regen rate, UNIT_COMBAT, the combat log, food auras); m68: the diagnostic round 4 (GUID percent, the calculator by name, the secure env); m67: the diagnostic round 3 (heal prediction, curves, a status bar); m66: the diagnostic in short lines, the queries with arguments; m65: the vitals DIAGNOSTIC (one read-only cap line per load: what is secret and why); m64: Smart Y reads health / mana through whatever this client leaves plain (secret values); m63: Smart Y's food / drink found by the item's class too, and why nothing was picked; m62: Smart buffs (the player's buff rows after food / water, OR rows by a wheel); m61: Smart Y (food / drink from the bags out of combat, nothing targeted); m60: a pole in hand, X still interacts when there is something to interact with; m59: a fishing pole in the main hand makes a bare X Fishing / Interact; m58: the forms' own In-combat spells get their state too (mana / range tint); m152 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/stick-binds's m150 next to m151, both kept; m150 STICK BUTTONS (GitHub #78, 1.0.18 player report: "No way to remap auto run to L3 on contrller"): the Controller tab's WoW Defaults gets L3 / R3 (positions 9 / 10, BINDS.STICK) for the m34 bindings only (Jump, Interact, Auto Run, Walk / Run), bare or with ZL ("SHIFT-PADLSTICK"), per character in the same bindStore ("1:9" ...), the router's SetOverrideBinding on our own header out of combat (never saved); no bar slot, no fight layer, no command / spell; a stick the game takes back is bound once more (read in the plain and the gamepad context, m7's lesson), and lost again within OV.stk.WINDOW s it is "taken": no longer bound, the doc's sticks entry says st = "taken" (the room says so) until the player puts or clears it again; m149 SMART RANGE WITHOUT THE SCRIPT PROMPT (the user, 2026-11-12: "What the hell is this custom script pop up? I dont remember us talking about that"): the game asks before a macro runs a /run script line, so our macro's two lines are now "/click DSFSR0" / "/click DSFSR1" on our own hidden plain buttons (a plain macro command, no prompt); a macro made with the old /run lines is still ours and is rewritten; m148 SMART RANGE: WHO HAS IT (the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Smart Range is offered by the player's CLASS (UnitClass's file token: OV.SR_CLASSES) - Warrior and Hunter on their buttons, a Druid ONLY on the Bear Form fight set (formFightBy[who][Bear Form / Dire Bear Form], "DSF Bear <button>", run by the router as the form's "wc-ffm-<form>-<pos>"); every other class and place: no box, srToggle / srPut / srClear / srMove refused ("class" / "bear" / "form"); the padmap doc's `sro` (c = the caster sets, f = the forms, sw = the next-swing attacks the character knows: the Melee chooser lists only those), the ff entries carry the halves and `ffsr` the checked empty form boxes; m147 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"; the m146 ruling "Hide text and sound"): DSF_SR0 / DSF_SR1 keep and give back the error SOUND too (Sound_EnableSFX: an error that plays a sound kit, not the voice), each the player's own value; the base X / Y / A are re-armed whenever the macro sync changes what is made (a renamed / missing "DSF Y" never left on the face); no macro is made, renamed or deleted before the game has loaded the macros (the first UPDATE_MACROS, or any macro counted), and a second copy of one of ours is deleted; m146 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range ... this should be per button/ button modifier combo"; "I am completely fine with saving macros for the addon"): a button's In-combat entry may hold a Melee half (a next-swing attack only, OV.srSwing) and a Range half; both = ONE saved character macro per button ("DSF ZR+Up": SR0, melee, range, SR1; OV.srSync, out of combat only, only our own macros touched), the router runs it by name ("wc-ftm-<slot>", the faces' "wc-fight-mname"); one half = that spell, the plain press; DSF_SR0 / DSF_SR1 keep and give back the player's own error-speech value ("Hide text and sound", the one CVar exception); the documents carry sr / h / rg / mn / se and the slot's `sr` box (m145 was the unmerged pair-proof branch); m144 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): rankSync follows the top rank again for every In-combat entry EXCEPT one picked on purpose (`lo`) and one whose new rank is still this load's rank-up prompt (Spells s9 WC.spellsNewsHas; run a moment after SPELLS_CHANGED so the news is in), so a missed prompt never leaves a fight button on the old rank; `lo` is set only by the player's own puts (a backup restore, PadTabCtl p45 keepOn, keeps the entry's earlier mark, never a fresh one) and no longer needs the rank text (any other id of the same name than the top is lower); the router's spell attribute casts the entry's numeric id (the exact rank with no rank text needed); a macro body built while a lower rank's text had not loaded is rebuilt out of combat on SPELL_TEXT_UPDATE / the fight's end; m143 RANK UP ON THE BUTTONS (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): OV.rkRun upgrades every lower copy at the player's A (padtab 38 + the spell's two taps), WC.rankUpList feeds Spells s8 `rk`, Book's deliberate lower ranks (OV.lowdb, `lo`) are never touched; "Keep the exact rank": In-combat spells cast as "Name(Rank N)" (OV.castName) and rankSync no longer repoints an entry whose own id is still a rank of that spell; m142 m142 (review): the default follows a SHOWN stance bar only (OV.barForm: in a form, the game's bonus bar up and its ForActiveStance first slot; Ghost Wolf / Travel Form / a Paladin aura lay no bar, so the plain set stays), formLearn keeps only a shown bar's slot, WC.padMap.stanceShown for Book / PadTabCtl, a stance change with the room open re-syncs it; m142: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): WC.padMap.formLearn for Book b49's bind (the active form's first slot kept before the place); OV.feSlot takes the game's own ForActiveStance first slot for the ACTIVE form when it is not kept yet (formSlot stays the kept one: Book's own fallback names itself `game`); PadTabCtl p44 defaults the room's form to the active one; m141: THE FIGHT LAYER ON EVERY BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): putFight takes the base X / Y / A (their fight store faceBy: the router's face button runs the command / item / mount's fight text as its fight action, OV.ftBody) and a form's own set (`form`: formFightBy, "wc-ff-<form>-<pos>" = its fight text); a binding there is refused ("fixed" / "form": no chord of ours); their WoW Defaults untouched; the documents' `cf` / `ff` carry `t` / `key`; OV.fightAt / the rank sync / the state list leave them out (no spell); m140: int/1429, the five branches above in one file; m132 (ps-noloc-guide): AN ITEM THAT STARTS THE POLESTAR STEP'S QUEST ON Y (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): while the app's light blue Polestar row is picked (Map.lua WC.pnav.picked) and Polestar's step is an item-started quest's accept with the item in the bags (pstep it / ih), that item is Y's quest item (wc-qitem-u "bag": used from the bags on a bare Y out of a fight with nothing targeted, no unit - with a target Y keeps the target radial and its glyph; a target's own quest item first); m133 (ctl-sets): THE FIGHT LAYER'S CHORDS FOLLOW THE LIVE SLOT, B AND PARTY MODE (review of m132, 2026-11-11; the user's ruling the same day: "Build a fight-only layer"): one secure body (OV.fbSnip) decides each chord from what the router would do with the press now - the live slot under the chord (its page: "wc-fbs-<slot>" a fight-layer binding, "wc-ft-<slot>" a fight text) and B's give-back; a page with no fight-layer entry and a give-back leave the WoW Defaults binding (Jump) on the chord, never the action button it hides; Party mode (also switched on mid-fight) gives every chord to the router its pad reads (the m77 rule); run by the header's [combat] snippet, at the fight's start (SecureHandlerExecute), on every router key-down, the give-back / re-arm buttons and PARTYFLIP; always the header's own override bindings; m132 (ctl-sets): THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"): the In combat tab's command / binding / item / mount applies ONLY in fights, the button's WoW Defaults assignment stays as it is out of combat; one fight-layer entry per button (fightBy[slot], per character: a fight spell OR a whole-button thing, `t` = command / bind / item / mount, the newer wins); a command / item / mount is the router's pre-armed per-slot fight text (OV.ftBody, "wc-ft-<slot>", switched by the [combat] attribute driver as the fight spells); a binding, and a WoW Defaults binding under a fight-layer entry, flip their CHORD in the header's ONFIGHT state snippet from attributes armed out of combat (OV.fbPlan / fbArm, "wc-fb-*"); putFight, putCombat over a binding allowed, OV.ftRef in the documents (`c.t`, `c.key`, no id); m136: COMBAT NAV STEP 5b (combat_nav_design.md, the user 2026-11-11): a game window open at a fight's start with nothing of ours holding it (not a prompt, not the game menu) gets its NAMED close on B ("wc-pull-close", routerBind): the first bare B is /click <close> then /stopattack and the snippet spends the name; m135: COMBAT NAV STEP 4 (combat_nav_design.md, the user 2026-11-11): in room mode B is the room's own B (Interact's sink, PAD2: the app's B chain), and LT + RT + B is the secure escape - the snippet sends it to "wc-esc" (Interact's leave button), which clears the room mode itself; m134 (combat-nav): COMBAT NAV STEP 2 (combat_nav_design.md; the user's decision 1, 2026-11-11: "those scenarios should be built on the bottom screen. If we are in the game menu though ... it should be locked until the game menu closes. That's the only valid example"): a fight's start carries every key whatever is open (a room, loot, a pop-up, a ready check, a loot roll); only the game menu (R.menuOpen) keeps the router aside then; routerCheck waits from PLAYER_REGEN_DISABLED to the lockdown (fightNow.on), so Interact's fight-start capture change no longer clears the carried keys when PadMap's handler ran first; m134 (party-combat): PLAYER / PET ROW AND HIGHLIGHTING = TARGETING (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player and not have the green dot. Also the a button glyph on them needs to be removed since highlighting it should target and a will be whatever spell is bound"): with a pet out you and the pet share the FIRST row (the pet on the right), the party members fill the rows under it by the adaptive rule among themselves (1-2 full rows, 3: the bottom two share, 4: 2x2); no pet: you full width (OV.partyNav(n, box, dir, pet) = the PARTY-NAV snippet body = the app's PartyModel.nav); a D-pad move of the pick and a plate's pick TARGET the new unit in the same secure click (type target, in fights too), the picked plate's tap is the Touch spell, else Target again; the pet's portrait icon (GetPetIcon, plain only) in its member entry (ic); m133: REVIEW OF m132: Smart Y's party pick casts once a fight per member (wc-pb-<unit> cleared by the secure Y, and the party picks by a roster change in a fight; PM.picksSync tells the app); PM.fightKeys counts a pet out, and a fight's start ignores game windows only then (solo with Party mode off keeps the window's navigation); PM.PROMPTS + the controller roll frame and GroupLootFrame2-4, and Interact's "dialogs" capture is a prompt (PM.PROMPT_HOLDERS); m132: PARTY MODE USABLE IN FIGHTS (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): a fight's start with Party mode allowed never steps the router aside for a game window (a loot roll / popup at the pull: every key and Select carried), binds Select solo and with an invite waiting too (PM.selWant), and keeps the player's own m34 chords off the party layers while grouped or on (PM.fightKeys); nothing in a fight turns Party mode off (the fight-taker note and its PLAYER_REGEN_ENABLED switch-off gone); out of combat a prompt (GroupLootFrame1, StaticPopup1-4, ReadyCheckFrame: PM.PROMPTS) only suspends it; in a fight Y never opens the player menu: the In combat action, else Smart Y's party buff armed before the fight (wc-pb-<unit>), else Target; partycfg's Smart Y picks in fights too; m131: PARTY MODE'S ADAPTIVE ROWS AND THE PET (the user, 2026-11-11: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate", "WHEN NO PET MAKE THE PLAYER FULL SIZED", "MAKE THE PET A BIT SMALLER"): the pick runs over you, your pet (only while one plainly exists; [@pet,exists] in the secure code) and party1..4 (PM.units, the pick index, the roster's count and its new pet driver, every snippet's unit walk); the D-pad moves the pick GEOMETRICALLY over min(n, 3) rows whose bottom max(0, n - 3) rows hold two cells (Up / Down between rows, Left / Right inside a shared row, no wrap; OV.partyNav = the PARTY-NAV snippet body = the app's PartyModel.nav); the pet's own pick cell (party row col 5), casts / Target / Touch on unit "pet"; the roster's driver keeps the picked unit when it is still there (a pet coming out no longer moves the pick to another person), else clamps; m130: A PLATE'S TAP DECIDES ONCE A PRESS, ON THE CELL ITSELF (review, 2026-11-11): the PARTYPICK snippet is wrapped on the party row's own cells 0-4 (no WowCompanionPartyPick buttons behind a "click" relay, whose own Target / spell could miss its edge), the first edge of a press decides and the later ones re-use it (wc-pdec), one partybox a press (wc-pseq); m129: PARTY MODE, ONE PICK AND ONE COLUMN (party_design.md and the user's decisions 2026-11-11): wc-box is the only pick and every writer sets wc-box + wc-u together (PARTYFLIP on clamps it and sets wc-u; a state driver re-clamps it after a roster change, in fights too; the bottom's plates pick through the hidden WowCompanionPartyPick1..5 buttons, party cols 0-4); the D-pad's Up / Down move the pick in a straight line, Left / Right do nothing (the user: "this will need to support raids at some point" - kept for raid navigation, never assignable); range from ONE place (UnitInRange, checked plainly true: WC.padMap.party.rng, Hub reads it too); NO HEALTH OR MANA FOR THE BOTTOM: the drawn-fill read (m86), the estimate and the hit / cast counts (m79 / m96 / m98), the party UNIT_HEALTH / UNIT_COMBAT registrations and the combat log (m92 / m95-97 / m112) retired - only the give-back of the Advanced Combat Logging we turned on stays (aclOurs / aclReset1); m128: THE MODEL'S EATING / DRINKING RATE FOLLOWS WHAT Y USES (the user's 2026-11-11 order rule, review): OV.smartItem came from the old fixed food-then-drink pick, so with Water above Food Y drank while the drink aura took the FOOD item's (absent) mana rate and an early-stopped drink gave no mana; now each kind keeps the item Y last armed for it (OV.smartEat), and the why line names the step the walk chose; m127: SMART Y v2 (the user, 2026-11-11): TRACKING NEVER ON Y ("I dont think that I want to have the tracking abilities to be selectable here": OV.isTracking, in Manners' pick and press, the Add list and the add, Party mode's chooser); MANNERS A ROW OF ITS OWN that only buffs OTHER players (never you, a bare /use or tracking; at the pick and at the press); ONE ORDERED LIST ("it shouldnt hardcode food and water as first and second, let people move spell priorities above them": typed rows food / drink / manners / { ids }, walked top to bottom by OV.smartWalk; the v2 saved-variable migration in sbdb); m126: THE HIT RULE LOWERS THE MODEL, NOT A 90 S FLOOR (the user, 2026-11-11: "I am consistently getting a food recommendation long after sitting at full hp for a long long while"; the log: "hp 50% via hit rule ... picked food" for 90 s after every fight with a hit): a fight's end with hits takes about 6 % a hit (at most half) off the model's health once; the model's own regen brings it back, and food stops at the 80 % line (plain facts only: the hit count, the class / Spirit regen); m125: A COOLDOWN THAT HAS RUN OUT IS GONE (the user, 2026-11-10: "about 50% of the time when I press a skill and I know it should show a gcd its still not showing a gcd"): a held GCD / cooldown was dropped only by a SPELL_UPDATE_COOLDOWN saying "not active", which the game often skips at the GCD's end; the stale entry then matched the next GCD (same kind, and in a fight no plain time to compare) and the new one was never sent. An entry past its end now counts as none, so every press starts a fresh one; m124: THE IN-COMBAT SPELLS FOLLOW THE RANK THAT CASTS (the user, 2026-11-10: Serpent Sting "its casting but not triggering a gcd or looking like it cast visually and also it doesn't show range properly which seems to be an issue on my shaman as well"; the Thor's log: the entry kept Rank 1's id 1978 while "/cast Serpent Sting" fires Rank 2, 13549): at login and on every SPELLS_CHANGED each entry's id / icon is set to the spell its NAME casts, so the cooldown, cast and range pictures read the rank that fires; m123: Y opens the target radial in a fight too (the user, 2026-11-10: "pressing y in combat is opening the context menu on the top screen. this should open on the bottom screen and hide on top"): the GROW no longer sends a bare Y to the game's Inspect menu; a fight spell / Smart Y on Y still wins, the Y glyph keeps the GROW rule; m122: the "soft" document retired (the LB picture shows no line over you: the user, "Scrap the soft target bit" ... "remove the L target"); m121: the LB picture's top line - what LB ALONE is bound to (lbmap tap / tapn, read from the game) and what you soft-target now (the "soft" document: soft enemy / friend / interact names, on change); m120: the Y in the layout's own glyph set (Nintendo = the white Gamepad_Rev_Y; the user: "why is the Y yellow when im using the nintendo glyphs?"); the game's X over an NPC trumps the Y also when the game will not say it is the same unit (secret reads count as the same); m119: the inspect glyph is the game's Y on every layout (the user: "the inspect glyph is Y not X"); m118: the target bar wears Hub's OWN prompt right of the bar (the user: "it needs to be to the right with our custom Icon"): Spells only says the letter (WC.tgPrompt), no glyph of ours on the bar; m117: the Y glyph over the nameplate again AND a smaller one beside the target bar's name (the user: "the glyphs still need to appear over the name plates"); the GROW rule alone for Hub's nameplate hiding (WC.tgGrown; "the hide name plate needs to have the same rules as the hide glyph"); m116 is the hunt build's; m115: the Y glyph beside the name on Hub's target bar while the bar shows (the user: "it should have the button glyph"); m112: the combat log (m92 / m95-97) ONLY while Party mode is allowed (WC.partyOk; the user, 2026-11-09: "Only while Party mode is on"); our Advanced Combat Logging given back when it is not (aclOurs; once for 1.0.17 / 1.0.18, aclReset1); m111 is the hunt build's; m110: Party mode's picked unit and the LB map for Hub's own party frames (WC.padMap.party.box / .lb, read only); m108: the several spell radials (m105) taken out of 1.0.18 (bisect test21: with them the loot window's close ran SetPreferredGamepadInteractTarget tainted by this add-on); one radial as in 1.0.17; m107: Manners' PreClick / PostClick are never run from our code (its code ran as ours: the taint log's buff frame / gamepad binding stack blamed on WowCompanionSpells); its armed prompt is only read; m106: the Y glyph over the target is OUR texture with the game's atlas (no Blizzard InputIconTextureFrameTemplate: its code ran tainted and tainted the gamepad UI -> SetPreferredGamepadInteractTarget forbidden; the taint log, 2026-11-08); m105: a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand); m104: the LB party-target map ("lbmap": which LB + button targets you / party1..4, read from the game's own bindings) for the app's LB view; m103: the game's X (interact) glyph over an NPC target trumps our Y glyph (the user, 2026-11-07); Trail's friendly nameplates now follow a friendly target; m102: the target radial and its Y glyph follow the controller's GROW (the user: "I want it to go away when I /startattack, same rules as the button grow animation"): gone while a fight or an attack is on and not given back by B, back after B; m101: THE TARGET RADIAL (the user, 2026-11-07): out of a fight, a bare Y with a target opens the app's radial (wc-kind "tradial", no game action; Quests q51 reads the target's menu) and the game's own Y glyph shows over the target (its nameplate, else beside the target frame); m100: Party mode EXPERIMENTAL, off by default (Hub hub25 WC.partyOk): Select stays the game's key and Party mode ends (out of combat) while it is not allowed; m99: B in a fight - the first press gives the bars back AND stops the attack (the target kept), the next one clears the target; Smart Y's fight buff only when it was missing at the fight's start, once a fight; m98: each member's live CAST count (cs, UNIT_SPELLCAST_SUCCEEDED) for the app's mana estimate (the user: "The mana bars always show 100%"); m97: the combat log's stop and start a moment APART (in the same instant the game wrote nothing - test12 measured 2.5 min late again), a "clog" tick report every 12 stops; m96: each member's live HIT COUNTS (cw wounds, cc crits, ch heals: UNIT_COMBAT, amounts hidden) for the app's calibrated estimate; the combat log written out every 5 s OUT of a fight (in a fight the game ignores it - measured); m95: in a fight the combat log is stopped and started every 3 s (the game writes it only every ~5 min otherwise; the user picked "Try the restart trick"), its chat lines hidden; m94: m93's snippet comment held the word f-u-n-c-t-i-o-n, which the game's secure checker refuses even in a comment - every A / X / Y / B / D-pad press did nothing (the user, test9); m93: SMART Y IN A FIGHT - with no fight spell on Y (or given back by B), Y casts the top buff of your Smart buff list (wc-smarty-cb, armed out of combat); m92: each party member's GUID (g) for the app's combat-log health; Advanced Combat Logging and the combat log switched on at login (the user's ruling 2026-11-07); m91: the party row's column 36 is a secure /startattack cell (WC.atkCell: Hub's Start attack on hostile target); m90: after a fight with hits taken, food is due (90 s, until eating) - the game's eating rule; m89: a hit with a hidden amount counts as 6 % of the max health (Smart Y food by hits taken); m88: UNIT_COMBAT seen / hidden-amount counts in the why line (uc); m87: Y is routed while Smart Y is on, even with no In-combat spell on Y (Smart Y never heard a bare Y before); m86: health read from the DRAWN bar fill (texture width / bar width) when the value is secret; your own cell from the player frame first; m85: a party member's error no longer drops the party document (reported once, probe partyerr); Manners' prompt always hidden; m84: your own party cell takes a plain reading before the vitals' estimate (hs vit:<src>); m83: party members found by the party count / name too (UnitExists may be secret); m82: the party roster looked at again 2 / 5 / 10 s after a login (tokens come late); m81: a fight spell's cooldown starts when its cast lands (UNIT_SPELLCAST_SUCCEEDED: Raptor Strike's swing) and stands against GCD / inactive reads; a failed tooltip cooldown read is tried again; m80: a party member out of range by the game's UnitInRange when no spell answers (rng); m79: party health read through any plain reader (the unit, its percent, the game's party bars) before the estimate, its source in the document (hs); m78: MANNERS ON SMART Y (after food / water and your buffs; its prompt hidden); m77: PARTY MODE (PARTY_BUILD.md: the party pad, Select, the party row and documents); m76: Smart Y On / Off per character (off by default: Y as before Smart Y); m75: Smart Y's buff before food / drink when the mana covers it; every fight spell's cooldown; m74: Smart Y uses a quest's item on its objective target; m73: WC.vitals() for other add-ons (HUD mode's resource bar); m72: the vitals diagnostic removed (its secure snippet errored on every load); m71: the not-enough-mana set for the app's spell pictures; m70: Smart Y's health / mana MODEL where every reader is secret (UNIT_COMBAT, cast costs, regen); m69: the diagnostic round 5 (events: regen rate, UNIT_COMBAT, the combat log, food auras); m68: the diagnostic round 4 (GUID percent, the calculator by name, the secure env); m67: the diagnostic round 3 (heal prediction, curves, a status bar); m66: the diagnostic in short lines, the queries with arguments; m65: the vitals DIAGNOSTIC (one read-only cap line per load: what is secret and why); m64: Smart Y reads health / mana through whatever this client leaves plain (secret values); m63: Smart Y's food / drink found by the item's class too, and why nothing was picked; m62: Smart buffs (the player's buff rows after food / water, OR rows by a wheel); m61: Smart Y (food / drink from the bags out of combat, nothing targeted); m60: a pole in hand, X still interacts when there is something to interact with; m59: a fishing pole in the main hand makes a bare X Fishing / Interact; m58: the forms' own In-combat spells get their state too (mana / range tint); m151 SMART RES REVIEW (the user, 2026-11-13: "Similarly a revive pet would be neat."): the dead pet is kept per character (WowCompanionSpellsDB.petDeadBy[name-realm] = { n, ic }) across a /reload and a login, cleared when a live pet is seen; a pet that leaves while you fight (you alive, last seen alive, Revive Pet known) counts as dead, so a death that drops the unit in the same update still gives the entry. m150 SMART RES (the user, 2026-11-13: "There should be an enable smart res toggle setting for party mode to enable pressing dead team members on touch if they are dead and I am playing a class with a res. Similarly a revive pet would be neat."; the pick "Tap the dead member"): Hub hub47's "uisw" 36 / 37 (WC.smartRes, per character, off by default) arms the party row's pick cells out of combat (PM.resArm: wc-res = the class's res spell known now - Priest Resurrection, Paladin Redemption, Shaman Ancestral Spirit, Druid Rebirth; wc-resc = castable in a fight: Rebirth only; the pet's cell 5 Revive Pet for a Hunter); the PARTYPICK snippet casts it on a tap on a [@unit,dead] member (the pet: dead or gone) before any pick / Target, in a fight only wc-resc, else nothing ("nores": the app's short note); the party document's `res` (armed) and `pd` (a Hunter's pet dead and gone: its last plain name / icon, so the app draws a dead pet entry); m149 SMART RANGE WITHOUT THE SCRIPT PROMPT (the user, 2026-11-12: "What the hell is this custom script pop up? I dont remember us talking about that"): the game asks before a macro runs a /run script line, so our macro's two lines are now "/click DSFSR0" / "/click DSFSR1" on our own hidden plain buttons (a plain macro command, no prompt); a macro made with the old /run lines is still ours and is rewritten; m148 SMART RANGE: WHO HAS IT (the user, 2026-11-12: "this option should only appear for classes with next swing pairs- and it should only list the abilities that can work with it in the melee options"; "for druid this should only appear for the bear form action bar, and that's even if there is ranged attacks that bear druid can use. maybe taunt?"): Smart Range is offered by the player's CLASS (UnitClass's file token: OV.SR_CLASSES) - Warrior and Hunter on their buttons, a Druid ONLY on the Bear Form fight set (formFightBy[who][Bear Form / Dire Bear Form], "DSF Bear <button>", run by the router as the form's "wc-ffm-<form>-<pos>"); every other class and place: no box, srToggle / srPut / srClear / srMove refused ("class" / "bear" / "form"); the padmap doc's `sro` (c = the caster sets, f = the forms, sw = the next-swing attacks the character knows: the Melee chooser lists only those), the ff entries carry the halves and `ffsr` the checked empty form boxes; m147 SMART RANGE REVIEW (the user, 2026-11-12: "okay so I was skeptical and so I tried it with a different melee skill, wing clip and it did not work"; the m146 ruling "Hide text and sound"): DSF_SR0 / DSF_SR1 keep and give back the error SOUND too (Sound_EnableSFX: an error that plays a sound kit, not the voice), each the player's own value; the base X / Y / A are re-armed whenever the macro sync changes what is made (a renamed / missing "DSF Y" never left on the face); no macro is made, renamed or deleted before the game has loaded the macros (the first UPDATE_MACROS, or any macro counted), and a second copy of one of ours is deleted; m146 SMART RANGE (the user, 2026-11-12: "revise the right section and remove the "Otherwise spell", and instead move down the assigned spell and make space for an optional checkbox called "Smart Range". when enabled I want two selectable buttons, one for melee and one for range ... this should be per button/ button modifier combo"; "I am completely fine with saving macros for the addon"): a button's In-combat entry may hold a Melee half (a next-swing attack only, OV.srSwing) and a Range half; both = ONE saved character macro per button ("DSF ZR+Up": SR0, melee, range, SR1; OV.srSync, out of combat only, only our own macros touched), the router runs it by name ("wc-ftm-<slot>", the faces' "wc-fight-mname"); one half = that spell, the plain press; DSF_SR0 / DSF_SR1 keep and give back the player's own error-speech value ("Hide text and sound", the one CVar exception); the documents carry sr / h / rg / mn / se and the slot's `sr` box (m145 was the unmerged pair-proof branch); m144 RANK UP REVIEW (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): rankSync follows the top rank again for every In-combat entry EXCEPT one picked on purpose (`lo`) and one whose new rank is still this load's rank-up prompt (Spells s9 WC.spellsNewsHas; run a moment after SPELLS_CHANGED so the news is in), so a missed prompt never leaves a fight button on the old rank; `lo` is set only by the player's own puts (a backup restore, PadTabCtl p45 keepOn, keeps the entry's earlier mark, never a fresh one) and no longer needs the rank text (any other id of the same name than the top is lower); the router's spell attribute casts the entry's numeric id (the exact rank with no rank text needed); a macro body built while a lower rank's text had not loaded is rebuilt out of combat on SPELL_TEXT_UPDATE / the fight's end; m143 RANK UP ON THE BUTTONS (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"): OV.rkRun upgrades every lower copy at the player's A (padtab 38 + the spell's two taps), WC.rankUpList feeds Spells s8 `rk`, Book's deliberate lower ranks (OV.lowdb, `lo`) are never touched; "Keep the exact rank": In-combat spells cast as "Name(Rank N)" (OV.castName) and rankSync no longer repoints an entry whose own id is still a rank of that spell; m142 m142 (review): the default follows a SHOWN stance bar only (OV.barForm: in a form, the game's bonus bar up and its ForActiveStance first slot; Ghost Wolf / Travel Form / a Paladin aura lay no bar, so the plain set stays), formLearn keeps only a shown bar's slot, WC.padMap.stanceShown for Book / PadTabCtl, a stance change with the room open re-syncs it; m142: THE ACTIVE STANCE'S BAR BY DEFAULT (issue #179, 1.0.25: "buttons do not stay mapped on ZR +FACE buttons"; the user's "Build it"): WC.padMap.formLearn for Book b49's bind (the active form's first slot kept before the place); OV.feSlot takes the game's own ForActiveStance first slot for the ACTIVE form when it is not kept yet (formSlot stays the kept one: Book's own fallback names itself `game`); PadTabCtl p44 defaults the room's form to the active one; m141: THE FIGHT LAYER ON EVERY BUTTON (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): putFight takes the base X / Y / A (their fight store faceBy: the router's face button runs the command / item / mount's fight text as its fight action, OV.ftBody) and a form's own set (`form`: formFightBy, "wc-ff-<form>-<pos>" = its fight text); a binding there is refused ("fixed" / "form": no chord of ours); their WoW Defaults untouched; the documents' `cf` / `ff` carry `t` / `key`; OV.fightAt / the rank sync / the state list leave them out (no spell); m140: int/1429, the five branches above in one file; m132 (ps-noloc-guide): AN ITEM THAT STARTS THE POLESTAR STEP'S QUEST ON Y (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): while the app's light blue Polestar row is picked (Map.lua WC.pnav.picked) and Polestar's step is an item-started quest's accept with the item in the bags (pstep it / ih), that item is Y's quest item (wc-qitem-u "bag": used from the bags on a bare Y out of a fight with nothing targeted, no unit - with a target Y keeps the target radial and its glyph; a target's own quest item first); m133 (ctl-sets): THE FIGHT LAYER'S CHORDS FOLLOW THE LIVE SLOT, B AND PARTY MODE (review of m132, 2026-11-11; the user's ruling the same day: "Build a fight-only layer"): one secure body (OV.fbSnip) decides each chord from what the router would do with the press now - the live slot under the chord (its page: "wc-fbs-<slot>" a fight-layer binding, "wc-ft-<slot>" a fight text) and B's give-back; a page with no fight-layer entry and a give-back leave the WoW Defaults binding (Jump) on the chord, never the action button it hides; Party mode (also switched on mid-fight) gives every chord to the router its pad reads (the m77 rule); run by the header's [combat] snippet, at the fight's start (SecureHandlerExecute), on every router key-down, the give-back / re-arm buttons and PARTYFLIP; always the header's own override bindings; m132 (ctl-sets): THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"): the In combat tab's command / binding / item / mount applies ONLY in fights, the button's WoW Defaults assignment stays as it is out of combat; one fight-layer entry per button (fightBy[slot], per character: a fight spell OR a whole-button thing, `t` = command / bind / item / mount, the newer wins); a command / item / mount is the router's pre-armed per-slot fight text (OV.ftBody, "wc-ft-<slot>", switched by the [combat] attribute driver as the fight spells); a binding, and a WoW Defaults binding under a fight-layer entry, flip their CHORD in the header's ONFIGHT state snippet from attributes armed out of combat (OV.fbPlan / fbArm, "wc-fb-*"); putFight, putCombat over a binding allowed, OV.ftRef in the documents (`c.t`, `c.key`, no id); m136: COMBAT NAV STEP 5b (combat_nav_design.md, the user 2026-11-11): a game window open at a fight's start with nothing of ours holding it (not a prompt, not the game menu) gets its NAMED close on B ("wc-pull-close", routerBind): the first bare B is /click <close> then /stopattack and the snippet spends the name; m135: COMBAT NAV STEP 4 (combat_nav_design.md, the user 2026-11-11): in room mode B is the room's own B (Interact's sink, PAD2: the app's B chain), and LT + RT + B is the secure escape - the snippet sends it to "wc-esc" (Interact's leave button), which clears the room mode itself; m134 (combat-nav): COMBAT NAV STEP 2 (combat_nav_design.md; the user's decision 1, 2026-11-11: "those scenarios should be built on the bottom screen. If we are in the game menu though ... it should be locked until the game menu closes. That's the only valid example"): a fight's start carries every key whatever is open (a room, loot, a pop-up, a ready check, a loot roll); only the game menu (R.menuOpen) keeps the router aside then; routerCheck waits from PLAYER_REGEN_DISABLED to the lockdown (fightNow.on), so Interact's fight-start capture change no longer clears the carried keys when PadMap's handler ran first; m134 (party-combat): PLAYER / PET ROW AND HIGHLIGHTING = TARGETING (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player and not have the green dot. Also the a button glyph on them needs to be removed since highlighting it should target and a will be whatever spell is bound"): with a pet out you and the pet share the FIRST row (the pet on the right), the party members fill the rows under it by the adaptive rule among themselves (1-2 full rows, 3: the bottom two share, 4: 2x2); no pet: you full width (OV.partyNav(n, box, dir, pet) = the PARTY-NAV snippet body = the app's PartyModel.nav); a D-pad move of the pick and a plate's pick TARGET the new unit in the same secure click (type target, in fights too), the picked plate's tap is the Touch spell, else Target again; the pet's portrait icon (GetPetIcon, plain only) in its member entry (ic); m133: REVIEW OF m132: Smart Y's party pick casts once a fight per member (wc-pb-<unit> cleared by the secure Y, and the party picks by a roster change in a fight; PM.picksSync tells the app); PM.fightKeys counts a pet out, and a fight's start ignores game windows only then (solo with Party mode off keeps the window's navigation); PM.PROMPTS + the controller roll frame and GroupLootFrame2-4, and Interact's "dialogs" capture is a prompt (PM.PROMPT_HOLDERS); m132: PARTY MODE USABLE IN FIGHTS (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): a fight's start with Party mode allowed never steps the router aside for a game window (a loot roll / popup at the pull: every key and Select carried), binds Select solo and with an invite waiting too (PM.selWant), and keeps the player's own m34 chords off the party layers while grouped or on (PM.fightKeys); nothing in a fight turns Party mode off (the fight-taker note and its PLAYER_REGEN_ENABLED switch-off gone); out of combat a prompt (GroupLootFrame1, StaticPopup1-4, ReadyCheckFrame: PM.PROMPTS) only suspends it; in a fight Y never opens the player menu: the In combat action, else Smart Y's party buff armed before the fight (wc-pb-<unit>), else Target; partycfg's Smart Y picks in fights too; m131: PARTY MODE'S ADAPTIVE ROWS AND THE PET (the user, 2026-11-11: "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate", "WHEN NO PET MAKE THE PLAYER FULL SIZED", "MAKE THE PET A BIT SMALLER"): the pick runs over you, your pet (only while one plainly exists; [@pet,exists] in the secure code) and party1..4 (PM.units, the pick index, the roster's count and its new pet driver, every snippet's unit walk); the D-pad moves the pick GEOMETRICALLY over min(n, 3) rows whose bottom max(0, n - 3) rows hold two cells (Up / Down between rows, Left / Right inside a shared row, no wrap; OV.partyNav = the PARTY-NAV snippet body = the app's PartyModel.nav); the pet's own pick cell (party row col 5), casts / Target / Touch on unit "pet"; the roster's driver keeps the picked unit when it is still there (a pet coming out no longer moves the pick to another person), else clamps; m130: A PLATE'S TAP DECIDES ONCE A PRESS, ON THE CELL ITSELF (review, 2026-11-11): the PARTYPICK snippet is wrapped on the party row's own cells 0-4 (no WowCompanionPartyPick buttons behind a "click" relay, whose own Target / spell could miss its edge), the first edge of a press decides and the later ones re-use it (wc-pdec), one partybox a press (wc-pseq); m129: PARTY MODE, ONE PICK AND ONE COLUMN (party_design.md and the user's decisions 2026-11-11): wc-box is the only pick and every writer sets wc-box + wc-u together (PARTYFLIP on clamps it and sets wc-u; a state driver re-clamps it after a roster change, in fights too; the bottom's plates pick through the hidden WowCompanionPartyPick1..5 buttons, party cols 0-4); the D-pad's Up / Down move the pick in a straight line, Left / Right do nothing (the user: "this will need to support raids at some point" - kept for raid navigation, never assignable); range from ONE place (UnitInRange, checked plainly true: WC.padMap.party.rng, Hub reads it too); NO HEALTH OR MANA FOR THE BOTTOM: the drawn-fill read (m86), the estimate and the hit / cast counts (m79 / m96 / m98), the party UNIT_HEALTH / UNIT_COMBAT registrations and the combat log (m92 / m95-97 / m112) retired - only the give-back of the Advanced Combat Logging we turned on stays (aclOurs / aclReset1); m128: THE MODEL'S EATING / DRINKING RATE FOLLOWS WHAT Y USES (the user's 2026-11-11 order rule, review): OV.smartItem came from the old fixed food-then-drink pick, so with Water above Food Y drank while the drink aura took the FOOD item's (absent) mana rate and an early-stopped drink gave no mana; now each kind keeps the item Y last armed for it (OV.smartEat), and the why line names the step the walk chose; m127: SMART Y v2 (the user, 2026-11-11): TRACKING NEVER ON Y ("I dont think that I want to have the tracking abilities to be selectable here": OV.isTracking, in Manners' pick and press, the Add list and the add, Party mode's chooser); MANNERS A ROW OF ITS OWN that only buffs OTHER players (never you, a bare /use or tracking; at the pick and at the press); ONE ORDERED LIST ("it shouldnt hardcode food and water as first and second, let people move spell priorities above them": typed rows food / drink / manners / { ids }, walked top to bottom by OV.smartWalk; the v2 saved-variable migration in sbdb); m126: THE HIT RULE LOWERS THE MODEL, NOT A 90 S FLOOR (the user, 2026-11-11: "I am consistently getting a food recommendation long after sitting at full hp for a long long while"; the log: "hp 50% via hit rule ... picked food" for 90 s after every fight with a hit): a fight's end with hits takes about 6 % a hit (at most half) off the model's health once; the model's own regen brings it back, and food stops at the 80 % line (plain facts only: the hit count, the class / Spirit regen); m125: A COOLDOWN THAT HAS RUN OUT IS GONE (the user, 2026-11-10: "about 50% of the time when I press a skill and I know it should show a gcd its still not showing a gcd"): a held GCD / cooldown was dropped only by a SPELL_UPDATE_COOLDOWN saying "not active", which the game often skips at the GCD's end; the stale entry then matched the next GCD (same kind, and in a fight no plain time to compare) and the new one was never sent. An entry past its end now counts as none, so every press starts a fresh one; m124: THE IN-COMBAT SPELLS FOLLOW THE RANK THAT CASTS (the user, 2026-11-10: Serpent Sting "its casting but not triggering a gcd or looking like it cast visually and also it doesn't show range properly which seems to be an issue on my shaman as well"; the Thor's log: the entry kept Rank 1's id 1978 while "/cast Serpent Sting" fires Rank 2, 13549): at login and on every SPELLS_CHANGED each entry's id / icon is set to the spell its NAME casts, so the cooldown, cast and range pictures read the rank that fires; m123: Y opens the target radial in a fight too (the user, 2026-11-10: "pressing y in combat is opening the context menu on the top screen. this should open on the bottom screen and hide on top"): the GROW no longer sends a bare Y to the game's Inspect menu; a fight spell / Smart Y on Y still wins, the Y glyph keeps the GROW rule; m122: the "soft" document retired (the LB picture shows no line over you: the user, "Scrap the soft target bit" ... "remove the L target"); m121: the LB picture's top line - what LB ALONE is bound to (lbmap tap / tapn, read from the game) and what you soft-target now (the "soft" document: soft enemy / friend / interact names, on change); m120: the Y in the layout's own glyph set (Nintendo = the white Gamepad_Rev_Y; the user: "why is the Y yellow when im using the nintendo glyphs?"); the game's X over an NPC trumps the Y also when the game will not say it is the same unit (secret reads count as the same); m119: the inspect glyph is the game's Y on every layout (the user: "the inspect glyph is Y not X"); m118: the target bar wears Hub's OWN prompt right of the bar (the user: "it needs to be to the right with our custom Icon"): Spells only says the letter (WC.tgPrompt), no glyph of ours on the bar; m117: the Y glyph over the nameplate again AND a smaller one beside the target bar's name (the user: "the glyphs still need to appear over the name plates"); the GROW rule alone for Hub's nameplate hiding (WC.tgGrown; "the hide name plate needs to have the same rules as the hide glyph"); m116 is the hunt build's; m115: the Y glyph beside the name on Hub's target bar while the bar shows (the user: "it should have the button glyph"); m112: the combat log (m92 / m95-97) ONLY while Party mode is allowed (WC.partyOk; the user, 2026-11-09: "Only while Party mode is on"); our Advanced Combat Logging given back when it is not (aclOurs; once for 1.0.17 / 1.0.18, aclReset1); m111 is the hunt build's; m110: Party mode's picked unit and the LB map for Hub's own party frames (WC.padMap.party.box / .lb, read only); m108: the several spell radials (m105) taken out of 1.0.18 (bisect test21: with them the loot window's close ran SetPreferredGamepadInteractTarget tainted by this add-on); one radial as in 1.0.17; m107: Manners' PreClick / PostClick are never run from our code (its code ran as ours: the taint log's buff frame / gamepad binding stack blamed on WowCompanionSpells); its armed prompt is only read; m106: the Y glyph over the target is OUR texture with the game's atlas (no Blizzard InputIconTextureFrameTemplate: its code ran tainted and tainted the gamepad UI -> SetPreferredGamepadInteractTarget forbidden; the taint log, 2026-11-08); m105: a command per spell radial (DSSRADIAL2..6, shown while that radial exists; WC.padMapDropCommand); m104: the LB party-target map ("lbmap": which LB + button targets you / party1..4, read from the game's own bindings) for the app's LB view; m103: the game's X (interact) glyph over an NPC target trumps our Y glyph (the user, 2026-11-07); Trail's friendly nameplates now follow a friendly target; m102: the target radial and its Y glyph follow the controller's GROW (the user: "I want it to go away when I /startattack, same rules as the button grow animation"): gone while a fight or an attack is on and not given back by B, back after B; m101: THE TARGET RADIAL (the user, 2026-11-07): out of a fight, a bare Y with a target opens the app's radial (wc-kind "tradial", no game action; Quests q51 reads the target's menu) and the game's own Y glyph shows over the target (its nameplate, else beside the target frame); m100: Party mode EXPERIMENTAL, off by default (Hub hub25 WC.partyOk): Select stays the game's key and Party mode ends (out of combat) while it is not allowed; m99: B in a fight - the first press gives the bars back AND stops the attack (the target kept), the next one clears the target; Smart Y's fight buff only when it was missing at the fight's start, once a fight; m98: each member's live CAST count (cs, UNIT_SPELLCAST_SUCCEEDED) for the app's mana estimate (the user: "The mana bars always show 100%"); m97: the combat log's stop and start a moment APART (in the same instant the game wrote nothing - test12 measured 2.5 min late again), a "clog" tick report every 12 stops; m96: each member's live HIT COUNTS (cw wounds, cc crits, ch heals: UNIT_COMBAT, amounts hidden) for the app's calibrated estimate; the combat log written out every 5 s OUT of a fight (in a fight the game ignores it - measured); m95: in a fight the combat log is stopped and started every 3 s (the game writes it only every ~5 min otherwise; the user picked "Try the restart trick"), its chat lines hidden; m94: m93's snippet comment held the word f-u-n-c-t-i-o-n, which the game's secure checker refuses even in a comment - every A / X / Y / B / D-pad press did nothing (the user, test9); m93: SMART Y IN A FIGHT - with no fight spell on Y (or given back by B), Y casts the top buff of your Smart buff list (wc-smarty-cb, armed out of combat); m92: each party member's GUID (g) for the app's combat-log health; Advanced Combat Logging and the combat log switched on at login (the user's ruling 2026-11-07); m91: the party row's column 36 is a secure /startattack cell (WC.atkCell: Hub's Start attack on hostile target); m90: after a fight with hits taken, food is due (90 s, until eating) - the game's eating rule; m89: a hit with a hidden amount counts as 6 % of the max health (Smart Y food by hits taken); m88: UNIT_COMBAT seen / hidden-amount counts in the why line (uc); m87: Y is routed while Smart Y is on, even with no In-combat spell on Y (Smart Y never heard a bare Y before); m86: health read from the DRAWN bar fill (texture width / bar width) when the value is secret; your own cell from the player frame first; m85: a party member's error no longer drops the party document (reported once, probe partyerr); Manners' prompt always hidden; m84: your own party cell takes a plain reading before the vitals' estimate (hs vit:<src>); m83: party members found by the party count / name too (UnitExists may be secret); m82: the party roster looked at again 2 / 5 / 10 s after a login (tokens come late); m81: a fight spell's cooldown starts when its cast lands (UNIT_SPELLCAST_SUCCEEDED: Raptor Strike's swing) and stands against GCD / inactive reads; a failed tooltip cooldown read is tried again; m80: a party member out of range by the game's UnitInRange when no spell answers (rng); m79: party health read through any plain reader (the unit, its percent, the game's party bars) before the estimate, its source in the document (hs); m78: MANNERS ON SMART Y (after food / water and your buffs; its prompt hidden); m77: PARTY MODE (PARTY_BUILD.md: the party pad, Select, the party row and documents); m76: Smart Y On / Off per character (off by default: Y as before Smart Y); m75: Smart Y's buff before food / drink when the mana covers it; every fight spell's cooldown; m74: Smart Y uses a quest's item on its objective target; m73: WC.vitals() for other add-ons (HUD mode's resource bar); m72: the vitals diagnostic removed (its secure snippet errored on every load); m71: the not-enough-mana set for the app's spell pictures; m70: Smart Y's health / mana MODEL where every reader is secret (UNIT_COMBAT, cast costs, regen); m69: the diagnostic round 5 (events: regen rate, UNIT_COMBAT, the combat log, food auras); m68: the diagnostic round 4 (GUID percent, the calculator by name, the secure env); m67: the diagnostic round 3 (heal prediction, curves, a status bar); m66: the diagnostic in short lines, the queries with arguments; m65: the vitals DIAGNOSTIC (one read-only cap line per load: what is secret and why); m64: Smart Y reads health / mana through whatever this client leaves plain (secret values); m63: Smart Y's food / drink found by the item's class too, and why nothing was picked; m62: Smart buffs (the player's buff rows after food / water, OR rows by a wheel); m61: Smart Y (food / drink from the bags out of combat, nothing targeted); m60: a pole in hand, X still interacts when there is something to interact with; m59: a fishing pole in the main hand makes a bare X Fishing / Interact; m58: the forms' own In-combat spells get their state too (mana / range tint)
-- m40 S0, THE HOTFIX (the user's ruling 2026-10-09: "everything with the controller settings (outside of changing spells on the normal
-- toolbars) should kind of be an accessory to the addon and not affect peoples normal set up on their charactors"; their pick "stage it
-- now"): NOTHING here creates or edits a macro, or writes a key binding, any more. Start attack on cast and the commands / fight spells
-- that needed macros are PAUSED until the overlay (S2); what already exists stays as it is until the player's own clean-up (S1, per
-- character). Still allowed: the player's own spell / item / mount placements, Move / Clear, X / Y / A's fight spells (no macro), the
-- router's and the bindings' OVERRIDE bindings (never saved), and letting go of a macro of ours the player replaced or cleared.
-- m247: the PAUSED switch, its WC_TEST seam and the code they kept are gone (none of it ran since m40)
local PAGES = 3                 -- the controller's standard pages
local SETS, POSITIONS = 4, 8    -- none / LT / RT / LT+RT; D-pad left, up, right, down, then face left, top, right, bottom
local FIRST_RESERVED = 5        -- the base set's four face buttons (positions 5-8 of set 1): the game's fixed commands
-- the companion's macros are named "DS " (the app, DS Forever) + a short name that fits the game's 16 characters IN FULL (UI Art 2026-09-30):
-- the game's macro window says plainly which ones the companion made. The tab and its boxes always show the game's full command name.
local BANK_PLAYER = 0

-- the fixed four, by position: the game's own words
local FIXED = { [5] = "BINDING_NAME_INTERACTTARGET", [6] = "INSPECT", [7] = "BACK", [8] = "BINDING_NAME_JUMP" }

-- the commands a macro can do, named by the game's key-binding words (`n` = the fallback when the word is missing); `mn` = the macro's own name;
-- each has its own icon, so the player can tell them apart on the bar
local COMMANDS = {
    -- m47 DS FOREVER'S OWN FIRST (the user after test17, via tracking: "put DS Forever's own actions ... at the TOP of the chooser's Extra
    -- tab, so they're easy to find"): Home's Hub.lua buttons (hub5 / hub8: a barcmd document; the app opens the spell radial (SpellRadial.lua),
    -- the consumables radial, the map, the chat room, the bar). Saved entries name the KEY, never the place, so the order is free to change
    { key = "DSSRADIAL", mn = "DS Spell Radial", body = "/click WowCompanionPadSpellRadial", icon = 133741, n = "Spell Radial", sr = 1 },
    -- m105 SEVERAL SPELL RADIALS (the user's pick 2026-11-08 "Each its own button"): radial n's own command (Hub's WowCompanionPadSpellRadial<n>),
    -- listed only while radial n exists (Radial.lua q2); its name and icon are the app's (the player's own, per radial)
    { key = "DSSRADIAL2", mn = "DS Spell Radial 2", body = "/click WowCompanionPadSpellRadial2", icon = 133741, n = "Spell Radial 2", sr = 2 },
    { key = "DSSRADIAL3", mn = "DS Spell Radial 3", body = "/click WowCompanionPadSpellRadial3", icon = 133741, n = "Spell Radial 3", sr = 3 },
    { key = "DSSRADIAL4", mn = "DS Spell Radial 4", body = "/click WowCompanionPadSpellRadial4", icon = 133741, n = "Spell Radial 4", sr = 4 },
    { key = "DSSRADIAL5", mn = "DS Spell Radial 5", body = "/click WowCompanionPadSpellRadial5", icon = 133741, n = "Spell Radial 5", sr = 5 },
    { key = "DSSRADIAL6", mn = "DS Spell Radial 6", body = "/click WowCompanionPadSpellRadial6", icon = 133741, n = "Spell Radial 6", sr = 6 },
    { key = "DSRADIAL", mn = "DS Radial", body = "/click WowCompanionPadRadial", icon = 134829, n = "Consumables Radial" },
    { key = "DSMAP", mn = "DS Map", body = "/click WowCompanionPadMap", icon = 134269, n = "Open Map" },
    { key = "DSCHAT", mn = "DS Chat", body = "/click WowCompanionPadChat", icon = 134332, n = "Open Chat" },
    { key = "DSHOME", mn = "DS Home Bar", body = "/click WowCompanionPadHome", icon = 134414, n = "Home Bar" },
    -- m169 (the user, 2026-11-16: "The polestar previous or next options should be able to be bound to keys in the controller bindings
    -- menus"): Polestar's Next / Previous step (Hub hub57's buttons; the app sends Map.lua's pg2 op 24 / 25 through its one Polestar menu:
    -- nothing skipped, nothing saved; no guide = nothing sent, "No Polestar step"). Icons: the game's gold arrows, right / left
    { key = "DSPSNEXT", mn = "DS Polestar Next", body = "/click WowCompanionPadPolestarNext", icon = 450908, n = "Polestar: next step" },
    { key = "DSPSPREV", mn = "DS Polestar Prev", body = "/click WowCompanionPadPolestarPrev", icon = 450906, n = "Polestar: previous step" },
    -- m170 (the user's picks, 2026-11-17: two new bindable DS commands, "Push to talk (hold)" and "Polestar menu"): Hub hub58's buttons.
    -- Push to talk: the app finds the held button on its own reader and records while it stays down (the toolbar's Hold to talk switch
    -- is not needed: binding it is the opt-in); the Polestar menu: the Map room's X route. Icons: the app draws its kit art for both
    -- (PadMapModel.kitArt); these file icons are the Chat / Map commands' own, for anything that reads the number
    { key = "DSPTT", mn = "DS Push to Talk", body = "/click WowCompanionPadTalk", icon = 134332, n = "Push to talk (hold)" },
    { key = "DSPSMENU", mn = "DS Polestar Menu", body = "/click WowCompanionPadPolestarMenu", icon = 134269, n = "Polestar menu" },
    { key = "TARGETNEARESTENEMY", mn = "DS Target Enemy", body = "/targetenemy", icon = 132212, n = "Target Nearest Enemy" },
    { key = "TARGETNEARESTFRIEND", mn = "DS Target Friend", body = "/targetfriend", icon = 135966, n = "Target Nearest Friend" },
    { key = "TARGETNEARESTENEMYPLAYER", mn = "DS Enemy Player", body = "/targetenemyplayer", icon = 132212, n = "Target Nearest Enemy Player" },
    { key = "TARGETNEARESTFRIENDPLAYER", mn = "DS Friend Player", body = "/targetfriendplayer", icon = 135966, n = "Target Nearest Friendly Player" },
    { key = "TARGETLASTTARGET", mn = "DS Last Target", body = "/targetlasttarget", icon = 132212, n = "Target Last Target" },
    { key = "ASSISTTARGET", mn = "DS Assist", body = "/assist", icon = 132333, n = "Assist Target" },
    { key = "FOCUSTARGET", mn = "DS Focus", body = "/focus", icon = 132212, n = "Focus Target" },
    { key = "FOLLOWTARGET", mn = "DS Follow", body = "/follow", icon = 132307, n = "Follow Target" },
    { key = "STARTATTACK", mn = "DS Start Attack", body = "/startattack", icon = 135641, n = "Start Attack" },
    { key = "PETATTACK", mn = "DS Pet Attack", body = "/petattack", icon = 132152, n = "Pet Attack" },
    { key = "DISMOUNT", mn = "DS Dismount", body = "/dismount", icon = 132261, n = "Dismount" },
    -- THE COMPANION'S OWN (the user 2026-09-30: "add some keybinds to the commands to basically navigate the dsforever homebar left or right"):
    -- the game's secure /click on Home's three plain buttons (Hub.lua), which write a `barcmd` document; Home's bar cursor moves / opens.
    -- Contract with Home (AGENT_LOG). Icons: UI Art's picks, the game's gold arrows (one family): left, right, down = into the room.
    { key = "DSBARLEFT", mn = "DS Bar Left", body = "/click WowCompanionBarLeft", icon = 450906, n = "Room Bar Left" },
    { key = "DSBARRIGHT", mn = "DS Bar Right", body = "/click WowCompanionBarRight", icon = 450908, n = "Room Bar Right" },
    { key = "DSBAROPEN", mn = "DS Bar Open", body = "/click WowCompanionBarOpen", icon = 450905, n = "Room Bar Open" },
    -- m33 THE EXTRA TAB (the user's picks 2026-10-07, via tracking: targeting, attack / stop casting, the DS companion, pet commands, sit /
    -- dismount / cancel form; all the game's own slash commands, read from this client's SlashCommands source). `pet` = pet classes only,
    -- `cls` = the classes that have a form to cancel. Icons: UI Art's picks (all in icons.pak; the pet ones are the game's own pet-bar pictures).
    { key = "CLEARTARGET", mn = "DS Clear Target", body = "/cleartarget", icon = 135768, n = "Clear Target" },
    { key = "CLEARFOCUS", mn = "DS Clear Focus", body = "/clearfocus", icon = 236179, n = "Clear Focus" },
    { key = "STOPATTACK", mn = "DS Stop Attack", body = "/stopattack", icon = 132343, n = "Stop Attack" },
    { key = "STOPCASTING", mn = "DS Stop Casting", body = "/stopcasting", icon = 135856, n = "Stop Casting" },
    { key = "PETFOLLOW", mn = "DS Pet Follow", body = "/petfollow", icon = 132328, n = "Pet Follow", pet = true },
    { key = "PETSTAY", mn = "DS Pet Stay", body = "/petstay", icon = 136106, n = "Pet Stay", pet = true },
    { key = "PETPASSIVE", mn = "DS Pet Passive", body = "/petpassive", icon = 132311, n = "Pet Passive", pet = true },
    { key = "PETDEFENSIVE", mn = "DS Pet Defensive", body = "/petdefensive", icon = 132110, n = "Pet Defensive", pet = true },
    { key = "PETAGGRESSIVE", mn = "DS Aggressive", body = "/petaggressive", icon = 132277, n = "Pet Aggressive", pet = true },
    { key = "PETDISMISS", mn = "DS Pet Dismiss", body = "/petdismiss", icon = 136222, n = "Pet Dismiss", pet = true },
    { key = "SIT", mn = "DS Sit", body = "/sit", icon = 136090, n = "Sit" },
    { key = "CANCELFORM", mn = "DS Cancel Form", body = "/cancelform", icon = 136116, n = "Cancel Form", cls = { DRUID = true, SHAMAN = true, PRIEST = true } },
    -- m34 camera zoom (the user's pick: "then camera zoom (prove it on the device first)"): the game's camera functions in a small macro;
    -- whether this client lets a macro call them is for the first device run to say (UI Art's icons)
    { key = "CAMZOOMIN", mn = "DS Zoom In", body = "/run CameraZoomIn(2)", icon = 134441, n = "Camera Zoom In" },
    { key = "CAMZOOMOUT", mn = "DS Zoom Out", body = "/run CameraZoomOut(2)", icon = 132172, n = "Camera Zoom Out" },
}

-- m34 THE GAME'S KEY BINDINGS ON A BUTTON (the user's pick A 2026-10-07, via tracking: "Jump / Interact / Autorun / Walk on any button ... A: Build for plain + ZL"): this client has
-- no /jump and no /interact, and no secure action for them (its SlashCommands and SecureTemplates, read 2026-10-07): they exist ONLY as key
-- bindings. So the ROUTER points the button's own key at the game's binding: a D-pad button with no trigger (1-4; the DS toolbar off: it
-- owns the bare D-pad) or ANY button with ZL (LT is the game's Shift on this device: "SHIFT-" + the key). ZR and ZL+ZR are paged by the
-- game itself: no key a binding can name, so they refuse. Per character; on every page (a binding knows no page); bound while nothing
-- holds the controller, carried into fights. Icons: UI Art's (the room draws its own fixed_jump / fixed_interact for those two).
local BINDS = {
    { key = "JUMP", n = "Jump", icon = 135992 },
    { key = "INTERACTTARGET", n = "Interact With Target", icon = 132938 },
    { key = "TOGGLEAUTORUN", n = "Auto Run", icon = 132307 },
    { key = "TOGGLERUN", n = "Walk / Run", icon = 132539 },
}
-- m150 STICK BUTTONS (GitHub #78): L3 / R3 as positions 9 / 10 of sets 1 (bare) and 2 (ZL), for the bindings above only; the game's own key
-- names (Bags.lua / Map.lua read the same two). Hash fields of BINDS (its ipairs list stays the four): no new main-chunk local
-- m157: a stick takes anything the eight take (OV.stk below: its own secure button for a spell / command / item / mount)
BINDS.STICK = { [9] = "PADLSTICK", [10] = "PADRSTICK" }
BINDS.SWORD = { [9] = "L3", [10] = "R3" }
local bindSlot, bindList                -- below (they need the character's key): the doc's view of a bound button, the Extra rows
local cmdSlot                           -- m41 (below): a command on a button, as the overlay keeps it
local OV                                -- m41 / m43 (below): the overlay (commands, fight spells); the reading uses it
-- the commands THIS character sees (pet commands for the pet classes, Cancel Form for the classes with forms); the Extra tab's first group
local PET_CLASSES = { HUNTER = true, WARLOCK = true, DEATHKNIGHT = true }
local function playerClass()
    local ok, _, token = CALL(function() return UnitClass("player") end)
    return ok and WC.isPlain(token) and type(token) == "string" and token or nil
end
local function commandList()
    local cls = playerClass()
    local out = {}
    for _, c in ipairs(COMMANDS) do
        -- m105: a spell radial's command only while that radial exists (without Radial.lua q2: the first one only)
        local sr = WC.spellRadial
        local srOk = not c.sr or ((type(sr) == "table" and type(sr.has) == "function") and sr.has(c.sr) or (not (type(sr) == "table" and sr.has) and c.sr == 1))
        if srOk and (not c.pet or (cls and PET_CLASSES[cls])) and (not c.cls or (cls and c.cls[cls])) then out[#out + 1] = c end
    end
    return out
end

local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
local SN = WC.SN
local function TS(fn) local v = S(fn); if type(v) == "string" and real(v) then return v end end
-- the character: name-realm, the key of every per-character store (m36: moved up, the stores below need it)
local function who()
    local k, n, r = WC.charKey()
    if k then return n, r end
    return TS(function() return UnitName("player") end), nil             -- m178: the name alone (the realm not known: no key)
end
local function whoKey()
    return (WC.charKey())                                               -- m178: nil until the realm is known (never "Name-" / "Name-?")
end
local function TN(fn) local v = S(fn); if type(v) == "number" then return v end end
local function TB(fn) local v = S(fn); if type(v) == "boolean" then return v end end
local function inCombat() return TB(function() return InCombatLockdown() end) == true end
-- m48 THE FIGHT AS THE EVENTS SAY IT (D's audit after test18: InCombatLockdown() is still false INSIDE PLAYER_REGEN_DISABLED, so the
-- padmap sent there said "no fight" and the app's D-pad picture waited for a later one): true from PLAYER_REGEN_DISABLED to
-- PLAYER_REGEN_ENABLED; the documents' fight flags read [fighting], never the lockdown alone
-- m49 (the user on test20: "the spell changes when I literally enter combat instead of when the other combat spells enter"): [sw] is
-- A / X / Y's FIGHT SWITCH itself (faceWant: in combat, or an attack / auto-repeat running and not given back), set where the faces
-- switch; the documents carry it as `fight`, and the D-pad's In-combat picture follows it, not the combat flag
local fightNow = { on = false, sw = false }
local function fighting() return fightNow.on or inCombat() end

local function word(key) local v = _G[key]; if type(v) == "string" and WC.isPlain(v) then return v end end
local function commandName(c) return word("BINDING_NAME_" .. c.key) or c.n end
local function macroName(c) return c.mn end

local function storage(page, set, pos)
    -- m57: a form chosen in the room (OV.fe): the set the game's stance bar lies over is that FORM's own bar (false = not learned yet)
    if OV and OV.fe then local fs = OV.feSlot(page, set, pos); if fs ~= nil then return fs or nil end end
    if type(WC.spellsStorageFor) ~= "function" then return nil end
    local ok, s = pcall(WC.spellsStorageFor, page, set, pos)
    if ok and type(s) == "number" then return s end
end
local function fixed(set, pos) return set == 1 and pos >= FIRST_RESERVED end

local FACE, faceRef, faceState, faceSetup         -- the base face buttons in fights (defined below, used by the reading too)
local dpadState                                    -- m25: the D-pad room bar (defined below, carried by the padmap)
local startState                                   -- m37: Start on plain Home (defined below, carried by the padmap)
local tooltipCd                                    -- the fight spell tooltip's cooldown (defined with the cooldowns, used by faceSetup)

-- ---------------------------------------------------------------- reading

-- THE COMBAT BUTTONS (the user 2026-10-01: "Per button, as small character macros"): a button that changes in a fight holds a CHARACTER
-- macro the companion made, named "DS Combat <storage slot>", whose body is the game's own condition:
--     #showtooltip
--     /cast [combat] <combat spell>; <otherwise spell>          (no "; otherwise" when the button was empty)
-- m32 (the user 2026-10-07: "the bars can be used for anything and should be able to be replaced by anything"): an ITEM on the button stays
-- for outside fights as its own line, "/use [nocombat] item:<id>" after "/cast [combat] <combat spell>". A macro, a mount or a flyout cannot
-- run from inside a macro: the room asks first, naming it, and then the combat spell REPLACES it (outside fights the button does nothing).
-- The GAME picks at the press; nothing of ours runs in a fight. Made, changed and cleared only out of combat (CreateMacro / EditMacro /
-- DeleteMacro are refused in combat). Icon 134400 + #showtooltip: the game shows the spell it would cast now.
local COMBAT_PREFIX = "DS Combat "
-- (m247: DYNAMIC_ICON went with the last macro maker)
local function isCombatName(n) return type(n) == "string" and n:sub(1, #COMBAT_PREFIX) == COMBAT_PREFIX end
local function trim(v) return v and (v:gsub("^%s+", ""):gsub("%s+$", "")) end
-- the combat spell, the otherwise SPELL, and (m32) the otherwise ITEM's id
local function parseCombat(body)
    if type(body) ~= "string" then return nil end
    local line = body:match("/cast %[combat%]%s*([^\n]+)")
    if not line then return nil end
    local c, o = line:match("^([^;]+);(.+)$")
    if not c then c = line end
    c, o = trim(c), trim(o)
    if c == "" then return nil end
    if o == "" then o = nil end
    local oi = tonumber(body:match("/use %[nocombat%]%s*item:(%d+)") or "")
    return c, o, oi
end
-- START ATTACK ON CAST (the user 2026-10-01: "when I attack an enemy with a spell or ability, I also begin to start attack on them"; the
-- pick: "Also the attack spells on the ZL / ZR buttons and the D-pad: each becomes a small Character Macro"). The game has no option for it
-- (its settings code, camelot) and nothing can be added to its own buttons without taint, so with the setting ON each plain HARMFUL spell
-- on the trigger layers and the base D-pad (every page) becomes the companion's character macro "DS Attack <storage slot>":
--     #showtooltip
--     /target [noexists][dead] softenemy
--     /startattack [harm,nodead]
--     /cast <spell>
-- (the game shows the spell's icon, cooldown and range for it); the combat buttons and the fight spells on A / X / Y get the same line.
-- Made only out of combat; the free Character Macro slots are counted first and a button that does not fit stays a plain spell (said);
-- a macro of that name that is not the companion's is never touched. OFF puts the EXACT spell (its own id: its rank) back on every button
-- that still holds the companion's macro, and deletes the macro. The record (m36: per character): WowCompanionSpellsDB.attackBy[name-realm] = { on, slots = { [s] = {id, n} } }.
local ATTACK_PREFIX = "DS Attack "
local function isAttackName(n) return type(n) == "string" and n:sub(1, #ATTACK_PREFIX) == ATTACK_PREFIX end
-- THE SOFT TARGET (the user 2026-10-01 ~09:32: "when casting a spell my start attack does not seem to want to trigger on the next guy, so
-- im standing there"). With a controller the game soft-targets the nearest enemy and makes it the REAL target only when a harmful spell
-- actually goes out (UNIT_SPELLCAST_SENT: blizzard_gamepadtargeting/targetlogic.lua OnAbilityUsed). "/startattack [harm]" reads the real
-- target only, so on a new mob the first cast never started the attack, and with no mana (the spell never goes out) nothing ever did. So:
-- with no living target, the game's soft enemy is targeted FIRST (the same unit the game itself would pick), then the attack, then the
-- cast: the attack starts even when the cast fails (mana, range, cooldown).
-- m21: every start-attack line also clicks the router's re-arm button (the user 2026-10-01, after B gave A / X / Y back mid-fight: "Starting
-- an attack gets them back"): a secure click from the game's own macro, so it works in a fight; only on a living hostile target
local REARM = "WowCompanionFaceRearm"
local function attackLines(cond)
    if cond == "" then return "/target [noexists][dead] softenemy\n/startattack [harm,nodead]\n/click [harm,nodead] " .. REARM .. "\n" end
    return "/target [" .. cond .. ",noexists][" .. cond .. ",dead] softenemy\n/startattack [" .. cond .. ",harm,nodead]\n/click [" .. cond
        .. ",harm,nodead] " .. REARM .. "\n"
end
local function parseAttack(body)
    if type(body) ~= "string" or not body:find("/startattack", 1, true) then return nil end
    local n = body:match("\n/cast ([^\n]+)$") or body:match("\n/cast ([^\n]+)\n")
    n = trim(n)
    if n and n ~= "" then return n end
end
-- m36 PER CHARACTER (the user 2026-10-07, after other characters' fight spells replaced the Shaman's: "we just need to figure out a way to make the keybinds per charactor specific"): the record of
-- which bar slots hold our attack macro describes THIS character's bars, and the switch is the character's too (WowCompanionSpellsDB.attackBy
-- [name-realm]). A character's first record takes the user's own choice from the old shared record (on, when it was chosen); its slots are
-- adopted from the old shared record only where its own bar proves them (attackAdopt, at login). The old shared record is never written again.
local attackScratch = nil
local function attackDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    local k = whoKey()
    if not k then                                                       -- no character yet (before login): a scratch record, never saved
        attackScratch = attackScratch or { on = true, slots = {} }
        return attackScratch
    end
    if type(db.attackBy) ~= "table" then db.attackBy = {} end
    local a = db.attackBy[k]
    if type(a) ~= "table" then
        a = { on = true, slots = {} }                                   -- m23: ON (the user's default)
        local old = db.attack
        if type(old) == "table" and old.chosen then a.on, a.chosen = old.on == true, true end
        db.attackBy[k] = a
    end
    if type(a.slots) ~= "table" then a.slots = {} end
    return a
end
-- ON BY DEFAULT (the user 2026-10-01: "Oh I want this on by default"): until the user CHOOSES in Home's Settings (`chosen`), the switch is
-- on; m13 saved a plain default `on = false` without `chosen`, which counts as not chosen. A choice is remembered.
local function attackOn()
    local a = attackDB()
    if a.chosen then return a.on == true end
    return true
end
local function harmful(spell)
    if spell == nil then return false end
    return TB(function() return C_Spell.IsSpellHarmful(spell) end) == true
end
-- an item named in a combat macro (m32): its id, name and icon, marked `item`
local function itemRef(id)
    if type(id) ~= "number" then return nil end
    return { id = id, item = true, n = TS(function() return C_Item.GetItemNameByID(id) end),
             i = TN(function() return C_Item.GetItemIconByID(id) end) }
end
-- a spell named in a combat macro: its id and icon, as the game has it
local function spellRef(name)
    if not name then return nil end
    local r = { n = name }
    local okI, info = CALL(function() return C_Spell.GetSpellInfo(name) end)
    if okI and type(info) == "table" then
        r.id = TN(function() return info.spellID end)
        r.i = TN(function() return info.iconID end)
    end
    return r
end

-- one slot: its kind, id, name and icon (a spell, an item, a macro, a combat button, or nothing)
local function readSlot(s)
    local ok, kind, id, sub = CALL(function() return GetActionInfo(s) end)
    local out = { s = s }
    if not ok or not WC.isPlain(kind) or type(kind) ~= "string" then out.kind = "none" return out end
    out.id = WC.isPlain(id) and type(id) == "number" and id or nil
    out.i = TN(function() return GetActionTexture(s) end)
    -- m163: a pet spell on a bar reads "spell", id, "pet" (actionbareditframe.lua; a "petaction" read as the same)
    if kind == "petaction" or (kind == "spell" and sub == "pet") then out.pet = true; kind = "spell" end
    if kind == "spell" then
        out.kind = "spell"
        out.n = out.id and TS(function() return C_Spell.GetSpellName(out.id) end)
    elseif kind == "item" then
        out.kind = "item"
        out.n = out.id and TS(function() return C_Item.GetItemNameByID(out.id) end)
    elseif kind == "macro" then
        -- by NAME: on this client a macro that resolves to a spell reports the SPELL's id here (Cast's finding), not its own index
        out.kind = "macro"
        local mname = TS(function() return GetActionText(s) end)
        local mi = mname and TN(function() return GetMacroIndexByName(mname) end)
        if mi and mi > 0 then out.id = mi end
        local okm, n, _, body = CALL(function() return GetMacroInfo(out.id) end)
        out.n = okm and WC.isPlain(n) and type(n) == "string" and n or mname
        if isCombatName(out.n) and okm and WC.isPlain(body) then
            local c, o, oi = parseCombat(body)
            if c then out.kind, out.c, out.o = "combat", spellRef(c), (o and spellRef(o)) or itemRef(oi) end
        elseif isAttackName(out.n) and okm and WC.isPlain(body) then
            -- the companion's attack macro: the SPELL it casts (the record's exact id when the record knows this slot), marked `sa`
            local n = parseAttack(body)
            if n then
                local rec = attackDB().slots[s]
                local ref = spellRef(n)
                out.kind, out.sa, out.mi, out.n = "spell", true, out.id, n
                out.id = (type(rec) == "table" and rec.n == n and rec.id) or (ref and ref.id) or nil
                out.i = (ref and ref.i) or out.i
            end
        end
    elseif kind == "summonmount" then
        out.kind = "other"      -- m33: a mount, named (still "other": the Replace box names it, as m32)
        out.mount = out.id
        local okm, n = CALL(function() return C_MountJournal.GetMountInfoByID(out.id) end)
        out.n = okm and WC.isPlain(n) and type(n) == "string" and n or nil
    else
        out.kind = "other"      -- a flyout, a companion ...: shown by its icon
    end
    return out
end

-- m33 THE EXTRA TAB'S MOUNTS (the user 2026-10-07: "Any Item from a bag (mount hearthstone etc)"; this client keeps mounts in its Mount
-- Journal, not the bags): the character's collected mounts it may show (shouldHideOnChar off), by name; and its ITEMS: every bag item with a
-- use (C_Item.GetItemSpell), once each, by name. Read-only; both travel in the padmap doc, so the app counts the very same list.
local MAX_MOUNTS, MAX_ITEMS = 80, 80
-- m218 (issue 657, the fight's edge stutter) + fb1 (fix/addon-frame-budget), ONE CACHE since m219: the two lists (and the Macros grid's)
-- are KEPT (OV.fbList, below the overlay) and built again only when their own events said they changed or they are OV.FB_LIST_MAX_S old,
-- and only out of a fight and not in the second after one (OV.fbMay): the padmap a fight's edge sends (R.edgeEmit), a loot's, a
-- modifier's read the kept ones instead of walking the whole mount journal and every bag slot. mountList() / itemList() are the cache;
-- (true) is the cache's own read. Read only, as before
local function mountList(raw)
    if raw ~= true then return OV.fbList("mounts", mountList) end
    local out = {}
    local ok, ids = CALL(function() return C_MountJournal.GetMountIDs() end)
    if not ok or type(ids) ~= "table" then return out, true end         -- m218: not read: tried again next time (dirty kept)
    for _, id in ipairs(ids) do
        if type(id) == "number" and WC.isPlain(id) then
            local okm, name, spellID, icon, _, _, _, _, _, _, hide, collected = CALL(function() return C_MountJournal.GetMountInfoByID(id) end)
            if okm and collected == true and hide ~= true and WC.isPlain(name) and type(name) == "string" then
                out[#out + 1] = { kind = "mount", id = id, n = name, i = WC.isPlain(icon) and type(icon) == "number" and icon or nil,
                                  sp = WC.isPlain(spellID) and type(spellID) == "number" and spellID or nil }
            end
        end
    end
    table.sort(out, function(a, b) return a.n < b.n end)
    while #out > MAX_MOUNTS do table.remove(out) end
    return out
end
local function itemList(raw)
    if raw ~= true then return OV.fbList("items", itemList) end
    local out, seen = {}, {}
    local okn, nb = CALL(function() return NUM_BAG_SLOTS end)
    local last = (okn and type(nb) == "number" and nb or 4) + 1                          -- + the reagent bag
    for bag = 0, last do
        local okc, n = CALL(function() return C_Container.GetContainerNumSlots(bag) end)
        for slot = 1, (okc and type(n) == "number" and WC.isPlain(n) and n or 0) do
            local oki, info = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
            local id = oki and type(info) == "table" and TN(function() return info.itemID end) or nil
            if id and not seen[id] then
                seen[id] = true
                local oks, use = CALL(function() return C_Item.GetItemSpell(id) end)
                if oks and WC.isPlain(use) and use ~= nil then
                    local name = TS(function() return C_Item.GetItemNameByID(id) end)
                    if name then out[#out + 1] = { kind = "item", id = id, n = name, i = TN(function() return info.iconFileID end) } end
                end
            end
        end
    end
    table.sort(out, function(a, b) return a.n < b.n end)
    while #out > MAX_ITEMS do table.remove(out) end
    return out
end
-- the Extra tab's whole list, in its order: the commands, the mounts, the items (PadTabCtl's rows and the "extra" pad row count it alike)
local function extraList()
    local out = {}
    for _, c in ipairs(commandList()) do out[#out + 1] = { kind = "command", key = c.key, n = commandName(c) } end
    for _, b in ipairs(bindList()) do out[#out + 1] = { kind = "bind", key = b.key, n = b.n } end          -- m34
    for _, m in ipairs(mountList()) do out[#out + 1] = m end
    for _, it in ipairs(itemList()) do out[#out + 1] = it end
    return out
end

local function macroCounts()
    local ok, general, char = CALL(function() return GetNumMacros() end)
    local m = {}
    if ok and WC.isPlain(general) and type(general) == "number" then m.general = { n = general } end
    if ok and WC.isPlain(char) and type(char) == "number" then m.char = { n = char } end
    -- this client keeps the limits in Constants.MacroConsts (its macro window: 120 General, 30 per character; seen on the Thor 2026-09-30 as
    -- "General Macros 2 / ?" while only the old global names were read); the old globals stay as the fallback
    local maxG = SN(function() return Constants.MacroConsts.MAX_ACCOUNT_MACROS end) or SN(function() return MAX_ACCOUNT_MACROS end)
    local maxC = SN(function() return Constants.MacroConsts.MAX_CHARACTER_MACROS end) or SN(function() return MAX_CHARACTER_MACROS end)
    if m.general then m.general.max = maxG end
    if m.char then m.char.max = maxC end
    return m
end

local function macroIndex(name)
    local i = TN(function() return GetMacroIndexByName(name) end)
    if i and i > 0 then return i end
end

local shownPage = nil           -- the page the tab shows (nil = the game's current one)
local function gamePage()
    local pu = _G.GamepadMainActionBarFrame and _G.GamepadMainActionBarFrame.PageUnit
    return pu and TN(function() return pu:GetCurrentPage() end) or 1
end

function WC.collectPadMap()
    local page = shownPage or gamePage()
    local doc = { page = page, pages = PAGES, combat = fighting() or nil, fight = fightNow.sw or nil, sets = {},
                  xw = OV.ms and OV.ms.way() or nil, xcw = OV.ms and OV.ms.classWay() or nil,   -- m240: the swap's way round (and the class's own)
                  bd = OV.bdt and OV.bdt.ref() or nil }                    -- m242: B's Back on a double tap (dt) and its window (dw)
    if type(WC.slotGate) == "table" and type(WC.slotGate.doc) == "function" then doc.pg = WC.slotGate.doc() end    -- m226
    for set = 1, SETS do
        local row = { set = set, slots = {} }
        for pos = 1, POSITIONS do
            if fixed(set, pos) then
                row.slots[pos] = { pos = pos, kind = "fixed", n = word(FIXED[pos]), cf = faceRef(pos), h = OV.hold.ref(OV.hold.at("f" .. pos)),
                                   hc = OV.hold.ref(OV.hold.at("f" .. pos, "combat")), al = OV.alert.ref("f" .. pos),   -- m230: its alerts
                                   x = OV.ms and OV.ms.ref(OV.ms.at("f" .. pos)), xc = OV.ms and OV.ms.ref(OV.ms.at("f" .. pos, "combat")),   -- m240: its swaps
                                   xh = OV.ms and OV.hold.ref(OV.ms.hat("f" .. pos)), xhc = OV.ms and OV.hold.ref(OV.ms.hat("f" .. pos, "combat")) }   -- the Melee holds
            else
                local s = storage(page, set, pos)
                local slot = OV.view(set, pos, s)                     -- m43: a binding, a command, the bar; a fight spell over it
                slot.pos = pos
                slot.h = OV.hold.ref(OV.hold.at(s))                       -- m190: the place's hold spell (Out of combat)
                slot.hc = OV.hold.ref(OV.hold.at(s, "combat"))            -- m190: In combat's
                slot.al = OV.alert.ref(s)                                 -- m230: In combat's skill alerts (m its press, a its hold)
                slot.x = OV.ms and OV.ms.ref(OV.ms.at(s))                 -- m240: the place's swap (Out of combat)
                slot.xc = OV.ms and OV.ms.ref(OV.ms.at(s, "combat"))      -- m240: In combat's
                slot.xh = OV.ms and OV.hold.ref(OV.ms.hat(s))             -- m240: the Melee holds (m241: none, OV.ms.hdb inert)
                slot.xhc = OV.ms and OV.hold.ref(OV.ms.hat(s, "combat"))
                row.slots[pos] = slot
            end
        end
        doc.sets[set] = row
    end
    -- m55: the character's forms (index order; `on` = the form now) and every form's own In-combat spells, as a flat list
    local forms = OV.forms()
    doc.forms = #forms > 0 and forms or nil
    -- m57: where the form bar lies, the form being edited, and each learned form's own bar (its eight places' pictures) for the views
    doc.stance = OV.stanceAt()
    doc.fe = OV.fe
    local fbl = {}
    local stp = doc.stance
    if stp then
        for _, fo in ipairs(forms) do
            local first = OV.fsdb()[fo.id]
            if type(first) == "number" then
                for pos = 1, POSITIONS do
                    local sl = readSlot(first + pos - 1)
                    if sl.kind ~= "none" then fbl[#fbl + 1] = { f = fo.id, p = pos, i = sl.i or 0, n = sl.n } end
                end
            end
        end
    end
    doc.fb = #fbl > 0 and fbl or nil
    local ffl = {}
    for fid, t in pairs(OV.ffdb()) do
        if type(t) == "table" then
            for pos, e in pairs(t) do
                if type(pos) == "number" and type(e) == "table" and type(e.n) == "string" then
                    local r = OV.ftRef(e)                                   -- m141: a whole-button thing: `t`, `key`, no id
                    local fb, fp = OV.ffPos(pos)                            -- m204: its set (`b`, none = the bare set) and position
                    ffl[#ffl + 1] = { f = fid, b = (fb and fb ~= 1) and fb or nil, p = fp, id = r.id, n = e.n, i = r.i or e.i, t = r.t, key = r.key, ms = r.ms, mt = r.mt }   -- m165
                end
            end
        end
    end
    doc.ff = #ffl > 0 and ffl or nil
    -- m160: the Smart Range clean-up's counts for this character (OV.srx.doc: m / b / k, p = not run yet), the problem report's line
    doc.srx = OV.srx and OV.srx.doc() or nil
    -- m59: X fishes while a fishing pole is in the main hand (the player's Fishing spell: id, name, icon); absent = X as it is
    doc.fish = OV.fish and { id = OV.fish.id, n = OV.fish.n, i = OV.fish.i } or nil
    -- m61: Smart Y's pick while it would act on a bare Y (out of combat, nothing targeted): id, name, icon, k = food / drink / both
    -- m62 SMART BUFFS: the rows ({ ids }), the self-buffs offered ({ id, n, i, k }), the first unsatisfied row (at), the cell row
    doc.sb = (OV.sbDoc and pcall(OV.sbDoc)) and OV.sbDocNow or nil
    -- m74: the quest item armed on Y (Home's Y shows it): id, name, icon, the quest
    doc.qitem = OV.qiNow and { id = OV.qiNow.item, i = OV.qiNow.icon, q = OV.qiNow.q, n = OV.qiNow.name } or nil
    doc.smarty = OV.smartyShown and { id = OV.smartyShown.id, n = OV.smartyShown.n, i = OV.smartyShown.i, k = OV.smartyShown.k } or nil
    doc.macros = macroCounts()
    doc.face = faceState()
    doc.dpad = dpadState()
    doc.start = startState and startState() or nil
    doc.pf = OV.pf and OV.pf.doc() or nil                               -- m165: B's pet follow (the app's row and its word)
    -- m190: hold to cast may be set (m194: always); m194: n = the hold time's looks (2 / 3 / 4), lk = the looks the hold clock was given
    -- since the load (a number that grows while presses are kept: the device check that the game's 0.2 s looks run the clock)
    doc.hold = { on = OV.hold.usable() or nil, n = OV.hold.ticks(),
                 lk = OV.hold.ck and tonumber(TS(function() return tostring(OV.hold.ck:GetAttribute("wc-hl") or 0) end)) or nil,
                 cn = OV.hold.need(), ft = OV.hold.ft,                 -- m199: the clock's real looks, the game's longest frame (ms)
                 hb = OV.hold.bump or 0 }                               -- m202: the app's session bump this F holds (0-3 x 34 ms)
    local a = attackDB()
    local nslots = 0
    for _ in pairs(a.slots) do nslots = nslots + 1 end
    -- m40 / m43: commands (m41) and fight spells on any button (m43) are the overlay now: only start attack on cast stays paused
    doc.paused = nil
    -- m52: start attack on cast is the ROUTER's now (no macro): never paused
    doc.sa = { on = attackOn(), chosen = a.chosen or nil, n = nslots, full = a.full, user = a.user, refused = a.refused, pending = a.pending,
               cols = WC.spellsAttackCols }
    doc.commands = {}
    for _, c in ipairs(commandList()) do
        local mi = macroIndex(macroName(c))
        -- m41: a command needs no macro any more (the overlay): always "made"
        doc.commands[#doc.commands + 1] = { key = c.key, n = commandName(c), i = c.icon, b = c.body, made = true }
    end
    -- m34: the bindings a button can take (after the commands), m33: the Extra tab's mounts and items, the order the room counts them
    doc.binds = bindList and bindList() or {}
    doc.sticks = OV.stk.doc()                                            -- m150: L3 / R3 of the bare set and ZL
    doc.mounts, doc.items = {}, {}
    for _, m in ipairs(mountList()) do doc.mounts[#doc.mounts + 1] = { id = m.id, n = m.n, i = m.i } end    -- m219: the one kept list
    for _, it in ipairs(itemList()) do doc.items[#doc.items + 1] = { id = it.id, n = it.n, i = it.i } end
    doc.macs = OV.macList and OV.fbList("macs", OV.macList) or nil      -- m177: the chooser's Macros grid (PadTabCtl p57)
    if doc.macs and #doc.macs == 0 then doc.macs = nil end
    return doc
end

-- ---------------------------------------------------------------- the documents

local lastKey = nil
local function emit(force)
    local doc = WC.collectPadMap()
    local key = WC.encode(doc)
    if key == lastKey and not force then return false end
    lastKey = key
    local out = { type = "padmap", v = PV, m = doc }
    WC.send(WC.encodeWith and WC.encodeWith(out, { m = key }) or WC.encode(out))     -- fb1: the key spliced in, not encoded again
    return true
end

local function ack(op, ok, why, s)
    WC.send(WC.encode({ type = "padack", v = PV, op = op, ok = ok and true or false, why = why, s = s }))
    WC.push()
    -- capture v8: a refusal because of the fight pulses Home's red flash (Book.lua's helper; a no-op when Spells does not hold)
    if why == "combat" and type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
end

local queued = false
local function soon()
    if queued then return end
    queued = true
    C_Timer.After(0.3, function() queued = false; if emit(false) then WC.push() end end)
end

-- ---------------------------------------------------------------- the actions

-- the checks every change makes first; the slot must be a real, changeable one
local function target(page, set, pos)
    if inCombat() then return nil, "combat" end
    if type(page) ~= "number" or page < 1 or page > PAGES or type(set) ~= "number" or set < 1 or set > SETS
        or type(pos) ~= "number" or pos < 1 or pos > POSITIONS then return nil, "bad place" end
    if fixed(set, pos) then return nil, "fixed" end
    local s = storage(page, set, pos)
    if not s then return nil, "no slot" end
    return s
end

-- a book slot's spell: its id and the name the game gives it (the combat macro names spells)
local function bookSpell(bookSlot)
    if type(bookSlot) ~= "number" then return nil end
    -- m163: a pet slot as it travels (Spells s10): (id, name, true) for a pet spell; a pet slot without one is no spell
    if type(WC.spellsPetAt) == "function" then
        local okp, pid, pname = pcall(WC.spellsPetAt, bookSlot)
        if okp and pid == false then return nil end
        if okp and type(pid) == "number" and type(pname) == "string" then return pid, pname, true end
    end
    local okI, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(bookSlot, BANK_PLAYER) end)
    local id = okI and type(info) == "table" and TN(function() return info.spellID end)
    local name = id and TS(function() return C_Spell.GetSpellName(id) end)
    if id and name then return id, name end
end

-- the companion's combat macro is deleted once no action slot holds it (the 30 character macros are few); `except` = the slot just changed
local LAST_ACTION_SLOT = 360
local function dropIfUnused(mi, except)
    if type(mi) ~= "number" then return end
    local okN, n, _, body = CALL(function() return GetMacroInfo(mi) end)
    if not (okN and (isCombatName(n) or isAttackName(n))) then return end   -- only ever our own
    if isAttackName(n) and not (WC.isPlain(body) and parseAttack(body)) then return end   -- a user's macro of that name: never
    for a = 1, LAST_ACTION_SLOT do
        if a ~= except then
            local okA, kind = CALL(function() return GetActionInfo(a) end)
            if okA and kind == "macro" then
                local an = TS(function() return GetActionText(a) end)
                if an == n then return end
            end
        end
    end
    CALL(function() return DeleteMacro(mi) end)
end

-- ---------------------------------------------------------------- the base face buttons in fights
-- The user 2026-10-01: "Yes, per button": in a FIGHT the no-trigger X / Y / A cast a spell the user picked; ZL / ZR / ZL+ZR + X / Y / A keep
-- their own layer's buttons; out of a fight they are Interact / Inspect / Jump, UNTOUCHED; B stays the game's Back.
-- MEASURED (m7 on the Thor, 2026-10-01 06:22, the user: "My character jumped"): an OVERRIDE binding (a secure header's) LOSES on these keys.
-- In controller mode the game keeps PAD1 / 3 / 4 in its own binding CONTEXT (Enum.BindingContext.GamepadModeInGameCore, blizzard_gamepad
-- core.lua), wired to its scripted top-bar buttons (mainactionbarframe.lua: SetupNonBindableJump etc.); Interact measured the game re-taking
-- PAD1 37 times in 29 s (2026-09-28). GetBindingAction(key, true) cannot see that context (it read "" even out of combat).
-- HOW NOW (the user 2026-10-01: "Try the deeper route", in its fight-only form): the game's OWN key setting, in that context, only for the
-- length of each fight. PLAYER_REGEN_DISABLED fires BEFORE the combat lockdown (MEASURED on the Thor: InCombatLockdown() false inside it,
-- true 0.5 s later), so there SetBinding(key, "CLICK <our button>:LeftButton", context) points the bare key at the companion's own
-- SecureActionButton (type spell). The three trigger names (GAMEPAD_MOD_* .. "-" .. key) that have nothing of their own are pointed at the
-- key's old action first, so ZL / ZR + A keep their layers (they used to fall back to the bare key). PLAYER_REGEN_ENABLED (after the lockdown)
-- puts back every key that is still ours, as it was.
-- NEVER SAVED: no SaveBindings anywhere (the game saves only from its settings screens). What is changed is written to
-- WowCompanionSpellsDB.faceSwap BEFORE the change, so a crash / reload mid-fight is repaired at the next PLAYER_ENTERING_WORLD out of combat.
-- Every change is read back in the context (GetBindingAction(key, false, context): the form the game's keybinding screen uses);
-- `armed` = the positions whose key points at our button now, with the layer that took it ("g" the gamepad context; "n" = the gamepad
-- context refused our button, so the key was freed there for the fight and pointed at our button in the plain one: the FALLBACK). Nothing of Blizzard's is called but the game's own key-setting functions.
local function readKey(k, ctx)
    local ok, v = pcall(GetBindingAction, k, false, ctx)
    return (ok and type(v) == "string") and v or ""
end
local function setKey(k, action, ctx)
    local ok, r = pcall(SetBinding, k, action, ctx)
    return ok and r ~= false
end
local function bindCtx()
    local e = _G.Enum and _G.Enum.BindingContext
    return e and e.GamepadModeInGameCore or nil
end
-- m36 PER CHARACTER (the user 2026-10-07, after other characters' fight spells replaced the Shaman's: "we just need to figure out a way to make the keybinds per charactor specific"): the base X / Y / A
-- fight spells are the character's (WowCompanionSpellsDB.faceBy[name-realm]). The old shared record (whichever character set it last) is
-- dropped (the user: "I dont need anything restored"): every character starts with none and is offered its class's starter set (m23).
local faceScratch = {}
local function faceStore()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    db.combatFace = nil
    local k = whoKey()
    if not k then return faceScratch end                                -- no character yet (before login): never saved
    if type(db.faceBy) ~= "table" then db.faceBy = {} end
    if type(db.faceBy[k]) ~= "table" then db.faceBy[k] = {} end
    return db.faceBy[k]
end
-- (m45: the m23 starter suggestion and its STARTER table are removed; the user: nothing is ever suggested)
local function bookByName()
    local out, order, gap = {}, {}, 0
    for i = 1, 400 do
        local okI, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(i, BANK_PLAYER) end)
        if okI and type(info) == "table" then
            gap = 0
            local id = TN(function() return info.spellID end)
            local passive = TB(function() return info.isPassive end) == true
            local name = id and TS(function() return C_Spell.GetSpellName(id) end)
            if name and not passive and not out[name] then out[name] = { slot = i, id = id }; order[#order + 1] = name end
        else
            gap = gap + 1
            if gap > 20 then break end
        end
    end
    return out, order
end
-- ---------------------------------------------------------------- the D-pad room bar's choice (m25), per character
-- The bars and keys are the CHARACTER's: the choice is kept per character (name-realm) in the saved file (m24's `true` = the user's yes to
-- Home's prompt, carried over as yes to the room bar)
local function dpadDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.dpad) ~= "table" then db.dpad = {} end
    return db.dpad
end
-- true / false / nil (never asked)
local function dpadWant()
    local k = whoKey()
    local v = k and dpadDB()[k]
    if v == true or v == false then return v end
end
-- m27 COMBAT CONTROLS (the user 2026-10-05, the Controller room's toggle: "Yes, exactly that"): OFF = A / X / Y are always the game's own
-- (Jump / Interact / Inspect), in fights too; the chosen fight spells are KEPT for when it is on again. Per character, ON unless turned off.
-- m34 the bindings' store: per character, "set:pos" -> the binding's name
local function bindsDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.binds) ~= "table" then db.binds = {} end
    return db.binds
end
local function bindStore()
    local k = whoKey()
    if not k then return {} end
    local all = bindsDB()
    if type(all[k]) ~= "table" then all[k] = {} end
    return all[k]
end
local function bindAt(set, pos) return bindStore()[set .. ":" .. pos] end
local function bindByKey(k) for _, b in ipairs(BINDS) do if b.key == k then return b end end end
local function bindName(b) return word("BINDING_NAME_" .. b.key) or b.n end
-- may this button take a binding? true, or false + why ("fixed" the game's four, "dpad bar" the DS toolbar's D-pad, "layer" ZR / ZL+ZR)
local function bindAllowed(set, pos)
    if BINDS.STICK[pos] then                                            -- m150: L3 / R3, bare or ZL (no toolbar, no fixed four)
        if set ~= 1 and set ~= 2 then return false, "layer" end
        return true
    end
    if set == 1 and pos >= FIRST_RESERVED then return false, "fixed" end
    if set ~= 1 and set ~= 2 then return false, "layer" end
    if set == 1 and dpadWant() == true then return false, "dpad bar" end
    return true
end
-- ---------------------------------------------------------------- m41 S2 (commands): THE OVERLAY
-- The user's ruling 2026-10-09 (no trace in the player's setup) and pick ("overlay, keep all"): a COMMAND on a button is no macro any
-- more. It is this character's overlay entry for that bar slot (WowCompanionSpellsDB.cmdBy[name-realm][slot] = { k, page, set, pos }),
-- run by the ROUTER: its own secure button on the bare key reads the live slot under the press (every layer and page, in fights too: m26's
-- per-slot macro text, "wc-mt-<slot>") and runs the command's text. The player's own bar slot underneath is never touched (what a PC
-- shows); Clear takes the overlay off. Kept only in our SavedVariables; nothing of it exists while the add-on is off.
OV = {}                                 -- (one name: the main chunk's locals are counted, Lua's 200)
-- m219 THE KEPT LISTS, ONE CACHE (int/1577: m218's OV.lc from fix/combat-edge-stutter and fb1's OV.fbList from fix/addon-frame-budget
-- kept the same mount / item lists twice; now only this one): mountList() / itemList() / the Macros grid's OV.macList are read again
-- only when (a) their own events said they changed (OV.FB_LIST_EV: the journal's for the mounts, the bags' for the items,
-- UPDATE_MACROS / OV.macWatch for the macros, PLAYER_ENTERING_WORLD all) or (b) they are OV.FB_LIST_MAX_S old - and in either case
-- only while OV.fbMay(): out of a fight and not in the second after one (OV.fbHold, set at PLAYER_REGEN_ENABLED). A list never read
-- yet is read at once. collectPadMap (R.edgeEmit's padmap too) and extraList read it. A failed read stays dirty. The rows are read only.
-- m226 (fix/1047-freeze): the automatic placements wait for the placement gate's safe moment (Spells.lua s19 WC.slotGate.later)
function OV.gateLater(key, fn)
    local g = WC.slotGate
    if type(g) == "table" and type(g.later) == "function" then return g.later(key, fn) end
    pcall(fn)
    return true
end
OV.FB_LIST_MAX_S = 60
OV.fbLists = { mounts = {}, items = {}, macs = {} }
OV.fbHold = -1e9
function OV.fbNow() return SN(GetTime) or 0 end
function OV.fbMay() return not fighting() and OV.fbNow() >= OV.fbHold end
function OV.fbList(k, read)
    local c = OV.fbLists[k]
    local now = OV.fbNow()
    if c.v and not ((c.dirty or now - (c.at or 0) >= OV.FB_LIST_MAX_S) and OV.fbMay()) then return c.v end
    local ok, v, failed = pcall(read, true)
    v = ok and type(v) == "table" and v or {}
    c.v, c.dirty, c.at = v, (not ok) or failed == true, now
    OV.fbReads = (OV.fbReads or 0) + 1
    return v
end
OV.FB_LIST_EV = { NEW_MOUNT_ADDED = "mounts", MOUNT_JOURNAL_USABILITY_CHANGED = "mounts", COMPANION_LEARNED = "mounts",
                  COMPANION_UNLEARNED = "mounts", COMPANION_UPDATE = "mounts", BAG_UPDATE_DELAYED = "items",
                  GET_ITEM_INFO_RECEIVED = "items", UPDATE_MACROS = "macs", PLAYER_ENTERING_WORLD = "all" }
OV.fbListF = CreateFrame("Frame")
for e in pairs(OV.FB_LIST_EV) do pcall(function() OV.fbListF:RegisterEvent(e) end) end
OV.fbListF:SetScript("OnEvent", function(_, e)
    local k = OV.FB_LIST_EV[e]
    if k == "all" then for _, c in pairs(OV.fbLists) do c.dirty = true end
    elseif k then OV.fbLists[k].dirty = true end
end)
-- m150 THE STICKS' STATE (functions before WC.padMap, below): the four chords; per chord the losses (n, at), a re-take seen by the check
-- (pending), "taken" (no longer bound), the last read (st "ok" / nil, cx the gamepad context's read when it differs); `who` = whose
OV.stk = { chord = { PADLSTICK = 9, PADRSTICK = 10, ["SHIFT-PADLSTICK"] = 9, ["SHIFT-PADRSTICK"] = 10 },
           taken = {}, n = {}, at = {}, pending = {}, st = {}, cx = {}, who = nil, WINDOW = 30, LIMIT = 2 }
function OV.db()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.cmdBy) ~= "table" then db.cmdBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.cmdBy[k]) ~= "table" then db.cmdBy[k] = {} end
    return db.cmdBy[k]
end
function OV.byKey(key) for _, c in ipairs(COMMANDS) do if c.key == key then return c end end end
function OV.at(s)
    local e = OV.db()[s]
    return (type(e) == "table" and OV.byKey(e.k)) and e or nil
end
-- m43 FIGHT SPELLS AS THE OVERLAY (the user 2026-10-09: "I should be able to change the combat spells while holding any trigger
-- modification"): a button's fight spell is this character's entry fightBy[name-realm][slot] = { id, n, i, page, set, pos }; nothing of
-- the player's changes (no "DS Combat" macro, no bar write). In fights the router (which carries every key from the fight's start) runs
-- "/cast <spell>" from its header ("wc-ft-<slot>") for that slot; out of combat the button is the player's own. Combat controls off = none.
function OV.ftdb()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.fightBy) ~= "table" then db.fightBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.fightBy[k]) ~= "table" then db.fightBy[k] = {} end
    return db.fightBy[k]
end
function OV.ftAt(s)
    local e = OV.ftdb()[s]
    return (type(e) == "table" and type(e.n) == "string") and e or nil
end
-- m132 THE FIGHT-ONLY LAYER (the user, 2026-11-11: "Build a fight-only layer"): what the In combat tab sets applies ONLY in fights; the
-- button's WoW Defaults assignment stays exactly as it is out of combat. A button's fight-layer entry is its fightBy[slot] entry (one per
-- slot, so a fight spell and a fight command never share a button: the newer one replaces the older), per character as the fight
-- spells always were. Besides a spell (no `t`) it may be a whole-button thing, `t` = "command" (key), "bind" (key: the game binding),
-- "item" (id) or "mount" (id, `sp` its summon spell's name). A spell / command / item / mount is the router's per-slot fight text
-- ("wc-ft-<slot>", pre-armed out of combat, flipped per press by the [combat] attribute driver, exactly as the fight spells); a binding
-- is the header's chord flip (OV.fbPlan: armed out of combat, flipped from secure code by OV.fbSnip, m133).
OV.FT_WHOLE = { command = true, bind = true, item = true, mount = true, macro = true }     -- m163: a player's macro, by name
function OV.ftKind(e) return (type(e) == "table" and OV.FT_WHOLE[e.t]) and e.t or "spell" end
-- the router's fight text for an entry (nil = none: a binding, or a command this client no longer has)
function OV.ftBody(e, saOn)
    local t = OV.ftKind(e)
    if t == "spell" then
        if type(e.n) ~= "string" or not WC.isPlain(e.n) then return nil end
        -- m249: the start-attack lines under the spell's stance condition (OV.saLines)
        return ((saOn and not OV.isPet(e) and harmful(e.id or e.n)) and OV.saLines(e.id or e.n) or "") .. "/cast " .. (OV.castName(e) or e.n)   -- m143: the exact rank; m163: a pet's never
    elseif t == "command" then
        local c = OV.byKey(e.key)
        return c and c.body or nil
    elseif t == "item" then
        return type(e.id) == "number" and ("/use item:" .. e.id) or nil
    elseif t == "mount" then
        return (type(e.sp) == "string" and WC.isPlain(e.sp)) and ("/cast " .. e.sp) or nil
    elseif t == "macro" then
        -- m163: the player's macro's own text, read live by its name (an edit re-arms out of combat); gone = nothing
        return OV.macBody(e.n)
    end
    return nil
end
-- m163: a macro's text by name (plain, not empty), or nil (no such macro, or not readable)
-- m177: the player's own saved macros for the Controller room's chooser (PadTabCtl p57): { n, i } by name, General first, then this
-- character's; a macro with no text, or one of ours (the combat / attack macros, m146's "DSF ..."), is left out. READ ONLY
function OV.macList()
    local out = {}
    local m = macroCounts()
    local g = (m.general and m.general.max) or 120
    local function add(i)
        local ok, n, icon, body = CALL(function() return GetMacroInfo(i) end)
        if not (ok and type(n) == "string" and WC.isPlain(n) and n ~= "") then return end
        if not (type(body) == "string" and WC.isPlain(body) and body:find("%S")) then return end
        if isCombatName(n) or isAttackName(n) or (OV.srx and OV.srx.name(n)) then return end
        local lk = OV.macLook and OV.macLook(n)
        local ic = (type(lk) == "table" and type(lk.i) == "number" and lk.i) or (type(icon) == "number" and WC.isPlain(icon) and icon) or OV.QMARK
        out[#out + 1] = { n = n, i = ic }
    end
    for i = 1, (m.general and m.general.n) or 0 do add(i) end
    for i = g + 1, g + ((m.char and m.char.n) or 0) do add(i) end
    return out
end
function OV.macBody(name)
    local mi = type(name) == "string" and macroIndex(name)
    if not mi then return nil end
    local ok, _, _, body = CALL(function() return GetMacroInfo(mi) end)
    if ok and type(body) == "string" and WC.isPlain(body) and body:find("%S") then return body end
    return nil
end
-- m163: a macro's entry for the fight layer / a stick (t = "macro", its name and icon), or nil + why
function OV.macEntry(name)
    local mi = type(name) == "string" and WC.isPlain(name) and macroIndex(name)
    if not mi then return nil, "missing" end
    local ok, _, icon = CALL(function() return GetMacroInfo(mi) end)
    return { t = "macro", n = name, i = (ok and type(icon) == "number" and WC.isPlain(icon)) and icon or 134400 }
end
-- m165 A MACRO'S LOOK ON OUR BUTTONS (the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when
-- using it"): what the game's own button shows for a macro - its own icon, or, with the question mark (a "#showtooltip" macro's), the
-- icon of what it would cast NOW - and WHAT it would cast: GetMacroSpell (the spell's id; the game's own action button asks it,
-- actionbuttonoverrides.lua) else GetMacroItem (the item's id). { i = the icon to draw, ms = the spell id, mt = the item id }, or nil (no
-- such macro). READ ONLY; a read that is not plain (a secret, a refusal) keeps that macro's last plain look (OV.mlook), never a guess.
OV.mlook = {}
OV.QMARK = 134400
function OV.macLook(name)
    local mi = type(name) == "string" and WC.isPlain(name) and macroIndex(name)
    if not mi then if type(name) == "string" then OV.mlook[name] = nil end return nil end
    local okI, _, icon = CALL(function() return GetMacroInfo(mi) end)
    icon = (okI and type(icon) == "number" and WC.isPlain(icon) and icon > 0) and icon or nil
    local v = S(function() return GetMacroSpell(mi) end)
    if v == WC.SECRET or v == WC.THREW then return OV.mlook[name] or { i = icon or OV.QMARK } end
    local sid, item = nil, nil
    if type(v) == "number" and v > 0 then sid = v
    elseif type(v) == "string" and v ~= WC.ABSENT and v ~= "" then                 -- an older client's answer: the spell's name
        local okS, info = CALL(function() return C_Spell.GetSpellInfo(v) end)
        sid = okS and type(info) == "table" and TN(function() return info.spellID end) or nil
    end
    if not sid then
        local okM, iname, ilink = CALL(function() return GetMacroItem(mi) end)
        if okM and type(ilink) == "string" and WC.isPlain(ilink) then item = tonumber(ilink:match("item:(%d+)")) end
        if okM and not item and type(iname) == "string" and WC.isPlain(iname) and iname ~= "" then
            item = TN(function() return (C_Item.GetItemInfoInstant(iname)) end)
        end
        if item and item <= 0 then item = nil end
    end
    local pic = icon
    if not pic or pic == OV.QMARK then
        pic = (sid and TN(function() return C_Spell.GetSpellTexture(sid) end))
            or (item and TN(function() return C_Item.GetItemIconByID(item) end)) or icon or OV.QMARK
    end
    local lk = { i = pic, ms = sid, mt = item }
    OV.mlook[name] = lk
    return lk
end
-- m165: what the fight faces' cooldowns read for a macro: the spell it would cast now, as a fight spell's entry (its name keys the
-- learned lengths, its id the game's cooldown flags), or nil (an item's macro: the itemcd road; nothing cast)
function OV.macSpell(name)
    local lk = OV.macLook(name)
    local n = lk and lk.ms and TS(function() return C_Spell.GetSpellName(lk.ms) end)
    if n then return { n = n, id = lk.ms, i = lk.i, mac = name } end
end
-- what the documents carry for an entry (`c` of a combat view): a spell by its id; a whole-button thing by `t` and its key (a mount /
-- an item "m:<id>" / "i:<id>", the chooser's own row keys) - no id, so nothing reads it as a spell's. m165: a macro's live look (its
-- picture, `ms` / `mt` what it casts now: the app's cooldown and state for it; never `id`)
function OV.ftRef(e)
    local t = OV.ftKind(e)
    if t == "spell" then return { n = e.n, id = e.id, i = e.i } end
    local key = e.key
    if t == "item" then key = "i:" .. tostring(e.id) elseif t == "mount" then key = "m:" .. tostring(e.id)
    elseif t == "macro" then key = "mc:" .. tostring(e.n) end                       -- m163
    if t == "macro" then
        local lk = OV.macLook(e.n)
        return { n = e.n, i = (lk and lk.i) or e.i, t = t, key = key, ms = lk and lk.ms or nil, mt = lk and lk.mt or nil }
    end
    return { n = e.n, i = e.i, t = t, key = key }
end
-- m133 THE CHORD FLIP, ONE SECURE BODY (review of m132, 2026-11-11; the user's ruling the same day: "Build a fight-only layer" - the WoW
-- Defaults assignment stays as it is wherever the fight layer has nothing): each chord of OV.fbPlan (armed on the header out of combat)
-- is decided from what the ROUTER would do with the press right now: in a fight, not given back by B, the live slot under the chord
-- (the router's own bar ref, its GetID: every page) holding a fight-layer binding ("wc-fbs-<slot>") = that binding; a fight text
-- ("wc-ft-<slot>", a form's own) = the router's button; nothing there = the chord's out-of-combat binding (else the router, as the
-- fight's carry); given back = the out-of-combat binding; Party mode on (any time, also switched on mid-fight) = the router's button
-- (its pad reads the router: the m77 rule); out of a fight = the out-of-combat side. Applied only when it changes ("wc-fb-cur-<i>").
-- Run from the header's [combat] snippet, at the fight's start (SecureHandlerExecute, before the lockdown), on every router press's
-- key-down (B's give-back, an attack's re-arm, the page under the next press), the give-back / re-arm buttons and Party mode's flips.
-- The bindings are always the HEADER's own override bindings (`h`: the header, through each caller's "wc-hdr" ref). `fbf` = 1 / 0
-- forces the fight / no fight (the header's own [combat] state, the fight's start); nil reads the router's "wc-state". Restricted
-- code: no f-u-n-c-t-i-o-n word (the game refuses it), its own `do` block (no clash with the caller's locals)
function OV.fbSnip(fbf)
    return "\n    do\n    local fbf = " .. fbf .. "\n" .. [=[
    local h = self:GetFrameRef("wc-hdr") or self
    local fm = h:GetAttribute("wc-form") or 0
    for i = 1, (h:GetAttribute("wc-fb-n") or 0) do
        local key, pc = h:GetAttribute("wc-fb-k-" .. i), h:GetAttribute("wc-fb-pc-" .. i)
        local r = h:GetFrameRef("wc-fb-r-" .. i)
        local act, btn = h:GetAttribute("wc-fb-ob-" .. i), h:GetAttribute("wc-fb-oc-" .. i)
        local fight = fbf == 1
        if fbf == nil then fight = (r and r:GetAttribute("wc-state") == "fight") and true or false end
        if key and r and r:GetAttribute("wc-party") then
            act, btn = nil, pc
        elseif key and fight then
            if r and (fbf == 1 or not r:GetAttribute("wc-given")) then
                local an = h:GetAttribute("wc-fb-a-" .. i) or "top"
                local at = 1
                local bn = r:GetAttribute("wc-n-" .. an) or 0
                while bn > 1 do
                    local bar = r:GetFrameRef("wc-bar-" .. an .. "-" .. bn)
                    if bar and bar:IsShown() then at = bn; bn = 0 else bn = bn - 1 end
                end
                local nb = r:GetFrameRef("wc-btn-" .. an .. "-" .. at)
                local id = nb and nb:GetID()
                local fb = id and h:GetAttribute("wc-fbs-" .. id)
                local ft = id and h:GetAttribute("wc-ft-" .. id)
                local fp = h:GetAttribute("wc-fb-p-" .. i)
                if an == "top" and fm ~= 0 and fp then
                    ft = h:GetAttribute("wc-ff-" .. fm .. "-" .. fp) or ft or h:GetAttribute("wc-ffc-" .. fp)
                elseif fm ~= 0 and fp then
                    -- m204: a trigger set's chord: the form's own entry for that set's place
                    local sk = (an == "left" and 2) or (an == "right" and 3) or 4
                    ft = h:GetAttribute("wc-ff-" .. fm .. "-" .. (sk * 10 + fp)) or ft
                end
                if fb then act, btn = fb, nil
                elseif ft or not act then act, btn = nil, pc end
            elseif not act then
                btn = pc
            end
        end
        if key then
            local want = (act and ("b:" .. act)) or (btn and ("c:" .. btn)) or "-"
            if h:GetAttribute("wc-fb-cur-" .. i) ~= want then
                h:SetAttribute("wc-fb-cur-" .. i, want)
                if act then h:SetBinding(true, key, act)
                elseif btn then h:SetBindingClick(true, key, btn, "LeftButton")
                else h:ClearBinding(key) end
            end
        end
    end
    end
]=]
end
-- m55 IN-COMBAT SETS PER FORM (f-combat-forms; the user 2026-10-15: "we need to figure out a way to have dynamic in combat bars that support
-- changing forms", then the pick "1: A set per form"): a druid's Bear / Cat / ..., a warrior's stances, a rogue's Stealth each get their OWN
-- In-combat spells for the BARE set (the one the game swaps per form: the triggers' sets stay the caster's), this character's entry
-- formFightBy[name-realm][form spell id][pos] = { id, n, i } (pos 1-4 the D-pad, 5 / 6 / 8 the faces; B never). A form without its own
-- spell on a position uses the caster's (the D-pad's slot fight spell, the faces' own). Kept by spell id, so learning a new form (which
-- renumbers the forms) never moves a set; the router reads the form NOW from a state driver ([form:N], in fights too).
function OV.forms()
    local out = {}
    local ok, n = pcall(GetNumShapeshiftForms)
    n = (ok and type(n) == "number") and n or 0
    for x = 1, math.min(n, 10) do
        local okf, icon, active, _, sid = pcall(GetShapeshiftFormInfo, x)
        if okf and type(sid) == "number" and sid > 0 then
            local nm = TS(function() return C_Spell.GetSpellName(sid) end)
            -- m56 (the user on test20: "when transformed into a bear, the bear icon changes to the untransform button so its not totally
            -- clear that its the bear options"): the form's OWN picture, its spell's original icon (GetShapeshiftFormInfo gives the
            -- cancel-form icon while the form is on); the shapeshift icon only when the spell has none
            local okt, cur, orig = pcall(C_Spell.GetSpellTexture, sid)
            local fixedIcon = (okt and type(orig) == "number" and orig > 0 and orig) or (not active and type(icon) == "number" and icon)
                or (okt and type(cur) == "number" and cur > 0 and cur) or nil
            icon = fixedIcon or icon
            out[#out + 1] = { x = x, id = sid, n = nm, i = type(icon) == "number" and icon or nil, on = (active == true) or nil,
                              bar = type(OV.fsdb()[sid]) == "number" or nil }      -- m57: its own bar's slots are known
        end
    end
    return out
end
-- m249 THE START-ATTACK LINES ONLY IN A STANCE WHERE THE SPELL WORKS (a player's report on 1.0.61, a warrior: "hitting charge while in def
-- stance (spell not available) does nothing but still switches to combat action bar"; the user's pick 2026-12-19 "727 Charge stance
-- fix"). "Start the attack when a spell is cast" (m52, wc-sa-<slot>; the fight texts' own lines, OV.ftBody / wc-fight-macro) runs
-- /startattack and the re-arm click before the cast, by design even when the cast fails (mana, range, cooldown) - so Charge refused in
-- Defensive Stance still started the auto-attack, and the attack's start switched the bar to its In combat set. Now a spell that needs a
-- stance or form gets its start-attack lines under that stance's condition ([stance:N] - the game's own macro conditional, the shapeshift
-- bar's index), so in a stance where the game refuses the spell nothing at all happens. What a spell needs is read OUT OF COMBAT while the
-- texts are built (the attributes are set out of combat only, as before): first the spell's own tooltip (C_TooltipInfo.GetSpellByID, the
-- one the game shows; its "Requires <stance>" line, the game's own SPELL_REQUIRED_FORM words, matched against the character's forms'
-- names: any client language), else a small table of the classic warrior's stance-locked spells (every rank), used only when the
-- character's forms are those classic stances. Nothing known = the lines as before; the stance needed not one the character has = no
-- start-attack lines at all (the spell cannot be cast). READ ONLY: no CVar, binding or macro is written
OV.ST_BATTLE, OV.ST_DEF, OV.ST_BERS = 2457, 71, 2458
OV.ST_REQ = {}
for _, row in ipairs({
    { { 100, 6178, 11578 }, { 2457 } },                                         -- Charge
    { { 20252, 20616, 20617 }, { 2458 } },                                      -- Intercept
    { { 7384, 7887, 11584, 11585 }, { 2457 } },                                 -- Overpower
    { { 6572, 6574, 7379, 11600, 11601, 25288 }, { 71 } },                      -- Revenge
    { { 72, 1671, 1672 }, { 2457, 71 } },                                       -- Shield Bash
    { { 6552, 6554 }, { 2458 } },                                               -- Pummel
    { { 6343, 8198, 8204, 8205, 11580, 11581 }, { 2457 } },                     -- Thunder Clap
    { { 694, 7400, 7402, 20559, 20560 }, { 2457 } },                            -- Mocking Blow
    { { 1715, 7372, 7373 }, { 2457, 2458 } },                                   -- Hamstring
    { { 2565 }, { 71 } },                                                       -- Shield Block
    { { 676 }, { 71 } },                                                        -- Disarm
    { { 355 }, { 71 } },                                                        -- Taunt
    { { 772, 6546, 6547, 6548, 11572, 11573, 11574 }, { 2457, 71 } },           -- Rend
    { { 5308, 20658, 20660, 20661, 20662 }, { 2457, 2458 } },                   -- Execute
    { { 18499 }, { 2458 } },                                                    -- Berserker Rage
    { { 1680 }, { 2458 } },                                                     -- Whirlwind
}) do for _, id in ipairs(row[1]) do OV.ST_REQ[id] = row[2] end end
OV.stTip = {}                                                                   -- spell id -> the tooltip's "Requires" text, or false (none)
-- the spell's id from an id or a name (the fight texts name a spell by its name when no id was kept)
function OV.stId(spell)
    if type(spell) == "number" then return spell end
    if type(spell) ~= "string" then return nil end
    local id = TN(function() local i = C_Spell.GetSpellInfo(spell); return i and i.spellID end)
    if not id then id = TN(function() return select(7, GetSpellInfo(spell)) end) end
    return id
end
-- the tooltip's "Requires ..." text (what follows the game's SPELL_REQUIRED_FORM words), false when the tooltip has none, nil when it
-- could not be read (in a fight, no such API): read once per spell, out of combat
function OV.stTipReq(id)
    local v = OV.stTip[id]
    if v ~= nil then return v end
    if inCombat() then return nil end
    local fmt = rawget(_G, "SPELL_REQUIRED_FORM")
    local tt = rawget(_G, "C_TooltipInfo")
    if type(fmt) ~= "string" or not fmt:find("%s", 1, true) or type(tt) ~= "table" or type(tt.GetSpellByID) ~= "function" then return nil end
    local a, b = fmt:find("%s", 1, true)
    local function esc(x) return (x:gsub("([%%%^%$%(%)%.%[%]%*%+%-%?])", "%%%1")) end
    local pat = "^" .. esc(fmt:sub(1, a - 1)) .. "(.+)" .. esc(fmt:sub(b + 1)) .. "$"
    local ok, data = pcall(tt.GetSpellByID, id)
    local lines = ok and type(data) == "table" and S(function() return data.lines end) or nil
    if type(lines) ~= "table" then return nil end
    -- the review: EVERY "Requires" line is kept, not the first - the same words also say a weapon or a shield ("Requires Melee
    -- Weapon", "Requires Shields"), and such a line can come before the stance's
    local found = {}
    for n = 1, 16 do
        local line = S(function() return lines[n] end)
        if type(line) ~= "table" then break end
        for _, side in ipairs({ "leftText", "rightText" }) do
            local s = TS(function() return line[side] end)
            if s then
                s = s:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
                local req = s:match(pat)
                if req then found[#found + 1] = req end
            end
        end
    end
    OV.stTip[id] = #found > 0 and table.concat(found, "\n") or false
    return OV.stTip[id]
end
-- the start-attack condition for [spell]: "" = none (the lines as before), "stance:1/2" = only in those stances, false = no lines at
-- all (it needs a stance the character does not have)
function OV.saCond(spell, forms)
    forms = forms or OV.forms()
    if #forms == 0 then return "" end
    local id = OV.stId(spell)
    if not id then return "" end
    local xs = {}
    local req = OV.stTipReq(id)
    if type(req) == "string" then
        for _, fo in ipairs(forms) do
            if type(fo.n) == "string" and fo.n ~= "" and req:find(fo.n, 1, true) then xs[#xs + 1] = fo.x end
        end
    end
    if #xs == 0 then
        local need = OV.ST_REQ[id]
        if not need then return "" end
        local classic, byId = false, {}
        for _, fo in ipairs(forms) do
            byId[fo.id] = fo.x
            if fo.id == OV.ST_BATTLE or fo.id == OV.ST_DEF or fo.id == OV.ST_BERS then classic = true end
        end
        if not classic then return "" end                               -- another game's warrior (other stance spells): as before
        for _, sid in ipairs(need) do if byId[sid] then xs[#xs + 1] = byId[sid] end end
        if #xs == 0 then return false end
    end
    table.sort(xs)
    local t = {}
    for i, x in ipairs(xs) do t[i] = tostring(x) end
    return "stance:" .. table.concat(t, "/")
end
-- the start-attack lines for [spell] (an id or a name), under its stance condition; "" = none. [forms]: OV.forms() when the caller
-- already read them (one read for a whole build)
function OV.saLines(spell, forms)
    -- the review: the fight texts (OV.ftBody, one call per entry, at a fight's start too) read the forms once a frame, not once a text
    if not forms then
        local t = GetTime()
        if OV.saFormsAt ~= t or type(OV.saForms) ~= "table" then OV.saForms, OV.saFormsAt = OV.forms(), t end
        forms = OV.saForms
    end
    local ok, c = pcall(OV.saCond, spell, forms)
    if not ok or c == nil then c = "" end
    if c == false then return "" end
    return attackLines(c)
end
-- m57 THE FORMS' OWN BARS OUT OF COMBAT (the user's pick A on test20: "The form options need to also apply to the not in combat bars", the
-- game's own form bars): in a form the game lays its STANCE BAR (eight storage slots of the form's own) over ONE of the sets - the one its
-- Controller setting GamepadStanceBarOverride names (page 1 Left / Right / Bottom, pages 2-3 Top / Left / Right / Bottom; "None" = no form
-- bar on the controller). The game names only the ACTIVE form's first slot (C_GamepadUI ...ForActiveStance), so each form's is learned in
-- that form and kept for this character (formSlotsBy[name-realm][form spell id] = first slot). With a form chosen in the room (OV.fe) that
-- set's places ARE the form's own slots (storage()): read, put, cleared the game's own way; an empty one stays empty (the game's rule)
function OV.fsdb()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.formSlotsBy) ~= "table" then db.formSlotsBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.formSlotsBy[k]) ~= "table" then db.formSlotsBy[k] = {} end
    return db.formSlotsBy[k]
end
-- where the form bar lies: { pg, b } (the Cast replica's sets: 1 none, 2 LT, 3 RT, 4 LT + RT), nil = "None"
function OV.stanceAt()
    local v = tonumber(TS(function() return C_CVar.GetCVar("GamepadStanceBarOverride") end) or "")
    if not v or v <= 1 or v > 12 then return nil end
    if v <= 4 then return { pg = 1, b = v } end                       -- 2-4: page 1 Left / Right / Bottom = LT / RT / LT + RT
    return { pg = math.floor((v - 5) / 4) + 2, b = (v - 5) % 4 + 1 }   -- 5-12: pages 2-3, Top / Left / Right / Bottom
end
-- m142 (review, issue #179): the form the player is in now (its spell id) and its bar's first slot, ONLY while the game shows that bar:
-- the game lays the stance bar over a set only while it has a bonus bar (stancebar.lua UpdateStanceBarState); Ghost Wolf, Travel /
-- Aquatic Form, a Paladin's aura are forms without one, so their set stays the plain one. nil = no form, or a form with no bar shown
function OV.barForm()
    local idx = TN(function() return GetShapeshiftForm() end)
    if not idx or idx <= 0 then return nil end
    local okf, _, _, _, sid = pcall(GetShapeshiftFormInfo, idx)
    if not (okf and type(sid) == "number" and sid > 0) then return nil end
    local hb = (type(C_ActionBar) == "table" and C_ActionBar.HasBonusActionBar) or _G.HasBonusActionBar
    if type(hb) == "function" and TB(function() return hb() end) == false then return nil end
    local first = TN(function() return C_GamepadUI.GetFirstGamepadActionBarStorageSlotIndexForActiveStance() end)
    if not (first and first > 0) then return nil end
    return sid, first
end
-- in a form now: its bar's first slot, kept (m142: only a bar the game shows)
function OV.formLearn()
    local sid, first = OV.barForm()
    if sid and OV.fsdb()[sid] ~= first then
        OV.fsdb()[sid] = first
        soon()
    end
end
-- the chosen form's slot for (page, set, pos): a number, false (that form's bar not learned yet), nil (not the form bar's set)
function OV.feSlot(page, set, pos)
    local st = OV.stanceAt()
    if not st or st.pg ~= page or st.b ~= set or not OV.fe then return nil end
    local first = OV.fsdb()[OV.fe]
    if type(first) ~= "number" then first = OV.activeFirst(OV.fe) end      -- m142: the active form's, from the game, when not kept
    if type(first) ~= "number" then return false end
    return first + pos - 1
end
-- m142: the game's first stance-bar slot when `form` (a spell id) is the form the player is in now; nil otherwise
function OV.activeFirst(form)
    local sid, first = OV.barForm()
    if sid and sid == form then return first end
    return nil
end
function OV.ffdb()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.formFightBy) ~= "table" then db.formFightBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.formFightBy[k]) ~= "table" then db.formFightBy[k] = {} end
    return db.formFightBy[k]
end
-- m204: a form's place key in its store: the bare set's position (1-8), a trigger set's set * 10 + position (ZL 21-28, ZR 31-38,
-- ZL + ZR 41-48); nil = no such place (B on the bare set is the game's Back; the sticks are no fight layer)
function OV.ffKey(set, pos)
    set = set or 1
    if type(set) ~= "number" or type(pos) ~= "number" or set < 1 or set > 4 or pos < 1 or pos > 8 or set % 1 ~= 0 or pos % 1 ~= 0 then return nil end
    if set == 1 then return pos ~= 7 and pos or nil end
    return set * 10 + pos
end
-- m204: a store key's set and position (the documents' `b` / `p`)
function OV.ffPos(k)
    if type(k) ~= "number" then return nil end
    if k <= 8 then return 1, k end
    return math.floor(k / 10), k % 10
end
function OV.ffAt(form, pos)
    local t = OV.ffdb()[form]
    local e = type(t) == "table" and t[pos]
    return (type(e) == "table" and type(e.n) == "string") and e or nil
end
-- a form this character has (by spell id), or nil
function OV.formOf(id)
    for _, f in ipairs(OV.forms()) do if f.id == id then return f end end
end

-- what a button shows: a binding, else its command or its bar slot; with a fight spell it reads as a combat button ("ov": the overlay's),
-- its Otherwise being whatever the button holds
function OV.view(set, pos, s)
    local b = bindSlot and bindSlot(set, pos, s)
    local e = s and OV.ftAt(s)
    if b and not e then return b end
    -- m132: a fight-layer entry over a WoW Defaults binding reads as a combat button too (its Otherwise = the binding)
    local base = b or (s and cmdSlot and cmdSlot(s)) or (s and readSlot(s)) or { kind = "none" }
    if not e then return base end
    local c = OV.ftRef(e)                                                          -- m132: a spell, or the layer's whole-button thing
    if base.kind == "combat" then base.c = c; base.ov = true; return base end      -- an old "DS Combat" slot: the overlay's spell wins
    local o = nil
    if base.kind == "spell" then o = { n = base.n, id = base.id, i = base.i }
    elseif base.kind == "item" then o = { n = base.n, id = base.id, i = base.i, item = true }
    elseif base.kind ~= "none" then o = { n = base.n or base.key, i = base.i, sid = base.sid } end             -- m210: a radial's pick
    -- m188 SHOW WHAT'S ON TOP (the user's picks 2026-11-23: "Show what's on top"; "In combat wins" - the order stays): `um` = the slot
    -- holds the player's OWN macro under this entry (the router casts the In combat entry there in fights, the macro otherwise)
    return { kind = "combat", s = s, c = c, o = o, ov = true, base = base.kind, key = base.key, sa = base.sa,
             um = (base.kind == "macro" or base.um) and true or nil }
end
-- m210 / m213: spell radial n's buttons (Radial q10: its chosen icon, with its spell when one of the radial's spells wears it; else its
-- first spell) -> spell id or nil (the icon alone), icon or nil (nothing: the command's own) (an OV field: no new main-chunk local)
function OV.srShown(n)
    local sr = WC.spellRadial
    if type(n) ~= "number" or type(sr) ~= "table" or type(sr.shown) ~= "function" then return nil end
    local ok, id, i = pcall(sr.shown, n)
    if not ok then return nil end
    return type(id) == "number" and id or nil, type(i) == "number" and i > 0 and i or nil
end
cmdSlot = function(s)
    local e = OV.at(s)
    if not e then return nil end
    local c = OV.byKey(e.k)
    -- m188: `um` = one of our commands sits over the player's own macro on this slot (the router runs the command, in and out of fights)
    local under = readSlot(s)
    local sid, si = OV.srShown(c.sr)                                    -- m210: a spell radial's command wears its shown spell
    return { kind = "command", key = c.key, n = commandName(c), i = si or c.icon, b = c.body, s = s, ov = true, sid = sid,
             um = (under and under.kind == "macro") and true or nil }
end
-- the positions whose bare key the router owns for the overlay (any page / set): pos -> true
-- the player's own spell / item / mount put on a slot takes the overlay command off it (it is what the button does now)
function OV.off(s)
    if OV.db()[s] == nil then return end
    OV.db()[s] = nil
    if routerMacrosSoon then pcall(routerMacrosSoon) end
    OV.rebind = true
end
-- m190 HOLD TO CAST (the user, 2026-11-24: "give another option in the controller menu to "hold to cast" on a button so that we can have
-- 2 spells per button ... We need to find an intuitive way to show two cooldowns on one button"; the picks: "A: corner badge", the
-- per-tab holds, never on B). m194 HOLD TO CAST IN THE GAME (the user on test 1529, 2026-11-24: "When I use ours it feels baggy because
-- of how its delayed for the normal spell buttons"; the pick "Yes, rebuild it that way": real-time taps on release, no app delay, no
-- Guide check; the hold spell fires when you let go after the hold time). The app no longer touches the pad: every press reaches the
-- game as it is made. THE ROUTER's snippet (PRE) works a press out as always and then, for a place whose hold text is armed on the
-- tab the press takes its source from (the header's "wc-ht-<slot>" / "wc-htc-<slot>", the base X / Y / A's "wc-hf-<pos>" /
-- "wc-hfc-<pos>"), KEEPS it: what the press worked out is put aside on the button ("wc-hs-*"), nothing acts on the key-down. The HOLD
-- CLOCK (OV.hold.CLOCK, a secure state-driver frame: the game looks at its drivers every 0.2 s, in fights too) counts its looks while
-- a press is kept ("wc-hk-t"); at the key-up the click acts ON THAT RELEASE ("useOnKeyDown" off for it): OV.hold.ticks() looks or more
-- = the hold text, fewer = the press it put aside (the tap). Nothing runs while no press is kept. Armed out of combat (routerMacros)
-- and carried into fights as the fight spells are; a position with a hold spell is the router's out of combat too (OV.positions).
-- Stored per character in OUR saved data only: holdBy[name-realm][tab][key] = { id, n, i, page, set, pos } (a spell; or t = "item" /
-- "mount" / "macro" / "command" as the fight layer's whole-button things - never a binding), key = the slot, or "f<pos>" for a base
-- face. Set / cleared out of combat only. No macro, no binding, no CVar is written.
OV.hold = { LAYN = { "bare", "lt", "rt", "ltrt" }, CLOCK = "WowCompanionHoldClock", TICKS = { 2, 3, 4 },
            cdNow = {}, sent = nil, sentAt = 0, loading = false }
-- [create] = a put is about to write (only then is the character's table made: a read leaves no empty store behind)
-- m190 PER TAB (the user on test 1528: "Wait the hold buttons are showing on my out of combat bar? It should be seperate"): a hold
-- spell belongs to a TAB as the press does - holdBy[name-realm] = { normal = { [key] = entry }, combat = { ... } }: Out of combat's
-- holds fire when the press is Out of combat's (the slot's own), In combat's when the press is the fight layer's (the router's fight
-- switch, Combat controls on: exactly where "slotfight" / a face's fight action take the press). Party mode's presses are its pad's:
-- no hold there (its tab has none). The flat store of test 1528 (one hold per button, every tab) is moved onto In combat at its read
OV.hold.TABS = { "normal", "combat" }
function OV.hold.root(create)
    local k = whoKey()
    if not k then return nil end
    local db = _G.WowCompanionSpellsDB
    local t = type(db) == "table" and type(db.holdBy) == "table" and db.holdBy[k] or nil
    if type(t) == "table" then
        if t.normal == nil and t.combat == nil and next(t) ~= nil then          -- test 1528's flat store: onto the In combat tab
            local flat = {}
            for key, e in pairs(t) do flat[key] = e; t[key] = nil end
            t.combat = flat
        end
        return t
    end
    if not create then return nil end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    db = _G.WowCompanionSpellsDB
    if type(db.holdBy) ~= "table" then db.holdBy = {} end
    db.holdBy[k] = {}
    return db.holdBy[k]
end
-- [create] = a put is about to write (only then is the character's table made: a read leaves no empty store behind); [tab] "normal"
-- (Out of combat, the default) / "combat" (In combat)
function OV.hold.db(create, tab)
    tab = tab == "combat" and "combat" or "normal"
    local r = OV.hold.root(create)
    if not r then return {} end
    if type(r[tab]) ~= "table" then
        if not create then return {} end
        r[tab] = {}
    end
    return r[tab]
end
-- m194: hold to cast is simply available (no probe, no marker)
function OV.hold.usable() return true end
-- m194 THE HOLD TIME (the app's Settings > Controller > Hold time, sent by Book b82's page-3 codes 29 / 30 / 31): the clock's looks a kept
-- press needs for its hold - Short 2, Normal 3 (the default), Long 4. The game looks every 0.2 s, so with the press made between two
-- looks: Short = a hold from 0.2 - 0.4 s held, Normal 0.4 - 0.6 s, Long 0.6 - 0.8 s (always a tap below the low end, always the hold at
-- the high end). Account-wide (the app's setting is), our own saved data only (WowCompanionSpellsDB.holdN; none = Normal)
function OV.hold.ticks()
    local db = _G.WowCompanionSpellsDB
    local n = type(db) == "table" and tonumber(db.holdN) or nil
    return (n == 2 or n == 3 or n == 4) and n or 3
end
-- m194 THE HOLD CLOCK'S SNIPPET: its driver always says "idle"; a kept press puts its state on "tick", so the game's next look is a
-- change and runs this - one count on every kept press, and "tick" again while one of them is still short of the hold time (then the
-- next look runs it again). With no press kept, or every kept one past the hold time, the state stays "idle" and nothing runs
OV.hold.TICK = [=[
    if newstate ~= "idle" then return end
    self:SetAttribute("wc-hl", (self:GetAttribute("wc-hl") or 0) + 1)
    local need = self:GetAttribute("wc-hn") or 3
    local again = false
    for p = 1, 8 do
        local rb = self:GetFrameRef("wc-hb-" .. p)
        if rb and rb:GetAttribute("wc-hk") and not rb:GetAttribute("wc-hk-d") then        -- m226: a double tap's keep has no looks
            local n = (rb:GetAttribute("wc-hk-t") or 0) + 1
            rb:SetAttribute("wc-hk-t", n)
            if n < (rb:GetAttribute("wc-hk-n") or need) then again = true end                -- m226: its own hold time
        end
        -- m234: a double tap's window, open since its first press's release: one look counted, shut at the place's own looks
        -- m237 (test 1641: "The touble tap for the skill isnt working" - the second tap reached the game 0.25 s after the release, the
        -- window shut at 0.2: the release's own "tick" counts a look at once): shut one look LATER (300 ms = 0.4 - 0.6 s in the game)
        if rb and rb:GetAttribute("wc-dt-o") then
            local n = (rb:GetAttribute("wc-dt-t") or 0) + 1
            if n > (rb:GetAttribute("wc-dt-w") or 2) then
                rb:SetAttribute("wc-dt-o", nil)
                rb:SetAttribute("wc-dt-t", nil)
            else
                rb:SetAttribute("wc-dt-t", n)
                again = true
            end
        end
    end
    if again then self:SetAttribute("state-wchold", "tick") end
]=]
-- the clock's hold time (out of combat; a fight: at its end)
function OV.hold.clockArm()
    if inCombat() then OV.hold.pend = true return false end
    OV.hold.pend = nil
    local ck = OV.hold.ck
    if ck and ck:GetAttribute("wc-hn") ~= OV.hold.ticks() then ck:SetAttribute("wc-hn", OV.hold.ticks()) end
    return true
end
-- m202 THE APP'S SESSION BUMP (Book b87's fourth-page codes 2-5, b88's 11-14 = 0-3 steps of 34 ms; the int/1533 review): the app's launcher lets a
-- kept press go that much later after a SHORT fire (its HoldRelease.bump), so F here holds it too (fireSecs: the ring fills when the
-- hold casts). In memory only, no saved variable, no binding, no attribute; display only (the ring, the Bind box's timing); the
-- padmap's hold.hb says it
function OV.hold.setBump(k)
    if k ~= 0 and k ~= 1 and k ~= 2 and k ~= 3 then return false end
    if (OV.hold.bump or 0) ~= k then OV.hold.bump = k; soon() end
    return true
end
-- [n] 2 / 3 / 4: kept at once; onto the clock out of combat (a fight: at its end, as every secure attribute of ours)
function OV.hold.setTicks(n)
    if n ~= 2 and n ~= 3 and n ~= 4 then return false end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    _G.WowCompanionSpellsDB.holdN = (n ~= 3) and n or nil
    pcall(OV.hold.clockArm)
    soon()
    return true
end
-- m226 BUTTON MODES (the user, 2026-12-06: "I want to set eat main button to trigger on tap or release like with the jump, I want an
-- option to change hold to cast to be double tap to cast and then a option to set the hold or double tap gap time"): a place's own three
-- settings live on its hold entry (per character, per tab, as the hold itself): fm "r" / "p" = its main action on the release / on the
-- press (none: as before - the game's Jump on the press, m225, every other kept press on its release); dt = the second action on a
-- DOUBLE TAP (none: on a hold); hn = the hold's own looks 2-6 (none: Settings' hold time); dw = the double tap's window in ms (none:
-- OV.hold.DW_DEF; the app's launcher times it: secure code has no clock). Set out of combat only (the router's numbers are secure
-- attributes, armed there); nothing written but our own saved data
OV.hold.HN_MIN, OV.hold.HN_MAX = 2, 6
OV.hold.DW = { 150, 200, 250, 300, 350, 400, 500, 600, 800, 1000 }
OV.hold.DW_DEF = 300
-- the router's number for entry [e]: main (0 as before, 1 on the release, 2 on the press) + 4 x double tap + 8 x the hold's looks (0 =
-- Settings'); 0 = nothing of its own (no attribute)
function OV.hold.modeCode(e)
    if type(e) ~= "table" then return 0 end
    local m = (e.fm == "r" and 1) or (e.fm == "p" and 2) or 0
    local d = e.dt and 1 or 0
    local t = (type(e.hn) == "number" and e.hn >= OV.hold.HN_MIN and e.hn <= OV.hold.HN_MAX) and e.hn or 0
    return m + 4 * d + 8 * t
end
-- the double tap's window of entry [e] (ms)
function OV.hold.dwOf(e)
    local w = type(e) == "table" and tonumber(e.dw) or nil
    for _, v in ipairs(OV.hold.DW) do if v == w then return w end end
    return OV.hold.DW_DEF
end
-- m234 THE DOUBLE TAP TIMED IN THE GAME (1637 "Double tap still isnt working": the launcher's code on a trigger's axis never reached the
-- game - every device read "L9:0/R10:0/c-"): the router's own window in the hold clock's 0.2 s looks, ceil(window / 200), 1-5 (300 ms =
-- 2 looks: shut 0.2 - 0.4 s after the release). The router's number carries it as 64 x the looks (only with a double tap)
OV.hold.LOOK_MS = 200
function OV.hold.dwLooks(e)
    local n = math.ceil(OV.hold.dwOf(e) / OV.hold.LOOK_MS)
    return (n < 1 and 1) or (n > 5 and 5) or n
end
function OV.hold.routerCode(e)
    local x = OV.hold.modeCode(e)
    if math.floor(x / 4) % 2 == 1 then x = x + 64 * OV.hold.dwLooks(e) end
    return x
end
-- the place's settings as the documents carry them (the padmap's h / hc, the holdmap's md): fm, dt, hn, dw (nil = as before)
function OV.hold.modeRef(e, r)
    if type(e) ~= "table" or type(r) ~= "table" then return r end
    r.fm = (e.fm == "r" or e.fm == "p") and e.fm or nil
    r.dt = e.dt and 1 or nil
    r.hn = (OV.hold.modeCode(e) >= 8) and e.hn or nil
    r.dw = (e.dw ~= nil) and OV.hold.dwOf(e) or nil
    return r
end
-- m242 B'S BACK ON A DOUBLE TAP (the user, 2026-12-14, on test 1667: "I want to be able to change the B buttons back from hold to double
-- tap as an option"; their picks: "Cast B's spell at once" and "Fights and Party mode"): the bound B's Back (m232) is a Hold (none
-- stored: as before) or a Double tap - then B's binding casts ON THE PRESS at once and a second B press inside the window (its own
-- dw, OV.hold.DW, 300 ms by default; timed in the hold clock's looks as m234's) goes Back, never casting the binding again. ONE choice per
-- character (WowCompanionSpellsDB.bBackBy[character] = { dt, dw }, our own saved data only), used by B in fights and in Party mode;
-- out of combat only (the router's "wc-bdt" = the window's looks, armed there with the other hold numbers)
OV.bdt = {}
function OV.bdt.get()
    local k = whoKey()
    local db = _G.WowCompanionSpellsDB
    local t = k and type(db) == "table" and type(db.bBackBy) == "table" and db.bBackBy[k] or nil
    return type(t) == "table" and t or nil
end
function OV.bdt.on() local e = OV.bdt.get(); return e ~= nil and e.dt == true end
function OV.bdt.dw() return OV.hold.dwOf(OV.bdt.get()) end
-- the router's number: the window's looks while B's Back is a double tap, else nil (a Hold, as before)
function OV.bdt.looks() if OV.bdt.on() then return OV.hold.dwLooks(OV.bdt.get()) end return nil end
-- the documents' `bd` (the padmap's, partycfg's): { dt = 1 while a double tap, dw its window when one was chosen }, nil = none
function OV.bdt.ref()
    local e = OV.bdt.get()
    if not e then return nil end
    local r = { dt = e.dt and 1 or nil, dw = (e.dw ~= nil) and OV.hold.dwOf(e) or nil }
    return next(r) and r or nil
end
-- the hold's looks of the press kept on router button [b] now (its own, else the clock's)
function OV.hold.needOf(b)
    local n = b and TN(function() return b:GetAttribute("wc-hk-n") end) or nil
    return n or OV.hold.need() or OV.hold.ticks()
end
-- the store's key for a place: its slot; the base set's X / Y / B / A by position ("f5" .. "f8")
function OV.hold.key(page, set, pos)
    if set == 1 and type(pos) == "number" and pos >= FIRST_RESERVED and pos <= 8 then return "f" .. pos end
    if type(page) ~= "number" or type(set) ~= "number" or type(pos) ~= "number" or pos < 1 or pos > POSITIONS then return nil end
    return storage(page, set, pos)
end
-- NEVER ON B (the user, 2026-11-24: "I want to remove the hold option on B it conflicts too hard and does weird shit"): position 7 takes
-- no hold on any tab or layer (B is the router's "back" button on every layer: its give-back / pet recall / pull close / room escape);
-- a saved one is ignored here and dropped by the sweep
function OV.hold.noB(k, e) return k == "f7" or (type(e) == "table" and e.pos == 7) end
function OV.hold.at(k, tab)
    local e = k ~= nil and OV.hold.db(false, tab)[k] or nil
    if OV.hold.noB(k, e) then return nil end
    return (type(e) == "table" and type(e.n) == "string" and OV.ftKind(e) ~= "bind") and e or nil
end
-- what the documents carry for an entry (OV.ftRef: a spell by its id; a whole-button thing by `t` / `key`), or nil
function OV.hold.ref(e) return e and OV.hold.modeRef(e, OV.ftRef(e)) or nil end      -- m226: and its own settings
-- the router's hold text: a spell as the fight spells ("/cast <the exact rank>", the attack lines first for a harmful one while Start
-- attack on cast is on), a whole-button thing its fight text; nil = nothing to run
function OV.hold.body(e) return e and OV.ftBody(e, attackOn()) or nil end
-- the positions whose key the router carries for the holds (any page / set); none while hold to cast is unavailable
-- the user, 2026-11-24: "You should only be able to bind a hold on a button that has something already" - the place does something of
-- its own (a spell, an item, a macro, a mount, a command, a binding, an In combat entry over it) or is a base face (its game action:
-- Jump / Interact / Inspect / Back - a tap does that, so a hold there is the second action the feature is for)
-- m194: and only where its press REACHES the router - a game binding on the place (Bind's "a binding on a button": its chord is bound to
-- the game's own command) never comes to our snippet, so no hold there (the sticks have none either: positions 1-8 only)
function OV.hold.has(page, set, pos)
    if pos == 7 then return false end                                   -- never on B
    if type(pos) ~= "number" or pos < 1 or pos > 8 then return false end
    if set == 1 and pos >= FIRST_RESERVED then return true end
    local s = type(page) == "number" and storage(page, set, pos) or nil
    if not s then return false end
    local ok, v = pcall(OV.view, set, pos, s)
    return ok and type(v) == "table" and v.kind ~= nil and v.kind ~= "none" and v.kind ~= "bind" or false
end
function OV.hold.positions()
    local out = {}
    if not OV.hold.usable() then return out end
    for _, tab in ipairs(OV.hold.TABS) do
        for k, e in pairs(OV.hold.db(false, tab)) do
            if OV.hold.at(k, tab) and type(e.pos) == "number" and e.pos >= 1 and e.pos <= 8 then out[e.pos] = true end
        end
    end
    return out
end
function OV.positions()
    local out = {}
    for _, e in pairs(OV.db()) do if type(e) == "table" and type(e.pos) == "number" and OV.byKey(e.k) then out[e.pos] = true end end
    for pos in pairs(OV.hold.positions()) do out[pos] = true end         -- m190: a hold spell's key is the router's out of combat too
    return out
end
bindSlot = function(set, pos, s)
    local k = bindAt(set, pos)
    local b = k and bindByKey(k)
    if not b then return nil end
    return { kind = "bind", key = b.key, n = bindName(b), i = b.icon, s = s }
end
bindList = function()
    local out = {}
    for _, b in ipairs(BINDS) do out[#out + 1] = { key = b.key, n = bindName(b), i = b.icon } end
    return out
end
local function ccDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.ccOff) ~= "table" then db.ccOff = {} end
    return db.ccOff
end
local function combatOn()
    local k = whoKey()
    return not (k and ccDB()[k] == true)
end
-- m29 THE D-PAD LAYOUT ("DS WoW toolbar", the user's design 2026-10-05, replacing m25's left / right room bar): the bare D-pad position ->
-- Home's plain button (Hub.lua hub5: each click one barcmd; no protected call, so the router's secure /click works in fights) and what it
-- does: right = Home's map module, left = the Chat room, down = the bar cursor on the swirl, up = the consumables radial (batch b).
-- IN AND OUT OF COMBAT (the user: "Work in fights too").
local ROOMBAR = { [1] = { btn = "WowCompanionPadChat", dir = "chat" }, [2] = { btn = "WowCompanionPadRadial", dir = "radial" },
                  [3] = { btn = "WowCompanionPadMap", dir = "map" }, [4] = { btn = "WowCompanionPadHome", dir = "home" } }
-- ---------------------------------------------------------------- THE ROUTER (m20)
-- The user 2026-10-01 "Build the router now", SPEC_COMBAT items 1-3. MEASURED: since the game's build changed at 18:15 (1.60.1.70009 ->
-- 70170) its gamepad context ignores every change of A / X / Y (m16 - m18), so the per-fight key switch (m9 - m17) can no longer work.
-- The pattern that does work on 1.60.1 (ControllerForever, the user's example; our m19 measured the press reaching an override's button):
-- A / X / Y get PERMANENT priority OVERRIDE bindings (set out of combat, never changed in a fight) to the companion's own secure buttons.
-- Each button decides PER PRESS in a secure pre-click snippet (allowed in a fight: attributes only, no binding changes):
--   * a trigger held (LT / RT / both, read from GetGamePadState) -> Forever's own button on that layer's bar (ZL / ZR combos use the bars);
--   * a bare press -> the fight spell while the fight state is on (the game's [combat] driver, or start attack / auto-repeat before the
--     fight: "wc-pre"), unless given back (B: "wc-given") -> else Forever's own button: Jump / Interact / Inspect, and whatever bar
--     Forever shows on the top anchor (a targeting bar while LB / RB is held, the possess bar...).
--   * Forever's buttons get BOTH edges: "/click <its button> LeftButton 1" on the key-down, "... 0" on the key-up (pressAndHoldAction +
--     typerelease), so holding A keeps the game's own hold behaviour (swimming up, ascending).
--   * reserved for Interact (rooms, SPEC items 6 / 7 / 9): "wc-mode" = "room" delivers the press to "wc-room-dest" (a click with the key).
-- STEPS ASIDE (out of combat, checked every 0.5 s): while a room holds the controller (capture.state().holder) or a game window is open,
-- A / X / Y are left to their owner (no fight spell on a key a room or a window uses: Cast's rule). At a fight's start (before the lockdown)
-- the router binds again unless a game window is open (rooms let go at a fight's start). Nothing is ever saved (overrides never are).
FACE = { [5] = true, [6] = true, [8] = true }
local face = { buttons = {}, pending = false, keys = {}, armed = {}, late = nil,
               aa = false, ar = false, fight = false, swapped = false, given = false, refused = nil, probe = nil }
local R = { hdr = nil, owner = nil, bound = {}, aside = nil, wrapped = {}, driven = {}, ticker = nil, lastBind = 0, give = nil,
            keys = {}, dbtn = {}, carry = {} }
-- m178 MOVABLE HOME'S SWAP (SPEC.txt section 6 item 4; the user's rulings 2026-11-20): with the app's chat on the right of Home, D-pad Left
-- opens the map and Right the chat. The bit is this CHARACTER's (WowCompanionSpellsDB.rbm[name-realm] = 1; none = today's), set by the
-- app's page-3 codes (Book b74: padtab 39, 38, 37 then 9 off / 10 on) and BOUND OUT OF COMBAT ONLY (routerBind; a change in a fight is
-- bound by the router's next out-of-combat check). `d` says what the keys do now: the table last bound (R.rbTable), never the wish ahead
-- of it. Hub's barcmd words and same-click guest holds are meanings ("map" / "chat"), so nothing else changes. Nothing of the game's is
-- written. (Fields of R, not locals: this file's main chunk is at Lua 5.1's 200-locals limit.)
R.RB_M = { [1] = ROOMBAR[3], [2] = ROOMBAR[2], [3] = ROOMBAR[1], [4] = ROOMBAR[4] }
R.rbmDB = function()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.rbm) ~= "table" then db.rbm = {} end
    return db.rbm
end
-- the toolbar's table for this character's bit
R.roomBar = function()
    local k = whoKey()
    return (k ~= nil and R.rbmDB()[k] == 1) and R.RB_M or ROOMBAR
end
local function T(fn) local ok, v = pcall(fn); if ok then return v end end      -- a value (a frame, a table) or nil
-- m101 THE TARGET RADIAL (the user, 2026-11-07: "When targeting something while not in the combat state, I want the Y glyph to appear over
-- them for the inspect menu. Instead of that menu opening a drop down I want to design a radial for it"; picks: the bottom screen, tap Y /
-- aim / A, the 8 most used + More, the glyph on the nameplate else beside the target frame). Y's own button carries "wc-tradial" (out of
-- combat, routerBind); the snippet turns a bare Y with a target into "tradial" (no game action), the post-click reads the target's menu
-- (Quests q51, src "radial") and the app opens its wheel. THE GLYPH: the game's own input icon (InputIconTextureFrameTemplate, PAD4) on
-- an add-on frame of ours, anchored over the target's nameplate (read only), else beside TargetFrame; shown only while Y would open it.
-- m104 THE LB PARTY-TARGET MAP (the user, 2026-11-08: "When holding LB i want the bottom screen to shift around ... the players bar with the
-- A button glyph, and below that ... a cross layout of the other 4 party members with the dpad glyphs ... the default controller behavior
-- for selecting a party member to target. We are just visualizing it"; which direction is which: "Not sure: read it from the game").
-- LB is one of the game's emulated modifiers (GamePadEmulateCtrl / Shift / Alt = "PADLSHOULDER"); the keys of TARGETSELF and
-- TARGETPARTYMEMBER1..4 in the controller's binding context name the buttons. READ ONLY (GetCVar / GetBindingKey); the document "lbmap"
-- says { mod, self, p1..p4 = "PAD1" / "PADDUP" ... or nil, keys = every key found } at login and when the bindings change.
OV.lbmap = {}
OV.lbmap.ACTS = { self = "TARGETSELF", p1 = "TARGETPARTYMEMBER1", p2 = "TARGETPARTYMEMBER2", p3 = "TARGETPARTYMEMBER3", p4 = "TARGETPARTYMEMBER4" }
-- m187: the game swaps its target bumpers (GamepadSwapTargetModifiers, read only): friendly targeting is RB's then
OV.lbmap.swapped = function()
    local v = TS(function() return GetCVar("GamepadSwapTargetModifiers") end)
    return v == "1" or v == "true"
end
OV.lbmap.friendly = function(sw) return sw and "PADRSHOULDER" or "PADLSHOULDER" end
-- the emulated modifier [bumper] is (nil: none); m187: RB with none of its own takes LB's (the game's swap may leave the CVars as they were)
OV.lbmap.modOf = function(bumper)
    local function under(b)
        for _, m in ipairs({ "Ctrl", "Shift", "Alt" }) do
            if TS(function() return GetCVar("GamePadEmulate" .. m) end) == b then return m:upper() end
        end
        return nil
    end
    bumper = bumper or "PADLSHOULDER"
    return under(bumper) or (bumper == "PADRSHOULDER" and under("PADLSHOULDER")) or nil
end
-- the keys bound to [act] (the controller's context first, then the plain one), every one
OV.lbmap.keysOf = function(act)
    local out, seen = {}, {}
    for _, ctx in ipairs({ bindCtx() or false, false }) do
        local r = { pcall(GetBindingKey, act, nil, ctx or nil) }
        if r[1] then
            for i = 2, #r do
                local k = r[i]
                if type(k) == "string" and WC.isPlain(k) and not seen[k] then seen[k] = true; out[#out + 1] = k end
            end
        end
    end
    return out
end
-- the button under the LB modifier ("CTRL-PADDUP" -> "PADDUP"), or nil
OV.lbmap.button = function(keys, mod)
    if not mod then return nil end
    local pre = mod .. "-"
    for _, k in ipairs(keys) do
        if k:sub(1, #pre) == pre then
            local b = k:sub(#pre + 1)
            if b:match("^PAD") and not b:find("-") then return b end
        end
    end
    return nil
end
OV.lbmap.send = function()
    local sw = OV.lbmap.swapped()
    local fbk = OV.lbmap.friendly(sw)
    local mod = OV.lbmap.modOf(fbk)
    local fb = sw and "RB" or "LB"
    local doc = { type = "lbmap", v = PV, mod = mod, keys = {}, swap = sw, fb = fb }
    local last = { fb = fb }
    for name, act in pairs(OV.lbmap.ACTS) do
        local keys = OV.lbmap.keysOf(act)
        doc.keys[name] = #keys > 0 and keys or nil
        doc[name] = OV.lbmap.button(keys, mod)
        last[name] = doc[name]
    end
    OV.lbmap.last = last                                -- m110: Hub's party frames read it (no binding read of their own)
    -- m121 (the user: "what LB will target if I release with no buttons"): a tap of the modifier button alone fires its own binding -
    -- its action and the game's name for it (read only)
    for _, ctx in ipairs({ bindCtx() or false, false }) do
        local ok, a = pcall(GetBindingAction, fbk, true, ctx or nil)
        if ok and type(a) == "string" and a ~= "" and WC.isPlain(a) then doc.tap = a; break end
    end
    if doc.tap then
        local n = _G["BINDING_NAME_" .. doc.tap]
        if type(n) == "string" and WC.isPlain(n) then doc.tapn = n end
    end
    pcall(function() WC.send(WC.encode(doc)); WC.push() end)
end
do
    local f = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "UPDATE_BINDINGS", "CVAR_UPDATE" }) do pcall(f.RegisterEvent, f, e) end
    f:SetScript("OnEvent", function(_, e, a1)
        local n = type(a1) == "string" and a1:lower() or ""
        if e == "CVAR_UPDATE" and not (n:find("gamepademulate", 1, true) or n:find("gamepadswaptargetmodifiers", 1, true)) then return end
        -- m218: ONE send for a burst (the router's own 10-20 override bindings at a fight's edge each fire UPDATE_BINDINGS: each made its
        -- own 2 s timer, and they all sent in one frame two seconds after the pull)
        if OV.lbmap.q then return end
        OV.lbmap.q = true
        pcall(C_Timer.After, 2, function() OV.lbmap.q = nil; pcall(OV.lbmap.send) end)
    end)
end

OV.tg = { f = nil, at = nil }
OV.tradialOn = function() return true end
OV.tg.read = function()
    if type(WC.pmenu) == "table" and type(WC.pmenu.read) == "function" then WC.pmenu.read("target", "radial") end
end
-- m106 (the game's taint log, 2026-11-08, after the user's "a ton of lua errors"): the glyph was Blizzard's InputIconTextureFrameTemplate,
-- and its SetInputKey ran Blizzard's input-icon code (RefreshIconTextures / ApplyTextureLayout) as OUR code: the shared input-icon state
-- went tainted, then the gamepad UI (the buff frame's prompts, the prompted-binding footer, the loot / quest windows' binding stack) and
-- SetPreferredGamepadInteractTarget was forbidden from then on. Now it is OUR frame and OUR texture, with the game's own glyph atlas
-- (Y's own in the glyph set chosen: OV.tg.atlasOf): no Blizzard code runs.
OV.tg.atlasOf = function()
    -- m119 (the user, 2026-11-09: "the inspect glyph is Y not X"): the button that opens the wheel is Y; m120: in the layout's own set -
    -- the Nintendo glyphs (swap) the white Rev_Y, the plain layout the lettered Ltr_Y; m250: ActionBar's one rule says which (issue 699:
    -- the glyph setting's own; PlayStation = the triangle, the letter only on a client without it)
    if type(WC.padGlyphOne) == "function" then return WC.padGlyphOne("PAD4") end
    local db = _G.WowCompanionSpellsDB
    return type(db) == "table" and db.padLayout == "plain" and "Gamepad_Ltr_Y_64" or "Gamepad_Rev_Y_64"
end
-- m155: under Hub's target bar (its uf22 layer: MEDIUM, level 40), the size Hub's (0.85 of the bar's glyph), else OV.tg.SIZE UI units
OV.tg.LAYER = { strata = "MEDIUM", level = 5 }
OV.tg.SIZE = 31
OV.tg.size = function()
    local uf = WC.uf
    if type(uf) == "table" and type(uf.yPlate) == "function" then
        local ok, v = pcall(uf.yPlate)
        if ok and type(v) == "number" and v > 0 then return v end
    end
    return OV.tg.SIZE
end
OV.tg.make = function()
    if OV.tg.f then return OV.tg.f end
    local f = CreateFrame("Frame", "WowCompanionTargetY", UIParent)
    local t = f:CreateTexture(nil, "OVERLAY")
    t:SetAllPoints(f)
    f.wcTex = t
    f:SetSize(OV.tg.SIZE, OV.tg.SIZE); f:SetFrameStrata(OV.tg.LAYER.strata); f:SetFrameLevel(OV.tg.LAYER.level)
    f:EnableMouse(false); f:Hide()
    OV.tg.f = f
    return f
end
-- the atlas for the layout now (set again only when it changes); no atlas on this client = the letter
OV.tg.look = function(f)
    local a = OV.tg.atlasOf()
    if f.wcAtlas == a then return end
    f.wcAtlas = a
    local ok = pcall(function() f.wcTex:SetAtlas(a) end) and pcall(function() return f.wcTex:GetAtlas() end)
    if ok then
        if f.wcText then f.wcText:Hide() end
        f.wcTex:Show()
    else
        f.wcTex:Hide()
        if not f.wcText then
            f.wcText = f:CreateFontString(nil, "OVERLAY", "GameFontNormalLarge"); f.wcText:SetPoint("CENTER")
        end
        f.wcText:SetText("Y"); f.wcText:Show()
    end
end
-- the glyph's place now: "plate" (the target's nameplate), "frame" (beside TargetFrame), "top" (no frame either), nil = not shown
OV.tg.want = function()
    if not OV.tradialOn() or T(function() return UnitExists("target") end) ~= true then return nil end
    local yb = face.buttons[6]
    if not yb or not (R.bound and R.bound[6]) or R.aside then return nil end
    -- m102: the controller's GROW (Home's rule, PRE's `sw`): a fight or an attack on, not given back by B -> no glyph
    if OV.tg.grown() then return nil end
    -- m103 (the user, 2026-11-07: "when there is an x interactable glyph that should trump the Y glyph for NPCs"): an NPC target that
    -- is also the game's soft-interact unit wears the game's own X; no Y over it (Y still opens the wheel)
    -- m120 (the user, 2026-11-09: "on the NPCs that have an X interact should trump the Y"): the readings may be secret - the comparisons
    -- run inside the pcall, and an answer the game will not give counts as "the same unit" (only a plain "not the same" keeps the Y)
    if T(function() return UnitIsPlayer("target") == true end) ~= true
        and T(function() return UnitExists("softinteract") == false end) ~= true
        and T(function() return UnitIsUnit("target", "softinteract") == false end) ~= true then
        return nil
    end
    -- a quest item for this target is Y's press (m74), not the radial; m132 (review, 2026-11-11): a Polestar starter ("bag") is used
    -- only with nothing targeted, so with a target (and in a fight) Y is the radial's and its glyph stays
    local qiU = TS(function() return yb:GetAttribute("wc-qitem-u") end)
    if TS(function() return yb:GetAttribute("wc-qitem") end) and qiU ~= "soft" and qiU ~= "bag" then return nil end
    -- m115 (the user, 2026-11-09: the target bar "should have the button glyph"): beside the name on Hub's target bar while it shows
    local okB, barName = pcall(function()
        local uf = WC.uf
        return type(uf) == "table" and uf.target and uf.tb and uf.tb.f and uf.tb.f:IsShown() and uf.tb.f.name or nil
    end)
    if not okB then barName = nil end
    -- m117: over the nameplate first (the bar's own small glyph rides along: the third answer)
    local okP, plate = pcall(function() return C_NamePlate.GetNamePlateForUnit("target") end)
    if okP and plate then return "plate", plate, barName end
    if barName then return "bar", barName end
    if _G.TargetFrame then return "frame", _G.TargetFrame end
    return "top", UIParent
end
-- m102 / m117: the GROW alone - a fight or an attack on, not given back by B (true / false; nil = no Y binding to read). Hub's target bar
-- hides the target's nameplate by this same rule (WC.tgGrown): the plate goes when the glyph goes, and comes back with it after B
OV.tg.grown = function()
    local yb = face.buttons[6]
    if not yb or not (R.bound and R.bound[6]) then return nil end
    return ((TS(function() return yb:GetAttribute("wc-state") end) == "fight" or TB(function() return yb:GetAttribute("wc-pre") end))
        and not TB(function() return yb:GetAttribute("wc-given") end)) and true or false
end
WC.tgGrown = function() local ok, v = pcall(OV.tg.grown); if ok then return v end end
OV.tg.update = function()
    local f = OV.tg.make()
    local where, rel, bar2 = OV.tg.want()
    -- no nameplate: the bar's small glyph alone (never the big one beside the bar's name)
    if where == "bar" then bar2 = rel; where = nil end
    -- m118: Hub draws its own prompt right of the target bar while the button would open the wheel; only the face letter is said here
    -- m120: the glyph's atlas itself (Hub draws the same one)
    WC.tgPrompt = bar2 and OV.tg.atlasOf() or nil
    if not where then f:Hide(); OV.tg.at = nil; return end
    OV.tg.look(f)
    -- m155: Hub's size (it follows the UI scale)
    local sz = OV.tg.size()
    if f.wcSize ~= sz then f:SetSize(sz, sz); f.wcSize = sz end
    if OV.tg.at ~= rel then
        f:ClearAllPoints()
        if where == "bar" then f:SetPoint("LEFT", rel, "RIGHT", 6, 0)
        elseif where == "plate" then f:SetPoint("BOTTOM", rel, "TOP", 0, 2)
        elseif where == "frame" then f:SetPoint("LEFT", rel, "RIGHT", 4, 0)
        else f:SetPoint("TOP", rel, "TOP", 0, -140) end
        OV.tg.at = rel
    end
    f:Show()
end
do
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_TARGET_CHANGED", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "NAME_PLATE_UNIT_ADDED",
                         "NAME_PLATE_UNIT_REMOVED", "PLAYER_ENTERING_WORLD" }) do pcall(ev.RegisterEvent, ev, e) end
    ev:SetScript("OnEvent", function(_, e) OV.tg.at = nil; pcall(OV.tg.update) end)
    -- the binding, a room taking the controller, a quest item armed, an attack starting / B: a light re-check four times a second
    pcall(C_Timer.NewTicker, 0.25, function() pcall(OV.tg.update) end)
end
-- m30 (the rooms consistency pass, the user after b74): who holds the shared capture right now (nil = nobody), said on every press that
-- reaches the router, so Home's audit can tell "no room held" from a binding-order problem
local function capHolder()
    local ok, st = pcall(function() return WC.capture.state() end)
    return ok and type(st) == "table" and type(st.holder) == "string" and st.holder or nil
end
local ANCHORS = { top = "TopCenteredAnchor", left = "LeftCenteredAnchor", right = "RightCenteredAnchor", bottom = "BottomCenteredAnchor" }
-- m233 THE TRIGGER READ, SAID (fix/trig-code-mid; 1636: "Button lights, nothing casts", mk=0 on every fire): read only. At a hold /
-- double tap place's key-down and at a kept press's release the router writes what it read on the two triggers' axes into "wc-ax" -
-- "L<axis number>:<the value x 255, one decimal>/R<...>/c<the whole code read, - none>/h<this button's fire code wc-hmc>", "-"
-- for a trigger with no axis number, ":?" for no value; with neither axis number the first eight axes ("/a<v>,<v>,...")
-- - and the facecast / keep word carries it (the app's WCHOLD "ax ..." line). No CVar, binding, config or macro is written. (Inline twice in PRE below: one literal)
-- the secure pre-click snippet (restricted Lua; runs before the button's own click, on the key-down AND the key-up)
local PRE = [=[
    -- m194 HOLD TO CAST IN THE GAME: the release of a KEPT press decides it here, and the click acts on this release
    local held = self:GetAttribute("wc-hk")
    -- m204 THE FIRE'S MARK: the codes on the two triggers' axes now (whole 255ths, only when exact), nil = none
    local mkL, mkR = nil, nil
    local axl, axr = self:GetAttribute("wc-axl"), self:GetAttribute("wc-axr")
    if held and (axl or axr) then
        local gs = GetGamePadState and GetGamePadState()
        local ax = gs and gs.axes
        if ax then
            for j = 1, 2 do
                local i = (j == 1) and axl or axr
                local v = i and ax[i]
                if type(v) == "number" then
                    local x = v * 255
                    local c = floor(x + 0.5)
                    if x - c < 0.35 and c - x < 0.35 then if j == 1 then mkL = c else mkR = c end end
                end
            end
        end
    end
    if held and down == false then
    do
        local ax1, ax2 = self:GetAttribute("wc-axl"), self:GetAttribute("wc-axr")
        local gq = GetGamePadState and GetGamePadState()
        local gv = gq and gq.axes
        local w, cd = "none", nil
        if gv then
            w = ""
            for j = 1, 2 do
                local i = (j == 1) and ax1 or ax2
                local v = i and gv[i]
                local sx = "-"
                if i and type(v) ~= "number" then sx = i .. ":?" elseif i then
                    local x = v * 255
                    sx = i .. ":" .. (floor(x * 10 + 0.5) / 10)
                    local c = floor(x + 0.5)
                    if not cd and c > 0 and x - c < 0.35 and c - x < 0.35 then cd = c end
                end
                w = w .. ((j == 1) and "L" or "/R") .. sx
            end
            w = w .. "/c" .. (cd or "-") .. "/h" .. (self:GetAttribute("wc-hmc") or "-")
            if not ax1 and not ax2 then
                w = w .. "/a"
                for k = 1, 8 do
                    local v = gv[k]
                    if type(v) == "number" then w = w .. ((k > 1) and "," or "") .. (floor(v * 2550 + 0.5) / 10) end
                end
            end
        end
        self:SetAttribute("wc-ax", w)
    end
        self:SetAttribute("wc-hk", nil)
        local ck = self:GetFrameRef("wc-hclk")
        local need = self:GetAttribute("wc-hk-n") or (ck and ck:GetAttribute("wc-hn")) or 3     -- m226: the place's own hold time first
        -- m226: a DOUBLE TAP kept for its main on the release: the launcher's code alone decides (its second press inside the window),
        -- never the looks; a main that ran ON THE PRESS: this release adds nothing to a tap
        local dbl = self:GetAttribute("wc-hk-d")
        local pre = self:GetAttribute("wc-hk-p")
        self:SetAttribute("wc-hk-d", nil)
        self:SetAttribute("wc-hk-p", nil)
        local hmc = self:GetAttribute("wc-hmc")
        -- m204: the launcher's fire at the ring's full point (m234: never a double tap's - it has no hold; the router times it)
        local fired = hmc ~= nil and not dbl and (mkL == hmc or mkR == hmc)
        self:SetAttribute("wc-hkf", fired or nil)
        -- m225 JUMP ON THE PRESS: the key-down already pressed the game's Jump button; this release lets it go (its up), then as below
        local jup = nil
        if self:GetAttribute("wc-hk-j") then
            jup = "/click " .. self:GetAttribute("wc-at") .. " " .. (self:GetAttribute("wc-mb") or "LeftButton") .. " 0"
            self:SetAttribute("wc-hk-j", nil)
        end
        local hkb = self:GetAttribute("wc-hk-b")
        self:SetAttribute("wc-hk-b", nil)
        if hkb and (fired or (self:GetAttribute("wc-hk-t") or 0) >= need) then
            -- m232: B's hold = Back. In a fight today's first B: A / X / Y (and the D-pad) given back, the attack stopped (the target
            -- stays), pet recall's /petfollow with it, a game window open at the pull closed first; in Party mode: its own B (off)
            local txt = held
            if hkb == "fight" then
                for _, p in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
                    local f = self:GetFrameRef("wc-face-" .. p)
                    if f then f:SetAttribute("wc-given", true) end
                end
                txt = "/stopattack"
                if (self:GetAttribute("wc-petf") or self:GetAttribute("wc-prc")) and SecureCmdOptionParse
                    and SecureCmdOptionParse("[@pet,exists,nodead] 1") == "1"
                    and SecureCmdOptionParse("[@pettarget,exists,nodead] 1") == "1" then txt = "/petfollow\n" .. txt end
                local pc = self:GetAttribute("wc-pull-close")
                if pc then txt = "/click " .. pc .. "\n" .. txt; self:SetAttribute("wc-pull-close", nil) end
            end
            self:SetAttribute("wc-kind", hkb == "fight" and "bstop" or "native")
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", txt)
            self:SetAttribute("unit", nil)
        elseif fired or (not dbl and (self:GetAttribute("wc-hk-t") or 0) >= need) then
            self:SetAttribute("wc-kind", "slothold")
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", jup and (jup .. "\n" .. held) or held)
            self:SetAttribute("unit", nil)
        elseif jup then
            -- m225: the tap of a jump is its up alone (it jumped at the press: never a second jump)
            self:SetAttribute("wc-kind", "native")
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", jup)
        elseif pre then
            -- m226: the main ran on the key-down (On press): the tap's release runs nothing more
            self:SetAttribute("wc-kind", "none")
            self:SetAttribute("type", nil)
            self:SetAttribute("macrotext", nil)
        else
            -- the tap: what the press worked out, pressed and let go now (the game's own button gets both its edges)
            local kd = self:GetAttribute("wc-hs-kind")
            self:SetAttribute("wc-kind", kd)
            self:SetAttribute("type", self:GetAttribute("wc-hs-type"))
            self:SetAttribute("spell", self:GetAttribute("wc-hs-spell"))
            self:SetAttribute("item", self:GetAttribute("wc-hs-item"))
            self:SetAttribute("unit", self:GetAttribute("wc-hs-unit"))
            local txt = self:GetAttribute("wc-hs-text")
            if self:GetAttribute("wc-hs-cb") then self:SetAttribute("wc-smarty-cb", nil) end   -- m197: Smart Y's fight buff, used now
            if kd == "native" and txt then
                txt = txt .. "\n/click " .. self:GetAttribute("wc-at") .. " " .. (self:GetAttribute("wc-mb") or "LeftButton") .. " 0"
            end
            self:SetAttribute("macrotext", txt)
        end
        self:SetAttribute("wc-hs-cb", nil)
        self:SetAttribute("pressAndHoldAction", nil)
        self:SetAttribute("typerelease", nil)
        self:SetAttribute("useOnKeyDown", false)
        self:SetAttribute("wc-hk-u", true)
        self:SetAttribute("wc-hk-r", true)
        -- m234: a double tap's main on the release: this release opens its window (the hold clock counts it shut)
        if dbl and not fired then
            self:SetAttribute("wc-dt-o", held)
            self:SetAttribute("wc-dt-t", 0)
            if ck then ck:SetAttribute("state-wchold", "tick") end
        end
        return
    end
    -- m234: a double tap's main ON THE PRESS: its release opens its window (the hold clock counts it shut)
    if down == false and self:GetAttribute("wc-dt-a") then
        self:SetAttribute("wc-dt-o", self:GetAttribute("wc-dt-a"))
        self:SetAttribute("wc-dt-t", 0)
        self:SetAttribute("wc-dt-a", nil)
        local dck = self:GetFrameRef("wc-hclk")
        if dck then dck:SetAttribute("state-wchold", "tick") end
    end
    if down then self:SetAttribute("wc-dt-a", nil) end
    -- any other edge: the button acts on the press again (a kept press's release put it on the release), nothing said as released
    if self:GetAttribute("wc-hk-u") then
        self:SetAttribute("useOnKeyDown", nil)
        self:SetAttribute("wc-hk-u", nil)
    end
    if self:GetAttribute("wc-hk-r") then self:SetAttribute("wc-hk-r", nil) end
    -- a kept press whose release never came here (its key went elsewhere: a window, a loading screen, the app's focus): this starts clean
    if held and down then self:SetAttribute("wc-hk", nil) end
    if down then self:SetAttribute("wc-hk-j", nil) end                -- m225: a jump kept by a lost press, gone with it
    if down then self:SetAttribute("wc-hk-p", nil); self:SetAttribute("wc-hk-d", nil); self:SetAttribute("wc-hk-b", nil) end      -- m226 / m232: so are its settings' marks
    if down then self:SetAttribute("wc-ax", nil) end                  -- m233: this press's trigger read only
    if down then
        local lt, rt = false, false
        local trs = "none"                                          -- m188: the two triggers as read ("none" = no controller state)
        local st = GetGamePadState and GetGamePadState()
        local bt = st and st.buttons
        if bt then
            local li, ri = self:GetAttribute("wc-lt"), self:GetAttribute("wc-rt")
            lt = (li and bt[li]) and true or false
            rt = (ri and bt[ri]) and true or false
            -- m188: 1 held, 0 not, "-" no button number for it (the trigger cannot be read: the press is the bare one)
            trs = "L" .. (li and (lt and "1" or "0") or "-") .. "R" .. (ri and (rt and "1" or "0") or "-")
        end
        self:SetAttribute("wc-tr", trs)
        local anchor = "top"
        if lt and rt then anchor = "bottom" elseif lt then anchor = "left" elseif rt then anchor = "right" end
        local n = self:GetAttribute("wc-n-" .. anchor) or 0
        local dest, at = nil, nil
        for i = n, 1, -1 do
            local bar = self:GetFrameRef("wc-bar-" .. anchor .. "-" .. i)
            if bar and bar:IsShown() then dest = self:GetAttribute("wc-dest-" .. anchor .. "-" .. i); at = i; break end
        end
        if not dest then dest = self:GetAttribute("wc-dest-" .. anchor .. "-1"); at = 1 end
        -- m187: the layer and which of its wired bars this press took, for the post-click's facecast (OV.pressAt; our own attributes)
        self:SetAttribute("wc-lay", anchor); self:SetAttribute("wc-bi", at)
        local mode = self:GetAttribute("wc-mode")
        -- m77 PARTY MODE: while "wc-party" is set (and no room holds: room mode first) every press goes to the party pad, as room mode delivers
        local pdest = mode ~= "room" and self:GetAttribute("wc-party") and self:GetAttribute("wc-party-dest") or nil
        if pdest then mode = "room" end
        -- m26 (the user 2026-10-05: "the non combat skill bars wont use my spells"): A MACRO CANNOT RUN ANOTHER MACRO on this client
        -- (ControllerForever's author measured it too), so a "/click" of Forever's button that holds a macro (the start-attack "DS Attack"
        -- macros, the combat buttons, the player's own) does nothing. Its macro text, kept per action slot on the header out of combat,
        -- runs here instead: the button's slot is read live (its ID: Forever's paging sets it), so a page change is followed
        local mt, ft, sa = nil, nil, nil
        if dest and mode ~= "room" then
            local nb = self:GetFrameRef("wc-btn-" .. anchor .. "-" .. at)
            local hd = self:GetFrameRef("wc-hdr")
            if nb and hd and nb.GetID then
                local id = nb:GetID()
                if id and id > 0 then
                    mt = hd:GetAttribute("wc-mt-" .. id); ft = hd:GetAttribute("wc-ft-" .. id)   -- m43: its fight spell
                    sa = hd:GetAttribute("wc-sa-" .. id)                  -- m52: its start-attack lines (a harmful spell, the switch on)
                end
            end
        end
        local on = self:GetAttribute("wc-state") == "fight" or self:GetAttribute("wc-pre")
        -- m190 / m194 HOLD TO CAST: the place's hold text for THIS press - the base X / Y / A's own ("wc-hf-<pos>", the top anchor), else
        -- the live slot's ("wc-ht-<slot>": the slot under the press on the layer read just above, as the fight spells read it). With one,
        -- the press is worked out as always and then KEPT (the end of this branch): its release decides. Only the key's real press
        -- (down == true); never B, never in room / Party mode (that press is the room's)
        local htxt, hx = nil, 0                                         -- m226: hx = the place's own settings (OV.hold.modeCode)
        if down == true and dest and mode ~= "room" and not pdest and self:GetAttribute("wc-role") ~= "back" then   -- never B
            local hh = self:GetFrameRef("wc-hdr")
            local hp = self:GetAttribute("wc-pos")
            if hh then
                -- PER TAB: In combat's hold while the press is the fight layer's (the fight switch the fight spells use, not given
                -- back, Combat controls on), else Out of combat's
                local hsw = (self:GetAttribute("wc-state") == "fight" or self:GetAttribute("wc-pre")) and not self:GetAttribute("wc-given")
                local sfx = (hsw and hh:GetAttribute("wc-hcc")) and "c" or ""
                -- m240 THE MELEE HOLD (m241: never set now, OV.ms.hdb inert): while the swap is live (the header's one rule, "wc-xr") the place's Melee hold first
                -- ("wc-hf<c>m-<pos>" / "wc-ht<c>m-<slot>"); an empty one is the place's own (All range's)
                local hxr = hh:GetAttribute("wc-xr")
                local hsm = (hxr and SecureCmdOptionParse and SecureCmdOptionParse(hxr) == "1") and (sfx .. "m") or nil
                if anchor == "top" and hp and hp >= 5 then
                    if hsm then
                        htxt = hh:GetAttribute("wc-hf" .. hsm .. "-" .. hp)
                        if htxt then hx = hh:GetAttribute("wc-hfx" .. hsm .. "-" .. hp) or 0 end
                    end
                    if not htxt then
                        htxt = hh:GetAttribute("wc-hf" .. sfx .. "-" .. hp)
                        if htxt then hx = hh:GetAttribute("wc-hfx" .. sfx .. "-" .. hp) or 0 end
                    end
                end
                if not htxt then
                    local hb = self:GetFrameRef("wc-btn-" .. anchor .. "-" .. at)
                    local hid = hb and hb.GetID and hb:GetID()
                    if hid and hid > 0 then
                        if hsm then
                            htxt = hh:GetAttribute("wc-ht" .. hsm .. "-" .. hid)
                            if htxt then hx = hh:GetAttribute("wc-htx" .. hsm .. "-" .. hid) or 0 end
                        end
                        if not htxt then
                            htxt = hh:GetAttribute("wc-ht" .. sfx .. "-" .. hid)
                            if htxt then hx = hh:GetAttribute("wc-htx" .. sfx .. "-" .. hid) or 0 end
                        end
                    end
                end
            end
            -- m194: two of the game's own holds keep their button (it acts on the press, as without a hold): the bare A while mounted,
            -- flying or swimming (Jump / ascend is held there) and, out of a fight, the bare X while there is something to interact
            -- with (the game's Interact, and its hold, on what is there)
            if htxt and anchor == "top" and hp == 8 and SecureCmdOptionParse and (SecureCmdOptionParse("[mounted] 1") == "1"
                or SecureCmdOptionParse("[flying] 1") == "1" or SecureCmdOptionParse("[swimming] 1") == "1") then htxt = nil end
            if htxt and anchor == "top" and hp == 5 and SecureCmdOptionParse and SecureCmdOptionParse("[combat] 1") ~= "1"
                and SecureCmdOptionParse("[@softinteract,exists] 1") == "1" then htxt = nil end
        end
        -- m53 (p-druid-lt-lb, a druid: forms): a FORM's / stance's bar laid over the top anchor is still the no-trigger press (its
        -- buttons are the form's own): fight spells, the D-pad toolbar and B's give-back keep working in Bear / Cat / a stance
        local bare = anchor == "top" and (at == 1 or self:GetAttribute("wc-stance-top-" .. at) == true)
        local role = self:GetAttribute("wc-role")
        local rearmed = false
        local bmacro = nil
        local petf = nil
        -- m232 B BOUND (the user, 2026-12-09: "I want to add an option to bind B in combat and Party mode, and when something gets bound
        -- to it, back becomes the hold button, and it cannot be changed"): a bare B whose binding is live is KEPT as a hold's press - its
        -- tap casts the binding at the release, its hold is Back: in a fight (the fight layer live: not given back; Combat controls on)
        -- today's Back (the give-back and /stopattack, decided at the release: "wc-hk-b" fight); in Party mode its B (Party mode off: the
        -- party pad's own B, "wc-hk-b" party). Only the key's real press; never in a room, never with a trigger; the hold clock as any
        local bkeep, bcast = nil, nil
        if role == "back" and down == true and not lt and not rt then
            local hb = self:GetFrameRef("wc-hdr")
            if pdest then
                local pp = self:GetFrameRef("wc-ppad")
                local pb = pp and pp:GetAttribute("wc-party") and pp:GetAttribute("wc-ps-b")
                if pb and not pp:GetAttribute("wc-pmenu") then bkeep = "party"; bcast = pb end
            elseif bare and mode ~= "room" and on and hb and hb:GetAttribute("wc-hcc") then
                local g8 = self:GetFrameRef("wc-face-8") or self:GetFrameRef("wc-face-5")
                if not (g8 and g8:GetAttribute("wc-given")) then
                    bcast = hb:GetAttribute("wc-bbf")
                    if bcast then bkeep = "fight" end
                end
            end
        end
        -- m242 B'S BACK ON A DOUBLE TAP (the user, 2026-12-14: "I want to be able to change the B buttons back from hold to double tap
        -- as an option"; their pick "Cast B's spell at once"): with the header's "wc-bdt" (the window's looks; OV.bdt) the bound B is
        -- never kept - its binding casts on THIS key-down (bnow) and its release opens the window (m234's: the hold clock shuts it); a
        -- bound B's key-down inside that window is Back - worked out below exactly as an unbound B's (a fight's give-back and
        -- /stopattack, Party mode's own B: off), never the binding again. Every B key-down shuts the window (a trigger held, a room,
        -- not bound: B as today)
        local bnow = nil
        if role == "back" and down == true then
            local bop = self:GetAttribute("wc-dt-o")
            self:SetAttribute("wc-dt-o", nil)
            self:SetAttribute("wc-dt-t", nil)
            local bh = self:GetFrameRef("wc-hdr")
            local bdl = bkeep and bh and bh:GetAttribute("wc-bdt")
            if bdl then
                self:SetAttribute("wc-dt-w", bdl)
                if bop == "wc-b-dt" then bkeep = nil; bcast = nil else bnow = bkeep; bkeep = nil end
            end
        end
        if role == "back" and not htxt and not bkeep and not bnow then                             -- m190: a hold on B is the hold spell alone (no give-back)
            -- m165 B: PET FOLLOW (the user, 2026-11-16: "I want a pet class specific option where pressing B in the out of combat home menu
            -- basically stops the pet attacking"): out of combat, on the rest layout (no fight state, or A / X / Y given back: read BEFORE
            -- this press's own give-back below), a bare B with nothing of ours holding (no room mode, no Party mode) also runs the game's
            -- own /petfollow before what B does today ("wc-petf", armed out of combat: the app's word and a pet out); a live pet only
            -- m165 REVIEW: and only while the pet is AT something (a live pet target: it is attacking or on its way) - a pet with nothing
            -- to stop (following, or parked on Stay) is left exactly as it is, so B never pulls a parked pet off its Stay
            -- m171 (the user, 2026-11-17, PV's note: "our 'Out of combat' rule that basically changes the action bar size and combat
            -- mode"): "out of combat" is OUR rule only (rest, below), never
            -- the game's [nocombat] - a pet that attacks keeps its owner in combat, so that check blanked it nearly every time
            local g1 = self:GetFrameRef("wc-face-8") or self:GetFrameRef("wc-face-5")
            local rest = not on or (g1 and g1:GetAttribute("wc-given"))
            if rest and bare and mode ~= "room" and self:GetAttribute("wc-petf") and SecureCmdOptionParse
                and SecureCmdOptionParse("[@pet,exists,nodead] 1") == "1"
                and SecureCmdOptionParse("[@pettarget,exists,nodead] 1") == "1" then petf = "/petfollow\n" end
            -- B (SPEC item 2, the user: "when I push b it goes back to the non combat layout even if im in combat"): a bare B in the
            -- fight state gives A / X / Y back (their attributes, through frame refs), then does Forever's own Back
            -- m99 (the user, 2026-11-07: "when pressing B in combat the auto attack is still on. It should stop the auto attack as well
            -- as leaving combat mode. Keeping that enemy targeted, pressing B again would drop the target"): the first B in a fight
            -- gives back AND stops the attack (the target stays); a B with the bars already given back clears the target
            if bare and on and mode ~= "room" then
                local f1 = self:GetFrameRef("wc-face-8") or self:GetFrameRef("wc-face-5")
                local already = f1 and f1:GetAttribute("wc-given")
                for _, p in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
                    local f = self:GetFrameRef("wc-face-" .. p)
                    if f then f:SetAttribute("wc-given", true) end
                end
                if already then
                    if SecureCmdOptionParse and SecureCmdOptionParse("[@target,exists] 1") == "1" then bmacro = "/stopattack\n/cleartarget" end
                else
                    bmacro = "/stopattack"
                    -- m173 SMART PET, ONE B DOES BOTH (the user, 2026-11-17: "One B does both"): with pet recall on ("wc-petf" / "wc-prc",
                    -- armed out of combat; m174: "wc-prc" was "wc-spet"), this first B in a fight - the give-back - also runs the game's own
                    -- /petfollow, for a live pet that is at something (the same guard as the rest layout's); pet recall off: exactly as before
                    if (self:GetAttribute("wc-petf") or self:GetAttribute("wc-prc")) and SecureCmdOptionParse
                        and SecureCmdOptionParse("[@pet,exists,nodead] 1") == "1"
                        and SecureCmdOptionParse("[@pettarget,exists,nodead] 1") == "1" then petf = "/petfollow\n" end
                end
            end
            -- m136 (combat_nav_design Step 5b): a game window open at the pull with nothing of ours holding it: the first bare B clicks its
            -- own close (named out of combat, routerBind at the fight's start) and stops the attack; the name is spent at once
            local pc = self:GetAttribute("wc-pull-close")
            if pc and bare and mode ~= "room" then
                bmacro = "/click " .. pc .. "\n/stopattack"
                self:SetAttribute("wc-pull-close", nil)
            end
        elseif on and self:GetAttribute("wc-given") and mode ~= "room" and SecureCmdOptionParse
            and SecureCmdOptionParse("[harm,nodead] 1") == "1" and (not bare or self:GetAttribute("wc-interact")) then
            -- "Starting an attack gets them back": X as Interact on a living hostile target, or a layer press on one, re-arms A / X / Y;
            -- this press itself stays the attack it is (Forever's own button)
            for _, p in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
                local f = self:GetFrameRef("wc-face-" .. p)
                if f then f:SetAttribute("wc-given", nil) end
            end
            rearmed = true
        end
        local fight = role ~= "back" and not rearmed and bare and mode ~= "room" and self:GetAttribute("wc-fight-type")
            and on and not self:GetAttribute("wc-given")
        -- m29 THE D-PAD LAYOUT: a bare D-pad press, while the toolbar is on -> Home's button, once a press, IN and out of fights
        -- (a room in room mode and a trigger / targeting / possess bar still get it first)
        local rb = self:GetAttribute("wc-roombar")
        if not bare or mode == "room" then rb = nil end
        -- m44 (the user's ruling after the fresh-install test, 2026-10-12: "in combat, it should do what ever I have in the in combat
        -- section"): in a fight a bare D-pad press whose slot has an In-combat spell (the overlay's fight spell) casts it; a D-pad slot
        -- without one keeps DS Forever's action. Old "DS Combat" macros do not count: "Clean up this character" turns them into
        -- overlay fight spells (the user's pick: "Clean them up")
        -- m49: the overlay's fight spells (the D-pad's and every slot's) switch EXACTLY as A / X / Y's: in combat, or an attack /
        -- auto-repeat running and not given back (faceWant)
        -- m50 (the user on test21, "Switch everything back"): B's give-back wins in a fight too, exactly as for A / X / Y
        local sw = (self:GetAttribute("wc-state") == "fight" or self:GetAttribute("wc-pre")) and not self:GetAttribute("wc-given")
        -- m55 IN-COMBAT SETS PER FORM: in a form (the header's "wc-form", a state driver on [form:N]) a bare press takes the FORM's own
        -- In-combat spell for this position ("wc-ff-<form>-<pos>", the faces' too); a D-pad position without one takes the caster's
        -- ("wc-ffc-<pos>": the form's bar has other slots, whose own fight spells are none); the faces without one keep their fight spell
        -- m204: a TRIGGER layer's press too (ZL / ZR / ZL + ZR, B there included): the form's own entry for that set's place
        -- ("wc-ff-<form>-<set * 10 + pos>"); none = the live slot's fight text, as before. `fown` = this press is the form's own
        local fown = false
        if mode ~= "room" and ((bare and role ~= "back") or (not bare and anchor ~= "top")) then
            local fh = self:GetFrameRef("wc-hdr")
            local fm = fh and fh:GetAttribute("wc-form")
            local fp = self:GetAttribute("wc-pos")
            if fm and fm ~= 0 and fp then
                local fk = fp
                if not bare then fk = ((anchor == "left" and 2) or (anchor == "right" and 3) or 4) * 10 + fp end
                local own = fh:GetAttribute("wc-ff-" .. fm .. "-" .. fk)
                if own then ft = own; fight = false; fown = true
                elseif bare and not ft and not fight then ft = fh:GetAttribute("wc-ffc-" .. fp) end
            end
        end
        if rb and sw and dest and ft then rb = nil end
        -- m59 FISHING ON X (the user: "When the fishing pole is equipped I want to change X from the auto attack / interact to be fishing /
        -- interact"): a bare X out of the fight switch with a pole in the main hand ("wc-fish" = the Fishing spell's name, set out of
        -- combat) casts Fishing; while Fishing channels (the bobber is out) it stays Forever's Interact, so the same X loots the bobber
        local fish = bare and mode ~= "room" and role ~= "back" and not sw and self:GetAttribute("wc-fish")
        if fish and SecureCmdOptionParse and SecureCmdOptionParse("[channeling] 1") == "1" then fish = nil end
        -- m60 (the user on test6: "When I walk up to vendors and stuff x doesn't work on them. But it works with the fishing"): something
        -- to interact with comes first - the game's soft-interact target (the NPC / object / bobber the controller's Interact would use,
        -- the macro conditional's own unit) - so X fishes only when there is nothing there. Read through the secure conditional parser
        -- only (no unit API in the snippet); a client without @softinteract parses it as nothing: fishing as before
        if fish and SecureCmdOptionParse and SecureCmdOptionParse("[@softinteract,exists] 1") == "1" then fish = nil end
        -- m61 SMART Y: a bare Y out of combat with nothing targeted (no target, no soft-interact target) uses the bag's pick
        -- ("wc-smarty" = "item:<id>", set out of combat); anything else and Y is exactly as before (Forever's Inspect)
        -- m74 QUEST ITEM ON Y (the user: "if there is a quest Item that I am supposed to use on them and map that to the smart y
        -- automatically"; "Any time it matches", fights too): armed OUT of combat for the target that matched ("wc-qitem" = the item,
        -- "wc-qitem-u" = "target" for an NPC / "soft" for an object); used on a bare Y while such a target exists, before anything else
        local qi = bare and mode ~= "room" and role ~= "back" and self:GetAttribute("wc-qitem")
        -- m132 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): "bag" = an item that
        -- STARTS the picked Polestar step's quest: used on a bare Y out of a fight with NOTHING targeted (Smart Y's m61 rule; no unit);
        -- with a target Y keeps the target radial (m101) and in a fight Y is as before (review, 2026-11-11: a starter that cannot be
        -- accepted - a full quest log, the dialog declined - must not take every Y on every target while the row stays picked)
        if qi and SecureCmdOptionParse then
            local qu = self:GetAttribute("wc-qitem-u")
            if qu == "bag" then
                if SecureCmdOptionParse("[combat] 1") == "1" or SecureCmdOptionParse("[@target,exists] 1") == "1" then qi = nil end
            elseif not ((qu == "soft" and SecureCmdOptionParse("[@softinteract,exists] 1") == "1")
                or (qu ~= "soft" and SecureCmdOptionParse("[@target,exists,nodead] 1") == "1")) then qi = nil end
        elseif qi then qi = nil end
        if qi then fight = false end
        -- m240 THE MELEE / RANGE SWAP (test 1666; the user 2026-12-13, ControllerForever's idea, our own code - OV.ms): the place's swap
        -- text for THIS press, found as its hold text is (per tab: In combat's while the press is the fight layer's; the base X / Y / A
        -- by position on the top anchor, else the live slot under the press, any layer), used while the header's ONE rule ("wc-xr") says
        -- the swap is on: no living enemy targeted = off; out of a fight our own range read (its [nocombat] clause, rewritten out of
        -- combat); in a fight the soft enemy, which OV.ms drives with the one temporary setting the user allowed (SoftTargetWithLocked).
        -- Never B, a room / Party mode or a quest item's Y. A place with a hold keeps the press as always: its tap is the swap then
        local xtxt = nil
        if dest and mode ~= "room" and role ~= "back" and not qi and not bmacro and SecureCmdOptionParse then
            local xh = self:GetFrameRef("wc-hdr")
            local xr = xh and xh:GetAttribute("wc-xr")
            if xr and SecureCmdOptionParse(xr) == "1" then
                -- m241: never on the press that re-arms A / X / Y after B's give-back (it stays the attack it is, as the fight path's)
                local xsw = (self:GetAttribute("wc-state") == "fight" or self:GetAttribute("wc-pre")) and not self:GetAttribute("wc-given")
                    and not rearmed
                local xs = (xsw and xh:GetAttribute("wc-hcc")) and "c" or ""
                local xp = self:GetAttribute("wc-pos")
                if anchor == "top" and xp and xp >= 5 then xtxt = xh:GetAttribute("wc-xf" .. xs .. "-" .. xp) end
                if not xtxt then
                    local xb = self:GetFrameRef("wc-btn-" .. anchor .. "-" .. at)
                    local xid = xb and xb.GetID and xb:GetID()
                    if xid and xid > 0 then xtxt = xh:GetAttribute("wc-xt" .. xs .. "-" .. xid) end
                end
            end
        end
        if xtxt then fight = false; fish = nil; rb = nil end
        local smart = bare and mode ~= "room" and role ~= "back" and not sw and not qi and not xtxt and self:GetAttribute("wc-smarty")
        -- m101 (the user, 2026-11-07: "When there is something soft targeted to loot, smart y does not work. I press the button and
        -- nothing happens"): a soft-interact target (a corpse to loot, a node) is X's (Interact), not Y's - it no longer blocks Smart Y;
        -- a real target still does (the target radial's), and a quest item for an object still wins (qi, above)
        if smart and (not SecureCmdOptionParse or SecureCmdOptionParse("[combat] 1") == "1"
            or SecureCmdOptionParse("[@target,exists] 1") == "1") then
            smart = nil
        end
        -- m190 SIT BY THE FIRE: the sit (a macro of the client's own sit command, armed out of combat by OV.fireStep) never while mounted,
        -- swimming or channeling at the press - the press's own checks; moving, casting, a taxi and the rest are the evaluator's (events)
        if smart and self:GetAttribute("wc-smarty-t") == "sit" and SecureCmdOptionParse then
            for _, c in ipairs(newtable("mounted", "swimming", "channeling")) do
                if SecureCmdOptionParse("[" .. c .. "] 1") == "1" then smart = nil end
            end
        end
        -- m210 SMART Y'S PET ROWS: Revive Pet / Call Pet (armed out of combat by OV.petStep) never while mounted at the press
        if smart and self:GetAttribute("wc-smarty-t") == "pet" and SecureCmdOptionParse
            and SecureCmdOptionParse("[mounted] 1") == "1" then
            smart = nil
        end
        -- m93 (the user, 2026-11-07: "smart Y for buffs does not work in combat ... I dont currently have a Y spell in combat, plus if I
        -- press B and drop the combat bars ... it should be able to [work]"): in a fight, a bare Y that reaches here (no fight spell,
        -- or given back) casts the top buff of the Smart buff list on yourself. The snippet cannot see auras, so it casts it each press
        local cbuff = nil
        -- (m197, the 1531 audit: a KEPT press works it out too - its tap casts it at the release; the buff is used up there, not by
        -- the kept key-down, so a hold that runs its hold spell leaves it for the next press: wc-hs-cb)
        self:SetAttribute("wc-hs-cb", nil)
        if not smart and bare and mode ~= "room" and role ~= "back" and not sw and not qi and not xtxt and SecureCmdOptionParse
            and SecureCmdOptionParse("[combat] 1") == "1" then
            cbuff = self:GetAttribute("wc-smarty-cb")
            if cbuff then
                smart = cbuff
                if htxt then self:SetAttribute("wc-hs-cb", true)
                else self:SetAttribute("wc-smarty-cb", nil) end -- m99: once a fight (the buff is up after it)
            end
        end
        -- m101 THE TARGET RADIAL: a bare Y with a target, nothing else on it (no quest item, no Smart Y, no fishing, no fight spell):
        -- no game action; the post-click says "tradial" and the app opens its radial of the target's menu. m102 (the user: "go away when
        -- I /startattack, same rules as the button grow animation"): not while the controller is GROWN (sw: a fight or an attack on,
        -- not given back by B) - in a fight after B it opens again
        -- m123 (the user, 2026-11-10: "pressing y in combat is opening the context menu on the top screen. this should open on the bottom
        -- screen and hide on top"): GROWN too - in a fight a bare Y with no fight spell on it opens the radial, never the game's top menu
        -- m204: never over a form's own fight text (fown: the press casts it in the fight, as the caster's fight spell does)
        local trad = bare and mode ~= "room" and role ~= "back" and role ~= "dpad" and not qi and not xtxt and not smart and not fish
            and not fight and not (fown and sw) and self:GetAttribute("wc-tradial") and SecureCmdOptionParse
            and SecureCmdOptionParse("[@target,exists] 1") == "1"
        local mb = "LeftButton"
        self:SetAttribute("unit", nil)                                  -- m62: only Smart Y's buff casts on yourself
        if mode == "room" and (pdest or self:GetAttribute("wc-room-dest")) then
            dest = pdest or self:GetAttribute("wc-room-dest"); mb = self:GetAttribute("wc-key") or mb; fight = false
            -- m135 (combat_nav_design Step 4, the user 2026-11-11): B in room mode is the room's own B (Interact's sink, PAD2); LT + RT + B
            -- is the secure escape, Interact's leave button (wc-esc), which clears the room mode itself
            if not pdest and role == "back" and lt and rt and self:GetAttribute("wc-esc") then dest = self:GetAttribute("wc-esc") end
            self:SetAttribute("wc-bi", nil)                             -- m187: a room's / Party mode's press, not a bar's
        end
        self:SetAttribute("wc-mb", mb)
        self:SetAttribute("wc-pf", petf and true or nil)                -- m165: this press ran Pet Follow (the post-click says so)
        if bmacro then
            self:SetAttribute("wc-kind", "bstop")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", (petf or "") .. bmacro)
        elseif trad then
            self:SetAttribute("wc-kind", "tradial")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", nil)
        elseif qi then
            self:SetAttribute("wc-kind", "qitem")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "item"); self:SetAttribute("item", qi)
            local qu = self:GetAttribute("wc-qitem-u")
            if qu ~= "soft" and qu ~= "bag" then self:SetAttribute("unit", "target") end
        elseif xtxt then
            -- m240: the swap text (a harmful spell's start-attack lines first, as a fight spell's), this press only
            self:SetAttribute("wc-kind", "swap")
            if dest then self:SetAttribute("wc-at", dest) end
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", xtxt)
        elseif fight then
            self:SetAttribute("wc-kind", "fight")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", self:GetAttribute("wc-fight-type"))
            self:SetAttribute("spell", self:GetAttribute("wc-fight-spell"))
            self:SetAttribute("macrotext", self:GetAttribute("wc-fight-macro"))
        elseif fish then
            self:SetAttribute("wc-kind", "fish")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "spell")
            self:SetAttribute("spell", fish)
        elseif smart then
            -- m62: food / water (an item), a buff row's one buff (a spell on yourself), or an OR row (the app's wheel, by Hub's button)
            local st = cbuff and "spell" or self:GetAttribute("wc-smarty-t")
            self:SetAttribute("wc-kind", "smarty")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            if st == "spell" then
                self:SetAttribute("type", "spell"); self:SetAttribute("spell", smart); self:SetAttribute("unit", "player")
            elseif st == "pet" then
                -- m210: Revive Pet / Call Pet by name, no unit (neither takes one; the unit stays cleared above)
                self:SetAttribute("type", "spell"); self:SetAttribute("spell", smart)
            elseif st == "or" then
                self:SetAttribute("type", "macro"); self:SetAttribute("macrotext", "/click WowCompanionPadSmartyOr")
            elseif st == "sit" then
                -- m190: the value IS the client's own sit command (the SIT emote's first command word), set out of combat
                self:SetAttribute("type", "macro"); self:SetAttribute("macrotext", smart)
            elseif st == "manners" then
                -- m78: Manners' own lines for this press (OV.mannersPre copied them off its prompt, after its own PreClick armed them);
                -- none = nothing to cast this press (Manners says why in its chat line)
                local mt = self:GetAttribute("wc-manners-text")
                self:SetAttribute("type", mt and "macro" or nil); self:SetAttribute("macrotext", mt)
            else
                self:SetAttribute("type", "item"); self:SetAttribute("item", smart)
            end
        elseif rb then
            self:SetAttribute("wc-kind", "roombar")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", "/click " .. rb)
        elseif dest and ft and sw and mode ~= "room" then
            -- m43: the slot's fight spell (the overlay), in fights only; out of combat the button is the player's own
            self:SetAttribute("wc-kind", "slotfight")
            self:SetAttribute("wc-at", dest)
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", ft)
        elseif dest and mt and mode ~= "room" then
            self:SetAttribute("wc-kind", "slotmacro")
            self:SetAttribute("wc-at", dest)
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", (petf or "") .. mt)
        elseif dest then
            self:SetAttribute("wc-kind", "native")
            self:SetAttribute("wc-at", dest)
            self:SetAttribute("type", "macro")
            self:SetAttribute("typerelease", "macro")
            self:SetAttribute("pressAndHoldAction", true)
            -- m52 START ATTACK ON CAST: the attack lines run first, then the game's own button (its spell, rank, cooldown, hold)
            -- m165: B's Pet Follow first, then Forever's own Back (stop casting / targeting, clear the target) exactly as before
            self:SetAttribute("macrotext", (petf or "") .. (sa or "") .. "/click " .. dest .. " " .. mb .. " 1")
        elseif petf then
            -- m165: no Back button of Forever's under B (none wired): the Pet Follow alone
            self:SetAttribute("wc-kind", "petfollow")
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("type", "macro")
            self:SetAttribute("macrotext", petf)
        else
            self:SetAttribute("wc-kind", "none")
            self:SetAttribute("type", nil)
            self:SetAttribute("typerelease", nil)
        end
        -- m133 FBSNIP: the chord flip (OV.fbSnip) is put here, below
        if bkeep then
            -- m232: B's keep - the tap (its binding) waits as the press worked out; the hold (Back) is decided at the release
            self:SetAttribute("wc-hs-kind", "bcast")
            if bkeep == "party" then
                local pp = self:GetFrameRef("wc-ppad")
                self:SetAttribute("wc-hs-type", "spell"); self:SetAttribute("wc-hs-spell", bcast)
                self:SetAttribute("wc-hs-unit", (pp and pp:GetAttribute("wc-u")) or "player")
                self:SetAttribute("wc-hs-text", nil)
                self:SetAttribute("wc-hk", "/click " .. pdest .. " " .. (self:GetAttribute("wc-key") or "PAD2") .. " 1")
            else
                self:SetAttribute("wc-hs-type", "macro"); self:SetAttribute("wc-hs-text", bcast)
                self:SetAttribute("wc-hs-spell", nil); self:SetAttribute("wc-hs-unit", nil)
                self:SetAttribute("wc-hk", "/stopattack")
            end
            self:SetAttribute("wc-hs-item", nil)
            self:SetAttribute("wc-hk-b", bkeep)
            self:SetAttribute("wc-kind", "holdkeep")
            self:SetAttribute("wc-hk-t", 0)
            self:SetAttribute("wc-hk-n", nil)
            self:SetAttribute("wc-hk-d", nil)
            self:SetAttribute("type", nil)
            self:SetAttribute("macrotext", nil)
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            local ga = GetGamePadState and GetGamePadState()
            local gx = ga and ga.axes
            local arm = false
            if gx then
                for j = 1, 2 do
                    local i = (j == 1) and self:GetAttribute("wc-axl") or self:GetAttribute("wc-axr")
                    local v = i and gx[i]
                    if type(v) == "number" then
                        local x = v * 255
                        local c = floor(x + 0.5)
                        if x - c < 0.35 and c - x < 0.35 and (c == 3 or (c >= 6 and c <= 13)) then arm = true end
                    end
                end
            end
            self:SetAttribute("wc-hm", arm or nil)
            local ck = self:GetFrameRef("wc-hclk")
            if ck then ck:SetAttribute("state-wchold", "tick") end
            return false
        elseif bnow then
            -- m242: B's binding on this key-down, at once (a fight's text; Party mode's spell on the pick); its release opens the window
            self:SetAttribute("wc-kind", "bcast")
            if bnow == "party" then
                local pp = self:GetFrameRef("wc-ppad")
                self:SetAttribute("type", "spell"); self:SetAttribute("spell", bcast)
                self:SetAttribute("unit", (pp and pp:GetAttribute("wc-u")) or "player")
                self:SetAttribute("macrotext", nil)
            else
                self:SetAttribute("type", "macro"); self:SetAttribute("macrotext", bcast)
                self:SetAttribute("spell", nil); self:SetAttribute("unit", nil)
            end
            self:SetAttribute("item", nil)
            self:SetAttribute("pressAndHoldAction", nil)
            self:SetAttribute("typerelease", nil)
            self:SetAttribute("wc-dt-a", "wc-b-dt")
            return
        end
        if htxt then
    do
        local ax1, ax2 = self:GetAttribute("wc-axl"), self:GetAttribute("wc-axr")
        local gq = GetGamePadState and GetGamePadState()
        local gv = gq and gq.axes
        local w, cd = "none", nil
        if gv then
            w = ""
            for j = 1, 2 do
                local i = (j == 1) and ax1 or ax2
                local v = i and gv[i]
                local sx = "-"
                if i and type(v) ~= "number" then sx = i .. ":?" elseif i then
                    local x = v * 255
                    sx = i .. ":" .. (floor(x * 10 + 0.5) / 10)
                    local c = floor(x + 0.5)
                    if not cd and c > 0 and x - c < 0.35 and c - x < 0.35 then cd = c end
                end
                w = w .. ((j == 1) and "L" or "/R") .. sx
            end
            w = w .. "/c" .. (cd or "-") .. "/h" .. (self:GetAttribute("wc-hmc") or "-")
            if not ax1 and not ax2 then
                w = w .. "/a"
                for k = 1, 8 do
                    local v = gv[k]
                    if type(v) == "number" then w = w .. ((k > 1) and "," or "") .. (floor(v * 2550 + 0.5) / 10) end
                end
            end
        end
        self:SetAttribute("wc-ax", w)
    end
            -- m226 THE PLACE'S OWN SETTINGS (hx, WC.padMap.holdMode): its main action on the release (1) / on the press (2) / as before
            -- (0: the game's own Jump - the bare A, the top anchor's first bar - on the press, m225, every other on the release); a
            -- second action on a double tap (4); its own hold time (8 x the looks)
            -- m234: + the double tap's window in the clock's looks (64 x)
            local hm, hd, hn, hw = hx % 4, floor(hx / 4) % 2, floor(hx / 8) % 8, floor(hx / 64)
            local nat = self:GetAttribute("wc-kind") == "native"
            local onPress = hm == 2 or (hm == 0 and nat and anchor == "top" and at == 1 and self:GetAttribute("wc-pos") == 8)
            if hd == 1 then
                -- m234 THE DOUBLE TAP TIMED HERE (the user's pick 2026-12-10 "Both actions"): this key-down inside the window the same
                -- place's first press opened at its release (the hold clock shuts it) = the SECOND ACTION, on this key-down, never kept
                -- (one press, one action); the first press's own main already ran. Any other press: as below, and its release opens
                -- the window
                self:SetAttribute("wc-dt-w", (hw >= 1) and hw or 2)
                local op = self:GetAttribute("wc-dt-o")
                self:SetAttribute("wc-dt-o", nil)
                self:SetAttribute("wc-dt-t", nil)
                if op and op == htxt then
                    self:SetAttribute("wc-kind", "slothold")
                    self:SetAttribute("type", "macro")
                    self:SetAttribute("macrotext", htxt)
                    self:SetAttribute("unit", nil)
                    self:SetAttribute("pressAndHoldAction", nil)
                    self:SetAttribute("typerelease", nil)
                    return
                end
            end
            if hd == 1 and onPress then
                -- m226 DOUBLE TAP, THE MAIN ON THE PRESS: never kept - the press acts as worked out above, at once; m234: its release
                -- opens the window (the edge below this branch)
                self:SetAttribute("wc-dt-a", htxt)
                return
            end
            -- m194 THE KEEP: nothing acts on this key-down. What the press worked out waits on the button for its release; the hold
            -- clock counts from 0 (its state set to "tick" here, so the driver's next look is a change and runs its snippet)
            self:SetAttribute("wc-hs-kind", self:GetAttribute("wc-kind"))
            self:SetAttribute("wc-hs-type", self:GetAttribute("type"))
            self:SetAttribute("wc-hs-text", self:GetAttribute("macrotext"))
            self:SetAttribute("wc-hs-spell", self:GetAttribute("spell"))
            self:SetAttribute("wc-hs-item", self:GetAttribute("item"))
            self:SetAttribute("wc-hs-unit", self:GetAttribute("unit"))
            self:SetAttribute("wc-kind", "holdkeep")
            self:SetAttribute("wc-hk-t", 0)
            self:SetAttribute("wc-hk", htxt)
            self:SetAttribute("wc-hk-n", (hn >= 2) and hn or nil)              -- m226: its own hold time (none: the clock's)
            self:SetAttribute("wc-hk-d", (hd == 1) or nil)                     -- m226: a double tap kept for its main on the release
            -- m204: the launcher's armed code reached us with this key-down (the app may fire at the ring's full point: the keep word's mk)
            local ga = GetGamePadState and GetGamePadState()
            local gx = ga and ga.axes
            local arm = false
            if gx then
                for j = 1, 2 do
                    local i = (j == 1) and self:GetAttribute("wc-axl") or self:GetAttribute("wc-axr")
                    local v = i and gx[i]
                    if type(v) == "number" then
                        local x = v * 255
                        local c = floor(x + 0.5)
                        if x - c < 0.35 and c - x < 0.35 and (c == 3 or (c >= 6 and c <= 13)) then arm = true end
                    end
                end
            end
            self:SetAttribute("wc-hm", arm or nil)
            -- m226: a double tap's keep counts no looks (the launcher's code decides its release): the clock is not started for it
            if hd == 1 then return false end
            local ck = self:GetFrameRef("wc-hclk")
            if ck then ck:SetAttribute("state-wchold", "tick") end
            -- m225 JUMP ON THE PRESS (the user: "I want that button to still fire immidiatly when pressed"), m226 ANY MAIN ON THE PRESS
            -- (the place's own setting): what the press worked out acts on THIS key-down, exactly as with no hold (the game's own
            -- button: "/click <it> LeftButton 1", its up at the release); the press stays kept, so its release decides the hold as
            -- always. Any other kept press acts on nothing here
            if onPress then
                if nat then self:SetAttribute("wc-hk-j", true) end
                self:SetAttribute("wc-hk-p", true)
                return
            end
            return false
        end
    elseif self:GetAttribute("wc-kind") == "native" then
        self:SetAttribute("macrotext", "/click " .. self:GetAttribute("wc-at") .. " " .. (self:GetAttribute("wc-mb") or "LeftButton") .. " 0")
    end
]=]
-- m133: every router key-down re-decides the fight layer's chords (B's give-back, an attack's re-arm, the page under the press)
do local a, b = PRE:find("-- m133 FBSNIP: the chord flip (OV.fbSnip) is put here, below", 1, true); PRE = PRE:sub(1, a - 1) .. OV.fbSnip("nil") .. PRE:sub(b + 1) end
-- the header: owns the bindings, the fight driver that clears "given back" at each fight's start, and the secure give-back button
local GIVE = [=[
    for _, pos in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
        local b = self:GetFrameRef("wc-face-" .. pos)
        if b then b:SetAttribute("wc-given", true) end
    end
]=] .. OV.fbSnip("nil")
local REARMBODY = [=[
    for _, pos in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
        local b = self:GetFrameRef("wc-face-" .. pos)
        if b then b:SetAttribute("wc-given", nil) end
    end
]=] .. OV.fbSnip("nil")
local routerAfterClick
-- m132 / m133 the header's [combat] snippet: a fight's start clears B's give-back, then the fight layer's chords flip (OV.fbSnip: the
-- one body, here forced to the header's own state). The header's OWN override bindings, changed from secure code: allowed in fights
local ONFIGHT = [=[
    if newstate == "1" then
        for _, pos in ipairs(newtable(1, 2, 3, 4, 5, 6, 8)) do
            local b = self:GetFrameRef("wc-face-" .. pos)
            if b then b:SetAttribute("wc-given", nil) end
        end
    end
]=] .. OV.fbSnip('(newstate == "1") and 1 or 0')
local routerMacrosSoon
local function routerHeader()
    if R.hdr then return R.hdr end
    local ok = pcall(function()
        R.hdr = CreateFrame("Frame", "WowCompanionFaceRouter", UIParent, "SecureHandlerStateTemplate")
        R.hdr:SetAttribute("_onstate-wcfight", ONFIGHT)
        RegisterStateDriver(R.hdr, "wcfight", "[combat] 1; 0")
        -- m55: the shapeshift form now (0 = none), for the per-form In-combat sets; a state driver, so it follows forms in fights too
        -- m204: and the fight layer's chords re-decided for the new form (OV.fbSnip on the header's own bindings, from secure code)
        R.hdr:SetAttribute("_onstate-wcform", [=[ self:SetAttribute("wc-form", tonumber(newstate) or 0) ]=] .. OV.fbSnip("nil"))
        RegisterStateDriver(R.hdr, "wcform", "[form:1] 1; [form:2] 2; [form:3] 3; [form:4] 4; [form:5] 5; [form:6] 6; [form:7] 7; [form:8] 8; [form:9] 9; [form:10] 10; 0")
        -- SPEC item 2: a secure click on this button gives A / X / Y back IN a fight (Book's give-back cell clicks it)
        R.give = CreateFrame("Button", "WowCompanionFaceGiveBack", UIParent, "SecureHandlerClickTemplate")
        R.give:RegisterForClicks("AnyDown")
        R.give:SetAttribute("_onclick", GIVE)
        -- m21: the start-attack macros click this (in a fight too): A / X / Y re-armed
        R.rearm = CreateFrame("Button", REARM, UIParent, "SecureHandlerClickTemplate")
        R.rearm:RegisterForClicks("AnyDown", "AnyUp")
        R.rearm:SetAttribute("_onclick", REARMBODY)
        -- m133: the give-back / re-arm buttons flip the fight layer's chords too (OV.fbSnip), on the header's own bindings
        SecureHandlerSetFrameRef(R.give, "wc-hdr", R.hdr)
        SecureHandlerSetFrameRef(R.rearm, "wc-hdr", R.hdr)
        pcall(function() R.rearm:HookScript("PostClick", function() pcall(routerAfterClick, "rearm") end) end)
        -- m194 THE HOLD CLOCK (OV.hold.TICK): a state driver the game looks at every 0.2 s, in fights too
        OV.hold.ck = CreateFrame("Frame", OV.hold.CLOCK, UIParent, "SecureHandlerStateTemplate")
        OV.hold.ck:SetAttribute("_onstate-wchold", OV.hold.TICK)
        OV.hold.ck:SetAttribute("wc-hn", OV.hold.ticks())
        RegisterStateDriver(OV.hold.ck, "wchold", "idle")
    end)
    if not ok then R.hdr = nil end
    if R.hdr and routerMacrosSoon then pcall(routerMacrosSoon) end
    return R.hdr
end
-- Forever's own bars (GamepadMainActionBarFrame.PageUnit): per anchor its base bar first, then every override bar sharing that anchor
local function routerBars()
    local out = {}
    pcall(function()
        local pu = _G.GamepadMainActionBarFrame and _G.GamepadMainActionBarFrame.PageUnit
        if not pu then return end
        for key, an in pairs(ANCHORS) do
            local anchor = pu[an]
            if anchor and anchor.Bar then
                local list = { anchor.Bar }
                for _, ob in ipairs(type(pu.overrideBars) == "table" and pu.overrideBars or {}) do
                    if ob ~= anchor.Bar and T(function() return ob:GetParent() end) == anchor then list[#list + 1] = ob end
                end
                if key == "top" then
                    for _, extra in ipairs({ pu.actionBars and pu.actionBars.possessBar, pu.actionBars and pu.actionBars.stanceBar }) do
                        local dup = false
                        for _, x in ipairs(list) do if x == extra then dup = true end end
                        if extra and not dup and T(function() return extra:GetParent() end) == anchor then list[#list + 1] = extra end
                    end
                end
                out[key] = list
            end
        end
    end)
    return out
end
local function padIndex(name)
    local ok, v = pcall(function() return C_GamePad.ButtonBindingToIndex(name) end)
    v = ok and tonumber(v) or nil
    return (v and v >= 0) and math.floor(v) + 1 or nil
end
-- m204 THE FIRE'S MARK: the mapped state's axis number (1-based, as GetGamePadState's axes) of the left ([side] "l") / right ("r")
-- trigger, by the client's own axis names (C_GamePad.AxisIndexToConfigName, 0-based); nil when it has none
OV.hold.MARK_CTL = { PAD1 = 0, PAD3 = 1, PAD4 = 2, PADDUP = 3, PADDRIGHT = 4, PADDDOWN = 5, PADDLEFT = 6, PAD2 = 7 }   -- m232: B (bound)
function OV.hold.trigAxis(side)
    local gp = C_GamePad
    if type(gp) ~= "table" or type(gp.AxisIndexToConfigName) ~= "function" then return nil end
    for i = 0, 15 do
        local ok, n = pcall(gp.AxisIndexToConfigName, i)
        n = ok and TS(function() return n end) or nil
        if type(n) == "string" then
            local l = n:lower()
            if l:find("trig", 1, true) and l:sub(1, 1) == side then return i + 1 end
        end
    end
    return nil
end
-- m188: the two triggers' button numbers now, as one plain word ("11/12"; "nil" for one the game has no number for)
R.trNow = function() return tostring(padIndex("PADLTRIGGER")) .. "/" .. tostring(padIndex("PADRTRIGGER")) end
-- wire one face button to the router (out of combat): the bars' buttons for its position, the triggers' indexes, the snippet, the driver
-- Forever's buttons for one bar position (1-4 the D-pad, 5-8 the faces), per anchor, plus the triggers' indexes and the key's name
local function routerWire(b, pos, key)
    local bars = routerBars()
    b:SetAttribute("wc-pos", pos)                                      -- m55: the per-form sets are kept by position
    -- m53: the stance / form bar, marked where it is wired (the snippet counts it as the bare press on the top anchor)
    local sb = T(function() local pu = _G.GamepadMainActionBarFrame.PageUnit; return pu.actionBars and pu.actionBars.stanceBar end)
    -- m187: what each wired bar is (the press log's words, OV.pressAt): "page" (the anchor's own bar), "stance", "possess", "override"
    local pb = T(function() local pu = _G.GamepadMainActionBarFrame.PageUnit; return pu.actionBars and pu.actionBars.possessBar end)
    local kinds = {}
    for k in pairs(ANCHORS) do
        local n = 0
        kinds[k] = {}
        for i, bar in ipairs(bars[k] or {}) do
            local btn = T(function() return bar:GetActionButtonByIndex(pos) end)
            local name = btn and TS(function() return btn:GetName() end)
            if name and name ~= "" then
                n = n + 1
                kinds[k][n] = { k = (sb ~= nil and bar == sb) and "stance" or (pb ~= nil and bar == pb) and "possess"
                                    or (i == 1 and "page" or "override"), n = name }
                b:SetAttribute("wc-stance-" .. k .. "-" .. n, (sb ~= nil and bar == sb) or nil)
                pcall(SecureHandlerSetFrameRef, b, "wc-bar-" .. k .. "-" .. n, bar)
                pcall(SecureHandlerSetFrameRef, b, "wc-btn-" .. k .. "-" .. n, btn)        -- m26: its live slot (GetID)
                b:SetAttribute("wc-dest-" .. k .. "-" .. n, name)
            end
        end
        b:SetAttribute("wc-n-" .. k, n)
    end
    R.wk = R.wk or {}
    R.wk[b] = kinds                                                   -- m187: a table of ours (no attribute), read by OV.pressAt
    R.wiredAt = (R.wiredAt or 0) + 1                                  -- m187: how many wirings ran (the tests' count)
    if R.hdr then pcall(SecureHandlerSetFrameRef, b, "wc-hdr", R.hdr) end          -- m26: the slots' macro texts
    b:SetAttribute("wc-lt", padIndex("PADLTRIGGER"))
    b:SetAttribute("wc-rt", padIndex("PADRTRIGGER"))
    if OV.hold.ck then pcall(SecureHandlerSetFrameRef, b, "wc-hclk", OV.hold.ck) end     -- m194: the hold clock (a kept press counts on it)
    -- m204 THE FIRE'S MARK: the triggers' axis numbers and this button's own fire code (6 + its control; never B)
    b:SetAttribute("wc-axl", OV.hold.trigAxis("l"))
    b:SetAttribute("wc-axr", OV.hold.trigAxis("r"))
    b:SetAttribute("wc-hmc", OV.hold.MARK_CTL[key] and (6 + OV.hold.MARK_CTL[key]) or nil)
    R.trWired = R.trNow()                                             -- m188: the button numbers wired (a controller change compares)
    b:SetAttribute("wc-key", key)                                     -- the key's name: room mode sends it (Interact's contract)
end
-- m187 THE PRESS LOG'S WHERE (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button, kept saying invalid
-- target or cant cast when moving"): a routed press's layer ("bare" / "lt" / "rt" / "ltrt"), the bar it clicked ("page<N>" the
-- player's own page, "stance", "possess", "override"; "ours" = one of our own actions, "room" = a room / Party mode had it, "none") and
-- that button's slot. Our own plain words and numbers only (never a spell, macro or character name); read after the secure click
OV.LAYW = { top = "bare", left = "lt", right = "rt", bottom = "ltrt" }
OV.pressAt = function(b)
    local lay = TS(function() return b:GetAttribute("wc-lay") end)
    if not lay or not OV.LAYW[lay] then return nil end
    local kind = TS(function() return b:GetAttribute("wc-kind") end)
    local bi = TN(function() return b:GetAttribute("wc-bi") end)
    local e = bi and R.wk and R.wk[b] and R.wk[b][lay] and R.wk[b][lay][bi] or nil
    local bar
    if not bi then bar = "room"
    elseif kind == "none" then bar = "none"
    elseif kind ~= "native" and kind ~= "slotmacro" and kind ~= "slotfight" and kind ~= "slothold" then bar = "ours"      -- m188: a slotfight read that bar's slot
    else bar = e and e.k or "page" end
    if bar == "page" then
        local pg = TN(function() return _G.GamepadMainActionBarFrame.PageUnit:GetCurrentPage() end)
        bar = "page" .. tostring(pg and pg > 0 and math.floor(pg) or 1)
    end
    local slot = e and TN(function() local f = _G[e.n]; return f and (tonumber(f.action) or f:GetID()) end) or nil
    slot = (slot and slot > 0) and math.floor(slot) or nil
    -- m188 (the tester's LT / RT + face report, the user's picks 2026-11-23 "Say what was pressed"): the two triggers as the snippet read
    -- them (OV.trWord), which way the press went (OV.pathOf) and whether one of ours ran over the player's own macro on that slot
    local path = OV.pathOf(kind, bi ~= nil, slot)
    local om = (path == "slotfight" or path == "command") and slot ~= nil and readSlot(slot).kind == "macro" or nil
    return OV.LAYW[lay], bar, slot, OV.trWord(TS(function() return b:GetAttribute("wc-tr") end)), path, om
end
-- m188: the snippet's trigger word ("L1R0": held / not / "-" no button number; "none": no controller state), only those shapes
OV.trWord = function(s)
    if s == "none" then return s end
    return type(s) == "string" and s:match("^L[01%-]R[01%-]$") and s or nil
end
-- m188: the press's way - "slotfight" (an In combat entry over the slot: it wins in fights, the user's ruling 2026-11-23 "In combat
-- wins"), "slotmacro" (the slot's own macro text), "native" (the game's own button), "command" (one of DS Forever's own: an overlay
-- command's text on the slot, or our own action), "room" (a room / Party mode had it), "none"
OV.pathOf = function(kind, onBar, slot)
    if not onBar then return "room" end
    if kind == "none" or kind == nil then return "none" end
    if kind == "slotfight" or kind == "native" or kind == "slothold" then return kind end      -- m190: a hold to cast press
    if kind == "slotmacro" then return (slot and OV.at and OV.at(slot)) and "command" or "slotmacro" end
    return "command"
end
local function routerKey(pos)
    local ctx = bindCtx()
    local bind = "GAMEPADACTIONBUTTON" .. pos
    return TS(function() return GetBindingKey(bind, nil, ctx) end) or TS(function() return GetBindingKey(bind) end)
end
-- m50 THE GIVE-BACK REACHES THE D-PAD (the user on test21: "B in a fight gives back A/X/Y AND the D-pad ... until you start
-- attacking again"): the D-pad's router buttons are linked under the same "wc-face-<pos>" refs (positions 1-4) as A / X / Y (5 / 6 / 8),
-- on every secure body that gives back or re-arms (the header's fight driver, the give-back and re-arm buttons, B, every router button),
-- whose loops walk 1-4 and 5 / 6 / 8. Out of combat only (refs cannot change in a fight).
R.linkAll = function()
    if inCombat() then return end
    local all = {}
    for p, o in pairs(face.buttons) do all[p] = o end
    for i = 1, 4 do if R.dbtn and R.dbtn[i] then all[i] = R.dbtn[i] end end
    local holders = { R.hdr, R.give, R.rearm, R.bbtn }
    for _, o in pairs(all) do holders[#holders + 1] = o end
    for _, h in pairs(holders) do
        if h then for p, o in pairs(all) do pcall(SecureHandlerSetFrameRef, h, "wc-face-" .. p, o) end end
    end
    if OV.pm and OV.pm.link then pcall(OV.pm.link) end            -- m77: Party mode's pad and flips refer to every router button
    -- m194: the hold clock counts on the router's buttons by position (B never keeps a press: not given to it)
    if OV.hold.ck then
        for p, o in pairs(all) do
            if p ~= 7 then pcall(SecureHandlerSetFrameRef, OV.hold.ck, "wc-hb-" .. p, o) end
            pcall(SecureHandlerSetFrameRef, o, "wc-hclk", OV.hold.ck)
        end
        -- m232: B keeps a press only while it is bound (in a fight / Party mode): counted on the clock as any kept press
        if R.bbtn then
            pcall(SecureHandlerSetFrameRef, OV.hold.ck, "wc-hb-7", R.bbtn)
            pcall(SecureHandlerSetFrameRef, R.bbtn, "wc-hclk", OV.hold.ck)
        end
    end
end
local function routerSetup(b, pos)
    if inCombat() or not b then return false end
    local hdr = routerHeader()
    if not hdr then return false end
    R.keys[pos] = R.keys[pos] or routerKey(pos)
    routerWire(b, pos, R.keys[pos])
    -- the safe default before any press (were the snippet never to run): Forever's own button, a tap
    local d = b:GetAttribute("wc-dest-top-1")
    if not R.wrapped[pos] then
        b:SetAttribute("type", d and "macro" or nil)
        b:SetAttribute("macrotext", d and ("/click " .. d .. " LeftButton 1\n/click " .. d .. " LeftButton 0") or nil)
    end
    if not R.wrapped[pos] and pcall(SecureHandlerWrapScript, b, "OnClick", hdr, PRE) then R.wrapped[pos] = true end
    if not R.driven[pos] and pcall(RegisterAttributeDriver, b, "wc-state", "[combat] fight; idle") then R.driven[pos] = true end
    pcall(SecureHandlerSetFrameRef, hdr, "wc-face-" .. pos, b)
    pcall(SecureHandlerSetFrameRef, R.give, "wc-face-" .. pos, b)
    pcall(SecureHandlerSetFrameRef, R.rearm, "wc-face-" .. pos, b)
    b:SetAttribute("wc-interact", pos == 5 or nil)                    -- X = Forever's Interact With Target (on an enemy: an attack)
    if pos == 5 then b:SetAttribute("wc-fish", OV.fish and OV.fish.n or nil) end      -- m59: Fishing while a pole is in the main hand
    if pos == 6 then b:SetAttribute("wc-smarty", OV.smartVal); b:SetAttribute("wc-smarty-t", OV.smartTyp) end   -- m61 / m62: Smart Y
    if pos == 6 then b:SetAttribute("wc-smarty-cb", OV.combatBuff) end                                             -- m93: in a fight
    if pos == 6 then b:SetAttribute("wc-qitem", OV.qiVal); b:SetAttribute("wc-qitem-u", OV.qiUnit) end             -- m74: the quest item
    for p, o in pairs(face.buttons) do
        pcall(SecureHandlerSetFrameRef, b, "wc-face-" .. p, o)
        pcall(SecureHandlerSetFrameRef, o, "wc-face-" .. pos, b)
    end
    if R.bbtn then pcall(SecureHandlerSetFrameRef, R.bbtn, "wc-face-" .. pos, b) end
    pcall(R.linkAll)                                                -- m50
    return R.wrapped[pos] and R.driven[pos] and d ~= nil
end
-- m21: B (PAD2) through the router too, while it routes a face: its own secure button (no fight spell; role "back"), Forever's Back
-- (the bar's button 7) on a bare press, the layer's button 7 with a trigger. Same snippet, same stepping aside as A / X / Y.
-- m22: B (role "back") and the D-pad (role "dpad", Interact's room step: the D-pad is the room's cursor in a fight) on one maker. Same
-- snippet: Forever's own button for the position (layers included), never a fight spell; room mode delivers the key to wc-room-dest.
local function routerMake(pos, name, role, why)
    if inCombat() then return nil end
    local hdr = routerHeader()
    if not hdr then return nil end
    local made = nil
    local ok = pcall(function()
        local b = CreateFrame("Button", name, UIParent, "SecureActionButtonTemplate")
        b:RegisterForClicks("AnyUp", "AnyDown")
        b:SetAttribute("wc-role", role)
        R.keys[pos] = R.keys[pos] or routerKey(pos)
        routerWire(b, pos, R.keys[pos])
        local d = b:GetAttribute("wc-dest-top-1")
        b:SetAttribute("type", d and "macro" or nil)
        b:SetAttribute("macrotext", d and ("/click " .. d .. " LeftButton 1\n/click " .. d .. " LeftButton 0") or nil)
        SecureHandlerWrapScript(b, "OnClick", hdr, PRE)
        RegisterAttributeDriver(b, "wc-state", "[combat] fight; idle")
        for p, o in pairs(face.buttons) do SecureHandlerSetFrameRef(b, "wc-face-" .. p, o) end
        -- the post-click: B's padmap at once (why); m26: a press that REACHES B or the D-pad says where it went (as A / X / Y do)
        b:HookScript("PostClick", function(_, _, edge)
            if why then pcall(routerAfterClick, why) end
            -- m194: the press that acted now - a key-down, or a kept press's release (its tap or its hold); m199: a kept key-down says
            -- only the keep word (the launcher's fire at the fill), nothing else
            local okE, down, hk = pcall(OV.hold.edge, b, edge)
            if not okE then down, hk = edge, nil end
            if hk == "keep" then pcall(OV.hold.keepSay, b, pos) return end
            local hx = (hk == "rel") and OV.hold.relSafe(pos, b) or nil   -- m199: the looks counted, the need, the slack
            pcall(function()
                local lay, bar, slot, tr, path, om = nil, nil, nil, nil, nil, nil
                if down then lay, bar, slot, tr, path, om = OV.pressAt(b) end   -- m187: the layer, the bar, the slot; m188: tr / path / om
                WC.send(WC.encode({ type = "facecast", v = PV, pos = pos, down = down and true or nil, fight = inCombat() or nil, hk = hk,
                                    kind = TS(function() return b:GetAttribute("wc-kind") end),
                                    at = TS(function() return b:GetAttribute("wc-at") end), holder = capHolder(),
                                    pf = (down and TB(function() return b:GetAttribute("wc-pf") end)) or nil,     -- m165
                                    lay = lay, bar = bar, slot = slot, tr = tr, path = path, om = om,
                                    hn = hx and hx.hn, need = hx and hx.need, sl = hx and hx.sl,
                                    ax = (down or hk == "rel") and TS(function() return b:GetAttribute("wc-ax") end) or nil }))   -- m233
            end)
            -- m206: a kept press's release that ran the tap: the top bar's casting look from the fill goes quietly
            if hk == "rel" and TS(function() return b:GetAttribute("wc-kind") end) ~= "slothold" and type(WC.holdTapped) == "function" then pcall(WC.holdTapped, pos) end
            -- m190: a hold spell ran (the top bar's flash). m199 (the fix pass): AFTER the press's own word - the fired hold's first
            -- holdcast words (q / gcd, said in this click) follow its rel word, so the app has the takeover that word starts when they come
            -- (a release before the fire point: the rel word starts it; before, Home dropped a queued Raptor Strike's q)
            if down then pcall(OV.hold.fired, b, pos) end
        end)
        -- m199: when the clock's count on this button reaches its need (the rel word's slack; insecure, read only, our own button)
        pcall(function() b:HookScript("OnAttributeChanged", function(_, name, value) if name == "wc-hk-t" then pcall(OV.hold.looked, pos, value) end end) end)   -- m232: B too (bound)
        made = b
    end)
    return ok and made or nil
end
local function routerB()
    if not R.bbtn then R.bbtn = routerMake(7, "WowCompanionFaceB", "back", "b-giveback"); pcall(R.linkAll) end
    return R.bbtn
end
local function routerD()
    local made = false
    for i = 1, 4 do
        if not R.dbtn[i] then R.dbtn[i] = routerMake(i, "WowCompanionFaceD" .. i, "dpad", nil); made = made or R.dbtn[i] ~= nil end
    end
    if made then pcall(R.linkAll) end                               -- m50
end
local function bKey() R.keys[7] = R.keys[7] or routerKey(7); return R.keys[7] end
-- m165 B: PET FOLLOW (the user, 2026-11-16: "I want a pet class specific option where pressing B in the out of combat home menu basically
-- stops the pet attacking"; the picks: the game's own Pet Follow - it stops attacking, comes back, keeps its stance - a Settings row,
-- Controller tab, on by default for a pet class, hidden for the others, per character). WHAT B DOES THERE TODAY (read in this client's
-- blizzard_gamepadactionbars SetupNonBindableBack): Forever's own Back - SpellStopCasting, else SpellStopTargeting, else ClearTarget - the
-- game's own binding, or the router's B (m21) while it routes a face. That stays exactly as it is; Pet Follow comes first on the same press.
-- THE ROUTE: the router's own B button (WowCompanionFaceB, a SecureActionButton of ours, bound with SetOverrideBindingClick on our header
-- out of combat, never saved) carries B while all of these hold: the app's word "on" (its setting for this character AND Home with
-- nothing of its own open: a module full screen, the buff list, the report's notice - padtab 39 then 36 / 37, Book b66; in memory only:
-- off until the app says it, so a game with no app is untouched), a pet class, a pet out and alive, nothing of ours holding and no game
-- window (the router's aside: a room, a wheel, a pop-up), and no fight. Its snippet (PRE, m165 above) adds the game's own /petfollow (the
-- secure slash command: PetFollow) only for a bare B on the rest layout with a live pet ([@pet,exists,nodead])
-- that is at something ([@pettarget,exists,nodead], m165 REVIEW: a following / parked pet is left alone);
-- while the fight layout shows, B's rules are the fight's (m21 / m99 / m136) as today. m171 (the user, 2026-11-17): the rest layout is
-- OUR "Out of combat" rule (no fight switch, or the bars given back by B), whatever the game's combat says: in a fight B is carried from
-- its start (as every key), "wc-petf" stays armed from the last bind out of combat, so the B after the give-back runs Pet Follow too.
-- m173 (the user, 2026-11-17: "One B does both"): with pet recall on ("wc-petf" / "wc-prc") the give-back B itself runs Pet Follow first.
-- Nothing saved, no macro, no CVar; nothing set in the lockdown.
-- m174 PET RECALL ONLY (the user, 2026-11-18: "remove the pet smart attack"): the app's one "B: pet recall" setting. The word (Book
-- b68): padtab 39 then 36 = off, 37 = on with Home free for B (the rest layout's pet follow and the give-back's), 0 = on with Home busy
-- (a module, the buff list, the notice: B is Home's own then - only the fight's give-back B recalls). `told` = pet recall on, `bfree` =
-- B may carry Pet Follow on the rest layout. (m172's attack half, the pet sent at your target, is gone.)
OV.pf = { told = nil, bfree = nil }
-- a pet class: a Hunter / a Warlock / a Death Knight (PET_CLASSES, the same classes the pet commands are offered to). m165 REVIEW: a pet
-- bar seen this session (HasPetUI) no longer counts - a Priest's Mind Control made the row show, on by default, for a class that is not
-- a pet class ("a pet class specific option"); plain reads only
function OV.pf.cls()
    local c = playerClass()
    return (c and PET_CLASSES[c]) and true or false
end
-- a pet out and alive (plain reads only; a secret answer counts as none)
function OV.pf.pet()
    if TB(function() return UnitExists("pet") end) ~= true then return false end
    return TB(function() return UnitIsDead("pet") end) ~= true
end
-- the router carries B for it now (out of combat: routerBind's own rule)
function OV.pf.want() return OV.pf.told == true and OV.pf.bfree == true and OV.pf.cls() == true and OV.pf.pet() end
-- the padmap's `pf`: on = the app's word (pet recall on), bf = with Home free for B, cls = the row is offered, pet = a live pet out,
-- b = B carried for it now (m174: no `sp` - the attack half is gone)
function OV.pf.doc()
    return { on = OV.pf.told == true or nil, bf = (OV.pf.told == true and OV.pf.bfree == true) or nil, cls = OV.pf.cls() or nil,
             pet = OV.pf.pet() or nil, b = R.pfb or nil }
end
-- routerCheck: the want moved since the last bind (a pet summoned / dismissed / dead), or B carried for it was taken back
function OV.pf.lost()
    local w = OV.pf.want()
    if w ~= (R.pfw == true) then return true end
    return w and R.pfb ~= nil and R.bbtn ~= nil and R.bkey ~= nil
        and TS(function() return GetBindingAction(R.bkey, true) end) ~= ("CLICK " .. R.bbtn:GetName() .. ":LeftButton") or false
end
-- m37 START ON PLAIN HOME (Home's ask 2026-10-08, the user's sign-off of the RADIAL PAUSE MENU, wow-companion-pulse/RADIAL_PAUSE_MENU.md):
-- the game's Start (the key of its OPENRADIAL binding, PADFORWARD) -> Hub's plain button WowCompanionPadPause (barcmd "pause": Home opens
-- OUR wheel; the game's GamepadRadial stays shut). Bound as the D-pad layout is: while nothing holds and no game window is open, out of
-- combat, carried at a fight's start; a guest that holds keeps Start (the router is aside, as today).
-- m38 (the user 2026-10-08, Q7 "(a) Follow toolbar switch") bound it ONLY while the DS WoW toolbar was on; m186 (issue 588, the user's
-- ruling 2026-11-23, reversing Q7): the toolbar's switch no longer decides - Start is ours on or off, by R.startWanted's rules alone
-- (the "Start over game windows" setting, the Game Menu, the game's radial, a guest), and menuArm arms either way.
-- THE GAME MENU, THE SECURE WAY (the pause row's column 10, Radial.lua): menuArm() points Start at the game's own TOGGLEGAMEMENU binding for
-- ONE press (until the Game Menu shows, or MENU_S pass): the hardware press runs Blizzard's own binding, nothing of Blizzard's is called
-- from here. Out of combat only (a binding change).
local PAUSE_BTN, MENU_S = "WowCompanionPadPause", 8
local function startKey()
    local ctx = bindCtx()
    return TS(function() return GetBindingKey("OPENRADIAL", nil, ctx) end) or TS(function() return GetBindingKey("OPENRADIAL") end)
        or "PADFORWARD"
end
local function routerStart()
    if R.sbtn or inCombat() then return R.sbtn end
    pcall(function()
        local b = CreateFrame("Button", "WowCompanionFaceStart", UIParent, "SecureActionButtonTemplate")
        b:RegisterForClicks("AnyUp", "AnyDown")                 -- the secure template acts on ONE edge (the key-down, ActionButtonUseKeyDown)
        b:SetAttribute("type", "macro")
        b:SetAttribute("macrotext", "/click " .. PAUSE_BTN)
        R.sbtn = b
    end)
    return R.sbtn
end
local function menuArmed() return R.menuAt ~= nil and GetTime() - R.menuAt <= MENU_S end
-- every router button (Interact's contract: stable names, made at login, never destroyed)
local routerAll
-- the fight state set directly (out of combat / before the lockdown only): Interact measured that [combat] state-driver SNIPPETS never
-- run on this client; the attribute driver stays as a second source
local function routerState(v)
    if inCombat() then return false end
    for _, x in ipairs(routerAll()) do x.b:SetAttribute("wc-state", v) end
    return true
end
routerAll = function()
    local out = {}
    for pos, b in pairs(face.buttons) do out[#out + 1] = { pos = pos, b = b } end
    if R.bbtn then out[#out + 1] = { pos = 7, b = R.bbtn } end
    for i = 1, 4 do if R.dbtn[i] then out[#out + 1] = { pos = i, b = R.dbtn[i] } end end
    return out
end

-- a game window is open (its own controller navigation needs A / X / Y): the controller manager's open frames, the UI panels, the
-- dialogs and boxes that answer with A / B
local WINDOWS = { "LootFrame", "GossipFrame", "QuestFrame", "MerchantFrame", "TaxiFrame", "BankFrame", "MailFrame", "TradeFrame",
                  "ClassTrainerFrame", "GameMenuFrame", "StaticPopup1", "StaticPopup2", "StaticPopup3", "StaticPopup4",
                  "ReadyCheckFrame", "GroupLootFrame1", "GamepadRadial" }
-- m132: `skip` = a set of names (WINDOWS' own) that do not count, also as a managed frame (Party mode's prompts: PM.PROMPTS)
local function windowOpen(skip)
    local hit = nil
    pcall(function()
        local m = _G.GamepadMode and _G.GamepadMode.FrameControlsManager
        local skipF = {}
        for name in pairs(skip or {}) do if type(_G[name]) == "table" then skipF[_G[name]] = true end end
        for _, f in ipairs(m and type(m.shownFrames) == "table" and m.shownFrames or {}) do
            if not skipF[f] and TB(function() return f:IsShown() end) then hit = "managed"; return end
        end
        for _, slot in ipairs({ "left", "center", "right", "doublewide", "fullscreen" }) do
            local pnl = T(function() return GetUIPanel(slot) end)
            if pnl and TB(function() return pnl:IsShown() end) then hit = "panel"; return end
        end
        for _, name in ipairs(WINDOWS) do
            local f = _G[name]
            if not (skip and skip[name]) and type(f) == "table" and TB(function() return f:IsShown() end) then hit = name; return end
        end
    end)
    return hit
end
local function roomHolder()
    local ok, st = pcall(function() return WC.capture.state() end)
    return ok and type(st) == "table" and st.holder or nil
end
-- m43 (Home's ask, the user's ruling 2026-10-09: "Start opens the pause wheel from every room"): a ROOM holding keeps Start ours (the app
-- opens the wheel over the room; the binding keeps the game's own radial shut). Quests' generic GUESTS ("pad:..." holders: the wheels,
-- the map module, chat) bind Start themselves (q35): they keep it.
-- m134: the game menu is open (the one window that keeps the game's pad at a fight's start: the user, 2026-11-11)
function R.menuOpen() return TB(function() return _G.GameMenuFrame:IsShown() end) == true end
-- m136 (combat_nav Step 5b): the game windows a bare B may close at a fight's start (WINDOWS less the prompts, which the bottom screen
-- answers, the game menu, which keeps the game's pad, and the game's radial); a NAMED close button only (the snippet /clicks it)
R.PULL_SKIP = { GameMenuFrame = true, StaticPopup1 = true, StaticPopup2 = true, StaticPopup3 = true, StaticPopup4 = true,
                ReadyCheckFrame = true, GroupLootFrame1 = true, GamepadRadial = true }
function R.closeName(f, name)
    for _, get in ipairs({ function() return f.CloseButton end, function() return f.ClosePanelButton end,
                           function() return f.BorderFrame and f.BorderFrame.CloseButton end, function() return _G[name .. "CloseButton"] end }) do
        local b = T(get)
        local n = type(b) == "table" and TS(function() return b:GetName() end)
        if n and _G[n] == b then return n end
    end
end
function R.startInRoom(h) return type(h) == "string" and h:find("^pad:") == nil end
-- m160 (the user relaying a player, 2026-11-13: "the pause radial is appearing on the top and bottom"): Start over a GAME WINDOW (the
-- router aside for it, no room holding) is ours too, so the game's own radial never opens beside Home's; the Game Menu and the game's
-- own radial keep Start the game's (its own close / toggle), and a guest ("pad:...") binds Start itself (q35). `aside` / `holder` as
-- routerBind's; returns the reason it is NOT wanted (nil = wanted)
function R.radialOpen() return TB(function() return _G.GamepadRadial:IsShown() end) == true end
function R.startWhyNot(aside, holder)
    if not aside then return nil end
    if R.startInRoom(holder) then return nil end
    if type(holder) == "string" then return "guest" end
    if R.menuOpen() then return "menu" end
    if R.radialOpen() then return "radial" end
    -- m161 (the user: "Make it a setting toggle defaulted to our wheel"): Game's wheel = a game window with no room holding is the game's
    if R.startGame() then return "window" end
    return nil
end
-- m161: the app's "Pause menu: over game windows" = "Game's wheel" (account-wide, the app tells it at every connect and change)
function R.startGame()
    local db = _G.WowCompanionSpellsDB
    return type(db) == "table" and db.startOver == "game"
end
function R.startWanted(aside, holder) return R.startWhyNot(aside, holder) == nil end
local function routerAct(name) return "CLICK " .. name .. ":LeftButton" end
-- m26: every action slot holding a NAMED macro -> its text, as header attributes "wc-mt-<slot>" (the snippet runs it instead of a /click
-- of Forever's button). Out of combat only; a slot changed in a fight is read again when it ends. A macro whose name cannot be read (a link
-- to a deleted macro reads as macro id 0) gets nothing: the press stays a /click, as before.
R.mt = {}
R.ft = {}                                                           -- m43: the fight spells' texts set on the header
-- m218 (issue 657): the 360-slot walk's answer (slot -> its named macro's text) is KEPT (R.mtScan) and walked again only when the game said
-- a slot or a macro changed (ACTIONBAR_SLOT_CHANGED / UPDATE_MACROS / PLAYER_ENTERING_WORLD clear R.mtClean, PadMap's event handler) -
-- and only by the fight's-start call ([kept] = true); every other call walks as before and refreshes it (routerMacrosSoon keeps it current
-- out of combat). Every attribute below is still compared and set in the pull frame, before the lockdown, exactly as before
local function routerMacros(kept)
    if inCombat() then return false end
    local hdr = R.hdr
    if not hdr then return false end
    local want = {}
    if not (kept == true and R.mtClean and R.mtScan) then
        local scan = {}
        for slot = 1, LAST_ACTION_SLOT do
            local ok, kind = CALL(function() return GetActionInfo(slot) end)
            if ok and kind == "macro" then
                local mname = TS(function() return GetActionText(slot) end)
                local mi = mname and TN(function() return GetMacroIndexByName(mname) end)
                if mi and mi > 0 then
                    local okm, n, _, body = CALL(function() return GetMacroInfo(mi) end)
                    if okm and n == mname and WC.isPlain(body) and type(body) == "string" and body ~= "" and #body <= 1023 then scan[slot] = body end
                end
            end
        end
        R.mtScan, R.mtClean = scan, true
        R.mtWalks = (R.mtWalks or 0) + 1
    end
    for slot, body in pairs(R.mtScan) do want[slot] = body end
    -- m41: the overlay's command on a slot (its text, run by the router's snippet); it wins over the slot's own macro
    for slot, e in pairs(OV.db()) do
        local c = type(e) == "table" and OV.byKey(e.k)
        if c and type(slot) == "number" then want[slot] = c.body end
    end
    local changed = false
    for slot in pairs(R.mt) do
        if want[slot] == nil then pcall(function() hdr:SetAttribute("wc-mt-" .. slot, nil) end); R.mt[slot] = nil; changed = true end
    end
    for slot, body in pairs(want) do
        if R.mt[slot] ~= body then pcall(function() hdr:SetAttribute("wc-mt-" .. slot, body) end); R.mt[slot] = body; changed = true end
    end
    -- m43: the fight spells' texts ("wc-ft-<slot>"), while Combat controls are on; m52: a harmful one starts the attack too (the switch on)
    local saOn = attackOn()
    local wantF = {}
    if combatOn() then
        for slot, e in pairs(OV.ftdb()) do
            -- m132: the fight layer's command / item / mount texts too (a binding has none: the header's chord flip, OV.fbPlan)
            local body = type(slot) == "number" and type(e) == "table" and type(e.n) == "string" and OV.ftBody(e, saOn) or nil
            if body and #body <= 1023 then wantF[slot] = body end
        end
    end
    -- m52 START ATTACK ON CAST AS THE OVERLAY (f-start-attack-overlay, the user 2026-10-13: "investigated and solved for", the no-trace
    -- ruling kept): every slot the setting covers that holds a plain HARMFUL spell -> "wc-sa-<slot>" = the attack lines; the router's
    -- snippet runs them before its /click of the game's own button. Nothing on the bar changes: off = the attribute is gone
    local wantS, posS = {}, {}
    if saOn then
        local saForms = OV.forms()                                      -- m249: one read of the forms for the whole build
        for page = 1, PAGES do
            for set = 1, SETS do
                for pos = 1, POSITIONS do
                    local sl = not fixed(set, pos) and storage(page, set, pos)
                    if sl and wantS[sl] == nil then
                        local now = readSlot(sl)
                        -- m249: under the spell's stance condition; a stance the character lacks = no lines (the slot is the game's own)
                        if now.kind == "spell" and now.id and not now.pet and harmful(now.id) then
                            local lines = OV.saLines(now.id, saForms)
                            if lines ~= "" then wantS[sl] = lines; posS[pos] = true end
                        end   -- m163
                    end
                end
            end
        end
    end
    R.sa = R.sa or {}
    for slot in pairs(R.sa) do
        if wantS[slot] == nil then pcall(function() hdr:SetAttribute("wc-sa-" .. slot, nil) end); R.sa[slot] = nil; changed = true end
    end
    for slot, body in pairs(wantS) do
        if R.sa[slot] ~= body then pcall(function() hdr:SetAttribute("wc-sa-" .. slot, body) end); R.sa[slot] = body; changed = true end
    end
    -- the router owns those positions' keys out of combat too (the overlay's keys, below): a change binds again
    local was, now = R.saPos or {}, posS
    for k in pairs(was) do if not now[k] then OV.rebind = true end end
    for k in pairs(now) do if not was[k] then OV.rebind = true end end
    R.saPos = posS
    -- m55: the forms' own In-combat spells ("wc-ff-<form index>-<pos>") and the caster's D-pad ones for a form without its own
    -- ("wc-ffc-<pos>": the bare set's slots on the page in use); the index is the form's NOW, so a newly learned form re-sends them
    local wantFF = {}
    if combatOn() then
        local idx = {}
        for _, fo in ipairs(OV.forms()) do idx[fo.id] = fo.x end
        for fid, t in pairs(OV.ffdb()) do
            if idx[fid] and type(t) == "table" then
                for pos, e in pairs(t) do
                    -- m141: a form's whole-button thing too (its fight text, OV.ftBody)
                    local body = type(pos) == "number" and type(e) == "table" and type(e.n) == "string" and OV.ftBody(e, saOn) or nil
                    if body and #body <= 1023 then wantFF["wc-ff-" .. idx[fid] .. "-" .. pos] = body end
                end
            end
        end
        local pg = gamePage()
        for pos = 1, 4 do
            local sl = not fixed(1, pos) and storage(pg, 1, pos)
            if sl and wantF[sl] then wantFF["wc-ffc-" .. pos] = wantF[sl] end
        end
    end
    -- m207 (the 1.0.40 report: starting the attack with X switched X / Y and Home's D-pad picture, but the D-pad still cast its Out of
    -- combat spell until the game's fight began): a D-pad position (1-4, any page / set) with an In-combat spell of ours, or a form's own
    -- one there, is the router's on its bare key out of combat too (the overlay's keys, routerBind's m41 own-set), so the router's snippet
    -- switches it on the attack's start ("wc-pre") exactly as A / X / Y; with no attack it runs the game's own button. Bound out of combat only
    local posF = {}
    if combatOn() then
        for page = 1, PAGES do
            for set = 1, SETS do
                for pos = 1, 4 do
                    local sl = storage(page, set, pos)
                    if sl and wantF[sl] then posF[pos] = true end
                end
            end
        end
        for k in pairs(wantFF) do
            local fk = tonumber(k:match("^wc%-ff%-%d+%-(%d+)$") or k:match("^wc%-ffc%-(%d+)$"))
            local _, fp = OV.ffPos(fk)
            if fp and fp >= 1 and fp <= 4 then posF[fp] = true end
        end
    end
    local fwas = R.ftPos or {}
    for k in pairs(fwas) do if not posF[k] then OV.rebind = true end end
    for k in pairs(posF) do if not fwas[k] then OV.rebind = true end end
    R.ftPos = posF
    R.ff = R.ff or {}
    for k in pairs(R.ff) do
        if wantFF[k] == nil then pcall(function() hdr:SetAttribute(k, nil) end); R.ff[k] = nil; changed = true end
    end
    for k, body in pairs(wantFF) do
        if R.ff[k] ~= body then pcall(function() hdr:SetAttribute(k, body) end); R.ff[k] = body; changed = true end
    end
    for slot in pairs(R.ft) do
        if wantF[slot] == nil then pcall(function() hdr:SetAttribute("wc-ft-" .. slot, nil) end); R.ft[slot] = nil; changed = true end
    end
    for slot, body in pairs(wantF) do
        if R.ft[slot] ~= body then pcall(function() hdr:SetAttribute("wc-ft-" .. slot, body) end); R.ft[slot] = body; changed = true end
    end
    -- m190 HOLD TO CAST: the hold texts ("wc-ht-<slot>", a base face's "wc-hf-<pos>"), only while the probe said the marker works
    -- m190 PER TAB: Out of combat's "wc-ht-<slot>" / "wc-hf-<pos>", In combat's "wc-htc-<slot>" / "wc-hfc-<pos>" (with Combat controls
    -- on: "wc-hcc", the snippet's switch, as the fight spells are armed only then)
    local wantH = {}
    if OV.hold.usable() then
        for _, tab in ipairs(OV.hold.TABS) do
            local sfx = tab == "combat" and "c" or ""
            if tab ~= "combat" or combatOn() then
                for k, e in pairs(OV.hold.db(false, tab)) do
                    local body = OV.hold.at(k, tab) and OV.hold.body(e) or nil
                    if body and #body <= 1023 then
                        -- m226: the place's own settings beside its text ("wc-htx-<slot>" / "wc-hfx-<pos>"; none = as before)
                        local x = OV.hold.routerCode(e)                 -- m234: + the double tap's window looks
                        if type(k) == "number" then
                            wantH["wc-ht" .. sfx .. "-" .. k] = body
                            if x ~= 0 then wantH["wc-htx" .. sfx .. "-" .. k] = x end
                        elseif type(k) == "string" and k:match("^f[5-8]$") then
                            wantH["wc-hf" .. sfx .. "-" .. k:sub(2)] = body
                            if x ~= 0 then wantH["wc-hfx" .. sfx .. "-" .. k:sub(2)] = x end
                        end
                    end
                end
            end
        end
        if combatOn() then wantH["wc-hcc"] = true end
    end
    -- m232 B BOUND IN A FIGHT: the bare B's In combat binding (faceBy[7], any kind but a game binding) as the router runs it; with
    -- Combat controls on ("wc-hcc", the same switch: set for it too)
    local bb = combatOn() and OV.bBody() or nil
    if bb then wantH["wc-bbf"] = bb; wantH["wc-hcc"] = true end
    -- m242: B's Back on a double tap - its window in the hold clock's looks (1-5; none = a Hold, as before), for fights and Party mode
    local bdl = OV.bdt.looks()
    if bdl then wantH["wc-bdt"] = bdl end
    R.ht = R.ht or {}
    for k in pairs(R.ht) do
        if wantH[k] == nil then pcall(function() hdr:SetAttribute(k, nil) end); R.ht[k] = nil; changed = true end
    end
    for k, body in pairs(wantH) do
        if R.ht[k] ~= body then pcall(function() hdr:SetAttribute(k, body) end); R.ht[k] = body; changed = true end
    end
    -- m240 THE MELEE / RANGE SWAP: the swap texts (In combat's "wc-xtc-<slot>", a base face's "wc-xfc-<pos>", with Combat controls on:
    -- the holds' switch "wc-hcc", set above whenever they are; Out of combat's tab has none: IN COMBAT ONLY), only while the swap is on for this character
    -- (OV.ms.live: its way round not Off, not stood down; m241: OV.ms.armed, below); the rule beside them is OV.ms.rule's
    -- m241 (the 1667 third review: gated on live, a pull inside the 0.3 s before OV.ms.arm ran after an off / a stand-down - the main
    -- frame's routerMacros at PLAYER_REGEN_DISABLED - took the texts away under a rule still up, so /wcms on in that fight said "on",
    -- wrote "2" and told Home on while no press could swap): gated on OV.ms.armed, the state the rule follows, so both change together
    -- (OV.ms.arm); quiet with the rule up, the held "0" keeps the press normal (OV.ms.hush)
    local wantX = {}
    if OV.ms and OV.ms.armed then
        for _, tab in ipairs(OV.hold.TABS) do
            local sfx = tab == "combat" and "c" or ""
            if tab ~= "combat" or combatOn() then
                for k, e in pairs(OV.ms.db(false, tab)) do
                    local body = OV.ms.at(k, tab) and OV.ms.body(e) or nil
                    if body and #body <= 1023 then
                        if type(k) == "number" then wantX["wc-xt" .. sfx .. "-" .. k] = body
                        elseif type(k) == "string" and k:match("^f[568]$") then wantX["wc-xf" .. sfx .. "-" .. k:sub(2)] = body end
                    end
                end
                -- m241: none now (OV.ms.hdb inert). The Melee holds ("wc-ht<c>m-<slot>" / "wc-hf<c>m-<pos>", their settings "wc-htx<c>m-" / "wc-hfx<c>m-"): the
                -- router asks them first while the swap is live, else the place's own hold; only while the hold marker works (as holds)
                for k, e in pairs(OV.hold.usable() and OV.ms.hdb(false, tab) or {}) do
                    local body = OV.ms.hat(k, tab) and OV.hold.body(e) or nil
                    if body and #body <= 1023 then
                        local x = OV.hold.routerCode(e)
                        if type(k) == "number" then
                            wantX["wc-ht" .. sfx .. "m-" .. k] = body
                            if x ~= 0 then wantX["wc-htx" .. sfx .. "m-" .. k] = x end
                        elseif type(k) == "string" and k:match("^f[568]$") then
                            wantX["wc-hf" .. sfx .. "m-" .. k:sub(2)] = body
                            if x ~= 0 then wantX["wc-hfx" .. sfx .. "m-" .. k:sub(2)] = x end
                        end
                    end
                end
            end
        end
    end
    R.xt = R.xt or {}
    for k in pairs(R.xt) do
        if wantX[k] == nil then pcall(function() hdr:SetAttribute(k, nil) end); R.xt[k] = nil; changed = true end
    end
    for k, body in pairs(wantX) do
        if R.xt[k] ~= body then pcall(function() hdr:SetAttribute(k, body) end); R.xt[k] = body; changed = true end
    end
    return changed
end
local mtQueued = false
routerMacrosSoon = function()
    if mtQueued then return end
    mtQueued = true
    C_Timer.After(0.3, function() mtQueued = false; pcall(routerMacros); pcall(OV.faceMacFix) end)   -- m229: the faces' macro texts too
end
-- m34 the key a binding takes for set / pos: the game's own key for that place (GAMEPADACTIONBUTTONn), with ZL: "SHIFT-" + it
local function bindChord(set, pos)
    if BINDS.STICK[pos] then return set == 2 and ("SHIFT-" .. BINDS.STICK[pos]) or BINDS.STICK[pos] end     -- m150: the stick's own key
    local key = R.keys[pos] or routerKey(pos)
    if not key then return nil end
    R.keys[pos] = key
    return set == 2 and ("SHIFT-" .. key) or key
end
-- the bindings that can be bound now: chord -> binding (the D-pad's with no trigger give way to the DS toolbar)
local function bindPlan()
    local out = {}
    for at, k in pairs(bindStore()) do
        local set, pos = at:match("^(%d):(%d+)$")                       -- m150: "1:9" / "2:10" (the sticks)
        set, pos = tonumber(set), tonumber(pos)
        if set and pos and bindByKey(k) and bindAllowed(set, pos) then
            local chord = bindChord(set, pos)
            if chord and not (BINDS.STICK[pos] and OV.stk.taken[chord]) then out[chord] = k end
        end
    end
    -- m157: a stick's spell / command / item / mount: the chord clicks the stick's own button (armed by OV.stk.arm, out of combat)
    for chord, k in pairs(OV.stk.plan()) do if out[chord] == nil then out[chord] = k end end
    return out
end
-- m132 THE FIGHT LAYER'S CHORDS (the user, 2026-11-11: "Build a fight-only layer"): a key binding knows no fight, so where the fight
-- layer and a binding meet the CHORD itself flips in fights (OV.fbSnip, from the attributes armed here out of combat):
--   * a fight-layer BINDING (Jump, Interact, Auto Run, Walk / Run) on a button: in fights, while its slot is the live one under the
--     chord, the chord is that binding ("wc-fbs-<slot>");
--   * a WoW Defaults binding under a fight-layer spell / command / item / mount: in fights, while the live slot has its fight text,
--     the chord is the router's button for that position (whose snippet runs it); out of combat the binding, as before.
-- m133 (review of m132): a chord is decided by the LIVE slot (its page) and B's give-back, not once a fight - on a page with no
-- fight-layer entry and after B, the WoW Defaults binding (Jump) holds the chord, never the action button it hides; Party mode (on
-- before the fight or switched on in it) gives every chord to the router, whose pad reads it. Off with Combat controls off.
-- { list = { { k = chord, set, pos, b = router } } in a fixed order, slots = { [slot] = fight-layer binding } }
function OV.fbRouter(pos)
    if FACE[pos] then local b = face.buttons[pos]; if b then routerSetup(b, pos) end; return b end
    if pos == 7 then return routerB() end
    routerD()
    return R.dbtn[pos]
end
function OV.fbPlan()
    local out = { list = {}, slots = {} }
    if not combatOn() then return out end
    local seen = {}
    local function add(set, pos)
        local chord = bindChord(set, pos)
        if not chord or seen[chord] then return end
        local b = OV.fbRouter(pos)
        if b then seen[chord] = true; out.list[#out.list + 1] = { k = chord, set = set, pos = pos, b = b } end
    end
    local slots = {}
    for slot in pairs(OV.ftdb()) do if type(slot) == "number" then slots[#slots + 1] = slot end end
    table.sort(slots)
    for _, slot in ipairs(slots) do
        local e = OV.ftAt(slot)
        if e and OV.ftKind(e) == "bind" and bindByKey(e.key) and type(e.set) == "number" and type(e.pos) == "number"
            and bindAllowed(e.set, e.pos) then
            out.slots[slot] = e.key
            add(e.set, e.pos)
        end
    end
    local ats = {}
    for at in pairs(bindStore()) do ats[#ats + 1] = at end
    table.sort(ats)
    for _, at in ipairs(ats) do
        local set, pos = at:match("^(%d):(%d)$")
        set, pos = tonumber(set), tonumber(pos)
        if set and pos and not BINDS.STICK[pos] and bindByKey(bindStore()[at]) and bindAllowed(set, pos) then   -- m150: no stick here
            local hit = false
            for page = 1, PAGES do
                local s = storage(page, set, pos)
                local e = s and OV.ftAt(s)
                if e and OV.ftKind(e) ~= "bind" and OV.ftBody(e, false) then hit = true end
            end
            -- m204: a form's own entry on that place flips the chord in that form too
            local fk = OV.ffKey(set, pos)
            for _, t in pairs(fk and OV.ffdb() or {}) do
                local e = type(t) == "table" and t[fk]
                if type(e) == "table" and type(e.n) == "string" and OV.ftKind(e) ~= "bind" and OV.ftBody(e, false) then hit = true end
            end
            if hit then add(set, pos) end
        end
    end
    return out
end
-- arm the header (out of combat): each chord, its router (name + ref), its anchor / position (the live slot and the forms' fight
-- spells), its out-of-combat side (what is bound on it now; also what the snippet last applied), and the fight-layer bindings by slot
function OV.fbArm(hdr, plan)
    local list = plan.list or {}
    for i, p in ipairs(list) do
        local now = TS(function() return GetBindingAction(p.k, true) end)
        local oc = now and now:match("^CLICK ([%w_]+):LeftButton$")
        local ob = (now and now ~= "" and not oc) and now or nil
        hdr:SetAttribute("wc-fb-k-" .. i, p.k)
        hdr:SetAttribute("wc-fb-pc-" .. i, p.b:GetName())
        SecureHandlerSetFrameRef(hdr, "wc-fb-r-" .. i, p.b)
        hdr:SetAttribute("wc-fb-a-" .. i, p.set == 2 and "left" or "top")
        hdr:SetAttribute("wc-fb-p-" .. i, p.pos)
        hdr:SetAttribute("wc-fb-ob-" .. i, ob); hdr:SetAttribute("wc-fb-oc-" .. i, oc)
        hdr:SetAttribute("wc-fb-cur-" .. i, (ob and ("b:" .. ob)) or (oc and ("c:" .. oc)) or "-")
    end
    for i = #list + 1, R.fbN or 0 do
        for _, a in ipairs({ "k", "pc", "a", "p", "ob", "oc", "cur" }) do hdr:SetAttribute("wc-fb-" .. a .. "-" .. i, nil) end
    end
    for slot in pairs(R.fbSlots or {}) do if not (plan.slots or {})[slot] then hdr:SetAttribute("wc-fbs-" .. slot, nil) end end
    R.fbSlots = {}
    for slot, k in pairs(plan.slots or {}) do hdr:SetAttribute("wc-fbs-" .. slot, k); R.fbSlots[slot] = true end
    R.fbN = #list
    hdr:SetAttribute("wc-fb-n", #list)
end
local routerSay
-- the bindings (out of combat only). `fightStart` = before the lockdown: rooms let go then, so only a game window keeps the router aside
local function routerBind(why, fightStart)
    if WC.driven == false then R.helloWait = why or true; return false end     -- m244: not before DS Forever's hello (see the hello below)
    if inCombat() then return false end
    local hdr = routerHeader()
    if not hdr then return false end
    -- m22 (Interact's ask): at a fight's start a ROOM beats the game window under it (batch 34 opens one behind every room): the router
    -- binds and the room's modes deliver; only a real game window with no room holding keeps it aside then
    local holder, win = roomHolder(), windowOpen()
    local aside
    -- m132 (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): while Party
    -- mode is allowed, a fight's start NEVER steps aside for a game window (a loot roll, a popup left open at the pull): every key and
    -- Select are carried for the whole fight (the window is answered by touch); a room holding gets it first through room mode
    -- m133 (review): only while Party mode may be wanted in the fight (PM.fightKeys: on, grouped or a pet out); solo with Party mode
    -- off a game window at the pull keeps its own controller navigation as before
    local pmFight = fightStart and OV.pm and OV.pm.allowed and OV.pm.allowed() and OV.pm.fightKeys and OV.pm.fightKeys() or false
    -- m134 (combat_nav_design Step 2 and the user's decision 1, 2026-11-11: "those scenarios should be built on the bottom screen. If we
    -- are in the game menu though ... it should be locked until the game menu closes. That's the only valid example"): a fight's start
    -- carries every key whatever is open (a room, a loot window, a pop-up, a ready check, a loot roll: all handled on the bottom
    -- screen); ONLY the game menu (GameMenuFrame) open at the pull keeps the router aside, so the game keeps its pad for that fight
    if fightStart then aside = R.menuOpen() and "GameMenuFrame" or nil else aside = win or (holder and "room") or nil end
    local before = R.aside
    R.aside = aside
    pcall(ClearOverrideBindings, hdr)
    R.bound = {}
    if not aside then
        for pos, key in pairs(face.keys) do
            local b, choice = face.buttons[pos], faceStore()[pos]
            if pos == 6 and b then b:SetAttribute("wc-tradial", OV.tradialOn() or nil) end                          -- m101
            if b and key and (type(choice) == "table" or (pos == 6 and ((OV.smartOn and OV.smartOn() == true) or OV.tradialOn()))) then      -- m87 / m101
                pcall(SetOverrideBindingClick, hdr, true, key, b:GetName(), "LeftButton")
                R.bound[pos] = TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName()) or nil
            end
        end
    end
    R.bbound = nil
    R.carry = {}
    local function carry(b, key)
        pcall(SetOverrideBindingClick, hdr, true, key, b:GetName(), "LeftButton")
        local ok = TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())
        if ok then R.carry[key] = b:GetName() end
        return ok
    end
    if not aside and (fightStart or next(R.bound) ~= nil) then
        local bb, key = routerB(), bKey()
        if bb and key then
            R.bbound = carry(bb, key) or nil
            R.bkey = key
        end
    end
    -- m165 B: PET FOLLOW: out of combat with nothing holding, B is the router's while the app's word, a pet class and a live pet say so
    -- (OV.pf.want); its snippet decides each press (the rest layout, a live pet at something, no fight). A fight's start carries B as above
    local pfw = OV.pf.want()
    R.pfw, R.pfb = pfw, nil
    if not aside and not fightStart and pfw then
        local bb, key = routerB(), bKey()
        if bb and key then
            if R.bbound then R.pfb = true else R.pfb = carry(bb, key) or nil end
            R.bkey = key
        end
    elseif not aside and fightStart and pfw then
        R.pfb = R.bbound                                                -- m171: B carried for the fight serves Pet Follow too (pf.b)
    end
    if R.bbtn then pcall(function() R.bbtn:SetAttribute("wc-petf", pfw or nil) end) end
    -- m173 / m174: pet recall on (Home free or busy, a pet class): the fight's give-back B recalls too ("wc-prc"; was m172's "wc-spet",
    -- set on every router button as then). Out of combat only (routerBind's own rule); nothing saved
    local prc = (OV.pf.told == true and OV.pf.cls() == true) or nil
    for _, x in ipairs(routerAll()) do pcall(function() x.b:SetAttribute("wc-prc", prc) end) end
    -- m29 THE D-PAD LAYOUT (m25's room bar re-made; "as long as it can be toggle off"): while this character wants it and nothing holds
    -- the controller, the four bare D-pad directions drive Home (a trigger held: the layer's own buttons), IN and out of fights (bound out
    -- of combat; carried at a fight's start like every key). Off: no D-pad override at all out of combat.
    R.rb = {}
    local rbOn = dpadWant() == true
    if rbOn then routerD() end
    local rbT = R.roomBar()                                             -- m178: this character's sides (out of combat: here)
    R.rbTable = rbT
    for pos, x in pairs(rbT) do
        local b = R.dbtn[pos]
        if b then b:SetAttribute("wc-roombar", rbOn and x.btn or nil) end
    end
    if not aside and rbOn then
        for pos in pairs(rbT) do
            local b, key = R.dbtn[pos], R.keys[pos]
            if b and key and carry(b, key) then R.rb[pos] = true end
        end
    end
    -- m41 THE OVERLAY'S KEYS: a position that carries a command (any page / set) is the router's on its bare key: its snippet runs the
    -- command for that slot, and the game's own button for every other slot under that key (as for A / X / Y)
    R.ov = {}
    if not aside then
        local own = OV.positions()
        for pos in pairs(R.saPos or {}) do own[pos] = true end          -- m52: start attack on cast
        for pos in pairs(R.ftPos or {}) do own[pos] = true end          -- m207: a D-pad In-combat spell (the attack's start switches it)
        if OV.ms and OV.ms.armed then for pos in pairs(OV.ms.positions()) do own[pos] = true end end   -- m240: a swap's key too
        for pos in pairs(own) do
            local b
            if FACE[pos] then b = face.buttons[pos]; if b then routerSetup(b, pos) end
            elseif pos == 7 then b = routerB()
            else routerD(); b = R.dbtn[pos] end
            local key = R.keys[pos] or routerKey(pos)
            R.keys[pos] = key
            if b and key and carry(b, key) then R.ov[pos] = true end
        end
    end
    -- m37 START: our pause wheel (or, armed, the game's own Game Menu binding for one press)
    R.sbound, R.skey = nil, nil
    -- m38: with the DS WoW toolbar only (m186: on or off now); m43: also while a ROOM holds (aside "room", or a game window a room opened behind itself); a
    -- window the player opened with no room holding, or a guest, takes it
    -- m160: over a game window too (R.startWanted: not the Game Menu, the game's radial or a guest)
    -- m186 (issue 588): the DS WoW toolbar's switch (rbOn) no longer gates Start
    R.swhy = nil
    if not R.startWanted(aside, holder) then R.swhy = R.startWhyNot(aside, holder) end
    if R.startWanted(aside, holder) then
        local key = startKey()
        R.skey = key
        if menuArmed() then
            pcall(SetOverrideBinding, hdr, true, key, "TOGGLEGAMEMENU")
            R.sbound = TS(function() return GetBindingAction(key, true) end) == "TOGGLEGAMEMENU" and "menu" or nil
        else
            local sb = routerStart()
            if sb and carry(sb, key) then R.sbound = "pause" end
        end
        if not R.sbound then R.swhy = R.sbtn and "refused" or "combat" end      -- m160: the button not made (a login in a fight) / refused
    end
    -- m34 THE BINDINGS ON A BUTTON: the chord points at the game's binding (Jump, Interact, Auto Run, Walk / Run)
    R.cbound = {}
    -- m150 (review): a stick is "bound fine" (st "ok") only from the bind just below; one stepped aside (a room / a window / Party
    -- mode) is NOT bound, so the check's first read after it lets go is no re-take by the game (else two room visits = "taken")
    for c in pairs(OV.stk.chord) do OV.stk.st[c] = nil end
    pcall(OV.stk.arm)                                                   -- m157: the sticks' own buttons (out of combat: here)
    -- m77: not while Party mode is on (a ZL+A binding would beat the chord the party pad reads); m132: nor for a fight that starts
    -- with Party mode allowed and grouped (it may be turned on mid-fight, when no binding can change: the party layers win)
    if not aside and not (OV.pm and OV.pm.on()) and not pmFight then
        for chord, k in pairs(bindPlan()) do
            if not (OV.stk.chord[chord] and OV.stk.before(chord)) then     -- m150: a taken stick stays the game's
                local cn = OV.stk.chord[chord] and k:match("^CLICK ([%w_]+):LeftButton$")   -- m157: a stick's own button
                if cn then pcall(SetOverrideBindingClick, hdr, true, chord, cn, "LeftButton")
                else pcall(SetOverrideBinding, hdr, true, chord, k) end
                R.cbound[chord] = TS(function() return GetBindingAction(chord, true) end) == k or nil
                if OV.stk.chord[chord] then OV.stk.read(chord, k) end     -- m150: a stick's both layers (and a refusal: lost)
            end
        end
    end
    -- m132: the fight layer's chords, armed now (their out-of-combat side is what is bound on them at this point)
    local fbp = (not aside) and OV.fbPlan() or {}
    pcall(OV.fbArm, hdr, fbp)
    -- the fight's start: every other key too (faces without a fight spell, the D-pad): Forever's own buttons, or the room's in room mode
    -- (m34: never over a binding the player put there)
    if not aside and fightStart then
        for pos in pairs(FACE) do
            local b = face.buttons[pos]
            if b and not R.bound[pos] and R.keys[pos] then carry(b, R.keys[pos]) end
        end
        routerD()
        for i = 1, 4 do
            local b, key = R.dbtn[i], R.keys[i]
            if b and key and not R.cbound[key] then carry(b, key) end
        end
    end
    -- m136 (combat_nav_design Step 5b): at a fight's start, a game window open with nothing of ours holding it gets its close named on B
    -- ("wc-pull-close": the first bare B clicks it, then stops the attack); cleared at every other bind
    if R.bbtn then
        local pc = nil
        if fightStart and not aside and not holder then
            for _, w in ipairs(WINDOWS) do
                local wf = _G[w]
                if not R.PULL_SKIP[w] and type(wf) == "table" and TB(function() return wf:IsShown() end) == true then
                    pc = R.closeName(wf, w)
                    if pc then break end
                end
            end
        end
        pcall(function() R.bbtn:SetAttribute("wc-pull-close", pc) end)
    end
    -- m77 PARTY MODE: on = all 8 router keys carried; Select to the party toggle (PARTY_BUILD.md 3.5)
    if OV.pm and OV.pm.bind then pcall(OV.pm.bind, aside, fightStart, carry) end
    -- m132 / m133: at the fight's start (before the lockdown) the fight layer's chords take their fight side, through the same secure
    -- body as in the fight (OV.fbSnip, forced to "a fight": B's give-back starts cleared), after Party mode's keys (it wins there)
    if not aside and (fightStart or fighting()) and (R.fbN or 0) > 0 then
        pcall(SecureHandlerExecute, hdr, OV.fbSnip("1"))
    end
    local want = 0
    for pos in pairs(face.keys) do if face.buttons[pos] and type(faceStore()[pos]) == "table" then want = want + 1 end end
    local got = 0
    for _ in pairs(R.bound) do got = got + 1 end
    face.refused = (not aside and want > 0 and got < want) or nil
    R.lastBind = GetTime()
    if routerSay and (before ~= aside or why ~= "check") then routerSay(why) end
    return got == want
end
-- every 0.5 s out of combat: step aside / come back, and take A / X / Y back if another owner left them empty (bounded: once a second)
local function routerCheck()
    -- m134 (combat_nav_design Step 2, 2026-11-11): nor between the fight's start and the lockdown (PLAYER_REGEN_DISABLED already bound
    -- for the fight): Interact's own fight-start handler changes the capture (N.fight = "router"), whose onChange ran this with the
    -- out-of-combat rule (a room holds = aside "room") and cleared every carried key for the whole fight when PadMap's handler ran first
    if inCombat() or fightNow.on then return end
    if WC.driven == false then return end            -- m251: idle: routerBind binds nothing, so every key read as lost and the padmap went out each look
    if OV.rebind then OV.rebind = nil; R.lastBind = 0; pcall(routerBind, "uncommand") end      -- m41
    if not R.sbtn then routerStart() end
    local aside = windowOpen() or (roomHolder() and "room") or nil
    local lost = false
    if not aside then
        for pos, key in pairs(face.keys) do
            local b = face.buttons[pos]
            if b and type(faceStore()[pos]) == "table" and TS(function() return GetBindingAction(key, true) end) ~= routerAct(b:GetName()) then
                lost = true
            end
        end
    end
    if not aside and R.bbtn and R.bkey and next(R.bound) ~= nil
        and TS(function() return GetBindingAction(R.bkey, true) end) ~= routerAct(R.bbtn:GetName()) then lost = true end
    if not aside and OV.pf.lost() then lost = true end                  -- m165: B's pet follow (a pet summoned / gone, B taken back)
    if R.rbTable ~= nil and R.rbTable ~= R.roomBar() and not inCombat() then lost = true end   -- m178: the sides changed (bound now)
    -- m181: the character's key came late (or changed): rbm / ctop are read again under it (above: the sides re-bound when they differ)
    -- and the padmap goes again (deduped), so the app sees this character's `m` / `ct`, never the no-key defaults
    local kNow = whoKey()
    if kNow ~= R.keyAt then R.keyAt = kNow; if kNow then soon() end end
    if not aside and dpadWant() == true then                            -- m25: the room bar's two keys
        for pos in pairs(ROOMBAR) do
            local b, key = R.dbtn[pos], R.keys[pos]
            if not (b and key and TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())) then lost = true end
        end
    end
    if not aside then                                                   -- m41: the overlay's keys
        for pos in pairs(OV.positions()) do
            local key = R.keys[pos]
            local b = FACE[pos] and face.buttons[pos] or (pos == 7 and R.bbtn) or R.dbtn[pos]
            if not (b and key and TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())) then lost = true end
        end
    end
    if not aside and not (OV.pm and OV.pm.on()) then                   -- m34: the bindings on buttons (m77: not in Party mode)
        for chord, k in pairs(bindPlan()) do
            if TS(function() return GetBindingAction(chord, true) end) ~= k then
                lost = true
                if OV.stk.chord[chord] then OV.stk.lost(chord) end        -- m150: the game took the stick back (once more, then "taken")
            end
        end
        if OV.stk.stale() then lost = true end                          -- m157: a stick's button not armed with its line yet
    end
    if not aside and OV.pm and OV.pm.lost and OV.pm.lost() then lost = true end   -- m77: Party mode's keys and Select
    -- m37: the menu arm is spent once the Game Menu shows (the router is aside then) or MENU_S pass; Start goes back to our wheel
    if R.menuAt and (not menuArmed() or windowOpen() == "GameMenuFrame") then R.menuAt = nil; lost = true; R.lastBind = 0 end
    if R.startWanted(aside, roomHolder()) then                          -- m43: in rooms too; m160: over game windows; m186: toolbar on or off
        local key = R.skey or startKey()
        local want = menuArmed() and "TOGGLEGAMEMENU" or (R.sbtn and routerAct(R.sbtn:GetName())) or nil
        if want == nil or TS(function() return GetBindingAction(key, true) end) ~= want then lost = true end
    elseif R.sbound then lost = true end                                -- m43: bound, no longer wanted (a room let go, its window stays)
    if aside ~= R.aside or (lost and GetTime() - (R.lastBind or 0) >= 1) then
        routerBind("check")
        pcall(emit, true); WC.push()
    end
end
-- m31: capture version 13 (Interact i89) calls WC.capture.onChange listeners right after any change of its holder or the fight's room
-- mode (a take, a queued take granted, a release, a loss / pre-emption): the router steps aside / comes back AT ONCE (zero gap). Joined
-- once, as soon as the capture is there (it may load after this file); the 0.1 s check stays for older captures and for the game's own
-- windows (which never become the capture's holder).
local function routerListen()
    if R.listening then return true end
    local cap = WC.capture
    if type(cap) ~= "table" or (cap.version or 0) < 13 or type(cap.onChange) ~= "function" then return false end
    local ok, got = pcall(cap.onChange, function() pcall(routerCheck) end)
    R.listening = ok and got == true
    return R.listening
end
local function routerTicker()
    if not R.listening then routerListen() end
    if R.ticker then return end
    -- m30: every 0.1 s (was 0.5): after a room lets go, the D-pad is the toolbar's again within a tenth of a second (until then it is the
    -- GAME's own slots); TapPad's sink polls the capture's holder at the same rate
    local ok, t = pcall(C_Timer.NewTicker, 0.1, function()
        if not R.listening then routerListen() end
        pcall(routerCheck)
    end)
    if ok then R.ticker = t end
end
-- the fight state's out-of-combat inputs (start attack / auto-repeat before the fight, given back): attributes, out of combat only
local function routerInputs()
    if inCombat() then return false end
    -- m21: B and the re-arm work in secure code: their attribute is the truth, except for a new start (cleared) or Home's give-back tap
    if face.givenSet then
        face.givenSet = nil
    else
        local g = false
        for _, b in pairs(face.buttons) do if TB(function() return b:GetAttribute("wc-given") end) then g = true end end
        for i = 1, 4 do local b = R.dbtn and R.dbtn[i]; if b and TB(function() return b:GetAttribute("wc-given") end) then g = true end end
        face.given = g
    end
    local pre = (face.aa or face.ar) and true or nil
    for _, b in pairs(face.buttons) do
        b:SetAttribute("wc-pre", pre)
        b:SetAttribute("wc-given", face.given and true or nil)
    end
    if R.bbtn then R.bbtn:SetAttribute("wc-pre", pre) end
    -- m49: the D-pad's router buttons switch on the SAME inputs as A / X / Y (before: only the [combat] driver, so a D-pad In-combat
    -- spell waited for the fight while A / X / Y had switched at the attack's start)
    for i = 1, 4 do
        local b = R.dbtn and R.dbtn[i]
        if b then b:SetAttribute("wc-pre", pre); b:SetAttribute("wc-given", face.given and true or nil) end
    end
    return true
end
local function swapStore()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.faceSwap) ~= "table" then db.faceSwap = {} end
    return db.faceSwap
end
-- m232: B's In combat binding (the bare B, faceBy[7]) as the router's text, or nil
function OV.bBody()
    local e = faceStore()[7]
    if type(e) ~= "table" or type(e.n) ~= "string" or OV.ftKind(e) == "bind" then return nil end
    local b = OV.ftBody(e, attackOn())
    return (type(b) == "string" and #b <= 1023) and b or nil
end
-- m242: B's Back, set (out of combat; this character). [col] as WC.padMap.holdMode's: 3 / 4 = Back on a Hold / a Double tap, 10-19 = the double tap's window (OV.hold.DW); the rest refused
function OV.bdt.set(col)
    if inCombat() then ack("holdmode", false, "combat") return false, "combat" end
    local k = whoKey()
    if not k then ack("holdmode", false, "no character") return false, "no character" end
    col = tonumber(col)
    local e = OV.bdt.get() or {}
    if col == 3 then e.dt = nil
    elseif col == 4 then e.dt = true
    elseif col and col >= 10 and col <= 19 then e.dw = OV.hold.DW[col - 9]
    else ack("holdmode", false, "bad value") return false, "bad value" end
    if e.dw == OV.hold.DW_DEF then e.dw = nil end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if next(e) == nil then
        if type(db.bBackBy) == "table" then db.bBackBy[k] = nil; if next(db.bBackBy) == nil then db.bBackBy = nil end end
    else
        if type(db.bBackBy) ~= "table" then db.bBackBy = {} end
        db.bBackBy[k] = e
    end
    pcall(routerMacros)
    if OV.pm and type(OV.pm.sendCfg) == "function" then pcall(OV.pm.sendCfg, "bdt") end     -- Party mode's room shows it too
    ack("holdmode", true)
    soon(); pcall(OV.hold.tick, true)
    return true
end
-- the controller's A / Left / Right on B's page: [which] 2 = Hold <-> Double tap, 3 = the window (only on a double tap)
function OV.bdt.step(which, dir)
    if inCombat() then ack("holdmode", false, "combat") return false, "combat" end
    local col
    if which == 2 then
        col = OV.bdt.on() and 3 or 4
        if dir then col = dir < 0 and 3 or 4 end                        -- Left Hold, Right Double tap
    elseif which == 3 then
        if not OV.bdt.on() then ack("holdmode", false, "none") return false, "none" end
        local w, i = OV.bdt.dw(), 1
        for j, v in ipairs(OV.hold.DW) do if v == w then i = j end end
        if dir then col = 9 + math.max(1, math.min(#OV.hold.DW, i + dir))
        else col = 9 + (i % #OV.hold.DW) + 1 end
    else ack("holdmode", false, "bad value") return false, "bad value" end
    return OV.bdt.set(col)
end
faceRef = function(pos)
    local c = (FACE[pos] or pos == 7) and faceStore()[pos]                -- m232: B's binding too
    if type(c) ~= "table" or type(c.n) ~= "string" then return nil end
    if OV.ftKind(c) ~= "spell" then return OV.ftRef(c) end              -- m141: a fight-layer command / item / mount (`t`, `key`)
    if c.pet then return OV.petRef(c) end                               -- m163a: a pet's spell by its own id (the pet out or not)
    return spellRef(c.n)
end
faceState = function()
    local keys, armed = {}, {}
    for pos in pairs(FACE) do
        keys[tostring(pos)] = face.keys[pos]
        if face.armed[pos] then armed[tostring(pos)] = face.armed[pos] end
    end
    return { on = next(face.keys) ~= nil or nil, keys = next(keys) and keys or nil, pending = face.pending or nil,
             armed = next(armed) and armed or nil, late = face.late or nil, given = face.given or nil,
             gb = type(WC.spellsGiveBackCol) == "number" and WC.spellsGiveBackCol or nil,
             refused = face.refused or nil, aside = R.aside or nil, router = R.hdr ~= nil or nil,
             gbFight = R.bbound or nil,
             mt = (function() local c = 0 for _ in pairs(R.mt) do c = c + 1 end return c > 0 and c or nil end)(),
             cc = combatOn(), ccCols = WC.spellsCcCols }
end
local function bindSet() local ok, v = pcall(GetCurrentBindingSet); return (ok and type(v) == "number") and v or nil end
local function swapSay(on, why, extra)
    pcall(function()
        local k = {}
        local ctx = bindCtx()
        for pos, key in pairs(face.keys) do
            local b = face.buttons[pos]
            k[tostring(pos)] = { key = key, now = TS(function() return GetBindingAction(key, true) end) or "", ctx = readKey(key, ctx),
                                 ours = (b and R.bound[pos]) and true or nil, given = b and TB(function() return b:GetAttribute("wc-given") end) or nil }
        end
        local doc = { type = "faceswap", v = PV, on = on and true or false, why = why, k = k, ctx = ctx, aside = R.aside or nil,
                      armed = faceState().armed, late = face.late or nil, fight = inCombat() or nil, bs = bindSet(), router = true }
        if type(extra) == "table" then for x, y in pairs(extra) do doc[x] = y end end
        WC.send(WC.encode(doc))
        WC.push()
    end)
end
-- the record: one entry per changed key and layer ("g" = the game's gamepad context, "n" = the plain one), key "<layer>:<key>"
local function layerCtx(l) if l == "n" then return nil end return bindCtx() end
-- put back every key the companion changed, if it is still ours (another change since is the user's or the game's: left alone); out of
-- combat only. true when nothing changed is left
local function faceRestore(why)
    if inCombat() then return false end
    local sw = swapStore()
    if next(sw) == nil then
        face.armed = {}
        -- m16: a fight's end is said even when nothing was changed (the game took nothing): every start has its end in the log
        if why ~= "login" and face.swapped then swapSay(false, why, { back = 0, kept = 0, left = 0 }) end
        return true
    end
    local back, kept, left = 0, 0, 0
    -- m17: the PLAIN layer first ("n:" records), then the gamepad context. (Reason given in m17, DISPROVED by m18's probe on the Thor
    -- 2026-10-01 22:19: plain-layer reads do NOT answer the context's key -- A's plain entry read "" while the context held it. The order
    -- is harmless either way, so it stays.)
    for pass = 1, 2 do
        for id, e in pairs(sw) do
            if type(e) ~= "table" or type(e.ours) ~= "string" or type(e.k) ~= "string" then
                sw[id] = nil
            elseif (e.l == "n") == (pass == 1) then
                local c = layerCtx(e.l)
                if readKey(e.k, c) == e.ours then
                    if setKey(e.k, (e.old ~= nil and e.old ~= "") and e.old or nil, c) then sw[id] = nil; back = back + 1 else left = left + 1 end
                else
                    sw[id] = nil; kept = kept + 1
                end
            end
        end
    end
    face.armed = {}
    swapSay(false, why, { back = back, kept = kept, left = left })
    return left == 0
end
-- the companion's spell buttons and the keys (out of combat only; in a fight: done when it ends)
faceSetup = function()
    if inCombat() then face.pending = true return false, "combat" end
    face.pending = false
    local store = faceStore()
    local ctx = bindCtx()
    face.keys = {}
    for _, pos in ipairs({ 5, 6, 8 }) do
        local choice = store[pos]
        local b = face.buttons[pos]
        local bind = "GAMEPADACTIONBUTTON" .. pos
        local key = TS(function() return GetBindingKey(bind, nil, ctx) end) or TS(function() return GetBindingKey(bind) end)
        R.keys[pos] = key
        local chosen = type(choice) == "table" and type(choice.n) == "string" and combatOn()   -- m27: off = none chosen (kept)
        if key then
            -- m87 (the Thor's log, 2026-11-05: Smart Y armed a drink, Y did nothing): Y is routed while Smart Y is on even with no
            -- In-combat spell on it (its bare press is the game's own Y as before, Smart Y's pick out of combat)
            if chosen or (pos == 6 and OV.smartOn and OV.smartOn() == true) then face.keys[pos] = key end
            do
                if not b then
                    local okB, nb = pcall(CreateFrame, "Button", "WowCompanionCombatFace" .. pos, UIParent, "SecureActionButtonTemplate")
                    if okB and type(nb) == "table" then
                        b = nb; face.buttons[pos] = b; b:RegisterForClicks("AnyUp", "AnyDown")
                        local p = pos
                        -- m78: a Smart Y press of Manners runs Manners' own PreClick first (it arms its prompt for the press) and
                        -- its PostClick after (its ledger, its hand-back); insecure, out of combat only, on the key-down edge
                        if p == 6 then
                            pcall(function()
                                b:HookScript("PreClick", function(self, _, down) if down then pcall(OV.mannersPre, self) end end)
                                -- (m197, the 1531 audit: the press that ACTED - a kept Y's tap acts on its release, OV.hold.edge)
                                b:HookScript("PostClick", function(self, _, edge)
                                    local okE, down = pcall(OV.hold.edge, self, edge)
                                    if not okE then down = edge end
                                    if down then pcall(OV.mannersPost, self) end
                                end)
                                -- m190: Y's own sit (the fire row) seats the player (the seat tracker; the DoEmote hook hears it too);
                                -- m197: on the press that acted (a kept Y's tap: its release; a kept key-down / a hold: never)
                                b:HookScript("PostClick", function(self, _, edge)
                                    local okE, down = pcall(OV.hold.edge, self, edge)
                                    if not okE then down = edge end
                                    if down and TS(function() return self:GetAttribute("wc-kind") end) == "smarty"
                                        and TS(function() return self:GetAttribute("wc-smarty-t") end) == "sit" then pcall(OV.seatOn, "sit") end
                                end)
                                -- m101: the radial's press: the target's menu for it (Quests q51, src "radial")
                                b:HookScript("PostClick", function(self, _, edge)
                                    local okE, down = pcall(OV.hold.edge, self, edge)          -- m194: a kept Y's tap: its release
                                    if not okE then down = edge end
                                    if down and TS(function() return self:GetAttribute("wc-kind") end) == "tradial" then pcall(OV.tg.read) end
                                end)
                            end)
                        end
                        -- a press that REACHES our button says so (a post-hook on our own button: runs after the secure click, changes nothing)
                        pcall(function()
                            b:HookScript("PostClick", function(_, button, edge)
                                -- m194: the press that acted now (a key-down, or a kept press's release); m199: a kept key-down says
                                -- only the keep word (the launcher's fire at the fill)
                                local okE, down, hk = pcall(OV.hold.edge, b, edge)
                                if not okE then down, hk = edge, nil end
                                if hk == "keep" then pcall(OV.hold.keepSay, b, p) return end
                                local hx = (hk == "rel") and OV.hold.relSafe(p, b) or nil     -- m199: the looks, the need, the slack
                                if down then pcall(routerAfterClick, "rearm") end
                                pcall(function()
                                    local lay, bar, slot, tr, path, om = nil, nil, nil, nil, nil, nil
                                    if down then lay, bar, slot, tr, path, om = OV.pressAt(b) end    -- m187 / m188 (PressLog)
                                    WC.send(WC.encode({ type = "facecast", v = PV, pos = p, down = down and true or nil, hk = hk,
                                                        fight = inCombat() or nil, n = (faceStore()[p] or {}).n,
                                                        kind = TS(function() return b:GetAttribute("wc-kind") end),
                                                        at = TS(function() return b:GetAttribute("wc-at") end),
                                                        holder = capHolder(), lay = lay, bar = bar, slot = slot,
                                                        tr = tr, path = path, om = om,
                                                        hn = hx and hx.hn, need = hx and hx.need, sl = hx and hx.sl,
                                    ax = (down or hk == "rel") and TS(function() return b:GetAttribute("wc-ax") end) or nil }))   -- m233
                                    WC.push()
                                end)
                                -- m190: a hold spell ran (the top bar's flash); m199 (the fix pass): after the press's own word, so the
                                -- fired hold's q / gcd follow its rel word (the app's takeover is there for them)
                                if down then pcall(OV.hold.fired, b, p) end
                            end)
                            -- m199: the clock's count reaching its need on this button (the rel word's slack; insecure, read only)
                            b:HookScript("OnAttributeChanged", function(_, name, value) if name == "wc-hk-t" then pcall(OV.hold.looked, p, value) end end)
                        end)
                    end
                end
                if b and not chosen then
                    b:SetAttribute("wc-fight-type", nil)                    -- no fight spell: Forever's own button (room mode in a room)
                    b:SetAttribute("wc-fight-spell", nil)
                    b:SetAttribute("wc-fight-macro", nil)
                    routerSetup(b, pos)
                elseif b then
                    -- the fight action, chosen by the router's snippet per press (m20)
                    -- m141: a command / item / mount (the fight layer's whole-button thing) runs its fight text (OV.ftBody)
                    local wbody = OV.ftKind(choice) ~= "spell" and OV.ftBody(choice, false) or nil
                    if OV.ftKind(choice) ~= "spell" then
                        b:SetAttribute("wc-fight-type", wbody and "macro" or nil)
                        b:SetAttribute("wc-fight-spell", nil)
                        b:SetAttribute("wc-fight-macro", wbody)
                    elseif attackOn() and not OV.isPet(choice) and harmful(choice.id or choice.n) then     -- m163: a pet spell is the pet's attack
                        b:SetAttribute("wc-fight-type", "macro")
                        b:SetAttribute("wc-fight-spell", nil)
                        b:SetAttribute("wc-fight-macro", OV.saLines(choice.id or choice.n) .. "/cast " .. (OV.castName(choice) or choice.n))   -- m143; m249: its stance condition
                    else
                        b:SetAttribute("wc-fight-type", "spell")
                        b:SetAttribute("wc-fight-spell", OV.castId(choice) or choice.n)   -- m143 / m144: the exact rank bound, by its id
                        b:SetAttribute("wc-fight-macro", nil)
                    end
                    routerSetup(b, pos)
                end
                if chosen and OV.ftKind(choice) == "spell" then choice.tcd = tooltipCd(choice.id) or choice.tcd end  -- the tooltip's cooldown (out of combat)
            end
        end
    end
    routerB()
    routerD()
    routerInputs()
    routerBind("setup")
    routerTicker()
    return true
end

-- ---------------------------------------------------------------- the fight faces' cooldowns
-- The user 2026-10-01: Earth Shock "does not look like it goes on cooldown at all ... the tooltip states a cooldown ... global cooldowns
-- ... by going off of successful casts and not triggering a error"; the look: "The game's dark sweep" (Cast draws, Home wires).
-- WHAT THE GAME LETS US READ (spellshareddocumentation.lua, Cast's ActionBar notes): C_Spell.GetSpellCooldown's startTime / duration are
-- SECRET in combat; isActive / isOnGCD are NeverSecret (isOnGCD trusted only inside SPELL_UPDATE_COOLDOWN). So, inside SPELL_UPDATE_COOLDOWN,
-- each fight spell's isActive / isOnGCD say WHETHER a cooldown runs and WHICH (its own or the global one); a press that fails ("not ready",
-- out of range) starts none, by itself. HOW LONG: the real duration when it reads plain (out of combat; then LEARNED per spell, and the GCD
-- too), else the learned one, else the spell tooltip's own "N sec cooldown" (the game's SPELL_RECAST_TIME_SEC / _MIN words), else 1.5 s for
-- the GCD. `facecd` on every change: k = { [pos] = { d = seconds, l = left at send, g = true (the GCD), e = true (estimated) } }; a position
-- that is not there has none running.
local cdNow = {}                -- pos -> { d, t0, g, e }
local function cdLearned()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.faceCd) ~= "table" then db.faceCd = {} end
    return db.faceCd                                                    -- { [spell name] = seconds, ["@gcd"] = seconds }
end
-- "%.3g sec cooldown" -> "^([%d%.]+) sec cooldown$": the game's format split at its number, each side matched literally
local function escape(t) return (t:gsub("([%%%^%$%(%)%.%[%]%*%+%-%?])", "%%%1")) end
local function recastPattern(g)
    local f = _G[g]
    if type(f) ~= "string" or f == "" or not WC.isPlain(f) then return nil end
    local a, b = f:find("%%[%-%d%.]*[gfds]")
    if not a then return nil end
    return "^" .. escape(f:sub(1, a - 1)) .. "([%d%.]+)" .. escape(f:sub(b + 1)) .. "$"
end
-- the spell's cooldown as its tooltip writes it (out of combat, when the spell is set); seconds or nil
tooltipCd = function(id)
    if type(id) ~= "number" or not (C_TooltipInfo and type(C_TooltipInfo.GetSpellByID) == "function") then return nil end
    local ok, data = pcall(C_TooltipInfo.GetSpellByID, id)
    if not ok or type(data) ~= "table" or type(data.lines) ~= "table" then return nil end
    local ps, pm = recastPattern("SPELL_RECAST_TIME_SEC"), recastPattern("SPELL_RECAST_TIME_MIN")
    for n, line in ipairs(data.lines) do
        if n > 12 then break end
        for _, side in ipairs({ "rightText", "leftText" }) do
            local t = TS(function() return line[side] end)
            if t then
                t = t:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
                local v = ps and t:match(ps)
                if v and tonumber(v) then return tonumber(v) end
                v = pm and t:match(pm)
                if v and tonumber(v) then return tonumber(v) * 60 end
            end
        end
    end
    return nil
end
local function cdSend()
    pcall(function()
        local k, now = {}, GetTime()
        for pos, c in pairs(cdNow) do
            local left = c.d - (now - c.t0)
            if left > 0 then k[tostring(pos)] = { d = c.d, l = math.floor(left * 1000 + 0.5) / 1000, g = c.g or nil, e = c.e or nil } end
        end
        WC.send(WC.encode({ type = "facecd", v = PV, k = next(k) and k or nil }))   -- no `k`: nothing running
        WC.push()
    end)
end
-- m75: the fight spell Home draws at base position [pos] now: in a form its own In-combat spell (m55); else X / Y / A's fight spell;
-- else the D-pad's In-combat spell (the overlay, m43) -> { n, id, i, tcd? } or nil. m165: a MACRO there counts as the spell it would
-- cast now (OV.macSpell: GetMacroSpell), as the game's own macro button shows that spell's cooldown and GCD
function OV.fightAt(pos)
    local e = OV.fightThing(pos)
    if not e then return nil end
    -- m141 / m132: a fight-layer command / binding / item / mount is no spell (no cooldown, cast or range of its own to draw)
    local t = OV.ftKind(e)
    if t == "spell" then return e end
    if t == "macro" then return OV.macSpell(e.n) end                    -- m165
    return nil
end
-- m165: the fight-layer THING at base position [pos] (any kind), the order fightAt reads them: a form's own, X / Y / A's, the D-pad's
function OV.fightThing(pos)
    local f
    for _, fo in ipairs(OV.forms()) do if fo.on then f = fo end end
    if f then local e = OV.ffAt(f.id, pos); if e then return e end end
    if FACE[pos] then
        local c = faceStore()[pos]
        return (type(c) == "table" and type(c.n) == "string") and c or nil
    end
    if pos >= 1 and pos <= 4 then
        local s = storage(gamePage(), 1, pos)
        local e = s and OV.ftAt(s)
        return (type(e) == "table" and type(e.n) == "string") and e or nil
    end
    return nil
end
-- m250: a fight spell's running cooldown by its name, while a form's or stance's own spell has its button ([faceCooldowns])
OV.cdWas = {}
-- a spell's tooltip cooldown, read once per spell (the fight faces keep theirs as tcd)
OV.tcd = {}
OV.tcdAt = {}
-- m250: what is known of it with no read now: ours, else ActionBar's (tcd2 reads every In combat spell's tooltip before a fight, the forms' own and
-- the D-pad's too: those were first asked for in the fight, when a tooltip says nothing - no cooldown on them until they had run out of one)
function OV.tcdKnown(id)
    if OV.tcd[id] then return OV.tcd[id] end
    local tc = rawget(WC, "trigCd")
    local v = type(tc) == "table" and type(tc.tips) == "table" and tc.tips[id]
    return (type(v) == "number" and v > 0) and v or nil
end
function OV.tcdOf(id)
    if type(id) ~= "number" then return nil end
    -- m81: a failed read is tried again after 30 s (it was kept as "none" for good: a first read before the tooltip loaded hid a
    -- spell's cooldown for the session)
    if OV.tcd[id] == nil or (OV.tcd[id] == false and GetTime() - (OV.tcdAt[id] or 0) > 30) then
        OV.tcd[id] = (tooltipCd and tooltipCd(id)) or false
        OV.tcdAt[id] = GetTime()
    end
    return OV.tcdKnown(id)
end
-- SPELL_UPDATE_COOLDOWN: read each fight spell's cooldown flags NOW (the only time isOnGCD is trusted)
local function faceCooldowns()
    local now = GetTime()
    local learned = cdLearned()
    local changed = false
    -- m75 (the user: "Some spells on my bar are ... not showing their cooldown if they have one"): every position Home draws a fight
    -- spell on - X / Y / A and the D-pad's In-combat spells - and the spell it really draws there (a form's own one in a form, m55)
    for _, pos in ipairs({ 1, 2, 3, 4, 5, 6, 8 }) do
        local c = OV.fightAt(pos)
        local cur = cdNow[pos]
        if cur and now >= cur.t0 + cur.d then cdNow[pos] = nil; cur = nil end    -- m125: run out = gone (no "not active" read needed)
        if cur and type(c) == "table" and cur.n ~= c.n then                      -- another spell there now (m250: a form's own: kept for its return)
            if not cur.g then OV.cdWas[cur.n] = cur end
            cdNow[pos] = nil; cur = nil; changed = true
        end
        if type(c) == "table" and type(c.n) == "string" then
            local ok, info = pcall(C_Spell.GetSpellCooldown, c.id or c.n)
            local active = ok and type(info) == "table" and TB(function() return info.isActive end) == true
            local gcd = ok and type(info) == "table" and TB(function() return info.isOnGCD end) == true
            -- m81: a cooldown started by its cast landing (OV.cdCast: Raptor Strike's swing) stands until it runs out; a read that says
            -- "not active" (the server not there yet) or "the GCD" in the meantime does not wipe or shorten it
            -- m250: only for 2 s - after that the game's word is the truth: it was reset, or a charge is left. "The GCD" in its last 1.5 s is
            -- the longer one's (the game names only one)
            local held = cur and cur.cast and now < cur.t0 + cur.d - 0.2 and (not active or gcd)
                and (now - cur.t0 < 2 or (gcd and cur.t0 + cur.d - now <= 1.5))
            local m = gcd and OV.cdWas[c.n] or nil                       -- (... and the memory goes with it)
            if m and now - m.t0 >= 2 and m.t0 + m.d - now > 1.5 then OV.cdWas[c.n] = nil end
            if cur and cur.cast and ok and type(info) == "table" and TB(function() return info.isEnabled end) == false then
                cur.wait = true; OV.cdWas[c.n] = nil
            elseif held then
            elseif not active then
                OV.cdWas[c.n] = nil
                if cur then cdNow[pos] = nil; changed = true end
            else
                local dur = SN(function() return info.duration end)
                local st = SN(function() return info.startTime end)
                local real = dur ~= nil and dur > 0
                if real then                                            -- plain (out of combat): the real one, learned
                    if gcd then learned["@gcd"] = dur else learned[c.n] = dur end
                end
                if not cur or cur.wait or (cur.g or false) ~= gcd or (real and math.abs((cur.t0 + cur.d) - ((st or now) + dur)) > 0.05) then
                    local d = real and dur or (gcd and (learned["@gcd"] or 1.5) or (learned[c.n] or c.tcd or OV.tcdOf(c.id)))
                    -- MEASURED on the Thor (08:30, m12): a cast's first SPELL_UPDATE_COOLDOWN shows the spell on the GCD, its own cooldown comes
                    -- about 0.2 s later; that own cooldown started with the cast, so it is counted from the GCD's start
                    local t0 = (real and st) or now
                    if not real and not gcd and cur and cur.g and now - cur.t0 < cur.d then t0 = cur.t0 end
                    local w = not real and not gcd and OV.cdWas[c.n] or nil           -- m250: back on its button: from its own start
                    if w and now < w.t0 + w.d then d, t0 = w.d, w.t0 end
                    if d and d > 0 then
                        cdNow[pos] = { d = d, t0 = t0, g = gcd or nil, e = (not real) or nil, n = c.n }
                    else
                        cdNow[pos] = nil                                -- running, but no length known: drawn as nothing rather than a guess
                    end
                    changed = true
                end
            end
        elseif cur then
            if not cur.g then OV.cdWas[cur.n] = cur end
            cdNow[pos] = nil; changed = true
        end
    end
    if changed then cdSend() end
end
-- m81 (the user, 2026-11-04: "about 60% of the time my CD on raptor strike is not showing"): an on-next-swing spell's cooldown starts
-- when the swing LANDS, often inside another spell's GCD, so the one SPELL_UPDATE_COOLDOWN look above missed it or took it for the GCD.
-- The cast landing (UNIT_SPELLCAST_SUCCEEDED, the player) starts the face's cooldown itself, by the spell's NAME (any rank), with its
-- learned / tooltip length; only a real cooldown (over 1.5 s), so a spell without one never gets a made-up timer.
OV.cdCast = CreateFrame("Frame")
pcall(function() OV.cdCast:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
OV.cdCast:SetScript("OnEvent", function(_, _, _, _, spellID)
    pcall(function()
        local id = SN(function() return spellID end)
        local n = id and TS(function() return C_Spell.GetSpellName(id) end)
        if not n then return end
        local now, learned, hit = GetTime(), cdLearned(), false
        local wd = learned[n] or OV.tcdKnown(id)                                  -- m250: cast from anywhere, for a button that is away now
        OV.cdWas[n] = (type(wd) == "number" and wd > 1.5) and { d = wd, t0 = now, n = n } or nil
        for _, pos in ipairs({ 1, 2, 3, 4, 5, 6, 8 }) do
            local c = OV.fightAt(pos)
            if type(c) == "table" and c.n == n then
                local d = learned[n] or c.tcd or OV.tcdOf(c.id)
                if d and d > 1.5 then cdNow[pos] = { d = d, t0 = now, e = true, n = n, cast = true }; hit = true end
            end
        end
        if hit then cdSend() end
    end)
end)
-- m165 A MACRO'S LOOK FOLLOWS WHAT IT WOULD CAST (the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the
-- GCD when using it"): a macro's spell changes with its conditions ([mod], [combat], [harm] / [help] on the target, a form) as the game's
-- own button follows it. Only while one of OUR buttons holds a macro (the faces, the fight layer, a form's own, a stick): on the events
-- that can change it, its look (OV.macLook) again; a change sends the padmap (its pictures; `ms` / `mt`) and drops a face's running
-- cooldown of the spell it no longer casts (the next SPELL_UPDATE_COOLDOWN reads the new one: isOnGCD is trusted only there). Read only.
function OV.macNames()
    local out = {}
    local function add(e) if type(e) == "table" and e.t == "macro" and type(e.n) == "string" then out[e.n] = true end end
    for _, e in pairs(faceStore()) do add(e) end
    for _, e in pairs(OV.ftdb()) do add(e) end
    for _, t in pairs(OV.ffdb()) do if type(t) == "table" then for _, e in pairs(t) do add(e) end end end
    if type(OV.stk.db) == "function" then for _, e in pairs(OV.stk.db()) do add(e) end end
    return out
end
-- a face whose running cooldown is of a spell it no longer casts (its macro's; m250: another form's now): gone, kept for its return; and one whose
-- spell is back and still runs by our own count has it at once - not at the next SPELL_UPDATE_COOLDOWN, which may be a while (sent once)
function OV.cdStale()
    local now, changed = GetTime(), false
    for _, pos in ipairs({ 1, 2, 3, 4, 5, 6, 8 }) do
        local c, cur = OV.fightAt(pos), cdNow[pos]
        local n = type(c) == "table" and type(c.n) == "string" and c.n or nil
        if cur and cur.n ~= n then
            if cur.g and n then cur.n = n                                  -- (the global cooldown is the new spell's too)
            else
                if not cur.g then OV.cdWas[cur.n] = cur end
                cdNow[pos] = nil; cur = nil; changed = true
            end
        end
        local w = (not cur or cur.g) and n and OV.cdWas[n] or nil
        if w and now < w.t0 + w.d and (not cur or w.t0 + w.d > cur.t0 + cur.d) then
            cdNow[pos] = { d = w.d, t0 = w.t0, e = true, n = n, cast = w.cast }; changed = true
        end
    end
    if changed then cdSend() end
    return changed
end
function OV.macWatch()
    local parts = {}
    for n in pairs(OV.macNames()) do
        local lk = OV.macLook(n)
        parts[#parts + 1] = n .. "=" .. (lk and (tostring(lk.i) .. ":" .. tostring(lk.ms) .. ":" .. tostring(lk.mt)) or "-")
    end
    if #parts == 0 then OV.mlSig = nil return false end
    table.sort(parts)
    local sig = table.concat(parts, ",")
    if sig == OV.mlSig then return false end
    OV.mlSig = sig
    if OV.fbLists then OV.fbLists.macs.dirty = true end                -- fb1: a macro's look moved: the Macros grid's list read again
    pcall(OV.cdStale)
    soon()                                                              -- the padmap (deduped: sent only when it changed)
    return true
end
OV.mlw = CreateFrame("Frame")
for _, e in ipairs({ "UPDATE_MACROS", "PLAYER_TARGET_CHANGED", "PLAYER_FOCUS_CHANGED", "MODIFIER_STATE_CHANGED", "PLAYER_REGEN_DISABLED",
                     "PLAYER_REGEN_ENABLED", "UPDATE_SHAPESHIFT_FORM", "SPELLS_CHANGED", "BAG_UPDATE_DELAYED", "PLAYER_ENTERING_WORLD",
                     "UPDATE_STEALTH", "PLAYER_EQUIPMENT_CHANGED" }) do                 -- m166: [stealth]; [equipped] / a worn item's /use
    pcall(function() OV.mlw:RegisterEvent(e) end)
end
-- m166: a /castsequence steps on the player's own cast landing (GetMacroSpell then answers its next spell); [pet] / [nopet] follow
-- the player's pet
for _, e in ipairs({ "UNIT_SPELLCAST_SUCCEEDED", "UNIT_PET" }) do pcall(function() OV.mlw:RegisterUnitEvent(e, "player") end) end
OV.mlw:SetScript("OnEvent", function()
    if OV.mlwQ then return end
    OV.mlwQ = true
    C_Timer.After(0.1, function() OV.mlwQ = false; pcall(OV.macWatch) end)
end)

-- THE TRIGGER (the user 2026-10-01, after batch 24: "follow the exact same logic as the controller expanding, using the start attack"):
-- Home's controller grows while the AUTO-ATTACK runs (PLAYER_ENTER_COMBAT / PLAYER_LEAVE_COMBAT) or an AUTO-REPEAT (START / STOP_
-- AUTOREPEAT_SPELL) or the player is IN COMBAT (PLAYER_REGEN_*). The switch is ON while any of the three is; OFF only when all are over.
-- ON comes either from an attack started out of combat (no lockdown: key changes allowed) or at PLAYER_REGEN_DISABLED (before the
-- lockdown); OFF always comes out of combat (PLAYER_REGEN_ENABLED is after the lockdown; an attack stopping out of combat has none), so the
-- keys can always be put back. ONCE per ON: a second swap-in (an attack starting in a fight) is a no-op (in the fallback layer a second one
-- would overwrite the record). Each change sends the padmap AT ONCE (Home draws the bar's faces from `armed`).
-- B GIVES BACK (the user 2026-10-01: "Out of a fight, B also gives A / X / Y back"): Home's B that shrank the big controller out of a fight
-- sends the `spells` row's "giveback" column (Book.lua); A / X / Y go back to the game's and stay so until the NEXT START (an attack or an
-- auto-repeat starting again, or a fight starting), as Home's controller grows again only then. In a fight B only shrinks (the game locks
-- the keys): refused here too.
local function faceWant() return face.fight or ((face.aa or face.ar) and not face.given) end
local faceWatchFight, keyProbe
-- m20: nothing changes keys here any more. ON / OFF = the router's fight state: the game's own [combat] driver in a fight; out of combat
-- the start-attack / auto-repeat input ("wc-pre") and B's give-back ("wc-given"), set as attributes. `armed` (Home's bar) = the positions
-- bound by the router while the state is on and nothing is given back.
local function faceArmed()
    local on = face.fight or face.aa or face.ar
    local a = {}
    for pos in pairs(face.keys) do
        local b = face.buttons[pos]
        local given = b and TB(function() return b:GetAttribute("wc-given") end)
        if on and R.bound[pos] and not given then a[pos] = "r" end
    end
    return a
end
local function armedKey(a) local t = {} for p, v in pairs(a) do t[#t + 1] = p .. v end table.sort(t) return table.concat(t, ",") end
-- m50: any router button given back right now (A / X / Y or the D-pad: one give-back for all, read from the secure attributes)
fightNow.givenAny = function()
    for _, b in pairs(face.buttons) do if TB(function() return b:GetAttribute("wc-given") end) then return true end end
    for i = 1, 4 do local b = R.dbtn and R.dbtn[i]; if b and TB(function() return b:GetAttribute("wc-given") end) then return true end end
    return false
end
-- the documents' `fight` (the D-pad's In-combat picture): the faces' switch, and nothing given back
fightNow.now = function() return ((face.fight or face.aa or face.ar) and not fightNow.givenAny()) and true or false end
routerAfterClick = function(why)
    local a = faceArmed()
    local sw = fightNow.now()
    if armedKey(a) == armedKey(face.armed or {}) and sw == fightNow.sw then return end
    -- m249: m21's re-arm OUT OF COMBAT (X as Interact or a layer press on a living enemy after a give-back) starts the 4 s clock again:
    -- it lets go like any attack that never becomes a fight (R.aaCheck), so the same X cannot trap the bar again
    if sw and not fightNow.sw and not face.fight and (face.aa or face.ar) and not inCombat() and R.aaArm then pcall(R.aaArm, "rearm") end
    fightNow.sw = sw
    face.armed = a
    face.given = next(a) == nil and (face.fight or face.aa or face.ar) and true or false
    swapSay(face.swapped, why)
    pcall(emit, true); WC.push()
end
local function faceUpdate(why)
    local want = faceWant()
    routerInputs()
    local changed = want ~= face.swapped
    face.swapped = want
    fightNow.sw = (want and not fightNow.givenAny()) and true or false         -- m49 / m50: the documents' `fight` = this switch, nothing given back
    face.armed = faceArmed()
    if changed then
        faceWatchFight(want)
        swapSay(want, why)
        if not want then pcall(C_Timer.After, 1, function() pcall(emit, true); WC.push() end) end
    end
    return changed
end
routerSay = function(why)
    face.armed = faceArmed()
    swapSay(face.swapped, why, { bound = (function() local n = 0 for _ in pairs(R.bound) do n = n + 1 end return n end)(),
                                  refused = face.refused or nil })
end

-- THE MEASUREMENT, read only: `faceswap` at the fight's start and end (each set key's action in the context, `armed`, `late`, what was put
-- back), `facewatch` every 0.5 s of a fight, sent only on change (does the game take a key back mid-fight?), and `facecast` (each press that
-- REACHES our button).
local watch = { last = nil, ticker = nil }
local function faceWatch()
    if next(face.keys) == nil then return end
    local ctx = bindCtx()
    local k = {}
    for pos, key in pairs(face.keys) do k[tostring(pos)] = TS(function() return GetBindingAction(key, true) end) or "" end
    local doc = WC.encode({ type = "facewatch", v = PV, fight = fightNow.sw or nil, k = k })
    if doc ~= watch.last then watch.last = doc; WC.send(doc); WC.push() end
end
faceWatchFight = function(on)
    if watch.ticker then pcall(function() watch.ticker:Cancel() end); watch.ticker = nil end
    watch.last = nil
    watch.n = 0
    if on and next(face.keys) ~= nil then
        local ok, t = pcall(C_Timer.NewTicker, 0.5, function()
            pcall(faceWatch)
            -- the padmap (with `armed`) again every 15 s while switched: a lost one corrects itself (Home's safety ask)
            watch.n = (watch.n or 0) + 1
            if watch.n % 30 == 0 then pcall(emit, true); WC.push() end
        end)
        if ok then watch.ticker = t end
    end
end

-- THE KEY PROBE (m18; the user 2026-10-01: "Read-only probe first"). MEASURED: since the game's build changed at 18:15 (1.60.1.70009 ->
-- 70170) its gamepad context ignores every change of A / X / Y. READ ONLY -- nothing here changes a key, a binding, a context or a
-- setting: what this build offers. `keyprobe` parts: "head" (the build; every global function whose name holds "Binding" and whether
-- it is the game's own; C_KeyBindings' function names; the binding contexts and what C_KeyBindings' Get / Is ... Context functions
-- answer for each; the face keys' action in every context), "rows" (the game's binding rows that name the gamepad or the face
-- commands), "docs" i / n (the game's generated API documentation of every binding function: arguments, returns, flags; the
-- documentation add-on is pure data, loaded on demand). Once per PadMap version (WowCompanionSpellsDB.keyProbe), out of combat.
local KP_KEYS = { "PAD1", "PAD2", "PAD3", "PAD4", "PADLTRIGGER", "PADRTRIGGER", "PADLSHOULDER", "PADRSHOULDER" }
local KP_CMD = { "GAMEPAD", "JUMP", "INTERACT", "INSPECT" }
local function kpSend(doc) pcall(function() WC.send(WC.encode(doc)) end) end
-- (false is an answer: never "x and v or nil")
local function kpScalar(v) local t = type(v); if t == "string" or t == "number" or t == "boolean" then return v end return nil end
keyProbe = function(force)
    if inCombat() then return nil end
    local db = type(_G.WowCompanionSpellsDB) == "table" and _G.WowCompanionSpellsDB or nil
    if not db or (db.keyProbe == PV and not force) then return nil end
    local head = { type = "keyprobe", v = PV, part = "head" }
    pcall(function() local a, b, c, d = GetBuildInfo(); head.build = { kpScalar(a), kpScalar(b), kpScalar(c), kpScalar(d) } end)
    -- every global function with "Binding" in its name (this build's own list, nothing named by hand), the game's own or not
    local glob = {}
    pcall(function()
        for k, v in pairs(_G) do
            if type(k) == "string" and type(v) == "function" and k:find("Binding", 1, true) then
                local ok, sec = pcall(issecurevariable, k)
                glob[k] = (ok and sec) and true or false
            end
        end
    end)
    head.glob = glob
    local api = {}
    if type(_G.C_KeyBindings) == "table" then
        for k, v in pairs(_G.C_KeyBindings) do if type(v) == "function" then api[#api + 1] = k end end
        table.sort(api)
    end
    head.api = api
    local ctxs = {}
    local e = _G.Enum and _G.Enum.BindingContext
    if type(e) == "table" then for k, v in pairs(e) do if type(v) == "number" then ctxs[k] = v end end end
    head.ctx = ctxs
    -- only C_KeyBindings' readers about contexts (Get... / Is... with "Context" in the name), asked for each context
    local q = {}
    for _, name in ipairs(api) do
        if (name:find("^Get") or name:find("^Is")) and name:find("Context", 1, true) then
            local r = {}
            for cn, cv in pairs(ctxs) do
                local ok, a = pcall(_G.C_KeyBindings[name], cv)
                if not ok then r[cn] = "error" elseif kpScalar(a) == nil then r[cn] = "nil" else r[cn] = a end
            end
            q[name] = r
        end
    end
    head.ctxq = q
    -- the face keys and the triggers: the effective action, the plain layer's, each context's
    local keys = {}
    for _, k in ipairs(KP_KEYS) do
        local r = { eff = TS(function() return GetBindingAction(k, true) end) or "", plain = readKey(k, nil) }
        for cn, cv in pairs(ctxs) do r[cn] = readKey(k, cv) end
        keys[k] = r
    end
    head.keys = keys
    kpSend(head)
    -- the game's binding rows that name the gamepad or the face commands (index, command, category, keys)
    local rows = {}
    pcall(function()
        local n = GetNumBindings()
        for i = 1, (type(n) == "number" and n or 0) do
            local cmd, cat, k1, k2 = GetBinding(i)
            local hit = type(cmd) == "string" and (tostring(k1):find("PAD", 1, true) or tostring(k2):find("PAD", 1, true))
            if type(cmd) == "string" and not hit then
                for _, w in ipairs(KP_CMD) do if cmd:find(w, 1, true) then hit = true; break end end
            end
            if hit and #rows < 120 then rows[#rows + 1] = { i = i, c = cmd, g = kpScalar(cat), k1 = kpScalar(k1), k2 = kpScalar(k2) } end
        end
    end)
    kpSend({ type = "keyprobe", v = PV, part = "rows", rows = rows })
    -- the game's generated API documentation (pure data) for every function with "Binding" in its name or in C_KeyBindings
    local docs, how = {}, nil
    pcall(function()
        if type(_G.APIDocumentation) ~= "table" and _G.C_AddOns and _G.C_AddOns.LoadAddOn then
            local ok, loaded, why = pcall(_G.C_AddOns.LoadAddOn, "Blizzard_APIDocumentationGenerated")
            how = { ok = ok, loaded = kpScalar(loaded), why = kpScalar(why) }
        end
        local sys = type(_G.APIDocumentation) == "table" and _G.APIDocumentation.systems
        for _, sy in ipairs(type(sys) == "table" and sys or {}) do
            local ns = type(sy.Namespace) == "string" and sy.Namespace or nil
            for _, fn in ipairs(type(sy.Functions) == "table" and sy.Functions or {}) do
                local name = type(fn.Name) == "string" and fn.Name or ""
                if ns == "C_KeyBindings" or name:find("Binding", 1, true) then
                    local d = { ns = ns, sys = kpScalar(sy.Name), n = name, a = {}, r = {}, f = {} }
                    for _, a in ipairs(type(fn.Arguments) == "table" and fn.Arguments or {}) do
                        d.a[#d.a + 1] = tostring(a.Name) .. ":" .. tostring(a.Type) .. (a.Nilable and "?" or "")
                    end
                    for _, a in ipairs(type(fn.Returns) == "table" and fn.Returns or {}) do
                        d.r[#d.r + 1] = tostring(a.Name) .. ":" .. tostring(a.Type) .. (a.Nilable and "?" or "")
                    end
                    for k, v in pairs(fn) do
                        if k ~= "Name" and k ~= "Type" and kpScalar(v) ~= nil then d.f[k] = v end
                    end
                    docs[#docs + 1] = d
                end
            end
        end
    end)
    local per = 20
    local n = math.max(1, math.ceil(#docs / per))
    for i = 1, n do
        local part = {}
        for j = (i - 1) * per + 1, math.min(i * per, #docs) do part[#part + 1] = docs[j] end
        kpSend({ type = "keyprobe", v = PV, part = "docs", i = i, n = n, load = (i == 1) and how or nil, fns = part, total = #docs })
    end
    db.keyProbe = PV
    pcall(WC.push)
    return true
end

-- place what the cursor holds, then read the slot back: true only when it now holds what was meant (PlaceAction answers nothing itself)
local function place(s, kind, id)
    CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
    CALL(function() return ClearCursor() end)
    local now = readSlot(s)
    return now.kind == kind and now.id == id
end

-- ---------------------------------------------------------------- start attack on cast: the conversion
-- m36: the character's first login after the change: the old shared record's slots that THIS character's bar proves (the slot holds our
-- attack macro for that very spell) become its own; the rest belonged to other characters. Once per character.
local function attackAdopt()
    local db = _G.WowCompanionSpellsDB
    local old = type(db) == "table" and type(db.attack) == "table" and type(db.attack.slots) == "table" and db.attack.slots or nil
    if not whoKey() then return 0 end
    local a = attackDB()
    if a.adopted then return 0 end
    local n = 0
    for s, rec in pairs(old or {}) do
        if a.slots[s] == nil and type(rec) == "table" and type(rec.n) == "string" then
            local now = readSlot(s)
            if now.sa and now.n == rec.n then a.slots[s] = { id = rec.id, n = rec.n }; n = n + 1 end
        end
    end
    a.adopted = true
    return n
end

-- the setting applied (out of combat): the overlay (m52): the router's attack lines (routerMacros) and keys (routerBind); attributes change
-- out of combat only. m247: the old conversion into "DS Attack" macros is gone (paused since m40); our old ones go by the clean-up
local function attackApply()
    local a = attackDB()
    if inCombat() then a.pending = true return false, "combat" end
    a.pending = nil
    a.full, a.user, a.refused = nil, nil, nil
    pcall(faceSetup)
    pcall(routerMacros)
    OV.rebind = true
    return true
end
-- after a Controller-tab change on slot s (`was` = what was there): our old attack macro let go (m247: nothing is converted any more)
local function attackAfter(s, was)
    if inCombat() then return end
    if was and was.sa then
        attackDB().slots[s] = nil
        dropIfUnused(was.mi, s)
    end
end

-- ---------------------------------------------------------------- THE D-PAD ROOM BAR (m25)
-- m24 put DS Bar commands into LT+RT slots; the user 2026-10-02: "I don't like this on zlzr, I want this to work just like the in combat
-- bar, and have its own group page that is on the default layer out of combat" -> the router's mode above (no slots). Home's Settings row
-- switches it by our two spells-row columns (Book b15: "dpad-on" / "dpad-off"); Home asks once per character; Cast draws the page.
local function commandBy(key) for _, c in ipairs(COMMANDS) do if c.key == key then return c end end end
-- OURS: the slot holds the macro of that exact name AND our exact body (a player's macro of the same name with another body is not ours)
local function dpadOurs(s, c)
    local r = readSlot(s)
    if r.kind ~= "macro" or r.n ~= macroName(c) or type(r.id) ~= "number" then return false end
    local ok, _, _, body = CALL(function() return GetMacroInfo(r.id) end)
    return ok and WC.isPlain(body) and type(body) == "string" and trim(body) == c.body or false
end
-- m178: the mirror bit for this character, remembered at once; bound now out of combat, after the fight in one (the router's check)
R.dpadMirror = function(on)
    local k = whoKey()
    if not k then return false, "no character" end
    R.rbmDB()[k] = on and 1 or 0                                       -- m180: off is 0, never a deleted entry (the sync merge keeps it)
    if not inCombat() then routerBind("rbm") end
    soon()
    return true
end
-- m179 THE COMBAT BAR ON THE TOP SCREEN (SPEC.txt section 11, D1 / D7): this character's flag (WowCompanionSpellsDB.ctop[name-realm] = 1;
-- none = off, the bottom band's Grow / Same size), set by Book b75's page-3 codes 11 off / 12 on. Only ActionBar's picture reads it (the
-- Wings, nbar7): no binding, no attribute, nothing secure - so it is remembered at once, in a fight too. `ct` in dpadState says it.
R.ctopDB = function()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.ctop) ~= "table" then db.ctop = {} end
    return db.ctop
end
R.ctopOn = function()
    local k = whoKey()
    return k ~= nil and R.ctopDB()[k] == 1
end
R.combatTop = function(on)
    local k = whoKey()
    if not k then return false, "no character" end
    R.ctopDB()[k] = on and 1 or 0                                      -- m180: off is 0 (as rbm), read as == 1
    soon()
    return true
end
-- m187 THE CAST BAR IN A TOP-SCREEN FIGHT: this character's "Cast bar in fights" (WowCompanionSpellsDB.ctcb[name-realm] = 1 = Top screen;
-- 0 / none = Bottom screen, the default), set by Book b77's page-3 codes 24 off / 25 on. Read only by ActionBar nbar13 (with ctop on, the
-- Wings' fight shows the game's own casting bar through Hub hub76 and keeps the Wings' swing lines; off, both stay on the bottom screen).
-- A display flag like ctop: no binding, no attribute - remembered at once, in a fight too. `cc` in dpadState says it.
R.ctcbDB = function()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.ctcb) ~= "table" then db.ctcb = {} end
    return db.ctcb
end
R.ctcbOn = function()
    local k = whoKey()
    return k ~= nil and R.ctcbDB()[k] == 1
end
R.combatCastTop = function(on)
    local k = whoKey()
    if not k then return false, "no character" end
    R.ctcbDB()[k] = on and 1 or 0
    soon()
    return true
end
-- m190 THE SWING WITH OUR TOP CAST BAR (the user, 2026-11-24: Cast bar in fights = Top screen is our own bar above the HUD, the swing
-- line over it - "With the cast bar on top"; the swing follows the cast bar's choice, never both screens): this character's swing line
-- with it on or off (WowCompanionSpellsDB.ctsw[name-realm] = 0 = off; none / 1 = on, the default), the app's Settings > Home "Swing
-- timer" sent by Book b78's page-3 codes 26 off / 27 on (out of combat, re-sent until `cs` says it, as ctcb). Read only by ActionBar
-- nbar18. A display flag like ctcb: remembered at once, in a fight too. `cs` in dpadState says it. m188's read of the GAME's own swing
-- timer (Edit Mode's ShowSwingTimer, `gsw`, gameSwingOn) is gone with nbar14's gate on it: the swing goes where the cast bar goes now.
R.ctswDB = function()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.ctsw) ~= "table" then db.ctsw = {} end
    return db.ctsw
end
R.ctswOn = function()
    local k = whoKey()
    return k == nil or R.ctswDB()[k] ~= 0
end
R.combatCastSwing = function(on)
    local k = whoKey()
    if not k then return false, "no character" end
    R.ctswDB()[k] = on and 1 or 0
    soon()
    return true
end
-- m198 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should also
-- display the top screen ui so that its easy to visualize. Likewise the party mode should show a full party on the top screen"): the app's
-- Edit Home, on its In combat tab with a Top-screen pick or on its Party mode tab, asks for a PREVIEW by Book b85's page-3 codes 32-39
-- (32 none; 33 In combat: the Wings, 34 + our top cast bar, 35 + its swing; 36 Party mode: a full party, 37 + the Wings, 38 + the cast
-- bar, 39 + its swing - the picks being edited, never the saved flags). DISPLAY ONLY and IN MEMORY ONLY: no saved variable, no binding, no
-- attribute; read by ActionBar nbar23 (the Wings, our top bar), Hub hub79 (four placeholder rows) and Trail prd25 (the HUD held, Party
-- mode's lay) through WC.padMap.preview() - each of them shows its own plain frames for it. Refused in a fight; dropped the moment a fight
-- starts (PLAYER_REGEN_DISABLED, the lockdown or the player in combat: preview() answers nil from then on) and never back by itself; gone
-- after PV_TTL s without a word from the app (an app that died with Edit open) and at a /reload; hidden (not dropped) while the top
-- layout editor is open (it shows the real pieces). `pv` in dpadState says it (0 = none):
-- the app re-sends until it matches, as for ct / cc / cs.
R.PV_TTL = 900                  -- (the app renews a preview still wanted every 600 s: EditPreview.RENEW_MS)
R.PV_LOOK = { [33] = { wings = true }, [34] = { wings = true, cast = true }, [35] = { wings = true, cast = true, swing = true },
              [36] = { party = true }, [37] = { party = true, wings = true }, [38] = { party = true, wings = true, cast = true },
              [39] = { party = true, wings = true, cast = true, swing = true } }
-- (no closure made: preview() is asked every frame)
R.pvNow = function() local ok, t = pcall(GetTime); return (ok and type(t) == "number") and t or 0 end
R.pvFight = function()
    if fightNow.on then return true end
    local okL, l = pcall(InCombatLockdown)
    if okL and l == true then return true end
    local okC, c = pcall(UnitAffectingCombat, "player")
    return okC and c == true
end
R.pvDrop = function()
    if R.pv == nil then return end
    R.pv = nil
    soon()
end
R.editPreview = function(code)
    if code ~= 32 and (R.PV_LOOK[code] == nil or R.pvFight()) then return false end
    if code == 32 then R.pvDrop() return true end
    local t = R.pvNow()
    local was = R.pv and R.pv.c
    R.pv = { c = code, at = t }
    if was ~= code then soon() end
    return true
end
-- the preview now: nil, or { c, party, wings, cast, swing } - one table per code, made once (the readers ask every frame and only read it)
R.PV_OUT = {}
for c, l in pairs(R.PV_LOOK) do
    R.PV_OUT[c] = { c = c, party = l.party == true, wings = l.wings == true, cast = l.cast == true, swing = l.swing == true }
end
R.preview = function()
    local p = R.pv
    if p == nil then return nil end
    local t = R.pvNow()
    if R.pvFight() or t - p.at > R.PV_TTL or t < p.at then R.pvDrop() return nil end
    local L = rawget(WC, "lay")
    if type(L) == "table" and rawget(L, "editing") == true then return nil end   -- (the top layout editor: the real pieces)
    return R.PV_OUT[p.c]
end
R.pvCode = function() R.preview(); return R.pv and R.pv.c or 0 end     -- (the code shown or hidden by the layout editor; 0 = none)
-- issue 699: the glyph set the app sent (after Book b99's code 33, WowCompanionSpellsDB.padGlyphs): 0 Nintendo, 1 Xbox, 2 PlayStation, -1 none yet
function R.glyphSet()
    local db = _G.WowCompanionSpellsDB
    local g = type(db) == "table" and db.padGlyphs
    return g == "rev" and 0 or g == "ltr" and 1 or g == "shp" and 2 or -1
end
-- ... set by the app (Book b99's code 33 then 10 + [code]): 0 Nintendo, 1 Xbox, 2 PlayStation; kept in the add-on's own saved table
function R.glyphSetTo(code)
    local v = ({ [0] = "rev", [1] = "ltr", [2] = "shp" })[code]
    if not v then return false end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    _G.WowCompanionSpellsDB.padGlyphs = v
    return true
end
-- m250 WHERE THE FACES SIT, the app's ABXY location: 0 Nintendo (also with none kept: the default), 1 Xbox. It came only when the Controller
-- or Spellbook room was opened by touch, so single screen mode's bars stayed Nintendo's. Set by the app (Book b112's code 33 then 13 + [code])
-- through the room's own setter; read by the drawing and the rooms' cursor walk alone, never by what a button does
function R.padPos()
    local db = _G.WowCompanionSpellsDB
    return type(db) == "table" and db.padLayout == "plain" and 1 or 0
end
function R.padPosTo(code)
    if code ~= 0 and code ~= 1 then return false end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local was = R.padPos()
    local ptc = WC.padTabCtl
    if type(ptc) == "table" and type(ptc.setLayout) == "function" then pcall(ptc.setLayout, code == 0) end
    _G.WowCompanionSpellsDB.padLayout = code == 1 and "plain" or "swap"
    if was ~= code then soon() end                                      -- (said back at once: the app asks no second time)
    return true
end

-- m199 SINGLE SCREEN MODE (the user, 2026-11-25: "a single screen mode where the game shifts to the top screen when a button is pushed. We
-- need to rebuild all of our menus and features to work on the top screen when single screen mode is selected"): the app runs DS
-- Forever on the TOP screen, over the game, and no bottom screen carries the cast bar or the band. The app tells the MODE by Book b86's
-- fourth page (0 off / 1 on); R.single holds it IN MEMORY ONLY - no saved variable, no binding, no attribute - with a lease of SS_TTL s
-- (the app renews it every 600 s: SingleTop.RENEW_MS; an app that died with the mode on lets it lapse; an expired lease in a fight lasts
-- until the fight's end) and none after a /reload. While it is on: combatTopOn / combatCastTopOn answer true (ActionBar's Wings and our
-- top cast bar in fights, whatever this character's saved Top-screen flags say - those stay the player's two-screen choice), single() is
-- ActionBar nbar25's word (our top cast bar for every cast of the player, out of fights too). `ss` in dpadState says it (1 / 0); the
-- padmap's ct / cc keep saying the saved flags, so the app's two-screen Home logic stays honest.
R.SS_TTL = 900
R.single = { on = false, at = 0 }
R.singleSet = function(on)
    local was = R.single.on == true
    if on then R.single.on, R.single.at = true, R.pvNow() else R.single.on, R.single.at = false, 0 end
    if was ~= (on == true) then soon() end
    return true
end
-- m210 SINGLE SCREEN MODE'S LAYOUT EDITOR (Book b91): the Wings' place for single screen mode, six values 0-39 (20 = ActionBar's own
-- place): Home layout's spread / lift / scale, then Combat layout's (the app's SingleLayout.wingsWire). IN MEMORY ONLY - no saved
-- variable, no binding, no attribute; a /reload puts them back to 20 and the app sends them again from `wp` - display only: ActionBar
-- nbar37 lays our Wings by them while single screen mode is on (R.singleOn)
R.wp = { 20, 20, 20, 20, 20, 20 }
R.wingsSet = function(f, v)
    if type(f) ~= "number" or type(v) ~= "number" or f < 1 or f > 6 or v < 0 or v > 39 then return false end
    f, v = math.floor(f), math.floor(v)
    if R.wp[f] ~= v then R.wp[f] = v; soon() end
    return true
end
-- m215 THE WINGS' FADE (Book b93's fourth-page code 28 and its value; the user, 2026-12-01: "When a menu opens the Wings fade out, not
-- lift"): the app says one of its menus (the DS menu's row, a room, Home's stage) is up over the game. IN MEMORY ONLY - no saved variable,
-- no binding, no attribute; a /reload says 0 and the app sends it again from `mu`. Display only: ActionBar nbar40 fades our Wings out while
-- menuUp() - single screen mode on (its lease's end ends the fade too)
R.menu = { on = false }
R.menuFade = function(on)
    if type(on) ~= "boolean" then return false end
    if R.menu.on ~= on then R.menu.on = on; soon() end
    return true
end
R.menuUp = function() return R.menu.on == true and R.singleOn() end
-- m221 COOLDOWN NUMBERS (Book b98's fourth-page codes 35 off / 36 on; the user, 2026-12-05: "We need to add a setting to show cooldown
-- numbers on both the tap to cast bar and action bar. My preference is that it hides but others may want it"): the app's Settings >
-- Controller > Buttons "Cooldown numbers", OFF by default. IN MEMORY ONLY - no saved variable, no binding, no attribute, no CVar (never
-- the game's countdownForCooldowns); a /reload says 0 and the app sends it again from `cn`. Display only: handed at once to ActionBar
-- nbar42 (WC.cdnSet), whose bar (the Nintendo bar and its Wings) draws the numbers
R.cdn = { on = false }
R.cdNumbers = function(on)
    if type(on) ~= "boolean" then return false end
    if R.cdn.on ~= on then R.cdn.on = on; soon() end
    local f = rawget(WC, "cdnSet")
    if type(f) == "function" then pcall(f, on) end
    return true
end
-- m224 THE APP DRAWS THE TOP WINGS (Book b99's fourth-page code 33, the next column 1 / 0; the user's pick 2026-12-05 "App draws both":
-- the top half of the slide and the bottom half as ONE piece, the same icons on both screens): the app's own layer over the game draws
-- the top screen's Wings with the band's art, and ActionBar nbar45 hides its own Wings' look while this holds (WC.padMap.appWingsOn;
-- display only: the Wings frames take no mouse, no secure template). IN MEMORY ONLY - no saved variable, no binding, no CVar; a LEASE
-- the app renews (R.AW_TTL: a gone app = the add-on's Wings again), never ended inside a fight (the Wings would jump mid-fight); a
-- /reload says 0 and the app sends it again from `aw`
R.AW_TTL = 900
R.aw = { on = false, at = 0 }
R.appWings = function(on)
    if type(on) ~= "boolean" then return false end
    local s = R.aw
    if s.on ~= on then s.on = on; soon() end
    s.at = on and R.pvNow() or 0
    return true
end
R.appWingsOn = function()
    local s = R.aw
    if s.on ~= true then return false end
    local t = R.pvNow()
    if (t - s.at > R.AW_TTL or t < s.at) and not R.pvFight() then s.on, s.at = false, 0; soon(); return false end
    return true
end
R.singleOn = function()
    local s = R.single
    if s.on ~= true then return false end
    local t = R.pvNow()
    if (t - s.at > R.SS_TTL or t < s.at) and not R.pvFight() then s.on, s.at = false, 0; soon(); return false end   -- m200: said at once
    return true
end
-- the switch: true / false for this character, remembered; refused in a fight (no binding change then; one red pulse)
local function dpadSet(on)
    local op = on and "dpad-on" or "dpad-off"
    if inCombat() then ack(op, false, "combat") return false, "combat" end
    local k = whoKey()
    if not k then ack(op, false, "no character") return false, "no character" end
    dpadDB()[k] = on and true or false
    routerBind("dpad")
    local st = dpadState()
    local ok = (not on and not st.on) or (on and (st.on or st.aside ~= nil))
    ack(op, ok, not ok and "refused" or nil)
    soon()
    return ok
end
-- THE ZL+ZR CLEANUP (the user's pick "Remove them too"): LT+RT (set 4), page 1, D-pad left / up / right lose OUR DS Bar Left / Open /
-- Right (m24's DS Bar Open of 2026-10-02 12:31 and the user's own of 09-30), ONCE per character, out of combat. A player's macro of that
-- name with another body stays; a slot filled again later is never touched again. Bars still loading (nothing on any slot): not yet.
local ZL_SIDES = { { pos = 1, side = "left", key = "DSBARLEFT" }, { pos = 2, side = "up", key = "DSBAROPEN" },
                   { pos = 3, side = "right", key = "DSBARRIGHT" } }
local function zlDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.dpadZL) ~= "table" then db.dpadZL = {} end
    return db.dpadZL
end
local function barsLoaded()
    for a = 1, LAST_ACTION_SLOT do
        local ok, kind = CALL(function() return GetActionInfo(a) end)
        if ok and WC.isPlain(kind) and kind ~= nil then return true end
    end
    return false
end
local function zlClean()
    if inCombat() then return false end
    local k = whoKey()
    if not k or type(zlDB()[k]) == "table" then return false end
    if not barsLoaded() then return false end
    local undone, failed = {}, false
    for _, d in ipairs(ZL_SIDES) do
        local s, c = storage(1, 4, d.pos), commandBy(d.key)
        if s and c and dpadOurs(s, c) then
            CALL(function() return ClearCursor() end)
            CALL(function() return (WC.slotPickup or PickupAction)(s) end)
            CALL(function() return ClearCursor() end)
            if readSlot(s).kind == "none" then undone[#undone + 1] = d.side else failed = true end
        end
    end
    if not failed then zlDB()[k] = { undone = undone } end
    if #undone > 0 then soon() end
    return #undone > 0
end
-- m39 (the user's report 2026-10-09: "you seem to have hardcoded some text about shaman skills"): THE 10-05 REPAIR (m28) IS RETIRED. It
-- was a one-time fix of the user's own Shaman bar (its done record is left in the saved file, unread), the only class-specific code
-- path left, and on every NEW character it answered "state changed" once.
-- the padmap's `dpad` (Home's prompt and Settings row, Cast's page): on = the router holds the bare D-pad for the layout RIGHT NOW (this
-- character wants it, not aside, no room holding, the keys read back, the layout on the buttons) -- m29: in fights too; want (nil = never
-- asked); cols; who; d = position -> what it does (m29: "1" chat, "2" radial, "3" map, "4" home); aside; undone = the ZL+ZR cleanup
startState = function()
    return { key = R.skey, bound = R.sbound, aside = R.aside or nil, menu = menuArmed() or nil, why = (not R.sbound) and R.swhy or nil,   -- m160: why
             over = R.startGame() and "game" or nil }                                                                   -- m161
end
dpadState = function()
    local want = dpadWant()
    local on = false
    -- m29: in fights too; never while a room holds the controller (its room mode gets the D-pad) or the router steps aside
    if want == true and not R.aside and not roomHolder() then
        on = true
        for pos in pairs(ROOMBAR) do
            local b, key = R.dbtn[pos], R.keys[pos]
            if not (b and key and TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())
                    and TS(function() return b:GetAttribute("wc-roombar") end)
                    and TS(function() return b:GetAttribute("wc-mode") end) ~= "room") then on = false end
        end
    end
    local d = {}
    local rbT = R.rbTable or R.roomBar()                                -- m178: what the keys do (the table last bound)
    for pos, x in pairs(rbT) do d[tostring(pos)] = x.dir end
    local n, r = who()
    local k = whoKey()
    local z = k and zlDB()[k]
    -- m180 (Safety k10): the key's source and diagnostics, and the one-time question's candidates while it is ambiguous
    local ki = type(WC.charKeyInfo) == "function" and WC.charKeyInfo() or { rs = WC.charKeySource(), rh = WC.charKeyHint and WC.charKeyHint() or nil }
    return { on = on, want = want, cols = WC.spellsDpadCols, who = n and { n = n, r = r, rs = ki.rs, rh = ki.rh, c = playerClass(), rr = ki.rr,
             nc = ki.nc, uc = ki.uc, gs = ki.gs, pk = (not k) and ki.pk or nil, ls = ki.ls, ad = k and ki.ad or nil } or nil, d = d,
             m = (rbT == R.RB_M) and 1 or 0,
             ct = k and (R.ctopOn() and 1 or 0) or nil,                          -- m179: the top-screen combat bar's flag; m181: nil while no key (not "off")
             cc = k and (R.ctcbOn() and 1 or 0) or nil,                          -- m187: "Cast bar in fights: Top screen" (nil while no key)
             cs = k and (R.ctswOn() and 1 or 0) or nil,                          -- m190: the swing with our top cast bar (nil while no key)
             pv = R.pvCode(),                                                     -- m198: Edit Home's top-screen preview (0 = none)
             ss = R.singleOn() and 1 or 0,                                        -- m199: single screen mode (the app's, in memory only)
             wp = table.concat(R.wp, ","),                                        -- m210: the Wings' place for single screen mode (in memory only)
             mu = R.menuUp() and 1 or 0,                                          -- m215: the Wings faded out for an app menu (in memory only)
             cn = R.cdn.on and 1 or 0,                                            -- m221: the cooldown numbers (the app's, in memory only)
             aw = R.appWingsOn() and 1 or 0,                                      -- m224: the app draws the top Wings (a lease, in memory only)
             gs = R.glyphSet(),                                                   -- issue 699: the Button glyphs the app sent (issue 699; -1 none yet)
             pl = R.padPos(),                                                     -- m250: the ABXY location held (0 Nintendo, 1 Xbox)
             aside = (want == true and R.aside) or nil, undone = type(z) == "table" and #z.undone > 0 and z.undone or nil }
end


-- ---------------------------------------------------------------- m41 S1: THE CLEAN-UP, per character, on the player's word
-- The user's pick 2026-10-09: "a 'Clean up this character' button in the Controller room's DS tab lists exactly what goes; one yes per
-- character". What the companion put into THIS character's setup before m40, found by name AND body (a player's macro is never touched):
--   * a slot holding "DS Attack <slot>"  -> its exact spell back (the record's id, else the spell the macro casts), the macro deleted;
--   * a slot holding "DS Combat <slot>"  -> its "otherwise" spell or item back (empty when it had none), the macro deleted;
--   * a slot holding a General "DS <command>" macro -> the command becomes this character's OVERLAY entry there (m41: so the button keeps
--     doing it, e.g. "DS Spell Radial"), the slot emptied;
--   * every character macro "DS Attack" / "DS Combat" of ours, deleted.
-- The plan is a "padclean" document (sent at login and on request) so the room can name every item before the one yes; out of combat only.
-- m42 THE SHARED ONES (the user's answer 2026-10-09: "Last, separately": "Each character's cleanup moves its own buttons to the never-saved
-- layer but leaves the shared macros. Once no character still uses them, the DS tab offers "Delete shared DS macros" with its own
-- confirmation."): the account-wide General macros of ours ("DS Bar Left", "DS Spell Radial" ...: our names with our bodies) are NOT
-- deleted by a character's clean-up. Every plan notes whether THIS character still has one on ANY action slot (genUse[name-realm]); the
-- doc's "shared" names them, the characters that still hold one ("users") and the characters DS Forever knows but has not checked since
-- this update ("unchecked"); "ok" once no checked character holds one. Their own run deletes only them, refused while one is held.
local CLEAN = (function()
    local GENERAL_DS = {}
    for _, c in ipairs(COMMANDS) do GENERAL_DS[c.mn] = c end
    local MACRO_SLOTS = 150                 -- the game's macro list: 120 account-wide, 30 per character
    -- m45 (the user's ruling: "deletes ONLY its own old DS macros"): EVERY line must be one our builders write (attackLines /
    -- attackBody / combatBody, any build's); one line of the player's own (a /say, an edit) makes the macro the player's: never deleted
    local OWN_LINE = { "^#showtooltip$", "^/target %[[^%]]*%]%[[^%]]*%] softenemy$", "^/startattack$", "^/startattack %[[^%]]*%]$",
                       "^/click %[[^%]]*%] WowCompanionFaceRearm$", "^/click WowCompanionFaceRearm$", "^/cast .+$", "^/use .+$" }
    local function ownBody(body)
        for line in (body .. "\n"):gmatch("([^\n]*)\n") do
            local l = trim(line)
            if l ~= "" then
                local mine = false
                for _, pat in ipairs(OWN_LINE) do if l:find(pat) then mine = true break end end
                if not mine then return false end
            end
        end
        return true
    end
    local function ourMacro(i)
        local ok, n, _, body = CALL(function() return GetMacroInfo(i) end)
        if not ok or type(n) ~= "string" or not WC.isPlain(n) or not WC.isPlain(body) or type(body) ~= "string" then return nil end
        if isAttackName(n) and parseAttack(body) and ownBody(body) then return "char", n end
        if isCombatName(n) and parseCombat(body) and ownBody(body) then return "char", n end
        local c = GENERAL_DS[n]
        if c and trim(body) == trim(c.body) then return "general", n end
    end
    local function genDB()
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local db = _G.WowCompanionSpellsDB
        if type(db.genUse) ~= "table" then db.genUse = {} end
        return db.genUse
    end
    -- m42: this character has one of the shared macros on ANY action slot (not only the pad's), by its name (this client reports a
    -- macro that resolves to a spell as the spell; GetActionText still names the macro)
    local function holdsShared()
        local function has(s)
            local n = TS(function() return GetActionText(s) end)
            return n and GENERAL_DS[n] and true or false
        end
        for s = 1, 180 do if has(s) then return true end end           -- the bars
        for page = 1, PAGES do                                          -- the gamepad's own storage slots (above 180)
            for set = 1, SETS do
                for pos = 1, POSITIONS do
                    local s = storage(page, set, pos)
                    if s and s > 180 and has(s) then return true end
                end
            end
        end
        return false
    end
    -- the characters DS Forever knows (any of its per-character records), "Name-Realm"
    local function knownChars()
        local db, out = _G.WowCompanionSpellsDB, {}
        if type(db) ~= "table" then return out end
        for _, t in ipairs({ db.faceBy, db.attackBy, db.dpad, db.dpadZL, db.binds, db.ccOff, db.cmdBy, db.genUse, db.formFightBy,
                             db.smartBuffs }) do
            if type(t) == "table" then
                for k in pairs(t) do if type(k) == "string" and k:find("-", 1, true) then out[k] = true end end
            end
        end
        return out
    end
    local function sharedState()
        local st = { names = {}, users = {}, unchecked = {} }
        for i = 1, MACRO_SLOTS do
            local where, n = ourMacro(i)
            if where == "general" then st.names[#st.names + 1] = n end
        end
        local use = genDB()
        for k in pairs(knownChars()) do
            if use[k] == true then st.users[#st.users + 1] = k elseif use[k] == nil then st.unchecked[#st.unchecked + 1] = k end
        end
        table.sort(st.users); table.sort(st.unchecked)
        st.ok = #st.names > 0 and #st.users == 0
        return st
    end
    local function cleanupPlan()
        local plan = { slots = {}, char = {}, general = {} }
        if not whoKey() then return plan end
        genDB()[whoKey()] = holdsShared()                               -- m42: checked now
        local seen = {}
        for page = 1, PAGES do
            for set = 1, SETS do
                for pos = 1, POSITIONS do
                    local s = (not fixed(set, pos)) and storage(page, set, pos)
                    if s and not seen[s] then
                        seen[s] = true
                        local now = readSlot(s)
                        local mname = (now.kind == "macro" or now.kind == "combat" or now.sa) and TS(function() return GetActionText(s) end) or nil
                        local e = { s = s, page = page, set = set, pos = pos, what = mname }
                        if now.sa then
                            local rec = attackDB().slots[s]
                            e.kind, e.back, e.id = "attack", now.n, (type(rec) == "table" and rec.n == now.n and rec.id) or now.id
                        elseif now.kind == "combat" then
                            local o = now.o
                            e.kind, e.back = "combat", o and o.n or nil
                            if now.c and now.c.n then e.fight, e.fid, e.fi = now.c.n, now.c.id, now.c.i end   -- m43: kept as the overlay
                            if o and o.item then e.item = o.id else e.id = o and o.id or nil end
                        elseif now.kind == "macro" and mname and GENERAL_DS[mname] then
                            e.kind, e.cmd = "command", GENERAL_DS[mname].key
                        end
                        if e.kind then plan.slots[#plan.slots + 1] = e end
                    end
                end
            end
        end
        for i = 1, MACRO_SLOTS do
            local where, n = ourMacro(i)
            if where then local t = plan[where]; t[#t + 1] = n end
        end
        plan.n = #plan.slots + #plan.char                                -- m42: the shared ones are their own step
        return plan
    end
    local function cleanupDoc(why, extra)
        local plan = cleanupPlan()
        local st = sharedState()
        local d = { type = "padclean", v = PV, why = why, fight = inCombat() or nil, n = plan.n, char = plan.char, slots = {},
                    shared = { names = st.names, users = st.users, unchecked = st.unchecked, ok = st.ok or nil } }
        local who = whoKey()
        d.who = who
        for _, e in ipairs(plan.slots) do
            d.slots[#d.slots + 1] = { s = e.s, page = e.page, set = e.set, pos = e.pos, kind = e.kind, what = e.what, back = e.back,
                                      cmd = e.cmd, fight = e.fight }
        end
        for k, v in pairs(extra or {}) do d[k] = v end
        WC.send(WC.encode(d))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
        return plan
    end
    local function clearSlot(s)
        CALL(function() return ClearCursor() end)
        CALL(function() return (WC.slotPickup or PickupAction)(s) end)
        CALL(function() return ClearCursor() end)
        return readSlot(s).kind == "none"
    end
    -- the spell (its exact id first: its rank) or the item back on slot s; empty when it cannot be had
    local function putBack(s, e)
        CALL(function() return ClearCursor() end)
        if e.item then
            CALL(function() if type(PickupItem) == "function" then return PickupItem(e.item) end return C_Item.PickupItem(e.item) end)
            if place(s, "item", e.item) then return "back" end
        elseif e.id or e.back then
            local bslot = e.id and type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(e.id)
            if not bslot and e.back then local b = bookByName()[e.back]; bslot = b and b.slot end
            if bslot then
                OV.pick(bslot)                                          -- m163
                CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
                CALL(function() return ClearCursor() end)
                local now = readSlot(s)
                if now.kind == "spell" and not now.sa then return "back" end
            end
        end
        CALL(function() return ClearCursor() end)
        return clearSlot(s) and "cleared" or "left"
    end
    local function cleanupRun()
        if inCombat() then ack("cleanup", false, "combat") return false, "combat" end
        if not whoKey() then ack("cleanup", false, "no character") return false, "no character" end
        local plan = cleanupPlan()
        local done = { back = 0, cleared = 0, moved = 0, macros = 0, left = 0 }
        for _, e in ipairs(plan.slots) do
            if e.kind == "command" then
                if not (e.set == 1 and e.pos <= 4 and dpadWant() == true) then
                    OV.db()[e.s] = { k = e.cmd, page = e.page, set = e.set, pos = e.pos }
                    done.moved = done.moved + 1
                end
                if clearSlot(e.s) then done.cleared = done.cleared + 1 else done.left = done.left + 1 end
            else
                local r = putBack(e.s, e)
                done[r] = (done[r] or 0) + 1
                -- m45 (the user after test14: "if I was someone logging in new this should be blank"): an old combat button's fight
                -- spell is NOT kept; the In-combat settings start empty
            end
        end
        -- this character's macros of ours, from the top of the list down (a deletion moves the ones after it); m42: never the shared ones
        for i = MACRO_SLOTS, 1, -1 do
            if ourMacro(i) == "char" then CALL(function() return DeleteMacro(i) end); done.macros = done.macros + 1 end
        end
        attackDB().slots = {}
        pcall(routerMacros); pcall(routerBind, "cleanup")
        local after = cleanupPlan()
        local ok = after.n == 0
        ack("cleanup", ok, not ok and "left" or nil)
        cleanupDoc("done", { done = done })
        soon()
        return ok, done
    end
    -- m45 THE AUTOMATIC REMOVAL (the user's pick after test14, "Remove silently, start blank": "No button. Out of combat, DS Forever
    -- quietly deletes ONLY its own old DS macros once, and your In-combat D-pad starts empty for you to fill. A new player never sees any
    -- of this."): this character's macros of OURS only (an exact "DS Combat ..." / "DS Attack ..." name AND a body in our own format:
    -- ourMacro), deleted where they are - no bar, binding or other macro is touched (a deleted macro's buttons empty themselves). Out of
    -- combat only; a fight defers it to its end. Nothing to remove = nothing done, nothing said. Returns how many went.
    local autoPending = false
    local function autoRun(why)
        if inCombat() then autoPending = true return 0 end
        autoPending = false
        if not whoKey() then return 0 end
        local n = 0
        for i = MACRO_SLOTS, 1, -1 do
            if ourMacro(i) == "char" then
                local ok = CALL(function() return DeleteMacro(i) end)
                if ok then n = n + 1 end
            end
        end
        -- m46 (the user's pick after test15, "Remove them silently too": "Same rule: only our exact macros, deleted once none of your
        -- characters still has one on a button. Your own General macros are never touched"): the account-wide General macros of ours
        -- (an exact name AND an exact body: ourMacro's "general"), with m42's safety check - this character recorded first; none while
        -- any known character still holds one on a button
        local shared = 0
        genDB()[whoKey()] = holdsShared()
        if sharedState().ok then
            for i = MACRO_SLOTS, 1, -1 do
                if ourMacro(i) == "general" then
                    local ok = CALL(function() return DeleteMacro(i) end)
                    if ok then shared = shared + 1 end
                end
            end
        end
        if n > 0 or shared > 0 then
            if n > 0 then attackDB().slots = {} end                      -- the old start-attack record named those macros
            pcall(routerMacros); pcall(routerBind, "autoclean")
            WC.send(WC.encode({ type = "padclean", v = PV, why = "auto", removed = n + shared, char = n, shared = shared, src = why }))
            if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
            soon()
        end
        return n + shared
    end
    -- m42: the shared ones, their own run (out of combat; refused while a checked character still holds one)
    local function sharedRun()
        if inCombat() then ack("cleanshared", false, "combat") return false, "combat" end
        if not whoKey() then ack("cleanshared", false, "no character") return false, "no character" end
        cleanupPlan()                                                   -- this character checked now
        local st = sharedState()
        if #st.names == 0 then ack("cleanshared", false, "none") return false, "none" end
        if #st.users > 0 then ack("cleanshared", false, "in use") return false, "in use" end
        local n = 0
        for i = MACRO_SLOTS, 1, -1 do
            if ourMacro(i) == "general" then CALL(function() return DeleteMacro(i) end); n = n + 1 end
        end
        local ok = #sharedState().names == 0
        ack("cleanshared", ok, not ok and "left" or nil)
        cleanupDoc("done", { sharedDone = n })
        soon()
        return ok, n
    end
    return { plan = cleanupPlan, doc = cleanupDoc, run = cleanupRun, shared = sharedState, sharedRun = sharedRun, auto = autoRun,
             autoPending = function() return autoPending end }
end)()
-- m54 (b-combat-bar-states, the user on 1.0.8-test2: "The combat bars are not showing when an ability does not have enough mana, or if
-- it was selected for casting like the normal bars do"): the character's IN-COMBAT spells (X / Y / A's fight spells, the overlay's on
-- any button), for ActionBar.lua's state document: their ids, once each. Read only. (On WC: the main chunk is at Lua's 200 locals.)
-- m124 THE RANK THAT CASTS: an In-combat spell is cast by its NAME (the best rank known), but its id was the rank on show when it was
-- chosen; a rank learned since left the pictures (cooldown, GCD, cast, range: all read by id) on the old rank, which the game treats as
-- superseded. Each entry's id / icon follows what its name resolves to now (a name with no plain answer is left alone). True = changed.
function OV.rankSync()
    local changed = false
    local function fix(e)
        if type(e) ~= "table" or type(e.n) ~= "string" or not WC.isPlain(e.n) then return end
        if OV.ftKind(e) ~= "spell" then return end                     -- m132: a fight-layer command / binding / item / mount has no rank
        local ok, info = pcall(C_Spell.GetSpellInfo, e.n)
        if not ok or type(info) ~= "table" then return end
        local id = TN(function() return info.spellID end)
        local nm = TS(function() return info.name end)
        if not id or nm ~= e.n or id == e.id then return end
        -- m143 "Keep the exact rank" / m144 (review): an entry picked BELOW the top on purpose (`lo`) keeps its own rank; one whose new
        -- rank is this load's rank-up prompt waits for the player's A / B (OV.rkRun); every other entry follows the top as m124 did, so
        -- a prompt that was never shown (a reload, a rank learned off the app) cannot leave it on the old rank
        local own = type(e.id) == "number" and TS(function() return C_Spell.GetSpellName(e.id) end) == e.n
        if own and e.lo then return end
        if own and type(WC.spellsNewsHas) == "function" and WC.spellsNewsHas(id) then return end
        e.id = id
        local ic = TN(function() return info.iconID end)
        if ic then e.i = ic end
        changed = true
    end
    for _, e in pairs(faceStore()) do fix(e) end
    for _, e in pairs(OV.ftdb()) do fix(e) end
    for _, t in pairs(OV.ffdb()) do if type(t) == "table" then for _, e in pairs(t) do fix(e) end end end
    return changed
end
OV.rkF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "SPELLS_CHANGED", "SPELL_TEXT_UPDATE", "PLAYER_REGEN_ENABLED" }) do pcall(function() OV.rkF:RegisterEvent(e) end) end
function OV.rkSyncNow()
    local ok, changed = pcall(OV.rankSync)
    if ok and changed then
        -- m144: the router's spell attribute / fight texts name the entry's own id and rank, so they follow it (out of combat; in a
        -- fight the fight's end rebuilds them, OV.rkF)
        if inCombat() then OV.rkMiss = true else pcall(routerMacros); pcall(faceSetup) end
        pcall(function() if emit(true) then WC.push() end end)
    end
end
OV.rkF:SetScript("OnEvent", function(_, event)
    if event == "SPELL_TEXT_UPDATE" or event == "PLAYER_REGEN_ENABLED" then
        -- m144: a fight text built while a lower rank's text was still loading cast by bare name (the top): rebuilt once it is known
        if OV.rkMiss and not OV.rkMissQ then
            OV.rkMissQ = true
            pcall(C_Timer.After, 1, function()
                OV.rkMissQ = nil
                if not OV.rkMiss or inCombat() then return end
                OV.rkMiss = nil
                pcall(routerMacros); pcall(faceSetup)
            end)
        end
        return
    end
    if event == "SPELLS_CHANGED" then
        -- m144: a moment later, so a just-learned rank's LEARNED_SPELL_IN_SKILL_LINE (the prompt's news) is in first
        if OV.rkQ then return end
        OV.rkQ = true
        local ok = pcall(C_Timer.After, 0.5, function() OV.rkQ = nil; OV.rkSyncNow() end)
        if ok then return end
        OV.rkQ = nil
    end
    OV.rkSyncNow()
end)

-- m143 RANK UP ON THE BUTTONS (the user, 2026-11-12: "I know we have something in place to rank up abilities on login, but maybe for skills that are already on a bar a prompt to allow them to be ranked up when a new rank is learned is available?"; the picks: "Prompt, A upgrades all", "Done at once", "Skip this rank", "Never touch
-- those", "Keep the exact rank"). Home asks, one at a time, about a rank just learned of a spell that already sits somewhere in a LOWER rank;
-- the player's A taps padtab column 38 (OV.rkPick, fresh 2 s) and then the new rank's two taps on the `spells` row (Book b51): every lower
-- copy becomes the new rank AT ONCE - the game's action slots (the controller's storage AND the keyboard bars: every slot 1-360, read with
-- GetActionInfo), the spell radial's places (its own put) and the In-combat entries (X / Y / A's, the fight layer's, each form's). Out of
-- combat only, a player-approved bar write exactly like Book's Bind (ClearCursor, PickupSpellBookItem of the new rank's book slot,
-- PlaceAction, read back). Answered by ONE padack op "rankup" (idx = how many were upgraded). NEVER TOUCHED: a slot where Book's Bind put a
-- rank BELOW the top on purpose (the rank picker; OV.lowdb, per character), and an In-combat entry chosen below the top (`lo`). Pure read
-- for the feed: WC.rankUpList(ids) names, for each just-learned top rank, how many lower copies would change (Spells s8's `rk`).
-- the top rank this character knows of a spell name (the game's own answer by name), and its icon
function OV.rkTop(name)
    if type(name) ~= "string" then return nil end
    local ok, info = CALL(function() return C_Spell.GetSpellInfo(name) end)
    if not ok or type(info) ~= "table" then return nil end
    local id = TN(function() return info.spellID end)
    if id and TS(function() return info.name end) == name then return id, TN(function() return info.iconID end) end
end
-- a spell id's rank number ("Rank 3" -> 3), nil = none
function OV.rkNo(id)
    if type(id) ~= "number" then return nil end
    local sub = TS(function() return C_Spell.GetSpellSubtext(id) end)
    return sub and tonumber(sub:match("(%d+)")) or nil
end
-- [id] is a LOWER rank than [top] (both rank numbers known: no rank text = not a rank family, never touched)
function OV.rkLow(id, top)
    if type(id) ~= "number" or type(top) ~= "number" or id == top then return false end
    local a, b = OV.rkNo(id), OV.rkNo(top)
    return (a and b and a < b) and true or false
end
-- "Never touch those": per character, storage slot -> the lower rank Book's Bind placed there on purpose
function OV.lowdb()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.lowPickBy) ~= "table" then db.lowPickBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.lowPickBy[k]) ~= "table" then db.lowPickBy[k] = {} end
    return db.lowPickBy[k]
end
-- Book's Bind placed spell [id] on slot [s]: remembered when it is below the top rank, forgotten otherwise (the slot is the top's now)
WC.rankPicked = function(s, id)
    if type(s) ~= "number" or type(id) ~= "number" then return end
    local name = TS(function() return C_Spell.GetSpellName(id) end)
    OV.lowdb()[s] = OV.rkBelow(id, name) and id or nil
end
-- an In-combat entry's spell chosen below the top rank (the puts mark it `lo`: never offered, never upgraded)
-- m144 (review): no rank text needed (at login it often is not loaded yet): the top is the best rank known, so any OTHER id of the same
-- spell picked from the book is a lower one
function OV.rkBelow(id, name)
    if type(id) ~= "number" or type(name) ~= "string" then return false end
    local top = OV.rkTop(name)
    return (top and id ~= top and TS(function() return C_Spell.GetSpellName(id) end) == name) and true or false
end
function OV.rkLoPick(id, name) return OV.rkBelow(id, name) or nil end
-- m144 (review): the puts' mark. The player's own pick decides; a backup restore (PadTabCtl p45 keepOn: the app re-puts a saved entry)
-- never marks a fresh `lo` (a stale id restored after a rank-up would be kept on the old rank for good): it keeps the earlier entry's
-- own mark when that entry holds the same spell id, else none (it follows the top again)
function OV.rkMark(id, name, old)
    local ptc = WC.padTabCtl
    if type(ptc) == "table" and type(ptc.keepOn) == "function" and ptc.keepOn() then
        return (type(old) == "table" and old.id == id and old.lo) and true or nil
    end
    return OV.rkLoPick(id, name)
end
-- every lower copy of [name] below [top]: { k = "bar" | "radial" | "face" | "ft" | "ff", s, id | e, f }, and how many are kept on purpose
function OV.rkCopies(top, name)
    local out, kept = {}, 0
    local low = OV.lowdb()
    local function same(id) return TS(function() return C_Spell.GetSpellName(id) end) == name and OV.rkLow(id, top) end
    for s = 1, LAST_ACTION_SLOT do
        local ok, kind, id, sub = CALL(function() return GetActionInfo(s) end)
        if ok and kind == "spell" and sub ~= "pet" and type(id) == "number" and WC.isPlain(id) and id ~= top and same(id) then   -- m163: never a pet's
            if low[s] == id then kept = kept + 1 else out[#out + 1] = { k = "bar", s = s, id = id } end
        end
    end
    -- m150: every spell radial (Radial.lua q3: slots() / ids(r)), each place { r, s }
    local sr = WC.spellRadial
    if type(sr) == "table" and type(sr.slots) == "function" and type(sr.ids) == "function" then
        local okS, sl = pcall(sr.slots)
        for _, r in ipairs(okS and type(sl) == "table" and sl or {}) do
            local okI, ids = pcall(sr.ids, r)
            for p, id in ipairs(okI and type(ids) == "table" and ids or {}) do
                if type(id) == "number" and id ~= top and same(id) and not (type(WC.spellsPetName) == "function" and WC.spellsPetName(id)) then   -- m163
                    out[#out + 1] = { k = "radial", r = r, s = p, id = id }
                end
            end
        end
    end
    local function fe(kind, e, a, f)
        if type(e) == "table" and OV.ftKind(e) == "spell" and not e.pet and e.n == name and OV.rkLow(e.id, top) then   -- m163
            if e.lo then kept = kept + 1 else out[#out + 1] = { k = kind, e = e, s = a, f = f, id = e.id } end
        end
    end
    for pos, e in pairs(faceStore()) do fe("face", e, pos) end
    for s, e in pairs(OV.ftdb()) do fe("ft", e, s) end
    for form, t in pairs(OV.ffdb()) do if type(t) == "table" then for pos, e in pairs(t) do fe("ff", e, pos, form) end end end
    return out, kept
end
-- the feed's `rk`: for each just-learned spell id that IS the top rank now, how many lower copies an A would upgrade (none = left out)
WC.rankUpList = function(ids)
    local out, seen = {}, {}
    for _, id in ipairs(type(ids) == "table" and ids or {}) do
        if type(id) == "number" and not seen[id] then
            seen[id] = true
            local name = TS(function() return C_Spell.GetSpellName(id) end)
            if name and OV.rkTop(name) == id then
                local list, kept = OV.rkCopies(id, name)
                if #list > 0 then out[#out + 1] = { id = id, n = #list, kept = kept > 0 and kept or nil } end
            end
        end
    end
    if #out > 0 then return out end
end
-- A: every lower copy of [top]'s spell becomes [top], at once (out of combat). Returns ok, how many
function OV.rkRun(top)
    local function say(ok, why, n, left)
        WC.send(WC.encode({ type = "padack", v = PV, op = "rankup", ok = ok and true or false, why = why, idx = n,
                            what = type(top) == "number" and tostring(top) or nil, left = (left and left > 0) and left or nil }))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
        if why == "combat" and type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
    end
    if inCombat() then say(false, "combat") return false, 0 end
    if not whoKey() then say(false, "no character") return false, 0 end
    local name = type(top) == "number" and TS(function() return C_Spell.GetSpellName(top) end)
    local t2, icon = OV.rkTop(name)
    if not name or t2 ~= top then say(false, "not the top rank") return false, 0 end
    local list = OV.rkCopies(top, name)
    local bslot = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(top) or nil
    local sr = WC.spellRadial
    -- m150: per radial (each keeps one place per spell): the radials that already hold the new rank
    local onRadial = {}
    if type(sr) == "table" and type(sr.slots) == "function" and type(sr.ids) == "function" then
        local okS, sl = pcall(sr.slots)
        for _, r in ipairs(okS and type(sl) == "table" and sl or {}) do
            local okI, ids = pcall(sr.ids, r)
            for _, id in ipairs(okI and type(ids) == "table" and ids or {}) do if id == top then onRadial[r] = true end end
        end
    end
    local n, left, fight = 0, 0, false
    for _, c in ipairs(list) do
        if c.k == "bar" then
            local done = false
            if bslot then
                CALL(function() return ClearCursor() end)
                CALL(function() return C_SpellBook.PickupSpellBookItem(bslot, BANK_PLAYER) end)
                CALL(function() return (WC.slotPlace or PlaceAction)(c.s) end)
                CALL(function() return ClearCursor() end)
                local ok, kind, id = CALL(function() return GetActionInfo(c.s) end)
                done = ok and kind == "spell" and id == top
            end
            if done then n = n + 1; OV.lowdb()[c.s] = nil else left = left + 1 end
        elseif c.k == "radial" then
            -- the radial keeps one place per spell: with the new rank already on it, the old place is left as it is
            local okp, ok = false, false
            if not onRadial[c.r] then okp, ok = pcall(sr.put, c.r, c.s, top) end
            if okp and ok then n = n + 1; onRadial[c.r] = true else left = left + 1 end
        else
            c.e.id = top
            if icon then c.e.i = icon end
            n = n + 1
            fight = true
        end
    end
    if fight then pcall(routerMacros); pcall(faceSetup) end
    say(#list == 0 or n > 0, (#list > 0 and n == 0) and "failed" or nil, n, left)
    soon()
    return n > 0, n
end
-- the pick (padtab column 38, Book b51) and the spell's two taps that follow it
WC.rankUpPick = function() OV.rkPick = { at = GetTime() } end
WC.rankUpWants = function() return OV.rkPick ~= nil and GetTime() - OV.rkPick.at <= 2 end
WC.rankUpSpell = function(id)
    local p = OV.rkPick
    OV.rkPick = nil
    if not p then return false end
    return OV.rkRun(id)
end
-- m163: a book slot's pickup, the game's own (C_SpellBook.PickupSpellBookItem): a pet slot as it travels from the pet's book
function OV.pick(bslot)
    local slot, bank = bslot, BANK_PLAYER
    if type(WC.spellsBankSlot) == "function" then
        local ok, a, b = pcall(WC.spellsBankSlot, bslot)
        if ok and type(a) == "number" and type(b) == "number" then slot, bank = a, b end
    end
    CALL(function() return C_SpellBook.PickupSpellBookItem(slot, bank) end)
end
-- m163a (review): a pet spell's picture and reference by its OWN id - a name lookup (spellRef) finds a pet's spell only while that pet is out
function OV.petIcon(id)
    return type(id) == "number" and TN(function() return C_Spell.GetSpellTexture(id) end) or nil
end
function OV.petRef(e)
    return { n = e.n, id = e.id, i = OV.petIcon(e.id) or ((type(e.i) == "number" and e.i > 0) and e.i or nil) }
end
-- m163: an entry that is a PET's spell (marked at its put; an older entry: this character's pet spells by id, Spells s10)
function OV.isPet(e)
    if type(e) ~= "table" then return false end
    if e.pet then return true end
    return type(e.id) == "number" and type(WC.spellsPetName) == "function" and WC.spellsPetName(e.id) ~= nil
end
-- "Keep the exact rank": an In-combat spell is cast as its OWN rank ("Name(Rank N)", the game's /cast and CastSpellByName form); an
-- entry with no id, an id that is not this spell, or no rank text casts by name (the best rank known), as before
function OV.castName(e)
    if type(e) ~= "table" or type(e.n) ~= "string" then return nil end
    if OV.isPet(e) then return e.n end                                  -- m163: a pet spell by its name (the pet's best rank)
    local id = type(e.id) == "number" and e.id or nil
    if not id or TS(function() return C_Spell.GetSpellName(id) end) ~= e.n then return e.n end
    local sub = TS(function() return C_Spell.GetSpellSubtext(id) end)
    if sub and sub:match("%d") and not sub:find("[%(%)]") then return e.n .. "(" .. sub .. ")" end
    -- m144 (review): no rank text YET for a rank that is not the top (the login loads them one by one): the bare name (the top) for
    -- now, rebuilt out of combat when the text arrives (OV.rkF: SPELL_TEXT_UPDATE)
    if OV.rkTop(e.n) ~= id then OV.rkMiss = true end
    return e.n
end
-- m144 (review): the router's spell ATTRIBUTE casts the entry's own numeric id (the exact rank; no rank text needed); a name otherwise
function OV.castId(e)
    if type(e) ~= "table" or type(e.n) ~= "string" then return nil end
    if OV.isPet(e) then return e.n end                                  -- m163: CastSpellByName (the game's /cast), never by its id
    local id = type(e.id) == "number" and WC.isPlain(e.id) and e.id or nil
    if id and TS(function() return C_Spell.GetSpellName(id) end) == e.n then return id end
    return e.n
end
-- ---------------------------------------------------------------- m160 SMART RANGE IS GONE
-- The user, 2026-11-13: "Lets scrap the smart ranged attack". m146-m149 are removed: the In combat tab's Smart Range box (a Melee / Range
-- pair per button as ONE saved character macro "DSF <button>", run through our hidden /click buttons DSFSR0 / DSFSR1, which also turned
-- the error speech / sound off for the press). Nothing here makes a macro or writes a CVar any more. A pair's button keeps its top spell
-- (the Melee half; a Range-only box its Range spell) as its plain In-combat spell.
-- THE CLEAN-UP (the leave-no-trace ruling), once per character, out of combat (a fight defers it to PLAYER_REGEN_ENABLED), once the game
-- has loaded the macros (UPDATE_MACROS, or a character macro counted: before that every read finds nothing):
--   * this character's macros that are PROVABLY ours - a name m146-m149 made ("DSF " [ZL+ / ZR+ / ZLR+] <button> [" " <page>], or
--     "DSF Bear <button>") AND exactly our body ("#showtooltip", "/click DSFSR0", two "/cast" lines, "/click DSFSR1"; or m146-m148's
--     "/run DSF_SR0()" / "/run DSF_SR1()" lines) - are deleted, from the highest index down, each read again just before. Every
--     other macro, a look-alike name included, is never touched (counted: `k`);
--   * m160 (review): ONE OF OURS ON AN ACTION SLOT STAYS (counted: `h`). m146-m149 never put their macros on a bar (the router ran
--     them by name), so one there was put by the player, and deleting it would empty that slot of theirs (a bar write: the no-trace
--     ruling; dropIfUnused's own rule for our combat macros). It still casts its two lines (its /click lines find no button now);
--   * the stored entries (faceBy / fightBy / formFightBy) lose their Smart Range fields (sr / h / rg / mn / se / rgOff); the records
--     srBy and srMacros go;
--   * the error-sound flip (m147) kept the player's own value in memory only and gave it back within the press (or 1 s later): no
--     saved record of it exists, so there is nothing to restore and no CVar is read or written here.
-- What was done, counts only, is this character's srGone record (m = macros deleted, b = buttons that had Smart Range, k = look-alike
-- macros left alone, h = ours kept on an action slot, only when any), carried by the padmap doc's `srx` (p = not run yet this session)
-- for the problem report. A run that finds nothing keeps an earlier record. Idempotent: the second run finds nothing to do.
OV.srx = { POS = { Left = true, Up = true, Right = true, Down = true, X = true, Y = true, B = true, A = true },
           SET = { ZL = true, ZR = true, ZLR = true },
           BODY = { { "#showtooltip\n/click DSFSR0\n/cast ", "\n/click DSFSR1" },
                    { "#showtooltip\n/run DSF_SR0()\n/cast ", "\n/run DSF_SR1()" } },
           FIELDS = { "sr", "h", "rg", "mn", "se", "rgOff" }, TRIES = 3, tries = 0 }
-- a name m146-m149 made (their srNameOf / srNameR): "DSF Up", "DSF ZR+Left 2", "DSF Y", "DSF Bear Up"; 16 letters at most
function OV.srx.name(n)
    if type(n) ~= "string" or not WC.isPlain(n) or #n > 16 or n:sub(1, 4) ~= "DSF " then return false end
    local rest = n:sub(5)
    local bear = rest:match("^Bear (%a+)$")
    if bear then return OV.srx.POS[bear] == true end
    local set, after = rest:match("^(%a+)%+(.+)$")
    if set then
        if not OV.srx.SET[set] then return false end
        rest = after
    end
    local p, page = rest:match("^(%a+)(.*)$")
    if not (p and OV.srx.POS[p]) then return false end
    if page == "" then return true end
    local pg = tonumber(page:match("^ (%d+)$") or "")
    return pg ~= nil and pg >= 2
end
-- exactly our body: the head, "<melee>\n/cast <range>" (one line each), the tail; one trailing newline allowed
function OV.srx.body(b)
    if type(b) ~= "string" or not WC.isPlain(b) then return false end
    if b:sub(-1) == "\n" then b = b:sub(1, -2) end
    for _, hb in ipairs(OV.srx.BODY) do
        local head, tail = hb[1], hb[2]
        if #b > #head + #tail and b:sub(1, #head) == head and b:sub(-#tail) == tail then
            if b:sub(#head + 1, #b - #tail):find("^[^\n]+\n/cast [^\n]+$") then return true end
        end
    end
    return false
end
-- m160 (review): the macro names on the action slots (read only; GetActionText names a macro even where this client reports its spell)
function OV.srx.onBar()
    local out = {}
    for a = 1, LAST_ACTION_SLOT do
        local n = TS(function() return GetActionText(a) end)
        if n then out[n] = true end
    end
    return out
end
-- this character's macros (the indexes after the General ones): ours to delete (ascending), how many have our name but not our body,
-- how many of ours sit on an action slot (kept), and the names on the slots
function OV.srx.scan()
    local m = macroCounts()
    local g = (m.general and m.general.max) or 120
    local c = (m.char and m.char.max) or 18
    local ours, kept, held, bar = {}, 0, 0, nil
    for i = g + 1, g + c do
        local ok, n, _, body = CALL(function() return GetMacroInfo(i) end)
        if ok and OV.srx.name(n) then
            if not OV.srx.body(body) then kept = kept + 1
            else
                bar = bar or OV.srx.onBar()
                if bar[n] then held = held + 1 else ours[#ours + 1] = i end
            end
        end
    end
    return ours, kept, held, bar or {}
end
-- the macros are known: the game said so (UPDATE_MACROS), or it counts a character macro
function OV.srx.known()
    if OV.srx.ready then return true end
    local ok, _, c = CALL(function() return GetNumMacros() end)
    if ok and WC.isPlain(c) and type(c) == "number" and c > 0 then OV.srx.ready = true end
    return OV.srx.ready == true
end
-- one run; true = done for this character (this session)
function OV.srx.run(why)
    local k = whoKey()
    if not k then OV.srx.wait = true return false end                 -- no character yet: the macros' arrival tries again
    if OV.srx.done == k then return true end
    if inCombat() then OV.srx.pending = true return false end
    if not OV.srx.known() then OV.srx.wait = true return false end
    if OV.srx.tries >= OV.srx.TRIES then return false end
    OV.srx.tries = OV.srx.tries + 1
    OV.srx.pending, OV.srx.wait = nil, nil
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    -- the buttons: a stored entry with the box (its old key) or a checked box with no spell yet (srBy), each counted once
    local had = {}
    local function strip(e, key)
        if type(e) ~= "table" or OV.ftKind(e) ~= "spell" then return end      -- the box took spells only
        if e.sr == 1 or e.sr == true then had[key] = true end
        for _, f in ipairs(OV.srx.FIELDS) do e[f] = nil end
    end
    for pos, e in pairs(faceStore()) do strip(e, "f" .. tostring(pos)) end
    for s, e in pairs(OV.ftdb()) do strip(e, "s" .. tostring(s)) end
    for fid, t in pairs(OV.ffdb()) do
        if type(t) == "table" then for pos, e in pairs(t) do strip(e, "F" .. tostring(fid) .. ":" .. tostring(pos)) end end
    end
    for _, name in ipairs({ "srBy", "srMacros" }) do
        local t = db[name]
        if type(t) == "table" then
            if name == "srBy" and type(t[k]) == "table" then for key, v in pairs(t[k]) do if v == 1 then had[tostring(key)] = true end end end
            t[k] = nil
            if next(t) == nil then db[name] = nil end
        end
    end
    local b = 0
    for _ in pairs(had) do b = b + 1 end
    -- the macros: ours only, the highest index first (a deletion moves the ones after it), each read again just before
    local ours, kept, held, bar = OV.srx.scan()
    local m = 0
    for x = #ours, 1, -1 do
        local i = ours[x]
        local ok, n, _, body = CALL(function() return GetMacroInfo(i) end)
        if ok and OV.srx.name(n) and OV.srx.body(body) and not bar[n] and CALL(function() return DeleteMacro(i) end) then m = m + 1 end
    end
    local left = OV.srx.scan()
    if type(db.srGone) ~= "table" then db.srGone = {} end
    local rec = db.srGone[k]
    local h = held > 0 and held or nil                                 -- m160 (review): ours kept on an action slot
    if m > 0 or b > 0 or type(rec) ~= "table" then db.srGone[k] = { m = m, b = b, k = kept, h = h }
    else rec.k, rec.h = kept, h end
    if #left == 0 then OV.srx.done = k end
    soon()
    return OV.srx.done == k, m, b, kept
end
-- the padmap doc's `srx`: this character's record (counts only); p = 1 while this session's run has not happened
function OV.srx.doc()
    local k = whoKey()
    if not k then return nil end
    local db = _G.WowCompanionSpellsDB
    local r = type(db) == "table" and type(db.srGone) == "table" and db.srGone[k] or nil
    local p = (OV.srx.done ~= k) and 1 or nil
    if type(r) ~= "table" then return p and { p = 1 } or nil end
    local h = tonumber(r.h)
    return { m = tonumber(r.m) or 0, b = tonumber(r.b) or 0, k = tonumber(r.k) or 0, h = (h and h > 0) and h or nil, p = p }
end
OV.srx.f = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "UPDATE_MACROS", "PLAYER_REGEN_ENABLED" }) do
    pcall(function() OV.srx.f:RegisterEvent(e) end)
end
OV.srx.f:SetScript("OnEvent", function(_, e)
    if e == "UPDATE_MACROS" then OV.srx.ready = true end
    if OV.srx.done and OV.srx.done == whoKey() then return end
    if e == "PLAYER_REGEN_ENABLED" and not OV.srx.pending then return end
    if e == "UPDATE_MACROS" and not OV.srx.wait then return end
    pcall(C_Timer.After, e == "PLAYER_ENTERING_WORLD" and 2 or 0.5, function() pcall(OV.srx.run, e) end)
end)
-- m105: a deleted spell radial's command comes off every button it was on (Radial.lua q2's drop; out of combat): the overlay entry only,
-- the bar slot stays as it is (as clear does); the padmap is sent again
WC.padMapDropCommand = function(key)
    if inCombat() or type(key) ~= "string" then return 0 end
    local db, n = OV.db(), 0
    for s, e in pairs(db) do if type(e) == "table" and e.k == key then db[s] = nil; n = n + 1 end end
    if n > 0 then pcall(routerMacros); pcall(routerBind, "uncommand") end
    pcall(emit, true); WC.push()
    return n
end

WC.padMapFightSpells = function()
    local out, seen = {}, {}
    local function add(e)
        if type(e) == "table" and OV.ftKind(e) == "macro" then                 -- m165: a macro's state is the spell it would cast now's
            local lk = OV.macLook(e.n)
            if lk and type(lk.ms) == "number" and not seen[lk.ms] then seen[lk.ms] = true; out[#out + 1] = lk.ms end
            return
        end
        if type(e) == "table" and OV.ftKind(e) == "spell" and type(e.id) == "number" and not seen[e.id] then seen[e.id] = true; out[#out + 1] = e.id end
    end
    for _, e in pairs(faceStore()) do add(e) end
    if combatOn() then for _, e in pairs(OV.ftdb()) do add(e) end end
    -- m58 (the user on 1.0.10-test2, a druid: "my Wrath ability on my Y button never shows when it's too low mana to cast, like with other
    -- abilities"): a FORM's own In-combat spell (m55, formFightBy) is what Home draws on that button in the form, and it was never listed,
    -- so it had no state by spell id: no mana blue, no range red. Every form's own ones too (by spell, not by slot: the router casts them)
    for _, t in pairs(OV.ffdb()) do if type(t) == "table" then for _, e in pairs(t) do add(e) end end end
    -- m195: the hold spells of both tabs (the badges' usable / mana / range tints, as the fight spells': hudS.fs by spell id)
    for _, tab in ipairs(OV.hold.TABS) do for k in pairs(OV.hold.db(false, tab)) do add(OV.hold.at(k, tab)) end end
    -- m240: the In melee spells and the Melee holds (Home wears them while the swap is on: their tints and skill alerts by spell id)
    if OV.ms then
        for _, tab in ipairs(OV.hold.TABS) do
            for k in pairs(OV.ms.db(false, tab)) do add(OV.ms.at(k, tab)) end
            for k in pairs(OV.ms.hdb(false, tab)) do add(OV.ms.hat(k, tab)) end
        end
    end
    -- m210: each spell radial's shown spell (its buttons wear it: their usable / mana / range tints by spell id)
    for n = 1, 6 do local sid = OV.srShown(n); if sid and not seen[sid] then seen[sid] = true; out[#out + 1] = sid end end
    return out
end

-- ---------------------------------------------------------------- m150 STICK BUTTONS (GitHub #78)
-- The player's report (1.0.18): "No way to remap auto run to L3 on contrller". L3 / R3 (positions 9 / 10) take the m34 bindings only
-- (Jump, Interact, Auto Run, Walk / Run), bare (set 1) or with ZL (set 2: "SHIFT-" + the key, as every ZL binding); ZR / ZL + ZR refuse
-- ("layer": the game pages them). Stored for the character in the bindStore ("1:9" = bare L3 ... "2:10" = ZL + R3); the router points
-- the chord at the binding with SetOverrideBinding on its own header (routerBind, out of combat, carried into fights; never saved:
-- nothing of it exists while the add-on is off). A room holding the pad (Map's L3 pin, Bags' extra keys) has every key then (aside);
-- Party mode's bindPlan rule steps aside as for the other buttons. No bar slot: no Move, no fight layer (m157: a spell, a command, an
-- item or a mount too now, on the stick's own button: below).
-- THE GAME TAKING IT BACK (m7's lesson: the game's own context can win over an override on a key; Interact measured PAD1 re-taken 37
-- times in 29 s): each bind is read back in the plain layer (GetBindingAction(chord, true): the router's proof for every key) and in
-- the gamepad context (GetBindingAction(chord, true, ctx): kept as `cx` for the device check); the 0.1 s check sees a re-take. The
-- fallback is ONE more bind (the next routerBind); lost again (or the read refused) within WINDOW s = LIMIT losses: "taken", the chord
-- is no longer bound (the key is the game's again), the document says st = "taken" and the room says it; it stays so until the player
-- puts or clears that stick again (or reloads). No SetBinding (the no-trace ruling): the context itself is never written.
function OV.stk.fresh()
    local k = whoKey()
    if OV.stk.who ~= k then
        OV.stk.who = k
        for _, t in ipairs({ OV.stk.taken, OV.stk.n, OV.stk.at, OV.stk.pending, OV.stk.st, OV.stk.cx }) do
            for x in pairs(t) do t[x] = nil end
        end
    end
end
function OV.stk.forget(chord)
    if not chord then return end
    for _, t in ipairs({ OV.stk.taken, OV.stk.n, OV.stk.at, OV.stk.pending, OV.stk.st, OV.stk.cx }) do t[chord] = nil end
end
-- one loss; LIMIT within WINDOW s = taken (true)
function OV.stk.bump(chord)
    local now = GetTime()
    if OV.stk.at[chord] and now - OV.stk.at[chord] > OV.stk.WINDOW then OV.stk.n[chord] = 0 end
    OV.stk.n[chord] = (OV.stk.n[chord] or 0) + 1
    OV.stk.at[chord] = now
    if OV.stk.n[chord] >= OV.stk.LIMIT and not OV.stk.taken[chord] then
        OV.stk.taken[chord] = true
        ack("bind", false, "stick taken")
        return true
    end
    return OV.stk.taken[chord] == true
end
-- routerBind, before a stick's bind: a re-take the check saw counts now (this bind is its fallback); true = taken (not bound)
function OV.stk.before(chord)
    OV.stk.fresh()
    if OV.stk.pending[chord] then OV.stk.pending[chord] = nil; OV.stk.bump(chord) end
    return OV.stk.taken[chord] == true
end
-- routerBind, after it: both layers read; a refusal is a loss (taken: the chord is given back to the game at once)
function OV.stk.read(chord, k)
    local plain = TS(function() return GetBindingAction(chord, true) end)
    local ctx = bindCtx()
    local cx = ctx and TS(function() return GetBindingAction(chord, true, ctx) end) or nil
    OV.stk.cx[chord] = (cx and cx ~= "" and cx ~= k) and cx or nil
    if plain == k then OV.stk.st[chord] = "ok" return true end
    OV.stk.st[chord] = nil
    if OV.stk.bump(chord) then
        local hdr = R.hdr
        if hdr then pcall(SetOverrideBinding, hdr, true, chord, nil) end
        R.cbound[chord] = nil
    end
    return false
end
-- routerCheck: the stick's chord no longer reads its binding. Bound fine before = the game took it back (counted at the next bind)
function OV.stk.lost(chord)
    if OV.stk.st[chord] == "ok" then OV.stk.pending[chord] = true; OV.stk.st[chord] = nil end
end
-- the room's view of a stick (slotAt, the doc): its binding or empty, `stick` = the key's name, st = "taken"
function OV.stk.view(set, pos)
    OV.stk.fresh()
    local b = bindSlot(set, pos, nil) or OV.stk.slot(set, pos) or { kind = "none" }     -- m157: or its spell / command / item / mount
    b.pos, b.stick = pos, BINDS.SWORD[pos]
    local chord = (set == 1 or set == 2) and bindChord(set, pos) or nil
    if chord and b.kind == "none" then                                   -- m155: the game's own on an empty stick
        local g = OV.stk.game(chord)
        if g then b.gd, b.gn, b.gi = g.a, g.n, g.i end
    end
    if chord and b.kind ~= "none" and OV.stk.taken[chord] then b.st = "taken" end           -- m157: any kind of ours
    if chord and b.kind ~= "none" and OV.stk.cx[chord] then b.cx = OV.stk.cx[chord] end
    return b
end
-- ---------------------------------------------------------------- m157 STICKS TAKE ANYTHING
-- The user, 2026-11-13: "looking good, except people also want to be able to bind any of their spells and stuff to these, so any of
-- those 5 controller tabs should be able to bind here". L3 / R3 (bare and ZL) take what the eight take from the chooser's five tabs:
-- the book's spells (Spells, General, Professions), Extra's commands / mounts / items and DS's commands, besides m150's four game
-- bindings. A stick has no bar slot, so a spell / command / item / mount is this character's stickBy entry (WowCompanionSpellsDB.
-- stickBy[name-realm]["set:pos"], the fight layer's entry shape: no `t` = a spell { id, n, i, lo }; t = "command" { key }, "item" { id },
-- "mount" { id, sp }), one thing per stick (a binding there goes; a binding put there takes the entry off). It is run by the stick's
-- OWN secure button (one per chord, made out of combat, never destroyed; SecureActionButtonTemplate, type "macro", its line set out of
-- combat): "/cast <name>" (the bare name casts the top rank, so a new rank needs nothing; the exact rank only for one kept below the
-- top on purpose, m143), the command's own line, "/use item:<id>", "/cast <the mount's spell>". The chord is pointed at that button
-- with SetOverrideBindingClick on the router's header by routerBind (bindPlan: out of combat, carried into fights, never saved), so
-- every rule of m150 holds: a room holding the pad (Map's L3 pin, Bags' keys) or a game window = aside, Party mode steps aside, the
-- game taking the key back twice within 30 s = "taken". Nothing of the player's setup changes (no macro, no bar slot, no SetBinding).
OV.stk.NAME = { PADLSTICK = "WowCompanionStickL3", PADRSTICK = "WowCompanionStickR3",
                ["SHIFT-PADLSTICK"] = "WowCompanionStickZLL3", ["SHIFT-PADRSTICK"] = "WowCompanionStickZLR3" }
OV.stk.b, OV.stk.line, OV.stk.bad = {}, {}, {}
function OV.stk.setOf(chord) return chord:find("^SHIFT%-") and 2 or 1 end
function OV.stk.db()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.stickBy) ~= "table" then db.stickBy = {} end
    local k = whoKey()
    if not k then return {} end
    if type(db.stickBy[k]) ~= "table" then db.stickBy[k] = {} end
    return db.stickBy[k]
end
-- the stick's entry (a usable one: a command this client still has), or nil
function OV.stk.entry(set, pos)
    local e = OV.stk.db()[set .. ":" .. pos]
    if type(e) ~= "table" or type(e.n) ~= "string" then return nil end
    local t = OV.ftKind(e)
    if t == "bind" or (t == "command" and not OV.byKey(e.key)) then return nil end
    return e
end
-- the entry's line for the stick's button (nil = none)
function OV.stk.text(e)
    if not e then return nil end
    if OV.ftKind(e) == "spell" then
        if type(e.n) ~= "string" or not WC.isPlain(e.n) then return nil end
        return "/cast " .. ((e.lo and OV.castName(e)) or e.n)
    end
    return OV.ftBody(e, false)
end
-- what the room / the document shows for the entry (readSlot's shapes: a mount is "other" with `mount`)
function OV.stk.slot(set, pos)
    local e = OV.stk.entry(set, pos)
    if not e then return nil end
    local t = OV.ftKind(e)
    if t == "spell" then
        local i = e.i or TN(function() return C_Spell.GetSpellTexture(e.id) end)
        return { kind = "spell", id = e.id, n = e.n, i = i }
    elseif t == "command" then
        local c = OV.byKey(e.key)
        return { kind = "command", key = c.key, n = commandName(c), i = c.icon, b = c.body, ov = true }
    elseif t == "item" then
        return { kind = "item", id = e.id, n = e.n, i = e.i }
    elseif t == "macro" then                                            -- m163: a player's macro (gone: "missing")
        local lk = OV.macLook(e.n)                                      -- m165: its live look (what it would cast now)
        return { kind = "macro", n = e.n, i = (lk and lk.i) or e.i, ms = lk and lk.ms or nil, mt = lk and lk.mt or nil, ov = true,
                 missing = (OV.macBody(e.n) == nil) or nil }
    end
    return { kind = "other", mount = e.id, n = e.n, i = e.i }
end
-- out of combat (routerBind): each chord's button made once it is needed, its line set when it changed
function OV.stk.arm()
    if inCombat() then return false end
    for chord, pos in pairs(OV.stk.chord) do
        local line = OV.stk.text(OV.stk.entry(OV.stk.setOf(chord), pos))
        local b = OV.stk.b[chord]
        if line and not b and not OV.stk.bad[chord] then
            local ok = pcall(function()
                b = CreateFrame("Button", OV.stk.NAME[chord], UIParent, "SecureActionButtonTemplate")
                b:RegisterForClicks("AnyUp", "AnyDown")                 -- the secure template acts on ONE edge (ActionButtonUseKeyDown)
            end)
            if ok and b then OV.stk.b[chord] = b else OV.stk.bad[chord] = true; b = nil end
        end
        if b and OV.stk.line[chord] ~= line then
            local ok = pcall(function() b:SetAttribute("type", line and "macro" or nil); b:SetAttribute("macrotext", line) end)
            OV.stk.line[chord] = ok and line or nil
        end
    end
    return true
end
-- a stick's line wanted but not on its button yet (routerCheck rebinds then; out of combat only)
function OV.stk.stale()
    if inCombat() then return false end
    for chord, pos in pairs(OV.stk.chord) do
        local line = OV.stk.text(OV.stk.entry(OV.stk.setOf(chord), pos))
        if line and not OV.stk.bad[chord] and not OV.stk.taken[chord] and OV.stk.line[chord] ~= line then return true end
    end
    return false
end
-- bindPlan's share: chord -> "CLICK <the stick's button>:LeftButton" for each armed stick entry (not taken)
function OV.stk.plan()
    local out = {}
    for chord, pos in pairs(OV.stk.chord) do
        local b, line = OV.stk.b[chord], OV.stk.line[chord]
        if b and line and not OV.stk.taken[chord] and OV.stk.text(OV.stk.entry(OV.stk.setOf(chord), pos)) == line then
            out[chord] = routerAct(b:GetName())
        end
    end
    return out
end
-- an entry onto a stick (out of combat, bare or ZL): stored, the binding there goes, the router binds it; a taken stick starts again
function OV.stk.putEntry(set, pos, e, op, why)
    if inCombat() then ack(op, false, "combat") return false, "combat" end
    if not whoKey() then ack(op, false, "no character") return false, "no character" end
    local ok, bwhy = bindAllowed(set, pos)
    if not ok then ack(op, false, bwhy) return false, bwhy end
    if not e then ack(op, false, why or "unknown") return false, why or "unknown" end
    OV.stk.fresh()
    OV.stk.forget(bindChord(set, pos))
    bindStore()[set .. ":" .. pos] = nil
    e.set, e.pos = set, pos
    OV.stk.db()[set .. ":" .. pos] = e
    pcall(routerBind, "stick")
    ack(op, true, nil)
    soon()
    return true
end
-- the entries, from what each chooser hands over (a book slot, a command's key, an item's / a mount's id); nil + why = refused
function OV.stk.make(kind, v, set, pos)
    if kind == "spell" then
        local id, name, pet = bookSpell(v)
        if not name then return nil, "bad spell" end
        local r = spellRef(name) or {}
        if pet then return { id = id, n = name, i = TN(function() return C_Spell.GetSpellTexture(id) end) or r.i, pet = true } end   -- m163
        local okl, lo = pcall(OV.rkMark, id, name, OV.stk.db()[set .. ":" .. pos])
        return { id = id, n = name, i = r.i or TN(function() return C_Spell.GetSpellTexture(id) end), lo = (okl and lo) or nil }
    elseif kind == "command" then
        local c = OV.byKey(v)
        if not c then return nil, "unknown command" end
        return { t = "command", key = c.key, n = commandName(c), i = c.icon }
    elseif kind == "item" then
        local name = type(v) == "number" and TS(function() return C_Item.GetItemNameByID(v) end)
        if not name then return nil, "bad item" end
        return { t = "item", id = v, n = name, i = TN(function() return C_Item.GetItemIconByID(v) end) }
    elseif kind == "mount" then
        local okm, name, spellID, icon = false, nil, nil, nil
        if type(v) == "number" then okm, name, spellID, icon = CALL(function() return C_MountJournal.GetMountInfoByID(v) end) end
        local sp = okm and WC.isPlain(spellID) and type(spellID) == "number" and TS(function() return C_Spell.GetSpellName(spellID) end)
        if not (okm and WC.isPlain(name) and type(name) == "string" and sp) then return nil, "bad mount" end
        return { t = "mount", id = v, n = name, sp = sp, i = WC.isPlain(icon) and type(icon) == "number" and icon or nil }
    elseif kind == "macro" then                                          -- m163: a player's macro, by name
        return OV.macEntry(v)
    end
    return nil, "unknown"
end
function OV.stk.putThing(set, pos, kind, v)
    if inCombat() then ack(kind, false, "combat") return false, "combat" end
    local e, why = OV.stk.make(kind, v, set, pos)
    return OV.stk.putEntry(set, pos, e, kind, why)
end
-- the Bind box's undo (Book b57): what the stick holds now, as a copy; and putting such a copy back (out of combat)
function OV.stk.saved(set, pos)
    local k = bindAt(set, pos)
    if k then return { bind = k } end
    local e = OV.stk.entry(set, pos)
    if not e then return {} end
    local c = {}
    for a, b in pairs(e) do c[a] = b end
    return { e = c }
end
function OV.stk.restore(set, pos, sv)
    if inCombat() then return false, "combat" end
    if type(sv) ~= "table" then return false, "failed" end
    if sv.bind then return OV.stk.put(set, pos, sv.bind) end
    if type(sv.e) == "table" then
        local c = {}
        for a, b in pairs(sv.e) do c[a] = b end
        return OV.stk.putEntry(set, pos, c, "stick")
    end
    if bindAt(set, pos) or OV.stk.db()[set .. ":" .. pos] then return OV.stk.clear(set, pos) end
    return true
end
-- m155 THE GAME'S OWN ON A STICK (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default"): what the game
-- has on [chord] by itself: GetBindingAction(chord, false, ctx) (false = overrides left out: never ours, never a room's hold) in the
-- gamepad context, then the plain layer. READ ONLY (no SetBinding: the no-trace ruling). Read out of combat only; a fight keeps the last
-- read. { a = the action, n = its name, i = an icon fileID or 0 } or nil (nothing there: the stick shows empty)
OV.stk.gdc = {}
function OV.stk.game(chord)
    if not inCombat() then
        local ctx = bindCtx()
        local a = ctx and TS(function() return GetBindingAction(chord, false, ctx) end) or nil
        if not a or a == "" then a = TS(function() return GetBindingAction(chord, false) end) end
        OV.stk.gdc[chord] = (a and a ~= "" and WC.isPlain(a)) and a or false
    end
    local a = OV.stk.gdc[chord]
    if not a then return nil end
    local n, i = word("BINDING_NAME_" .. a), 0
    local b = bindByKey(a)
    if b then n, i = n or b.n, b.icon end
    if i == 0 then for _, c in ipairs(COMMANDS) do if c.key == a then n, i = n or c.n, c.icon or 0 break end end end
    -- a spell / macro / item / click binding: the name after its word ("SPELL Frost Nova" -> "Frost Nova")
    if not n then n = a:match("^SPELL (.+)$") or a:match("^MACRO (.+)$") or a:match("^ITEM (.+)$") or a end
    return { a = a, n = n, i = i }
end
function OV.stk.doc()
    local out = {}
    for set = 1, 2 do
        for _, pos in ipairs({ 9, 10 }) do
            local v = OV.stk.view(set, pos)
            v.set = set
            out[#out + 1] = v
        end
    end
    return out
end
-- a binding onto a stick (out of combat; one of the four): stored, bound by the router; a taken stick starts again
function OV.stk.put(set, pos, key)
    if inCombat() then ack("bind", false, "combat") return false, "combat" end
    if not whoKey() then ack("bind", false, "no character") return false, "no character" end
    if not bindByKey(key) then ack("bind", false, "unknown") return false, "unknown" end
    local ok, bwhy = bindAllowed(set, pos)
    if not ok then ack("bind", false, bwhy) return false, bwhy end
    OV.stk.fresh()
    OV.stk.forget(bindChord(set, pos))
    bindStore()[set .. ":" .. pos] = key
    OV.stk.db()[set .. ":" .. pos] = nil                                -- m157: one thing per stick
    pcall(routerBind, "bind")
    ack("bind", true, nil)
    soon()
    return true
end
function OV.stk.clear(set, pos)
    if inCombat() then ack("clear", false, "combat") return false, "combat" end
    if not bindAt(set, pos) and OV.stk.db()[set .. ":" .. pos] == nil then ack("clear", false, "empty") return false, "empty" end   -- m157
    if set == 1 or set == 2 then OV.stk.forget(bindChord(set, pos)) end
    bindStore()[set .. ":" .. pos] = nil
    OV.stk.db()[set .. ":" .. pos] = nil                                -- m157: its spell / command / item / mount
    pcall(routerBind, "unbind")
    ack("clear", true, nil)
    soon()
    return true
end

-- m163 THE MACROS ROOM'S RENAME / DELETE (Spells s10; the user, 2026-11-13: "start building a macro room"): our own stored binds of a
-- macro follow the room's rename of it and go with its delete: this character's stores for a Character macro, every character's for a
-- General one (all characters share it). Only entries of ours (t = "macro", that name); the router re-arms out of combat. A change made
-- elsewhere (the game's own window) is never chased: such a bind shows "missing" and nothing is re-created. Returns how many changed.
function OV.macRename(old, new, general)
    local db = _G.WowCompanionSpellsDB
    if type(old) ~= "string" or type(db) ~= "table" then return 0 end
    local me, n = whoKey(), 0
    local function fix(t)
        if type(t) ~= "table" then return end
        for k, e in pairs(t) do
            if type(e) == "table" and e.t == "macro" and e.n == old then
                if new then e.n = new else t[k] = nil end
                n = n + 1
            end
        end
    end
    for _, store in ipairs({ "stickBy", "fightBy", "faceBy" }) do
        for k, t in pairs(type(db[store]) == "table" and db[store] or {}) do if general or k == me then fix(t) end end
    end
    for k, t in pairs(type(db.formFightBy) == "table" and db.formFightBy or {}) do
        if (general or k == me) and type(t) == "table" then for _, f in pairs(t) do fix(f) end end
    end
    if n > 0 and not inCombat() then pcall(routerMacros); pcall(routerBind, "macro"); pcall(faceSetup) end
    if n > 0 then soon() end
    return n
end
-- m229 A MACRO'S EDIT REACHES EVERY COPY (fix/macro-save; the user on 1.0.49: "I changed a macro and its using the old ability on it,
-- like it didn't save" - edited in the Macros room, pressed on the game's own bar, the OLD spell cast). Our buttons that run a player's
-- macro run a COPY of its text, set out of combat: the router's per-slot "wc-mt-<slot>" (m26; m218 KEEPS that 360-slot walk until the
-- game says a slot or a macro changed), the fight layer's / forms' / holds' texts (routerMacros), the base A / X / Y's own
-- "wc-fight-macro" (faceSetup - NOT set again on a text edit before m229: only a login, a rename, a rank-up or the settings did) and the
-- sticks' lines (OV.stk.arm). The room's body write (Spells s20) calls this right after its ONE EditMacro, inside the player's own press
-- and out of combat: the kept walk is dropped and every copy set again NOW - never waiting on UPDATE_MACROS reaching us. In a fight
-- (never from the room: its writes are refused there) the walk is dropped and the faces wait for the fight's end. Our own attributes
-- only: no macro, binding or CVar write. Returns { r = the bar slots whose copy is [name]'s text now, f = faces holding it, s = sticks
-- holding it, t = how many macros answer to [name] (a twin: every by-name read finds the FIRST) } for the room's log line; nil in a fight
function OV.macEdited(name)
    R.mtClean = false
    if inCombat() then face.pending = true return nil end
    pcall(routerMacros)
    local out = { r = 0, f = 0, s = 0, t = 0 }
    if type(name) ~= "string" then return out end
    local body = OV.macBody(name)
    for _, b in pairs(R.mt) do if body and b == body then out.r = out.r + 1 end end
    for _, e in pairs(faceStore()) do if type(e) == "table" and e.t == "macro" and e.n == name then out.f = out.f + 1 end end
    for _, e in pairs(OV.stk.db()) do if type(e) == "table" and e.t == "macro" and e.n == name then out.s = out.s + 1 end end
    local m = macroCounts()
    local g = (m.general and m.general.max) or 120
    local function count(i)
        local ok, n = CALL(function() return GetMacroInfo(i) end)
        if ok and n == name then out.t = out.t + 1 end
    end
    for i = 1, (m.general and m.general.n) or 0 do count(i) end
    for i = g + 1, g + ((m.char and m.char.n) or 0) do count(i) end
    if out.f > 0 then pcall(faceSetup) end
    if out.s > 0 then pcall(OV.stk.arm) end
    pcall(OV.macWatch)
    soon()
    return out
end
-- m229: a base A / X / Y holding a macro whose text is not the one on its button now (the text edited anywhere: the game's own window too)
-- is set again (faceSetup, out of combat); run with the router's walk (routerMacrosSoon: UPDATE_MACROS and the bar's events)
function OV.faceMacFix()
    if inCombat() then return false end
    for pos, e in pairs(faceStore()) do
        local b = face.buttons[pos]
        if b and type(e) == "table" and e.t == "macro" and OV.ftKind(e) == "macro" then
            local want = OV.ftBody(e, false)
            local okA, have = pcall(function() return b:GetAttribute("wc-fight-macro") end)
            if want and okA and have ~= nil and have ~= want then pcall(faceSetup) return true end
        end
    end
    return false
end
-- m190 HOLD TO CAST: a hold entry for [kind] / [v] (a spell from a book slot, an item / a mount by id, a macro by name, a command by
-- key; never a binding: a press cannot hold a key binding) -> entry, or nil + why
function OV.hold.entry(kind, v)
    if kind == "spell" then
        local cid, cname, cpet = bookSpell(v)
        if not cname then return nil, "bad spell" end
        local r = spellRef(cname) or {}
        return { id = cid, n = cname, i = (cpet and OV.petIcon(cid)) or r.i or 0, pet = cpet or nil }
    elseif kind == "command" then
        local c = OV.byKey(v)
        if not c then return nil, "unknown command" end
        return { t = "command", key = c.key, n = commandName(c), i = c.icon }
    elseif kind == "item" then
        local name = type(v) == "number" and TS(function() return C_Item.GetItemNameByID(v) end)
        if not name then return nil, "bad item" end
        return { t = "item", id = v, n = name, i = TN(function() return C_Item.GetItemIconByID(v) end) }
    elseif kind == "mount" then
        local okm, name, spellID, icon = false, nil, nil, nil
        if type(v) == "number" then okm, name, spellID, icon = CALL(function() return C_MountJournal.GetMountInfoByID(v) end) end
        local sp = okm and WC.isPlain(spellID) and type(spellID) == "number" and TS(function() return C_Spell.GetSpellName(spellID) end)
        if not (okm and WC.isPlain(name) and type(name) == "string" and sp) then return nil, "bad mount" end
        return { t = "mount", id = v, n = name, sp = sp, i = WC.isPlain(icon) and type(icon) == "number" and icon or nil }
    elseif kind == "macro" then
        return OV.macEntry(v)
    elseif kind == "bind" then
        return nil, "bind"
    end
    return nil, "unknown"
end
-- m230 THE SKILL ALERT (feat/ctl-skill-gear; the user, 2026-12-09: "in the combat version of those skill settings, I want to add a skill
-- alert, that has all of the variable settings (for how it looks, color or intensity) that basically visually alerts the player when the
-- skill is ready, and usable (or if its used for buffs then it should flash if they enter combat and its missing since we cant see buffs
-- in combat)"). Per character, per place, In combat only: WowCompanionSpellsDB.alertBy[name-realm][key] = { m = look, a = look } (m the
-- place's In combat press, a its hold / double tap), look = { st 1 glow / 2 pulse / 3 flash / 4 outline, c 1-6 the colour, i 1-3 the
-- intensity, sp 1-3 the speed, b 1 = a buff's check (else ready) }. Set out of combat by the Controller room (Book b108's code 37 then 20 /
-- 21 and the op: OV.alert.OPS). What it reads is plain or NeverSecret only: the shown buttons' own usable / cooling states (ActionBar's
-- buttonState, the app's hud), and for a buff's check the player's buffs read OUT of combat (a fight's auras are secret): the last read
-- before the fight is what the fight starts with, and the buff's own cast in the fight clears it (the cast's event id, plain). Nothing
-- of the game's is written: our own saved data only (no CVar, binding or macro)
OV.alert = { aur = {}, aurN = {}, miss = {}, sent = nil }
OV.alert.OPS = "0 off, 1 on, 2-5 style, 6-11 colour, 12-14 intensity, 15-17 speed, 18 ready, 19 buff missing"
OV.alert.DEF = { st = 2, c = 1, i = 2, sp = 2 }        -- m235: Pulse by default (the user on test 1637: "the pulse should be the default not the glow")
function OV.alert.db(create)
    local k = whoKey()
    if not k then return {} end
    if type(_G.WowCompanionSpellsDB) ~= "table" then
        if not create then return {} end
        _G.WowCompanionSpellsDB = {}
    end
    local db = _G.WowCompanionSpellsDB
    if type(db.alertBy) ~= "table" then if not create then return {} end db.alertBy = {} end
    if type(db.alertBy[k]) ~= "table" then if not create then return {} end db.alertBy[k] = {} end
    return db.alertBy[k]
end
-- a look as saved, checked (nil = none / bad)
function OV.alert.clean(v)
    if type(v) ~= "table" then return nil end
    local function n(x, lo, hi, d) x = tonumber(x); return (x and x >= lo and x <= hi) and math.floor(x) or d end
    return { st = n(v.st, 1, 4, 1), c = n(v.c, 1, 6, 1), i = n(v.i, 1, 3, 2), sp = n(v.sp, 1, 3, 2), b = (v.b == 1 or v.b == true) and 1 or nil }
end
-- the place's looks for the documents: { m = look, a = look } or nil
function OV.alert.ref(k)
    if k == nil then return nil end
    local e = OV.alert.db(false)[k]
    if type(e) ~= "table" then return nil end
    local m, a = OV.alert.clean(e.m), OV.alert.clean(e.a)
    local xm, xa = OV.alert.clean(e.xm), OV.alert.clean(e.xa)              -- m240: the In melee spell's, a Melee hold's
    if not m and not a and not xm and not xa then return nil end
    return { m = m, a = a, xm = xm, xa = xa }
end
-- op [op] on look [v] (nil = none): the new look, or nil (off)
function OV.alert.apply(v, op)
    op = tonumber(op)
    if op == nil then return v, false end
    if op == 0 then return nil, true end
    local o = OV.alert.clean(v) or OV.alert.clean(OV.alert.DEF)
    if op == 1 then return o, true end
    if op >= 2 and op <= 5 then o.st = op - 1
    elseif op >= 6 and op <= 11 then o.c = op - 5
    elseif op >= 12 and op <= 14 then o.i = op - 11
    elseif op >= 15 and op <= 17 then o.sp = op - 14
    elseif op == 18 then o.b = nil
    elseif op == 19 then o.b = 1
    else return v, false end
    return o, true
end
-- the spell id the place casts on its In combat press ([w] 1) or its hold / double tap ([w] 2), or nil (a command, a binding, an item ...);
-- m240 THE IN MELEE ROW: [w] 3 its In melee spell (the row's gear: p76), 4 a Melee hold (m241: none, OV.ms.hdb inert: refused "none") (In combat's; alertBy's xm / xa)
OV.alert.SIDES = { "m", "a", "xm", "xa" }
function OV.alert.spellOf(k, w)
    local e
    if w == 2 then e = OV.hold.at(k, "combat")
    elseif w == 3 then e = OV.ms and OV.ms.at(k, "combat")
    elseif w == 4 then e = OV.ms and OV.ms.hat(k, "combat")
    elseif type(k) == "string" then
        local pos = tonumber(k:sub(2))
        e = pos and faceStore()[pos] or nil
        if type(e) ~= "table" or type(e.n) ~= "string" then e = nil end
    elseif type(k) == "number" then
        e = OV.ftAt(k)
        if not e then
            local sl = readSlot(k)
            if sl.kind == "spell" and type(sl.id) == "number" then return sl.id end
            if sl.kind == "macro" and sl.n then local m = OV.macSpell(sl.n); return m and m.id or nil end
            return nil
        end
    end
    if not e then return nil end
    local t = OV.ftKind(e)
    if t == "spell" then return type(e.id) == "number" and e.id or nil end
    if t == "macro" then local m = OV.macSpell(e.n); return m and m.id or nil end
    return nil
end
-- every look of this character with its spell now: { [spellId] = look } (a spell set on two places: the first one's)
function OV.alert.bySpell()
    local out = {}
    for k, e in pairs(OV.alert.db(false)) do
        if type(e) == "table" then
            for w, side in ipairs(OV.alert.SIDES) do                        -- m240: the In melee spell's too
                local v = OV.alert.clean(e[side])
                if v then
                    local ok, id = pcall(OV.alert.spellOf, k, w)
                    if ok and type(id) == "number" and out[id] == nil then out[id] = v end
                end
            end
        end
    end
    return out
end
-- m231 EACH BUTTON ITS OWN (the user's pick, 2026-12-09: "Each button its own"): the looks by PLACE on [page] (the game's page now by
-- default): { [set * 10 + pos] = { m = look, a = look, id = the press's spell, ida = the hold's } } - the top bar and the app draw a
-- place's own look on its own button (a spell on two places: each its own); the by-spell list stays for the buffs' check and the
-- tap-to-cast bar (not a controller place)
function OV.alert.places(page)
    page = page or gamePage()
    local out, db = {}, OV.alert.db(false)
    if not next(db) then return out end
    for set = 1, SETS do
        for pos = 1, POSITIONS do
            local k = OV.hold.key(page, set, pos)
            local e = k ~= nil and db[k] or nil
            if type(e) == "table" then
                local m, a = OV.alert.clean(e.m), OV.alert.clean(e.a)
                local xm, xa = OV.alert.clean(e.xm), OV.alert.clean(e.xa)   -- m240: the In melee spell's, a Melee hold's
                if m or a or xm or xa then
                    local ok1, id = pcall(OV.alert.spellOf, k, 1)
                    local ok2, ida = pcall(OV.alert.spellOf, k, 2)
                    local ok3, idx = pcall(OV.alert.spellOf, k, 3)
                    local ok4, idxa = pcall(OV.alert.spellOf, k, 4)
                    out[set * 10 + pos] = { m = m, a = a, id = ok1 and id or nil, ida = ok2 and ida or nil,
                                            xm = xm, xa = xa, idx = ok3 and idx or nil, idxa = ok4 and idxa or nil }
                end
            end
        end
    end
    return out
end
-- out of combat: the player's buffs now (ids and names, plain there); a fight keeps the last read
function OV.alert.readAuras()
    if fighting() then return end
    local any = false                                    -- only while a buff's check is set (UNIT_AURA is frequent)
    for _, e in pairs(OV.alert.db(false)) do
        if type(e) == "table" then
            for _, side in ipairs(OV.alert.SIDES) do if type(e[side]) == "table" and e[side].b == 1 then any = true end end
            if any then break end
        end
    end
    if not any then OV.alert.aur, OV.alert.aurN = {}, {} return end
    local ids, names = {}, {}
    for i = 1, 80 do
        local ok, a = CALL(function() return C_UnitAuras.GetAuraDataByIndex("player", i, "HELPFUL") end)
        if not ok or type(a) ~= "table" then break end
        local id = SN(function() return a.spellId end)
        local n = TS(function() return a.name end)
        if id then ids[id] = true end
        if n then names[n] = true end
    end
    OV.alert.aur, OV.alert.aurN = ids, names
end
-- a fight's start: every buff check whose spell the last read did not have is missing (until its own cast or the fight's end)
function OV.alert.fightStart()
    local miss = {}
    for id, v in pairs(OV.alert.bySpell()) do
        if v.b == 1 then
            local n = TS(function() return C_Spell.GetSpellName(id) end)
            if not OV.alert.aur[id] and not (n and OV.alert.aurN[n]) then miss[id] = true end
        end
    end
    OV.alert.miss, OV.alert.fight = miss, true
    OV.alert.send()
end
function OV.alert.cast(id)
    if type(id) ~= "number" or not next(OV.alert.miss) then return end
    local n = TS(function() return C_Spell.GetSpellName(id) end)
    local hit = false
    for m in pairs(OV.alert.miss) do
        if m == id or (n and TS(function() return C_Spell.GetSpellName(m) end) == n) then OV.alert.miss[m] = nil; hit = true end
    end
    if hit then OV.alert.send() end
end
-- the app's word: { type "salert", a = { { id, st, c, i, sp, b } ... }, ms = { missing ids }, f = 1 in a fight } - sent when it changes
function OV.alert.send(force)
    local a, ms = {}, {}
    for id, v in pairs(OV.alert.bySpell()) do a[#a + 1] = { id = id, st = v.st, c = v.c, i = v.i, sp = v.sp, b = v.b } end
    table.sort(a, function(x, y) return x.id < y.id end)
    for id in pairs(OV.alert.miss) do ms[#ms + 1] = id end
    table.sort(ms)
    local pl = {}                                                    -- m231: the places of the page now, each its own look
    for key, v in pairs(OV.alert.places()) do
        pl[#pl + 1] = { s = math.floor(key / 10), p = key % 10, id = v.id, ida = v.ida, m = v.m, a = v.a,
                        idx = v.idx, idxa = v.idxa, xm = v.xm, xa = v.xa }        -- m240: the In melee spell's (p76: its gear's page)
    end
    table.sort(pl, function(x, y) return x.s * 10 + x.p < y.s * 10 + y.p end)
    local doc = { type = "salert", v = PV, a = a, ms = ms, pl = pl, f = OV.alert.fight or nil }
    local key = WC.encode(doc)
    if key == OV.alert.sent and not force then return end
    OV.alert.sent = key
    WC.send(key)
    WC.push()
end
OV.alert.ev = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "PLAYER_ENTERING_WORLD", "ACTIONBAR_PAGE_CHANGED", "UPDATE_BONUS_ACTIONBAR" }) do
    pcall(function() OV.alert.ev:RegisterEvent(e) end)
end
pcall(function() OV.alert.ev:RegisterUnitEvent("UNIT_AURA", "player") end)
pcall(function() OV.alert.ev:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
OV.alert.ev:SetScript("OnEvent", function(_, ev, _, _, spellID)
    pcall(function()
        if ev == "PLAYER_REGEN_DISABLED" then OV.alert.fightStart()
        elseif ev == "PLAYER_REGEN_ENABLED" then OV.alert.miss, OV.alert.fight = {}, nil; OV.alert.readAuras(); OV.alert.send()
        elseif ev == "UNIT_AURA" then OV.alert.readAuras()
        elseif ev == "UNIT_SPELLCAST_SUCCEEDED" then OV.alert.cast(SN(function() return spellID end))
        elseif ev == "ACTIONBAR_PAGE_CHANGED" or ev == "UPDATE_BONUS_ACTIONBAR" then OV.alert.send()     -- m231: the page's places
        elseif ev == "PLAYER_ENTERING_WORLD" then OV.alert.readAuras(); C_Timer.After(3, function() pcall(OV.alert.send, true) end) end
    end)
end)
WC.padMap = {
    version = 1,
    -- m230 THE SKILL ALERT: the app's op [op] (OV.alert.OPS) on the look of place (page, set, pos)'s side [w] (1 its In combat press, 2
    -- its hold / double tap; m240: 3 its In melee spell - the In melee row's gear -, 4 a Melee hold), In combat only, out of combat
    -- only; answer padack "alert"
    alertSet = function(page, set, pos, w, op)
        if inCombat() then ack("alert", false, "combat") return false, "combat" end
        local k = OV.hold.key(page, set, pos)
        if k == nil or (pos == 7 and (k ~= "f7" or w ~= 1)) or not whoKey() then ack("alert", false, "no slot") return false, "no slot" end   -- m232: the bare B's binding (its press only)
        w = (w == 2 or w == 3 or w == 4) and w or 1                   -- m240: 3 the In melee spell's, 4 a Melee hold's
        if w == 2 and not OV.hold.at(k, "combat") then ack("alert", false, "none") return false, "none" end
        if w == 3 and not (OV.ms and OV.ms.at(k, "combat")) then ack("alert", false, "none") return false, "none" end
        if w == 4 and not (OV.ms and OV.ms.hat(k, "combat")) then ack("alert", false, "none") return false, "none" end
        local side = OV.alert.SIDES[w]
        local cur = OV.alert.db(false)[k]
        local nv, ok = OV.alert.apply(type(cur) == "table" and cur[side] or nil, op)
        if not ok then ack("alert", false, "bad value") return false, "bad value" end
        local t = OV.alert.db(nv ~= nil)
        if nv ~= nil or type(t[k]) == "table" then
            t[k] = type(t[k]) == "table" and t[k] or {}
            t[k][side] = nv
            if t[k].m == nil and t[k].a == nil and t[k].xm == nil and t[k].xa == nil then t[k] = nil end
        end
        ack("alert", true, nil, type(k) == "number" and k or nil)
        pcall(OV.alert.readAuras)
        soon(); pcall(OV.alert.send)
        return true
    end,
    -- m230: the controller's A / Right ([dir] 1) or Left (-1) on the skill page's alert row [row] (PadTabCtl p71: "aon" on / off, "ast"
    -- the style, "acol" the colour, "aint" the intensity, "aspd" the speed, "atrig" Ready / Buff missing) of side [w]: the next value
    -- round, then [alertSet] (a row other than "aon" on an alert that is off turns it on with that value)
    alertStep = function(page, set, pos, w, row, dir, wrap)
        if inCombat() then ack("alert", false, "combat") return false, "combat" end
        local k = OV.hold.key(page, set, pos)
        if k == nil then ack("alert", false, "no slot") return false, "no slot" end
        w = (w == 2 or w == 3 or w == 4) and w or 1                   -- m240: 3 the In melee spell's, 4 a Melee hold's
        local cur = OV.alert.db(false)[k]
        local v = type(cur) == "table" and OV.alert.clean(cur[OV.alert.SIDES[w]]) or nil
        local base = v or OV.alert.clean(OV.alert.DEF)
        dir = (dir == -1) and -1 or 1
        -- m236 (feat/ctl-sheet-choices): Left / Right stop at the row's ends (wrap: A, the next round)
        local function rnd(x, n) if wrap == false then return math.max(1, math.min(n, x + dir)) end return ((x - 1 + dir) % n) + 1 end
        local op
        if row == "aon" and wrap == false then op = dir < 0 and 0 or 1
        elseif row == "atrig" and wrap == false then op = dir < 0 and 18 or 19
        elseif row == "aon" then op = v and 0 or 1
        elseif row == "ast" then op = 1 + (v and rnd(base.st, 4) or base.st)
        elseif row == "acol" then op = 5 + (v and rnd(base.c, 6) or base.c)
        elseif row == "aint" then op = 11 + (v and rnd(base.i, 3) or base.i)
        elseif row == "aspd" then op = 14 + (v and rnd(base.sp, 3) or base.sp)
        elseif row == "atrig" then op = (v and base.b ~= 1) and 19 or ((v and base.b == 1) and 18 or 19)
        else ack("alert", false, "bad value") return false, "bad value" end
        return WC.padMap.alertSet(page, set, pos, w, op)
    end,
    -- m230: { [spellId] = look } now (ActionBar's top bar), and whether a buff's check says [id] is missing in this fight
    alertSpells = function() return OV.alert.bySpell() end,
    alertPlaces = function(page) return OV.alert.places(page) end,          -- m231: each button its own
    alertMissing = function(id) return OV.alert.miss[id] == true end,
    -- m190 HOLD TO CAST: a place's hold spell / thing (out of combat; this character; only while the probe said the marker works).
    -- [kind] / [v] as OV.hold.entry. Answer: padack "hold" / "unhold"
    putHold = function(page, set, pos, kind, v, tab)
        if inCombat() then ack("hold", false, "combat") return false, "combat" end
        if type(set) ~= "number" or set < 1 or set > SETS or type(pos) ~= "number" or pos < 1 or pos > POSITIONS then
            ack("hold", false, "bad place") return false, "bad place"
        end
        if pos == 7 then ack("hold", false, "b") return false, "b" end      -- never on B (the user, 2026-11-24)
        local k = OV.hold.key(page, set, pos)
        if k == nil then ack("hold", false, "no slot") return false, "no slot" end
        if not OV.hold.has(page, set, pos) then ack("hold", false, "empty") return false, "empty" end      -- a hold needs a press
        if not whoKey() then ack("hold", false, "no character") return false, "no character" end
        local e, why = OV.hold.entry(kind, v)
        if not e then ack("hold", false, why) return false, why end
        e.page, e.set, e.pos = page, set, pos
        local was = OV.hold.db(false, tab)[k]                           -- m226: a new second action keeps the place's own settings
        if type(was) == "table" then e.fm, e.dt, e.hn, e.dw = was.fm, was.dt, was.hn, was.dw end
        OV.hold.db(true, tab)[k] = e
        pcall(routerMacros); pcall(routerBind, "hold")
        ack("hold", true, nil, type(k) == "number" and k or nil)
        soon(); pcall(OV.hold.tick, true)
        return true
    end,
    clearHold = function(page, set, pos, tab)
        if inCombat() then ack("unhold", false, "combat") return false, "combat" end
        local k = OV.hold.key(page, set, pos)
        if k == nil or OV.hold.db(false, tab)[k] == nil then ack("unhold", false, "none") return false, "none" end
        OV.hold.db(false, tab)[k] = nil
        pcall(routerMacros); pcall(routerBind, "hold")
        ack("unhold", true, nil, type(k) == "number" and k or nil)
        soon(); pcall(OV.hold.tick, true)
        return true
    end,
    holdAt = function(page, set, pos, tab) return OV.hold.at(OV.hold.key(page, set, pos), tab) end,
    -- m240 THE MELEE / RANGE SWAP: a place's second action in melee (out of combat; this character; the In combat tab only ([tab]
    -- "combat"; the user: "No wrong this needs to be in combat ONLY");
    -- [kind] / [v] as OV.hold.entry: a spell from a book slot, an item, a mount, a macro, a command - never a binding, never B). The
    -- place needs nothing of its own (the swap may be all it does). Answer: padack "swap" / "unswap"
    putSwap = function(page, set, pos, kind, v, tab)
        if inCombat() then ack("swap", false, "combat") return false, "combat" end
        if tab ~= "combat" then ack("swap", false, "in combat only") return false, "in combat only" end   -- the user: "No wrong this needs to be in combat ONLY"
        if type(set) ~= "number" or set < 1 or set > SETS or type(pos) ~= "number" or pos < 1 or pos > POSITIONS then
            ack("swap", false, "bad place") return false, "bad place"
        end
        if pos == 7 then ack("swap", false, "b") return false, "b" end      -- never on B (its Back on every layer), as a hold
        local k = OV.hold.key(page, set, pos)
        if k == nil then ack("swap", false, "no slot") return false, "no slot" end
        if not whoKey() then ack("swap", false, "no character") return false, "no character" end
        local e, why = OV.hold.entry(kind, v)
        if not e then ack("swap", false, why) return false, why end
        e.page, e.set, e.pos = page, set, pos
        OV.ms.db(true, tab)[k] = e
        pcall(routerMacros); pcall(OV.ms.arm); pcall(routerBind, "swap")
        ack("swap", true, nil, type(k) == "number" and k or nil)
        soon()
        return true
    end,
    clearSwap = function(page, set, pos, tab)
        if inCombat() then ack("unswap", false, "combat") return false, "combat" end
        local k = OV.hold.key(page, set, pos)
        if k == nil or OV.ms.db(false, tab)[k] == nil then ack("unswap", false, "none") return false, "none" end
        OV.ms.db(false, tab)[k] = nil
        pcall(routerMacros); pcall(OV.ms.arm); pcall(routerBind, "swap")
        ack("unswap", true, nil, type(k) == "number" and k or nil)
        soon()
        return true
    end,
    swapAt = function(page, set, pos, tab) return OV.ms.at(OV.hold.key(page, set, pos), tab) end,
    -- m240 THE MELEE HOLD (from the two tabs tried); m241 INERT (OV.ms.hdb): a put is refused "unused" (nothing stored); a clear finds
    -- none ("none": what the test build saved stays as it is). Answer: padack "mhold" / "unmhold"
    putSwapHold = function() ack("mhold", false, "unused") return false, "unused" end,
    clearSwapHold = function(page, set, pos, tab)
        if inCombat() then ack("unmhold", false, "combat") return false, "combat" end
        local k = OV.hold.key(page, set, pos)
        if k == nil or OV.ms.hdb(false, tab)[k] == nil then ack("unmhold", false, "none") return false, "none" end
        OV.ms.hdb(false, tab)[k] = nil
        pcall(routerMacros); pcall(OV.ms.arm); pcall(routerBind, "swap"); pcall(routerBind, "hold")
        ack("unmhold", true, nil, type(k) == "number" and k or nil)
        soon(); pcall(OV.hold.tick, true)
        return true
    end,
    swapHoldAt = function(page, set, pos, tab) return OV.ms.hat(OV.hold.key(page, set, pos), tab) end,
    -- the character's In melee spells On / Off (Settings > Controller): "off" = Off; nil / "near" = On (nothing stored; "far", an older
    -- app's At range, is On too: every class the same way round now). Out of combat only. Answer: padack "swapway"
    swapWay = function(w)
        if inCombat() then ack("swapway", false, "combat") return false, "combat" end
        local k = whoKey()
        if not k then ack("swapway", false, "no character") return false, "no character" end
        if w ~= nil and w ~= "near" and w ~= "far" and w ~= "off" then ack("swapway", false, "bad value") return false, "bad value" end
        if w == "far" then w = nil end
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local db = _G.WowCompanionSpellsDB
        if w ~= nil and w ~= OV.ms.classWay() then
            if type(db.swapWay) ~= "table" then db.swapWay = {} end
            db.swapWay[k] = w
        elseif type(db.swapWay) == "table" then
            db.swapWay[k] = nil
        end
        pcall(routerMacros); pcall(OV.ms.arm); pcall(routerBind, "swap")
        ack("swapway", true)
        emit(true)
        return true
    end,
    swapWayNow = function() return OV.ms.way() end,
    -- m204 (Book b89: the Bind box's Undo of a hold placed by a long press): the place's hold entry [e] as it was, back (out of combat;
    -- this character); answer padack "hold"
    holdRestore = function(page, set, pos, tab, e)
        if inCombat() then ack("hold", false, "combat") return false, "combat" end
        if type(e) ~= "table" or pos == 7 then ack("hold", false, "bad place") return false, "bad place" end
        local k = OV.hold.key(page, set, pos)
        if k == nil or not whoKey() then ack("hold", false, "no slot") return false, "no slot" end
        local c = {}
        for k2, v2 in pairs(e) do c[k2] = v2 end
        OV.hold.db(true, tab)[k] = c
        pcall(routerMacros); pcall(routerBind, "hold")
        ack("hold", true, nil, type(k) == "number" and k or nil)
        soon(); pcall(OV.hold.tick, true)
        return true
    end,
    -- [col] the app's value (Book b101's fourth-page code 37, then this column): 1 / 2 = the main action On release / On press, 3 / 4 = the
    -- second action on a Hold / a Double tap, 5-9 = the hold's looks 2-6, 10-19 = the double tap's window (OV.hold.DW). The place's hold
    -- entry on tab [tab] (a place with no hold has no second action: refused "none"). Answer: padack "holdmode"
    holdMode = function(page, set, pos, tab, col, mel)
        if inCombat() then ack("holdmode", false, "combat") return false, "combat" end
        if pos == 7 then                                                -- m242: the bare B's Back (Hold / Double tap, its window)
            if set ~= 1 or mel then ack("holdmode", false, "none") return false, "none" end
            return OV.bdt.set(col)
        end
        tab = tab == "combat" and "combat" or "normal"
        local k = OV.hold.key(page, set, pos)
        local e                                                         -- m240: [mel] a Melee hold (its own settings; m241: none)
        if k ~= nil then if mel then e = OV.ms.hat(k, tab) else e = OV.hold.at(k, tab) end end
        if not e then ack("holdmode", false, "none") return false, "none" end
        col = tonumber(col)
        -- LT + RT (set 4): both triggers held, none free for the launcher's code - no double tap there (the coordinator, 2026-12-07)
        if col == 4 and set == 4 then ack("holdmode", false, "ltrt") return false, "ltrt" end
        if col == 1 then e.fm = "r"
        elseif col == 2 then e.fm = "p"
        elseif col == 3 then e.dt = nil
        elseif col == 4 then e.dt = true
        elseif col and col >= 5 and col <= 9 then e.hn = col - 3
        elseif col and col >= 10 and col <= 19 then e.dw = OV.hold.DW[col - 9]
        else ack("holdmode", false, "bad value") return false, "bad value" end
        pcall(routerMacros)
        ack("holdmode", true, nil, type(k) == "number" and k or nil)
        soon(); pcall(OV.hold.tick, true)
        return true
    end,
    -- the controller's A on chip [which] (1 the main, 2 the second action, 3 the time; PadTabCtl's chips): the place's NEXT value, as
    -- the app's own chips step it (ButtonModes) - the main On press <-> On release (as before: the Jump on the press), Hold <-> Double
    -- tap, the hold's looks round 2-6 (from Settings') or the double tap's window round OV.hold.DW (from 300 ms); then [holdMode]
    holdModeStep = function(page, set, pos, tab, which, dir, mel)
        if inCombat() then ack("holdmode", false, "combat") return false, "combat" end
        if pos == 7 then                                                -- m242: the bare B's Back
            if set ~= 1 or mel then ack("holdmode", false, "none") return false, "none" end
            return OV.bdt.step(which, dir)
        end
        tab = tab == "combat" and "combat" or "normal"
        local k = OV.hold.key(page, set, pos)
        local e                                                         -- m240: [mel] a Melee hold (m241: none)
        if k ~= nil then if mel then e = OV.ms.hat(k, tab) else e = OV.hold.at(k, tab) end end
        if not e then ack("holdmode", false, "none") return false, "none" end
        local col
        if which == 1 then
            local fs = faceStore()
            local jump = set == 1 and pos == 8 and not (tab == "combat" and type(fs[8]) == "table" and fs[8].n)
            local press = e.fm == "p" or (e.fm == nil and jump)
            col = press and 1 or 2
            if dir then col = dir < 0 and 2 or 1 end                      -- m236 (feat/ctl-sheet-choices): Left On press, Right On release
        elseif which == 2 then col = e.dt and 3 or 4
            if dir then col = dir < 0 and 3 or 4 end                      -- Left Hold, Right Double tap
        elseif which == 3 then
            if e.dt then
                local w, i = OV.hold.dwOf(e), 1
                for j, v in ipairs(OV.hold.DW) do if v == w then i = j end end
                if dir then col = 9 + math.max(1, math.min(#OV.hold.DW, i + dir))
                else col = 9 + (i % #OV.hold.DW) + 1 end
            else
                local n = (type(e.hn) == "number" and e.hn >= OV.hold.HN_MIN and e.hn <= OV.hold.HN_MAX) and e.hn or OV.hold.ticks()
                if dir then n = math.max(OV.hold.HN_MIN, math.min(OV.hold.HN_MAX, n + dir))
                else
                    n = n + 1
                    if n > OV.hold.HN_MAX then n = OV.hold.HN_MIN end
                end
                col = n + 3
            end
        else ack("holdmode", false, "bad value") return false, "bad value" end
        return WC.padMap.holdMode(page, set, pos, tab, col, mel)
    end,
    -- m242: B's Back now - true while a double tap (and its window, ms); false = a Hold (PadTabCtl p78: B's page rows)
    bBack = function() return OV.bdt.on(), OV.bdt.dw() end,
    -- the top screen's ring for the press at router position [pos] on layer [set] (1 bare .. 4 LT + RT): true = a double tap (no ring),
    -- else false and the place's own ring point R in seconds (its own looks, else the clock's: holdSecs) - from the last holdmap's md
    placeRing = function(pos, set)
        local m = (OV.hold.mdNow or {})[(OV.hold.LAYN[set or 1] or "bare") .. ":" .. tostring(pos)]
        if type(m) == "table" and m.d == 1 then return true end
        return false, OV.hold.ringSecs(type(m) == "table" and m.n or nil)
    end,
    ringSecsOf = function(n) return OV.hold.ringSecs(n) end,
    holdTab = function() return OV.hold.tabNow() end,                    -- the tab whose holds would fire now (the top bar's badges)
    holdOk = function(page, set, pos) return OV.hold.has(page, set, pos) end,            -- the place may take a hold (it has a press)
    holdOn = function() return OV.hold.usable() end,
    -- m194: the hold time (Book b82's page-3 codes 29 / 30 / 31 = Short / Normal / Long: 2 / 3 / 4 looks of the hold clock) and what
    -- it is now; the Bind box times its own held press against [holdSecs] (out of combat: add-on code has the clock there) - the
    -- point where the router's hold is SURE whatever the clock's phase (each look 0.2 s and up to a frame), as the app's arc fills to it
    holdTicks = function(n) return OV.hold.setTicks(n) end,
    holdTicksNow = function() return OV.hold.ticks() end,
    holdSecs = function() return OV.hold.ringSecs() end,               -- m204: the ring's full point R (was m199's F): the tap below it
    fireSecs = function() return OV.hold.fireSecs() end,               -- m204: the launcher's fire point F (+ the bump)
    holdLookAt = function(pos) local k = OV.hold.keptAt[pos]; return OV.hold.lookAt[pos], OV.hold.needAt[pos], (type(k) == "table" and k.n) or OV.hold.need() or 3 end,   -- m226: its own need   -- m206: the clock's first / need-th look
    holdBump = function(k) return OV.hold.setBump(k) end,              -- m202: Book b88's fourth-page codes 11-14 (the app's session bump)
    emit = function(force) if emit(force) then WC.push() end end,
    showPage = function(page)
        if type(page) ~= "number" or page < 1 or page > PAGES then return false, "bad page" end
        shownPage = page
        emit(true); WC.push()
        return true
    end,
    commands = function() return commandList() end,
    extraList = function() return extraList() end,             -- m33: the Extra tab, its order
    -- read-only views for the tab's controller half (PadTabCtl.lua)
    page = function() return shownPage or gamePage() end,
    slotAt = function(page, set, pos)
        if BINDS.STICK[pos] then return OV.stk.view(set, pos) end      -- m150: L3 / R3 (no bar slot)
        if fixed(set, pos) then return { kind = "fixed", n = word(FIXED[pos]), pos = pos, face = (FACE[pos] or pos == 7) or nil, cf = faceRef(pos),
                                         bk = (pos == 7) or nil,             -- m232: B - its Back (m242: a Hold or a Double tap)
                                         bd = (pos == 7 and OV.bdt.ref()) or nil,     -- m242: B's Back on a double tap, its window
                                         h = OV.hold.ref(OV.hold.at("f" .. pos)), hc = OV.hold.ref(OV.hold.at("f" .. pos, "combat")),   -- m190: its holds
                                         x = OV.ms and OV.ms.ref(OV.ms.at("f" .. pos)), xc = OV.ms and OV.ms.ref(OV.ms.at("f" .. pos, "combat")),   -- m240: its swaps
                                         xh = OV.ms and OV.hold.ref(OV.ms.hat("f" .. pos)), xhc = OV.ms and OV.hold.ref(OV.ms.hat("f" .. pos, "combat")) } end
        local s = storage(page, set, pos)
        local v = OV.view(set, pos, s)                                 -- m41 / m43: the overlay's command, its fight spell
        if type(v) == "table" then
            v.h = OV.hold.ref(OV.hold.at(s)); v.hc = OV.hold.ref(OV.hold.at(s, "combat"))     -- m190: its holds
            v.x = OV.ms and OV.ms.ref(OV.ms.at(s)); v.xc = OV.ms and OV.ms.ref(OV.ms.at(s, "combat"))   -- m240: its swaps
            v.xh = OV.ms and OV.hold.ref(OV.ms.hat(s)); v.xhc = OV.ms and OV.hold.ref(OV.ms.hat(s, "combat"))   -- the Melee holds
        end
        return v
    end,
    -- m34 a game binding onto a button (out of combat; the place must allow it): stored for the character, the router binds it
    putBind = function(page, set, pos, key)
        if BINDS.STICK[pos] then return OV.stk.put(set, pos, key) end  -- m150: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("bind", false, why) return false, why end
        if not bindByKey(key) then ack("bind", false, "unknown", s) return false, "unknown" end
        local ok, bwhy = bindAllowed(set, pos)
        if not ok then ack("bind", false, bwhy, s) return false, bwhy end
        if not bindChord(set, pos) then ack("bind", false, "no key", s) return false, "no key" end
        bindStore()[set .. ":" .. pos] = key
        OV.db()[s] = nil                                                -- m41: one thing per button: a command there goes
        pcall(routerMacros)
        pcall(routerBind, "bind")
        ack("bind", true, nil, s)
        soon()
        return true
    end,
    bindAllowed = function(set, pos) return bindAllowed(set, pos) end,
    stickSaved = function(set, pos) return OV.stk.saved(set, pos) end,             -- m157: the Bind box's undo (Book b57)
    stickRestore = function(set, pos, sv) return OV.stk.restore(set, pos, sv) end,
    made = function(key) return OV.byKey(key) ~= nil end,           -- m41: the overlay needs no macro
    -- m159: a command for the cast bar's own cell (ActionBar cb9): its key, name, icon and line; nil = no such command (DSBAR: none)
    castBarCmd = function(key)
        local c = type(key) == "string" and key:sub(1, 5) ~= "DSBAR" and OV.byKey(key) or nil
        if not c then return nil end
        local sid, si = OV.srShown(c.sr)                                -- m210: a spell radial's command wears its shown spell
        return { key = c.key, n = commandName(c), i = si or c.icon, body = c.body, sid = sid }
    end,
    commandName = function(key) for _, c in ipairs(COMMANDS) do if c.key == key then return commandName(c) end end end,
    macrosFull = function()
        local m = macroCounts()
        return m.general ~= nil and m.general.max ~= nil and m.general.n >= m.general.max
    end,
    -- a spell from the book (its book slot) onto a button
    putSpell = function(page, set, pos, bookSlot)
        if BINDS.STICK[pos] then return OV.stk.putThing(set, pos, "spell", bookSlot) end     -- m157: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("spell", false, why) return false, why end
        OV.off(s)                                                       -- m41
        if type(bookSlot) ~= "number" then ack("spell", false, "bad spell", s) return false, "bad spell" end
        local okI, info = CALL(function() return C_SpellBook.GetSpellBookItemInfo(bookSlot, BANK_PLAYER) end)
        local spellID = okI and type(info) == "table" and TN(function() return info.spellID end)
        local pid, _, pet = bookSpell(bookSlot)                         -- m163: a pet slot as it travels
        if pet then spellID = pid end
        if not spellID then ack("spell", false, "bad spell", s) return false, "bad spell" end
        local was = readSlot(s)
        CALL(function() return ClearCursor() end)
        OV.pick(bookSlot)
        local ok = place(s, "spell", spellID)
        if ok then attackAfter(s, was) end
        ack("spell", ok, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
    -- m33 AN ITEM from the bags onto a button, the game's own way (no macro): pick it up by its id, place, read the slot back
    -- m163: a player's macro onto L3 / R3 (by name: its own text on the stick's button); a bar slot is Book b63's own cursor road
    -- m177: and onto a BAR SLOT (the Controller room's chooser, PadTabCtl p57): the game's own cursor road, as putItem's
    putMacro = function(page, set, pos, name)
        if BINDS.STICK[pos] then return OV.stk.putThing(set, pos, "macro", name) end
        local s, why = target(page, set, pos)
        if not s then ack("macro", false, why) return false, why end
        local mi = type(name) == "string" and WC.isPlain(name) and macroIndex(name)
        if not mi then ack("macro", false, "missing", s) return false, "missing" end
        OV.off(s)                                                       -- m41
        local was = readSlot(s)
        CALL(function() return ClearCursor() end)
        CALL(function() return PickupMacro(mi) end)
        local ok = place(s, "macro", mi)
        if ok then attackAfter(s, was) end
        ack("macro", ok, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
    macList = function() return OV.macList() end,                   -- m177: the chooser's Macros grid (PadTabCtl p57)
    macroRenamed = function(old, new, general) return OV.macRename(old, new, general) end,       -- m163 (the Macros room)
    macroDeleted = function(name, general) return OV.macRename(name, nil, general) end,
    macroEdited = function(name) return OV.macEdited(name) end,                                 -- m229 (the Macros room's body write)
    putItem = function(page, set, pos, itemID)
        if BINDS.STICK[pos] then return OV.stk.putThing(set, pos, "item", itemID) end        -- m157: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("item", false, why) return false, why end
        OV.off(s)                                                       -- m41
        if type(itemID) ~= "number" then ack("item", false, "bad item", s) return false, "bad item" end
        local was = readSlot(s)
        CALL(function() return ClearCursor() end)
        CALL(function() if type(PickupItem) == "function" then return PickupItem(itemID) end return C_Item.PickupItem(itemID) end)
        local ok = place(s, "item", itemID)
        if ok then attackAfter(s, was) end
        ack("item", ok, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
    -- m33 A MOUNT from the Mount Journal onto a button, the game's own way (the journal's own pickup by its displayed place; when the
    -- journal's filters hide it, its summon spell)
    putMount = function(page, set, pos, mountID)
        if BINDS.STICK[pos] then return OV.stk.putThing(set, pos, "mount", mountID) end      -- m157: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("mount", false, why) return false, why end
        OV.off(s)                                                       -- m41
        if type(mountID) ~= "number" then ack("mount", false, "bad mount", s) return false, "bad mount" end
        local was = readSlot(s)
        CALL(function() return ClearCursor() end)
        local at = nil
        local okn, n = CALL(function() return C_MountJournal.GetNumDisplayedMounts() end)
        for i = 1, (okn and type(n) == "number" and WC.isPlain(n) and n or 0) do
            local okd, id = CALL(function() return C_MountJournal.GetDisplayedMountID(i) end)
            if okd and id == mountID then at = i break end
        end
        if at then CALL(function() return C_MountJournal.Pickup(at) end)
        else
            local okm, _, spellID = CALL(function() return C_MountJournal.GetMountInfoByID(mountID) end)
            if okm and type(spellID) == "number" then CALL(function() return C_Spell.PickupSpell(spellID) end) end
        end
        CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
        CALL(function() return ClearCursor() end)
        local now = readSlot(s)
        local ok = now.mount == mountID
        if ok then attackAfter(s, was) end
        ack("mount", ok, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
    -- a game command onto a button: its macro is made ONCE (a General macro), then reused
    -- m41: a command onto a button = this character's OVERLAY entry for that slot (no macro, the bar slot untouched)
    putCommand = function(page, set, pos, key)
        if BINDS.STICK[pos] then return OV.stk.putThing(set, pos, "command", key) end        -- m157: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("command", false, why) return false, why end
        local c = OV.byKey(key)
        if not c then ack("command", false, "unknown command", s) return false, "unknown command" end
        if set == 1 and pos <= 4 and dpadWant() == true then ack("command", false, "dpad bar", s) return false, "dpad bar" end
        bindStore()[set .. ":" .. pos] = nil                             -- one thing per button: a binding there goes
        OV.db()[s] = { k = c.key, page = page, set = set, pos = pos }
        pcall(routerMacros); pcall(routerBind, "command")
        ack("command", true, nil, s)
        soon()
        return true
    end,
    -- m32 MOVE (the user 2026-10-07: "I want the ability to Move a skill or ability"; "hovering over a button with a spell swaps with A"):
    -- what is on one button goes onto another, and a taken target SWAPS. The game's own cursor road, out of combat: pick the source up,
    -- place it on the target (the game hands back what was there), place that on the source. Anything moves whole (a spell, an item, a
    -- macro, a mount, a combat or start-attack button); the start-attack records follow their buttons. Neither may be a fixed button.
    -- m208 PER TAB (the 1.0.39 report and the user's ruling 2026-11-27: "a swap moves ONLY the spells of the tab it's done on. In combat
    -- moves only the In combat spells; Out of combat moves only the Out of combat spells"): `layer` = "combat" (the In combat tab: the
    -- fight-layer entries alone, no game cursor), "normal" (the Out of combat tab: the bar slots and our commands, the fight layer stays
    -- on its buttons); nil = m43's whole button, as before
    move = function(fpage, fset, fpos, tpage, tset, tpos, layer)
        local fs, why = target(fpage, fset, fpos)
        if not fs then ack("move", false, why) return false, why end
        local ts, twhy = target(tpage, tset, tpos)
        if not ts then ack("move", false, twhy, fs) return false, twhy end
        if fs == ts then ack("move", false, "same", fs) return false, "same" end
        -- m43: the fight spells go with the move (a swap swaps them); one on an otherwise empty button moves alone
        local function moveFight()
            local db, ff, tf = OV.ftdb(), OV.ftAt(fs), OV.ftAt(ts)
            -- m132: the whole entry moves (a fight-layer command / binding / item / mount keeps its kind and key)
            local function cp(e, pg, st, ps)
                if not e then return nil end
                local n = {}
                for k, v in pairs(e) do n[k] = v end
                n.page, n.set, n.pos = pg, st, ps
                return n
            end
            db[ts] = cp(ff, tpage, tset, tpos)
            db[fs] = cp(tf, fpage, fset, fpos)
            pcall(routerMacros)
            OV.rebind = true                                             -- m132: a fight-layer binding's chord moves with it
        end
        if layer == "combat" then                                        -- m208: the In combat tab's swap: the fight layer only
            if not OV.ftAt(fs) then ack("move", false, "empty", fs) return false, "empty" end
            if tset == 1 and tpos <= 4 and dpadWant() == true then ack("move", false, "dpad bar", ts) return false, "dpad bar" end
            if OV.ftAt(ts) and fset == 1 and fpos <= 4 and dpadWant() == true then ack("move", false, "dpad bar", fs) return false, "dpad bar" end
            moveFight()
            pcall(routerBind, "fight layer")
            ack("move", true, nil, ts)
            soon()
            return true
        end
        if layer == "normal" then moveFight = function() end end         -- m208: the Out of combat tab's swap leaves the fight layer be
        if OV.ftAt(fs) and not OV.at(fs) and readSlot(fs).kind == "none" and layer ~= "normal" then
            if tset == 1 and tpos <= 4 and dpadWant() == true then ack("move", false, "dpad bar", ts) return false, "dpad bar" end
            moveFight()
            ack("move", true, nil, ts)
            soon()
            return true
        end
        -- m41: an overlay command moves as the overlay (a taken target swaps); the bar slots underneath stay the player's
        local fe, te = OV.at(fs), OV.at(ts)
        if fe or te then
            if not fe then ack("move", false, "command-there", ts) return false, "command-there" end
            if tset == 1 and tpos <= 4 and dpadWant() == true then ack("move", false, "dpad bar", ts) return false, "dpad bar" end
            if te and fset == 1 and fpos <= 4 and dpadWant() == true then ack("move", false, "dpad bar", fs) return false, "dpad bar" end
            local db = OV.db()
            db[fs] = te and { k = te.k, page = fpage, set = fset, pos = fpos } or nil
            db[ts] = { k = fe.k, page = tpage, set = tset, pos = tpos }
            bindStore()[tset .. ":" .. tpos] = nil
            moveFight()                                                  -- m43
            pcall(routerMacros); pcall(routerBind, "command")
            ack("move", true, nil, ts)
            soon()
            return true
        end
        local a, b = readSlot(fs), readSlot(ts)
        if a.kind == "none" then ack("move", false, "empty", fs) return false, "empty" end
        CALL(function() return ClearCursor() end)
        CALL(function() return (WC.slotPickup or PickupAction)(fs) end)
        CALL(function() return (WC.slotPlace or PlaceAction)(ts) end)
        local okC, held = CALL(function() return GetCursorInfo() end)
        if okC and held ~= nil then CALL(function() return (WC.slotPlace or PlaceAction)(fs) end) end
        CALL(function() return ClearCursor() end)
        local a2, b2 = readSlot(fs), readSlot(ts)
        local function same(x, y) return x.kind == y.kind and x.id == y.id and x.n == y.n end
        local ok = same(b2, a) and ((b.kind == "none" and a2.kind == "none") or same(a2, b))
        if ok then
            local recs = attackDB().slots
            recs[fs], recs[ts] = recs[ts], recs[fs]
            moveFight()                                                  -- m43
            if routerMacrosSoon then routerMacrosSoon() end              -- the router reads slot macro texts per slot (m26)
        end
        ack("move", ok, not ok and "refused" or nil, ts)
        soon()
        return ok
    end,
    -- empty a button (the room asks first, naming what is on it); a combat button's own macro goes too when no other slot uses it
    clear = function(page, set, pos)
        if BINDS.STICK[pos] then return OV.stk.clear(set, pos) end     -- m150: L3 / R3
        local s, why = target(page, set, pos)
        if not s then ack("clear", false, why) return false, why end
        if OV.ftAt(s) then OV.ftdb()[s] = nil; pcall(routerMacros) end   -- m43: the whole button, its fight spell too
        if OV.at(s) then                                                -- m41: the overlay command comes off; the bar slot stays as it is
            OV.db()[s] = nil
            pcall(routerMacros); pcall(routerBind, "uncommand")
            ack("clear", true, nil, s)
            soon()
            return true
        end
        if bindAt(set, pos) then                                        -- m34: a binding comes off; the button's own action stays
            bindStore()[set .. ":" .. pos] = nil
            pcall(routerBind, "unbind")
            ack("clear", true, nil, s)
            soon()
            return true
        end
        local was = readSlot(s)
        CALL(function() return ClearCursor() end)
        CALL(function() return (WC.slotPickup or PickupAction)(s) end)
        CALL(function() return ClearCursor() end)
        local ok = readSlot(s).kind == "none"
        if ok and was.kind == "combat" then dropIfUnused(was.id, s) end
        if ok then attackAfter(s, was) end
        ack("clear", ok, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
    -- m55 A FORM'S OWN In-combat spell on the bare set's position (1-4 the D-pad, 5 / 6 / 8 the faces), out of combat; nothing of the
    -- player's changes (the router's header text, as every fight spell)
    -- m204: `set` = the layer (none = the bare set): a trigger set's place is the form's own too (OV.ffKey)
    putCombatForm = function(form, pos, bookSlot, set)
        if inCombat() then ack("cform", false, "combat") return false, "combat" end
        if not OV.formOf(form) then ack("cform", false, "no form") return false, "no form" end
        local fk = OV.ffKey(set, pos)
        if not fk then ack("cform", false, "reserved") return false, "reserved" end
        if not whoKey() then ack("cform", false, "no character") return false, "no character" end
        local id, name, pet = bookSpell(bookSlot)
        if not name then ack("cform", false, "bad spell") return false, "bad spell" end
        local r = spellRef(name) or {}
        local t = OV.ffdb()
        if type(t[form]) ~= "table" then t[form] = {} end
        t[form][fk] = { id = id, n = name, i = (pet and OV.petIcon(id)) or r.i or 0, lo = (not pet) and OV.rkMark(id, name, t[form][fk]) or nil, pet = pet or nil }   -- m163; m163a: a pet's icon by its id   -- m143 / m144: below the top on purpose = never upgraded
        pcall(routerMacros)
        ack("cform", true)
        soon()
        return true
    end,
    clearCombatForm = function(form, pos, set)
        if inCombat() then ack("uncform", false, "combat") return false, "combat" end
        local fk = OV.ffKey(set, pos)
        local t = OV.ffdb()[form]
        if fk and type(t) == "table" then t[fk] = nil; if next(t) == nil then OV.ffdb()[form] = nil end end
        pcall(routerMacros)
        ack("uncform", true)
        soon()
        return true
    end,
    -- what a form's position holds (PadTabCtl's In combat view with a form chosen): its own entry, or nil
    formFight = function(form, pos, set) local fk = OV.ffKey(set, pos); return fk and OV.ffAt(form, fk) or nil end,   -- m204: per set
    -- m208: the In combat tab's swap with a form chosen: that form's own entries alone (formFightBy[form][set * 10 + pos]); a taken place
    -- swaps, an empty one gets it. Nothing of the caster's (its fight spells, the bar) moves; out of combat only
    moveFormFight = function(form, fset, fpos, tset, tpos)
        if inCombat() then ack("move", false, "combat") return false, "combat" end
        if not OV.formOf(form) then ack("move", false, "no form") return false, "no form" end
        local fk, tk = OV.ffKey(fset, fpos), OV.ffKey(tset, tpos)
        if not (fk and tk) then ack("move", false, "reserved") return false, "reserved" end
        if fk == tk then ack("move", false, "same") return false, "same" end
        local t = OV.ffdb()[form]
        if type(t) ~= "table" or not OV.ffAt(form, fk) then ack("move", false, "empty") return false, "empty" end
        t[fk], t[tk] = t[tk], t[fk]
        pcall(routerMacros)
        ack("move", true)
        soon()
        return true
    end,
    macLook = function(name) return OV.macLook(name) end,              -- m165: a macro's look now ({ i, ms, mt }; ActionBar nbar3)
    forms = function() return OV.forms() end,
    -- m57: the room's chosen form for the out-of-combat bars (0 / nil = the caster's); its slot for a place (Book's bind); the form bar's set
    formEdit = function(id)
        local fe = (type(id) == "number" and id ~= 0) and id or nil
        if fe ~= OV.fe then OV.fe = fe; soon() end
    end,
    formSlot = function(form, pos)
        local first = OV.fsdb()[form]
        return type(first) == "number" and (first + pos - 1) or nil
    end,
    formLearn = function() return OV.formLearn() end,
    stanceShown = function() if OV.stanceAt() then return (OV.barForm()) end end,   -- m142 review: the active form whose bar the game lays over a set                     -- m142: Book b49's bind keeps the active form's slot first
    stance = function() return OV.stanceAt() end,
    -- THE BASE FACE BUTTONS IN FIGHTS: a spell for bare X / Y / A (B stays the game's Back); no macro, the companion's secure header
    putCombatFace = function(pos, bookSlot)
        if inCombat() then ack("cface", false, "combat") return false, "combat" end
        if not FACE[pos] and pos ~= 7 then ack("cface", false, "not a face button") return false, "not a face button" end   -- m232: B
        local id, name, pet = bookSpell(bookSlot)
        if not name then ack("cface", false, "bad spell") return false, "bad spell" end
        faceStore()[pos] = { id = id, n = name, lo = (not pet) and OV.rkMark(id, name, faceStore()[pos]) or nil, pet = pet or nil }   -- m163   -- m143 / m144
        if pos == 7 then pcall(routerMacros); pcall(OV.hold.tick, true) end       -- m232: B's text on the header
        local ok, why = faceSetup()
        ack("cface", ok and true or false, not ok and (why or "refused") or nil)
        soon()
        return ok
    end,
    clearCombatFace = function(pos)
        if inCombat() then ack("uncface", false, "combat") return false, "combat" end
        if not FACE[pos] and pos ~= 7 then ack("uncface", false, "not a face button") return false, "not a face button" end   -- m232
        faceStore()[pos] = nil
        if pos == 7 then pcall(routerMacros); pcall(OV.hold.tick, true) end
        local ok, why = faceSetup()
        ack("uncface", ok and true or false, not ok and (why or "refused") or nil)
        soon()
        return ok
    end,
    faceSetup = function() return faceSetup() end,
    -- Home's B shrank the controller OUT of a fight: give A / X / Y back until the next start. Idempotent; refused in a fight.
    -- m25: the D-pad room bar (Home's Settings row, by our two spells-row columns): true = on, false = off (remembered per character);
    -- refused in a fight
    dpadBar = function(on) return dpadSet(on and true or false) end,
    -- m37: Start's next press opens the game's own Game Menu (the pause row's column 10); out of combat only
    menuArm = function()
        if inCombat() then return false, "combat" end
        R.menuAt = GetTime()
        routerBind("menu")
        pcall(emit, true); WC.push()
        if R.sbound == "menu" then return true end
        return false, R.aside and "aside" or "refused"
    end,
    startState = function() return startState() end,
    -- m161: the app's "Pause menu: over game windows": "game" = the game's own radial over a game window, nil / anything else = ours
    -- (the default); the router follows at once out of combat (its check), in a fight at its end
    startOver = function(v)
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local want = (v == "game") and "game" or nil
        if _G.WowCompanionSpellsDB.startOver == want then pcall(emit, true); WC.push() return true end
        _G.WowCompanionSpellsDB.startOver = want
        R.lastBind = 0
        if not inCombat() then pcall(routerBind, "startover") end
        pcall(emit, true); WC.push()
        return true
    end,
    -- m165: the app's word for B's pet follow (padtab 39, Book b68): `on` = its "B: pet recall" on for this character, `bfree` = Home
    -- with nothing of its own open (B's rest-layout pet follow too; m174: was smartPet, the attack half gone). In memory only (a /reload
    -- forgets it: the app says it again when the padmap disagrees). The router follows at once out of a fight (never between the fight's
    -- start and the lockdown: its keys are the fight's), else at the fight's end
    petRecall = function(on, bfree)
        local want = on == true
        local bf = want and bfree == true or false
        if OV.pf.told ~= want or (OV.pf.bfree == true) ~= bf then
            OV.pf.told, OV.pf.bfree = want, bf
            R.lastBind = 0
            if not fighting() then pcall(routerBind, "petrecall") end
        end
        pcall(emit, true); WC.push()
        return true
    end,
    -- m41 S1: the clean-up's plan (the "padclean" document) and the run (out of combat; the player's one yes per character)
    cleanupDoc = function(why) return CLEAN.doc(why or "ask") end,
    cleanupRun = function() return CLEAN.run() end,
    autoClean = function(why) return CLEAN.auto(why or "test") end,                  -- m45
    cleanupCount = function() return CLEAN.plan().n end,
    -- m42: the shared macros' own step: true while it can run (some left, no checked character holds one)
    sharedOk = function() CLEAN.plan() return CLEAN.shared().ok end,         -- this character checked now
    sharedRun = function() return CLEAN.sharedRun() end,
    dpadState = function() return dpadState() end,
    dpadMirror = function(on) return R.dpadMirror(on) end,              -- m178: Book b74's page-3 codes 9 / 10
    combatTop = function(on) return R.combatTop(on) end,                -- m179: Book b75's page-3 codes 11 / 12
    combatTopOn = function() return R.ctopOn() or R.singleOn() end,     -- m179: ActionBar nbar7's Wings read it; m199: single screen mode too
    combatCastTop = function(on) return R.combatCastTop(on) end,        -- m187: Book b77's page-3 codes 24 / 25
    combatCastTopOn = function() return R.ctcbOn() or R.singleOn() end, -- m187: ActionBar nbar13 reads it; m199: single screen mode too
    fightSw = function() return fightNow.now() end,                     -- m188: the router's own switch (ActionBar nbar14's B rule)
    combatCastSwing = function(on) return R.combatCastSwing(on) end,    -- m190: Book b78's page-3 codes 26 / 27
    combatCastSwingOn = function() return R.ctswOn() end,               -- m190: ActionBar nbar18 reads it
    editPreview = function(c) return R.editPreview(c) end,              -- m198: Book b85's page-3 codes 32-39
    preview = function() return R.preview() end,                        -- m198: ActionBar nbar23, Hub hub79, Trail prd25 read it
    PV_TTL = R.PV_TTL,
    single = function() return R.singleOn() end,                        -- m199: ActionBar nbar25 reads it
    singleSet = function(on) return R.singleSet(on) end,                -- m199: Book b86's fourth-page codes 0 / 1
    wingsSet = function(f, v) return R.wingsSet(f, v) end,              -- m210: Book b91's fourth-page codes 22-27, then the value
    wingsPlace = function() return R.wp end,                            -- m210: ActionBar nbar37 reads it (single screen mode only)
    menuFade = function(on) return R.menuFade(on) end,                  -- m215: Book b93's fourth-page code 28, then the value
    menuUp = function() return R.menuUp() end,                          -- m215: ActionBar nbar40 reads it (single screen mode only)
    cdNumbers = function(on) return R.cdNumbers(on) end,                -- m221: Book b98's fourth-page codes 35 / 36
    cdNumbersOn = function() return R.cdn.on == true end,               -- m221: the switch as held now
    appWings = function(on) return R.appWings(on) end,                  -- m224: Book b99's fourth-page code 33 and its value
    appWingsOn = function() return R.appWingsOn() end,                  -- m224: the app's top Wings held now (ActionBar nbar45 reads it)
    glyphSetTo = function(code) return R.glyphSetTo(code) end,           -- issue 699: the Button glyphs after Book b99's code 33 (10 + code)
    padPosTo = function(code) return R.padPosTo(code) end,               -- m250: the ABXY location after the same code (13 + code)
    SS_TTL = R.SS_TTL,
    zlClean = function() return zlClean() end,
    -- m45: the m23 class starter "suggestion" is gone (the user: remove it): nothing is ever suggested; empty means empty
    -- m22, Interact's contract: the keys the router can carry and their buttons (stable names, made at login, never destroyed)
    routerButtons = function()
        local out = {}
        for _, x in ipairs(routerAll()) do
            local key = R.keys[x.pos]
            if key then out[key] = x.b:GetName() end
        end
        return out
    end,
    routerReady = function() return R.hdr ~= nil and R.bbtn ~= nil and #routerAll() == 8 end,
    giveBack = function()
        if inCombat() or face.fight then return false, "combat" end
        local was = face.given
        face.given = true
        face.givenSet = true
        local ok, changed = pcall(faceUpdate, "giveback")
        if (ok and changed) or not was then pcall(emit, true); WC.push() end
        return true
    end,
    -- START ATTACK ON CAST, from Home's Settings room (Book.lua's "sa-on" / "sa-off" columns): idempotent; in a fight it waits for the end
    setAttack = function(on)
        local a = attackDB()
        a.on = on and true or false
        a.chosen = true
        local ok, why = attackApply()
        ack("attack", true, not ok and why or nil)
        emit(true); WC.push()
        return true
    end,
    attackOn = function() return attackOn() end,
    -- m27: COMBAT CONTROLS on / off (the Controller room's toggle, Book b17's "cc-on" / "cc-off" columns), per character, remembered;
    -- refused in a fight (the bindings change); idempotent
    combatOn = function() return combatOn() end,
    setCombat = function(on)
        local op = on and "cc-on" or "cc-off"
        if inCombat() then ack(op, false, "combat") return false, "combat" end
        local k = whoKey()
        if not k then ack(op, false, "no character") return false, "no character" end
        ccDB()[k] = (not on) and true or nil
        local ok = faceSetup()
        pcall(routerMacros)                                            -- m43: the buttons' fight spells follow the switch
        if OV.ms then pcall(OV.ms.arm) end                             -- m241: the melee / range swap is armed only with them on
        ack(op, true)
        emit(true); WC.push()
        return true
    end,
    charFull = function()
        local m = macroCounts()
        return m.char ~= nil and m.char.max ~= nil and m.char.n >= m.char.max
    end,
    -- THE COMBAT SPELL of a button (a book slot): m43, the overlay (fightBy, the router's "wc-ft-<slot>"); nothing of the player's changes
    putCombat = function(page, set, pos, bookSlot)
        local s, why = target(page, set, pos)
        if not s then ack("combat", false, why) return false, why end
        local cid, cname, cpet = bookSpell(bookSlot)                     -- m163: `cpet` a pet spell (cast by its name)
        if not cname then ack("combat", false, "bad spell", s) return false, "bad spell" end
        -- m43 THE OVERLAY: stored for this character, run by the router in fights; the button itself is not touched
        -- m132: over a WoW Defaults binding too (in fights its chord goes to the router: OV.fbPlan); out of combat the binding stays
        -- m44: the D-pad's four slots take fight spells too (in fights they cast; out of combat the D-pad stays DS Forever's)
        if not whoKey() then ack("combat", false, "no character", s) return false, "no character" end
        local r = spellRef(cname) or {}
        OV.ftdb()[s] = { id = cid, n = cname, i = (cpet and OV.petIcon(cid)) or r.i or 0, page = page, set = set, pos = pos,   -- m163a
                         lo = (not cpet) and OV.rkMark(cid, cname, OV.ftdb()[s]) or nil, pet = cpet or nil }   -- m143 / m144
        pcall(routerMacros)
        pcall(routerBind, "fight layer")                                -- m132: a binding under it routes to the router in fights
        ack("combat", true, nil, s)
        soon()
        return true
    end,
    -- m132 THE FIGHT LAYER'S WHOLE-BUTTON THINGS (the user, 2026-11-11: "Build a fight-only layer"): a command / binding / item / mount
    -- for this button IN FIGHTS ONLY (kind, then the command's / binding's key or the item's / mount's id). The button's own (WoW
    -- Defaults) assignment is not touched; a fight spell there gives way (one fight-layer entry per button: the newer wins). Out of combat
    -- only; nothing of the player's changes (the router's header texts / chords, as every fight spell)
    -- m141 (the user, 2026-11-12, on 1429: "In combat still does not show all 5 tabs", then the pick "All 5 on every button"): the base
    -- X / Y / A (set 1's 5 / 6 / 8: their fight store, faceBy - the router's face buttons run it as their fight action) and a FORM's own
    -- set (`form` = its spell id: formFightBy, the router's "wc-ff-<form>-<pos>") take a command / item / mount on their fight layer
    -- too; their WoW Defaults (Interact / Inspect / Jump, the form bar's slots) stay. A binding has no chord there (the game keeps the
    -- face keys; a form has no keys of its own): refused, "fixed" / "form"
    putFight = function(page, set, pos, kind, v, form)
        local faceAt = form == nil and set == 1 and (FACE[pos] == true or pos == 7)       -- m232: the bare B's binding too
        local s, why
        if form ~= nil or faceAt then
            if inCombat() then ack("fight", false, "combat") return false, "combat" end
            if form ~= nil and not OV.formOf(form) then ack("fight", false, "no form") return false, "no form" end
            -- m204: a form's place on any set (OV.ffKey: B only off the bare set); a base face: 5 / 6 / 8
            if form ~= nil and not OV.ffKey(set, pos) then ack("fight", false, "reserved") return false, "reserved" end
            if type(pos) ~= "number" or pos < 1 or pos > 8 then ack("fight", false, "reserved") return false, "reserved" end
            if kind == "bind" then
                why = form ~= nil and "form" or "fixed"
                ack("fight", false, why) return false, why
            end
        else
            s, why = target(page, set, pos)
            if not s then ack("fight", false, why) return false, why end
        end
        if not whoKey() then ack("fight", false, "no character", s) return false, "no character" end
        local e
        if kind == "command" then
            local c = OV.byKey(v)
            if not c then ack("fight", false, "unknown command", s) return false, "unknown command" end
            e = { t = "command", key = c.key, n = commandName(c), i = c.icon }
        elseif kind == "bind" then
            local b = bindByKey(v)
            if not b then ack("fight", false, "unknown", s) return false, "unknown" end
            local ok, bwhy = bindAllowed(set, pos)
            if not ok then ack("fight", false, bwhy, s) return false, bwhy end
            if not bindChord(set, pos) then ack("fight", false, "no key", s) return false, "no key" end
            e = { t = "bind", key = b.key, n = bindName(b), i = b.icon }
        elseif kind == "item" then
            local name = type(v) == "number" and TS(function() return C_Item.GetItemNameByID(v) end)
            if not name then ack("fight", false, "bad item", s) return false, "bad item" end
            e = { t = "item", id = v, n = name, i = TN(function() return C_Item.GetItemIconByID(v) end) }
        elseif kind == "mount" then
            local okm, name, spellID, icon = false, nil, nil, nil
            if type(v) == "number" then okm, name, spellID, icon = CALL(function() return C_MountJournal.GetMountInfoByID(v) end) end
            local sp = okm and WC.isPlain(spellID) and type(spellID) == "number" and TS(function() return C_Spell.GetSpellName(spellID) end)
            if not (okm and WC.isPlain(name) and type(name) == "string" and sp) then ack("fight", false, "bad mount", s) return false, "bad mount" end
            e = { t = "mount", id = v, n = name, sp = sp, i = WC.isPlain(icon) and type(icon) == "number" and icon or nil }
        elseif kind == "macro" then                                     -- m163: a player's macro, by name (its text read live)
            local mwhy
            e, mwhy = OV.macEntry(v)
            if not e then ack("fight", false, mwhy, s) return false, mwhy end
        else
            ack("fight", false, "unknown", s) return false, "unknown"
        end
        if form ~= nil then                                             -- m141: the form's own set (m204: any set, OV.ffKey)
            local t = OV.ffdb()
            if type(t[form]) ~= "table" then t[form] = {} end
            t[form][OV.ffKey(set, pos)] = e
            pcall(routerMacros)
            ack("fight", true)
            soon()
            return true
        elseif faceAt then                                              -- m141: the base X / Y / A's fight action
            faceStore()[pos] = e
            if pos == 7 then pcall(routerMacros); pcall(OV.hold.tick, true) end   -- m232: B's text on the header
            local ok, fwhy = faceSetup()
            ack("fight", ok and true or false, not ok and (fwhy or "refused") or nil)
            soon()
            return ok and true or false
        end
        e.page, e.set, e.pos = page, set, pos
        OV.ftdb()[s] = e
        pcall(routerMacros); pcall(routerBind, "fight layer")
        ack("fight", true, nil, s)
        soon()
        return true
    end,
    -- the OTHERWISE spell of a combat button (the out-of-combat view's Change): its macro changed in place
    putOtherwise = function(page, set, pos, bookSlot)
        local s, why = target(page, set, pos)
        if not s then ack("otherwise", false, why) return false, why end
        -- m43: a button with an overlay fight spell: its Otherwise IS the player's own button (a plain toolbar edit; the fight spell stays)
        if OV.ftAt(s) and readSlot(s).kind ~= "combat" then
            local bslot = type(bookSlot) == "number" and bookSlot
            local _, oname = bookSpell(bookSlot)
            if not (bslot and oname) then ack("otherwise", false, "bad spell", s) return false, "bad spell" end
            local was = readSlot(s)
            CALL(function() return ClearCursor() end)
            OV.pick(bslot)                                              -- m163: a pet slot from the pet's book
            CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
            CALL(function() return ClearCursor() end)
            local ok = readSlot(s).kind == "spell"
            if ok then OV.off(s); attackAfter(s, was) end                 -- a command there gives way, as a spell put does
            ack("otherwise", ok, not ok and "refused" or nil, s)
            soon()
            return ok
        end
        local now = readSlot(s)
        if now.kind ~= "combat" then ack("otherwise", false, "not a combat button", s) return false, "not a combat button" end
        ack("otherwise", false, "paused", s) return false, "paused"   -- m40 / m247: an old "DS Combat" macro is never edited: the clean-up's
    end,
    -- take the combat spell away: the otherwise spell goes back on the button (or it is empty), the companion's macro is deleted when no
    -- other slot uses it (the room asks first, naming it)
    clearCombat = function(page, set, pos)
        local s, why = target(page, set, pos)
        if not s then ack("uncombat", false, why) return false, why end
        if OV.ftAt(s) then                                              -- m43: the overlay's fight spell comes off; the button stays
            OV.ftdb()[s] = nil
            pcall(routerMacros)
            pcall(routerBind, "fight layer")                            -- m132: a fight-layer binding's chord / a binding's router route
            ack("uncombat", true, nil, s)
            soon()
            return true
        end
        local now = readSlot(s)
        if now.kind ~= "combat" then ack("uncombat", false, "not a combat button", s) return false, "not a combat button" end
        local oitem = now.o and now.o.item and now.o.id or nil                                  -- m32: the item it kept
        local oslot = not oitem and now.o and now.o.id and type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(now.o.id)
        CALL(function() return ClearCursor() end)
        if oitem then
            CALL(function() if type(PickupItem) == "function" then return PickupItem(oitem) end return C_Item.PickupItem(oitem) end)
            CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
        elseif oslot then
            OV.pick(oslot)                                              -- m163
            CALL(function() return (WC.slotPlace or PlaceAction)(s) end)
        else
            CALL(function() return (WC.slotPickup or PickupAction)(s) end)
        end
        CALL(function() return ClearCursor() end)
        local after = readSlot(s)
        local ok = (oitem and after.kind == "item" and after.id == oitem) or (oslot and after.kind == "spell")
                   or (not oitem and not oslot and after.kind == "none")
        if ok then dropIfUnused(now.id, s) end                                -- m247: nothing is converted again
        ack("uncombat", ok and true or false, not ok and "refused" or nil, s)
        soon()
        return ok
    end,
}

-- m248 THE STALE ATTACK SWITCH LETS GO (a player's report on 1.0.59, a warrior: "My bar got stuck in combat mode and I could not loot. it
-- got unstuck after finishing another fight."; the user's pick 2026-12-17 "719 bar stuck in combat"). The switch's out-of-combat inputs
-- (THE TRIGGER, faceWant: face.aa from PLAYER_ENTER_COMBAT, face.ar from START_AUTOREPEAT_SPELL) were cleared ONLY by their own end
-- events (PLAYER_LEAVE_COMBAT / STOP_AUTOREPEAT_SPELL) or a loading screen; when the game never said the attack had stopped, "wc-pre"
-- stayed on out of combat, X stayed the In combat spell instead of the game's Interact (no corpse could be looted), a quick B cast B's
-- In combat binding, and only the NEXT fight's end let go. Now, OUT OF COMBAT ONLY (the attributes routerInputs sets cannot change in
-- the lockdown), at PLAYER_REGEN_ENABLED (+0.5 s), PLAYER_TARGET_CHANGED, LOOT_READY and once a second while face.aa or face.ar is on
-- (R.aaKick: no ticker otherwise; it stops in a fight and starts again at the fight's end):
--   face.aa goes when the game says Auto Attack (6603) is not current (C_Spell.IsCurrentSpell, else the old IsCurrentSpell);
--   face.ar goes when the game says none of the auto-repeat spells the character knows is running (Auto Shot, Shoot, Throw);
--   BOTH go when there has been no living target the player can attack for R.AA_GONE seconds (the review: a real auto-attack left
--   toggled on after the fight keeps Auto Attack current, so the game's word alone does not cover it).
-- Then faceUpdate + the padmap, as PLAYER_LEAVE_COMBAT does, so "wc-pre" drops and Home's bar comes back. A GENUINE PULL stays as
-- designed: an auto-attack (or Auto Shot) the game says is running, on a living enemy target, keeps the switch on until the fight.
-- An answer the game cannot give (no such function, no such spell known) clears nothing. READ ONLY: no CVar, binding or macro is written
-- (PV stays "m247" in this branch: the tools tests pin it; the test build's merge moves PV and the pins together)
R.AA_GONE = 2
-- Auto Shot, Shoot (wand), Shoot (one ranged spell), Throw, and the per-weapon Shoot Bow / Shoot Gun / Shoot Crossbow a classic
-- warrior or rogue knows instead of 3018 (the review: one known-but-idle Throw would otherwise say "not running" while a Shoot Bow ran)
R.AR_IDS = { 75, 5019, 3018, 2764, 2480, 7918, 7919 }
-- Auto Attack current? true / false, or nil when the game cannot say
R.aaCur = function()
    local v = TB(function() return C_Spell.IsCurrentSpell(6603) end)
    if v == nil then v = TB(function() return IsCurrentSpell(6603) end) end
    return v
end
-- an auto-repeat spell running? true / false, or nil when no known auto-repeat spell could be asked about
R.arCur = function()
    local asked = false
    for _, id in ipairs(R.AR_IDS) do
        local known = TB(function() return IsPlayerSpell(id) end)
        if known == nil then known = TB(function() return IsSpellKnown(id) end) end
        if known then
            local v = TB(function() return C_Spell.IsAutoRepeatSpell(id) end)
            if v == nil then
                local n = TS(function() return GetSpellInfo(id) end)
                v = n and TB(function() return IsAutoRepeatSpell(n) end)
            end
            if v == true then return true end
            if v == false then asked = true end
        end
    end
    if asked then return false end
    return nil
end
-- a living target the player can attack: true / false, or nil when the game cannot say (then it does not count as gone)
R.aaFoe = function()
    local ex = TB(function() return UnitExists("target") end)
    if ex == false then return false end
    if ex == nil then return nil end
    if TB(function() return UnitIsDeadOrGhost("target") end) == true then return false end
    return TB(function() return UnitCanAttack("player", "target") end)
end
-- m249 AN ATTACK THAT NEVER BECOMES A FIGHT LETS GO AFTER ABOUT 4 S (a player's report on 1.0.61, a warrior: "action bar still happens
-- to stay stuck in combat mode for a while after a combat ends"; the user's ruling 2026-12-19 "Let go after ~4 s"). m248 kept a GENUINE
-- PULL on with no time limit: an auto-attack the game says is running, on a living enemy target. The player's log showed that "pull"
-- was the game's own Interact (X) on the next enemy right after a fight, an enemy out of reach that never fought back: the bar stayed in
-- its In combat set for 10-15 s, X stayed the fight spell, and pressing X on it again (m21's re-arm after B's give-back) trapped it
-- again. Now, OUT OF COMBAT ONLY, the SWITCH lets go - face.aa / face.ar cleared, "wc-pre" dropped and the padmap sent, exactly as the
-- stale path above; the attack itself is NOT stopped (no /stopattack: the game keeps swinging if it can) - when:
--   R.AA_NOFIGHT seconds have passed since the switch came on out of combat (an attack's / auto-repeat's start out of combat, a
--   fight's end with the attack still on, or m21's re-arm of A / X / Y out of combat, R.aaArm) and the game has not entered combat
--   (no PLAYER_REGEN_DISABLED, no lockdown) - "attack-nofight";
--   or the target has been out of melee range for R.AA_FAR seconds (the melee attack only; the game's own range answer, WC.spellRange's
--   close-distance check for Auto Attack; no answer = not counted) - "attack-far".
-- A real pull turns into a fight inside the window (the first swing or the enemy's lands): PLAYER_REGEN_DISABLED switches it on again
-- as always, and nothing is checked in the fight. Each let-go says itself (a faceswap, the WCPAD line "fight buttons ours: off
-- (attack-nofight)"), also when the switch had been given back and re-armed (face.swapped did not move then, so faceUpdate said nothing)
R.AA_NOFIGHT = 4
R.AA_FAR = 2
-- the switch came on out of combat now (the clock of the rule above starts again)
R.aaArm = function(why)
    if inCombat() or not (face.aa or face.ar) then return end
    R.aaOn = GetTime(); R.aaFar = nil; R.aaOnWhy = why
    pcall(R.aaKick, 1, "tick")
end
-- the target in melee range? true / false, or nil when the game cannot say (Auto Attack has no range of its own: ActionBar's
-- WC.spellRange answers it with the game's close-distance check)
R.aaNear = function()
    local v
    if type(WC.spellRange) == "function" then v = S(function() return WC.spellRange(6603, "target") end) end
    if v == nil then v = S(function() return C_Spell.IsSpellInRange(6603, "target") end) end
    if v == true or v == 1 then return true end
    if v == false or v == 0 then return false end
    return nil
end
R.aaCheck = function(why)
    if not (face.aa or face.ar) or inCombat() then R.aaGone = nil; R.aaOn = nil; R.aaFar = nil; return false end
    local now = GetTime()
    R.aaOn = R.aaOn or now                                              -- m249: a fight's end with the switch still on starts the clock
    -- m249 (the review): a cast or channel of the player's is a pull on its way (a caster's opener with "Start the attack when a spell is
    -- cast": Frostbolt from range starts the attack at once, the fight only when the bolt lands, 3-4 s later) - while one runs both clocks
    -- wait (the 4 s counts from the last look that saw it, the range clock starts after it), so a real pull's switch never drops mid-cast
    local casting = T(function() return (UnitCastingInfo("player")) end) ~= nil or T(function() return (UnitChannelInfo("player")) end) ~= nil
    if casting then R.aaOn = now end
    local foe = R.aaFoe()
    if foe == false then R.aaGone = R.aaGone or now else R.aaGone = nil end
    local stale = R.aaGone ~= nil and now - R.aaGone >= R.AA_GONE
    -- m249: the melee attack's target out of reach (a living enemy the game can judge)
    if face.aa and foe == true and not casting and R.aaNear() == false then R.aaFar = R.aaFar or now else R.aaFar = nil end
    local far = R.aaFar ~= nil and now - R.aaFar >= R.AA_FAR
    local nofight = now - R.aaOn >= R.AA_NOFIGHT
    local aa, ar = face.aa, face.ar
    local gaa, gar = aa and R.aaCur() == false, ar and R.arCur() == false   -- the game's own word first (m248's names)
    if aa and (stale or gaa or nofight or far) then aa = false end
    if ar and (stale or gar or nofight) then ar = false end
    if aa == face.aa and ar == face.ar then return false end
    local game = stale or gaa or gar
    local why2 = stale and " no-foe" or (gaa or gar) and " game" or nofight and " no-fight" or " far"
    local trig = game and ((face.aa and not aa) and "attack-stale" or "repeat-stale") or (nofight and "attack-nofight" or "attack-far")
    local was = face.swapped
    face.aa, face.ar = aa, ar
    if not (aa or ar) then R.aaGone = nil; R.aaOn = nil; R.aaFar = nil end
    R.aaCleared = (R.aaCleared or 0) + 1; R.aaWhy = (why or "?") .. why2
    if not (face.aa or face.ar or face.fight) then face.given = false; face.givenSet = true end   -- all over: nothing stays given back
    local ok, changed = pcall(faceUpdate, trig)
    -- m249: the let-go is said and sent even when faceUpdate saw no change (the switch given back and re-armed: face.swapped stayed off)
    if ok and not changed and not was then swapSay(face.swapped, trig) end
    pcall(emit, true); WC.push()
    soon()
    return true
end
-- one pending check at a time (the earliest asked wins); the check asks for the next one a second later while the switch is still on
R.aaKick = function(d, why)
    if not (face.aa or face.ar) then return end
    local at = GetTime() + d
    if R.aaAt and R.aaAt <= at then return end
    R.aaAt = at
    C_Timer.After(d, function()
        if R.aaAt ~= at then return end
        R.aaAt = nil
        pcall(R.aaCheck, why)
        if (face.aa or face.ar) and not inCombat() then R.aaKick(1, "tick") end
    end)
end
R.aaF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_REGEN_ENABLED", "PLAYER_TARGET_CHANGED", "LOOT_READY" }) do pcall(function() R.aaF:RegisterEvent(e) end) end
R.aaF:SetScript("OnEvent", function(_, e)
    if not (face.aa or face.ar) then return end
    pcall(R.aaKick, e == "PLAYER_REGEN_ENABLED" and 0.5 or 0.2, e == "PLAYER_REGEN_ENABLED" and "fight-end" or e == "LOOT_READY" and "loot" or "target")
end)

-- ---------------------------------------------------------------- events

local f = CreateFrame("Frame")
-- m218 (issue 657) THE PADMAP AT A FIGHT'S EDGE, ONCE AND A FRAME LATER: the edge collected the whole padmap up to three times IN its frame
-- (faceUpdate's emit(true), the fight end's attack emit, m25's emit(false)), each walking the mount journal and the bags, and soon()
-- collected it again 0.3 s later. Now the edge asks for ONE document (R.edgeEmit: forced when any of them was), collected the next frame;
-- everything secure (routerState / routerMacros / routerBind / faceUpdate / faceSetup / attackApply: bindings and attributes, which the
-- lockdown forbids from the frame after PLAYER_REGEN_DISABLED on) stays in the edge frame, in the same order as before
R.edgeEmit = function(force)
    if force then R.edgeForce = true end
    if R.edgeQueued then return end
    R.edgeQueued = true
    C_Timer.After(0, function()
        R.edgeQueued = false
        local fo = R.edgeForce == true
        R.edgeForce = nil
        R.edgeEmits = (R.edgeEmits or 0) + 1
        local okE, sent = pcall(emit, fo)
        if okE and sent then WC.push() end
    end)
end
f:SetScript("OnEvent", function(_, e, a1, a2)
    local trig = nil
    if e == "ACTIONBAR_SLOT_CHANGED" or e == "UPDATE_MACROS" or e == "PLAYER_ENTERING_WORLD" then R.mtClean = false end   -- m218
    if e == "PLAYER_REGEN_DISABLED" then
        -- FIRST: the lockdown begins right after. The router binds again (rooms let go now; a game window keeps it aside)
        fightNow.on = true                                                -- m48: before anything below emits
        R.pv = nil                                                        -- m198: Edit Home's preview gone at once (the fight's own padmap says pv 0)
        face.fight = true; face.given = false; face.givenSet = true; trig = "fight"
        R.aaOn = nil; R.aaFar = nil                                       -- m249: the attack became a fight (the clock starts again after it)
        pcall(routerState, "fight")
        pcall(routerMacros, true)                                         -- m26: the slots' macro texts as the fight starts (m218: the kept walk)
        pcall(routerBind, "fight", true)
    elseif e == "PLAYER_REGEN_ENABLED" then
        fightNow.on = false
        face.fight = false; trig = "fight-end"
        pcall(routerState, "idle")
        pcall(routerBind, "fight-end")
    elseif e == "PLAYER_ENTER_COMBAT" then if not face.aa then face.given = false; face.givenSet = true end; face.aa = true; trig = "attack"; R.aaGone = nil; pcall(R.aaArm, "attack")   -- a NEW start (m248: checked out of combat; m249: its 4 s clock)
    elseif e == "PLAYER_LEAVE_COMBAT" then face.aa = false; trig = "attack-end"
    elseif e == "START_AUTOREPEAT_SPELL" then if not face.ar then face.given = false; face.givenSet = true end; face.ar = true; trig = "repeat"; R.aaGone = nil; pcall(R.aaArm, "repeat")
    elseif e == "STOP_AUTOREPEAT_SPELL" then face.ar = false; trig = "repeat-end"
    end
    if trig and not (face.aa or face.ar or face.fight) then face.given = false; face.givenSet = true end   -- all over: nothing stays given back
    if trig then
        local edge = e == "PLAYER_REGEN_DISABLED" or e == "PLAYER_REGEN_ENABLED"
        local ok, changed = pcall(faceUpdate, trig)
        -- the padmap at once (`armed` for Home's bar); m218: at a fight's edge the frame after (R.edgeEmit), with the rest below
        if ok and changed then if edge then R.edgeEmit(true) else pcall(emit, true); WC.push() end end
        if e == "PLAYER_REGEN_ENABLED" and face.pending then pcall(faceSetup) end
        if e == "PLAYER_REGEN_ENABLED" and attackDB().pending then OV.gateLater("attack", function() pcall(attackApply); R.edgeEmit(true) end) end
        -- m25: the padmap at a fight's start / end (Cast's page hides in fights); sent only if not yet. m48: ALWAYS (not only while the
        -- room bar is wanted): its `combat` is what Home's D-pad picture follows. m218: one document for the edge, the next frame
        if edge then R.edgeEmit(false) end
        if e == "PLAYER_REGEN_ENABLED" then OV.gateLater("zl", zlClean) end             -- m25: a login in a fight does it after
        if e == "PLAYER_REGEN_ENABLED" and CLEAN.autoPending() then OV.gateLater("clean", function() pcall(CLEAN.auto, "fight end") end) end   -- m45: deferred by a fight
        if e == "PLAYER_REGEN_ENABLED" then
            -- m218: the kept mount / item lists wait a second after the fight (the edge's padmap reads them as kept), then a padmap
            -- with them built again if they changed meanwhile
            -- with them built again if they changed meanwhile: R.fs's soon(), 0.75 s + 0.3 s after this
            OV.fbHold = OV.fbNow() + 1.0                                  -- m219: the one list cache (OV.fbList)
        end
        if edge then pcall(routerMacrosSoon); return end                  -- m218: no soon() at an edge (R.edgeEmit is its padmap)
    elseif e == "SPELLS_CHANGED" and not trig then
    elseif e == "SPELL_UPDATE_COOLDOWN" then
        pcall(faceCooldowns)
        return                                                          -- (no padmap work: the map does not change with a cooldown)
    elseif e == "PLAYER_ENTERING_WORLD" then
        face.aa, face.ar = false, false
        fightNow.on = inCombat()                                          -- m48: a reload inside a fight starts in it
        -- a crash / reload mid-fight left keys of ours: put back out of combat; in a fight they stay ours until it ends
        if inCombat() then
            -- a reload IN a fight: overrides do not survive a reload and cannot be set under the lockdown: nothing bound (A / X / Y the
            -- game's own) until the fight ends, then the router binds
            face.fight = true
            face.swapped = true
            fightNow.sw = true                                                -- m49
            face.pending = true
            pcall(CLEAN.auto, "login")                                        -- m45: in a fight it only marks itself for the fight's end
        else
            face.fight, face.swapped = false, false
            fightNow.sw = false                                               -- m49
            pcall(faceRestore, "login")
            pcall(attackAdopt)                                                -- m36: once per character
            pcall(faceSetup)
            OV.gateLater("zl", zlClean)                                       -- m25: once per character (ZL+ZR DS Bar commands)
            pcall(C_Timer.After, 3, function() if not inCombat() then OV.gateLater("zl3", function() local ok, did = pcall(zlClean); if ok and did then pcall(emit, true); WC.push() end end) end end)
            -- m16: does the game take key changes now? (a login or a reload only, not every loading screen)
            if a1 or a2 then
                -- m40: the m16 login probe is retired (it changed a key binding for a moment: SetBinding)
            -- m45: no clean-up list any more (no button): our own old macros go by themselves, a few seconds after the login
            pcall(C_Timer.After, 6, function() OV.gateLater("clean", function() pcall(CLEAN.auto, "login") end) end)
            pcall(C_Timer.After, 8, function() if WC.svKeep then OV.gateLater("fix181", WC.svKeep.fix181); pcall(WC.svKeep.send, true) end end)   -- m51
                -- m18: the read-only key probe, once per PadMap version
                pcall(C_Timer.After, 7, function() if not inCombat() then pcall(keyProbe) end end)
            end
        end
    end
    pcall(routerMacrosSoon)                                               -- m26: a bar / macro changed (out of combat)
    soon()
end)
-- m244 THE HELLO (Safety dr1): what routerBind held for it is bound now, as at a login (faceSetup ends with the router's bind); in a
-- fight it waits for the fight's end (face.pending, PLAYER_REGEN_ENABLED above), as a login in a fight always did
pcall(WC.onDriven or pcall, function()
    if not R.helloWait then return end
    R.helloWait = nil
    if inCombat() then face.pending = true; return end
    pcall(faceSetup)
    local ok, sent = pcall(emit, true)
    if ok and sent then WC.push() end
end)
local WANT = { "PLAYER_ENTERING_WORLD", "ACTIONBAR_SLOT_CHANGED", "UPDATE_MACROS", "ACTIONBAR_PAGE_CHANGED", "SPELLS_CHANGED",
               "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "PLAYER_ENTER_COMBAT", "PLAYER_LEAVE_COMBAT",
               "START_AUTOREPEAT_SPELL", "STOP_AUTOREPEAT_SPELL", "SPELL_UPDATE_COOLDOWN" }
-- m53 (p-druid-lt-lb): a form / stance changes which bars the anchors carry (the stance bar is parented when it first shows): every
-- routed button is wired again, out of combat (frame refs are attributes), a moment after the change; a fight's change waits for its end
-- (no new main-chunk locals: Lua's 200; all on R)
function R.rewireAll()
    R.rewireQueued = false
    if inCombat() then R.rewireFight = true; return end              -- m187: said so; PLAYER_REGEN_ENABLED (below) wires it then
    R.rewireFight = nil
    for pos, b in pairs(face.buttons) do if R.wrapped[pos] then pcall(routerWire, b, pos, R.keys[pos]) end end
    for i = 1, 4 do if R.dbtn[i] then pcall(routerWire, R.dbtn[i], i, R.keys[i]) end end
    if R.bbtn then pcall(routerWire, R.bbtn, 7, R.keys[7]) end
    -- m188: a controller change also re-reads Party mode's pad's trigger numbers (PM.link: its own copy of them; out of combat)
    if R.padRelink then R.padRelink = nil; if OV.pm and OV.pm.link then pcall(OV.pm.link) end end
end
-- m188 THE CONTROLLER CHANGED (the tester's LT / RT + face report; the user's pick 2026-11-23 "Re-wire the trigger reading when a
-- controller connects or changes"): the router reads LT / RT from the controller's state by the button numbers routerWire saved
-- (C_GamePad.ButtonBindingToIndex), and nothing read them again when a controller came or went - streaming, the PC's pad can appear
-- after WoW has loaded, or another pad can become the active one. Now the game's GAME_PAD_CONNECTED / GAME_PAD_DISCONNECTED /
-- GAME_PAD_CONFIGS_CHANGED wire every routed button again (and Party mode's pad), and GAME_PAD_ACTIVE_CHANGED (it comes with every
-- mouse <-> pad switch) does so only when the numbers differ from the ones wired (R.trWired). Out of combat; in a fight it waits for
-- PLAYER_REGEN_ENABLED (attributes cannot change in the lockdown). READ ONLY: no CVar, binding or macro is written
-- (Blizzard_APIDocumentationGenerated/GamePadDocumentation.lua's events)
R.PAD_EV = { GAME_PAD_CONNECTED = true, GAME_PAD_DISCONNECTED = true, GAME_PAD_ACTIVE_CHANGED = true, GAME_PAD_CONFIGS_CHANGED = true }
R.padEvent = function(e)
    -- m188 review: nothing wired yet (R.trWired nil: the first wiring reads the numbers of the moment) is no reason either - every
    -- mouse <-> pad switch would otherwise run the whole re-wire and Party mode's link for nothing
    if e == "GAME_PAD_ACTIVE_CHANGED" and (R.trWired == nil or R.trWired == R.trNow()) then return false end
    R.padWhy = e
    R.padRelink = true
    if inCombat() then R.rewireFight = true; return true end
    if not R.rewireQueued then R.rewireQueued = true; C_Timer.After(0.3, R.rewireAll) end
    return true
end
-- m187 THE ROUTER FOLLOWS THE GAME'S BAR SETTINGS (the tester's report, 2026-11-23, and the read-only investigation): the game's Gamepad
-- settings Stance Bar / Possess Bar (GamepadStanceBarOverride / GamepadPossessBarOverride: Page 1 Left / Right / Bottom = the LT, RT,
-- LT + RT layers) move the form's / the possess bar to its new layer AT ONCE (gamepadoverridebarmixin.lua OnOverrideCVarChanged, on
-- the game's own GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED / GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED); the router kept the layout it wired at the
-- last form change / fight end / loading screen, so LT / RT + a face button could click a button other than the one the screen shows.
-- Now those two events, and CVAR_UPDATE for the two settings and Compact (GamepadUseCompactActionBar), wire every routed button again
-- the same way (out of combat; a change in a fight waits for PLAYER_REGEN_ENABLED). READ ONLY: no CVar, binding or macro is written
R.LAYOUT_CV = { gamepadstancebaroverride = true, gamepadpossessbaroverride = true, gamepadusecompactactionbar = true }
R.layoutCv = function(name) return type(name) == "string" and R.LAYOUT_CV[name:lower()] == true end
R.fs = CreateFrame("Frame")
for _, e in ipairs({ "UPDATE_SHAPESHIFT_FORM", "UPDATE_SHAPESHIFT_FORMS", "PLAYER_REGEN_ENABLED", "UPDATE_BONUS_ACTIONBAR",
                     "PLAYER_ENTERING_WORLD", "GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED", "GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED",
                     "CVAR_UPDATE", "GAME_PAD_CONNECTED", "GAME_PAD_DISCONNECTED", "GAME_PAD_ACTIVE_CHANGED",
                     "GAME_PAD_CONFIGS_CHANGED" }) do pcall(function() R.fs:RegisterEvent(e) end) end
R.fs:SetScript("OnEvent", function(_, e, a1)
    if R.PAD_EV[e] then pcall(R.padEvent, e); return end              -- m188: the controller came / went / changed (above)
    if e == "UPDATE_SHAPESHIFT_FORM" or e == "UPDATE_BONUS_ACTIONBAR" then pcall(OV.cdStale) end     -- m250: the counts follow the form's spells
    -- m187: of CVAR_UPDATE only the bar settings (every other setting goes by); the game's two bar events and those: said in R.layoutWhy
    if e == "CVAR_UPDATE" and not R.layoutCv(TS(function() return a1 end)) then return end
    if e == "CVAR_UPDATE" or e == "GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED" or e == "GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED" then
        R.layoutWhy = e
        if inCombat() then R.rewireFight = true end
    end
    C_Timer.After(0.2, function()                                       -- m57: the form now's own bar (the game names it a moment later)
        pcall(OV.formLearn)
        -- m142 review: the Controller room open follows the new stance (its auto form, OV.fe) before the next input
        local ptc = WC.padTabCtl
        if type(ptc) == "table" and type(ptc.isOn) == "function" and type(ptc.sync) == "function" and ptc.isOn() then pcall(ptc.sync) end
    end)
    -- m55: the document's active form (Home's bars show its set). m218: at a fight's end the edge's own padmap (R.edgeEmit) has it; this
    -- one goes once the kept mount / item lists may be built again (OV.fbHold), not while the app's band still moves
    if e == "PLAYER_REGEN_ENABLED" then C_Timer.After(0.75, function() pcall(soon) end) else pcall(soon) end
    if routerMacrosSoon then pcall(routerMacrosSoon) end                -- m55: a learned form renumbers the forms (out of combat)
    if R.rewireQueued then return end
    R.rewireQueued = true
    C_Timer.After(0.3, R.rewireAll)
end)
-- m59 FISHING ON X: the main hand's item read out of combat (a Weapon, subclass Fishing Pole: classID 2 / subclassID 20) and the player's
-- Fishing spell (any rank they know); X's router button carries its name ("wc-fish", an attribute: in memory, nothing saved, no binding,
-- no macro, no bar write). An equipment change in a fight waits for its end (attributes cannot change in the lockdown)
OV.FISH_IDS = { 131474, 110410, 158743, 88868, 51294, 33095, 18248, 7732, 7731, 7620 }
function OV.fishNow()
    local id = T(function() return GetInventoryItemID("player", 16) end)
    if not id then return nil end
    local fn = (C_Item and C_Item.GetItemInfoInstant) or _G.GetItemInfoInstant
    if not fn then return nil end
    local ok, _, _, _, _, _, cls, sub = pcall(fn, id)
    if not ok or cls ~= 2 or sub ~= 20 then return nil end
    for _, sid in ipairs(OV.FISH_IDS) do
        local known = T(function() return (IsPlayerSpell and IsPlayerSpell(sid)) or (IsSpellKnown and IsSpellKnown(sid)) end)
        if known then
            local n = T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(sid)) or (GetSpellInfo(sid)) end)
            local i = T(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(sid)) or GetSpellTexture(sid) end)
            if type(n) == "string" and n ~= "" then return { id = sid, n = n, i = type(i) == "number" and i or 0 } end
        end
    end
    return nil                                                          -- a pole, but no Fishing known: X as it is
end
function OV.fishApply()
    if inCombat() then OV.fishPending = true; return end
    OV.fishPending = nil
    local f = OV.fishNow()
    local was = OV.fish and OV.fish.n
    OV.fish = f
    local b = face.buttons[5]
    if b then pcall(b.SetAttribute, b, "wc-fish", f and f.n or nil) end
    if (f and f.n) ~= was then
        pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, fish = f and f.n or "off" })) end)
        pcall(emit, true); WC.push()
    end
end
OV.fishF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_EQUIPMENT_CHANGED", "PLAYER_REGEN_ENABLED", "PLAYER_ENTERING_WORLD", "SPELLS_CHANGED" }) do
    pcall(function() OV.fishF:RegisterEvent(e) end)
end
OV.fishF:SetScript("OnEvent", function(_, e)
    if e == "PLAYER_REGEN_ENABLED" and not OV.fishPending then return end
    C_Timer.After(0.2, function() pcall(OV.fishApply) end)
end)
-- m240 THE MELEE / RANGE SWAP (C:/dsf-work/support/MELEE_SET_PLAN.md; the user 2026-12-13: "Wow controller forever addon managed to
-- figure out melee vs ranged keybinds", the picks "Plan our own version", "Allow it", "Hunters first", then "I want you to really think
-- about how to integrate this for all classes and build it into our settings and controller menus in an intuitive way").
-- ControllerForever's idea (binds for the other range, carried into fights through the soft enemy); it has no licence: every line here
-- is our own.
-- WHAT (the user, 2026-12-13, after two tabs were tried: "I actually think the way that you originally had it makes so much more sense. The three buttons except we still need a settings button on the melee one
-- and then move the move button out of that menu and above the select button before pressing A and put it on x"): a button's skills in
-- the Controller room are PRESS, HOLD and IN MELEE - what the button casts while the target is in melee range (the swap: OV.ms.db; none
-- = its Press) - and the In melee row has its own gear: its spell's skill alert (alertBy's xm, side 3). Every class the same way round;
-- Settings > Controller turns it On / Off per character. Any layer (the bare buttons, LT / RT / LT + RT, the D-pad, a form's bar: its
-- live slot); never B. IN COMBAT ONLY (the user, 2026-12-13: "No wrong this needs to be in combat ONLY"): the In combat tab's buttons alone
-- have the row (Out of combat's buttons are as they always were) and nothing swaps out of a fight (the rule's [nocombat] 0); the read
-- out of a fight is only carried into the fight's first moment. The two tabs' Melee HOLD (swapBy's hcombat, alertBy's xa): m241 INERT,
-- kept in the store as saved and read nowhere (OV.ms.hdb).
-- STORE: WowCompanionSpellsDB.swapBy[name-realm].combat[key] = the In melee spell, swapBy[name-realm].hcombat[key] = a Melee hold, each
-- an entry as a hold's (a spell, an item, a mount, a macro, a command; never a binding), key = OV.hold.key (an Out of combat tab's,
-- left by a test build, is never read); swapWay[name-realm] = "off" (none = On). Our own saved data only.
-- HOW: the router header's texts (In combat's "wc-xtc-<slot>", a base face's "wc-xfc-<pos>": routerMacros) and ONE rule ("wc-xr"),
-- asked by the snippet on each press through the game's option parser: no living enemy targeted = off; out of a fight off (its
-- [nocombat] 0: the user's "in combat ONLY"); in a fight [@softenemy,exists],
-- the soft enemy driven by ONE temporary game setting, the single exception the user allowed to "add-ons write no CVars":
-- SoftTargetWithLocked through C_CVar.SetTempCVar (never saved; gone at logout): "2" while the swap is on (the locked target is also
-- the soft enemy), "0" while it is off. Only in a fight, only with a living enemy targeted, only while a swap is set; given back (the
-- value read before our first write) at the fight's end, when the target goes, at /wcms off and when leaving the world (m241: /wcms off
-- and a stand-down IN a fight hold "0" to the fight's end while the header still holds the rule and a living enemy is targeted, kept on
-- every look: OV.ms.hush; the target gone, given back as ever). Out of a fight
-- it is never written (a 0 there would take soft INTERACT away: corpses, mailboxes, herbs). If the soft enemy does not show (no enemy in
-- front of you) the press is your normal bind - the safe side whichever way round. Nothing else is written: no other setting, binding
-- or macro; one press = one action.
-- READ (near = melee range): a melee-range spell of the class in range of the target (OV.ms.READS, by name: any rank; never a
-- next-swing spell, which reads "in range" at any distance; m241: only the ones the stance / form can use now, any of them in range =
-- near); with none known or none answering (casters, Paladins, most Shamans, a Druid out of Cat / Bear) the game's 8-yard interact
-- distance, asked only of a living enemy you can attack (where the game allows it in fights too, as LibRangeCheck and
-- ControllerForever's range marker ask it) and never again this session once the game blocks it. A new answer counts after it held for
-- OV.ms.STEADY reads (0.1 s). SAFEGUARD: a "0" the soft enemy did not follow within OV.ms.FOLLOW s, OV.ms.MISSES times in a row (or 3
-- errors from the game in a row; m241: a fight's write it refused is tried again a second later), stands the swap down until /wcms on
-- or the next login, said once; m241: the held value moved by something
-- else OV.ms.DRIFTS times in one fight stands it down for that fight (the game's own value put back - its "1" on a mouse / pad
-- switch - is only written over, never counted: OV.ms.over; put back at a machine's pace - more than OV.ms.OWNMAX writes over it in
-- OV.ms.OWNWIN s - it stands the swap down for that fight too); m241 (the 1667 third review): past either, quiet too, no look writes
-- over that value again in that fight (no write war; a target change's own "0" stays), and the chat says a press may still swap until
-- it ends.
OV.ms = { EVERY = 0.05, STEADY = 2, FOLLOW = 0.3, MISSES = 3, ERRORS = 3, CVAR = "SoftTargetWithLocked", CLOSE = 3, RESEND = 5,
    DRIFTS = 3, REWRITE = 1, RETRY = 1,     -- m241: the held value moved (times a fight; s between rewrites); s between give-back tries
    OWNGAP = 0.2,                           -- m241: s between writes over the game's own value (OV.ms.over: never one every look)
    OWNWIN = 4, OWNMAX = 12,                -- m241: more writes over the game's own value than OWNMAX in OWNWIN s = a machine's pace
    -- melee-range reads (rank 1: every rank shares its range). m241: each counts only while the stance / form now can use it (OV.ms.read),
    -- the any-stance ones first (the read stops at the first in range). The rules relied on (Classic Era's, the 1.12 ones): Sunder Armor
    -- any stance; Rend Battle / Defensive; Hamstring Battle / Berserker; Overpower Battle (after a dodge); Pummel Berserker; Shield Bash
    -- Battle / Defensive (a shield); Execute Battle / Berserker (the target under 20 %); Claw, Rake, Shred Cat Form; Bash Bear Form; the
    -- Hunter's, the Rogue's and Stormstrike no stance (Mongoose Bite after a dodge, Counterattack after a parry, Backstab a dagger,
    -- Eviscerate combo points: the game's own usable says when)
    READS = { HUNTER = { 2974, 1495, 781, 19306 },                      -- Wing Clip, Mongoose Bite, Disengage, Counterattack
              WARRIOR = { 7386, 772, 1715, 7384, 6552, 72, 5308 },      -- Sunder Armor, Rend, Hamstring, Overpower, Pummel, Shield Bash, Execute
              ROGUE = { 1752, 53, 1776, 1766, 2098 },                   -- Sinister Strike, Backstab, Gouge, Kick, Eviscerate
              DRUID = { 1082, 1822, 5221, 5211 },                       -- Claw, Rake, Shred (Cat Form), Bash (Bear Form)
              SHAMAN = { 17364 } } }                                    -- Stormstrike (a talent)
OV.ms.TARGET = "[@target,noexists][@target,noharm][@target,dead] 0; "
-- IN COMBAT ONLY: out of a fight the rule is off whatever the read (the read still runs there: a fight started in melee is on at once)
OV.ms.RULE = OV.ms.TARGET .. "[nocombat] 0; [@softenemy,exists] 1; 0"
OV.ms.st = { near = nil, on = nil, cand = nil, seen = 0, wrote = nil, orig = nil, misses = 0, errs = 0, down = nil, followAt = nil,
    drifts = 0, n = { w = 0, miss = 0, back = 0, drift = 0, own = 0 } }
-- [create] = a put is about to write (only then is the character's table made)
function OV.ms.root(create)
    local k = whoKey()
    if not k then return nil end
    local db = _G.WowCompanionSpellsDB
    local t = type(db) == "table" and type(db.swapBy) == "table" and db.swapBy[k] or nil
    if type(t) == "table" then return t end
    if not create then return nil end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    db = _G.WowCompanionSpellsDB
    if type(db.swapBy) ~= "table" then db.swapBy = {} end
    db.swapBy[k] = {}
    return db.swapBy[k]
end
-- [tab] "combat" (In combat): the only tab with an In melee row (the user: "No wrong this needs to be in combat ONLY"); any other = none
function OV.ms.db(create, tab)
    if tab ~= "combat" then return {} end
    local r = OV.ms.root(create)
    if not r then return {} end
    if type(r[tab]) ~= "table" then
        if not create then return {} end
        r[tab] = {}
    end
    return r[tab]
end
function OV.ms.at(k, tab)
    local e = k ~= nil and OV.ms.db(false, tab)[k] or nil
    if OV.hold.noB(k, e) then return nil end
    return (type(e) == "table" and type(e.n) == "string" and OV.ftKind(e) ~= "bind") and e or nil
end
-- the router's swap text: as a hold's (a spell "/cast <the exact rank>", its attack lines first while Start attack on cast is on)
function OV.ms.body(e) return e and OV.ftBody(e, attackOn()) or nil end
function OV.ms.ref(e) return e and OV.ftRef(e) or nil end
-- the MELEE HOLDS (from the two tabs tried): swapBy[name-realm].hcombat[key], entries as a hold's (with fm / dt / hn / dw); In combat only
-- m241 INERT (the 1666 review: a Melee hold saved in the two-tabs test build stayed live - the router's texts and keys, the holdmap, the
-- alerts, the arming and its setting writes - with no room to show or clear it): read nowhere now. The store keeps it as saved (our own
-- data, never deleted); this empty table gives every reader (OV.ms.hat, anyHold, positions, the router, the holdmap, the alerts) none
function OV.ms.hdb() return {} end
function OV.ms.hat(k, tab)
    local e = k ~= nil and OV.ms.hdb(false, tab)[k] or nil
    if OV.hold.noB(k, e) then return nil end
    return (type(e) == "table" and type(e.n) == "string" and OV.ftKind(e) ~= "bind") and e or nil
end
-- the positions (1-8) whose key the router carries for the In melee spells (the Melee holds none: m241; held out of combat too: a
-- binding cannot change in a fight)
function OV.ms.positions()
    local out = {}
    for _, tab in ipairs(OV.hold.TABS) do
        for k, e in pairs(OV.ms.db(false, tab)) do
            if OV.ms.at(k, tab) and type(e.pos) == "number" and e.pos >= 1 and e.pos <= 8 then out[e.pos] = true end
        end
        for k, e in pairs(OV.ms.hdb(false, tab)) do
            if OV.ms.hat(k, tab) and type(e.pos) == "number" and e.pos >= 1 and e.pos <= 8 then out[e.pos] = true end
        end
    end
    return out
end
function OV.ms.anyHold()
    for _, tab in ipairs(OV.hold.TABS) do
        for k in pairs(OV.ms.hdb(false, tab)) do if OV.ms.hat(k, tab) then return true end end
    end
    return false
end
function OV.ms.any()
    for _, tab in ipairs(OV.hold.TABS) do
        for k in pairs(OV.ms.db(false, tab)) do if OV.ms.at(k, tab) then return true end end
    end
    return OV.ms.anyHold()
end
-- every class the same way round now (the In melee row): "near"
function OV.ms.classWay() return "near" end
-- "near" (On: the In melee row's spells while the target is in melee range, in a fight) or "off" (Settings > Controller)
function OV.ms.way()
    local k = whoKey()
    local db = _G.WowCompanionSpellsDB
    local w = k and type(db) == "table" and type(db.swapWay) == "table" and db.swapWay[k] or nil
    return w == "off" and "off" or "near"
end
-- on for this character now: a way round (not Off), not /wcms off, not stood down
function OV.ms.live() return OV.ms.way() ~= "off" and not OV.ms.off and not OV.ms.st.down end
function OV.ms.known(ids)
    for _, sid in ipairs(ids) do
        if T(function() return (IsPlayerSpell and IsPlayerSpell(sid)) or (IsSpellKnown and IsSpellKnown(sid)) end) then
            local n = T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(sid)) or (GetSpellInfo(sid)) end)
            if type(n) == "string" and n ~= "" then return n end
        end
    end
    return nil
end
-- m241: a living enemy targeted (the rule's own test)
function OV.ms.foe() return SecureCmdOptionParse ~= nil and SecureCmdOptionParse("[@target,harm,nodead] 1") == "1" end
-- m241: a READS spell the stance / form can use now - usable, or only short of rage / energy / mana (the game's own
-- C_Spell.IsSpellUsable / IsUsableSpell, as m71's mana check asks it); a spell of another stance answers "out of range" wherever the
-- target is (ControllerForever's in-game note), so it is not asked. Neither call there: counted (as before)
function OV.ms.usable(n)
    local fn = (C_Spell and C_Spell.IsSpellUsable) or IsUsableSpell
    if not fn then return true end
    local ok, yes = pcall(function() local u, short = fn(n); return u == true or u == 1 or short == true or short == 1 end)
    return ok and yes == true
end
-- true = the target in melee range, false = not, nil = no living enemy targeted (or nothing to read it with)
-- m241 (the 1666 review: the first answer was taken, so a Berserker Stance warrior's Rend - Battle / Defensive only - said "out of range"
-- in melee and hid Sunder Armor; a Bear's Claw hid Bash; a caster-form Druid never reached the interact distance): of the spells counted
-- (OV.ms.usable) ANY in range = true; none in range and one answered = false; none counted or none answering = the interact distance
function OV.ms.read()
    if not OV.ms.foe() then return nil end
    local fn = (C_Spell and C_Spell.IsSpellInRange) or IsSpellInRange
    local said = false
    for _, n in ipairs(fn and OV.ms.reads or {}) do
        if OV.ms.usable(n) then
            local r = T(function() return fn(n, "target") end)
            if r == true or r == 1 then return true end
            if r == false or r == 0 then said = true end
        end
    end
    if said then return false end
    if OV.ms.noCID or not T(function() return UnitCanAttack("player", "target") end) then return nil end
    -- m241: our own call flagged while it runs (the game says a block DURING the call - ADDON_ACTION_BLOCKED / _FORBIDDEN - and names a
    -- pcall'd closure's call "UNKNOWN()" on this client: its name cannot be matched); blocked = never asked again this session (OnEvent)
    OV.ms.probing = true
    local near = T(function() return CheckInteractDistance("target", OV.ms.CLOSE) end)
    OV.ms.probing = nil
    if OV.ms.noCID then return nil end
    return near and true or false
end
-- the swap on for a read: the In melee spells while the target is in melee range
function OV.ms.onFor(near) return OV.ms.way() == "near" and near == true end
function OV.ms.say(why)
    pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, ms = why, msn = OV.ms.st.n, msw = OV.ms.way() })) end)
end
-- the app's live word (Home's buttons wear their swaps while it is on): the swap on / off now, on each change, and again every RESEND
-- seconds while armed ([again]: OV.ms.tick), so an app that missed one (started late, a dropped word) is right within seconds. On only
-- in a fight (IN COMBAT ONLY; [fight] = the fight as the caller knows it: PLAYER_REGEN_DISABLED says it before the lockdown does)
function OV.ms.flip(again, fight)
    if fight == nil then fight = fighting() end
    local on = OV.ms.st.on == true and fight == true
    if OV.ms.sentOn == on and not again then return end
    OV.ms.sentOn = on; OV.ms.sentAt = GetTime()
    pcall(function() WC.send(WC.encode({ type = "swap", on = on, w = OV.ms.way() })) end)
    if not again and OV.ms.anyHold() then pcall(OV.hold.tick) end       -- the holdmap: the Melee holds in / out at once
end
-- the header's rule (written out of combat only): the one rule while armed (IN COMBAT ONLY: the same whatever the read), none while not
function OV.ms.rule()
    if inCombat() then return end
    local hdr = routerHeader()
    if not hdr then return end
    local want = nil
    if OV.ms.armed then want = OV.ms.RULE end
    if OV.ms.ruleNow ~= want or TS(function() return hdr:GetAttribute("wc-xr") end) ~= want then
        pcall(hdr.SetAttribute, hdr, "wc-xr", want)
        OV.ms.ruleNow = want
    end
end
-- the one temporary setting: "2" / "0" in a fight (the value there before our first write kept to give back)
-- m241: [again] = the same value once more (something moved it: OV.ms.tick), never a new original; a value of ours still on the game (a
-- give-back the game refused: OV.ms.giveBack keeps the record) is never taken for the player's own
-- m241 (the 1667 second review: the original was the value at the fight's first write, read after other add-ons' PLAYER_REGEN_DISABLED
-- - their frames run before ours - so another add-on's in-fight value was given back out of the fight as the player's own, and the next
-- fight took that leftover again): the value a look read out of the fight with nothing of ours there (OV.ms.tick's s.pre); none read
-- yet (a pull in the moment of arming): the value now, as before. A fight's own write the game refused ([again] nil: the read's) is
-- tried again (s.retry: OV.ms.tick; before, never - the read had moved on - so the swap stayed the wrong way round for the band while
-- Home was told the right one, and the game's 3 errors were never reached)
function OV.ms.write(v, again)
    local s = OV.ms.st
    if s.wrote == v and not again then return end
    local cv = C_CVar
    if type(cv) ~= "table" or type(cv.SetTempCVar) ~= "function" then return end
    if s.wrote == nil then s.orig = s.pre or TS(function() return cv.GetCVar(OV.ms.CVAR) end) end
    local ok, r = pcall(cv.SetTempCVar, OV.ms.CVAR, v)
    if ok and r ~= false then
        s.wrote = v; s.errs = 0; s.n.w = s.n.w + 1; s.wNo, s.retry = nil, nil
        s.followAt = (v == "0") and (GetTime() + OV.ms.FOLLOW) or nil
    else
        s.errs = s.errs + 1; s.wNo = GetTime()                          -- m241: a look's next write over a moved value waits (OV.ms.over)
        if not again then s.retry = true end                            -- m241: the read's own write, tried again (OV.ms.tick)
        if s.errs >= OV.ms.ERRORS then OV.ms.standDown("errors") end
    end
end
-- the player's value back (true = done, or nothing of ours there)
-- m241 (the 1666 review: the record was dropped even when the game refused, so our "0" stayed on the game unseen and the next fight
-- took it for the player's own): the record goes only when the game took the value; refused = kept, tried again at the fight's end,
-- when leaving the world and on a later look out of a fight ([later]: a look's try, once every OV.ms.RETRY s after a refusal)
function OV.ms.giveBack(later)
    local s = OV.ms.st
    if s.wrote == nil then return true end
    if later and s.backNo and GetTime() - s.backNo < OV.ms.RETRY then return false end
    local cv = C_CVar
    local ok, r = false, nil
    if type(cv) == "table" and type(cv.SetTempCVar) == "function" then ok, r = pcall(cv.SetTempCVar, OV.ms.CVAR, s.orig or "1") end
    if not ok or r == false then s.backNo = GetTime() return false end
    s.wrote, s.orig, s.followAt, s.backNo = nil, nil, nil, nil
    s.n.back = s.n.back + 1
    return true
end
-- m241: the game's own value - its "1" (the game puts it back on a mouse / pad switch) or the player's own (read before our first write;
-- out of the fight: OV.ms.write); m241 (the 1667 fourth review: known only through s.orig, which every give-back clears, so quiet with
-- nothing of ours there the player's own "2" was counted as another writer's each time a friend turned hostile): with nothing of ours
-- recorded, the value read out of the fight (s.pre)
function OV.ms.gameOwn(v) local s = OV.ms.st; return v == "1" or (v ~= nil and v == (s.orig or s.pre)) end
-- m241: a look found [now] where [want] (ours) should be (OV.ms.tick). The game's own value (OV.ms.gameOwn) is written over at once,
-- OV.ms.OWNGAP s apart at least, and never counted (the 1667 review: each input switch counted, so three of them stood the swap down
-- for the fight); any other value once every OV.ms.REWRITE s at most, each one counted (the 1667 third review: in every mode, not only
-- while the swap drives): OV.ms.DRIFTS in one fight = something else wants the setting, no write over it again this fight, and while
-- the swap drives ([count]) down for this fight (true = stood down). After a write the game refused, nothing for OV.ms.REWRITE s.
-- Never a new original (OV.ms.write's [again])
-- m241 (the 1667 second review: put back at a machine's pace - every frame: another add-on, or the game's own mouse / pad switch when
-- the two kinds of input interleave - the game's own value started a write war that lasted the whole fight, about 4 a second, never
-- counted, no stand-down, and the swap wrong on most presses): more than OV.ms.OWNMAX writes over it inside OV.ms.OWNWIN s (a hand's
-- switches come seconds apart) = something else wants it: no write over it again this fight, the quiet look's neither (ours is still
-- given back at the fight's end), and while the swap drives ([count]) down for this fight (the moved value's line, said once)
function OV.ms.over(now, want, count)
    local s, t = OV.ms.st, GetTime()
    s.followAt = nil                                                    -- (not ours meanwhile: nothing for the soft enemy to follow)
    if s.wNo and t - s.wNo < OV.ms.REWRITE then return false end
    -- m241 (the 1667 fourth review: our own value left by a refused write or give-back - the quiet "0" refused under our "2" - and a
    -- value that outlasted a refused rewrite were counted as another writer's moves, so refusals alone reached OV.ms.DRIFTS: our "2" left
    -- on the game with the swap off, a press at range swapping, or one move stood the swap down): ours (now = s.wrote), or any value
    -- while our last write stands refused (s.wNo: no new move), written again - a second after a refusal - and never counted
    if s.wNo or (now ~= nil and now == s.wrote) then OV.ms.write(want, true) return false end
    if OV.ms.gameOwn(now) then
        if s.ownStop or t - (s.ownAt or 0) < OV.ms.OWNGAP then return false end
        if not s.ownWin or t - s.ownWin >= OV.ms.OWNWIN then s.ownWin, s.ownN = t, 0 end
        s.ownN = s.ownN + 1
        if s.ownN > OV.ms.OWNMAX then
            s.ownStop = true
            if count then OV.ms.standDown("something else kept changing the setting", true) return true end
            return false
        end
        s.ownAt = t; s.n.own = s.n.own + 1
    else
        -- m241 (the 1667 third review: counted only while the swap drove, so quiet - /wcms off, a stand-down, the moved value's own
        -- for this fight too - wrote "0" over another writer's value once a second to the fight's end, each gone the next frame against
        -- a machine): counted in every mode; OV.ms.DRIFTS in one fight = something else wants it, no write over it again this fight (as
        -- the game's own value's s.ownStop; reset with it), and while the swap drives ([count]) down for this fight
        if s.drifts >= OV.ms.DRIFTS or t - (s.driftAt or 0) < OV.ms.REWRITE then return false end
        s.driftAt = t
        s.drifts = s.drifts + 1; s.n.drift = s.n.drift + 1
        if count and s.drifts >= OV.ms.DRIFTS then OV.ms.standDown("something else kept changing the setting", true) return true end
    end
    OV.ms.write(want, true)
    return false
end
-- m241 THE SWAP QUIETED (/wcms off, a stand-down; the 1666 review: in a fight both gave the player's own value back while the header
-- still held the rule - written out of combat only, it stays to the fight's end - and that value can make the locked target the soft
-- enemy at any range: the swap ON at range). In a fight with the rule up "0" is HELD: written over whatever the game shows that is not
-- "0" (the 1667 review: only over our "2" before, so a stand-down while our "0" stood under the game's "1" wrote nothing), with a
-- living enemy targeted - the record and the player's value kept (a "0" already there is nobody's to take); [look] = OV.ms.tick's
-- upkeep, on every look while quiet (a target that turned hostile with no target change too), through OV.ms.over (the game's own value
-- at once, any other once a second; neither past its stop for the fight: the 1667 third review); given back at the fight's end or when
-- leaving the world. No living enemy targeted:
-- ours given back now, as the swap's own path does (OV.ms.fightWrite; the 1667 second review: the quiet "0" was kept with a corpse or a
-- friend targeted - and written over the game's own value at a target change - where the rule's first clause is 0 whatever the value:
-- it held nothing off, only took soft targeting away while that target was locked; the header's "given back ... when the target goes";
-- [look]: a refused give-back tried again once every OV.ms.RETRY s). Else the value back now. [fight] = the fight as the caller knows it
-- (PLAYER_REGEN_DISABLED says it before the lockdown does)
function OV.ms.hush(fight, look)
    local s = OV.ms.st
    if fight == nil then fight = inCombat() end
    if not (fight and OV.ms.ruleNow) then return OV.ms.giveBack() end
    if not OV.ms.foe() then return OV.ms.giveBack(look) end
    local now = TS(function() return C_CVar.GetCVar(OV.ms.CVAR) end)
    if now == "0" or (now == nil and s.wrote == "0") then return false end
    if look then OV.ms.over(now, "0") else OV.ms.write("0", true) end
    return false
end
-- a fight's write for the read now: on / off with a living enemy targeted, the game's own value without one
function OV.ms.fightWrite()
    local s = OV.ms.st
    if SecureCmdOptionParse and SecureCmdOptionParse("[@target,harm,nodead] 1") == "1" then OV.ms.write(s.on and "2" or "0")
    else OV.ms.giveBack(true) end
end
-- m241: in a fight with the rule up the value is held, not given back (OV.ms.hush), and the chat says the normal binds come back after
-- this fight (a stand-down is our hold on the setting failing - refused writes, a soft enemy that stayed, something else holding it -
-- so until the rule goes at the fight's end a press may still swap); [fightOnly] (something else moved the held value OV.ms.DRIFTS
-- times): down for this fight only, its chat line once a session, no word on the binds (the 1667 reviews: "until it ends" claimed them
-- normal while the other writer may still hold the value; "come back after this fight, and it tries again" read as a contradiction);
-- m241 (the 1667 third review: no look writes over that value again this fight - OV.ms.over's stop - so "stood down" read as off while
-- a press could still swap): it says a press may still swap until the fight ends
-- m241 (the 1667 second review: a pull's own write refused for the third time stood it down inside PLAYER_REGEN_DISABLED, where the
-- lockdown has not begun - so the value went back, not "0" held, and the out-of-fight line was said): there the fight as that event
-- says it (OV.ms.pulling, held around its own calls; this frame's handler runs before the one that sets fightNow)
function OV.ms.standDown(why, fightOnly)
    local s = OV.ms.st
    if s.down then return end
    s.down, s.downFight = why, fightOnly and true or nil
    s.on = nil
    local fight = OV.ms.pulling or inCombat()
    local held = fight and OV.ms.ruleNow ~= nil
    OV.ms.hush(fight)
    OV.ms.flip()
    OV.ms.say("down: " .. tostring(why))
    local binds = held and "your normal binds come back after this fight" or "your buttons are your normal binds"
    if not fightOnly then
        pcall(print, "|cffffd100DS Forever:|r the melee / range swap stood down (" .. tostring(why) .. "); " .. binds
            .. ". /wcms on to try again.")
    elseif not OV.ms.driftSaid then
        OV.ms.driftSaid = true
        pcall(print, "|cffffd100DS Forever:|r the melee / range swap stood down for this fight (" .. tostring(why)
            .. ") and tries again in the next one; until this one ends a press may still swap (said once).")
    end
    C_Timer.After(0, function() pcall(OV.ms.arm) end)
end
function OV.ms.tick()
    local s = OV.ms.st
    local fight = inCombat()
    -- m241: a give-back the game refused, tried again out of a fight (OV.ms.giveBack); the look ends once nothing of ours is left
    if s.wrote ~= nil and not fight then OV.ms.giveBack(true) end
    if not OV.ms.armed then
        if s.wrote == nil and OV.ms.ticker then pcall(function() OV.ms.ticker:Cancel() end); OV.ms.ticker = nil end
        return
    end
    -- m241 (the 1667 second review): armed, out of a fight, nothing of ours there: the value now, the next fight's original (OV.ms.write)
    if not fight and s.wrote == nil then s.pre = TS(function() return C_CVar.GetCVar(OV.ms.CVAR) end) end
    if s.down or OV.ms.off then
        -- m241 THE QUIET "0" KEPT (the 1667 review: /wcms off's or a stand-down's "0" was written once and never looked at again, so the
        -- game's own value put back on a mouse / pad switch - or a target turned hostile with no target change - could make the locked
        -- target the soft enemy at any range: the In melee spells ON at range with the swap "off"): in a fight while the header holds the
        -- rule, with a living enemy targeted, "0" written again over anything else (OV.ms.hush's look: never counted, never a new original);
        -- with none, ours given back (the 1667 second review)
        if fight and OV.ms.ruleNow then OV.ms.hush(true, true) end
        return
    end
    if GetTime() - (OV.ms.sentAt or 0) >= OV.ms.RESEND then OV.ms.flip(true) end
    -- m241 (the 1667 second review): a fight's own write the game refused (OV.ms.write's s.retry) tried again, once every
    -- OV.ms.REWRITE s (three refused in a row: OV.ms.ERRORS); before the moved value's look below, so a value put back meanwhile is
    -- written over with the read's value, never with ours from before the refusal
    if fight and s.retry and GetTime() - (s.wNo or 0) >= OV.ms.REWRITE then s.retry = nil; OV.ms.fightWrite() end
    -- m241 (the 1666 review: a held value was never looked at again, and the game puts its own back on a mouse / pad switch): in a fight
    -- with a living enemy targeted the value now against ours on every look; moved = ours written again (OV.ms.over: the game's own at
    -- once and never counted; any other once every OV.ms.REWRITE s at most, OV.ms.DRIFTS of those in one fight = down for this fight)
    if fight and s.wrote ~= nil and OV.ms.foe() then
        local now = TS(function() return C_CVar.GetCVar(OV.ms.CVAR) end)
        if now ~= nil and now ~= s.wrote and OV.ms.over(now, s.wrote, true) then return end
    end
    -- m241 (the 1667 fourth review: a stand-down inside this look - a third refusal, the retry's above or a write over a moved value -
    -- did not end it, so a read held in the same look set the swap on, told Home ON and wrote "2" while stood down): quiet now, it ends
    if s.down or OV.ms.off then return end
    if s.followAt and GetTime() >= s.followAt then
        s.followAt = nil
        if s.wrote == "0" and SecureCmdOptionParse and SecureCmdOptionParse("[@softenemy,exists] 1") == "1" then
            s.misses = s.misses + 1; s.n.miss = s.n.miss + 1
            if s.misses >= OV.ms.MISSES then OV.ms.standDown("the soft enemy stayed") return end
        else s.misses = 0 end
    end
    local m = OV.ms.read()
    if m == nil then
        s.cand, s.seen, s.near = nil, 0, nil
        if s.on then s.on = nil; OV.ms.flip() end
        if fight then OV.ms.fightWrite() else OV.ms.rule() end
        return
    end
    if m == s.cand then s.seen = s.seen + 1 else s.cand, s.seen = m, 1 end
    if s.seen < OV.ms.STEADY or m == s.near then return end
    s.near = m
    s.on = OV.ms.onFor(m) or nil
    OV.ms.flip()
    if fight then OV.ms.fightWrite() else OV.ms.rule() end
end
-- the swap on / off for this character now (out of combat; in a fight at its end)
-- m241: armed only with Combat controls on (the In combat tab's swap texts need them, routerMacros: without them no press could swap,
-- yet every fight wrote the setting); WC.padMap.setCombat arms it again when they change
function OV.ms.arm()
    if inCombat() then OV.ms.pending = true; return end
    OV.ms.pending = nil
    local was = OV.ms.armed
    -- m245: never before DS Forever's hello (a plain PC session: no SoftTargetWithLocked write in its fights); armed at it (below)
    OV.ms.armed = (WC.driven ~= false and OV.ms.live() and combatOn() and OV.ms.any()) or nil
    local r = {}
    if OV.ms.armed then
        local ok, _, cls = pcall(UnitClass, "player")
        for _, sid in ipairs((ok and type(cls) == "string" and OV.ms.READS[cls]) or {}) do
            local n = OV.ms.known({ sid })
            if n then r[#r + 1] = n end
        end
    end
    OV.ms.reads = r
    local s = OV.ms.st
    if OV.ms.armed then s.on = (s.near ~= nil and OV.ms.onFor(s.near)) or nil
    else OV.ms.giveBack(); s.near, s.on, s.cand, s.seen = nil, nil, nil, 0; s.pre = nil end   -- m241: s.pre read only while armed
    OV.ms.flip()
    pcall(OV.ms.rule)
    -- m241: the look runs while armed, and while a value of ours is still on the game (a refused give-back: OV.ms.tick tries again)
    local keep = OV.ms.armed or s.wrote ~= nil
    if keep and not OV.ms.ticker and C_Timer.NewTicker then
        OV.ms.ticker = C_Timer.NewTicker(OV.ms.EVERY, function() pcall(OV.ms.tick) end)
    elseif not keep and OV.ms.ticker then
        pcall(function() OV.ms.ticker:Cancel() end); OV.ms.ticker = nil
    end
    if was ~= OV.ms.armed then
        OV.ms.say(OV.ms.armed and "on" or "off")
        pcall(routerMacros)
        pcall(routerBind, "swap")                                       -- a swap's key the router's (on) or the game's own again (off)
    end
end
-- m251 THE GOODBYE (Safety dr2, out of a fight): the router's overrides cleared and the fight layer's chords disarmed (the header's secure
-- snippet would set them at the next pull), the app's words that live in memory as at a load (it says each again when the padmap differs)
function R.bye()
    if inCombat() then return end
    R.helloWait = "bye"
    if R.hdr then
        pcall(ClearOverrideBindings, R.hdr)
        pcall(OV.fbArm, R.hdr, {})
    end
    R.bound, R.carry, R.rb, R.ov, R.cbound = {}, {}, {}, {}, {}
    R.bbound, R.pfb, R.sbound, R.menuAt = nil, nil, nil, nil
    R.pvDrop()
    R.singleSet(false); R.menuFade(false); R.appWings(false); R.cdNumbers(false)
    R.wp = { 20, 20, 20, 20, 20, 20 }
    pcall(OV.ms.arm)
    local ok, sent = pcall(emit, true)
    if ok and sent then WC.push() end
end
pcall(WC.onBye or type, function() R.bye() end)
-- m245 THE HELLO arms the swap (a hello in a fight: OV.ms.pending, armed at its end as every change)
pcall(WC.onDriven or pcall, function() pcall(OV.ms.arm) end)
OV.msF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "SPELLS_CHANGED", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "PLAYER_TARGET_CHANGED",
                     "PLAYER_LEAVING_WORLD", "ADDON_ACTION_BLOCKED", "ADDON_ACTION_FORBIDDEN" }) do
    pcall(function() OV.msF:RegisterEvent(e) end)
end
-- m241: the swap drives the value now (armed, not /wcms off, not stood down); quiet with the rule still up = OV.ms.hush's "0"
function OV.ms.drives() return OV.ms.armed and not OV.ms.st.down and not OV.ms.off end
OV.msF:SetScript("OnEvent", function(_, e, a1, a2)
    local s = OV.ms.st
    -- m241 (the 1667 third review: a give-back refused here left ours on the game over a /reload - the game keeps the temporary value -
    -- with the record gone, so the fresh add-on took it for the player's own): refused, tried once more at once
    if e == "PLAYER_LEAVING_WORLD" then
        local ok, done = pcall(OV.ms.giveBack)
        if not (ok and done) then pcall(OV.ms.giveBack) end
        return
    end
    if e == "ADDON_ACTION_BLOCKED" or e == "ADDON_ACTION_FORBIDDEN" then
        -- the game refused our interact-distance read in a fight: never asked again this session (the melee spells still read)
        -- m241: known by the flag OV.ms.read holds around its own call (the game says it during the call), not by the call's name
        if OV.ms.probing and tostring(a1 or ""):find("WowCompanion", 1, true) and not OV.ms.noCID then
            OV.ms.noCID = true
            OV.ms.say("no interact distance")
        end
        return
    end
    if e == "PLAYER_REGEN_DISABLED" then
        -- the read out of the fight carries in (with a living enemy targeted: "2" if the swap was on, else "0")
        -- m241: a new fight's count of moved values (the game's own value's pace too); quiet with the rule still up (a pull inside the
        -- moment before arm runs): "0" held
        s.drifts, s.driftAt, s.ownWin, s.ownStop = 0, nil, nil, nil
        OV.ms.pulling = true                                            -- m241: a stand-down in here is in the fight (OV.ms.standDown)
        if OV.ms.drives() then pcall(OV.ms.fightWrite); pcall(OV.ms.flip, false, true)
        elseif OV.ms.ruleNow then pcall(OV.ms.hush, true) end
        OV.ms.pulling = nil
        return
    end
    if e == "PLAYER_TARGET_CHANGED" then
        -- a new target is read afresh; in a fight its first moments are your normal bind ("0") until the read holds
        s.cand, s.seen, s.near = nil, 0, nil
        if s.on then s.on = nil; pcall(OV.ms.flip) end
        if inCombat() then
            if OV.ms.drives() then pcall(OV.ms.fightWrite)
            elseif OV.ms.ruleNow then pcall(OV.ms.hush, true) end      -- m241: quiet, the rule up: "0" held for a new enemy too
        else pcall(OV.ms.rule) end
        return
    end
    if e == "PLAYER_REGEN_ENABLED" then
        pcall(OV.ms.giveBack); s.misses = 0; s.near = nil; s.on = nil; s.retry = nil
        s.drifts, s.driftAt, s.ownWin, s.ownStop = 0, nil, nil, nil     -- m241: a stand-down for the fight ends with it
        if s.downFight then s.down, s.downFight = nil, nil end
        pcall(OV.ms.flip)
    end
    C_Timer.After(0.3, function() pcall(OV.ms.arm) end)
end)
SLASH_WCMELEESET1 = "/wcms"
SlashCmdList.WCMELEESET = function(msg)
    local w = (type(msg) == "string" and msg:lower():match("%a+")) or ""
    local s = OV.ms.st
    if w == "off" then
        -- m241: out of a fight the game's own value back at once; in a fight with the rule still up "0" held to its end while a living
        -- enemy is targeted (OV.ms.hush)
        OV.ms.off = true; s.on = nil
        pcall(OV.ms.flip); pcall(OV.ms.hush)
    elseif w == "on" then
        OV.ms.off = nil; s.down, s.downFight = nil, nil; s.misses = 0; s.drifts, s.ownWin, s.ownStop = 0, nil, nil
        -- m241: the read afresh (the 1667 review: the band an off / a stand-down left stayed "seen", so in a fight nothing was written
        -- until it changed - "on" said, the quiet "0" kept in melee); in a fight the swap's value at the next steady read
        s.cand, s.seen, s.near = nil, 0, nil
    end
    pcall(OV.ms.arm)
    local way = OV.ms.way()
    -- m241: true words - Combat controls Off arm nothing; "after this fight" only where the change waits for it (an on that arms at the
    -- fight's end); /wcms off is off NOW (the quiet "0" held to the fight's end: OV.ms.hush - the 1667 second review: it said "off, after
    -- this fight"); a stand-down says so, with its why; down for this fight only (the held value moved) is off now and on again after it
    local thisFight = s.downFight and not OV.ms.off
    local txt = (thisFight and "off for this fight; on again after it") or (OV.ms.off and "off")
        or (s.down and ("stood down (" .. tostring(s.down) .. "): /wcms on to try again"))
        or (way == "off" and "off (Settings > Controller)")
        or (not combatOn() and "on, but Combat controls are Off: nothing swaps")
        or ((OV.ms.armed or OV.ms.any()) and "on") or "on, no button has an In melee spell yet"
    local wait = OV.ms.pending and txt == "on" and not OV.ms.armed
    -- m241 (the 1667 third review: "off" said while something else held the setting - no look writing over it again this fight,
    -- OV.ms.over's stops - and the header still held the rule, so a press could still swap): said so
    local held = inCombat() and OV.ms.ruleNow ~= nil and (s.ownStop or s.drifts >= OV.ms.DRIFTS)
    pcall(print, "|cffffd100DS Forever:|r melee / range swap " .. txt .. (wait and ", after this fight" or "")
        .. (held and " (something else holds the setting: until this fight ends a press may still swap)" or ""))
end
-- m61 SMART Y (the user: "I want to add a new Feature that basically turns Y into a smart button- If I am out of combat and nothing is
-- currently targeted that I can interact with Y, if I am missing Health then it should suggest food from my bag if its available, if I am
-- missing mana it should suggest water from my bag if its available, pressing the button does the action like a quick select. (one action
-- per button press)"; picks: food first, below 80%, cheapest first, no prompt). Out of combat the bags, health and mana are read and the
-- pick is put on Y's router button as ONE attribute ("wc-smarty" = "item:<id>": in memory, nothing saved, no binding, no macro, no bar
-- write); the secure pre-click uses it only on a bare Y out of combat with no target and no soft-interact target. Read only otherwise.
-- SMARTY-PICK-BEGIN (the pure choice, tested off-device by tools/test_smarty.py)
-- s = { hp, hpMax, mp, mpMax, level, eating, drinking, items = { { id, kind = "food" | "drink" | "both", sell, minLv, n } } }; [want]
-- (m127) "food" / "drink" = that kind alone (its item or nil), nil = the old food-then-drink choice (-> item, kind)
-- m212 SMART Y'S % MISSING: s.foodAt / s.drinkAt = the Food / Water row's "% missing" (10 - 90 in steps of 10; nil or anything else =
-- MISS_DEF, the old rule: under 80 %). Due when MORE than that share is missing, in whole numbers (no float drift at the line)
OV.MISS_DEF = 20
OV.MISS_MIN, OV.MISS_MAX, OV.MISS_STEP = 10, 90, 10
OV.missOf = function(x)
    if type(x) ~= "number" or x < OV.MISS_MIN or x > OV.MISS_MAX or x % OV.MISS_STEP ~= 0 then return OV.MISS_DEF end
    return x
end
OV.missLow = function(v, m, at)
    return type(v) == "number" and type(m) == "number" and m > 0 and v * 100 < m * (100 - OV.missOf(at))
end
OV.smartPick = function(s, want)
    local needHp = OV.missLow(s.hp, s.hpMax, s.foodAt)
    local needMp = OV.missLow(s.mp, s.mpMax, s.drinkAt)                 -- no mana pool (mpMax 0): never
    local function best(want)
        local pick
        for _, it in ipairs(s.items or {}) do
            local fits = (it.kind == want or it.kind == "both") and (it.n or 0) > 0 and (it.minLv or 0) <= (s.level or 0)
            if fits and (not pick or (it.sell or 0) < (pick.sell or 0)
                         or ((it.sell or 0) == (pick.sell or 0) and (it.id or 0) < (pick.id or 0))) then
                pick = it
            end
        end
        return pick
    end
    if want == "food" then if needHp and not s.eating then return best("food") end return nil end
    if want == "drink" then if needMp and not s.drinking then return best("drink") end return nil end
    -- the old fixed order (the why line's): food first; once eating, the next press is the drink (one action per press)
    if needHp and not s.eating then local f = best("food"); if f then return f, "food" end end
    if needMp and not s.drinking then local d = best("drink"); if d then return d, "drink" end end
    return nil
end
-- m127: one kind alone, for the ordered list's Food / Water rows (smartWalk walks them wherever the player put them)
OV.smartPickKind = function(s, want) return OV.smartPick(s, want) end
-- SMARTY-PICK-END
-- SMARTY-ORDER-BEGIN (pure: tools/test_smarty.py) m75: may a due buff go before food / drink? [food] = food or drink is due; [cost] = the
-- buff's mana cost (nil = none / not mana: it never waits), [mana] = the mana now (nil = unknown: the buff goes, as it would without food)
OV.smartOrder = function(food, cost, mana)
    if not food then return true end
    if not cost or cost <= 0 then return true end
    if not mana then return true end
    return mana >= cost
end
-- SMARTY-ORDER-END
-- SMARTY-WALK-BEGIN (pure: tools/test_smarty.py) m127 ANY ORDER (the user, 2026-11-11: "it shouldnt hardcode food and water as first and
-- second, let people move spell priorities above them"): ONE ordered list, walked top to bottom; the first row with something due wins.
-- [rows] = the player's list ({ k = "food" | "drink" | "manners" | "fire" | "revive" | "callpet" } or a buff row { ids }); [due] = what
-- each kind would do now (a step, or nil): due.food / due.drink / due.manners / due.fire (m190) / due.revive / due.callpet (m210), and due.buff for the row due.buffAt (the first unsatisfied buff row: sbFirst's); a
-- step's [cost] = its mana cost (nil = none). m75's rule KEPT in the one place it still means something with an explicit order: a buff
-- the mana does not cover gives way to Food / Water FURTHER DOWN (Y would only say "not enough mana"; the drink brings the mana back).
-- A buff below Food is never lifted above it any more: the order is the player's. -> the step, its kind ("food" / "drink" / "manners"
-- / "buff"); nil = nothing due
OV.smartWalk = function(rows, due, mana)
    local list = {}
    for r, row in ipairs(rows or {}) do
        local k = type(row) == "table" and row.k or nil
        local st
        if k == "food" or k == "drink" or k == "manners" or k == "fire" or k == "revive" or k == "callpet" then st = due[k]
        elseif k == nil and r == due.buffAt then st = due.buff end
        if st then list[#list + 1] = { k = k or "buff", st = st } end
    end
    for i, e in ipairs(list) do
        local later = false
        for j = i + 1, #list do if list[j].k == "food" or list[j].k == "drink" then later = true end end
        if e.k ~= "buff" or OV.smartOrder(later, e.st.cost, mana) then return e.st, e.k end
    end
    return nil
end
-- m128 (review of m127): the item Y last armed for each kind ({ food = id, drink = id }): kept while the aura runs (once eating, the
-- walk no longer offers that kind), replaced when Y arms another; a "both" item counts for both. [st] = smartWalk's step (or nil)
OV.smartEatFrom = function(prev, st)
    local out = { food = prev and prev.food or nil, drink = prev and prev.drink or nil }
    if type(st) == "table" and st.typ == "item" and type(st.shown) == "table" and type(st.shown.id) == "number" then
        local k = st.shown.k
        if st.ik == "both" then out.food, out.drink = st.shown.id, st.shown.id
        elseif k == "food" or k == "drink" then out[k] = st.shown.id end
    end
    return out
end
-- the why line's "picked" from the walk's step: { id, kind } (the kind = the row: food / drink / manners / buff), nil = nothing due
OV.smartWhyPick = function(st, k)
    if type(st) ~= "table" or type(st.shown) ~= "table" then return nil end
    return { id = st.shown.id or 0, kind = k or st.shown.k or "?" }
end
-- SMARTY-WALK-END
-- the mana now (plain or modelled), nil = unknown; a character without a mana pool: nil
function OV.smartMana()
    local okv, v = pcall(OV.smartVitals)
    if not okv or type(v) ~= "table" or v.mpSrc == "none" then return nil end
    return v.mp
end
-- a buff step's mana cost: one buff's, or an OR row's cheapest member's (nil = no mana cost)
function OV.sbCost(kind, e)
    if type(e) ~= "table" then return nil end
    if kind == "or" and OV.sbAt then
        local row = OV.sbdb().rows[OV.sbAt]
        local best
        for _, id in ipairs(row and row.ids or {}) do
            local c = OV.nmCost and OV.nmCost(id)
            if c and (not best or c < best) then best = c end
        end
        return best
    end
    return OV.nmCost and OV.nmCost(e.id) or nil
end
-- m64 (test32's why line: "hp ? | mana none" on a druid): this client makes UnitHealth("player") a SECRET value, in and out of combat
-- (Safety.lua's self-test measured it), and its power readers likewise, so the plain numbers were never there and food / drink never
-- came. Each bar is now read through the first reader this client leaves PLAIN (never compared or added while secret: issecretvalue /
-- WC.isPlain first): the unit's own numbers, its percent reader, then the player frame's own status bar (its value and range). Mana by
-- its own type (0) whatever the form. Nothing plain = UNKNOWN: never taken as full, said in the why line, and no item used for it.
-- -> { hp, hpMax, hpSrc, mp, mpMax, mpSrc }; mpMax 0 (plain) = no mana pool
function OV.smartVitals()
    -- a secret is never compared, added or put in a table (Safety's measured rules): asked first, kept in locals only
    local function plain(v)
        if type(issecretvalue) == "function" then local ok, q = pcall(issecretvalue, v); if not ok or q then return nil end end
        if type(WC.isPlain) == "function" and not WC.isPlain(v) then return nil end
        if type(v) == "number" then return v end
        return nil
    end
    local function call(f) local ok, a, b = pcall(f); if ok then return a, b end end
    local function pair(f1, f2) local a, b = plain(call(f1)), plain(call(f2)); if a and b and b > 0 then return a, b end end
    local function pct(f)
        local p = plain(call(f))
        if not p then return nil end
        if p <= 1 then p = p * 100 end                                 -- a fraction (0-1) or a percentage (0-100)
        return p, 100
    end
    local function bar(fr)
        if type(fr) ~= "table" or type(fr.GetValue) ~= "function" then return nil end
        local val = plain(call(function() return fr:GetValue() end))
        local lo, hi = call(function() return fr:GetMinMaxValues() end)
        lo, hi = plain(lo), plain(hi)
        if val and lo and hi and hi > lo then return val - lo, hi - lo end
    end
    local function path(...)
        local t = _G
        for _, k in ipairs({ ... }) do if type(t) ~= "table" then return nil end; t = rawget(t, k) or t[k] end
        return t
    end
    -- the frames that exist on this client, in order (a missing one leaves no hole)
    local function frames(list)
        local out = {}
        for _, names in ipairs(list) do local fr = path((unpack or table.unpack)(names)); if type(fr) == "table" then out[#out + 1] = fr end end
        return out
    end
    local v = {}
    -- health
    v.hp, v.hpMax = pair(function() return UnitHealth("player") end, function() return UnitHealthMax("player") end)
    if v.hp then v.hpSrc = "unit" end
    if not v.hp and type(UnitHealthPercent) == "function" then
        v.hp, v.hpMax = pct(function() return UnitHealthPercent("player") end); if v.hp then v.hpSrc = "pct" end
    end
    if not v.hp then
        for _, fr in ipairs(frames({ { "PlayerFrameHealthBar" }, { "PlayerFrame", "healthbar" },
                                     { "PlayerFrame", "PlayerFrameContent", "PlayerFrameContentMain", "HealthBarsContainer", "HealthBar" } })) do
            v.hp, v.hpMax = bar(fr); if v.hp then v.hpSrc = "frame"; break end
        end
    end
    -- mana, by its own type (0) whatever the form
    v.mp, v.mpMax = pair(function() return UnitPower("player", 0) end, function() return UnitPowerMax("player", 0) end)
    if v.mp then v.mpSrc = "unit" end
    if not v.mp then
        local mx = plain(call(function() return UnitPowerMax("player", 0) end))
        if mx == 0 then v.mp, v.mpMax, v.mpSrc = 0, 0, "none" end       -- a plain 0: no mana pool
    end
    if not v.mpSrc and type(UnitPowerPercent) == "function" then
        v.mp, v.mpMax = pct(function() return UnitPowerPercent("player", 0) end); if v.mp then v.mpSrc = "pct" end
    end
    if not v.mpSrc then
        -- the player frame's mana bar shows mana only while mana is the power shown (a druid out of form); its alternate bar in a form
        local ptype = plain(call(function() return UnitPowerType("player") end))
        local names = {}
        if ptype == 0 then
            names = { { "PlayerFrameManaBar" }, { "PlayerFrame", "manabar" },
                      { "PlayerFrame", "PlayerFrameContent", "PlayerFrameContentMain", "ManaBarArea", "ManaBar" } }
        end
        names[#names + 1] = { "PlayerFrameAlternateManaBar" }
        names[#names + 1] = { "PlayerFrame", "PlayerFrameContent", "PlayerFrameContentMain", "AlternatePowerBar" }
        for _, fr in ipairs(frames(names)) do
            v.mp, v.mpMax = bar(fr); if v.mp then v.mpSrc = "frame"; break end
        end
    end
    -- m70: nothing plain - the model (UNIT_COMBAT's plain amounts, cast costs, regen, anchors)
    local m = OV.HM
    if m and not v.hp and m.hpMax > 0 then v.hp, v.hpMax, v.hpSrc = m.hp, m.hpMax, "model" end
    if m and not v.mpSrc and m.mpMax > 0 then v.mp, v.mpMax, v.mpSrc = m.mp, m.mpMax, "model" end
    return v
end
-- m63: WHY food / drink picked nothing (tracking: "add a cap line saying WHY nothing was picked"): health / mana now, the food and drinks
-- found, what an unmatched consumable's use spell read; one cap line per change
function OV.smartWhy(s, pick)
    local function pct(v, m) return (type(v) == "number" and type(m) == "number" and m > 0) and math.floor(v / m * 100 + 0.5) or nil end
    local hp, mp = pct(s.hp, s.hpMax), pct(s.mp, s.mpMax)
    local nf, nd = 0, 0
    for _, it in ipairs(s.items or {}) do
        if it.kind == "food" or it.kind == "both" then nf = nf + 1 end
        if it.kind == "drink" or it.kind == "both" then nd = nd + 1 end
    end
    local mpNone = s.mpSrc == "none"
    if mpNone then mp = nil end
    local fl, dl = 100 - OV.missOf(s.foodAt), 100 - OV.missOf(s.drinkAt)   -- m212: the rows' lines (80 by default)
    local parts = { "hp " .. (hp and (hp .. "% via " .. (s.hpSrc or "?")) or "unreadable"),
                    "mana " .. (mpNone and "none" or (mp and (mp .. "% via " .. (s.mpSrc or "?")) or "unreadable")) }
    if pick then parts[#parts + 1] = "picked " .. pick.kind .. " " .. pick.id
    else
        if hp and hp < fl then parts[#parts + 1] = s.eating and "eating already" or (nf == 0 and "no food matched" or "food above your level") end
        if mp and mp < dl then parts[#parts + 1] = s.drinking and "drinking already" or (nd == 0 and "no drink matched" or "drinks above your level") end
        if hp and hp >= fl and (mpNone or (mp and mp >= dl)) then parts[#parts + 1] = "food line " .. fl .. "%, water line " .. dl .. "%: not under" end
        if not hp then parts[#parts + 1] = "health unknown: no food" end
        if not mp and not mpNone then parts[#parts + 1] = "mana unknown: no drink" end
    end
    parts[#parts + 1] = "food " .. nf .. ", drinks " .. nd
    local hm = OV.HM
    if hm and (s.hpSrc == "model" or s.mpSrc == "model") then
        parts[#parts + 1] = "model: wounds " .. math.floor(hm.wounds) .. " (uc " .. tostring(OV.ucN or 0) .. ", hidden " .. tostring(OV.ucSecret or 0) .. ", counted as hits " .. tostring(OV.ucGuess or 0) .. "), anchor " .. tostring(hm.anchor) .. " "
            .. math.floor(GetTime() - (hm.anchorAt or GetTime())) .. "s ago"
    end
    if s.skipped and #s.skipped > 0 then parts[#parts + 1] = "unmatched " .. table.concat(s.skipped, "; ") end
    return table.concat(parts, " | ")
end
function OV.smartSayWhy(s, pick)
    -- the percentages rounded to 10 so regeneration does not repeat the line every tick
    local w = OV.smartWhy(s, pick)
    local key = w:gsub("(%d+)%%", function(d) return tostring(math.floor(tonumber(d) / 10) * 10) .. "%" end):gsub("%d+s ago", "")   -- m126: not every second
    if key == OV.smartWhyKey then return end
    OV.smartWhyKey = key
    WC.send(WC.encode({ type = "cap", padmap = PV, smartwhy = w }))
end
OV.SMART_FOOD, OV.SMART_DRINK = 433, 430                                  -- the game's own "Food" / "Drink" auras: their names
-- m63 (the user on test29, a druid: "the smart buffs work, the food and water, not so much ... Nothing happens"; no "food" / "drink" pick
-- ever): the use spell's name alone matched nothing on this client. Now an item is food / drink by, in order: its use spell's name (the
-- game's Food 433 / Drink 430, or a name holding "food" / "drink" / "refreshment"), its tooltip (restores health / mana), and for the
-- game's own Food & Drink consumables (class 0 / subclass 5, Bags' and the item wheel's group 1) by the tooltip alone. -> kind, and
-- what was read (for the "why" line)
function OV.smartKind(id)
    local sn = T(function() return (C_Item and C_Item.GetItemSpell and C_Item.GetItemSpell(id)) or GetItemSpell(id) end)
    sn = type(sn) == "string" and sn or nil
    local ok, _, _, _, _, _, cls, sub = pcall(function() return C_Item.GetItemInfoInstant(id) end)
    local fd = ok and cls == 0 and sub == 5
    local function nm(sid) return T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(sid)) or (GetSpellInfo(sid)) end) end
    if sn then
        if sn == nm(OV.SMART_FOOD) then return "food", sn end
        if sn == nm(OV.SMART_DRINK) then return "drink", sn end
        local l = sn:lower()
        if l:find("refreshment", 1, true) or (l:find("food", 1, true) and l:find("drink", 1, true)) then return "both", sn end
        if l:find("drink", 1, true) then return "drink", sn end
        if l:find("food", 1, true) then return "food", sn end
    end
    -- the tooltip only for the game's Food & Drink class: a potion's "Restores N health" is never food
    if not fd then return nil, sn end
    -- the tooltip: "Restores N health ..." / "... mana ..." (both = food and drink)
    local lines = T(function() return C_TooltipInfo and C_TooltipInfo.GetItemByID and C_TooltipInfo.GetItemByID(id) end)
    local h, m = false, false
    if type(lines) == "table" and type(lines.lines) == "table" then
        for _, ln in ipairs(lines.lines) do
            local t = type(ln) == "table" and type(ln.leftText) == "string" and ln.leftText:lower() or ""
            if t:find("restore", 1, true) then h = h or t:find("health", 1, true) ~= nil; m = m or t:find("mana", 1, true) ~= nil end
        end
    end
    if h and m then return "both", sn end
    if h then return "food", sn end
    if m then return "drink", sn end
    return nil, (sn or "no spell") .. (fd and " (food & drink class, no restore line)" or "")      -- buff-only and the rest: never
end
function OV.smartState()
    local v = OV.smartVitals()
    local s = { hp = v.hp, hpMax = v.hpMax, hpSrc = v.hpSrc, mp = v.mp, mpMax = v.mpMax, mpSrc = v.mpSrc,
                level = TN(function() return UnitLevel("player") end) or 0, items = {} }
    s.foodAt, s.drinkAt = OV.sbMiss()                                     -- m212: the Food / Water rows' "% missing"
    -- fb1 (fix/addon-frame-budget): the bags' food and water, and the Food / Drink auras, are read again only after the bags (or an
    -- item's info, or the level) and the player's auras changed (OV.fbGen); a health / power tick no longer re-scans every slot
    local gen = OV.fbGen
    local bc = OV.fbBags
    if bc and gen and bc.gen == gen.bag and bc.level == s.level then
        s.items, s.skipped = bc.items, bc.skipped
        s.eating, s.drinking = OV.fbEatDrink()
        return s
    end
    local count, kinds = {}, {}
    local C = C_Container
    for bag = 0, 5 do
        local n = T(function() return C and C.GetContainerNumSlots(bag) or GetContainerNumSlots(bag) end) or 0
        for slot = 1, n do
            local info = T(function() return C and C.GetContainerItemInfo(bag, slot) end)
            local id = type(info) == "table" and info.itemID or nil
            if type(id) == "number" then count[id] = (count[id] or 0) + (info.stackCount or 1) end
        end
    end
    s.skipped = {}
    for id, n in pairs(count) do
        local kind, read = OV.smartKind(id)
        if not kind and read and #s.skipped < 4 then s.skipped[#s.skipped + 1] = id .. "=" .. read end
        if kind then
            kinds[#kinds + 1] = kind
            local fn = (C_Item and C_Item.GetItemInfo) or GetItemInfo
            local ok, name, _, _, _, minLv, _, _, _, _, icon, sell = pcall(fn, id)
            if ok and name then
                s.items[#s.items + 1] = { id = id, kind = kind, sell = sell or 0, minLv = minLv or 0, n = n, name = name, icon = icon or 0 }
            end
        end
    end
    if gen then OV.fbBags = { gen = gen.bag, level = s.level, items = s.items, skipped = s.skipped } end
    s.eating, s.drinking = OV.fbEatDrink()
    return s
end
-- fb1: eating / drinking now (the scan below, unchanged), kept until the player's auras change
function OV.fbEatDrink()
    local c, g = OV.fbEat, OV.fbGen
    if c and g and c.gen == g.aura then return c.eating, c.drinking end
    local s = {}
    -- eating / drinking now: the player wears the game's Food / Drink aura (by its name)
    local fname = T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(OV.SMART_FOOD)) or (GetSpellInfo(OV.SMART_FOOD)) end)
    local dname = T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(OV.SMART_DRINK)) or (GetSpellInfo(OV.SMART_DRINK)) end)
    for i = 1, 40 do
        local a = T(function() return C_UnitAuras and C_UnitAuras.GetAuraDataByIndex("player", i, "HELPFUL") end)
        local an = type(a) == "table" and a.name or T(function() return (UnitBuff("player", i)) end)
        if type(an) ~= "string" then break end
        if an == fname then s.eating = true end
        if an == dname then s.drinking = true end
    end
    if g then OV.fbEat = { gen = g.aura, eating = s.eating, drinking = s.drinking } end
    return s.eating, s.drinking
end
-- fb1: what OV.smartState's bag scan, OV.fbEatDrink, OV.sbAuras and OV.sbKnown read, by generation: each bumped by the game's own event
OV.fbGen = { bag = 0, aura = 0, spell = 0 }
OV.fbGenF = CreateFrame("Frame")
for _, e in ipairs({ "BAG_UPDATE_DELAYED", "GET_ITEM_INFO_RECEIVED", "PLAYER_LEVEL_UP", "SPELLS_CHANGED", "LEARNED_SPELL_IN_TAB",
                     "MINIMAP_UPDATE_TRACKING", "PLAYER_ENTERING_WORLD", "UNIT_AURA" }) do
    pcall(function()
        if e == "UNIT_AURA" and type(OV.fbGenF.RegisterUnitEvent) == "function" and OV.fbGenF:RegisterUnitEvent(e, "player") ~= false then return end
        OV.fbGenF:RegisterEvent(e)
    end)
end
OV.fbGenF:SetScript("OnEvent", function(_, e, unit)
    local g = OV.fbGen
    if e == "UNIT_AURA" then if unit == "player" then g.aura = g.aura + 1 end return end
    if e == "BAG_UPDATE_DELAYED" or e == "GET_ITEM_INFO_RECEIVED" then g.bag = g.bag + 1; return end
    if e == "SPELLS_CHANGED" or e == "LEARNED_SPELL_IN_TAB" or e == "MINIMAP_UPDATE_TRACKING" then g.spell = g.spell + 1; return end
    g.bag, g.aura, g.spell = g.bag + 1, g.aura + 1, g.spell + 1                  -- a level, a new world: everything
end)
-- (OV.smartState) m90 (the user's pick 2026-11-05, the game's eating rule: the estimate refilled between hits and never fell under 80 %):
-- after a fight in which a hit landed, the food is due until eating starts, the next fight, or FOOD_AFTER_S; the health counts as low
-- then. m126: no floor here any more: the fight's hits went into the model once (OV.hitDrop, at the fight's end)
-- m126: a fight's hits off the model's health, once at its end: about 6 % a hit (m89's own figure), at most half; never above what the
-- model already says (a model that saw the wounds keeps its lower figure)
OV.HIT_PCT, OV.HIT_CAP = 0.06, 0.5
function OV.hitDrop(hits)
    local m = OV.HM
    if not m or type(m.hpMax) ~= "number" or m.hpMax <= 0 or type(hits) ~= "number" or hits <= 0 then return end
    local want = m.hpMax * (1 - math.min(OV.HIT_CAP, hits * OV.HIT_PCT))
    if m.hp > want then m.hp = want end
    m.anchor, m.anchorAt = "hits", GetTime()
end
-- m76 SMART Y ON / OFF (the user: "The Smart Y button should be a toggle, OFF by default"): per character in WowCompanionSpellsDB.smartOn;
-- OFF = nothing of Smart Y is armed (no food / drink, no buff, no quest item): Y is Forever's own Inspect out of a fight and its fight spell
-- in one, exactly as before Smart Y. Set from Settings by the gamemenu row's spare cells 6 (on) / 7 (off), absolute (a repeat is harmless)
OV.SMART_ON_COL, OV.SMART_OFF_COL = 6, 7
function OV.smartOn()
    local db = _G.WowCompanionSpellsDB
    local k = whoKey()
    return k ~= nil and type(db) == "table" and type(db.smartOn) == "table" and db.smartOn[k] == true
end
function OV.setSmartOn(on)
    local k = whoKey()
    if not k then return end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.smartOn) ~= "table" then db.smartOn = {} end
    db.smartOn[k] = on and true or nil
    pcall(function() WC.send(WC.encode({ type = "smartyack", v = PV, op = on and "on" or "off", ok = true })) end)
    pcall(OV.smartApply); pcall(OV.qiApply); pcall(emit, true); WC.push()
    if OV.pm and OV.pm.smartChanged then pcall(OV.pm.smartChanged) end   -- m77: Smart Y's party picks follow the switch
    pcall(faceSetup)                                                      -- m87: Y routed (or given back) with the switch
end
-- m190 SIT BY THE FIRE (the user, 2026-11-24: "I want to add a smart y option to sit when the player has the nearby campfire buff"): a
-- row of the list ({ k = "fire" }). Due out of combat while the player wears a campfire's aura (Campfire Nearby / Cozy Fire), stands, and is still and on
-- foot; Y then runs the client's own sit emote command as a secure macro (the router's "sit" kind: the command armed out of combat,
-- never while mounted / swimming / channeling at the press). The game has no "am I sitting" reader, so the seat is OURS to follow
-- (OV.seated): Y's own sit, an eating / drinking aura and the game's own /sit set it; the game's own stand (DoEmote, the sit / stand
-- key), a jump, a move, a cast, a fight, a mount, a taxi, death and a new world end it - post-hooks and events only, nothing of the
-- game's changed. Seated = the row is not due: Y goes on down the list, and with nothing due below it Y is as with no pick (Forever's
-- own Inspect). A wrong guess is harmless either way: a second sit keeps you seated; a stale seat ends at the next move or jump.
-- FIRE-BEGIN (pure: tools/test_smarty_fire.py)
-- the campfire auras by spell id. m197 (the 1531 follow-up; the user on the Thor: "I'm near a campfire and smart y is not triggering",
-- the buff on their bar "Its called "campfire nearby""): WoW Forever's camp buff is Campfire Nearby, spell 1283391 (first: the fire
-- row's picture is its icon); the classic Cozy Fire ids stay - 7353 (the Basic Campfire, +4 Spirit) and 7358 (the Bright Campfire, +8).
-- The id decides; the localized name comes from the id (OV.fireNames)
OV.FIRE_IDS = { 1283391, 7353, 7358 }
-- [auras] = the player's helpful auras ({ id = spell id, nil when the client keeps it hidden; n = name }); [names] = name -> id for
-- OV.FIRE_IDS (the names the ids themselves give: GetSpellInfo) -> the campfire aura's id, nil = none. A readable id decides alone;
-- the name only stands in for an id the client keeps hidden
OV.fireAura = function(auras, names)
    local ids = {}
    for _, id in ipairs(OV.FIRE_IDS) do ids[id] = true end
    for _, a in ipairs(auras or {}) do
        if type(a) == "table" then
            if type(a.id) == "number" then
                if ids[a.id] then return a.id end
            elseif type(a.n) == "string" and type(names) == "table" and names[a.n] then
                return names[a.n]
            end
        end
    end
    return nil
end
-- s = { fire, combat, dead, seated, eating, drinking, mounted, taxi, vehicle, flying, swimming, moving, casting } -> true, or false and
-- the first reason ("no fire" or the flag's name)
OV.FIRE_NOT = { "combat", "dead", "seated", "eating", "drinking", "mounted", "taxi", "vehicle", "flying", "swimming", "moving", "casting" }
OV.fireDue = function(s)
    if type(s) ~= "table" or not s.fire then return false, "no fire" end
    for _, k in ipairs(OV.FIRE_NOT) do if s[k] then return false, k end end
    return true
end
-- the seat: [seated] now, [ev] what happened -> seated after it ("sit" / "eat": seated; "toggle": the game's sit / stand key flips it;
-- "stand" / "move" / "jump" / "cast" / "combat" / "mount" / "dead" / "world": standing; anything else: as it was)
OV.SEAT_UP = { stand = true, move = true, jump = true, cast = true, combat = true, mount = true, dead = true, world = true }
OV.seatNext = function(seated, ev)
    if ev == "sit" or ev == "eat" then return true end
    if ev == "toggle" then return not seated end
    if OV.SEAT_UP[ev] then return false end
    return seated and true or false
end
-- the client's own sit command: the emote table's SIT token, its first command (a localized client's own word), one slash word only;
-- else /sit
OV.sitCmd = function(G, max)
    for i = 1, max or 1000 do
        if G["EMOTE" .. i .. "_TOKEN"] == "SIT" then
            local c = G["EMOTE" .. i .. "_CMD1"]
            if type(c) == "string" and c:match("^/[^%s]+$") then return c end
            break
        end
    end
    return "/sit"
end
-- FIRE-END
OV.seated = false
-- the seat after [ev]; a change out of combat re-arms Y (the row comes or goes)
function OV.seatOn(ev)
    local was = OV.seated
    OV.seated = OV.seatNext(OV.seated, ev)
    if OV.seated ~= was and not inCombat() then OV.smartLater() end
end
-- one smartApply per 0.3 s, however many events (the same gate as OV.smartF's)
function OV.smartLater()
    if OV.smartSoon then return end
    OV.smartSoon = true
    C_Timer.After(0.3, function() OV.smartSoon = nil; pcall(OV.smartApply) end)
end
-- the campfire ids' own names (name -> id, the client's own language), for an aura whose id the client keeps hidden
function OV.fireNames()
    local m = {}
    for _, id in ipairs(OV.FIRE_IDS) do
        local n = TS(function() return OV.sbName(id) end)
        if n and not m[n] then m[n] = id end
    end
    return m
end
-- the player's helpful auras as { id, n } (each read alone through the safe readers: a secret one is left out, never put in a table)
function OV.fireAuras()
    local out = {}
    local ca = type(C_UnitAuras) == "table" and type(C_UnitAuras.GetAuraDataByIndex) == "function"
    for i = 1, 40 do
        local id, n
        if ca then
            local a = T(function() return C_UnitAuras.GetAuraDataByIndex("player", i, "HELPFUL") end)
            if type(a) ~= "table" then break end
            id, n = TN(function() return a.spellId end), TS(function() return a.name end)
        else
            if type(T(function() return (UnitBuff("player", i)) end)) == "nil" then break end
            id, n = TN(function() return (select(10, UnitBuff("player", i))) end), TS(function() return (UnitBuff("player", i)) end)
        end
        out[#out + 1] = { id = id, n = n }
    end
    return out
end
-- the fire row's step now ([state] = smartState's: eating / drinking), nil = not due (OV.fireWhy says why)
function OV.fireStep(state)
    local id = OV.fireAura(OV.fireAuras(), OV.fireNames())
    if state and (state.eating or state.drinking) then OV.seated = OV.seatNext(OV.seated, "eat") end   -- eating / drinking sits you
    local mounted = TB(function() return IsMounted() end) == true
    local taxi = TB(function() return UnitOnTaxi("player") end) == true
    if mounted or taxi then OV.seated = OV.seatNext(OV.seated, "mount") end
    local dead = TB(function() return UnitIsDeadOrGhost("player") end) == true
    if dead then OV.seated = OV.seatNext(OV.seated, "dead") end
    local sp = TN(function() return (GetUnitSpeed("player")) end)
    local s = {
        fire = id ~= nil, combat = inCombat(), dead = dead, seated = OV.seated == true,
        eating = state ~= nil and state.eating == true, drinking = state ~= nil and state.drinking == true,
        mounted = mounted, taxi = taxi,
        vehicle = TB(function() return UnitInVehicle and UnitInVehicle("player") end) == true,
        flying = TB(function() return IsFlying and IsFlying() end) == true,
        swimming = TB(function() return IsSwimming() end) == true,
        moving = (sp ~= nil and sp > 0) or TB(function() return IsPlayerMoving and IsPlayerMoving() end) == true,
        casting = type(T(function() return (UnitCastingInfo("player")) end)) ~= "nil"
            or type(T(function() return (UnitChannelInfo("player")) end)) ~= "nil",
    }
    local ok, why = OV.fireDue(s)
    local w = ok and ("due " .. id) or why
    if w ~= OV.fireWhy and (id ~= nil or (OV.fireWhy ~= nil and OV.fireWhy ~= "no fire")) then
        pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, smartfire = w })) end)    -- near a fire only: why Y sits or not
    end
    OV.fireWhy = w
    if not ok then return nil end
    if not OV.sitText then
        local okc, c = pcall(OV.sitCmd, _G, TN(function() return MAXEMOTEINDEX end) or 1000)
        OV.sitText = okc and c or "/sit"
    end
    local icon = TN(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(id)) or GetSpellTexture(id) end) or 0
    return { val = OV.sitText, typ = "sit", shown = { id = id, n = TS(function() return OV.sbName(id) end) or (id == 1283391 and "Campfire Nearby" or "Cozy Fire"), i = icon, k = "fire" } }
end
-- the game's own sit / stand / jump, heard after the fact (post-hooks: the game's functions run as they always do, nothing changed)
function OV.fireHooks()
    if OV.fireHooked then return end
    OV.fireHooked = true
    pcall(function()
        hooksecurefunc("DoEmote", function(token)
            local t = type(token) == "string" and WC.isPlain(token) and token:upper() or nil
            if t == "SIT" then OV.seatOn("sit") elseif t == "STAND" then OV.seatOn("stand") end
        end)
    end)
    pcall(function() hooksecurefunc("SitStandOrDescendStart", function() OV.seatOn("toggle") end) end)
    pcall(function() hooksecurefunc("JumpOrAscendStart", function() OV.seatOn("jump") end) end)
end
pcall(OV.fireHooks)
-- the events that move the seat or change what the row needs (the player's own casts only); re-armed out of combat only, and only
-- while the fire row is on the list (smartApply itself waits for a fight's end)
OV.FIRE_EV = { PLAYER_STARTED_MOVING = "move", PLAYER_REGEN_DISABLED = "combat", UNIT_SPELLCAST_START = "cast",
               UNIT_SPELLCAST_CHANNEL_START = "cast", UNIT_SPELLCAST_SUCCEEDED = "cast", PLAYER_MOUNT_DISPLAY_CHANGED = "mount",
               PLAYER_CONTROL_LOST = "mount", PLAYER_DEAD = "dead", PLAYER_ENTERING_WORLD = "world" }
OV.fireF = CreateFrame("Frame")
for _, e in ipairs({ "UNIT_SPELLCAST_START", "UNIT_SPELLCAST_STOP", "UNIT_SPELLCAST_CHANNEL_START", "UNIT_SPELLCAST_CHANNEL_STOP",
                     "UNIT_SPELLCAST_SUCCEEDED", "UNIT_SPELLCAST_INTERRUPTED", "UNIT_SPELLCAST_FAILED" }) do
    pcall(function()
        if OV.fireF.RegisterUnitEvent then OV.fireF:RegisterUnitEvent(e, "player") else OV.fireF:RegisterEvent(e) end
    end)
end
for _, e in ipairs({ "PLAYER_STARTED_MOVING", "PLAYER_STOPPED_MOVING", "PLAYER_MOUNT_DISPLAY_CHANGED", "PLAYER_CONTROL_LOST",
                     "PLAYER_CONTROL_GAINED", "PLAYER_DEAD", "PLAYER_ALIVE", "PLAYER_UNGHOST", "PLAYER_REGEN_DISABLED",
                     "PLAYER_ENTERING_WORLD" }) do
    pcall(function() OV.fireF:RegisterEvent(e) end)
end
OV.fireF:SetScript("OnEvent", function(_, e, unit)
    if e:sub(1, 15) == "UNIT_SPELLCAST_" and unit ~= "player" then return end
    local ev = OV.FIRE_EV[e]
    if ev then OV.seated = OV.seatNext(OV.seated, ev) end
    if inCombat() or not OV.sbHas(OV.sbdb().rows, "fire") then return end
    OV.smartLater()
end)
-- m190 END
-- m210 SMART Y'S PET ROWS (the user, a hunter, 2026-11-30: "I dont see the revive pet in my smart y list, I also want the call pet to
-- be an option if my pet is alive and not summoned"). Revive Pet was never on the list: the list's spells are the SELF-BUFFS
-- (OV.SB_IDS, by aura), and Revive Pet is no buff. Now two kind rows like Sit by the fire: "revive" (due when the pet is dead: its unit
-- dead, or gone after it was seen dead - Party mode's m150 record, PM.petDied) and "callpet" (due when no pet is out, not dead, and this
-- character has had one out: dismissed, or left behind by a flight). A Hunter's only (OV.PET_SPELLS); out of combat, the player alive,
-- not mounted / on a taxi / in a vehicle, not eating or drinking (Y would stand you up). Y casts the spell by its name with no unit.
-- PET-BEGIN (pure: tools/test_smarty_pets.py)
-- the classes with pet rows and their spells (the ids this client's Smart Res already uses: Revive Pet 982; Call Pet 883). Default the
-- Hunter only: a Warlock's demons are summoned (a reagent, a long cast), never "called back"
OV.PET_SPELLS = { HUNTER = { revive = 982, call = 883 } }
OV.PET_NOT = { "combat", "dead", "ghost", "mounted", "taxi", "vehicle", "eating", "drinking" }
-- s = { cls, combat, dead, ghost, mounted, taxi, vehicle, eating, drinking, out (a pet unit), petDead (that unit dead), died (seen dead,
-- no unit since), seen (this character has had a pet out), revive / call (the spell known) } -> "revive" / "callpet", or nil and why
OV.petDue = function(s)
    if type(s) ~= "table" or not (s.cls and OV.PET_SPELLS[s.cls]) then return nil, "no pet class" end
    for _, k in ipairs(OV.PET_NOT) do if s[k] then return nil, k end end
    if s.out and not s.petDead then return nil, "pet out" end
    if (s.out and s.petDead) or (not s.out and s.died) then
        if s.revive then return "revive" end
        return nil, "no revive"                                         -- never Call Pet on a dead pet (the game: "your pet is dead")
    end
    if not s.seen or s.none then return nil, "no pet" end            -- m211: the game said "no pet": until a pet is seen out
    if not s.call then return nil, "no call" end
    return "callpet"
end
-- m211: the game's error is its "no pet" one: [id] = the error's string id (GetGameMessageInfo, a plain name), else [msg] = its text
-- compared with the client's OWN text for those ids ([G] = the globals; never our own English words)
OV.PET_NOPET = { "SPELL_FAILED_NO_PET" }
-- m215: the same test for any list of the game's error ids
OV.petErrIs = function(list, id, msg, G)
    for _, k in ipairs(list or {}) do
        if id == k then return true end
        if type(msg) == "string" and type(G) == "table" and type(G[k]) == "string" and msg == G[k] then return true end
    end
    return false
end
OV.petNoPetErr = function(id, msg, G) return OV.petErrIs(OV.PET_NOPET, id, msg, G) end
-- m215 CALL PET FIRST (the user on test build 1550, 2026-12-01: "revive pet gets an error when I log in and my pet hasnet been called
-- yet (even if it is in fact dead) call pet should be able to happen first, an then if my pet truely is dead it will let me revive it
-- afterwards"). Was: "dead" came from Party mode's m151 record (WowCompanionSpellsDB.petDeadBy, kept across a login and a /reload, and
-- also set by a guess: a pet that left in a fight) and "no pet" from m211's petNoneBy (kept the same), so after a login with no pet out
-- Y offered Revive Pet, the game refused it, and its "no pet" answer then held Call Pet off for good. Now Smart Y's own belief
-- (OV.petMind) lives for this session only (a login or a /reload starts it empty: Call Pet first) and moves only on what the game says:
--   "unit" [a] a pet unit out, [b] that unit dead: a dead unit -> dead; a live one -> neither dead nor "no pet"; no unit -> unchanged
--   "dead"     the game's "your pet is dead" answer (Call Pet on a dead pet): dead
--   "nopet"    the game's "no pet" answer; [b] = Y's pick then: after Revive Pet the belief was wrong (not dead: Call Pet next), else
--              this character has no pet (Call Pet held until a live pet is seen)
--   "notdead"  the game's "not dead" answer (Revive Pet on a pet that is not dead): not dead
-- [m] = { dead, none } (nil = a fresh session) -> the same table
OV.PET_DEADERR = { "ERR_PET_SPELL_DEAD", "PETTAME_DEAD" }
OV.PET_NOTDEAD = { "SPELL_FAILED_TARGET_NOT_DEAD" }
OV.petMind = function(m, ev, a, b)
    if type(m) ~= "table" then m = {} end
    if ev == "unit" then
        if a and b then m.dead = true; m.none = nil elseif a then m.dead = nil; m.none = nil end
    elseif ev == "dead" then
        m.dead = true; m.none = nil
    elseif ev == "nopet" then
        if b == "revive" then m.dead = nil else m.none = true end
    elseif ev == "notdead" then
        m.dead = nil
    end
    return m
end
-- the game's error [id] / [msg] ([G] the globals) -> "dead" / "nopet" / "notdead", else nil
OV.petErrKind = function(id, msg, G)
    if OV.petErrIs(OV.PET_DEADERR, id, msg, G) then return "dead" end
    if OV.petErrIs(OV.PET_NOPET, id, msg, G) then return "nopet" end
    if OV.petErrIs(OV.PET_NOTDEAD, id, msg, G) then return "notdead" end
    return nil
end
-- PET-END
-- the character's class token (plain), nil = not known yet
function OV.petClass()
    return TS(function() return (select(2, UnitClass("player"))) end)
end
-- "this character has had a pet out": kept per character (WowCompanionSpellsDB.petSeenBy[name-realm]); set when a live pet is seen
function OV.petSeen(set)
    local k = whoKey()
    if not k then return false end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.petSeenBy) ~= "table" then db.petSeenBy = {} end
    if set then db.petSeenBy[k] = true end
    return db.petSeenBy[k] == true
end
-- m215: Smart Y's pet belief for THIS session only (OV.petMind's; a login or a /reload starts it empty). m211's stored "no pet"
-- (WowCompanionSpellsDB.petNoneBy) is no longer read; an old one is dropped (a stale one from build 1548-1550 held Call Pet off)
OV.petM = {}
function OV.petNoneDrop()
    if OV.petNoneDropped then return end
    OV.petNoneDropped = true
    if type(_G.WowCompanionSpellsDB) == "table" then _G.WowCompanionSpellsDB.petNoneBy = nil end
end
-- the pet unit now, plainly (a secret answer = not known) -> out, dead; fed to the belief
function OV.petLook()
    local out = TB(function() return UnitExists("pet") end) == true
    local dead = out and TB(function() return UnitIsDead("pet") end) == true
    local was = OV.petMindKey(OV.petM)
    OV.petM = OV.petMind(OV.petM, "unit", out, dead)
    if was ~= OV.petMindKey(OV.petM) then OV.petChanged() end
    return out, dead
end
-- the belief as a short key (to see a change)
function OV.petMindKey(m) return ((m and m.dead) and "d" or "") .. ((m and m.none) and "n" or "") end
-- m215: the belief moved: Party mode's pet tile follows (its cell re-armed out of combat - PM.resArm waits for a fight's end by
-- itself - and its entry re-sent); Smart Y looks again on its own events
function OV.petChanged()
    local pm = OV.pm
    if not pm then return end
    if pm.resArm then pcall(pm.resArm) end
    if pm.changed then pcall(pm.changed, "pet") end
end
-- a spell this character knows (the book's, by name: any rank) -> its name, else nil
function OV.petKnown(id)
    local n = OV.sbName(id)
    if not n then return nil end
    local ok, list = pcall(function() return type(WC.spellsBindableList) == "function" and WC.spellsBindableList() or {} end)
    for _, e in ipairs(ok and list or {}) do if e.id and OV.sbName(e.id) == n then return n end end
    return nil
end
-- the pet rows' steps now ([state] = smartState's: eating / drinking) -> { revive = step } / { callpet = step } / {} (reads only)
function OV.petStep(state)
    local cls = OV.petClass()
    local sp = cls and OV.PET_SPELLS[cls]
    if not sp then return {} end
    local pm = OV.pm
    if pm and pm.petDiedLoad then pcall(pm.petDiedLoad) end
    OV.petNoneDrop()
    local out, petDead = OV.petLook()
    if out and not petDead then OV.petSeen(true) end
    local rn, cn = OV.petKnown(sp.revive), OV.petKnown(sp.call)
    local s = {
        cls = cls, combat = inCombat(), out = out, petDead = petDead,
        -- m215: dead only as the game said it THIS session (OV.petM), never Party mode's kept record (m151's, a login's / a guess's)
        died = (not out) and OV.petM.dead == true,
        seen = OV.petSeen(false) or (pm ~= nil and (pm.petLast ~= nil or pm.petDied == true)),
        none = OV.petM.none == true,                                    -- m211 / m215: the game said "no pet" (this session)
        revive = rn ~= nil, call = cn ~= nil,
        dead = TB(function() return UnitIsDead("player") end) == true,
        ghost = TB(function() return UnitIsGhost("player") end) == true,
        mounted = TB(function() return IsMounted() end) == true,
        taxi = TB(function() return UnitOnTaxi("player") end) == true,
        vehicle = TB(function() return UnitInVehicle and UnitInVehicle("player") end) == true,
        eating = state ~= nil and state.eating == true, drinking = state ~= nil and state.drinking == true,
    }
    local k, why = OV.petDue(s)
    if (k or why) ~= OV.petWhy then
        pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, smartpet = k or why })) end)
    end
    OV.petWhy = k or why
    if not k then return {} end
    local id = k == "revive" and sp.revive or sp.call
    local n = k == "revive" and rn or cn
    local icon = TN(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(id)) or GetSpellTexture(id) end) or 0
    return { [k] = { val = n, typ = "pet", shown = { id = id, n = n, i = icon, k = k } } }
end
-- m211 NO PET (the user's pick, 2026-11-30: "stop on the 'no pet' error"): the game's own red error line, heard after it is shown
-- (UI_ERROR_MESSAGE; its id through GetGameMessageInfo, else its text against the client's own SPELL_FAILED_NO_PET) - a Hunter only.
-- It marks this character "no pet" (m215: OV.petM.none, this session only): Call Pet is not due until a live pet is seen out. Read only.
-- m215: also the game's "your pet is dead" (Call Pet on a dead pet: Revive Pet next) and, after Y's Revive Pet, its "no pet" / "not
-- dead" (the dead belief was wrong: Call Pet next) - OV.petMind. The button itself changes only in smartApply, out of combat.
OV.petErrF = CreateFrame("Frame")
pcall(function() OV.petErrF:RegisterEvent("UI_ERROR_MESSAGE") end)
OV.petErrF:SetScript("OnEvent", function(_, _, etype, msg)
    local cls = OV.petClass()
    if not (cls and OV.PET_ROWS and OV.PET_ROWS[cls]) then return end
    local id = TS(function() return (GetGameMessageInfo(etype)) end)
    local m = (type(msg) == "string" and WC.isPlain(msg)) and msg or nil
    local kind = OV.petErrKind(id, m, _G)
    if not kind then return end
    -- m215: while the belief says dead, the next pet cast (Y's or the Party tile's) is Revive Pet
    local last = OV.petM.dead and "revive" or OV.petWhy
    if kind == "notdead" and last ~= "revive" then return end          -- someone else's "not dead" (a resurrection): not the pet's
    local was = OV.petMindKey(OV.petM)
    OV.petM = OV.petMind(OV.petM, kind, nil, last)
    if was == OV.petMindKey(OV.petM) then return end
    pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, smartpet = kind .. " (the game)" })) end)
    OV.petChanged()                                                     -- m215: Party mode's pet tile too
    if not inCombat() then OV.smartLater() end
end)
-- m211 END
-- m210 END
function OV.smartApply()
    if inCombat() then OV.smartPending = true; return end
    OV.smartPending = nil
    local state = OV.smartState()
    -- m127 THE ORDERED LIST (the user, 2026-11-11): Food, Water, Manners and the buff rows in the player's own order, walked top to
    -- bottom (OV.smartWalk); m62's fixed "food and water first" and m78's fixed "Manners last" are now just the default order
    local rows = OV.sbdb().rows
    local due = {}
    local function item(it, k) return it and { val = "item:" .. it.id, typ = "item", ik = it.kind, shown = { id = it.id, n = it.name, i = it.icon, k = k } } or nil end
    due.food, due.drink = item(OV.smartPickKind(state, "food"), "food"), item(OV.smartPickKind(state, "drink"), "drink")
    local okb, bv, bt, be = pcall(OV.sbStep)                              -- the OR cells kept current either way
    if okb and bv then
        due.buffAt = OV.sbAt
        due.buff = { val = bv, typ = bt, cost = OV.sbCost(bt, be), shown = { id = be.id, n = be.n, i = be.i, k = bt == "or" and "or" or "buff" } }
    end
    -- m78 MANNERS (the user: "add this addon to the default smart Y stack"): its row in the list; m127: only ever a buff for ANOTHER
    -- player (OV.mannersArmed's filter: never you, never a bare /use, never a tracking spell)
    if OV.sbHas(rows, "manners") then
        local ms, mw = OV.mannersArmed()
        if ms then due.manners = { val = "manners", typ = "manners", shown = { id = 0, n = mw and (ms .. " on " .. mw) or ms, i = OV.mannersIcon(ms), k = "manners" } } end
    end
    -- m190 SIT BY THE FIRE: its row's step (OV.fireStep: a campfire's aura, standing, still and on foot)
    if OV.sbHas(rows, "fire") then
        local okf, fs = pcall(function() return OV.fireStep(state) end)
        if okf and fs then due.fire = fs end
    end
    -- m210 SMART Y'S PET ROWS: Revive Pet / Call Pet when their rows are on the list (a Hunter's)
    if OV.sbHas(rows, "revive") or OV.sbHas(rows, "callpet") then
        local okp, ps = pcall(function() return OV.petStep(state) end)
        if okp and type(ps) == "table" then
            for k, st in pairs(ps) do if OV.sbHas(rows, k) then due[k] = st end end
        end
    end
    local st, sk = OV.smartWalk(rows, due, OV.smartMana())
    -- m128 (review of m127): the why line and the model's eating / drinking rate from the step the walk CHOSE (m70's rate per kind)
    OV.smartEat = OV.smartEatFrom(OV.smartEat, st)
    pcall(OV.smartSayWhy, state, OV.smartWhyPick(st, sk))
    local val, typ = st and st.val or nil, st and st.typ or nil
    OV.smarty = st and st.shown or nil
    if not OV.smartOn() then val, typ, OV.smarty = nil, nil, nil end    -- m76: off = nothing armed, Y as before Smart Y
    pcall(OV.mannersLook)
    local b = face.buttons[6]
    if b then pcall(b.SetAttribute, b, "wc-smarty", val); pcall(b.SetAttribute, b, "wc-smarty-t", typ) end
    OV.smartTyp = typ
    -- m93 / m99 (the user, 2026-11-07: Y "casts my first spell, in this case earthbound weapon, when I dont even require it"): the
    -- fight-time buff = the first buff of the list that is MISSING now (the real auras and the weapon's enchant); every one up = none,
    -- and Y in the fight stays what it shows
    local cb = nil
    if OV.smartOn() then
        local okc, r2, m2 = pcall(function()
            local _, byName = OV.sbKnown()
            local mh = T(function() return (GetWeaponEnchantInfo()) end) == true
            return OV.sbFirst(OV.sbdb().rows, byName, OV.sbName, OV.sbAuras(), mh)
        end)
        if okc and r2 and type(m2) == "table" and m2[1] and type(m2[1].n) == "string" then cb = m2[1].n end
    end
    OV.combatBuff = cb
    if b then pcall(b.SetAttribute, b, "wc-smarty-cb", cb) end
    local hasTarget = T(function() return UnitExists("target") end) == true
    local shown = (OV.smarty and not hasTarget) and (OV.smarty.k .. tostring(OV.smarty.id) .. (OV.smarty.k == "manners" and OV.smarty.n or "")) or nil
    OV.smartyShown = shown and OV.smarty or nil
    if val ~= OV.smartVal or shown ~= OV.smartShownId then
        if val ~= OV.smartVal then
            pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, smarty = OV.smarty and (OV.smarty.k .. " " .. tostring(OV.smarty.id)) or "off" })) end)
        end
        OV.smartVal, OV.smartShownId = val, shown
        pcall(emit, true); WC.push()
    end
end
OV.smartF = CreateFrame("Frame")
-- fb1 (fix/addon-frame-budget): the unit events for the player (and the pet's health) only (RegisterUnitEvent; a client that refuses
-- it gets the plain registration, the handler below filters as before): every party member's and nameplate's health / power / auras
-- no longer reach this handler
OV.SMART_UNITS = { UNIT_HEALTH = { "player", "pet" }, UNIT_MAXHEALTH = { "player" }, UNIT_POWER_UPDATE = { "player" },
                   UNIT_MAXPOWER = { "player" }, UNIT_AURA = { "player" }, UNIT_PET = { "player" } }
for _, e in ipairs({ "BAG_UPDATE_DELAYED", "UNIT_HEALTH", "UNIT_MAXHEALTH", "UNIT_POWER_UPDATE", "UNIT_MAXPOWER", "UNIT_AURA",
                     "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "PLAYER_TARGET_CHANGED", "PLAYER_LEVEL_UP",
                     "PLAYER_ENTERING_WORLD", "GET_ITEM_INFO_RECEIVED", "UNIT_PET", "PLAYER_MOUNT_DISPLAY_CHANGED" }) do
    pcall(function()
        local u = OV.SMART_UNITS[e]
        if u and type(OV.smartF.RegisterUnitEvent) == "function" and OV.smartF:RegisterUnitEvent(e, u[1], u[2]) ~= false then return end
        OV.smartF:RegisterEvent(e)
    end)
end
OV.smartF:SetScript("OnEvent", function(_, e, unit)
    -- m210: the pet's own health too (its death and its revival move the pet rows); UNIT_PET for the player's pet only
    if (e == "UNIT_HEALTH" or e == "UNIT_MAXHEALTH" or e == "UNIT_POWER_UPDATE" or e == "UNIT_MAXPOWER" or e == "UNIT_AURA")
       and unit ~= "player" and not (e == "UNIT_HEALTH" and unit == "pet") then return end
    if e == "UNIT_PET" and unit ~= "player" then return end
    -- fb1: Smart Y off: the player's own health / power ticks choose nothing (no food, no drink is armed), so they start no pass
    if unit == "player" and (e == "UNIT_HEALTH" or e == "UNIT_MAXHEALTH" or e == "UNIT_POWER_UPDATE" or e == "UNIT_MAXPOWER")
       and not OV.smartOn() then return end
    -- m215: the pet seen dead (or alive) when it happens, in a fight too (read only: the button waits for smartApply out of combat)
    if (e == "UNIT_HEALTH" and unit == "pet") or e == "UNIT_PET" then pcall(OV.petLook) end
    -- m90: a fight's hits (OV.fightHits, counted by the model's UNIT_COMBAT) decide the food after it
    if e == "PLAYER_REGEN_DISABLED" then OV.fightHits = 0; return end   -- the snippet's [combat] keeps Y as it is in a fight
    if e == "PLAYER_REGEN_ENABLED" and (OV.fightHits or 0) > 0 then
        pcall(OV.hitDrop, OV.fightHits); OV.fightHits = 0                  -- m126: once, into the model; its regen does the rest
    end
    if OV.smartSoon then return end                                     -- one pass per 0.3 s, however many events
    OV.smartSoon = true
    C_Timer.After(0.3, function() OV.smartSoon = nil; pcall(OV.smartApply) end)
end)
-- m127 TRACKING NEVER ON Y (the user, 2026-11-11: "I dont think that I want to have the tracking abilities to be selectable here"): the
-- tracking spells by name (any rank): the game's tracking ids (Find Herbs / Minerals / Treasure / Fish, Sense Undead / Demons, every
-- Track ..., Find ...), and whatever the minimap's own tracking list names (C_Minimap.GetTrackingInfo(i) read until it answers
-- nothing, 40 at most: this build has no count getter; a table or several values; a secret name = nothing). Built at login and on
-- SPELLS_CHANGED / MINIMAP_UPDATE_TRACKING. Used wherever a spell could reach Smart Y: Manners' pick and press, the Add list, the add
-- itself, and Party mode's chooser / add (defensive: none offers one today).
OV.TRACK_IDS = { 2383, 8387, 2580, 8388, 2481, 1494, 19883, 5225, 19884, 19885, 19880, 19878, 19882, 19879, 5502, 5500, 43308 }
-- TRACK-BEGIN (pure: tools/test_smarty.py) a name without its rank, lower case; the set from [ids] by [nameOf] and the list [info](i)
-- (-> a name, false = an entry with no plain name, nil = the end)
OV.trackBase = function(n)
    if type(n) ~= "string" then return nil end
    n = n:gsub("%s*%(.-%)%s*$", ""):gsub("^%s+", ""):gsub("%s+$", "")
    return n ~= "" and n:lower() or nil
end
OV.trackBuild = function(ids, nameOf, info)
    local set = {}
    for _, id in ipairs(ids or {}) do local b = OV.trackBase(nameOf(id)); if b then set[b] = true end end
    if info then
        for i = 1, 40 do
            local n = info(i)
            if n == nil then break end
            local b = n and OV.trackBase(n)
            if b then set[b] = true end
        end
    end
    return set
end
OV.isTracking = function(name)
    local b = OV.trackBase(name)
    if not b then return false end
    if not OV.trackSet then pcall(OV.trackRebuild) end
    return (OV.trackSet or {})[b] == true
end
-- TRACK-END
function OV.trackInfo(i)
    local f = (type(C_Minimap) == "table" and C_Minimap.GetTrackingInfo) or _G.GetTrackingInfo
    if type(f) ~= "function" then return nil end
    local ok, a = CALL(f, i)
    if not ok or type(a) == "nil" then return nil end
    local n = a
    if type(a) == "table" then local okn, v = CALL(function() return a.name end); n = okn and v or nil end
    if type(n) == "string" and WC.isPlain(n) then return n end
    return false
end
function OV.trackRebuild() OV.trackSet = OV.trackBuild(OV.TRACK_IDS, OV.sbName, OV.trackInfo) end
OV.trackF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_LOGIN", "SPELLS_CHANGED", "MINIMAP_UPDATE_TRACKING" }) do pcall(function() OV.trackF:RegisterEvent(e) end) end
OV.trackF:SetScript("OnEvent", function() pcall(OV.trackRebuild) end)
-- m78 MANNERS ON SMART Y (the user: "I want to add this addon to the default smart Y stack", Manners by Sacha, MIT, an optional
-- download in Settings > Add-ons; picks: after your own food / water and buffs, its prompt hidden while Smart Y is on). Manners decides
-- who and what (its own scan, never-list, cooldowns, speech); its prompt is the secure button MannersPrompt, armed out of combat with a
-- macro. Y cannot /click it (the client refuses a macro that clicks a macro button) and a "click" delegate would fire on the wrong edge
-- (its pressAndHoldAction), so a Y press does what a press of the prompt does: Manners' PreClick (it arms), its macrotext copied onto
-- Y for this press ("wc-manners-text"), Manners' PostClick (its ledger, its hand-back). Out of combat only, like all of Smart Y. Nothing
-- of Manners is changed but its prompt's alpha and mouse while Smart Y is on (hidden: Y is the way in); its binding, bar macro and
-- options stay its own. No Manners installed: nothing here runs.
-- MANNERS-READ-BEGIN (pure: tools/test_smarty.py) the prompt's macrotext -> the spell (or item use), the player it targets; nil = nothing
OV.mannersRead = function(text)
    if type(text) ~= "string" or text == "" then return nil end
    local spell = text:match("/cast%s+([^\n]+)") or text:match("/use%s+([^\n]+)")
    if not spell then return nil end
    spell = spell:gsub("^%[[^%]]*%]%s*", ""):gsub("%s+$", "")
    if spell == "" then return nil end
    local who = text:match("/target%s+([^\n]+)")
    if who then who = who:gsub("%s+$", ""); if who == "" then who = nil end end
    return spell, who
end
-- m127 OTHER PLAYERS ONLY (the user, 2026-11-11, Track Humanoids on Y: "I dont think that I want to have the tracking abilities to be
-- selectable here"; their pick: Manners as its own row that only ever buffs OTHER players). Manners also reminds you of your OWN buffs
-- and tracking ("/target <you>" + "/cast Track Humanoids", its "self" strategy; a scroll is a bare "/use item:<id>"): your own come only
-- from your rows. -> the spell and the player as mannersRead, or nil when the lines target you (the name before any "-" / space, any
-- case; "[@player]" too), are a bare /use with no /target, or cast a tracking spell on ANY /cast line. [me] = UnitName("player"),
-- [isTracking](name) = OV.isTracking. A /cast with no /target (Manners' group-buff "selfcast") is kept: it buffs the party.
OV.mannersBase = function(n)
    if type(n) ~= "string" then return nil end
    local b = n:match("^%s*([^%-%s]+)")
    return b and b:lower() or nil
end
OV.mannersOk = function(text, me, isTracking)
    local spell, who = OV.mannersRead(text)
    if not spell then return nil end
    for line in text:gmatch("[^\n]+") do
        local c = line:match("^%s*/cast%s+(.+)$")
        if c then
            if c:find("^%[[^%]]*@player") or c:find("^%[[^%]]*target=player") then return nil end
            c = c:gsub("^%[[^%]]*%]%s*", ""):gsub("%s+$", "")
            if isTracking and isTracking(c) then return nil end
        end
    end
    if isTracking and isTracking(spell) then return nil end
    if not who then
        if not text:find("/cast%s") then return nil end                 -- a bare /use: your own item
        return spell, nil
    end
    local wb, mb = OV.mannersBase(who), OV.mannersBase(me)
    if wb == "player" or (mb and wb == mb) then return nil end
    return spell, who
end
-- MANNERS-READ-END
function OV.mannersLater()
    if OV.smartSoon then return end
    OV.smartSoon = true
    C_Timer.After(0.3, function() OV.smartSoon = nil; pcall(OV.smartApply) end)
end
-- once per session: Smart Y hears the prompt arm, show and hide; Manners' own alpha is remembered (it fades the prompt itself)
function OV.mannersHook(mp)
    if OV.mannersHooked then return end
    OV.mannersHooked = true
    hooksecurefunc(mp, "SetAttribute", function(_, k) if k == "macrotext" or k == "type" then OV.mannersLater() end end)
    mp:HookScript("OnShow", OV.mannersLater)
    mp:HookScript("OnHide", OV.mannersLater)
    hooksecurefunc(mp, "SetAlpha", function(self, a)
        if OV.mannersOwnAlpha then return end
        OV.mannersAlpha = a
        if OV.mannersHidden and a ~= 0 then OV.mannersOwnAlpha = true; pcall(self.SetAlpha, self, 0); OV.mannersOwnAlpha = nil end
    end)
end
-- the prompt hidden while Smart Y is on (Y is the way in), Manners' own look while it is off; its mouse follows, out of combat
function OV.mannersLook()
    local mp = _G.MannersPrompt
    if not mp then return end
    pcall(OV.mannersHook, mp)
    -- m85 (the user, 2026-11-04: "when smart Y is off it has some ugly UI in the top screen ... that should be hidden"): always hidden
    -- while DS Forever runs; Y with Smart Y on is the way in, Manners' own key binding still works with it off
    local hide = true
    if hide == OV.mannersHidden and (inCombat() or OV.mannersMouse == not hide) then return end
    OV.mannersHidden = hide
    OV.mannersOwnAlpha = true
    pcall(mp.SetAlpha, mp, hide and 0 or (OV.mannersAlpha or 1))
    OV.mannersOwnAlpha = nil
    if not inCombat() and pcall(mp.EnableMouse, mp, not hide) then OV.mannersMouse = not hide end
end
-- m209 MANNERS' MODULE CHOOSER PUT AWAY (the user on test 1545, 2026-11-29: "After updating manners there is a top screen window that is
-- popping up"; "I went in combat and it went away. I think it happened with a new install"). Manners 1.12.5 and later (Modules.lua, the
-- "1.12.5 is the one release that explains the new default-on folders" block) open the options window, MannersOptions (Options/Window/
-- Window.lua UI.Build, a plain HIGH-strata frame in UISpecialFrames), on its Modules page once per profile, 1 s after
-- PLAYER_ENTERING_WORLD: a new install, and every player coming from 1.11. Manners writes its own marker (profile.moduleWelcome1125)
-- as it presents it, so it comes once; on the Thor that once covers the top screen. While the window is up BECAUSE of that chooser
-- (MannersAPI:ModuleWelcomeOpen(), its public API), out of combat, it is closed the way its own Done / Esc close it: Manners'
-- DismissModuleWelcome() (its own marker, already written), then Hide on the plain window. Nothing of MannersDB is written by us, no
-- protected frame is touched, and a window the player opened (/manners, its minimap menu) is never closed.
-- MANNERS-WELCOME-BEGIN (pure: tools/test_manners_welcome.py) true = the chooser's window was put away now
function OV.mannersWelcome(api, win, fight)
    if fight or type(api) ~= "table" or type(win) ~= "table" then return false end
    if type(api.ModuleWelcomeOpen) ~= "function" then return false end
    local okW, open = pcall(api.ModuleWelcomeOpen, api)
    if not okW or open ~= true then return false end
    local okS, shown = pcall(function() return win:IsShown() end)
    if not okS or shown ~= true then return false end
    local okP, prot = pcall(function() return win.IsProtected and win:IsProtected() end)
    if not okP or prot then return false end
    if type(api.DismissModuleWelcome) == "function" then pcall(api.DismissModuleWelcome, api) end
    pcall(win.Hide, win)
    return true
end
-- MANNERS-WELCOME-END
-- once per session: after the chooser's one showing is put away, a later window is the player's own (/manners), never closed
function OV.mannersWelcomeTick()
    if OV.mannersWelcomeDone then return end
    local api, win = _G.MannersAPI, _G.MannersOptions
    if not (api and win) then return end
    if not OV.mannersWinHooked and type(win.HookScript) == "function" then
        OV.mannersWinHooked = true
        -- the chooser opens it a second after the login: put away right after its own show (the next frame: Manners marks the
        -- chooser presented once its open returns, so its Dismiss takes), not up to a second later
        pcall(win.HookScript, win, "OnShow", function()
            if type(C_Timer) == "table" and type(C_Timer.After) == "function" then C_Timer.After(0, function() pcall(OV.mannersWelcomeTick) end) end
        end)
    end
    local ok, away = pcall(OV.mannersWelcome, api, win, inCombat())
    if ok and away then OV.mannersWelcomeDone = true end
end
if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
    C_Timer.NewTicker(1, function() pcall(OV.mannersWelcomeTick) end)
end
-- what the prompt would cast now: the spell and the player (nil = nobody to buff, no Manners)
function OV.mannersArmed()
    local mp = _G.MannersPrompt
    if not mp then return nil end
    pcall(OV.mannersHook, mp)
    if T(function() return mp:IsShown() end) ~= true then return nil end
    if T(function() return mp:GetAttribute("type") end) ~= "macro" then return nil end
    return OV.mannersOk(T(function() return mp:GetAttribute("macrotext") end), OV.myName(), OV.isTracking)   -- m127: others only
end
function OV.myName()
    local n = T(function() return (UnitName("player")) end)
    return (type(n) == "string" and WC.isPlain(n)) and n or nil
end
-- m127: Manners is loaded (its prompt, else the game's add-on list); its row shows only then
function OV.mannersOn()
    if _G.MannersPrompt then return true end
    local f = (C_AddOns and C_AddOns.IsAddOnLoaded) or _G.IsAddOnLoaded
    return type(f) == "function" and T(function() return (f("Manners")) end) == true
end
function OV.mannersIcon(spell)
    local n = type(spell) == "string" and spell:gsub("%s*%(.-%)$", "") or nil
    if not n then return 0 end
    return T(function() return C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(n) end)
        or T(function() return GetSpellTexture and GetSpellTexture(n) end) or 0
end
-- Y's PreClick (key-down, before the secure snippet): a Manners press gets Manners' own PreClick, then its lines for this press
function OV.mannersPre(b)
    OV.mannersPressed = nil
    if inCombat() then return end
    local mp = _G.MannersPrompt
    if b:GetAttribute("wc-smarty-t") ~= "manners" or not mp then b:SetAttribute("wc-manners-text", nil); return end
    -- the snippet's own gate (a target or a soft-interact target: Y is not Smart Y's), so Manners hears only its own presses
    if T(function() return UnitExists("target") end) == true
        or (SecureCmdOptionParse and SecureCmdOptionParse("[@softinteract,exists] 1") == "1") then
        b:SetAttribute("wc-manners-text", nil); return
    end
    -- m107 (the game's taint log, 2026-11-08: the buff frame and the gamepad binding stack read values WowCompanionSpells wrote,
    -- then SetPreferredGamepadInteractTarget was forbidden): Manners' own PreClick, run from here, ran ALL of Manners' code as ours
    -- (its buff scan, its prompt, its binding). It is never run now: only the prompt Manners has armed by itself is read
    local mt = mp:IsShown() and mp:GetAttribute("type") == "macro" and mp:GetAttribute("macrotext") or nil
    -- m127 (the verified report: the prompt re-arms on its own clock, so what mannersArmed approved 0.3 s ago is not what is copied
    -- now): the SAME filter at press time - you, a bare /use or a tracking spell = no lines, Y casts nothing
    if mt and not OV.mannersOk(mt, OV.myName(), OV.isTracking) then mt = nil end
    b:SetAttribute("wc-manners-text", mt)
    OV.mannersPressed = mt ~= nil
end
-- Y's PostClick: Manners' own, for the press it armed (its ledger, its hand-back); then Smart Y looks again
function OV.mannersPost(b)
    if not OV.mannersPressed then return end
    OV.mannersPressed = nil
    -- m107: Manners' own PostClick is not run from here either (see mannersPre); Smart Y looks again
    OV.mannersLater()
end
-- m62 SMART BUFFS (the user: "this setting will need its own section in the settings so taht I can also layer in smart buffs. I ant to
-- basically be able to set a buff priority following water and food ... logic rows, with the bottom row being an Add button ... on a
-- single row I need to be able to add an "or" which would basically open a radial menu for those selected buffs and as long as one is
-- up out of combat that line of logic is satisfied"; picks: an OR row with none up opens a radial to choose, food / water fixed at the
-- top, yourself only). Per character (name-realm): WowCompanionSpellsDB.smartBuffs[who].rows = { { ids = { spell id, ... } }, ... },
-- in priority order. Y (the same gate as Smart Y's food: out of combat, nothing targeted, nothing to interact with) acts on the FIRST
-- unsatisfied row after food and water: one buff -> cast it on yourself; an OR row with none up -> /click WowCompanionPadSmartyOr (Hub's
-- barcmd "smartor": the app opens its wheel of the row's buffs; a pick taps that buff's cast cell on the "gamemenu" row). A buff is up
-- when an aura of its name is on the player; a weapon imbue when the main hand has a temporary enchant (GetWeaponEnchantInfo: the game
-- does not say which). The list offered: the character's own learned self-buffs from SB_IDS, by name (any rank), cast by name (the
-- best rank known). THE PAD IS FULL (54 of 54 for a character with a reagent bag), so Smart buffs rides Spells' own secure row
-- "gamemenu" (Radial.lua: cols 0-5 the Game Menu's, as before): cols 8-23 select a row (fresh 2 s), 24 remove it, 25 / 26 move it
-- up / down, 27 add a row, 28 add an "or" to the selected row, 29 take a buff out of it (27-29: the spell follows as Book's two-tap
-- spell number, WC.smartYWants / WC.smartYSpell); cols 30-39 are the OR row's cast cells (type spell, unit player, set out of combat). Nothing saved but our own table; no macro, no binding, no bar write, no CVar.
-- m127 (the user, 2026-11-11): Food, Water and Manners are rows of the same list now ({ k = ... }, OV.sbMigrate), moved and removed by
-- the same cells; Add (27) then a select cell adds one back (sel0 + 0 / 1 / 2); 16 rows shown at most (the 16 selects)
OV.SB_IDS = {
    -- Paladin: auras, blessings (on yourself), seals, Righteous Fury
    465, 7294, 19746, 19876, 19888, 19891, 20218, 19740, 19742, 20217, 1038, 19977, 20911, 21084, 21082, 20165, 20166, 20164, 20375,
    25780,
    -- Shaman: Lightning Shield; the weapon imbues
    324, 8017, 8024, 8033, 8232,
    -- Mage: Arcane Intellect, the armors, Dampen / Amplify Magic
    1459, 168, 7302, 6117, 604, 1008,
    -- Priest: Fortitude, Inner Fire, Divine Spirit, Shadow Protection, Fear Ward, Shadowform
    1243, 588, 14752, 976, 6346, 15473,
    -- Druid: Mark of the Wild, Thorns, Omen of Clarity
    1126, 467, 16864,
    -- Warlock: Demon Skin / Armor
    687, 706,
    -- Hunter: the aspects, Trueshot Aura
    13165, 13163, 5118, 13159, 20043, 13161, 19506,
    -- Warrior: Battle Shout
    6673,
}
OV.SB_IMBUE = { [8017] = true, [8024] = true, [8033] = true, [8232] = true }
OV.SB_SEL0, OV.SB_FIRST_CAST, OV.SB_OPS = 8, 30, { remove = 24, up = 25, down = 26, add = 27, addor = 28, out = 29, level = 28 }   -- m212: level = Or's cell (Food / Water rows)
function OV.sbName(id)
    return T(function() return (C_Spell and C_Spell.GetSpellName and C_Spell.GetSpellName(id)) or (GetSpellInfo(id)) end)
end
function OV.sbdb()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.smartBuffs) ~= "table" then db.smartBuffs = {} end
    local k = whoKey()
    if not k then return OV.sbMigrate({ rows = {} }, false) end
    if type(db.smartBuffs[k]) ~= "table" then db.smartBuffs[k] = { rows = {} } end
    local mn = OV.mannersOn()
    return OV.sbPet(OV.sbFire(OV.sbMigrate(db.smartBuffs[k], mn), mn), OV.petClass(), mn)   -- m190: the fire row once; m210: the pet rows
end
-- SB-MIGRATE-BEGIN (pure: tools/test_smarty.py) m127 THE TYPED LIST, v2 (the user, 2026-11-11: food and water movable; Manners a row of
-- its own): rows = { { k = "food" }, { k = "drink" }, { k = "manners" }, { ids = { spell id, ... } } } in the player's order. v1 (rows
-- of { ids } only, food / water fixed above them, Manners fixed after them) -> Food, Water, the old buff rows, then Manners when it is
-- installed. Manners' row is added (at the end) whenever Manners is installed and the list has none, unless the player removed it
-- (mnOff); it stays in the list while Manners is not installed, hidden (OV.sbVis). Every call drops a malformed row and a second row
-- of the same kind.
-- m190 SIT BY THE FIRE: { k = "fire" } is a kind like Food (kept, moved, removed); OV.sbFire adds it.
-- m210 SMART Y'S PET ROWS: { k = "revive" } / { k = "callpet" } are kinds like Food (kept, moved, removed); OV.sbPet adds them to a
-- Hunter's list (OV.PET_ROWS) once at its end (each removed one stays gone: reviveOff / callOff); never to another class's
OV.SB_KINDS = { "food", "drink", "manners", "fire", "revive", "callpet" }   -- after Add, select cell sel0 + 0 .. 5 adds that kind
OV.PET_KINDS = { revive = "reviveOff", callpet = "callOff" }
OV.PET_ROWS = { HUNTER = true }
OV.sbMigrate = function(e, mannersOn)
    if type(e.rows) ~= "table" then e.rows = {} end
    if e.v ~= 2 then
        local rows = { { k = "food" }, { k = "drink" } }
        for _, row in ipairs(e.rows) do rows[#rows + 1] = row end
        e.rows, e.v = rows, 2
    end
    local out, seen = {}, {}
    for _, row in ipairs(e.rows) do
        local k = type(row) == "table" and row.k or nil
        if k == "food" or k == "drink" or k == "manners" or k == "fire" or k == "revive" or k == "callpet" then
            if not seen[k] then seen[k] = true; out[#out + 1] = { k = k } end
        elseif type(row) == "table" and k == nil and type(row.ids) == "table" and #row.ids > 0 then
            out[#out + 1] = row
        end
    end
    if mannersOn and not seen.manners and not e.mnOff then out[#out + 1] = { k = "manners" } end
    -- in place: a caller holding e.rows keeps the live table
    for i = #e.rows, 1, -1 do e.rows[i] = nil end
    for i, row in ipairs(out) do e.rows[i] = row end
    return e
end
-- the rows shown (indexes into rows): every row, less Manners' while Manners is not installed
OV.sbVis = function(rows, mannersOn)
    local v = {}
    for r, row in ipairs(rows or {}) do if row.k ~= "manners" or mannersOn then v[#v + 1] = r end end
    return v
end
OV.sbHas = function(rows, kind)
    for _, row in ipairs(rows or {}) do if row.k == kind then return true end end
    return false
end
-- m190 SIT BY THE FIRE: its row added at the end of the list (an existing list keeps its order) unless the player removed it (fireOff)
-- or the list is full (the 16 selects); always shown. Its own step after sbMigrate (that one's contract unchanged)
OV.sbFire = function(e, mannersOn)
    if e.fireOff or OV.sbHas(e.rows, "fire") then return e end
    if #OV.sbVis(e.rows, mannersOn) >= (OV.SB_MAX or 16) then return e end
    e.rows[#e.rows + 1] = { k = "fire" }
    return e
end
-- m210: the pet rows for a Hunter ([cls]): Revive Pet, then Call Pet, each added once unless the player removed it or the list is
-- full; another class (or a class not known yet): none added. m211 (the user's pick 1, 2026-11-30): added at the list's TOP (a dead or
-- missing pet before food, water and buffs); a row the player moved stays where it is (only a missing one is added)
OV.sbPet = function(e, cls, mannersOn)
    if not (cls and OV.PET_ROWS[cls]) then return e end
    local at = 1
    for _, k in ipairs({ "revive", "callpet" }) do
        if not e[OV.PET_KINDS[k]] and not OV.sbHas(e.rows, k) and #OV.sbVis(e.rows, mannersOn) < (OV.SB_MAX or 16) then
            table.insert(e.rows, at, { k = k })
            at = at + 1
        end
    end
    return e
end
-- SB-MIGRATE-END
-- the self-buffs this character knows (the book's spells, by name): { id, n, i, k = "aura" | "imbue" }, SB_IDS' order; byName for checks
function OV.sbKnown()
    -- fb1: the book's names (a walk of the whole spell book) kept until the book changes (OV.fbGen.spell)
    local kc, g = OV.fbKnown, OV.fbGen
    local names
    if kc and g and kc.gen == g.spell then
        names = kc.names
    else
        names = {}
        local ok, list = pcall(function() return type(WC.spellsBindableList) == "function" and WC.spellsBindableList() or {} end)
        for _, e in ipairs(ok and list or {}) do local n = e.id and OV.sbName(e.id); if n then names[n] = true end end
        if g then OV.fbKnown = { gen = g.spell, names = names } end
    end
    local out, byName = {}, {}
    for _, id in ipairs(OV.SB_IDS) do
        local n = OV.sbName(id)
        if n and names[n] and not byName[n] and not OV.isTracking(n) then            -- m127: never a tracking spell
            local i = T(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(id)) or GetSpellTexture(id) end)
            local e = { id = id, n = n, i = type(i) == "number" and i or 0, k = OV.SB_IMBUE[id] and "imbue" or "aura" }
            out[#out + 1] = e; byName[n] = e
        end
    end
    return out, byName
end
-- the player's helpful aura names now
function OV.sbAuras()
    local ac, g = OV.fbAuras, OV.fbGen                                    -- fb1: kept until the player's auras change
    if ac and g and ac.gen == g.aura then return ac.up end
    local up = {}
    for i = 1, 40 do
        local a = T(function() return C_UnitAuras and C_UnitAuras.GetAuraDataByIndex("player", i, "HELPFUL") end)
        local an = type(a) == "table" and a.name or T(function() return (UnitBuff("player", i)) end)
        if type(an) ~= "string" then break end
        up[an] = true
    end
    if g then OV.fbAuras = { gen = g.aura, up = up } end
    return up
end
-- SB-EVAL-BEGIN (pure: tools/test_smarty.py) rows = { { ids } }, byName = known buffs by name, nameOf(id), auras = names up, mh = main hand
-- enchanted; -> the first unsatisfied row (its index and its known members), or nil when every row is satisfied
OV.sbFirst = function(rows, byName, nameOf, auras, mh)
    for r, row in ipairs(rows or {}) do
        local members, up = {}, false
        for _, id in ipairs(row.ids or {}) do
            local n = nameOf(id)
            local e = n and byName[n]
            if e then
                members[#members + 1] = e
                if (e.k == "imbue" and mh) or (e.k ~= "imbue" and auras[n]) then up = true end
            end
        end
        if #members > 0 and not up then return r, members end
    end
    return nil
end
-- SB-EVAL-END
-- the OR row's cast cells (col -> spell name), as set out of combat; the doc for the app's wheel
OV.sbCells, OV.sbOrSig = {}, nil
function OV.sbCellInit(btn, col)
    local n = col >= OV.SB_FIRST_CAST and OV.sbCells[col] or nil
    btn:SetAttribute("type", n and "spell" or nil)
    btn:SetAttribute("spell", n)
    btn:SetAttribute("unit", n and "player" or nil)
end
function OV.sbOnCell(col)
    if col >= OV.SB_FIRST_CAST then
        WC.send(WC.encode({ type = "smartoruse", v = PV, col = col, n = OV.sbCells[col] })); WC.push()
        C_Timer.After(0.5, function() pcall(OV.smartApply) end)
        return
    end
    if col == OV.SMART_ON_COL or col == OV.SMART_OFF_COL then OV.setSmartOn(col == OV.SMART_ON_COL) return end   -- m76
    if col >= OV.SB_SEL0 then OV.sbOp(col) end
end
WC.smartyCellInit, WC.smartyCell = OV.sbCellInit, OV.sbOnCell     -- Radial.lua's "gamemenu" row hands its cols 6-39 here
function OV.sbBuild()
    if inCombat() or type(WC.gameMenuRowBuild) ~= "function" then return false end
    local ok, row = pcall(WC.gameMenuRowBuild)
    OV.sbRow = ok and type(row) == "number" and row or nil
    return OV.sbRow ~= nil
end
function OV.sbAck(op, ok, why) WC.send(WC.encode({ type = "smartyack", v = PV, op = op, ok = ok, why = why })); WC.push() end
-- an op column from the app (no game action): a row select, or an op on the selected row, or the mode for the spell that follows.
-- m127: the selects and the ops address the rows SHOWN (OV.sbVis: Manners' hidden while it is not installed); right after Add (27) a
-- select cell names a kind instead (sel0 + 0 Food, + 1 Water, + 2 Manners: OV.SB_KINDS); Or / Take out are for buff rows only
function OV.sbOp(col)
    local e, now = OV.sbdb(), GetTime()
    local rows = e.rows
    local vis = OV.sbVis(rows, OV.mannersOn())
    if col < OV.SB_OPS.remove then
        local p = OV.sbPick
        if p and p.op == "add" and now - p.at <= 2 then OV.sbPick = nil; OV.sbAddKind(OV.SB_KINDS[col - OV.SB_SEL0 + 1]) return end
        -- m212: right after the % mode, a select cell names the value: sel0 + n = (n + 1) * 10 % missing
        if p and p.op == "level" and now - p.at <= 2 then OV.sbPick = nil; OV.sbSetMiss(p.kind, (col - OV.SB_SEL0 + 1) * OV.MISS_STEP) return end
        OV.sbSel = { row = col - OV.SB_SEL0 + 1, at = now } return
    end
    local sv = OV.sbSel and now - OV.sbSel.at <= 2 and OV.sbSel.row or nil
    local sel = sv and vis[sv]
    OV.sbSel = nil
    if col == OV.SB_OPS.add then OV.sbPick = { op = "add", at = now } return end
    if not sel or not rows[sel] then OV.sbAck("row", false, "no row picked") return end
    if col == OV.SB_OPS.remove then
        if rows[sel].k == "manners" then e.mnOff = true end             -- removed by the player: not added back by itself
        if rows[sel].k == "fire" then e.fireOff = true end              -- m190: the same for Sit by the fire
        local po = OV.PET_KINDS and OV.PET_KINDS[rows[sel].k]
        if po then e[po] = true end                                     -- m210: the same for the pet rows
        table.remove(rows, sel)
    elseif col == OV.SB_OPS.up and sv > 1 then rows[sel], rows[vis[sv - 1]] = rows[vis[sv - 1]], rows[sel]
    elseif col == OV.SB_OPS.down and sv < #vis then rows[sel], rows[vis[sv + 1]] = rows[vis[sv + 1]], rows[sel]
    elseif col == OV.SB_OPS.addor and (rows[sel].k == "food" or rows[sel].k == "drink") then
        OV.sbPick = { op = "level", kind = rows[sel].k, at = now } return   -- m212: Or's cell on Food / Water = its "% missing" mode
    elseif col == OV.SB_OPS.addor or col == OV.SB_OPS.out then
        if rows[sel].k then OV.sbAck(col == OV.SB_OPS.addor and "or" or "out", false, "not a buff row") return end
        OV.sbPick = { op = col == OV.SB_OPS.addor and "or" or "out", row = sel, at = now } return
    else OV.sbAck("row", false, "nothing to do") return end
    OV.sbAck(col == OV.SB_OPS.remove and "remove" or "move", true)
    pcall(OV.smartApply); pcall(emit, true); WC.push()
end
OV.SB_MAX = 16                                                          -- the rows shown, the selects' 16 cells (8-23)
-- m127: Add Food / Water / Manners (a kind the list does not have) at the end
function OV.sbAddKind(kind)
    local e = OV.sbdb()
    local mn = OV.mannersOn()
    if not kind then OV.sbAck("add", false, "nothing to add") return end
    if kind == "manners" and not mn then OV.sbAck("add", false, "Manners is not installed") return end
    local po = OV.PET_KINDS and OV.PET_KINDS[kind]
    if po and not (OV.PET_ROWS[OV.petClass() or ""]) then OV.sbAck("add", false, "no pet") return end   -- m210: a Hunter's only
    if OV.sbHas(e.rows, kind) then OV.sbAck("add", false, "already on the list") return end
    if #OV.sbVis(e.rows, mn) >= OV.SB_MAX then OV.sbAck("add", false, OV.SB_MAX .. " rows at most") return end
    e.rows[#e.rows + 1] = { k = kind }
    if kind == "manners" then e.mnOff = nil end
    if kind == "fire" then e.fireOff = nil end                         -- m190
    if po then e[po] = nil end                                          -- m210
    OV.sbAck("add", true)
    pcall(OV.smartApply); pcall(emit, true); WC.push()
end
-- m212 SMART Y'S % MISSING (the user: "On smart y food and water i want to be able to adjust the % missing"): the Food / Water rows'
-- values, per character in the list's own entry (foodAt / drinkAt: % missing; the default 20 kept as nil). Only our table changes.
function OV.sbMiss(e)
    if not e then
        local db, k = _G.WowCompanionSpellsDB, whoKey()
        e = k and type(db) == "table" and type(db.smartBuffs) == "table" and db.smartBuffs[k] or nil
    end
    if type(e) ~= "table" then return OV.MISS_DEF, OV.MISS_DEF end
    return OV.missOf(e.foodAt), OV.missOf(e.drinkAt)
end
function OV.sbSetMiss(kind, pct)
    if kind ~= "food" and kind ~= "drink" then OV.sbAck("level", false, "Food or Water only") return end
    if type(pct) ~= "number" or OV.missOf(pct) ~= pct then OV.sbAck("level", false, OV.MISS_MIN .. " to " .. OV.MISS_MAX) return end
    local e = OV.sbdb()
    e[kind == "food" and "foodAt" or "drinkAt"] = pct ~= OV.MISS_DEF and pct or nil
    OV.sbAck("level", true)
    pcall(OV.smartApply); pcall(emit, true); WC.push()
end
WC.smartYWants = function() return OV.sbPick ~= nil and OV.sbPick.op ~= "level" and GetTime() - OV.sbPick.at <= 2 end
WC.smartYSpell = function(id)
    local p = OV.sbPick
    OV.sbPick = nil
    if not p then return end
    if p.op == "padd" then if OV.pm and OV.pm.padd then OV.pm.padd(id) end return end    -- m77: Party mode's party buff list (col 34)
    local rows = OV.sbdb().rows
    local _, byName = OV.sbKnown()
    local n = OV.sbName(id)
    if n and OV.isTracking(n) then OV.sbAck(p.op, false, "tracking is never on Y") return end        -- m127
    local e = n and byName[n]
    if not e then OV.sbAck(p.op, false, "not a self-buff this character knows") return end
    if p.op == "add" then
        if #OV.sbVis(rows, OV.mannersOn()) >= OV.SB_MAX then OV.sbAck("add", false, OV.SB_MAX .. " rows at most") return end
        rows[#rows + 1] = { ids = { e.id } }
    else
        local row = rows[p.row]
        if not row then OV.sbAck(p.op, false, "the row is gone") return end
        if type(row.ids) ~= "table" then OV.sbAck(p.op, false, "not a buff row") return end      -- m127: Food / Water / Manners
        local at
        for k, x in ipairs(row.ids) do if OV.sbName(x) == n then at = k end end
        if p.op == "or" then
            if at then OV.sbAck("or", false, "already on the row") return end
            if #row.ids >= 10 then OV.sbAck("or", false, "10 on a row at most") return end
            row.ids[#row.ids + 1] = e.id
        else
            if not at then OV.sbAck("out", false, "not on the row") return end
            table.remove(row.ids, at)
            if #row.ids == 0 then table.remove(rows, p.row) end
        end
    end
    OV.sbAck(p.op, true)
    pcall(OV.smartApply); pcall(emit, true); WC.push()
end
-- the buff step of Smart Y (food / water come first): -> value, type ("spell" / "or"), the shown entry; sets the OR cells (out of combat)
function OV.sbStep()
    local known, byName = OV.sbKnown()
    OV.sbList = known
    local mh = T(function() return (GetWeaponEnchantInfo()) end) == true
    local r, members = OV.sbFirst(OV.sbdb().rows, byName, OV.sbName, OV.sbAuras(), mh)
    OV.sbAt = r
    local cells, items, sig = {}, {}, {}
    if r and #members > 1 then
        for k, e in ipairs(members) do
            local col = OV.SB_FIRST_CAST + k - 1
            if col <= 39 then
                cells[col] = e.n
                items[#items + 1] = { id = e.id, n = e.n, i = e.i, col = col, s = k }      -- m151: no `c` (a spell has no count)
                sig[#sig + 1] = col .. "=" .. e.n
            end
        end
    end
    local s = table.concat(sig, ",")
    if s ~= OV.sbOrSig then
        OV.sbCells = cells
        if OV.sbBuild() then OV.sbOrSig = s end
        WC.send(WC.encode({ type = "smartor", v = PV, r = { row = "gamemenu", pad = OV.sbRow ~= nil, items = items } }))
    end
    if not r then return nil end
    if #members == 1 then return members[1].n, "spell", members[1] end
    return "or", "or", members[1]
end
OV.sbF = CreateFrame("Frame")
for _, e in ipairs({ "UNIT_INVENTORY_CHANGED", "SPELLS_CHANGED", "PLAYER_LOGIN" }) do pcall(function() OV.sbF:RegisterEvent(e) end) end
OV.sbF:SetScript("OnEvent", function(_, e, unit)
    if e == "UNIT_INVENTORY_CHANGED" and unit ~= "player" then return end
    if e == "PLAYER_LOGIN" then C_Timer.After(1, function() pcall(OV.sbBuild) end) end
    C_Timer.After(0.3, function() pcall(OV.smartApply) end)
end)
-- m127: the rows SHOWN, typed ({ k = "food" | "drink" | "manners" | "buff", ids }: ids always sent, empty for a kind), "at" their index;
-- mn = Manners installed; the kinds' select cells after Add (kinds) and their icons (food / water: the game's bread and water items,
-- Manners: what it would cast now, else the Mark of the Wild picture); max = the rows at most
function OV.sbItemIcon(id)
    return T(function() return C_Item and C_Item.GetItemIconByID and C_Item.GetItemIconByID(id) end)
        or T(function() return (select(5, C_Item.GetItemInfoInstant(id))) end) or 0
end
function OV.sbDoc()
    local list = OV.sbList or OV.sbKnown()
    local e, mn = OV.sbdb(), OV.mannersOn()
    local rows, at = {}, nil
    for v, r in ipairs(OV.sbVis(e.rows, mn)) do
        local row = e.rows[r]
        rows[#rows + 1] = row.k and { k = row.k, ids = {} } or { k = "buff", ids = row.ids or {} }
        if r == OV.sbAt then at = v end
    end
    local mi = (OV.smarty and OV.smarty.k == "manners" and OV.smarty.i) or T(function() return C_Spell.GetSpellTexture(1126) end) or 0
    -- m190: the fire row's picture: the camp buff's own icon (m197: Campfire Nearby's)
    local fi = T(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(OV.FIRE_IDS[1])) or GetSpellTexture(OV.FIRE_IDS[1]) end)
    local kinds = {}
    for k, kind in ipairs(OV.SB_KINDS) do kinds[kind] = OV.SB_SEL0 + k - 1 end
    -- m210: the pet rows offered back to a Hunter only; their pictures are the spells' own icons
    local pcls = OV.petClass()
    local psp = pcls and OV.PET_ROWS[pcls] and OV.PET_SPELLS[pcls] or nil
    if not psp then kinds.revive, kinds.callpet = nil, nil end
    local function sic(id) local i = id and T(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(id)) or GetSpellTexture(id) end); return type(i) == "number" and i or 0 end
    OV.sbDocNow = { v = 2, rows = rows, list = list, at = at, row = "gamemenu", pad = OV.sbRow ~= nil,
                    sel0 = OV.SB_SEL0, ops = OV.SB_OPS, on = OV.smartOn(), onCol = OV.SMART_ON_COL, offCol = OV.SMART_OFF_COL,
                    mn = mn, kinds = kinds, max = OV.SB_MAX,
                    miss = (function() local f, d = OV.sbMiss(e); return { food = f, drink = d } end)(),   -- m212: the rows' % missing
                    icons = { food = OV.sbItemIcon(4540), drink = OV.sbItemIcon(159), manners = type(mi) == "number" and mi or 0,
                              fire = type(fi) == "number" and fi or 0,
                              revive = sic(psp and psp.revive), callpet = sic(psp and psp.call) } }
end
-- m72: the vitals DIAGNOSTIC (m65-m69, rounds 2-5) is GONE (the user on test41: "I keep getting lua errors from wow companion": round 4's
-- secure snippet called UnitHealth, which the restricted environment does not have). What it found built m70's model below.
-- m70 SMART Y'S HEALTH / MANA MODEL (tracking after round 5, test38: current health and mana are secret by the client's base rule, every
-- direct and indirect reader too, the combat log cannot be registered - but UNIT_COMBAT's amounts are PLAIN, and the max values are
-- plain; the user: "we will find a way to make this work"). When no reader is plain, Smart Y's health and mana are ESTIMATED from what
-- is: est = max - every WOUND + every HEAL (UNIT_COMBAT) + regen out of combat (the class's spirit regen, at 80 % to stay on the safe
-- side) + food while eating; mana = max - every cast's mana cost (C_Spell.GetSpellPowerCost, plain) + spirit regen outside the
-- 5-second rule + drink while drinking. Anchored to FULL: 3 minutes out of combat with no wound (health) / no cast (mana); a food or
-- drink aura that ran its whole time with no rate known; a start with nothing kept = full. Death = empty, a revival = half. Kept per
-- character (name-realm) for 10 minutes across a /reload. The 80 % rule stands on the estimate; the why line says "via model".
-- SMARTY-MODEL-BEGIN (pure: tools/test_smarty.py)
-- per 2 s tick out of combat: health = a * spirit + b; mana (outside the 5-second rule) = c * spirit + e (the classic class rules)
OV.HM_REGEN = { DRUID = { 0.09, 6.5 }, HUNTER = { 0.25, 6 }, MAGE = { 0.10, 6 }, PALADIN = { 0.25, 6 }, PRIEST = { 0.10, 6 },
                ROGUE = { 0.50, 2 }, SHAMAN = { 0.11, 7 }, WARLOCK = { 0.07, 6 }, WARRIOR = { 0.80, 6 } }
OV.HM_MANA = { DRUID = { 0.20, 15 }, HUNTER = { 0.20, 15 }, PALADIN = { 0.20, 15 }, SHAMAN = { 0.20, 15 }, MAGE = { 0.25, 12.5 },
               PRIEST = { 0.25, 12.5 }, WARLOCK = { 0.25, 12.5 } }
OV.HM_SAFE, OV.HM_QUIET = 0.8, 180
OV.hmNew = function(hpMax, mpMax, now)
    return { hp = hpMax, hpMax = hpMax, mp = mpMax, mpMax = mpMax, at = now, quietFrom = now, castAt = nil, wounds = 0,
             anchor = "start", anchorAt = now }
end
OV.hmMax = function(m, hpMax, mpMax)
    if hpMax and hpMax > 0 then m.hpMax = hpMax; if m.hp > hpMax then m.hp = hpMax end end
    if mpMax and mpMax >= 0 then m.mpMax = mpMax; if m.mp > mpMax then m.mp = mpMax end end
end
OV.hmWound = function(m, amt, now) m.hp = math.max(0, m.hp - amt); m.wounds = m.wounds + amt; m.quietFrom = now end
OV.hmHeal = function(m, amt) m.hp = math.min(m.hpMax, m.hp + amt) end
OV.hmCast = function(m, cost, now) if cost > 0 then m.mp = math.max(0, m.mp - cost); m.castAt = now end end
OV.hmGain = function(m, amt) m.mp = math.min(m.mpMax, m.mp + amt) end
OV.hmFull = function(m, why, now, hp, mp)
    if hp then m.hp = m.hpMax end
    if mp then m.mp = m.mpMax end
    m.anchor, m.anchorAt = why, now
end
-- o = { combat, class, spirit, eatHp (per s), drinkMp (per s) }; the time since the last tick, at most 10 minutes
OV.hmTick = function(m, now, o)
    local dt = math.min(600, now - (m.at or now))
    m.at = now
    if dt <= 0 then return end
    if o.combat then m.quietFrom = now
    else
        local r = OV.HM_REGEN[o.class] or { 0.10, 6 }
        m.hp = math.min(m.hpMax, m.hp + (r[1] * (o.spirit or 0) + r[2]) / 2 * OV.HM_SAFE * dt)
        if m.hp < m.hpMax and now - m.quietFrom >= OV.HM_QUIET then OV.hmFull(m, "quiet", now, true, false) end
    end
    if o.eatHp then m.hp = math.min(m.hpMax, m.hp + o.eatHp * dt) end
    local c = OV.HM_MANA[o.class]
    if m.mpMax > 0 then
        if c and (not m.castAt or now - m.castAt >= 5) then
            m.mp = math.min(m.mpMax, m.mp + (c[1] * (o.spirit or 0) + c[2]) / 2 * OV.HM_SAFE * dt)
        end
        if o.drinkMp then m.mp = math.min(m.mpMax, m.mp + o.drinkMp * dt) end
        if m.mp < m.mpMax and not o.combat and now - (m.castAt or m.anchorAt) >= OV.HM_QUIET and now - m.quietFrom >= OV.HM_QUIET then
            OV.hmFull(m, "quiet", now, false, true)
        end
    end
end
-- "Restores N health over S sec" / "... mana ..." -> per second (nil = not said)
OV.hmRate = function(text, what)
    if type(text) ~= "string" then return nil end
    local n, s = text:lower():match("([%d,]+) " .. what .. " over (%d+) sec")
    n = n and tonumber((n:gsub(",", ""))); s = tonumber(s)
    if n and s and s > 0 then return n / s end
    -- "Restores N health and M mana over S sec" (food and drink)
    local a, b, s2 = text:lower():match("([%d,]+) health and ([%d,]+) mana over (%d+) sec")
    s2 = tonumber(s2)
    if a and s2 and s2 > 0 then return tonumber(((what == "health") and a or b):gsub(",", "")) / s2 end
    return nil
end
-- SMARTY-MODEL-END
function OV.hmPlain(v)
    if type(issecretvalue) == "function" then local ok, q = pcall(issecretvalue, v); if not ok or q then return nil end end
    if type(WC.isPlain) == "function" and not WC.isPlain(v) then return nil end
    if type(v) == "number" then return v end
    return nil
end
function OV.hmDB()
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.smartModel) ~= "table" then db.smartModel = {} end
    return db.smartModel
end
function OV.hmStart()
    local P = OV.hmPlain
    local hx = P(T(function() return UnitHealthMax("player") end)) or 0
    local mx = P(T(function() return UnitPowerMax("player", 0) end)) or 0
    if hx <= 0 then return nil end
    local now = GetTime()
    local m = OV.hmNew(hx, mx, now)
    -- kept from before a /reload (at most 10 minutes old): the estimate goes on from there
    local k, kept = whoKey(), nil
    if k then kept = OV.hmDB()[k] end
    local st = T(function() return GetServerTime() end)
    if type(kept) == "table" and type(kept.t) == "number" and st and st - kept.t <= 600 then
        m.hp = math.min(hx, kept.hp or hx); m.mp = math.min(mx, kept.mp or mx); m.anchor, m.anchorAt = "kept", now
    end
    local okc, _, file = pcall(UnitClass, "player")
    m.class = okc and type(file) == "string" and file or nil
    return m
end
function OV.hmSpirit()
    local ok, _, eff = pcall(UnitStat, "player", 5)
    return ok and OV.hmPlain(eff) or nil
end
-- the eating / drinking auras now: { food = { endAt, rate }, drink = { ... } } by the game's Food / Drink names (plus "Refreshment")
function OV.hmAuras()
    local fname = OV.sbName and OV.sbName(OV.SMART_FOOD) or "Food"
    local dname = OV.sbName and OV.sbName(OV.SMART_DRINK) or "Drink"
    local out = {}
    for i = 1, 40 do
        local a = T(function() return C_UnitAuras.GetAuraDataByIndex("player", i, "HELPFUL") end)
        if type(a) ~= "table" then break end
        local nm = T(function() return a.name end)
        if type(nm) == "string" then
            local e = OV.hmPlain(T(function() return a.expirationTime end))
            local both = nm:find("Refreshment") ~= nil
            if nm == fname or both or nm:find("Food") then out.food = { endAt = e } end
            if nm == dname or both or nm:find("Drink") then out.drink = { endAt = e } end
        end
    end
    return out
end
-- one second's work: regen, eating / drinking, the anchors; Smart Y told when a row's line is crossed (m212: the rows' % missing)
function OV.hmStep()
    local m = OV.HM
    if not m then OV.HM = OV.hmStart(); m = OV.HM; if not m then return end end
    local now = GetTime()
    local au = OV.hmAuras()
    -- an aura that ended: ran its whole time with no rate known -> full
    for _, k in ipairs({ "food", "drink" }) do
        local was = OV.hmEat and OV.hmEat[k]
        if was and not au[k] then
            if not was.rate and was.endAt and now >= was.endAt - 1.5 then OV.hmFull(m, k, now, k == "food", k == "drink") end
        end
        if au[k] then
            local id = OV.smartEat and OV.smartEat[k]                     -- m128: this kind's own item (Water above Food: the drink's)
            au[k].rate = (was and was.rate) or (id and OV.hmItemRate(id, k == "food" and "health" or "mana"))
        end
    end
    OV.hmEat = au
    OV.hmTick(m, now, { combat = inCombat(), class = m.class, spirit = OV.hmSpirit(),
                        eatHp = au.food and au.food.rate or nil, drinkMp = au.drink and au.drink.rate or nil })
    -- kept for a /reload, every 10 s
    if not OV.hmSavedAt or now - OV.hmSavedAt >= 10 then
        OV.hmSavedAt = now
        local k, st = whoKey(), T(function() return GetServerTime() end)
        if k and st then OV.hmDB()[k] = { hp = math.floor(m.hp), mp = math.floor(m.mp), t = st } end
    end
    pcall(OV.nmCheck)                                                   -- m71: the spells out of mana, once a second
    local fa, da = OV.sbMiss()                                           -- m212: the rows' own lines (80 % by default)
    local low = OV.missLow(m.hp, m.hpMax, fa) or OV.missLow(m.mp, m.mpMax, da)
    if low ~= OV.hmLow then OV.hmLow = low; C_Timer.After(0.1, function() pcall(OV.smartApply) end) end
end
function OV.hmItemRate(id, what)
    local tip = T(function() return C_TooltipInfo and C_TooltipInfo.GetItemByID and C_TooltipInfo.GetItemByID(id) end)
    if type(tip) ~= "table" or type(tip.lines) ~= "table" then return nil end
    for _, ln in ipairs(tip.lines) do
        local r = OV.hmRate(type(ln) == "table" and ln.leftText or nil, what)
        if r then return r end
    end
    return nil
end
OV.hmF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_DEAD", "PLAYER_ALIVE", "PLAYER_UNGHOST", "UNIT_MAXHEALTH", "UNIT_MAXPOWER", "PLAYER_ENTERING_WORLD" }) do
    pcall(function() OV.hmF:RegisterEvent(e) end)
end
pcall(function() OV.hmF:RegisterUnitEvent("UNIT_COMBAT", "player") end)
pcall(function() OV.hmF:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
-- m72: every event's work under pcall (an error here would show the game's Lua error window)
OV.hmF:SetScript("OnEvent", function(_, e, a1, a2, a3, a4) pcall(OV.hmOnEvent, e, a1, a2, a3, a4) end)
OV.HIT_SHARE = 0.06                                                    -- m89: a hidden hit = 6 % of the max health
function OV.hmOnEvent(e, a1, a2, a3, a4)
    local m = OV.HM
    if e == "PLAYER_ENTERING_WORLD" then
        if not OV.hmTicker and C_Timer.NewTicker then OV.hmTicker = C_Timer.NewTicker(1, function() pcall(OV.hmStep) end) end
        return
    end
    if not m then return end
    local now = GetTime()
    if e == "UNIT_COMBAT" then
        if a1 ~= "player" then return end
        -- m88 (the user: Smart Y's health from damage taken "worked", the Thor's log now says "wounds 0"): every UNIT_COMBAT counted,
        -- and how many came with a hidden amount, in the why line (uc), so one read says whether the game still sends plain amounts
        OV.ucN = (OV.ucN or 0) + 1
        if a2 == "WOUND" then OV.fightHits = (OV.fightHits or 0) + 1 end            -- m90: hits in this fight
        if OV.hmPlain(a4) == nil then OV.ucSecret = (OV.ucSecret or 0) + 1 end
        local amt = OV.hmPlain(a4)
        -- m89 (the user's ToS-safe pick 2026-11-05, "Smart Y food by hits taken"): since the game's 70790 update every hit's amount is
        -- hidden; that a hit landed is still plain, so a WOUND with no amount counts as HIT_SHARE of the max health (a rule, not a read)
        if not amt and a2 == "WOUND" and m.hpMax > 0 then amt = math.floor(m.hpMax * OV.HIT_SHARE + 0.5); OV.ucGuess = (OV.ucGuess or 0) + 1 end
        if not amt or type(a2) ~= "string" then return end
        if a2 == "WOUND" then OV.hmWound(m, amt, now)
        elseif a2 == "HEAL" then OV.hmHeal(m, amt)
        elseif a2 == "ENERGIZE" and m.mpMax > 0 then OV.hmGain(m, amt) end
        pcall(OV.hmStep)
    elseif e == "UNIT_SPELLCAST_SUCCEEDED" then
        local costs = T(function() return C_Spell.GetSpellPowerCost(a3) end)
        if type(costs) == "table" then
            for _, c in ipairs(costs) do
                local ty, cost = T(function() return c.type end), OV.hmPlain(T(function() return c.cost end))
                if ty == 0 and cost then OV.hmCast(m, cost, now) end
            end
        end
    elseif e == "PLAYER_DEAD" then m.hp, m.mp = 0, 0; m.anchor, m.anchorAt = "dead", now
    elseif e == "PLAYER_ALIVE" or e == "PLAYER_UNGHOST" then
        m.hp, m.mp = math.floor(m.hpMax * 0.5), math.floor(m.mpMax * 0.5); m.anchor, m.anchorAt = "revived", now; m.quietFrom = now
    elseif e == "UNIT_MAXHEALTH" or e == "UNIT_MAXPOWER" then
        if a1 ~= "player" then return end
        OV.hmMax(m, OV.hmPlain(T(function() return UnitHealthMax("player") end)), OV.hmPlain(T(function() return UnitPowerMax("player", 0) end)))
    end
end
-- m73 (tracking: Interact's HUD resource bar fades out of combat at full and may use the model): Smart Y's health / mana for any add-on of
-- ours - the first plain reader, else m70's model - as { hp, hpMax, hpSrc ("unit" / "pct" / "frame" / "model"), mp, mpMax, mpSrc }
-- (nil fields = unknown; mpSrc "none" = no mana pool). Read only, cheap enough for a few calls a second.
WC.vitals = function()
    local ok, v = pcall(OV.smartVitals)
    if not ok or type(v) ~= "table" then return nil end
    return { hp = v.hp, hpMax = v.hpMax, hpSrc = v.hpSrc, mp = v.mp, mpMax = v.mpMax, mpSrc = v.mpSrc }
end
-- m74 QUEST ITEM ON Y: the target (an NPC by the npc id in its GUID; else the soft-interact object by its object id) matched against the
-- active quests that carry a usable item (Quests' WC.questItemTargets: QuestieDB's objective ids, or the objectives' own words naming the
-- target); the focused quest first. Armed on Y's router button OUT of combat only (a secure button cannot change in a fight): a target
-- that first matches in a fight is not armed until it ends; what was armed stays through the fight - also for another target of the
-- fight (its use then fails, "Invalid target", and Y does nothing for that press). Read only; one attribute pair of our own.
-- QI-MATCH-BEGIN (pure: tools/test_smarty.py) cands = WC.questItemTargets(); t = { npc, obj, name (lower) }; -> the entry, "target" / "soft"
OV.qiMatch = function(cands, t)
    local best, how
    for _, e in ipairs(cands or {}) do
        local hit
        if t.npc and e.npc and e.npc[t.npc] then hit = "target"
        elseif t.obj and e.obj and e.obj[t.obj] then hit = "soft"
        elseif t.name and t.name ~= "" then
            -- the whole name, else its stem without the last letter ("infected wolf" in "infected wolves"; 5 letters or more)
            local stem = #t.name >= 5 and t.name:sub(1, -2) or nil
            for _, w in ipairs(e.words or {}) do
                if w:find(t.name, 1, true) or (stem and w:find(stem, 1, true)) then hit = t.npc and "target" or (t.obj and "soft" or "target"); break end
            end
        end
        if hit and (not best or (e.focus and not best.focus)) then best, how = e, hit end
    end
    return best, how
end
-- QI-MATCH-END
function OV.qiTarget()
    local function guidId(unit)
        local g = T(function() return UnitGUID(unit) end)
        if type(g) ~= "string" or (type(WC.isPlain) == "function" and not WC.isPlain(g)) then return nil end
        local kind, id = g:match("^(%a+)%-%d+%-%d+%-%d+%-%d+%-(%d+)%-")
        return kind, tonumber(id)
    end
    local t = {}
    local k, id = guidId("target")
    if k == "Creature" or k == "Vehicle" then
        t.npc = id
        local n = T(function() return UnitName("target") end)
        if type(n) == "string" and (type(WC.isPlain) ~= "function" or WC.isPlain(n)) then t.name = n:lower() end
    end
    local sk, sid = guidId("softinteract")
    if sk == "GameObject" then t.obj = sid end
    return t
end
function OV.qiApply()
    if inCombat() then return end
    local ok, cands = pcall(function() return type(WC.questItemTargets) == "function" and WC.questItemTargets() or {} end)
    local t = OV.qiTarget()
    local e, how = nil, nil
    if ok and (t.npc or t.obj) then e, how = OV.qiMatch(cands, t) end
    -- m132: no target's item - the picked Polestar step's starting item (OV.qiStarter), used from the bags ("bag")
    if not e then
        local okS, se = pcall(function()
            return OV.qiStarter(type(WC.pstep) == "table" and WC.pstep.last or nil,
                type(WC.pnav) == "table" and type(WC.pnav.psOn) == "function" and WC.pnav.psOn() or false)
        end)
        if okS and se then e, how = se, "bag" end
    end
    if e and not OV.smartOn() then e = nil end                             -- m76: the quest item is Smart Y's too
    if e then
        local cnt = T(function() return (C_Item and C_Item.GetItemCount or GetItemCount)(e.item) end)
        if type(cnt) == "number" and cnt <= 0 then e = nil end
    end
    local val = e and ("item:" .. e.item) or nil
    local unit = e and how or nil
    local b = face.buttons[6]
    if b then pcall(b.SetAttribute, b, "wc-qitem", val); pcall(b.SetAttribute, b, "wc-qitem-u", unit) end
    if val ~= OV.qiVal or unit ~= OV.qiUnit then
        OV.qiVal, OV.qiUnit = val, unit
        if e then
            e.name = T(function() return (C_Item and C_Item.GetItemNameByID and C_Item.GetItemNameByID(e.item)) or GetItemInfo(e.item) end) or e.name
        end
        OV.qiNow = e
        pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV,
            smarty = e and ("qitem " .. e.item .. (how == "bag" and " from the bags (Polestar)" or (" on " .. tostring(how == "soft" and ("obj " .. tostring(t.obj)) or t.npc)))
                .. " for q" .. tostring(e.q)) or "qitem off" })) end)
        pcall(emit, true); WC.push()
    end
end
-- m132 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): a quest STARTED BY AN ITEM
-- in the bags (Map.lua's pstep it / ih: Polestar's accept goal with its item) while the app's light blue Polestar row is picked
-- (WC.pnav.psOn, the one "row holds" reader) is Y's quest item, used from the bags out of a fight with nothing targeted ("wc-qitem-u" = "bag"); not held, or the
-- row not picked: no.
-- A target's own quest item (m74) comes first. Armed out of combat, as m74; looked at again once a second when the step or pick changes.
-- QI-PS-BEGIN (pure: tools/test_smarty.py) ps = WC.pstep.last, picked = the row is picked -> the entry, or nil
OV.qiStarter = function(ps, picked)
    if picked ~= true or type(ps) ~= "table" or ps.none or ps.ih ~= true or type(ps.it) ~= "number" or ps.it <= 0 then return nil end
    return { item = ps.it, icon = type(ps.ic) == "number" and ps.ic or nil, q = type(ps.q) == "number" and ps.q or 0,
        name = type(ps.itn) == "string" and ps.itn or nil, ps = true }
end
-- QI-PS-END
function OV.qiPsTick()
    local ps = type(WC.pstep) == "table" and WC.pstep.last or nil
    local on = type(WC.pnav) == "table" and type(WC.pnav.psOn) == "function" and WC.pnav.psOn() or false
    local sig = tostring(on) .. "|" .. tostring(type(ps) == "table" and ps.it or "") .. "|" .. tostring(type(ps) == "table" and ps.ih or "")
    if sig == OV.qiPsSig then return end
    OV.qiPsSig = sig
    pcall(OV.qiApply)
end
if C_Timer and C_Timer.NewTicker then C_Timer.NewTicker(1, function() pcall(OV.qiPsTick) end) end
OV.qiF = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_TARGET_CHANGED", "PLAYER_SOFT_INTERACT_CHANGED", "QUEST_LOG_UPDATE", "BAG_UPDATE_DELAYED",
                     "PLAYER_REGEN_ENABLED", "PLAYER_ENTERING_WORLD", "SUPER_TRACKING_CHANGED" }) do
    pcall(function() OV.qiF:RegisterEvent(e) end)
end
OV.qiF:SetScript("OnEvent", function()
    if OV.qiSoon then return end
    OV.qiSoon = true
    C_Timer.After(0.15, function() OV.qiSoon = nil; pcall(OV.qiApply) end)
end)
-- m71 NOT ENOUGH MANA, MARKED (the user: "Now that we have an Idea of my mana, can we better track when I am too low on mama for spells?",
-- then "Mark spells"). The app's own spell pictures (the spell wheel, the Spellbook, the class radials, Smart buffs' rows) get the
-- game's blue out-of-mana look; the bars already have it (the game's own IsUsableAction notEnoughMana, plain on this client). Here:
-- every spell those surfaces show - the book's spells, Smart buffs' list - checked once a second and on SPELL_UPDATE_USABLE:
-- C_Spell.IsSpellUsable's noMana when it is plain (the game's own answer), else m70's mana (plain or modelled) against the spell's
-- mana cost (C_Spell.GetSpellPowerCost). ONE `nomana` document { ids, src } only when the set changes. Read only.
function OV.nmBool(v)
    if type(issecretvalue) == "function" then local ok, q = pcall(issecretvalue, v); if not ok or q then return nil end end
    if type(WC.isPlain) == "function" and not WC.isPlain(v) then return nil end
    if type(v) == "boolean" then return v end
    return nil
end
function OV.nmCost(id)
    local costs = T(function() return C_Spell.GetSpellPowerCost(id) end)
    if type(costs) ~= "table" then return nil end
    for _, c in ipairs(costs) do
        local ty, cost = T(function() return c.type end), OV.hmPlain(T(function() return c.cost end))
        if ty == 0 and cost then return cost end
    end
    return nil
end
function OV.nmCheck()
    local ids, seen = {}, {}
    local ok, list = pcall(function() return type(WC.spellsBindableList) == "function" and WC.spellsBindableList() or {} end)
    for _, e in ipairs(ok and type(list) == "table" and list or {}) do if e.id and not e.pet and not seen[e.id] then seen[e.id] = true; ids[#ids + 1] = e.id end end   -- m163: the player's mana only
    for _, e in ipairs(OV.sbList or {}) do if e.id and not seen[e.id] then seen[e.id] = true; ids[#ids + 1] = e.id end end
    local v = OV.smartVitals()
    local mana = (v.mpSrc and v.mpSrc ~= "none") and v.mp or nil
    local usable = (C_Spell and C_Spell.IsSpellUsable) or _G.IsUsableSpell
    local out, game, model = {}, false, false
    for _, id in ipairs(ids) do
        local nm
        if usable then
            local okU, _, noMana = pcall(usable, id)
            if okU then nm = OV.nmBool(noMana) end
        end
        if nm ~= nil then
            game = true
            if nm then out[#out + 1] = id end
        elseif mana then
            local cost = OV.nmCost(id)
            if cost and cost > mana then out[#out + 1] = id; model = true end
        end
    end
    table.sort(out)
    local sig = table.concat(out, ",")
    if sig == OV.nmSig then return end
    OV.nmSig = sig
    WC.send(WC.encode({ type = "nomana", v = PV, ids = out, src = game and (model and "mixed" or "game") or (model and "model" or "none") }))
    WC.push()
end
OV.nmF = CreateFrame("Frame")
for _, e in ipairs({ "SPELL_UPDATE_USABLE", "ACTIONBAR_UPDATE_USABLE", "SPELLS_CHANGED" }) do pcall(function() OV.nmF:RegisterEvent(e) end) end
OV.nmF:SetScript("OnEvent", function()
    if OV.nmSoon then return end
    OV.nmSoon = true
    C_Timer.After(0.3, function() OV.nmSoon = nil; pcall(OV.nmCheck) end)
end)
-- m33: the bags and the Mount Journal change the Extra tab's lists: a doc soon (no router work for these)
local fx = CreateFrame("Frame")
for _, e in ipairs({ "BAG_UPDATE_DELAYED", "NEW_MOUNT_ADDED", "MOUNT_JOURNAL_USABILITY_CHANGED" }) do pcall(function() fx:RegisterEvent(e) end) end
fx:SetScript("OnEvent", function() soon() end)
local missing = {}
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then pcall(function() WC.send(WC.encode({ type = "cap", padmap = PV, missingEvents = missing })) end) end

-- the map on login and on a manual snapshot (not on every heartbeat: it changes only when a button does)
if type(WC.snapshot) == "function" then
    hooksecurefunc(WC, "snapshot", function(reason) if reason == "login" or reason == "manual" then emit(true) end end)
end


-- m51 THE SETTINGS' OWN SAVE FILE, KEPT BY THE APP (the user's pick after test22, "Write the add-on's save file"): this client writes
-- SavedVariables only on a clean exit, and Android kills it, so nothing the player set ever reached the disk. Every 5 s (and at once
-- at login) each of OUR saved tables is written out as Lua source - sorted keys, plain values only - and sent as `svkeep` when it
-- changed (m187: the 5 s pack only after a tap, a click, a fight's end or a new world, never in a fight, else every 30 s: svkeepTick); the app keeps it in Documents/DS Forever and writes OUR OWN WowCompanion*.lua before the next game start, only when the
-- game has nothing newer. Left out: what is not a setting (crash-recovery key state, probes, learned cooldowns, chat lines).
do
    -- m186 (issue 555's side finding): smartModel is Smart Y's health / mana estimate kept for a /reload (OV.hmStep, rewritten with the
    -- server time EVERY 10 s, read back only within 10 minutes): not a setting, and it made a fresh svkeep every 10 s - while streaming
    -- the Thor merged "1 changed" and rotated its 5 dated sync backups away within a minute
    local SKIP = { WowCompanionSpellsDB = { keyProbe = true, faceSwap = true, faceCd = true, combatFace = true, smartModel = true },
                   WowCompanionDB = { chatTop = true } }
    local VARS = { "WowCompanionSpellsDB", "WowCompanionDB" }
    local last = {}
    local function keyLess(a, b)
        local ta, tb = type(a), type(b)
        if ta ~= tb then return ta < tb end
        if ta == "number" or ta == "string" then return a < b end
        return tostring(a) < tostring(b)
    end
    local function ser(v, depth, skip)
        local t = type(v)
        if t == "number" then
            if v ~= v or v == math.huge or v == -math.huge then return nil end
            if v == math.floor(v) and math.abs(v) < 2 ^ 53 then return string.format("%d", v) end
            return string.format("%.17g", v)
        elseif t == "string" then return string.format("%q", v)
        elseif t == "boolean" then return tostring(v)
        elseif t ~= "table" or depth > 12 then return nil end
        local keys = {}
        for k in pairs(v) do
            local kt = type(k)
            if (kt == "string" or kt == "number") and not (skip and skip[k]) then keys[#keys + 1] = k end
        end
        table.sort(keys, keyLess)
        local out, n = {}, 0
        for _, k in ipairs(keys) do
            local sv, c = ser(v[k], depth + 1)
            local sk = ser(k, depth + 1)
            if sv and sk then out[#out + 1] = "[" .. sk .. "]=" .. sv; n = n + (c or 1) end
        end
        return "{" .. table.concat(out, ",") .. "}", n
    end
    local function send(force)
        for _, var in ipairs(VARS) do
            local db = _G[var]
            local src, n = ser(type(db) == "table" and db or {}, 0, SKIP[var])
            if src and (force or src ~= last[var]) then
                last[var] = src
                WC.send(WC.encode({ type = "svkeep", v = PV, var = var, n = n or 0, lua = src }))
            end
        end
    end
    -- m51: test22's restore put Lightning Shield (324) as a PLAIN spell on the game's bar slot 181, where the player's own Earthbind Totem
    -- (2484) was (test22_General.log 21:18:51-55). The user's pick: undo it automatically, once, out of combat, ONLY while 181 still holds
    -- exactly that spell for that character; anything else is left alone. Logged (`padfix`).
    local FIX = { who = "Yes-Classic Beta PvE", slot = 181, bad = 324, good = 2484 }
    local function fix181()
        if inCombat() or whoKey() ~= FIX.who then return end
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local db = _G.WowCompanionSpellsDB
        if db.fix181 then return end
        local okA, kind, id = pcall(GetActionInfo, FIX.slot)
        local what = "left alone (" .. tostring(okA and kind) .. " " .. tostring(okA and id) .. ")"
        if okA and kind == "spell" and id == FIX.bad then
            local bslot = type(WC.spellsBookSlotOf) == "function" and WC.spellsBookSlotOf(FIX.good) or nil
            CALL(function() return ClearCursor() end)
            if bslot then
                CALL(function() return C_SpellBook.PickupSpellBookItem(bslot, BANK_PLAYER) end)
                CALL(function() return (WC.slotPlace or PlaceAction)(FIX.slot) end)
                what = "Earthbind Totem put back"
            else
                CALL(function() return (WC.slotPickup or PickupAction)(FIX.slot) end)
                what = "Lightning Shield taken off (Earthbind Totem not in the book)"
            end
            CALL(function() return ClearCursor() end)
        end
        db.fix181 = true
        WC.send(WC.encode({ type = "padfix", v = PV, slot = FIX.slot, what = what }))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
    end
    -- m187 THE PACK ONLY AFTER A CHANGE (see the tag): st.dirty = something may have changed since the last pack. The signals are
    -- cheap reads (a counter, a few plain events); the pack itself stays m51's (the same text compare, so nothing unchanged is sent).
    -- In a function of its own: this file's main chunk is at Lua's 200-local limit
    WC.svKeep = (function()
        local st = { dirty = true, at = -1, taps = -1, packs = 0, skips = 0 }
        local K = { send = send, ser = ser, fix181 = fix181, FIX = FIX, state = st, SAFETY_S = 30 }
        local function tapsNow()
            local p = type(WC.pad) == "table" and type(WC.pad.rx) == "table" and WC.pad.rx.n or nil
            return type(p) == "number" and p or -1
        end
        function K.tick()
            local n = tapsNow()
            if n ~= st.taps then st.taps = n; st.dirty = true end
            if inCombat() then st.skips = st.skips + 1; return end                  -- a fight: never packed (its end marks dirty)
            local okT, t = pcall(GetTime)
            t = okT and type(t) == "number" and t or 0
            if not st.dirty and st.at >= 0 and t - st.at < K.SAFETY_S then st.skips = st.skips + 1; return end
            st.dirty = false
            st.at = t
            st.packs = st.packs + 1
            send(false)
        end
        local f = CreateFrame("Frame")
        for _, e in ipairs({ "GLOBAL_MOUSE_UP", "PLAYER_REGEN_ENABLED", "PLAYER_ENTERING_WORLD", "LOADING_SCREEN_DISABLED",
                             "ACTIVE_TALENT_GROUP_CHANGED", "PLAYER_SPECIALIZATION_CHANGED" }) do
            pcall(function() f:RegisterEvent(e) end)
        end
        f:SetScript("OnEvent", function() st.dirty = true end)
        return K
    end)()
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        pcall(C_Timer.NewTicker, 5, function() local k = WC.svKeep; if type(k) == "table" and k.tick then pcall(k.tick) end end)
    end
end

-- ---------------------------------------------------------------- m175 RESET TO DEFAULTS
-- The user, 2026-11-19 (a player's pushed setting raised the device's temperature by about 10 degrees): "DS Forever needs reset to
-- defaults buttons, split into four" - Settings > General > Reset (the app's ResetPlan holds the inventory; this is the add-on's half).
-- The app's ask comes as ONE tap on the pause row (Radial pr3: columns 20-27, WC.dsfReset(col)): 20 + code, code 0 settings (the
-- account-wide Top screen switches kept here), 1 layouts, 2 skills, 3 everything; + 4 = every character (layouts / skills), else the
-- character playing now only. Out of combat only (a fight: refused, nothing changed). The stores go (nil: each one's own default comes
-- back the next time it is read; the DS WoW toolbar back to its default ON), then our saved tables are sent at once (m51) and the app
-- answers with the game's own Reload (F12): every room reads its stores again and the router is armed from them, the established
-- route. Nothing of the game's own is touched (bars, bindings, macros, CVars: the leave-no-trace rule). Answer: {type = "dsfreset"}.
do
    local SPELLS = {
        layouts = { "dpad", "rbm", "ctop", "ctcb", "ctsw" },                      -- m178: the DS toolbar's mirror bit (none = off); m179: the top-screen combat bar's flag; m187: its cast bar's screen; m190: its swing
        skills = { "faceBy", "fightBy", "formFightBy", "cmdBy", "binds", "stickBy", "attackBy", "ccOff", "lowPickBy", "smartOn",
                   "smartBuffs", "partyBy", "radialPins", "sradials", "sradial", "castBar", "castBarFight", "castBarParty", "holdBy",
                   "castBar2", "castBar3" },   -- m176; m190: the hold spells; More bars: tap-to-cast bars 2 and 3
    }
    local DBK = {
        layouts = { "lay", "hubSw", "hubLy", "meters", "prdY", "prdS", "prdW" },
        skills = { "bagBinds" },
        settings = { "compass", "hideTips", "aggroRings", "lootTop" },
    }
    local DEFAULT = { dpad = true }
    local KINDS = { [0] = { settings = true }, [1] = { layouts = true }, [2] = { skills = true },
                    [3] = { settings = true, layouts = true, skills = true } }
    local function isChar(k) return type(k) == "string" and k:find("-", 2, true) ~= nil end
    -- one per-character store: this character's entry (or, [all], every character's) back to its default; how many changed
    local function clearStore(db, key, me, all)
        local t = db[key]
        if type(t) ~= "table" then return 0 end
        local n, def = 0, DEFAULT[key]
        if all then
            local ks = {}
            for c in pairs(t) do if isChar(c) then ks[#ks + 1] = c end end
            for _, c in ipairs(ks) do if t[c] ~= def then t[c] = def; n = n + 1 end end
        elseif me and t[me] ~= nil and t[me] ~= def then
            t[me] = def; n = 1
        end
        return n
    end
    local function run(col)
        local code, all = (col - 20) % 4, col >= 24
        local kinds = KINDS[code]
        if not kinds or col < 20 or col > 27 then return false, "unknown column", 0 end
        if inCombat() then return false, "combat", 0 end
        local me = whoKey()
        if not me and not all and (kinds.layouts or kinds.skills) then return false, "no character", 0 end
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        if type(_G.WowCompanionDB) ~= "table" then _G.WowCompanionDB = {} end
        local sp, db, n = _G.WowCompanionSpellsDB, _G.WowCompanionDB, 0
        for kind in pairs(kinds) do
            for _, k in ipairs(SPELLS[kind] or {}) do n = n + clearStore(sp, k, me, all) end
            for _, k in ipairs(kind == "settings" and {} or (DBK[kind] or {})) do n = n + clearStore(db, k, me, all) end
        end
        if kinds.settings then
            for _, k in ipairs(DBK.settings) do if db[k] ~= nil then db[k] = nil; n = n + 1 end end
        end
        if WC.svKeep then pcall(WC.svKeep.send, true) end
        return true, nil, n
    end
    function WC.dsfReset(col)
        local okc, ok, why, n = pcall(run, col)
        WC.send(WC.encode({ type = "dsfreset", v = PV, col = col, ok = okc and ok == true, why = (not okc and "error") or why, n = n or 0 }))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
    end
    WC.dsfResetKeys = { spells = SPELLS, db = DBK, default = DEFAULT }
end

-- ---------------------------------------------------------------- m77 PARTY MODE (the lead's contract PARTY_BUILD.md; the ADD-ON half)
-- The user's rulings (party_mode/SPEC_DRAFT.md, v10 / v13 / v17 / v18; FEASIBILITY.md "DESIGN CHANGES FORCED"): Select toggles Party
-- mode; while it is on every press of the 8 router keys goes to OUR secure button WowCompanionPartyPad (the router's PRE, room mode
-- first): the D-pad moves the box over the party (you first, then party1..4), A / X and the ZL / ZR chords cast the slot's spell ON the
-- boxed member (CastSpellByName(spell, unit): the game's target never changes), Y opens the member's player menu (the app's mirror) or
-- casts its in-combat spell / Smart Y's party buff, B turns Party mode off. No trace: our own secure buttons, override bindings on our
-- own owner (the router's header), data only in WowCompanionSpellsDB.partyBy[name-realm]; nothing of Blizzard's window code is run.
-- One main-chunk local (the chunk is at Lua's 200): everything lives in partyMode()'s own scope and on OV.pm.
local function partyMode()
    local PM = { n = 0, rs = 0 }
    OV.pm = PM
    -- F.ROUTER's order (Interact.lua): the 8 router buttons by position; the pad's frame refs wc-r-1..8 follow it
    PM.ORDER = { 8, 7, 5, 6, 1, 2, 3, 4 }
    PM.KEYNAME = { [1] = "PADDLEFT", [2] = "PADDUP", [3] = "PADDRIGHT", [4] = "PADDDOWN", [5] = "PAD3", [6] = "PAD4", [7] = "PAD2", [8] = "PAD1" }
    PM.PAD, PM.TOGGLE, PM.ON, PM.OFF, PM.MDONE = "WowCompanionPartyPad", "WowCompanionPartyToggle", "WowCompanionPartyOn",
        "WowCompanionPartyOff", "WowCompanionPartyMenuDone"
    PM.CNT = "WowCompanionPartyCount"                                            -- m129: the roster's driver
    PM.MHOLD = "WowCompanionPartyMenuHold"                                       -- m157: a wheel opened by touch takes the pad's presses
    PM.pickW, PM.pickSent = {}, {}                                                -- m130: the wrapped pick cells, their last sent press
    PM.U = { [0] = "player", "party1", "party2", "party3", "party4" }
    PM.PET_COL = 5                                                               -- m131: the pet's pick cell (party col 5; i 5 in the docs)
    PM.U[PM.PET_COL] = "pet"
    -- THE ONE SWITCH (THE USER'S RULINGS 2026-10-28: Party mode turns OFF when you leave Home - a room, a Home module full screen -
    -- and ANYTHING that takes the controller ends it: the pause wheel, the bar cursor, a game window such as a vendor or loot).
    -- true = OUT OF COMBAT, whenever the router steps aside for a capture holder or a game window, the add-on turns Party mode off
    -- (PM.set(nil): the 8 router buttons and the pad lose wc-party; the party document says on false; the router binds today's plan
    -- when the taker lets go). false = suspended only (`aside`).
    -- m132 (the user, 2026-11-11, a healer: "Party mode needs to be usable in combat for healers. Locking it is retarded"): NEVER IN A
    -- FIGHT. A fight's start carries every key and Select (no game window steps the router aside then, routerBind), nothing taken in
    -- the fight is noted and nothing turns it off at its end (m77's fight "taker" route is gone, the app's off taps too): a room that
    -- holds in a fight only SUSPENDS it (room mode first, PRE). And a PROMPT (a loot roll, a static popup, a ready check) only suspends
    -- it out of combat as well: the router steps aside so A answers it, and Party mode is back when it closes.
    PM.OFF_WHEN_ASIDE = true
    -- m133 (review): the controller-mode roll frame (GamepadGroupLootRollFrame, a managed frame) and every GroupLootFrame too
    -- (Dialogs.lua's ROLL_FRAMES); Interact's "dialogs" capture (the companion's mirror of a static popup) is a prompt as well
    PM.PROMPTS = { GamepadGroupLootRollFrame = true, GroupLootFrame1 = true, GroupLootFrame2 = true, GroupLootFrame3 = true,
                   GroupLootFrame4 = true, StaticPopup1 = true, StaticPopup2 = true, StaticPopup3 = true, StaticPopup4 = true,
                   ReadyCheckFrame = true }
    PM.PROMPT_HOLDERS = { dialogs = true }
    -- m225 PODS PAUSE PARTY MODE (the user's pick 2026-12-07, "Show where uncovered": "while a pod is open Party mode pauses (not
    -- ends)"): in single screen mode (R.singleOn) the rooms that open as pods over the game - Quests ("pad:quests"), the Map ("pad:map",
    -- Map.lua's own "map") and Bags ("bags") - only SUSPEND Party mode, as a prompt does: the router steps aside while the pod holds,
    -- Party mode stays on, and the router binds it again when the pod lets go. Two screens: unchanged (a room still ends it)
    PM.POD_HOLDERS = { ["pad:quests"] = true, ["pad:map"] = true, map = true, bags = true }
    function PM.podHolds(h)
        if type(h) ~= "string" or not PM.POD_HOLDERS[h] then return false end
        local ok, on = pcall(R.singleOn)
        return ok and on == true
    end
    -- a taker (out of combat): a capture holder that is not a prompt's (nor m225's pod in single screen mode), or a game window that is
    -- not one of PM.PROMPTS
    function PM.takerNow()
        local ok, st = pcall(function() return WC.capture.state() end)
        local h = ok and type(st) == "table" and st.holder or nil
        return (type(h) == "string" and h ~= "" and not PM.PROMPT_HOLDERS[h] and not PM.podHolds(h)) or windowOpen(PM.PROMPTS) ~= nil
    end

    -- PARTY-NAV-BEGIN (pure; tools/test_party.py checks it against its NAV table and against the PARTYPAD snippet's copy)
    -- m134 THE PLAYER / PET ROW (the user, 2026-11-11, after using 1428: "the player is too small and the pet is too big. I think the
    -- pet should be to the right of the player"): the n entries (you, your pet while one exists, party1..4) in rows: the FIRST row is
    -- you alone (no pet) or you + the pet on your right (h = 1 or 2 cells); the k = n - h party members fill the rows under it by the
    -- adaptive rule among themselves - 1 or 2: one full row each; 3: one full row, then a shared one; 4: two shared rows (2x2). So
    -- after the first row the next f entries are full rows (f = k up to 2, else 4 - k) and the rest come in pairs, left then right.
    -- Up / Down go a row (a shared row into a full one: that cell; a full row into a shared one: its LEFT cell; shared to shared: the
    -- same side), Left / Right only inside a shared row; no wrap. The same body runs in the PARTYPAD snippet (no closures there) and in
    -- the app's PartyModel.nav.
    -- n entries, box = the picked index (1 = you), dir = "up" / "down" / "left" / "right", pet = a pet is out (the second entry);
    -- -> the new index (= box: no move)
    OV.partyNav = function(n, box, dir, pet)
        local nb = box
        local h = 1
        if pet then h = 2 end
        if h > n then h = n end
        local k = n - h
        local f = k
        if k > 2 then f = 4 - k end
        local rs, rw = 1, h
        if box > h + f then
            rw = 2
            rs = box - (box - h - f - 1) % 2
        elseif box > h then
            rs, rw = box, 1
        end
        local side = box - rs
        if dir == "left" and side == 1 then nb = rs
        elseif dir == "right" and rw == 2 and side == 0 then nb = rs + 1
        elseif dir == "up" and rs > 1 then
            local ps, pw = rs - 1, 1
            if rs - 1 <= h then ps, pw = 1, h
            elseif rs - 1 > h + f then ps, pw = rs - 2, 2 end
            nb = ps
            if pw == 2 and rw == 2 then nb = ps + side end
        elseif dir == "down" and rs + rw <= n then
            local ns = rs + rw
            nb = ns
            if ns > h + f and rw == 2 then nb = ns + side end
        end
        return nb
    end
    -- PARTY-NAV-END

    -- THE PARTY PAD (restricted Lua; the router's /click delivers the key's name as the button, "1" / "0" as the edge). The key-down only:
    -- the key-up changes nothing, so whichever edge the secure template acts on, it acts ONCE.
    -- m131: the entries are you, the pet ([@pet,exists]) and party1..4; every snippet walks them in that order (box -> wc-u)
    PM.PARTYPAD = [=[
    if not down then return end
    self:SetAttribute("type", nil)
    self:SetAttribute("spell", nil)
    self:SetAttribute("unit", nil)
    self:SetAttribute("wc-k", "none")
    local pos = self:GetAttribute("wc-kp-" .. (button or "")) or 0
    self:SetAttribute("wc-key", self:GetAttribute("wc-kn-" .. pos))
    local lt, rt = false, false
    local st = GetGamePadState and GetGamePadState()
    local bt = st and st.buttons
    if bt then
        local li, ri = self:GetAttribute("wc-lt"), self:GetAttribute("wc-rt")
        lt = (li and bt[li]) and true or false
        rt = (ri and bt[ri]) and true or false
    end
    local ly = ""
    if lt and not rt then ly = "zl" elseif rt and not lt then ly = "zr" end
    self:SetAttribute("wc-ly", ly)
    local pet = SecureCmdOptionParse("[@pet,exists] 1") == "1"
    local n = 1
    if pet then n = n + 1 end
    for i = 1, 4 do
        if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then n = n + 1 end
    end
    local box = self:GetAttribute("wc-box") or 1
    if box > n then box = n end
    if box < 1 then box = 1 end
    local menu = self:GetAttribute("wc-pmenu")
    local kind = nil
    local moved = false
    if pos >= 1 and pos <= 4 then
        if menu then
            kind = "key"
        else
            local dir = (pos == 1 and "left") or (pos == 2 and "up") or (pos == 3 and "right") or "down"
            -- PARTY-NAV-BODY-BEGIN
        local nb = box
        local h = 1
        if pet then h = 2 end
        if h > n then h = n end
        local k = n - h
        local f = k
        if k > 2 then f = 4 - k end
        local rs, rw = 1, h
        if box > h + f then
            rw = 2
            rs = box - (box - h - f - 1) % 2
        elseif box > h then
            rs, rw = box, 1
        end
        local side = box - rs
        if dir == "left" and side == 1 then nb = rs
        elseif dir == "right" and rw == 2 and side == 0 then nb = rs + 1
        elseif dir == "up" and rs > 1 then
            local ps, pw = rs - 1, 1
            if rs - 1 <= h then ps, pw = 1, h
            elseif rs - 1 > h + f then ps, pw = rs - 2, 2 end
            nb = ps
            if pw == 2 and rw == 2 then nb = ps + side end
        elseif dir == "down" and rs + rw <= n then
            local ns = rs + rw
            nb = ns
            if ns > h + f and rw == 2 then nb = ns + side end
        end
            -- PARTY-NAV-BODY-END
            if nb ~= box then moved = true end
            box = nb
            kind = "move"
        end
    end
    self:SetAttribute("wc-box", box)
    self:SetAttribute("wc-cnt", n)
    local u, c = "player", 1
    if pet then
        c = c + 1
        if c == box then u = "pet" end
    end
    for i = 1, 4 do
        if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then
            c = c + 1
            if c == box then u = "party" .. i end
        end
    end
    self:SetAttribute("wc-u", u)
    if kind then
        self:SetAttribute("wc-k", kind)
        -- m134 HIGHLIGHTING = TARGETING (the user, 2026-11-11: "highlighting it should target"): the pick that moved is targeted in
        -- this same secure click (the cast path's own way: type + unit), in a fight too; a press at an edge moves nothing, targets nothing
        if moved then
            self:SetAttribute("type", "target")
            self:SetAttribute("unit", u)
        end
        return
    end
    if pos == 7 then
        if menu then self:SetAttribute("wc-k", "key") return end
        local rn = self:GetAttribute("wc-rn") or 0
        for i = 1, rn do
            local r = self:GetFrameRef("wc-r-" .. i)
            if r then r:SetAttribute("wc-party", nil) end
        end
        self:SetAttribute("wc-party", nil)
        self:SetAttribute("wc-k", "off")
        return
    end
    local b = (pos == 8 and "a") or (pos == 5 and "x") or (pos == 6 and "y") or nil
    if not b then return end
    if lt and rt then return end
    if menu then self:SetAttribute("wc-k", "key") return end
    local spell = nil
    if b == "y" and ly == "" then
        if SecureCmdOptionParse("[combat] 1") == "1" then
            -- m132: in a fight Y never opens the player menu (its sub-state would hold every press until MENU DONE): the In combat
            -- action, else Smart Y's party buff armed for this member before the fight, else Target
            local py = self:GetAttribute("wc-py")
            local fromPb = false
            if not py then py = self:GetAttribute("wc-pb-" .. u); fromPb = py and true or false end
            if py and SecureCmdOptionParse("[@" .. u .. ",help,nodead] 1") == "1" then spell = py end
            -- m133 (review): Smart Y's pick casts ONCE a fight per member (the auras are not read in the lockdown, so a second press
            -- would cast it again on a member who has it); the fight's end arms the picks again (PM.smartApply)
            if spell and fromPb then self:SetAttribute("wc-pb-" .. u, nil) end
            if not spell then
                self:SetAttribute("type", "target")
                self:SetAttribute("unit", u)
                self:SetAttribute("wc-u", u)
                self:SetAttribute("wc-k", "target")
                return
            end
        else
            local pb = self:GetAttribute("wc-pb-" .. u)
            if pb and SecureCmdOptionParse("[@" .. u .. ",nodead] 1") == "1" then spell = pb end
        end
        if not spell then
            -- m168 (the user, 2026-11-16: "pressing y on a pet in party mode does not open its radial"): the pet's wheel (Quests'
            -- petRows, m157's hold) opens by Y as a player's does; a dead pet has no menu (petRows): nothing happens
            if u == "pet" and SecureCmdOptionParse("[@pet,dead] 1") == "1" then return end
            self:SetAttribute("wc-pmenu", true)
            self:SetAttribute("wc-u", u)
            self:SetAttribute("wc-k", "menu")
            return
        end
    else
        spell = self:GetAttribute("wc-ps-" .. ly .. b)
    end
    self:SetAttribute("wc-u", u)
    if spell then
        self:SetAttribute("type", "spell")
        self:SetAttribute("spell", spell)
        self:SetAttribute("unit", u)
        self:SetAttribute("wc-k", "cast")
    end
]=]
    -- Select's toggle and the party row's ON / OFF cells: "wc-party" on the 8 router buttons and on the pad (toggle reads the PAD's)
    PM.PARTYFLIP = [=[
    local set = self:GetAttribute("wc-set")
    local pad = self:GetFrameRef("wc-pad")
    local v = nil
    if set == "on" then v = true
    elseif set == "toggle" then
        if not (pad and pad:GetAttribute("wc-party")) then v = true end
    end
    local rn = self:GetAttribute("wc-rn") or 0
    for i = 1, rn do
        local r = self:GetFrameRef("wc-r-" .. i)
        if r then r:SetAttribute("wc-party", v) end
    end
    if pad then
        pad:SetAttribute("wc-party", v)
        pad:SetAttribute("wc-pmenu", nil)
        pad:SetAttribute("wc-k", v and "on" or "off")
        if v then
            local pet = SecureCmdOptionParse("[@pet,exists] 1") == "1"
            local n, u, c = 1, "player", 1
            if pet then n = n + 1 end
            for i = 1, 4 do
                if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then n = n + 1 end
            end
            local box = pad:GetAttribute("wc-box") or 1
            if box > n then box = n end
            if box < 1 then box = 1 end
            if pet then
                c = c + 1
                if c == box then u = "pet" end
            end
            for i = 1, 4 do
                if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then
                    c = c + 1
                    if c == box then u = "party" .. i end
                end
            end
            pad:SetAttribute("wc-box", box)
            pad:SetAttribute("wc-cnt", n)
            pad:SetAttribute("wc-u", u)
        end
    end
]=] .. OV.fbSnip("nil")                -- m133: Party mode switched on / off (also mid-fight): the fight layer's chords follow (m77 rule)
    -- m129 ONE PICK (party_design.md A.2): the roster changed (a state driver, in fights too): the pick re-clamped over the members
    -- there now and wc-u set from it, so the bottom's box and the top's ring never point at two people
    -- m131: a second driver on the pet (out / gone); the picked unit is KEPT while it is still there (its index moves with the pet),
    -- else the box clamps as before
    PM.CNT_DRIVER = "[@party4,exists]5;[@party3,exists]4;[@party2,exists]3;[@party1,exists]2;1"
    PM.PET_DRIVER = "[@pet,exists]1;0"
    PM.PARTYCNT = [=[
    local pad = self:GetFrameRef("wc-pad")
    if not pad then return end
    if stateid == "cnt" and SecureCmdOptionParse("[combat] 1") == "1" then
        for i = 1, 4 do pad:SetAttribute("wc-pb-party" .. i, nil) end
    end
    local pet = SecureCmdOptionParse("[@pet,exists] 1") == "1"
    local was = pad:GetAttribute("wc-u")
    local n, keep = 1, nil
    if was == "player" then keep = 1 end
    if pet then
        n = n + 1
        if was == "pet" then keep = n end
    end
    for i = 1, 4 do
        if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then
            n = n + 1
            if was == "party" .. i then keep = n end
        end
    end
    local box = keep or pad:GetAttribute("wc-box") or 1
    if box > n then box = n end
    if box < 1 then box = 1 end
    local u, c = "player", 1
    if pet then
        c = c + 1
        if c == box then u = "pet" end
    end
    for i = 1, 4 do
        if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then
            c = c + 1
            if c == box then u = "party" .. i end
        end
    end
    pad:SetAttribute("wc-box", box)
    pad:SetAttribute("wc-cnt", n)
    pad:SetAttribute("wc-u", u)
]=]
    -- m129 A PLATE'S TAP (party_design.md C, Touch): Party mode off = Target the member; the picked member = the Touch action (Target,
    -- or the Touch spell); another member = the pick moves there (wc-box + wc-u on the pad through its frame ref, the write PARTYFLIP
    -- already makes), nothing cast. Decided here, so a late document never turns a pick into a Target or the other way round.
    -- m130 (review, 2026-11-11): the snippet sits on the party row's OWN cells 0-4 (a wrap), never behind a "click" relay: a relayed
    -- Click(button) may come without its down flag, and with ActionButtonUseKeyDown on the delegate's own Target / spell then fired on
    -- neither edge; the cell's own type target / spell is the path the old cells proved. And ONE DECISION A PRESS: the cell hears its
    -- down AND its up (and on this device sometimes two downs, pad5), so the first edge decides and keeps it (wc-pdec), the later edges
    -- re-use it, the up clears it. Without that the down moved the pick and the up saw it picked and cast the Touch action.
    -- m131: the pet's own cell (party col 5, wc-pu "pet") in the same walk: you, the pet, party1..4
    -- m150 SMART RES (the user, 2026-11-13: "enable pressing dead team members on touch if they are dead and I am playing a class with a
    -- res"): a cell armed with wc-res (PM.resArm, out of combat) and its member dead ([@unit,dead]; the pet's cell: dead, or gone - a
    -- Hunter's dead pet leaves no unit) casts the res on it first, Party mode on or off; in a fight only a wc-resc spell (Rebirth, Revive
    -- Pet), else nothing (k "nores": the app's note)
    -- m216: the pet's cell with no pet out casts wc-pgone (PM.resArm, out of combat: Call Pet, or Revive Pet once the game said dead);
    -- a dead pet unit still [@pet,dead] -> wc-res (Revive Pet), in a fight too
    PM.PARTYPICK = [=[
    if self:GetAttribute("wc-pdec") then
        if not down then self:SetAttribute("wc-pdec", nil) end
        return
    end
    self:SetAttribute("type", nil)
    self:SetAttribute("spell", nil)
    self:SetAttribute("unit", nil)
    local pad = self:GetFrameRef("wc-pad")
    local u = self:GetAttribute("wc-pu")
    if not (pad and u) then return end
    local k = "none"
    local r = self:GetAttribute("wc-res")
    local gone = u == "pet" and SecureCmdOptionParse("[@pet,exists] 1") ~= "1"
    if gone then r = self:GetAttribute("wc-pgone") end
    if r and (gone or SecureCmdOptionParse("[@" .. u .. ",dead] 1") == "1") then
        if SecureCmdOptionParse("[combat] 1") == "1" and not self:GetAttribute("wc-resc") then
            k = "nores"
        else
            self:SetAttribute("type", "spell")
            self:SetAttribute("spell", r)
            if not gone then self:SetAttribute("unit", u) end
            k = "res"
        end
    elseif not pad:GetAttribute("wc-party") then
        self:SetAttribute("type", "target")
        self:SetAttribute("unit", u)
        k = "target"
    else
        local n, idx = 1, nil
        if u == "player" then idx = 1 end
        if SecureCmdOptionParse("[@pet,exists] 1") == "1" then
            n = n + 1
            if u == "pet" then idx = n end
        end
        for i = 1, 4 do
            if SecureCmdOptionParse("[@party" .. i .. ",exists] 1") == "1" then
                n = n + 1
                if u == "party" .. i then idx = n end
            end
        end
        if idx and pad:GetAttribute("wc-box") == idx and pad:GetAttribute("wc-u") == u then
            local t = self:GetAttribute("wc-touch")
            if t then
                self:SetAttribute("type", "spell")
                self:SetAttribute("spell", t)
            else
                self:SetAttribute("type", "target")
            end
            self:SetAttribute("unit", u)
            k = "touch"
        elseif idx then
            pad:SetAttribute("wc-box", idx)
            pad:SetAttribute("wc-cnt", n)
            pad:SetAttribute("wc-u", u)
            pad:SetAttribute("wc-k", "pick")
            -- m134 (the user, 2026-11-11: "highlighting it should target"): the plate that becomes the pick is targeted in this click
            self:SetAttribute("type", "target")
            self:SetAttribute("unit", u)
            k = "pick"
        end
    end
    self:SetAttribute("wc-pk", k)
    self:SetAttribute("wc-pseq", (self:GetAttribute("wc-pseq") or 0) + 1)
    if down then self:SetAttribute("wc-pdec", k) end
]=]
    PM.MENUDONE = [=[ local pad = self:GetFrameRef("wc-pad"); if pad then pad:SetAttribute("wc-pmenu", nil) end ]=]
    -- m157 (the user on build 1462: "pressing B in a player inspect radial opened from party mode does not close the radial as it
    -- should."): a member's (or the pet's) wheel opened by a HOLD on its plate puts the pad in the same menu sub-state as Y's menu, so
    -- every press (B included) is the wheel's `key` and never Party mode's own (B was Party mode off); MENU DONE ends it with the wheel.
    -- Only while Party mode is on (off, the pad is not bound: the app reads the presses itself)
    PM.MENUHOLD = [=[ local pad = self:GetFrameRef("wc-pad"); if pad and pad:GetAttribute("wc-party") then pad:SetAttribute("wc-pmenu", true) end ]=]

    local function A(f, k) return f and T(function() return f:GetAttribute(k) end) or nil end
    PM.A = A
    function PM.pad() return PM.f and PM.f.pad or nil end
    function PM.on() return A(PM.pad(), "wc-party") == true end
    -- m100 (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): the app's QOL > Experimental
    -- switch, through Hub's "uisw" 16 / 17 (WC.partyOk); absent = not allowed
    function PM.allowed() return WC.partyOk == true end
    WC.partyAllow = function(v)
        if v or not PM.on() or inCombat() then return end
        if PM.set(nil) then pcall(PM.flipped) end
    end

    -- the frames: made once, out of combat (a load inside a fight makes them at its end), never destroyed
    function PM.make()
        if PM.f then return true end
        if inCombat() then PM.makePending = true return false end
        local hdr = routerHeader()
        if not hdr then return false end
        local ok = pcall(function()
            local f = {}
            f.pad = CreateFrame("Button", PM.PAD, UIParent, "SecureActionButtonTemplate")
            f.pad:RegisterForClicks("AnyDown", "AnyUp")
            f.pad:SetAttribute("wc-box", 1)
            SecureHandlerWrapScript(f.pad, "OnClick", hdr, PM.PARTYPAD)
            f.pad:HookScript("PostClick", function(_, button, down) pcall(PM.afterPad, button, down) end)
            for _, x in ipairs({ { "toggle", PM.TOGGLE, false }, { "on", PM.ON, true }, { "off", PM.OFF, true } }) do
                local b = CreateFrame("Button", x[2], UIParent, "SecureActionButtonTemplate")
                -- Select's key: its down only (a toggle must not run twice); the cells' clicks (type "click"): both edges, the snippet is
                -- absolute there (a repeat is harmless)
                if x[3] then b:RegisterForClicks("AnyDown", "AnyUp") else b:RegisterForClicks("AnyDown") end
                b:SetAttribute("wc-set", x[1])
                SecureHandlerWrapScript(b, "OnClick", hdr, PM.PARTYFLIP)
                local set = x[1]
                b:HookScript("PostClick", function(_, _, down) pcall(PM.afterFlip, set, down) end)
                f[x[1]] = b
            end
            f.mdone = CreateFrame("Button", PM.MDONE, UIParent, "SecureActionButtonTemplate")
            f.mdone:RegisterForClicks("AnyDown", "AnyUp")
            SecureHandlerWrapScript(f.mdone, "OnClick", hdr, PM.MENUDONE)
            f.mhold = CreateFrame("Button", PM.MHOLD, UIParent, "SecureActionButtonTemplate")         -- m157
            f.mhold:RegisterForClicks("AnyDown", "AnyUp")
            SecureHandlerWrapScript(f.mhold, "OnClick", hdr, PM.MENUHOLD)
            -- m129: the roster's driver (m130: the plates' picks are the party row's own cells, PM.pickCell)
            f.cnt = CreateFrame("Frame", PM.CNT, UIParent, "SecureHandlerStateTemplate")
            f.cnt:SetAttribute("_onstate-cnt", PM.PARTYCNT)
            f.cnt:SetAttribute("_onstate-pet", PM.PARTYCNT)                     -- m131: the pet out / gone, in fights too
            PM.f = f
        end)
        PM.makePending = nil
        if ok and PM.f then pcall(PM.link) end
        if ok and PM.f and PM.row then pcall(PM.buildRow) end              -- m129: the pick cells need the pad's ref
        return ok and PM.f ~= nil
    end

    -- frame refs and the static attributes (out of combat; again whenever a router button is made: R.linkAll calls this)
    function PM.link()
        if inCombat() or not PM.f then return false end
        local f = PM.f
        local byPos = {}
        for _, x in ipairs(routerAll()) do byPos[x.pos] = x.b end
        local on = PM.on() or nil
        for _, h in ipairs({ f.pad, f.toggle, f.on, f.off, f.mdone, f.mhold }) do
            for i, pos in ipairs(PM.ORDER) do
                if byPos[pos] then pcall(SecureHandlerSetFrameRef, h, "wc-r-" .. i, byPos[pos]) end
            end
            h:SetAttribute("wc-rn", #PM.ORDER)
            pcall(SecureHandlerSetFrameRef, h, "wc-pad", f.pad)
            if R.hdr then pcall(SecureHandlerSetFrameRef, h, "wc-hdr", R.hdr) end    -- m133: PARTYFLIP flips the fight layer's chords
        end
        -- m232: B's binding in Party mode (its tap casts it on the pick: the router reads the pad's "wc-ps-b" / "wc-u")
        if byPos[7] then pcall(SecureHandlerSetFrameRef, byPos[7], "wc-ppad", f.pad) end
        -- m129: the picks (m130: the party row's cells 0-4) and the roster's driver write the pad through this ref
        PM.eachPick(PM.pickCell)
        if f.cnt then
            pcall(SecureHandlerSetFrameRef, f.cnt, "wc-pad", f.pad)
            if not PM.cntDriven then PM.cntDriven = pcall(RegisterStateDriver, f.cnt, "cnt", PM.CNT_DRIVER) end
            if not PM.petDriven then PM.petDriven = pcall(RegisterStateDriver, f.cnt, "pet", PM.PET_DRIVER) end
        end
        -- the key's name -> its position (the player's own keys first, the game's names as the fallback), and each position's own name
        for pos = 1, 8 do
            f.pad:SetAttribute("wc-kp-" .. PM.KEYNAME[pos], pos)
            f.pad:SetAttribute("wc-kn-" .. pos, PM.KEYNAME[pos])
        end
        for pos = 1, 8 do if R.keys[pos] then f.pad:SetAttribute("wc-kp-" .. R.keys[pos], pos) end end
        f.pad:SetAttribute("wc-lt", padIndex("PADLTRIGGER"))
        f.pad:SetAttribute("wc-rt", padIndex("PADRTRIGGER"))
        for _, b in pairs(byPos) do
            b:SetAttribute("wc-party-dest", PM.PAD)
            b:SetAttribute("wc-party", on)
        end
        return true
    end

    -- Party mode set from insecure code (out of combat only: PM.OFF_WHEN_ASIDE)
    function PM.set(v)
        if inCombat() or not PM.f then return false end
        v = v and true or nil
        for _, x in ipairs(routerAll()) do x.b:SetAttribute("wc-party", v) end
        PM.f.pad:SetAttribute("wc-party", v)
        PM.f.pad:SetAttribute("wc-pmenu", nil)
        return true
    end

    -- ---------------------------------------------------------------- partybox: every press Party mode takes, every on / off
    function PM.count()
        local n = PM.petHas() and 2 or 1                                -- m131: the pet counts
        for i = 1, 4 do if T(function() return UnitExists("party" .. i) end) == true then n = n + 1 end end
        return n
    end
    function PM.box()
        local pad = PM.pad()
        return {
            n = PM.n, on = PM.on(), box = A(pad, "wc-box") or 1, cnt = A(pad, "wc-cnt") or PM.count(), u = A(pad, "wc-u"),
            k = A(pad, "wc-k") or "none", key = A(pad, "wc-key"), ly = A(pad, "wc-ly") or "",
            sp = (A(pad, "type") == "spell") and A(pad, "spell") or nil, fight = fighting(), pm = A(pad, "wc-pmenu") == true,
        }
    end
    function PM.sendBox(kind)
        PM.n = PM.n + 1
        local b = PM.box()
        if kind then b.k = kind end
        WC.send(WC.encode({ type = "partybox", v = PV, b = b }))
        WC.push()
        return b
    end
    -- the pad's post-click (insecure, plain, in fights too): the press (down) only
    -- m133: a pick the secure code dropped in the fight (cast once, or the roster moved the tokens) leaves the app's partycfg too
    function PM.picksSync()
        if not (PM.f and PM.picks) then return end
        local drop = false
        for u in pairs(PM.picks) do
            if A(PM.f.pad, "wc-pb-" .. u) == nil then PM.picks[u] = nil; drop = true end
        end
        if not drop then return end
        local sig = {}
        for _, u in ipairs(PM.PB_UNITS) do if PM.picks[u] then sig[#sig + 1] = u .. "=" .. PM.picks[u].id end end
        PM.pickSig = table.concat(sig, ",")
        pcall(PM.sendCfg, "pick")
    end
    function PM.afterPad(button, down)
        if not down then return end
        pcall(PM.picksSync)
        local b = PM.sendBox()
        if b.k == "menu" and b.u and type(WC.pmenu) == "table" and type(WC.pmenu.read) == "function" then
            pcall(WC.pmenu.read, b.u, "party")
        end
        if b.k == "off" then PM.flipped() end
    end
    function PM.afterFlip(set, down)
        -- a cell's click may come as one edge or two: one partybox per flip (the toggle hears its down only)
        local now = GetTime()
        if PM.flipAt and now - PM.flipAt < 0.25 and PM.flipSet == set then return end
        PM.flipAt, PM.flipSet = now, set
        PM.sendBox()
        PM.flipped()
    end
    -- m129: a plate's tap went through its pick cell (m130: the cell itself): the box document says what it did (pick / touch / target; "none" = not in
    -- the group now)
    -- m130: once a press (the snippet counts its decisions in wc-pseq; the press's later edges re-use it and send nothing)
    function PM.afterPick(b)
        local q = A(b, "wc-pseq")
        if q == nil or PM.pickSent[b] == q then return end
        PM.pickSent[b] = q
        PM.sendBox(A(b, "wc-pk") or "none")
    end
    -- Party mode turned on or off: the bindings follow (out of combat), the documents say it
    function PM.flipped()
        if not inCombat() then pcall(routerBind, "party") end
        if PM.changed then pcall(PM.changed, "onoff") end
    end

    -- ---------------------------------------------------------------- the bindings (routerBind calls this, out of combat / before the lockdown)
    -- Select = the key of the game's TOGGLEUIFOCUS (PADBACK on the Thor)
    function PM.selKey()
        local ctx = bindCtx()
        return TS(function() return GetBindingKey("TOGGLEUIFOCUS", nil, ctx) end) or TS(function() return GetBindingKey("TOGGLEUIFOCUS") end)
            or "PADBACK"
    end
    function PM.unfocused()
        if type(WC.dialogs) == "table" and type(WC.dialogs.unfocused) == "function" then
            local ok, n = pcall(WC.dialogs.unfocused)
            if ok and type(n) == "number" then return n end
        end
        return 0
    end
    function PM.grouped() return T(function() return IsInGroup() end) == true end
    -- what Select should be now: "bound" (Select toggles Party mode), "dialog" (an unfocused invite waits: the game's key), "aside",
    -- "off" (the experimental switch off)
    -- m132: a fight's start binds Select whenever Party mode is allowed (solo, with a pet, an invite waiting: the binding cannot change
    -- in the fight, so the toggle always wins it; the invite is answered by touch or after the fight)
    function PM.selWant(aside, fightStart)
        if aside then return "aside" end
        if not PM.allowed() then return "off" end                       -- m100: the experimental switch off: Select is the game's
        if fightStart then return "bound" end
        if PM.unfocused() > 0 then return "dialog" end
        return "bound"
    end
    -- m132: a fight's start keeps the player's own button bindings (m34) off the party layers (ZL + a face, the bare D-pad), as Party mode
    -- on does, while Party mode is allowed and may be wanted in it: grouped, a pet out (m133, review: pet-only Party mode), or on already
    function PM.fightKeys() return PM.allowed() and (PM.on() or PM.grouped() or PM.petHas() == true) end
    function PM.bind(aside, fightStart, carry)
        PM.bind0(aside, fightStart, carry)
        if PM.changed then pcall(PM.changed, "bind") end                -- `sel` / `aside` in the party document
    end
    function PM.bind0(aside, fightStart, carry)
        PM.sel = PM.selWant(aside, fightStart)
        PM.fightBound = fightStart and true or nil
        -- m100: the experimental switch off: a Party mode that is on ends (out of combat; PM.set refuses in a fight, the fight's end re-binds)
        if not PM.allowed() and PM.on() and PM.set(nil) then
            if PM.changed then pcall(PM.changed, "onoff") end
        end
        if aside then
            -- THE ONE SWITCH (the user's rulings: on): anything that takes the controller ends Party mode - out of combat only, and a
            -- prompt (PM.PROMPTS) only suspends it (m132; a fight's start never gets here while Party mode is allowed)
            if PM.OFF_WHEN_ASIDE and not fightStart and PM.on() and PM.takerNow() and PM.set(nil) and PM.changed then
                pcall(PM.changed, "aside")
            end
            return
        end
        if PM.on() then
            -- all 8 router keys, whatever their fight spells or the toolbar: faces 5 / 6 / 8, B, the D-pad
            for pos in pairs(FACE) do local b = face.buttons[pos]; if b then pcall(routerSetup, b, pos) end end
            pcall(routerB); pcall(routerD)
            for _, x in ipairs(routerAll()) do
                local key = R.keys[x.pos] or routerKey(x.pos)
                R.keys[x.pos] = key
                if key then carry(x.b, key) end
            end
        end
        if PM.sel == "bound" then
            local key = PM.selKey()
            PM.selBound = (PM.f and key and carry(PM.f.toggle, key)) and key or nil
            if not PM.selBound then PM.sel = "off" end
        else
            PM.selBound = nil
        end
    end
    -- routerCheck (every 0.1 s out of combat, nobody holding): a key of ours lost, or Select's state to change -> bind again (once a second)
    function PM.lost()
        if PM.on() and not PM.allowed() then return true end           -- m100: switched off while on
        if PM.on() then
            for _, x in ipairs(routerAll()) do
                local key = R.keys[x.pos]
                if key and TS(function() return GetBindingAction(key, true) end) ~= routerAct(x.b:GetName()) then return true end
            end
        end
        local want = PM.selWant(nil, false)
        if want ~= PM.sel then return true end
        if want == "bound" and PM.selBound and TS(function() return GetBindingAction(PM.selBound, true) end) ~= routerAct(PM.TOGGLE) then
            return true
        end
        return false
    end

    -- ---------------------------------------------------------------- the per-character store and the class defaults (3.6)
    -- WowCompanionSpellsDB.partyBy[name-realm] = { v = 1, slots = { a = id | false (Empty, chosen) | nil (the class default) },
    -- yc = id | nil (Inspect), touch = id | nil (Target), buffs = { id, ... } (Smart Y's party list: EMPTY at first, max 8) }
    PM.SLOTS = { "a", "x", "zla", "zlx", "zly", "zra", "zrx", "zry" }
    OV.PARTY_DEFAULTS = {
        SHAMAN = { a = 331, x = 8004, zla = 526, zlx = 2870, zra = 2008 },
        PRIEST = { a = 2050, x = 17, zla = 527, zlx = 528, zra = 2006, zrx = 139 },
        DRUID = { a = 5185, x = 774, zla = 8946, zlx = 2782, zra = 20484, zrx = 8936 },
        PALADIN = { a = 635, x = 19750, zla = 1152, zlx = 4987, zra = 7328, zrx = 633 },
        MAGE = { a = 475, zla = 604, zlx = 1008 },
        WARLOCK = { a = 5697 },
        HUNTER = {}, ROGUE = {}, WARRIOR = {},
    }
    OV.PARTY_RES = { 2008, 2006, 7328, 20484 }
    -- m150 SMART RES: each class's res (the spell its name casts: the best rank known), Rebirth the one a fight allows; a Hunter's
    -- Revive Pet on the pet's cell
    PM.RES_BY = { SHAMAN = 2008, PRIEST = 2006, PALADIN = 7328, DRUID = 20484 }
    PM.RES_FIGHT = { [20484] = true }
    PM.REVIVE_PET = 982
    PM.CALL_PET = 883                                                   -- m216: the pet's tile with no pet out
    OV.PARTY_BUFFS = { 1243, 14752, 976, 6346, 1126, 467, 1459, 604, 1008, 19740, 19742, 20217, 19977, 1038, 20911, 131, 546, 5697, 132 }
    PM.BUFFS_MAX = 8
    PM.scratch = nil
    function PM.store()
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local db = _G.WowCompanionSpellsDB
        local k = whoKey()
        local st
        if not k then                                                   -- no character yet: a scratch record, never saved
            PM.scratch = PM.scratch or {}
            st = PM.scratch
        else
            if type(db.partyBy) ~= "table" then db.partyBy = {} end
            if type(db.partyBy[k]) ~= "table" then db.partyBy[k] = {} end
            st = db.partyBy[k]
        end
        st.v = 1
        if type(st.slots) ~= "table" then st.slots = {} end
        if type(st.buffs) ~= "table" then st.buffs = {} end
        return st
    end
    function PM.class()
        local ok, _, token = CALL(function() return UnitClass("player") end)
        return ok and WC.isPlain(token) and type(token) == "string" and token or nil
    end
    function PM.icon(id)
        local i = T(function() return (C_Spell and C_Spell.GetSpellTexture and C_Spell.GetSpellTexture(id)) or GetSpellTexture(id) end)
        return type(i) == "number" and WC.isPlain(i) and i or 0
    end
    -- the book's spells by name (any rank is the spell: cast by name = the best rank known), book order
    function PM.book()
        local names, order = {}, {}
        local ok, list = pcall(function() return type(WC.spellsBindableList) == "function" and WC.spellsBindableList() or {} end)
        for _, e in ipairs(ok and type(list) == "table" and list or {}) do
            local n = e.id and not e.pet and OV.sbName(e.id)             -- m163: party mode casts the player's spells
            if n and WC.isPlain(n) and not names[n] then names[n] = e.id; order[#order + 1] = { id = e.id, n = n } end
        end
        return names, order
    end
    function PM.nameSet(ids)
        local out = {}
        for _, id in ipairs(ids) do local n = OV.sbName(id); if n then out[n] = id end end
        return out
    end
    -- a spell id -> the document's spell object { id, n, i, k = learned now, res }
    function PM.spellObj(id, names, extra)
        if type(id) ~= "number" then return nil end
        local n = OV.sbName(id)
        local o = { id = id, n = n or "?", i = PM.icon(id), k = (n and names[n]) and true or false }
        if PM.resNames[n or ""] or PM.resIds[id] then o.res = true end
        if extra then for k, v in pairs(extra) do o[k] = v end end
        return o
    end
    PM.resIds = {}
    for _, id in ipairs(OV.PARTY_RES) do PM.resIds[id] = true end
    PM.resNames = {}
    -- the chooser: the book's bindable spells the game calls helpful (plain), less Smart buffs' self-only ones, plus every known
    -- class default and party buff; book order
    function PM.chooser(names, order)
        local selfOnly, party, defs = {}, PM.nameSet(OV.PARTY_BUFFS), {}
        for _, id in ipairs(OV.SB_IDS) do local n = OV.sbName(id); if n and not party[n] then selfOnly[n] = true end end
        for _, t in pairs(OV.PARTY_DEFAULTS) do for _, id in pairs(t) do local n = OV.sbName(id); if n then defs[n] = true end end end
        local out = {}
        for _, e in ipairs(order) do
            local helpful = T(function() return C_Spell.IsSpellHelpful(e.id) end)
            local plainHelp = helpful == true and WC.isPlain(helpful)
            -- m127 (the user, 2026-11-11: no tracking selectable for Smart Y): never a tracking spell (defensive: the game's "helpful" flag)
            if ((plainHelp and not selfOnly[e.n]) or defs[e.n] or party[e.n]) and not OV.isTracking(e.n) then out[#out + 1] = { id = e.id, n = e.n, i = PM.icon(e.id) } end
        end
        return out
    end
    -- everything the document and the apply need, resolved now
    function PM.resolve()
        PM.resNames = PM.nameSet(OV.PARTY_RES)
        local st = PM.store()
        local names, order = PM.book()
        local def = OV.PARTY_DEFAULTS[PM.class() or ""] or {}
        local c = { slots = {}, spells = PM.chooser(names, order) }
        for _, s in ipairs(PM.SLOTS) do
            local v = st.slots[s]
            if v == nil then c.slots[s] = PM.spellObj(def[s], names, { d = true })
            elseif type(v) == "number" then c.slots[s] = PM.spellObj(v, names, { d = false }) end      -- false: Empty, chosen
        end
        c.yc = type(st.yc) == "number" and PM.spellObj(st.yc, names) or nil
        c.b = type(st.b) == "number" and PM.spellObj(st.b, names) or nil              -- m232: B's binding (its hold: Party mode off)
        c.bd = OV.bdt and OV.bdt.ref() or nil                                         -- m242: B's Back on a double tap (dt, dw)
        c.touch = type(st.touch) == "number" and PM.spellObj(st.touch, names) or nil
        return c, st, names
    end

    -- the pad's spells and the party row's touch cells from the store (out of combat; in a fight: at its end)
    function PM.apply(why)
        if inCombat() or not PM.f then PM.applyPending = true return false end
        PM.applyPending = nil
        local c = PM.resolve()
        local pad = PM.f.pad
        for _, s in ipairs(PM.SLOTS) do
            local e = c.slots[s]
            pad:SetAttribute("wc-ps-" .. s, (e and e.k and e.n ~= "?") and e.n or nil)            -- not learned: drawn dim, never cast
        end
        pad:SetAttribute("wc-py", (c.yc and c.yc.k) and c.yc.n or nil)
        pad:SetAttribute("wc-ps-b", (c.b and c.b.k and c.b.n ~= "?") and c.b.n or nil)               -- m232: B bound
        pcall(OV.hold.tick, true)
        local tn = (c.touch and c.touch.k) and c.touch.n or nil
        PM.touchName = tn
        -- m129: the Touch spell rides the pick cells (a tap on the picked plate; m130: the party row's cells 0-4 themselves)
        PM.eachPick(function(btn) btn:SetAttribute("wc-touch", tn) end)
        if not PM.rowBuilt then PM.buildRow() end
        pcall(PM.resArm)                                                    -- m150: Smart Res on the pick cells
        if PM.smartApply then pcall(PM.smartApply, true) end                -- (its picks ride the partycfg below)
        if PM.sendCfg then pcall(PM.sendCfg, why) end
        return true
    end

    -- ---------------------------------------------------------------- the party row (2.2): 40 secure cells, opts.onPress
    -- m129: cols 0-4 = the plates' PICK cells (m130: the PARTYPICK snippet wrapped on the cell itself picks / touches / targets); the
    -- old target (0-4) and touch-spell (5-9) cells are gone (m131: 5 = the pet's pick cell, 6-9 spare; m157: 6 = MENU HOLD, the
    -- touch-opened wheel's sub-state, 7 = the pet's menu read, the hold on its plate; 8-9 spare)
    PM.COL = { pick = 0, on = 10, off = 11, focus = 12, menu = 17, resend = 22, pbsel = 23,
               pbops = { remove = 31, up = 32, down = 33, add = 34 }, mdone = 35, atk = 36, mhold = 6, pmenu = 7 }
    -- m130: a pick cell (out of combat): wrapped once, its unit, the Touch spell, the pad's ref (again whenever the pad is made)
    function PM.pickCell(btn, col)
        if inCombat() or not btn then return end
        btn:SetAttribute("wc-pu", PM.U[col])
        btn:SetAttribute("wc-touch", PM.touchName)
        btn:SetAttribute("wc-pdec", nil)
        if PM.f and PM.f.pad then pcall(SecureHandlerSetFrameRef, btn, "wc-pad", PM.f.pad) end
        if PM.pickW[btn] then return end
        local hdr = routerHeader()
        if hdr and pcall(SecureHandlerWrapScript, btn, "OnClick", hdr, PM.PARTYPICK) then
            PM.pickW[btn] = true
            btn:HookScript("PostClick", function(self) pcall(PM.afterPick, self) end)
        end
    end
    -- m150 SMART RES: what the cells cast on a dead member (nil = Smart Res off, no res of this class, not learned): -> the spell name
    -- for party1..4, the pet's (Revive Pet), and whether the party's may be cast in a fight
    function PM.resNow()
        if WC.smartRes ~= true then return nil, nil, false end
        local names = PM.book()
        local cls = PM.class()
        local id = PM.RES_BY[cls or ""]
        local n = id and OV.sbName(id) or nil
        local party = (n and names[n]) and n or nil
        local rp = cls == "HUNTER" and OV.sbName(PM.REVIVE_PET) or nil
        local pet = (rp and names[rp]) and rp or nil
        local cp = cls == "HUNTER" and OV.sbName(PM.CALL_PET) or nil     -- m216: Call Pet for the pet's tile while no pet is out
        local call = (cp and names[cp]) and cp or nil
        return party, pet, (id and PM.RES_FIGHT[id]) and true or false, call
    end
    -- m216 CALL PET FIRST on the pet's tile (the user, 2026-12-01: "Yes, same as Smart Y: Call Pet first after login; Revive only once
    -- the game says dead"; this replaces m151's dead pet kept across a login): with no pet out the tile casts Call Pet, Revive Pet
    -- only while Smart Y's session belief says dead (OV.petM, the same one: both always agree) -> the spell name, "call" / "revive"
    function PM.petGoneSpell()
        local m = OV.petM or {}
        if m.dead then return PM.revName, PM.revName and "revive" or nil end
        if m.none then return nil, nil end
        local seen = (OV.petSeen and OV.petSeen(false)) or PM.petLast ~= nil
        if PM.callName and seen then return PM.callName, "call" end
        return nil, nil
    end
    -- out of combat (secure attributes): each pick cell's wc-res / wc-resc; you (col 0) never (a dead you casts nothing)
    function PM.resArm()
        if inCombat() then PM.applyPending = true return false end
        local party, pet, fight, call = PM.resNow()
        PM.resName, PM.revName, PM.callName = party, pet, call
        local gone = PM.petGoneSpell()                                  -- m216: the pet's tile with no pet out (Call Pet first)
        PM.pgoneArmed = gone or false
        PM.eachPick(function(btn, col)
            local r, c, g = nil, nil, nil
            if col >= 1 and col <= 4 then r, c = party, (party and fight) or nil
            elseif col == PM.PET_COL then r, c, g = pet, (pet or gone) and true or nil, gone end
            if A(btn, "wc-res") ~= r then btn:SetAttribute("wc-res", r) end
            if A(btn, "wc-resc") ~= c then btn:SetAttribute("wc-resc", c) end
            if A(btn, "wc-pgone") ~= g then btn:SetAttribute("wc-pgone", g) end
        end)
        return true
    end
    -- Hub's "uisw" 36 / 37 (hub47): the switch changed; the cells follow out of combat (in a fight: at its end, PM.apply), the documents say it
    WC.smartResSet = function()
        if not inCombat() then pcall(PM.resArm) else PM.applyPending = true end
        if PM.changed then pcall(PM.changed, "res") end
    end
    function PM.eachPick(fn)
        local r = WC.pad and type(WC.pad.rows) == "table" and WC.pad.rows.party or nil
        if not (r and r.secure and type(r.cells) == "table") then return end
        for i = 0, PM.PET_COL do if r.cells[i] then pcall(fn, r.cells[i], i) end end      -- m131: + the pet's cell
    end
    function PM.cellInit(btn, col)
        for _, k in ipairs({ "type", "spell", "unit", "clickbutton" }) do btn:SetAttribute(k, nil) end
        local f = PM.f
        if col <= PM.PET_COL then
            PM.pickCell(btn, col)
        elseif col == PM.COL.mhold and f then
            btn:SetAttribute("type", "click"); btn:SetAttribute("clickbutton", f.mhold)              -- m157
        elseif col <= 9 then
            return
        elseif (col == PM.COL.on or col == PM.COL.off or col == PM.COL.mdone) and f then
            btn:SetAttribute("type", "click")
            btn:SetAttribute("clickbutton", (col == PM.COL.on and f.on) or (col == PM.COL.off and f.off) or f.mdone)
        elseif col >= PM.COL.focus and col <= PM.COL.focus + 4 then
            btn:SetAttribute("type", "focus"); btn:SetAttribute("unit", PM.U[col - PM.COL.focus])
        elseif col == PM.COL.atk then
            btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", "/startattack")   -- m91 (Hub's hub22)
        end
    end
    function PM.ack(op, ok, why, slot, id)
        WC.send(WC.encode({ type = "partyack", v = PV, op = op, ok = ok and true or false, why = why, slot = slot, id = id }))
        WC.push()
        if why == "combat" and type(WC.spellsRefusedCombat) == "function" then pcall(WC.spellsRefusedCombat) end
    end
    function PM.onCell(col)
        if type(col) ~= "number" then return end
        if col >= PM.COL.menu and col <= PM.COL.menu + 4 then
            if type(WC.pmenu) == "table" and type(WC.pmenu.read) == "function" then pcall(WC.pmenu.read, PM.U[col - PM.COL.menu], "party") end
        elseif col == PM.COL.pmenu then
            -- m157 (the user on 1462: "holding on the pet bar does not open the pet inspect"): the pet's own menu (Quests' pet rows)
            if type(WC.pmenu) == "table" and type(WC.pmenu.read) == "function" then pcall(WC.pmenu.read, "pet", "party") end
        elseif col == PM.COL.mhold then
            return                                                       -- m157: the sub-state was set in the secure click
        elseif col == PM.COL.resend then
            if PM.resend then PM.resend() end
        elseif col >= PM.COL.pbsel and col <= PM.COL.pbops.add then
            if PM.pbOp then PM.pbOp(col) end
        elseif col <= PM.PET_COL then
            return                                                       -- m129: the pick ran in the secure click (PM.afterPick; m131 + the pet's)
        elseif col == PM.COL.atk then
            return                                                       -- m91: the attack ran in the secure click
        elseif col > PM.COL.mdone or (col > PM.PET_COL and col <= 9) then
            PM.ack("cell", false, "unknown column")
        end
    end
    function PM.buildRow()
        if not (WC.pad and type(WC.pad.secureRow) == "function") then return nil end
        PM.row = WC.pad.secureRow("party", 40, PM.cellInit, PM.onCell, { onPress = true })
        PM.rowBuilt = not inCombat()
        WC.atkCell = PM.row and { row = "party", col = PM.COL.atk } or nil     -- m91
        return PM.row
    end

    -- a setting (the Controller room's Party tab; Book's padtab 26-37): slot "a" .. "zry" = id | false (Empty); "yc" = id | false
    -- (Inspect); "touch" = id | false (Target). A spell must be in the chooser. Refused in a fight (secure attributes are locked)
    function PM.put(slot, v)
        local op = (slot == "yc" or slot == "touch" or slot == "b") and slot or "slot"     -- m232: "b" = B's binding
        local id = type(v) == "number" and v or nil
        if inCombat() then PM.ack(op, false, "combat", slot, id) return false, "combat" end
        local isSlot = false
        for _, s in ipairs(PM.SLOTS) do if s == slot then isSlot = true end end
        if op == "slot" and not isSlot then PM.ack(op, false, "no such slot", slot, id) return false, "no such slot" end
        if v ~= false and not id then PM.ack(op, false, "nothing to set", slot) return false, "nothing to set" end
        local c = PM.resolve()
        if id then
            local found = false
            for _, e in ipairs(c.spells) do if e.id == id then found = true end end
            if not found then PM.ack(op, false, "not a party spell", slot, id) return false, "not a party spell" end
        end
        local st = PM.store()
        if op == "slot" then st.slots[slot] = id or false
        elseif op == "yc" then st.yc = id
        elseif op == "b" then st.b = id
        else st.touch = id end
        PM.ack(op, true, nil, slot, id)
        PM.apply("set")
        return true
    end
    -- m110: box = Party mode's state (on, the picked unit "u"); lb = each unit's button under LB (self / p1..p4), as last read
    -- m129 (party_design.md E / A.4): selWant = what Select is now ("bound" / "off" / "dialog" / "aside": Hub's top tab), rng(unit) =
    -- the one range answer (true / false / nil), grouped = in a party (Hub's own row: grouped or Party mode on, the user 2026-11-11)
    -- nbar11 review: live = Party mode as the app reads this party document (PartyModel.onLive: on, and not aside unless in a fight;
    -- raids included) - ActionBar's Wings switch on the same predicate, so the controls are never on both screens or on neither
    WC.padMap.party = { cfg = function() return PM.cfgNow and PM.cfgNow() or PM.resolve() end, put = PM.put, on = PM.on,
                        live = function() return (PM.on() and (R.aside == nil or fighting())) and true or false end,
                        box = PM.box, lb = function() return OV.lbmap.last end,
                        selWant = function() return PM.sel or PM.selWant(R.aside, false) end, rng = function(u) return PM.rngOf(u) end,
                        grouped = function() return PM.grouped() end,
                        -- m131: the entries in pick order (you, the pet while out, party1..4) and the moves over them
                        units = function() return PM.units() end, nav = function(n, box, dir, pet) return OV.partyNav(n, box, dir, pet) end,
                        slots = PM.SLOTS, cols = PM.COL,
                        -- m185: the partycfg last sent (nil before the first): ActionBar nbar12's Party layer in fights (no resolve there)
                        cfgLast = function() return PM.cfgLast end,
                        pbRemove = function(k) return PM.pbRemove and PM.pbRemove(k) end, padd = function(id) return PM.padd and PM.padd(id) end }

    -- ---------------------------------------------------------------- Smart Y's party buffs (3.6, 4.5): picks per unit, the list's ops
    -- the helpful aura names on `u` now; secret = a name could not be read (in a dungeon, a fight): no pick for that unit
    function PM.auras(u)
        local up, secret = {}, false
        for i = 1, 40 do
            local a = T(function() return C_UnitAuras.GetAuraDataByIndex(u, i, "HELPFUL") end)
            if type(a) ~= "table" then break end
            local n = T(function() return a.name end)
            if n == nil then break end
            if type(n) ~= "string" or not WC.isPlain(n) then secret = true break end
            up[n] = true
        end
        return up, secret
    end
    PM.PB_UNITS = { "player", "pet", "party1", "party2", "party3", "party4" }      -- m131: + the pet
    -- out of combat only, Smart Y on: per unit the first buff of the list this character knows and the unit lacks -> "wc-pb-<unit>"
    function PM.smartApply(quiet)
        if inCombat() or not PM.f then PM.smartPending = true return false end
        PM.smartPending = nil
        local picks = {}
        if OV.smartOn() then
            local st = PM.store()
            local names = PM.book()
            for _, u in ipairs(PM.units()) do
                local up, secret = PM.auras(u)
                if not secret then
                    for _, id in ipairs(st.buffs) do
                        local n = OV.sbName(id)
                        if n and names[n] and not up[n] then picks[u] = { id = id, n = n, i = PM.icon(id) } break end
                    end
                end
            end
        end
        local sig = {}
        for _, u in ipairs(PM.PB_UNITS) do
            local want = picks[u] and picks[u].n or nil
            if A(PM.f.pad, "wc-pb-" .. u) ~= want then PM.f.pad:SetAttribute("wc-pb-" .. u, want) end
            if picks[u] then sig[#sig + 1] = u .. "=" .. picks[u].id end
        end
        local s = table.concat(sig, ",")
        PM.picks = picks
        if s ~= PM.pickSig then
            PM.pickSig = s
            if not quiet then pcall(PM.sendCfg, "pick") end
        end
        return true
    end
    function PM.smartSoon()
        if PM.smartQueued then return end
        PM.smartQueued = true
        C_Timer.After(0.3, function() PM.smartQueued = nil; pcall(PM.smartApply) end)
    end
    -- Smart Y switched on / off (OV.setSmartOn): the picks and the document follow
    function PM.smartChanged()
        pcall(PM.smartApply, true)
        pcall(PM.sendCfg, "smart")
    end
    -- party row cols 23-30: select list row k = col - 22 (fresh 2 s); 31 / 32 / 33 remove / up / down on it; 34 a fresh "add" pick
    -- (the spell follows as Book's two taps: WC.smartYWants / WC.smartYSpell, op "padd"). Answered partyack op "pb".
    PM.PB_FRESH = 2
    function PM.pbOp(col)
        local now = GetTime()
        local ops = PM.COL.pbops
        if col < ops.remove then PM.pbSel = { row = col - PM.COL.pbsel + 1, at = now } return end
        local sel = PM.pbSel and now - PM.pbSel.at <= PM.PB_FRESH and PM.pbSel.row or nil
        PM.pbSel = nil
        if inCombat() then PM.ack("pb", false, "combat") return end
        if col == ops.add then OV.sbPick = { op = "padd", at = now } return end
        local list = PM.store().buffs
        if not sel or not list[sel] then PM.ack("pb", false, "no row picked") return end
        local id = list[sel]
        if col == ops.remove then table.remove(list, sel)
        elseif col == ops.up and sel > 1 then list[sel], list[sel - 1] = list[sel - 1], list[sel]
        elseif col == ops.down and sel < #list then list[sel], list[sel + 1] = list[sel + 1], list[sel]
        else PM.ack("pb", false, "nothing to do", nil, id) return end
        PM.ack("pb", true, nil, nil, id)
        PM.listChanged()
    end
    -- the spell after a fresh "add" pick (WC.smartYSpell's op "padd"): one of this character's party buffs, not listed yet, 8 at most
    function PM.padd(id)
        if inCombat() then PM.ack("pb", false, "combat", nil, id) return false end
        local names = PM.book()
        local n = type(id) == "number" and OV.sbName(id) or nil
        local pid = nil
        for _, b in ipairs(OV.PARTY_BUFFS) do if OV.sbName(b) == n then pid = b end end
        if not (n and pid and names[n]) or OV.isTracking(n) then PM.ack("pb", false, "not a party buff this character knows", nil, id) return false end
        local list = PM.store().buffs
        for _, x in ipairs(list) do if OV.sbName(x) == n then PM.ack("pb", false, "already listed", nil, id) return false end end
        if #list >= PM.BUFFS_MAX then PM.ack("pb", false, PM.BUFFS_MAX .. " at most", nil, id) return false end
        list[#list + 1] = pid
        PM.ack("pb", true, nil, nil, pid)
        PM.listChanged()
        return true
    end
    function PM.listChanged()
        pcall(PM.smartApply, true)
        pcall(PM.sendCfg, "list")
    end
    -- the Controller room's Party tab (PadTabCtl p33, by the controller): Remove list row k; Add = PM.padd(id)
    function PM.pbRemove(k)
        if inCombat() then PM.ack("pb", false, "combat") return false end
        local list = PM.store().buffs
        if type(k) ~= "number" or not list[k] then PM.ack("pb", false, "no row picked") return false end
        local id = table.remove(list, k)
        PM.ack("pb", true, nil, nil, id)
        PM.listChanged()
        return true
    end

    -- ---------------------------------------------------------------- the documents (section 1)
    PM.PADMAP = { row = "party", pick = PM.COL.pick, on = PM.COL.on, off = PM.COL.off, focus = PM.COL.focus,
                  menu = PM.COL.menu, resend = PM.COL.resend, pbsel = PM.COL.pbsel, pbops = PM.COL.pbops, mdone = PM.COL.mdone,
                  mhold = PM.COL.mhold, pmenu = PM.COL.pmenu,                       -- m157
                  ptab = { row = "padtab", tab = 26, slot0 = 27, none = 37 } }
    -- partycfg's `c`: what every button / touch does, the chooser, Smart Y's party list and picks, the pad's columns
    function PM.cfgNow()
        local c, st, names = PM.resolve()
        local list = {}
        for _, id in ipairs(st.buffs) do
            local o = PM.spellObj(id, names)
            if o then o.res = nil; list[#list + 1] = o end
        end
        local known = {}
        for _, id in ipairs(OV.PARTY_BUFFS) do
            local n = OV.sbName(id)
            if n and names[n] then known[#known + 1] = { id = id, n = n, i = PM.icon(id) } end
        end
        -- m132: the picks in fights too (armed before it on the pad's wc-pb-<unit>; Y casts them in the fight with no In combat action)
        local pick = nil
        for u, e in pairs(PM.picks or {}) do pick = pick or {}; pick[u] = { id = e.id, n = e.n, i = e.i } end
        c.sy = { on = OV.smartOn(), list = list, known = known, pick = pick }
        c.pad = PM.PADMAP
        return c
    end
    function PM.sendCfg(why, noPush)
        local c = PM.cfgNow()
        PM.cfgLast = c                                                  -- m185: the Wings' Party layer reads the one sent (cfgLast)
        WC.send(WC.encode({ type = "partycfg", v = PV, c = c }))
        if not noPush then WC.push() end
    end

    -- m131 (the user, 2026-11-11: "WHEN NO PET MAKE THE PLAYER FULL SIZED"): a pet out, from PLAIN reads only - as the HUD's pet strip
    -- (Trail.lua P.petHas): UnitExists when it answers a plain boolean, else a plain name, else HasPetUI
    function PM.petHas()
        local e = TB(function() return UnitExists("pet") end)
        if e ~= nil then return e end
        if TS(function() return UnitName("pet") end) then return true end
        local h = TB(function() return HasPetUI() end)
        if h ~= nil then return h end
        return TN(function() return HasPetUI() end) == 1
    end
    -- m150: a Hunter's pet seen dead and no pet out now, with Revive Pet armed: the app's dead pet entry ({ n, ic }), else nil
    -- m151's kept dead pet (WowCompanionSpellsDB.petDeadBy) is gone in m216 (below): the tile never carries "dead" over a login
    -- m216 (the user, 2026-12-01: "Call Pet first after login; Revive only once the game says dead"): m151's kept record is no
    -- longer read; the stored one is dropped once (every character's: a stale one offered Revive Pet after a login). PM.petDied is
    -- this session's only, and the pet's tile follows Smart Y's belief (OV.petM, PM.petGoneSpell)
    function PM.petDiedLoad()
        if PM.petDiedRead then return end
        PM.petDiedRead = true
        if type(_G.WowCompanionSpellsDB) == "table" then _G.WowCompanionSpellsDB.petDeadBy = nil end
    end
    function PM.petDiedSet(v)
        PM.petDiedLoad()
        PM.petDied = v and true or nil
    end
    -- the pet's tile with no pet out ({ n, ic, k = "call" / "revive" }), else nil
    function PM.petGone()
        PM.petDiedLoad()
        local sp, k = PM.petGoneSpell()
        -- the cell follows the entry: re-armed out of combat when they differ (a first pet seen out, the belief moved), else at the
        -- fight's end (PM.apply)
        if (sp or false) ~= PM.pgoneArmed then
            if inCombat() then PM.applyPending = true elseif PM.resArm then pcall(PM.resArm) end
        end
        if PM.petHas() then return nil end
        if not sp then return nil end
        local l = PM.petLast or {}
        return { n = l.n or "?", ic = l.ic, k = k }
    end
    function PM.units()
        local out = { "player" }
        if PM.petHas() then out[2] = "pet" end                           -- m131: you, your pet, then party1..4
        -- m83 (the user, 2026-11-04: "party mode still not showing the other person in my party"): UnitExists alone may answer a
        -- secret (never == true); the party's own count (GetNumSubgroupMembers, else GetNumGroupMembers - 1) counts too, and a unit
        -- with a plain name is there
        local n = PM.plainNum(function() return GetNumSubgroupMembers() end)
        if not n then local g = PM.plainNum(function() return GetNumGroupMembers() end); n = g and math.max(0, g - 1) or 0 end
        for i = 1, 4 do
            local u = "party" .. i
            if i <= n or TB(function() return UnitExists(u) end) == true or TS(function() return UnitName(u) end) ~= nil then   -- TB: plain only
                out[#out + 1] = u
            end
        end
        return out
    end
    function PM.plainNum(fn)
        local v = T(fn)
        if type(v) == "number" and OV.hmPlain(v) then return v end
        return nil
    end
    -- m129 (party_design.md A.4): RANGE FROM ONE PLACE for both screens - the game's own party range (UnitInRange, as its party
    -- frames dim), only when it says it checked, plainly; your own row never dims. true / false / nil (not known: no dim)
    function PM.rngOf(u)
        if u == "player" or u == "pet" then return nil end               -- m131: nor the pet (no party range for it)
        local ok, inR, checked = pcall(UnitInRange, u)
        -- m85: plain FIRST - comparing a secret throws
        if ok and type(checked) == "boolean" and WC.isPlain(checked) and type(inR) == "boolean" and WC.isPlain(inR) and checked then
            return inR
        end
        return nil
    end
    -- m129: a member's plain facts only (no health, no mana, no guessed numbers: party_design.md A.5)
    function PM.member(u)
        local idx = (u == "player" and 0) or (u == "pet" and PM.PET_COL) or tonumber(u:match("%d+"))
        local n = TS(function() return UnitName(u) end)
        local ok, _, cls = CALL(function() return UnitClass(u) end)
        cls = ok and type(cls) == "string" and WC.isPlain(cls) and cls or nil
        local col = cls and _G.RAID_CLASS_COLORS and _G.RAID_CLASS_COLORS[cls] and _G.RAID_CLASS_COLORS[cls].colorStr or nil
        local okp, _, ptok = CALL(function() return UnitPowerType(u) end)
        local lv = PM.plainNum(function() return UnitLevel(u) end)
        local m = { u = u, i = idx, n = n or "?", c = cls, col = (type(col) == "string" and WC.isPlain(col)) and col or nil,
                    role = TS(function() return UnitGroupRolesAssigned(u) end) or "NONE",
                    dead = T(function() return UnitIsDeadOrGhost(u) end) == true,
                    off = T(function() return UnitIsConnected(u) end) == false,
                    pt = (okp and type(ptok) == "string" and WC.isPlain(ptok)) and ptok or nil,
                    lv = (lv and lv > 0) and lv or nil }
        m.rng = PM.rngOf(u)
        -- m131: the pet: no class colour or role of a player's, never "offline"
        if u == "pet" then m.c, m.col, m.role, m.off = nil, nil, "NONE", false end
        -- m134 (the user, 2026-11-11: the pet cell shows its portrait, no green dot): the game's pet portrait icon, a plain number only
        if u == "pet" then
            local ic = PM.plainNum(function() return GetPetIcon() end)
            if ic and ic > 0 then m.ic = ic end
            -- m150: the pet's last plain name / icon and whether it was seen dead (a Hunter's dead pet leaves no unit: PM.petGone)
            if n then PM.petLast = { n = n, ic = m.ic } end
            PM.petDiedSet(m.dead)                                       -- m151: kept per character (a live pet clears it)
            PM.petAlive = not m.dead
        end
        return m
    end
    -- party's `p`
    function PM.state()
        local m = {}
        -- m85 (the Thor's log, 2026-11-04: no party document at all while the game's roster had three): one member's error no longer
        -- loses the whole document; the first error of each kind is reported once (cap probe "partyerr", the app logs it as WCPARTY)
        for _, u in ipairs(PM.units()) do
            local okM, mem = pcall(PM.member, u)
            if okM and type(mem) == "table" then m[#m + 1] = mem
            else
                local e = tostring(mem)
                PM.errSeen = PM.errSeen or {}
                if not PM.errSeen[e] then
                    PM.errSeen[e] = true
                    pcall(function() WC.send(WC.encode({ type = "cap", probe = "partyerr", v = PV, u = u, err = e:sub(1, 300) })) end)
                end
            end
        end
        local on = PM.on()
        local box = nil
        if on then box = math.max(1, math.min(#m, A(PM.pad(), "wc-box") or 1)) end
        return { on = on, aside = R.aside or nil, box = box, fight = fighting(), grp = PM.grouped(), sel = PM.sel or PM.selWant(R.aside, false),
                 m = m, res = (PM.resName or PM.revName) and true or nil, pd = PM.petGone() }
    end
    PM.lastParty = nil
    -- force = send even when nothing changed (the resend, the heartbeat); push: "flush" (WC.push), "throttle", or nil (rides a snapshot)
    -- m85: a failed send says why, once per error (the pcall around it hid every failure before)
    function PM.trySend(force, push)
        local ok, e = pcall(PM.sendParty, force, push)
        if ok then return e end
        e = tostring(e)
        PM.errSeen = PM.errSeen or {}
        if not PM.errSeen[e] then
            PM.errSeen[e] = true
            pcall(function() WC.send(WC.encode({ type = "cap", probe = "partyerr", v = PV, u = "doc", err = e:sub(1, 300) })); WC.push() end)
        end
    end
    function PM.sendParty(force, push)
        local doc = { type = "party", v = PV, rs = PM.rs, p = PM.state() }
        PM.sentN = type(doc.p) == "table" and type(doc.p.m) == "table" and #doc.p.m or nil      -- m82: the login re-checks compare it
        local key = WC.encode(doc)
        if key == PM.lastParty and not force then return false end
        PM.lastParty = key
        WC.send(key)
        if push == "flush" then WC.push() elseif push == "throttle" then WC.pushThrottled() end
        return true
    end
    -- a field may have changed: one party document per 0.5 s at most (coalesced), then throttled. The roster and on / off: at once, flushed
    function PM.changed(why)
        if why == "roster" or why == "onoff" then
            if why == "roster" then
                PM.rs = PM.rs + 1
                -- m129: the roster's driver re-clamps the pick on its own beat: the box document follows a moment later
                if PM.on() and type(C_Timer) == "table" and not PM.rosterBox then
                    PM.rosterBox = true
                    C_Timer.After(0.3, function() PM.rosterBox = nil; pcall(PM.picksSync); pcall(PM.sendBox, "state") end)
                end
            end
            PM.trySend(true, "flush")
            return
        end
        if PM.partySoon then return end
        PM.partySoon = true
        C_Timer.After(0.5, function() PM.partySoon = nil; PM.trySend(false, "throttle") end)
    end
    -- RESEND (party col 22): everything the app needs after its own restart, flushed
    function PM.resend()
        PM.sendCfg("resend", true)
        PM.sendParty(true, nil)
        PM.n = PM.n + 1
        local b = PM.box()
        b.k = "state"
        WC.send(WC.encode({ type = "partybox", v = PV, b = b }))
        PM.ack("resend", true)                                          -- (its push flushes all four)
    end
    -- RIDE THE CORE HEARTBEAT (Chat.lua's pattern): an app restart loses nothing; they land in that snapshot's own push
    PM.RIDE = { heartbeat = true, login = true, zone = true, manual = true }
    if type(WC.snapshot) == "function" and type(hooksecurefunc) == "function" then
        pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "padmap", function(reason)
            if PM.RIDE[reason] then
                pcall(PM.sendCfg, reason, true)
                PM.trySend(true, nil)
            end
        end)
    end

    function PM.onEvent(e, a1, a2, a3, a4)
        if e == "PLAYER_REGEN_ENABLED" then
            -- m132: nothing taken in the fight turns Party mode off at its end (the user: usable in combat)
            if not PM.rowBuilt or PM.applyPending then pcall(PM.apply, "fight-end") end
            if PM.f then pcall(PM.link) end
            PM.smartSoon()                                              -- the auras read plain again; the picks may be set again
            PM.changed("fight")
        elseif e == "PLAYER_REGEN_DISABLED" then
            PM.changed("fight")
        elseif e == "PLAYER_ENTERING_WORLD" or e == "SPELLS_CHANGED" or e == "PLAYER_LOGIN" then
            if not PM.applySoon then
                PM.applySoon = true
                C_Timer.After(0.3, function() PM.applySoon = nil; pcall(PM.apply, e == "SPELLS_CHANGED" and "spells" or "login") end)
            end
            if e == "PLAYER_ENTERING_WORLD" then
                PM.changed("roster")
                -- m82 (the user, 2026-11-04: "when logging back in I am in a party, but it only shows me"): at a login the party's unit
                -- tokens come a moment after the world, with no roster event of their own; looked at again at 2, 5 and 10 s, sent only
                -- when the member count differs from what was sent
                for _, s in ipairs({ 2, 5, 10 }) do
                    C_Timer.After(s, function()
                        local n = #PM.units()
                        if n ~= PM.sentN then PM.changed("roster") end
                    end)
                end
            end
        elseif e == "UNIT_HEALTH" and a1 == "pet" then
            -- m150: the pet's death seen before its unit goes (a plain answer only); a live pet clears it
            pcall(OV.petLook)                                           -- m216: Smart Y's belief first (the tile reads it)
            local d = T(function() return UnitIsDeadOrGhost("pet") end)
            if d == true then PM.petDiedSet(true); PM.petAlive = false elseif d == false then PM.petDiedSet(false); PM.petAlive = true end
            PM.changed("pet")
        elseif e == "GROUP_ROSTER_UPDATE" or (e == "UNIT_PET" and a1 == "player") then
            -- m151 (review): a death may drop the pet's unit in the same update (never seen dead): a pet last seen ALIVE that leaves
            -- while you fight, you alive, with Revive Pet known, counts as dead (a Dismiss in a fight shows the entry too; a tap then
            -- only gets the game's own refusal, and the next live pet clears it)
            if e == "UNIT_PET" and PM.petAlive and PM.revName and not PM.petHas() and fighting()
               and T(function() return UnitIsDeadOrGhost("player") end) ~= true then
                PM.petDiedSet(true)
            end
            if e == "UNIT_PET" and not PM.petHas() then PM.petAlive = nil end
            PM.changed("roster")                                        -- m131: a pet out / gone renumbers the entries
            PM.smartSoon()
        elseif e == "UNIT_AURA" then
            if (a1 == "player" or a1 == "pet" or (type(a1) == "string" and a1:match("^party%d$"))) and not inCombat() then PM.smartSoon() end
        elseif e == "UNIT_LEVEL" then
            if a1 == "player" or a1 == "pet" or (type(a1) == "string" and a1:match("^party%d$")) then PM.changed(e) end
        elseif e == "UNIT_CONNECTION" or e == "PLAYER_ROLES_ASSIGNED" or e == "UNIT_DISPLAYPOWER" or e == "PLAYER_DEAD"
            or e == "PLAYER_ALIVE" or e == "PLAYER_UNGHOST" then
            PM.changed(e)
        end
    end

    PM.ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "PLAYER_ENTERING_WORLD", "SPELLS_CHANGED", "PLAYER_LOGIN",
                         "GROUP_ROSTER_UPDATE", "UNIT_CONNECTION", "PLAYER_ROLES_ASSIGNED", "UNIT_LEVEL",
                         "UNIT_DISPLAYPOWER", "PLAYER_DEAD", "PLAYER_ALIVE", "PLAYER_UNGHOST", "UNIT_AURA", "UNIT_PET" }) do
        pcall(function() PM.ev:RegisterEvent(e) end)
    end
    pcall(function() PM.ev:RegisterUnitEvent("UNIT_HEALTH", "pet") end)       -- m150: the pet's death (Smart Res's Revive Pet)
    -- range (no event of its own) needs a clock: once a second, and a document only when something moved (m132: no fight taker noted)
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        pcall(C_Timer.NewTicker, 1, function() pcall(PM.changed, "tick") end)
    end
    PM.ev:SetScript("OnEvent", function(_, e, ...)
        if not PM.f then pcall(PM.make) end
        if PM.onEvent then pcall(PM.onEvent, e, ...) end
    end)
    pcall(PM.make)
    pcall(PM.buildRow)                  -- registered at Spells' LOAD: numbered before the bag rows Bags adds at runtime (2.1)
end
partyMode()

-- m129 THE COMBAT LOG RETIRED (party_design.md A.5; the user, 2026-11-11: no health or mana on the bottom): m92 / m95-97 / m112 turned
-- on Advanced Combat Logging and the game's combat log for the app's guessed party health; nothing reads it now, so nothing starts it.
-- THE GIVE-BACK STAYS ("leave no trace"): the Advanced Combat Logging WE turned on (WowCompanionSpellsDB.aclOurs), or - once, for
-- 1.0.17 / 1.0.18, which forced it on for everyone without keeping that (aclReset1) - goes back to the game's default, off. Out of a
-- fight, at a login; said once in a "clog" document.
do
    local clf = CreateFrame("Frame")
    local function giveBack(why)
        if InCombatLockdown() then return end
        if type(WowCompanionSpellsDB) ~= "table" then WowCompanionSpellsDB = {} end
        local db = WowCompanionSpellsDB
        local get = (C_CVar and C_CVar.GetCVar) or _G.GetCVar
        local set = (C_CVar and C_CVar.SetCVar) or _G.SetCVar
        local adv = type(get) == "function" and select(2, pcall(get, "advancedCombatLogging")) or nil
        local gaveBack = false
        if adv == "1" and (db.aclOurs or not db.aclReset1) and type(set) == "function" then gaveBack = pcall(set, "advancedCombatLogging", "0") end
        db.aclOurs, db.aclReset1 = nil, true
        if gaveBack then
            pcall(function() WC.send(WC.encode({ type = "clog", v = PV, why = why, off = true, advBack = true })); WC.push() end)
        end
    end
    clf:RegisterEvent("PLAYER_ENTERING_WORLD")
    -- m246 (the dr1 review): a put-back, so not held for DS Forever's hello; every world entry as before m244 (one in a fight: the next)
    clf:SetScript("OnEvent", function()
        if C_Timer and C_Timer.After then C_Timer.After(2, function() pcall(giveBack, "login") end) else pcall(giveBack, "login") end
    end)
end

-- m194 NO PROBE: test 1528's Guide-button check is gone with the app's gate; its kept answer is dropped from our saved data (at the
-- world's start: OV.hold.forget) and nothing of it is read. A kept press whose release never came is let go out of combat (OV.hold.clean:
-- a new world, a loading screen), so no button stays on "act on the release"
function OV.hold.forget()
    local db = _G.WowCompanionSpellsDB
    if type(db) == "table" and db.holdGuide ~= nil then db.holdGuide = nil end
end
function OV.hold.clean()
    if inCombat() then return false end
    for _, x in ipairs(routerAll()) do
        pcall(function()
            local b = x.b
            if b:GetAttribute("wc-hk") then b:SetAttribute("wc-hk", nil) end
            if b:GetAttribute("wc-hk-u") then b:SetAttribute("useOnKeyDown", nil); b:SetAttribute("wc-hk-u", nil) end
        end)
    end
    return true
end
-- the router's post-click (insecure, after the secure click): [down] the edge as the game gave it -> the press to log (a press that
-- acted now: a key-down, or a KEPT press's release that just acted, its tap or its hold) and how ("keep" = a key-down kept, nothing
-- acted: no log; "rel" = the kept press's release)
function OV.hold.edge(b, down)
    if down then
        if TS(function() return b:GetAttribute("wc-kind") end) == "holdkeep" then return false, "keep" end
        return true, nil
    end
    if TB(function() return b:GetAttribute("wc-hk-r") end) == true then return true, "rel" end
    return false, nil
end
-- m190 / m194 THE APP'S MAP (`holdmap`, for the app's drawing only: its gold arc while such a button is held): the places ("bare:8",
-- "lt:6", ...) whose press the router KEEPS for a hold right now - the router carries the key (not stepped aside for a game window or a
-- room, not in room mode), the live slot under the press on that layer has a hold text (a base face: its own), Party mode off, no
-- loading screen. The snippet's own two exceptions too: the bare A while mounted, flying or swimming (Jump / ascend is held there) and,
-- out of combat, the bare X while the game has something to interact with (its Interact, and its hold, on what is there). Sent when
-- it changes (and every 15 s: an app that came up mid-game), on a 0.25 s ticker; read only.
-- the tab a press of router button [b] takes its source from NOW (the router's own fight switch, as its snippet decides slotfight:
-- [combat] or an attack running, not given back by B; Combat controls on), or of the game now without one
function OV.hold.tabOf(b)
    if not combatOn() then return "normal" end
    if b then
        local st = TS(function() return b:GetAttribute("wc-state") end)
        local pre = TB(function() return b:GetAttribute("wc-pre") end) == true
        local given = TB(function() return b:GetAttribute("wc-given") end) == true
        return ((st == "fight" or pre) and not given) and "combat" or "normal"
    end
    return (fighting() and not face.given) and "combat" or "normal"
end
function OV.hold.tabNow() return OV.hold.tabOf(face.buttons[6] or face.buttons[8] or face.buttons[5]) end
-- m232 B BOUND: the bare B keeps its press now (the router's own rule: Party mode on with B's binding and no menu; else a fight's layer
-- live - not given back, Combat controls on - with B's In combat binding, B carried and not in room mode)
function OV.hold.bNow()
    local b = R.bbtn
    if not b then return false end
    if OV.pm and OV.pm.on and OV.pm.on() then
        local pad = OV.pm.f and OV.pm.f.pad
        return pad ~= nil and TS(function() return pad:GetAttribute("wc-ps-b") end) ~= nil
            and TB(function() return pad:GetAttribute("wc-pmenu") end) ~= true
    end
    if not combatOn() or not OV.bBody() then return false end
    local key = R.keys[7]
    if not (key and TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())) then return false end
    if TS(function() return b:GetAttribute("wc-mode") end) == "room" then return false end
    return OV.hold.tabNow() == "combat"
end
function OV.hold.mapNow()
    if OV.hold.loading then return nil, "loading" end
    local bb = OV.hold.bNow()                                           -- m232
    -- m242: B's Back on a double tap - its md (p 1: its binding casts on the press; d 1, w its window): no ring, no fire for B
    local bmd = (bb and OV.bdt.on()) and { p = 1, d = 1, w = OV.bdt.dw() } or nil
    local bmw = bmd and ("bare:7=pd" .. bmd.w) or nil
    if OV.pm and OV.pm.on and OV.pm.on() then
        if bb then return "bare:7", "party", bmd and { ["bare:7"] = bmd } or nil, bmw end
        return nil, "party"
    end
    -- Book b78 / b82 THE BIND BOX (out of combat, waiting for a controller press): every place but the plain B (its way out) and the
    -- sticks - a press held for the hold time places the box's spell as that button's hold spell (Book's own timing, UNDO.holdPlace); a
    -- short one binds as always
    local bk = WC._spellsBook
    local bc = type(bk) == "table" and bk.ctl or nil
    if type(bc) == "table" and bc.bind and not bc.bind.cb and not bc.bind.party and bc.mode == "bind" and not inCombat() then
        local all = {}
        for _, lay in ipairs(OV.hold.LAYN) do
            for pos = 1, 8 do if not (lay == "bare" and pos == 7) then all[#all + 1] = lay .. ":" .. pos end end
        end
        return table.concat(all, ","), "box"
    end
    -- m240 THE MELEE HOLD (m241: none now, OV.ms.hdb inert): while the swap is on, a place's Melee hold is the one its press keeps (an empty one: its own)
    local mel = OV.ms and OV.ms.armed and OV.ms.st.on == true and fighting() and OV.ms.live() and OV.ms.anyHold()   -- in a fight only
    if next(OV.hold.db(false, "normal")) == nil and next(OV.hold.db(false, "combat")) == nil and not mel then
        if bb then return "bare:7", "on", bmd and { ["bare:7"] = bmd } or nil, bmw end
        return nil, "none"
    end
    local bars = routerBars()
    local fight = inCombat()
    local air = TB(function() return IsMounted() end) == true or TB(function() return IsFlying() end) == true
        or TB(function() return IsSwimming() end) == true
    local soft = not fight and TB(function() return UnitExists("softinteract") end) == true
    local out = {}
    -- m226 THE PLACES' OWN SETTINGS for the app's launcher (`md`: "<layer>:<pos>" -> p 1 = its main on the press, d 1 = a double tap,
    -- w its window in ms, n its own hold time; only a place with a setting of its own)
    local md, mdw = {}, {}
    for pos = 1, 8 do
        local b = (pos ~= 7) and ((FACE[pos] and face.buttons[pos]) or (pos <= 4 and R.dbtn[pos])) or nil   -- never B
        local key = R.keys[pos]
        local carried = b and key and TS(function() return GetBindingAction(key, true) end) == routerAct(b:GetName())
        if carried and TS(function() return b:GetAttribute("wc-mode") end) ~= "room" then
            local tab = OV.hold.tabOf(b)                                -- PER TAB: the state this button's press uses now
            for si, lay in ipairs(OV.hold.LAYN) do
                local anchor = ({ "top", "left", "right", "bottom" })[si]
                local has = (anchor == "top" and pos >= 5) and ((mel and OV.ms.hat("f" .. pos, tab)) or OV.hold.at("f" .. pos, tab)) or nil
                if not has then
                    local list, slot = bars[anchor] or {}, nil
                    for i = #list, 1, -1 do
                        if TB(function() return list[i]:IsShown() end) == true or i == 1 then
                            local btn = T(function() return list[i]:GetActionButtonByIndex(pos) end)
                            slot = btn and TN(function() return btn:GetID() end) or nil
                            break
                        end
                    end
                    has = (slot and slot > 0) and ((mel and OV.ms.hat(slot, tab)) or OV.hold.at(slot, tab)) or nil
                end
                if has and anchor == "top" and pos == 8 and air then has = nil end
                if has and anchor == "top" and pos == 5 and soft then has = nil end
                if has then
                    out[#out + 1] = lay .. ":" .. pos
                    local x = OV.hold.modeCode(has)
                    if x >= 4 then
                        -- (as the router decides: as before = the game's Jump on the press - the bare A, its own press, not a fight's)
                        local jump = anchor == "top" and pos == 8 and not (tab == "combat" and type(faceStore()[8]) == "table" and faceStore()[8].n)
                        local press = (x % 4 == 2) or (x % 4 == 0 and jump)
                        local d = math.floor(x / 4) % 2 == 1
                        local w = d and OV.hold.dwOf(has) or nil
                        local n = (x >= 8) and has.hn or nil
                        md[lay .. ":" .. pos] = { p = press and 1 or 0, d = d and 1 or nil, w = w, n = n }
                        mdw[#mdw + 1] = lay .. ":" .. pos .. "=" .. (press and "p" or "r") .. (d and ("d" .. w) or "") .. (n and ("n" .. n) or "")
                    end
                end
            end
        end
    end
    if bb then out[#out + 1] = "bare:7" end                              -- m232: B's hold is Back (the clock's time, no settings)
    if bmd then md["bare:7"] = bmd; mdw[#mdw + 1] = bmw end             -- m242: ... or its double tap
    if #out == 0 then return nil, "none" end
    return table.concat(out, ","), "on", next(md) and md or nil, table.concat(mdw, ",")
end
-- a hold whose button has nothing any more (its press cleared or moved away, the game's bar emptied - or saved before the rule) is
-- dropped with it, out of combat, once the bars are loaded (a login's first reads are empty): store, router texts, keys
function OV.hold.sweep()
    if inCombat() or not barsLoaded() then return false end
    local gone = false
    for _, tab in ipairs(OV.hold.TABS) do
    local t = OV.hold.db(false, tab)
    for k, e in pairs(t) do
        local keep
        if OV.hold.noB(k, e) then keep = false                          -- never on B: a saved one goes
        elseif type(k) == "number" then
            keep = type(e) == "table" and type(e.set) == "number" and type(e.pos) == "number"
                and (function() local ok, v = pcall(OV.view, e.set, e.pos, k); return ok and type(v) == "table" and v.kind ~= nil and v.kind ~= "none" and v.kind ~= "bind" end)()
        else keep = type(k) == "string" and k:match("^f[5-8]$") ~= nil end
        if not keep then t[k] = nil; gone = true end
    end
    end
    if gone then pcall(routerMacros); pcall(routerBind, "hold"); soon() end
    return gone
end
function OV.hold.tick(force)
    pcall(OV.hold.sweep)
    local b, why, md, mdw = OV.hold.mapNow()
    OV.hold.mdNow = md or {}                                            -- m226: the places' own settings (the top screen's ring: placeRing)
    -- m199: the frame meter. The fix pass: whenever a hold exists on EITHER tab and no loading screen is up (not only while the holdmap
    -- says on: holds only on In combat are "none" out of combat, and the pull's first presses read a frame time from the last fight)
    pcall(OV.hold.ftOn, not OV.hold.loading and (next(OV.hold.db(false, "normal")) ~= nil or next(OV.hold.db(false, "combat")) ~= nil
        or (OV.ms and OV.ms.anyHold and OV.ms.anyHold())
        or OV.bBody() ~= nil or (OV.pm and OV.pm.f and TS(function() return OV.pm.f.pad:GetAttribute("wc-ps-b") end) ~= nil)))
    local cn, ft = OV.hold.need(), OV.hold.ft
    local word = (b or "") .. "|" .. why .. "|" .. tostring(cn) .. "|" .. tostring(ft) .. "|" .. (mdw or "")      -- m226: md too
    local now = GetTime()
    if force or word ~= OV.hold.sent or now - (OV.hold.sentAt or 0) >= 15 then
        OV.hold.sent, OV.hold.sentAt = word, now
        WC.send(WC.encode({ type = "holdmap", v = PV, on = b and true or nil, b = b, why = why, cn = cn, ft = ft, md = md }))
        WC.push()
    end
end
-- m199 THE GAME'S FRAME (the app's fire point F = cn x (0.2 s + ft) + ft + 10 ms): our own PLAIN frame's OnUpdate (legal in fights),
-- shown while a hold exists on either tab (no loading screen) - the longest elapsed over a sliding 2 s window (two 1 s buckets), rounded
-- UP to 17 / 20 / 25 / 34 / 50 / 67 / 84 / 100 / 134 ms; raised at once, lowered only when no frame as long as the current value came
-- for 5 s (the holdmap does not flap). The fix pass: no cap at 50 ms - F must bound the frames, a sustained 12 fps (83 ms) took the tap
-- (F(3, 50) 810 ms < the 3rd look's 849); 134 ms (7.5 fps) is the last bucket
OV.hold.FTB = { 17, 20, 25, 34, 50, 67, 84, 100, 134 }
function OV.hold.ftBucket(ms)
    for _, v in ipairs(OV.hold.FTB) do if ms <= v then return v end end
    return OV.hold.FTB[#OV.hold.FTB]
end
function OV.hold.ftOn(on)
    if on and not OV.hold.ftf then
        local m = CreateFrame("Frame")
        m.cur, m.prev, m.bt, m.hiAt = 0, 0, GetTime(), GetTime()
        m:SetScript("OnUpdate", function(_, el) pcall(OV.hold.ftStep, m, el) end)
        OV.hold.ftf = m
    end
    local m = OV.hold.ftf
    if m then if on then m:Show() else m:Hide() end end
end
function OV.hold.ftStep(m, el)
    local now = GetTime()
    local ms = (tonumber(el) or 0) * 1000
    if ms > m.cur then m.cur = ms end
    if now - m.bt >= 1 then m.prev, m.cur, m.bt = m.cur, 0, now end
    local b = OV.hold.ftBucket(math.max(m.cur, m.prev))
    local ft = OV.hold.ft
    if OV.hold.ftBucket(ms) >= (ft or 0) then m.hiAt = now end
    if not ft or b > ft then OV.hold.ft = b; m.hiAt = now
    elseif b < ft and now - m.hiAt >= 5 then OV.hold.ft = b end
end
-- the clock's real need (its wc-hn: the hold time it was given out of combat), nil before the clock exists
function OV.hold.need()
    local ck = OV.hold.ck
    return ck and TN(function() return ck:GetAttribute("wc-hn") end) or nil
end
-- m199 THE FIRE POINT in seconds: F = n x (0.2 + f) + f + 0.010 (n the clock's need, else the stored wish; f the game's longest frame,
-- 25 ms unknown) - the app's ring fills to it and its launcher lets the kept press go for the game then; the Bind box times to it.
-- m202: + the app's session bump (OV.hold.bump x 34 ms: the launcher's own F after a SHORT fire)
function OV.hold.fireSecs(n)
    n = n or OV.hold.need() or OV.hold.ticks()                          -- m226: [n] a place's own looks
    local f = OV.hold.ft or 25
    return (n * (200 + f) + f + 10 + 34 * (OV.hold.bump or 0)) / 1000
end
-- m204 THE RING'S FULL POINT in seconds: R = (n - 1) x 0.2 - f - 0.010 - before the earliest moment our router can count its n-th look
-- (the game's state driver may look in the keep's own frame, then every 0.2 s and a frame), less a frame and 10 ms: a release before it
-- is always the tap; from it the app's launcher holds the release down for the game to F (fireSecs), where the hold casts. The bump
-- does not move it (it holds back LATE looks)
function OV.hold.ringSecs(n)
    n = n or OV.hold.need() or OV.hold.ticks()                          -- m226: [n] a place's own looks
    local f = OV.hold.ft or 25
    return math.max(0, (n - 1) * 200 - f - 10) / 1000
end

-- m190 THE HOLD SPELLS' COOLDOWNS (the user's pick "A: corner badge": the hold spell's own sweep on its badge): every hold spell of the
-- page in use (a macro's: the spell it casts now), as the fight faces' are read - SPELL_UPDATE_COOLDOWN's isActive / isOnGCD (never
-- secret), the real length out of combat (LEARNED by name, the fight faces' own table), in fights the learned one or the tooltip's; a
-- cast landing starts its cooldown. Only a real cooldown (over 1.5 s; the GCD is not drawn on a badge). `holdcd` on a change: k =
-- { ["<layer>:<pos>"] = { d, l, e } }; a place not in it has none running. m243 (the user, 2026-12-14: "finish those other things"; the
-- MELEE_SET_PLAN "Not in this build": a spell In melee spell had no cooldown sweep on Home's swapped face): `x` the same for each
-- place's In melee spell (In combat's), read the same way (GetSpellCooldown is fine in a fight), so Home's face wearing it sweeps by
-- its own cooldown, never the Press's.
function OV.hold.cds(cast)
    if not OV.hold.usable() then return end
    local now, learned, changed = GetTime(), cdLearned(), false
    local page = gamePage()
    local seen, xseen = {}, {}
    local tab = OV.hold.tabNow()                                        -- PER TAB: the holds that would fire now
    for set = 1, SETS do
        for pos = 1, POSITIONS do
            local k = OV.hold.key(page, set, pos)
            local place = OV.hold.LAYN[set] .. ":" .. pos
            if OV.hold.cdOne(OV.hold.cdNow, seen, place, OV.hold.cdSpell(OV.hold.at(k, tab)), cast, now, learned) then changed = true end
            -- m243: the place's In melee spell (In combat's: the only tab with one), its own cooldown the same way (Home's swapped face)
            if OV.hold.cdOne(OV.hold.xcdNow, xseen, place, OV.hold.cdSpell(OV.ms.at(k, "combat")), cast, now, learned) then changed = true end
        end
    end
    for place in pairs(OV.hold.cdNow) do if not seen[place] then OV.hold.cdNow[place] = nil; changed = true end end
    for place in pairs(OV.hold.xcdNow) do if not xseen[place] then OV.hold.xcdNow[place] = nil; changed = true end end
    if changed then OV.hold.cdSend() end
end
-- m243: the spell an entry casts now (a spell; a macro's spell now), or nil (an item's is the itemcd document's)
function OV.hold.cdSpell(e)
    return e and ((OV.ftKind(e) == "spell" and e) or (OV.ftKind(e) == "macro" and OV.macSpell(e.n))) or nil
end
-- m243: one place's cooldown into [tbl] (the holds' or the In melee spells'); true = changed. As m190 read it: SPELL_UPDATE_COOLDOWN's
-- isActive / isOnGCD (never secret), the real length out of combat (LEARNED by name), in fights the learned one or the tooltip's; a cast
-- landing starts it; only a real cooldown (over 1.5 s)
OV.hold.xcdNow = {}
function OV.hold.cdOne(tbl, seen, place, c, cast, now, learned)
    local changed = false
    local cur = tbl[place]
    if cur and (now >= cur.t0 + cur.d or not c or cur.n ~= c.n) then tbl[place] = nil; cur = nil; changed = true end
    if type(c) ~= "table" or type(c.n) ~= "string" then return changed end
    seen[place] = true
    if cast then
        if cast == c.n then
            local d = learned[c.n] or OV.tcdOf(c.id)
            if d and d > 1.5 then tbl[place] = { d = d, t0 = now, e = true, n = c.n, cast = true }; changed = true end
        end
        return changed
    end
    local ok, info = pcall(C_Spell.GetSpellCooldown, c.id or c.n)
    local active = ok and type(info) == "table" and TB(function() return info.isActive end) == true
    local gcd = ok and type(info) == "table" and TB(function() return info.isOnGCD end) == true
    if not active then
        if cur and not (cur.cast and now < cur.t0 + cur.d - 0.2 and now - cur.t0 < 2) then tbl[place] = nil; changed = true end
    elseif gcd then
        if cur and cur.cast and now - cur.t0 >= 2 and cur.t0 + cur.d - now > 1.5 then tbl[place] = nil; changed = true end
    elseif not gcd then
        local dur = SN(function() return info.duration end)
        local st = SN(function() return info.startTime end)
        if dur and dur > 1.5 then
            learned[c.n] = dur
            if not cur or math.abs((cur.t0 + cur.d) - ((st or now) + dur)) > 0.05 then
                tbl[place] = { d = dur, t0 = st or now, n = c.n }; changed = true
            end
        elseif not cur then
            local d, t0 = learned[c.n] or OV.tcdOf(c.id), now
            local w = OV.cdWas[c.n]                                         -- m250: from its own start (another page's or form's place meanwhile)
            if w and now < w.t0 + w.d then d, t0 = w.d, w.t0 end
            if d and d > 1.5 then tbl[place] = { d = d, t0 = t0, e = true, n = c.n }; changed = true end
        end
    end
    return changed
end
-- m243: `x` = the In melee spells' own cooldowns by place, as `k` (Home's swapped face draws its sweep from it, never the Press's)
function OV.hold.cdSend()
    pcall(function()
        local now = GetTime()
        local function out(tbl)
            local k = {}
            for place, c in pairs(tbl) do
                local left = c.d - (now - c.t0)
                if left > 0 then k[place] = { d = c.d, l = math.floor(left * 1000 + 0.5) / 1000, e = c.e or nil } end
            end
            return next(k) and k or nil
        end
        WC.send(WC.encode({ type = "holdcd", v = PV, k = out(OV.hold.cdNow), x = out(OV.hold.xcdNow) }))
        WC.push()
    end)
end
-- a press that ran a hold spell (the router's post-click on the kept press's release, kind "slothold"): the top-screen bar's flash
-- (ActionBar's WC.holdFired)
function OV.hold.fired(b, pos)
    if TS(function() return b:GetAttribute("wc-kind") end) ~= "slothold" then return end
    local lay = OV.LAYW[TS(function() return b:GetAttribute("wc-lay") end) or ""] or "bare"
    pcall(OV.hold.follow, b, pos, lay)                                  -- m195: its cast, followed (before the top bar hears the fire)
    if type(WC.holdFired) == "function" then pcall(WC.holdFired, pos, lay) end
    pcall(OV.hold.afterFire)                                            -- m199: queued at once? the GCD? the none check armed
end
-- m195 THE HOLD SPELL'S OWN CAST, FOLLOWED: the spell the release ran (the place's hold on the tab the press took: a base face's own,
-- else the slot under the press on its layer; a macro's spell now) is watched in the player's cast events for OV.hold.FOLLOW s (a
-- cast / channel: to its end; m199: while it is QUEUED, up to OV.hold.QCAP s). Read only; plain documents
OV.hold.FOLLOW = 3
-- m199: the none check's wait after the fire, a cast-time spell's wait for its START, a queued spell's longest follow
OV.hold.NONE_S, OV.hold.CT_WAIT, OV.hold.QCAP = 0.15, 0.5, 30
-- m199: the hold entry and its spell for a press of router button [b] at [pos] (the place's hold on the tab the press takes: a base
-- face's own, else the slot under the press on its layer; a macro's spell now); read only (the keep word's hid, the follow)
function OV.hold.spellOf(b, pos)
    local tab = OV.hold.tabOf(b)
    local anchor = TS(function() return b:GetAttribute("wc-lay") end)
    local e = (anchor == "top" and pos >= 5) and OV.hold.at("f" .. pos, tab) or nil
    if not e then
        local _, _, slot = OV.pressAt(b)
        e = slot and OV.hold.at(slot, tab) or nil
    end
    local c = e and ((OV.ftKind(e) == "spell" and e) or (OV.ftKind(e) == "macro" and OV.macSpell(e.n))) or nil
    return e, c
end
function OV.hold.follow(b, pos, lay)
    local _, c = OV.hold.spellOf(b, pos)
    local id = c and c.id or nil
    local ct = id and SN(function() local i = C_Spell.GetSpellInfo(id); return i and i.castTime end) or nil
    OV.hold.fire = { pos = pos, lay = lay, id = id, n = c and c.n or nil, t = GetTime(), ct = ct }
end
-- m199 THE KEEP WORD (a kept key-down, the router's post-click): the launcher lets this press go for the game at its fire point
function OV.hold.keepSay(b, pos)
    pcall(OV.hold.keptNow, pos, b)                                      -- m203: this keep's F, frozen (OV.hold.shortSeen at its release)
    local okS, e, c = pcall(OV.hold.spellOf, b, pos)
    -- m226: the press's own hold time (need), and a double tap's keep (dt, its window dw: the launcher holds its release that long)
    local dt = TB(function() return b:GetAttribute("wc-hk-d") end) == true
    WC.send(WC.encode({ type = "facecast", v = PV, pos = pos, hk = "keep", kind = "holdkeep",
                        lay = OV.LAYW[TS(function() return b:GetAttribute("wc-lay") end) or ""] or "bare", key = R.keys[pos],
                        t = GetTime(), need = OV.hold.needOf(b), hid = (okS and type(c) == "table" and c.id) or nil, fight = inCombat() or nil,
                        dt = dt and 1 or nil, dw = dt and OV.hold.dwOf(okS and e or nil) or nil,
                        own = (TN(function() return b:GetAttribute("wc-hk-n") end) and 1) or nil,      -- m226: the place's own hold time
                        mk = (TB(function() return b:GetAttribute("wc-hm") end) == true) and 1 or nil,      -- m204: the armed code reached the router
                        ax = TS(function() return b:GetAttribute("wc-ax") end) }))                          -- m233: what it read there
    WC.push()
end
-- m199: the clock's count on the router button at [pos] became [n] (its OnAttributeChanged): the need-th look's time (the slack)
OV.hold.needAt = {}
OV.hold.lookAt = {}
function OV.hold.looked(pos, n)
    if type(n) ~= "number" or n <= 0 then OV.hold.needAt[pos] = nil; OV.hold.lookAt[pos] = nil return end
    local now = GetTime()
    local k = OV.hold.keptAt[pos]
    local dt = (type(k) == "table") and math.floor(math.max(0, now - k.t) * 1000 + 0.5) / 1000 or nil
    -- m206: the first look (the clock's phase: the app's ring fills to the need-th look's earliest time) and the need-th (fire now)
    if n == 1 then
        OV.hold.lookAt[pos] = now
        if dt then pcall(function() WC.send(WC.encode({ type = "facecast", v = PV, pos = pos, hk = "look", key = R.keys[pos], dt = dt })); WC.push() end) end
    end
    if n == ((type(k) == "table" and k.n) or OV.hold.need() or 3) then          -- m226: the press's own hold time
        OV.hold.needAt[pos] = now
        pcall(function() WC.send(WC.encode({ type = "facecast", v = PV, pos = pos, hk = "ready", key = R.keys[pos], dt = dt })); WC.push() end)
    end
end
-- m203 THE BUMP IN A FIGHT TOO (the int/1533 review, round 2): the app sends its session bump only out of a fight (Book b88's page-4
-- codes), so a SHORT fire in a fight left our F - ActionBar's ring, the only one in single screen mode - up to 0.1 s ahead of the cast
-- until the fight's end. We see a SHORT ourselves: a kept press's release that ran the tap ONE look short (hn = need - 1) at or after
-- the moment its need-th look was due (the keep's frozen F less one frame and the 10 ms margin: n x (0.2 + f) + the bump) - the
-- launcher's early fire at F whose up beat a late look, as the app's HoldRelease.short() counts it (its up is read up to a frame either
-- side of F). We step our bump as the app steps its own (+1, up to 3), at once, in a fight too. In memory only (no saved variable, no
-- attribute, no binding); the app's own steps still win out of a fight (it sends them while hold.hb differs). A release before the
-- need-th look was due is the player's own tap (never a step); two looks short is not the launcher's one-look miss
OV.hold.keptAt = {}
function OV.hold.keptNow(pos, b)
    local n = OV.hold.needOf(b)                                         -- m226: the press's own hold time
    OV.hold.keptAt[pos] = { t = GetTime(), f = OV.hold.fireSecs(n), ft = OV.hold.ft or 25, n = n }
end
function OV.hold.shortSeen(pos, hn, need)
    local k = OV.hold.keptAt[pos]
    OV.hold.keptAt[pos] = nil
    if type(k) ~= "table" or type(hn) ~= "number" or type(need) ~= "number" or hn ~= need - 1 then return false end
    if GetTime() - k.t < k.f - (k.ft + 10) / 1000 - 1e-6 then return false end
    return OV.hold.setBump(math.min(3, (OV.hold.bump or 0) + 1))
end
-- m199: a kept press's release at [pos]: hn = the looks counted, need = the clock's, sl = the seconds since the need-th look (a hold)
function OV.hold.relInfo(pos, b)
    local hn = TN(function() return b:GetAttribute("wc-hk-t") end)
    local need = OV.hold.needOf(b)                                      -- m226: the press's own hold time
    local at = OV.hold.needAt[pos]
    OV.hold.needAt[pos] = nil
    local sl = (at and hn and need and hn >= need) and math.floor(math.max(0, GetTime() - at) * 1000 + 0.5) / 1000 or nil
    pcall(OV.hold.shortSeen, pos, hn, need)                             -- m203: a SHORT fire steps our bump (a fight too)
    return { hn = hn, need = need, sl = sl }
end
function OV.hold.relSafe(pos, b)
    local ok, r = pcall(OV.hold.relInfo, pos, b)
    return (ok and type(r) == "table") and r or nil
end
-- m199: one word on the fired hold [f]: to the app (holdcast) and the top bar (WC.holdCast)
function OV.hold.say(f, st, d, gl)
    pcall(function()
        WC.send(WC.encode({ type = "holdcast", v = PV, pos = f.pos, lay = f.lay, st = st,
                            d = d and math.floor(d * 1000 + 0.5) / 1000 or nil, gl = gl and math.floor(gl * 1000 + 0.5) / 1000 or nil }))
        WC.push()
    end)
    if type(WC.holdCast) == "function" then pcall(WC.holdCast, f.pos, st, d, gl) end
end
-- the fired hold's spell is CURRENT (queued for the next swing, or waiting for its target / ground cursor: the game's checked look)
function OV.hold.current(f)
    if not f.id then return false end
    return TB(function() return C_Spell.IsCurrentSpell(f.id) end) == true
end
-- the player is casting / channelling the fired hold (no id: any cast that started since the fire)
function OV.hold.casting(f)
    if f.id then
        return SN(function() return select(9, UnitCastingInfo("player")) end) == f.id
            or SN(function() return select(8, UnitChannelInfo("player")) end) == f.id
    end
    local st = SN(function() return select(4, UnitCastingInfo("player")) end) or SN(function() return select(4, UnitChannelInfo("player")) end)
    return st ~= nil and st >= (f.t - 0.05) * 1000
end
-- the GCD the fired hold started, its seconds left (nil: none seen): the hold spell's cooldown on the GCD (isOnGCD: never secret), a
-- cooldown of at most 2 s that started with it, or the bar's own GCD read (WC.gcdRun) since the fire. [own] (the fix pass: a queued
-- hold that went off): the hold spell's own reads only - another spell's GCD that started while it waited for the swing is not its own
function OV.hold.gcdLeft(f, own)
    local now = GetTime()
    local g = rawget(WC, "gcdRun")
    local run = (type(g) == "table" and type(g.s) == "number" and type(g.d) == "number" and g.s >= f.t - 0.05) and (g.s + g.d - now) or nil
    local gsc = type(C_Spell) == "table" and C_Spell.GetSpellCooldown or nil
    if f.id and gsc then
        local ok, info = pcall(gsc, f.id)
        if ok and type(info) == "table" then
            local st = SN(function() return info.startTime end)
            local du = SN(function() return info.duration end)
            local on = TB(function() return info.isOnGCD end) == true
            if st and du and du > 0 and du <= 2 and st >= f.t - 0.05 then return math.max(0, st + du - now) end
            if on then return math.max(0, run or ((st and du and du > 0) and (st + du - now)) or (WC.gcdLearn or 1.5)) end
        end
    end
    if not own and run and run > 0 then return run end
    return nil
end
function OV.hold.gcdCheck()
    local f = OV.hold.fire
    if not f or f.gcd then return end
    if f.q then
        -- the fix pass: queued - no word (a GCD running now may be the last spell's); the hold spell's own "on the GCD" read noted
        -- (trustworthy inside SPELL_UPDATE_COOLDOWN, where the event frame calls this): an on-GCD spell that goes off from the queue (the
        -- game's spell-queue window) starts its own, castEv's success says it
        local gsc = f.id and type(C_Spell) == "table" and C_Spell.GetSpellCooldown or nil
        if gsc then
            local ok, info = pcall(gsc, f.id)
            if ok and type(info) == "table" and TB(function() return info.isOnGCD end) == true then f.ongcd = true end
        end
        return
    end
    local gl = OV.hold.gcdLeft(f)
    if gl then f.gcd = true; OV.hold.say(f, "gcd", nil, gl) end
end
-- right after the fire (the post-click): queued now? the GCD already? and the none check in OV.hold.NONE_S
function OV.hold.afterFire()
    local f = OV.hold.fire
    if not f then return end
    if OV.hold.casting(f) then f.cast = true                           -- a cast already running (its own "current"): not a queue
    elseif OV.hold.current(f) then f.q = true; f.span = OV.hold.QCAP; OV.hold.say(f, "q") end
    pcall(OV.hold.gcdCheck)
    if C_Timer and C_Timer.After then C_Timer.After(OV.hold.NONE_S, function() pcall(OV.hold.noneCheck, f) end) end
end
-- THE NONE CHECK (the user: "with instant cast abilities if I dont instantly get a [gcd] then [don't] linger on it"): no GCD, no cast,
-- not current, not yet ok / failed - the takeover goes at once ("none"); a spell with a cast time waits for its START up to
-- OV.hold.CT_WAIT s (the server's round trip)
-- (the fix pass) [f.okd]: it already went off (its SUCCEEDED came before this check, castEv): its ok now when a GCD showed, else none
function OV.hold.noneCheck(f)
    if OV.hold.fire ~= f or f.q or f.cast then return end
    pcall(OV.hold.gcdCheck)
    if f.gcd then
        if f.okd then OV.hold.fire = nil; OV.hold.say(f, "ok") end
        return
    end
    if not f.okd then
        if OV.hold.casting(f) then return end                           -- its START word comes / came
        if OV.hold.current(f) then f.q = true; f.span = OV.hold.QCAP; OV.hold.say(f, "q") return end
    end
    local now = GetTime()
    if not f.okd and (f.ct or 0) > 0 and now - f.t < OV.hold.CT_WAIT - 1e-6 then
        if C_Timer and C_Timer.After then C_Timer.After(OV.hold.CT_WAIT - (now - f.t), function() pcall(OV.hold.noneCheck, f) end) end
        return
    end
    OV.hold.fire = nil
    OV.hold.say(f, "none")
end
-- the queue changed (CURRENT_SPELL_CAST_CHANGED, PLAYER_SWING): queued now (a frame after the fire), or no longer - its swing's
-- SUCCEEDED gets 0.2 s to come ("ok", castEv), else it was unqueued ("fail": cancelled, the target died, not enough rage)
function OV.hold.qCheck()
    local f = OV.hold.fire
    if not f then return end
    local cur = OV.hold.current(f)
    if not f.q then
        if cur and not f.cast and not OV.hold.casting(f) then f.q = true; f.span = OV.hold.QCAP; OV.hold.say(f, "q") end
        return
    end
    if cur or f.qEnd then return end
    f.qEnd = GetTime()
    if C_Timer and C_Timer.After then
        C_Timer.After(0.2, function() if OV.hold.fire == f then OV.hold.fire = nil; OV.hold.say(f, "fail") end end)
    end
end
-- one of the player's cast events [e] for spell id [sid] (nil: secret / none): our fired hold's -> its word to the app and the top bar
function OV.hold.castEv(e, sid)
    local f = OV.hold.fire
    if not f then return end
    local now = GetTime()
    if now - f.t > (f.span or OV.hold.FOLLOW) then OV.hold.fire = nil return end
    if not (f.id and sid and sid == f.id) then return end
    local st, d = nil, nil
    if e == "UNIT_SPELLCAST_START" or e == "UNIT_SPELLCAST_CHANNEL_START" then
        local ch = e == "UNIT_SPELLCAST_CHANNEL_START"
        local en = SN(function() return select(5, (ch and UnitChannelInfo or UnitCastingInfo)("player")) end)
        d = en and math.max(0, en / 1000 - now) or nil
        st, f.cast, f.ch = "cast", true, ch
        f.span = (now - f.t) + (d or 0) + 1
    elseif e == "UNIT_SPELLCAST_SUCCEEDED" then
        if f.ch then return end                                         -- a channel succeeds at its start: its stop ends it
        -- the fix pass (the user: "if I dont instantly get a [gcd] then [don't] linger on it"): a hold that WENT OFF with no cast (an
        -- instant, or a queued swing / spell landing) is ok only with a GCD of its own (its gcd word first) - else none, back at once (an
        -- interrupt, a trinket, a racial off the GCD; a next-swing Raptor Strike that landed: the game's own checked ring clears then too).
        -- An unqueued instant's SUCCEEDED before the none check (OV.hold.NONE_S after the fire): that check says which (f.okd)
        if not f.cast then
            if f.q then
                if not f.gcd then
                    local gl = OV.hold.gcdLeft(f, true)
                    if not gl and f.ongcd then gl = OV.hold.gcdLeft(f) or (WC.gcdLearn or 1.5) end
                    if gl then f.gcd = true; OV.hold.say(f, "gcd", nil, gl) end
                end
            else
                pcall(OV.hold.gcdCheck)
                if not f.gcd and now - f.t < OV.hold.NONE_S then f.okd = true return end
            end
            if not f.gcd then
                OV.hold.fire = nil
                OV.hold.say(f, "none")
                return
            end
        end
        st = "ok"
    elseif e == "UNIT_SPELLCAST_CHANNEL_STOP" then
        st = "ok"
    elseif e == "UNIT_SPELLCAST_FAILED" or e == "UNIT_SPELLCAST_INTERRUPTED" then
        st = "fail"
    else
        return
    end
    if st ~= "cast" then OV.hold.fire = nil end
    OV.hold.say(f, st, d)
end
-- m195: the router button at game position [pos] keeps a press now (a read of its wc-hk: the top bar's charge ring)
WC.padMapKept = function(pos)
    local b = (pos ~= 7) and ((FACE[pos] and face.buttons[pos]) or (type(pos) == "number" and pos <= 4 and R.dbtn[pos])) or nil
    return b ~= nil and TS(function() return b:GetAttribute("wc-hk") end) ~= nil
end
WC.padMapHold = function() return OV.hold end                          -- the off-device tests' handle (read only)
do
    local hf = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_ENABLED", "LOADING_SCREEN_ENABLED", "LOADING_SCREEN_DISABLED",
                         "SPELL_UPDATE_COOLDOWN", "ACTIONBAR_PAGE_CHANGED", "UPDATE_BONUS_ACTIONBAR",
                         "CURRENT_SPELL_CAST_CHANGED", "PLAYER_SWING" }) do pcall(hf.RegisterEvent, hf, e) end   -- m199: the queue's end
    pcall(function() hf:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
    -- m195: the fired hold's own cast (OV.hold.castEv; one word each, only while a fired hold is followed)
    for _, e in ipairs({ "UNIT_SPELLCAST_START", "UNIT_SPELLCAST_CHANNEL_START", "UNIT_SPELLCAST_FAILED", "UNIT_SPELLCAST_INTERRUPTED",
                         "UNIT_SPELLCAST_CHANNEL_STOP" }) do pcall(function() hf:RegisterUnitEvent(e, "player") end) end
    hf:SetScript("OnEvent", function(_, e, a1, a2, a3)
        -- m199: a fired hold's queue (queued / its end) and its GCD
        if e == "CURRENT_SPELL_CAST_CHANGED" or e == "PLAYER_SWING" then if OV.hold.fire then pcall(OV.hold.qCheck) end return end
        if e == "SPELL_UPDATE_COOLDOWN" and OV.hold.fire then pcall(OV.hold.gcdCheck) end
        if e:sub(1, 15) == "UNIT_SPELLCAST_" and OV.hold.fire then pcall(OV.hold.castEv, e, SN(function() return a3 end)) end
        if e:sub(1, 15) == "UNIT_SPELLCAST_" and e ~= "UNIT_SPELLCAST_SUCCEEDED" then return end
        if e == "PLAYER_ENTERING_WORLD" then
            OV.hold.loading = false
            pcall(OV.hold.forget); pcall(OV.hold.clean); pcall(OV.hold.clockArm)
        elseif e == "PLAYER_REGEN_ENABLED" then
            if OV.hold.pend then pcall(OV.hold.clockArm) end
        elseif e == "LOADING_SCREEN_ENABLED" then
            OV.hold.loading = true; pcall(OV.hold.clean); pcall(OV.hold.tick)
        elseif e == "LOADING_SCREEN_DISABLED" then
            OV.hold.loading = false; pcall(OV.hold.tick)
        elseif e == "UNIT_SPELLCAST_SUCCEEDED" then
            local n = SN(function() return a3 end) and TS(function() return C_Spell.GetSpellName(a3) end)
            if n then pcall(OV.hold.cds, n) end
        else
            pcall(OV.hold.cds)
        end
    end)
    if C_Timer and C_Timer.NewTicker then pcall(C_Timer.NewTicker, 0.25, function() pcall(OV.hold.tick) end) end
end

-- ---------------------------------------------------------------- THE LT / RT PROBE (TEST BUILDS ONLY; feat/button-modes, 2026-12-07)
-- The user's ask: "I want a controller setting to basically be able to change all and create from modifiers to bindable buttons" ("just
-- lt and rt"); their pick: "Probe it on the Thor first". The question: can LT alone or RT alone ever fire a binding, or reach the add-on
-- as its own press? Started ONLY by the app's test build (Book's fourth-page code 38, sent once a run when the Controller room closes;
-- a release app never sends it), out of combat. For SECS seconds it logs, as "wcprobe" documents whose `w` starts "WCPROBE LTRT":
--   * "cvar": the game's emulated modifiers (GamePadEmulateShift / Ctrl / Alt, READ ONLY) and what each chord is bound to now;
--   * "bind <chord> down|up": a non-saving override binding (SetOverrideBindingClick on our own frame, not a priority one) on each of
--     PADLTRIGGER / PADRTRIGGER, bare and with SHIFT- / CTRL- / ALT-, onto a plain (insecure) button of ours that only logs;
--   * "set <chord> ok|no": each override read back (GetBindingAction(chord, true));
--   * "state lt=0|1 rt=0|1 shift ctrl alt": every change of the controller's mapped state (the triggers' buttons) and the modifiers;
--   * "event <name> <arg>": the game's own pad / modifier events, if this client has them;
--   * "end": the overrides cleared (ClearOverrideBindings on our frame; waits for the fight's end when one runs).
-- It casts nothing, writes no CVar, saved binding or macro; nothing of it outlives the probe or a reload. (All of it in OV.ltrt:
-- the main chunk has no local left.)
OV.ltrt = { on = false, n = 0, SECS = 60, KEYS = { "PADLTRIGGER", "PADRTRIGGER" }, MODS = { "", "SHIFT-", "CTRL-", "ALT-" } }
function OV.ltrt.say(w)
    OV.ltrt.n = OV.ltrt.n + 1
    pcall(function() WC.send(WC.encode({ type = "wcprobe", w = "WCPROBE LTRT " .. w, n = OV.ltrt.n, t = GetTime() })); WC.push() end)
end
function OV.ltrt.state()
    local gp = rawget(_G, "C_GamePad")
    local lt, rt = false, false
    if type(gp) == "table" and type(gp.GetDeviceMappedState) == "function" then
        local dev = type(gp.GetActiveDeviceID) == "function" and S(gp.GetActiveDeviceID) or nil
        local ok, st = pcall(gp.GetDeviceMappedState, dev)
        local bt = ok and type(st) == "table" and T(function() return st.buttons end) or nil
        local li, ri = padIndex("PADLTRIGGER"), padIndex("PADRTRIGGER")
        if type(bt) == "table" then
            lt = li ~= nil and T(function() return bt[li] end) == true
            rt = ri ~= nil and T(function() return bt[ri] end) == true
        end
    end
    local function b(v) return v and "1" or "0" end
    return "lt=" .. b(lt) .. " rt=" .. b(rt) .. " shift=" .. b(TB(function() return IsShiftKeyDown() end) == true)
        .. " ctrl=" .. b(TB(function() return IsControlKeyDown() end) == true) .. " alt=" .. b(TB(function() return IsAltKeyDown() end) == true)
end
function OV.ltrt.stop()
    if not OV.ltrt.on then return end
    if inCombat() then OV.ltrt.waitEnd = true return end                  -- overrides change out of combat only: at the fight's end
    OV.ltrt.on, OV.ltrt.waitEnd = false, nil
    if OV.ltrt.owner then pcall(ClearOverrideBindings, OV.ltrt.owner); OV.ltrt.owner:SetScript("OnUpdate", nil) end
    local left = {}
    for _, k in ipairs(OV.ltrt.KEYS) do
        for _, m in ipairs(OV.ltrt.MODS) do
            local a = TS(function() return GetBindingAction(m .. k, true) end)
            if a and a:find("WowCompanionLtRtProbe", 1, true) then left[#left + 1] = m .. k end
        end
    end
    OV.ltrt.say("end cleared=" .. (#left == 0 and "yes" or ("NO " .. table.concat(left, ","))))
end
function OV.ltrt.start(secs)
    if inCombat() then OV.ltrt.say("refused combat") return false end
    if OV.ltrt.on then OV.ltrt.untilAt = GetTime() + (OV.ltrt.secs or OV.ltrt.SECS) OV.ltrt.say("again") return true end
    OV.ltrt.secs = (type(secs) == "number" and secs > 0 and secs <= 300) and secs or OV.ltrt.SECS
    OV.ltrt.owner = OV.ltrt.owner or CreateFrame("Frame", nil, UIParent)
    OV.ltrt.on, OV.ltrt.untilAt, OV.ltrt.last = true, GetTime() + OV.ltrt.secs, nil
    local cv = {}
    for _, m in ipairs({ "Shift", "Ctrl", "Alt" }) do cv[#cv + 1] = m .. "=" .. tostring((TS(function() return GetCVar("GamePadEmulate" .. m) end))) end
    OV.ltrt.say("start secs=" .. OV.ltrt.secs .. " idx=" .. R.trNow() .. " cvar " .. table.concat(cv, " "))
    OV.ltrt.btn = OV.ltrt.btn or {}
    local i = 0
    for _, k in ipairs(OV.ltrt.KEYS) do
        for _, m in ipairs(OV.ltrt.MODS) do
            i = i + 1
            local chord = m .. k
            OV.ltrt.say("was " .. chord .. " = " .. tostring((TS(function() return GetBindingAction(chord, true) end))))
            local name = "WowCompanionLtRtProbe" .. i
            local b = OV.ltrt.btn[i]
            if not b then
                b = CreateFrame("Button", name, UIParent)
                b:SetSize(1, 1); b:SetAlpha(0); b:EnableMouse(false)
                pcall(b.RegisterForClicks, b, "AnyDown", "AnyUp")
                b:SetScript("OnClick", function(_, _, down) if OV.ltrt.on then OV.ltrt.say("bind " .. chord .. " " .. (down and "down" or "up") .. " " .. OV.ltrt.state()) end end)
                OV.ltrt.btn[i] = b
            end
            pcall(SetOverrideBindingClick, OV.ltrt.owner, false, chord, name, "LeftButton")
            local a = TS(function() return GetBindingAction(chord, true) end)
            OV.ltrt.say("set " .. chord .. " " .. ((a and a:find(name, 1, true)) and "ok" or ("no " .. tostring(a))))
        end
    end
    OV.ltrt.owner:SetScript("OnUpdate", function()
        if not OV.ltrt.on then return end
        local s = OV.ltrt.state()
        if s ~= OV.ltrt.last then OV.ltrt.last = s OV.ltrt.say("state " .. s) end
        if GetTime() >= OV.ltrt.untilAt and not OV.ltrt.waitEnd then OV.ltrt.stop() end
    end)
    return true
end
OV.ltrt.ef = CreateFrame("Frame")
do
    local ef = OV.ltrt.ef
    for _, e in ipairs({ "GAME_PAD_BUTTON_DOWN", "GAME_PAD_BUTTON_UP", "MODIFIER_STATE_CHANGED", "PLAYER_REGEN_ENABLED" }) do pcall(ef.RegisterEvent, ef, e) end
    ef:SetScript("OnEvent", function(_, e, a, b)
        if e == "PLAYER_REGEN_ENABLED" then if OV.ltrt.waitEnd then OV.ltrt.waitEnd = nil; OV.ltrt.stop() end return end
        if OV.ltrt.on then OV.ltrt.say("event " .. e .. " " .. tostring(a) .. " " .. tostring(b)) end
    end)
end
WC.padMap.ltrtProbe = function(secs) return OV.ltrt.start(secs) end
WC.padMapLtRt = function() return OV.ltrt end                              -- the off-device tests' handle (read only)

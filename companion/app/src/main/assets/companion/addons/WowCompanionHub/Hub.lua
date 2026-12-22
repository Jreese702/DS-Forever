-- WowCompanionHub / Hub.lua
-- GAME UI ON THE TOP SCREEN: which of the game's own elements are drawn, set by ONE TAP.
--
-- The companion rebuilds pieces of the game's UI on the bottom screen (the minimap, the controller
-- bars, ...), so the game's own copy can leave the top screen. USER RULING 2026-09-27: every such
-- element has a setting with three modes, kept by the APP (SavedVariables do not read back on this
-- build):
--     On       the game keeps drawing it
--     Off      hidden while the companion runs
--     Dynamic  hidden only while the room that replaces it is on the bottom screen
-- The app works out from those modes and the room on screen which elements should be hidden, and
-- says so here.
--
-- ONE TAP CARRIES THE WHOLE LAYOUT. Going from the Map room to the Cast room with both elements on
-- Dynamic changes two elements at once. Two taps for one touch would break the lock (one touch =
-- one game action), so the pad row "ui" has one cell per LAYOUT: the column number is a bit mask,
-- bit b set = the element with that bit is hidden. A layout is absolute, so a repeated or stale tap
-- changes nothing, and a finger landing on the row by accident only shows or hides UI.
--
-- COMBAT: an element that cannot change in combat waits here until combat ends. The app sends its
-- one tap and reads `pending`; it never has to tap again for it.
--
-- NOTHING IN HERE EDITS ANOTHER SESSION'S FILE. The elements are driven through functions their
-- owners already export (Map.lua: WC.hideMinimap / WC.showMinimap; ActionBar.lua on the cast
-- branch: WC.hudHide / WC.hudShow). Another addon adds its own with WC.hub.element().

-- hub63 SPLIT-HUD (the user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"): Settings > Top screen's one "Controller bars" tile (the controller
-- bars with their riders: the buffs, debuffs, durability and the XP bar) is three tiles, Controller UI / Buffs / XP bar, and the
-- layout editor lists each on its own (it lists a frame only while it is visible, and the one bit hid all three at once). The five
-- layout bits are all held and the pad has no free row, so the three SHARE bit 1: each part has a word (HS below) - "on" / "off" /
-- ride (the bit decides, the default) - and the app sends a word on the layout editor's row "lay" while that editor is closed, the
-- meters' way (columns 24-32; the Settings room holds the row then). Three parts on one mode need no word: exactly the old element.
-- Alpha only (WC.hudHide / WC.hudShow, the riders' SetAlpha), so combat changes nothing; no CVar, no Blizzard open / close.
-- hub64 (the same request, "we need to split out the Buffs controller UI and XP bar"; the review): the words live for this session
-- only (nothing saved: a login without the app shows every part, the old Off), and a word that lands just after the editor opened
-- is dropped uncounted (columns 24-32 are the editor's Copy from / Reset / Reach / Smaller while it is open).
-- hub80 (issue 629): the words that took are kept per character with the layout (hubLy[key].hs) and put back ONLY by the app's
-- restore tap, as hub67 does the mask and the switches: a login without the app still shows every part.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S = WC.S

-- hub53 (fix/party-target-highlight, the user 2026-11-13: "there is a bug when targeting a party member, there is a highlight where the
-- old raid frames used to be at"): the hidden party group's ignoreParentAlpha regions follow it (hub.phlApply, beside hub.hmApply).
-- hub40 (fix/top-party, the user 2026-11-12: the party bar "a mile long"): every top party bar one column wide, re-sized on a K change.
-- hub39 (int/1429): party-combat hub38 (the player / pet row, the Select side tab) with combat-nav's PadMap m134-m136
-- hub50 (the user, 2026-11-13, picking the rim's corner: "Square-notched, smooth"): WC.uf uf21 - THE RIM KEEPS THE OLD CORNER SHAPE.
-- hub49's rim art had rounded corners; now hud_rim_<2|4|8|16>.tga (tools/make_hud_rim.py) draw the game's HUD art's own squarer
-- corner, cut at 45 degrees (3 texels along each side, so the level box beside the bar reads as the old notch), anti-aliased, no stair
-- steps. Same canvas, same nine-slice cut and sizes, LINEAR, the level pick unchanged. The player's own HUD bar (Trail.lua) untouched.
-- hub49 (the user, 2026-11-13: "The shaper bar still looks so fucking pixelated on the corners"): WC.uf uf20 - THE SMOOTH RIM. The
-- target bar, its level box, the target of target, the party rows and every hudBox drop the game's 19-texel HUD art (blown up ~3x:
-- smeared before uf18, stair-stepped by uf18's NEAREST) for OUR OWN rim (WowCompanion/Media/hud_rim_<2|4|8|16>.tga, tools/make_hud_rim.py:
-- anti-aliased rounded corners, the same colours and thickness), LINEAR filtered, the level picked so the art only ever downscales.
-- hub52 (the user, 2026-11-13, on the target plates: "the enemy name plate arrow and glyph replacement seems to sit in front of the main
-- target bar however, that main target bar should be the top most layer"; "the button glyph size on the target bar should be about the
-- same size as the name plate one, the name plate one should be slightly smaller"; "friendly plates off ... maybe we should set this as a
-- toggle defaulted to off"): WC.uf uf22 - the target bar and its fly copy on top of the plate's arrow / Y glyph / spyglass (TB.STRATA,
-- TB.LVL), the bar's Y glyph the plate glyph's old size and the plate's 0.85 of it (UF.yPlate); "uisw" NPF_OFF 38 / NPF_ON 39 -> Trail
-- ag10's WC.live.friendsSet (the doc's sw.npf / set.npf).
local HV = "hub102"         -- hub102 THE GOODBYE (Safety dr2; hub.bye): the top screen as at a load without the app, nothing forgotten; hub101 THE PARTY ROWS' GLYPHS AND THE SELECT TAB FOLLOW THE GLYPH SET (ActionBar nbar59; a player, 2026-12-22: "i made the buttons ps style and it should be a triangle"): PlayStation's Share and Circle, the bumper's own word (L / LB / L1), and another set chosen shows at once (both were drawn once and kept); hub100 THE RESTORE TAP IS THE HELLO (a player, 2026-12-15: "When I switch to my pc I notice my controls are messed up until I disable wow ds forever"; the user's pick "Idle until DS Forever", Safety dr1): the app's ONE restore tap ("ui" column 34, hub67) says WC.hello("restore") before the kept set is put back, so the controller layer and the other held parts start with it; a plain PC session sends no tap and stays idle; hub99 SMART GRAPHICS' WHAT'S NEW STAYS SHUT (fix/fsg-news-1671; the user, 2026-12-15: "smart graphics had a whats new popup, I would like to hide this forever by default for users"; the pick "Block it at runtime"): while DS Forever runs, Forever Smart Graphics is told there is no pending news (its News.Pending wrapped for the session, nothing saved), /fsg whatsnew still opens it - see its note after the Smart Graphics menu; hub98 LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN (feat/levelsmith-hide; the user, 2026-12-10: "it should be hidden and integrated into a tab on the bottom screen"): its panel, arrow and welcome card hidden on show, the bridge told no window is open (Polestar stays) - see its note at the end of this file; hub97 A GUIDE ADD-ON STEPS POLESTAR ASIDE, THROUGH A PUBLIC HOOK (feat/levelsmith, PR 668 rebased by us): WC.guideStepAside(owner, on) - see its note by hub.psSet; hub96 THE APP'S PARTY OVERLAY (feat/single-next; the user's picks 2026-12-07: "The overlay draws them", "Show where uncovered"): in single screen mode with Party mode on, our party rows under the HUD send their layout ("pfgeo": each row's frame and bar rects, the screen size, which row is your target; never a health or power value) and stop drawing the gold ring, the LB glyph and the target chevron - the app's see-through overlay draws those over the rows (PF.overlay / PF.geoStep); hub95 SMART GRAPHICS' OFF PUTS THE RENDER SCALE BACK, MEASURE THIS SPOT GONE (fix/fsg-six-steps; the user, 2026-12-03: "the smart graphics buttons suck ass, when I turn off the render scale doesnt return to normal and pressing any of the buttons doesnt do anything", then "also remove the Measure button on smart graphics"): code 29's 0 (the app's Off) calls Smart.SetEnabled(false) as before - its own write-back restores every knob to the place's profile - and then [FS.restoreScale] checks RenderScale: still off the place's own value (Smart Graphics' Apply.Target, read) by more than half a step, ONE write back to that value through Smart Graphics' own Apply.Write (its own render scale job: a fight holds it to the fight's end; Smart mode's own restore skips a render scale it once failed to write). Only RenderScale, only after that Off, once per press, out of a fight (the first tick after one, within RESTORE_S). The "fsg" document adds prs = the place's own render scale % (Apply.Target, read). Measure this spot (codes 32, the "fsgm" document, m / mn) is gone: code 32 answers "unknown"; a measurement an older Hub left (WowCompanionDB.fsgMeasure, our named profile) is still put back at the first tick; hub94 SMART GRAPHICS' PROFILE HERE AND THE MEASURE FILE'S SPOT (feat/city-cpu; the owner's pick 2026-12-02, "Yes, add it", after their Thor kept a very low render scale in Stormwind with smart mode off: an old city profile of theirs): the "fsg" document adds ps = where the profile here comes from (Smart Graphics' own Location.ProfileFor: held / place / type / default), pn = its name, pd = 1 when it is Default; code 29's value 2 (WC.fsg.cmd("mode", 2), the app's "Use the default here") sets THIS place's override to Default (Profiles.SetOverride) or the place kind's assignment back to Default (Profiles.Assign) - Smart Graphics' own functions, only on the press, never in a fight, never while measuring, never a profile deleted; "fsgm" adds sp = the place itself (Location's overrideKey), pk stays the place kind (its key); hub93 THE ADD-ON COST READOUT (feat/city-cpu, test builds read it; the owner, 2026-12-02, on 20 fps in Stormwind with the game's main thread at 86 %: "Are we able to move our addons off the main core?" (no: the game runs add-on Lua on that thread), then "Sure" to a readout of our add-ons' cost): every 10 s ONE "acost" document from the game's own read-only add-on profiler (C_AddOnProfiler.GetAddOnMetric / GetOverallMetric / GetApplicationMetric, RecentAverageTime), pcall'd and type-checked; no profiler: one "na" document, nothing else; no CVar, binding or macro; hub92 POLESTAR'S OWN HIDE (fix/polestar-own-hide; the user, 2026-12-02: "those same polestar pop ups come back for like half a second when killing a quest objectives. is there a way for us to just disable that setting or something instead of fighting with hiding it?"; the pick: "Use Polestar's own Hide"): the "hide Polestar on the top screen" switch also calls Polestar 0.4's own Polestar.SetHidden(true) (Core/Init.lua:562), out of combat, only when Polestar is not hidden already, recorded in WowCompanionDB.psOwnHide[name-realm]; Off / logout / /wcui reset / the app's Reset hand back only a hide we made; the player showing Polestar while the switch is on is never fought (the record says "no"); the alpha / mouse code stays as the backup (older Polestar, the kept arrow, frames outside its layer); hub91 THE OPEN WORLD / CITY PRESETS (feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just have 2 options. Open world / City. under those options I want some presets"): Book b95's codes 30 / 31 hand the app's Open world and City (target, render floor) pairs to WC.fsg.cmd "ow" / "city", held in memory; the pair for Smart Graphics' place kind (city = City; open world, dungeons, raids, battlegrounds, arenas = Open world) is applied through ITS OWN Smart.SetTarget / SetFloor once per change of the place kind or of the pair, never in a fight (the first tick after it), never while measuring; code 32 = a test build's Measure this spot: smart mode off and RenderScale held by Smart Graphics' own profile hold (Profiles.Create / Hold / SetValue: its Apply writes) at 100 .. 33 %, GetFramerate sampled at each, everything put back exactly, its rows sent once as "fsgm"; "find", "save", "target" and "floor" (hub90's) are gone (/fsg in the game still reaches them); the "fsg" document adds pk, ot / of, ct / cf, m / mn and drops n / sv; no CVar written here; hub90 SMART GRAPHICS' MENU (feat/fsg-menu; the user, 2026-12-02: "we need to build menus for this into our addon. the main one for now is enabling the smart mode, setting a FPS target and render scale minimum"): Forever Smart Graphics' state read and sent as one small "fsg" document (on a change, and with the heartbeat), and the app's Settings > Performance commands (Book b94's fourth-page codes 29-33) handed to ITS OWN functions; a test build's "Save as city profile" copies its place's data into WowCompanionDB.fsgCity; we write no CVar (see the block at the end); hub89 THE int/1554 TEST BUILD MERGE: 1.0.45's hub85 (the party rows part round the swirl) and fix/breath-bar's hub88 (the breath bar never starts at 0) both kept, one tag above every branch's (the highest was hub88); no other code changed; hub88 THE BREATH BAR NEVER STARTS AT 0 (fix/breath-bar; the user, 2026-12-01: "When going under water it flashes at 0 seconds for a bit before starting its normal timer"): a mirror timer's value is the game's progress read only when that read is past 0 or the timer's own clock (the event's value moved on by its scale) has run out too - on MIRROR_TIMER_START's own frame the read is 0 while the timer is full, and that 0 went out and stood for the 5 s resync; a timer sent at 0 is sent again on the next 1 s tick once it reads past 0 (at "hub88 THE FIRST READ" below; hub88, above int/1552's renumbering); hub85 THE PARTY ROWS PART ROUND THE SWIRL (single screen mode; the user, 2026-12-01: "Split around the swirl: rows part left and right, leaving a gap for the swirl"): while the app's single screen mode is on (WC.padMap.single), Party mode's rows under the HUD stand as two columns either side of the screen's middle with a gap of SPLIT_HALF on each side for the swirl hub at the bottom centre - the left column's right edge and the right column's left edge; nothing else changed; hub84 THE int/1549 TAG (test build 1549): hub83's file exactly as fix/polestar-levelup wrote it, one tag above every branch's; no code changed; hub83 THE TARGET LIST NEVER POPS UP (the user, 2026-11-30: "There is another polestar thing that sometimes pops up with a list of my current objectives and then it resides"): Polestar 0.4's target list rows (PolestarTargetRow1..) and its mark (PolestarTargetAnchor) kept at 0 by the 0.25 s look too, not only the 5 s one (at "hub83 THE TARGET LIST" below; hub83, not hub82+1 of a later merge, to stay clear of the hub82 merge renumbering); hub82 THE 1546 TEST BUILD MERGE: feat/sparkles' hub81 (a hidden Polestar's 3D faces hidden too) and feat/breath-bar's hub81 (the breath bar: the game's MirrorTimer frames alpha 0 while the app drives) both took hub81 from hub80; both kept, their notes below as each wrote them - each hides only its own frames, alpha only, out of combat (hub67's rules); nothing else changed; hub81 A HIDDEN POLESTAR'S 3D FACES HIDDEN TOO (the user on test 1545, Polestar 0.4.3.1: "Theres a head floating on my top screen from my polestar tracked quest"): Polestar 0.4's target list (QoL/Buttons.lua newRow: PolestarTargetRow1.., secure buttons on UIParent) draws each name's creature as a PlayerModel child; a 3D model draws past its parent's alpha, so with the row at our 0 the face alone stayed on screen. While the Polestar switch hides it, every model frame under a hidden Polestar frame gets its OWN alpha 0 (the 1 s look's walk; Polestar's own SetAlpha on it - a greyed tile's 0.45 / 1 - put back to 0 by the 0.25 s look), a protected one only out of combat; Off gives each its alpha back (at "hub81 A HIDDEN POLESTAR" below); hub81 THE BREATH BAR (the user on test 1545: "The breath bar when underwater is showing on the top screen. It should show below the cast and swing bar and flash the bottom screen red when below 25%"): the game's mirror timers (BREATH / EXHAUSTION / FEIGNDEATH) read and sent as the "mirror" document, the game's MirrorTimer frames alpha 0 while the app drives (after its restore tap, or single screen mode), out of combat only - at "hub81 THE BREATH BAR" at the end; hub80 THE SPLIT-HUD WORDS KEPT FOR THE RESTORE TAP (issue 629, a 1.0.43 player: "Buffs and statuses dont show on the top screen after login until I open the top screen settings once"): a part's word (hub63: Controller UI / Buffs / XP bar, on / off / ride) went only on the layout editor's row "lay", which the pad has only while the Settings room holds, and hub64 kept it for the session alone - so with the Controller UI Off and Buffs On every login hid the buffs and debuffs with the "hud" bit (the restore tap put the mask back) until Settings was opened; now each word that took is kept per character with the layout (WowCompanionDB.hubLy[key].hs, beside mask / cb) and put back by the app's ONE restore tap ("ui" 34) before the mask; still nothing applied at a login without the app (hub67's rule), /wcui reset forgets it; alpha only as before; hub79 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "the party mode should show a full party on the top screen so its easy to visualize"): PadMap m198's Party mode preview lays the block as a full party - four placeholder rows "Party 1" .. "Party 4" (no unit read, never a real name) under the HUD, the Select tab lit - out of combat only (at "hub79 EDIT HOME'S TOP-SCREEN PREVIEW" below); hub78 THE GAME'S CAST BAR STAYS AS THE PLAYER SET IT (the user, 2026-11-24: "I have changed my mind on using the normal in game cast bar, I want to build our own that appears right above the HUD"): hub76's fight reveal is gone - no WC.hubCastFight, no cb.fight, no `ft` in the document; the game's casting bars follow the player's Hide / Show alone (hub11), in every fight; ActionBar nbar18 draws our own bar above the HUD instead; hub77 THE 1523 TEST BUILD MERGE: fix/lbrb-wheels' hub76 (the friendly bumper's word) and feat/fight-castbar's hub76 (the game's cast bar back for a Top-screen fight) both took hub76 from hub75; both kept, their notes below as each wrote them; nothing else changed; hub76 THE FRIENDLY BUMPER'S WORD (fix/lbrb-wheels, a tester 2026-11-23 with the game's target bumpers swapped): the party frames' glyph label names the bumper PadMap m187's lbmap reads (OV.lbmap.last.fb: "RB" while GamepadSwapTargetModifiers is on), "LB" from an older set; display only; hub76 THE GAME'S CAST BAR BACK FOR A TOP-SCREEN FIGHT (the user's ruling 2026-11-23: "If its on the top we should really just turn back on the cast bar for the top screen dynamically instead of trying to remake ours"): with In fights = Top screen and "Cast bar in fights: Top screen" (PadMap m187 ctcb) ActionBar nbar13 tells Hub when its Wings' fight starts and ends (WC.hubCastFight(on)); while it holds, the game's own casting bars (hub11's CASTBARS) are NOT kept at alpha 0 - a bar that is casting gets its alpha back at once, an idle one from the game's own next ApplyAlpha - and at its end the player's Hide (cb.hidden, the app's Settings > Game UI "Cast bar") goes back on, a cast still running zeroed at once. ALPHA ONLY as hub11 (never Hide / Show / SetParent, no CVar, no binding: SetAlpha is allowed on any frame in a fight - hub11's hooks have zeroed these bars in fights since 1.0.10), nothing saved; cb.hidden stays the player's word in the document (the app never re-taps over it), `ft` = 1 says the fight's reveal; hub75 THE GAME'S LATENCY FOR THE STALL LINES (issues 582 / 560, 11-23, logging only): the hub document carries net = { h, w } (GetNetStats' home / world latency in ms, a read-only game call, pcall-guarded) as a ride-along like the shot log - never part of the change key, so it never adds a send of its own; nothing of the game's is written; hub74 THE 1514 TEST BUILD MERGE: fix/realm-key's hub72 + hub73 and fix/polestar-hidden's hub72 (renumbered: hidden Polestar ignores touches), all kept; hub72b HIDDEN POLESTAR IGNORES TOUCHES (the user, 2026-11-20: "Also make it ignore touches"; Polestar now hidden on the top screen by default, GameUi SW_PS): while the hub31 switch hides Polestar, every hidden top-level Polestar frame and every frame under it takes no mouse input (SetMouseClickEnabled / SetMouseMotionEnabled false, else EnableMouse false), its own input kept in memory only and given back exactly at Off; protected frames only out of combat (the 1 s look, both ways); later windows through OnShow, the 0.25 s and the 1 s looks; nothing of Polestar's saved data; hub73 THE METERS' KEY CAN COME LATE (realm-key review round 3): MT.sync reads the real key's record when the realm arrives after PLAYER_LOGIN and lays only this session's presses on top, never writing a record under a key it was not read under; hub72 ONE CHARACTER KEY (the 11-20 hunter, test build 1513: an empty GetRealmName() all session): the HUD switches' and the meters' charKey() are Safety k6's WC.charKey() (the realm the character already holds settings under when the game gives none), and Copy from character never lists a partial "Name-" / "Name-?" key; hub71 THE TARGET BAR'S AURAS ARE THE GAME'S OWN CONTAINERS (#558 / #476, the user's rulings 2026-11-19: "TOP SCREEN uses the aura container, in AND out of fights"): uf26, WC.abox (Trail prd20); the hub document carries abox (which pieces have a container and what a setup step said); hub70 A PRESS'S WORD AT ONCE (the user, 2026-11-19, test 1497 streamed: "so why is it still clicking all over after that then?"; the posted presses were in the ring, but the ring rode along on the hub document, so their word waited for its next send, up to the 15 s heartbeat, and the app judged them unseen first): when the ring's count moves, a small document of its own, {type = "padrx", rx = rxDoc()}, at most every 0.2 s (hub.rxTick); the hub document still carries rx, its change key still leaves it out; hub69 WHERE THE TAPS LANDED (the user, 2026-11-18, test 1492 streamed: "it looked like it was doing a lot of clicks again and also the UI didnt hide"): the document carries `rx` (TapPad pad23's ring of the last pad presses, "row:col", and their count), riding along like the shot log (never a send of its own, never part of the change key), so the app can write into its own tap log where its taps really landed on the PC; nothing else changed; hub68 THE 1489 TEST BUILD MERGE: fix/bugs-b's hub66 (#476, WC.gameBuffsHidden for Trail tt5) and feat/hud-memory's hub67 (one-tap HUD memory, PR #532 reworked), both kept; hub67 ONE-TAP MEMORY (external PR #532, mummigast, reworked; the user, 2026-11-18: "so we cant do this on a session basis, that way if it launches on desktop not through the thor my DS forever shit doesnt take over?" -> "Yes, build it"): every "uisw" switch tap, the layout mask and the cast bar kept per character (WowCompanionDB.hubSw / hubLy) but put back ONLY on the app's one RESTORE tap ("ui" column 34, the old HUD_SHOW), never by itself at login: WoW started on the PC without the app shows the normal UI (the block before hub21); /wcui reset; hub66 (#476, a player on 1.0.33: "im also seeing a tooltip for buffs appear in the top right corner when a buff is activated, and can make it reappear when hovering over it with mouse"; the user approved the fix 2026-11-18 for test build 1489): WC.gameBuffsHidden() = the riders' buff group is hidden now (riders.off.b, alpha only), read by Trail's tips tt5 to hold the tooltips of the invisible buffs; nothing else changed; hub65 THE 11-17 MERGE (the 1.0.34 code 1485 test build): the base's hub60 (feat/layout-all's hub59 "the edit mode should include any UI element that is currently turned on, including the wow UI and polestar." merged into the 11-17 base) and feat/split-hud's hub64 (the user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"; it already carried layout-all's hub59) both kept; nothing else changed; hub64 THE WORDS FOR THIS SESSION, NEVER A LATE WORD IN THE EDITOR (the user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"; the review): a part's word is kept for this session only (HS.words, never WowCompanionDB), so a login or a /reload without the app shows every part, as the old element did (Off = hidden while the companion is on this screen); a cell 24-32 inside LAY.HS_GRACE_S (2 s) of an open is dropped and not counted (hsDrop): a part's word sent on a stale "closed" document never reads as Copy from / Reset / Smaller, and the editor's own tap comes again; hub63 THE BUFFS, THE CONTROLLER UI AND THE XP BAR APART (the user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"): the "hud" element's riders split in two groups (buffs + debuffs + durability; the XP bar's two containers), each part with its own word (HS, hs1: "on" / "off" / ride = follow the layout bit) on the layout editor's row "lay" while that editor is closed (columns 24-32), kept in WowCompanionDB.hudsplit; alpha only, as before; the hub document's hs; hub62 THE METERS' PRESS NEVER A LATE SELECT (the user, 2026-11-17: "DPS meters and also the cooldown manager ... we need to make sure that its consistent with the other picture options"; the review: a select sent on a stale "open" just after our own close read as a meter press): a cell of "lay" inside MT_GRACE_S (3 s) of ANY close of the editor is dropped (counted: mtDrop), never a meter press; the app's tap for a choice comes again after 1.5 s (GameUi.mtStep), so a real press only waits; hub61 THE DAMAGE METER AND THE COOLDOWN MANAGER (the user, 2026-11-17: "DPS meters and also the cooldown manager ... we need to make sure that its consistent with the other picture options"): WC.meters (the block before the layout editor) hides the game's DamageMeter and its four CooldownViewer frames by alpha 0 + EnableMouse(false) only (never Hide / Show: Edit Mode systems, a secure viewer half), per character in WowCompanionDB.meters[name-realm]; the player's press comes on the layout editor's row "lay" while that editor is closed (columns 0-4, 8-23; the pad has no free row); Dynamic = a fight + 15 s; the game's own options (damageMeterEnabled / cooldownViewerEnabled, the Is*Available calls) are only READ; the hub document's mt; hub60 THE BEAUTIFY BASE MERGE (the user, 2026-11-17: "build when it's all ready, also you can start the beautifications"): the 11-17 test build's hub59 (push to talk / Polestar menu buttons, the classification dragons uf25) and feat/layout-all's hub59 (the game's own UI in the layout editor) + hub58 (every piece that is on, Polestar in two) all kept; UF.V stays uf25; 11-17 test build hub59 THE 11-17 TEST BUILD MERGE: feat/ptt-tabs' hub58 (push to talk / Polestar menu buttons) and feat/elite-dragons' hub58 (the classification dragons, uf25) both kept; 11-17 hub58 PUSH TO TALK AND POLESTAR MENU BUTTONS (the user's picks, 2026-11-17: two new bindable DS commands, "Push to talk (hold)" and "Polestar menu"): WowCompanionPadTalk / WowCompanionPadPolestarMenu, plain buttons as hub5's, one barcmd talk / psmenu each (Spells' PadMap m170 commands DSPTT / DSPSMENU click them); talk holds the chat guest in the same click (hub7), so the game hears none of the hold's presses; the app records while the button stays down; hub58 THE CLASSIFICATION DRAGONS (the user, 2026-11-17: "the Skull above mobs is confusing, I think we need to scrap that, we do however need to add the dragon Icon for an Elite and a silver one for rare spawns"): WC.uf uf25 - the target bar no longer carries Trail's AVOID skull (f.av gone; Trail ag14 scrapped it), the dragon behind the level box is the game's own plate dragon for every classification it marks: elite / worldboss gold, rare and rareelite silver (a rare was the Rare-Star); layout-all hub59 THE GAME'S OWN UI IN THE LAYOUT EDITOR (the user, 2026-11-17: "the edit mode should include any UI element that is currently turned on, including the wow UI and polestar."; their stage-2 picks: "Our own offsets", "Every one that's on", "Move them out of combat", "Move and resize"; plus the damage meter and the Cooldown Manager): WC.gameLay (the block before the editor): the game's frames (unit frames, bars, the rest; DamageMeter and the four CooldownViewers included) as pieces "g.<name>", listed while shown and not at alpha 0, select columns 8-23 given out in order; moved by a per-character offset and size in WowCompanionDB.lay, through the frames' own SetPointBase / ClearAllPointsBase / SetScaleBase (never the plain SetPoint of an Edit Mode system); nothing written into the game; the game's re-placing followed (its layout update, its Edit Mode closing: post-hooks, deferred); a protected frame in a fight queued to the fight's end (`queued`); Reset game UI (row cell 29; Copy from character now 24-28); layout-all hub58 EVERY PIECE THAT IS ON, POLESTAR IN TWO (the user, 2026-11-17: "the edit mode should include any UI element that is currently turned on, including the wow UI and polestar. the polestar ui should be broken into 2, one for the arrow and one for the actual guide."): the layout editor (hub55) lists a piece only while it is turned on (its owner's want, else shown: LAY.listed; the document's on, vis = shown now), sends a new document the moment that set changes, never selects or boxes an unlisted one; Polestar's arrow (PolestarNavArrow, Nav/Arrow.lua:78) and guide window (PolestarGuideFrame, UI/GuideFrame.lua:2048) are two pieces, psarrow / psguide (select columns 6 / 7), listed while Polestar is loaded, the frame shown and our hide switch off, moved only, by an offset (per character, only the editor's Save) from Polestar's own place (its nav.arrowPos / ui.pos, read only: nothing of PolestarDB written, none of its setters called), re-applied after its own placing calls (post-hooks) and at its frames' OnShow; a place Polestar saves itself (its drag, grip, scale, Reset position) drops our offset for that piece; the party block listed while its switch is on, solo too, the chat strip always (no off switch; LAY.WANT); the WoW UI (the game's Edit Mode systems) is the research write-up, not built; hub57 POLESTAR STEP BUTTONS (the user, 2026-11-16: "The polestar previous or next options should be able to be bound to keys in the controller bindings menus"): WowCompanionPadPolestarNext / Prev, plain buttons as hub5's, one barcmd psnext / psprev each (Spells' PadMap m169 commands DSPSNEXT / DSPSPREV click them); the app steps Polestar; hub56 THE 11-16 TEST BUILD MERGE: issue #358's hub55 (the font family) and feat/big-layout's hub55 (the layout editor) both kept; their uf23s are uf24 (UF.V); hub55 THE TOP-SCREEN LAYOUT EDITOR, STAGE 1 (the user, 2026-11-16: "we need to make a way to basically edit the UI locations on the top screen from our UI menu"; the design's picks, all the recommended ones: our own pieces first, the game's Edit Mode systems later after the probes and the user's yes; taps that set an exact spot; linked pieces follow their parent until moved; one saved layout per character plus "Copy from character"; a "Layout" group first on the app's Top screen tab): the block at the end of this file (WC.layEditor): the pieces each owner exports (Trail's HUD and compass, this file's target bar and party block, ActionBar's Nintendo bar, Chat's top strip), the draft (only Save writes WowCompanionDB.lay), the lazy pad row "lay" (the GUEST of the Calendar room's row, TapPad pad21: leased while the Settings room holds the controller), TapPad pad22's catcher for the spots, the "lay" document, our own Edit Mode look on the top screen (the grid, every piece highlighted, the selected one in the selected look), the fight's rules; the hub document's prd.lay says the layout owns the HUD's height and scale (Trail prd18); uf23 places the target bar and the party block by the layout; hub55 ISSUE #358 (a player: "Character names: Cyrillic characters are displayed as empty squares instead of actual letters"; the user's pick, 2026-11-16: the font family, "CreateFontFamily with the game's per-alphabet members, like the game's own frames"): WC.uf uf23 - the names on the top screen (party rows, target bar, target of target, the cast bar's spell) and every other string of ours drawn in the game's font family (Trail.lua cp41 WC.font) instead of SetFont(Fonts\\FRIZQT__.TTF), a file with no Cyrillic letters. hub54 ISSUE #267 (a player, reopening #197: "I still can't see the target protrait ... Turning it on does hide your target health bar but does not bring og one back"; the user, 2026-11-13: "yes on the triage things"): a frame shown again got its alpha back only through the game's Edit Mode opacity (UpdateSystemSettingOpacity), and for the Target, Player and Pet frames that call does NOTHING (their Edit Mode systems carry no Opacity setting: EditModeUnitFrameSystemMixin:UpdateSystemSettingOpacity sets the alpha only when ShouldShowSetting(Opacity), and the presets give Opacity to the party / raid frames alone), so a frame once hidden by alpha stayed at 0 for the rest of the session - the game's target frame (portrait included) never came back after our target bar had hidden it, a restart included (the first switch tap of a login hides it while our bar's default is on). Now hub.hmShow: the game's opacity call first, then alpha 1 whenever the frame is still invisible after it (hmApply); alpha only, as before; hub53 THE PARTY TARGET HIGHLIGHT (the user, 2026-11-13: "there is a bug when targeting a party member, there is a highlight where the old raid frames used to be at"): the raid-style party buttons' ignoreParentAlpha regions (selectionHighlight, the ready check icon), the party member's NotPresentIcon and the gamepad group-targeting box at alpha 0 with the hidden party group (hub.phlApply); hub52 THE TARGET PLATE FEEDBACK (uf22, the NPF switch); hub51 THE 1.0.30 TEST BUILD MERGE (code 1454): fix/target-rim-smooth (its own hub49 smooth rim, uf20, and hub50 square-notched corner, uf21: TB.RIM, hudFrame / hudBox, rimPx; the NEAREST helper gone) next to the integrated hub50, both kept; hub50 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/multi-radial-v2's hub47c next to hub49, both kept; hub47c: SEVERAL SPELL RADIALS (feat/multi-radial-v2), buttons WowCompanionPadSpellRadial2..6 (barcmd "sradial" with r = 2..6); hub46: ONE GLYPH RULE (issue #195 review, the user's m119 ruling "the inspect glyph is Y not X"): the party glyphs and the Select tab's B take ActionBar.lua's WC.padGlyphAtlas (each button its own letter, Rev_* Nintendo / Ltr_* plain: Back = Rev_B as the app's rev_b), no swapped letters of Hub's own; hub45: THE NINTENDO BAR'S SWITCH (issue #195 "Adaptative layout for action bars port to main screen", the user 2026-11-12: a "Nintendo" choice next to On / Off / Dynamic for the top screen's action bar, DS Forever's Nintendo-layout bar replacing the stock one): "uisw" NBAR_OFF 34 / NBAR_ON 35 -> WC.nbarSet (ActionBar.lua nbar1: the stock bar at alpha 0, ours shown); the doc's sw.nbar / set.nbar; and the target bar's aura sweeps by the duration object (uf17, "Yes, fix them too"). hub44: A HUNTER'S MARK PULL KEEPS AUTO SHOT (the user's pick, 2026-11-12: "Mark pull keeps Auto Shot"; the attack start PLAYER_ENTER_COMBAT reports within MARK_S of a Mark SENT / SUCCEEDED is the Mark pull's, so it writes no 0; the macro order too, the review fix: an attack start, then a Mark SENT within PULL_UNDO_S 0.3 s out of the lockdown, writes 1 back - it undoes that same press's 0; Mark still never turns it ON by itself, the hub30 rule "make sure hunters mark does not trigger it to swap back on"). hub43: COMBAT AUTO SHOT KEEPS AUTO SHOT THROUGH AN ABILITY'S OWN /startattack (the user, 2026-11-12, a level 15 Hunter: "sometimes when using arcane shot my auto fire just stops and my dude stands there"): the attack start PLAYER_ENTER_COMBAT reports is often PadMap's attack-on-cast /startattack, so the "In combat" choice's 0 no longer follows an ability's SEND (or its FAILED, a cast that never sent) within 1 s or our atkgo within 1.5 s; otherwise the plain pull's 0 is written at once, as hub30 did (a wait lost the 0 to the lockdown of an in-range first swing), and an ability's SEND after it writes 1; PLAYER_REGEN_DISABLED writes 1 again after an ability's SEND within 2 s while it reads 0; the doc's shotlog (the last 24 moments, plain values, riding along); hub42: THE TOP PARTY BLOCK MOVES WITH PARTY MODE (the user, 2026-11-12: "party members are listed in ONE column ... on the LEFT side"; in Party mode they "fade out of the left column and fade back in UNDER the player's HUD bar"; "the player should not have their HP bar on the right side with party mode any more"; the Select tab: their pick B): out of Party mode party1..4 one a row, top to bottom, in the top-left column (PF.X / PF.Y as before), no Select tab; Party mode on: the block fades out (FADE_S 0.2), moves while unseen and fades in under the HUD bar (Trail prd15 WC.prd.partyGeo: party1's bar under the HP bar's left), two a row - [party1][party2] / [party3][party4] - and the reverse when it goes off (alpha only, our own plain frames: allowed in a fight; no secure frame moves); the game's side tab, lit, at the grid's LEFT edge, the rows' full height (none on the screen's edge any more); the grid tells Trail the room it takes (WC.prd.partyRoom: the HUD's aura row under it); still no self row, every bar one column's (W_BAR), raids nothing. The user's answers the same day: three members = [party1] alone on the first row (one column's bar), then [party2][party3]; solo in Party mode the tab stands beside the [me][pet] row (the HUD bars' height), grouped beside the party rows as before; the HUD always shown in Party mode, its buff / debuff row above its bars (Trail prd15); THE ON-SCREEN GUARD (the user: "KEEP IT ON SCREEN"): the rows' room (RING_PAD under the last) told to Trail from the moment Party mode is wanted, the grid placed at Trail's lifted HUD, and a changed place under the HUD (the lift, the scale, the combo pips) re-placed only at the fade's bottom (PF.regeo); hub41: THE TOP BLOCK'S REVIEW FIXES (the user, 2026-11-12, the top screen's party renders): the Select tab follows a K change too (PF.tabScale: its place, width, cap slices and glyphs again at today's K; before, it stayed at the scale it was made with while the rows moved), and the rows' pitch 55 -> 64 so Party mode's gold ring on a row ends above the next row's name (it cut through the name); hub40: THE TOP PARTY BARS ONE COLUMN WIDE (the user, 2026-11-12: "I had someone join my group on an old build and their health bar was a mile long"): a full row's bar spanned both columns (W_FULL 510 px, hub35 / 1428 on), so one member alone, or the first rows of a party of 3 / 4, had a bar wider than the target bar; now every party bar is one column's (W_BAR 194), a full row left-aligned, and PF.place re-sizes a row when K changes (PLAYER_ENTERING_WORLD); hub39: int/1429 (hub38 + combat-nav). hub38: THE PLAYER / PET ROW AND THE SELECT TAB IN THE GAME'S ART (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player" and "The side panel around the select button looks like an AI border. It needs to use wow assets and sit outside of the player brand look more like its attached to the side of the screen"): the top block follows PadMap m134's rows (you + the pet share the first row, the party members under it: 1-2 full rows, 3: a full row then a shared one, 4: 2x2), so the party block no longer depends on the pet; the top Select tab is the game's own side tab (atlas common-sidetab-c60-2x, sliced top / middle / bottom so its bevels keep their shape; lit = common-sidetab-selected-c60-2x over it), flush on the screen's left edge (x 0); no drawn fill or edge any more; hub37: hub35 (the party grid) and hub36 (Polestar's hide sticks) merged, both kept. hub35: THE TOP PARTY BLOCK (the user, 2026-11-11: "the other 4 party members are in a square shape in the top left", then the adaptive rows "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate"): ONLY the party members, in the bottom's own arrangement (PadMap m131's entries you / pet / party1..4: the same rows and left / right sides, the rows with no party member dropped) as a compact block in the top left - a full row's bar spans both columns, a shared row's halves one each; no self row any more (picking you / your pet boxes the HUD's bars / pet strip: Trail.lua prd14); the Select tab beside the block (its rows; one row's height while solo with Party mode on); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked hub36 (hub35 is fix/party-grid's tag: merge both, keep the higher): POLESTAR'S HIDE STICKS (the user, 2026-11-11, the switch on: "The polestar window randomly reappears a lot"): Polestar fades its windows back by itself (every fight's start and end, a setting change, each window's own fade-in, windows made later), with no Show; now a secure post-hook on each frame's SetAlpha puts the 0 back in the same frame and keeps the alpha Polestar asked for, its known names looked up every 0.25 s while hidden, Off gives back every frame touched (re-parented too); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked; hub49: THE 1.0.30 TEST BUILD MERGE (code 1453, feat/ui1113-plates + feat/ui1113-smartres; the user quotes are in each note below): hub48 (the target plate pass, uf19) and hub47b (Smart Res's switch) side by side; hub47b: SMART RES'S SWITCH (the user, 2026-11-13: "There should be an enable smart res toggle setting for party mode to enable pressing dead team members on touch if they are dead and I am playing a class with a res. Similarly a revive pet would be neat."): "uisw" SRES_OFF 36 / SRES_ON 37 -> WC.smartRes (PadMap m150 WC.smartResSet arms the party row's pick cells out of combat); the doc's sw.sres / set.sres; the app keeps it per character, off by default. hub46: ONE GLYPH RULE (issue #195 review, the user's m119 ruling "the inspect glyph is Y not X"): the party glyphs and the Select tab's B take ActionBar.lua's WC.padGlyphAtlas (each button its own letter, Rev_* Nintendo / Ltr_* plain: Back = Rev_B as the app's rev_b), no swapped letters of Hub's own; hub45: THE NINTENDO BAR'S SWITCH (issue #195 "Adaptative layout for action bars port to main screen", the user 2026-11-12: a "Nintendo" choice next to On / Off / Dynamic for the top screen's action bar, DS Forever's Nintendo-layout bar replacing the stock one): "uisw" NBAR_OFF 34 / NBAR_ON 35 -> WC.nbarSet (ActionBar.lua nbar1: the stock bar at alpha 0, ours shown); the doc's sw.nbar / set.nbar; and the target bar's aura sweeps by the duration object (uf17, "Yes, fix them too"). hub44: A HUNTER'S MARK PULL KEEPS AUTO SHOT (the user's pick, 2026-11-12: "Mark pull keeps Auto Shot"; the attack start PLAYER_ENTER_COMBAT reports within MARK_S of a Mark SENT / SUCCEEDED is the Mark pull's, so it writes no 0; the macro order too, the review fix: an attack start, then a Mark SENT within PULL_UNDO_S 0.3 s out of the lockdown, writes 1 back - it undoes that same press's 0; Mark still never turns it ON by itself, the hub30 rule "make sure hunters mark does not trigger it to swap back on"). hub43: COMBAT AUTO SHOT KEEPS AUTO SHOT THROUGH AN ABILITY'S OWN /startattack (the user, 2026-11-12, a level 15 Hunter: "sometimes when using arcane shot my auto fire just stops and my dude stands there"): the attack start PLAYER_ENTER_COMBAT reports is often PadMap's attack-on-cast /startattack, so the "In combat" choice's 0 no longer follows an ability's SEND (or its FAILED, a cast that never sent) within 1 s or our atkgo within 1.5 s; otherwise the plain pull's 0 is written at once, as hub30 did (a wait lost the 0 to the lockdown of an in-range first swing), and an ability's SEND after it writes 1; PLAYER_REGEN_DISABLED writes 1 again after an ability's SEND within 2 s while it reads 0; the doc's shotlog (the last 24 moments, plain values, riding along); hub42: THE TOP PARTY BLOCK MOVES WITH PARTY MODE (the user, 2026-11-12: "party members are listed in ONE column ... on the LEFT side"; in Party mode they "fade out of the left column and fade back in UNDER the player's HUD bar"; "the player should not have their HP bar on the right side with party mode any more"; the Select tab: their pick B): out of Party mode party1..4 one a row, top to bottom, in the top-left column (PF.X / PF.Y as before), no Select tab; Party mode on: the block fades out (FADE_S 0.2), moves while unseen and fades in under the HUD bar (Trail prd15 WC.prd.partyGeo: party1's bar under the HP bar's left), two a row - [party1][party2] / [party3][party4] - and the reverse when it goes off (alpha only, our own plain frames: allowed in a fight; no secure frame moves); the game's side tab, lit, at the grid's LEFT edge, the rows' full height (none on the screen's edge any more); the grid tells Trail the room it takes (WC.prd.partyRoom: the HUD's aura row under it); still no self row, every bar one column's (W_BAR), raids nothing. The user's answers the same day: three members = [party1] alone on the first row (one column's bar), then [party2][party3]; solo in Party mode the tab stands beside the [me][pet] row (the HUD bars' height), grouped beside the party rows as before; the HUD always shown in Party mode, its buff / debuff row above its bars (Trail prd15); THE ON-SCREEN GUARD (the user: "KEEP IT ON SCREEN"): the rows' room (RING_PAD under the last) told to Trail from the moment Party mode is wanted, the grid placed at Trail's lifted HUD, and a changed place under the HUD (the lift, the scale, the combo pips) re-placed only at the fade's bottom (PF.regeo); hub41: THE TOP BLOCK'S REVIEW FIXES (the user, 2026-11-12, the top screen's party renders): the Select tab follows a K change too (PF.tabScale: its place, width, cap slices and glyphs again at today's K; before, it stayed at the scale it was made with while the rows moved), and the rows' pitch 55 -> 64 so Party mode's gold ring on a row ends above the next row's name (it cut through the name); hub40: THE TOP PARTY BARS ONE COLUMN WIDE (the user, 2026-11-12: "I had someone join my group on an old build and their health bar was a mile long"): a full row's bar spanned both columns (W_FULL 510 px, hub35 / 1428 on), so one member alone, or the first rows of a party of 3 / 4, had a bar wider than the target bar; now every party bar is one column's (W_BAR 194), a full row left-aligned, and PF.place re-sizes a row when K changes (PLAYER_ENTERING_WORLD); hub39: int/1429 (hub38 + combat-nav). hub38: THE PLAYER / PET ROW AND THE SELECT TAB IN THE GAME'S ART (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player" and "The side panel around the select button looks like an AI border. It needs to use wow assets and sit outside of the player brand look more like its attached to the side of the screen"): the top block follows PadMap m134's rows (you + the pet share the first row, the party members under it: 1-2 full rows, 3: a full row then a shared one, 4: 2x2), so the party block no longer depends on the pet; the top Select tab is the game's own side tab (atlas common-sidetab-c60-2x, sliced top / middle / bottom so its bevels keep their shape; lit = common-sidetab-selected-c60-2x over it), flush on the screen's left edge (x 0); no drawn fill or edge any more; hub37: hub35 (the party grid) and hub36 (Polestar's hide sticks) merged, both kept. hub35: THE TOP PARTY BLOCK (the user, 2026-11-11: "the other 4 party members are in a square shape in the top left", then the adaptive rows "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate"): ONLY the party members, in the bottom's own arrangement (PadMap m131's entries you / pet / party1..4: the same rows and left / right sides, the rows with no party member dropped) as a compact block in the top left - a full row's bar spans both columns, a shared row's halves one each; no self row any more (picking you / your pet boxes the HUD's bars / pet strip: Trail.lua prd14); the Select tab beside the block (its rows; one row's height while solo with Party mode on); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked hub36 (hub35 is fix/party-grid's tag: merge both, keep the higher): POLESTAR'S HIDE STICKS (the user, 2026-11-11, the switch on: "The polestar window randomly reappears a lot"): Polestar fades its windows back by itself (every fight's start and end, a setting change, each window's own fade-in, windows made later), with no Show; now a secure post-hook on each frame's SetAlpha puts the 0 back in the same frame and keeps the alpha Polestar asked for, its known names looked up every 0.25 s while hidden, Off gives back every frame touched (re-parented too); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked; hub48: THE BAR'S OWN SPOT ON WHOLE PIXELS (review of hub47; the user, 2026-11-13: "The target bar in general seems kind of blurry"): WC.uf uf19 - the target bar's top-left snapped to physical pixels on any screen height (it inherited the compass's fraction); hub47: THE TARGET PLATE PASS (the user, 2026-11-13: "I want an animation that transitions an enemy targets name plates to the top of the screen when targeting them and putting a sort of animated red pointer over the in place of it (the skull and !should be moving to the top as well)", "I dont like the current Y button visual on the target plates", "The target bar in general seems kind of blurry"): WC.uf uf18 - the head flies scaled from the plate, the bobbing red arrow, the bare Y glyph + spyglass, the pixel-snapped crisp bar; hub46: ONE GLYPH RULE (issue #195 review, the user's m119 ruling "the inspect glyph is Y not X"): the party glyphs and the Select tab's B take ActionBar.lua's WC.padGlyphAtlas (each button its own letter, Rev_* Nintendo / Ltr_* plain: Back = Rev_B as the app's rev_b), no swapped letters of Hub's own; hub45: THE NINTENDO BAR'S SWITCH (issue #195 "Adaptative layout for action bars port to main screen", the user 2026-11-12: a "Nintendo" choice next to On / Off / Dynamic for the top screen's action bar, DS Forever's Nintendo-layout bar replacing the stock one): "uisw" NBAR_OFF 34 / NBAR_ON 35 -> WC.nbarSet (ActionBar.lua nbar1: the stock bar at alpha 0, ours shown); the doc's sw.nbar / set.nbar; and the target bar's aura sweeps by the duration object (uf17, "Yes, fix them too"). hub44: A HUNTER'S MARK PULL KEEPS AUTO SHOT (the user's pick, 2026-11-12: "Mark pull keeps Auto Shot"; the attack start PLAYER_ENTER_COMBAT reports within MARK_S of a Mark SENT / SUCCEEDED is the Mark pull's, so it writes no 0; the macro order too, the review fix: an attack start, then a Mark SENT within PULL_UNDO_S 0.3 s out of the lockdown, writes 1 back - it undoes that same press's 0; Mark still never turns it ON by itself, the hub30 rule "make sure hunters mark does not trigger it to swap back on"). hub43: COMBAT AUTO SHOT KEEPS AUTO SHOT THROUGH AN ABILITY'S OWN /startattack (the user, 2026-11-12, a level 15 Hunter: "sometimes when using arcane shot my auto fire just stops and my dude stands there"): the attack start PLAYER_ENTER_COMBAT reports is often PadMap's attack-on-cast /startattack, so the "In combat" choice's 0 no longer follows an ability's SEND (or its FAILED, a cast that never sent) within 1 s or our atkgo within 1.5 s; otherwise the plain pull's 0 is written at once, as hub30 did (a wait lost the 0 to the lockdown of an in-range first swing), and an ability's SEND after it writes 1; PLAYER_REGEN_DISABLED writes 1 again after an ability's SEND within 2 s while it reads 0; the doc's shotlog (the last 24 moments, plain values, riding along); hub42: THE TOP PARTY BLOCK MOVES WITH PARTY MODE (the user, 2026-11-12: "party members are listed in ONE column ... on the LEFT side"; in Party mode they "fade out of the left column and fade back in UNDER the player's HUD bar"; "the player should not have their HP bar on the right side with party mode any more"; the Select tab: their pick B): out of Party mode party1..4 one a row, top to bottom, in the top-left column (PF.X / PF.Y as before), no Select tab; Party mode on: the block fades out (FADE_S 0.2), moves while unseen and fades in under the HUD bar (Trail prd15 WC.prd.partyGeo: party1's bar under the HP bar's left), two a row - [party1][party2] / [party3][party4] - and the reverse when it goes off (alpha only, our own plain frames: allowed in a fight; no secure frame moves); the game's side tab, lit, at the grid's LEFT edge, the rows' full height (none on the screen's edge any more); the grid tells Trail the room it takes (WC.prd.partyRoom: the HUD's aura row under it); still no self row, every bar one column's (W_BAR), raids nothing. The user's answers the same day: three members = [party1] alone on the first row (one column's bar), then [party2][party3]; solo in Party mode the tab stands beside the [me][pet] row (the HUD bars' height), grouped beside the party rows as before; the HUD always shown in Party mode, its buff / debuff row above its bars (Trail prd15); THE ON-SCREEN GUARD (the user: "KEEP IT ON SCREEN"): the rows' room (RING_PAD under the last) told to Trail from the moment Party mode is wanted, the grid placed at Trail's lifted HUD, and a changed place under the HUD (the lift, the scale, the combo pips) re-placed only at the fade's bottom (PF.regeo); hub41: THE TOP BLOCK'S REVIEW FIXES (the user, 2026-11-12, the top screen's party renders): the Select tab follows a K change too (PF.tabScale: its place, width, cap slices and glyphs again at today's K; before, it stayed at the scale it was made with while the rows moved), and the rows' pitch 55 -> 64 so Party mode's gold ring on a row ends above the next row's name (it cut through the name); hub40: THE TOP PARTY BARS ONE COLUMN WIDE (the user, 2026-11-12: "I had someone join my group on an old build and their health bar was a mile long"): a full row's bar spanned both columns (W_FULL 510 px, hub35 / 1428 on), so one member alone, or the first rows of a party of 3 / 4, had a bar wider than the target bar; now every party bar is one column's (W_BAR 194), a full row left-aligned, and PF.place re-sizes a row when K changes (PLAYER_ENTERING_WORLD); hub39: int/1429 (hub38 + combat-nav). hub38: THE PLAYER / PET ROW AND THE SELECT TAB IN THE GAME'S ART (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player" and "The side panel around the select button looks like an AI border. It needs to use wow assets and sit outside of the player brand look more like its attached to the side of the screen"): the top block follows PadMap m134's rows (you + the pet share the first row, the party members under it: 1-2 full rows, 3: a full row then a shared one, 4: 2x2), so the party block no longer depends on the pet; the top Select tab is the game's own side tab (atlas common-sidetab-c60-2x, sliced top / middle / bottom so its bevels keep their shape; lit = common-sidetab-selected-c60-2x over it), flush on the screen's left edge (x 0); no drawn fill or edge any more; hub37: hub35 (the party grid) and hub36 (Polestar's hide sticks) merged, both kept. hub35: THE TOP PARTY BLOCK (the user, 2026-11-11: "the other 4 party members are in a square shape in the top left", then the adaptive rows "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate"): ONLY the party members, in the bottom's own arrangement (PadMap m131's entries you / pet / party1..4: the same rows and left / right sides, the rows with no party member dropped) as a compact block in the top left - a full row's bar spans both columns, a shared row's halves one each; no self row any more (picking you / your pet boxes the HUD's bars / pet strip: Trail.lua prd14); the Select tab beside the block (its rows; one row's height while solo with Party mode on); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked hub36 (hub35 is fix/party-grid's tag: merge both, keep the higher): POLESTAR'S HIDE STICKS (the user, 2026-11-11, the switch on: "The polestar window randomly reappears a lot"): Polestar fades its windows back by itself (every fight's start and end, a setting change, each window's own fade-in, windows made later), with no Show; now a secure post-hook on each frame's SetAlpha puts the 0 back in the same frame and keeps the alpha Polestar asked for, its known names looked up every 0.25 s while hidden, Off gives back every frame touched (re-parented too); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked; rim hub50 / THE RIM'S OLD CORNER, SMOOTH (the user, 2026-11-13: "Square-notched, smooth"): WC.uf uf21 - our rim art's corners cut at 45 degrees like the game's HUD art, anti-aliased; hub49: THE SMOOTH RIM: WC.uf uf20 - our own hi-res rim art, LINEAR, no NEAREST; hub48: THE BAR'S OWN SPOT ON WHOLE PIXELS (review of hub47; the user, 2026-11-13: "The target bar in general seems kind of blurry"): WC.uf uf19 - the target bar's top-left snapped to physical pixels on any screen height (it inherited the compass's fraction); hub47: THE TARGET PLATE PASS (the user, 2026-11-13: "I want an animation that transitions an enemy targets name plates to the top of the screen when targeting them and putting a sort of animated red pointer over the in place of it (the skull and !should be moving to the top as well)", "I dont like the current Y button visual on the target plates", "The target bar in general seems kind of blurry"): WC.uf uf18 - the head flies scaled from the plate, the bobbing red arrow, the bare Y glyph + spyglass, the pixel-snapped crisp bar; hub46: ONE GLYPH RULE (issue #195 review, the user's m119 ruling "the inspect glyph is Y not X"): the party glyphs and the Select tab's B take ActionBar.lua's WC.padGlyphAtlas (each button its own letter, Rev_* Nintendo / Ltr_* plain: Back = Rev_B as the app's rev_b), no swapped letters of Hub's own; hub45: THE NINTENDO BAR'S SWITCH (issue #195 "Adaptative layout for action bars port to main screen", the user 2026-11-12: a "Nintendo" choice next to On / Off / Dynamic for the top screen's action bar, DS Forever's Nintendo-layout bar replacing the stock one): "uisw" NBAR_OFF 34 / NBAR_ON 35 -> WC.nbarSet (ActionBar.lua nbar1: the stock bar at alpha 0, ours shown); the doc's sw.nbar / set.nbar; and the target bar's aura sweeps by the duration object (uf17, "Yes, fix them too"). hub44: A HUNTER'S MARK PULL KEEPS AUTO SHOT (the user's pick, 2026-11-12: "Mark pull keeps Auto Shot"; the attack start PLAYER_ENTER_COMBAT reports within MARK_S of a Mark SENT / SUCCEEDED is the Mark pull's, so it writes no 0; the macro order too, the review fix: an attack start, then a Mark SENT within PULL_UNDO_S 0.3 s out of the lockdown, writes 1 back - it undoes that same press's 0; Mark still never turns it ON by itself, the hub30 rule "make sure hunters mark does not trigger it to swap back on"). hub43: COMBAT AUTO SHOT KEEPS AUTO SHOT THROUGH AN ABILITY'S OWN /startattack (the user, 2026-11-12, a level 15 Hunter: "sometimes when using arcane shot my auto fire just stops and my dude stands there"): the attack start PLAYER_ENTER_COMBAT reports is often PadMap's attack-on-cast /startattack, so the "In combat" choice's 0 no longer follows an ability's SEND (or its FAILED, a cast that never sent) within 1 s or our atkgo within 1.5 s; otherwise the plain pull's 0 is written at once, as hub30 did (a wait lost the 0 to the lockdown of an in-range first swing), and an ability's SEND after it writes 1; PLAYER_REGEN_DISABLED writes 1 again after an ability's SEND within 2 s while it reads 0; the doc's shotlog (the last 24 moments, plain values, riding along); hub42: THE TOP PARTY BLOCK MOVES WITH PARTY MODE (the user, 2026-11-12: "party members are listed in ONE column ... on the LEFT side"; in Party mode they "fade out of the left column and fade back in UNDER the player's HUD bar"; "the player should not have their HP bar on the right side with party mode any more"; the Select tab: their pick B): out of Party mode party1..4 one a row, top to bottom, in the top-left column (PF.X / PF.Y as before), no Select tab; Party mode on: the block fades out (FADE_S 0.2), moves while unseen and fades in under the HUD bar (Trail prd15 WC.prd.partyGeo: party1's bar under the HP bar's left), two a row - [party1][party2] / [party3][party4] - and the reverse when it goes off (alpha only, our own plain frames: allowed in a fight; no secure frame moves); the game's side tab, lit, at the grid's LEFT edge, the rows' full height (none on the screen's edge any more); the grid tells Trail the room it takes (WC.prd.partyRoom: the HUD's aura row under it); still no self row, every bar one column's (W_BAR), raids nothing. The user's answers the same day: three members = [party1] alone on the first row (one column's bar), then [party2][party3]; solo in Party mode the tab stands beside the [me][pet] row (the HUD bars' height), grouped beside the party rows as before; the HUD always shown in Party mode, its buff / debuff row above its bars (Trail prd15); THE ON-SCREEN GUARD (the user: "KEEP IT ON SCREEN"): the rows' room (RING_PAD under the last) told to Trail from the moment Party mode is wanted, the grid placed at Trail's lifted HUD, and a changed place under the HUD (the lift, the scale, the combo pips) re-placed only at the fade's bottom (PF.regeo); hub41: THE TOP BLOCK'S REVIEW FIXES (the user, 2026-11-12, the top screen's party renders): the Select tab follows a K change too (PF.tabScale: its place, width, cap slices and glyphs again at today's K; before, it stayed at the scale it was made with while the rows moved), and the rows' pitch 55 -> 64 so Party mode's gold ring on a row ends above the next row's name (it cut through the name); hub40: THE TOP PARTY BARS ONE COLUMN WIDE (the user, 2026-11-12: "I had someone join my group on an old build and their health bar was a mile long"): a full row's bar spanned both columns (W_FULL 510 px, hub35 / 1428 on), so one member alone, or the first rows of a party of 3 / 4, had a bar wider than the target bar; now every party bar is one column's (W_BAR 194), a full row left-aligned, and PF.place re-sizes a row when K changes (PLAYER_ENTERING_WORLD); hub39: int/1429 (hub38 + combat-nav). hub38: THE PLAYER / PET ROW AND THE SELECT TAB IN THE GAME'S ART (the user, 2026-11-11, after using 1428: "I think the pet should be to the right of the player" and "The side panel around the select button looks like an AI border. It needs to use wow assets and sit outside of the player brand look more like its attached to the side of the screen"): the top block follows PadMap m134's rows (you + the pet share the first row, the party members under it: 1-2 full rows, 3: a full row then a shared one, 4: 2x2), so the party block no longer depends on the pet; the top Select tab is the game's own side tab (atlas common-sidetab-c60-2x, sliced top / middle / bottom so its bevels keep their shape; lit = common-sidetab-selected-c60-2x over it), flush on the screen's left edge (x 0); no drawn fill or edge any more; hub37: hub35 (the party grid) and hub36 (Polestar's hide sticks) merged, both kept. hub35: THE TOP PARTY BLOCK (the user, 2026-11-11: "the other 4 party members are in a square shape in the top left", then the adaptive rows "when one two or three full sized, when 4, bottom 2 consolidate, when 5 the next 2 consolidate"): ONLY the party members, in the bottom's own arrangement (PadMap m131's entries you / pet / party1..4: the same rows and left / right sides, the rows with no party member dropped) as a compact block in the top left - a full row's bar spans both columns, a shared row's halves one each; no self row any more (picking you / your pet boxes the HUD's bars / pet strip: Trail.lua prd14); the Select tab beside the block (its rows; one row's height while solo with Party mode on); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked hub36 (hub35 is fix/party-grid's tag: merge both, keep the higher): POLESTAR'S HIDE STICKS (the user, 2026-11-11, the switch on: "The polestar window randomly reappears a lot"): Polestar fades its windows back by itself (every fight's start and end, a setting change, each window's own fade-in, windows made later), with no Show; now a secure post-hook on each frame's SetAlpha puts the 0 back in the same frame and keeps the alpha Polestar asked for, its known names looked up every 0.25 s while hidden, Off gives back every frame touched (re-parented too); hub34: THE TOP PARTY COLUMN (party_design.md D and the user's decisions 2026-11-11): you, then party1..4, one row each in the bottom's order, every row the target bar's builder (npBar + the HUD rim, the level in a hudBox, the name above the lip, the HUD's green re-tinted every step); your own row while grouped or whenever Party mode is on; Party mode on: each row's LB glyph, a gold ring on the pick (PadMap box.u) and a white chevron at your target; dead / offline / out of range (PadMap's one rng) as the bottom; an 18 px Select tab beside the column (off / on / not bound); in a raid nothing; the combat log's switch calls retired (PadMap m129); hub33: THE PET'S STRIP IN THE HUD (the user, 2026-11-11: "find a way to include Pet HP in the HUD, and better distinguish the player HUD vs Pet HUD"): "uisw" 32 / 33 -> WC.npWant.pet (Trail.lua prd11: the pet's strip under the resource bar, on unless turned off); the game's pet frame is its own group now ("pet"): as the player frame (hidden with it while our strip stands in; a review fix 2026-11-11: never hidden by our strip alone); the doc's sw.pet / set.pet; hub32: THE GAME'S COMBO POINTS UNDER A HIDDEN TARGET FRAME (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game draws them on ComboFrame, a child of TargetFrame (Blizzard's Classic FrameXML), so HUD mode's target switch (TargetFrame at alpha 0) hid them with it; with our target bar off nothing showed them. Now, while the game's host frame is hidden by us and our target bar (its own pips) is off, the combo frame ignores its parent's alpha (SetIgnoreParentAlpha, alpha only like the rest of HUD mode); otherwise it follows it again; hub31: HIDE POLESTAR ON THE TOP SCREEN (the user, 2026-11-11: "one other setting to hide the polestar UI from the top"): "uisw" 30 / 31 - every top-level frame Polestar names (PolestarGuideFrame, its arrow, its pad hints, toasts ...) at alpha 0 while on, and kept there when it shows again; off gives each its alpha 1 back; alpha only, nothing of Polestar changed; the doc's sw.ps; hub30: the third choice's RULES (the user, 2026-11-10: "it would be better if it stay on out of combat incase someone else pulls me into combat, and it should turn off when I target something out of combat AND start attack and then swap back when an ability is used before that ability fires" ... "make sure hunters mark does not trigger it to swap back on"): on by default and after every fight; OFF when an attack starts out of a fight with a target (PLAYER_ENTER_COMBAT); back ON at an ability's send (UNIT_SPELLCAST_SENT, before it fires) - never for Hunter's Mark, Auto Shot or Attack; hub29 (replaced by hub30): "In combat" turns the option on AT THE PULL (the user, 2026-11-10: "I pull with arcane shot and then when they get close, my auto attack melee is not on"): a spell you cast, Auto Shot or a melee swing starting out of a fight writes 1 right then (allowed: no lockdown yet), and 0 again 8 s later if no fight came of it; hub28: COMBAT AUTO SHOT "In combat" (the user, 2026-11-10: "add a third toggle to the hunter option to basically only turn it on during combat"): "uisw" 28 / 29 - while on, the game's autoRangedCombat is written 1 as a fight starts and 0 when it ends (and 0 at once out of a fight); the doc's sw.shotf, sw.shotfk = whether the fight's write took; hub27: the Party mode switch also starts / stops the combat log (PadMap m112); hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (WC.uf, at the end of this file; "uisw" 18 / 19 our party frames, 20 / 21 our target bar; while one is on, the game's own frames of that group stay hidden); hub25: PARTY MODE is an EXPERIMENTAL switch, off by default (the user, 2026-11-07: "Make the party mode an experimental toggle that is off by default"): "uisw" 16 / 17 -> WC.partyOk, which PadMap reads (Select toggles Party mode only while it is true); hub24: the Start attack switch reported while OFF (it read as absent: no QOL row); hub23: Combat Auto Shot for EVERY class (the user: "other classes use a bow"); hub22: START ATTACK ON A HOSTILE TARGET ("uisw" 12 / 13, the secure cell "atkgo") and the hunter's AUTO SHOT (the game's own autoRangedCombat, "uisw" 14 / 15); hub21: a one-time probe of the frames in the bottom-left bar's spot (probe "barprobe"); hub20: the raid / party manager tab with the Party frames switch; hub19: the PARTY FRAMES switch on "uisw" 10 / 11; hub18: the WORLD MARKERS' switch on "uisw" 8 / 9 (Trail.lua's WC.npWant.wm; the doc's sw.wm); hub17: HUD mode SPLIT into its own switches on the row "uisw" (the player frame, the target frame, the enemy nameplates, the personal bar; columns 34 / 35 still the whole bundle for an older app; the doc's sw); hub16: HUD mode's bar WIDTH and SCALE too (column 39 selects which setting columns 36 / 37 / 38 step; the doc's prd carries w / s / sel); hub15: HUD mode's bar height (Interact's WC.prd: columns 36 down / 37 up / 38 default; the doc's prd); hub14: HUD mode wants the enemy nameplates on (ag2 / Trail.lua owns that CVar: WC.npWant.hud); hub13: HUD mode (the player and target frames hidden, alpha only, columns 34 / 35); hub12: Smart buffs' OR wheel (barcmd "smartor", PadMap m62); hub11: the game's CAST BAR on the top screen, Show / Hide by its own two columns of the row (f-top-castbar-toggle); hub10: the game's durability figure rides the "hud" element (f-durability); hub9: the PAUSE wheel's button (Spells, Home's radial pause menu); hub8: the SPELL RADIAL's button (Spells, the user's pick 2026-10-07; Home's yes); hub7: a D-pad room command takes its room's controller in the same click (Quests q16), its guestack right behind the barcmd; hub6: the "bye" document at logout (the app's waiting screen at once); hub5: the D-pad layout's four commands (map / chat / home / radial); hub2: the "hud" element carries the game's buffs, debuffs and XP bar (LATER item 20); hub3: re-checked
local ROW = "ui"
local MAX_BITS = 5          -- 2^5 = 32 layouts; a pad row has 40 columns

-- Bits are FIXED per element, so a layout means the same thing whichever addons are loaded.
-- An id that is not listed takes the lowest bit nobody holds.
local FIXED = { minimap = 0, hud = 1, tracker = 2, chat = 3 }

local hub = { els = {}, byId = {}, want = nil, pending = false, taps = 0, row = nil }
WC.hub = hub

local function say(s)
    if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r " .. s) end
end

-- ---------------------------------------------------------------- elements

local function bitFree(b)
    for _, e in ipairs(hub.els) do if e.bit == b then return false end end
    return true
end

-- Register an element. spec = {
--   hide = fn, show = fn     each returns ok[, why]; a plain return counts as ok
--   hidden = fn              true while the element is hidden
--   combatOk = bool          true when hide/show are allowed during combat
-- }
-- Returns the element's bit, or nil when there is no room for it.
function hub.element(id, spec)
    if type(id) ~= "string" or type(spec) ~= "table" then return nil end
    local e = hub.byId[id]
    if e then e.spec = spec return e.bit end
    local b = FIXED[id]
    if b == nil or not bitFree(b) then
        b = nil
        for c = 0, MAX_BITS - 1 do
            local reserved = false
            for _, fb in pairs(FIXED) do if fb == c then reserved = true end end
            if not reserved and bitFree(c) then b = c break end
        end
    end
    if b == nil then return nil end
    e = { id = id, bit = b, spec = spec }
    hub.els[#hub.els + 1] = e
    hub.byId[id] = e
    table.sort(hub.els, function(x, y) return x.bit < y.bit end)
    return b
end

local function isHidden(e)
    local ok, v = pcall(e.spec.hidden)
    return ok and v == true
end

local function wants(mask, bit)
    return math.floor(mask / 2 ^ bit) % 2 == 1
end

local function inCombat()
    local ok, v = pcall(InCombatLockdown)
    return ok and v and true or false
end

-- Move every element towards hub.want. What combat forbids stays pending.
local function apply()
    hub.pending = false
    if hub.want == nil then return end
    local combat = inCombat()
    for _, e in ipairs(hub.els) do
        local w = wants(hub.want, e.bit)
        if w ~= isHidden(e) then
            if combat and not e.spec.combatOk then
                hub.pending = true
                e.why = "in combat"
            else
                local ok, res, why = pcall(w and e.spec.hide or e.spec.show)
                if not ok then
                    e.why = "threw"
                elseif res == false then
                    e.why = type(why) == "string" and why or "refused"
                    if e.why == "in combat" then hub.pending = true end
                else
                    e.why = nil
                end
            end
        else
            e.why = nil
        end
    end
end

-- ---------------------------------------------------------------- the wire

-- Kept under 2^30: on this client a whole number from 2^31 up is not safe to format with %d
-- (safety session, 2026-09-27), and uptime in milliseconds passes that after 25 days.
local BOOT = math.floor((GetTime and GetTime() or 0) * 10) % 1073741824

local function typing()
    local ok, focus = pcall(GetCurrentKeyBoardFocus)
    return ok and type(focus) == "table"
end

-- ---------------------------------------------------------------- the riders of the "hud" element
-- THE GAME'S BUFFS, DEBUFFS AND XP BAR (LATER item 20, the user 2026-09-30: "The buffs, debuffs XP and minimap elements all need to
-- get hidden"). Home's page replaces all three (its buff rows over the small map, the bar's XP line), as it replaces the controller
-- bars, so they ride the "hud" element: the five layout bits are all taken and the pad has no free row for a sixth. ALPHA ONLY
-- (never Hide / Show / SetParent from addon code: the taint floods of 2026-09-28). Frame names from this client's own UI source
-- (Blizzard_BuffFrame, Blizzard_StatusTrackingBar; read by the cast session): weapon enchants are buttons inside BuffFrame; the
-- exp / reputation / pet bars are children of the two containers. BuffFrame and DebuffFrame are Edit Mode systems whose
-- UpdateSystemSettingOpacity sets their alpha again whenever a layout applies (login, /reload, leaving Edit Mode), so a secure
-- post-hook puts the 0 back (and keeps the opacity it set, to give back on show). A frame this client does not have is skipped and
-- reported (els[].miss), so the first run on the device says which ones exist.
-- hub10 (f-durability, the user 2026-10-15: "show the heads up display of broken armor from the top screen and move that to the bottom
-- between the buffs"): the game's DURABILITY figure (DurabilityFrame) rides too. Home draws it between its buff and debuff rows from
-- what Bags.lua reads of it; the game shows / hides it by itself (DurabilityFrame_SetAlerts), and the OnShow hook below puts the 0 back.
-- Its IsShown is untouched (alpha only), so Bags.lua still reads when the game shows it.
local RIDERS = { "BuffFrame", "DebuffFrame", "DeadlyDebuffFrame", "ExternalDefensivesFrame",
                 "MainStatusTrackingBarContainer", "SecondaryStatusTrackingBarContainer", "DurabilityFrame" }
local riders = { hidden = false, saved = {}, hooked = {} }
-- hub63 (split-hud): two groups, each hidden on its own - "b" the buffs (with the debuffs and the durability figure Home draws between
-- its buff rows), "x" the XP bar's two containers; riders.hidden = either (the old flag's readers)
local RIDER_GROUP = { BuffFrame = "b", DebuffFrame = "b", DeadlyDebuffFrame = "b", ExternalDefensivesFrame = "b", DurabilityFrame = "b",
                      MainStatusTrackingBarContainer = "x", SecondaryStatusTrackingBarContainer = "x" }
riders.off = { b = false, x = false }
local function riderHidden(name) return riders.off[RIDER_GROUP[name] or "b"] == true end
-- hub66 (#476): Trail's tips (tt5) hold the tooltips of the game's buffs while they are hidden here (alpha 0, still hoverable)
WC.gameBuffsHidden = function() return riders.off.b == true end

local function riderFrame(name)
    local fr = _G[name]
    if type(fr) == "table" and type(fr.SetAlpha) == "function" then return fr end
end

local function riderZero(name, fr)
    if riders.saved[name] == nil then
        local ok, a = pcall(fr.GetAlpha, fr)
        riders.saved[name] = (ok and type(a) == "number") and a or 1
    end
    pcall(fr.SetAlpha, fr, 0)
end

local function riderHook(name, fr)
    if riders.hooked[name] then return end
    riders.hooked[name] = true
    -- Edit Mode wrote its opacity: keep it as the alpha to give back, and hide again
    if type(fr.UpdateSystemSettingOpacity) == "function" then
        hooksecurefunc(fr, "UpdateSystemSettingOpacity", function(self)
            if not riderHidden(name) then return end
            local ok, a = pcall(self.GetAlpha, self)
            if ok and type(a) == "number" and a > 0 then riders.saved[name] = a end
            pcall(self.SetAlpha, self, 0)
        end)
    end
    -- a frame the game shows by itself (the deadly-debuff warning)
    if type(fr.HookScript) == "function" then
        pcall(fr.HookScript, fr, "OnShow", function(self) if riderHidden(name) then pcall(self.SetAlpha, self, 0) end end)
    end
end

-- [group] = "b" / "x" (hub63); none = both (the harness's old call)
local function ridersSet(hide, group)
    if group then riders.off[group] = hide == true else riders.off.b, riders.off.x = hide == true, hide == true end
    riders.hidden = riders.off.b or riders.off.x
    for _, name in ipairs(RIDERS) do
        local fr = riderFrame(name)
        if fr and (group == nil or RIDER_GROUP[name] == group) then
            riderHook(name, fr)
            if hide then riderZero(name, fr)
            elseif riders.saved[name] ~= nil then
                pcall(fr.SetAlpha, fr, riders.saved[name])
                riders.saved[name] = nil
            end
        end
    end
end

-- hub3: THE GAME CAN GIVE A RIDER ITS ALPHA BACK without Edit Mode (the user 2026-09-30, after a level-up: "The xp bar is showing
-- again", while this file still said hidden). While the riders are hidden, every heartbeat and every XP / level / rest event checks
-- each one and zeroes any the game made visible again, and the document says which frame it was and the alpha it had (els[hud].vis,
-- with a running count .fix), so the trigger can be named instead of guessed.
riders.vis, riders.fix = nil, 0
local function ridersCheck()
    if not riders.hidden then return end
    for _, name in ipairs(RIDERS) do
        local fr = riderFrame(name)
        if fr and riderHidden(name) then
            local ok, a = pcall(fr.GetAlpha, fr)
            if ok and type(a) == "number" and a > 0.01 then
                riders.vis = riders.vis or {}
                riders.vis[name] = math.floor(a * 100 + 0.5) / 100
                riders.fix = riders.fix + 1
                pcall(fr.SetAlpha, fr, 0)
            end
        end
    end
end
hub.ridersCheck = ridersCheck   -- for the harness

-- the riders this client does not have (nil when it has them all)
local function ridersMissing()
    local miss = {}
    for _, name in ipairs(RIDERS) do if not riderFrame(name) then miss[#miss + 1] = name end end
    return #miss > 0 and miss or nil
end
hub.ridersSet = ridersSet       -- for the harness

-- ---------------------------------------------------------------- hub63 the parts of the "hud" element (split-hud)
-- The user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"
-- THREE PARTS ON ONE BIT: "c" the controller UI (WC.hudHide / WC.hudShow: the gamepad bar and its button legend), "b" the buffs group,
-- "x" the XP bar group (the riders above). The layout bit says what the parts that RIDE it do (HS.bit: hidden by the app's last
-- layout); a part's word "on" / "off" stands on its own. The app works the words out from the three tiles' modes (GameUiPolicy.kt
-- HudSplit: the bit carries the riding mode - Dynamic if a part is Dynamic, else Off, else On - so only a part whose mode differs has a
-- word), and sends one on "lay" while the layout editor is closed (HS.cell, the block after the meters'). hub64: FOR THIS SESSION
-- ONLY (HS.words, never saved): a login or a /reload without the app shows every part, as the old element's Off did; the app sends
-- the words again when the hub document says none. An unset word = ride, so a player who never splits them is the old element
-- exactly. ALPHA ONLY (combatOk): a word or the bit applies in a fight as well.
local HS = { V = "hs2", PARTS = { "c", "b", "x" }, PART = { c = true, b = true, x = true }, bit = false, presses = 0, words = {},
             C = { C_ON = 24, C_OFF = 25, C_RIDE = 26, B_ON = 27, B_OFF = 28, B_RIDE = 29, X_ON = 30, X_OFF = 31, X_RIDE = 32 } }
hub.hs = HS
function HS.word(p)
    local w = HS.words[p]                                            -- (hub64: this session only)
    if w == "on" or w == "off" then return w end
    return nil                                                       -- ride
end
-- a part has a word of its own (none = the old element exactly: nothing here touches a part between the app's taps)
function HS.anyWord() return HS.word("c") ~= nil or HS.word("b") ~= nil or HS.word("x") ~= nil end
-- the part [p] should be hidden now
function HS.partHidden(p)
    local w = HS.word(p)
    if w == "on" then return false end
    if w == "off" then return true end
    return HS.bit == true
end
-- every part to its state (alpha only); the controller UI through ActionBar.lua's own pair, only when it differs
function HS.apply()
    local c = HS.partHidden("c")
    if c ~= (WC.hudHidden == true) then
        if c then if type(WC.hudHide) == "function" then pcall(WC.hudHide) end
        elseif type(WC.hudShow) == "function" then pcall(WC.hudShow) end
    end
    for _, g in ipairs({ "b", "x" }) do
        local h = HS.partHidden(g)
        if h ~= (riders.off[g] == true) then ridersSet(h, g) end
    end
end
-- every part as its word and the bit say (the layout element's hidden() reports the bit only while this holds)
function HS.inPlace()
    if HS.partHidden("c") ~= (WC.hudHidden == true) then return false end
    for _, g in ipairs({ "b", "x" }) do if HS.partHidden(g) ~= (riders.off[g] == true) then return false end end
    return true
end

-- ---------------------------------------------------------------- the game's cast bar (hub11)
-- f-top-castbar-toggle (the user, 2026-10-15: "We need to have a UI Toggle for the top screen to Show/hide the cast bar"): the
-- game's own casting bar, its own Show / Hide (the app's Settings > Game UI "Cast bar"; Home's bottom bar mirrors every cast). The
-- five layout bits are all held (minimap, hud, tracker, chat, dialogs) and the row's 40 columns carry the 32 layouts, so it takes
-- two of the row's spare columns: CB_SHOW / CB_HIDE, one absolute tap each. ALPHA ONLY, as the riders above (never Hide / Show /
-- SetParent, no CVar). The bar sets its own alpha back at every cast (CastingBarMixin:ApplyAlpha(1.0) at a start, and from Edit
-- Mode): a post-hook puts the 0 back; an OnShow hook does too. Its finish fade plays only while its alpha is above 0
-- (CastingBarMixin:PlayFadeAnim), but an interrupt's HoldFadeOutAnim plays regardless and drives the frame's alpha itself (1 for a
-- second, then fading): while hidden that one animation is stopped as it starts, and the bar stays invisible until the next cast.
-- Shown again: a bar that is casting gets its alpha back at once; an idle one gets it from the game's own next ApplyAlpha.
local CASTBARS = { "PlayerCastingBarFrame", "CastingBarFrame", "PetCastingBarFrame", "OverlayPlayerCastingBarFrame" }
local CB_SHOW, CB_HIDE = 32, 33
local cb = { hidden = false, hooked = {}, fix = 0 }

local function cbZero(fr) pcall(fr.SetAlpha, fr, 0) end
-- the bars are kept at 0 now: the player's Hide (hub78: hub76's Top-screen fight reveal is gone - the player's word alone, every fight)
local function cbHid() return cb.hidden end

local function cbHook(name, fr)
    if cb.hooked[name] then return end
    cb.hooked[name] = true
    if type(fr.ApplyAlpha) == "function" then
        hooksecurefunc(fr, "ApplyAlpha", function(self) if cbHid() then cbZero(self) end end)
    end
    if type(fr.UpdateSystemSettingOpacity) == "function" then
        hooksecurefunc(fr, "UpdateSystemSettingOpacity", function(self) if cbHid() then cbZero(self) end end)
    end
    if type(fr.HookScript) == "function" then
        pcall(fr.HookScript, fr, "OnShow", function(self) if cbHid() then cbZero(self) end end)
    end
    for _, key in ipairs({ "HoldFadeOutAnim", "FadeOutAnim" }) do
        local ag = rawget(fr, key)
        if type(ag) == "table" and type(ag.HookScript) == "function" then
            pcall(ag.HookScript, ag, "OnPlay", function(self)
                if cbHid() then pcall(self.Stop, self); cbZero(fr) end
            end)
        end
    end
end

local function cbCasting(fr)
    return rawget(fr, "casting") == true or rawget(fr, "channeling") == true or rawget(fr, "reverseChanneling") == true
end

-- hub76 review: hidden again while a fade already plays (the fight's last cast finishing / interrupted as the fight ends) - the fade drives
-- the alpha itself (HoldFadeOutAnim: 1 for a second), so it is stopped as the OnPlay hook above does, else the bar lingers up to ~1.5 s
local function cbStopFades(fr)
    for _, key in ipairs({ "HoldFadeOutAnim", "FadeOutAnim" }) do
        local ag = rawget(fr, key)
        if type(ag) == "table" and type(ag.IsPlaying) == "function" and type(ag.Stop) == "function" then
            local ok, playing = pcall(ag.IsPlaying, ag)
            if ok and playing == true then pcall(ag.Stop, ag) end
        end
    end
end

-- every bar to the state now (the player's Hide)
local function cbApply()
    local hide = cbHid()
    for _, name in ipairs(CASTBARS) do
        local fr = riderFrame(name)
        if fr then
            cbHook(name, fr)
            if hide then cbStopFades(fr); cbZero(fr)
            elseif cbCasting(fr) then pcall(fr.SetAlpha, fr, 1) end
        end
    end
end
local function cbSet(hide)
    cb.hidden = hide
    cbApply()
end
hub.cbSet = cbSet               -- for the harness
-- (hub78: hub76's cbFight / WC.hubCastFight - the game's bars shown for a Top-screen fight - removed: our own bar above the HUD now)

-- while hidden, the heartbeat zeroes any cast bar the game made visible again (and counts it, as the riders do)
local function cbCheck()
    if not cbHid() then return end
    for _, name in ipairs(CASTBARS) do
        local fr = riderFrame(name)
        if fr then
            cbHook(name, fr)
            local ok, a = pcall(fr.GetAlpha, fr)
            if ok and type(a) == "number" and a > 0.01 then cb.fix = cb.fix + 1; cbZero(fr) end
        end
    end
end
hub.cbCheck = cbCheck

-- hub13 HUD MODE (the user: "I want to add a "HUD" mode where we turn off the player and the target action bars and rely on the I game
-- head up display and bar over top the mobs"; their pick: "Player frame, Target frame"): the game's PlayerFrame and TargetFrame and the
-- frames that hang off them (the target's target, the pet's frame) hidden ALPHA ONLY, as the cast bar (never Hide / Show / SetParent:
-- they are secure unit frames; SetAlpha is allowed in fights and taints nothing), on two more spare columns of the row: HUD_SHOW /
-- HUD_HIDE. The game shows / fades them itself (a new target, Edit Mode's opacity): an OnShow hook, the opacity post-hook and the
-- heartbeat put the 0 back. Shown again = alpha 1 (or Edit Mode's own opacity). Nothing saved; the app keeps the choice per character.
-- An invisible frame still takes a mouse click where it stands (a touch there on the top screen would still target yourself).
-- hub19 (the user, 2026-11-04: "the party frames need to be hidden with a menu toggle like other UI"): the game's party frames
-- (PartyFrame, and the raid-style CompactPartyFrame when that option is on), alpha only, their own switch PARTY_SHOW / PARTY_HIDE
-- hub20 (the user's screenshot, 2026-11-04: "the party bar on the far left"): the raid / party manager's tab on the left edge too
local HUD_FRAMES = { "PlayerFrame", "TargetFrame", "TargetFrameToT", "PetFrame", "PartyFrame", "CompactPartyFrame", "CompactRaidFrameManager" }
-- hub67: column 34 (HUD_SHOW, untapped since hub17's switches: GameUi's HUD-mode policy only reset) is the app's ONE RESTORE tap now
-- (the block before hub21); HUD_HIDE 35 stays for the harness and /wcui reset shows the frames again.
local RESTORE, HUD_HIDE = 34, 35
local hm = { hidden = false, hooked = {}, fix = 0 }
-- hub17 (the user: "we need to split out the HUD mode into the visible things that should be in the top menu, like the cast bar and the
-- unit frames for myself and my target ... with the unit frames over the enemies' heads ON by default"): HUD mode's bundle as its OWN
-- switches, on a row of their own ("uisw": the "ui" row is full), two columns each, absolute (a repeated or stale tap changes nothing):
--   SW.PLAYER_SHOW / SW.PLAYER_HIDE   the player frame (and the pet's, which hangs off it), alpha only as before
--   SW.TARGET_SHOW / SW.TARGET_HIDE   the target frame (and the target's target)
--   SW.NP_OFF / SW.NP_ON              the enemy nameplates wanted (Trail.lua's ag2 owns the CVar: WC.npWant.np)
--   SW.PRD_OFF / SW.PRD_ON            the personal resource bar (Trail.lua's WC.prd: WC.npWant.prd)
-- The app keeps each choice per character and taps it at every connect (its defaults: the frames hidden, the nameplates and the bar on).
-- A switch once set wins over the bundle's columns 34 / 35 for its own part; those still move every part for an older app.
local SW_ROW = "uisw"
--   SW.WM_OFF / SW.WM_ON              hub18: the world markers (Trail.lua's compass: WC.npWant.wm; the user: "off by default")
local SW = { PLAYER_SHOW = 0, PLAYER_HIDE = 1, TARGET_SHOW = 2, TARGET_HIDE = 3, NP_OFF = 4, NP_ON = 5, PRD_OFF = 6, PRD_ON = 7, WM_OFF = 8, WM_ON = 9,
             PARTY_SHOW = 10, PARTY_HIDE = 11, ATK_OFF = 12, ATK_ON = 13, SHOT_OFF = 14, SHOT_ON = 15,
             PMODE_OFF = 16, PMODE_ON = 17,
             -- hub26: DS Forever's own party frames / target bar (WC.uf below)
             UFP_OFF = 18, UFP_ON = 19, UFT_OFF = 20, UFT_ON = 21,
             -- uf8 (the user, 2026-11-09: "I want the target of target to be a toggle for this and turned off by default")
             UFTOT_OFF = 22, UFTOT_ON = 23,
             -- uf11 (the user: "I dont like the percentage on the health bar but I want toggles for health total, Percentage and blank with
             -- blank as the default"): the bar's text - Total wins over Percent, neither = blank
             UFHPP_OFF = 24, UFHPP_ON = 25, UFHPT_OFF = 26, UFHPT_ON = 27,
             -- hub28: Combat Auto Shot only in fights
             SHOTF_OFF = 28, SHOTF_ON = 29,
             -- hub31: Polestar's own windows on the top screen
             PS_SHOW = 30, PS_HIDE = 31,
             -- hub33: the pet's strip under the resource bar (Trail.lua prd11: WC.npWant.pet)
             PET_OFF = 32, PET_ON = 33,
             -- hub45 (issue #195): DS Forever's Nintendo bar in the stock gamepad bar's place (ActionBar.lua nbar1: WC.nbarSet)
             NBAR_OFF = 34, NBAR_ON = 35,
             -- hub47: Smart Res (PadMap m150: a tap on a dead party member casts the class's res; a Hunter's dead pet, Revive Pet)
             SRES_OFF = 36, SRES_ON = 37,
             -- hub52 (the user, 2026-11-13: "friendly plates off ... maybe we should set this as a toggle defaulted to off"): Trail ag10's
             -- friendly plates while a friend is targeted (WC.live.friendsSet). Columns 38 / 39: the row is full after these
             NPF_OFF = 38, NPF_ON = 39 }
-- hub22 (the user, 2026-11-07: "a QOL setting for Start attack on Hostile targeting, so that when I press RB to target a hostile target it
-- starts the attack, and then under that ... for hunters ... the 'Combat Auto Shot'"):
--   ATK: a NEW hostile target starts the auto attack. The game lets no add-on start it on an event (StartAttack is protected), so the
--     add-on only SAYS so (one "atkgo" document) and the app taps the secure /startattack cell (Spells' party row, column 36: WC.atkCell;
--     a new row might not fit above the pop-ups): a real click, as the game's own button would be. Not when the attack already runs, the target is dead, or not attackable.
--   SHOT: the game's own option "autoRangedCombat" (its words: "your character will automatically switch between auto attack and auto
--     shot"), every class (hub23: "other classes use a bow"); the user asked for the game's setting by name, so this one CVar is written (out of a fight) - the switch
--     reads it back, so the app's choice and the game's agree
local hubAtk = { on = nil, sent = 0 }
local function shotNow()
    local get = (C_CVar and C_CVar.GetCVarBool) or _G.GetCVarBool
    if type(get) ~= "function" then return nil end
    local ok, v = pcall(get, "autoRangedCombat")
    if not ok or v == nil then return nil end
    return v == true
end
local function shotSet(on)
    if InCombatLockdown() then return false end
    local set = (C_CVar and C_CVar.SetCVar) or _G.SetCVar
    if type(set) ~= "function" then return false end
    hubAtk.shotSet = true
    return pcall(set, "autoRangedCombat", on and "1" or "0")
end
-- hub28 "IN COMBAT": the game's Auto Shot switching only while a fight is on. The write at the fight's start is made inside the fight
-- (PLAYER_REGEN_DISABLED comes with the lockdown already on): pcall'd and read back, the answer kept for the doc (shotfk) so the app
-- can say when the game refused it. Out of a fight the option is 0.
local function plainTrue(f, ...)
    if type(f) ~= "function" then return false end
    local ok, v = pcall(f, ...)
    if not ok then return false end
    if type(WC.isPlain) == "function" and not WC.isPlain(v) then return false end
    return v == true or v == 1
end
local function shotTime()
    if type(GetTime) ~= "function" then return 0 end
    local ok, t = pcall(GetTime)
    return ok and type(t) == "number" and t or 0
end
-- hub43 THE SHOT LOG (the user, 2026-11-12: "sometimes when using arcane shot my auto fire just stops and my dude stands there"): an
-- in-memory ring of the last SHOTLOG_N moments that decide Combat Auto Shot's "In combat" choice (the fight / attack / auto-repeat
-- events, the player's casts, each write), plain values only, carried by the next hub document that goes out (never a send of its own)
local SHOTLOG_N = 24
hub.shotlog = {}
local function shotLog(ev, spell)
    if hubAtk.shotFight ~= true then return end
    local sp = nil
    if type(spell) == "number" or type(spell) == "string" then
        if type(WC.isPlain) ~= "function" or WC.isPlain(spell) then sp = tonumber(spell) or spell end
    end
    local cv = shotNow()
    local lock = type(InCombatLockdown) == "function" and InCombatLockdown() == true
    local e = { t = math.floor(shotTime() * 100 + 0.5) / 100, ev = ev, spell = sp, cv = cv,
                a6603 = type(IsCurrentSpell) == "function" and plainTrue(IsCurrentSpell, 6603) or false,
                a75 = type(IsCurrentSpell) == "function" and plainTrue(IsCurrentSpell, 75) or false,
                lock = lock }
    local L = hub.shotlog
    L[#L + 1] = e
    while #L > SHOTLOG_N do table.remove(L, 1) end
end
hub.SHOTLOG_N = SHOTLOG_N
hub.shotLog = shotLog
local function shotWrite(on)
    local set = (C_CVar and C_CVar.SetCVar) or _G.SetCVar
    if type(set) ~= "function" then return false end
    pcall(set, "autoRangedCombat", on and "1" or "0")
    local ok = shotNow() == on
    shotLog(on and "w1" or "w0", nil)
    return ok
end
local function shotFightSync(on)
    if hubAtk.shotFight ~= true then return end
    local ok = shotWrite(on == true)
    if InCombatLockdown() then hubAtk.shotFightOk = ok end     -- the doc's shotfk: did a write inside a fight take
end
WC.shotFightSync = shotFightSync
-- hub30 THE RULES: on by default (someone else's pull finds it on); a plain attack started OUT of a fight with a target turns it off
-- (PLAYER_ENTER_COMBAT: the auto attack began); an ability turns it back on at its SEND, before it fires - except Hunter's Mark (every
-- rank, by its spell IDs and by its name), Auto Shot and Attack themselves; the fight's end turns it on again
-- hub43 (the user, 2026-11-12, a level 15 Hunter: "sometimes when using arcane shot my auto fire just stops and my dude stands there"):
-- every harmful spell pressed from the controller runs "/startattack [harm,nodead]" first (PadMap's attack-on-cast lines), so the
-- attack that PLAYER_ENTER_COMBAT reports is often the companion's own, an ability's, not a plain melee pull. When the 0 stuck into
-- the fight (the SEND before the attack start, a cast that failed with no SEND, an atkgo pull, a refused write) the next Arcane Shot's
-- /startattack switched the Hunter to melee at range. Now:
--   - every ability's SEND (not Hunter's Mark / Auto Shot / Attack) is kept (abilAt); an attack start within ABIL_S of one is that
--     ability's and writes no 0; an attack start within ATKGO_S of our own atkgo document is ours too;
--     a non-keep FAILED counts as well (the press ran its /startattack though the cast never sent);
--   - otherwise (a plain pull) the 0 is written at once, out of the lockdown: an in-range first swing brings the fight within a
--     frame or two, so a wait would lose it; an ability SEND after the attack start writes 1 again (the order ENTER_COMBAT, SENT);
--   - PLAYER_REGEN_DISABLED: an ability's SEND within REGEN_S and the option reading 0 -> 1 again (pcall'd, the answer in shotfk)
-- hub44 (the user's pick, 2026-11-12: "Mark pull keeps Auto Shot"): a pull with Hunter's Mark (every rank, by its IDs and its name) is
-- no longer a plain melee pull: an attack start within MARK_S of a Mark SENT / SUCCEEDED (markAt) writes no 0. Mark still never writes
-- 1 by itself (hub30: "make sure hunters mark does not trigger it to swap back on"): its SEND stays a keep, it sets no abilAt, so
-- neither the SEND rule nor PLAYER_REGEN_DISABLED's turns it on.
-- hub44 review fix (the order ENTER_COMBAT, SENT): a controller Mark is PadMap's attack-on-cast macro ("/startattack [harm,nodead]"
-- THEN "/cast Hunter's Mark"), so its attack start comes BEFORE its SEND and the plain pull's 0 was already written. The plain pull's
-- 0 is stamped (pullZeroAt); a Mark SENT / SUCCEEDED within PULL_UNDO_S of it, out of the lockdown, writes 1 back: it undoes that
-- same press's 0, it does not turn Auto Shot on (a Mark after a real melee pull, past PULL_UNDO_S or in the fight, still never does).
local SHOT_MARK = { [1130] = true, [14323] = true, [14324] = true, [14325] = true, [53338] = true, [257284] = true }  -- Hunter's Mark
local SHOT_KEEP = { [75] = true, [6603] = true }                                                                     -- Auto Shot, Attack
for k in pairs(SHOT_MARK) do SHOT_KEEP[k] = true end
local ABIL_S, REGEN_S, ATKGO_S, MARK_S, PULL_UNDO_S = 1.0, 2.0, 1.5, 1.5, 0.3
hub.SHOT_T = { ABIL_S = ABIL_S, REGEN_S = REGEN_S, ATKGO_S = ATKGO_S, MARK_S = MARK_S, PULL_UNDO_S = PULL_UNDO_S }
local function markName()
    local get = (C_Spell and C_Spell.GetSpellName) or nil
    local ok, n = false, nil
    if type(get) == "function" then ok, n = pcall(get, 1130) end
    if (not ok or type(n) ~= "string") and type(GetSpellInfo) == "function" then ok, n = pcall(GetSpellInfo, 1130) end
    return ok and type(n) == "string" and n ~= "" and n or nil
end
-- hub44: Hunter's Mark, any rank: its IDs, or the name rank 1 has
local function isMark(id)
    if id and SHOT_MARK[id] then return true end
    local mn = markName()
    if mn and id then
        local get = (C_Spell and C_Spell.GetSpellName) or nil
        local okN, n = false, nil
        if type(get) == "function" then okN, n = pcall(get, id) end
        if okN and n == mn then return true end
    end
    return false
end
local function isKeep(id)
    if id and SHOT_KEEP[id] then return true end
    return isMark(id)
end
local function within(at, s)
    return type(at) == "number" and shotTime() - at <= s
end
local LOGEV = { PLAYER_ENTER_COMBAT = "enter", PLAYER_LEAVE_COMBAT = "leave", START_AUTOREPEAT_SPELL = "rep+",
                STOP_AUTOREPEAT_SPELL = "rep-", UNIT_SPELLCAST_SENT = "sent", UNIT_SPELLCAST_SUCCEEDED = "done",
                UNIT_SPELLCAST_FAILED = "fail", PLAYER_REGEN_DISABLED = "fight", PLAYER_REGEN_ENABLED = "peace" }
local function shotEvent(event, ...)
    local id = nil
    if event == "UNIT_SPELLCAST_SENT" or event == "UNIT_SPELLCAST_SUCCEEDED" or event == "UNIT_SPELLCAST_FAILED" then
        local unit = ...
        if unit ~= "player" then return end
        local spellID
        if event == "UNIT_SPELLCAST_SENT" then spellID = select(4, ...) else spellID = select(3, ...) end
        if type(WC.isPlain) ~= "function" or WC.isPlain(spellID) then id = tonumber(spellID) end
        if event ~= "UNIT_SPELLCAST_SUCCEEDED" and not isKeep(id) then hubAtk.abilAt = shotTime() end   -- SENT, or FAILED unsent
        if event ~= "UNIT_SPELLCAST_FAILED" and id and isMark(id) then
            hubAtk.markAt = shotTime()                                   -- hub44: a Mark pull
            -- hub44 review fix: the macro's order (attack start, then Mark's SEND): undo that same press's own 0, out of the lockdown
            if hubAtk.shotFight == true and within(hubAtk.pullZeroAt, PULL_UNDO_S) and not InCombatLockdown() then
                hubAtk.pullZeroAt = nil
                shotLog("mark", id)
                shotFightSync(true)
            end
        end
    end
    if hubAtk.shotFight ~= true then return end
    if LOGEV[event] then shotLog(LOGEV[event], id) end
    if event == "PLAYER_ENTER_COMBAT" then
        if InCombatLockdown() or not plainTrue(UnitExists, "target") then return end
        if within(hubAtk.abilAt, ABIL_S) then return end                 -- an ability's own /startattack
        if within(hubAtk.atkgoAt, ATKGO_S) then return end               -- our atkgo cell's
        if within(hubAtk.markAt, MARK_S) then return end                 -- hub44: a Hunter's Mark pull keeps Auto Shot
        shotFightSync(false)                                             -- a plain pull: at once, before the lockdown
        hubAtk.pullZeroAt = shotTime()                                   -- (a Mark SENT right behind it undoes this 0: the macro order)
    elseif event == "UNIT_SPELLCAST_SENT" then
        if isKeep(id) then return end
        shotFightSync(true)
    elseif event == "PLAYER_REGEN_DISABLED" then
        if within(hubAtk.abilAt, REGEN_S) and shotNow() == false then shotFightSync(true) end
    elseif event == "PLAYER_REGEN_ENABLED" then
        hubAtk.pullZeroAt = nil
        shotFightSync(true)
    end
end
local shotFrame = CreateFrame("Frame")
for _, e in ipairs({ "PLAYER_ENTER_COMBAT", "PLAYER_LEAVE_COMBAT", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED",
                     "START_AUTOREPEAT_SPELL", "STOP_AUTOREPEAT_SPELL" }) do
    pcall(function() shotFrame:RegisterEvent(e) end)
end
for _, e in ipairs({ "UNIT_SPELLCAST_SENT", "UNIT_SPELLCAST_SUCCEEDED", "UNIT_SPELLCAST_FAILED" }) do
    pcall(function() shotFrame:RegisterUnitEvent(e, "player") end)
end
shotFrame:SetScript("OnEvent", function(_, event, ...) pcall(shotEvent, event, ...) end)
WC.shotEvent = shotEvent
-- a new target: worth starting the attack on?
local function atkWanted()
    if hubAtk.on ~= true then return false end
    if not plainTrue(UnitExists, "target") then return false end
    if not plainTrue(UnitCanAttack, "player", "target") then return false end
    if plainTrue(UnitIsDeadOrGhost, "target") then return false end
    if type(IsCurrentSpell) == "function" and (plainTrue(IsCurrentSpell, 6603) or plainTrue(IsCurrentSpell, 75)) then return false end
    return true
end
-- hub33: the game's pet frame its own group: as the player frame (hidden with it while our pet strip, Trail.lua prd11, stands in)
-- (in the game's UI PetFrame hangs off PlayerFrame, so a hidden player frame takes it along whatever its own alpha)
local GROUP = { PlayerFrame = "player", PetFrame = "pet", TargetFrame = "target", TargetFrameToT = "target",
                PartyFrame = "party", CompactPartyFrame = "party", CompactRaidFrameManager = "party" }
hm.g = { player = nil, target = nil, party = nil }  -- per group: true hidden / false shown / nil as the bundle says (party: shown)
hub.SW = SW
local function groupHidden(name)
    -- hub26: our own party frames / target bar replace the game's while on (the party only out of a raid: the raid frames stay the game's)
    local uf = WC.uf
    if type(uf) == "table" then
        if GROUP[name] == "party" and uf.party and not (type(IsInRaid) == "function" and IsInRaid() == true) then return true end
        if GROUP[name] == "target" and uf.target then return true end
    end
    if GROUP[name] == "pet" then
        -- (review of hub33, 2026-11-11: hiding it whenever our strip was on left a player who SHOWS the game's player frame with no pet
        -- health once the HUD faded out of combat, or while dead - the strip only shows with the HUD. Now it follows the player frame
        -- only: hidden with it (HUD mode: our strip stands in), shown with it)
        local g = hm.g.player
        if g == nil then return hm.hidden end
        return g
    end
    local g = hm.g[GROUP[name]]
    if g == nil then return GROUP[name] ~= "party" and hm.hidden end      -- the old HUD bundle never covered the party frames
    return g
end
local function hmZero(fr) pcall(fr.SetAlpha, fr, 0) end
local function hmHook(name, fr)
    if hm.hooked[name] then return end
    hm.hooked[name] = true
    if type(fr.HookScript) == "function" then pcall(fr.HookScript, fr, "OnShow", function(self) if groupHidden(name) then hmZero(self) end end) end
    if type(fr.UpdateSystemSettingOpacity) == "function" then
        hooksecurefunc(fr, "UpdateSystemSettingOpacity", function(self) if groupHidden(name) then hmZero(self) end end)
    end
end
local function hmSet(hide)
    hm.hidden = hide
    -- hub14 (the user: "Yes, force them on"): the enemy nameplates are wanted while HUD mode hides the frames. Trail.lua's ag2 is the ONE
    -- owner of that game setting (it keeps the player's own value in our saved data, sets it out of combat, gives it back when neither
    -- the route nor HUD mode wants it, and at log out); here only the wish
    WC.npWant = type(WC.npWant) == "table" and WC.npWant or {}
    WC.npWant.hud = hide or nil
    hub.hmApply()
end
-- hub54 (issue #267): a frame shown again - Edit Mode's own opacity when the game gives the frame one, else 1. The game's
-- UpdateSystemSettingOpacity exists on every Edit Mode unit frame but sets the alpha only for a system with an Opacity setting (the
-- party / raid frames: blizzard_editmode/shared/editmodesystemtemplates.lua EditModeUnitFrameSystemMixin:UpdateSystemSettingOpacity,
-- mainline/editmodepresetlayouts.lua); on the Target, Player and Pet frames it returns without a word and the 0 we put there stayed.
-- So: the game's call first, then 1 when the frame is still invisible after it (the game's own opacity is never under 50 %).
hub.SHOWN_MIN = 0.01
function hub.hmShow(fr)
    if type(fr.UpdateSystemSettingOpacity) == "function" and pcall(fr.UpdateSystemSettingOpacity, fr) then
        local ok, a = pcall(fr.GetAlpha, fr)
        if ok and type(a) == "number" and (type(WC.isPlain) ~= "function" or WC.isPlain(a)) and a > hub.SHOWN_MIN then return end
    end
    pcall(fr.SetAlpha, fr, 1)
end
-- every frame as its group says (hidden: alpha 0; shown: Edit Mode's own opacity, else 1)
function hub.hmApply()
    for _, name in ipairs(HUD_FRAMES) do
        local fr = riderFrame(name)
        if fr then
            hmHook(name, fr)
            if groupHidden(name) then hmZero(fr) else hub.hmShow(fr) end
        end
    end
    pcall(hub.cpLift)                                              -- hub32: the game's combo points (issue #120)
    pcall(hub.phlApply)                                            -- hub53: the party frames' own highlights
end
-- hub32 (issue #120, a Rogue: "I can't see the combo points that are accumulated during combat"; 2026-11-11): the game's own combo
-- points live on a child of a frame HUD mode hides by alpha (Classic: ComboFrame on TargetFrame; the later client's ComboPointPlayerFrame
-- on PlayerFrame), and a child's alpha is its parent's times its own, so they went with it. While that host is hidden by us and our own
-- target bar (which has its own pips) is off, the combo frame ignores its parent's alpha; else it follows it again. Alpha only: the game
-- still shows / hides it (a target, points or none), nothing of it is moved or changed.
hub.CP_HOST = { ComboFrame = "TargetFrame", ComboPointPlayerFrame = "PlayerFrame" }
function hub.cpLift()
    local ours = type(WC.uf) == "table" and WC.uf.target == true
    for name, host in pairs(hub.CP_HOST) do
        local fr = _G[name]
        if type(fr) == "table" and type(fr.SetIgnoreParentAlpha) == "function" then
            pcall(fr.SetIgnoreParentAlpha, fr, (groupHidden(host) and not ours) and true or false)
        end
    end
end
-- hub53 THE PARTY TARGET HIGHLIGHT (the user, 2026-11-13: "there is a bug when targeting a party member, there is a highlight where the
-- old raid frames used to be at"). The party group is hidden by ALPHA on CompactPartyFrame / PartyFrame (hub19), and a child's alpha is
-- its parent's times its own - except for a region the game marks ignoreParentAlpha, which keeps its own. The raid-style party frame's
-- buttons (CompactUnitFrameTemplate) carry three: selectionHighlight, the "RaidFrame-TargetFrame" border drawn round the member who is
-- the target (shared/compactunitframe.xml:50; shown by CompactUnitFrame_UpdateSelectionHighlight, compactunitframe.lua:894-906, on
-- every target change by any route), and the ready check icon with its Icon (compactunitframe.xml:87, :90). The classic-style party
-- frame has one: NotPresentIcon (mainline/partyframetemplates.xml:342). Each stayed at alpha 1 over the hidden frames. The gamepad's own
-- group targeting (blizzard_gamepadtargeting/grouptargeting.lua:25, :141-144, hover mode) draws its TargetHighlight on its own parent,
-- anchored to the selected button. The aggro / dispel highlights take the parent's alpha and needed nothing.
-- Now each of those regions is at alpha 0 while the party group is hidden (1 again when shown: the game never sets their alpha), set
-- at every apply, and again in a post-hook of the game's own update (the target change, the ready check) and the highlight's OnShow,
-- so a region the game shows later is already 0. Alpha only, in and out of a fight (no Show / Hide / SetParent / SetPoint on the
-- secure buttons, nothing of the game's called, nothing saved). The raid frames (CompactRaidFrameContainer) are never touched.
hub.PHL = { cuf = { "selectionHighlight", "readyCheckIcon" }, cufSub = { readyCheckIcon = "Icon" }, pmf = { "NotPresentIcon" }, N = 5 }
local phl = { cuf = {}, pmf = {}, hooked = {}, gtHooked = false }
hub.phl = phl
local function phlField(t, k)
    if type(t) ~= "table" then return nil end
    local ok, v = pcall(function() return t[k] end)
    if ok and type(v) == "table" and type(v.SetAlpha) == "function" then return v end
end
local function phlHidden() return groupHidden("CompactPartyFrame") == true end
local function phlRegionAlpha(r, a) if r then pcall(r.SetAlpha, r, a) end end
-- one compact party button: its ignoreParentAlpha regions as the group says
local function phlCuf(fr)
    local a = phlHidden() and 0 or 1
    for _, key in ipairs(hub.PHL.cuf) do
        local r = phlField(fr, key)
        phlRegionAlpha(r, a)
        local sub = hub.PHL.cufSub[key]
        if r and sub then phlRegionAlpha(phlField(r, sub), a) end
    end
end
local function phlPmf(fr)
    local a = (groupHidden("PartyFrame") == true) and 0 or 1
    for _, key in ipairs(hub.PHL.pmf) do phlRegionAlpha(phlField(fr, key), a) end
end
-- the raid-style party frame's member and pet buttons (CompactPartyFrameMember1..5 / Pet1..5, its memberUnitFrames / petUnitFrames)
function hub.phlFrames()
    local out, seen = {}, {}
    local function add(fr) if type(fr) == "table" and not seen[fr] then seen[fr] = true; out[#out + 1] = fr end end
    local cpf = _G.CompactPartyFrame
    if type(cpf) == "table" then
        for _, key in ipairs({ "memberUnitFrames", "petUnitFrames" }) do
            local ok, arr = pcall(function() return cpf[key] end)
            if ok and type(arr) == "table" and type(arr.SetAlpha) ~= "function" then for _, fr in ipairs(arr) do add(fr) end end
        end
    end
    for i = 1, hub.PHL.N do add(_G["CompactPartyFrameMember" .. i]); add(_G["CompactPartyFramePet" .. i]) end
    return out
end
-- the classic-style party frame's members (PartyFrame.MemberFrame1..4)
function hub.phlPartyMembers()
    local out = {}
    local pf = _G.PartyFrame
    for i = 1, hub.PHL.N - 1 do
        local fr = phlField(pf, "MemberFrame" .. i)
        if fr then out[#out + 1] = fr end
    end
    return out
end
-- the gamepad's group targeting box: hidden with the party group only while it targets the party (in a raid the raid frames show)
local function phlGt(self)
    local gt = _G.GroupTargeting
    local hl = self or phlField(gt, "TargetHighlight")
    if not hl then return end
    local inRaid = type(IsInRaid) == "function" and IsInRaid() == true
    phlRegionAlpha(hl, (phlHidden() and not inRaid) and 0 or 1)
end
-- (review, 2026-11-13: CompactPartyFrame is made by CompactPartyFrame_Generate when the raid-style party frames first come up, which
-- can be after this file loads and after the last apply: a button of the party frame is learnt here, on the game's own update, by its
-- parent - a getter only)
local function phlKnown(frame)
    if phl.cuf[frame] then return true end
    local cpf = _G.CompactPartyFrame
    if type(cpf) ~= "table" or type(frame) ~= "table" then return false end
    local ok, p = pcall(function() return frame:GetParent() end)
    if ok and p == cpf then phl.cuf[frame] = true; return true end
    return false
end
local function phlHook()
    if type(hooksecurefunc) ~= "function" then return end
    for _, fn in ipairs({ "CompactUnitFrame_UpdateSelectionHighlight", "CompactUnitFrame_UpdateReadyCheck" }) do
        if not phl.hooked[fn] and type(_G[fn]) == "function" then
            phl.hooked[fn] = true
            pcall(hooksecurefunc, fn, function(frame) if phlKnown(frame) then pcall(phlCuf, frame) end end)
        end
    end
    local hl = phlField(_G.GroupTargeting, "TargetHighlight")
    if hl and not phl.gtHooked and type(hl.HookScript) == "function" then
        phl.gtHooked = true
        pcall(hl.HookScript, hl, "OnShow", function(self) pcall(phlGt, self) end)
    end
end
function hub.phlApply()
    for _, fr in ipairs(hub.phlFrames()) do phl.cuf[fr] = true; phlCuf(fr) end
    for _, fr in ipairs(hub.phlPartyMembers()) do phl.pmf[fr] = true; phlPmf(fr) end
    phlHook()
    phlGt()
end
pcall(hub.phlApply)                -- at load too: the buttons known to the hook before the first tap
-- hub17: one switch column of the row "uisw"
function hub.swTap(col)
    WC.npWant = type(WC.npWant) == "table" and WC.npWant or {}
    if col == SW.PLAYER_SHOW or col == SW.PLAYER_HIDE then hm.g.player = (col == SW.PLAYER_HIDE); hub.hmApply()
    elseif col == SW.TARGET_SHOW or col == SW.TARGET_HIDE then hm.g.target = (col == SW.TARGET_HIDE); hub.hmApply()
    elseif col == SW.PARTY_SHOW or col == SW.PARTY_HIDE then hm.g.party = (col == SW.PARTY_HIDE); hub.hmApply()
    elseif col == SW.NP_OFF or col == SW.NP_ON then WC.npWant.np = (col == SW.NP_ON)
    elseif col == SW.PRD_OFF or col == SW.PRD_ON then WC.npWant.prd = (col == SW.PRD_ON); hub.hmApply()      -- hub33: the pet frame follows
    elseif col == SW.PET_OFF or col == SW.PET_ON then WC.npWant.pet = (col == SW.PET_ON); hub.hmApply()      -- hub33: the pet's strip
    elseif col == SW.WM_OFF or col == SW.WM_ON then WC.npWant.wm = (col == SW.WM_ON)
    elseif col == SW.ATK_OFF or col == SW.ATK_ON then hubAtk.on = (col == SW.ATK_ON)
    elseif col == SW.SHOT_OFF or col == SW.SHOT_ON then shotSet(col == SW.SHOT_ON)
    elseif col == SW.SHOTF_OFF or col == SW.SHOTF_ON then
        -- hub28: "In combat" on / off; on: the option follows the fight from now (0 at once out of one)
        hubAtk.shotFight = (col == SW.SHOTF_ON)
        if hubAtk.shotFight and not InCombatLockdown() then shotFightSync(true) end     -- hub30: on by default
    elseif col == SW.UFP_OFF or col == SW.UFP_ON or col == SW.UFT_OFF or col == SW.UFT_ON then
        -- hub26: our own frames on / off; the game's of that group follow (hidden while ours show)
        if type(WC.uf) == "table" and type(WC.uf.set) == "function" then
            if col == SW.UFP_OFF or col == SW.UFP_ON then WC.uf.set("party", col == SW.UFP_ON) else WC.uf.set("target", col == SW.UFT_ON) end
            WC.uf.chosen = WC.uf.chosen or {}
            WC.uf.chosen[(col == SW.UFP_OFF or col == SW.UFP_ON) and "party" or "target"] = true
        end
        hub.hmApply()
    elseif col == SW.UFTOT_OFF or col == SW.UFTOT_ON then
        -- uf8: the target bar's target of target on / off (off by default)
        if type(WC.uf) == "table" and type(WC.uf.set) == "function" then
            WC.uf.set("tot", col == SW.UFTOT_ON)
            WC.uf.chosen = WC.uf.chosen or {}
            WC.uf.chosen.tot = true
        end
    elseif col == SW.UFHPP_OFF or col == SW.UFHPP_ON or col == SW.UFHPT_OFF or col == SW.UFHPT_ON then
        -- uf11: the target bar's health text (percent / total)
        if type(WC.uf) == "table" and type(WC.uf.set) == "function" then
            local part = (col == SW.UFHPP_OFF or col == SW.UFHPP_ON) and "hpp" or "hpt"
            WC.uf.set(part, col == SW.UFHPP_ON or col == SW.UFHPT_ON)
            WC.uf.chosen = WC.uf.chosen or {}
            WC.uf.chosen[part] = true
        end
    elseif col == SW.PS_SHOW or col == SW.PS_HIDE then
        hub.psSet(col == SW.PS_HIDE)
    elseif col == SW.NBAR_OFF or col == SW.NBAR_ON then
        -- hub45: the Nintendo bar on / off (alpha only on the stock bar; our own plain frames: allowed in a fight)
        if type(WC.nbarSet) ~= "function" then return false end
        pcall(WC.nbarSet, col == SW.NBAR_ON)
        hub.nbarChosen = true
    elseif col == SW.SRES_OFF or col == SW.SRES_ON then
        -- hub47: Smart Res on / off (PadMap re-arms its cells out of combat; in a fight at its end)
        WC.smartRes = (col == SW.SRES_ON)
        if type(WC.smartResSet) == "function" then pcall(WC.smartResSet, WC.smartRes) end
    elseif col == SW.NPF_OFF or col == SW.NPF_ON then
        -- hub52: friendly plates on / off (Trail ag10 writes the options only out of a fight, at its own step)
        local live = WC.live
        if not (type(live) == "table" and type(live.friendsSet) == "function") then return false end
        pcall(live.friendsSet, col == SW.NPF_ON)
    elseif col == SW.PMODE_OFF or col == SW.PMODE_ON then
        -- hub25: Party mode allowed (PadMap's PM.allowed); turned off, PadMap ends a Party mode that is on (out of combat)
        WC.partyOk = (col == SW.PMODE_ON)
        if type(WC.partyAllow) == "function" then pcall(WC.partyAllow, WC.partyOk) end
        -- hub34: the combat log is retired (PadMap m129): nothing to start or stop here any more
    else return false end
    return true
end
hub.hmSet = hmSet               -- for the harness
-- hub31: Polestar's top-level frames (every global frame named Polestar..., parented to UIParent or nothing), alpha 0 while hidden.
-- hub36: THE HIDE STICKS (the user, 2026-11-11, with the switch on: "The polestar window randomly reappears a lot"). Polestar 0.2.5
-- gives its windows their alpha back by itself, with no Show, so hub31's OnShow hook never saw it and only the 5 s look put the 0 back:
--   - every fight's start and end: PLAYER_REGEN_DISABLED / _ENABLED -> GF.ApplyAlpha(true) (UI/GuideFrame.lua:2528-2540), a fade of
--     PolestarGuideFrame from its alpha (our 0) to ui.opacity (GuideFrame.lua:1649-1653) through Anim.To -> o:SetAlpha each frame
--     (Theme/Anim.lua:35, :70-80); a setting change too (ui.opacity / ui.combat / ui: GuideFrame.lua:1725, :1738, :1948);
--   - the fade-ins of its other windows as they show: the rare toast (Rares/Toast.lua:187), the transit banner (Nav/Alerts.lua:162),
--     the menu (Theme/Widgets.lua:1185), Options / Picker (Widgets.lua:2214), Report / RouteChoice / Copy's OnShow
--     (UI/Report.lua:464, UI/RouteChoice.lua:322, UI/Copy.lua:62), the arrow's own opacity (Nav/Arrow.lua:604);
--   - windows made the first time they are needed (the toast, the banner, the menu, Copy, Report, RouteChoice, Welcome, the pad
--     hints / ring), not there at our look: up to 5 s on screen;
--   - the pad hints and ring re-parented into a window (UI/Gamepad.lua:1501, :1511) dropped out of the look, so the switch's Off
--     never gave them their alpha back.
-- Now: a secure post-hook on each frame's own SetAlpha (Anim calls o:SetAlpha, so the instance hook sees every step) puts the 0 back
-- in the same frame and keeps the alpha Polestar asked for (given back at Off); OnShow as before; Polestar's known names looked up
-- every 0.25 s while hidden (cheap: a name each), and the full look every 5 s for any other; Off gives back every frame ever touched,
-- re-parented or not, and the hooks pass everything through. Alpha only: nothing of Polestar's code, settings, Show / Hide or parents.
-- A protected frame (the QoL secure buttons) gets no SetAlpha hook (none of Polestar's code fades them); the 0.25 s look keeps it 0.
hub.ps = { hidden = nil, hooked = {}, touched = {}, want = {}, busy = false,
           NAMES = { "PolestarGuideFrame", "PolestarNavArrow", "PolestarTransitAlert", "PolestarRareToast", "PolestarMenu",
                     "PolestarCopy", "PolestarPadHints", "PolestarPadRing", "PolestarReport", "PolestarRouteChoice", "PolestarWelcome",
                     "PolestarOptions", "PolestarPicker", "PolestarFlightTimer", "PolestarInstanceTracker", "PolestarQuestItemButton",
                     "PolestarHearthButton", "PolestarTargetButton", "PolestarTravelButton", "PolestarStepButton",
                     "PolestarTargetAnchor" } }                -- hub83: the target list's mark
function hub.psTop(fr)
    if type(fr) ~= "table" or type(fr.GetObjectType) ~= "function" or type(fr.SetAlpha) ~= "function" then return false end
    local okP, parent = pcall(fr.GetParent, fr)
    return okP and (parent == nil or parent == UIParent)
end
-- fb1 (fix/addon-frame-budget) NO WALK OF _G ON A TIMER: the 5 s look walked every global (tens of thousands of names) for a
-- "Polestar..." frame. The top-level frames are now KNOWN (hub.ps.list): one walk when the switch first hides (or after a Polestar
-- add-on loads: ADDON_LOADED marks the list unwalked), and every frame made later with a Polestar name is added as it is made (a
-- secure post-hook on CreateFrame: its name only, nothing else of the call). The 5 s look hides what is known.
hub.ps.list, hub.ps.walked = {}, false
function hub.psAdd(name, fr)
    if type(name) == "string" and name:sub(1, 8) == "Polestar" and hub.psTop(fr) then hub.ps.list[fr] = name end
end
function hub.psFrames()
    local P = hub.ps
    if not P.walked then
        P.walked = true
        for name, fr in pairs(_G) do hub.psAdd(name, fr) end
    end
    local out = {}
    for fr, name in pairs(P.list) do
        if hub.psTop(fr) then out[#out + 1] = { name, fr } end            -- re-parented since: out of the list's look (hub36's rule)
    end
    return out
end
if type(hooksecurefunc) == "function" then
    pcall(hooksecurefunc, "CreateFrame", function(_, name)
        if type(name) == "string" and name:sub(1, 8) == "Polestar" then pcall(hub.psAdd, name, rawget(_G, name)) end
    end)
end
function hub.psZero(fr)
    local P = hub.ps
    P.busy = true
    pcall(fr.SetAlpha, fr, 0)
    P.busy = false
end
function hub.psHook(fr)
    local P = hub.ps
    if P.hooked[fr] then return end
    P.hooked[fr] = true
    local okA, a0 = pcall(fr.GetAlpha, fr)
    P.want[fr] = (okA and type(a0) == "number" and a0 > 0.01) and a0 or 1
    if type(fr.HookScript) == "function" then
        pcall(fr.HookScript, fr, "OnShow", function(self) if hub.psHid() then hub.psZero(self); pcall(hub.psMouseTree, self) end end)
    end
    local okPr, prot = pcall(function() return fr.IsProtected and fr:IsProtected() end)
    if okPr and not prot then
        pcall(hooksecurefunc, fr, "SetAlpha", function(self, a)
            local Q = hub.ps
            if Q.busy then return end
            if type(a) == "number" then Q.want[self] = a end
            if hub.psHid() then hub.psZero(self) end
        end)
    end
end
function hub.psHide(fr)
    local P = hub.ps
    hub.psHook(fr)
    P.touched[fr] = true
    local ok, a = pcall(fr.GetAlpha, fr)
    if not ok or type(a) ~= "number" or a > 0.01 then hub.psZero(fr) end
end
-- hub81 A HIDDEN POLESTAR'S 3D FACES HIDDEN TOO (the user on test 1545, 2026-11-29, Polestar 0.4.3.1: "Theres a head floating on my top
-- screen from my polestar tracked quest"). Polestar 0.4's target list (QoL/Buttons.lua newRow, :2986: PolestarTargetRow1.., secure
-- buttons on UIParent, shown with qol.targetButton for the tracked step's mobs and NPCs) puts each name's creature in a PlayerModel
-- (buildRow, :2851, SetCreature + SetPortraitZoom: a head). hub31 kept the row at alpha 0, but a 3D model draws past its parent's
-- alpha, so the head alone floated on the top screen. Now every model frame (PlayerModel / Model / DressUpModel / CinematicModel /
-- TabardModel / ModelScene) under a hidden Polestar frame gets its OWN alpha 0: found by the 1 s look's walk (psMouseTree), hooked as
-- the other frames (its OnShow; its own SetAlpha when it is not protected), and kept 0 by the 0.25 s look (Polestar's own SetAlpha on
-- it: a greyed tile's 0.45, a lit one's 1, Buttons.lua:2272). A protected one is written only out of combat. Off gives each its own
-- alpha back (hub.ps.touched). Alpha only: never Show / Hide, nothing of Polestar's settings or saved data (qol.targetButton stays the
-- player's), no other add-on's models (only under a Polestar frame).
hub.ps.models = {}
hub.ps.MODEL = { PlayerModel = true, Model = true, DressUpModel = true, CinematicModel = true, TabardModel = true, ModelScene = true }
function hub.psIsModel(f)
    if type(f) ~= "table" or type(f.GetObjectType) ~= "function" then return false end
    local ok, t = pcall(f.GetObjectType, f)
    return ok and hub.ps.MODEL[t] == true
end
function hub.psModelZero(f)
    local ok, a = pcall(f.GetAlpha, f)
    if not ok or type(a) ~= "number" or a > 0.01 then hub.psZero(f) end
end
function hub.psModel(f)
    local P = hub.ps
    if not hub.psHid() then return false end
    local fight = type(InCombatLockdown) == "function" and InCombatLockdown() == true
    local okP, prot = pcall(function() return f.IsProtected and f:IsProtected() end)
    if okP and prot == true and fight then return false end
    P.models[f] = true
    if not P.touched[f] then hub.psHide(f) else hub.psModelZero(f) end
    return true
end
-- hub83 THE TARGET LIST NEVER POPS UP (the user, 2026-11-30, Polestar 0.4.3.1: "There is another polestar thing that sometimes pops up
-- with a list of my current objectives and then it resides. It looks like it was near the same place as those portraits"): the target
-- list (QoL/Buttons.lua: its rows PolestarTargetRow1.. :2986, each a step target's name and count, and its mark PolestarTargetAnchor
-- :3046, both on UIParent, so outside PolestarUIParent). A row is a secure button (no SetAlpha hook, hub36) that Polestar repaints at its
-- own opacity (paintLook -> applyAlpha, :2981 / :857; TL.paintLooks at every fight's start and end, a hover), and rows and mark are
-- made when first needed; neither name was in NAMES, so only the 5 s look put them back to 0: the list showed for up to 5 s and went.
-- Now the 0.25 s look keeps every row (by its number, up to TROWS) and the mark at 0 as it does NAMES' secure buttons since hub31 (alpha
-- only: SetAlpha is no protected call, so in a fight too, as for PolestarTargetButton / PolestarStepButton); their mouse stays hub72's
-- (a protected one only out of combat); Off gives each its alpha back (touched). Never Show / Hide, nothing of Polestar's settings.
hub.ps.TROWS = 40
local function psQuickOne(fr)
    local P = hub.ps
    if fr == nil then return end
    if P.touched[fr] then
        local ok, a = pcall(fr.GetAlpha, fr)
        if ok and type(a) == "number" and a > 0.01 then hub.psZero(fr) end
    elseif hub.psTop(fr) then
        hub.psHide(fr)
        pcall(hub.psMouseTree, fr)                    -- hub72: a window made since the last look (the welcome) lets touches through at once
    end
end
function hub.psQuick()
    local P = hub.ps
    if not hub.psHid() then return end
    for f in pairs(P.models) do pcall(hub.psModel, f) end     -- hub81: Polestar's own SetAlpha on a face, back to 0
    for _, name in ipairs(P.NAMES) do psQuickOne(_G[name]) end
    for i = 1, P.TROWS do                                       -- hub83: the target list's rows (made in order, 1..n)
        local fr = _G["PolestarTargetRow" .. i]
        if fr == nil then break end
        psQuickOne(fr)
    end
end
function hub.psApply()
    local P = hub.ps
    if hub.psHid() then
        for _, nf in ipairs(hub.psFrames()) do hub.psHide(nf[2]) end
        hub.psQuick()
        pcall(hub.psMouseAll)
    else
        for fr in pairs(P.touched) do
            P.busy = true
            pcall(fr.SetAlpha, fr, P.want[fr] or 1)
            P.busy = false
        end
        P.touched = {}
        P.models = {}                                    -- hub81: their alpha given back with the rest of touched
        pcall(hub.psMouseBack)
    end
end
-- hub72 HIDDEN POLESTAR IGNORES TOUCHES (the user, 2026-11-20: "Also make it ignore touches"): while the switch hides Polestar, every
-- hidden top-level Polestar frame AND every frame under it (the guide's rows, the welcome's buttons and hero, the arrow) takes no mouse
-- input - SetMouseClickEnabled / SetMouseMotionEnabled(false) where the client has them, else EnableMouse(false) - so a touch on the top
-- screen goes through to the world (an invisible window caught it before: hub13's note for alpha-only frames). Each frame's own input
-- is kept IN MEMORY ONLY (hub.ps.mouse[frame] = { c = click, mo = motion }) and given back exactly at Off; Polestar's own later calls
-- while hidden (its EnableMouse / SetMouse*Enabled, seen by instance post-hooks on unprotected frames) become the input given back, and
-- the frame is turned off again. A PROTECTED frame (the QoL secure buttons) is never hooked and never touched in a fight: it waits for
-- the 1 s look out of combat, both ways (an Off in a fight leaves it owed in hub.ps.mouse until the fight ends). Frames Polestar shows or
-- builds later: their OnShow (the alpha hook's), the 0.25 s look (new named windows) and the 1 s look (every hidden frame's tree).
-- Nothing of Polestar's saved data, settings, Show / Hide or parents; the minimap button stays the Minimap switch's (not hidden here).
hub.ps.mouse, hub.ps.mHooked, hub.ps.mBusy, hub.ps.MAX_WALK = {}, {}, false, 4000
local function psProt(fr)
    local ok, p = pcall(function() return fr.IsProtected and fr:IsProtected() end)
    return ok and p == true
end
local function psFight() return type(InCombatLockdown) == "function" and InCombatLockdown() == true end
local function psBool(fr, m)
    if type(fr[m]) ~= "function" then return nil end
    local ok, v = pcall(fr[m], fr)
    if not ok or v == nil then return nil end
    return v == true
end
-- the frame's input now: click, motion (a client without the split getters: IsMouseEnabled for both)
function hub.psMouseNow(fr)
    local c, mo = psBool(fr, "IsMouseClickEnabled"), psBool(fr, "IsMouseMotionEnabled")
    if c == nil or mo == nil then
        local m = psBool(fr, "IsMouseEnabled") == true
        if c == nil then c = m end
        if mo == nil then mo = m end
    end
    return c, mo
end
function hub.psMouseSet(fr, c, mo)
    local P = hub.ps
    P.mBusy = true
    if type(fr.SetMouseClickEnabled) == "function" and type(fr.SetMouseMotionEnabled) == "function" then
        pcall(fr.SetMouseClickEnabled, fr, c == true); pcall(fr.SetMouseMotionEnabled, fr, mo == true)
    elseif type(fr.EnableMouse) == "function" then
        pcall(fr.EnableMouse, fr, c == true or mo == true)
    end
    P.mBusy = false
end
function hub.psMouseHook(fr)
    local P = hub.ps
    if P.mHooked[fr] or psProt(fr) or type(hooksecurefunc) ~= "function" then return end
    P.mHooked[fr] = true
    local function after(self)
        local Q = hub.ps
        if Q.mBusy then return end
        local rec = Q.mouse[self]
        if not rec then return end
        rec.c, rec.mo = hub.psMouseNow(self)            -- Polestar's own word: the input given back at Off
        if hub.psHid() and (rec.c or rec.mo) then hub.psMouseSet(self, false, false) end
    end
    for _, m in ipairs({ "EnableMouse", "SetMouseClickEnabled", "SetMouseMotionEnabled" }) do
        if type(fr[m]) == "function" then pcall(hooksecurefunc, fr, m, after) end
    end
end
-- one frame off: its input kept (once), hooked, then off; a protected frame in a fight is left for the next look (false)
function hub.psMouseOff(fr)
    if type(fr) ~= "table" then return false end
    local P = hub.ps
    local rec = P.mouse[fr]
    local c, mo = hub.psMouseNow(fr)
    if rec then
        if not (c or mo) then return true end
        if psProt(fr) and psFight() then return false end
        rec.c, rec.mo = c, mo                           -- a protected frame Polestar turned back on (no hook): its newer word
        hub.psMouseSet(fr, false, false)
        return true
    end
    if psProt(fr) and psFight() then return false end
    P.mouse[fr] = { c = c, mo = mo }
    hub.psMouseHook(fr)
    if c or mo then hub.psMouseSet(fr, false, false) end
    return true
end
-- [fr] and every frame under it (GetChildren, depth first, each once, at most MAX_WALK); [seen] shared across one look
function hub.psMouseTree(fr, seen)
    if not hub.psHid() then return 0 end
    seen = seen or {}
    local stack, n = { fr }, 0
    while #stack > 0 and n < hub.ps.MAX_WALK do
        local f = table.remove(stack)
        if type(f) == "table" and not seen[f] then
            seen[f] = true; n = n + 1
            hub.psMouseOff(f)
            if hub.psIsModel(f) then hub.psModel(f) end     -- hub81: a 3D face draws past its parent's alpha
            if type(f.GetChildren) == "function" then
                local ok, kids = pcall(function() return { f:GetChildren() } end)
                if ok and type(kids) == "table" then for _, k in ipairs(kids) do stack[#stack + 1] = k end end
            end
        end
    end
    return n
end
-- every hidden top-level frame's tree (the re-parented pad hints are in hub.ps.touched too)
function hub.psMouseAll()
    local P = hub.ps
    if not hub.psHid() then return end
    local seen = {}
    for fr in pairs(P.touched) do hub.psMouseTree(fr, seen) end
end
-- fb1: the 1 s look walks the hidden frames' trees a slice at a time (MOUSE_SLICE frames a tick, resumed at the next), not up to
-- MAX_WALK frames in one; a frame Polestar shows is still caught at once (its OnShow hook), a new row within a few ticks
hub.ps.MOUSE_SLICE = 300
function hub.psMouseSlice()
    local P = hub.ps
    if not hub.psHid() then P.mq = nil; return end
    local q = P.mq
    if not q or #q.stack == 0 then
        q = { stack = {}, seen = {}, n = 0 }
        for fr in pairs(P.touched) do q.stack[#q.stack + 1] = fr end
        P.mq = q
    end
    local done = 0
    while #q.stack > 0 and done < P.MOUSE_SLICE and q.n < P.MAX_WALK do
        local f = table.remove(q.stack)
        if type(f) == "table" and not q.seen[f] then
            q.seen[f] = true; q.n = q.n + 1; done = done + 1
            hub.psMouseOff(f)
            if hub.psIsModel(f) then hub.psModel(f) end
            if type(f.GetChildren) == "function" then
                local ok, kids = pcall(function() return { f:GetChildren() } end)
                if ok and type(kids) == "table" then for _, k in ipairs(kids) do q.stack[#q.stack + 1] = k end end
            end
        end
    end
    if q.n >= P.MAX_WALK then q.stack = {} end
end
-- fb1: Polestar's OWN hide holds (hub92: we hid it, and it says it is hidden): its layer is hidden, so the backup's heavy looks (the
-- 5 s hide pass, the 1 s mouse walk) wait; the 0.25 s look (named frames outside the layer: the arrow, the secure buttons, the target
-- list) and every OnShow / SetAlpha hook go on as before
function hub.psOwnHolds()
    local P = hub.psApi and hub.psApi()
    if not P or hub.psOwnRec() ~= true then return false end
    local ok, h = pcall(P.Hidden)
    return ok and h == true
end
-- Off: each frame's own input back; a protected one in a fight stays owed (kept in hub.ps.mouse) for the 1 s look after the fight
function hub.psMouseBack()
    local P = hub.ps
    if hub.psHid() then return end
    local fight = psFight()
    for fr, rec in pairs(P.mouse) do
        if not (fight and psProt(fr)) then
            hub.psMouseSet(fr, rec.c, rec.mo)
            P.mouse[fr] = nil
        end
    end
end
function hub.psMouseTick()
    if hub.psHid() then
        if not hub.psOwnHolds() then hub.psMouseSlice() end           -- fb1: a slice a tick; none while Polestar's own hide holds
    elseif next(hub.ps.mouse) ~= nil then hub.psMouseBack() end
end
function hub.psSet(hide)
    hub.ps.hidden = hide == true
    hub.psApply()
    pcall(hub.psOwnSync)                                 -- hub92: Polestar's own Hide with it (out of combat)
end
-- hub97 A GUIDE ADD-ON STEPS POLESTAR ASIDE (feat/levelsmith; PR 668, LevelSmith's author: while a guided profession window is open,
-- LevelSmith's panel takes the place where Polestar's guide window sits). THE PUBLIC HOOK for other add-ons:
--     WC.guideStepAside(owner, on)   owner = the asking add-on's name (a string); on = true hides, false gives it back
--     WC.guideStepAside(owner)       -> true while that owner's ask holds
-- Polestar's top-screen windows are hidden while ANY owner asks, by the same alpha code as the player's hide switch (hub31): alpha
-- and mouse only, this session only, nothing of Polestar's code, settings or saved data. It NEVER touches the player's own switch
-- (hub.ps.hidden: the app's Settings tile and its "ps" flag) and NEVER Polestar's own SetHidden (hub92: that is saved in Polestar's
-- file, so only the player's switch may use it). When the last owner gives it back, Polestar shows again unless the player's switch
-- hides it. hub.psSet / hub.ps stay internal (an add-on calling them changes the player's own setting); older LevelSmith bridges that
-- call hub.psSet keep working as before until they move to this hook.
hub.ps.guest = {}
function hub.psHid()
    return hub.ps.hidden == true or next(hub.ps.guest) ~= nil
end
function WC.guideStepAside(owner, on)
    if type(owner) ~= "string" or owner == "" or #owner > 64 then return false end
    if on == nil then return hub.ps.guest[owner] == true end
    local was = hub.psHid()
    if on == true then hub.ps.guest[owner] = true else hub.ps.guest[owner] = nil end
    if hub.psHid() ~= was then pcall(hub.psApply) end
    return true
end
-- hub92 POLESTAR'S OWN HIDE (the user, 2026-12-02, Polestar 0.4.3.1: "those same polestar pop ups come back for like half a second when
-- killing a quest objectives. is there a way for us to just disable that setting or something instead of fighting with hiding it?";
-- the pick: "Use Polestar's own Hide"). The flash: the target list (QoL/Buttons.lua: PolestarTargetRow1.., secure buttons on UIParent)
-- repaints on QUEST_LOG_UPDATE (:3880) at its own alpha and stayed until hub83's 0.25 s look. Polestar 0.4 has a hide of its own
-- (Core/Init.lua:480-600; the global Polestar is its ns, :11): Polestar.SetHidden(on) (:562), Polestar.Hidden() (:510), per character
-- in PolestarCharDB.hidden (:567), the same switch as its minimap button and /polestar hide. While it holds, its layer PolestarUIParent
-- is hidden (:504, :541), its sounds are silent (:594-601) and ns.GuideShown() is false (:1298), so the target list and the secure
-- buttons never fill (Buttons.lua:3629, :3643); its Engine runs on (our Polestar tab reads only Engine / Guides / Nav: WowCompanion/
-- Map.lua's pguide / pgstep / pnav / pskip never ask GuideShown or a target row).
--   ON: when Polestar has SetHidden, Polestar.SetHidden(true), pcall'd, OUT OF COMBAT only (a fight waits for PLAYER_REGEN_ENABLED;
--   the alpha code above covers until then), and only when Polestar is not already hidden: a hide the player made stays THEIRS (never
--   recorded, never undone by us). That we hid it is kept in OUR per-character saved data, WowCompanionDB.psOwnHide[name-realm] = true.
--   OFF: SetHidden(false) only when the record says we hid it, then the record goes; the player's own hide stays.
--   THE PLAYER UNHIDES while our switch is on (its minimap button, /polestar, any non-quiet /polestar command: Init.lua:1580): no fight.
--   POLESTAR_HIDDEN(false) (heard through Polestar.On, its message bus, :730 / :569; a missed one is seen by the 1 s look) turns the
--   record into "no": Polestar's own hide is not used again for this character until our switch is turned off (an explicit Off tap,
--   /wcui reset, the app's Reset), and the alpha code does the job as before. A /reload keeps "no" (it is the player's word).
--   KEPT as the backup (unchanged): the alpha / mouse code and its 0.25 s look - an older Polestar with no SetHidden (0.2.5 on the PC),
--   the arrow when the player has "Keep the arrow when hidden" (Polestar.HideKeepsArrow, :511; the arrow is on UIParent, outside the
--   layer), frames outside the layer (the secure buttons until Polestar's own refresh after GUIDE_SHOWN, Buttons.lua:3933).
--   LEAVE NO TRACE: Polestar's hidden is saved in ITS file, so the hide we made is handed back at PLAYER_LOGOUT (a /reload too: the
--   app's restore tap puts it back, as the alpha switch always worked: session only, hub64 / hub67), at the switch's Off, at /wcui
--   reset and at the app's Reset (Layouts / Everything, WC.dsfReset). A logout in a fight keeps the record and the next login hands
--   it back (out of combat) unless our switch is on again by then. Every Polestar call pcall'd; no CVar, binding or macro written.
hub.ps.own = { q = false, busy = false, heard = false, resetHooked = false }
function hub.psApi()
    local P = rawget(_G, "Polestar")
    if type(P) == "table" and type(P.SetHidden) == "function" and type(P.Hidden) == "function" then return P end
    return nil
end
function hub.psKey()                                     -- name-realm, nil until the realm is known (hub72's rule)
    if type(WC.charKey) == "function" then
        local ok, k = pcall(WC.charKey)
        return (ok and type(k) == "string" and k ~= "") and k or nil
    end
    local ok, k = pcall(function()
        local n, r = UnitName("player"), GetRealmName()
        if type(n) == "string" and type(r) == "string" and n:find("%S") and r:find("%S") and r ~= "?" and r ~= "_" then return n .. "-" .. r end
    end)
    return ok and k or nil
end
-- this character's record: true = we hid Polestar, "no" = the player showed it while our switch was on, nil = nothing
function hub.psOwnRec()
    local k = hub.psKey()
    local t = type(WowCompanionDB) == "table" and WowCompanionDB.psOwnHide or nil
    if not k or type(t) ~= "table" then return nil end
    local v = t[k]
    return (v == true or v == "no") and v or nil
end
function hub.psOwnPut(v)
    local k = hub.psKey()
    if not k then return false end
    if v == nil then
        local t = type(WowCompanionDB) == "table" and WowCompanionDB.psOwnHide or nil
        if type(t) == "table" then
            t[k] = nil
            if next(t) == nil then WowCompanionDB.psOwnHide = nil end
        end
        return true
    end
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
    if type(WowCompanionDB.psOwnHide) ~= "table" then WowCompanionDB.psOwnHide = {} end
    WowCompanionDB.psOwnHide[k] = v
    return true
end
function hub.psOwnCall(P, on)
    local O = hub.ps.own
    O.busy = true
    local ok = pcall(P.SetHidden, on)
    O.busy = false
    local okH, now = pcall(P.Hidden)
    return ok and okH and (now == true) == on
end
-- the player's own Show / Hide (Polestar's POLESTAR_HIDDEN, not one of our calls)
function hub.psOwnHeard(on)
    local O = hub.ps.own
    if O.busy or on ~= false or not hub.ps.hidden then return end
    hub.psOwnPut("no")                                   -- shown by the player while our switch is on: theirs, no fight
end
function hub.psOwnListen(P)
    local O = hub.ps.own
    if O.heard or type(P.On) ~= "function" then return end
    if pcall(P.On, "POLESTAR_HIDDEN", function(on) pcall(hub.psOwnHeard, on) end) then O.heard = true end
end
-- our switch and Polestar's own hide brought in line; a fight waits (true = done or nothing to do)
function hub.psOwnSync()
    local O = hub.ps.own
    local P = hub.psApi()
    if not P then return true end                        -- not loaded, or an older Polestar (0.2.5): the alpha code alone
    pcall(hub.psOwnListen, P)
    local rec = hub.psOwnRec()
    if hub.ps.hidden ~= true and rec == nil then O.q = false; return true end
    if psFight() then O.q = true; return false end
    O.q = false
    local okH, isHid = pcall(P.Hidden)
    isHid = okH and isHid == true
    if hub.ps.hidden == true then
        if rec == "no" then return true end
        if rec == true then
            if not isHid then hub.psOwnPut("no") end     -- shown by the player and the message missed: theirs
            return true
        end
        if isHid then return true end                    -- the player's own hide: left as theirs, never recorded
        if not hub.psOwnPut(true) then return true end   -- no key yet (the realm): the next look
        if not hub.psOwnCall(P, true) then hub.psOwnPut(nil) end
        return true
    end
    -- the switch is off (false) or not told yet this session (nil): a hide of ours handed back
    if rec == true then
        if isHid then hub.psOwnCall(P, false) end
        hub.psOwnPut(nil)
    elseif rec == "no" and hub.ps.hidden == false then
        hub.psOwnPut(nil)                                -- an explicit Off: the next On may use Polestar's own hide again
    end
    return true
end
-- the switch off and everything of ours handed back (/wcui reset, the app's Reset): [all] = every character's "no" forgotten too
function hub.psOwnReset(all)
    hub.psSet(false)
    if all and type(WowCompanionDB) == "table" and type(WowCompanionDB.psOwnHide) == "table" then
        local t = WowCompanionDB.psOwnHide
        for k, v in pairs(t) do if v == "no" then t[k] = nil end end      -- (another character's true: its next login hands it back)
        if next(t) == nil then WowCompanionDB.psOwnHide = nil end
    end
end
-- the app's Reset (PadMap m175's WC.dsfReset): Layouts (code 1) or Everything (3) forgets the switches, so ours goes off too; a
-- refusal in a fight changes nothing (PadMap refuses it there)
function hub.psOwnResetHook()
    local O = hub.ps.own
    if O.resetHooked or type(WC.dsfReset) ~= "function" or type(hooksecurefunc) ~= "function" then return end
    if pcall(hooksecurefunc, WC, "dsfReset", function(col)
        if type(col) ~= "number" or col < 20 or col > 27 or psFight() then return end
        local code = (col - 20) % 4
        if code == 1 or code == 3 then pcall(hub.psOwnReset, col >= 24) end
    end) then O.resetHooked = true end
end
do
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_LOGIN", "PLAYER_REGEN_ENABLED", "PLAYER_LOGOUT", "ADDON_LOADED" }) do pcall(function() ev:RegisterEvent(e) end) end
    ev:SetScript("OnEvent", function(_, e, a1)
        if e == "ADDON_LOADED" then                                   -- fb1: a Polestar add-on loaded: its frames looked for once more
            if type(a1) == "string" and a1:sub(1, 8) == "Polestar" then hub.ps.walked = false end
        elseif e == "PLAYER_LOGIN" then pcall(hub.psOwnResetHook)
        elseif e == "PLAYER_REGEN_ENABLED" then pcall(hub.psOwnSync)
        elseif e == "PLAYER_LOGOUT" then
            -- the hide we made handed back before Polestar's file is written (a fight: kept for the next login)
            pcall(function()
                local P = hub.psApi()
                if not P or hub.psOwnRec() ~= true or psFight() then return end
                local okH, isHid = pcall(P.Hidden)
                if okH and isHid == true then hub.psOwnCall(P, false) end
                hub.psOwnPut(nil)
            end)
        end
    end)
end
if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
    C_Timer.NewTicker(5, function() if hub.psHid() and not hub.psOwnHolds() then pcall(hub.psApply) end end)   -- fb1
    C_Timer.NewTicker(0.25, function() if hub.psHid() then pcall(hub.psQuick) end end)
    C_Timer.NewTicker(1, function() pcall(hub.psMouseTick); pcall(hub.psOwnSync) end)          -- hub72; hub92: Polestar's own hide
end
-- hub98 LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN (feat/levelsmith-hide; the user, 2026-12-10, after test 1644: "Level smith opens a
-- window on the top screen. it should not do that it should be hidden and integrated into a tab on the bottom screen."; the pick: "Hide
-- it + a Guide tab"). LevelSmith (an optional third-party add-on the player installs from Settings > Add-ons) docks its panel beside the
-- game's profession window; on the Thor its guide now lives in the Professions room's Guide tab (the bridge's "lsguide" document).
--   WHICH WINDOWS (LevelSmith 1.13.0): the ones that come up ON THEIR OWN - LevelSmithFrame (UI.lua: the panel, shown by every refresh
--   while a profession window is open, or always in its "float" layout), LevelSmithArrow (Nav.lua: its trainer arrow, made at the first
--   "Go there" / /ls go) and LevelSmithWelcome (Welcome.lua: the first-run tour and each version's news, popped after the panel shows).
--   The windows the player opens with LevelSmith's own commands (/ls settings, /ls advice, /ls plan, /ls shop: LevelSmithSettings,
--   LevelSmithOptionsFrame, LevelSmithPlannerFrame, LevelSmithShopFrame) are left alone.
--   HOW: each of the three gets an OnShow hook (HookScript, added the moment the frame exists: at load, ADDON_LOADED, PLAYER_LOGIN,
--   after every /ls command and LevelSmith key binding, LevelSmith's own refresh callback, and a light look every TICK_S until all three
--   are hooked) that hides it again in the same frame it was shown, so it is never drawn. LevelSmith's code, its refresh and its
--   public API (the bridge's "lsguide" keeps flowing) run as before; only Hide is called. LevelSmith has no setting that keeps its panel
--   closed for a session (its "hidden" switch is saved, and opening a profession window turns it back off), so no setting is used.
--   LEAVE NO TRACE: nothing of ours is saved. Hiding the welcome card makes LevelSmith count it as seen (its OnHide writes welcomed /
--   newsSeen into LevelSmithDB); those two values are put back exactly as they were right after our Hide, so a session without DS
--   Forever still shows the tour. No CVar, binding or macro is written; nothing protected is touched.
--   POLESTAR: LevelSmith: DS Forever (its bridge) hides Polestar while the panel is docked in Polestar's place (it asks
--   LevelSmithAPI.WindowOpen). With the panel hidden that would hide Polestar for nothing, so while this holds the bridge is told no
--   window is open: LevelSmithAPI.WindowOpen is wrapped for this session (only the bridge reads it; LevelSmith itself never does) and
--   the original is put back when the hide is turned off.
do
    local LSH = { on = true, TICK_S = 0.75, hooked = {}, hid = 0, wo = nil, cbAdded = false, cmdHooked = false, bindHooked = false }
    hub.ls = LSH
    LSH.NAMES = { "LevelSmithFrame", "LevelSmithArrow", "LevelSmithWelcome" }
    local function frame(n)
        local f = rawget(_G, n)
        if type(f) == "table" and type(f.Hide) == "function" and type(f.IsShown) == "function" then return f end
    end
    -- the welcome card's "seen" marks, as they were before our Hide (LevelSmith's OnHide writes them)
    local function hideKeep(f, n)
        if n ~= "LevelSmithWelcome" then pcall(f.Hide, f); return end
        local db = rawget(_G, "LevelSmithDB")
        local w, s
        if type(db) == "table" then w, s = db.welcomed, db.newsSeen end
        pcall(f.Hide, f)
        db = rawget(_G, "LevelSmithDB")
        if type(db) == "table" then db.welcomed = w; db.newsSeen = s end
    end
    function LSH.hide(f, n)
        if not LSH.on then return end
        local ok, shown = pcall(f.IsShown, f)
        if not ok or not shown then return end
        LSH.hid = LSH.hid + 1
        hideKeep(f, n)
    end
    function LSH.wrapApi()
        local api = rawget(_G, "LevelSmithAPI")
        if type(api) ~= "table" or LSH.wo ~= nil or type(api.WindowOpen) ~= "function" then return end
        local orig = api.WindowOpen
        LSH.wo = orig
        LSH.api = api
        api.WindowOpen = function(...)
            if LSH.on then return false end
            return orig(...)
        end
    end
    function LSH.unwrapApi()
        if LSH.api and LSH.wo then LSH.api.WindowOpen = LSH.wo end
        LSH.api, LSH.wo = nil, nil
    end
    -- every frame that exists hooked once; a shown one hidden now. True when all three are hooked
    function LSH.check()
        if not rawget(_G, "LevelSmithAPI") and not frame("LevelSmithFrame") then return false end
        local all = true
        for _, n in ipairs(LSH.NAMES) do
            local f = frame(n)
            if f then
                if not LSH.hooked[n] and type(f.HookScript) == "function" then
                    LSH.hooked[n] = pcall(f.HookScript, f, "OnShow", function(self) pcall(LSH.hide, self, n) end) and true or nil
                end
                LSH.hide(f, n)
            end
            if not LSH.hooked[n] then all = false end
        end
        if LSH.on then LSH.wrapApi() end
        local api = rawget(_G, "LevelSmithAPI")
        if not LSH.cbAdded and type(api) == "table" and type(api.RegisterCallback) == "function" then
            LSH.cbAdded = pcall(api.RegisterCallback, function() pcall(LSH.check) end) and true or false
        end
        if type(hooksecurefunc) == "function" then
            if not LSH.cmdHooked and type(SlashCmdList) == "table" and type(SlashCmdList.LEVELSMITH) == "function" then
                LSH.cmdHooked = pcall(hooksecurefunc, SlashCmdList, "LEVELSMITH", function() pcall(LSH.check) end) and true or false
            end
            if not LSH.bindHooked and type(rawget(_G, "LevelSmith_Binding")) == "function" then
                LSH.bindHooked = pcall(hooksecurefunc, "LevelSmith_Binding", function() pcall(LSH.check) end) and true or false
            end
        end
        return all
    end
    -- the hide on (the default) or off: off gives the bridge its WindowOpen back and lets LevelSmith draw again at its next refresh
    function LSH.set(on)
        LSH.on = on ~= false
        if LSH.on then pcall(LSH.check) return end
        LSH.unwrapApi()
        local api = rawget(_G, "LevelSmithAPI")
        if type(api) == "table" and type(api.Refresh) == "function" then pcall(api.Refresh) end
    end
    function LSH.tick()
        if not LSH.on or LSH.done then return end
        local ok, all = pcall(LSH.check)
        if ok and all then LSH.done = true end
    end
    pcall(LSH.check)
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "ADDON_LOADED", "PLAYER_LOGIN" }) do pcall(function() ev:RegisterEvent(e) end) end
    ev:SetScript("OnEvent", function() if LSH.on then pcall(LSH.check) end end)
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(LSH.TICK_S, function() pcall(LSH.tick) end)
    end
end
local function hmCheck()
    for _, name in ipairs(HUD_FRAMES) do
        local fr = groupHidden(name) and riderFrame(name)
        if fr then
            hmHook(name, fr)
            local ok, a = pcall(fr.GetAlpha, fr)
            if ok and type(a) == "number" and a > 0.01 then hm.fix = hm.fix + 1; hmZero(fr) end
        end
    end
    pcall(hub.phlApply)            -- hub53 (review): a party frame or group-targeting box the game made after the last apply
end
-- hub15 HUD MODE'S BAR HEIGHT (tracking / Interact: the personal resource bar HUD mode shows, Trail.lua's WC.prd; the user: "Yes, add a
-- slider", per character): Interact's bar owns its place (WC.prd.y, its steps, kept in WowCompanionDB.prdY); the row's last spare columns
-- only pass the app's step on: HUD_LOWER one step down, HUD_HIGHER one up, HUD_HDEF back to the default (WC.prd.nudge(-1 / 1 / 0)). The
-- hub document says where it is (`prd`), and the app steps until that matches the player's choice.
local HUD_LOWER, HUD_HIGHER, HUD_HDEF = 36, 37, 38
-- hub16 (test50, the user: "can we add some scaling settings so that I can tweak it"): the row's LAST column selects which of the bar's
-- settings the step columns move (height -> width -> scale; Interact's WC.prd.select, back to the height 4 s after the last tap)
local HUD_SEL = 39
local function prdDoc()
    local p = WC.prd
    if type(p) ~= "table" then return nil end
    return { y = tonumber(p.y), on = p.on and true or nil, min = tonumber(p.min), max = tonumber(p.max), step = tonumber(p.step),
             def = tonumber(p.def),
             -- hub16: the width and the scale, their ranges, and which one the step columns move now
             w = tonumber(p.wd), wmin = tonumber(p.W_MIN), wmax = tonumber(p.W_MAX), wstep = tonumber(p.W_STEP), wdef = tonumber(p.W_DEF),
             s = tonumber(p.sc), smin = tonumber(p.S_MIN), smax = tonumber(p.S_MAX), sstep = tonumber(p.S_STEP), sdef = tonumber(p.S_DEF),
             sel = type(p.sel) == "string" and p.sel or nil,
             -- hub55: the layout owns the height and the scale (Trail prd18): the app's tap loop leaves them alone
             lay = p.layOwns == true or nil }
end

local function hmDoc()
    local have = {}
    for _, name in ipairs(HUD_FRAMES) do if riderFrame(name) then have[#have + 1] = name end end
    return { hidden = hm.hidden, have = #have > 0 and have or nil, fix = hm.fix > 0 and hm.fix or nil }
end
-- hub26: our own frames' switch as it stands: true / false (never nil while the module is loaded: nil reads as "no switch", hub24's lesson)
function hub.ufFlag(part)
    if type(WC.uf) ~= "table" then return nil end
    return WC.uf[part] == true
end
-- hub45: the Nintendo bar's switch: true / false, nil only without an ActionBar.lua that has it (hub24's lesson: never "x and false or nil")
function hub.nbarFlag()
    if type(WC.nbarSet) ~= "function" then return nil end
    return WC.nbarOn == true
end
-- hub17: the switches as they stand (each: what it does NOW, the bundle's answer where the switch was never set), the row's name
-- hub52: Trail ag10's friendly plates switch: true / false, nil = a Trail.lua without it
function hub.npfFlag()
    local live = WC.live
    if not (type(live) == "table" and type(live.friendsSet) == "function") then return nil end
    return live.FRIENDS_ON == true
end
local function swDoc()
    local np = type(WC.npWant) == "table" and WC.npWant or {}
    local function either(v, b) if v == nil then return b == true end return v == true end
    -- hub24: "x and false or nil" is nil - the switch read as absent while off (the user: "QOL is missing the target based combat start")
    local atkv = nil
    if type(WC.atkCell) == "table" then atkv = hubAtk.on == true end
    return { row = hub.swRow and SW_ROW or nil, cols = SW,
             player = either(hm.g.player, hm.hidden) and "hidden" or "shown",
             target = either(hm.g.target, hm.hidden) and "hidden" or "shown",
             party = hm.g.party == true and "hidden" or "shown",
             np = either(np.np, np.hud), prd = either(np.prd, np.hud), wm = np.wm == true,
             atk = atkv, shot = shotNow(), pmode = WC.partyOk == true, sres = WC.smartRes == true,
             shotf = hubAtk.shotFight == true, shotfk = hubAtk.shotFightOk,
             ps = hub.ps.hidden == true,
             -- hub33: the pet's strip (on unless turned off)
             pet = np.pet ~= false,
             -- hub45: the Nintendo bar (absent with an ActionBar.lua that has none: no row, no taps)
             nbar = hub.nbarFlag(),
             -- hub52: friendly plates (absent with a Trail.lua without the switch: no row, no taps)
             npf = hub.npfFlag(),
             -- hub26: our own party frames / target bar on
             ufp = hub.ufFlag("party"), uft = hub.ufFlag("target"), uftot = hub.ufFlag("tot"), ufhpp = hub.ufFlag("hpp"), ufhpt = hub.ufFlag("hpt"),
             set = { player = hm.g.player ~= nil or nil, target = hm.g.target ~= nil or nil, party = hm.g.party ~= nil or nil, np = np.np ~= nil or nil, prd = np.prd ~= nil or nil, wm = np.wm ~= nil or nil,
                     atk = hubAtk.on ~= nil or nil, shot = hubAtk.shotSet or nil, pmode = WC.partyOk ~= nil or nil, sres = WC.smartRes ~= nil or nil,
                     shotf = hubAtk.shotFight ~= nil or nil, ps = hub.ps.hidden ~= nil or nil, pet = np.pet ~= nil or nil,
                     nbar = hub.nbarChosen or nil,
                     npf = (type(WC.live) == "table" and WC.live.friendsChosen == true) or nil,
                     ufp = (type(WC.uf) == "table" and type(WC.uf.chosen) == "table" and WC.uf.chosen.party) or nil,
                     uft = (type(WC.uf) == "table" and type(WC.uf.chosen) == "table" and WC.uf.chosen.target) or nil,
                     uftot = (type(WC.uf) == "table" and type(WC.uf.chosen) == "table" and WC.uf.chosen.tot) or nil,
                     ufhpp = (type(WC.uf) == "table" and type(WC.uf.chosen) == "table" and WC.uf.chosen.hpp) or nil,
                     ufhpt = (type(WC.uf) == "table" and type(WC.uf.chosen) == "table" and WC.uf.chosen.hpt) or nil } }
end

local function cbDoc()
    local have = {}
    for _, name in ipairs(CASTBARS) do if riderFrame(name) then have[#have + 1] = name end end
    return { hidden = cb.hidden, have = #have > 0 and have or nil, fix = cb.fix > 0 and cb.fix or nil }   -- (hub78: hub76's `ft` gone)
end

-- hub43: a copy of the shot log (plain values), nil while empty
function hub.shotlogDoc()
    local L = hub.shotlog
    if type(L) ~= "table" or #L == 0 then return nil end
    local out = {}
    for i = 1, #L do local e = L[i]; out[i] = { t = e.t, ev = e.ev, spell = e.spell, cv = e.cv, a6603 = e.a6603, a75 = e.a75, lock = e.lock } end
    return out
end

-- hub75: the game's own latency (read only), for the app's network stall lines; nil when the call gives nothing
local function netDoc()
    local ok, _, _, home, world = pcall(GetNetStats)
    if not ok or (type(home) ~= "number" and type(world) ~= "number") then return nil end
    return { h = type(home) == "number" and math.floor(home + 0.5) or nil, w = type(world) == "number" and math.floor(world + 0.5) or nil }
end

local function document()
    local els = {}
    for _, e in ipairs(hub.els) do
        els[#els + 1] = { id = e.id, bit = e.bit, hidden = isHidden(e), why = e.why,
                          miss = e.id == "hud" and ridersMissing() or nil,
                          vis = e.id == "hud" and riders.vis or nil,
                          fix = (e.id == "hud" and riders.fix > 0) and riders.fix or nil }
    end
    return {
        hv = HV,
        boot = BOOT,                 -- changes at every /reload: the game forgets what was hidden
        n = hub.taps,                -- taps received since then; the app matches its tap to a reply
        want = hub.want,             -- the layout the last tap asked for; absent before the first
        pending = hub.pending,       -- part of it is waiting for combat to end
        combat = inCombat(),
        typing = typing(),           -- a text box has the keyboard: keys would be typed into it
        els = els,
        cb = cbDoc(),                -- hub11: the game's cast bar (Show / Hide on columns CB_SHOW / CB_HIDE)
        hud = hmDoc(),               -- hub13: HUD mode, the player / target frames (hub67: only Hide, column HUD_HIDE, is left)
        rst = type(hub.rstDoc) == "function" and hub.rstDoc() or nil,      -- hub67: the one RESTORE tap (column, done this boot, held)
        sw = swDoc(),                -- hub17: HUD mode's own switches (the row "uisw")
        prd = prdDoc(),              -- hub15: HUD mode's own bar's place (Interact's WC.prd), stepped on columns 36 / 37 / 38
        abox = type(WC.abox) == "table" and type(WC.abox.word) == "function" and WC.abox.word() or nil,   -- hub71: the aura containers
        row = hub.row and ROW or nil,
        pad = hub.row and WC.pad and WC.pad.describe() or nil,
        mt = type(WC.meters) == "table" and type(WC.meters.doc) == "function" and WC.meters.doc() or nil,   -- hub61: the meters
        hs = type(HS.doc) == "function" and HS.doc() or nil,       -- hub63: the controller UI, the buffs, the XP bar
        shotlog = hub.shotlogDoc(),  -- hub43: Combat Auto Shot's last moments (rides along, never a send of its own)
        rx = WC.pad and type(WC.pad.rxDoc) == "function" and WC.pad.rxDoc() or nil,   -- hub69: where the pad's presses landed (rides along)
        net = netDoc(),              -- hub75: the game's latency (rides along, never the key)
    }
end

local lastKey = nil

-- Send if changed (or forced). Does NOT push: a heartbeat ride-along costs no flush of its own.
local function emitHub(force)
    local doc = document()
    local log, rx, net = doc.shotlog, doc.rx, doc.net
    doc.shotlog, doc.rx, doc.net = nil, nil, nil                 -- hub43 / hub69 / hub75: the shot log, the presses, the latency ride along
    -- fb1: each field encoded once (WC.encodeParts): the key from the fields, the document from the same fields and the ride-alongs
    local parts = WC.encodeParts and WC.encodeParts(doc) or {}
    local key = WC.encodeWith and WC.encodeWith(doc, parts) or WC.encode(doc)
    doc.shotlog, doc.rx, doc.net = log, rx, net
    if key == lastKey and not force then return false end
    lastKey = key
    local out = { type = "hub", hub = doc }
    if WC.encodeWith then
        WC.send(WC.encodeWith(out, { hub = WC.encodeWith(doc, parts) }))
    else
        WC.send(WC.encode(out))
    end
    return true
end

-- hub70: the ring's word on its own when its count moved (checked every 0.2 s; one small line, pushed like a press's answer)
local rxSentN = nil
function hub.rxTick()
    local pad = WC.pad
    if type(pad) ~= "table" or type(pad.rxDoc) ~= "function" then return false end
    local d = pad.rxDoc()
    if not d or d.n == rxSentN then return false end
    rxSentN = d.n
    WC.send(WC.encode({ type = "padrx", rx = d }))
    if type(WC.push) == "function" then WC.push() end
    return true
end
if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
    C_Timer.NewTicker(0.2, function() pcall(hub.rxTick) end)
end

-- ---------------------------------------------------------------- the pad row

local function onTap(_, col)
    hub.taps = hub.taps + 1
    if type(col) == "number" and col >= 0 and col < 2 ^ MAX_BITS and col == math.floor(col) then
        hub.want = col
        apply()
        if hub.lyRemember then pcall(hub.lyRemember, "mask", col) end      -- hub67: kept per character (put back only on RESTORE)
    elseif col == CB_SHOW or col == CB_HIDE then
        cbSet(col == CB_HIDE)
        if hub.lyRemember then pcall(hub.lyRemember, "cb", col == CB_HIDE) end
    elseif col == RESTORE then
        -- hub100: the app's one tap at a load is DS Forever's hello (Safety dr1): the held controller layer and the rest start now
        if type(WC.hello) == "function" then pcall(WC.hello, "restore") end
        -- hub67: the app's one tap at connect / login: this character's kept set (out of combat; a fight waits for its end)
        if hub.memRestore then pcall(hub.memRestore) end
    elseif col == HUD_HIDE then
        hmSet(true)
    elseif col == HUD_SEL then
        if type(WC.prd) == "table" and type(WC.prd.select) == "function" then pcall(WC.prd.select) end
    elseif col == HUD_LOWER or col == HUD_HIGHER or col == HUD_HDEF then
        if type(WC.prd) == "table" and type(WC.prd.nudge) == "function" then
            pcall(WC.prd.nudge, col == HUD_HIGHER and 1 or (col == HUD_LOWER and -1 or 0))
        end
    end
    emitHub(true)
    WC.push()
end

local function setup()
    -- elements other addons export, in a fixed order
    if not hub.byId.minimap and type(WC.hideMinimap) == "function" and type(WC.showMinimap) == "function" then
        hub.element("minimap", {
            hide = WC.hideMinimap, show = WC.showMinimap,
            hidden = function()
                -- Map.lua's hide is ALPHA ONLY since minimap-alpha (no Hide / Show from addon code: the
                -- bags taint flood of 2026-09-28 23:05), so the frame always reads as shown; the state
                -- is Map.lua's own flag, as the bars' is WC.hudHidden
                if type(WC.minimapIsHidden) == "function" then return WC.minimapIsHidden() == true end
                -- an older Map.lua that still used Hide / Show: read the frame, the same candidates in
                -- the same order as its hide
                for _, name in ipairs({ "MinimapCluster", "MinimapBackdrop", "Minimap" }) do
                    local fr = _G[name]
                    if fr and type(fr.Hide) == "function" then
                        return S(function() return fr:IsShown() end) == false
                    end
                end
                return false
            end,
        })
    end
    if not hub.byId.hud and type(WC.hudHide) == "function" and type(WC.hudShow) == "function" then
        hub.element("hud", {
            -- the controller bars (cast's ActionBar.lua) and their riders: the game's buffs, debuffs and XP bar (above)
            -- hub63: the bit; each part follows it or its own word (HS above)
            hide = function() HS.bit = true; HS.apply() return true end,
            show = function() HS.bit = false; HS.apply() return true end,
            -- the bit as the last layout set it, while every part is where it should be; a part moved by someone else reads as the
            -- other state, so the app's next layout tap puts it back (as WC.hudHidden did before the split)
            hidden = function() if HS.inPlace() then return HS.bit == true end return not HS.bit end,
            combatOk = true,         -- alpha only, which combat does not lock
        })
    end
    if not hub.swRow and WC.pad and type(WC.pad.op) == "function" then
        hub.swRow = WC.pad.op(SW_ROW, SW_ROW, function(_, col)
            hub.taps = hub.taps + 1
            if hub.swTap(col) == true and hub.swRemember then pcall(hub.swRemember, col) end     -- hub67: kept per character
            emitHub(true)
            WC.push()
        end)
    end
    -- hub55: the layout editor's pieces and its lazy row (the block at the end of this file)
    if type(WC.layEditor) == "table" and type(WC.layEditor.setup) == "function" then pcall(WC.layEditor.setup) end
    if not hub.row and WC.pad and type(WC.pad.op) == "function" then
        hub.row = WC.pad.op(ROW, ROW, onTap)
        if hub.row and type(WC.pad.onLayout) == "function" then
            WC.pad.onLayout(function() if emitHub(false) then WC.push() end end)
        end
    end
end

local f = CreateFrame("Frame")
local missing = {}
-- hub3: the XP / level / rest events are where the game redraws the status-tracking bars (ridersCheck)
local RECHECK = { PLAYER_LEVEL_UP = true, PLAYER_XP_UPDATE = true, UPDATE_EXHAUSTION = true, PLAYER_UPDATE_RESTING = true }
-- hub22: a new target, on its own frame (nothing else of the hub runs for it)
local atkFrame = CreateFrame("Frame")
if pcall(function() return atkFrame:RegisterEvent("PLAYER_TARGET_CHANGED") end) then
    atkFrame:SetScript("OnEvent", function()
        local cell = WC.atkCell
        if type(cell) ~= "table" or not atkWanted() then return end
        hubAtk.sent = hubAtk.sent + 1
        hubAtk.atkgoAt = shotTime()                                   -- hub43: the attack start it brings is ours
        pcall(function() WC.send(WC.encode({ type = "atkgo", n = hubAtk.sent, row = cell.row, col = cell.col, v = HV })) end)
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
    end)
end
for _, e in ipairs({ "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED",
                     "PLAYER_LEVEL_UP", "PLAYER_XP_UPDATE", "UPDATE_EXHAUSTION", "PLAYER_UPDATE_RESTING" }) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", hub = HV, missingEvents = missing })) end)
end
-- hub6: THE LOGOUT WORD (the user, 2026-10-06: "I tested logging out and the bottom screen still looks like its in game"). The
-- game's own logout lines sit in its 48 KiB log buffer for minutes (measured 08:53 -> 09:02), so the app learned of character
-- select only from 30 s of silence. PLAYER_LOGOUT fires the moment the world closes (after the game's own countdown; a /reload
-- fires it too, and the app ignores it during its own reload): ONE "bye" document, flushed at once. Registered on its own frame,
-- so a client without the event only loses this.
local byeFrame = CreateFrame("Frame")
local byeOk = pcall(function() return byeFrame:RegisterEvent("PLAYER_LOGOUT") end)
if byeOk then
    byeFrame:SetScript("OnEvent", function()
        pcall(function()
            WC.send(WC.encode({ type = "bye", why = "logout", boot = BOOT, v = HV }))
            if type(WC.flush) == "function" then WC.flush() end
        end)
    end)
end

f:SetScript("OnEvent", function(_, event)
    setup()
    if event == "PLAYER_REGEN_ENABLED" and hub.pending then apply() end
    if RECHECK[event] then
        ridersCheck()
        -- the bars may be rebuilt a moment after the event (a level-up's flash): look once more
        if C_Timer and C_Timer.After then C_Timer.After(0.5, function() ridersCheck(); if emitHub(false) then WC.push() end end) end
    end
    if emitHub(false) then WC.push() end
end)

-- RIDE THE CORE HEARTBEAT, the way Quests does: whatever is sent in this post-hook lands in the
-- snapshot's own pad burst. Only on reasons that always emit.
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "hub", function(reason)
        -- hub63: a part's own word holds between the app's taps (hub64: this session only): HS.apply changes only a part not where it should be
        -- (only while a part HAS a word: three riding parts are the old element, left alone between the app's taps)
        if RIDE[reason] then setup(); if hub.byId.hud and HS.anyWord() then pcall(HS.apply) end; ridersCheck(); cbCheck(); hmCheck(); emitHub(true) end
    end)
end

-- hub4: THE BAR COMMANDS (the user, 2026-09-30: "I want to add some keybinds to the commands to basically navigate the dsforever
-- homebar left or right, basically letting me use the home bar cursor with the dpad"). Spells' Controller tab makes the macros
-- "DS Bar Left / Right / Open" (`/click WowCompanionBarLeft` ...) and the player puts them on any pad button. Each click is ONE
-- barcmd document; the app moves its bar cursor (or opens the room under it). Plain buttons, no protected call, no game frame
-- touched, so a macro may click them in combat too. Up AND down registered: a bare /click fires once whatever ActionButtonUseKeyDown says.
local barN = 0
-- hub7: THE ROOM'S CONTROLLER TAKEN IN THE SAME CLICK (Home's plan A, the user's go 2026-10-06: measured, a room's guest hold
-- asked by the app's tap was in place only after a median 462 ms, so the room's first half second ran on the slow route). The
-- command's room guest is held in-game at once through Quests' WC.questGuests.hold (q16: the same code as the qact columns, one
-- guestack answer) RIGHT BEHIND the barcmd in the same flush. ORDER MATTERS: the app opens the room on the barcmd, then the answer
-- finds it shown; an answer first would find no room and be freed at once (the app's refree rule). The app frees it too if the
-- command did not open that room (a toggle closing it): the same rule.
local HOLDS = { map = "home", chat = "chat", home = "bar", radial = "radial", sradial = "radial", pause = "radial", smartor = "radial",
                talk = "chat" }   -- hub58 (the user's pick, 2026-11-17: "Push to talk (hold)"): the hold's presses never reach the game   -- hub8: the spell radial, hub9: the pause wheel, the same guest
local function barCmd(k, r)
    barN = barN + 1
    -- hub26: `r` = which spell radial (2..6; Spells' Radial.lua q2), nil = the first
    WC.send(WC.encode({ type = "barcmd", k = k, n = barN, boot = BOOT, v = HV, r = r }))
    local gid, api = HOLDS[k], WC.questGuests
    if gid and type(api) == "table" and type(api.hold) == "function" then pcall(api.hold, gid) end
    WC.push()
end
-- hub5: THE D-PAD LAYOUT (the user, 2026-10-05: "I want right to open that home map module. Left to open the chat module, down to
-- place the home bar selection down on the swirly to start, and then up to be ... a radial menu of all of my currently available
-- consumables"; all four in fights too). Spells' router clicks these four from the D-pad while the Controller page's "DS WoW
-- toolbar" box is on; the app opens the map module / the Chat room / the bar cursor on the swirl / the consumables radial.
for name, k in pairs({ WowCompanionBarLeft = "left", WowCompanionBarRight = "right", WowCompanionBarOpen = "open",
                       WowCompanionPadMap = "map", WowCompanionPadChat = "chat", WowCompanionPadHome = "home",
                       WowCompanionPadRadial = "radial",
                       -- hub57 (the user, 2026-11-16: "The polestar previous or next options should be able to be bound to keys in the
                       -- controller bindings menus"): Polestar's Next / Previous step (PadMap m169); the app sends Map.lua's op 24 / 25
                       WowCompanionPadPolestarNext = "psnext", WowCompanionPadPolestarPrev = "psprev",
                       -- hub58 (the user's picks, 2026-11-17: two new bindable DS commands, "Push to talk (hold)" and "Polestar menu"):
                       -- PadMap m170's DSPTT / DSPSMENU; the app holds to talk / opens the Polestar menu (never called from here)
                       WowCompanionPadTalk = "talk", WowCompanionPadPolestarMenu = "psmenu",
                       -- hub8 (Spells, AGENT_LOG): the SPELL RADIAL -- put on a button from the Controller room's Extra tab
                       WowCompanionPadSpellRadial = "sradial",
                       -- hub9 (Spells, AGENT_LOG e17fb7b): the PAUSE wheel -- Start on plain Home (Spells' router, PadMap m37)
                       WowCompanionPadPause = "pause",
                       -- hub12: Smart buffs' OR row (PadMap m62): Y with none of the row's buffs up opens the app's wheel of them
                       WowCompanionPadSmartyOr = "smartor" }) do
    local b = CreateFrame("Button", name, UIParent)
    b:RegisterForClicks("AnyUp", "AnyDown")
    b:SetScript("OnClick", function() barCmd(k) end)
end
-- hub26 SEVERAL SPELL RADIALS (Spells' Radial.lua q2 / PadMap m105, the user's pick 2026-11-08 "Each its own button"): radial n's button
for n = 2, 6 do
    local b = CreateFrame("Button", "WowCompanionPadSpellRadial" .. n, UIParent)
    b:RegisterForClicks("AnyUp", "AnyDown")
    b:SetScript("OnClick", function() barCmd("sradial", n) end)
end
hub.barCmd = barCmd     -- for the harness

-- /wcui          print the elements and their state
-- /wcui reset    hub67: everything shown again, this character's kept layout and switches forgotten
-- /wcui <mask>   ask for a layout by hand, exactly as a tap would (0 = everything shown; 32 / 33 = the cast bar shown / hidden)
SLASH_WCUI1 = "/wcui"
SlashCmdList["WCUI"] = function(arg)
    setup()
    if (arg or ""):match("^%s*reset%s*$") and hub.memReset then
        pcall(hub.memReset)
        say("everything shown; this character's kept layout and switches forgotten")
        return
    end
    local n = tonumber((arg or ""):match("^%s*(%d+)%s*$"))
    if n then onTap(nil, n) end
    for _, e in ipairs(hub.els) do
        say(e.id .. " (bit " .. e.bit .. ")  " .. (isHidden(e) and "hidden" or "shown") ..
            (e.why and ("  |cffff5555" .. e.why .. "|r") or ""))
    end
    say("cast bar " .. (cb.hidden and "hidden" or "shown"))
    say("layout " .. tostring(hub.want) .. "  pad row " .. tostring(hub.row) ..
        (hub.pending and "  |cffffd100waiting for combat to end|r" or ""))
    if not n then emitHub(true); WC.push() end
end

-- hub67 ONE-TAP MEMORY (external PR #532 by mummigast, reworked; the user, 2026-11-18: "so we cant do this on a session basis, that
-- way if it launches on desktop not through the thor my DS forever shit doesnt take over?" -> "Yes, build it").
--   THE PROBLEM (#532): after every login / reload the app re-sent every "uisw" switch (~20 taps; GameUi taps a part whose `set` is
--   false) and the layout / cast-bar taps, so the top screen flipped piece by piece for 10-30 s, and each tap was a chance of a stray
--   click when streaming.
--   KEPT: every switch tap that took, PER CHARACTER (Name-Realm), in WowCompanionDB.hubSw[key] = { [pair] = column } (pair = column // 2:
--   each switch is an OFF / ON or SHOW / HIDE pair, the last tap wins); the layout mask (0..31) and the cast bar's Hide in
--   WowCompanionDB.hubLy[key] = { mask, cb }. Not kept: Auto Shot (SHOT_*: the game's own saved option). PadMap m51's svkeep carries
--   WowCompanionDB to the app's copy like every other setting.
--   PUT BACK ONLY ON THE APP'S ONE TAP: "ui" column RESTORE (34). NOTHING IS APPLIED BY ITSELF AT LOGIN: WoW launched on the PC
--   without the app (or Desktop with no Thor connected) sends no tap, so the normal WoW UI shows - the session-only rule (hub64)
--   stays true. After the restore the hub document says `set` with the kept words, the app compares them with its own per-character
--   choices and taps only what still differs (normally nothing); that tap is kept as before, so the app's choice always wins.
--   COMBAT: a restore tap in a fight waits for PLAYER_REGEN_ENABLED (`rst.q`); a part whose owner is not loaded yet (swTap false) is
--   tried twice more, 2 s apart (out of combat). Alpha-only parts as today; no CVar, binding or macro is written here.
--   A corrupt entry (a wrong type, a column outside its pair) is skipped. /wcui reset shows everything and forgets the character's entries.
do
    local MEM = { n = 0, q = false, sw = 0, ly = false, wait = 0, gen = 0 }
    hub.mem = MEM
    local SKIP = { [SW.SHOT_OFF] = true, [SW.SHOT_ON] = true }
    local function charKey()                                            -- hub72: nil until the realm is known
        return ((function() if type(WC.charKey) == "function" then return (WC.charKey()) end; local ok, k = pcall(function() local n, r = UnitName("player"), GetRealmName(); if type(n) == "string" and type(r) == "string" and n:find("%S") and r:find("%S") and r ~= "?" and r ~= "_" then return n .. "-" .. r end end); return ok and k or nil end)())
    end
    local function store(field, create)
        local k = charKey()
        if not k then return nil end
        if type(WowCompanionDB) ~= "table" then
            if not create then return nil end
            WowCompanionDB = {}
        end
        local all = WowCompanionDB[field]
        if type(all) ~= "table" then
            if not create then return nil end
            all = {}; WowCompanionDB[field] = all
        end
        local m = all[k]
        if type(m) ~= "table" then
            if not create then return nil end
            m = {}; all[k] = m
        end
        return m
    end
    local function validCol(c) return type(c) == "number" and c >= 0 and c < 40 and c == math.floor(c) and not SKIP[c] end
    function hub.swRemember(col)
        if not validCol(col) then return false end
        local m = store("hubSw", true)
        if not m then return false end
        m[tostring(math.floor(col / 2))] = col
        return true
    end
    function hub.lyRemember(what, v)
        local m = store("hubLy", true)
        if not m then return false end
        if what == "mask" then m.mask = v elseif what == "cb" then m.cb = (v == true)
        elseif what == "hs" then
            -- hub80 (issue 629): a split-hud part's word, [v] = { part, word }; ride = no entry
            if type(v) ~= "table" or not HS.PART[v[1]] then return false end
            if type(m.hs) ~= "table" then m.hs = {} end
            m.hs[v[1]] = (v[2] == "on" or v[2] == "off") and v[2] or nil
        else return false end
        return true
    end
    -- the kept switches through hub.swTap, in pair order; [only]: just these pairs (a retry). Returns took, the pairs still waiting
    local function swRestore(only)
        local m = store("hubSw", false)
        if not m then return 0, {} end
        local keys = {}
        for p in pairs(m) do if type(p) == "string" and tonumber(p) then keys[#keys + 1] = p end end
        table.sort(keys, function(x, y) return tonumber(x) < tonumber(y) end)
        local took, waiting = 0, {}
        for _, p in ipairs(keys) do
            local col = m[p]
            if (not only or only[p]) and validCol(col) and tostring(math.floor(col / 2)) == p then
                local ok, res = pcall(hub.swTap, col)
                if ok and res == true then took = took + 1 else waiting[p] = true end
            end
        end
        return took, waiting
    end
    local function lyRestore()
        local m = store("hubLy", false)
        if not m then return false end
        local did = false
        if type(m.cb) == "boolean" then cbSet(m.cb); did = true end
        -- hub80 (issue 629): the split-hud parts' kept words first, so the mask's bit below hides only the parts that ride it
        local words = nil
        if type(m.hs) == "table" then
            words = {}
            for _, p in ipairs(HS.PARTS) do
                local w = m.hs[p]
                if w == "on" or w == "off" then words[p] = w end
            end
            HS.words = words
            did = true
        end
        local mk = m.mask
        if type(mk) == "number" and mk >= 0 and mk < 2 ^ MAX_BITS and mk == math.floor(mk) then hub.want = mk; apply(); did = true
        elseif words then pcall(HS.apply) end
        return did
    end
    local rf = CreateFrame("Frame")
    local function run(only, tries)
        if inCombat() then
            MEM.q = true
            rf:RegisterEvent("PLAYER_REGEN_ENABLED")
            return
        end
        MEM.q = false
        local took, waiting = swRestore(only)
        MEM.sw = (only and MEM.sw or 0) + took
        if not only then MEM.ly = lyRestore() end
        local left = 0
        for _ in pairs(waiting) do left = left + 1 end
        MEM.wait = left
        if not only then MEM.n = MEM.n + 1 end
        pcall(emitHub, true); pcall(WC.push)
        local gen = MEM.gen
        if type(C_Timer) == "table" and type(C_Timer.After) == "function" then
            if left > 0 and (tries or 0) < 2 then
                C_Timer.After(2, function() if MEM.gen == gen then run(waiting, (tries or 0) + 1) end end)
            elseif not only and MEM.ly then
                -- an element that registers after this gets the kept layout too: once more 2 s later
                C_Timer.After(2, function() if MEM.gen == gen then pcall(setup); pcall(apply); pcall(emitHub, true) end end)
            end
        end
    end
    rf:SetScript("OnEvent", function(_, ev)
        if ev ~= "PLAYER_REGEN_ENABLED" then return end
        rf:UnregisterEvent(ev)
        if MEM.q then run(nil, 0) end
    end)
    -- the app's RESTORE tap (onTap); a repeat is harmless (the kept set is the app's own last taps)
    function hub.memRestore()
        MEM.gen = MEM.gen + 1
        run(nil, 0)
    end
    -- the hub document's `rst`: the column, restores done since this load (BOOT), a fight holding one, what came back
    function hub.rstDoc()
        return { col = RESTORE, n = MEM.n, q = MEM.q or nil, sw = MEM.sw > 0 and MEM.sw or nil, ly = MEM.ly or nil,
                 wait = MEM.wait > 0 and MEM.wait or nil }
    end
    -- /wcui reset: everything shown (the layout, the cast bar, the HUD mode frames and the player / target / party frames) and this
    -- character's kept layout and switches forgotten (a reset that left the switches' hidden frames would be no reset)
    -- hub102: [keep] = the goodbye: the same, but the kept entries stay for the next restore tap
    function hub.memReset(keep)
        MEM.gen = MEM.gen + 1
        MEM.q = false
        HS.words = {}                                                    -- hub80: the split-hud words too (every part rides bit 0)
        hub.want = 0; pcall(apply); pcall(cbSet, false)
        hm.g.player, hm.g.target, hm.g.party = false, false, false
        pcall(hmSet, false)
        if keep == true then hub.ps.hidden = nil; pcall(hub.psApply); pcall(hub.psOwnSync)       -- (its "no" kept, as over a /reload)
        else pcall(hub.psOwnReset, false) end                            -- hub92: our Polestar switch off, its own hide handed back
        local k = charKey()
        if k and keep ~= true and type(WowCompanionDB) == "table" then
            if type(WowCompanionDB.hubLy) == "table" then WowCompanionDB.hubLy[k] = nil end
            if type(WowCompanionDB.hubSw) == "table" then WowCompanionDB.hubSw[k] = nil end
        end
        pcall(emitHub, true); pcall(WC.push)
    end
end

-- hub102 THE GOODBYE (Safety dr2: the stream's handheld has gone, the player plays on at the PC). Every element shown, every switch as
-- never tapped since the load - but our own party frames and target bar OFF, else the game's stayed hidden under them - and rst.n 0:
-- the app's one restore tap is due again, which is how an app that comes back wakes the add-ons (GameUi's RestorePolicy). Out of a fight.
function hub.bye()
    if type(WC.layEditor) == "table" and type(WC.layEditor.closeIt) == "function" then pcall(WC.layEditor.closeIt, "bye") end
    pcall(hub.memReset, true)
    hub.want = nil
    hm.g.player, hm.g.target, hm.g.party = nil, nil, nil
    WC.npWant = {}
    hubAtk.on, hubAtk.shotFight = nil, nil
    if type(WC.uf) == "table" and type(WC.uf.set) == "function" then
        for _, p in ipairs({ "party", "target", "tot", "hpp", "hpt" }) do pcall(WC.uf.set, p, false) end
        WC.uf.chosen = {}
    end
    if WC.nbarOn == true and type(WC.nbarSet) == "function" then pcall(WC.nbarSet, false) end
    hub.nbarChosen = nil
    if type(WC.partyAllow) == "function" then pcall(WC.partyAllow, false) end
    WC.partyOk, WC.smartRes = nil, nil
    if type(WC.smartResSet) == "function" then pcall(WC.smartResSet, false) end
    if type(WC.live) == "table" and type(WC.live.friendsSet) == "function" then pcall(WC.live.friendsSet, false); WC.live.friendsChosen = nil end
    pcall(hub.hmApply)
    local M = hub.mem
    M.n, M.sw, M.ly, M.wait, M.q = 0, 0, false, 0, false
    pcall(emitHub, true); pcall(WC.push)
end
pcall(WC.onBye or type, function() hub.bye() end)

-- hub21's bar probe (a one-off "barprobe" cap 6 s after each login, walking up to 4000 frames) is gone (fb1, fix/addon-frame-budget:
-- a leftover diagnostic, its answer long since used).

-- ==================================================================== hub26: DS FOREVER'S OWN PARTY FRAMES AND TARGET BAR (top screen)
-- The user, 2026-11-09: "we need our own Party UI that ties a little closer to the party mode features that shows on the top screen
-- since we cant seem to sync up the hp right on the bottom screen. Along with that a under the compass centered target bar ... (Including
-- all normal target ui and combo points for rogues)". Picks: the party frames a LEFT COLUMN that REPLACES the game's (Party mode adds
-- the picked member's highlight and each member's LB glyph); the target bar with the power bar, the cast bar, buffs and debuffs and the
-- target of target; the game's target frame hidden while ours is on.
-- THE HEALTH IS REAL: the game hides health NUMBERS from add-ons (secret values), but its widgets take them - every value here goes
-- straight from the game's call into OUR StatusBar / FontString / Cooldown (the HUD mode bar's way, Trail.lua's WC.prd): no arithmetic,
-- no comparison, nothing read back. Our own frames only: nothing of the game's is written, called or moved (the game's own frames
-- are hidden by the switches above, alpha only). No mouse (EnableMouse false): touch goes through to the world as before.
-- The switches: "uisw" UFP_OFF / UFP_ON (our party frames), UFT_OFF / UFT_ON (our target bar), UFTOT_OFF / UFTOT_ON (the bar's target of
-- target, uf8: off by default); the app keeps each per character.
do
    -- uf16 (issue #181: "Buffs and debuffs wouldn't show on the DS frames in the top screen during combat for both player and target"):
    -- the target bar's auras through Trail's one secret-safe reader (WC.prd.auraRead, prd16): in a fight the game's aura values are
    -- secret for add-ons, and plainV tested v ~= nil BEFORE the secret test (a secret refuses the compare); a secret table is never
    -- indexed, a secret icon goes straight to SetTexture; the instance-ID route when the index loop throws; the probe "aurasec".
    -- uf17 (issue #195, the user 2026-11-12: "Yes, fix them too"): the target bar's secret aura sweeps by the aura's duration object
    -- (Trail.lua prd17 P.auraSweep), the old setter route without it.
    -- uf18 (the user, 2026-11-13: "I want an animation that transitions an enemy targets name plates to the top of the screen when
    -- targeting them and putting a sort of animated red pointer over the in place of it (the skull and !should be moving to the top as
    -- well)"; "I dont like the current Y button visual on the target plates I think that it should go back to just being the Y glyph there
    -- maybe with the magnifying glass in its corner"; "The target bar in general seems kind of blurry"): the whole head flies (FLY, scaled),
    -- the hostile target's plate hidden while targeted and the bobbing red arrow in its place (TB.arrow), Trail's skull / '!' on the bar,
    -- the prompt the bare Y glyph + a corner spyglass (the floating glyph's corner too), and the crisp pass (PX, snapped u, NEAREST rim).
    -- uf19 (review of uf18; the user: "The target bar in general seems kind of blurry"): the bar's own top-left snapped to whole
    -- physical pixels as well (UF.targetSpot), placed again at PLAYER_ENTERING_WORLD and once the compass exists.
    -- uf20 (hub49; the user, 2026-11-13: "The shaper bar still looks so fucking pixelated on the corners"): the NEAREST rim is gone. Every
    -- rim (hudFrame, hudBox) is our own art (TB.RIM: hud_rim_<s>.tga, s texture px per art texel, s = 2 / 4 / 8 / 16), drawn LINEAR; per
    -- frame the smallest s >= the art texel in physical pixels (k / PX), so the art is never magnified (no stair steps, no smear) and never
    -- shrunk more than 2x (no skipped texels); the pieces' sizes and spots on whole physical pixels (rimPx), the corners a nine-slice.
    -- uf21 (hub50; the user, 2026-11-13, picking the corner: "Square-notched, smooth"): the rim art's corners are the old art's shape again
    -- (cut at 45 degrees, 3 texels along each side), drawn anti-aliased at every level; the nine-slice and the sizes as uf20.
    -- uf22 (hub52; the user, 2026-11-13: "the enemy name plate arrow and glyph replacement seems to sit in front of the main target bar
    -- however, that main target bar should be the top most layer"; "the button glyph size on the target bar should be about the same size
    -- as the name plate one, the name plate one should be slightly smaller"): THE BAR ON TOP. The target bar and the fly's copy in
    -- TB.STRATA (MEDIUM) at TB.LVL; the arrow never in a strata at or over the bar's (a plate there: the arrow one strata under it);
    -- PadMap's floating Y glyph (m155) in MEDIUM under TB.LVL, Hub's spyglass on it in the glyph's strata, the bar raised over the pair
    -- if they ever reach its level. THE GLYPH SIZES: one size, TB.PROMPT = 50 px at 1080 (u(); the plate glyph's old 36 UI units at the
    -- game's 768-unit UI): the bar's glyph 1.0x, the plate's TB.PLATE_K = 0.85x (UF.yPlate, PadMap reads it); the spyglass half of each.
        -- uf24 (hub56, the 11-16 test build merge): the two uf23s below (issue #358's font family, the layout editor's placement) both kept
    -- uf23 (hub55) ISSUE #358 (a player: "Character names: Cyrillic characters are displayed as empty squares instead of actual letters";
    -- the user's pick, 2026-11-16: the font family, "CreateFontFamily with the game's per-alphabet members, like the game's own frames"):
    -- THE NAMES IN THE GAME'S FONT FAMILY. text() and every re-set of our strings' font go through setFont: Trail.lua cp41's WC.font, a
    -- family per (height, flags) whose members are the game's own (roman FRIZQT__, russian FRIZQT___CYR, korean, both Chinese), so a
    -- Cyrillic party member, target, target of target or cast spell draws in letters, not squares (FRIZQT__.TTF alone has none). Latin
    -- keeps today's look: the same file at the same size, the strings' own colour, shadow and justification kept. The names are still
    -- never read (only handed to SetText). No family on this client: SetFont(FONT) as before. The cooldown's own seconds (the game's
    -- region, digits only) keep SetFont.
    -- uf23 (hub55, the layout editor; the user, 2026-11-16: "we need to make a way to basically edit the UI locations on the top screen
    -- from our UI menu"): the target bar and the party block by the layout (TapPad pad22 WC.lay.get, per character). The target bar
    -- with no entry stands under the compass wherever the compass is (its parent: it follows); with an entry it is placed on its own,
    -- its default spot under the compass's DEFAULT place plus (dx, dy), at s % (the fly lands on its real rect, UF.rectOf). The party
    -- block's left column (out of Party mode) at its spot plus (dx, dy), at s %; under the HUD (Party mode) it follows the HUD as before.
    -- UF.layTarget / UF.layParty are the pieces the editor gathers.
    local UF = { party = true, target = true, tot = false, hpp = false, hpt = false, V = "uf26" }
    WC.uf = UF
    local PRD = type(WC.prd) == "table" and WC.prd or {}
    -- uf16 (issue #181): the secret test FIRST, then the nil test (a secret refuses even ~= nil)
    local function plainV(v) return (type(WC.isPlain) ~= "function" or WC.isPlain(v)) and type(v) ~= "nil" end
    local function call(f, ...) local ok, a, b, c, d, e, g, h, i = pcall(f, ...); if ok then return a, b, c, d, e, g, h, i end end
    local function bool(f, ...) local v = call(f, ...); if plainV(v) then return v == true end return nil end
    -- uf18 THE CRISP BAR (the user, 2026-11-13: "The target bar in general seems kind of blurry"): K stays "1 spec px at 1080", and PX
    -- is ONE PHYSICAL PIXEL in UIParent's units (its height over the screen's physical height, GetPhysicalScreenSize; 1080 without
    -- it). Every u() is rounded to whole physical pixels (a 148.8 px pip strip, a 1.5 px gap and a non-1080 screen all landed between
    -- pixels and were drawn smeared over two), the font shadow is one physical pixel (it was 1 UI unit = 1.4 px at 1080: a soft double
    -- edge round every letter with the outline), the thin edges are whole pixels (edgeBox), and the HUD rim pieces are drawn with
    -- the NEAREST filter (TB.FILTER: the 19-texel art blown up 3x by the default bilinear filter was the soft rim). uf20: NEAREST gone (TB.RIM).
    local function scaleK()
        local okH, uh = pcall(function() return UIParent:GetHeight() end)
        return (okH and type(uh) == "number" and uh > 0) and (uh / 1080) or (768 / 1080)
    end
    local function scalePX()
        local okH, uh = pcall(function() return UIParent:GetHeight() end)
        if not (okH and type(uh) == "number" and uh > 0) then uh = 768 end
        local okP, _, ph = pcall(GetPhysicalScreenSize)
        if not (okP and type(ph) == "number" and ph > 0 and plainV(ph)) then ph = 1080 end
        return uh / ph
    end
    local K, PX = scaleK(), scalePX()
    local rimTex
    local function snap(v) return math.floor(v / PX + 0.5) * PX end
    local function u(px) return snap(px * K) end
    -- a texel scale (a multiplier: the HUD art's k = h / 8) stays exact; what it builds is placed in whole texels of it
    local function ur(px) return px * K end
    UF.u, UF.snap = u, snap
    function UF.px() return PX end
    -- uf23: a piece's layout entry (TapPad pad22: nil = none - the target bar then follows the compass), its size as a factor
    UF.S_MIN, UF.S_MAX, UF.S_STEP = 70, 150, 10
    local function layOf(id)
        local L = WC.lay
        return type(L) == "table" and type(L.get) == "function" and L.get(id) or nil
    end
    local function layScale(e) return math.max(UF.S_MIN, math.min(UF.S_MAX, (e and tonumber(e.s)) or 100)) / 100 end
    -- the compass's spec (its default place and size, 1080-line pixels)
    local function compassSpec()
        local C = WC.compass
        local S = type(C) == "table" and type(C.SPEC) == "table" and C.SPEC or nil
        return (S and S.top) or 4, (S and S.h) or 76
    end
    local function screenW() return (type(WC.lay) == "table" and type(WC.lay.screen) == "function") and WC.lay.screen() or 1920 end
    local FONT = "Fonts\\FRIZQT__.TTF"
    -- uf23 (#358): our strings in the game's font family (Trail.lua cp41 WC.font); FONT is its roman member and the fallback
    local function setFont(fs, h, flags)
        if type(WC.font) == "function" then WC.font(fs, h, flags) else fs:SetFont(FONT, h, flags) end
    end

    -- ---------------------------------------------------------------- pieces
    local function text(parent, size, layer)
        local fs = parent:CreateFontString(nil, layer or "OVERLAY")
        setFont(fs, u(size), "OUTLINE")
        fs:SetShadowOffset(PX, -PX)                                         -- uf18: one physical pixel (was 1 UI unit)
        return fs
    end
    -- hub34 (party_design.md D): every call re-tints (the early return left a colour the game had changed on the fill)
    local function paint(b, r, g, bl)
        b.rgb = { r, g, bl }
        pcall(function() b:SetStatusBarColor(r, g, bl) end)
        pcall(function() b.fill:SetVertexColor(r, g, bl) end)
    end
    -- a unit's health / power straight into its bars (secret values pass through the widget setters)
    local function feed(hp, pw, unit)
        pcall(function() hp:SetMinMaxValues(0, UnitHealthMax(unit)) end)
        pcall(function() hp:SetValue(UnitHealth(unit)) end)
        if pw then
            local pt, tok = call(UnitPowerType, unit)
            if not plainV(pt) then pt, tok = 0, "MANA" end
            local c = (type(PRD.POWER) == "table" and PRD.POWER[tok]) or (type(PowerBarColor) == "table" and PowerBarColor[tok]) or nil
            if type(c) == "table" then
                local r, g, bl = c[1] or c.r, c[2] or c.g, c[3] or c.b
                if type(r) == "number" then paint(pw, r, g, bl) end
            end
            pcall(function() pw:SetMinMaxValues(0, UnitPowerMax(unit, pt)) end)
            pcall(function() pw:SetValue(UnitPower(unit, pt)) end)
        end
    end
    local function classRGB(unit)
        local _, cls = call(UnitClass, unit)
        if not plainV(cls) or type(cls) ~= "string" then return nil end
        local c = (C_ClassColor and call(C_ClassColor.GetClassColor, cls)) or (type(RAID_CLASS_COLORS) == "table" and RAID_CLASS_COLORS[cls])
        if type(c) == "table" and type(c.r) == "number" then return c.r, c.g, c.b end
    end
    local function setText(fs, v) if not pcall(fs.SetText, fs, v) then fs:SetText("") end end

    -- the game's controller glyph for a button (the layout the Y glyph uses: PadMap's padLayout), else its word
    local GLYPH_WORD = { PAD1 = "A", PAD2 = "B", PAD3 = "X", PAD4 = "Y", PADDUP = "Up", PADDDOWN = "Down", PADDLEFT = "Left", PADDRIGHT = "Right" }
    -- hub101: the glyph set chosen now, "rev" / "ltr" / "shp" (ActionBar nbar59's one word; without it the location's, as before)
    local function glyphSet()
        if type(WC.padGlyphSet) == "function" then return WC.padGlyphSet() end
        local db = _G.WowCompanionSpellsDB
        return type(db) == "table" and db.padLayout == "plain" and "ltr" or "rev"
    end
    local function glyphAtlas(key)
        -- hub46: the one rule (ActionBar.lua nbar2 WC.padGlyphAtlas: a button's own letter); this copy only without it
        if type(WC.padGlyphAtlas) == "function" then
            local ok, r = pcall(WC.padGlyphAtlas, key)
            if ok and type(r) == "table" then return r end
        end
        local db = _G.WowCompanionSpellsDB
        local plain = type(db) == "table" and db.padLayout == "plain"
        local face = plain and { PAD1 = "Ltr_A", PAD2 = "Ltr_B", PAD3 = "Ltr_X", PAD4 = "Ltr_Y" }
                           or { PAD1 = "Rev_A", PAD2 = "Rev_B", PAD3 = "Rev_X", PAD4 = "Rev_Y" }
        if face[key] then return { "Gamepad_" .. face[key] .. "_64" } end
        local d = ({ PADDUP = "Up", PADDDOWN = "Down", PADDLEFT = "Left", PADDRIGHT = "Right" })[key]
        if d then return { "Gamepad_Gen_" .. d .. "_64", "Gamepad_Gen_DPad" .. d .. "_64", "Gamepad_Ltr_" .. d .. "_64" } end
        return {}
    end
    -- hub76: [bw] = the friendly bumper's word (PadMap m187's lbmap: "RB" while the game swaps its target bumpers; "LB" otherwise)
    local function setGlyph(tex, fs, key, bw)
        bw = (bw == "RB") and "RB" or "LB"
        local gs = glyphSet()                                           -- hub101: another glyph set: drawn again at once
        if tex.key == key and tex.bw == bw and tex.gset == gs then return end
        tex.key = key; tex.bw = bw; tex.gset = gs
        local words = WC.PAD_BUMPER and WC.PAD_BUMPER[gs]                -- hub101: L / R, LB / RB, L1 / R1
        bw = words and words[bw] or bw
        if not key then tex:Hide(); fs:SetText(""); return end
        for _, a in ipairs(glyphAtlas(key)) do
            if type(PRD.atlasOn) == "function" and PRD.atlasOn(tex, a) then tex:Show(); fs:SetText(bw); return end
        end
        tex:Hide()
        fs:SetText(bw .. " " .. (GLYPH_WORD[key] or key))
    end

    -- ---------------------------------------------------------------- THE TARGET BAR (centred under the compass)
    -- uf3 (the user's sign-off 2026-11-09, layout "A: big level shield"; "the buffs/debuffs need to appear under the bar, and timers should
    -- be small inside of them", "the healthbar frame is like tiny behind the actual colored health bar", "the box for level is too small",
    -- "when targetting their nameplate healthbar should not be visible", "instead of class colors, make sure it actually matchs the name
    -- plate colors"): the nameplate's own bar art in a black frame that wraps it whole; a gold-rimmed level shield on the left (the elite /
    -- rare dragon behind it); the raid marker on the right; combo pips, the cast bar, then the auras UNDER it, their seconds small in a
    -- corner; the colour READ from the target's nameplate (else the game's own nameplate rule, UnitSelectionColor); the target's nameplate
    -- health bar hidden (alpha) while it is targeted. No power bar.
    -- uf15 (the user, 2026-11-12, on 1.0.26: "the target bars cast bar is too squished into it"): the pips, the cast bar and the auras
    -- sat 5 px under the bar, inside the HUD rim's lower lip (its visible rim 3 texels + a faint fourth, k = HP / 8 px each, 12 px at
    -- 1080); now everything under the bar starts LIP_B texels below it plus GAP px, and the stack keeps its own gaps (pips 5, cast 6).
    -- Hub's HV stays (the party branch's hub42); this section's tag is UF.V.
    local TB = { W = 372, SHIFT = 16, NAME = 20, HP = 24, CP = 6, CAST = 15, LV = 30, ICON = 26, IGAP = 3, DEBUFF_MAX = 8, BUFF_MAX = 6,
                 TOT_W = 140, TOT_HP = 10, AURA_S = 0.25, LIP_B = 4, GAP = 5, PROMPT = 50, GLASS = 25, ICON_Q = 24,
                 PLATE_K = 0.85, STRATA = "MEDIUM", LVL = 40 }
    UF.tb = TB
    -- uf22: the plate's Y glyph's size in UI units (PadMap m155 reads it): TB.PLATE_K of the bar's glyph
    function UF.yPlate() return snap(u(TB.PROMPT) * TB.PLATE_K) end
    -- uf15: the space under the health bar's bottom edge before anything stacks there: the rim's visible lower lip + GAP
    function TB.under() return ur(TB.HP / 8) * TB.LIP_B + u(TB.GAP) end
    local function atlas(tex, name)
        if type(PRD.atlasOn) == "function" then return PRD.atlasOn(tex, name) end
        return pcall(function() tex:SetAtlas(name) end)
    end
    -- uf20 THE SMOOTH RIM (the user, 2026-11-13: "The shaper bar still looks so fucking pixelated on the corners"): our own art
    -- (tools/make_hud_rim.py; uf21: the corners cut at 45 degrees, 3 texels a side, as the old art), a 16 x 32-texel canvas in the old art's cut: cols 0-3 the left side, 3-9 a uniform middle, 9-16 the right
    -- side (rim 3 + shadow 1 + 3 empty); rows 0-3 the top lip, 3-11 the bar's height, 11-19 the bottom lip (rim 3 + shadow 1 + 4 empty).
    -- One file per level s (texture px per art texel); LINEAR, the pieces snapped to the pixel grid, no texel snapping.
    TB.RIM = { DIR = "Interface\\AddOns\\WowCompanion\\Media\\hud_rim_", S = { 2, 4, 8, 16 }, W = 16, H = 32, FILTER = "LINEAR" }
    function TB.rimFile(k)
        local kp = k / PX                                                   -- one art texel in physical pixels
        for _, s in ipairs(TB.RIM.S) do if s >= kp then return TB.RIM.DIR .. s, s end end
        local s = TB.RIM.S[#TB.RIM.S]
        return TB.RIM.DIR .. s, s
    end
    rimTex = function(t, file)
        if not pcall(t.SetTexture, t, file, "CLAMP", "CLAMP", TB.RIM.FILTER) then t:SetTexture(file) end
        pcall(t.SetSnapToPixelGrid, t, true)
        pcall(t.SetTexelSnappingBias, t, 0)
    end
    -- a rim piece: our art's texels c0..c1 x r0..r1 (a reversed pair mirrors it)
    local function rimPiece(parent, file, layer, level, c0, r0, c1, r1)
        local t = parent:CreateTexture(nil, layer, nil, level)
        rimTex(t, file)
        t:SetTexCoord(c0 / TB.RIM.W, c1 / TB.RIM.W, r0 / TB.RIM.H, r1 / TB.RIM.H)
        return t
    end
    -- n art texels at k, on whole physical pixels (never under one)
    local function rimPx(n, k) return math.max(PX, snap(n * k)) end
    -- a black frame (2 px) with a thin dark-gold rim round the bar, a plain dark ground: nothing of it sits inside the bar's own edge
    local function edgeBox(parent, target, px, r, g, b, a, layer, sub)
        px = px * PX                                                        -- uf18: whole physical pixels
        for _, e in ipairs({ { "TOPLEFT", "TOPRIGHT", 1 }, { "BOTTOMLEFT", "BOTTOMRIGHT", -1 } }) do
            local t = parent:CreateTexture(nil, layer, nil, sub)
            t:SetColorTexture(r, g, b, a)
            t:SetPoint(e[1], target, e[1], e[1] == "TOPLEFT" and -px or -px, e[3] * px)
            t:SetPoint(e[2], target, e[2], px, e[3] * px)
            t:SetHeight(px)
        end
        for _, side in ipairs({ "LEFT", "RIGHT" }) do
            local t = parent:CreateTexture(nil, layer, nil, sub)
            t:SetColorTexture(r, g, b, a)
            t:SetPoint("TOP" .. side, target, "TOP" .. side, side == "LEFT" and -px or px, px)
            t:SetPoint("BOTTOM" .. side, target, "BOTTOM" .. side, side == "LEFT" and -px or px, -px)
            t:SetWidth(px)
        end
    end
    -- uf6 (the user: "the healthbar border is inconsistent with the HUD ui as well, I wanted it too match the HUD and name plates with the
    -- borders"): the HUD bar's own frame (Trail.lua's P.frameFor, the same art and cut, scaled to this bar's height): the BG art's dark
    -- middle as the track under the bar, its top and bottom rows as the lip (end caps + a mark-free middle), its sides, the inner shade
    local function hudFrame(b, h)
        -- uf20: our own rim (TB.RIM) as a nine-slice: four corners at their own size, four edges stretched along the bar (uniform that way)
        local k = ur(h / 8)
        local file = TB.rimFile(k)
        local e3, e7, e8 = rimPx(3, k), rimPx(7, k), rimPx(8, k)
        local host = b:GetParent()
        local lip = CreateFrame("Frame", nil, host)
        lip:SetAllPoints(b); lip:SetFrameLevel(b:GetFrameLevel() + 2); lip:EnableMouse(false)
        local function sub(parent, layer, level, c0, r0, c1, r1) return rimPiece(parent, file, layer, level, c0, r0, c1, r1) end
        local tr = sub(host, "BACKGROUND", -4, 4, 3, 8, 11)                  -- the track: the art's dark middle under the bar
        tr:SetAllPoints(b)
        local tl = sub(lip, "ARTWORK", 1, 0, 0, 3, 3);    tl:SetSize(e3, e3); tl:SetPoint("BOTTOMRIGHT", b, "TOPLEFT", 0, 0)
        local trc = sub(lip, "ARTWORK", 1, 9, 0, 16, 3);  trc:SetSize(e7, e3); trc:SetPoint("BOTTOMLEFT", b, "TOPRIGHT", 0, 0)
        local bl = sub(lip, "ARTWORK", 1, 0, 11, 3, 19);  bl:SetSize(e3, e8); bl:SetPoint("TOPRIGHT", b, "BOTTOMLEFT", 0, 0)
        local br = sub(lip, "ARTWORK", 1, 9, 11, 16, 19); br:SetSize(e7, e8); br:SetPoint("TOPLEFT", b, "BOTTOMRIGHT", 0, 0)
        local top = sub(lip, "ARTWORK", 1, 4, 0, 8, 3)
        top:SetPoint("BOTTOMLEFT", b, "TOPLEFT", 0, 0); top:SetPoint("BOTTOMRIGHT", b, "TOPRIGHT", 0, 0); top:SetHeight(e3)
        local bot = sub(lip, "ARTWORK", 1, 4, 11, 8, 19)
        bot:SetPoint("TOPLEFT", b, "BOTTOMLEFT", 0, 0); bot:SetPoint("TOPRIGHT", b, "BOTTOMRIGHT", 0, 0); bot:SetHeight(e8)
        local lf = sub(lip, "ARTWORK", 1, 0, 3, 3, 11)
        lf:SetPoint("TOPRIGHT", b, "TOPLEFT", 0, 0); lf:SetPoint("BOTTOMRIGHT", b, "BOTTOMLEFT", 0, 0); lf:SetWidth(e3)
        local rt = sub(lip, "ARTWORK", 1, 9, 3, 16, 11)
        rt:SetPoint("TOPLEFT", b, "TOPRIGHT", 0, 0); rt:SetPoint("BOTTOMLEFT", b, "BOTTOMRIGHT", 0, 0); rt:SetWidth(e7)
        local sh = lip:CreateTexture(nil, "ARTWORK", nil, 0)
        sh:SetColorTexture(0, 0, 0, 1)
        sh:SetPoint("TOPLEFT", b, "TOPLEFT", 0, 0); sh:SetPoint("TOPRIGHT", b, "TOPRIGHT", 0, 0); sh:SetHeight(u(h) * 0.45)
        if not pcall(function() sh:SetGradient("VERTICAL", CreateColor(0, 0, 0, 0), CreateColor(0, 0, 0, 0.47)) end) then sh:SetAlpha(0.2) end
        b.rimFile = file
        return true
    end
    -- uf7 (the user: "The level part also needs the border"): the same HUD art as a NINE-SLICE for a small box - its corners, its lip
    -- edges at the bar's thickness (3 texels left / top, 7 right, 8 bottom: the art's own shade side) and its dark track as the ground
    local function hudBox(box, kh)
        -- uf20: our own rim (TB.RIM): its top-left corner, top lip and left side, mirrored for the other three (an even 3-texel edge all
        -- round, none of the bar's shade or shadow), a FLAT ground
        local k = ur(kh / 8)
        local file = TB.rimFile(k)
        local function piece(layer, c0, r0, c1, r1) return rimPiece(box, file, layer, 1, c0, r0, c1, r1) end
        local g = box:CreateTexture(nil, "BACKGROUND", nil, 1); g:SetAllPoints(box); g:SetColorTexture(0.06, 0.055, 0.05, 0.94)
        local e = rimPx(3, k)
        local tl = piece("BORDER", 0, 0, 3, 3);   tl:SetSize(e, e); tl:SetPoint("BOTTOMRIGHT", box, "TOPLEFT", 0, 0)
        local tr = piece("BORDER", 3, 0, 0, 3);   tr:SetSize(e, e); tr:SetPoint("BOTTOMLEFT", box, "TOPRIGHT", 0, 0)
        local bl = piece("BORDER", 0, 3, 3, 0);   bl:SetSize(e, e); bl:SetPoint("TOPRIGHT", box, "BOTTOMLEFT", 0, 0)
        local br = piece("BORDER", 3, 3, 0, 0);   br:SetSize(e, e); br:SetPoint("TOPLEFT", box, "BOTTOMRIGHT", 0, 0)
        local top = piece("BORDER", 4, 0, 8, 3); top:SetPoint("BOTTOMLEFT", box, "TOPLEFT", 0, 0); top:SetPoint("BOTTOMRIGHT", box, "TOPRIGHT", 0, 0); top:SetHeight(e)
        local bot = piece("BORDER", 4, 3, 8, 0); bot:SetPoint("TOPLEFT", box, "BOTTOMLEFT", 0, 0); bot:SetPoint("TOPRIGHT", box, "BOTTOMRIGHT", 0, 0); bot:SetHeight(e)
        local lf = piece("BORDER", 0, 3, 3, 11);  lf:SetPoint("TOPRIGHT", box, "TOPLEFT", 0, 0); lf:SetPoint("BOTTOMRIGHT", box, "BOTTOMLEFT", 0, 0); lf:SetWidth(e)
        local rt = piece("BORDER", 3, 3, 0, 11);  rt:SetPoint("TOPLEFT", box, "TOPRIGHT", 0, 0); rt:SetPoint("BOTTOMLEFT", box, "BOTTOMRIGHT", 0, 0); rt:SetWidth(e)
        box.rimFile = file
        return true
    end
    local function npBar(parent, w, h, fillAtlas, rim)
        local b = CreateFrame("StatusBar", nil, parent)
        b:SetSize(u(w), u(h))
        local bg = b:CreateTexture(nil, "BACKGROUND", nil, -1)
        bg:SetAllPoints(b); bg:SetColorTexture(0.07, 0.07, 0.07, 0.9)
        local fill = b:CreateTexture(nil, "ARTWORK")
        b.fill = fill
        if rim and type(PRD.setFill) == "function" then b.atlasFill = PRD.setFill(b)            -- the HUD bar's own fill
        else b.atlasFill = atlas(fill, fillAtlas) end
        if not b.atlasFill and not rim then fill:SetTexture("Interface\\TargetingFrame\\UI-StatusBar") end
        b:SetStatusBarTexture(b.fill)
        local okT, real = pcall(function() return b:GetStatusBarTexture() end)
        b.fill = (okT and type(real) == "table") and real or b.fill
        -- uf6: the main bars wear the HUD bar's frame (its track is their ground); the others a thin black edge
        if rim and hudFrame(b, h) then bg:SetColorTexture(0, 0, 0, 0)
        else edgeBox(b, b, rim and 2 or 1, 0, 0, 0, 1, "BACKGROUND", -8) end
        b:SetMinMaxValues(0, 1); b:SetValue(1)
        return b
    end
    local function auraIcon(parent)
        local o = { f = CreateFrame("Frame", nil, parent) }
        o.f:SetSize(u(TB.ICON), u(TB.ICON))
        o.tx = o.f:CreateTexture(nil, "ARTWORK"); o.tx:SetAllPoints(o.f); o.tx:SetTexCoord(0.07, 0.93, 0.07, 0.93)
        o.bd = o.f:CreateTexture(nil, "OVERLAY"); o.bd:SetPoint("TOPLEFT", o.f, "TOPLEFT", -u(1), u(1)); o.bd:SetPoint("BOTTOMRIGHT", o.f, "BOTTOMRIGHT", u(1), -u(1))
        o.bd:Hide()
        o.cd = CreateFrame("Cooldown", nil, o.f, "CooldownFrameTemplate")
        o.cd:SetAllPoints(o.f); o.cd:SetReverse(true)
        -- the game draws the seconds itself (secret-safe); small, in the icon's lower right corner
        pcall(function() o.cd:SetHideCountdownNumbers(false) end)
        pcall(function()
            for _, rg in ipairs({ o.cd:GetRegions() }) do
                if rg and rg.GetObjectType and rg:GetObjectType() == "FontString" then
                    rg:SetFont(FONT, u(10), "OUTLINE"); rg:ClearAllPoints(); rg:SetPoint("BOTTOMRIGHT", o.f, "BOTTOMRIGHT", u(1), -u(1))
                end
            end
        end)
        o.n = text(o.f, 10); o.n:SetPoint("TOPLEFT", o.f, "TOPLEFT", -u(1), u(1))
        o.f:Hide()
        return o
    end
    -- ---------------------------------------------------------------- THE PARTY BLOCK (hub35: party1..4 in the bottom's arrangement)
    -- hub34 (party_design.md D and the user's decisions 2026-11-11): each row the target bar's own builder (npBar with the HUD rim). A
    -- 36 px glyph slot always kept (the LB glyph while Party mode is on), the level in a hudBox, the bar, the name above its lip, the
    -- power under it. Party mode on: a gold ring on the pick (PadMap's box.u, the bottom's box) and a small white chevron at your
    -- target; off: a white ring on your target. Dead: a grey ground and a skull; offline or out of range (PadMap's one rng): the row at
    -- 0.45. In a raid: nothing. Follows our party switch (SW_UFP). Beside it an 18 px Select tab ("Top screen: small Select tab (18 px)
    -- beside the party column, same off/on/not-bound looks as the bottom"). Health and power only through feed (the widget setters);
    -- every other read plain-checked.
    -- hub35 (the user, 2026-11-11: "the other 4 party members are in a square shape in the top left"; the adaptive rows): ONLY the party
    -- members, placed as on the bottom - PadMap's entries (you, the pet while out, party1..4: WC.padMap.party.units) in min(n, 3) rows,
    -- the bottom max(0, n - 3) shared by two cells; the rows holding no party member are dropped, the rest keep their order and sides.
    -- A full row's bar spans both columns (W_FULL), a half one column (W_HALF). You and your pet are the HUD's own bars (Trail prd14).
    -- hub40 (the user, 2026-11-12: "I had someone join my group on an old build and their health bar was a mile long"): that spanning
    -- bar WAS the mile - one member (or the first rows of 3 / 4) got W_FULL = 510 px, both columns and the gap, wider than the target
    -- bar (372). Now EVERY bar is one column's bar (W_BAR = COL_W - BAR_X - 30 = 194): a full row is a row alone, left-aligned in the
    -- left column; the right column only ever holds a shared row's right half. W_HALF / W_FULL stay as names, both W_BAR.
    local PF = { X = 24, Y = 250, PITCH = 64, SLOT = 36, LV_X = 44, LV_W = 26, BAR_X = 76, W = 228, NAME = 15, NAME_H = 20, HP = 18,
                 GAP = 2, MP = 7, TAB_GAP = 6, SOLO_RIM = 6, SOLO_PAD = 6, RING_PAD = 10, TAB_W = 22, FADE_S = 0.2, fa = 1, TAB_CAP = 0.3, DIM = 0.45, frames = {}, GOLD = { 1, 0.82, 0 }, SOFT = { 226 / 255, 170 / 255, 80 / 255 },
                 EDGE = { 140 / 255, 110 / 255, 52 / 255 }, PANEL = { 20 / 255, 17 / 255, 13 / 255 },
                 COL_W = 300, COL_GAP = 16, W_BAR = 194, W_HALF = 194, W_FULL = 194, cells = {} }
    UF.pf = PF
    -- hub79 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "the party mode should show a full party on the top screen
    -- so its easy to visualize"): while PadMap m198's preview says Party mode (Edit Home's Party mode tab), the block is laid as Party mode
    -- lays a FULL party - you (the HUD's bars) and four rows under them, the Select tab lit - solo or not, Party mode on or off. The four
    -- are PLACEHOLDERS on our own plain rows: "Party 1" .. "Party 4" (the game's own PARTY word), each its own class colour, your level, plain
    -- bar values - no unit is read for them, never a real name; a real party's rows come back the step it ends. Out of combat only (PF.pv
    -- false in the lockdown or with the player in combat: the next 0.1 s step draws the real block); nothing else changes
    PF.PV_UNITS = { "player", "party1", "party2", "party3", "party4" }
    PF.PV_CLS = { "WARRIOR", "PRIEST", "MAGE", "HUNTER" }
    PF.PV_HP, PF.PV_MP = { 1, 0.78, 0.55, 0.9 }, { 0.8, 1, 0.6, 0.45 }
    function PF.pvGet()
        if bool(InCombatLockdown) == true or bool(UnitAffectingCombat, "player") == true then return nil end
        local pm = WC.padMap
        local fn = type(pm) == "table" and pm.preview or nil
        if type(fn) ~= "function" then return nil end
        local v = call(fn)
        return type(v) == "table" and v or nil
    end
    function PF.pv() local v = PF.pvGet(); return v ~= nil and v.party == true end
    -- a ring of four edges, recoloured in place (party_design.md: "3 px outside the row's hudFrame")
    function PF.ring(parent, layer)
        local r = { t = {} }
        for i = 1, 4 do r.t[i] = parent:CreateTexture(nil, layer or "OVERLAY", nil, 6); r.t[i]:Hide() end
        -- hub35 review (2026-11-11, the user's gold ring on the pick): ONE mouse-less area frame, TOPLEFT on tl and BOTTOMRIGHT on br, and
        -- every edge's two points on that area alone (an edge's two points on two regions clashed: the top edge's right end on the power
        -- bar's top, the bottom edge's left end on the health bar's bottom)
        function r.place(tl, br, tlx, tly, brx, bry, px)
            local t = r.t
            if not r.area then r.area = CreateFrame("Frame", nil, parent); r.area:EnableMouse(false) end
            local a = r.area
            a:ClearAllPoints()
            a:SetPoint("TOPLEFT", tl, "TOPLEFT", tlx, tly); a:SetPoint("BOTTOMRIGHT", br, "BOTTOMRIGHT", brx, bry)
            for i = 1, 4 do t[i]:ClearAllPoints() end
            t[1]:SetPoint("TOPLEFT", a, "TOPLEFT", 0, 0); t[1]:SetPoint("TOPRIGHT", a, "TOPRIGHT", 0, 0); t[1]:SetHeight(px)
            t[2]:SetPoint("BOTTOMLEFT", a, "BOTTOMLEFT", 0, 0); t[2]:SetPoint("BOTTOMRIGHT", a, "BOTTOMRIGHT", 0, 0); t[2]:SetHeight(px)
            t[3]:SetPoint("TOPLEFT", a, "TOPLEFT", 0, 0); t[3]:SetPoint("BOTTOMLEFT", a, "BOTTOMLEFT", 0, 0); t[3]:SetWidth(px)
            t[4]:SetPoint("TOPRIGHT", a, "TOPRIGHT", 0, 0); t[4]:SetPoint("BOTTOMRIGHT", a, "BOTTOMRIGHT", 0, 0); t[4]:SetWidth(px)
        end
        function r.show(rr, g, b, a)
            for i = 1, 4 do r.t[i]:SetColorTexture(rr, g, b, a); r.t[i]:Show() end
            r.on = true
        end
        function r.hide() for i = 1, 4 do r.t[i]:Hide() end; r.on = false end
        return r
    end
    -- hub35: the entries in pick order - PadMap's own list (one truth with the bottom), else you + the party by its plain count
    function PF.units()
        if PF.pv() then return PF.PV_UNITS end                          -- hub79: the preview's full party
        local p = type(WC.padMap) == "table" and WC.padMap.party
        local list = type(p) == "table" and type(p.units) == "function" and call(p.units) or nil
        local out = {}
        if type(list) == "table" then
            for _, x in ipairs(list) do if type(x) == "string" and plainV(x) then out[#out + 1] = x end end
        end
        if #out == 0 then
            out[1] = "player"
            for i = 1, UF.partyCount() do out[#out + 1] = "party" .. i end
        end
        return out
    end
    -- hub38: the bottom's arrangement for [units] (PadMap m134; the user, 2026-11-11, after using 1428: "the pet should be to the right of
    -- the player"): you (+ the pet on your right) share the first row, which the top never draws (the HUD's own bars); the k party
    -- members fill the rows under it by the adaptive rule among themselves - the first f full rows (f = k up to 2, else 4 - k), the rest
    -- in pairs, left then right -> { { unit, row, side } } (rows from 0), the row count
    -- hub42 (the user, 2026-11-12): [at] = where the block stands. "left": ONE column in the top left, one member a row, party1..4 top to
    -- bottom (side "left"); "hud" (Party mode on): under the HUD bar, two a row - [party1][party2] / [party3][party4] (a lone last
    -- member on the left). The bottom screen's order: party1..4 by number, whatever order PadMap's list holds them in.
    function PF.layout(units, at)
        local party, seen = {}, {}
        for k = 1, math.min(#units, 6) do
            local unit = units[k]
            if type(unit) == "string" and unit:match("^party[1-4]$") and not seen[unit] then seen[unit] = true; party[#party + 1] = unit end
        end
        table.sort(party)
        local cells, rows = {}, 0
        -- (the user's answer, 2026-11-12: three members = [party1] alone on the first row - one column's bar, under the HP bar's left -
        -- then [party2][party3]; one [party1], two [party1][party2], four two rows of two)
        local full = (at == "hud" and #party == 3) and 1 or 0
        for j, unit in ipairs(party) do
            local row, side
            if at == "hud" and j <= full then row, side = j - 1, "left"
            elseif at == "hud" then
                local q = j - full - 1
                row, side = full + math.floor(q / 2), ((q % 2) == 0) and "left" or "right"
            else row, side = j - 1, "left" end
            cells[#cells + 1] = { unit = unit, row = row, side = side }
            if row + 1 > rows then rows = row + 1 end
        end
        return cells, rows
    end
    -- hub42: the HUD bar's place (Trail prd15 WC.prd.partyGeo, UI units from UIParent's CENTER: x = its HP bar's left, y = the top of the
    -- room under its bars) - the grid's first column has its bar under the HP bar's left. No Trail: the HUD's default place.
    function PF.geo()
        local P = WC.prd
        local g = type(P) == "table" and type(P.partyGeo) == "function" and call(P.partyGeo) or nil
        if type(g) == "table" and type(g.x) == "number" and type(g.y) == "number" then return g end
        return { x = -u(140), y = -u(350 + 57), top = -u(350), h = u(32), fallback = true }
    end
    -- party member i's row (1..4): made once, never destroyed; placed by PF.place
    function PF.frame(i)
        if PF.frames[i] then return PF.frames[i] end
        local f = CreateFrame("Frame", "WowCompanionUFParty" .. i, UIParent)
        f:SetSize(u(PF.BAR_X + PF.W_BAR + 30), u(PF.NAME_H + PF.HP + PF.GAP + PF.MP))
        f:SetPoint("TOPLEFT", UIParent, "TOPLEFT", u(PF.X), -u(PF.Y + (i - 1) * PF.PITCH))
        f:SetFrameStrata("LOW"); f:EnableMouse(false); f:Hide()
        f.unit = "party" .. i
        f.look = {}
        -- the bar (the target bar's builder: the HUD rim), the power under it
        f.hp = npBar(f, PF.W_BAR, PF.HP, "UI-HUD-CoolDownManager-Bar", true)
        f.hp:SetPoint("TOPLEFT", f, "TOPLEFT", u(PF.BAR_X), -u(PF.NAME_H))
        f.mp = npBar(f, PF.W_BAR, PF.MP, "UI-HUD-CoolDownManager-Bar", true)
        f.mp:SetPoint("TOPLEFT", f.hp, "BOTTOMLEFT", 0, -u(PF.GAP))
        -- the name above the bar's lip (the target bar's rule)
        f.name = text(f, PF.NAME); f.name:SetJustifyH("LEFT")
        f.name:SetPoint("BOTTOMLEFT", f.hp, "TOPLEFT", u(2), ur(PF.HP / 8) * 3 + u(2))
        -- the glyph slot (36 px, always kept), the LB glyph in it while Party mode is on
        f.glyph = f:CreateTexture(nil, "OVERLAY"); f.glyph:SetSize(u(PF.SLOT - 6), u(PF.SLOT - 6))
        f.glyph:SetPoint("CENTER", f, "TOPLEFT", u(PF.SLOT / 2), -u(PF.NAME_H + (PF.HP + PF.GAP + PF.MP) / 2)); f.glyph:Hide()
        f.lb = text(f, 11); f.lb:SetPoint("CENTER", f.glyph, "CENTER", 0, 0)
        -- the level in the HUD art's small box, the skull there when dead
        f.lvBox = CreateFrame("Frame", nil, f)
        f.lvBox:SetSize(u(PF.LV_W), u(PF.HP)); f.lvBox:SetPoint("RIGHT", f.hp, "LEFT", -u(6), 0)
        if not hudBox(f.lvBox, PF.HP) then
            local g = f.lvBox:CreateTexture(nil, "BACKGROUND"); g:SetAllPoints(f.lvBox); g:SetColorTexture(0.06, 0.055, 0.05, 0.94)
            edgeBox(f.lvBox, f.lvBox, 1, 0.42, 0.39, 0.33, 1, "BORDER", 0)
        end
        f.lvl = text(f.lvBox, 12); f.lvl:SetAllPoints(f.lvBox); f.lvl:SetJustifyH("CENTER"); f.lvl:SetTextColor(1, 0.83, 0.42)
        f.skull = f.lvBox:CreateTexture(nil, "ARTWORK"); f.skull:SetSize(u(15), u(15)); f.skull:SetPoint("CENTER", f.lvBox, "CENTER", 0, 0); f.skull:Hide()
        if not atlas(f.skull, "ui-hud-nameplates-levelindicator-skull") then f.skull:SetTexture("Interface\\TargetingFrame\\UI-TargetingFrame-Skull") end
        -- dead: a grey ground over the bar
        f.deadG = f.hp:CreateTexture(nil, "OVERLAY", nil, 5); f.deadG:SetAllPoints(f.hp); f.deadG:SetColorTexture(0.5, 0.5, 0.5, 0.35); f.deadG:Hide()
        -- the rings: 3 px outside the HUD frame (its lip: 3 texels up / left, 7 right, 8 down, the power bar's under the bar's)
        local kh, km = ur(PF.HP / 8), ur(PF.MP / 8)
        f.ring = PF.ring(f)
        f.ring.place(f.hp, f.mp, -3 * kh - u(3), 3 * kh + u(3), 7 * kh + u(3), -8 * km - u(3), u(2))
        -- your target, while Party mode is on: a small white chevron right of the bar (the pick is the gold ring)
        f.chev = f:CreateTexture(nil, "OVERLAY"); f.chev:SetSize(u(12), u(14)); f.chev:SetPoint("LEFT", f.hp, "RIGHT", 7 * kh + u(5), 0)
        f.chev:SetTexture("Interface\\ChatFrame\\ChatFrameExpandArrow"); pcall(function() f.chev:SetTexCoord(1, 0, 0, 1) end)
        f.chev:SetVertexColor(1, 1, 1); f.chev:Hide()
        f.look.k = K
        PF.frames[i] = f
        return f
    end
    -- hub40: a row made at another scale (K recomputed at PLAYER_ENTERING_WORLD after it was built): its inner offsets and sizes again
    -- at today's K (the bar's start, the power under it, the name, the glyph slot, the level box, the ring, the chevron, the fonts)
    function PF.rescale(f)
        if f.look.k == K then return end
        f.look.k = K
        local kh, km = ur(PF.HP / 8), ur(PF.MP / 8)
        f.hp:ClearAllPoints(); f.hp:SetPoint("TOPLEFT", f, "TOPLEFT", u(PF.BAR_X), -u(PF.NAME_H))
        f.mp:ClearAllPoints(); f.mp:SetPoint("TOPLEFT", f.hp, "BOTTOMLEFT", 0, -u(PF.GAP))
        f.name:ClearAllPoints(); f.name:SetPoint("BOTTOMLEFT", f.hp, "TOPLEFT", u(2), kh * 3 + u(2))
        f.glyph:SetSize(u(PF.SLOT - 6), u(PF.SLOT - 6)); f.glyph:ClearAllPoints()
        f.glyph:SetPoint("CENTER", f, "TOPLEFT", u(PF.SLOT / 2), -u(PF.NAME_H + (PF.HP + PF.GAP + PF.MP) / 2))
        f.lvBox:SetSize(u(PF.LV_W), u(PF.HP)); f.lvBox:ClearAllPoints(); f.lvBox:SetPoint("RIGHT", f.hp, "LEFT", -u(6), 0)
        f.skull:SetSize(u(15), u(15))
        f.ring.place(f.hp, f.mp, -3 * kh - u(3), 3 * kh + u(3), 7 * kh + u(3), -8 * km - u(3), u(2))
        f.chev:SetSize(u(12), u(14)); f.chev:ClearAllPoints(); f.chev:SetPoint("LEFT", f.hp, "RIGHT", 7 * kh + u(5), 0)
        pcall(function()
            setFont(f.name, u(PF.NAME), "OUTLINE"); setFont(f.lb, u(11), "OUTLINE"); setFont(f.lvl, u(12), "OUTLINE")   -- uf23
        end)
    end
    -- hub35: a row's place in the block (its row, its side) and its bar's width; only when it changed
    -- hub40 (the user, 2026-11-12, "a mile long"): one column's bar whatever the side (min(W_BAR, the column's room), never W_FULL's
    -- old two-column span), and the place keyed on K too, so a scale recomputed at PLAYER_ENTERING_WORLD re-sizes a row made before it
    -- (its size, its two bars' width AND height, all from today's K; before, a row kept the scale it was made with until it moved)
    -- hub42: [g] = PF.geo() while the block stands under the HUD (Party mode), nil in the top-left column; our own plain frames only (no
    -- secure frame is moved: this runs in fights too)
    -- hub85 THE ROWS PART ROUND THE SWIRL (the user, 2026-12-01: "Split around the swirl: rows part left and right, leaving a gap for the
    -- swirl"): single screen mode on (PadMap m199's word) and the block under the HUD - the left column ends SPLIT_HALF left of the
    -- screen's middle, the right one starts SPLIT_HALF right of it (the app's swirl hub, 96 px at the bottom centre, and 16 px each side)
    PF.SPLIT_HALF = 64
    function PF.split()
        local pm = WC.padMap
        return type(pm) == "table" and type(pm.single) == "function" and call(pm.single) == true
    end
    function PF.place(f, row, side, g)
        -- uf23: the left column by the layout (its entry in the key: a change places it again)
        local e = (not g) and layOf("party") or nil
        local split = g ~= nil and PF.split()                             -- hub85
        local key = row .. side .. "@" .. tostring(K) .. (g and string.format(":%.2f,%.2f", g.x, g.y) or "") ..
                    (e and string.format("|%d,%d,%d", e.dx or 0, e.dy or 0, e.s or 100) or "") .. (split and "|split" or "")
        if f.look.place == key then return end
        f.look.place, f.look.row, f.look.side, f.look.at = key, row, side, g and "hud" or "left"
        local w = math.min(PF.W_BAR, PF.COL_W - PF.BAR_X - 30)
        local dx = (side == "right") and (PF.COL_W + PF.COL_GAP) or 0
        f:ClearAllPoints()
        if g and split then
            -- hub85: the two columns either side of the swirl (the row's frame is BAR_X + its bar + 30 wide)
            pcall(f.SetScale, f, 1)
            local x = (side == "right") and u(PF.SPLIT_HALF) or -u(PF.SPLIT_HALF + PF.BAR_X + w + 30)
            f:SetPoint("TOPLEFT", UIParent, "CENTER", x, g.y - u(row * PF.PITCH))
        elseif g then
            pcall(f.SetScale, f, 1)
            f:SetPoint("TOPLEFT", UIParent, "CENTER", g.x - u(PF.BAR_X) + u(dx), g.y - u(row * PF.PITCH))
        else
            -- uf23: the column's top-left at its spot plus the entry, the rows at s % round it (offsets in the row's own scaled units)
            local sc = layScale(e)
            local ax, ay = PF.X + ((e and e.dx) or 0), PF.Y + ((e and e.dy) or 0)
            pcall(f.SetScale, f, sc)
            f:SetPoint("TOPLEFT", UIParent, "TOPLEFT", u(ax) / sc + u(dx), -u(ay) / sc - u(row * PF.PITCH))
        end
        f:SetSize(u(PF.BAR_X + w + 30), u(PF.NAME_H + PF.HP + PF.GAP + PF.MP))
        f.hp:SetSize(u(w), u(PF.HP)); f.mp:SetSize(u(w), u(PF.MP))
        PF.rescale(f)
        f.look.w = w
    end
    -- uf23 THE TARGET BAR AND THE PARTY BLOCK AS LAYOUT PIECES (Hub's editor below gathers them; anchors 1080-line pixels from the top-left)
    UF.layTarget = {
        id = "target", link = "compass", sn = UF.S_MIN, sx = UF.S_MAX, ss = UF.S_STEP,
        -- where an entry counts from: the bar's top-left under the compass at the compass's DEFAULT place
        base = function()
            local top0, h0 = compassSpec()
            return screenW() / 2 + TB.SHIFT - TB.W / 2, top0 + h0 + 6
        end,
        -- with no entry: under the compass where it stands now (its layout entry; its scale grows it down)
        follow = function()
            local top0, h0 = compassSpec()
            local ce = layOf("compass")
            local cs = ((ce and tonumber(ce.s)) or 100) / 100
            return screenW() / 2 + ((ce and ce.dx) or 0) + TB.SHIFT - TB.W / 2, top0 + ((ce and ce.dy) or 0) + h0 * cs + 6
        end,
        size = function(en) local sc = layScale(en); return TB.W * sc, (TB.NAME + 2 + TB.HP) * sc end,
        off = function() return 0, 0 end,
        on = function() return UF.target == true end,
        apply = function() pcall(UF.placeTarget) end,
    }
    UF.layParty = {
        id = "party", sn = UF.S_MIN, sx = UF.S_MAX, ss = UF.S_STEP,
        base = function() return PF.X, PF.Y end,
        -- the whole column (four members), whatever the group is now
        size = function(en) local sc = layScale(en); return PF.COL_W * sc, 4 * PF.PITCH * sc end,
        off = function() return 0, 0 end,
        on = function() return UF.party == true and PF.at ~= "hud" and (UF.partyCount() or 0) > 0 end,
        -- hub58: listed while turned on (and not under the HUD), a group or not: it can be placed before the group forms
        want = function() return UF.party == true and PF.at ~= "hud" end,
        apply = function() for _, f in pairs(PF.frames) do if f.look then f.look.place = nil end end end,
    }
    -- Party mode's word (PadMap's exports): on, the picked unit, the LB button of each unit, Select's state, the one range answer
    function PF.mode()
        local p = type(WC.padMap) == "table" and WC.padMap.party
        if type(p) ~= "table" then return { on = false, lb = {} } end
        local box = type(p.box) == "function" and call(p.box) or nil
        local lb = type(p.lb) == "function" and call(p.lb) or nil
        -- hub79: the preview - Party mode's look (the lit tab, the LB glyphs), no pick, no range
        -- (the In combat tab's preview: a fight out of Party mode - the block as Party mode off lays it)
        local pv = PF.pvGet()
        if pv and pv.party == true then return { on = true, lb = type(lb) == "table" and lb or {}, sel = "bound", pv = true } end
        if pv then return { on = false, lb = type(lb) == "table" and lb or {}, sel = type(p.selWant) == "function" and call(p.selWant) or nil,
                            rng = type(p.rng) == "function" and p.rng or nil } end
        return { on = type(p.on) == "function" and bool(p.on) == true, pick = type(box) == "table" and box.u or nil,
                 lb = type(lb) == "table" and lb or {}, sel = type(p.selWant) == "function" and call(p.selWant) or nil,
                 rng = type(p.rng) == "function" and p.rng or nil }
    end
    function UF.partyCount()
        if PF.pv() then return 4 end                                     -- hub79
        if bool(IsInRaid) then return 0 end
        local n = call(GetNumSubgroupMembers)
        return plainV(n) and type(n) == "number" and math.min(4, n) or 0
    end
    -- hub35: what shows - the party members' cells (none: a raid, our switch off, solo) and the tab's rows (the block's; one while solo
    -- with Party mode on, so the tab still says it is on)
    -- hub42: laid out where the block stands now (PF.at; it moves only while unseen, PF.fadeTick); the tab only under the HUD
    function UF.partyCells(pm)
        if not UF.party or (bool(IsInRaid) and not pm.pv) then return {}, 0, 0 end
        local cells, rows = PF.layout(PF.units(), PF.at)
        local tab = 0
        if PF.at == "hud" then tab = math.max(rows, 1) end
        return cells, rows, tab
    end
    -- hub79: a placeholder row (no unit read): "Party <i>", its class colour, your level, the bars plain and full-ish
    function PF.pvRow(f, pm)
        local i = tonumber(f.unit:sub(6)) or 1
        local word = (type(PARTY) == "string" and plainV(PARTY) and PARTY ~= "") and PARTY or "Party"
        setText(f.name, word .. " " .. i)
        local cls = PF.PV_CLS[i] or "WARRIOR"
        local c = (C_ClassColor and call(C_ClassColor.GetClassColor, cls)) or (type(RAID_CLASS_COLORS) == "table" and RAID_CLASS_COLORS[cls])
        if type(c) == "table" and type(c.r) == "number" then f.name:SetTextColor(c.r, c.g, c.b) else f.name:SetTextColor(1, 0.82, 0) end
        local lv = call(UnitLevel, "player")
        if plainV(lv) and type(lv) == "number" and lv > 0 then setText(f.lvl, lv) else setText(f.lvl, "") end
        local hc = type(PRD.HEALTH_RGB) == "table" and PRD.HEALTH_RGB or { 0.12, 0.86, 0.12 }
        paint(f.hp, hc[1], hc[2], hc[3])
        local tok = (cls == "WARRIOR") and "RAGE" or "MANA"
        local pc = (type(PRD.POWER) == "table" and PRD.POWER[tok]) or (type(PowerBarColor) == "table" and PowerBarColor[tok]) or nil
        if type(pc) == "table" then
            local r, g, bl = pc[1] or pc.r, pc[2] or pc.g, pc[3] or pc.b
            if type(r) == "number" then paint(f.mp, r, g, bl) end
        end
        pcall(f.hp.SetMinMaxValues, f.hp, 0, 1); pcall(f.hp.SetValue, f.hp, PF.PV_HP[i] or 1)
        pcall(f.mp.SetMinMaxValues, f.mp, 0, 1); pcall(f.mp.SetValue, f.mp, PF.PV_MP[i] or 1)
        f.look.dead, f.look.dim = false, false
        f.deadG:Hide(); f.skull:Hide(); f.lvl:Show()
        f:SetAlpha(PF.fa or 1)
        local key = pm.lb["p" .. i]
        setGlyph(f.glyph, f.lb, key, pm.lb.fb)
        f.look.glyph = key
        f.ring.hide(); f.look.ring = nil
        f.look.chev = false; f.chev:Hide()
        f:Show()
    end
    function PF.row(f, pm)
        if pm.pv then return PF.pvRow(f, pm) end                         -- hub79
        local unit = f.unit
        setText(f.name, call(UnitName, unit) or "")
        local r, g, b = classRGB(unit)
        if r then f.name:SetTextColor(r, g, b) else f.name:SetTextColor(1, 0.82, 0) end
        local lv = call(UnitLevel, unit)
        if plainV(lv) and type(lv) == "number" and lv < 0 then f.lvl:SetText("??") else setText(f.lvl, lv) end
        -- the health in the HUD's own green, set every step (the colour is never left to a past paint)
        local hc = type(PRD.HEALTH_RGB) == "table" and PRD.HEALTH_RGB or { 0.12, 0.86, 0.12 }
        paint(f.hp, hc[1], hc[2], hc[3])
        feed(f.hp, f.mp, unit)
        local online = bool(UnitIsConnected, unit)
        local dead = bool(UnitIsDeadOrGhost, unit)
        local near = nil
        if unit ~= "player" and pm.rng then
            local v = call(pm.rng, unit)
            if v == false then near = false end
        end
        f.look.dead = dead == true
        if dead then f.deadG:Show(); f.skull:Show(); f.lvl:Hide() else f.deadG:Hide(); f.skull:Hide(); f.lvl:Show() end
        f.look.dim = online == false or near == false
        f:SetAlpha((f.look.dim and PF.DIM or 1) * (PF.fa or 1))                -- hub42: times the block's fade
        -- the LB glyph in its slot while Party mode is on (the slot stays, empty, while it is off); hub76: the friendly bumper's word
        -- hub96: the app's overlay draws the glyph, the gold ring and the chevron in single screen mode (PF.ovl): none of ours then
        local own = not PF.ovl
        local key = (pm.on and own) and (pm.lb["p" .. unit:sub(6)]) or nil
        setGlyph(f.glyph, f.lb, key, pm.lb.fb)
        f.look.glyph = key
        local isTarget = bool(UnitIsUnit, unit, "target")
        if pm.on and own and pm.pick == unit then f.ring.show(PF.GOLD[1], PF.GOLD[2], PF.GOLD[3], 0.95); f.look.ring = "gold"
        elseif not pm.on and isTarget then f.ring.show(1, 1, 1, 0.75); f.look.ring = "white"
        else f.ring.hide(); f.look.ring = nil end
        f.look.chev = (pm.on and own and isTarget) == true
        if f.look.chev then f.chev:Show() else f.chev:Hide() end
        f:Show()
    end
    -- hub38 THE GAME'S SIDE TAB (the user, 2026-11-11: "It needs to use wow assets and sit outside of the player brand look more like its
    -- attached to the side of the screen"): [name]'s atlas in three slices on [t] (the top and bottom TAB_CAP of the art at their own
    -- aspect, the middle stretched), so a tall narrow tab keeps the art's bevelled corners; the art's open (left) side on the screen's
    -- edge. -> the slices, else one stretched texture (no atlas info), else an empty list (no art: the glyphs alone, never a drawn box)
    function PF.sideTab(t, name, layer, sub)
        local info
        if type(C_Texture) == "table" and type(C_Texture.GetAtlasInfo) == "function" then
            local ok, i = pcall(C_Texture.GetAtlasInfo, name)
            if ok and type(i) == "table" and i.file and type(i.leftTexCoord) == "number" and tonumber(i.width) and tonumber(i.height) then info = i end
        end
        if not info then
            local x = t:CreateTexture(nil, layer, nil, sub)
            if atlas(x, name) then x:SetAllPoints(t); return { x } end
            x:Hide()
            return {}
        end
        local L, R, Tt, B, c = info.leftTexCoord, info.rightTexCoord, info.topTexCoord, info.bottomTexCoord, PF.TAB_CAP
        local capR = (tonumber(info.height) * c) / tonumber(info.width)
        local capPx = u(PF.TAB_W) * capR
        local function piece(r0, r1)
            local x = t:CreateTexture(nil, layer, nil, sub)
            x:SetTexture(info.file)
            x:SetTexCoord(L, R, Tt + (B - Tt) * r0, Tt + (B - Tt) * r1)
            return x
        end
        local top, bot, mid = piece(0, c), piece(1 - c, 1), piece(c, 1 - c)
        top:SetPoint("TOPLEFT", t, "TOPLEFT", 0, 0); top:SetPoint("TOPRIGHT", t, "TOPRIGHT", 0, 0); top:SetHeight(capPx)
        bot:SetPoint("BOTTOMLEFT", t, "BOTTOMLEFT", 0, 0); bot:SetPoint("BOTTOMRIGHT", t, "BOTTOMRIGHT", 0, 0); bot:SetHeight(capPx)
        mid:SetPoint("TOPLEFT", top, "BOTTOMLEFT", 0, 0); mid:SetPoint("BOTTOMRIGHT", bot, "TOPRIGHT", 0, 0)
        top.capR, bot.capR = capR, capR
        return { top, mid, bot }
    end
    PF.TAB_ART, PF.TAB_LIT = "common-sidetab-c60-2x", "common-sidetab-selected-c60-2x"
    -- THE TOP SELECT TAB (party_design.md E, decision 2): left of the column, its full height; off (Select bound), on (lit, the B glyph
    -- under the Select glyph), not bound (the glyph at 40 %, a lock); no words. hub38: the game's side tab flush on the screen's left
    -- edge (x 0), lit by the game's selected side tab over it; no drawn fill or edge
    function PF.tabMake()
        if PF.tab then return PF.tab end
        local t = CreateFrame("Frame", "WowCompanionUFPartyTab", UIParent)
        t:SetFrameStrata("LOW"); t:EnableMouse(false); t:Hide()
        t:SetWidth(u(PF.TAB_W))                                         -- (hub42: placed by PF.tabStep, beside the block under the HUD)
        t.base = PF.sideTab(t, PF.TAB_ART, "BACKGROUND", 0)
        t.lit = PF.sideTab(t, PF.TAB_LIT, "BORDER", 1)
        t.sel = t:CreateTexture(nil, "ARTWORK"); t.sel:SetSize(u(PF.TAB_W - 2), u(PF.TAB_W - 2)); t.sel:SetPoint("TOP", t, "TOP", 0, -u(4))
        t.selW = text(t, 11); t.selW:SetPoint("CENTER", t.sel, "CENTER", 0, 0)
        t.b = t:CreateTexture(nil, "ARTWORK"); t.b:SetSize(u(PF.TAB_W - 6), u(PF.TAB_W - 6)); t.b:SetPoint("TOP", t.sel, "BOTTOM", 0, -u(3)); t.b:Hide()
        t.lock = t:CreateTexture(nil, "OVERLAY"); t.lock:SetSize(u(12), u(14)); t.lock:SetPoint("BOTTOM", t, "BOTTOM", 0, u(3)); t.lock:Hide()
        if not atlas(t.lock, "Forge-Lock") then t.lock:SetTexture("Interface\\LFGFrame\\UI-LFG-ICON-LOCK") end
        PF.tabGlyphs(t)
        t.k = K
        PF.tab = t
        return t
    end
    -- hub101: the tab's two glyphs in the glyph set of now (Select: Nintendo's Minus, Xbox's View, PlayStation's Share, as the app's
    -- Glyphs.select; B's under it) - the tab is made once, so asked again at every step and drawn again only when the set changed
    PF.SEL_GLYPHS = { rev = { "Gamepad_Rev_Minus_64", "Gamepad_Gen_Minus_64" },
                      ltr = { "Gamepad_Ltr_View_64", "Gamepad_Ltr_Minus_64", "Gamepad_Gen_Minus_64" },
                      shp = { "Gamepad_Shp_Share_64", "Gamepad_Ltr_View_64", "Gamepad_Ltr_Minus_64", "Gamepad_Gen_Minus_64" } }
    function PF.tabGlyphs(t)
        local gs = glyphSet()
        if t.gset == gs then return end
        t.gset = gs
        t.hasSel = false
        for _, a in ipairs(PF.SEL_GLYPHS[gs]) do if atlas(t.sel, a) then t.hasSel = true break end end
        if t.hasSel then t.sel:Show(); t.selW:SetText("") else t.sel:Hide(); t.selW:SetText("-") end
        t.hasB = false
        for _, a in ipairs(glyphAtlas("PAD2")) do if atlas(t.b, a) then t.hasB = true break end end
        PF.tabLook = nil                                                -- (B's glyph shown or hidden by the look, just after)
    end
    -- hub41 (the user, 2026-11-12, the top screen's party renders): the tab made at another scale (K recomputed at PLAYER_ENTERING_WORLD
    -- after it was built) - its place beside the first row, its width, the side tab's cap slices, the glyphs, the lock again at today's K
    function PF.tabScale(t)
        if t.k == K then return end
        t.k = K
        t.at = nil                                                      -- (its place again at today's K: PF.tabStep)
        t:SetWidth(u(PF.TAB_W))
        for _, parts in ipairs({ t.base, t.lit }) do
            local top, bot = parts[1], parts[3]
            if top and bot and top.capR then top:SetHeight(u(PF.TAB_W) * top.capR); bot:SetHeight(u(PF.TAB_W) * bot.capR) end
        end
        t.sel:SetSize(u(PF.TAB_W - 2), u(PF.TAB_W - 2)); t.sel:ClearAllPoints(); t.sel:SetPoint("TOP", t, "TOP", 0, -u(4))
        t.b:SetSize(u(PF.TAB_W - 6), u(PF.TAB_W - 6)); t.b:ClearAllPoints(); t.b:SetPoint("TOP", t.sel, "BOTTOM", 0, -u(3))
        t.lock:SetSize(u(12), u(14)); t.lock:ClearAllPoints(); t.lock:SetPoint("BOTTOM", t, "BOTTOM", 0, u(3))
        pcall(function() setFont(t.selW, u(11), "OUTLINE") end)
    end
    -- hub42 (the user's pick B, 2026-11-12): only while the block stands under the HUD (Party mode), at its LEFT edge - the tab's right
    -- side TAB_GAP left of the first column's glyph slot, its top level with the first row's name, the rows' full height (one row's
    -- while solo); no tab in the top-left column (Party mode off) and none on the screen's edge any more
    function PF.tabStep(rows, pm, g)
        local want = rows > 0 and (WC.partyOk == true or pm.pv == true) and PF.at == "hud" and g ~= nil
        if not want then
            if PF.tab then PF.tab:Hide() end
            PF.tabLook = nil
            return
        end
        local t = PF.tabMake()
        PF.tabGlyphs(t)
        PF.tabScale(t)
        -- solo (no party row: the user's answer, 2026-11-12): beside the [me][pet] row instead - TAB_GAP + the HP bar's left rim left of
        -- it, the HUD bars' height and a little (SOLO_PAD over and under)
        local solo = (PF.rows or 0) == 0
        local top = solo and type(g.top) == "number" and type(g.h) == "number"
        local at = string.format("%.2f,%.2f,%s@%s", g.x, g.y, top and string.format("%.2f", g.top) or "-", tostring(K))
        if t.at ~= at then
            t.at = at
            t:ClearAllPoints()
            if top then t:SetPoint("TOPRIGHT", UIParent, "CENTER", g.x - u(PF.TAB_GAP + PF.SOLO_RIM), g.top + u(PF.SOLO_PAD))
            else t:SetPoint("TOPRIGHT", UIParent, "CENTER", g.x - u(PF.BAR_X + PF.TAB_GAP), g.y - u(PF.NAME_H - 4)) end
        end
        if top then t:SetHeight(g.h + u(2 * PF.SOLO_PAD))
        else t:SetHeight(u(rows * PF.PITCH - (PF.PITCH - PF.HP - PF.GAP - PF.MP) + 4)) end
        t.solo = top and true or false
        t:SetAlpha(PF.fa or 1)
        -- (lit through its fade out too: Party mode just went off, the block leaving)
        local look = (pm.on or PF.fdir == -1) and "on" or (pm.sel == "bound" and "off" or "unbound")
        if look ~= PF.tabLook then
            PF.tabLook = look
            -- hub38: lit = the game's selected side tab over the plain one; off / not bound: the plain one alone, dimmer while not bound
            for _, x in ipairs(t.base) do x:SetAlpha(look == "unbound" and 0.6 or 1); x:Show() end
            for _, x in ipairs(t.lit) do if look == "on" then x:Show() else x:Hide() end end
            t.sel:SetAlpha(look == "unbound" and 0.4 or 1); t.selW:SetAlpha(look == "unbound" and 0.4 or 1)
            if look == "on" and t.hasB then t.b:Show() else t.b:Hide() end
            if look == "unbound" then t.lock:Show() else t.lock:Hide() end
        end
        t:Show()
    end
    -- hub42: draw the block where it stands (PF.at), at the fade's alpha; under the HUD it tells Trail the room it takes (prd15
    -- WC.prd.partyRoom: the HUD's aura row moves under it, as it moved under the pet strip)
    function PF.draw(pm)
        PF.ovl = PF.overlay(pm)                                          -- hub96: before the rows (PF.row reads it)
        local cells, rows, tab = UF.partyCells(pm)
        -- (a re-place under the HUD waits for the fade's bottom: the held place until then)
        local g = (PF.at == "hud") and ((PF.regeo and PF.g) or PF.geo()) or nil
        local at = {}
        for _, c in ipairs(cells) do at[tonumber(c.unit:sub(6))] = c end
        for i = 1, 4 do
            local c = at[i]
            local f = c and PF.frame(i) or PF.frames[i]
            if f then
                if c then PF.place(f, c.row, c.side, g); PF.row(f, pm) else f:Hide() end
            end
        end
        PF.cells, PF.rows, PF.g = cells, rows, g
        PF.tabStep(tab, pm, g)                                           -- (PF.rows set first: the solo tab reads it)
        PF.geoStep(pm)                                                   -- hub96
    end
    -- hub96 THE APP'S PARTY OVERLAY (the user's picks, 2026-12-07: "The overlay draws them" and "Show where uncovered"): in single screen
    -- mode with Party mode on (its block under the HUD, split round the swirl: PF.split) the app lays a see-through window over each of
    -- these rows - our frames still draw the name, the level and the two bars, the app adds the gold pick ring, the LB glyph, the target
    -- chevron and the touch. PF.ovl = that overlay is on (PF.row then draws none of those three). The "pfgeo" document is LAYOUT ONLY:
    -- each shown row's unit, its frame's rect and its two bars' rects (1080-line px from the top-left, ActionBar's NB.frameRect of OUR
    -- own plain frames), the screen's size, and which row's unit is your target (UnitIsUnit, plain). Never a health or power value, never
    -- a read of the game's own frames. Sent when it changes (and every RESYNC_S while on, for an app that started after it); off = one
    -- bare document.
    PF.GEO = { key = nil, at = -1e9, RESYNC_S = 5 }
    function PF.overlay(pm)
        return pm.on == true and not pm.pv and PF.at == "hud" and PF.want == "hud" and PF.split() == true
    end
    function PF.geoDoc(pm)
        local NB = rawget(WC, "nbar")
        if not PF.ovl or type(NB) ~= "table" or type(NB.frameRect) ~= "function" then return { type = "pfgeo", v = HV } end
        local W, H = 1920, 1080
        if type(NB.topScreen) == "function" then
            local ok, w, h = pcall(NB.topScreen)
            if ok and type(w) == "number" and type(h) == "number" and w > 0 and h > 0 then W, H = w, h end
        end
        local function box(x)
            local ok, r = pcall(NB.frameRect, x, true)
            if not (ok and type(r) == "table") then return nil end
            return { x = math.floor(r.x + 0.5), y = math.floor(r.y + 0.5), w = math.floor(r.w + 0.5), h = math.floor(r.h + 0.5) }
        end
        local rows, tg = {}, nil
        for i = 1, 4 do
            local f = PF.frames[i]
            if f and f:IsShown() then
                local fr, hp, mp = box(f), box(f.hp), box(f.mp)
                if fr and hp and mp then
                    rows[#rows + 1] = { u = f.unit, f = fr, hp = hp, mp = mp }
                    if bool(UnitIsUnit, f.unit, "target") == true then tg = f.unit end
                end
            end
        end
        return { type = "pfgeo", v = HV, on = 1, W = math.floor(W + 0.5), H = math.floor(H + 0.5), r = rows, tg = tg }
    end
    function PF.geoKey(d)
        if d.on ~= 1 then return "off" end
        local s = d.W .. "x" .. d.H .. ":" .. tostring(d.tg)
        for _, r in ipairs(d.r) do
            s = s .. "|" .. r.u .. string.format(" %d,%d,%d,%d %d,%d,%d,%d %d,%d,%d,%d", r.f.x, r.f.y, r.f.w, r.f.h,
                r.hp.x, r.hp.y, r.hp.w, r.hp.h, r.mp.x, r.mp.y, r.mp.w, r.mp.h)
        end
        return s
    end
    function PF.geoStep(pm)
        local G = PF.GEO
        local d = PF.geoDoc(pm)
        local key = PF.geoKey(d)
        local t = (type(GetTime) == "function" and call(GetTime)) or 0
        if key == G.key and not (key ~= "off" and t - G.at >= G.RESYNC_S) then return end
        if key == "off" and G.key == nil then G.key = key; return end             -- (never on yet: nothing to take back)
        local changed = key ~= G.key
        G.key, G.at = key, t
        WC.send(WC.encode(d))
        -- a change goes out now; the resync rides the next flush (no ~60 KB pad of its own)
        if changed then
            if type(WC.pushThrottled) == "function" then WC.pushThrottled() elseif type(WC.push) == "function" then WC.push() end
        end
    end
    -- the room the rows WILL take under the HUD (from the moment Party mode is wanted, so Trail's on-screen guard knows its lift before
    -- the fade's bottom): the rows' height and the last row's ring under it (RING_PAD); 0 out of Party mode / solo / a raid / switched off
    function PF.roomStep()
        local rows = 0
        if PF.want == "hud" and UF.party and (not bool(IsInRaid) or PF.pv()) then
            local _, r = PF.layout(PF.units(), "hud")
            rows = r
        end
        local room = rows > 0 and u(rows * PF.PITCH - (PF.PITCH - PF.NAME_H - PF.HP - PF.GAP - PF.MP) + PF.RING_PAD) or 0
        if room ~= PF.room then
            PF.room = room
            local P = WC.prd
            if type(P) == "table" and type(P.partyRoom) == "function" then pcall(P.partyRoom, room) end
        end
    end
    local function geoMoved(a, b)
        if not (a and b) then return false end
        return math.abs(a.x - b.x) > 0.01 or math.abs(a.y - b.y) > 0.01 or math.abs((a.top or 0) - (b.top or 0)) > 0.01
    end
    function PF.anyShown()
        for i = 1, 4 do local f = PF.frames[i]; if f and f:IsShown() then return true end end
        return PF.tab ~= nil and PF.tab:IsShown() == true
    end
    -- hub42 THE SEAMLESS MOVE (the user, 2026-11-12: "fade out of the left column and fade back in UNDER the player's HUD bar"): the block
    -- fades out (FADE_S), moves while unseen, fades in (FADE_S); the reverse when Party mode goes off. Alpha only, on our own plain
    -- frames (allowed in a fight); a turn back mid-fade fades in where it stands. Nothing shown: it moves at once.
    function PF.fadeTick(el)
        if not PF.fdir then return end
        PF.fa = (PF.fa or 1) + PF.fdir * (tonumber(el) or 0) / PF.FADE_S
        if PF.fdir < 0 and PF.fa <= 0 then
            PF.fa, PF.fdir = 0, 1
            PF.at = PF.want or PF.at
            PF.regeo = nil
            PF.draw(PF.mode())                                           -- moved while unseen
        elseif PF.fdir > 0 and PF.fa >= 1 then
            PF.fa, PF.fdir = 1, nil
        end
        for i = 1, 4 do
            local f = PF.frames[i]
            if f and f:IsShown() then f:SetAlpha((f.look.dim and PF.DIM or 1) * PF.fa) end
        end
        if PF.tab and PF.tab:IsShown() then PF.tab:SetAlpha(PF.fa) end
    end
    function UF.partyStep()
        local pm = PF.mode()
        PF.want = (pm.on and (WC.partyOk == true or pm.pv == true)) and "hud" or "left"
        if PF.at == nil then PF.at = PF.want end
        PF.roomStep()                                                    -- (before the geometry: the guard's lift reads it)
        if PF.want ~= PF.at then
            if PF.fdir ~= -1 then
                if PF.anyShown() then PF.fdir = -1
                else PF.at, PF.fa, PF.fdir = PF.want, 0, 1 end              -- nothing shown: moved at once, faded in there
            end
        elseif PF.fdir == -1 and not PF.regeo then
            PF.fdir = 1                                                  -- turned back mid-fade: in again where it stands
        elseif PF.at == "hud" and not PF.regeo and geoMoved(PF.g, PF.geo()) and PF.anyShown() then
            PF.regeo, PF.fdir = true, -1                                 -- the HUD's place changed (the guard's lift, the scale, the pips): out, re-placed, in
        end
        PF.draw(pm)
    end

    -- uf18: the spyglass (the game's INV_Misc_Spyglass_02) on a glyph's lower right corner, a thin black edge round it; size in UI units
    local function glassOn(parent, corner, size)
        size = snap(size)
        local bd = parent:CreateTexture(nil, "OVERLAY", nil, 1)
        bd:SetColorTexture(0, 0, 0, 0.9); bd:SetSize(size + 2 * PX, size + 2 * PX)
        local ic = parent:CreateTexture(nil, "OVERLAY", nil, 2)
        ic:SetSize(size, size); ic:SetTexture("Interface\\Icons\\INV_Misc_Spyglass_02"); ic:SetTexCoord(0.07, 0.93, 0.07, 0.93)
        local d = snap(size * 0.2)
        ic:SetPoint("CENTER", corner, "BOTTOMRIGHT", -d, d); bd:SetPoint("CENTER", ic, "CENTER", 0, 0)
        return ic, bd
    end
    -- uf18 THE HEAD: the name above the bar, the bar, the level box (the skull for ??, the elite / rare dragon behind it) and the plate's
    -- own icons (Trail ag2's quest '!': the user, 2026-11-13, "the skull and ! should be moving to the top as well"; uf25: Trail's AVOID
    -- skull is gone, the user 2026-11-17: "the Skull above mobs is confusing, I think we need to scrap that") - built the same for the
    -- target bar and for the fly's copy, so the copy that leaves the plate IS the bar that lands
    local function buildHead(f)
        -- the name above the bar, centred
        f.name = text(f, 16); f.name:SetJustifyH("CENTER")
        f.hp = npBar(f, TB.W, TB.HP, "UI-HUD-CoolDownManager-Bar", true)
        f.hp:SetPoint("TOPLEFT", f, "TOPLEFT", 0, -u(TB.NAME + 2))
        -- uf7 (the user: "The name shouldn't sit behind the border"): the name above the bar's lip (3 texels of the HUD art over the bar)
        f.name:SetPoint("BOTTOM", f.hp, "TOP", 0, ur(TB.HP / 8) * 3 + u(3))
        f.pct = text(f.hp, 12); f.pct:SetPoint("RIGHT", f.hp, "RIGHT", -u(6), 0)
        -- the level shield on the left: its own dark box in a gold rim, the level in gold (the skull for ??); the elite / rare dragon behind
        f.shield = CreateFrame("Frame", nil, f)
        f.shield:SetPoint("RIGHT", f.hp, "LEFT", -u(14), 0)
        f.shield:SetSize(u(TB.HP + 6), u(TB.HP))                           -- uf7: the bar's height, so its frame lines up with the bar's
        if not hudBox(f.shield, TB.HP) then
            local sg = f.shield:CreateTexture(nil, "BACKGROUND"); sg:SetAllPoints(f.shield); sg:SetColorTexture(0.17, 0.13, 0.09, 0.95)
            edgeBox(f.shield, f.shield, 2, 0.72, 0.58, 0.35, 1, "BORDER", 0)
        end
        f.lvl = text(f.shield, 14); f.lvl:SetShadowOffset(0, 0)
        f.lvl:SetAllPoints(f.shield); f.lvl:SetJustifyH("CENTER"); f.lvl:SetJustifyV("MIDDLE"); f.lvl:SetTextColor(1, 0.83, 0.42)
        f.skull = f.shield:CreateTexture(nil, "ARTWORK"); f.skull:SetSize(u(20), u(20)); f.skull:SetPoint("CENTER", f.shield, "CENTER", 0, 0); f.skull:Hide()
        if not atlas(f.skull, "ui-hud-nameplates-levelindicator-skull") then f.skull:SetTexture("Interface\\TargetingFrame\\UI-TargetingFrame-Skull") end
        f.cls = f:CreateTexture(nil, "BACKGROUND", nil, -5); f.cls:SetSize(u(48), u(48)); f.cls:SetPoint("CENTER", f.shield, "CENTER", -u(4), u(2)); f.cls:Hide()
        -- uf18: the plate's icon rides with the target, right of its name (Trail's own atlas: smallquestbang; uf25: no skull)
        f.q = f:CreateTexture(nil, "OVERLAY"); f.q:SetSize(u(TB.ICON_Q), u(TB.ICON_Q)); f.q:Hide()
        atlas(f.q, "smallquestbang")
    end
    -- uf18: the icon right of the name: the '!' (uf25: the skull before it is gone)
    local function headIcons(f, q)
        if q then f.q:ClearAllPoints(); f.q:SetPoint("LEFT", f.name, "RIGHT", u(6), 0); f.q:Show() else f.q:Hide() end
    end
    local function buildTarget()
        if TB.f then return TB.f end
        local f = CreateFrame("Frame", "WowCompanionUFTarget", UIParent)
        f:SetSize(u(TB.W), u(TB.NAME + 2 + TB.HP))
        f:SetFrameStrata(TB.STRATA); f:SetFrameLevel(TB.LVL); f:EnableMouse(false); f:Hide()      -- uf22: over the plate's arrow / glyph
        TB.f = f
        buildHead(f)
        f.mark = f:CreateTexture(nil, "OVERLAY"); f.mark:SetSize(u(22), u(22)); f.mark:SetPoint("LEFT", f.hp, "RIGHT", u(7), 0)
        f.mark:SetTexture("Interface\\TargetingFrame\\UI-RaidTargetingIcons"); f.mark:Hide()
        -- uf18 (the user, 2026-11-13: "I dont like the current Y button visual on the target plates I think that it should go back to just
        -- being the Y glyph there maybe with the magnifying glass in its corner"): no box any more - the GAME'S own Y glyph (its atlas on
        -- our texture: WC.tgPrompt, PadMap's one glyph rule) with a small spyglass on its lower right corner (TB.PROMPT / TB.GLASS)
        local pr = CreateFrame("Frame", nil, f)
        pr:SetSize(u(TB.PROMPT), u(TB.PROMPT)); pr:SetPoint("LEFT", f.hp, "RIGHT", u(14), 0); pr:Hide()
        pr.btn = pr:CreateTexture(nil, "ARTWORK"); pr.btn:SetAllPoints(pr)
        pr.letter = pr:CreateFontString(nil, "OVERLAY"); setFont(pr.letter, u(TB.PROMPT * 0.6), "OUTLINE")   -- only without the atlas
        pr.letter:SetShadowOffset(PX, -PX)
        pr.letter:SetPoint("CENTER", pr, "CENTER", 0, 0); pr.letter:Hide()
        pr.icon, pr.iconBd = glassOn(pr, pr, u(TB.GLASS))
        f.prompt = pr
        -- combo points: a thin pip strip right under the bar (0..max with the gaps drawn over)
        f.cp = npBar(f, TB.W * 0.4, TB.CP, "UI-HUD-CoolDownManager-Bar", false)
        f.cp:SetPoint("TOP", f.hp, "BOTTOM", 0, -TB.under()); paint(f.cp, 1, 0.82, 0.1); f.cp:Hide()
        f.cpGaps = {}
        -- the cast bar under it, in the game's casting bar fill
        f.cast = npBar(f, TB.W - TB.CAST - 8, TB.CAST, "ui-castingbar-filling-standard", false)
        f.cast:Hide()
        f.castIcon = f.cast:CreateTexture(nil, "OVERLAY"); f.castIcon:SetSize(u(TB.CAST), u(TB.CAST))
        f.castIcon:SetPoint("RIGHT", f.cast, "LEFT", -u(5), 0); f.castIcon:SetTexCoord(0.07, 0.93, 0.07, 0.93)
        f.castName = text(f.cast, 11); f.castName:SetPoint("CENTER", f.cast, "CENTER", 0, 0)
        -- the auras under it all: debuffs (yours first) from the left, buffs from the right
        f.deb, f.buf = {}, {}
        for i = 1, TB.DEBUFF_MAX do f.deb[i] = auraIcon(f) end
        for i = 1, TB.BUFF_MAX do f.buf[i] = auraIcon(f) end
        pcall(UF.boxMake, f)                                               -- uf26: the game's own aura containers in their place
        -- the target of target, beyond the marker
        f.tot = CreateFrame("Frame", nil, f)
        f.tot:SetSize(u(TB.TOT_W), u(18 + TB.TOT_HP)); f.tot:SetPoint("LEFT", f.hp, "RIGHT", u(36), u(4))
        f.totName = text(f.tot, 13); f.totName:SetJustifyH("LEFT")
        pcall(function() setFont(f.totName, u(13), "THICKOUTLINE") end)            -- uf7 ("I cant read the name on the target of target")
        f.totHp = npBar(f.tot, TB.TOT_W, TB.TOT_HP, "UI-HUD-CoolDownManager-Bar", true)
        f.totHp:SetPoint("TOPLEFT", f.tot, "TOPLEFT", 0, -u(17)); paint(f.totHp, 0.1, 0.8, 0.1)
        f.totName:SetPoint("BOTTOMLEFT", f.totHp, "TOPLEFT", 0, ur(TB.TOT_HP / 8) * 3 + u(2))
        f.tot:Hide()
        UF.placeTarget()
        return f
    end
    -- centred under the compass bar (Trail.lua's WC.compass.frame), else where it would be
    function UF.placeTarget()
        local f = TB.f
        if not f then return end
        f:ClearAllPoints()
        local c = type(WC.compass) == "table" and WC.compass.frame or nil
        -- uf13 (the user: "extend it a bit more right so that it looks more centered when the Y disappears"): the bar 32 wider and its
        -- middle SHIFT right, so the level box + the bar sit centred under the compass (the prompt adds to the right when it shows)
        -- uf19 (review of uf18, "The target bar in general seems kind of blurry"): the bar's OWN top-left on whole physical pixels too.
        -- The compass is placed in Trail's unsnapped C.u, so anchoring to it carried its fraction (80 spec px = 53.33 pixels on a
        -- 720-line screen) into every snapped child, and a centred TOP anchor adds half a pixel when the bar's width is odd. Now the
        -- spot is worked out (the compass's bottom and middle, or where the compass stands by its spec) and set as one snapped
        -- TOPLEFT on UIParent; the old anchors only when nothing can be read.
        local x, top, sc = UF.targetSpot(c)
        sc = sc or 1
        pcall(f.SetScale, f, sc)                                         -- uf23: the layout's size (1 with no entry)
        if x then f:SetPoint("TOPLEFT", UIParent, "TOPLEFT", x / sc, -top / sc); return end
        if c then f:SetPoint("TOP", c, "BOTTOM", u(TB.SHIFT), -u(6)) else f:SetPoint("TOP", UIParent, "TOP", u(TB.SHIFT), -u(90)) end
    end
    -- the bar's snapped top-left from UIParent's top-left (x right, top down), or nil; our own frames' rects only (plain numbers)
    function UF.targetSpot(c)
        local f = TB.f
        local function n(v) if plainV(v) and type(v) == "number" and v == v then return v end end
        -- uf23: an entry places the bar on its own (the default spot under the compass's DEFAULT place, plus the entry), at its size
        local e = layOf("target")
        if e then
            local top0, h0 = compassSpec()
            local L = WC.lay
            local x = screenW() / 2 + TB.SHIFT - TB.W / 2 + (tonumber(e.dx) or 0)
            local y = top0 + h0 + 6 + (tonumber(e.dy) or 0)
            return snap(L.u(x)), snap(L.u(y)), layScale(e)
        end
        local uw, uh, fw = n(call(UIParent.GetWidth, UIParent)), n(call(UIParent.GetHeight, UIParent)), f and n(call(f.GetWidth, f))
        if not (uw and uh and fw) then return nil end
        local mid, below
        if c then
            local b, l, w = n(call(c.GetBottom, c)), n(call(c.GetLeft, c)), n(call(c.GetWidth, c))
            local es, ues = n(call(c.GetEffectiveScale, c)), n(call(UIParent.GetEffectiveScale, UIParent))
            local k = (es and ues and ues > 0) and (es / ues) or 1
            if b and l and w then mid, below = (l + w / 2) * k, uh - b * k end
        end
        if not below then
            local C = WC.compass
            local S = type(C) == "table" and type(C.SPEC) == "table" and C.SPEC or nil
            if c and S and type(C.u) == "function" then
                local ok, v = pcall(C.u, (S.top or 0) + (S.h or 0)); v = ok and n(v) or nil
                if v then mid, below = uw / 2, v end
            elseif not c then
                mid, below = uw / 2, u(90) - u(6)
            end
        end
        if not below then return nil end
        return snap(mid + u(TB.SHIFT) - fw / 2), snap(below + u(6))
    end
    local RAID_ICON = { [1] = { 0, 0.25, 0, 0.25 }, [2] = { 0.25, 0.5, 0, 0.25 }, [3] = { 0.5, 0.75, 0, 0.25 }, [4] = { 0.75, 1, 0, 0.25 },
                        [5] = { 0, 0.25, 0.25, 0.5 }, [6] = { 0.25, 0.5, 0.25, 0.5 }, [7] = { 0.5, 0.75, 0.25, 0.5 }, [8] = { 0.75, 1, 0.25, 0.5 } }
    -- the nameplate's own classification icons (Blizzard_NamePlateClassificationFrame); uf25 (the user, 2026-11-17: "we do however need
    -- to add the dragon Icon for an Elite and a silver one for rare spawns"): a rare the silver dragon too, as the Classic target frame's
    -- ShouldUseSilverUnitFrame (rare or rareelite), not the plate's Rare-Star; the same rule as Trail ag14's plate dragons
    local CLASS_ATLAS = { elite = "nameplates-icon-elite-gold", worldboss = "nameplates-icon-elite-gold",
                          rareelite = "nameplates-icon-elite-silver", rare = "nameplates-icon-elite-silver" }
    -- [unit]'s nameplate, when the game gives one (never a forbidden one: GetNamePlateForUnit hides those)
    local function plateOf(unit)
        local plate = C_NamePlate and call(C_NamePlate.GetNamePlateForUnit, unit)
        return type(plate) == "table" and plate or nil
    end
    -- THE NAMEPLATE'S COLOUR, read from its health bar (what the player sees over the mob); without a plate the game's own nameplate
    -- rule (UnitSelectionColor, the colour the plate would take), then the reaction. Plain values only.
    local function plateRGB(unit)
        local plate = plateOf(unit)
        local hb = plate and call(function() return plate.UnitFrame and plate.UnitFrame.healthBar end)
        if type(hb) == "table" then
            local r, g, b = call(hb.GetStatusBarColor, hb)
            if plainV(r) and plainV(g) and plainV(b) and type(r) == "number" then return r, g, b end
        end
        if type(UnitSelectionColor) == "function" then
            local r, g, b = call(UnitSelectionColor, unit, true)
            if plainV(r) and plainV(g) and plainV(b) and type(r) == "number" then return r, g, b end
        end
        local re = call(UnitReaction, unit, "player")
        if plainV(re) and type(re) == "number" then
            if re <= 2 then return 0.9, 0.12, 0.1 elseif re <= 4 then return 0.95, 0.8, 0.1 end
        end
        return 0.1, 0.8, 0.1
    end
    -- the name's colour as the nameplate writes it, else white
    local function plateNameRGB(unit)
        local plate = plateOf(unit)
        local fs = plate and call(function() return plate.UnitFrame and plate.UnitFrame.name end)
        if type(fs) == "table" then
            local r, g, b = call(fs.GetTextColor, fs)
            if plainV(r) and plainV(g) and plainV(b) and type(r) == "number" then return r, g, b end
        end
        return 1, 1, 1
    end
    -- the TARGET'S nameplate health bar hidden while it is targeted (alpha only; our bar shows it), the previous one given back
    TB.hidPlate = nil
    local function plateBarAlpha(hbc, a) if type(hbc) == "table" then pcall(hbc.SetAlpha, hbc, a) end end
    -- uf8 (the user: "when hiding the name plates, the name and level are still showing"): the WHOLE plate (its UnitFrame: the bars, the
    -- name, the level), alpha only; never your own (the personal bar)
    local function plateHide(on)
        local hbc = nil
        if on and bool(UnitIsUnit, "target", "player") ~= true then
            local plate = plateOf("target")
            hbc = plate and call(function() return plate.UnitFrame end) or nil
            if type(hbc) ~= "table" then hbc = nil end
        end
        if TB.hidPlate and TB.hidPlate ~= hbc then plateBarAlpha(TB.hidPlate, 1) end
        TB.hidPlate = hbc
        if hbc then plateBarAlpha(hbc, 0) end
    end
    UF.plateHide = plateHide
    -- uf4 (the user: "only hide the targets name plate if I am attacking it actually"): your auto attack or Auto Shot on, or both of you in a
    -- fight with a target you can attack (plain readings only)
    local function attacking()
        if bool(IsCurrentSpell, 6603) or bool(IsCurrentSpell, 75) then return true end
        return bool(UnitCanAttack, "player", "target") == true and bool(UnitAffectingCombat, "player") == true
            and bool(UnitAffectingCombat, "target") == true
    end
    -- uf8 (the user: "the hide name plate needs to have the same rules as the hide glyph"): Spells' GROW rule (a fight or an attack on, not
    -- given back by B: WC.tgGrown); attacking() only without Spells' Y binding to read
    local function plateRule()
        if type(WC.tgGrown) == "function" then
            local ok, g = pcall(WC.tgGrown)
            if ok and g ~= nil then return g == true end
        end
        return attacking()
    end
    -- the combo points' gaps for [max] points (the bar is cut into that many pips)
    local function cpGaps(f, max)
        if f.cpMax == max then return end
        f.cpMax = max
        for _, g in ipairs(f.cpGaps) do g:Hide() end
        for k = 1, max - 1 do
            local g = f.cpGaps[k] or f.cp:CreateTexture(nil, "OVERLAY")
            f.cpGaps[k] = g
            g:SetColorTexture(0, 0, 0, 1); g:SetSize(u(3), u(TB.CP))
            g:ClearAllPoints(); g:SetPoint("LEFT", f.cp, "LEFT", u(TB.W * 0.4) * k / max - u(1.5), 0); g:Show()
        end
    end
    local function comboStep(f)
        local _, cls = call(UnitClass, "player")
        local pt = call(UnitPowerType, "player")
        local energy = Enum and Enum.PowerType and Enum.PowerType.Energy or 3
        local want = cls == "ROGUE" or (cls == "DRUID" and plainV(pt) and pt == energy)
        if not want then f.cp:Hide(); return end
        local CP = Enum and Enum.PowerType and Enum.PowerType.ComboPoints or 4
        local max = call(UnitPowerMax, "player", CP)
        max = (plainV(max) and type(max) == "number" and max > 0) and max or 5
        cpGaps(f, max)
        pcall(function() f.cp:SetMinMaxValues(0, max) end)
        local v = nil
        if type(GetComboPoints) == "function" then v = call(GetComboPoints, "player", "target") end
        if v == nil then v = call(UnitPower, "player", CP) end
        if not pcall(function() f.cp:SetValue(v or 0) end) then f.cp:SetValue(0) end
        f.cp:Show()
    end
    -- the cast: the game's own times straight to the bar (min = start, max = end, value = now), moved every frame while it casts;
    -- the game's casting bar fills (standard / channel), else the plain bar in the cast's colour
    local function castStep(f)
        local name, txt, tex, st, en = call(UnitCastingInfo, "target")
        local chan = false
        if name == nil then name, txt, tex, st, en = call(UnitChannelInfo, "target"); chan = name ~= nil end
        if name == nil then f.cast:Hide(); f.casting = nil; return end
        pcall(function() f.cast:SetMinMaxValues(st, en) end)
        local want = chan and "ui-castingbar-filling-channel" or "ui-castingbar-filling-standard"
        if f.cast.fillAtlas ~= want then
            f.cast.fillAtlas = want
            if atlas(f.cast.fill, want) then paint(f.cast, 1, 1, 1)
            elseif chan then paint(f.cast, 0.3, 0.85, 0.3) else paint(f.cast, 1, 0.7, 0) end
        end
        pcall(function() f.castIcon:SetTexture(tex) end)
        setText(f.castName, txt or name)
        -- a channel drains: only when its times are plain (no arithmetic on a secret); else it fills like a cast
        f.chan = (chan and plainV(st) and plainV(en) and type(st) == "number" and type(en) == "number") and { st, en } or nil
        f.casting = true
        f.cast:Show()
    end
    -- uf16: Trail's reader (entries { id, icon, sicon, dur / exp or secret + sdur / sexp, n, kind }); its words kept for the probe
    local function auraList(filter, max, skip, dgs)
        if type(PRD.auraRead) ~= "function" then return {} end
        local ok, list, dg = pcall(PRD.auraRead, "target", filter, skip and 40 or max)
        if not ok or type(list) ~= "table" then return {} end
        if dgs and type(dg) == "table" then dgs[#dgs + 1] = dg end
        local out = {}
        for _, e in ipairs(list) do
            if #out >= max then break end
            if not (skip and type(e.id) == "number" and skip[e.id]) then out[#out + 1] = e end
        end
        return out
    end
    -- below the bar: the combo pips, the cast bar, then the auras (the stack closes up when a part is not shown)
    -- uf15: from the bar's top, clear of its rim's lower lip (TB.under) - not 5 px into it
    local function underLayout(f)
        local y = u(TB.HP) + TB.under()
        if f.cp:IsShown() then y = y + u(TB.CP + 5) end
        f.cast:ClearAllPoints(); f.cast:SetPoint("TOPRIGHT", f.hp, "TOPRIGHT", 0, -y)
        if f.casting then y = y + u(TB.CAST + 6) end
        f.auraY = -y
    end
    local function putAuras(objs, list, fromRight)
        local step = u(TB.ICON + TB.IGAP)
        local y = TB.f.auraY or -(u(TB.HP) + TB.under())
        for i, o in ipairs(objs) do
            local a = list[i]
            if not a then o.f:Hide()
            else
                o.f:ClearAllPoints()
                if fromRight then o.f:SetPoint("TOPRIGHT", TB.f.hp, "TOPRIGHT", -(i - 1) * step, y)
                else o.f:SetPoint("TOPLEFT", TB.f.hp, "TOPLEFT", (i - 1) * step, y) end
                pcall(function() o.tx:SetTexture(a.icon) end)                 -- uf16: a secret icon too (SetTexture takes one)
                if a.secret then
                    -- uf17 (issue #195's "Yes, fix them too"): the aura's DURATION OBJECT straight to the swipe (Trail's P.auraSweep, prd17);
                    -- without it, the secret times only straight to the setter (never arithmetic); refused, the swipe is cleared
                    local swept = type(PRD.auraSweep) == "function" and PRD.auraSweep(o.cd, "target", a)
                    if not swept and not pcall(function() o.cd:SetCooldownFromExpirationTime(a.sexp, a.sdur) end) then pcall(function() o.cd:Clear() end) end
                elseif type(a.exp) == "number" and type(a.dur) == "number" then
                    if not pcall(function() o.cd:SetCooldownFromExpirationTime(a.exp, a.dur) end) then
                        if not pcall(function() o.cd:SetCooldown(a.exp - a.dur, a.dur) end) then pcall(function() o.cd:Clear() end) end
                    end
                else pcall(function() o.cd:Clear() end) end
                local n = a.n
                if type(n) == "number" and n > 1 then o.n:SetText(n) else o.n:SetText("") end
                if objs == TB.f.deb then
                    local kind = (type(a.kind) == "string" and a.kind ~= "") and a.kind or "none"
                    local atl = "UI-Debuff-Border-" .. ((type(PRD.DEBUFF_ATLAS) == "table" and PRD.DEBUFF_ATLAS[kind]) or "default") .. "-NoIcon"
                    if o.bdAtlas ~= atl then
                        o.bdAtlas = atl
                        if not pcall(function() o.bd:SetAtlas(atl) end) then
                            local c = (type(PRD.DEBUFF) == "table" and PRD.DEBUFF[kind]) or { 0.8, 0, 0 }
                            o.bd:SetColorTexture(c[1], c[2], c[3], 0.9)
                        end
                    end
                    o.bd:Show()
                else o.bd:Hide() end
                o.f:Show()
            end
        end
    end
    -- uf26 (#558 / #476, the user's rulings 2026-11-19): the target bar's auras are the game's own aura containers (Trail.lua prd20,
    -- WC.abox), in and out of fights: on "target", set once. The DEBUFFS from the bar's left edge: yours first ("HARMFUL|PLAYER"), then
    -- the others ("HARMFUL|!PLAYER", the game's own negation: none repeated), each group sorted by expiration, each with the game's
    -- dispel-colour border; the BUFFS from its right edge, growing left (the old row's place; not in the rulings' list, kept so nothing of
    -- the bar reads an aura in a fight). The game's seconds in each icon's corner, the swipe, the stacks, the pandemic glow. A target
    -- change asks both for UpdateAllAuras (as the game's TargetFrame does). Shown with the bar (our hosts are its children), so the
    -- target bar's switch (UFT) turns them off with it. No container on this client: the old rows (uf16), as before.
    TB.box = {}
    function UF.boxMake(f)
        local A = WC.abox
        if type(A) ~= "table" or type(A.make) ~= "function" then return end
        local step = u(TB.ICON + TB.IGAP)
        local look = { size = u(TB.ICON), font = u(10), mask = false, timer = "cd", bd = u(1), harmful = true }
        TB.box.deb = A.make({
            key = "tdeb", parent = f, unit = "target", w = TB.DEBUFF_MAX * step, h = 2 * step, anchor = "TOPLEFT", grow = "Right",
            line = TB.DEBUFF_MAX * step, look = look,
            groups = {
                { key = "mine", filter = "HARMFUL|PLAYER", max = TB.DEBUFF_MAX, sort = "Expiration",
                  layout = { elementSpacing = u(TB.IGAP), lineSpacing = u(TB.IGAP) } },
                { key = "others", filter = "HARMFUL|!PLAYER", max = TB.DEBUFF_MAX, sort = "Expiration",
                  layout = { elementSpacing = u(TB.IGAP), lineSpacing = u(TB.IGAP) } },
            },
        })
        TB.box.buf = A.make({
            key = "tbuf", parent = f, unit = "target", w = TB.BUFF_MAX * step, h = step, anchor = "TOPRIGHT", grow = "Left",
            line = TB.BUFF_MAX * step, look = { size = look.size, font = look.font, mask = false, timer = "cd", bd = look.bd, harmful = false },
            groups = { { key = "buffs", filter = "HELPFUL", max = TB.BUFF_MAX, layout = { elementSpacing = u(TB.IGAP) } } },
        })
    end
    -- uf26: both containers' hosts at the auras' row (under the pips and the cast bar: f.auraY), the old icons hidden; nothing read
    local function boxStep(f)
        local y = f.auraY or -(u(TB.HP) + TB.under())
        for _, list in ipairs({ f.deb, f.buf }) do for _, o in ipairs(list) do if o.f:IsShown() then o.f:Hide() end end end
        local d, b = TB.box.deb, TB.box.buf
        if f.boxY ~= y then
            f.boxY = y
            if d then d.host:ClearAllPoints(); d.host:SetPoint("TOPLEFT", f.hp, "TOPLEFT", 0, y) end
            if b then b.host:ClearAllPoints(); b.host:SetPoint("TOPRIGHT", f.hp, "TOPRIGHT", 0, y) end
        end
        WC.abox.show(d, d ~= nil)
        WC.abox.show(b, b ~= nil)
        TB.auraDirty = false
    end
    function UF.boxRefresh()
        if type(WC.abox) ~= "table" then return end
        WC.abox.refresh(TB.box.deb)
        WC.abox.refresh(TB.box.buf)
    end
    local function aurasStep(f)
        if TB.box.deb or TB.box.buf then return boxStep(f) end
        local moved = f.lastAuraY ~= f.auraY
        if not moved and TB.auraAt and GetTime() - TB.auraAt < TB.AURA_S and not TB.auraDirty then return end
        f.lastAuraY = f.auraY
        TB.auraAt, TB.auraDirty = GetTime(), false
        -- debuffs: yours first (the "PLAYER" filter), then the others (not repeated, by the game's own aura id where it is plain)
        local dgs = {}
        local mine = auraList("HARMFUL|PLAYER", TB.DEBUFF_MAX, nil, dgs)
        local seen = {}
        for _, a in ipairs(mine) do if type(a.id) == "number" then seen[a.id] = true end end
        local others = auraList("HARMFUL", TB.DEBUFF_MAX, seen, dgs)
        local deb = {}
        for _, a in ipairs(mine) do deb[#deb + 1] = a end
        for _, a in ipairs(others) do if #deb < TB.DEBUFF_MAX then deb[#deb + 1] = a end end
        local buf = auraList("HELPFUL", TB.BUFF_MAX, nil, dgs)
        putAuras(f.deb, deb, false)
        putAuras(f.buf, buf, true)
        -- uf16: what the reads gave (the probe "aurasec", once per kind a login); the last scan's words for a harness
        TB.dgs = dgs
        if type(PRD.auraProbe) == "function" then
            local all = {}
            for _, a in ipairs(deb) do all[#all + 1] = a end
            for _, a in ipairs(buf) do all[#all + 1] = a end
            pcall(PRD.auraProbe, "target", all, dgs)
        end
    end
    -- uf14 THE FLY (the user, 2026-11-09: "When targetting an enemy I want their nameplate to animate up into the target space centered at
    -- the top of the screen and vise versa"): a new ENEMY target's nameplate flies up into the target bar (our own copy: the plate is
    -- only read for where it is on screen, never moved), the bar shows when it lands; losing the target, the copy flies back down onto the
    -- plate it came from while that plate still shows. Our own frame, alpha / place / scale only; read-only geometry of the plate.
    -- uf18 (the user, 2026-11-13: "I want an animation that transitions an enemy targets name plates to the top of the screen when
    -- targeting them and putting a sort of animated red pointer over the in place of it (the skull and !should be moving to the top as
    -- well)"; the pick "Bobbing red arrow"): the copy is the WHOLE head (buildHead: the name, the bar in the plate's colour, the level /
    -- skull, the dragon, Trail's skull and '!') at the bar's own layout, SCALED from the plate's bar width to the bar's (one SetScale, so
    -- the text and the icons shrink and grow with it) and moved centre to centre, FLY_S with an ease out; the plate itself is hidden
    -- (alpha) from the first frame and the bobbing red arrow (TB.arrow) stands where it was. Plain frames: allowed in a fight too.
    local FLY_S = 0.3
    local FLY = { host = nil, bar = nil, t0 = 0, from = nil, to = nil, dir = nil }
    UF.fly = FLY
    UF.FLY_S = FLY_S
    -- the aggro tint (Trail at9) waits for the landing: no tint round a bar that is not shown yet
    function UF.flying() return FLY.dir == "up" end
    local function rectOf(r)
        if type(r) ~= "table" then return nil end
        local ok, l, b, w, h, k = pcall(function()
            return r:GetLeft(), r:GetBottom(), r:GetWidth(), r:GetHeight(), r:GetEffectiveScale() / UIParent:GetEffectiveScale()
        end)
        if not ok then return nil end
        for _, v in ipairs({ l, b, w, h, k }) do if type(v) ~= "number" or not plainV(v) then return nil end end
        if w <= 0 or h <= 0 then return nil end
        return { l * k, b * k, w * k, h * k }
    end
    UF.rectOf = rectOf
    local function plateBarOf(plate)
        local hb = plate and call(function() return plate.UnitFrame and (plate.UnitFrame.HealthBarsContainer or plate.UnitFrame.healthBar) end)
        return type(hb) == "table" and hb or nil
    end
    -- the copy's bar centred on (cx, cy) w wide, in UIParent units: the head at scale w / bar width (offsets are in its own scaled units)
    function FLY.place(cx, cy, w)
        local host = FLY.host
        local s = math.max(0.05, w / u(TB.W))
        FLY.s = s
        pcall(host.SetScale, host, s)
        host:ClearAllPoints()
        host:SetPoint("TOPLEFT", UIParent, "BOTTOMLEFT", cx / s - u(TB.W) / 2, (cy + u(TB.HP) * s / 2) / s + u(TB.NAME + 2))
    end
    -- the place at p (0..1) of the way, eased out (cubic)
    function FLY.at(p)
        local e = 1 - (1 - p) ^ 3
        local a, z = FLY.from, FLY.to
        local ca = { a[1] + a[3] / 2, a[2] + a[4] / 2 }
        local cz = { z[1] + z[3] / 2, z[2] + z[4] / 2 }
        return ca[1] + (cz[1] - ca[1]) * e, ca[2] + (cz[2] - ca[2]) * e, a[3] + (z[3] - a[3]) * e
    end
    local function flyLand()
        local dir = FLY.dir
        FLY.host:Hide()
        FLY.dir = nil
        if dir == "up" and TB.f then TB.f:SetAlpha(1) end
        -- down: the plate it flew onto shows again now (it stayed hidden under the copy)
        if dir == "down" and FLY.uf and TB.hidPlate == FLY.uf then
            pcall(FLY.uf.SetAlpha, FLY.uf, 1)
            TB.hidPlate = nil
        end
        FLY.uf = nil
    end
    function FLY.tick(now)
        if not FLY.dir then return end
        local p = ((now or GetTime()) - FLY.t0) / FLY_S
        if p >= 1 or not FLY.from or not FLY.to then flyLand(); return end
        FLY.place(FLY.at(math.max(0, p)))
    end
    local function flyMake()
        if FLY.host then return end
        local host = CreateFrame("Frame", nil, UIParent)
        host:SetFrameStrata(TB.STRATA); host:SetFrameLevel(TB.LVL); host:EnableMouse(false); host:Hide()     -- uf22: as the bar
        host:SetSize(u(TB.W), u(TB.NAME + 2 + TB.HP))
        buildHead(host)
        FLY.host, FLY.bar = host, host.hp
        host:SetScript("OnUpdate", function() FLY.tick() end)
    end
    -- the copy dressed as the target now (its colours, its name, its level, Trail's icons)
    local fillHead
    local function flyGo(dir, from, to)
        if not from or not to then return false end
        flyMake()
        FLY.dir, FLY.from, FLY.to, FLY.t0 = dir, from, to, GetTime()
        FLY.place(FLY.at(0))
        FLY.host:Show()
        return true
    end

    -- uf18 THE POINTER (the pick "Bobbing red arrow"): a red down-arrow over the mob, in its plate's place, gently bobbing (BOB px up
    -- and down, PERIOD s, a sine). OUR texture (WowCompanion/Media/target_arrow.tga, tools/make_world_markers.py) on OUR frame, a
    -- WorldFrame child as the aggro tint (Trail at4): ANCHORED to the plate (its top, centred; never read or written: the arrow and its
    -- bob stay inside the plate's top so PadMap's Y glyph over the plate keeps its place), in the plate's strata,
    -- one level under its UnitFrame (so under the plate's text), sized in UIParent pixels whatever the plates' own scale. Shown while
    -- the target bar shows a hostile target whose plate is hidden for it; a fade in of FADE_S.
    -- uf22: the game's strata order, for keeping the arrow under the bar
    local STRATA_RANK = { BACKGROUND = 1, LOW = 2, MEDIUM = 3, HIGH = 4, DIALOG = 5, FULLSCREEN = 6, FULLSCREEN_DIALOG = 7, TOOLTIP = 8 }
    local STRATA_BELOW = { LOW = "BACKGROUND", MEDIUM = "LOW", HIGH = "MEDIUM", DIALOG = "HIGH" }
    UF.STRATA_RANK = STRATA_RANK
    TB.ARROW = { W = 40, H = 40, BOB = 8, PERIOD = 1.1, FADE_S = 0.2, TEX = "Interface\\AddOns\\WowCompanion\\Media\\target_arrow" }
    local function arrowMake()
        if TB.arrow then return TB.arrow end
        local par = (type(WorldFrame) == "table" and WorldFrame) or UIParent
        local a = CreateFrame("Frame", nil, par)
        a:EnableMouse(false); a:Hide()
        a.t = a:CreateTexture(nil, "ARTWORK")
        a.t:SetTexture(TB.ARROW.TEX)
        a.t0, a.a = GetTime(), 0
        a:SetScript("OnUpdate", function(self, el)
            local A = TB.ARROW
            self.a = math.min(1, (self.a or 0) + (el or 0) / A.FADE_S)
            self:SetAlpha(self.a)
            local y = A.BOB * (0.5 + 0.5 * math.sin((GetTime() - self.t0) * 2 * math.pi / A.PERIOD))
            self.t:ClearAllPoints()
            self.t:SetPoint("BOTTOM", self, "BOTTOM", 0, snap(y * K) * (self.rs or 1))
        end)
        TB.arrow = a
        return a
    end
    UF.arrowMake = arrowMake
    -- the arrow on [plate] (nil: hidden)
    local function arrowStep(plate)
        local a = TB.arrow
        if not plate then
            if a and a:IsShown() then a:Hide() end
            if a then a.plate, a.a = nil, 0 end
            return
        end
        a = arrowMake()
        if a.plate ~= plate then
            -- UIParent pixels in the arrow's own units (WorldFrame's scale is not UIParent's)
            local okS, rs = pcall(function() return UIParent:GetEffectiveScale() / a:GetParent():GetEffectiveScale() end)
            rs = (okS and type(rs) == "number" and plainV(rs) and rs > 0) and rs or 1
            a.rs = rs
            a:SetSize(u(TB.ARROW.W) * rs, (u(TB.ARROW.H) + u(TB.ARROW.BOB)) * rs)
            a.t:SetSize(u(TB.ARROW.W) * rs, u(TB.ARROW.H) * rs)
            a:ClearAllPoints()
            a:SetPoint("TOP", plate, "TOP", 0, -u(2) * rs)
            a.plate, a.t0, a.a = plate, GetTime(), 0
        end
        -- under the plate's UnitFrame (its strata, one level below: re-read, a targeted plate is raised)
        local ref = call(function() return plate.UnitFrame end) or plate
        local strata = call(ref.GetFrameStrata, ref)
        local lvl = call(ref.GetFrameLevel, ref)
        -- uf22: never at or over the target bar's strata (the bar is the top layer): one strata under it then
        if type(strata) == "string" and plainV(strata) and (STRATA_RANK[strata] or 0) >= STRATA_RANK[TB.STRATA] then
            strata = STRATA_BELOW[TB.STRATA]
        end
        if type(strata) == "string" and plainV(strata) and a.strata ~= strata then pcall(a.SetFrameStrata, a, strata); a.strata = strata end
        if type(lvl) == "number" and plainV(lvl) then
            local want = math.max(0, lvl - 1)
            if a.lvl ~= want then pcall(a.SetFrameLevel, a, want); a.lvl = want end
        end
        if not a:IsShown() then a:Show() end
    end
    UF.arrowStep = arrowStep

    -- uf18: the spyglass on the corner of PadMap's floating Y glyph too (WowCompanionTargetY: PadMap's frame, only anchored to and read)
    local function glassStep()
        local g = _G.WowCompanionTargetY
        local shown = type(g) == "table" and call(g.IsShown, g) == true
        if not shown then
            if TB.glassF and TB.glassF:IsShown() then TB.glassF:Hide() end
            return
        end
        local gw = call(g.GetWidth, g)
        gw = (type(gw) == "number" and plainV(gw) and gw > 0) and gw or UF.yPlate()
        if not TB.glassF then
            local gf = CreateFrame("Frame", nil, UIParent)
            gf:EnableMouse(false)
            gf:SetAllPoints(g)
            gf.icon, gf.bd = glassOn(gf, gf, gw * TB.GLASS / TB.PROMPT)
            gf.gw = gw
            TB.glassF = gf
        end
        local gf = TB.glassF
        -- uf22: the glyph's size may change (PadMap sizes it by UF.yPlate, K can change): the spyglass follows
        if gf.gw ~= gw then
            local sz = snap(gw * TB.GLASS / TB.PROMPT)
            pcall(gf.icon.SetSize, gf.icon, sz, sz); pcall(gf.bd.SetSize, gf.bd, sz + 2 * PX, sz + 2 * PX)
            local d = snap(sz * 0.2)
            gf.icon:ClearAllPoints(); gf.icon:SetPoint("CENTER", gf, "BOTTOMRIGHT", -d, d)
            gf.gw = gw
        end
        -- uf22: in the glyph's own strata (PadMap m155: MEDIUM), two levels over it; the bar and the fly kept over the pair when they
        -- share the bar's strata
        local gs = call(g.GetFrameStrata, g)
        if type(gs) == "string" and plainV(gs) and gf.strata ~= gs then pcall(gf.SetFrameStrata, gf, gs); gf.strata = gs end
        local lv = call(g.GetFrameLevel, g)
        if type(lv) == "number" and plainV(lv) then
            local top = lv + 2
            if gf.lvl ~= top then pcall(gf.SetFrameLevel, gf, top); gf.lvl = top end
            if gs == TB.STRATA and top >= TB.LVL then
                for _, fr in ipairs({ TB.f or false, FLY.host or false }) do
                    local fl = fr and call(fr.GetFrameLevel, fr)
                    if fr and type(fl) == "number" and fl <= top then pcall(fr.SetFrameLevel, fr, top + 1) end
                end
            end
        end
        if not gf:IsShown() then gf:Show() end
    end
    UF.glassStep = glassStep

    -- uf18: the head dressed as the target: name and its plate colour, the bar in the plate's colour fed the target's health, the level /
    -- skull, the dragon, Trail's icons (WC.live.tgtIcons: what the target's plate wore)
    fillHead = function(f, rgb)
        setText(f.name, call(UnitName, "target") or "")
        paint(f.hp, rgb[1], rgb[2], rgb[3])
        f.name:SetTextColor(plateNameRGB("target"))
        local lv = call(UnitLevel, "target")
        if plainV(lv) and type(lv) == "number" and lv < 0 then f.lvl:SetText(""); f.skull:Show()
        else f.skull:Hide(); setText(f.lvl, lv) end
        local cl = call(UnitClassification, "target")
        local ca = plainV(cl) and CLASS_ATLAS[cl] or nil
        if ca then
            if f.clsA ~= ca then f.clsA = ca; if not atlas(f.cls, ca) then f.clsA = nil end end
            if f.clsA then f.cls:Show() else f.cls:Hide() end
        else f.cls:Hide() end
        feed(f.hp, nil, "target")
        local L = WC.live
        local ti = type(L) == "table" and type(L.tgtIcons) == "table" and L.tgtIcons or nil
        headIcons(f, ti and ti.q == true)
    end
    -- uf18: Hub owns the target's plate look while this is true (Trail hides that plate's dragon / '!' then: they are on the bar)
    function UF.ownsPlate()
        return TB.f ~= nil and TB.f:IsShown() and TB.hostile == true
    end

    function UF.targetStep()
        local has = UF.target and bool(UnitExists, "target")
        if has == nil and UF.target then has = call(UnitName, "target") ~= nil end
        if not has then
            -- uf14: the copy flies back down onto the plate it came from (while that plate still shows); uf18: that plate stays hidden
            -- under it until it lands
            local down = false
            if TB.f and TB.f:IsShown() and TB.enemy and TB.lastPlate and TB.lastRect then
                local okS, shown = pcall(function() return TB.lastPlate:IsVisible() end)
                if okS and shown == true then
                    flyMake()
                    FLY.uf = TB.hidPlate
                    down = flyGo("down", TB.lastRect, rectOf(plateBarOf(TB.lastPlate)))
                end
            end
            TB.enemy, TB.lastPlate, TB.lastRect, TB.changed, TB.hostile = nil, nil, nil, nil, nil
            if TB.f then TB.f:Hide(); TB.f:SetAlpha(1) end
            arrowStep(nil)
            if not down and FLY.dir ~= "down" then plateHide(false) end
            glassStep()
            return
        end
        local f = buildTarget()
        local rgb = { plateRGB("target") }
        fillHead(f, rgb)
        -- uf11: blank by default; Total = health / max (the game's short form, else whole numbers), Percent = the percent. Secret values
        -- only go straight into the setter
        if UF.hpt then
            if not pcall(function()
                f.pct:SetFormattedText("%s / %s", AbbreviateLargeNumbers(UnitHealth("target")), AbbreviateLargeNumbers(UnitHealthMax("target")))
            end) and not pcall(function()
                f.pct:SetFormattedText("%d / %d", UnitHealth("target"), UnitHealthMax("target"))
            end) then f.pct:SetText("") end
        elseif UF.hpp then
            if not pcall(function()
                f.pct:SetFormattedText("%d%%", UnitHealthPercent("target", true, CurveConstants and CurveConstants.ScaleTo100))
            end) then f.pct:SetText("") end
        else f.pct:SetText("") end
        local mark = call(GetRaidTargetIndex, "target")
        local tc = plainV(mark) and RAID_ICON[mark] or nil
        if tc then f.mark:SetTexCoord(tc[1], tc[2], tc[3], tc[4]); f.mark:Show() else f.mark:Hide() end
        -- uf9: the prompt while the button would open the target's wheel (Spells says the letter: WC.tgPrompt), then the marker and the
        -- target's target after it
        local after = f.hp
        local pa = WC.tgPrompt
        if type(pa) == "string" and pa ~= "" then
            if f.prompt.lt ~= pa then
                f.prompt.lt = pa
                -- uf10 / uf12: the same glyph as over the nameplate (Spells' atlas for the layout), the letter only without the atlas
                if atlas(f.prompt.btn, pa) then f.prompt.btn:Show(); f.prompt.letter:Hide()
                else f.prompt.btn:Hide(); f.prompt.letter:SetText("Y"); f.prompt.letter:Show() end
            end
            f.prompt:Show(); after = f.prompt
        else f.prompt:Hide() end
        f.mark:ClearAllPoints(); f.mark:SetPoint("LEFT", after, "RIGHT", u(after == f.hp and 14 or 10), 0)
        if f.mark:IsShown() then after = f.mark end
        f.tot:ClearAllPoints(); f.tot:SetPoint("LEFT", after, "RIGHT", u(after == f.hp and 36 or 14), u(4))
        comboStep(f)
        castStep(f)
        underLayout(f)
        aurasStep(f)
        -- the target of target, in its nameplate colour too
        local tt = bool(UnitExists, "targettarget")
        if tt == nil then tt = call(UnitName, "targettarget") ~= nil end
        if tt and UF.tot then                                                -- uf8: only while its switch is on
            setText(f.totName, call(UnitName, "targettarget") or "")
            paint(f.totHp, plateRGB("targettarget"))
            feed(f.totHp, nil, "targettarget")
            f.tot:Show()
        else f.tot:Hide() end
        -- uf18: a HOSTILE target's plate is hidden for as long as it is the target (its look is up here now; the arrow stands in its
        -- place); any other target's by the old GROW rule (uf8)
        TB.hostile = bool(UnitCanAttack, "player", "target") == true
        local plate = TB.hostile and plateOf("target") or nil
        if FLY.dir == "down" then flyLand() end                             -- a new target while the last one flew down
        plateHide(TB.hostile or plateRule())
        f:Show()
        -- uf14: a NEW enemy target: its plate flies up into the bar (the bar shows when it lands); the fly copy follows the health
        if TB.changed then
            TB.changed = nil
            TB.enemy = TB.hostile
            TB.lastPlate = plate
            if plate then
                flyMake()
                fillHead(FLY.host, rgb)
                if flyGo("up", rectOf(plateBarOf(plate)), rectOf(f.hp)) then f:SetAlpha(0) end
            elseif FLY.dir == "up" then FLY.host:Hide(); FLY.dir = nil; f:SetAlpha(1) end
        end
        if TB.enemy then
            TB.lastRect = rectOf(f.hp) or TB.lastRect
            TB.lastRGB = rgb
            if FLY.host then fillHead(FLY.host, rgb) end
        end
        if FLY.dir ~= "up" then f:SetAlpha(1) end
        arrowStep(plate)
        glassStep()
    end

    -- ---------------------------------------------------------------- the driver: events mark dirty, a 0.1 s step draws
    local drv = CreateFrame("Frame")
    local acc = 0
    local function stepAll()
        pcall(UF.partyStep)
        -- uf19: placed again once the compass is built after the bar (its spot is read from the compass's own rect)
        local c = type(WC.compass) == "table" and WC.compass.frame or nil
        if TB.f and c and not rawequal(TB.placedOn, c) then TB.placedOn = c; pcall(UF.placeTarget) end
        pcall(UF.targetStep)
    end
    -- fb1 (fix/addon-frame-budget): the unit events for the TARGET only (RegisterUnitEvent; the bar draws the target's cast and auras):
    -- every nameplate's and party member's cast used to run stepAll, which the 0.1 s step below does anyway. A client that refuses the
    -- unit registration gets the plain one, and the handler drops another unit's cast
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "GROUP_ROSTER_UPDATE", "PLAYER_TARGET_CHANGED", "UNIT_AURA", "UNIT_SPELLCAST_START",
                         "UNIT_SPELLCAST_STOP", "UNIT_SPELLCAST_FAILED", "UNIT_SPELLCAST_INTERRUPTED", "UNIT_SPELLCAST_CHANNEL_START",
                         "UNIT_SPELLCAST_CHANNEL_STOP", "UNIT_SPELLCAST_DELAYED", "UNIT_SPELLCAST_CHANNEL_UPDATE", "RAID_TARGET_UPDATE" }) do
        local ok, r = false, nil
        if (e == "UNIT_AURA" or e:sub(1, 15) == "UNIT_SPELLCAST_") and type(drv.RegisterUnitEvent) == "function" then
            ok, r = pcall(drv.RegisterUnitEvent, drv, e, "target")
        end
        if not ok or r == false then pcall(drv.RegisterEvent, drv, e) end
    end
    drv:SetScript("OnEvent", function(_, e, unit)
        if e == "UNIT_AURA" then if unit == "target" then TB.auraDirty = true end return end
        if unit ~= "target" and e:sub(1, 15) == "UNIT_SPELLCAST_" then return end              -- fb1: another unit's cast
        if e == "PLAYER_ENTERING_WORLD" then K, PX = scaleK(), scalePX(); if TB.arrow then TB.arrow.plate = nil end; pcall(UF.placeTarget) end   -- uf19: the spot at the new pixel
        if e == "PLAYER_TARGET_CHANGED" then TB.auraDirty = true; TB.changed = true; pcall(UF.boxRefresh) end   -- uf14: the fly; uf26
        stepAll()
    end)
    drv:SetScript("OnUpdate", function(_, el)
        -- the cast moves every frame; the rest every 0.1 s
        if TB.f and TB.f.casting then
            local now, c = GetTime() * 1000, TB.f.chan
            pcall(function() TB.f.cast:SetValue(c and (c[1] + c[2] - now) or now) end)
        end
        if UF.pf and UF.pf.fdir then pcall(UF.pf.fadeTick, el) end     -- hub42: the party block's fade, every frame
        acc = acc + (el or 0)
        if acc < 0.1 then return end
        acc = 0
        stepAll()
    end)
    function UF.set(part, on)
        UF[part] = on
        stepAll()
    end
end

-- ==================================================================== hub58 POLESTAR'S ARROW AND GUIDE AS LAYOUT PIECES
-- The user, 2026-11-17: "the edit mode should include any UI element that is currently turned on, including the wow UI and polestar.
-- the polestar ui should be broken into 2, one for the arrow and one for the actual guide." Two pieces for the editor below (hub55):
-- "psarrow" = Polestar's waypoint arrow, the frame PolestarNavArrow (Polestar 0.2.5, Nav/Arrow.lua:78, the pinned release the app
-- downloads: ThirdPartyAddons POLESTAR v0.2.5), and "psguide" = its guide window, PolestarGuideFrame (UI/GuideFrame.lua:2048).
--   POLESTAR'S OWN PLACE IS THE DEFAULT. Polestar keeps its own positions in its ACCOUNT-WIDE PolestarDB.settings: the arrow's
--   nav.arrowPos ({ point, relPoint, x, y } after a drag, else TOP of UIParent 0, -140; Nav/Arrow.lua:550-558) and nav.arrowScale; the
--   guide's ui.pos ({ left, top-or-bottom } after a drag or a resize, else TOPRIGHT -64, -240 / BOTTOMRIGHT -64, 240 with ui.growUp;
--   GuideFrame.lua:1667-1678), ui.scale, ui.growUp. We NEVER write any of them (no ns.Set, nothing of PolestarDB) and never call its
--   setters: Polestar's own drag, Reset position and scale stay Polestar's. Our entry (WowCompanionDB.lay[name-realm], per character,
--   written only by the editor's Save) is an OFFSET from Polestar's own place, in 1080-line pixels: the frame keeps Polestar's own
--   anchor point and gets dx / dy added (in its own scaled units). No entry = we never touch the frame at all.
--   POLESTAR'S PLACE, AS IT LEAVES IT: read from the frame's own first point (GetPoint, read only) right after Polestar places it -
--   post-hooks on its own placing calls (Polestar.Nav.arrow:OnSettings, which runs its applyPosition; Polestar.UI.GuideFrame
--   .ApplyPosition / .ApplyScale) - or when the frame is first seen, before we ever moved it. Then our offset goes on (the re-apply).
--   The frames' OnShow (a hook) re-applies too ("when Polestar creates or re-shows its frames"); the frames are looked for every
--   TICK_S until they exist (the guide window is made at Polestar's login, the arrow at its load).
--   NO FIGHT: when Polestar SAVES a new place itself (its drag, its resize grip, its scale slider, its Reset position: its nav.arrowPos
--   / ui.pos changed since we last looked), it saved from where the frame stood, our offset included, so our entry for that piece is
--   dropped (this character's; the draft's too) and the frame stays where Polestar now has it.
--   LISTED only while Polestar is loaded, the frame exists and is shown, and our own "hide Polestar on the top screen" switch (hub31)
--   is off. Moved only (no size: Polestar's own scale settings size them).
--   COMBAT: these are plain frames; a frame the game says is protected (IsProtected, an anchor family) is never moved in a fight - the
--   re-apply waits for PLAYER_REGEN_ENABLED.
do
    local PS = { V = "pslay1", NAME = { psarrow = "PolestarNavArrow", psguide = "PolestarGuideFrame" }, TICK_S = 1,
                 base = {}, moved = {}, sig = {}, hooked = {}, fnHooked = {}, pending = {}, mine = {}, drops = 0, applies = 0, pieces = {} }
    WC.psLay = PS
    local PT = { TOPLEFT = { 0, 1 }, TOP = { 0.5, 1 }, TOPRIGHT = { 1, 1 }, LEFT = { 0, 0.5 }, CENTER = { 0.5, 0.5 }, RIGHT = { 1, 0.5 },
                 BOTTOMLEFT = { 0, 0 }, BOTTOM = { 0.5, 0 }, BOTTOMRIGHT = { 1, 0 } }
    -- Polestar's own defaults (used only before the frame is there)
    local DEF = { psarrow = { p = "TOP", rp = "TOP", x = 0, y = -140, w = 200, h = 116 },
                  psguide = { p = "TOPRIGHT", rp = "TOPRIGHT", x = -64, y = -240, w = 340, h = 200 } }
    local function L() return type(WC.lay) == "table" and WC.lay or nil end
    local function n(v) return type(v) == "number" and v == v and v ~= math.huge and v ~= -math.huge and v or nil end
    local function combatNow() local ok, v = pcall(InCombatLockdown); return ok and v == true end
    local function polestar() local t = rawget(_G, "Polestar"); return type(t) == "table" and t or nil end
    function PS.loaded()
        if type(C_AddOns) == "table" and type(C_AddOns.IsAddOnLoaded) == "function" then
            local ok, v = pcall(C_AddOns.IsAddOnLoaded, "Polestar")
            if ok and v ~= nil then return (v == true or v == 1) and polestar() ~= nil end
        end
        return polestar() ~= nil
    end
    function PS.frame(id)
        local f = PS.NAME[id] and rawget(_G, PS.NAME[id])
        return (type(f) == "table" and type(f.GetObjectType) == "function") and f or nil
    end
    -- Polestar's saved place, read only (its signature: a change = Polestar saved a new place itself)
    function PS.sigOf(id)
        local P = polestar()
        if not P or type(P.Get) ~= "function" then return "" end
        local key = id == "psarrow" and "nav.arrowPos" or "ui.pos"
        local ok, v = pcall(P.Get, key)
        if not ok or type(v) ~= "table" then return "-" end
        local out = {}
        for _, k in ipairs({ 1, 2, "point", "relPoint", "x", "y" }) do out[#out + 1] = tostring(v[k]) end
        return table.concat(out, "|")
    end
    local function scaleOf(f)
        local ok, s = pcall(f.GetScale, f)
        s = ok and n(s) or nil
        return (s and s > 0) and s or 1
    end
    -- the frame's own first point, as Polestar left it (only ever read while our offset is not on it)
    function PS.capture(id)
        local f = PS.frame(id)
        if not f or PS.moved[id] then return false end
        local ok, p, rel, rp, x, y = pcall(f.GetPoint, f, 1)
        if not ok or type(p) ~= "string" or not PT[p] then return false end
        if rel ~= nil and rel ~= UIParent then return false end           -- (Polestar anchors both to UIParent)
        rp = (type(rp) == "string" and PT[rp]) and rp or p
        PS.base[id] = { p = p, rp = rp, x = n(x) or 0, y = n(y) or 0 }
        return true
    end
    -- Polestar saved a new place itself: our offset for [id] goes (this character's saved entry and the open draft's)
    function PS.sigCheck(id)
        local s = PS.sigOf(id)
        local was = PS.sig[id]
        PS.sig[id] = s
        if was == nil or was == s then return false end
        local Ly = L()
        local t = Ly and Ly.store()
        local had = false
        if t and t[id] ~= nil then t[id] = nil; had = true end
        local E = WC.layEditor
        if type(E) == "table" and type(E.draft) == "table" and E.draft[id] ~= nil then E.draft[id] = nil; had = true end
        if type(E) == "table" and type(E.shown) == "table" then E.shown[id] = nil end
        if Ly and type(Ly.view) == "table" then Ly.view[id] = nil end
        if had then PS.drops = PS.drops + 1 end
        return had
    end
    -- our offset on (or Polestar's own place back), out of a fight for a protected frame
    function PS.apply(id)
        local f = PS.frame(id)
        local Ly = L()
        if not f or not Ly then return false end
        if not PS.base[id] then PS.capture(id) end
        local b = PS.base[id]
        if not b then return false end
        local e = Ly.get(id)
        if e == nil and not PS.moved[id] then return false end            -- never moved: nothing of ours on it
        local okP, prot = pcall(function() return f:IsProtected() end)
        if combatNow() and okP and prot then PS.pending[id] = true; return false end
        PS.pending[id] = nil
        local s = scaleOf(f)
        local dx, dy = e and (n(e.dx) or 0) or 0, e and (n(e.dy) or 0) or 0
        pcall(f.ClearAllPoints, f)
        local x, y = b.x + Ly.u(dx) / s, b.y - Ly.u(dy) / s
        pcall(f.SetPoint, f, b.p, UIParent, b.rp, x, y)
        PS.mine[id] = { p = b.p, rp = b.rp, x = x, y = y }
        PS.moved[id] = e ~= nil
        PS.applies = PS.applies + 1
        return true
    end
    -- after one of Polestar's own placing calls: its place read again, a save of its own drops our offset, ours back on
    -- the frame still at the point we gave it (Polestar's call did not place it again: ApplyScale with nothing saved, a repeat)
    function PS.ours(id)
        local f, m = PS.frame(id), PS.mine[id]
        if not f or not m then return false end
        local ok, p, _, rp, x, y = pcall(f.GetPoint, f, 1)
        return ok and p == m.p and rp == m.rp and math.abs((n(x) or 1e9) - m.x) < 0.01 and math.abs((n(y) or 1e9) - m.y) < 0.01
    end
    function PS.after(id)
        if not (PS.moved[id] and PS.ours(id)) then
            PS.moved[id] = false                                         -- (Polestar has just set its own point)
            PS.capture(id)
        end
        PS.sigCheck(id)
        PS.apply(id)
    end
    function PS.hookFns()
        local P = polestar()
        if not P then return end
        local A = type(P.Nav) == "table" and P.Nav.arrow or nil
        if type(A) == "table" and type(A.OnSettings) == "function" and not PS.fnHooked.arrow then
            PS.fnHooked.arrow = pcall(hooksecurefunc, A, "OnSettings", function() pcall(PS.after, "psarrow") end)
        end
        local G = type(P.UI) == "table" and P.UI.GuideFrame or nil
        if type(G) == "table" then
            for _, k in ipairs({ "ApplyPosition", "ApplyScale" }) do
                if type(G[k]) == "function" and not PS.fnHooked[k] then
                    PS.fnHooked[k] = pcall(hooksecurefunc, G, k, function() pcall(PS.after, "psguide") end)
                end
            end
        end
    end
    function PS.hookFrame(id)
        local f = PS.frame(id)
        if not f or PS.hooked[id] then return end
        PS.hooked[id] = true
        PS.capture(id)
        PS.sig[id] = PS.sig[id] or PS.sigOf(id)
        if type(f.HookScript) == "function" then
            pcall(f.HookScript, f, "OnShow", function() pcall(PS.apply, id) end)
            -- the arrow's own drag saves its nav.arrowPos with no re-place of its own: Polestar's new place, our offset dropped
            if id == "psarrow" then pcall(f.HookScript, f, "OnDragStop", function() pcall(PS.after, id) end) end
        end
        PS.apply(id)
    end
    -- every TICK_S: the frames found and hooked, a save of Polestar's own (its guide's drag hands) noticed
    function PS.tick()
        if not PS.loaded() then return end
        PS.hookFns()
        for id in pairs(PS.NAME) do
            PS.hookFrame(id)
            if PS.hooked[id] and PS.sigCheck(id) then PS.apply(id) end
            if PS.pending[id] and not combatNow() then PS.apply(id) end
        end
    end
    -- shown now: Polestar loaded, the frame there and shown, our hide switch (hub31) off
    function PS.shown(id)
        if not PS.loaded() or (type(hub) == "table" and type(hub.ps) == "table" and hub.psHid()) then return false end
        local f = PS.frame(id)
        if not f then return false end
        local ok, v = pcall(f.IsShown, f)
        return ok and v == true
    end
    -- the piece's pin point = Polestar's own anchor point at its own place, in 1080-line pixels from the top-left
    local function pin(id)
        local Ly = L()
        local W, H, k = 1920, 1080, 1
        if Ly then W, H, k = Ly.screen() end
        local wu, hu = W / k, H / k
        local f = PS.frame(id)
        local b = PS.base[id] or DEF[id]
        local s = f and scaleOf(f) or 1
        local rp = PT[b.rp] or PT[b.p]
        local px, py = wu * rp[1] + b.x * s, hu * rp[2] + b.y * s
        return px * k, (hu - py) * k, b
    end
    local function sizePx(id)
        local Ly = L()
        local k = 1
        if Ly then local _, _, kk = Ly.screen(); k = kk end
        local f = PS.frame(id)
        if not f then return DEF[id].w * k, DEF[id].h * k end
        local s = scaleOf(f)
        local okW, w = pcall(f.GetWidth, f)
        local okH, h = pcall(f.GetHeight, f)
        return (okW and n(w) or DEF[id].w) * s * k, (okH and n(h) or DEF[id].h) * s * k
    end
    for id in pairs(PS.NAME) do
        PS.pieces[id] = {
            id = id, sn = 100, sx = 100, ss = 10, ps = true,
            base = function() local x, y = pin(id); return x, y end,
            size = function() return sizePx(id) end,
            -- the rect's top-left from the pin point (the point's own place on the frame)
            off = function(w, h)
                local _, _, b = pin(id)
                local p = PT[b.p] or PT.TOPLEFT
                return -w * p[1], -h * (1 - p[2])
            end,
            on = function() return PS.shown(id) end,
            apply = function() PS.apply(id) end,
        }
    end
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(PS.TICK_S, function() pcall(PS.tick) end)
    end
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "ADDON_LOADED", "PLAYER_LOGIN", "PLAYER_REGEN_ENABLED" }) do pcall(function() ev:RegisterEvent(e) end) end
    ev:SetScript("OnEvent", function() pcall(PS.tick) end)
end

-- ==================================================================== hub59 THE GAME'S OWN UI AS LAYOUT PIECES (stage 2, "our own offsets")
-- The user, 2026-11-17: "the edit mode should include any UI element that is currently turned on, including the wow UI and polestar."
-- Their picks the same day (the stage-2 write-up's options): "Our own offsets" (per character, in DS Forever; NOTHING written into the
-- game: no C_EditMode save, no layout change, no CVar); "Every one that's on" (unit frames and bars first; only what is shown now, the
-- hub58 live rule); "Move them out of combat" (protected frames are listed; a change in a fight is queued and goes on at its end);
-- "Move and resize". Plus the WoW UI's damage meter and Cooldown Manager where this client has them (it does: DamageMeter,
-- blizzard_damagemeter/damagemeter.xml:11; Essential / Utility / BuffIcon / BuffBar CooldownViewer, blizzard_cooldownviewer/
-- cooldownviewer.xml:298-331; both AllowLoadGameType standard, camelot).
--   THE FRAMES (G.REG, in this order: unit frames, then bars, then the rest): each is a piece "g.<frame name>" while that frame exists,
--   is shown (IsVisible) and not at alpha 0 (our own hide switches hide by alpha: then it is not listed). At most 16 are listed (the
--   select columns 8-23, given out in this order to the ones shown now).
--   THE SAFE METHODS: an Edit Mode system frame keeps the game's original SetPoint / ClearAllPoints / SetScale as SetPointBase /
--   ClearAllPointsBase / SetScaleBase (blizzard_editmode/shared/editmodesystemtemplates.lua:9-17) and its plain SetPoint is the
--   manager's override (SetPointOverride: SetSnappedToFrame + EditModeManagerFrame:OnEditModeSystemAnchorChanged, which would write
--   tainted fields into the manager). We call ONLY the Base methods on a system frame (rawget: the frame's own fields), the plain ones
--   on a frame that is not a system (the controller bar GamepadMainActionBarFrame, the legend GamepadPersistentInputLegend).
--   THE OFFSET: the frame keeps its own anchor points (whatever the game gave it); each point's offset gets dx / dy (1080-line pixels,
--   in the frame's own scaled units) and its scale our size x the game's own. No entry = the frame is never touched.
--   THE GAME'S PLACE FOLLOWED: while we have not moved a frame, its place is read again every TICK_S; once moved, a first point that is
--   no longer the one we gave it means the game placed it again (its layout update, its Edit Mode closing, its managed-frame layout):
--   that place is read as the new base and our offset goes back on. Post-hooks on EditModeManagerFrame:UpdateLayoutInfo / :ExitEditMode
--   and EDIT_MODE_LAYOUTS_UPDATED do the same at once (deferred a frame: never inside the game's own call). Nothing is moved while the
--   game's own Edit Mode is shown; everything again when it closes.
--   COMBAT: a protected frame (IsProtected: secure, or in a secure frame's anchor family) is never moved in a fight: the change is
--   QUEUED (the document's `queued`, the app's "Moves after the fight") and goes on at PLAYER_REGEN_ENABLED. A plain frame moves at once.
do
    local G = { V = "glay1", TICK_S = 0.5, SN = 50, SX = 200, SS = 10, st = {}, ids = {}, kind = {}, pieces = {}, applies = 0, queued = 0,
                refound = 0, hooked = false }
    WC.gameLay = G
    G.REG = {
        { "PlayerFrame", "u" }, { "TargetFrame", "u" }, { "FocusFrame", "u" }, { "PetFrame", "u" }, { "PartyFrame", "u" },
        { "CompactRaidFrameContainer", "u" }, { "BossTargetFrameContainer", "u" },
        { "GamepadMainActionBarFrame", "b" }, { "GamepadPersistentInputLegend", "b" }, { "MainActionBar", "b" },
        { "MultiBarBottomLeft", "b" }, { "MultiBarBottomRight", "b" }, { "MultiBarRight", "b" }, { "MultiBarLeft", "b" },
        { "MultiBar5", "b" }, { "MultiBar6", "b" }, { "MultiBar7", "b" }, { "StanceBar", "b" }, { "PetActionBar", "b" },
        { "PossessActionBar", "b" }, { "MultiCastActionBarFrame", "b" },
        { "MinimapCluster", "o" }, { "BuffFrame", "o" }, { "DebuffFrame", "o" }, { "ChatFrame1", "o" }, { "ObjectiveTrackerFrame", "o" },
        { "PlayerCastingBarFrame", "o" }, { "GamepadPlayerCastingBarFrame", "o" }, { "DamageMeter", "o" },
        { "EssentialCooldownViewer", "o" }, { "UtilityCooldownViewer", "o" }, { "BuffIconCooldownViewer", "o" },
        { "BuffBarCooldownViewer", "o" }, { "MicroMenuContainer", "o" }, { "BagsBar", "o" }, { "MainStatusTrackingBarContainer", "o" },
        { "SecondaryStatusTrackingBarContainer", "o" }, { "DurabilityFrame", "o" }, { "MirrorTimerContainer", "o" },
        { "QueueStatusButton", "o" }, { "ExtraAbilityContainer", "o" }, { "SwingTimerMainHandFrame", "o" },
        { "SwingTimerOffHandFrame", "o" }, { "SwingTimerRangedFrame", "o" },
    }
    local PT = { TOPLEFT = { 0, 1 }, TOP = { 0.5, 1 }, TOPRIGHT = { 1, 1 }, LEFT = { 0, 0.5 }, CENTER = { 0.5, 0.5 }, RIGHT = { 1, 0.5 },
                 BOTTOMLEFT = { 0, 0 }, BOTTOM = { 0.5, 0 }, BOTTOMRIGHT = { 1, 0 } }
    local function Ly() return type(WC.lay) == "table" and WC.lay or nil end
    local function n(v)
        if type(v) ~= "number" or v ~= v or v == math.huge or v == -math.huge then return nil end
        if type(WC.isPlain) == "function" and not WC.isPlain(v) then return nil end
        return v
    end
    local function combatNow() local ok, v = pcall(InCombatLockdown); return ok and v == true end
    function G.editMode()
        local em = rawget(_G, "EditModeManagerFrame")
        if type(em) ~= "table" or type(em.IsShown) ~= "function" then return false end
        local ok, v = pcall(em.IsShown, em)
        return ok and v == true
    end
    function G.frame(id)
        local f = type(id) == "string" and rawget(_G, id:sub(3)) or nil
        return (type(f) == "table" and type(f.GetObjectType) == "function") and f or nil
    end
    local function prot(f) local ok, v = pcall(function() return f:IsProtected() end); return ok and v == true end
    G.prot = prot
    -- the game's original method on a system frame (its own field), else the frame's plain one
    local function m(f, name)
        local b = rawget(f, name .. "Base")
        if type(b) == "function" then return b, true end
        return f[name], false
    end
    G.method = m
    -- the frame's rect now, in 1080-line pixels from the top-left (nil = not laid out)
    function G.rectNow(f)
        local L = Ly()
        if not L then return nil end
        local W, H, k = L.screen()
        local uh = H / k
        local okL, l = pcall(f.GetLeft, f); local okT, t = pcall(f.GetTop, f)
        local okW, w = pcall(f.GetWidth, f); local okH, h = pcall(f.GetHeight, f)
        local okE, es = pcall(f.GetEffectiveScale, f)
        local okU, ues = pcall(function() return UIParent:GetEffectiveScale() end)
        l, t, w, h = okL and n(l), okT and n(t), okW and n(w), okH and n(h)
        es, ues = okE and n(es) or 1, okU and n(ues) or 1
        if not (l and t and w and h) or es <= 0 or ues <= 0 then return nil end
        local r = es / ues
        return { x = l * r * k, y = (uh - t * r) * k, w = w * r * k, h = h * r * k, es = r }
    end
    -- the game's own place of [id] (only ever read while our offset is not on it)
    function G.capture(id)
        local s = G.st[id]
        local f = G.frame(id)
        if not s or not f or s.moved then return false end
        local okN, np = pcall(f.GetNumPoints, f)
        np = okN and n(np) or 0
        if np < 1 then return false end
        local pts = {}
        for i = 1, np do
            local ok, p, rel, rp, x, y = pcall(f.GetPoint, f, i)
            if not ok or type(p) ~= "string" or not PT[p] then return false end
            pts[i] = { p = p, rel = rel, rp = (type(rp) == "string" and PT[rp]) and rp or p, x = n(x) or 0, y = n(y) or 0 }
        end
        local r = G.rectNow(f)
        if not r then return false end
        local okS, own = pcall(f.GetScale, f)
        own = okS and n(own) or 1
        if own <= 0 then own = 1 end
        local fx = PT[pts[1].p]
        s.base = { pts = pts, r = r, es = r.es, own = own, ax = r.x + r.w * fx[1], ay = r.y + r.h * (1 - fx[2]) }
        return true
    end
    -- the frame still at the first point we gave it
    function G.ours(id)
        local s, f = G.st[id], G.frame(id)
        local me = s and s.mine
        if not f or not me then return false end
        local ok, p, _, rp, x, y = pcall(f.GetPoint, f, 1)
        return ok and p == me.p and rp == me.rp and math.abs((n(x) or 1e9) - me.x) < 0.01 and math.abs((n(y) or 1e9) - me.y) < 0.01
    end
    -- our entry on [id] (or the game's own place back): never while the game's Edit Mode shows, a protected frame never in a fight
    function G.apply(id)
        local s, f, L = G.st[id], G.frame(id), Ly()
        if not s or not f or not L then return false end
        if not s.base then G.capture(id) end
        local b = s.base
        if not b then return false end
        local e = L.get(id)
        if e == nil and not s.moved then s.pending = nil; return false end
        if G.editMode() then s.pending = true; return false end
        if combatNow() and prot(f) then
            if not s.pending then G.queued = G.queued + 1 end
            s.pending = true
            return false
        end
        s.pending = nil
        local sc = e and ((n(e.s) or 100) / 100) or 1
        local dx, dy = e and (n(e.dx) or 0) or 0, e and (n(e.dy) or 0) or 0
        local nes = b.es * sc
        local setScale = m(f, "SetScale")
        local clear = m(f, "ClearAllPoints")
        local setPoint = m(f, "SetPoint")
        pcall(setScale, f, b.own * sc)
        pcall(clear, f)
        local first
        for i, p in ipairs(b.pts) do
            local x, y = (p.x * b.es + L.u(dx)) / nes, (p.y * b.es - L.u(dy)) / nes
            pcall(setPoint, f, p.p, p.rel, p.rp, x, y)
            if i == 1 then first = { p = p.p, rp = p.rp, x = x, y = y } end
        end
        s.mine = first
        s.mineScale = b.own * sc
        s.moved = e ~= nil
        G.applies = G.applies + 1
        return true
    end
    -- the game's place followed: ours moved by the game = its new place read, ours back on; not ours = its place read again
    function G.check(id)
        local s = G.st[id]
        if not s or G.editMode() then return end
        if s.moved and not G.ours(id) then
            local f = G.frame(id)
            if not f then return end
            if combatNow() and prot(f) then                            -- (its place is read again at the fight's end)
                if not s.pending then G.queued = G.queued + 1 end
                s.pending = true
                return
            end
            -- placed again with OUR size still on it: the game's own size back first, so its place is read as the game has it
            local okS, cur = pcall(f.GetScale, f)
            cur = okS and n(cur) or nil
            if cur and s.mineScale and s.base and math.abs(cur - s.mineScale) < 1e-6 then pcall(m(f, "SetScale"), f, s.base.own) end
            s.moved = false
            G.refound = G.refound + 1
            G.capture(id)
            G.apply(id)
        elseif not s.moved then
            G.capture(id)
            if Ly() and Ly().get(id) ~= nil then G.apply(id) end
        end
        if s.pending and not combatNow() then G.apply(id) end
    end
    function G.all() for _, id in ipairs(G.ids) do pcall(G.check, id) end end
    local soonAt = false
    function G.soon()
        if soonAt then return end
        soonAt = true
        C_Timer.After(0, function() soonAt = false; G.all() end)
    end
    -- shown now: the frame there, visible, not at alpha 0 (our own hide switches), its place readable
    function G.shown(id)
        local f = G.frame(id)
        if not f then return false end
        local okV, v = pcall(f.IsVisible, f)
        if not (okV and v == true) then return false end
        local okA, a = pcall(function() return f.GetEffectiveAlpha and f:GetEffectiveAlpha() or f:GetAlpha() end)
        a = okA and n(a) or 1
        if a <= 0.01 then return false end
        local s = G.st[id]
        if s and not s.base then G.capture(id) end
        return s ~= nil and s.base ~= nil
    end
    function G.queuedNow()
        local c = 0
        for _, id in ipairs(G.ids) do if G.st[id] and G.st[id].pending then c = c + 1 end end
        return c
    end
    -- the frames that exist now (a load-on-demand one joins when it comes): true when the set changed
    function G.find()
        local before = #G.ids
        for _, r in ipairs(G.REG) do
            local id = "g." .. r[1]
            if not G.st[id] and G.frame(id) then
                G.st[id] = {}
                G.kind[id] = r[2]
                G.pieces[id] = G.piece(id, r[2])
            end
        end
        G.ids = {}
        for _, r in ipairs(G.REG) do local id = "g." .. r[1]; if G.st[id] then G.ids[#G.ids + 1] = id end end
        return #G.ids ~= before
    end
    function G.piece(id, kind)
        return {
            id = id, game = true, kind = kind, sn = G.SN, sx = G.SX, ss = G.SS,
            base = function()
                local b = G.st[id] and G.st[id].base
                if not b then return 0, 0 end
                return b.ax, b.ay
            end,
            size = function(e)
                local b = G.st[id] and G.st[id].base
                local sc = ((e and n(e.s)) or 100) / 100
                if not b then return 0, 0 end
                return b.r.w * sc, b.r.h * sc
            end,
            off = function(w, h)
                local b = G.st[id] and G.st[id].base
                local p = PT[b and b.pts[1].p or "TOPLEFT"]
                return -w * p[1], -h * (1 - p[2])
            end,
            on = function() return G.shown(id) end,
            apply = function() G.apply(id) end,
            prot = function() local f = G.frame(id); return f ~= nil and prot(f) end,
            pending = function() return G.st[id] ~= nil and G.st[id].pending == true end,
        }
    end
    function G.hook()
        if G.hooked then return end
        local em = rawget(_G, "EditModeManagerFrame")
        if type(em) ~= "table" then return end
        G.hooked = true
        for _, k in ipairs({ "UpdateLayoutInfo", "ExitEditMode" }) do
            if type(em[k]) == "function" then pcall(hooksecurefunc, em, k, function() G.soon() end) end
        end
        if type(em.HookScript) == "function" then pcall(em.HookScript, em, "OnHide", function() G.soon() end) end
    end
    -- fb10 (fix/addon-frame-budget): nothing of ours on any game frame (no saved layout entry, none moved or waiting, the
    -- layout editor closed): the game's places are read again every IDLE_EVERY-th tick only, not every TICK_S
    G.IDLE_EVERY, G.idleN = 6, 0
    function G.idle()
        local L = Ly()
        if not L or L.editing then return false end
        local t = type(L.store) == "function" and L.store() or nil
        if t ~= nil and next(t) ~= nil then return false end
        for _, id in ipairs(G.ids) do
            local s = G.st[id]
            if s and (s.moved or s.pending or not s.base) then return false end
        end
        return true
    end
    function G.tick()
        G.find()
        G.hook()
        if G.idle() then
            G.idleN = G.idleN + 1
            if G.idleN % G.IDLE_EVERY ~= 0 then return end
        end
        G.all()
    end
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(G.TICK_S, function() pcall(G.tick) end)
    end
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_LOGIN", "ADDON_LOADED", "EDIT_MODE_LAYOUTS_UPDATED", "PLAYER_REGEN_ENABLED" }) do
        pcall(function() ev:RegisterEvent(e) end)
    end
    ev:SetScript("OnEvent", function(_, e)
        if e == "EDIT_MODE_LAYOUTS_UPDATED" or e == "PLAYER_REGEN_ENABLED" then G.soon() else pcall(G.tick) end
    end)
end

-- ==================================================================== hub63 SPLIT-HUD: a part's word (Settings > Top screen)
-- The user, 2026-11-17: "we need to split out the Buffs controller UI and XP bar" -> "Both"
-- The app's press for a part (the layout editor's row "lay" while that editor is closed, LAY.onCell: what the meters do not take):
-- C_ON 24 / C_OFF 25 / C_RIDE 26 the controller UI, B_* 27-29 the buffs, X_* 30-32 the XP bar. Absolute, so a repeat changes nothing.
do
    local LET = { C = "c", B = "b", X = "x" }
    function HS.cell(col)
        col = tonumber(col)
        if not col then return false end
        for k, v in pairs(HS.C) do
            if v == col then
                local p, w = LET[k:sub(1, 1)], k:sub(3):lower()
                HS.words[p] = (w == "on" or w == "off") and w or nil       -- (hub64: this session; hub80: kept for the restore tap)
                if hub.lyRemember then pcall(hub.lyRemember, "hs", { p, HS.words[p] }) end
                HS.presses = HS.presses + 1
                pcall(HS.apply)
                if emitHub(false) then WC.push() end
                return true
            end
        end
        return false
    end
    function HS.doc()
        return { v = HS.V, cols = HS.C, n = HS.presses, bit = HS.bit or nil,
                 c = HS.word("c"), b = HS.word("b"), x = HS.word("x"),
                 ch = WC.hudHidden == true or nil, bh = riders.off.b or nil, xh = riders.off.x or nil }
    end
end

-- ==================================================================== hub61 THE DAMAGE METER AND THE COOLDOWN MANAGER (Settings > Top screen)
-- The user, 2026-11-17:
--   "DPS meters and also the cooldown manager ... we need to make sure that its consistent with the other picture options"
-- Two tiles on Settings > Top screen > Game windows, beside the game's other windows (the design's picks, 11-17, the recommended ones:
-- "wait, never write the CVar"; Damage meter On / Off / Dynamic = a fight and 15 s after it; ONE Cooldown Manager tile whose band has a
-- line per part; per character).
--   THE FRAMES: the game's DamageMeter (blizzard_damagemeter/damagemeter.xml: one frame, its session windows its children) and the four
--   viewers EssentialCooldownViewer / UtilityCooldownViewer / BuffIconCooldownViewer / BuffBarCooldownViewer (cooldownviewer.xml). All
--   five are Edit Mode systems and the viewers keep a secure half (cooldownviewersecure.lua), so they are NEVER Hide() / Show()n here:
--   hidden = SetAlpha(0) and EnableMouse(false) (the damage meter's own session windows too: they take clicks; the viewers' item frames
--   are left alone), shown = the alpha we found back and the mouse as it was. Mouse changes only out of a fight.
--   READ ONLY OF THE GAME'S OPTIONS: GetCVarBool("damageMeterEnabled" / "cooldownViewerEnabled") and C_DamageMeter.
--   IsDamageMeterAvailable() / C_CooldownViewer.IsCooldownViewerAvailable() are REPORTED (dok / dav / cok / cav); the game's option off =
--   the app's "Off in the game's Options"; the choice is kept and works once the player turns the option on. Never SetCVar, never the
--   game's Settings panel, CooldownViewerSettings or Edit Mode opened or closed.
--   THE CHOICE: the app's (per character), sent on the layout editor's row "lay" while that editor is CLOSED - its select and command
--   columns 0-23 do nothing then (LAY.onCell), and the pad has no free row (56 of 56): DMG_OFF 0 / DMG_ON 1 / DMG_DYN 2, CDM_OFF 3 /
--   CDM_ON 4, the parts' mask on 8 + mask (8..23: bit 0 Essential, 1 Utility, 2 Buff icons, 3 Buff bars). The row is described only
--   while the Settings room holds the controller, so a press is always the player's own on that page. hub62: a cell inside MT_GRACE_S of
--   any close of the editor (ours: the game's Edit Mode, the room gone; the app's Close) is dropped - the app's editor may still send a
--   select on its last "open" document - and the app taps a choice again (GameUi.mtStep, 1.5 s) until the word matches. Kept per character in
--   WowCompanionDB.meters[name-realm] (only this key is ours), so it holds after a /reload or a login without the app.
--   A press in a fight waits for its end (q: the app's "Changes when combat ends"); Dynamic's alpha goes up at PLAYER_REGEN_DISABLED
--   (before the lockdown; alpha is not protected anyway, the mouse stays off in Dynamic) and back to 0 LINGER_S after
--   PLAYER_REGEN_ENABLED (the numbers are read after the pull), cancelled by a new fight.
--   EDIT MODE: its opacity setting puts a viewer's alpha back (EditModeCooldownViewerSystemMixin:UpdateSystemSettingOpacity, called on
--   layout changes): a post-hook on it (hooksecurefunc, never a replacement) takes the new opacity as the one to give back and puts 0
--   on again; EDIT_MODE_LAYOUTS_UPDATED and a 1 s look do the same. While the game's own Edit Mode is shown everything is shown (the
--   player is placing it), hidden again when it closes.
do
    local MT = { V = "mt1", LINGER_S = 15,
                 C = { DMG_OFF = 0, DMG_ON = 1, DMG_DYN = 2, CDM_OFF = 3, CDM_ON = 4, PARTS = 8 },
                 PARTS = { "EssentialCooldownViewer", "UtilityCooldownViewer", "BuffIconCooldownViewer", "BuffBarCooldownViewer" },
                 want = {}, live = {}, st = {}, fight = false, linger = false, gen = 0, queued = false, presses = 0, applies = 0,
                 hooked = {}, emHooked = false, soonAt = false }
    WC.meters = MT

    local function charKey()                                            -- hub72: nil until the realm is known
        return ((function() if type(WC.charKey) == "function" then return (WC.charKey()) end; local ok, k = pcall(function() local n, r = UnitName("player"), GetRealmName(); if type(n) == "string" and type(r) == "string" and n:find("%S") and r:find("%S") and r ~= "?" and r ~= "_" then return n .. "-" .. r end end); return ok and k or nil end)())
    end
    local function copy(t) local o = {}; for k, v in pairs(t) do o[k] = v end; return o end
    local function fight()
        local ok, v = pcall(InCombatLockdown)
        return ok and v == true
    end
    local function frame(name)
        local f = rawget(_G, name)
        if type(f) == "table" and type(f.SetAlpha) == "function" and type(f.GetAlpha) == "function" then return f end
        return nil
    end
    local function editing()
        local em = rawget(_G, "EditModeManagerFrame")
        if type(em) ~= "table" or type(em.IsShown) ~= "function" then return false end
        local ok, v = pcall(em.IsShown, em)
        return ok and v == true
    end
    -- the game's own option, read only (nil = this client has no such call)
    local function cvar(name)
        local cv = rawget(_G, "C_CVar")
        local fn = (type(cv) == "table" and type(cv.GetCVarBool) == "function") and cv.GetCVarBool or rawget(_G, "GetCVarBool")
        if type(fn) ~= "function" then return nil end
        local ok, v = pcall(fn, name)
        if not ok then return nil end
        return v == true or v == 1 or v == "1"
    end
    local function avail(ns, fn)
        local t = rawget(_G, ns)
        if type(t) ~= "table" or type(t[fn]) ~= "function" then return nil end
        local ok, v = pcall(t[fn])
        if not ok then return nil end
        return v == true
    end

    -- ---------------------------------------------------------------- the store (per character; only WowCompanionDB.meters is ours)
    -- hub73: the record read from the store under [k] (nil k = nothing)
    local function readRec(k)
        local db = type(WowCompanionDB) == "table" and type(WowCompanionDB.meters) == "table" and WowCompanionDB.meters or nil
        local e = db and k and db[k] or nil
        local w = {}
        if type(e) == "table" then
            if e.d == "on" or e.d == "off" or e.d == "dyn" then w.dmg = e.d end
            if type(e.c) == "boolean" then w.cdm = e.c end
            if type(e.p) == "number" and e.p >= 0 and e.p <= 15 then w.parts = math.floor(e.p) end
        end
        return w
    end
    function MT.load()
        MT.key = charKey()
        MT.pressed = {}
        local w = readRec(MT.key)
        MT.want = w
        MT.live = copy(w)
    end
    -- hub73 THE KEY CAN COME LATE (the realm-key review): when charKey() is not the key the record was read under, the new key's
    -- stored record is read; only this session's own presses (made while no key was known) are laid on top; a record is never
    -- written under a key it was not read under. True when the key is known.
    function MT.sync()
        local k = charKey()
        if not k then return false end
        if k == MT.key then return true end
        local w = readRec(k)
        if MT.key == nil then for f in pairs(MT.pressed or {}) do w[f] = MT.want[f] end end
        MT.key, MT.pressed = k, {}
        MT.want = w
        if fight() then MT.queued = true else MT.live = copy(w); pcall(MT.apply) end
        return true
    end
    function MT.save()
        if not MT.sync() then return end
        local k = MT.key
        if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
        if type(WowCompanionDB.meters) ~= "table" then WowCompanionDB.meters = {} end
        local w = MT.want
        WowCompanionDB.meters[k] = (w.dmg ~= nil or w.cdm ~= nil or w.parts ~= nil) and { d = w.dmg, c = w.cdm, p = w.parts } or nil
    end

    -- ---------------------------------------------------------------- shown or not (by alpha and mouse only)
    -- part "dmg", or a viewer's index 1..4 (its bit in the parts' mask)
    function MT.wantShown(part)
        if editing() then return true end
        local w = MT.live
        if part == "dmg" then
            if w.dmg == "off" then return false end
            if w.dmg == "dyn" then return MT.fight or MT.linger end
            return true
        end
        if w.cdm == false then return false end
        local p = w.parts or 15
        return math.floor(p / 2 ^ (part - 1)) % 2 == 1
    end
    local function mouseOff(s, f, kids)
        if s.mouseOff or fight() then return end
        s.mouseOff, s.mice = true, {}
        local list = { f }
        if kids and type(f.GetChildren) == "function" then
            local ok, a, b, c, d, e2, g, h2, i = pcall(f.GetChildren, f)
            if ok then for _, k in ipairs({ a, b, c, d, e2, g, h2, i }) do if type(k) == "table" then list[#list + 1] = k end end end
        end
        for _, x in ipairs(list) do
            if type(x.IsMouseEnabled) == "function" and type(x.EnableMouse) == "function" then
                local ok, on = pcall(x.IsMouseEnabled, x)
                if ok and on then pcall(x.EnableMouse, x, false); s.mice[#s.mice + 1] = x end
            end
        end
    end
    local function mouseBack(s)
        if not s.mouseOff or fight() then return end
        for _, x in ipairs(s.mice or {}) do pcall(x.EnableMouse, x, true) end
        s.mouseOff, s.mice = false, nil
    end
    local function hideF(name, f, kids)
        local s = MT.st[name] or {}
        MT.st[name] = s
        if not s.hidden then s.a0 = f:GetAlpha(); s.hidden = true end
        if f:GetAlpha() ~= 0 then s.guard = true; f:SetAlpha(0); s.guard = false end
        mouseOff(s, f, kids)
    end
    -- [keepMouseOff]: Dynamic (the mouse stays off, so a fight never needs a protected call)
    local function showF(name, f, keepMouseOff, kids)
        local s = MT.st[name]
        if not s then
            if keepMouseOff then s = {}; MT.st[name] = s; mouseOff(s, f, kids) end
            return
        end
        if s.hidden then s.guard = true; f:SetAlpha(s.a0 or 1); s.guard = false; s.hidden = false end
        if keepMouseOff then mouseOff(s, f, kids) else mouseBack(s) end
    end
    -- the game gave a hidden frame its alpha back (Edit Mode's opacity): that is the alpha to give back later; 0 again
    function MT.reassert(name)
        local s = MT.st[name]
        local f = frame(name)
        if not (s and s.hidden and f) or s.guard then return end
        local a = f:GetAlpha()
        if a ~= 0 then s.a0 = a; s.guard = true; f:SetAlpha(0); s.guard = false end
    end
    function MT.apply()
        MT.applies = MT.applies + 1
        if not fight() and MT.queued then MT.live = copy(MT.want); MT.queued = false end
        local f = frame("DamageMeter")
        if f then
            if MT.wantShown("dmg") then showF("DamageMeter", f, MT.live.dmg == "dyn", true) else hideF("DamageMeter", f, true) end
        end
        for i, n in ipairs(MT.PARTS) do
            local v = frame(n)
            if v then if MT.wantShown(i) then showF(n, v, false) else hideF(n, v) end end
        end
        MT.hook()
    end
    function MT.soon()
        if MT.soonAt then return end
        MT.soonAt = true
        C_Timer.After(0, function() MT.soonAt = false; pcall(MT.apply); MT.emit() end)
    end
    -- post-hooks only (hooksecurefunc): a viewer's opacity setting, the game's Edit Mode shown / hidden
    function MT.hook()
        for _, n in ipairs(MT.PARTS) do
            local v = frame(n)
            if v and not MT.hooked[n] and type(v.UpdateSystemSettingOpacity) == "function" then
                MT.hooked[n] = true
                pcall(hooksecurefunc, v, "UpdateSystemSettingOpacity", function() MT.reassert(n) end)
            end
        end
        local em = rawget(_G, "EditModeManagerFrame")
        if not MT.emHooked and type(em) == "table" and type(em.HookScript) == "function" then
            MT.emHooked = true
            pcall(em.HookScript, em, "OnShow", function() MT.soon() end)
            pcall(em.HookScript, em, "OnHide", function() MT.soon() end)
        end
    end

    -- ---------------------------------------------------------------- the player's press (a cell of "lay" while the editor is closed)
    function MT.cell(col)
        MT.sync()                                                       -- hub73: the press lands on the record of the key it is saved under
        local C, w = MT.C, MT.want
        col = tonumber(col)
        if not col then return false end
        if col == C.DMG_OFF then w.dmg = "off" elseif col == C.DMG_ON then w.dmg = "on" elseif col == C.DMG_DYN then w.dmg = "dyn"
        elseif col == C.CDM_OFF then w.cdm = false elseif col == C.CDM_ON then w.cdm = true
        elseif col >= C.PARTS and col < C.PARTS + 16 and col == math.floor(col) then w.parts = col - C.PARTS
        else return false end
        if MT.key == nil then MT.pressed = MT.pressed or {}; MT.pressed[(col <= C.DMG_DYN and "dmg") or (col <= C.CDM_ON and "cdm") or "parts"] = true end
        MT.presses = MT.presses + 1
        MT.save()
        if fight() then MT.queued = true else MT.live = copy(w); pcall(MT.apply) end
        MT.emit()
        return true
    end

    -- ---------------------------------------------------------------- the hub document's `mt`
    function MT.doc()
        local w = MT.want
        local cf = false
        for _, n in ipairs(MT.PARTS) do if frame(n) then cf = true end end
        return { v = MT.V, cols = MT.C, n = MT.presses,
                 d = w.dmg or "on", dset = w.dmg ~= nil or nil,
                 c = w.cdm ~= false, cset = w.cdm ~= nil or nil,
                 p = w.parts or 15, pset = w.parts ~= nil or nil,
                 dok = cvar("damageMeterEnabled"), dav = avail("C_DamageMeter", "IsDamageMeterAvailable"), df = frame("DamageMeter") ~= nil,
                 cok = cvar("cooldownViewerEnabled"), cav = avail("C_CooldownViewer", "IsCooldownViewerAvailable"), cf = cf,
                 q = MT.queued or nil, fight = MT.fight or nil, linger = MT.linger or nil }
    end
    function MT.emit() if emitHub(false) then WC.push() end end

    -- ---------------------------------------------------------------- the fight, the login, the game's own UI loading
    function MT.fightStart()
        MT.fight, MT.linger = true, false
        MT.gen = MT.gen + 1
        pcall(MT.apply)
        MT.emit()
    end
    function MT.fightEnd()
        MT.fight = false
        MT.linger = true
        local g = MT.gen
        C_Timer.After(MT.LINGER_S, function()
            if MT.gen ~= g or MT.fight then return end
            MT.linger = false
            pcall(MT.apply)
            MT.emit()
        end)
        pcall(MT.apply)
        MT.emit()
    end
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "ADDON_LOADED", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "EDIT_MODE_LAYOUTS_UPDATED",
                         "CVAR_UPDATE" }) do
        pcall(function() ev:RegisterEvent(e) end)
    end
    ev:SetScript("OnEvent", function(_, e, a)
        if e == "PLAYER_LOGIN" then MT.load(); if fight() then MT.queued = true end; pcall(MT.apply); MT.emit()
        elseif e == "ADDON_LOADED" then if a == "Blizzard_DamageMeter" or a == "Blizzard_CooldownViewer" then MT.soon() end
        elseif e == "PLAYER_REGEN_DISABLED" then MT.fightStart()
        elseif e == "PLAYER_ENTERING_WORLD" then if MT.key == nil and MT.sync() then MT.emit() end
        elseif e == "PLAYER_REGEN_ENABLED" then MT.fightEnd(); if MT.key == nil and MT.sync() then MT.emit() end
        elseif e == "EDIT_MODE_LAYOUTS_UPDATED" then MT.soon()
        elseif e == "CVAR_UPDATE" then MT.emit() end
    end)
    -- the 1 s look: anything that gave a hidden frame its alpha back (a frame made again, a refresh we have no hook for)
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(1, function()
            for name, s in pairs(MT.st) do if s.hidden then pcall(MT.reassert, name) end end
            if MT.key == nil and MT.pressed ~= nil and not fight() and MT.sync() then MT.emit() end
        end)
    end
end

-- ==================================================================== hub55 THE TOP-SCREEN LAYOUT EDITOR (stage 1: DS Forever's own pieces)
-- The user, 2026-11-16: "we need to make a way to basically edit the UI locations on the top screen from our UI menu". The design's picks
-- (all the recommended ones): our own pieces now, the game's Edit Mode systems later (stage 2, after the probes and the user's yes);
-- taps that set an EXACT spot (D-pad, stick and a finger on the app's miniature all end as one); a linked piece follows its parent until
-- it is moved (Reset re-attaches it); one saved layout per character, plus "Copy from character"; the app's Settings > Top screen opens it.
--   THE PIECES: each owner exports one (its default anchor `base`, `follow` for a linked piece with no entry, its `size` at an entry, the
--   rect's top-left `off` from the anchor, `on` = shown at all, `apply` = place it again): Trail's HUD (prd18) and compass (cp41), this
--   file's target bar (follows the compass) and party block (uf23), ActionBar's Nintendo bar (nbar3), Chat's top strip (chat37). Each
--   owner places ITSELF by TapPad's WC.lay.get(id); this block only gathers them (LAY.gather), in a fixed order with fixed select columns.
--   THE DRAFT lives here (LAY.draft: id -> entry, or false = the default); the owners draw its eased VIEW while the editor is open (WC.lay
--   .view: each piece eases toward its latest spot between taps, EASE_S); ONLY Save writes WowCompanionDB.lay (the player's press), so
--   SvKeep never carries an unsaved draft. Close (or the Settings room letting go) drops the draft; a fight keeps it.
--   THE ROW "lay" (40 cells, the press: TapPad pad6b's onPress, cells with no secure action): the GUEST of the Calendar room's row "cal"
--   (TapPad pad21; the Calendar and the Settings room are never on the bottom screen together), leased here while the Settings room
--   holds the controller (out of combat), so it costs the pad no row. 0-23 select a piece (LAY.SLOT; stage 2 would take 6-23), 24-29 copy
--   that character's layout into the draft (the document's `chars`, in order), 30 / 31 the catcher's reach off / on, 32 / 33 the size one
--   step smaller / bigger, 34 reset the piece, 35 revert all, 36 save, 37 / 38 open with / without the grid, 39 close.
--   THE SPOTS: TapPad pad22's catcher hands every tap's spot (1080-line pixels) to LAY.onSpot: the SELECTED piece's anchor goes there,
--   kept on the screen (and inside its own default rect's reach: the chat strip's border under the edge), whole pixels.
--   ON THE TOP SCREEN while open, out of combat: our own frames in Edit Mode's look - the grid (the app's Grid; spacing the game's own
--   GridSpacing, read only), every piece highlighted (editmode-actionbar-highlight), the selected one in the selected look; and a stick
--   catch of our own (EnableGamePadStick, made once out of combat; Spells' Radial r3 does the same) so the stick glides the piece, not
--   the character.
--   COMBAT: at PLAYER_REGEN_DISABLED the look and the stick catch hide at once and the catcher goes INERT (it hides LINGER_S after its
--   last tap); the draft is kept and the editor comes back at the fight's end. The editor never opens while the game's own Edit Mode is
--   shown (EditModeManagerFrame:IsShown, read only) and closes when it opens. Nothing of the game's is written, shown, hidden or called.
--   THE DOCUMENT "lay": in full on open, on a selection, a command or the row's lease; only the selected piece (`part`) while it moves.
--   STAGE 2 HOOK: LAY.game (nil now) is where the game's Edit Mode systems would join (EditModeManagerFrame.registeredSystemFrames, read
--   only; their save a Character copy of the layout in use, C_EditMode.SaveLayouts then ReloadUI); every piece says g = false today.
do
    local L = WC.lay
    local LAY = { V = "lay1", ROW = "lay", HOST = "cal", COLS = 40, C_CHAR = 24, CHARS = 5, C_RESET_GAME = 29, G_FIRST = 9, G_LAST = 23, C_REACH_OFF = 30, C_REACH_ON = 31,
                  C_SMALLER = 32, C_BIGGER = 33, C_RESET = 34, C_REVERT = 35, C_SAVE = 36, C_OPEN_GRID = 37, C_OPEN = 38, C_CLOSE = 39,
                  EASE_S = 0.12, EMIT_S = 0.1, AWAY_S = 1.0, TICK_S = 0.25, MT_GRACE_S = 3, closedAt = nil, mtDrop = 0,
                  HS_GRACE_S = 2, openedAt = nil, hsDrop = 0,
                  open = false, grid = false, sel = nil, draft = {}, shown = {}, combat = false, rowOk = false, why = nil,
                  n = 0, taps = 0, cells = 0, saves = 0, pieces = {}, order = {}, chars = {}, game = nil }
    WC.layEditor = LAY
    -- hub58: Polestar's arrow and guide (the block above, WC.psLay) after our own six; stage 2 would take 8-23
    -- hub97 (issue 620: "top screen castbar doesn't appear in the layout editor"): ActionBar's top cast bar (nbar48, "cbar") takes
    -- column 8; the game's own frames 9-23
    LAY.ORDER = { "hud", "compass", "target", "party", "nbar", "chat", "psarrow", "psguide", "cbar" }
    LAY.SLOT = { hud = 0, compass = 1, target = 2, party = 3, nbar = 4, chat = 5, psarrow = 6, psguide = 7, cbar = 8 }
    if type(L) ~= "table" then return end                                -- an older TapPad: no editor
    local function num(v) return L.num(v) end
    local function round(v) return math.floor((tonumber(v) or 0) + 0.5) end
    local function r1(v) return math.floor((tonumber(v) or 0) * 10 + 0.5) / 10 end
    local function combatNow() local ok, v = pcall(InCombatLockdown); return ok and v == true end

    -- ---------------------------------------------------------------- the pieces
    function LAY.gather()
        local src = { hud = type(WC.prd) == "table" and WC.prd.lay or nil, compass = type(WC.compass) == "table" and WC.compass.lay or nil,
                      target = type(WC.uf) == "table" and WC.uf.layTarget or nil, party = type(WC.uf) == "table" and WC.uf.layParty or nil,
                      nbar = type(WC.nbar) == "table" and WC.nbar.lay or nil, chat = type(WC.chatTop) == "table" and WC.chatTop.lay or nil,
                      psarrow = type(WC.psLay) == "table" and WC.psLay.pieces.psarrow or nil,
                      psguide = type(WC.psLay) == "table" and WC.psLay.pieces.psguide or nil,
                      cbar = type(WC.nbar) == "table" and WC.nbar.cbLay or nil }
        LAY.pieces, LAY.order, LAY.bySlot = {}, {}, {}
        for _, id in ipairs(LAY.ORDER) do
            local p = src[id]
            if type(p) == "table" and type(p.base) == "function" and type(p.size) == "function" and type(p.apply) == "function" then
                LAY.pieces[id] = p
                LAY.order[#LAY.order + 1] = id
                LAY.bySlot[LAY.SLOT[id]] = id
            end
        end
        -- hub59: the game's own frames that exist now (WC.gameLay), after ours; their select columns are given out by LAY.slots
        local G = WC.gameLay
        if type(G) == "table" then
            pcall(G.find)
            if G.idleN then pcall(G.all) end                             -- (fb10: the places read now, not up to IDLE_EVERY ticks old)
            for _, id in ipairs(G.ids) do
                if G.pieces[id] then LAY.pieces[id] = G.pieces[id]; LAY.order[#LAY.order + 1] = id end
            end
            LAY.gn = #G.ids
        end
        LAY.slots()
        return #LAY.order
    end
    -- hub59: the game pieces SHOWN now get the columns G_FIRST..G_LAST in order (unit frames, bars, the rest); the rest none
    function LAY.slots()
        local c = LAY.G_FIRST
        for _, id in ipairs(LAY.order) do
            local p = LAY.pieces[id]
            if p and p.game then
                if LAY.SLOT[id] ~= nil then LAY.bySlot[LAY.SLOT[id]] = nil; LAY.SLOT[id] = nil end
            end
        end
        for _, id in ipairs(LAY.order) do
            local p = LAY.pieces[id]
            if p and p.game and c <= LAY.G_LAST then
                local okOn, on = pcall(p.on)
                if okOn and on == true then LAY.SLOT[id] = c; LAY.bySlot[c] = id; c = c + 1 end
            end
        end
    end
    -- an entry made plain (nil = the default; an unlinked piece at 0, 0, 100 % IS the default)
    local function norm(id, e)
        if e == nil or e == false then return nil end
        e = L.clean(e)
        local p = LAY.pieces[id]
        if p and not p.link and e.dx == 0 and e.dy == 0 and e.s == 100 then return nil end
        return e
    end
    local function same(a, b)
        if a == nil or b == nil then return a == b end
        return a.dx == b.dx and a.dy == b.dy and a.s == b.s
    end
    -- hub58 (the user, 2026-11-17: "the edit mode should include any UI element that is currently turned on"): a piece is LISTED while
    -- it is turned on (its owner's `want`: the party block solo, the chat strip between messages) else while it is shown (`on`); `vis` =
    -- shown this moment. An unlisted piece gets no box on the top screen and cannot be selected; the document says both, the app lists
    -- only the listed ones, and the tick sends a new document the moment the listed set changes
    local function call(fn) if type(fn) ~= "function" then return nil end; local ok, v = pcall(fn); return ok and v == true end
    function LAY.vis(id) local p = LAY.pieces[id]; return p ~= nil and call(p.on) == true end
    -- the pieces with no off switch of their own: the chat strip (it shows while you type)
    LAY.WANT = { chat = function() return true end }
    function LAY.listed(id)
        local p = LAY.pieces[id]
        if not p then return false end
        if type(p.want) == "function" then return call(p.want) == true end
        if p.game then return LAY.SLOT[id] ~= nil and call(p.on) == true end   -- hub59: shown now, with a select column
        if LAY.WANT[id] then return call(LAY.WANT[id]) == true end
        return call(p.on) == true
    end
    function LAY.listedKey()
        local out = {}
        for _, id in ipairs(LAY.order) do if LAY.listed(id) then out[#out + 1] = id end end
        return table.concat(out, ",")
    end
    -- the draft's entry for [id] (nil = the default): the draft's word, else the saved one
    function LAY.entry(id)
        local d = LAY.draft[id]
        if d == false then return nil end
        if d ~= nil then return norm(id, d) end
        return norm(id, L.saved(id))
    end
    function LAY.isDirty()
        if LAY.gameReset and LAY.gameSetSaved() then return true end
        for _, id in ipairs(LAY.order) do
            if LAY.draft[id] ~= nil and not same(LAY.entry(id), norm(id, L.saved(id))) then return true end
        end
        return false
    end
    -- [id]'s anchor and rect at entry [e] (1080-line pixels from the top-left)
    function LAY.rect(id, e)
        local p = LAY.pieces[id]
        if not p then return nil end
        local ax, ay
        if e == nil and type(p.follow) == "function" then ax, ay = p.follow() else
            local bx, by = p.base()
            ax, ay = (bx or 0) + ((e and e.dx) or 0), (by or 0) + ((e and e.dy) or 0)
        end
        local w, h = p.size(e)
        w, h = num(w) or 0, num(h) or 0
        local ox, oy = 0, 0
        if type(p.off) == "function" then ox, oy = p.off(w, h) end
        return { x = ax + (ox or 0), y = ay + (oy or 0), w = w, h = h, ax = ax, ay = ay, ox = ox or 0, oy = oy or 0 }
    end
    -- the anchor kept on the screen (and within the piece's own default rect's reach, as the chat strip's border under the edge)
    function LAY.keepOn(id, ax, ay, e)
        local W, H = L.screen()
        local r = LAY.rect(id, e)
        local d = LAY.rect(id, nil) or r
        if not r then return ax, ay end
        local x0, x1 = math.min(0, d.x), math.max(W, d.x + d.w)
        local y0, y1 = math.min(0, d.y), math.max(H, d.y + d.h)
        local x, y = ax + r.ox, ay + r.oy
        if r.w <= x1 - x0 then x = math.max(x0, math.min(x1 - r.w, x)) else x = x0 end
        if r.h <= y1 - y0 then y = math.max(y0, math.min(y1 - r.h, y)) else y = y0 end
        return round(x - r.ox), round(y - r.oy)
    end
    -- the draft takes [e] for [id] (nil / false = the default), then the piece and what follows it are placed again
    function LAY.set(id, e)
        LAY.draft[id] = norm(id, e) or false
        if LAY.frame then LAY.frame:Show() end                          -- the view eases there
    end
    -- an entry for [id] that keeps where it stands now (a linked piece's first move or size: its follow place made its own)
    local function ownEntry(id)
        local e = LAY.entry(id)
        if e then return { dx = e.dx, dy = e.dy, s = e.s } end
        local p = LAY.pieces[id]
        local r = LAY.rect(id, nil)
        local bx, by = p.base()
        return { dx = round((r and r.ax or bx) - bx), dy = round((r and r.ay or by) - by), s = 100 }
    end

    -- ---------------------------------------------------------------- the view (what the owners draw while open): eased toward the draft
    local function viewStep(dt, now)
        local moved = false
        for _, id in ipairs(LAY.order) do
            local want = LAY.entry(id)
            local cur = LAY.shown[id]
            local p = LAY.pieces[id]
            if now or cur == nil then
                cur = want and { dx = want.dx, dy = want.dy, s = want.s } or false
                moved = moved or LAY.shown[id] ~= cur
            elseif want == nil and p.link then
                if cur ~= false then cur = false; moved = true end      -- a linked piece back on its parent: at once
            else
                local tx, ty, ts = (want and want.dx) or 0, (want and want.dy) or 0, (want and want.s) or 100
                if cur == false then cur = { dx = 0, dy = 0, s = 100 } end
                local k = math.min(1, (dt or 0) / LAY.EASE_S)
                local nx, ny = cur.dx + (tx - cur.dx) * k, cur.dy + (ty - cur.dy) * k
                if math.abs(tx - nx) < 0.5 then nx = tx end
                if math.abs(ty - ny) < 0.5 then ny = ty end
                if nx ~= cur.dx or ny ~= cur.dy or ts ~= cur.s then moved = true end
                cur = { dx = nx, dy = ny, s = ts }
                if want == nil and nx == 0 and ny == 0 and ts == 100 then cur = false end
            end
            LAY.shown[id] = cur
        end
        return moved
    end
    -- every piece placed again by its owner (each reads WC.lay.get, the view while open)
    function LAY.applyAll()
        for _, id in ipairs(LAY.order) do
            local p = LAY.pieces[id]
            if p then pcall(p.apply) end
        end
    end
    -- the view as the owners read it: whole pixels (the view's floats are the ease's own)
    local function publish()
        local v = {}
        for id, e in pairs(LAY.shown) do
            if e == false then v[id] = false else v[id] = { dx = round(e.dx), dy = round(e.dy), s = e.s } end
        end
        L.view = v
    end

    -- ---------------------------------------------------------------- the look on the top screen (our own frames, Edit Mode's)
    local KIT = { hi = "editmode-actionbar-highlight", sel = "editmode-actionbar-selected" }
    local FALL = { hi = { 0.25, 0.62, 1, 0.9 }, sel = { 1, 0.82, 0, 1 } }
    local function atlasOk(a)
        if C_Texture and type(C_Texture.GetAtlasInfo) == "function" then
            local ok, info = pcall(C_Texture.GetAtlasInfo, a)
            return ok and type(info) == "table" and info or nil
        end
        return nil
    end
    -- one box: the kit's nine-slice when the client has it, else a plain edge in its colour
    local function boxMake(parent)
        local b = CreateFrame("Frame", nil, parent)
        b:EnableMouse(false)
        b.t = {}
        for _, k in ipairs({ "c", "tl", "tr", "bl", "br", "top", "bot", "lft", "rgt" }) do b.t[k] = b:CreateTexture(nil, "ARTWORK") end
        b:Hide()
        return b
    end
    local function boxLook(b, look)
        if b.look == look then return end
        b.look = look
        local kit = KIT[look]
        local corner, info = kit .. "-NineSlice-Corner", nil
        info = atlasOk(corner)
        local t = b.t
        local px = L.u(1)
        for _, x in pairs(t) do x:ClearAllPoints() end
        if info then
            -- the game's EditModeSystemSelectionLayout: the corners at the kit's own size, 8 units outside the box, mirrored
            local function corn(tex, point, ox, oy, flipX, flipY)
                pcall(tex.SetAtlas, tex, corner, true)
                local l, r, tp, bt = num(info.leftTexCoord) or 0, num(info.rightTexCoord) or 1, num(info.topTexCoord) or 0, num(info.bottomTexCoord) or 1
                if flipX then l, r = r, l end
                if flipY then tp, bt = bt, tp end
                pcall(tex.SetTexCoord, tex, l, r, tp, bt)
                tex:SetPoint(point, b, point, ox, oy)
            end
            corn(t.tl, "TOPLEFT", -8, 8, false, false); corn(t.tr, "TOPRIGHT", 8, 8, true, false)
            corn(t.bl, "BOTTOMLEFT", -8, -8, false, true); corn(t.br, "BOTTOMRIGHT", 8, -8, true, true)
            pcall(t.top.SetAtlas, t.top, "_" .. kit .. "-NineSlice-EdgeTop"); pcall(t.bot.SetAtlas, t.bot, "_" .. kit .. "-NineSlice-EdgeBottom")
            pcall(t.lft.SetAtlas, t.lft, "!" .. kit .. "-NineSlice-EdgeLeft"); pcall(t.rgt.SetAtlas, t.rgt, "!" .. kit .. "-NineSlice-EdgeRight")
            t.top:SetPoint("TOPLEFT", t.tl, "TOPRIGHT"); t.top:SetPoint("BOTTOMRIGHT", t.tr, "BOTTOMLEFT")
            t.bot:SetPoint("TOPLEFT", t.bl, "TOPRIGHT"); t.bot:SetPoint("BOTTOMRIGHT", t.br, "BOTTOMLEFT")
            t.lft:SetPoint("TOPLEFT", t.tl, "BOTTOMLEFT"); t.lft:SetPoint("BOTTOMRIGHT", t.bl, "TOPRIGHT")
            t.rgt:SetPoint("TOPLEFT", t.tr, "BOTTOMLEFT"); t.rgt:SetPoint("BOTTOMRIGHT", t.br, "TOPRIGHT")
            pcall(t.c.SetAtlas, t.c, kit .. "-NineSlice-Center")
            t.c:SetPoint("TOPLEFT", b, "TOPLEFT", -8, 8); t.c:SetPoint("BOTTOMRIGHT", b, "BOTTOMRIGHT", 8, -8)
        else
            local c = FALL[look]
            local e = 2 * px
            for _, k in ipairs({ "tl", "tr", "bl", "br" }) do t[k]:SetColorTexture(0, 0, 0, 0); t[k]:SetSize(e, e) end
            t.tl:SetPoint("TOPLEFT"); t.tr:SetPoint("TOPRIGHT"); t.bl:SetPoint("BOTTOMLEFT"); t.br:SetPoint("BOTTOMRIGHT")
            for _, k in ipairs({ "top", "bot", "lft", "rgt" }) do t[k]:SetColorTexture(c[1], c[2], c[3], c[4]) end
            t.top:SetPoint("TOPLEFT"); t.top:SetPoint("TOPRIGHT"); t.top:SetHeight(e)
            t.bot:SetPoint("BOTTOMLEFT"); t.bot:SetPoint("BOTTOMRIGHT"); t.bot:SetHeight(e)
            t.lft:SetPoint("TOPLEFT"); t.lft:SetPoint("BOTTOMLEFT"); t.lft:SetWidth(e)
            t.rgt:SetPoint("TOPRIGHT"); t.rgt:SetPoint("BOTTOMRIGHT"); t.rgt:SetWidth(e)
            t.c:SetColorTexture(c[1], c[2], c[3], look == "sel" and 0.18 or 0.12)
            t.c:SetPoint("TOPLEFT", e, -e); t.c:SetPoint("BOTTOMRIGHT", -e, e)
        end
    end
    local function lookMake()
        if LAY.look then return LAY.look end
        local f = CreateFrame("Frame", nil, UIParent)
        f:SetAllPoints(UIParent)
        f:SetFrameStrata("DIALOG")
        f:EnableMouse(false)
        f:Hide()
        f.box = {}
        local g = CreateFrame("Frame", nil, UIParent)                 -- the grid, behind every piece
        g:SetAllPoints(UIParent)
        g:SetFrameStrata("BACKGROUND")
        g:EnableMouse(false)
        g:Hide()
        g.lines = {}
        f.grid = g
        LAY.look = f
        return f
    end
    -- the game's own Edit Mode grid settings (read only): shown, its spacing in 1080-line pixels
    function LAY.gameGrid()
        if type(C_EditMode) ~= "table" or type(C_EditMode.GetAccountSettings) ~= "function" or type(Enum) ~= "table" then return nil end
        local E = Enum.EditModeAccountSetting
        if type(E) ~= "table" then return nil end
        local ok, list = pcall(C_EditMode.GetAccountSettings)
        if not ok or type(list) ~= "table" then return nil end
        local on, sp = nil, nil
        for _, it in ipairs(list) do
            if type(it) == "table" then
                if it.setting == E.ShowGrid then on = num(it.value) == 1 end
                if it.setting == E.GridSpacing then sp = num(it.value) end
            end
        end
        local _, _, k = L.screen()
        return { on = on or false, sp = sp and r1(sp * k) or nil }
    end
    local function gridDraw()
        local f = lookMake()
        local g = f.grid
        local gg = LAY.gg or {}
        local W, H, k = L.screen()
        local sp = num(gg.sp) or (100 * k)
        if sp < 10 then sp = 10 end
        local key = string.format("%.1f|%.1f|%.1f", sp, W, H)
        if g.key == key then return end
        g.key = key
        for _, ln in ipairs(g.lines) do ln:Hide() end
        local n = 0
        local function line(vertical, off, centre)
            n = n + 1
            local t = g.lines[n]
            if not t then t = g:CreateTexture(nil, "ARTWORK"); g.lines[n] = t end
            t:ClearAllPoints()
            if centre then t:SetColorTexture(0.75, 0.75, 0.75, 0.55) else t:SetColorTexture(0.5, 0.5, 0.5, 0.35) end
            local th = L.u(1)
            if vertical then t:SetPoint("TOP", g, "TOP", L.u(off), 0); t:SetPoint("BOTTOM", g, "BOTTOM", L.u(off), 0); t:SetWidth(th)
            else t:SetPoint("LEFT", g, "LEFT", 0, -L.u(off)); t:SetPoint("RIGHT", g, "RIGHT", 0, -L.u(off)); t:SetHeight(th) end
            t:Show()
        end
        -- from the centre outward, as the game's grid
        line(true, 0, true); line(false, 0, true)
        for i = 1, math.floor(W / sp / 2) do line(true, i * sp, false); line(true, -i * sp, false) end
        for i = 1, math.floor(H / sp / 2) do line(false, i * sp, false); line(false, -i * sp, false) end
    end
    -- the boxes at the pieces' rects now (the view), the selected one in the selected look
    local function lookDraw()
        local f = lookMake()
        for _, id in ipairs(LAY.order) do
            local b = f.box[id]
            if not b then b = boxMake(f); f.box[id] = b end
            local e = LAY.shown[id]
            local r = LAY.rect(id, (e ~= false and e ~= nil) and e or nil)
            if r and r.w > 0 and r.h > 0 and LAY.listed(id) then
                boxLook(b, id == LAY.sel and "sel" or "hi")
                b:ClearAllPoints()
                b:SetPoint("TOPLEFT", UIParent, "TOPLEFT", L.u(r.x), -L.u(r.y))
                b:SetSize(L.u(r.w), L.u(r.h))
                b:SetAlpha(LAY.vis(id) and 1 or 0.55)
                b:Show()
            else
                b:Hide()
            end
        end
    end
    function LAY.lookSync()
        local f = lookMake()
        local want = LAY.open and not LAY.combat
        if want then
            if not f:IsShown() then f:Show() end
            lookDraw()
            if LAY.grid then gridDraw(); f.grid:Show() else f.grid:Hide() end
        else
            if f:IsShown() then f:Hide() end
            f.grid:Hide()
        end
    end

    -- ---------------------------------------------------------------- the stick catch (Spells' Radial r3, our own copy)
    local stick
    local function stickSync()
        local want = LAY.open and not LAY.combat
        if not stick then
            if not want or combatNow() then return end
            stick = CreateFrame("Frame", "WowCompanionLayStickCatch", UIParent)
            stick:Hide()
            pcall(stick.SetAllPoints, stick, UIParent)
            pcall(stick.EnableMouse, stick, false)
            pcall(stick.SetFrameStrata, stick, "TOOLTIP")
            local ok = pcall(function() stick:EnableGamePadStick(true) end)
            stick.ok = ok
            stick:SetScript("OnGamePadStick", function() return false end)     -- every stick kept: the app glides the piece
            LAY.stick = stick
        end
        if want and stick.ok then if not stick:IsShown() then stick:Show() end elseif stick:IsShown() then stick:Hide() end
    end

    -- ---------------------------------------------------------------- the document
    local function pieceDoc(id)
        local p = LAY.pieces[id]
        local e = LAY.entry(id)
        local r = LAY.rect(id, e)
        if not p or not r then return nil end
        return { id = id, g = p.game == true, k = p.kind, pr = p.prot and call(p.prot) or nil, q = p.pending and call(p.pending) or nil,
                 c = LAY.SLOT[id], x = r1(r.x), y = r1(r.y), w = r1(r.w), h = r1(r.h), ax = r1(r.ax), ay = r1(r.ay),
                 dx = e and e.dx or 0, dy = e and e.dy or 0, s = e and e.s or 100, d = e == nil, sn = p.sn, sx = p.sx, ss = p.ss,
                 l = p.link, m = true, on = LAY.listed(id), vis = LAY.vis(id), ps = p.ps or nil }
    end
    -- the other characters with a saved layout (Copy from character), sorted, at most CHARS
    function LAY.charsNow()
        local out = {}
        local db = type(WowCompanionDB) == "table" and WowCompanionDB.lay or nil
        local me = L.who()
        if type(db) == "table" then
            for name, t in pairs(db) do
                if type(name) == "string" and name ~= me and type(t) == "table" and next(t) ~= nil
                    and not (type(WC.realmOk) == "function" and not WC.realmOk(name:match("^[^%-]+%-(.*)$"))) then out[#out + 1] = name end
            end
        end
        table.sort(out)
        while #out > LAY.CHARS do table.remove(out) end
        LAY.chars = out
        return out
    end
    function LAY.doc(only)
        local W, H = L.screen()
        local d = { type = "lay", v = LAY.V, open = LAY.open, sel = LAY.sel, dirty = LAY.isDirty(), combat = LAY.combat, reach = L.reach,
                    grid = LAY.grid, w = round(W), h = H, n = LAY.n, taps = LAY.taps, cells = LAY.cells, saves = LAY.saves,
                    row = LAY.rowOk and LAY.ROW or nil, held = LAY.held or nil, why = LAY.why, mtDrop = LAY.mtDrop > 0 and LAY.mtDrop or nil, hsDrop = LAY.hsDrop > 0 and LAY.hsDrop or nil,
                    queued = (type(WC.gameLay) == "table" and WC.gameLay.queuedNow() or 0), gset = LAY.gameSet() }
        if only and LAY.pieces[only] then
            d.part = true
            d.p = { pieceDoc(only) }
            return d
        end
        local ps = {}
        for _, id in ipairs(LAY.order) do local pd = pieceDoc(id); if pd then ps[#ps + 1] = pd end end
        d.p = ps
        d.chars = LAY.charsNow()
        d.gg = LAY.gameGrid()
        LAY.gg = d.gg
        d.catch = L.catchDescribe()
        d.pad = WC.pad and type(WC.pad.describe) == "function" and WC.pad.describe() or nil
        return d
    end
    local lastKey = nil
    function LAY.emit(force)
        local d = LAY.doc()
        d.n = nil
        local key = WC.encode(d)
        if key == lastKey and not force then return false end
        lastKey = key
        LAY.n = LAY.n + 1
        d.n = LAY.n
        WC.send(WC.encode(d))
        if type(WC.pushThrottled) == "function" then WC.pushThrottled() else WC.push() end
        return true
    end
    -- the selected piece only, at most every EMIT_S while it moves
    local partSoon = false
    function LAY.part(id)
        if partSoon then return end
        partSoon = true
        C_Timer.After(LAY.EMIT_S, function()
            partSoon = false
            LAY.n = LAY.n + 1
            WC.send(WC.encode(LAY.doc(id or LAY.sel)))
            if type(WC.pushThrottled) == "function" then WC.pushThrottled() else WC.push() end
        end)
    end

    -- ---------------------------------------------------------------- open / close / the commands
    local function gameEditMode()
        local em = rawget(_G, "EditModeManagerFrame")
        if type(em) ~= "table" or type(em.IsShown) ~= "function" then return false end
        local ok, v = pcall(em.IsShown, em)
        return ok and v == true
    end
    LAY.gameEditMode = gameEditMode
    function LAY.openIt(grid)
        if LAY.open then LAY.grid = grid; LAY.lookSync(); return true end
        if gameEditMode() then LAY.why = "editmode"; return false end
        if combatNow() then LAY.why = "combat"; return false end
        LAY.gather()
        LAY.why = nil
        LAY.open, LAY.grid, LAY.sel = true, grid, nil
        LAY.draft, LAY.shown = {}, {}
        LAY.openedAt = GetTime()                                         -- (hub64: the parts' words' grace counts from here)
        L.reach = false
        viewStep(0, true)
        publish()
        L.editing = true
        L.catchOn(LAY.onSpot)
        LAY.applyAll()
        LAY.lookSync()
        stickSync()
        return true
    end
    function LAY.closeIt(why)
        if not LAY.open then return false end
        LAY.open, LAY.sel = false, nil
        LAY.draft, LAY.shown = {}, {}
        LAY.gameReset = false
        L.editing, L.view, L.reach = false, nil, false
        L.catchOff()
        LAY.applyAll()                                                   -- every piece back on its saved place
        LAY.lookSync()
        stickSync()
        LAY.why = why
        LAY.closedAt = GetTime()                                         -- (hub62: the meters' grace counts from here)
        return true
    end
    function LAY.gameSetSaved()
        local t = L.store()
        if type(t) == "table" then for k in pairs(t) do if type(k) == "string" and k:sub(1, 2) == "g." then return true end end end
        return false
    end
    -- hub59: any of the game's frames with an entry (the draft's, else saved: one not shown now counts too)
    function LAY.gameSet()
        if LAY.gameReset then return false end
        for _, id in ipairs(LAY.order) do
            local p = LAY.pieces[id]
            if p and p.game and LAY.entry(id) ~= nil then return true end
        end
        local t = L.store()
        if type(t) == "table" then
            for k in pairs(t) do
                if type(k) == "string" and k:sub(1, 2) == "g." and LAY.draft[k] == nil and not LAY.pieces[k] then return true end
            end
        end
        return false
    end
    -- hub59 RESET GAME UI (29): every game frame's entry dropped in the draft (Save writes it: every "g." entry goes, shown or not)
    function LAY.resetGame()
        for _, id in ipairs(LAY.order) do
            local p = LAY.pieces[id]
            if p and p.game then LAY.draft[id] = false end
        end
        LAY.gameReset = true
        if LAY.frame then LAY.frame:Show() end
    end
    function LAY.save()
        local me = L.who()
        if not me then return false end
        if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
        if type(WowCompanionDB.lay) ~= "table" then WowCompanionDB.lay = {} end
        local t = type(WowCompanionDB.lay[me]) == "table" and WowCompanionDB.lay[me] or {}
        if LAY.gameReset then
            for k in pairs(t) do if type(k) == "string" and k:sub(1, 2) == "g." then t[k] = nil end end
            LAY.gameReset = false
        end
        for _, id in ipairs(LAY.order) do
            if LAY.draft[id] ~= nil then t[id] = LAY.entry(id) end
        end
        WowCompanionDB.lay[me] = next(t) ~= nil and t or nil
        LAY.draft = {}
        LAY.saves = LAY.saves + 1
        return true
    end
    -- Copy from character: [name]'s layout into the draft (every piece: theirs, or the default where they have none)
    function LAY.copyFrom(name)
        local src = L.store(name)
        if type(src) ~= "table" then return false end
        for _, id in ipairs(LAY.order) do LAY.draft[id] = norm(id, src[id]) or false end
        return true
    end
    function LAY.size(dir)
        local id = LAY.sel
        local p = id and LAY.pieces[id]
        if not p then return false end
        local e = ownEntry(id)
        local ss = num(p.ss) or 10
        e.s = math.max(num(p.sn) or 100, math.min(num(p.sx) or 100, e.s + dir * ss))
        local bx, by = p.base()
        local ax, ay = LAY.keepOn(id, bx + e.dx, by + e.dy, e)       -- (a bigger piece still on the screen)
        e.dx, e.dy = ax - round(bx), ay - round(by)
        LAY.set(id, e)
        return true
    end
    -- a spot from the catcher: the selected piece's anchor goes there (kept on the screen, whole pixels)
    function LAY.onSpot(x, y)
        if not LAY.open or LAY.combat then return end
        local id = LAY.sel
        local p = id and LAY.pieces[id]
        if not p then return end
        local e = ownEntry(id)
        local ax, ay = LAY.keepOn(id, round(x), round(y), e)
        local bx, by = p.base()
        LAY.set(id, { dx = ax - round(bx), dy = ay - round(by), s = e.s })
        LAY.taps = LAY.taps + 1
        LAY.part(id)
    end
    -- one cell of the row (the press)
    function LAY.onCell(col)
        col = tonumber(col)
        -- hub64: a part's word (columns 24-32) sent on a "closed" document that was already stale: inside HS_GRACE_S of the open it is
        -- dropped and NOT counted, so the app's editor sends its own Copy from / Reset / Reach / Smaller again (RETRY_MS) after it
        if col and LAY.open and LAY.openedAt and GetTime() - LAY.openedAt < LAY.HS_GRACE_S and col >= 24 and col <= 32 then
            LAY.hsDrop = LAY.hsDrop + 1
            return
        end
        LAY.cells = LAY.cells + 1
        if not col then return end
        local full = true
        if col == LAY.C_OPEN_GRID or col == LAY.C_OPEN then LAY.openIt(col == LAY.C_OPEN_GRID)
        elseif col == LAY.C_CLOSE then LAY.closeIt("closed")
        elseif not LAY.open then                                         -- (nothing else works while closed: the document says so)
            -- hub61: closed, columns 0-4 and 8-23 are the meters' choices (WC.meters.cell; the Settings room holds the row then)
            -- hub62: never inside MT_GRACE_S of a close (a select sent on the app's last "open" document): dropped, the app taps again
            if LAY.closedAt and GetTime() - LAY.closedAt < LAY.MT_GRACE_S then LAY.mtDrop = LAY.mtDrop + 1
            else
                local okM, took = false, false
                if type(WC.meters) == "table" and type(WC.meters.cell) == "function" then okM, took = pcall(WC.meters.cell, col) end
                -- hub63: what the meters do not take may be a part's word (columns 24-32)
                if not (okM and took) and type(WC.hub) == "table" and type(WC.hub.hs) == "table" and type(WC.hub.hs.cell) == "function" then
                    pcall(WC.hub.hs.cell, col)
                end
            end
        elseif col < LAY.C_CHAR then
            LAY.slots()
            local id = LAY.bySlot and LAY.bySlot[col]
            if id and LAY.listed(id) then LAY.sel = id end                -- (hub58: an unlisted piece is never selected)
        elseif col < LAY.C_CHAR + LAY.CHARS then
            local name = LAY.chars[col - LAY.C_CHAR + 1]
            if name then LAY.copyFrom(name); LAY.gameReset = false end
        elseif col == LAY.C_RESET_GAME then LAY.resetGame()
        elseif col == LAY.C_REACH_OFF or col == LAY.C_REACH_ON then L.reach = (col == LAY.C_REACH_ON)
        elseif col == LAY.C_SMALLER or col == LAY.C_BIGGER then LAY.size(col == LAY.C_BIGGER and 1 or -1)
        elseif col == LAY.C_RESET then if LAY.sel then LAY.set(LAY.sel, false) end
        elseif col == LAY.C_REVERT then LAY.draft = {}; LAY.gameReset = false; LAY.frame:Show()
        elseif col == LAY.C_SAVE then LAY.save() end
        if LAY.open then LAY.lookSync() end
        if full then LAY.emit(true) end
    end

    -- ---------------------------------------------------------------- the row, the lease, the fight, the guards
    -- the row: the guest of the Calendar room's "cal" (no row of the pad's own); without the Calendar add-on at all, a row of its own
    function LAY.ensureRow()
        if LAY.rowOk then return true end
        local pad = WC.pad
        if type(pad) ~= "table" or type(pad.secureRow) ~= "function" or combatNow() then return false end
        local host = type(pad.rows) == "table" and pad.rows[LAY.HOST] or nil
        if not host then
            local okA, loaded = pcall(function() return C_AddOns.IsAddOnLoaded("WowCompanionCalendar") end)
            if not (okA and loaded == false) then return false end       -- the host is coming (or unknown): wait for it
        end
        local ok, row = pcall(pad.secureRow, LAY.ROW, LAY.COLS, function() end, function(col) LAY.onCell(col) end,
                              { onPress = true, share = LAY.HOST })
        LAY.rowOk = ok and row ~= nil
        -- (review: never `rowOk and why or "norow"` - with no why yet that reads "norow" on a row that IS made)
        if not LAY.rowOk then LAY.why = "norow" elseif LAY.why == "norow" then LAY.why = nil end
        return LAY.rowOk
    end
    local function holder()
        local c = WC.capture
        if type(c) ~= "table" or type(c.state) ~= "function" then return nil end
        local ok, st = pcall(c.state)
        return ok and type(st) == "table" and st.holder or nil
    end
    local awaySince = nil
    -- every TICK_S: the lease while the Settings room holds, the game's Edit Mode, the Settings room gone away
    function LAY.tick()
        local pad = WC.pad
        local h = holder()
        local held = h == "pad:settings"
        local before = LAY.held
        LAY.held = held
        if held and LAY.rowOk and not combatNow() and type(pad) == "table" and type(pad.holds) == "function" and not pad.holds(LAY.ROW) then
            pcall(pad.lease, LAY.ROW)
        end
        if LAY.open and gameEditMode() then LAY.closeIt("editmode"); LAY.emit(true); return end
        -- the Settings room no longer holds (out of a fight): the editor goes (the app's own close may never come); a wheel opened OVER
        -- the room (the pause wheel: the capture's overlay guest "radial") only suspends it
        if LAY.open and not held and h ~= "pad:radial" and not combatNow() then
            awaySince = awaySince or GetTime()
            if GetTime() - awaySince >= LAY.AWAY_S then awaySince = nil; LAY.closeIt("away"); LAY.emit(true); return end
        else
            awaySince = nil
        end
        if LAY.open and not LAY.combat then pcall(lookDraw) end          -- (a piece shown or hidden since: its box's look)
        -- hub58: the listed set changed (a piece turned on or off, Polestar's arrow shown, Polestar loaded): a new document at once, and
        -- a selected piece no longer listed is let go
        -- hub59: a game frame that came (a load-on-demand add-on) joins; the columns follow what is shown; a queue's change is news
        if type(WC.gameLay) == "table" and (pcall(WC.gameLay.find) and #WC.gameLay.ids ~= (LAY.gn or 0)) then LAY.gather() end
        LAY.slots()
        local qn = type(WC.gameLay) == "table" and WC.gameLay.queuedNow() or 0
        if qn ~= (LAY.qn or 0) then LAY.qn = qn; LAY.emit(true) end
        local key = LAY.listedKey()
        if key ~= LAY.lkey then
            local first = LAY.lkey == nil
            LAY.lkey = key
            if LAY.sel and not LAY.listed(LAY.sel) then LAY.sel = nil end
            if not first then LAY.emit(true); return end
        end
        if before ~= held then LAY.emit(false) end
    end
    function LAY.setup()
        if LAY.ready then LAY.ensureRow(); return end
        LAY.gather()
        if not LAY.ensureRow() then return end
        LAY.ready = true
        if WC.pad and type(WC.pad.onLayout) == "function" then WC.pad.onLayout(function() LAY.emit(false) end) end
        if C_Timer and type(C_Timer.NewTicker) == "function" then C_Timer.NewTicker(LAY.TICK_S, function() pcall(LAY.tick) end) end
        LAY.emit(true)
    end
    function LAY.fight(on)
        LAY.combat = on
        if not LAY.open then return end
        if on then L.catchOff() else L.catchOn(LAY.onSpot) end
        LAY.lookSync()
        stickSync()
        LAY.emit(true)
    end

    -- the frame: the ease (while the view is behind the draft), the look, the fight
    local f = CreateFrame("Frame")
    LAY.frame = f
    f:Hide()
    f:SetScript("OnUpdate", function(self, dt)
        if not LAY.open then self:Hide(); return end
        local moved = viewStep(dt)
        if moved then publish(); LAY.applyAll() end
        if not LAY.combat then lookDraw() end
        if not moved then self:Hide() end
    end)
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED" }) do pcall(function() ev:RegisterEvent(e) end) end
    ev:SetScript("OnEvent", function(_, e)
        if e == "PLAYER_REGEN_DISABLED" then pcall(LAY.fight, true) else pcall(LAY.fight, false); pcall(LAY.setup) end
    end)
end

-- ==================================================================== hub81 THE BREATH BAR (the game's mirror timers)
-- The user on test 1545: "The breath bar when underwater is showing on the top screen. It should show below the cast and swing bar and
-- flash the bottom screen red when below 25%". The game's mirror timers (MirrorTimerContainer / MirrorTimer1-3: BREATH, EXHAUSTION -
-- fatigue - and FEIGNDEATH) are READ here and sent as one small document; the app draws the bar under its cast and swing bars (the
-- bottom screen; single screen mode: under our top cast bar, whose box rides along as `cb`) and flashes the screen's edges red under 25 %.
--   READ: MIRROR_TIMER_START (name, value, max, scale, paused, label), MIRROR_TIMER_PAUSE (name, paused), MIRROR_TIMER_STOP (name); a
--   login / reload rescans GetMirrorTimerInfo(1..3); the value sent is GetMirrorTimerProgress(name) when that read is plain (ms), else
--   the last event's value moved on by its scale. Plain values only (WC.isPlain); a secret one drops that timer.
--   SENT: { type = "mirror", v = HV, k = { { t = name, v = ms now, m = max ms, s = scale, p = 1 paused, l = the game's label } },
--   hid = 1 while the game's frames are hidden, cb = { x, y, w, h, W, H } (single screen mode: our top cast bar's box, 1080-line px) } -
--   on every event, and every RESYNC_S while one runs (the app moves the value on by the scale between documents).
--   HIDDEN: the game's own frames ALPHA 0 and the mouse off, OUT OF COMBAT ONLY (a fight waits for PLAYER_REGEN_ENABLED), never a
--   protected or forbidden frame, never Hide / Show / SetParent; an OnShow hook puts the 0 back (out of combat). Only while the app
--   drives (hub67's rule): after the app's ONE restore tap this load, or while single screen mode is on (PadMap m199) - a login without
--   the app keeps the game's bar. Back as they were (their own alpha, their mouse) on /wcui reset (until the next restore tap) and when
--   neither holds. No CVar, binding or macro is written here.
do
    local MT = { t = {}, hid = {}, hooked = {}, drive = false, reset = false, on = false, q = false, sentAt = -1e9, cbKey = nil,
                 RESYNC_S = 5, TICK_S = 1,
                 NAMES = { "MirrorTimerContainer", "MirrorTimer1", "MirrorTimer2", "MirrorTimer3" },
                 ORDER = { BREATH = 1, EXHAUSTION = 2, FEIGNDEATH = 3 } }
    hub.mt = MT
    local isPlain = WC.isPlain or function() return true end
    local function num(v) return type(v) == "number" and isPlain(v) and v == v and v > -1e12 and v < 1e12 end
    local function str(v) return type(v) == "string" and isPlain(v) and v ~= "" end
    local function now() return WC.SN and WC.SN(GetTime) or 0 end
    -- the single screen mode flag (PadMap m199; nil = not loaded)
    local function single()
        local pm = rawget(WC, "padMap")
        if type(pm) ~= "table" or type(pm.single) ~= "function" then return false end
        local ok, v = pcall(pm.single)
        return ok and v == true
    end
    function MT.driving()
        if MT.reset then return false end
        return MT.drive == true or single()
    end
    -- a timer's value now (ms): the game's progress read when plain, else the last value moved on by its scale.
    -- hub88 THE FIRST READ (the user, 2026-12-01: "When going under water it flashes at 0 seconds for a bit before starting its normal
    -- timer"): on MIRROR_TIMER_START's own frame GetMirrorTimerProgress still reads 0 while the timer is full (the game's own bar reads it
    -- from its next OnUpdate on); that 0 was sent and stood until the 5 s resync. A read of 0 counts only when the timer's own clock has
    -- run out too (drowning); otherwise the clock's value
    function MT.clock(r, t)
        if r.p then return r.v end
        return math.max(0, math.min(r.m, r.v + r.s * ((t or now()) - r.at) * 1000))
    end
    function MT.read(name, fallback)
        local okP, p = pcall(function() if type(GetMirrorTimerProgress) == "function" then return GetMirrorTimerProgress(name) end end)
        if okP and num(p) and (p > 0 or not (num(fallback) and fallback > 0)) then return p end
        return nil
    end
    function MT.value(r, t)
        local c = MT.clock(r, t)
        local p = MT.read(r.n, c)
        if p then return math.max(0, math.min(r.m, p)) end
        return c
    end
    function MT.start(name, value, maxv, scale, paused, label)
        if not (str(name) and num(value) and num(maxv) and maxv > 0) then return false end
        local p = (num(paused) and paused > 0) or paused == true
        MT.t[name] = { n = name, v = math.max(0, math.min(maxv, value)), m = maxv, s = num(scale) and scale or -1, p = p,
                       l = str(label) and label or nil, at = now() }
        return true
    end
    function MT.pause(name, paused)
        local r = str(name) and MT.t[name]
        if not r then return false end
        local t = now()
        r.v, r.at = MT.value(r, t), t
        r.p = (num(paused) and paused > 0) or paused == true
        return true
    end
    function MT.stop(name)
        if not str(name) then return false end
        MT.t[name] = nil
        return true
    end
    -- a login / reload: what runs now, from the game's own list (the events of a timer already running are gone)
    function MT.rescan()
        if type(GetMirrorTimerInfo) ~= "function" then return end
        local n = (num(rawget(_G, "MIRRORTIMER_NUMTIMERS")) and MIRRORTIMER_NUMTIMERS) or 3
        local seen = {}
        for i = 1, math.min(n, 8) do
            local ok, name, value, maxv, scale, paused, label = pcall(GetMirrorTimerInfo, i)
            if ok and str(name) and name ~= "UNKNOWN" then
                local p = MT.read(name, value)                                 -- hub88: a read of 0 with time left is not taken
                if MT.start(name, p or value, maxv, scale, paused, label) then seen[name] = true end
            end
        end
        for k in pairs(MT.t) do if not seen[k] then MT.t[k] = nil end end
    end
    -- our top cast bar's box (single screen mode only): where it stands, else its own spot (ActionBar nbar18 / nbar25)
    function MT.cbBox()
        if not single() then return nil end
        local NB = rawget(WC, "nbar")
        if type(NB) ~= "table" then return nil end
        local W, H, kk = 1920, 1080, 1
        if type(NB.topScreen) == "function" then
            local ok, w, h, k = pcall(NB.topScreen)
            if ok and num(w) and num(h) and num(k) then W, H, kk = w, h, k end
        end
        local at = type(NB.top) == "table" and NB.top.cbAt or nil
        if type(at) ~= "table" and type(NB.cbGeo) == "function" then
            local ok, g = pcall(NB.cbGeo, nil, W, H, kk, false)
            at = ok and g or nil
        end
        if type(at) ~= "table" or not (num(at.x) and num(at.y) and num(at.w) and num(at.h)) then return nil end
        return { x = math.floor(at.x + 0.5), y = math.floor(at.y + 0.5), w = math.floor(at.w + 0.5), h = math.floor(at.h + 0.5),
                 W = math.floor(W + 0.5), H = math.floor(H + 0.5) }
    end
    function MT.doc()
        local t = now()
        local names = {}
        for k in pairs(MT.t) do names[#names + 1] = k end
        table.sort(names, function(a, b)
            local x, y = MT.ORDER[a] or 9, MT.ORDER[b] or 9
            if x ~= y then return x < y end
            return a < b
        end)
        local k = {}
        for _, n in ipairs(names) do
            local r = MT.t[n]
            local v = math.floor(MT.value(r, t) + 0.5)
            r.z = v <= 0                                                    -- hub88: sent at 0 - sent again once it reads past 0
            k[#k + 1] = { t = n, v = v, m = math.floor(r.m + 0.5), s = r.s, p = r.p and 1 or nil, l = r.l }
        end
        return { type = "mirror", v = HV, k = k, hid = MT.on and 1 or nil, cb = MT.cbBox() }
    end
    function MT.emit()
        local d = MT.doc()
        MT.sentAt = now()
        local cb = d.cb
        MT.cbKey = cb and (cb.x .. " " .. cb.y .. " " .. cb.w .. " " .. cb.h) or nil
        WC.send(WC.encode(d))
        if type(WC.push) == "function" then pcall(WC.push) end
        return d
    end
    -- the game's frames: hidden (alpha 0, the mouse off) while the app drives, back as they were otherwise; out of combat only
    local function frameOk(f)
        if type(f) ~= "table" or type(f.SetAlpha) ~= "function" then return false end
        local okF, forb = pcall(function() return f:IsForbidden() end)
        if okF and forb == true then return false end
        local okP, prot = pcall(function() return f:IsProtected() end)
        if okP and prot == true then return false end
        return true
    end
    local rf = CreateFrame("Frame")
    function MT.apply()
        local want = MT.driving()
        if inCombat() then
            MT.q = true
            pcall(rf.RegisterEvent, rf, "PLAYER_REGEN_ENABLED")
            return false
        end
        MT.q = false
        for _, n in ipairs(MT.NAMES) do
            local f = rawget(_G, n)
            if frameOk(f) then
                if want then
                    if not MT.hid[n] then
                        local okA, a = pcall(f.GetAlpha, f)
                        local okM, m = pcall(function() return f:IsMouseEnabled() end)
                        MT.hid[n] = { a = (okA and num(a)) and a or 1, m = okM and m == true }
                    end
                    pcall(f.SetAlpha, f, 0)
                    pcall(function() f:EnableMouse(false) end)
                    if not MT.hooked[n] and type(f.HookScript) == "function" then
                        MT.hooked[n] = true
                        pcall(f.HookScript, f, "OnShow", function(self)
                            if MT.hid[n] and not inCombat() then pcall(self.SetAlpha, self, 0) end
                        end)
                    end
                elseif MT.hid[n] then
                    local h = MT.hid[n]
                    MT.hid[n] = nil
                    pcall(f.SetAlpha, f, h.a)
                    if h.m then pcall(function() f:EnableMouse(true) end) end
                end
            end
        end
        local was = MT.on
        MT.on = want
        return was ~= want
    end
    rf:SetScript("OnEvent", function(_, ev)
        if ev ~= "PLAYER_REGEN_ENABLED" then return end
        pcall(rf.UnregisterEvent, rf, ev)
        if MT.q and MT.apply() then pcall(MT.emit) end
    end)
    -- hub67's two taps: the app's restore drives; /wcui reset gives the game its frames back (until the next restore)
    local baseRestore, baseReset = hub.memRestore, hub.memReset
    function hub.memRestore(...)
        MT.drive, MT.reset = true, false
        if baseRestore then pcall(baseRestore, ...) end
        if MT.apply() then pcall(MT.emit) end
    end
    function hub.memReset(...)
        MT.drive, MT.reset = false, true
        if baseReset then pcall(baseReset, ...) end
        MT.apply()
        pcall(MT.emit)
    end
    -- the events (the timers' own, a login / reload's rescan)
    local ef = CreateFrame("Frame")
    MT.frame = ef
    for _, e in ipairs({ "MIRROR_TIMER_START", "MIRROR_TIMER_PAUSE", "MIRROR_TIMER_STOP", "PLAYER_ENTERING_WORLD" }) do
        pcall(ef.RegisterEvent, ef, e)
    end
    ef:SetScript("OnEvent", function(_, ev, ...)
        local took = false
        if ev == "MIRROR_TIMER_START" then took = MT.start(...)
        elseif ev == "MIRROR_TIMER_PAUSE" then took = MT.pause(...)
        elseif ev == "MIRROR_TIMER_STOP" then took = MT.stop(...)
        elseif ev == "PLAYER_ENTERING_WORLD" then pcall(MT.rescan); pcall(MT.apply); took = next(MT.t) ~= nil end
        if took then pcall(MT.emit) end
    end)
    -- once a second: the app's drive (single screen mode moves it), the resync while a timer runs, our top cast bar moved
    function MT.tick()
        local changed = false
        if MT.on ~= MT.driving() and not inCombat() then changed = MT.apply() end
        local t = now()
        local running = next(MT.t) ~= nil
        local cb = running and MT.cbBox() or nil
        local key = cb and (cb.x .. " " .. cb.y .. " " .. cb.w .. " " .. cb.h) or nil
        -- hub88: a timer last sent at 0 that reads past 0 now goes out at once (not at the 5 s resync)
        local woke = false
        for _, r in pairs(MT.t) do if r.z and MT.value(r, t) > 0 then woke = true end end
        if changed or woke or (running and (t - MT.sentAt >= MT.RESYNC_S or key ~= MT.cbKey)) then MT.emit(); return true end
        return false
    end
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(MT.TICK_S, function() pcall(MT.tick) end)
    end
end

-- ==================================================================== hub90 SMART GRAPHICS' MENU (Forever Smart Graphics, from the app)
-- The user, 2026-12-02: "the Smart graphics REALLY has potential. we need to build menus for this into our addon". hub91 THE OPEN WORLD /
-- CITY PRESETS (feat/fsg-presets; the user, the same day: "the smart mode settings are too complicated for me ... I want smart graphics to
-- just have 2 options. Open world / City. under those options I want some presets ... that give it that Performance Vs Quality Scale";
-- the picks: 5 steps, numbers MEASURED on the Thor and the Retroid Pocket Duo, the old target / floor / Find my best settings / city
-- profile commands gone - /fsg in the game still reaches everything). Forever Smart Graphics (a third-party add-on; its global
-- ForeverSmartGraphics is its namespace) makes EVERY graphics write through its own functions (the owner's ruling, "It takes over");
-- this block only READS and CALLS them:
--   READ (every TICK_S, plain values only): the add-on there (its Smart API), smart mode on, its target and render floor (ns.db.smart),
--   Find my best settings running / ready (ns.Calibrate.State), its place kind (ns.Location.Current().key), the game's frame rate
--   (GetFramerate) and RenderScale (a GetCVar read).
--   SENT: { type = "fsg", v = HV, i = 1 installed | 0, on = 0 | 1, t = target fps, f = render floor %, fps, rs = render scale %,
--   cal = 0 | 1 running | 2 ready to finish, pk = the place kind, ot / of and ct / cf = the Open world / City presets held here (target,
--   floor %), prs = the place's own render scale % (hub95), a = { op, ok, why, n = its count } the last command's answer } - at once on a
--   change, on an fps move of FPS_STEP or more at most every FPS_GAP_S (never in a fight), and with the 15 s heartbeat.
--   CALLED (WC.fsg.cmd, from Book b95's fourth-page codes 29-32): "mode" 0 / 1 -> Smart.SetEnabled (refused while Find my best settings
--   runs: why "busy"); "ow" / "city" target * 256 + floor % -> held here (in memory: the app sends them again after a
--   reload), and THE PLACE'S PAIR APPLIED ([FS.place]): when Smart Graphics' place kind changes (city = the City pair; open world,
--   dungeons, raids, battlegrounds and arenas = the Open world pair) or the pair for the place kind now changes, Smart.SetTarget and
--   Smart.SetFloor once - never on every tick (only a change), never in a fight (the first tick after it);
--   hub95: "mode" 0 also puts the render scale back ([FS.restoreScale]: only RenderScale, to the place's own value, through Smart
--   Graphics' own Apply.Write, once per press, out of a fight); "measure" is gone (Measure this spot removed: "unknown").
--   hub94 (feat/city-cpu): the document adds ps / pn / pd (the profile here: [FS.profileHere]); "mode" 2 = "Use the default here"
--   ([FS.defaultHere]: Profiles.SetOverride / Profiles.Assign, Smart Graphics' own; the press only, never in a fight).
--   A MEASUREMENT AN OLDER HUB LEFT (hub91-hub94's Measure this spot, gone in hub95): its record (WowCompanionDB.fsgMeasure) and its
--   named profile are put back at the first tick out of a fight ([FS.cleanup]: the hold given back, our profile deleted, smart mode on
--   again if it was).
-- Every call is pcall'd and every function checked first (version-tolerant); the add-on missing or switched off: nothing called, a.ok
-- false, why "missing". No CVar, binding or macro is written by this block's own code, nothing protected is touched; GetCVar reads only.
-- The one graphics write it ASKS for is [FS.restoreScale]'s: RenderScale back to the place's own value after the app's Off, through
-- Smart Graphics' own Apply.Write (the owner's rule: Forever Smart Graphics' own render scale job only).
do
    local FS = { TICK_S = 2, FPS_STEP = 5, FPS_GAP_S = 10, sent = nil, sentFps = nil, fpsAt = -1e9, ack = nil,
                 T_MIN = 20, T_MAX = 240, F_MIN = 33, F_MAX = 100, want = {}, applied = nil,
                 NAME = "DS Forever measure", RESTORE_S = 30, HALF = 0.025, restoreAt = nil }
    hub.fsg = FS
    WC.fsg = FS
    local isPlain = WC.isPlain or function() return true end
    local function num(v) return type(v) == "number" and isPlain(v) and v == v and v > -1e9 and v < 1e9 end
    local function str(v) return type(v) == "string" and isPlain(v) and v ~= "" end
    local function now() local ok, t = pcall(GetTime); return ok and num(t) and t or 0 end
    local function call(fn, ...) if type(fn) ~= "function" then return false end; return pcall(fn, ...) end
    local function round(x) return math.floor(x + 0.5) end
    -- its namespace with the smart API, or nil (not installed, or switched off in the game's AddOns list: never loaded)
    function FS.ns()
        local ns = rawget(_G, "ForeverSmartGraphics")
        if type(ns) ~= "table" or type(ns.Smart) ~= "table" then return nil end
        return ns
    end
    local function smartDb(ns)
        local db = type(ns) == "table" and ns.db
        return type(db) == "table" and type(db.smart) == "table" and db.smart or nil
    end
    -- a CVar READ (never a write)
    local function cvar(name)
        local ok, v = false, nil
        if type(C_CVar) == "table" and type(C_CVar.GetCVar) == "function" then ok, v = pcall(C_CVar.GetCVar, name) end
        if not ok and type(GetCVar) == "function" then ok, v = pcall(GetCVar, name) end
        if not ok or v == nil or not isPlain(v) then return nil end
        return v
    end
    local function calState(ns)
        local C = ns and ns.Calibrate
        if type(C) ~= "table" then return 0 end
        local ok, st = call(C.State)
        if not ok or type(st) ~= "table" or not st.running then return 0 end
        return (st.ready and not st.measure) and 2 or 1
    end
    -- Smart Graphics' place kind now (its Location.Current: city / outdoor / dungeon / raid / battleground / arena) and the place
    local function placeNow(ns)
        local L = ns and ns.Location
        if type(L) ~= "table" then return nil end
        local ok, loc = call(L.Current)
        if not ok or type(loc) ~= "table" or not str(loc.key) then return nil end
        return loc.key, loc
    end
    -- the preset row for a place kind: a city is the City row; open world, dungeons, raids, battlegrounds and arenas the Open world row
    function FS.rowOf(kind) return kind == "city" and "city" or "ow" end
    -- hub94 SMART GRAPHICS' PROFILE HERE (feat/city-cpu; the owner's pick 2026-12-02, "Yes, add it"): Forever Smart Graphics v1.1.0's
    -- Location.ProfileFor(loc) says which profile applies here and where it comes from - "held" (a macro's hold), "place" (an override
    -- for this map or the zone above it: db.overrides[overrideKey or parentKey]), "type" (the place kind's: db.locations[key]) or
    -- "default". Read with pcall, every value checked; [d] gets ps / pn / pd (nothing when unreadable)
    function FS.profileHere(ns, d)
        local Pr, L = ns and ns.Profiles, ns and ns.Location
        if type(Pr) ~= "table" or type(L) ~= "table" or type(L.ProfileFor) ~= "function" or type(Pr.Get) ~= "function" then return end
        local okP, id, from = pcall(L.ProfileFor)
        if not okP or not str(id) or not str(from) then return end
        if from ~= "held" and from ~= "place" and from ~= "type" and from ~= "default" then return end
        d.ps, d.pd = from, (id == "default") and 1 or 0
        local okG, prof = pcall(Pr.Get, id)
        if okG and type(prof) == "table" and str(prof.name) then d.pn = prof.name:sub(1, 40) end
    end

    -- hub95: the place's own RenderScale (0.33-2.0) as Smart Graphics says it with smart mode off - its Apply.Target (the place's profile
    -- values; Smart's own adjustments only while smart mode is on), READ with pcall; nil = unreadable
    function FS.placeScale(ns)
        local A = ns and ns.Apply
        if type(A) ~= "table" or type(A.Target) ~= "function" then return nil end
        local ok, t = pcall(A.Target)
        local v = ok and type(t) == "table" and tonumber(t.RenderScale) or nil
        if not (v and num(v) and v >= 0.2 and v <= 2.5) then return nil end
        return v
    end

    -- hub95 THE RENDER SCALE BACK AFTER THE APP'S OFF (the user, 2026-12-03: "when I turn off the render scale doesnt return to normal").
    -- Smart.SetEnabled(false) restores every knob to the place's profile itself (Smart.lua restoreKnobs) - but only knobs it may still
    -- write (a render scale write it once failed is skipped for the session) and a fight holds it. So, once per Off press: smart mode off,
    -- out of a fight, the render scale read still more than HALF (half Smart Graphics' 0.05 step) off the place's own value -> ONE write
    -- back to that value through Smart Graphics' own Apply.Write (its render scale job; nothing else). In a fight: the first tick after it,
    -- within RESTORE_S of the press. true = written now
    function FS.restoreScale(ns)
        local at = FS.restoreAt
        if not at then return false end
        if now() - at > FS.RESTORE_S then FS.restoreAt = nil; return false end
        ns = ns or FS.ns()
        if not ns or inCombat() then return false end
        FS.restoreAt = nil
        local okE, on = call(ns.Smart.Enabled)
        if okE and on then return false end
        local want = FS.placeScale(ns)
        local live = tonumber(cvar("RenderScale"))
        if not (want and live and num(live)) or math.abs(live - want) <= FS.HALF then return false end
        local A = ns.Apply
        if type(A) ~= "table" or type(A.Write) ~= "function" then return false end
        local ok, written = pcall(A.Write, "RenderScale", want, "smart mode off (DS Forever)")
        return ok and written == true
    end

    -- the document now
    function FS.read()
        local ns = FS.ns()
        local d = { type = "fsg", v = HV, i = ns and 1 or 0 }
        local okF, fps = pcall(GetFramerate)
        if okF and num(fps) and fps >= 0 then d.fps = round(fps) end
        local rs = tonumber(cvar("RenderScale"))
        if rs and num(rs) and rs > 0 then d.rs = round(rs * 100) end
        if ns then
            local sm = smartDb(ns)
            local okE, on = call(ns.Smart.Enabled)
            if okE then d.on = on and 1 or 0 else d.on = (sm and sm.enabled) and 1 or 0 end
            local t, f = sm and tonumber(sm.target), sm and tonumber(sm.scaleFloor)
            d.t = round((t and num(t)) and t or 60)
            d.f = round(((f and num(f)) and f or 0.75) * 100)
            d.cal = calState(ns)
            d.pk = placeNow(ns)
            FS.profileHere(ns, d)
            local prs = FS.placeScale(ns)
            if prs then d.prs = round(prs * 100) end
        end
        local ow, city = FS.want.ow, FS.want.city
        if ow then d.ot, d.of = ow.t, ow.f end
        if city then d.ct, d.cf = city.t, city.f end
        d.a = FS.ack
        return d
    end

    local function key(d)
        return table.concat({ d.i, d.on or "-", d.t or "-", d.f or "-", d.cal or "-", d.rs or "-", d.pk or "-", d.ot or "-", d.of or "-",
                              d.ct or "-", d.cf or "-", d.prs or "-", d.ps or "-", d.pd or "-" }, " ")
    end

    -- [force] true: sent whatever it says (the heartbeat); "now": sent and flushed at once (a command's answer); else only a change
    function FS.emit(force)
        local d = FS.read()
        local k = key(d)
        local t = now()
        local moved = d.fps ~= nil and (FS.sentFps == nil or math.abs(d.fps - FS.sentFps) >= FS.FPS_STEP)
            and t - FS.fpsAt >= FS.FPS_GAP_S and not inCombat()
        if not force and k == FS.sent and not moved then return false end
        FS.sent, FS.sentFps, FS.fpsAt = k, d.fps, t
        WC.send(WC.encode(d))
        if force == "now" and type(WC.push) == "function" then WC.push()
        elseif type(WC.pushThrottled) == "function" then WC.pushThrottled() end
        return true
    end

    local function answer(op, ok, why)
        FS.ackN = (FS.ackN or 0) + 1
        FS.ack = { op = tostring(op), ok = ok and true or false, why = (not ok) and (str(why) and why:sub(1, 40) or "refused") or nil, n = FS.ackN }
        pcall(FS.emit, "now")
        return ok and true or false
    end

    -- "Use the default here" (the app's press only; code 29 value 2): THIS place back to Default through Smart Graphics' own functions -
    -- a place override: Profiles.SetOverride(that key, its name, "default") (the key the profile came from: the map's, else the zone's
    -- above it); the place kind's: Profiles.Assign(key, nil) (nil = Default). Never in a fight; a held profile
    -- is the macros' (refused: "held"); nothing to do: "default". No profile is ever deleted; no CVar is written here (Smart Graphics'
    -- FSG_PROFILES_CHANGED makes ITS Apply write the graphics)
    function FS.defaultHere(ns)
        local op = "default"
        if inCombat() then return answer(op, false, "combat") end
        local Pr, L = ns.Profiles, ns.Location
        if type(Pr) ~= "table" or type(L) ~= "table" or type(L.ProfileFor) ~= "function" or type(L.Current) ~= "function" then
            return answer(op, false, "old")
        end
        local okL, loc = pcall(L.Current)
        if not okL or type(loc) ~= "table" then return answer(op, false, "place") end
        local okP, id, from = pcall(L.ProfileFor, loc)
        if not okP then return answer(op, false, "error") end
        if from == "held" then return answer(op, false, "held") end
        if id == "default" or (from ~= "place" and from ~= "type") then return answer(op, false, "default") end
        if from == "type" then
            if type(Pr.Assign) ~= "function" or not str(loc.key) then return answer(op, false, "old") end
            local ok, r = pcall(Pr.Assign, loc.key, nil)
            return answer(op, ok and r == true, (ok and r == true) and nil or "error")
        end
        if type(Pr.SetOverride) ~= "function" then return answer(op, false, "old") end
        local db = type(ns.db) == "table" and ns.db or nil
        local ov = db and type(db.overrides) == "table" and db.overrides or nil
        if not ov then return answer(op, false, "error") end
        local key
        for _, k in ipairs({ loc.overrideKey, loc.parentKey }) do
            local e = str(k) and ov[k]
            if not key and type(e) == "table" and e.profile == id then key = k end
        end
        if not key then return answer(op, false, "error") end
        local name = str(ov[key].name) and ov[key].name or key
        local ok, r = pcall(Pr.SetOverride, key, name, "default")
        return answer(op, ok and r == true, (ok and r == true) and nil or "error")
    end

    -- THE PLACE'S PRESET (hub91): the pair for Smart Graphics' place kind now, through ITS SetTarget / SetFloor, once per change of the
    -- place kind or of that pair; not in a fight (the first tick after it). true = applied now
    function FS.place()
        local ns = FS.ns()
        if not ns then return false end
        local kind = placeNow(ns)
        if not kind then return false end
        local row = FS.rowOf(kind)
        local w = FS.want[row]
        if not w then return false end
        local k = row .. " " .. w.t .. " " .. w.f
        if k == FS.applied or inCombat() then return false end
        local S = ns.Smart
        if type(S.SetTarget) ~= "function" or type(S.SetFloor) ~= "function" then return false end
        local okT = pcall(S.SetTarget, w.t)
        local okF = pcall(S.SetFloor, w.f / 100)
        if okT and okF then FS.applied = k end
        return okT and okF
    end

    -- ---------------------------------------------------------------- AN OLDER HUB'S MEASUREMENT LEFT BEHIND (hub91-hub94)
    -- a measurement an older Hub left (a reload in the middle: WowCompanionDB.fsgMeasure) or a stale profile of ours: put back as it was
    function FS.cleanup(ns)
        local Pr = ns and ns.Profiles
        local db = rawget(_G, "WowCompanionDB")
        local rec = type(db) == "table" and type(db.fsgMeasure) == "table" and db.fsgMeasure or nil
        if type(Pr) == "table" and type(Pr.FindByName) == "function" then
            for _ = 1, 5 do
                local ok, id = call(Pr.FindByName, FS.NAME)
                if not (ok and str(id)) then break end
                local okH, h = call(Pr.Held)
                if okH and h == id then call(Pr.Hold, rec and str(rec.held) and rec.held or nil) end
                local okD, gone = call(Pr.Delete, id)
                if not (okD and gone) then break end
            end
        end
        if rec then
            if rec.on == true then call(ns.Smart.SetEnabled, true) end
            db.fsgMeasure = nil
        end
    end

    -- the app's command (Book b95); true = Smart Graphics took it
    function FS.cmd(op, v)
        local ns = FS.ns()
        if not ns then return answer(op, false, "missing") end
        local S = ns.Smart
        if op == "mode" and v == 2 then return FS.defaultHere(ns) end           -- hub94: "Use the default here"
        if op == "mode" then
            if type(S.SetEnabled) ~= "function" then return answer(op, false, "old") end
            local ok, r = pcall(S.SetEnabled, v == 1)
            if not ok then return answer(op, false, "error") end
            if r == false then return answer(op, false, "busy") end
            -- hub95: Off puts the render scale back (now, or the first tick out of a fight)
            if v ~= 1 then FS.restoreAt = now(); pcall(FS.restoreScale, ns) else FS.restoreAt = nil end
            return answer(op, true)
        elseif op == "ow" or op == "city" then
            v = tonumber(v)
            if not (v and num(v)) then return answer(op, false, "value") end
            local t, f = math.floor(v / 256), v % 256
            if t < FS.T_MIN or t > FS.T_MAX or f < FS.F_MIN or f > FS.F_MAX then return answer(op, false, "value") end
            if type(S.SetTarget) ~= "function" or type(S.SetFloor) ~= "function" then return answer(op, false, "old") end
            FS.want[op] = { t = t, f = f }
            pcall(FS.place)
            return answer(op, true)
        end
        return answer(op, false, "unknown")
    end

    -- a change goes at once (the tick): an older Hub's measurement put back first (out of a fight), an Off's render scale (hub95), then
    -- the place's preset
    function FS.tick()
        local ns = FS.ns()
        if ns and not FS.cleaned and not inCombat() then FS.cleaned = true; pcall(FS.cleanup, ns) end
        if ns and FS.restoreAt then pcall(FS.restoreScale, ns) end
        pcall(FS.place)
        return FS.emit(false)
    end
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(FS.TICK_S, function() pcall(FS.tick) end)
    end
    if type(hooksecurefunc) == "function" and type(WC.snapshot) == "function" then
        pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "hub-fs", function(reason)
            if reason == "heartbeat" or reason == "login" or reason == "manual" then pcall(FS.emit, true) end
        end)
    end
end

-- hub99 SMART GRAPHICS' WHAT'S NEW STAYS SHUT (fix/fsg-news-1671; the user, 2026-12-15: "smart graphics had a whats new popup, I would like
-- to hide this forever by default for users"; the pick "Block it at runtime"). Forever Smart Graphics (v1.1.1; its global
-- ForeverSmartGraphics is its namespace) opens its "What's new" window on its own after an update: Panel/WhatsNew.lua's check() asks
-- ns.News.Pending() a few seconds after the first PLAYER_ENTERING_WORLD (then on a ticker) and shows the window when it answers.
--   HOW: ns.News.Pending is wrapped for this session so it answers nil (no news pending) while this is on - the window never opens on its
--   own, and Pending's own quiet catch-up (it writes db.news.seen when nothing is new for players) never runs either. The wrap goes in the
--   moment the namespace exists: at load, ADDON_LOADED (any name: Smart Graphics may load before or after the Hub), PLAYER_LOGIN and
--   PLAYER_ENTERING_WORLD; once only, the function checked first, every step pcall'd (version-tolerant: no News or no Pending, nothing
--   done). Hiding the window instead would not hold: a window hidden without its close action opens itself once more.
--   /fsg whatsnew still opens it on demand: that goes through ns.ShowWhatsNew -> News.Current, never Pending.
--   LEAVE NO TRACE: nothing is saved - not into ForeverSmartGraphicsDB (its news.seen / news.never stay as they were, so a session
--   without DS Forever still shows the notes) and nothing of ours; no CVar, binding or macro is written; nothing protected is touched.
--   hub.fsgNews.set(false) puts Smart Graphics' own Pending back (set(true) wraps it again).
do
    local FN = { on = true, orig = nil, news = nil, wrapped = nil, blocked = 0 }
    hub.fsgNews = FN
    -- Smart Graphics' News table when it has a Pending function, or nil
    local function newsApi()
        local ns = rawget(_G, "ForeverSmartGraphics")
        if type(ns) ~= "table" then return nil end
        local ok, news = pcall(function() return ns.News end)
        if not ok or type(news) ~= "table" then return nil end
        local okP, p = pcall(function() return news.Pending end)
        if not okP or type(p) ~= "function" then return nil end
        return news, p
    end
    -- the wrap, once: true when it is in
    function FN.wrap()
        if not FN.on then return false end
        local news, p = newsApi()
        if not news then return false end
        if FN.news == news and FN.wrapped ~= nil and p == FN.wrapped then return true end
        local orig = p
        local wrapped = function(...)
            if FN.on then FN.blocked = FN.blocked + 1; return nil end
            return orig(...)
        end
        if not pcall(function() news.Pending = wrapped end) then return false end
        FN.news, FN.orig, FN.wrapped = news, orig, wrapped
        return true
    end
    -- Smart Graphics' own Pending back (only when ours is still the one there; otherwise ours stays and passes every call through)
    function FN.unwrap()
        local news, wrapped, orig = FN.news, FN.wrapped, FN.orig
        if not news or not wrapped then return end
        local okR, cur = pcall(function() return news.Pending end)
        if okR and cur == wrapped and pcall(function() news.Pending = orig end) then
            FN.news, FN.orig, FN.wrapped = nil, nil, nil
        end
    end
    -- on (the default) or off
    function FN.set(on)
        FN.on = on ~= false
        if FN.on then pcall(FN.wrap) else pcall(FN.unwrap) end
    end
    pcall(FN.wrap)
    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "ADDON_LOADED", "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD" }) do pcall(function() ev:RegisterEvent(e) end) end
    ev:SetScript("OnEvent", function() if FN.on then pcall(FN.wrap) end end)
end

-- hub93 THE ADD-ON COST READOUT (feat/city-cpu; the owner, 2026-12-02: the Thor runs Stormwind at about 20 fps at every render scale, the
-- game's main thread at 86 % of the prime core and the processor about 56 % busy, so the cap is that one thread; "Are we able to move our
-- addons off the main core?" - no, the game runs every add-on's Lua on it - and "Sure" to a readout of what our add-ons cost there).
--   READ (only): the game's own add-on profiler, C_AddOnProfiler - GetAddOnMetric(name, m), GetOverallMetric(m), GetApplicationMetric(m)
--   with m = Enum.AddOnProfilerMetric.RecentAverageTime (ms per frame, the game's own recent window), IsEnabled when the game has it; the
--   loaded add-ons' names (C_AddOns.GetNumAddOns / GetAddOnInfo / IsAddOnLoaded, or the old globals). Every call pcall'd, every value
--   type-checked (a number, plain, finite): an older client without the profiler, or one that throws, sends nothing but ONE
--   { type = "acost", v = HV, na = 1 } per login, so the app can say so once.
--   SENT every TICK_S (10 s): { type = "acost", v = HV, tot = all add-ons (GetOverallMetric; else the sum of the loaded ones), fr = the
--   game's frame (GetApplicationMetric; else 1000 / GetFramerate), a = { [family] = cost } for each WowCompanion* add-on by its own name
--   and Polestar*, Spoken*, QuestieDB*, Manners* summed by family, oth = every other loaded add-on summed, n = loaded add-ons }; every cost
--   in MICROSECONDS per frame (integers: the encoder writes them exactly). WC.send only - it rides along with the next flush (no push of
--   its own, so no ~60 KB pad), and it is current-only on the app's side (DocMemory SKIP).
-- No CVar (scriptProfile stays the player's), no binding, no macro is written here, nothing protected is touched; nothing is saved.
do
    local AC = { TICK_S = 10, na = false, sent = 0 }
    hub.acost = AC
    local isPlain = WC.isPlain or function() return true end
    local function num(v) return type(v) == "number" and isPlain(v) and v == v and v >= 0 and v < 1e9 end
    local function us(ms) return math.floor(ms * 1000 + 0.5) end
    -- the families shown by name (the rest is "others"); WowCompanion* each by its own name
    local FAMILIES = { "Polestar", "Spoken", "QuestieDB", "Manners" }
    function AC.family(name)
        if type(name) ~= "string" then return nil end
        if name:sub(1, 12) == "WowCompanion" then return name end
        for _, f in ipairs(FAMILIES) do
            if name:sub(1, #f) == f then return f end
        end
        return nil
    end
    -- the profiler and the metric, or nil (absent, switched off, or no RecentAverageTime)
    function AC.api()
        local P = rawget(_G, "C_AddOnProfiler")
        if type(P) ~= "table" or type(P.GetAddOnMetric) ~= "function" then return nil end
        local E = rawget(_G, "Enum")
        local M = type(E) == "table" and type(E.AddOnProfilerMetric) == "table" and E.AddOnProfilerMetric or nil
        local m = M and M.RecentAverageTime
        if type(m) ~= "number" then return nil end
        if type(P.IsEnabled) == "function" then
            local ok, on = pcall(P.IsEnabled)
            if not ok or on == false then return nil end
        end
        return P, m
    end
    -- the loaded add-ons' names
    local function loaded()
        local A = rawget(_G, "C_AddOns")
        local count = (type(A) == "table" and A.GetNumAddOns) or rawget(_G, "GetNumAddOns")
        local info = (type(A) == "table" and A.GetAddOnInfo) or rawget(_G, "GetAddOnInfo")
        local isLoaded = (type(A) == "table" and A.IsAddOnLoaded) or rawget(_G, "IsAddOnLoaded")
        if type(count) ~= "function" or type(info) ~= "function" or type(isLoaded) ~= "function" then return {} end
        local okN, n = pcall(count)
        if not okN or not num(n) then return {} end
        local out = {}
        for i = 1, math.min(n, 2000) do
            local okI, name = pcall(info, i)
            if okI and type(name) == "string" and isPlain(name) and name ~= "" then
                local okL, on = pcall(isLoaded, name)
                if okL and on then out[#out + 1] = name end
            end
        end
        return out
    end
    -- the document now, or nil (no profiler)
    function AC.read()
        local P, m = AC.api()
        if not P then return nil end
        local d = { type = "acost", v = HV, a = {} }
        local sum, oth, names = 0, 0, loaded()
        for _, name in ipairs(names) do
            local ok, ms = pcall(P.GetAddOnMetric, name, m)
            if ok and num(ms) then
                sum = sum + ms
                local f = AC.family(name)
                if f then d.a[f] = (d.a[f] or 0) + ms else oth = oth + ms end
            end
        end
        for f, ms in pairs(d.a) do d.a[f] = us(ms) end
        d.oth, d.n = us(oth), #names
        local tot = sum
        if type(P.GetOverallMetric) == "function" then
            local ok, ms = pcall(P.GetOverallMetric, m)
            if ok and num(ms) then tot = ms end
        end
        d.tot = us(tot)
        local fr
        if type(P.GetApplicationMetric) == "function" then
            local ok, ms = pcall(P.GetApplicationMetric, m)
            if ok and num(ms) and ms > 0 then fr = ms end
        end
        if not fr and type(GetFramerate) == "function" then
            local ok, fps = pcall(GetFramerate)
            if ok and num(fps) and fps > 0 then fr = 1000 / fps end
        end
        if fr then d.fr = us(fr) end
        return d
    end
    function AC.tick()
        local d = AC.read()
        if not d then
            if AC.na then return false end
            AC.na = true
            WC.send(WC.encode({ type = "acost", v = HV, na = 1 }))
            return true
        end
        AC.sent = AC.sent + 1
        WC.send(WC.encode(d))
        return true
    end
    if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
        C_Timer.NewTicker(AC.TICK_S, function() pcall(AC.tick) end)
    end
end

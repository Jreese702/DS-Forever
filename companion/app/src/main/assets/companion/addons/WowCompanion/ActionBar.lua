-- WowCompanion / ActionBar.lua
-- nbar1 (issue #195 "Adaptative layout for action bars port to main screen", the user 2026-11-12: a "Nintendo" choice next to On / Off /
-- Dynamic for the top screen's action bar, DS Forever's Nintendo-layout bar REPLACING the stock one in the same spot, the live layer
-- only, cooldown + charge sweeps by the duration-object route with a dim fallback): WC.nbar / WC.nbarSet, at "THE NINTENDO BAR" below.
-- nbar60 THE BUTTON LEGEND HAS ONE KEEPER (WC.legend, lg1): it came back at the top left when a room or an NPC window ended.
-- nbar59 PLAYSTATION IS DRAWN AS SHAPES (a player, 2026-12-22: "i see "Y" even though i made the buttons ps style and it should be a
-- triangle", and the bars "are nintendo buttons not ps buttons again"): the game HAS the PlayStation art (Gamepad_Shp_*, gamepad-ps-*); one
-- word for the set (WC.padGlyphSet), the bumpers and triggers follow it too (they followed the ABXY location), a change shows at once.
-- nbar58 ISSUE 720, "CAN'T USE IT" AND THE COOLDOWN ARE TWO LAYERS (2026-12-21; the owner's pick "A: no colour, half bright"; the app's
-- CoolingLook): this bar kept both all along - the tint from the game's usable word alone, the sweep over it. Now it wears the app's look:
-- the grey at 0.5 (was 0.45); the light line on the sweep's moving edge while a not-usable button's OWN cooldown runs (NB.edge: a second
-- swipe, its edge alone, fed the cooldown without the global one; the hold badge's too); its seconds with Cooldown numbers on (nbar42
-- left a not-usable button out). nbar57's "greycd" log line went with it: it called this look a fault, on the wrong belief that a
-- reactive spell (Revenge) reads not usable for its whole own cooldown - its usable word follows the dodge / block / parry window by itself.
-- tcd2: `trigcd` carries the BARE layer's own slots too (the bare D-pad's, the DS toolbar off): Home had no time for them in a fight, so no
-- sweep there; and every place's tooltip length is read before the fight (TCD.prefetch: a spell only ever cast in one had none). The review of
-- test 1690 (2026-12-22): a cooldown reset early ends its sweep, a spell back from another stance's bar keeps its time (TCD.was), and no tooltip
-- is read in a fight's first frame. Read-only: no CVar, binding or macro.
-- nbar56 THE 1668 RECHECK OF nbar55 (fix/hold-ring-full): (1) ONE PACE - the ring's Cooldown is set from the same line as b.hcharge at
-- its first show too (NB.holdSweep / NB.holdDraw): a clock's first look before the ring shows (always so for B) re-paced b.hcharge to
-- the look while the first show started the sweep toward F, and the drawn ring jumped ~1/3 of a circle near its end; (2) NEVER
-- COMPLETE BEFORE CHARGED, whatever the poll gap: the sweep's end is never nearer than two of the bar's last poll gaps (NB.holdMargin;
-- the Thor's 134 ms frames missed nbar55's last-50-ms creep and the client drew the ring complete ~0.4 s before charged) unless it is
-- F itself, nearer it creeps on toward F; (3) B's ring from its press (empty at NB.HOLD_DELAY, paced to F, never charged on F alone)
-- until the clock's first look is due - no look by then: not kept, gone; none on a double tap or an unbound B, as before. Fire timing
-- untouched (the launcher's F). Our own frames' looks only: nothing protected, no binding, CVar or macro.
-- nbar55 THE 1668 REVIEW OF nbar54 (fix/hold-ring-full): (1) the ring is "charged" only at the router's own count of the need-th look
-- (holdLookAt's ln) or at F (pm.fireSecs, the launcher's fire; a place's own hold time moves it by its looks) - never at the need-th
-- look's computed latest time alone (one long frame puts the look past it: a full ring over a TAP); the sweep still ends there, and
-- when the count is not read by then it creeps on (half of what is left each poll: never full, never an empty track) to the count or F;
-- (2) B's ring shows in the real game: PadMap's padMapKept never reads B, so B's press counts as kept once the clock looks at THIS press
-- (holdLookAt(7)'s first look since its down) and while a charged B is still held; (3) B's ring goes AT its release (no beat after it).
-- Our own frames' looks only: nothing protected, no binding, CVar or macro.
-- nbar54 THE CHARGE RING ALL THE WAY ROUND, AND B's (fix/hold-ring-full, test 1668; the user on 1667, 2026-12-14: "the charging effect
-- does not go 100% around the icon, it stops short", "the charging hold effect is missing on the B button"): (1) no cap - nbar30's ring
-- held at NB.HOLD_GAME_MAX (0.94) until the need-th look is retired: from the press it fills toward the fire point F (pm.fireSecs: the
-- hold sure whatever the clock's phase), from the clock's first look (holdLookAt's l1) on toward that look's latest need-th time (l1 +
-- (n - 1) x (0.2 s + a frame)), re-paced from where it is (no jump, no stall), and it is full ("charged") at the need-th look itself
-- (holdLookAt's ln: the router's own count - a release from that frame on is the hold, before it the tap); (2) THE BEAT: from "charged"
-- the complete ring stays STILL round the badge's corner - the badge's picture in it (hb.ring.copy) while the badge morphs into the face
-- (the casting look at the fill, as nbar30) - for NB.HOLD_FULL_S, then fades over NB.HOLD_FULL_FADE (nbar33's ring riding the growing
-- badge, gone by 0.4 of its morph - about 30 ms - is retired: it was never seen full); (3) B: while B is bound (NB.bBack shows its red
-- Home swirl, b.bkOn) and the router keeps its press, the same ring round the swirl, charged where letting go surely runs Back (B's
-- need-th look), the beat after it; B's Back on a double tap (placeRing's dbl, b.hdDbl): no ring, as any double tap place. Our own
-- frames' looks only (shown / hidden / alpha / a Cooldown): nothing protected, no binding, CVar or macro.
-- nbar52 THE ALTERNATE'S ALERT ON ITS SMALL CIRCLE (the user on test 1636, 2026-12-09: "I set one up on my alternate for my y button
-- but I also happen to have that skill on my dpad down. The dpad down lit up but the small circle for my Y button did not"): an alert is
-- keyed by (button, main | alternate) - the main's look lights the button's big face only, the alternate's (hold / double tap) look
-- lights only its small hold circle (hb.alg / hb.alo: our own textures under the badge's disc, sized for the circle), never the big
-- face and never another button that shows the same spell. Same legal reads as nbar48 (usable / isActive, the missing buff).
-- nbar50 B BOUND (PadMap m232; the user, 2026-12-09: "when something gets bound to it, back becomes the hold button"): the top bar's B
-- shows its binding (In combat's on the live fight layer, Party mode's on the base layer) with the red Home swirl as its hold badge.
-- nbar49 EACH BUTTON ITS OWN ALERT (PadMap m231; the user's pick 2026-12-09): a button wears its own place's look (its press's, or its hold
-- spell's while that is ready and the press's is not), never another place's with the same spell.
-- nbar48 THE SKILL ALERT (feat/ctl-skill-gear, PadMap m230; the user, 2026-12-09: "visually alerts the player when the skill is ready,
-- and usable (or if its used for buffs then it should flash if they enter combat and its missing"): in a fight, a button whose spell
-- has an alert (WC.padMap.alertSpells, this character's) wears its look - glow / pulse / flash / outline, the colour, intensity and
-- speed set in the Controller room - while the spell is usable (IsUsableAction / C_Spell.IsSpellUsable, plain) and off its cooldown
-- (the cooldown's isActive, NeverSecret; the GCD does not count), or for a buff's check while PadMap says the buff was missing at
-- the fight's start (the last read before it: a fight's auras are secret). Our own texture on our own frame (NB.alertTick); nothing
-- of the game's is read off the screen or written.
-- nbar47 THE RING FOLLOWS EACH BUTTON (feat/button-modes, PadMap m226; the coordinator, 2026-12-07: "The top-screen hold ring
-- follows each button's own hold time and hides for double-tap buttons"): at a press the hold ring takes the place's own ring point
-- (WC.padMap.placeRing: its own hold looks, else the clock's as before) and draws nothing for a double tap's place (b.hdDbl); nothing
-- else changes, nothing new is written.
-- nbar46 THE DS TOOLBAR UNDER A LOOT WINDOW (fix/loot-dpad-bar; the user on test 1603, 2026-12-06: "When looting the dpad shows the
-- default buttons under the toolbar which should basically never show at all when ds toolbar is on"): a loot window (any game window)
-- makes PadMap's router step aside for it (dpadState on false, aside = the window), so the bare D-pad fell back to the game's slots 1-4.
-- While a window owns the pad (barsUsable false) the game's D-pad never fires those slots: NB.refresh draws the toolbar when it is
-- wanted and a window owns the pad, or a room holds (aside "room", the app's band rule) - the app's band says the same (CastView
-- roomBarLive). A pop-up that leaves the bars usable still shows the slots (the D-pad fires them). Display only; nothing else changed.
-- nbar45 THE APP DRAWS THE TOP WINGS (feat/app-wings; the user's pick 2026-12-05 "App draws both": the top half of the slide and the
-- bottom half as ONE piece, the same icons on both screens): while PadMap m224's lease holds (WC.padMap.appWingsOn, Book b99's
-- fourth-page code 33; read with the flag every FLAG_S) and the Wings would SLIDE, our Wings' frame is alpha 0 - the app's own layer
-- over the game draws them with the band's art and one clock. The frames take no mouse and use no secure template, so alpha 0 is all it
-- takes (they still lay out, solve and place as before: dropping the lease shows them at once). We stay the LAYOUT AUTHORITY: NB.planSend
-- says the solved spots ("wingsplan": the halves, plates, chips and the HUD block in 1080-line px from the top-left) whenever they
-- change while the lease holds - never per frame. A fade, a glide (Nintendo mode) and single screen mode stay ours. At "nbar45" below.
-- nbar39 THE CASTING OUTLINE ON EVERY TOP BUTTON (fix/topcast-glow; the user on test 1549: "I was casting shit with no glow on the top
-- screen", "The glow works on the hold to cast but seemingly not anything else on the top screen"): nbar37's outline lit only for a
-- cast UnitCastingInfo named plainly, on a button whose spell id / icon was that cast's. Now (1) AN INSTANT (UNIT_SPELLCAST_SUCCEEDED
-- with no cast of its own shown: no START ever came) lights its button's gold outline for NB.CAST_FLASH_S (0.18 s, the bottom strip's
-- CastStripModel.INSTANT_MS) - never for the shown cast's own SUCCEEDED (that outline simply goes with the cast); (2) A MACRO on the
-- game's bar (GetActionInfo "macro" with no "spell" sub-type) is the spell it casts now (NB.macroSpell: GetActionText's name ->
-- GetMacroIndexByName -> GetMacroSpell, else the slot's own index), so its button matches the cast by id whatever its picture; (3) the
-- cast's spell id / icon unreadable (nil or secret through SN) falls back to the event's own spellID (and that spell's texture); a
-- START whose times read nothing plain keeps the outline alone from the event (castMk.glow, ended by its own STOP / INTERRUPTED /
-- FAILED / SUCCEEDED, at most NB.CAST_GLOW_S). Auto Shot / Auto Attack / Shoot (WC.autoShotIds) still never light, flash or end it.
-- Every layer the Wings / Nintendo bar draws (bare, ZL, ZR, ZL+ZR, in and out of fights) is NB.f.btn 1-8: the same NB.castMark.
-- Read only; our own plain texture shown / hidden; nothing secure, no binding, no CVar, no macro written.
-- nbar38 THE int/1549 MERGE (test build 1549): fix/cast-glow's, fix/radial-icons' and feat/single-layout-editor's nbar37s, all
-- three kept as each wrote them (their notes below and inline; radial-icons' at the spell radial's command); one tag above every
-- branch's. Nothing else changed.
-- nbar37 THE CASTING OUTLINE, A THINNER CHARGE RING, A CAST NEVER CUT BY AUTO SHOT (fix/cast-glow; the user on 1.0.44: "on the not hold
-- to cast buttons they don't glow at all when casting either and I want them to"; "Could we make the smaller hold to cast ring slightly
-- thinner? It looks chunky"; the hunter: "when opening with my aimshot macro it also does an auto shot at the same time that it finishes
-- his cast, but like it visually glitches and looks like it stops the cast when its still going"): (1) a Wings button whose spell (by
-- id, else by icon) is being cast or channelled wears the takeover's gold checked ring (b.csel, NB.castMark) until the cast ends - set at
-- once on the cast's own events, and the cast's spell id rides hudS.cs (`id`) for Home's buttons; (2) the charge ring's track
-- NB.HOLD_RING_W (2.25) a side, was 3.5, its glow discs smaller in step; (3) noteCast ends the cast shown only on ITS OWN words: Auto
-- Shot / Auto Attack / Shoot (the swing timer's) never, a word for another castGUID (or, with none, another spell) never - unless the
-- shown cast is past its own end (never stuck). Plain textures of our own; nothing secure, no binding, no CVar.
-- nbar37 SINGLE SCREEN MODE'S LAYOUT EDITOR (PadMap m210, Book b91; the user, 2026-11-30: "give me a home layout and combat layout to
-- configure by hand"): while single screen mode is on, the app's Wings place (PadMap wingsPlace: Home layout's spread / lift / scale at
-- rest, Combat layout's at the fight spot, blended by the rest's own ease) laid over the spot in NB.topApply (NB.singlePlace): each half
-- SPREAD px a step further out, LIFT px a step up, the size SCALE a step (from 20 = as before). Our frames only, display only, no
-- table made while it is settled. Nothing else changed.
-- nbar36 THE 1546 MERGE OF fix/issue-636's nbar35 AND fix/castbar-feedback's cb18 (both changed this file): one tag above both;
-- nbar35's Stance Bar trigger layer (NB.resolve, trigcd's places) and cb18's tap-to-cast feedback (castcd, castev, hudS.fs) kept
-- as each branch had them - they share no function. Nothing else changed.
-- nbar35 THE STANCE BAR'S LAYER IN A FORM (issue 636, a Druid on 1.0.43: "ZR+X and ZR+Up: show the Caster spells, or nothing"): in a
-- fight in a form, a trigger layer the game's Stance Bar lies over (GamepadStanceBarOverride: the live layer's override "stance") shows
-- the form's own entry for the place, else the form bar's own slot - never the caster's In-combat entry there, which the router does
-- not cast on a form bar's slot (PadMap m204); trigcd resolves the same places, so that button's cooldown is the form bar slot's.
-- Nothing else changed.
-- nbar34 / cb17 / tcd1 COOLDOWNS ON THE TRIGGER LAYERS AND THE TAP-TO-CAST BAR (GitHub issues 602 and 630; the user: build it): the
-- ZL / ZR / ZL+ZR places' running cooldowns and GCD in a fight as their own document `trigcd` (facecd's shape; at "tcd1 THE TRIGGER
-- LAYERS' COOLDOWNS"), the top bar's trigger buttons on that estimate when the duration object is missing or refused (a pet action
-- on its spell's duration object, an action slot falling back to its spell's), and `castcd` for every tap-to-cast kind that casts a
-- spell - a macro (the spell it casts now), a mount (its summon spell), a pet's spell (the pet bar's plain read, its own cast) - at
-- "cb17". Read-only reads; no attribute, binding, macro or CVar; no cooldown seconds in any secure row's key.
-- cb18 THE TAP-TO-CAST BAR'S CAST FEEDBACK (the 1545 hunter: "After using rapid fire from my in combat tap to cast it did not show the
-- cooldown, and it was not even obvious that the spell had been cast. For others there's no like low mana indicator or casting
-- indicator"): castcd's length for a spell never cast out of a fight from its tooltip (read out of a fight, prefetched; trigcd's rules),
-- a cast's override id matched, the document `castev` (the slots' start / ok / fail / cut / stop and the slots being cast now) and the
-- bar's spells in hudS.fs (their usable / power / range by spell id). At "cb18" in THE TAP-TO-CAST BAR. Read only, nothing written.
-- nbar33 THE USER'S PICKS ON nbar32 (2026-11-28): (1) "match the bottom" - the same button held again while its takeover has the face:
-- the badge comes back to its corner (its size, alpha 1, brown) with its filling ring (b.hpeel; the face stays), and at the fill it
-- runs the morph into the face again (b.hbm: the badge's own clock, the face untouched); (2) the ring FADES OUT quickly as it grows -
-- gone by NB.HOLD_RING_FADE (0.4) of the badge's morph, the gold casting ring takes over.
-- nbar32 THE CHARGE RING IS THE HOLD'S (fix/charge-ring, 2026-11-28; the user on test 1540: "So for some reason with the new hold to
-- cast animation we removed the charge up circle?"): nbar31 had tied the ring (hb.ring) to the morph - scaled with the badge and its
-- alpha (1 - the face's) x (1 - smooth(m / 0.7)), gone by 0.7 of the morph, so the full ring vanished as the fill started it. Now
-- NB.ringPlace: while a press FILLS it stays round the badge's corner at its own size, alpha 1 (int/1539's look, whatever the morph);
-- from the fill (charged) it rides the growing badge in full and hands its gold to the checked face's ring as that fades in (1 - the
-- face's alpha); home: hidden, alpha 1, its own size. Only our plain frame's points / scale / alpha.
-- nbar31 THE HOLD MORPH (feat/hold-morph, 2026-11-27; the user: "I want there to be a slick transition on a button hold, I want the
-- button hold to transition that small circle into the big one and then back after the cast is complete or canceled"): when a hold's
-- takeover starts (the fill, or the release) the small hold badge GROWS and MOVES from its corner into the big face (NB.HOLD_MORPH_IN
-- s, an ease-out), its glowing ring with it and its rim turning gold, while the tap spell's art shrinks and fades; near the end the
-- game's gold checked face (b.hflash / b.hsel) takes the look over; when the takeover ends (its cast and GCD over, a fail, a cancel, a
-- none) it all runs back (NB.HOLD_MORPH_OUT s, landing as the takeover lets go). A turn mid-way starts from the picture shown (no jump:
-- a new press retargets). Every frame (NB.morphFrame, before the bar's 0.05 s poll) while a takeover runs; only alpha / scale / points
-- of OUR plain frames and textures (the badge, its ring, the face, the tap's icon) - never a secure frame, never an attribute, legal in
-- fights. The cast's timing is the router's and the app's (PadMap / HoldRelease): the morph only draws after it.
-- nbar30 THE WINGS AT REST LOWER (test 1536, 2026-11-26; the user: "the controller bars are too high up out of combat"): REST_UP
-- 84 -> 42 (half the lift), so the resting Wings sit just over the app's room row (REST_FLOOR still keeps their feet over it);
-- the glide into and out of fights unchanged. AND THE CASTING LOOK AT THE FILL (the user on 1536: "Visually it looks awful like I hold the
-- button and then there is a delay to it showing casting on the button release"): once PadMap m206 says the clock's first look
-- (holdLookAt) the ring is the game's - paced to the need-th look expected, short of full (NB.HOLD_GAME_MAX) until that look, full AT
-- it (the app fires the press there: the cast follows in a frame or two); the moment it is full while held the face takes the hold
-- spell in the gold checked ring (WC.holdFired's takeover, marked opt) with no wait for the cast's words; a release that ran the tap
-- (WC.holdTapped) eases it out quietly. An add-on without the words: holdSecs as before.
-- nbar29 THE 1535 MERGE (test build 1535, 2026-11-26; PadMap m205): the three nbar28s together - fix/druid-combat-forms',
-- fix/hold-tweaks' and feat/single-polish's - their notes below as each wrote them, in that order: a form's own trigger-layer entry
-- drawn in a fight; the hold ring's gold glow on the ring, timed to the ring's full point R; the Wings at rest out of fights in
-- single screen mode and every icon cropped. The rest spot moves the Wings' frames only; the ring, the badges and the form's
-- faces ride them as before. Nothing else changed.
-- nbar28 A FORM'S OWN IN-COMBAT SET ON EVERY LAYER (PadMap m204; a Druid's field report, 2026-11-26): in a fight in a form, ZL /
-- ZR / ZL + ZR show that form's own In-combat entry for the place (PadMap formFight with the set), as the router casts it; the bare
-- set as before. Nothing else changed.
-- nbar28 THE HOLD RING'S LOOK AND TIME (fix/hold-tweaks, 1535; PadMap m204; the user on test 1533, 2026-11-26: "the charge up ring
-- has like space between the ring and the glow effect. It also looks orange instead of yellow like the golden casting glow. ... The
-- normal hold time to cast should be about half what it currently is"): (1) the glow HUGS the ring - the game's circglw atlas (whose
-- glow sat beyond the ring, a dark gap between) is replaced by three soft gold discs of the circle mask right under the ring's track
-- (+3 / +6 / +10 units), so the gold runs out of the ring itself; (2) the ring, its glow and its full look are the game's own checked
-- gold (the casting ring's yellow, frame_*_selected: about 0.965, 0.84, 0.22), not orange; (3) holdSecs is now PadMap m204's ring
-- full point R (Normal 0.37 s at 60 fps, was F 0.68: a release before it is always the tap; after it the app holds the release down
-- for the game to F, so the button reads held and the ring stays full until the hold casts) and the ring shows from 0.1 s (was 0.25).
-- nbar28 THE SINGLE SCREEN POLISH (test build 1535; the user on test 1533, 2026-11-26: "the Nintendo bar is BAD and I hate it. I love the
-- top screen bar that we just built"; "out of combat it just shifts up the controller buttons a bit and moves them closer together and
-- makes them smaller when the Healthbars hide and slides up the home row from the bottom"; "In general the top screen icons all look
-- worse then the ones we made for the bottom screen because they have like squares in them"): (1) THE WINGS AT REST - while the app's
-- single screen mode is on (WC.padMap.single) the Wings stay up OUT of the takeover too (the app hides the Nintendo bar and the stock bar
-- there), at the fight spot x REST_K (0.8), REST_IN (60 px) closer together, REST_UP (84 px) higher and never under REST_FLOOR (114 px:
-- the app's room row slides up there), gliding there over REST_OUT_S as the fight ends and back to the fight spot over REST_IN_S as one
-- starts (NB.restSpot; the cast bar still shows only the takeover's and every cast of the player's: NB.top.takeover); (2) THE ICONS
-- CROPPED - every icon we paint (the faces, the hold badge and its flash, Party mode's chord icons) samples the inner 0.07..0.93 of the
-- picture, as the bottom band does (CastView ICON_CROP), so the icon's own baked square bevel no longer shows inside the round mask.
-- Plain frames only (SetPoint / SetScale / SetTexCoord on our own frames and textures: legal in a fight, as ever); nothing written.
-- nbar27 THE int/1533 REVIEW, THE RING FILLS WHEN THE HOLD CASTS (PadMap m202; the user: "I also want this to cast right when the
-- hold bar is filled"): the glowing ring's fill point is taken ONCE, at the press (b.hdSure), as the app's launcher freezes its fire
-- point at the press - a frame time that changed mid-hold no more moved the fill off the cast; holdSecs holds the app's session bump
-- (PadMap m202). Nothing else changed.
-- nbar26 THE 1533 MERGE OF feat/single-screen (test build 1533, 2026-11-25; PadMap m201): the two nbar25s together - hold to cast's
-- visuals (the shaded badge, the glowing ring, the gold checked ring's takeover, the face says the spell it shows) and single screen
-- mode's top cast bar for every cast (WC.padMap.single); nothing else changed.
-- nbar25 HOLD TO CAST'S VISUALS, ROUND 1533 (PadMap m199; the user on test 1532, 2026-11-25: "The red outline is an eyesore we
-- should just shade the ability like we do with the glyphs. And same with the charge up dots, it should be a glowing ring around the
-- skill. When the ability is casting it should show the ability with a golden ring, a great example of this is raptor strikes normal
-- behavior"): (1) the hold badge's state is ONE shade of its icon (NB.holdLook: grey unusable, then RED out of range, then blue not
-- enough mana; its disc always brown - no red ring); (2) the twelve beads are gone: a GLOWING gold ring fills round the badge (hb.ring:
-- the game's circle glow, a dark track and a plain Cooldown's gold wedge from 12 o'clock, all on our own frames) to the fire point
-- (WC.padMap.holdSecs: where the hold now casts), "charged" full and bright only while a fire waits; (3) the takeover's face wears the
-- game's own gold CHECKED ring (b.hsel: gamepad-actionbar-*slot-border-selected, the art a queued Raptor Strike wears), and a hold that
-- is QUEUED for the next swing keeps the face (PadMap's "q", and the bar's own live C_Spell.IsCurrentSpell read) until the swing lands
-- or it is unqueued, up to 30 s; an instant that gives no GCD, no cast and no queue leaves at once (PadMap's "none", in game 0.15 s
-- after the fire); a "gcd" word gives the GCD's end at once. Plain frames and reads only, legal in fights.
-- nbar25, THE FACE SAYS THE SPELL IT SHOWS (the user on test 1532, 2026-11-25: "When using hold to cast it will show the button glyph
-- as red if the original spell was not usable, I want that to also shift with the ability that its showing casting so its not
-- confusing"): while a hold's takeover has the face, the glyph / word red (range only), b.range, the face's own shade (b.hflash: blue
-- not enough mana, grey unusable) and the count are the HOLD spell's (NB.faceLook: switched at the fire, back at the end at once); the
-- badge fades out (1 - the face's alpha) and always wears its hold spell - never the tap spell (nbar21's swap retired).
-- nbar25 SINGLE SCREEN MODE (PadMap m199; the user, 2026-11-25: "a single screen mode where the game shifts to the top screen"): while the
-- app's mode is on (WC.padMap.single) our top cast bar shows EVERY cast of the player, out of the takeover too - at "nbar25" below.
-- nbar24 RULING A (the user's pick 2026-11-25, "Stay until it ends (Recommended)"): a trigger layer's hold (LT + X) keeps its
-- takeover on the main circle after the trigger is let go - drawn on its fired layer and on any layer that only lacks one of its
-- triggers (the bare one after LT + X; LT or RT alone after LT + RT + X), never on a layer with a trigger the press did not have;
-- it still ends with its cast and GCD, a fail or NB.HOLD_FALLBACK / 15 s (NB.holdHere; Home's band: HoldCast.Takeover.showsOn).
-- The 1532 audit: the hold badges read Party mode as it really is (NB.partyReal) - an In combat preview never brings them back.
-- nbar23 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should
-- also display the top screen ui so that its easy to visualize"): PadMap m198's preview stands in for the saved flags and the fight's
-- switch out of combat - the Wings, our top bar with a sample cast and swing, Party mode's lay - at "nbar23 EDIT HOME'S TOP-SCREEN
-- PREVIEW" below. Display only, never in a fight.
-- nbar22 THE 1531 MERGE OF feat/hold-cast's REBUILD (the user on test 1529: "And that also needs to appear on the top screen
-- ui"): nbar21 (the hold spell takes the face until its cast / GCD end, the badge's states, the charge ring's twelve beads, at
-- "nbar21 THE HOLD SPELL ON THE TOP SCREEN") and nbar20 (the 1528b per-tab badges) both kept. The 1531 audit: no hold badges
-- while Party mode is on (as Home), the takeover is the FIRED layer's hold (WC.holdFired's lay; drawn while the bar shows that
-- layer, as Home's band), the charge ring the press's layer's and gone while a window owns the pad (NB.holdTick's read).
-- nbar20 THE 1528b MERGE OF feat/hold-cast's PER-TAB HOLDS (the user on test 1528: "It should be seperate"): a button's
-- hold badge is the hold that would fire now (In combat's while the fight switch takes the press, else Out of combat's; PadMap
-- m193 holdTab); nothing else changed.
-- nbar19 THE 1528 TEST BUILD MERGE: three branches took nbar18 at once, all kept, their notes as each wrote them: feat/top-castbar's
-- (our own cast bar above the HUD, below), fix/wings-triggers-smaller's (the L / R plates and ZL / ZR chips 0.75 x, below) and
-- feat/hold-cast's (the top bar's hold badge with its own sweep, the 150 ms flash, at "nbar18 HOLD TO CAST"); the Wings' solver
-- pushes on the smaller plate boxes with the cast bar's room in the HUD block (NB.cbRoom); nothing else changed.
-- nbar18 OUR OWN CAST BAR ABOVE THE HUD (the user, 2026-11-24: "I want to build our own that appears right above the HUD ... only
-- ... on the top screen when everything else is also on the top screen during or engaging in combat"): with "Cast bar in fights: Top
-- screen" our own plain bar (the game's casting bar art by atlas, the name under it, the swing over it) above the HUD block in the
-- takeover only; the game's own casting bar never shown again (nbar13 / nbar14's game paths gone). At "nbar18 THE TOP CAST BAR".
-- nbar18 THE TOP-SCREEN TRIGGERS A QUARTER SMALLER (the user, 2026-11-24: "I dont like how much bigger that the triggers are in the
-- transition from the bottom screen to the top"; "Both", "About a quarter smaller"): the L / R plates and ZL / ZR chips 0.75 x nbar17's
-- (TRIG_K), aspect kept, the solver on the smaller box; nothing else changed - at "nbar18 THE TRIGGERS A QUARTER SMALLER".
-- nbar17 THE WINGS AS THE BAND ON THE DEVICE (the user, 2026-11-23, testing 1523 on the Thor: "The triggers look weird and stretched
-- on both sides and nothing like the bottom. It also looks like the top slides out faster than the bottom slides up"; "The buttons need
-- to shift in party mode to make space for the hud shifting out"): (1) the L / R plates and the ZL / ZR chips are the band's own art at
-- its own proportions (our plate texture of its vector path, its reticle, the Gamepad_*_64 glyphs, square; nothing stretched) - at "nbar17
-- THE PLATES AND THE CHIPS"; (2) the way up rides the band's own curve mm for mm until the band has left the bottom screen, then brakes
-- evenly (an 80 ms hold) - at "nbar17 THE WAY UP RIDES THE BAND"; (3) Party mode's centring: the shift told only after a solve that
-- clears the centred block, the block kept clear where it stands AND where it goes while it moves, the Wings re-solved on every move /
-- resize of the block (Hub's drawn shift, its rows and cells, the pet strip) and gliding in beside it over the HUD's own fade - at
-- "nbar17 THE WINGS MOVE WITH THE BLOCK"; one read-only "cap" line (probe "wings") per Party-mode Top fight. Display only, as ever.
-- nbar16 THE 1523 TEST BUILD MERGE: fix/ltrt-stancebar's nbar13 (THE CONTROLLER CHANGED: the GAME_PAD re-wire) and
-- feat/fight-castbar's nbar13 + nbar14 + nbar15 (the cast bar in a Top-screen fight; the Wings match the band; centre the rows)
-- took the same numbers from nbar12; all kept, their notes as each wrote them; nothing else changed.
-- nbar14 (the user, 2026-11-23, Top screen in fights): the band's size / shape, B rule, Party centred, one swing - at "nbar14 THE WINGS MATCH THE BAND"; nbar15 ("Centre the rows"): our HUD bars off, the rows + tab centred alone (NB.topOurs).
-- nbar13 THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23): "Cast bar in fights" Bottom / Top screen - at NB.castFight.
-- nbar13 THE CONTROLLER CHANGED (PadMap m188; the user's pick 2026-11-23 "Re-wire the trigger reading when a controller connects or
-- changes"): GAME_PAD_CONNECTED / _DISCONNECTED / _ACTIVE_CHANGED / _CONFIGS_CHANGED drop NB.idx, so the held layer's button numbers
-- are looked up again (display only: a plain table of ours, nothing of the game's written).
-- nbar12 THE WINGS' PLATES AND PARTY MODE (the user's rulings 2026-11-22, after the shots): (A) the band's L / R corner plates on
-- the Wings, the ZL / ZR chips under them; (C) Party mode keeps the Top screen in its fights - the Wings carry the Party layer.
-- The full note at "nbar12 THE PLATES AND THE PARTY LAYER" (the Wings' section). nbar12 review (11-22): B / pre-cfg Y draw the TOP
-- bar's own Back / Inspect (topFixed, never a form or vehicle bar's slot); Hub's rows under the HUD's place kept clear with our HUD bars
-- off ("partyhud"); the re-fit follows Hub's and Trail's party move on the tick it shows (NB.topMoved).
-- nbar11 THE WINGS REWORK (the user, 2026-11-22, after trying Top screen: "The square icons don't look anything like ours on the bottom
-- screen in the circles and it overlaps with my hud ... It should be a slick animation looking like it slides up to the top screen"):
-- (a) THE RING LOOK - every button wears the bottom band's controller look (CastView.drawSlot's layers, the game's own gamepad atlases
-- the band harvests on the device, so nothing is shipped): the focus glow, the dark well, the icon masked round (faces) / rounded square
-- (D-pad: the band's D-pad slots are square), the slot ring (normal / pressed / disabled), the empty slot's own art, the glyph badge at
-- the ring's top-right (the Nintendo face lettering, the plain layout's xbox letters, the D-pad's cross glyphs; red = range only), the
-- count bottom-right; the ZL / ZR chips are the trigger glyphs over a soft gold disc when held. Atlas refused -> today's letter.
-- (b) NEVER OVER THE HUD - the HUD block comes from its geometry (Trail P.lay.block: bars, pips, aura rows under or above, the pet strip
-- under or beside, Party mode's rows, the lift), unioned with the live frames read at ANY alpha (a HUD faded out of combat still counts);
-- the fight-only game frames (cast bars, Cooldown Manager, mirror timers, extra ability, boss frames, swing timers) are RESERVED once
-- seen; the solver shrinks before it moves (k 1 / 0.9 / 0.8, raised, joined, a grid scan at 0.7, the stock spot last).
-- (c) THE SLIDE - with a clear lane under both halves the bar slides IN UPWARD from below the top screen's bottom edge (60 ms hold,
-- 0.26 s ease-out) as the app's band slides up off the bottom screen, and back down (0.20 s ease-in); no lane = today's fade + rise.
-- The fight's edges (REGEN / auto-attack / auto-repeat) send the state at once (the app's slide is not 0.5 s late). Party mode: no Wings
-- (the band stays below, ruling R0's default). Display only, as before (the LIMITS note at the Wings).
-- nbar10 (movable Home fix round 2): the joined bar (placed, or case 4's stock fallback) is clamped to the screen BEFORE the tap pad
-- band test, and that test keeps MARGIN (24 px) as fits() does: a top-left spot the clamp moved right never lands on the band.
-- nbar9 (movable Home fix round 1): the Wings' frames are built in a fight too (a /reload or a login inside combat, or the character
-- key arriving mid-fight, left the opted-in player with no bar for the whole fight: NB.build is display-only, legal in combat); the
-- driver reads the flag at its first tick and then every FLAG_S (0.5 s), not every frame, and does nothing more while it is off.
-- nbar8 (the fix pass on movable Home): a "Combat bar" entry counts as PLACED only when it moves the piece (dx / dy not 0) - a size
-- alone (the editor's size step) keeps the Wings at their auto spot, scaled; (nbar14: its in-fight override - the Wings kept for the WHOLE
-- fight whatever B gave back - is gone: B hands them back in a fight too, the user's 11-23 ruling); a settled frame of the motion does no
-- work (no spot, no string rebuilt per frame).
-- nbar7 THE COMBAT BAR ON THE TOP SCREEN (movable Home phase 3, SPEC.txt section 11; the user's rulings 2026-11-20: D1 opt-in, D7 Wings):
-- with this character's flag on (PadMap m179 ctop, the app's "In fights: Top screen") the Nintendo bar shows in fights as two halves around
-- our HUD at a spot worked out out of combat (NB.fightSolve), frozen in the fight and re-fit only against our own frames; display only.
-- At "THE COMBAT BAR ON THE TOP SCREEN".
-- nbar5 SPLIT SWING TIMERS (the user, 2026-11-16: "Dual weilding needs split swing timers for each weapon"): with a weapon in the off
-- hand (UnitAttackSpeed's 2nd return, the game's own HasOffHandWeapon) hudS.sw is the MAIN hand's swing and hudS.so the OFF hand's,
-- each from its own PLAYER_SWING (type 0 / 1); one hand = one swing as before; Auto Shot unchanged. A haste change (UNIT_ATTACK_SPEED)
-- rescales a running swing; a hand swapped mid-fight (WEAPON_SLOT_CHANGED / PLAYER_EQUIPMENT_CHANGED 16 / 17) restarts its swing at
-- the weapon now held, an off hand left with no weapon drops its swing. Plain reads only. At "SWING-BEGIN".
-- cb12 PET RECALL ONLY (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious"): cb11's Smart pet
-- casts are gone - the tap-to-cast bar, the class wheels and the touch-cast cells cast a harmful spell as the plain spell again (no
-- /petattack text, no WC.padMap.smartPetCast / smartPetCmd, no WC.spResync); exactly cb10's cells. Nothing was ever saved.
-- nbar4 THE 11-16 TEST BUILD MERGE: the macro-GCD nbar3 (PadMap m165) and feat/big-layout's nbar3 (the bar in the layout editor) both kept.
-- nbar3 (PadMap m165; the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when using it"): a
-- player's macro on the In combat layer is drawn as the spell it would cast now (its picture, its cooldown / GCD sweep by that spell's
-- duration object, its tints; an item's macro its picture): refEntry, from PadMap's look (`ms`, WC.padMap.macLook).
-- nbar2 (review of nbar1, issue #195: "exactly what a press casts"): a form's own In-combat spell first in a fight (PadMap m55 formFight);
-- the fight pictures only while Combat controls are on (WC.padMap.combatOn) and on the ROUTER's own switch (WC.tgGrown: the fight or an
-- attack / auto-repeat armed, not given back by B - PadMap's "sw"); commands and bindings on the bare D-pad drawn; the glyphs by the
-- button's own letter (PadMap m119 / m120, the user: "the inspect glyph is Y not X"; the app's rev_* art) in ONE helper Hub shares
-- (WC.padGlyphAtlas), the faces at the ABXY location (swap: Y left, X top, A right, B bottom, as CastView); an atlas this client refuses
-- falls to the next / the letter (WC.prd.atlasOn); ours follows the stock bar's visibility and scale (UI_SCALE_CHANGED /
-- DISPLAY_SIZE_CHANGED, a window taking the pad) and keeps its last spot when a fight hides the centre.
-- nbar3 THE NINTENDO BAR IN THE LAYOUT EDITOR (the user, 2026-11-16:
-- "we need to make a way to basically edit the UI locations on the top screen from our UI menu"): the bar stands at the stock bar's centre and scale as before, PLUS the layout's offset (dx, dy 1080-line
-- pixels) and size (s %) - TapPad pad22 WC.lay.get("nbar"), per character; no entry = the stock spot. NB.lay is the piece Hub's editor
-- gathers (its anchor the bar's centre). The stock bar itself is the game's and is never moved.
-- cb1 (GitHub #43, the tap-to-cast bar): one secure pad row "castbar" (12 spell cells + the Spellbook's pick), the character's own
-- slots (WowCompanionSpellsDB.castBar[name-realm]), a fight's edits queued to its end; documents "castbar" / "castcd". At "THE TAP-TO-CAST BAR".
-- cb2 (1.0.30 code 1454): the row "castbar" only once the character's bar has a spell (bmv4 kept on a full pad); the Spellbook's pick on padtab 39 + 19.
-- cb2b (review, code 1455): a castbar row registered mid-session asks for the quests document again (WC.questsSoon, Quests q59): Home's pad.
-- cb3 (the user, 2026-11-13: "the buttons inside of it are too small ... the bar itself should have 6 slots for abilities ... to assign to
-- the bar, in the bind menu, where there is the L and R tabs, we will add a third tab"): SIX slots (the row: 6 cells + the pick cell 6),
-- an old 12-slot store keeps its first 6 spells; the pick may name a slot (padtab 39 then 20-25, Book b56): that spell goes THERE.
-- cb6 EIGHT SLOTS (the user, 2026-11-13: "only see 6 slots instead of 8 when using both, I think that you misunderstood and kept 6 total
-- slots on both side even with the slide for more."; the pick: "8 total, 4 per side"): the row is 8 cells + the pick cell 8; a 6-slot
-- store keeps its spells as they are (slots 7-8 empty), an old 12-slot one its first 8; slots 7-8 by padtab 39 then 27-28 (Book b57).
-- cb9 ANY CHOOSER KIND (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can
-- assign anything from the 5 tabs"): a slot holds a spell, an item, a mount or a command ({ k, id / key } per slot, an old number = a
-- spell, migrated at the login), cast by our own cell (spell / item / a one-line macrotext on OUR button); the Controller room's Cast
-- bar tab edits it (CB.put / CB.clear / CB.move, PadTabCtl p53). At "cb9 ANY CHOOSER KIND".
-- cb13 A PLAYER'S MACRO ON THE BAR (GitHub #553, a player: "I cannot assign macros to the bottom screen cast bar"): a slot holds one of
-- the player's own saved macros, BY NAME ({ k = "macro", n }), put there from the Macros room's Bind box (Book b69: its Cast bar tab,
-- WC.castBarMacro); the cell is our own button with the macro's own text read live (type macro, macrotext: PadMap m163's way, no
-- saved-macro attribute), re-armed on UPDATE_MACROS out of combat; a gone macro = no cell (`miss`). Nothing of the player's written.
-- gws2 (issue #306, 1.0.32: the pet wheels' stick "dont respond ... or require bashing B"; the user's pick 2026-11-16: "if the game's own
-- pet/spell flyout ... is still shown ~0.5 s after our class wheel lets go and no room holds the pad, make it visible (alpha 1) and close
-- it once more the safe way"): a game wheel WE drew at alpha 0 that outlives the chord is drawn again and shut once more by our secure
-- cell (the app's tap, document "gamewheel"). At "b-game-wheel-shut2".
-- pa1 THE PET'S AUTOCAST ON THE CLASS WHEEL (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities
-- are active like growl, and a way to turn it off from those radials"): a pet spell's entry on the right class radial (hud.ca.r) also
-- says whether it MAY cast itself (`aa`, GetPetActionInfo's autoCastAllowed) beside `auto` (it does), both read through S() now; the
-- app draws the game's autocast look (corners; the marching gold border while on) and X on the pointed spell taps its classr autocast
-- cell (16-23, unchanged: the game's own /petautocasttoggle on our button), as a long press does.
-- The CAST room's data. Two feeds live here:
--
--  1. LEGACY keyboard-slot rows (`slots`, slots 1-12 + their ACTIONBUTTONn keys). Unchanged; the app
--     falls back to them until a `hud` arrives.
--  2. The Controller UI replica (spec "Cast room = Controller UI replica v1"): what WoW: Forever's
--     gamepad HUD (GamepadMainActionBarFrame) shows on each layer of the CURRENT page, read from
--     Blizzard's own frames READ-ONLY, so the bottom screen can replace the top-screen HUD.
--       actionbar.hud   LAYOUT, slow-changing. Built inside collectActionBar(), so it rides every
--                       Core.lua full snapshot and Core dedupes it. NO fast state in here: nothing
--                       that follows the target / soft target / auras (see LIVE). Our own layout
--                       snapshots are capped at one per LAYOUT_WINDOW (trailing edge kept).
--       actionbar.hudS  STATE (usable/mana/range/cooldown flags, and F = the live look of the
--                       target-driven scripted buttons). Sent by THIS file in its own small full
--                       doc, diffed, at most once per 0.5 s (trailing edge kept).
--
-- MEASURED on this build (probe v9, in and out of combat):
--   ALWAYS PLAIN:  GetActionInfo -> "spell"/"item" · GetActionTexture -> fileID
--                  IsUsableAction -> boolean · IsActionInRange -> boolean/nil
--   SECRET IN COMBAT (plain out of combat):
--                  GetActionCooldown · GetActionCharges
--                  (C_Secrets.ShouldActionCooldownBeSecret flips false -> true on entering combat)
-- From Blizzard's API docs for this build: C_ActionBar.GetActionCooldown(slot) returns a TABLE whose
-- isActive / isOnGCD / isEnabled are NeverSecret; startTime / duration are secret when cooldowns are
-- restricted. So the on/off cooldown flag survives combat and the sweep numbers do not.
--
-- SECRECY DISCIPLINE: every value on the wire came out of S()/SN() or is a literal. Booleans derived
-- from API values are compared AFTER S() (`S(...) == true`), never tested raw: a secret boolean would
-- poison the line. Multi-returns use pack() below, never Safety's CALL, whose unpack(r, 2) stops at
-- #r and truncates a return list with a nil hole (GetBindingKey(cmd, true) can produce one).
--
-- TAINT DISCIPLINE (the pad casts THROUGH these frames; see the hide-security findings):
--   on Blizzard frames/mixins we only READ fields, call read-only getters, SetAlpha, HookScript and
--   hooksecurefunc. We never assign a field, never Show/Hide/SetParent/EnableMouse, never call a
--   Blizzard method that changes state, never SetCVar. Every method call is guarded (it may not exist).

local ADDON = (...) or "WowCompanion"
local WC = _G.WowCompanion
local S, SN, CALL, oracle = WC.S, WC.SN, WC.CALL, WC.oracle

local NUM_SLOTS = 12          -- the primary bar; page 1 only for v1

-- Slot -> the binding name WoW uses, so we can ask what key the player has bound.
local function bindingFor(slot)
    return "ACTIONBUTTON" .. slot
end

local function slotInfo(slot)
    local ok, has = CALL(HasAction, slot)
    if not ok or not has then return nil end

    local row = {
        slot = slot,
        kind = S(GetActionInfo, slot),        -- "spell" | "item" | "macro" | ...
        icon = SN(GetActionTexture, slot),    -- texture fileID; art still lives in CASC
        usable = S(IsUsableAction, slot),
        -- IsActionInRange returns nil when there is NO TARGET, which is not the same as
        -- "out of range". Keep them distinct so the UI can grey a tile for one and not the other.
        range = S(IsActionInRange, slot),
        key = S(GetBindingKey, bindingFor(slot)),
    }

    -- name: resolve through the right namespace for the action's kind
    local _, kind, id = CALL(GetActionInfo, slot)
    if kind == "spell" and id then
        local okn, info = CALL(function() return C_Spell.GetSpellInfo(id) end)
        if okn and type(info) == "table" then
            row.name = S(function() return info.name end)
        end
        row.id = SN(function() return id end)
    elseif kind == "item" and id then
        local okn, nm = CALL(function() return C_Item.GetItemNameByID(id) end)
        if okn then row.name = S(function() return nm end) end
        row.id = SN(function() return id end)
    end

    -- cooldown: guarded by its own oracle, because this flips to secret in combat.
    -- Asking first means we send the SECRET sentinel deliberately rather than discovering a refusal later.
    local cdSecret = oracle("ShouldActionCooldownBeSecret", slot)
    if cdSecret then
        row.cd = WC.SECRET
        row.charges = WC.SECRET
    else
        local okc, start, dur = CALL(GetActionCooldown, slot)
        if okc then
            row.cdStart = SN(function() return start end)
            row.cdDur = SN(function() return dur end)
        end
        row.charges = SN(GetActionCharges, slot)
    end

    return row
end

---------------------------------------------------------------------------------------------------
-- Controller UI replica: small helpers
---------------------------------------------------------------------------------------------------

local SENTINEL = { [WC.SECRET] = true, [WC.ABSENT] = true, [WC.THREW] = true }

-- Every return, nil holes included (select('#') counts them; {...} keeps them positionally).
local function pack(...) return { n = select("#", ...), ... } end

-- pcall that keeps ALL returns: r[1] = ok, r[2..r.n] = the function's returns.
local function PCALL(fn, ...)
    if type(fn) ~= "function" then return { n = 1, false } end
    return pack(pcall(fn, ...))
end

-- A value already in hand, made wire-safe: the plain value or a sentinel.
local function SV(v) return S(function() return v end) end

-- A usable string out of S(): non-empty and not a sentinel.
local function realStr(v)
    if type(v) == "string" and v ~= "" and not SENTINEL[v] then return v end
    return nil
end

local function num(v)
    if type(v) == "number" then return v end
    return nil
end

local function bit01(b)
    if b then return 1 end
    return 0
end

-- m75 (Spells' PadMap; the user: "Some spells on my bar are still behaving weird in combat, not showing when I don't have enough mana"):
-- the game's own "not enough mana" can read SECRET in a fight; then the mana estimate (WC.vitals: plain or Smart Y's model) against
-- the spell's mana cost decides. -> true / false, or nil (no answer)
local function manaShort(id)
    if type(id) ~= "number" or type(WC.vitals) ~= "function" then return nil end
    local okv, v = pcall(WC.vitals)
    if not okv or type(v) ~= "table" or type(v.mp) ~= "number" or v.mpSrc == "none" then return nil end
    local okc, costs = pcall(function() return C_Spell.GetSpellPowerCost(id) end)
    if not okc or type(costs) ~= "table" then return nil end
    for _, c in ipairs(costs) do
        local okt, ty = pcall(function() return c.type end)
        local okn, cost = pcall(function() return c.cost end)
        if okt and ty == 0 and okn and type(cost) == "number" and WC.isPlain(cost) then return cost > v.mp end
    end
    return nil
end
-- the game's usable / not-enough-mana pair, each plain or not: a secret "usable" counts as usable, a secret mana flag asks [manaShort]
local function usableMana(o, u, m, id)
    if u == true or u == false then o.u = bit01(u) else o.u = bit01(u == WC.SECRET) end      -- nil / absent: unusable, as before
    if m == true or m == false then o.m = bit01(m)
    elseif m == WC.SECRET or m == nil then o.m = bit01(manaShort(id) == true)
    else o.m = 0 end
end

-- Raw read of a field (frame references only; NEVER put the result on the wire unsanitised).
local function field(obj, key)
    if obj == nil then return nil end
    local ok, v = pcall(function() return obj[key] end)
    if ok then return v end
    return nil
end

-- A read-only method call through S(): never throws, returns a plain value or a sentinel.
local function MS(obj, method, ...)
    if obj == nil then return WC.ABSENT end
    local args = pack(...)
    return S(function() return obj[method](obj, unpack(args, 1, args.n)) end)
end

-- Resolve an API function at CALL time (namespaces may load late or not exist on this build).
local function api(ns, name)
    local t = _G[ns]
    if type(t) ~= "table" then return nil end
    local fn = t[name]
    if type(fn) == "function" then return fn end
    return nil
end

-- C_ActionBar.<name>, falling back to the old global of the same name.
local function A(name)
    local fn = api("C_ActionBar", name)
    if fn then return fn end
    fn = _G[name]
    if type(fn) == "function" then return fn end
    return nil
end

-- GetActionInfo is a global on this build (actionbutton.lua calls it bare).
local function actionInfoFn()
    local fn = _G.GetActionInfo
    if type(fn) == "function" then return fn end
    return api("C_ActionBar", "GetActionInfo")
end

-- Constants.GamepadActionBarConstants.<name>, with the value the extracted source implies.
local function K(name, default)
    local C = field(_G.Constants, "GamepadActionBarConstants")
    return num(S(function() return C[name] end)) or default
end

local function mainFrame() return _G.GamepadMainActionBarFrame end
local function pageUnit() return field(mainFrame(), "PageUnit") end

local function currentPage(pu)
    if pu == nil then return nil end
    return num(MS(pu, "GetCurrentPage"))
end

local function setAlpha(frame, a)
    local fn = field(frame, "SetAlpha")
    if type(fn) == "function" then return (pcall(fn, frame, a)) end
    return false
end

local function say(s)
    if DEFAULT_CHAT_FRAME then
        pcall(DEFAULT_CHAT_FRAME.AddMessage, DEFAULT_CHAT_FRAME, "|cffffd100WowCompanion|r " .. s)
    end
end

WC.hudHidden = false    -- OUR alpha-hide flag (never stored on a Blizzard frame)
WC.hudErrors = 0

local function noteError(msg)
    WC.hudErrors = WC.hudErrors + 1
    WC.hudLastError = msg        -- local diagnostics only; never put on the wire
end

---------------------------------------------------------------------------------------------------
-- Layers: which bar the pad shows for each layer, resolved read-only
---------------------------------------------------------------------------------------------------

local LAYERS = { "n", "lt", "rt", "lr", "fr", "ho", "sc" }
local STATE_LAYERS = { "n", "lt", "rt", "lr" }
local BASE_BAR = {
    lt = "leftBar", rt = "rightBar", lr = "bottomBar",
    fr = "friendlyTargetingBar", ho = "hostileTargetingBar", sc = "shortcutsBar",
}
local STATIC = { fr = true, ho = true, sc = true }
-- Top bar positions 5-8 are RESERVED scripted buttons (mainactionbarframe.lua SetupNonbindableActions):
-- Right.ActionButton1 Interact, 2 Inspect, 3 Back, 4 Jump.
local FX = { [5] = "interact", [6] = "inspect", [7] = "back", [8] = "jump" }
-- LIVE positions: scripted buttons whose LOOK follows the target, the soft target or the player's
-- auras, per Blizzard's source:
--   n5  Interact icon      UpdateInteractIcons on PLAYER_TARGET / SOFT_INTERACT / SOFT_ENEMY_CHANGED
--   n6  Inspect atlas      crosshair_inspect_32 / crosshair_unableinspect_32 on PLAYER_TARGET_CHANGED
--                          (mainactionbarframe.lua UpdateInspectIcon; the marker sheet while LB/RB held)
--   fr6/ho6 raid marker    enabled = UnitExists("target") (targetactionbars/shared.lua UpdateState)
--   fr7/ho7 assist         targettarget portrait + enabled (Shared.RefreshAssistButton)
--   sc6 buffs              enabled only with an active aura (shortcutsactionbar.lua RefreshBuffsButton)
-- The LAYOUT carries them as fixed buttons with e=true and no live icon ("e" = enabled is live,
-- "i" = the icon is live); their live look rides the STATE as hudS.F["<layer><p>"] = {e, i}. Otherwise
-- every tab-target would change the layout, and a layout change costs a full Core snapshot + a flush.
local LIVE = {
    n = { [5] = "ei", [6] = "ei" },
    fr = { [6] = "e", [7] = "ei" },
    ho = { [6] = "e", [7] = "ei" },
    sc = { [6] = "e" },
}

-- bar.actionButtons[1..8] = Left.ActionButton1-4 (D-pad L/U/R/D) then Right.ActionButton1-4
-- (face left/top/right/bottom) -- actionbar.lua InitActionButtons. Index = pad position.
local function barButtons(bar)
    local out = {}
    if bar == nil then return out end
    local list = field(bar, "actionButtons")
    for p = 1, 8 do
        local b = nil
        if type(list) == "table" then b = field(list, p) end
        if b == nil then
            local grp = field(bar, (p <= 4) and "Left" or "Right")
            b = field(grp, "ActionButton" .. ((p <= 4) and p or (p - 4)))
        end
        out[p] = b
    end
    return out
end

local function spellIdOf(d)
    if d.k == "spell" or (d.k == "macro" and d.sub == "spell") then return d.id end
    return nil
end

-- Internal descriptor of one button. Holds only sanitised values (+ the frame reference).
-- mode: "act" (action button), "pet" (possess bar), "static" (targeting / shortcuts bars),
--       "fx" (reserved top-bar face buttons).
local function describe(btn, p, mode)
    local d = { btn = btn, p = p, s = 0, k = "", e = false }
    if btn == nil then return d end
    d.e = MS(btn, "IsEnabled") == true
    if mode == "fx" then
        d.k, d.fx = "fixed", FX[p]
        return d
    elseif mode == "static" then
        -- scripted buttons; a disabled one (solo friendly D-pad, no pet...) is an empty slot
        if d.e then d.k = "fixed" end
        return d
    elseif mode == "pet" then
        local id = num(MS(btn, "GetID"))
        d.s, d.pet = id or 0, true
        if id and id > 0 then
            local r = PCALL(_G.GetPetActionInfo, id)
            if r[1] and realStr(SV(r[2])) then d.k = "pet" end
        end
        return d
    end
    -- .action is the slot the button actually fires (SecureActionButton CalculateAction);
    -- GetID() is the storage slot it was pointed at. Prefer .action (see data-feasibility F02).
    local s = num(S(function() return btn.action end))
    if not s then s = num(MS(btn, "GetID")) end
    d.s = s or 0
    if not s or s <= 0 then return d end
    if S(A("HasAction"), s) == false then return d end
    local r = PCALL(actionInfoFn(), s)
    if not r[1] then return d end
    local kind = realStr(SV(r[2]))
    if not kind then return d end
    d.k = kind
    d.id = num(SV(r[3]))
    d.sub = realStr(SV(r[4]))
    return d
end

local function emptyLayer()
    local d = {}
    for p = 1, 8 do d[p] = { p = p, s = 0, k = "", e = false } end
    return { d = d }
end

-- Mirrors GamepadActionBarPageUnitMixin:ActionBarModKeyDownStateCheck (pageunit.lua) READ-ONLY:
-- the base bar per modifier (none = topBar, or possessBar on the special page; LT = leftBar;
-- RT = rightBar; LT+RT = bottomBar), then the first override bar in pageUnit.overrideBars order
-- (possess, stance) whose IsBarActivelyOverridingActionBar(base) is true replaces it. The
-- targeting / shortcuts bars also sit in overrideBars, but here they are their own layers
-- (fr / ho / sc), picked on the app from LB / RB.
local function resolveAll(pu)
    local out = {}
    for _, key in ipairs(LAYERS) do out[key] = emptyLayer() end
    local bars = field(pu, "actionBars")
    if bars == nil then return out end
    local possess, stance, top = field(bars, "possessBar"), field(bars, "stanceBar"), field(bars, "topBar")
    local page = currentPage(pu)
    local special = K("GAMEPAD_ACTION_BAR_PAGE_UNIT_SPECIAL_PAGE_INDEX", 4)

    local function resolve(base)
        if base == nil then return nil, nil end
        if possess ~= nil and MS(possess, "IsBarActivelyOverridingActionBar", base) == true then
            return possess, "possess"
        end
        if stance ~= nil and MS(stance, "IsBarActivelyOverridingActionBar", base) == true then
            return stance, "stance"
        end
        return base, nil
    end

    for _, key in ipairs(LAYERS) do
        local bar, ov = nil, nil
        if key == "n" then
            local base = top
            if page ~= nil and page == special then base = possess end
            bar, ov = resolve(base)
        elseif STATIC[key] then
            bar = field(bars, BASE_BAR[key])
        else
            bar, ov = resolve(field(bars, BASE_BAR[key]))
        end
        if bar ~= nil then
            local btns = barButtons(bar)
            local d = {}
            for p = 1, 8 do
                local mode = "act"
                if STATIC[key] then
                    mode = "static"
                elseif possess ~= nil and bar == possess then
                    mode = "pet"
                elseif top ~= nil and bar == top and p >= 5 then
                    mode = "fx"
                end
                local dd = describe(btns[p], p, mode)
                local lv = LIVE[key] and LIVE[key][p]
                if lv and dd.btn ~= nil and (mode == "fx" or mode == "static") then
                    dd.live = lv                  -- structural in the layout; live look in hudS.F
                    dd.k, dd.e = "fixed", true
                end
                d[p] = dd
            end
            out[key] = { d = d, ov = ov }
        end
    end
    return out
end

-- nbar12 (the review, 11-22): the plain top bar's OWN fixed button at [p] (5-8: Interact / Inspect / Back / Jump) as resolveAll describes
-- it, whatever bar overrides the base layer now (a form's stance bar, a vehicle's possess bar, the special page): Party mode's B (Back)
-- and its pre-cfg Y (Inspect) are these on every layer. nil past the top bar's four or without one. Reads only
local function topFixed(pu, p)
    if not FX[p] then return nil end
    local top = field(field(pu, "actionBars"), "topBar")
    if top == nil then return nil end
    local d = describe(barButtons(top)[p], p, "fx")
    local lv = LIVE.n[p]
    if lv and d.btn ~= nil then
        d.live = lv
        d.k, d.e = "fixed", true
    end
    return d
end

---------------------------------------------------------------------------------------------------
-- LAYOUT (actionbar.hud)
---------------------------------------------------------------------------------------------------

-- F12 = map session Reload; never bind a key that has a character. GameNative delivers a numpad key
-- as its CHARACTER (NUMPAD_DIVIDE arrived as "/"), so a numpad binding never fires and the character
-- can land on a default binding instead ("-" is ACTIONBUTTON11). F-keys arrive as themselves.
local KEY_HIDE, KEY_SHOW = "F10", "F11"
local keysBound = false

local function texVal(t)
    if type(t) == "number" then return t end
    t = realStr(t)
    if t then return "tex:" .. t end
    return nil
end

-- The texture a scripted button is CURRENTLY showing, read-only: SpecialActionIcon (atlas first,
-- then texture) while it is shown, else the ordinary icon.
local function iconOf(btn)
    local sai = field(btn, "SpecialActionIcon")
    if sai ~= nil and MS(sai, "IsShown") == true then
        local atlas = realStr(MS(sai, "GetAtlas"))
        if atlas then return "atlas:" .. atlas end
        local t = texVal(MS(sai, "GetTexture"))
        if t then return t end
    end
    local ic = field(btn, "icon")
    if ic ~= nil then return texVal(MS(ic, "GetTexture")) end
    return nil
end

local function chargesOf(s)
    local ok, t = CALL(api("C_ActionBar", "GetActionCharges"), s)
    if ok and type(t) == "table" then return t end
    return nil
end

local function cooldownOf(s)
    local ok, t = CALL(api("C_ActionBar", "GetActionCooldown"), s)
    if ok and type(t) == "table" then return t end
    return nil
end

local function tfield(t, k) return S(function() return t[k] end) end

local function actionName(d)
    local id = d.id
    if d.k == "spell" and id then
        local n = realStr(S(api("C_Spell", "GetSpellName"), id))
        if n then return n end
        local ok, info = CALL(api("C_Spell", "GetSpellInfo"), id)
        if ok and type(info) == "table" then return realStr(tfield(info, "name")) end
        return nil
    elseif d.k == "item" and id then
        return realStr(S(api("C_Item", "GetItemNameByID"), id))
    elseif d.k == "flyout" and id then
        return realStr(S(_G.GetFlyoutInfo, id))
    end
    return realStr(S(A("GetActionText"), d.s))      -- macros (and anything else with a label)
end

-- b-cast-bar-late: a spell's cast time in ms (0 = instant), for the app's predictive cast bar; nil when the game says nothing
local function castMs(sid)
    if not sid then return nil end
    local ok, si = CALL(function() return C_Spell.GetSpellInfo(sid) end)
    if not ok or type(si) ~= "table" then return nil end
    local ct = num(tfield(si, "castTime"))
    return ct and ct >= 0 and math.floor(ct + 0.5) or nil
end

local function layoutButton(d)
    local b = { p = d.p, f = "", s = d.s or 0, k = d.k or "", e = d.e == true }
    local btn = d.btn
    if btn == nil then return b end
    b.f = realStr(MS(btn, "GetName")) or ""
    b.fx = d.fx
    if b.k == "fixed" then
        if not (d.live and d.live:find("i", 1, true)) then b.i = iconOf(btn) end   -- live icons: hudS.F
        return b
    elseif b.k == "" then
        return b
    elseif b.k == "pet" then
        -- GetPetActionInfo: name, texture, isToken, isActive, autoCastAllowed, autoCastEnabled,
        -- spellID, checksRange, inRange (possessbar.lua / petactionflyout.lua)
        local r = PCALL(_G.GetPetActionInfo, d.s)
        if r[1] then
            local name, tex = realStr(SV(r[2])), SV(r[3])
            if type(WC.petTok) == "table" and WC.petTok.isToken(SV(r[4]), name) then   -- token: both are keys into _G (b-pet-tokens)
                b.n, b.i, b.id = WC.petTok.name(name), WC.petTok.icon(tex) or texVal(tex), nil
            else
                b.n, b.i, b.id = name, texVal(tex), num(SV(r[8]))
            end
        end
        return b
    end
    b.id = d.id
    b.i = texVal(S(A("GetActionTexture"), d.s))
    b.n = actionName(d)
    b.rg = S(A("HasRangeRequirements"), d.s) == true
    local ch = chargesOf(d.s)
    if ch then
        local mc = num(tfield(ch, "maxCharges"))             -- NeverSecret
        if mc and mc > 1 then b.mc = mc end
    end
    local sid = spellIdOf(d)
    if sid then b.cs = num(S(api("C_Secrets", "GetSpellCooldownSecrecy"), sid)); b.ct = castMs(sid) end   -- b-cast-bar-late: cast ms
    return b
end

local function readCV(name)
    local fn = api("C_CVar", "GetCVarBool") or _G.GetCVarBool
    return S(fn, name) == true
end
-- f-class-radial: the two bar placements, read only (the game's GamepadStanceBarOverride / GamepadPossessBarOverride: 1 = none / the
-- special page, 2-4 page 1 Left / Right / Bottom, 5-12 pages 2-3 Top / Left / Right / Bottom), with the game's own words
local BAR_WORDS = { [2] = "GAMEPAD_BAR_PAGE1_LEFT", [3] = "GAMEPAD_BAR_PAGE1_RIGHT", [4] = "GAMEPAD_BAR_PAGE1_BOTTOM",
    [5] = "GAMEPAD_BAR_PAGE2_TOP", [6] = "GAMEPAD_BAR_PAGE2_LEFT", [7] = "GAMEPAD_BAR_PAGE2_RIGHT", [8] = "GAMEPAD_BAR_PAGE2_BOTTOM",
    [9] = "GAMEPAD_BAR_PAGE3_TOP", [10] = "GAMEPAD_BAR_PAGE3_LEFT", [11] = "GAMEPAD_BAR_PAGE3_RIGHT", [12] = "GAMEPAD_BAR_PAGE3_BOTTOM" }
local function barPlacement()
    local fn = api("C_CVar", "GetCVar") or _G.GetCVar
    local function one(cv, first, title)
        local v = num(tonumber(S(fn, cv) or ""))
        if not v then return nil end
        local word = realStr(rawget(_G, v == 1 and first or (BAR_WORDS[v] or "")))
        return { v = v, n = word, t = realStr(rawget(_G, title)) }
    end
    return { st = one("GamepadStanceBarOverride", "GAMEPAD_STANCE_BAR_NONE", "GAMEPAD_STANCE_BAR_OVERRIDE"),
             ps = one("GamepadPossessBarOverride", "GAMEPAD_POSSESS_BAR_SPECIAL_PAGE", "GAMEPAD_POSSESS_BAR_OVERRIDE") }
end

-- Pages 1..3 that hold any action in a bindable slot (the page chips).
local function pagesWithActions()
    local out = { false, false, false }
    local util = _G.GamepadActionBarBindingUtil
    local slotFn = field(util, "GetGamepadStorageSlotIndexFromPageAndPageUnitSlotID")
    if type(slotFn) ~= "function" then slotFn = nil end
    local first = SN(api("C_GamepadUI", "GetFirstGamepadActionStorageSlotIndex"))
    local perPage = K("NUM_PAGEABLE_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT_STANDARD_PAGE", 32)
    local reserved = K("NUM_RESERVED_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT", 4)
    local has = A("HasAction")
    for page = 1, 3 do
        for id = 1, perPage do
            if id < 5 or id >= 5 + reserved then
                local slot = slotFn and num(S(slotFn, page, id)) or nil
                if not slot and first then
                    -- actionbindingutil.lua GetGamepadStorageSlotIndexFromPageAndPageUnitSlotID
                    slot = first + perPage * (page - 1) + (id - 1) - reserved * (page - 1)
                    if id >= 5 then slot = slot - reserved end
                end
                if slot and S(has, slot) == true then
                    out[page] = true
                    break
                end
            end
        end
    end
    return out
end

---------------------------------------------------------------------------------------------------
-- CLASS ACTIONS (user ruling 2026-09-28: cover class-only things, hide them from the rest). Blizzard's
-- camelot/*.lua: LB+LT = PageUnit.LeftClassAction, RB+RT = RightClassAction, both opening a radial.
--   DRUID  l = flyout 262   PALADIN l = flyout 270   WARRIOR r = flyout 269   (classspellflyout.lua)
--   HUNTER / WARLOCK  l = pet COMMANDS (token pet actions, petactionflyout.lua)
--                     r = pet SPELLS (non-token pet actions with a spell id, petspellflyout.lua)
-- Every other class: hud.ca is absent. Contents change rarely (pet summoned, spell learned): layout.
---------------------------------------------------------------------------------------------------
local CLASS_FLYOUT = { DRUID = { 262, "l" }, PALADIN = { 270, "l" }, WARRIOR = { 269, "r" } }

local function iconOfPath(p)
    p = realStr(p)
    if not p then return nil end
    local ok, fid = CALL(GetFileIDFromPath, p)
    fid = ok and num(fid) or nil
    return fid or ("tex:" .. p)
end

local function flyoutEntries(id)
    local ok, _, _, numSlots = CALL(GetFlyoutInfo, id)
    local list = {}
    -- f-chord-icons: the form / stance / aura on now (the game's shapeshift bar), so the app can show ITS icon on the chord's buttons
    local on = {}
    local okn, nf = CALL(GetNumShapeshiftForms)
    for f = 1, (okn and num(nf) or 0) do
        local fr = pack(CALL(GetShapeshiftFormInfo, f))
        if fr[1] and fr[3] == true and num(fr[5]) then on[num(fr[5])] = true end
    end
    numSlots = ok and num(numSlots) or 0
    for i = 1, numSlots do
        local r = pack(CALL(GetFlyoutSlotInfo, id, i))
        local spellID, known, name = num(r[2]), r[4] == true, realStr(r[5])
        if r[1] and spellID and known and #list < 8 then
            local okt, tex = CALL(function() return C_Spell.GetSpellTexture(spellID) end)
            -- `p`: the radial's place (1 = top, clockwise), the known spells in the flyout's order as the game lays them
            list[#list + 1] = { k = "spell", id = spellID, n = name, i = okt and num(tex) or nil, e = true, p = #list + 1,
                                act = on[spellID] and 1 or nil }
        end
    end
    return list
end
-- f-class-radial: the game's pet COMMAND radial keeps fixed places (camelot/petclassflyouts.xml): Attack 1, Follow 2, Move To 3,
-- (4 left empty on purpose), Passive 5, Defensive 6, Assist 7; any other command (Stay, Aggressive) is not on it
local PET_CMD_PLACE = { PET_ACTION_ATTACK = 1, PET_ACTION_FOLLOW = 2, PET_ACTION_MOVE_TO = 3, PET_MODE_PASSIVE = 5,
                        PET_MODE_DEFENSIVE = 6, PET_MODE_DEFENSIVEASSIST = 6, PET_MODE_ASSIST = 7 }
-- b-pet-tokens (the user's hunter, 2026-11-10: "The class bars for both triggers are both blank ... the right one has lit circles with
-- like syntax"; the radial document: every command came as a pet SPELL named "PET_ACTION_ATTACK", icon "tex:PET_ATTACK_TEXTURE"):
-- this client does not answer GetPetActionInfo's isToken as true, so a command is known by its NAME too - a PET_ACTION_ / PET_MODE_
-- key. Its icon: the game's texture global (blizzard_actionbar/shared/petactionbar.lua), as a file ID from the listfile (the class
-- radial draws file IDs only), its name the game's string for the key
local PET_TEX_FID = { PET_ATTACK_TEXTURE = 132152, PET_FOLLOW_TEXTURE = 132328, PET_MOVE_TO_TEXTURE = 457329,
                      PET_PASSIVE_TEXTURE = 132311, PET_DEFENSIVE_TEXTURE = 132110, PET_DEFENSIVEASSIST_TEXTURE = 132110,
                      PET_AGGRESSIVE_TEXTURE = 132277, PET_ASSIST_TEXTURE = 524348, PET_WAIT_TEXTURE = 136106,
                      PET_DISMISS_TEXTURE = 136222 }
local PET_TOK_NAME = { PET_ACTION_ATTACK = "Attack", PET_ACTION_FOLLOW = "Follow", PET_ACTION_MOVE_TO = "Move To",
                       PET_ACTION_WAIT = "Stay", PET_ACTION_DISMISS = "Dismiss", PET_MODE_PASSIVE = "Passive",
                       PET_MODE_DEFENSIVE = "Defensive", PET_MODE_DEFENSIVEASSIST = "Defensive", PET_MODE_AGGRESSIVE = "Aggressive",
                       PET_MODE_ASSIST = "Assist" }
local function petIsToken(flag, name)
    if flag == true then return true end
    local n = realStr(name)
    return n ~= nil and (n:find("^PET_ACTION_") ~= nil or n:find("^PET_MODE_") ~= nil)
end
local function petTokName(name)
    local n = realStr(name)
    if not n then return nil end
    return realStr(S(function() return _G[n] end)) or PET_TOK_NAME[n] or n
end
local function petTokIcon(tex)
    local k = realStr(tex)
    if not k then return nil end
    if PET_TEX_FID[k] then return PET_TEX_FID[k] end
    local path = realStr(S(function() return _G[k] end))
    return path and iconOfPath(path) or nil
end
WC.petTok = { isToken = petIsToken, name = petTokName, icon = petTokIcon }

local function petEntries(tokens)
    local list = {}
    local n = num(rawget(_G, "NUM_PET_ACTION_SLOTS")) or 10
    for i = 1, n do
        local r = pack(CALL(GetPetActionInfo, i))
        -- name, texture, isToken, isActive, autoCastAllowed, autoCastEnabled, spellID
        local name, tex, active = r[2], r[3], r[5] == true
        local isToken = petIsToken(SV(r[4]), name)       -- b-pet-tokens
        local place = tokens and PET_CMD_PLACE[realStr(name) or ""] or (not tokens and #list < 8 and #list + 1) or nil
        if r[1] and name ~= nil and isToken == tokens and place then
            local e = { k = tokens and "petcmd" or "petspell", slot = i, act = bit01(active), p = place }
            if tokens then
                -- a token's name and texture are GLOBAL STRING NAMES (PET_ACTION_ATTACK -> "Attack")
                e.n = petTokName(name)
                e.i = petTokIcon(tex)
            else
                e.n = realStr(name)
                e.id = num(r[8])
                e.i = num(tex) or iconOfPath(tex)
                e.auto = bit01(SV(r[7]) == true)
                -- pa1: it MAY cast itself (the game's autoCastAllowed): the app draws the game's autocast corners, plain while off
                e.aa = bit01(SV(r[6]) == true)
            end
            list[#list + 1] = e
        end
    end
    return list
end

-- f-class-radial (the user's pick: "Mirror the game's radials"): THE TOUCH PICK. One secure pad row "classr" (24 cells, set OUT of
-- combat; frozen in a fight, as every secure cell): 0-7 the LEFT radial's places 1-8, 8-15 the RIGHT radial's, 16-23 the right
-- radial's pet spells' AUTOCAST toggle (a long-press in the app). A spell is the game's own cast (type spell), a pet command / pet
-- spell the game's pet action (type pet: CastPetAction), autocast in-memory macro text (/petautocasttoggle, never saved). Nothing is
-- saved; the cells hold what the radial shows. Each entry carries its cell (`c`, `ac`) only while the built cells match it.
local CR = { want = {}, frozen = {}, row = nil, sig = nil }
local function crCellOf(side, e) return (side == "l" and 0 or 8) + e.p - 1 end

-- b-game-wheel-shut (the user's hunter, 2026-11-10: "lb+lt is still taking my control away from my right stick", then "I dont want to
-- compromise. do what we need to do so that it works how I want"): the chord that opens OUR class wheel also opens the GAME'S own
-- (blizzard_gamepadactionbars classactionflyout.lua: the class button's OnUpdate clicks itself while shoulder + trigger are down), and
-- that one is a TOGGLE (petactionflyout.lua HandleFlyoutClickOverride: TogglePopup on every press): it stays open after the chord is let
-- go and its binding group (flyoutradial.lua: GAMEPAD_STICK_RIGHT) keeps the right stick until the chord is pressed again. Closing it
-- from add-on code would move the game's protected buttons (blocked in a fight, a taint outside one). Hiding the wheel's frame IS the
-- game's own supported route (flyoutradial.lua: the class button, parented to the wheel while it is open, gets OnHide -> ClosePopup ->
-- the button back where it was, the stick binding off), and a SECURE SNIPPET may hide a protected frame in a fight too. So: one secure
-- handler of ours whose click hides the game's three gamepad wheels, reached by a "click" cell on this row (col GF_COL), which the app
-- taps when its class wheel opens and when it closes. While a class chord is held the game's wheel is also drawn at alpha 0 (a
-- post-hook on its Show: alpha only), so it never shows on the top screen in the moment before the tap lands.
-- GAMEWHEEL-BEGIN (tools/test_game_wheel.py runs this block on its own: it uses only WC's readers, CR and the game's globals)
local GF_COL = 24
local GF_WHEELS = { "GamepadPetActionFlyout", "GamepadPetSpellFlyout", "GamepadSpellFlyout" }
local GF = { btn = nil, refs = 0, hooked = {}, watch = {}, polling = false, n = 0 }
local function gfChordHeld()
    local function down(k) return type(k) == "string" and S(function() return IsKeyDown(k) end) == true end
    local L, LT = rawget(_G, "GAMEPAD_SHOULDER_LEFT") or "PADLSHOULDER", rawget(_G, "GAMEPAD_TRIGGER_LEFT") or "PADLTRIGGER"
    local R, RT = rawget(_G, "GAMEPAD_SHOULDER_RIGHT") or "PADRSHOULDER", rawget(_G, "GAMEPAD_TRIGGER_RIGHT") or "PADRTRIGGER"
    return (down(L) and down(LT)) or (down(R) and down(RT))
end

-- b-game-wheel-shut2 (gws2; issue #306, 1.0.32: the pet wheels' stick "dont respond ... or require bashing B"; the user's pick 2026-11-16:
-- "if the game's own pet/spell flyout ... is still shown ~0.5 s after our class wheel lets go and no room holds the pad, make it visible
-- (alpha 1) and close it once more the safe way"). A game wheel WE drew at alpha 0 (it showed while a class chord was held) and that is
-- still up GF_QUIET_S after the chord is let go, with no room holding the pad (the shared capture's holder: our class wheel's own guest
-- "pad:class" holds too), would keep the right stick unseen (its binding group) until a button press. So it is drawn again (alpha 1,
-- SetAlpha only) and the app is asked ONCE per opening to tap the shut cell again (document "gamewheel": `w` the wheel 1-3, `col` the
-- shut cell only while it is built as the shut). The shut stays the ruled route: our secure snippet's Hide reached by the app's tap (a
-- hardware click; fights too) - no Blizzard open / close call, no pad press faked; if that tap is lost too, the wheel is in sight and the
-- game's own close (any pad button) ends it. A wheel the player opened without a chord (a bar button's flyout) is never watched.
local GWV = "gws2"
local GF_QUIET_S, GF_POLL_S = 0.5, 0.1
local function gfHolder()
    local cap = WC.capture
    if type(cap) ~= "table" or type(cap.state) ~= "function" then return nil end
    local ok, st = pcall(cap.state)
    return ok and type(st) == "table" and st.holder or nil
end
local gfPoll
local function gfPollSoon()
    if GF.polling then return end
    local t = rawget(_G, "C_Timer")
    if type(t) ~= "table" or type(t.After) ~= "function" then return end
    GF.polling = pcall(t.After, GF_POLL_S, function() pcall(gfPoll) end) and true or false
end
gfPoll = function()
    GF.polling = false
    local now = SN(GetTime) or 0
    local more = false
    for w, st in pairs(GF.watch) do
        if S(function() return w:IsShown() end) ~= true then
            GF.watch[w] = nil                                    -- gone (the shut landed, or the game closed it): nothing to do
        else
            if gfChordHeld() or gfHolder() ~= nil then
                st.quiet = nil                                   -- the chord again, or a room / our class wheel holds: not yet
            else
                st.quiet = st.quiet or now
                if now - st.quiet >= GF_QUIET_S then
                    GF.watch[w] = nil                            -- once per opening: only the next Show watches again
                    pcall(w.SetAlpha, w, 1)
                    local cw = CR.want[GF_COL]
                    GF.n = GF.n + 1
                    WC.send(WC.encode({ type = "gamewheel", v = GWV, w = st.i, n = GF.n,
                                        col = (cw and CR.frozen[GF_COL] == cw.sig) and GF_COL or nil,
                                        fight = (S(InCombatLockdown) == true) or nil }))
                    if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
                end
            end
            if GF.watch[w] then more = true end
        end
    end
    if more then gfPollSoon() end
end
local function gfSetup()
    if S(InCombatLockdown) ~= false then return GF.btn end
    if not GF.btn then
        local ok, b = pcall(CreateFrame, "Button", "WowCompanionGameWheelShut", UIParent, "SecureHandlerClickTemplate")
        if not ok or not b then return nil end
        -- no f-u-n-c-t-i-o-n word in the snippet (the secure checker refuses it, even in a comment: PadMap m94)
        b:SetAttribute("_onclick", [=[
            for i = 1, 3 do
                local w = self:GetFrameRef("wheel" .. i)
                if w and w:IsShown() then w:Hide() end
            end
        ]=])
        GF.btn = b
    end
    for i, n in ipairs(GF_WHEELS) do
        local w = rawget(_G, n)
        if type(w) == "table" and GF.refs < 3 and not GF.hooked[n] then
            local setRef = rawget(_G, "SecureHandlerSetFrameRef")
            local okRef = (type(setRef) == "function" and pcall(setRef, GF.btn, "wheel" .. i, w))
                or (type(GF.btn.SetFrameRef) == "function" and pcall(GF.btn.SetFrameRef, GF.btn, "wheel" .. i, w))
            if okRef then GF.refs = GF.refs + 1 end
            GF.hooked[n] = pcall(hooksecurefunc, w, "Show", function(self)
                if WC.classWheelOn and gfChordHeld() then
                    pcall(self.SetAlpha, self, 0)
                    GF.watch[self] = { i = i }                     -- gws2: drawn unseen by us: watched until it goes
                    gfPollSoon()
                else
                    GF.watch[self] = nil                             -- the player's own (a bar button's flyout): never watched
                    pcall(self.SetAlpha, self, 1)
                end
            end)
        end
    end
    return GF.btn
end
WC.gameWheelShut = { col = GF_COL, setup = gfSetup, v = GWV }
-- GAMEWHEEL-END
local function crInit(btn, col)
    local w = CR.want[col]
    btn:SetAttribute("type", w and w.type or nil)
    btn:SetAttribute("spell", w and w.spell or nil)
    btn:SetAttribute("action", w and w.action or nil)
    btn:SetAttribute("macrotext", w and w.macrotext or nil)
    btn:SetAttribute("clickbutton", w and w.clickbutton or nil)
    CR.frozen[col] = w and w.sig or nil
end
local function crClick(col)
    WC.send(WC.encode({ type = "classuse", v = 1, col = col, fight = (S(InCombatLockdown) == true) or nil }))
    if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
end
-- the cells for the radials on show; built again only when they change, out of combat
local function crSync(ca)
    local want, parts = {}, {}
    for _, side in ipairs({ "l", "r" }) do
        local rad = ca and ca[side]
        for _, e in ipairs(rad and rad.e or {}) do
            local col = crCellOf(side, e)
            local w
            if e.k == "spell" and e.id then w = { type = "spell", spell = e.id, sig = "s" .. e.id }
            elseif (e.k == "petcmd" or e.k == "petspell") and e.slot then w = { type = "pet", action = e.slot, sig = "p" .. e.slot } end
            if w then want[col] = w; parts[#parts + 1] = col .. "=" .. w.sig end
            if e.k == "petspell" and e.n and side == "r" then
                local acol = 16 + e.p - 1
                want[acol] = { type = "macro", macrotext = "/petautocasttoggle " .. e.n, sig = "a" .. e.n }
                parts[#parts + 1] = acol .. "=a" .. e.n
            end
        end
    end
    -- b-game-wheel-shut: the cell that hides the game's own wheels (only while a class wheel of ours exists)
    WC.classWheelOn = (ca and (ca.l or ca.r)) and true or false
    local gfb = WC.classWheelOn and gfSetup() or nil
    if gfb then want[GF_COL] = { type = "click", clickbutton = gfb, sig = "gf" .. GF.refs }; parts[#parts + 1] = GF_COL .. "=gf" .. GF.refs end
    local sig = table.concat(parts, ",")
    local pad = WC.pad
    if sig ~= CR.sig and S(InCombatLockdown) == false and type(pad) == "table" and type(pad.secureRow) == "function" then
        CR.want = want
        local ok, row = pcall(pad.secureRow, "classr", 25, crInit, crClick)
        CR.row = (ok and type(row) == "number") and row or nil
        CR.sig = CR.row and sig or nil
        if not CR.row then CR.frozen = {} end
    end
    -- each entry's cells, only where the built cell is what it shows (a fight's change waits for its end)
    for _, side in ipairs({ "l", "r" }) do
        local rad = ca and ca[side]
        for _, e in ipairs(rad and rad.e or {}) do
            local col = crCellOf(side, e)
            if want[col] and CR.frozen[col] == want[col].sig then e.c = col end
            local acol = 16 + e.p - 1
            if e.k == "petspell" and want[acol] and CR.frozen[acol] == want[acol].sig then e.ac = acol end
        end
    end
    if ca and not CR.row then ca.nopad = 1 end
    -- b-game-wheel-shut: the app's tap cell, only while it is built as the shut
    if ca and want[GF_COL] and CR.frozen[GF_COL] == want[GF_COL].sig then ca.gf = GF_COL end
end

-- CASTBAR-BEGIN (cb1; tools/test_cast_bar.py runs this block on its own: it uses only WC's readers and the game's globals)
-- cb1 THE TAP-TO-CAST BAR (GitHub #43, "a dedicated cast bar on the companion (bottom) screen"; E:/wow-build/feature_notes_1113.txt, the
-- recommended picks: on Home above the bottom bar, 12 slots in 2 rows of 6, spells only, a fight's edits queued and the slot dimmed).
-- ONE secure pad row "castbar", 13 cells, next to "classr" and built the same way: cells 0-11 = slots 1-12, each the game's own cast
-- (type spell, the spell's id) on OUR OWN button - the player's bars, macros and bindings are never touched (leave no trace), no game
-- window is opened or closed. Set out of combat only, frozen in a fight as every secure cell. Cell 12 = the Spellbook's "Cast bar" pick
-- (no action, fires on the press): the spell's two taps on the spells row that follow within CB_PICK_S put that spell on the first free
-- slot, or take it off when it is already there (Book b53 hands the spell to WC.castBarSpell).
-- THE STORE is the character's (the per-character ruling): WowCompanionSpellsDB.castBar[name-realm] = { [slot] = spellID }. An edit made
-- in a fight waits in CB.queue until PLAYER_REGEN_ENABLED; the slot it changes is sent dimmed (q) and with no cell meanwhile.
-- THE DOCUMENTS: "castbar" (the slots: s, id, i icon, c the cell while it is built to that spell, q dimmed; pick = cell 12) on every
-- change; "castcd" (facecd's shape: k = { [slot] = { d, l, g, e } }) for the running cooldowns. The cooldown reads ONLY what the game
-- leaves plain: C_Spell.GetSpellCooldown's isActive / isOnGCD (never secret), inside SPELL_UPDATE_COOLDOWN (the one time isOnGCD is
-- trusted); its length only when it reads plainly (out of a fight, then learned), else the learned one, else 1.5 s for the GCD. A secret
-- value is never compared, indexed or kept (S / SN answer a sentinel / nil for it).
-- cb2 THE LAZY ROW (1.0.30 code 1454): TapPad's 56 rows are over-subscribed, and cb1's row (registered at the login, even empty) pushed
-- the 4th bag's drag row bmv4 off the pad for a player with every bag and the reagent bag. So the row "castbar" is registered only
-- once this character's bar has a spell (the login with stored slots, or the first edit, out of combat); an empty bar holds no row,
-- and the row allocation is cb1's predecessor's. TapPad has no way to give a row back, so a bar emptied later keeps its (empty) row
-- until the next /reload or login. THE SPELLBOOK'S PICK no longer needs the row: Book b55 takes it on the padtab row, Smart Range's
-- one-shot pick (padtab 39) then code 19 (WC.castBarPick); the document says so (pp = { 39, 19 }). The row's own pick cell stays.
-- cb3 SIX SLOTS (the user, 2026-11-13: "the buttons inside of it are too small, so I want to propose this- for options to turn it on,
-- left right or both ... the bar itself should have 6 slots for abilities"; the pick: 6 abilities in all): cells 0-5 = slots 1-6, cell 6
-- the pick. A store from cb1 / cb2 (12 slots) keeps its first 6 spells, in slot order, on slots 1-6 (cbMigrate, at the login, once).
-- THE SLOT PICK (the Bind box's third tab, Book b56): padtab 39 then 20-25 = WC.castBarPick(1-6); the spell then goes on THAT slot
-- (moved off another slot it was on; the same spell on that slot comes off), the pick without a slot (19) keeps the first-free toggle.
-- cb6 EIGHT SLOTS (the user, 2026-11-13: "only see 6 slots instead of 8 when using both ..."; the pick: "8 total, 4 per side"): cells
-- 0-7 = slots 1-8, cell 8 the pick. A cb3 store (6 slots) needs nothing (slots 7-8 start empty); a cb1 / cb2 store (12) keeps its first
-- 8 spells (cbMigrate). The slot pick: padtab 39 then 20-25 = slots 1-6, then 27-28 = slots 7-8 (26 is the Bind box's tab; Book b57).
-- cb9 ANY CHOOSER KIND ON THE BAR (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where
-- people can assign anything from the 5 tabs"): a slot holds what the Controller room's chooser offers on its five tabs - a spell
-- (Spells, General, Professions), an Extra entry (a command, a mount, a bag item) or a DS command - the game bindings excepted (a key,
-- not a cast). THE STORE: WowCompanionSpellsDB.castBar[name-realm][slot] = { k = "spell" | "item" | "mount" | "command", id = the
-- spell / item / mount id, key = the command's key }; a cb1-cb8 number (a spell id) becomes { k = "spell", id } at the login
-- (cbMigrate), and reads as one before that. THE CELL, our own secure button as the sticks' (PadMap m157), set out of combat only: a
-- spell type = "spell" (its id, as before); an item type = "item", item = "item:<id>" (the Bags row's way); a mount type = "macro",
-- "/cast <its summon spell>" and a command type = "macro", the command's own line (PadMap's list: WC.padMap.castBarCmd) - macrotext on
-- OUR button only, never a saved macro, nothing of the player's touched. THE ROOM'S EDITS (PadTabCtl p53): CB.put(slot, kind, v),
-- CB.clear(slot), CB.move(from, to) (a swap when both hold something); out of combat they go on at once, in a fight they wait in the
-- queue as the Spellbook's toggles always did. The document says each slot's kind (`k`, none = a spell, as before), its name (`n`, not
-- for a spell: the app has the book), an item's count (`ct`, `cons` = 1 for a consumable) and `any` = 1 (this bar takes every kind).
-- cb14 THE IN-COMBAT LAYER (the user, 2026-11-19, the Controller / Tap to cast reorganisation, D10: "per-slot overrides"): a second
-- store of 8, WowCompanionSpellsDB.castBarFight[name-realm] (the same entries as castBar), edited from the Controller room's In combat >
-- Tap to cast and the Bind box's In combat + Tap to cast (CB.put / clear / move / at with the layer "f"). An empty fight slot keeps
-- the out-of-combat thing; a set one replaces it in fights. THE SWITCH IN A FIGHT IS SECURE: the row grows from 9 cells to 17 (slots
-- 0-7, the pick 8, the fight cells 9-16 = fight slot 1-8: CB_N + 1 + CB_N, within TapPad's 40 columns, no new row); every slot cell
-- and every fight cell carries BOTH things as attributes set out of combat ("wc-n-*" the out-of-combat thing, "wc-f-*" the fight
-- thing, armed only while the app's "Show in combat" is on), and a pre-click snippet of OUR OWN header (SecureHandlerWrapScript, the
-- router's way, PadMap m20) copies the fight set onto type / spell / item / macrotext while [combat] holds (SecureCmdOptionParse, read
-- at the press), else the out-of-combat set: no attribute is written from insecure code in a fight, no binding, macro or CVar. A
-- fight cell's own attributes are the fight thing (the app taps cell 8 + i while Home shows a fight and fight slot i is set: the
-- proposal's route; the snippet makes either cell right whichever the app taps). SHOW IN COMBAT (the app's Settings / the room's
-- check box, HomeSettings.castBarCombat, told by Book b70's padtab 39 then 2 / 3, kept in WowCompanionSpellsDB.castBarShow): while
-- it is off the fight set is never armed (the bar is hidden in fights anyway) and a fight-layer edit is refused "cb-hidden"; the
-- fight slots are KEPT, unused, and come back armed when it is on again (D5). The document says `show` = 1 and the fight slots `f`
-- (the same entries as `e`; `c` = the fight cell while it is built).
-- cb15 THE PARTY MODE LAYER (the user, 2026-11-20, the Controller room's Option C "Situations first" with Party mode's tap-to-cast bar):
-- a third store of 8, WowCompanionSpellsDB.castBarParty[name-realm], edited from the room's Party mode page and the Bind box's Party
-- mode situation (CB.put / clear / move / at with the layer "p"). THE RULE, PER SLOT: Party (while Party mode is on) > In combat (in a
-- fight, Show in combat on) > the slot's own; an empty slot falls through. A Party slot's SPELL casts on Party mode's pick (the soft
-- target), or on yourself with no pick; an item, a mount, a command or a macro there is used as normal. DECIDED AT THE PRESS, SECURELY:
-- the row grows to 25 cells (the slots 0-7, the pick 8, the fight cells 9-16, the party cells 17-24: CB_N + 1 + 2 x CB_N, within
-- TapPad's 40); every slot / fight / party cell carries the party thing too ("wc-p-*", armed while the app's "Bar in Party mode" is
-- on) and a frame ref to Party mode's own pad (WowCompanionPartyPad, PadMap m77: its "wc-party" is Party mode on / off and "wc-u" the
-- pick, both written only by Party mode's restricted snippets and its out-of-combat set, in fights too). The pre-click snippet reads
-- them at the press in the restricted environment (GetFrameRef + GetAttribute) and copies the party set with unit = the pick, else
-- the cb14 [combat] rule: no insecure read or write in a fight. BAR IN PARTY MODE (the app's HomeSettings.castBarPartyShow, on by
-- default; Book b71's padtab 39, 38 then 2 / 3, kept in WowCompanionSpellsDB.castBarPShow: false = off, never told = on): off = the
-- party set is never armed and a party-layer edit is refused "cb-phidden"; the party slots are KEPT (the D5 rule). The document says
-- `p` (the party slots, their cells 17-24 while built), `ps` = 1 while Bar in Party mode is on, `pl` = 1 (this add-on has the layer).
do
local CBV = "cb24"     -- cb24 MORE TAP-TO-CAST BARS (feat/more-castbars, issue 653; the user, 2026-12-15: "I want to entertain that user request for multiple tap to cast bars. We would need a setting to turn them on and then menus support for them"; the picks: "Up to 2 simple bars", Y switches bars in the room): bars 2 and 3, 8 slots each, ONE set each (no In combat / Party mode layer of their own), on the SAME secure row "castbar" (no new pad row, ORDER untouched): the row grows from 25 cells to all 40 - bar 2 = cells 25-32, bar 3 = cells 33-39 then cell 8 (the old pick cell, retired: the app never tapped it, the Spellbook's pick is padtab 39 then 19 since cb2; the document's `pick` is gone). Their stores are per character, WowCompanionSpellsDB.castBar2 / castBar3[name-realm][1..8] (the same entries as castBar); the room's edits take the layer 2 / 3 (CB.put / clear / move, queued in a fight and applied at its end as the others), never locked. An extra cell carries its own thing only (wc-n-*, wc-own nil: CB.SWAP casts it as it is, Party mode or not). The document says `xl` = 1 (this add-on has the extra bars) and `x` = { { b = 2, e = ... }, { b = 3, e = ... } } (a bar only while it holds something; each entry as `e`'s, `c` its cell); castcd / castev count GLOBAL slots: 1-8 bar 1, 9-16 bar 2, 17-24 bar 3 (one spell on two bars glows on both); castbarack says `b` = 2 / 3 for those bars (none = bar 1). Whether a bar SHOWS is the app's alone (Home's places); nothing is bound, no macro, no CVar; cb23 WHAT IS SHOWN IS WHAT IS CAST (fix/attack-start-set; the user on 1.0.49: "When I start my attack but don't actually enter combat yet my tap to cast bar shows in combat which is good but casts the out of combat stuff which is bad"): a FIGHT CELL (9-16) casts its own fight thing at every press, in a fight or not - the app taps it only while its bar SHOWS the In-combat set (Home's fight: an auto-attack / auto-repeat armed, the router's switch or the fight word), and cb14's snippet turned that press back into the out-of-combat thing until [combat] (the game's lockdown) held, so the first presses of an attack started before the pull cast the wrong set. The snippet now reads the cell's own layer (`wc-own`, set out of combat with the other attributes): "f" = the fight set always, none (a slot's own cell) = its own set always, [combat] no longer read (the user's pick "Bar decides always": what is cast follows the bar both ways; the bar switches at the fight's start as soon as PLAYER_REGEN_DISABLED reaches the app, nbar11's edge); Party mode keeps cb15's first word. Nothing is written in a fight, no swap is timed on the attack events (no race with PLAYER_REGEN_DISABLED, the fight's end while still swinging or a target's death: the app's own display picks the cell); cb22 / cb21 are the app's CastBarArrange notes, skipped here; cb20 THE RANK THAT CASTS (fix/profession-open; the user on test 1608, 2026-12-07: "my leatherworking button doesnt open my leatherworking at all now"): a slot keeps the spell id it was put with, and on this client a profession's rank REPLACES the one before it (Leatherworking Apprentice 2108 -> Journeyman 3104 -> Expert 3811 -> Artisan 10662): once a higher rank is trained the stored id is no longer known and the cell's type=spell click cast nothing at all, silently (no cast, no error, no castev). Now a stored id the character does NOT know casts the rank its name resolves to now (CB.castId: C_Spell.GetSpellInfo(name), the same name, known); a rank still known is cast as it is (a lower rank kept on purpose stays). The cell's signature carries that id, so SPELLS_CHANGED (a rank trained) builds the cell again at once out of combat (a fight: at its end, as every rebuild); the store is never rewritten (no re-bind needed), the cooldown / castev follow the id that casts; cb19 A SPELL RADIAL ON THE BAR WEARS ITS PICK (PadMap m210, Radial q9): a radial command's slot carries its shown spell (`ms`), and CB.cdSpell gives it (its cooldown, its state); cb18 THE CAST FEEDBACK (the 1545 hunter: Rapid Fire showed no cooldown, no sign of a cast, no low mana): the tooltip's length (CB.tip, out of a fight, prefetched) in castcd's estimate as trigcd's; `castev` (start / ok / fail / cut / stop, the slots cast now); the bar's spells in hudS.fs (WC.castBarStateSpells); a macro slot's `ms`; cb17 EVERY KIND'S COOLDOWN (issues 602 / 630): castcd for a macro's spell, a mount's summon spell and a pet's spell (the pet bar's plain read; its cast landing on the pet's UNIT_SPELLCAST_SUCCEEDED) as for a spell; cb16 NO PARTIAL CHARACTER KEY (the 11-20 hunter, test build 1513: an empty GetRealmName() put castBar / castBarFight / castBarParty under "Name-?"): cbWho() is Safety k6's WC.charKey(), nil until the realm is known; cb15 THE PARTY MODE LAYER (header: castBarParty, 25 cells, the secure Party > In combat > own swap, unit = Party mode's pick, `p` / `ps` / `pl`); cb14 THE IN-COMBAT LAYER (header: castBarFight, 17 cells, the secure [combat] swap, `f` / `show`); cb13 A PLAYER'S MACRO (#553): { k = "macro", n } by name, its own text as our cell's macrotext (Book b69 puts it, WC.castBarMacro); cb12 PET RECALL ONLY (header: cb11's Smart pet casts removed, cb10's cells again); cb10 PET SPELLS (#234, the user: "build it"): a pet's spell on the bar (the Bind box's Cast bar tab, the Controller room's chooser) is cast by its NAME (CastSpellByName, the game's own /cast; WC.spellsPetName from Spells s10), never CastSpellByID
local CB_PADTAB_PICK = { 39, 19 }        -- cb2: padtab 39 (the one-shot pick) then 19 (its cast bar code): Book b55 -> WC.castBarPick
local CB_N, CB_PICK_COL, CB_PICK_S = 8, 8, 2   -- cb6: 8 slots (cells 0-7), the pick cell 8 (cb24: retired, bar 3's slot 8 now)
local CB_OLD_N = 12                      -- cb3: the slots a cb1 / cb2 store may hold (cb6: migrated to the first 8)
local CB_F0 = CB_N                       -- cb14: fight slot i's cell = CB_F0 + i (9-16)
local CB_P0 = CB_N + CB_N                -- cb15: party slot i's cell = CB_P0 + i (17-24)
local CB_X0 = CB_P0 + CB_N                -- cb24: bar 2's slot i's cell = CB_X0 + i (25-32); bar 3's = CB_X0 + CB_N + i (33-39), slot 8 = cell 8
local CB_CELLS = CB_X0 + CB_N + CB_N     -- cb24: all 40 cells (cb15's 25: the slots, the pick, the fight slots, the party slots)
local CB_XN = 3 * CB_N                   -- cb24: the global slots (1-8 bar 1, 9-16 bar 2, 17-24 bar 3): castcd / castev
local CB_FIELD = { f = "castBarFight", p = "castBarParty", [2] = "castBar2", [3] = "castBar3" }  -- cb14 / cb15: the layer's store (nil = the out-of-combat bar, castBar); cb24: bars 2 / 3
-- cb24: bar [b]'s (2 / 3) slot [i]'s cell, and back (a cell of an extra bar -> { b, i })
local function cbXCol(b, i)
    if b == 2 then return CB_X0 + i end
    if i == CB_N then return CB_PICK_COL end
    return CB_X0 + CB_N + i
end
local CB_XOF = {}
for b = 2, 3 do for i = 1, CB_N do CB_XOF[cbXCol(b, i)] = { b = b, i = i } end end
local CB_PAD = "WowCompanionPartyPad"    -- cb15: Party mode's pad (PadMap m77): "wc-party" on / off, "wc-u" the pick
local S, SN, CALL = WC.S, WC.SN, WC.CALL
local CB = { want = {}, frozen = {}, row = nil, sig = nil, pick = nil, queue = {}, ready = false, cd = {}, learned = {}, last = nil,
             wrapped = {}, hdr = nil }
WC.castBar = CB
local function cbReal(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
local function cbStr(fn) local v = S(fn); if type(v) == "string" and cbReal(v) and v ~= "" then return v end end
local function cbFight() return S(InCombatLockdown) ~= false end           -- unknown counts as a fight (nothing secure is touched)
local function cbNow() return SN(GetTime) or 0 end
local function cbSpellApi(name) local t = rawget(_G, "C_Spell"); return type(t) == "table" and t[name] or nil end
local function cbApi(t, name) local x = rawget(_G, t); return type(x) == "table" and x[name] or nil end
local function cbId(v) return type(v) == "number" and v > 0 and v == math.floor(v) end

-- cb9: a slot's thing from what is stored (a cb1-cb8 number = a spell); nil = empty or unreadable
local CB_KINDS = { spell = true, item = true, mount = true }
local function cbEntry(v)
    if cbId(v) then return { k = "spell", id = v } end
    if type(v) ~= "table" then return nil end
    local k = rawget(v, "k")
    if k == "command" then
        local key = rawget(v, "key")
        if type(key) == "string" and key ~= "" then return { k = "command", key = key } end
        return nil
    end
    if k == "macro" then                                                 -- cb13: a player's macro, by its name
        local n = rawget(v, "n")
        if type(n) == "string" and n ~= "" then return { k = "macro", n = n } end
        return nil
    end
    if CB_KINDS[k] and cbId(rawget(v, "id")) then return { k = k, id = rawget(v, "id") } end
    return nil
end
local function cbSame(a, b) return a ~= nil and b ~= nil and a.k == b.k and a.id == b.id and a.key == b.key and a.n == b.n end
local function cbSpell(e) return e ~= nil and e.k == "spell" and e.id or nil end
-- cb20 THE RANK THAT CASTS: the id a stored spell casts NOW. Known (IsPlayerSpell / IsSpellKnown) = itself, so a lower rank kept on
-- purpose stays; NOT known (a profession rank replaced by the next, a rank superseded) = the known spell its name resolves to
-- (C_Spell.GetSpellInfo(name): the best rank the character has), when that answer is plain, has the same name and is known; else the
-- stored id as before. Read only; a client that cannot say whether a spell is known keeps the stored id
local function cbKnown(id)
    local seen = false
    for _, fn in ipairs({ rawget(_G, "IsPlayerSpell"), rawget(_G, "IsSpellKnown") }) do
        if type(fn) == "function" then
            local v = S(fn, id)
            if v == true then return true end
            if v == false then seen = true end
        end
    end
    if seen then return false end
    return nil
end
function CB.castId(id)
    if not cbId(id) or cbKnown(id) ~= false then return id end
    local name = cbStr(function() return cbSpellApi("GetSpellName")(id) end)
    if not name then return id end
    local ok, info = pcall(function() return cbSpellApi("GetSpellInfo")(name) end)
    if not ok or type(info) ~= "table" then return id end
    local now = SN(function() return info.spellID end)
    local nm = cbStr(function() return info.name end)
    if cbId(now) and now ~= id and nm == name and cbKnown(now) == true then return now end
    return id
end
local function cbKeep(e) return e and { k = e.k, id = e.id, key = e.key, n = e.n } or nil end    -- what the store keeps (cb13: a macro's name only)

-- the character: name-realm (every per-character store's key)
local function cbWho()
    return (WC.charKey())                                               -- cb16: nil until the realm is known (never "Name-?")
end
-- this character's slots table; create = make it (only after the login: the saved table is loaded by then); cb14: [layer] "f" = the
-- in-combat layer's (castBarFight), nil = the bar's own
local function cbStore(create, layer)
    local field = CB_FIELD[layer] or "castBar"
    local key = cbWho()
    if not key then return nil end
    local db = rawget(_G, "WowCompanionSpellsDB")
    if type(db) ~= "table" then
        if not (create and CB.ready) then return nil end
        db = {}
        _G.WowCompanionSpellsDB = db
    end
    if type(db[field]) ~= "table" then
        if not create then return nil end
        db[field] = {}
    end
    local s = db[field][key]
    if type(s) ~= "table" then
        if not create then return nil end
        s = {}
        db[field][key] = s
    end
    return s
end
-- cb14: the app's "Show in combat" (Book b70: padtab 39 then 2 on / 3 off), kept with the add-on's copy of the app's settings
local function cbShow()
    local db = rawget(_G, "WowCompanionSpellsDB")
    return type(db) == "table" and rawget(db, "castBarShow") == true
end
CB.show = cbShow
-- cb15: the app's "Bar in Party mode" (Book b71: padtab 39, 38 then 2 on / 3 off): on unless told off (castBarPShow = false)
local function cbPShow()
    local db = rawget(_G, "WowCompanionSpellsDB")
    return not (type(db) == "table" and rawget(db, "castBarPShow") == false)
end
CB.pshow = cbPShow
-- cb15: Party mode's pad frame (made by PadMap out of combat; nil until then) and whether Party mode is on now (a plain READ of its
-- attribute: never written here)
local function cbPad() local f = rawget(_G, CB_PAD); return type(f) == "table" and f or nil end
local function cbPartyOn()
    local f = cbPad()
    return f ~= nil and S(function() return f:GetAttribute("wc-party") end) == true
end
CB.partyOn = cbPartyOn
-- cb3: an old store (slots past CB_N) keeps its first CB_N things on slots 1-CB_N, in slot order (a repeat dropped); every slot past
-- CB_N cleared. cb6: CB_N = 8 (a cb3 store of 6 has nothing past 8: left as it is). cb9: a spell id kept as a number becomes { k, id }
local function cbMigrate()
    local s = cbStore(false)
    if not s then return false end
    local changed = false
    local past = false
    for i = CB_N + 1, CB_OLD_N do if rawget(s, i) ~= nil then past = true end end
    if past then
        local keep = {}
        for i = 1, CB_OLD_N do
            local e = cbEntry(rawget(s, i))
            local dup = false
            for _, k in ipairs(keep) do if cbSame(k, e) then dup = true end end
            if e and not dup and #keep < CB_N then keep[#keep + 1] = e end
        end
        for i = 1, CB_OLD_N do s[i] = cbKeep(keep[i]) end
        changed = true
    end
    for i = 1, CB_N do
        local v = rawget(s, i)
        if v ~= nil and type(v) ~= "table" then s[i] = cbKeep(cbEntry(v)); changed = true end
    end
    for b = 2, 3 do                                                     -- cb24: bars 2 / 3 keep the same { k, id } entries
        local x = cbStore(false, b)
        if x then
            for i = 1, CB_N do
                local v = rawget(x, i)
                if v ~= nil and type(v) ~= "table" then x[i] = cbKeep(cbEntry(v)); changed = true end
            end
        end
    end
    return changed
end
CB.migrate = cbMigrate
-- the stored slots, 1..CB_N (a bad entry reads as empty); cb14: [layer] as cbStore's
local function cbSlots(layer)
    local out, s = {}, cbStore(false, layer)
    if s then for i = 1, CB_N do out[i] = cbEntry(rawget(s, i)) end end
    return out
end
-- ONE edit on a copy of the slots. The Spellbook's (cb1-cb6, spells): a spell id = the toggle (off its slot when it is on the bar, else
-- on the first free slot); { id, s } = cb3's slot pick (on slot s, off any other slot; already there = off it). The room's (cb9):
-- { op = "put", s, e } (e on slot s, off any other slot it was on), { op = "clear", s }, { op = "move", a, b } (a swap when b holds one)
local function cbApply(slots, ed)
    if type(ed) == "table" and ed.op == "put" then
        for i = 1, CB_N do if cbSame(slots[i], ed.e) then slots[i] = nil end end
        slots[ed.s] = ed.e
        return "put", ed.s
    elseif type(ed) == "table" and ed.op == "clear" then
        if slots[ed.s] == nil then return nil, nil, "empty" end
        slots[ed.s] = nil
        return "clear", ed.s
    elseif type(ed) == "table" and ed.op == "move" then
        if ed.a == ed.b then return nil, nil, "same" end
        if slots[ed.a] == nil then return nil, nil, "empty" end
        local swap = slots[ed.b] ~= nil
        slots[ed.a], slots[ed.b] = slots[ed.b], slots[ed.a]
        return swap and "swap" or "move", ed.b
    elseif type(ed) == "table" then
        local e, at = { k = "spell", id = ed.id }, ed.s
        if cbSame(slots[at], e) then slots[at] = nil; return "remove", at end
        for i = 1, CB_N do if cbSame(slots[i], e) then slots[i] = nil end end
        slots[at] = e
        return "add", at
    end
    local e = { k = "spell", id = ed }
    for i = 1, CB_N do if cbSame(slots[i], e) then slots[i] = nil; return "remove", i end end
    for i = 1, CB_N do if slots[i] == nil then slots[i] = e; return "add", i end end
    return nil, nil, "full"
end
-- the slots as they will be once the queue is applied, and the slots the queue changes (q: what differs from the store now)
local function edLayer(ed) return type(ed) == "table" and ed.layer or nil end      -- cb14: an edit's layer (a toggle's number: the bar)
local function cbView(layer)
    local v, q = {}, {}
    local base = cbSlots(layer)
    for i = 1, CB_N do v[i] = base[i] end
    for _, ed in ipairs(CB.queue) do if edLayer(ed) == layer then cbApply(v, ed) end end
    if #CB.queue > 0 then
        for i = 1, CB_N do
            if not ((v[i] == nil and base[i] == nil) or cbSame(v[i], base[i])) then q[i] = true end
        end
    end
    return v, q
end
CB.at = function(slot, layer) local v = cbView(layer); return cbKeep(v[slot]) end     -- PadTabCtl p53: the room's slot under the cursor (cb14: [layer])
-- cb14: what each slot does NOW: in a fight with Show on, a set fight slot's thing, else the slot's own (the cooldowns follow it)
-- cb15: Party mode on (Bar in Party mode on): a set party slot's thing first (Party > In combat > own)
local function cbLiveView()
    local v = cbView()
    if cbFight() and cbShow() then
        local f = cbView("f")
        for i = 1, CB_N do if f[i] then v[i] = f[i] end end
    end
    if cbPShow() and cbPartyOn() then
        local p = cbView("p")
        for i = 1, CB_N do if p[i] then v[i] = p[i] end end
    end
    return v
end
CB.liveView = function() local v = cbLiveView(); local out = {}; for i = 1, CB_N do out[i] = cbKeep(v[i]) end; return out end
-- cb24: every bar's slots by GLOBAL slot (1-8 bar 1 as it casts now, 9-16 bar 2, 17-24 bar 3: one set each)
local function cbAllLive()
    local out, v = {}, cbLiveView()
    for i = 1, CB_N do out[i] = v[i] end
    for b = 2, 3 do
        local x = cbView(b)
        for i = 1, CB_N do out[(b - 1) * CB_N + i] = x[i] end
    end
    return out
end
CB.xcol = cbXCol

-- cb9: what a thing is called and looks like (read live; nil when the game does not say it plainly)
local function cbNum(fn) local v = SN(fn); if cbId(v) then return v end end
local function cbCmd(key)
    local pm = WC.padMap
    if type(pm) ~= "table" or type(pm.castBarCmd) ~= "function" then return nil end
    local ok, c = pcall(pm.castBarCmd, key)
    return (ok and type(c) == "table" and type(c.body) == "string" and c.body ~= "") and c or nil
end
local function cbMount(id)
    local get = cbApi("C_MountJournal", "GetMountInfoByID")
    if type(get) ~= "function" then return nil end
    local ok, name, sid, icon = CALL(get, id)
    if not ok then return nil end
    local n = cbStr(function() return name end)
    local sp = cbNum(function() return sid end)
    if not (n and sp) then return nil end
    return { n = n, sid = sp, sp = cbStr(function() return cbSpellApi("GetSpellName")(sp) end), i = cbNum(function() return icon end) }
end
local function cbItemName(id) return cbStr(function() return cbApi("C_Item", "GetItemNameByID")(id) end) end
local function cbItemIcon(id) return cbNum(function() return cbApi("C_Item", "GetItemIconByID")(id) end) end
local function cbItemCount(id)
    local v = SN(function()
        local f = cbApi("C_Item", "GetItemCount")
        if type(f) == "function" then return f(id) end
        return GetItemCount(id)
    end)
    return type(v) == "number" and v >= 0 and math.floor(v) or nil
end
-- cb13: the player's macro by NAME, read only: { n, i icon, body } (the body plain and not empty), or nil (no such macro, unreadable)
local function cbMacro(name)
    if type(name) ~= "string" or name == "" then return nil end
    local mi = SN(function() return GetMacroIndexByName(name) end)
    if not (cbId(mi)) then return nil end
    local ok, n, icon, body = CALL(GetMacroInfo, mi)
    if not ok then return nil end
    body = cbStr(function() return body end)
    if not (body and body:find("%S")) then return nil end
    local i = cbNum(function() return icon end)
    local pm = WC.padMap                                                 -- PadMap m165: what a #showtooltip macro would cast now
    if type(pm) == "table" and type(pm.macLook) == "function" then
        local okl, lk = pcall(pm.macLook, name)
        if okl and type(lk) == "table" and cbId(lk.i) then i = lk.i end
    end
    return { n = cbStr(function() return n end) or name, i = i, body = body }
end
-- the cell's line for a macro kind (a mount's /cast, a command's own line; cb13 a player's macro's own text); nil = none can be made now
local function cbLine(e)
    if e.k == "macro" then
        local m = cbMacro(e.n)
        return m and m.body or nil
    elseif e.k == "mount" then
        local m = cbMount(e.id)
        return m and m.sp and ("/cast " .. m.sp) or nil
    elseif e.k == "command" then
        local c = cbCmd(e.key)
        return c and c.body or nil
    end
    return nil
end

-- the cells: 0-7 the slots' things, 8 the pick (cb24: bar 3's slot 8); cb14: 9-16 the fight slots; cb15: 17-24 the party slots; cb24: 25-39 bars 2 / 3
-- a thing's secure attributes: type, spell, item, macrotext (all nil = no action)
local function cbAttrs(e, line)
    if e and e.k == "spell" then
        local spell = e.id
        local fn = rawget(WC, "spellsPetName")                         -- cb10: a pet's spell, by its name
        local okn, pn = false, nil
        if type(fn) == "function" then okn, pn = pcall(fn, e.id) end
        if okn and type(pn) == "string" then spell = pn else spell = CB.castId(e.id) end      -- cb20: the rank that casts now
        return "spell", spell, nil, nil
    elseif e and e.k == "item" then return "item", nil, "item:" .. e.id, nil
    elseif e and line then return "macro", nil, nil, line end
    return nil, nil, nil, nil
end
-- cb14 THE SECURE SWAP (OUR OWN header; the router's way, PadMap m20): at every press the cell copies its fight set while the game says
-- [combat] (read at the press, in the restricted environment), else its out-of-combat set; cb23 (the user's pick "Bar decides always")
-- REPLACES that rule: a FIGHT cell casts its fight set always, a slot's own cell its own set always - the app taps the fight cell only
-- while the bar shows the In-combat set (an attack armed before the pull included), so a tap casts exactly what is shown. Attributes only: allowed in a fight
-- cb15: FIRST the party set, while Party mode's pad (the frame ref "wc-pad") says "wc-party": a spell there casts on the pad's pick
-- ("wc-u": you, your pet or party1-4; you with no pick); an item / a mount / a command / a macro has no unit. An empty party slot
-- (no "wc-p-type") falls through to the cb14 rule, then the slot's own
CB.SWAP = [=[
    local p = "wc-n-"
    local u = nil
    if self:GetAttribute("wc-p-type") then
        local pad = self:GetFrameRef("wc-pad")
        if pad and pad:GetAttribute("wc-party") then
            p = "wc-p-"
            u = pad:GetAttribute("wc-u") or "player"
        end
    end
    -- cb23 THE BAR DECIDES: a fight cell (wc-own "f") is tapped only while the app SHOWS the fight set: its fight thing, in a fight or
    -- not; a slot's own cell its own thing, in a fight or not (no [combat] read: the app's display picks the cell, both ways)
    if p == "wc-n-" and self:GetAttribute("wc-f-type") and self:GetAttribute("wc-own") == "f" then p = "wc-f-" end
    self:SetAttribute("type", self:GetAttribute(p .. "type"))
    self:SetAttribute("spell", self:GetAttribute(p .. "spell"))
    self:SetAttribute("item", self:GetAttribute(p .. "item"))
    self:SetAttribute("macrotext", self:GetAttribute(p .. "macrotext"))
    if p == "wc-p-" and self:GetAttribute("wc-p-type") == "spell" then self:SetAttribute("unit", u) else self:SetAttribute("unit", nil) end
]=]
local function cbHeader()
    if CB.hdr then return CB.hdr end
    if cbFight() then return nil end
    local ok, h = pcall(CreateFrame, "Frame", "WowCompanionCastBarHdr", UIParent, "SecureHandlerBaseTemplate")
    CB.hdr = ok and h or nil
    return CB.hdr
end
local function cbWrap(btn)
    if CB.wrapped[btn] or cbFight() or type(rawget(_G, "SecureHandlerWrapScript")) ~= "function" then return end
    local h = cbHeader()
    if h and pcall(SecureHandlerWrapScript, btn, "OnClick", h, CB.SWAP) then CB.wrapped[btn] = true end
end
local function cbInit(btn, col)
    local w = CB.want[col]
    local xcell = CB_XOF[col] ~= nil                                   -- cb24: bar 2 / 3's cell (its own thing only)
    local nt, ns, ni, nm = cbAttrs(w and w.e, w and w.line)
    local ft, fs, fi, fm = cbAttrs((not xcell) and w and w.fe or nil, w and w.fline)
    local pt, ps, pi, pm = cbAttrs((not xcell) and w and w.pe or nil, w and w.pline)          -- cb15: the party thing
    local fightCell = not xcell and col > CB_F0 and col <= CB_P0       -- cb24: 9-16 only
    local partyCell = not xcell and col > CB_P0 and col <= CB_P0 + CB_N   -- cb15: a party cell's own: the party thing (cb24: 17-24 only)
    local typ = partyCell and pt or fightCell and ft or nt             -- a fight cell's own: the fight thing
    btn:SetAttribute("type", typ)
    btn:SetAttribute("spell", partyCell and ps or fightCell and fs or ns)
    btn:SetAttribute("item", partyCell and pi or fightCell and fi or ni)
    btn:SetAttribute("macrotext", partyCell and pm or fightCell and fm or nm)
    btn:SetAttribute("unit", nil)
    btn:SetAttribute("wc-own", partyCell and "p" or fightCell and "f" or nil)   -- cb23: the cell's own layer, read by the snippet
    -- cb24: every cell carries its things (cell 8, the retired pick, is bar 3's slot 8 now); an extra bar's cell its own thing only
    -- (no wc-f-* / wc-p-*, wc-own nil: the snippet copies wc-n-*), no frame ref to Party mode's pad
    btn:SetAttribute("wc-n-type", nt); btn:SetAttribute("wc-n-spell", ns); btn:SetAttribute("wc-n-item", ni); btn:SetAttribute("wc-n-macrotext", nm)
    btn:SetAttribute("wc-f-type", ft); btn:SetAttribute("wc-f-spell", fs); btn:SetAttribute("wc-f-item", fi); btn:SetAttribute("wc-f-macrotext", fm)
    btn:SetAttribute("wc-p-type", pt); btn:SetAttribute("wc-p-spell", ps); btn:SetAttribute("wc-p-item", pi); btn:SetAttribute("wc-p-macrotext", pm)
    if not xcell then
        -- cb15: Party mode's pad by a frame ref (set out of combat, here only), read by the snippet at the press
        local pad, ref = cbPad(), rawget(_G, "SecureHandlerSetFrameRef")
        if pad and type(ref) == "function" then pcall(ref, btn, "wc-pad", pad) end
    end
    cbWrap(btn)
    CB.frozen[col] = (typ or ft or pt) and w.sig or nil
    -- review: TapPad runs init only once the pad has its place, which may be long after CB.sync (a late layout, a fight's queue):
    -- the document's cells follow the cells really built, so it goes out again just after (once per build, CB.send drops a repeat)
    if not CB.resend and C_Timer and type(C_Timer.After) == "function" then
        CB.resend = true
        C_Timer.After(0, function() CB.resend = nil; if type(CB.send) == "function" then pcall(CB.send) end end)
    end
end
-- cb24: no cell arms the pick any more (cell 8 is bar 3's slot 8); the Spellbook's pick is padtab 39 then 19 (WC.castBarPick)
local function cbClick(col) end
-- the thing's signature on its cell (a macro kind's line in it: a changed line builds again)
local function cbSig(e, line)
    if e.k == "command" then return "c" .. e.key .. "|" .. (line or "") end
    if e.k == "mount" then return "m" .. e.id .. "|" .. (line or "") end
    if e.k == "macro" then return "M" .. e.n .. "|" .. (line or "") end      -- cb13: an edited macro builds again
    if e.k == "spell" then local c = CB.castId(e.id); return "s" .. e.id .. (c ~= e.id and (">" .. c) or "") end   -- cb20
    return e.k:sub(1, 1) .. e.id
end
-- (re)build the row when the stored slots changed; out of combat only. cb2: no row is registered for an empty bar (the row once
-- registered stays, emptied: TapPad cannot give it back); the Spellbook's pick works without it (padtab 39 then 19).
function CB.sync()
    if cbFight() then return false end
    local pad = WC.pad
    if type(pad) ~= "table" or type(pad.secureRow) ~= "function" then return false end
    local slots = cbSlots()
    local fslots = cbShow() and cbSlots("f") or {}                      -- cb14: the fight set only while Show in combat is on
    local pslots = cbPShow() and cbSlots("p") or {}                     -- cb15: the party set only while Bar in Party mode is on
    local want, parts = {}, {}
    local anyP = false
    local function lineOf(e) return e and (e.k == "mount" or e.k == "command" or e.k == "macro") and cbLine(e) or nil end
    for i = 1, CB_N do
        local e, fe, pe = slots[i], fslots[i], pslots[i]
        if e or fe or pe then
            local line, fline, pline = lineOf(e), lineOf(fe), lineOf(pe)
            local sig = (e and cbSig(e, line) or "-") .. (fe and ("/" .. cbSig(fe, fline)) or "") .. (pe and ("+" .. cbSig(pe, pline)) or "")
            local w = { e = e, line = line, fe = fe, fline = fline, pe = pe, pline = pline, sig = sig }
            want[i - 1] = w
            parts[#parts + 1] = (i - 1) .. "=" .. sig
            if fe then want[CB_F0 + i] = w end                          -- cb14: the fight cell, the same things
            if pe then want[CB_P0 + i] = w; anyP = true end             -- cb15: the party cell, the same things
        end
    end
    for b = 2, 3 do                                                     -- cb24: bars 2 / 3, one set each, their own cells
        local xs = cbSlots(b)
        for i = 1, CB_N do
            local e = xs[i]
            if e then
                local col, line = cbXCol(b, i), lineOf(e)
                local sig = cbSig(e, line)
                want[col] = { e = e, line = line, sig = sig, x = b }
                parts[#parts + 1] = col .. "=" .. sig
            end
        end
    end
    -- cb15: Party mode's pad made since the last build (PadMap makes it out of combat, maybe after this row): built again for its ref
    local sig = table.concat(parts, ",") .. ((anyP and cbPad()) and "|P" or "")
    if CB.row and sig == CB.sig then return true end
    if not CB.row and #parts == 0 then                   -- cb2: an empty bar takes no pad row
        CB.want, CB.sig, CB.frozen = {}, nil, {}
        return false
    end
    CB.want = want
    local fresh = CB.row == nil
    local ok, row = pcall(pad.secureRow, "castbar", CB_CELLS, cbInit, cbClick, { onPress = true })
    CB.row = (ok and type(row) == "number") and row or nil
    -- cb2b (review): a row registered mid-session is not in Home's pad copy (it rides on the quests document) until that is sent again
    if fresh and CB.row and type(WC.questsSoon) == "function" then pcall(WC.questsSoon) end
    CB.sig = CB.row and sig or nil
    if not CB.row then CB.frozen = {} end
    return CB.row ~= nil
end

local function cbEntries(layer)
    local v, q = cbView(layer)
    local e = {}
    for i = 1, CB_N do
        local x = v[i]
        local xb = layer == 2 or layer == 3                              -- cb24: bar 2 / 3's own cells
        local col = xb and cbXCol(layer, i) or layer == "f" and (CB_F0 + i) or layer == "p" and (CB_P0 + i) or (i - 1)        -- cb15: the party cells 17-24
        local w = CB.want[col]
        local built = x ~= nil and w ~= nil and cbSame((not xb) and (layer == "f" and w.fe or layer == "p" and w.pe) or w.e, x) and CB.frozen[col] == w.sig
        if x then
            local r = { s = i, c = (built and not q[i]) and col or nil, q = (q[i] or not built) and 1 or nil }
            if x.k == "spell" then
                r.id, r.i = x.id, SN(function() return cbSpellApi("GetSpellTexture")(x.id) end)
            elseif x.k == "item" then
                r.k, r.id, r.n, r.i, r.ct = "item", x.id, cbItemName(x.id), cbItemIcon(x.id), cbItemCount(x.id)
                local cons = cbApi("C_Item", "IsConsumableItem")
                if type(cons) == "function" and S(cons, x.id) == true then r.cons = 1 end
            elseif x.k == "mount" then
                local m = cbMount(x.id)
                r.k, r.id, r.n, r.i, r.sid = "mount", x.id, m and m.n, m and m.i, m and m.sid
            elseif x.k == "macro" then                   -- cb13: by name; a gone (or empty) macro has no cell (`miss`)
                local m = cbMacro(x.n)
                r.k, r.n, r.i, r.miss = "macro", x.n, m and m.i or nil, (not m) and 1 or nil
                if m then r.ms = CB.cdSpell(x) end       -- cb18: the spell it casts now (its state by spell id: hudS.fs)
            else
                local c = cbCmd(x.key)
                r.k, r.key, r.n, r.i = "command", x.key, c and type(c.n) == "string" and c.n or nil, c and cbId(c.i) and c.i or nil
                r.ms = c and cbId(c.sid) and c.sid or nil      -- cb19: a spell radial's shown spell (PadMap m210)
            end
            e[#e + 1] = r
        elseif q[i] then
            e[#e + 1] = { s = i, q = 1 }                 -- emptied by a queued edit: dimmed until the fight ends
        end
    end
    return e
end
function CB.doc()
    -- cb14: `f` the fight slots (their cells 9-16 while built: armed only with Show on), `show` = 1 while Show in combat is on,
    -- `fl` = 1 this add-on has the in-combat layer; cb15: `p` the party slots (cells 17-24 while built: armed only with Bar in Party
    -- mode on), `ps` = 1 while it is on, `pl` = 1 this add-on has the party layer
    -- cb24: no `pick` (the cell is bar 3's slot 8); `xl` = 1 this add-on has bars 2 / 3, `x` the extra bars holding something
    local x = nil
    for b = 2, 3 do
        local e = cbEntries(b)
        if #e > 0 then x = x or {}; x[#x + 1] = { b = b, e = e } end
    end
    return { type = "castbar", v = CBV, n = CB_N, any = 1, mac = 1, fight = cbFight() or nil,
             nopad = (not CB.row) and 1 or nil, pp = CB_PADTAB_PICK, e = cbEntries(nil), f = cbEntries("f"), show = cbShow() and 1 or nil,
             fl = 1, p = cbEntries("p"), ps = cbPShow() and 1 or nil, pl = 1, xl = 1, x = x }
end
function CB.send(force)
    if type(WC.encode) ~= "function" or type(WC.send) ~= "function" then return end
    local ok, line = pcall(WC.encode, CB.doc())
    if not ok or type(line) ~= "string" then return end
    if not force and line == CB.last then return end
    CB.last = line
    WC.send(line)
    if type(WC.push) == "function" then WC.push() end
end
local function cbAck(ok, why, op, slot, queued, layer)
    if type(WC.encode) ~= "function" or type(WC.send) ~= "function" then return ok end
    WC.send(WC.encode({ type = "castbarack", v = CBV, ok = ok and true or false, why = why, op = op, s = slot, q = queued and 1 or nil,
                        f = layer == "f" and 1 or nil, p = layer == "p" and 1 or nil, b = (layer == 2 or layer == 3) and layer or nil }))
    return ok
end

-- ONE edit into the store (or, in a fight, the queue): the cells built again, answered, the document sent
local function cbEdit(ed)
    local layer = edLayer(ed)                             -- cb14: nil = the bar, "f" = the in-combat layer
    if cbFight() then
        local v = cbView(layer)
        local op, i, why = cbApply(v, ed)
        if not op then return cbAck(false, why, nil, nil, nil, layer) end
        CB.queue[#CB.queue + 1] = ed
        cbAck(true, nil, op, i, true, layer)
        CB.send()
        return true
    end
    local s = cbStore(true, layer)
    if not s then return cbAck(false, "character", nil, nil, nil, layer) end
    local v = cbSlots(layer)
    local op, i, why = cbApply(v, ed)
    if not op then return cbAck(false, why, nil, nil, nil, layer) end
    for k = 1, CB_N do s[k] = cbKeep(v[k]) end           -- cb3: a slot pick may move the spell off another slot too
    CB.sync()
    cbAck(true, nil, op, i, nil, layer)
    CB.send()
    return true
end
local function cbSlotOk(slot) return type(slot) == "number" and slot >= 1 and slot <= CB_N and slot == math.floor(slot) end
-- a spell the bar can cast: a known, active spell's id
local function cbSpellOk(id)
    if not cbId(id) then return false, "spell" end
    if not cbStr(function() return cbSpellApi("GetSpellName")(id) end) then return false, "spell" end
    local passive = cbSpellApi("IsSpellPassive") or rawget(_G, "IsPassiveSpell")
    if type(passive) == "function" and S(passive, id) == true then return false, "passive" end
    return true
end

-- ONE edit: the spell on the bar or off it (the Spellbook's: spells only). In a fight it waits for the fight's end.
-- cb3: [slot] 1-CB_N = on that slot (cbApply's { id, s }); nil = the first free slot / off again
function CB.toggle(id, slot)
    if type(id) ~= "number" or id <= 0 then return cbAck(false, "spell") end
    if slot ~= nil and not cbSlotOk(slot) then return cbAck(false, "slot") end
    local okS, why = cbSpellOk(id)
    if not okS then return cbAck(false, why) end
    if not cbWho() then return cbAck(false, "character") end
    return cbEdit(slot and { id = id, s = slot } or id)
end
-- cb9 THE ROOM'S EDITS (PadTabCtl p53, the Controller room's Cast bar tab): [kind] "spell" (a spell id) / "item" (an item id) /
-- "mount" (a Mount Journal id) / "command" (a command's key) onto [slot]; Clear; Move (a swap when the target holds something)
-- cb14: [layer] "f" = the in-combat layer (refused "cb-hidden" while Show in combat is off: its slots are kept, not edited)
-- cb15: [layer] "p" = the Party mode layer (refused "cb-phidden" while Bar in Party mode is off: kept, not edited)
local function cbLocked(layer)
    if layer == "f" and not cbShow() then return "cb-hidden" end
    if layer == "p" and not cbPShow() then return "cb-phidden" end
    return nil
end
local CB_LAYERS = { f = true, p = true, [2] = true, [3] = true }   -- cb24: bars 2 / 3 (never locked: cbLocked)
function CB.put(slot, kind, v, layer)
    if layer ~= nil and not CB_LAYERS[layer] then layer = nil end
    if not cbSlotOk(slot) then return cbAck(false, "slot", "put", nil, nil, layer) end
    if cbLocked(layer) then return cbAck(false, cbLocked(layer), "put", slot, nil, layer) end
    local e
    if kind == "spell" then
        local okS, why = cbSpellOk(v)
        if not okS then return cbAck(false, why, "put", slot, nil, layer) end
        e = { k = "spell", id = v }
    elseif kind == "item" then
        if not (cbId(v) and cbItemName(v)) then return cbAck(false, "item", "put", slot, nil, layer) end
        e = { k = "item", id = v }
    elseif kind == "mount" then
        if not (cbId(v) and cbMount(v)) then return cbAck(false, "mount", "put", slot, nil, layer) end
        e = { k = "mount", id = v }
    elseif kind == "command" then
        if not (type(v) == "string" and cbCmd(v)) then return cbAck(false, "command", "put", slot, nil, layer) end
        e = { k = "command", key = v }
    elseif kind == "macro" then                                          -- cb13: the player's macro by name (it must exist, with text)
        if not cbMacro(v) then return cbAck(false, "missing", "put", slot, nil, layer) end
        e = { k = "macro", n = v }
    else
        return cbAck(false, "kind", "put", slot, nil, layer)
    end
    if not cbWho() then return cbAck(false, "character", "put", slot, nil, layer) end
    return cbEdit({ op = "put", s = slot, e = e, layer = layer })
end
function CB.clear(slot, layer)
    if layer ~= nil and not CB_LAYERS[layer] then layer = nil end
    if not cbSlotOk(slot) then return cbAck(false, "slot", "clear", nil, nil, layer) end
    if cbLocked(layer) then return cbAck(false, cbLocked(layer), "clear", slot, nil, layer) end
    if not cbWho() then return cbAck(false, "character", "clear", slot, nil, layer) end
    return cbEdit({ op = "clear", s = slot, layer = layer })
end
function CB.move(a, b, layer)
    if layer ~= nil and not CB_LAYERS[layer] then layer = nil end
    if not (cbSlotOk(a) and cbSlotOk(b)) then return cbAck(false, "slot", "move", nil, nil, layer) end
    if cbLocked(layer) then return cbAck(false, cbLocked(layer), "move", b, nil, layer) end
    if not cbWho() then return cbAck(false, "character", "move", b, nil, layer) end
    return cbEdit({ op = "move", a = a, b = b, layer = layer })
end
-- cb14 (Book b70): the app's Show in combat, any time (no room needed). Out of combat the cells are armed / disarmed at once; in a
-- fight it waits for the fight's end (secure attributes; CB.sync refuses in a fight), the bar is hidden in fights while it is off
function CB.setShow(on)
    local db = rawget(_G, "WowCompanionSpellsDB")
    if type(db) ~= "table" then
        if not CB.ready then return end
        db = {}
        _G.WowCompanionSpellsDB = db
    end
    local was = db.castBarShow == true
    db.castBarShow = on and true or nil
    if was ~= (on and true or false) then
        CB.sync()
        CB.send()
    end
end
WC.castBarShow = CB.setShow
-- cb15 (Book b71): the app's Bar in Party mode, any time (no room needed); out of combat the party set is armed / disarmed at once, in a
-- fight at its end (CB.sync refuses in a fight)
function CB.setPShow(on)
    local db = rawget(_G, "WowCompanionSpellsDB")
    if type(db) ~= "table" then
        if not CB.ready then return end
        db = {}
        _G.WowCompanionSpellsDB = db
    end
    local was = cbPShow()
    if on then db.castBarPShow = nil else db.castBarPShow = false end      -- (false = told off; nil = on, the default)
    if was ~= (on and true or false) then
        CB.sync()
        CB.send()
    end
end
WC.castBarPartyShow = CB.setPShow
-- the fight is over: the queued edits go into the store in their order, the cells are built again
function CB.flushQueue()
    if cbFight() or #CB.queue == 0 then return false end
    local s = cbStore(true)
    local q = CB.queue
    CB.queue = {}
    if s then
        local v = cbSlots()
        for _, ed in ipairs(q) do if edLayer(ed) == nil then cbApply(v, ed) end end
        for i = 1, CB_N do s[i] = cbKeep(v[i]) end
    end
    for _, L in ipairs({ "f", "p", 2, 3 }) do             -- cb14 / cb15: the in-combat and the Party mode layers' queued edits; cb24: bars 2 / 3
        local lq = {}
        for _, ed in ipairs(q) do if edLayer(ed) == L then lq[#lq + 1] = ed end end
        local ls = #lq > 0 and cbStore(true, L) or nil
        if ls then
            local v = cbSlots(L)
            for _, ed in ipairs(lq) do cbApply(v, ed) end
            for i = 1, CB_N do ls[i] = cbKeep(v[i]) end
        end
    end
    return true
end

-- Book b53: the Spellbook's pick was tapped just before (fresh CB_PICK_S): the spell's two taps that follow are ours
-- cb2: the same pick by the padtab row (Book b55: padtab 39 then 19), the castbar row not needed
-- cb3: [slot] 1-CB_N = the Bind box's third tab picked that slot (Book b56 / b57: padtab 39 then 20-25, 27-28); nil = the first free slot
function WC.castBarPick(slot)
    CB.pick = cbNow()
    CB.pickSlot = cbSlotOk(slot) and slot or nil
end
function WC.castBarWants()
    local p = CB.pick
    return p ~= nil and cbNow() - p <= CB_PICK_S
end
function WC.castBarSpell(id)
    local slot = CB.pickSlot
    CB.pick, CB.pickSlot = nil, nil
    return CB.toggle(id, slot)
end
WC.castBarSlots = CB_N
-- cb13 (Book b69): the Macros room's Bind box puts the player's macro [name] on slot [slot] (a put: off any other slot it was on)
function WC.castBarMacro(slot, name) return CB.put(slot, "macro", name) end

-- ---------------------------------------------------------------- the cooldowns ("castcd": the spells' slots; an item's is `itemcd`)
-- cb18 (the 1545 hunter: "After using rapid fire from my in combat tap to cast it did not show the cooldown"): a spell never cast out of a
-- fight had NO length here (learned, else PadMap's faceCd only): in the fight its secret times left the GCD then nothing ("running,
-- length unknown"). NOW trigcd's rules (tcd1): learned here, trigcd's learned, PadMap's learned table, the spell tooltip's own
-- "N sec cooldown" (read OUT of a fight only, kept: CB.tips, every bar spell read before a fight by CB.prefetch), the GCD's 1.5 s
local function cbLearned(id)
    local v = CB.learned[id]
    if v then return v end
    local tc = rawget(WC, "trigCd")
    local tl = type(tc) == "table" and type(tc.learned) == "table" and rawget(tc.learned, id) or nil
    if type(tl) == "number" and tl > 0 then return tl end
    local n = cbStr(function() return cbSpellApi("GetSpellName")(id) end)
    local db = rawget(_G, "WowCompanionSpellsDB")
    local fc = type(db) == "table" and type(db.faceCd) == "table" and n and rawget(db.faceCd, n)   -- PadMap's learned lengths, read only
    if type(fc) == "number" and fc > 0 then return fc end
    return CB.tip(id)
end
-- cb18: "%.3g sec cooldown" (the game's own words) -> a pattern catching the number (tcd1's TCD.pat)
CB.tips, CB.tipAt, CB.tipReads, CB.gcd0 = {}, {}, 0, {}
function CB.pat(g)
    local f = rawget(_G, g)
    if type(f) ~= "string" or f == "" or not WC.isPlain(f) then return nil end
    local a, b = f:find("%%[%-%d%.]*[gfds]")
    if not a then return nil end
    local function esc(x) return (x:gsub("([%%%^%$%(%)%.%[%]%*%+%-%?])", "%%%1")) end
    return "^" .. esc(f:sub(1, a - 1)) .. "([%d%.]+)" .. esc(f:sub(b + 1)) .. "$"
end
-- cb18: the spell tooltip's own cooldown (seconds) or nil: read out of a fight only, once per spell (a failed read again after 30 s)
function CB.tip(id)
    if not cbId(id) then return nil end
    local v, now = CB.tips[id], cbNow()
    if v ~= nil and (v ~= false or now - (CB.tipAt[id] or 0) < 30) then return (v and v > 0) and v or nil end
    if S(InCombatLockdown) ~= false then return nil end
    CB.tips[id], CB.tipAt[id] = false, now
    local tt = rawget(_G, "C_TooltipInfo")
    if type(tt) ~= "table" or type(tt.GetSpellByID) ~= "function" then return nil end
    CB.tipReads = CB.tipReads + 1
    local ok, data = pcall(tt.GetSpellByID, id)
    local lines = ok and type(data) == "table" and S(function() return data.lines end) or nil
    if type(lines) ~= "table" then return nil end
    local ps, pm = CB.pat("SPELL_RECAST_TIME_SEC"), CB.pat("SPELL_RECAST_TIME_MIN")
    CB.tips[id] = 0                                      -- read plainly: no cooldown line = none (not asked again until SPELLS_CHANGED)
    for n = 1, 12 do
        local line = S(function() return lines[n] end)
        if type(line) ~= "table" then break end
        for _, side in ipairs({ "rightText", "leftText" }) do
            local s = cbStr(function() return line[side] end)
            if s then
                s = s:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
                local x = ps and tonumber(s:match(ps) or "") or nil
                if not x and pm then x = tonumber(s:match(pm) or ""); x = x and x * 60 or nil end
                if x and x > 0 then CB.tips[id] = x; return x end
            end
        end
    end
    return nil
end
-- cb18: every bar spell's tooltip length read while it still can be (out of a fight: the login, each edit's cooldown pass, the fight's
-- first edge PLAYER_REGEN_DISABLED, before the lockdown): the bar's own slots, its In-combat and Party mode slots
function CB.prefetch()
    if S(InCombatLockdown) ~= false then return end
    for _, layer in ipairs({ false, "f", "p", 2, 3 }) do              -- cb24: bars 2 / 3 too
        local v = cbView(layer or nil)
        for i = 1, CB_N do
            local id = CB.cdSpell(v[i])
            if id and not CB.learned[id] then CB.tip(id) end
        end
    end
end
local function cbCdSend()
    if type(WC.encode) ~= "function" or type(WC.send) ~= "function" then return end
    local k, now = {}, cbNow()
    for i, c in pairs(CB.cd) do
        local left = c.d - (now - c.t0)
        if left > 0 then k[tostring(i)] = { d = c.d, l = math.floor(left * 1000 + 0.5) / 1000, g = c.g, e = c.e } end
    end
    WC.send(WC.encode({ type = "castcd", v = CBV, k = next(k) and k or nil }))
    if type(WC.push) == "function" then WC.push() end
end
-- cb17: the spell a slot's thing casts (its cooldown's): a spell's own; a mount's summon spell; a player's macro's spell now (PadMap
-- m165's look, else the game's GetMacroSpell); an item's is `itemcd`, a command has none -> nil
function CB.cdSpell(e)
    if e == nil then return nil end
    if e.k == "spell" then return CB.castId(e.id) end                     -- cb20: the rank that casts now
    if e.k == "mount" then local m = cbMount(e.id); return m and m.sid or nil end
    if e.k == "macro" then
        local pm = WC.padMap
        if type(pm) == "table" and type(pm.macLook) == "function" then
            local ok, l = pcall(pm.macLook, e.n)
            if ok and type(l) == "table" and cbId(l.ms) then return l.ms end
        end
        local mi = cbNum(function() return GetMacroIndexByName(e.n) end)
        return mi and cbNum(function() return GetMacroSpell(mi) end) or nil
    end
    if e.k == "command" then local c = cbCmd(e.key); return c and cbId(c.sid) and c.sid or nil end    -- cb19: a spell radial's pick
    return nil
end
-- cb17: a pet's spell (Spells s10 knows its name) on the pet bar -> the pet bar's own cooldown while it reads plainly: true / false, the
-- length, the start; nil = not a pet's spell, or no plain answer
function CB.petCd(id)
    local fn = rawget(WC, "spellsPetName")
    local okn, pn = false, nil
    if type(fn) == "function" then okn, pn = pcall(fn, id) end
    if not (okn and type(pn) == "string") then return nil end
    for s = 1, 10 do
        local okp, name, _, _, _, _, _, sid = CALL(_G.GetPetActionInfo, s)
        if okp and (cbNum(function() return sid end) == id or cbStr(function() return name end) == pn) then
            local okc, a, b = CALL(_G.GetPetActionCooldown, s)
            local st, d = cbNum(function() return a end), SN(function() return b end)
            if not (okc and type(d) == "number") then return nil end
            return d > 0, d, st
        end
    end
    return nil
end
-- SPELL_UPDATE_COOLDOWN: each slot's spell (cb17: every kind that casts one), its flags now
function CB.cooldowns()
    local now, changed = cbNow(), false
    CB.prefetch()                                        -- cb18: the tooltip lengths while out of a fight (cached: no read twice)
    local v = cbAllLive()                                -- cb14: a fight's set slot casts its fight spell; cb24: every bar, global slots
    local get = cbSpellApi("GetSpellCooldown")
    for i = 1, CB_XN do
        local id, cur = CB.cdSpell(v[i]), CB.cd[i]
        if cur and (cur.id ~= id or now >= cur.t0 + cur.d) then CB.cd[i] = nil; cur = nil; changed = true end
        if id then
            local ok, t = CALL(get, id)
            local tab = ok and type(t) == "table"
            local active = tab and S(function() return t.isActive end) == true
            local gcd = tab and S(function() return t.isOnGCD end) == true
            local pa, pd, pst = nil, nil, nil
            if not active then pa, pd, pst = CB.petCd(id) end      -- cb17: a pet's spell: the pet bar's plain read
            if pa then active, gcd = true, pd <= 1.5; t = { duration = pd, startTime = pst } end
            local held = cur and cur.cast and now < cur.t0 + cur.d - 0.2 and (not active or gcd)
                and (now - cur.t0 < 2 or (gcd and cur.t0 + cur.d - now <= 1.5))
            if held then
            elseif not active then
                if cur then CB.cd[i] = nil; changed = true end
            else
                local dur = SN(function() return t.duration end)
                local st = SN(function() return t.startTime end)
                local plain = dur ~= nil and dur > 0
                if plain then if gcd then CB.learned["@gcd"] = dur else CB.learned[id] = dur end end
                if not cur or (cur.g or false) ~= gcd or (plain and math.abs((cur.t0 + cur.d) - ((st or now) + dur)) > 0.05) then
                    local d = plain and dur or (gcd and (CB.learned["@gcd"] or 1.5) or cbLearned(id))
                    local t0 = (plain and st) or now
                    if not plain and not gcd and cur and cur.g and now - cur.t0 < cur.d then t0 = cur.t0 end
                    -- cb18: the GCD that ran out just now (its entry dropped at its end, above): its own counted from that GCD's start
                    local g0 = CB.gcd0[i]
                    if not plain and not gcd and not cur and g0 and g0.id == id and now - g0.t0 <= g0.d + 0.35 then t0 = g0.t0 end
                    if gcd then CB.gcd0[i] = { id = id, t0 = t0, d = d or 1.5 } end
                    if d and d > 0 then CB.cd[i] = { id = id, d = d, t0 = t0, g = gcd or nil, e = (not plain) or nil }
                    else CB.cd[i] = nil end                  -- running, length unknown: nothing drawn rather than a guess
                    changed = true
                end
            end
        elseif cur then
            CB.cd[i] = nil; changed = true
        end
    end
    if changed then cbCdSend() end
end
-- a cast that landed starts its slot's own cooldown (a next-swing spell's lands late), with its learned length, over 1.5 s only
function CB.castLanded(spellID)
    local id = SN(function() return spellID end)
    if not id then return end
    local now, hit = cbNow(), false
    local v = cbAllLive()                                -- cb24: every bar (global slots)
    for i = 1, CB_XN do
        local sid = CB.cdSpell(v[i])
        if CB.casts(sid, id) then                        -- cb18: its override too (a talent's replacement lands by its own id)
            local d = cbLearned(id) or (sid ~= id and cbLearned(sid)) or nil
            -- (cb18: kept under the slot's own spell, the id the cooldown pass reads: an override's entry is not dropped by it)
            if d and d > 1.5 then CB.cd[i] = { id = sid, d = d, t0 = now, e = true, cast = true }; hit = true end
        end
    end
    if hit then cbCdSend() end
end

-- cb18: the slot's spell [sid] is the cast [id]: the same id, or the spell it is replaced by now (C_Spell.GetOverrideSpell, plain only)
function CB.casts(sid, id)
    if not (sid and id) then return false end
    if sid == id then return true end
    local ov = cbSpellApi("GetOverrideSpell")
    return type(ov) == "function" and cbNum(function() return ov(sid) end) == id
end
-- cb18: the slots (1-8, in order) whose thing casts [id] now; nil = none. cb24: GLOBAL slots, every bar (9-16 bar 2, 17-24 bar 3)
function CB.slotsOf(id)
    if not id then return nil end
    local v, out = cbAllLive(), nil
    for i = 1, CB_XN do
        if CB.casts(CB.cdSpell(v[i]), id) then out = out or {}; out[#out + 1] = i end
    end
    return out
end
-- cb18 THE CAST FEEDBACK (the 1545 hunter: "it was not even obvious that the spell had been cast. For others there's no like low mana
-- indicator or casting indicator"): the player's own cast / channel now (UnitCastingInfo / UnitChannelInfo: plain for "player") ->
-- its slots, its length and what is left (seconds, our plain numbers), 1 for a channel; nil = nothing of the bar's is being cast
function CB.castingNow()
    for _, ch in ipairs({ false, true }) do
        local fn = rawget(_G, ch and "UnitChannelInfo" or "UnitCastingInfo")
        if type(fn) == "function" then
            local id = cbNum(function() return select(ch and 8 or 9, fn("player")) end)
            if id then
                local slots = CB.slotsOf(id)
                if not slots then return nil end
                local st = SN(function() return select(4, fn("player")) end)
                local en = SN(function() return select(5, fn("player")) end)
                local d, l = nil, nil
                if st and en and en > st then
                    d = math.floor(en - st + 0.5) / 1000
                    l = math.max(0, math.floor(en - cbNow() * 1000 + 0.5) / 1000)
                end
                return slots, d, l, ch and 1 or nil
            end
        end
    end
    return nil
end
-- the game's word on a cast -> the document `castev`: e = "start" (a cast / channel began), "ok" (it went off: SUCCEEDED), "fail" (the
-- game refused it: not enough mana, out of range, not ready), "cut" (interrupted), "stop" (it ended); s = the slots whose thing it is;
-- c = the slots being cast NOW (d its length, l left, h = 1 a channel). Read only; no cooldown seconds in any secure row's key.
local CB_EV = { UNIT_SPELLCAST_START = "start", UNIT_SPELLCAST_CHANNEL_START = "start", UNIT_SPELLCAST_EMPOWER_START = "start",
                UNIT_SPELLCAST_SUCCEEDED = "ok", UNIT_SPELLCAST_FAILED = "fail", UNIT_SPELLCAST_INTERRUPTED = "cut",
                UNIT_SPELLCAST_STOP = "stop", UNIT_SPELLCAST_CHANNEL_STOP = "stop", UNIT_SPELLCAST_EMPOWER_STOP = "stop" }
CB.castSig = nil
function CB.castEv(ev, unit, spellID)
    local e = CB_EV[ev]
    if not e or type(WC.encode) ~= "function" or type(WC.send) ~= "function" then return end
    local u = cbStr(function() return unit end)
    local slots = CB.slotsOf(cbNum(function() return spellID end))
    if u ~= "player" then
        if u ~= "pet" or e ~= "ok" then return end       -- a pet's spell: only its landing
    end
    local c, d, l, h = nil, nil, nil, nil
    if u == "player" then c, d, l, h = CB.castingNow() end
    local sig = c and (table.concat(c, ",") .. (h and "h" or "")) or ""
    if not slots and sig == (CB.castSig or "") then return end   -- nothing of the bar's: no word
    CB.castSig = sig
    WC.send(WC.encode({ type = "castev", v = CBV, e = e, s = slots, c = c, d = c and d or nil, l = c and l or nil, h = c and h or nil }))
    if type(WC.push) == "function" then WC.push() end
end
-- cb18 THE BAR'S STATES (usable / not enough power / in range): the spells the bar's slots cast, for ActionBar's hudS.fs (by spell id,
-- the In-combat spells' own fields and range poll): the bar's own slots, its In-combat ones with Show on, its Party mode ones with that on
function WC.castBarStateSpells()
    local out, seen = {}, {}
    for _, layer in ipairs({ false, "f", "p", 2, 3 }) do              -- cb24: bars 2 / 3 always (one set each)
        if not layer or layer == 2 or layer == 3 or (layer == "f" and cbShow()) or (layer == "p" and cbPShow()) then
            local v = cbView(layer or nil)
            for i = 1, CB_N do
                local id = CB.cdSpell(v[i])
                if id and not seen[id] then seen[id] = true; out[#out + 1] = id end
            end
        end
    end
    return out
end

local cbF = CreateFrame("Frame")
for _, ev in ipairs({ "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED",
                      "SPELL_UPDATE_COOLDOWN", "SPELLS_CHANGED", "BAG_UPDATE_DELAYED", "UPDATE_MACROS",
                      "PET_BAR_UPDATE_COOLDOWN" }) do pcall(cbF.RegisterEvent, cbF, ev) end      -- cb17: a pet's spell
pcall(function() cbF:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player", "pet") end)   -- cb17: a pet's spell lands on the pet
for _, ev in ipairs({ "UNIT_SPELLCAST_START", "UNIT_SPELLCAST_CHANNEL_START", "UNIT_SPELLCAST_EMPOWER_START", "UNIT_SPELLCAST_FAILED",
                      "UNIT_SPELLCAST_INTERRUPTED", "UNIT_SPELLCAST_STOP", "UNIT_SPELLCAST_CHANNEL_STOP", "UNIT_SPELLCAST_EMPOWER_STOP" }) do
    pcall(function() cbF:RegisterUnitEvent(ev, "player") end)                -- cb18: the cast feedback (`castev`)
end
cbF:SetScript("OnEvent", function(_, ev, a1, a2, a3)
    pcall(function()
        if ev == "PLAYER_LOGIN" or ev == "PLAYER_ENTERING_WORLD" then
            CB.ready = true
            cbMigrate()                                  -- cb3 / cb6: an old 12-slot store keeps its first 8; cb9: numbers -> { k, id }
            CB.sync()
            CB.send(true)
            -- the pad may get its place a moment later (its cells are built then): the document again, once it can say so
            if C_Timer and type(C_Timer.After) == "function" then C_Timer.After(3, function() pcall(CB.sync); pcall(CB.send) end) end
        elseif ev == "PLAYER_REGEN_ENABLED" then
            CB.flushQueue()
            CB.sync()
            CB.send()
            CB.cooldowns()
        elseif ev == "PLAYER_REGEN_DISABLED" then
            CB.send()
            CB.cooldowns()                               -- cb14: the fight slots' cooldowns now
        elseif ev == "SPELL_UPDATE_COOLDOWN" or ev == "PET_BAR_UPDATE_COOLDOWN" then
            CB.cooldowns()
        elseif ev == "SPELLS_CHANGED" or ev == "UPDATE_MACROS" then   -- cb13: a macro edited / renamed / deleted: its cell again
            if not cbFight() then CB.sync() end
            if ev == "SPELLS_CHANGED" and not cbFight() then CB.tips, CB.tipAt = {}, {} end   -- cb18: a talent may change a length
            CB.send()
        elseif ev == "BAG_UPDATE_DELAYED" then
            CB.send()                                    -- cb9: an item's count (a repeat of the same document is dropped)
        elseif ev == "UNIT_SPELLCAST_SUCCEEDED" then
            CB.castLanded(a3)
            CB.castEv(ev, a1, a3)                        -- cb18: the slot's "it went off" pulse
        elseif CB_EV[ev] then
            CB.castEv(ev, a1, a3)                        -- cb18: casting / refused / ended
        end
    end)
end)
end
-- CASTBAR-END

-- 1.0.19 TOUCH CAST (the user, 2026-11-09: "When touching the top controller stuff I don't want it to open the old controller room.
-- Its time to retire that. Instead the buttons should touch cast the skills"): one secure pad row "tcast" (32 cells = the 4 state
-- layers n / lt / rt / lr x the 8 places; set OUT of combat, frozen in a fight, as every secure cell). A place holding an action is the
-- game's own action (type action: the slot the button fires); a pet-bar place the game's pet action (type pet). Scripted buttons (jump,
-- interact, the targeting bars) get no cell. Each layout button carries its cell (`c`) only while the built cell is what it shows.
local TC = { want = {}, frozen = {}, row = nil, sig = nil }
local TC_LAYER = { n = 1, lt = 2, rt = 3, lr = 4 }
-- issue 695 CAST FROM THE SPELLBOOK (a player: cast portals and teleports from the book outside of combat): the row's last column is
-- the Spellbook's own cast cell. Empty (no secure action) until Book.lua ARMS it with the spell a finger chose (WC.touchCastArm, out of
-- combat only); the tap on it right after is ONE hardware press = ONE cast, and its post-click empties it again. An arm left unused
-- empties itself after TC_BOOK_S, and a fight's start empties it before the lockdown (a fight never meets an armed cell).
local TC_BOOK, TC_BOOK_S = 39, 3
TC.book = { btn = nil, id = nil, n = 0 }
local function tcBookSet(id)
    local b = TC.book.btn
    if not b or S(InCombatLockdown) ~= false then return false end
    local ok = pcall(function() b:SetAttribute("type", id and "spell" or nil); b:SetAttribute("spell", id) end)
    if ok then TC.book.id = id end
    return ok
end
local function tcInit(btn, col)
    if col == TC_BOOK then TC.book.btn = btn; tcBookSet(TC.book.id) return end
    local w = TC.want[col]
    btn:SetAttribute("type", w and w.type or nil)
    btn:SetAttribute("action", w and w.action or nil)
    TC.frozen[col] = w and w.sig or nil
    -- issue 758: a slot holding an item that is put down: at the player's feet (TapPad's WC.place)
    if type(WC.place) == "table" then
        WC.place.hook(btn, function()
            local x = TC.want[col]
            if not x or x.type ~= "action" then return nil end
            local k, id = GetActionInfo(x.action)
            return k == "item" and id or nil
        end)
    end
end
local function tcSync(layers)
    local want, parts = {}, {}
    for key, li in pairs(TC_LAYER) do
        local lay = layers[key]
        for p = 1, 8 do
            local d = lay and lay.d and lay.d[p]
            local s = d and num(d.s)
            if d and s and s > 0 and d.k ~= "" and d.k ~= "fixed" then
                local col = (li - 1) * 8 + p - 1
                local w = (d.k == "pet") and { type = "pet", action = s, sig = "p" .. s } or { type = "action", action = s, sig = "a" .. s }
                want[col] = w
            end
        end
    end
    for col = 0, 31 do if want[col] then parts[#parts + 1] = col .. "=" .. want[col].sig end end
    local sig = table.concat(parts, ",")
    local pad = WC.pad
    if sig ~= TC.sig and S(InCombatLockdown) == false and type(pad) == "table" and type(pad.secureRow) == "function" then
        TC.want = want
        local ok, row = pcall(pad.secureRow, "tcast", TC_BOOK + 1, tcInit, function(col) if col == TC_BOOK then tcBookSet(nil) end end)
        TC.row = (ok and type(row) == "number") and row or nil
        TC.sig = TC.row and sig or nil
        if not TC.row then TC.frozen = {} end
    end
    return want
end

-- issue 695: the Spellbook's cast cell (its column on "tcast"), armed with [id] for the tap that follows; false = not now (a fight, no row)
WC.touchCastBookCol = TC_BOOK
WC.touchCastArm = function(id)
    if type(id) ~= "number" or id <= 0 or not TC.book.btn then return false end
    if not tcBookSet(id) then return false end
    TC.book.n = TC.book.n + 1
    local n = TC.book.n
    C_Timer.After(TC_BOOK_S, function() if TC.book.n == n and TC.book.id then tcBookSet(nil) end end)
    return true
end
do
    local f = CreateFrame("Frame")
    pcall(f.RegisterEvent, f, "PLAYER_REGEN_DISABLED")         -- just before the lockdown: an armed cell empties
    f:SetScript("OnEvent", function() if TC.book.id then tcBookSet(nil) end end)
end

local function classActions()
    local okc, cls = CALL(UnitClassBase, "player")
    cls = okc and realStr(cls) or nil
    if not cls then return nil end
    local ca = {}
    local fl = CLASS_FLYOUT[cls]
    if fl then
        ca[fl[2]] = { kind = "flyout", id = fl[1], e = flyoutEntries(fl[1]) }
    elseif cls == "HUNTER" or cls == "WARLOCK" then
        ca.l = { kind = "petcmd", e = petEntries(true) }
        ca.r = { kind = "petspell", e = petEntries(false) }
    else
        return nil
    end
    pcall(crSync, ca)
    return ca
end

local function buildHud()
    local mf, pu = mainFrame(), pageUnit()
    local hud = {
        v = 1,
        -- p-bars-grey (a druid: "always grey"): the controller HUD is live when its main frame shows OR its page unit has an active bar
        -- (a form's / stance's bar can stand in for the main frame); the app greys the bar only for a dead stream or no bar at all
        ok = (mf ~= nil and MS(mf, "IsShown") == true) or MS(pu, "GetActiveBar") ~= nil,
        -- OUR alpha-hide is APPLIED right now: the flag alone is only the intent. A SetAlpha the client
        -- blocked (ADDON_ACTION_BLOCKED, not a Lua error) or a frame that does not exist yet must read
        -- hidden=false, so the app's "re-send hide while visible" recovery fires.
        hidden = WC.hudHidden == true and mf ~= nil and num(MS(mf, "GetAlpha")) == 0,
        page = currentPage(pu),
        pages = pagesWithActions(),
        cv = {
            swapT = readCV("GamepadSwapTargetModifiers"),
            hudToggle = readCV("GamepadHudModifierUsesToggle"),
            compact = readCV("GamepadUseCompactActionBar"),
            party = readCV("GamepadUsePartyTargeting"),
        },
        -- f-class-radial: where the game puts the STANCE / FORM bar and the PET (possess) bar (its Controller settings; read only,
        -- never written): the value and the game's own label for it
        bars = barPlacement(),
        L = {},
    }
    if keysBound then hud.keys = { hide = KEY_HIDE, show = KEY_SHOW } end
    local okca, ca = pcall(classActions)            -- class-only radials; absent for every other class
    if okca and ca then hud.ca = ca end
    local layers = resolveAll(pu)
    local okT, tcw = pcall(tcSync, layers)           -- 1.0.19: the touch-cast cells
    if not okT then tcw = {} end
    local ov = {}
    for _, key in ipairs(LAYERS) do
        local lay = layers[key]
        local list = {}
        for p = 1, 8 do
            list[p] = layoutButton(lay.d[p])
            local li = TC_LAYER[key]
            if li then
                local col = (li - 1) * 8 + p - 1
                local w = tcw[col]
                if w and TC.frozen[col] == w.sig then list[p].c = col end
            end
        end
        hud.L[key] = list
        if lay.ov then ov[key] = lay.ov end
    end
    if next(ov) ~= nil then hud.ov = ov end   -- omitted when nothing overrides (an empty table would encode as [])
    return hud
end

---------------------------------------------------------------------------------------------------
-- STATE (actionbar.hudS)
---------------------------------------------------------------------------------------------------

local STATE_WINDOW = 0.5      -- at most one state emit (= one flush) per window; trailing edge kept
local autoAttack = false      -- PLAYER_ENTER_COMBAT / PLAYER_LEAVE_COMBAT (the Interact button's flash)
local autoRepeat = false      -- START_ / STOP_AUTOREPEAT_SPELL: Auto Shot, Shoot, wands (hudS.ar; Home's big controller)
local glowing = {}            -- spellID -> true, from SPELL_ACTIVATION_OVERLAY_GLOW_SHOW / _HIDE
local stateSlots = {}         -- action slots of the 4 state layers, for the range poll and the GCD sample
local statePets = {}          -- pet-bar slots of the state layers, for the range poll (the user, 2026-11-08: "some of my spells disregard the range")
local stateFight = {}         -- the in-combat spells' ids (hudS.fs), for the range poll
local loggedIn = false

-- The GCD flag is SAMPLED INSIDE the SPELL_UPDATE_COOLDOWN handler. isOnGCD is Nilable and documented
-- "do not trust this field unless responding to a SPELL_UPDATE_COOLDOWN event"
-- (spellshareddocumentation.lua:30), and buildState only ever runs later, from a C_Timer. So the state
-- never reads the flag itself for a sampled slot; a nil read is UNKNOWN and never means "not the GCD"
-- (that turned every GCD into a false cooldown: cd=1, 50% dim, a dashed estimate sweep).
local gcdOf = {}              -- slot -> true / false as sampled in the handler (current state slots only)
local gcdKnown, gcdRunning = false, false   -- whether the last trusted sample saw ANY slot on the GCD

local function sampleGCD()
    local fresh, anyBool, anyTrue = {}, false, false
    local gs, gd = nil, nil                                     -- b-bar-gcd: a plain start / length (out of combat)
    for _, s in ipairs(stateSlots) do
        local cd = cooldownOf(s)
        local v = WC.ABSENT
        if cd then v = tfield(cd, "isOnGCD") end
        if v == true or v == false then
            fresh[s] = v
            anyBool = true
            if v then
                anyTrue = true
                if not gd then
                    local a, b = num(tfield(cd, "startTime")), num(tfield(cd, "duration"))
                    if a and b and b > 0 and b <= 3 then gs, gd = a, b end
                end
            end
        elseif gcdOf[s] ~= nil then
            fresh[s] = gcdOf[s]           -- nil even inside the handler: unknown, keep the last sample
        end
    end
    gcdOf = fresh                         -- slots out of view are forgotten, never left stale
    if anyBool then gcdKnown, gcdRunning = true, anyTrue end
    -- b-bar-gcd: a GCD seen while none runs (the last one has RUN OUT by its time, no "not active" read needed) starts a new one
    if anyTrue then
        local now = SN(GetTime) or 0
        if gd then WC.gcdLearn = gd end
        local g = WC.gcdRun
        if gs and gd then WC.gcdRun = { s = gs, d = gd }
        elseif not g or now >= g.s + g.d - 0.05 then WC.gcdRun = { s = now, d = WC.gcdLearn or 1.5 } end
    end
end

-- Is this ACTIVE cooldown only the GCD?
local function onGCD(s, cd)
    local g = gcdOf[s]
    if g ~= nil then return g end
    -- Never sampled (a page or override bar that just came into view): if the last trusted sample saw
    -- no GCD running, an active cooldown is a real one. Otherwise only an explicit false counts as
    -- "not the GCD"; nil / a sentinel is unknown, and unknown never claims a cooldown.
    if gcdKnown and not gcdRunning then return false end
    return tfield(cd, "isOnGCD") ~= false
end

-- The live look of a LIVE scripted button (see LIVE): the icon it is showing right now.
local function liveIcon(d, hasTarget)
    if d.fx == "inspect" then
        local sai = field(d.btn, "SpecialActionIcon")
        local a = realStr(MS(sai, "GetAtlas"))
        if a and a:sub(1, 10) == "crosshair_" then return "atlas:" .. a end
        -- the raid-marker sheet shows only while LB/RB is held, when the app shows another layer:
        -- report Blizzard's own no-modifier formula (mainactionbarframe.lua UpdateInspectIcon)
        return hasTarget and "atlas:crosshair_inspect_32" or "atlas:crosshair_unableinspect_32"
    end
    return iconOf(d.btn)
end

local function buttonState(d, combat, hasTarget)
    local o = { p = d.p }       -- p keeps every entry a JSON object (an empty table encodes as [])
    if d.k == "" or d.k == "fixed" then return o end
    if d.k == "pet" then
        local id = d.s
        local u = S(_G.GetPetActionSlotUsable, id)
        if u == true or u == false then o.u = bit01(u) end
        local r = PCALL(_G.GetPetActionInfo, id)
        if r[1] then
            o.chk = bit01(SV(r[5]) == true)
            if hasTarget and SV(r[9]) == true then o.r = bit01(SV(r[10]) == true) end
        end
        local c = PCALL(_G.GetPetActionCooldown, id)
        if c[1] then
            local a, b = num(SV(c[2])), num(SV(c[3]))
            if b then
                o.cd = bit01(b > 0)
                if b > 0 and a and not combat then o.st, o.du = a, b end
            end
        end
        return o
    end
    local s = d.s
    local r = PCALL(A("IsUsableAction"), s)            -- isUsable, isLackingResources
    if r[1] then usableMana(o, SV(r[2]), SV(r[3]), spellIdOf(d)) end
    if hasTarget then
        -- b-melee-range on the bars too (the user, 2026-11-10: "Yeah"): a melee spell with no range of its own reads the close check
        local msid = spellIdOf(d)
        local v
        if msid and type(WC.isMeleeNoRange) == "function" and WC.isMeleeNoRange(msid) then v = WC.spellRange(msid, "target")
        else v = S(A("IsActionInRange"), s) end
        if v == true then o.r = 1 elseif v == false then o.r = 0 end
    end
    local cd = cooldownOf(s)
    if cd then
        local act = tfield(cd, "isActive") == true
        local gcdNow = act and onGCD(s, cd)
        local on = act and not gcdNow
        o.cd = bit01(on)
        -- b-bar-gcd (the user, 2026-11-10: the GCD on every button, not only the In-combat ones): this slot is on the GCD now; the
        -- sweep's start / length ride hudS.gd (one for all)
        if gcdNow then o.g = 1 end
        if on and not combat then
            local a, b = num(tfield(cd, "startTime")), num(tfield(cd, "duration"))
            if a and b then o.st, o.du = a, b end
        end
    end
    local ch = chargesOf(s)
    if ch then
        local mc = num(tfield(ch, "maxCharges"))
        if mc and mc > 1 then o.ch = num(tfield(ch, "currentCharges")) end
    end
    if d.k == "item" and d.id then
        local cf, sf = A("IsConsumableAction"), A("IsStackableAction")
        if (cf == nil and sf == nil) or S(cf, s) == true or S(sf, s) == true then
            o.cnt = num(S(api("C_Item", "GetItemCount"), d.id))
        end
    end
    local sid = spellIdOf(d)
    local glow = false
    if sid then
        glow = glowing[sid] == true
            or S(api("C_SpellActivationOverlay", "IsSpellOverlayed"), sid) == true
    end
    o.gl = bit01(glow)
    o.chk = bit01(S(A("IsCurrentAction"), s) == true or S(A("IsAutoRepeatAction"), s) == true)
    o.eq = bit01(S(A("IsEquippedAction"), s) == true)
    return o
end

-- BARS USABLE: false while a window owns the controller (an NPC dialog, the bags, any menu). The HUD then
-- collapses (smaller buttons, no prompts) and LT/RT stop switching layers (mainactionbarframe.lua
-- AreActionBarsUsable, holdbindings.lua IsLeft/RightModifierDown). Blizzard wires the change through a
-- closure made at init (BindToCoreBindingActive), so a hook on the frame method would never fire, and
-- adding to its listener list would run us inside its secure path. So: read it, and poll it (below).
local function ibmOf()
    local gsu = rawget(_G, "GamepadSharedUtility")
    if type(gsu) ~= "table" then return nil end
    local ibm = gsu.InputBindingManager                      -- mainactionbarframe.lua's path
    if type(ibm) ~= "table" and type(gsu.BindingStack) == "table" then
        ibm = gsu.BindingStack.InputBindingManager           -- the legend's path
    end
    if type(ibm) ~= "table" or type(ibm.IsOnlyCoreBindingSetActive) ~= "function" then return nil end
    return ibm
end

WC.hudBuSource = nil
local function barsUsable()
    local ibm = ibmOf()
    if ibm then
        local v = S(function() return ibm:IsOnlyCoreBindingSetActive() end)
        if v == true or v == false then WC.hudBuSource = "ibm"; return v end
    end
    -- Fallback, what the player sees: Blizzard collapses the ACTIVE bar's buttons to 32 units while a
    -- window owns the pad (40 expanded; actionbarstyles.lua). Read-only getters only.
    local bar = MS(pageUnit(), "GetActiveBar")
    local btns = field(bar, "actionButtons")
    local b1 = type(btns) == "table" and btns[1] or nil
    local w = num(MS(b1, "GetWidth"))
    if w then WC.hudBuSource = "width"; return w > 36 end
    WC.hudBuSource = "none"
    return nil
end

-- SWING-BEGIN (nbar5; tools/test_swing_dual.py runs this block on its own: it uses only WC's readers and the game's globals)
-- The swing timer (user, 2026-09-29): PLAYER_SWING(duration, type 0 main / 1 off / 2 ranged) is Forever's
-- own swing signal (Blizzard_SwingTimer uses it) and carries no secret flags. The last swing of each type
-- is kept; hudS.sw names ONE: the most recent, Auto Shot (ranged) whenever it is running (user: one line).
-- s = GetTime() the swing started (the app maps the game clock), d = its duration. s changes every swing,
-- so each swing is one state doc, batched in the 0.5 s window like everything else.
-- nbar5 SPLIT SWING TIMERS (the user, 2026-11-16: "Dual weilding needs split swing timers for each weapon"): with a weapon in the off
-- hand, hudS.sw = the MAIN hand's swing (k 0) and hudS.so = the OFF hand's (k 1), each reset by its own PLAYER_SWING with its own
-- length. The off hand counts as held when UnitAttackSpeed("player")'s 2nd return is over 0 (Blizzard_SwingTimer's HasOffHandWeapon);
-- when that read is not plain, an off-hand swing still running (or just due) stands in. Auto Shot running = the one ranged line, as before.
-- Haste: a running swing is rescaled when the weapon's speed changes (UNIT_ATTACK_SPEED; its share done kept, its length times
-- new / old speed) - the game's own bar waits for the next swing; the next PLAYER_SWING carries the hasted length either way.
-- A hand swapped mid-fight (WEAPON_SLOT_CHANGED, as Blizzard_SwingTimer's ResetSwingTimerForEquippedWeapon; PLAYER_EQUIPMENT_CHANGED on
-- slot 16 / 17): its RUNNING swing starts again now at the weapon now held; an off hand with no weapon now drops its swing.
do
    local swings = {}            -- [0 main / 1 off / 2 ranged] = { s = start (GetTime), d = its length, sp = UnitAttackSpeed's then }

    -- UnitAttackSpeed("player")'s [n]th return (1 main, 2 off): a number; 0 = none (absent: no off-hand weapon); nil = not plain
    local function speed(n)
        local v = S(function() return (select(n, UnitAttackSpeed("player"))) end)
        if type(v) == "number" then return v end
        if v == WC.ABSENT then return 0 end
        return nil
    end

    -- a weapon in the off hand now (true / false)
    local function offHeld(now)
        local o = speed(2)
        if o ~= nil then return o > 0 end
        local r = swings[1]
        return r ~= nil and now < r.s + 2 * r.d
    end

    local function pickSwing(now)
        local r = swings[2]
        if r and now < r.s + r.d + 0.3 then return 2, r end
        local best, bk
        for k, v in pairs(swings) do
            if not best or v.s > best.s then best, bk = v, k end
        end
        return bk, best
    end

    function WC.swingNote(dur, kind)
        local d, k = SN(function() return tonumber(dur) end), SN(function() return tonumber(kind) end)
        if not d or not k or d <= 0 then return end
        swings[k] = { s = SN(GetTime) or 0, d = d, sp = (k == 0 or k == 1) and speed(k + 1) or nil }
    end

    -- UNIT_ATTACK_SPEED (player): a running hand's swing follows its weapon's new speed
    function WC.swingSpeed()
        local now = SN(GetTime) or 0
        for k = 0, 1 do
            local r = swings[k]
            local sp = speed(k + 1)
            if r and r.sp and r.sp > 0 and sp and sp > 0 and math.abs(sp - r.sp) > 0.001 and now < r.s + r.d then
                local f = (now - r.s) / r.d
                local d = r.d * sp / r.sp
                swings[k] = { s = now - f * d, d = d, sp = sp }
            end
        end
    end

    -- a weapon swapped (WEAPON_SLOT_CHANGED, or PLAYER_EQUIPMENT_CHANGED with [slot] 16 / 17; nil = both hands)
    function WC.swingWeapons(slot)
        local now = SN(GetTime) or 0
        for k = 0, 1 do
            local r = swings[k]
            if r and (slot == nil or slot == 16 + k) then
                local sp = speed(k + 1)
                if k == 1 and sp == 0 then swings[1] = nil
                elseif sp and sp > 0 and now < r.s + r.d then swings[k] = { s = now, d = sp, sp = sp } end
            end
        end
    end

    local function pack(k, r)
        return { k = k, s = math.floor(r.s * 1000 + 0.5) / 1000, d = math.floor(r.d * 100 + 0.5) / 100 }
    end

    -- hudS.sw, hudS.so (nil = none) at [now]
    function WC.swingDoc(now)
        local r, m, o = swings[2], swings[0], swings[1]
        local ranged = r ~= nil and now < r.s + r.d + 0.3
        if not ranged and (m or o) and offHeld(now) then
            return m and pack(0, m) or nil, o and pack(1, o) or nil
        end
        local k, v = pickSwing(now)
        if not v then return nil end
        return pack(k, v), nil
    end
end
-- SWING-END

-- The cast bar (user 2026-09-30, LATER item 21): the player's own cast / channel, for the app's one bottom bar
-- (grey = swing, gold = cast). UnitCastingInfo / UnitChannelInfo are secret only for units that are NOT the
-- player or pet (SecretWhenUnitSpellCastRestricted), so "player" should be plain in combat: MEASURED here --
-- the first unreadable value sends ONE cap doc (hudCast first = dropped), the first good one (first = ok).
-- hudS.cs = { k = "c" cast | "h" channel, s = start, e = end } (GetTime seconds) while it runs;
-- hudS.ce = { x = 1 done / 0 interrupted or failed, t = when } for 2 s after it ends.
-- f-cast-bar-art (the game's own bar look): cs.n = 1 when the cast cannot be interrupted (UnitCastingInfo's 8th /
-- UnitChannelInfo's 7th return, read through S() and compared after it), ce.h = 1 when a CHANNEL ended (its own finish).
-- f-cast-name: cs.nm = the cast's name, cs.i = its icon (texture file ID), for the bar's centred name and its icon.
local castNow, castEnd = nil, nil
-- nbar37: the shown cast's castGUID (kept here, never on the wire: hudS.cs is castNow itself)
local castGuid = nil
-- nbar39: the outline's own marks beside castNow: `flash` an instant's moment { id, i, t }; `glow` a cast whose times read nothing plain
-- (its spell from the event alone) { id, i, g, k, t }
local castMk = { flash = nil, glow = nil }
WC.hudCastSeen, WC.hudCastDropped = 0, 0
-- nbar37: the swing timer's spells - Auto Shot, Auto Attack, Shoot: their words never start or end the cast shown
WC.autoShotIds = WC.autoShotIds or { [75] = true, [6603] = true, [5019] = true }
WC.hudCastNow = function() return castNow end                      -- the off-device tests' handle (read only)
WC.hudCastEnd = function() return castEnd end

local function castTimes(fn)
    local st = SN(function() return select(4, fn("player")) end)
    local en = SN(function() return select(5, fn("player")) end)
    return st, en
end

local function noteCast(event, guid, sid)
    local now = SN(GetTime) or 0
    local g = realStr(SV(guid))
    local id = SN(function() return sid end)
    if id and WC.autoShotIds[id] then return end                      -- nbar37: the swing timer's, never the cast bar's
    -- nbar39: the outline's marks, before the cast bar's own words below (they may return early)
    local gl = castMk.glow
    local glOwn = gl and ((g and gl.g and g == gl.g) or (not (g and gl.g) and (not id or not gl.id or id == gl.id)))
    if event == "UNIT_SPELLCAST_SUCCEEDED" and id then
        -- an instant: no cast of its own shown (none at all, or another's) -> its moment's outline; the shown cast's own SUCCEEDED: none
        local own = (castNow and ((castNow.id and id == castNow.id) or (g and castGuid and g == castGuid))) or (gl and glOwn)
        if not own then
            castMk.flash = { id = id, i = num(S(api("C_Spell", "GetSpellTexture"), id)), t = now }
        end
    end
    if gl and glOwn and (event == "UNIT_SPELLCAST_STOP" or event == "UNIT_SPELLCAST_CHANNEL_STOP" or event == "UNIT_SPELLCAST_INTERRUPTED"
        or event == "UNIT_SPELLCAST_FAILED" or (event == "UNIT_SPELLCAST_SUCCEEDED" and gl.k == "c")) then
        castMk.glow = nil
    end
    if event == "UNIT_SPELLCAST_START" or event == "UNIT_SPELLCAST_DELAYED"
        or event == "UNIT_SPELLCAST_CHANNEL_START" or event == "UNIT_SPELLCAST_CHANNEL_UPDATE" then
        local ch = event:find("CHANNEL", 1, true) ~= nil
        local fn = ch and _G.UnitChannelInfo or _G.UnitCastingInfo
        if type(fn) ~= "function" then return end
        WC.hudCastSeen = WC.hudCastSeen + 1
        local st, en = castTimes(fn)
        if not st or not en or en <= st then
            -- nbar39: no plain times (no cast bar), but the button's outline still: the event's own spell, until its own end word
            if id and (event == "UNIT_SPELLCAST_START" or event == "UNIT_SPELLCAST_CHANNEL_START") then
                castMk.glow = { id = id, i = num(S(api("C_Spell", "GetSpellTexture"), id)), g = g, k = ch and "h" or "c", t = now }
            end
            WC.hudCastDropped = WC.hudCastDropped + 1
            if WC.hudCastDropped == 1 then WC.emit({ type = "cap", hudCast = { first = "dropped", ev = event } }) end
            return
        end
        if WC.hudCastSeen - WC.hudCastDropped == 1 then
            WC.emit({ type = "cap", hudCast = { first = "ok", ev = event, d = (en - st) / 1000 } })
        end
        castNow = { k = ch and "h" or "c", s = math.floor(st + 0.5) / 1000, e = math.floor(en + 0.5) / 1000 }
        if S(function() return select(ch and 7 or 8, fn("player")) end) == true then castNow.n = 1 end
        -- f-cast-name: the cast's name and icon (UnitCastingInfo / UnitChannelInfo's 1st and 3rd returns; plain for "player")
        -- the bar shows the cast's DISPLAY text (2nd return), as the game's own cast bar does: a quest container's
        -- "Opening - No Text" has an empty display text, so the bar stays blank (the user, 2026-11-19); the
        -- internal name is only the fallback when no display text is given at all (nil)
        local tx = S(function() return select(2, fn("player")) end)
        -- 1504 merge: S answers its ABSENT / THREW sentinel (a one-byte string) for a nil or a throw, never nil itself, so those
        -- count as "no display text" here (the name fallback); an empty "" (and a secret) stay blank
        if tx == WC.ABSENT or tx == WC.THREW then tx = nil end
        if type(tx) == "string" then castNow.nm = realStr(tx)
        else castNow.nm = realStr(S(function() return (fn("player")) end)) end
        castNow.i = SN(function() return select(3, fn("player")) end)
        -- nbar37: its spell (UnitCastingInfo's 9th / UnitChannelInfo's 8th return; plain for "player") for Home's casting outline, and
        -- its castGUID (the event's) to tell its own words from another cast's
        castNow.id = SN(function() return select(ch and 8 or 9, fn("player")) end)
        -- nbar39: an id / icon that reads nothing plain (nil, or secret through SN): the event's own spellID, and that spell's texture
        if not castNow.id and id then castNow.id = id end
        if not castNow.i and castNow.id then castNow.i = num(S(api("C_Spell", "GetSpellTexture"), castNow.id)) end
        castMk.glow = nil
        castGuid = g
        castEnd = nil
    elseif not castNow then
        return
    elseif now < castNow.e + 0.5 and ((g and castGuid and g ~= castGuid) or (not (g and castGuid) and id and castNow.id and id ~= castNow.id)) then
        -- nbar37 (the hunter's Aimed Shot opener with Auto Shot): a word for ANOTHER cast (its castGUID, or with none its spell) leaves
        -- the one shown alone - while that one is still within its own time (past it, any word ends it: never stuck)
        return
    elseif event == "UNIT_SPELLCAST_INTERRUPTED" or event == "UNIT_SPELLCAST_FAILED" then
        -- nbar18 (the top bar's review): a FAILED / INTERRUPTED of ANOTHER press while this cast runs (a spell pressed mid-cast: "Another
        -- action is in progress" - the game's own bar checks its castID) leaves this one alone: the player's cast read again with the
        -- same start is still running (a plain read of the player's own cast, as above)
        local fn = (castNow.k == "h") and _G.UnitChannelInfo or _G.UnitCastingInfo
        if type(fn) == "function" then
            local st = castTimes(fn)
            if st and math.floor(st + 0.5) / 1000 == castNow.s then return end
        end
        -- (f: a failure, not an interrupt - the top bar's word; never in the state document, which copies x / t / h only)
        castNow, castEnd = nil, { x = 0, t = now, h = castNow.k == "h" and 1 or nil, f = (event == "UNIT_SPELLCAST_FAILED") and 1 or nil }
    elseif event == "UNIT_SPELLCAST_SUCCEEDED" and castNow.k == "c" then
        castNow, castEnd = nil, { x = 1, t = now }
    elseif event == "UNIT_SPELLCAST_STOP" or event == "UNIT_SPELLCAST_CHANNEL_STOP" then
        -- a channel ends with STOP whether it ran out or was cut; a cast's STOP after SUCCEEDED never gets here
        local done = now >= castNow.e - 0.15
        castNow, castEnd = nil, { x = done and 1 or 0, t = now, h = castNow.k == "h" and 1 or nil }
    end
end

-- b-melee-range (the user, 2026-11-10: Raptor Strike "shouldn't be showing in range when im 40 yards away"; the Thor's log: its state
-- never once said out of range, Arcane Shot's did): a spell with NO range of its own (a next-swing melee attack: maxRange 0) is answered
-- "in range" by the game at any distance. For a harmful one the game's close-distance check stands in (CheckInteractDistance index 3, the
-- duel distance: a few yards, as Forever Range uses it); a spell with a range, or no plain answer, keeps the game's own reading.
WC.meleeNoRange = WC.meleeNoRange or {}
function WC.isMeleeNoRange(id)
    local m = WC.meleeNoRange[id]
    if m == nil then
        local ok, si = CALL(function() return C_Spell.GetSpellInfo(id) end)
        local mx = ok and type(si) == "table" and num(tfield(si, "maxRange")) or nil
        local harm = S(api("C_Spell", "IsSpellHarmful"), id) == true
        m = (mx ~= nil and mx <= 0 and harm) and true or false
        WC.meleeNoRange[id] = m
    end
    return m
end
function WC.spellRange(id, unit)
    local fr = api("C_Spell", "IsSpellInRange") or _G.IsSpellInRange
    local m = WC.isMeleeNoRange(id)
    if m and type(_G.CheckInteractDistance) == "function" then
        local v = S(_G.CheckInteractDistance, unit, 3)
        if v == true or v == false then return v end
    end
    return S(fr, id, unit)
end
-- b-combat-bar-states: one SPELL's state, by id (an In-combat spell has no bar slot): the same fields a bar slot's state carries
local function spellState(id, hasTarget)
    local o = { i = id, ct = castMs(id) }
    local r = PCALL(api("C_Spell", "IsSpellUsable") or _G.IsUsableSpell, id)          -- isUsable, insufficientPower
    if r[1] then usableMana(o, SV(r[2]), SV(r[3]), id) end
    if hasTarget then
        local v = WC.spellRange(id, "target")                  -- b-melee-range
        if v == true or v == 1 then o.r = 1 elseif v == false or v == 0 then o.r = 0 end
    end
    o.chk = bit01(S(api("C_Spell", "IsCurrentSpell") or _G.IsCurrentSpell, id) == true
        or S(api("C_Spell", "IsAutoRepeatSpell") or _G.IsAutoRepeatSpell, id) == true)
    return o
end

local function buildState()
    local combat = S(InCombatLockdown) == true
    local hasTarget = S(UnitExists, "target") == true
    local layers = resolveAll(pageUnit())
    local L, slots, pets, sids = {}, {}, {}, {}
    for _, key in ipairs(STATE_LAYERS) do
        local list = {}
        for p = 1, 8 do
            local d = layers[key].d[p]
            list[p] = buttonState(d, combat, hasTarget)
            if d.k ~= "" and d.k ~= "fixed" and d.k ~= "pet" and (d.s or 0) > 0 then
                slots[#slots + 1] = d.s
                sids[d.s] = spellIdOf(d)                         -- b-melee-range: the poll's spell per slot
            elseif d.k == "pet" and (d.s or 0) > 0 then
                pets[#pets + 1] = d.s
            end
        end
        L[key] = list
    end
    stateSlots = slots
    statePets = pets
    WC.slotSid = sids
    local edgeIn = WC.regenEdge == "in" and ((SN(GetTime) or 0) - (WC.regenEdgeAt or 0)) < 1
    local st = { c = combat or edgeIn, aa = autoAttack == true, ar = autoRepeat == true, L = L }
    do                                                          -- b-bar-gcd: the running GCD (game time) for the flagged slots
        local g, now = WC.gcdRun, SN(GetTime) or 0
        if g and now < g.s + g.d then st.gd = { s = math.floor(g.s * 1000 + 0.5) / 1000, d = math.floor(g.d * 1000 + 0.5) / 1000 } end
    end
    if castNow then st.cs = castNow
    elseif castEnd and (SN(GetTime) or 0) - castEnd.t < 2 then
        st.ce = { x = castEnd.x, t = math.floor(castEnd.t * 1000 + 0.5) / 1000, h = castEnd.h }
    end
    if combat then
        st.sw, st.so = WC.swingDoc(SN(GetTime) or 0)          -- nbar5: so = the off hand's swing while dual wielding
    end
    local bu = barsUsable()
    if bu ~= nil then st.bu = bit01(bu) end   -- 0 = a window owns the pad: draw collapsed, base layer only
    -- b-combat-bar-states (the user on 1.0.8-test2): the IN-COMBAT spells drawn over Home's bars in a fight are not bar slots, so the
    -- game's per-slot state never covered them. hudS.fs = their state by spell id, the bars' own fields: u usable, m not enough mana
    -- (the blue tint), r in range (with a target), chk selected for casting (waiting for a target / auto-repeat / next swing)
    local okf, fspells = pcall(function() return type(WC.padMapFightSpells) == "function" and WC.padMapFightSpells() or nil end)
    if not (okf and type(fspells) == "table") then okf, fspells = true, {} end
    -- cb18: the tap-to-cast bar's spells too (its slots' not enough power blue, out of range red, not usable dim; the range poll's)
    local okc, cbs = pcall(function() return type(WC.castBarStateSpells) == "function" and WC.castBarStateSpells() or nil end)
    if okc and type(cbs) == "table" and #cbs > 0 then
        local seen, all = {}, {}
        for _, id in ipairs(fspells) do if not seen[id] then seen[id] = true; all[#all + 1] = id end end
        for _, id in ipairs(cbs) do if not seen[id] then seen[id] = true; all[#all + 1] = id end end
        fspells = all
    end
    if #fspells > 0 then
        local fs = {}
        for _, id in ipairs(fspells) do fs[#fs + 1] = spellState(id, hasTarget) end
        st.fs = fs
        stateFight = fspells
    else
        stateFight = {}
    end
    -- hudS.F: the live look of the LIVE scripted buttons, keyed "<layer><p>" (n5, n6, fr6, fr7, ho6, ho7,
    -- sc6): e = enabled 0/1 (0 = draw it as the disabled / empty slot), i = the icon it shows now.
    local F = {}
    for _, key in ipairs(LAYERS) do
        for p = 1, 8 do
            local d = layers[key].d[p]
            if d.live then
                local o = { e = bit01(MS(d.btn, "IsEnabled") == true) }
                if d.live:find("i", 1, true) then o.i = liveIcon(d, hasTarget) end
                F[key .. p] = o
            elseif d.k == "macro" and (d.s or 0) > 0 then
                -- a MACRO's icon follows its conditionals ([combat], [mod], targets): #showtooltip macros flip
                -- when a fight starts (Spellbook's combat buttons, 2026-10-01). The layout's icon is the one at
                -- snapshot time, so the live one rides the state doc and is re-read on REGEN / UPDATE_MACROS.
                local ic = texVal(S(A("GetActionTexture"), d.s))
                if ic then F[key .. p] = { e = 1, i = ic } end
            end
        end
    end
    if next(F) ~= nil then st.F = F end
    return st
end

local lastStateKey, lastStateAt = nil, -1e9
local trailingArmed, forcePending, stateQueued = false, false, false
WC.hudStateEmits = 0

-- Build, diff and send the state doc. force = send even if unchanged (heartbeat recovery).
local function emitState(force)
    if not loggedIn then return false end
    local now = SN(GetTime) or 0
    local since = now - lastStateAt
    if since < STATE_WINDOW - 1e-6 then
        -- inside the window: never drop, never send early -- deliver at the window's end
        if force then forcePending = true end
        if not trailingArmed then
            trailingArmed = true
            C_Timer.After(STATE_WINDOW - since, function()
                trailingArmed = false
                local f = forcePending
                forcePending = false
                emitState(f)
            end)
        end
        return false
    end
    local ok, st = pcall(buildState)
    if not ok then noteError(st); return false end
    -- fb1: each field encoded once (WC.encodeParts): the key from them, the sent state from the same parts and the clock
    local parts = WC.encodeParts and WC.encodeParts(st) or {}
    local key = WC.encodeWith and WC.encodeWith(st, parts) or WC.encode(st)   -- g is added after, so the diff ignores the clock
    if key == lastStateKey and not force then return false end
    st.g = now
    lastStateKey, lastStateAt = key, now
    WC.hudStateEmits = WC.hudStateEmits + 1
    local out = { type = "full", v = WC.VERSION, actionbar = { hudS = st } }
    if WC.encodeWith then
        WC.send(WC.encodeWith(out, { actionbar = '{"hudS":' .. WC.encodeWith(st, parts) .. '}' }))
    else
        WC.send(WC.encode(out))
    end
    WC.push()
    return true
end

-- Many events in one frame -> one build.
-- b-cast-bar-late (the user on 1.0.8-test2: "The cast bar starts really delayed at like 25%"): a cast's or channel's START goes out AT
-- ONCE, outside the 0.5 s state window (that window alone was a 2 s cast's first 25%); the bar's position is the game's own clock
-- (UnitCastingInfo's start / end), so it is right however late it lands. At most one extra send per cast.
local function emitCastNow()
    lastStateAt = -1e9
    emitState(true)
end
-- nbar11 THE FIGHT'S EDGES AT ONCE (REGEN, auto-attack, auto-repeat): the next frame's build goes out outside the 0.5 s window, so the
-- app's band slides up with the add-on's Wings (about 40-90 ms, not up to 0.6 s). WC.regenEdge "in" from PLAYER_REGEN_DISABLED until
-- ENABLED: the state says the fight even where the handler ran before the lockdown (hudS.c) - for 1 s at most (it only bridges the
-- frames before InCombatLockdown reads true; a missed ENABLED never leaves a fight standing). One extra send per edge at most
function WC.stateEdge(ev)
    if ev == "PLAYER_REGEN_DISABLED" then WC.regenEdge, WC.regenEdgeAt = "in", SN(GetTime) or 0
    elseif ev == "PLAYER_REGEN_ENABLED" then WC.regenEdge = nil end
    WC.edgeDue = true
    if not loggedIn then return end
    C_Timer.After(0, function()
        if not WC.edgeDue then return end
        WC.edgeDue = false
        lastStateAt = -1e9
        emitState(false)
    end)
end

local function requestState()
    if stateQueued or not loggedIn then return end
    stateQueued = true
    C_Timer.After(0, function()
        stateQueued = false
        emitState(false)
    end)
end

---------------------------------------------------------------------------------------------------
-- collectActionBar: legacy rows + the hud layout (Core.lua's WC.snapshot calls this)
---------------------------------------------------------------------------------------------------

local lastHudJson = nil

function WC.collectActionBar()
    local slots = {}
    for i = 1, NUM_SLOTS do
        local r = slotInfo(i)
        if r then slots[#slots + 1] = r end
    end
    local ok, hud = pcall(buildHud)
    if not ok then
        noteError(hud)
        hud = { v = 1, ok = false }
    end
    local json = WC.encode(hud)
    if json ~= lastHudJson then
        lastHudJson = json
        requestState()          -- new layout -> the state must follow it
    end
    return {
        slots = slots,
        combat = S(InCombatLockdown),
        page = SN(GetActionBarPage),
        hud = hud,
    }
end

-- A layout event Core.lua does not know about: re-snapshot only if OUR layout changed, so that
-- legacy-row churn is not flushed on these events.
-- FLUSH BUDGET: WC.snapshot is a FULL Core snapshot (action bar + player + map + bags + equipped, then
-- a push), so at most ONE per LAYOUT_WINDOW from here; a change inside the window is re-checked when
-- the window ends (trailing edge: delivered late, never dropped).
local LAYOUT_WINDOW = 1.0
local lastLayoutSnapAt, layoutTrailing = -1e9, false
WC.hudLayoutSnaps = 0

local function layoutCheck()
    local ok, hud = pcall(buildHud)
    if not ok then noteError(hud); return end
    if WC.encode(hud) ~= lastHudJson and type(WC.snapshot) == "function" then
        local now = SN(GetTime) or 0
        local since = now - lastLayoutSnapAt
        if since < LAYOUT_WINDOW - 1e-6 then
            if not layoutTrailing then
                layoutTrailing = true
                C_Timer.After(LAYOUT_WINDOW - since, function()
                    layoutTrailing = false
                    layoutCheck()             -- rebuilt then: skipped if Core already carried it
                end)
            end
            return
        end
        lastLayoutSnapAt = now
        WC.hudLayoutSnaps = WC.hudLayoutSnaps + 1
        WC.snapshot("hud")      -- Core re-collects through collectActionBar, which records it
    end
    requestState()
end

local layoutQueued = false
-- Default delay 0.1 s: Blizzard updates the Interact icon with RunNextFrame and applies override
-- bars in its own handlers for the same events, so read a couple of frames later.
local function layoutSoon(delay)
    if layoutQueued or not loggedIn then return end
    layoutQueued = true
    C_Timer.After(delay or 0.1, function()
        layoutQueued = false
        layoutCheck()
    end)
end

-- The LIVE face looks (hudS.F) follow the target and the soft target. They are STATE (0.5 s budget),
-- never layout. Blizzard refreshes them a frame later (RunNextFrame in UpdateInteractIcons; the
-- targeting bars in their own handlers), so the state is read 0.1 s after the event.
local faceQueued = false
local function faceSoon()
    if faceQueued or not loggedIn then return end
    faceQueued = true
    C_Timer.After(0.1, function()
        faceQueued = false
        requestState()
    end)
end

---------------------------------------------------------------------------------------------------
-- HIDE / SHOW (the minimap-style contract: alpha only, our own flag, fail open on /reload)
---------------------------------------------------------------------------------------------------

local hookedShow, hookedPage, wrapped = false, false, false
local lastHookPage = nil

local function onShowHook(frame)
    if WC.hudHidden or WC.nbarOn then setAlpha(frame, 0) end      -- nbar1: the Nintendo bar keeps the stock bar at 0 too
end

local function onPageHook()
    local p = currentPage(pageUnit())
    if p ~= lastHookPage then          -- the special-page skip recurses: dedupe on the real page
        lastHookPage = p
        layoutSoon(0)
    end
end

local function installHooks()
    local mf = mainFrame()
    if mf == nil then return end
    if not hookedShow and S(InCombatLockdown) == false then
        hookedShow = MS(mf, "HookScript", "OnShow", onShowHook) ~= WC.THREW
    end
    if not hookedPage and type(hooksecurefunc) == "function" then
        local pu = pageUnit()
        if pu ~= nil and type(field(pu, "SetCurrentPage")) == "function" then
            -- never AddPageChangeCallback: Blizzard runs those inline and would run tainted
            hookedPage = (pcall(hooksecurefunc, pu, "SetCurrentPage", onPageHook))
            lastHookPage = currentPage(pu)
        end
    end
end

-- lg1 THE GAME'S BUTTON LEGEND (GamepadPersistentInputLegend, top left; the owner, 2026-12-23: "the controller tips is showing in the top left
-- again"). Its alpha had two writers: the controller bars' switch here, and Interact, which kept the alpha it found when a room or an NPC
-- window took over and put it back after. Hidden by the switch in between, it came back with the room's end while WC.hudHidden said hidden,
-- so nothing put it away again. Now this is the one keeper: hidden while ANY reason stands, given back once none does. A post-hook puts
-- the 0 back when somebody else writes an alpha meanwhile: no look per frame. Alpha only, free in a fight.
WC.legend = { V = "lg1", room = false, held = false, was = 1, back = 0 }
function WC.legend.apply()
    local G, lg = WC.legend, _G.GamepadPersistentInputLegend
    if type(lg) ~= "table" then return end
    local want = WC.hudHidden == true or WC.nbarOn == true or G.room == true
    if want then
        if not G.held then G.was = num(MS(lg, "GetAlpha")) or 1 end
        G.held = true
        if G.hooked ~= lg and type(hooksecurefunc) == "function" and pcall(hooksecurefunc, lg, "SetAlpha", function(self)
            if not G.held or G.own then return end
            G.own = true
            setAlpha(self, 0)
            G.own, G.back = false, G.back + 1
        end) then G.hooked = lg end
        G.own = true
        setAlpha(lg, 0)
        G.own = false
    elseif G.held then
        G.held = false                        -- first: the hook reads it
        setAlpha(lg, G.was)
    end
end
-- Interact: a room or an NPC window has the controller (on), or nobody has
function WC.legend.hold(on)
    WC.legend.room = on == true
    WC.legend.apply()
end

function WC.hudHide()
    WC.hudHidden = true                       -- flag FIRST: the OnShow hook reads it
    setAlpha(mainFrame(), 0)
    WC.legend.apply()
    layoutSoon(0)
end

function WC.hudShow()
    WC.hudHidden = false                      -- flag FIRST, then restore
    -- nbar1: while the Nintendo bar stands in, the stock bar stays at alpha 0 (its own switch gives it back)
    setAlpha(mainFrame(), WC.nbarOn and 0 or 1)
    WC.legend.apply()
    layoutSoon(0)
end

local function reapplyAlpha()
    if WC.hudHidden or WC.nbarOn then         -- nbar1: the Nintendo bar's stand-in too
        setAlpha(mainFrame(), 0)
        WC.legend.apply()
    end
end

---------------------------------------------------------------------------------------------------
-- nbar1 THE NINTENDO BAR ON THE TOP SCREEN (issue #195, "Adaptative layout for action bars port to main screen": the top screen's
-- action bar set On shows the stock gamepad bar with the stock glyphs; the player wants DS Forever's Nintendo-layout bar there). The
-- user's picks (2026-11-12): a new choice "Nintendo" beside On / Off / Dynamic for the top screen's controller bars (the app's "hud"
-- element; Hub.lua taps "uisw" NBAR_OFF / NBAR_ON -> WC.nbarSet); it REPLACES the stock bar in the same spot - the stock bar at alpha 0
-- (SetAlpha only: the controller keeps casting through it exactly as before), ours shown; the LIVE LAYER only (plain / ZL / ZR /
-- ZL+ZR, switching as the triggers are held, read from the controller's own state as Book.lua's padSet does); each button resolved as
-- a press resolves it (the stock bar's own layer, so a stance / form bar's override is the picture; PadMap's overlay over it where the
-- router casts: the D-pad's DS toolbar, the fight layer's In-combat spells, the faces' fight spells, commands and bindings); display
-- only: plain frames, EnableMouse(false), no secure template, nothing of Blizzard's changed. Each button: its icon, its Nintendo glyph
-- (the game's own Gamepad_Rev_* atlas for the swap layout, Ltr_* for the plain one: the layout setting applies, as Hub's party glyphs),
-- the cooldown and charge sweeps, and the tints of the bars' own state (buttonState / spellState): unusable grey, not enough mana blue
-- (never red), out of range = the GLYPH red (the user's ruling: red is range only).
-- COOLDOWNS IN A FIGHT: GetActionCooldown / GetActionCharges are SecretWhenCooldownsRestricted and Cooldown:SetCooldown /
-- SetCooldownFromExpirationTime are AllowedWhenUntainted (an add-on's call fails); this client's docs give duration OBJECTS for both
-- (C_ActionBar.GetActionCooldownDuration / GetActionChargeDuration, C_Spell.GetSpellCooldownDuration / GetSpellChargeDuration ->
-- Cooldown:SetCooldownFromDurationObject, as Blizzard's own aura buttons do). Not proven on the device: every function feature-detected
-- and pcall'd; without them (or refused) the button is dimmed while its NeverSecret isActive says it cools (no sweep). The route that
-- worked rides one "cap" line (probe "nbarcd") out of a fight and one in a fight per login. A secret is never compared or computed.
---------------------------------------------------------------------------------------------------
-- nbar42 COOLDOWN NUMBERS (PadMap m221, Book b98; the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the
-- tap to cast bar and action bar. My preference is that it hides but others may want it"): the app's Settings > Controller > Buttons
-- "Cooldown numbers" (OFF by default) reaches us as WC.cdnSet (PadMap's fourth-page codes 35 off / 36 on, in memory only). While it is
-- on, each button of our bar (the Nintendo bar and its fight form, the Wings) that is cooling down wears the seconds left in the middle of
-- its icon - white, a thick dark outline, sized from the button: "1m" / "2m" from 60 s (minutes, rounded up), else whole seconds. One
-- FontString per button, made the first time it is needed, its text set only when the shown number changes (NB.cdnTick on the bar's own
-- tick, NB.POLL_S; the strings cached in NB.CDN_TXT). THE TIMES ARE PLAIN ONLY - never a secret read, compared or computed: tcd1's estimate
-- on a trigger place (our own numbers), the bar slot's plain start / length (buttonState, out of a fight), a spell's plain
-- C_Spell.GetSpellCooldown (read inside SPELL_UPDATE_COOLDOWN, when isOnGCD is trusted, by our own small frame registered only while the
-- setting is on), else - its NeverSecret flags saying it cools and not the GCD - the length tcd1 learned (TCD.length) counted from the
-- moment it was first seen cooling. Hidden for the GCD (1.5 s or less), an empty button, and when no length is known (nbar58: a not-usable
-- button cooling its own cooldown wears them too). No CVar
-- (not the game's countdownForCooldowns), no binding, no macro; OFF = no frame registered, no read, no FontString touched.
-- nbar6 MOVABLE HOME'S SWAP (the user's rulings 2026-11-20, SPEC.txt section 6 item 5; PadMap m178): the DS toolbar's icons on the bare
-- D-pad are picked by the router's WORD (padmap dpad `d`: after a swap Left is "map"), never by position (NB.TOOLBAR_BY).
-- nbar7: the fight form "Wings" (NB.TOP / NB.top, after WC.nbarSet), the halves placed by NB.hx / NB.hy (the joined bar: -DX / DX)
-- nbar11: B the square (D-pad) slot, BC the round (face) slot - the band's 40 / 38 units x 1.15; INSET the icon inside its ring; GLYPH the
-- badge at the ring's top-right (GLYPH_AT: its centre from the slot's, circles lower as drawSlot's), FOCUS the glow past the slot
local NB = { V = "nbar60", on = false, built = false, B = 46, BC = 44, INSET = 3.5, GLYPH_AT = { 13.2, 13.2, 9.8 }, FOCUS = 30,
             -- nbar13: the game's controller events after which NB.idx (the held layer's button numbers) is looked up again
             PAD_EV = { "GAME_PAD_CONNECTED", "GAME_PAD_DISCONNECTED", "GAME_PAD_ACTIVE_CHANGED", "GAME_PAD_CONFIGS_CHANGED" },
             PAD_SET = { GAME_PAD_CONNECTED = true, GAME_PAD_DISCONNECTED = true, GAME_PAD_ACTIVE_CHANGED = true, GAME_PAD_CONFIGS_CHANGED = true },
             OFF = 50, DX = 160, GLYPH = 17, Y_DEF = 64, S_MIN = 70, S_MAX = 150, S_STEP = 10,
             POLL_S = 0.05, STATE_S = 0.2, set = 1, acc = 0, accS = 0, probed = {}, stats = nil,
             LAYER_OF = { "n", "lt", "rt", "lr" }, LAYER_WORD = { "", "ZL", "ZR", "ZL+ZR" },
             -- the button a position is, by the game's binding (bar.actionButtons order: D-pad L / U / R / D, face left / top / right / bottom)
             KEY_OF = { "PADDLEFT", "PADDUP", "PADDRIGHT", "PADDDOWN", "PAD3", "PAD4", "PAD2", "PAD1" },
             -- the place of each position in its diamond (D-pad diamond left, face diamond right)
             AT = { { -1, 0 }, { 0, 1 }, { 1, 0 }, { 0, -1 }, { -1, 0 }, { 0, 1 }, { 1, 0 }, { 0, -1 } },
             -- nbar2: the ABXY location "swap" (the Nintendo arrangement, CastView's NINTENDO_FACE_SWAP): X (PAD3) on top, Y (PAD4) on
             -- the left, B (PAD2) at the bottom, A (PAD1) on the right; the D-pad unchanged
             AT_SWAP = { [5] = { 0, 1 }, [6] = { -1, 0 }, [7] = { 0, -1 }, [8] = { 1, 0 } },
             -- PadMap m29's DS toolbar on the bare D-pad (left chat, up radial, right map, down Home's bar): the commands' own icons
             TOOLBAR = { 134332, 134829, 134269, "tex:Interface\\AddOns\\WowCompanion\\Media\\ds_forever_icon" },
             -- nbar6: the same icons by the router's word (PadMap's `d`)
             TOOLBAR_BY = { chat = 134332, radial = 134829, map = 134269, home = "tex:Interface\\AddOns\\WowCompanion\\Media\\ds_forever_icon" },
             dirs = nil }
WC.nbar = NB
WC.nbarOn = false
-- nbar18 HOLD TO CAST (PadMap m190; the user's pick 2026-11-24 "A: corner badge"): a button with a hold spell wears it as a small round
-- badge on the OUTER side of its diamond (the top button's upper left, the left / bottom ones' lower left, the right one's lower right:
-- never over a neighbour's glyph) with its OWN sweep (the game's duration object straight to the swipe, as the big buttons'); when the
-- router runs a hold spell (WC.holdFired, its post-click) the hold spell takes the big face for NB.HOLD_FLASH s. Plain textures on our
-- own frames; nothing secure. (The held press's gold arc is the bottom screen's: the game sees no press until the hold fires.)
-- nbar21 THE HOLD SPELL ON THE TOP SCREEN (PadMap m195; the user on test 1529, 2026-11-24: "When casting a hold spell its not clear, I
-- think it needs to take over the main spell circle until the [GCD] completes following it or if its canceled for whatever reason. Also
-- they look like they are ready to cast in conditions that they are not like when mana is low or its out of range"; "after like .25s
-- of holding I want a charge up circle to appear around the little hold icon"; "that also needs to appear on the top screen ui"), all
-- plain textures of our own (shown / hidden / coloured: legal in fights), reads only:
--   THE BADGE'S STATES: the hold spell's usable / not enough mana / range as the big buttons' (spellState: the same reads) - blue for
--     mana, grey for not usable, its ring RED for out of range only (the 11-10 ruling: red = range);
--   THE CHARGE RING: twelve gold beads round the badge, from 0.25 s held (quick taps show nothing) filling clockwise to the hold point
--     (WC.padMap.holdSecs: where the router's hold is sure), then all bright ("charged") while still held; let go: gone. The press time
--     is the bar's own read of the controller (NB.heldSet, every NB.POLL_S = 0.05 s, the same read as its pressed rings) and only while
--     the router keeps that press (WC.padMapKept: a read of its kept-press attribute) - the lowest-latency legal source here: the app's
--     channel would add its own trip, and the bar already polls the controller;
--   THE TAKEOVER: a release that ran the hold (WC.holdFired) puts the hold spell on the big face (its cooldown / GCD sweep there too) and
--     the tap spell on the badge until the hold's cast and the GCD after it end (WC.holdCast's "cast" / "ok" from PadMap's cast events,
--     WC.gcdRun), at once on "fail", NB.HOLD_FALLBACK s after the last word if nothing more comes (never stuck); it eases back over
--     NB.HOLD_EASE s.
NB.HOLD_R, NB.HOLD_FALLBACK, NB.HOLD_EASE, NB.HOLD_DELAY = 17, 2.0, 0.2, 0.1      -- nbar28: the ring from 0.1 s (was 0.25)
-- nbar25: a queued next-swing hold keeps the face at most this long; the glowing ring's gold (Home's CHARGE / CHARGED / glow)
NB.HOLD_QCAP = 30
-- nbar28: the game's checked gold (the casting ring's yellow), not nbar25's orange { 1, 0.78, 0.3 }
NB.HOLD_GOLD, NB.HOLD_FULL, NB.HOLD_GLOW = { 0.965, 0.84, 0.22 }, { 1, 0.93, 0.5 }, { 0.965, 0.84, 0.22 }
-- nbar28: the glow's three discs beyond the ring's track (units added to its size) and their share of the glow's alpha
NB.HOLD_GLOW_ADD, NB.HOLD_GLOW_A = { 2, 4, 6.5 }, { 1, 0.55, 0.25 }
-- nbar37 (the user: "Could we make the smaller hold to cast ring slightly thinner? It looks chunky"): the ring's track a side (was 3.5:
-- HOLD_R + 7 across), its glow discs above smaller in step (were + 3 / 6 / 10) and still starting at the track's edge
NB.HOLD_RING_W = 2.25
NB.HOLD_OUT = { [0] = { -1, -1 }, [1] = { -1, 1 }, [2] = { 1, 1 } }          -- by the drawn spot: up, left / down, right (y down)
-- nbar31 THE HOLD MORPH: in / back (s; Home's HoldMorph.IN_MS / OUT_MS), the morph from which the checked face takes the look over,
-- the tap's art this much smaller at the full morph
NB.HOLD_MORPH_IN, NB.HOLD_MORPH_OUT, NB.HOLD_MORPH_FACE, NB.HOLD_TAP_SHRINK = 0.18, 0.2, 0.6, 0.4
NB.HOLD_BROWN = { 110 / 255, 89 / 255, 66 / 255 }
NB.HOLD_RING_FADE = 0.4                                                 -- nbar33: the riding charge ring gone by this much of the morph
-- nbar54 THE BEAT: the complete ring still round the badge's corner this long from "charged", then fading over this long (s; Home's
-- HoldCast.FIRE_HOLD_MS / FIRE_FADE_MS)
NB.HOLD_FULL_S, NB.HOLD_FULL_FADE = 0.22, 0.13
function NB.holdSpot(b, lay)
    local a = (lay == "swap" and NB.AT_SWAP[b.p]) or NB.AT[b.p]
    local k = (a[2] == 1 and 0) or (a[1] == 1 and 2) or 1                  -- top / up; right; left / bottom / down
    local o = NB.HOLD_OUT[k]
    local d = b.circle and 0.30 or 0.32
    return o[1] * b.sz * d, -o[2] * b.sz * d
end
function NB.holdBadge(b)
    if b.hb then return b.hb end
    local hb = CreateFrame("Frame", nil, b.top)
    pcall(hb.EnableMouse, hb, false)
    hb:SetSize(NB.HOLD_R, NB.HOLD_R)
    pcall(function() hb:SetFrameLevel(b.top:GetFrameLevel() + 2) end)       -- nbar25: over its glowing ring
    hb.disc = hb:CreateTexture(nil, "OVERLAY", nil, 3)
    hb.disc:SetAllPoints(hb)
    pcall(hb.disc.SetColorTexture, hb.disc, 110 / 255, 89 / 255, 66 / 255, 1)     -- the brown ring (the band's BADGE_RING)
    hb.icon = hb:CreateTexture(nil, "OVERLAY", nil, 4)
    hb.icon:SetPoint("TOPLEFT", hb, "TOPLEFT", 1.5, -1.5)
    hb.icon:SetPoint("BOTTOMRIGHT", hb, "BOTTOMRIGHT", -1.5, 1.5)
    for _, t in ipairs({ hb.disc, hb.icon }) do
        local okM, m = pcall(function() return hb:CreateMaskTexture() end)
        if okM and type(m) == "table" then
            pcall(m.SetAllPoints, m, t)
            if pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE") then pcall(t.AddMaskTexture, t, m) end
        end
    end
    hb.cd = CreateFrame("Cooldown", nil, hb, "CooldownFrameTemplate")
    hb.cd:SetAllPoints(hb.icon)
    pcall(hb.cd.EnableMouse, hb.cd, false)
    pcall(hb.cd.SetDrawEdge, hb.cd, false)
    pcall(hb.cd.SetSwipeTexture, hb.cd, NB.MASK_FILE)
    pcall(hb.cd.SetUseCircularEdge, hb.cd, true)
    pcall(hb.cd.SetHideCountdownNumbers, hb.cd, true)
    -- nbar25 THE GLOWING RING round the badge (the user: "it should be a glowing ring around the skill"; hidden until 0.25 s held): its
    -- own frame under the badge - the game's circle glow, a dark track, and a plain Cooldown whose gold wedge grows clockwise from 12
    -- o'clock to the fire point (started once when it shows); the badge over its middle leaves a ring; "full" when charged
    local rg = CreateFrame("Frame", nil, b.top)
    pcall(rg.EnableMouse, rg, false)
    rg:SetSize(NB.HOLD_R + 2 * NB.HOLD_RING_W + 1, NB.HOLD_R + 2 * NB.HOLD_RING_W + 1)
    rg:SetPoint("CENTER", hb, "CENTER", 0, 0)
    pcall(function() rg:SetFrameLevel(b.top:GetFrameLevel() + 1) end)
    local function circled(t)
        local okM, m = pcall(function() return rg:CreateMaskTexture() end)
        if okM and type(m) == "table" then
            pcall(m.SetAllPoints, m, t)
            if pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE") then pcall(t.AddMaskTexture, t, m) end
        end
    end
    -- nbar28: the glow HUGS the ring - three gold discs of the circle mask just beyond the track (the inner one brightest), under it, so
    -- the gold runs straight out of the ring (the circglw atlas's glow sat beyond it, a dark gap between)
    rg.glows = {}
    for i, add in ipairs(NB.HOLD_GLOW_ADD) do
        local g = rg:CreateTexture(nil, "BACKGROUND", nil, 1 - i)
        g:SetPoint("CENTER", rg, "CENTER", 0, 0)
        g:SetSize(NB.HOLD_R + 2 * NB.HOLD_RING_W + add, NB.HOLD_R + 2 * NB.HOLD_RING_W + add)
        pcall(g.SetColorTexture, g, NB.HOLD_GLOW[1], NB.HOLD_GLOW[2], NB.HOLD_GLOW[3], 1)
        circled(g)
        rg.glows[i] = g
    end
    rg.glow = rg.glows[1]
    rg.trk = rg:CreateTexture(nil, "ARTWORK", nil, 0)
    rg.trk:SetPoint("CENTER", rg, "CENTER", 0, 0)
    rg.trk:SetSize(NB.HOLD_R + 2 * NB.HOLD_RING_W, NB.HOLD_R + 2 * NB.HOLD_RING_W)
    pcall(rg.trk.SetColorTexture, rg.trk, 30 / 255, 22 / 255, 12 / 255, 0.45)
    circled(rg.trk)
    rg.cd = CreateFrame("Cooldown", nil, rg, "CooldownFrameTemplate")
    rg.cd:SetAllPoints(rg.trk)
    pcall(rg.cd.EnableMouse, rg.cd, false)
    pcall(rg.cd.SetSwipeTexture, rg.cd, NB.MASK_FILE)
    pcall(rg.cd.SetSwipeColor, rg.cd, NB.HOLD_GOLD[1], NB.HOLD_GOLD[2], NB.HOLD_GOLD[3], 0.95)
    pcall(rg.cd.SetUseCircularEdge, rg.cd, true)
    pcall(rg.cd.SetReverse, rg.cd, true)                                -- the gold part grows (the wedge left is the unfilled)
    pcall(rg.cd.SetDrawEdge, rg.cd, false)
    pcall(rg.cd.SetDrawBling, rg.cd, false)
    pcall(rg.cd.SetHideCountdownNumbers, rg.cd, true)
    rg.full = rg:CreateTexture(nil, "ARTWORK", nil, 1)
    rg.full:SetAllPoints(rg.trk)
    pcall(rg.full.SetColorTexture, rg.full, NB.HOLD_FULL[1], NB.HOLD_FULL[2], NB.HOLD_FULL[3], 1)
    circled(rg.full)
    rg.full:Hide()
    -- nbar54: the badge's picture inside the complete ring while the badge itself morphs into the face (the beat)
    rg.cbg = rg:CreateTexture(nil, "ARTWORK", nil, 2)                   -- (the badge's brown disc, as hb.disc)
    rg.cbg:SetPoint("CENTER", rg, "CENTER", 0, 0)
    rg.cbg:SetSize(NB.HOLD_R, NB.HOLD_R)
    pcall(rg.cbg.SetColorTexture, rg.cbg, 110 / 255, 89 / 255, 66 / 255, 1)
    circled(rg.cbg)
    rg.cbg:Hide()
    rg.copy = rg:CreateTexture(nil, "ARTWORK", nil, 3)
    rg.copy:SetPoint("CENTER", rg, "CENTER", 0, 0)
    rg.copy:SetSize(NB.HOLD_R - 3, NB.HOLD_R - 3)
    circled(rg.copy)
    rg.copy:Hide()
    rg:Hide()
    hb.ring = rg
    -- the takeover: the hold spell over the big face
    b.hflash = b.top:CreateTexture(nil, "OVERLAY", nil, 0)
    -- nbar31: the button's own icon box (not the tap's icon: it shrinks in the morph) and a mask of its own
    b.hflash:SetPoint("TOPLEFT", b, "TOPLEFT", NB.INSET, -NB.INSET)
    b.hflash:SetPoint("BOTTOMRIGHT", b, "BOTTOMRIGHT", -NB.INSET, NB.INSET)
    b.hmask = NB.maskFor(b.top, b.hflash, b.circle)
    if b.hmask then pcall(b.hflash.AddMaskTexture, b.hflash, b.hmask)
    elseif b.mask then pcall(b.hflash.AddMaskTexture, b.hflash, b.mask)
    else pcall(b.hflash.SetTexCoord, b.hflash, 0.08, 0.92, 0.08, 0.92) end
    b.hflash:Hide()
    -- nbar25 THE GOLDEN RING (the user: "When the ability is casting it should show the ability with a golden ring, a great example of
    -- this is raptor strikes normal behavior"): the game's own CHECKED ring (actionbarbutton.lua's CheckedTexture on its gamepad bar) over
    -- the takeover's face, 4 units beyond the button, easing with it. The fix pass: the atlas refused, a RING all the same, never a disc
    -- over the face - the button's own border ring (a ring of the game's art: its middle is clear) at the checked ring's size, gold;
    -- that refused too, a gold plate of the button's shape (the circle mask on the faces, square on the D-pad) UNDER the face (sublevel
    -- -1: the hold spell's picture, sublevel 0, covers its middle - the gold shows only round it)
    b.hsel = b.top:CreateTexture(nil, "OVERLAY", nil, 1)
    b.hsel:SetPoint("CENTER", b, "CENTER", 0, 0)
    b.hsel:SetSize(b.sz + 8, b.sz + 8)
    if not NB.atlasOn(b.hsel, "gamepad-actionbar-" .. (b.circle and "circleslot" or "squareslot") .. "-border-selected") then
        if NB.atlasOn(b.hsel, NB.ringAtlas(b.circle, "normal")) then
            pcall(b.hsel.SetDesaturated, b.hsel, true)
            pcall(b.hsel.SetVertexColor, b.hsel, 1, 0.86, 0.45)
            b.hselFallback = "ring"
        else
            pcall(b.hsel.SetDrawLayer, b.hsel, "OVERLAY", -1)
            pcall(b.hsel.SetColorTexture, b.hsel, 1, 0.86, 0.45, 0.9)
            if b.circle then
                local okM, m = pcall(function() return b.top:CreateMaskTexture() end)
                if okM and type(m) == "table" then
                    pcall(m.SetAllPoints, m, b.hsel)
                    if pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE") then pcall(b.hsel.AddMaskTexture, b.hsel, m) end
                end
            end
            b.hselFallback = "under"
        end
    end
    b.hsel:Hide()
    hb:Hide()
    b.hb = hb
    return hb
end
-- nbar48 THE SKILL ALERT's look: the colours (the app's AlertLook.COLOURS, the same order), the intensity's alpha, the speed's period
NB.AL_COL = { { 1, 0.82, 0.25 }, { 1, 0.25, 0.2 }, { 0.3, 0.9, 0.35 }, { 0.3, 0.65, 1 }, { 0.75, 0.4, 1 }, { 1, 1, 1 } }
NB.AL_A = { 0.45, 0.7, 1 }
NB.AL_T = { 1.4, 0.9, 0.5 }
-- the alert's two textures, made once: the glow (the game's proc-glow-ish soft square / disc, our own colour) and the outline ring
function NB.alertArt(b)
    if b.alg then return b.alg end
    local g = b.top:CreateTexture(nil, "OVERLAY", nil, 3)
    g:SetPoint("CENTER", b, "CENTER", 0, 0)
    g:SetSize(b.sz + 22, b.sz + 22)
    if not NB.atlasOn(g, "gamepad-actionbar-focus-bg-" .. (b.circle and "circ" or "square")) then
        pcall(g.SetTexture, g, "Interface\\Buttons\\UI-ActionButton-Border")
    end
    pcall(g.SetBlendMode, g, "ADD")
    g:Hide()
    local o = b.top:CreateTexture(nil, "OVERLAY", nil, 4)
    o:SetPoint("CENTER", b, "CENTER", 0, 0)
    o:SetSize(b.sz + 6, b.sz + 6)
    if not NB.atlasOn(o, NB.ringAtlas(b.circle, "normal")) then pcall(o.SetColorTexture, o, 1, 1, 1, 0.5) end
    pcall(o.SetDesaturated, o, true)
    o:Hide()
    b.alg, b.alo = g, o
    return g
end
-- the spell [id] is ready now: usable (st.u, plain) and its cooldown not running (isActive, NeverSecret; the GCD alone does not count)
function NB.alertReady(id, st)
    if type(st) == "table" and st.u == 0 then return false end
    if type(st) == "table" and st.cd == 1 then return false end
    local cs = api("C_Spell", "GetSpellCooldown")
    if cs then
        local ok, c = pcall(cs, id)
        if ok and type(c) == "table" and WC.isPlain(c) then
            local act = tfield(c, "isActive")
            local g = tfield(c, "isOnGCD")
            if act == true and g ~= true then return false end
        end
    end
    if type(st) ~= "table" or st.u == nil then
        local r = PCALL(api("C_Spell", "IsSpellUsable") or _G.IsUsableSpell, id)
        if r[1] and SV(r[2]) == false then return false end
    end
    return true
end
-- per poll: each shown button's alert (in a fight only), its look animated by the clock
function NB.alertTick(fight)
    local f = NB.f
    if not (f and f.btn) then return end
    local pm = rawget(WC, "padMap")
    local now = SN(GetTime) or 0
    -- the list by spell id, read again at most once a second (PadMap walks the places' spells for it)
    -- nbar49 EACH BUTTON ITS OWN (PadMap m231): the looks by place on the page shown (set * 10 + pos), read again at most once a second
    -- or when the page changes
    if fight and type(pm) == "table" and type(pm.alertPlaces) == "function"
        and (NB.alList == nil or now - (NB.alAt or 0) >= 1 or NB.alPage ~= NB.page) then
        local ok, l = pcall(pm.alertPlaces, NB.page)
        NB.alList, NB.alAt, NB.alPage = (ok and type(l) == "table") and l or {}, now, NB.page
    end
    if not fight then NB.alList = nil end
    local list = NB.alList
    local function miss(id) return id ~= nil and type(pm) == "table" and type(pm.alertMissing) == "function" and pm.alertMissing(id) == true end
    for p = 1, 8 do
        local b = f.btn[p]
        local pl = (type(list) == "table" and b and not NB.party) and list[(NB.set or 1) * 10 + p] or nil
        local id = b and b.csid
        local v, on, va, onA = nil, false, nil, false
        if pl and b.kind ~= "empty" then
            -- nbar52 (button, main | alternate): the main's look on the big face while ITS spell is shown and ready (or its buff check is
            -- missing); the alternate's look on the small hold circle while the hold's spell is ready (or its buff check is missing).
            -- Never one side's look on the other's spot, never by spell on another button
            if pl.m then
                if pl.m.b == 1 then on = miss(pl.id) else on = pl.id ~= nil and pl.id == id and NB.alertReady(pl.id, b.tapSt) end
                v = pl.m
            end
            if pl.a and b.hb and b.hold and b.hb:IsShown() then
                if pl.a.b == 1 then onA = miss(pl.ida) else onA = pl.ida ~= nil and NB.alertReady(pl.ida, nil) end
                va = pl.a
            end
        end
        if on then
            NB.alertArt(b)
            NB.alertPaint(b.alg, b.alo, v, now)
            b.alOn = true
        elseif b and b.alOn then
            if b.alg then b.alg:Hide() end
            if b.alo then b.alo:Hide() end
            b.alOn = nil
        end
        if onA then
            local hb = b.hb
            NB.alertHoldArt(b)
            NB.alertPaint(hb.alg, hb.alo, va, now, NB.AL_HOLD_A)
            b.alAOn = true
        elseif b and b.alAOn then
            if b.hb and b.hb.alg then b.hb.alg:Hide() end
            if b.hb and b.hb.alo then b.hb.alo:Hide() end
            b.alAOn = nil
        end
    end
end
-- the look [v] at [now] on the glow [g] or the ring [o] (the other hidden): its colour, the intensity's alpha, the style's wave
function NB.alertPaint(g, o, v, now, soft)
    local col = NB.AL_COL[v.c] or NB.AL_COL[1]
    local a = NB.AL_A[v.i] or 0.7
    local per = NB.AL_T[v.sp] or 0.9
    local ph = (now % per) / per
    local k = 1
    if v.st == 2 or v.b == 1 then k = 0.35 + 0.65 * (0.5 + 0.5 * math.cos(ph * 2 * math.pi))
    elseif v.st == 3 then k = ph < 0.5 and 1 or 0.08 end
    if v.b == 1 and v.st ~= 4 then k = ph < 0.5 and 1 or 0.08 end     -- a missing buff always flashes
    local tx, other = g, o
    if v.st == 4 then tx, other = o, g end
    pcall(tx.SetVertexColor, tx, col[1], col[2], col[3])
    pcall(tx.SetAlpha, tx, a * k * (soft or 1))
    if not tx:IsShown() then tx:Show() end
    if other:IsShown() then other:Hide() end
end
-- nbar52: the small hold circle's alert textures, made once, ON the badge (so they ride its morph and scale): a round glow (the circle
-- mask, ADD) well beyond the badge and a round ring just beyond it, both under its disc (the badge's icon stays readable)
-- nbar53 TONED DOWN (the user on test 1637, 2026-12-10: "on the small alt pictures it looks like WAAAAY too big and too much"): a thin
-- glow and ring, at NB.AL_HOLD_A of the look's strength
NB.AL_HOLD_GLOW, NB.AL_HOLD_RING, NB.AL_HOLD_A = 6, 3, 0.55
function NB.alertHoldArt(b)
    local hb = b.hb
    if hb.alg then return hb.alg end
    local function circled(t)
        local okM, m = pcall(function() return hb:CreateMaskTexture() end)
        if okM and type(m) == "table" then
            pcall(m.SetAllPoints, m, t)
            if pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE") then pcall(t.AddMaskTexture, t, m) end
        end
    end
    local g = hb:CreateTexture(nil, "BACKGROUND", nil, 0)
    g:SetPoint("CENTER", hb, "CENTER", 0, 0)
    g:SetSize(NB.HOLD_R + NB.AL_HOLD_GLOW, NB.HOLD_R + NB.AL_HOLD_GLOW)
    pcall(g.SetColorTexture, g, 1, 1, 1, 1)
    circled(g)
    pcall(g.SetBlendMode, g, "ADD")
    g:Hide()
    local o = hb:CreateTexture(nil, "BORDER", nil, 0)
    o:SetPoint("CENTER", hb, "CENTER", 0, 0)
    o:SetSize(NB.HOLD_R + NB.AL_HOLD_RING, NB.HOLD_R + NB.AL_HOLD_RING)
    pcall(o.SetColorTexture, o, 1, 1, 1, 1)
    circled(o)
    o:Hide()
    hb.alg, hb.alo = g, o
    return g
end
-- nbar37 THE CASTING OUTLINE (the user: "on the not hold to cast buttons they don't glow at all when casting either and I want them
-- to"): the button whose spell is the cast shown now (noteCast's castNow: by its spell id, else by its icon) wears the takeover's gold
-- checked ring (the game's border-selected art at b.sz + 8; its fallbacks as b.hsel's) until the cast ends. A takeover's face keeps its
-- own b.hsel (no second ring). Our own plain texture; shown / hidden only.
function NB.castRing(b)
    if b.csel then return b.csel end
    local t = b.top:CreateTexture(nil, "OVERLAY", nil, 1)
    t:SetPoint("CENTER", b, "CENTER", 0, 0)
    t:SetSize(b.sz + 8, b.sz + 8)
    if not NB.atlasOn(t, "gamepad-actionbar-" .. (b.circle and "circleslot" or "squareslot") .. "-border-selected") then
        if NB.atlasOn(t, NB.ringAtlas(b.circle, "normal")) then
            pcall(t.SetDesaturated, t, true)
            pcall(t.SetVertexColor, t, 1, 0.86, 0.45)
        else
            -- a gold plate of the button's shape UNDER the well (the button's own BACKGROUND, below it): the gold shows only round it
            t = b:CreateTexture(nil, "BACKGROUND", nil, -7)
            t:SetPoint("CENTER", b, "CENTER", 0, 0)
            t:SetSize(b.sz + 6, b.sz + 6)
            pcall(t.SetColorTexture, t, 1, 0.86, 0.45, 0.9)
            if b.circle then
                local okM, m = pcall(function() return b:CreateMaskTexture() end)
                if okM and type(m) == "table" then
                    pcall(m.SetAllPoints, m, t)
                    if pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE") then pcall(t.AddMaskTexture, t, m) end
                end
            end
        end
    end
    t:Hide()
    b.csel = t
    return t
end
-- the cast shown now is [sid]'s / [icon]'s
-- nbar39: or the instant's moment (castMk.flash, NB.CAST_FLASH_S) or a cast known only by its event (castMk.glow, NB.CAST_GLOW_S at most)
NB.CAST_FLASH_S, NB.CAST_GLOW_S = 0.18, 10
local function castHit(c, sid, icon)
    if c.id and sid and c.id == sid then return true end
    return c.i ~= nil and icon ~= nil and c.i == icon               -- (a macro's / an item's button; a talent's override: its picture)
end
function NB.castIs(sid, icon)
    local now = SN(GetTime) or 0
    local c = castNow
    if c and not (c.e and now > c.e + 0.5) and castHit(c, sid, icon) then return true end
    local gl = castMk.glow
    if gl and now - gl.t < NB.CAST_GLOW_S and castHit(gl, sid, icon) then return true end
    local fl = castMk.flash
    return fl ~= nil and now - fl.t < NB.CAST_FLASH_S and castHit(fl, sid, icon)
end
-- nbar39: a macro slot of the game's bar -> the spell it casts now (GetActionInfo gives it with the "spell" sub-type: spellIdOf; else its
-- name -> GetMacroIndexByName -> GetMacroSpell, else the slot's own id as the macro's index). Reads only; nil when nothing reads plainly.
function NB.macroSpell(d)
    if type(d) ~= "table" or d.k ~= "macro" then return nil end
    local nm = (d.s or 0) > 0 and realStr(S(A("GetActionText"), d.s)) or nil
    local mi = nm and num(S(_G.GetMacroIndexByName, nm)) or nil
    if not (mi and mi > 0) and (d.sub == nil or d.sub == "") and d.id and d.id >= 1 and d.id <= 150 then mi = d.id end
    if not (mi and mi > 0) then return nil end
    local sid = num(S(_G.GetMacroSpell, mi))
    return (sid and sid > 0) and sid or nil
end
function NB.castMark(b)
    local on = b.kind ~= "empty" and b.kind ~= nil and NB.castIs(b.csid, b.cicon) and not (b.hto and NB.holdHere(b))
    if on then
        local t = NB.castRing(b)
        if not t:IsShown() then t:Show() end
        pcall(t.SetAlpha, t, 1)
    elseif b.csel and b.csel:IsShown() then
        b.csel:Hide()
    end
end
function NB.castMarks()
    local f = NB.f
    if not (f and f.btn) then return end
    for p = 1, 8 do pcall(NB.castMark, f.btn[p]) end
end
-- nbar25: the takeover's face and its golden ring shown / hidden together, at [a]
function NB.holdFace(b, show, a)
    if show then
        b.hflash:Show(); pcall(b.hflash.SetAlpha, b.hflash, a or 1)
        if b.hsel then b.hsel:Show(); pcall(b.hsel.SetAlpha, b.hsel, a or 1) end
    else
        b.hflash:Hide()
        if b.hsel then b.hsel:Hide() end
    end
end
-- the hold entry at the button now (PadMap's holdAt: the page / layer the bar shows), its badge and sweep
function NB.holdShow(b, set, page)
    local pm = rawget(WC, "padMap")
    local e = nil
    -- nbar22 (the 1531 audit): none while Party mode is on - its presses are the party pad's, PadMap never fires a hold then (as Home)
    if type(pm) == "table" and type(pm.holdOn) == "function" and type(pm.holdAt) == "function" and not NB.partyOn() and not NB.partyReal() then
        local okOn, on = pcall(pm.holdOn)
        -- PER TAB: the hold that would fire now (In combat's while the fight switch takes the press, else Out of combat's)
        local okT, tab = pcall(pm.holdTab)
        if okOn and on then local ok, r = pcall(pm.holdAt, page, set, b.p, okT and tab or nil); if ok and type(r) == "table" then e = r end end
    end
    if not e then if b.hb then b.hb:Hide() end b.hold = nil return end
    local hb = NB.holdBadge(b)
    local x, y = NB.holdSpot(b, NB.layout())
    b.hbx, b.hby, b.hbAt = x, y, nil                                    -- nbar31: its corner; the morph places it (NB.hbPlace)
    NB.hbPlace(b, b.hbV or b.hmV or 0)                                  -- (nbar33: the badge's own value)
    b.hold = e
    -- nbar25 (the user on test 1532: "... so its not confusing"): always the hold spell on its badge - while its takeover has the face the
    -- badge FADES OUT (NB.holdOver: 1 - the face's alpha), never the tap spell on it (nbar21's swap retired)
    NB.paint(hb.icon, NB.holdIcon(e))
    pcall(NB.holdLook, b, e)
    local get = api("C_Spell", "GetSpellCooldownDuration")
    local setDur = type(field(hb.cd, "SetCooldownFromDurationObject")) == "function"
    local okd = false
    if setDur and get and e.t == nil and type(e.id) == "number" then
        local ok, obj = pcall(get, e.id, false)
        okd = ok and type(obj) ~= "nil" and pcall(hb.cd.SetCooldownFromDurationObject, hb.cd, obj, true) or false
    end
    if not okd then pcall(hb.cd.Clear, hb.cd) end
    -- nbar58: the hold spell not usable (grey) with a cooldown running: its own one's light edge
    local own = okd and b.hlook == "unusable" and NB.cooling(e.id)
    pcall(NB.edge, hb, true, own and get or nil, e.id)
    hb:Show()
end
function NB.holdIcon(e)
    return e and (e.i or (e.t == nil and e.id and select(2, CALL(api("C_Spell", "GetSpellTexture"), e.id)))) or nil
end
-- nbar21: the badge's states (the big buttons' reads). nbar25 (the user: "The red outline is an eyesore we should just shade the
-- ability like we do with the glyphs"): ONE shade of the badge's icon, in Home's order - GREY when not usable for a reason other than
-- mana (usableMana's u 0, m not 1), else RED out of range (red is range only), else BLUE for not enough mana; its disc always brown
NB.HOLD_SHADE = { unusable = { 0.5, 0.5, 0.5, true }, range = { 1, 0.32, 0.30, false }, mana = { 0.45, 0.55, 1, false },   -- nbar58: 0.5
                  ok = { 1, 1, 1, false } }
function NB.holdLook(b, e)
    local hb = b.hb
    local st = (e.t == nil and type(e.id) == "number") and spellState(e.id, S(UnitExists, "target") == true) or nil
    local u, m, r = st and st.u, st and st.m, st and st.r
    local look = (u == 0 and m ~= 1 and "unusable") or (r == 0 and "range") or (m == 1 and "mana") or "ok"
    local sh = NB.HOLD_SHADE[look]
    pcall(hb.icon.SetDesaturated, hb.icon, sh[4])
    hb.icon:SetVertexColor(sh[1], sh[2], sh[3])
    b.hlook = look
    b.hrange = r ~= 0
    local dc = NB.discCol(b.hbV or b.hmV or 0)                                    -- nbar31: brown at rest, gold as it grows into the face
    pcall(hb.disc.SetColorTexture, hb.disc, dc[1], dc[2], dc[3], 1)
end
-- the router ran a hold spell at game position [pos] (PadMap's post-click on the kept press's release): THE TAKEOVER starts
-- nbar22 (the 1531 audit): [lay] = the layer the press took (PadMap's "bare" / "lt" / "rt" / "ltrt"): the takeover is THAT layer's hold
-- (a trigger let go a moment before the button: the bar may already show the bare layer) and is drawn while the bar shows that layer,
-- as Home's band does (HoldCast.takeover is per layer); its clock runs either way
NB.SET_OF_LAY = { bare = 1, lt = 2, rt = 3, ltrt = 4 }
function NB.holdOfSet(pos, set)
    local pm = rawget(WC, "padMap")
    if NB.partyOn() or NB.partyReal() or type(pm) ~= "table" or type(pm.holdAt) ~= "function" then return nil end
    local okT, tab = pcall(pm.holdTab)
    local ok, r = pcall(pm.holdAt, NB.page or 1, set, pos, okT and tab or nil)
    return (ok and type(r) == "table") and r or nil
end
-- nbar30: a kept press's release ran the TAP (PadMap m206): a casting look shown at the fill eases out quietly
WC.holdTapped = function(pos)
    local f = NB.f
    local b = f and f.btn and f.btn[pos]
    local o = b and b.hto
    if o and o.opt and not o.fail then o.fail = SN(GetTime) or 0 end
end
WC.holdFired = function(pos, lay, opt)
    local f = NB.f
    local b = f and f.btn and f.btn[pos]
    if not (b and b.hflash) then return end
    local set = NB.SET_OF_LAY[lay or ""] or NB.set or 1
    local e = (set == (NB.set or 1)) and b.hold or NB.holdOfSet(pos, set)
    if not e then return end
    local now = SN(GetTime) or 0
    b.hto = { t = now, last = now, e = e, set = set, pic = NB.paint(b.hflash, NB.holdIcon(e)), opt = opt or nil }
    local here = NB.holdHere(b)                                         -- nbar24 (ruling A): its layer, or one lacking only its triggers
    -- nbar31 THE MORPH: from the picture shown now (the badge; or mid-way back: a new press retargets), heading into the big face - the
    -- game's gold checked ring (nbar25) takes the look over at its end
    NB.morphTo(b, 1, now)
    NB.morphApply(b, (b.hto.pic and here) and NB.morphVal(b.hm, now) or 0)
    -- nbar25: at once - the glyph's red, b.range, the count and the face's shade the hold spell's
    pcall(NB.faceLook, b)
    if not opt then pcall(NB.holdCharge, b, now, 1) end                -- the charge ring goes with the release (nbar30: not at the fill)
end
-- nbar22: the takeover at [b] drawn on the layer the bar shows now. nbar24 RULING A (the user's pick 2026-11-25, "Stay until it ends"):
-- its own fired layer, or a layer that only LACKS some of its triggers (a trigger let go: the bare one after LT + X / RT + X; the bare,
-- LT and RT ones after LT + RT + X) - never one with a trigger the press did not have (that layer's own buttons)
NB.SET_KEEPS = { [1] = { [1] = true }, [2] = { [1] = true, [2] = true }, [3] = { [1] = true, [3] = true },
    [4] = { [1] = true, [2] = true, [3] = true, [4] = true } }
function NB.holdHere(b)
    local o = b.hto
    if o == nil then return false end
    if o.set == nil then return true end
    local k = NB.SET_KEEPS[o.set]
    return k ~= nil and k[NB.set or 1] == true
end
-- PadMap m195's word on the fired hold's own cast at [pos]: "cast" (d = its seconds left), "ok", "fail"; m199 (nbar25): "q" queued for
-- the next swing (kept until it lands or is unqueued), "none" (no GCD, no cast, no queue: back at once; the fix pass: also a hold that
-- went off - a queued one too - with no GCD of its own), "gcd" (gl = the GCD's seconds left)
WC.holdCast = function(pos, st, d, gl)
    local f = NB.f
    local b = f and f.btn and f.btn[pos]
    local o = b and b.hto
    if not o then return end
    local now = SN(GetTime) or 0
    o.last = now
    if st == "cast" then o.castEnd = now + (tonumber(d) or 0); o.q = nil; o.qOff = nil      -- a cast (its START): not a queue
    elseif st == "ok" then o.okAt = now; if o.q and not o.qOff then o.qOff = now end
    elseif st == "fail" then o.fail = now
    elseif st == "q" then o.q = true
    elseif st == "none" then o.fail = now                                 -- (the fix pass: queued too - it went off with no GCD)
    elseif st == "gcd" then o.gcdEnd = now + (tonumber(gl) or 0) end
end
-- when the takeover at [b] ends (game time): at a "fail" at once; else the latest of its cast's end, the GCD that started with it and
-- an instant's success (+0.3 s), none of them known = NB.HOLD_FALLBACK s after the fire; never later than NB.HOLD_FALLBACK s past its
-- last word (its cast's end for a cast) nor 15 s past the fire (a queued one's: past its queue's end)
-- nbar25 (the fix pass): the GCD that started WITH the fire - o.t is the click's own frame (WC.holdFired runs in the post-click of the
-- press that cast), so the look-back is PadMap's 0.05 s, not 0.5 (a D-pad spell's GCD 0.3 s before an interrupt's fire is not the
-- interrupt's)
-- nbar25 (the glyph follow-up): and no later than the game's spell-queue window after it (NB.HOLD_GCD_AHEAD: an instant queued there goes
-- off when the last GCD ends) or, for a queue that went off, its end's - the NEXT spell's GCD (the player's next press, off at the
-- hold's GCD's end while the face eases out) is not the hold's: no pop back
NB.HOLD_QGRACE, NB.HOLD_GCD_BACK, NB.HOLD_GCD_AHEAD = 0.2, 0.05, 0.45
function NB.holdEnd(o)
    if o.fail then return o.fail end
    -- nbar25: queued for the next swing - kept (no fallback) until it lands or is unqueued, at most NB.HOLD_QCAP s. The fix pass: its end
    -- (no longer current) waits NB.HOLD_QGRACE s for the landing's ok (PadMap's own wait for its SUCCEEDED: no ease-and-pop when the live
    -- read flips first), at once on PadMap's fail; LANDED (ok) it ends as any hold - the GCD it started counts (a spell queued in the
    -- game's spell-queue window that goes off at the last GCD's end keeps the face through its own GCD, as Home's takeover)
    local base = o.t
    if o.q then
        if not o.qOff then return o.t + NB.HOLD_QCAP end
        if not o.okAt then return math.min(o.qOff + NB.HOLD_QGRACE, o.t + NB.HOLD_QCAP) end
        base = math.max(o.t, o.qOff)
    end
    local g = rawget(WC, "gcdRun")
    if type(g) == "table" and type(g.s) == "number" and type(g.d) == "number"
        and ((g.s >= o.t - NB.HOLD_GCD_BACK and g.s <= o.t + NB.HOLD_GCD_AHEAD)
             or (o.qOff and g.s >= o.qOff - 0.5 and g.s <= o.qOff + NB.HOLD_GCD_AHEAD)) then o.gcdEnd = g.s + g.d end
    local known = nil
    for _, v in ipairs({ o.castEnd or false, o.gcdEnd or false, o.okAt and (o.okAt + 0.3) or false }) do
        if v and (not known or v > known) then known = v end
    end
    local e = known or (base + NB.HOLD_FALLBACK)
    return math.min(e, math.max(o.castEnd or 0, o.last) + NB.HOLD_FALLBACK, base + 15)
end
function NB.holdOver(b, now)
    local o = b.hto
    if not o then
        b.hpeel, b.hbm, b.hbmAt = nil, nil, nil                                       -- nbar33: no takeover, no badge of its own
        if b.hm then b.hm = nil; NB.morphApply(b, 0) end                -- nbar31: a morph left over: home
        return
    end
    local a = 1
    local e = NB.holdEnd(o)
    -- nbar31: back from the end (its cast and GCD over, a fail, a none), or in again at once if a late word moved the end on
    if now >= e then a = 1 - (now - e) / NB.HOLD_EASE; NB.morphTo(b, -1, math.max(e, o.t)) else NB.morphTo(b, 1, now) end
    if a <= 0 then
        b.hto = nil
        b.hm = nil
        b.hpeel, b.hbm, b.hbmAt = nil, nil, nil                                       -- nbar33
        NB.morphApply(b, 0)                                             -- nbar31: the badge home, the tap back in full
        NB.holdFace(b, false)
        if b.hb and b.hold then NB.paint(b.hb.icon, NB.holdIcon(b.hold)) end      -- the badge: the hold spell
        pcall(NB.faceLook, b)                                           -- nbar25: the tap's glyph / count again at once
        return
    end
    if not (o.pic and NB.holdHere(b)) then                              -- nbar22 / nbar24: a layer with a trigger the press lacked
        NB.morphApply(b, 0)
        return
    end
    NB.morphApply(b, NB.morphVal(b.hm, now))                            -- nbar31: the badge grows into the face, the face takes over
end
-- nbar31 THE HOLD MORPH's clock (Home's HoldMorph): hm = { from, at, dir } - dir 1 in (the badge into the big face), -1 back; an
-- ease-out cubic over the part of the way left of NB.HOLD_MORPH_IN / OUT, from the value shown at the turn (never a jump)
function NB.morphVal(hm, now)
    if not hm then return 0 end
    local d = (hm.dir == 1) and NB.HOLD_MORPH_IN * (1 - hm.from) or NB.HOLD_MORPH_OUT * hm.from
    local x = math.max(0, math.min(1, (now - hm.at) / math.max(0.001, d)))
    local e = 1 - (1 - x) ^ 3
    if hm.dir == 1 then return hm.from + (1 - hm.from) * e end
    return hm.from * (1 - e)
end
function NB.morphMoving(hm, now)
    if not hm then return false end
    local d = (hm.dir == 1) and NB.HOLD_MORPH_IN * (1 - hm.from) or NB.HOLD_MORPH_OUT * hm.from
    return (now - hm.at) < d
end
-- head in (1) or back (-1) from [t]; already heading that way: nothing changes
function NB.morphTo(b, dir, t)
    local hm = b.hm
    if hm and hm.dir == dir then return end
    local v = hm and NB.morphVal(hm, t) or 0
    if dir == -1 and v <= 0 then return end
    b.hm = { from = v, at = t, dir = dir }
    NB.morphs = true                                                    -- every frame now (NB.morphFrame)
end
function NB.smooth(x)
    x = math.max(0, math.min(1, x))
    return x * x * (3 - 2 * x)
end
-- the badge's disc: brown at rest, the checked gold at the full morph
function NB.discCol(m)
    local c0, c1 = NB.HOLD_BROWN, NB.HOLD_GOLD
    return { c0[1] + (c1[1] - c0[1]) * m, c0[2] + (c1[2] - c0[2]) * m, c0[3] + (c1[3] - c0[3]) * m }
end
-- the badge at morph [m]: from its corner (b.hbx / b.hby) into the middle, scaled from its own size to the face's icon (SetScale on
-- OUR plain frames; the point's offset is in the scaled frame's own units). nbar32: its charge ring is placed by NB.ringPlace
function NB.hbPlace(b, m)
    local hb = b.hb
    if not hb then return end
    local s = 1 + ((b.sz - 2 * NB.INSET) / NB.HOLD_R - 1) * m
    if b.hbS ~= s then
        b.hbS = s
        pcall(hb.SetScale, hb, s)
    end
    if b.hbAt ~= m then
        b.hbAt = m
        pcall(hb.ClearAllPoints, hb)
        hb:SetPoint("CENTER", b, "CENTER", (b.hbx or 0) * (1 - m) / s, (b.hby or 0) * (1 - m) / s)
    end
    NB.ringPlace(b)
end
-- nbar32 THE CHARGE RING IS THE HOLD'S (the user on test 1540: "... we removed the charge up circle?"): while a press FILLS the ring
-- (hb.ring: our plain frame, a child of the bar, not of the badge) sits round the badge's CORNER at its own size and alpha 1 - int/1539's
-- look, whatever the morph is doing; from the fill (charged) it rides the moving badge (its centre, its scale) in full and hands its
-- gold to the checked face's ring as that fades in (b.hfa: the face's alpha); hidden, it waits on the badge at alpha 1. Set on a change
function NB.ringPlace(b)
    local hb = b.hb
    local rg = hb and hb.ring
    if not rg then return end
    -- (riding only once THIS press's fill started the takeover - a previous one still easing on the face is not its)
    -- nbar33: or the badge's own morph this press's fill started over a takeover still on the face (b.hbm)
    -- nbar54: never riding any more - the complete ring stays round the corner for its beat (rg.beatA), the badge morphs out of it
    local fill = rg.on == true
    if rg.place ~= fill or (fill and (rg.px ~= b.hbx or rg.py ~= b.hby)) then
        rg.place, rg.px, rg.py = fill, b.hbx, b.hby
        pcall(rg.ClearAllPoints, rg)
        if fill then rg:SetPoint("CENTER", b, "CENTER", b.hbx or 0, b.hby or 0)
        else rg:SetPoint("CENTER", hb, "CENTER", 0, 0) end
    end
    local s = fill and 1 or (b.hbS or 1)
    if rg.sc ~= s then rg.sc = s; pcall(rg.SetScale, rg, s) end
    -- nbar33 (the user's pick: "FADE the charge ring out quickly as it grows"): gone by NB.HOLD_RING_FADE of the badge's morph
    local a = (fill and rg.beatA) or 1
    if rg.al ~= a then rg.al = a; pcall(rg.SetAlpha, rg, a) end
end
-- the tap's icon at morph [m]: smaller (its box inset) and fading out; its cooldown sweeps follow it (anchored to it)
function NB.iconAlpha(b) return (b.ia or 1) * (b.tapK or 1) end
function NB.tapMorph(b, m)
    local inset = math.floor((NB.INSET + m * NB.HOLD_TAP_SHRINK * (b.sz / 2 - NB.INSET)) * 20 + 0.5) / 20
    if (b.tapIn or NB.INSET) ~= inset then
        b.tapIn = inset
        pcall(b.icon.ClearAllPoints, b.icon)
        b.icon:SetPoint("TOPLEFT", b, "TOPLEFT", inset, -inset)
        b.icon:SetPoint("BOTTOMRIGHT", b, "BOTTOMRIGHT", -inset, inset)
    end
    local k = 1 - m
    if (b.tapK or 1) ~= k then b.tapK = k; pcall(b.icon.SetAlpha, b.icon, NB.iconAlpha(b)) end
end
-- the whole picture at morph [m] (0 the badge in its corner and the tap on the face .. 1 the hold spell's checked face)
function NB.morphApply(b, m)
    m = math.max(0, math.min(1, m or 0))
    b.hmV = m
    local fa = (m <= NB.HOLD_MORPH_FACE) and 0 or NB.smooth((m - NB.HOLD_MORPH_FACE) / (1 - NB.HOLD_MORPH_FACE))
    if fa > 0 then NB.holdFace(b, true, fa) else NB.holdFace(b, false) end
    -- nbar33: the BADGE's own value - at its corner while a press held again over the takeover fills (b.hpeel), then its own way
    -- back into the face from that press's fill (b.hbm); never past the takeover's own (it goes home with it)
    local mb = m
    if b.hpeel then mb = 0
    elseif b.hbm then
        mb = math.min(m, NB.morphVal(b.hbm, SN(GetTime) or 0))
        if not NB.morphMoving(b.hbm, SN(GetTime) or 0) then b.hbm = nil end
    end
    b.hbV = mb
    local fb = (mb <= NB.HOLD_MORPH_FACE) and 0 or NB.smooth((mb - NB.HOLD_MORPH_FACE) / (1 - NB.HOLD_MORPH_FACE))
    local hb = b.hb
    if hb then
        pcall(hb.SetAlpha, hb, 1 - fb)                                  -- the badge hands its look to the face as it lands
        -- nbar32: its charge ring (NB.ringPlace, from NB.hbPlace) rides it from the fill (nbar33: fading out as it grows)
        b.hfa = fb
        NB.hbPlace(b, mb)
        local dc = NB.discCol(mb)
        pcall(hb.disc.SetColorTexture, hb.disc, dc[1], dc[2], dc[3], 1)
    end
    NB.tapMorph(b, m)
end
-- nbar33 (the user's pick, "match the bottom"): the same button held again while its takeover has the face - its badge back at the
-- corner with the filling ring while the press fills (the face stays), then the badge's own morph into the face from the fill (or
-- from a release before it). [peel] = that press is filling now
function NB.holdPeel(b, peel, now)
    if peel and not b.hpeel then
        b.hpeel, b.hbm = true, nil
    elseif not peel and b.hpeel then
        b.hpeel = nil
        if b.hto then b.hbm, b.hbmAt = { from = 0, at = now, dir = 1 }, b.hdAt end
    else return end
    NB.morphs = true
    if b.hto then NB.morphApply(b, b.hmV or 0) end
end
-- every frame while a takeover runs or a morph moves (NB.tick, before its 0.05 s poll): the morph at the frame's time
function NB.morphFrame()
    local f = NB.f
    if not (f and f.btn) then NB.morphs = nil return end
    local now = SN(GetTime) or 0
    local any = false
    for p = 1, 8 do
        local b = f.btn[p]
        if b and (b.hto or b.hm) then
            pcall(NB.holdOver, b, now)
            if b.hto or (b.hm and NB.morphMoving(b.hm, now)) then any = true end
        end
    end
    NB.morphs = any or nil
end
-- nbar25: the fired hold's spell is CURRENT now (queued for the next swing, waiting for its target / cursor: the game's checked look),
-- the bar's own read (plain, in-game truth, legal in fights); nil when it has no spell id or the read is refused
function NB.holdCurrent(o)
    local id = o and o.e and o.e.t == nil and type(o.e.id) == "number" and o.e.id or nil
    if not id then return nil end
    local f = api("C_Spell", "IsCurrentSpell")
    if not f then return nil end
    local ok, v = pcall(f, id)
    if not ok or (v ~= true and v ~= false) then return nil end
    return v
end
-- the charge ring at [b] now: hidden before NB.HOLD_DELAY s held, filling to [sure] s (the fire point), all bright from it; only while
-- the router keeps that press (its badge shown, no takeover running). nbar25: THE GLOWING RING (hb.ring) - b.hcharge = 0..1 of the way
-- (or "charged"); its Cooldown started once as it appears (from NB.HOLD_DELAY s after the press to [sure]), the glow brightening
-- nbar56 THE DRAWN SWEEP, ONE PACE: (b.hdRa, b.hdRq, b.hdEnd) - at hdRa s held it stands at hdRq, full at hdEnd; none set: from
-- NB.HOLD_DELAY (empty) to [fe] (the sure moment: F, or the place's hold point). The ring's Cooldown is always set from it (NB.holdDraw),
-- at its first show too, so the client's sweep and b.hcharge are the same line
function NB.holdSweep(b, t, fe)
    local ra, rq, e = b.hdRa or NB.HOLD_DELAY, b.hdRq or 0, b.hdEnd or fe
    return math.max(0, math.min(1, rq + (1 - rq) * (t - ra) / math.max(0.01, e - ra)))
end
function NB.holdDraw(rg, now, t, q, e)
    local dur = (e - t) / math.max(0.001, 1 - q)
    pcall(rg.cd.SetCooldown, rg.cd, now - q * dur, math.max(0.01, dur))
end
-- nbar56: the guard against a full-looking ring before charged - twice the bar's last poll gap (NB.hdGap: the client's frames, 17 ms or
-- the Thor's 134 ms; never under NB.POLL_S)
function NB.holdMargin()
    return 2 * math.max(NB.POLL_S, tonumber(NB.hdGap) or NB.POLL_S)
end
function NB.holdCharge(b, now, sure)
    local hb = b.hb
    local rg = hb and hb.ring
    if not rg then return end
    local t = (b.hdDown and b.hdAt) and (now - b.hdAt) or -1
    local kept = type(WC.padMapKept) ~= "function" or WC.padMapKept(b.p) == true
    -- nbar55 (the 1668 review): B's press is never in PadMap's padMapKept (its read skips B) - B's is kept when the clock counts THIS
    -- press (holdLookAt(7)'s first look since its down: the clock looks only at kept presses, b.hdGame), and a charged B stays while
    -- held (its Back ran at F: the router let it go, the clock's marks with it). nbar56 (the 1668 recheck): from the press on too, empty
    -- at NB.HOLD_DELAY as every ring (bWait: paced to F, never charged on F alone), until the clock's first look is due (one look's
    -- period 0.2 s + a frame, and two polls) - no look by then: not kept, gone
    local bWait = false
    if not kept and b.p == 7 and b.bkOn and not b.hold then
        kept = b.hdGame == true or (rg.charged == true and b.hdDown == true)
        if not kept and b.hdM206 and not b.hdGame and not rg.charged then
            local pm = rawget(WC, "padMap")
            local fts = (type(pm) == "table" and tonumber(pm.ft) or 25) / 1000
            if t < NB.HOLD_DELAY + 0.2 + fts + NB.holdMargin() then kept, bWait = true, true end
        end
    end
    local frac, charged = nil, false
    -- (nbar22, the 1531 audit: only on the layer the press took - the router keeps that layer's press, its release runs that hold)
    -- nbar33: or a press that came after the takeover started (the same button held again: its ring, as Home's)
    local again = b.hto and not b.hto.opt and b.hdAt and b.hdAt > b.hto.t
    -- nbar54: B's ring too, round its red Home swirl while it is bound (b.bkOn: NB.bBack shows it)
    if (b.hold or b.bkOn) and not b.hdDbl and (not b.hto or b.hto.opt or again) and kept and t >= NB.HOLD_DELAY and hb:IsShown() and (b.hdSet == nil or b.hdSet == (NB.set or 1)) then
        -- nbar54: no cap - charged at the need-th look (the router's own count); else filling toward it. nbar55 (the 1668 review): never
        -- charged at the need-th look's computed latest time alone (a long frame puts the look past it: a full ring over a TAP) - only
        -- the router's count or F (the launcher's fire, b.hdPre)
        local fe = b.hdPre or sure
        if b.hdReady or (t >= sure and not b.hdM206) or (b.hdPre and t >= b.hdPre and not bWait) then charged, frac = true, 1
        else frac = NB.holdSweep(b, t, fe) end
        -- nbar56 (the 1668 recheck, R2): the drawn sweep never looks complete before charged, whatever the poll gap (the Thor's 134 ms
        -- frames miss nbar55's last-50-ms creep, and the client ran the sweep to 100 % at the need-th look's latest time ~0.4 s before
        -- charged). The sweep's end is never nearer than NB.holdMargin() (two of the last poll gaps) unless it is the sure moment itself
        -- (F: a full ring there is the truth); nearer, it creeps on from where it is (half of what is left each poll) toward F. A frame
        -- that overshot (a hitch past the margin) takes back no more than half of what was left at the last poll (never full, never back)
        if not charged then
            local e, g = b.hdEnd or fe, NB.holdMargin()
            if frac >= 1 or (e < fe - 1e-6 and e < t + g) then
                local lq = tonumber(b.hdLastQ) or 0
                local q = math.max(lq, math.min(frac, 1 - (1 - lq) * 0.5, 0.999))
                local e2 = math.max(t + 0.01, math.min(fe, t + g))
                if frac >= 1 then e2 = math.max(e2, t + g) end           -- (past the sure moment, not charged: B waiting for its look)
                b.hdRa, b.hdRq, b.hdEnd, frac = t, q, e2, q
                if rg.on and not rg.charged then NB.holdDraw(rg, now, t, q, e2) end
            end
            b.hdLastQ = frac
        end
    end
    if not frac then
        -- nbar54 THE BEAT: a ring that came full stays (complete, still, at the corner) for NB.HOLD_FULL_S, then fades - the release
        -- or the fire does not cut it short
        local since = rg.fullAt and (now - rg.fullAt) or nil
        -- nbar55 (the 1668 review): a hold spell's only - B's ring goes AT its release (its Back ran: nothing left to show)
        if b.hold and rg.on and rg.charged and since and since < NB.HOLD_FULL_S + NB.HOLD_FULL_FADE and (b.hdSet == nil or b.hdSet == (NB.set or 1)) then
            rg.beatA = (since < NB.HOLD_FULL_S) and 1 or math.max(0, 1 - (since - NB.HOLD_FULL_S) / NB.HOLD_FULL_FADE)
            b.hcharge = "charged"
            NB.ringPlace(b)
            return
        end
        if rg.on then rg.on = nil; rg.charged = nil; pcall(rg.cd.Clear, rg.cd); rg.full:Hide(); if rg.copy then rg.copy:Hide(); rg.cbg:Hide() end; rg:Hide() end
        rg.fullAt, rg.beatA = nil, nil
        b.hcharge = 0
        NB.holdPeel(b, false, now)                                      -- nbar33: a press held again let go before its fill
        NB.ringPlace(b)                                                 -- nbar32: back on the badge, alpha 1
        return
    end
    if rg.on and rg.fullAt and not rg.charged then                      -- nbar54: a new press over the last one's beat: its own ring
        rg.fullAt, rg.beatA = nil, nil
        if rg.copy then rg.copy:Hide(); rg.cbg:Hide() end
        rg.full:Hide()
        NB.holdDraw(rg, now, t, frac, b.hdEnd or b.hdPre or sure)      -- nbar56: the one pace (NB.holdSweep's)
        rg.cd:Show()
    end
    if not rg.on then
        rg.on = true
        rg.fullAt, rg.beatA = nil, nil
        rg:Show()
        -- nbar56 (the 1668 recheck, R1): the first show on the pace b.hcharge is on - a clock's first look before it (t < HOLD_DELAY:
        -- always so for B) re-paced the sweep to the look (hdEnd) while this started the Cooldown toward F: ~1/3 of a circle's jump
        NB.holdDraw(rg, now, t, frac, b.hdEnd or b.hdPre or sure)
        rg.cd:Show()
    end
    if charged and not rg.charged then
        rg.charged = true
        rg.fullAt, rg.beatA = now, 1                                    -- nbar54: the beat starts
        pcall(rg.cd.Clear, rg.cd)
        rg.full:Show()
        if rg.copy then
            NB.paint(rg.copy, b.hold and NB.holdIcon(b.hold) or NB.B_BACK_TEX)
            rg.copy:Show(); rg.cbg:Show()
        end
        -- nbar30: the casting look at the fill, held (the takeover, opt: its own words follow it, a tap's word takes it back)
        if b.hdDown and not b.hto and type(WC.holdFired) == "function" then pcall(WC.holdFired, b.p, nil, true) end
    end
    -- nbar54: a hold spell's complete ring, still held, fades after its beat too (the casting look has the face since the fill); B's
    -- (no spell, no takeover) stays charged while held - let go: gone
    if charged and rg.fullAt then
        local since = now - rg.fullAt
        if b.hold then rg.beatA = (since < NB.HOLD_FULL_S) and 1 or math.max(0, 1 - (since - NB.HOLD_FULL_S) / NB.HOLD_FULL_FADE) end
        if rg.beatA == 0 then rg:Hide() end
    end
    NB.holdPeel(b, again and not rg.charged or false, now)              -- nbar33: its badge at the corner while it fills
    NB.ringPlace(b)                                                     -- nbar32: filling round the corner, from the fill on the badge
    local ga = charged and 0.95 or (0.25 + 0.55 * frac)
    -- nbar28: the glow's discs, the inner one at ga, the outer ones fainter (a soft edge)
    for i, g in ipairs(rg.glows or { rg.glow }) do pcall(g.SetAlpha, g, ga * (NB.HOLD_GLOW_A[i] or 1) * 0.6) end
    if rg.glow then rg.glow.ga = ga end
    b.hcharge = charged and "charged" or frac
end
-- [held] the tick's own read (nbar22, the 1531 audit: 0 while a window owns the pad - NB.held keeps its last read then, and the
-- router's kept flag can stay up while the window has the release: the ring would have filled on)
function NB.holdTick(held)
    local f = NB.f
    if not (f and f.btn) then return end
    local now = SN(GetTime) or 0
    held = held or NB.held or 0
    local pm = rawget(WC, "padMap")
    local sure = (type(pm) == "table" and type(pm.holdSecs) == "function" and tonumber((select(2, pcall(pm.holdSecs))))) or 0.65
    -- nbar56: the gap since the last poll (the client's frames: the bar polls on the first frame past NB.POLL_S), for NB.holdMargin
    local gap = NB.hdTickAt and (now - NB.hdTickAt) or NB.POLL_S
    NB.hdTickAt = now
    NB.hdGap = math.max(NB.POLL_S, math.min(1, gap))
    for p = 1, 8 do
        local b = f.btn[p]
        if b then
            local down = (math.floor(held / 2 ^ (p - 1)) % 2) == 1
            if down and not b.hdDown then
                b.hdAt = now - NB.POLL_S * 0.5; b.hdSet = NB.set or 1; b.hdSure = sure; b.hdReady = nil; b.hdGame = nil
                b.hdRa, b.hdRq, b.hdPre, b.hdM206, b.hdEnd, b.hdLastQ = nil, nil, nil, nil, nil, nil
                local rg0 = b.hb and b.hb.ring
                if rg0 and rg0.charged then rg0.charged = nil end              -- nbar54: a new press: the last beat hands over
                if b.hto and b.hto.opt and not b.hto.fail then b.hto.fail = now end      -- nbar30: a fill's look not cast: out
                -- nbar47: the place's own ring point, or no ring at all for a double tap (PadMap m226's placeRing; frozen at the press)
                b.hdDbl = nil
                if type(pm) == "table" and type(pm.placeRing) == "function" then
                    local okR, dbl, secs = pcall(pm.placeRing, b.p or p, NB.set or 1)
                    if okR and dbl == true then b.hdDbl = true
                    elseif okR and type(secs) == "number" then b.hdSure = secs end
                end
                -- nbar54: an add-on that says its looks (holdLookAt): until the first look the ring fills toward F (the hold sure
                -- whatever the clock's phase), never charged before the clock says so
                if type(pm) == "table" and type(pm.holdLookAt) == "function" then
                    b.hdM206 = true
                    local okF, fs = pcall(pm.fireSecs)
                    fs = (okF and tonumber(fs)) or 0
                    -- nbar55 (the 1668 review): a place's own hold time (placeRing's R) moves its F with it - F = n x (0.2 + f) + ..., R =
                    -- (n - 1) x 0.2 - ...: n looks more, n x (0.2 + f) more (fireSecs is the clock's own need's)
                    local okS, r0 = pcall(pm.holdSecs)
                    r0 = okS and tonumber(r0) or nil
                    if r0 and r0 > 0 and b.hdSure and b.hdSure > 0 and b.hdSure ~= r0 then
                        fs = fs + (b.hdSure - r0) / 0.2 * (0.2 + (tonumber(pm.ft) or 25) / 1000)
                    end
                    b.hdPre = math.max(b.hdSure or sure, fs)
                end
            end
            -- nbar30: the clock's real phase (PadMap m206): full no earlier than the need-th look's first chance, at once on that look
            if down and b.hdAt and type(pm) == "table" and type(pm.holdLookAt) == "function" then
                local okL, l1, ln, need = pcall(pm.holdLookAt, p)
                if okL and type(l1) == "number" and l1 >= b.hdAt - 0.05 and not b.hdGame then
                    local fts = (tonumber(pm.ft) or 25) / 1000
                    -- nbar54: the need-th look's LATEST time (each look on the first frame past 0.2 s), re-paced from where the ring is
                    local s2 = math.max(NB.HOLD_DELAY + 0.02, l1 + ((tonumber(need) or 3) - 1) * (0.2 + fts) - b.hdAt)
                    local t = now - b.hdAt
                    -- nbar56: from where the drawn sweep is (its one pace; a creep before the look included)
                    local q = math.min(0.999, NB.holdSweep(b, t, b.hdPre or b.hdSure or sure))
                    b.hdGame = true
                    b.hdSure = s2
                    -- nbar55: the sweep's end (s2; a word read after it: on - the creep in NB.holdCharge takes it from there). nbar56: no
                    -- nearer than NB.holdMargin() (two poll gaps: at 134 ms frames one poll is not enough), unless it is F itself
                    local e = math.max(s2, t + NB.holdMargin())
                    if b.hdPre then e = math.min(e, b.hdPre) end
                    b.hdRa, b.hdRq, b.hdEnd = math.max(t, NB.HOLD_DELAY), q, e
                    local rg = b.hb and b.hb.ring
                    if rg and rg.on and not rg.charged and e > t then NB.holdDraw(rg, now, t, q, e) end
                end
                if okL and type(ln) == "number" and ln >= b.hdAt - 0.05 then b.hdReady = true end
            end   -- pressed within the last poll: its middle; its layer (nbar22); nbar27: its fill point, frozen
            b.hdDown = down
            pcall(NB.holdCharge, b, now, b.hdSure or sure)
            -- nbar25: a takeover whose hold is queued (the game's own current read): kept while it is, its end when it stops
            local o = b.hto
            if o and not o.fail and not o.castEnd then                -- (a cast's own "current" is its cast, not a queue)
                local cur = NB.holdCurrent(o)
                if cur == true then o.q = true; o.qOff = nil
                elseif cur == false and o.q and not o.qOff then o.qOff = now end
            end
            pcall(NB.holdOver, b, now)
        end
    end
end

-- nbar2 THE ONE GLYPH RULE (NB and Hub share it; PadMap m119 / m120 draw the same): a face button wears ITS OWN letter (PAD1 A, PAD2 B,
-- PAD3 X, PAD4 Y - the user, m119: "the inspect glyph is Y not X"; the app's harvested rev_a / rev_b / rev_x / rev_y art is keyed the
-- same, Back = rev_b); the layout setting picks the set: "plain" the lettered Ltr_*, else the white Nintendo Rev_* (m120). Where the
-- letter is drawn is the ABXY location (NB.AT_SWAP), never a relabel. The D-pad: the generic arrows.
-- THE GLYPH SET ITS OWN (issue 699: one screen mode showed Nintendo buttons with Xbox chosen - the glyphs followed the ABXY
-- location): the app's Button glyphs setting arrives as db.padGlyphs ("rev" Nintendo, "ltr" Xbox, "shp" PlayStation), sent after Book
-- b99's code 33; none yet = the old rule (the layout's). nbar59: every glyph of ours asks WC.padGlyphSet; padGlyphsPlain only says
-- "not Nintendo"
function WC.padGlyphSet()
    local db = rawget(_G, "WowCompanionSpellsDB")
    if type(db) ~= "table" then return "rev" end
    local g = db.padGlyphs
    if g == "rev" or g == "ltr" or g == "shp" then return g end
    return db.padLayout == "plain" and "ltr" or "rev"
end
function WC.padGlyphsPlain() return WC.padGlyphSet() ~= "rev" end
-- nbar59: the two bumpers' words in each set, by the word PadMap says them in ("LB" / "RB"); the app's Glyphs has the same
WC.PAD_BUMPER = { rev = { LB = "L", RB = "R" }, ltr = { LB = "LB", RB = "RB" }, shp = { LB = "L1", RB = "R1" } }
-- nbar59: PlayStation's faces by the button (the app's Glyphs: A = cross, B = circle, X = square, Y = triangle), the letter after it for
-- a client without the shape
NB.SHP_FACE = { PAD1 = "Cross", PAD2 = "Circle", PAD3 = "Square", PAD4 = "Triangle" }
function WC.padGlyphAtlas(key)
    local set = WC.padGlyphSet()
    local letter = ({ PAD1 = "A", PAD2 = "B", PAD3 = "X", PAD4 = "Y" })[key]
    if letter and set == "shp" then return { "Gamepad_Shp_" .. NB.SHP_FACE[key] .. "_64", "Gamepad_Ltr_" .. letter .. "_64" } end
    if letter then return { "Gamepad_" .. (set == "ltr" and "Ltr_" or "Rev_") .. letter .. "_64" } end
    local d = ({ PADDUP = "Up", PADDDOWN = "Down", PADDLEFT = "Left", PADDRIGHT = "Right" })[key]
    if d then return { "Gamepad_Gen_" .. d .. "_64", "Gamepad_Gen_DPad" .. d .. "_64", "Gamepad_Ltr_" .. d .. "_64" } end
    return {}
end
-- nbar59: the one name of them this client has (the glyph over the target is said by name: PadMap OV.tg.atlasOf, WC.tgPrompt); nil = no
-- such button
function WC.padGlyphOne(key)
    local l = WC.padGlyphAtlas(key)
    local CT = rawget(_G, "C_Texture")
    if #l > 1 and type(CT) == "table" and type(CT.GetAtlasInfo) == "function" then
        for _, a in ipairs(l) do
            local ok, info = pcall(CT.GetAtlasInfo, a)
            if ok and type(info) == "table" then return a end
        end
    end
    return l[1]
end
-- nbar11 THE RING GLYPHS (the bottom band's: CastView's Nintendo preset wears the Switch face lettering and the xbox CROSS D-pad - the
-- Thor's D-pad is a cross; the plain layout the xbox letters): first, then the one glyph rule's atlases (WC.padGlyphAtlas, Hub's too:
-- unchanged), then the letter. [pressed] the held look (the xbox set's is "-down", the Switch set's "-pressed")
NB.RING_FACE = { PAD1 = "a", PAD2 = "b", PAD3 = "x", PAD4 = "y" }
NB.RING_DIR = { PADDLEFT = "left", PADDUP = "up", PADDRIGHT = "right", PADDDOWN = "down" }
-- nbar59: PlayStation's round set, Blizzard's own names (its cross is spelt "crox"; blizzard_sharedxml's inputicontexture.lua, Shapes)
NB.PS_FACE = { PAD1 = "crox", PAD2 = "circle", PAD3 = "square", PAD4 = "triangle" }
function NB.RING_GLYPH(key, pressed)
    local set = WC.padGlyphSet()
    local l = NB.RING_FACE[key]
    if set == "shp" and (l or NB.RING_DIR[key]) then
        return "gamepad-ps-" .. (l and "button" .. NB.PS_FACE[key] or "dpad" .. NB.RING_DIR[key]) .. (pressed and "-down" or "-normal")
    end
    if l then
        if set == "ltr" then return "gamepad-xbox1-button" .. l .. (pressed and "-down" or "-normal") end
        return "gamepad-switch-128x-face-" .. l .. (pressed and "-pressed" or "-normal")
    end
    local d = NB.RING_DIR[key]
    if d then return "gamepad-xbox1-dpad" .. d .. (pressed and "-down" or "-normal") end
    return nil
end
function NB.glyphAtlas(key, pressed)
    local out = {}
    local r = NB.RING_GLYPH(key, pressed == true)
    if r then out[1] = r end
    if pressed == true then local n = NB.RING_GLYPH(key, false); if n then out[#out + 1] = n end end
    for _, a in ipairs(WC.padGlyphAtlas(key)) do out[#out + 1] = a end
    return out
end
NB.GLYPH_WORD = { PAD1 = "A", PAD2 = "B", PAD3 = "X", PAD4 = "Y", PADDUP = "^", PADDDOWN = "v", PADDLEFT = "<", PADDRIGHT = ">" }
-- nbar2: an atlas this client really has (Trail's PRD.atlasOn: GetAtlasInfo knows it and SetAtlas did not return false; a pcall alone
-- counts a refused atlas as drawn)
function NB.atlasOn(tex, a)
    local prd = rawget(WC, "prd")
    if type(prd) == "table" and type(prd.atlasOn) == "function" then
        local ok, r = pcall(prd.atlasOn, tex, a)
        return ok and r == true
    end
    local CT = rawget(_G, "C_Texture")
    if type(CT) == "table" and type(CT.GetAtlasInfo) == "function" then
        local okI, info = pcall(CT.GetAtlasInfo, a)
        if not (okI and type(info) == "table") then return false end
    end
    local ok, r = pcall(function() return tex:SetAtlas(a) end)
    return ok and r ~= false
end
function NB.layout()
    local db = rawget(_G, "WowCompanionSpellsDB")
    return (type(db) == "table" and db.padLayout == "plain") and "plain" or "swap"
end
-- a button's place in its diamond for the layout (the faces move with the ABXY location)
function NB.anchor(b, lay)
    local p = b.p
    local a = (lay == "swap" and NB.AT_SWAP[p]) or NB.AT[p]
    local h = (p <= 4) and 1 or 2
    local cx = (NB.hx or { -NB.DX, NB.DX })[h]                       -- nbar7: each half's centre (the Wings move them apart)
    local cy = (NB.hy or { 0, 0 })[h]
    pcall(b.ClearAllPoints, b)
    -- nbar11: a held button sits 2 units lower (the band's press). nbar14: the diamond's spacing across / up (NB.ox / NB.oy) - the Wings'
    -- flattened diamond (NB.TOP.OFF_X / OFF_Y, the band's shape) while they show, the Nintendo bar's square OFF otherwise
    b:SetPoint("CENTER", b.nbParent, "CENTER", cx + a[1] * (NB.ox or NB.OFF), cy + a[2] * (NB.oy or NB.OFF) - (b.down and 2 or 0))
    b.alay = lay
end

-- THE LIVE LAYER: 1 none, 2 ZL, 3 ZR, 4 both, from the controller's own state (addon code reads C_GamePad.GetDeviceMappedState; the
-- buttons indexed as the router's, ButtonBindingToIndex + 1); while a window owns the pad the game draws the base bar alone
function NB.padIdx(name)
    local gp = rawget(_G, "C_GamePad")
    if type(gp) ~= "table" or type(gp.ButtonBindingToIndex) ~= "function" then return nil end
    local v = num(S(gp.ButtonBindingToIndex, name))
    return (v and v >= 0) and math.floor(v) + 1 or nil
end
function NB.heldSet()
    local gp = rawget(_G, "C_GamePad")
    if type(gp) ~= "table" or type(gp.GetDeviceMappedState) ~= "function" then return 1 end
    local dev = nil
    if type(gp.GetActiveDeviceID) == "function" then dev = num(S(gp.GetActiveDeviceID)) end
    if dev == nil and type(gp.GetCombinedDeviceID) == "function" then dev = num(S(gp.GetCombinedDeviceID)) end
    local ok, st = pcall(gp.GetDeviceMappedState, dev)
    if not ok or type(st) ~= "table" or not WC.isPlain(st) then return 1 end
    local bt = field(st, "buttons")
    if type(bt) ~= "table" or not WC.isPlain(bt) then return 1 end
    -- nbar11: the eight buttons' own held state too (the ring's pressed look; the same plain read, indices looked up once)
    local held = 0
    NB.idx = NB.idx or {}
    for p = 1, 8 do
        local key = NB.KEY_OF[p]
        if NB.idx[key] == nil then NB.idx[key] = NB.padIdx(key) end
        local i = NB.idx[key]
        if i and S(function() return bt[i] end) == true then held = held + 2 ^ (p - 1) end
    end
    NB.held = held
    -- nbar12: the bumpers' own held state (the L / R plates: their pressed look and the targeting pictures they open; the same plain read)
    for _, key in ipairs({ "PADLSHOULDER", "PADRSHOULDER" }) do
        if NB.idx[key] == nil then NB.idx[key] = NB.padIdx(key) or false end
    end
    local lbI, rbI = NB.idx.PADLSHOULDER, NB.idx.PADRSHOULDER
    NB.sh = { l = lbI ~= false and S(function() return bt[lbI] end) == true, r = rbI ~= false and S(function() return bt[rbI] end) == true }
    local li, ri = NB.padIdx("PADLTRIGGER"), NB.padIdx("PADRTRIGGER")
    if not li or not ri then return 1 end
    local lt = S(function() return bt[li] end) == true
    local rt = S(function() return bt[ri] end) == true
    if lt and rt then return 4 elseif lt then return 2 elseif rt then return 3 end
    return 1
end

-- a texture value (a file id, "atlas:<name>", "tex:<path>") onto a texture; false = nothing to show
-- nbar28: an icon's picture sampled inside its baked square bevel (the bottom band's CastView ICON_CROP); an atlas keeps its own
-- coordinates, our own media (AddOns\WowCompanion) is drawn whole
NB.ICON_TC = 0.07
function NB.crop(tx, on)
    local c = on and NB.ICON_TC or 0
    pcall(tx.SetTexCoord, tx, c, 1 - c, c, 1 - c)
end
function NB.paint(tx, v)
    if v == nil or v == false then pcall(tx.SetTexture, tx, nil); return false end
    if type(v) == "number" then
        local ok = pcall(tx.SetTexture, tx, v)
        if ok then NB.crop(tx, true) end
        return ok
    end
    if type(v) == "string" then
        if v:sub(1, 6) == "atlas:" then return (pcall(tx.SetAtlas, tx, v:sub(7))) end
        local p = (v:sub(1, 4) == "tex:") and v:sub(5) or v
        local ok = pcall(tx.SetTexture, tx, p)
        if ok then NB.crop(tx, not p:lower():find("addons\\wowcompanion", 1, true)) end
        return ok
    end
    return false
end

-- nbar11 THE RING LOOK's art (the game's own atlases, as the bottom band draws them; CastView.drawSlot): the slot ring by shape and
-- state, the empty slot's own art by position, the focus glow, the masks
NB.MASK_FILE = "Interface\\CharacterFrame\\TempPortraitAlphaMask"
NB.WELL = { 10 / 255, 8 / 255, 6 / 255 }                     -- CastView's WELL (0xFF0A0806)
NB.SLOT_DIR = { "left", "up", "right", "down" }
function NB.ringAtlas(circle, state)
    return "gamepad-actionbar-" .. (circle and "circleslot" or "squareslot") .. "-border-" .. (state or "normal")
end
-- nbar59: [set] the glyph set (WC.padGlyphSet): PlayStation's shape in an empty face slot, the letters for both others as before
function NB.slotAtlas(p, pressed, set)
    local sfx = pressed and "-pressed" or "-normal"
    if p <= 4 then return "gamepad-actionbar-squareslot-generic-dpad" .. NB.SLOT_DIR[p] .. sfx end
    if set == "shp" then return "gamepad-actionbar-circleslot-ps-" .. NB.SHP_FACE[NB.KEY_OF[p]]:lower() .. sfx end
    return "gamepad-actionbar-circleslot-xbox-" .. (NB.RING_FACE[NB.KEY_OF[p]] or "a") .. sfx
end
-- a mask over [t] (the round / rounded-square atlas, else the portrait mask file for a circle); nil = none (the square's crop instead)
function NB.maskFor(b, t, circle)
    local okM, m = pcall(function() return b:CreateMaskTexture() end)
    if not (okM and type(m) == "table") then return nil end
    pcall(m.SetAllPoints, m, t)
    local on = NB.atlasOn(m, circle and "CircleMask" or "SquareMask")
    if not on and circle then
        on = pcall(m.SetTexture, m, NB.MASK_FILE, "CLAMPTOBLACKADDITIVE", "CLAMPTOBLACKADDITIVE")
    end
    if not on then return nil end
    return m
end
-- the look built once per button (out of combat or in: plain textures on our own frame)
function NB.skin(b)
    local circle = b.circle
    b.mask = NB.maskFor(b, b.icon, circle)                    -- the icon's (and the dim's) shape
    b.wmask = NB.maskFor(b, b.bg, circle)                     -- the well's
    if b.mask then
        pcall(b.icon.AddMaskTexture, b.icon, b.mask)
        pcall(b.dim.AddMaskTexture, b.dim, b.mask)
    else
        pcall(b.icon.SetTexCoord, b.icon, 0.08, 0.92, 0.08, 0.92)      -- no mask: the icon's own border cropped
    end
    if b.wmask then pcall(b.bg.AddMaskTexture, b.bg, b.wmask) end
    if circle then
        for _, c in ipairs({ b.cd, b.ch }) do
            pcall(c.SetSwipeTexture, c, NB.MASK_FILE)
            pcall(c.SetUseCircularEdge, c, true)
        end
    end
    b.ringOn = NB.atlasOn(b.ring, NB.ringAtlas(circle, "normal"))
    b.rs = b.ringOn and "normal" or nil
    if b.ringOn then b.ring:Show() else b.ring:Hide() end
    b.focusOn = NB.atlasOn(b.focus, "gamepad-actionbar-focus-bg-" .. (circle and "circ" or "square"))
    if b.focusOn then pcall(b.focus.SetAlpha, b.focus, 0.4); b.focus:Show() else b.focus:Hide() end
    b.wellKind = nil
    NB.well(b, false)
    -- the glyph's backing disc (shown only for the letter fallback)
    b.gmask = NB.maskFor(b, b.gdisc, true)
    if b.gmask then pcall(b.gdisc.AddMaskTexture, b.gdisc, b.gmask) end
    pcall(b.gdisc.SetColorTexture, b.gdisc, 0.05, 0.04, 0.03, 0.85)
    b.gdisc:Hide()
end
-- the well: the dark disc under the icon, or an empty slot's own art (the D-pad arrow / the face letter's slot); without the ring art
-- (a client refusing the atlases) today's plain dark square
function NB.well(b, empty)
    local gs = WC.padGlyphSet()
    local kind = (empty and b.ringOn) and ("slot" .. (b.down and "P" or "") .. gs) or "well"      -- nbar59: the set in it
    if kind == b.wellKind then return end
    b.wellKind = kind
    if kind ~= "well" and (NB.atlasOn(b.bg, NB.slotAtlas(b.p, b.down, gs)) or NB.atlasOn(b.bg, NB.slotAtlas(b.p, b.down))) then
        pcall(b.bg.SetVertexColor, b.bg, 1, 1, 1)
        return
    end
    if b.ringOn then pcall(b.bg.SetColorTexture, b.bg, NB.WELL[1], NB.WELL[2], NB.WELL[3], 1)
    else pcall(b.bg.SetColorTexture, b.bg, 0, 0, 0, 0.45) end
end
-- the ring's state: pressed while held, disabled when empty or unusable, else normal (set only on a change)
function NB.ring(b)
    if not b.ringOn then return end
    local st = (b.down and "pressed") or ((b.kind == "empty" or b.look == "unusable") and "disabled") or "normal"
    if st == b.rs then return end
    if NB.atlasOn(b.ring, NB.ringAtlas(b.circle, st)) then b.rs = st
    else NB.atlasOn(b.ring, NB.ringAtlas(b.circle, "normal")); b.rs = "normal" end
end

-- one button of our bar: plain frames only (no template but the game's plain cooldown swipe), never the mouse. nbar11: the ring look's
-- layers bottom to top as CastView.drawSlot's - focus glow, well (or the empty slot's art), icon (masked), sweeps, dim, ring, glyph
function NB.button(parent, p)
    local circle = p >= 5
    local sz = circle and NB.BC or NB.B
    local b = CreateFrame("Frame", nil, parent)
    b:SetSize(sz, sz)
    pcall(b.EnableMouse, b, false)
    b.p, b.nbParent, b.circle, b.sz = p, parent, circle, sz
    b.focus = b:CreateTexture(nil, "BACKGROUND", nil, -8)
    b.focus:SetPoint("CENTER", b, "CENTER", 0, 0)
    b.focus:SetSize(sz + NB.FOCUS, sz + NB.FOCUS)
    b.bg = b:CreateTexture(nil, "BACKGROUND")
    b.bg:SetAllPoints(b)
    b.icon = b:CreateTexture(nil, "ARTWORK")
    b.icon:SetPoint("TOPLEFT", b, "TOPLEFT", NB.INSET, -NB.INSET)
    b.icon:SetPoint("BOTTOMRIGHT", b, "BOTTOMRIGHT", -NB.INSET, NB.INSET)
    b.cd = CreateFrame("Cooldown", nil, b, "CooldownFrameTemplate")
    b.cd:SetAllPoints(b.icon)
    pcall(b.cd.EnableMouse, b.cd, false)
    pcall(b.cd.SetDrawEdge, b.cd, false)
    -- the charge sweep: the edge alone, as the game's own buttons draw a recharge
    b.ch = CreateFrame("Cooldown", nil, b, "CooldownFrameTemplate")
    b.ch:SetAllPoints(b.icon)
    pcall(b.ch.EnableMouse, b.ch, false)
    pcall(b.ch.SetDrawSwipe, b.ch, false)
    pcall(b.ch.SetDrawEdge, b.ch, true)
    -- the fallback's "cooling" dim (no sweep: the times are secret in a fight)
    b.dim = b:CreateTexture(nil, "OVERLAY")
    b.dim:SetAllPoints(b.icon)
    pcall(b.dim.SetColorTexture, b.dim, 0, 0, 0, 0.6)
    b.dim:Hide()
    -- nbar11: the ring, the glyph badge and the count over the sweeps (a plain child frame a few levels up, never the mouse)
    local top = CreateFrame("Frame", nil, b)
    pcall(top.EnableMouse, top, false)
    top:SetAllPoints(b)
    pcall(function() top:SetFrameLevel(b:GetFrameLevel() + 3) end)
    b.top = top
    b.ring = top:CreateTexture(nil, "OVERLAY", nil, 1)
    b.ring:SetAllPoints(b)
    local gx, gy = NB.GLYPH_AT[1], circle and NB.GLYPH_AT[3] or NB.GLYPH_AT[2]
    b.gdisc = top:CreateTexture(nil, "OVERLAY", nil, 1)
    b.gdisc:SetSize(NB.GLYPH, NB.GLYPH)
    b.gdisc:SetPoint("CENTER", b, "CENTER", gx, gy)
    b.glyph = top:CreateTexture(nil, "OVERLAY", nil, 2)
    b.glyph:SetSize(NB.GLYPH, NB.GLYPH)
    b.glyph:SetPoint("CENTER", b, "CENTER", gx, gy)
    b.word = top:CreateFontString(nil, "OVERLAY", "GameFontNormalSmall")
    b.word:SetPoint("CENTER", b.glyph, "CENTER", 0, 0)
    b.count = top:CreateFontString(nil, "OVERLAY", "NumberFontNormalSmall")
    pcall(function() local fn, sz2 = b.count:GetFont(); if fn then b.count:SetFont(fn, sz2 or 12, "OUTLINE") end end)
    b.count:SetPoint("BOTTOMRIGHT", b, "BOTTOMRIGHT", -3, 3)
    NB.skin(b)
    return b
end
-- nbar11: the held buttons' pressed look (ring, glyph, the 2-unit drop) at once, between two redraws (the tick's poll)
-- nbar50: B's hold badge while its binding shows (the user on test 1634: "For the hold b back it should show the little red home spiral
-- as its hold icon"): the hold badge every button's hold spell wears (NB.holdBadge, its corner), with our red Home swirl in it; no
-- cooldown, no shade. Not shown: holdShow has already hidden it (B takes no hold spell)
NB.B_BACK_TEX = "tex:Interface\\AddOns\\WowCompanion\\Media\\home_red_swirl"
function NB.bBack(b, on)
    b.bkOn = (on == true) or nil                                         -- nbar54: B's ring round the swirl while it shows
    if not on then return end
    local hb = NB.holdBadge(b)
    local x, y = NB.holdSpot(b, NB.layout())
    b.hbx, b.hby, b.hbAt = x, y, nil
    NB.hbPlace(b, b.hbV or b.hmV or 0)
    NB.paint(hb.icon, NB.B_BACK_TEX)
    pcall(hb.icon.SetVertexColor, hb.icon, 1, 1, 1)
    pcall(hb.icon.SetDesaturated, hb.icon, false)
    pcall(hb.cd.Clear, hb.cd)
    hb:Show()
end
function NB.pressLook(mask)
    local f = NB.f
    if not (f and f.btn) then return end
    local lay = NB.layout()
    for p = 1, 8 do
        local b = f.btn[p]
        local down = (math.floor((mask or 0) / 2 ^ (p - 1)) % 2) == 1
        if b and down ~= (b.down == true) then
            b.down = down
            NB.anchor(b, lay)
            NB.ring(b)
            NB.well(b, b.kind == "empty")
            NB.glyph(b)
        end
    end
end
-- nbar11: the focus glow's flash on a layer change (1 -> 0.4 over 0.33 s, the band's FOCUS_MS)
function NB.focusTick()
    local f = NB.f
    if not (f and f.btn and NB.focusAt) then return end
    local t = ((SN(GetTime) or 0) - NB.focusAt) / 0.33
    local a = 0.4 + 0.6 * (1 - math.max(0, math.min(1, t)))
    for p = 1, 8 do local b = f.btn[p]; if b and b.focusOn then pcall(b.focus.SetAlpha, b.focus, a) end end
    if t >= 1 then NB.focusAt = nil end
end

function NB.build()
    if NB.built then return NB.f end
    local f = CreateFrame("Frame", "WowCompanionNintendoBar", UIParent)
    pcall(f.EnableMouse, f, false)
    pcall(f.SetFrameStrata, f, "MEDIUM")
    f:SetSize(2 * NB.DX + 2 * NB.OFF + NB.B, 2 * NB.OFF + NB.B)
    f.btn = {}
    for p = 1, 8 do
        local b = NB.button(f, p)
        NB.anchor(b, NB.layout())                 -- nbar2: the faces at the layout's ABXY location
        f.btn[p] = b
    end
    -- the layer held now, over the bar's middle (none for the bare layer)
    f.layer = f:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    f.layer:SetPoint("CENTER", f, "CENTER", 0, 0)
    NB.topParts(f)                                -- nbar7: the Wings' ZL / ZR chips and swing lines (hidden out of a fight)
    f:Hide()
    f:SetScript("OnUpdate", function(_, el) NB.tick(el) end)
    -- nbar2: the stock bar's spot / scale again when the UI scale or the screen changes
    pcall(f.RegisterEvent, f, "UI_SCALE_CHANGED")
    pcall(f.RegisterEvent, f, "DISPLAY_SIZE_CHANGED")
    -- nbar13 (PadMap m188, the user's pick 2026-11-23 "Re-wire the trigger reading when a controller connects or changes"): the held
    -- layer's button numbers (NB.idx, looked up once) are read again after a controller comes, goes or changes (a plain table of ours)
    for _, e in ipairs(NB.PAD_EV) do pcall(f.RegisterEvent, f, e) end
    f:SetScript("OnEvent", function(_, e)
        if NB.PAD_SET[e] then NB.idx = nil; return end
        if NB.on then pcall(NB.place) end
    end)
    NB.f, NB.built = f, true
    NB.place()
    return f
end

-- the stock bar's spot: its centre, read only (a plain number out of a fight), else bottom centre
-- nbar3: the stock centre and scale (cx, cy in the stock bar's own units, k its scale over UIParent's), or the last one read
function NB.stock()
    local mf = mainFrame()
    local cx, cy = nil, nil
    if mf ~= nil and type(field(mf, "GetCenter")) == "function" then
        local r = PCALL(mf.GetCenter, mf)
        if r[1] then cx, cy = num(SV(r[2])), num(SV(r[3])) end
    end
    local es = num(MS(mf, "GetEffectiveScale"))
    local us = num(MS(UIParent, "GetEffectiveScale"))
    local k = (es and us and us > 0 and es > 0) and es / us or nil
    if not (cx and cy and cx > 0 and cy > 0) and NB.lastC then
        -- nbar2: a fight hides the centre (secret): the last spot read stays (never moved to the default mid-fight)
        cx, cy, k = NB.lastC[1], NB.lastC[2], k or NB.lastC[3]
    end
    k = k or 1
    if cx and cy and cx > 0 and cy > 0 then return cx, cy, k end
    return nil, nil, k
end
-- nbar3: the layout's entry for the bar now (offset in UIParent units, scale as a factor)
function NB.layEntry()
    local L = WC.lay
    local e = type(L) == "table" and type(L.get) == "function" and L.get("nbar") or nil
    local sc = math.max(NB.S_MIN, math.min(NB.S_MAX, (e and num(e.s)) or 100)) / 100
    local ox, oy = 0, 0
    if e and type(L.u) == "function" then ox, oy = L.u(num(e.dx) or 0), L.u(num(e.dy) or 0) end
    return ox, oy, sc
end
function NB.place()
    local f = NB.f
    if not f then return end
    local cx, cy, k = NB.stock()
    -- nbar7: while the Wings show they hold the frame (the stock spot is still remembered; the next solve re-fits)
    if NB.top and NB.top.shown then
        if cx and cy then NB.lastC = { cx, cy, k } end
        NB.top.key, NB.top.dirty = nil, true
        return
    end
    local ox, oy, sc = NB.layEntry()
    -- nbar2: the stock bar's own scale on ours (its buttons the stock size); nbar3: times the layout's size, the offsets in our own units.
    -- nbar14: the top layout editor's preview of the Wings (the flag on, Nintendo mode off: NB.topEdit) is drawn at the FIGHT's size - the
    -- band's match (NB.TOP.MATCH_S px per unit) - and in its flattened shape, so the piece placed is what the fight shows
    local kf = k
    if NB.top and NB.top.edit and not NB.on then
        local _, _, kk = NB.topScreen()
        kf = NB.TOP.MATCH_S / kk
        NB.ox, NB.oy = NB.TOP.OFF_X, NB.TOP.OFF_Y
    elseif not (NB.top and NB.top.shown) then
        NB.ox, NB.oy = nil, nil
    end
    pcall(f.SetScale, f, kf * sc)
    NB.scale, NB.lsc = kf, sc
    pcall(f.ClearAllPoints, f)
    -- (the stock centre in UIParent units is cx * k; in our frame's units cx * k / (kf * sc) - cx / sc at the stock scale)
    local r = (kf == k) and 1 or k / kf
    if cx and cy then
        NB.lastC = { cx, cy, k }
        -- ours = that plus the layout's offset, in our frame's units
        f:SetPoint("CENTER", UIParent, "BOTTOMLEFT", cx * r / sc + ox / (kf * sc), cy * r / sc - oy / (kf * sc))
        NB.at = "stock"
    else
        f:SetPoint("BOTTOM", UIParent, "BOTTOM", ox / (kf * sc), NB.Y_DEF * r / sc - oy / (kf * sc))
        NB.at = "default"
    end
    if f.btn then local lay = NB.layout(); for p = 1, 8 do if f.btn[p] then NB.anchor(f.btn[p], lay) end end end
end
-- nbar3 THE NINTENDO BAR AS A LAYOUT PIECE (Hub's editor gathers it): its anchor is the bar's centre, 1080-line pixels from the top-left
local function layK()
    local L = WC.lay
    if type(L) == "table" and type(L.screen) == "function" then local W, _, kk = L.screen(); return W, kk end
    return 1920, 1
end
local function barSize()
    -- nbar12: while the top-screen flag is on, the piece is the Wings' joined bar: the diamonds' spread plus each half's outer reach (the
    -- L / R plates, the chips, Party mode's chord row) - the editor's box the size of what shows in the fight
    if type(NB.topFlag) == "function" and NB.topFlag() and type(NB.halfBox) == "function" then
        local _, _, ax = NB.halfBox()
        return 2 * (NB.DX + ax), 2 * NB.TOP.OFF_Y + NB.B                -- nbar14: the flattened diamond's height
    end
    return 2 * NB.DX + 2 * NB.OFF + NB.B, 2 * NB.OFF + NB.B
end
-- nbar14: the piece's px per bar unit - the Wings' match size while the top-screen flag is on, else the stock bar's (k x kk)
function NB.pieceS(k, kk)
    if type(NB.topFlag) == "function" and NB.topFlag() and NB.TOP then return NB.TOP.MATCH_S end
    return k * kk
end
NB.lay = {
    id = "nbar", sn = NB.S_MIN, sx = NB.S_MAX, ss = NB.S_STEP,
    -- the stock bar's centre (no entry), else the default spot's
    base = function()
        local W, kk = layK()
        local cx, cy, k = NB.stock()
        local uh = 1080 / kk
        if cx and cy then return cx * k * kk, (uh - cy * k) * kk end
        local _, bh = barSize()
        return W / 2, (uh - NB.Y_DEF * k - bh * k / 2) * kk
    end,
    size = function(e)
        local _, kk = layK()
        local _, _, k = NB.stock()
        local sc = ((e and num(e.s)) or 100) / 100
        local bw, bh = barSize()
        local ps = NB.pieceS(k, kk)
        return bw * ps * sc, bh * ps * sc
    end,
    off = function(w, h) return -w / 2, -h / 2 end,
    on = function() return NB.on == true end,
    -- nbar7 ("Combat bar", SPEC section 11): listed while the top-screen combat bar is on too, so it can be placed (an entry = Auto off)
    want = function() return NB.on == true or NB.topFlag() end,
    apply = function() pcall(NB.place); if NB.top then NB.top.dirty = true end end,
}

-- a ref from PadMap's views ({ n, id, i } a spell; { n, i, t, key } a whole-button thing) -> an entry. nbar3: a player's MACRO (t =
-- "macro") is the spell it would cast now (PadMap m165's look: `ms`, or WC.padMap.macLook for a form's raw entry): that spell's
-- picture, cooldown / GCD sweep and tints, as the game's own macro button; a macro using an item: its picture
local function refEntry(ref)
    if type(ref) ~= "table" then return { kind = "empty" } end
    if ref.t == "macro" then
        local lk = ref
        local pm = rawget(WC, "padMap")
        if ref.ms == nil and ref.mt == nil and type(pm) == "table" and type(pm.macLook) == "function" then
            local ok, l = pcall(pm.macLook, ref.n)
            if ok and type(l) == "table" then lk = l end
        end
        local sid = num(lk.ms)
        if sid then return { kind = "spell", id = sid, icon = lk.i or ref.i } end
        return { kind = "icon", icon = lk.i or ref.i }
    end
    if ref.t ~= nil then return { kind = "icon", icon = ref.i } end
    local id = num(ref.id)
    local ic = ref.i
    if ic == nil and id then ic = num(S(api("C_Spell", "GetSpellTexture"), id)) end
    return { kind = "spell", id = id, icon = ic }
end
-- the stock bar's own button at this place (its layer follows a stance / form / possess bar's override)
local function slotEntry(d, hasTarget)
    if d == nil or d.k == "" then return { kind = "empty" } end
    if d.k == "fixed" then
        local ic = d.live and liveIcon(d, hasTarget) or iconOf(d.btn)
        return { kind = "icon", icon = ic }
    end
    if d.k == "pet" then
        local r = PCALL(_G.GetPetActionInfo, d.s)
        local ic = nil
        if r[1] then
            local name, tex = realStr(SV(r[2])), SV(r[3])
            if type(WC.petTok) == "table" and WC.petTok.isToken(SV(r[4]), name) then ic = WC.petTok.icon(tex) or texVal(tex)
            else ic = texVal(tex) end
        end
        return { kind = "slot", d = d, icon = ic or iconOf(d.btn) }
    end
    return { kind = "slot", d = d, icon = texVal(S(A("GetActionTexture"), d.s)) or iconOf(d.btn) }
end
NB.refEntry, NB.slotEntry = refEntry, slotEntry

-- WHAT A PRESS DOES at (set, p) now -> an entry { kind = "slot" (d) / "spell" (id) / "icon" / "empty", icon }
-- `fight` = the ROUTER's fight switch with Combat controls on (NB.fightCtx: off, no fight text is armed and a press casts the slot);
-- `form` = the active form's spell id (its own In-combat set on the bare layer, PadMap m55: the router's "wc-ff-<form>-<pos>")
function NB.resolve(set, p, lay, page, fight, dpadOn, hasTarget, form)
    local d = lay and lay.d and lay.d[p] or nil
    local v = nil
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.slotAt) == "function" then
        local ok, r = pcall(pm.slotAt, page, set, p)
        if ok and type(r) == "table" then v = r end
    end
    -- nbar2: what the button holds outside the fight pictures: a command / binding (also under a fight-layer entry: its Otherwise)
    local function base()
        if v then
            -- nbar37 (PadMap m210): a spell radial's command is its shown spell (its picture, sweeps, tints; trigcd's place)
            if v.kind == "command" and num(v.sid) then return { kind = "spell", id = num(v.sid), icon = v.i } end
            if v.kind == "combat" and v.ov and v.base == "command" and type(v.o) == "table" and num(v.o.sid) then
                return { kind = "spell", id = num(v.o.sid), icon = v.o.i }
            end
            if v.kind == "command" or v.kind == "bind" then return { kind = "icon", icon = v.i } end
            if v.kind == "combat" and v.ov and (v.base == "bind" or v.base == "command") and type(v.o) == "table" then
                return { kind = "icon", icon = v.o.i }
            end
        end
        return slotEntry(d, hasTarget)
    end
    if fight and form and type(pm) == "table" and type(pm.formFight) == "function" and (set ~= 1 or p ~= 7) then
        -- nbar2: in a form, its own In-combat spell (or whole-button thing) wins on the bare layer, as the router and Home (OV.fightAt)
        -- nbar28 (PadMap m204): on every layer (the set's own place)
        local ok, e = pcall(pm.formFight, form, p, set)
        if ok and type(e) == "table" then return refEntry(e) end
        -- nbar35 (issue 636): on the trigger layer the game's Stance Bar lies over (the live layer's override "stance"), the press is
        -- the form bar's own button - the router's fallback is the live slot's fight text, and a form bar's slot has none of the
        -- caster's - so its slot is the picture (and trigcd's place), never the caster's In-combat entry / command for that place
        if set ~= 1 and type(lay) == "table" and lay.ov == "stance" then return slotEntry(d, hasTarget) end
    end
    if set == 1 and p <= 4 then
        -- the bare D-pad: the fight layer's In-combat spell in a fight, else DS Forever's toolbar while the router holds it
        if fight and v and v.kind == "combat" and v.ov and type(v.c) == "table" then return refEntry(v.c) end
        if dpadOn then return { kind = "icon", icon = NB.TOOLBAR_BY[(NB.dirs or {})[tostring(p)] or ""] or NB.TOOLBAR[p] } end
        return base()                                   -- nbar2: a command / binding on the bare D-pad (no toolbar) too
    end
    if set == 1 then
        -- the bare faces: the game's fixed four; a face's own fight spell (PadMap's FACE: X / Y / A) in a fight
        if fight and v and type(v.cf) == "table" then return refEntry(v.cf) end
        return slotEntry(d, hasTarget)
    end
    if fight and v and v.kind == "combat" and v.ov and type(v.c) == "table" then return refEntry(v.c) end
    return base()
end

-- nbar2: the fight switch as the ROUTER has it, and the form now. The router's own switch (PadMap's sw: the fight or an attack /
-- auto-repeat armed, not given back by B) is WC.tgGrown (the Y router button's attributes: true / false, nil = not routed: then the
-- fight itself); nothing of it while Combat controls are off (no fight text armed: a press casts the slot)
function NB.fightCtx(fight)
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.combatOn) == "function" then
        local ok, on = pcall(pm.combatOn)
        if ok and on == false then return false, nil end
    end
    local sw = fight
    if type(WC.tgGrown) == "function" then
        local ok, g = pcall(WC.tgGrown)
        if ok and (g == true or g == false) then sw = g end
    end
    if not sw then return false, nil end
    local form = nil
    if type(pm) == "table" and type(pm.forms) == "function" then
        local ok, fs = pcall(pm.forms)
        if ok and type(fs) == "table" then
            for _, fo in ipairs(fs) do if type(fo) == "table" and fo.on == true and type(fo.id) == "number" then form = fo.id end end
        end
    end
    return true, form
end

-- the spell's own NeverSecret "active" flag (the fallback's dim), not the GCD's
local function spellCooling(id)
    local ok, t = CALL(api("C_Spell", "GetSpellCooldown"), id)
    if not ok or type(t) ~= "table" or not WC.isPlain(t) then return nil end
    if tfield(t, "isActive") ~= true then return false end
    return tfield(t, "isOnGCD") ~= true
end

-- (nbar58: the hold badge above is written before spellCooling: it reads it here)
function NB.cooling(id) return spellCooling(id) == true end

-- nbar58 THE LIGHT EDGE (issue 720; the app's HoldArt.cdEdge): the dark sweep is hard to see on a not-usable (grey) picture, so its OWN
-- cooldown also has the game's own light line on the sweep's moving edge: a second plain swipe, its edge alone (as the recharge's b.ch),
-- made the first time it is needed and fed the same cooldown WITHOUT the global one - the duration object with ignoreGCD (the game leaves
-- the GCD out: isOnGCD is trusted only inside SPELL_UPDATE_COOLDOWN), or tcd1's estimate [est], which says which it is. [o] = a button or
-- its hold badge (its .icon and .cd), [round] its shape, [get] / [arg] = the getter that fed its sweep; neither = no edge now
function NB.edge(o, round, get, arg, est)
    local ed = o.ed
    if get == nil and est == nil then
        if o.edOn then o.edOn, o.edSig = nil, nil; pcall(ed.Clear, ed) end
        return
    end
    if not ed then
        ed = CreateFrame("Cooldown", nil, o, "CooldownFrameTemplate")
        ed:SetAllPoints(o.icon)
        pcall(ed.EnableMouse, ed, false)
        pcall(function() ed:SetFrameLevel(o.cd:GetFrameLevel() + 1) end)            -- over the sweep's dark, under the ring and the number
        pcall(ed.SetDrawSwipe, ed, false)
        pcall(ed.SetDrawBling, ed, false)
        pcall(ed.SetDrawEdge, ed, true)
        pcall(ed.SetHideCountdownNumbers, ed, true)
        if round then pcall(ed.SetUseCircularEdge, ed, true) end
        o.ed = ed
    end
    if est then                                                         -- our own plain numbers, set once per estimate
        if o.edSig ~= est then o.edSig, o.edOn = est, true; pcall(ed.SetCooldown, ed, est.t0, est.d) end
        return
    end
    local ok, obj = pcall(get, arg, true)                               -- ignoreGCD
    if ok and type(obj) ~= "nil" and pcall(ed.SetCooldownFromDurationObject, ed, obj, true) then o.edOn, o.edSig = true, nil
    elseif o.edOn then o.edOn, o.edSig = nil, nil; pcall(ed.Clear, ed) end
end
-- the button's: grey (NB.tint's look) with its own cooldown running - a slot's sampled flag (st.cd), a spell's NeverSecret isActive;
-- [route] = NB.cool's (nil: none, or a takeover's face over the button)
function NB.greyEdge(b, e, st, tk, route)
    local get, est = nil, nil
    if b.look == "unusable" then
        if route == "est" then
            local tc = rawget(WC, "trigCd")
            local c = type(tc) == "table" and tc.cur[tk] or nil
            if c and not c.g then est = c end
        elseif route == "dur" then
            local own
            if e.kind == "slot" then own = st ~= nil and st.cd == 1 else own = NB.cooling(e.id) end
            if own then get = b.cdGet end
        end
    end
    NB.edge(b, b.circle, get, b.cdArg, est)
end

-- THE SWEEPS: a duration object straight to the swipe (never read, compared or computed); else the dim. -> the route used
-- nbar34 (issues 602 / 630): a PET action takes its spell's duration object (GetPetActionInfo's spellID; it had none at all); an action
-- slot whose action object is missing or refused tries its spell's; then a trigger layer's place ([tk], tcd1's key) with no object
-- takes tcd1's estimate on its own swipe - OUR plain numbers (the learned start / length, as the hold ring's SetCooldown), set once
-- per estimate - and the dim is left for a cooling place with no length known
function NB.cool(b, e, st, tk)
    local cdf, chf = b.cd, b.ch
    local setDur = type(field(cdf, "SetCooldownFromDurationObject")) == "function"
    local getCd, getCh, arg, sid = nil, nil, nil, nil
    if e.kind == "slot" and e.d and e.d.k ~= "pet" and (e.d.s or 0) > 0 then
        getCd, getCh, arg = api("C_ActionBar", "GetActionCooldownDuration"), api("C_ActionBar", "GetActionChargeDuration"), e.d.s
        sid = spellIdOf(e.d)
    elseif e.kind == "slot" and e.d and e.d.k == "pet" and (e.d.s or 0) > 0 then
        local r = PCALL(_G.GetPetActionInfo, e.d.s)
        local pid = r[1] and num(SV(r[8])) or nil                         -- nbar34: the pet action's spell
        if pid then getCd, getCh, arg = api("C_Spell", "GetSpellCooldownDuration"), api("C_Spell", "GetSpellChargeDuration"), pid end
    elseif e.kind == "spell" and e.id then
        getCd, getCh, arg = api("C_Spell", "GetSpellCooldownDuration"), api("C_Spell", "GetSpellChargeDuration"), e.id
    end
    local stats = NB.stats
    local tc = rawget(WC, "trigCd")
    local est = tk and type(tc) == "table" and type(tc.cur) == "table" and tc.cur[tk] or nil
    if arg == nil and not est then
        pcall(cdf.Clear, cdf); pcall(chf.Clear, chf); b.dim:Hide(); b.estSig = nil
        if e.kind == "slot" and st ~= nil and st.cd == 1 then b.dim:Show() end      -- nbar34: a pet action cooling, no length known
        return nil
    end
    local route = nil
    if setDur and getCd then
        local ok, obj = pcall(getCd, arg, false)
        if ok and type(obj) ~= "nil" and pcall(cdf.SetCooldownFromDurationObject, cdf, obj, true) then
            route = "dur"
            b.cdGet, b.cdArg = getCd, arg                               -- nbar58: what fed it (the light edge's: NB.greyEdge)
            if stats then stats.ok = stats.ok + 1 end
        elseif stats then stats.fail = stats.fail + 1 end
    end
    if route == nil and setDur and sid then                             -- nbar34: the slot's spell's object instead
        local g2 = api("C_Spell", "GetSpellCooldownDuration")
        local ok, obj = false, nil
        if g2 then ok, obj = pcall(g2, sid, false) end
        if ok and type(obj) ~= "nil" and pcall(cdf.SetCooldownFromDurationObject, cdf, obj, true) then
            route = "dur"
            b.cdGet, b.cdArg = g2, sid
            if stats then stats.ok = stats.ok + 1 end
        end
    end
    local chOk = false
    if setDur and getCh then
        local ok, obj = pcall(getCh, arg)
        if ok and type(obj) ~= "nil" and pcall(chf.SetCooldownFromDurationObject, chf, obj, true) then chOk = true end
    end
    if not chOk then pcall(chf.Clear, chf) end
    if stats and chOk then stats.ch = stats.ch + 1 end
    if route == "dur" then b.dim:Hide(); b.estSig = nil; return "dur" end
    -- nbar34: tcd1's estimate (plain numbers of our own, never a secret) while it runs
    local now = SN(GetTime) or 0
    if est and type(est.t0) == "number" and type(est.d) == "number" and now < est.t0 + est.d then
        local sig = est.t0 .. ":" .. est.d
        if b.estSig == sig or pcall(cdf.SetCooldown, cdf, est.t0, est.d) then
            b.estSig = sig
            b.dim:Hide()
            if stats then stats.est = (stats.est or 0) + 1 end
            return "est"
        end
    end
    b.estSig = nil
    pcall(cdf.Clear, cdf)
    -- the fallback: dimmed while the game's NeverSecret flag says it cools (the bars' own cd, the GCD left out)
    local cooling
    if e.kind == "slot" then cooling = st ~= nil and st.cd == 1 else cooling = spellCooling(arg) end
    if cooling then b.dim:Show() else b.dim:Hide() end
    return "dim"
end

-- nbar42 COOLDOWN NUMBERS (see the note at nbar42 above): what each button's number counts to (b.cnEnd, game time), its text, the switch
NB.CDN_GCD = 1.5                    -- a cooldown this long or shorter is the GCD's: no number
NB.CDN_TXT = {}                     -- shown value -> its text (seconds 1-59; minutes as -n), made once each
NB.cdnEp = 0                        -- SPELL_UPDATE_COOLDOWN's count while on (a spell button reads again after one)
-- a value's text: n > 0 seconds, n < 0 minutes ("2m"); cached
function NB.cdnText(v)
    local t = NB.CDN_TXT[v]
    if not t then
        t = (v < 0) and (tostring(-v) .. "m") or tostring(v)
        NB.CDN_TXT[v] = t
    end
    return t
end
-- the value shown for [left] seconds: 0 = none; whole seconds rounded up; from 60 s the minutes rounded up (as a negative number)
function NB.cdnValue(left)
    if type(left) ~= "number" or left <= 0 then return 0 end
    local s = math.ceil(left)
    if s >= 60 then return -math.ceil(left / 60) end
    return s
end
-- the button's number: one FontString on the ring's frame (over the sweeps), centred on the icon, white with a thick dark outline
function NB.cdnMake(b)
    local fs = b.top:CreateFontString(nil, "OVERLAY", "NumberFontNormal")
    local size = math.floor((b.sz or NB.B) * 0.42 + 0.5)
    pcall(function() local fn = fs:GetFont(); if fn then fs:SetFont(fn, size, "THICKOUTLINE") end end)
    pcall(fs.SetTextColor, fs, 1, 1, 1, 1)
    pcall(fs.SetShadowOffset, fs, 0, 0)
    fs:SetPoint("CENTER", b.icon, "CENTER", 0, 0)
    fs:Hide()
    b.cn = fs
    return fs
end
function NB.cdnShow(b, v)
    b.cnV = v
    if v == 0 then if b.cn then b.cn:Hide() end return end
    local fs = b.cn or NB.cdnMake(b)
    fs:SetText(NB.cdnText(v))
    fs:Show()
end
-- the guess while the times are secret: the length tcd1 learned, counted from the moment the cooling was first seen (once a cooldown)
function NB.cdnGuess(b, e, lk, now)
    if b.cnLk == lk and b.cnSeen then return end
    b.cnLk, b.cnSeen, b.cnEnd = lk, now, nil
    local tc = rawget(WC, "trigCd")
    if type(tc) ~= "table" or type(tc.thing) ~= "function" or type(tc.length) ~= "function" then return end
    local t = tc.thing(e)
    local d = t and tc.length(t) or nil
    if type(d) == "number" and d > NB.CDN_GCD then b.cnEnd = now + d end
end
function NB.cdnClear(b) b.cnEnd, b.cnLk, b.cnSeen = nil, nil, nil end
-- a spell's cooldown flags and plain times onto its button (b.cnA active, b.cnG on the GCD, b.cnS / b.cnD start / length when plain)
function NB.cdnSpell(b, id, trusted)
    b.cnSid = id
    local ok, t = CALL(api("C_Spell", "GetSpellCooldown"), id)
    if not ok or type(t) ~= "table" then b.cnA, b.cnG, b.cnS, b.cnD = nil, nil, nil, nil; return end
    local a, g = tfield(t, "isActive"), tfield(t, "isOnGCD")
    b.cnA = (a == true or a == false) and a or nil
    b.cnG = trusted and (g == true or g == false) and g or nil
    b.cnS, b.cnD = num(tfield(t, "startTime")), num(tfield(t, "duration"))
end
-- one button at the redraw (NB.refresh, while on): what its number counts to. [st] the button's state (nil under a takeover), [tk]
-- tcd1's place
function NB.cdnRead(b, e, st, tk)
    local now = SN(GetTime) or 0
    if type(e) ~= "table" or e.kind == "empty" then NB.cdnClear(b); b.cnSid = nil; return end      -- nbar58: not usable or not
    local tc = rawget(WC, "trigCd")
    local est = tk and type(tc) == "table" and type(tc.cur) == "table" and tc.cur[tk] or nil
    if est and not est.g and type(est.t0) == "number" and type(est.d) == "number" and est.d > NB.CDN_GCD and now < est.t0 + est.d then
        b.cnLk, b.cnSeen, b.cnEnd = tk, est.t0, est.t0 + est.d                    -- tcd1's estimate: our own plain numbers
        return
    end
    if e.kind == "slot" and e.d then
        b.cnSid = nil                                                          -- (no spell read at the events for it)
        if not (st and st.cd == 1) then NB.cdnClear(b); return end              -- the bars' own flag: cooling, the GCD left out
        local lk = -(e.d.s or 0)
        if type(st.st) == "number" and type(st.du) == "number" then           -- plain (out of a fight): exact
            if st.du > NB.CDN_GCD then b.cnLk, b.cnSeen, b.cnEnd = lk, st.st, st.st + st.du else NB.cdnClear(b) end
            return
        end
        NB.cdnGuess(b, e, lk, now)
        return
    end
    if e.kind == "spell" and type(e.id) == "number" then
        if b.cnSid ~= e.id then NB.cdnSpell(b, e.id, false) end
        if b.cnA ~= true then NB.cdnClear(b); return end
        if b.cnD and b.cnD > 0 and b.cnS then                                  -- plain: exact
            if b.cnD > NB.CDN_GCD then b.cnLk, b.cnSeen, b.cnEnd = e.id, b.cnS, b.cnS + b.cnD else NB.cdnClear(b) end
            return
        end
        if b.cnG == false then NB.cdnGuess(b, e, e.id, now) else NB.cdnClear(b) end
        return
    end
    NB.cdnClear(b)
end
-- the bar's tick (every NB.POLL_S, while on): each number's text only when the shown value changes
function NB.cdnTick()
    local f = NB.f
    if not (f and f.btn) then return end
    local now = SN(GetTime) or 0
    for p = 1, 8 do
        local b = f.btn[p]
        if b then
            local v = b.cnEnd and NB.cdnValue(b.cnEnd - now) or 0
            if v ~= (b.cnV or 0) then NB.cdnShow(b, v) end
        end
    end
end
-- SPELL_UPDATE_COOLDOWN while on: the spell buttons' flags read now (isOnGCD is trusted only here)
function NB.cdnEvent()
    NB.cdnEp = NB.cdnEp + 1
    local f = NB.f
    if not (f and f.btn) then return end
    for p = 1, 8 do
        local b = f.btn[p]
        if b and b.cnSid then NB.cdnSpell(b, b.cnSid, true) end
    end
end
-- the switch (PadMap m221's codes): on = our event frame registered, the bar redrawn; off = every number hidden, the frame unregistered
function WC.cdnSet(on)
    on = on == true
    if (NB.cdnOn == true) == on then return end
    NB.cdnOn = on
    if on and not NB.cdnF then
        NB.cdnF = CreateFrame("Frame")
        -- rel/1575-plus: a plain handler (the every-frame account, Quiet.lua's WC.everyFrame / EF, is not in this build)
        NB.cdnF:SetScript("OnEvent", function()
            local ok, err = pcall(NB.cdnEvent)
            if not ok then noteError(err) end
        end)
    end
    if NB.cdnF then
        if on then pcall(NB.cdnF.RegisterEvent, NB.cdnF, "SPELL_UPDATE_COOLDOWN")
        else pcall(NB.cdnF.UnregisterEvent, NB.cdnF, "SPELL_UPDATE_COOLDOWN") end
    end
    local f = NB.f
    if f and f.btn then
        for p = 1, 8 do
            local b = f.btn[p]
            if b then
                NB.cdnClear(b); b.cnSid, b.cnA, b.cnG, b.cnS, b.cnD = nil, nil, nil, nil, nil
                if (b.cnV or 0) ~= 0 then NB.cdnShow(b, 0) end
            end
        end
    end
    if on and NB.refreshSoon then NB.refreshSoon() end
    -- rel/1575-plus: no refreshSoon in this build (it came with the frame budget): the bar is redrawn once now, so its numbers show
    if on and not NB.refreshSoon then pcall(NB.refresh) end
end

-- the tints: unusable grey, not enough mana blue (never red); out of range = the glyph red (range only, the user's ruling)
-- nbar25 THE FACE SAYS THE SPELL IT SHOWS (the user on test 1532, 2026-11-25: "When using hold to cast it will show the button glyph as
-- red if the original spell was not usable, I want that to also shift with the ability that its showing casting so its not confusing"):
-- the icon's shade (NB.shade) and the glyph's red (NB.glyphTint) apart - while a hold's takeover has the face, the glyph / word red,
-- b.range, the face's own picture (b.hflash) and the count are the HOLD spell's (NB.faceLook); the takeover over, the tap's again
function NB.shade(tx, st)
    local u, m = st and st.u, st and st.m
    if m == 1 then
        pcall(tx.SetDesaturated, tx, false); tx:SetVertexColor(0.45, 0.55, 1)
        return "mana"
    elseif u == 0 then
        pcall(tx.SetDesaturated, tx, true); tx:SetVertexColor(0.5, 0.5, 0.5)      -- nbar58: no colour, half bright (the app's grey)
        return "unusable"
    end
    pcall(tx.SetDesaturated, tx, false); tx:SetVertexColor(1, 1, 1)
    return "ok"
end
-- fe6 (fix/frame-trim, stutter batch B): the glyph's and the word's colour set only when the red changes (b.tintRed: the last one set; this is
-- their only writer), the count's text only when it changes (b.countText) - the redraw ran them for every button five times a second
function NB.glyphTint(b, st)
    local red = (st and st.r == 0) and true or false
    b.range = not red
    if b.tintRed == red then return end
    b.tintRed = red
    if red then b.glyph:SetVertexColor(1, 0.2, 0.2); b.word:SetTextColor(1, 0.2, 0.2)
    else b.glyph:SetVertexColor(1, 1, 1); b.word:SetTextColor(1, 1, 1) end
end
function NB.tint(b, st)
    b.look = NB.shade(b.icon, st)
    NB.glyphTint(b, st)
end
-- nbar25: the state the button's face shows now - its hold spell's while the takeover has the face on this layer (spellState, the big
-- buttons' own reads; none for a hold that is no spell: neutral), else the tap's (NB.refresh's read, b.tapSt); [true] = the hold's
function NB.faceState(b)
    local o = b.hto
    if o and o.pic and NB.holdHere(b) then
        local e = o.e
        local st = (type(e) == "table" and e.t == nil and type(e.id) == "number") and spellState(e.id, S(UnitExists, "target") == true) or nil
        return st, true
    end
    return b.tapSt, false
end
-- nbar25: the glyph / word red, b.range and the count as the spell the face shows; the takeover's face (b.hflash) in its hold spell's
-- shade (grey not usable, blue not enough mana: NB.tint's own) - plain textures of our own, legal in fights
function NB.faceLook(b)
    local st, hold = NB.faceState(b)
    if hold and b.hflash then b.hlookFace = NB.shade(b.hflash, st) end
    NB.glyphTint(b, st)
    local cnt = st and (num(st.cnt) or num(st.ch)) or nil
    local txt = cnt and tostring(cnt) or ""
    if b.countText ~= txt then b.countText = txt; b.count:SetText(txt) end      -- fe6
end

function NB.glyph(b)
    local key = NB.KEY_OF[b.p]
    local lay = NB.layout()
    if b.alay ~= lay then NB.anchor(b, lay) end          -- nbar2: the faces follow the ABXY location
    if b.noBadge then                                    -- nbar12: Party mode's pick arrows wear no badge (the band's noBadge)
        if b.gkey ~= false then b.gkey = false; b.glyph:Hide(); b.word:SetText(""); if b.gdisc then b.gdisc:Hide() end end
        return
    end
    local down = b.down == true
    local gs = WC.padGlyphSet()                          -- nbar59: another set chosen: drawn again at once
    if b.gkey == key and b.glay == lay and b.gdown == down and b.gset == gs then return end
    b.gkey, b.glay, b.gdown, b.gset = key, lay, down, gs
    for _, a in ipairs(NB.glyphAtlas(key, down)) do
        -- nbar2: only an atlas the client really has (a refused one falls to the next, then the letter)
        if NB.atlasOn(b.glyph, a) then b.glyph:Show(); b.word:SetText(""); b.atlas = a; if b.gdisc then b.gdisc:Hide() end; return end
    end
    b.glyph:Hide(); b.atlas = nil
    b.word:SetText(NB.GLYPH_WORD[key] or "")
    if b.gdisc then b.gdisc:Show() end                      -- nbar11: the letter on a dark disc
end

-- one full redraw of the live layer
function NB.refresh()
    local f = NB.f
    if not f or not (NB.on or NB.top.shown or NB.top.edit) then return end
    local combat = S(InCombatLockdown) == true
    local fight = combat or S(UnitAffectingCombat, "player") == true
    local hasTarget = S(UnitExists, "target") == true
    -- nbar2: hidden with the stock bar (a pet battle, a cinematic, out of gamepad mode: the game's own IsVisible, a plain read);
    -- our own frame's alpha, so the tick keeps watching
    local mf = mainFrame()
    local vis = mf ~= nil and MS(mf, "IsVisible") ~= false
    pcall(f.SetAlpha, f, (vis and 1 or 0) * ((NB.top.shown and NB.top.alpha) or 1))     -- nbar7: the Wings' fade / dip
    NB.vis = vis
    local fightSw, form = NB.fightCtx(fight)
    local bu = barsUsable()
    local set = (bu == false) and 1 or NB.heldSet()
    NB.set = set
    local pu = pageUnit()
    local layers = resolveAll(pu)
    local lay = layers[NB.LAYER_OF[set]]
    local page = currentPage(pu) or 1
    NB.page = page                                                      -- nbar22: a fired hold's own layer is read on it
    local dpadOn = false
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.dpadState) == "function" then
        local ok, ds = pcall(pm.dpadState)
        dpadOn = ok and type(ds) == "table" and ds.on == true
        -- nbar46 (fix/loot-dpad-bar): the toolbar wanted and a window owning the pad (a loot window: the router aside for it) or a room
        -- holding - the game's D-pad fires no slot then, so the toolbar's pictures, never the slots under it
        if not dpadOn and ok and type(ds) == "table" and ds.want == true and (ds.aside == "room" or bu == false) then dpadOn = true end
        NB.dirs = ok and type(ds) == "table" and type(ds.d) == "table" and ds.d or nil   -- nbar6: the words of the bare D-pad
    end
    f.layer:SetText((NB.top.shown or NB.top.edit) and "" or (NB.LAYER_WORD[set] or ""))  -- nbar7: the chips say it in the Wings
    if NB.top.shown or NB.top.edit then NB.topChips(set) end
    NB.swapT = readCV("GamepadSwapTargetModifiers")                                    -- nbar12: the plates' pair (a read only)
    -- nbar12 THE PARTY LAYER (ruling C): the Wings shown with Party mode on carry what the band would show in Party mode
    local party = (NB.top.shown and NB.partyOn()) and NB.partyCtx() or nil
    NB.party = party
    NB.topChords(party)
    if NB.setWas ~= nil and NB.setWas ~= set then NB.focusAt = SN(GetTime) end   -- nbar11: the layer changed: the focus glow flashes
    NB.setWas = set
    NB.stats = { ok = 0, fail = 0, ch = 0, dim = 0, n = 0, est = 0 }
    NB.shown = {}
    for p = 1, 8 do
        local b = f.btn[p]
        local pic = party and NB.partyPic(p, set, party) or nil
        local e
        if pic and pic.kind == "fixed" then
            -- the game's own button there on EVERY layer (B's Back; Y's Inspect before a cfg), as the router's party pad keeps it whatever
            -- trigger is held: the plain TOP bar's own fixed button (the review, 11-22: never the base layer's slot - a form's stance bar
            -- or a vehicle's possess bar over it puts an action there, while the pad's B still turns Party mode off)
            e = slotEntry(topFixed(pu, p), hasTarget)
        elseif pic then e = pic
        else e = NB.resolve(set, p, lay, page, fightSw, dpadOn, hasTarget, form) end
        b.noBadge = pic ~= nil and pic.noBadge == true
        NB.glyph(b)
        local st = nil
        if pic and pic.kind == "spell" and e.id then
            -- the party spell on the PICKED member: its own usable / mana; dim by PartyStrip.lit (grey, the ring disabled); range = the
            -- picked member's (PadMap's rng), never the target's
            local o = spellState(e.id, false) or {}
            st = { u = pic.dim and 0 or o.u, m = (not pic.dim) and o.m or nil, r = (party.rng == false) and 0 or nil, ch = o.ch, cnt = o.cnt }
        elseif e.kind == "slot" then st = buttonState(e.d, combat, hasTarget)
        elseif e.kind == "spell" and e.id then st = spellState(e.id, hasTarget) end
        if e.kind == "empty" or not NB.paint(b.icon, e.icon) then
            b.icon:Hide()
        else
            b.icon:Show()
        end
        b.tapIcon = (e.kind ~= "empty") and e.icon or nil                      -- nbar21: the badge's picture during a takeover
        -- nbar12: an arrow's turn (up / down from the forward arrow) and the dimmed moves; set only on a change
        local rot, ia = (pic and pic.rot) or 0, (pic and pic.alpha) or 1
        if b.rot ~= rot then b.rot = rot; pcall(b.icon.SetRotation, b.icon, rot) end
        if b.ia ~= ia then b.ia = ia; pcall(b.icon.SetAlpha, b.icon, NB.iconAlpha(b)) end      -- nbar31: x the morph's
        b.tapSt = st                                                                 -- nbar25: the tap's own (the face's after a takeover)
        NB.tint(b, st)
        -- nbar21: while the hold spell has the face, its own cooldown / GCD sweep is the face's
        local he = NB.holdHere(b) and b.hto.e or nil                                 -- nbar22: the fired layer's hold
        local ho = he and he.t == nil and type(he.id) == "number" and { kind = "spell", id = he.id } or nil
        local tk = (not ho and set >= 2 and not pic) and (NB.LAYER_OF[set] .. p) or nil
        local route = NB.cool(b, ho or e, st, tk)                                    -- nbar34: tcd1's place
        if NB.cdnOn then pcall(NB.cdnRead, b, ho or e, (not ho) and st or nil, tk) end   -- nbar42: the cooldown's number (setting on only)
        if route then NB.stats.n = NB.stats.n + 1 end
        if route == "dim" then NB.stats.dim = NB.stats.dim + 1 end
        -- an item's count (consumables), else a multi-charge spell's charges (both plain or absent: buttonState's own reads); nbar25: the
        -- glyph's red, b.range and the count as the spell the face shows (a takeover's: its hold spell's; NB.faceLook)
        pcall(NB.faceLook, b)
        b.kind = e.kind
        -- nbar37: the spell the button casts now (its own, or a slot's) and its picture, for the casting outline
        b.csid = (e.kind == "spell" and type(e.id) == "number" and e.id) or (e.kind == "slot" and e.d and (spellIdOf(e.d)
            or NB.macroSpell(e.d))) or nil                                     -- nbar39: a macro slot's spell now
        b.cicon = (e.kind ~= "empty" and type(e.icon) == "number") and e.icon or nil
        pcall(NB.greyEdge, b, e, st, tk, (not ho) and route or nil)     -- nbar58 (issue 720): the light edge of a grey button's own cooldown
        pcall(NB.castMark, b)
        NB.well(b, e.kind == "empty")                     -- nbar11: an empty slot wears its own art, its ring disabled
        NB.ring(b)
        if pic then if b.hb then b.hb:Hide() end b.hold = nil else pcall(NB.holdShow, b, set, page) end     -- nbar18: its hold spell
        -- nbar50 B BOUND (PadMap m232): B's hold badge is the red Home swirl while its binding shows (the fight layer live, or Party
        -- mode's B); after holdShow, which hides a badge with no hold spell
        if p == 7 then pcall(NB.bBack, b, set == 1 and ((pic ~= nil and pic.kind == "spell") or (pic == nil and fightSw and e.kind ~= "slot" and e.kind ~= "empty"))) end
        NB.shown[p] = { kind = e.kind, icon = e.icon, id = e.id, s = e.d and e.d.s or nil, route = route }
    end
    NB.probe(fight)
end

-- probe "nbarcd": which cooldown route is live, once out of a fight and once in one per login (plain values only)
function NB.probe(fight)
    local key = fight and "fight" or "calm"
    local s = NB.stats
    if NB.probed[key] or not s or s.n == 0 then return end
    NB.probed[key] = true
    local cdf = NB.f and NB.f.btn[1] and NB.f.btn[1].cd
    local have = { acd = api("C_ActionBar", "GetActionCooldownDuration") ~= nil, ach = api("C_ActionBar", "GetActionChargeDuration") ~= nil,
                   scd = api("C_Spell", "GetSpellCooldownDuration") ~= nil, sch = api("C_Spell", "GetSpellChargeDuration") ~= nil,
                   set = type(field(cdf, "SetCooldownFromDurationObject")) == "function" }
    local route = (s.ok > 0 and s.fail == 0 and "dur") or (s.ok > 0 and "mixed") or "dim"
    NB.route = route
    pcall(function() WC.emit({ type = "cap", probe = "nbarcd", v = NB.V, fight = fight, route = route, n = s.n, ok = s.ok, fail = s.fail,
                               dim = s.dim, ch = s.ch, est = s.est, have = have, at = NB.at }) end)
end

function NB.tick(el)
    if not (NB.on or NB.top.shown or NB.top.edit) then return end
    NB.acc, NB.accS = NB.acc + (el or 0), NB.accS + (el or 0)
    if NB.morphs then pcall(NB.morphFrame) end                          -- nbar31: the hold morph, every frame
    if castMk.flash then                                                -- nbar39: an instant's outline, off on its own frame
        if (SN(GetTime) or 0) - castMk.flash.t >= NB.CAST_FLASH_S then castMk.flash = nil end
        pcall(NB.castMarks)
    end
    if NB.acc < NB.POLL_S then return end
    NB.acc = 0
    pcall(NB.alertTick, S(UnitAffectingCombat, "player") == true or S(InCombatLockdown) == true)   -- nbar48
    if NB.cdnOn then pcall(NB.cdnTick) end                              -- nbar42: the cooldown numbers (setting on only)
    local bu = barsUsable()
    if bu ~= NB.bu then                                 -- nbar2: a window taking / giving back the pad collapses the stock bar
        NB.bu = bu
        pcall(NB.place)
    end
    local set = (bu == false) and 1 or NB.heldSet()
    local held = (bu == false) and 0 or (NB.held or 0)
    if held ~= (NB.heldWas or 0) then NB.heldWas = held; pcall(NB.pressLook, held) end     -- nbar11: the pressed rings at once
    if NB.top.shown or NB.top.edit then pcall(NB.topPlates, (bu ~= false) and NB.sh or nil, set ~= 1) end  -- nbar12: the L / R plates
    if NB.focusAt then pcall(NB.focusTick) end
    pcall(NB.holdTick, held)                             -- nbar21: the charge rings, the takeovers (start / ease back)
    if set ~= NB.set or NB.accS >= NB.STATE_S then
        NB.accS = 0
        local ok, err = pcall(NB.refresh)
        if not ok then noteError(err) end
    end
end

-- Hub.lua's switch (the app's "Nintendo" choice): our bar shown and the stock bar at alpha 0, or the stock bar back (unless the
-- controller bars are hidden by their own element)
function WC.nbarSet(on)
    on = on == true
    NB.on, WC.nbarOn = on, on
    if on then
        setAlpha(mainFrame(), 0)
        WC.legend.apply()
        NB.build()
        NB.place()
        NB.f:Show()
        NB.set = 0                                -- the first tick redraws
        local ok, err = pcall(NB.refresh)
        if not ok then noteError(err) end
    else
        if not WC.hudHidden then
            setAlpha(mainFrame(), 1)
        end
        WC.legend.apply()
        if NB.f and not NB.top.shown then NB.f:Hide() end       -- nbar7: the Wings keep it to their own end (then gone)
        NB.top.form = "fade"
    end
    return true
end

---------------------------------------------------------------------------------------------------
-- tcd1 THE TRIGGER LAYERS' COOLDOWNS (GitHub issues 602 "Please make the ZL/ZR actions show cooldowns" and 630 "Please add the cooldown
-- timers on L2/R2 bars and tactile bar!"; the user: build it). The bare layer's fight spells had their sweeps from PadMap's `facecd`
-- (m12 / m75: base positions only) and its bar slots the plain times out of a fight; the ZL / ZR / ZL+ZR layers had no source in a
-- fight at all - their In-combat spells (the router's trigger-set fight things) carried no cooldown or GCD word (hudS.fs has none),
-- the bottom band skipped them on purpose (CastView isTrigFight), their bar slots were the 50 % dim (the times are secret), a pet
-- action nothing. NOW ONE MORE DOCUMENT, facecd's way and shape, for the 24 trigger places: `trigcd`, k = { ["lt3"] = { d, l, g, e } }
-- (layer lt / rt / lr + the position 1-8; d = its length, l = left at send, g = the GCD, e = estimated); a place not in it has none.
-- WHAT EACH PLACE IS: the thing a press fires there now, as the top bar resolves it (NB.resolve: a form's own In-combat entry, the fight
-- layer's In-combat spell, else the game's own slot) - a spell, an action slot (its spell / item / macro) or a pet action; read again
-- at most every TCD.LIST_S (and at each fight edge), never per event. THE READS, READ ONLY: an action slot's C_ActionBar.GetActionCooldown
-- (else its spell's C_Spell.GetSpellCooldown), a spell's GetSpellCooldown - their NeverSecret isActive / isOnGCD, inside
-- SPELL_UPDATE_COOLDOWN (the one time isOnGCD is trusted); the length only when it reads plainly (out of a fight; then LEARNED per
-- spell / item), else the learned one, else PadMap's learned table (WowCompanionSpellsDB.faceCd, read only), else the spell tooltip's
-- own "N sec cooldown" (out of a fight, once per spell), else 1.5 s for the GCD; a pet action's GetPetActionCooldown only while plain;
-- a cast that lands (the player's or the pet's UNIT_SPELLCAST_SUCCEEDED) starts its learned length (over 1.5 s only). A secret value is
-- never compared, indexed or kept (S / SN answer a sentinel / nil); nothing is written to the game - no attribute, binding, macro or
-- CVar, and the document is no secure row's key (the 1.0.18-1.0.19 lesson: no cooldown seconds where a secure rebuild keys off).
-- THE TOP SCREEN (NB.cool, nbar34): a trigger layer's button whose duration object is missing or refused takes this estimate on its own
-- swipe (our plain numbers: SetCooldown with the learned start / length, as the hold ring's), the dim only when none is known.
-- tcd2 THE BARE LAYER'S OWN SLOTS (issue 720, 2026-12-21): the bare D-pad with the DS toolbar off draws the game's own slots, and in a fight
-- Home had nothing for them but the state's "cooling" (hudS.L cd, its times secret): the 50 % dim, no sweep. Now they are places here too
-- ("n1".."n8": a form / vehicle bar lying over that layer has its faces as well), read the same way - only where the game's own slot
-- shows: a fight spell there is `facecd`'s, the toolbar's pictures and the game's fixed faces have none. Home takes them for that hidden
-- time alone (CastView.timeHidden): out of a fight the state's own times are exact.
-- tcd2 A SPELL ONLY EVER CAST IN A FIGHT (Revenge, Overpower: issue 720's own spells) had no length on any place: never seen running out of
-- one, and its tooltip was first asked for in the fight, when it is not read - so no sweep at all (cb18 found the same on the tap-to-cast
-- bar). TCD.prefetch reads every place's tooltip while it still can, and every In combat spell's (PadMap's list: those of the other stances and
-- forms too, and before the router's fight switch is on): PRE_N of them a look, the next look half a second later (TCD.soon) until none is left.
-- Never all at once in a fight's first frame (issue 657: that frame builds nothing).
-- THE LENGTH IS OUR OWN COUNT, THE GAME'S WORD ENDS IT (the 1690 review, 2026-12-22): a landed cast's entry stands against "not active" / "the
-- global cooldown" for HOLD_S (the server's own a moment later) - after that they are the truth: it was reset, or a charge is left. "The global
-- cooldown" in its last 1.5 s stays the longer one's: the game names only one. And a spell that left its place for another stance's bar is
-- remembered by its key (TCD.was, from its cast wherever it was cast): back again it goes on from there, not from its full length.
do
local TCD = { V = "tcd2", cur = {}, was = {}, list = nil, at = -1e9, learned = {}, tips = {}, tipAt = {}, tipReads = 0, LIST_S = 0.5, PRE_N = 4, HOLD_S = 2,
              KEY = { [1] = "n", [2] = "lt", [3] = "rt", [4] = "lr" } }
WC.trigCd = TCD
-- the thing a top-bar entry fires -> { k = "spell" / "slot" / "pet", s = the slot, id = its spell, lk = the learned key }; nil = none
function TCD.thing(e)
    if type(e) ~= "table" then return nil end
    if e.kind == "spell" and type(e.id) == "number" then return { k = "spell", id = e.id, lk = e.id } end
    local d = e.d
    if e.kind ~= "slot" or type(d) ~= "table" or not ((d.s or 0) > 0) then return nil end
    if d.k == "pet" then
        local r = PCALL(_G.GetPetActionInfo, d.s)
        local id = r[1] and num(SV(r[8])) or nil                       -- name, texture, token, active, autocast x2, spellID
        return { k = "pet", s = d.s, id = id, lk = id or ("pet" .. d.s) }
    end
    if d.k == "" or d.k == "fixed" then return nil end
    local id = spellIdOf(d)
    return { k = "slot", s = d.s, id = id, lk = id or ((d.k == "item" and d.id) and ("i" .. d.id)) or ("s" .. d.s) }
end
-- the 24 trigger places and the bare layer's own slots now (cached TCD.LIST_S): key -> thing
function TCD.places(fresh)
    local now = SN(GetTime) or 0
    if TCD.list and not fresh and now - TCD.at < TCD.LIST_S then return TCD.list end
    local fight = S(InCombatLockdown) == true or S(UnitAffectingCombat, "player") == true
    local hasTarget = S(UnitExists, "target") == true
    local fightSw, form = NB.fightCtx(fight)
    local pu = pageUnit()
    local layers = resolveAll(pu)
    local page = currentPage(pu) or 1
    -- tcd2: the DS toolbar holds the bare D-pad (as NB.refresh asks): its slots are neither drawn nor fired
    local toolbar = false
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.dpadState) == "function" then
        local okd, ds = pcall(pm.dpadState)
        toolbar = okd and type(ds) == "table" and ds.on == true
    end
    local list = {}
    for set = 1, 4 do
        local lay = layers[NB.LAYER_OF[set]]
        for p = 1, 8 do
            local d = set == 1 and lay.d[p] or nil                      -- (tcd2: an empty, a fixed or a toolbar place is not looked at)
            if set > 1 or (d.k ~= "" and d.k ~= "fixed" and not (toolbar and p <= 4)) then
                local ok, e = pcall(NB.resolve, set, p, lay, page, fightSw, false, hasTarget, form)
                local t = ok and (set > 1 or e.kind == "slot") and TCD.thing(e) or nil
                if t then list[TCD.KEY[set] .. p] = t end
            end
        end
    end
    TCD.list, TCD.at = list, now
    return list
end
-- one place's flags now -> active, gcd (both plain booleans), the length and start when plain; nil = no answer (keep what runs)
function TCD.read(t)
    if t.k == "pet" then
        local c = PCALL(_G.GetPetActionCooldown, t.s)
        local a, b = num(SV(c[2])), num(SV(c[3]))
        if not (c[1] and b) then return nil end
        return b > 0, b > 0 and b <= 1.5, b > 0 and b or nil, a, true
    end
    local cd = (t.k == "slot") and cooldownOf(t.s) or nil
    if not cd and t.id then
        local ok, x = CALL(api("C_Spell", "GetSpellCooldown"), t.id)
        if ok and type(x) == "table" then cd = x end
    end
    if not cd then return nil end
    local act, g = tfield(cd, "isActive"), tfield(cd, "isOnGCD")
    if act ~= true and act ~= false then return nil end
    return act, g == true, num(tfield(cd, "duration")), num(tfield(cd, "startTime")), (g == true or g == false), tfield(cd, "isEnabled") == false
end
-- "%.3g sec cooldown" -> a pattern catching the number (the game's own words, split at the number and each side matched literally)
function TCD.pat(g)
    local f = rawget(_G, g)
    if type(f) ~= "string" or f == "" or not WC.isPlain(f) then return nil end
    local a, b = f:find("%%[%-%d%.]*[gfds]")
    if not a then return nil end
    local function esc(x) return (x:gsub("([%%%^%$%(%)%.%[%]%*%+%-%?])", "%%%1")) end
    return "^" .. esc(f:sub(1, a - 1)) .. "([%d%.]+)" .. esc(f:sub(b + 1)) .. "$"
end
-- the spell tooltip's own cooldown (seconds) or nil: read out of a fight, once per spell (a failed read tried again after 30 s; tcd2: read
-- with no cooldown line = 0, it has none - not asked again until SPELLS_CHANGED, as cb18's; a name alone is not loaded yet, a secret line
-- not readable now: both failed reads)
function TCD.tip(id)
    if type(id) ~= "number" then return nil end
    local v, now, at = TCD.tips[id], SN(GetTime) or 0, TCD.tipAt[id]
    if at and (v ~= false or now - at < 30) then return (v and v > 0) and v or nil end
    if S(InCombatLockdown) ~= false then return (v and v > 0) and v or nil end
    TCD.tips[id], TCD.tipAt[id] = v or false, now
    local tt = rawget(_G, "C_TooltipInfo")
    if type(tt) ~= "table" or type(tt.GetSpellByID) ~= "function" then return nil end
    TCD.tipReads = TCD.tipReads + 1
    local ok, data = pcall(tt.GetSpellByID, id)
    local lines = ok and type(data) == "table" and field(data, "lines") or nil
    if type(lines) ~= "table" then return nil end
    if type(field(lines, 2)) == "table" then TCD.tips[id] = 0 end
    local ps, pm = TCD.pat("SPELL_RECAST_TIME_SEC"), TCD.pat("SPELL_RECAST_TIME_MIN")
    for n = 1, 12 do
        local line = field(lines, n)
        if type(line) ~= "table" then break end
        for _, side in ipairs({ "rightText", "leftText" }) do
            local s = S(function() return line[side] end)
            if s == WC.SECRET then TCD.tips[id] = false
            elseif type(s) == "string" and s ~= WC.ABSENT and s ~= WC.THREW then
                s = s:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
                local x = ps and tonumber(s:match(ps) or "") or nil
                if not x and pm then x = tonumber(s:match(pm) or ""); x = x and x * 60 or nil end
                if x and x > 0 then TCD.tips[id] = x; return x end
            end
        end
    end
    return nil
end
-- a place's length: learned here, PadMap's learned table (by the spell's name), the tooltip's
function TCD.length(t)
    local v = TCD.learned[t.lk]
    if v then return v end
    if t.id then
        local n = S(function() return C_Spell.GetSpellName(t.id) end)
        local db = rawget(_G, "WowCompanionSpellsDB")
        local fc = type(n) == "string" and type(db) == "table" and type(db.faceCd) == "table" and rawget(db.faceCd, n) or nil
        if type(fc) == "number" and fc > 0 then return fc end
        return TCD.tip(t.id)
    end
    return nil
end
-- tcd2: every place's and every In combat spell's tooltip length while it can still be read (see the note above)
function TCD.prefetch()
    if S(InCombatLockdown) ~= false then return end
    local from = TCD.tipReads
    for _, t in pairs(TCD.places()) do
        if t.id and not TCD.learned[t.lk] then TCD.tip(t.id) end
        if TCD.tipReads - from >= TCD.PRE_N then return TCD.soon() end
    end
    local ok, ids = pcall(function() return WC.padMapFightSpells() end)
    for _, id in ipairs(ok and type(ids) == "table" and ids or {}) do
        if not TCD.learned[id] then TCD.tip(id) end
        if TCD.tipReads - from >= TCD.PRE_N then return TCD.soon() end
    end
end
-- the next look in half a second (one waiting at a time)
function TCD.soon()
    if TCD.due or type(C_Timer) ~= "table" or type(C_Timer.After) ~= "function" then return end
    TCD.due = true
    C_Timer.After(0.5, function() TCD.due = nil; local ok, err = pcall(TCD.prefetch); if not ok then noteError(err) end end)
end
function TCD.send()
    if type(WC.encode) ~= "function" or type(WC.send) ~= "function" then return end
    local k, now = {}, SN(GetTime) or 0
    for key, c in pairs(TCD.cur) do
        local left = c.d - (now - c.t0)
        if left > 0 then k[key] = { d = c.d, l = math.floor(left * 1000 + 0.5) / 1000, g = c.g, e = c.e } end
    end
    WC.send(WC.encode({ type = "trigcd", v = TCD.V, k = next(k) and k or nil }))
    if type(WC.push) == "function" then WC.push() end
end
-- [trusted] = inside SPELL_UPDATE_COOLDOWN / PET_BAR_UPDATE_COOLDOWN (isOnGCD is trusted only there): a new running cooldown is taken
-- only then (or from a plain length); elsewhere only what ran out or changed place is dropped
function TCD.update(trusted, fresh)
    local now, changed = SN(GetTime) or 0, false
    local list = TCD.places(fresh)
    for key, c in pairs(TCD.cur) do
        local t = list[key]
        if now >= c.t0 + c.d or not t then
            if not c.g then TCD.was[c.lk] = c end
            TCD.cur[key] = nil; changed = true
        elseif t.lk ~= c.lk then                                       -- another stance's or form's spell on the place
            if c.g then c.lk = t.lk                                    -- (the global cooldown is its too)
            else TCD.was[c.lk] = c; TCD.cur[key] = nil; changed = true end      -- (it goes on when it is back)
        end
    end
    for key, t in pairs(list) do
        local cur = TCD.cur[key]
        local active, gcd, dur, st, gcdKnown, hold = TCD.read(t)
        local plain = dur ~= nil and dur > 0
        -- "only the global cooldown" while our count has more than that to go: it is over (a reset), also for the memory
        local m = trusted and gcd and TCD.was[t.lk] or nil
        if m and now - m.t0 >= TCD.HOLD_S and m.t0 + m.d - now > 1.5 then TCD.was[t.lk] = nil end
        if active == nil then
            -- no answer (a pet's secret read): what runs stands until it runs out
        elseif hold and cur and cur.cast then                          -- on hold until its buff is used up: it can't be cast; its real count starts then
            cur.wait = true; TCD.was[t.lk] = nil
        elseif cur and cur.cast and now < cur.t0 + cur.d - 0.2 and (not active or gcd)
            and (now - cur.t0 < TCD.HOLD_S or (gcd and cur.t0 + cur.d - now <= 1.5)) then
            -- a cooldown started by its cast landing stands (the server's "not active" / "the GCD" a moment before its own)
        elseif not active then
            TCD.was[t.lk] = nil
            if cur then TCD.cur[key] = nil; changed = true end
        elseif not trusted and not plain and (not cur or cur.g) and TCD.was[t.lk] and now < TCD.was[t.lk].t0 + TCD.was[t.lk].d then
            local w = TCD.was[t.lk]                                    -- back on its place, by our own count (no word of the global flag needed)
            TCD.cur[key] = { lk = t.lk, d = w.d, t0 = w.t0, e = true }; changed = true
        elseif gcdKnown and (plain or trusted) then                   -- (an unknown GCD flag never claims or teaches a length)
            if plain then if gcd then TCD.learned["@gcd"] = dur else TCD.learned[t.lk] = dur end end
            if not cur or cur.wait or (cur.g or false) ~= gcd or (plain and math.abs((cur.t0 + cur.d) - ((st or now) + dur)) > 0.05) then
                local d = plain and dur or (gcd and (TCD.learned["@gcd"] or WC.gcdLearn or 1.5) or TCD.length(t))
                local t0 = (plain and st) or now
                if not plain and not gcd and cur and cur.g and now - cur.t0 < cur.d then t0 = cur.t0 end   -- its own counted from the GCD's start
                local w = not plain and not gcd and TCD.was[t.lk] or nil
                if w and now < w.t0 + w.d then d, t0 = w.d, w.t0 end                                          -- back on its place: from its own start
                if d and d > 0 then TCD.cur[key] = { lk = t.lk, d = d, t0 = t0, g = gcd or nil, e = (not plain) or nil }
                elseif cur then TCD.cur[key] = nil end                  -- running, no length known: nothing drawn rather than a guess
                changed = true
            end
        end
    end
    if changed then TCD.send() end
end
-- a cast that landed (the player's spell, or the pet's) starts its places' own learned length (over 1.5 s only)
function TCD.landed(spellID, unit)
    local id = SN(function() return spellID end)
    if not id then return end
    local now, hit = SN(GetTime) or 0, false
    if unit ~= "pet" then                                              -- cast from anywhere (a place that is away now has it when it is back)
        local d = TCD.learned[id] or TCD.tips[id]
        TCD.was[id] = (type(d) == "number" and d > 1.5) and { d = d, t0 = now } or nil
    end
    for key, t in pairs(TCD.places()) do
        if t.id == id and ((unit == "pet") == (t.k == "pet")) then
            local d = TCD.length(t)
            if d and d > 1.5 then TCD.cur[key] = { lk = t.lk, d = d, t0 = now, e = true, cast = true }; hit = true end
        end
    end
    if hit then TCD.send() end
end
TCD.f = CreateFrame("Frame")
for _, ev in ipairs({ "SPELL_UPDATE_COOLDOWN", "PET_BAR_UPDATE_COOLDOWN", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED",
                      "ACTIONBAR_SLOT_CHANGED", "UPDATE_BONUS_ACTIONBAR", "UPDATE_SHAPESHIFT_FORM", "PET_BAR_UPDATE", "PLAYER_ENTERING_WORLD",
                      "SPELLS_CHANGED" }) do
    pcall(TCD.f.RegisterEvent, TCD.f, ev)
end
pcall(function() TCD.f:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player", "pet") end)
TCD.f:SetScript("OnEvent", function(_, ev, a1, a2, a3)
    local ok, err = pcall(function()
        if ev == "SPELL_UPDATE_COOLDOWN" or ev == "PET_BAR_UPDATE_COOLDOWN" then TCD.update(true); TCD.prefetch()
        elseif ev == "UNIT_SPELLCAST_SUCCEEDED" then TCD.landed(a3, a1 == "pet" and "pet" or "player")
        elseif ev == "PLAYER_REGEN_ENABLED" or ev == "PLAYER_REGEN_DISABLED" or ev == "PLAYER_ENTERING_WORLD" then
            TCD.update(false, true)
            TCD.prefetch()
        elseif ev == "SPELLS_CHANGED" then                              -- tcd2: a talent or a new rank may change a length
            if S(InCombatLockdown) == false then TCD.tipAt = {}; TCD.soon() end      -- (the old lengths stand until they are read again)
        elseif ev == "UPDATE_SHAPESHIFT_FORM" or ev == "UPDATE_BONUS_ACTIONBAR" then
            -- another form's or stance's spells on the places: their counts change with them, not at the next cooldown event (the old form's stood
            -- there until then); once a moment later, when the game has named the form's bar
            TCD.list = nil
            if not TCD.formDue and type(C_Timer) == "table" then
                TCD.formDue = true
                C_Timer.After(0.1, function() TCD.formDue = nil; local okf, e = pcall(TCD.update, false, true); if not okf then noteError(e) end end)
            end
            TCD.soon()
        else TCD.list = nil; TCD.soon() end                            -- the bars changed: the places read again at the next look (a new spell's length too)
    end)
    if not ok then noteError(err) end
end)
end

---------------------------------------------------------------------------------------------------
-- nbar7 THE COMBAT BAR ON THE TOP SCREEN: "WINGS" (movable Home phase 3; SPEC.txt section 11, final_07 / final_07b; the user's rulings
-- 2026-11-20: D1 "In fights: Top screen" is OPT-IN - the bottom band's Grow stays the default; D7 Wings: the D-pad diamond left of our
-- HUD, the faces right of it, an auto spot unless the player placed the "Combat bar" piece in the top layout editor). While this
-- character's flag is on (PadMap m179: WowCompanionSpellsDB.ctop, the app's "In fights: Top screen"; NB.topFlag) the Nintendo bar shows in
-- a fight - on the router's own switch, WC.tgGrown, the signal the bottom band grows on - as two halves around our HUD, the ZL / ZR
-- chips at the outer ends (lit while held), the split swing lines under the faces. Each button is the same live picture as the bar's
-- (NB.refresh: the live layer, the fight layer, the faces' fight spells, the DS toolbar by word, duration-object sweeps, blue = mana,
-- the red glyph = range only). The bottom band keeps its rest size (the app's half).
-- THE SPOT (NB.fightSolve, pure: tools/test_combat_bar_spot.py, tools/test_wings_geometry.py): worked out OUT OF COMBAT against our own
-- pieces (nbar11: the HUD BLOCK from its geometry, Trail's P.lay.block - the bars, the combo pips, the aura rows under or above, the pet
-- strip under or beside, Party mode's rows, the lift - unioned with its live frames read at any alpha, so a HUD faded out of combat
-- still counts; the compass; the target bar with its cast strip, ToT, Y prompt and aura host; the left party column; Polestar's arrow
-- and guide), the game's frames shown then and the fight-only game frames RESERVED (NB.RESERVE: the cast bars always, the Cooldown
-- Manager, mirror timers, extra ability, boss frames and swing timers once seen this session) - WC.gameLay.rectNow, a plain read, OUT OF
-- COMBAT ONLY - never over the tap pad's band (WC.lay.forbidden's "pad" zone with x 720-1200, y 24-178 at least); margin 24 px, and
-- nbar14's HUD_MARGIN (60 px) from the HUD block itself (ids "hud" / "partyhud").
-- nbar14 MOVE BEFORE SHRINKING (the user, 11-23: the Wings at the band's own size; "a bit to close to the HUD") - the first candidate
-- that fits wins, the bar's scale never under MIN_K (0.8):
--   1 wings beside the HUD block, level with its middle (clamped 16 px above the bottom), GAP 60 px each side at k 1; then pushed
--     outward in 24 px steps (the gap up to PUSH_MAX 228: past the reserved cast bar / Cooldown Manager beside a narrow HUD)
--   2 raised in 24 px steps (up to 300 px) at k 1, with the same outward push, staying level
--   3 the halves joined into one bar, centred above the HUD block (60 px over it), at k 1
--   then only SHRINK: 1 / 2 again at k 0.9, then 0.8 (case 1 / 2 with k < 1)
--   4 a grid scan at k 0.8 over the lower 60 % of the screen (24 px steps, bottom rows first, centre outward), then over the whole
--     screen: the first joined spot clear
--   5 the Combat bar piece's own spot (the stock bar's) at the match size - the last resort, always accepted (pushed under the tap pad's
--     band if it would cover it; the geometry test fails any HUD state that lands here)
-- (nbar11-13 shrank first: k 1 / 0.9 / 0.8 beside, raised at 0.8, the grid at 0.7 / 0.55 - at the band's size that left a quarter of
-- the layouts under 0.7)
-- The result's k scales the bar (NB.topSolve); its `lane` says the column under each half down to the screen's bottom edge is clear
-- (the slide's path, below).
-- A spot the player placed (an entry for "nbar" in WowCompanionDB.lay = Auto off; the editor's Reset = Auto again) ALWAYS wins: the
-- joined bar there. FROZEN at PLAYER_REGEN_DISABLED: the game's rects stay the last ones read out of combat; in a fight the spot is
-- re-fit only against OUR frames (Party mode lifting the HUD: the wings re-hug the taller block). Re-solved out of combat at login, on a
-- layout save (the piece's apply), UI_SCALE_CHANGED / DISPLAY_SIZE_CHANGED, every REFIT_S against ours and every SOLVE_S with the game's
-- frames read again.
-- MOTION (nbar11, the user 2026-11-22: "a slick animation looking like it slides up to the top screen"): with a clear lane the bar
-- SLIDES IN UPWARD from fully below the top screen's bottom edge - a HOLD_IN (60 ms) wait, then IN_S (0.26 s) on IN_C (nbar14, the
-- user's pick "Even it out": (1/3, 0.5, 2/3, 1) = 1.5 u - 0.5 u^3, its first speed the band's exit speed at the seam - the old
-- ease-out (0, 0, 0.2, 1) entered ~3x faster than the band left), alpha 1 all the way - as the app's band slides up off the bottom
-- screen's top edge, so it
-- reads as one object crossing
-- the seam; out it slides back down past the edge over OUT_S (0.20 s) on the ease-in (0.4, 0, 1, 1) (the app's Motion.curveOut), then
-- hides; a reversal mid-way goes on from where it is. No lane (the joined bar above the HUD, a placed spot over something): today's fade
-- in + rise 24 px. With the Nintendo bar already shown out of combat ("Controller UI = Nintendo") the bar GLIDES from its spot to the
-- wings and back; a re-fit glides IN_S. The top chat strip shown: the bar dips to 35 % alpha instead of moving. In the top layout editor
-- (out of combat) the bar shows at its piece's spot so it can be placed. Party mode (nbar12): the Wings in its fights only, the Party
-- layer on them (NB.topSwitch, NB.partyPic).
-- LIMITS: display only - plain frames, EnableMouse(false), no secure template, anchored to UIParent and our own frames only; nothing of
-- the game's moved, shown or hidden (the stock bar keeps whatever its own switch says, and is an obstacle when shown); no SetBinding /
-- CVar / macro / action-slot write; no secret compared (every rect read through WC.isPlain; the game's never in a fight).
-- nbar12 THE PLATES AND THE PARTY LAYER (the user's rulings 2026-11-22, after the shots):
-- (A) "ADD L/R PLATES to the top-screen bar, like the bottom band's L/R corner plates (with ZL/ZR under them)": each half wears the
-- band's shoulder plate at its outer top (the game's gamepad-targeting-left / -right-shoulder-bg, the -pressed overlay while held, the
-- targeting picture the held bumpers open - friendly / hostile / shortcuts, swapped with GamepadSwapTargetModifiers: the band's
-- drawPlate / Blizzard's SetShoulderIcons - and the bumper glyph at its inner bottom corner), the ZL / ZR chip moved under it, Party
-- mode's chord row (the trigger's three party spells) under that. Atlas refused -> a dark plate with "L" / "R", gold while held. The
-- half box grows 16 units outward (221 x 185); the solver is unchanged (it shrinks before it moves), so the wider bar never covers the
-- HUD or a reserved game frame. LB / RB keep the game's targeting (their pictures say so) in Party mode too: the party spells ride ZL /
-- ZR, as on the band.
-- (C) "It should stay at the top in party mode but the party bars should fill the area": Party mode no longer keeps the Wings off -
-- in a FIGHT (the lockdown or the player in combat; never an attack armed before the pull: Party mode has no takeover, so the app does
-- not move then) they show as in any fight and carry the PARTY layer (NB.partyPic, PartyStrip's rules): the D-pad = the pick's moves
-- (the game's arrows, dimmed where the pick cannot go, no badge), A / X / Y = the Controller room's Party spells on the held trigger's
-- layer (Y in a fight: its In combat spell, else Smart Y's pick for the picked member, else Target), B = the game's Back, both triggers =
-- nothing; lit / dim as the band (not learned, dead = res only, alive = no res), range red off the picked member's own range. The cfg is
-- the LAST one PadMap sent (m185 cfgLast: never the spellbook walk in a fight). A Select press mid-fight swaps the layer in place and
-- re-fits against our frames (Hub's rows and its Select tab join the HUD block while Party mode is on). Display only, as ever: every
-- cast, nav and toggle stays PadMap's secure party pad.
-- nbar11 COMBAT SAFETY OF THE SLIDE: the Wings are insecure, display-only frames, so their motion in a fight is a per-frame SetPoint /
-- SetScale / SetAlpha on WowCompanionNintendoBar (our own frame, parented and anchored to UIParent only - never to a protected frame,
-- so nothing protected joins its anchor family) and SetAtlas / SetVertexColor on our own textures; no AnimationGroup (nothing on the
-- device proves one in a fight, and none is needed), no secure template, no state driver. Proven on the device (1518): the Wings built,
-- shown, moved, scaled and faded in fights (topApply -> topPlace per frame, the re-fit glide), SetAtlas on our textures in a fight
-- (NB.glyph inside NB.refresh), mask textures on our frames (Trail's pet portrait), NB.build in a fight (nbar9). New and guarded: the
-- round sweeps' SetSwipeTexture / SetUseCircularEdge run at build, pcall'd. Nothing depends on PLAYER_REGEN_DISABLED firing before the
-- lockdown (the reserved rects are read only while InCombatLockdown() is false).
-- The app sends nothing in combat: the add-on switches by itself.
-- nbar14 THE WINGS MATCH THE BAND (the user, 2026-11-23, in a Top-screen fight: "The controller bars are still a bit too small, they look
-- smaller than the bottom screen so the transition effect looks odd, they also are a bit to close to the HUD"; picks "Match the shape"
-- and "Even it out"):
-- (1) SIZE: the Wings' px per bar unit is MATCH_S (1.75) times the piece's size step, whatever the game's UI scale (the stock bar's scale
-- and UIParent's px per unit no longer in it): a square slot 46 x 1.75 = 80.5 px = 5.57 mm on the Thor's top panel (0.06918 mm / px),
-- the band's 5.54 mm at rest (Diamonds, 91.5 bottom px x 0.06055 mm); a round one 5.33 mm (the band's 5.34).
-- (2) SHAPE: the band's diamonds are flattened (11.5 x 6.0 mm between the outer slots' centres): the Wings' diamond spaces its slots
-- OFF_X (47.5) across and OFF_Y (25) up / down (47.5 > 46: no two slots touch); the L / R plates 64 x 50 (the band's 7.8 x 6.1 mm), the
-- outer column OUTER_W 68; one half 228 x 135 units (the outer column to 142.5, the inner glow 85.5, up 63, the swing lines down to 72).
-- The Nintendo bar out of a fight keeps the stock bar's square diamond (OFF); the glide between them eases the spacing and the scale.
-- (3) GAP: 60 px from the HUD block (HUD_MARGIN in the fit, for the block only; MARGIN 24 for everything else) - the slot's edge ~6 mm
-- off the HUD at the match size (3.7 mm before).
-- (4) THE SOLVER MOVES BEFORE IT SHRINKS (the order above). A solve that ends under k 1 SCALES DURING THE SLIDE: the bar starts at k 1
-- under the edge and eases to its k on the slide's own progress (a per-frame SetScale on our frame, as the re-fit glide has done in
-- fights since 1518), so the band's size crosses the seam and the bar settles to the size that fits.
-- (5) THE SEAM'S SPEED: the band leaves the bottom screen at ~0.10 mm / ms (Motion.TOP_SLIDE_UP 240 ms on (0.4, 0, 1, 1), ~242 bottom px);
-- the Wings' default drop (~260 px = 18 mm at the match size) on IN_C starts at 1.5 x its mean speed = ~0.10 mm / ms and eases in,
-- the same IN_S (0.26 s) in all; the app's TopSlide.WINGS_IN mirrors IN_C for its reversal hold (WINGS_OUT_MS / HAND_BACK_MS unchanged:
-- OUT_S and its curve are as before). (nbar17: superseded - the Wings started WITH the band, not as it left; see "nbar17 THE WAY UP
-- RIDES THE BAND")
-- nbar14 THE B RULE (the user, 11-23: "The controller bar top grow is working off of being in combat again instead of our combat ruls
-- where we press B and it grows back downwards"): the Wings follow OUR takeover exactly as Grow does - up on the router's switch (a
-- fight, or an attack / auto-repeat armed), B on Home gives them back IN A FIGHT TOO (the router's secure B snippet already gives the
-- buttons back there, m50 / m99 - nbar8's "stay to the fight's end" override threw that away), the next harmful press / attack start
-- re-arms them. NB.topSwitch reads PadMap's WC.padMap.fightSw first (m188: the router's own switch over every router button, so an
-- unbound Y still counts), then WC.tgGrown, then the armed attack / the fight. Party mode keeps its real-fight rule (ruling C).
-- The Wings are plain display frames: shown / hidden / moved in a fight as ever; no secure binding or attribute is touched.
-- nbar14 PARTY MODE CENTRED (the user, 11-23: "When using party mode with the top bar shift, it sort of needs to shift the HUD to be
-- centered and the controller bars still also need to shift around them to make space for the shifted party frames"): in Party mode's
-- Top-screen fight (NB.top.centre: the flag on, Party mode live, its fight) the HUD block - Trail's bars with the pet strip and the aura
-- row, Hub's party rows and Select tab under them (Hub's party top layout) - is told to stand CENTRED on the top screen: NB.centreDx() is
-- the horizontal shift (1080-line px) Trail prd22 fades its HUD to (Hub's rows follow P.partyGeo, as for the on-screen lift), and the
-- solver gets the block where it is going (the live rects less the shift applied, plus the one wanted), so the Wings stand either side
-- of the centred block, clear of the party frames. The fight's end / B / Party mode off: the shift goes back to 0 the same way. Trail's
-- and Hub's frames are our own plain frames (no secure template; Trail checks IsProtected and waits in a fight if one ever is).
-- nbar14 SWING (the user's picks 11-23, "Keep ours on the bottom" / "One place"): with the cast bar on the top screen (ctcb) the Wings
-- draw their swing lines only while the GAME's own swing timer is on (PadMap m188's read-only gameSwingOn: Edit Mode's account setting
-- ShowSwingTimer); off, the app's strip keeps the swing across the top of the bottom screen (its cast left to the game's bar). The
-- default Bottom screen: no swing lines on the Wings (one place), as nbar13.
---------------------------------------------------------------------------------------------------
NB.TOP = { HOLD_IN = 0.08, IN_S = 0.26, OUT_S = 0.20, RISE = 24, KS = { 1, 0.9, 0.8 }, KJ = { 1 }, KG = { { 0.8, 0.4 }, { 0.8, 0 } }, GAP = 60, MARGIN = 24, STEP = 24, RAISE_MAX = 300, FLOOR = 16, DIP = 0.35,
           -- nbar14: the band's match (px per unit at size 100 %), the Wings' flattened diamond, the HUD block's own margin, the push's
           -- widest gap, the smallest shrink, the slide's way-up curve (its first slope 1.5: the band's exit speed, then only slower)
           MATCH_S = 1.75, OFF_X = 47.5, OFF_Y = 25, HUD_MARGIN = 60, PUSH_MAX = 228, MIN_K = 0.8, IN_C = { 1 / 3, 0.5, 2 / 3, 1 },
           -- nbar17 THE WAY UP RIDES THE BAND (NB.inPlan): the band's slide (the app's Motion.TOP_SLIDE_UP 240 ms on (0.4, 0, 1, 1)), its
           -- last pixel off the bottom screen at 226 / 242 of it (HomeLayoutSolver: restBottom 226 + AWAY_PAST 16), its 242 bottom px in
           -- top px (0.06055 / 0.06918 mm a px), the shortest even brake (ms at the speed it starts with: a soft landing, never a stop)
           -- the cruise at the seam's speed a drop longer than the default adds (up to CRUISE_MAX_MS; past it the whole way up runs faster)
           BAND_UP_MS = 240, BAND_C = { 0.4, 0, 1, 1 }, BAND_EXIT_K = 226 / 242, BAND_TOP_PX = 242 * 0.06055 / 0.06918, BRAKE_MIN_MS = 30,
           CRUISE_MAX_MS = 80,
           REFIT_S = 0.5, SOLVE_S = 5, FLAG_S = 0.5, BAND = { x = 720, y = 24, w = 480, h = 154 },
           -- one half, in the bar's own units: the diamond (2 OFF + B), the ZL / ZR chip outside it, the two swing lines under it
           -- (nbar17: the chip's box is its square glyph now - CHIP_W / CHIP_H / CHIP_GAP below, with the plates')
           -- nbar18 THE TRIGGERS A QUARTER SMALLER: TRIG_K (0.75) times nbar17's plate / chip sizes and their offsets (see below)
           TRIG_K = 0.75, CHIP_W = 25.8 * 0.75, CHIP_H = 25.8 * 0.75, CHIP_GAP = 4.86 * 0.75, SW_GAP = 8, SW_H = 6, SW_SEP = 4,
           -- nbar12: the outer column (OUTER_W wide, PLATE_GAP past the diamond): the L / R plate at the top, the chip CHIP_GAP under it,
           -- Party mode's chord row (three round icons CHORD across, CHORD_GAP apart) CHORD_SEP under that; the plate's bumper glyph at its
           -- inner bottom corner (PLATE_GX in, PLATE_GY down from its centre); Hub's party rows' drawn rim (the rings and the chevron past
           -- each row's frame) while Party mode is on. nbar14: the plate the band's size (64 x 50; the atlas's 50 x 45 before), its glyph
           -- at the same corner share (0.6), the column 68 wide. nbar17: the band's plate exactly (62 x 49.28: its 39 x 31 at 124 bottom
           -- px), its bumper glyph 23 square at 26 in / 20.15 down (the band's 46 px at its inner edge - 10, bottom - 9)
           -- nbar18: all of it x TRIG_K (0.75): the plate 46.5 x 36.96, its glyph 17.25 at 19.5 in / 15.11 down; the column the plate
           -- + 6 (52.5: its inner edge 9 past the diamond's slot, as before; its top still level with the top slot's); the chord row as it was
           PLATE_W = 62 * 0.75, PLATE_H = 62 * 0.75 * 31 / 39, PLATE_GAP = 6, OUTER_W = 62 * 0.75 + 6, CHORD = 16, CHORD_GAP = 3,
           CHORD_SEP = 4, PLATE_GX = 26 * 0.75, PLATE_GY = -20.15 * 0.75, HUB_RIM = 12,
           -- nbar17: the ZL / ZR glyph (square) and its held glow's disc, the bumper glyph, the reticle's square canvas (18 plate units)
           -- and its rise (one plate unit), our media, the plate texture's used rect (the L plate; R mirrored), the reticles
           -- (nbar18: x TRIG_K: the glyph 19.35, the glow 37.8, the bumper glyph 17.25, the reticle 21.46 raised 1.19)
           CHIP_G = 25.8 * 0.75, CHIP_GLOW = 50.4 * 0.75, PLATE_GLYPH = 23 * 0.75, PLATE_RET = 18 * 62 * 0.75 / 39,
           PLATE_RET_DY = 62 * 0.75 / 39,
           MEDIA = "Interface\\AddOns\\WowCompanion\\Media\\", PLATE_TC = { 0, 234 / 256, 0, 186 / 256 },
           RET_TEX = { friendly = "wings_ret_friendly", hostile = "wings_ret_hostile", shortcuts = "wings_ret_shortcuts" },
           -- nbar28 THE WINGS AT REST (single screen mode out of the takeover; the app's SinglePlayLayout.WINGS_REST_* say the same): the
           -- fight spot's scale x REST_K, each half REST_IN closer to the middle, REST_UP higher, the halves' feet REST_FLOOR over the
           -- bottom edge at least (the app's room row), their inner glows REST_SEP apart at least (1080-line px); the glide into the rest
           -- (the fight's end, with the app's row sliding up: Motion.COMBAT_SHRINK) and out of it (a fight: COMBAT_GROW)
           REST_K = 0.8, REST_IN = 60, REST_UP = 42, REST_FLOOR = 114, REST_SEP = 24, REST_OUT_S = 0.20, REST_IN_S = 0.24 }
-- nbar17 THE PLATES AND THE CHIPS AS THE BAND DRAWS THEM (the user, 2026-11-23, testing 1523: "The triggers look weird and stretched
-- on both sides and nothing like the bottom"): nbar12-16 drew Blizzard's shoulder plate (a 50 x 45 atlas: a rounded, gold-rimmed,
-- shadowed tile) and the gold-brown switch-128x glyphs, each SetAllPoints into a box of another shape - the plate 1.15x wide (its body
-- 1.53 wide against the band's 1.26), the ZL / ZR glyph (76 x 75) in a 40 x 28 box 1.41x wide. The band's plates are its OWN vector
-- plates (CastView: Blizzard's plate art "came out distorted", the user's ruling), its glyphs the silver Gamepad_*_64 family. Now: the
-- plate our own texture of the band's path (tools/make_wings_plate.py: its fill, its metal edge, its held gold; the R plate the L one
-- mirrored), the band's vector reticle (our textures too), the bumper glyph and the ZL / ZR glyph the band's Gamepad_*_64 pictures,
-- SQUARE; every texture at its source's own aspect (nothing SetAllPoints into a box of another shape). Sizes in bar units at MATCH_S
-- (1.75 px a unit = 0.1211 mm on the top panel; 1 bottom px = 0.5 unit): the plate 62 x 49.28 (the band's 124 x 98.6 bottom px, 39 x 31),
-- its reticle canvas 18 plate units (28.6) raised one plate unit as the band's (0, -1), the bumper glyph 23 (46 px) at 26 in / 20.15
-- down from the plate's centre (the band's inner edge - 10 px, bottom - 9 px), the ZL / ZR glyph 25.8 (56 x 0.92 px) 42.4 under the
-- plate's centre (the band's 140 - 55.3 px), its held glow a 50.4-unit soft disc (0.9 x the 56-px box's height, a radius). Display only:
-- SetTexture / SetAtlas / SetTexCoord / SetSize / SetVertexColor on our own textures (legal in a fight, as ever)
-- nbar18 THE TRIGGERS A QUARTER SMALLER (the user, 2026-11-24, playing 1.0.40: "I dont like how much bigger that the triggers are in
-- the transition from the bottom screen to the top"; picks "Both" and "About a quarter smaller" - "Keep everything else, shrink just
-- these by ~25%"): nbar17's band-sized plate (7.51 x 5.97 mm on the top panel) and chip read bigger than the band beside them as the
-- bars cross the seam. Now every plate / chip size above is TRIG_K (0.75) x nbar17's, uniformly (no texture changes shape): the plate
-- 46.5 x 36.96 units = 5.63 x 4.48 mm, the reticle 21.46 (raised 1.19), the bumper glyph 17.25 = 2.09 mm at 19.5 in / 15.11 down,
-- the ZL / ZR glyph and chip box 19.35 = 2.34 mm, 31.8 under the plate's centre (0.75 x 42.4), the held glow 37.8. Their anchors: the
-- plate's inner edge stays 9 units past the diamond's outer slot and its top level with the top slot's (OUTER_W = PLATE_W + 6), so it
-- tucks in at the cluster's outer top as before and its outer edge comes in 15.5; Party mode's chord row (not a trigger part) keeps
-- its size under the chip. NB.halfBox reads the same constants: one half 215.25 x 135 (the chord row's outer icon its reach now,
-- 129.75; was 227 x 135), so the solver's pushes / raises / lanes are on the smaller box. The faces, the D-pad, the diamonds' spacing
-- (OFF_X / OFF_Y), MATCH_S, the slide's curve and the app's bottom band are unchanged. Display only: SetSize / SetPoint on our frames.
-- our own texture on [tex] ([name] in Media; [tc] its texcoords): false when the client refuses it
function NB.mediaOn(tex, name, tc)
    local ok, r = pcall(tex.SetTexture, tex, NB.TOP.MEDIA .. name)
    if not ok or r == false then return false end
    if tc then pcall(tex.SetTexCoord, tex, tc[1], tc[2], tc[3], tc[4]) end
    return true
end
-- the plate's texcoords for half [i] (1 = L; 2 = R: left / right swapped, the cut on its outer top corner)
function NB.plateTc(i)
    local t = NB.TOP.PLATE_TC
    if i == 2 then return { t[2], t[1], t[3], t[4] } end
    return t
end
-- nbar17: the band's bumper glyph (UiKit.shoulderGlyph / CastView padSet: Nintendo "rev_", Xbox's "gen_" then the lettered "ltr_" - the
-- game's Gamepad_*_64 family), then nbar12's atlases, in order (the first the client has wins). nbar59: by the glyph SET ([set], else
-- WC.padGlyphSet), never the ABXY location; PlayStation's "shp_" first, its round set, then Xbox's
function NB.plateGlyphs(i, held, set)
    local s = (i == 1) and "LShoulder" or "RShoulder"
    set = set or WC.padGlyphSet()
    if set == "shp" then
        return { "Gamepad_Shp_" .. s .. "_64", NB.plateGlyph(i, held, set), NB.plateGlyph(i, false, set), "Gamepad_Gen_" .. s .. "_64", "Gamepad_Ltr_" .. s .. "_64" }
    elseif set == "ltr" then
        return { "Gamepad_Gen_" .. s .. "_64", "Gamepad_Ltr_" .. s .. "_64", NB.plateGlyph(i, held, set), held and NB.plateGlyph(i, false, set) or nil }
    end
    return { "Gamepad_Rev_" .. s .. "_64", NB.plateGlyph(i, held, set), held and NB.plateGlyph(i, false, set) or nil }
end
-- nbar17: the band's ZL / ZR glyph (UiKit.triggerChip: "rev_ltrigger", Xbox's "gen_ltrigger" then "ltr_"; nbar59: PlayStation's "shp_",
-- its round L2 / R2, then Xbox's), then the old switch-128x art; [key] "zl" / "zr"
function NB.chipGlyphs(key, held, set)
    local s = (key == "zl") and "LTrigger" or "RTrigger"
    local old = "gamepad-switch-128x-" .. key .. (held and "-pressed" or "-normal")
    set = set or WC.padGlyphSet()
    if set == "shp" then
        local ps = "gamepad-ps-trigger" .. ((key == "zl") and "l2" or "r2")
        return { "Gamepad_Shp_" .. s .. "_64", ps .. (held and "-down" or "-normal"), ps .. "-normal", "Gamepad_Gen_" .. s .. "_64", "Gamepad_Ltr_" .. s .. "_64" }
    elseif set == "ltr" then
        return { "Gamepad_Gen_" .. s .. "_64", "Gamepad_Ltr_" .. s .. "_64", old, "gamepad-switch-128x-" .. key .. "-normal" }
    end
    return { "Gamepad_Rev_" .. s .. "_64", old, "gamepad-switch-128x-" .. key .. "-normal" }
end
-- the first of [list] the client has on [tex] -> its name (nil = none)
function NB.firstAtlas(tex, list)
    for _, a in ipairs(list) do
        if a and NB.atlasOn(tex, a) then return a end
    end
    return nil
end
NB.top = { want = false, shown = false, edit = false, t = 0, dir = 0, form = "fade", solveAcc = 0, gameAcc = 0, game = {}, gameAt = nil,
           frozen = false, dirty = true, gameDirty = true, spot = nil, cur = nil, from = nil, mt = 1, alpha = 1, key = nil, n = 0, reads = 0, gameReads = 0 }
NB.hx, NB.hy = { -NB.DX, NB.DX }, { 0, 0 }

-- a cubic bezier (x1, y1, x2, y2) at [u] in 0..1 (as Android's PathInterpolator): x(t) = u by bisection, then y(t)
function NB.cubic(u, x1, y1, x2, y2)
    if u <= 0 then return 0 elseif u >= 1 then return 1 end
    local function bz(t, a, b) local m = 1 - t; return 3 * m * m * t * a + 3 * m * t * t * b + t * t * t end
    local lo, hi = 0, 1
    for _ = 1, 30 do
        local mid = (lo + hi) / 2
        if bz(mid, x1, x2) < u then lo = mid else hi = mid end
    end
    return bz((lo + hi) / 2, y1, y2)
end
-- the app's Motion.curve (0.4, 0, 0.2, 1): the glides and the fade
function NB.ease(u) return NB.cubic(u, 0.4, 0, 0.2, 1) end
-- nbar11 the slide's curves: in = ease-out (0, 0, 0.2, 1: Motion.curveEnter, the band coming down), out = ease-in (0.4, 0, 1, 1:
-- Motion.curveOut, what leaves the screen)
function NB.easeOut(u) return NB.cubic(u, 0, 0, 0.2, 1) end
function NB.easeIn(u) return NB.cubic(u, 0.4, 0, 1, 1) end
-- nbar17 THE WAY UP RIDES THE BAND (the user, 2026-11-23, testing 1523: "It also looks like the top slides out faster than the bottom
-- slides up"): nbar14's IN_C (1.5 u - 0.5 u^3) started at the band's EXIT speed - but the Wings start with the band (60 ms after the
-- switch, the band 57-107 ms), not as it leaves: the two ran as mirror images AT ONCE, the Wings fastest (0.10 mm / ms) while the band
-- was still easing off (0.02-0.05), 83 % in when the band was 32 % up, landed before the band had gone. Now the Wings ride the band's
-- own curve, mm for mm on the top panel, until the band's last pixel leaves the bottom screen (BAND_EXIT_K: ~230 ms into its 240), then
-- brake evenly from that speed (the app's TopSlide column brake: no kink) to their spot - the same speed at the seam, about the same
-- whole time as the bottom's own way up (TopSlide.COLS_UP_MS ~311 ms; the default drop 254 px: ~312). A drop longer than the default
-- (the halves level with a taller HUD, a raised spot) cruises at the seam's speed for the extra before the same brake (never ahead of the
-- band, mm for mm), up to CRUISE_MAX_MS; past that the whole way up is scaled (the same shape, a little faster: never a half-second
-- slide); a short one (a size step under 100 %) brakes sooner, never in under 2 x BRAKE_MIN_MS. Pure: NB.inPlan(D) -> the plan,
-- NB.inPx(ms, plan) -> px up
-- the band's displacement (top px, up) [ms] into its slide, [sc] times
function NB.bandPx(ms, sc)
    local T = NB.TOP
    local c = T.BAND_C
    return (sc or 1) * T.BAND_TOP_PX * NB.cubic(ms / T.BAND_UP_MS, c[1], c[2], c[3], c[4])
end
-- when the band's last pixel leaves the bottom screen (ms into its slide; ~230)
function NB.bandExitMs()
    if NB.bandExit then return NB.bandExit end
    local T = NB.TOP
    local c = T.BAND_C
    local lo, hi = 0, T.BAND_UP_MS
    for _ = 1, 40 do
        local mid = (lo + hi) / 2
        if NB.cubic(mid / T.BAND_UP_MS, c[1], c[2], c[3], c[4]) < T.BAND_EXIT_K then lo = mid else hi = mid end
    end
    NB.bandExit = (lo + hi) / 2
    return NB.bandExit
end
-- the default drop (px): the halves resting on the floor at k 1, the size step 100 % (the shortest drop at the match size: ~254)
function NB.drop0()
    local _, hh = NB.halfBox()
    return NB.TOP.FLOOR + hh * NB.TOP.MATCH_S + 2
end
function NB.inPlan(D)
    local T = NB.TOP
    local D0 = NB.drop0()
    D = (type(D) == "number" and D > 1) and D or D0
    local sc, cruise = 1, 0
    local function v(ms) return (NB.bandPx(ms + 0.5, sc) - NB.bandPx(ms - 0.5, sc)) end      -- px / ms
    local tx = NB.bandExitMs()
    if D > D0 then
        local extra, v0 = D - D0, v(tx)
        if extra <= v0 * T.CRUISE_MAX_MS then cruise = extra / v0
        else sc, cruise = D / (D0 + v0 * T.CRUISE_MAX_MS), T.CRUISE_MAX_MS end
    end
    if D - NB.bandPx(tx, sc) - v(tx) * cruise < v(tx) * T.BRAKE_MIN_MS then
        local lo, hi = 0, tx
        for _ = 1, 40 do
            local mid = (lo + hi) / 2
            if D - NB.bandPx(mid, sc) >= v(mid) * T.BRAKE_MIN_MS then lo = mid else hi = mid end
        end
        tx = lo
    end
    local sx, vx = NB.bandPx(tx, sc), v(tx)
    local sb = sx + vx * cruise                                                          -- where the brake starts
    local tb = (vx > 1e-6) and 2 * (D - sb) / vx or 2 * T.BRAKE_MIN_MS
    return { D = D, sc = sc, tx = tx, sx = sx, vx = vx, cruise = cruise, sb = sb, tb = tb, ms = tx + cruise + tb }
end
-- px up from the start [ms] into the way up on [p]
function NB.inPx(ms, p)
    if ms <= 0 then return 0 end
    if ms >= p.ms then return p.D end
    if ms <= p.tx then return NB.bandPx(ms, p.sc) end
    local c = p.cruise or 0
    if ms <= p.tx + c then return p.sx + p.vx * (ms - p.tx) end
    local s = ms - p.tx - c
    return math.min(p.D, (p.sb or p.sx) + p.vx * s - 0.5 * (p.vx / p.tb) * s * s)
end
-- the way up's progress (0..1) at the fraction [u] of its time (the plan of this slide, NB.top.plan; the default drop's without)
function NB.slideIn(u, p)
    p = p or NB.top.plan or NB.inPlan()
    if u <= 0 then return 0 elseif u >= 1 then return 1 end
    return NB.inPx(u * p.ms, p) / p.D
end
-- the drop of spot [sp] (a spot under k 1 slides at the k 1 size)
function NB.spotDrop(sp)
    if not sp then return nil end
    local k = sp.k or 1
    return (NB.slideDrop(sp, (k < 1 and sp.s) and { s = sp.s / k, H = sp.H } or sp))
end
-- the slide's progress (0 below the edge .. 1 at the spot) at T.t for the way it goes ([dir] 1 in, -1 out: out runs T.t 1 -> 0)
function NB.slideK(t, dir)
    if dir == -1 then return 1 - NB.easeIn(1 - t) end
    return NB.slideIn(t)
end
-- the T.t on the other way's curve that gives the same progress [k] (a reversal mid-way goes on from where the bar is: no jump)
function NB.slideT(k, dir)
    local lo, hi = 0, 1
    for _ = 1, 30 do
        local mid = (lo + hi) / 2
        if NB.slideK(mid, dir) < k then lo = mid else hi = mid end
    end
    return (lo + hi) / 2
end
-- how far below its spot the slide starts (px): both halves wholly under the screen's bottom edge [H] (+2)
function NB.slideDrop(to, sp)
    local _, hh, _, ay = NB.halfBox()
    local s = sp.s or 1
    local H = sp.H or 1080
    return H + ay * s - math.min(to.l.y, to.r.y) + 2, hh * s
end

-- one half's box in the bar's units: w, h and the diamond's centre from its top-left (the D-pad half; the faces' half mirrored).
-- nbar11 review: the box holds everything a half DRAWS, not only the diamond's slots: each slot's focus glow (FOCUS past the slot, at
-- alpha 0.4 at rest and 1 on every layer flash) reached 15 units past the diamond on its top and its inner side, and the held ZL / ZR
-- disc (CHIP_H + 8 round the chip) 4 above it - the solver kept only the diamond clear of the HUD, so the glow could flash over it.
-- NB.halfArt gives the drawn reach on each side; the box is the larger of it and the diamond / chip / swing-line layout
-- nbar12 THE OUTER COLUMN (one half, from its diamond's centre, x outward, y up): the plate's, the chip's and the chord row's centres
-- nbar14: the Wings' flattened diamond (OFF_X across, OFF_Y up / down); [ox] / [oy] another spacing (the glide's eased one)
function NB.outerGeo(ox, oy)
    local T = NB.TOP
    ox, oy = ox or T.OFF_X, oy or T.OFF_Y
    local d2x, d2y = ox + NB.B / 2, oy + NB.B / 2
    local x = d2x + T.PLATE_GAP + T.OUTER_W / 2                                 -- 110.5
    local plateY = d2y - T.PLATE_H / 2                                           -- +23: its top level with the diamond's top slot
    local chipY = plateY - T.PLATE_H / 2 - T.CHIP_GAP - T.CHIP_H / 2             -- -20
    local chordY = chipY - T.CHIP_H / 2 - T.CHORD_SEP - T.CHORD / 2              -- -46
    return { x = x, plateY = plateY, chipY = chipY, chordY = chordY, chordDX = T.CHORD + T.CHORD_GAP }
end
function NB.halfArt()
    local T = NB.TOP
    -- the outermost slots' glow (a slot sits OFF_X across / OFF_Y up from the centre; a held one 2 lower)
    local r = math.max(NB.B, NB.BC) / 2 + NB.FOCUS / 2
    local glowX, glowY = T.OFF_X + r, T.OFF_Y + r
    local disc = T.CHIP_GLOW / 2                                                 -- nbar17: the held trigger's soft disc (the band's)
    local g = NB.outerGeo()                                                      -- NB.topDeco's places (outward, up)
    return {
        up = math.max(glowY, g.plateY + T.PLATE_H / 2, g.chipY + math.max(T.CHIP_H / 2, disc)),
        down = math.max(glowY + 2, -(g.chordY - T.CHORD / 2), -(g.chipY - math.max(T.CHIP_H / 2, disc))),
        inner = glowX,
        -- (the plate, the chip and its held disc, the chord row's outer icon: always counted, so a Party toggle never resizes the bar)
        outer = math.max(glowX, g.x + T.PLATE_W / 2, g.x + math.max(T.CHIP_W / 2, disc), g.x + g.chordDX + T.CHORD / 2),
    }
end
function NB.halfBox()
    local T = NB.TOP
    local dx, dy = 2 * T.OFF_X + NB.B, 2 * T.OFF_Y + NB.B
    local a = NB.halfArt()
    local outer = math.max(dx + T.CHIP_GAP + T.CHIP_W - dx / 2, a.outer)
    local inner = math.max(dx / 2, a.inner)
    local up = math.max(dy / 2, a.up)
    local down = math.max(dy / 2 + T.SW_GAP + 2 * T.SW_H + T.SW_SEP, a.down)
    return outer + inner, up + down, outer, up
end

-- two rects overlap, [m] px apart at least
function NB.overlaps(a, b, m)
    m = m or 0
    return a.x - m < b.x + b.w and b.x < a.x + a.w + m and a.y - m < b.y + b.h and b.y < a.y + a.h + m
end
function NB.union(a, b)
    if not a then return b end
    if not b then return a end
    local x0, y0 = math.min(a.x, b.x), math.min(a.y, b.y)
    local x1, y1 = math.max(a.x + a.w, b.x + b.w), math.max(a.y + a.h, b.y + b.h)
    return { x = x0, y = y0, w = x1 - x0, h = y1 - y0 }
end

-- THE SOLVER (pure; 1080-line pixels from the top-left). [inp]: W, H, s (px per bar unit), hud (the HUD block's rect, nil = none),
-- ours / game (rects to keep clear of), band (the tap pad's), placed (the player's own centre for the joined bar, nil = Auto), stock (the
-- piece's default centre). -> { case = 1 / 2 / 3 / 4 / 5 / "placed", form = "wings" / "joined", l / r = the two diamonds' centres,
-- rects = the two halves' boxes, raise = px raised (case 2), push = px pushed outward past GAP (cases 1 / 2, nbar14), k = the shrink
-- (the bar's scale times it; never under MIN_K), lane = the column under each half to the bottom edge clear (the slide's path) }
function NB.fightSolve(inp)
    local T = NB.TOP
    local W, H, s0 = inp.W or 1920, inp.H or 1080, inp.s or 1
    local band = inp.band or T.BAND
    local obst = {}
    for _, r in ipairs(inp.ours or {}) do obst[#obst + 1] = r end
    for _, r in ipairs(inp.game or {}) do obst[#obst + 1] = r end
    -- one size's half box (px) and the diamonds' half spread
    local function geo(k)
        local hw, hh, ax, ay = NB.halfBox()
        local s = s0 * k
        return { s = s, hw = hw * s, hh = hh * s, ax = ax * s, ay = ay * s, dx = NB.DX * s }
    end
    local function lrect(g, cx, cy) return { x = cx - g.ax, y = cy - g.ay, w = g.hw, h = g.hh } end
    local function rrect(g, cx, cy) return { x = cx - (g.hw - g.ax), y = cy - g.ay, w = g.hw, h = g.hh } end
    -- nbar14: the HUD block (ours: "hud", or Party mode's rows alone, "partyhud") kept HUD_MARGIN off; everything else MARGIN
    local function fits(r)
        if r.x < 0 or r.y < 0 or r.x + r.w > W or r.y + r.h > H then return false end
        if NB.overlaps(r, band, T.MARGIN) then return false end
        for _, o in ipairs(obst) do
            local m = (o.id == "hud" or o.id == "partyhud") and T.HUD_MARGIN or T.MARGIN
            if NB.overlaps(r, o, m) then return false end
        end
        return true
    end
    -- the slide's lane: nothing of ours or the game's in the column under a half, down to the screen's bottom edge
    local function clearUnder(r)
        local col = { x = r.x, y = r.y + r.h, w = r.w, h = math.max(0, H - (r.y + r.h)) + 1 }
        for _, o in ipairs(obst) do if NB.overlaps(col, o, 0) then return false end end
        return true
    end
    local function out(case, form, g, k, lx, ly, rx, ry, raise, push)
        local rects = { lrect(g, lx, ly), rrect(g, rx, ry) }
        return { case = case, form = form, l = { x = lx, y = ly }, r = { x = rx, y = ry }, raise = raise or 0, push = push or 0, k = k,
                 rects = rects, lane = clearUnder(rects[1]) and clearUnder(rects[2]) }
    end
    -- the joined bar centred on [c], kept on the screen FIRST, then moved under the tap pad's band if it would come within MARGIN of it
    -- (nbar10: the clamp ran after the band test, so a left-edge spot that cleared the band was pushed onto it by the clamp)
    local function keep(g, x, y)
        return math.max(g.dx + g.ax, math.min(W - g.dx - g.ax, x)), math.max(g.ay, math.min(H - (g.hh - g.ay), y))
    end
    local function joined(case, c, k)
        local g = geo(k or 1)
        local x, y = keep(g, c.x, c.y)
        local r = { x = x - g.dx - g.ax, y = y - g.ay, w = 2 * (g.dx + g.ax), h = g.hh }
        if NB.overlaps(r, band, T.MARGIN) then x, y = keep(g, x, band.y + band.h + T.MARGIN + g.ay) end
        return out(case, "joined", g, k or 1, x - g.dx, y, x + g.dx, y)
    end
    if inp.placed then return joined("placed", inp.placed) end
    local hud = inp.hud
    -- nbar14: the smallest shrink - MIN_K of the band's match size: a size step over 100 % (inp.size) may shrink further, never under it
    local kmin = T.MIN_K / math.max(1, inp.size or 1)
    local beside = nil
    if hud then
        -- nbar18: level with the HUD block's OWN middle (inp.hudMid: the block without our cast bar's room over it, so the room never
        -- lifts the Wings)
        local function level(g) return math.min(inp.hudMid or (hud.y + hud.h / 2), H - T.FLOOR - (g.hh - g.ay)) end
        -- nbar14: at size [k], beside the block level with its middle (raise 0) or raised, the gap from GAP pushed outward in STEP to
        -- PUSH_MAX - the least push first, then the least raise with the least push
        beside = function(k)
            local g = geo(k)
            local cy = level(g)
            local function try(gap, d)
                local lx, rx = hud.x - gap - (g.hw - g.ax), hud.x + hud.w + gap + (g.hw - g.ax)
                if fits(lrect(g, lx, cy - d)) and fits(rrect(g, rx, cy - d)) then
                    return out(d > 0 and 2 or 1, "wings", g, k, lx, cy - d, rx, cy - d, d, gap - T.GAP)
                end
                return nil
            end
            local gap = T.GAP
            while gap <= T.PUSH_MAX do
                local r = try(gap, 0)
                if r then return r end
                gap = gap + T.STEP
            end
            local d = T.STEP
            while d <= T.RAISE_MAX do
                gap = T.GAP
                while gap <= T.PUSH_MAX do
                    local r = try(gap, d)
                    if r then return r end
                    gap = gap + T.STEP
                end
                d = d + T.STEP
            end
            return nil
        end
        -- 1 / 2: beside (pushed out, then raised) at the full size
        local r1 = beside(1)
        if r1 then return r1 end
        -- 3: joined above the block, at the full size
        for _, k in ipairs(T.KJ) do
            local g = geo(k)
            local jx, jy = hud.x + hud.w / 2, hud.y - T.GAP - (g.hh - g.ay)
            if fits(lrect(g, jx - g.dx, jy)) and fits(rrect(g, jx + g.dx, jy)) then return out(3, "joined", g, k, jx - g.dx, jy, jx + g.dx, jy) end
        end
        -- only now shrink: beside / raised at 0.9, then 0.8 (never under MIN_K)
        for _, k in ipairs(T.KS) do
            if k < 1 and k >= T.MIN_K then
                local r = beside(k)
                if r then return r end
            end
        end
    end
    -- 4: a grid scan at MIN_K (nbar14: 0.8; 0.7 / 0.55 before) over the lower 60 %, then the whole screen (bottom rows first, from the
    -- middle outward): the first clear joined spot
    local function grid(k, frac)
        local g = geo(k)
        local x0, x1 = g.dx + g.ax, W - g.dx - g.ax
        local yBottom, yTop = H - T.FLOOR - (g.hh - g.ay), H * frac + g.ay
        local mid = (hud and (hud.x + hud.w / 2)) or W / 2
        local y = yBottom
        while y >= yTop do
            local i = 0
            while true do
                local tried = false
                for _, sgn in ipairs(i == 0 and { 1 } or { -1, 1 }) do
                    local x = mid + sgn * i * T.STEP
                    if x >= x0 and x <= x1 then
                        tried = true
                        if fits(lrect(g, x - g.dx, y)) and fits(rrect(g, x + g.dx, y)) then return out(4, "joined", g, k, x - g.dx, y, x + g.dx, y) end
                    end
                end
                if not tried and (mid - i * T.STEP < x0) and (mid + i * T.STEP > x1) then break end
                i = i + 1
            end
            y = y - T.STEP
        end
        return nil
    end
    for _, kt in ipairs(T.KG) do
        local r = grid(math.max(T.MIN_K, kt[1]), kt[2])
        if r then return r end
    end
    -- nbar14: a size step over 100 % that fits nowhere at 0.8 of itself: down to 0.8 of the band's match size (beside, then the grid)
    if kmin < T.MIN_K - 1e-9 then
        if beside then local r = beside(kmin); if r then return r end end
        local r = grid(kmin, 0)
        if r then return r end
    end
    local g1 = geo(1)
    return joined(5, inp.stock or { x = W / 2, y = H - 64 * s0 - g1.hh / 2 })
end

-- ---------------------------------------------------------------- the inputs (our frames any time; the game's out of combat only)
function NB.topScreen()
    local L = WC.lay
    if type(L) == "table" and type(L.screen) == "function" then
        local ok, W, H, k = pcall(L.screen)
        if ok and type(W) == "number" and type(H) == "number" and type(k) == "number" and k > 0 then return W, H, k end
    end
    return 1920, 1080, 1
end
-- a plain frame of OURS: its rect in 1080-line pixels while it shows (nil = hidden, at alpha 0, not laid out, or a value not plain).
-- nbar11 [anyAlpha]: a frame faded to alpha 0 still counts (the HUD fades out of combat, where the spot is solved; it is back in the fight)
function NB.frameRect(f, anyAlpha)
    if type(f) ~= "table" then return nil end
    local function n(m)
        local fn = f[m]
        if type(fn) ~= "function" then return nil end
        local ok, v = pcall(fn, f)
        if ok and type(v) == "number" and WC.isPlain(v) and v == v and v ~= math.huge and v ~= -math.huge then return v end
        return nil
    end
    local okV, vis = pcall(function() return f:IsVisible() end)
    if not (okV and vis == true) then return nil end
    if not anyAlpha and (n("GetEffectiveAlpha") or n("GetAlpha") or 1) <= 0.01 then return nil end
    local l, t, w, h = n("GetLeft"), n("GetTop"), n("GetWidth"), n("GetHeight")
    local es = n("GetEffectiveScale") or 1
    local okU, ues = pcall(function() return UIParent:GetEffectiveScale() end)
    ues = (okU and type(ues) == "number" and WC.isPlain(ues) and ues > 0) and ues or 1
    if not (l and t and w and h) or es <= 0 or w <= 0 or h <= 0 then return nil end
    local _, H, k = NB.topScreen()
    local r = es / ues
    NB.top.reads = NB.top.reads + 1
    return { x = l * r * k, y = (H / k - t * r) * k, w = w * r * k, h = h * r * k }
end
-- a layout piece's rect at its entry now (Hub's LAY.rect's arithmetic; nil = none)
function NB.pieceRect(p, id)
    if type(p) ~= "table" or type(p.base) ~= "function" or type(p.size) ~= "function" then return nil end
    local ok, r = pcall(function()
        local L = WC.lay
        local e = (type(L) == "table" and type(L.get) == "function") and L.get(id) or nil
        local ax, ay
        if e == nil and type(p.follow) == "function" then ax, ay = p.follow() else
            local bx, by = p.base()
            ax, ay = (bx or 0) + ((e and e.dx) or 0), (by or 0) + ((e and e.dy) or 0)
        end
        local w, h = p.size(e)
        local ox, oy = 0, 0
        if type(p.off) == "function" then ox, oy = p.off(w, h) end
        return { x = ax + (ox or 0), y = ay + (oy or 0), w = w, h = h }
    end)
    if ok and type(r) == "table" and type(r.x) == "number" and type(r.y) == "number" and type(r.w) == "number" and type(r.h) == "number"
            and r.w > 0 and r.h > 0 then return r end
    return nil
end
function NB.pieceOn(p)
    if type(p) ~= "table" or type(p.on) ~= "function" then return false end
    local ok, v = pcall(p.on)
    return ok and v == true
end
-- OUR pieces' rects now (live frames first, else the piece's own rect) -> list, the HUD block
-- nbar15 (the review, 11-23): the centring shift wanted for a block whose centre now leaves [raw] (1080-line px) to the screen's
-- centre - the shift already told (NB.top.cdx) kept while [raw] is within 1 px of it. The block is read back from frames Hub and Trail
-- placed on the pixel grid, less the shift they stand at: a centre on a half pixel read back a hair either side by the float sums
-- would round to two shifts 1 px apart in turn - each a move that fades the rows (geoMoved) and the HUD (P.cx) out and in again
function NB.centreKeep(raw)
    local old = NB.top.cdxWant or NB.top.cdx                               -- nbar17: the last one worked out (told only after the solve)
    if type(old) == "number" and math.abs(raw - old) < 1 then return old end
    return math.floor(raw + 0.5)
end
-- nbar17 [force]: the shift to work the block out at (0: the block uncentred) instead of the one wanted
function NB.topOurs(force)
    local out, hud = {}, nil
    local cbg, mid = nil, nil                                          -- nbar18: our cast bar's spot, the block's own middle
    local function add(r, id) if r then r.id = id; out[#out + 1] = r end end
    local uf, prd, ab = rawget(WC, "uf"), rawget(WC, "prd"), rawget(WC, "abox")
    local pf = type(uf) == "table" and type(uf.pf) == "table" and uf.pf or nil
    local boxes = type(ab) == "table" and type(ab.boxes) == "table" and ab.boxes or {}
    local function host(key) local b = boxes[key]; return type(b) == "table" and b.host or nil end
    -- nbar12: Party mode's rows under the HUD's place (the Wings show in Party mode now): each row with its drawn rim (the rings past its
    -- frame), and Hub's Select tab at the grid's left edge - read at any alpha, the rows can reach past Trail's block. Hub lays them there
    -- whenever Party mode and our party frames are on (PF.want, PF.geo from P.partyGeo), our HUD bars on or off (the review, 11-22)
    local rows = nil
    if pf and pf.at == "hud" and type(pf.frames) == "table" then
        local rim = NB.TOP.HUB_RIM
        for _, f in pairs(pf.frames) do
            local r = NB.frameRect(f, true)
            if r then rows = NB.union(rows, { x = r.x - rim, y = r.y - rim, w = r.w + 2 * rim, h = r.h + 2 * rim }) end
        end
        if type(pf.tab) == "table" then rows = NB.union(rows, NB.frameRect(pf.tab, true)) end
    end
    -- the HUD block: the bars, the pet strip, the aura host, and Party mode's rows hanging under it. nbar11: read at any alpha, and
    -- unioned with the block's own geometry (Trail P.lay.block: every part the HUD can show in a fight, wherever it is now)
    if type(prd) == "table" and NB.pieceOn(prd.lay) then
        local live = rows
        local fs = { prd.f, prd.petL, type(prd.box) == "table" and prd.box.host or nil, host("hud") }
        for i = 1, 4 do live = NB.union(live, NB.frameRect(fs[i], true)) end        -- (holes: not ipairs)
        local geo = nil
        if type(prd.lay.block) == "function" then
            local L = WC.lay
            local e = (type(L) == "table" and type(L.get) == "function") and L.get("hud") or nil
            local okB, r = pcall(prd.lay.block, e)
            if okB and type(r) == "table" and type(r.x) == "number" and type(r.w) == "number" and r.w > 0 and r.h > 0 then geo = r end
        end
        hud = NB.union(live, geo) or NB.pieceRect(prd.lay, "hud")
        -- nbar14 PARTY MODE CENTRED (NB.top.centre: Party mode's Top-screen fight): the block where it is GOING - its rects less the shift
        -- each part stands at now, its centre on the screen's - and that shift wanted (NB.centreDx, whole px). The review (11-23): Trail's
        -- frames and its block stand at the shift it has APPLIED (prd22 P.cx), Hub's rows and tab at the one they were last DRAWN with (PF.g,
        -- P.partyGeo's cx: told at once, moved at Hub's own fade's bottom) - the two differ mid-fade, and one shift taken off the union of
        -- both moved the centre half a shift, the next re-fit asked for another shift, the HUD faded again (a loop). Each part less its
        -- own shift: the same unshifted block whatever stage either fade is at
        if hud and NB.top.centre then
            local W = NB.topScreen()
            local applied = num(rawget(prd, "cx")) or 0
            local pg = pf and rawget(pf, "g")
            local rowsDx = (type(pg) == "table" and num(rawget(pg, "cx"))) or applied
            local function less(r, d) return r and { x = r.x - d, y = r.y, w = r.w, h = r.h } or nil end
            local base = less(rows, rowsDx)
            for i = 1, 4 do base = NB.union(base, less(NB.frameRect(fs[i], true), applied)) end
            base = NB.union(base, less(geo, applied)) or less(hud, applied)
            local want = (type(force) == "number") and force or NB.centreKeep(W / 2 - (base.x + base.w / 2))
            if force == nil then NB.top.cdxWant = want end
            -- nbar17 THE WINGS MOVE WITH THE BLOCK (the user, 11-23, testing 1523: "The buttons need to shift in party mode to make
            -- space for the hud shifting out"): nbar14 solved straight to where the block was GOING and laid the Wings there on the
            -- fight's first frame, while Trail's bars and Hub's rows still stood (and showed) where they were for their 0.2 s fade-out -
            -- the Wings over them, and nothing moved the Wings when the block moved. While either part still stands at another shift
            -- (TRANSIT) the block where it stands now is kept clear too ("hudnow", MARGIN: pushed outward or raised past it, beside where
            -- it goes); when both have landed the re-solve (NB.topMoved: Trail's P.cx, Hub's drawn PF.g.cx) takes the destination alone
            -- and the Wings glide in beside it over the HUD's own fade-in (NB.topSolve, NB.glideWay) - they make room as it moves
            local dest = { x = base.x + want, y = base.y, w = base.w, h = base.h }
            local transit = math.abs(applied - want) > 0.5 or (rows ~= nil and math.abs(rowsDx - want) > 0.5)
            if force == nil then NB.top.transit = transit end
            if transit then add({ x = hud.x, y = hud.y, w = hud.w, h = hud.h }, "hudnow"); add(NB.cbNowRect(), "hudnow") end
            hud = dest
        end
        hud, cbg, mid = NB.cbRoom(hud)                                  -- nbar18: the bar's room over the block, part of it
        if hud then add({ x = hud.x, y = hud.y, w = hud.w, h = hud.h }, "hud") end
    elseif rows then
        -- nbar15 THE ROWS CENTRED WITH OUR HUD BARS OFF (the user's pick 11-23, "Centre the rows": "The party rows move to the centre
        -- and the controller goes either side"): in Party mode's Top-screen fight (NB.top.centre) Hub's rows and Select tab - the whole
        -- block while our HUD bars are off - are told to stand centred, exactly as the HUD + rows block: their rects less the shift they
        -- were last DRAWN with (PF.g, P.partyGeo's cx; Trail's own P.cx plays no part, none of its frames show), the shift wanted
        -- (NB.centreDx) to the screen's centre, and the solver gets them where they are going AS the HUD block, so the Wings stand either
        -- side of them (beside / pushed / raised, HUD_MARGIN off). Trail prd23 reads Party mode live with its bars off, so P.partyGeo
        -- carries the shift and Hub fades its rows to it (hub42's move: our plain frames, no secure template, moved in fights since
        -- hub42). No Trail to carry it (no P.partyGeo): the rows stay an obstacle where they stand, as before
        if NB.top.centre and type(prd) == "table" and type(rawget(prd, "partyGeo")) == "function" then
            local W = NB.topScreen()
            local pg = pf and rawget(pf, "g")
            local rowsDx = (type(pg) == "table" and num(rawget(pg, "cx"))) or 0
            local want = (type(force) == "number") and force or NB.centreKeep(W / 2 - (rows.x - rowsDx + rows.w / 2))
            if force == nil then NB.top.cdxWant = want end
            local dest = { x = rows.x - rowsDx + want, y = rows.y, w = rows.w, h = rows.h }
            local transit = math.abs(rowsDx - want) > 0.5                       -- nbar17: in transit, where they stand kept clear too
            if force == nil then NB.top.transit = transit end
            if transit then add({ x = rows.x, y = rows.y, w = rows.w, h = rows.h }, "hudnow"); add(NB.cbNowRect(), "hudnow") end
            rows = dest
        end
        rows, cbg, mid = NB.cbRoom(rows)                                -- nbar18: the bar over the rows (our HUD bars off), part of them
        if NB.top.centre and type(prd) == "table" and type(rawget(prd, "partyGeo")) == "function" then hud = rows end
        add(rows, "partyhud")                                           -- our HUD bars off: the rows still stand there, kept clear
    end
    -- nbar18: no HUD block at all (our HUD bars and Party mode's rows off): the bar at the game's own spot, kept clear as any piece of ours
    if cbg == nil and NB.cbWanted() then
        local W, H, kk = NB.topScreen()
        cbg = NB.cbGeo(nil, W, H, kk, NB.cbTimeOn())
        add({ x = cbg.x, y = cbg.y, w = cbg.w, h = cbg.h }, "castbar")
    end
    local cp = rawget(WC, "compass")
    if type(cp) == "table" and NB.pieceOn(cp.lay) then add(NB.pieceRect(cp.lay, "compass"), "compass") end
    -- the target bar with its cast strip, ToT, Y prompt and its aura host
    if type(uf) == "table" and NB.pieceOn(uf.layTarget) then
        local tf = type(uf.tb) == "table" and uf.tb.f or nil
        local live = nil
        if type(tf) == "table" then
            local fs = { tf, tf.cast, tf.tot, tf.prompt }
            for i = 1, 4 do live = NB.union(live, NB.frameRect(fs[i])) end
        end
        for key, b in pairs(boxes) do
            if type(key) == "string" and key:find("target", 1, true) and type(b) == "table" then live = NB.union(live, NB.frameRect(b.host)) end
        end
        add(live or NB.pieceRect(uf.layTarget, "target"), "target")
    end
    -- the party column on the left (out of Party mode)
    if type(uf) == "table" and NB.pieceOn(uf.layParty) then
        local live = nil
        if pf and pf.at ~= "hud" and type(pf.frames) == "table" then
            for _, f in pairs(pf.frames) do live = NB.union(live, NB.frameRect(f)) end
        end
        add(live or NB.pieceRect(uf.layParty, "party"), "party")
    end
    local ps = rawget(WC, "psLay")
    if type(ps) == "table" and type(ps.pieces) == "table" then
        for _, id in ipairs({ "psarrow", "psguide" }) do
            if NB.pieceOn(ps.pieces[id]) then add(NB.pieceRect(ps.pieces[id], id), id) end
        end
    end
    out.cb, out.mid = cbg, mid                                         -- nbar18: (on the list: topOurs' two returns kept)
    return out, hud
end
-- nbar11 THE RESERVED GAME FRAMES: the ones that show only in a fight (all in Hub's G.REG). Read out of combat even while hidden (an
-- anchored frame has a rect); each good rect kept for the session. A cast bar always counts (every class casts); the others once they
-- have shown this session (a Cooldown Manager switched off takes no room)
NB.RESERVE = { "PlayerCastingBarFrame", "GamepadPlayerCastingBarFrame", "EssentialCooldownViewer", "UtilityCooldownViewer",
               "BuffIconCooldownViewer", "BuffBarCooldownViewer", "MirrorTimerContainer", "ExtraAbilityContainer", "BossTargetFrameContainer",
               "SwingTimerMainHandFrame", "SwingTimerOffHandFrame", "SwingTimerRangedFrame" }
NB.RESERVE_ALWAYS = { PlayerCastingBarFrame = true, GamepadPlayerCastingBarFrame = true }
-- the game's frames shown NOW and the reserved ones (out of combat only: nil in a fight, nothing read)
function NB.topGame()
    if S(InCombatLockdown) ~= false then return nil end
    local G = rawget(WC, "gameLay")
    local out = {}
    if type(G) ~= "table" or type(G.shown) ~= "function" or type(G.rectNow) ~= "function" then return out end
    pcall(G.find)
    local T = NB.top
    T.res, T.seen = T.res or {}, T.seen or {}
    local have = {}
    for _, id in ipairs(type(G.ids) == "table" and G.ids or {}) do
        local okS, sh = pcall(G.shown, id)
        if okS and sh == true then
            local okR, r = pcall(G.rectNow, G.frame(id))
            T.gameReads = T.gameReads + 1
            if okR and type(r) == "table" and type(r.w) == "number" and r.w > 0 and r.h > 0 then
                out[#out + 1] = { x = r.x, y = r.y, w = r.w, h = r.h, id = id }
                have[id] = true
                T.seen[id] = true
                T.res[id] = { x = r.x, y = r.y, w = r.w, h = r.h, id = id }
            end
        end
    end
    for _, name in ipairs(NB.RESERVE) do
        local id = "g." .. name
        if not have[id] then
            local fr = type(G.frame) == "function" and G.frame(id) or nil
            if fr ~= nil then
                local okR, r = pcall(G.rectNow, fr)
                T.gameReads = T.gameReads + 1
                if okR and type(r) == "table" and type(r.x) == "number" and type(r.y) == "number" and type(r.w) == "number"
                        and type(r.h) == "number" and r.w > 0 and r.h > 0 then
                    T.res[id] = { x = r.x, y = r.y, w = r.w, h = r.h, id = id }
                end
            end
            -- (GetLeft nil on a hidden frame: the last rect seen stays)
            local keep = T.res[id]
            if keep and (NB.RESERVE_ALWAYS[name] or T.seen[id]) then
                out[#out + 1] = { x = keep.x, y = keep.y, w = keep.w, h = keep.h, id = id, reserved = true }
            end
        end
    end
    return out
end
-- the tap pad's band (TapPad's own zone, never smaller than the spec's x 720-1200, y 24-178)
function NB.topBand()
    local L = WC.lay
    if type(L) == "table" and type(L.forbidden) == "function" then
        local ok, zs = pcall(L.forbidden)
        if ok and type(zs) == "table" then
            for _, z in ipairs(zs) do
                if type(z) == "table" and z.why == "pad" and type(z.x) == "number" then return NB.union(z, NB.TOP.BAND) end
            end
        end
    end
    return NB.TOP.BAND
end
function NB.topInputs(force)
    local W, H, kk = NB.topScreen()
    local L = WC.lay
    local e = (type(L) == "table" and type(L.get) == "function") and L.get("nbar") or nil
    local sc = math.max(NB.S_MIN, math.min(NB.S_MAX, (e and num(e.s)) or 100)) / 100
    local ours, hud = NB.topOurs(force)
    local cbg, mid = ours.cb, ours.mid                                 -- nbar18: our cast bar's spot and the block's own middle
    local bx, by = NB.lay.base()
    -- nbar8: placed = the entry MOVES the piece (a size alone is the Wings' scale, Auto stays on)
    local dx, dy = (e and num(e.dx)) or 0, (e and num(e.dy)) or 0
    local placed = (e ~= nil and (dx ~= 0 or dy ~= 0)) and { x = bx + dx, y = by + dy } or nil
    -- nbar14: the band's match (MATCH_S px per unit) times the piece's size step - the stock bar's scale and the UI scale no longer in it
    local s = NB.TOP.MATCH_S * sc
    return { W = W, H = H, s = s, fsc = s / kk, kk = kk, size = sc, hud = hud, ours = ours, game = NB.top.game or {}, band = NB.topBand(),
             placed = placed, stock = { x = bx, y = by }, cb = cbg, hudMid = mid }
end
-- the solve's inputs as one string (nil = not keyable)
function NB.inputKey(inp)
    local ok, k = pcall(function()
        local out = { string.format("%.4f %.4f %.1f %.1f %.3f|", inp.s, inp.fsc, inp.W, inp.H, inp.size or 1) }
        local function rk(r) out[#out + 1] = r and string.format("%.1f,%.1f,%.1f,%.1f;", r.x, r.y, r.w or 0, r.h or 0) or "-;" end
        rk(inp.hud); rk(inp.band); rk(inp.placed); rk(inp.stock)
        for _, r in ipairs(inp.ours or {}) do rk(r) end
        out[#out + 1] = "|"
        for _, r in ipairs(inp.game or {}) do rk(r) end
        return table.concat(out)
    end)
    return ok and k or nil
end
-- [fresh]: the game's frames read again (out of combat only); then the spot, and a glide to it if it moved while shown
function NB.topSolve(fresh)
    local T = NB.top
    if fresh and not T.frozen and S(InCombatLockdown) == false then T.game = NB.topGame() or T.game; T.gameAt = SN(GetTime) end
    local ok, inp = pcall(NB.topInputs)
    if not ok or type(inp) ~= "table" then return nil end
    -- nbar11: the same inputs as the last solve -> the same spot (the grid scan is never redone every REFIT_S for nothing)
    local key = NB.inputKey(inp)
    if key and key == T.inKey and T.spot then return T.spot end
    -- nbar17: the solve guarded (an error keeps the last spot and is tried again next time: the key is kept only after a good solve)
    local okS, r = pcall(NB.fightSolve, inp)
    if not okS or type(r) ~= "table" then T.err = tostring(r); T.inKey = nil; return T.spot end
    -- nbar17 PARTY MODE CENTRED, ONLY WHERE THE WINGS MAKE ROOM: the shift is told (NB.centreDx, Trail and Hub move to it) only after
    -- a solve that clears the centred block (nbar14 wrote it before the solve, whatever the solve then did - a placed Combat bar piece
    -- or the stock fallback, the block shifted into buttons that never moved). A placed piece over the centred block: the Auto spot
    -- for this Party fight (the Wings either side, the user's 11-23 ask); nothing clears it: the block uncentred if the Wings clear that
    if T.centre then
        local cdx = T.cdxWant or 0
        if r.case == "placed" and not NB.clears(r, inp) then
            local okA, rA = pcall(NB.fightSolve, NB.unplaced(inp))
            if okA and type(rA) == "table" and NB.clears(rA, inp) then r = rA end
        end
        if not NB.clears(r, inp) and cdx ~= 0 then
            local ok0, inp0 = pcall(NB.topInputs, 0)
            if ok0 and type(inp0) == "table" then
                local ok1, r0 = pcall(NB.fightSolve, inp0)
                if ok1 and type(r0) == "table" and r0.case == "placed" and not NB.clears(r0, inp0) then
                    local okA, rA = pcall(NB.fightSolve, NB.unplaced(inp0))
                    if okA and type(rA) == "table" then r0 = rA end
                end
                if ok1 and type(r0) == "table" and NB.clears(r0, inp0) then r, inp, cdx = r0, inp0, 0 end
            end
        end
        T.cdx = cdx
    end
    T.inKey, T.err = key, nil
    T.cbAt = inp.cb                                                     -- nbar18: our cast bar's spot, from the inputs this spot was solved on
    local k = r.k or 1                                                  -- nbar11: the solver's shrink on the bar's scale
    r.fsc, r.s, r.kk, r.H = inp.fsc * k, inp.s * k, inp.kk, inp.H
    T.n = T.n + 1
    local old = T.spot
    T.spot = r
    T.planW, T.planH, T.planHud = inp.W, inp.H, inp.hud                 -- nbar45: the plan's screen and HUD block
    pcall(NB.planSend, r)
    if T.shown and old and T.cur and (math.abs(old.l.x - r.l.x) + math.abs(old.l.y - r.l.y) + math.abs(old.r.x - r.r.x)
            + math.abs(old.r.y - r.r.y)) > 1 then
        -- nbar17: the Wings where they stand now already on a part of ours (one that came out at once: a pet, a member's row) -> straight
        -- to the new spot (no frame over it); else the glide - over the HUD's own fade (Trail's PET_FADE_S, 0.2 s) when the block moves
        local from = { l = { x = T.cur.l.x, y = T.cur.l.y }, r = { x = T.cur.r.x, y = T.cur.r.y } }
        local way = (not NB.curHits(old, inp)) and NB.glideWay(from, r, old.s * (T.m or 1), inp) or nil
        if not way then T.from, T.mt, T.gway = nil, 1, nil
        else
            T.from, T.mt, T.gway = from, 0, way
            local prd = rawget(WC, "prd")
            T.mtS = (T.centre and type(prd) == "table" and num(rawget(prd, "PET_FADE_S"))) or NB.TOP.IN_S
        end
    end
    pcall(NB.wingsProbe, inp)
    return r
end
-- nbar45 THE PLAN FOR THE APP'S TOP WINGS: [sp] (a solved spot: l / r the diamonds' centres in 1080-line px from the top-left, s px a
-- unit, k the shrink, lane the slide's clear columns) as the pieces' boxes (centre x, y, w, h; the same px), the HUD block the solve kept
-- clear and the screen's size - sent only while the app's lease holds and only when it changed (a string key: never per frame); plain
-- numbers of our own solve, no frame read. The app draws there (WingsPlan.parse)
function NB.planSend(sp, force)
    local T = NB.top
    if not (T.appOn and sp and sp.l and sp.r and sp.s and sp.s > 0) then return end
    local s, g, TT = sp.s, NB.outerGeo(), NB.TOP
    local W, H = T.planW or 1920, sp.H or T.planH or 1080
    local dw, dh = (2 * TT.OFF_X + NB.B) * s, (2 * TT.OFF_Y + NB.B) * s
    local function bx(x, y, w, h) return { math.floor(x * 10 + 0.5) / 10, math.floor(y * 10 + 0.5) / 10, math.floor(w * 10 + 0.5) / 10,
                                           math.floor(h * 10 + 0.5) / 10 } end
    local lx, ly, rx, ry = sp.l.x, sp.l.y, sp.r.x, sp.r.y
    local p = { dp = bx(lx, ly, dw, dh), fa = bx(rx, ry, dw, dh),
                pl = bx(lx - g.x * s, ly - g.plateY * s, TT.PLATE_W * s, TT.PLATE_H * s),
                pr = bx(rx + g.x * s, ry - g.plateY * s, TT.PLATE_W * s, TT.PLATE_H * s),
                zl = bx(lx - g.x * s, ly - g.chipY * s, TT.CHIP_W * s, TT.CHIP_H * s),
                zr = bx(rx + g.x * s, ry - g.chipY * s, TT.CHIP_W * s, TT.CHIP_H * s) }
    local hud = T.planHud
    local hb = hud and bx((hud.x or 0) + (hud.w or 0) / 2, (hud.y or 0) + (hud.h or 0) / 2, hud.w or 0, hud.h or 0) or nil
    local sl = (sp.lane and not NB.on and not T.single) and 1 or 0
    local key = string.format("%.0f %.0f %d %.3f %.1f %.1f %.1f %.1f %s", W, H, sl, sp.k or 1, lx, ly, rx, ry,
        hb and table.concat(hb, ",") or "-")
    if key == T.planKey and not force then return end
    T.planKey = key
    WC.send(WC.encode({ type = "wingsplan", v = NB.V, W = W, H = H, sl = sl, k = sp.k or 1, s = s, hud = hb, p = p }))
    if type(WC.push) == "function" then WC.push() end
end
-- nbar45: the app draws the top Wings now (PadMap m224's lease, read with the flag every FLAG_S)
function NB.appWingsFlag()
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.appWingsOn) == "function" then
        local ok, v = pcall(pm.appWingsOn)
        return ok and v == true
    end
    return false
end
-- nbar17: [r] clears the HUD block of [inp] (cases 1-4 do by the solver's own fit; a placed joined bar only when its rects keep
-- HUD_MARGIN off it; case 5 never)
function NB.clears(r, inp)
    if type(r) ~= "table" or r.case == 5 then return false end
    if r.case ~= "placed" then return true end
    local hud = inp and inp.hud
    if not hud then return true end
    for _, x in ipairs(r.rects or {}) do
        if NB.overlaps(x, hud, NB.TOP.HUD_MARGIN) then return false end
    end
    return true
end
-- nbar17 THE GLIDE'S WAY: from [from] to spot [to] at [s] px a unit - straight ("line") when the halves' boxes never touch the HUD block on
-- the way, else across first then up / down ("xy": out past it, then level) or up / down first ("yx"); none clear -> nil (straight to the
-- spot: never a frame over it)
function NB.glideWay(from, to, s, inp)
    local hw, hh, ax, ay = NB.halfBox()
    local obs = {}
    for _, o in ipairs(inp.ours or {}) do if o.id == "hud" or o.id == "partyhud" or o.id == "hudnow" then obs[#obs + 1] = o end end
    local function clear(way)
        for i = 0, 12 do
            local at = NB.wayAt(from, to, i / 12, way)
            local boxes = { { x = at.l.x - ax * s, y = at.l.y - ay * s, w = hw * s, h = hh * s },
                            { x = at.r.x - (hw - ax) * s, y = at.r.y - ay * s, w = hw * s, h = hh * s } }
            for _, b in ipairs(boxes) do
                for _, o in ipairs(obs) do if NB.overlaps(b, o, 0) then return false end end
            end
        end
        return true
    end
    for _, way in ipairs({ "line", "xy", "yx" }) do if clear(way) then return way end end
    return nil
end
-- the halves at the glide's eased progress [k] on [way] (two legs: each half its own across, then its own up / down)
function NB.wayAt(a, b, k, way)
    if way == "xy" or way == "yx" then
        local k1, k2 = math.min(1, k * 2), math.max(0, k * 2 - 1)
        local kx, ky = (way == "xy") and k1 or k2, (way == "xy") and k2 or k1
        return { l = { x = a.l.x + (b.l.x - a.l.x) * kx, y = a.l.y + (b.l.y - a.l.y) * ky },
                 r = { x = a.r.x + (b.r.x - a.r.x) * kx, y = a.r.y + (b.r.y - a.r.y) * ky } }
    end
    return NB.lerpSpot(a, b, k)
end
-- [inp] without the placed spot (a shallow copy)
function NB.unplaced(inp)
    local o = {}
    for k, v in pairs(inp) do o[k] = v end
    o.placed = nil
    return o
end
-- the Wings' boxes where they stand now (T.cur at [old]'s scale) on the HUD block or a row of ours in [inp]
function NB.curHits(old, inp)
    local T = NB.top
    local c = T.cur
    if not (c and old and old.s) then return false end
    local hw, hh, ax, ay = NB.halfBox()
    local s = old.s * (T.m or 1)
    local boxes = { { x = c.l.x - ax * s, y = c.l.y - ay * s, w = hw * s, h = hh * s },
                    { x = c.r.x - (hw - ax) * s, y = c.r.y - ay * s, w = hw * s, h = hh * s } }
    for _, o in ipairs(inp.ours or {}) do
        if o.id == "hud" or o.id == "partyhud" or o.id == "hudnow" then
            for _, b in ipairs(boxes) do if NB.overlaps(b, o, 0) then return true end end
        end
    end
    return false
end
-- nbar17 THE NEXT TEST TELLS THE CAUSES APART: one read-only "cap" line (probe "wings") per Party-mode Top fight, once the block has
-- landed - the case, form, k, a placed piece, the shift asked / applied by Trail / drawn by Hub, the block, the two halves, the solves,
-- the last error; plain numbers only (our own frames' rects), sent with the add-on's usual sink
local function rs(r) return r and string.format("%.0f,%.0f,%.0f,%.0f", r.x or 0, r.y or 0, r.w or 0, r.h or 0) or "-" end
function NB.wingsProbe(inp)
    local T = NB.top
    local sp = T.spot
    if not (T.centre and sp and not T.transit and not T.probed) then return end
    T.probed = true
    local uf, prd = rawget(WC, "uf"), rawget(WC, "prd")
    local pf = type(uf) == "table" and rawget(uf, "pf") or nil
    local pg = type(pf) == "table" and rawget(pf, "g") or nil
    local rr = sp.rects or {}
    WC.emit({ type = "cap", probe = "wings", v = NB.V, case = tostring(sp.case), form = sp.form, k = sp.k, placed = inp.placed ~= nil,
              cdx = T.cdx, want = T.cdxWant, pcx = type(prd) == "table" and num(rawget(prd, "cx")) or nil,
              rcx = type(pg) == "table" and num(rawget(pg, "cx")) or nil, block = rs(inp.hud), l = rs(rr[1]), r = rs(rr[2]), n = T.n,
              err = T.err })
end

-- ---------------------------------------------------------------- the switch, the motion, the frames
-- nbar23 EDIT HOME'S TOP-SCREEN PREVIEW (the user on test 1530, 2026-11-25: "When choosing the top screen options in combat it should
-- also display the top screen ui so that its easy to visualize. Likewise the party mode should show a full party on the top screen"):
-- PadMap m198's preview (Book b85's page-3 codes 32-39, the picks being edited in the app's Edit Home - never the saved flags) stands in
-- for the saved flags and the fight's switch while it lasts: its Wings word for ctop and the switch (the Wings up as a Top fight lays
-- them, no fight), its cast bar and swing words for ctcb / ctsw, its party word for Party mode (the Party layer, the centred block -
-- Hub hub79 draws four placeholder rows, Trail prd25 lays the HUD as Party mode does), and our top bar shows a sample cast (NB.PV_CAST,
-- the swing line at NB.PV_SWING) so its place reads. OUT OF COMBAT ONLY: nil in the lockdown or with the player in combat (PadMap drops
-- it then too), so a fight shows only itself - from its first frame. The same plain frames as ever (Show / Hide / SetPoint / SetAlpha);
-- nothing secure, no binding, nothing saved.
NB.PV_CAST, NB.PV_SWING, NB.PV_LEFT = 0.62, 0.45, 1.2
function NB.pv()
    if S(InCombatLockdown) == true or S(UnitAffectingCombat, "player") == true then return nil end
    local pm = rawget(WC, "padMap")
    local fn = type(pm) == "table" and pm.preview or nil
    if type(fn) ~= "function" then return nil end
    local ok, v = pcall(fn)
    if ok and type(v) == "table" then return v end
    return nil
end
function NB.topFlag()
    local pv = NB.pv()
    if pv then return pv.wings == true end                              -- nbar23: the preview's Wings word
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.combatTopOn) == "function" then
        local ok, v = pcall(pm.combatTopOn)
        return ok and v == true
    end
    return false
end
-- nbar13 THE CAST BAR IN A TOP-SCREEN FIGHT (the user's ruling 2026-11-23: "When the controller moves to the top, the cast bar should
-- still show across the top of the bottom screen. We can add a setting ... to have the cast bar be on the top or the bottom. If its on
-- the top we should really just turn back on the cast bar for the top screen dynamically ... Same thing with the swing timer"): PadMap
-- m187's per-character flag (combatCastTopOn, the app's "Cast bar in fights"), read with ctop every FLAG_S. Bottom screen (the default,
-- flag off): the Wings draw NO swing lines - the app's strip across the top of the bottom screen carries the cast bar and the swing
-- timer, so neither shows in both places. Top screen (flag on): nbar13-17 kept the Wings' swing lines and told Hub hub76 to show the
-- game's OWN casting bar for the fight. nbar18 (the user's reversal 2026-11-24): Top screen is OUR OWN bar above the HUD with the swing
-- line(s) over it ("nbar18 THE TOP CAST BAR" below); the game's casting bar is never shown again (no WC.hubCastFight), the Wings draw no
-- swing line on either choice (one place), and nbar14's gate on the game's own swing timer (PadMap m188's gameSwingOn) is gone - the
-- swing now goes where the cast bar goes, whatever the game's own swing timer option says; the game's swing timer is never touched.
-- nbar13: "Cast bar in fights: Top screen" for this character (PadMap m187; an older PadMap: off = the bottom screen's strip)
function NB.castTopFlag()
    local pv = NB.pv()
    if pv then return pv.cast == true end                               -- nbar23
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.combatCastTopOn) == "function" then
        local ok, v = pcall(pm.combatCastTopOn)
        return ok and v == true
    end
    return false
end
-- nbar18: the app's Swing timer for our top bar (PadMap m190 combatCastSwingOn: the app's Settings > Home "Swing timer", sent with the
-- cast bar's flag; an older PadMap without it: on, the swing's default)
function NB.castSwingFlag()
    local pv = NB.pv()
    if pv then return pv.swing == true end                              -- nbar23
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.combatCastSwingOn) == "function" then
        local ok, v = pcall(pm.combatCastSwingOn)
        return not (ok and v == false)
    end
    return true
end
-- the router's own fight switch (the fight or an attack / auto-repeat armed, not given back by B), else the fight itself
-- nbar11: Party mode on - the bottom band keeps the controls (ruling R0: no takeover in Party mode), so the Wings stay off: the bar is
-- never in both places. nbar11 review: the SAME rule the app reads off the party document (PartyModel.onLive = on && (aside == null ||
-- fight)), from PadMap's own export (WC.padMap.party.live: PM.on() and (R.aside == nil or fighting())) - no raid exclusion (Trail's
-- P.partyModeOn drops raids for the HUD's lift; the app never did, so in a raid the Wings showed while the band stayed below), and an
-- out-of-combat aside counts as off on both sides. An older PadMap without `live`: its plain on()
function NB.partyOn()
    local pv = NB.pv()
    if pv then return pv.party == true end                              -- nbar23: Party mode's preview (Party mode's lay, solo or not)
    return NB.partyReal()
end
-- nbar24 (the 1532 audit): Party mode as it really is, whatever Edit Home's preview lays - the hold badges read it too (an In combat
-- preview while Party mode is on must not bring hold badges back: Party mode never fires a hold)
function NB.partyReal()
    local pm = rawget(WC, "padMap")
    local p = type(pm) == "table" and pm.party or nil
    if type(p) ~= "table" then return false end
    local fn = (type(p.live) == "function" and p.live) or (type(p.on) == "function" and p.on) or nil
    if not fn then return false end
    local ok, v = pcall(fn)
    return ok and v == true
end
-- nbar12 (the user's ruling C, 11-22: "It should stay at the top in party mode"): Party mode on -> the fight alone (the lockdown or the
-- player in combat): the Wings carry the Party layer up top while the app's band slides away on the same fight word (TopCombatBar.
-- partyTop); out of a fight nothing (no takeover in Party mode: an attack armed before the pull keeps the band below, so no Wings)
function NB.topSwitch(party)
    local pv = NB.pv()
    if pv then return pv.wings == true end                              -- nbar23: the preview lays the Wings with no fight
    if party == nil then party = NB.partyOn() end
    if party then return S(InCombatLockdown) == true or S(UnitAffectingCombat, "player") == true end
    -- nbar14 THE B RULE (the user, 11-23: "our combat ruls where we press B and it grows back downwards"): the router's own switch in
    -- AND out of a fight - PadMap m188's fightSw (the fight or an attack / auto-repeat armed, nothing given back by B over every router
    -- button); nbar8's in-fight override (the Wings kept to the fight's end whatever B gave back) is gone
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.fightSw) == "function" then
        local ok, g = pcall(pm.fightSw)
        if ok and (g == true or g == false) then return g end
    end
    if type(WC.tgGrown) == "function" then
        local ok, g = pcall(WC.tgGrown)
        if ok and (g == true or g == false) then return g end
    end
    -- nbar11 review: the router's Y not bound (tgGrown nil): the same armed attack the app's grow follows (hudS.aa / hudS.ar, this
    -- file's autoAttack / autoRepeat), so an attack armed before the pull shows the Wings as the band slides away
    if autoAttack == true or autoRepeat == true then return true end
    return S(InCombatLockdown) == true or S(UnitAffectingCombat, "player") == true
end
-- nbar14 PARTY MODE CENTRED: the horizontal shift (1080-line px, + = right) Trail prd22 gives its HUD block (and Hub's rows with it) for
-- Party mode's Top-screen fight; 0 otherwise. Worked out by NB.topOurs from the block's own rects (no game frame read); nbar15: with our
-- HUD bars off, from Hub's rows and tab alone
function NB.centreDx()
    local T = NB.top
    if T.centre == true and type(T.cdx) == "number" then return T.cdx end
    return 0
end
function NB.chatUp()
    local ct = rawget(WC, "chatTop")
    return type(ct) == "table" and NB.pieceOn(ct.lay)
end
function NB.lerpSpot(a, b, k)
    return { l = { x = a.l.x + (b.l.x - a.l.x) * k, y = a.l.y + (b.l.y - a.l.y) * k },
             r = { x = a.r.x + (b.r.x - a.r.x) * k, y = a.r.y + (b.r.y - a.r.y) * k } }
end
-- the joined bar where it stands out of a fight (the Nintendo bar's spot); [s0] its px per unit (nbar14: the stock bar's size, the
-- glide easing it to the Wings'), else the fight's
function NB.joinedNow(sp, s0)
    local bx, by = NB.lay.base()
    local L = WC.lay
    local e = (type(L) == "table" and type(L.get) == "function") and L.get("nbar") or nil
    local cx, cy = bx + ((e and num(e.dx)) or 0), by + ((e and num(e.dy)) or 0)
    local dx = NB.DX * (s0 or sp.s or 1)
    return { l = { x = cx - dx, y = cy }, r = { x = cx + dx, y = cy } }
end
-- the chips and the swing lines (built with the bar, out of combat)
function NB.topParts(f)
    local T = NB.TOP
    f.chip, f.sw = {}, {}
    for i, w in ipairs({ "ZL", "ZR" }) do
        local c = CreateFrame("Frame", nil, f)
        pcall(c.EnableMouse, c, false)
        c:SetSize(T.CHIP_W, T.CHIP_H)
        c.key = (i == 1) and "zl" or "zr"
        -- nbar11: the trigger glyph (the band's UiKit.triggerChip look): dim at rest, lit over a soft gold disc while held; the old dark
        -- chip with its word only where the client refuses the glyph
        -- nbar17: the held glow is the band's soft round disc (our wings_glow, the game's gold); the glyph SQUARE, centred (the band's
        -- 51.5 px), never SetAllPoints into the chip's box
        c.disc = c:CreateTexture(nil, "BACKGROUND")
        c.disc:SetPoint("CENTER", c, "CENTER", 0, 0)
        c.disc:SetSize(T.CHIP_GLOW, T.CHIP_GLOW)
        if NB.mediaOn(c.disc, "wings_glow") then pcall(c.disc.SetVertexColor, c.disc, 1, 0.82, 0, 1)
        else
            c.disc:SetSize(T.CHIP_H + 8, T.CHIP_H + 8)
            c.dmask = NB.maskFor(c, c.disc, true)
            if c.dmask then pcall(c.disc.AddMaskTexture, c.disc, c.dmask) end
            pcall(c.disc.SetColorTexture, c.disc, 1, 0.78, 0.3, 0.38)
        end
        c.disc:Hide()
        c.bg = c:CreateTexture(nil, "BACKGROUND", nil, -1)
        c.bg:SetAllPoints(c)
        pcall(c.bg.SetColorTexture, c.bg, 0.08, 0.07, 0.05, 0.8)
        c.g = c:CreateTexture(nil, "ARTWORK")
        c.g:SetPoint("CENTER", c, "CENTER", 0, 0)
        c.g:SetSize(T.CHIP_G, T.CHIP_G)
        c.word = c:CreateFontString(nil, "OVERLAY", "GameFontNormalSmall")
        c.word:SetPoint("CENTER", c, "CENTER", 0, 0)
        c.word:SetText(w)
        c.gset = WC.padGlyphSet()                                       -- nbar59: the set it was drawn in
        c.gatlas = NB.firstAtlas(c.g, NB.chipGlyphs(c.key, false, c.gset))
        c.gOn = c.gatlas ~= nil
        if c.gOn then c.bg:Hide(); c.word:Hide(); c.g:Show(); pcall(c.g.SetAlpha, c.g, 0.55) else c.g:Hide() end
        c:Hide()
        f.chip[i] = c
    end
    -- nbar12 THE L / R PLATES (ruling A: "like the bottom band's L/R corner plates (with ZL/ZR under them)"): one per half at its outer
    -- top - the game's shoulder plate, its -pressed overlay while held, the targeting picture, the bumper glyph; refused: a dark plate
    -- with "L" / "R", gold while held. Under the chip: Party mode's chord row (three round icons, masked like the faces)
    f.plate, f.chord = {}, {}
    for i = 1, 2 do
        local p = CreateFrame("Frame", nil, f)
        pcall(p.EnableMouse, p, false)
        p:SetSize(T.PLATE_W, T.PLATE_H)
        p.side = (i == 1) and "left" or "right"
        -- nbar17: the band's own plate (our texture of its path: the frame's 39 x 31 shape exactly, so SetAllPoints keeps its aspect)
        p.bg = p:CreateTexture(nil, "BACKGROUND")
        p.bg:SetAllPoints(p)
        p.bgOn = NB.mediaOn(p.bg, "wings_plate", NB.plateTc(i))
        if not p.bgOn then pcall(p.bg.SetColorTexture, p.bg, 0.08, 0.07, 0.05, 0.8) end
        p.held = p:CreateTexture(nil, "BORDER")
        p.held:SetAllPoints(p)
        p.heldOn = p.bgOn and NB.mediaOn(p.held, "wings_plate_held", NB.plateTc(i))
        p.held:Hide()
        -- the reticle: the band's vector reticle (our texture, square), raised one plate unit as the band's (0, -1)
        p.icon = p:CreateTexture(nil, "ARTWORK")
        p.icon:SetPoint("CENTER", p, "CENTER", 0, T.PLATE_RET_DY)
        p.icon:SetSize(T.PLATE_RET, T.PLATE_RET)
        p.icon:Hide()
        p.glyph = p:CreateTexture(nil, "OVERLAY")
        p.glyph:SetSize(T.PLATE_GLYPH, T.PLATE_GLYPH)
        p.glyph:SetPoint("CENTER", p, "CENTER", (i == 1) and T.PLATE_GX or -T.PLATE_GX, T.PLATE_GY)     -- the inner bottom corner
        p.glyph:Hide()
        p.word = p:CreateFontString(nil, "OVERLAY", "GameFontNormalSmall")
        p.word:SetPoint("CENTER", p.glyph, "CENTER", 0, 0)
        p.word:SetText("")
        p:Hide()
        f.plate[i] = p
        f.chord[i] = {}
        for j = 1, 3 do
            local t = f:CreateTexture(nil, "ARTWORK")
            t:SetSize(T.CHORD, T.CHORD)
            local m = NB.maskFor(f, t, true)
            if m then pcall(t.AddMaskTexture, t, m) else pcall(t.SetTexCoord, t, 0.08, 0.92, 0.08, 0.92) end
            t:Hide()
            f.chord[i][j] = t
        end
    end
    local dw = 2 * T.OFF_X + NB.B                                     -- nbar14: the flattened diamond's width
    for i = 1, 2 do
        local b = CreateFrame("Frame", nil, f)
        pcall(b.EnableMouse, b, false)
        b:SetSize(dw, T.SW_H)
        b.w = dw
        b.bg = b:CreateTexture(nil, "BACKGROUND")
        b.bg:SetAllPoints(b)
        pcall(b.bg.SetColorTexture, b.bg, 0, 0, 0, 0.6)
        b.fill = b:CreateTexture(nil, "ARTWORK")
        b.fill:SetPoint("TOPLEFT", b, "TOPLEFT", 0, 0)
        b.fill:SetPoint("BOTTOMLEFT", b, "BOTTOMLEFT", 0, 0)
        b.fill:SetWidth(1)
        pcall(b.fill.SetColorTexture, b.fill, 0.95, 0.78, 0.2, 1)
        b:Hide()
        f.sw[i] = b
    end
end
-- the chips and the swing lines at the halves' places (offsets in the bar's units)
function NB.topDeco()
    local f, T = NB.f, NB.TOP
    if not (f and f.chip) then return end
    -- nbar14: the diamond's spacing now (the Wings' flattened one; the glide's eased one)
    local d2 = (NB.oy or T.OFF_Y) + NB.B / 2
    -- nbar12: the outer column - the plate at the top, the chip under it, the chord row under that (NB.outerGeo)
    local g = NB.outerGeo(NB.ox, NB.oy)
    for i = 1, 2 do
        local sgn = (i == 1) and -1 or 1
        local x, y = NB.hx[i] + sgn * g.x, NB.hy[i]
        pcall(f.chip[i].ClearAllPoints, f.chip[i]); f.chip[i]:SetPoint("CENTER", f, "CENTER", x, y + g.chipY)
        local p = f.plate and f.plate[i]
        if p then pcall(p.ClearAllPoints, p); p:SetPoint("CENTER", f, "CENTER", x, y + g.plateY) end
        for j = 1, 3 do
            local t = f.chord and f.chord[i] and f.chord[i][j]
            if t then pcall(t.ClearAllPoints, t); t:SetPoint("CENTER", f, "CENTER", x + (j - 2) * g.chordDX, y + g.chordY) end
        end
    end
    for i = 1, 2 do
        local b = f.sw[i]
        pcall(b.ClearAllPoints, b)
        b:SetPoint("TOP", f, "CENTER", NB.hx[2], NB.hy[2] - d2 - T.SW_GAP - (i - 1) * (T.SW_H + T.SW_SEP))
    end
end
-- the held layer on the chips (set 2 ZL, 3 ZR, 4 both)
function NB.topChips(set)
    local f = NB.f
    if not (f and f.chip) then return end
    local lit = { set == 2 or set == 4, set == 3 or set == 4 }
    local gs = WC.padGlyphSet()
    for i = 1, 2 do
        local c = f.chip[i]
        local was = c.lit
        local anew = c.gset ~= gs                                       -- nbar59: another glyph set chosen: drawn again at once
        c.gset = gs
        c.lit = lit[i]
        if lit[i] then c.word:SetTextColor(1, 0.82, 0) else c.word:SetTextColor(0.75, 0.75, 0.75) end
        if c.gOn and (anew or was ~= c.lit) then
            -- nbar17: the band's glyph lit in place (full alpha over the glow; the Gamepad_*_64 set has no pressed picture), the old
            -- switch-128x art its -pressed one
            c.gatlas = NB.firstAtlas(c.g, NB.chipGlyphs(c.key, c.lit)) or c.gatlas
            pcall(c.g.SetAlpha, c.g, c.lit and 1 or 0.55)
            if c.lit then c.disc:Show() else c.disc:Hide() end
        end
    end
end
-- nbar12 THE PLATES' PICTURES (the band's drawPlate, Blizzard's SetShoulderIcons): the shoulder layer the held bumpers open - both =
-- shortcuts, LB = friendly, RB = hostile (the other way round with GamepadSwapTargetModifiers) - and its pair, swapped too; a trigger
-- held: the base pair (the triggers' layers win the bar). Pure. -> the left plate's picture, the right one's
function NB.plateKinds(lb, rb, swap, trig)
    local layer = "n"
    if not trig then
        if lb and rb then layer = "sc"
        elseif lb then layer = swap and "ho" or "fr"
        elseif rb then layer = swap and "fr" or "ho" end
    end
    local l, r = "friendly", "hostile"
    if layer == "fr" then l, r = "friendly", "shortcuts"
    elseif layer == "ho" then l, r = "shortcuts", "hostile"
    elseif layer == "sc" then l, r = "shortcuts", "shortcuts" end
    if swap then l, r = r, l end
    return l, r
end
NB.PLATE_ICON = { friendly = "gamepad-targeting-friendly", hostile = "gamepad-targeting-hostile", shortcuts = "gamepad-targeting-shortcuts" }
-- the bumper's glyph by the glyph set (nbar59): the Switch shoulder letters, the xbox bumpers, PlayStation's L1 / R1; [pressed] the held look
function NB.plateGlyph(i, pressed, set)
    set = set or WC.padGlyphSet()
    if set == "shp" then return "gamepad-ps-trigger" .. ((i == 1) and "l1" or "r1") .. (pressed and "-down" or "-normal") end
    if set == "ltr" then return "gamepad-xbox1-trigger-" .. ((i == 1) and "lb" or "rb") .. (pressed and "-down" or "-normal") end
    return "gamepad-switch-128x-shoulder-" .. ((i == 1) and "l" or "r") .. (pressed and "-pressed" or "-normal")
end
-- the plates now: [sh] the held bumpers ({ l, r }; nil = none: a window owns the pad), [trig] a trigger held. SetAtlas only on a change
function NB.topPlates(sh, trig)
    local f = NB.f
    if not (f and f.plate) then return end
    sh = sh or {}
    local kl, kr = NB.plateKinds(sh.l == true, sh.r == true, NB.swapT == true, trig == true)
    local gs = WC.padGlyphSet()
    for i = 1, 2 do
        local p = f.plate[i]
        local held = (i == 1 and sh.l == true) or (i == 2 and sh.r == true)
        local kind = (i == 1) and kl or kr
        local key = kind .. (held and "+" or "-") .. gs
        if p.key ~= key then
            p.key, p.kind, p.down = key, kind, held
            -- nbar17: the band's vector reticle (our texture), else the game's targeting picture at its own 50 x 45
            p.iconOn = NB.mediaOn(p.icon, NB.TOP.RET_TEX[kind] or "wings_ret_friendly")
            if not p.iconOn then
                p.iconOn = NB.atlasOn(p.icon, NB.PLATE_ICON[kind])
                if p.iconOn then p.icon:SetSize(50 * NB.TOP.PLATE_W / 62, 45 * NB.TOP.PLATE_W / 62) end
            end
            if p.iconOn then p.icon:Show() else p.icon:Hide() end                -- (refused: the plate and its glyph alone)
            if p.heldOn then
                if held then p.held:Show() else p.held:Hide() end
            elseif not p.bgOn then
                if held then pcall(p.bg.SetColorTexture, p.bg, 0.45, 0.34, 0.08, 0.9) else pcall(p.bg.SetColorTexture, p.bg, 0.08, 0.07, 0.05, 0.8) end
            end
            local g = NB.firstAtlas(p.glyph, NB.plateGlyphs(i, held, gs))        -- nbar17: the band's glyph first
            p.gatlas = g
            if g then p.glyph:Show(); p.word:SetText("") else p.glyph:Hide(); p.word:SetText((i == 1) and "L" or "R") end
            if held then p.word:SetTextColor(1, 0.82, 0) else p.word:SetTextColor(0.85, 0.85, 0.85) end
        end
    end
end

-- nbar12 THE PARTY LAYER'S CONTEXT (reads only, in fights too): the cfg PadMap SENT last (m185 cfgLast - never cfg() / PM.resolve in a
-- fight: that walks the spellbook), the entries in pick order (you, your pet while out, party1..4), the pick, its unit, dead (a plain
-- true only; anything else = alive), its range (PadMap's rng: true / false / nil), the moves. nil = no PadMap party export
function NB.partyCtx()
    local pm = rawget(WC, "padMap")
    local p = type(pm) == "table" and pm.party or nil
    if type(p) ~= "table" then return nil end
    local function call(fn, ...)
        if type(fn) ~= "function" then return nil end
        local ok, v = pcall(fn, ...)
        if ok then return v end
        return nil
    end
    local cfg = call(p.cfgLast)
    local units = call(p.units)
    if type(units) ~= "table" or #units == 0 then units = { "player" } end
    local bx = call(p.box)
    local n = #units
    local box = math.floor(num(type(bx) == "table" and bx.box or nil) or 1)
    box = math.max(1, math.min(n, box))
    local u = units[box]
    local dead = type(u) == "string" and S(UnitIsDeadOrGhost, u) == true or false
    local rng = nil
    if type(u) == "string" then rng = call(p.rng, u) end
    if rng ~= true and rng ~= false then rng = nil end                  -- (only a plain answer counts)
    return { cfg = type(cfg) == "table" and cfg or nil, units = units, n = n, box = box, u = u, pet = units[2] == "pet", dead = dead,
             rng = rng, nav = p.nav }
end
-- the pick's move [dir] ("left" / "up" / "right" / "down") goes somewhere (PadMap's nav, the PARTYPAD snippet's own body)
local function partyMoves(ctx, dir)
    if type(ctx.nav) ~= "function" then return false end
    local ok, nb = pcall(ctx.nav, ctx.n, ctx.box, dir, ctx.pet)
    return ok and type(nb) == "number" and nb ~= ctx.box
end
NB.PARTY_DIR = { "left", "up", "right", "down" }
NB.PARTY_FACE = { [5] = "x", [6] = "y", [7] = "b", [8] = "a" }
NB.PARTY_PRE = { "", "zl", "zr", "" }
-- a party spell's lit / dim on the picked member (PartyStrip.lit): not learned dim; dead: only a res lit; alive: a res dim
function NB.partyLit(sp, dead)
    if type(sp) ~= "table" or sp.k == false then return false end
    if dead then return sp.res == true end
    return sp.res ~= true
end
-- WHAT POSITION [p] SHOWS IN PARTY MODE on layer [set] (1 none, 2 ZL, 3 ZR, 4 both) for [ctx] (NB.partyCtx) - PartyStrip.face /
-- arrows. Pure. -> an entry: "icon" (the arrows: rot / alpha / noBadge; Target), "spell" (id, icon, dim), "empty", or "fixed" (the
-- game's own button there: B's Back, Y's Inspect with no cfg)
function NB.partyPic(p, set, ctx)
    if p <= 4 then
        local dir = NB.PARTY_DIR[p]
        local moves = partyMoves(ctx, dir)
        local icon = (dir == "left") and "atlas:common-icon-backarrow" or "atlas:common-icon-forwardarrow"
        local rot = (dir == "up" and math.pi / 2) or (dir == "down" and -math.pi / 2) or 0
        return { kind = "icon", icon = icon, rot = rot, alpha = moves and 1 or 0.28, noBadge = true, dir = dir, lit = moves }
    end
    local face = NB.PARTY_FACE[p]
    -- nbar50 (PadMap m232): B's own binding on the base layer (a tap casts it on the pick; its hold turns Party mode off), else Back
    if face == "b" then
        local b = type(ctx.cfg) == "table" and ctx.cfg.b or nil
        if set == 1 and type(b) == "table" and b.id ~= nil then return { kind = "spell", id = num(b.id), icon = b.i, dim = not NB.partyLit(b, ctx.dead) } end
        return { kind = "fixed" }                                           -- Back, on every layer
    end
    if set == 4 then return { kind = "empty" } end                          -- both triggers: nothing
    local cfg = ctx.cfg
    if cfg == nil then
        if face == "y" and set == 1 then return { kind = "fixed" } end    -- the game's own Y
        return { kind = "empty" }
    end
    local function spell(sp)
        if type(sp) ~= "table" or sp.id == nil then return { kind = "empty" } end
        return { kind = "spell", id = num(sp.id), icon = sp.i, dim = not NB.partyLit(sp, ctx.dead), res = sp.res == true }
    end
    if face == "y" and set == 1 then
        -- in a fight (the Wings show in Party mode only then): the In combat spell, else Smart Y's pick for the picked member, else Target
        if type(cfg.yc) == "table" and cfg.yc.id ~= nil then return { kind = "spell", id = num(cfg.yc.id), icon = cfg.yc.i, dim = false } end
        local sy = type(cfg.sy) == "table" and cfg.sy or nil
        local pick = (sy and sy.on == true and type(sy.pick) == "table" and type(ctx.u) == "string") and sy.pick[ctx.u] or nil
        if type(pick) == "table" and pick.id ~= nil then return { kind = "spell", id = num(pick.id), icon = pick.i, dim = false, smart = true } end
        return { kind = "icon", icon = "atlas:gamepad-targeting-friendly", target = true }
    end
    local slots = type(cfg.slots) == "table" and cfg.slots or {}
    return spell(slots[NB.PARTY_PRE[set] .. face])
end
-- the ZL / ZR chord rows: in Party mode the trigger's three party spells (zla / zlx / zly, zra / zrx / zry; an Empty place not drawn),
-- not learned at the band's 130 / 255; out of Party mode hidden
function NB.topChords(ctx)
    local f = NB.f
    if not (f and f.chord) then return end
    local slots = (ctx and type(ctx.cfg) == "table" and type(ctx.cfg.slots) == "table") and ctx.cfg.slots or nil
    for i = 1, 2 do
        local pre = (i == 1) and "zl" or "zr"
        for j, face in ipairs({ "a", "x", "y" }) do
            local t = f.chord[i][j]
            local sp = slots and slots[pre .. face] or nil
            if NB.top.shown and type(sp) == "table" and sp.i ~= nil and NB.paint(t, sp.i) then
                pcall(t.SetAlpha, t, (sp.k == false) and (130 / 255) or 1)
                t:Show()
            else
                t:Hide()
            end
        end
    end
end
-- the split swing lines under the faces (WC.swingDoc: plain numbers of our own; a line shows while its swing runs)
-- (before nbar18:) nbar13: only with "Cast bar in fights: Top screen" (the default Bottom screen: the app's strip carries the swing timer). nbar14: and
-- only while the game's own swing timer is on (off: the app's strip keeps the swing on the bottom screen - one place)
-- nbar18: the Wings' own swing lines never show now - the swing goes where the cast bar goes (Bottom screen: the app's strip; Top
-- screen: over our top cast bar, NB.cbSwing). The frames stay built (the half box keeps their room: no geometry change)
function NB.topSwing()
    local f = NB.f
    if not (f and f.sw) then return end
    for i = 1, 2 do if f.sw[i] and (f.sw[i].k ~= nil or f.sw[i]:IsShown()) then f.sw[i].k = nil; f.sw[i]:Hide() end end
end
-- the halves at [at] (two centres, px): the frame at their middle, each half's buttons round its own centre. nbar14 [m]: this frame's
-- scale over the spot's (the slide easing a shrunk spot from k 1, the glide from the Nintendo bar's size; 1 = the spot's)
function NB.topPlace(at, sp, m)
    local f, T = NB.f, NB.top
    m = m or 1
    local s, fsc, kk, H = sp.s and sp.s * m, sp.fsc and sp.fsc * m, sp.kk, sp.H
    if not (f and s and s > 0 and fsc and fsc > 0 and kk and kk > 0) then return end
    local mx, my = (at.l.x + at.r.x) / 2, (at.l.y + at.r.y) / 2
    local key = string.format("%.1f %.1f %.1f %.1f %.4f %.2f %.2f", at.l.x, at.l.y, at.r.x, at.r.y, fsc, NB.ox or 0, NB.oy or 0)
    if key == T.key then return end
    T.key = key
    pcall(f.SetScale, f, fsc)
    pcall(f.ClearAllPoints, f)
    f:SetPoint("CENTER", UIParent, "BOTTOMLEFT", mx / kk / fsc, ((H or 1080) - my) / kk / fsc)
    NB.hx = { (at.l.x - mx) / s, (at.r.x - mx) / s }
    NB.hy = { -(at.l.y - my) / s, -(at.r.y - my) / s }
    local lay = NB.layout()
    for p = 1, 8 do if f.btn[p] then NB.anchor(f.btn[p], lay) end end
    NB.topDeco()
    NB.at = "top:" .. tostring(sp.case)
end
-- the wings start showing / are gone
function NB.topShow()
    local f = NB.f
    for i = 1, 2 do f.chip[i]:Show(); if f.plate then f.plate[i]:Show(); f.plate[i].key = nil end end       -- nbar12: the plates too
    f.layer:SetText("")
    f:Show()
    NB.set = 0
    pcall(NB.refresh)
end
function NB.topHide()
    local f, T = NB.f, NB.top
    T.shown, T.key, T.cur, T.from, T.mt = false, nil, nil, nil, 1
    NB.hx, NB.hy = { -NB.DX, NB.DX }, { 0, 0 }
    NB.ox, NB.oy = nil, nil                                             -- nbar14: the Nintendo bar's square diamond (NB.place: the editor's)
    for i = 1, 2 do
        f.chip[i]:Hide(); f.sw[i]:Hide()
        if f.plate then f.plate[i]:Hide(); for j = 1, 3 do f.chord[i][j]:Hide() end end                 -- nbar12
    end
    local lay = NB.layout()
    NB.party = nil
    for p = 1, 8 do
        local b = f.btn[p]
        if b then
            -- nbar12: out of the Wings no Party layer: the arrows' turn, alpha and the missing badge back to the bar's own
            if b.noBadge then b.noBadge = false; b.gkey = nil end
            if b.rot and b.rot ~= 0 then b.rot = 0; pcall(b.icon.SetRotation, b.icon, 0) end
            if b.ia and b.ia ~= 1 then b.ia = 1; pcall(b.icon.SetAlpha, b.icon, NB.iconAlpha(b)) end
            NB.anchor(b, lay)
        end
    end
    if NB.on or T.edit then
        NB.place()
        pcall(f.SetAlpha, f, 1)
        f:Show()
        NB.set = 0
        pcall(NB.refresh)
    else
        f:Hide()
    end
end
-- one frame of the motion: in / out, a re-fit's glide, the dip
-- nbar28 THE WINGS AT REST: [sp] (the fight spot) eased [rk] (0 fight .. 1 rest) toward its resting place - the same table while rk is
-- 0 or unchanged (the settled check compares it), the spot's other fields read through (setmetatable __index: the solver's case, k, lane)
function NB.restSpot(sp, rk)
    if not sp or not rk or rk <= 0 then return sp end
    local T, TT = NB.top, NB.TOP
    if T.rsp and T.rspOf == sp and T.rspK == rk then return T.rsp end
    local e = NB.ease(math.min(1, rk))
    local H = sp.H or 1080
    local px = H / 1080
    local s0 = sp.s or 1
    local sR = s0 * TT.REST_K
    local _, hh, _, up = NB.halfBox()
    local down = hh - up
    local floorY = H - TT.REST_FLOOR * px - down * sR
    local lxR, rxR = sp.l.x + TT.REST_IN * px, sp.r.x - TT.REST_IN * px
    local gap = 2 * NB.halfArt().inner * sR + TT.REST_SEP * px
    if rxR - lxR < gap then local c = (lxR + rxR) / 2; lxR, rxR = c - gap / 2, c + gap / 2 end
    local lyR = math.min(sp.l.y - TT.REST_UP * px, floorY)
    local ryR = math.min(sp.r.y - TT.REST_UP * px, floorY)
    local m = 1 + (TT.REST_K - 1) * e
    local r = setmetatable({ l = { x = sp.l.x + (lxR - sp.l.x) * e, y = sp.l.y + (lyR - sp.l.y) * e },
                             r = { x = sp.r.x + (rxR - sp.r.x) * e, y = sp.r.y + (ryR - sp.r.y) * e },
                             s = s0 * m, fsc = sp.fsc and sp.fsc * m or nil, rest = e }, { __index = sp })
    T.rsp, T.rspOf, T.rspK = r, sp, rk
    return r
end
-- nbar37 SINGLE SCREEN MODE'S LAYOUT EDITOR (PadMap m210): [sp] (the fight spot, or NB.restSpot's) with the app's Wings place laid
-- over it while single screen mode is on - Combat layout's values at the fight spot, Home layout's at rest, blended by sp.rest (each
-- half spread out, the pair lifted, the size scaled); the same table while nothing changed (the settled check compares it)
NB.WP = { SPREAD = 16, LIFT = 8, SCALE = 0.025, MID = 20 }
function NB.singlePlace(sp)
    if not sp then return sp end
    local pm = WC.padMap
    if type(pm) ~= "table" or type(pm.single) ~= "function" or type(pm.wingsPlace) ~= "function" or not pm.single() then return sp end
    local wp = pm.wingsPlace()
    if type(wp) ~= "table" then return sp end
    local W, T = NB.WP, NB.top
    local e = tonumber(sp.rest) or 0
    local a1, a2, a3 = (tonumber(wp[1]) or W.MID) - W.MID, (tonumber(wp[2]) or W.MID) - W.MID, (tonumber(wp[3]) or W.MID) - W.MID
    local b1, b2, b3 = (tonumber(wp[4]) or W.MID) - W.MID, (tonumber(wp[5]) or W.MID) - W.MID, (tonumber(wp[6]) or W.MID) - W.MID
    local spread = (b1 + (a1 - b1) * e) * W.SPREAD
    local lift = (b2 + (a2 - b2) * e) * W.LIFT
    local k = 1 + (b3 + (a3 - b3) * e) * W.SCALE
    if spread == 0 and lift == 0 and k == 1 then return sp end
    if T.wpOf == sp and T.wpS == spread and T.wpL == lift and T.wpK == k then return T.wpSp end
    local px = (sp.H or 1080) / 1080
    local r = setmetatable({ l = { x = sp.l.x - spread * px, y = sp.l.y - lift * px }, r = { x = sp.r.x + spread * px, y = sp.r.y - lift * px },
                             s = (sp.s or 1) * k, fsc = sp.fsc and sp.fsc * k or nil }, { __index = sp })
    T.wpOf, T.wpS, T.wpL, T.wpK, T.wpSp = sp, spread, lift, k, r
    return r
end
-- nbar40 THE WINGS' FADE (PadMap m215; the user, 2026-12-01: "When a menu opens the Wings fade out, not lift"): while one of the app's
-- menus is up over the game in single screen mode (WC.padMap.menuUp), our Wings fade to nothing over NB.MF.S s and come back the same
-- way when it goes - their place untouched (no lift). The fade's share T.mf (1 shown .. 0 gone) steps on the frame's own clock (a long gap
-- counts as one frame: no jump). Display only (SetAlpha on our own frame)
NB.MF = { S = 0.18, DT_MAX = 0.05 }
function NB.menuFadeStep()
    local T, pm = NB.top, WC.padMap
    local want = (type(pm) == "table" and type(pm.menuUp) == "function" and pm.menuUp() == true) and 0 or 1
    local now = GetTime()
    local cur = T.mf or 1
    local dt = math.min(NB.MF.DT_MAX, math.max(0, now - (T.mfAt or now)))
    T.mfAt = now
    if cur ~= want then
        local step = dt / NB.MF.S
        if want < cur then cur = math.max(want, cur - step) else cur = math.min(want, cur + step) end
    end
    T.mf = cur
    return cur, want
end
function NB.topApply()
    local T, f = NB.top, NB.f
    if not f or not f.chip then return end
    if T.t <= 0 and T.dir == 0 then
        if T.shown then NB.topHide() end
        return
    end
    local sp = NB.singlePlace(NB.restSpot(T.spot, T.rk))                -- nbar28: the Wings at rest (single screen mode); nbar37: the app's place
    if not sp then return end
    -- nbar8: settled (in, no glide, nothing re-solved, the dip as it was): nothing to place this frame
    local dip = NB.chatUp()
    local mf, mw = NB.menuFadeStep()                                     -- nbar40: the Wings' fade under an app menu
    -- nbar45: the app's layer draws a sliding Wings (its lease held): ours alpha 0 (display-only frames: nothing else to do)
    local ah = (T.appOn and T.form == "slide" and not T.single) and 0 or 1
    if T.shown and T.done and T.t >= 1 and T.dir == 0 and T.mt >= 1 and T.key ~= nil and T.cur == sp and T.dipWas == dip
            and T.visWas == NB.vis and mf == mw and T.mfWas == mf and T.ahWas == ah then
        NB.topSwing()
        return
    end
    T.dipWas, T.visWas = dip, NB.vis
    if not T.shown then T.shown = true; NB.topShow() end
    local to = sp
    if T.mt < 1 and T.from then to = NB.wayAt(T.from, sp, NB.ease(T.mt), T.gway) end         -- nbar17: the glide's way
    T.cur = to
    local e = NB.ease(T.t)
    local from
    local m = 1                                                          -- nbar14: this frame's scale over the spot's
    local TT = NB.TOP
    NB.ox, NB.oy = TT.OFF_X, TT.OFF_Y                                    -- nbar14: the Wings' flattened diamond
    if T.form == "glide" then
        -- nbar14: from the Nintendo bar's own size and square diamond (the stock bar's) to the Wings' match size and shape
        local s0 = (NB.scale or 1) * (NB.lsc or 1) * (sp.kk or 1)
        from = NB.joinedNow(sp, s0)
        if sp.s and sp.s > 0 then m = (s0 + (sp.s - s0) * e) / sp.s end
        NB.ox, NB.oy = NB.OFF + (TT.OFF_X - NB.OFF) * e, NB.OFF + (TT.OFF_Y - NB.OFF) * e
    elseif T.form == "slide" then
        -- nbar11: from wholly below the top screen's bottom edge, straight up (in: IN_C; out: ease-in back down). nbar14: a spot solved
        -- under k 1 starts at k 1 (the band's size) and eases to its k on the slide's own progress; the drop at the k 1 size
        e = NB.slideK(T.t, T.sd or 1)
        local k = sp.k or 1
        local d = NB.slideDrop(to, (k < 1 and sp.s) and { s = sp.s / k, H = sp.H } or sp)
        from = { l = { x = to.l.x, y = to.l.y + d }, r = { x = to.r.x, y = to.r.y + d } }
        if k < 1 then m = (1 + (k - 1) * e) / k end
    else from = { l = { x = to.l.x, y = to.l.y + NB.TOP.RISE }, r = { x = to.r.x, y = to.r.y + NB.TOP.RISE } } end
    T.k, T.m = e, m
    NB.topPlace(NB.lerpSpot(from, to, e), sp, m)
    local a = (T.form == "fade") and e or 1
    if NB.chatUp() then a = a * NB.TOP.DIP end
    a = a * mf                                                           -- nbar40
    T.mfWas = mf
    a = a * ah                                                           -- nbar45
    T.ahWas = ah
    T.alpha = a
    pcall(f.SetAlpha, f, (NB.vis == false and 0 or 1) * a)
    T.done = T.t >= 1 and T.dir == 0 and T.mt >= 1                      -- nbar8: this frame laid the settled state itself
    NB.topSwing()
end
-- the top layout editor open (out of combat) with the flag on: the bar at its piece's spot, to be placed (Nintendo mode shows it anyway)
function NB.topEdit(flag, combat)
    local T, f, L = NB.top, NB.f, WC.lay
    local edit = flag and not NB.on and not combat and not T.shown and f ~= nil and type(L) == "table" and L.editing == true
    if edit == T.edit then return end
    T.edit = edit
    if edit then
        NB.place(); pcall(f.SetAlpha, f, 1); f:Show(); NB.set = 0; pcall(NB.refresh)
        -- nbar12: the plates at the halves' places (the joined bar), so the piece shows the Wings' size
        if f.plate then pcall(NB.topDeco); for i = 1, 2 do f.plate[i]:Show(); f.plate[i].key = nil end end
    elseif not NB.on and not T.shown and f then
        f:Hide()
    end
    if not edit and f and f.plate and not T.shown then for i = 1, 2 do f.plate[i]:Hide() end end
end
-- nbar12 (the review, 11-22): Party mode's move as it stands - Hub's rows (PF.at / want / room) and Trail's block (its room for them,
-- the lift, the pet's side, the aura row) - plain fields of our own tables (rawget, no frame read). -> true when one changed since the
-- last tick (never on the first read); no table made per tick
NB.MOVE_KEYS = { { "uf", "at" }, { "uf", "want" }, { "uf", "room" }, { "prd", "partyRoomPx" }, { "prd", "lift" }, { "prd", "petSide" },
                 { "prd", "auraUp" }, { "prd", "cx" } }                   -- nbar14: Trail's centring shift applied
function NB.topMoved()
    local T = NB.top
    local uf, prd = rawget(WC, "uf"), rawget(WC, "prd")
    local pf = type(uf) == "table" and type(rawget(uf, "pf")) == "table" and rawget(uf, "pf") or nil
    local first = T.mv == nil
    if first then T.mv = {} end
    local moved = false
    for i, k in ipairs(NB.MOVE_KEYS) do
        local t = (k[1] == "uf") and pf or (type(prd) == "table" and prd or nil)
        local v = t and rawget(t, k[2]) or nil
        if type(v) == "number" and not WC.isPlain(v) then v = nil end
        if T.mv[i] ~= v then T.mv[i] = v; moved = true end
    end
    -- nbar17: the block's other moves and sizes - the shift Hub's rows are DRAWN at (PF.g.cx: it lands at Hub's fade's bottom, not with
    -- Trail's), how many rows and cells it draws (a member joins / leaves), its fade turning, the pet strip coming out or going (the
    -- block widens beside the bars) - plain values of our own tables and frames, no table made
    local pg = pf and rawget(pf, "g") or nil
    local gx = type(pg) == "table" and rawget(pg, "cx") or nil
    local rows = pf and rawget(pf, "rows") or nil
    local fdir = pf and rawget(pf, "fdir") or nil
    local pl = type(prd) == "table" and rawget(prd, "petL") or nil
    local pet = false
    if type(pl) == "table" then local ok, v = pcall(pl.IsShown, pl); pet = ok and v == true end
    local cells = 0
    local fr = pf and rawget(pf, "frames") or nil
    if type(fr) == "table" then
        for i = 1, 4 do
            local f = fr[i]
            if type(f) == "table" then local ok, v = pcall(f.IsShown, f); if ok and v == true then cells = cells + 1 end end
        end
    end
    if type(gx) == "number" and not WC.isPlain(gx) then gx = nil end
    if type(rows) == "number" and not WC.isPlain(rows) then rows = nil end
    if T.mvG ~= gx or T.mvR ~= rows or T.mvF ~= fdir or T.mvP ~= pet or T.mvC ~= cells then
        if not first then moved = true end
        T.mvG, T.mvR, T.mvF, T.mvP, T.mvC = gx, rows, fdir, pet, cells
    end
    return moved and not first
end
-- the driver's tick (every frame): the solve's cadence, the switch, the motion
function NB.topTick(el)
    local T = NB.top
    el = el or 0
    -- nbar9: the flag (PadMap's ctop under the character key) read at the first tick, then every FLAG_S, never every frame (it
    -- changes only on a padtab code or a key that arrives late); with it off and nothing shown, fading or previewed: nothing more
    T.flagAcc = (T.flagAcc or 0) + el
    -- nbar23: the preview asked, changed or gone (a fight's first frame too): the flags read again THIS frame, the spot re-fitted
    local pv = NB.pv()
    local pvc = pv and pv.c or 0
    if pvc ~= (T.pvc or 0) then T.pvc, T.flag, T.dirty, T.inKey = pvc, nil, true, nil end
    if T.flag == nil or T.flagAcc >= NB.TOP.FLAG_S then
        T.flagAcc = 0; T.flag = NB.topFlag()
        local ct = T.flag and NB.castTopFlag() or false                  -- nbar13: the cast bar's screen, read with the flag
        if ct ~= (T.castTop == true) then T.dirty, T.inKey = true, nil end   -- nbar18: the bar's room in or out of the HUD block: re-fit
        T.castTop = ct
        T.castSw = NB.castSwingFlag()                                    -- nbar18: the app's Swing timer for the top bar
        T.single = NB.singleFlag()                                       -- nbar25: single screen mode (PadMap m199)
        local ao = NB.appWingsFlag()                                     -- nbar45: the app's top Wings (PadMap m224's lease)
        if ao ~= (T.appOn == true) then
            T.appOn, T.planKey = ao, nil
            if ao then pcall(NB.planSend, T.spot, true) end              -- the lease's first word: the spot at once
        end
    end
    local flag = T.flag
    if not flag and not T.want and not T.shown and not T.edit and T.dir == 0 and T.t <= 0 then
        if NB.cb and NB.cb.vis then pcall(NB.cbTick, el) end            -- nbar18: a bar still fading out goes on to its end
        return
    end
    T.solveAcc, T.gameAcc = T.solveAcc + el, T.gameAcc + el
    local combat = S(InCombatLockdown) == true
    -- nbar9: built in a fight too (a /reload or a login inside combat, the key arriving mid-fight): NB.build makes only plain frames,
    -- textures, fontstrings and the game's plain cooldown swipe, EnableMouse(false), anchored to UIParent - legal in combat
    if flag and not NB.built then pcall(NB.build) end
    -- nbar11: while the bar leaves (shown, the switch off) the spot stays as it was - it slides straight down from where it stands; the
    -- fresh solve (the fight's end marks the game's frames dirty) waits until it is gone
    -- nbar12: Party mode on / off (a Select press, in a fight too): re-fit against our frames (Hub's rows join the HUD block), the
    -- layer redrawn this tick, the focus glow's flash
    local party = NB.partyOn()
    if T.party ~= nil and party ~= T.party then
        T.dirty, T.inKey, NB.set = true, nil, 0
        NB.focusAt = SN(GetTime)
    end
    T.party = party
    -- nbar12 (the review, 11-22): the toggle comes first, the rows move later (Hub's 0.1 s step: the room under the HUD and Trail's
    -- block; the fade-out's end: the rows laid under the HUD at alpha 0, then faded in) - a re-fit on the tick each move shows
    if NB.topMoved() then T.dirty = true end
    local sw = NB.topSwitch(party)
    -- nbar28 THE WINGS AT REST: single screen mode (no preview) keeps them up out of the takeover, at their resting place
    local restOn = T.single == true and not NB.pv() and not sw
    local up = sw or restOn
    -- nbar14 PARTY MODE CENTRED: Party mode's Top-screen fight centres the HUD block (NB.centreDx) - a change re-fits this tick
    local centre = flag == true and party == true and sw == true and NB.built == true
    if centre ~= (T.centre == true) then
        T.centre, T.dirty, T.inKey = centre, true, nil
        if not centre then T.cdx, T.cdxWant, T.transit, T.probed = nil, nil, nil, nil end
    end
    local leaving = T.shown and not up
    if flag and NB.built and not leaving then
        -- the game's frames read again only out of combat, on their events or every SOLVE_S; ours on a change (a layout save, the
        -- editor's view) or every REFIT_S (in a fight: our frames only, the game's as frozen)
        if not combat and (T.gameDirty or T.gameAcc >= NB.TOP.SOLVE_S) then
            T.gameDirty, T.dirty, T.gameAcc, T.solveAcc = false, false, 0, 0
            NB.topSolve(true)
        elseif T.dirty or T.spot == nil or T.solveAcc >= NB.TOP.REFIT_S then
            T.dirty, T.solveAcc = false, 0
            NB.topSolve(false)
        end
    end
    local want = flag and NB.built and T.spot ~= nil and up
    T.takeover = want and sw                                              -- nbar28: the takeover alone (the cast bar's word)
    -- nbar28: the rest's ease (0 the fight spot .. 1 at rest); Wings not shown yet start where they will stand
    local rt = restOn and 1 or 0
    if not T.shown and T.t <= 0 then T.rk = rt
    elseif (T.rk or 0) ~= rt then
        local k = T.rk or 0
        if rt > k then T.rk = math.min(1, k + el / NB.TOP.REST_OUT_S) else T.rk = math.max(0, k - el / NB.TOP.REST_IN_S) end
    end
    if want ~= T.want then
        T.want = want
        local was = T.dir
        T.dir = want and 1 or -1
        if want then
            if not combat then NB.topSolve(true) end                       -- attack armed before the pull: the freshest spot
            if not T.shown then
                -- nbar11: the slide when the lane under both halves is clear, else the fade + rise; the glide in Nintendo mode
                T.form = NB.on and "glide" or ((T.spot and T.spot.lane) and "slide" or "fade"); T.mt, T.from = 1, nil
            end
            if T.form == "slide" and T.t <= 0 and not T.shown then
                -- the band's first frames go first: nbar17 an 80 ms hold (the channel's middle 65 ms and the animator's first frame), not
                -- counted down on the switch's own frame (its time ran before the switch)
                T.dir, T.hold, T.sd, T.holdNew = 0, NB.TOP.HOLD_IN, 1, true
            end
            if T.form == "slide" then T.plan = NB.inPlan(NB.spotDrop(T.spot)) end        -- nbar17: this slide's way up
        else
            T.hold = nil
            -- the way down: a settled slide whose lane closed since (a lifted HUD) leaves by the fade instead (no jump at t = 1)
            if T.form == "slide" and T.t >= 1 and was == 0 and not (T.spot and T.spot.lane) then T.form = "fade" end
        end
        -- a slide reversed mid-way goes on from where it is (the other curve's t at the same progress)
        if T.form == "slide" and T.dir ~= 0 and T.dir ~= (T.sd or 1) then
            local k = NB.slideK(T.t, T.sd or 1)
            T.sd = T.dir
            if T.t > 0 and T.t < 1 then T.t = NB.slideT(k, T.sd) end
        elseif T.dir ~= 0 then
            T.sd = T.dir
        end
    end
    local adv = el
    if T.hold then
        -- nbar17: the hold's end carries its leftover into the slide (the start no longer waits for the next whole frame: at 30 fps the
        -- first moving frame was 48 px)
        if T.holdNew then T.holdNew, adv = nil, 0
        else
            T.hold = T.hold - el
            if T.hold <= 0 then adv = -T.hold; T.hold, T.dir, T.sd = nil, 1, 1 else adv = 0 end
        end
    end
    if T.dir ~= 0 then
        -- nbar17: the slide's way up lasts its plan (~312 ms at the default drop); a fade / glide in IN_S; out OUT_S
        local dur = NB.TOP.OUT_S
        if T.dir > 0 then
            if T.form == "slide" then
                T.plan = T.plan or NB.inPlan(NB.spotDrop(T.spot))
                dur = T.plan.ms / 1000
            else dur = NB.TOP.IN_S end
        end
        T.t = T.t + T.dir * adv / dur
        if T.t >= 1 then T.t, T.dir = 1, 0 elseif T.t <= 0 then T.t, T.dir = 0, 0 end
    end
    if T.mt < 1 then T.mt = math.min(1, T.mt + el / (T.mtS or NB.TOP.IN_S)) end           -- nbar17: a block's move: its fade's time
    NB.topEdit(flag, combat)
    NB.topApply()
    local okC, errC = pcall(NB.cbTick, el)                               -- nbar18: our top cast bar, on the same switch
    if not okC then noteError(errC) end
end
---------------------------------------------------------------------------------------------------
-- nbar18 THE TOP CAST BAR (the user, 2026-11-24; see the file's head). WHEN: "Cast bar in fights: Top screen" (PadMap m187's
-- combatCastTopOn, read with ctop every FLAG_S) AND the Wings' switch on (NB.top.want: the takeover - the fight, or an attack armed
-- before it; B's give-back drops it, the next harmful press re-arms it; Party mode: its fights) - shown on the switch's FIRST frame
-- (a cast that starts the takeover is on the top screen at once, not after the Wings' 80 ms hold), out over OUT_S with the Wings. A
-- cast outside the takeover (disenchanting, opening, gathering, crafting, the Hearthstone, a mount) is never shown here: the bottom
-- screen's band has it, as ever (the app lays the band's line away only while the band is away: TopCombatBar.lineAt). Bottom screen
-- (the default): nothing here, the app's strip across the bottom screen's top carries the cast AND the swing.
-- WHAT: the player's own cast as noteCast keeps it (UNIT_SPELLCAST_* for "player" only - a pet's or a vehicle's never; read-only):
-- the game's casting bar at its own size (208 x 11 units at the UI scale, as PlayerCastingBarFrame), in its own art by atlas name
-- (UI-CastingBar-*: the Background, the standard fill growing, the channel fill draining, the uninterruptible fill, the Frame border,
-- the Pip spark on the fill's edge; the success's full bar with its glow in over 0.2 s, held 0.2 s then faded by 0.5 s; the
-- interrupted bar full with the game's INTERRUPTED / FAILED word, held 1 s, faded by 1.3 s - CastFx's times on the bottom), an atlas
-- the client refuses = the game's classic tint; the cast's display text UNDER the bar on the game's TextBox plate (no plate for a
-- blank one: "Opening - No Text"), the remaining time beside it only while the game's own player bar shows its cast time
-- (PlayerCastingBarFrame.showCastTimeSetting, a plain read of the game's field).
-- THE SWING (the user's pick "With the cast bar on top"): the swing line(s) just OVER the bar, as wide as it - the main hand's on top,
-- the off hand's thinner under it hugging the bar (the bottom strip's order), one hand: one line hugging the bar; the bottom band's
-- grey swing look (the standard fill desaturated). Over, not under: the name plate owns the room under the bar, and a line between the
-- plate and the HUD would read as the HUD's own; over it the cast, its name and its swing stay one block. Only with the app's Swing
-- timer on (PadMap m190 combatCastSwingOn) and only here - never the Wings' own lines, never both screens (one place).
-- WHERE: centred on the HUD block (our bars and what hangs on them; Party mode's rows with it; the rows alone with our bars off), its
-- bottom GAP px over the block's top (under it when no room is left above); no block: the game's own spot (centred, FLOOR over the
-- bottom). Its room is PART of the HUD block for the Wings' solver (NB.cbRoom: HUD_MARGIN off it, the joined bar above it, the Wings'
-- level still the block's own middle), from the first solve with the flag on - so nothing moves when a cast starts. Party mode's
-- centring: the bar glides to the centred block over GLIDE_S (the HUD's fade out + in) while the Wings keep clear of it where it stands
-- too ("hudnow"). COMBAT LEGALITY: plain frames, textures and font strings of our own (no template, never the mouse), anchored to
-- UIParent, built in a fight too; only Show / Hide / SetPoint / SetAlpha / SetValue in a fight - nothing secure, no binding, no CVar,
-- nothing of the game's written (the game's casting bar stays as the player set it: Hub's Hide, hub11).
---------------------------------------------------------------------------------------------------
NB.CB = { W = 208, H = 11, BG = 1, BORDER = 2, SPARK_W = 8, SPARK_H = 20, PLATE_W = 166, PLATE_H = 18, NAME_W = 156,
          SW_GAP = 2, SW_H = 4, SW_OFF_H = 3, SW_SEP = 1, TIME_X = 4, TIME_W = 30, GAP = 12, FLOOR = 250,
          OK_HOLD = 0.2, OK_S = 0.5, FAIL_HOLD = 1.0, FAIL_S = 1.3, GLOW_IN = 0.2, END_WAIT = 0.4, OUT_S = 0.2, GLIDE_S = 0.4,
          SW_GRACE = 0.3, SW_OFF_A = 200 / 255, SW_RGB = { 0.59, 0.57, 0.54 },
          A = { bg = "UI-CastingBar-Background", frame = "UI-CastingBar-Frame", plate = "UI-CastingBar-TextBox", spark = "UI-CastingBar-Pip",
                c = "UI-CastingBar-Filling-Standard", h = "UI-CastingBar-Filling-Channel", ni = "UI-CastingBar-Uninterruptable",
                fail = "UI-CastingBar-Interrupted", ok = "UI-CastingBar-Full-Standard", okh = "UI-CastingBar-Full-Channel",
                glow = "UI-CastingBar-Full-Glow-Standard", glowh = "UI-CastingBar-Full-Glow-Channel" },
          -- the game's classic tints (CastingBarFrame's start / channel / non-interruptible / failed / finished colours): a refused atlas
          RGB = { c = { 1, 0.7, 0 }, h = { 0, 1, 0 }, ni = { 0.7, 0.7, 0.7 }, fail = { 1, 0, 0 }, ok = { 0, 1, 0 } } }
-- the swing room over the bar, the border box, the plate under it (units, top to bottom)
function NB.cbUnits()
    local C = NB.CB
    local sw = C.SW_GAP + C.SW_H + C.SW_SEP + C.SW_OFF_H
    return sw, C.H + 2 * C.BORDER, C.PLATE_H
end
-- nbar25 SINGLE SCREEN MODE (PadMap m199; the user, 2026-11-25: "We need to rebuild all of our menus and features to work on the top
-- screen when single screen mode is selected"; the pick for "While playing": the cast bar out of fights too): the app runs DS Forever on
-- the top screen, so no bottom screen's band carries a cast. While the app's mode is on (WC.padMap.single, read with the flags every
-- FLAG_S; PadMap's combatTopOn / combatCastTopOn answer true then, so the Wings and our bar take the fights) our top cast bar shows for
-- EVERY cast of the player out of the takeover too - the Hearthstone, a mount, gathering, disenchanting, crafting - at its place above
-- the HUD block, from the cast's first frame until its finish or fail has faded (NB.cbLook's own times), the swing per cs as ever.
-- Display only, as nbar18: plain frames of our own, no protected call, nothing written; never over Edit Home's preview.
function NB.singleFlag()
    local pm = rawget(WC, "padMap")
    if type(pm) == "table" and type(pm.single) == "function" then
        local ok, v = pcall(pm.single)
        return ok and v == true
    end
    return false
end
-- nbar25: out of the takeover, a cast of the player's to show (running, or its finish / fail still fading) while the mode is on
function NB.cbSingle()
    if NB.top.single ~= true or NB.pv() then return false end
    return NB.cbLook(SN(GetTime) or 0) ~= nil
end
-- our bar wanted on the top screen in the takeover (the flag and Cast bar = Top screen)
function NB.cbWanted()
    local T = NB.top
    return T.flag == true and T.castTop == true
end
-- the game's own player bar shows its cast time (Edit Mode's "Show Cast Time": the bar's own field, a plain read)
function NB.cbTimeOn()
    local f = rawget(_G, "PlayerCastingBarFrame")
    if type(f) ~= "table" then return false end
    local ok, v = pcall(rawget, f, "showCastTimeSetting")
    return ok and v == true
end
-- THE SPOT (pure): the block [b] (1080-line px from the top-left; nil = none) on a [W] x [H] screen at [kk] px a UI unit -> the box
-- { x, y, w, h } (the swing room, the bar's border, the plate; [timeOn]: the cast time's room past the right end), the bar's centre
-- cx / cy, kk, H
function NB.cbGeo(b, W, H, kk, timeOn)
    local C = NB.CB
    W, H = W or 1920, H or 1080
    kk = (type(kk) == "number" and kk > 0) and kk or 1
    local swu, bbu, plu = NB.cbUnits()
    local bw = (C.W + 2 * C.BORDER) * kk
    local tw = timeOn and (C.TIME_X + C.TIME_W) * kk or 0
    local h = (swu + bbu + plu) * kk
    local cx = b and (b.x + b.w / 2) or W / 2
    local y = b and (b.y - C.GAP - h) or (H - C.FLOOR - h)
    if b and y < 0 then y = b.y + b.h + C.GAP end                      -- no room left above the block: under it
    y = math.max(0, math.min(H - h, y))
    local x = math.max(0, math.min(W - bw - tw, cx - bw / 2))
    return { x = x, y = y, w = bw + tw, h = h, cx = x + bw / 2, cy = y + (swu + C.BORDER + C.H / 2) * kk, kk = kk, H = H }
end
-- the block [b] with the bar's room over it (only while wanted): the union, the bar's spot, the block's own middle
-- nbar51 (issue 620, "top screen castbar doesn't appear in the layout editor to move around"): a layout entry ("cbar", NB.cbLay) moves
-- the bar off its Auto spot; a moved bar keeps its own room (no union: a far spot would make the HUD block huge), the Wings keep clear
-- of it where it stands (NB.cbNowRect, as Party mode's glide)
function NB.cbRoom(b)
    if not (b and NB.cbWanted()) then return b, nil, nil end
    local W, H, kk = NB.topScreen()
    local g = NB.cbGeo(b, W, H, kk, NB.cbTimeOn())
    NB.top.cbAuto = g
    local m = NB.cbMove(g, W, H)
    if m ~= g then return b, m, b.y + b.h / 2 end
    return NB.union(b, g), g, b.y + b.h / 2
end
-- nbar51: the layout entry's offset on the bar's spot [g] (pure but for WC.lay.get), kept on the [W] x [H] screen; [g] itself when none
function NB.cbMove(g, W, H, e)
    if e == nil then
        local L = WC.lay
        if type(L) ~= "table" or type(L.get) ~= "function" then return g end
        local ok, v = pcall(L.get, "cbar")
        e = ok and v or nil
    end
    local dx, dy = type(e) == "table" and num(e.dx) or 0, type(e) == "table" and num(e.dy) or 0
    if not g or (dx == 0 and dy == 0) then return g end
    W, H = W or 1920, H or 1080
    local x = math.max(0, math.min(W - g.w, g.x + dx))
    local y = math.max(0, math.min(H - g.h, g.y + dy))
    local m = {}
    for k, v in pairs(g) do m[k] = v end
    m.x, m.y, m.cx, m.cy, m.moved = x, y, g.cx + (x - g.x), g.cy + (y - g.y), true
    return m
end
-- nbar51 THE TOP CAST BAR AS A LAYOUT PIECE (issue 620; Hub's editor gathers it as "cbar"): moved only (its size is the game's own
-- casting bar's), its anchor the bar's centre on its Auto spot (over the HUD block), 1080-line pixels from the top-left. Listed while
-- the bar is wanted (the Wings' switch on and "Cast bar in fights: Top screen"); shown only while it shows a cast, so the editor draws
-- its box dashed out of a fight. Nothing of the game's written: the entry is WowCompanionDB.lay's, per character, as every piece.
local function cbAutoNow()
    local T = NB.top
    if T and T.cbAuto then return T.cbAuto end
    local W, H, kk = NB.topScreen()
    return NB.cbGeo(nil, W, H, kk, NB.cbTimeOn())
end
NB.cbLay = {
    id = "cbar", sn = 100, sx = 100, ss = 10,
    base = function() local g = cbAutoNow(); return g.cx, g.cy end,
    size = function() local g = cbAutoNow(); return g.w, g.h end,
    off = function() local g = cbAutoNow(); return g.x - g.cx, g.y - g.cy end,
    on = function() local cb = NB.cb; return cb ~= nil and cb.vis == true end,
    want = function() return NB.cbWanted() end,
    apply = function() local T = NB.top; if T then T.dirty, T.inKey = true, nil end end,
}
-- the bar's box where it stands NOW (shown, mid-glide: Party mode's centring) - kept clear too; nil when not shown
function NB.cbNowRect()
    local cb, at = NB.cb, NB.top.cbAt
    if not (cb and cb.vis and cb.x and cb.y and at) then return nil end
    return { x = at.x + (cb.x - at.cx), y = at.y + (cb.y - at.cy), w = at.w, h = at.h }
end
-- the parts as laid now (px from the top-left): bar (the fill's 208 x 11), border, plate, sw1 / sw2, time - shown ones (the bar and its
-- border always while shown); nil when not shown
function NB.cbRects()
    local cb, at, C = NB.cb, NB.top.cbAt, NB.CB
    if not (cb and cb.vis and cb.x and cb.y and at) then return nil end
    local u = at.kk or 1
    local bx, by = cb.x - C.W / 2 * u, cb.y - C.H / 2 * u
    local out = { bar = { x = bx, y = by, w = C.W * u, h = C.H * u },
                  border = { x = bx - C.BORDER * u, y = by - C.BORDER * u, w = (C.W + 2 * C.BORDER) * u, h = (C.H + 2 * C.BORDER) * u } }
    if cb.bodyOn and cb.plate:IsShown() then
        out.plate = { x = cb.x - C.PLATE_W / 2 * u, y = by + (C.H + C.BORDER) * u, w = C.PLATE_W * u, h = C.PLATE_H * u }
    end
    if cb.bodyOn and cb.time:IsShown() then out.time = { x = bx + (C.W + C.BORDER + C.TIME_X) * u, y = cb.y - 6 * u, w = C.TIME_W * u, h = 12 * u } end
    for i = 1, 2 do
        local s = cb.sw[i]
        if s.on and s.up then out["sw" .. i] = { x = bx, y = by - s.up * u - s.hh * u, w = C.W * u, h = s.hh * u } end
    end
    return out
end
-- an atlas on [t]; false when the client refuses it (the real client answers false without raising)
function NB.cbAtlas(t, a)
    local ok, r = pcall(t.SetAtlas, t, a)
    if not ok or r == false then return false end
    t.cbA = a
    return true
end
-- the frames (plain, our own; built on the first wanted frame, in a fight too)
function NB.cbBuild()
    local C = NB.CB
    local ok, err = pcall(function()
        local cb = { a = 0, vis = false, bodyOn = false, sw = {} }
        local r = CreateFrame("Frame", nil, UIParent)
        pcall(r.EnableMouse, r, false)
        r:SetSize(C.W, C.H)
        cb.root = r
        local body = CreateFrame("Frame", nil, r)                     -- the cast's parts (the finish fades them, never the swing)
        pcall(body.EnableMouse, body, false)
        body:SetAllPoints(r)
        cb.body = body
        local bg = body:CreateTexture(nil, "BACKGROUND")
        bg:SetPoint("TOPLEFT", body, "TOPLEFT", -C.BG, C.BG)
        bg:SetPoint("BOTTOMRIGHT", body, "BOTTOMRIGHT", C.BG, -C.BG)
        if not NB.cbAtlas(bg, C.A.bg) then pcall(bg.SetColorTexture, bg, 0, 0, 0, 0.6) end
        cb.bg = bg
        local pl = body:CreateTexture(nil, "BACKGROUND")
        pl:SetSize(C.PLATE_W, C.PLATE_H)
        pl:SetPoint("TOP", body, "BOTTOM", 0, -C.BORDER)
        if not NB.cbAtlas(pl, C.A.plate) then pcall(pl.SetColorTexture, pl, 0, 0, 0, 0.45) end
        cb.plate = pl
        local sb = CreateFrame("StatusBar", nil, body)
        pcall(sb.EnableMouse, sb, false)
        sb:SetAllPoints(body)
        pcall(sb.SetMinMaxValues, sb, 0, 1)
        pcall(sb.SetValue, sb, 0)
        cb.sb = sb
        local top = CreateFrame("Frame", nil, body)                   -- over the fill: the glow, the spark, the border, the words
        pcall(top.EnableMouse, top, false)
        top:SetAllPoints(body)
        local okL, lv = pcall(sb.GetFrameLevel, sb)
        pcall(top.SetFrameLevel, top, ((okL and type(lv) == "number") and lv or 1) + 2)
        local gl = top:CreateTexture(nil, "ARTWORK")
        gl:SetAllPoints(body)
        pcall(gl.SetBlendMode, gl, "ADD")
        gl:Hide()
        cb.glow = gl
        local sp = top:CreateTexture(nil, "OVERLAY")
        sp:SetSize(C.SPARK_W, C.SPARK_H)
        if not NB.cbAtlas(sp, C.A.spark) then pcall(sp.SetColorTexture, sp, 1, 1, 1, 0.85); sp:SetSize(2, C.H + 4) end
        sp:Hide()
        cb.spark = sp
        local bd = top:CreateTexture(nil, "OVERLAY", nil, -1)
        bd:SetPoint("TOPLEFT", body, "TOPLEFT", -C.BORDER, C.BORDER)
        bd:SetPoint("BOTTOMRIGHT", body, "BOTTOMRIGHT", C.BORDER, -C.BORDER)
        if not NB.cbAtlas(bd, C.A.frame) then bd:Hide() end
        cb.border = bd
        local nm = top:CreateFontString(nil, "OVERLAY", "GameFontHighlightSmall")
        nm:SetPoint("CENTER", pl, "CENTER", 0, 0)
        pcall(nm.SetWidth, nm, C.NAME_W)
        pcall(nm.SetWordWrap, nm, false)
        nm:SetText("")
        cb.name = nm
        local tm = top:CreateFontString(nil, "OVERLAY", "GameFontHighlightSmall")
        tm:SetPoint("LEFT", body, "RIGHT", C.BORDER + C.TIME_X, 0)
        tm:SetText("")
        tm:Hide()
        cb.time = tm
        -- the swing lines (on the root: a cast's finish never fades them), placed by NB.cbSwing
        for i = 1, 2 do
            local b = CreateFrame("Frame", nil, r)
            pcall(b.EnableMouse, b, false)
            b.hh = (i == 1) and C.SW_H or C.SW_OFF_H
            b:SetSize(C.W, b.hh)
            b.bg = b:CreateTexture(nil, "BACKGROUND")
            b.bg:SetAllPoints(b)
            pcall(b.bg.SetColorTexture, b.bg, 0, 0, 0, 0.6)
            b.fill = b:CreateTexture(nil, "ARTWORK")
            b.fill:SetPoint("TOPLEFT", b, "TOPLEFT", 0, 0)
            b.fill:SetPoint("BOTTOMLEFT", b, "BOTTOMLEFT", 0, 0)
            b.fill:SetWidth(1)
            if NB.cbAtlas(b.fill, C.A.c) then pcall(b.fill.SetDesaturated, b.fill, true)
            else pcall(b.fill.SetColorTexture, b.fill, C.SW_RGB[1], C.SW_RGB[2], C.SW_RGB[3], 1) end
            if i == 2 then pcall(b.SetAlpha, b, C.SW_OFF_A) end
            b:Hide()
            cb.sw[i] = b
        end
        body:Hide()
        r:Hide()
        NB.cb = cb
    end)
    if not ok then noteError(err) end
    return ok and NB.cb ~= nil
end
-- THE LOOK at [now] (GetTime) from noteCast's state: nil = nothing to show; else { kind = "c" cast / "h" channel / "ok" / "fail", p
-- (the fill 0..1), atlas, rgb, name, left (s, a running cast), spark, glow (0..1), glowA (its atlas), alpha (the cast parts') }
function NB.cbLook(now)
    local C = NB.CB
    local cn, ce = castNow, castEnd
    -- nbar23: Edit Home's preview - a sample cast part way (the standard fill, its spark, the game's own "Cast Bar" words on the plate)
    if NB.pv() then
        local lk = NB.pvLook
        if not lk then
            lk = { kind = "c", p = NB.PV_CAST, atlas = C.A.c, rgb = C.RGB.c, left = NB.PV_LEFT, spark = true, glow = 0, alpha = 1 }
            NB.pvLook = lk                                               -- (made once: asked every frame)
        end
        lk.name = realStr(rawget(_G, "HUD_EDIT_MODE_CAST_BAR_LABEL")) or "Cast Bar"
        return lk
    end
    if type(cn) == "table" then
        if type(cn.s) ~= "number" or type(cn.e) ~= "number" or cn.e <= cn.s or now > cn.e + C.END_WAIT then return nil end
        local p = math.max(0, math.min(1, (now - cn.s) / (cn.e - cn.s)))
        local ch = cn.k == "h"
        local key = (cn.n == 1) and "ni" or (ch and "h" or "c")
        NB.cbName = realStr(cn.nm) or ""
        local fill = ch and (1 - p) or p
        return { kind = ch and "h" or "c", p = fill, atlas = C.A[key], rgb = C.RGB[key], name = NB.cbName, left = math.max(0, cn.e - now),
                 spark = ch and fill > 0.001 or (fill > 0.001 and fill < 0.999), glow = 0, alpha = 1 }
    end
    if type(ce) ~= "table" or type(ce.t) ~= "number" then return nil end
    local age = now - ce.t
    if age < 0 then return nil end
    if ce.x == 1 then
        if age >= C.OK_S then return nil end
        local ch = ce.h == 1
        return { kind = "ok", p = 1, atlas = ch and C.A.okh or C.A.ok, rgb = C.RGB.ok, name = NB.cbName or "", spark = false,
                 glow = math.min(1, age / C.GLOW_IN), glowA = ch and C.A.glowh or C.A.glow,
                 alpha = (age <= C.OK_HOLD) and 1 or math.max(0, 1 - (age - C.OK_HOLD) / (C.OK_S - C.OK_HOLD)) }
    end
    if age >= C.FAIL_S then return nil end
    local w = (ce.f == 1) and (realStr(rawget(_G, "FAILED")) or "Failed") or (realStr(rawget(_G, "INTERRUPTED")) or "Interrupted")
    return { kind = "fail", p = 1, atlas = C.A.fail, rgb = C.RGB.fail, name = w, spark = false, glow = 0,
             alpha = (age <= C.FAIL_HOLD) and 1 or math.max(0, 1 - (age - C.FAIL_HOLD) / (C.FAIL_S - C.FAIL_HOLD)) }
end
-- the fill's art [a] (the game's atlas; refused: the classic bar texture tinted [rgb]) - set only on a change
function NB.cbFill(a, rgb)
    local cb = NB.cb
    if cb.fillAsk == a then return end
    cb.fillAsk = a
    local sb = cb.sb
    local ok = pcall(sb.SetStatusBarTexture, sb, a)
    local okT, t = pcall(sb.GetStatusBarTexture, sb)
    if ok and okT and type(t) == "table" and type(t.GetAtlas) == "function" then
        local okA, got = pcall(t.GetAtlas, t)
        if okA and (type(got) ~= "string" or got:lower() ~= a:lower()) then
            local okS, r = pcall(t.SetAtlas, t, a)
            ok = okS and r ~= false
        end
    end
    if not ok and rgb then
        pcall(sb.SetStatusBarTexture, sb, "Interface\\TargetingFrame\\UI-StatusBar")
        pcall(sb.SetStatusBarColor, sb, rgb[1], rgb[2], rgb[3], 1)
    elseif rgb then
        pcall(sb.SetStatusBarColor, sb, 1, 1, 1, 1)
    end
end
-- [lk] onto the frames (the cast's parts; nil = none of them)
function NB.cbPaint(lk)
    local cb, C = NB.cb, NB.CB
    if not lk then
        if cb.bodyOn then cb.bodyOn = false; cb.body:Hide(); cb.spark:Hide(); cb.sparkX = nil end
        return
    end
    if not cb.bodyOn then cb.bodyOn = true; cb.body:Show() end
    NB.cbFill(lk.atlas, lk.rgb)
    pcall(cb.sb.SetValue, cb.sb, lk.p)
    if lk.spark then
        pcall(cb.spark.ClearAllPoints, cb.spark)
        cb.spark:SetPoint("CENTER", cb.body, "LEFT", lk.p * C.W, 0)
        cb.spark:Show()
        local u = (NB.top.cbAt and NB.top.cbAt.kk) or 1
        cb.sparkX = cb.x - C.W / 2 * u + lk.p * C.W * u
    else
        cb.spark:Hide(); cb.sparkX = nil
    end
    if (lk.glow or 0) > 0 and lk.glowA then
        if cb.glow.cbA ~= lk.glowA and not NB.cbAtlas(cb.glow, lk.glowA) then pcall(cb.glow.SetColorTexture, cb.glow, 1, 1, 1, 0.5) end
        pcall(cb.glow.SetAlpha, cb.glow, lk.glow)
        cb.glow:Show()
    else
        cb.glow:Hide()
    end
    local nm = lk.name or ""
    if cb.nameWas ~= nm then cb.nameWas = nm; cb.name:SetText(nm) end
    if nm ~= "" then cb.plate:Show(); cb.name:Show() else cb.plate:Hide(); cb.name:Hide() end
    if lk.left and NB.cbTimeOn() then
        cb.time:SetText(string.format("%.1f", lk.left)); cb.time:Show()
    else
        cb.time:Hide()
    end
    pcall(cb.body.SetAlpha, cb.body, lk.alpha or 1)
end
-- the swing line(s) over the bar (see the section's note): the off hand hugging the bar under the main hand's; one hand: it hugs it
function NB.cbSwing(now)
    local cb, C, T = NB.cb, NB.CB, NB.top
    local ok, sw, so = false, nil, nil
    -- nbar23: the preview's swing (the main hand's line part way), never the real one's
    if NB.pv() then ok, sw, so = true, (T.castSw ~= false) and NB.pvSwing(now) or false, false
    elseif T.castSw ~= false then ok, sw, so = pcall(WC.swingDoc, now) end
    for i, r in ipairs({ ok and sw or false, ok and so or false }) do
        local b = cb.sw[i]
        if type(r) == "table" and type(r.s) == "number" and type(r.d) == "number" and r.d > 0 and now >= r.s and now < r.s + r.d + C.SW_GRACE then
            b.k = math.max(0, math.min(1, (now - r.s) / r.d))
            b.fill:SetWidth(math.max(0.01, b.k * C.W))
            b.on = true
        else
            b.k, b.on = nil, false
        end
    end
    local base = C.BORDER + C.SW_GAP                                    -- from the bar's top edge up to the lowest line's bottom
    local dual = cb.sw[1].on and cb.sw[2].on
    local ups = { dual and (base + C.SW_OFF_H + C.SW_SEP) or base, base }
    for i = 1, 2 do
        local b = cb.sw[i]
        if b.on then
            if b.up ~= ups[i] then
                b.up = ups[i]
                pcall(b.ClearAllPoints, b)
                b:SetPoint("BOTTOM", cb.root, "TOP", 0, b.up)
            end
            if not b:IsShown() then b:Show() end
        elseif b:IsShown() then
            b:Hide()
        end
    end
end
-- nbar23: the preview's swing record (as WC.swingDoc's: started so that it stands at PV_SWING now), one table reused
NB.pvSw = { s = 0, d = 2 }
function NB.pvSwing(now)
    local r = NB.pvSw
    r.d = 2; r.s = now - NB.PV_SWING * r.d
    return r
end
-- every frame (NB.topTick): shown on the switch's first frame, out over OUT_S; the spot (a glide when it moves while shown); the look
function NB.cbTick(el)
    local C, T = NB.CB, NB.top
    el = el or 0
    -- nbar25: every cast in single screen mode; nbar28: the takeover's own word (the Wings at rest are no takeover)
    local on = NB.cbWanted() and (T.takeover == true or NB.cbSingle()) and T.cbAt ~= nil
    local cb = NB.cb
    if not cb then
        if not on or not NB.cbBuild() then return end
        cb = NB.cb
    end
    if on then cb.a = 1 else cb.a = math.max(0, (cb.a or 0) - el / C.OUT_S) end
    local at = T.cbAt
    if cb.a <= 0 or not at then
        if cb.vis then
            cb.vis, cb.look, cb.x, cb.y, cb.gTo, cb.key = false, nil, nil, nil, nil, nil
            for i = 1, 2 do cb.sw[i].on, cb.sw[i].k = false, nil; cb.sw[i]:Hide() end
            cb.root:Hide()
        end
        return
    end
    if not cb.vis or cb.x == nil then
        cb.x, cb.y, cb.gTo = at.cx, at.cy, nil
    elseif math.abs(cb.x - at.cx) + math.abs(cb.y - at.cy) > 0.05 then
        if not cb.gTo or cb.gTo.x ~= at.cx or cb.gTo.y ~= at.cy then cb.gFrom, cb.gTo, cb.gt = { x = cb.x, y = cb.y }, { x = at.cx, y = at.cy }, 0 end
        cb.gt = math.min(1, cb.gt + el / C.GLIDE_S)
        local e = NB.ease(cb.gt)
        cb.x, cb.y = cb.gFrom.x + (cb.gTo.x - cb.gFrom.x) * e, cb.gFrom.y + (cb.gTo.y - cb.gFrom.y) * e
        if cb.gt >= 1 then cb.x, cb.y, cb.gTo = at.cx, at.cy, nil end
    end
    local kk, H = at.kk or 1, at.H or 1080
    local key = string.format("%.2f %.2f %.4f", cb.x, cb.y, kk)
    if key ~= cb.key then
        cb.key = key
        pcall(cb.root.ClearAllPoints, cb.root)
        cb.root:SetPoint("CENTER", UIParent, "BOTTOMLEFT", cb.x / kk, (H - cb.y) / kk)
    end
    local now = SN(GetTime) or 0
    local lk = NB.cbLook(now)
    cb.look = lk
    NB.cbPaint(lk)
    NB.cbSwing(now)
    pcall(cb.root.SetAlpha, cb.root, cb.a)
    if not cb.vis then cb.vis = true; cb.root:Show() end
end
function NB.topEvent(e)
    local T = NB.top
    if e == "PLAYER_REGEN_DISABLED" then T.frozen = true                -- the game's rects stay as last read out of combat
    elseif e == "PLAYER_REGEN_ENABLED" then T.frozen = false; T.gameDirty = true
    else T.gameDirty = true end
end
do
    local drv = CreateFrame("Frame", nil, UIParent)
    pcall(drv.EnableMouse, drv, false)
    drv:SetScript("OnUpdate", function(_, el) local ok, err = pcall(NB.topTick, el); if not ok then noteError(err) end end)
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "UI_SCALE_CHANGED", "DISPLAY_SIZE_CHANGED" }) do
        pcall(drv.RegisterEvent, drv, e)
    end
    drv:SetScript("OnEvent", function(_, e) pcall(NB.topEvent, e) end)
    NB.drv = drv
end

---------------------------------------------------------------------------------------------------
-- Keys: two plain addon buttons + override CLICK bindings, out of combat only
---------------------------------------------------------------------------------------------------

local ev = CreateFrame("Frame")
local hideBtn, showBtn = nil, nil

-- OFF unless WC.HUD_USE_KEYS is true. User ruling 2026-09-27 11:05: the shared TAP PAD is the one
-- app->addon channel for every room, so HUD hide/show will ride pad cells once the pad lives in the
-- core addon. The key route stays here, switched off, as the fallback. With it off hud.keys is absent
-- and the app sends nothing; /wchud hide|show still work by hand.
local function trySetupKeys()
    if WC.HUD_USE_KEYS ~= true then return end
    if keysBound then return end
    if S(InCombatLockdown) ~= false then return end        -- retried on PLAYER_REGEN_ENABLED
    if type(SetOverrideBindingClick) ~= "function" then return end
    if not hideBtn then
        hideBtn = CreateFrame("Button", "WowCompanionHudHide", UIParent)
        hideBtn:SetScript("OnClick", function() WC.hudHide() end)
        showBtn = CreateFrame("Button", "WowCompanionHudShow", UIParent)
        showBtn:SetScript("OnClick", function() WC.hudShow() end)
    end
    local ok1 = pcall(SetOverrideBindingClick, ev, true, KEY_HIDE, "WowCompanionHudHide")
    local ok2 = pcall(SetOverrideBindingClick, ev, true, KEY_SHOW, "WowCompanionHudShow")
    keysBound = ok1 and ok2
    if keysBound then layoutSoon(0) end
end

---------------------------------------------------------------------------------------------------
-- Range poll: only while a target exists; feeds the state diff
---------------------------------------------------------------------------------------------------

local rangeOn, rangeTicker, rangeSeen = false, nil, {}

local function stopRange()
    rangeOn = false
    if rangeTicker and type(rangeTicker.Cancel) == "function" then pcall(rangeTicker.Cancel, rangeTicker) end
    rangeTicker = nil
end

local function pollRange()
    if not rangeOn then return end
    if S(UnitExists, "target") ~= true then stopRange(); return end
    local fn = A("IsActionInRange")
    local changed = false
    for _, s in ipairs(stateSlots) do
        local msid = WC.slotSid and WC.slotSid[s]
        local v
        if msid and WC.isMeleeNoRange(msid) then v = WC.spellRange(msid, "target") else v = S(fn, s) end   -- b-melee-range
        local r = (v == true and 1) or (v == false and 0) or -1
        if rangeSeen[s] ~= r then
            rangeSeen[s] = r
            changed = true
        end
    end
    -- the pet bar's slots and the in-combat spells drawn over the bars in a fight: their range moves with you too
    for _, s in ipairs(statePets) do
        local r = PCALL(_G.GetPetActionInfo, s)
        local v = -1
        if r[1] and SV(r[9]) == true then v = (SV(r[10]) == true) and 1 or 0 end
        if rangeSeen["p" .. s] ~= v then rangeSeen["p" .. s] = v; changed = true end
    end
    for _, id in ipairs(stateFight) do
        local v = WC.spellRange(id, "target")                         -- b-melee-range
        local r = ((v == true or v == 1) and 1) or ((v == false or v == 0) and 0) or -1
        if rangeSeen["f" .. id] ~= r then rangeSeen["f" .. id] = r; changed = true end
    end
    if changed then requestState() end
end

local function updateRangePoll()
    local has = S(UnitExists, "target") == true
    if has and not rangeOn then
        rangeOn, rangeSeen = true, {}
        rangeTicker = C_Timer.NewTicker(0.25, pollRange)
    elseif not has and rangeOn then
        stopRange()
    end
end

---------------------------------------------------------------------------------------------------
-- Probe: one read-only cap that settles the numbers the replica depends on
---------------------------------------------------------------------------------------------------

local PROBE_CMDS = {
    "GAMEPADACTIONBUTTON1", "GAMEPADACTIONBUTTON2", "GAMEPADACTIONBUTTON3", "GAMEPADACTIONBUTTON4",
    "GAMEPADACTIONBUTTON5", "GAMEPADACTIONBUTTON6", "GAMEPADACTIONBUTTON7", "GAMEPADACTIONBUTTON8",
    "GAMEPADLEFTMOD", "GAMEPADRIGHTMOD", "GAMEPADLEFTTARGETMODIFIER", "GAMEPADRIGHTTARGETMODIFIER",
}

local function protOf(obj)
    local r = PCALL(field(obj, "IsProtected"), obj)
    return { ok = r[1] == true, p = SV(r[2]) == true, x = SV(r[3]) == true }
end

-- isPlain of every field of an API-returned table
local function plainFields(t)
    local out = {}
    pcall(function()
        for k, v in pairs(t) do
            local ks = realStr(SV(k))
            if ks then out[ks] = (WC.isPlain(v)) == true end
        end
    end)
    return out
end

function WC.hudProbe()
    local p = { v = 1 }
    local C = field(_G.Constants, "GamepadActionBarConstants")
    if type(C) == "table" then
        local c = {}
        pcall(function()
            for k, v in pairs(C) do
                local ks = realStr(SV(k))
                if ks then c[ks] = SV(v) end
            end
        end)
        p.const = c
    end
    p.first = SN(api("C_GamepadUI", "GetFirstGamepadActionStorageSlotIndex"))
    p.firstPet = SN(api("C_GamepadUI", "GetFirstGamepadPetActionStorageSlotIndex"))
    p.firstStance = SN(api("C_GamepadUI", "GetFirstGamepadActionBarStorageSlotIndexForActiveStance"))
    p.gpUI = S(function() return InputUtil.IsGamepadUIEnabled() end)

    local mf = mainFrame()
    p.prot = protOf(mf)
    local pu = pageUnit()
    local layers = resolveAll(pu)
    local b1 = layers.n.d[1].btn
    p.protBtn = protOf(b1)
    -- .action vs GetID vs the storage formula, for the top D-pad-left button (F24 item 14)
    if b1 ~= nil then
        local page = currentPage(pu)
        local util = _G.GamepadActionBarBindingUtil
        p.act = {
            a = num(S(function() return b1.action end)),
            id = num(MS(b1, "GetID")),
            fm = page and num(S(field(util, "GetGamepadStorageSlotIndexFromPageAndPageUnitSlotID"), page, 1)) or nil,
        }
    end

    -- ALL returns of GetBindingKey(cmd, true), holes kept: n = count, kI = the I-th key
    p.binds = {}
    for _, cmd in ipairs(PROBE_CMDS) do
        local r = PCALL(_G.GetBindingKey, cmd, true)
        local b = { ok = r[1] == true }
        if r[1] then
            b.n = r.n - 1
            for i = 2, r.n do
                local k = realStr(SV(r[i]))
                if k then b["k" .. (i - 1)] = k end
            end
        end
        p.binds[cmd] = b
    end

    -- three filled slots: which cooldown / charge fields and item counts are plain right now
    p.slots = {}
    p.combat = S(InCombatLockdown) == true
    for _, key in ipairs(STATE_LAYERS) do
        for i = 1, 8 do
            local d = layers[key].d[i]
            if #p.slots < 3 and d.k ~= "" and d.k ~= "fixed" and d.k ~= "pet" and (d.s or 0) > 0 then
                local e = { s = d.s, k = d.k, layer = key, pos = i }
                local cd = cooldownOf(d.s)
                if cd then
                    e.cd = plainFields(cd)
                    -- device check: does isOnGCD read nil OUTSIDE SPELL_UPDATE_COOLDOWN on this build?
                    e.gcdNil = tfield(cd, "isOnGCD") == WC.ABSENT
                end
                local ch = chargesOf(d.s)
                if ch then e.ch = plainFields(ch) end
                if d.k == "item" and d.id then
                    local r = PCALL(api("C_Item", "GetItemCount"), d.id)
                    e.cnt = r[1] == true and (WC.isPlain(r[2])) == true
                end
                p.slots[#p.slots + 1] = e
            end
        end
    end
    p.bu = barsUsable(); p.buSrc = WC.hudBuSource        -- which signal drives the collapse
    WC.emit({ type = "cap", hudProbe = p })
    return p
end

---------------------------------------------------------------------------------------------------
-- Events
---------------------------------------------------------------------------------------------------

local STATE_EVENTS = {
    "ACTION_USABLE_CHANGED", "ACTIONBAR_UPDATE_USABLE", "ACTIONBAR_UPDATE_COOLDOWN",
    "SPELL_UPDATE_COOLDOWN", "SPELL_UPDATE_CHARGES",
    "SPELL_ACTIVATION_OVERLAY_GLOW_SHOW", "SPELL_ACTIVATION_OVERLAY_GLOW_HIDE",
    "ACTION_RANGE_CHECK_UPDATE", "PLAYER_TARGET_CHANGED",
    "PLAYER_ENTER_COMBAT", "PLAYER_LEAVE_COMBAT", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED",
    "BAG_UPDATE_DELAYED", "START_AUTOREPEAT_SPELL", "STOP_AUTOREPEAT_SPELL", "UPDATE_MACROS", "PLAYER_SWING",
    "WEAPON_SLOT_CHANGED", "PLAYER_EQUIPMENT_CHANGED",                 -- nbar5: a hand swapped mid-fight
    -- b-combat-bar-states: a spell waiting for its target (selected for casting) and the In-combat spells' usable / mana
    "CURRENT_SPELL_CAST_CHANGED", "SPELL_UPDATE_USABLE",
}
local UNIT_EVENTS = { "UNIT_SPELLCAST_START", "UNIT_SPELLCAST_STOP", "UNIT_SPELLCAST_SUCCEEDED",
    "UNIT_SPELLCAST_INTERRUPTED", "UNIT_SPELLCAST_FAILED", "UNIT_SPELLCAST_DELAYED",
    "UNIT_SPELLCAST_CHANNEL_START", "UNIT_SPELLCAST_CHANNEL_UPDATE", "UNIT_SPELLCAST_CHANNEL_STOP" }
local LAYOUT_EVENTS = {
    "UPDATE_BONUS_ACTIONBAR", "GAMEPAD_STANCE_BAR_OVERRIDE_CHANGED", "GAMEPAD_POSSESS_BAR_OVERRIDE_CHANGED",
    "PET_BAR_UPDATE", "CVAR_UPDATE", "SPELLS_CHANGED",
    "UNIT_PET", "SPELL_FLYOUT_UPDATE", "LEARNED_SPELL_IN_SKILL_LINE",   -- class-action radials (hud.ca)
    "UPDATE_SHAPESHIFT_FORM",                                            -- f-chord-icons: the form / stance / aura on now
}
-- face icons (hudS.F): state, read a frame after Blizzard updates them. PLAYER_TARGET_CHANGED (registered
-- in STATE_EVENTS) takes the same faceSoon path; it is NOT a layout trigger.
local FACE_EVENTS = { "PLAYER_SOFT_INTERACT_CHANGED", "PLAYER_SOFT_ENEMY_CHANGED" }
local OTHER_EVENTS = { "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "ADDON_ACTION_BLOCKED", "ADDON_ACTION_FORBIDDEN" }

local IS_STATE, IS_LAYOUT, IS_UNIT, IS_FACE = {}, {}, {}, {}
local missing = {}

-- RegisterEvent returns a boolean on this client: a name this build lacks is reported, not guessed.
local function reg(e)
    local ok, r = pcall(function() return ev:RegisterEvent(e) end)
    if not ok or r == false then
        missing[#missing + 1] = e
        return false
    end
    return true
end

for _, e in ipairs(STATE_EVENTS) do IS_STATE[e] = true; reg(e) end
for _, e in ipairs(LAYOUT_EVENTS) do IS_LAYOUT[e] = true; reg(e) end
for _, e in ipairs(FACE_EVENTS) do IS_FACE[e] = true; reg(e) end
for _, e in ipairs(OTHER_EVENTS) do reg(e) end
do                                                  -- nbar5: the player's weapon speed (haste) for the swing lines
    local ok, r = pcall(function() return ev:RegisterUnitEvent("UNIT_ATTACK_SPEED", "player") end)
    if not ok or r == false then reg("UNIT_ATTACK_SPEED") end
end
for _, e in ipairs(UNIT_EVENTS) do
    IS_UNIT[e] = true
    local ok, r = pcall(function() return ev:RegisterUnitEvent(e, "player") end)
    if not ok or r == false then reg(e) end     -- plain registration; the handler filters the unit
end

local blockedN = 0
local function onBlocked(event, who, fn)
    -- every DS Forever add-on's (2026-11-04: "WowCompanionSpells has been blocked" named no function): the app logs it (WCBLOCK)
    local w = SV(who)
    if type(w) ~= "string" or w:sub(1, #ADDON) ~= ADDON then return end
    blockedN = blockedN + 1
    if blockedN > 20 then return end            -- a storm must not become a flush storm
    WC.emit({ type = "cap", hudBlocked = {
        ev = (event == "ADDON_ACTION_BLOCKED") and "blocked" or "forbidden",
        fn = realStr(SV(fn)),
        who = w,
        n = blockedN,
    } })
end

-- Core.lua's WC.snapshot is defined AFTER this file loads: wrap it at login, once, so the 15 s
-- heartbeat also re-sends the full state (recovery for an app that lost the stream).
local function wrapHeartbeat()
    if wrapped or type(WC.snapshot) ~= "function" then return end
    wrapped = true
    if type(WC.onSnapshot) == "function" then                 -- fb1: a rider of the snapshot (Sink.lua: a heartbeat's, one per frame)
        WC.onSnapshot("actionbar", function(reason)
            if reason == "heartbeat" or reason == "manual" then emitState(true) end
        end)
        return
    end
    local orig = WC.snapshot
    WC.snapshot = function(reason, ...)
        local r = orig(reason, ...)
        if reason == "heartbeat" or reason == "manual" then emitState(true) end
        return r
    end
end

-- Poll barsUsable (one read-only method call) every 0.1 s; a change asks for a state doc, which the 0.5 s
-- budget still paces. Opening and closing a window are rare, so this costs flushes only when it happens.
local lastBU, buTicker = nil, nil
local function startBarsPoll()
    if buTicker or type(C_Timer.NewTicker) ~= "function" then return end
    lastBU = barsUsable()
    buTicker = C_Timer.NewTicker(0.1, function()
        local bu = barsUsable()
        if bu ~= lastBU then lastBU = bu; requestState() end
    end)
end

local function onLogin()
    if loggedIn then return end
    loggedIn = true
    startBarsPoll()
    wrapHeartbeat()
    installHooks()
    trySetupKeys()
    updateRangePoll()
    if #missing > 0 then WC.emit({ type = "cap", hudMissingEvents = missing }) end
    C_Timer.After(2, function() pcall(WC.hudProbe) end)   -- the login probe
    requestState()
end

ev:SetScript("OnEvent", function(_, event, a1, a2, a3)
    if event == "PLAYER_LOGIN" then
        onLogin()
    elseif event == "PLAYER_ENTERING_WORLD" then
        onLogin()
        reapplyAlpha()                  -- /reload and relog recreate the frame at alpha 1
        if WC.nbar and WC.nbar.on then pcall(WC.nbar.place) end      -- nbar1: the stock bar's spot again
        installHooks()
        trySetupKeys()
        updateRangePoll()
        layoutSoon()
        requestState()
    elseif event == "ADDON_ACTION_BLOCKED" or event == "ADDON_ACTION_FORBIDDEN" then
        onBlocked(event, a1, a2)
    elseif event == "PLAYER_REGEN_ENABLED" then
        installHooks()
        trySetupKeys()
        WC.stateEdge(event)             -- nbar11: the fight's end at once
        layoutSoon()                    -- f-class-radial: a radial that changed in the fight gets its touch cells now
    elseif event == "PLAYER_REGEN_DISABLED" then
        WC.stateEdge(event)             -- nbar11: the fight's start at once
    elseif event == "START_AUTOREPEAT_SPELL" then
        autoRepeat = true
        WC.stateEdge(event)
    elseif event == "STOP_AUTOREPEAT_SPELL" then
        autoRepeat = false
        WC.stateEdge(event)
    elseif event == "PLAYER_SWING" then
        WC.swingNote(a1, a2)
        requestState()
    elseif event == "UNIT_ATTACK_SPEED" then            -- nbar5: a haste change rescales a running swing
        if SV(a1) == "player" then WC.swingSpeed(); requestState() end
    elseif event == "WEAPON_SLOT_CHANGED" then          -- nbar5: a hand swapped mid-fight
        WC.swingWeapons(nil)
        requestState()
    elseif event == "PLAYER_EQUIPMENT_CHANGED" then
        local slot = SN(function() return tonumber(a1) end)
        if slot == 16 or slot == 17 then WC.swingWeapons(slot); requestState() end
    elseif event == "PLAYER_ENTER_COMBAT" then
        autoAttack = true
        WC.stateEdge(event)
    elseif event == "PLAYER_LEAVE_COMBAT" then
        autoAttack = false
        WC.stateEdge(event)
    elseif event == "SPELL_UPDATE_COOLDOWN" then
        local ok, err = pcall(sampleGCD)    -- isOnGCD is only trustworthy HERE, synchronously
        if not ok then noteError(err) end
        requestState()
    elseif event == "PLAYER_TARGET_CHANGED" then
        updateRangePoll()
        faceSoon()                      -- range + the face icons (hudS.F), one read a frame later
    elseif IS_FACE[event] then
        faceSoon()
    elseif event == "SPELL_ACTIVATION_OVERLAY_GLOW_SHOW" or event == "SPELL_ACTIVATION_OVERLAY_GLOW_HIDE" then
        local id = SN(function() return a1 end)
        if id then
            if event == "SPELL_ACTIVATION_OVERLAY_GLOW_SHOW" then glowing[id] = true else glowing[id] = nil end
        end
        requestState()
    elseif event == "CVAR_UPDATE" then
        local name = realStr(SV(a1))
        if name and name:sub(1, 7):lower() == "gamepad" then layoutSoon() end
    elseif IS_UNIT[event] then
        if SV(a1) == "player" then
            local hadEnd = castEnd
            local ok, err = pcall(noteCast, event, a2, a3)
            if not ok then noteError(err) end
            if NB.built then pcall(NB.castMarks) end                    -- nbar37: the Wings' casting outline, at once
            if castNow and (event == "UNIT_SPELLCAST_START" or event == "UNIT_SPELLCAST_CHANNEL_START") then emitCastNow()
            else requestState() end
            -- the end mark (hudS.ce) lives 2 s: one more state doc then drops it
            if castEnd and castEnd ~= hadEnd then C_Timer.After(2.05, requestState) end
        end
    elseif IS_LAYOUT[event] then
        layoutSoon()
    elseif IS_STATE[event] then
        requestState()
    end
end)

---------------------------------------------------------------------------------------------------
-- /wchud  -- report | hide | show | probe
---------------------------------------------------------------------------------------------------

SLASH_WCHUD1 = "/wchud"
SlashCmdList["WCHUD"] = function(arg)
    arg = (arg or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    if arg == "hide" then
        WC.hudHide()
        say("controller HUD hidden (alpha 0)")
        return
    elseif arg == "show" then
        WC.hudShow()
        say("controller HUD shown")
        return
    elseif arg == "probe" then
        local ok = pcall(WC.hudProbe)
        say(ok and "hud probe sent" or "|cffff5555hud probe failed|r")
        return
    end
    local mf = mainFrame()
    local rep = {
        -- p-bars-grey (a druid: "always grey"): the controller HUD is live when its main frame shows OR its page unit has an active bar
        -- (a form's / stance's bar can stand in for the main frame); the app greys the bar only for a dead stream or no bar at all
        ok = (mf ~= nil and MS(mf, "IsShown") == true) or MS(pageUnit(), "GetActiveBar") ~= nil,
        exists = mf ~= nil,
        alpha = num(MS(mf, "GetAlpha")),
        hidden = WC.hudHidden == true,
        page = currentPage(pageUnit()),
        keys = keysBound,
        showHook = hookedShow,
        pageHook = hookedPage,
        beat = wrapped,
        range = rangeOn,
        missing = missing,
        blocked = blockedN,
        states = WC.hudStateEmits,
        layouts = WC.hudLayoutSnaps,
        errors = WC.hudErrors,
    }
    WC.emit({ type = "cap", hudReport = rep })
    say("hud ok=" .. tostring(rep.ok) .. " hidden=" .. tostring(rep.hidden) .. " page=" .. tostring(rep.page)
        .. " keys=" .. tostring(rep.keys) .. " hooks=" .. tostring(rep.showHook) .. "/" .. tostring(rep.pageHook)
        .. " states=" .. tostring(rep.states) .. " errors=" .. tostring(rep.errors))
    say("|cffffd100/wchud hide|r  |cffffd100/wchud show|r  |cffffd100/wchud probe|r")
end

---------------------------------------------------------------------------------------------------

function WC.collectPlayer()
    local _, class = CALL(UnitClass, "player")
    return {
        name  = S(UnitName, "player"),
        level = SN(UnitLevel, "player"),
        class = S(UnitClass, "player"),
        -- current health/power are PERMANENTLY secret on this build, in and out of combat.
        -- They are deliberately NOT on the wire: sending a constant "?" would put a permanent
        -- nonzero floor in the secret counter and hide a real change if the map ever shifts.
        hpMax = SN(UnitHealthMax, "player"),
        powerMax = SN(UnitPowerMax, "player"),
        zone = S(GetZoneText),
        subzone = S(GetSubZoneText),
        realm = S(GetRealmName),
        money = SN(GetMoney),
    }
end

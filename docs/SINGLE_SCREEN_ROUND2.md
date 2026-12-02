# Single screen mode, round 2 (approved 2026-12-01, built)

The user on test 1552 (2026-12-01): "move the touch cast to the bottom right for all 8, except show 4 a bit bigger as squares and then
make it swapable to get to the other 4 and then move the chat to the bottom left and make it slightly wider and smaller text / for some
reason when opening the down menu the gome button retains the B glyph and has a progress bar on it for no reason? also going back and
forthe between the down menu and the home screen feels a bit clumsy. / pressing right or left still opens a weird top screen version of
the bottom DS screen and these need to be revised and fitted for the top screen. / the other room butons for the home menu seem a bit
small and hard to see as well."

The user picked every recommended option (2026-12-01): swap pages "Touch only: tap the page tab or swipe the cluster; no pad button
taken"; chat "456 wide, 22 px text"; room buttons "Bigger + dark disc + all names"; Left / Right "New top-screen sheets: Left: chat grows
into a wide see-through sheet with channel chips. Right: map grows to a 16:9 pane with buffs, mail, calendar beside it"; the Down menu
"One smooth motion: the row rises in 200 ms with the dim, Wings and docks together, drops back in 180 ms; cursor remembers the last room;
Wings fade on time".

**Built.** `SingleVision.round2` is on with `SingleVision.on` for a single-screen host (`CompanionHost.singlePlayWire`); two screens never
see it. The baked default is `companion/app/src/main/assets/companion/single_layout_default.json` (= `docs/single_round2_layout.json`).
A saved layout moves once, no prompt (`SingleLayout.migrateRound2`, saved version 3): the cast cluster and the chat take the default's,
a dock in their way the default's place, the fight's Wings pulled in to the default's -48. The final sheet of the real build:
`C:/dsf-work/r1553-shots/single2/final_sheet.png` (`SingleRound2ShotsTest.round2Built`, `tools/render_single_round2.py`); the mockups:
`.../single2/sheet.png`.

Where each piece lives:

| Piece | Code |
|---|---|
| One cluster bottom right, its page tab in it | `SinglePlayLayout.plan` (round 2), `SingleVision.R2_*`, `CastStripView.pageTab` / `onPage` / `roundSlots`, `HomeView.dockCastPage` |
| The page swap (touch only) | a tap on the tab, or a sideways swipe of 48 px or more on the cluster (`CastStripView`) |
| The chat bottom left | the baked default (456 wide, Small 22) |
| The row's bigger buttons | `SingleMenu.discD` / `iconD` / `pitch`, `SingleMenuView.drawRow` (the dark disc, every name) |
| The chat sheet (D-pad Left) | `CompanionHost.chatSheetSet` (Home's dock hold: B closes, L / R step the chips), `SingleLook.sheetOf`, `SinglePlayLayout.sheet`, `SingleDocks.SheetView`, `SingleRound2.chatHead` / `CHIPS`, `HomeView.sheetChip` |
| The map sheet (D-pad Right) | Home's map module (its keys, its B) shown as the sheet: `CompanionHost.singleSheet`, `HomeView.sheetSide`, `SingleRound2.mapSide` |
| One motion | `menuHomeStage` (A on the swirl drops the row), `barSelect.onOpenChanged` (the Wings' code first, the cursor on the last room) |

## The bug (fixed): the swirl's B and its "progress bar"

- The DS menu's swirl is the bar's own disc (`Strip.drawDiscAt`). With the row up out of a fight, `SingleMenu.swirlRed` gave `null`,
  so the disc fell back to the bottom screen's rule: B leads Home (`bGoesHome`, set from the interact route) or the bar cursor holds the
  controller (`barB`). The disc then flowed red and wore the B glyph.
- The "progress bar" is the B glyph's own art: a white pad glyph with a part-ring round it, sitting on the button's lower left. It reads as
  a progress arc on the top screen.
- Fix: out of a fight the swirl never wears B on the top screen - the row, a room, and the play docks' hub (`swirlRed` gives false;
  `CompanionHost` sets `menuRed = false` outside the menu in single screen mode). In a fight it is red with B, as before.
- Tests: `SingleMenuSwirlShotsTest` (the real disc with the host's state: no B out of a fight, B in one), `SingleMenuTest`.

## 1. The cast cluster bottom right (one cluster, 4 square slots, two pages)

- One cluster, 216 x 216 at (1688, 848), its 4 slots SQUARE and 96 px (were 76 round), on the glass plate. Page 1 = slots 1-4, page 2 =
  slots 5-8 (the bar's own two halves: the same cells, layers, cooldowns, shades, cast outline).
- The page tab sits just above it (1688, 808, 216 x 32): two dots (the page lit gold), "1-4" / "5-8", an arrow at each end.
- Combat: the Wings pull in 48 px (spread -48, was -32) so they keep 16 px off the cluster.

Swap control (options):
1. **Touch only (recommended):** a tap on the tab, or a sideways swipe on the cluster, swaps the 4 shown (a 160 ms slide). No pad
   button is taken: the tap-to-cast bar is touch already, and every pad button is a combat button.
2. Touch, plus L3 (left stick press) swaps it: quick in a fight, but L3 may be bound in the game.
3. Touch, plus the page follows the fight: page 1 out of combat, page 2 in a fight (no swap needed for most players).

## 2. The chat bottom left

- Home: 16, 784, 456 x 280 (wider than 1.0's 376), its text one step down: Small 22 px. See-through as now.
- Combat: 16, 664, 456 x 176, above the Wings (their left half reaches x 248 at spread -48).

Options:
1. **456 wide, Small 22 (recommended).**
2. 520 wide, Small 22 (more of each line; the Wings at rest come within 48 px).
3. 456 wide, Medium 26 (the size as now, only moved and wider).

## 3. The Home menu's room buttons

- Discs 116 px (the lit one 132; were 96 / 112), the pictures 78 px (92 lit; were 62 / 76), a 136 px pitch (was 128).
- A dark SHEET disc under every plate (contrast over a bright game), every room's name under its disc (Small 22), the lit room's name
  Title 30 as now.

Options:
1. **Bigger discs, the dark ground, every name (recommended).**
2. Bigger discs and the dark ground, the lit name only (as now).
3. Two rows of 6 above the swirl at 132 px (bigger still, but the row covers more of the game).

## 4. D-pad Left / Right from Home

What they do now: Right = Home's map module (the bottom screen's whole Home page with its map full: the map, its buffs / debuffs page,
the mail and Calendar stops), Left = the Chat room (the bottom screen's room drawn on the stage). Both are bottom-screen views shown
unchanged on the top screen.

Proposed top-screen forms, built from the docked pieces in the vision's tokens (glass, ink edge, type scale, no auto-fit):
- **Left: the chat sheet.** The docked chat grows from its own box to 16, 216, 792 x 848 (the left half under the party list), its
  lines at Small 22, channel chips over it (All, Guild, Party, Whisper, Say, Trade; L / R step them), B back. A reply goes by the
  game's own chat box (as now) or hold to talk.
- **Right: the map sheet.** The docked map grows to a 16:9 1400 x 792 pane (16, 136), the buffs / debuffs grid, Mail and Calendar in a
  glass column beside it (1432, 136, 472 x 792) - the D-pad walks them as on the bottom screen; B back.
- Both dim the game 0.30, fade the Wings and step the cluster back, as the menu does.

Options:
1. **The chat sheet and the map sheet as above (recommended).**
2. Left / Right open the Chat room and the Map room on the full-width stage (their own 16:9 passes, like Bags).
3. Left / Right do nothing in single screen mode (the game's own D-pad); chat and map only from the row or a touch on their docks.

## 5. The Down menu and Home: one motion

What is clumsy now:
- A on the row's swirl opens Home's bottom-screen page on the stage: a second page with its own unfold (240 ms); B folds it back (200 ms)
  and the row comes back after a hold (FOLD_HOLD_MS 260 ms) - three motions for one step back.
- The dim steps 0.30 (the row) -> 0.40 (Home's stage) -> 0.30, and the cluster 30 % -> 18 % -> 30 %: the game pulses behind it.
- The Wings' fade code is sent after the look changes (~300 ms of taps), so the Wings fade late, after the row is up.
- The swirl wore B (fixed above).

Proposed (frames on the sheet):
- Home IS the game with its docks. Down, or a tap on the swirl: the row rises in ONE 200 ms motion with the dim, the Wings' fade and the
  docks stepping back on the same curve. B, or A on the swirl: it drops in 180 ms and everything comes back at once.
- The cursor remembers the last room (not Home).
- The Wings' code is sent first, before the row's look, so the fade starts with it.

Options:
1. **Home = the game; one motion each way (recommended).**
2. Keep A on the swirl as a Home card: a small glass card out of the swirl (XP, gold, mail, Calendar, the focused quest), not the bottom
   screen's page; one dim level 0.30 throughout.
3. Keep Home's stage as now, with the timings fixed (one dim level, no hold, the Wings' code first).

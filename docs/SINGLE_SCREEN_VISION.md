# Single screen mode: the top-screen vision (approved 2026-12-01, built)

The user, 2026-11-30, on test 1549: "Right now my main issue with the single screen mode is when you reuse things that were
specifically meant to fit in the bottom screen without adjusting on the top screen. Things like the background opacity, or dynamic
sizing of text. Or like the home row bar, it just doesn't make sense nor look good in single screen mode. And then when you hit the
home menu it looks good but the controller needs to fade out in the background. It needs a complete full vision that works together
like the ds mode does".

His picks on the first sheet, 2026-12-01:
1. The home row bar gives way to the **swirl hub**: one round button that opens a ring of the home shortcuts, at the **bottom centre**.
2. Instead of the two corner buttons: "two 2x2 tap to cast cluster grids that is just the tap to cast bar but instead its 2x2 buttons
   in the corners makes more sense".
3. When a menu opens, the Wings **fade out** (not lift).
4. Dim behind a menu 0.30, behind a room 0.40; our controller steps back (30 % / 18 %); 180 ms fades; no blur.
5. The layout editor's text size: three steps (Small / Medium / Large) tied to the type scale.
6. His saved layout: "no prompt needed we just need to find a good default". One baked default, no offer prompt.

The user approved the second sheet (2026-12-01) and answered its options: the clusters on "One see-through plate", "176 px, 76 px
slots"; in a fight the clusters "Follow the setting" (In combat: Hide / Stay); the party rows "Split around the swirl: rows part left
and right, leaving a gap for the swirl"; every other option (a) as drawn.

**Built.** `SingleVision.on` is switched on by `CompanionHost.singlePlayWire` for a single-screen host and off at its end; two screens
never see it (every DS-mode pixel test unchanged). The baked default is `companion/app/src/main/assets/companion/single_layout_default.json`
(= `docs/single_vision_layout.json`). The final sheet of the real build: `C:/dsf-work/r1550-shots/single-polish3/final_sheet.png`
(`SingleVisionShotsTest.theVisionBuilt`, `tools/render_single_vision.py`). The first two sheets: `.../single-polish/vision_sheet.png`,
`.../single-polish2/vision_sheet2.png`.

Where each piece lives in the build:

| Piece | Code |
|---|---|
| Tokens (surfaces, type, dims, motion, clusters, swirl, text steps) | `SingleVision` |
| The arrangement (clusters, swirl hub, no row, no cast button) | `SinglePlayLayout.plan(vision = true, castHidden)`, `Piece.CAST_R`, `SingleLayout.Part.CAST_R` |
| The clusters | Home's two split halves (`HomeView.lendToDocks(.., castR)`), `CastStripView.grid` / `glass` (round slots, the icon masked to the circle) |
| The swirl hub | `SingleDocks.CornerButton` drawing `SingleHomeDock.draw` (SHEET disc, XP ring, Strip's swirl) |
| The controller behind a menu | `SingleDocks.stepBack` / `unstep` (180 ms, 30 % / 18 %, 0.96), `HomeView.reclaimFromDocks(keepCast)` |
| The dims | `SingleLook.of(i, vision)`: the DS menu's row 0.30, a room or Home's stage 0.40 |
| A 16:9 room's stage | `SingleMenu.stageFor`: the full width (16..1904) on the layout's top and foot |
| The DS menu's stage look | `SingleMenuView.drawStage`: SOLID with the ink edge (a fight keeps its red rim) |
| The Wings' fade | app: `PadMapModel.P4_WINGS_FADE` = 28, `CompanionHost.wingsFadeSet`; add-on: Book b93, PadMap m215 (`mu`), ActionBar nbar40 |
| The party rows | Hub hub85: under the HUD in single screen mode, the two columns part 64 px either side of the middle |
| The hint plate | `UiKit.singleHintFit`: one size, ellipsis, no auto-fit |
| The editor | `SingleEditModel` (text steps, no Text - / Text +, no cast button / home row pieces), `SingleEditView` (sheet panel, step chips) |
| The default and the migration | `SingleLayout.migrate` (once, no prompt), `SingleLayoutStore.init` (`v` = 2) |

## 1. Audit: what single mode borrows from the bottom screen

The bottom screen is an opaque 1240 x 1080 page. The top screen is the live game. The table lists every piece that was moved up
without being redesigned.

| Piece | Built for the bottom screen | What goes wrong over the game |
|---|---|---|
| Chat (Home's chat pane, lent) | `UiKit.module` well. Single mode swaps in `dockWell`: fill alpha 56, metal ring alpha 150. Text 26 x the editor's multiplier. | The world / Battle.net notice plates inside it stay opaque. The editor allows any size from 0.5x to 2x, so the user ended up with 24 px. |
| Map | Opaque map art in a well, with the metal `ring_square` edge. | The dock edge is drawn at alpha 255, heavier than the chat's 150. Its labels are fixed at 25 / 21 / 34 px and the editor cannot size them. |
| Focused quest card | `UiKit.questCard`. Docked it uses `CARD_ALPHA` 110 for the fill *and* the metal ring, plus a black gradient band (about 80). | That is a third opacity, different from the chat's and the party list's. The dock is always the map's height (`SinglePlayLayout.plan`), so the card's plate is 320 px tall with empty space under one objective. `dockFold` is set but never drawn. |
| Party mode's list | `dockWell` (56 / 150), plates at `PLATE_ALPHA` 96. | The class stripe, the note plate (alpha 225) and the Select tab art stay opaque. |
| Home row | The host's own `Strip`: a 1240 x 145 opaque `Theme.panel` band with the XP track, drawn at 0.7 (868 x 102). | A full-width opaque bar along the bottom over the game, where the Wings and the HUD stand. The fallback icon set draws square frames. It is a bottom-screen object, not a top-screen one. |
| Corner buttons | 72 px. Left: dark disc, spellbook icon, `frame_circle` ring art. Right: Strip's Home disc, no ring. | The two buttons look different. The user's saved sizes are 72 and 112. |
| Tap-to-cast bar | `CastStripView`: an opaque `UiKit.module` well (alpha 255), square slots (radius 4) with `ring_square` rings. | It opens out of a round button into a square, opaque bar. |
| Hint plate | Near-opaque plate (alpha 232) with a bronze edge. | Its text auto-fits: one line from 26 down to 22, then two lines down to a 14 px floor, so sizes drift. |
| DS menu | A stage of fill 242 with a bronze edge, a dark band 0 -> 225 under the row, dim 0.55. | The menu looks good. Behind it, though, the Wings stay at full strength under a heavy dim, and the corner buttons vanish abruptly instead of stepping back. The user's stage (824 x 720) is narrower than a fallback room drawn at its scale (923 px), so rooms overflow it. |
| Chat zoom | `SingleFade.zoomFit` grows from the chat dock's box to the centred `SingleScreen.panelBox` (340, 0, 1580, 1080). | The Chat and Quests rooms are drawn on the DS menu stage, not in that panel. The zoom ends in the wrong box and the stage then unfolds a second time. The content starts at alpha 0, so there is no picture of the pane in the growing box (the bottom screen hands its pane picture over). |
| Map zoom | Opens Home's page with its map module full, in the 1240 panel. | That is the bottom screen's whole Home page, including its opaque ground and its row, centred over the game. |
| Rooms | The rooms column keeps its opaque `Tok.INK` ground. Dim 0.55. | Fine for a takeover. But every state dims to 0.55, so the menu, the rooms, the NPC windows and the pause wheel all feel equally heavy. |
| Breath bar | The game's bar art. Its label is the bar's height x 0.66 x the editor's multiplier. | Its 17 px label is off any scale. It is the game's art, so it is left alone. |

In short:
- there are **six** opacities over the game (56, 96, 110, 150, 232, 255);
- there are **two** edge treatments (the metal ring and a bronze stroke);
- text comes from **four** places (fixed px, an editor multiplier, auto-fit, height-scaled);
- **one** bottom-screen bar (the home row) sits whole on the top screen.

## 2. The design system

### Surfaces: every opacity over the game

One tint, rgb(12, 10, 8), warm near-black, at four levels. Nothing else of ours draws a ground over the game.

| Level | Alpha | Used for |
|---|---|---|
| GLASS | 84 (33 %) | Every play dock: chat, party list, quest card; the two cast clusters' plates |
| PLATE | 120 | A row inside a dock (a party member's plate, a chat notice); the editor's unlit text steps |
| SHEET | 200 | Short-lived plates (the hint plate, hold to talk's pop-up); the swirl hub's ground disc; the layout editor's panel |
| SOLID | 242 | A takeover: the DS menu's stage with a room on it |

Per surface:

| Surface | Fill | Edge | Notes |
|---|---|---|---|
| Chat, party list, quest card | GLASS | ink edge | the quest dock hugs its card (no empty plate under one objective) |
| Map | its own picture | ink edge | |
| Cast clusters | GLASS plate; each slot a dark disc (Theme.ink, 230) | the plate's ink edge; each slot the round `cast/frame_circle` ring | |
| Swirl hub | SHEET disc | ink edge; the gold XP ring (6 px) inside it | the swirl art itself is Strip's disc |
| Hint plate | SHEET | ink edge | |
| Layout editor panel | SHEET | ink edge | |
| DS menu stage | SOLID | ink edge | the row's discs as shipped |
| Game dim | black at 0 / 0.30 / 0.40 | | see States |

- **Corner:** one radius, 12 px, for every plate, well, stage and zoom box. Slots and the hub are round.
- **Edge (the ink edge):** a 2 px dark outline (alpha 170) with a 1 px warm gold hairline inside it (alpha 80). No metal `ring_square`
  and no bronze stroke on the top screen.
- **Words over glass:** a soft shadow (radius 4, dy 1.5).
- **Blur:** none (the user's pick).

### Type: three sizes, no auto-fit

- Exactly **TITLE 30, BODY 26, SMALL 22** px at 1080 lines. Nothing between, nothing smaller.
- No auto-fit, shrink-to-fit or height scaling on the top screen. A long line is cut with an ellipsis; a long list shows fewer rows
  or scrolls. That covers the hint plate (one size, 26) and the editor's controls line (22; it was 17 shrinking to 11).
- Explore: BODY for chat lines, party names and quest objectives. Combat: SMALL for the chat and the folded quest card; the party list
  stays BODY. The DS menu's labels are TITLE.
- The breath bar's 17 px label belongs to the game's bar art, so it is left alone.

### The editor's text control

- Three steps, **Small 22 / Medium 26 / Large 30** (`SingleVision.TextStep`): a row of three chips in the editor's panel, each written
  at its own size, the picked piece's step lit gold. L3 / R3 step down / up (held at the ends). The "Text -" and "Text +" buttons go.
- A saved free size lands on its nearest step; exactly halfway goes up (the user's 24 px chat becomes Medium).
- A piece with no text of its own (map, clusters, swirl) shows the chips dimmed.

## 3. Layout (1920 x 1080; 16 px from the edges; every edge on the 8 px grid)

File: `docs/single_vision_layout.json` (the editor's export format). `cast` is the left cluster; `cast_r` is a new key for the right
cluster (the build adds it as a piece the editor can reach); `btn_r` is the swirl hub; `btn_l` and `row` are gone.

| Piece | Explore (Home) | Combat | Theirs (1549, Home) |
|---|---|---|---|
| Party | 16, 16, 440 x 240 | 16, 16, 440 x 320 | 440 x 140 |
| Map | 1536, 16, 368 x 320 | 1576, 16, 328 x 272 | same |
| Quest card | 1536, 344, 368 x 112, 26 px | 1576, 296, 328 x 88, 22 px | 1536, 328, 368 x 200, 23 px |
| Chat | 16, 608, 376 x 264, 26 px | 16, 600, 328 x 168, 22 px | 16, 696, 376 x 264, 24 px |
| Cast cluster, left (slots 1-4) | 16, 888, 176 x 176 | same | (the bar: 16, 784, 320 x 280) |
| Cast cluster, right (slots 5-8) | 1728, 888, 176 x 176 | same | none |
| Swirl hub | 912, 968, 96 x 96 (bottom centre) | same | 904, 952, 112 |
| Cast button / home row | gone | gone | 16, 992, 72 / 408, 1016, 1096 x 48 |
| DS menu stage | 480, 40, 960 x 720 (a 16:9 room: 16, 40, 1888 x 720) | same | 568, 40, 824 x 720 |
| Wings | spread -128, lift -40 | spread -32, lift 0 | -128 / -88; 0 / 0 |

- The chat ends 16 px above the left cluster in both tabs. The clusters keep 40 px or more from the Wings; Combat's spread -32 buys
  that (at 0 the Wings' outer edges reach x 200 / 1720, 8 px from the clusters).
- The swirl's middle is the DS menu hub's x (960). The hub sits 48 px higher (y 968 vs 1016) and grows from 96 to 168 as the ring
  rises, so the ring opens out of the button itself.
- Party mode's Hub rows under the HUD part round the swirl in single screen mode (Hub hub85: the left column ends 64 px left of the
  middle, the right one starts 64 px right of it), so the 96 px hub has 16 px each side.

## 4. The cast clusters

- **What they are:** the tap-to-cast bar's own 8 slots as its two split halves (Movable Home P2's `splitHalf` 1 and 2), each laid as a
  2 x 2 grid (`CastStripModel.gridBox`). Slots 1-4 bottom left, 5-8 bottom right, reading order (1 2 over 3 4; 5 6 over 7 8).
- **Unchanged from the bar:**
  - the same `castbar` cells and taps (one tap = slot index 0..7 through TapBridge);
  - the fight and party layers (`shownSlot`) and the Controller room's Cast bar tab for assigning them;
  - item counts and rank badges;
  - the cooldown sweep, with seconds for 2 s or more and none for the GCD;
  - the shades (grey unusable, red out of range, blue not enough power);
  - the gold cast outline while a cast runs, the red refused flash, the press dip.
- **What changes:** round slots, 76 px, 8 px apart, 8 px in from a 176 px GLASS plate; the outline, the flash and the sweep follow the
  circle. No scrolling and no edge arrows (a cluster shows all four of its slots).
- **Settings:** single mode always lays the clusters; the bar's side setting (Left / Right / Both / Off) is a bottom-screen setting and
  does not move them. Its "In combat: Hide" is honoured (the clusters fade out in a fight, 140 ms) unless Party mode keeps them, as the
  bar does now.

## 5. The swirl hub and its ring

- At rest: one 96 px round button at the bottom centre, Strip's swirl on a SHEET disc, the XP track as a gold ring round it.
- A tap on it, D-pad Down or Home opens the **ring**: the DS menu's row (the home shortcuts in the user's bar order, the swirl in the
  middle, the lit room's name under it) rising out of the button (`SingleMenu.riseFrom` with the swirl's box), 200 ms. There is one bar
  on the top screen: the resting button and the menu's hub are the same object.
- In a fight the ring opens the same way; the edges pulse red and the swirl carries B (B goes straight back to the game), as shipped.

## 6. States

| State | Game dim | Wings | Our clusters | Docks | Comes in |
|---|---|---|---|---|---|
| Explore | 0 | 100 % | 100 % | Explore boxes | glide 200 ms from Combat |
| Combat | 0 | 100 % | 100 % (or Hide in combat) | Combat boxes | glide 240 ms |
| Ring / Home menu | 0.30 | **0, faded out** | 30 %, scale 0.96 | fade out 140 ms | the ring rises out of the swirl, 200 ms |
| Ring in a fight | 0.30 + red edges | 0 | 30 % | fade out | the same; the swirl carries B |
| A room | 0.40 | 0 | 18 %, scale 0.96 | gone | unfolds from its disc, 240 ms |
| Chat / map zoom | 0.40 | 0 | 18 % | the piece grows, the others fade | from the piece's own box to the stage, 240 ms |

- The dim, the Wings' fade and the clusters' step back run together, **180 ms** both ways, on `Motion.curve()`.
- No blur. No piece pops: a piece fades in where it stands (160 ms) or grows from its source box.
- **The Wings' fade: page-4 code 28** (`PadMapModel.P4_WINGS_FADE`; free on 1550 were 2-10, 15, 28-37), then the next padtab column:
  1 = a menu is up, 0 = none. Book b93 hands it to PadMap m215 (`menuFade`, in memory only, said back in dpadState's `mu`, only while
  single screen mode is on); ActionBar nbar40 fades our Wings to 0 over 0.18 s and back, their place untouched. The app sends it on
  every menu edge (in fights too: display only) and re-sends until `mu` agrees. It does not touch the casting-outline code.

### Motion

| Use | Time |
|---|---|
| Curve | `Motion.curve()` (0.4, 0, 0.2, 1) for everything |
| Opening (unfold, zoom) | 240 ms; the ring's rise 200 ms |
| Closing | 200 ms |
| Fade in / out | 160 / 140 ms |
| Dim, Wings, clusters | 180 ms |
| Combat glide | 240 in, 200 out |
| Stagger between neighbours | 12 ms |

## 7. The baked default (no prompt)

- `single_layout_default.json` = `docs/single_vision_layout.json` as approved. It is the rule's layout for everyone; there is no
  "use the new default" offer.
- From the user's 1549 layout it keeps: the chat bottom left at his 376 x 264, the map at his exact boxes (both tabs), the party top
  left, his combat chat and map, Home's Wings spread -128, the swirl at the bottom centre.
- It changes: the party list tall enough for 4 rows; the quest card under the map in one column, hugging its card; the chat 88 px
  higher to sit over the left cluster; text on the scale (24 -> 26, 23 -> 26, 21 -> 22); the cluster corners; the stage 960 wide;
  Home's Wings lift -40 (his -88 sits lower); Combat's Wings spread -32.
- A player who saved a layout keeps it, migrated once: the `cast` and `btn_l` boxes become the clusters' default boxes (the old bar's
  box is no 2 x 2 shape), `row` is dropped, text multipliers snap to their nearest step.

## 8. Open after the build

- The DS menu's own row (its discs, the lit room's name) is as shipped; the ring's shape stays the shallow arc (the user's option a).
- The pause wheel, NPC windows and quick wheels keep their own dims (0.55 / 0.25); only the DS menu's row, rooms and Home's stage use
  0.30 / 0.40.
- The party rows part round the screen's middle: a swirl moved elsewhere in the editor leaves the gap where it was.
- The add-on set is not bumped here (the integration's set bump ships the changed add-on files; their md5s are regenerated).
- Rooms drawn on the stage still read at the stage's scale (k 0.744): their own 16:9 passes, one room at a time.

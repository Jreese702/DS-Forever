# Single screen mode: the top-screen vision (proposed, for approval)

The user, 2026-11-30, on test 1549: "Right now my main issue with the single screen mode is when you reuse things that were
specifically meant to fit in the bottom screen without adjusting on the top screen. Things like the background opacity, or dynamic
sizing of text. Or like the home row bar, it just doesn't make sense nor look good in single screen mode. And then when you hit the
home menu it looks good but the controller needs to fade out in the background. It needs a complete full vision that works together
like the ds mode does".

This is the design, not the build. The tokens are in `SingleVision.kt`. The mockups use the real views, with `SingleVision.on`
switched on in the tests only (`SingleVisionShotsTest`, `tools/render_single_vision.py`). The sheet is at
`C:/dsf-work/r1550-shots/single-polish/vision_sheet.png`. Nothing changes in the shipped app until the user approves.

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

### Surfaces

| Level | Alpha (over the game) | Used for |
|---|---|---|
| GLASS | 84 (33 %) | Every play dock: chat, party list, quest card, tap-to-cast bar |
| PLATE | 120 | A row inside a dock: a party member's plate, a chat notice |
| SHEET | 200 | Short-lived plates: the hint plate, hold to talk's pop-up |
| SOLID | 242 | A takeover: the DS menu stage with a room on it |

- **Tint:** one tint, rgb(12, 10, 8), warm near-black.
- **Corner:** one radius, 12 px (SingleType.R), for every plate, well, stage and zoom box.
- **Edge:** one ink edge. A 2 px dark outline (alpha 170) with a 1 px warm gold hairline inside it (alpha 80). This is the ink line of our
  top HUD; the Wings and the top cast bar already use dark outlines and gold. The metal `ring_square` is not used on the top screen.
- **Text:** words over glass get a soft shadow (radius 4, dy 1.5).
- **Map:** the map keeps its own picture inside the same ink edge.
- **Blur:** none in this pass. Android's cross-window blur is not on every device and costs GPU on the Thor. It is listed as a decision.

### Type

- Exactly SingleType's three sizes: **TITLE 30, BODY 26, SMALL 22** px at 1080 lines.
- No auto-fit, shrink-to-fit or height scaling on the top screen. A long line is cut with an ellipsis; a long list shows fewer rows or
  scrolls.
- Explore (out of combat) uses BODY for chat lines, party names and quest objectives. Combat uses SMALL for the chat and the folded quest
  title. The party list stays BODY, because it is what you read in a fight.
- The editor's text control steps between the three sizes (`SingleVision.nearest`) instead of a free 0.5x to 2x multiplier.

### Layout (1920 x 1080, 16 px from the edges, every edge on the 8 px grid)

This keeps the user's corners and sizes: chat on the left, map and quest top right, party top left, corner buttons bottom left and right,
no Nintendo bar. File: `docs/single_vision_layout.json` (the editor's export format).

| Piece | Explore (Home) | Combat | Theirs (1549, Home / Combat) |
|---|---|---|---|
| Party | 16, 16, 440 x 240 (the whole party, 4 rows) | 16, 16, 440 x 320 (the fight rows are taller) | 440 x 140, cutting the list after 2 rows / same |
| Map | 1536, 16, 368 x 320 | 1576, 16, 328 x 272 | same / same |
| Quest card | 1536, 344, 368 x 112 (its own height, 108) | 1576, 296, 328 x 88 (folded) | 1536, 328 (on the map) / 1568, 288, 336 wide |
| Chat | 16, 704, 376 x 264, 26 px | 16, 600, 328 x 168, 22 px | 16, 696, 376 x 264, 24 px / 16, 600, 328 x 168, 22 px |
| Tap-to-cast bar | 112, 976, 304 x 88, beside its button | same | 16, 784, 320 x 280, over the chat / 16, 832, 264 x 232 |
| Cast button (left) | 16, 976, 88 x 88 | same | 16, 992, 72 / the rule's 72 |
| Swirl button (right) | 1816, 976, 88 x 88 | same | 904, 952, 112 (centre, on the row) / 920, 992, 72 |
| Home row | gone (see 4) | gone | 408, 1016, 1096 x 48 |
| DS menu stage | 480, 40, 960 x 720 for a page room; 16, 40, 1888 x 720 for a 16:9 room (Bags, Character, Spellbook) and the map | same | 568, 40, 824 x 720 / 464, 80, 952 x 752 |
| Wings | spread -128 (theirs), lift -40 | 0 / 0 | spread -128, lift -88 / 0 / 0 |

Notes on the layout:
- **What changed from theirs:**
  - the quest card no longer runs into the map;
  - the cast bar no longer covers the chat;
  - the corner buttons match;
  - text is 26 / 22 only;
  - map and quest share one column in each tab.
- **Combat as a calm Home:**
  - every piece keeps its anchored edges (right column right, left column left, the buttons on one foot line);
  - pieces only shrink;
  - nothing crosses the screen.
- **The Wings:**
  - Home keeps the user's pull-in (-128). The saved setting is lift -88, which moves the Wings *down*, not up.
  - The proposal lifts them to -40, putting their middle on the fight spot's line (about y 911 vs 913).
  - Entering a fight then only spreads and grows them; there is no vertical jump.
- **The DS menu stage:**
  - A page room uses a 960 x 720 box, centred. That is close to the user's own Combat stage (952 x 752), and it is the narrowest box
    in which a fallback room (1240 x 0.744 = 923 px) fits.
  - A 16:9 room (Bags, Character, the Spellbook) and the zoomed map keep the same top and foot but use the full width.
  - It is the same in both tabs.
- **Found while rendering:** with the user's saved stage (824 wide), Bags' 16:9 page is narrower than its own grid column. Its tooltip
  column's width goes negative, and `StaticLayout` throws (`Layout: -159 < 0`, from `UiKit.tooltip` via `BagsView.CtlLayer`).
  - On the device that is a crash when opening Bags with this layout.
  - The build pass must give a 16:9 room a minimum stage width, or fall back to the plain page.
- **Room text:** every room on the stage is drawn at the stage's scale (720 high: k 0.744), so its 26 px body reads at 19 px. The Chat
  room's log (15 sp) reads smaller still. This is the remaining type issue. The rooms' own 16:9 passes, one room at a time, are where it
  gets fixed; the docks and the menu row are already on the scale.

### States

| State | Game dim | Controller (Wings + corner buttons) | Docks | Comes in |
|---|---|---|---|---|
| Explore | 0 | 100 % | shown, Explore boxes | glide 200 ms from Combat |
| Combat | 0 | 100 % | shown, Combat boxes; red edge flash; B on the swirl is red | glide 240 ms |
| Home menu open | 0.30 | 30 %, softened | fade out 140 ms | the row rises out of the swirl button (200 ms) |
| A room open | 0.40 | 18 % | gone | unfolds from its disc on the row (240 ms) |
| Chat zoom | 0.40 | 18 % | the chat grows; the others fade | the chat's own box -> the stage (240 ms), the pane picture hands over to the room between 35 % and 80 % |
| Map zoom | 0.40 | 18 % | the map grows; the others fade | the map's own box -> the stage, the map itself, wide |

- Every state goes back the way it came, using the close times.
- The dim and the controller fade run together, 180 ms both ways.
- No piece pops: a piece that appears fades in where it stands (160 ms), or slides / grows from its source box.
- The shipped 0.55 dim becomes 0.30 for the menu and 0.40 for rooms. The menu reads as being *over* the game, not replacing it.

### Motion: one language, the bottom screen's

| Use | Time | Notes |
|---|---|---|
| Curve | — | `Motion.curve()` (0.4, 0, 0.2, 1) for everything |
| Opening (zoom, unfold, slide-out) | 240 ms | MODULE_OPEN |
| Closing | 200 ms | MODULE_CLOSE |
| Fade in / out | 160 / 140 ms | |
| Dim and controller fade | 180 ms | |
| Combat glide | 240 in, 200 out | |
| Stagger between neighbours | 12 ms | |

- **Zooms** always start from the piece's *own current box* (`SingleDocks.boxNow`). They end on the box where the room is actually drawn,
  which is the DS menu stage. One scale, bottom-left anchored (`SingleFade.zoomFit`), clipped to the 12 px corner. They carry the pane's
  own picture until it hands over, as `CompanionHost.glideInto` does on the bottom screen.

## 3. The controller behind the Home menu

- When the menu (or a room, or a zoom) opens, the Wings and our two corner buttons step back: alpha 0.30 (0.18 for a room) and slightly
  softened. The game dims to 0.30.
- On close they come back in the same 180 ms.
- The corner buttons are ours, so the app fades them directly.
- The Wings are the add-on's. The add-on already has a dip: `NB.TOP.DIP` 0.35, used when its own top chat is up (ActionBar `NB.topApply`).
  It needs one page-4 code from the app (free codes: 2-10, 15, 28-37) to say "a menu is up". That is a small PadMap / ActionBar change.
  It does not touch the casting-outline code.

## 4. The home row: three top-screen replacements

All three use the same round room pictures: the bar's own `ricon_*` art on a glass disc with the ink edge, with no squares. The XP track
becomes a round gauge.

1. **Swirl hub (recommended).**
   - No resting row at all. The swirl button carries a thin gold XP ring.
   - A tap or D-pad Down raises the DS menu's row straight out of the swirl button (the frames are on the sheet).
   - The resting row and the DS menu become one object, so there are no two versions of the same bar. The bottom centre stays free for
     the Wings and the HUD.
2. **Slim dock.** Out of fights, a glass dock 88 px tall grows left out of the swirl along the bottom edge. Its round icons are 64 px
   with a 76 px step, and the XP shows as a hairline on its top. It slides back into the swirl when a fight starts.
3. **Corner arc.** The rooms stand on a quarter arc (radius 460; twelve rooms need that much room at 64 px each) round the swirl, out of fights or on a tap, with the XP ring on the
   swirl. It is quick for a finger, but it covers more of the bottom-right of the game.

Why 1:
- The user's own layout moved the swirl to the middle of the row: he was rebuilding the bottom screen's bar, whose middle *is* the
  swirl.
- On the top screen the DS menu's row already is that bar: the same swirl in the middle, the same round rooms. It rises from where the
  swirl sits.
- Option 1 keeps one bar, made for the top screen, with nothing parked over the game.

## 5. Decisions for the user

1. **Home row:**
   - (a) swirl hub (recommended);
   - (b) slim dock;
   - (c) corner arc.
2. **Swirl button place:**
   - (a) bottom-right corner, matching the cast button (recommended);
   - (b) bottom centre, as saved in 1549.
3. **Corner button size:**
   - (a) both 88 (recommended);
   - (b) both 112, the swirl's saved size;
   - (c) 72 / 112 as saved.
4. **Wings out of combat:**
   - (a) on the fight's line, lift -40 (recommended);
   - (b) as saved, lift -88, which is lower.
5. **Dim behind the menu:**
   - (a) 0.30 menu / 0.40 room (recommended);
   - (b) keep 0.55.
6. **Background blur behind docks and menus:**
   - (a) none, tint only (recommended);
   - (b) window blur where the device supports it.
7. **Editor text control:**
   - (a) three steps, TITLE / BODY / SMALL (recommended);
   - (b) keep the free multiplier.
8. **The user's Thor:**
   - (a) offer "Use the new default" once in the editor (recommended);
   - (b) keep their saved layout until they press Reset on each tab.

## 6. What the build pass will do (after approval)

- Switch `SingleVision.on` for single mode, then remove the flag.
- Hug the quest dock to its card (`dockQuestH`).
- Wire the home row choice and fade the controller (the corner buttons, plus one add-on page-4 code for the Wings).
- Point the chat and map zooms at the stage box, with the pane picture handing over.
- Snap the editor's text to the scale.
- Bake `single_layout_default.json` from the approved layout.
- Tests: no overlaps, grid, type scale, and zoom origin. `SingleVisionShotsTest.theProposedLayoutIsTidy` already checks the layout file.

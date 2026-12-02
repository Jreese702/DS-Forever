# Home modules: a refined module system

Branch `feat/home-modules-design` from int/1550 (with `fix/party-buffs-show` and PR 627 merged in). Phase 1 is BUILT on this branch
(section 11). The first mockup sheet, `C:/dsf-work/r1552-shots/modules/modules_sheet.png`, was drawn by a design-only test
(HomeModulesMockupShotsTest, commit 03145bb47, removed when the real build landed). The real build's pictures come from
`app/src/test/java/com/jrees/wowcompanion/HomeModulesShotsTest.kt` (`MODULES_BUILD_SHOTS=<dir>`, `HOME_LAYOUT_ART=<art root>`):
`C:/dsf-work/r1552-shots/modules-build/`.

## Why (the owner's words, 2026-12-01, test build 1550)

> "I dont see the buffs in my party bar? maybe we should change the buffs to be movable kind of like the quests bar, and make it so
> that I can move it to be embedded in the party bar, or the chat bar, or even have it as its own standalone module. in general I wonder
> if we should work on refining the module system a bit more so that we can add more modules. maybe to the right and left of the combat
> bar we add a + button and a garbage can to drage modules up into if I dont want to use them, then we can add more custom modules for
> things like DPS meters"

## 0. The missing buffs were a bug, not the design (fixed on `fix/party-buffs-show`)

`WowCompanion/Core.lua` core3 (PR 615, the heartbeat collected over several frames) has been in every build since int/1541. That
includes the published 1.0.43 and 1.0.44. In core3 the 15 s ticker calls `WC.heartbeatStaged()`, and that function never calls
`WC.snapshot("heartbeat")`. Every add-on that relies on the heartbeat to resend its document hooks `WC.snapshot`
(`hooksecurefunc(WC, "snapshot")`). So none of them have resent since core3: Auras, Character, Quests, Chat, Hub, Calendar, Social,
Professions, PvP, Group Finder, Interact, Dialogs, and ActionBar's state wrap. Auras now sends its document only when an aura changes.
Home treats an auras document older than 40 s as not live (`HomeAuras.live`), so 40 s after the last buff change it shows nothing. That
empties the small map's buff row and the hunter's party strip; the strip leaves an empty gap between you and your pet.

Fix (commit 725e04f3f, core4): the chain gets a sixth stage, in its own frame. It calls `WC.snapshot("heartbeat")` with `WC.hbRiding`
set. Core's own function body returns at once, so the hooked add-ons run as they did before core3. Tests are in `tools/test_combat_light.py`.

## 1. What Home's module system is today (read from int/1550)

- **The record** (`HomeLayout`, one per character, and one per edit tab: Out of combat / In combat / Party mode). Each module has its
  own field and its own enum of docks:
  - `chatSide`, `chatShare` (chat in one column, the map in the other)
  - `card: CardDock` (the quest card: on the map / above the chat / off)
  - `cast: CastDock` (the tap-to-cast bar: under / above a column, across, split, off)
  - `party: PartyDock` (the party list: top or foot of either column)
  - `rest` / `fight` (the band, which Edit Home calls "Combat bars")
- **The solver** (`HomeLayoutSolver`) has hand-written rules per module (CHAT_MIN / MAP_MIN, the bar first, the party list, and so on).
- **Edit Home** (`HomeEditModel` / `HomeEditView`):
  - Stops: CHAT, MAP, QUEST, DIVIDER, CAST, PARTY, the band's pencils, the room bar, Done.
  - `movable` = chat, map, quest card, cast bar, party list.
  - `removable` = quest card and cast bar only. A removable widget has a red X chip ("Remove?" first). Once removed, it waits in the
    ribbon's "+" and its Add tray.
  - Pad: A Move, X Options (the widget's menu), Y Size, B Done. A finger drags.
- **The band stays still** (the owner's ruling 2026-11-22, "What the hell is the dpad swapping buttons or clock move? ... remove that").
  In edit mode the band has no stops, no dim, no frame, no tag.
- **Buffs** are not a module. They are a row on the small map (`AuraPane`): buffs top left, debuffs bottom left, and a tap opens the
  list. The 1549 experiment ("Hunter pet buffs", `HomeSettings.petBuffs`) moves that row between a hunter and their pet. Data comes
  from the Character add-on's `auras` document (a8). In a fight it is hidden (the owner, 2026-11-19: "Just remove them during fights").
- **One screen mode** has its own pieces (`SingleLayout.Part`, `SinglePlayLayout`, `SingleEdit`). It lends Home's views
  (`HomeView.lendToDocks`) in a dock look (`dockGround`).
- **A damage meter exists as PR 627** (a contributor's, not merged). It reads `C_DamageMeter`, has `HomeLayout.meter` and
  `EditStop.METER`, and sits at the foot of a column. Its commit lists everything one more module costs today: a record field and
  JSON, a solver state, an edit stop and its motion key, a Settings tile, a ResetPlan entry, DocMemory, and tests in 5 files. **That
  cost is the reason to refine the system.**

## 2. The proposal: a module registry

### 2.1 One description per module (`HomeModuleSpec`)

| field | meaning |
|---|---|
| `id` | `party`, `chat`, `map`, `quest`, `cast`, `buffs`, `meter`, ... |
| `sizes` | S / M / L, each a height (or a row count) the solver respects |
| `docks` | the places it may go: `COL_TOP(col)`, `COL_FOOT(col)`, `ACROSS_TOP`, `ACROSS_FOOT`, `IN(hostId)` (embedded in another module), `ON_MAP` (Buffs' legacy row) |
| `removable` | may it go to the trash |
| `menu` | its X rows (what it shows, its size) |
| `single` | its one-screen piece, or none |
| `doc` | the add-on document it draws from (`auras`, `dmeter`, ...) |

### 2.2 The record

`HomeLayout` gains `mods: List<ModPlace(id, dock, size, on)>` for each tab (the "fully separate" tabs ruling stays). The six existing
modules keep their fields in phase 1, so a Classic record stays byte-identical and `HomePlacesGoldenTest` holds. New modules live only
in `mods`. The JSON writes `mods` only when it differs from the default, as PR 627 did for `meter`.

### 2.3 The solver

A column is an ordered stack: top-docked modules, then the column's flexible body (chat or map), then foot-docked modules. Each fixed
module takes its size's height. The flexible body takes the rest and never goes under CHAT_MIN / MAP_MIN. If a drop would break that,
the drop well turns red and the drop is refused, as today. Embedded modules (`IN(host)`) are laid by their host: Party adds a line,
Chat gives up its top line.

## 3. Edit mode: "+" and the trash (tiles 1–3)

**My reading of "the combat bar":** the band at the top of Home (the D-pad cluster, clock and face buttons). Edit Home's own word for
it is "Combat bars" (the tabs' "Combat bars" row). It has empty corners: x 0–220 on the left, x 990–1240 on the right. The owner said
"drag modules **up** into", and every module sits under the band. The other readings were the tap-to-cast bar's ends, or the ribbon
(where today's "+" is). A drag "up" rules out the ribbon; the tap-to-cast bar can be off Home.

- **Edit-only.** Both buttons appear only in edit mode. The band itself keeps the 11-22 ruling: nothing on it moves or wiggles.
- **"+"** sits in the band's left corner, the **trash** in its right corner. Today's ribbon "+" and Add tray fold into it.
- **Touch:**
  - Hold a widget; it shrinks and follows the finger. Over the trash, the bin's lid opens and it glows red, with the pill "Let go: off Home".
  - Let go and the page re-lays without that widget at once.
  - No "Remove?" step: "+" brings the widget back, and holding Done (Discard) undoes the whole session.
- **Pad** (Edit Home's grammar):
  - Up from the top widget reaches the band's row: Left = "+", Right = the trash.
  - Lifted widget (A): Up carries it to the band's row, Right puts it over the trash, A drops it there (removed). B puts it back.
  - X on a widget keeps a "Remove from Home" row as a second way, for pad users.
  - Y Size steps S → M → L on the selected widget (the solver refuses sizes that do not fit).
- **The picker** ("+", tile 3):
  - Lists the whole catalogue in two columns. Each card shows a miniature, the name, its docks, size chips, and a state: On Home /
    Off Home / New / Later.
  - A on an Off Home card adds the module at its default dock, already **lifted**, so the next D-pad presses place it.
  - Y picks the size; X picks where it goes.
  - A on an On Home card moves the cursor to that module.
  - B goes back.
- **Never removable:** the map (Home's anchor: the quest card rides on it and the map module lives there). Removing the chat is
  allowed; the map takes the whole width.

## 4. Buffs as a module (tiles 4–6)

**Shows:** your buffs (the game's order, weapon enchants first), stacks, and time left under each (yellow; white in the last minute).
Your debuffs sit to the right of a divider, edged in the dispel colour; this is the top screen's rule of buffs left, debuffs right.
Things that stay as today:
- Greyed under an aura lock.
- A tap opens today's buff list on that buff (Remove, out of combat).
- Hidden in a fight (the a8 rule). The module keeps its place and stays empty; see the owner's picks.
- Data: the `auras` document as it is, at most 32 buffs and 16 debuffs (`Auras.lua` MAX). No new reads.

| dock | sizes | what shows |
|---|---|---|
| **Its own module** (top / foot of either column, or across) | S one line + "+N" (~70 px); M two lines (~150 px); L two lines with names on a tap | as above |
| **In Party** | one line under **your** row, the well's full width (~66 px) | every class, solo too (your row is always there). The pet keeps its named cell |
| **In Chat** | S only: one line across the chat's top (~72 px, about two chat lines) | "+N" at the end; a tap opens the list over the chat |
| **On the map** (legacy, Classic default) | today's row | today's |

Why a line *under* your row rather than inside it: today's hunter strip gets about a quarter of the row. With 9 buffs that falls to
14 px icons on two lines (tile 5's inset, the real PartyModuleView). The "Hunter pet buffs" switch is replaced by Buffs → In Party.
When Buffs is docked anywhere other than the map, the map draws no buff row; its debuff row goes with it.

## 5. Module catalogue

| module | sizes | docks | removable | data |
|---|---|---|---|---|
| Party list | S (56) M (64, today's) L (88) | top / foot of a column | yes (it is Party mode's; while grouped the "+" puts it back) | `party` |
| Chat | M L | a column | yes | `chat` |
| Map | flexible | a column | **no** | `full`.map |
| Quest card | S | on the map / top of chat | yes (today) | `quests` |
| Tap-to-cast bar | S M | under / above a column, across, split | yes (today) | `castbar` |
| **Buffs** (new) | S M L | own, in Party, in Chat, on map | yes | `auras` (a8) |
| **Damage meter** (new) | S M L | foot / top of a column, own, numbers in Party | yes | `dmeter` (PR 627) |
| Later: swing timer, cooldowns, target, focus | — | — | — | each needs its own data review first |

## 6. The damage meter (tile 7)

- **Source:** the game's own `C_DamageMeter`, as PR 627 already does it (Auras a9, `dmeter` d5). Start from that PR and move it into
  the registry rather than writing a second meter.
- **What it may read.** PR 627 measured this on a Thor (1.60.1, 2026-11-28):
  - In a fight, every row's name, total and per-second is SECRET, your own row's too. Only the fight's length and which row is you
    read plain.
  - So in a fight the meter shows the length and your place ("2nd of 4"; nothing when solo).
  - No live numbers. Never read off the screen (the ToS ruling).
  - Out of a fight the whole list reads plain a moment after it ends.
- **Combat-log events.** The owner asked for "only the combat log events the game gives add-ons". The repo reads no combat-log event
  today. Whether this client delivers COMBAT_LOG_EVENT_UNFILTERED to add-ons at all is **unmeasured**. A probe comes first, before any
  live-numbers design leans on it. If it does fire and carries plain amounts, a live in-fight meter becomes possible as a later step.
- **States:**
  - After a fight (M): the group's list, with class colour bars, total and per second.
  - In a fight (S): its length and your place.
  - Solo or folded (S): one line for the last fight.
  - A tap steps Damage → Healing → folded.
- **Group view:** M holds 5 rows (a party); L holds 10 and scrolls (raids of 20 / 40).
- **Party option:** after a fight each plate carries its per-second; it clears at the next pull.

## 7. Pad and touch summary

| input | outside a lift | with a widget lifted |
|---|---|---|
| D-pad | move the gold cursor between widgets; Up from the top row reaches "+" / trash | carry it between docks; Up then Right reaches the trash |
| A | lift (Move) / on "+": the picker | drop (on the trash: remove) |
| X | its menu (Options; "Remove from Home" row) | — |
| Y | Size: S → M → L | — |
| B | Done | put it back |
| finger | tap selects, hold drags; a tap on "+" opens the picker | drag onto the trash, let go |

The same in every tab (rooms-same-every-route spirit: the touch and pad routes end in the same state).

## 8. One screen mode (tile 8)

Single mode must not reuse the bottom-screen views unchanged.
- A module opts in with a **piece** in `SingleLayout` (its own place per Home / Combat layout, sized in SingleEdit). It is drawn in the
  dock look: see-through plates, thinner text, as `dockGround` already does for the party list.
- **Buffs** ride the Party card's line, or get their own small piece near the HUD.
- **The meter** is a card, folded to one line in fights.
- **Chat, map and quest card** keep single mode's existing places.
- The catalogue and on / off are shared with Home. SingleEdit gets "+" and trash later. The game's centre is never a dock.

## 9. Phases (each its own branch, tests before the build)

0. `fix/party-buffs-show`: core4, the heartbeat's add-ons run again (done, not merged).
1. The registry, plus "+" and trash for the existing modules (the record gains `mods`; the Add tray folds into "+").
2. Buffs as a module (four docks); the Hunter pet buffs switch is retired into "In Party".
3. The damage meter: PR 627 moved into the registry. A CLEU probe only if the owner wants live numbers.
4. Single mode pieces.

## 10. The owner's picks (2026-12-01, all as recommended)

1. "+" and the trash: **the top band's empty corners**.
2. Trashable: **all except the map**.
3. Buffs in Party: **a full line under my row**.
4. Buffs in a fight: **hidden, keep the space**.
5. The meter in a fight: **its length and your place now**, full numbers right after the fight; a combat-log probe later.
6. New modules: **Off Home, added from "+"**.
7. Storage: keep the six existing modules' fields and add a `mods` list, so saved layouts stay byte-identical.

## 11. Phase 1 as built

**The record.**
- `HomeLayout` gains `mods` (each a `Mod(id, dock, size)`, written as "ID.DOCK.SIZE"), plus `chatOff` and `partyOff`.
- Each tab keeps its own (`TabPlaces` carries them; the flat keys are `c.mods` / `p.chatOff` and so on).
- They are written only when present, so a Classic record's text is unchanged.
- Reset Home to Classic clears them.
- PR 627's `meter: MeterDock` field became the damage meter's `Mod`. `HomeLayout.meter` is now read from it, and `withMeterDock` writes it.
- Its Settings switch (`HomeSettings.damageMeter`) and tile are gone: presence comes from "+" and the trash.

**The catalogue.** `HomeModules` lists each module with:
- its stop, its name, whether the trash takes it (the map never) and its sizes;
- the Buffs module's heights: S 84, M 150 and L 214 px; one line of 76 px across the chat's top;
- the meter's rows by size: S folded, M 5 rows, L 10 rows.

**The solver.** `HomeLayoutSolver.places`:
- **Chat off** (`chatless`): everything docked to the chat's column moves to the map's, and the map takes the whole width.
- **Party list off**: no list is laid.
- **The new modules are laid last**, PR 627's way: each takes room from one part only, keeps that part's minimum, never moves another part, and never fires a fallback.
  - Buffs in the chat: its top line.
  - Buffs and the meter at a column's foot: the meter first, the Buffs module over it.
  - Buffs in the party list: a line under your row (`PartyLayout.LINE`, 62 px, the well's full width, every class, solo too).
- **A page with no room for the party line** lays the list without it, and the buffs show on the small map there (`Result.partyLine`).
- `HomeLayoutRules.problems` knows the chat-off page. Every editor page × rest, fight, card and Party mode states × the module variants stays valid: 387,072 pages, in HomeModulesTest.

**The views.**
- `BuffsModuleView` is the Buffs module of its own, or its chat line.
- `BuffDraw` holds the shared drawing (`PartyModuleView`'s line uses it too):
  - buffs from the left, debuffs from the right past a divider;
  - the map's icons and times, the enchant frame, the dispel-colour edge, and grey under an aura lock;
  - nothing in a fight (the space is kept).
- A tap opens the small map's buff or debuff list on that aura.
- While the module is on the page the small map draws no aura rows (`HomeView.buffsElsewhere`).
- The Hunter pet buffs experiment, its switch and its tile are retired; the party line replaces them.

**Edit Home.**
- **"+" and the trash.** `EditStop.PLUS` is "+" in the band's left corner and `EditStop.TRASH` the trash in its right corner (`HomeEditView.plusBox` / `trashBox`, 124 px, kit modules).
  - The band row walks "+" → the band's pieces → the trash. Up from a widget still reaches the band's pencils as before; Left or
    Right from there reaches the corners. The page's spatial walk never lands on them.
  - Their place is the free room left of the leftmost band piece and right of the rightmost, never over a piece.
  - In the Top-screen fight preview the band is on the top screen, so they take the free ends of Edit Home's empty box instead. An
    end that is too small (under 72 px) shows no button.
- **Removing with the pad.** A lifts a widget. Up past its ladder's top puts it over the trash; the bin opens red and the hints read "A Remove / B Back".
  - A removes it.
  - B, Down or Left takes it back off the trash.
  - The card's vertical ladder is no longer a toggle: On map → Above chat → the trash.
- **Removing by touch.** Drag a widget over the trash and let go. The docks the finger crossed on the way are put back first, so only the removal counts.
- **The map never leaves Home.** Up at its top is refused with a red pulse.
- **The picker.** "+" opens it: every module but the map as cards with a picture, name, On Home / Off Home state and size chips.
  - An Off Home module comes back at its default dock, already lifted, so the D-pad places it.
  - The Buffs module's default is the party line, or the chat's foot (M) without Party mode.
  - The meter's default is the chat's foot, size M.
  - An On Home card moves the cursor to that module.
- **The Buffs module** (`EditStop.BUFFS`):
  - Up / Down: the foot → the chat's top line → the party line → the trash.
  - Left / Right: a column's foot.
  - Y: S → M → L of its own module (a line is refused).
  - X opens its menu: Place (Party / Chat top / Chat foot / Map foot) and Size.
  - A finger: over the list = the party line; over the chat's upper half = the chat's line; else a column's foot.
- **The meter:** Up → the trash; Y and the menu's new Size row; its Off row is gone.
- The red X chip stays as a second touch path and now appears on every removable widget.

**One screen mode.** Untouched. The party view in single mode's dock lays no buff line (`dockGround`), and no new module is lent to the top screen. Section 8 is the plan for later.

**Add-on tags.** All come from the merges; this branch's own commits change no add-on file:
- `WowCompanion/Core.lua` **core4** (fix/party-buffs-show);
- `WowCompanionCharacter/Auras.lua` **a9** with the meter's **d5** (PR 627).

No PadMap, Hub or other tag moves. The manifest set stays 443 (md5s updated); the integration bump sets the number.

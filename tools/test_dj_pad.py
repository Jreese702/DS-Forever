"""THE DUNGEON JOURNAL'S WINDOW BY THE PAD (Radial r34 / pause row pr5; feat/dj-pad, the user 2026-12-08: "What about dungeon journal?",
their pick "Make its own window pad-friendly"), off-device: the REAL add-on files under tools/wowstub.py's strict game, Lua 5.1.

    python -B tools/test_dj_pad.py

The third-party add-on is NOT used: the fixture is a made-up window with the add-on's GLOBAL NAMES only (ForeverDungeonJournalFrame,
ForeverDungeonJournal_Toggle, ForeverDungeonJournal_NS.GamePadPress recording what it is handed). Nothing of its code, data or text.

Proves: (0) the tags; (1) without the journal: no `dj` in the gwin doc, the cells answer nothing, no stick frame; (2) with it: `dj` says
the cells and closed; column 12 opens it (one toggle call), the capture holds for "dj", the doc says shown + held; a second 12 does not
toggle it shut; (3) the pad's D-pad / A / B / Y / RB / RT reach the journal's own entry through the shared capture's grab frame (the game
gets none); (4) the app's LB / LT (columns 14 / 15) reach it as PADLSHOULDER / PADLTRIGGER only while "dj" holds; (5) the right stick:
up = PADLTRIGGER, down = PADRTRIGGER, repeats while pushed, answered handled; the left stick passes (true); (6) the journal's own B closing
its window lets the capture go and hides the stick frame; column 13 closes; (7) a fight: column 12 does not open it, the capture lets go
at the fight's start and takes again after it while the window shows; (8) a journal without a controller entry: B still closes it;
(9) no trace: no binding / CVar / macro spied, no Lua error, no ADDON_ACTION_BLOCKED from Radial.lua. Needs lupa. Exit 1 on a failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub      # noqa: E402
from wowstub import ADDONS, WORLD_FILES, boot_world, docs, nsent      # noqa: E402

wowstub.F["radial"] = os.path.join(ADDONS, "WowCompanionSpells", "Radial.lua")
wowstub.SRC["radial"] = open(wowstub.F["radial"], encoding="utf-8").read()
wowstub.ADDON_OF["radial"] = "WowCompanionSpells"
SRC = wowstub.SRC

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if (got != '' and not ok) else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# a made-up window carrying only the add-on's global names; its "entry" records every key it is handed
FIX = r'''
DJKEYS, DJTOGGLES = {}, 0
ForeverDungeonJournalFrame = CreateFrame("Frame", "ForeverDungeonJournalFrame", UIParent)
ForeverDungeonJournalFrame._shown = false
local function fireHooks(f, k) for _, fn in ipairs(f.hooks[k] or {}) do fn(f) end end
local show, hide = ForeverDungeonJournalFrame.Show, ForeverDungeonJournalFrame.Hide
function ForeverDungeonJournalFrame:Show() local was = self._shown; show(self); if was == false then fireHooks(self, "OnShow") end end
function ForeverDungeonJournalFrame:Hide() local was = self._shown; hide(self); if was ~= false then fireHooks(self, "OnHide") end end
ForeverDungeonJournal_Toggle = function()
    DJTOGGLES = DJTOGGLES + 1
    if ForeverDungeonJournalFrame:IsShown() then ForeverDungeonJournalFrame:Hide() else ForeverDungeonJournalFrame:Show() end
end
ForeverDungeonJournal_NS = { GamePadPress = function(k)
    DJKEYS[#DJKEYS + 1] = k
    if k == "PAD2" then ForeverDungeonJournalFrame:Hide() end
    return true
end }
'''


def world(fix=True, extra=''):
    L, errs = boot_world(files=tuple(WORLD_FILES) + ("radial",), pre=(FIX if fix else '') + extra, strict=True)
    check(not errs, "the add-on files load (Radial.lua with them), strict", errs[:3])
    L.execute('runTimers(NOW + 5)')
    return L


def last_dj(L, n0=0):
    ds = docs(L, n0, 'gwin')
    return (ds[-1].get('dj') if ds else None), ds


def cell(L, col):
    L.execute('WowCompanion.pad.rows.pause.handler(nil, %d); runTimers(NOW + 1)' % col)


def holder(L):
    return L.eval('(WowCompanion.capture.state() or {}).holder')


def keys(L):
    return list(L.eval('DJKEYS').values())


def grab(L, key):
    """a controller press as the game hands it to our grab frame (both edges)"""
    L.execute('local g = WowCompanionInteractGrab; g.scripts.OnGamePadButtonDown(g, "%s"); g.scripts.OnGamePadButtonUp(g, "%s"); '
              'runTimers(NOW + 0.3)' % (key, key))


def stick(L, name, y):
    return L.eval('WowCompanionDjStick.scripts.OnGamePadStick(WowCompanionDjStick, "%s", 0, %s)' % (name, y))


# ---------------------------------------------------------------- (0) the tags
rad = SRC["radial"]
check('local RV = "r35"' in rad and 'local PRV = "pr6"' in rad, "Radial says r35, the pause row pr6 (r34 / pr5 below)")
check('[12] = "djopen", [13] = "djclose", [14] = "djlb", [15] = "djlt"' in rad, "the pause row names columns 12-15")
code = "\n".join(l.split("--", 1)[0] for l in rad[rad.index("local function djPad()"):].splitlines())
for bad in ("SetBinding", "SetOverrideBinding", "SetCVar", "CreateMacro", "EditMacro", "SetPropagateKeyboardInput", "EnableGamePadButton"):
    check(bad not in code, "djPad calls no %s" % bad)

# ---------------------------------------------------------------- (1) no journal installed
L = world(fix=False)
dj, ds = last_dj(L)
check(ds and dj is None, "no journal: the gwin doc has no dj part", ds[-1] if ds else None)
n0 = nsent(L)
cell(L, 12)
check(not docs(L, n0, 'pauseack') and L.eval('rawget(_G, "WowCompanionDjStick")') is None, "no journal: column 12 does nothing, no stick frame")
check(holder(L) is None, "no journal: nobody holds")

# ---------------------------------------------------------------- (2) open
L = world()
dj, _ = last_dj(L)
check(dj and dj.get('open') == 12 and dj.get('close') == 13 and not dj.get('shown') and dj.get('pad') is True,
      "the doc's dj part: the cells, closed, the journal has its controller entry", dj)
n0 = nsent(L)
cell(L, 12)
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is True and L.eval('DJTOGGLES') == 1, "column 12 opens it with one toggle call")
check(holder(L) == 'dj', "the capture holds for dj", holder(L))
dj, _ = last_dj(L, n0)
check(dj and dj.get('shown') is True and dj.get('held') is True, "the doc says shown and held", dj)
cell(L, 12)
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is True and L.eval('DJTOGGLES') == 1, "a second 12 never toggles it shut")

# ---------------------------------------------------------------- (3) the pad through the grab frame
gk0 = int(L.eval('#GAMEKEYS'))
for k in ("PADDDOWN", "PADDRIGHT", "PAD1", "PAD4", "PADRSHOULDER", "PADRTRIGGER"):
    grab(L, k)
check(keys(L) == ["PADDDOWN", "PADDRIGHT", "PAD1", "PAD4", "PADRSHOULDER", "PADRTRIGGER"],
      "D-pad, A, Y, RB and RT reach the journal's own entry, once each", keys(L))
check(int(L.eval('#GAMEKEYS')) == gk0, "the game got none of them")

# ---------------------------------------------------------------- (4) LB / LT from the app's reader
L.execute('DJKEYS = {}')
cell(L, 14)
cell(L, 15)
check(keys(L) == ["PADLSHOULDER", "PADLTRIGGER"], "columns 14 / 15 = LB / LT to the journal", keys(L))

# ---------------------------------------------------------------- (5) the right stick
L.execute('DJKEYS = {}')
check(L.eval('WowCompanionDjStick:IsShown()') is True, "the stick catch shows while dj holds")
r = stick(L, "Right", 0.9)
L.execute('runTimers(NOW + 0.31)')
check(r is False and keys(L)[:2] == ["PADLTRIGGER", "PADLTRIGGER"], "right stick up: handled, scrolls up and repeats", (r, keys(L)))
stick(L, "Right", 0)
L.execute('DJKEYS = {}; runTimers(NOW + 1)')
check(keys(L) == [], "let go: the repeat stops", keys(L))
stick(L, "Right", -0.9)
check(keys(L) == ["PADRTRIGGER"], "right stick down scrolls down", keys(L))
stick(L, "Right", 0)
check(stick(L, "Left", 0.9) is True, "the left stick passes on (the character walks)")

# ---------------------------------------------------------------- (6) the journal's own B closes it: the capture lets go
L.execute('DJKEYS = {}')
n0 = nsent(L)
grab(L, "PAD2")
L.execute('runTimers(NOW + 1)')
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is False and holder(L) is None, "B closes it and the capture lets go", holder(L))
check(L.eval('WowCompanionDjStick:IsShown()') is False, "the stick catch hides")
dj, _ = last_dj(L, n0)
check(dj and not dj.get('shown') and not dj.get('held'), "the doc says closed", dj)
cell(L, 14)
check(keys(L) == ["PAD2"], "LB with nobody holding reaches nothing", keys(L))
cell(L, 12)
cell(L, 13)
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is False and holder(L) is None, "column 13 closes it")

# ---------------------------------------------------------------- (7) a fight
L.execute('BLOCKED_AT = {}; local ob = blocked; blocked = function(w) if COMBAT and not IN_SECURE then '
          'BLOCKED_AT[#BLOCKED_AT + 1] = debug.traceback(w, 2) end return ob(w) end')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); runTimers(NOW + 1)')
cell(L, 12)
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is False, "in a fight column 12 does not open it")
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')
cell(L, 12)
check(holder(L) == 'dj', "out of the fight it opens and holds again")
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); runTimers(NOW + 1)')
check(holder(L) != 'dj' and L.eval('WowCompanionDjStick:IsShown()') is False, "a fight's start: the capture lets go, the stick hides",
      holder(L))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')
check(holder(L) == 'dj' and L.eval('WowCompanionDjStick:IsShown()') is True, "after the fight it holds again (the window still shows)",
      holder(L))
mine = [t for t in L.eval('BLOCKED_AT').values() if 'Radial.lua' in t]
check(mine == [], "no ADDON_ACTION_BLOCKED from Radial.lua", mine[:2])

# ---------------------------------------------------------------- (9) no trace
check(not list(L.eval('SPY').values()), "nothing spied (no binding, CVar, macro, game toggle)", list(L.eval('SPY').values())[:5])
check(list(L.eval('ERRS').values()) == [], "no Lua error", list(L.eval('ERRS').values())[:2])

# ---------------------------------------------------------------- (8) no controller entry: B still closes it
L = world(extra='ForeverDungeonJournal_NS = nil')
cell(L, 12)
grab(L, "PADDDOWN")
grab(L, "PAD2")
L.execute('runTimers(NOW + 1)')
check(L.eval('ForeverDungeonJournalFrame:IsShown()') is False and holder(L) is None, "no entry: B still closes it, the capture lets go")
dj, _ = last_dj(L)
check(dj is not None and not dj.get('pad'), "the doc says no controller entry", dj)

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

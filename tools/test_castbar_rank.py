"""fix/profession-open: THE RANK THAT CASTS (ActionBar cb20). The user on test 1608, 2026-12-07: "my leatherworking button doesnt open my
leatherworking at all now" (Leatherworking put on the tap-to-cast bar from the Spellbook; the other slots still cast; the tap reached the
game: "quiet pad: castbar:3", then nothing - no press look, no red flash, no tradeskill document).

THE CAUSE: a slot keeps the spell id it was put with, and on this client (## Interface: 16001) a profession's rank REPLACES the one
before it: Leatherworking Apprentice 2108 -> Journeyman 3104 -> Expert 3811 -> Artisan 10662. Once the next rank is trained the stored id
is no longer known, and the cell's type=spell click of that id casts nothing, silently. Off-device: the REAL TapPad and the REAL cast-bar
block of ActionBar.lua (CASTBAR-BEGIN .. CASTBAR-END) under tools/wowstub.py's game, a character whose book knows only the ranks in KNOWN:

  a the slot stored as Apprentice (2108), Journeyman (3104) known: the tap casts 3104 (the rank its name resolves to now); no re-bind,
    the store is left as it was (2108);
  b a rank trained mid-session (SPELLS_CHANGED, out of combat): the cell is built again at once and casts the new rank;
  c trained in a fight: nothing secure is touched in the fight; the old cell stays until PLAYER_REGEN_ENABLED, then the new rank;
  d a lower rank still KNOWN (kept on purpose) is cast as it is (never forced up); an ordinary spell is cast by its own id;
  e a name that resolves to a different spell, or to nothing known: the stored id as before (never a guess);
  f the cooldown / castev follow the id that casts (CB.cdSpell);
  g no trace: no binding, macro, CVar or action-bar write; the tag cb20.

    python -B tools/test_castbar_rank.py           (CASTBAR_LUA=<an older ActionBar.lua> runs it against that file: the breakage)
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot, docs  # noqa: E402

AB_PATH = os.environ.get("CASTBAR_LUA") or os.path.join(ADDONS, "WowCompanion", "ActionBar.lua")
AB = open(AB_PATH, encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
-- Leatherworking's four ranks share one name; the book knows only what KNOWN says
for _, id in ipairs({ 2108, 3104, 3811, 10662 }) do SPELLNAME[id] = "Leatherworking" end
SPELLNAME[7777] = "Leatherworking Trick"
NAMEANSWER = false                  -- (the stub game answers an unset global)
KNOWN = { [3104] = true, [403] = true, [331] = true, [324] = true }
function IsPlayerSpell(id) return KNOWN[id] == true end
function IsSpellKnown(id) return KNOWN[id] == true end
-- the game's answer by name: the best rank the character knows (nil = none)
C_Spell.GetSpellInfo = function(q)
    if type(q) == "number" then local n = SPELLNAME[q]; return n and { spellID = q, name = n, iconID = 1 } or nil end
    local best
    for id, n in pairs(SPELLNAME) do if n == q and KNOWN[id] and (not best or id > best) then best = id end end
    if NAMEANSWER then return NAMEANSWER end
    return best and { spellID = best, name = q, iconID = 1 } or nil
end
SPIED = {}
-- (TapPad's own in-session key channel sets override bindings on its own frame: not watched here)
for _, fn in ipairs({ "SetBinding", "SaveBindings", "SetBindingSpell", "SetBindingClick", "CreateMacro", "EditMacro", "PlaceAction",
                      "PickupSpell", "SetCVar" }) do
    _G[fn] = function() SPIED[#SPIED + 1] = fn end
end
C_CVar = C_CVar or {}
C_CVar.SetCVar = function() SPIED[#SPIED + 1] = "C_CVar.SetCVar" end
WowCompanionSpellsDB = { castBar = { ["Korvash-Realm"] = { [1] = { k = "spell", id = 403 }, [4] = { k = "spell", id = 2108 } } } }
'''


def world(pre_extra=''):
    L = boot(["safety", "tappad"], pre=PRE + pre_extra)
    load = L.eval('function(src) local f, e = loadstring("local WC = _G.WowCompanion\\n" .. src, "@ActionBar.lua#castbar"); '
                  'if not f then error(e) end; return f end')
    load(BLOCK)()
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
    return L


def tap(L, col):
    L.execute('ACTIONS = {}')
    L.execute('local c = WowCompanion.pad.rows.castbar.cells[%d]; doClick(c, "LeftButton", true); doClick(c, "LeftButton", false); '
              'NOW = NOW + 0.3' % col)
    return [dict(a) for a in L.eval('ACTIONS').values()]


def spells(acts):
    return [a.get("spell") for a in acts if a.get("kind") == "spell"]


def stored(L, slot):
    v = L.eval('WowCompanionSpellsDB.castBar["Korvash-Realm"][%d]' % slot)
    return int(v["id"]) if v is not None else None


# ================================================================ a the stored Apprentice rank, Journeyman known
L = world()
d = docs(L, 0, "castbar")[-1]
e4 = [x for x in d["e"] if x["s"] == 4]
check(len(e4) == 1 and e4[0].get("c") == 3, "a. slot 4 has its cell 3 (the app taps castbar 3)", e4)
check(spells(tap(L, 3)) == [3104], "a. the tap on Leatherworking casts the rank the character knows now (3104, not the stored 2108)",
      spells(tap(L, 3)))
check(spells(tap(L, 0)) == [403], "a. an ordinary spell's slot still casts its own id", spells(tap(L, 0)))
check(stored(L, 4) == 2108, "a. no re-bind: the store keeps the id it was put with", stored(L, 4))

# ================================================================ b a rank trained mid-session, out of combat
L.execute('KNOWN[3104] = nil; KNOWN[3811] = true; fire("SPELLS_CHANGED"); runTimers(NOW + 1)')
check(spells(tap(L, 3)) == [3811], "b. Expert trained (SPELLS_CHANGED): the cell is built again and casts 3811", spells(tap(L, 3)))

# ================================================================ c trained in a fight: nothing secure until its end
L.execute('VIOL = {}; COMBAT = true; fire("PLAYER_REGEN_DISABLED"); KNOWN[3811] = nil; KNOWN[10662] = true; fire("SPELLS_CHANGED"); '
          'runTimers(NOW + 1)')
check(int(L.eval('#VIOL')) == 0, "c. a rank trained in a fight: no secure call in the lockdown", L.eval('#VIOL'))
check(spells(tap(L, 3)) == [3811], "c. ... the cell keeps its last build in the fight", spells(tap(L, 3)))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')
check(spells(tap(L, 3)) == [10662], "c. the fight over: Artisan (10662)", spells(tap(L, 3)))

# ================================================================ d a lower rank still known is never forced up
L = world('KNOWN[2108] = true\n')
check(spells(tap(L, 3)) == [2108], "d. a rank the character still knows is cast as it is (kept on purpose)", spells(tap(L, 3)))

# ================================================================ e no plain answer: the stored id, never a guess
L = world('NAMEANSWER = { spellID = 7777, name = "Leatherworking Trick" }; KNOWN[7777] = true\n')
check(spells(tap(L, 3)) == [2108], "e. the name resolves to another spell: the stored id as before", spells(tap(L, 3)))
L = world('KNOWN[3104] = nil\n')
check(spells(tap(L, 3)) == [2108], "e. no rank known at all: the stored id as before", spells(tap(L, 3)))

# ================================================================ f the cooldown / castev follow the id that casts
L = world()
check(L.eval('WowCompanion.castBar.cdSpell({ k = "spell", id = 2108 })') == 3104,
      "f. CB.cdSpell: the stored 2108 is read as 3104 (cooldown, castev)")

# ================================================================ g no trace, the tag
check(int(L.eval('#SPIED')) == 0, "g. no binding, macro, CVar or action-bar write", [L.eval('SPIED')[i] for i in range(1, int(L.eval('#SPIED')) + 1)])
check('local CBV = "cb23"' in BLOCK and "cb20 THE RANK THAT CASTS" in BLOCK, "g. ActionBar's cast bar tag cb20")

print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

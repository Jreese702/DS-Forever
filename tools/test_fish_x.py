"""FISHING ON X WITH NOTHING ELSE ON X (PadMap m258, issue 777), off-device: the REAL add-on files under tools/wowstub.py's game -
test_hold_cast.py's world.

    python -B tools/test_fish_x.py

A player: "With a fishing pole equipped, pressing the context-sensitive Interact button (X) produces 'You have no target' instead of
casting Fishing"; it worked once X had a hold or double-tap spell. Proves: no pole = X is the game's own; a pole in the hand = X is the
router's and a tap casts Fishing; the bobber out, or something to interact with = Forever's Interact; a fight = nothing changes hands in
it; the pole away = the game's X again; a pole but no Fishing known = the game's X; nothing blocked.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
exec(compile(_src[:_src.index('# ---------------------------------------------------------------- (0) the tags')], 'test_hold_cast_preamble', 'exec'))

X = 'CLICK WowCompanionCombatFace5:LeftButton'
L = world()
check(not clean(L), '0. the world loads clean', clean(L))
L.execute('''
HAND = nil; KNOWN = true
local inv, info, known, name, tex = GetInventoryItemID, C_Item.GetItemInfoInstant, IsPlayerSpell, C_Spell.GetSpellName, C_Spell.GetSpellTexture
GetInventoryItemID = function(u, s) if u == "player" and s == 16 then return HAND end return inv and inv(u, s) end
local CI = C_Item
rawset(_G, "C_Item", setmetatable({}, { __index = CI }))                 -- (the stub's C_Item makes a new table at each read)
C_Item.GetItemInfoInstant = function(i)
    if i == 6256 then return i, "Weapon", "Fishing Poles", "INVTYPE_2HWEAPON", 1, 2, 20 end
    if i == 25 then return i, "Weapon", "Swords", "INVTYPE_WEAPON", 1, 2, 7 end
    return info and info(i) end
IsPlayerSpell = function(i) if i == 7620 then return KNOWN end return known and known(i) end
C_Spell.GetSpellName = function(i) if i == 7620 then return "Fishing" end return name and name(i) end
C_Spell.GetSpellTexture = function(i) if i == 7620 then return 136245 end return tex and tex(i) end
function HOLDS(id) HAND = id; fire("PLAYER_EQUIPMENT_CHANGED", 16); advance(1) end
''')


def bound():
    return a(L, 'BIND.PAD3')


def fish():
    return a(L, 'HB("WowCompanionCombatFace5").a["wc-fish"]')


def tap():
    d = edge(L, 'PAD3', True)
    edge(L, 'PAD3', False)
    return d


L.execute('HOLDS(25)')
check(bound() != X and fish() is None, '1. a sword: X is the game\'s own', (bound(), fish()))
L.execute('HOLDS(6256)')
check(fish() == 'Fishing', '2. a pole: X knows Fishing', fish())
check(bound() == X, '2. a pole and nothing else on X: X is the router\'s', bound())
d = tap()
check('fish' in str(d['kind']), '2. ... and a tap casts Fishing', d)
L.execute('advance(5)')
check(bound() == X and 'fish' in str(tap()['kind']), '2. ... still 5 s later (the 0.1 s check keeps it)', bound())
L.execute('OPT0 = SecureCmdOptionParse; COND = nil; SecureCmdOptionParse = function(s) if COND and s == COND then return "1" end return OPT0(s) end')
for cond, what in (('[channeling] 1', 'the bobber is out'), ('[@softinteract,exists] 1', 'something to interact with')):
    L.eval('function(c) COND = c end')(cond)
    k = tap()['kind']
    check(k is not None and 'fish' not in str(k), '3. %s: Forever\'s Interact, not a cast' % what, k)
L.execute('COND = nil')
L.execute('HOLDS(25)')
check(fish() is None and bound() != X, '4. the pole away: X is the game\'s again', (bound(), fish()))
L.execute('KNOWN = false; HOLDS(6256)')
check(fish() is None and bound() != X, '5. a pole but no Fishing known: the game\'s X', (bound(), fish()))
L.execute('KNOWN = true; HOLDS(25)')
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
b0 = bound()
L.execute('HOLDS(6256)')
check(bound() == b0 and fish() is None, '6. the pole taken in a fight: nothing changes hands in it', (b0, bound(), fish()))
L.execute('COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(2)')
check(bound() == X and fish() == 'Fishing', '6. ... and X fishes after it', (bound(), fish()))
check(not clean(L), '7. nothing blocked, no errors', clean(L))
print('FAILED %d' % fails if fails else 'ALL PASS')
sys.exit(1 if fails else 0)

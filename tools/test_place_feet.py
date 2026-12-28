"""PLACED AT YOUR FEET (TapPad pad31, PadMap m256; issue 758), off-device: the REAL add-on files under wowstub.py's strict game.

    python -B tools/test_place_feet.py

An item whose use made the game aim is remembered and used on the player from then on (the bag cells, the tap-to-cast bar, the controller's
slots, Smart Y); never a harmful one, nor one the game says nothing about; the first use aims as ever; an item that aims although it was used
on the player is forgotten; an old use, an item pick or a spell teaches nothing; in a fight no attribute is touched. Exit code 1 on failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
exec(compile(_src[:_src.index('# ---------------------------------------------------------------- (0) the tags')], 'preamble', 'exec'))

L = world(r'''
AIM, PICKING, HARM = false, false, { [500] = true }
function SpellIsTargeting() return AIM end
function SpellCanTargetItem() return PICKING end
function SpellCanTargetItemID() return false end
local anything = C_Item                  -- (the stub's catch-all for what this test does not name)
C_Item = setmetatable({ IsHarmfulItem = function(id) if id == 501 then return nil end return HARM[id] == true end,
    GetItemInfoInstant = function(x) return tonumber(tostring(x):match("(%d+)")) end, UseItemByName = function() end },
    { __index = function(_, k) return anything[k] end })
''')
L.execute('''
P = WowCompanion.place
function USE(id, target) C_Item.UseItemByName("item:" .. id, target) end
function AIMS() AIM = true; WowCompanion.pad.aimStep(); AIM = false; WowCompanion.pad.aimStep() end
SUBS = 0; P.subs[#P.subs + 1] = function() SUBS = SUBS + 1 end
''')
check(not clean(L), 'the world loads clean', clean(L))
unit = lambda i: a(L, 'P.unit(%d)' % i)
check(unit(400) is None, 'an unknown item: used as ever')
L.execute('USE(400); AIMS()')
check(unit(400) == 'player' and a(L, 'WowCompanionDB.place[400]') is True and a(L, 'SUBS') == 1, 'the bag aims once: from then on at the feet, saved, told once')
L.execute('USE(400, "player")')
check(unit(400) == 'player', 'used on the player with no aim: stays')
L.execute('USE(500); AIMS()')
check(unit(500) is None, 'dynamite (harmful): never')
L.execute('USE(501); AIMS()')
check(unit(501) is None, 'the game says nothing about it: never')
L.execute('USE(402); NOW = NOW + 2; AIMS()')
check(unit(402) is None, 'an aim long after the use is not its')
L.execute('USE(403); PICKING = true; AIMS(); PICKING = false')
check(unit(403) is None, 'an item pick (an enchant) is no placement')
L.execute('P.last = nil; AIMS()')
check(a(L, 'SUBS') == 1, 'a spell aims (no item used): nothing learned')
L.execute('USE(404); AIMS(); USE(404, "player"); AIMS()')
check(unit(404) is None, 'it aims although used on the player: forgotten, as before')

# a cell of ours: its unit at each press, out of a fight only
L.execute('ITEM = 400; B = CreateFrame("Button", "PlaceTest", UIParent, "SecureActionButtonTemplate"); P.hook(B, function() return ITEM end); '
          'PRE = function() for _, fn in ipairs(B.hooks.PreClick or {}) do fn(B) end end; PRE()')
check(a(L, 'B.a.unit') == 'player', 'a cell with the bag: on the player')
L.execute('ITEM = 777; PRE()')
check(a(L, 'B.a.unit') is None, 'another item in it: as ever')
L.execute('COMBAT = true; ITEM = 400; PRE()')
check(a(L, 'B.a.unit') is None and not clean(L), 'in a fight nothing is touched', clean(L))
L.execute('COMBAT = false')

# the controller's slots: the router runs the item on the player
L.execute('OLDGAI = GetActionInfo; GetActionInfo = function(s) if s == 9 then return "item", 400 elseif s == 10 then return "item", 777 end return OLDGAI(s) end; '
          'USE(405); AIMS(); advance(2)')
check(a(L, 'HDR("wc-mt-9")') == '/use [@player] item:400', 'a bar slot with the bag: /use [@player]', a(L, 'HDR("wc-mt-9")'))
check(a(L, 'HDR("wc-mt-10")') is None, 'a bar slot with another item: the game\'s own button', a(L, 'HDR("wc-mt-10")'))
check(not clean(L), 'nothing blocked, no Lua error', clean(L))
print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

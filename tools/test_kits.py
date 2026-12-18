"""ARMOR KITS, STONES, ENCHANTS: "CHOOSE AN ITEM" (the user, 2026-11-07: "there is no way to apply my light armor kits ... enchants, and
sharpening stones ... from both the bags room as well as the charactor room"). Loads the real WowCompanion/Bags.lua in Lua 5.1 with
stand-in game functions (anything not given is a harmless stub) and checks the pieces the app relies on:
  - the secure row "binv": 19 cells, type item, item = the slot (the game's /use <slot>: a pick's target)
  - binv cols 20..38: the bag items' target cells (issue #126; bags-de1: shape "t" = no type, only target-bag / target-slot while the
    game can target an item; "u" = the old "/use <bag> <slot>" only as the device fallback; never a secure "item" action that equips)
  - binv col 39 = /stopcasting (bags-de1); KIT.isCurrent / KIT.de / spellDoc ask C_Spell first, the old globals second
  - Disenchant (SpellIsTargeting + IsCurrentSpell 13262): only the bags' weapons / armour of quality >= 2 (issues #126 / #39)
  - binv col 19 stops the pick with the game's own /stopspelltarget (SpellStopTargeting is FORBIDDEN to add-ons: the user's error)
  - the pick watcher: an "itarget" document when the game starts / ends "pick an item", the used item named and learned
  - the list: worn gear first (chest, legs, hands, feet first), then the bags' gear
  - bags-kit3 (the user's picks 2026-11-13: "items a pick can't go on are HIDDEN"): the pick's type from the game (KIT.ctx: de / feed /
    enchant / cond / spell); enchant / cond list only what fits (a fitting row with no cell in a fight greyed); Feed Pet only what
    C_PetInfo.CanPetEatItem allows, highest item level first (as before if the call fails); the itarget document's wornOk / ctx / cx
Run: python -B tools/test_kits.py
"""
import os
import sys
from lupa import lua51

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = open(os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion', 'Bags.lua'),
           encoding='utf-8').read()
passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


L = lua51.LuaRuntime(unpack_returned_tuples=True)
L.execute(r'''
-- anything the file reaches for and the test does not give: a stub that is callable, indexable and returns itself
local stub
stub = setmetatable({}, { __index = function() return stub end, __call = function() return stub end })
setmetatable(_G, { __index = function(_, k) return stub end })
NOW = 100
function GetTime() return NOW end
TICKERS = {}
C_Timer = { NewTicker = function(s, fn) TICKERS[#TICKERS + 1] = { s = s, fn = fn }; return stub end, After = function(_, fn) end,
            NewTimer = function() return stub end }
EMITS = {}
SECURE, OPS = {}, {}
WowCompanion = {
    S = function(fn) local ok, v = pcall(fn); if ok then return v end end,
    SN = function(fn) local ok, v = pcall(fn); if ok and type(v) == "number" then return v end end,
    CALL = function(fn) return pcall(fn) end,
    emit = function(t) EMITS[#EMITS + 1] = t end,
    send = function() end, encode = function() return "" end, push = function() end, isPlain = function() return true end,
    pad = {
        secureRow = function(name, n, init, onClick) SECURE[name] = { n = n, init = init, onClick = onClick }; return 1 end,
        op = function(name, row, fn) OPS[name] = fn end,
    },
}
-- the game: worn chest (5) and hands (10); bag 0 slot 2 = a belt (gear), slot 1 = the kit
WORN = { [5] = 2580, [10] = 2584 }
BAG = { [0] = { [1] = 2304, [2] = 4239, [3] = 117, [4] = 118 } }   -- 3 = jerky (food), 4 = a potion
EQUIP = { [2580] = "INVTYPE_CHEST", [2584] = "INVTYPE_HAND", [4239] = "INVTYPE_WAIST", [2304] = "" }
NAMES = { [2580] = "Rugged Leather Vest", [2584] = "Handstitched Gloves", [4239] = "Embossed Leather Belt", [2304] = "Light Armor Kit",
          [117] = "Tough Jerky", [118] = "Minor Healing Potion" }
CLS = { [117] = { 0, 5 }, [118] = { 0, 1 }, [2304] = { 0, 6 } }        -- consumables: food & drink, potion, item enhancement
PICKING, ENCHANTING, STOPPED = false, false, 0
FITS = {}
function GetInventoryItemID(_, slot) return WORN[slot] end
function GetInventoryItemTexture() return 1 end
function GetInventoryItemQuality() return 1 end
function SpellCanTargetItem() return PICKING end
function SpellCanTargetItemID() return false end
function SpellStopTargeting() STOPPED = STOPPED + 1; PICKING = false end
function InCombatLockdown() return false end
C_Item = { GetItemNameByID = function(id) return NAMES[id] end, GetItemIconByID = function() return 1 end,
           GetItemInfoInstant = function(id) local c = CLS[id] or { 4, 2 }; return id, "Armor", "Leather", EQUIP[id] or "", 1, c[1], c[2] end,
           DoesItemMatchTargetEnchantingSpell = function(loc) return FITS[loc.k] == true end }
C_Spell = { TargetSpellIsEnchanting = function() return ENCHANTING end }
ItemLocation = { CreateFromEquipmentSlot = function(_, s) return { k = "inv" .. s } end,
                 CreateFromBagAndSlot = function(_, b, s) return { k = "bag" .. b .. ":" .. s } end }
C_Container = { GetContainerItemID = function(b, s) return BAG[b] and BAG[b][s] end, GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end,
                GetContainerItemInfo = function(b, s) if BAG[b] and BAG[b][s] then return { iconFileID = 1, quality = 1 } end end }
WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }
''')
load = L.eval('function(src) local f, e = loadstring(src, "@Bags.lua"); if not f then error(e) end; return f end')
ok_load = True
try:
    load(SRC)()
except Exception as e:  # noqa: BLE001
    ok_load = False; print(e)
check(ok_load, "Bags.lua loads (stand-in game) with no error")
kit = L.eval('WowCompanion._kit')
check(kit is not None, "WC._kit is published (the room's document reads it)")

# the secure row and the op
b = L.eval('SECURE.binv')
check(b is not None and b.n == 40, "the secure row binv: 19 slots + the stop cell + 20 bag-gear target cells (issue #126)", b and b.n)
# the pad builds every cell (TapPad's init), so the bag-gear cells exist as on the device
L.execute('''CELLS = {}
for col = 20, 39 do
    local c = { a = {}, hooks = {} }; function c:SetAttribute(k, v) self.a[k] = v end
    function c:HookScript(ev, fn) self.hooks[ev] = fn end
    CELLS[col] = c; SECURE.binv.init(c, col)
end''')
check(L.eval('CELLS[20].a.type') is None and L.eval('CELLS[20].a.macrotext') is None and L.eval('CELLS[38].a["target-bag"]') is None,
      "bags-de1: binv col 20..38 = cleared cells (no action, no target) until a pick lists bag gear",
      (L.eval('CELLS[20].a.type'), L.eval('CELLS[20].a.macrotext')))
check(L.eval('CELLS[39].a.type') == 'macro' and L.eval('CELLS[39].a.macrotext') == '/stopcasting',
      "bags-de1: binv col 39 = the game's /stopcasting (the Disenchant grid's B during a cast)", L.eval('CELLS[39].a.macrotext'))
check(L.eval('CELLS[20].hooks.PreClick') is not None, "bags-de1: each target cell has its PreClick guard (the item still in its slot)")
L.execute('BTN = { a = {} }; function BTN:SetAttribute(k, v) self.a[k] = v end; SECURE.binv.init(BTN, 4)')
check(L.eval('BTN.a.type') == 'item' and L.eval('BTN.a.item') == '5', "binv col 4 = type item, item \"5\" (the chest: the game's /use 5)",
      (L.eval('BTN.a.type'), L.eval('BTN.a.item')))
L.execute('BTN2 = { a = {} }; function BTN2:SetAttribute(k, v) self.a[k] = v end; SECURE.binv.init(BTN2, 19)')
check(L.eval('BTN2.a.type') == 'macro' and L.eval('BTN2.a.macrotext') == '/stopspelltarget',
      "binv col 19 = the game's /stopspelltarget (a secure macro attribute)", (L.eval('BTN2.a.type'), L.eval('BTN2.a.macrotext')))
import re
CODE = chr(10).join(re.sub(r'--.*$', '', ln) for ln in SRC.splitlines())
check('SpellStopTargeting(' not in CODE, "Bags.lua never calls SpellStopTargeting (forbidden to add-ons: 'WowCompanion forbidden')")

# the pick watcher
step = L.eval('WowCompanion._kit.step')
L.execute('WowCompanion._kit.used(0, 1)')
L.execute('PICKING = true')
n0 = int(L.eval('#EMITS'))
step()
e = L.eval('EMITS[#EMITS]')
check(int(L.eval('#EMITS')) == n0 + 1 and e.type == 'itarget' and e.on is True and e.kit.name == 'Light Armor Kit',
      "the game starts a pick: an itarget document, on, naming the kit just used", e and dict(e))
check(L.eval('WowCompanion._kitLearned[2304]') is True, "the kit is learned (the Character room's list)")
step()
check(int(L.eval('#EMITS')) == n0 + 1, "no change: nothing sent again")

# the list
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check([(r.src, r.slot if r.src == 'inv' else r.s) for r in rows] == [('inv', 5), ('inv', 10), ('bag', 2)],
      "the list: chest, hands (worn, kits' order), then the belt in the bags (the kit itself is no gear)",
      [(r.src, r.slot if r.src == 'inv' else r.s) for r in rows])
check(all(r.ok is True for r in rows) and rows[0].name == 'Rugged Leather Vest', "an armor kit (not enchanting): every row offered",
      [r.ok for r in rows])
L.execute('ENCHANTING = true; FITS = { inv10 = true }')
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check([(r.src, r.slot if r.src == 'inv' else r.s, r.ok) for r in rows] == [('inv', 10, True)],
      "bags-kit3 enchanting: ONLY what the game's own check allows is listed (the gloves); the rest hidden, not greyed",
      [(r.src, r.slot if r.src == 'inv' else r.s, r.ok) for r in rows])
L.execute('ENCHANTING = false')

# (issue 90, the player: "feed pet brings up item select, but doesnt show consumables"): a pick a SPELL started (Feed Pet: no bag item
# used just now) lists the bags' consumables first, food and drink before the rest, then the gear as before
L.execute('NOW = NOW + 30')
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
got = [(r.src, r.slot if r.src == 'inv' else r.s) for r in rows]
check(got[:3] == [('bag', 3), ('bag', 1), ('bag', 4)] and rows[0].name == 'Tough Jerky' and rows[0].ok is True,
      "Feed Pet (a spell's pick): the food first, then the other consumables in bag order", got)
check(got[3:] == [('inv', 5), ('inv', 10), ('bag', 2)], "... then the gear as for a kit", got)
L.execute('ENCHANTING = true')
lst = L.eval('WowCompanion._kit.list()')
check(all(lst[i + 1].src == 'inv' or lst[i + 1].s == 2 for i in range(len(lst))), "an enchant's pick: gear only (no consumables)")
L.execute('ENCHANTING = false; NOW = 100')

# bags-kit3 (the user's picks, 2026-11-13): the pick's type from the game, from every route (no bag item used just now)
L.execute(r'''
NOW = NOW + 30; COND, CONDOK = false, {}
C_Spell.TargetSpellChecksItemCondition = function() return COND end
C_Item.DoesItemMatchSpellItemCondition = function(loc) return CONDOK[loc.k] == true end
''')
def rowsOf(lst, ok=False):
    out = []
    for i in range(len(lst)):
        r = lst[i + 1]
        k = (r.src, r.slot if r.src == 'inv' else r.s)
        out.append(k + (r.ok,) if ok else k)
    return out
check(L.eval('WowCompanion._kit.ctx()') == 'spell', "a pick the game says nothing of: ctx spell")
L.execute('ENCHANTING = true; FITS = { inv5 = true, ["bag0:2"] = true }')
check(L.eval('WowCompanion._kit.ctx()') == 'enchant', "an enchant from the action bar (no KIT.last): ctx enchant")
got = rowsOf(L.eval('WowCompanion._kit.list()'), True)
check(got == [('inv', 5, True), ('bag', 2, True)], "an enchant from the bar: only the fitting chest + belt, no consumables", got)
L.execute('ENCHANTING = false; COND = true; CONDOK = { inv10 = true }')
check(L.eval('WowCompanion._kit.ctx()') == 'cond', "a kit / stone the game marks (TargetSpellChecksItemCondition): ctx cond")
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got == [('inv', 10)], "a kit from the Character room / bar (cond): only the gloves (DoesItemMatchSpellItemCondition)", got)
check(L.eval('WowCompanion._kit.wornOk("cond")') == ',10,', "wornOk: the worn slots it can go on", L.eval('WowCompanion._kit.wornOk("cond")'))
L.execute('C_Item.DoesItemMatchSpellItemCondition = function() error("no") end')
got = rowsOf(L.eval('WowCompanion._kit.list()'), True)
check(got == [('inv', 5, True), ('inv', 10, True), ('bag', 2, True)],
      "the item check cannot answer: every gear row offered (the game decides)", got)
# bags-kit4 (issue #332, 1.0.32: "mage comprehension skill does not work, it opens the backpack room but states that there are no
# elligible items in bags despite unread scrolls"; its report: ctx=cond): a cond pick on a NON-gear item (a scroll) lists the bags' items
# the game says it can go on, first, as their own bag cells; a no or no answer stays out; worn gear only where it fits
L.execute(r'''
C_Item.DoesItemMatchSpellItemCondition = function(loc) return CONDOK[loc.k] == true end
NAMES[7001] = "Unread Scroll"; CLS[7001] = { 0, 4 }; BAG[0][5] = 7001
C_Container.GetContainerNumSlots = function(b) return b == 0 and 5 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 5 } }
CONDOK = { ["bag0:5"] = true }
''')
lst = L.eval('WowCompanion._kit.list()')
got = rowsOf(lst, True)
check(got == [('bag', 5, True)], "#332: a cond pick on a scroll: the scroll listed (the game's own yes), nothing else", got)
check(lst[1].name == 'Unread Scroll' and lst[1].cell is None,
      "#332: the scroll's row is its own bag cell (no /use gear cell)", (lst[1].name, lst[1].cell))
L.execute('CONDOK = { ["bag0:5"] = true, inv10 = true, ["bag0:3"] = false }')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got == [('bag', 5), ('inv', 10)], "#332: the game's yes items first, then worn gear that fits; a no (the jerky) stays out", got)
L.execute('C_Item.DoesItemMatchSpellItemCondition = function() error("no") end')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(('bag', 5) not in got and ('bag', 3) not in got, "#332: no answer from the game: no non-gear row is guessed", got)
L.execute(r'''
BAG[0][5] = nil; C_Container.GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end
WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }
''')
L.execute('C_Item.DoesItemMatchSpellItemCondition = function(loc) return CONDOK[loc.k] == true end; COND = false')
lst = L.eval('WowCompanion._kit.list()')
got = rowsOf(lst)
check(got[-3:] == [('inv', 5), ('inv', 10), ('bag', 2)] and all(lst[i + 1].ok is True for i in range(len(lst))),
      "a kit the game gives no context for (cond false on the device): worn + bag gear unfiltered, as before", got)
L.execute('WowCompanion._kit.used(0, 1)')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got == [('inv', 5), ('inv', 10), ('bag', 2)], "... and right after the Bags room's X on it: gear only", got)
L.execute('NOW = NOW + 30')
# bags-kit5 (issue 368, "Waylaid crates: the item list is empty"): a plain pick that a CRATE's use started (a bag item, not a kit) listed
# gear only - the trade goods it takes never showed. Now the bags' trade goods, reagents, quest / misc items and consumables come first
# (the crate itself left out), then the gear as before; a kit's own use (above) stays gear only
L.execute(r'''
NAMES[21001] = "Waylaid Supplies"; CLS[21001] = { 15, 0 }; BAG[0][5] = 21001
NAMES[2840] = "Copper Bar"; CLS[2840] = { 7, 7 }; BAG[0][6] = 2840
NAMES[2589] = "Linen Cloth"; CLS[2589] = { 7, 5 }; BAG[0][7] = 2589
NAMES[5050] = "Quest Thing"; CLS[5050] = { 12, 0 }; BAG[0][8] = 5050
C_Container.GetContainerNumSlots = function(b) return b == 0 and 8 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 8 } }
''')
L.execute('WowCompanion._kit.used(0, 5)')
lst = L.eval('WowCompanion._kit.list()')
got = rowsOf(lst)
check(('bag', 6) in got and ('bag', 7) in got and ('bag', 8) in got,
      "issue 368: right after a crate's use: its trade goods (Copper Bar, Linen Cloth) and the quest item are listed", got)
check(('bag', 5) not in got, "issue 368: the crate itself is not offered", got)
check(('bag', 3) in got and ('bag', 4) in got, "issue 368: the consumables too (a supply box may take food or a potion)", got)
check(got[-3:] == [('inv', 5), ('inv', 10), ('bag', 2)], "issue 368: the gear after them, as before", got)
check(all(lst[i + 1].ok is True for i in range(len(lst))), "issue 368: every row usable (the game says no on the click itself)")
L.execute('WowCompanion._kit.used(0, 1)')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got == [('inv', 5), ('inv', 10), ('bag', 2)], "issue 368: a kit's use still lists gear only (no trade goods)", got)
L.execute('NOW = NOW + 30')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(('bag', 6) not in got, "issue 368: a pick long after the crate (no bag use just now): the spell list as before (consumables, gear)", got)
# bags-kit6 (the review): the crate's pick as the game runs it - the pick STARTS after the use (KIT.step learns the crate as it starts,
# WC._kitLearned) and the list is made again on every D-pad move, seconds later: the trade goods stay for the whole pick, nothing twice
L.execute('KEPTKIT = WowCompanion._kit.pickKit; PICKING = false')
step()
L.execute('WowCompanion._kit.used(0, 5); PICKING = true')
step()
check(L.eval('WowCompanion._kitLearned[21001]') is True and L.eval('WowCompanion._kit.pickKit') == 21001,
      "bags-kit6: the crate's pick started: the crate learned (as every item that starts a pick) and kept as the pick's item")
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(('bag', 6) in got and ('bag', 7) in got and ('bag', 8) in got and ('bag', 5) not in got,
      "bags-kit6: as the crate's pick starts (learned by it): its trade goods and quest item listed, the crate not", got)
L.execute('NOW = NOW + 5')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(('bag', 6) in got and ('bag', 7) in got and ('bag', 8) in got,
      "bags-kit6: 5 s into the crate's pick (a D-pad move makes the list again): the trade goods still listed", got)
check(got.count(('bag', 3)) == 1 and got.count(('bag', 4)) == 1 and got[-3:] == [('inv', 5), ('inv', 10), ('bag', 2)],
      "bags-kit6: the consumables once (not the spell list's too), the gear after them", got)
L.execute('PICKING = false')
step()
check(L.eval('WowCompanion._kit.pickKit') is None, "bags-kit6: the pick ended: no crate kept")
L.execute('PICKING = true; WowCompanion._kit.was = true; WowCompanion._kit.pickKit = KEPTKIT; WowCompanion._kitLearned[21001] = nil')
L.execute('WowCompanion._kit.used(0, 1)')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got == [('inv', 5), ('inv', 10), ('bag', 2)], "bags-kit6: the armor kit's pick again: gear only (no trade goods)", got)
L.execute('NOW = NOW + 30')
L.execute(r'''
for k = 5, 8 do BAG[0][k] = nil end
C_Container.GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }
''')

# a fight: a FITTING bag item with no free cell stays, greyed; what does not fit is hidden
L.execute(r'''
COMBAT0 = InCombatLockdown; function InCombatLockdown() return true end
COND = true; CONDOK = { ["bag0:2"] = true }; WowCompanion._kit.byKey = {}
''')
got = rowsOf(L.eval('WowCompanion._kit.list()'), True)
check(got == [('bag', 2, None)], "in a fight a fitting belt with no cell: listed, greyed (the only grey case); worn not fitting: hidden", got)
L.execute('InCombatLockdown = COMBAT0; COND = false')

# Feed Pet: only what C_PetInfo.CanPetEatItem allows, highest item level first, no gear
L.execute(r'''
TSID = 6991; EAT = { [117] = true, [118] = false, [119] = true, [2304] = false, [2580] = false, [2584] = false, [4239] = false }
C_Spell.GetTargetSpellID = function() return TSID end
C_PetInfo = { CanPetEatItem = function(id) return EAT[id] == true end }
ILVL = { [117] = 15, [119] = 35 }
function GetItemInfo(id) return NAMES[id], nil, 1, ILVL[id] or 0 end
function GetSpellInfo(id) if id == 6991 then return "Feed Pet", nil, 132165 end end
NAMES[119] = "Mutton Chop"; CLS[119] = { 0, 5 }; BAG[0][5] = 119
C_Container.GetContainerNumSlots = function(b) return b == 0 and 5 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 5 } }
''')
check(L.eval('WowCompanion._kit.ctx()') == 'feed', "Feed Pet (GetTargetSpellID 6991): ctx feed")
got = rowsOf(L.eval('WowCompanion._kit.list()'), True)
check(got == [('bag', 5, True), ('bag', 3, True)], "Feed Pet: only what the pet can eat, highest item level first (no gear, no potion)", got)
check(L.eval('WowCompanion._kit.kitDoc().name') == 'Feed Pet', "Feed Pet: the list names the spell")
check(L.eval('WowCompanion._kit.wornOk("feed")') == ',', "Feed Pet: no worn slot")
L.execute('EAT[119] = nil; EAT[117] = nil')
check(len(L.eval('WowCompanion._kit.list()')) == 0, "Feed Pet with nothing edible: an empty list (\"Nothing here can take it\")")
L.execute(r'''
BIG = {}
for s = 1, 60 do BIG[s] = 117 end; BAG[1] = BIG; EAT[117] = true
C_Container.GetContainerNumSlots = function(b) return b == 0 and 5 or (b == 1 and 60 or 0) end
WowCompanion._bagsLayout = { { bag = 0, slots = 5 }, { bag = 1, slots = 60 } }
''')
check(len(L.eval('WowCompanion._kit.list()')) == 40, "Feed Pet: up to KIT.MAX (40) rows of food, no 10-row gear reserve")
L.execute('C_PetInfo = { CanPetEatItem = function() error("not in this client") end }; BAG[1] = nil')
got = rowsOf(L.eval('WowCompanion._kit.list()'))
check(got[:2] == [('bag', 3), ('bag', 5)] and ('inv', 5) in got, "CanPetEatItem fails: the list as before (food first, then the rest)", got)
# the itarget document carries the pick's type (the Character room's check; the device check of cond)
L.execute('C_PetInfo = nil; TSID = 0; COND = true; CONDOK = { inv5 = true }; WowCompanion._kit.was = false; PICKING = true')
step()
e = L.eval('EMITS[#EMITS]')
check(e.type == 'itarget' and e.on is True and e.ctx == 'cond' and e.wornOk == ',5,' and e.cx.c is True and e.cx.id == 0,
      "itarget: ctx, wornOk and the game's answers (cx) for the report", e and (e.ctx, e.wornOk))
L.execute(r'''
COND = false; C_Spell.GetTargetSpellID = nil; BAG[0][5] = nil; GetItemInfo = nil; GetSpellInfo = nil
C_Container.GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }
WowCompanion._kit.was = true; NOW = 100
''')

# DISENCHANT (issues #126 / #39, the player 2026-11-11: "disenchantment of items not possible. Game tries to equip instead. Items
# specifically for disenchanting don't get listed at all"): SpellIsTargeting while Disenchant (13262) is the current spell
L.execute(r'''
TARGETING, CURRENT, COMBAT = false, nil, false
function SpellIsTargeting() return TARGETING end
function IsCurrentSpell(s) return s == CURRENT end
function GetSpellInfo(id) if id == 13262 then return "Disenchant", nil, 132853 end end
function InCombatLockdown() return COMBAT end
QUAL = { [5001] = 2, [5002] = 3, [4239] = 1 }
EQUIP[5001] = "INVTYPE_WEAPON"; EQUIP[5002] = "INVTYPE_CHEST"
NAMES[5001] = "Green Sword"; NAMES[5002] = "Blue Vest"
CLS[5001] = { 2, 7 }; CLS[5002] = { 4, 2 }
BAG[0][5] = 5001; BAG[0][6] = 5002
C_Container.GetContainerNumSlots = function(b) return b == 0 and 6 or 0 end
C_Container.GetContainerItemInfo = function(b, s) local id = BAG[b] and BAG[b][s]; if id then return { iconFileID = 1, quality = QUAL[id] or 1 } end end
WowCompanion._bagsLayout = { { bag = 0, slots = 6 } }
PICKING = false
''')
check(L.eval('WowCompanion._kit.on()') is False, "no pick: Disenchant not targeting")
L.execute('TARGETING = true; CURRENT = 13262')
check(L.eval('WowCompanion._kit.on()') is True and L.eval('WowCompanion._kit.de()') is True,
      "Disenchant targeting is a pick even when SpellCanTargetItem says no")
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check([(r.src, r.s) for r in rows] == [('bag', 5), ('bag', 6)],
      "Disenchant lists ONLY the bags' weapons / armour of quality >= 2 (no worn gear, no consumables, no white belt)",
      [(r.src, r.slot if r.src == 'inv' else r.s) for r in rows])
cells = [r.cell for r in rows]
check(all(r.ok is True for r in rows) and all(c is not None and 20 <= c <= 38 for c in cells) and len(set(cells)) == 2,
      "each row offered, on its own target cell (binv 20..38)", [(r.ok, r.cell) for r in rows])
mt = lambda c: L.eval('CELLS[%d].a.macrotext' % c)
check(all(mt(r.cell) == '/use 0 %d' % r.s for r in rows),
      "bags-de1 device fallback (SpellCanTargetItem / ...ID both false, Disenchant current): the old /use <bag> <slot> cells", [mt(c) for c in cells])
check(all(L.eval('CELLS[%d].a.type' % c) == 'macro' and L.eval('CELLS[%d].a.item' % c) is None for c in cells),
      "a target cell has no secure item attribute (no equip path)")
vest_cell = rows[1].cell
lst = L.eval('WowCompanion._kit.list()')
check([lst[i + 1].cell for i in range(len(lst))] == cells, "the list built again: the same cells (no rewrite)")
n0 = int(L.eval('#EMITS'))
L.execute('WowCompanion._kit.was = false')
step()
e = L.eval('EMITS[#EMITS]')
check(int(L.eval('#EMITS')) == n0 + 1 and e.type == 'itarget' and e.on is True and e.kit.name == 'Disenchant',
      "the pick starts: itarget on, named Disenchant", e and dict(e))
# (review 2026-11-11) the bags change mid-pick: every listed item KEEPS its cell (a stale list's tap still hits the item it showed)
L.execute('COMBAT = true; BAG[0][5] = nil')                     # the sword is gone: the vest is now the first row
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check([(r.s, r.cell, r.ok) for r in rows] == [(6, vest_cell, True)] and mt(vest_cell) == '/use 0 6',
      "an item earlier in the bags leaves: the vest keeps its own cell, still offered (in a fight too)", [(r.s, r.cell, r.ok) for r in rows])
# a fight: a NEW item would need a cell set, which the fight forbids; that row is greyed, never answered by a plain use
L.execute('''QUAL[5003] = 2; EQUIP[5003] = "INVTYPE_WEAPON"; NAMES[5003] = "Green Axe"; CLS[5003] = { 2, 0 }; BAG[0][7] = 5003
C_Container.GetContainerNumSlots = function(b) return b == 0 and 7 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 7 } }''')
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check([(r.s, r.cell, r.ok) for r in rows] == [(6, vest_cell, True), (7, None, None)],
      "in a fight a new item gets no cell: greyed; the vest's cell untouched", [(r.s, r.cell, r.ok) for r in rows])
L.execute('COMBAT = false')
lst = L.eval('WowCompanion._kit.list()')
rows = [lst[i + 1] for i in range(len(lst))]
check(rows[1].ok is True and rows[1].cell not in (None, vest_cell) and mt(rows[1].cell) == '/use 0 7' and rows[0].cell == vest_cell,
      "out of the fight the new item gets a FREE cell; the vest still its own", [(r.s, r.cell) for r in rows])
L.execute('TARGETING, CURRENT = false, nil')
step()
check(L.eval('next(WowCompanion._kit.byKey)') is None, "the pick ended: its cells are free again")
L.execute('''TARGETING, CURRENT = true, 13262; BAG[0][7] = nil
C_Container.GetContainerNumSlots = function(b) return b == 0 and 6 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 6 } }''')
step()
# an armor kit's pick on bag gear goes through a target cell too (the same equip trap)
L.execute('TARGETING, CURRENT = false, nil; PICKING = true')
lst = L.eval('WowCompanion._kit.list()')
bagrows = [lst[i + 1] for i in range(len(lst)) if lst[i + 1].src == 'bag']
check(bagrows and all(r.cell is not None and r.cell >= 20 for r in bagrows), "a kit's bag gear rows have target cells too",
      [(r.s, r.cell) for r in bagrows])
# bags-de1: a kit's pick (SpellCanTargetItem true): its bag gear cells are TARGET ONLY ("t"): no type, no macro, target-bag / target-slot
lst = L.eval('WowCompanion._kit.list()')
bagrows = [lst[i + 1] for i in range(len(lst)) if lst[i + 1].src == 'bag']
at = lambda c, k: L.eval('CELLS[%d].a["%s"]' % (c, k))
check(bagrows and all(at(r.cell, 'type') is None and at(r.cell, 'macrotext') is None and at(r.cell, 'target-bag') == 0
                      and at(r.cell, 'target-slot') == r.s for r in bagrows),
      "bags-de1: a waiting pick's bag cells are target only (no type: a click answers the pick, never casts, uses or equips)",
      [(at(r.cell, 'type'), at(r.cell, 'target-bag'), at(r.cell, 'target-slot')) for r in bagrows])
check(all(L.eval('WowCompanion._kit.cst[%d].sh' % r.cell) == 't' for r in bagrows), "bags-de1: their shape is \"t\"")
# the PreClick guard: the slot no longer holds the cell's item -> the cell is cleared just before the click (nothing happens)
belt = bagrows[0]
L.execute('BAG[0][2] = 4240; EQUIP[4240] = "INVTYPE_WAIST"')       # another belt in the slot now
L.eval('CELLS[%d].hooks.PreClick' % belt.cell)(L.eval('CELLS[%d]' % belt.cell))
check(at(belt.cell, 'target-bag') is None and L.eval('WowCompanion._kit.void.why') == 'moved',
      "bags-de1: PreClick: the slot holds another item -> the cell cleared before the click ('moved')", L.eval('WowCompanion._kit.void.why'))
L.execute('BAG[0][2] = 4239')
# a "u" cell (the device fallback) whose pick has ended: voided at the click (never a plain /use: that would EQUIP)
L.execute('PICKING = false; TARGETING, CURRENT = true, 13262; WowCompanion._kit.byKey = {}; WowCompanion._kit.cst = {}')
L.execute('BAG[0][5] = 5001; C_Container.GetContainerNumSlots = function(b) return b == 0 and 6 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 6 } }')
lst = L.eval('WowCompanion._kit.list()')
ucell = lst[1].cell
check(L.eval('WowCompanion._kit.cst[%d].sh' % ucell) == 'u' and mt(ucell) == '/use 0 5', "the fallback cell: \"u\", /use 0 5", mt(ucell))
L.execute('TARGETING = false')
L.eval('CELLS[%d].hooks.PreClick' % ucell)(L.eval('CELLS[%d]' % ucell))
check(at(ucell, 'type') is None and at(ucell, 'macrotext') is None and L.eval('WowCompanion._kit.void.why') == 'nopick',
      "bags-de1: a \"u\" cell clicked after its pick ended: voided ('nopick'), never a plain /use that equips", (at(ucell, 'type'), mt(ucell)))
L.execute('TARGETING = true')
lst = L.eval('WowCompanion._kit.list()')
ucell = lst[1].cell
check(mt(ucell) == '/use 0 5', "... the list built again sets it again")
L.eval('CELLS[%d].hooks.PreClick' % ucell)(L.eval('CELLS[%d]' % ucell))
check(mt(ucell) == '/use 0 5', "... and while the pick is on its click is left alone (it targets)")
# PLAYER_REGEN_DISABLED: every cell that could cast or /use is cleared; "t" cells, binv 19 and 39 stay
L.execute('WowCompanion._kit.setCell(30, 0, 6, 5002, "t"); WowCompanion._kit.setCell(31, 0, 5, 5001, "c")')
check(at(31, 'type') == 'spell' and at(31, 'spell') == 13262 and at(31, 'target-bag') == 0 and at(31, 'target-slot') == 5,
      "bags-de1: a \"c\" cell = type spell 13262 + target-bag / target-slot (the game casts, then targets)", (at(31, 'type'), at(31, 'spell')))
L.execute('WowCompanion._kit.fightOff()')
check(at(ucell, 'macrotext') is None and at(31, 'type') is None and at(30, 'target-slot') == 6
      and L.eval('CELLS[39].a.macrotext') == '/stopcasting' and L.eval('BTN2.a.macrotext') == '/stopspelltarget',
      "bags-de1: the pull clears the \"u\" / \"c\" cells; the \"t\" cell, binv 19 and binv 39 stay live", (mt(ucell), at(31, 'type'), at(30, 'target-slot')))
L.execute('WowCompanion._kit.clearCell(30); TARGETING, CURRENT = false, nil; BAG[0][5] = nil; WowCompanion._kit.byKey = {}')
L.execute('C_Container.GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }')

# bags-de1: C_Spell first, the old globals second (design: "case 1: C_Spell only, globals nil, GetTargetSpellID 13262 gives ctx de")
L.execute(r"""
OLD = { SpellIsTargeting = SpellIsTargeting, IsCurrentSpell = IsCurrentSpell, GetSpellInfo = GetSpellInfo, GetTargetSpellID = C_Spell.GetTargetSpellID }
IsCurrentSpell = nil; GetSpellInfo = nil
C_Spell.GetTargetSpellID = function() return 13262 end
C_Spell.GetSpellInfo = function(id) if id == 13262 then return { name = "Disenchant", iconID = 132853, castTime = 3000 } end end
TARGETING, PICKING = false, false
""")
check(L.eval('WowCompanion._kit.ctx()') == 'de', "case 1 (C_Spell only, globals nil): GetTargetSpellID 13262 = ctx de", L.eval('WowCompanion._kit.ctx()'))
kd = L.eval('WowCompanion._kit.kitDoc()')
check(kd is not None and kd.name == 'Disenchant' and kd.icon == 132853 and kd.ct == 3000, "case 1: the spell's name / icon / cast time from C_Spell.GetSpellInfo",
      kd and (kd.name, kd.icon, kd.ct))
L.execute(r"""
C_Spell.GetTargetSpellID = nil; TARGETING = true
C_Spell.IsCurrentSpell = function(v) return v == 13262 end
""")
check(L.eval('WowCompanion._kit.de()') is True, "C_Spell.IsCurrentSpell (no global IsCurrentSpell): Disenchant current while targeting")
L.execute(r"""
C_Spell.IsCurrentSpell = nil; C_Spell.GetSpellInfo = nil
IsCurrentSpell = OLD.IsCurrentSpell; GetSpellInfo = OLD.GetSpellInfo; CURRENT = 13262
""")
check(L.eval('WowCompanion._kit.ctx()') == 'de' and L.eval('WowCompanion._kit.kitDoc().name') == 'Disenchant',
      "case 2 (the old globals only): IsCurrentSpell / GetSpellInfo still answer", L.eval('WowCompanion._kit.ctx()'))
L.execute('C_Spell.IsCurrentSpell = function(v) return false end; CURRENT = "Disenchant"')
check(L.eval('WowCompanion._kit.de()') is True, "a current spell known only by its NAME (C_Spell answers false for the id): still Disenchant")
L.execute('C_Spell.IsCurrentSpell = nil; TARGETING, CURRENT = false, nil; C_Spell.GetTargetSpellID = OLD.GetTargetSpellID')
cx = L.eval('WowCompanion._kit.probe()')
check(cx.sct is False and cx.scti is False, "bags-de1: the probe carries sct / scti (the device check)", (cx.sct, cx.scti))

# THE ROOM (review 2026-11-11, issue #126): a kit's pick (cond), THEN the Bags room taken: straight to the list, never the grid (whose X /
# Use tap the bag's own cell, and that EQUIPS gear). bags-de1: a DISENCHANT pick opens the Disenchant grid instead (tools/test_disenchant.py)
L.execute(r'''
for _, n in ipairs({ "MerchantFrame", "GossipFrame", "QuestFrame", "BankFrame", "MailFrame", "TradeFrame", "AuctionHouseFrame",
                     "GuildBankFrame", "ClassTrainerFrame", "CharacterFrame" }) do _G[n] = { IsShown = function() return false end } end
WowCompanion.capture = { version = 11, take = function() return true end, pass = function() return true end,
                         release = function() return true end, state = function() return { holder = "bags" } end }
BAG[0][5] = 5001; BAG[0][6] = 5002
C_Container.GetContainerNumSlots = function(b) return b == 0 and 6 or 0 end; WowCompanion._bagsLayout = { { bag = 0, slots = 6 } }
PICKING, COND, CONDOK = true, true, { ["bag0:5"] = true, ["bag0:6"] = true }
NOW = NOW + 30
''')
step()                                                             # the pick started before the room (KIT.was = true)
L.eval('WowCompanion._bagsTouch')(29)                             # the room taken (TOUCH_IN)
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.on is True and doc.mode == 'target' and doc.target is not None, "taken mid-pick: the room opens on the pick's list", doc and doc.mode)
L.eval('WowCompanion._bagsTouch')(33)                             # B: the game's /stopspelltarget, the list closes
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.mode == 'grid' and doc.use.stop is True, "B: the stop asked, the grid", (doc.mode, doc.use and dict(doc.use)))
step()
check(L.eval('WowCompanion._bagsCtlDoc()').mode == 'grid', "in the moment after B (the pick ending) the room stays on the grid")
seq0 = L.eval('WowCompanion._bagsCtlDoc()').use.seq
L.eval('WowCompanion._bagsTouch')(22)                             # X on a bag item while the game still picks
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.mode == 'target' and doc.use.stop is True and doc.use.seq == seq0,
      "the grid's X while a pick is on: the list, NO bag-cell use", (doc.mode, dict(doc.use)))
L.eval('WowCompanion._bagsTouch')(33); L.execute('NOW = NOW + 2')
step()
check(L.eval('WowCompanion._bagsCtlDoc()').mode == 'target', "the pick still on after the stop's moment: back on the list (every step)")
L.execute('PICKING = false')
step()
check(L.eval('WowCompanion._bagsCtlDoc()').mode == 'grid', "the pick ended: the grid")

# bags-kit3 review: the list can change under the cursor (the game's item context came late, loot); A answers the ITEM the cursor
# is on, never the row number: a gone item is not used ("pick-moved"), the list is drawn again
L.execute('PICKING = true; NOW = NOW + 2')
step()
doc = L.eval('WowCompanion._bagsCtlDoc()')
tl = doc.target.list
check(doc.mode == 'target' and [tl[i + 1].s for i in range(len(tl))] == [5, 6] and doc.target.sel == 1,
      "review: a kit's list sword, vest; cursor on the sword", (doc.mode, [tl[i + 1].s for i in range(len(tl))]))
vest_cell = tl[2].cell
L.eval('WowCompanion._bagsTouch')(38)                             # down: the vest
check(L.eval('WowCompanion._bagsCtlDoc()').target.sel == 2, "review: down puts the cursor on the vest")
L.execute('BAG[0][5] = nil')                                       # the sword leaves: the vest is row 1 now
L.eval('WowCompanion._bagsTouch')(31)                             # A
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.note == 'apply' and doc.use.cell == vest_cell,
      "review: a row above leaves, A still answers the vest (its own cell), not the row number", (doc.note, doc.use and dict(doc.use)))
L.execute('PICKING = false'); step()
L.execute('PICKING = true; BAG[0][5] = 5001; NOW = NOW + 2'); step()
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.mode == 'target' and doc.target.sel == 1 and doc.target.list[1].s == 5, "review: a new pick, cursor on the sword", doc.mode)
seq0 = doc.use and doc.use.seq
L.execute('BAG[0][5] = nil')                                       # the sword leaves before the app drew the list again
L.eval('WowCompanion._bagsTouch')(31)
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.note == 'pick-moved' and (doc.use and doc.use.seq) == seq0,
      "review: the item under the cursor is gone: A uses NOTHING (pick-moved), never the vest that slid into its row",
      (doc.note, doc.use and dict(doc.use)))
check(doc.target.sel == 1 and doc.target.list[1].s == 6, "review: the list drawn again, cursor on the vest")
L.eval('WowCompanion._bagsTouch')(31)
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.note == 'apply' and doc.use.cell is not None and at(doc.use.cell, 'target-slot') == 6 and at(doc.use.cell, 'type') is None,
      "review: A again (the vest now drawn): the vest's target-only cell", (doc.note, doc.use and dict(doc.use)))
# the pick's type changes while the list is up: the room reports (the app draws the filtered list)
L.execute('PICKING = false'); step()
L.execute(r"""
PICKING = true; ENCHANTING = false; COND = false; NOW = NOW + 2
""")
step()
seqA = int(L.eval('WowCompanion._bagsCtlDoc().seq'))
L.execute('COND = true; CONDOK = { inv5 = true }'); step()
doc = L.eval('WowCompanion._bagsCtlDoc()')
check(doc.mode == 'target' and int(doc.seq) > seqA and doc.target.cx.ctx == 'cond',
      "review: spell -> cond mid-pick: reported again (the filtered list)", (doc.mode, doc.seq, seqA))
L.execute(r"""
COND = false; PICKING = false; BAG[0][5] = nil; BAG[0][6] = nil; WowCompanion._bagsLayout = { { bag = 0, slots = 4 } }
C_Container.GetContainerNumSlots = function(b) return b == 0 and 4 or 0 end
""")
step()
check(L.eval('next(WowCompanion._kit.byKey)') is None and all(L.eval('WowCompanion._kit.cst[%d]' % c) is None for c in range(20, 39)),
      "bags-de1: the pick ended: its cells let go AND cleared (no target left behind)")
L.execute('PICKING = true'); step()                       # a pick on, so the end below is a real change

# bags-t7 (issue 713, the owner's pick 12-17: "713 enchant the other player's slot"): a trade open and Interact's seventh-slot cell armed:
# "Choose an item" lists the partner's "Will not be traded" slot FIRST, its row the secure cell itrain col 3; never for Disenchant / Feed Pet
L.execute('''
ENCHANTING = true; FITS = { inv5 = true }
WowCompanion.tradeEnch7 = function() return { sec = "itrain", col = 3, name = "Their Sword", icon = 1, q = 3 } end
''')
lst = L.eval('WowCompanion._kit.list()')
r1 = lst[1]
check(r1 is not None and r1.src == 'trade' and r1.col == 3 and r1.sec == 'itrain' and r1.ok is True and r1.name == 'Their Sword',
      "bags-t7: an enchant's pick in a trade: the partner's seventh slot is the first row (itrain col 3)", r1 and dict(r1))
check(L.eval('WowCompanion._kit.key')(r1) == 't7', "bags-t7: the row's key is t7 (the cursor stays on it)")
check(lst[2] is not None and lst[2].src == 'inv' and lst[2].slot == 5, "bags-t7: your own fitting items follow it", lst[2] and dict(lst[2]))
lde = L.eval('WowCompanion._kit.list("de")')
check(all(lde[i + 1].src != 'trade' for i in range(len(lde))), "bags-t7: never in the Disenchant list")
L.execute('WowCompanion.tradeEnch7 = function() return nil end')
lst = L.eval('WowCompanion._kit.list()')
check(all(lst[i + 1].src != 'trade' for i in range(len(lst))), "bags-t7: the slot not armed (no trade, no item there): no row")
L.execute('WowCompanion.tradeEnch7 = nil; ENCHANTING = false; FITS = {}')
lst = L.eval('WowCompanion._kit.list()')
check(all(lst[i + 1].src != 'trade' for i in range(len(lst))), "bags-t7: no Interact (tradeEnch7 absent): no row")
check('elseif e.src == "trade" then' in SRC and 'ctl.use = { t7 = true, seq = ctl.seq + 1 }' in SRC,
      "bags-t7: A on the trade row asks the app to tap Interact's cell (use.t7), never a bag cell")

# the end of the pick, and the stop
L.execute('PICKING = false')                                       # the game's /stopspelltarget ran (binv 19)
step()
e = L.eval('EMITS[#EMITS]')
check(e.type == 'itarget' and e.on is False, "the pick ended: itarget off", dict(e))
check(not any('SetBinding' in ln or 'CreateMacro' in ln or 'SetCVar' in ln for ln in SRC.splitlines() if 'KIT' in ln or 'kit' in ln),
      "no trace: no binding, macro or CVar in the kit code")

print('ALL PASS (%d checks)' % passes if fails == 0 else '%d FAILED (of %d)' % (fails, fails + passes))
sys.exit(1 if fails else 0)

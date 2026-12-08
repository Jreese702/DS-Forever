"""bags-de2 / Interact i181 END TO END (feat/disenchant-rework; the user, 2026-12-06: "I want to make the disenchant window better, make it only
take up the left half, and the loot pop up on the right. so that its not flashing through a ton of screens. also low key making it work so
that I can hold a to continue looting and disenchanting everything would be super nice"). The REAL Bags.lua and Interact.lua (+ the world's
other files) under tools/wowstub.py's STRICT game, the hardware through Interact's grab frame (OnGamePadButtonDown / Up), as
test_bags_lootpad.py drives it:

  - the Disenchant grid's A acts on its PRESS (capture `both`): one disenchant request;
  - OUR disenchant's loot window (not auto loot) opens: the grid KEEPS the pad (Interact v22 "own"): no holder change, no loot pop-up in the
    interact document (nothing flips on the bottom screen), the bags document lists the window's slots (bulk.lw);
  - A still held when it opened: every slot taken (LootSlot, Interact's Loot All pace), no second disenchant however long A is held;
  - A pressed on our open loot: the loot taken and nothing more (bags-de4: loot and Disenchant apart); the next press disenchants;
  - bags full: the window goes to the ordinary pop-up (capture.lootPop -> holder npc, the pop-up in the document) and the grid takes the
    pad back when it closes (no Home); the room left with our loot open: Interact's watchdog hands the window to the pop-up itself;
  - no lockdown breach, no spied call, no handle / snippet / Lua error.

    python -B tools/test_disenchant_loot_world.py
"""
import os
import sys

from wowstub import ADDONS, ADDON_OF, F, SRC, WORLD_FILES, boot_world, docs

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


for _k, (_d, _f) in {"bags": ("WowCompanion", "Bags.lua"), "spellsroom": ("WowCompanionSpells", "Spells.lua")}.items():
    F[_k] = os.path.join(ADDONS, _d, _f)
    SRC[_k] = open(F[_k], encoding="utf-8").read()
    ADDON_OF[_k] = _d
FILES = tuple(list(WORLD_FILES[:2]) + ["bags"] + list(WORLD_FILES[2:7]) + ["spellsroom"] + list(WORLD_FILES[7:]))
LOGIN = ('for _, a in ipairs({ "WowCompanion", "WowCompanionQuests", "WowCompanionHub", "WowCompanionInteract", "WowCompanionSpells" }) do '
         'fire("ADDON_LOADED", a) end; fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')

PRE = r'''
mkwin("LootFrame", false); mkwin("StaticPopup1", false)
CreateFrame("Frame", "GamepadPersistentInputLegend", UIParent); CreateFrame("Frame", "GameTooltip", UIParent)
-- the disenchant's loot (Strange Dust x3, Lesser Magic Essence); LootSlot takes a slot unless the bags are FULL; the last one taken closes
-- the window the game's way (LOOT_CLOSED, then the frame hides)
LOOTS, FULL = {}, false
function NEWLOOT() LOOTS = { { 132871, "Strange Dust", 3, nil, 1 }, { 132874, "Lesser Magic Essence", 1, nil, 2 } } end
function GetNumLootItems() if LootFrame._shown == false then return 0 end; return #LOOTS end
function GetLootSlotInfo(i) local l = LOOTS[i]; if l and not l.taken then return l[1], l[2], l[3], l[4], l[5], false, false, nil, true, false end end
function GetLootSlotLink(i) return nil end
function LOOTCLOSE() LootFrame.isOpen = false; fire("LOOT_CLOSED"); C_Timer.After(0.1, function() LootFrame:Hide() end) end
function LootSlot(i)
    ACTIONS[#ACTIONS + 1] = { kind = "lootslot", slot = i }
    if FULL or not LOOTS[i] then return end
    LOOTS[i].taken = true
    for _, l in ipairs(LOOTS) do if not l.taken then return end end
    C_Timer.After(0.05, LOOTCLOSE)
end
function LOOTOPEN() NEWLOOT(); LootFrame:Show(); LootFrame.isOpen = true; fire("LOOT_OPENED", false) end
LootFrame:HookScript("OnShow", function() LootFrame.isOpen = true end)
LootFrame.CloseButton:SetScript("OnClick", function()
    if LootFrame._shown == false or LootFrame.closing then return end
    LootFrame.closing = true
    ACTIONS[#ACTIONS + 1] = { kind = "close", frame = "LootFrame" }
    C_Timer.After(0.02, function() LootFrame.isOpen = false; fire("LOOT_CLOSED"); C_Timer.After(0.1, function() LootFrame:Hide(); LootFrame.closing = nil end) end)
end)
ERR_INV_FULL = "Inventory is full."
-- Disenchant known; Enchanting 120
C_SpellBook = setmetatable({ ContainsAnyDisenchantSpell = function() return true end }, { __index = function() return STUB end })
function GetProfessions() return 5, nil end
function GetProfessionInfo(i) if i == 5 then return "Enchanting", 1, 120, 300, 0, 0, 333 end end
function UnitCastingInfo() return nil end
function UnitChannelInfo() return nil end
function SpellIsTargeting() return false end
-- the backpack: six green boots
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
C_Container = fallback({
    GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerItemID = function(b, s) if b == 0 and s <= 6 then return 7100 + s end end,
    GetContainerItemInfo = function(b, s) if b == 0 and s <= 6 then return { itemID = 7100 + s, stackCount = 1, quality = 2, iconFileID = 1 } end end,
    GetContainerItemLink = function() return nil end, PickupContainerItem = function() end,
})
C_Item = fallback({
    GetItemInfoInstant = function(id) if id > 7100 and id <= 7106 then return id, "Armor", "Leather", "INVTYPE_FEET", 1, 4, 2 end end,
    GetItemNameByID = function(id) return "Boots " .. id end,
})
function Frame:SetPropagateKeyboardInput(on) self._prop = on and true or false end
function hwPad(key, down)
    local g = rawget(_G, "WowCompanionInteractGrab")
    local fn = g and g._shown ~= false and g.scripts[down and "OnGamePadButtonDown" or "OnGamePadButtonUp"]
    if not fn then return hwEdge(key, down) end
    g._prop = true
    fn(g, key)
    if g._prop then return hwEdge(key, down) end
    return "frame"
end
-- OUR disenchant runs to its end (the grid's last request, as the game's cast events for it)
function DECAST()
    local DE = WowCompanion._de
    if not DE.tap or DE.tap.ended or NOW - DE.tap.at > 2 then DE.tap = { b = 0, s = 6, id = 7106, at = NOW } end
    DE.event("UNIT_SPELLCAST_START", "player", "g", 13262); DE.event("UNIT_SPELLCAST_SUCCEEDED", "player", "g", 13262)
end
USES = 0
'''


def world():
    L, errs = boot_world(files=FILES, pre=PRE, login=LOGIN)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.eval('hwTap')('bmvq', 29)                     # the room entered by touch
    L.execute('advance(0.5)')
    L.execute('''local DE = WowCompanion._de; local fire0 = DE.fire
DE.fire = function(...) local t0 = DE.tap; fire0(...); if DE.tap ~= t0 then USES = USES + 1 end end''')
    L.eval('WowCompanion._bagsTouch')(27)
    L.eval('WowCompanion._bagsShutTap')(9)          # the strip's Disenchant icon: the grid
    L.execute('advance(0.5)')
    return L


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def holder(L):
    return L.eval('WowCompanion.capture.state().holder')


def ctl(L):
    c = L.eval('WowCompanion._bagsCtlDoc()')
    return {k: c[k] for k in ('on', 'note', 'mode')} if c is not None else {}


def bulk(L):
    c = L.eval('WowCompanion._bagsCtlDoc()')
    return c['bulk'] if c is not None else None


def idoc(L):
    d = docs(L, 0, 'interact')
    return d[-1] if d else {}


def loots(L):
    return [a['slot'] for a in lst(L, 'ACTIONS') if a['kind'] == 'lootslot']


W = world()

check(W.eval('WowCompanion.capture.version') >= 22 and W.eval('type(WowCompanion.capture.lootPop)') == 'function',
      "Interact's capture is v22 or later with lootPop (v23: i182's Make Space for a craft)", W.eval('WowCompanion.capture.version'))
check(holder(W) == 'bags' and ctl(W).get('mode') == 'bulk', "the Disenchant grid holds the pad", (holder(W), ctl(W)))
check(W.eval('__IN.G.spec.both and __IN.G.spec.both.PAD1') is True, "the grid's take asked for A's two edges (both)")

# 1) A held: the press asks ONE disenchant; the cast ends; our loot opens while A is still down
W.eval('hwPad')('PAD1', True)
W.execute('advance(0.1)')
check(W.eval('USES') == 1 and ctl(W).get('note') == 'de-go', "A's PRESS: one disenchant asked (no wait for the release)", (W.eval('USES'), ctl(W)))
W.execute('advance(1.4); DECAST(); LOOTOPEN(); advance(1.0)')
d = idoc(W)
check(holder(W) == 'bags' and ctl(W).get('on') is True and ctl(W).get('mode') == 'bulk',
      "OUR loot window: the grid KEEPS the pad (no hand-over, nothing flips)", (holder(W), ctl(W)))
check(d.get('loot') is None and (d.get('lootPass') or {}).get('own') == 1,
      "... no loot pop-up in the interact document; Interact counts an 'own' pass", (d.get('loot') is not None, d.get('lootPass')))
check(loots(W) == [1, 2], "A still held: every slot taken (LootSlot 1, 2)", loots(W))
W.execute('advance(0.5)')
check(W.eval('LootFrame._shown') is False and W.eval('USES') == 1, "the window closed by itself; still ONE disenchant", W.eval('USES'))
W.execute('advance(10)')
check(W.eval('USES') == 1, "A held for ten seconds more: never a second disenchant (one press per protected cast)", W.eval('USES'))
W.eval('hwPad')('PAD1', False)
W.execute('advance(0.3)')
check(W.eval('USES') == 1, "the release: nothing", W.eval('USES'))

# 2) the next: our loot waits in the right half; A = take it, then this press's one disenchant
W.execute('ACTIONS = {}; DECAST(); LOOTOPEN(); advance(0.5)')
b = bulk(W)
check(b is not None and b['lw'] is not None and len(b['lw']['items']) == 2 and b['lw']['own'] is True and loots(W) == [],
      "A not held: our loot listed in the grid's document (the right half), nothing taken", b and b['lw'])
W.eval('hwPad')('PAD1', True)
W.execute('advance(0.05)')
check(W.eval('USES') == 1 and loots(W) == [1], "A's press on our loot: the first slot at once, no disenchant yet", (W.eval('USES'), loots(W)))
W.execute('advance(0.6)')
check(loots(W) == [1, 2] and W.eval('USES') == 1 and holder(W) == 'bags',
      "[de4] the window closed: the loot taken, NO disenchant behind it, the grid holding", (loots(W), W.eval('USES'), holder(W)))
W.eval('hwPad')('PAD1', False)
W.execute('advance(3)')
check(W.eval('USES') == 1, "[de4] nothing more", W.eval('USES'))
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False); W.execute('advance(0.3)')
check(W.eval('USES') == 2 and ctl(W).get('note') == 'de-go', "[de4] the NEXT press: its one disenchant", (W.eval('USES'), ctl(W)))
W.execute('advance(1.4)')

# 3) bags full: the ordinary pop-up, then the grid takes the pad back
W.execute('ACTIONS = {}; FULL = true; DECAST(); LOOTOPEN(); advance(0.5)')
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False)
W.execute('advance(1.5)')
d = idoc(W)
check(holder(W) == 'npc' and d.get('loot') is not None and (d.get('lootPass') or {}).get('pop') == 1,
      "bags full: our loot window goes to the ordinary pop-up (holder npc, the pop-up in the document)", (holder(W), d.get('lootPass')))
check(ctl(W).get('on') is False and W.eval('WowCompanion._de.resume ~= nil') is True and W.eval('USES') == 2,
      "... the grid waits for it (the lootwait take-back armed), no disenchant", (ctl(W), W.eval('USES')))
wb = bulk(W)
check(wb is not None and W.eval('#WowCompanion._bagsCtlDoc().bulk.list') > 0 and W.eval('WowCompanion._bagsCtlDoc().resume') is True,
      "the user's ruling (12-06, full bags): the waiting grid's own document still rides along (the room draws the grid, never the Bags grid)",
      (wb is not None, ctl(W)))
W.execute('FULL = false; LootFrame.CloseButton:Click(); advance(2)')
check(holder(W) == 'bags' and ctl(W).get('mode') == 'bulk' and ctl(W).get('on') is True,
      "the pop-up closed: the grid takes the pad back (never Home)", (holder(W), ctl(W)))

# 4) the room left with our loot open: Interact's watchdog hands it to the pop-up (never dimmed with nobody showing it)
W.execute('advance(5); DECAST(); LOOTOPEN(); advance(0.3)')
check(holder(W) == 'bags' and idoc(W).get('loot') is None, "(our loot again, kept)", holder(W))
W.execute('WowCompanion._bagsTouch(30); advance(1.5)')
d = idoc(W)
check(d.get('loot') is not None and W.eval('__IN.N.lootPassOwn') is None,
      "the room left by touch: the watchdog put the loot window in the pop-up", (d.get('loot') is not None, holder(W)))
W.execute('LOOTCLOSE(); advance(1)')
check(clean(W) == {}, "no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))

print('passes %d, failed: %d' % (passes, fails))
sys.exit(1 if fails else 0)

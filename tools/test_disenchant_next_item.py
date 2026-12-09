"""bags-de7 (fix/de-nothing; the user, 2026-12-08, on 1.0.49: "More then half the time when I disenchanted its not working still again";
their pick for what they see: "Nothing happens" - the press, and no cast starts at all).

THE REAL ITEM LIFE, END TO END. The earlier world tests (test_disenchant_loot_world.py) keep the six boots in the bag for ever and fake the
cast (DECAST). The game does not: the item a disenchant took stays in its bag slot, LOCKED, while its loot window is open, and is destroyed
only when the loot is released (the loot window's close: LOOT_CLOSED first, the item's removal a server message later). So right after the
loot was taken the grid's cursor was still on that dying item:
  - the press held for the close (bags-de6's wait-close) was made at LOOT_CLOSED on the cursor's item - the locked one: "refused-locked";
  - a press just after the close, before the bags' update: the same item, or its key already gone: "refused-moved";
  - the button greyed (the cursor's item locked) with no window on the screen.
Every one of them a press with no cast. This runs the REAL Bags.lua / Interact.lua under tools/wowstub.py's strict game with the item's real
life (locked during the cast and the loot, gone a moment after LOOT_CLOSED), the app's tap on the secure cell (binv, after the app's lag,
through the cell's PreClick), and the player pressing A for the next disenchant as soon as the loot window has gone. Each press must give
ONE cast on the NEXT item; a press the grid cannot arm yet is held (and said) and never lost; never a cast without a press.

    python -B tools/test_disenchant_next_item.py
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
-- THE BAG: eight green boots; LOCK = the game's lock (a cast's target, an item whose loot window is open)
BAG, LOCK = {}, {}
for s = 1, 8 do BAG[s] = 7100 + s end
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
C_Container = fallback({
    GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerItemID = function(b, s) if b == 0 then return BAG[s] end end,
    GetContainerItemInfo = function(b, s) if b == 0 and BAG[s] then return { itemID = BAG[s], stackCount = 1, quality = 2, iconFileID = 1,
                                                                             isLocked = LOCK[s] and true or false } end end,
    GetContainerItemLink = function() return nil end, PickupContainerItem = function() end,
})
C_Item = fallback({
    GetItemInfoInstant = function(id) if id > 7100 and id <= 7108 then return id, "Armor", "Leather", "INVTYPE_FEET", 1, 4, 2 end end,
    GetItemNameByID = function(id) return "Boots " .. id end,
})
C_SpellBook = setmetatable({ ContainsAnyDisenchantSpell = function() return true end }, { __index = function() return STUB end })
function GetProfessions() return 5, nil end
function GetProfessionInfo(i) if i == 5 then return "Enchanting", 1, 120, 300, 0, 0, 333 end end
DE_CASTING = false
function UnitCastingInfo(u) if u == "player" and DE_CASTING then return "Disenchant" end return nil end
function UnitChannelInfo() return nil end
function SpellIsTargeting() return false end
ERR_INV_FULL = "Inventory is full."
-- THE LOOT: two slots; LAG = the server's answer to a LootSlot (s); the last slot taken closes the window (LOOT_CLOSED); the item the
-- disenchant took is destroyed DESTROY_LAG after the close (the loot's release), never before
LOOTS, LAG, DESTROY_LAG, AUTO = {}, 0.3, 0.25, false
LOOTFOR = false
function GetNumLootItems() if LootFrame._shown == false then return 0 end; return #LOOTS end
function GetLootSlotInfo(i) local l = LOOTS[i]; if l and not l.taken then return l[1], l[2], l[3], l[4], l[5], false, false, nil, true, false end end
function LootSlotHasItem(i) local l = LOOTS[i]; return l ~= nil and not l.taken end
function GetLootSlotLink(i) return nil end
function LOOTCLOSE()
    LootFrame.isOpen = false; fire("LOOT_CLOSED"); C_Timer.After(0.1, function() LootFrame:Hide() end)
    local s = LOOTFOR
    LOOTFOR = false
    if s then C_Timer.After(DESTROY_LAG, function() BAG[s] = nil; LOCK[s] = nil; fire("BAG_UPDATE_DELAYED") end) end
end
function LootSlot(i)
    ACTIONS[#ACTIONS + 1] = { kind = "lootslot", slot = i }
    if not LOOTS[i] then return end
    local function take()
        if LOOTS[i].taken or LootFrame._shown == false then return end
        LOOTS[i].taken = true
        fire("LOOT_SLOT_CLEARED", i)
        for _, l in ipairs(LOOTS) do if not l.taken then return end end
        C_Timer.After(LAG > 0 and LAG or 0.05, LOOTCLOSE)
    end
    if LAG > 0 then C_Timer.After(LAG, take) else take() end
end
function LOOTOPEN(s)
    LOOTS = { { 132871, "Strange Dust", 3, nil, 1 }, { 132874, "Lesser Magic Essence", 1, nil, 2 } }
    LOOTFOR = s
    LootFrame:Show(); LootFrame.isOpen = true; fire("LOOT_OPENED", AUTO)
    if AUTO then C_Timer.After(0.02, function() for i = 1, #LOOTS do LootSlot(i) end end) end
end
-- THE GAME'S ANSWER TO A CLICK OF A "c" CELL (type spell 13262 + target-bag / target-slot): the cast on that item when it can be cast
-- (not locked, no loot window, no cast running), else the game's refusal (nothing starts). CASTS = the casts that started, by slot
CASTS, REFUSED, CT = {}, {}, 1.5
function GAMECLICK(col)
    local btn = WowCompanion.pad.rows.binv.cells[col]
    local n0 = #ACTIONS
    hwTap("binv", col)
    local acted = false
    for k = n0 + 1, #ACTIONS do if ACTIONS[k].kind == "spell" and ACTIONS[k].spell == 13262 then acted = true end end
    if not acted then return "void" end
    local s = btn.a["target-slot"]
    if DE_CASTING or LootFrame.isOpen or not BAG[s] or LOCK[s] then
        REFUSED[#REFUSED + 1] = s
        fire("UNIT_SPELLCAST_FAILED", "player", "g", 13262)
        return "refused"
    end
    CASTS[#CASTS + 1] = s
    LOCK[s] = true; DE_CASTING = true
    fire("UNIT_SPELLCAST_START", "player", "g", 13262)
    C_Timer.After(CT, function()
        DE_CASTING = false
        fire("UNIT_SPELLCAST_SUCCEEDED", "player", "g", 13262)
        C_Timer.After(0.05, function() LOOTOPEN(s) end)
    end)
    return "cast"
end
-- THE APP: a new bags.ctl.use (its seq) = ONE tap on its cell, APP_LAG later (the document's way to the app, the quiet pad's wait
-- for A's release, the tap's way back)
APP_LAG, USESEEN, TAPS = 0.35, false, {}
function APPSTEP()
    local c = WowCompanion._bagsCtlDoc()
    local u = c and c.use
    if not (u and u.cell) or u.seq == USESEEN then return end
    USESEEN = u.seq
    local col = u.cell
    C_Timer.After(APP_LAG, function() TAPS[#TAPS + 1] = GAMECLICK(col) end)
end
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
'''


def world(lag=0.3, destroy=0.25, auto=False):
    L, errs = boot_world(files=FILES, pre=PRE, login=LOGIN)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.eval('hwTap')('bmvq', 29)                     # the room entered by touch
    L.execute('advance(0.5)')
    L.eval('WowCompanion._bagsTouch')(27)
    L.eval('WowCompanion._bagsShutTap')(9)          # the strip's Disenchant icon: the grid
    L.execute('advance(0.5); USESEEN = (WowCompanion._bagsCtlDoc().use or {}).seq')
    L.execute('LAG, DESTROY_LAG, AUTO = %s, %s, %s' % (lag, destroy, 'true' if auto else 'false'))
    return L


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def bulk(L):
    c = L.eval('WowCompanion._bagsCtlDoc()')
    return c['bulk'] if c is not None else None


def tick(L, s):
    """s seconds of game time, the app reading every document (50 ms)"""
    t = 0.0
    while t < s - 1e-9:
        L.execute('APPSTEP(); advance(0.05)')
        t += 0.05
    L.execute('APPSTEP()')


def press(L):
    L.eval('hwPad')('PAD1', True); tick(L, 0.1); L.eval('hwPad')('PAD1', False)


def whys(L, seen):
    b = bulk(L)
    w = b['why'] if b is not None else None
    if w is not None and w['n'] not in seen:
        seen[w['n']] = w['k'] + ': ' + str(w['f'])


def chain(lag, destroy, auto, n=6, gap=0.0):
    """n disenchants, the player pressing A for the next one [gap] s after the grid's loot window has gone"""
    L = world(lag, destroy, auto)
    seen, presses, lost = {}, 0, []
    for k in range(n):
        c0 = len(lst(L, 'CASTS'))
        press(L); presses += 1
        t = 0.0
        while len(lst(L, 'CASTS')) == c0 and t < 3.5:
            tick(L, 0.05); t += 0.05
            whys(L, seen)
        if len(lst(L, 'CASTS')) == c0:
            lost.append(k)
            tick(L, 3.0)
            continue
        tick(L, 1.6)                                    # the cast; the loot opens
        if not auto:
            press(L); presses += 1                       # Loot All (the grid's A on our loot window)
        t = 0.0
        while t < 4.0:                                  # until the loot window has gone from the grid
            b = bulk(L)
            if b is not None and b['lw'] is None and not L.eval('LootFrame.isOpen and #LOOTS > 0 and not LOOTS[1].taken'):
                break
            tick(L, 0.05); t += 0.05
        whys(L, seen)
        if gap:
            tick(L, gap)
    tick(L, 3.0)
    whys(L, seen)
    return {'casts': lst(L, 'CASTS'), 'refused': lst(L, 'REFUSED'), 'taps': lst(L, 'TAPS'), 'lost': lost, 'why': seen,
            'clean': clean(L), 'L': L}


for lag in (0.05, 0.3, 0.8):
    for destroy in (0.05, 0.25, 0.6):
        for auto in (False, True):
            how = "%s, loot lag %s s, item gone %s s after the close" % ("auto loot" if auto else "Loot All", lag, destroy)
            r = chain(lag, destroy, auto)
            check(r['lost'] == [] and len(r['casts']) == 6,
                  "[de7] (%s) six disenchants, A for the next as soon as the loot has gone: each press its ONE cast" % how,
                  (r['lost'], r['casts'], r['taps'], r['why']))
            check(len(set(r['casts'])) == len(r['casts']), "[de7] (%s) each cast on a NEW item, never the one being destroyed" % how,
                  r['casts'])
            check(r['refused'] == [] and 'void' not in r['taps'], "[de7] (%s) no tap the game refused, none voided" % how,
                  (r['refused'], r['taps']))
            check(r['clean'] == {}, "[de7] (%s) no lockdown breach, no spied call, no Lua error" % how, r['clean'])

# the item just disenchanted is left out of the grid at once (it only waits in its slot for the loot's release): the cursor is on the
# next item while the loot shows, and the Disenchant button is lit as soon as the loot has gone (never greyed by a dying, locked item)
L = world(0.3, 0.6, False)
press(L); tick(L, 0.5)
c = lst(L, 'CASTS')
tick(L, 1.6)
b = bulk(L)
ids = [e['id'] for e in b['list'].values()]
check(len(c) == 1 and (7100 + c[0]) not in ids and L.eval('BAG[%d] ~= nil and LOCK[%d] == true' % (c[0], c[0])),
      "[de7] the loot open, the item still in its slot (locked): not listed in the grid", (c, ids))
sel = b['list'][b['sel']]
check(sel['id'] != 7100 + c[0] and not sel['lk'], "[de7] ... the cursor on the next item (not locked)", sel)
press(L); tick(L, 0.6)
b = bulk(L)
check(b['lw'] is None and not b['loot'] and not b['list'][b['sel']]['lk'],
      "[de7] the loot taken (LOOT_CLOSED maybe still on its way): no window, the button's item not locked", b['lw'])
tick(L, 3)
check(len(lst(L, 'CASTS')) == 1, "[de7] ... and nothing cast without a press", lst(L, 'CASTS'))
# an item that stays after its loot closed (never destroyed) comes back after GONE_S
L.execute('BAG[8] = 7108; LOCK[8] = nil')
L.execute('WowCompanion._de.gone = { b = 0, s = 8, id = 7108, at = NOW, closedAt = NOW }')
check(7108 not in [e['id'] for e in bulk(L)['list'].values()], "[de7] a disenchanted item still there just after the close: left out")
tick(L, 6)
check(7108 in [e['id'] for e in bulk(L)['list'].values()], "[de7] ... still there GONE_S after the close: listed again")

# A HELD PRESS IS SAID: a press while our emptied window closes is held (doc nxt, "Getting ready" in the app), and made once at the close
L = world(0.8, 0.25, False)
press(L); tick(L, 2.0)                                  # cast, loot open
press(L)                                                # Loot All
tick(L, 0.95)                                           # the slots cleared (0.8 s), LOOT_CLOSED 0.8 s later
b = bulk(L)
check(L.eval('WowCompanion._de.lootOpen') is True and b['lw'] is None, "(our window emptied, the close on its way)", b['lw'])
c0 = len(lst(L, 'CASTS'))
press(L); tick(L, 0.1)
b = bulk(L)
check(b['nxt'] is True and b['why']['k'] == 'wait-close', "[de7] the press is HELD: the doc's nxt (the app's Getting ready), said",
      (b['nxt'], b['why']))
tick(L, 2.0)
check(len(lst(L, 'CASTS')) == c0 + 1 and not bulk(L)['nxt'], "[de7] ... made at the close: ONE cast, the note gone",
      len(lst(L, 'CASTS')) - c0)

# a held press whose close never comes and whose window never empties (auto loot stuck): never made late, and SAID when dropped
L = world(0.3, 0.25, False)
press(L); tick(L, 2.0)
L.execute('LOOTCLOSE0 = LOOTCLOSE; LOOTCLOSE = function() end; WowCompanion._de.lootAuto = true')
c0 = len(lst(L, 'CASTS'))
press(L); tick(L, 0.2)
check(bulk(L)['nxt'] is True, "[de7] (auto loot) a press while the game takes the loot: held, not sent to Loot All",
      bulk(L)['why'])
L.execute('for i = 1, #LOOTS do LOOTS[i].taken = false end')   # the auto loot never takes it (bags full)
tick(L, 4.0)
b = bulk(L)
check(len(lst(L, 'CASTS')) == c0 and not b['nxt'] and b['why']['k'] == 'refused-expired',
      "[de7] ... no close in QUEUE_S: dropped, never cast late, and said (refused-expired)", (len(lst(L, 'CASTS')) - c0, b['why']))
L.execute('LOOTCLOSE = LOOTCLOSE0')

# a tap voided at the click (the item left its slot between the press and the tap): said (void-moved), the tile's fail, no busy after it
L = world(0.3, 0.25, False)
L.execute('APP_LAG = 0.6')
press(L); tick(L, 0.2)
c = L.eval('WowCompanion._bagsCtlDoc().use')
L.execute('BAG[%d] = nil' % L.eval('WowCompanion._kit.cst[%d].s' % c['cell']))
tick(L, 0.6)
b = bulk(L)
check(lst(L, 'TAPS') == ['void'] and b['why']['k'] == 'void-moved' and (b['fail'] or {'why': None})['why'] == 'moved',
      "[de7] a voided tap is said (void-moved) and shown (the tile's fail)", (lst(L, 'TAPS'), b['why'], b['fail']))
check(not L.eval('WowCompanion._de.pending()'), "[de7] ... and the next press is not refused busy for it")
press(L); tick(L, 1.0)
check(len(lst(L, 'CASTS')) == 1, "[de7] ... the next press casts", lst(L, 'CASTS'))

print('passes %d, failed: %d' % (passes, fails))
sys.exit(1 if fails else 0)

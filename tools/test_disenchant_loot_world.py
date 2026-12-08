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
-- bags-de5: LAG = the server's answer (s): the slot clears (LOOT_SLOT_CLEARED) that long after the LootSlot, the window closes that long
-- after its last slot cleared - as the game does it; 0 = at once (the earlier sections)
LAG = 0
function LootSlot(i)
    ACTIONS[#ACTIONS + 1] = { kind = "lootslot", slot = i }
    if FULL or not LOOTS[i] then return end
    local function take()
        if LOOTS[i].taken or LootFrame._shown == false then return end
        LOOTS[i].taken = true
        if LAG > 0 then fire("LOOT_SLOT_CLEARED", i) end
        for _, l in ipairs(LOOTS) do if not l.taken then return end end
        C_Timer.After(LAG > 0 and LAG or 0.05, LOOTCLOSE)
    end
    if LAG > 0 then C_Timer.After(LAG, take) else take() end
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
# (bags-de5: with no "Inventory is full." heard the take waits LOOT_STUCK_S for the server first; the error itself hands over at once, below)
W.execute('ACTIONS = {}; FULL = true; DECAST(); LOOTOPEN(); advance(0.5)')
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False)
W.execute('advance(1.0)')
check(holder(W) == 'bags' and idoc(W).get('loot') is None, "[de5] bags full, no error heard yet: still ours a second later (the server may yet answer)",
      holder(W))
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

# 3b) bags-de5 (the user, 2026-12-08, on test 1610: "the loot window still flashes twice when disenchanting, once to show the loot and
# another blank window after including the loot all button on it."): the server answers each LootSlot 0.8 s later (the Thor's link). The
# loot shows ONCE (the grid's own window), is taken, and then NOTHING: no loot pop-up in any interact document, the pad never leaves the grid,
# and the grid's window goes when its slots have cleared - never an empty window
# first with no lag at all: the game's own close (LOOT_CLOSED, its LootFrame hidden 0.1 s later when the fade has run) must not bring a
# loot window into the interact document for that gap (Interact i190: LOOT.closed) - that was an empty window on EVERY disenchant
W.execute('advance(5); ACTIONS = {}; DECAST(); LOOTOPEN(); advance(0.5)')
n0 = len(docs(W, 0, 'interact'))
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False)
for _ in range(20):
    W.execute('advance(0.05)')
popups = [d for d in docs(W, 0, 'interact')[n0:] if d.get('loot') is not None]
check(loots(W) == [1, 2] and popups == [] and holder(W) == 'bags' and W.eval('LootFrame._shown') is False,
      "[de5] (no lag) taken and closed: no interact document carried a loot window, not even while the game's frame faded out",
      (loots(W), len(popups), holder(W)))
W.execute('advance(5); ACTIONS = {}; LAG = 0.8; DECAST(); LOOTOPEN(); advance(0.5)')
n0 = len(docs(W, 0, 'interact'))
b0 = bulk(W)
check(b0 is not None and b0['lw'] is not None and len(b0['lw']['items']) == 2, "[de5] (lag 0.8 s) our loot shown once, in the grid", b0 and b0['lw'])
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False)
seen = []
for _ in range(40):
    W.execute('advance(0.1)')
    _b = bulk(W)
    lw = _b['lw'] if _b is not None else None
    seen.append(None if lw is None else len(lw['items']))
    if holder(W) != 'bags':
        break
popups = [d for d in docs(W, 0, 'interact')[n0:] if d.get('loot') is not None]
check(loots(W) == [1, 2], "[de5] A took both slots", loots(W))
check(popups == [] and holder(W) == 'bags', "[de5] NO second window: no loot pop-up in any interact document, the grid kept the pad",
      (len(popups), holder(W)))
check(W.eval('LootFrame._shown') is False and (bulk(W) is None or bulk(W)['lw'] is None), "[de5] the game's window closed by itself; ours gone with it",
      W.eval('LootFrame._shown'))
check(0 not in seen, "[de5] the grid never listed an empty loot window (no zero-item window)", seen)
check((idoc(W).get('lootPass') or {}).get('pop') == 1, "[de5] no hand-over to the pop-up counted (still the one of the full-bags section)",
      idoc(W).get('lootPass'))
# the real full bags with the lag: the game says "Inventory is full." a round trip after the LootSlot - the pop-up then, once
W.execute('advance(3); ACTIONS = {}; FULL = true; DECAST(); LOOTOPEN(); advance(0.5)')
W.eval('hwPad')('PAD1', True); W.execute('advance(0.1)'); W.eval('hwPad')('PAD1', False)
W.execute('advance(0.4)')
check(holder(W) == 'bags', "[de5] (bags full, the answer not back yet: ours)", holder(W))
W.execute('fire("UI_ERROR_MESSAGE", 3, ERR_INV_FULL); advance(0.5)')
d = idoc(W)
check(holder(W) == 'npc' and d.get('loot') is not None and len(d['loot']['items']) == 2 and (d.get('lootPass') or {}).get('pop') == 2,
      "[de5] 'Inventory is full.' after the run: the pop-up WITH the loot in it (Make Space's way), once", (holder(W), d.get('lootPass')))
W.execute('FULL = false; LAG = 0; LootFrame.CloseButton:Click(); advance(2)')
check(holder(W) == 'bags' and ctl(W).get('mode') == 'bulk', "[de5] the pop-up closed: the grid back", (holder(W), ctl(W)))

# 4) the room left with our loot open: Interact's watchdog hands it to the pop-up (never dimmed with nobody showing it)
W.execute('advance(5); DECAST(); LOOTOPEN(); advance(0.3)')
check(holder(W) == 'bags' and idoc(W).get('loot') is None, "(our loot again, kept)", holder(W))
W.execute('WowCompanion._bagsTouch(30); advance(1.5)')
d = idoc(W)
check(d.get('loot') is not None and W.eval('__IN.N.lootPassOwn') is None,
      "the room left by touch: the watchdog put the loot window in the pop-up", (d.get('loot') is not None, holder(W)))
W.execute('LOOTCLOSE(); advance(1)')
# bags-de5: an ORDINARY loot (a mob, a chest: not our disenchant) still shows its window ONCE, with its items, and no empty one after
W.execute('advance(5)')
n0 = len(docs(W, 0, 'interact'))
W.execute('LAG = 0.3; LOOTOPEN(); advance(0.5)')
d = idoc(W)
check(d.get('loot') is not None and len(d['loot']['items']) == 2, "[de5] an ordinary loot: the loot window, its two items", d.get('loot'))
W.execute('LootSlot(1); advance(0.15); LootSlot(2); advance(2)')
seq = [None if x.get('loot') is None else len(x['loot']['items']) for x in docs(W, 0, 'interact')[n0:]]
opens = sum(1 for k in range(len(seq)) if seq[k] is not None and (k == 0 or seq[k - 1] is None))
check(opens == 1 and seq[-1] is None and W.eval('LootFrame._shown') is False,
      "[de5] ... it opened once and closed with LOOT_CLOSED (no window in the documents after it)", seq)
W.execute('LAG = 0')
check(clean(W) == {}, "no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))


# 5) bags-de6 (fix/de-stuck; the user, 2026-12-08, on test 1611: "my disenchant button is suddenlyn not working most of the time, take a
# look"; their pick: "Casts, then stuck"): N DISENCHANTS IN A ROW UNDER LAG. The player presses A for the next disenchant as soon as the
# grid's loot window has gone (its last slot taken, the game's LOOT_CLOSED still a server answer away). Test 1611 sent that press to
# "Loot All" on a window with nothing left: nothing taken, no disenchant, nothing said - every quick next disenchant was lost. Now each
# such press is its disenchant (made when the window closes), exactly one per press; loot stays apart (A on loot takes it, no cast).
def a_press(L):
    L.eval('hwPad')('PAD1', True); L.execute('advance(0.1)'); L.eval('hwPad')('PAD1', False)


def run_chain(lag, auto, n=5):
    L = world()
    L.execute('LAG = %s' % lag)
    out = {'casts': [], 'lw0': False, 'pop': False, 'lost': None, 'lit': True, 'took_cast': False, 'why': None}
    n0 = len(docs(L, 0, 'interact'))
    for k in range(n):
        u0 = L.eval('USES')
        a_press(L)
        t = 0.0
        while L.eval('USES') == u0 and t < 3.0:
            L.execute('advance(0.05)'); t += 0.05
        out['casts'].append(L.eval('USES') - u0)
        if L.eval('USES') == u0:
            out['lost'] = (k, ctl(L).get('note'))
            break
        if k == 1:
            wb = bulk(L)
            out['why'] = dict(wb['why']) if wb is not None and wb['why'] is not None else None
        L.execute('advance(1.4); DECAST()')
        if auto:
            L.execute('NEWLOOT(); LootFrame:Show(); LootFrame.isOpen = true; fire("LOOT_OPENED", true); advance(0.02); '
                      'for i = 1, #LOOTS do LootSlot(i) end')
        else:
            L.execute('LOOTOPEN(); advance(0.5)')
            u1 = L.eval('USES')
            a_press(L)                                  # Loot All (the grid's A on our loot): the loot, no disenchant
            L.execute('advance(0.05)')
            if L.eval('USES') != u1:
                out['took_cast'] = True
        t = 0.0
        while t < 5.0:                                  # until the grid's loot window has gone from the screen
            b = bulk(L)
            lw = b['lw'] if b is not None else None
            if lw is not None and len(lw['items']) == 0:
                out['lw0'] = True
            if lw is None:
                break
            L.execute('advance(0.05)'); t += 0.05
        b = bulk(L)
        if L.eval('WowCompanion._de.lootOpen') and b is not None and b['loot']:
            out['lit'] = False                          # no window drawn, the button still grey
        if holder(L) != 'bags':
            out['pop'] = True
    out['inter'] = [d for d in docs(L, 0, 'interact')[n0:] if d.get('loot') is not None]
    out['clean'] = clean(L)
    return out


for lag in (0, 0.3, 0.8):
    for auto in (False, True):
        how = "%s, lag %s s" % ("auto loot" if auto else "the grid's Loot All", lag)
        r = run_chain(lag, auto)
        check(r['lost'] is None and r['casts'] == [1] * 5,
              "[de6] (%s) five disenchants in a row, each A pressed as the grid's loot window goes: each its ONE disenchant" % how,
              (r['lost'], r['casts']))
        check(not r['took_cast'], "[de6] (%s) A on our loot takes it and casts nothing (loot apart from Disenchant)" % how)
        check(r['lit'], "[de6] (%s) no loot window on the screen = the Disenchant button lit (not greyed with nothing shown)" % how)
        check(not r['lw0'] and not r['pop'] and r['inter'] == [],
              "[de6] (%s) still one loot window, never an empty one, never a pop-up" % how, (r['lw0'], r['pop'], len(r['inter'])))
        if lag >= 0.8:
            w = r['why'] or {}
            check(w.get('k') == 'wait-close' and 'lootOpen' in (w.get('f') or '') and 'empty' in (w.get('f') or ''),
                  "[de6] (%s) the press made at the close says why (WCDE): wait-close, by flag names" % how, w)
        check(r['clean'] == {}, "[de6] (%s) no lockdown breach, no spied call, no Lua error" % how, r['clean'])

# LOOT_CLOSED never comes (the game keeps our emptied window open): the press waits LOOT_STUCK_S at most, then it is its disenchant
L = world()
L.execute('LAG = 0.3')
a_press(L); L.execute('advance(1.4); DECAST(); LOOTOPEN(); advance(0.5)')
L.execute('LOOTCLOSE0 = LOOTCLOSE; LOOTCLOSE = function() end')
a_press(L)                                              # Loot All: the slots clear, the window never closes
L.execute('advance(1.0)')
u0 = L.eval('USES')
b = bulk(L)
check(L.eval('WowCompanion._de.lootOpen') is True and b['lw'] is None and not b['loot'],
      "[de6] (no LOOT_CLOSED) the emptied window: none drawn, the button lit", (b['lw'], b['loot']))
a_press(L)
L.execute('advance(0.5)')
check(L.eval('USES') == u0, "[de6] (no LOOT_CLOSED) the press waits for the close first", L.eval('USES') - u0)
L.execute('advance(2.0)')
check(L.eval('USES') == u0 + 1 and holder(L) == 'bags',
      "[de6] (no LOOT_CLOSED) LOOT_STUCK_S after it emptied: the press's ONE disenchant, the grid holding", (L.eval('USES') - u0, holder(L)))
L.execute('advance(3)')
check(L.eval('USES') == u0 + 1, "[de6] (no LOOT_CLOSED) and nothing more", L.eval('USES') - u0)
L.execute('LOOTCLOSE = LOOTCLOSE0; LOOTCLOSE(); advance(1)')

# the take's "still open?" check is ITS window's: a quick next disenchant's loot (open, not yet taken) is never handed to the pop-up
L.execute('advance(5); LAG = 0.3; DECAST(); LOOTOPEN(); advance(0.3)')
a_press(L)                                              # Loot All at P: its check at P + 0.3 + LOOT_STUCK_S
L.execute('advance(0.8); DECAST(); LOOTOPEN()')         # the next disenchant's loot, open before that check
L.execute('advance(2.0)')
d = idoc(L)
check(holder(L) == 'bags' and d.get('loot') is None and len((bulk(L) or {})['lw']['items']) == 2,
      "[de6] the earlier take's check leaves the next window alone (ours, in the grid, not the pop-up)", (holder(L), d.get('lootPass')))
a_press(L); L.execute('advance(2)')
check(holder(L) == 'bags' and not L.eval('WowCompanion._de.lootOpen'), "[de6] ... and its own Loot All takes it", holder(L))
check(clean(L) == {}, "[de6] no lockdown breach, no spied call, no handle / snippet / Lua error", clean(L))

print('passes %d, failed: %d' % (passes, fails))
sys.exit(1 if fails else 0)

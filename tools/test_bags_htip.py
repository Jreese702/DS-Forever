"""bags-htip1 (Home's Bags widget; the user's pick 2026-12-08: "Yes, full tooltip" - Y shows the full game tooltip for any item, any
time, through the same item-tooltip path the Bags room uses). Loads the REAL WowCompanion/Bags.lua in Lua 5.1 with the stand-in game of
tools/test_bags_onerow.py (bags, a cursor, timers) and Interact's tooltip reader stood in, and checks Home's on-demand ask:
  - the ask = bmvq 27, bmvq 14, then the slot's tap (its bag named on bagsort + the shared bmv row): the bags doc's htip carries
    { bag, slot, id, tip } with the Bags room's own read (WC.tipOf with nw = true: the lines and the stat changes), and a bags doc is sent;
  - that slot tap is taken: no pick-up (no game call), no drag reply, no cursor move, no capture taken; the ask is used ONCE (the next
    slot tap is an ordinary one); a STALE ask (older than 2 s) or a nameless slot tap after it names nothing;
  - a tooltip still loading is sent marked loading and read again 0.5 s later (then sent complete); an empty slot = none;
  - the slot's item changed: its new item's tooltip, never the old one; HT.TTL (120 s) after the ask, no htip;
  - in a fight as out of one (read-only); bmvq 27 then a bag id still opens / closes that bag in the room;
  - no trace: no SetBinding / SaveBindings / macro / CVar / open-close / popup call.
Run: python -B tools/test_bags_htip.py
"""
import os
import sys
from lupa import lua51

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADD = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons')
BAGS = open(os.path.join(ADD, 'WowCompanion', 'Bags.lua'), encoding='utf-8').read()
passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


L = lua51.LuaRuntime(unpack_returned_tuples=True)
L.execute(r'''
local stub
stub = setmetatable({}, { __index = function() return stub end, __call = function() return stub end })
setmetatable(_G, { __index = function(_, k) return stub end })
NOW = 100
function GetTime() return NOW end
TIMERS = {}
C_Timer = { NewTicker = function() return stub end, NewTimer = function() return stub end,
            After = function(s, fn) TIMERS[#TIMERS + 1] = { at = NOW + s, fn = fn } end }
function run(dt)
    local upto = NOW + (dt or 0)
    for _ = 1, 10000 do
        local bi, best = nil, nil
        for i, t in ipairs(TIMERS) do if t.at <= upto and (not best or t.at < best.at) then bi, best = i, t end end
        if not bi then break end
        table.remove(TIMERS, bi)
        if best.at > NOW then NOW = best.at end
        pcall(best.fn)
    end
    NOW = upto
end
HANDLERS = {}
function CreateFrame(kind, name)
    local fr = setmetatable({ attrs = {}, name = name, ev = {} }, { __index = function() return stub end })
    function fr:SetScript(k, fn) if k == "OnEvent" then HANDLERS[#HANDLERS + 1] = { fr = fr, fn = fn } end end
    function fr:RegisterEvent(e) self.ev[e] = true; return true end
    function fr:SetAttribute(k, v) self.attrs[k] = v end
    function fr:GetName() return self.name end
    return fr
end
function fire(ev, ...) for _, h in ipairs(HANDLERS) do if h.fr.ev[ev] then pcall(h.fn, h.fr, ev, ...) end end end
EMITS, SENT = {}, {}
local function enc(v)
    if type(v) ~= "table" then return tostring(v) end
    local keys = {}
    for k in pairs(v) do keys[#keys + 1] = tostring(k) end
    table.sort(keys)
    local parts = {}
    for _, k in ipairs(keys) do local x = v[k]; if x == nil then x = v[tonumber(k)] end; parts[#parts + 1] = k .. "=" .. enc(x) end
    return "{" .. table.concat(parts, ",") .. "}"
end
-- the pad: plain ops by name, and the namespaces' slotFor / retain as TapPad has them
OPS = {}
PAD = { ns = {} }
OPTS = {}
function PAD.op(name, ns, fn, opts) OPS[name] = fn; OPTS[name] = opts or false end
function PAD.secureRow() return 1 end
function PAD.describe() return { rows = {} } end
function PAD.onLayout() end
function PAD.slotFor(ns, key)
    if key == nil then return nil end
    local t = PAD.ns[ns]
    if not t then t = { byKey = {}, byCol = {} }; PAD.ns[ns] = t end
    if t.byKey[key] then return t.byKey[key] end
    for col = 0, 39 do if t.byCol[col] == nil then t.byKey[key] = col; t.byCol[col] = key; return col end end
end
function PAD.retain(ns, present)
    local t = PAD.ns[ns]; if not t then return end
    for key, col in pairs(t.byKey) do if not present[key] then t.byKey[key] = nil; t.byCol[col] = nil end end
end
WowCompanion = {
    S = function(fn) local ok, v = pcall(fn); if ok then return v end end,
    SN = function(fn) local ok, v = pcall(fn); if ok and type(v) == "number" then return v end end,
    CALL = function(fn) return pcall(fn) end,
    emit = function(t) EMITS[#EMITS + 1] = t end,
    send = function(s) SENT[#SENT + 1] = s end, encode = enc, push = function() end, isPlain = function() return true end,
    pad = PAD, VERSION = "test",
}
COMBAT = false
function InCombatLockdown() return COMBAT end
function UnitAffectingCombat() return COMBAT end
function UnitName() return "Shamy" end
function GetRealmName() return "Forever" end
TRACE = {}
for _, n in ipairs({ "SetBinding", "SaveBindings", "DeleteMacro", "CreateMacro", "EditMacro", "SetCVar", "ShowUIPanel", "HideUIPanel",
                     "ToggleCharacter", "CloseAllBags", "OpenAllBags", "ToggleBackpack", "StaticPopup_Show", "StaticPopup_Hide" }) do
    _G[n] = function() TRACE[#TRACE + 1] = n end
end
function GetNumMacros() return 0, 0 end
function SetOverrideBindingClick() end
function SetOverrideBinding() end
function GetBindingAction() return "" end
-- the game's bit library (the stand-in _G would answer a table for it, so every family would "fit")
bit = { band = function(a, b)
    local r, p = 0, 1
    while a > 0 and b > 0 do
        local x, y = a % 2, b % 2
        if x == 1 and y == 1 then r = r + p end
        a, b, p = (a - x) / 2, (b - y) / 2, p * 2
    end
    return r
end }
-- THE GAME: bags (0 backpack, 1 a quiver = family 1, 2 a plain bag), worn gear, ONE cursor
NSLOTS = { [0] = 4, [1] = 2, [2] = 2 }
FAM = { [0] = 0, [1] = 1, [2] = 0 }
BAG = { [0] = { [1] = 117, [2] = 118 }, [1] = {}, [2] = {} }
WORN = { [1] = 801, [5] = 900, [16] = 901, [17] = 902, [18] = 903 }
ST = { cursor = nil, block = nil }
CALLS = { pickInv = 0, equip = 0 }
-- ST.block: "pick": the game blocks PickupInventoryItem; "put": it blocks the put-down; in a fight only
local function blocked(what)
    if COMBAT and ST.block and ST.block.what == what then fire("ADDON_ACTION_BLOCKED", "WowCompanion", ST.block.fn); return true end
end
function PickupInventoryItem(slot)
    CALLS.pickInv = CALLS.pickInv + 1
    if blocked("pick") then return end
    if ST.cursor then return end
    if WORN[slot] then ST.cursor = { inv = slot, id = WORN[slot] } end
end
function EquipCursorItem(slot) CALLS.equip = CALLS.equip + 1; if ST.cursor then WORN[slot] = ST.cursor.id; if ST.cursor.bag then BAG[ST.cursor.bag][ST.cursor.slot] = nil end; ST.cursor = nil end end
function CursorHasItem() return ST.cursor ~= nil end
function ClearCursor() ST.cursor = nil end
function DeleteCursorItem() ST.cursor = nil end
C_Container = {
    GetContainerItemID = function(b, s) return BAG[b] and BAG[b][s] end,
    GetContainerNumSlots = function(b) return NSLOTS[b] or 0 end,
    GetContainerNumFreeSlots = function(b)
        local n = 0; for s = 1, NSLOTS[b] or 0 do if not BAG[b][s] then n = n + 1 end end; return n, FAM[b] or 0 end,
    GetContainerItemInfo = function(b, s) local id = BAG[b] and BAG[b][s]; if id then return { itemID = id, iconFileID = 1, quality = 1, stackCount = 1 } end end,
    GetContainerItemLink = function(b, s) local id = BAG[b] and BAG[b][s]; if id then return "|Hitem:" .. id .. "|h" end end,
    PickupContainerItem = function(b, s)
        if blocked("put") then return end
        if ST.cursor then
            if BAG[b][s] then return end                -- a swap is not needed here
            BAG[b][s] = ST.cursor.id
            if ST.cursor.inv then WORN[ST.cursor.inv] = nil end
            if ST.cursor.bag then BAG[ST.cursor.bag][ST.cursor.slot] = nil end
            ST.cursor = nil
        elseif BAG[b][s] then ST.cursor = { bag = b, slot = s, id = BAG[b][s] } end
    end,
}
C_Item = { GetItemNameByID = function(id) return "Item " .. id end, GetItemInfoInstant = function(id) return id, "Armor", "Mail", "", 1, 4, 0 end,
           GetItemFamily = function() return 0 end, GetItemSpell = function() return nil end, RequestLoadItemDataByID = function() end }
function GetInventoryItemID(unit, slot) return WORN[slot] end
function GetInventoryItemLink(unit, slot) if WORN[slot] then return "|Hitem:" .. WORN[slot] .. "|h" end end
C_EquipmentSet = { GetEquipmentSetIDs = function() return { 7 } end,
                   GetEquipmentSetInfo = function(id) return "Tank", 1, id, false, 1, 1, 0, 0 end }
for _, n in ipairs({ "MerchantFrame", "GossipFrame", "QuestFrame", "BankFrame", "MailFrame", "TradeFrame", "AuctionHouseFrame",
                     "GuildBankFrame", "ClassTrainerFrame", "CharacterFrame" }) do _G[n] = { IsShown = function() return false end } end
-- interact's capture: Character holds it by touch; pass is recorded
REFUSED, PASSES, SPEC = 0, {}, nil
TAKES = 0
RETRIEVING_ITEM_INFO = "Retrieving item information"
TIPREADS, TIPMODE, NWNO = {}, {}, 0
WowCompanion.tipOf = function(key, opt)
    TIPREADS[key] = (TIPREADS[key] or 0) + 1
    if not (type(opt) == "table" and opt.nw == true) then NWNO = NWNO + 1 end
    local m = TIPMODE[key]
    if m == "loading" then return { key = key, lines = { { t = RETRIEVING_ITEM_INFO, c = "ff2020" } } } end
    return { key = key, lines = { { t = "Full " .. key, c = "ffffff" }, { t = "Use: does a thing", c = "00ff00" } },
             cmp = { { lines = { { t = "+3 Stamina", c = "00ff00" } } } } }
end
function reads(key) return TIPREADS[key] or 0 end
WowCompanion.capture = { version = 11, take = function(id, spec) TAKES = TAKES + 1; if id == "character" then SPEC = spec end; return true end,
    pass = function(id, keys) PASSES[#PASSES + 1] = #keys; return true end, release = function() return true end,
    state = function() return { holder = "character" } end, refused = function() REFUSED = REFUSED + 1; return true end }
-- helpers
function lastMove() for i = #EMITS, 1, -1 do local e = EMITS[i]; if e.bagsMove then return e.bagsMove end end end
function movesSince(n) local out = {}; for i = n + 1, #EMITS do if EMITS[i].bagsMove then out[#out + 1] = EMITS[i].bagsMove end end; return out end
function nEmits() return #EMITS end
function bmvq(col) OPS.bmvq(nil, col) end
-- bags-onerow1: a bag slot's drag tap = the bag's name on bagsort (10 + bag), then the shared row bmv
function bmvAt(bag, col) OPS.bagsort(nil, 10 + bag); OPS.bmv(nil, col) end
SORTS = 0
C_Container.SortBags = function() SORTS = SORTS + 1 end
PICKS = 0
do local real = C_Container.PickupContainerItem; C_Container.PickupContainerItem = function(b, s) PICKS = PICKS + 1; return real(b, s) end end
function name(bag) OPS.bagsort(nil, 10 + bag) end
function slotTap(col) OPS.bmv(nil, col) end
function at(bag, slot) name(bag); slotTap(slot - 1) end
''')
load = L.eval('function(src, name, addon) local f, e = loadstring(src, "@" .. name); if not f then error(e) end; return f(addon) end')
ok_load = True
try:
    load(BAGS, 'Bags.lua', 'WowCompanion')
except Exception as e:  # noqa: BLE001
    ok_load = False; print(e)
check(ok_load, "Bags.lua loads (stand-in game) with no error")
L.execute('WowCompanionDB = {}; fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD"); run(6)')
L.execute('WowCompanion.bagsMoveRows({ { bag = 0 }, { bag = 1 }, { bag = 2 } })')
L.execute("""
function htip() local ok, b = pcall(WowCompanion.collectBags); return ok and b and b.htip or nil end
function ask(bag, slot) bmvq(27); bmvq(14); at(bag, slot) end
function sentHtips(n) local out = {}; for i = n + 1, #EMITS do local e = EMITS[i]
    if e.type == "full" and e.bags and e.bags.htip then out[#out + 1] = e.bags.htip end end; return out end
""")


def h():
    return L.eval('htip()')


# 1. nothing asked: no htip
check(h() is None, "nothing asked: the bags doc has no htip")

# 2. the ask
L.execute('E0, P0, T0, M0 = nEmits(), PICKS, TAKES, #movesSince(0)')
L.execute('ask(0, 1)')
t = h()
check(t is not None and t.bag == 0 and t.slot == 1 and t.id == 117, "the ask: htip names bag 0 slot 1, item 117", t and (t.bag, t.slot, t.id))
check(t is not None and t.tip is not None and t.tip.lines[1].t == 'Full bag 0 1 117' and t.tip.lines[2].t == 'Use: does a thing',
      "htip.tip = the game's full tooltip lines (WC.tipOf's)", t and t.tip)
check(t is not None and t.tip.cmp is not None and t.tip.cmp[1].lines[1].t == '+3 Stamina', "with the stat changes (cmp), as the Bags room's")
check(L.eval('NWNO') == 0, "read as the Bags room reads it: nw = true (no worn tooltips)")
check(L.eval('PICKS - P0') == 0 and L.eval('ST.cursor == nil'), "the slot tap is taken: nothing picked up")
check(L.eval('#movesSince(0) - M0') == 0, "no drag reply for it")
check(L.eval('TAKES - T0') == 0, "no capture taken (a finger's ask, nothing held)")
L.execute('run(0)')
s = L.eval('sentHtips(E0)')
check(s is not None and len(s) >= 1 and s[len(s)].slot == 1, "a bags doc carrying it is sent", s and len(s))
r0 = L.eval('reads("bag 0 1 117")')
L.execute('htip(); htip()')
check(L.eval('reads("bag 0 1 117")') == r0, "read once: the next collects serve the kept read", L.eval('reads("bag 0 1 117")'))

# 3. used once: the next slot tap is an ordinary one (a pick)
L.execute('M0 = #movesSince(0); at(0, 2)')
check(L.eval('lastMove().picked ~= nil and #movesSince(0) - M0 == 1'), "the ask is used once: the next slot tap is the ordinary one (a drag's pick)")
L.execute('WowCompanion._bagsVoidPick(); NOW = NOW + 20')
check(h().slot == 1, "the ordinary tap left Home's htip where it was")

# 4. a stale ask names nothing
L.execute('M0 = #movesSince(0); bmvq(27); bmvq(14); NOW = NOW + 3; at(0, 2)')
check(h().slot == 1 and L.eval('lastMove().picked ~= nil and #movesSince(0) - M0 == 1'), "a stale ask (3 s) names nothing: the tap is the ordinary one")
L.execute('WowCompanion._bagsVoidPick(); NOW = NOW + 20')

# 5. a nameless slot tap after the ask voids it
L.execute('bmvq(27); bmvq(14); slotTap(1)')
check(L.eval('lastMove().why') == 'nobag', "a nameless slot tap after the ask is refused (nobag)")
L.execute('M0 = #movesSince(0); at(0, 2)')
check(h().slot == 1 and L.eval('lastMove().picked ~= nil and #movesSince(0) - M0 == 1'), "and it voided the ask: the next named tap is the ordinary one")
L.execute('WowCompanion._bagsVoidPick(); NOW = NOW + 20')

# 6. a tooltip still loading: sent marked loading, read again, then sent complete
L.execute('TIPMODE["bag 0 2 118"] = "loading"; E0 = nEmits(); ask(0, 2); run(0)')
t = h()
check(t.slot == 2 and t.tip is not None and t.tip.loading == True, "still loading: sent marked loading", t and t.tip)
L.execute('TIPMODE["bag 0 2 118"] = nil; run(0.6)')
s = L.eval('sentHtips(E0)')
last = s[len(s)] if s else None
check(last is not None and last.slot == 2 and last.tip.loading is None and last.tip.lines[1].t == 'Full bag 0 2 118',
      "read again 0.5 s later and sent complete", last and last.tip)

# 7. an empty slot
L.execute('ask(2, 1)')
t = h()
check(t.bag == 2 and t.slot == 1 and t.none == True and t.tip is None, "an empty slot: none", t)

# 8. the slot's item changed since the ask: the new item's tooltip
L.execute('NOW = NOW + 20; ask(0, 1); BAG[0][1] = 119')
t = h()
check(t.id == 119 and t.tip.lines[1].t == 'Full bag 0 1 119', "the slot's item changed: the new item's tooltip, never the old", t and t.id)

# 9. in a fight
L.execute('COMBAT = true; NOW = NOW + 20; P0 = PICKS; ask(0, 2)')
t = h()
check(t.slot == 2 and t.tip.lines[1].t == 'Full bag 0 2 118' and L.eval('PICKS - P0') == 0, "in a fight too (read-only)", t and t.slot)
L.execute('COMBAT = false')

# 10. the TTL
L.execute('NOW = NOW + 121')
check(h() is None, "120 s after the ask: no htip")

# 11. the shut prefix's other columns are untouched: 27 then a bag id still names that bag
L.execute('NOW = NOW + 5; bmvq(27)')
check(L.eval('WowCompanion._bagsShutTap(1)') == True, "bmvq 27 then a bag id is still the room's open / close")
L.execute('NOW = NOW + 5; bmvq(27); bmvq(14)')
check(h() is None, "27 then 14 alone sends no tooltip (it waits for its slot tap)")

# 12. no trace
check(L.eval('#TRACE') == 0, "no trace: no binding / macro / CVar / Blizzard open-close / popup call", L.eval('table.concat(TRACE, ",")'))

print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

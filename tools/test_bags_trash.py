"""bags-trash1 (the user, 2026-12-07: "I want to remove the sort button in the bags room in favor of a trash can that enters a destroy mode
or lets me drag garbage up to it."): the Bags room's trash can. Loads the real WowCompanion/Bags.lua in Lua 5.1 with stand-in game functions
(the harness of test_bags_actions.py) and drives the room's controller and its touch cells to check:
  - the strip keeps Clean Up (A = the game's sort, as before) with the trash can just right of it (bags-trash2); the D-pad reaches it;
    A on it = destroy mode (ctl.trash), the cursor back down on the grid; nothing sorted;
  - bags-trash2: Y in the mode = the Suggested list (gold row on the cursor's item); A = that item's confirm; Yes / No back into the
    mode; B = out of the list into the mode; refused in a fight; nothing suggested = no list, "dpick-none";
  - in the mode: A on an item = that item's confirm at once (no list); No (B) = back to the grid, the mode kept; Yes = exactly one item
    deleted (one press each); X does nothing; A on an empty slot = "empty"; in a fight = refused; B = out of the mode, still in the room;
  - touch: bmvq 27 + column 11 toggles the mode; 36 + the item's cell + 27 + column 12 (an item dragged onto the can) = that item's
    confirm; a lost cursor move = cursor-miss (nothing to confirm); the mode is dropped when the room is left;
  - a quest item's row carries qs (WC.questsForItem) and the doc carries plv / qtr for the colours;
  - no trace: no StaticPopup, SetBinding, SaveBindings, macro or CVar call.
Run: python -B tools/test_bags_trash.py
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
        best.fn()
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
local function enc(v)
    local t = type(v)
    if t == "table" then
        local keys = {}
        for k in pairs(v) do keys[#keys + 1] = tostring(k) end
        table.sort(keys)
        local parts = {}
        for _, k in ipairs(keys) do local x = v[k]; if x == nil then x = v[tonumber(k)] end; parts[#parts + 1] = k .. "=" .. enc(x) end
        return "{" .. table.concat(parts, ",") .. "}"
    end
    return tostring(v)
end
EMITS = {}
WowCompanion = {
    S = function(fn) local ok, v = pcall(fn); if ok then return v end end,
    SN = function(fn) local ok, v = pcall(fn); if ok and type(v) == "number" then return v end end,
    CALL = function(fn) return pcall(fn) end,
    emit = function(t) EMITS[#EMITS + 1] = t end,
    send = function() end, encode = enc, push = function() end, isPlain = function() return true end,
    pad = { secureRow = function() return 1 end, op = function() end, describe = function() return nil end },
    bagsPadRows = function() end, bagsMoveRows = function() end,
}
COMBAT = false
function InCombatLockdown() return COMBAT end
function UnitName() return "Shamy" end
function GetRealmName() return "Forever" end
TRACE = {}
for _, n in ipairs({ "SetBinding", "SaveBindings", "DeleteMacro", "CreateMacro", "EditMacro", "SetCVar", "ShowUIPanel", "HideUIPanel",
                     "CloseAllBags", "OpenAllBags", "ToggleBackpack", "StaticPopup_Show", "StaticPopup_Hide", "StaticPopup_OnClick" }) do
    _G[n] = function() TRACE[#TRACE + 1] = n end
end
function GetNumMacros() return 0, 0 end
function SetOverrideBindingClick() end
function SetOverrideBinding() end
function GetBindingAction() return "" end
-- ITEMS: id -> { q quality, v sell price each, loc, cls, sub, ilvl, n stack }
ITEMS = {
    [601] = { q = 0, v = 5 },                                   -- grey, 5 c
    [602] = { q = 0, v = 1, n = 1 },                            -- grey, 1 c
    [603] = { q = 1, v = 40, loc = "INVTYPE_CHEST", cls = 4, sub = 1, ilvl = 5 },   -- worse chest (worn ilvl 10)
    [604] = { q = 2, v = 90, loc = "INVTYPE_HEAD", cls = 4, sub = 4, ilvl = 20 },   -- a helm the player cannot wear (red line)
    [605] = { q = 2, v = 70, loc = "INVTYPE_FEET", cls = 4, sub = 1, ilvl = 30 },   -- boots for an EMPTY feet slot: kept
    [606] = { q = 1, v = 10, n = 2 },                           -- white stack, 20 c
    [607] = { q = 1, v = 3 },                                   -- white, 3 c
    [608] = { q = 1, v = 1 },                                   -- a quest item (the game's quest info)
    [609] = { q = 1, v = 1 },                                   -- an item a quest in the log needs
    [6948] = { q = 1, v = 0 },                                  -- the hearthstone
    [611] = { q = 1, v = 0, cls = 13 },                         -- a key
    [612] = { q = 3, v = 1 },                                   -- rare
    [613] = { q = 1, v = 2, cls = 2, sub = 20, loc = "INVTYPE_2HWEAPON" },          -- a fishing pole
    [614] = { q = 2, v = 50 },                                  -- a green trade good: never suggested
}
BAG = { [0] = { 601, 602, 603, 604, 605, 606, 607, 608, 609, 6948, 611, 612, 613, 614 } }
STACK = { [606] = 2 }
function itemAt(b, s) return BAG[b] and BAG[b][s] end
HAND = {}               -- what is on the cursor (HAND.c: a nil global would read as the stand-in table)
PICKS, DELETES = {}, {}
function GetCursorInfo() if HAND.c then return HAND.c.kind or "item" end end
function CursorHasItem() return HAND.c ~= nil and (HAND.c.kind == nil or HAND.c.kind == "item") end
function ClearCursor() if HAND.c and HAND.c.from then BAG[HAND.c.from[1]][HAND.c.from[2]] = HAND.c.id end; HAND.c = nil end
function DeleteCursorItem() if HAND.c and HAND.c.id then DELETES[#DELETES + 1] = HAND.c.id; HAND.c = nil end end
C_Container = {
    GetContainerItemID = function(b, s) return itemAt(b, s) end,
    GetContainerNumSlots = function(b) return b == 0 and 16 or 0 end,
    GetContainerNumFreeSlots = function(b) return 2, 0 end,
    GetContainerItemInfo = function(b, s) local id = itemAt(b, s); if id then local it = ITEMS[id] or {}
        return { itemID = id, iconFileID = 1, quality = it.q or 1, stackCount = STACK[id] or 1, hyperlink = "|Hitem:" .. id .. "|h",
                 hasNoValue = (it.v == 0) or nil } end end,
    GetContainerItemLink = function(b, s) local id = itemAt(b, s); if id then return "|Hitem:" .. id .. "|h" end end,
    GetContainerItemQuestInfo = function(b, s) if itemAt(b, s) == 608 then return { isQuestItem = true } end; return {} end,
    PickupContainerItem = function(b, s)
        PICKS[#PICKS + 1] = b .. ":" .. s
        if HAND.c then BAG[b][s], HAND.c = HAND.c.id, nil; return end
        local id = itemAt(b, s); if not id then return end
        HAND.c = { id = id, from = { b, s } }; BAG[b][s] = nil
    end,
}
LOADING = {}
local function idOf(x) if type(x) == "number" then return x end; return tonumber(tostring(x):match("item:(%d+)")) end
C_Item = {
    GetItemNameByID = function(id) return "Item " .. id end,
    GetItemInfoInstant = function(x) local id = idOf(x); local it = ITEMS[id] or {}
        return id, "Misc", "Junk", it.loc or "INVTYPE_NON_EQUIP_IGNORE", 1, it.cls or 15, it.sub or 0 end,
    GetItemInfo = function(x) local id = idOf(x); local it = ITEMS[id] or {}
        if LOADING[id] then return nil end
        return "Item " .. id, "|Hitem:" .. id .. "|h", it.q or 1, it.ilvl or 1, 1, "Misc", "Junk", 20, it.loc or "", 1, it.v or 0 end,
    GetDetailedItemLevelInfo = function(x) local id = idOf(x); if ITEMS[id] then return ITEMS[id].ilvl end; return WORNILVL[id] end,
    GetItemSpell = function() return nil end, RequestLoadItemDataByID = function() end, GetItemStats = function() return {} end,
}
-- worn: a chest of item level 10 and a helm of 40; the feet slot empty
WORN = { [5] = 900, [1] = 901 }
WORNILVL = { [900] = 10, [901] = 40 }
function GetInventoryItemID(unit, slot) return WORN[slot] end
function GetInventoryItemLink(unit, slot) if WORN[slot] then return "|Hitem:" .. WORN[slot] .. "|h" end end
function GetWeaponEnchantInfo() return false end
function CanDualWield() return false end
RETRIEVING_ITEM_INFO = "Retrieving item information"
WowCompanion.tipOf = function(key)
    local id = tonumber(key:match("(%d+)$"))
    local lines = { { t = "Item " .. id, c = "ffffff" } }
    if id == 604 then lines[#lines + 1] = { t = "Plate", c = "ff2020" } end
    return { key = key, lines = lines }
end
-- the quests in the log need item 609 (Quests.lua's WC.questNeedItems)
WowCompanion.questNeedItems = function() return { ids = { [609] = true }, words = {} } end
for _, n in ipairs({ "MerchantFrame", "GossipFrame", "QuestFrame", "BankFrame", "MailFrame", "TradeFrame", "AuctionHouseFrame",
                     "GuildBankFrame", "ClassTrainerFrame", "CharacterFrame" }) do _G[n] = { IsShown = function() return false end } end
SPEC = nil
WowCompanion.capture = { version = 11, take = function(_, spec) SPEC = spec; return true end, pass = function() return true end,
                         release = function() return true end, state = function() return { holder = "bags" } end,
                         chord = function() return true end, refused = function() return false end }
function press(k) SPEC.press(k); run(0) end
function doc() return WowCompanion._bagsCtlDoc() end
function to(slot) local d = doc(); while d.cur.slot ~= slot do press(d.cur.slot < slot and "PADDRIGHT" or "PADDLEFT"); d = doc() end end
function menuTo(name) for _ = 1, 8 do if doc().menu == name then return true end; press("PADDDOWN") end; return doc().menu == name end
function listIds() local d = doc(); local out = {}; if d.dpick then for i, e in ipairs(d.dpick.list) do out[i] = e.id end end; return out end
function listSec() local d = doc(); local out = {}; if d.dpick then for i, e in ipairs(d.dpick.list) do out[i] = e.sec end end; return out end
function deletes() return #DELETES end
function lastDelete() return DELETES[#DELETES] end
''')
load = L.eval('function(src) local f, e = loadstring(src, "@Bags.lua"); if not f then error(e) end; return f end')
ok_load = True
try:
    load(SRC)()
except Exception as e:  # noqa: BLE001
    ok_load = False; print(e)
check(ok_load, "Bags.lua loads (stand-in game) with no error")
L.execute('WowCompanionDB = {}; fire("PLAYER_LOGIN"); WowCompanion._bagsLayout = WowCompanion.collectBags().bags; WowCompanion._bagsTouch(29); run(0)')
check(L.eval('SPEC') is not None and L.eval('doc().on') is True, "the room took the controller")


def lst(t):
    return [t[i] for i in range(1, len(t) + 1)] if t is not None else None


# 1. the strip: the can where Clean Up was; the D-pad reaches it; A = destroy mode, the cursor back on the grid
L.execute('to(1); press("PADDUP")')
check(L.eval('doc().bar') is not None, "up from the grid's top row: onto the strip", L.eval('doc().bar'))
L.execute('for _ = 1, 12 do if doc().bar and doc().bar.k == "trash" then break end; press("PADDRIGHT") end')
check(L.eval('doc().bar') is not None and L.eval('doc().bar.k') == "trash", "the D-pad reaches the trash can on the strip")
L.execute('press("PADDLEFT")')
check(L.eval('doc().bar.k') == "sort", "bags-trash2: Clean Up kept, just left of the can", L.eval('doc().bar.k'))
L.execute('SORTS = 0; C_Container.SortBags = function() SORTS = SORTS + 1; return true end; press("PAD1")')
check(L.eval('SORTS') == 1 and L.eval('doc().note') == 'sorted' and L.eval('doc().trash') is False,
      "A on Clean Up: the game's sort, as before (no destroy mode)", L.eval('doc().note'))
L.execute('press("PADDRIGHT")')
check(L.eval('doc().trash') is False, "the doc says trash = false before")
L.execute('SORTS0 = #TRACE; press("PAD1")')
check(L.eval('doc().trash') is True and L.eval('doc().note') == 'trash-on', "A on the can: destroy mode on (trash-on)", L.eval('doc().note'))
check(L.eval('doc().bar') is None and L.eval('doc().mode') == 'grid', "the cursor goes back down onto the grid")

# 2. in the mode: A = the confirm at once; No keeps the mode; Yes = one item; X / Y nothing
L.execute('to(2); press("PAD1")')
check(L.eval('doc().mode') == 'destroy' and L.eval('doc().dest.slot') == 2 and L.eval('doc().dpick') is None,
      "A on an item: its confirm at once (no list)", L.eval('doc().mode'))
L.execute('press("PAD2")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True and L.eval('deletes()') == 0,
      "No (B): back to the grid, the mode kept, nothing deleted", (L.eval('doc().mode'), L.eval('doc().trash')))
L.execute('press("PAD1"); press("PAD1")')
check(L.eval('deletes()') == 1 and L.eval('lastDelete()') == 602, "Yes: exactly that item deleted (one press)", L.eval('deletes()'))
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True, "after the delete: still in destroy mode")
L.execute('NOW = NOW + 0.1; fire("BAG_UPDATE_DELAYED"); run(0)')
L.execute('to(3); press("PAD3")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True and L.eval('deletes()') == 1, "X in the mode: nothing",
      L.eval('doc().mode'))

# 2b. bags-trash2 (the user's pick: "Offer it from the trash can"): Y in the mode = the Suggested list; A = that item's confirm, Yes /
# No back into the mode (not the list); B = out of the list into the mode; nothing suggested = no list, "dpick-none"
L.execute('press("PAD4")')
check(L.eval('doc().mode') == 'dpick' and L.eval('doc().trash') is True, "Y in the mode: the Suggested list", L.eval('doc().mode'))
check(L.eval('doc().dpick.list[1].id') == 601, "the list's first suggestion: the cheapest grey", L.eval('doc().dpick.list[1].id'))
check(L.eval('doc().dpick.list[doc().dpick.sel].slot') == 3, "the gold row starts on the cursor's own item (slot 3)")
L.execute('press("PAD1")')
check(L.eval('doc().mode') == 'destroy' and L.eval('doc().dest.slot') == 3 and L.eval('deletes()') == 1,
      "A on its row: that item's confirm, nothing deleted yet", (L.eval('doc().dest.slot'), L.eval('deletes()')))
L.execute('press("PAD2")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True and L.eval('deletes()') == 1,
      "No: back into destroy mode (not the list), nothing deleted", L.eval('doc().mode'))
L.execute('press("PAD4"); press("PADDUP"); press("PADDUP"); press("PAD1"); D1 = deletes(); press("PAD1")')
check(L.eval('deletes()') == L.eval('D1') + 1 and L.eval('lastDelete()') == 601 and L.eval('doc().mode') == 'grid'
      and L.eval('doc().trash') is True, "Yes: exactly that item deleted (one press), back into destroy mode", L.eval('deletes()'))
L.execute('NOW = NOW + 0.1; fire("BAG_UPDATE_DELAYED"); run(0)')
L.execute('press("PAD4"); press("PAD2")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True and L.eval('deletes()') == 2,
      "B in the list: out of it, back into destroy mode", L.eval('doc().mode'))
L.execute('WowCompanion._bagsTouch(32); run(0)')
check(L.eval('doc().mode') == 'dpick', "the touch Y (32, the band's Suggested) in the mode: the list")
L.execute('press("PAD2"); COMBAT = true; press("PAD4")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().note') == 'destroy-combat', "Y in a fight: refused", L.eval('doc().note'))
L.execute('''COMBAT = false; SAVEDT = BAG[0]; BAG[0] = { 611, 612 }; WowCompanion._bagsLayout = WowCompanion.collectBags().bags
to(1); press("PAD4")''')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().note') == 'dpick-none' and L.eval('doc().trash') is True,
      "nothing suggested: no list, the note dpick-none, still in the mode", (L.eval('doc().mode'), L.eval('doc().note')))
L.execute('BAG[0] = SAVEDT; WowCompanion._bagsLayout = WowCompanion.collectBags().bags; D2 = deletes()')
L.execute('to(15); press("PAD1")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().note') == 'empty', "A on an empty slot: empty", L.eval('doc().note'))
L.execute('to(3); COMBAT = true; press("PAD1")')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().note') == 'destroy-combat' and L.eval('deletes()') == L.eval('D2'),
      "in a fight: refused (destroy-combat), no confirm", L.eval('doc().note'))
L.execute('COMBAT = false; press("PAD2")')
check(L.eval('doc().trash') is False and L.eval('doc().on') is True and L.eval('doc().note') == 'trash-off',
      "B in the mode: out of the mode, still in the room", (L.eval('doc().trash'), L.eval('doc().on')))
L.execute('press("PAD1")')
check(L.eval('doc().pick') is not None and L.eval('doc().mode') == 'grid', "the mode off: A picks up again, as before")
L.execute('press("PAD1")')

# 3. touch: 27 + 11 toggles; an item dragged onto the can = 36 + its cell + 27 + 12 = its confirm; a lost cursor = cursor-miss
L.execute('WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(11); run(0)')
check(L.eval('doc().trash') is True, "a finger on the can (27, then 11): destroy mode on")
L.execute('WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(11); run(0)')
check(L.eval('doc().trash') is False, "again: off")
L.execute('NOW = NOW + 1; WowCompanion._bagsTouch(36); WowCompanion._bagsCursorTap(0, 4); WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(12); run(0)')
check(L.eval('doc().mode') == 'destroy' and L.eval('doc().dest.slot') == 4 and L.eval('deletes()') == L.eval('D2'),
      "an item dragged onto the can (36 + its cell, 27 + 12): its confirm, nothing deleted yet", L.eval('doc().mode'))
L.execute('press("PAD2")')
check(L.eval('doc().mode') == 'grid' and L.eval('deletes()') == L.eval('D2'), "No: nothing deleted")
L.execute('NOW = NOW + 1; WowCompanion._bagsTouch(36); WowCompanion._bagsCursorVoid(); WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(12); run(0)')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().note') == 'cursor-miss' and L.eval('deletes()') == L.eval('D2'),
      "a drag whose cursor move was lost: cursor-miss, no confirm", L.eval('doc().note'))
L.execute('WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(11); run(0); to(5); WowCompanion._bagsTouch(31); run(0)')
check(L.eval('doc().mode') == 'destroy' and L.eval('doc().dest.slot') == 5, "in the mode, the touch A (31): the confirm", L.eval('doc().mode'))
L.execute('WowCompanion._bagsTouch(33); run(0)')
check(L.eval('doc().mode') == 'grid' and L.eval('doc().trash') is True and L.eval('deletes()') == L.eval('D2'), "the touch B (33) on the confirm: No")

# 4. leaving the room drops the mode
L.execute('press("PAD2")')
check(L.eval('doc().trash') is False, "B: the mode off first")
L.execute('WowCompanion._bagsTouch(27); WowCompanion._bagsShutTap(11); run(0)')
check(L.eval('doc().trash') is True, "on again")
L.execute('WowCompanion._bagsTouch(30); run(0)')                    # the app's "room left"
L.execute('WowCompanion._bagsTouch(29); run(0)')                    # and taken again
check(L.eval('doc().trash') is False, "the room left and taken again: destroy mode off", L.eval('doc().trash'))

# 5. a quest item's quests ride in its row; the player's level and the trivial range in the doc
L.execute(r'''
QINFO = { [9] = { isQuestItem = true } }
C_Container.GetContainerItemQuestInfo = function(b, s) return QINFO[s] or { isQuestItem = false } end
QFI = {}
WowCompanion.questsForItem = function(id, name, bag, slot, startQ) QFI[#QFI + 1] = id
    if id == 609 then return { { id = 18, t = "Brotherhood of Thieves", lv = 4, tv = true } }, "log" end; return {}, "none" end
function UnitLevel() return 12 end
function UnitQuestTrivialLevelRange() return 5 end
BAGS = WowCompanion.collectBags()
function rowOf(id) for _, r in ipairs(BAGS.items or {}) do if r.id == id then return r end end
    for _, b in ipairs(BAGS.bags or {}) do for _, r in ipairs(b.items or {}) do if r.id == id then return r end end end end
''')
check(L.eval('rowOf(609) ~= nil and rowOf(609).qs ~= nil and rowOf(609).qs[1].t == "Brotherhood of Thieves" and rowOf(609).qs[1].lv == 4'),
      "a quest item's row: qs from WC.questsForItem (title, level)")
check(L.eval('rowOf(609).qst') == "log", "bags-qitem1: the row's qst = Quests' status (log)", L.eval('rowOf(609).qst'))
check(L.eval('rowOf(604) ~= nil and rowOf(604).qs == nil'), "a plain item: no qs")
check(L.eval('rowOf(604).qst') is None, "bags-qitem1: a plain item: no qst (never asked)")
check(L.eval('(function() for _, id in ipairs(QFI) do if id ~= 609 then return false end end; return #QFI > 0 end)()'),
      "WC.questsForItem is asked only for quest items", lst(L.eval('QFI')))
check(L.eval('BAGS.plv') == 12 and L.eval('BAGS.qtr') == 5, "the doc: plv 12, qtr 5", (L.eval('BAGS.plv'), L.eval('BAGS.qtr')))

check(int(L.eval('#TRACE')) == 0, "no trace: no StaticPopup / SetBinding / SaveBindings / macro / CVar / window call",
      list(L.eval('TRACE').values()))
check(L.eval('SORTS') == 1, "nothing but Clean Up's own A sorted (the can, the mode and the list never do)", L.eval('SORTS'))
print('ALL PASS (%d checks)' % passes if fails == 0 else '%d FAILED (of %d)' % (fails, fails + passes))
sys.exit(1 if fails else 0)

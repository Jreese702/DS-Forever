"""Professions p31 (a player's report on 1.0.60, "profession tooltips dont appear"; the user's pick 2026-12-19 "732 profession tooltips"):
the room shows the game's tooltip of a reagent (and of the made item) in a card, as Bags does, so the book now sends the reagents' own
tooltip lines. Loads the real WowCompanionProfessions/Professions.lua in Lua 5.1 with stand-in game functions (a book of three recipes
sharing reagents, C_TooltipInfo with items that load late) and drives its 0.1 s window tick:
  - `rtip`: item id (a string key) -> the game's lines (t / c, r / rc), read with C_TooltipInfo.GetItemByID ONCE per item (a reagent
    shared by two recipes is read once), cached for the session (a later book reads nothing again);
  - the same per-tick budget as the made items' lines (6 per tick, shared queue); a currency reagent has no tooltip read;
  - an item still loading ("Retrieving item information") is left out, asked again on GET_ITEM_INFO_RECEIVED, at most 5 times;
    a reagent with no tooltip (the game gives none) is left out, never guessed;
  - `tipw` says how many are still read; gone when all are in;
  - THE tipTick FIX: the queue ending on items still loading still sends the book when lines were read in the ticks before (the old
    code sent it only when the LAST tick read one); a queue that read nothing new sends nothing;
  - the made items' own lines (r.tip) unchanged; the tag p31 with its note; no trace (no binding, macro, CVar, window call).
Run: python -B tools/test_prof_tips.py
"""
import os
import sys
from lupa import lua51

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = open(os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanionProfessions',
                        'Professions.lua'), encoding='utf-8').read()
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
    if name then _G[name] = fr end
    return fr
end
function fire(ev, ...) for _, h in ipairs(HANDLERS) do if h.fr.ev[ev] then pcall(h.fn, h.fr, ev, ...) end end end
function InCombatLockdown() return false end
function UnitAffectingCombat() return false end
function UnitName() return "Hero" end
function GetRealmName() return "Realm" end
TRACE = {}
for _, n in ipairs({ "SetBinding", "SaveBindings", "DeleteMacro", "CreateMacro", "EditMacro", "SetCVar", "ShowUIPanel", "HideUIPanel",
                     "ToggleProfessionsBook", "CloseTradeSkill", "SetOverrideBinding", "SetOverrideBindingClick" }) do
    _G[n] = function() TRACE[#TRACE + 1] = n end
end
C_CVar = { SetCVar = function() TRACE[#TRACE + 1] = "C_CVar.SetCVar" end }
RETRIEVING_ITEM_INFO = "Retrieving item information"

-- a Leatherworking book: two kits and a vest, sharing Light Leather (2318) and Coarse Thread (2320); the vest also needs a currency
RECIPES = {
    [2152] = { learned = true, name = "Light Armor Kit", categoryID = 1, icon = 1 },
    [2160] = { learned = true, name = "Embossed Leather Vest", categoryID = 2, icon = 2 },
    [2165] = { learned = true, name = "Medium Armor Kit", categoryID = 1, icon = 3 },
}
function slot(item, need) return { reagentType = 1, required = true, quantityRequired = need, reagents = { { itemID = item } } } end
SCHEM = {
    [2152] = { outputItemID = 15564, quantityMin = 1, quantityMax = 1, reagentSlotSchematics = { slot(2318, 1) } },
    [2160] = { outputItemID = 2300, quantityMin = 1, quantityMax = 1, reagentSlotSchematics = { slot(2318, 8), slot(2320, 4),
               { reagentType = 1, required = true, quantityRequired = 2, reagents = { { currencyID = 1792 } } } } },
    [2165] = { outputItemID = 15565, quantityMin = 1, quantityMax = 1, reagentSlotSchematics = { slot(2319, 4), slot(2320, 1), slot(4231, 1) } },
}
C_TradeSkillUI = {
    GetAllRecipeIDs = function() return { 2152, 2160, 2165 } end,
    GetRecipeInfo = function(id) return RECIPES[id] end,
    IsRecipeInSkillLine = function() return true end,
    GetCraftableCount = function() return 0 end,
    IsRecipeTracked = function() return false end,
    GetRecipeRequirements = function() return {} end,
    GetRecipeCooldown = function() return 0 end,
    GetRecipeDescription = function() return "" end,
    GetRecipeSchematic = function(id) return SCHEM[id] end,
    IsTradeSkillReady = function() return true end,
    IsTradeSkillLinked = function() return false end, IsTradeSkillGuild = function() return false end,
    IsNPCCrafting = function() return false end,
    GetBaseProfessionInfo = function() return { professionID = 165, professionName = "Leatherworking", skillLevel = 92, maxSkillLevel = 150 } end,
    GetChildProfessionInfo = function() return { professionID = 0 } end,
}
C_Item = { GetItemNameByID = function(id) return "Item " .. id end, GetItemIconByID = function() return 1 end,
           GetItemQualityByID = function() return 1 end }
-- the game's tooltips: what each item says, LOADING = still "Retrieving item information", NONE = no tooltip at all
ITEMTIP = {
    [2318] = { { "Light Leather", { r = 1, g = 1, b = 1 } }, { "Crafting Reagent", { r = 0.4, g = 0.73, b = 1 } } },
    [2320] = { { "Coarse Thread", { r = 1, g = 1, b = 1 } }, { "Crafting Reagent", { r = 0.4, g = 0.73, b = 1 } },
               { "Max Stack: 200", { r = 1, g = 1, b = 1 }, "Tailoring", { r = 1, g = 0.82, b = 0 } } },
    [2319] = { { "Medium Leather", { r = 1, g = 1, b = 1 } } },
}
LOADING, NONE = {}, { [4231] = true }
READS = {}                          -- item id -> how many times its tooltip was read
local function tipOf(lines)
    local out = { lines = {} }
    for i, l in ipairs(lines) do out.lines[i] = { leftText = l[1], leftColor = l[2], rightText = l[3], rightColor = l[4] } end
    return out
end
C_TooltipInfo = {
    GetRecipeResultItem = function(rid) return tipOf({ { RECIPES[rid].name, { r = 1, g = 1, b = 1 } }, { "Use: made by " .. rid } }) end,
    GetItemByID = function(item)
        READS[item] = (READS[item] or 0) + 1
        if NONE[item] then return nil end
        if LOADING[item] then return tipOf({ { RETRIEVING_ITEM_INFO, { r = 1, g = 0, b = 0 } } }) end
        return tipOf(ITEMTIP[item] or { { "Item " .. item } })
    end,
}
ProfessionsFrame = { IsShown = function() return true end, IsVisible = function() return true end }
SENT, ROWS, SLOTS = {}, {}, {}
local nslot = {}
WowCompanion = {
    S = function(fn) local ok, v = pcall(fn); if ok then return v end end,
    SN = function(fn) local ok, v = pcall(fn); if ok and type(v) == "number" then return v end end,
    CALL = function(fn, ...) return pcall(fn, ...) end,
    send = function(t) SENT[#SENT + 1] = t end, encode = function(t) return t end, push = function() end,
    isPlain = function() return true end, ABSENT = {}, SECRET = {}, THREW = {},
    pad = { op = function(name, ns, h) ROWS[name] = h; return {} end, secureRow = function() return {} end,
            slotFor = function(ns, key)
                SLOTS[ns] = SLOTS[ns] or {}
                if SLOTS[ns][key] == nil then nslot[ns] = (nslot[ns] or -1) + 1; SLOTS[ns][key] = nslot[ns] end
                return SLOTS[ns][key]
            end,
            describe = function() return { rows = { prof = 37 } } end, onLayout = function() end, retain = function() end },
    capture = { version = 17, take = function() return true end, release = function() return true end,
                state = function() return { holder = "professions" } end, bnext = function() end, refused = function() return true end,
                pass = function() return true end },
}
-- the books sent ({"type":"profrec"}), and the window ticker's one tick (tipTick runs in it)
function books() local n = 0; for _, t in ipairs(SENT) do if t.type == "profrec" then n = n + 1 end end; return n end
function lastBook() for i = #SENT, 1, -1 do if SENT[i].type == "profrec" then return SENT[i].p end end end
function tick(n) for _ = 1, (n or 1) do WowCompanion.professionsWinTick() end end
function nkeys(t) local n = 0; for _ in pairs(t or {}) do n = n + 1 end; return n end
function recipe(b, id) for _, r in ipairs(b.r) do if r.id == id then return r end end end
''')
load = L.eval('function(src) local f, e = loadstring(src, "@Professions.lua"); if not f then error(e) end; return f end')
ok_load = True
try:
    load(SRC)('WowCompanionProfessions')
except Exception as e:  # noqa: BLE001
    ok_load = False; print(e)
check(ok_load, "Professions.lua loads (stand-in game) with no error")

# 1. the book opens: the made items' (3) and the reagents' (2318, 2320, 2319, 4231: 4, the currency none) tooltips queued
L.execute('LOADING[2319] = true; fire("TRADE_SKILL_SHOW"); B0 = WowCompanion.collectRecipes()')
check(L.eval('B0.rtip') is None and L.eval('B0.tipw') == 7, "first book: no reagent lines yet, tipw = 7 (3 made items + 4 reagents)",
      (L.eval('nkeys(B0.rtip)'), L.eval('B0.tipw')))
check(L.eval('READS[2318]') is None, "nothing read in the collect itself (a few per tick, never a whole book at once)")

# 2. the first tick: 6 of 7 read (the per-tick budget), the book not sent yet (the queue has one left)
L.execute('N0 = books(); tick(1)')
check(L.eval('nkeys(READS)') == 3 and L.eval('books()') == L.eval('N0'),
      "tick 1: the budget of 6 (3 made items, 3 reagents read), the book not re-sent while the queue still has one",
      (L.eval('nkeys(READS)'), L.eval('books()') - L.eval('N0')))
# 3. THE FIX: the last tick reads only an item still loading (2319); the lines read in tick 1 still send the book
L.execute('tick(1); run(0.3)')
check(L.eval('READS[2319]') == 1, "tick 2: the last one (Medium Leather, still loading) read")
check(L.eval('books()') == L.eval('N0') + 1,
      "the queue ended on an item still loading: the book is STILL sent (lines were read in the tick before) - the old code held it",
      L.eval('books()') - L.eval('N0'))
B = 'lastBook()'
rt = L.eval(B + '.rtip')
check(rt is not None and set(rt.keys()) == {"2318", "2320"},
      "rtip: Light Leather and Coarse Thread by item id (string keys); loading 2319 and tooltip-less 4231 left out, no currency",
      rt and sorted(rt.keys()))
ll = L.eval(B + '.rtip["2318"]')
check(ll[1]['t'] == "Light Leather" and ll[1]['c'] == "ffffff" and ll[2]['t'] == "Crafting Reagent" and ll[2]['c'] == "66baff",
      "the game's lines and colours, as the made item's", (ll[1]['t'], ll[1]['c'], ll[2]['t'], ll[2]['c']))
ct = L.eval(B + '.rtip["2320"][3]')
check(ct['t'] == "Max Stack: 200" and ct['r'] == "Tailoring" and ct['rc'] == "ffd100", "a two-sided line keeps its right text and colour",
      dict(ct))
check(L.eval('READS[2318]') == 1 and L.eval('READS[2320]') == 1, "a reagent shared by two recipes is read ONCE")
check(L.eval(B + '.tipw') == 1, "tipw: the one still loading", L.eval(B + '.tipw'))
check(L.eval('recipe(%s, 2160).tip[2].t' % B) == "Use: made by 2160", "the made items' own lines (r.tip) as before")

# 4. a queue that read nothing new sends nothing
L.execute('N1 = books(); tick(3); run(0.3)')
check(L.eval('books()') == L.eval('N1'), "nothing queued: no book sent", L.eval('books()') - L.eval('N1'))

# 5. the item loads: GET_ITEM_INFO_RECEIVED re-collects, 2319 is queued again, read, the book sent with it
L.execute('LOADING[2319] = nil; fire("GET_ITEM_INFO_RECEIVED", 2319); run(0.3); N2 = books(); tick(1); run(0.3)')
check(L.eval("READS[2319]") == 3 and L.eval('books()') == L.eval('N2') + 1, "loaded: read again (twice while loading, once loaded) and the book sent",
      (L.eval('READS[2319]'), L.eval('books()') - L.eval('N2')))
check(L.eval(B + '.rtip["2319"][1].t') == "Medium Leather" and L.eval(B + '.tipw') is None, "Medium Leather in rtip; tipw gone (all in)",
      L.eval(B + '.tipw'))
check(L.eval('READS[4231]') == 1, "a tooltip-less reagent: read once, never asked again (false)", L.eval('READS[4231]'))

# 6. cached for the session: the next book reads nothing again
L.execute('R0 = 0; for _, n in pairs(READS) do R0 = R0 + n end; WowCompanion.collectRecipes(); tick(2); R1 = 0; for _, n in pairs(READS) do R1 = R1 + n end')
check(L.eval('R0') == L.eval('R1'), "a later book reads no tooltip again (kept for the session)", (L.eval('R0'), L.eval('R1')))

# 7. still loading after 5 tries: given up (no endless retries)
L.execute('''RECIPES[2170] = { learned = true, name = "Fine Leather Gloves", categoryID = 2, icon = 4 }
SCHEM[2170] = { outputItemID = 2312, reagentSlotSchematics = { slot(9999, 1) } }
C_TradeSkillUI.GetAllRecipeIDs = function() return { 2152, 2160, 2165, 2170 } end
LOADING[9999] = true
for _ = 1, 8 do WowCompanion.collectRecipes(); tick(2) end''')
check(L.eval('READS[9999]') == 5, "an item that never loads: asked 5 times, then left (TIP_TRIES)", L.eval('READS[9999]'))
check(L.eval('WowCompanion.collectRecipes().tipw') is None, "given up: not counted as waiting", L.eval('WowCompanion.collectRecipes().tipw'))

# 8. the profession closed: the queue is dropped
L.execute('LOADING[9999] = nil; RECIPES[2171] = { learned = true, name = "X", categoryID = 2, icon = 5 }; SCHEM[2171] = { reagentSlotSchematics = { slot(8888, 1) } }')
L.execute('C_TradeSkillUI.GetAllRecipeIDs = function() return { 2171 } end; WowCompanion.collectRecipes(); fire("TRADE_SKILL_CLOSE"); tick(2)')
check(L.eval('READS[8888]') is None, "closed before its tick: nothing read")

# 9. the tag, the notes, no trace
check('local PV = "p32"' in SRC and '"profession tooltips dont appear"' in SRC and '"732 profession tooltips"' in SRC,
      "the version tag p31, its note quotes the player and the user's pick")
check('C_TooltipInfo.GetItemByID' in SRC and 'tipFresh' in SRC, "GetItemByID for the reagents; tipFresh for the send")
check(L.eval('#TRACE') == 0, "no trace: no binding, macro, CVar or window call",
      [L.eval('TRACE[%d]' % (i + 1)) for i in range(L.eval('#TRACE'))])

print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

"""Professions p33 / p34 (issue 752, the room's three levels): B IN AN OPEN CATEGORY OR RECIPE. The user, 2026-12-24, on B while crafting there:
"Cancel the craft" ("Same as today. Press B again to go back a level."). Loads the real WowCompanionProfessions/Professions.lua in Lua 5.1
with stand-in game functions and drives its control row:
  - ctl kbd (a category is open): B the room's; a craft started there makes B the secure /stopcasting button AT ONCE (no tick between),
    published as `bstop`; when the craft ends B is the room's again, never the game's close; Start is the game's own during the craft;
  - nokbd during the craft: B stays the cancel, and the game's close after it (the first page, as before);
  - kbd DURING a craft (the keyboard, and every use of an older app): B the room's, the craft runs on;
  - p34: ctl page while the room holds (a level opened, or the keyboard closed, DURING a craft): B stays the cancel, the room's after it;
  - p34: the close cell's click in an open category lets the controller go at once, the next entry begins with the game's close; a window
    the game closes by itself there changes nothing;
  - in a fight nothing is re-taken; a capture that refuses the cancel never gets the close button in an open category, and is asked once;
  - the control row still has its 40 columns, none new; no trace.
Run: python -B tools/test_prof_levels.py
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
COMBAT = false
function InCombatLockdown() return COMBAT end
function UnitAffectingCombat() return COMBAT end
function UnitName() return "Shamy" end
function GetRealmName() return "Forever" end
TRACE = {}
for _, n in ipairs({ "SetBinding", "SaveBindings", "DeleteMacro", "CreateMacro", "EditMacro", "SetCVar", "ShowUIPanel", "HideUIPanel",
                     "ToggleProfessionsBook", "CloseTradeSkill", "SetOverrideBinding", "SetOverrideBindingClick" }) do
    _G[n] = function() TRACE[#TRACE + 1] = n end
end
CLOSEVIS = true
ProfessionsFrame = { IsShown = function() return true end, IsVisible = function() return true end }
ProfessionsFrameCloseButton = { IsVisible = function() return CLOSEVIS end }
ProfessionMicroButton = { IsVisible = function() return true end }
SENT, SPECS, ROWS, SLOTS = {}, {}, {}, {}
REFUSE_STOP = false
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
    capture = { version = 17,
                -- as Interact.lua: in a fight a holder's own re-take is refused
                take = function(g, spec) if COMBAT then return false, "combat" end SPECS[#SPECS + 1] = spec; return true end,
                release = function() return true end,
                state = function() return { holder = "professions" } end,
                bnext = function(g, w) BNEXT = w end,
                refused = function() REFUSED = (REFUSED or 0) + 1; return true end,
                pass = function() return true end },
}
function lastSpec() return SPECS[#SPECS] end
function lastAck(op) for i = #SENT, 1, -1 do local t = SENT[i]; if t.type == "profack" and t.op == op then return t end end end
function lastDoc() for i = #SENT, 1, -1 do local t = SENT[i]; if t.type == "prof" then return t.p end end end
function passHas(spec, k) if not spec.pass then return false end; for _, x in ipairs(spec.pass) do if x == k then return true end end; return false end
function extraHas(spec, k) if not spec.extra then return false end; for _, x in ipairs(spec.extra) do if x == k then return true end end; return false end
''')
load = L.eval('function(src) local f, e = loadstring(src, "@Professions.lua"); if not f then error(e) end; return f end')
ok_load = True
try:
    load(SRC)('WowCompanionProfessions')
except Exception as e:  # noqa: BLE001
    ok_load = False; print(e)
check(ok_load, "Professions.lua loads (stand-in game) with no error")
check(L.eval('ROWS.prof ~= nil'), "its control row registered")
L.execute('fire("PLAYER_LOGIN"); fire("TRADE_SKILL_SHOW"); run(1)')


L.execute("""
CASTING = false
_G.UnitCastingInfo = function() if CASTING then return "Smelt", "Smelt", 1, NOW * 1000, NOW * 1000 + 3000 end end
CRAFTS = 0
C_TradeSkillUI = setmetatable({ GetCraftableCount = function() return 5 end, GetRemainingRecasts = function() return 1 end,
    CraftRecipe = function() CRAFTS = CRAFTS + 1 end }, { __index = function() return function() return nil end end })
""")
UP = """
local function up(fn, name)
    for i = 1, 80 do local n, v = debug.getupvalue(fn, i); if not n then return nil end; if n == name then return v, i, fn end end
end
ST = false
local function hunt(fn, seen)
    if type(fn) ~= "function" or seen[fn] then return end
    seen[fn] = true
    for i = 1, 80 do
        local n, v = debug.getupvalue(fn, i)
        if not n then break end
        if n == "st" and type(v) == "table" and rawget(v, "selMap") then ST = v; return end
        if type(v) == "function" then hunt(v, seen); if ST then return end end
    end
end
hunt(ROWS.prof, {})
if not ST then hunt(WowCompanion.professionsWinTick, {}) end
"""
L.execute(UP)
check(L.eval('ST ~= nil'), "the add-on's state is reachable for the test")
L.execute('ST.known[7] = { id = 7, name = "Copper Bar" }; ST.sel = 7; ST.win = true')
L.execute('tick = WowCompanion.professionsWinTick; function craft() ST.known[7] = { id = 7, name = "Copper Bar" }; ST.sel = 7; ROWS.prof("make:1") end')
L.execute('function ended() ST.busy, ST.cast = nil, nil; tick(); run(1) end')
STOP, CLOSE = "WowCompanionProfessionsStop", "ProfessionsFrameCloseButton"

L.execute('ROWS.prof("page"); run(1); tick(); run(1)')
check(L.eval('lastSpec().back') == CLOSE, "the first page: B is the game's close", L.eval('lastSpec().back'))
L.execute('N = #SPECS; ROWS.prof("kbd"); run(0.1); tick(); tick()')
check(L.eval('#SPECS') == L.eval('N') + 1, "a category opened: one re-take, none per tick", L.eval('#SPECS - N'))
check(L.eval('lastSpec().back') is None, "... B is the room's")

L.execute('N = #SPECS; craft()')
check(L.eval('CRAFTS') == 1 and L.eval('ST.busy ~= nil'), "a craft starts in the open category", L.eval('CRAFTS'))
check(L.eval('lastSpec().back') == STOP, "B is the craft's cancel at once (no tick needed)", L.eval('lastSpec().back'))
check(L.eval('extraHas(lastSpec(), "PADFORWARD")') is False, "Start is not held during the craft")
check(L.eval('BNEXT') == "back", "Home is told B does not leave")
L.execute('run(0.1); tick(); run(0.1); tick()')
check(L.eval('#SPECS') == L.eval('N') + 1, "one re-take for the craft", L.eval('#SPECS - N'))
check(L.eval('lastDoc().bstop') is True and L.eval('lastDoc().kbd') is True, "the doc says both: B cancels, the room keeps B after it")
L.execute('ended()')
check(L.eval('lastSpec().back') is None and not L.eval('passHas(lastSpec(), "PAD2")'), "the craft over: B the room's again, never the close",
      L.eval('lastSpec().back'))
check(L.eval('lastDoc().bstop') is None and L.eval('lastDoc().kbd') is True, "... and the doc says so")

# back to the first page while a craft runs
L.execute('craft(); ROWS.prof("nokbd"); run(0.1)')
check(L.eval('lastSpec().back') == STOP, "nokbd during the craft: B is still the cancel", L.eval('lastSpec().back'))
L.execute('ended()')
check(L.eval('lastSpec().back') == CLOSE, "... and the game's close after it")

# the keyboard over a running craft (all an older app ever does), from the first page and from a category
L.execute('craft(); run(0.1); ROWS.prof("kbd"); run(0.1); tick()')
check(L.eval('lastSpec().back') is None, "kbd during a craft: B the room's (it closes the keyboard; the craft runs on)", L.eval('lastSpec().back'))
check(L.eval('extraHas(lastSpec(), "PADFORWARD")') is True, "... Start held, the keyboard's Search key")
L.execute('ended(); N = #SPECS; tick()')
check(L.eval('lastSpec().back') is None and L.eval('#SPECS') == L.eval('N'), "that craft over, B is still the room's and nothing is re-taken")
L.execute('craft()')
check(L.eval('lastSpec().back') == STOP, "the next craft's B cancels again")
L.execute('ended(); ROWS.prof("nokbd"); run(0.1)')

# p34: a level opened while a craft runs, from the first page
L.execute('craft(); run(0.1); N = #SPECS; ROWS.prof("page"); run(0.1); tick()')
check(L.eval('lastSpec().back') == STOP and L.eval('#SPECS') == L.eval('N') + 1, "page during a craft: B is still the cancel, one re-take",
      L.eval('lastSpec().back'))
check(L.eval('lastDoc().kbd') is True and L.eval('lastDoc().bstop') is True, "... and the doc says the room keeps B after it")
check(L.eval('lastAck("page").ok') is True, "... answered ok")
L.execute('ended()')
check(L.eval('lastSpec().back') is None and not L.eval('passHas(lastSpec(), "PAD2")'), "that craft over: B the room's, never the close",
      L.eval('lastSpec().back'))
# the keyboard opened and closed over a craft in an open category
L.execute('craft(); run(0.1); ROWS.prof("kbd"); run(0.1)')
check(L.eval('lastSpec().back') is None, "the keyboard over it: B the room's")
L.execute('ROWS.prof("page"); run(0.1)')
check(L.eval('lastSpec().back') == STOP, "the keyboard closed: B the cancel again", L.eval('lastSpec().back'))
L.execute('ended()')
check(L.eval('lastSpec().back') is None, "... and the room's after the craft", L.eval('lastSpec().back'))
L.execute('ROWS.prof("page"); run(0.1); craft()')
check(L.eval('lastSpec().back') == STOP, "a level told right after its Create went out: the craft's B is the cancel")
L.execute('ended(); ROWS.prof("nokbd"); run(0.1)')
check(L.eval('lastSpec().back') == CLOSE, "back on the first page: the game's close")

# p34: the window goes while a category is open
L.execute("""
RELEASED = 0
WowCompanion.capture.release = function() RELEASED = RELEASED + 1; return true end
WowCompanion.pad.secureRow = function(ns, n, init, tap, opts) OPENTAP = tap; return {} end
WowCompanion.professionsOpenRow()
ROWS.prof("page"); ROWS.prof("page"); run(0.1)
fire("TRADE_SKILL_CLOSE"); run(0.1)
""")
check(L.eval('OPENTAP ~= nil and lastSpec().back == nil'), "an open category, the close cell reachable for the test")
check(L.eval('RELEASED') == 0, "the game closed its window by itself: the room keeps the controller", L.eval('RELEASED'))
L.execute('fire("TRADE_SKILL_SHOW"); run(3); fire("TRADE_SKILL_CLOSE"); OPENTAP(0); run(0.01)')
check(L.eval('RELEASED') == 1, "closed by the room's close cell: let go at once, not after its timer", L.eval('RELEASED'))
L.execute('run(1); fire("TRADE_SKILL_SHOW"); ROWS.prof("page"); run(0.1)')
check(L.eval('lastSpec().back') == CLOSE, "the next entry begins with B the game's close", L.eval('lastSpec().back'))
L.execute('run(3)')

# a fight: bindings cannot change
L.execute('ROWS.prof("kbd"); run(0.1); craft(); COMBAT = true; N = #SPECS; ST.busy = nil; tick(); tick()')
check(L.eval('#SPECS') == L.eval('N') and L.eval('lastSpec().back') == STOP, "the craft ends in a fight: nothing is re-taken in it")
L.execute('COMBAT = false; tick()')
check(L.eval('lastSpec().back') is None, "after the fight B is the room's")
L.execute('ROWS.prof("nokbd"); run(0.1)')

# a category opened just as a fight starts: refused, and the room still knows that it holds
L.execute('COMBAT = true; N = #SPECS; ROWS.prof("page"); run(0.1)')
check(L.eval('lastAck("page").ok') is not True and L.eval('lastAck("page").why') == "combat", "page in a fight is refused")
L.execute('tick()')
check(L.eval('lastDoc().held') is True and L.eval('lastDoc().kbd') is None, "... the room still holds the controller, B not yet its own")
L.execute('COMBAT = false; ROWS.prof("page"); run(0.1)')
check(L.eval('lastSpec().back') is None and L.eval('#SPECS') == L.eval('N') + 1, "after the fight the same tap gives B to the room")
L.execute('ROWS.prof("nokbd"); run(0.1)')

# a capture that refuses the cancel
L.execute("""
TAKE = WowCompanion.capture.take
WowCompanion.capture.take = function(g, spec) if spec.back == "WowCompanionProfessionsStop" then return false, "bad spec" end return TAKE(g, spec) end
ROWS.prof("kbd"); run(0.1); craft(); N = #SPECS; tick(); run(0.1); tick()
""")
check(L.eval('lastSpec().back') is None, "a capture that refuses the cancel: B stays the room's, never the close", L.eval('lastSpec().back'))
check(L.eval('#SPECS') == L.eval('N'), "... and it is not asked again every tick", L.eval('#SPECS - N'))

n = L.eval('(function() local n = 0; for _ in pairs(SLOTS.profctl) do n = n + 1 end return n end)()')
check(n == 40, "the control row still has its 40 columns", n)
check(L.eval('#TRACE') == 0, "no trace: no binding, macro, CVar or window call", L.eval('#TRACE'))
check('local PV = "p34"' in SRC and '"Cancel the craft"' in SRC, "the version note quotes the user")

print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

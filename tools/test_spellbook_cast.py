"""Issue 695 (Cast from the Spellbook): ActionBar.lua's cast cell on row "tcast" and Book.lua's Cast pick.

1. Both files still compile.
2. ActionBar's cast cell, run with stubs: it is empty until armed, an arm puts the spell on it (type "spell"), the tap's post-click
   empties it, an unused arm empties itself, nothing is armed in combat, and a fight's start empties an armed cell.
3. Book.lua: the "suggest" column is the Cast pick, a fresh pick arms (WC.touchCastArm) instead of opening Bind, and the doc's `win`
   carries `cast` and `tc`.
"""
import os
import re
import sys

from lupa import LuaRuntime

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BOOK = open(os.path.join(ADDONS, "WowCompanionSpells", "Book.lua"), encoding="utf-8").read()
fails = 0


def chk(name, ok):
    global fails
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        fails += 1


lua = LuaRuntime()
compile_ok = lua.eval("function(src, name) local f, err = load(src, name); return f ~= nil, err end")
for name, src in (("ActionBar.lua", AB), ("Book.lua", BOOK)):
    ok, err = compile_ok(src, name)
    chk("%s compiles (%s)" % (name, err), ok)

# ---- 2. the cast cell, with stubs
start = AB.index("local TC_BOOK, TC_BOOK_S")
tc_init = AB[start:AB.index("    local w = TC.want[col]", start)]
arm = AB[AB.index("-- issue 695: the Spellbook's cast cell (its column"):AB.index("local function classActions()")]
harness = """
local combat = false
local timers = {}
local events = {}
function InCombatLockdown() return combat end
function S(fn) return fn() end
C_Timer = { After = function(_, fn) timers[#timers + 1] = fn end }
function CreateFrame() return { RegisterEvent = function(f, e) events[#events + 1] = e end,
                                SetScript = function(f, _, fn) f.fn = fn end } end
local frames = {}
local _CF = CreateFrame
CreateFrame = function() local f = _CF(); frames[#frames + 1] = f; return f end
local WC = {}
local TC = {}
""" + tc_init + """    end
""" + arm + """
local btn = { attr = {} }
function btn:SetAttribute(k, v) self.attr[k] = v end
return {
    init = function() tcInit(btn, TC_BOOK) end,
    arm = function(id) return WC.touchCastArm(id) end,
    post = function() tcBookSet(nil) end,
    attr = function(k) return btn.attr[k] end,
    fight = function(on) combat = on end,
    fire = function() for _, f in ipairs(frames) do if f.fn then f.fn() end end end,
    runTimers = function() local t = timers; timers = {}; for _, fn in ipairs(t) do fn() end end,
    col = function() return WC.touchCastBookCol end,
    events = function() return table.concat(events, ",") end,
}
"""
h = lua.execute(harness)
chk("the cast cell is column 39", h.col() == 39)
chk("an arm before the row is built does nothing", h.arm(3567) is False)
h.init()
chk("built, it is empty", h.attr("type") is None and h.attr("spell") is None)
chk("an arm puts the spell on it", h.arm(3567) is True and h.attr("type") == "spell" and h.attr("spell") == 3567)
h.post()
chk("the tap's post-click empties it", h.attr("type") is None and h.attr("spell") is None)
h.arm(3561)
h.runTimers()
chk("an unused arm empties itself", h.attr("type") is None)
chk("a bad id is refused", h.arm(0) is False and h.arm(None) is False)
h.arm(3561)
chk("the fight watch is on PLAYER_REGEN_DISABLED", "PLAYER_REGEN_DISABLED" in h.events())
h.fire()
chk("a fight's start empties an armed cell", h.attr("type") is None)
h.fight(True)
chk("nothing is armed in combat", h.arm(3561) is False and h.attr("type") is None)

# ---- 3. Book.lua's side (source checks: the handler needs the whole room to run)
chk("the suggest column is the Cast pick", 'if key == "suggest" then CAST.pick = GetTime() return end' in BOOK)
pick = BOOK[BOOK.index("local castPick = CAST.pick"):]
pick = pick[:pick.index('report("cast-not-in-book")')]
chk("a fresh pick arms the cast cell", "WC.touchCastArm, m.id" in pick and "GetTime() - castPick <= V_PICK_S" in pick)
chk("never in a fight", "fightNow or TB(function() return InCombatLockdown() end)" in pick)
chk("never a pet's or a passive", "m.pet or not bindable(m)" in pick)
chk("the arm comes before the Bind paths", BOOK.index("local castPick = CAST.pick") < BOOK.index("WC.castBarWants() then pcall"))
chk("the doc's win carries cast and tc", re.search(r"WC\.spellsWinCols\.cast, WC\.spellsWinCols\.tc = fixedCols\.suggest, WC\.touchCastBookCol", BOOK) is not None)

print("failed: %d" % fails)
sys.exit(1 if fails else 0)

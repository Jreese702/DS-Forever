"""THE PLACEMENT GATE (Spells s19, Book b101, PadMap m226; fix/1047-freeze, the 1.0.48 hotfix), off-device.

The user's pick, 2026-12-07: "Try a guess fix too". A 1.0.47 player: "error messges popping up on the bottom screen almost every time
a button is pressed"; the report: "WowCompanionSpells blocked GamepadMainActionBarFramePageUnitTopCenteredAnchorTopBarActionButton6:
SetSize()". The guess: our PlaceAction / PickupAction makes the game restyle its live bar inside our call (tainted), so every press of it
in a later fight is blocked. This pins the gate that guess asks for:
  a in a fight nothing is placed or picked up (counted `fight`);
  b out of a fight with the HUD bars live and no trigger held: placed, counted `hud` (the moment the guess says taints);
  c with a game window owning the controller (the bars not usable) or a trigger held: placed, not counted `hud`;
  d an automatic job (later) waits while the moment is not safe, by its key (the newest kept, run once), and runs at the first safe tick;
  e a job asked for in a fight waits for the fight's end AND a safe moment; one asked at a safe moment runs at once;
  f the getters are read only and pcall'd: a throwing or missing game API is "cannot tell" (never an error);
  g the sources: every PlaceAction / PickupAction of Book and PadMap goes through the gate, the automatic callers through OV.gateLater,
    the padmap document carries pg, the version tags.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from lupa import lua51 as lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SP = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanionSpells")


def src(name):
    return open(os.path.join(SP, name), encoding="utf-8").read()


fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


spells = src("Spells.lua")
m = re.search(r"\ndo\n    local G = \{ n = 0, hud = 0.*?\nend\n", spells, re.S)
check(m is not None, "the gate's block is in Spells.lua")
if m is None:
    sys.exit(1)

L = lupa.LuaRuntime(unpack_returned_tuples=True)
L.execute(r'''
COMBAT, USABLE, LMOD, RMOD = false, true, false, false
CALLS = {}
function InCombatLockdown() return COMBAT end
function PlaceAction(s) CALLS[#CALLS + 1] = "place " .. s end
function PickupAction(s) CALLS[#CALLS + 1] = "pickup " .. s end
local ibm = {}
function ibm:IsOnlyCoreBindingSetActive() if USABLE == "throw" then error("x") end return USABLE end
GamepadSharedUtility = { InputBindingManager = ibm }
GamepadMode = { IsLeftModifierDown = function() return LMOD end, IsRightModifierDown = function() return RMOD end }
TIMERS = {}
C_Timer = { After = function(t, fn) TIMERS[#TIMERS + 1] = fn end }
function tick() local t = TIMERS; TIMERS = {}; for _, fn in ipairs(t) do fn() end; return #t end
WC = {}
''')
L.execute("local WC = WC\n" + m.group(0))
G = L.eval("WC.slotGate")


def ev(code):
    return L.eval(code)


# a
L.execute('COMBAT = true')
L.eval('WC.slotPlace')(181)
L.eval('WC.slotPickup')(182)
check(len(list(ev('CALLS').values())) == 0 and G.fight == 2 and G.n == 0, "a. in a fight: nothing placed or picked up, fight 2",
      (list(ev('CALLS').values()), G.fight, G.n))
# b
L.execute('COMBAT = false; USABLE = true')
L.eval('WC.slotPlace')(181)
check(list(ev('CALLS').values()) == ["place 181"] and G.n == 1 and G.hud == 1, "b. HUD live, no trigger: placed, hud 1",
      (list(ev('CALLS').values()), G.n, G.hud))
# c
L.execute('USABLE = false')
L.eval('WC.slotPickup')(183)
L.execute('USABLE = true; LMOD = true')
L.eval('WC.slotPlace')(184)
L.execute('LMOD = false')
check(list(ev('CALLS').values())[1:] == ["pickup 183", "place 184"] and G.n == 3 and G.hud == 1,
      "c. a window owns the pad / a trigger held: placed, hud stays 1", (list(ev('CALLS').values()), G.n, G.hud))
# d
L.execute('RUNS = {}; USABLE = true')
L.execute('WC.slotGate.later("zl", function() RUNS[#RUNS + 1] = "old" end)')
L.execute('WC.slotGate.later("zl", function() RUNS[#RUNS + 1] = "zl" end)')
L.execute('WC.slotGate.later("attack", function() RUNS[#RUNS + 1] = "attack" end)')
check(len(list(ev('RUNS').values())) == 0 and G.held == 2 and ev('#WC.slotGate.order') == 2, "d1. not safe: both kept (one per key), none run",
      (list(ev('RUNS').values()), G.held))
ev('tick')()
ev('tick')()
check(len(list(ev('RUNS').values())) == 0 and ev('#TIMERS') == 1, "d2. ticks while not safe: still waiting, one timer armed")
L.execute('USABLE = false')
ev('tick')()
check(list(ev('RUNS').values()) == ["zl", "attack"] and G.ran == 2 and ev('#TIMERS') == 0 and G.doc()['wait'] == 0,
      "d3. a window opens: run once each in their order (the newest zl), no timer left", (list(ev('RUNS').values()), G.ran))
# e
L.execute('RUNS = {}; COMBAT = true; USABLE = false')
L.execute('WC.slotGate.later("clean", function() RUNS[#RUNS + 1] = "clean" end)')
ev('tick')()
check(len(list(ev('RUNS').values())) == 0, "e1. in a fight: waits even with a window open")
L.execute('COMBAT = false; USABLE = true; RMOD = true')
ev('tick')()
check(list(ev('RUNS').values()) == ["clean"], "e2. the fight over and a trigger held: run", list(ev('RUNS').values()))
L.execute('RUNS = {}; RMOD = false; USABLE = false')
r = L.eval('WC.slotGate.later("fix181", function() RUNS[#RUNS + 1] = "now" end)')
check(r is True and list(ev('RUNS').values()) == ["now"] and ev('#TIMERS') == 0, "e3. asked at a safe moment: at once")
# f
L.execute('USABLE = "throw"')
check(G.barsUsable() is None and G.safe() is False, "f1. a throwing getter: cannot tell, not safe")
L.execute('GamepadSharedUtility = nil; GamepadMode = nil')
check(G.barsUsable() is None and G.trigHeld() is False, "f2. no game API: cannot tell, no trigger")
d = G.doc()
check(sorted(d.keys()) == ['fight', 'held', 'hud', 'n', 'ran', 'wait'], "f3. pg's counts", dict(d))

# g the sources
book, padmap = src("Book.lua"), src("PadMap.lua")


def bare(text):
    out = []
    for ln in text.splitlines():
        code = re.sub(r'--.*$', '', ln)
        code = code.replace('(WC.slotPlace or PlaceAction)(', '').replace('(WC.slotPickup or PickupAction)(', '')
        if re.search(r'\b(PlaceAction|PickupAction)\s*\(', code):
            out.append(ln.strip())
    return out


check(bare(book) == [] and bare(padmap) == [], "g1. no placement outside the gate in Book / PadMap", (bare(book) + bare(padmap))[:3])
check(book.count('(WC.slotPlace or PlaceAction)(') == 4 and book.count('(WC.slotPickup or PickupAction)(') == 3
      and padmap.count('(WC.slotPlace or PlaceAction)(') == 10 and padmap.count('(WC.slotPickup or PickupAction)(') == 6,
      "g2. every old placement kept, routed (Book 4 + 3, PadMap 10 + 6; m247 removed the dead attackOne / attackBack)")
for want in ('OV.gateLater("attack", function() pcall(attackApply); R.edgeEmit(true) end)',
             'if e == "PLAYER_REGEN_ENABLED" then OV.gateLater("zl", zlClean) end',
             'OV.gateLater("clean", function() pcall(CLEAN.auto, "fight end") end)',
             'OV.gateLater("clean", function() pcall(CLEAN.auto, "login") end)',
             'OV.gateLater("fix181", WC.svKeep.fix181)'):                # m247: the login's (dead) attack conversion is gone
    check(want in padmap, "g3. automatic: " + want[:70])
check('doc.pg = WC.slotGate.doc()' in padmap, "g5. the padmap document carries pg")
check('local SV = "s22"' in spells and 'local BV = "b111"' in book and 'local PV = "m248"' in padmap, "g6. Spells s19, Book b101, PadMap m226")
check(not re.search(r'\b(SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro|hooksecurefunc|SetScript)\b', re.sub(r'--[^\n]*', '', m.group(0))),
      "g7. the gate writes no CVar, binding or macro and hooks nothing")

print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

"""fix/tap-place (the user, 2026-12-05, build 1585: "On my tap to cast bar I'm trying to use my sleeping bag and the second click is what
places it and it's not working 90% of the time"), off-device: TapPad pad28 THE PLACEMENT TAP under tools/wowstub.py (the REAL add-on files,
the STRICT lockdown), Lua 5.1 as the game's.

A. the version word and its note (quotes the user).
B. not aiming: the stray-press sink at the park point takes clicks (as pad6); no `padaim` word.
C. aiming (SpellIsTargeting): the SAME frame's step turns the sink click-through and says `padaim` on = 1, n = 1, x / y = the park point in
   game px; a second step says nothing (edges only); the aim's end makes the sink a sink again in that frame (on absent).
D. what is NOT an aim: an item pick (SpellCanTargetItem / SpellCanTargetItemID: Bags' "Choose an item"), a throwing or secret
   SpellIsTargeting, an item on the cursor alone; a room holding the controller (pad6c) keeps the sink on top and click-taking.
E. IN A FIGHT (COMBAT, the strict lockdown on every protected call): the same, with no blocked call, no handle error, no Lua error.
F. the every-frame wiring: the add-on's own OnUpdate scripts run the step (booked with Quiet's WC.everyFrame); no trace - no binding,
   macro, CVar or Blizzard window call (the spies), and the block names none of them.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot_world, docs, nsent      # noqa: E402

FAILS = []


def check(ok, what, got=None):
    print(("PASS " if ok else "FAIL ") + what + ("" if ok or got is None else "  -> %s" % (got,)))
    if not ok:
        FAILS.append(what)


TAPPAD = open(os.path.join(ADDONS, "WowCompanion", "TapPad.lua"), encoding="utf-8").read()
m = re.search(r'local PADV = "pad(\d+)"', TAPPAD)
check(m and int(m.group(1)) >= 28 and "pad28 THE PLACEMENT TAP" in TAPPAD
      and "the second click is what places it and it's not working 90% of the time" in TAPPAD, "A. TapPad pad28, its note quotes the user")
BLOCK = TAPPAD[TAPPAD.find("-- ---------------------------------------------------------------- pad28 THE PLACEMENT TAP"):]
BLOCK = BLOCK[:BLOCK.find("\n-- ----------------------------------------------------------------", 10)]
check(len(BLOCK) > 500, "A. the pad28 block is found (%d chars)" % len(BLOCK))

PRE = r'''
AIM, ITEMPICK, ITEMPICKID, AIMTHROW = false, false, false, false
function SpellIsTargeting() if AIMTHROW then error("no") end; return AIM end
function SpellCanTargetItem() return ITEMPICK end
function SpellCanTargetItemID() return ITEMPICKID end
CURINFO = false
function GetCursorInfo() return CURINFO or nil end
function Frame:SetMouseClickEnabled(v) self._click = v and true or false end
function Frame:SetMouseMotionEnabled(v) self._motion = v and true or false end
'''
L, errs = boot_world(pre=PRE, strict=True)
check(not errs, "the world loads (%s)" % "; ".join(errs)[:200])
check(L.eval('type(WowCompanion.pad.aimStep) == "function" and type(WowCompanion.pad.aim) == "table"'), "the step is there")
check(L.eval('WowCompanion.pad.sink ~= nil'), "the sink is placed (the layout ran at the login)")

click = lambda: L.eval('WowCompanion.pad.sink._click')
step = lambda: L.execute('WowCompanion.pad.aimStep()')
SPY0 = int(L.eval('#SPY'))


def aims(start):
    return docs(L, start, "padaim")


PW, PH = 1920, 1080
PARK = (PW * 0.5, round(PH * 214.5 / 540 * 10) / 10)

# ---------------------------------------------------------------- B. not aiming
n0 = nsent(L)
step()
check(click() is True, "B. not aiming: the sink takes clicks", click())
check(aims(n0) == [], "B. no padaim word while nothing changed")

# ---------------------------------------------------------------- C. aiming
L.execute('AIM = true')
n0 = nsent(L)
step()
check(click() is False, "C. aiming: the sink is click-through in the same frame", click())
d = aims(n0)
check(len(d) == 1 and d[0].get("on") == 1 and d[0].get("n") == 1 and d[0].get("v") == "pad28", "C. one padaim on = 1, n = 1", d)
check(d and abs(d[0].get("x", -1) - PARK[0]) < 0.11 and abs(d[0].get("y", -1) - PARK[1]) < 0.11,
      "C. x / y = the park point in game px %s" % (PARK,), d)
n0 = nsent(L)
step()
step()
check(aims(n0) == [], "C. still aiming: nothing more said (edges only)")
L.execute('AIM = false')
n0 = nsent(L)
step()
d = aims(n0)
check(click() is True, "C. the aim ended: the sink takes clicks again in that frame", click())
check(len(d) == 1 and d[0].get("on") is None and d[0].get("n") == 1, "C. one padaim without on", d)

# ---------------------------------------------------------------- D. not an aim
for setup, what in (('AIM = true; ITEMPICK = true', "an item pick (SpellCanTargetItem)"),
                    ('AIM = true; ITEMPICKID = true', "an item pick (SpellCanTargetItemID)"),
                    ('AIM = true; AIMTHROW = true', "a SpellIsTargeting that throws"),
                    ('AIM = SECRETV', "a secret SpellIsTargeting"),
                    ('CURINFO = "item"', "an item on the cursor alone")):
    L.execute('AIM, ITEMPICK, ITEMPICKID, AIMTHROW, CURINFO = false, false, false, false, false; ' + setup)
    n0 = nsent(L)
    step()
    check(click() is True and aims(n0) == [] and not L.eval('WowCompanion.pad.aim.on'), "D. %s is not an aim" % what)
L.execute('AIM, ITEMPICK, ITEMPICKID, AIMTHROW, CURINFO = false, false, false, false, false')
L.execute('WowCompanion.capture = { state = function() return { holder = "bags" } end }')
L.execute('AIM = true')
n0 = nsent(L)
step()
check(click() is True and aims(n0) == [], "D. a room holds the controller: the sink stays (its hidden window may be under the park point)")
L.execute('WowCompanion.capture = { state = function() return { holder = nil } end }')
n0 = nsent(L)
step()
d = aims(n0)
check(click() is False and len(d) == 1 and d[0].get("on") == 1 and d[0].get("n") == 2, "D. the holder let go mid-aim: open now, aim n 2", d)
L.execute('WowCompanion.capture = { state = function() return { holder = "npc" } end }')
step()
check(click() is True and not L.eval('WowCompanion.pad.aim.on'), "D. a holder taken mid-aim closes it again")
L.execute('WowCompanion.capture = nil; AIM = false')
step()

# ---------------------------------------------------------------- E. in a fight
L.execute('COMBAT = true; VIOL = {}; HANDLEERR = {}; ERRS = {}')
L.execute('AIM = true')
n0 = nsent(L)
step()
d = aims(n0)
check(click() is False and len(d) == 1 and d[0].get("on") == 1, "E. in a fight: aiming opens the sink", d)
L.execute('AIM = false')
step()
check(click() is True, "E. in a fight: the aim's end closes it")
check(int(L.eval('#VIOL')) == 0 and int(L.eval('#HANDLEERR')) == 0 and int(L.eval('#ERRS')) == 0,
      "E. no blocked call, handle error or Lua error in the fight",
      [L.eval('VIOL[1]'), L.eval('HANDLEERR[1]'), L.eval('ERRS[1]')])
L.execute('COMBAT = false')

# ---------------------------------------------------------------- F. the every-frame wiring, no trace
L.execute('AIM = true')
L.execute('for _, f in ipairs(ALLF) do local u = f.scripts and f.scripts.OnUpdate; if u then pcall(u, f, 1 / 30) end end')
check(L.eval('WowCompanion.pad.aim.on') is True and click() is False, "F. the add-on's own OnUpdate runs the step")
L.execute('AIM = false')
L.execute('for _, f in ipairs(ALLF) do local u = f.scripts and f.scripts.OnUpdate; if u then pcall(u, f, 1 / 30) end end')
check(L.eval('WowCompanion.pad.aim.on') is False and click() is True, "F. and closes it")
check(re.search(r'af:SetScript\("OnUpdate", \(WC\.everyFrame or function\(fn\) return fn end\)\(', BLOCK) is not None,
      "F. booked to the every-frame account (Quiet's WC.everyFrame)")
check(int(L.eval('#SPY')) == SPY0, "F. no spied call (bindings, macros, CVars, Blizzard windows)", L.eval('SPY[#SPY]'))
code = "\n".join(ln.split("--")[0] for ln in BLOCK.splitlines())
bad = [w for w in ("SetBinding", "SetOverrideBinding", "SaveBindings", "CreateMacro", "EditMacro", "SetCVar", "SpellStopTargeting",
                   "SetCursor", "ShowUIPanel", "HideUIPanel", "SetAttribute", "WowCompanionDB") if w in code]
check(bad == [], "F. the block's code names no binding, macro, CVar, saved table, secure attribute or Blizzard call", bad)

print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

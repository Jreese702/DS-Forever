"""SMART GRAPHICS' MENU, THE ADD-ON'S HALF (Hub hub90, Book b94; the user, 2026-12-02: "the Smart graphics REALLY has potential. we need to
build menus for this into our addon. the main one for now is enabling the smart mode, setting a FPS target and render scale minimum"),
off-device: the REAL add-on files (tools/wowstub.py's world) with a stub Forever Smart Graphics present, absent, and mid "Find my best
settings".

    python -B tools/test_fsg_menu.py

  A THE TAGS: Hub hub90 and Book b94 with their notes; Book's main chunk adds no local.
  B PRESENT: the login sends one "fsg" document (installed, smart mode, target, floor, fps, render scale); the app's fourth-page codes
    reach Smart Graphics' OWN functions - 29 then 1 = SetEnabled(true), 30 then two digits = SetTarget(45), 31 then two digits =
    SetFloor(0.70); each answer goes out at once with the new state; a value out of range is clamped (250 -> 240); the pick lasts 2 s;
    a digit on the wrong half ends the value; no change = no document, a change of the render scale = one; the heartbeat sends it whole;
    an fps move goes at most every 10 s and never in a fight.
  C FIND MY BEST SETTINGS: 32 then 0 starts it (Calibrate.Start with the target), `cal` 1, smart mode refused meanwhile (a.why "busy"),
    ready = `cal` 2, 32 then 1 finishes, 32 then 2 stops; a start in a fight refused ("combat").
  D SAVE AS CITY PROFILE: 33 copies the place's data (zone, subzone, uiMapID, the area, the area's row, the settings, the knobs read now)
    into WowCompanionDB.fsgCity["zone / subzone @map"]; Smart Graphics' own saved variables untouched; `n` counts them.
  E ABSENT: the document says i 0, every command answers "missing", nothing breaks; an older Smart Graphics without SetFloor: "old".
  F NO TRACE: no SetCVar / binding / macro call by our code (the spies), only Smart Graphics' own functions wrote (its stub's log).
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot_world, docs, nsent      # noqa: E402

FAILS = []
PASSES = [0]


def check(ok, what, got=""):
    print(("PASS " if ok else "FAIL ") + what + ((" -> " + str(got)) if (not ok and got != "") else ""))
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(what)


def src(*p):
    return open(os.path.join(ADDONS, *p), encoding="utf-8").read()


GAMEPRE = r'''
FPS, RSCALE = 52.4, "0.72"
CVREADS = 0
function GetFramerate() return FPS end
function GetCVar(n) CVREADS = CVREADS + 1; if n == "RenderScale" then return RSCALE end; return "3" end
function GetRealZoneText() return "Stormwind City" end
function GetSubZoneText() return "Trade District" end
C_Map = setmetatable({ GetBestMapForUnit = function() return 1453 end }, { __index = function() return STUB end })
'''

FSG = r'''
FSGLOG = {}
local function log(s) FSGLOG[#FSGLOG + 1] = s end
CAL = { running = false, ready = false }
ForeverSmartGraphicsDB = { smart = { enabled = false, target = 60, scaleFloor = 0.75, scaleMax = 1.0, goal = "balanced",
    areas = { ["map:1453"] = { name = "Stormwind City", pos = 3, best = 2, fps = 48.5, seconds = 900, t = 1 } } } }
local ns = { db = ForeverSmartGraphicsDB }
ForeverSmartGraphics = ns
ns.Smart = {
    Enabled = function() return ns.db.smart.enabled end,
    SetEnabled = function(on) if on and CAL.running then return false end; ns.db.smart.enabled = on and true or false; log("enabled " .. tostring(on)); return true end,
    SetTarget = function(fps) ns.db.smart.target = fps; log("target " .. fps); return fps end,
    SetFloor = function(s) ns.db.smart.scaleFloor = s; log("floor " .. s); return s end,
    State = function() return { status = "holding", fps = 50, target = ns.db.smart.target, locKey = "city", pos = 3,
        area = { key = "map:1453", name = "Stormwind City" } } end,
    Areas = function() return { { key = "map:1453", name = "Stormwind City", fps = 48.5, learned = true, seconds = 900 } } end,
}
ns.Calibrate = {
    State = function() return { running = CAL.running, ready = CAL.ready, scenes = {} } end,
    Start = function(t) if CAL.running then return false, "already running" end; CAL.running = true; log("start " .. tostring(t)); return true end,
    Finish = function() if not CAL.running then return nil, "not running" end; CAL.running = false; log("finish"); return "p1" end,
    Stop = function() if not CAL.running then return false end; CAL.running = false; log("stop"); return true end,
}
ns.Location = { Current = function() return { key = "city", overrideKey = "map:1453", name = "Stormwind City", mapID = 1453 } end }
ns.Catalog = { LIST = { { cvar = "RenderScale" }, { cvar = "graphicsShadowQuality" } } }
'''


def fsg_docs(L, start=0):
    return docs(L, start, "fsg")


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.3' % c)


def digits(v):
    """the app's two taps for value v (PadMapModel.fsgValueCells): v // 16 on 0-15, v % 16 on 16-31"""
    return (v // 16, 16 + v % 16)


def last(L, start=0):
    d = fsg_docs(L, start)
    return d[-1] if d else {}


# ================================================================ A the tags
HUB, BOOK = src("WowCompanionHub", "Hub.lua"), src("WowCompanionSpells", "Book.lua")
check(re.search(r'local HV = "hub90"', HUB) is not None and "hub90 SMART GRAPHICS' MENU" in HUB, "A1. Hub hub90 and its note")
check(re.search(r'local BV = "b95"', BOOK) is not None and "b94 SMART GRAPHICS' MENU" in BOOK, "A2. Book b94 and its note")
check(len(re.findall(r'(?m)^local ', BOOK)) == 114, "A3. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', BOOK)))

# ================================================================ B present
L, errs = boot_world(pre=GAMEPRE + FSG)
check(not errs, "B0. the world loads", "; ".join(errs)[:300])
L.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L)
check(d.get("type") == "fsg" and d.get("i") == 1 and d.get("on") == 0 and d.get("t") == 60 and d.get("f") == 75
      and d.get("fps") == 52 and d.get("rs") == 72 and d.get("cal") == 0 and d.get("v") == "hub90", "B1. the login's document", d)
n0 = nsent(L)
padtab(L, 39, 38, 0, 29, 1)
d = last(L, n0)
check(L.eval('ForeverSmartGraphicsDB.smart.enabled') is True and d.get("on") == 1 and (d.get("a") or {}).get("op") == "mode"
      and (d.get("a") or {}).get("ok") is True, "B2. 29 then 1: SetEnabled(true), the answer at once with on 1", d)
check(int(L.eval('PUSHES')) > 0, "B2b. the answer is flushed (WC.push)")
n0 = nsent(L)
padtab(L, 39, 38, 0, 30, *digits(45))
d = last(L, n0)
check(L.eval('ForeverSmartGraphicsDB.smart.target') == 45 and d.get("t") == 45, "B3. 30 then two digits: SetTarget(45)", d)
padtab(L, 39, 38, 0, 31, *digits(70))
d = last(L, n0)
check(abs(L.eval('ForeverSmartGraphicsDB.smart.scaleFloor') - 0.70) < 1e-9 and d.get("f") == 70, "B4. 31 then two digits: SetFloor(0.70)", d)
padtab(L, 39, 38, 0, 30, *digits(250))
check(L.eval('ForeverSmartGraphicsDB.smart.target') == 240, "B5. 250 is clamped to 240", L.eval('ForeverSmartGraphicsDB.smart.target'))
padtab(L, 39, 38, 0, 30, *digits(45))
padtab(L, 39, 38, 0, 30)
L.execute('NOW = NOW + 3')
padtab(L, *digits(90))
check(L.eval('ForeverSmartGraphicsDB.smart.target') == 45, "B6. the pick lasts 2 s: a late value is not one", L.eval('ForeverSmartGraphicsDB.smart.target'))
padtab(L, 39, 38, 0, 31, 20, 18)                       # first digit on the wrong half
check(abs(L.eval('ForeverSmartGraphicsDB.smart.scaleFloor') - 0.70) < 1e-9, "B7. a digit on the wrong half ends the value")
L.execute('NOW = NOW + 30; runTimers(NOW + 1)')
n0 = nsent(L)
L.execute('tick(2)')
check(len(fsg_docs(L, n0)) == 0, "B8. nothing changed: no document on the tick", fsg_docs(L, n0))
L.execute('RSCALE = "0.85"; tick(2)')
d = last(L, n0)
check(d.get("rs") == 85, "B9. the render scale moved: one document", d)
n0 = nsent(L)
L.execute('FPS = 30; NOW = NOW + 2; tick(2)')
check(len(fsg_docs(L, n0)) == 0, "B10. an fps move within 10 s of the last: held", fsg_docs(L, n0))
L.execute('COMBAT = true; NOW = NOW + 20; tick(2)')
check(len(fsg_docs(L, n0)) == 0, "B11. ... and never in a fight", fsg_docs(L, n0))
L.execute('COMBAT = false; tick(2)')
check(last(L, n0).get("fps") == 30, "B12. out of the fight, 10 s on: the fps goes", fsg_docs(L, n0))
n0 = nsent(L)
L.execute('WowCompanion.snapshot("heartbeat")')
check(len(fsg_docs(L, n0)) == 1, "B13. the heartbeat sends it whole")

# ================================================================ C find my best settings
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 0)
L.execute('tick(2)')
d = last(L, n0)
check(L.eval('CAL.running') is True and d.get("cal") == 1 and (d.get("a") or {}).get("ok") is True, "C1. 32 then 0: Calibrate.Start, cal 1", d)
check("start 45" in list(L.eval('FSGLOG').values()), "C2. ... with the target", list(L.eval('FSGLOG').values()))
padtab(L, 39, 38, 0, 29, 0)
padtab(L, 39, 38, 0, 29, 1)
d = last(L, n0)
check((d.get("a") or {}).get("ok") is False and (d.get("a") or {}).get("why") == "busy", "C3. smart mode on while it runs: refused, busy", d)
L.execute('CAL.ready = true; tick(2)')
check(last(L, n0).get("cal") == 2, "C4. ready to finish: cal 2", last(L, n0))
padtab(L, 39, 38, 0, 32, 1)
check(L.eval('CAL.running') is False and last(L, n0).get("cal") == 0, "C5. 32 then 1: Finish", last(L, n0))
padtab(L, 39, 38, 0, 32, 0)
padtab(L, 39, 38, 0, 32, 2)
check(L.eval('CAL.running') is False and "stop" in list(L.eval('FSGLOG').values()), "C6. 32 then 2: Stop")
L.execute('COMBAT = true')
padtab(L, 39, 38, 0, 32, 0)
L.execute('COMBAT = false')
d = last(L, n0)
check(L.eval('CAL.running') is False and (d.get("a") or {}).get("why") == "combat", "C7. a start in a fight: refused", d)

# ================================================================ D save as city profile
L.execute('FSGBEFORE = ForeverSmartGraphicsDB.smart.areas["map:1453"].pos')
n0 = nsent(L)
padtab(L, 39, 38, 0, 33)
rec = L.eval('WowCompanionDB.fsgCity and WowCompanionDB.fsgCity["Stormwind City / Trade District @1453"]')
check(rec is not None, "D1. 33: WowCompanionDB.fsgCity['Stormwind City / Trade District @1453']")
if rec is not None:
    check(rec.map == 1453 and rec.zone == "Stormwind City" and rec.sub == "Trade District" and rec.area.pos == 3 and rec.areaKey == "map:1453"
          and rec.areaRow.learned is True and rec.settings.target == 45 and rec.cvars.RenderScale == 0.85 and rec.loc.key == "city"
          and rec.hv == "hub90", "D2. the place's data: the area, its row, the settings, the knobs read now, the location")
d = last(L, n0)
check(d.get("n") == 1 and (d.get("a") or {}).get("op") == "save" and (d.get("a") or {}).get("ok") is True and "Trade District" in (d.get("sv") or ""),
      "D3. the answer: saved, n 1, sv the place", d)
check(L.eval('ForeverSmartGraphicsDB.smart.areas["map:1453"].pos == FSGBEFORE') is True, "D4. Smart Graphics' own data untouched")

# ================================================================ F no trace (this world)
check(int(L.eval('#SPY')) == 0, "F1. no SetCVar / binding / macro / Blizzard window call", L.eval('SPY[1]'))
log = list(L.eval('FSGLOG').values())
check(all(re.match(r'^(enabled|target|floor|start|finish|stop) ', x + " ") for x in log), "F2. every write was Smart Graphics' own function", log)
block = HUB.split("hub90 SMART GRAPHICS' MENU (Forever Smart Graphics, from the app)", 1)[-1]
bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute", "SaveBindings",
                   "ConsoleExec") if re.search(r'\b' + x + r'\s*\(', block)]
check(not bad, "F3. the block calls no CVar / binding / macro / secure writer", bad)

# ================================================================ E absent, and an older one
L2, errs2 = boot_world(pre=GAMEPRE)
check(not errs2, "E0. the world loads without it", "; ".join(errs2)[:300])
L2.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L2)
check(d.get("i") == 0 and "on" not in d and d.get("fps") == 52, "E1. not installed: i 0 (the app hides the block)", d)
n0 = nsent(L2)
padtab(L2, 39, 38, 0, 29, 1)
padtab(L2, 39, 38, 0, 30, *digits(45))
padtab(L2, 39, 38, 0, 33)
whys = [(x.get("a") or {}).get("why") for x in fsg_docs(L2, n0)]
check(whys and all(w == "missing" for w in whys) and len(whys) == 3, "E2. every command: missing", whys)
check(L2.eval('WowCompanionDB.fsgCity') is None, "E3. nothing saved")
L3, errs3 = boot_world(pre=GAMEPRE + FSG + 'ForeverSmartGraphics.Smart.SetFloor = nil')
padtab(L3, 39, 38, 0, 31, *digits(60))
check((last(L3).get("a") or {}).get("why") == "old", "E4. an older Smart Graphics without SetFloor: old", last(L3))

print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
if FAILS:
    for f in FAILS:
        print("  FAIL " + f)
    sys.exit(1)

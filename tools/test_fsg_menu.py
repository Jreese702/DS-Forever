"""SMART GRAPHICS' MENU, THE ADD-ON'S HALF (Hub hub91, Book b95; the user, 2026-12-02: "the smart mode settings are too complicated for me.
I need you to simplify it majorly. I want smart graphics to just have 2 options. Open world / City. under those options I want some
presets"), off-device: the REAL add-on files (tools/wowstub.py's world) with a stub Forever Smart Graphics present, absent, and old.

    python -B tools/test_fsg_menu.py

  A THE TAGS: Hub hub91 and Book b95 with their notes; Book's main chunk adds no local.
  B PRESENT: the login sends one "fsg" document (installed, smart mode, target, floor, fps, render scale, the place kind, no presets
    yet); 29 then 1 = Smart.SetEnabled(true), the answer at once; the heartbeat sends it whole; an fps move at most every 10 s, never
    in a fight.
  C THE PRESETS: 30 / 31 then four digits hold the Open world / City pair (the document says them back); the place kind's pair goes
    through Smart Graphics' OWN SetTarget / SetFloor once (no repeat on later ticks); a city applies the City pair, a dungeon the Open
    world one; never in a fight (the first tick after it); a value out of range is refused ("value"); 33 maps nothing now.
  D MEASURE THIS SPOT: 32 then 1 turns smart mode off and holds RenderScale by Smart Graphics' own profile hold (Profiles.Create / Hold
    / SetValue) at 100, 90, 75, 60, 50, 40 and 33 %, samples GetFramerate, sends one "fsgm" document (7 rows: median and 10th percentile
    rising as the scale falls; fg tagged; the place kind) and puts everything back EXACTLY (the held profile, our profile deleted, smart
    mode on again); no preset applied meanwhile; moving, a fight, a stop or a place change end it with the rows so far, restored the
    same way; profiles switched off: refused ("switching"), nothing left; a reload in the middle is put back at the first tick.
  E ABSENT: the document says i 0, every command answers "missing"; an older Smart Graphics without Profiles: measure "old".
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
SPEED = 0
CVREADS = 0
FPSBYSCALE = false
function GetFramerate()
    if FPSBYSCALE then local s = tonumber(RSCALE); return 30 + (1 - s) * 50 + ((math.floor(NOW * 4) % 3) - 1) end
    return FPS
end
function GetUnitSpeed(u) return SPEED end
function GetCVar(n) CVREADS = CVREADS + 1; if n == "RenderScale" then return RSCALE end; return "3" end
function GetRealZoneText() return "Elwynn Forest" end
function GetSubZoneText() return "Goldshire" end
C_Map = setmetatable({ GetBestMapForUnit = function() return 37 end }, { __index = function() return STUB end })
'''

FSG = r'''
FSGLOG = {}
local function log(s) FSGLOG[#FSGLOG + 1] = s end
CAL = { running = false, ready = false }
PLACE = { key = "outdoor", overrideKey = "map:37", name = "Elwynn Forest", mapID = 37 }
SWITCHING = true
ForeverSmartGraphicsDB = { smart = { enabled = false, target = 60, scaleFloor = 0.75, scaleMax = 1.0 },
    profiles = { default = { id = "default", name = "Default", values = { RenderScale = 0.72, graphicsShadowQuality = 3 } },
                 p7 = { id = "p7", name = "Raid night", values = { RenderScale = 0.6 } } },
    held = nil, nextId = 8 }
local ns = { db = ForeverSmartGraphicsDB }
ForeverSmartGraphics = ns
local db = ns.db
-- its Apply stand-in: the held profile's RenderScale is what the game draws at (the real one writes it through Apply.Write)
local function refresh()
    local id = db.held
    local p = id and db.profiles[id]
    local rs = p and p.values.RenderScale or db.profiles.default.values.RenderScale
    RSCALE = tostring(rs)
end
ns.Smart = {
    Enabled = function() return db.smart.enabled end,
    SetEnabled = function(on) if on and CAL.running then return false end; db.smart.enabled = on and true or false; log("enabled " .. tostring(on)); return true end,
    SetTarget = function(fps) db.smart.target = fps; log("target " .. fps); return fps end,
    SetFloor = function(s) db.smart.scaleFloor = s; log("floor " .. s); return s end,
}
ns.Calibrate = { State = function() return { running = CAL.running, ready = CAL.ready, scenes = {} } end }
ns.Location = {
    Current = function() return PLACE end,
    ProfileFor = function(loc, assigned) if not assigned and db.held then return db.held, "held" end; return "default", "default" end,
}
ns.Profiles = {
    Create = function(name, values)
        local id = "p" .. db.nextId; db.nextId = db.nextId + 1
        local v = {}; for k, x in pairs(values) do v[k] = x end
        db.profiles[id] = { id = id, name = name, values = v }; log("create " .. name); return id end,
    Delete = function(id) if id == "default" or not db.profiles[id] then return false end
        db.profiles[id] = nil; if db.held == id then db.held = nil end; log("delete " .. id); refresh(); return true end,
    Hold = function(id) if not SWITCHING or (id ~= nil and not db.profiles[id]) then return false end
        db.held = id; log("hold " .. tostring(id)); refresh(); return true end,
    Held = function() return db.held end,
    SetValue = function(id, cvar, value) local p = db.profiles[id]; if not p then return false end
        p.values[cvar] = value; log("value " .. cvar .. " " .. value); refresh(); return true end,
    Effective = function(id) local out = {}
        for k, x in pairs(db.profiles.default.values) do out[k] = x end
        for k, x in pairs((db.profiles[id] or {}).values or {}) do out[k] = x end
        return out end,
    FindByName = function(name) for id, p in pairs(db.profiles) do if p.name == name then return id end end end,
}
ns.Catalog = { LIST = { { cvar = "RenderScale" }, { cvar = "graphicsShadowQuality" } } }
'''


def fsg_docs(L, start=0):
    return docs(L, start, "fsg")


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.3' % c)


def preset(t, f):
    """the app's four taps for a (target, floor) pair (PadMapModel.fsgPresetCells): each value's two base-16 digits"""
    return (t // 16, 16 + t % 16, f // 16, 16 + f % 16)


def last(L, start=0, typ="fsg"):
    d = docs(L, start, typ)
    return d[-1] if d else {}


def fsglog(L):
    return list(L.eval('FSGLOG').values())


# ================================================================ A the tags
HUB, BOOK = src("WowCompanionHub", "Hub.lua"), src("WowCompanionSpells", "Book.lua")
check(re.search(r'local HV = "hub93"', HUB) is not None and "hub91 THE OPEN WORLD / CITY PRESETS" in HUB and "hub90 SMART GRAPHICS' MENU" in HUB,
      "A1. Hub hub91 and its note (hub90's kept)")
check(re.search(r'local BV = "b96"', BOOK) is not None and "b95 THE OPEN WORLD / CITY PRESETS" in BOOK, "A2. Book b96 (b95's note kept)")
check(re.search(r'local BV = "b96"', BOOK) is not None and "b94 SMART GRAPHICS' MENU" in BOOK, "A2. Book b94 and its note")
check(len(re.findall(r'(?m)^local ', BOOK)) == 114, "A3. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', BOOK)))

# ================================================================ B present
L, errs = boot_world(pre=GAMEPRE + FSG)
check(not errs, "B0. the world loads", "; ".join(errs)[:300])
L.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L)
check(d.get("type") == "fsg" and d.get("i") == 1 and d.get("on") == 0 and d.get("t") == 60 and d.get("f") == 75 and d.get("fps") == 52
      and d.get("rs") == 72 and d.get("cal") == 0 and d.get("pk") == "outdoor" and d.get("m") == 0 and "ot" not in d and "ct" not in d
      and d.get("v") == "hub93", "B1. the login's document (no presets held yet)", d)
n0 = nsent(L)
padtab(L, 39, 38, 0, 29, 1)
d = last(L, n0)
check(L.eval('ForeverSmartGraphicsDB.smart.enabled') is True and d.get("on") == 1 and (d.get("a") or {}).get("op") == "mode"
      and (d.get("a") or {}).get("ok") is True, "B2. 29 then 1: SetEnabled(true), the answer at once with on 1", d)
n0 = nsent(L)
L.execute('WowCompanion.snapshot("heartbeat")')
check(len(fsg_docs(L, n0)) == 1, "B3. the heartbeat sends it whole")
L.execute('NOW = NOW + 30; FPS = 40; tick(2)')
check(last(L, n0).get("fps") == 40, "B4a. 10 s on, an fps move of 5 or more: one document", last(L, n0))
n0 = nsent(L)
L.execute('FPS = 30; NOW = NOW + 2; tick(2)')
check(len(fsg_docs(L, n0)) == 0, "B4. an fps move within 10 s of the last: held", fsg_docs(L, n0))
L.execute('COMBAT = true; NOW = NOW + 20; tick(2)')
check(len(fsg_docs(L, n0)) == 0, "B5. ... and never in a fight", fsg_docs(L, n0))
L.execute('COMBAT = false; tick(2)')
check(last(L, n0).get("fps") == 30, "B6. out of the fight, 10 s on: the fps goes", fsg_docs(L, n0))

# ================================================================ C the presets
L.execute('FSGLOG = {}')
n0 = nsent(L)
padtab(L, 39, 38, 0, 30, *preset(45, 60))
d = last(L, n0)
check(d.get("ot") == 45 and d.get("of") == 60 and (d.get("a") or {}).get("op") == "ow" and (d.get("a") or {}).get("ok") is True,
      "C1. 30 then four digits: the Open world pair held and said back", d)
check(fsglog(L) == ["target 45", "floor 0.6"], "C2. outdoors: the Open world pair through Smart Graphics' own SetTarget / SetFloor", fsglog(L))
padtab(L, 39, 38, 0, 31, *preset(30, 40))
d = last(L, n0)
check(d.get("ct") == 30 and d.get("cf") == 40, "C3. 31: the City pair held", d)
check(fsglog(L) == ["target 45", "floor 0.6"], "C4. ... not applied outdoors", fsglog(L))
L.execute('tick(2); tick(2)')
check(len(fsglog(L)) == 2, "C5. no repeat on later ticks (only a change)", fsglog(L))
L.execute('PLACE = { key = "city", overrideKey = "map:84", name = "Stormwind City", mapID = 84 }; tick(2)')
check(fsglog(L)[2:] == ["target 30", "floor 0.4"] and last(L, n0).get("pk") == "city", "C6. into a city: the City pair, once", fsglog(L))
L.execute('tick(2)')
check(len(fsglog(L)) == 4, "C7. ... and not again", fsglog(L))
L.execute('COMBAT = true; PLACE = { key = "dungeon", overrideKey = "instance:36", name = "The Deadmines" }; tick(2)')
check(len(fsglog(L)) == 4, "C8. a dungeon in a fight: nothing yet", fsglog(L))
L.execute('COMBAT = false; tick(2)')
check(fsglog(L)[4:] == ["target 45", "floor 0.6"], "C9. the fight over: a dungeon takes the Open world pair", fsglog(L))
L.execute('COMBAT = true')
padtab(L, 39, 38, 0, 30, *preset(50, 75))
check(len(fsglog(L)) == 6 and last(L, n0).get("ot") == 50, "C10. a new Open world pair in a fight: held, not applied", fsglog(L))
L.execute('COMBAT = false; tick(2)')
check(fsglog(L)[6:] == ["target 50", "floor 0.75"], "C11. ... applied at the first tick after it", fsglog(L))
padtab(L, 39, 38, 0, 30, *preset(250, 60))
check((last(L, n0).get("a") or {}).get("why") == "value" and last(L, n0).get("ot") == 50, "C12. a target past 240: refused, value", last(L, n0))
padtab(L, 39, 38, 0, 31, *preset(30, 20))
check((last(L, n0).get("a") or {}).get("why") == "value", "C13. a floor under 33 %: refused, value", last(L, n0))
n1 = nsent(L)
padtab(L, 39, 38, 0, 33)
check(not any((x.get("a") or {}).get("op") in ("save", "find") for x in fsg_docs(L, n1)), "C14. 33 maps nothing now", fsg_docs(L, n1))
L.execute('PLACE = { key = "outdoor", overrideKey = "map:37", name = "Elwynn Forest", mapID = 37 }; tick(2)')

# ================================================================ D measure this spot
L.execute('FSGLOG = {}; FPSBYSCALE = true')
check(L.eval('ForeverSmartGraphicsDB.smart.enabled') is True, "D0. smart mode on before")
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
d = last(L, n0)
check((d.get("a") or {}).get("op") == "measure" and (d.get("a") or {}).get("ok") is True and d.get("m") == 1 and d.get("mn") == 7,
      "D1. 32 then 1: started, m 1 of 7", d)
lg = fsglog(L)
check(lg[:3] == ["enabled false", "create DS Forever measure", "hold p8"] and L.eval('RSCALE') == "1",
      "D2. smart mode off, our profile made and HELD by Smart Graphics' own hold: RenderScale 100 %", lg)
check(L.eval('WowCompanionDB.fsgMeasure.on') is True, "D3. the state before it kept for a reload")
L.execute('runTimers(NOW + 2); tick(2)')
check(not any(x.startswith("target") or x.startswith("floor") for x in fsglog(L)), "D4. no preset applied while measuring", fsglog(L))
L.execute('runTimers(NOW + 70)')
m = last(L, n0, "fsgm")
rows = m.get("rows") or []
check(m.get("ok") is True and m.get("fg") == 0 and m.get("pk") == "outdoor" and [r.get("s") for r in rows] == [100, 90, 75, 60, 50, 40, 33],
      "D5. one fsgm document: 7 rows, 100 .. 33 %, fg 0, outdoor", m)
check(all(r.get("n", 0) >= 18 for r in rows) and all(rows[i]["med"] < rows[i + 1]["med"] for i in range(len(rows) - 1))
      and all(r["p10"] <= r["med"] for r in rows) and [r.get("rs") for r in rows] == [100, 90, 75, 60, 50, 40, 33],
      "D6. each row: ~20 samples, the median rising as the scale falls, p10 <= median, the RenderScale read", rows)
check(L.eval('ForeverSmartGraphicsDB.profiles.p8') is None and L.eval('ForeverSmartGraphicsDB.held') is None
      and L.eval('ForeverSmartGraphicsDB.smart.enabled') is True and L.eval('WowCompanionDB.fsgMeasure') is None and L.eval('RSCALE') == "0.72",
      "D7. everything back: our profile gone, no hold, smart mode on, the place's own RenderScale", fsglog(L)[-4:])
check(last(L, n0).get("m") == 0 and (last(L, n0).get("a") or {}).get("ok") is True, "D8. the answer after: m 0, ok", last(L, n0))
check(all(re.match(r'^(enabled|create|hold|value|delete) ', x) for x in fsglog(L)), "D9. only Smart Graphics' own functions", fsglog(L))
# the player's held profile, frame generation tagged, moving stops it
L.execute('ForeverSmartGraphicsDB.held = "p7"; FSGLOG = {}')
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 2)
L.execute('runTimers(NOW + 20); SPEED = 7; runTimers(NOW + 1); SPEED = 0')
m = last(L, n0, "fsgm")
check(m.get("ok") is False and m.get("why") == "moved" and m.get("fg") == 1 and 1 <= len(m.get("rows") or []) < 7,
      "D10. moving: stopped (moved) with the rows so far, fg 1", m)
check(L.eval('ForeverSmartGraphicsDB.held') == "p7" and L.eval('ForeverSmartGraphicsDB.profiles.p9') is None
      and L.eval('ForeverSmartGraphicsDB.smart.enabled') is True, "D11. the player's own held profile back, ours gone", fsglog(L))
check((last(L, n0).get("a") or {}).get("why") == "moved", "D12. the answer: moved", last(L, n0))
L.execute('ForeverSmartGraphicsDB.held = nil')
# a fight
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
L.execute('runTimers(NOW + 5); COMBAT = true; runTimers(NOW + 1); COMBAT = false')
check(last(L, n0, "fsgm").get("why") == "combat" and L.eval('ForeverSmartGraphicsDB.held') is None, "D13. a fight: stopped (combat), restored")
# a stop
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
L.execute('runTimers(NOW + 2)')
padtab(L, 39, 38, 0, 32, 0)
check(last(L, n0, "fsgm").get("why") == "stopped" and L.eval('ForeverSmartGraphicsDB.held') is None
      and L.eval('ForeverSmartGraphicsDB.smart.enabled') is True, "D14. 32 then 0: stopped, restored")
# a place change
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
L.execute('runTimers(NOW + 2); PLACE = { key = "outdoor", overrideKey = "map:40", name = "Westfall" }; runTimers(NOW + 1)')
check(last(L, n0, "fsgm").get("why") == "place", "D15. the place changed: stopped (place)")
L.execute('PLACE = { key = "outdoor", overrideKey = "map:37", name = "Elwynn Forest", mapID = 37 }')
# start refusals
L.execute('COMBAT = true')
padtab(L, 39, 38, 0, 32, 1)
L.execute('COMBAT = false')
check((last(L).get("a") or {}).get("why") == "combat" and L.eval('WowCompanionDB.fsgMeasure') is None, "D16. a start in a fight: refused")
L.execute('SPEED = 7')
padtab(L, 39, 38, 0, 32, 1)
L.execute('SPEED = 0')
check((last(L).get("a") or {}).get("why") == "moved", "D17. a start while moving: refused")
L.execute('SWITCHING = false; FSGLOG = {}')
padtab(L, 39, 38, 0, 32, 1)
L.execute('SWITCHING = true')
check((last(L).get("a") or {}).get("why") == "switching" and L.eval('ForeverSmartGraphics.Profiles.FindByName("DS Forever measure")') is None
      and L.eval('ForeverSmartGraphicsDB.smart.enabled') is True and L.eval('WowCompanionDB.fsgMeasure') is None,
      "D18. profiles switched off: refused (switching), nothing left, smart mode back", fsglog(L))
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
padtab(L, 39, 38, 0, 29, 0)
check((last(L, n0).get("a") or {}).get("why") == "busy" and L.eval('ForeverSmartGraphicsDB.smart.enabled') is False,
      "D19. smart mode pressed while measuring: refused (busy)")
padtab(L, 39, 38, 0, 32, 0)
# a reload in the middle: the next world puts it back
RELOAD = GAMEPRE + FSG + r'''
ForeverSmartGraphicsDB.smart.enabled = false
ForeverSmartGraphicsDB.profiles.p8 = { id = "p8", name = "DS Forever measure", values = { RenderScale = 0.5 } }
ForeverSmartGraphicsDB.held = "p8"
WowCompanionDB = { fsgMeasure = { on = true, held = false } }
'''
L4, errs4 = boot_world(pre=RELOAD)
check(not errs4, "D20. the world loads after a reload mid-measure", "; ".join(errs4)[:300])
L4.execute('tick(2)')
check(L4.eval('ForeverSmartGraphicsDB.profiles.p8') is None and L4.eval('ForeverSmartGraphicsDB.held') is None
      and L4.eval('ForeverSmartGraphicsDB.smart.enabled') is True and L4.eval('WowCompanionDB.fsgMeasure') is None,
      "D21. ... put back at the first tick: our profile gone, no hold, smart mode on", fsglog(L4))

# ================================================================ F no trace (this world)
check(int(L.eval('#SPY')) == 0, "F1. no SetCVar / binding / macro / Blizzard window call", L.eval('SPY[1]'))
block = HUB.split("hub90 SMART GRAPHICS' MENU (Forever Smart Graphics, from the app)", 1)[-1]
bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute", "SaveBindings",
                   "ConsoleExec") if re.search(r'\b' + x + r'\s*\(', block)]
check(not bad, "F2. the block calls no CVar / binding / macro / secure writer", bad)
check(re.search(r'Apply\.Write|\.Apply\b', block) is None, "F3. the block never calls Smart Graphics' Apply directly (its hold does the write)")

# ================================================================ E absent, and an older one
L2, errs2 = boot_world(pre=GAMEPRE)
check(not errs2, "E0. the world loads without it", "; ".join(errs2)[:300])
L2.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L2)
check(d.get("i") == 0 and "on" not in d and d.get("fps") == 52, "E1. not installed: i 0 (the app hides the block)", d)
n0 = nsent(L2)
padtab(L2, 39, 38, 0, 29, 1)
padtab(L2, 39, 38, 0, 30, *preset(45, 60))
padtab(L2, 39, 38, 0, 32, 1)
whys = [(x.get("a") or {}).get("why") for x in fsg_docs(L2, n0)]
check(whys and all(w == "missing" for w in whys) and len(whys) == 3, "E2. every command: missing", whys)
L3, errs3 = boot_world(pre=GAMEPRE + FSG + 'ForeverSmartGraphics.Profiles = nil')
padtab(L3, 39, 38, 0, 32, 1)
check((last(L3).get("a") or {}).get("why") == "old" and L3.eval('ForeverSmartGraphicsDB.smart.enabled') is False, "E3. no Profiles API: measure old, nothing touched", last(L3))
L5, errs5 = boot_world(pre=GAMEPRE + FSG + 'ForeverSmartGraphics.Smart.SetFloor = nil')
padtab(L5, 39, 38, 0, 30, *preset(45, 60))
check((last(L5).get("a") or {}).get("why") == "old", "E4. an older Smart Graphics without SetFloor: old", last(L5))

print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
if FAILS:
    for f in FAILS:
        print("  FAIL " + f)
    sys.exit(1)

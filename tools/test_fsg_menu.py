"""SMART GRAPHICS' MENU, THE ADD-ON'S HALF (Hub hub91 - hub95 now, Book b95; the user, 2026-12-02: "the smart mode settings are too complicated for me.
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
  D MEASURE THIS SPOT IS GONE (hub95, fix/fsg-six-steps; the user: "also remove the Measure button"): 32 answers "unknown", nothing
    touched, no "fsgm" document, no m in the document; a measurement an older Hub left (a reload in the middle) is still put back at the
    first tick.
  R THE RENDER SCALE BACK ON OFF (hub95; the user: "when I turn off the render scale doesnt return to normal"): 29 then 0 with the render
    scale still under the place's own (Smart Graphics' own restore skipped): ONE write of RenderScale back to Apply.Target's value
    through Smart Graphics' own Apply.Write; its own restore did it: no write; in a fight: the first tick after it (within 30 s); On:
    none; a held profile's own value is the one put back; the document's prs says the place's own render scale.
  E ABSENT: the document says i 0, every command answers "missing".
  F NO TRACE: no SetCVar / binding / macro call by our code (the spies); the block's only Apply call is restoreScale's
    Apply.Write("RenderScale", ...).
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
    SetEnabled = function(on) if on and CAL.running then return false end; db.smart.enabled = on and true or false; log("enabled " .. tostring(on))
        if not on and OWNRESTORE then refresh() end; return true end,
    SetTarget = function(fps) db.smart.target = fps; log("target " .. fps); return fps end,
    SetFloor = function(s) db.smart.scaleFloor = s; log("floor " .. s); return s end,
}
ns.Calibrate = { State = function() return { running = CAL.running, ready = CAL.ready, scenes = {} } end }
-- hub95: its Apply - Target = the place's profile values (smart mode off), Write = its own write (a fight holds it: false, "combat");
-- OWNRESTORE = Smart.SetEnabled(false) puts RenderScale back itself (the real restoreKnobs), false = it skipped it (a failed write before)
OWNRESTORE = false
ns.Apply = {
    Target = function() return ns.Profiles.Effective(db.held or "default") end,
    Write = function(cvar, v, why) log("write " .. cvar .. " " .. v)
        if COMBAT then return false, "combat" end
        if cvar == "RenderScale" then RSCALE = tostring(v) end; return true, v end,
}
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
check(re.search(r'local HV = "hub100"', HUB) is not None and "hub95 SMART GRAPHICS' OFF PUTS THE RENDER SCALE BACK" in HUB
      and "hub91 THE OPEN WORLD / CITY PRESETS" in HUB and "hub90 SMART GRAPHICS' MENU" in HUB, "A1. Hub hub95 and its note (hub90's, hub91's kept)")
check(re.search(r'local BV = "b112"', BOOK) is not None and "b95 THE OPEN WORLD / CITY PRESETS" in BOOK, "A2. Book b96 (b95's note kept)")
check(re.search(r'local BV = "b112"', BOOK) is not None and "b94 SMART GRAPHICS' MENU" in BOOK, "A2. Book b94 and its note")
check(len(re.findall(r'(?m)^local ', BOOK)) == 115, "A3. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', BOOK)))

# ================================================================ B present
L, errs = boot_world(pre=GAMEPRE + FSG)
check(not errs, "B0. the world loads", "; ".join(errs)[:300])
L.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L)
check(d.get("type") == "fsg" and d.get("i") == 1 and d.get("on") == 0 and d.get("t") == 60 and d.get("f") == 75 and d.get("fps") == 52
      and d.get("rs") == 72 and d.get("cal") == 0 and d.get("pk") == "outdoor" and "m" not in d and "ot" not in d and "ct" not in d
      and d.get("prs") == 72 and d.get("v") == "hub100", "B1. the login's document (no presets held yet, prs the place's own 72 %, no m)", d)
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
padtab(L, 39, 38, 0, 33, 0)                  # Book b99: 33 is the app's top Wings now (its value column follows: 0 = the add-on's)
check(not any((x.get("a") or {}).get("op") in ("save", "find") for x in fsg_docs(L, n1)), "C14. 33 no Smart Graphics op now (b99: the app's top Wings)", fsg_docs(L, n1))
L.execute('PLACE = { key = "outdoor", overrideKey = "map:37", name = "Elwynn Forest", mapID = 37 }; tick(2)')

# ================================================================ D measure this spot: gone (hub95)
L.execute('FSGLOG = {}')
n0 = nsent(L)
padtab(L, 39, 38, 0, 32, 1)
d = last(L, n0)
check((d.get("a") or {}).get("op") == "measure" and (d.get("a") or {}).get("why") == "unknown" and fsglog(L) == []
      and L.eval('ForeverSmartGraphicsDB.held') is None and L.eval('WowCompanionDB == nil or WowCompanionDB.fsgMeasure == nil') is True,
      "D1. 32 then 1: unknown, nothing touched (no profile, no hold, no record)", (d, fsglog(L)))
L.execute('runTimers(NOW + 70)')
check(not docs(L, n0, "fsgm") and "m" not in last(L, n0) and "mn" not in last(L, n0), "D2. no fsgm document, no m / mn", last(L, n0))
# a reload in the middle of an older Hub's measurement: the next world puts it back
RELOAD = GAMEPRE + FSG + r'''
ForeverSmartGraphicsDB.smart.enabled = false
ForeverSmartGraphicsDB.profiles.p8 = { id = "p8", name = "DS Forever measure", values = { RenderScale = 0.5 } }
ForeverSmartGraphicsDB.held = "p8"
WowCompanionDB = { fsgMeasure = { on = true, held = false } }
'''
L4, errs4 = boot_world(pre=RELOAD)
check(not errs4, "D3. the world loads after an older Hub's reload mid-measure", "; ".join(errs4)[:300])
L4.execute('tick(2)')
check(L4.eval('ForeverSmartGraphicsDB.profiles.p8') is None and L4.eval('ForeverSmartGraphicsDB.held') is None
      and L4.eval('ForeverSmartGraphicsDB.smart.enabled') is True and L4.eval('WowCompanionDB.fsgMeasure') is None,
      "D4. ... put back at the first tick: our profile gone, no hold, smart mode on", fsglog(L4))

# ================================================================ R the render scale back on Off (hub95)
LR, errsR = boot_world(pre=GAMEPRE + FSG)
check(not errsR, "R0. the world loads", "; ".join(errsR)[:300])
LR.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
padtab(LR, 39, 38, 0, 29, 1)
LR.execute('RSCALE = "0.5"; FSGLOG = {}')                       # smart mode took the render scale down to 50 %
n0 = nsent(LR)
padtab(LR, 39, 38, 0, 29, 0)
d = last(LR, n0)
check(LR.eval('ForeverSmartGraphicsDB.smart.enabled') is False and fsglog(LR) == ["enabled false", "write RenderScale 0.72"]
      and LR.eval('RSCALE') == "0.72", "R1. Off, its own restore skipped: ONE write of RenderScale back to the place's own 72 %", fsglog(LR))
check(d.get("on") == 0 and d.get("rs") == 72 and d.get("prs") == 72 and (d.get("a") or {}).get("op") == "mode"
      and (d.get("a") or {}).get("ok") is True, "R2. the answer at once: on 0, rs 72, prs 72", d)
LR.execute('tick(2); tick(2)')
check(fsglog(LR) == ["enabled false", "write RenderScale 0.72"], "R3. once per press: no write on later ticks", fsglog(LR))
# its own restore did it: no write of ours
padtab(LR, 39, 38, 0, 29, 1)
LR.execute('RSCALE = "0.5"; OWNRESTORE = true; FSGLOG = {}')
padtab(LR, 39, 38, 0, 29, 0)
check(fsglog(LR) == ["enabled false"] and LR.eval('RSCALE') == "0.72", "R4. Smart Graphics' own restore put it back: nothing more", fsglog(LR))
LR.execute('OWNRESTORE = false')
# in a fight: the first tick after it
padtab(LR, 39, 38, 0, 29, 1)
LR.execute('RSCALE = "0.5"; FSGLOG = {}; COMBAT = true')
padtab(LR, 39, 38, 0, 29, 0)
LR.execute('tick(2)')
check(fsglog(LR) == ["enabled false"] and LR.eval('RSCALE') == "0.5", "R5. Off in a fight: nothing written yet", fsglog(LR))
LR.execute('COMBAT = false; tick(2)')
check(fsglog(LR) == ["enabled false", "write RenderScale 0.72"] and LR.eval('RSCALE') == "0.72", "R6. the fight over: put back at the first tick",
      fsglog(LR))
# a fight longer than 30 s: given up (Smart Graphics' own held write lands at its end)
padtab(LR, 39, 38, 0, 29, 1)
LR.execute('RSCALE = "0.5"; FSGLOG = {}; COMBAT = true')
padtab(LR, 39, 38, 0, 29, 0)
LR.execute('NOW = NOW + 40; tick(2); COMBAT = false; tick(2)')
check(fsglog(LR) == ["enabled false"], "R7. past 30 s: no write of ours", fsglog(LR))
# On: never
LR.execute('RSCALE = "0.5"; FSGLOG = {}')
padtab(LR, 39, 38, 0, 29, 1)
LR.execute('tick(2)')
check(fsglog(LR) == ["enabled true"] and LR.eval('RSCALE') == "0.5", "R8. On: no render scale write", fsglog(LR))
# a held profile: its own value is the place's
LR.execute('ForeverSmartGraphicsDB.held = "p7"; RSCALE = "0.4"; FSGLOG = {}')
n0 = nsent(LR)
padtab(LR, 39, 38, 0, 29, 0)
check(fsglog(LR) == ["enabled false", "write RenderScale 0.6"] and last(LR, n0).get("prs") == 60,
      "R9. a held profile (60 %): back to its own value, prs 60", (fsglog(LR), last(LR, n0)))
LR.execute('ForeverSmartGraphicsDB.held = nil')
# already at the place's own value: nothing
LR.execute('RSCALE = "0.72"; FSGLOG = {}')
padtab(LR, 39, 38, 0, 29, 1)
padtab(LR, 39, 38, 0, 29, 0)
check(fsglog(LR) == ["enabled true", "enabled false"], "R10. already the place's own: no write", fsglog(LR))
check(int(LR.eval('#SPY')) == 0, "R11. no SetCVar / binding / macro call by our code", LR.eval('SPY[1]'))

# ================================================================ F no trace (this world)
check(int(L.eval('#SPY')) == 0, "F1. no SetCVar / binding / macro / Blizzard window call", L.eval('SPY[1]'))
block = HUB.split("hub90 SMART GRAPHICS' MENU (Forever Smart Graphics, from the app)", 1)[-1]
bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute", "SaveBindings",
                   "ConsoleExec") if re.search(r'\b' + x + r'\s*\(', block)]
check(not bad, "F2. the block calls no CVar / binding / macro / secure writer", bad)
blk = block.split("-- hub93 THE ADD-ON COST READOUT", 1)[0]
calls = re.findall(r'pcall\(A\.(\w+)', blk)
check(sorted(set(calls)) == ["Target", "Write"] and len(re.findall(r'pcall\(A\.Write, "RenderScale"', blk)) == 1
      and len(re.findall(r'A\.Write', blk)) == 2, "F3. the block's only Apply calls: Target (a read) and ONE Write, of RenderScale", calls)

# ================================================================ E absent, and an older one
L2, errs2 = boot_world(pre=GAMEPRE)
check(not errs2, "E0. the world loads without it", "; ".join(errs2)[:300])
L2.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
d = last(L2)
check(d.get("i") == 0 and "on" not in d and d.get("fps") == 52, "E1. not installed: i 0 (the app hides the block)", d)
n0 = nsent(L2)
padtab(L2, 39, 38, 0, 29, 1)
padtab(L2, 39, 38, 0, 30, *preset(45, 60))
whys = [(x.get("a") or {}).get("why") for x in fsg_docs(L2, n0)]
check(whys and all(w == "missing" for w in whys) and len(whys) == 2, "E2. every command: missing", whys)
L3, errs3 = boot_world(pre=GAMEPRE + FSG + 'ForeverSmartGraphics.Apply = nil')
L3.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
padtab(L3, 39, 38, 0, 29, 1)
L3.execute('RSCALE = "0.5"')
padtab(L3, 39, 38, 0, 29, 0)
check((last(L3).get("a") or {}).get("ok") is True and L3.eval('RSCALE') == "0.5" and "prs" not in last(L3),
      "E3. an older Smart Graphics without Apply: Off still taken, nothing more (no prs)", last(L3))
L5, errs5 = boot_world(pre=GAMEPRE + FSG + 'ForeverSmartGraphics.Smart.SetFloor = nil')
padtab(L5, 39, 38, 0, 30, *preset(45, 60))
check((last(L5).get("a") or {}).get("why") == "old", "E4. an older Smart Graphics without SetFloor: old", last(L5))

print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
if FAILS:
    for f in FAILS:
        print("  FAIL " + f)
    sys.exit(1)

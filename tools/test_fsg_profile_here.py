"""SMART GRAPHICS' PROFILE HERE AND THE MEASURE FILE'S SPOT (Hub hub94, feat/city-cpu), off-device: the REAL add-on files (tools/wowstub.py's
world) with test_fsg_menu.py's stub Forever Smart Graphics, its Location.ProfileFor / Profiles.Get / SetOverride / Assign shaped as
v1.1.0's (Location.lua:96-109, Profiles.lua): held > a place override (db.overrides[overrideKey], else [parentKey]) > the place kind's
(db.locations[key]) > default.

The owner's pick, 2026-12-02: "Yes, add it" - their Thor kept a very low render scale in Stormwind with smart mode off and Quality
picked: Forever Smart Graphics applied an old city profile of theirs.

    python -B tools/test_fsg_profile_here.py

  A THE TAG: Hub hub94 and its note (hub93's and hub91's kept)
  B THE DOCUMENT: ps / pn / pd - default; a place override (the map's, the zone's above it); the place kind's; held; unreadable = none
  C "USE THE DEFAULT HERE" (29 then 2): a place override set to Default through Profiles.SetOverride (the key the profile came from),
    the place kind's back to Default through Profiles.Assign(key, nil); the answer at once (op "default"); no profile deleted; smart mode
    untouched
  D REFUSALS: a fight ("combat"), a held profile ("held"), nothing to do ("default"), a measurement ("busy"), an older Smart Graphics
    ("old"); nothing changed by any
  E THE MEASURE DOCUMENT: pk = the place kind (Location's key), sp = the place (its overrideKey)
  F NO TRACE: no SetCVar / binding / macro call, no Profiles.Delete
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


# test_fsg_menu.py's game and Smart Graphics stubs (read, not imported: that file runs its own checks at import)
_MENU = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "test_fsg_menu.py"), encoding="utf-8").read()
GAMEPRE = re.search(r"GAMEPRE = r'''(.*?)'''", _MENU, re.S).group(1)
FSG = re.search(r"FSG = r'''(.*?)'''", _MENU, re.S).group(1)

# v1.1.0's shapes on top of the stub
V110 = r'''
local ns = ForeverSmartGraphics
local db = ns.db
db.overrides, db.locations = {}, {}
db.profiles.p9 = { id = "p9", name = "City low", values = { RenderScale = 0.4 } }
PLACE.parentKey = "map:1429"
ns.Location.ProfileFor = function(loc, assigned)
    loc = loc or PLACE
    if not assigned and db.held then return db.held, "held" end
    local o = db.overrides[loc.overrideKey]
    if not (o and db.profiles[o.profile]) and loc.parentKey then o = db.overrides[loc.parentKey] end
    if o and db.profiles[o.profile] then return o.profile, "place" end
    local id = db.locations[loc.key]
    if id and db.profiles[id] then return id, "type" end
    return "default", "default"
end
ns.Profiles.Get = function(id) return db.profiles[id] end
CALLS = {}
ns.Profiles.SetOverride = function(key, name, id)
    CALLS[#CALLS + 1] = "SetOverride " .. key .. " " .. name .. " " .. id
    if not (key:find("^map:%d+$") or key:find("^instance:%d+$")) or not db.profiles[id] then return false end
    db.overrides[key] = { profile = id, name = name }; return true
end
ns.Profiles.Assign = function(key, id)
    CALLS[#CALLS + 1] = "Assign " .. key .. " " .. tostring(id)
    if id ~= nil and not db.profiles[id] then return false end
    db.locations[key] = id ~= "default" and id or nil; return true
end
local del = ns.Profiles.Delete
ns.Profiles.Delete = function(id) CALLS[#CALLS + 1] = "Delete " .. tostring(id); return del(id) end
_G.__writes = 0
local function count() __writes = __writes + 1 end
SetCVar = count; SetBinding = count; SetBindingClick = count; SaveBindings = count; CreateMacro = count; EditMacro = count
'''


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.3' % c)


def last(L, start=0, typ="fsg"):
    d = docs(L, start, typ)
    return d[-1] if d else {}


def calls(L):
    return list(L.eval('CALLS').values())


def fresh_doc(L):
    n0 = nsent(L)
    L.execute('WowCompanion.snapshot("heartbeat")')
    return last(L, n0)


# ================================================================ A the tag
HUB = open(os.path.join(ADDONS, "WowCompanionHub", "Hub.lua"), encoding="utf-8").read()
check(re.search(r'local HV = "hub94"', HUB) is not None and "hub94 SMART GRAPHICS' PROFILE HERE" in HUB
      and "hub93 THE ADD-ON COST READOUT" in HUB and "hub91 THE OPEN WORLD / CITY PRESETS" in HUB, "A1. Hub hub94 and its note (hub93's, hub91's kept)")

L, errs = boot_world(pre=GAMEPRE + FSG + V110)
check(not errs, "A2. the world loads", "; ".join(errs)[:300])
L.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')

# ================================================================ B the document
d = fresh_doc(L)
check(d.get("ps") == "default" and d.get("pd") == 1 and d.get("pn") == "Default" and d.get("v") == "hub94", "B1. Default here", d)
L.execute('PLACE = { key = "city", overrideKey = "map:84", parentKey = "map:1429", name = "Stormwind City", mapID = 84 }'
          '; ForeverSmartGraphicsDB.overrides["map:84"] = { profile = "p9", name = "Stormwind City" }')
d = fresh_doc(L)
check(d.get("ps") == "place" and d.get("pd") == 0 and d.get("pn") == "City low", "B2. a place override: its name", d)
n0 = nsent(L)
L.execute('tick(2)')
check(len(docs(L, n0, "fsg")) == 0, "B3. no change, no document of its own (the change key holds)", docs(L, n0, "fsg"))
L.execute('ForeverSmartGraphicsDB.overrides["map:84"] = nil; ForeverSmartGraphicsDB.overrides["map:1429"] = { profile = "p9", name = "Elwynn" }')
d = fresh_doc(L)
check(d.get("ps") == "place" and d.get("pn") == "City low", "B4. the zone's override above it", d)
L.execute('ForeverSmartGraphicsDB.overrides = {}; ForeverSmartGraphicsDB.locations.city = "p7"')
n0 = nsent(L)
L.execute('NOW = NOW + 3; tick(2)')
d = last(L, n0)
check(d.get("ps") == "type" and d.get("pn") == "Raid night" and d.get("pd") == 0, "B5. the place kind's profile; a source change sends at once", d)
L.execute('ForeverSmartGraphicsDB.held = "p9"')
d = fresh_doc(L)
check(d.get("ps") == "held" and d.get("pn") == "City low", "B6. a held profile says held", d)
L.execute('ForeverSmartGraphicsDB.held = nil; ForeverSmartGraphics.Location.ProfileFor = function() error("boom") end')
d = fresh_doc(L)
check(d.get("i") == 1 and "ps" not in d and "pn" not in d and "pd" not in d, "B7. a throwing ProfileFor: none of it, the rest as before", d)

# ================================================================ C use the default here
L2, errs2 = boot_world(pre=GAMEPRE + FSG + V110)
check(not errs2, "C0. a fresh world loads", "; ".join(errs2)[:300])
L2.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)'
           '; PLACE = { key = "city", overrideKey = "map:84", parentKey = "map:1429", name = "Stormwind City", mapID = 84 }'
           '; ForeverSmartGraphicsDB.overrides["map:84"] = { profile = "p9", name = "Stormwind City" }'
           '; ForeverSmartGraphicsDB.smart.enabled = false')
n0 = nsent(L2)
padtab(L2, 39, 38, 0, 29, 2)
d = last(L2, n0)
a = d.get("a") or {}
check(calls(L2) == ["SetOverride map:84 Stormwind City default"], "C1. a place override: Profiles.SetOverride(its key, its name, Default)", calls(L2))
check(a.get("op") == "default" and a.get("ok") is True and d.get("ps") == "place" and d.get("pd") == 1,
      "C2. the answer at once; the place now uses Default", d)
check(L2.eval('ForeverSmartGraphicsDB.profiles.p9 ~= nil') and L2.eval('ForeverSmartGraphicsDB.smart.enabled') is False,
      "C3. the profile kept; smart mode untouched (not read as Off / On)")
# the zone's override above it: that key
L2.execute('ForeverSmartGraphicsDB.overrides = { ["map:1429"] = { profile = "p9", name = "Elwynn" } }; CALLS = {}')
padtab(L2, 39, 38, 0, 29, 2)
check(calls(L2) == ["SetOverride map:1429 Elwynn default"], "C4. the override came from the zone above: that key", calls(L2))
# the place kind's
L2.execute('ForeverSmartGraphicsDB.overrides = {}; ForeverSmartGraphicsDB.locations.city = "p9"; CALLS = {}')
n0 = nsent(L2)
padtab(L2, 39, 38, 0, 29, 2)
d = last(L2, n0)
check(calls(L2) == ["Assign city nil"] and L2.eval('ForeverSmartGraphicsDB.locations.city') is None and d.get("ps") == "default"
      and (d.get("a") or {}).get("ok") is True, "C5. the place kind's: Profiles.Assign(key, nil), Default again", (calls(L2), d))
check(L2.eval('ForeverSmartGraphicsDB.profiles.p9 ~= nil'), "C6. still no profile deleted")

# ================================================================ D refusals
def refused(L, why, what):
    L.execute('CALLS = {}')
    n0 = nsent(L)
    padtab(L, 39, 38, 0, 29, 2)
    a = last(L, n0).get("a") or {}
    check(a.get("op") == "default" and a.get("ok") is False and a.get("why") == why and calls(L) == [], what, (a, calls(L)))


L2.execute('ForeverSmartGraphicsDB.locations.city = "p9"; COMBAT = true')
refused(L2, "combat", "D1. in a fight: refused, nothing called")
L2.execute('COMBAT = false; ForeverSmartGraphicsDB.held = "p7"')
refused(L2, "held", "D2. a held profile (the macros'): refused")
L2.execute('ForeverSmartGraphicsDB.held = nil; ForeverSmartGraphicsDB.locations.city = nil')
refused(L2, "default", "D3. Default already: nothing to do")
L2.execute('ForeverSmartGraphicsDB.locations.city = "p9"; WowCompanion.fsg.M = { pk = "city", place = "map:84", fg = 0, rows = {}, gen = 99 }')
refused(L2, "busy", "D4. while measuring: busy")
L2.execute('WowCompanion.fsg.M = nil; ForeverSmartGraphics.Profiles.Assign = nil')
refused(L2, "old", "D5. an older Smart Graphics without Assign: old")
check(L2.eval('ForeverSmartGraphicsDB.locations.city') == "p9", "D6. nothing changed by a refusal")

# ================================================================ E the measure document's place and spot
n0 = nsent(L2)
L2.execute('WowCompanion.fsg.M = { pk = "city", place = "map:84", fg = 1, rows = { { s = 100, med = 20, p10 = 18, n = 20 } }, gen = 100 }'
           '; WowCompanion.fsg.measureEnd(false, "stopped")')
m = last(L2, n0, "fsgm")
check(m.get("pk") == "city" and m.get("sp") == "map:84" and m.get("fg") == 1, "E1. pk = the place kind, sp = the place", m)
check("pk = loc.key, place = loc.overrideKey" in HUB and "sp = M.place" in HUB, "E2. the measurement keeps both from Location.Current")

# ================================================================ F no trace
blk = HUB.split("-- hub94 SMART GRAPHICS' PROFILE HERE (feat/city-cpu", 1)[-1].split("-- the document now", 1)[0]
blk2 = HUB.split('-- "Use the default here" (the app\'s press only', 1)[-1].split("-- THE PLACE'S PRESET (hub91)", 1)[0]
check("function FS.profileHere" in blk and "function FS.defaultHere" in blk2
      and not re.search(r"SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro|\.Delete", blk + blk2), "F1. the blocks write no CVar, binding, macro; delete nothing")
check(L.eval('__writes') == 0 and L2.eval('__writes') == 0, "F2. no SetCVar / binding / macro call at run time")

print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
sys.exit(1 if FAILS else 0)

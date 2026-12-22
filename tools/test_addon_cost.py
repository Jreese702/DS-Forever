"""hub93 THE ADD-ON COST READOUT (WowCompanionHub/Hub.lua, feat/city-cpu), off-device: the REAL Hub.lua (the world files) under
tools/wowstub.py.

The owner, 2026-12-02: the Thor runs Stormwind at about 20 fps, the game's main thread at 86 % of the prime core; "Are we able to move
our addons off the main core?" (no: the game runs add-on Lua on that thread), then "Sure" to a readout of our add-ons' cost.

  A  the tag: Hub hub94 now (feat/city-cpu), hub93's note and hub92's kept
  B  the profiler absent (no C_AddOnProfiler, no Enum.AddOnProfilerMetric): ONE { type = "acost", na = 1 } per login, then nothing
  C  the profiler present: one document per tick - WowCompanion* by name, Polestar* / Spoken* / QuestieDB* / Manners* summed by family,
     the rest in oth, tot = GetOverallMetric, fr = GetApplicationMetric, every cost in integer microseconds; only loaded add-ons counted
  D  fallbacks: no GetOverallMetric -> tot = the sum; no GetApplicationMetric -> fr = 1000 / GetFramerate
  E  pcall failure: a throwing GetAddOnMetric for one add-on skips that one; a throwing GetOverallMetric / IsEnabled never throws out;
     IsEnabled false = the profiler off (na); a non-number (nil, NaN, a string) is never sent
  F  nothing of the game's written: no SetCVar (scriptProfile), no binding, no macro, no push of its own (it rides the next flush);
     and the block's source has no SetCVar / SetBinding / CreateMacro / EditMacro / C_CVar.SetCVar
Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot_world      # noqa: E402

FAILS = []
HV_NOW = "hub102"          # the Hub's tag now (hub93 made this block; feat/city-cpu's hub94 the Smart Graphics profile notice)


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


HUB = open(os.path.join(ADDONS, "WowCompanionHub", "Hub.lua"), encoding="utf-8").read()
check(re.search(r'local HV = "hub102"', HUB) is not None and "hub93 THE ADD-ON COST READOUT" in HUB and "hub92 POLESTAR" in HUB,
      "A. the tag: Hub hub94, hub93's note and hub92's kept")
BLOCK = HUB.split("-- hub93 THE ADD-ON COST READOUT (feat/city-cpu; the owner", 1)[-1]
check("function AC.tick()" in BLOCK and not re.search(r"SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro|WC\.push|WC\.flush", BLOCK),
      "F. the block writes no CVar, binding or macro and pushes nothing of its own")

L, errs = boot_world(strict=False)
check(not errs, "the world loads (%s)" % "; ".join(errs)[:200])

L.execute('''_G.__writes = 0
    local function count() __writes = __writes + 1 end
    _G.SetCVar = count; _G.SetBinding = count; _G.SetBindingClick = count; _G.SaveBindings = count
    _G.CreateMacro = count; _G.EditMacro = count
    C_CVar = C_CVar or {}; C_CVar.SetCVar = count
    _G.__pushes = 0
    local p, pt = WowCompanion.push, WowCompanion.pushThrottled
    WowCompanion.push = function(...) __pushes = __pushes + 1; if p then return p(...) end end
    WowCompanion.pushThrottled = function(...) __pushes = __pushes + 1; if pt then return pt(...) end end
    _G.C_AddOnProfiler = nil
    if type(rawget(_G, "Enum")) == "table" then Enum.AddOnProfilerMetric = nil end''')


def sends(lua):
    return L.eval('''(function() local out = {}; local s = WowCompanion.send; WowCompanion.send = function(x) out[#out + 1] = x end
        local ok, e = pcall(function() %s end); WowCompanion.send = s; if not ok then out[#out + 1] = "ERR " .. tostring(e) end
        return out end)()''' % lua)


def acosts(out):
    docs = []
    for i in range(1, len(out) + 1):
        s = out[i]
        if isinstance(s, str) and s.startswith("ERR "):
            docs.append({"ERR": s})
            continue
        try:
            d = json.loads(s)
        except Exception:      # noqa: BLE001
            continue
        if d.get("type") == "acost":
            docs.append(d)
    return docs


check(L.eval('type(WowCompanion.hub.acost) == "table" and type(WowCompanion.hub.acost.tick) == "function"'), "the block loaded (hub.acost)")

# B: no profiler
b1 = acosts(sends('WowCompanion.hub.acost.tick()'))
check(len(b1) == 1 and b1[0].get("na") == 1 and b1[0].get("v") == HV_NOW, "B. no profiler: one na document (%s)" % b1)
b2 = acosts(sends('WowCompanion.hub.acost.tick(); WowCompanion.hub.acost.tick()'))
check(len(b2) == 0, "B. then nothing on later ticks (%d)" % len(b2))
L.execute('Enum = rawget(_G, "Enum") or {}; Enum.AddOnProfilerMetric = { SessionAverageTime = 0, RecentAverageTime = 1, PeakTime = 4 }')
b3 = acosts(sends('WowCompanion.hub.acost.tick()'))
check(len(b3) == 0, "B. the Enum alone (no C_AddOnProfiler): still nothing (%d)" % len(b3))

# C: the profiler present
L.execute('''
    ADDONS_LIST = { "WowCompanion", "WowCompanionHub", "WowCompanionSpells", "Polestar", "Polestar_Nav", "Spoken", "Spoken_Quests",
                    "QuestieDB", "Manners", "Details", "WeakAuras", "NotLoaded" }
    LOADED = {}; for _, n in ipairs(ADDONS_LIST) do LOADED[n] = n ~= "NotLoaded" end
    C_AddOns = rawget(_G, "C_AddOns") or {}
    C_AddOns.GetNumAddOns = function() return #ADDONS_LIST end
    C_AddOns.GetAddOnInfo = function(i) return ADDONS_LIST[i], ADDONS_LIST[i], "", true, "INSECURE" end
    C_AddOns.IsAddOnLoaded = function(n) return LOADED[n] == true end
    COST = { WowCompanion = 0.55, WowCompanionHub = 0.62, WowCompanionSpells = 0.1234, Polestar = 0.3, Polestar_Nav = 0.1, Spoken = 0.05,
             Spoken_Quests = 0.05, QuestieDB = 0.02, Manners = 0.03, Details = 0.4, WeakAuras = 0.29, NotLoaded = 9 }
    METRICS = {}
    PROF_ON = true
    C_AddOnProfiler = {
        IsEnabled = function() return PROF_ON end,
        GetAddOnMetric = function(n, m) METRICS[#METRICS + 1] = m; return COST[n] end,
        GetOverallMetric = function(m) return 2.75 end,
        GetApplicationMetric = function(m) return 48.7 end,
    }''')
c = acosts(sends('WowCompanion.hub.acost.tick()'))
d = c[0] if c else {}
check(len(c) == 1 and d.get("v") == HV_NOW and "na" not in d, "C. one document per tick (%d)" % len(c))
a = d.get("a") or {}
check(a == {"WowCompanion": 550, "WowCompanionHub": 620, "WowCompanionSpells": 123, "Polestar": 400, "Spoken": 100, "QuestieDB": 20,
            "Manners": 30}, "C. ours by name, the families summed, microseconds: %s" % a)
check(d.get("oth") == 690, "C. the others summed (Details + WeakAuras; NotLoaded never counted): %s" % d.get("oth"))
check(d.get("tot") == 2750 and d.get("fr") == 48700 and d.get("n") == 11, "C. tot / fr / n: %s %s %s" % (d.get("tot"), d.get("fr"), d.get("n")))
check(L.eval('(function() for _, m in ipairs(METRICS) do if m ~= 1 then return false end end; return #METRICS > 0 end)()'),
      "C. every read asks RecentAverageTime")

# D: fallbacks
L.execute('C_AddOnProfiler.GetOverallMetric = nil; C_AddOnProfiler.GetApplicationMetric = nil; GetFramerate = function() return 20 end')
dd = acosts(sends('WowCompanion.hub.acost.tick()'))
dd = dd[0] if dd else {}
check(dd.get("tot") == 2533 and dd.get("fr") == 50000, "D. tot = the sum, fr = 1000 / GetFramerate: %s %s" % (dd.get("tot"), dd.get("fr")))

# E: failures
L.execute('''C_AddOnProfiler.GetAddOnMetric = function(n, m) if n == "Details" then error("nope") end
        if n == "WeakAuras" then return 0/0 end; if n == "Manners" then return "0.5" end; return COST[n] end
    C_AddOnProfiler.GetOverallMetric = function() error("boom") end
    C_AddOnProfiler.GetApplicationMetric = function() return nil end
    GetFramerate = function() error("no") end''')
e = acosts(sends('WowCompanion.hub.acost.tick()'))
ed = e[0] if e else {}
check(len(e) == 1 and "ERR" not in ed, "E. throwing / odd reads never throw out (%s)" % e)
check(ed.get("oth") == 0 and "Manners" not in (ed.get("a") or {}) and "fr" not in ed,
      "E. the throwing, NaN and string values skipped, no frame time: oth %s, a %s" % (ed.get("oth"), ed.get("a")))
check(ed.get("tot") == 1813, "E. a throwing GetOverallMetric: tot = the sum of the good ones (%s)" % ed.get("tot"))
L.execute('C_AddOnProfiler.IsEnabled = function() error("x") end')
e2 = acosts(sends('WowCompanion.hub.acost.tick()'))
check(len(e2) == 0, "E. a throwing IsEnabled = off; the na already sent this login, so nothing (%s)" % e2)
L.execute('C_AddOnProfiler.IsEnabled = function() return false end')
e3 = acosts(sends('WowCompanion.hub.acost.tick()'))
check(len(e3) == 0, "E. IsEnabled false = off: nothing (%s)" % e3)
L.execute('C_AddOnProfiler.IsEnabled = nil; C_AddOns.GetNumAddOns = function() error("n") end')
e4 = acosts(sends('WowCompanion.hub.acost.tick()'))
check(len(e4) == 1 and e4[0].get("n") == 0 and e4[0].get("a") == [] and e4[0].get("oth") == 0,
      "E. no IsEnabled = on; a throwing add-on count: an empty document, not an error (%s)" % e4)

# the ticker: 10 s, pcall'd
check(L.eval('(function() for _, t in ipairs(TICKERS) do if t.s == 10 then return true end end; return false end)()'),
      "the 10 s ticker is set")

check(L.eval('__writes') == 0, "F. nothing of the game's written (CVars, bindings, macros): %s" % L.eval('__writes'))
check(L.eval('__pushes') == 0, "F. no push of its own: %s" % L.eval('__pushes'))

print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

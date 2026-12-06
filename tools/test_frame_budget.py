"""fb1 THE ADD-ON FRAME BUDGET (fix/addon-frame-budget; the user, 2026-12-03: "I want a REALLY hard look at stutters in general. its my
number one personal problem right now and I want it fixed"), off-device: EVERY add-on file of the set, in .toc order, under
tools/wowstub.py (boot_world: the real Safety / Sink / Core, the riders, the rooms), C_Log captured as the log's lines.

debugprofilestop is virtual in the stub, so this COUNTS work per game frame instead of timing it: each C_Timer.After(0) generation is
one frame (NOW moves 1/30 s a frame); counted per frame are the heavy collects (WC.collect*), the snapshot riders run, the documents
sent (and their bytes), the tables the encoder walks (a hook in the in-memory copy of Safety.lua's encFast), and collectgarbage("count")
growth (the collector stopped while measuring).

  A  the encoder: WC.encode's output byte for byte what the original encoder (Safety.lua at the base, int/1576) writes, on fixtures
     (escapes, Cyrillic, nested, empty, big numbers); WC.encodeWith(t, pre) == WC.encode(t) for every split of the fields
  B  one 15 s heartbeat: the staged chain, then its riders ONE PER FRAME (Sink.lua WC.runRiders); at most one heavy collect or rider per
     frame; the equipment collected once (the bags take it); the bar / equipment / bags / player / map tables each encoded once
  C  one zone change (a new uiMap): the same staged chain with reason "zone" (no unsplit snapshot in the ticker's frame), no position
     sent before the new map's document, the riders one per frame
  D  one loot (BAG_UPDATE_DELAYED + PLAYER_MONEY): at most one heavy collect per frame
  E  10 s of the player's power updates (UNIT_POWER_UPDATE / UNIT_POWER_FREQUENT at 20 Hz): no heavy collect at all
  F  one MODIFIER_STATE_CHANGED (LB, the game's Ctrl): at most one heavy collect
  G  20 UNIT_SPELLCAST_START from nameplate units: none reaches Hub's cast frame (RegisterUnitEvent: target-related units only)
  H  Polestar: no walk of _G on the 5 s look; the frames known as they are made
  I  a rider that throws never stops the others; a fight that starts mid-drain drops the heartbeat's riders and owes the heartbeat
Prints the worst single frame per scenario (the numbers the report quotes). Needs lupa. Exit code 1 on any failure."""
import json
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub as ws  # noqa: E402

FAILS = []


def check(ok, what, got=None):
    print(("PASS " if ok else "FAIL ") + what + ("" if ok or got is None else "  -> %s" % (got,)))
    if not ok:
        FAILS.append(what)


ADDON_DIRS = ["WowCompanion", "WowCompanionCalendar", "WowCompanionCharacter", "WowCompanionGroupFinder", "WowCompanionHub",
              "WowCompanionInteract", "WowCompanionProfessions", "WowCompanionPvp", "WowCompanionQuests", "WowCompanionSocial",
              "WowCompanionSpells"]
ADDONS = os.environ.get("FB_ADDONS") or ws.ADDONS        # FB_ADDONS: another copy of the set (the base's, for the before numbers)
ORDER = []
for addon in ADDON_DIRS:
    for ln in open(os.path.join(ADDONS, addon, addon + ".toc"), encoding="utf-8").read().splitlines():
        ln = ln.strip()
        if ln.endswith(".lua"):
            k = "fb:" + addon + "/" + ln
            ws.F[k] = os.path.join(ADDONS, addon, ln)
            ws.SRC[k] = open(ws.F[k], encoding="utf-8").read()
            ws.ADDON_OF[k] = addon
            ORDER.append(k)

# the encoder's walk counted: every TABLE encFast is handed (by identity), in the in-memory copy only
SAFETY = "fb:WowCompanion/Safety.lua"
HOOK_AT = "encFast = function(v)\n    local t = type(v)\n"
src = ws.SRC[SAFETY].replace("\r\n", "\n")
assert HOOK_AT in src, "Safety.lua's encFast moved: update the hook"
ws.SRC[SAFETY] = src.replace(HOOK_AT, HOOK_AT + "    if t == \"table\" and ENC_SEEN then ENC_SEEN(v) end\n", 1)

PRE = r'''
LOG = {}
C_Log = { LogMessage = function(s) LOG[#LOG + 1] = s; return true end }
-- RegisterUnitEvent with its units honoured (the game delivers a unit event only for the units asked)
UNITF = setmetatable({}, { __mode = "k" })
function Frame:RegisterUnitEvent(e, ...)
    local u = { ... }
    UNITF[self] = UNITF[self] or {}
    if #u > 0 then local s = {}; for _, x in ipairs(u) do s[x] = true end; UNITF[self][e] = s else UNITF[self][e] = nil end
    EVT[e] = EVT[e] or {}
    for _, f in ipairs(EVT[e]) do if f == self then return true end end
    table.insert(EVT[e], self)
    return true
end
local rawReg = Frame.RegisterEvent
function Frame:RegisterEvent(e)
    if UNITF[self] then UNITF[self][e] = nil end
    EVT[e] = EVT[e] or {}
    for _, f in ipairs(EVT[e]) do if f == self then return true end end
    return rawReg(self, e)
end
function Frame:UnregisterEvent(e)
    local l = EVT[e]; if not l then return end
    for i = #l, 1, -1 do if l[i] == self then table.remove(l, i) end end
end
DELIVERED = {}
function fire(e, ...)
    local a1 = ...
    for _, f in ipairs(EVT[e] or {}) do
        local uf = UNITF[f] and UNITF[f][e]
        if not uf or uf[a1] then
            local fn = f.scripts.OnEvent
            if fn then
                DELIVERED[f] = (DELIVERED[f] or 0) + 1
                local ok, err = pcall(fn, f, e, ...); if not ok then ERRS[#ERRS + 1] = e .. ": " .. tostring(err) end
            end
        end
    end
end
-- the global walks counted (Polestar's old 5 s look walked _G with pairs)
GWALKS = 0
function Frame:SetAlpha(a) rawset(self, "_alpha", a) end
function Frame:GetAlpha() local a = rawget(self, "_alpha"); if a == nil then return 1 end; return a end
local rawPairs = pairs
function pairs(t) if rawequal(t, _G) then GWALKS = GWALKS + 1 end; return rawPairs(t) end
'''
LOGIN = ('for _, a in ipairs({ "WowCompanion", "WowCompanionCalendar", "WowCompanionCharacter", "WowCompanionGroupFinder", '
         '"WowCompanionHub", "WowCompanionInteract", "WowCompanionProfessions", "WowCompanionPvp", "WowCompanionQuests", '
         '"WowCompanionSocial", "WowCompanionSpells" }) do fire("ADDON_LOADED", a) end; '
         'fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 20)')

L, errs = ws.boot_world(files=tuple(ORDER), pre=PRE, strict=False, login=LOGIN, expose=False)
check(not errs, "every add-on file loads under the stub (%s)" % "; ".join(errs)[:300])

# ---------------------------------------------------------------- the meters
L.execute(r'''
WC = WowCompanion
FB_FR = nil                                     -- the frame being measured (nil = not measuring)
local function cur() return rawget(_G, "FB_FR") end     -- (rawget: the stub answers every missing global)
FB_HEAVY = {}
FB_DEPTH = 0
for _, n in ipairs({ "collectActionBar", "collectEquipped", "collectBags", "collectMap", "collectQuests", "collectPadMap",
                     "collectSpells", "collectCalendar", "collectProfessions", "collectProf", "collectRecipes", "collectSocial",
                     "collectGf", "collectGfCatalogue", "collectTalents", "collectPvpRank", "collectPvpHonor" }) do
    local fn = WC[n]
    if type(fn) == "function" then
        FB_HEAVY[n] = true
        WC[n] = function(...)
            local f = cur()
            if f and FB_DEPTH == 0 then f.heavy[#f.heavy + 1] = n end    -- a collect inside another (the bags' equipment) is that one's
            FB_DEPTH = FB_DEPTH + 1
            local r = { pcall(fn, ...) }
            FB_DEPTH = FB_DEPTH - 1
            if not r[1] then error(r[2], 0) end
            if f and type(r[2]) == "table" then FB_TRACK[r[2]] = n end
            return unpack(r, 2, table.maxn(r))
        end
    end
end
FB_TRACK = setmetatable({}, { __mode = "k" })    -- the collected tables: how often each is walked by the encoder
FB_ENCN = setmetatable({}, { __mode = "k" })
function ENC_SEEN(t)
    local f = cur()
    if not f then return end
    f.enc = f.enc + 1
    if FB_TRACK[t] then FB_ENCN[t] = (FB_ENCN[t] or 0) + 1 end
end
-- the riders, each counted (wrapped in place: Sink.lua's list keeps the record)
for _, r in ipairs(WC.riders or {}) do
    local fn = r.fn
    -- a rider WORKED when it collected or sent something (most answer an event's snapshot with nothing); its collects are its own
    r.fn = function(reason)
        local f = cur()
        if not f then return fn(reason) end
        local h0, s0 = #f.heavy, f.sends
        FB_DEPTH = FB_DEPTH + 1
        local ok, e = pcall(fn, reason)
        FB_DEPTH = FB_DEPTH - 1
        if f.sends > s0 or #f.heavy > h0 then f.riders[#f.riders + 1] = r.name end
        f.ran[#f.ran + 1] = r.name
        if not ok then error(e, 0) end
    end
end
local send = WC.send
WC.send = function(s)
    local f = cur()
    if f then
        f.sends = f.sends + 1; f.bytes = f.bytes + #s
        local t = s:match('^{[^{]-"type":"([^"]+)"') or s:match('"type":"([%w_]+)"')
        f.types[#f.types + 1] = t or "?"
        if t == "full" and s:find('"reason":"zone"', 1, true) then f.zone = (f.zone or 0) + 1 end
        if FB_DEPTH == 0 and not (t == "full" or t == "pos" or t == "beat") then f.loose = (f.loose or 0) + 1 end
    end
    return send(s)
end
FB_FRAMES = {}
function newFrame() FB_FR = { heavy = {}, riders = {}, ran = {}, sends = 0, bytes = 0, types = {}, enc = 0, kb = 0 }; FB_FRAMES[#FB_FRAMES + 1] = FB_FR end
-- one game frame: the timers due now, as they stood at its start (an After(0) made while it runs is the next frame's)
function oneFrame()
    newFrame()
    local due = {}
    for i = #TIMERS, 1, -1 do if TIMERS[i].at <= NOW then table.insert(due, 1, table.remove(TIMERS, i)) end end
    table.sort(due, function(a, b) return a.at < b.at end)
    local k0 = collectgarbage("count")
    for _, t in ipairs(due) do local ok, e = pcall(t.fn); if not ok then ERRS[#ERRS + 1] = "timer: " .. tostring(e) end end
    FB_FR.kb = collectgarbage("count") - k0
    FB_FR.due = #due
    NOW = NOW + 1 / 30
    return #due
end
-- runs [fn] inside a fresh first frame, then frames until [n] have passed
function scenario(fn, n)
    FB_FRAMES = {}
    FB_ENCN = setmetatable({}, { __mode = "k" })
    collectgarbage("collect"); collectgarbage("stop")
    newFrame()
    local k0 = collectgarbage("count")
    local ok, e = pcall(fn)
    if not ok then ERRS[#ERRS + 1] = "scenario: " .. tostring(e) end
    FB_FR.kb = collectgarbage("count") - k0
    for i = 1, n do oneFrame() end
    FB_FR = nil
    collectgarbage("restart")
end
-- the ticker of [s] seconds made by [file] (several add-ons have a 15 s or a 1 s ticker)
function tickerOf(s, file)
    for _, t in ipairs(TICKERS) do
        if t.s == s and (not file or debug.getinfo(t.fn, "S").short_src:find(file, 1, true)) then return t end
    end
end
''')


def frames():
    out = []
    for i in range(1, int(L.eval("#FB_FRAMES")) + 1):
        f = L.eval("FB_FRAMES[%d]" % i)
        out.append({"heavy": list(f.heavy.values()), "riders": list(f.riders.values()), "ran": list(f.ran.values()), "sends": f.sends,
                    "bytes": f.bytes, "types": list(f.types.values()), "enc": f.enc, "kb": f.kb, "zone": f.zone or 0})
    return out


def worst(fs, label):
    w = max(fs, key=lambda f: f["enc"] + 400 * len(f["heavy"]) + 400 * len(f["riders"])) if fs else None
    tot = {k: sum(f[k] for f in fs) for k in ("sends", "bytes", "enc")}
    print("  %-10s frames %3d | worst frame: %d heavy %s, %d riders %s, %d sends / %d B, %d tables encoded, %.0f KB allocated | total %d "
          "sends / %d B, %d tables encoded | max KB in a frame %.0f"
          % (label, len(fs), len(w["heavy"]), w["heavy"][:4], len(w["riders"]), w["riders"][:3], w["sends"], w["bytes"], w["enc"],
             w["kb"], tot["sends"], tot["bytes"], tot["enc"], max(f["kb"] for f in fs)))
    return w


def per_frame_ok(fs, limit=1):
    """the frames with more than [limit] units of heavy work: a rider that worked (its collects are its own), else a core collect (the
    map rides with the player in core3's third stage)"""
    bad = []
    for i, f in enumerate(fs):
        units = len(f["riders"]) if f["riders"] else len([h for h in f["heavy"] if h != "collectMap"])
        if units > limit:
            bad.append((i, f["heavy"], f["riders"]))
    return bad


# ================================================================ A. the encoder, byte for byte
BASE_SAFETY = subprocess.run(["git", "show", "807640673:companion/app/src/main/assets/companion/addons/WowCompanion/Safety.lua"],
                             cwd=ws.ROOT, capture_output=True).stdout.decode("utf-8")
if os.environ.get("FB_ADDONS"):
    print("(FB_ADDONS: measuring another copy of the set; its checks are informational)")
elif BASE_SAFETY:
    from lupa import lua51
    E = lua51.LuaRuntime(unpack_returned_tuples=True)
    E.execute("WowCompanion = {}; issecretvalue = function() return false end")
    for tag, s in (("OLD", BASE_SAFETY), ("NEW", open(ws.F[SAFETY], encoding="utf-8").read())):
        E.execute("WowCompanion = {}")
        E.eval("function(s) local f = assert(loadstring(s, '@Safety.lua')); f('WowCompanion') end")(s)
        E.execute("%s = WowCompanion" % tag)
    E.execute(r'''
    FIX = {
        { type = "full", reason = "heartbeat", v = "0.1.0", n = 12, big = 99999999999, neg = -3, f = 1.5, nan = 0/0, inf = math.huge },
        { a = 'quote " back \\ nl \n tab \t ctl \1 del \127', ru = "\208\144\208\157\208\129 \208\173", mix = { 1, "two", { x = true } } },
        { list = { { id = 1, n = "Alpha" }, { id = 2, n = "Beta", t = { "x", "y" } } }, empty = {}, nested = { deep = { deeper = { z = 0 } } } },
        { [1] = "arr", [2] = 2 }, {}, "plain", 42, true,
        { ["key \"q\""] = 1, ["k\n"] = 2, ["\208\144"] = 3 },
    }
    for i = 1, 60 do
        local t = { type = "doc" .. i, seq = i * 7, name = string.rep("n", i % 9) .. tostring(i), sub = {} }
        for j = 1, i % 7 do t.sub[j] = { j = j, s = (j % 2 == 0) and "e\"v\"n" or "odd", f = j / 3 } end
        FIX[#FIX + 1] = t
    end
    DIFF = {}
    for i, v in ipairs(FIX) do
        local a, b = OLD.encode(v), NEW.encode(v)
        if a ~= b then DIFF[#DIFF + 1] = i end
        -- twice: the key cache's second use too
        if NEW.encode(v) ~= a then DIFF[#DIFF + 1] = -i end
        if type(v) == "table" and v[1] == nil and next(v) ~= nil then
            local keys = {}
            for k in pairs(v) do keys[#keys + 1] = k end
            for m = 1, #keys do
                local pre = {}
                for q = 1, m do pre[keys[q]] = NEW.encode(v[keys[q]]) end
                if NEW.encodeWith(v, pre) ~= a then DIFF[#DIFF + 1] = 1000 + i end
                local parts = NEW.encodeParts(v)
                if NEW.encodeWith(v, parts) ~= a then DIFF[#DIFF + 1] = 2000 + i end
            end
        end
    end
    ''')
    diff = list(E.eval("DIFF").values())
    check(diff == [], "A. WC.encode / encodeWith / encodeParts write byte for byte what the base encoder writes (%d fixtures)"
          % int(E.eval("#FIX")), diff)
else:
    check(False, "A. the base Safety.lua could be read from git (807640673)")

# ================================================================ B. one heartbeat
W = L.eval("WC")
check(int(L.eval("#(WC.riders or {})")) >= 15, "the rooms ride the snapshot through WC.onSnapshot (%d riders)" % int(L.eval("#(WC.riders or {})")))
L.execute('COMBAT = false; runTimers(NOW + 30); TIMERS = {}; WC.heartOwed = false')
L.execute('scenario(function() tickerOf(15.0, "Core.lua").fn() end, 60)')
fb = frames()
print("MEASURED (per game frame; one C_Timer.After(0) generation = one frame):")
worst(fb, "heartbeat")
check(not per_frame_ok(fb), "B. heartbeat: at most one heavy collect or one rider per frame", per_frame_ok(fb)[:3])
check(len(fb[0]["heavy"]) == 0 and fb[0]["sends"] == 0, "B. heartbeat: nothing collected in the ticker's own frame", fb[0])
allheavy = [h for f in fb for h in f["heavy"]]
check(allheavy.count("collectEquipped") == 1, "B. heartbeat: the equipment collected once (the bags take it)", allheavy)
allriders = [r for f in fb for r in f["ran"]]
check(len(allriders) == int(L.eval("#(WC.riders or {})")) and len(set(allriders)) == len(allriders),
      "B. heartbeat: every rider ran once", allriders)
fulls = [t for f in fb for t in f["types"] if t == "full"]
check(len(fulls) >= 1, "B. heartbeat: the full document went out", fulls)
enc_twice = L.eval('(function() local out = {}; for t, n in pairs(FB_ENCN) do if n > 1 then out[#out + 1] = FB_TRACK[t] .. "x" .. n end end; '
                   'table.sort(out); return table.concat(out, " ") end)()')
core_twice = [x for x in enc_twice.split() if x.split("x")[0] in ("collectActionBar", "collectEquipped", "collectBags", "collectMap", "collectPadMap")]
check(core_twice == [], "B. heartbeat: the bar, equipment, bags, map and pad map tables each encoded once (%s)" % enc_twice, core_twice)
check(L.eval("WC.ridersPending and WC.ridersPending() or 0") == 0, "B. heartbeat: the rider queue drained")

# ================================================================ C. one zone change
L.execute(r'''
FB_ZMAP = 1429
WC.collectPos = function() return { mapID = FB_ZMAP, x = 0.5, y = 0.5, facing = 0 } end
local t = tickerOf(0.1, "Core.lua"); t.fn()               -- the current map seen once
runTimers(NOW + 30); TIMERS = {}
''')
L.execute('scenario(function() FB_ZMAP = 1453; tickerOf(0.1, "Core.lua").fn() end, 4); '
          'for i = 1, 2 do newFrame(); tickerOf(0.1, "Core.lua").fn() end; '                     # two position ticks while the chain runs
          'for i = 1, 60 do oneFrame() end; FB_FR = nil')
fz = frames()
worst(fz, "zone")
check(len(fz[0]["heavy"]) == 0, "C. zone: nothing collected in the ticker's frame (no unsplit snapshot)", fz[0]["heavy"])
check(not per_frame_ok(fz), "C. zone: at most one heavy collect or one rider per frame", per_frame_ok(fz)[:3])
types = [t for f in fz for t in f["types"]]
zfull = [i for i, t in enumerate(types) if t == "full"]
zpos = [i for i, t in enumerate(types) if t == "pos"]
check(zfull and (not zpos or zpos[0] > zfull[0]), "C. zone: no position before the new map's document", types[:12])
check(sum(f["zone"] for f in fz) == 1, "C. zone: the full document with reason zone went out, once", sum(f["zone"] for f in fz))
check(len([r for f in fz for r in f["ran"]]) == int(L.eval("#(WC.riders or {})")), "C. zone: every rider ran once")

# ================================================================ D. one loot
L.execute('runTimers(NOW + 30); TIMERS = {}')
L.execute('scenario(function() fire("BAG_UPDATE_DELAYED"); fire("PLAYER_MONEY") end, 30)')
fl = frames()
worst(fl, "loot")
check(not per_frame_ok(fl), "D. loot: at most one heavy collect per frame", per_frame_ok(fl)[:3])

# ================================================================ E. 10 s of power updates
L.execute('runTimers(NOW + 30); TIMERS = {}')
L.execute(r'''scenario(function() end, 0)
for i = 1, 200 do newFrame(); fire("UNIT_POWER_UPDATE", "player", "MANA"); fire("UNIT_POWER_FREQUENT", "player", "MANA"); oneFrame() end
FB_FR = nil''')
fp = frames()
worst(fp, "power")
check(sum(len(f["heavy"]) for f in fp) == 0, "E. power ticks: no heavy collect at all", [f["heavy"] for f in fp if f["heavy"]][:3])

# ================================================================ F. one MODIFIER_STATE_CHANGED
L.execute('runTimers(NOW + 30); TIMERS = {}')
L.execute('scenario(function() fire("MODIFIER_STATE_CHANGED", "LCTRL", 1) end, 20)')
fm = frames()
worst(fm, "modifier")
check(not per_frame_ok(fm), "F. a modifier press: at most one heavy collect per frame", per_frame_ok(fm)[:3])

# ================================================================ G. 20 nameplate casts
L.execute('runTimers(NOW + 30); TIMERS = {}; DELIVERED = setmetatable({}, { __mode = "k" })')
L.execute('scenario(function() for i = 1, 20 do fire("UNIT_SPELLCAST_START", "nameplate" .. i, "Cast-" .. i, 133) end end, 5)')
fc = frames()
worst(fc, "casts")
hubcast = L.eval('(function() local n = 0; for f, c in pairs(DELIVERED) do if UNITF[f] and UNITF[f].UNIT_SPELLCAST_START then n = n + c end end; return n end)()')
check(hubcast == 0, "G. nameplate casts: none delivered to a unit-filtered cast frame", hubcast)
check(sum(len(f["heavy"]) for f in fc) == 0, "G. nameplate casts: no heavy collect", [f["heavy"] for f in fc if f["heavy"]][:3])

if os.environ.get("FB_ADDONS"):
    sys.exit(0)

# ================================================================ H. Polestar: no walk of _G on a timer
L.execute('FB_PS1 = CreateFrame("Frame", "PolestarGuideFrame", UIParent); WC.hub.psSet(true)')
L.execute('GWALKS = 0; for i = 1, 4 do tickerOf(5, "Hub.lua").fn(); tickerOf(1, "Hub.lua").fn() end')
check(L.eval("GWALKS") == 0, "H. Polestar hidden: the 5 s and 1 s looks walk no _G", L.eval("GWALKS"))
L.execute('FB_PSL = CreateFrame("Frame", "PolestarSomethingLater", UIParent); FB_PSL:SetAlpha(1); tickerOf(5, "Hub.lua").fn()')
check(L.eval("FB_PSL:GetAlpha()") == 0, "H. a Polestar frame made later: known as it is made, hidden at the next 5 s look", L.eval("FB_PSL:GetAlpha()"))
L.execute('WC.hub.psSet(false)')

# ================================================================ I. the queue's rules
L.execute(r'''runTimers(NOW + 30); TIMERS = {}
FB_RAN = {}
WC.onSnapshot("fb-test-throw", function(r) FB_RAN[#FB_RAN + 1] = "throw"; error("boom") end)
WC.onSnapshot("fb-test-after", function(r) FB_RAN[#FB_RAN + 1] = "after:" .. r end)
WC.runRiders("heartbeat")
for i = 1, 40 do oneFrame() end; FB_FR = nil''')
ran = list(L.eval("FB_RAN").values())
check(ran == ["throw", "after:heartbeat"], "I. a rider that throws never stops the next one", ran)
L.execute(r'''FB_RAN = {}; WC.heartOwed = false
WC.runRiders("heartbeat"); oneFrame(); COMBAT = true
for i = 1, 40 do oneFrame() end; FB_FR = nil; COMBAT = false''')
check(L.eval("WC.heartOwed") is True and L.eval("WC.ridersPending()") == 0,
      "I. a fight mid-drain: the heartbeat's riders dropped, the heartbeat owed", (L.eval("WC.heartOwed"), L.eval("WC.ridersPending()")))
L.execute(r'''FB_RAN = {}
WC.runRiders("zone"); COMBAT = true
for i = 1, 40 do oneFrame() end; FB_FR = nil; COMBAT = false''')
check("after:zone" in list(L.eval("FB_RAN").values()), "I. a zone's riders run in a fight too (as before)", list(L.eval("FB_RAN").values()))

# ================================================================ J. a re-queue mid-drain (1601; the user, 2026-12-06: the Questie areas and the
# Polestar bubble 5-10 minutes late on 1600): riders queued again while a drain has emptied the queue's front all run, none keeps its mark
L.execute(r'''runTimers(NOW + 30); TIMERS = {}; COMBAT = false
FB_J = {}
for _, r in ipairs(WC.riders) do local f = r.fn; r.fn = function(why) FB_J[#FB_J + 1] = r.name .. "|" .. tostring(why); return f(why) end end
for round = 1, 6 do
    WC.runRiders("heartbeat")
    for i = 1, round * 3 do oneFrame() end
    WC.runRiders("PLAYER_REGEN_ENABLED", true)
    for i = 1, 3 do oneFrame() end
    WC.runRiders("zone")
end
for i = 1, 400 do oneFrame() end; FB_FR = nil
FB_STUCK = {}
for _, r in ipairs(WC.riders) do if r.queued ~= nil then FB_STUCK[#FB_STUCK + 1] = r.name end end
FB_LAST = {}
WC.runRiders("heartbeat"); for i = 1, 400 do oneFrame() end; FB_FR = nil
FB_MISS = {}
local seen = {}
for i = #FB_J - #WC.riders * 3, #FB_J do local e = FB_J[i]; if e then seen[e] = true end end
for _, r in ipairs(WC.riders) do if not seen[r.name .. "|heartbeat"] then FB_MISS[#FB_MISS + 1] = r.name end end''')
check(int(L.eval("#FB_STUCK")) == 0 and int(L.eval("WC.ridersPending()")) == 0,
      "J. riders queued again mid-drain: none left marked, nothing pending", list(L.eval("FB_STUCK").values()))
check(int(L.eval("#FB_MISS")) == 0, "J. after it, every rider runs on the next heartbeat", list(L.eval("FB_MISS").values()))

# no trace (wowstub's spies) and no stray errors
check(int(L.eval("#SPY")) == 0, "nothing of the game's written (no binding, macro, CVar, window call)", list(L.eval("SPY").values())[:5])
errs_rt = [e for e in L.eval("ERRS").values()]
print("  (stub-world errors, informational: %d) %s" % (len(errs_rt), errs_rt[:3]))
print("ALL PASS" if not FAILS else "%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

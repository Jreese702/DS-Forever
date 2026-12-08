"""Untracking the focused quest unfocuses it (WowCompanionQuests/Quests.lua q72), off-device: the REAL files under a stub game whose
quest log, tracker and super-track the test sets.

    python tools/test_untrack_unfocus.py

The user, 2026-11-30: "When untracking a quest it shiuld not remain focused." Checks: the app's unwatch (qpick + qact 1, the one path
of Home's X, the Map room, the Quests room) of the focused quest clears the game's focus before the answer, and the quests document
behind it says no focus; an unwatch of another quest leaves the focus; the game's own untrack (QUEST_WATCH_LIST_CHANGED with the
quest and added = false, and with no args) clears it too; a route pin of ours standing for the quest is cleared WITHOUT giving the
quest its super-track back; the player's own pin is never touched; a quest that left the log is not acted on. Needs lupa. Exit code 1
on any failure."""
import json
import os
import sys

from lupa import lua51 as lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
SAFETY = os.path.join(ADDONS, "WowCompanion", "Safety.lua")
TAPPAD = os.path.join(ADDONS, "WowCompanion", "TapPad.lua")
QUESTS = os.path.join(ADDONS, "WowCompanionQuests", "Quests.lua")
fails = 0


def check(ok, name, got=''):
    global fails
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if not ok:
        fails += 1


STUB = r'''
local STUBMT = {}
STUB = setmetatable({}, STUBMT)
STUBMT.__index = function() return STUB end
STUBMT.__call = function() return nil end
setmetatable(_G, { __index = function(_, k) return STUB end })

NOW = 1000
function GetTime() return NOW end
function GetTimePreciseSec() return NOW end
function debugprofilestop() return NOW * 1000 end
function GetServerTime() return 1700000000 end
function InCombatLockdown() return false end
function UnitAffectingCombat() return false end
function IsInGroup() return false end
function UnitLevel() return 20 end
function UnitName() return "Tester" end
function UnitClass() return "Druid", "DRUID" end
function GetProfessions() return nil end
function UnitQuestTrivialLevelRange() return 5 end
function GetPhysicalScreenSize() return 960, 540 end
function hooksecurefunc() end
function GetQuestLogQuestText() return nil end
function GetQuestLogSpecialItemInfo() return nil end
TIMERS = {}
C_Timer = { After = function(s, fn) TIMERS[#TIMERS + 1] = { at = NOW + s, fn = fn } end, NewTicker = function() return STUB end }
function runTimers(upto)
    local again = true
    while again do
        again = false
        for i, t in ipairs(TIMERS) do
            if t.at <= upto then table.remove(TIMERS, i); t.fn(); again = true; break end
        end
    end
end

local Frame = {}
Frame.__index = function(t, k)
    if Frame[k] then return Frame[k] end
    if type(k) == "string" and k:match("^[A-Z]") then return function() return nil end end
    return nil
end
function Frame:CreateTexture() return setmetatable({}, Frame) end
function Frame:CreateFontString() return setmetatable({}, Frame) end
function Frame:GetWidth() return 960 end
function Frame:GetHeight() return 540 end
function Frame:IsShown() return false end
function Frame:RegisterEvent(e) rawset(self, "ev_" .. e, true); return true end
function Frame:HookScript() end
function Frame:SetScript(k, fn) rawset(self, "on" .. k, fn) end
UIParent = setmetatable({}, Frame)
FRAMES = {}
function CreateFrame() local fr = setmetatable({}, Frame); FRAMES[#FRAMES + 1] = fr; return fr end
-- the game firing event [e] at every frame that registered it
function fire(e, ...)
    for _, fr in ipairs(FRAMES) do
        if rawget(fr, "ev_" .. e) and rawget(fr, "onOnEvent") then rawget(fr, "onOnEvent")(fr, e, ...) end
    end
end

-- LOG in log order; WATCH[id] = true while the tracker has it; FOCUS the super-tracked quest; ONPIN the game super-tracks a waypoint
LOG, WATCH, FOCUS, ONPIN = {}, {}, 0, false
local function idx(id) for i, q in ipairs(LOG) do if q.id == id then return i end end end
C_QuestLog = {
    GetNumQuestLogEntries = function() return #LOG end,
    GetInfo = function(i) local q = LOG[i]; if q then return { questID = q.id, title = q.title, isHeader = false, isHidden = false, level = 20 } end end,
    GetLogIndexForQuestID = function(id) return idx(id) end,
    -- WATCH[id]: true = a Manual watch (the player's own Track), a number = that QuestWatchType (0 = Automatic: the game's own)
    GetQuestWatchType = function(id) local w = WATCH[id]; if w == true then return 1 elseif type(w) == "number" then return w end end,
    -- the game's AddQuestWatch: the type given, else Automatic (q75: the bare call's watch is one the game takes back by itself)
    AddQuestWatch = function(id, t) WATCH[id] = (t == 1) and true or (t or 0) end,
    RemoveQuestWatch = function(id) WATCH[id] = nil end,
    GetQuestObjectives = function() return {} end,
    GetQuestsOnMap = function() return {} end,
}
C_SuperTrack = {
    GetSuperTrackedQuestID = function() return FOCUS end,
    SetSuperTrackedQuestID = function(id) FOCUS = id end,
    ClearAllSuperTracked = function() FOCUS = 0; ONPIN = false end,
    IsSuperTrackingUserWaypoint = function() return ONPIN end,
}
C_Map = { GetBestMapForUnit = function() return 1429 end }
Enum = { QuestWatchType = { Automatic = 0, Manual = 1 } }

SENT, SNAPS, CLEARS = {}, {}, {}
WowCompanion = { send = function(s) SENT[#SENT + 1] = s end, push = function() end,
                 emit = function(t) SENT[#SENT + 1] = WowCompanion.encode(t) end,
                 snapshotSoon = function(r) SNAPS[#SNAPS + 1] = r end }
-- Map.lua's route pin, as far as the quests add-on sees it: clear(restore) gives the quest its super-track back only when asked
WowCompanion.routeWp = { active = false }
function WowCompanion.routeWp.clear(restore, why)
    local R = WowCompanion.routeWp
    CLEARS[#CLEARS + 1] = { restore = restore, why = why, qid = R.qid }
    ONPIN = false
    if restore and R.qid then FOCUS = R.qid end
    R.active, R.qid = false, nil
end
'''


def setup():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(STUB)
    for path in (SAFETY, TAPPAD, QUESTS):
        src = open(path, encoding='utf-8').read()
        fn = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')(src, '@' + path)
        fn(os.path.basename(path))
    return L


def tap(L, row, col):
    L.eval('''function(row, col)
        local r = WowCompanion.pad.rows[row]
        local key = nil
        if r.ns then local t = WowCompanion.pad.ns[r.ns]; key = t and t.byCol[col] or nil end
        r.handler(key, col)
    end''')(row, col)


def docs(L, start=0):
    return [json.loads(L.eval('SENT[%d]' % i)) for i in range(start + 1, int(L.eval('#SENT')) + 1)]


def slots(L):
    doc = L.eval('(WowCompanion.collectQuests())')
    return {int(q.id): int(q.slot) for q in doc.list.values()}


def fresh(focus):
    L = setup()
    L.execute('LOG = { {id = 101, title = "A"}, {id = 102, title = "B"}, {id = 103, title = "C"} }; '
              'WATCH = { [101] = true, [102] = true, [103] = true }; FOCUS = %d; ONPIN = false' % focus)
    return L, slots(L)


def unwatch(L, s, qid):
    n0 = int(L.eval('#SENT'))
    tap(L, "qpick", s[qid]); tap(L, "qact", 1)
    return docs(L, n0)


def main():
    # 1. the app's untrack (Home's X, the Map room's X, the Quests room's X all send this pair) of the FOCUSED quest
    L, s = fresh(102)
    d = unwatch(L, s, 102)
    acks = [x for x in d if x.get('type') == 'questack']
    check(int(L.eval('FOCUS')) == 0, "the app's untrack of the focused quest clears the game's focus", L.eval('FOCUS'))
    check(len(acks) == 1 and acks[0]['op'] == 'unwatch' and acks[0]['ok'] and acks[0].get('unf') == 1,
          "the unwatch answer is ok and says unf = 1", acks)
    qd = [x for x in d if x.get('type') == 'quests']
    check(bool(qd) and qd[0]['q'].get('focus') is None and not any(q.get('focus') for q in qd[0]['q']['list']),
          "the quests document behind the answer has no focus", qd[0]['q'].get('focus') if qd else None)
    check('supertrack' in list(L.eval('SNAPS').values()), "the map snapshot (superTracked) is asked for at once", list(L.eval('SNAPS').values()))

    # 2. an untrack of ANOTHER quest leaves the focus alone
    L, s = fresh(102)
    d = unwatch(L, s, 103)
    acks = [x for x in d if x.get('type') == 'questack']
    check(int(L.eval('FOCUS')) == 102, "untracking another quest keeps the focus", L.eval('FOCUS'))
    check(len(acks) == 1 and acks[0]['ok'] and 'unf' not in acks[0], "its answer has no unf", acks)

    # 3. the game's own untrack (its tracker menu): QUEST_WATCH_LIST_CHANGED(questID, false)
    L, s = fresh(101)
    L.execute('WATCH[101] = nil; fire("QUEST_WATCH_LIST_CHANGED", 101, false)')
    check(int(L.eval('FOCUS')) == 0, "the game's own untrack of the focused quest clears the focus", L.eval('FOCUS'))
    L, s = fresh(101)
    L.execute('WATCH[103] = nil; fire("QUEST_WATCH_LIST_CHANGED", 103, false)')
    check(int(L.eval('FOCUS')) == 101, "the game's untrack of another quest keeps the focus", L.eval('FOCUS'))
    L, s = fresh(101)
    L.execute('fire("QUEST_WATCH_LIST_CHANGED", 102, true)')
    check(int(L.eval('FOCUS')) == 101, "a quest ADDED to the tracker keeps the focus", L.eval('FOCUS'))

    # 4. the event with no args (a build that names none): the focus the tracker had at the last look
    L, s = fresh(101)
    L.execute('WATCH[101] = nil; fire("QUEST_WATCH_LIST_CHANGED")')
    check(int(L.eval('FOCUS')) == 0, "no args: the focus that was tracked and is not now is cleared", L.eval('FOCUS'))
    # ... but a focus on a quest the tracker never had (A on an untracked quest focuses it) stays
    L, s = fresh(0)
    L.execute('WATCH[103] = nil; WowCompanion.collectQuests(); FOCUS = 103; WowCompanion.collectQuests(); fire("QUEST_WATCH_LIST_CHANGED")')
    check(int(L.eval('FOCUS')) == 103, "no args: a focus the tracker never had stays", L.eval('FOCUS'))

    # 5. a route pin of ours stands for the focused quest: it goes, and the quest's super-track is NOT given back
    L, s = fresh(0)
    L.execute('WowCompanion.routeWp.active = true; WowCompanion.routeWp.qid = 102; ONPIN = true; FOCUS = 0')
    d = unwatch(L, s, 102)
    clears = L.eval('CLEARS')
    c1 = clears[1] if clears is not None and len(clears) > 0 else None
    check(c1 is not None and c1.restore is False and c1.qid == 102, "the route's pin is cleared without restoring the quest",
          dict(c1) if c1 is not None else None)
    check(int(L.eval('FOCUS')) == 0, "the quest is not focused again after the pin", L.eval('FOCUS'))
    acks = [x for x in d if x.get('type') == 'questack']
    check(len(acks) == 1 and acks[0].get('unf') == 1, "its answer says unf = 1", acks)

    # 6. the player's OWN pin (a waypoint, not ours): never touched by an untrack
    L, s = fresh(0)
    L.execute('ONPIN = true; FOCUS = 0')
    unwatch(L, s, 102)
    check(L.eval('ONPIN') is True and int(L.eval('#CLEARS')) == 0, "the player's own pin stays", L.eval('ONPIN'))

    # 7. a quest that left the log (turned in) is not acted on
    L, s = fresh(102)
    L.execute('LOG = { {id = 101, title = "A"}, {id = 103, title = "C"} }; WATCH[102] = nil; fire("QUEST_WATCH_LIST_CHANGED", 102, false)')
    check(int(L.eval('FOCUS')) == 102, "a quest out of the log: nothing done (the game clears its own)", L.eval('FOCUS'))

    check('local QV = "q77"' in open(QUESTS, encoding='utf-8').read(), "Quests.lua says q73")

    print("ALL PASS" if fails == 0 else ("%d FAILED" % fails))
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()

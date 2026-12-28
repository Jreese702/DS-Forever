"""bags-trash1 / Quests q77 (the user, 2026-12-07: "when looking at a quest Item I want to be able to see what quest that its for (and that
quest needs to be color coded so I know if its a low level quest"): WC.questsForItem, off-device on the REAL Safety / TapPad / Quests files
under a stub game whose quest log, tooltip data and QuestieDB the test sets.

    python -B tools/test_bags_quest_items.py

Checks: an item an item objective of the log names (its own words) lists that quest, with the game's difficulty level (lv) and trivial
flag (tv); the quest whose tracker item it is (GetQuestLogSpecialItemInfo); the item's own tooltip quest-title line (the game's line kind,
matched to the log by title; a title out of the log kept with no level; no line kind = no read); QuestieDB when installed (the quest's item
objectives, the item's relatedQuests, startQuest); the quest an item begins (not in the log yet, not done: its title and level, st); nothing
known = an empty list; no tooltip read in a fight (and that answer not kept); the log read again only after a quest-log event; nothing
selected, nothing used. Needs lupa. Exit code 1 on any failure."""
import os
import sys

from lupa import lua51 as lupa                    # the game's Lua is 5.1 (loadstring, unpack)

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
FIGHT = false
function InCombatLockdown() return FIGHT end
function UnitAffectingCombat() return FIGHT end
function IsInGroup() return false end
function UnitLevel() return 12 end
function UnitName() return "Tester" end
function UnitClass() return "Shaman", "SHAMAN" end
function GetProfessions() return nil end
function UnitQuestTrivialLevelRange() return 5 end
function GetPhysicalScreenSize() return 960, 540 end
function hooksecurefunc() end
function GetQuestLogQuestText() return nil end
-- THE QUEST ITEMS, by LOG INDEX (the tracker's own reads, Blizzard_ObjectiveTrackerShared.lua 107 / 120):
-- SI[i] = { link, icon, charges, showWhenComplete }; SICD[i] = { start, duration, enable }
SI, SICD, SIREADS, USES = {}, {}, 0, 0
function GetQuestLogSpecialItemInfo(i) SIREADS = SIREADS + 1; local t = SI[i]; if t then return t[1], t[2], t[3], t[4] end end
function GetQuestLogSpecialItemCooldown(i) local t = SICD[i]; if t then return t[1], t[2], t[3] end end
function UseQuestLogSpecialItem() USES = USES + 1 end
function IsQuestLogSpecialItemInRange() return 1 end
TIMERS = {}
C_Timer = {
    After = function(s, fn) TIMERS[#TIMERS + 1] = { at = NOW + s, fn = fn } end,
    NewTicker = function() return STUB end,
}
function runTimers(upto)
    local again = true
    while again do
        again = false
        for i, t in ipairs(TIMERS) do
            if t.at <= upto then table.remove(TIMERS, i); t.fn(); again = true; break end
        end
    end
end

FRAMES = {}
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
function CreateFrame() local f = setmetatable({}, Frame); FRAMES[#FRAMES + 1] = f; return f end
-- the frame that hears QUEST_LOG_UPDATE and GET_ITEM_INFO_RECEIVED (the quests feed's own)
function fire(e)
    for _, f in ipairs(FRAMES) do
        if rawget(f, "ev_" .. e) and rawget(f, "ev_GET_ITEM_INFO_RECEIVED") and rawget(f, "onOnEvent") then f.onOnEvent(f, e) end
    end
end

-- what must never happen: a selection, or a protected call
SELECTS = 0
function SelectQuestLogEntry() SELECTS = SELECTS + 1 end
function SetAbandonQuest() SELECTS = SELECTS + 100 end

LOG = {}
C_QuestLog = {
    GetNumQuestLogEntries = function() return #LOG end,
    GetInfo = function(i) local q = LOG[i]; if q then return { questID = q.id, title = q.title, isHeader = false, isHidden = false, level = 10 } end end,
    GetLogIndexForQuestID = function(id) for i, q in ipairs(LOG) do if q.id == id then return i end end end,
    GetQuestWatchType = function() return 0 end,
    GetQuestObjectives = function() return {} end,
    GetQuestsOnMap = function() return {} end,
    IsComplete = function(id) return DONE[id] == true end,
    SetSelectedQuest = function() SELECTS = SELECTS + 1 end,
    GetSelectedQuest = function() return 0 end,
    ShouldShowQuestRewards = function(id) return not HIDE[id] end,
}
C_SuperTrack = { GetSuperTrackedQuestID = function() return 0 end }
C_Map = { GetBestMapForUnit = function() return 1429 end }

-- THE REWARDS, by questID: RW[id] = { m, xp, hon, ch = {{name, icon, count, quality, usable, id}}, it = {...}, sp = {spellID...} }
RW, HIDE, CALLS, DONE = {}, {}, 0, {}
local function rw(id) return RW[id] or {} end
function GetQuestLogRewardMoney(id) return rw(id).m or 0 end
function GetQuestLogRewardXP(id) return rw(id).xp or 0, rw(id).xp or 0 end
function GetQuestLogRewardHonor(id) return rw(id).hon or 0 end
function GetNumQuestLogChoices(id) return #(rw(id).ch or {}) end
function GetNumQuestLogRewards(id) return #(rw(id).it or {}) end
local function item(t) if t then return t[1], t[2], t[3], t[4], t[5], t[6] end end
function GetQuestLogChoiceInfo(i, id) CALLS = CALLS + 1; return item((rw(id).ch or {})[i]) end
function GetQuestLogRewardInfo(i, id) CALLS = CALLS + 1; return item((rw(id).it or {})[i]) end
KNOWN = {}
C_QuestInfoSystem = {
    GetQuestRewardSpells = function(id) return rw(id).sp or {} end,
    GetQuestRewardSpellInfo = function(id, sid) return { name = "Spell " .. sid, texture = 136000 + sid } end,
}
C_SpellBook = { IsSpellInSpellBook = function(sid) return KNOWN[sid] == true end }
Enum = { SpellBookSpellBank = { Player = 0 } }

SENT = {}
TIPS = {}
WowCompanion = { send = function(s) SENT[#SENT + 1] = s end, push = function() end,
                 emit = function(t) SENT[#SENT + 1] = WowCompanion.encode(t) end,
                 snapshotSoon = function() end,
                 tipOf = function(key, opt) TIPS[#TIPS + 1] = key
                     return { key = key, lines = { { t = "Binds when equipped", c = "ffffff" } }, cmp = { { slot = 6 } } } end }

-- bags-trash1: the quest log's levels, item objectives and trivial flags; the bag item's tooltip data; the quests an item begins
LVL, OBJ, TRIV, TITLES, FLAGGED, LOGREADS, TIPREADS = {}, {}, {}, {}, {}, 0, 0
C_QuestLog.GetQuestDifficultyLevel = function(id) return LVL[id] end
C_QuestLog.GetQuestObjectives = function(id) return OBJ[id] or {} end
C_QuestLog.IsQuestTrivial = function(id) return TRIV[id] == true end
C_QuestLog.GetTitleForQuestID = function(id) return TITLES[id] end
C_QuestLog.IsQuestFlaggedCompleted = function(id) return FLAGGED[id] == true end
local nEntries = C_QuestLog.GetNumQuestLogEntries
C_QuestLog.GetNumQuestLogEntries = function() LOGREADS = LOGREADS + 1; return nEntries() end
Enum.TooltipDataLineType = { QuestTitle = 17 }
BAGTIP = {}
C_TooltipInfo = { GetBagItem = function(b, s) TIPREADS = TIPREADS + 1; return BAGTIP[b .. ":" .. s] end }
function qtitles(list)
    local out = {}
    for i, q in ipairs(list) do
        out[i] = (q.id or 0) .. "|" .. tostring(q.t) .. "|" .. tostring(q.lv) .. "|" .. tostring(q.tv) .. "|" .. tostring(q.st)
    end
    return table.concat(out, ",")
end
-- q79: the status (second value) and each entry's st / ws / nl / dn
function qstat(list, st)
    local out = {}
    for i, q in ipairs(list) do
        out[i] = (q.id or 0) .. "|" .. tostring(q.t) .. "|" .. tostring(q.st) .. "|" .. tostring(q.ws) .. "|" .. tostring(q.nl) .. "|" .. tostring(q.dn)
    end
    return tostring(st) .. "=" .. table.concat(out, ",")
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


def ask(L, args):
    return L.eval('qtitles(WowCompanion.questsForItem(%s))' % args)


def status(L, args):
    return L.eval('qstat(WowCompanion.questsForItem(%s))' % args)


def fire(L, e):
    L.execute('for _, f in ipairs(FRAMES) do if rawget(f, "ev_%s") and rawget(f, "onOnEvent") then f.onOnEvent(f, "%s") end end' % (e, e))


L = setup()
L.execute('''
LOG = { {id = 18, title = "Brotherhood of Thieves"}, {id = 153, title = "Red Leather Bandanas"}, {id = 87, title = "Goldtooth"} }
LVL = { [18] = 4, [153] = 15, [87] = 9 }
TRIV = { [18] = true }
OBJ = { [153] = { { type = "item", text = "Red Burlap Bandana: 3/15" } }, [18] = { { type = "monster", text = "Defias Thug slain: 2/12" } } }
SI[3] = { "|cffffffff|Hitem:1946::::::::12:::::|h[Mary's Looking Glass]|h|r", 134144, 0, false }
''')
got = ask(L, '752, "Red Burlap Bandana", 0, 2')
check(got == "153|Red Leather Bandanas|15|nil|nil", "an item objective's own words name the item: that quest, its level", got)
got = ask(L, '1946, "Looking Glass", 0, 3')
check(got == "87|Goldtooth|9|nil|nil", "the quest whose tracker item it is", got)
got = ask(L, '2589, "Linen Cloth", 0, 4')
check(got == "", "nothing known: no quests", got)
got = ask(L, '752, nil, 0, 2')
check(got == "", "a name not loaded yet: no word match (asked again with its name)", got)

# the item's own tooltip: a quest-title line (the game's line kind), matched to the log by title; one out of the log keeps no level
L.execute('''BAGTIP["0:5"] = { lines = { { type = 0, leftText = "Bloodied Bandana" }, { type = 17, leftText = "Brotherhood of Thieves" },
                                        { type = 17, leftText = "A Quest Elsewhere" }, { type = 0, leftText = "Quest Item" } } }''')
got = ask(L, '9001, "Bloodied Bandana", 0, 5')
check(got == "18|Brotherhood of Thieves|4|true|nil,0|A Quest Elsewhere|nil|nil|nil",
      "the tooltip's quest-title lines: the log's quest (level, trivial), a title out of the log with no level", got)
L.execute('T0 = TIPREADS')
ask(L, '9001, "Bloodied Bandana", 0, 5')
check(L.eval('TIPREADS') == L.eval('T0'), "asked again: kept (no second tooltip read)", L.eval('TIPREADS'))
L.execute('FIGHT = true; T0 = TIPREADS')
got = ask(L, '9002, "Bloodied Bandana", 0, 6')
check(L.eval('TIPREADS') == L.eval('T0') and got == "", "in a fight: no tooltip read", got)
L.execute('FIGHT = false; BAGTIP["0:6"] = BAGTIP["0:5"]')
check(ask(L, '9002, "Bloodied Bandana", 0, 6').startswith("18|"), "after the fight: read (the fight's answer was not kept)")
L.execute('Enum.TooltipDataLineType = nil; T0 = TIPREADS')
got = ask(L, '9003, "Bloodied Bandana", 0, 12')
check(L.eval('TIPREADS') == L.eval('T0') and got == "", "a build without the line kind: no tooltip read, no guess", got)
L.execute('Enum.TooltipDataLineType = { QuestTitle = 17 }')

# the quest an item begins: not in the log, not done: its title (the game's) and level; done: nothing
L.execute('TITLES[99] = "The Collector"; LVL[99] = 6')
got = ask(L, '5000, "Old Letter", 0, 7, 99')
check(got == "99|The Collector|6|nil|true", "a starter: the quest it begins (st)", got)
L.execute('FLAGGED[98] = true; TITLES[98] = "Done Already"')
got = ask(L, '5001, "Older Letter", 0, 8, 98')
check(got == "98|Done Already|nil|nil|true", "q79: a starter whose quest is done: listed, no level", got)

# q79 (the user, 2026-12-08: "I have a bunch of quest Items that don't have a quest name listed. Does that mean there's no quest active
# for it?"): every quest item says where it stands. WITHOUT QuestieDB first.
got = status(L, '752, "Red Burlap Bandana", 0, 2')
check(got == "log=153|Red Leather Bandanas|nil|nil|nil|nil", "case 1 (no QuestieDB): a quest of the log: status log, as before", got)
got = status(L, '5000, "Old Letter", 0, 7, 99')
check(got == "start=99|The Collector|true|nil|nil|nil", "case 2 (no QuestieDB): begins a quest not taken: status start, ws none", got)
got = status(L, '5001, "Older Letter", 0, 8, 98')
check(got == "start=98|Done Already|true|done|nil|nil", "case 2 (no QuestieDB): begins a quest already done: ws done", got)
L.execute('LOG[#LOG + 1] = { id = 97, title = "Taken Letter" }; LVL[97] = 7')
fire(L, "QUEST_ACCEPTED")
got = status(L, '5002, "Taken Letter Item", 0, 9, 97')
check(got == "start=97|Taken Letter|true|log|nil|nil", "case 2 (no QuestieDB): begins a quest in the log: ws log, one entry", got)
L.execute('BAGTIP["0:13"] = { lines = { { type = 17, leftText = "Taken Letter" } } }')
got = status(L, '5003, "Taken Letter Item", 0, 13, 97')
check(got == "start=97|Taken Letter|true|log|nil|nil", "case 2: the tooltip names the begun quest too: still ONE entry, labelled begun", got)
got = status(L, '2589, "Linen Cloth", 0, 4')
check(got == "none=", "case 4 (no QuestieDB): nothing matched: status none, nothing more added", got)
L.execute('FIGHT = true')
got = status(L, '2590, "Wool Cloth", 0, 14')
check(got == "nil=", "case 4 in a fight (no tooltip read): no status claimed", got)
L.execute('FIGHT = false')
got = status(L, '2590, "Wool Cloth", 0, 14')
check(got == "none=", "case 4 after the fight: none", got)
check(L.eval('select(2, WowCompanion.questsForItem("x"))') is None, "no item id: no status")

# the log is read once per quest-log change
L.execute('R0 = LOGREADS')
ask(L, '752, "Red Burlap Bandana", 1, 2')
check(L.eval('LOGREADS') == L.eval('R0'), "no quest-log event: the log is not read again", L.eval('LOGREADS'))
L.execute('LOG[#LOG + 1] = { id = 200, title = "More Bandanas" }; LVL[200] = 20; OBJ[200] = { { type = "item", text = "Red Burlap Bandana: 0/5" } }')
fire(L, "QUEST_ACCEPTED")
got = ask(L, '752, "Red Burlap Bandana", 1, 2')
check(L.eval('LOGREADS') == L.eval('R0') + 1 and got == "153|Red Leather Bandanas|15|nil|nil,200|More Bandanas|20|nil|nil",
      "a quest accepted: the log read again, the new quest listed", got)

# QuestieDB when installed: the quest's item objectives, the item's relatedQuests and startQuest
L.execute('''
LibQuestieDB = { RequireContract = function() return true end,
                 QuestDB = { objectives = function(id) if id == 87 then return { nil, nil, { { 4444 } } } end end,
                             name = function(id) if id == 500 then return "Questie's Starter" end end,
                             questLevel = function(id) if id == 500 then return 11 end end },
                 NpcDB = {}, ObjectDB = {},
                 ItemDB = { relatedQuests = function(id) if id == 5555 then return { 18, 999 } end end,
                            startQuest = function(id) if id == 6666 then return 500 end end },
                 Support = { Get = function() return { private = { areaIdToUiMapId = { [12] = 1429 } } } end } }
WowCompanion.questieReset()
''')
fire(L, "QUEST_LOG_UPDATE")
got = ask(L, '4444, "Gold Pickup Schedule", 0, 9')
check(got == "87|Goldtooth|9|nil|nil", "QuestieDB: the quest's item objectives name the item", got)
got = ask(L, '5555, "Thug Badge", 0, 10')
check(got == "18|Brotherhood of Thieves|4|true|nil", "QuestieDB: the item's relatedQuests, only those in the log", got)
got = ask(L, '6666, "Torn Map", 0, 11')
check(got == "500|Questie's Starter|11|nil|true", "QuestieDB: the quest the item begins (startQuest)", got)

# q79 WITH the QuestieDB mock: its relatedQuests out of the log (grey in the app), done or not; case 4 only when it knows none either
L.execute('''
REL = { [7001] = { 700, 701 }, [7002] = { 702 }, [7003] = { 18, 703 }, [7004] = { 710, 711, 712, 713, 714, 715 } }
LibQuestieDB.ItemDB.relatedQuests = function(id) if id == 5555 then return { 18, 999 } end; return REL[id] end
local qname = LibQuestieDB.QuestDB.name
LibQuestieDB.QuestDB.name = function(id) if id == 701 then return "Questie Only Title" end; return qname(id) end
TITLES[700] = "Old Chain Quest"; TITLES[702] = "Finished Business"; FLAGGED[702] = true; FLAGGED[700] = true
''')
fire(L, "QUEST_LOG_UPDATE")
got = status(L, '7001, "Chain Token", 0, 15')
check(got == "notlog=700|Old Chain Quest|nil|nil|true|true,701|Questie Only Title|nil|nil|true|nil",
      "case 3: QuestieDB's quests out of the log: nl, the done one dn, the title the game's else QuestieDB's; status notlog", got)
got = status(L, '7002, "Spent Token", 0, 16')
check(got == "done=702|Finished Business|nil|nil|true|true", "case 3: every one done: status done", got)
got = status(L, '7003, "Thug Token", 0, 17')
check(got == "log=18|Brotherhood of Thieves|nil|nil|nil|nil",
      "case 3 not added when a quest of the log matched (QuestieDB's other quest left out)", got)
got = status(L, '7004, "Many Token", 0, 18')
check(got.startswith("notlog=") and got.count("|true|") == 4, "case 3: at most QFI_NOTLOG_MAX (4) quests out of the log", got)
got = status(L, '2589, "Linen Cloth", 0, 4')
check(got == "none=", "case 4 (QuestieDB knows none either): none", got)
got = status(L, '6666, "Torn Map", 0, 11')
check(got == "start=500|Questie's Starter|true|nil|nil|nil", "case 2 with QuestieDB: startQuest, labelled begun", got)
check(L.eval('C_QuestLog.SetSelectedQuest ~= nil') and int(L.eval('SELECTS')) == 0, "q79: still nothing selected")

check(int(L.eval('SELECTS')) == 0 and int(L.eval('USES')) == 0, "nothing selected, nothing used", (L.eval('SELECTS'), L.eval('USES')))
src = open(QUESTS, encoding='utf-8').read()
check('local QV = "q88"' in src and "Does that mean there's no quest active for it?" in src and "q77 THE BAG ITEM'S QUESTS" in src and "q76 THE PLAYER'S OWN PICK IS TOLD" in src,
      "Quests.lua says q79 (quoting the user), q77's note kept")
part = src[src.index("-- q77 THE BAG ITEM'S QUESTS"):src.index("WC.questieReset = function()")]
for bad in ("SetCVar", "SetBinding", "CreateMacro", "EditMacro", "SelectQuestLogEntry", "UseQuestLogSpecialItem", "GetScreen"):
    check(bad not in part, "q77 reads only: no " + bad)

# q88 (issue 767): the bags are asked for again when the log changed in a way that matters to them
L = setup()
L.execute('AGAIN = 0; WowCompanion.bagsAgain = function() AGAIN = AGAIN + 1 end; LOG = {}')


def later(L):
    L.execute('NOW = NOW + 1.5; runTimers(NOW)')
    return L.eval('AGAIN')


fire(L, "QUEST_LOG_UPDATE")
first = later(L)
check(status(L, '752, "Red Burlap Bandana", 0, 2') == "none=", "q88: before the log has loaded: none")
L.execute('LOG = { {id = 153, title = "Red Leather Bandanas"} }; OBJ = { [153] = { { type = "item", text = "Red Burlap Bandana: 3/15" } } }')
for _ in range(5):
    fire(L, "QUEST_LOG_UPDATE")
check(later(L) == first + 1, "q88: the log arrives (five events in a burst): the bags are asked for ONCE", L.eval('AGAIN'))
check(status(L, '752, "Red Burlap Bandana", 0, 2').startswith("log=153|"), "q88: ... and the item now names its quest")
L.execute('OBJ[153][1].text = "Red Burlap Bandana: 4/15"')
fire(L, "QUEST_LOG_UPDATE")
check(later(L) == first + 1, "q88: only a count changed: the bags are left alone (no work on every kill)", L.eval('AGAIN'))
L.execute('FIGHT = true; LOG[2] = { id = 200, title = "More Bandanas" }')
fire(L, "QUEST_ACCEPTED")
check(later(L) == first + 1, "q88: in a fight: nothing", L.eval('AGAIN'))
L.execute('FIGHT = false')
fire(L, "PLAYER_REGEN_ENABLED")
check(later(L) == first + 2, "q88: after it: once", L.eval('AGAIN'))
L.execute('LOG[2] = nil')
fire(L, "QUEST_TURNED_IN")
check(later(L) == first + 3, "q88: a quest gone: asked again", L.eval('AGAIN'))

print("ALL PASS" if fails == 0 else ("%d FAILED" % fails))
sys.exit(1 if fails else 0)

"""THE DUNGEON JOURNAL'S DOCUMENTS (feat/dj-pad part two, Quests.lua q84 WC.djt; Radial pr6's tooltip ask; feat/dungeon-journal q85's
pictures), off-device: the REAL
add-on files under tools/wowstub.py's game.

    python -B tools/test_dj_tab.py

The user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; their picks: Boss loot, Dungeon quests, Current
dungeon first, Mirror DJ's own tabs. The third-party add-on is NOT used: the fixture is a MADE-UP namespace table and window carrying only
the global names the add-on reads at runtime (ForeverDungeonJournal_NS.DB / .BOSS_LEVELS, ForeverDungeonJournalFrame's page buttons) -
invented dungeons, bosses, items and quests, none of the add-on's data.

Proves: (1) without the add-on: one {"type":"djt","ok":false}, nothing else; (2) the header: dungeons by level, the page buttons in their
order on the screen with their own words, the player's level; (3) current dungeon first: inside an instance its place and why "here",
outside the first one the level fits ("level"), none fitting 0; its page goes out first; (4) each dungeon page: bosses (levels from the
boss table), drops with slot and quality, quests with st (2 done / 1 in the log / 0), rewards, the start spot with world yards; lists
capped, texts cut; (5) nothing changed soon after: nothing sent; (6) the tooltips: the pause row's bank + column ask for dungeon k's drops'
and rewards' qrtip; a lone column does nothing; (7) no trace (no CVar / binding / macro spied, no error); (8) q85 (the user, 2026-12-10:
"also it needs their pictures- same thing in the journal tab- which should be named dungeon journal"): each dungeon row's icon file id, each
drop's / reward's icon, each boss's npc id, its portrait as the journal's OWN baked path inside AddOns (from its own path function: a
made-up folder here, never a name of ours) - the boss's display id, else its npc's from the static table, else from the ids the journal
saved; its larger picture where the table says 2; a game-icon mark (custom icon, trash) as a pic; nothing baked: none; the map guest asks
for the documents too. Needs lupa. Exit 1 on a failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub      # noqa: E402
from wowstub import ADDONS, WORLD_FILES, boot_world, docs, nsent      # noqa: E402

wowstub.F["radial"] = os.path.join(ADDONS, "WowCompanionSpells", "Radial.lua")
wowstub.SRC["radial"] = open(wowstub.F["radial"], encoding="utf-8").read()
wowstub.ADDON_OF["radial"] = "WowCompanionSpells"
SRC = wowstub.SRC

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


GAME = r'''
PLV = 18
function UnitLevel() return PLV end
INST = { "Somewhere", "none" }
function GetInstanceInfo() return INST[1], INST[2] end
'''

FIX = r'''
DONE, LOG = { [901] = true }, { 902 }
local ql = rawget(_G, "C_QuestLog") or {}
rawset(_G, "C_QuestLog", ql)
ql.IsQuestFlaggedCompleted = function(q) return DONE[q] == true end
ql.GetLogIndexForQuestID = function(q) for i, d in ipairs(LOG) do if d == q then return i end end end
ql.GetAllCompletedQuestIDs = function() local o = {}; for q in pairs(DONE) do o[#o + 1] = q end; return o end
ql.GetNumQuestLogEntries = function() return #LOG end
WowCompanion.mapToWorld = function(r, nx, ny) return r.top - ny * r.height, r.left - nx * r.width end
-- q85: the game's icon calls (made-up file ids: a path's length + 100000, an item's id + 130000)
GetFileIDFromPath = function(path) if type(path) == "string" and path:find("^Interface\\Icons\\") then return 100000 + #path end end
local ci = rawget(_G, "C_Item") or {}
rawset(_G, "C_Item", ci)
ci.GetItemInfoInstant = function(id) if id == 4002 then return nil end; return id, "Armor", "Misc", "", 130000 + id end
ci.GetItemIconByID = function(id) if id == 4002 then return 777 end end
local long = string.rep("word ", 100)
local loot = {}
for i = 1, 55 do loot[i] = { 5000 + i, "Made-up Drop " .. i, "Slot " .. i, 3 } end
ForeverDungeonJournal_NS = {
    BOSS_LEVELS = { ["Testing Halls"] = { ["Clockwork Tester"] = "16" } },
    DB = {
        ["Testing Halls"] = { level = "15-21", location = "Under the test bench", icon = "Interface\\Icons\\INV_Made_Up_Gate",
            bosses = { { name = "Clockwork Tester", displayID = 7001, loot = { { 4001, "Gearbox Ring", "Finger", 3 }, { 4002, "Spring Boots", "Feet, Cloth", 2 } } },
                       { name = "Many Drops", npcID = 8001, loot = loot } },
            quests = { { id = 901, name = "Done Already", level = 16, objective = long, rewards = "Choose one", rewardItems = { { 4101, "Made-up Cloak", 3 } },
                         faction = "Both", startMap = { mapID = 1429, x = 0.5, y = 0.25, label = "By the gate" } },
                       { id = 902, name = "In The Log", level = 17, objective = "Do it", rewardItems = {} },
                       { id = 903, name = "Not Yet", level = 18, objective = "Later" } } },
        ["Early Cave"] = { level = "10-16", location = "A cave", bosses = {}, quests = {} },
        ["Late Keep"] = { level = "40-50", location = "A keep", bosses = { { name = "Keeper", customIcon = "Interface\\Icons\\INV_Made_Up_Key", loot = { { 4201, "Keep Key", "Quest Item", 1 } } },
                                                                          { name = "Leftovers", trash = true, loot = {} },
                                                                          { name = "Saved One", portraitNpcID = 8002, loot = {} },
                                                                          { name = "Own Picture", customIcon = "Interface\\AddOns\\MadeUpJournal\\Pics\\Own.tga", loot = {} },
                                                                          { name = "No Picture", displayID = 9999, loot = {} } }, quests = {} },
    },
    -- q85: the made-up journal's portrait tables (invented numbers, a made-up folder: none of the add-on's)
    BAKED_PORTRAITS = { [7001] = true, [7002] = 2, [7003] = true },
    STATIC_DISPLAY_IDS = { [8001] = 7002 },
    BakedPortraitPath = function(texture, did) return "Interface\\AddOns\\MadeUpJournal\\Pics\\" .. did end,
}
ForeverDungeonJournalDB = { displayIDs = { [8002] = 7003 } }
ForeverDungeonJournalFrame = CreateFrame("Frame", "ForeverDungeonJournalFrame", UIParent)
local function tab(k, words, x)
    local b = CreateFrame("Button", nil, ForeverDungeonJournalFrame)
    function b:GetText() return words end
    function b:GetLeft() return x end
    ForeverDungeonJournalFrame[k .. "Tab"] = b
end
tab("quests", "Quest Pages", 300); tab("bosses", "Boss Pages", 200); tab("map", "Map Page", 100)
WowCompanion.zoneRect = function(m) if m == 1429 then return { continent = 0, top = 1000, bottom = 0, left = 2000, right = 0, height = 1000, width = 2000 } end end
WowCompanion.tipOf = function(link) TIPS_READ = (rawget(_G, 'TIPS_READ') or 0) + 1; return { key = link, lines = { { t = link } } } end
'''


def world(fix=True, extra=''):
    L, errs = boot_world(files=tuple(WORLD_FILES) + ("radial",), pre=GAME + extra, strict=True)
    check(not errs, "the add-on files load, strict", errs[:3])
    if fix:
        L.execute(FIX)
    L.execute('runTimers(NOW + 5)')
    return L


def shown(L):
    n0 = nsent(L)
    r = L.execute('WowCompanion.questGuests.state.quests.held = true; return WowCompanion.djt.shown()')
    L.execute('runTimers(NOW + 2)')
    return r, docs(L, n0, 'djt'), docs(L, n0, 'djtd')


qs = SRC['quests']
check('local QV = "q85"' in qs and 'I want to add the dungeon journal page as a tab to the quest room' in qs, '0. Quests.lua says q84, quotes the user')
check('pcall(WC.djt.shown)' in qs, '0. the room\'s show asks for the tab\'s documents')
check('(id == "quests" or id == "map") and type(WC.djt) == "table" then pcall(WC.djt.shown)' in qs,
      '0. q85: the map guest asks for them too (the Map room\'s Dungeons button opens the same Dungeon Journal)')
check('local QV = "q85"' in qs and 'which should be named dungeon journal' in qs, '0. q85 quotes the user')

# (1) no add-on
L = world(fix=False)
r, h, d = shown(L)
check(r == 'off' and len(h) == 1 and h[0].get('ok') is False and not d, '1. not installed: one djt ok=false, nothing else', (r, h, d))

# (2) / (3) outside an instance: level 18 fits Testing Halls (15-21) - Early Cave (10-16) does not
L = world()
r, h, d = shown(L)
hd = h[-1] if h else {}
names = [x[0] for x in hd.get('d', [])]
check(r == 'build' and hd.get('ok') is True and names == ['Early Cave', 'Testing Halls', 'Late Keep'], '2. dungeons by level', names)
check(hd.get('d', [[]])[1][1:] == [15, 21, 'Under the test bench', 2, 3, 100000 + len('Interface\\Icons\\INV_Made_Up_Gate')],
      '2. a dungeon row: range, place, bosses, quests, q85 its icon file id', hd.get('d'))
check(hd.get('d', [[]])[0][6] == 0, '8. a dungeon without an icon: 0', hd.get('d', [[]])[0])
check(hd.get('tabs') == [['map', 'Map Page'], ['bosses', 'Boss Pages'], ['quests', 'Quest Pages']], '2. the page buttons in screen order, own words', hd.get('tabs'))
check(hd.get('cur') == 2 and hd.get('why') == 'level' and hd.get('plv') == 18, '3. outside: the level\'s dungeon (2, "level")', (hd.get('cur'), hd.get('why')))
check(d and d[0].get('k') == 2 and sorted(x.get('k') for x in d) == [1, 2, 3], '3. its page first, then every dungeon\'s', [x.get('k') for x in d])
check(all(x.get('set') == hd.get('set') for x in d), '3. every page carries the set')

# (4) a dungeon page
p = [x for x in d if x.get('k') == 2][0]
b = p.get('b', [])
check(b[0][0] == 'Clockwork Tester' and b[0][1] == 16 and b[0][2][0] == [4001, 'Gearbox Ring', 'Finger', 3, 134001], '4. a boss, its level, a drop (q85: its icon)', b[0])
check(b[0][2][1][4] == 777, '8. an icon the instant info lacks: the icon call\'s', b[0][2][1])
check(b[0][3:] == [0, 'MadeUpJournal/Pics/7001', 0], '8. the boss\'s display id baked: the journal\'s own path inside AddOns', b[0][3:])
check(b[1][3:] == [8001, 'MadeUpJournal/Pics/128/7002', 0], '8. the npc\'s display id (static table), its larger picture (2)', b[1][3:])
check(len(b[1][2]) == 40, '4. drops capped at L_MAX', len(b[1][2]))
q = {x[0]: x for x in p.get('q', [])}
check(q[901][4] == 2 and q[902][4] == 1 and q[903][4] == 0, '4. st: done 2, in the log 1, not yet 0', [q[i][4] for i in (901, 902, 903)])
check(len(q[901][3]) <= 240, '4. text cut at TXT', len(q[901][3]))
check(q[901][6] == [[4101, 'Made-up Cloak', 3, 134101]] and q[901][7] == 'Choose one', '4. rewards and their words (q85: icons)', q[901][6:8])
lk = {x[0]: x for x in [y for y in d if y.get('k') == 3][0].get('b', [])}
check(lk['Keeper'][3:] == [0, '', 100000 + len('Interface\\Icons\\INV_Made_Up_Key')], '8. a game-icon custom icon: its file id as pic', lk['Keeper'][3:])
check(lk['Leftovers'][4] == '' and lk['Leftovers'][5] > 100000, '8. trash: a game icon as pic', lk['Leftovers'])
check(lk['Saved One'][3:] == [8002, 'MadeUpJournal/Pics/7003', 0], '8. the display id the journal saved for the npc', lk['Saved One'][3:])
check(lk['Own Picture'][3:] == [0, 'MadeUpJournal/Pics/Own', 0], '8. a custom picture of its own add-on: its path, no extension', lk['Own Picture'][3:])
check(lk['No Picture'][3:] == [0, '', 0], '8. nothing baked: no portrait (the app draws its own skull)', lk['No Picture'][3:])
sp = q[901][8] if len(q[901]) > 8 else None
check(isinstance(sp, dict) and sp.get('m') == 1429 and sp.get('c') == 0 and abs(sp.get('wx') - 750) < 1e-6 and abs(sp.get('wy') - 1000) < 1e-6
      and sp.get('t') == 'By the gate', '4. the start spot with world yards (WC.mapToWorld)', sp)
check(len(q[902]) <= 8 or q[902][8] is None, '4. no spot: none sent', q[902])

# (5) again soon: nothing
r2, h2, d2 = shown(L)
check(r2 == 'kept' and not h2 and not d2, '5. nothing changed: nothing sent', (r2, len(h2), len(d2)))

# (6) the tooltips: the current dungeon's after the documents; dungeon 3 on the app's two taps
n0 = nsent(L)
L.execute('runTimers(NOW + 60)')
tips = {x.get('id') for x in docs(L, 0, 'qrtip')}
check({4001, 4002, 4101} <= tips and 4201 not in tips, '6. the current dungeon\'s drops / rewards tooltips by themselves, not the others\'', sorted(tips)[:6])
n0 = nsent(L)
L.execute('WowCompanion.pad.rows.pause.handler(nil, 30); runTimers(NOW + 5)')
check(not docs(L, n0, 'qrtip'), '6. a lone column (no bank) asks nothing')
L.execute('WowCompanion.pad.rows.pause.handler(nil, 16); WowCompanion.pad.rows.pause.handler(nil, 30); runTimers(NOW + 10)')
check([x.get('id') for x in docs(L, n0, 'qrtip')] == [4201], '6. bank 0 + column 30 = dungeon 3: its drop\'s tooltip', [x.get('id') for x in docs(L, n0, 'qrtip')])
check(not docs(L, n0, 'pauseack'), '6. no pauseack for the ask')

# (3) inside an instance
L2 = world(extra='INST = { "Late Keep", "party" }')
r, h, d = shown(L2)
check(h and h[-1].get('cur') == 3 and h[-1].get('why') == 'here' and d[0].get('k') == 3, '3. inside: its dungeon, why "here", its page first',
      (h[-1].get('cur'), h[-1].get('why')) if h else None)
L3 = world(extra='PLV = 70')
r, h, d = shown(L3)
check(h and h[-1].get('cur') == 0 and h[-1].get('why') == '', '3. no dungeon fits: 0', h[-1].get('cur') if h else None)

# (7) no trace
check(not list(L.eval('SPY').values()), '7. nothing spied', list(L.eval('SPY').values())[:4])
check(list(L.eval('ERRS').values()) == [], '7. no Lua error', list(L.eval('ERRS').values())[:2])
code = "\n".join(line.split("--", 1)[0] for line in qs[qs.index("WC.djt = (function()"):qs.index('SLASH_WCQ1')].splitlines())
for bad in ("SetCVar", "SetBinding", "CreateMacro", "SetUserWaypoint", ":Click(", ":Show(", ":Hide(", "SetTexture", "ForeverDungeonJournal\\"):
    check(bad not in code, '7. WC.djt calls no ' + bad)

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

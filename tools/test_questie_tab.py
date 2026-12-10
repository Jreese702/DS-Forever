"""THE QUESTIE TAB'S DOCUMENTS (feat/questie-tab, Quests.lua q83), off-device: the REAL add-on files under tools/wowstub.py's game.

    python -B tools/test_questie_tab.py

The user, 2026-12-08: "I want to add a tab to the quests room for questie where I can veiw the quest chains and my complete quests and
stuff."; their picks, all four: Quest chains, Completed quests, Available here, Zone progress. Proves, on a stubbed QuestieDB: (1) without
QuestieDB the room's show answers {"type":"qie","ok":false} and nothing else; (2) the background index keeps each quest's zone, links and
whether this character can take it; (3) the room shown: the header (zone progress: done out of the quests this character can take, none
repeatable, none of another race / class; area names from the game) then the completed pages (named quests only, by zone, a chain index)
then the chain pages (back along the prerequisites, on along what each opens; st 2 done / 1 in the log / 0 not yet); (4) paging: PAGE rows a
document, every page carries the set; (5) shown again soon with nothing changed: nothing sent; a turn-in while it shows: built again with a
new set; after AGAIN_S the kept pages again; (6) the room not shown: nothing on a turn-in; (7) qdbavail names the giver (gn); (8) no trace:
no CVar / binding / macro, nothing blocked, no errors. Needs lupa. Exit code 1 on any failure."""
import sys

from wowstub import SRC, boot, docs, nsent

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


GAME = r'''
function UnitRace() return "Human", "Human", 1 end
function UnitClass() return "Mage", "MAGE", 8 end
function UnitFactionGroup() return "Alliance" end
function UnitLevel() return 12 end
function UnitQuestTrivialLevelRange() return 5 end
DONE = { 7, 33, 15, 9001, 60001 }          -- 9001: a hidden flag (no name anywhere); 60001: a Horde-only quest done (data says so)
LOG = { 46 }
TITLES = { [7] = "Kobold Camp Cleanup", [33] = "Wolves Across the Border" }
C_QuestLog = {
    GetAllCompletedQuestIDs = function() local o = {}; for i, q in ipairs(DONE) do o[i] = q end; return o end,
    GetTitleForQuestID = function(q) return TITLES[q] end,
    GetNumQuestLogEntries = function() return #LOG end,
    GetInfo = function(i) local q = LOG[i]; if q then return { questID = q, isHeader = false, title = "x" } end end,
    IsQuestFlaggedCompleted = function(q) for _, d in ipairs(DONE) do if d == q then return true end end; return false end,
    GetLogIndexForQuestID = function(q) for i, d in ipairs(LOG) do if d == q then return i end end end,
}
AREAS = { [12] = "Elwynn Forest", [40] = "Westfall" }
C_Map = { GetAreaInfo = function(a) return AREAS[a] end, GetBestMapForUnit = function() return 1429 end,
          GetMapInfo = function(m) return { name = (m == 1429 and "Elwynn Forest") or (m == 1436 and "Westfall") or "?" } end,
          GetPlayerMapPosition = function() return nil end, GetMapWorldSize = function() return 3000, 2000 end }
QROWS = {
    -- Elwynn's chain: 7 -> 15 -> 46 (in the log) -> 47 (not yet)
    [7] = { name = "Kobold Camp Cleanup", z = 12, ql = 3 },
    [15] = { name = "Investigate Echo Ridge", z = 12, ql = 5, pre = { 7 } },
    [46] = { name = "Bounty on Murlocs", z = 12, ql = 8, pre = { 15 } },
    [47] = { name = "Gold Dust Exchange", z = 12, ql = 9, pre = { 46 } },
    [33] = { name = "Wolves Across the Border", z = 12, ql = 6 },
    [99] = { name = "Daily Fish", z = 12, ql = 10, sf = 1 },                  -- repeatable: not counted
    [60001] = { name = "Horde Only", z = 12, ql = 4, races = 2 },            -- another race: not counted, not a chain step
    [109] = { name = "Report to Gryan Stoutmantle", z = 40, ql = 10, next = 110 },
    [110] = { name = "The People's Militia", z = 40, ql = 12 },
    [500] = { name = "Mage training", z = -161, ql = 10, classes = 128 },     -- a class sort: not a zone
}
local function f(k) return function(id) local r = QROWS[id]; return r and r[k] end end
LibQuestieDB = {
    RequireContract = function(n) return n == 1 end,
    Enum = { raceMaskById = { [1] = 1, [2] = 2 } },
    QuestDB = { GetAllIds = function() local o = {}; for id in pairs(QROWS) do o[#o + 1] = id end; table.sort(o); return o end,
                zoneOrSort = f("z"), name = f("name"), questLevel = f("ql"), requiredLevel = function() return 1 end,
                preQuestSingle = f("pre"), preQuestGroup = function() return nil end, nextQuestInChain = f("next"),
                requiredRaces = f("races"), requiredClasses = f("classes"), specialFlags = f("sf"), questFlags = function() return 0 end,
                startedBy = function() return nil end, InvalidateCache = function() INVALIDATED = (INVALIDATED or 0) + 1 end },
    NpcDB = { GetAllIds = function() return {} end, name = function() return "Marshal Dughan" end },
    ObjectDB = { GetAllIds = function() return {} end, IdsByName = function() return {} end, name = function() return "Wanted Poster" end },
    Support = { Get = function(k) if k == "ZoneDB" then return { private = { areaIdToUiMapId = { [12] = 1429, [40] = 1436 } } } end end },
    EraToForever = function(a, x, y) return x, y end,
}
'''

qs = SRC['quests']
check('local QV = "q85"' in qs and 'I want to add a tab to the quests room for questie' in qs, '0. Quests.lua says q84 (q83 below) and quotes the user')

# ---------------------------------------------------------------- (1) no QuestieDB
N = boot(['safety', 'maproom', 'quests'])
N.execute('WowCompanion.questiePins.start(); advance(5)')
N.execute('WowCompanion.qie.shown(); advance(1)')
d = docs(N, 0, 'qie')
check(len(d) == 1 and d[0].get('ok') is False and not docs(N, 0, 'qiedone') and not docs(N, 0, 'qiechain'),
      '1. no QuestieDB: one qie ok=false, nothing else', d)

# ---------------------------------------------------------------- (2) the index
L = boot(['safety', 'maproom', 'quests'], pre=GAME)
r = L.execute('return WowCompanion.qie.shown()')
check(r == 'indexing' and docs(L, 0, 'qie')[-1].get('st') == 'indexing', '2. shown before the index: "indexing" (and the index starts)', r)
L.execute('advance(5)')
check(L.eval('WowCompanion.questiePins.state()') == 'ready', '2. the index built', lst(L, 'ERRS'))
ix = L.eval('WowCompanion.qie.index()')
check(ix is not None and ix.zone[46] == 12 and ix.zone[109] == 40 and ix.zone[500] is None, '2. zones kept (a sort is none)')
check(ix.bad[60001] is True and ix.bad[500] is None and ix.rep[99] is True, '2. another race is bad; the mage quest fits a mage; repeatable kept')
check(list(ix.pre[46].values()) == [15] and list(ix.nxt[15].values()) == [46] and list(ix.nxt[109].values()) == [110]
      and list(ix.pre[110].values()) == [109], '2. links both ways (preQuestSingle, nextQuestInChain)')
check(ix.tot[12] == 5 and ix.tot[40] == 2, '2. Elwynn counts 5 (not the daily, not the Horde quest), Westfall 2', [ix.tot[12], ix.tot[40]])

# ---------------------------------------------------------------- (3) the room shown (held), nothing sent before
L.execute('advance(1)')
n0 = nsent(L)
check(not docs(L, 0, 'qiedone'), '3. the index alone sends no pages (the room does not show)')
L.execute('WowCompanion.questGuests.state.quests.held = true')
r = L.execute('return WowCompanion.qie.shown()')
L.execute('advance(1)')
head = docs(L, n0, 'qie')
pages = docs(L, n0, 'qiedone')
chains = docs(L, n0, 'qiechain')
check(r == 'build' and len(head) == 1 and head[0].get('ok') is True and head[0].get('n') == 1 and head[0].get('c') >= 1, '3. one header', [r, head])
h = head[0] if head else {}
z = {row[0]: row for row in h.get('z', [])}
check(z.get(12) and z[12][1] == 3 and z[12][2] == 5 and z[12][4] == 1429, '3. Elwynn: 3 done (7, 15, 33; not the Horde one) of 5, its map', z.get(12))
check(z.get(40) and z[40][1] == 0 and z[40][2] == 2, '3. Westfall: 0 of 2', z.get(40))
check(h.get('zn', {}).get('12') == 'Elwynn Forest' and h.get('hm') == 1429 and h.get('hn') == 'Elwynn Forest', '3. area names from the game', h.get('zn'))
check([row[0] for row in h.get('z', [])] == [12, 40], '3. zones by their quests\' level', h.get('z'))
rows = [q for p in pages for q in p.get('q', [])]
ids = [q[0] for q in rows]
check(ids == [7, 15, 33, 60001], '3. completed: named quests only (the hidden flag left out)', ids)
byid = {q[0]: q for q in rows}
check(byid[7][1] == 'Kobold Camp Cleanup' and byid[15][1] == 'Investigate Echo Ridge', '3. the game\'s title, else QuestieDB\'s name', byid)
check(byid[7][2] == 12 and byid[7][3] == 3, '3. zone and level', byid[7])
check(h.get('t') == 4, '3. the count', h.get('t'))
allc = [c for p in chains for c in p.get('c', [])]
first = allc[0] if allc else []
check([s[0] for s in first] == [7, 15, 46, 47] and [s[3] for s in first] == [2, 2, 1, 0],
      '3. the log quest\'s chain first: 7 done, 15 done, 46 in the log, 47 not yet', first)
check(byid[7][4] == 1 and byid[15][4] == 1 and byid[33][4] == 0, '3. completed rows name their chain (33 has none)', rows)
check(all(p.get('set') == h.get('set') for p in pages + chains), '3. every page carries the set')
check(len(allc) == 1, '3. no other chain (109 -> 110 is not done, not in the log, not on this map)', allc)
check(L.eval('INVALIDATED') is not None, '3. QuestieDB\'s caches dropped after the build')

# ---------------------------------------------------------------- (4) paging
L.execute('WowCompanion.qie.PAGE = 2; WowCompanion.qie.AGAIN_S = 0; DONE[#DONE + 1] = 109')
n1 = nsent(L)
L.execute('WowCompanion.qie.shown(); advance(1)')
head = docs(L, n1, 'qie')
pages = docs(L, n1, 'qiedone')
check(head and head[0].get('n') == 3 and [p.get('p') for p in pages] == [1, 2, 3] and all(len(p['q']) <= 2 for p in pages),
      '4. PAGE rows a document, numbered', [head, [p.get('p') for p in pages]])
check(head and head[0].get('set') > h.get('set'), '4. a new set when something changed')
chains = [c for p in docs(L, n1, 'qiechain') for c in p.get('c', [])]
check(any([s[0] for s in c] == [109, 110] and [s[3] for s in c] == [2, 0] for c in chains), '4. 109 done: its chain 109 -> 110', chains)

# ---------------------------------------------------------------- (5) shown again
L.execute('WowCompanion.qie.AGAIN_S = 20; advance(1)')
n2 = nsent(L)
r = L.execute('return WowCompanion.qie.shown()')
L.execute('advance(1)')
check(r == 'kept' and nsent(L) == n2, '5. shown again soon, nothing changed: nothing sent', r)
L.execute('advance(25)')
n3 = nsent(L)
r = L.execute('return WowCompanion.qie.shown()')
L.execute('advance(1)')
check(r == 'again' and len(docs(L, n3, 'qie')) == 1 and len(docs(L, n3, 'qiedone')) == 3, '5. after AGAIN_S: the kept pages again', r)
n4 = nsent(L)
L.execute('DONE[#DONE + 1] = 46; LOG = {}; fire("QUEST_TURNED_IN", 46); advance(3)')
hd = docs(L, n4, 'qie')
check(len(hd) == 1 and hd[0]['z'][0][1] == 4, '5. a turn-in while it shows: built again (Elwynn 4 done)', hd)

# ---------------------------------------------------------------- (6) not shown: nothing
L.execute('WowCompanion.questGuests.state.quests.held = false; advance(1)')
n5 = nsent(L)
L.execute('DONE[#DONE + 1] = 47; fire("QUEST_TURNED_IN", 47); advance(3)')
check(not docs(L, n5, 'qie'), '6. the room not shown: a turn-in sends nothing')

# ---------------------------------------------------------------- (7) qdbavail names the giver
check('gn = qdbCall(isObj and qdb.O or qdb.N, "name", gid)' in qs, '7. qdbavail entries carry gn (the giver\'s name)')

# ---------------------------------------------------------------- (8) no trace
check(not lst(L, 'SPY') and not lst(L, 'ERRS') and not lst(L, 'VIOL'), '8. no trace, no errors', lst(L, 'SPY') + lst(L, 'ERRS'))
check('SetCVar' not in qs[qs.find('WC.qie = (function()'):qs.find('SLASH_WCQ1')], '8. the module calls no SetCVar')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

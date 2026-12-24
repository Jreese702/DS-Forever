"""THE MAP'S NODES FROM QUESTIEDB, BY OBJECT ID (Quests.lua q86; found on issue 742, 2026-12-21, the owner's pick "Small finds": Forever's own ore
and herb spots missing from the map), off-device: the REAL add-on files under tools/wowstub.py's game with a small made-up QuestieDB.

    python -B tools/test_quests.py

QuestieDB finds an object by its name in the CLIENT's language, so our English names found no ore, herb, mailbox, forge or anvil in a German
game, and Forever's own nodes were on no list at all. Proves:
  1  the lists: every kind once, every id in one kind only, Forever's own eight with their ids; what only looks like a node is not there
  2  an English game: the new nodes go out beside the old ones, each in its group with its name; an object of another kind does not
  3  a game with translated names gets the very same herbs, ore, mailboxes, forges and anvils
  4  the name is still the second way: an id newer than our list is found by it, and an id both ways find is sent once
  5  an old QuestieDB (unknown ids, no name index to build ahead, or none at all): what it knows goes out, no error
  6  more kinds on a map than one document has bits for: 30 names, and every other spot still goes out in its group, without a name
  7  the pass keeps to its 4 ms a frame
  8  no trace: no CVar / binding / macro, no error
  9  QuestieDB's spots are taken as they are (its Forever data is already in this game's map percentages; EraToForever, here with its real
     Mulgore numbers, is for a consumer's own Era points): the nodes above, and a quest's objective and turn-in
Needs lupa. Exit code 1 on any failure."""
import re
import sys

from wowstub import SRC, boot, docs

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)[:900]) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# ---------------------------------------------------------------- a made-up QuestieDB: OBJ[id] = { name, { [area] = spots } }
QDB = r'''
C_Map = { GetBestMapForUnit = function() return MAP end, GetMapInfo = function() return { name = "?" } end,
          GetPlayerMapPosition = function() return nil end, GetMapWorldSize = function() return 6000, 4000 end }
MAP = 1412
WORDS = {}                       -- an object's name in the client's language (none: the English one, as QuestieDB falls back)
OBJ = {}
local function nameOf(id) return WORDS[id] or (OBJ[id] and OBJ[id][1]) or nil end
local function allIds() local o = {}; for id in pairs(OBJ) do o[#o + 1] = id end; table.sort(o); return o end
WORK, WORST, BUILT = 0, 0, 0
function debugprofilestop() return WORK end                      -- one ms a spawns read, nothing else counts
local after = C_Timer.After                                       -- (a frame = one timer run)
C_Timer.After = function(s, fn) return after(s, function() local was = WORK; fn(); WORST = math.max(WORST, WORK - was) end) end
LibQuestieDB = {
    RequireContract = function(n) return n == 1 end,
    Enum = { raceMaskById = {} },
    QuestDB = { GetAllIds = function() return {} end },
    NpcDB = { GetAllIds = function() return {} end, InvalidateCache = function() end },
    ObjectDB = {
        GetAllIds = allIds, name = nameOf, InvalidateCache = function() end,
        spawns = function(id) WORK = WORK + 1; return OBJ[id] and OBJ[id][2] or nil end,
        IdsByName = function(n) local o = {}; for _, id in ipairs(allIds()) do if nameOf(id) == n then o[#o + 1] = id end end; return o[1] and o or nil end,
        BuildNameIndexAsync = function() BUILT = BUILT + 1; coroutine.yield() end,
    },
    Support = { Get = function(k) if k == "ZoneDB" then return { private = { areaIdToUiMapId = { [215] = 1412, [141] = 1438 } } } end end },
    EraToForever = function(a, x, y) if a == 215 then return x * 0.8348 + 7.0075, y * 0.8349 + 13.1539 end return x, y end,
}
'''
# Mulgore (215): Copper Vein, Peacebloom, the starting zone's own three, a mailbox, a forge, two anvils, a chest, a quest's object
WORLD = {
    1731: ('Copper Vein', [(30.5, 40), (35, 60.25)]), 1618: ('Peacebloom', [(31, 41)]),
    562111: ('Poor Copper Vein', [(41.25, 83.73), (61.95, 91.97)]), 656160: ('Wilted Peacebloom', [(44, 80)]),
    656161: ('Stunted Silverleaf', [(46, 82)]), 143984: ('Mailbox', [(46.5, 61)]), 1685: ('Forge', [(47, 60)]),
    1744: ('Anvil', [(48, 60)]), 1748: ('Anvil', [(52, 60)]), 2843: ('Battered Chest', [(50, 50)]),
    613761: ('Spectral Iron Deposit', [(20, 20)]), 439558: ('Cold Iron Deposit', [(21, 21)]), 2912: ('Ambercorn', [(22, 22)]),
}
GERMAN = {1731: 'Kupfervorkommen', 1618: 'Friedensblume', 562111: 'Mageres Kupfervorkommen', 656160: 'Verwelkte Friedensblume',
          656161: 'Verkuemmertes Silberblatt', 143984: 'Briefkasten', 1685: 'Schmiede', 1744: 'Amboss', 1748: 'Amboss', 2843: 'Ramponierte Truhe'}


def lua_objects(world, area=215):
    return 'OBJ = {' + ''.join('[%d] = { "%s", { [%d] = {%s} } },' % (i, n, area, ','.join('{ %s, %s }' % p for p in pts))
                               for i, (n, pts) in world.items()) + '}'


def run(world, words=None, pre='', area=215, game_map=1412):
    """the index and the player's map from [world]: (Lua, the qdbnodes document, the qdbpins document)"""
    more = QDB + lua_objects(world, area) + '\nMAP = %d\n' % game_map
    more += ''.join('WORDS[%d] = "%s"\n' % w for w in (words or {}).items()) + pre
    L = boot(['safety', 'maproom', 'quests'], pre=more)
    L.execute('WowCompanion.questiePins.start(); advance(5)')
    nodes, pins = docs(L, 0, 'qdbnodes'), docs(L, 0, 'qdbpins')
    return L, nodes[-1] if nodes else {}, pins[-1] if pins else {}


def named(d, group):
    """a group's spots as (x, y, the names its bits say)"""
    return sorted((p[0], p[1], tuple(k for i, k in enumerate(d['kinds']) if p[2] >> i & 1)) for p in d.get(group) or [])


def spots(world, *names):
    return sorted((round(x / 100, 4), round(y / 100, 4), (n,)) for n, pts in world.values() if n in names for x, y in pts)


# ---------------------------------------------------------------- 1 the lists
qs = SRC['quests']
check('local QV = "q87"' in qs and "found on issue 742" in qs, '1. Quests.lua says q86 and why')
A = boot(['safety'])
block = qs[qs.index('local QDB_NODES = {'):qs.index('local pins = {}')]
A.execute(block + '\nLISTS = {}; for g, l in pairs(QDB_NODES) do LISTS[g] = l end; for _, t in ipairs(QDB_TOWN) do LISTS[t[1]] = { t[2] } end')
kinds, owner, twice, odd = {}, {}, [], []
for g, l in A.eval('LISTS').items():
    for k in l.values():
        name, ids = (k, []) if isinstance(k, str) else (k[1], [k[i] for i in range(2, len(k) + 1)])
        if name in kinds:
            twice.append(name)
        kinds[name] = (g, ids)
        for i in ids:
            if not (isinstance(i, int) and i > 0):
                odd.append((name, i))
            if i in owner:
                twice.append((i, name, owner[i]))
            owner[i] = name
check(not twice and not odd, '1. every kind and every id once, plain numbers', (twice, odd))
own = {'Poor Copper Vein': ('ore', 562111), 'Chunk of Amber': ('ore', 656332), 'Large Chunk of Amber': ('ore', 656333), 'Heavy Thorium Vein': ('ore', 566779),
       'Stunted Silverleaf': ('herb', 656161), 'Wilted Peacebloom': ('herb', 656160), 'Demonsage': ('herb', 566786), 'Marefoil': ('herb', 566788)}
check(all(n in kinds and kinds[n][0] == g and i in kinds[n][1] for n, (g, i) in own.items()), "1. Forever's own nodes, each in its group", {n: kinds.get(n) for n in own})
check(all(ids for n, (g, ids) in kinds.items() if g != 'chest'), '1. every herb, ore and town kind has its ids', [n for n, (g, i) in kinds.items() if g != 'chest' and not i])
stray = ('Spectral Iron Deposit', 'Cold Iron Deposit', "Fool's Gold Vein", 'Starsilver Vein', 'Greater Moonstone Formation', 'Nightmare Moss', 'Dreamroot', 'Star Lotus', 'Moonroot')
check(not [n for n in stray if n in kinds], "1. a quest's own ore and Season of Discovery's event nodes are not on the list", [n for n in stray if n in kinds])

# ---------------------------------------------------------------- 2 an English game
L, nd, pn = run(WORLD)
check(L.eval('WowCompanion.questiePins.state()') == 'ready' and nd.get('m') == 1412, '2. the index is built and the map sent', nd)
check(named(nd, 'ore') == spots(WORLD, 'Copper Vein', 'Poor Copper Vein'), '2. ore: the old vein and the starting zone\'s own, by name', named(nd, 'ore'))
check(named(nd, 'herb') == spots(WORLD, 'Peacebloom', 'Wilted Peacebloom', 'Stunted Silverleaf'), '2. herbs the same', named(nd, 'herb'))
check(named(nd, 'chest') == spots(WORLD, 'Battered Chest'), '2. a chest by its name, as before', named(nd, 'chest'))
check(pn.get('obj') == {'mail': [[0.465, 0.61]], 'forge': [[0.47, 0.6]], 'anvil': [[0.48, 0.6], [0.52, 0.6]]}, '2. the mailbox, the forge, the anvils', pn.get('obj'))
check(set(nd.get('kinds', [])) == {'Copper Vein', 'Poor Copper Vein', 'Peacebloom', 'Wilted Peacebloom', 'Stunted Silverleaf', 'Battered Chest'},
      '2. no quest object, no other object', nd.get('kinds'))

# ---------------------------------------------------------------- 3 a game in another language
G, gn, gp = run(WORLD, GERMAN)
check(named(gn, 'ore') == named(nd, 'ore') and named(gn, 'herb') == named(nd, 'herb'), '3. translated names: the same ore and herbs', (named(gn, 'ore'), named(gn, 'herb')))
check(gp.get('obj') == pn.get('obj'), '3. ... and the same mailbox, forge and anvils', gp.get('obj'))

# ---------------------------------------------------------------- 4 the name as the second way
LATER = {1731: ('Copper Vein', [(30, 40)]), 999001: ('Copper Vein', [(40, 40)]), 999002: ('Mailbox', [(45, 45)]), 143984: ('Mailbox', [(55, 45)])}
M, md, mp = run(LATER)
check(named(md, 'ore') == spots(LATER, 'Copper Vein') and mp['obj']['mail'] == [[0.55, 0.45], [0.45, 0.45]], '4. an id newer than the list is found by its name',
      (named(md, 'ore'), mp.get('obj')))
M.execute('READS = 0; local f = LibQuestieDB.ObjectDB.spawns; LibQuestieDB.ObjectDB.spawns = function(id) if id == 1731 then READS = READS + 1 end return f(id) end; '
          'WowCompanion.questiePins.reset(); WowCompanion.questiePins.start(); advance(5)')
check(M.eval('READS') == 2, '4. an id both ways find is read once for the index and once for the map', M.eval('READS'))

# ---------------------------------------------------------------- 5 an old QuestieDB
O, od, op = run({k: v for k, v in WORLD.items() if k < 300000}, pre='LibQuestieDB.ObjectDB.BuildNameIndexAsync = nil\n')
check(named(od, 'ore') == spots(WORLD, 'Copper Vein') and named(od, 'herb') == spots(WORLD, 'Peacebloom') and op.get('obj') == pn.get('obj')
      and named(od, 'chest') == named(nd, 'chest'), '5. without the newer ids: what it knows', (od, op.get('obj')))
N, nn, np = run(WORLD, pre='LibQuestieDB.ObjectDB.BuildNameIndexAsync, LibQuestieDB.ObjectDB.IdsByName = nil, nil\n')
check(named(nn, 'ore') == named(nd, 'ore') and np.get('obj') == pn.get('obj'), '5. without a name index at all: the ids alone', nn)
check(not list(O.eval('ERRS').values()) and not list(N.eval('ERRS').values()), '5. no error', (list(O.eval('ERRS').values()), list(N.eval('ERRS').values())))

# ---------------------------------------------------------------- 6 more kinds than one document has bits for
full = {}
for n, (g, ids) in kinds.items():
    if g in ('herb', 'ore'):
        i = len(full)
        full[ids[0]] = (n, [(5 + i % 9 * 10, 5 + i // 9 * 10)])
F, fd, _ = run(full, area=141, game_map=1438)
masks = [p[2] for g in ('herb', 'ore') for p in fd.get(g) or []]
n_of = {g: sum(1 for k, (gg, _) in kinds.items() if gg == g) for g in ('herb', 'ore')}
check(n_of['herb'] + n_of['ore'] > 30 and len(fd['kinds']) == 30, '6. 30 names at most', (n_of, len(fd.get('kinds', []))))
check({g: len(fd[g]) for g in ('herb', 'ore')} == n_of, '6. every spot goes out, in its own group', {g: len(fd[g]) for g in ('herb', 'ore')})
check(max(masks) == 2 ** 29 and masks.count(0) == sum(n_of.values()) - 30, '6. the rest carry no name (0), no bit past the 30th', (max(masks), masks.count(0)))

# ---------------------------------------------------------------- 7 the 4 ms a frame
check(4 < L.eval('WORST') <= 5 and L.eval('WORK') > 100 and L.eval('BUILT') == 1, '7. never more than one read past 4 ms in a frame', (L.eval('WORST'), L.eval('WORK')))

# ---------------------------------------------------------------- 8 no trace
check(not [x for w in (L, G, M, F) for x in list(w.eval('SPY').values()) + list(w.eval('ERRS').values()) + list(w.eval('VIOL').values())], '8. no trace, no errors',
      [list(w.eval('ERRS').values()) for w in (L, G, M, F)])
check(not re.search(r'SetCVar|SetBinding|CreateMacro', qs[qs.index('local function pinsIndexBody'):qs.index('local function pinsStart')]), '8. the pass sets nothing')

# ---------------------------------------------------------------- 9 the spots as they are
L.execute('''
LibQuestieDB.NpcDB.name = function(id) return id == 2955 and "Plainstrider" or id == 2993 and "Baine Bloodhoof" or nil end
LibQuestieDB.NpcDB.spawns = function(id) return id == 2955 and { [215] = { { 50.25, 70.5 } } } or id == 2993 and { [215] = { { 46.67, 63.38 } } } or nil end
LibQuestieDB.QuestDB.objectives = function() return { { { 2955 } } } end
LibQuestieDB.QuestDB.finishedBy = function() return { { 2993 } } end
DOC = { mapID = 1412, list = { { id = 747, watch = 0, obj = { { t = "Plainstrider slain: 0/7" } } } } }
WowCompanion.questieAttach(DOC); Q = DOC.list[1].qdb or { obj = { {} }, turnin = { {} } }
''')
spot = (L.eval('Q.obj[1].x'), L.eval('Q.obj[1].y'), L.eval('Q.turnin[1].x'), L.eval('Q.turnin[1].y'))
check(spot == (0.5025, 0.705, 0.4667, 0.6338), "9. a quest's objective and turn-in stand where QuestieDB says", spot)
check(not re.search(r'\.EraToForever\b', qs), '9. no read of its goes through EraToForever')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

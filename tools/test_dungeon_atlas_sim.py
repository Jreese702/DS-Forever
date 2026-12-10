"""THE DUNGEON ATLAS (feat/dungeon-atlas, dg2), off-device: the REAL add-on files under tools/wowstub.py's game.

    python -B tools/test_dungeon_atlas_sim.py

The user's picks (2026-12-07): a Dungeons mode in the Map room that opens on its own when the player enters a dungeon; the floor follows
the subzone; bosses ticked from the game's own events; QuestieDB quests per dungeon when present. Proves: (1) Map.lua's "dungeon" document on entering (inst, id, name, zone, sub), a new one on a subzone
change, none for no change; (2) a boss kill from ENCOUNTER_END (success only) and BOSS_KILL counted once; a failed pull and a secret value
count nothing; (3) leaving and coming back to the same dungeon keeps the kills, another dungeon starts over; (4) no Encounter Journal
probe (its code 39 is the tooltip's stick hold since Book b107); (5) Quests' "qdbdq" document from a stubbed QuestieDB: the quests of the atlas's dungeon areas only; (6) no trace: no CVar / binding /
macro, nothing blocked. Needs lupa. Exit code 1 on any failure."""
import sys

from wowstub import SRC, boot, docs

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


# the instance the stubbed game says the player is in
INST = r'''
WHERE = { inst = false, kind = "none", name = "Westfall", map = 0, zone = "Westfall", sub = "Sentinel Hill" }
function IsInInstance() return WHERE.inst, WHERE.kind end
function GetInstanceInfo() return WHERE.name, WHERE.kind, 1, "Normal", 5, 0, false, WHERE.map end
function GetZoneText() return WHERE.zone end
function GetSubZoneText() return WHERE.sub end
function goto(inst, kind, name, map, zone, sub) WHERE = { inst = inst, kind = kind, name = name, map = map, zone = zone, sub = sub } end
'''

mp, bk, qs = SRC['maproom'], SRC['book'], SRC['quests']
# ---------------------------------------------------------------- (0) the tags
check('WC.dungeonInit = function()' in mp and 'V = "dg2"' in mp, '0. Map.lua: the dungeon block, dg2')
check('WC.qdbDungeonQuests = function()' in qs and 'type = "qdbdq"' in qs, '0. Quests: the qdbdq document')

# ---------------------------------------------------------------- (1) entering, the floor follows the subzone
L = boot(['safety', 'maproom'], pre=INST)


def dung(n0=0):
    return docs(L, n0, 'dungeon')


check(L.eval('WowCompanion.dungeon.V') == 'dg2', '1. WC.dungeon is up')
L.execute('goto(true, "party", "The Deadmines", 36, "The Deadmines", "Mast Room"); fire("PLAYER_ENTERING_WORLD", false, false)')
d = dung()
check(len(d) == 1 and d[0].get('ev') == 'enter' and d[0].get('inst') == 1 and d[0].get('id') == 36 and d[0].get('dn') == 'The Deadmines'
      and d[0].get('sub') == 'Mast Room' and d[0].get('it') == 'party' and d[0].get('kn') == 0, '1. entering: one "enter" document', d)
n = len(dung())
L.execute('WHERE.sub = "Goblin Foundry"; fire("ZONE_CHANGED_INDOORS")')
d = dung()
check(len(d) == n + 1 and d[-1].get('sub') == 'Goblin Foundry' and d[-1].get('ev') == 'zone', '1. a new subzone: a "zone" document', d[-1:])
n = len(dung())
L.execute('fire("ZONE_CHANGED"); fire("ZONE_CHANGED_INDOORS")')
check(len(dung()) == n, '1. no change: nothing sent')

# ---------------------------------------------------------------- (2) boss kills
n = len(dung())
L.execute('fire("ENCOUNTER_END", 2741, "Rhahk\'Zor", 1, 5, 1)')
d = dung()
check(len(d) == n + 1 and d[-1].get('ev') == 'kill' and d[-1].get('kn') == 1 and d[-1].get('k') == [{'e': 2741, 'n': "Rhahk'Zor"}],
      '2. ENCOUNTER_END success: a "kill" document, the boss in k', d[-1:])
n = len(dung())
L.execute('fire("BOSS_KILL", 2741, "Rhahk\'Zor")')
check(len(dung()) == n, '2. BOSS_KILL for the same boss: counted once')
L.execute('fire("ENCOUNTER_END", 2742, "Sneed", 1, 5, 0)')
check(len(dung()) == n, '2. a failed pull (success 0): nothing')
L.execute('fire("ENCOUNTER_END", SECRETV, SECRETV, 1, 5, 1)')
check(len(dung()) == n and L.eval('WowCompanion.dungeon.kn') == 1, '2. a secret id and name: nothing counted')
L.execute('fire("BOSS_KILL", 2742, "Sneed")')
d = dung()
check(len(d) == n + 1 and d[-1].get('kn') == 2 and [k.get('n') for k in d[-1].get('k')] == ["Rhahk'Zor", 'Sneed'],
      '2. BOSS_KILL alone counts a kill', d[-1:])

# ---------------------------------------------------------------- (3) a run's kills
n = len(dung())
L.execute('goto(false, "none", "Westfall", 0, "Westfall", "Moonbrook"); fire("ZONE_CHANGED_NEW_AREA")')
d = dung()
check(len(d) == n + 1 and d[-1].get('ev') == 'leave' and d[-1].get('inst') == 0 and d[-1].get('kn') == 2, '3. leaving: "leave", kills kept', d[-1:])
L.execute('goto(true, "party", "The Deadmines", 36, "The Deadmines", "Mast Room"); fire("PLAYER_ENTERING_WORLD", false, false)')
d = dung()
check(d[-1].get('ev') == 'enter' and len(d[-1].get('k')) == 2, '3. back into the same dungeon: the kills kept (a run back)', d[-1:])
L.execute('goto(true, "party", "The Stockade", 34, "The Stockade", ""); fire("PLAYER_ENTERING_WORLD", false, false)')
d = dung()
check(d[-1].get('id') == 34 and d[-1].get('k') in ([], {}) and d[-1].get('kn') == 2, '3. another dungeon: a new run (no kills)', d[-1:])
L.execute('fire("BOSS_KILL", 1, "Targorr the Dread")')
d = dung()
check(len(d[-1].get('k')) == 1 and d[-1]['k'][0].get('n') == 'Targorr the Dread', '3. the new run counts its own', d[-1:])
check(not lst(L, 'SPY') and not lst(L, 'ERRS'), '3. no trace, no errors', lst(L, 'SPY') + lst(L, 'ERRS'))

# ---------------------------------------------------------------- (4) no Encounter Journal probe (the 1613 rework)
# the branch's test-only probe ran on Book's fourth-page code 39; while the atlas was out that code went to the tooltip's stick hold
# (Book b107), so the probe is not carried: nothing in Map.lua or Book.lua calls the journal
check(L.eval('WowCompanion.ejProbe') is None and 'EJ_' not in mp and 'ejProbe' not in bk, '4. no Encounter Journal probe (code 39 is the tooltip hold)')
check('P2.P4[39] = function() P2.p4t = GetTime() end' in bk, '4. Book: code 39 stays the tooltip hold')

# ---------------------------------------------------------------- (5) QuestieDB's quests per dungeon
QDB = r'''
QROWS = {
    [214] = { name = "Red Silk Bandanas", z = 40, ql = 17, rl = 14 },
    [166] = { name = "The Defias Brotherhood", z = 1581, ql = 22, rl = 14 },
    [2040] = { name = "Underground Assault", z = 1581, ql = 20, rl = 15 },
    [386] = { name = "What Comes Around...", z = 717, ql = 25, rl = 22 },
    [9999] = { name = "Elsewhere", z = -101, ql = 10, rl = 1 },
}
local function f(k) return function(id) local r = QROWS[id]; return r and r[k] end end
LibQuestieDB = {
    RequireContract = function(n) return n == 1 end,
    QuestDB = { GetAllIds = function() local o = {}; for id in pairs(QROWS) do o[#o + 1] = id end; table.sort(o); return o end,
                zoneOrSort = f("z"), name = f("name"), questLevel = f("ql"), requiredLevel = f("rl") },
    NpcDB = { GetAllIds = function() return {} end },
    ObjectDB = { GetAllIds = function() return {} end, IdsByName = function() return {} end },
    Support = { Get = function(k) if k == "ZoneDB" then return { private = { areaIdToUiMapId = { [40] = 1436, [1581] = 1436 } } } end end },
    EraToForever = function(a, x, y) return x, y end,
}
'''
Q = boot(['safety', 'maproom', 'quests'], pre=INST + QDB)
check(Q.eval('WowCompanion.questiePins ~= nil'), '5. Quests loaded')
Q.execute('WowCompanion.questiePins.start(); advance(5)')
dq = docs(Q, 0, 'qdbdq')
check(Q.eval('WowCompanion.questiePins.state()') == 'ready' and len(dq) == 1, '5. the index built: one qdbdq document',
      [Q.eval('WowCompanion.questiePins.state()'), dq, lst(Q, 'ERRS')])
a = dq[0].get('a', {}) if dq else {}
check(dq and dq[0].get('v') == 'q85', '5. tagged q85 (q77 before the 1610 merge, q80 in it, q82 in 1613, q84 dj-pad)', dq[:1])
check(sorted(a.keys()) == ['1581', '717'], '5. only the atlas\'s dungeon areas (the Deadmines, the Stockade)', a)
check(sorted(map(tuple, a.get('1581', []))) == [(166, 'The Defias Brotherhood', 22, 14), (2040, 'Underground Assault', 20, 15)],
      '5. each quest: id, name, quest level, required level', a.get('1581'))
check(not lst(Q, 'SPY'), '5. no trace', lst(Q, 'SPY'))
Q2 = boot(['safety', 'maproom', 'quests'], pre=INST)
Q2.execute('WowCompanion.questiePins.start(); advance(5)')
check(not docs(Q2, 0, 'qdbdq') and Q2.eval('WowCompanion.questiePins.state()') == 'off', '5. no QuestieDB: no document')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

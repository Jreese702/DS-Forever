"""THE DUNGEON ATLAS'S DATA (feat/dungeon-atlas; the 1613 runtime split): companion/app/src/main/assets/dungeons/dungeons.json, checked
without the game.

    python -B tools/test_dungeon_atlas_data.py

The user's pick after the zero-art check flagged the file: "Rework the atlas so those names are read from the player's own game files at
runtime" (then: "Start the atlas"). Proves: (0) THE SPLIT: the shipped file carries none of the runtime-only fields (no dungeon name, no
map, no area / areas, no floor subzone names, no "seen"; each dungeon only the keys the build tool ships) and no string of the old
game-derived table (its dungeon and subzone names); (1) the shape (id, QuestieDB's zone ids qz, kind, floors, bosses, entrances);
(2) the 19 Classic dungeons and Forever's 7 confirmed ones, each once; (3) a wing of several carries its WMOAreaTable keys (numbers only),
each key on one wing, every boss's floor exists, the level ranges are sane; (4) the pins: each is a position or "unplaced" (nothing
guessed); (5) Map.lua's WC.dungeon.AREAS is exactly the JSON's qz, a set (no map ids); (6) the header credits the sources (QuestieDB
GPL-3, cMaNGOS GPL-2), says the game's names are read at runtime and nothing is guessed; (7) LF, one dungeon a line.
(tools/dungeon_atlas_build.py --check re-reads the game's own tables when the game is on this PC: every dungeon lands on its map.)
Exit code 1 on any failure."""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JSONP = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'dungeons', 'dungeons.json')
MAPLUA = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion', 'Map.lua')

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


raw = open(JSONP, 'rb').read()
doc = json.loads(raw.decode('utf-8'))
DS = doc['dungeons']
CLASSIC = {'rfc', 'wc', 'dm', 'sfk', 'bfd', 'stocks', 'gnomer', 'rfk', 'sm', 'rfd', 'ulda', 'zf', 'mara', 'st', 'brd', 'brs', 'dire',
           'scholo', 'strat'}
FOREVER = {'dfc', 'andorhal', 'kcrypts', 'dalaran', 'lordaeron', 'wetdig', 'thanes'}
SHIPPED_KEYS = ('id', 'qz', 'lv', 'kind', 'floors', 'bosses', 'bossOrder', 'ent', 'rares', 'objects')
SHIPPED_FLOOR_KEYS = {'id', 'name', 'w'}
RUNTIME_ONLY = ('map', 'area', 'areas', 'name', 'seen', 'sub')
# names from the old, game-derived table (the game's Map / AreaTable / WMOAreaTable): none may ship again
GAME_NAMES = ['Ragefire Chasm', 'Wailing Caverns', 'The Deadmines', 'Shadowfang Keep', 'Blackfathom Deeps', 'The Stockade', 'Gnomeregan',
              'Razorfen Kraul', 'Scarlet Monastery', 'Razorfen Downs', 'Uldaman', "Zul'Farrak", 'Maraudon', "The Temple of Atal'Hakkar",
              'Blackrock Depths', 'Blackrock Spire', 'Dire Maul', 'Scholomance', 'Stratholme', 'Demon Fall Canyon', 'Karazhan Crypts',
              'City of Dalaran', 'Ruins of Lordaeron', 'Excavation Site: Wetlands', 'The Hall of Thanes', 'The Burning of Andorhal',
              'Mast Room', 'Goblin Foundry', 'Chamber of Atonement', 'Athenaeum', 'Hall of Champions', "Crusader's Chapel",
              'The Wicked Grotto', 'Hall of Blackhand', 'Eldreth Row', 'Main Gate', 'Service Entrance', 'Sanctum of the Fallen God',
              'Hordemar City', 'Detention Block', 'Train Depot', 'Cavern of Mists', 'Library', 'Armory', 'Cathedral']

# ---------------------------------------------------------------- (0) the split: nothing runtime-only ships
leak = []
for d in DS:
    if tuple(d.keys()) != SHIPPED_KEYS:
        leak.append('%s: keys %s' % (d.get('id'), [k for k in d if k not in SHIPPED_KEYS] or list(d)))
    for k in RUNTIME_ONLY:
        if k in d:
            leak.append('%s: %s' % (d.get('id'), k))
    for f in d.get('floors', []):
        if set(f) - SHIPPED_FLOOR_KEYS:
            leak.append('%s floor %s: %s' % (d.get('id'), f.get('id'), sorted(set(f) - SHIPPED_FLOOR_KEYS)))
check(not leak, '0. no runtime-only field ships (no name, map, area(s), seen, subzone names)', leak[:10])


def strings_in(v, out):
    """every string value (and key) under [v]"""
    if isinstance(v, str):
        out.add(v)
    elif isinstance(v, list):
        for x in v:
            strings_in(x, out)
    elif isinstance(v, dict):
        for k, x in v.items():
            out.add(k)
            strings_in(x, out)
    return out


strings = strings_in(DS, set())
hits = sorted(n for n in GAME_NAMES if n in strings)
check(not hits, '0. none of the old table\'s game names is in the file', hits)
check(not re.search(r'"(map|area|areas|sub|seen)"\s*:', raw.decode('utf-8')), '0. no "map" / "area" / "areas" / "sub" / "seen" key anywhere')

# ---------------------------------------------------------------- (1) the shape
check(doc.get('version') == 2 and isinstance(DS, list) and len(DS) == 26, '1. version 2, 26 dungeons', [doc.get('version'), len(DS)])
bad = []
for d in DS:
    ok = (isinstance(d.get('id'), str) and re.fullmatch(r'[a-z0-9]+', d['id'])
          and isinstance(d.get('qz'), list) and d['qz'] and all(isinstance(a, int) and a > 0 for a in d['qz'])
          and d.get('kind') in ('classic', 'forever')
          and isinstance(d.get('floors'), list) and d['floors']
          and isinstance(d.get('bosses'), list) and d.get('bossOrder') in ('ours', 'unknown')
          and isinstance(d.get('ent'), list)
          and (d.get('lv') is None or (isinstance(d['lv'], list) and len(d['lv']) == 2)))
    if not ok:
        bad.append(d.get('id'))
check(not bad, '1. every dungeon has the fields', bad)
ids = [d['id'] for d in DS]
qz = [a for d in DS for a in d['qz']]
check(len(set(ids)) == len(ids) and len(set(qz)) == len(qz), '1. ids unique, each QuestieDB zone id in one dungeon')

# ---------------------------------------------------------------- (2) the Classic dungeons, Forever's confirmed ones
check({d['id'] for d in DS if d['kind'] == 'classic'} == CLASSIC, '2. the 19 Classic dungeons', sorted({d['id'] for d in DS if d['kind'] == 'classic'} ^ CLASSIC))
check({d['id'] for d in DS if d['kind'] == 'forever'} == FOREVER, '2. Forever\'s 7 confirmed dungeons (an unlisted one gets its page from the runtime read)')

# ---------------------------------------------------------------- (3) floors and their keys, bosses, levels
probs = []
for d in DS:
    fids = [f['id'] for f in d['floors']]
    if len(set(fids)) != len(fids):
        probs.append('%s: floor ids twice' % d['id'])
    keys = [k for f in d['floors'] for k in f.get('w', [])]
    if len(set(keys)) != len(keys):
        probs.append('%s: a subzone key on two floors' % d['id'])
    if not all(isinstance(k, int) and k > 0 for k in keys):
        probs.append('%s: a key that is not a row id' % d['id'])
    if len(d['floors']) == 1:
        if 'name' in d['floors'][0] or 'w' in d['floors'][0]:
            probs.append('%s: one floor named or keyed (the dungeon\'s own name shows, read at runtime)' % d['id'])
    else:
        for f in d['floors']:
            if not isinstance(f.get('name'), str) or not f['name']:
                probs.append('%s: floor %s unnamed' % (d['id'], f['id']))
    names = [b['n'] for b in d['bosses']]
    if len(set(names)) != len(names):
        probs.append('%s: a boss twice' % d['id'])
    for b in d['bosses']:
        if b.get('f') not in fids:
            probs.append('%s: boss %s on no floor (%s)' % (d['id'], b.get('n'), b.get('f')))
    if d['kind'] == 'classic' and (not d['bosses'] or d['bossOrder'] != 'ours'):
        probs.append('%s: a Classic dungeon with no boss order' % d['id'])
    lv = d.get('lv')
    if lv is not None and not (isinstance(lv[0], int) and isinstance(lv[1], int) and 1 <= lv[0] <= lv[1] <= 70):
        probs.append('%s: level range %s' % (d['id'], lv))
    if d['kind'] == 'classic' and lv is None:
        probs.append('%s: a Classic dungeon with no level range' % d['id'])
    for e in d['ent']:
        if not (isinstance(e.get('m'), int) and 0 <= e.get('x', -1) <= 1 and 0 <= e.get('y', -1) <= 1):
            probs.append('%s: entrance %s' % (d['id'], e))
check(not probs, '3. floors, keys, bosses, levels, entrances sane', probs)
multi = {d['id']: [f['id'] for f in d['floors']] for d in DS if len(d['floors']) > 1}
check(multi == {'sm': ['gy', 'lib', 'arm', 'cath'], 'mara': ['orange', 'purple', 'inner'], 'st': ['upper', 'lower'],
                'brs': ['lower', 'upper'], 'dire': ['east', 'west', 'north'], 'strat': ['live', 'undead']}, '3. the six dungeons of several wings', multi)
check(all(f.get('w') for d in DS for f in d['floors'] if d['id'] in multi and not (d['id'] == 'dire' and f['id'] != 'west')),
      '3. each of their wings keyed (Dire Maul east / north: no subzone of their own)')
check(all(d['ent'] for d in DS if d['kind'] == 'classic'), '3. every Classic dungeon has an entrance pin',
      [d['id'] for d in DS if d['kind'] == 'classic' and not d['ent']])


# ---------------------------------------------------------------- (4) pins: a position or "unplaced"
def pin_ok(p):
    if p == 'unplaced':
        return True
    return isinstance(p, dict) and all(isinstance(p.get(k), (int, float)) for k in ('x', 'y'))


pp, missing, placed, unplaced = [], [], 0, 0
for d in DS:
    for kind in ('bosses', 'rares', 'objects'):
        if not isinstance(d.get(kind), list):
            missing.append('%s %s' % (d['id'], kind))
            continue
        for t in d[kind]:
            if 'pin' not in t:
                missing.append('%s %s %s' % (d['id'], kind, t.get('n')))
            elif not pin_ok(t['pin']):
                pp.append('%s %s %s' % (d['id'], kind, t.get('n')))
            elif t['pin'] == 'unplaced':
                unplaced += 1
            else:
                placed += 1
check(not missing, '4. every boss, rare and object has a pin (placed or "unplaced"), rares and objects lists', missing[:10])
check(not pp, '4. every pin a position or "unplaced"', pp)
print('NOTE pins: %d placed, %d unplaced' % (placed, unplaced))
noclassic = [d['id'] for d in DS if d['kind'] == 'classic' and not any(b.get('pin') not in (None, 'unplaced') for b in d['bosses'])]
check(not noclassic, '4. every Classic dungeon has placed bosses (cMaNGOS, built with --cmangos)', noclassic)
check(placed >= 150, '4. the cMaNGOS pins are in (153 at the build of 2026-12-07)', placed)

# ---------------------------------------------------------------- (5) Map.lua's areas: QuestieDB's ids, a set
lua = open(MAPLUA, encoding='utf-8').read()
m = re.search(r'D\.AREAS = \{(.*?)\}\n', lua, re.S)
pairs = re.findall(r'\[(\d+)\] = (\w+)', m.group(1)) if m else []
check(pairs and all(v == 'true' for _, v in pairs), '5. Map.lua\'s WC.dungeon.AREAS is a set (no map ids)', [p for p in pairs if p[1] != 'true'][:5])
check(sorted(int(a) for a, _ in pairs) == sorted(qz), '5. Map.lua\'s WC.dungeon.AREAS == the JSON\'s qz',
      sorted(set(int(a) for a, _ in pairs) ^ set(qz))[:10])

# ---------------------------------------------------------------- (6) the header
ab = ' '.join(doc.get('about', []))
check('QuestieDB' in ab and 'GPL-3' in ab and 'cMaNGOS' in ab and 'GPL-2' in ab, '6. the sources credited')
check('No game data here' in ab and 'at runtime' in ab and 'own game files' in ab, '6. the game\'s names are read at runtime')
check("'unplaced'" in ab and 'nothing is guessed' in ab, '6. "unplaced", nothing guessed')

# ---------------------------------------------------------------- (7) the file
check(b'\r\n' not in raw and raw.endswith(b'\n'), '7. LF')
lines = raw.decode('utf-8').split('\n')
check(sum(1 for x in lines if x.startswith('    {"id": ')) == len(DS), '7. one dungeon a line')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

"""THE DUNGEON ATLAS'S DATA (feat/dungeon-atlas): companion/app/src/main/assets/dungeons/dungeons.json, checked without the game.

    python -B tools/test_dungeon_atlas_data.py

Proves: (1) the shape (every dungeon's id, map, area, name, kind, floors, bosses, entrances); (2) the 19 Classic dungeons, each map once;
(3) each subzone names one floor of its dungeon only, every boss's floor exists, the level ranges are sane; (4) the pins: each is a
position or "unplaced" (nothing guessed); (5) Map.lua's WC.dungeon.AREAS is exactly the JSON's areas (Quests' q77 groups QuestieDB's quests
by them); (6) the header credits the sources (the game, QuestieDB GPL-3, cMaNGOS GPL-2) and says nothing is guessed; (7) LF, one dungeon a
line. (tools/dungeon_atlas_build.py --check re-reads the game's own tables when the game is on this PC.) Exit code 1 on any failure."""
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
CLASSIC = {33, 34, 36, 43, 47, 48, 70, 90, 109, 129, 189, 209, 229, 230, 289, 329, 349, 389, 429}

# ---------------------------------------------------------------- (1) the shape
check(doc.get('version') == 1 and isinstance(DS, list) and len(DS) >= 28, '1. version 1, at least 28 dungeons', len(DS))
bad = []
for d in DS:
    ok = (isinstance(d.get('id'), str) and re.fullmatch(r'[a-z0-9]+', d['id'])
          and isinstance(d.get('map'), int) and d['map'] > 0 and isinstance(d.get('area'), int) and d['area'] > 0
          and isinstance(d.get('areas'), list) and all(isinstance(a, int) for a in d['areas'])
          and isinstance(d.get('name'), str) and d['name'] and d.get('kind') in ('classic', 'forever')
          and isinstance(d.get('seen'), bool) and isinstance(d.get('floors'), list) and d['floors']
          and isinstance(d.get('bosses'), list) and d.get('bossOrder') in ('ours', 'unknown')
          and isinstance(d.get('ent'), list)
          and (d.get('lv') is None or (isinstance(d['lv'], list) and len(d['lv']) == 2)))
    if not ok:
        bad.append(d.get('id'))
check(not bad, '1. every dungeon has the fields', bad)
ids = [d['id'] for d in DS]
maps = [d['map'] for d in DS]
check(len(set(ids)) == len(ids) and len(set(maps)) == len(maps), '1. ids and maps unique')

# ---------------------------------------------------------------- (2) the Classic dungeons
cl = {d['map'] for d in DS if d['kind'] == 'classic'}
check(cl == CLASSIC, '2. the 19 Classic dungeons, each map once', sorted(cl ^ CLASSIC))
check(all(d['seen'] for d in DS if d['kind'] == 'classic'), '2. every Classic dungeon listed (seen)')
fv = [d for d in DS if d['kind'] == 'forever']
check(len([d for d in fv if d['seen']]) >= 7, '2. Forever\'s confirmed dungeons listed', [d['id'] for d in fv if d['seen']])
check(all(d['map'] not in CLASSIC for d in fv), '2. no Forever dungeon on a Classic map')

# ---------------------------------------------------------------- (3) floors, subzones, bosses, levels
probs = []
for d in DS:
    fids = [f['id'] for f in d['floors']]
    if len(set(fids)) != len(fids):
        probs.append('%s: floor ids twice' % d['id'])
    subs = [s for f in d['floors'] for s in f.get('sub', [])]
    if len(set(subs)) != len(subs):
        probs.append('%s: a subzone on two floors' % d['id'])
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
check(not probs, '3. floors, subzones, bosses, levels, entrances sane', probs)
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

# ---------------------------------------------------------------- (5) Map.lua's areas
lua = open(MAPLUA, encoding='utf-8').read()
m = re.search(r'D\.AREAS = \{(.*?)\}\n', lua, re.S)
lua_areas = {int(a): int(b) for a, b in re.findall(r'\[(\d+)\] = (\d+)', m.group(1))} if m else {}
js_areas = {}
for d in DS:
    for a in [d['area']] + d['areas']:
        js_areas[a] = d['map']
check(lua_areas == js_areas, '5. Map.lua\'s WC.dungeon.AREAS == the JSON\'s areas',
      sorted(set(lua_areas.items()) ^ set(js_areas.items()))[:10])
check(len(js_areas) == sum(1 + len(d['areas']) for d in DS), '5. no area in two dungeons')

# ---------------------------------------------------------------- (6) the header
ab = ' '.join(doc.get('about', []))
check('QuestieDB' in ab and 'GPL-3' in ab and 'cMaNGOS' in ab and 'GPL-2' in ab and "game's own" in ab, '6. the sources credited')
check("'unplaced'" in ab and 'nothing is guessed' in ab, '6. "unplaced", nothing guessed')

# ---------------------------------------------------------------- (7) the file
check(b'\r\n' not in raw and raw.endswith(b'\n'), '7. LF')
lines = raw.decode('utf-8').split('\n')
check(sum(1 for x in lines if x.startswith('    {"id": ')) == len(DS), '7. one dungeon a line')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

"""THE GAME'S OWN DUNGEON MAPS' RECIPE (1616; the user, 2026-12-08: "I dont understand why we are drawing the dungeon maps at all? Can't
we just use the in game map files???", then "Yes, build it"): companion/app/src/main/assets/harvest/dungeonmap.json, checked without
the game.

    python -B tools/test_dungeon_map_recipe.py

Proves: (0) NUMBERS ONLY: no string in it but our own "about" (no name, no texture path: the zero-art check's ruling; the device reads
every name from the player's own files), only the keys the tool writes; (1) the 26 Classic dungeon / raid maps with art, Caverns of
Time left out (the research's join pairs it with a later dungeon), 68 floors, Dire Maul's six grouped floors in the game's order;
(2) each floor: a 1002 x 668 picture of 12 tiles of 256 px, every (row, col) of the 4 x 3 grid once, fileDataIDs positive and unique;
its world box the picture's 3:2, top > bottom, left > right; its rooms' keys positive and its rooms' boxes ordered; (3) the pins of the
shipped atlas that the tool's floor rule must place (the PC check's cases) land in their floor's box; (4) LF, one floor a line;
(5) the zero-art check allows the recipe (assets/harvest/<name>.json); (6) tools/dungeon_map_recipe.py --check rebuilds it byte for
byte when its sources are on this PC (the research files, the game's tables, the Forever client), else says it skipped.
Exit code 1 on any failure."""
import json
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RECIPE = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'harvest', 'dungeonmap.json')
ATLAS = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'dungeons', 'dungeons.json')
FIXTURE = os.path.join(ROOT, 'dsforever', 'src', 'test', 'resources', 'dungeon-fixtures', 'runtime.json')
CHECK_ART = os.path.join(ROOT, 'companion', 'tools', 'harvest', 'check_apk_art.sh')
TOOL = os.path.join(ROOT, 'tools', 'dungeon_map_recipe.py')

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


raw = open(RECIPE, 'rb').read()
doc = json.loads(raw.decode('utf-8'))
D = doc['dungeons']
FLOOR_KEYS = {'ui', 'w', 'h', 'tile', 'tiles', 'box', 'wmo', 'g'}

# ---------------------------------------------------------------- (0) numbers only
strings = []


def walk(v, path):
    if isinstance(v, dict):
        for k, x in v.items():
            walk(x, path + '.' + k)
    elif isinstance(v, list):
        for i, x in enumerate(v):
            walk(x, '%s[%d]' % (path, i))
    elif isinstance(v, str):
        strings.append(path)


walk({k: v for k, v in doc.items() if k != 'about'}, '')
check(not strings, '0. no string but "about"', strings[:5])
check(set(doc) == {'about', 'v', 'dungeons'}, '0. top keys', sorted(doc))
check(all(re.fullmatch(r'\d+', k) for k in D), '0. dungeons keyed by map id')
check(all(set(d) <= {'floors', 'hand'} and 'floors' in d for d in D.values()), '0. a dungeon is its floors (and our hand placements)')
check(all(set(f) <= FLOOR_KEYS for d in D.values() for f in d['floors']), '0. floor keys')
check(not re.search(r'(?i)\.blp|interface[\\/]|worldmap[\\/]', raw.decode('utf-8')), '0. no texture path')
check('numbers only' in doc['about'] and 'read on the device' in doc['about'], '0. the about says so')

# ---------------------------------------------------------------- (1) the set
check(len(D) == 26, '1. 26 dungeon maps', len(D))
check('269' not in D, '1. Caverns of Time left out')
check(sum(len(d['floors']) for d in D.values()) == 68, '1. 68 floors')
check([f['ui'] for f in D['429']['floors']] == [235, 236, 237, 238, 239, 240], '1. Dire Maul: six floors in order')
check([f['ui'] for f in D['189']['floors']] == [302, 303, 304, 305], '1. Scarlet Monastery: four wings')
check(set(D) >= {'36', '43', '189', '230', '289', '429'}, '1. the checked dungeons are in it')

# ---------------------------------------------------------------- (2) each floor
uis = [f['ui'] for d in D.values() for f in d['floors']]
check(len(uis) == len(set(uis)), '2. each uiMap once')
grid = {(r, c) for r in range(3) for c in range(4)}
bad = []
for m, d in D.items():
    for f in d['floors']:
        t = f['tiles']
        if (f['w'], f['h'], f['tile']) != (1002, 668, 256) or {(a, b) for a, b, _ in t} != grid or len(t) != 12 \
                or len({x for _, _, x in t}) != 12 or min(x for _, _, x in t) <= 0:
            bad.append((m, f['ui'], 'tiles'))
        b = f.get('box')
        if b is None or not (b[0] > b[1] and b[2] > b[3]) or abs((b[2] - b[3]) / (b[0] - b[1]) - 1.5) > 0.01:
            bad.append((m, f['ui'], 'box'))
        if any(k <= 0 for k in f['wmo']) or f['wmo'] != sorted(set(f['wmo'])):
            bad.append((m, f['ui'], 'wmo'))
        if any(len(r) != 6 or r[0] > r[1] or r[2] > r[3] or r[4] > r[5] for r in f.get('g', [])):
            bad.append((m, f['ui'], 'rooms'))
check(not bad, '2. every floor whole', bad[:6])
check(sum(1 for d in D.values() for f in d['floors'] if f.get('g')) >= 40, '2. most floors carry their rooms (stacked floors told apart)')

# ---------------------------------------------------------------- (3) the atlas's pins land in their floors' boxes
atlas = {d['id']: d for d in json.load(open(ATLAS, encoding='utf-8'))['dungeons']}
maps = {k: v['map'] for k, v in json.load(open(FIXTURE, encoding='utf-8'))['dungeons'].items()}


def boxes_holding(did, boss):
    p = next(b['pin'] for b in atlas[did]['bosses'] if b['n'] == boss)
    return [f['ui'] for f in D[str(maps[did])]['floors'] if f['box'][1] <= p['x'] <= f['box'][0] and f['box'][3] <= p['y'] <= f['box'][2]]


for did, boss, ui in [('dm', 'Edwin VanCleef', 292), ('wc', 'Lord Cobrahn', 279), ('sm', 'Arcanist Doan', 303),
                      ('scholo', 'Jandice Barov', 308), ('brd', 'Emperor Dagran Thaurissan', 243), ('dire', 'King Gordok', 235)]:
    got = boxes_holding(did, boss)
    check(ui in got, '3. %s: %s inside floor %d' % (did, boss, ui), got)

# ---------------------------------------------------------------- (3b) our hand placements (the user's pick: "Hand-place their pins")
H = {m: d['hand'] for m, d in D.items() if 'hand' in d}
check(set(H) == {'43', '229'}, '3b. hand placements for Wailing Caverns and Blackrock Spire only', sorted(H))
for m, h in H.items():
    did = {'43': 'wc', '229': 'brs'}[m]
    uis = {f['ui'] for f in D[m]['floors']}
    check(h['n'] == len(atlas[did]['bosses']), '3b. %s: the atlas boss count' % did, h['n'])
    check(all(1 <= b <= h['n'] and (ui == 0 or (ui in uis and 0.05 < x < 0.95 and 0.05 < y < 0.95)) for b, ui, x, y in h['at']),
          '3b. %s: each on a floor of its own, inside the picture' % did)
    check(len({a[0] for a in h['at']}) == len(h['at']), '3b. %s: each boss once' % did)
brs = {b: ui for b, ui, _, _ in H['229']['at']}
low = [i + 1 for i, b in enumerate(atlas['brs']['bosses']) if b['f'] == 'lower']
check(all(brs.get(i, 0) > 0 for i in low), '3b. every Lower Spire boss on one floor')
check(all(brs.get(i + 1) == 0 for i, b in enumerate(atlas['brs']['bosses']) if b['f'] == 'upper'), '3b. Upper Spire: on none (no art)')

# ---------------------------------------------------------------- (4) the file
check(b'\r\n' not in raw and raw.endswith(b'\n'), '4. LF')
check(sum(1 for x in raw.decode('utf-8').split('\n') if x.startswith('{"ui":')) == 68, '4. one floor a line')

# ---------------------------------------------------------------- (5) the zero-art check allows it
sh = open(CHECK_ART, encoding='utf-8').read()
check("^assets/harvest/[a-z0-9_]+\\.json$" in sh, '5. check_apk_art.sh allows assets/harvest/<name>.json')

# ---------------------------------------------------------------- (6) the rebuild
srcs = ['E:/dj-study/uimap-check/dungeon_art_join.json', 'E:/safepath-work/db2/WMOAreaTable.db2',
        'C:/Program Files (x86)/World of Warcraft/.build.info', 'C:/Users/Jrees/wow-companion/tools/icons/casc.py']
if all(os.path.exists(s) for s in srcs):
    r = subprocess.run([sys.executable, '-B', TOOL, '--check'], capture_output=True, text=True)
    check(r.returncode == 0, '6. the tool rebuilds it byte for byte', (r.stdout + r.stderr).strip()[-300:])
else:
    print('SKIP 6. the rebuild (its sources are not on this PC)')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

"""THE DUNGEON MAPS' RECIPE (1616; the user, 2026-12-08: "I dont understand why we are drawing the dungeon maps at all? Can't we just use
the in game map files???", then, after the research, "Yes, build it"). Writes companion/app/src/main/assets/harvest/dungeonmap.json, the
recipe of the app's "dungeonmap" art step (DungeonMapStep): for each dungeon map that has the game's own dungeon map art, its floors in
the game's order, each with the art's tiles (row, col, fileDataID), the picture's size, its world box (for the boss pins and the
player) and the game's WMOAreaTable row ids of its rooms (the join key to the atlas's wings and to the subzone the player is in).

    python -B tools/dungeon_map_recipe.py [--check]

NUMBERS ONLY (as worldmap.json, the precedent): map ids, uiMap ids, fileDataIDs, rows / cols, world yards, table row ids. No name or
string of the game's: the device stitches each floor from the player's own game files (fetching a missing tile from the CDN as the
world-map step does) and reads every name from them at runtime.

SOURCES (read only; the research of 2026-12-08, E:/dj-study/uimap-check):
- dungeon_art_join.json: which dungeon maps have art, and which retail uiMaps (floors) carry it. Forever's own UiMap tables hold no
  dungeon map (60 maps only), but Forever's CASC root resolves retail's dungeon world-map textures (every tile below: "in_forever_root").
- retail/UiMapXMapArt, UiMapArt, UiMapArtStyleLayer, UiMapArtTile: each floor's art, its layer size and its tiles.
- retail/UiMapAssignment: each floor's world region (UiMin 0,0 / UiMax 1,1 rows on the dungeon's map) and its WMO groups.
- Forever's WMOAreaTable and Map (E:/safepath-work/db2, the same build the atlas tool reads): the row ids of those WMO groups, and
  each dungeon map's WDT.
- the PC's own Forever client (C:/Program Files (x86)/World of Warcraft, product wowf, read with CascLib): the dungeon's WDT / ADT
  placements, its WMO's id (MOHD) and each group's id and box (MOGP): "g", the floor's rooms as world boxes [x0, x1, y0, y1, z0, z1]
  (x north, y west, z up), so a boss's pin (which has a height) lands on the right one of floors stacked over each other. Where
  Forever's building is not retail's (its groups' ids are not the floor's: Wailing Caverns, Sunken Temple, Scarlet Monastery,
  Blackrock Spire / Depths, Stratholme, the outdoor ones) a floor has no "g" and the app places by the floor's box alone.
Rules: a dungeon whose floors are a uiMap group keeps the group's members in the group's order (Dire Maul's ungrouped overview, with
no world region, is left out); [SKIP] maps are left out (they keep the baked plan / simple layout). A floor with no world region
keeps its art but no "box" (nothing is placed on it). --check rebuilds and compares with the shipped file (exit 1 on a difference).

HAND PLACEMENTS ([HAND]; the user's pick 2026-12-08, "Hand-place their pins", for Wailing Caverns and Blackrock Spire, where Forever's
building is not the one the art was drawn for): ours, judged by eye on the PC-stitched floors, numbers only: a dungeon's "hand" is
{n: its boss count in the shipped atlas (dungeons.json; a different count = the list changed, the app ignores the table), at: [boss
(1-based, the atlas's order), uiMap, x, y (0..1 on that floor's picture)]}; uiMap 0 = not on the game's art (drawn on no floor). A
hand placement beats the computed one; a boss not listed keeps it."""
import json
import math
import os
import struct
import sys
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'harvest', 'dungeonmap.json')
ATLAS = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'dungeons', 'dungeons.json')
STUDY = 'E:/dj-study/uimap-check'
RETAIL = STUDY + '/retail'
FOREVER_DB2 = 'E:/safepath-work/db2'
DB2_READER = 'C:/Users/Jrees/wow-companion/tools/icons'
CLIENT, PRODUCT = r'C:\Program Files (x86)\World of Warcraft', 'wowf'
ORIGIN = 17066.666666

# the join pairs map 269 (Caverns of Time) with a later expansion's dungeon in that cave, not Forever's: left out (simple layout)
SKIP = {269}
VERSION = 1


def f32s(v, n):
    """an array field of n floats, as the reader returns it (one little-endian integer)"""
    return struct.unpack('<%df' % n, int(v).to_bytes(4 * n, 'little'))


def copies(t):
    """a WDC5 table's copy table: {new id: source id} (the reader skips it; UiMapArt's dungeon rows are copies)"""
    d = t.data
    out = {}
    for sec in t.sections:
        if sec['tact'] != 0 or not sec['copy_table_count']:
            continue
        o = sec['file_offset'] + sec['record_count'] * t.record_size + sec['string_table_size'] + sec['id_list_size']
        for k in range(sec['copy_table_count']):
            new, src = struct.unpack_from('<II', d, o + k * 8)
            out[new] = src
    return out


def tables():
    sys.path.insert(0, DB2_READER)
    import db2
    t = lambda name, base=RETAIL: list(db2.DB2(os.path.join(base, name + '.db2')).rows())
    x_art = {}
    for rid, v, parent in t('UiMapXMapArt'):
        if v[0] == 0:
            x_art.setdefault(parent, v[1])
    art_t = db2.DB2(os.path.join(RETAIL, 'UiMapArt.db2'))
    art_style = {rid: v[2] for rid, v, _ in art_t.rows()}
    for new, src in copies(art_t).items():
        if new not in art_style and src in art_style:
            art_style[new] = art_style[src]
    layer = {}
    for rid, v, parent in t('UiMapArtStyleLayer'):
        if v[0] == 0:
            layer[parent] = (v[1], v[2], v[3])
    tiles = {}
    for rid, v, parent in t('UiMapArtTile'):
        if v[2] == 0:
            tiles.setdefault(parent, []).append((v[0], v[1], v[3]))
    assign = {}
    for rid, v, _ in t('UiMapAssignment'):
        # UiMin[2], UiMax[2], Region[6] (min x y z, max x y z), ID, UiMapID, OrderIndex, MapID, AreaID, WmoDoodadPlacementID, WmoGroupID
        assign.setdefault(v[4], []).append((f32s(v[0], 2), f32s(v[1], 2), f32s(v[2], 6), v[6], v[9]))
    wmo = [(rid, v[2], v[4]) for rid, v, _ in db2.DB2(os.path.join(FOREVER_DB2, 'WMOAreaTable.db2')).rows()]
    return x_art, art_style, layer, tiles, assign, wmo


def box_of(rows, mp):
    """the floor's world box [top (max X), bottom (min X), left (max Y), right (min Y)] from its whole-picture rows, or None"""
    regs = Counter()
    for umin, umax, reg, m, _ in rows:
        if m != mp or umin != (0.0, 0.0) or umax != (1.0, 1.0):
            continue
        regs[tuple(round(r, 2) for r in reg)] += 1
    if not regs:
        return None
    r = regs.most_common(1)[0][0]
    x0, y0, _, x1, y1, _ = r
    if x1 - x0 < 1 or y1 - y0 < 1:
        return None
    return [round(x1, 2), round(x0, 2), round(y1, 2), round(y0, 2)]


def chunks(data):
    o = 0
    while o + 8 <= len(data):
        tag = data[o:o + 4][::-1].decode('ascii', 'replace')
        size = struct.unpack_from('<I', data, o + 4)[0]
        yield tag, data[o + 8:o + 8 + size]
        o += 8 + size


def tagmap(d):
    out = {}
    for t, b in chunks(d):
        out.setdefault(t, b)
    return out


class Geometry:
    """the dungeon maps' buildings, from the PC's Forever client: per map, each placed WMO's id and its groups' world boxes"""

    def __init__(self):
        sys.path.insert(0, DB2_READER)
        import casc
        import db2
        self.casc = casc
        self.h = casc.open_storage(CLIENT, PRODUCT, locale=0x2)
        self.wdt = {r[0]: r[1][21] for r in db2.DB2(os.path.join(FOREVER_DB2, 'Map.db2')).rows()}

    def read(self, fid):
        return self.casc.read_fileid(self.h, fid) if fid else None

    @staticmethod
    def modf(body):
        for i in range(len(body) // 64):
            o = i * 64
            yield struct.unpack_from('<I', body, o)[0], struct.unpack_from('<3f', body, o + 8), struct.unpack_from('<3f', body, o + 20)

    def placements(self, mp):
        """[(wmo fid, pos, rot, global)]: the WDT's own WMO (an indoor-only map) or every obj0 ADT's"""
        t = tagmap(self.read(self.wdt[mp]) or b'')
        if 'MODF' in t:
            return [(f, p, r, True) for f, p, r in self.modf(t['MODF'])]
        maid = t.get('MAID', b'')
        out, seen = [], set()
        for i in range(len(maid) // 32):
            d = self.read(struct.unpack_from('<I', maid, i * 32 + 4)[0])        # the tile's obj0 ADT
            for f, p, r in self.modf(tagmap(d).get('MODF', b'') if d else b''):
                k = (f, tuple(round(x, 1) for x in p))
                if k not in seen:
                    seen.add(k)
                    out.append((f, p, r, False))
        return out

    def groups(self, fid):
        """(the WMO's id, [(group id, local box)])"""
        t = tagmap(self.read(fid) or b'')
        if 'MOHD' not in t:
            return None, []
        gs = []
        gfid = t.get('GFID', b'')
        for i in range(len(gfid) // 4):
            mogp = tagmap(self.read(struct.unpack_from('<I', gfid, i * 4)[0]) or b'').get('MOGP')
            if mogp:
                gs.append((struct.unpack_from('<I', mogp, 56)[0], struct.unpack_from('<6f', mogp, 12)))
        return struct.unpack_from('<I', t['MOHD'], 32)[0], gs

    @staticmethod
    def world(pos, rot, glob, bb):
        """a group's local box in world yards [x0, x1, y0, y1, z0, z1]: a map's own WMO (placed at 0) is (-x, -y, z), measured
        against the bosses' pins; an ADT's as MODF places it (interiors.py's Placement)"""
        xs, ys = [], []
        if glob:
            Ox, Oy, C, S, dz = -pos[2], -pos[0], 1.0, 0.0, pos[1]
        else:
            th = math.radians(rot[1])
            Ox, Oy, C, S, dz = ORIGIN - pos[2], ORIGIN - pos[0], math.cos(th), math.sin(th), pos[1]
        for lx in (bb[0], bb[3]):
            for ly in (bb[1], bb[4]):
                xs.append(Ox - lx * C + ly * S)
                ys.append(Oy - lx * S - ly * C)
        return [round(min(xs), 1), round(max(xs), 1), round(min(ys), 1), round(max(ys), 1), round(bb[2] + dz, 1), round(bb[5] + dz, 1)]

    def of_map(self, mp):
        out = []
        for f, p, r, g in self.placements(mp):
            wid, gs = self.groups(f)
            if wid is not None:
                out.append((wid, p, r, g, gs))
        return out


def build():
    join = json.load(open(os.path.join(STUDY, 'dungeon_art_join.json'), encoding='utf8'))
    x_art, art_style, layer, tiles, assign, wmo = tables()
    geo = Geometry()
    out = {}
    for e in join:
        mp = e['map']
        fl = e['floors']
        if mp in SKIP or not fl:
            continue
        if any(f.get('group') for f in fl):
            fl = sorted((f for f in fl if f.get('group')), key=lambda f: f['group'][1])
        groups_all = set()
        floors = []
        for f in fl:
            ui = f['uiMap']
            art = x_art.get(ui)
            assert art is not None and art in f['art'], (mp, ui, art)
            w, h, tile = layer[art_style[art]]
            ts = sorted(tiles[art])
            assert sorted(t[2] for t in ts) == sorted(f['fids']), (mp, ui, 'tiles differ from the research join')
            assert f['in_forever_root'] == len(ts), (mp, ui, 'a tile not in Forever\'s root')
            rows = assign.get(ui, [])
            groups = sorted({g for *_, m, g in rows if m == mp and g})
            groups_all.update(groups)
            floors.append({'ui': ui, 'w': w, 'h': h, 'tile': tile, 'tiles': [list(t) for t in ts], 'box': box_of(rows, mp),
                           '_groups': groups})
        # each floor's WMO: the WMOAreaTable WMOID that holds the most of the floor's own groups (Scarlet Monastery's wings are four
        # buildings), a tie to the one holding the most of the dungeon's; a floor whose groups no WMO holds has no keys
        whole = Counter(wid for _, wid, g in {(0, w2, g) for _, w2, g in wmo if g in groups_all})
        placed = geo.of_map(mp)
        for f in floors:
            gs = set(f.pop('_groups'))
            own = Counter(w2 for w2, g in {(w2, g) for _, w2, g in wmo if g in gs})
            wid = max(own, key=lambda k: (own[k], whole[k], -k)) if own else None
            f['wmo'] = sorted(rid for rid, w2, g in wmo if w2 == wid and g in gs) if wid is not None else []
            if f['box'] is None:
                del f['box']
            # the floor's rooms in Forever's own building: the placed WMO whose groups hold the most of the floor's (none: no "g")
            best = max(placed, key=lambda w: (len(gs & {u for u, _ in w[4]}), -w[0]), default=None)
            if best is not None and gs & {u for u, _ in best[4]}:
                f['g'] = sorted(Geometry.world(best[1], best[2], best[3], bb) for u, bb in best[4] if u in gs)
        out[str(mp)] = {'floors': floors}
    hands(out)
    return {
        'about': 'each dungeon map with the game\'s own dungeon map art: its floors in the game\'s order, each {ui: the uiMap, w / h: '
                 'the picture, tile: px, tiles: [row, col, fileDataID], box: world [top, bottom, left, right] (x north, y west), '
                 'wmo: the WMOAreaTable rows of its rooms, g: its rooms\' world boxes [x0, x1, y0, y1, z0, z1] where Forever\'s building '
                 'is the floor\'s}; hand: our own boss placements [boss, uiMap, x, y] where the computed ones miss the art (uiMap 0: on '
                 'none) (tools/dungeon_map_recipe.py; numbers only, the names are read on the device)',
        'v': VERSION,
        'dungeons': out,
    }


# map -> (the atlas dungeon's id, its boss count, [(boss 1-based, uiMap, x, y)]); uiMap 0: on none of the art's floors
HAND = {
    # Wailing Caverns: Forever's caverns are a later building; Lord Pythas and Skum fell off the drawn caves. Each on the art's skull
    # that keeps the bosses' north-to-south order (Pythas the most northern, Skum the most southern). Lady Anacondra and Mutanus
    # stay unplaced (the atlas has no spot for them; the art alone does not say which skull).
    43: ('wc', 8, [(4, 279, 0.344, 0.135), (5, 279, 0.619, 0.737)]),
    # Blackrock Spire: the art is Lower Blackrock Spire's six floors over one box; each boss on the floor whose room is its own (the
    # labelled rooms and the art's skulls, which match the computed spots). Upper Spire has no floor in the art: its bosses on none.
    229: ('brs', 14, [
        (1, 252, 0.384, 0.588),   # Highlord Omokk: Mok'Doom
        (2, 251, 0.552, 0.696),   # Shadow Hunter Vosh'gajin: below Tazz'Alor
        (3, 250, 0.519, 0.546),   # War Master Voone: Tazz'Alor
        (4, 251, 0.617, 0.738),   # Mother Smolderweb: the Skitterweb Tunnels
        (5, 253, 0.454, 0.551),   # Urok Doomhowl: the Skitterweb Tunnels' upper hall (the one skull left)
        (6, 254, 0.539, 0.846),   # Quartermaster Zigris: the Storehouse
        (7, 254, 0.377, 0.838),   # Halycon: Halycon's Lair
        (8, 254, 0.396, 0.817),   # Gizrul the Slavener: comes to Halycon's Lair
        (9, 255, 0.576, 0.606),   # Overlord Wyrmthalak: the Chamber of Battle
        (10, 0, 0, 0), (11, 0, 0, 0), (12, 0, 0, 0), (13, 0, 0, 0), (14, 0, 0, 0),   # Upper Spire
    ]),
}


def hands(out):
    """[HAND] into the dungeons, checked: the atlas's boss count, the floors exist, x / y inside the picture"""
    atlas = {d['id']: d for d in json.load(open(ATLAS, encoding='utf-8'))['dungeons']}
    for mp, (did, n, at) in HAND.items():
        d = out[str(mp)]
        assert len(atlas[did]['bosses']) == n, (did, len(atlas[did]['bosses']), n)
        uis = {f['ui'] for f in d['floors']}
        for b, ui, x, y in at:
            assert 1 <= b <= n and (ui == 0 or (ui in uis and 0 < x < 1 and 0 < y < 1)), (mp, b, ui, x, y)
        assert len({b for b, _, _, _ in at}) == len(at)
        d['hand'] = {'n': n, 'at': [[b, ui, x, y] for b, ui, x, y in sorted(at)]}


def dump(doc):
    """one floor a line: small, and a diff reads"""
    lines = ['{', '"about": ' + json.dumps(doc['about']) + ',', '"v": %d,' % doc['v'], '"dungeons": {']
    ms = list(doc['dungeons'].items())
    for i, (mp, d) in enumerate(ms):
        lines.append(json.dumps(mp) + ': {"floors": [')
        for j, f in enumerate(d['floors']):
            lines.append(json.dumps(f, separators=(',', ':')) + (',' if j + 1 < len(d['floors']) else ''))
        lines.append(']' + (', "hand": ' + json.dumps(d['hand'], separators=(',', ':')) if 'hand' in d else '') + '}'
                     + (',' if i + 1 < len(ms) else ''))
    lines += ['}', '}']
    return '\n'.join(lines) + '\n'


def main():
    doc = build()
    text = dump(doc)
    json.loads(text)
    n = sum(len(d['floors']) for d in doc['dungeons'].values())
    if '--check' in sys.argv:
        have = open(OUT, encoding='utf8', newline='').read() if os.path.isfile(OUT) else ''
        if have != text:
            print('FAIL: %s differs from a rebuild' % OUT)
            sys.exit(1)
        print('ok: %d dungeon maps, %d floors' % (len(doc['dungeons']), n))
        return
    with open(OUT, 'w', encoding='utf8', newline='\n') as fh:
        fh.write(text)
    print('wrote %s: %d dungeon maps, %d floors' % (OUT, len(doc['dungeons']), n))


if __name__ == '__main__':
    main()

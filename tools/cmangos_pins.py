"""cMaNGOS classic-db (GPL-2, https://github.com/cmangos/classic-db) spawns for the dungeon atlas's pins (feat/dungeon-atlas phase 2).

    from cmangos_pins import Dump
    d = Dump('E:/.../ClassicDB_1_12_1_z2815.sql.gz')       # a .sql or .sql.gz full dump (read only, streamed)
    d.place(map_id, 'Edwin VanCleef')                      # -> {'x', 'y', 'z'} | 'unplaced'

Reads only the tables it needs (creature_template, creature, gameobject_template, gameobject) and takes each table's column names from
its own CREATE TABLE (or the INSERT's own column list), so a dump with another column order still reads right. A name is placed only
when its spawns on that map are ONE spot (every spawn within SAME_YARDS of the first: one NPC, or a pack standing together); none, or
spawns in several places, is 'unplaced' (nothing is guessed). Positions are the dump's world yards on the dungeon's map.
Checked by tools/test_cmangos_pins.py (a made-up dump)."""
import gzip
import math
import re

SAME_YARDS = 25.0
TABLES = ('creature_template', 'creature', 'gameobject_template', 'gameobject')
ESC = {'n': '\n', 'r': '\r', 't': '\t', '0': '\x00'}


def _open(path):
    return gzip.open(path, 'rt', encoding='utf-8', errors='replace') if path.endswith('.gz') else open(path, encoding='utf-8', errors='replace')


def _scalar(t):
    t = t.strip()
    if t == '' or t.upper() == 'NULL':
        return None
    try:
        return int(t)
    except ValueError:
        try:
            return float(t)
        except ValueError:
            return t


def values(s):
    """the tuples of one INSERT's VALUES list, each a list of str / int / float / None"""
    out, i, n = [], 0, len(s)
    while i < n:
        if s[i] != '(':
            i += 1
            continue
        row, tok, quoted, i = [], '', False, i + 1
        while i < n:
            ch = s[i]
            if ch == "'":
                buf, i = [], i + 1
                while i < n:
                    c = s[i]
                    if c == '\\' and i + 1 < n:
                        buf.append(ESC.get(s[i + 1], s[i + 1]))
                        i += 2
                    elif c == "'" and i + 1 < n and s[i + 1] == "'":
                        buf.append("'")
                        i += 2
                    elif c == "'":
                        i += 1
                        break
                    else:
                        buf.append(c)
                        i += 1
                tok, quoted = ''.join(buf), True
                continue
            if ch in ',)':
                row.append(tok if quoted else _scalar(tok))
                tok, quoted, i = '', False, i + 1
                if ch == ')':
                    out.append(row)
                    break
                continue
            tok += ch
            i += 1
    return out


class Dump:
    def __init__(self, path, tables=TABLES):
        self.cols, self.rows = {}, {t: [] for t in tables}
        cur, cols = None, None
        with _open(path) as f:
            for line in f:
                m = re.match(r'\s*CREATE TABLE (?:IF NOT EXISTS )?`(\w+)`', line)
                if m:
                    cur = m.group(1) if m.group(1) in tables else None
                    cols = [] if cur else None
                    continue
                if cur is not None:
                    c = re.match(r'\s*`(\w+)`\s', line)
                    if c:
                        cols.append(c.group(1).lower())
                    elif line.lstrip().startswith(')'):
                        self.cols[cur] = cols
                        cur, cols = None, None
                    continue
                m = re.match(r'\s*INSERT INTO `(\w+)`\s*(?:\(([^)]*)\))?\s*VALUES\s*(.*)', line)
                if m and m.group(1) in tables:
                    t = m.group(1)
                    names = [x.strip(' `').lower() for x in m.group(2).split(',')] if m.group(2) else self.cols.get(t)
                    if not names:
                        continue
                    for r in values(m.group(3)):
                        self.rows[t].append(dict(zip(names, r)))
        self._by_name = {}
        for kind, tpl, sp in (('npc', 'creature_template', 'creature'), ('obj', 'gameobject_template', 'gameobject')):
            names = {}
            for r in self.rows.get(tpl, []):
                e, nm = r.get('entry'), r.get('name')
                if isinstance(e, int) and isinstance(nm, str):
                    names.setdefault(nm, set()).add(e)
            spawns = {}
            for r in self.rows.get(sp, []):
                e, mp = r.get('id'), r.get('map')
                x, y, z = r.get('position_x'), r.get('position_y'), r.get('position_z')
                if isinstance(e, int) and isinstance(mp, int) and all(isinstance(v, (int, float)) for v in (x, y, z)):
                    spawns.setdefault((e, mp), []).append((float(x), float(y), float(z)))
            self._by_name[kind] = (names, spawns)

    def spawns(self, map_id, name, kind='npc'):
        names, spawns = self._by_name[kind]
        out = []
        for e in sorted(names.get(name, ())):
            out += spawns.get((e, map_id), [])
        return out

    def place(self, map_id, name, kind='npc'):
        """one spot ({'x','y','z'}, yards, 1 decimal) or 'unplaced'"""
        sp = self.spawns(map_id, name, kind)
        if not sp:
            return 'unplaced'
        x0, y0, z0 = sp[0]
        if any(math.dist((x, y, z), (x0, y0, z0)) > SAME_YARDS for x, y, z in sp):
            return 'unplaced'
        k = len(sp)
        return {'x': round(sum(p[0] for p in sp) / k, 1), 'y': round(sum(p[1] for p in sp) / k, 1),
                'z': round(sum(p[2] for p in sp) / k, 1)}

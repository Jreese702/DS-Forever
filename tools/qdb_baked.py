"""QuestieDB's baked TOC metadata (QuestieDB 1.0.6 Forever, GPL-3), read only: base64 + CBOR rows -> python values. For
tools/dungeon_atlas_build.py (PC side; nothing of it ships)."""
import base64, struct, re, sys, json, zlib

def cbor(b, i=0):
    ib = b[i]; mt = ib >> 5; ai = ib & 31; i += 1
    def arg(ai, i):
        if ai < 24: return ai, i
        if ai == 24: return b[i], i + 1
        if ai == 25: return struct.unpack('>H', b[i:i+2])[0], i + 2
        if ai == 26: return struct.unpack('>I', b[i:i+4])[0], i + 4
        if ai == 27: return struct.unpack('>Q', b[i:i+8])[0], i + 8
        raise ValueError('ai %d' % ai)
    if mt == 7:
        if ai == 20: return False, i
        if ai == 21: return True, i
        if ai == 22 or ai == 23: return None, i
        if ai == 25:
            h = struct.unpack('>H', b[i:i+2])[0]
            return struct.unpack('>e', b[i:i+2])[0], i + 2
        if ai == 26: return struct.unpack('>f', b[i:i+4])[0], i + 4
        if ai == 27: return struct.unpack('>d', b[i:i+8])[0], i + 8
        raise ValueError('simple %d' % ai)
    n, i = arg(ai, i)
    if mt == 0: return n, i
    if mt == 1: return -1 - n, i
    if mt == 2: return b[i:i+n], i + n
    if mt == 3: return b[i:i+n].decode('utf-8', 'replace'), i + n
    if mt == 4:
        out = []
        for _ in range(n):
            v, i = cbor(b, i); out.append(v)
        return out, i
    if mt == 5:
        out = {}
        for _ in range(n):
            k, i = cbor(b, i); v, i = cbor(b, i); out[k] = v
        return out, i
    if mt == 6:
        return cbor(b, i)
    raise ValueError(mt)

def load(toc):
    meta = {}
    with open(toc, encoding='utf-8') as f:
        for line in f:
            if line.startswith('## X-'):
                k, _, v = line[3:].rstrip('\r\n').partition(': ')
                meta[k] = v
    return meta

def stored(meta, key):
    v = meta.get(key)
    if v is None: return None
    m = re.match(r'^~(\d+)~$', v)
    if m:
        return ''.join(meta[key + '-' + str(p)] for p in range(1, int(m.group(1)) + 1))
    return v

def dec(meta, key):
    v = stored(meta, key)
    if v is None: return None
    return cbor(base64.b64decode(v))[0]

def ids(meta, ent):
    out = set()
    pre = 'X-' + ent + '-'
    for k in meta:
        if k.startswith(pre) and k.endswith('-S'):
            mid = k[len(pre):-2]
            if mid.isdigit(): out.add(int(mid))
    return sorted(out)


def _s(v):
    return v.decode('utf-8', 'replace') if isinstance(v, bytes) else v


def row(meta, ent, eid):
    """the scalar row of [ent] [eid] as {field index: value} (a row stored as a list is 1-based in order), strings decoded"""
    r = dec(meta, 'X-%s-%d-S' % (ent, eid))
    if isinstance(r, list):
        r = {i + 1: v for i, v in enumerate(r)}
    return {k: _s(v) for k, v in (r or {}).items()}

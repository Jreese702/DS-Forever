"""THE ZONE RECT TRIES AGAIN (Coords.lua coords1, fix/map-rect; build 1585 on the device, 2026-12-05: /wccheck wrote
{"coordCheck":{"ok":false,"uiMapID":1437,"why":"no world rect"}}, so Home's bottom-screen map drew only its grid). The real Coords.lua
under tools/wowstub.py's game, with a stand-in C_Map, checks:
  - the corners are asked with the game's own Vector2D (CreateVector2D), not a plain table
  - a call that throws once: no rect, the reason kept ("no world rect: threw" on the self test), NOT cached for the session;
    within RETRY_S no new call, after it the rect is read and cached (no further calls)
  - no vector / a secret corner: a miss, tried again later, never cached
  - a SECRET continent: the rect still comes, its continent nil (never sent)
  - the far corner refused: the centre (0.5, 0.5) mirrored gives the same rect
  - a degenerate rect (an instance map): cached as none, never asked again
  - a secret uiMapID: nil, no call
Run: python -B tools/test_coords_rect.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import boot  # noqa: E402
from wowstub import ADDONS  # noqa: E402

passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


COORDS = open(os.path.join(ADDONS, 'WowCompanion', 'Coords.lua'), encoding='utf-8').read()

# Wetlands (1437) as the harvest recipe has it: c 0, t -2147.9165, b -4904.1665, l -389.5833, r -4525.0
PRE = r'''
SECRETS = {}
function issecretvalue(v) return SECRETS[v] == true end
RECT = { [1437] = { c = 0, t = -2147.9165, b = -4904.1665, l = -389.5833, r = -4525.0 },
         [9999] = { c = 1, t = 10, b = 10, l = 10, r = 10 } }
CALLS = 0
MODE = {}            -- [n-th call] = "throw" / "nil" / "secret"; FAR = "refuse": the (1,1) corner gives nil
FAR = nil
SECRET_CONT = false
PLAIN_ARGS = 0
function CreateVector2D(x, y) return { x = x, y = y, GetXY = function(self) return self.x, self.y end, isVector = true } end
C_Map = setmetatable({
    GetWorldPosFromMapPos = function(m, v)
        CALLS = CALLS + 1
        if not v.isVector then PLAIN_ARGS = PLAIN_ARGS + 1 end
        local mode = MODE[CALLS]
        if mode == "throw" then error("bad argument #2 to 'GetWorldPosFromMapPos'") end
        if mode == "nil" then return nil, nil end
        local r = RECT[m]; if not r then return nil, nil end
        if FAR == "refuse" and v.x == 1 and v.y == 1 then return nil, nil end
        local wx, wy = r.t - v.y * (r.t - r.b), r.l - v.x * (r.l - r.r)
        if mode == "secret" then local s = {}; SECRETS[s] = true; wx = s end
        local cont = r.c
        if SECRET_CONT then cont = {}; SECRETS[cont] = true end
        return cont, { x = wx, y = wy }
    end,
}, { __index = function() return STUB end })
'''


def world():
    L = boot(['safety'], pre=PRE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    load(COORDS, '@Coords.lua')('WowCompanion')
    return L


def rect(L, m=1437):
    L.execute('R = WowCompanion.zoneRect(%d) or false' % m)      # false: the stub game's globals read STUB when nil
    if L.eval('R == false'):
        return None
    return {k: L.eval('R.' + k) for k in ('continent', 'top', 'bottom', 'left', 'right')}


def near(a, b):
    return a is not None and abs(a - b) < 1e-3


L = world()
check(L.eval('WowCompanion.COORDSV') == 'coords1', 'Coords.lua carries its version word coords1')
check('{ x = 0, y = 0 }' not in COORDS and 'CreateVector2D' in COORDS, 'the corners are asked with CreateVector2D, no plain { x, y } literal')

# the call throws once: a miss, not cached
L.execute('NOW = 100; MODE = { [1] = "throw" }')
check(rect(L) is None, 'a thrown corner: no rect')
check(L.eval('WowCompanion.zoneRectWhy(1437)') == 'threw', 'the reason kept: threw', L.eval('WowCompanion.zoneRectWhy(1437)'))
n = L.eval('CALLS')
L.execute('NOW = 101')
check(rect(L) is None and L.eval('CALLS') == n, 'within RETRY_S: no new call', L.eval('CALLS'))
L.execute('NOW = 102.5')
r = rect(L)
check(r is not None and near(r['top'], -2147.9165) and near(r['bottom'], -4904.1665) and near(r['left'], -389.5833)
      and near(r['right'], -4525.0) and r['continent'] == 0, 'after RETRY_S: the rect read (t > b, l > r; continent 0)', r)
check(L.eval('PLAIN_ARGS') == 0, 'every call got a Vector2D', L.eval('PLAIN_ARGS'))
check(L.eval('WowCompanion.zoneRectWhy(1437)') is None, 'the reason cleared once read')
n = L.eval('CALLS')
L.execute('NOW = 500')
check(rect(L) is not None and L.eval('CALLS') == n, 'the good rect cached: no further calls')

# no vector, then a secret corner: misses, each tried again
L = world()
L.execute('NOW = 10; MODE = { [1] = "nil" }')
check(rect(L) is None and L.eval('WowCompanion.zoneRectWhy(1437)') == 'no vector', 'no vector: a miss (no vector)')
L.execute('NOW = 13; MODE = { [2] = "secret" }')
check(rect(L) is None and L.eval('WowCompanion.zoneRectWhy(1437)') == 'secret', 'a secret corner: a miss (secret)',
      L.eval('WowCompanion.zoneRectWhy(1437)'))
L.execute('NOW = 16')
check(rect(L) is not None, 'tried again: the rect')

# the self test says why
L = world()
L.execute('NOW = 10; MODE = { [1] = "throw" }; C_Map.GetBestMapForUnit = function() return 1437 end; CHK = WowCompanion.checkCoords()')
check(L.eval('CHK.ok') is False and L.eval('CHK.why') == 'no world rect: threw' and L.eval('CHK.uiMapID') == 1437,
      '/wccheck: "no world rect: threw" on uiMap 1437', L.eval('CHK.why'))

# a secret continent: the rect, continent nil
L = world()
L.execute('NOW = 10; SECRET_CONT = true')
r = rect(L)
check(r is not None and r['continent'] is None and near(r['top'], -2147.9165), 'a secret continent: the rect, its continent nil', r)

# the far corner refused: the centre mirrored
L = world()
L.execute('NOW = 10; FAR = "refuse"')
r = rect(L)
check(r is not None and near(r['bottom'], -4904.1665) and near(r['right'], -4525.0), 'the (1,1) corner refused: the centre mirrored', r)

# degenerate: cached as none
L = world()
L.execute('NOW = 10')
check(rect(L, 9999) is None and L.eval('WowCompanion.zoneRectWhy(9999)') == 'degenerate', 'a degenerate rect: none (degenerate)')
n = L.eval('CALLS')
L.execute('NOW = 1000')
check(rect(L, 9999) is None and L.eval('CALLS') == n, 'a degenerate rect is cached: never asked again')

# a secret uiMapID: nil, no call
L = world()
L.execute('NOW = 10; SID = {}; SECRETS[SID] = true; R = WowCompanion.zoneRect(SID) or false')
check(L.eval('R == false') and L.eval('CALLS') == 0, 'a secret uiMapID: nil, no call')

print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

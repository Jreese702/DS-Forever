"""cpin1 THE CUSTOM PIN ON THE TOP-SCREEN COMPASS (the user, 2026-11-30: "On both maps I want to be able to press A in an empty space to
set and focus a custom pin", then for the top screen: "Yes, add it"), off-device.

- Map.lua's pad row "pnav" (its WC.cpin section and the row's handler, run alone under a stub): 38, 13 then nine base-36 digits = the
  pin (uiMapID in three, x and y in three each: n / 46655 * 3 - 1), 38, 15 = keep, 38, 14 = none; forgotten after KEEP_S with no word;
  a half-said pin (a late tap) leaves the pin as it was; Polestar's GO, its 38, 8 and the mask still work; nothing of the game called.
- Trail.lua's compass (test_compass.py's stub game): while WC.cpin holds a pin it is the compass's objective (its arrow and distance,
  C.qsrc "dspin"), over the focused quest; none: the quest again. No CVar written, no user waypoint.
Needs lupa. Exit code 1 on any failure."""
import math
import os
import sys

import lupa

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_compass as TC  # noqa: E402  (its stub game and paths)

fails = []


def chk(name, ok):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        fails.append(name)


def digits3(v):
    n = max(0, min(46655, int(round((v + 1.0) / 3.0 * 46655))))
    return [n // 1296, (n // 36) % 36, n % 36]


def pin_cols(m, x, y):
    return [38, 13, m // 1296, (m // 36) % 36, m % 36] + digits3(x) + digits3(y)


MAP_STUB = r'''
WC = { send = function() end, encode = function(t) return t end, push = function() end }
OPS = {}
WC.pad = { op = function(r, k, fn) OPS[r] = fn end }
WC.pg = { TAP_S = 2, frameTap = function() return true end }
WC.pqol = { choose = function(m) MASK = m end }
WC.pskip = { skip = function() SKIPS = (SKIPS or 0) + 1 end, prev = function() end }
WC.pnav = { active = false, KEEP_S = 60, cancel = function() CANCELS = (CANCELS or 0) + 1 end, go = function(m, x, y) GO = { m, x, y } end }
function WC.pnav.psOn() return WC.pnav.psAt ~= nil end
T = 0; function GetTime() return T end
GAMECALLS = 0
C_Map = setmetatable({}, { __index = function() GAMECALLS = GAMECALLS + 1; return function() end end })
C_SuperTrack = C_Map; C_CVar = C_Map
'''


def map_part():
    src = open(TC.MAPLUA, encoding="utf-8").read()
    chk("Map.lua: the pnav docs' tag is pn9", 'v = "pn9"' in src and 'v = "pn8"' not in src)
    try:
        a0 = src.index("WC.cpin = {")
    except ValueError:
        chk("Map.lua: WC.cpin (the custom pin's section) is there", False)
        return
    b0 = src.index("\ndo\n    local f = CreateFrame(\"Frame\")\n    pcall(function() f:RegisterEvent(\"PLAYER_LOGOUT\")", a0)
    L = lupa.LuaRuntime()
    L.execute(MAP_STUB + src[a0:b0])
    G = L.globals()
    op = G.OPS["pnav"]
    chk("the pnav row's handler registered", op is not None)

    def taps(cols, dt=0.15):
        for c in cols:
            G.T = G.T + dt
            op(None, c)

    def get():
        r = L.eval("{ WC.cpin.get() }")
        return [r[i] for i in range(1, len(r) + 1)]

    chk("no pin at first", get() == [])
    taps(pin_cols(1429, 0.42, 0.62))
    g = get()
    chk("38, 13 + nine digits: the pin (1429, 0.42, 0.62)", len(g) == 3 and g[0] == 1429 and abs(g[1] - 0.42) < 1e-4 and abs(g[2] - 0.62) < 1e-4)
    taps(pin_cols(1415, -0.25, 1.6))
    g = get()
    chk("a spot past the map's edge (-0.25, 1.6) on its continent's map", len(g) == 3 and g[0] == 1415 and abs(g[1] + 0.25) < 1e-4 and abs(g[2] - 1.6) < 1e-4)
    # a half-said pin: five digits, then a 3 s gap - the pin stays as it was
    taps(pin_cols(1429, 0.1, 0.1)[:7])
    G.T = G.T + 3
    taps([5, 5, 5, 5])
    g = get()
    chk("a late tap drops a half-said pin (the old one stays)", len(g) == 3 and g[0] == 1415)
    # keep / forget
    at = G.T
    G.T = at + 50
    taps([38, 15])
    G.T = at + 100
    chk("38, 15 keeps it (100 s after it was said, 50 after the keep)", len(get()) == 3)
    G.T = at + 50 + 0.3 + 60 + 1
    chk("no word for KEEP_S (60 s): forgotten", get() == [])
    taps(pin_cols(1429, 0.42, 0.62))
    taps([38, 14])
    chk("38, 14: none (cleared, reached or unfocused)", get() == [])
    # the row's other words still work
    taps([36, 1, 3, 25, 15, 3, 22, 10])
    chk("Polestar's GO unchanged", G.GO is not None and G.GO[1] == (1 * 36 + 3) * 36 + 25)
    taps([38, 8])
    chk("38, 8: Polestar's row holds (psAt)", G.WC.pnav.psAt is not None)
    taps([38, 5])
    chk("38, 5: Polestar's automation mask", G.MASK == 5)
    taps(pin_cols(1429, 0.3, 0.3))
    chk("a pin after the other words", len(get()) == 3)
    chk("nothing of the game called (no waypoint, no super-track, no CVar)", G.GAMECALLS == 0)


def trail_part():
    L = TC.run()
    G, C = L.globals().GAME, L.globals().WowCompanion.compass
    chk("Trail.lua: the compass's tag is cp45 or later", int(C.V[2:]) >= 45)
    lay = lambda: C.layout(C.facing(), C.me(), C.targets(C.me()))

    def marks(lo):
        return {lo.marks[i].key: lo.marks[i] for i in range(1, len(lo.marks) + 1)}

    G.facing = math.radians(270)                       # facing east
    G.quest = L.table(0.6, 0.4)                        # the focused quest, 141 yd north-east
    ms = marks(lay())
    chk("the quest leads without a pin", "quest" in ms and C.qsrc == "onmap")
    # the app's pin 100 yd due south (the stub map: y down = south, 1000 yd across)
    L.execute("PINAT = { 1429, 0.5, 0.6 }; WowCompanion.cpin = { get = function() if PINAT then return PINAT[1], PINAT[2], PINAT[3] end end }")
    writes = L.globals().CVAR_WRITES
    ms = marks(lay())
    chk("the pin is the compass's objective (qsrc dspin)", "quest" in ms and C.qsrc == "dspin")
    chk("... its distance: 100 yd", "quest" in ms and ms["quest"].dist == "100 yd")
    chk("... to the right of east (south, facing east)", "quest" in ms and ms["quest"].x > 300)
    chk("... no quest id (it is no quest)", C.qid is None)
    L.execute("PINAT = nil")
    ms = marks(lay())
    chk("no pin: the focused quest again", "quest" in ms and C.qsrc == "onmap")
    chk("no CVar written", L.globals().CVAR_WRITES == writes)


def main():
    map_part()
    trail_part()
    print("%d failure(s)" % len(fails))
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()

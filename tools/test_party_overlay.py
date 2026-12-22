"""THE APP'S PARTY OVERLAY, THE ADD-ON'S HALF (Hub hub96, feat/single-next; the user's picks 2026-12-07: "The overlay draws them",
"Show where uncovered"). In single screen mode with Party mode on, our party rows under the HUD:
  A send their LAYOUT ONLY ("pfgeo": each shown row's unit, its frame's and its two bars' rects, the screen's size, which row is your
    target) - never a health or power value (UnitHealth / UnitPower are secrets here: none may reach the document);
  B stop drawing the gold ring, the LB glyph and the target chevron (the app's overlay draws them);
  C send nothing new while nothing changed, the same document again after RESYNC_S, a new one when the target moves;
  D two screens (or Party mode off): the rows draw their own ring / glyph / chevron again, and one bare "pfgeo" takes the overlay back.
No lupa harness of its own: test_party_top's stub world, plus ActionBar's NB.frameRect stubbed (rects of our own frames by name).
Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402
import test_party_top as tpt  # noqa: E402

FAILS = []


def chk(name, ok, got=""):
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if not ok:
        FAILS.append(name)


def main():
    src = open(tpt.HUB, encoding="utf-8").read()
    chk("0. Hub hub96 and its note", 'local HV = "hub101"' in src and "hub96 THE APP'S PARTY OVERLAY" in src)
    L = lupa.LuaRuntime()
    L.execute(tpt.STUB)
    L.execute('''
NOWT = 100
function GetTime() return NOWT end
WowCompanion.pushThrottled = function() PUSHES = (PUSHES or 0) + 1 end
-- ActionBar's NB.frameRect stubbed: a rect per frame, by the row's own number (the frame, its HP bar 76 px in, the power bar under it)
RECTREADS = 0
WowCompanion.nbar = {
    topScreen = function() return 1920, 1080, 1 end,
    frameRect = function(f)
        RECTREADS = RECTREADS + 1
        local row = rawget(f, "pfRow")
        if row then return { x = row.x, y = row.y, w = 300, h = 47 } end
        local p = rawget(f, "parent")
        local pr = p and rawget(p, "pfRow")
        if pr and rawget(f, "pfBar") == "hp" then return { x = pr.x + 76, y = pr.y + 20, w = 194, h = 18 } end
        if pr and rawget(f, "pfBar") == "mp" then return { x = pr.x + 76, y = pr.y + 40, w = 194, h = 7 } end
        return nil
    end,
}
''')
    L.execute(open(tpt.HUB, encoding="utf-8").read().replace("local ADDON = ...", "local ADDON = 'WowCompanionHub'", 1))
    G = L.globals()
    UF = G.WowCompanion.uf
    PF = UF.pf
    G.WowCompanion.partyOk = True

    def settle():
        UF.partyStep()
        for _ in range(40):
            PF.fadeTick(0.05)
        UF.partyStep()

    def tag():
        # each made row and its bars, told apart for the stub's frameRect (left / right column by the row's side)
        for i in range(1, 5):
            f = PF.frames[i]
            if f is None:
                continue
            side = f.look.side
            row = f.look.row or 0
            x = 596 if side == "left" else 1024
            L.eval('function(f, x, y) f.pfRow = { x = x, y = y }; f.hp.pfBar = "hp"; f.mp.pfBar = "mp"; f.hp.parent = f; f.mp.parent = f end')(
                f, x, 950 + 64 * row)

    def geo_docs(n0):
        out = []
        for i in range(n0 + 1, int(L.eval('#SENT')) + 1):
            d = L.eval('SENT[%d]' % i)
            if d is not None and d["type"] == "pfgeo":
                out.append(d)
        return out

    def nsent():
        return int(L.eval('#SENT'))

    def plain(t):
        # every value of the document plain (no SECRET anywhere, recursively)
        return L.eval('''function(t)
            local function walk(x)
                if rawequal(x, SECRET) then return false end
                if type(x) == "table" then for k, v in pairs(x) do if not walk(k) or not walk(v) then return false end end end
                return true
            end
            return walk(t)
        end''')(t)

    # A: two members, Party mode on, the pick party1, your target party2, single screen mode on
    L.execute('UNITS.party1 = { name = "Brannoc", cls = "WARRIOR", lv = 21 }; UNITS.party2 = { name = "Iselle", cls = "MAGE", lv = 19 }; '
              'PM.on = true; PM.u = "party1"; TARGET = "party2"')
    L.execute('WowCompanion.padMap.single = function() return true end')
    settle()
    tag()
    n0 = nsent()
    L.execute('NOWT = NOWT + 10')
    UF.partyStep()
    ds = geo_docs(n0)
    d = ds[-1] if ds else None
    chk("A1. single screen mode, Party mode on: a pfgeo document, on, the screen 1920 x 1080",
        d is not None and d["on"] == 1 and d["W"] == 1920 and d["H"] == 1080 and d["v"] == "hub101", d and dict(d))
    rows = [d["r"][i] for i in range(1, len(d["r"]) + 1)] if d is not None else []
    chk("A2. ... a row each for party1 and party2: the frame, the HP bar, the power bar (layout only: u, f, hp, mp)",
        [r["u"] for r in rows] == ["party1", "party2"] and all(sorted(dict(r).keys()) == ["f", "hp", "mp", "u"] for r in rows)
        and dict(rows[0]["f"]) == {"x": 596, "y": 950, "w": 300, "h": 47} and dict(rows[0]["hp"]) == {"x": 672, "y": 970, "w": 194, "h": 18}
        and dict(rows[1]["mp"]) == {"x": 1100, "y": 990, "w": 194, "h": 7}, [dict(r) for r in rows])
    chk("A3. ... your target's unit (tg party2), and nothing else in it", d is not None and d["tg"] == "party2"
        and sorted(dict(d).keys()) == ["H", "W", "on", "r", "tg", "type", "v"], d and sorted(dict(d).keys()))
    chk("A4. never a health or power value: every value in it plain (UnitHealth / UnitPower are secrets here)", d is not None and plain(d))
    chk("A5. ... read from our own rows' rects (ActionBar's NB.frameRect), nothing of the game's", int(L.eval('RECTREADS')) >= 6)
    # B: no ring, glyph or chevron of ours while the overlay is on
    f1, f2 = PF.frames[1], PF.frames[2]
    chk("B1. the overlay on (PF.ovl): no gold ring on the pick, no LB glyph, no chevron by the target",
        PF.ovl is True and f1.look.ring is None and f1.look.glyph is None and f2.look.glyph is None and not f2.look.chev
        and not f1.look.chev, (PF.ovl, f1.look.ring, f1.look.glyph, f2.look.chev))
    chk("B2. ... the rows themselves still drawn (name, level): the game's bars show through the app's window",
        f1.shown and f1.name.text == "Brannoc" and f2.name.text == "Iselle")
    # C: nothing new while nothing changes; again after RESYNC_S; a new document when the target moves
    n0 = nsent()
    p0 = int(L.eval('PUSHES or 0'))
    UF.partyStep()
    UF.partyStep()
    chk("C1. nothing changed: no new pfgeo", geo_docs(n0) == [])
    L.execute('NOWT = NOWT + %s' % (PF.GEO.RESYNC_S + 0.1))
    UF.partyStep()
    ds = geo_docs(n0)
    chk("C2. RESYNC_S later: the same document again, riding the next flush (no push of its own)",
        len(ds) == 1 and ds[0]["tg"] == "party2" and int(L.eval('PUSHES or 0')) == p0, (len(ds), int(L.eval('PUSHES or 0')) - p0))
    n0 = nsent()
    L.execute('TARGET = "party1"')
    UF.partyStep()
    ds = geo_docs(n0)
    chk("C3. the target moves to party1: a new document at once (pushed)", len(ds) == 1 and ds[0]["tg"] == "party1"
        and int(L.eval('PUSHES or 0')) == p0 + 1, len(ds))
    # D: two screens: our own ring / glyph / chevron again, the overlay taken back by one bare document
    n0 = nsent()
    L.execute('WowCompanion.padMap.single = nil')
    settle()
    ds = geo_docs(n0)
    f1 = PF.frames[1]
    chk("D1. two screens: one bare pfgeo (no on, no rows) takes the overlay back", len(ds) == 1 and ds[0]["on"] is None and ds[0]["r"] is None,
        [dict(x) for x in ds])
    chk("D2. ... and our rows draw their own gold ring (the pick) and LB glyph again", PF.ovl is False and f1.look.ring == "gold"
        and f1.look.glyph == "PADDUP", (PF.ovl, f1.look.ring, f1.look.glyph))
    n0 = nsent()
    settle()
    chk("D3. ... sent once (no bare document every step)", geo_docs(n0) == [])
    # single screen mode, Party mode OFF: the rows in the top-left column, our own white ring on the target, no overlay
    L.execute('WowCompanion.padMap.single = function() return true end; PM.on = false; TARGET = "party2"')
    settle()
    chk("D4. single screen mode with Party mode off: no overlay (the rows our own, the white ring on the target)",
        PF.ovl is False and PF.frames[2].look.ring == "white", (PF.ovl, PF.frames[2].look.ring))
    print("\nALL PASS" if not FAILS else "\n%d FAILED" % len(FAILS))
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())

"""THE ALTERNATE'S ALERT ON ITS SMALL CIRCLE (ActionBar nbar52), off-device: the REAL ActionBar.lua (+ Safety, Hub) under
tools/test_hold_wings.py's harness (tools/test_nintendo_bar.py's stub, a hold spell on Y and on the D-pad's up), driven through the bar's
own tick in a fight.

    python -B tools/test_alert_alt.py

The user on test 1636, 2026-12-09: "I set one up on my alternate for my y button but I also happen to have that skill on my dpad down.
The dpad down lit up but the small circle for my Y button did not. This is not what I expected at all." The rulings: "In combat only",
"Each button its own". An alert is keyed by (button, main | alternate):
  (1) an alert on Y's ALTERNATE lights Y's small hold circle (hb.alg / hb.alo) and never Y's big face, nor another button showing the
      same spell (the D-pad's up here);
  (2) an alert on Y's MAIN lights Y's big face only (b.alg), never the small circle;
  (3) a buff's check on the alternate (missing) flashes the small circle only; out of a fight nothing is lit;
  (4) the outline style draws the small circle's ring (hb.alo), not its glow.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_hold_wings as thw  # noqa: E402
import test_nintendo_bar as tnb  # noqa: E402

FAILS = []


def chk(name, ok, got=None):
    print(("PASS " if ok else "FAIL ") + name + ("" if ok or got is None else " -> " + repr(got)))
    if not ok:
        FAILS.append(name)


# Y (6) holds Lightning Bolt (403); the D-pad's up (2) shows Lightning Bolt as its In-combat press too: the same spell on two buttons
PRE = r'''
ALP, MISS = {}, {}
'''
POST = r'''
HOLDS[6] = { n = "Lightning Bolt", id = 403, i = 136048 }
local pm = WowCompanion.padMap
pm.alertPlaces = function(page) return ALP end
pm.alertMissing = function(id) return MISS[id] == true end
'''


def lit(t):
    return t is not None and bool(t.shown) and float(t.alpha or 0) > 0


def main():
    ab = open(tnb.AB, encoding="utf-8").read()
    chk("0. ActionBar nbar51 and its note", 'local NB = { V = "nbar53"' in ab and "nbar52 THE ALTERNATE'S ALERT ON ITS SMALL CIRCLE" in ab)
    L, G = thw.boot(PRE)
    L.execute(POST)
    L.execute("TICK(0.3)")
    NB = G.WowCompanion.nbar
    f = NB.f
    b = {p: f.btn[p] for p in range(1, 9)}

    def state():
        return dict(y_face=lit(b[6].alg) or lit(b[6].alo), y_small=lit(b[6].hb and b[6].hb.alg) or lit(b[6].hb and b[6].hb.alo),
                    up_face=lit(b[2].alg) or lit(b[2].alo), up_small=lit(b[2].hb and b[2].hb.alg) or lit(b[2].hb and b[2].hb.alo))

    # ------------------------------------------------------------------------------------------------ (1) the alternate's alert
    L.execute('COMBAT = true; ALP = { [16] = { a = { st = 1, c = 2, i = 3, sp = 2 }, id = 331, ida = 403 } }; TICK(1.1)')
    chk("1. setup: Y wears its hold badge (Lightning Bolt), the D-pad's up shows Lightning Bolt",
        b[6].hb is not None and b[6].hb.shown and b[2].csid == 403, (b[6].hb is not None, b[2].csid))
    s = state()
    chk("1. Y's alternate alert: Y's SMALL circle lit", s["y_small"], s)
    chk("1. Y's alternate alert: Y's big face NOT lit", not s["y_face"], s)
    chk("1. the D-pad's up (the same spell) NOT lit, face or circle", not s["up_face"] and not s["up_small"], s)
    vc = [round(float(v), 2) for v in (b[6].hb.alg.vc or {}).values()] if b[6].hb.alg is not None and b[6].hb.alg.vc else None
    chk("1. the small circle wears the look's colour (red)", vc is not None and vc[:3] == [1.0, 0.25, 0.2], vc)
    chk("1. the small circle's glow is sized for it (bigger than the badge, smaller than the face)",
        b[6].hb.alg is not None and tnb_hold_r(G) < float(b[6].hb.alg.w) < float(b[6].sz), b[6].hb.alg and b[6].hb.alg.w)

    # ------------------------------------------------------------------------------------------------ (2) the main's alert
    L.execute('ALP = { [16] = { m = { st = 1, c = 3, i = 3, sp = 2 }, id = 331, ida = 403 } }; TICK(1.1)')
    s = state()
    chk("2. Y's main alert: Y's big face lit, its small circle not", s["y_face"] and not s["y_small"], s)
    chk("2. the D-pad's up not lit", not s["up_face"] and not s["up_small"], s)

    # ------------------------------------------------------------------------------------------------ (3) a buff's check, out of a fight
    L.execute('ALP = { [16] = { a = { st = 1, c = 1, i = 2, sp = 2, b = 1 }, id = 331, ida = 403 } }; MISS = { [403] = true }; TICK(1.1)')
    s = state()
    chk("3. the alternate's buff check, missing: the small circle only", s["y_small"] and not s["y_face"] and not s["up_face"], s)
    L.execute('MISS = {}; TICK(1.1)')
    s = state()
    chk("3. the buff there: nothing lit", not any(s.values()), s)
    L.execute('ALP = { [16] = { a = { st = 1, c = 2, i = 3, sp = 2 }, id = 331, ida = 403 } }; COMBAT = false; TICK(1.1)')
    s = state()
    chk("3. out of a fight: nothing lit (In combat only)", not any(s.values()), s)

    # ------------------------------------------------------------------------------------------------ (4) the outline
    L.execute('COMBAT = true; ALP = { [16] = { a = { st = 4, c = 4, i = 3, sp = 2 }, id = 331, ida = 403 } }; TICK(1.1)')
    chk("4. outline on the alternate: the small circle's ring, not its glow",
        lit(b[6].hb.alo) and not lit(b[6].hb.alg) and not lit(b[6].alg) and not lit(b[6].alo),
        (lit(b[6].hb.alo), lit(b[6].hb.alg), lit(b[6].alg), lit(b[6].alo)))
    L.execute('COMBAT = false; TICK(1.1)')

    chk("5. nothing secure (plain frames only), no SetBinding / SetCVar",
        len(list(G.BADTPL.values())) == 0 and len(list(G.SPY.values())) == 0, (list(G.BADTPL.values()), list(G.SPY.values())))
    print("\n%d failed" % len(FAILS))
    return 1 if FAILS else 0


def tnb_hold_r(G):
    return float(G.WowCompanion.nbar.HOLD_R)


if __name__ == "__main__":
    sys.exit(main())

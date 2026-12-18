"""ISSUE 720'S LOG LINE (ActionBar nbar57; the 12-17 run's leftover: a warrior, "vengeance's cooldown doesnt show while the attack
actually is on cooldown"), off-device: the REAL ActionBar.lua under test_nintendo_bar.py's stub game. A reactive spell reads not usable
for its whole own cooldown, so the add-on's top-screen bar draws it in the unusable grey under its cooldown sweep. A "greycd" document
(numbers only) says so, rate-limited; the app turns it into the report's line (CoolingLook.greyCdLine).

    python -B tools/test_grey_cd_log.py

  A THE LINE: the ZR layer's Earth Shock cooling (its own cooldown, not the GCD) and not usable -> one "greycd" document: its spell id,
    the button, the duration route (r 1), out of a fight, the count; numbers and booleans only (no name).
  B NOT FOR: a usable cooling spell; a grey spell not cooling (Searing Totem); the GCD's sweep (isOnGCD); a hold spell's takeover is
    left out by the caller.
  C THE RATE: once a spell a minute (redraws five times a second say nothing more), again after a minute, at most NB.GREY_CD_MAX a login.
  D NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API; the look is unchanged (NB.shade untouched).
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401

import test_nintendo_bar as tnb  # noqa: E402

ROOT = os.path.dirname(HERE)
AB = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanion", "ActionBar.lua")
fails = []
passes = 0


def chk(name, ok, got=""):
    global passes
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if ok:
        passes += 1
    else:
        fails.append(name)


def greys(G):
    return [tnb.Doc(d) for d in tnb.sent(G, "greycd")]


def scene():
    L = tnb.boot(with_hub=False)
    G = L.globals()
    WC = G.WowCompanion
    WC.nbarSet(True)
    G.RT = True                                              # the ZR layer: Earth Shock (slot 25) cooling on the first button
    G.SENT = L.table()
    return L, G, WC.nbar


def part_a_b():
    print("\n-- A the line")
    L, G, NB = scene()
    NB.refresh()
    chk("A0. the bar runs: Earth Shock on the first button, its sweep by the duration route",
        NB.shown[1].s == 25 and NB.shown[1].route == "dur", (NB.shown[1].s, NB.shown[1].route))
    chk("B1. usable and cooling: no line", greys(G) == [], greys(G))
    L.execute("ACT[25].usable = false; SPELLS[8042].usable = false")      # Revenge's case: not usable while it cools
    NB.refresh()
    g = greys(G)
    chk("A1. not usable under its own sweep: one greycd document", len(g) == 1, len(g))
    if g:
        d = g[0]
        chk("A2. the spell's id, the button, the route, out of a fight, the count",
            d.id == 8042 and d.p == 1 and d.r == 1 and d.fight is False and d.n == 1 and d.v == "nbar57", dict(d))
        chk("A3. numbers and booleans only (no name, no text but the version tag)",
            all(isinstance(v, (int, float, bool)) for k, v in d.items() if k not in ("type", "v")), dict(d))
    chk("A4. the look is the grey (unchanged by this)", NB.f.btn[1].look == "unusable", NB.f.btn[1].look)

    print("\n-- B not for")
    L2, G2, NB2 = scene()
    L2.execute("ACT[28] = { k = 'spell', id = 3599, icon = 135825, usable = false }")
    NB2.refresh()
    chk("B2. a grey spell not cooling (Searing Totem, button 4): no line", NB2.f.btn[4].look == "unusable" and greys(G2) == [],
        (NB2.f.btn[4].look, greys(G2)))
    L2.execute("ACT[25].usable = false; SPELLS[8042].usable = false; "
               "local real = C_Spell.GetSpellCooldown; C_Spell.GetSpellCooldown = function(id) local t = real(id); "
               "if id == 8042 then t.isOnGCD = true end; return t end")
    NB2.refresh()
    chk("B3. the GCD's sweep (isOnGCD): no line", greys(G2) == [], greys(G2))
    L2.execute("C_Spell.GetSpellCooldown = function() return nil end")
    NB2.refresh()
    chk("B4. its own cooldown unknown on the duration route: no line", greys(G2) == [], greys(G2))
    src = open(AB, encoding="utf-8").read()
    chk("B5. the caller leaves a hold spell's takeover out", "if not ho then pcall(NB.greyCd, b, route, fight) end" in src)

    print("\n-- C the rate")
    L3, G3, NB3 = scene()
    L3.execute("ACT[25].usable = false; SPELLS[8042].usable = false")
    for _ in range(30):
        L3.execute("NOW = NOW + 0.2")
        NB3.refresh()
    chk("C1. redraws for 6 s: one line", len(greys(G3)) == 1, len(greys(G3)))
    L3.execute("NOW = NOW + 60")
    NB3.refresh()
    chk("C2. a minute on: a second line (n 2)", len(greys(G3)) == 2 and greys(G3)[-1].n == 2, [d.n for d in greys(G3)])
    L3.execute("COMBAT = true")
    L3.execute("NOW = NOW + 61")
    NB3.refresh()
    g = greys(G3)
    chk("C3. in a fight: said as such", len(g) == 3 and g[-1].fight is True, [dict(d) for d in g[-1:]])
    mx = NB3.GREY_CD_MAX
    for _ in range(mx + 5):
        L3.execute("NOW = NOW + 61")
        NB3.refresh()
    chk("C4. at most NB.GREY_CD_MAX (%d) a login" % mx, len(greys(G3)) == mx, len(greys(G3)))

    print("\n-- D no trace")
    a = src.index("function NB.greyCd(")
    body = src[a:src.index("\nend\n", a)]
    chk("D1. the new code calls no SetCVar / SetBinding / macro API",
        not re.search(r"SetCVar|SetBinding|CreateMacro|EditMacro|DeleteMacro|SaveBindings", body))
    chk("D2. its note and the version tag", 'local NB = { V = "nbar57"' in src and "nbar57 ISSUE 720'S LOG LINE" in src)


if __name__ == "__main__":
    part_a_b()
    print("\n%d passed, %d failed" % (passes, len(fails)))
    for f in fails:
        print("  FAILED: " + f)
    sys.exit(1 if fails else 0)

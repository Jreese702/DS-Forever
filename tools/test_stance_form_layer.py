"""ISSUE 636, THE TOP BAR'S STANCE BAR LAYER (WowCompanion/ActionBar.lua nbar35), off-device: the REAL Safety.lua + ActionBar.lua under
tools/test_nintendo_bar.py's stub game, a Druid in Cat Form in a fight with the game's Stance Bar laid over ZR (GamepadStanceBarOverride:
the cat bar, slots 73-80, is what ZR's buttons are).

    python -B tools/test_stance_form_layer.py

The router (PadMap m204) casts on a trigger press the form's OWN entry for that set's place, else the live slot's fight text - and the
live slot on the Stance Bar's layer is the form bar's own, which has no fight text of the caster's. So there the press is the form bar's
button, and the top bar (and the trigger cooldown, `trigcd`, which resolves the same places) must show that slot, not the caster's
In-combat spell on ZR (Home's HomeFightFace.trigFight / stanceLayer, the app side of issue 636).

Proves:
  1 Cat Form, a fight, Stance Bar over ZR: ZR + X (the caster's In-combat Moonfire there) shows the cat bar's slot 77; Cat Form's own
    ZR + D-pad up (Rake) still shows (the form's own first, on every layer);
  2 the same without the Stance Bar on ZR: ZR + X is the caster's Moonfire (m204's fallback, unchanged);
  3 the caster (no form) in a fight: the caster's Moonfire (unchanged);
  4 trigcd's place rt5 is the cat bar's slot 77 (its cooldown timed), not Moonfire's; with no Stance Bar it is Moonfire;
  5 nothing raised, no error.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_nintendo_bar as NBT          # noqa: E402

FAILS = []
PASSES = [0]


def chk(name, ok, got=''):
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(name)


PRE = ("FORMS = { { x = 1, id = 768, on = true } }; FORMFIGHT[768] = { [32] = { n = 'Rake', id = 1822, i = 132122 } }; "
       "SPELLS[8921] = { n = 'Moonfire', i = 136096 }")


def boot(form_on=True, stance=True):
    L = NBT.boot(pre=PRE)
    G = L.globals()
    # the caster's ZR + X (set 3, position 5): an In-combat Moonfire over an empty slot (the router's overlay)
    L.execute("PADMAP[3] = { [5] = { kind = 'combat', ov = true, base = 'none', c = { n = 'Moonfire', id = 8921, i = 136096 } } }")
    if not form_on:
        G.FORMS = L.eval("{ { x = 1, id = 768, on = false } }")
    G.OVERRIDE.stanceBar = "rightBar" if stance else None
    G.ROWS["uisw"](None, 35)                                            # the Nintendo bar on
    G.COMBAT = True
    G.RT = True
    W = G.WowCompanion
    W.nbar.tick(0.06)
    W.nbar.refresh()
    return L, G, W


def places(L, G, W):
    W.trigCd.list = None
    for f in list(G.EVENTS["SPELL_UPDATE_COOLDOWN"].values()) if G.EVENTS["SPELL_UPDATE_COOLDOWN"] else []:
        h = f.onOnEvent
        if h is not None:
            h(f, "SPELL_UPDATE_COOLDOWN")
    return W.trigCd.list


def main():
    L, G, W = boot()
    s = NBT.shown(L)
    chk("1. Cat Form, a fight, the Stance Bar over ZR: ZR + X shows the cat bar's own slot 77 (what the press fires), not the caster's Moonfire",
        s[4]["kind"] == "slot" and s[4]["s"] == 77, s[4])
    chk("1. ... Cat Form's own ZR + D-pad up (Rake) still shows there (the form's own first)", s[1]["id"] == 1822, s[1])
    p = places(L, G, W)
    chk("4. trigcd's place rt5 is the cat bar's slot 77 (its cooldown timed), not Moonfire",
        p is not None and p["rt5"] is not None and p["rt5"].k == "slot" and p["rt5"].s == 77, p and p["rt5"] and (p["rt5"].k, p["rt5"].s, p["rt5"].id))
    chk("4. ... and rt2 is Cat Form's own Rake", p is not None and p["rt2"] is not None and p["rt2"].id == 1822)
    chk("5. nothing raised, no error", G.RAISED == 0 and W.hudErrors == 0, (G.RAISED, W.hudLastError))

    L, G, W = boot(stance=False)
    s = NBT.shown(L)
    chk("2. no Stance Bar on ZR: ZR + X is the caster's In-combat Moonfire (m204's fallback)", s[4]["kind"] == "spell" and s[4]["id"] == 8921, s[4])
    p = places(L, G, W)
    chk("4. ... and trigcd's rt5 times Moonfire there", p is not None and p["rt5"] is not None and p["rt5"].id == 8921,
        p and p["rt5"] and (p["rt5"].k, p["rt5"].id))

    L, G, W = boot(form_on=False, stance=False)
    s = NBT.shown(L)
    chk("3. the caster in a fight: ZR + X is the caster's Moonfire", s[4]["kind"] == "spell" and s[4]["id"] == 8921, s[4])
    chk("5. nothing raised, no error", G.RAISED == 0 and W.hudErrors == 0, (G.RAISED, W.hudLastError))
    print("%d passed, %d failed" % (PASSES[0], len(FAILS)))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()

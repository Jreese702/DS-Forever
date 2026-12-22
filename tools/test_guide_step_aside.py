"""A GUIDE ADD-ON STEPS POLESTAR ASIDE (WowCompanionHub/Hub.lua hub97; feat/levelsmith, PR 668 rebased on our side): the public hook
WC.guideStepAside(owner, on), off-device under test_polestar_own_hide's world (Hub.lua under the hud-switches stub, Polestar 0.4.3.1's
shapes).

  A  an owner's ask hides Polestar's windows (alpha 0, the player's switch untouched, Polestar's own SetHidden never called, no record)
  B  the owner gives it back: Polestar's windows come back (alpha 1)
  C  two owners: hidden until the LAST one gives it back
  D  the player's switch on, then a guest on and off: still hidden (the player's word), and the guest never turns the switch off
  E  the read form: WC.guideStepAside(owner) -> true while that owner's ask holds; bad owners refused
  F  the app's flag ("ps") stays the player's switch only

Needs lupa. Exit code 1 on any failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_polestar_own_hide as po  # noqa: E402


def main():
    fails = []

    def chk(name, ok):
        print(("PASS " if ok else "FAIL ") + name)
        if not ok:
            fails.append(name)

    L, G = po.boot()
    gf = lambda: float(L.eval("GF:GetAlpha()"))
    rec = lambda: L.eval("WowCompanionDB and WowCompanionDB.psOwnHide and WowCompanionDB.psOwnHide[KEY]")
    chk("0. Hub hub97 and the hook", 'local HV = "hub101"' in open(po.HUB, encoding="utf-8").read()
        and L.eval("type(WowCompanion.guideStepAside)") == "function")

    chk("A1. an owner's ask: true", L.eval('WowCompanion.guideStepAside("LevelSmith", true)') is True)
    chk("A2. Polestar's guide window at alpha 0", gf() == 0)
    chk("A3. the player's switch untouched", L.eval("WowCompanion.hub.ps.hidden") is None)
    chk("A4. Polestar's own SetHidden never called, nothing recorded", int(L.eval("#OURS")) == 0 and rec() is None)

    L.execute('WowCompanion.guideStepAside("LevelSmith", false)')
    chk("B. given back: alpha 1 again", gf() == 1)

    L.execute('WowCompanion.guideStepAside("LevelSmith", true); WowCompanion.guideStepAside("Other", true)')
    L.execute('WowCompanion.guideStepAside("LevelSmith", false)')
    chk("C1. one of two owners gave it back: still hidden", gf() == 0)
    L.execute('WowCompanion.guideStepAside("Other", false)')
    chk("C2. the last one: shown", gf() == 1)

    L.execute("WowCompanion.hub.psSet(true)")
    L.execute('WowCompanion.guideStepAside("LevelSmith", true); WowCompanion.guideStepAside("LevelSmith", false)')
    chk("D1. the player's switch on, a guest on and off: still hidden", gf() == 0 and L.eval("WowCompanion.hub.ps.hidden") is True)
    L.execute("WowCompanion.hub.psSet(false)")
    chk("D2. the player's Off: shown", gf() == 1)

    L.execute('WowCompanion.guideStepAside("LevelSmith", true)')
    chk("E1. the read form", L.eval('WowCompanion.guideStepAside("LevelSmith")') is True
        and L.eval('WowCompanion.guideStepAside("Nobody")') is False)
    chk("E2. bad owners refused", L.eval('WowCompanion.guideStepAside(nil, true)') is False
        and L.eval('WowCompanion.guideStepAside("", true)') is False and L.eval("WowCompanion.guideStepAside(42, true)") is False)
    chk("F. the player's switch stays the only 'ps' word (still nil while only a guest hides)", L.eval("WowCompanion.hub.ps.hidden") is None
        or L.eval("WowCompanion.hub.ps.hidden") is False)
    L.execute('WowCompanion.guideStepAside("LevelSmith", false)')

    print("%d failed" % len(fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())

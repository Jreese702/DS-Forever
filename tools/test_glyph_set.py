"""THE BUTTON GLYPHS ARE THEIR OWN SETTING IN THE ADD-ON (issue 699, 1.0.51: one screen mode drew Nintendo faces on the top screen with
Xbox glyphs chosen - the add-on's glyphs followed the ABXY location, sent only when a room was opened by touch), off-device: the REAL
add-on files under the stub games the other suites use. The app sends the fourth page's code 33 then 10 / 11 / 12 (Nintendo / Xbox /
PlayStation); the add-on keeps it in its own saved table and says it back as dpadState's `gs`.

    python -B tools/test_glyph_set.py

  A THE CHANNEL: `gs` -1 at first; 33 then 11 = Xbox (gs 1, the lettered set with a Nintendo location); 10 = Nintendo; 12 = PlayStation
    (the lettered set); the app wings' 0 / 1 after 33 unchanged; a stale value (over 2 s) does nothing.
  B NO VALUE YET: the old rule (the layout's padLayout) as before.
  C NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API / secure attribute.
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401

import test_edit_preview as tep  # noqa: E402
import test_combat_bar_spot as tcb  # noqa: E402

ROOT = os.path.dirname(HERE)
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
fails = []
passes = 0


def chk(name, ok, got=""):
    global passes
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if ok:
        passes += 1
    else:
        fails.append(name)


def src(*p):
    return open(os.path.join(ADDONS, *p), encoding="utf-8").read()


def boot():
    W = tep.tct.boot()
    W.execute('WowCompanion.padMap.dpadBar(true); runTimers(NOW + 1)')
    return W


def gs(W):
    return W.eval('WowCompanion.padMap.dpadState()').gs


def send(W, v):
    tep.tct.padtab(W, 39, 38, 0, 33)
    tep.tct.padtab(W, v)
    W.execute('runTimers(NOW + 1)')


def part_a():
    print("\n-- A the channel (the Spells world)")
    W = boot()
    chk("A1. `gs` -1 at first (none sent yet)", gs(W) == -1, gs(W))
    W.execute('WowCompanionSpellsDB.padLayout = "swap"')
    send(W, 11)
    chk("A2. 33 then 11: Xbox (gs 1, saved \"ltr\") with the Nintendo location kept", gs(W) == 1
        and W.eval('WowCompanionSpellsDB.padGlyphs') == "ltr" and W.eval('WowCompanionSpellsDB.padLayout') == "swap", gs(W))
    chk("A3. the Xbox value leaves the app wings alone", W.eval('WowCompanion.padMap.appWingsOn()') is False)
    send(W, 10)
    chk("A4. 33 then 10: Nintendo (gs 0)", gs(W) == 0, gs(W))
    send(W, 12)
    chk("A5. 33 then 12: PlayStation (gs 2)", gs(W) == 2, gs(W))
    send(W, 1)
    chk("A6. 33 then 1: the app wings on, the glyphs kept", W.eval('WowCompanion.padMap.appWingsOn()') is True and gs(W) == 2)
    tep.tct.padtab(W, 39, 38, 0, 33)
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 10)
    W.execute('runTimers(NOW + 1)')
    chk("A7. a stale value (over 2 s after its pick) does nothing", gs(W) == 2, gs(W))
    W.execute('WowCompanionSpellsDB.padGlyphs = nil')
    chk("A8. none saved: -1", gs(W) == -1, gs(W))


def part_b():
    print("\n-- B the pictures (the bar's world)")
    L = tcb.boot()
    G = L.globals()
    L.execute('if type(WowCompanionSpellsDB) ~= "table" then WowCompanionSpellsDB = {} end')

    def atlas():
        return L.eval('WowCompanion.padGlyphAtlas("PAD1")[1]')

    def ring():
        return L.eval('WowCompanion.nbar.RING_GLYPH("PAD1", false)')

    chk("B0. the API is there", L.eval('type(WowCompanion.padGlyphsPlain) == "function"') is True)
    L.execute('WowCompanionSpellsDB.padLayout = nil; WowCompanionSpellsDB.padGlyphs = nil')
    chk("B1. nothing at all: Nintendo (the old default)", atlas() == "Gamepad_Rev_A_64", atlas())
    L.execute('WowCompanionSpellsDB.padLayout = "plain"')
    chk("B2. the plain layout, nothing sent: the lettered set (the old rule)", atlas() == "Gamepad_Ltr_A_64", atlas())
    L.execute('WowCompanionSpellsDB.padLayout = "swap"; WowCompanionSpellsDB.padGlyphs = "ltr"')
    chk("B3. the issue: Xbox glyphs with the Nintendo location = the lettered set", atlas() == "Gamepad_Ltr_A_64", atlas())
    chk("B4. ... and the ring's xbox letters", ring() == "gamepad-xbox1-buttona-normal", ring())
    L.execute('WowCompanionSpellsDB.padLayout = "plain"; WowCompanionSpellsDB.padGlyphs = "rev"')
    chk("B5. Nintendo glyphs with the Xbox location = Nintendo faces", atlas() == "Gamepad_Rev_A_64"
        and ring() == "gamepad-switch-128x-face-a-normal", (atlas(), ring()))
    L.execute('WowCompanionSpellsDB.padGlyphs = "shp"')
    chk("B6. PlayStation = the lettered set", atlas() == "Gamepad_Ltr_A_64", atlas())
    chk("B7. the layout (where the faces sit) still the location's own", L.eval('WowCompanion.nbar.layout()') == "plain")
    _ = G


def part_c():
    print("\n-- C no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    a = re.search(r"function WC\.padGlyphsPlain\(\).*?\nend", ab, re.S)
    b = re.search(r"-- THE GLYPH SET \(issue 699\).*?\n            end", bk, re.S)
    body = (a.group(0) if a else "") + (b.group(0) if b else "")
    chk("C1. the new code found", a is not None and b is not None)
    bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute",
                       "SaveBindings") if x in body]
    chk("C2. no CVar, binding, macro or secure attribute", not bad, bad)


if __name__ == "__main__":
    part_a()
    part_b()
    part_c()
    print("\n%d passed, %d failed" % (passes, len(fails)))
    sys.exit(1 if fails else 0)

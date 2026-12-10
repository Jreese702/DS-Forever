"""THE TOOLTIP'S STICK HOLD (Interact i190, Book b107; feat/tooltip-scroll, the user 2026-12-08: "I think that there should be a limit on
Item tooltip size, where the right stick needs to take over to scroll the whole thing", then "contextual, hold the camera if the tooltip
calls for it"), off-device: the REAL add-on files under tools/wowstub.py's stubbed game (Lua 5.1, as the game's).

    python -B tools/test_tip_stick_hold.py

  A nothing asked: no catch frame (the camera turns as before).
  B 39, 38, 0, 39 then 1: the catch shows; its handler keeps the RIGHT stick (false = handled: the camera holds) and passes the LEFT
    (true: the character still walks); then 0: hidden at once.
  C the lease: a lost 0 lets go TTL (10) s after the last 1; a 1 again within it renews it.
  D a fight: the first hold in a fight makes no protected call (no stick input turned on, nothing shown); once enabled out of a fight,
    Show / Hide work in a fight too.
  E no trace (the source): the new block calls no SetCVar / SetBinding / SetOverrideBinding* / macro API; Book's main chunk adds no local.
Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401
from wowstub import ADDONS, boot_world  # noqa: E402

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


HELPERS = r'''
function Frame:EnableGamePadStick(v) if InCombatLockdown() then error("blocked: EnableGamePadStick in a fight") end; self._stick = v and true or false end
function Frame:IsGamePadStickEnabled() return self._stick == true end
function catch() return rawget(_G, "WowCompanionTipStickCatch") end
function shown() local c = catch(); return c ~= nil and c._shown == true end
function stick(s) local c = catch(); return c.scripts.OnGamePadStick(c, s, 0, 0.9, 0.9) end
'''


def world():
    L, errs = boot_world()
    L.execute(HELPERS)
    return L, errs


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def hold(L, on):
    padtab(L, 39, 38, 0, 39)
    padtab(L, 1 if on else 0)


def main():
    it = src("WowCompanionInteract", "Interact.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    chk("0. Interact i190 and Book b107, their notes quote the user", 'local IV = "i193"' in it and 'local BV = "b108"' in bk
        and "hold the camera if the tooltip calls for it" in it and "hold the camera if the tooltip calls for it" in bk)

    L, errs = world()
    chk("0b. the world loads (Interact, Book and the rest)", errs == [] and list(L.eval('ERRS').values()) == [], errs)
    chk("0c. the API is there (WC.tipStickHold)", L.eval('type(WowCompanion.tipStickHold) == "function"') is True)

    print("\n-- A nothing asked")
    chk("A1. no catch frame: the camera turns as before", L.eval('catch() == nil') is True)

    print("\n-- B hold, then let go")
    hold(L, True)
    chk("B1. 39, 38, 0, 39 then 1: the catch shows, stick input on",
        L.eval('shown()') is True and L.eval('catch()._stick') is True)
    chk("B2. the right stick is kept (handled: the camera holds)", L.eval('stick("Right")') is False)
    chk("B3. ... by any of the game's names for it", L.eval('stick("Camera")') is False and L.eval('stick("Look")') is False)
    chk("B4. the left stick passes (the character still walks)", L.eval('stick("Left")') is True and L.eval('stick("Move")') is True)
    hold(L, False)
    chk("B5. then 0: hidden at once", L.eval('shown()') is False)
    chk("B6. the value with no fresh pick is a plain padtab column (nothing held)",
        (padtab(L, 1), L.eval('shown()'))[1] is False)

    print("\n-- C the lease")
    hold(L, True)
    L.execute('runTimers(NOW + 9)')
    chk("C1. 9 s later, no 0: still held", L.eval('shown()') is True)
    L.execute('runTimers(NOW + 1.5)')
    chk("C2. past 10 s with no word: let go by itself", L.eval('shown()') is False)
    hold(L, True)
    L.execute('runTimers(NOW + 4)')
    hold(L, True)                                                           # the app's renewal every 4 s
    L.execute('runTimers(NOW + 7)')
    chk("C3. renewed at 4 s: still held at 11 s", L.eval('shown()') is True)
    L.execute('runTimers(NOW + 4)')
    chk("C4. ... let go 10 s after the last 1", L.eval('shown()') is False)

    print("\n-- D a fight")
    L2, _ = world()
    L2.execute('COMBAT = true')
    hold(L2, True)
    chk("D1. the first hold in a fight: no protected call, nothing shown",
        L2.eval('shown()') is False and (L2.eval('catch() == nil') or L2.eval('catch()._stick ~= true')) and
        not any("blocked" in str(e) for e in L2.eval('ERRS').values()))
    L2.execute('COMBAT = false')
    hold(L2, True)
    chk("D2. out of the fight: enabled and shown", L2.eval('shown()') is True)
    hold(L2, False)
    L2.execute('COMBAT = true')
    hold(L2, True)
    chk("D3. enabled before: Show in a fight works", L2.eval('shown()') is True)
    hold(L2, False)
    chk("D4. ... and Hide", L2.eval('shown()') is False)

    print("\n-- E no trace")
    a = it.index("-- i190 THE TOOLTIP'S STICK HOLD")
    b = it.index("WC.tipStickHold = function", a)
    block = it[a:it.index("\nend\n", b)]
    chk("E1. no CVar, binding or macro call in the new block",
        not re.search(r'SetCVar|SetBinding|SetOverrideBinding|CreateMacro|EditMacro|SaveBindings', block))
    bstart = bk.index("-- b107 THE TOOLTIP'S STICK HOLD")
    bblock = bk[bstart:bk.index("P2.P4[39]", bstart) + 60]
    chk("E2. Book's code 39 calls nothing of the game", not re.search(r'SetCVar|SetBinding|Macro', bblock))
    chk("E3. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', bk)) == 114, len(re.findall(r'(?m)^local ', bk)))

    print("\n%d passed, %d failed" % (passes, len(fails)))
    sys.exit(1 if fails else 0)


main()

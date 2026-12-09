"""THE TARGET WHEEL WALKS (Radial.lua r32, fix/player-menu-move; the user, 2026-12-07: "when opening another players interact menu
sometimes they move out of range and I cant follow them because my left stick is stopped when its open, I need to be able to move
still"), off-device: the REAL Safety / TapPad / Radial files under tools/wowstub.py's stubbed game, Lua 5.1 as the game's.

    python tools/test_target_wheel_walk.py

Checks: while the guest "pad:radial" hold is the app's TARGET wheel's (its menu read, src "radial", less than TARGET_S before the hold),
the stick catch shows in mode "walk": the Left / Movement stick is passed on to the game (counted in pass) and the Right / Camera stick
kept; a hold with no such read (the item / spell / pause wheels), a read too old, a re-read after a run (again), a Party mode read and
the portrait's read all keep both sticks as before; another wheel's button (the pause / item arm hooks) ends the walk at once; the
class wheel still keeps both; nothing of the game's is written (no CVar, binding or macro calls). Exit code 1 on a failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lupa import lua51 as lupa                    # noqa: E402
from wowstub import ADDONS, GAME, docs            # noqa: E402

RADIAL = os.path.join(ADDONS, "WowCompanionSpells", "Radial.lua")
FILES = [os.path.join(ADDONS, "WowCompanion", "Safety.lua"), os.path.join(ADDONS, "WowCompanion", "TapPad.lua"), RADIAL]
SRC = open(RADIAL, encoding="utf-8").read()
fails = passes = 0
LEFT = ("Left", "Movement")
RIGHT = ("Right", "Camera")


def check(ok, name, got=''):
    global fails, passes
    if ok:
        passes += 1; print("PASS", name)
    else:
        fails += 1; print("FAIL", name, got)


def world():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute('''
function Frame:EnableGamePadStick(on) self._sticks = on and true or false end
function Frame:IsGamePadStickEnabled() return self._sticks == true end
-- Quests' menu read (WC.pmenu.read: unit, src, again); Radial hooks it once it exists
READS = 0
WowCompanion.pmenu = { read = function(unit, src, again) READS = READS + 1 end }
-- the other wheels' buttons (Hub): their OnClick hooks are the arm
CreateFrame("Button", "WowCompanionPadRadial"); CreateFrame("Button", "WowCompanionPadPause")
function clickHooks(n) for _, fn in ipairs(rawget(_G, n).hooks.OnClick or {}) do fn() end end
WRITES = 0
for _, n in ipairs({ "SetCVar", "SetBinding", "SetBindingClick", "SetBindingSpell", "SetBindingItem", "SetBindingMacro",
                     "SaveBindings", "CreateMacro", "EditMacro", "DeleteMacro", "SetOverrideBinding", "SetOverrideBindingClick" }) do
    local was = rawget(_G, n)
    _G[n] = function(...) WRITES = WRITES + 1; if type(was) == "function" then return was(...) end end
end
''')
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for p in FILES:
        load(open(p, encoding="utf-8").read(), '@' + os.path.basename(p))(os.path.basename(p))
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
    return L


def kept(L, stick):
    return L.eval('WowCompanion.radial.catch:GetScript("OnGamePadStick")(WowCompanion.radial.catch, "%s", 0.9, 0, 0.9)' % stick) is False


def hold(L, holder):
    L.execute('HOLDER = %s; WowCompanion.radial.stickSync()' % ('nil' if holder is None else '"%s"' % holder))


def mode(L):
    return L.eval('WowCompanion.radial.catch.mode')


def shown(L):
    return L.eval('WowCompanion.radial.catch:IsShown()') is True


# ---------------------------------------------------------------- 0. the header
check('local RV = "r34"' in SRC, "Radial.lua's tag is r33")
check("I need to be able to move still" in SRC and "r32 THE TARGET WHEEL WALKS" in SRC, "the header quotes the user")

L = world()
check(L.eval('ERRS[1]') is None, "the files load and log in with no error", L.eval('ERRS[1]'))
L.execute("WRITES = 0")                     # (TapPad's own login set-up is not this change's)
hold(L, None)
check(L.eval('WowCompanion.radial.catch.readHooked') is True, "the menu read is hooked once it exists")

# ---------------------------------------------------------------- 1. the target wheel: Y's read, then the hold -> walk
L.execute('WowCompanion.pmenu.read("target", "radial")')
check(L.eval('READS') == 1, "the hook leaves the read itself running")
L.execute('advance(1)')
hold(L, "pad:radial")
check(shown(L) and mode(L) == "walk", "the target wheel holds: the catch shows in mode walk", mode(L))
for s in LEFT:
    check(not kept(L, s), "the target wheel passes the %s stick on (the character walks)" % s)
for s in RIGHT:
    check(kept(L, s), "the target wheel keeps the %s stick (the camera; the app's aim)" % s)
check(L.eval('WowCompanion.radial.catch.pass') == len(LEFT), "the passed events counted", L.eval('WowCompanion.radial.catch.pass'))
L.execute('WowCompanion.pmenu.read("target", "radial", true); runTimers(NOW + 0.3)')      # a re-read after a run: still walking
hold(L, "pad:radial")
check(mode(L) == "walk", "a re-read after a run (again) changes nothing", mode(L))
hold(L, None)
check(not shown(L) and mode(L) is None, "let go: hidden, no mode")
off = docs(L, 0, 'radialstick')[-1]
check(off.get('on') is False and off.get('pass') == len(LEFT), "the off doc counts what was passed", off)

# ---------------------------------------------------------------- 2. the item / pause wheels: both kept, as before
hold(L, "pad:radial")
check(shown(L) and mode(L) is None, "a radial hold with no target read: both sticks kept (mode nil)", mode(L))
for s in LEFT + RIGHT:
    check(kept(L, s), "the item / spell / pause wheels keep the %s stick" % s)
hold(L, None)

# a read that is too old when the hold comes (a Y whose wheel never opened), then the item wheel
L.execute('WowCompanion.pmenu.read("target", "radial"); advance(10)')
hold(L, "pad:radial")
check(mode(L) is None, "a target read older than TARGET_S does not make a later hold walk", mode(L))
hold(L, None)

# a fresh read, then the item wheel's button before the hold: the arm ends it
L.execute('WowCompanion.pmenu.read("target", "radial"); clickHooks("WowCompanionPadRadial")')
hold(L, "pad:radial")
check(mode(L) is None, "the item wheel's button after a target read: both sticks kept", mode(L))
hold(L, None)

# the target wheel holds, then the pause wheel's button: walking ends at once
L.execute('WowCompanion.pmenu.read("target", "radial")')
hold(L, "pad:radial")
check(mode(L) == "walk", "the target wheel walks again")
L.execute('clickHooks("WowCompanionPadPause")')
hold(L, "pad:radial")
check(mode(L) is None and kept(L, "Left"), "the pause wheel's button over it: both sticks kept again", mode(L))
hold(L, None)

# ---------------------------------------------------------------- 3. other reads never walk
for args, what in (('"party1", "party"', "a Party mode read"), ('', "the portrait's read (no src)")):
    L.execute('WowCompanion.pmenu.read(%s)' % args)
    hold(L, "pad:radial")
    check(mode(L) is None, "%s does not make the radial hold walk" % what, mode(L))
    hold(L, None)

# ---------------------------------------------------------------- 4. the class wheel and a room: unchanged
L.execute('WowCompanion.pmenu.read("target", "radial")')
hold(L, "pad:class")
check(mode(L) == "class" and kept(L, "Left") and kept(L, "Right"), "the class wheel keeps both sticks (a target read does not matter)")
hold(L, "pad:quests")
check(not shown(L), "a room's guest: no catch")
hold(L, None)
check(L.eval('WRITES') == 0, "nothing of the game's written by the walk (no CVar, binding or macro call)", L.eval('WRITES'))
check(L.eval('ERRS[1]') is None, "no error through it all", L.eval('ERRS[1]'))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

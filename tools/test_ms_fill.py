"""Interact i189 / i193 MAKE SPACE'S HOLD-TO-DELETE: THE DELETE RUNS ON A's KEY-UP, NEVER AT THE FILL (fix/bags-hold-delete). The user on
test 1636: "I'm trying to hold to delete but I keeps saying the game kept thay item"; the device: "WCPROBE FILL fired-at-fill ... (A still
held)" then "WowCompanion blocked: DeleteCursorItem()" - the fill's C_Timer is no hardware event, so this client blocks DeleteCursorItem
there (ADDON_ACTION_BLOCKED). Off-device, the REAL Interact.lua under tools/wowstub.py's STRICT game: Make Space's A (LOOT.msPad, from the
PAD1 edges = padGrab's OnGamePadButtonDown / Up, the game's hardware event) with WC.bagsDestroy stood in for. THE DEVICE'S RULE, modelled:
the stand-in deletes only while HW is set (inside pad(), a key edge); anywhere else (a C_Timer) it is BLOCKED as the Thor blocked it -

  - the switch OFF (a release; a test build before its tap): held past the fill, nothing until the release; the release deletes once;
  - the release guard: the add-on starts OFF, only ACT.lootfill (the screen's "lootfill" cell, which only the app's TEST build taps:
    MakeSpaceFill.kt) turns it on, nothing else in the file sets it, and build_release.py builds with the test flag off unless --test-build;
  - the switch ON (now the probe's logging only): the fill makes NO game call ("held-to-fill" logged, the hold kept); the release (A's
    key-up, a hardware event) deletes ONCE; let go sooner = nothing; a blue / purple item: its Yes / No opens on the release (no delete);
  - every delete ran inside a key edge (never from a timer);
  - the logs: "held-to-fill", "fired-at-release ... (A key-up)" then "destroyed" (the slot empty);
  - refused: the game's ADDON_ACTION_BLOCKED words in the line, the item left ON the cursor is cleared (it goes back to its slot), the
    line says "refused ... cursor cleared, item back in the bag"; the player is told WHY: "the game blocked the delete (ADDON_ACTION_BLOCKED)",
    and "the game kept that item" only for a refusal with no blocked word;
  - no Lua error, no lockdown breach.

    python -B tools/test_ms_fill.py
"""
import json
import os
import re
import sys

from wowstub import boot_world

fails = passes = 0
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
BAG = { ["0 3"] = { id = 2589, q = 1 }, ["0 4"] = { id = 7000, q = 3 } }
HELD = false
DESTROYS, CLEARS = {}, 0
GAME_REFUSES = false
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
C_Container = fallback({
    GetContainerItemInfo = function(b, s) local it = BAG[b .. " " .. s]; if it then return { itemID = it.id, quality = it.q } end end,
    GetContainerItemID = function(b, s) local it = BAG[b .. " " .. s]; return it and it.id end,
})
GetCursorInfo = function() if HELD then return "item", HELD end end
CursorHasItem = function() return HELD and true or false end
ClearCursor = function() CLEARS = CLEARS + 1; HELD = false end
InCombatLockdown = function() return false end
'''

L, errs = boot_world(pre=PRE)
check(not errs, "the add-ons load", errs)
L.execute('''
-- Bags' delete, stood in for: the pick-up, then the game deletes (the slot empties) or refuses (the item stays on the cursor: the
-- worst case, Bags' own settle not run). THE DEVICE'S RULE: DeleteCursorItem outside a hardware event (HW unset: a C_Timer) is BLOCKED
HW, NOTHW = false, 0
WowCompanion.bagsDestroy = function(bag, sl, id, rare)
    DESTROYS[#DESTROYS + 1] = bag .. " " .. sl .. " " .. id
    if not HW then NOTHW = NOTHW + 1 end
    HELD = id
    if GAME_REFUSES or not HW then
        fire("ADDON_ACTION_BLOCKED", "WowCompanion", "DeleteCursorItem()")
        return false, "refused"
    end
    HELD = false
    BAG[bag .. " " .. sl] = nil
    return true
end
LOOT = __IN.LOOT
LOOT.auto = function() end
LOOT.full, LOOT.ms, LOOT.CS.on = true, "craft", true
CUR = "bag 0 3 2589"
RUNS = {}
function cur() return CUR end
function run(cmd) RUNS[#RUNS + 1] = cmd; __IN.ACT[cmd:match("^(%S+)")](cmd:match("^%S+ (%S+) (%S+) (%S+)")) end
-- one key edge: the game's hardware event lasts exactly as long as the handler (padGrab's OnGamePadButtonDown / Up)
function pad(down) HW = true; LOOT.msPad(down, cur, run); HW = false end
''')
n = lambda: int(L.eval('#DESTROYS'))


def probes():
    out = []
    for i in range(1, int(L.eval('#SENT')) + 1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == 'wcprobe':
            out.append(d.get('w', ''))
    return out


# 1. THE SWITCH OFF (a release; a test build before its tap): the delete stays on the release
check(L.eval('LOOT.FILL.on') is False, "1a. the add-on starts with the switch OFF")
L.execute('pad(true); advance(1.5)')
check(n() == 0, "1b. off: held past the fill, nothing yet (A still down)", n())
L.execute('pad(false)')
check(n() == 1 and L.eval('DESTROYS[1]') == "0 3 2589", "1c. off: the release deletes, once", n())
check(not [w for w in probes() if 'fired-at-fill' in w], "1d. off: no fire-at-fill line")

# 2. THE RELEASE GUARD
src = open(os.path.join(ROOT, 'companion/app/src/main/assets/companion/addons/WowCompanionInteract/Interact.lua'), encoding='utf-8').read()
sets = re.findall(r'FILL\.on\s*=\s*true', src)
check(len(sets) == 1 and re.search(r'function ACT\.lootfill\(\)[^\n]*\n[^\n]*\n\s*if not LOOT\.FILL\.on then LOOT\.FILL\.on = true', src),
      "2a. only ACT.lootfill (the test build's cell) turns the switch on", len(sets))
check('LOOT.FILL = { on = false }' in src, "2b. the switch's default is off in the file")
calls = re.findall(r'ACT\.lootfill\s*\(|(?:navRun|dispatch|run)\(\s*"lootfill', src)
check(len(calls) == 1, "2c. the add-on never runs the command itself (only the cell's tap does)", calls)
kt = open(os.path.join(ROOT, 'companion/app/src/main/java/com/jrees/wowcompanion/MakeSpaceFill.kt'), encoding='utf-8').read()
check('fun due(test: Boolean' in kt and 'test && !on' in kt, "2d. the app taps the cell only in a test build (MakeSpaceFill.due)")
br = open(os.path.join(ROOT, 'tools/build_release.py'), encoding='utf-8').read()
check('"-PdsfTestBuild=" + ("true" if args.test_build else "false")' in br, "2e. build_release.py: the test flag off unless --test-build")
gr = open(os.path.join(ROOT, 'dsforever/build.gradle.kts'), encoding='utf-8').read()
check('((findProperty("dsfTestBuild") as String?) == "true")' in gr, "2f. BuildConfig.TEST_BUILD true only when asked for")
L.execute('LOOT.full = false; __IN.ACT.lootfill(); LOOT.full = true')
check(L.eval('LOOT.FILL.on') is False, "2g. the command refuses with no Make Space screen up")

# 3. THE SWITCH ON (the test build's probe): the fill makes no game call; A's key-up deletes, once
L.execute('BAG["0 3"] = { id = 2589, q = 1 }; DESTROYS = {}; SENT = {}; __IN.ACT.lootfill()')
check(L.eval('LOOT.FILL.on') is True, "3a. the test build's cell turns it on")
check([w for w in probes() if 'switch on' in w], "3b. logged: WCPROBE FILL switch on", probes())
L.execute('pad(true); advance(0.5)')
check(n() == 0, "3c. half a second held: nothing yet", n())
L.execute('advance(0.55)')
check(n() == 0, "3d. the fill (A still held): NO delete from the fill's timer (the device blocks it there)", n())
check(L.eval('LOOT.hold and LOOT.hold.id') == "bag 0 3 2589", "3e. the hold is kept to the release (the app's ring stays full)")
check(any(w.startswith('WCPROBE FILL held-to-fill bag 0 3 item 2589') for w in probes()), "3f. logged: held-to-fill", probes())
L.execute('advance(2); pad(false)')
check(n() == 1 and L.eval('DESTROYS[1]') == "0 3 2589", "3g. the release (A's key-up) deletes, once", n())
check(int(L.eval('NOTHW')) == 0, "3h. the delete ran inside the key edge (a hardware event), never from a timer", L.eval('NOTHW'))
L.execute('advance(2)')
p = probes()
check(any(w.startswith('WCPROBE FILL fired-at-release bag 0 3 item 2589') and 'key-up' in w for w in p), "3i. logged: fired-at-release", p)
check(any(w.startswith('WCPROBE FILL destroyed bag 0 3 item 2589') for w in p), "3j. logged: destroyed", p)
check(not any('fired-at-fill' in w for w in p), "3k. never fired at the fill", p)

# 4. let go sooner: nothing, and that press's timer never fires later
L.execute('BAG["0 3"] = { id = 2589, q = 1 }; DESTROYS = {}; pad(true); advance(0.6); pad(false); advance(2)')
check(n() == 0, "4a. let go sooner: no delete, then or later", n())
# moved off the item before the release: nothing
L.execute('pad(true); advance(0.5); CUR = "bag 0 4 7000"; advance(1); pad(false); CUR = "bag 0 3 2589"')
check(n() == 0, "4b. the cursor moved off before the release: nothing", n())

# 5. blue / purple: nothing at the fill; the release opens the Yes / No (no delete) - its Yes is the NEXT press
L.execute('CUR = "bag 0 4 7000"; pad(true); advance(1.05)')
check(n() == 0 and L.eval('LOOT.rare') is None, "5a. rare: nothing at the fill", n())
L.execute('pad(false)')
check(n() == 0 and L.eval('LOOT.rare and LOOT.rare.id') == 7000, "5b. rare: the release opens its Yes / No, nothing deleted", n())
L.execute('LOOT.rare = nil; CUR = "bag 0 3 2589"')

# 6. REFUSED ON THE RELEASE (the game says no anyway): its words logged, the item never left on the cursor, the player told why
L.execute('SENT = {}; GAME_REFUSES = true; CLEARS = 0; pad(true); advance(1.05); pad(false)')
check(n() == 1, "6a. refused: the one delete tried at the release", n())
check(L.eval("HELD") is False and int(L.eval('CLEARS')) >= 1, "6b. the item left on the cursor is cleared at once (back in its slot)")
check(L.eval('BAG["0 3"] and BAG["0 3"].id') == 2589, "6c. the item is still in the bag")
L.execute('advance(2)')
p = probes()
ref = [w for w in p if w.startswith('WCPROBE FILL refused bag 0 3 item 2589')]
check(ref and 'ADDON_ACTION_BLOCKED WowCompanion DeleteCursorItem()' in ref[0], "6d. logged: refused, with the game's blocked words", p)
check(ref and 'refused' in ref[0] and 'cursor' in ref[0], "6e. the line says where the item is", ref)
L.execute('pad(true); advance(0.2); pad(false)')
check(n() == 1, "6f. a short press after a refusal does nothing more", n())


def acks(cmd):
    out = []
    for i in range(1, int(L.eval('#SENT')) + 1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == 'interactack' and d.get('cmd') == cmd:
            out.append(d)
    return out


bad = [d for d in acks('lootdel 0 3 2589') if d.get('ok') is False]
check(bad and bad[-1].get('why') == "the game blocked the delete (ADDON_ACTION_BLOCKED)",
      "6g. the player is told the game BLOCKED it (not 'kept that item')", bad)
# a refusal that left the cursor busy only at the answer (the game's pick-up landed late): cleared there
L.execute('SENT = {}; GAME_REFUSES = false; local w = { bag = 0, slot = 3, id = 2589, ok = true }; HELD = 2589; CLEARS = 0; LOOT.fillAnswer(w)')
p = probes()
check(L.eval("HELD") is False and int(L.eval('CLEARS')) == 1 and any('cursor cleared' in w for w in p),
      "6h. an item still on the cursor at the answer: cleared, said", p)
# a refusal with no blocked word (the item locked, ...): "the game kept that item"
L.execute("""SENT = {}; HELD = false
local real = WowCompanion.bagsDestroy
WowCompanion.bagsDestroy = function() return false, "refused" end
HW = true; __IN.ACT.lootdel("0", "3", "2589"); HW = false
WowCompanion.bagsDestroy = real
advance(1)""")
bad = [d for d in acks('lootdel 0 3 2589') if d.get('ok') is False]
check(bad and bad[-1].get('why') == "the game kept that item", "6i. no blocked word: 'the game kept that item'", bad)

# 7. no error, no breach
check(int(L.eval('#ERRS')) == 0, "7a. no Lua error", L.eval('ERRS[1]'))
check(int(L.eval('#VIOL')) == 0, "7b. no lockdown breach")

print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

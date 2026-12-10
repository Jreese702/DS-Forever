"""SINGLE SCREEN MODE'S LAYOUT EDITOR, THE ADD-ON'S HALF (Book b91, PadMap m210, ActionBar nbar37; the user, 2026-11-30: "I am really
unhappy with the homescreen for single screen so I need you to make me edit tools so that I can size everything (including fonts) ...
give me a home layout and combat layout to configure by hand"), off-device: the REAL add-on files under the stub games the other suites
use. The app's editor sends the Wings' place for single screen mode (SingleLayout.wingsWire: Home layout's spread / lift / scale, then
Combat layout's, 20 = the add-on's own place) by the fourth page's codes 22-27 (int/1549: were 20-25, over the radial icons' 16-21) and the value's column.

    python -B tools/test_single_wings_place.py

  A THE CHANNEL (test_single_top.py's world): 39, 38, 0, 22 + i, then N sets value i + 1 to N; dpadState's `wp` says all six
    ("20,20,20,20,20,20" at first) and a padmap goes out; the pick lasts 2 s; a value with no pick is a plain padtab (no change);
    IN MEMORY ONLY (the saved variables as they were); the earlier fourth-page codes still their own (0 / 1 the mode); Book's main
    chunk adds no local.
  B THE WINGS (test_wings_rest.py's scene, single screen mode on): every value 20 - exactly as before; Home layout's values at rest
    (each half SPREAD px a step further out, LIFT px a step up, the size SCALE a step); a fight - Combat layout's at the fight spot;
    the fight's end - Home layout's again; two screens (the mode off) - nothing of it, whatever `wp` holds.
  C NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API.
No device is read. Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401

import test_edit_preview as tep  # noqa: E402
import test_wings_rest as twr  # noqa: E402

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


SER = ('(function() local function ser(v, d) if type(v) ~= "table" then return tostring(v) end; if d > 8 then return "?" end; '
       'local ks = {}; for k in pairs(v) do ks[#ks + 1] = tostring(k) end; table.sort(ks); local o = {}; '
       'for _, k in ipairs(ks) do local x = v[k]; if x == nil then x = v[tonumber(k)] end; o[#o + 1] = k .. "=" .. ser(x, d + 1) end; '
       'return "{" .. table.concat(o, ",") .. "}" end; SER = ser; return ser(WowCompanionSpellsDB, 0) end)()')


# ------------------------------------------------------------------------------------------------------------ A the channel
def part_a():
    print("\n-- A the channel (Book b91 / PadMap m210)")
    pm_src = src("WowCompanionSpells", "PadMap.lua")
    bk_src = src("WowCompanionSpells", "Book.lua")
    chk("A0. PadMap m210, Book b91 and their notes", 'local PV = "m234"' in pm_src and "m210 SINGLE SCREEN MODE'S LAYOUT EDITOR" in pm_src
        and 'local BV = "b108"' in bk_src and "b91 SINGLE SCREEN MODE'S LAYOUT EDITOR" in bk_src)
    W = tep.tct.boot()
    pm = 'WowCompanion.padMap'
    chk("A1. the API is there (wingsSet / wingsPlace)",
        W.eval('type(%s.wingsSet) == "function" and type(%s.wingsPlace) == "function"' % (pm, pm)) is True)
    if W.eval('type(%s.wingsSet) ~= "function"' % pm):
        return
    W.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')

    def wp():
        return W.eval(pm + '.dpadState()').wp

    db0 = W.eval(SER)
    chk("A2. `wp` at first: all six 20", wp() == "20,20,20,20,20,20", wp())
    n0 = int(W.eval('#SENT'))
    tep.tct.padtab(W, 39, 38, 0, 24)
    tep.tct.padtab(W, 30)
    W.execute('runTimers(NOW + 1)')
    chk("A3. 39, 38, 0, 24 then 30: Home layout's scale (value 3) = 30", wp() == "20,20,30,20,20,20", wp())
    sent = []
    for i in range(n0 + 1, int(W.eval('#SENT')) + 1):
        try:
            d = json.loads(W.eval('SENT[%d]' % i))
        except Exception:      # noqa: BLE001
            continue
        if isinstance(d, dict) and d.get('type') == 'padmap':
            sent.append(((d.get('m') or {}).get('dpad') or {}).get('wp'))
    chk("A4. a padmap with the new `wp` sent (the app stops re-sending)", "20,20,30,20,20,20" in sent, sent)
    for i in range(6):
        tep.tct.padtab(W, 39, 38, 0, 22 + i)
        tep.tct.padtab(W, 10 + i)
    W.execute('runTimers(NOW + 1)')
    chk("A5. every one of the six codes sets its own value", wp() == "10,11,12,13,14,15", wp())
    tep.tct.padtab(W, 39, 38, 0, 22)
    W.execute('NOW = NOW + 3; runTimers(NOW + 1)')
    tep.tct.padtab(W, 39)
    chk("A6. the pick lasts 2 s: a late value is not one", wp().split(",")[0] == "10", wp())
    W.execute('NOW = NOW + 3; runTimers(NOW + 1)')
    tep.tct.padtab(W, 25)
    chk("A7. a value with no pick changes nothing", wp() == "10,11,12,13,14,15", wp())
    chk("A8. nothing saved: the saved variables as they were", W.eval('SER(WowCompanionSpellsDB, 0)') == db0)
    tep.tct.padtab(W, 39, 38, 0, 1)
    W.execute('runTimers(NOW + 1)')
    chk("A9. the fourth page's 1 is still the mode", W.eval(pm + '.single()') is True)
    chk("A10. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', bk_src)) == 114, len(re.findall(r'(?m)^local ', bk_src)))
    chk("A11. wingsSet refuses what is not a value", W.eval(pm + '.wingsSet(7, 20)') is False and W.eval(pm + '.wingsSet(1, 40)') is False
        and W.eval(pm + '.wingsSet(1, -1)') is False)
    W2 = tep.tct.boot()
    W2.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')
    chk("A12. a /reload: back to 20 (in memory only)", W2.eval(pm + '.dpadState()').wp == "20,20,20,20,20,20")


# ------------------------------------------------------------------------------------------------------------ B the Wings
def scene(single, wp):
    L, G, tick = twr.scene(single)
    L.execute('WP = {%s}; WowCompanion.padMap.wingsPlace = function() return WP end' % ",".join(str(v) for v in wp))
    tick(4)
    return L, G, tick


def settle(G, tick, combat):
    G.COMBAT = combat
    tick(int(0.5 / twr.DT))


def part_b():
    print("\n-- B the Wings (ActionBar nbar37)")
    ab = src("WowCompanion", "ActionBar.lua")
    chk("B0. ActionBar nbar37 and its note", 'local NB = { V = "nbar52"' in ab and "nbar37 SINGLE SCREEN MODE'S LAYOUT EDITOR" in ab)
    # the plain place (all 20) at rest and in a fight
    L0, G0, t0 = scene(True, [20] * 6)
    rest0 = twr.last(G0)
    settle(G0, t0, True)
    fight0 = twr.last(G0)
    L1, G1, t1 = twr.scene(True)
    chk("B1. all 20: exactly as before (at rest)", all(abs(a - b) < 0.01 for a, b in zip(rest0, twr.last(G1))), (rest0, twr.last(G1)))
    # Home layout: spread +2 (32 px), lift +3 (24 px), scale +4 (x 1.1); Combat layout: spread -1, lift -2, scale -4
    L, G, tick = scene(True, [22, 23, 24, 19, 18, 16])
    tick(int(0.5 / twr.DT))
    r = twr.last(G)
    chk("B2. at rest: each half 32 px further out", abs((rest0[0] - r[0]) - 32) < 0.01 and abs((r[2] - rest0[2]) - 32) < 0.01, (rest0, r))
    chk("B3. at rest: 24 px up", abs((rest0[1] - r[1]) - 24) < 0.01 and abs((rest0[3] - r[3]) - 24) < 0.01, (rest0, r))
    chk("B4. at rest: the size x 1.1", abs(r[4] / rest0[4] - 1.1) < 0.001, (rest0[4], r[4]))
    settle(G, tick, True)
    f = twr.last(G)
    chk("B5. in a fight: Combat layout's - 16 px closer, 16 px down, x 0.9", abs((f[0] - fight0[0]) - 16) < 0.01 and abs((fight0[2] - f[2]) - 16) < 0.01
        and abs((f[1] - fight0[1]) - 16) < 0.01 and abs(f[4] / fight0[4] - 0.9) < 0.001, (fight0, f))
    settle(G, tick, False)
    chk("B6. the fight's end: Home layout's again", all(abs(a - b) < 0.01 for a, b in zip(r, twr.last(G))), (r, twr.last(G)))
    # two screens: nothing of it
    L2, G2, t2 = twr.scene(False)
    L2.execute("WowCompanion.padMap.combatTopOn = function() return true end; WP = {30,30,30,30,30,30}; "
               "WowCompanion.padMap.wingsPlace = function() return WP end")
    G2.COMBAT = True
    t2(60)
    L3, G3, t3 = twr.scene(False)
    L3.execute("WowCompanion.padMap.combatTopOn = function() return true end")
    G3.COMBAT = True
    t3(60)
    chk("B7. two screens: the fight's Wings as before whatever `wp` says", all(abs(a - b) < 0.01 for a, b in zip(twr.last(G2), twr.last(G3))),
        (twr.last(G2), twr.last(G3)))
    # settled: the same spot table frame after frame (no table per tick)
    L.execute("CUR0 = WowCompanion.nbar.top.cur; N0 = #PLACED")
    tick(3)
    chk("B8. settled: the same spot every frame, nothing placed again", L.eval("WowCompanion.nbar.top.cur == CUR0 and #PLACED == N0") is True,
        (L.eval("WowCompanion.nbar.top.cur == CUR0"), L.eval("#PLACED - N0")))


# ------------------------------------------------------------------------------------------------------------ C no trace
def part_c():
    print("\n-- C no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    pm = src("WowCompanionSpells", "PadMap.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    m = re.search(r"function NB\.singlePlace\(sp\).*?\nend", ab, re.S)
    w = re.search(r"R\.wp = \{.*?\nend", pm, re.S)
    b = re.search(r"-- b91 SINGLE SCREEN MODE'S LAYOUT EDITOR.*?end end", bk, re.S)
    body = (m.group(0) if m else "") + (w.group(0) if w else "") + (b.group(0) if b else "")
    chk("C1. the new code found", m is not None and w is not None and b is not None)
    bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute", "SaveBindings")
           if x in body]
    chk("C2. no CVar / binding / macro / secure attribute", not bad, bad)


part_a()
part_b()
part_c()
print("\n%d passed, %d failed" % (passes, len(fails)))
sys.exit(1 if fails else 0)

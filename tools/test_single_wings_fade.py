"""THE WINGS' FADE, THE ADD-ON'S HALF (Book b93, PadMap m215, ActionBar nbar40; the user, 2026-12-01: "When a menu opens the Wings fade
out, not lift"), off-device: the REAL add-on files under the stub games the other suites use. The app (CompanionHost.wingsFadeSet,
PadMapModel.wingsFadeCells) sends the fourth page's code 28 and the value's column - 1 = one of its menus is up over the game, 0 = none.

    python -B tools/test_single_wings_fade.py

  A THE CHANNEL (test_single_top.py's world): 39, 38, 0, 28 then 1 sets it; dpadState's `mu` says it (1) - only while single screen
    mode is on; 0 clears it; the pick lasts 2 s; a value with no pick is a plain padtab; IN MEMORY ONLY (the saved variables as they
    were); the other fourth-page codes still their own; Book's main chunk adds no local; a /reload: 0.
  B THE WINGS (test_wings_rest.py's scene): a menu up - the Wings fade to 0 over NB.MF.S (0.18 s), their place untouched (no lift);
    the menu gone - back to 1 the same way; two screens (the mode off) - nothing of it; settled - nothing placed again.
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


def part_a():
    print("\n-- A the channel (Book b93 / PadMap m215)")
    pm_src = src("WowCompanionSpells", "PadMap.lua")
    bk_src = src("WowCompanionSpells", "Book.lua")
    chk("A0. PadMap m215, Book b93 and their notes", 'local PV = "m225"' in pm_src and "m215 THE WINGS' FADE" in pm_src
        and 'local BV = "b100"' in bk_src and "b93 THE WINGS' FADE" in bk_src)
    W = tep.tct.boot()
    pm = 'WowCompanion.padMap'
    chk("A1. the API is there (menuFade / menuUp)", W.eval('type(%s.menuFade) == "function" and type(%s.menuUp) == "function"' % (pm, pm)) is True)
    if W.eval('type(%s.menuFade) ~= "function"' % pm):
        return
    W.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')

    def mu():
        return W.eval(pm + '.dpadState()').mu

    db0 = W.eval(SER)
    chk("A2. `mu` at first: 0", mu() == 0, mu())
    tep.tct.padtab(W, 39, 38, 0, 28)
    tep.tct.padtab(W, 1)
    W.execute('runTimers(NOW + 1)')
    chk("A3. two screens: 28 then 1 holds the word, but `mu` stays 0 (single screen mode only)", mu() == 0 and W.eval(pm + '.menuUp()') is False, mu())
    tep.tct.padtab(W, 39, 38, 0, 1)                          # single screen mode on
    W.execute('runTimers(NOW + 1)')
    chk("A4. single screen mode on: the held word says 1", mu() == 1 and W.eval(pm + '.menuUp()') is True, mu())
    n0 = int(W.eval('#SENT'))
    tep.tct.padtab(W, 39, 38, 0, 28)
    tep.tct.padtab(W, 0)
    W.execute('runTimers(NOW + 1)')
    chk("A5. 28 then 0: the menu gone (`mu` 0)", mu() == 0, mu())
    sent = []
    for i in range(n0 + 1, int(W.eval('#SENT')) + 1):
        try:
            d = json.loads(W.eval('SENT[%d]' % i))
        except Exception:      # noqa: BLE001
            continue
        if isinstance(d, dict) and d.get('type') == 'padmap':
            sent.append(((d.get('m') or {}).get('dpad') or {}).get('mu'))
    chk("A6. a padmap with the new `mu` sent (the app stops re-sending)", 0 in sent, sent)
    tep.tct.padtab(W, 39, 38, 0, 28)
    W.execute('NOW = NOW + 3; runTimers(NOW + 1)')
    tep.tct.padtab(W, 1)
    chk("A7. the pick lasts 2 s: a late value is not one", mu() == 0, mu())
    W.execute('NOW = NOW + 3; runTimers(NOW + 1)')
    tep.tct.padtab(W, 39, 38, 0, 28)
    tep.tct.padtab(W, 1)
    W.execute('runTimers(NOW + 1)')
    chk("A8. set again", mu() == 1, mu())
    tep.tct.padtab(W, 39, 38, 0, 0)                          # single screen mode off
    W.execute('runTimers(NOW + 1)')
    chk("A9. single screen mode off: `mu` 0 whatever the word", mu() == 0 and W.eval(pm + '.menuUp()') is False, mu())
    chk("A10. nothing saved: the saved variables as they were", W.eval('SER(WowCompanionSpellsDB, 0)') == db0)
    tep.tct.padtab(W, 39, 38, 0, 22)
    tep.tct.padtab(W, 30)
    W.execute('runTimers(NOW + 1)')
    chk("A12. the Wings' place codes still their own: 22 then 30 = Home spread 30", W.eval(pm + '.dpadState()').wp.split(",")[0] == "30", W.eval(pm + '.dpadState()').wp)
    chk("A13. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', bk_src)) == 114, len(re.findall(r'(?m)^local ', bk_src)))
    chk("A14. menuFade refuses what is not a word", W.eval(pm + '.menuFade(1)') is False and W.eval(pm + '.menuFade(nil)') is False)
    W2 = tep.tct.boot()
    W2.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')
    chk("A15. a /reload: 0 (in memory only)", W2.eval(pm + '.dpadState()').mu == 0)


def part_b():
    print("\n-- B the Wings (ActionBar nbar40)")
    ab = src("WowCompanion", "ActionBar.lua")
    chk("B0. ActionBar nbar40 and its note", 'local NB = { V = "nbar46"' in ab and "nbar40 THE WINGS' FADE" in ab)
    L, G, tick = twr.scene(True)
    L.execute('MU = false; WowCompanion.padMap.menuUp = function() return MU end')
    tick(int(0.5 / twr.DT))
    T = G.WowCompanion.nbar.top
    rest = twr.last(G)
    chk("B1. no menu: the Wings whole (alpha 1)", abs(float(T.alpha) - 1) < 1e-6, T.alpha)
    L.execute('MU = true')
    tick(int(0.09 / twr.DT))
    half = float(T.alpha)
    chk("B2. a menu up: half way out after about 90 ms (%.2f)" % half, 0.3 < half < 0.7, half)
    tick(int(0.15 / twr.DT))
    chk("B3. ... gone by 0.18 s (alpha 0)", float(T.alpha) == 0, T.alpha)
    chk("B4. ... where they stood: no lift, no move", all(abs(a - b) < 0.01 for a, b in zip(rest, twr.last(G))), (rest, twr.last(G)))
    L.execute("N0 = #PLACED")
    tick(5)
    chk("B5. settled while gone: nothing placed again", L.eval("#PLACED == N0") is True, L.eval("#PLACED - N0"))
    L.execute('MU = false')
    tick(int(0.25 / twr.DT))
    chk("B6. the menu gone: back to 1 the same way", abs(float(T.alpha) - 1) < 1e-6, T.alpha)
    # two screens: nothing of it
    L2, G2, t2 = twr.scene(False)
    L2.execute('WowCompanion.padMap.combatTopOn = function() return true end; WowCompanion.padMap.menuUp = function() return false end')
    G2.COMBAT = True
    t2(60)
    chk("B7. two screens (menuUp false outside single screen mode): the fight's Wings whole", abs(float(G2.WowCompanion.nbar.top.alpha or 1) - 1) < 1e-6,
        G2.WowCompanion.nbar.top.alpha)


def part_c():
    print("\n-- C no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    pm = src("WowCompanionSpells", "PadMap.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    m = re.search(r"function NB\.menuFadeStep\(\).*?\nend", ab, re.S)
    w = re.search(r"R\.menu = \{.*?R\.menuUp = function\(\).*?end", pm, re.S)
    b = re.search(r"-- b93 THE WINGS' FADE.*?P2\.P4\[28\].*?end", bk, re.S)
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

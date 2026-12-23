"""COOLDOWN NUMBERS, THE ADD-ON'S HALF (ActionBar nbar42, PadMap m221, Book b98; the user, 2026-12-05: "We need to add a setting to
show cooldown numbers on both the tap to cast bar and action bar. My preference is that it hides but others may want it"), off-device:
the REAL add-on files under the stub games the other suites use. The app's Settings > Controller > Buttons "Cooldown numbers" (OFF by
default) is sent as the fourth page's code 35 (off) / 36 (on).

    python -B tools/test_cd_numbers.py

  A THE CHANNEL (test_single_wings_fade.py's world): `cn` 0 at first; 39, 38, 0, 36 sets it (1) and hands it to ActionBar's
    WC.cdnSet at once; 35 clears it; IN MEMORY ONLY (the saved variables as they were); a /reload says 0; Book's main chunk adds no local.
  B THE BAR, OFF (test_nintendo_bar.py's scene, the ZR layer: Earth Shock cooling): no number read, no tick work, no FontString made,
    no event frame.
  C THE BAR, ON: the cooling button wears its seconds, centred on the icon, white with a thick outline; its text set again only when
    the shown whole number changes; "4m" past a minute; hidden for the GCD (1.5 s) and when it stops cooling; a not-usable (grey) button
    cooling its own cooldown wears it too (issue 720, nbar58: the condition and the cooldown are two layers; nbar42 left it out);
    in a fight (the times secret) the learned length counted from the moment it was first seen cooling, never a secret touched; OFF
    again: every number hidden, no more work.
  D NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API and never names the countdown CVar.
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401

import test_edit_preview as tep  # noqa: E402
import test_nintendo_bar as tnb  # noqa: E402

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
    print("\n-- A the channel (Book b98 / PadMap m221)")
    pm_src = src("WowCompanionSpells", "PadMap.lua")
    bk_src = src("WowCompanionSpells", "Book.lua")
    chk("A0. PadMap m221, Book b98 and their notes", 'local PV = "m251"' in pm_src and "m221 COOLDOWN NUMBERS" in pm_src
        and 'local BV = "b113"' in bk_src and "b98 COOLDOWN NUMBERS" in bk_src)
    W = tep.tct.boot()
    pm = 'WowCompanion.padMap'
    chk("A1. the API is there (cdNumbers / cdNumbersOn)",
        W.eval('type(%s.cdNumbers) == "function" and type(%s.cdNumbersOn) == "function"' % (pm, pm)) is True)
    if W.eval('type(%s.cdNumbers) ~= "function"' % pm):
        return
    W.execute('CDNSET = {}; WowCompanion.cdnSet = function(on) CDNSET[#CDNSET + 1] = on end')
    W.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')

    def cn():
        return W.eval(pm + '.dpadState()').cn

    db0 = W.eval(SER)
    chk("A2. `cn` at first: 0 (off by default)", cn() == 0, cn())
    tep.tct.padtab(W, 39, 38, 0, 36)
    W.execute('runTimers(NOW + 1)')
    chk("A3. 39, 38, 0, 36: on (`cn` 1)", cn() == 1 and W.eval(pm + '.cdNumbersOn()') is True, cn())
    chk("A4. ... handed to ActionBar at once (WC.cdnSet(true))", W.eval('#CDNSET') == 1 and W.eval('CDNSET[1]') is True,
        W.eval('#CDNSET'))
    tep.tct.padtab(W, 39, 38, 0, 35)
    W.execute('runTimers(NOW + 1)')
    chk("A5. 39, 38, 0, 35: off (`cn` 0, WC.cdnSet(false))", cn() == 0 and W.eval('CDNSET[#CDNSET]') is False, cn())
    chk("A6. nothing saved: the saved variables as they were", W.eval('SER(WowCompanionSpellsDB, 0)') == db0)
    chk("A7. cdNumbers refuses what is not a word", W.eval(pm + '.cdNumbers(1)') is False and W.eval(pm + '.cdNumbers(nil)') is False)
    tep.tct.padtab(W, 39, 38, 0, 22)
    tep.tct.padtab(W, 30)
    W.execute('runTimers(NOW + 1)')
    chk("A8. the other fourth-page codes still their own: 22 then 30 = the Wings' Home spread 30",
        W.eval(pm + '.dpadState()').wp.split(",")[0] == "30", W.eval(pm + '.dpadState()').wp)
    chk("A9. Book's main chunk adds no local", len(re.findall(r'(?m)^local ', bk_src)) == 114, len(re.findall(r'(?m)^local ', bk_src)))
    tep.tct.padtab(W, 39, 38, 0, 36)
    W.execute('runTimers(NOW + 1)')
    W2 = tep.tct.boot()
    W2.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')
    chk("A10. a /reload: 0 (in memory only)", W2.eval(pm + '.dpadState()').cn == 0)


SPY = r'''
CDN = { read = 0, tick = 0, sets = 0 }
local NB = WowCompanion.nbar
local r, t = NB.cdnRead, NB.cdnTick
NB.cdnRead = function(...) CDN.read = CDN.read + 1; return r(...) end
NB.cdnTick = function(...) CDN.tick = CDN.tick + 1; return t(...) end
function FSCOUNT() local n = 0; for _, o in ipairs(OURS) do if o.kind == "fs" then n = n + 1 end end; return n end
function TICK(n, dt) for _ = 1, n do NOW = NOW + dt; WowCompanion.nbar.tick(dt) end end
function SPYTEXT(fs) CDN.sets = 0; fs.SetText = function(self, x) CDN.sets = CDN.sets + 1; self.text = x end end
REAL_ACD = C_ActionBar.GetActionCooldown
function ACD(slot, st, du) C_ActionBar.GetActionCooldown = function(s)
    if s == slot then return { isActive = true, isOnGCD = false, isEnabled = true, startTime = st, duration = du } end
    return REAL_ACD(s) end end
'''


def part_b_c():
    print("\n-- B the bar, off (ActionBar nbar42)")
    ab = src("WowCompanion", "ActionBar.lua")
    chk("B0. ActionBar nbar42 and its note", 'local NB = { V = "nbar60"' in ab and "nbar42 COOLDOWN NUMBERS" in ab)
    L = tnb.boot(with_hub=False)
    G = L.globals()
    WC = G.WowCompanion
    NB = WC.nbar
    L.execute(SPY)
    WC.nbarSet(True)
    G.RT = True                                              # the ZR layer: Earth Shock cooling on the first button (slot 25)
    NB.refresh()
    b = NB.f.btn[1]
    fs0 = L.eval("FSCOUNT()")
    L.execute("TICK(40, 0.06)")
    chk("B1. the bar runs (the ZR layer shown, Earth Shock on the first button)", NB.shown[1].s == 25, NB.shown[1].s)
    chk("B2. off: no number read at a redraw, no tick work", G.CDN.read == 0 and G.CDN.tick == 0, (G.CDN.read, G.CDN.tick))
    chk("B3. off: no FontString made", L.eval("FSCOUNT()") == fs0 and b.cn is None, L.eval("FSCOUNT()") - fs0)
    chk("B4. off: no event frame", NB.cdnF is None and "SPELL_UPDATE_COOLDOWN" not in [k for k in (G.EVENTS or {}).keys()]
        or NB.cdnF is None, NB.cdnF)

    print("\n-- C the bar, on")
    G.NOW = 100                                              # the stub's cooldown: start 90, 20 s -> 10 s left
    WC.cdnSet(True)
    chk("C1. on: the event frame registered (SPELL_UPDATE_COOLDOWN)", L.eval('(function() local f = WowCompanion.nbar.cdnF; '
        'for _, x in ipairs(EVENTS["SPELL_UPDATE_COOLDOWN"] or {}) do if rawequal(x, f) then return true end end; return false end)()') is True)
    L.execute("TICK(1, 0.06)")
    b = NB.f.btn[1]
    chk("C2. the cooling button wears its seconds: \"10\"", b.cn is not None and b.cn.shown is True and b.cn.text == "10",
        (b.cn and b.cn.text, b.cn and b.cn.shown))
    chk("C3. centred on the icon", L.eval('(function() local b = WowCompanion.nbar.f.btn[1]; local p = b.cn.pts[1]; '
        'return p[1] == "CENTER" and rawequal(p[2], b.icon) and p[3] == "CENTER" end)()') is True)
    chk("C4. white, the other buttons none", b.cn is not None and tuple(b.cn.tc.values()) == (1, 1, 1)
        and all(NB.f.btn[p].cn is None or NB.f.btn[p].cn.shown is False for p in range(2, 9)))
    L.execute("SPYTEXT(WowCompanion.nbar.f.btn[1].cn)")
    L.execute("TICK(8, 0.06)")                               # 0.48 s later: 9.5 s left, still "10"
    chk("C5. the same whole number: the text not set again", G.CDN.sets == 0 and b.cn.text == "10", (G.CDN.sets, b.cn.text))
    L.execute("TICK(12, 0.06)")                              # 1.2 s on: 8.8 s left
    chk("C6. the number changes: set once (\"9\")", G.CDN.sets == 1 and b.cn.text == "9", (G.CDN.sets, b.cn.text))
    L.execute("TICK(20, 0.06)")
    chk("C7. one set a second (two more seconds, two sets)", G.CDN.sets in (2, 3) and b.cn.text in ("7", "8"), (G.CDN.sets, b.cn.text))
    chk("C8. the tick did the work while on", G.CDN.tick > 0 and G.CDN.read > 0, (G.CDN.tick, G.CDN.read))
    # minutes
    L.execute("ACD(25, NOW, 300)")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C9. a long cooldown in minutes, rounded up: \"5m\" (300 s)", b.cn.text == "5m", b.cn.text)
    L.execute("ACD(25, NOW - 198.82, 300)")                  # 101 s left after the redraw
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C10. 101 s: \"2m\"", b.cn.text == "2m", b.cn.text)
    # the GCD
    L.execute("ACD(25, NOW, 1.5)")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C11. the GCD (1.5 s): no number", b.cn.shown is False, b.cn.text)
    # not usable, in its own cooldown (nbar58)
    L.execute("ACD(25, NOW, 30); ACT[25].usable = false")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C12. not usable while its own cooldown runs: its number all the same (\"30\")", b.look == "unusable" and b.cn.shown is True
        and b.cn.text == "30", (b.look, b.cn.shown, b.cn.text))
    L.execute("ACD(25, NOW, 1.5)")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C12b. not usable in the GCD alone: no number", b.look == "unusable" and b.cn.shown is False, b.cn.text)
    L.execute("ACD(25, NOW, 30)")
    L.execute("ACT[25].usable = nil")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C13. usable again: \"30\"", b.cn.shown is True and b.cn.text == "30", (b.cn.shown, b.cn.text))
    # it stops cooling
    L.execute("C_ActionBar.GetActionCooldown = REAL_ACD; ACT[25].cd = false")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C14. not cooling: no number", b.cn.shown is False, b.cn.text)
    # a fight: the times secret, the learned length (PadMap's faceCd) from the moment it is first seen cooling
    L.execute('WowCompanionSpellsDB = { faceCd = { ["Earth Shock"] = 12 } }; COMBAT = true; RAISED = 0; ACT[25].cd = true')
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C15. in a fight (secret times): the learned 12 s from the first sight", b.cn.shown is True and b.cn.text == "12", (b.cn.shown, b.cn.text))
    L.execute("TICK(25, 0.06)")
    L.execute("TICK(3, 0.06)")
    NB.refresh()
    L.execute("TICK(1, 0.06)")
    chk("C16. ... counting down from that sight (\"11\"), not restarted by a redraw", b.cn.text == "11", b.cn.text)
    chk("C17. no secret compared, indexed or computed", G.RAISED == 0, G.RAISED)
    L.execute("COMBAT = false")
    # off again
    WC.cdnSet(False)
    chk("C18. off again: every number hidden", all(NB.f.btn[p].cn is None or NB.f.btn[p].cn.shown is False for p in range(1, 9)))
    r0, t0 = G.CDN.read, G.CDN.tick
    L.execute("TICK(40, 0.06)")
    NB.refresh()
    chk("C19. off again: no more work", G.CDN.read == r0 and G.CDN.tick == t0, (G.CDN.read - r0, G.CDN.tick - t0))
    chk("C20. no CVar, binding or macro call", len(G.SPY) == 0, list(G.SPY.values()))
    chk("C21. the value's words: 59.5 s -> \"1m\", 9.2 -> \"10\", 0 -> none", NB.cdnValue(59.5) == -1 and NB.cdnText(-1) == "1m"
        and NB.cdnValue(9.2) == 10 and NB.cdnValue(0) == 0)


def part_d():
    print("\n-- D no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    pm = src("WowCompanionSpells", "PadMap.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    a = re.search(r"NB\.CDN_GCD = .*?\nfunction WC\.cdnSet\(on\).*?\nend", ab, re.S)
    w = re.search(r"R\.cdn = \{.*?\nend", pm, re.S)
    b = re.search(r"-- b98 COOLDOWN NUMBERS.*?P2\.P4\[35 \+ k\].*?end end end", bk, re.S)
    body = (a.group(0) if a else "") + (w.group(0) if w else "") + (b.group(0) if b else "")
    chk("D1. the new code found", a is not None and w is not None and b is not None)
    bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute", "SaveBindings",
                       "SetHideCountdownNumbers")
           if x in body]
    chk("D2. no CVar / binding / macro / secure attribute / the game's own countdown", not bad, bad)
    code = "\n".join(l for l in ab.splitlines() if not l.lstrip().startswith("--"))
    chk("D3. the countdown CVar never named in code", "countdownForCooldowns" not in code)


part_a()
part_b_c()
part_d()
print("\n%d passed, %d failed" % (passes, len(fails)))
sys.exit(1 if fails else 0)

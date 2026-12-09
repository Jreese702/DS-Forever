"""THE APP DRAWS THE TOP WINGS, THE ADD-ON'S HALF (feat/app-wings: ActionBar nbar45, PadMap m224, Book b99; the user's pick 2026-12-05
"App draws both": the top half of the slide and the bottom half as one piece, the same icons on both screens), off-device: the REAL
add-on files under the stub games the other suites use. The app's wish is sent as the fourth page's code 33 and the NEXT column's value
(1 = the app's layer draws the top Wings, 0 = the add-on's as before).

    python -B tools/test_app_wings.py

  A THE CHANNEL (test_cd_numbers.py's world): `aw` 0 at first; 39, 38, 0, 33, 1 sets it (1, appWingsOn true); 33, 0 clears it; a
    LEASE (R.AW_TTL 900 s: past it, out of a fight, 0 again; inside a fight it holds); IN MEMORY ONLY (the saved variables as they
    were); a /reload says 0; Book's main chunk adds no local; the other fourth-page codes stay their own.
  B THE BAR (test_combat_bar_spot.py's scene): no lease = no "wingsplan" document and the Wings slide in at alpha 1 as before; the lease
    = ONE plan at once (the diamonds at the solved spot, the plates / chips where NB.outerGeo puts them, the HUD block, sl 1), none
    again while nothing changes; the fight's slide then runs with our frame at alpha 0 (laid out and placed as before); the lease gone =
    alpha 1 again at once.
  C NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API / secure attribute.
No device is read. Needs lupa. Exit code 1 on any failure."""
import json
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


SER = ('(function() local function ser(v, d) if type(v) ~= "table" then return tostring(v) end; if d > 8 then return "?" end; '
       'local ks = {}; for k in pairs(v) do ks[#ks + 1] = tostring(k) end; table.sort(ks); local o = {}; '
       'for _, k in ipairs(ks) do local x = v[k]; if x == nil then x = v[tonumber(k)] end; o[#o + 1] = k .. "=" .. ser(x, d + 1) end; '
       'return "{" .. table.concat(o, ",") .. "}" end; SER = ser; return ser(WowCompanionSpellsDB, 0) end)()')


def part_a():
    print("\n-- A the channel (Book b99 / PadMap m224)")
    pm_src = src("WowCompanionSpells", "PadMap.lua")
    bk_src = src("WowCompanionSpells", "Book.lua")
    chk("A0. PadMap m224, Book b99 and their notes", 'local PV = "m230"' in pm_src and "m224 THE APP DRAWS THE TOP WINGS" in pm_src
        and 'local BV = "b108"' in bk_src and "b99 THE APP DRAWS THE TOP WINGS" in bk_src)
    W = tep.tct.boot()
    pm = 'WowCompanion.padMap'
    chk("A1. the API is there (appWings / appWingsOn)",
        W.eval('type(%s.appWings) == "function" and type(%s.appWingsOn) == "function"' % (pm, pm)) is True)
    if W.eval('type(%s.appWings) ~= "function"' % pm):
        return
    W.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')

    def aw():
        return W.eval(pm + '.dpadState()').aw

    db0 = W.eval(SER)
    chk("A2. `aw` at first: 0 (the add-on draws its Wings)", aw() == 0, aw())
    tep.tct.padtab(W, 39, 38, 0, 33)
    tep.tct.padtab(W, 1)
    W.execute('runTimers(NOW + 1)')
    chk("A3. 39, 38, 0, 33 then 1: on (`aw` 1, appWingsOn true)", aw() == 1 and W.eval(pm + '.appWingsOn()') is True, aw())
    tep.tct.padtab(W, 39, 38, 0, 33)
    tep.tct.padtab(W, 0)
    W.execute('runTimers(NOW + 1)')
    chk("A4. 33 then 0: off (`aw` 0)", aw() == 0 and W.eval(pm + '.appWingsOn()') is False, aw())
    chk("A5. nothing saved: the saved variables as they were", W.eval('SER(WowCompanionSpellsDB, 0)') == db0)
    chk("A6. appWings refuses what is not a word", W.eval(pm + '.appWings(1)') is False and W.eval(pm + '.appWings(nil)') is False)
    # the lease: renewed by each "on", over after AW_TTL out of a fight
    W.execute(pm + '.appWings(true)')
    W.execute('NOW = NOW + 600; runTimers(NOW)')
    chk("A7. the lease: still on 600 s later", W.eval(pm + '.appWingsOn()') is True)
    W.execute('NOW = NOW + 400; runTimers(NOW)')
    chk("A8. ... over past 900 s (out of a fight): `aw` 0 (a gone app = the add-on's Wings again)", aw() == 0, aw())
    tep.tct.padtab(W, 39, 38, 0, 22)
    tep.tct.padtab(W, 30)
    W.execute('runTimers(NOW + 1)')
    chk("A9. the other fourth-page codes still their own: 22 then 30 = the Wings' Home spread 30",
        W.eval(pm + '.dpadState()').wp.split(",")[0] == "30", W.eval(pm + '.dpadState()').wp)
    tep.tct.padtab(W, 39, 38, 0, 33)
    tep.tct.padtab(W, 1)
    W.execute('runTimers(NOW + 1)')
    chk("A10. a value column more than 2 s after its pick does nothing", aw() == 1, aw())
    tep.tct.padtab(W, 39, 38, 0, 33)
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 0)
    W.execute('runTimers(NOW + 1)')
    chk("A11. ... (a stale pick: still 1)", aw() == 1, aw())
    n_loc = len(re.findall(r'(?m)^local ', bk_src))
    chk("A12. Book's main chunk adds no local (114, as b98)", n_loc == 114, n_loc)
    W2 = tep.tct.boot()
    W2.execute(pm + '.dpadBar(true); runTimers(NOW + 1)')
    chk("A13. a /reload: 0 (in memory only)", W2.eval(pm + '.dpadState()').aw == 0)


SPY = r'''
AW = false
WowCompanion.padMap.appWingsOn = function() return AW end
PLANS = {}
local send = WowCompanion.send
WowCompanion.send = function(s)
    if type(s) == "string" and s:find('"type":"wingsplan"', 1, true) then PLANS[#PLANS + 1] = s end
    if send then return send(s) end
end
'''


def part_b():
    print("\n-- B the bar (ActionBar nbar45)")
    ab = src("WowCompanion", "ActionBar.lua")
    chk("B0. ActionBar nbar45 and its note", 'local NB = { V = "nbar48"' in ab and "nbar45 THE APP DRAWS THE TOP WINGS" in ab)
    L = tcb.boot()
    G = L.globals()
    NB = G.WowCompanion.nbar
    L.execute(SPY)
    G.CTOP = True
    L.execute('RUN(0.6)')
    chk("B1. the spot solved, no lease: no wingsplan document", NB.top.spot is not None and L.eval('#PLANS') == 0, L.eval('#PLANS'))
    G.AW = True
    L.execute('RUN(0.6)')
    chk("B2. the lease read with the flag: ONE plan at once", L.eval('#PLANS') == 1, L.eval('#PLANS'))
    plan = json.loads(L.eval('PLANS[1]')) if L.eval('#PLANS') >= 1 else {}
    sp = tcb.todict(NB.top.spot)
    og = tcb.todict(L.eval("WowCompanion.nbar.outerGeo")())
    p = plan.get("p", {})
    s = sp["s"]
    dp, fa, pl, zr = p.get("dp", [0] * 4), p.get("fa", [0] * 4), p.get("pl", [0] * 4), p.get("zr", [0] * 4)
    chk("B3. the plan: W 1920 H 1080, sl 1 (the lane clear), k 1, s 1.75, nbar45", plan.get("W") == 1920 and plan.get("H") == 1080
        and plan.get("sl") == 1 and plan.get("k") == 1 and abs(plan.get("s", 0) - 1.75) < 1e-9 and plan.get("v") == "nbar48", plan)
    chk("B4. the diamonds at the spot (centres), the flattened diamond's box (141 x 96 units x 1.75: 2 x 47.5 + 46, 2 x 25 + 46)",
        abs(dp[0] - sp["l"]["x"]) < 0.06 and abs(dp[1] - sp["l"]["y"]) < 0.06 and abs(fa[0] - sp["r"]["x"]) < 0.06
        and abs(fa[1] - sp["r"]["y"]) < 0.06 and abs(dp[2] - 141 * s) < 0.06 and abs(dp[3] - 96 * s) < 0.06, (dp, fa, sp["l"], sp["r"]))
    chk("B5. the L plate and the ZR chip where NB.outerGeo lays them (px, y down)",
        abs(pl[0] - (sp["l"]["x"] - og["x"] * s)) < 0.06 and abs(pl[1] - (sp["l"]["y"] - og["plateY"] * s)) < 0.06
        and abs(zr[0] - (sp["r"]["x"] + og["x"] * s)) < 0.06 and abs(zr[1] - (sp["r"]["y"] - og["chipY"] * s)) < 0.06, (pl, zr, og))
    hud = plan.get("hud") or [0, 0, 0, 0]
    chk("B6. the HUD block the solve kept clear (bars + aura host 820-1100 x 890-952: centre 960, 921)",
        abs(hud[0] - 960) < 0.06 and abs(hud[1] - 921) < 0.06 and abs(hud[2] - 280) < 0.06 and abs(hud[3] - 62) < 0.06, hud)
    L.execute('RUN(6.0)')
    chk("B7. nothing changed: no second plan (never per frame, never per solve)", L.eval('#PLANS') == 1, L.eval('#PLANS'))
    # the fight: the slide, our frame alpha 0
    G.COMBAT = True
    L.execute('EV("PLAYER_REGEN_DISABLED")')
    G.TG = True
    L.execute('RUN(0.5, 0.02)')
    f = NB.f
    lx, ly = L.eval("DIAMOND")(1)
    chk("B8. the fight's slide with the lease: shown, laid out at the spot as before, our frame alpha 0",
        NB.top.shown and NB.top.form == "slide" and NB.top.t == 1 and abs(lx - sp["l"]["x"]) < 0.01 and abs(ly - sp["l"]["y"]) < 0.01
        and abs(f.alpha) < 1e-9, (NB.top.shown, NB.top.form, NB.top.t, f.alpha, (lx, ly)))
    G.AW = False
    L.execute('RUN(0.6, 0.02)')
    chk("B9. the lease gone (mid-fight): alpha 1 at once (the add-on's Wings back)", abs(f.alpha - 1) < 1e-9, f.alpha)
    G.AW = True
    L.execute('RUN(0.6, 0.02)')
    chk("B10. the lease back: alpha 0 again, and its first word sent the plan again", abs(f.alpha) < 1e-9 and L.eval('#PLANS') == 2,
        (f.alpha, L.eval('#PLANS')))

    # the same fight without any lease: the Wings at alpha 1 (today's)
    L2 = tcb.boot()
    G2 = L2.globals()
    L2.execute(SPY)
    G2.CTOP = True
    L2.execute('RUN(0.6)')
    G2.COMBAT = True
    L2.execute('EV("PLAYER_REGEN_DISABLED")')
    G2.TG = True
    L2.execute('RUN(0.5, 0.02)')
    f2 = G2.WowCompanion.nbar.f
    chk("B11. no lease: the slide at alpha 1 as before, no plan sent", abs(f2.alpha - 1) < 1e-9 and L2.eval('#PLANS') == 0,
        (f2.alpha, L2.eval('#PLANS')))


def part_c():
    print("\n-- C no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    pm = src("WowCompanionSpells", "PadMap.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    a = re.search(r"function NB\.planSend\(sp, force\).*?\nfunction NB\.appWingsFlag\(\).*?\nend", ab, re.S)
    w = re.search(r"R\.AW_TTL = 900.*?\nR\.appWingsOn = function\(\).*?\nend", pm, re.S)
    b = re.search(r"-- b99 THE APP DRAWS THE TOP WINGS.*?P2\.P4\[33\] = function\(\) P2\.p4a = GetTime\(\) end", bk, re.S)
    body = (a.group(0) if a else "") + (w.group(0) if w else "") + (b.group(0) if b else "")
    chk("C1. the new code found", a is not None and w is not None and b is not None)
    bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute",
                       "SaveBindings", "EnableMouse(true")
           if x in body]
    chk("C2. no CVar / binding / macro / secure attribute / mouse", not bad, bad)
    chk("C3. the hide is a factor on our own frame's alpha (the frames display only)", "a = a * ah" in ab
        and "T.ahWas == ah" in ab)


part_a()
part_b()
part_c()
print("\n%d passed, %d failed" % (passes, len(fails)))
sys.exit(1 if fails else 0)

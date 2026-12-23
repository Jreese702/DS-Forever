"""ISSUE 720 ON THE ADD-ON'S OWN TOP BAR (ActionBar nbar58; 2026-12-21, the owner's pick "A: no colour, half bright"), off-device: the REAL
ActionBar.lua under test_nintendo_bar.py's / test_hold_wings.py's stub game. "Can't use it" and the cooldown are two layers: the grey from the
game's usable word alone, the sweep over it; on a grey button its OWN cooldown also has the game's light line on the sweep's moving edge
and, with Cooldown numbers on, its seconds - never the global cooldown's. (nbar57's "greycd" log line is gone with it.)

    python -B tools/test_grey_cd_look.py

The stub's duration objects leave the global cooldown out when asked (ignoreGCD), and isOnGCD reads nil outside SPELL_UPDATE_COOLDOWN, as
the game's own docs warn: an edge that went by that flag at a redraw would show on every cast.

  A THE GREY: not usable = no colour at 0.5 - with nothing running, with its own cooldown, with only the global one; usable = plain.
  B THE LIGHT EDGE on a bar slot: a second plain swipe, its edge alone, over the icon, fed the slot's own cooldown without the GCD; none on a
    usable cooling button, on a grey one not cooling, or in the global cooldown; gone when it is usable again or done cooling.
  C ... on an In combat spell (the bare X in a fight, no bar slot under it): its own cooldown yes, the global one no.
  D ... on the hold badge the same; under a hold's takeover the button's own edge is gone.
  E THE NUMBERS on a grey button cooling its own cooldown; none for the global one.
  F ... on a client without duration objects (tcd1's estimate): our own plain numbers, set once; never the GCD's.
  G NO TRACE: no "greycd" document, no CVar / binding / macro call, no secret compared.
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_hold_wings as thw  # noqa: E402
import test_nintendo_bar as tnb  # noqa: E402

FAILS = []
PASSES = [0]


def chk(name, ok, got=""):
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(name)


PRE = r'''
do
local FM = getmetatable(UIParent)
FM.SetDrawEdge = function(self, v) self.edge = v end
FM.SetDrawSwipe = function(self, v) self.swipeOn = v end
FM.SetCooldown = function(self, st, d) self.cdStart, self.cdDur = st, d; self.cdN = (self.cdN or 0) + 1 end
FM.Clear = function(self) self.cleared = (self.cleared or 0) + 1; self.dur, self.cdStart, self.cdDur = nil, nil, nil end
end
-- the global cooldown on every spell / action not cooling of its own (GCD_ON); isOnGCD only inside SPELL_UPDATE_COOLDOWN (IN_EV)
GCD_ON, IN_EV = false, false
local function gcdOver(t)
    if GCD_ON and not t.isActive then
        t.isActive, t.isOnGCD = true, true
        if COMBAT then t.startTime, t.duration = SECRET(), SECRET() else t.startTime, t.duration = NOW, 1.5 end
    end
    if not IN_EV then t.isOnGCD = nil end
    return t
end
local sc, ac = C_Spell.GetSpellCooldown, C_ActionBar.GetActionCooldown
C_Spell.GetSpellCooldown = function(id) return gcdOver(sc(id)) end
C_ActionBar.GetActionCooldown = function(s) return gcdOver(ac(s)) end
-- a duration object: with ignoreGCD ([ig]) the global cooldown is left out of it
if C_ActionBar.GetActionCooldownDuration then
    local function obj(kind, id, own, ig) return { dur = kind, id = id, ig = ig, zero = not (own or (GCD_ON and ig ~= true)) } end
    C_ActionBar.GetActionCooldownDuration = function(s, ig) local a = ACT[s]; return obj("action", s, a and a.cd, ig) end
    C_Spell.GetSpellCooldownDuration = function(id, ig) return obj("spell", id, (SPELLS[id] or {}).cd, ig) end
end
local function fire(ev) for _, f in ipairs(EVENTS[ev] or {}) do if f.onOnEvent then f.onOnEvent(f, ev) end end end
local function timers() for _ = 1, 3 do local t = TIMERS; TIMERS = {}; for _, fn in ipairs(t) do pcall(fn) end end end
function LOGIN() fire("PLAYER_LOGIN"); timers() end              -- the state document runs from here (its slots' flags are sampled)
function CDEVENT()                                              -- the game's SPELL_UPDATE_COOLDOWN
    IN_EV = true
    fire("SPELL_UPDATE_COOLDOWN")
    IN_EV = false
    timers()
end
'''


def rgb(tx):
    return tuple(round(float(v), 2) for v in tx.vc.values()) if tx.vc else None


def grey(b):
    return b.look == "unusable" and rgb(b.icon) == (0.5, 0.5, 0.5) and b.icon.desat is True


def edge(o):
    """the light edge's cooldown now (None = none drawn)"""
    return None if o.ed is None else o.ed.dur


def scene(pre=""):
    L = tnb.boot(with_hub=False, pre=PRE + pre)
    G = L.globals()
    G.WowCompanion.nbarSet(True)
    G.RT = True                                              # the ZR layer: Earth Shock (slot 25) cooling, Searing Totem (28) not usable
    G.LOGIN()
    G.CDEVENT()
    G.WowCompanion.nbar.refresh()
    return L, G, G.WowCompanion.nbar


def redraw(G, NB):
    G.CDEVENT()
    NB.refresh()


def part_ab():
    print("\n-- A the grey, B the light edge on a bar slot")
    L, G, NB = scene()
    es, st = NB.f.btn[1], NB.f.btn[4]
    chk("A1. usable and cooling: plain, its sweep on", es.look == "ok" and rgb(es.icon) == (1, 1, 1) and es.cd.dur is not None, (es.look, rgb(es.icon)))
    chk("B1. ... no light edge on a usable button", edge(es) is None)
    chk("A2. not usable, nothing running (Searing Totem): no colour, half bright", grey(st), (st.look, rgb(st.icon), st.icon.desat))
    chk("B2. ... no light edge: it is not cooling", edge(st) is None)
    L.execute("ACT[25].usable = false")                      # Revenge's case: its window shut while its cooldown runs
    redraw(G, NB)
    chk("A3. not usable while its own cooldown runs: the same grey, the sweep still over it", grey(es) and es.cd.dur is not None, (es.look, rgb(es.icon)))
    e = edge(es)
    chk("B3. ... and the light edge: the slot's own cooldown, the global one left out (ignoreGCD)",
        e is not None and e.dur == "action" and e.id == 25 and e.ig is True and es.cd.dur.ig is False, e and dict(e))
    if es.ed is not None:
        chk("B4. a plain swipe of our own: the edge alone, no dark, no mouse, over the icon",
            es.ed.edge is True and es.ed.swipeOn is False and es.ed.tpl == "CooldownFrameTemplate" and es.ed.mouse is False
            and es.ed.pts[1][1] == "ALL" and es.cd.edge is False, (es.ed.edge, es.ed.swipeOn, es.ed.tpl, es.ed.mouse))
    G.GCD_ON = True
    redraw(G, NB)
    chk("A4. only the global cooldown on a grey button (Searing Totem): the same grey, the sweep over it", grey(st) and st.cd.dur is not None,
        (st.look, rgb(st.icon), st.cd.dur))
    chk("B5. ... and no light edge", edge(st) is None, edge(st) and dict(edge(st)))
    chk("B6. ... a button cooling its own cooldown keeps its edge through it", edge(es) is not None)
    G.GCD_ON = False
    L.execute("ACT[25].usable = true")
    redraw(G, NB)
    chk("B7. usable again before the cooldown is over: plain, no edge, still its sweep", es.look == "ok" and edge(es) is None and es.cd.dur is not None)
    L.execute("ACT[25].usable = false; ACT[25].cd = false")
    redraw(G, NB)
    chk("B8. not usable, done cooling: grey, no edge", grey(es) and edge(es) is None)
    chk("G1. no \"greycd\" document any more", tnb.sent(G, "greycd") == [])
    chk("G2. no CVar, binding or macro call; no error", len(G.SPY) == 0 and G.WowCompanion.hudErrors == 0, (list(G.SPY.values()), G.WowCompanion.hudLastError))


def part_c():
    print("\n-- C an In combat spell on the bare X, in a fight (no bar slot: nothing says \"only the global cooldown\" at a redraw)")
    L, G, NB = scene("PADMAP[1][5].cf = { n = 'Searing Totem', id = 3599, i = 135825 }\n")
    G.RT = False
    G.COMBAT = True
    redraw(G, NB)
    x = NB.f.btn[5]
    chk("C0. X wears the In combat spell, not usable: grey", NB.shown[5].id == 3599 and grey(x), (NB.shown[5].id, x.look, rgb(x.icon)))
    G.GCD_ON = True
    redraw(G, NB)
    chk("C1. the global cooldown: its sweep, no light edge", x.cd.dur is not None and edge(x) is None and grey(x), (x.cd.dur, edge(x)))
    L.execute("SPELLS[3599].cd = true")
    redraw(G, NB)
    e = edge(x)
    chk("C2. its own cooldown: the light edge, the spell's without the global one", e is not None and e.dur == "spell" and e.id == 3599 and e.ig is True,
        e and dict(e))
    chk("G3. a fight: no secret compared, no error", G.RAISED == 0 and G.WowCompanion.hudErrors == 0, (G.RAISED, G.WowCompanion.hudLastError))


def part_d():
    print("\n-- D the hold badge, the takeover")
    L, G = thw.boot(PRE)
    NB = G.WowCompanion.nbar
    x = NB.f.btn[5]                                          # X's hold: Searing Totem, not usable
    chk("D0. the badge of a not-usable hold: no colour, half bright", x.hb.icon.desat is True and rgb(x.hb.icon) == (0.5, 0.5, 0.5), rgb(x.hb.icon))
    chk("D1. nothing running: no light edge on it", edge(x.hb) is None)
    G.GCD_ON = True
    L.execute("TICK(0.3)")
    chk("D2. only the global cooldown: none", edge(x.hb) is None)
    L.execute("SPELLS[3599].cd = true; TICK(0.3)")
    e = edge(x.hb)
    chk("D3. its own cooldown: the light edge on the badge too, round", e is not None and e.id == 3599 and e.ig is True and x.hb.ed.circEdge is True,
        e and dict(e))
    L.execute("SPELLS[3599].usable = nil; TICK(0.3)")
    chk("D4. usable: none", edge(x.hb) is None and rgb(x.hb.icon) == (1, 1, 1))
    # the takeover: X's own (tap) button grey and cooling, its hold fired - the sweep under the face is the hold's, so is the look
    L.execute("G5 = WowCompanion.nbar.resolve; WowCompanion.nbar.resolve = function(set, p, ...) if p == 5 then return "
              "{ kind = 'spell', id = 370, icon = 136075 } end return G5(set, p, ...) end")
    L.execute("GCD_ON = false; SPELLS[370].nomana = nil; SPELLS[370].usable = false; SPELLS[370].cd = true; TICK(0.3)")
    chk("D5. the button's own spell not usable and cooling: its edge", edge(x) is not None and edge(x).id == 370, x.look)
    L.execute("WowCompanion.holdFired(5); TICK(0.3)")
    chk("D6. its hold has the face: the button's own edge is gone", x.hto is not None and edge(x) is None)


def part_e():
    print("\n-- E the numbers")
    L, G, NB = scene()
    L.execute("ACT[25].usable = false")
    G.WowCompanion.cdnSet(True)
    redraw(G, NB)
    NB.tick(0.06)
    es, st = NB.f.btn[1], NB.f.btn[4]
    chk("E1. a grey button cooling its own cooldown wears its seconds (10 left)", grey(es) and es.cn is not None and es.cn.shown is True
        and es.cn.text == "10", (es.cn and es.cn.text, es.cn and es.cn.shown))
    G.GCD_ON = True
    redraw(G, NB)
    NB.tick(0.06)
    chk("E2. a grey button in the global cooldown: none", grey(st) and (st.cn is None or st.cn.shown is False), st.cn and st.cn.text)
    G.WowCompanion.cdnSet(False)
    redraw(G, NB)
    chk("E3. the setting off: none, the edge stays", es.cn.shown is False and edge(es) is not None)


def part_f():
    print("\n-- F no duration objects: tcd1's estimate")
    L = tnb.boot(with_hub=False, dur=False, pre=PRE)
    G = L.globals()
    NB = G.WowCompanion.nbar
    G.WowCompanion.nbarSet(True)
    G.LOGIN()
    G.CDEVENT()                                              # out of a fight: Earth Shock's 20 s learned
    G.COMBAT, G.NOW, G.RT = True, 111, True
    L.execute("ACT[25].usable = false")
    redraw(G, NB)
    es, st = NB.f.btn[1], NB.f.btn[4]
    chk("F1. the learned 20 s on its sweep and, grey, on the light edge", NB.shown[1].route == "est" and grey(es) and es.ed is not None
        and (es.ed.cdStart, es.ed.cdDur) == (111, 20) and es.cd.cdStart == 111, (NB.shown[1].route, es.ed and es.ed.cdStart))
    n = es.ed.cdN if es.ed is not None else 0
    for _ in range(5):
        NB.refresh()
    chk("F2. ... set once (the redraws set nothing again)", es.ed is not None and es.ed.cdN == n, es.ed and es.ed.cdN)
    G.GCD_ON = True
    redraw(G, NB)
    chk("F3. the global cooldown on a grey button: its sweep, no edge", NB.shown[4].route == "est" and grey(st)
        and (st.ed is None or st.ed.cdStart is None), (NB.shown[4].route, st.ed))
    G.NOW = 140                                              # run out
    G.GCD_ON = False
    L.execute("ACT[25].cd = false")
    redraw(G, NB)
    chk("F4. run out: the edge gone", es.ed is not None and es.ed.cdStart is None)
    chk("G4. no secret on a swipe, none compared", (G.SECRETSET or 0) == 0 and G.RAISED == 0, (G.SECRETSET, G.RAISED))


def part_g():
    print("\n-- G no trace")
    src = open(tnb.AB, encoding="utf-8").read()
    a, b = src.find("function NB.edge("), src.find("-- THE SWEEPS: a duration object straight to the swipe")
    chk("G5. the new code found", 0 < a < b)
    code = "\n".join(ln.split("--")[0] for ln in src[a:b].split("\n"))
    chk("G6. it calls no SetCVar / SetBinding / macro API and reads no isOnGCD", 0 < a < b
        and not re.search(r"SetCVar|SetBinding|CreateMacro|EditMacro|DeleteMacro|SaveBindings|isOnGCD", code))
    chk("G7. the log line's code is gone", "greyCd" not in src and '"greycd", v' not in src)
    chk("G8. its note and the version tag", 'local NB = { V = "nbar60"' in src and "nbar58 ISSUE 720" in src)
    chk("G9. the wrong belief is written down nowhere as true", "reads not usable for its whole own cooldown, so" not in src)


if __name__ == "__main__":
    for part in (part_ab, part_c, part_d, part_e, part_f, part_g):
        try:
            part()
        except Exception as ex:                              # (an add-on without the new look: the part's own failures say why)
            chk("%s ran to its end" % part.__name__, False, repr(ex)[:200])
    print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
    for f in FAILS:
        print("  FAILED: " + f)
    sys.exit(1 if FAILS else 0)

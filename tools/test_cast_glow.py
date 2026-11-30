"""THE CASTING OUTLINE ON THE TOP SCREEN'S WINGS, THE THINNER CHARGE RING, AND A CAST NEVER CUT BY AUTO SHOT (ActionBar nbar37),
off-device: the REAL ActionBar.lua (+ Safety, Hub) under tools/test_nintendo_bar.py's stub, driven through its own events and tick.

    python -B tools/test_cast_glow.py

The user (DS Forever's developer, on the Thor, 1.0.44): "Similarly on the not hold to cast buttons they don't glow at all when casting
either and I want them to"; "Could we make the smaller hold to cast ring slightly thinner? It looks chunky". The hunter: "There is a
visual light on hunter when opening with my aimshot macro it also does an auto shot at the same time that it finishes his cast, but like
it visually glitches and looks like it stops the cast when its still going".

Proves:
  (0) the tag nbar37;
  (1) THE CASTING OUTLINE: a Wings button whose spell is being cast or channelled wears the game's gold checked ring (b.csel, the
      takeover's own art at the same size) - only that button; gone when the cast ends (succeeded, interrupted, stopped); the cast's
      spell id rides hudS.cs (`id`) for Home's buttons; a takeover's own face keeps its b.hsel (no second ring);
  (2) THE CHARGE RING THINNER: hb.ring's track (NB.HOLD_RING_W a side) 60-70 % of nbar36's 3.5 units, its glow discs starting at the
      track's edge (no gap), smaller in step;
  (3) AUTO SHOT NEVER ENDS A CAST: Aimed Shot's cast with Auto Shot's SUCCEEDED mid-cast (another castGUID), Auto Shot's FAILED ("not
      ready" / "too close") mid-cast, an Auto Attack's and a Shoot's words, and an Auto Shot right at the end: the cast is shown (castNow,
      hudS.cs, the outline) without a break until Aimed Shot's OWN SUCCEEDED; a word for another castGUID of the same spell (a press
      again mid-cast: "Another action is in progress") neither; a stale cast (past its end) still ends on any word (never stuck);
  (4) nothing secure: no SetBinding / SetCVar / macro writes.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_nintendo_bar as tnb  # noqa: E402

FAILS = []
PASSES = [0]


def chk(name, ok, got=None):
    print(("PASS " if ok else "FAIL ") + name + ("" if ok or got is None else " -> " + repr(got)))
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(name)


PRE = r'''
SPELLS[19434] = { n = "Aimed Shot", i = 135130 }
SPELLS[75] = { n = "Auto Shot", i = 132369 }
ACT[18] = { k = "spell", id = 19434, icon = 135130 }                  -- ZL's face top: Aimed Shot
-- the player's casts as the game reports them (UnitCastingInfo: name, text, icon, startMS, endMS, tradeskill, castID, notInterruptible,
-- spellID; UnitChannelInfo: name, text, icon, startMS, endMS, tradeskill, notInterruptible, spellID)
CAST, CHAN = nil, nil
function UnitCastingInfo(u) if u == "player" and CAST then return CAST.n, CAST.n, CAST.i, CAST.s * 1000, CAST.e * 1000, false, CAST.g, false, CAST.id end end
function UnitChannelInfo(u) if u == "player" and CHAN then return CHAN.n, CHAN.n, CHAN.i, CHAN.s * 1000, CHAN.e * 1000, false, false, CHAN.id end end
function FIRE(e, guid, sid)
    for _, f in ipairs(EVENTS[e] or {}) do if f.onOnEvent then f.onOnEvent(f, e, "player", guid, sid) end end
end
function CASTSTART(id, dur, g) CHAN = nil; CAST = { n = SPELLS[id].n, i = SPELLS[id].i, s = NOW, e = NOW + dur, g = g, id = id }; FIRE("UNIT_SPELLCAST_START", g, id) end
function CHANSTART(id, dur, g) CAST = nil; CHAN = { n = SPELLS[id].n, i = SPELLS[id].i, s = NOW, e = NOW + dur, id = id }; FIRE("UNIT_SPELLCAST_CHANNEL_START", g, id) end
function TICK(s, step)
    step = step or 0.05
    local t = 0
    while t < s - 1e-9 do NOW = NOW + step; t = t + step; WowCompanion.nbar.tick(step) end
end
'''


def boot():
    L = tnb.boot(pre=PRE)
    G = L.globals()
    G.ROWS["uisw"](None, 35)                          # the Nintendo bar on (Hub's switch)
    L.execute("TICK(0.3)")
    return L, G


def main():
    ab = open(tnb.AB, encoding="utf-8").read()
    chk("0. the tag nbar37 (nbar36 kept in the notes)", 'local NB = { V = "nbar37"' in ab and "nbar37 " in ab and "nbar36 " in ab)
    L, G = boot()
    NB = G.WowCompanion.nbar
    f = NB.f
    b = {p: f.btn[p] for p in range(1, 9)}

    # ------------------------------------------------------------------------------------------------ (2) the charge ring
    L.execute("WowCompanion.nbar.holdBadge(WowCompanion.nbar.f.btn[5])")
    rg = b[5].hb.ring
    old = 7.0                                                   # nbar36: the track HOLD_R + 7 (3.5 units a side)
    ring = float(rg.trk.w) - float(NB.HOLD_R)
    chk("2. the charge ring 60-70 %% of nbar36's (track %.2f of 7 units across)" % ring, 0.6 * old <= ring <= 0.7 * old, ring)
    chk("2. ... NB.HOLD_RING_W says it (a side)", NB.HOLD_RING_W is not None and abs(2 * float(NB.HOLD_RING_W) - ring) < 1e-6, NB.HOLD_RING_W)
    gl = [float(rg.glows[i].w) for i in (1, 2, 3)]
    chk("2. its glow HUGS it: the inner disc starts at the track's edge (within 2.5 units), the three widening", gl[0] > float(rg.trk.w)
        and gl[0] - float(rg.trk.w) <= 2.5 and gl[0] < gl[1] < gl[2], (gl, rg.trk.w))
    chk("2. ... the glow's reach smaller in step (the outer disc under nbar36's +10)", gl[2] - float(rg.trk.w) < 10, gl)
    chk("2. the ring's frame holds the track", float(rg.w) >= float(rg.trk.w), (rg.w, rg.trk.w))
    L.execute("local b = WowCompanion.nbar.f.btn[5]; if b.hb then b.hb:Hide() end")

    # ------------------------------------------------------------------------------------------------ (1) the outline
    G.LT = True
    L.execute("TICK(0.3)")
    sh = [L.eval("WowCompanion.nbar.shown")[p] for p in range(1, 9)]
    chk("1. ZL held: Lightning Bolt on X (5), Aimed Shot on Y (6)", sh[4].id == 403 or sh[4].icon == 136048, (sh[4].id, sh[4].icon, sh[5].icon))

    def csel(p):
        c = b[p].csel
        return c is not None and bool(c.shown) and float(c.alpha if c.alpha is not None else 1) > 0

    chk("1. no cast: no outline anywhere", not any(csel(p) for p in range(1, 9)))
    L.execute('CASTSTART(403, 2.5, "Cast-LB1")')
    chk("1. Lightning Bolt cast: its button (X) wears the gold checked ring at once (no wait for the 0.2 s poll)", csel(5),
        b[5].csel and (b[5].csel.shown, b[5].csel.atlas))
    chk("1. ... the takeover's own art, the button's size + 8", b[5].csel is not None and b[5].csel.atlas == "gamepad-actionbar-circleslot-border-selected"
        and float(b[5].csel.w) == float(b[5].sz) + 8, b[5].csel and (b[5].csel.atlas, b[5].csel.w))
    chk("1. ... only that button", not any(csel(p) for p in (1, 2, 3, 4, 6, 7, 8)), [csel(p) for p in range(1, 9)])
    cn = L.eval("WowCompanion.hudCastNow and WowCompanion.hudCastNow()")
    chk("1. hudS.cs names the cast's spell (id 403) for Home's buttons", cn is not None and cn.id == 403, cn and cn.id)
    chk("1. ... and no castGUID on the wire", cn is not None and cn.g is None)
    L.execute("TICK(0.5)")
    chk("1. through the poll's redraws: still on", csel(5))
    L.execute('NOW = NOW + 2.1; CAST = nil; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-LB1", 403); FIRE("UNIT_SPELLCAST_STOP", "Cast-LB1", 403)')
    chk("1. the cast went off: the outline gone at once", not csel(5))
    L.execute('CHANSTART(19434, 3, "Cast-CH1")')
    chk("1. a channel (stand-in: Aimed Shot as one): its button (Y) on", csel(6) and not csel(5))
    L.execute('NOW = NOW + 1; CHAN = nil; FIRE("UNIT_SPELLCAST_CHANNEL_STOP", "Cast-CH1", 19434)')
    chk("1. ... a channel cut short: gone", not csel(6))
    L.execute('CASTSTART(403, 2.5, "Cast-LB2")')
    L.execute('NOW = NOW + 0.5; CAST = nil; FIRE("UNIT_SPELLCAST_INTERRUPTED", "Cast-LB2", 403); FIRE("UNIT_SPELLCAST_STOP", "Cast-LB2", 403)')
    chk("1. interrupted: gone", not csel(5))
    L.execute("TICK(0.3)")

    # ------------------------------------------------------------------------------------------------ (3) Auto Shot mid-cast
    def hud():
        """the state document the app has now (the timers run once: requestState's next frame), its hudS"""
        L.execute("local t = TIMERS; TIMERS = {}; for _, fn in ipairs(t) do pcall(fn) end")
        docs = [d for d in tnb.sent(G, "full") if d.actionbar and d.actionbar.get("hudS") is not None]
        return docs[-1].actionbar["hudS"] if docs else {}

    def showing():
        cs = hud().get("cs")
        return cs is not None and float(cs.get("e", 0)) > float(G.NOW) - 0.01

    # the steps 0.6 s apart: each word's state document goes out (STATE_WINDOW 0.5 s), what the app draws read from it
    L.execute("NOW = NOW + 1")
    L.execute('CASTSTART(19434, 6, "Cast-AS1")')
    L.execute("NOW = NOW + 0.6")
    seen, lit = [showing()], [csel(6)]
    # the opener macro: /cast Aimed Shot + /cast !Auto Shot - Auto Shot's own words while Aimed Shot is cast
    for step in ('FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-AUTO1", 75)',          # Auto Shot fires mid-cast (another castGUID)
                 'FIRE("UNIT_SPELLCAST_FAILED", "Cast-AUTO2", 75)',             # "not ready" / "too close"
                 'FIRE("UNIT_SPELLCAST_INTERRUPTED", "Cast-AUTO3", 75)',
                 'FIRE("UNIT_SPELLCAST_STOP", "Cast-AUTO4", 75)',
                 'FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-MELEE", 6603)',        # Auto Attack
                 'FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-WAND", 5019)',         # Shoot
                 'FIRE("UNIT_SPELLCAST_FAILED", "Cast-AS2", 19434)'):           # Aimed Shot pressed again: "Another action is in progress"
        L.execute(step)
        L.execute("NOW = NOW + 0.6")
        seen.append(showing()); lit.append(csel(6))
    chk("3. Aimed Shot's cast in the state document without a break through Auto Shot / Auto Attack / Shoot / a second press's words",
        all(seen), seen)
    chk("3. ... and its outline on the Wings throughout", all(lit), lit)
    # Auto Shot at the very end, a frame before Aimed Shot's own SUCCEEDED (the cast ends at its start + 6)
    L.execute('NOW = NOW + 0.7; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-AUTO5", 75)')
    h = hud()
    chk("3. Auto Shot right at the end: still Aimed Shot's cast (no end mark)", h.get("ce") is None and h.get("cs") is not None, h.get("ce"))
    L.execute('NOW = NOW + 0.02; CAST = nil; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-AS1", 19434); FIRE("UNIT_SPELLCAST_STOP", "Cast-AS1", 19434)')
    L.execute("NOW = NOW + 0.6")
    h = hud()
    chk("3. Aimed Shot's OWN SUCCEEDED ends it, as done (the end mark x = 1)", h.get("cs") is None and h.get("ce") is not None
        and h["ce"].get("x") == 1, (h.get("cs"), h.get("ce")))
    # an Auto Shot word with no castGUID at all (a client that gives none): the spell id alone keeps it out
    L.execute("NOW = NOW + 2")
    L.execute('CASTSTART(19434, 3, "Cast-AS3")')
    L.execute('NOW = NOW + 0.6; FIRE("UNIT_SPELLCAST_SUCCEEDED", nil, 75)')
    L.execute("NOW = NOW + 0.6")
    chk("3. Auto Shot's word with no castGUID: still Aimed Shot's cast", showing())
    # never stuck: a cast past its own end ends on the next word whatever it names
    L.execute('NOW = NOW + 4; CAST = nil; FIRE("UNIT_SPELLCAST_STOP", "Cast-OTHER", 19434)')
    L.execute("NOW = NOW + 0.6")
    chk("3. a cast past its end: any word ends it (never stuck)", hud().get("cs") is None and not csel(6))
    # the takeover's own face keeps its b.hsel: no second ring on it
    i = ab.find("function NB.castMark(")
    chk("1. the outline code leaves a takeover's face to its b.hsel", i > 0 and "NB.holdHere(b)" in ab[i:i + 1500])

    # ------------------------------------------------------------------------------------------------ (4) nothing secure
    bad = L.eval("(SETBINDING or 0) + (SETCVAR or 0)") if L.eval("SETBINDING ~= nil or SETCVAR ~= nil") else 0
    chk("4. no SetBinding / SetCVar", not bad, bad)
    chk("4. no secret refused", int(G.RAISED or 0) == 0, G.RAISED)

    print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()

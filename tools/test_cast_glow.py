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
  (4) nothing secure: no SetBinding / SetCVar / macro writes;
  (5) nbar39 (fix/topcast-glow; the user on test 1549: "The glow works on the hold to cast but seemingly not anything else on the top
      screen"): an INSTANT (SUCCEEDED only, no START) outlines its button for NB.CAST_FLASH_S (0.18 s, the bottom strip's INSTANT_MS)
      then off on its own frame; an off-GCD instant mid-cast flashes too, a cast's own SUCCEEDED never; a MACRO slot (by its index; by
      its name -> GetMacroIndexByName -> GetMacroSpell) lights for its spell's cast whatever its picture; UnitCastingInfo's id / icon
      SECRET: the event's spell id (hudS.cs id) and its texture; times secret too: the outline from the event alone, kept through a
      second press's FAILED, gone on its own INTERRUPTED, never stuck past NB.CAST_GLOW_S; a channel with secret times lit, cut short
      gone; every layer (ZL, ZR, ZL+ZR, the bare D-pad's own slots) out of a fight and in one; Auto Shot never lights or flashes and
      never clears the macro's Aimed Shot.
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
-- nbar39: a cast whose id / icon (secId) or times (secT) read secret, as a fight may hand them
function UnitCastingInfo(u)
    if u ~= "player" or not CAST then return end
    local i, id = CAST.i, CAST.id
    if CAST.secId then i, id = SECRET(), SECRET() end
    if CAST.secT then return CAST.n, CAST.n, i, SECRET(), SECRET(), false, CAST.g, false, id end
    return CAST.n, CAST.n, i, CAST.s * 1000, CAST.e * 1000, false, CAST.g, false, id
end
function UnitChannelInfo(u)
    if u ~= "player" or not CHAN then return end
    if CHAN.secT then return CHAN.n, CHAN.n, CHAN.i, SECRET(), SECRET(), false, false, CHAN.id end
    return CHAN.n, CHAN.n, CHAN.i, CHAN.s * 1000, CHAN.e * 1000, false, false, CHAN.id
end
-- nbar39: the hunter's buttons - an instant, macros (by index; by name), Steady Shot on ZL+ZR, Auto Shot on ZR
SPELLS[185358] = { n = "Arcane Shot", i = 132218 }
SPELLS[56641] = { n = "Steady Shot", i = 132213 }
SPELLS[999] = { n = "Bare Spell", i = 1001 }
ACT[19] = { k = "spell", id = 185358, icon = 132218 }                 -- ZL's face right: Arcane Shot (an instant)
ACT[20] = { k = "macro", id = 7, icon = 134400 }                      -- ZL's face bottom: a macro (index 7) casting Steady Shot, its own picture
ACT[31] = { k = "macro", id = 0, icon = 134401, txt = "Opener" }      -- ZR's face right: the Aimed Shot opener macro (by its name)
ACT[32] = { k = "spell", id = 75, icon = 132369 }                     -- ZR's face bottom: Auto Shot
ACT[41] = { k = "spell", id = 56641, icon = 132213 }                  -- ZL+ZR's face left (X): Steady Shot
MACROS = { [7] = 56641, [121] = 19434 }
MACRO_NAMES = { Opener = 121 }
function GetActionText(s) local a = ACT[s]; return a and a.txt or nil end
function GetMacroIndexByName(n) return MACRO_NAMES[n] or 0 end
function GetMacroSpell(i) return MACROS[i] end
function INSTANT(id, g) FIRE("UNIT_SPELLCAST_SUCCEEDED", g, id) end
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
    chk("0. the tag nbar39 (nbar37 / nbar36 kept in the notes)", 'local NB = { V = "nbar48"' in ab and "nbar39 THE CASTING OUTLINE ON EVERY TOP BUTTON" in ab
        and "nbar37 " in ab and "nbar36 " in ab)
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

    # ------------------------------------------------------------------------------------------------ (5) nbar39: every top button
    L.execute("NOW = NOW + 5; CAST, CHAN = nil, nil")

    def layer(lt, rt):
        G.LT, G.RT = lt, rt
        L.execute("TICK(0.3)")

    def lit():
        return [p for p in range(1, 9) if csel(p)]

    layer(True, False)
    chk("5. ZL: Arcane Shot on B (7), the Steady Shot macro (index 7, its own picture) on A (8)",
        L.eval("WowCompanion.nbar.shown")[7].icon == 132218 and b[8].csid == 56641, (b[7].csid, b[8].csid, b[8].cicon))
    # (a) an instant: no START, only SUCCEEDED -> the short outline, gone after NB.CAST_FLASH_S
    chk("5a. the flash's length is the bottom strip's INSTANT_MS (0.18 s)", abs(float(NB.CAST_FLASH_S) - 0.18) < 1e-9, NB.CAST_FLASH_S)
    L.execute('INSTANT(185358, "Cast-ARC1")')
    chk("5a. an instant (Arcane Shot, SUCCEEDED only): its button outlined at once, only it", lit() == [7], lit())
    L.execute("TICK(0.1)")
    chk("5a. ... still at 0.1 s", lit() == [7], lit())
    L.execute("TICK(0.15)")
    chk("5a. ... gone by 0.25 s", lit() == [], lit())
    L.execute("TICK(0.5)")
    chk("5a. ... and stays gone through the poll's redraws", lit() == [], lit())
    # a cast's own SUCCEEDED: no flash (the outline goes with the cast)
    L.execute('CASTSTART(403, 2.5, "Cast-LB9")')
    chk("5a. Lightning Bolt cast: X lit", lit() == [5], lit())
    L.execute('INSTANT(185358, "Cast-ARC2")')
    chk("5a. an off-GCD instant mid-cast: its own flash too, the cast kept", lit() == [5, 7], lit())
    L.execute('TICK(0.3); NOW = NOW + 2.2; CAST = nil; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-LB9", 403); FIRE("UNIT_SPELLCAST_STOP", "Cast-LB9", 403)')
    chk("5a. the cast's own SUCCEEDED: no flash on it - gone at once", lit() == [], lit())
    # (b) the macro: the cast of its spell lights it (its picture is not the spell's)
    L.execute('NOW = NOW + 1; CASTSTART(56641, 1.8, "Cast-ST1")')
    chk("5b. Steady Shot cast: the macro button (A) lit by its spell (GetMacroSpell)", lit() == [8], lit())
    L.execute('NOW = NOW + 1.8; CAST = nil; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-ST1", 56641); FIRE("UNIT_SPELLCAST_STOP", "Cast-ST1", 56641)')
    chk("5b. ... gone at its end", lit() == [], lit())
    # (c) the id / icon secret: the event's spell id stands in
    L.execute('NOW = NOW + 1; CASTSTART(403, 2.5, "Cast-LB10"); CAST.secId = true')
    L.execute('NOW = NOW + 0.5; CAST.secId = true; FIRE("UNIT_SPELLCAST_DELAYED", "Cast-LB10", 403)')
    cn = L.eval("WowCompanion.hudCastNow()")
    chk("5c. UnitCastingInfo's id / icon secret: the cast's id from the event (403) and its icon from the spell",
        cn is not None and cn.id == 403 and cn.i == 136048, cn and (cn.id, cn.i))
    chk("5c. ... X lit", lit() == [5], lit())
    L.execute('NOW = NOW + 0.3; CAST = nil; FIRE("UNIT_SPELLCAST_INTERRUPTED", "Cast-LB10", 403); FIRE("UNIT_SPELLCAST_STOP", "Cast-LB10", 403)')
    chk("5c. ... interrupted mid-way: gone", lit() == [], lit())
    L.execute('NOW = NOW + 1; CAST = { n = "Lightning Bolt", s = NOW, e = NOW + 2.5, g = "Cast-LB11", secId = true, secT = true }; '
              'FIRE("UNIT_SPELLCAST_START", "Cast-LB11", 403)')
    chk("5c. times AND id secret (no cast bar at all): the outline from the event alone", lit() == [5], lit())
    L.execute("TICK(0.5)")
    chk("5c. ... through the poll's redraws", lit() == [5], lit())
    L.execute('FIRE("UNIT_SPELLCAST_FAILED", "Cast-LB12", 403)')
    chk("5c. ... a second press's FAILED (another castGUID) leaves it", lit() == [5], lit())
    L.execute('NOW = NOW + 0.5; FIRE("UNIT_SPELLCAST_INTERRUPTED", "Cast-LB11", 403); FIRE("UNIT_SPELLCAST_STOP", "Cast-LB11", 403)')
    chk("5c. ... its own INTERRUPTED: gone", lit() == [], lit())
    L.execute('NOW = NOW + 1; CHAN = { n = "Aimed Shot", i = 135130, s = NOW, e = NOW + 3, id = 19434, secT = true }; '
              'FIRE("UNIT_SPELLCAST_CHANNEL_START", nil, 19434); FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-CH9", 19434)')
    chk("5c. a channel with secret times: lit (its SUCCEEDED keeps it)", lit() == [6], lit())
    L.execute('NOW = NOW + 1; CHAN = nil; FIRE("UNIT_SPELLCAST_CHANNEL_STOP", nil, 19434)')
    chk("5c. ... the channel cut short: gone", lit() == [], lit())
    L.execute('NOW = NOW + 1; CAST = { n = "Lightning Bolt", s = NOW, e = NOW + 2.5, g = "Cast-LB13", secT = true }; '
              'FIRE("UNIT_SPELLCAST_START", "Cast-LB13", 403); NOW = NOW + 11')
    L.execute("TICK(0.3)")
    chk("5c. an event-only outline with no end word never sticks (NB.CAST_GLOW_S)", lit() == [], lit())
    L.execute('CAST = nil; FIRE("UNIT_SPELLCAST_STOP", "Cast-LB13", 403)')
    # (d) every layer: ZR (the name-route macro, Auto Shot), ZL+ZR, the bare D-pad; out of a fight and in one
    for fight in (False, True):
        G.COMBAT = fight
        w = " (in a fight)" if fight else " (out of a fight)"
        layer(False, True)
        chk("5d. ZR: the opener macro (by name -> GetMacroIndexByName -> GetMacroSpell) is Aimed Shot" + w, b[7].csid == 19434, b[7].csid)
        L.execute('NOW = NOW + 1; CASTSTART(19434, 3, "Cast-AIM%d")' % fight)
        chk("5d. ZR: Aimed Shot cast through the macro: lit" + w, 7 in lit() and 8 not in lit(), lit())
        L.execute('NOW = NOW + 0.5; INSTANT(75, "Cast-AUTO%d"); FIRE("UNIT_SPELLCAST_FAILED", "Cast-AUTO%dx", 75)' % (fight, fight))
        chk("5d. ZR: Auto Shot mid-cast: never lit, the macro kept" + w, 7 in lit() and 8 not in lit(), lit())
        L.execute('NOW = NOW + 2.5; CAST = nil; FIRE("UNIT_SPELLCAST_SUCCEEDED", "Cast-AIM%d", 19434); FIRE("UNIT_SPELLCAST_STOP", "Cast-AIM%d", 19434)' % (fight, fight))
        chk("5d. ZR: ... gone at its end" + w, lit() == [], lit())
        L.execute('NOW = NOW + 1; INSTANT(75, "Cast-AUTO9")')
        chk("5d. ZR: Auto Shot alone (its button on A): never a flash" + w, lit() == [], lit())
        layer(True, True)
        L.execute('NOW = NOW + 1; INSTANT(56641, "Cast-ST%d")' % fight)
        chk("5d. ZL+ZR: Steady Shot as an instant: its button (X) flashes" + w, lit() == [5], lit())
        L.execute("TICK(0.3)")
        G.DPAD_ON = False
        layer(False, False)
        L.execute('NOW = NOW + 1; INSTANT(999, "Cast-BARE%d")' % fight)
        own = [p for p in range(1, 9) if b[p].csid == 999]
        chk("5d. bare layer (the D-pad's own slots): every button of that spell lit, only those" + w, own and lit() == own, (lit(), own))
        L.execute("TICK(0.3)")
        chk("5d. bare layer: ... gone" + w, lit() == [], lit())
        G.DPAD_ON = True
    G.COMBAT = False
    layer(False, False)

    # ------------------------------------------------------------------------------------------------ (4) nothing secure
    bad = L.eval("(SETBINDING or 0) + (SETCVAR or 0)") if L.eval("SETBINDING ~= nil or SETCVAR ~= nil") else 0
    chk("4. no SetBinding / SetCVar", not bad, bad)
    chk("4. no secret refused", int(G.RAISED or 0) == 0, G.RAISED)

    print("\n%d passed, %d failed" % (PASSES[0], len(FAILS)))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()

"""THE BUTTON GLYPHS ARE THEIR OWN SETTING IN THE ADD-ON (issue 699, 1.0.51: one screen mode drew Nintendo faces on the top screen with
Xbox glyphs chosen - the add-on's glyphs followed the ABXY location, sent only when a room was opened by touch), off-device: the REAL
add-on files under the stub games the other suites use. The app sends the fourth page's code 33 then 10 / 11 / 12 (Nintendo / Xbox /
PlayStation); the add-on keeps it in its own saved table and says it back as dpadState's `gs`.

    python -B tools/test_glyph_set.py

  A THE CHANNEL: `gs` -1 at first; 33 then 11 = Xbox (gs 1, the lettered set with a Nintendo location); 10 = Nintendo; 12 = PlayStation
    (gs 2); the app wings' 0 / 1 after 33 unchanged; a stale value (over 2 s) does nothing.
  E THE POSITIONS the same way (the same player: "the orientation of the bars gets twisted b/a get swapped"): 33 then 13 / 14 =
    Nintendo / Xbox (dpadState's `pl`), the glyphs and the app wings alone, the rooms' cursor walk the app's; a value whose page pick
    was swallowed is not the quiet enter (padtab 14).
  B NO VALUE YET: the old rule (the layout's padLayout) as before.
  D PLAYSTATION (a player, 2026-12-22: "when i target a boar i see "Y" even though i made the buttons ps style and it should be a
    triangle"): the glyph over the target, the bars' faces and D-pad, the bumpers, the triggers, Select; the letter when the client has
    no shape; the bumpers by the glyph SET, not the location; every glyph already drawn drawn again when the setting changes.
  C NO TRACE (the source): the new code calls no SetCVar / SetBinding / macro API / secure attribute.
No device is read. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402,F401

import test_edit_preview as tep  # noqa: E402
import test_combat_bar_spot as tcb  # noqa: E402
import test_nintendo_bar as tnb  # noqa: E402
import test_party_top as tpt  # noqa: E402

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


def boot():
    W = tep.tct.boot()
    W.execute('WowCompanion.padMap.dpadBar(true); runTimers(NOW + 1)')
    return W


def gs(W):
    return W.eval('WowCompanion.padMap.dpadState()').gs


def send(W, v):
    tep.tct.padtab(W, 39, 38, 0, 33)
    tep.tct.padtab(W, v)
    W.execute('runTimers(NOW + 1)')


def part_a():
    print("\n-- A the channel (the Spells world)")
    W = boot()
    chk("A1. `gs` -1 at first (none sent yet)", gs(W) == -1, gs(W))
    W.execute('WowCompanionSpellsDB.padLayout = "swap"')
    send(W, 11)
    chk("A2. 33 then 11: Xbox (gs 1, saved \"ltr\") with the Nintendo location kept", gs(W) == 1
        and W.eval('WowCompanionSpellsDB.padGlyphs') == "ltr" and W.eval('WowCompanionSpellsDB.padLayout') == "swap", gs(W))
    chk("A3. the Xbox value leaves the app wings alone", W.eval('WowCompanion.padMap.appWingsOn()') is False)
    send(W, 10)
    chk("A4. 33 then 10: Nintendo (gs 0)", gs(W) == 0, gs(W))
    send(W, 12)
    chk("A5. 33 then 12: PlayStation (gs 2)", gs(W) == 2, gs(W))
    send(W, 1)
    chk("A6. 33 then 1: the app wings on, the glyphs kept", W.eval('WowCompanion.padMap.appWingsOn()') is True and gs(W) == 2)
    tep.tct.padtab(W, 39, 38, 0, 33)
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 10)
    W.execute('runTimers(NOW + 1)')
    chk("A7. a stale value (over 2 s after its pick) does nothing", gs(W) == 2, gs(W))
    W.execute('WowCompanionSpellsDB.padGlyphs = nil')
    chk("A8. none saved: -1", gs(W) == -1, gs(W))


def part_e():
    print("\n-- E the positions")
    W = boot()
    pl = lambda: W.eval('WowCompanion.padMap.dpadState()').pl  # noqa: E731
    lay = lambda: W.eval('WowCompanion.padTabCtl.layout()')  # noqa: E731
    W.execute('WowCompanionSpellsDB.padLayout = nil')
    chk("E1. none told: Nintendo (pl 0), nothing saved", pl() == 0 and lay() == "swap" and W.eval('WowCompanionSpellsDB.padLayout') is None, pl())
    send(W, 12)
    send(W, 14)
    chk("E2. 33 then 14: the Xbox positions (pl 1), the PlayStation glyphs kept", pl() == 1 and W.eval('WowCompanionSpellsDB.padLayout') == "plain"
        and gs(W) == 2, (pl(), gs(W)))
    # the walk's own grid: from the plain D-pad's right (3) nearest face to the right is the left face: X with Xbox, Y with Nintendo
    chk("E3. the Controller room's walk has the app's layout", lay() == "plain", lay())
    chk("E3b. ... and its setter is the only thing the rooms walk by", len(re.findall(r"GRIDS\[(?!layout\(\)\])\w", src("WowCompanionSpells", "PadTabCtl.lua"))) == 0)
    send(W, 13)
    chk("E4. 33 then 13: the Nintendo positions (pl 0), the walk too", pl() == 0 and lay() == "swap" and W.eval('WowCompanionSpellsDB.padLayout') == "swap", pl())
    chk("E5. the app wings untouched", W.eval('WowCompanion.padMap.appWingsOn()') is False)
    send(W, 1)
    chk("E6. the wings' 1 after 33 as before", W.eval('WowCompanion.padMap.appWingsOn()') is True and pl() == 0)
    send(W, 14)
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 39, 38, 0, 33)
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 13)
    chk("E7. a stale 13 does nothing", pl() == 1, pl())
    # TapPad's repeat guard took the page's 0: 39, 38, 33 is the second page's, the value comes alone
    W.execute('NOW = NOW + 3; SENT0 = 0; SEND0 = WowCompanion.send; WowCompanion.send = function(j) '
              'if tostring(j):find("keep-enter", 1, true) then SENT0 = SENT0 + 1 end; return SEND0(j) end')
    tep.tct.padtab(W, 39, 38, 33, 14)
    chk("E8. a swallowed 0: the left-over 14 is no quiet enter", W.eval('SENT0') == 0 and pl() == 1, W.eval('SENT0'))
    W.execute('NOW = NOW + 3')
    tep.tct.padtab(W, 14)
    chk("E9. ... the quiet enter itself as before", W.eval('SENT0') == 1, W.eval('SENT0'))
    tep.tct.clean(W, "E10")
    chk("E10. no spied call, no breach, no error", list(tep.fails) == [], list(tep.fails))


def part_b():
    print("\n-- B the pictures (the bar's world)")
    L = tcb.boot()
    G = L.globals()
    L.execute('if type(WowCompanionSpellsDB) ~= "table" then WowCompanionSpellsDB = {} end')

    def atlas():
        return L.eval('WowCompanion.padGlyphAtlas("PAD1")[1]')

    def ring():
        return L.eval('WowCompanion.nbar.RING_GLYPH("PAD1", false)')

    chk("B0. the API is there", L.eval('type(WowCompanion.padGlyphsPlain) == "function"') is True)
    L.execute('WowCompanionSpellsDB.padLayout = nil; WowCompanionSpellsDB.padGlyphs = nil')
    chk("B1. nothing at all: Nintendo (the old default)", atlas() == "Gamepad_Rev_A_64", atlas())
    L.execute('WowCompanionSpellsDB.padLayout = "plain"')
    chk("B2. the plain layout, nothing sent: the lettered set (the old rule)", atlas() == "Gamepad_Ltr_A_64", atlas())
    L.execute('WowCompanionSpellsDB.padLayout = "swap"; WowCompanionSpellsDB.padGlyphs = "ltr"')
    chk("B3. the issue: Xbox glyphs with the Nintendo location = the lettered set", atlas() == "Gamepad_Ltr_A_64", atlas())
    chk("B4. ... and the ring's xbox letters", ring() == "gamepad-xbox1-buttona-normal", ring())
    L.execute('WowCompanionSpellsDB.padLayout = "plain"; WowCompanionSpellsDB.padGlyphs = "rev"')
    chk("B5. Nintendo glyphs with the Xbox location = Nintendo faces", atlas() == "Gamepad_Rev_A_64"
        and ring() == "gamepad-switch-128x-face-a-normal", (atlas(), ring()))
    L.execute('WowCompanionSpellsDB.padGlyphs = "shp"')
    chk("B6. PlayStation = the shapes, the letter after each (A cross, B circle, X square, Y triangle)",
        [list(L.eval('WowCompanion.padGlyphAtlas("PAD%d")' % i).values()) for i in (1, 2, 3, 4)]
        == [["Gamepad_Shp_%s_64" % a, "Gamepad_Ltr_%s_64" % b] for a, b in (("Cross", "A"), ("Circle", "B"), ("Square", "X"), ("Triangle", "Y"))],
        list(L.eval('WowCompanion.padGlyphAtlas("PAD4")').values()))
    chk("B6b. ... and the ring's round set in the game's own spelling", [L.eval('WowCompanion.nbar.RING_GLYPH("%s", %s)' % k) for k in
        (("PAD1", "false"), ("PAD2", "true"), ("PAD3", "false"), ("PAD4", "true"), ("PADDUP", "false"), ("PADDLEFT", "true"))]
        == ["gamepad-ps-buttoncrox-normal", "gamepad-ps-buttoncircle-down", "gamepad-ps-buttonsquare-normal", "gamepad-ps-buttontriangle-down",
            "gamepad-ps-dpadup-normal", "gamepad-ps-dpadleft-down"])
    chk("B6c. ... \"not Nintendo\" still says so", L.eval('WowCompanion.padGlyphsPlain()') is True and L.eval('WowCompanion.padGlyphSet()') == "shp")
    chk("B7. the layout (where the faces sit) still the location's own", L.eval('WowCompanion.nbar.layout()') == "plain")
    _ = G


def part_d():
    print("\n-- D PlayStation on the top screen")
    # the glyph over the target: PadMap's own functions (OV, tgGrown's upvalue) with the real ActionBar's rule
    W = boot()
    ab = src("WowCompanion", "ActionBar.lua")
    rule = re.search(r"function WC\.padGlyphSet\(\).*?\nend\n(?=-- nbar11 THE RING GLYPHS)", ab, re.S).group(0)
    W.execute('OVT = nil; for i = 1, 20 do local n, v = debug.getupvalue(WowCompanion.tgGrown, i); if not n then break end '
              'if type(v) == "function" then for j = 1, 20 do local m, x = debug.getupvalue(v, j); if m == "OV" then OVT = x end end end '
              'if n == "OV" then OVT = v end end')
    W.execute('if type(WowCompanionSpellsDB) ~= "table" then WowCompanionSpellsDB = {} end')
    tg = lambda: W.eval('OVT.tg.atlasOf()')  # noqa: E731
    W.execute('WowCompanion.padGlyphOne = nil; WowCompanionSpellsDB.padLayout = nil; WowCompanionSpellsDB.padGlyphs = nil')
    chk("D1. the target's glyph without ActionBar's rule: the old one", tg() == "Gamepad_Rev_Y_64", tg())
    W.execute('do local WC, NB = WowCompanion, {}\n' + rule + '\nend')
    chk("D2. nothing sent: Nintendo's Y (unchanged)", tg() == "Gamepad_Rev_Y_64", tg())
    for g, want in (("ltr", "Gamepad_Ltr_Y_64"), ("rev", "Gamepad_Rev_Y_64"), ("shp", "Gamepad_Shp_Triangle_64")):
        for lay in ("swap", "plain"):
            W.execute('WowCompanionSpellsDB.padGlyphs = "%s"; WowCompanionSpellsDB.padLayout = "%s"' % (g, lay))
            chk("D3. the target's glyph, set %s, location %s: %s" % (g, lay, want), tg() == want, tg())
    W.execute('WowCompanionSpellsDB.padGlyphs = "shp"; CT0 = C_Texture; C_Texture = { GetAtlasInfo = function(a) '
              'if a ~= "Gamepad_Shp_Triangle_64" then return {} end end }')
    chk("D4. a client without the triangle: the letter", tg() == "Gamepad_Ltr_Y_64", tg())
    W.execute('C_Texture = { GetAtlasInfo = function(a) return {} end }')
    W.execute('TGF = { wcTex = { SetAtlas = function(s, a) s.a = a end, GetAtlas = function(s) return s.a end, Show = function() end, '
              'Hide = function() end } }; WowCompanionSpellsDB.padGlyphs = "rev"; OVT.tg.look(TGF)')
    was = W.eval('TGF.wcTex.a')
    W.execute('WowCompanion.padMap.glyphSetTo(2); OVT.tg.look(TGF)')
    chk("D5. the glyph already over the target changes with the setting", (was, W.eval('TGF.wcTex.a')) == ("Gamepad_Rev_Y_64", "Gamepad_Shp_Triangle_64"),
        (was, W.eval('TGF.wcTex.a')))
    W.execute('C_Texture = CT0')

    # the bars, the plates and the chips as drawn
    PAD = ("C_GamePad.ButtonBindingToIndex = function(n) local m = { PADLTRIGGER = 10, PADRTRIGGER = 11, PADLSHOULDER = 4, PADRSHOULDER = 5 }; "
           "return m[n] end; LB, RB = false, false; C_GamePad.GetDeviceMappedState = function() return { buttons = { [5] = LB, [6] = RB, "
           "[11] = LT, [12] = RT } } end; ")

    def bars(pre=""):
        L = tnb.boot(pre=PAD + pre)
        L.execute('WowCompanionSpellsDB = { padLayout = "swap", padGlyphs = "rev" }')
        L.globals().ROWS["uisw"](None, 35)
        NB = L.globals().WowCompanion.nbar
        NB.top.shown = True
        NB.topShow()
        NB.tick(0.06)
        return L, NB

    def look(NB):
        f = NB.f
        return ([f.btn[p].glyph.atlas for p in range(1, 9)], [f.plate[i].glyph.atlas for i in (1, 2)], [f.chip[i].g.atlas for i in (1, 2)])

    L, NB = bars()
    CROSS = ["gamepad-xbox1-dpad%s-normal" % d for d in ("left", "up", "right", "down")]
    NIN = (CROSS + ["gamepad-switch-128x-face-%s-normal" % k for k in "xyba"], ["Gamepad_Rev_LShoulder_64", "Gamepad_Rev_RShoulder_64"],
           ["Gamepad_Rev_LTrigger_64", "Gamepad_Rev_RTrigger_64"])
    XB = (CROSS + ["gamepad-xbox1-button%s-normal" % k for k in "xyba"], ["Gamepad_Gen_LShoulder_64", "Gamepad_Gen_RShoulder_64"],
          ["Gamepad_Gen_LTrigger_64", "Gamepad_Gen_RTrigger_64"])
    PS = (["gamepad-ps-dpad%s-normal" % d for d in ("left", "up", "right", "down")]
          + ["gamepad-ps-button%s-normal" % k for k in ("square", "triangle", "circle", "crox")],
          ["Gamepad_Shp_LShoulder_64", "Gamepad_Shp_RShoulder_64"], ["Gamepad_Shp_LTrigger_64", "Gamepad_Shp_RTrigger_64"])
    first = look(NB)
    chk("D6. Nintendo glyphs, Nintendo positions: as before", first[:3] == NIN, first)
    sizes = [(NB.f.plate[1].glyph.w, NB.f.plate[1].glyph.h, NB.f.chip[1].g.w, NB.f.chip[1].g.h, NB.f.btn[8].glyph.w)]
    for n, (g, lay, want) in enumerate((("shp", "swap", PS), ("ltr", "swap", XB), ("shp", "plain", PS), ("rev", "plain", NIN), ("ltr", "plain", XB),
                                        ("rev", "swap", NIN))):
        L.execute('WowCompanionSpellsDB.padGlyphs = "%s"; WowCompanionSpellsDB.padLayout = "%s"' % (g, lay))
        NB.tick(0.25)
        got = look(NB)
        chk("D7.%d the bars already drawn: glyphs %s, positions %s, faces, D-pad, bumpers and triggers at the next redraw" % (n + 1, g, lay),
            got[:3] == want, got[:3])
        low = min(range(5, 9), key=lambda p: NB.f.btn[p].pts[1][5])
        chk("D7.%d ... the button at the bottom is %s" % (n + 1, "B" if lay == "swap" else "A"), low == (7 if lay == "swap" else 8), low)
    sizes.append((NB.f.plate[1].glyph.w, NB.f.plate[1].glyph.h, NB.f.chip[1].g.w, NB.f.chip[1].g.h, NB.f.btn[8].glyph.w))
    chk("D8. the art's size kept", sizes[0] == sizes[1], sizes)
    L.execute('WowCompanionSpellsDB.padGlyphs = "shp"; LB = true; LT = true')
    NB.tick(0.25)
    chk("D9. held: the PlayStation bumper and the lit trigger", NB.f.plate[1].glyph.atlas == "Gamepad_Shp_LShoulder_64"
        and NB.f.chip[1].g.atlas == "Gamepad_Shp_LTrigger_64" and NB.f.chip[1].g.alpha == 1 and NB.f.chip[2].g.alpha == 0.55,
        (NB.f.plate[1].glyph.atlas, NB.f.chip[1].g.atlas, NB.f.chip[1].g.alpha))
    # an empty round slot's own art, and it changes with the set too
    L.execute('WowCompanionSpellsDB.padGlyphs = "rev"')
    b8, b1 = NB.f.btn[8], NB.f.btn[1]

    def well(g, down):
        L.execute('WowCompanionSpellsDB.padGlyphs = "%s"' % g)
        b8.down, b1.down = down, down
        NB.well(b8, True)
        NB.well(b1, True)
        return b8.bg.atlas, b1.bg.atlas
    C, Q = "gamepad-actionbar-circleslot-", "gamepad-actionbar-squareslot-generic-dpadleft"
    got = [well("rev", False), well("shp", False), well("shp", True), well("ltr", True), well("shp", False), well("rev", False)]
    chk("D9b. an empty slot: the shape for PlayStation, the letter for both others, at once", got
        == [(C + "xbox-a-normal", Q + "-normal"), (C + "ps-cross-normal", Q + "-normal"), (C + "ps-cross-pressed", Q + "-pressed"),
            (C + "xbox-a-pressed", Q + "-pressed"), (C + "ps-cross-normal", Q + "-normal"), (C + "xbox-a-normal", Q + "-normal")], got)
    chk("D9c. ... every face's", [L.eval('WowCompanion.nbar.slotAtlas(%d, false, "shp")' % p) for p in (5, 6, 7, 8)]
        == [C + "ps-%s-normal" % k for k in ("square", "triangle", "circle", "cross")])
    # no word from the app yet: the location decides, as before
    for lay, want in (("swap", NIN), ("plain", XB)):
        L2, NB2 = bars()
        L2.execute('WowCompanionSpellsDB = { padLayout = "%s" }' % lay)
        NB2.tick(0.25)
        chk("D10. no word yet, location %s: as before" % lay, look(NB2)[:3] == want, look(NB2)[:3])
    # a client without the shapes: the 64 px family missing -> the round ones; neither -> Xbox's
    L3, NB3 = bars('REFUSED = { Gamepad_Shp_LShoulder_64 = true, Gamepad_Shp_LTrigger_64 = true, ["gamepad-ps-buttoncrox-normal"] = true, '
                   '["gamepad-ps-buttoncircle-normal"] = true, Gamepad_Shp_Circle_64 = true, Gamepad_Shp_RShoulder_64 = true, '
                   '["gamepad-ps-triggerr1-normal"] = true, ["gamepad-ps-triggerr1-down"] = true }')
    L3.execute('WowCompanionSpellsDB.padGlyphs = "shp"')
    NB3.tick(0.25)
    g3 = look(NB3)
    chk("D11. an atlas missing: the next of the same set, then the letter / Xbox's", g3[0][7] == "Gamepad_Shp_Cross_64" and g3[0][6] == "Gamepad_Ltr_B_64"
        and g3[1] == ["gamepad-ps-triggerl1-normal", "Gamepad_Gen_RShoulder_64"] and g3[2][0] == "gamepad-ps-triggerl2-normal", g3)

    # Hub's Select tab and the party rows (test_party_top's world)
    H = tpt.lupa.LuaRuntime()
    H.execute(tpt.STUB)
    H.execute('for _, a in ipairs({ "Gamepad_Shp_Share_64", "Gamepad_Shp_Circle_64", "Gamepad_Ltr_View_64", "Gamepad_Ltr_B_64" }) do ATLAS[a] = true end')
    H.execute('WowCompanion.prd = { atlasOn = function(t, a) if ATLAS[a] then t.atlas = a return true end return false end }')
    H.execute('WowCompanionSpellsDB = { padGlyphs = "rev" }; do local WC, NB = WowCompanion, {}\n' + rule + '\nend')
    H.execute(open(tpt.HUB, encoding="utf-8").read().replace("local ADDON = ...", "local ADDON = 'WowCompanionHub'", 1))
    PF = H.eval('WowCompanion.uf.pf')
    H.execute('t = WowCompanion.uf.pf.tabMake()')
    pic = lambda: (H.eval('t.sel.atlas'), H.eval('t.b.atlas'), H.eval('t.hasSel'), H.eval('t.selW.text or ""'))  # noqa: E731
    chk("D12. Select's tab, Nintendo: Minus and B", pic() == ("Gamepad_Rev_Minus_64", "Gamepad_Rev_B_64", True, ""), pic())
    H.execute('WowCompanionSpellsDB.padGlyphs = "shp"; WowCompanion.uf.pf.tabGlyphs(t)')
    chk("D13. ... the tab already made, PlayStation: Share and Circle", pic() == ("Gamepad_Shp_Share_64", "Gamepad_Shp_Circle_64", True, ""), pic())
    H.execute('WowCompanionSpellsDB.padGlyphs = "ltr"; WowCompanion.uf.pf.tabGlyphs(t)')
    chk("D14. ... Xbox: View and B", pic() == ("Gamepad_Ltr_View_64", "Gamepad_Ltr_B_64", True, ""), pic())
    H.execute('ATLAS.Gamepad_Shp_Share_64 = nil; WowCompanionSpellsDB.padGlyphs = "shp"; WowCompanion.uf.pf.tabGlyphs(t)')
    chk("D15. ... no Share on this client: View", pic()[0] == "Gamepad_Ltr_View_64", pic())
    # the party rows' prompt: the glyph and the friendly bumper's word, drawn already, follow the set
    H.execute('for _, a in ipairs({ "Gamepad_Rev_A_64", "Gamepad_Ltr_A_64", "Gamepad_Shp_Cross_64" }) do ATLAS[a] = true end; '
              'WowCompanion.padMap.party.lb = function() return { self = "PAD1", p1 = "PAD1", p2 = "PAD2", fb = PM.fb } end; '
              'UNITS.party1 = { name = "Brannoc", cls = "WARRIOR", lv = 21 }; PM.on = true; PM.u = "player"; WowCompanion.partyOk = true; '
              'for _ = 1, 2 do WowCompanion.uf.partyStep(); for _ = 1, 40 do WowCompanion.uf.pf.fadeTick(0.05) end end')
    rows = []
    for g in ("rev", "shp", "ltr", "rev"):
        for fb in ("LB", "RB"):
            H.execute('WowCompanionSpellsDB.padGlyphs = "%s"; PM.fb = "%s"; WowCompanion.uf.partyStep()' % (g, fb))
            rows.append((PF.frames[1].glyph.atlas, PF.frames[1].lb.text))
    N, X, P = "Gamepad_Rev_A_64", "Gamepad_Ltr_A_64", "Gamepad_Shp_Cross_64"
    chk("D15b. a party row already drawn: its glyph and L / R, L1 / R1, LB / RB follow the set", rows
        == [(N, "L"), (N, "R"), (P, "L1"), (P, "R1"), (X, "LB"), (X, "RB"), (N, "L"), (N, "R")], rows)
    hub = src("WowCompanionHub", "Hub.lua")
    step = re.search(r"function PF\.tabStep\(.*?\n    end\n", hub, re.S).group(0)
    chk("D16. the tab asks at every step; the rows' glyphs keep the set they were drawn in", "PF.tabGlyphs(t)" in step
        and "tex.gset == gs" in hub and PF is not None)


def part_c():
    print("\n-- C no trace")
    ab = src("WowCompanion", "ActionBar.lua")
    bk = src("WowCompanionSpells", "Book.lua")
    a = re.search(r"function WC\.padGlyphSet\(\).*?\nfunction NB\.glyphAtlas", ab, re.S)
    b = re.search(r"-- THE GLYPH SET \(issue 699\).*?\n            end", bk, re.S)
    body = (a.group(0) if a else "") + (b.group(0) if b else "")
    p = re.search(r"function R\.padPosTo\(code\).*?\nend", src("WowCompanionSpells", "PadMap.lua"), re.S)
    t = re.search(r"    setLayout = function\(swap\).*?\n    end,", src("WowCompanionSpells", "PadTabCtl.lua"), re.S)
    body += (p.group(0) if p else "") + (t.group(0) if t else "")
    chk("C1. the new code found", a is not None and b is not None and p is not None and t is not None)
    bad = [x for x in ("SetCVar", "SetBinding", "SetOverrideBinding", "CreateMacro", "EditMacro", "DeleteMacro", "SetAttribute",
                       "SaveBindings") if x in body]
    chk("C2. no CVar, binding, macro or secure attribute", not bad, bad)


if __name__ == "__main__":
    part_a()
    part_e()
    part_b()
    part_d()
    part_c()
    print("\n%d passed, %d failed" % (passes, len(fails)))
    sys.exit(1 if fails else 0)

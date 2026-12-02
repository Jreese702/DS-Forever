"""Single screen mode, ROUND 2, the mockup sheet (the user on test 1552, 2026-12-01; docs/SINGLE_SCREEN_ROUND2.md): the 1920 x 1080 top
screen as the Thor shows it - the game (a capture), the add-ons' top-screen scene run for real (ActionBar under test_top_castbar.py's
stub game, the Wings placed by the round's layout and faded by their nbar40 fade; Hub's party rows parted round the swirl as hub85 lays
them), and over it the app's layers drawn by the REAL views (SingleRound2ShotsTest: SINGLE_R2_SHOTS=<OUT>/layers): the one square cast
cluster bottom right on either page, the chat bottom left, the chat sheet (D-pad Left) and the map sheet (D-pad Right), the DS menu's
bigger room buttons, the row opening out of the swirl and closing back into it.

    python -B tools/render_single_round2.py [OUT_DIR]        (default C:/dsf-work/r1553-shots/single2)

Writes the states (1920 x 1080 each) and sheet.png. Needs lupa, PIL."""
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
OUT = sys.argv[1] if len(sys.argv) > 1 else "C:/dsf-work/r1553-shots/single2"
sys.argv = sys.argv[:1] + [OUT]
import render_single_play as rsp  # noqa: E402

rsp.OUT = OUT
rsp.rtc.OUT = OUT
LAYERS = os.path.join(OUT, "layers")
W, H = 1920, 1080
# the Wings' wire: Home spread -128, lift -40; Combat spread -48 (16 px clear of the cluster), lift 0
WIRE = [20 - 8, 20 - 5, 20, 20 - 3, 20, 20]


def scene(fight=False, cast=None, menu=None):
    L, G, tick = rsp.scene(party=True, fight=fight, cast=cast, dur=2.5)
    L.execute("WP = { %s }\nWowCompanion.padMap.wingsPlace = function() return WP end" % ", ".join(str(v) for v in WIRE))
    tick(70 if fight else 40)
    L.execute("""
local PF = WowCompanion.uf.pf
for i = 1, 4 do local f = PF.frames[i]; if f.shown and f.rl then f.rl = (f.rl >= 1000) and (960 + 64) or (960 - 64 - f.rw) end end
if PF.tab and PF.tab.rl then PF.tab.rl = 960 - 64 - 300 - 6 - PF.tab.rw end
""")
    if menu is not None:
        L.execute("WowCompanion.padMap.menuUp = function() return true end")
        tick(max(1, int(round(menu * 60))))
    return L, G, tick


def wings_layer(G):
    lay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    NB = G.WowCompanion.nbar
    if not NB.top.shown or len(G.PLACED) == 0:
        return lay
    e = G.PLACED[len(G.PLACED)]
    for i, cx, cy in ((1, float(e.lx), float(e.ly)), (2, float(e.rx), float(e.ry))):
        rsp.rwm.draw_wings_half(lay, NB, NB.f, i, cx, cy, float(e.s))
    return lay


def fade(img, a):
    if a >= 1.0:
        return img
    r, g, b, al = img.split()
    return Image.merge("RGBA", (r, g, b, al.point(lambda v: int(v * a))))


def layer(name):
    p = os.path.join(LAYERS, name + ".png")
    if not os.path.exists(p):
        print("  (no layer %s)" % p)
        return Image.new("RGBA", (W, H), (0, 0, 0, 0))
    return Image.open(p).convert("RGBA")


_GAME = {}


def game(fight=False, cast=None, menu=None):
    key = (fight, cast, menu)
    if key in _GAME:
        img, wings = _GAME[key]
        return img.copy(), wings
    L, G, _ = scene(fight, cast, menu)
    parts0 = rsp.twm.drawn_parts
    if not fight:
        rsp.twm.drawn_parts = lambda g: [p for p in parts0(g) if p[0] != "bars"]
    try:
        img = rsp.draw_top(G, L, None, wings=False, labels=False)
    finally:
        rsp.twm.drawn_parts = parts0
    al = G.WowCompanion.nbar.top.alpha
    a = (1.0 if al is None else float(al)) if menu is not None else 1.0
    _GAME[key] = (img.copy(), fade(wings_layer(G), a))
    return img, _GAME[key][1]


def play(name, fight=False):
    img, wings = game(fight, cast="Frostbolt" if fight else None)
    img.alpha_composite(wings)
    img.alpha_composite(layer(name))
    return img


def over(name, under, dim, menu_t=0.3):
    img, wings = game(menu=menu_t)
    img.alpha_composite(wings)
    if under:
        img.alpha_composite(layer(under))
    img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * dim))))
    img.alpha_composite(layer(name))
    return img


def save(img, name):
    os.makedirs(OUT, exist_ok=True)
    p = os.path.join(OUT, name)
    img.convert("RGB").save(p)
    print(p)


font = rsp.font
HEAD = 76


def tile(img, w, h, title, sub=""):
    t = Image.new("RGBA", (w, h + HEAD), (20, 18, 16, 255))
    t.alpha_composite(img.convert("RGBA").resize((w, h), Image.LANCZOS), (0, HEAD))
    d = ImageDraw.Draw(t)
    d.text((12, 6), title, fill=(244, 230, 192), font=font(28))
    d.text((12, 42), sub, fill=(196, 204, 194), font=font(19))
    return t


def strip_of(tiles, sw):
    s = Image.new("RGBA", (sum(t.width for t in tiles) + 8 * (len(tiles) - 1), tiles[0].height), (12, 12, 12, 255))
    x = 0
    for t in tiles:
        s.alpha_composite(t, (x, 0))
        x += t.width + 8
    return s.resize((sw, int(s.height * sw / s.width)), Image.LANCZOS)


def main():
    s = {}
    s["explore"] = play("explore")
    s["p2"] = play("explore_p2")
    s["combat"] = play("combat", fight=True)
    s["chat"] = over("sheet_chat", None, 0.30)
    s["map"] = over("sheet_map", None, 0.30)
    s["menu"] = over("menu_row", "back_menu", 0.30)
    for k, v in s.items():
        save(v, "r2_%s.png" % k)
    # the cluster close up, both pages, over the game's own corner
    base = s["explore"]
    k = 3
    cp = []
    for page in (1, 2):
        im = Image.open(os.path.join(LAYERS, "cluster_p%d_3x.png" % page)).convert("RGBA")
        bg = base.crop((1688, 808, 1904, 1064)).resize(im.size, Image.LANCZOS)
        bg.alpha_composite(im)
        cp.append(bg)
    clos = Image.new("RGBA", (cp[0].width * 2 + 120, cp[0].height + 150), (24, 22, 20, 255))
    d = ImageDraw.Draw(clos)
    for i, im in enumerate(cp):
        clos.alpha_composite(im, (40 + i * (im.width + 40), 20))
    notes = [["page 1 (slots 1-4)", "1 being cast: gold outline", "2 cooldown: sweep + seconds", "4 out of range: red"],
             ["page 2 (slots 5-8)", "5 global cooldown: sweep", "6 not enough mana: blue", "7 refused: red flash"]]
    for i, ns in enumerate(notes):
        for j, t in enumerate(ns):
            d.text((40 + i * (cp[0].width + 40), cp[0].height + 30 + j * 28), t, fill=(222, 214, 196), font=font(21))
    # the transition frames: the row out of the swirl (the docks stepping back, the Wings fading), then back into it
    expl = layer("explore")
    back = layer("back_menu")
    frames = []
    for t, name, title in ((0, None, "open, 0 ms"), (100, "open_100", "open, 100 ms"), (200, "menu_row", "open, 200 ms: landed"),
                           (60, "close_060", "close, 60 ms"), (120, "close_120", "close, 120 ms"), (180, None, "close, 180 ms: the game")):
        opening = title.startswith("open")
        kk = (t / 200.0) if opening else (1.0 - t / 180.0)
        img, wings = game(menu=(0.18 * kk) if kk > 0 else None)
        img.alpha_composite(wings)
        img.alpha_composite(back if kk >= 0.5 else expl)
        img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * 0.30 * kk))))
        if name:
            img.alpha_composite(layer(name))
        frames.append(tile(img, 640, 360, title, "one 200 ms motion: dim, Wings, docks, row together"))

    TW, TH, gut = 960, 540, 12
    sw = 2 * TW + gut
    rows = [
        (tile(s["explore"], TW, TH, "1. Playing: the cast cluster bottom right, the chat bottom left",
              "4 bigger SQUARE slots, page 1 of 2 (the tab above it); the chat wider, Small 22 px"),
         tile(s["p2"], TW, TH, "1b. The other 4: page 2", "tap the tab or swipe the cluster sideways (no pad button taken)")),
        (tile(s["combat"], TW, TH, "1c. In combat", "the chat above the Wings; the Wings pulled in 48 px, 16 px off the cluster"),
         tile(clos, TW, TH, "1d. The cluster close up (3x), both pages", "the bar's own cooldowns, cast outline, shades, refused flash")),
        (tile(s["chat"], TW, TH, "4a. D-pad Left: the chat sheet", "the docked chat grown on the glass; channel chips, L / R step them"),
         tile(s["map"], TW, TH, "4b. D-pad Right: the map sheet", "the docked map wide; buffs, debuffs, Mail, Calendar beside it")),
        (tile(s["menu"], TW, TH, "3. The Home menu: bigger room buttons", "116 px discs (lit 132), a dark ground under each, every name shown"),
         tile(Image.new("RGBA", (W, H), (20, 18, 16, 255)), TW, TH, "", "")),
    ]
    st = strip_of(frames[:3], sw)
    st2 = strip_of(frames[3:], sw)
    sh = 96 + len(rows) * (TH + HEAD + gut) + 2 * (st.height + 52)
    sheet = Image.new("RGBA", (sw, sh), (10, 10, 10, 255))
    d = ImageDraw.Draw(sheet)
    d.text((14, 12), "Single screen mode - round 2 (your notes on 1552), proposed", fill=(250, 236, 196), font=font(40))
    d.text((14, 60), "1920 x 1080, the Thor's top screen; the real app views over the game, the add-on's real Wings (docs/SINGLE_SCREEN_ROUND2.md)",
           fill=(200, 205, 195), font=font(20))
    y = 96
    for a, b in rows:
        sheet.alpha_composite(a, (0, y))
        if b.getbbox():
            sheet.alpha_composite(b, (TW + gut, y))
        y += TH + HEAD + gut
    # the empty half of the last row: the notes on the transition
    nb = (TW + gut + 12, y - (TH + HEAD + gut) + 10)
    lines = ["5. Down menu <-> the game (what was clumsy):",
             "- A on the swirl opened Home's bottom-screen page on a stage:",
             "  a second page, its own unfold, a fold back, a 260 ms hold",
             "- the dim stepped 0.30 -> 0.40 -> 0.30, the clusters 30 -> 18 %",
             "- the Wings' fade came ~300 ms late (its code after the row)",
             "- the swirl wore the B of the bar cursor (now fixed)",
             "Proposed: Home IS the game with its docks. Down / the swirl:",
             "the row rises in one 200 ms motion (dim, docks, Wings with it);",
             "B, or A on the swirl: it drops in 180 ms, everything back at once;",
             "the cursor remembers the last room. The Wings' code goes first."]
    for i, t in enumerate(lines):
        d.text((nb[0], nb[1] + 40 + i * 34), t, fill=(222, 214, 196) if i else (244, 230, 192), font=font(24 if i else 28))
    d.text((14, y + 8), "5. The row opening out of the swirl (one motion)", fill=(244, 230, 192), font=font(28))
    sheet.alpha_composite(st, (0, y + 48))
    y += st.height + 52
    d.text((14, y + 8), "5. ... and closing back into it", fill=(244, 230, 192), font=font(28))
    sheet.alpha_composite(st2, (0, y + 48))
    y += st2.height + 52
    save(sheet.crop((0, 0, sw, y)), "sheet.png")


if __name__ == "__main__":
    main()

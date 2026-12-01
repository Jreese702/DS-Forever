"""The single screen mode VISION, BUILT (docs/SINGLE_SCREEN_VISION.md; the user approved the second sheet with his picks 2026-12-01): the
1920 x 1080 top screen as the Thor shows it - the game (a capture), the add-ons' top-screen scene run for real (ActionBar.lua under test_top_castbar.py's stub game,
PadMap's single() on, the Wings placed by the layout's spread / lift / scale through NB.singlePlace; the HUD / Party mode's rows / the
compass as the scenes' schematic boxes; Hub's party rows parting round the swirl, hub85) and over it the app's layers drawn by the REAL
build (SingleVisionShotsTest.theVisionBuilt: SINGLE_VISION_SHOTS=<OUT>/layers, folder v3 - the baked default, the real docks, Home's
split halves as the clusters, the docks' own step back behind a menu): playing out of combat and in combat, the swirl ring rising out of
the bottom-centre swirl, the Home menu (the game dimmed 0.30, the clusters at 30 %, the Wings faded out by the add-on's own nbar40 fade),
a room (0.40, 18 %), Home pressed in a fight (the red swirl with B, the red edges), the two 2 x 2 cast clusters close up, and the
layout editor with its three text steps.

    python -B tools/render_single_vision.py [OUT_DIR]        (default C:/dsf-work/r1550-shots/single-polish3)

Writes the states (1920 x 1080 each) and final_sheet.png. Needs lupa, PIL."""
import json
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
OUT = sys.argv[1] if len(sys.argv) > 1 else "C:/dsf-work/r1550-shots/single-polish3"
sys.argv = sys.argv[:1] + [OUT]
import render_single_play as rsp  # noqa: E402

rsp.OUT = OUT
rsp.rtc.OUT = OUT
LAYERS = os.path.join(OUT, "layers", "v3")
W, H = 1920, 1080
BOXES = json.load(open(os.path.join(LAYERS, "boxes.json"), encoding="utf-8")) if os.path.exists(os.path.join(LAYERS, "boxes.json")) else {}

# the Wings' wire (SingleLayout.Wings.wire: 20 = the add-on's own; spread / 16, lift / 8, scale / 0.025): Home's three, then Combat's.
# The proposal: Home spread -128 (the user's), lift -40 (the fight's line); Combat spread -32 (16 px clear of the corner clusters), lift 0
WIRE = [20 - 8, 20 - 5, 20, 20 - 2, 20, 20]
# SingleVision: the game's dim, our clusters' alpha and the Wings' alpha per state
DIM = {"menu": 0.30, "room": 0.40}


def scene(fight=False, cast=None, menu=None):
    """[menu] = after how many seconds of an app menu up (PadMap m215's menuUp): the add-on's own nbar40 fade has run that long"""
    L, G, tick = rsp.scene(party=True, fight=fight, cast=cast, dur=2.5)
    L.execute("WP = { %s }\nWowCompanion.padMap.wingsPlace = function() return WP end" % ", ".join(str(v) for v in WIRE))
    tick(70 if fight else 40)
    # Hub hub85's rows in single screen mode, parted round the swirl (64 px either side of the middle): the scene's Hub-like stub rows
    # (test_wings_match) laid where the real Hub lays them (tools/test_party_top.py checks the real one)
    L.execute("""
local PF = WowCompanion.uf.pf
for i = 1, 4 do local f = PF.frames[i]; if f.shown and f.rl then f.rl = (f.rl >= 1000) and (960 + 64) or (960 - 64 - f.rw) end end
if PF.tab and PF.tab.rl then PF.tab.rl = 960 - 64 - 300 - 6 - PF.tab.rw end
""")
    if menu is not None:
        L.execute("WowCompanion.padMap.menuUp = function() return true end")
        tick(max(1, int(round(menu * 60))))
    return L, G


def wings_layer(G):
    """the Wings where the add-on laid them (the last frame), on their own layer"""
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
    """the game, the scene's schematic pieces (no HUD bars out of fights), the Wings on their own layer at the alpha the add-on gave
    them ([menu]: the nbar40 fade after that long)"""
    key = (fight, cast, menu)
    if key in _GAME:
        img, wings = _GAME[key]
        return img.copy(), wings
    L, G = scene(fight, cast, menu)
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


def over(kind, name, fight=False):
    """a menu / a room over the game: the game, the Wings as the add-on faded them (0.3 s in), our clusters as the docks stepped them
    back (their own layer), the dim, then the menu's window"""
    img, wings = game(fight, menu=0.3)
    img.alpha_composite(wings)
    img.alpha_composite(layer("clusters_" + kind))
    img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * DIM[kind]))))
    img.alpha_composite(layer(name))
    return img


def save(img, name):
    os.makedirs(OUT, exist_ok=True)
    p = os.path.join(OUT, name)
    img.convert("RGB").save(p)
    print(p)
    return p


def font(n):
    return rsp.font(n)


HEAD = 76


def tile(img, w, h, title, sub=""):
    t = Image.new("RGBA", (w, h + HEAD), (20, 18, 16, 255))
    t.alpha_composite(img.convert("RGBA").resize((w, h), Image.LANCZOS), (0, HEAD))
    d = ImageDraw.Draw(t)
    d.text((12, 6), title, fill=(244, 230, 192), font=font(28))
    d.text((12, 42), sub, fill=(196, 204, 194), font=font(19))
    return t


def closeups(base):
    """the two clusters at 3x over the game's own corner, each slot's state named under it"""
    k = 3
    cw = 176 * k
    panel = Image.new("RGBA", (2 * cw + 3 * 40, cw + 210), (24, 22, 20, 255))
    d = ImageDraw.Draw(panel)
    notes = {
        "cluster_l": ["1  being cast: gold outline", "2  cooldown: sweep + seconds",
                      "3  ready", "4  out of range: red"],
        "cluster_r": ["5  global cooldown: sweep", "6  not enough mana: blue",
                      "7  refused: red flash", "8  ready"],
    }
    for n, (name, box) in enumerate((("cluster_l", (16, 888)), ("cluster_r", (1728, 888)))):
        x = 40 + n * (cw + 40)
        bg = base.crop((box[0], box[1], box[0] + 176, box[1] + 176)).resize((cw, cw), Image.LANCZOS)
        panel.alpha_composite(bg, (x, 20))
        panel.alpha_composite(layer(name + "_3x"), (x, 20))
        for i, t in enumerate(notes[name]):
            d.text((x, cw + 30 + i * 26), t, fill=(222, 214, 196), font=font(20))
    d.text((40, cw + 140), "Slots 1-4 bottom left, 5-8 bottom right: the tap-to-cast bar's own 8 slots, its two halves, reading order.",
           fill=(190, 196, 186), font=font(19))
    d.text((40, cw + 168), "Same cells, fight / party layers, icons, tints, cooldowns and cast outline as the bar; round slots on one glass plate.",
           fill=(190, 196, 186), font=font(19))
    return panel


def main():
    os.makedirs(OUT, exist_ok=True)
    s = {}
    s["explore"] = play("explore")
    s["combat"] = play("combat", fight=True)
    s["menu"] = over("menu", "menu_home")
    s["ring"] = over("menu", "ring_bags")
    s["room"] = over("room", "room_bags")
    s["fight"] = over("menu", "fight_ring", fight=True)
    ed = play("editor")
    s["editor"] = ed
    for k, v in s.items():
        save(v, "after2_%s.png" % k)
    # the ring rising out of the swirl (the Wings fading out with the dim, the clusters stepping back, 180 ms)
    frames = []
    whole = layer("explore")
    cl = layer("clusters_menu")
    for f in (0, 60, 120):
        k = min(1.0, f / 180.0)
        img, wings = game(menu=f / 1000.0 if f else None)
        img.alpha_composite(wings)
        img.alpha_composite(whole if f == 0 else cl)
        img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * DIM["menu"] * k))))
        img.alpha_composite(layer("ring_%03d" % f))
        frames.append(tile(img, 640, 360, "%d ms" % f, "the row rises out of the swirl; the Wings fade out"))
    frames.append(tile(s["menu"], 640, 360, "200 ms", "landed: the Home menu"))

    TW, TH = 960, 540
    gut = 12
    pairs = [
        (("explore", "1. Playing, out of combat",
          "no home row; the swirl hub at the bottom centre; the party rows part round it; two 2x2 clusters"),
         ("combat", "2. In combat",
          "docks shrink in place; the Wings pull in 32 px; slot 1 being cast, slot 2 on cooldown")),
        (("ring", "3. The swirl ring open (tap the swirl or press Down)",
          "the DS menu's row out of the swirl hub; the cursor on Bags"),
         ("menu", "4. Home menu open",
          "game dimmed 0.30; the Wings faded out; the clusters stepped back to 30 %; no blur")),
        (("room", "5. A room open (Bags)",
          "game dimmed 0.40; the Wings gone; clusters at 18 %; Bags on the full-width stage"),
         ("fight", "6. In combat, Home pressed",
          "the edges pulse red; the swirl carries B (B goes straight back to the game)")),
    ]
    rows = []
    for a, b in pairs:
        rows.append((tile(s[a[0]], TW, TH, a[1], a[2]), tile(s[b[0]], TW, TH, b[1], b[2])))
    sw = 2 * TW + gut
    cu = closeups(s["explore"])
    cu_t = Image.new("RGBA", (TW, TH + HEAD), (20, 18, 16, 255))
    ImageDraw.Draw(cu_t).text((12, 6), "7. The cast clusters close up (3x)", fill=(244, 230, 192), font=font(28))
    ImageDraw.Draw(cu_t).text((12, 42), "every state the tap-to-cast bar draws, in round slots", fill=(196, 204, 194), font=font(19))
    r = cu.resize((TW, int(cu.height * TW / cu.width)), Image.LANCZOS)
    cu_t.alpha_composite(r, (0, HEAD + max(0, (TH - r.height) // 2)))
    rows.append((cu_t, tile(s["editor"], TW, TH, "8. The layout editor",
                            "text size in 3 steps (Small 22 / Medium 26 / Large 30 px); the chat picked, on Medium")))
    strip = Image.new("RGBA", (sum(t.width for t in frames) + 8 * (len(frames) - 1), frames[0].height), (12, 12, 12, 255))
    x = 0
    for t in frames:
        strip.alpha_composite(t, (x, 0))
        x += t.width + 8
    strip = strip.resize((sw, int(strip.height * sw / strip.width)), Image.LANCZOS)
    sh = 96 + len(rows) * (TH + HEAD + gut) + 48 + strip.height + 24
    sheet = Image.new("RGBA", (sw, sh), (10, 10, 10, 255))
    d = ImageDraw.Draw(sheet)
    d.text((14, 12), "Single screen mode - the vision, built (the real app build, your picks of 12-01)", fill=(250, 236, 196), font=font(40))
    d.text((14, 60), "1920 x 1080, the Thor's top screen; the built app's views over the game, the add-on's real Wings and their fade (docs/SINGLE_SCREEN_VISION.md)",
           fill=(200, 205, 195), font=font(20))
    y = 96
    for a, b in rows:
        sheet.alpha_composite(a, (0, y))
        sheet.alpha_composite(b, (TW + gut, y))
        y += TH + HEAD + gut
    d.text((14, y + 8), "9. Opening the ring, frame by frame (the same 180 ms for the dim, the Wings' fade and the clusters stepping back)",
           fill=(244, 230, 192), font=font(28))
    y += 48
    sheet.alpha_composite(strip, (0, y))
    y += strip.height + 12
    sheet = sheet.crop((0, 0, sw, y))
    save(sheet, "final_sheet.png")
    if rsp.rtc.STANDIN:
        print("stand-ins (art the root lacks): %s" % ", ".join(rsp.rtc.STANDIN))


if __name__ == "__main__":
    main()

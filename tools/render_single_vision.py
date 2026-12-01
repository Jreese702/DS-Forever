"""The single screen mode VISION sheet (docs/SINGLE_SCREEN_VISION.md; the user, 2026-11-30: "It needs a complete full vision that works
together like the ds mode does"): the 1920 x 1080 top screen as the Thor shows it - the game (a capture), the add-ons' top-screen scene run
for real (ActionBar.lua under test_top_castbar.py's stub game, PadMap's single() on, the Wings placed by the layout's spread / lift / scale
through NB.singlePlace; the HUD / Party mode's rows / the compass as the scenes' schematic boxes) and over it the app's layers drawn by the
REAL views (SingleVisionShotsTest: SINGLE_VISION_SHOTS=<OUT>/layers): BEFORE = the user's saved 1549 layout with the shipped look, AFTER =
the proposed layout and look. Each state: Explore, Combat, the Home menu open (after: the controller faded back, the game dimmed less),
a room (Bags), the chat zoomed, the map zoomed; then the home row's three replacements and the chat zoom's frames from its own box.

    python -B tools/render_single_vision.py [OUT_DIR]        (default C:/dsf-work/r1550-shots/single-polish)

Writes before_*.png / after_*.png (1920 x 1080), homerow_*.png, zoom_strip.png, menu_strip.png and vision_sheet.png. Needs lupa, PIL."""
import json
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
OUT = sys.argv[1] if len(sys.argv) > 1 else "C:/dsf-work/r1550-shots/single-polish"
sys.argv = sys.argv[:1] + [OUT]
import render_single_play as rsp  # noqa: E402

rsp.OUT = OUT
rsp.rtc.OUT = OUT
LAYERS = os.path.join(OUT, "layers")
W, H = 1920, 1080
BOXES = json.load(open(os.path.join(LAYERS, "boxes.json"), encoding="utf-8")) if os.path.exists(os.path.join(LAYERS, "boxes.json")) else {}

# the Wings' wire (SingleLayout.Wings.wire: 20 = the add-on's own; spread / 16, lift / 8, scale / 0.025): Home's three, then Combat's
WIRE = {
    "before": [20 - 8, 20 - 11, 20, 20, 20, 20],     # the user's: Home spread -128, lift -88; Combat 0 / 0
    "after": [20 - 8, 20 - 5, 20, 20, 20, 20],       # proposed: Home spread -128 (theirs), lift -40 (the fight's line); Combat 0 / 0
}
# the game's dim and the controller's alpha per state (SingleVision; before = the shipped SingleLook.DIM_PANEL 0.55, the Wings as they are)
DIM = {"before": {"menu": 0.55, "room": 0.55, "zoom": 0.55}, "after": {"menu": 0.30, "room": 0.40, "zoom": 0.40}}
CTRL = {"before": {"menu": 1.0, "room": 1.0, "zoom": 1.0}, "after": {"menu": 0.30, "room": 0.18, "zoom": 0.18}}


def scene(which, fight=False, cast=None):
    L, G, tick = rsp.scene(party=True, fight=fight, cast=cast, dur=2.5)
    w = WIRE[which]
    L.execute("WP = { %s }\nWowCompanion.padMap.wingsPlace = function() return WP end" % ", ".join(str(v) for v in w))
    tick(70 if fight else 40)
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


def layer(which, name):
    p = os.path.join(LAYERS, which, name + ".png")
    if not os.path.exists(p):
        print("  (no layer %s)" % p)
        return Image.new("RGBA", (W, H), (0, 0, 0, 0))
    return Image.open(p).convert("RGBA")


def crop_to(img, boxes):
    """only [boxes] (l, t, r, b) of [img]"""
    m = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(m)
    for b in boxes:
        if b:
            d.rectangle(tuple(b), fill=255)
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out


def game(which, fight=False, hud=None, cast=None):
    """the game, the scene's schematic pieces (no HUD bars out of fights), the Wings on their own layer"""
    L, G = scene(which, fight, cast)
    parts0 = rsp.twm.drawn_parts
    if not (fight if hud is None else hud):
        rsp.twm.drawn_parts = lambda g: [p for p in parts0(g) if p[0] != "bars"]
    try:
        img = rsp.draw_top(G, L, None, wings=False, labels=False)
    finally:
        rsp.twm.drawn_parts = parts0
    return img, wings_layer(G)


def play(which, name, fight=False):
    img, wings = game(which, fight, cast="Frostbolt" if fight else None)
    img.alpha_composite(wings)
    img.alpha_composite(layer(which, name))
    return img


def over(which, kind, name, extra=None):
    """a menu / a room / a zoom over the game: the game, the controller faded (after), the dim, then our window"""
    img, wings = game(which)
    corners = crop_to(layer(which, "corners"), [BOXES.get(which, {}).get("corners", {}).get(k) for k in ("btn_l", "btn_r")])
    a = CTRL[which][kind]
    if which == "after":
        # the controller steps back: the Wings and our corner buttons at the state's alpha (a soft blur: out of focus behind the menu)
        wings = fade(wings.filter(ImageFilter.GaussianBlur(1.2)), a)
        corners = fade(corners, a)
        img.alpha_composite(wings)
        img.alpha_composite(corners)
    else:
        img.alpha_composite(wings)                     # as shipped: the Wings stay as they are under the dim; the docks are gone
    img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * DIM[which][kind]))))
    if extra is not None:
        img.alpha_composite(extra)
    img.alpha_composite(layer(which, name))
    return img


def save(img, name, half=False):
    os.makedirs(OUT, exist_ok=True)
    p = os.path.join(OUT, name)
    (img.resize((W // 2, H // 2), Image.LANCZOS) if half else img).convert("RGB").save(p)
    print(p)
    return p


def font(n):
    return rsp.font(n)


def tile(img, w, h, title, sub=""):
    t = Image.new("RGBA", (w, h + 64), (20, 18, 16, 255))
    t.alpha_composite(img.convert("RGBA").resize((w, h), Image.LANCZOS), (0, 64))
    d = ImageDraw.Draw(t)
    d.text((10, 6), title, fill=(240, 226, 190), font=font(24))
    d.text((10, 36), sub, fill=(190, 200, 190), font=font(17))
    return t


def main():
    os.makedirs(OUT, exist_ok=True)
    shots = {}
    for which in ("before", "after"):
        s = {}
        s["explore"] = play(which, "explore")
        s["combat"] = play(which, "combat", fight=True)
        s["menu"] = over(which, "menu", "menu_home")
        s["room"] = over(which, "room", "room_bags")
        s["chat"] = over(which, "zoom", "zoom_chat")
        s["map"] = over(which, "zoom", "zoom_map")
        for k, v in s.items():
            save(v, "%s_%s.png" % (which, k))
        shots[which] = s
    # the home row's replacements (after): the docks with the bar shut, the option's layer over them
    rows = {}
    for st in ("hub", "dock", "arc"):
        img = play("after", "explore_shut")
        img.alpha_composite(layer("after", "homerow_" + st))
        rows[st] = img
        save(img, "homerow_%s.png" % st)
    # the frame strips: the chat zoom from its own box; the Home menu's row rising out of the swirl
    zs = []
    base_img, wings = game("after")
    for g in (0, 25, 50, 75, 100):
        k = g / 100.0
        img = base_img.copy()
        img.alpha_composite(fade(wings, 1.0 - (1.0 - CTRL["after"]["zoom"]) * k))
        # the other docks fade where they stand (the chat itself is the zooming piece: its own frames carry it)
        ch = BOXES.get("after", {}).get("corners", {}).get("chat")
        rest = layer("after", "corners")
        if ch:
            ImageDraw.Draw(rest).rectangle(tuple(ch), fill=(0, 0, 0, 0))
        img.alpha_composite(fade(rest, 1.0 - k))
        img.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * DIM["after"]["zoom"] * k))))
        img.alpha_composite(layer("after", "zoomchat_%03d" % g))
        zs.append(tile(img, 640, 360, "%d %%" % g, "%d ms of 240" % int(240 * k)))
    strip = Image.new("RGBA", (sum(t.width for t in zs) + 8 * (len(zs) - 1), zs[0].height), (12, 12, 12, 255))
    x = 0
    for t in zs:
        strip.alpha_composite(t, (x, 0))
        x += t.width + 8
    save(strip, "zoom_strip.png")
    ms = []
    for f in (0, 60, 120):
        img = over("after", "menu", "menu_rise_%03d" % f)
        ms.append(tile(img, 640, 360, "Home menu, %d ms" % f, "the row rises out of the swirl button"))
    ms.append(tile(shots["after"]["menu"], 640, 360, "Home menu, 200 ms", "landed: the controller stepped back"))
    mstrip = Image.new("RGBA", (sum(t.width for t in ms) + 8 * (len(ms) - 1), ms[0].height), (12, 12, 12, 255))
    x = 0
    for t in ms:
        mstrip.alpha_composite(t, (x, 0))
        x += t.width + 8
    save(mstrip, "menu_strip.png")

    # ---- the sheet: BEFORE | AFTER per state, then the home row's options, then the strips
    TW, TH = 960, 540
    rows_def = [
        ("explore", "Explore (out of combat)", "theirs: home row band, the cast bar on the chat, mixed text 17-30 px",
         "one glass, one ink edge, text 26 / 22; no home row; the cast bar beside its button"),
        ("combat", "Combat", "theirs: map / quest misaligned, the swirl at the centre",
         "a calm Home: pieces shrink in place; the Wings on the fight's line"),
        ("menu", "Home menu open", "dim 0.55, the Wings as they are",
         "dim 0.30; the Wings and corner buttons step back to 30 %"),
        ("room", "A room open (Bags)", "the saved 824 px stage is narrower than Bags' 16:9 page: it throws (drawn as the plain page)",
         "a 16:9 room takes the full-width stage (16..1904); a page room the 960 one; controller at 18 %"),
        ("chat", "Chat zoomed", "lands on the stage, but zooms toward the centred panel",
         "zooms from the chat's own box to the stage it lands on (frames below)"),
        ("map", "Map zoomed", "Home's bottom-screen page in a 1240 panel, its row and all",
         "the map itself, wide on the same stage"),
    ]
    tiles = []
    for key, title, sb, sa in rows_def:
        tiles.append((tile(shots["before"][key], TW, TH, "BEFORE - " + title, sb), tile(shots["after"][key], TW, TH, "AFTER - " + title, sa)))
    opt = [tile(rows[k], 640, 360, t, s) for k, t, s in (
        ("hub", "Home row option 1 - Swirl hub (recommended)", "no resting row; XP ring on the swirl; the menu rises out of it"),
        ("dock", "Option 2 - Slim dock", "a glass dock grows left out of the swirl, out of fights"),
        ("arc", "Option 3 - Corner arc", "the rooms on a quarter arc round the swirl"))]
    gut = 12
    sw = 2 * TW + gut
    sh = 90 + len(tiles) * (TH + 64 + gut) + (360 + 64 + gut) + 2 * (int(strip.height * sw / strip.width) + gut) + 20
    sheet = Image.new("RGBA", (sw, sh), (10, 10, 10, 255))
    d = ImageDraw.Draw(sheet)
    d.text((14, 12), "Single screen mode - the top-screen vision (proposed)", fill=(250, 236, 196), font=font(40))
    d.text((14, 58), "left: the user's saved 1549 layout as shipped  |  right: the proposed design system, the same real views (docs/SINGLE_SCREEN_VISION.md)",
           fill=(200, 205, 195), font=font(20))
    y = 90
    for a, b in tiles:
        sheet.alpha_composite(a, (0, y))
        sheet.alpha_composite(b, (TW + gut, y))
        y += TH + 64 + gut
    x = 0
    ow = (sw - 2 * gut) // 3
    for t in opt:
        sheet.alpha_composite(t.resize((ow, int(t.height * ow / t.width)), Image.LANCZOS), (x, y))
        x += ow + gut
    y += int((360 + 64) * ow / 640) + gut
    for s2 in (strip, mstrip):
        r = s2.resize((sw, int(s2.height * sw / s2.width)), Image.LANCZOS)
        sheet.alpha_composite(r, (0, y))
        y += r.height + gut
    sheet = sheet.crop((0, 0, sw, y))
    save(sheet, "vision_sheet.png")
    if rsp.rtc.STANDIN:
        print("stand-ins (art the root lacks): %s" % ", ".join(rsp.rtc.STANDIN))


if __name__ == "__main__":
    main()

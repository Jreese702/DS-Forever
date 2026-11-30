"""The top screen's Nintendo bar with a SPELL RADIAL's command on ZL + Down (Radial.lua q9, PadMap m210, ActionBar nbar37), BEFORE and
AFTER: the REAL ActionBar.lua under test_nintendo_bar's stub game, the bar ticked, each button's picture drawn with the real icons
(icons.pak of CLOCK_ART_ROOT). BEFORE = the 1.0.44 ActionBar (git HEAD~ or RADIAL_BEFORE_ADDONS) fed the view the 1.0.44 PadMap sent
(the command's book, no spell); AFTER = this tree's ActionBar fed the m210 view (the radial's shown spell `sid` and its icon).

    python tools/render_radial_topbar.py OUT_DIR
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_nintendo_bar as tnb  # noqa: E402
from test_hold_wings import Pak, ART  # noqa: E402

BOOK, HW = 133741, 136052            # the command's own icon (inv_misc_book_09); Healing Wave, the radial's pick


def bar_state(ab_path, view):
    tnb.AB = ab_path
    L = tnb.boot()
    G = L.globals()
    L.execute('PADMAP[2] = PADMAP[2] or {}; PADMAP[2][4] = ' + view)
    WC = G.WowCompanion
    G.ROWS["uisw"](None, 35)                                  # the Nintendo bar on (Hub's switch, as test_nintendo_bar.render)
    G.LT, G.RT, G.COMBAT = True, False, False
    WC.nbar.set = 0
    WC.nbar.tick(0.25)
    out = []
    for p in range(1, 9):
        sh = WC.nbar.shown[p]
        out.append((sh.kind if sh else None, sh.icon if sh else None, sh.id if sh else None))
    return out


def draw(state, title, path, pak):
    from PIL import Image, ImageDraw, ImageFont
    W, H, B = 760, 200, 72
    img = Image.new("RGB", (W, H), (28, 32, 30))
    d = ImageDraw.Draw(img)
    try:
        font = ImageFont.truetype("arialbd.ttf", 16); small = ImageFont.truetype("arial.ttf", 12)
    except Exception:
        font = small = ImageFont.load_default()
    d.text((14, 10), title, fill=(255, 230, 160), font=font)
    names = ["Left", "Up", "Right", "Down", "X", "Y", "B", "A"]
    for i, (kind, icon, sid) in enumerate(state):
        x0 = 14 + i * (B + 20); y0 = 60
        d.rectangle([x0, y0, x0 + B, y0 + B], fill=(10, 10, 10), outline=(150, 130, 70) if i == 3 else (70, 62, 40), width=3)
        im = pak.get(icon) if isinstance(icon, (int, float)) and icon else None
        if im is not None:
            img.paste(im.resize((B - 8, B - 8)), (x0 + 4, y0 + 4), im.resize((B - 8, B - 8)))
        d.text((x0, y0 + B + 6), "ZL+" + names[i], fill=(220, 220, 220), font=small)
        d.text((x0, y0 + B + 22), "%s %s" % (kind or "-", int(sid) if sid else ""), fill=(255, 210, 120) if i == 3 else (150, 150, 150), font=small)
    img.save(path)
    return path


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "build", "radial-icons")
    os.makedirs(out, exist_ok=True)
    pak = Pak(os.path.join(ART, "icons.pak"))
    before_ab = os.environ.get("RADIAL_BEFORE_ADDONS")
    before_ab = os.path.join(before_ab, "WowCompanion", "ActionBar.lua") if before_ab else None
    after_ab = os.path.join(tnb.ADDONS, "WowCompanion", "ActionBar.lua")
    old_view = '{ kind = "command", key = "DSSRADIAL", n = "Spell Radial", i = %d }' % BOOK
    new_view = '{ kind = "command", key = "DSSRADIAL", n = "Spell Radial", i = %d, sid = 331 }' % HW
    paths = []
    if before_ab:
        paths.append(draw(bar_state(before_ab, old_view), "Top bar, ZL held - BEFORE (1.0.44): radial 1 on ZL+Down shows the book",
                          os.path.join(out, "topbar_before.png"), pak))
    s = bar_state(after_ab, new_view)
    paths.append(draw(s, "Top bar, ZL held - AFTER: radial 1 on ZL+Down wears its picked spell (Healing Wave)",
                      os.path.join(out, "topbar_after.png"), pak))
    print("renders: " + ", ".join(paths))
    print("ZL+Down after:", s[3])


if __name__ == "__main__":
    main()

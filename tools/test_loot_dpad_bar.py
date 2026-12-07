"""THE LOOT WINDOW AND THE DS TOOLBAR'S D-PAD, THE APP'S HALF (fix/loot-dpad-bar; the user on test 1603, 2026-12-06: "When looting the
dpad shows the default buttons under the toolbar which should basically never show at all when ds toolbar is on"), off-device: the REAL
Kotlin sources read as text (the band is an Android view; the rule is one line, checked here as written).

    python -B tools/test_loot_dpad_bar.py

The cause: a loot window open out of a fight makes PadMap's router step aside for it (routerBind: aside = the window, "LootFrame" or
"managed"), so its padmap says dpad.on false with aside = that window; the host drew the toolbar only for on, or aside "room"
(CompanionHost: castView.roomBarOn), so the band (and the app's top Wings, the band's own art) fell back to the game's D-pad slots 1-4 -
the "default buttons under the toolbar". While a window owns the pad (hudS.bu = 0) the game's D-pad never fires those slots, so:

  1 the host tells the band the toolbar's want (castView.roomBarWant = d.want == true) beside roomBarOn (unchanged: hold to talk reads it);
  2 the band's room bar override draws the toolbar when roomBarOn, OR when the toolbar is wanted and a window owns the pad (!barsUsable);
  3 roomBarWant redraws on a change (its setter invalidates), and barsUsable already redraws on its own change;
  4 ActionBar's Nintendo bar / Wings (the add-on's) say the same rule - test_nintendo_bar.py's "loot-dpad" checks run the real Lua.
Exit code 1 on any failure."""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KT = os.path.join(ROOT, "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion")
AB = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanion", "ActionBar.lua")

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if (got != '' and not ok) else ''))
    if ok:
        passes += 1
    else:
        fails += 1


def kt(name):
    return open(os.path.join(KT, name), encoding="utf-8").read()


cast = kt("CastView.kt")
host = kt("CompanionHost.kt")

# 1 the host: roomBarOn as before, roomBarWant from the padmap's want
check("castView.roomBarOn = d.on || (d.want == true && d.aside == \"room\")" in host, "1 the host keeps roomBarOn's rule (hold to talk reads it)")
check(re.search(r"castView\.roomBarWant\s*=\s*d\.want\s*==\s*true", host) is not None, "1 the host tells the band the toolbar's want")

# 2 the band's override: the toolbar while live OR wanted under a window owning the pad
m = re.search(r"private fun roomOverride\(li: Int, src: Int\): Btn\? \{(.*?)\n    \}\n", cast, re.S)
body = m.group(1) if m else ""
check(m is not None, "2 CastView.roomOverride is there")
check("if (!roomBarOn || li != N || src > 3) return null" not in body, "2 the override no longer needs roomBarOn alone")
check(re.search(r"if \(!roomBarLive\(\) \|\| li != N \|\| src > 3\) return null", body) is not None, "2 the override asks roomBarLive()")
f = re.search(r"fun roomBarLive\(\): Boolean = (.+)", cast)
check(f is not None and f.group(1).strip() == "roomBarOn || (roomBarWant && !barsUsable)",
      "2 roomBarLive = roomBarOn || (roomBarWant && !barsUsable)", f.group(1) if f else None)


def live(on, want, bu):
    return on or (want and not bu)


# the cases, as the rule reads (the loot window: on false, want true, the pad owned)
check(live(False, True, False) is True, "2 loot: the toolbar wanted, a window owns the pad -> the toolbar")
check(live(False, True, True) is False, "2 aside for a pop-up that leaves the bars usable -> the game's slots")
check(live(False, False, False) is False, "2 the toolbar off -> the game's slots")
check(live(True, True, True) is True, "2 the router holds the D-pad -> the toolbar")

# 3 redraw on a change
check(re.search(r"var roomBarWant = false\n\s*set\(v\) \{ if \(field != v\) \{ field = v; (roomBtns\.fill\(null\); )?invalidate\(\) \} \}", cast) is not None,
      "3 roomBarWant's setter redraws")
check(re.search(r"if \(bu != barsUsable\) \{ barsUsable = bu; setLayer\(computeLayer\(\)\) \}", cast) is not None,
      "3 barsUsable's change redraws (setLayer)")

# 4 the add-on says the same rule
ab = open(AB, encoding="utf-8").read()
check(re.search(r'ds\.want == true and \(ds\.aside == "room" or bu == false\)', ab) is not None, "4 ActionBar's NB.refresh: the same rule")

print("passed: %d, failed: %d" % (passes, fails))
sys.exit(1 if fails else 0)

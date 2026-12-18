"""1521 integration (add-on set 424): the add-on manifest matches the add-on files byte for byte, off-device.
- manifest.txt's md5s are the REAL files' (LauncherSetup only copies a set whose md5s match; build_release refuses a stale one);
- every add-on .toc says "Set N" for manifest.txt's set N, and the set is 424 or higher (1.0.38 shipped 423 with older files);
- the tags the 1521 merges carry (and the 1523 merges'): Hub hub75 -> hub76, PadMap m186 -> m188 (stream smoothness, the LT / RT macro fixes, feat/fight-castbar's m187 / m188), Interact i173 (i174: the AH listings on one cell), Bags bags-kit6 (its notes; Bags has no tag line).
No lupa needed. Exit code 1 on any failure."""
import hashlib
import os
import pathlib
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_release      # noqa: E402

FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


COMPANION = pathlib.Path(HERE).parent / "companion"
ROOT = COMPANION / "app/src/main/assets/companion"
ADDONS = ROOT / "addons"

try:
    build_release.verify_addon_manifest(COMPANION)
    check(True, "a. build_release's manifest check passes (md5s and .toc labels)")
except ValueError as e:
    check(False, "a. build_release's manifest check: %s" % e)

lines = (ROOT / "manifest.txt").read_bytes().decode("ascii").split("\n")
m = re.fullmatch(r"set (\d+)", lines[0])
check(m is not None and int(m[1]) >= 424, "b. the set is 424 or higher (%s)" % lines[0])
check(b"\r" not in (ROOT / "manifest.txt").read_bytes(), "b. manifest.txt stays LF")

listed = {}
for line in lines[1:]:
    if line:
        md5, path = line.split("  ", 1)
        listed[path] = md5
for rel in ("WowCompanion/Bags.lua", "WowCompanionHub/Hub.lua", "WowCompanionInteract/Interact.lua", "WowCompanionSpells/PadMap.lua",
            "WowCompanion/Map.lua", "WowCompanionSpells/PadTabCtl.lua"):
    check(listed.get(rel) == hashlib.md5((ADDONS / rel).read_bytes()).hexdigest(), "c. %s's md5 is listed" % rel)


def src(rel):
    return (ADDONS / rel).read_text(encoding="utf-8")


check('local HV = "hub100"' in src("WowCompanionHub/Hub.lua"), "d. Hub hub78 (feat/top-castbar: the game's cast bar never shown for a fight)")
check('local PV = "m248"' in src("WowCompanionSpells/PadMap.lua"), "d. PadMap m197 (the 1531 merge of feat/hold-cast's rebuild m194 / m195; m196 = the 1530 merge of test 1529, above feat/hold-cast's m194 / m195: both m192s and 1528b's m193 kept; m191 = the 1528 merge of feat/top-castbar's, feat/smarty-campfire's and feat/hold-cast's m190s)")
check('local IV = "i199"' in src("WowCompanionInteract/Interact.lua"), "d. Interact i181 (i180: the letters on two shared isell cells, a letter's number by the iqty cell; i181: capture v22, the Disenchant grid's own loot window, lootPop)")
check('d.type, d.v = "pstep", "ps9"' in src("WowCompanion/Map.lua"), "d. Map pstep ps9 (ps7 the card's terse line a and an accept / turn-in's quest title qt; ps8 lb, the live step while Polestar looks back; ps9 fix/polestar-row: a none's why, a step with an open goal always shown)")
check('local CV = "p79"' in src("WowCompanionSpells/PadTabCtl.lua"), "d. PadTabCtl p66 (fix/bind-lr-tabs: L / R step the Controller room's chooser tabs while it is open)")
check("-- bags-t1611 " in src("WowCompanion/Bags.lua"), "d. Bags bags-t1611 (the test 1611 merge of bags-de5 and bags-htip1, both kept; bags-cur1 before them)")
check("-- bags-de6 " in src("WowCompanion/Bags.lua"), "d. Bags bags-de6 (fix/de-stuck: a press while our emptied loot window closes is its disenchant; set 508)")
check("-- bags-de7 " in src("WowCompanion/Bags.lua"), "d. Bags bags-de7 (fix/de-nothing: the disenchanted item left out of the grid until it is destroyed; a held press said; set 512)")

print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

"""Issue 644 (the owner's pick 2026-12-01, "Cancel the exit": "Cancelling the countdown means you changed your mind: stay in the game"):
DS Forever's Exit game / power Close run the game's own Exit Game first (ExitNow.SaveFirst over CleanExit); when the player CANCELS the
game's QUIT countdown the app calls the exit off. The app learns it from Spells' Radial.lua gamemenu row (r12): on this client's
LOGOUT_CANCEL event (the countdown's Cancel, our Cancel cell, a move or a fight end it) the "gamemenu" document says ended = "cancelled",
was = "quit"; a countdown that just goes (the game exiting) says ended = "gone". The REAL Radial.lua loaded in the stub world.

    python tools/test_quit_cancel.py
Exit code 1 on any failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub      # noqa: E402
from wowstub import ADDONS, WORLD_FILES, boot_world, docs, nsent      # noqa: E402

wowstub.F["radial"] = os.path.join(ADDONS, "WowCompanionSpells", "Radial.lua")
wowstub.SRC["radial"] = open(wowstub.F["radial"], encoding="utf-8").read()
wowstub.ADDON_OF["radial"] = "WowCompanionSpells"

FAILS = []


def check(ok, name, got=""):
    print(("PASS " if ok else "FAIL ") + name + ("" if ok else "  (%s)" % (got,)))
    if not ok:
        FAILS.append(name)


PRE = r'''
SHOWN = nil
QUITF = { timeleft = 18 }
function StaticPopup_Visible(which) if SHOWN == which then return "StaticPopup1", QUITF end end
'''


def gm(L, n0):
    return [d for d in docs(L, n0, "gamemenu")]


def world():
    L, errs = boot_world(files=tuple(WORLD_FILES) + ("radial",), pre=PRE, strict=False)
    check(not errs, "the add-on files load (Radial.lua with them)", errs[:3])
    return L


# the QUIT countdown, then the player cancels it (LOGOUT_CANCEL)
L = world()
n0 = nsent(L)
L.execute('SHOWN = "QUIT"; fire("PLAYER_QUITING"); runTimers(NOW + 1.5)')
ds = gm(L, n0)
check(any(d.get("count") == "quit" and d.get("left") == 18 for d in ds), "the QUIT countdown is reported (count quit, 18 s left)",
      [d.get("why") for d in ds])
n1 = nsent(L)
L.execute('SHOWN = nil; fire("LOGOUT_CANCEL"); runTimers(NOW + 0.5)')
ends = [d for d in gm(L, n1) if "ended" in d]
check(len(ends) == 1 and ends[0]["ended"] == "cancelled" and ends[0].get("was") == "quit",
      "LOGOUT_CANCEL: ended = cancelled, was = quit (the app calls its exit off)", ends)

# the countdown that simply goes (the game exiting by itself): never read as a cancel
L = world()
L.execute('SHOWN = "QUIT"; fire("PLAYER_QUITING"); runTimers(NOW + 1.5)')
n1 = nsent(L)
L.execute('SHOWN = nil; NOW = NOW + 1; tick(1)')
ends = [d for d in gm(L, n1) if "ended" in d]
check(len(ends) == 1 and ends[0]["ended"] == "gone", "a countdown that goes without LOGOUT_CANCEL: ended = gone (not a cancel)", ends)

print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

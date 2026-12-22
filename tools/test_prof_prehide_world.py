"""Professions p30 / Interact i186 (capture v24 preHide) END TO END: NO TOP-SCREEN FLASH. The user on test 1609 (2026-12-08): "The leather
working button works but it opens it on the top screen for like 3 seconds first". The REAL Professions.lua / Interact.lua / Bags.lua under
tools/wowstub.py's STRICT game, the world of tools/test_prof_space_world.py (its setup, shared), with the game's window closed at first:

  - a profession the GAME opens (the tap-to-cast bar, a pad binding, the Spellbook: all of them reach TRADE_SKILL_SHOW) while the room is
    not up: the game's ProfessionsFrame is at alpha 0 the moment it shows (no timer run, no document, no tap), in either order of the
    game's own handler and ours (our event first, or the window's OnShow first);
  - the app's room then takes (ctl page): it holds, the window stays dark, and its release brings it back as ever;
  - no take within the pre-hide's time (the app not there): the window comes back by itself;
  - the window closed before the take: it comes back at once (alpha 1 for the next open);
  - another holder letting go before the room's take (its N.unhide) never shows it (re-applied in the same call);
  - a fight: dark too (alpha only); not dark when the capture is not proven / trusted, for someone else's (linked) profession, or for a
    line the game does not list (the app does not follow those);
  - the room holding already while the game makes its window at this first open: dark at once too;
  - Interact's document says so (doc.pre), the capture's version is 24;
  - no game action (no CraftRecipe), no lockdown breach, no spied call, no Lua error.

    python -B tools/test_prof_prehide_world.py
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
_src = open(os.path.join(HERE, "test_prof_space_world.py"), encoding="utf-8").read()
exec(compile(_src.split("# ---------------------------------------------------------------- 1.")[0], "test_prof_space_world.py", "exec"))

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


CLOSED = PRE.replace('mkwin("ProfessionsFrame", true)', 'mkwin("ProfessionsFrame", false)')
assert CLOSED != PRE


def boot(trust=True, extra=''):
    L, errs = boot_world(files=FILES, pre=CLOSED + extra, login=LOGIN)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    if trust:
        L.execute('__IN.ACT.trust(); advance(1)')
    L.execute('advance(1)')
    return L


def alpha(L):
    return float(L.eval('ProfessionsFrame:GetAlpha()'))


def shown(L):
    return bool(L.eval('ProfessionsFrame:IsShown()'))


def game_opens(L, ours_first=True):
    """the game opens a profession: TRADE_SKILL_SHOW to every frame, and the game's own handler shows its window (no timer runs)"""
    if ours_first:
        L.execute('fire("TRADE_SKILL_SHOW"); ProfessionsFrame:Show()')
    else:
        L.execute('ProfessionsFrame:Show(); fire("TRADE_SKILL_SHOW")')


def game_closes(L):
    L.execute('ProfessionsFrame:Hide(); fire("TRADE_SKILL_CLOSE")')


# ---------------------------------------------------------------- 1. dark from the first frame, then the room's take holds it
L = boot()
check(L.eval('WowCompanion.capture.version') >= 24, "the capture is version 24 or later (preHide)", L.eval('WowCompanion.capture.version'))
check(alpha(L) == 1.0 and not shown(L), "before: the game's window closed, alpha 1", (alpha(L), shown(L)))
game_opens(L, ours_first=True)
check(shown(L) and alpha(L) == 0.0, "THE GAME OPENS IT (our event first): dark at once, before any timer or document", (shown(L), alpha(L)))
check(holder(L) is None, "... the controller untouched (nobody holds)", holder(L))
L.execute('advance(1.5)')
check(alpha(L) == 0.0, "1.5 s later, the app not there yet: still dark", alpha(L))
rtap(L, "prof", slot(L, "profctl", "page"))
check(holder(L) == 'professions', "the app's room takes (ctl page): it holds", holder(L))
L.execute('advance(8)')
check(alpha(L) == 0.0, "held: dark, past the pre-hide's time (the take's own hide)", alpha(L))
idoc = last(L, 'interact')
check((idoc.get('pre') or {}).get('n', 0) >= 1 and (idoc.get('pre') or {}).get('e') in (None, 'taken'), "Interact's document: doc.pre (n, the end)", idoc.get('pre'))
rtap(L, "prof", slot(L, "profctl", "free"))
# Interact i203: still open, its room gone (a pick in Bags, a lost close): dark while the app may close it, then the player's to see
check(holder(L) is None and shown(L) and alpha(L) == 0.0, "the room lets go with its window still open: dark for a moment", (holder(L), alpha(L)))
L.execute('advance(22)')
check(holder(L) is None and alpha(L) == 1.0, "... nobody closed it: the window comes back", (holder(L), alpha(L)))
check(crafts(L) == 0, "no game action (no craft)", crafts(L))
check(clean(L) == {}, "no lockdown breach, no spied call, no handle / snippet / Lua error", clean(L))

# ---------------------------------------------------------------- 2. the window's OnShow first (the game's handler before ours)
L = boot()
game_opens(L, ours_first=False)
check(alpha(L) == 0.0, "the game's handler first (its window's OnShow before our event): dark at once", alpha(L))
game_closes(L)
check(alpha(L) == 1.0, "closed before the room took it: back at once (alpha 1 for the next open)", alpha(L))
game_opens(L, ours_first=False)
check(alpha(L) == 0.0, "opened again: the hook still darkens it", alpha(L))
check(clean(L) == {}, "no Lua error (2)", clean(L))

# ---------------------------------------------------------------- 3. no take: back by itself
L = boot()
game_opens(L)
L.execute('advance(3)')
check(alpha(L) == 0.0, "3 s, no take: still dark (the app's round trip)", alpha(L))
L.execute('advance(5)')
check(alpha(L) == 1.0 and shown(L), "no take within its time (the app not there): the window comes back by itself", (alpha(L), shown(L)))
check(clean(L) == {}, "no Lua error (3)", clean(L))

# ---------------------------------------------------------------- 4. another holder lets go before the room's take: never shown
L = boot()
L.execute('OTHER = WowCompanion.capture.take("calendar", { press = function() end, hide = {} })')
check(holder(L) == 'calendar', "another room holds", holder(L))
game_opens(L)
check(alpha(L) == 0.0, "the game opens a profession under it: dark", alpha(L))
L.execute('SEEN1 = false; local f = ProfessionsFrame; local raw = f.SetAlpha; f.SetAlpha = function(self, a) raw(self, a); '
          'if a > 0 then SEEN1 = true end end; WowCompanion.capture.release("calendar"); f.SetAlpha = raw')
check(alpha(L) == 0.0 and L.eval('SEEN1') is False, "that room lets go (its N.unhide): never lit during the release, dark after it",
      (alpha(L), L.eval('SEEN1')))
rtap(L, "prof", slot(L, "profctl", "page"))
check(holder(L) == 'professions' and alpha(L) == 0.0, "the room takes: dark", (holder(L), alpha(L)))
check(clean(L) == {}, "no Lua error (4)", clean(L))

# ---------------------------------------------------------------- 5. a fight: dark (alpha only)
L = boot()
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')     # (the game's order: the event, then the lockdown)
game_opens(L)
check(alpha(L) == 0.0, "IN A FIGHT: dark too (alpha only)", alpha(L))
check(clean(L) == {}, "no lockdown breach in the fight, no Lua error (5)", clean(L))

# ---------------------------------------------------------------- 6. the gates: not proven, someone else's, not listed
L = boot(trust=False)
game_opens(L)
check(alpha(L) == 1.0, "the capture not proven / trusted: the game keeps its window", alpha(L))
L = boot(extra='C_TradeSkillUI.IsTradeSkillLinked = function() return true end\n')
game_opens(L)
check(alpha(L) == 1.0, "someone else's (linked) profession: not darkened (the app does not follow it)", alpha(L))
L = boot(extra='function GetProfessions() return nil end\n')
game_opens(L)
check(alpha(L) == 1.0, "a line the game does not list: not darkened", alpha(L))
check(clean(L) == {}, "no Lua error (6)", clean(L))

# ---------------------------------------------------------------- 7. the room holds, and the game makes its window only now: the first
# profession of a session, opened from the room (the pre-hide steps aside for a room that holds). Dark as well - it was before Interact
# i203 too (the room takes again on TRADE_SKILL_SHOW); here so that it stays so (tools/test_room_first_open_world.py has the other rooms)
LATE = CLOSED.replace('mkwin("ProfessionsFrame", false)', 'rawset(_G, "ProfessionsFrame", false); rawset(_G, "ProfessionsFrameCloseButton", false)')
assert LATE != CLOSED
L, errs = boot_world(files=FILES, pre=LATE, login=LOGIN)
L.execute('LOADERRS = {}; __IN.ACT.trust(); advance(2)')
rtap(L, "prof", slot(L, "profctl", "hold"))
if holder(L) != 'professions':
    rtap(L, "prof", slot(L, "profctl", "page"))
check(holder(L) == 'professions' and not errs, "(7) the room holds before the game has made its window", (holder(L), errs))
L.execute('rawset(_G, "ProfessionsFrame", nil); rawset(_G, "ProfessionsFrameCloseButton", nil); mkwin("ProfessionsFrame", false); '
          'fire("ADDON_LOADED", "Blizzard_Professions"); ProfessionsFrame:Show(); fire("TRADE_SKILL_SHOW")')
check(shown(L) and alpha(L) == 0.0, "(7) the game makes and shows it at this first open: dark at once", (shown(L), alpha(L)))
L.execute('advance(10)')
check(alpha(L) == 0.0, "(7) ... and it stays dark while the room holds", alpha(L))
check(clean(L) == {}, "no Lua error (7)", clean(L))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

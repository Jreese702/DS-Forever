"""THE GAME'S BUTTON LEGEND STAYS HIDDEN (ActionBar lg1, Interact i206), the REAL add-on files under tools/wowstub.py's STRICT game.

The owner, 2026-12-23: "Also the controller tips is showing in the top left again. Is that a mistake?" GamepadPersistentInputLegend (top left of
the game's screen) had two writers: the controller bars' switch, and every room / NPC window, which kept the alpha it found and put it back.
Hidden by the switch while a room held, it came back with the room's end, and the switch still read "hidden": nothing put it away again.

  1. a login with a room touched before the app's restore tap: hidden, and still hidden after the room;
  2. Controller UI hidden while a room or an NPC window holds (Dynamic: Home shown before the room has let go);
  3. ... shown meanwhile: it is there after the room, and not over it;
  4. the Nintendo bar chosen meanwhile;
  5. another writer's alpha while it is hidden: 0 again at once; while it is shown: theirs stays;
  6. shown by the player's choice: a room hides it for its own time and gives back what it found, another add-on's 0 too;
  7. a plain PC session, and one with nothing hidden: its alpha is never written; the goodbye gives it back;
  8. in a fight too, no lockdown breach, no spied call, no Lua error.

    python -B tools/test_legend_hidden.py
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
# the world, the rooms and the app's taps: test_stream_goodbye.py's, up to its first case
_src = open(os.path.join(HERE, "test_stream_goodbye.py"), encoding="utf-8").read()
exec(compile(_src[_src.index('"""\n', 10) + 4:_src.index("# ---------------------------------------------------------------- A / B / C")], "goodbye", "exec"))

LG = "GamepadPersistentInputLegend"
BAR = "GamepadMainActionBarFrame"
HUD, NPC = 2, 16                                                         # the layout bits: the controller bars, the game's windows
SPYLG = FRAMES + r"""
LGW = 0
do local lg = GamepadPersistentInputLegend; local set = lg.SetAlpha
   rawset(lg, "SetAlpha", function(self, a) LGW = LGW + 1; return set(self, a) end) end
"""
bad = {}


def lg(L):
    return alpha(L, LG)


def start(driven=True, more=""):
    L = world(kept=KEPT, driven=False, more=SPYLG + more)
    L.execute(MORE)
    L.execute(TIME)
    if driven:
        L.execute('WowCompanion.hello("restore"); advance(1)')
    return L


def go(L, room):
    for (row, col, wait) in steps(L, room):
        tap(L, row, col, wait or 0.05)
    L.execute('advance(1)')


def leave(L):
    L.execute('WowCompanion.capture.release(WowCompanion.capture.state().holder, "B"); advance(1)')


def done(L):
    for k, v in clean(L).items():
        bad.setdefault(k, []).extend(v)


# ---------------------------------------------------------------- 1. the login
for room in ("character", "spellbook", "bags"):
    L = start()
    tap(L, "ui", HUD + NPC, 0.5)                                          # last session's choice, kept per character
    keep = L.eval('(function() for k, m in pairs(WowCompanionDB.hubLy) do return k .. "=" .. m.mask end end)()').split("=")
    L = start(driven=False)
    L.execute('WowCompanionDB.hubLy = { ["%s"] = { mask = %s } }' % tuple(keep))
    go(L, room)
    was = holder(L)
    tap(L, "ui", 34, 1)                                                   # the app's one restore tap
    mid = lg(L)
    leave(L)
    L.execute('advance(5); tick(1)')
    check(was and mid == 0 and lg(L) == 0 and alpha(L, BAR) == 0 and L.eval('WowCompanion.hudHidden') is True,
          "1. %s touched before the restore tap: the legend stays hidden after the room" % room, (was, mid, lg(L), alpha(L, BAR)))
    done(L)

# ---------------------------------------------------------------- 2. hidden while somebody holds
for what in ("character", "map", "gossip"):
    L = start()
    tap(L, "ui", NPC, 0.5)
    if what == "gossip":
        L.execute(OVER["gossip"][0] + '; advance(1)')
    else:
        go(L, what)
    was = (holder(L), lg(L))
    tap(L, "ui", HUD + NPC, 0.5)
    if what == "gossip":
        L.execute(OVER["gossip"][1] + '; advance(1)')
    else:
        leave(L)
    check(was[0] and was[1] == 0 and lg(L) == 0, "2. the controller bars hidden while %s holds: the legend stays hidden after it" % what, (was, lg(L)))
    # ------------------------------------------------------------ 3. and shown
    if what != "gossip":
        L = start()
        tap(L, "ui", HUD + NPC, 0.5)
        go(L, what)
        mid = holder(L) and lg(L)
        tap(L, "ui", NPC, 0.5)
        mid = (mid, lg(L))
        leave(L)
        check(mid == (0, 0) and lg(L) == 1 and alpha(L, BAR) == 1, "3. shown while %s holds: not over the room, there after it" % what, (mid, lg(L)))
    done(L)

# ---------------------------------------------------------------- 4. the Nintendo bar
L = start()
tap(L, "ui", NPC, 0.5)
go(L, "character")
L.execute('WowCompanion.nbarSet(true); advance(0.2)')
leave(L)
check(lg(L) == 0, "4. the Nintendo bar chosen while a room holds: the legend stays hidden", lg(L))
L.execute('WowCompanion.nbarSet(false); advance(0.2)')
check(lg(L) == 1, "4. the game's bar again: its legend too", lg(L))

# ---------------------------------------------------------------- 5. another writer
L = start()
tap(L, "ui", HUD + NPC, 0.5)
L.execute(LG + ':SetAlpha(1)')
a = lg(L)
L.execute('COMBAT = true; ' + LG + ':SetAlpha(0.4)')
b = lg(L)
L.execute('COMBAT = false; ' + LG + ':Show(); advance(1)')
check((a, b, lg(L)) == (0, 0, 0), "5. another writer's alpha while hidden: 0 again at once, in a fight too", (a, b, lg(L)))
tap(L, "ui", NPC, 0.5)
L.execute(LG + ':SetAlpha(0.4); advance(5)')
check(lg(L) == 0.4, "5. shown: another writer's alpha stays", lg(L))
done(L)

# ---------------------------------------------------------------- 6. shown by choice
for own in (1, 0):
    L = start()
    L.execute(LG + ':SetAlpha(%d)' % own)
    tap(L, "ui", NPC, 0.5)
    go(L, "character")
    mid = lg(L)
    leave(L)
    check(mid == 0 and lg(L) == own, "6. shown (its alpha was %d): away for the room's time, then what it was" % own, (mid, lg(L)))
    done(L)

# ---------------------------------------------------------------- 7. never written without a reason
L = start(driven=False)
L.execute('play(120); fire("PLAYER_ENTERING_WORLD", false, false); advance(5)')
check(L.eval('LGW') == 0, "7. a plain PC session: the legend's alpha is never written", L.eval('LGW'))
L.execute('WowCompanion.hello("restore"); advance(1)')
tap(L, "ui", NPC, 0.5)
L.execute('play(120)')
check(L.eval('LGW') == 0 and lg(L) == 1, "7. the app there, nothing hidden: never written", L.eval('LGW'))
tap(L, "ui", HUD + NPC, 0.5)
n = L.eval('LGW')
L.execute('play(600)')
check(L.eval('LGW') == n and lg(L) == 0, "7. hidden: written once, not again and again", (n, L.eval('LGW')))
go(L, "character")
bye(L)
check(lg(L) == 1 and idle(L), "7. the goodbye gives it back, a room open or not", lg(L))
done(L)

check(bad == {}, "8. no lockdown breach, no spied call, no Lua error", bad)
print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

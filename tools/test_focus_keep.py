"""The app's quest pick stays the game's focus (WowCompanionQuests/Quests.lua q73), off-device under test_untrack_unfocus's stub game.

    python tools/test_focus_keep.py

The user, 2026-11-30: "For some reason my game is struggling with focusing the quests that I am trying to focus". The game
super-tracks a quest on its own on an objective update or an accept (PolestarFocusSync's note), so a pick the app made jumped back.
Checks: a pick (qpick + qact 2) holds through the game's own flip that comes with a quest event (a kill's QUEST_LOG_UPDATE, an
accept), right after the pick too; quick successive picks end on the last; a flip with no quest event near it (the player's own
choice in the game) is theirs and ends the hold; at most KEEP_MAX restores a minute; never while a route pin of ours stands or the
player's own pin is tracked; an unfocus / an untrack ends the hold; a turn-in's none is never brought back. Needs lupa."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_untrack_unfocus as T                     # noqa: E402  (the stub game and the real files)

check = T.check
QUESTS = T.QUESTS


def fresh(focus=101):
    L, s = T.fresh(focus)
    L.execute('function settle(dt) NOW = NOW + (dt or 0.5); runTimers(NOW) end')
    return L, s


def pick(L, s, qid):
    T.tap(L, "qpick", s[qid]); T.tap(L, "qact", 2)


def flip(L, to, event=None):
    """the game's own super-track change to [to], with quest event [event] just before it (None: no quest event near it)"""
    if event:
        L.execute('fire("%s")' % event)
    L.execute('FOCUS = %d; fire("SUPER_TRACKING_CHANGED")' % to)
    L.execute('settle(0.5)')


def focus(L):
    return int(L.eval('FOCUS'))


# 1. a pick, then a kill updates another quest and the game super-tracks that one: the pick comes back
L, s = fresh(101)
pick(L, s, 102)
check(focus(L) == 102, "the pick lands", focus(L))
L.execute('settle(5)')
flip(L, 101, "QUEST_LOG_UPDATE")
check(focus(L) == 102, "the game's auto-track on an objective update: the pick is kept", focus(L))

# 2. a pick right after an accept: the game's auto-track of the new quest comes 0.3 s behind the pick
L, s = fresh(101)
L.execute('LOG[#LOG + 1] = { id = 104, title = "D" }; WATCH[104] = true')
s = T.slots(L)
L.execute('fire("QUEST_ACCEPTED", 104)')
pick(L, s, 102)
L.execute('NOW = NOW + 0.3')
flip(L, 104, None)                                   # (the accept's event is 0.3 s old: still near)
check(focus(L) == 102, "a pick right after an accept is kept against the accept's auto-track", focus(L))

# 3. quick successive picks: the last one is the one kept
L, s = fresh(101)
pick(L, s, 102)
L.execute('NOW = NOW + 0.45')
pick(L, s, 103)
L.execute('settle(1)')
flip(L, 102, "QUEST_LOG_UPDATE")
check(focus(L) == 103, "two quick picks: the second holds, even against a flip to the first", focus(L))

# 4. a flip with NO quest event near it is the player's own choice in the game: theirs, and the hold ends
L, s = fresh(101)
pick(L, s, 102)
L.execute('settle(10)')
flip(L, 103, None)
check(focus(L) == 103, "a change with no quest event near it: the player's choice stays", focus(L))
L.execute('settle(5)')
flip(L, 101, "QUEST_LOG_UPDATE")
check(focus(L) == 101, "... and the hold has ended (nothing to keep any more)", focus(L))

# 5. never a fight: at most KEEP_MAX restores a minute
L, s = fresh(101)
pick(L, s, 102)
for i in range(6):
    L.execute('settle(2)')
    flip(L, 101, "QUEST_LOG_UPDATE")
n = int(L.eval('(WowCompanion.focusKeep and WowCompanion.focusKeep.n) or -1'))
check(focus(L) == 101 and n == 3, "at most 3 restores a minute, then the game's own stays", (focus(L), n))

# 6. a route pin of ours stands (Map.lua handles its own flips) / the player's own pin is tracked: never restored here
L, s = fresh(101)
pick(L, s, 102)
L.execute('settle(3); WowCompanion.routeWp.active = true; WowCompanion.routeWp.qid = 102')
flip(L, 101, "QUEST_LOG_UPDATE")
check(focus(L) == 101, "a route pin stands: left to Map.lua", focus(L))
L, s = fresh(101)
pick(L, s, 102)
L.execute('settle(3); ONPIN = true')
flip(L, 0, "QUEST_LOG_UPDATE")
check(focus(L) == 0 and L.eval('ONPIN') is True, "the player's own pin: never touched", (focus(L), L.eval('ONPIN')))

# 7. a turn-in's order (the focus goes to none first): never brought back; the quest leaving the log ends the hold
L, s = fresh(101)
pick(L, s, 102)
L.execute('settle(3)')
flip(L, 0, "QUEST_TURNED_IN")
check(focus(L) == 0, "a flip to none is never undone", focus(L))

# 8. an unfocus or an untrack from the app ends the hold
L, s = fresh(101)
pick(L, s, 102)
L.execute('settle(3)')
T.tap(L, "qpick", s[102]); T.tap(L, "qact", 39)
check(focus(L) == 0, "the app's unfocus clears it", focus(L))
L.execute('settle(3)')
flip(L, 103, "QUEST_LOG_UPDATE")
check(focus(L) == 103, "after an unfocus nothing is kept", focus(L))

check('local QV = "q74"' in open(QUESTS, encoding='utf-8').read(), "Quests.lua says q73")
print("ALL PASS" if T.fails == 0 else ("%d FAILED" % T.fails))
sys.exit(1 if T.fails else 0)

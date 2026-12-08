"""Issue 650 (1.0.45): "unable to keep a quest tracked longer than a few moments", off-device under test_untrack_unfocus's stub game
(the REAL Safety.lua, TapPad.lua and WowCompanionQuests/Quests.lua).

    python tools/test_quest_track_650.py
    QUESTS_LUA=<path to an older Quests.lua> python tools/test_quest_track_650.py     (the same checks on another copy)

The report: tracking from the game's quest log "does nothing at all"; tracking from the Map view "works for a few moments, then
reverts back to zero quests tracked"; with Polestar on, the manual pick was replaced by Polestar's step. Quests.lua q75 / q76 checks:
  1. the app's Track (qpick + qact 0: the Map room's A, the Quests room's Track, Home) puts a MANUAL watch on, as the game's own Track
     does - the bare AddQuestWatch(id) made an Automatic one, which the game takes back by itself; with the game taking its Automatic
     watches back, the quest the player tracked AND focused stays tracked and focused (the 1.0.45 file: zero tracked, zero focus);
  2. the player's own Track + focus in the GAME's quest log while an app pick is held (q73) is never set back to the app's pick
     (the 1.0.45 file put the old pick back: "nothing happens");
  3. the same while the held pick is the one the Polestar sync pushed (OPS.track by the app): the player's choice stays;
  4. the game taking back an Automatic watch of the quest the player focused never clears the focus (q72 acts on the player's own
     untrack only); the player's own untrack of a Manual watch in the game still clears it (q72 kept);
  5. q73 still answers the game's own auto-track (an objective update flipping to another quest): the pick is kept.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_untrack_unfocus as T                     # noqa: E402  (the stub game and the real files)

if os.environ.get("QUESTS_LUA"):
    T.QUESTS = os.environ["QUESTS_LUA"]
check = T.check

# the game taking back every Automatic watch by itself (as it does with the watches it put on), each with its own event
DROP_AUTO = r'''
function gameDropsAutomatic()
    local gone = {}
    for id, w in pairs(WATCH) do if w == 0 then gone[#gone + 1] = id end end
    for _, id in ipairs(gone) do WATCH[id] = nil; fire("QUEST_WATCH_LIST_CHANGED", id, false) end
    return #gone
end
function settle(dt) NOW = NOW + (dt or 0.5); runTimers(NOW) end
-- Map.lua's super-track tag (test66), as the real one: a change tagged within ST_BY_S is ours
WowCompanion.ST_BY_S = 1.5
function WowCompanion.stTag(by) WowCompanion.stBy, WowCompanion.stByAt = by, GetTime() end
function WowCompanion.stSource()
    if WowCompanion.stBy and GetTime() - (WowCompanion.stByAt or -100) <= WowCompanion.ST_BY_S then return WowCompanion.stBy end
    return "the game"
end
'''


def fresh(focus, watch):
    L = T.setup()
    L.execute(DROP_AUTO)
    L.execute('LOG = { {id = 101, title = "A"}, {id = 102, title = "B"}, {id = 103, title = "C"}, {id = 1033, title = "D"} }; '
              'WATCH = %s; FOCUS = %d; ONPIN = false' % (watch, focus))
    return L, T.slots(L)


def act(L, s, qid, col):
    T.tap(L, "qpick", s[qid]); T.tap(L, "qact", col)


def focus(L):
    return int(L.eval('FOCUS'))


def watch(L, qid):
    return L.eval('WATCH[%d]' % qid)


def main():
    # 1. the Map view's A on an untracked quest: Track, then Focus (HomeView.trackAndFocus: qact 0, then qact 2)
    L, s = fresh(0, '{ [101] = true }')
    act(L, s, 1033, 0)
    check(watch(L, 1033) is True, "the app's Track is a Manual watch (the game's own Track's kind)", watch(L, 1033))
    L.execute('settle(0.3)')
    act(L, s, 1033, 2)
    check(focus(L) == 1033, "the Focus lands", focus(L))
    L.execute('settle(5); gameDropsAutomatic(); settle(1)')
    check(watch(L, 1033) is True, "moments later the quest is still tracked (the game takes back only its own watches)",
          watch(L, 1033))
    check(focus(L) == 1033, "... and still focused", focus(L))
    doc = L.eval('(WowCompanion.collectQuests())')
    tracked = sorted(int(q.id) for q in doc.list.values() if q.watch is not None)
    check(1033 in tracked, "the quests document lists it tracked (the Map room's tracked=[...])", tracked)

    # 2. an app pick is held (q73), then the player tracks and focuses another quest in the GAME's quest log: theirs
    L, s = fresh(101, '{ [101] = true, [102] = true }')
    act(L, s, 102, 2)
    check(focus(L) == 102, "the app's pick lands", focus(L))
    L.execute('settle(4)')
    # the game's own Track (Manual) + its super-track, with the log's own update events around it
    L.execute('WATCH[103] = true; fire("QUEST_WATCH_LIST_CHANGED", 103, true); fire("QUEST_LOG_UPDATE"); '
              'FOCUS = 103; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(focus(L) == 103, "the player's own Track + focus in the game's quest log stays (not set back to the app's pick)",
          focus(L))
    L.execute('settle(3)')
    L.execute('fire("QUEST_LOG_UPDATE"); FOCUS = 101; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(focus(L) == 101, "... and the old hold is over (nothing is put back later either)", focus(L))

    # 3. the held pick was the Polestar sync's push (the app's OPS.track of the guide step's quest): the player's choice still wins
    L, s = fresh(0, '{ [101] = true, [102] = true }')
    act(L, s, 101, 2)                                  # (the sync's push goes through the same focus cells)
    L.execute('settle(6)')
    L.execute('WATCH[1033] = true; fire("QUEST_WATCH_LIST_CHANGED", 1033, true); fire("UNIT_QUEST_LOG_CHANGED", "player"); '
              'FOCUS = 1033; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(focus(L) == 1033, "the player's Track over a pushed guide step stays", focus(L))

    # 4. the game takes back an Automatic watch of the quest the player focused: the focus is the player's and stays
    L, s = fresh(102, '{ [101] = true, [102] = 0 }')
    L.execute('gameDropsAutomatic(); settle(1)')
    check(focus(L) == 102, "an Automatic watch the game took back never clears the player's focus", focus(L))
    # ... while the player's own untrack (a Manual watch) in the game's tracker still unfocuses it (q72)
    L, s = fresh(102, '{ [101] = true, [102] = true }')
    L.execute('WATCH[102] = nil; fire("QUEST_WATCH_LIST_CHANGED", 102, false)')
    check(focus(L) == 0, "the player's own untrack of the focused quest in the game still clears the focus (q72)", focus(L))
    # ... and the app's own untrack (X) as before
    L, s = fresh(102, '{ [101] = true, [102] = true }')
    act(L, s, 102, 1)
    check(focus(L) == 0 and watch(L, 102) is None, "the app's untrack: untracked and unfocused (q72)", (focus(L), watch(L, 102)))

    # 5. q73 still answers the game's own auto-track on an objective update (no tracker change by the player)
    L, s = fresh(101, '{ [101] = true, [102] = true, [103] = 0 }')
    act(L, s, 102, 2)
    L.execute('settle(5); fire("UNIT_QUEST_LOG_CHANGED", "player"); fire("QUEST_LOG_UPDATE"); '
              'FOCUS = 103; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(focus(L) == 102, "the game's auto-track to another quest: the app's pick is kept (q73)", focus(L))
    # ... and the game's AUTO-watch on that objective update (an Automatic add) is still the game's
    L, s = fresh(101, '{ [101] = true, [102] = true }')
    act(L, s, 102, 2)
    L.execute('settle(5); WATCH[103] = 0; fire("QUEST_WATCH_LIST_CHANGED", 103, true); fire("UNIT_QUEST_LOG_CHANGED", "player"); '
              'FOCUS = 103; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(focus(L) == 102, "the game's own auto-watch + auto-track: the pick is kept (q73)", focus(L))

    # 6. q76: the player's own pick in the game is told to the app (pk = {q, n}); ours and the game's auto-track are not
    def pk(L):
        d = L.eval('(WowCompanion.collectQuests())')
        p = d.pk
        return (int(p.q), int(p.n)) if p is not None else None
    L, s = fresh(101, '{ [101] = true, [102] = true }')
    act(L, s, 102, 2)                                  # the app's push (the Polestar sync's goes the same way)
    L.execute('settle(1)')
    check(pk(L) is None, "q76: the app's own focus push is not the player's pick", pk(L))
    L.execute('settle(4); WATCH[103] = true; fire("QUEST_WATCH_LIST_CHANGED", 103, true); fire("QUEST_LOG_UPDATE"); '
              'FOCUS = 103; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(pk(L) == (103, 1), "q76: the player's Track + focus in the game's quest log is told (pk)", pk(L))
    L.execute('settle(4); fire("UNIT_QUEST_LOG_CHANGED", "player"); FOCUS = 101; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(pk(L) == (103, 1), "q76: the game's own auto-track is not told", pk(L))
    L.execute('settle(5); FOCUS = 102; fire("SUPER_TRACKING_CHANGED"); settle(0.5)')
    check(pk(L) == (102, 2), "q76: a focus click in the game with no quest event near it is told", pk(L))

    if not os.environ.get("QUESTS_LUA"):
        check('local QV = "q78"' in open(T.QUESTS, encoding='utf-8').read(), "Quests.lua says q76")

    print("ALL PASS" if T.fails == 0 else ("%d FAILED" % T.fails))
    sys.exit(1 if T.fails else 0)


if __name__ == "__main__":
    main()

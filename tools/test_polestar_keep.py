"""pgk1, THE POLESTAR PROGRESS KEEPER (issue 644, the owner's ruling 2026-12-01, "Both": "everytime i log in my quest tracker is reset
back to last chapter so i have to hit marked done every time"). Map.lua's WC.pg.keep, the REAL file loaded under tools/wowstub.py with
test_polestar_tab.py's fake Polestar (its Engine, Guides, CharState):
- the mirror WowCompanionDB.pkeep[name-realm] = {g, t, k, o}: written only after the login's look, from Polestar's own CharState (read
  only: its "tick" marks and its `true` skips of the ACTIVE guide), always four values, o = 1 while the session runs, 0 at PLAYER_LOGOUT;
- the look, once a login, SETTLE_S after Polestar is there, out of combat, before pg3: a CLEAN last end (o = 0) or no mirror puts
  nothing back; an UNCLEAN one (o = 1) puts back what Polestar lost by its own Engine calls only - SetGuide (the mirrored guide, when
  Polestar came back on another one it still has, not done), ToggleGoal (a mirrored tick on a goal with no mark of any kind),
  Goto + Skip (a mirrored skip), the view back on the live step - and only ADDS (never an untick, an unskip, a reset); a guide Polestar
  no longer has: nothing; the answer {"type":"pkeep"} carries counts only, no name;
- never ns.Set, never a window call.
"""
import ast
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import boot, docs, nsent      # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))


def fake():
    # test_polestar_tab.py's fake Polestar, as it is (its FAKE string), so both tests drive the same Engine
    tree = ast.parse(open(os.path.join(HERE, "test_polestar_tab.py"), encoding="utf-8").read())
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(getattr(t, "id", None) == "FAKE" for t in node.targets):
            return node.value.value
    raise RuntimeError("no FAKE in test_polestar_tab.py")


FAKE = fake() + r'''
GOALDONE = {}
Polestar.Engine.GoalDone = function(i, gi) return GOALDONE[i .. ":" .. gi] == true end
'''

ELW = "forever/alliance/1-10/elwynn"
WF = "forever/alliance/10-20/westfall"
ME = "Korvash-Realm"

fails = []


def chk(name, ok):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok:
        fails.append(name)


def calls(L):
    n = L.eval('#CALLS')
    return [L.eval('CALLS[%d]' % i) for i in range(1, n + 1)]


def mirror(L):
    if not L.eval('type(WowCompanionDB.pkeep) == "table" and type(WowCompanionDB.pkeep["%s"]) == "table"' % ME):
        return None
    return {k: L.eval('WowCompanionDB.pkeep["%s"].%s' % (ME, k)) for k in ("g", "t", "k", "o")}


def session(pre="", combat=False):
    """a login: the add-on loaded with [pre] (the saved tables and Polestar's state as the game loads them)"""
    L = boot(["safety", "tappad", "maproom"], pre=FAKE + pre)
    L.execute('CALLS = {}')
    if combat:
        L.execute('COMBAT = true')
    return L


def settle(L, n0=None):
    """past the look's settle: one tick, 6 s, one tick"""
    L.execute('tick(1); NOW = NOW + 6; tick(1)')


def last(L, typ, n0):
    ds = docs(L, n0, typ)
    return ds[-1] if ds else None


def run():
    # ---- a first login, no mirror: nothing put back; the mirror starts after the look, from Polestar's own state
    L = session()
    n0 = nsent(L)
    L.execute('tick(1)')
    chk("before the settle: no look, no mirror", mirror(L) is None and last(L, "pkeep", n0) is None)
    L.execute('NOW = NOW + 6; tick(1)')
    d = last(L, "pkeep", n0)
    chk("the look: {pkeep, r = false, why = none}", d is not None and d["v"] == "pgk1" and d["r"] is False and d["why"] == "none")
    chk("... no name or realm in it", d is not None and "Korvash" not in str(d) and "Realm" not in str(d))
    m = mirror(L)
    chk("the mirror: the active guide, no ticks, no skips, the session open (%s)" % m, m == {"g": ELW, "t": "", "k": "", "o": 1})
    chk("nothing called by the look (%s)" % calls(L), calls(L) == [])
    # the player ticks two goals and skips step 4 (Polestar's own calls, as its window or our tab would)
    L.execute('Polestar.Engine.ToggleGoal(6, 1); Polestar.Engine.ToggleGoal(5, 1); Polestar.Engine.Skip()')
    L.execute('PSDB.manual["%s"]["9:1"] = true' % ELW)                            # a latch of Polestar's own: never mirrored
    L.execute('PSDB.skipped["%s"][11] = "jump"' % ELW)                            # a skipto jump: Polestar's own
    L.execute('NOW = NOW + 1; tick(1)')
    m = mirror(L)
    chk("noted after Polestar's change: ticks sorted, the skip, never a latch or a jump (%s)" % m,
        m == {"g": ELW, "t": "5:1,6:1", "k": "4", "o": 1})
    L.execute('fire("PLAYER_LOGOUT")')
    chk("PLAYER_LOGOUT: the session closed (o = 0)", mirror(L)["o"] == 0)
    chk("never ns.Set", L.eval('#SETS') == 0)

    # ---- the next login after a CLEAN end (o = 0): Polestar has what it saved; nothing put back even where they differ
    SAVED = 'WowCompanionDB.pkeep = { ["%s"] = { g = "%s", t = "5:1,6:1", k = "4", o = %d } }'
    L = session(SAVED % (ME, ELW, 0))
    n0 = nsent(L)
    settle(L)
    d = last(L, "pkeep", n0)
    chk("clean end: nothing put back (%s, %s)" % (calls(L), d), calls(L) == [] and d is not None and d["r"] is False and d["why"] == "clean")
    m = mirror(L)
    chk("... the mirror is Polestar's state now, the session open (%s)" % m, m == {"g": ELW, "t": "", "k": "", "o": 1})

    # ---- after an UNCLEAN end (o = 1: a low-memory kill, a fast exit): the ticks and the skip put back by Polestar's own calls
    L = session(SAVED % (ME, ELW, 1))
    n0 = nsent(L)
    L.execute('tick(1)')
    m = mirror(L)
    chk("before the look the mirror is never overwritten by Polestar's stale state (%s)" % m, m == {"g": ELW, "t": "5:1,6:1", "k": "4", "o": 1})
    L.execute('NOW = NOW + 6; tick(1)')
    c = calls(L)
    chk("unclean end: ToggleGoal for each lost tick, Goto + Skip for the lost skip (%s)" % c,
        c[:4] == ["ToggleGoal(5,1)", "ToggleGoal(6,1)", "Goto(4)", "Skip()"])
    chk("... Polestar's own save holds them again", L.eval('PSDB.manual["%s"]["5:1"]' % ELW) == "tick"
        and L.eval('PSDB.manual["%s"]["6:1"]' % ELW) == "tick" and L.eval('PSDB.skipped["%s"][4]' % ELW) is True)
    chk("... the view on the live step (%s, live %s)" % (L.eval('Polestar.Engine.GetStepIndex()'), L.eval('Polestar.Engine.GetLiveStep()')),
        L.eval('Polestar.Engine.GetStepIndex()') == L.eval('Polestar.Engine.GetLiveStep()'))
    d = last(L, "pkeep", n0)
    chk("... {pkeep, r = true, t = 2, k = 1, g = false} (%s)" % d, d is not None and d["r"] is True and d["t"] == 2 and d["k"] == 1 and d["g"] is False)
    chk("... the mirror stays (o = 1)", mirror(L) == {"g": ELW, "t": "5:1,6:1", "k": "4", "o": 1})
    chk("... never SetGuide (the same guide)", not any(x.startswith("SetGuide") for x in calls(L)))
    L.execute('CALLS = {}; NOW = NOW + 1; tick(1); NOW = NOW + 20; tick(1)')
    chk("once a login: nothing more (%s)" % calls(L), not any(x.startswith(("ToggleGoal", "Skip", "SetGuide")) for x in calls(L)))

    # ---- only ADDS: a goal Polestar marks in any way (a latch) or that is done by the game is never toggled; Polestar's own extra
    # tick / skip stays; the step already skipped is not skipped again
    pre = (SAVED % (ME, ELW, 1)).replace('"5:1,6:1"', '"5:1,6:1,7:1"').replace('k = "4"', 'k = "4,8"') + \
        '; PSDB.manual["%s"] = { ["5:1"] = true, ["10:1"] = "tick" }; PSDB.skipped["%s"] = { [8] = true, [12] = true }; GOALDONE["6:1"] = true' % (ELW, ELW)
    L = session(pre)
    settle(L)
    c = calls(L)
    chk("only adds: 7:1 ticked, 4 skipped; the latched 5:1, the done 6:1 and the skipped 8 left alone (%s)" % c,
        [x for x in c if x.startswith(("ToggleGoal", "Skip", "Goto(4", "Goto(8"))] == ["ToggleGoal(7,1)", "Goto(4)", "Skip()"])
    chk("... Polestar's own 10:1 and skip 12 stay", L.eval('PSDB.manual["%s"]["10:1"]' % ELW) == "tick" and L.eval('PSDB.skipped["%s"][12]' % ELW) is True)
    chk("... the latch kept as Polestar's (never made a tick)", L.eval('PSDB.manual["%s"]["5:1"]' % ELW) is True)

    # ---- the guide changed in the lost session: put back by SetGuide, then its ticks
    L = session('WowCompanionDB.pkeep = { ["%s"] = { g = "%s", t = "2:1", k = "", o = 1 } }' % (ME, WF))
    n0 = nsent(L)
    settle(L)
    c = calls(L)
    chk("the lost guide change: SetGuide(Westfall), then its tick (%s)" % c, c[:2] == ["SetGuide(%s)" % WF, "ToggleGoal(2,1)"])
    d = last(L, "pkeep", n0)
    chk("... {pkeep, g = true, t = 1}", d is not None and d["g"] is True and d["t"] == 1 and d["r"] is True)
    chk("... pg3 did not move it on afterwards", L.eval('TABS[ACTIVE].id') == WF)

    # ---- a guide Polestar no longer has: nothing
    L = session('WowCompanionDB.pkeep = { ["%s"] = { g = "gone/guide", t = "2:1", k = "3", o = 1 } }' % ME)
    n0 = nsent(L)
    settle(L)
    d = last(L, "pkeep", n0)
    chk("a guide Polestar no longer has: nothing called (%s, %s)" % (calls(L), d), calls(L) == [] and d is not None and d["why"] == "gone")

    # ---- a fight at login: the look (and pg3) wait for its end
    L = session(SAVED % (ME, ELW, 1), combat=True)
    n0 = nsent(L)
    settle(L)
    chk("a fight: no look yet, nothing called (%s)" % calls(L), calls(L) == [] and last(L, "pkeep", n0) is None)
    L.execute('COMBAT = false; NOW = NOW + 1; tick(1)')
    chk("... after it: put back (%s)" % calls(L), calls(L)[:2] == ["ToggleGoal(5,1)", "ToggleGoal(6,1)"])

    # ---- no Polestar we know: nothing, no mirror
    L = session('Polestar = nil; ' + SAVED % (ME, ELW, 1))
    n0 = nsent(L)
    settle(L)
    chk("no Polestar: no look, the mirror untouched", last(L, "pkeep", n0) is None and mirror(L) == {"g": ELW, "t": "5:1,6:1", "k": "4", "o": 1})


run()
print("%d failed" % len(fails) if fails else "all ok")
sys.exit(1 if fails else 0)

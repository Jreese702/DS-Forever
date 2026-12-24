"""Professions p32: A COMPANION ADD-ON'S BUTTONS IN THE ROOM (WC.professionKeys; LevelSmith's Guide tab), off-device, under
test_prof_gather's stand-in game (the real Professions.lua in Lua 5.1, the secure row running the file's own init and tap):
  - nothing asked: no gkeys, no cells;
  - asked: one cell per key, none with a secure action, none on a profession's / the tracking's / the close / book cell; published;
  - a tap runs the add-on's fn once with its key; the ack `guide` names it, with fn's word when it refuses, and when it throws;
  - in a fight the cells wait for the rebuild (not published), an earlier one still answers;
  - one owner; the same owner again replaces fn and moves nothing; bad or too many keys: refused.
Run: python -B tools/test_prof_guide_keys.py. Needs lupa. Exit code 1 on any failure."""
import contextlib
import io
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
code = open(os.path.join(HERE, "test_prof_gather.py"), encoding="utf-8").read().split("# 1. the document")[0]
ns = {"__file__": os.path.join(HERE, "test_prof_gather.py"), "__name__": "gather_world"}
with contextlib.redirect_stdout(io.StringIO()):
    exec(compile(code, "test_prof_gather.py", "exec"), ns)
L, fails = ns["L"], 0


def check(ok, what, got=None):
    global fails
    print(("PASS " if ok else "FAIL ") + what + ("" if ok else " -> %r" % (got,)))
    fails += 0 if ok else 1


check(L.eval("doc().gkeys") is None, "nothing asked: no gkeys")
N0 = L.eval("SECURE.profopen.n")
L.execute('CALLS = {}; function PRESS(k) CALLS[#CALLS + 1] = k; if k == "no" then return false, "not now" end; if k == "boom" then error("x") end; return true end')
ask = 'WowCompanion.professionKeys("%s", %s, PRESS)'
check(L.eval(ask % ("A", '{ 1 }')) is False and L.eval(ask % ("A", '{}')) is False and L.eval("doc().gkeys") is None, "bad keys: refused, nothing taken")
L.execute('MANY = {}; for i = 1, 25 do MANY[i] = "k" .. i end')
check(L.eval(ask % ("A", "MANY")) is False, "too many keys: refused")
check(L.eval(ask % ("LevelSmith", '{ "yes", "no", "boom" }')) is True, "three keys taken")
g = dict(L.eval("doc().gkeys"))
others = [0, 1] + [L.eval(x) for x in ("card(D, 186).oslot", "card(D, 182).btn[1].ton", "card(D, 182).btn[1].toff",
                                       "card(D, 186).btn[2].ton", "card(D, 186).btn[2].toff")]
check(set(g) == {"yes", "no", "boom"} and len(set(g.values())) == 3 and not set(g.values()) & set(others) and max(g.values()) < 40,
      "a cell each, published, none of them another's", (g, others))
check(all(L.eval('attr(%d, "type")' % c) is None for c in g.values()), "no secure action on them")
check(L.eval("card(doc(), 186).oslot") == L.eval("card(D, 186).oslot"), "Mining's open cell stays where it was")
L.execute("tap(%d)" % g["yes"])
a = L.eval('lastAck("guide")')
check(L.eval("#CALLS") == 1 and L.eval("CALLS[1]") == "yes" and a["ok"] is True and a["key"] == "yes", "a tap: fn once, the ack names the key")
L.execute("tap(%d)" % g["no"])
a = L.eval('lastAck("guide")')
check(a["ok"] is False and a["why"] == "not now", "fn's own word when it refuses", dict(a))
L.execute("tap(%d)" % g["boom"])
a = L.eval('lastAck("guide")')
check(a["ok"] is False and a["why"] == "the add-on refused", "an error in fn is caught", dict(a))
check(L.eval(ask % ("Other", '{ "x" }')) is False, "a second add-on: refused")
check(L.eval('WowCompanion.professionKeys("LevelSmith", { "yes" }, function() return false, "new" end)') is True
      and dict(L.eval("doc().gkeys")) == g, "the same owner again: its cells stay")
L.execute("tap(%d)" % g["yes"])
check(L.eval('lastAck("guide").why') == "new", "and its new fn answers")
check(L.eval("#TRACE") == 0, "no trace: no binding, macro, CVar, window call or cast")

# asked for in a fight: the row's rebuild waits, so nothing is published until it is there
with contextlib.redirect_stdout(io.StringIO()):
    ns2 = {"__file__": ns["__file__"], "__name__": "gather_world"}
    exec(compile(code, "test_prof_gather.py", "exec"), ns2)
L2 = ns2["L"]
L2.execute('COMBAT = true; WowCompanion.professionKeys("LevelSmith", { "yes" }, function() return true end)')
check(L2.eval("doc().gkeys") is None, "asked in a fight: not published yet")
L2.execute('COMBAT = false; build("profopen")')
check(L2.eval("doc().gkeys.yes") is not None, "after the fight: published")
print("%d failed" % fails)
sys.exit(1 if fails else 0)

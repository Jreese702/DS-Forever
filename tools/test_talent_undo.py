"""THE TALENTS ROOM TAKES BACK ONLY WHAT IS NOT APPLIED YET (the user, 2026-12-24: "you can only fully reset talents at a class trainer, so
today when you hit that button they all clear, but only the available points should clear"; "honestly I dont really get the point of the undo
and the reset, it seemes redundant"): Talents t11 / TalentsCtl c9.

  1 Reset is gone: column 9 of the `talents` row answers "unknown column" and calls no C_Traits function; the foot is Undo and Apply.
  2 Remove takes a point not applied yet, never an applied one, also right after the last pending one came out (the document is 0.3 s old).
  3 Undo = ONE RollbackConfig, for points not applied yet only.
  4 After a school change Add Point and Remove never act on the talent of the school before.
    The controller on the talents then: the first press only places the cursor on the new school (c9), the second one acts.
  5 A finger on the talent already chosen is echoed.

The Legacy page's half is in test_legacy.py, whose world this reuses (its helpers only). Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = open(os.path.join(HERE, "test_legacy.py"), encoding="utf-8").read()
CUT = SRC.index("# ------------------------------------------------------------------------------------------------------------ A the files")
NS = {"__file__": os.path.join(HERE, "test_legacy.py"), "__name__": "legacy_world"}
sys.path.insert(0, HERE)
exec(compile(SRC[:CUT], "test_legacy.py", "exec"), NS)
boot, docs, last, press, chk, row, calls = (NS[k] for k in ("boot", "docs", "last", "press", "chk", "row", "calls"))

# a class tree (config 701): two talents in the first school, one in the second. R = applied, S = put on and not applied yet
TREE = r'''
R, S, MAX = { [1] = 2, [2] = 0, [3] = 1 }, {}, { [1] = 5, [2] = 3, [3] = 3 }
AT, HAVE_CLASS, NO_LIST = { [1] = { 0, 600 }, [2] = { 0, 1200 }, [3] = { 2200, 600 } }, 5, false
C_SpecializationInfo.GetCombatConfigIDForSpecGroup = function() return 701 end
local T = C_Traits
local function mine(name, fn)
    local old = T[name]
    T[name] = function(c, ...) if c == 701 or c == 1091 then return fn(c, ...) end return old and old(c, ...) end
end
local function w(s) CALLS[#CALLS + 1] = s end
local function put() local n = 0; for _, v in pairs(S) do n = n + v end; return n end
mine("GetConfigInfo", function(c) return { ID = c, type = 1, name = "", treeIDs = { 1091 } } end)
mine("CanEditConfig", function() return true end)
mine("ConfigHasStagedChanges", function() for _, v in pairs(S) do if v ~= 0 then return true end end return false end)
mine("GetStagedChanges", function()
    if NO_LIST then error("no list") end
    local b, r = {}, {}
    for id, v in pairs(S) do if v > 0 then b[#b + 1] = id elseif v < 0 then r[#r + 1] = id end end
    return b, r, {}
end)
mine("GetTreeNodes", function() return { 1, 2, 3 } end)
mine("GetTreeCurrencyInfo", function() return { { traitCurrencyID = 9, quantity = HAVE_CLASS - put(), maxQuantity = 51, spent = 3 + put() } } end)
mine("GetNodeInfo", function(_, id)
    local rk = R[id] + (S[id] or 0)
    return { ID = id, isVisible = true, posX = AT[id][1], posY = AT[id][2], currentRank = rk, activeRank = R[id], ranksPurchased = rk,
        maxRanks = MAX[id], canPurchaseRank = rk < MAX[id], canRefundRank = rk > 0, isAvailable = true, meetsEdgeRequirements = true,
        activeEntry = { entryID = 90 + id }, entryIDs = { 90 + id }, visibleEdges = {}, groupIDs = { id < 3 and 500 or 501 }, conditionIDs = {} }
end)
mine("GetGroupDisplayInfoByTreeID", function() return { { groupID = 500, displayName = "A", icon = 1 }, { groupID = 501, displayName = "B", icon = 2 } } end)
mine("GetGroupCurrencyInfo", function() return {} end)
mine("CanPurchaseRank", function(_, id) return R[id] + (S[id] or 0) < MAX[id] end)
mine("PurchaseRank", function(_, id) w("PurchaseRank " .. id); S[id] = (S[id] or 0) + 1; return true end)
-- as the game does: an applied point is staged out as well
mine("RefundRank", function(_, id) w("RefundRank " .. id); S[id] = (S[id] or 0) - 1; return true end)
mine("RollbackConfig", function() w("RollbackConfig"); S = {}; return true end)
mine("CommitConfig", function() w("CommitConfig"); return REFUSED ~= true end)
mine("ResetTree", function() w("ResetTree"); return true end)
mine("ResetTreeByCurrency", function() w("ResetTreeByCurrency"); return true end)
REFUSED = false
'''


def world():
    L = boot()
    L.execute(TREE)
    row(L, "talents", 0)
    return L


def tap(L, col):
    """a finger on a column, with no time for the next document"""
    L.execute('WowCompanion.pad.rows["talents"].handler(nil, %d)' % col)
    return last(L, 'talentsack')


def rank(L, nid):
    return [(x.get('rk'), x.get('pend')) for x in last(L, 'talents')['t']['nodes'] if x['id'] == nid][0]


# 1. no Reset
L = world()
chk("1a. the Talents page is open on the tree", L.eval('BK.ctl.pg') == "talents" and len(last(L, 'talents')['t']['nodes']) == 3)
row(L, "talentn", 4); row(L, "talents", 2)                 # a point waits: Reset would have had something to do
L.execute(NS["COUNT_ALL"])
c0 = len(calls(L))
a = tap(L, 9)
chk("1b. column 9: 'unknown column', no C_Traits function called", a.get('ok') is False and a.get('why') == "unknown column"
    and int(L.eval('ASKED')) == 0 and calls(L)[c0:] == [], (a, L.eval('ASKED'), calls(L)[c0:]))
chk("1c. nothing left of it in the room's API", L.eval('WowCompanion.talents.reset') is None and L.eval('WowCompanion.talents.spent') is None)
L = world()
row(L, "talentn", 4)                                       # the lowest one: Down leaves the grid
press(L, "PADDDOWN")
c = last(L, 'talentsctl')['c']
chk("1d. the foot starts on Undo", c.get('focus') == "foot" and c.get('foot') == 1, c)
press(L, "PADDRIGHT")
f1 = last(L, 'talentsctl')['c'].get('foot')
press(L, "PADDRIGHT")
chk("1e. two foot stops: Right is Apply (3 on the wire, as before), and the end", f1 == 3 and last(L, 'talentsctl')['c'].get('foot') == 3
    and L.eval('WowCompanion.talentsCtl.state().foot') == 2, (f1, L.eval('WowCompanion.talentsCtl.state().foot')))
c0 = len(calls(L))
press(L, "PAD1", "PADDLEFT", "PAD1")
chk("1f. both with nothing to apply: no box, no call", calls(L)[c0:] == [] and last(L, 'talentsctl')['c'].get('box') is None)

# 2. Remove
for name, setup in (("the game's staged list", ''), ("no staged list: the ranks", 'NO_LIST = true')):
    L = world()
    L.execute(setup)
    row(L, "talentn", 0)                                   # 2 of 5 applied
    c0 = len(calls(L))
    a = tap(L, 3)
    chk("2a. %s: an applied point stays in" % name, a.get('why') == "applied" and calls(L)[c0:] == [], (a, calls(L)[c0:]))
    row(L, "talents", 2); row(L, "talents", 2)
    c0 = len(calls(L))
    got = [tap(L, 3) for _ in range(4)]                    # four at once, two points wait
    chk("2b. %s: four Removes at once after two Adds take out two" % name, calls(L)[c0:] == ["RefundRank 1"] * 2
        and [g.get('ok') for g in got] == [True, True, False, False] and got[3].get('why') == "applied", (calls(L)[c0:], got))
    L.execute('runTimers(NOW + 1)')
    chk("2c. %s: the applied ranks are whole" % name, rank(L, 1) == (2, None), rank(L, 1))
L = world()
row(L, "talentn", 0)
c0 = len(calls(L))
L.execute('BK.press("PAD1"); BK.press("PAD4"); BK.press("PAD4")')   # A, then Y twice, before the next document
chk("2d. the controller the same: A, Y, Y at once = one in, one out", calls(L)[c0:] == ["PurchaseRank 1", "RefundRank 1"], calls(L)[c0:])
L = world()
L.execute('S[1] = -1; runTimers(NOW + 1)')                 # the game's own window took an applied point out
row(L, "talentn", 0)
c0 = len(calls(L))
chk("2e. a talent the game's window took a point out of: refused", tap(L, 3).get('why') == "applied" and calls(L)[c0:] == [])

# 3. Undo
L = world()
c0 = len(calls(L))
a = tap(L, 4)
chk("3a. Undo with nothing waiting: 'nothing', no call", a.get('why') == "nothing" and calls(L)[c0:] == [], a)
row(L, "talentn", 0); row(L, "talents", 2); row(L, "talentn", 4); row(L, "talents", 2)
c0 = len(calls(L))
row(L, "talents", 4)
chk("3b. Undo = exactly ONE RollbackConfig", calls(L)[c0:] == ["RollbackConfig"] and last(L, 'talentsack').get('ok') is True, calls(L)[c0:])
chk("3c. the points not applied are back, the applied ones stay", rank(L, 1) == (2, None) and rank(L, 2) == (0, None)
    and last(L, 'talents')['t']['pool']['have'] == 5, (rank(L, 1), rank(L, 2)))
row(L, "talents", 2)
press(L, "PADDDOWN", "PAD1")
box = last(L, 'talentsctl')['c'].get('box')
c0 = len(calls(L))
press(L, "PAD1")
chk("3d. the controller: Undo asks first, then ONE RollbackConfig", box == "undo" and calls(L)[c0:] == ["RollbackConfig"], (box, calls(L)[c0:]))

# 4. the school before
L = world()
row(L, "talentn", 0)
row(L, "talents", 2)
row(L, "talents", 7)                                       # the second school's tab
s = last(L, 'talentsel')
c0 = len(calls(L))
a, r = tap(L, 2), tap(L, 3)
chk("4a. a school tab, then Add Point / Remove: nothing happens to the first school's talent", s.get('sch') == 2 and calls(L)[c0:] == []
    and a.get('why') == "none" and r.get('why') == "none", (s.get('sch'), calls(L)[c0:], a, r))
row(L, "talents", 6)
c0 = len(calls(L))
row(L, "talents", 2)
chk("4b. back on its own school it is the chosen one again", last(L, 'talentsel')['sel'].get('id') == 1 and calls(L)[c0:] == ["PurchaseRank 1"], calls(L)[c0:])

for key, call in (("PAD1", ["PurchaseRank 3"]), ("PAD4", []), ("PADDDOWN", [])):
    L2 = world()
    row(L2, "talentn", 0)
    L2.execute('WowCompanion.talentsCtl.state().focus = "grid"')
    row(L2, "talents", 7)                                   # R, or a finger on the second tab
    c0 = len(calls(L2))
    L2.execute('BK.press("%s")' % key)
    c, s = last(L2, 'talentsctl')['c'], last(L2, 'talentsel')
    chk("4c. another school, then %s: only the cursor is placed, on its first talent" % key, calls(L2)[c0:] == [] and s['sel'].get('id') == 3
        and s.get('sch') == 2 and c.get('focus') == "grid" and c.get('note') == "place", (calls(L2)[c0:], s, c))
    L2.execute('BK.press("%s")' % key)
    chk("4d. %s again acts" % key, calls(L2)[c0:] == call and (key != "PADDDOWN" or last(L2, 'talentsctl')['c'].get('focus') == "foot"), calls(L2)[c0:])

# the bottom buttons remember the talent they were reached from; after a school change that one is not on show any more
L3 = world()
row(L3, "talentn", 0)
L3.execute('local s = WowCompanion.talentsCtl.state(); s.focus, s.foot, s.from = "foot", 1, 1')
row(L3, "talents", 7)
L3.execute('BK.press("PADDUP")')
chk("4e. Up from the bottom buttons stays on the school on show", last(L3, 'talentsel').get('sch') == 2, last(L3, 'talentsel'))

# 5. the echo
k0 = len(docs(L, 'talentsel'))
row(L, "talentn", 0)
chk("5. a finger on the talent already chosen is echoed", len(docs(L, 'talentsel')) == k0 + 1 and last(L, 'talentsel')['sel'].get('id') == 1)

# 6. a refused Apply is answered, so the app can say so
L.execute('REFUSED = true')
row(L, "talents", 5)
a = last(L, 'talentsack')
chk("6. a refused Apply is answered 'refused'", a.get('op') == "apply" and a.get('ok') is False and a.get('why') == "refused", a)
chk("7. no trace, no Lua error", L.eval('#SPY') == 0 and NS["errs"](L) == [], NS["errs"](L)[:2])

fails = NS["fails"]
print("\n%d passed, %d failed" % (NS["passes"], len(fails)))
sys.exit(1 if fails else 0)

"""Issue 694 ("cant ... change talent spec"): the Talents room switches spec.

WC.talents.spec(g) is the game's own spec switch (C_SpecializationInfo.SetActiveSpecGroup, else SetActiveTalentGroup): out of a fight,
only with two spec groups learned, never the active one, never over staged changes, ONE call per press. A on the controller's Primary /
Secondary tab calls it (TalentsCtl pressSpecs); the Legacy door (the third place) is unchanged.

Issue 743 ("cannot switch tab to enable my primary spec"): a FINGER on those two tabs does the same (Talents t10): columns 11 / 12 of the
`talents` row while the Talents page is open. Every case is run twice, once by A and once by the finger, and must end the same. On every
other page the two columns stay what they were (Legacy's sections, the Controller tab's first codes) and never switch a spec.

Reuses test_legacy.py's world (its helpers only: its parts are not run). Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = open(os.path.join(HERE, "test_legacy.py"), encoding="utf-8").read()
CUT = SRC.index("# ------------------------------------------------------------------------------------------------------------ A the files")
NS = {"__file__": os.path.join(HERE, "test_legacy.py"), "__name__": "legacy_world"}
sys.path.insert(0, HERE)
exec(compile(SRC[:CUT], "test_legacy.py", "exec"), NS)
boot, docs, press, chk, row, open_legacy = NS["boot"], NS["docs"], NS["press"], NS["chk"], NS["row"], NS["open_room"]

SPEC = r'''
NGROUPS, ACTIVE, SWITCHES, STAGE, FIGHTS = 2, 1, {}, false, false
function GetNumSpecGroups() return NGROUPS end
C_SpecializationInfo = C_SpecializationInfo or {}
C_SpecializationInfo.GetActiveSpecGroup = function() return ACTIVE end
C_SpecializationInfo.SetActiveSpecGroup = function(g) SWITCHES[#SWITCHES + 1] = g end
C_SpecializationInfo.GetCombatConfigIDForSpecGroup = function(g) return 700 + g end
-- a small class tree for the two specs' configs (701 / 702: one talent in each of three schools); any other config is the Legacy stub's
local T = C_Traits
local function mine(name, fn)
    local old = T[name]
    T[name] = function(c, ...) if c == 701 or c == 702 or c == 1091 then return fn(c, ...) end return old and old(c, ...) end
end
mine("ConfigHasStagedChanges", function() return STAGE end)
mine("GetConfigInfo", function(c) return { ID = c, type = 1, name = "", treeIDs = { 1091 } } end)
mine("CanEditConfig", function() return true end)
mine("GetTreeNodes", function() return { 1, 2, 3 } end)
mine("GetTreeCurrencyInfo", function() return { { traitCurrencyID = 9, quantity = 0, maxQuantity = 51, spent = 3 } } end)
mine("GetNodeInfo", function(c, id) return { ID = id, isVisible = true, posX = 600 + 2200 * (id - 1), posY = 600, currentRank = 1, activeRank = 1,
    ranksPurchased = 1, maxRanks = 1, canPurchaseRank = false, canRefundRank = true, isAvailable = true, meetsEdgeRequirements = true,
    activeEntry = { entryID = 90 + id }, entryIDs = { 90 + id }, visibleEdges = {}, groupIDs = { 499 + id }, conditionIDs = {} } end)
mine("GetGroupDisplayInfoByTreeID", function() return { { groupID = 500, displayName = "A", icon = 1 }, { groupID = 501, displayName = "B", icon = 2 },
    { groupID = 502, displayName = "C", icon = 3 } } end)
mine("GetGroupCurrencyInfo", function() return {} end)
'''


# the row Book's quiet enter is on (PadMapModel.ROW_PADTAB)
_KT = open(os.path.join(os.path.dirname(HERE), "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion", "PadMapModel.kt"), encoding="utf-8").read()
PADTAB = re.search(r'const val ROW_PADTAB = "(\w+)"', _KT).group(1)


def world():
    L = boot()
    L.execute(SPEC)
    return L


def switches(L):
    return [int(L.eval('SWITCHES[%d]' % i)) for i in range(1, int(L.eval('#SWITCHES')) + 1)]


def acks(L, start=0):
    return [d for d in docs(L, 'talentsack', start) if d.get('op') == 'spec']


def spec(L, g):
    start = int(L.eval('#SENT'))
    L.execute('WowCompanion.talents.spec(%d); runTimers(NOW + 1)' % g)
    a = acks(L, start)
    return a[-1] if a else {}


# 1. the switch itself
L = world()
a = spec(L, 2)
chk("1a. spec 2 from spec 1: ONE game call, to group 2", switches(L) == [2], switches(L))
chk("1b. answered ok", a.get('ok') is True and a.get('id') == 2, a)

# 2. the refusals: no game call
L = world()
a = spec(L, 1)
chk("2a. the active spec: refused 'already', no call", a.get('ok') is False and a.get('why') == 'already' and switches(L) == [], a)
L.execute('NGROUPS = 1')
a = spec(L, 2)
chk("2b. one spec learned: refused 'not learned', no call", a.get('why') == 'not learned' and switches(L) == [], a)
L.execute('NGROUPS = 2; COMBAT = true')
a = spec(L, 2)
chk("2c. in a fight: refused 'combat', no call", a.get('why') == 'combat' and switches(L) == [], a)
chk("2d. the fight refusal pulses Home", int(L.eval('PULSES')) >= 1, L.eval('PULSES'))
L.execute('COMBAT = false')
a = spec(L, 3)
chk("2e. a group that does not exist: refused, no call", a.get('ok') is False and switches(L) == [], a)

# 3. the older call when the new one is missing
L = world()
L.execute('C_SpecializationInfo.SetActiveSpecGroup = nil; OLD = {}; function SetActiveTalentGroup(g) OLD[#OLD + 1] = g end')
a = spec(L, 2)
chk("3. no SetActiveSpecGroup: SetActiveTalentGroup(2) once", int(L.eval('#OLD')) == 1 and int(L.eval('OLD[1]')) == 2 and a.get('ok') is True, a)

# 4. the controller: A on the Secondary tab switches; A on the Primary (active) tab only answers; the Legacy door stays a door
SRC_CTL = open(NS["F"]["talentsctl"], encoding="utf-8").read()
chk("4a. TalentsCtl: A on Primary / Secondary calls WC.talents.spec", "t.spec(tc.spec)" in SRC_CTL)
chk("4b. TalentsCtl: the Legacy door branch comes first (tc.spec == 3)",
    SRC_CTL.index('key == "PAD1" and tc.spec == 3') < SRC_CTL.index('t.spec(tc.spec)'))
SRC_T = open(NS["F"]["talents"], encoding="utf-8").read()
chk("4c. WC.talents exposes spec", "    spec = function(g)" in SRC_T)


# 5. issue 743: a finger on the two tabs = A on them, whatever the state
def ask(state, g, how):
    """the Talents page open, [state] laid on it, then spec tab [g] by "A" or by the "finger": (game calls, answers, combat pulses)"""
    L = world()
    L.execute(state)
    row(L, "talents", 0)
    assert L.eval('BK.ctl.pg') == "talents"
    L.execute('if FIGHTS then COMBAT = true end')          # (the page stays through a fight: the room holds the controller)
    if how == "A":
        press(L, "PADDUP", *(["PADDRIGHT"] * (g - 1)))
        assert L.eval('WowCompanion.talentsCtl.state().focus') == "specs" and L.eval('WowCompanion.talentsCtl.state().spec') == g
    start, pulses = int(L.eval('#SENT')), int(L.eval('PULSES'))
    if how == "A":
        press(L, "PAD1")
    else:
        row(L, "talents", 10 + g)
    return switches(L), [{k: d.get(k) for k in ('op', 'ok', 'why', 'id')} for d in docs(L, 'talentsack', start)], int(L.eval('PULSES')) - pulses


for name, state, g, want, why in (
        ("Primary from Secondary", 'ACTIVE = 2', 1, [1], None),
        ("Secondary from Primary", '', 2, [2], None),
        ("the active spec", 'ACTIVE = 2', 2, [], 'already'),
        ("one spec learned", 'NGROUPS = 1', 2, [], 'not learned'),
        ("changes not applied", 'STAGE = true', 2, [], 'staged'),
        ("a fight", 'FIGHTS = true', 2, [], 'combat')):
    a, f = ask(state, g, "A"), ask(state, g, "finger")
    chk("5a. %s: a finger ends as A does (%s)" % (name, why or "one game call, to group %d" % g),
        f == a and f[0] == want and f[1] == [{'op': 'spec', 'ok': why is None, 'why': why, 'id': g}], (a, f))

# the Spellbook's page, the room left, a fight that took the page away: never a switch, and the finger is answered all the same
L = world()
row(L, "talents", 0)
for name, leave in (("the Spellbook's page", 'WowCompanion.spellsRoom.setPage("book")'), ("the room left", 'WowCompanion.spellsRoom.close()')):
    L.execute(leave)
    start = int(L.eval('#SENT'))
    row(L, "talents", 11); row(L, "talents", 12)
    chk("5b. %s: no switch, an answer each" % name, L.eval('BK.ctl.pg') == "book" and switches(L) == []
        and [(d.get('ok'), d.get('why'), d.get('id')) for d in acks(L, start)] == [(False, 'page', 1), (False, 'page', 2)], acks(L, start))
L.execute('COMBAT = true')
start = int(L.eval('#SENT'))
row(L, "talents", 12)
chk("5c. ... and in a fight the fight is the reason", switches(L) == [] and [d.get('why') for d in acks(L, start)] == ['combat'], acks(L, start))

# the Controller tab: its codes 0 / 1 (show set 1 / 2) as ever
L = world()
L.execute('SETS = {}; local pt = WowCompanion.padTabCtl; local f = pt.touchSet; pt.touchSet = function(k) SETS[#SETS + 1] = k; return f(k) end')
row(L, "talents", 0)
row(L, "talents", 38)                                      # the tab opened by touch, from the Talents page
start = int(L.eval('#SENT'))
row(L, "talents", 11); row(L, "talents", 12)
chk("5d. the Controller tab open: the two columns are its sets, no spec asked", list(L.eval('SETS').values()) == [1, 2] and switches(L) == []
    and not docs(L, 'talentsack', start), (list(L.eval('SETS').values()), switches(L), docs(L, 'talentsack', start)))

# the Legacy page: its sections, as ever
L = world()
open_legacy(L)
start = int(L.eval('#SENT'))
row(L, "talents", 12)
chk("5e. the Legacy page: column 12 is its second section, no spec asked", L.eval('WowCompanion.legacy.section()') == 2 and switches(L) == []
    and not docs(L, 'talentsack', start), (L.eval('WowCompanion.legacy.section()'), switches(L)))

# review: a second spec the game keeps no tree for yet: the page has no school tabs, and the way back to Primary must still be there
L = world()
L.execute('ACTIVE = 2; C_SpecializationInfo.GetCombatConfigIDForSpecGroup = function(g) return g == 1 and 701 or nil end; '
          'C_ClassTalents = { GetActiveConfigID = function() return nil end }')
row(L, "talents", 0)
press(L, "PADDUP")
up = (L.eval('BK.ctl.pg'), L.eval('WowCompanion.talentsCtl.state().focus'))
press(L, "PAD1")
chk("5g. a spec with no tree yet: the D-pad reaches the spec tabs, A goes back to Primary", up == ("talents", "specs") and switches(L) == [1], (up, switches(L)))

# review of test 1690: the app puts the In combat spells back by touch after a login with an empty store (CombatKeep: Book's quiet enter, then
# "layer 1 / 2" on these same two columns). With the Talents page open that switched the spec with no press at all, and those layers' spells
# were not put back
for when in ("before", "after"):
    L = world()
    L.execute('SETS = {}; local pt = WowCompanion.padTabCtl; local f = pt.touchSet; pt.touchSet = function(k) SETS[#SETS + 1] = k; return f(k) end')
    if when == "before":
        row(L, "talents", 0)
    row(L, PADTAB, 14)                                     # the quiet enter
    if when == "after":
        row(L, "talents", 0)
    start = int(L.eval('#SENT'))
    keeps = L.eval('WowCompanion.padTabCtl.keepOn()')
    row(L, "talents", 11); row(L, "talents", 12)
    got = list(L.eval('SETS').values())
    said = [d for d in docs(L, 'talentsack', start) if d.get('op') == 'spec']
    # (opened after it, the page has closed the tab the restore opened: its taps come to nothing, as before, and its own retry puts them back)
    chk("5h. a restore of the In combat spells runs, the Talents page opened %s it: no spec asked, no word about one%s" % (
        when, ", its columns pick the layers" if when == "before" else ""),
        keeps is True and switches(L) == [] and not said and got == ([1, 2] if when == "before" else []), (keeps, switches(L), said, got))

# ... and one of many spells (one every 1.5 s, two pages full: over a minute) keeps its word to its end (PadTabCtl p81)
L = world()
row(L, "talents", 0)
row(L, PADTAB, 14)
for i in range(50):
    L.execute('runTimers(NOW + 1.5)')
    row(L, "talents", 11 + i % 2); row(L, "talents", 15 + i % 8)
chk("5i. a restore that takes 75 s: still no spec asked", L.eval('WowCompanion.padTabCtl.keepOn()') is True and switches(L) == [], switches(L))
L.execute('runTimers(NOW + 61)')
row(L, "talents", 12)
chk("5i. a minute after its last button it is over: the tab is a tab again", L.eval('WowCompanion.padTabCtl.keepOn()') is False and switches(L) == [2], switches(L))

# the app taps the same columns
KT = os.path.join(os.path.dirname(HERE), "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion", "TalentsModel.kt")
chk("5f. the app's column for the Primary tab is 11", "const val PAD_SPEC_1 = 11 " in open(KT, encoding="utf-8").read())

fails = NS["fails"]
print("\n%d passed, %d failed" % (NS["passes"], len(fails)))
sys.exit(1 if fails else 0)

"""Issue 694 ("cant ... change talent spec"): the Talents room switches spec.

WC.talents.spec(g) is the game's own spec switch (C_SpecializationInfo.SetActiveSpecGroup, else SetActiveTalentGroup): out of a fight,
only with two spec groups learned, never the active one, never over staged changes, ONE call per press. A on the controller's Primary /
Secondary tab calls it (TalentsCtl pressSpecs); the Legacy door (the third place) is unchanged.

Reuses test_legacy.py's world (its helpers only: its parts are not run). Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = open(os.path.join(HERE, "test_legacy.py"), encoding="utf-8").read()
CUT = SRC.index("# ------------------------------------------------------------------------------------------------------------ A the files")
NS = {"__file__": os.path.join(HERE, "test_legacy.py"), "__name__": "legacy_world"}
sys.path.insert(0, HERE)
exec(compile(SRC[:CUT], "test_legacy.py", "exec"), NS)
boot, docs, press, chk = NS["boot"], NS["docs"], NS["press"], NS["chk"]

SPEC = r'''
NGROUPS, ACTIVE, SWITCHES = 2, 1, {}
function GetNumSpecGroups() return NGROUPS end
C_SpecializationInfo = C_SpecializationInfo or {}
C_SpecializationInfo.GetActiveSpecGroup = function() return ACTIVE end
C_SpecializationInfo.SetActiveSpecGroup = function(g) SWITCHES[#SWITCHES + 1] = g end
'''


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

fails = NS["fails"]
print("\n%d passed, %d failed" % (NS["passes"], len(fails)))
sys.exit(1 if fails else 0)

"""THE LT / RT PROBE (feat/button-modes, test builds only), off-device: the REAL add-on files under tools/wowstub.py's game, set up as
tools/test_button_modes.py does.

    python -B tools/test_ltrt_probe.py

The user's ask: "I want a controller setting to basically be able to change all and create from modifiers to bindable buttons" ("just
lt and rt"); their pick: "Probe it on the Thor first". Proves: (0) the tags; (1) Book's fourth-page code 38 starts it out of combat:
"WCPROBE LTRT start" with the emulate CVars read, every chord's old action, a non-saving override per chord read back ok; (2) a bound
click logs "bind <chord> down / up" with the state, and casts nothing; (3) a trigger's state change logs "state"; (4) refused in a fight;
(5) the end clears every override (the bare chords back to what they were), "end cleared=yes"; a fight at the end waits for its end;
(6) no trace: no SetBinding / SetCVar / macro write, no cast. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from wowstub import SRC, boot_world, docs

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


HERE = os.path.dirname(os.path.abspath(__file__))
BASE = open(os.path.join(HERE, 'test_ltrt_stancebar.py'), encoding='utf-8').read()
BARS = re.search(r"\nPRE = r'''(.*?)'''", BASE, re.S).group(1)
HC = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
PADS = re.search(r"\nPADS = r'''(.*?)'''", HC, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", HC, re.S).group(1)


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def world():
    L, errs = boot_world(pre=BARS + PADS)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute(AFTER)
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); driveStates()')
    return L


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def words(L, n0=0):
    return [d.get('w') for d in docs(L, n0, 'wcprobe')]


def frame_update(L):
    L.execute('local o = WowCompanion.padMapLtRt().owner; local f = o and o:GetScript("OnUpdate"); if f then f(o, 0.05) end')


pm, bk = SRC['padmap'], SRC['book']
# ---------------------------------------------------------------- (0) the tags
check('THE LT / RT PROBE (TEST BUILDS ONLY' in pm and 'WC.padMap.ltrtProbe = function(secs)' in pm, '0. PadMap: the probe')
check('P2.P4[38] = function()' in bk and 'pm.ltrtProbe' in bk, '0. Book: fourth-page code 38')

# ---------------------------------------------------------------- (1) the start
L = world()
check(not lst(L, 'LOADERRS') and not lst(L, 'ERRS'), '1. the world loads clean', lst(L, 'LOADERRS') + lst(L, 'ERRS'))
L.execute('BEFORE_LT, BEFORE_RT = GetBindingAction("PADLTRIGGER"), GetBindingAction("PADRTRIGGER")')
n0 = len(docs(L, 0, None))
padtab(L, 39, 38, 0, 38)
w = words(L)
check(any(x.startswith('WCPROBE LTRT start secs=60') and 'cvar Shift=' in x for x in w), '1. "start" with the emulate CVars read', w[:2])
chords = [m + k for k in ('PADLTRIGGER', 'PADRTRIGGER') for m in ('', 'SHIFT-', 'CTRL-', 'ALT-')]
for c in chords:
    check(('WCPROBE LTRT set %s ok' % c) in w, '1. override on %s read back ok' % c, [x for x in w if (' ' + c + ' ') in x])
    check(any(x.startswith('WCPROBE LTRT was %s = ' % c) for x in w), '1. %s: its old action logged' % c)
check(L.eval('GetBindingAction("PADRTRIGGER")') == 'CLICK WowCompanionLtRtProbe5:LeftButton', '1. RT points at the probe button now',
      L.eval('GetBindingAction("PADRTRIGGER")'))

# ---------------------------------------------------------------- (2) a bound click logs, casts nothing
k = len(words(L))
L.execute('local b = _G.WowCompanionLtRtProbe5; b:GetScript("OnClick")(b, "LeftButton", true); b:GetScript("OnClick")(b, "LeftButton", false)')
w2 = words(L)[k:]
check(any(x.startswith('WCPROBE LTRT bind PADRTRIGGER down lt=') for x in w2) and any(x.startswith('WCPROBE LTRT bind PADRTRIGGER up') for x in w2),
      '2. RT\'s binding: down and up logged', w2)

# ---------------------------------------------------------------- (3) the state
k = len(words(L))
frame_update(L)
L.execute('PADSTATE = { [PADNUM.PADLTRIGGER + 1] = true }')
frame_update(L)
L.execute('PADSTATE = {}')
frame_update(L)
w3 = words(L)[k:]
check(any('state lt=1 rt=0' in x for x in w3) and any('state lt=0 rt=0' in x for x in w3), '3. LT held then let go: two "state" lines', w3)

# ---------------------------------------------------------------- (5) the end
L.execute('NOW = NOW + 61')
frame_update(L)
w5 = words(L)
check('WCPROBE LTRT end cleared=yes' in w5, '5. after 60 s: "end cleared=yes"', w5[-2:])
check(L.eval('GetBindingAction("PADLTRIGGER")') == L.eval('BEFORE_LT') and L.eval('GetBindingAction("PADRTRIGGER")') == L.eval('BEFORE_RT'),
      '5. the bare triggers back to what they were')
check(not any(L.eval('GetBindingAction("%s")' % c).startswith('CLICK WowCompanionLtRtProbe') for c in chords), '5. no chord left on the probe')
k = len(words(L))
L.execute('local b = _G.WowCompanionLtRtProbe5; b:GetScript("OnClick")(b, "LeftButton", true)')
frame_update(L)
check(len(words(L)) == k, '5. off: nothing more logged')

# ---------------------------------------------------------------- (4) refused in a fight; (5b) a fight at the end waits
L.execute('COMBAT = true')
padtab(L, 39, 38, 0, 38)
check(words(L)[-1] == 'WCPROBE LTRT refused combat', '4. in a fight: refused', words(L)[-1:])
L.execute('COMBAT = false')
padtab(L, 39, 38, 0, 38)
L.execute('COMBAT = true; NOW = NOW + 61')
frame_update(L)
check(not any(x.startswith('WCPROBE LTRT end') for x in words(L)[-3:]) and L.eval('GetBindingAction("PADRTRIGGER")').startswith('CLICK WowCompanionLtRtProbe'),
      '5. a fight at the end: the overrides wait (none changed in it)')
L.execute('COMBAT = false')
L.execute('fire("PLAYER_REGEN_ENABLED")')
check(words(L)[-1] == 'WCPROBE LTRT end cleared=yes', '5. the fight over: cleared', words(L)[-2:])

# ---------------------------------------------------------------- (6) no trace
check(not lst(L, 'SPY') and not lst(L, 'VIOL') and not lst(L, 'ERRS'), '6. no SetBinding / SetCVar / macro / cast, nothing blocked',
      lst(L, 'SPY') + lst(L, 'VIOL') + lst(L, 'ERRS'))

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

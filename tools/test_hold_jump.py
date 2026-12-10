"""JUMP ON THE PRESS WITH A HOLD ON IT (PadMap m225), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT laid
over it, set up exactly as tools/test_hold_cast.py does (its PADS / AFTER, test_ltrt_stancebar.py's bars).

    python -B tools/test_hold_jump.py

The user, 2026-12-06: "When setting a hold to cast on jump it feels gross when just trying to jump. I want that button to still fire
immidiatly when pressed". Before m225 a press of a place with a hold was KEPT whole (m194): nothing acted on its key-down, and a short
press ran the game's Jump button (down and up) at the RELEASE.

Proves: (0) the tag; (1) the bare A with a hold, out of combat: the game's own Jump button goes down ON THE KEY-DOWN, the press is
still kept (the keep word for the app's fire at the fill); a tap's release only lets the Jump button go (never a second jump); a hold's
release lets it go AND runs the hold spell; the app's fire at the fill (the fire code with one look) the same; (2) the same in a fight
for In combat's hold on the bare A (no blocked call); (3) only the Jump: LT + A (a bar slot's spell) with a hold is kept whole as before
(nothing on its key-down), and the bare A mounted keeps the game's own hold (no hold there, as m194); (4) a lost release, then the next
press starts clean; (5) no trace. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from wowstub import SRC, boot_world, docs, nsent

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


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def world(pre=''):
    L, errs = boot_world(pre=BARS + PADS + pre)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute(AFTER)
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); driveStates()')
    return L


def edge(L, key, down, lt=False, rt=False):
    name, kind, acts, log = L.eval('EDGE')(key, down, lt, rt)
    acts = [dict(x) for x in (acts.values() if acts is not None else [])]
    return {'name': name, 'kind': kind, 'acts': acts}


def macrolines(e):
    return [x.get('line') for x in e['acts'] if x.get('kind') == 'macroline']


def casts(e):
    return [ln for ln in macrolines(e) if ln and not ln.startswith('/click')]


def bars(e):
    return [(x.get('btn'), x.get('down')) for x in e['acts'] if x.get('kind') == 'bar']


def a(L, expr):
    return L.eval(expr)


def mark(L, l=None, r=None):
    L.execute('PADAXES = {}' + ('; PADAXES[5] = %d / 255' % l if l is not None else '') + ('; PADAXES[6] = %d / 255' % r if r is not None else ''))


A = 'HB("WowCompanionCombatFace8")'

# ---------------------------------------------------------------- (0) the tag
pm = SRC['padmap']
check('local PV = "m237"' in pm and 'm225 JUMP ON THE PRESS' in pm and 'm224 THE APP DRAWS THE TOP WINGS' in pm,
      '0. PadMap m225 (m224 kept)')

# ---------------------------------------------------------------- (1) the bare A out of combat
L = world()
check(not clean(L), '1. the world loads clean', clean(L))
check(a(L, 'WowCompanion.padMap.putHold(1, 1, 8, "spell", 1)') is True, '1. the bare A: Lightning Bolt as its hold')
L.execute('advance(1)')
n0 = nsent(L)
d = edge(L, 'PAD1', True)
check(bars(d) == [('GPTop8', True)] and not casts(d),
      '1. the bare A pressed: the game\'s Jump button goes down ON THE KEY-DOWN (no wait)', d)
kw = [x for x in docs(L, n0, 'facecast') if x.get('hk') == 'keep']
check(d['kind'] == 'holdkeep' and a(L, A + '.a["wc-hk"]') is not None and kw and kw[-1].get('pos') == 8,
      '1. ... and the press is still KEPT (the release decides the hold; the keep word for the app)', (d['kind'], kw[-1:]))
u = edge(L, 'PAD1', False)
check(bars(u) == [('GPTop8', False)] and not casts(u),
      '1. let go before the first look: the tap only lets the Jump button go (one jump, never a second)', u)
check(a(L, A + '.a["wc-hk"]') is None and a(L, A + '.a["wc-hk-j"]') is None, '1. ... nothing kept after it')
d = edge(L, 'PAD1', True)
L.execute('LOOK(2)')
u = edge(L, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and not casts(u), '1. held 2 looks (below 3): jump at the press, the tap', u)
d = edge(L, 'PAD1', True)
L.execute('LOOK(3)')
u = edge(L, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and u['kind'] == 'slothold' and bars(u) == [('GPTop8', False)]
      and (casts(u) or [''])[-1] == '/cast Lightning Bolt',
      '1. held 3 looks: jumped at the press; the release lets Jump go AND casts the hold (Lightning Bolt)', u)
fc = [x for x in docs(L, 0, 'facecast') if x.get('hk') == 'rel']
check(fc and fc[-1].get('kind') == 'slothold', '1. ... its rel word (the top bar\'s takeover)', fc[-1:])
# the app's fire at the fill (m204): the armed code with the key-down, one look, A's fire code on the up
mark(L, l=3)
d = edge(L, 'PAD1', True)
L.execute('driveStates()')
mark(L, l=6)
u = edge(L, 'PAD1', False)
mark(L)
check(bars(d) == [('GPTop8', True)] and u['kind'] == 'slothold' and bars(u) == [('GPTop8', False)]
      and (casts(u) or [''])[-1] == '/cast Lightning Bolt',
      '1. the launcher\'s fire at the fill (code 6, one look): jumped at the press, the hold cast at the fill', u)
# the button acts on its key-down again afterwards
check(a(L, A + '.a["useOnKeyDown"]') is False, '1. (a kept release acted on that release)')
d = edge(L, 'PAD1', True)
check(bars(d) == [('GPTop8', True)] and a(L, A + '.a["useOnKeyDown"]') is None, '1. the next press: on its key-down again', d)
edge(L, 'PAD1', False)

# ---------------------------------------------------------------- (4) a lost release
d = edge(L, 'PAD1', True)
L.execute('LOOK(5)')
d2 = edge(L, 'PAD1', True)
check(bars(d2) == [('GPTop8', True)] and a(L, A + '.a["wc-hk-t"]') == 0, '4. a press lost (no release): the next press jumps at once and starts clean', d2)
u = edge(L, 'PAD1', False)
check(bars(u) == [('GPTop8', False)] and not casts(u), '4. ... let go at once: the tap, not the lost press\'s hold', u)

# ---------------------------------------------------------------- (3) only the Jump
check(a(L, 'WowCompanion.padMap.putHold(1, 2, 8, "spell", 2)') is True, '3. LT + A (its slot\'s Lightning Bolt): Healing Wave as its hold')
L.execute('advance(1)')
d = edge(L, 'PAD1', True, lt=True)
L.execute('LOOK(1)')
u = edge(L, 'PAD1', False, lt=True)
check(d['kind'] == 'holdkeep' and not d['acts'] and bars(u) == [('GPLeft8', True), ('GPLeft8', False)],
      '3. LT + A (a spell slot): kept WHOLE as before - nothing on the key-down, its tap at the release', (d, u))
L.execute('MOUNTED = true')
d = edge(L, 'PAD1', True)
check(d['kind'] == 'native' and bars(d) == [('GPTop8', True)], '3. mounted: the bare A is the game\'s own (Jump / ascend held), no hold', d)
u = edge(L, 'PAD1', False)
check(bars(u) == [('GPTop8', False)] and not casts(u), '3. ... its release lets it go, no hold', u)
L.execute('MOUNTED = false')

# ---------------------------------------------------------------- (2) in a fight: In combat's hold on the bare A
F = world()
check(a(F, 'WowCompanion.padMap.putHold(1, 1, 8, "spell", 1, "combat")') is True, '2. In combat\'s hold on the bare A: Lightning Bolt')
F.execute('advance(1); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
F.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight" end end')
v0 = len(lst(F, 'VIOL'))
d = edge(F, 'PAD1', True)
check(bars(d) == [('GPTop8', True)] and d['kind'] == 'holdkeep', '2. in a fight: the bare A jumps on its key-down, kept', d)
F.execute('LOOK(3)')
u = edge(F, 'PAD1', False)
check(u['kind'] == 'slothold' and bars(u) == [('GPTop8', False)] and (casts(u) or [''])[-1] == '/cast Lightning Bolt',
      '2. ... held: the release lets Jump go and casts In combat\'s hold', u)
d = edge(F, 'PAD1', True)
u = edge(F, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and not casts(u), '2. ... a tap in a fight: one jump at the press', (d, u))
check(len(lst(F, 'VIOL')) == v0, '2. nothing blocked in the fight', lst(F, 'VIOL'))

# ---------------------------------------------------------------- (5) no trace
for W, nm in ((L, 'out of combat'), (F, 'in a fight')):
    check(not lst(W, 'SPY') and not lst(W, 'SNIPERR') and not lst(W, 'HANDLEERR') and not lst(W, 'ERRS'),
          '5. ' + nm + ': no SetBinding / SetCVar / macro write, no snippet / handle / event error', clean(W))

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

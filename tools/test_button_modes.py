"""BUTTON MODES (PadMap m226, Book b101, PadTabCtl p68), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT laid
over it, set up exactly as tools/test_hold_jump.py does (test_hold_cast.py's PADS / AFTER, test_ltrt_stancebar.py's bars).

    python -B tools/test_button_modes.py

The user, 2026-12-06: "I want to add some alternat button settings to basically adapt the second option on each button on a button by
button basis. I want to set eat main button to trigger on tap or release like with the jump, I want an option to change hold to cast to
be double tap to cast and then a option to set the hold or double tap gap time. Each of these settings should be on the button menu on
the right in the controller menu for each button".

Proves: (0) the tags; (1) THE STORE: holdMode sets a place's own main (On release / On press), second action (Hold / Double tap), hold
looks (2-6) and double tap window (150-1000 ms) on its hold entry, per tab, out of combat only, never on a place without a hold, bad
values refused; a new hold spell keeps them; the padmap's h carries them; the router's number (wc-htx / wc-hfx) only for a place with
one; Book's fourth-page code 37 + the value reaches the room's chosen button; (2) MAIN ON THE PRESS with a Hold (LT + A): the slot's
button goes down on the key-down, still kept; a tap's release only lets it go; a hold's release lets it go and casts the hold; (3) MAIN
ON THE RELEASE for the bare A (explicit): kept whole, the jump at the release (m194 as before m225); (4) ITS OWN HOLD TIME: 5 looks on LT
+ A (3 looks = the tap, 5 = the hold; the clock keeps going to 5; the keep word's need 5); (5) DOUBLE TAP, MAIN ON THE RELEASE (LT +
A): kept, no clock, the keep word says dt and dw; any number of looks then a release without the launcher's code = the tap (never the
hold); the launcher's code on the release = the hold text; (6) DOUBLE TAP, MAIN ON THE PRESS (the bare A: the Jump's default): never
kept, the Jump at once; a key-down with A's code = the hold text alone (no Jump, nothing on its release); the next plain press jumps
again; (7) the holdmap's md; (8) in a fight: both double taps, nothing blocked; (9) no trace. Needs lupa. Exit code 1 on any failure."""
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


def keeps(L, n0):
    return [x for x in docs(L, n0, 'facecast') if x.get('hk') == 'keep']


def pk(L, expr):
    t = L.eval('{ ' + expr + ' }')
    return {k: t[k] for k in t.keys()}


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


A = 'HB("WowCompanionCombatFace8")'
PM = 'WowCompanion.padMap'
LTA = 20                                    # LT + A's slot on page 1 (set 2, position 8)

# ---------------------------------------------------------------- (0) the tags
pm, bk, ptc = SRC['padmap'], SRC['book'], SRC['padtabctl']
check('local PV = "m229"' in pm and 'm226 BUTTON MODES' in pm and 'm225 JUMP ON THE PRESS' in pm, '0. PadMap m226 (m225 kept)')
check('local BV = "b107"' in bk and 'b101 BUTTON MODES' in bk and 'P2.P4[37] = function() P2.p4m = GetTime() end' in bk, '0. Book b101: code 37')
check('local CV = "p70"' in ptc and 'holdMode = function(col)' in ptc and 'local function pressModes(key)' in ptc, '0. PadTabCtl p68: holdMode, the chips by the D-pad')

# ---------------------------------------------------------------- (1) the store
L = world()
check(not clean(L), '1. the world loads clean', clean(L))
check(a(L, '(' + PM + '.holdMode(1, 2, 8, "normal", 2))') is False, '1. no hold on LT + A yet: refused (no second action to set)')
check(a(L, PM + '.putHold(1, 2, 8, "spell", 2)') is True, '1. LT + A: Healing Wave as its hold')
check(a(L, PM + '.putHold(1, 1, 8, "spell", 1)') is True, '1. the bare A: Lightning Bolt as its hold')
L.execute('advance(1)')
check(a(L, 'HDR("wc-htx-%d")' % LTA) is None and a(L, 'HDR("wc-hfx-8")') is None,
      '1. no setting of its own: no router number (every press as before)')
for col, field, want in ((2, 'fm', 'p'), (1, 'fm', 'r'), (4, 'dt', True), (3, 'dt', None), (7, 'hn', 4), (5, 'hn', 2), (9, 'hn', 6),
                         (10, 'dw', 150), (13, 'dw', 300), (19, 'dw', 1000)):
    ok = a(L, PM + '.holdMode(1, 2, 8, "normal", %d)' % col)
    got = a(L, 'HDB()[%d].%s' % (LTA, field))
    check(ok is True and got == want, '1. value %d: %s = %s' % (col, field, want), (ok, got))
for bad in (0, 20, 39, -1):
    check(a(L, '(' + PM + '.holdMode(1, 2, 8, "normal", %d))' % bad) is False, '1. value %d refused' % bad)
check(a(L, 'HDBC() == nil or HDBC()[%d] == nil' % LTA) is True, '1. per tab: In combat\'s LT + A untouched (no hold there)')
L.execute(PM + '.holdMode(1, 2, 8, "normal", 2); ' + PM + '.holdMode(1, 2, 8, "normal", 4); ' + PM + '.holdMode(1, 2, 8, "normal", 8); advance(1)')
check(a(L, 'HDR("wc-htx-%d")' % LTA) == 2 + 4 + 8 * 5, '1. the router\'s number: on the press 2 + double tap 4 + 5 looks x 8 = 46',
      a(L, 'HDR("wc-htx-%d")' % LTA))
check(a(L, PM + '.putHold(1, 2, 8, "spell", 1)') is True and a(L, 'HDB()[%d].n' % LTA) == 'Lightning Bolt'
      and a(L, 'HDB()[%d].fm' % LTA) == 'p' and a(L, 'HDB()[%d].dt' % LTA) is True and a(L, 'HDB()[%d].hn' % LTA) == 5
      and a(L, 'HDB()[%d].dw' % LTA) == 1000, '1. a new hold spell keeps the place\'s own settings')
n0 = nsent(L)
L.execute(PM + '.emit(true); advance(1)')
pmd = docs(L, n0, 'padmap')
h = None
for st in ((pmd[-1].get('m') or {}).get('sets') or []) if pmd else []:
    if st.get('set') == 2:
        for sl in st.get('slots') or []:
            if sl.get('pos') == 8:
                h = sl.get('h')
check(h is not None and h.get('fm') == 'p' and h.get('dt') == 1 and h.get('hn') == 5 and h.get('dw') == 1000,
      '1. the padmap\'s h carries them (fm, dt, hn, dw)', h)
# the fight refuses
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
check(a(L, '(' + PM + '.holdMode(1, 2, 8, "normal", 1))') is False and a(L, 'HDB()[%d].fm' % LTA) == 'p', '1. in a fight: refused')
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
# Book's code 37 + the value: the room's chosen button (the bare A)
L.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; WowCompanion.padTabCtl.enter()')
for _ in range(6):
    c = (docs(L, 0, 'padtabctl') or [{}])[-1].get('c') or {}
    if (c.get('pos') or 0) == 8:
        break
    L.execute('WowCompanion.padTabCtl.press("PADDRIGHT")')
padtab(L, 39, 38, 0, 37)
padtab(L, 4)
check(a(L, 'HDB()["f8"].dt') is True, '1. Book: 39, 38, 0, 37 then 4 = Double tap on the room\'s chosen button (the bare A)',
      a(L, 'HDB()["f8"].dt'))
padtab(L, 39, 38, 0, 37)
padtab(L, 12)
check(a(L, 'HDB()["f8"].dw') == 250, '1. ... then 12 = its window 250 ms', a(L, 'HDB()["f8"].dw'))
padtab(L, 39, 38, 0, 37)
L.execute('NOW = NOW + 3')
padtab(L, 3)
check(a(L, 'HDB()["f8"].dt') is True, '1. a value more than 2 s after its pick does nothing')
L.execute('WowCompanion.padTabCtl.leave(); advance(1)')

# ---------------------------------------------------------------- (2) main on the press with a hold (LT + A)
M = world()
M.execute(PM + '.putHold(1, 2, 8, "spell", 2); ' + PM + '.holdMode(1, 2, 8, "normal", 2); advance(1)')
n0 = nsent(M)
d = edge(M, 'PAD1', True, lt=True)
check(bars(d) == [('GPLeft8', True)] and d['kind'] == 'holdkeep', '2. LT + A On press: its button goes down ON THE KEY-DOWN, still kept', d)
check(keeps(M, n0) and keeps(M, n0)[-1].get('pos') == 8 and not keeps(M, n0)[-1].get('dt') and not keeps(M, n0)[-1].get('own'), '2. ... the keep word (a hold, no dt, Settings\' time)', keeps(M, n0)[-1:])
u = edge(M, 'PAD1', False, lt=True)
check(bars(u) == [('GPLeft8', False)] and not casts(u), '2. a tap: its release only lets it go (one press, one main)', u)
d = edge(M, 'PAD1', True, lt=True)
M.execute('LOOK(3)')
u = edge(M, 'PAD1', False, lt=True)
check(bars(d) == [('GPLeft8', True)] and u['kind'] == 'slothold' and bars(u) == [('GPLeft8', False)]
      and (casts(u) or [''])[-1] == '/cast Healing Wave', '2. held 3 looks: main at the press, the hold at the release', u)

# ---------------------------------------------------------------- (3) the bare A On release (explicit)
M.execute(PM + '.putHold(1, 1, 8, "spell", 1); ' + PM + '.holdMode(1, 1, 8, "normal", 1); advance(1)')
d = edge(M, 'PAD1', True)
check(d['kind'] == 'holdkeep' and not d['acts'], '3. the bare A On release: kept whole, nothing on the key-down', d)
u = edge(M, 'PAD1', False)
check(bars(u) == [('GPTop8', True), ('GPTop8', False)] and not casts(u), '3. ... its tap at the release: the Jump down and up', u)

# ---------------------------------------------------------------- (4) its own hold time
M.execute(PM + '.holdMode(1, 2, 8, "normal", 1); ' + PM + '.holdMode(1, 2, 8, "normal", 8); advance(1)')
n0 = nsent(M)
d = edge(M, 'PAD1', True, lt=True)
check(keeps(M, n0) and keeps(M, n0)[-1].get('need') == 5 and keeps(M, n0)[-1].get('own') == 1, '4. 5 looks on LT + A: the keep word\'s need 5, its own', keeps(M, n0)[-1:])
M.execute('LOOK(3)')
u = edge(M, 'PAD1', False, lt=True)
check(u['kind'] != 'slothold' and bars(u) == [('GPLeft8', True), ('GPLeft8', False)] and not casts(u),
      '4. held 3 looks (the Settings hold time): still the tap', u)
d = edge(M, 'PAD1', True, lt=True)
M.execute('LOOK(7)')
check(a(M, 'HB("WowCompanionCombatFace8").a["wc-hk-t"]') == 5, '4. the clock counts to its own 5 and stops',
      a(M, 'HB("WowCompanionCombatFace8").a["wc-hk-t"]'))
u = edge(M, 'PAD1', False, lt=True)
check(u['kind'] == 'slothold' and (casts(u) or [''])[-1] == '/cast Healing Wave', '4. held 5 looks: the hold', u)
check(a(M, 'CLOCK().a["wc-hn"]') == 3, '4. the clock\'s own hold time untouched (Settings\' Normal)', a(M, 'CLOCK().a["wc-hn"]'))

# ---------------------------------------------------------------- (5) double tap, main on the release (LT + A)
M.execute(PM + '.holdMode(1, 2, 8, "normal", 4); ' + PM + '.holdMode(1, 2, 8, "normal", 13); advance(1)')
n0 = nsent(M)
d = edge(M, 'PAD1', True, lt=True)
kw = keeps(M, n0)
check(d['kind'] == 'holdkeep' and not d['acts'] and kw and kw[-1].get('dt') == 1 and kw[-1].get('dw') == 300,
      '5. double tap On release: kept whole; the keep word says dt 1, dw 300', (d, kw[-1:]))
M.execute('LOOK(6)')
check(a(M, 'HB("WowCompanionCombatFace8").a["wc-hk-t"]') == 0, '5. no clock for it (no looks counted)',
      a(M, 'HB("WowCompanionCombatFace8").a["wc-hk-t"]'))
u = edge(M, 'PAD1', False, lt=True)
check(u['kind'] != 'slothold' and bars(u) == [('GPLeft8', True), ('GPLeft8', False)] and not casts(u),
      '5. let go with no code (the window passed, however long it was held): the main, never the hold', u)
d = edge(M, 'PAD1', True, lt=True)
mark(M, l=6)
u = edge(M, 'PAD1', False, lt=True)
mark(M)
check(u['kind'] == 'slothold' and not bars(u) and casts(u) == ['/cast Healing Wave'],
      '5. let go with A\'s code (the launcher: a second press inside the window): the second action alone', u)
d = edge(M, 'PAD1', True, lt=True)
mark(M, r=7)
u = edge(M, 'PAD1', False, lt=True)
mark(M)
check(u['kind'] != 'slothold' and not casts(u), '5. another control\'s code (X\'s 7): not this press\'s - the main', u)

# ---------------------------------------------------------------- (6) double tap, main on the press (the bare A: the Jump's default)
M.execute(PM + '.holdMode(1, 1, 8, "normal", 4); advance(1)')
M.execute('HDB()["f8"].fm = nil; WowCompanion.padMap.emit(true)')
M.execute(PM + '.holdMode(1, 1, 8, "normal", 13); advance(1)')        # (re-arms the router)
check(a(M, 'HDR("wc-hfx-8")') == 4, '6. the bare A: double tap, main as before (the Jump: the press): number 4', a(M, 'HDR("wc-hfx-8")'))
n0 = nsent(M)
d = edge(M, 'PAD1', True)
check(bars(d) == [('GPTop8', True)] and d['kind'] == 'native' and not keeps(M, n0),
      '6. the first press: the Jump at once, never kept (no keep word)', d)
u = edge(M, 'PAD1', False)
check(bars(u) == [('GPTop8', False)] and not casts(u), '6. ... its release lets it go', u)
mark(M, l=6)
d = edge(M, 'PAD1', True)
check(d['kind'] == 'slothold' and not bars(d) and casts(d) == ['/cast Lightning Bolt'],
      '6. the second press with A\'s code: the second action alone, on its key-down (no Jump)', d)
mark(M)
u = edge(M, 'PAD1', False)
check(not bars(u) and not casts(u), '6. ... its release: nothing', u)
d = edge(M, 'PAD1', True)
u = edge(M, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and not casts(d) and not casts(u),
      '6. the next plain press: the Jump again (one press, one action)', (d, u))
mark(M, l=3)
d = edge(M, 'PAD1', True)
mark(M)
edge(M, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and not casts(d), '6. the armed code (3) is not a double tap', d)

# ---------------------------------------------------------------- (7) the holdmap's md
n0 = nsent(M)
M.execute('WowCompanion.padMapHold().tick(true)')
hm = (docs(M, n0, 'holdmap') or [{}])[-1]
md = hm.get('md') or {}
check(md.get('bare:8') == {'p': 1, 'd': 1, 'w': 300} and md.get('lt:8', {}).get('d') == 1 and md.get('lt:8', {}).get('p') == 0
      and md.get('lt:8', {}).get('n') == 5 and md.get('lt:8', {}).get('w') == 300,
      '7. the holdmap\'s md: bare:8 press + double 300, lt:8 release + double 300 + 5 looks', hm)
n0 = nsent(M)
M.execute(PM + '.holdMode(1, 2, 8, "normal", 3); ' + PM + '.holdMode(1, 1, 8, "normal", 3)')
hm = (docs(M, n0, 'holdmap') or [{}])[-1]
check(hm and (hm.get('md') or {}).get('lt:8') == {'p': 0, 'n': 5} and 'bare:8' not in (hm.get('md') or {}),
      '7. back to Hold: lt:8 keeps its own looks only, bare:8 none (sent again at once: md is in the map\'s word)', hm)

# ---------------------------------------------------------------- (8) in a fight
F = world()
F.execute(PM + '.putHold(1, 1, 8, "spell", 1, "combat"); ' + PM + '.holdMode(1, 1, 8, "combat", 4); ' + PM + '.holdMode(1, 1, 8, "combat", 2)')
F.execute(PM + '.putHold(1, 2, 8, "spell", 2, "combat"); ' + PM + '.holdMode(1, 2, 8, "combat", 4); ' + PM + '.holdMode(1, 2, 8, "combat", 1)')
F.execute('advance(1); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
F.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight" end end')
v0 = len(lst(F, 'VIOL'))
d = edge(F, 'PAD1', True)
u = edge(F, 'PAD1', False)
mark(F, l=6)
d2 = edge(F, 'PAD1', True)
mark(F)
u2 = edge(F, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and casts(d2) == ['/cast Lightning Bolt'] and not bars(d2)
      and not casts(u2), '8. in a fight, the bare A (On press, double tap): Jump, then the second action on the coded press', (d, u, d2, u2))
d = edge(F, 'PAD1', True, lt=True)
mark(F, l=6)
u = edge(F, 'PAD1', False, lt=True)
mark(F)
d3 = edge(F, 'PAD1', True, lt=True)
u3 = edge(F, 'PAD1', False, lt=True)
check(casts(u) == ['/cast Healing Wave'] and bars(u3) == [('GPLeft8', True), ('GPLeft8', False)] and not casts(u3),
      '8. in a fight, LT + A (On release, double tap): the coded release = the second action; a plain one = the main', (u, u3))
check(len(lst(F, 'VIOL')) == v0, '8. nothing blocked in the fight', lst(F, 'VIOL'))

# ---------------------------------------------------------------- (10) the controller (the coordinator, 2026-12-07: "Make the new buttons
# reachable with the D-pad, the same way as the rest of the room's controls"): Right past the grid's right edge = the chips (focus
# "modes", mrow 1 the main, 2 the second action, 3 the time); Up / Down / Left / Right among them, Left off the row's left end back to
# the grid; A steps the value (WC.padMap.holdModeStep); B back to the grid; refused in a fight; none without a hold
C = world()
C.execute(PM + '.putHold(1, 1, 8, "spell", 1); ' + PM + '.putHold(1, 2, 8, "spell", 2); advance(1)')
C.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; WowCompanion.padTabCtl.enter()')


def ctlc(W):
    return (docs(W, 0, 'padtabctl') or [{}])[-1].get('c') or {}


def press(W, key):
    W.execute('WowCompanion.padTabCtl.press("%s"); NOW = NOW + 0.1' % key)
    return ctlc(W)


for _ in range(6):
    if (ctlc(C).get('pos') or 0) == 8 and ctlc(C).get('focus') == 'buttons':
        break
    press(C, 'PADDRIGHT')
c = ctlc(C)
check(c.get('pos') == 8 and c.get('focus') == 'buttons', '10. the cursor on the bare A', c)
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'modes' and c.get('mrow') == 1 and c.get('pos') == 8, '10. Right past the grid: the chips, the main first', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].fm') == 'r', '10. A on the main: the Jump\'s On press -> On release', a(C, 'HDB()["f8"].fm'))
c = press(C, 'PADDDOWN')
check(c.get('focus') == 'modes' and c.get('mrow') == 2, '10. Down: the second action', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dt') is True, '10. A: Hold -> Double tap')
c = press(C, 'PADDRIGHT')
check(c.get('mrow') == 3, '10. Right: the time', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dw') == 350, '10. A on the time (a double tap): its window 300 -> 350 ms', a(C, 'HDB()["f8"].dw'))
c = press(C, 'PADDLEFT')
check(c.get('mrow') == 2, '10. Left: back to the second action', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dt') is None, '10. A: Double tap -> Hold')
press(C, 'PADDRIGHT')
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].hn') == 4, '10. A on the time (a hold): Settings\' 3 looks -> 4 (0.6 s)', a(C, 'HDB()["f8"].hn'))
c = press(C, 'PADDUP')
check(c.get('mrow') == 1, '10. Up: the main', c)
c = press(C, 'PADDLEFT')
check(c.get('focus') == 'buttons' and c.get('pos') == 8, '10. Left off the main: back to the grid, the same button', c)
press(C, 'PADDRIGHT')
c = press(C, 'PAD2')
check(c.get('focus') == 'buttons' and c.get('pos') == 8, '10. B in the chips: back to the grid (not the tabs)', c)
# in a fight: refused, nothing changes
press(C, 'PADDRIGHT')
C.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].fm') == 'r', '10. A in a fight: refused (nothing changes)', a(C, 'HDB()["f8"].fm'))
C.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
press(C, 'PAD2')
# no hold on the place: no chips
C.execute('HDB()["f8"] = nil; WowCompanion.padMap.emit(true); advance(1)')
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'buttons', '10. a place with no hold: Right stays on the grid', c)
C.execute('WowCompanion.padTabCtl.leave(); advance(1)')

# ---------------------------------------------------------------- (11) LT + RT: no double tap (the coordinator, 2026-12-07: "the
# fallback is OK. For those buttons, grey out Double tap") - both triggers held, no trigger is free for the launcher's code
C.execute('ACTIONINFO[44] = { "spell", 403 }')
check(a(C, PM + '.putHold(1, 4, 8, "spell", 2)') is True, '11. LT + RT + A: a hold')
r = pk(C, PM + '.holdMode(1, 4, 8, "normal", 4)')
check(r[1] is False and r[2] == 'ltrt' and a(C, 'HDB()[44] and HDB()[44].dt') is None, '11. Double tap on LT + RT refused ("ltrt")', dict(r))
check(a(C, '(' + PM + '.holdMode(1, 4, 8, "normal", 2))') is True, '11. its other settings still go (On press)')
r = pk(C, PM + '.holdModeStep(1, 4, 8, "normal", 2)')
check(r[1] is False and r[2] == 'ltrt', '11. ... and the step to Double tap (the controller\'s A)', dict(r))

# ---------------------------------------------------------------- (12) THE TOP SCREEN'S RING (the coordinator, 2026-12-07: "The
# top-screen hold ring follows each button's own hold time and hides for double-tap buttons"): WC.padMap.placeRing(pos, set) = the
# place's double tap (no ring) and its own ring point; ActionBar's tick reads it at the press
C.execute(PM + '.putHold(1, 1, 8, "spell", 1); ' + PM + '.holdMode(1, 1, 8, "normal", 4); ' + PM + '.holdMode(1, 2, 8, "normal", 8); '
          + PM + '.holdMode(1, 2, 8, "normal", 3); advance(1); WowCompanion.padMapHold().tick(true)')
r = pk(C, PM + '.placeRing(8, 1)')
check(r[1] is True, '12. the bare A (a double tap): no ring', dict(r))
r = pk(C, PM + '.placeRing(8, 2)')
r5 = a(C, PM + '.ringSecsOf(5)')
check(r[1] is False and abs((r[2] or 0) - r5) < 1e-9 and r5 > a(C, PM + '.holdSecs()'), '12. LT + A (its own 5 looks): its own ring point',
      (dict(r), r5))
r = pk(C, PM + '.placeRing(6, 1)')
check(r[1] is False and abs((r[2] or 0) - a(C, PM + '.holdSecs()')) < 1e-9, '12. a place with nothing of its own: Settings\' point', dict(r))
ab = open(os.path.join(HERE, '..', 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion', 'ActionBar.lua'),
          encoding='utf-8').read()
check('V = "nbar47"' in ab and 'pm.placeRing' in ab and 'b.hdDbl' in ab, '12. ActionBar nbar47 reads it at the press (b.hdDbl: no ring)')

# ---------------------------------------------------------------- (9) no trace
for W, nm in ((L, 'the store'), (M, 'out of combat'), (F, 'in a fight'), (C, 'the controller')):
    check(not lst(W, 'SPY') and not lst(W, 'SNIPERR') and not lst(W, 'HANDLEERR') and not lst(W, 'ERRS'),
          '9. ' + nm + ': no SetBinding / SetCVar / macro write, no snippet / handle / event error', clean(W))

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

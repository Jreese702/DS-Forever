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
A): kept, no clock while held, the keep word says dt and dw; its release = the main (never the hold) and opens the window (PadMap m234:
the router times it, 300 ms = 2 of the clock's looks); a key-down inside it = the second action on that key-down, its release nothing;
the press after a double, or after the window shut, is a first press again; (6) DOUBLE TAP, MAIN ON THE PRESS (the bare A: the Jump's
default): never kept, the Jump at once; a key-down inside the window = the hold text alone (no Jump, nothing on its release); the next
plain press jumps again; a code on a trigger's axis means nothing now; (7) the holdmap's md; (8) in a fight: both double taps, nothing
blocked; (9) no trace. Needs lupa. Exit code 1 on any failure."""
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
check('local PV = "m248"' in pm and 'm226 BUTTON MODES' in pm and 'm225 JUMP ON THE PRESS' in pm, '0. PadMap m226 (m225 kept)')
check('local BV = "b111"' in bk and 'b101 BUTTON MODES' in bk and 'P2.P4[37] = function() P2.p4m = GetTime() end' in bk, '0. Book b101: code 37')
check('local CV = "p79"' in ptc and 'holdMode = function(col)' in ptc and 'local function pressModes(key)' in ptc, '0. PadTabCtl p68: holdMode, the chips by the D-pad')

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
check(a(L, 'HDR("wc-htx-%d")' % LTA) == 2 + 4 + 8 * 5 + 64 * 5,
      '1. the router\'s number: on the press 2 + double tap 4 + 5 looks x 8 + the 1000 ms window\'s 5 looks x 64 = 366',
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
      '5. its release (however long it was held): the main, never the hold', u)
check(a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]') == '/cast Healing Wave' and a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-w"]') == 2,
      '5. ... and it opens the window (300 ms = 2 looks)', (a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]'),
                                                            a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-w"]')))
d = edge(M, 'PAD1', True, lt=True)
check(d['kind'] == 'slothold' and not bars(d) and casts(d) == ['/cast Healing Wave'],
      '5. a key-down inside the window: the second action alone, on that key-down', d)
u = edge(M, 'PAD1', False, lt=True)
check(not bars(u) and not casts(u), '5. ... its release: nothing', u)
d = edge(M, 'PAD1', True, lt=True)
u = edge(M, 'PAD1', False, lt=True)
check(d['kind'] == 'holdkeep' and bars(u) == [('GPLeft8', True), ('GPLeft8', False)] and not casts(u),
      '5. the press after a double: a first press again (kept, the main at its release)', (d, u))
M.execute('LOOK(1)')
d = edge(M, 'PAD1', True, lt=True)
edge(M, 'PAD1', False, lt=True)
check(d['kind'] == 'slothold' and casts(d) == ['/cast Healing Wave'],
      '5. one look after the release: still inside the 2 looks - the second action', d)
d = edge(M, 'PAD1', True, lt=True)
edge(M, 'PAD1', False, lt=True)
M.execute('LOOK(2)')
check(a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]') is not None, '5. m237: two looks: still open (one look more for the game lag)',
      a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]'))
M.execute('LOOK(1)')
check(a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]') is None, '5. three looks: the clock shut the window',
      a(M, 'HB("WowCompanionCombatFace8").a["wc-dt-o"]'))
d = edge(M, 'PAD1', True, lt=True)
mark(M, l=6)
u = edge(M, 'PAD1', False, lt=True)
mark(M)
check(d['kind'] == 'holdkeep' and not casts(d) and bars(u) == [('GPLeft8', True), ('GPLeft8', False)],
      '5. after the window: a first press (kept, the main)', (d, u))
M.execute('LOOK(2)')

# ---------------------------------------------------------------- (6) double tap, main on the press (the bare A: the Jump's default)
M.execute(PM + '.holdMode(1, 1, 8, "normal", 4); advance(1)')
M.execute('HDB()["f8"].fm = nil; WowCompanion.padMap.emit(true)')
M.execute(PM + '.holdMode(1, 1, 8, "normal", 13); advance(1)')        # (re-arms the router)
check(a(M, 'HDR("wc-hfx-8")') == 4 + 64 * 2, '6. the bare A: double tap, main as before (the Jump: the press), 300 ms: number 4 + 2 x 64',
      a(M, 'HDR("wc-hfx-8")'))
n0 = nsent(M)
d = edge(M, 'PAD1', True)
check(bars(d) == [('GPTop8', True)] and d['kind'] == 'native' and not keeps(M, n0),
      '6. the first press: the Jump at once, never kept (no keep word)', d)
u = edge(M, 'PAD1', False)
check(bars(u) == [('GPTop8', False)] and not casts(u), '6. ... its release lets it go', u)
d = edge(M, 'PAD1', True)
check(d['kind'] == 'slothold' and not bars(d) and casts(d) == ['/cast Lightning Bolt'],
      '6. the second press inside the window (no trigger code): the second action alone, on its key-down (no Jump)', d)
u = edge(M, 'PAD1', False)
check(not bars(u) and not casts(u), '6. ... its release: nothing', u)
d = edge(M, 'PAD1', True)
u = edge(M, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and not casts(d) and not casts(u),
      '6. the next plain press: the Jump again (one press, one action)', (d, u))
M.execute('LOOK(3)')
mark(M, l=6)
d = edge(M, 'PAD1', True)
mark(M)
edge(M, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and not casts(d), '6. three looks after the release (m237): the window shut - the Jump (A\'s old code on an axis means nothing now)', d)
M.execute('LOOK(2)')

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
d2 = edge(F, 'PAD1', True)
u2 = edge(F, 'PAD1', False)
check(bars(d) == [('GPTop8', True)] and bars(u) == [('GPTop8', False)] and casts(d2) == ['/cast Lightning Bolt'] and not bars(d2)
      and not casts(u2), '8. in a fight, the bare A (On press, double tap): Jump, then the second action on the second press', (d, u, d2, u2))
d = edge(F, 'PAD1', True, lt=True)
u = edge(F, 'PAD1', False, lt=True)
d3 = edge(F, 'PAD1', True, lt=True)
u3 = edge(F, 'PAD1', False, lt=True)
check(bars(u) == [('GPLeft8', True), ('GPLeft8', False)] and not casts(u) and casts(d3) == ['/cast Healing Wave'] and not casts(u3),
      '8. in a fight, LT + A (On release, double tap): the main at the first release, the second action on the second press', (u, d3, u3))
check(len(lst(F, 'VIOL')) == v0, '8. nothing blocked in the fight', lst(F, 'VIOL'))

# ---------------------------------------------------------------- (10) the controller: THE SKILL GEAR (PadTabCtl p71; the user,
# 2026-12-09: "a little settings gear next to each skill so that we can have more space for the individual settings"): Right past the
# grid's right edge = the gears (focus "modes", mrow 1 the Press row's, 2 the Hold row's); A / Right opens that skill's page (focus
# "sheet", srow its rows: the Press page the main; the Hold page the second action and the time); A steps the value
# (WC.padMap.holdModeStep); B back to the gear, B again back to the grid; refused in a fight; no gear without a hold out of combat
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
check(c.get('focus') == 'skills' and c.get('krow') == 1 and c.get('pos') == 8 and c.get('note') == 'to-skills',
      '10. (p74) Right past the grid: the skills, the Press row', c)
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'modes' and c.get('mrow') == 1 and c.get('pos') == 8, '10. Right on the skills: the gears, the Press row\'s first', c)
c = press(C, 'PAD1')
check(c.get('focus') == 'sheet' and c.get('sheet') == 1 and c.get('srow') == 1, '10. A on the Press gear: its page, the main row', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].fm') == 'r', '10. A on the main: the Jump\'s On press -> On release', a(C, 'HDB()["f8"].fm'))
press(C, 'PADDLEFT')
check(a(C, 'HDB()["f8"].fm') == 'p', '10b. Left on the main: On press (the left choice)', a(C, 'HDB()["f8"].fm'))
press(C, 'PADDLEFT')
check(a(C, 'HDB()["f8"].fm') == 'p', '10b. Left again: still On press', a(C, 'HDB()["f8"].fm'))
press(C, 'PADDRIGHT')
check(a(C, 'HDB()["f8"].fm') == 'r', '10b. Right: On release', a(C, 'HDB()["f8"].fm'))
c = press(C, 'PADDDOWN')
check(c.get('srow') == 1, '10. Down on the Press page out of combat: one row only (no alert out of combat)', c)
c = press(C, 'PAD2')
check(c.get('focus') == 'modes' and c.get('mrow') == 1, '10. B on the page: back to its gear', c)
c = press(C, 'PADDDOWN')
check(c.get('focus') == 'modes' and c.get('mrow') == 2, '10. Down: the Hold row\'s gear', c)
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'sheet' and c.get('sheet') == 2 and c.get('srow') == 1, '10. Right on the Hold gear: its page, the second action', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dt') is True, '10. A: Hold -> Double tap')
c = press(C, 'PADDDOWN')
check(c.get('srow') == 2, '10. Down: the time', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dw') == 350, '10. A on the time (a double tap): its window 300 -> 350 ms', a(C, 'HDB()["f8"].dw'))
c = press(C, 'PADDUP')
check(c.get('srow') == 1, '10. Up: back to the second action', c)
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].dt') is None, '10. A: Double tap -> Hold')
press(C, 'PADDDOWN')
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].hn') == 4, '10. A on the time (a hold): Settings\' 3 looks -> 4 (0.6 s)', a(C, 'HDB()["f8"].hn'))
# feat/ctl-sheet-choices (m236): Left / Right walk the choices side by side, stopping at the row's ends; A still the next round
press(C, 'PADDRIGHT')
check(a(C, 'HDB()["f8"].hn') == 5, '10b. Right on the time: 4 -> 5 looks', a(C, 'HDB()["f8"].hn'))
press(C, 'PADDLEFT'); press(C, 'PADDLEFT')
check(a(C, 'HDB()["f8"].hn') == 3, '10b. Left twice: 5 -> 3 looks (down, not round)', a(C, 'HDB()["f8"].hn'))
for _ in range(4):
    press(C, 'PADDLEFT')
check(a(C, 'HDB()["f8"].hn') == 2, '10b. Left past the first: it stops at 2 looks (0.2 s)', a(C, 'HDB()["f8"].hn'))
press(C, 'PADDUP')
press(C, 'PADDRIGHT')
check(a(C, 'HDB()["f8"].dt') is True, '10b. Right on the second spell: Double tap')
press(C, 'PADDRIGHT')
check(a(C, 'HDB()["f8"].dt') is True, '10b. Right again: stays Double tap (the end)')
press(C, 'PADDLEFT')
check(a(C, 'HDB()["f8"].dt') is None, '10b. Left: Hold')
press(C, 'PADDDOWN')
c = press(C, 'PAD2')
check(c.get('focus') == 'modes' and c.get('mrow') == 2, '10. B: back to the Hold gear', c)
c = press(C, 'PAD2')
check(c.get('focus') == 'skills' and c.get('krow') == 2 and c.get('pos') == 8,
      '10. (p74) B on the gears: back to the skills, the gear\'s row (Hold)', c)
c = press(C, 'PAD2')
check(c.get('focus') == 'buttons' and c.get('pos') == 8, '10. B on the skills: back to the grid (not the tabs)', c)
press(C, 'PADDRIGHT')
press(C, 'PADDRIGHT')
c = press(C, 'PADDLEFT')
check(c.get('focus') == 'skills' and c.get('krow') == 1 and c.get('pos') == 8, '10. (p74) Left off the gears: back to the skills, the Press row', c)
c = press(C, 'PADDLEFT')
check(c.get('focus') == 'buttons' and c.get('pos') == 8, '10. Left off the skills: back to the grid, the same button', c)
# in a fight: refused, nothing changes
press(C, 'PADDRIGHT')
press(C, 'PADDRIGHT')
press(C, 'PAD1')
C.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
press(C, 'PAD1')
check(a(C, 'HDB()["f8"].fm') == 'r', '10. A in a fight: refused (nothing changes)', a(C, 'HDB()["f8"].fm'))
C.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
press(C, 'PAD2')
press(C, 'PAD2')
press(C, 'PAD2')
# no hold on the place: no gears out of combat
C.execute('HDB()["f8"] = nil; WowCompanion.padMap.emit(true); advance(1)')
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'skills', '10. a place with no hold (Out of combat): Right reaches the skills', c)
c = press(C, 'PADDRIGHT')
check(c.get('focus') == 'skills', '10. ... and Right there stays on the skills (no gear without a hold)', c)
press(C, 'PAD2')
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
check('V = "nbar56"' in ab and 'pm.placeRing' in ab and 'b.hdDbl' in ab, '12. ActionBar nbar47 reads it at the press (b.hdDbl: no ring)')

# ---------------------------------------------------------------- (13) THE SKILL ALERT (PadMap m230, Book b108, PadTabCtl p71; the user,
# 2026-12-09: "visually alerts the player when the skill is ready, and usable (or if its used for buffs then it should flash if they
# enter combat and its missing since we cant see buffs in combat)"): per character, per place, In combat only; the touch path (padtab
# 39, 38, 0, 37 then 20 / 21 then the op), the controller's page (the In combat tab: the alert's six rows), the padmap's `al`, the app's
# "salert" document; a buff's check = the last out-of-combat read carried into the fight, its own cast clears it
AL = world()
AL.execute('ACTIONINFO[20] = { "spell", 403 }; advance(0.5)')
check(a(AL, PM + '.putHold(1, 2, 8, "spell", 3, "combat")') is True, '13. LT + A: an In combat hold (Lightning Shield)')
n0 = nsent(AL)
padtab(AL, 39, 38, 0, 37, 20, 1)
AL.execute('advance(1)')
check(a(AL, 'WowCompanionSpellsDB.alertBy == nil') is True, '13. with the room not entered (no cursor): nothing stored')


def alof(W, k):
    return W.eval('(function() for _, t in pairs(WowCompanionSpellsDB.alertBy or {}) do return t[%s] end end)()' % k)


# the cursor is the room's: open it on LT + A first (touch's code 37 goes to the button the cursor is on)
AL.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; WowCompanion.padTabCtl.enter()')
for _ in range(10):
    c = ctlc(AL)
    if c.get('set') == 2 and c.get('pos') == 8 and c.get('focus') == 'buttons':
        break
    if c.get('focus') != 'buttons':
        press(AL, 'PADDDOWN')
    elif c.get('set') != 2:
        AL.execute('WowCompanion.padTabCtl.state().set = 2')
        press(AL, 'PADDLEFT')
    else:
        press(AL, 'PADDRIGHT')
AL.execute('local t = WowCompanion.padTabCtl.state(); t.set, t.pos, t.focus = 2, 8, "buttons"')
AL.execute('WowCompanion.padTabCtl.press("PADRSHOULDER"); NOW = NOW + 0.1')
c = ctlc(AL)
check(c.get('view') == 'combat' and c.get('shown') == 2 and c.get('pos') == 8, '13. the room on the In combat tab, LT + A', c)
padtab(AL, 39, 38, 0, 37, 20, 1)
AL.execute('advance(1)')
m = alof(AL, LTA)
check(m is not None and m['m'] is not None and m['m']['st'] == 2 and m['m']['c'] == 1 and m['m']['i'] == 2,
      '13. touch: code 37, 20, 1 = the Press alert on (pulse, gold, medium: m235 the default)', m and dict(m['m'] or {}))
for op, field, want in ((4, 'st', 3), (8, 'c', 3), (14, 'i', 3), (17, 'sp', 3)):
    padtab(AL, 39, 38, 0, 37, 20, op)
    AL.execute('advance(0.3)')
    got = alof(AL, LTA)['m'][field]
    check(got == want, '13. touch op %d: %s = %d' % (op, field, want), got)
padtab(AL, 39, 38, 0, 37, 21, 19)
AL.execute('advance(0.3)')
al = alof(AL, LTA)['a']
check(al is not None and al['b'] == 1, '13. touch: 21 then 19 = the hold\'s alert on, a buff\'s check', al and dict(al))
pm_doc = (docs(AL, 0, 'padmap') or [{}])[-1].get('m') or {}
sets = pm_doc.get('sets') or []
sl2 = [x for x in sets if isinstance(x, dict) and x.get('set') == 2]
slot = ([y for y in sl2[0]['slots'] if isinstance(y, dict) and y.get('pos') == 8] or [{}])[0] if sl2 else {}
check(isinstance(slot, dict) and (slot.get('al') or {}).get('a', {}).get('b') == 1 and (slot.get('al') or {}).get('m', {}).get('st') == 3,
      '13. the padmap slot carries `al` (m and a)', slot.get('al') if isinstance(slot, dict) else slot)
# the controller's page on the In combat tab: Right = the gears, A = the Press page: the main, then the alert's six rows
c = press(AL, 'PADDRIGHT')
check(c.get('focus') == 'skills' and c.get('krow') == 1, '13. (p74) Right: the skills (In combat tab)', c)
c = press(AL, 'PADDRIGHT')
check(c.get('focus') == 'modes' and c.get('mrow') == 1, '13. the gears (In combat tab)', c)
c = press(AL, 'PAD1')
check(c.get('focus') == 'sheet' and c.get('sheet') == 1, '13. A: the Press page', c)
c = press(AL, 'PADDDOWN')       # aon
c = press(AL, 'PADDDOWN')       # ast
press(AL, 'PAD1')
check(alof(AL, LTA)['m']['st'] == 4, '13. A on the style: flash -> outline', alof(AL, LTA)['m']['st'])
press(AL, 'PADDLEFT')
check(alof(AL, LTA)['m']['st'] == 3, '13. Left on the style: outline -> flash', alof(AL, LTA)['m']['st'])
for _ in range(10):
    press(AL, 'PADDDOWN')
c = ctlc(AL)
check(c.get('srow') == 7, '13. the Press page has seven rows (the main, the alert\'s six)', c)
press(AL, 'PADDUP'); press(AL, 'PADDUP'); press(AL, 'PADDUP'); press(AL, 'PADDUP'); press(AL, 'PADDUP')
c = press(AL, 'PAD1')
check(c.get('srow') == 2 and alof(AL, LTA)['m'] is None, '13. A on the alert\'s On row: off', alof(AL, LTA))
press(AL, 'PAD1')
check(alof(AL, LTA)['m'] is not None, '13. A again: on')
press(AL, 'PAD2'); press(AL, 'PAD2'); press(AL, 'PAD2')
# the app's document: the spells and the missing buffs
d = (docs(AL, n0, 'salert') or [None])[-1]
check(d is not None and {x['id'] for x in d['a']} == {403, 324} and d['ms'] == [], '13. "salert": Lightning Bolt and Lightning Shield, none missing', d)
# a fight starting with Lightning Shield missing (the last read out of combat had none): it is missing; its cast clears it
AL.execute('AURAS.player = {}; fire("UNIT_AURA", "player"); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
d = docs(AL, n0, 'salert')[-1]
check(d['ms'] == [324], '13. the fight starts without the buff: Lightning Shield missing', d)
check(a(AL, PM + '.alertMissing(324)') is True and a(AL, PM + '.alertMissing(403)') is not True, '13. alertMissing: the buff only')
AL.execute('AURAS.player = { secret = true, "x" }; fire("UNIT_AURA", "player"); advance(0.2)')
check(a(AL, PM + '.alertMissing(324)') is True, '13. a fight\'s (secret) auras are never read: still missing')
AL.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "player", "g", 324); advance(0.2)')
d = docs(AL, n0, 'salert')[-1]
check(d['ms'] == [] and a(AL, PM + '.alertMissing(324)') is not True, '13. its cast in the fight clears it', d)
AL.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
# the buff up before the fight: not missing
AL.execute('AURAS.player = { "Lightning Shield" }; fire("UNIT_AURA", "player"); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
check(a(AL, PM + '.alertMissing(324)') is not True, '13. the buff up at the fight\'s start: not missing')
st0 = alof(AL, LTA)['m']['st']
padtab(AL, 39, 38, 0, 37, 20, 4 if st0 != 3 else 5)
AL.execute('advance(0.3)')
check(alof(AL, LTA)['m']['st'] == st0, '13. in a fight: the setting is refused', alof(AL, LTA)['m']['st'])
AL.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
check(a(AL, 'WowCompanion.padMap.alertSpells()[403] ~= nil') is True, '13. alertSpells: the top bar\'s list by spell id')
ab2 = open(os.path.join(HERE, '..', 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion', 'ActionBar.lua'), encoding='utf-8').read()
check('V = "nbar56"' in ab2 and 'function NB.alertTick(fight)' in ab2 and 'pm.alertPlaces' in ab2 and 'isActive' in ab2,
      '13. ActionBar nbar48 draws it on the top bar (usable + isActive, the missing buff)')
# m231 EACH BUTTON ITS OWN: the same spell on two places, each its own look (the salert's `pl`, the top bar's alertPlaces)
AL.execute('ACTIONINFO[32] = { "spell", 403 }; advance(0.3)')         # LT + RT... set 3 (ZR) + A: slot 32 on page 1
AL.execute('local t = WowCompanion.padTabCtl.state(); t.set, t.pos, t.focus = 3, 8, "buttons"; WowCompanion.padTabCtl.press("PADDUP"); NOW = NOW + 0.1')
AL.execute('local t = WowCompanion.padTabCtl.state(); t.set, t.pos, t.focus = 3, 8, "buttons"')
padtab(AL, 39, 38, 0, 37, 20, 1)
padtab(AL, 39, 38, 0, 37, 20, 10)
AL.execute('advance(0.5)')
pls = a(AL, PM + '.alertPlaces(1)')
p28, p38 = pls[28], pls[38]
check(p28 is not None and p38 is not None and p28['id'] == 403 and p38['id'] == 403 and p38['m']['c'] == 5 and p28['m']['c'] != 5,
      '13. one spell on two places: each place its own look', (p28 and dict(p28['m']), p38 and dict(p38['m'])))
d = docs(AL, n0, 'salert')[-1]
pl = {(x['s'], x['p']): x for x in d.get('pl', [])}
check((2, 8) in pl and (3, 8) in pl and pl[(3, 8)]['m']['c'] == 5 and pl[(2, 8)]['ida'] == 324, '13. "salert" pl: the places of the page, each its own', d.get('pl'))
check('local PV = "m248"' in pm and 'local BV = "b111"' in bk and 'local CV = "p79"' in ptc, '13. the tags m230 / b108 / p71')

# ---------------------------------------------------------------- (14) THE SKILLS (PadTabCtl p74; the user on test 1642: "make it an A
# to select the button and then the cursor moves over to the right"): A on a button = its skills (krow 1 Press, 2 Hold when a hold can
# go there); Up / Down between them, Right the row's gear, B from the gear back to the skills, B / Left from the skills to the grid; p76
# (the user, 2026-12-13: "move the move button out of that menu and above the select button before pressing A and put it on x"): X on
# a button is Move again (a carry, the cursor on the grid), the skills' X / Y move nothing; Y on the buttons nothing; the In combat tab's
# buttons a third row, In melee (krow 3, the doc's xr)
K = world()
K.execute(PM + '.putHold(1, 1, 8, "spell", 1); advance(1)')
K.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; WowCompanion.padTabCtl.enter()')
K.execute('local t = WowCompanion.padTabCtl.state(); t.pos, t.focus = 8, "buttons"')
c = press(K, 'PAD4')
check(c.get('focus') == 'buttons' and not c.get('chooser') and not c.get('carry'), '14. Y on a button (Out of combat): nothing (no hold chooser)', c)
c = press(K, 'PAD3')
check(c.get('focus') == 'buttons' and not c.get('carry') and c.get('note') == 'locked',
      '14. X on the bare A (Out of combat): Move - the Jump is fixed, "locked", nothing carried', c)
c = press(K, 'PAD1')
check(c.get('focus') == 'skills' and c.get('krow') == 1 and c.get('pos') == 8 and c.get('note') == 'to-skills' and not c.get('chooser'),
      '14. A on a button: its skills, the Press row (no chooser yet)', c)
c = press(K, 'PADDUP')
check(c.get('focus') == 'skills' and c.get('krow') == 1, '14. Up on the Press row: stays', c)
c = press(K, 'PADDDOWN')
check(c.get('focus') == 'skills' and c.get('krow') == 2, '14. Down: the Hold row (a hold can go on the bare A)', c)
c = press(K, 'PADDDOWN')
check(c.get('krow') == 2 and not c.get('xr'), '14. Down on the Hold row: stays (two rows Out of combat: no In melee row there)', c)
c = press(K, 'PADDRIGHT')
check(c.get('focus') == 'modes' and c.get('mrow') == 2 and c.get('pos') == 8, '14. Right on the Hold row: its own gear (mrow 2)', c)
c = press(K, 'PAD2')
check(c.get('focus') == 'skills' and c.get('krow') == 2, '14. B on the gear: back to the skills, its row', c)
c = press(K, 'PADDUP')
check(c.get('krow') == 1, '14. Up: the Press row', c)
c = press(K, 'PADDRIGHT')
check(c.get('focus') == 'modes' and c.get('mrow') == 1, '14. Right on the Press row: its gear (mrow 1)', c)
c = press(K, 'PADDLEFT')
check(c.get('focus') == 'skills' and c.get('krow') == 1, '14. Left on the gear: back to the skills, its row', c)
c = press(K, 'PAD2')
check(c.get('focus') == 'buttons' and c.get('pos') == 8 and c.get('note') == 'to-buttons', '14. B on the skills: the grid, the same button', c)
press(K, 'PAD1')
c = press(K, 'PAD1')
check(c.get('focus') == 'skills' and not c.get('chooser') and c.get('note') == 'locked',
      '14. A on the bare A\'s Press row (the Jump, fixed): "locked" (the old A)', c)
press(K, 'PADDDOWN')
c = press(K, 'PAD1')
check((c.get('chooser') or {}).get('hold') is True, '14. A on the Hold row: the HOLD chooser (the old Y)', c)
c = press(K, 'PAD2')
check(c.get('focus') == 'skills' and not c.get('chooser'), '14. B closes the chooser: back on the skills', c)
press(K, 'PAD2')
K.execute('local t = WowCompanion.padTabCtl.state(); t.pos, t.focus = 1, "buttons"')
press(K, 'PAD1')
c = press(K, 'PAD1')
check(c.get('focus') == 'skills' and (c.get('chooser') or {}).get('list') is not None and not (c.get('chooser') or {}).get('hold'),
      '14. A on a changeable button\'s Press row: the chooser (the old A)', c)
press(K, 'PAD2')
c = press(K, 'PAD4')
check(c.get('focus') == 'skills' and not c.get('carry') and c.get('note') == 'move-x',
      '14. Y on the skills: nothing (p76: Move is X on the button), the cursor stays', c)
press(K, 'PAD2')
K.execute('ACTIONINFO[1] = { "spell", 403 }; advance(0.5)')
press(K, 'PAD1')
c = press(K, 'PAD3')
check(c.get('focus') == 'skills' and not c.get('carry') and c.get('note') == 'move-x', '14. X on the skills: nothing either (p76)', c)
press(K, 'PAD2')
c = press(K, 'PAD3')
check(c.get('focus') == 'buttons' and (c.get('carry') or {}).get('pos') == 1 and c.get('note') == 'carry',
      '14. X on the button: a carry of it, the cursor on the grid (p76: "put it on x")', c)
c = press(K, 'PAD2')
check(not c.get('carry') and c.get('focus') == 'buttons', '14. B: the carry put back', c)
# a button with no Hold row (B on the Out of combat tab: its hold is Back, no hold chooser): Down stays on the Press row
K.execute('local t = WowCompanion.padTabCtl.state(); t.pos, t.focus = 7, "buttons"')
c = press(K, 'PAD1')
check(c.get('focus') == 'skills' and c.get('krow') == 1 and c.get('pos') == 7, '14. A on B: its skills', c)
c = press(K, 'PADDDOWN')
check(c.get('focus') == 'skills' and c.get('krow') == 1, '14. Down on B (no Hold row out of combat): stays on the Press row', c)
press(K, 'PAD2')
# the In combat tab: X / Y on the buttons nothing, A the skills
K.execute('WowCompanion.padTabCtl.press("PADRSHOULDER"); NOW = NOW + 0.1')
K.execute('local t = WowCompanion.padTabCtl.state(); t.pos, t.focus = 8, "buttons"')
c = press(K, 'PAD4')
check(c.get('view') == 'combat' and c.get('focus') == 'buttons' and not c.get('chooser'), '14. Y on a button (In combat tab): nothing', c)
c = press(K, 'PAD3')
check(c.get('focus') == 'buttons' and not c.get('carry') and c.get('note') == 'locked',
      '14. X on the bare A (In combat tab): Move - the Jump is fixed, "locked", nothing carried', c)
c = press(K, 'PAD1')
check(c.get('focus') == 'skills' and c.get('krow') == 1 and c.get('xr') == 1, '14. A on a button (In combat tab): its skills (the doc\'s xr: an In melee row)', c)
press(K, 'PADDDOWN')
c = press(K, 'PADDDOWN')
check(c.get('focus') == 'skills' and c.get('krow') == 3, '14. Down, Down (In combat tab): the third row, In melee (p76)', c)
c = press(K, 'PADDDOWN')
check(c.get('krow') == 3, '14. Down on it: stays (three rows)', c)
K.execute('WowCompanion.padTabCtl.leave(); advance(1)')

# ---------------------------------------------------------------- (9) no trace
for W, nm in ((L, 'the store'), (M, 'out of combat'), (F, 'in a fight'), (C, 'the controller'), (AL, 'the skill alert'), (K, 'the skills')):
    check(not lst(W, 'SPY') and not lst(W, 'SNIPERR') and not lst(W, 'HANDLEERR') and not lst(W, 'ERRS'),
          '9. ' + nm + ': no SetBinding / SetCVar / macro write, no snippet / handle / event error', clean(W))

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

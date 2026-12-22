"""THE IN MELEE ROW IN THE CONTROLLER ROOM (PadTabCtl p76 / p77, Book b110, PadMap m240 / m241), off-device: the REAL add-on files under
tools/wowstub.py's game with STRICT laid over it, the world tools/test_melee_set.py makes (its PRE: the class's book, the soft enemy).

    python -B tools/test_swap_room.py

The user, 2026-12-13, after two tabs were tried: "Okay sorry I actually think the way that you originally had it makes so much more
sense. The three buttons except we still need a settings button on the melee one and then move the move button out of that menu and
above the select button before pressing A and put it on x"; before it: "No wrong this needs to be in combat ONLY".

Proves: (0) the tags; (1) THE THREE ROWS, IN COMBAT ONLY: on the In combat tab a chosen button's skills are Press, Hold and In melee
(krow 3; the doc's xr), Down stops there; on the Out of combat tab two rows, no xr; never on B; LB / RB the top tabs; (2) THE IN MELEE
ROW'S CHOOSER: A on it = the swap chooser (the book's spells, no Clear yet); a pick puts the In combat tab's In melee spell, the room back
on the grid; out of a fight the press is not the swap, in a fight in melee it casts it; (3) ITS GEAR: Right on the row = its own gear
(the doc's mg 3), A its page (sheet 3: the skill alert's six rows), A on the first row = the alert on (side 3, the press's own
untouched), Right on its colour the next one, B back to that gear, Up the Press row's gear (its page sheet 1), Left back on the row; with
a hold there the gears 1, 2, 3; (4) MOVE ON X: X on a button = a carry, B puts it back; X / Y on the skills move nothing ("move-x"); (5)
THE CHOOSER'S CLEAR: pinned only with an In melee spell, asks first, then clears it; no spell = no gear on the row; (6) BY TOUCH: code 37
then 22 = the chooser (In combat only: Out of combat "swap-combat-tab"), the cursor on the row, a finger's spell puts it; code 37 then 27
then the op = the In melee alert (side 3); 20 then the op the press's own still; p77: a finger on B, 20 then the op = its press's alert
(21, a hold's side, still refused by PadMap); (7) SETTINGS ON / OFF by code 37 then 26 / 23: Off = no
In melee row (xr gone, Down stops on Hold); (8) no trace. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from wowstub import SRC, boot_world, docs

HERE = os.path.dirname(os.path.abspath(__file__))
BARS = re.search(r"\nPRE = r'''(.*?)'''", open(os.path.join(HERE, 'test_ltrt_stancebar.py'), encoding='utf-8').read(), re.S).group(1)
HC = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
PADS = re.search(r"\nPADS = r'''(.*?)'''", HC, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", HC, re.S).group(1)
MS = open(os.path.join(HERE, 'test_melee_set.py'), encoding='utf-8').read()
MSPRE = re.search(r"\nPRE = r'''(.*?)'''", MS, re.S).group(1)

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


BOOK = '{ { 2973, "Raptor Strike" }, { 2974, "Wing Clip" }, { 1495, "Mongoose Bite" }, { 3044, "Arcane Shot" } }'
PM = 'WowCompanion.padMap'
CTL = 'WowCompanion.padTabCtl'


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def world():
    L, errs = boot_world(pre=BARS + PADS + MSPRE.replace("@@CLASS@@", "HUNTER").replace("@@BOOK@@", BOOK))
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute(AFTER)
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); driveStates()')
    return L


def ctl(L):
    return (docs(L, 0, 'padtabctl') or [{}])[-1].get('c') or {}


def key(L, k):
    L.execute(CTL + '.press("%s"); advance(0.05)' % k)


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def enter(L, combat=False):
    L.execute('local c = WowCompanion._spellsBook.ctl; c.croom, c.ctrlTab, c.onTabs = true, true, true; ' + CTL + '.enter()')
    want = 'combat' if combat else 'normal'
    for _ in range(6):                       # the room keeps the tab it was left on: LB / RB to the one wanted
        if ctl(L).get('view') == want:
            break
        key(L, "PADRSHOULDER" if combat else "PADLSHOULDER")
    for _ in range(8):
        if (ctl(L).get('pos') or 0) == 8:
            break
        key(L, "PADDRIGHT")


def leave(L):
    L.execute(CTL + '.leave(); advance(0.5)')


def to_row(L, want):
    for _ in range(4):
        if ctl(L).get('krow') == want:
            return
        key(L, "PADDDOWN" if (ctl(L).get('krow') or 1) < want else "PADDUP")


def pick(L, spell_id):
    """the chooser's cursor down to the spell [spell_id], then A"""
    for _ in range(8):
        rows = lst(L, CTL + '.chooserRows()')
        r = rows[(ctl(L).get('chooser') or {}).get('row', 1) - 1] if rows else None
        if r is not None and dict(r).get('id') == spell_id:
            break
        key(L, "PADDDOWN")
    key(L, "PAD1")
    L.execute('advance(1)')


def press_a(L):
    out = []
    for down in (True, False):
        name, kind, acts, log = L.eval('EDGE')("PAD1", down, False, False)
        for a in (acts.values() if acts is not None else []):
            a = dict(a)
            if a.get('kind') == 'macroline':
                out.append(a.get('line'))
            elif a.get('kind') == 'bar':
                out.append(a.get('btn') + ('+' if a.get('down') else '-'))
    L.execute('advance(0.1)')
    return out


def fight(L, on=True):
    if on:
        L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(0.5)')
    else:
        L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates(); advance(1)')
    L.execute('advance(0.3); tick(0.05); tick(0.05); tick(0.05)')


def place(L):
    """the bare A's looks (alertPlaces: set 1, place 8)"""
    return L.eval('%s.alertPlaces()[18]' % PM)


def casts(r):
    return [x for x in r if x and x.startswith('/cast')]


# ---------------------------------------------------------------- (0) the tags
ptc, bk, pm = SRC['padtabctl'], SRC['book'], SRC['padmap']
check('local CV = "p81"' in ptc and "p77 B'S ALERT BY TOUCH" in ptc
      and 'p76 THE IN MELEE ROW, ITS GEAR, MOVE ON X, IN COMBAT ONLY' in ptc and 'p75 THE MELEE / RANGE SWAP' in ptc
      and 'function PTX.meleeThere()' in ptc and 'function PTX.rows()' in ptc and 'PTX.tab(' not in ptc and 'mtab' not in ptc
      and 'meleeTab' not in ptc, "0. PadTabCtl p77 (p76: the third row again, its gear, Move on X; p75's note kept; no tabs)")
check('local BV = "b112"' in bk and 'b110 THE IN MELEE ROW' in bk and 'b109 THE MELEE / RANGE SWAP' in bk and 'pt.swapOpen' in bk
      and 'meleeTab' not in bk and 'if col == 27 then P2.p4al = { w = 3, at = GetTime() } return end' in bk,
      "0. Book b110: code 37 then 27 = the In melee alert (b109's 22-26 kept)")
check('putSwap = function(page, set, pos, kind, v, tab)' in pm and 'swapAt = function(page, set, pos, tab)' in pm
      and 'alertStep = function(page, set, pos, w, row, dir, wrap)' in pm, "0. PadMap m240's API")

# ---------------------------------------------------------------- (1) the three rows, In combat only
L = world()
check(clean(L) == {}, "1. the world loads clean", clean(L))
enter(L)
c = ctl(L)
check(c.get('pos') == 8 and c.get('view') == 'normal' and not c.get('xr'), "1. the Out of combat tab, A chosen: no In melee row (no xr)", c)
key(L, "PAD1")
for _ in range(3):
    key(L, "PADDDOWN")
c = ctl(L)
check(c.get('focus') == 'skills' and c.get('krow') == 2, "1. Out of combat: Down stops on Hold (two rows)", c)
key(L, "PAD2")
leave(L)
enter(L, combat=True)
c = ctl(L)
check(c.get('view') == 'combat' and c.get('pos') == 8 and c.get('xr') == 1, "1. the In combat tab, A chosen: the In melee row (xr 1)", c)
key(L, "PAD1")
key(L, "PADDDOWN")
key(L, "PADDDOWN")
c = ctl(L)
check(c.get('focus') == 'skills' and c.get('krow') == 3, "1. A, Down, Down: the third row, In melee", c)
key(L, "PADDDOWN")
check(ctl(L).get('krow') == 3, "1. Down on it: stays (three rows)")
key(L, "PADDUP")
check(ctl(L).get('krow') == 2, "1. Up: Hold")
key(L, "PADLSHOULDER")
check(ctl(L).get('view') != 'combat', "1. LB on the skills: the top tabs (the row has no tabs of its own)", ctl(L).get('view'))
key(L, "PADRSHOULDER")
check(ctl(L).get('view') == 'combat', "1. RB: In combat again", ctl(L).get('view'))
L.execute(CTL + '.touchPos(7)')
check(ctl(L).get('pos') == 7 and not ctl(L).get('xr'), "1. B: no In melee row (its Back on every layer)", ctl(L))
L.execute(CTL + '.touchPos(8)')
check(ctl(L).get('xr') == 1, "1. A again: the row")

# ---------------------------------------------------------------- (2) the In melee row's chooser
key(L, "PAD1")
to_row(L, 3)
key(L, "PAD1")
ch = ctl(L).get('chooser') or {}
check(ch.get('swap') is True and not ch.get('hold'), "2. A on In melee: the swap chooser", ch)
rows = lst(L, CTL + '.chooserRows()')
spells = [dict(r) for r in rows if dict(r).get('kind') == 'spell']
check([r.get('id') for r in spells] == [2973, 2974, 1495, 3044] and all(r.get('swap') for r in spells),
      "2. its rows: the book's spells, each carrying swap", [r.get('id') for r in spells])
check(not any(dict(r).get('kind') == 'unswap' for r in rows), "2. no Clear while there is no In melee spell")
pick(L, 2973)
check(L.eval('%s.swapAt(1, 1, 8, "combat").n' % PM) == "Raptor Strike", "2. A on Raptor Strike: the bare A's In melee spell (In combat)")
c = ctl(L)
check(c.get('chooser') is None and c.get('focus') == 'buttons', "2. the chooser shut: back on the grid, as every bind", c)
leave(L)
L.execute('UNITS.target = { name = "Boar", foe = true, alive = true }; RANGE.target = true; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
L.execute('advance(0.3); tick(0.05); tick(0.05); tick(0.05)')
r = press_a(L)
check(not casts(r), "2. out of a fight in melee: not the swap (in combat only)", r)
fight(L)
r = press_a(L)
check(casts(r) == ['/cast Raptor Strike'], "2. in a fight in melee: the press casts it", r)
fight(L, False)

# ---------------------------------------------------------------- (3) its gear and its page
enter(L, combat=True)
key(L, "PAD1")
to_row(L, 3)
key(L, "PADDRIGHT")
c = ctl(L)
check(c.get('focus') == 'modes' and c.get('mg') == 3 and c.get('mrow') == 2, "3. Right on In melee: its own gear (mg 3; the gears 1 and 3)", c)
key(L, "PAD1")
c = ctl(L)
check(c.get('focus') == 'sheet' and c.get('sheet') == 3 and c.get('srow') == 1, "3. A: its page (sheet 3)", c)
for _ in range(8):
    key(L, "PADDDOWN")
check(ctl(L).get('srow') == 6, "3. its page: the skill alert's six rows (no hold rows)", ctl(L).get('srow'))
for _ in range(8):
    key(L, "PADDUP")
key(L, "PAD1")
L.execute('advance(0.3)')
p = place(L)
check(p is not None and p['xm'] is not None and p['m'] is None and p['idx'] == 2973,
      "3. A on its first row: the In melee alert on (side 3), the press's own none", dict(p) if p else None)
c0 = p['xm']['c'] if p is not None and p['xm'] is not None else None
key(L, "PADDDOWN")
key(L, "PADDDOWN")
key(L, "PADDRIGHT")
L.execute('advance(0.3)')
p = place(L)
check(p is not None and p['xm'] is not None and c0 is not None and p['xm']['c'] == c0 + 1,
      "3. Right on its colour row: the next colour", (c0, dict(p['xm']) if p is not None and p['xm'] is not None else None))
key(L, "PAD2")
c = ctl(L)
check(c.get('focus') == 'modes' and c.get('mg') == 3, "3. B: back to its gear", c)
key(L, "PADDUP")
c = ctl(L)
check(c.get('mg') == 1 and c.get('mrow') == 1, "3. Up: the Press row's gear", c)
key(L, "PAD1")
c = ctl(L)
check(c.get('focus') == 'sheet' and c.get('sheet') == 1, "3. A: the Press row's page (sheet 1)", c)
key(L, "PAD2")
check(ctl(L).get('mg') == 1, "3. B: back to the Press row's gear", ctl(L))
key(L, "PADDDOWN")
key(L, "PADDLEFT")
c = ctl(L)
check(c.get('focus') == 'skills' and c.get('krow') == 3, "3. Down, Left: back on the In melee row", c)
leave(L)
L.execute(PM + '.putHold(1, 1, 8, "spell", 4, "combat"); advance(1)')
enter(L, combat=True)
key(L, "PAD1")
to_row(L, 3)
key(L, "PADDRIGHT")
c = ctl(L)
check(c.get('mg') == 3 and c.get('mrow') == 3, "3. with a hold there: its gear the third (the gears 1, 2, 3)", c)
key(L, "PADDUP")
check(ctl(L).get('mg') == 2, "3. ... Up: the Hold row's gear", ctl(L))
leave(L)
L.execute(PM + '.clearHold(1, 1, 8, "combat"); advance(1)')

# ---------------------------------------------------------------- (4) Move on X
enter(L)
L.execute('ACTIONINFO[1] = { "spell", 403 }; advance(0.5)')
L.execute(CTL + '.touchPos(1)')
key(L, "PAD3")
c = ctl(L)
check(c.get('focus') == 'buttons' and (c.get('carry') or {}).get('pos') == 1 and c.get('note') == 'carry',
      "4. X on a button: Move (a carry, the cursor on the grid)", c)
key(L, "PAD2")
check(not ctl(L).get('carry'), "4. B: put back", ctl(L))
key(L, "PAD1")
key(L, "PAD3")
c = ctl(L)
check(c.get('focus') == 'skills' and not c.get('carry') and c.get('note') == 'move-x', "4. X on the skills: nothing (move-x)", c)
key(L, "PAD4")
c = ctl(L)
check(c.get('focus') == 'skills' and not c.get('carry') and c.get('note') == 'move-x', "4. Y on the skills: nothing (move-x)", c)
key(L, "PAD2")
L.execute(CTL + '.touchPos(8)')
leave(L)

# ---------------------------------------------------------------- (5) the chooser's Clear
enter(L, combat=True)
key(L, "PAD1")
to_row(L, 3)
key(L, "PAD1")
rows = [dict(r) for r in lst(L, CTL + '.chooserRows()')]
check(rows and rows[-1].get('kind') == 'unswap', "5. an In melee spell: its chooser's Clear (pinned, last)", [r.get('kind') for r in rows][-3:])
key(L, "PADDDOWN")
check((ctl(L).get('chooser') or {}).get('id') == 'unswap', "5. Down: the cursor on Clear", ctl(L).get('chooser'))
key(L, "PAD1")
box = ctl(L).get('box') or {}
check(box.get('kind') == 'clear' and L.eval('%s.swapAt(1, 1, 8, "combat") ~= nil' % PM) is True, "5. A: Clear asks first (nothing gone yet)", box)
key(L, "PAD1")
L.execute('advance(0.5)')
check(L.eval('%s.swapAt(1, 1, 8, "combat")' % PM) is None, "5. A again: the In melee spell gone")
key(L, "PAD1")
to_row(L, 3)
key(L, "PADDRIGHT")
c = ctl(L)
check(c.get('focus') == 'skills' and c.get('krow') == 3, "5. no In melee spell: no gear on its row (Right stays)", c)
leave(L)

# ---------------------------------------------------------------- (6) by touch
enter(L)
padtab(L, 39, 38, 0, 37)
padtab(L, 22)
c = ctl(L)
check(not c.get('chooser') and c.get('note') == 'swap-combat-tab', "6. code 37 then 22 on the Out of combat tab: refused (In combat only)", c)
leave(L)
enter(L, combat=True)
padtab(L, 39, 38, 0, 37)
padtab(L, 22)
c = ctl(L)
check((c.get('chooser') or {}).get('swap') is True and c.get('focus') == 'skills' and c.get('krow') == 3,
      "6. code 37 then 22 (In combat): the In melee chooser, the cursor on its row", c)
L.execute(CTL + '.touchSpell(2974); advance(1)')
check(L.eval('%s.swapAt(1, 1, 8, "combat").n' % PM) == "Wing Clip", "6. a finger's spell: put")
padtab(L, 39, 38, 0, 37)
padtab(L, 27)
padtab(L, 1)
L.execute('advance(0.3)')
p = place(L)
check(p is not None and p['xm'] is not None and p['idx'] == 2974 and p['m'] is None,
      "6. code 37 then 27 then 1: the In melee alert on (side 3)", dict(p) if p else None)
xc = p['xm']['c'] if p is not None and p['xm'] is not None else None
padtab(L, 39, 38, 0, 37)
padtab(L, 20)
padtab(L, 7)
L.execute('advance(0.3)')
p = place(L)
check(p is not None and p['m'] is not None and p['m']['c'] == 2 and p['xm'] is not None and p['xm']['c'] == xc,
      "6. code 37 then 20 then 7: the press's own colour (side 1); the In melee look kept", dict(p) if p else None)
# p77 (the 1666 review): B's press alert by touch - WC.padTabCtl.alertSet no longer refuses B; WC.padMap.alertSet keeps it to side 1
L.execute(CTL + '.touchPos(7)')
check(ctl(L).get('pos') == 7, "6. (p77) a finger on B (In combat)", ctl(L).get('pos'))
check(L.eval('%s.alertPlaces()[17]' % PM) is None, "6. (p77) ... no look on B yet")
padtab(L, 39, 38, 0, 37)
padtab(L, 20)
padtab(L, 1)
L.execute('advance(0.3)')
pb = L.eval('%s.alertPlaces()[17]' % PM)
check(pb is not None and pb['m'] is not None and pb['a'] is None and pb['xm'] is None,
      "6. (p77) code 37 then 20 then 1 on B: its press's alert on (side 1), as the controller's A on its row", dict(pb) if pb else None)
padtab(L, 39, 38, 0, 37)
padtab(L, 21)
padtab(L, 1)
L.execute('advance(0.3)')
pb2 = L.eval('%s.alertPlaces()[17]' % PM)
check(pb2 is not None and pb2['a'] is None and pb2['m'] is not None,
      "6. (p77) ... 21 then 1 on B (a hold's side): still refused by PadMap (B takes no hold)", dict(pb2) if pb2 else None)
padtab(L, 39, 38, 0, 37)
padtab(L, 20)
padtab(L, 0)
L.execute('advance(0.3)')
check(L.eval('%s.alertPlaces()[17]' % PM) is None, "6. (p77) ... 20 then 0: B's alert off")
L.execute(CTL + '.touchPos(8)')
leave(L)

# ---------------------------------------------------------------- (7) Settings: On / Off
enter(L, combat=True)
padtab(L, 39, 38, 0, 37)
padtab(L, 26)
L.execute('advance(0.5)')
check(L.eval('(%s.swapWayNow())' % PM) == "off", "7. code 37 then 26: Off")
L.execute(CTL + '.sync()')
check(not ctl(L).get('xr'), "7. Off: no In melee row (xr gone)", ctl(L).get('xr'))
key(L, "PAD1")
for _ in range(3):
    key(L, "PADDDOWN")
check(ctl(L).get('krow') == 2, "7. Off: Down stops on Hold", ctl(L).get('krow'))
key(L, "PAD2")
padtab(L, 39, 38, 0, 37)
padtab(L, 23)
L.execute('advance(0.5)')
check(L.eval('(%s.swapWayNow())' % PM) == "near" and L.eval('WowCompanionSpellsDB.swapWay == nil or next(WowCompanionSpellsDB.swapWay) == nil') is True,
      "7. 23: On (nothing stored)")
L.execute(CTL + '.sync()')
check(ctl(L).get('xr') == 1, "7. the In melee row is back", ctl(L).get('xr'))
leave(L)
check(clean(L) == {}, "8. no trace: no spied call, no snippet error, no blocked call", clean(L))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

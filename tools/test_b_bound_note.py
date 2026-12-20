"""B'S BACK MOVES, SAID AT THE PUT (PadTabCtl p80), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT laid over
it - test_hold_cast.py's world.

    python -B tools/test_b_bound_note.py

A player's report on 1.0.61: "controller room allows assigning a button to B in combat mode which clashes with exiting combat mode" (the
user's pick 2026-12-19 "Quick bugs: 733 + 723 + 725"). Putting a binding on the bare B of the In combat tab moves B's Back to a hold
(PadMap m232's ruling, unchanged) or a double tap (m242, B's gear) - the room never said so.

Proves: (1) a spell put on B (In combat tab, the bare set) by the controller's chooser: the room's note is "b-bound-hold" (the app's
line "Hold B to go Back. A tap casts it."), and B holds it; (2) with B's Back on a double tap: "b-bound-dt"; (3) a put on X (In combat
tab) is "put" as before; (2b) a finger's put on B says it as a touch note ("touch-b-bound-dt": the app keeps its open chooser as on "put"); (4) no blocked call, nothing written to CVars / bindings / macros. Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
_cut = _src.index('# ---------------------------------------------------------------- (0) the tags')
exec(compile(_src[:_cut], 'test_hold_cast_preamble', 'exec'))

ptc = SRC['padtabctl']
CTL = 'WowCompanion.padTabCtl'
PMX = 'WowCompanion.padMap'

check('p80 B\'S BACK MOVES, SAID AT THE PUT' in ptc, '0. PadTabCtl p80')

L = world()
check(not clean(L), '0. the world loads clean', clean(L))
n0 = nsent(L)
L.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; %s.enter(); advance(0.3)' % CTL)


def tc(k):
    return a(L, '%s.state().%s' % (CTL, k))


def note():
    d = docs(L, 0, 'padtabctl')
    return d[-1]['c'].get('note') if d else None


def put_at(pos):
    """the controller: the button, its Bind (the chooser, as the finger's Bind / A on the Press row opens it), A on its first spell row"""
    L.execute('%s.touchPos(%d); advance(0.1)' % (CTL, pos))
    L.execute('local t = %s.state(); t.focus = "buttons"; t.chooser = nil; t.box = nil' % CTL)
    L.execute('%s.chooseOpen(); advance(0.1)' % CTL)
    if tc('chooser') is None:
        return 'no chooser: ' + str(note())
    rows = L.eval('%s.chooserRows()' % CTL)
    idx = None
    for k in range(1, 60):
        r = rows[k] if rows is not None else None
        if r is None:
            break
        if r['kind'] in ('spell', 'cface', 'combat'):
            idx = k
            break
    if idx is None:
        return 'no spell row'
    L.execute('%s.state().chooser.row = %d' % (CTL, idx))
    L.execute('%s.press("PAD1"); advance(0.1)' % CTL)
    if tc('box') is not None:                                            # a Replace box: yes
        L.execute('%s.press("PAD1"); advance(0.1)' % CTL)
    return note()


for _ in range(6):
    if tc('view') == 'combat':
        break
    L.execute('%s.press("PADRSHOULDER"); advance(0.05)' % CTL)
check(tc('view') == 'combat', '(the room on its In combat tab)', tc('view'))

# ---------------------------------------------------------------- (1) a put on B, Back on a hold
check(a(L, '(' + PMX + '.bBack())') is False, '(B\'s Back is a hold to start with)')
n = put_at(7)
check(n == 'b-bound-hold', '1. a spell put on B (In combat): the note says B\'s Back is now a hold', n)
check(a(L, 'WowCompanionSpellsDB.faceBy and WowCompanionSpellsDB.faceBy[WHO .. "-" .. REALM] and WowCompanionSpellsDB.faceBy[WHO .. "-" .. REALM][7] ~= nil') is True,
      '1. B holds the binding (faceBy[7])')

# ---------------------------------------------------------------- (2) Back on a double tap
check(a(L, '(' + PMX + '.holdModeStep and true)') is not None, '(B\'s gear step exists)')
L.execute('WowCompanionSpellsDB.bBackBy = { [WHO .. "-" .. REALM] = { dt = true } }')
check(a(L, '(' + PMX + '.bBack())') is True, '(B\'s Back set to a double tap)')
n = put_at(7)
check(n == 'b-bound-dt', '2. with B\'s Back on a double tap: the note says so', n)

# ---------------------------------------------------------------- (2b) a finger's put on B: the same word, as a TOUCH note (the review)
L.execute('%s.touchPos(7); advance(0.1)' % CTL)
L.execute('local t = %s.state(); t.focus = "buttons"; t.chooser = nil; t.box = nil' % CTL)
L.execute('%s.chooseOpen(); advance(0.1)' % CTL)
rows = L.eval('%s.chooserRows()' % CTL)
sid = None
for k in range(1, 60):
    r = rows[k] if rows is not None else None
    if r is None:
        break
    if r['kind'] in ('spell', 'cface', 'combat') and r['id']:
        sid = int(r['id'])
        break
check(sid is not None, '(2b) setup: a book spell to put by finger', sid)
L.execute('local t = %s.state(); t.chooser = nil; t.box = nil; t.combatAt = GetTime()' % CTL)
L.execute('%s.touchSpell(%d); advance(0.1)' % (CTL, sid or 0))
n = note()
check(n == 'touch-b-bound-dt', '2b. a finger\'s put on B (Back on a double tap): "touch-b-bound-dt", a touch note (the app keeps its chooser)', n)

# ---------------------------------------------------------------- (3) X: "put" as before
n = put_at(5)
check(n == 'put', '3. a put on X (In combat tab): "put" as before', n)
L.execute('%s.leave(); advance(0.5)' % CTL)

# ---------------------------------------------------------------- (4) clean
check(not clean(L), '4. no blocked call, the snippets clean, no spied call', clean(L))

print(f'\n{passes} passed, {fails} failed')
sys.exit(1 if fails else 0)

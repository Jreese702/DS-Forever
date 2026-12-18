"""B'S BACK ON A DOUBLE TAP (PadMap m242, PadTabCtl p78), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT
laid over it (the lockdown, the restricted snippets, the press model, the game's state drivers) - test_hold_cast.py's world, as
test_bind_b.py.

    python -B tools/test_b_back_dt.py

The user, 2026-12-14, on test 1667: "I want to be able to change the B buttons back from hold to double tap as an option". Their
picks: "Cast B's spell at once (Recommended)" - B's spell casts on the press, with no wait; a second tap within the gap (0.3 s by
default, adjustable) goes Back, so a double tap casts the spell once and then goes Back; "Fights and Party mode (Recommended)" - one
choice on B's page in the Controller room, used by B in fights and by B in Party mode.

Proves: (0) the tags; (1) THE STORE: Hold by default (nothing stored, no "wc-bdt"); WC.padMap.holdMode at B (3 / 4 / 10-19), one
choice per character (bBackBy), the router's "wc-bdt" = the window's looks, the padmap's and slotAt's bd, the window kept on Hold;
refused: a fight, LT + B, a press mode / hold time value; holdModeStep at B (Hold <-> Double tap, Left / Right, the window round);
(2) A FIGHT, DOUBLE TAP: B's key-down casts its binding AT ONCE (never kept), nothing given back; its release adds nothing and opens
the window; a second B inside the window is Back (A / X / Y given back, /stopattack, the target kept) and never casts again; the next
B is today's given-back B; a second B after the window shuts (the hold clock's looks) casts again; LT + B: today's; the holdmap's md
bare:7 (p 1, d 1, w) and placeRing(7, 1) = a double tap (no ring); a 500 ms window = 3 looks; (3) NOT BOUND: B is plain Back on
its press, as today; (4) HOLD UNCHANGED: back on Hold, B's press is kept, a tap casts at the release, a hold is Back; (5) PARTY
MODE: B's party spell cast on the pick at the press, Party mode stays on; a second B inside the window: Party mode off; after the
window: cast again; partycfg's bd; (6) ROOM MODE: never (the room's B); (7) THE CONTROLLER ROOM: B's page rows (bhold, then btime on
a double tap, then the alert's), the controller's Right / Left / A on them, a finger's code 37 then 4 / 3 / 15 on B; (8) the taint
pass: nothing blocked, the snippets clean, nothing written to CVars / bindings / macros.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
_cut = _src.index('# ---------------------------------------------------------------- (0) the tags')
exec(compile(_src[:_cut], 'test_hold_cast_preamble', 'exec'))

pm, ptc = SRC['padmap'], SRC['padtabctl']
PMX = 'WowCompanion.padMap'
CTL = 'WowCompanion.padTabCtl'
FACES = '{ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }'

# ---------------------------------------------------------------- (0) the tags
check('local PV = "m248"' in pm and "m242 B'S BACK ON A DOUBLE TAP" in pm and 'm232 B BOUND' in pm, "0. PadMap m242 (m232's note kept)")
check('local CV = "p79"' in ptc and "p78 B'S BACK, HOLD OR DOUBLE TAP" in ptc and 'p72 B BOUND' in ptc, '0. PadTabCtl p78 (p72 kept)')

L = world('WowCompanion.partyOk = true')
L.execute('function clickName(n, down) doClick(rawget(_G, n), "LeftButton", down) end')
check(not clean(L), '0. the world loads clean', clean(L))
n0 = nsent(L)


def given():
    return a(L, 'HB("WowCompanionCombatFace8").a["wc-given"]') is True and a(L, 'HB("WowCompanionCombatFace5").a["wc-given"]') is True


def ungive():
    L.execute('for _, n in ipairs(%s) do local b = HB(n); if b then b.a["wc-given"] = nil end end' % FACES)


def fight(on):
    if on:
        L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
        L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) '
                  'do local b = HB(n); if b then b.a["wc-state"] = "fight"; b.a["wc-given"] = nil end end')
    else:
        L.execute('COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(1)')
        ungive()


def bdb():
    return a(L, '(WowCompanionSpellsDB.bBackBy or {})[WHO .. "-" .. REALM]')


def bdw():
    e = bdb()
    return e['dw'] if e is not None else None


def casts(e):
    return [x for x in macrolines(e) if x and x.startswith('/cast')]


def bopen():
    return a(L, 'HB("WowCompanionFaceB").a["wc-dt-o"]')


# ---------------------------------------------------------------- (1) THE STORE
check(a(L, 'WowCompanion.padMap.putCombatFace(7, 1)') is True and (a(L, 'HDR("wc-bbf")') or '').endswith('/cast Lightning Bolt'),
      '1. (B bound: Lightning Bolt on the In combat tab)')
check(a(L, '(' + PMX + '.bBack())') is False and bdb() is None and a(L, 'HDR("wc-bdt")') is None,
      '1. Hold by default: nothing stored, no "wc-bdt" on the header (B as test 1667)')
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 4))' % PMX) is True and last(L, 'padack').get('op') == 'holdmode' and last(L, 'padack').get('ok') is True,
      '1. holdMode at B: 4 = Double tap (padack holdmode ok)', last(L, 'padack'))
e = bdb()
check(e is not None and e['dt'] is True and e['dw'] is None, '1. one choice per character: bBackBy[character] = { dt = true }', dict(e) if e else None)
check(a(L, 'HDR("wc-bdt")') == 2, '1. the router\'s "wc-bdt" = the window\'s looks (300 ms = 2)', a(L, 'HDR("wc-bdt")'))
check(a(L, 'select(2, %s.bBack())' % PMX) == 300, '1. bBack: true, 300 ms')
L.execute('advance(1)')
pd = last(L, 'padmap', n0)
bd = (pd.get('m') or {}).get('bd')
check(bd == {'dt': 1}, '1. the padmap says it (bd dt 1)', bd)
sl = a(L, PMX + '.slotAt(1, 1, 7)')
check(sl['bk'] is True and sl['bd'] is not None and sl['bd']['dt'] == 1, '1. slotAt: B\'s bd too', dict(sl))
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 16))' % PMX) is True and bdb()['dw'] == 500 and a(L, 'HDR("wc-bdt")') == 3,
      '1. the window: 16 = 500 ms = 3 looks', (dict(bdb()), a(L, 'HDR("wc-bdt")')))
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 3))' % PMX) is True and a(L, 'HDR("wc-bdt")') is None and bdb()['dw'] == 500
      and not bdb()['dt'] and a(L, '(' + PMX + '.bBack())') is False, '1. 3 = Hold: "wc-bdt" off, the window kept for next time')
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 13))' % PMX) is True and bdb() is None,
      '1. the window back to 300 on Hold: nothing stored at all')
check(a(L, '(%s.holdMode(1, 2, 7, "combat", 4))' % PMX) is False and last(L, 'padack').get('why') == 'none' and bdb() is None,
      '1. LT + B: refused (none: only the bare B has the Back)')
for col in (1, 2, 5, 9, 20):
    check(a(L, '(%s.holdMode(1, 1, 7, "combat", %d))' % (PMX, col)) is False and last(L, 'padack').get('why') == 'bad value' and bdb() is None,
          '1. %d at B (a press mode / a hold time / out of range): refused' % col)
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 2))' % PMX) is True and a(L, '(' + PMX + '.bBack())') is True,
      '1. holdModeStep at B, which 2: Hold -> Double tap')
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 3, 1))' % PMX) is True and bdb()['dw'] == 350,
      '1. which 3, Right: the window one step up (350)')
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 3, -1))' % PMX) is True and bdb()['dw'] is None,
      '1. which 3, Left: back to 300')
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 2, -1))' % PMX) is True and a(L, '(' + PMX + '.bBack())') is False,
      '1. which 2, Left: Hold')
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 3))' % PMX) is False and last(L, 'padack').get('why') == 'none',
      '1. the window on Hold: refused (the row is not there)')
check(a(L, '(%s.holdModeStep(1, 1, 7, "combat", 2, 1))' % PMX) is True and a(L, '(' + PMX + '.bBack())') is True,
      '1. which 2, Right: Double tap')
fight(True)
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 3))' % PMX) is False and last(L, 'padack').get('why') == 'combat'
      and a(L, '(' + PMX + '.bBack())') is True, '1. in a fight: refused (combat), the choice kept')
fight(False)

# ---------------------------------------------------------------- (2) A FIGHT, DOUBLE TAP
v0 = len(lst(L, 'VIOL'))
fight(True)
L.execute('UNITS.target = UNITS.target or { name = "Boar", harm = true }')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bcast' and casts(d) == ['/cast Lightning Bolt'] and not given(),
      '2. B\'s key-down: its binding AT ONCE (never kept), nothing given back', d)
u = edge(L, 'PAD2', False)
check(not casts(u) and not given() and bopen() == 'wc-b-dt', '2. its release: nothing more; the window opens', (u, bopen()))
L.execute('LOOK(1)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and macrolines(d) == ['/stopattack'] and not casts(d) and given() and a(L, 'UNITS.target') is not None,
      '2. a second B inside the window: Back - A / X / Y given back, /stopattack (the target kept), never the binding again', d)
u = edge(L, 'PAD2', False)
check(not casts(u) and bopen() is None, '2. ... its release: nothing (no window)', u)
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and not casts(d), '2. the next B (given back): today\'s B', d)
edge(L, 'PAD2', False)
ungive()
# the window shut by the hold clock: a second B later casts again
d = edge(L, 'PAD2', True)
edge(L, 'PAD2', False)
L.execute('LOOK(3)')
check(bopen() is None, '2. the hold clock shut the window (300 ms: 2 looks, one look later as m237)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bcast' and casts(d) == ['/cast Lightning Bolt'] and not given(), '2. a B after the window: the binding again (no Back)', d)
edge(L, 'PAD2', False)
L.execute('LOOK(2)')
check(bopen() == 'wc-b-dt', '2. two looks after the release: still open (shut at the third)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and given(), '2. a second B two looks after: Back', d)
edge(L, 'PAD2', False)
ungive()
L.execute('LOOK(4)')
# a trigger held: today's
d = edge(L, 'PAD2', True, lt=True)
check(d['kind'] not in ('bcast', 'holdkeep') and not casts(d), '2. LT + B: today\'s (never the binding, never kept)', d)
edge(L, 'PAD2', False, lt=True)
check(bopen() is None, '2. ... no window from it')
# B tapped, then LT + B inside the window: not Back (the window shuts at any B)
edge(L, 'PAD2', True); edge(L, 'PAD2', False)
d = edge(L, 'PAD2', True, lt=True)
edge(L, 'PAD2', False, lt=True)
check(not given() and bopen() is None, '2. B then LT + B inside the window: not Back (the window shut by the press)', d)
L.execute('LOOK(4)')
L.execute('WowCompanion.padMapHold().tick(true)')
hm = last(L, 'holdmap')
check('bare:7' in (hm.get('b') or '') and (hm.get('md') or {}).get('bare:7') == {'p': 1, 'd': 1, 'w': 300},
      '2. the holdmap: bare:7 with md p 1, d 1, w 300 (the app draws no ring for B)', hm)
r = a(L, '{ %s.placeRing(7, 1) }' % PMX)
check(r[1] is True, '2. placeRing(7, 1): a double tap (the top bar draws no ring)', dict(r))
check(len(lst(L, 'VIOL')) == v0 and not clean(L), '2. nothing blocked, the snippets clean', clean(L))
fight(False)
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 16))' % PMX) is True, '2. (the window 500 ms)')
fight(True)
edge(L, 'PAD2', True); edge(L, 'PAD2', False)
L.execute('LOOK(3)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and given(), '2. 500 ms = 3 looks: a second B three looks after is still Back', d)
edge(L, 'PAD2', False)
ungive()
edge(L, 'PAD2', True); edge(L, 'PAD2', False)
L.execute('LOOK(4)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bcast' and not given(), '2. ... four looks after: shut, the binding again', d)
edge(L, 'PAD2', False)
L.execute('LOOK(5)')
fight(False)
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 13))' % PMX) is True, '2. (the window 300 ms again)')

# ---------------------------------------------------------------- (3) NOT BOUND
check(a(L, 'WowCompanion.padMap.clearCombatFace(7)') is True and a(L, 'HDR("wc-bdt")') == 2,
      '3. B\'s binding cleared (the choice stays: "wc-bdt" still armed)')
fight(True)
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and given() and not casts(d), '3. not bound: B is plain Back on its press, as today', d)
edge(L, 'PAD2', False)
check(bopen() is None, '3. ... no window')
fight(False)
L.execute('WowCompanion.padMapHold().tick(true)')
check('bare:7' not in (last(L, 'holdmap').get('md') or {}), '3. the holdmap: no bare:7 md while B is not bound')
check(a(L, 'WowCompanion.padMap.putCombatFace(7, 1)') is True, '3. (Lightning Bolt on B again)')

# ---------------------------------------------------------------- (4) HOLD UNCHANGED
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 3))' % PMX) is True and a(L, 'HDR("wc-bdt")') is None, '4. back on Hold')
fight(True)
d = edge(L, 'PAD2', True)
u = edge(L, 'PAD2', False)
check(d['kind'] == 'holdkeep' and not d['acts'] and u['kind'] == 'bcast' and (macrolines(u) or [''])[-1] == '/cast Lightning Bolt' and not given(),
      '4. Hold: the key-down kept, a tap casts at the release (test 1667\'s B)', (d, u))
d = edge(L, 'PAD2', True)
check(d['kind'] == 'holdkeep', '4. a second tap at once: kept again (no double tap on Hold)', d)
u = edge(L, 'PAD2', False)
check(u['kind'] == 'bcast' and not given(), '4. ... its tap casts again', u)
d, u = hold(L, 'PAD2', 3)
check(d['kind'] == 'holdkeep' and u['kind'] == 'bstop' and given(), '4. a hold: Back', u)
L.execute('WowCompanion.padMapHold().tick(true)')
fight(False)
L.execute('WowCompanion.padMapHold().tick(true)')
fight(True)
L.execute('WowCompanion.padMapHold().tick(true)')
hm = last(L, 'holdmap')
check('bare:7' in (hm.get('b') or '') and 'bare:7' not in (hm.get('md') or {}), '4. the holdmap: bare:7, no md (the ring as before)', hm)
r = a(L, '{ %s.placeRing(7, 1) }' % PMX)
check(r[1] is False, '4. placeRing(7, 1): a hold (its ring)', dict(r))
fight(False)

# ---------------------------------------------------------------- (5) PARTY MODE
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 4))' % PMX) is True, '5. (Double tap again)')
spells = [dict(x) for x in a(L, 'WowCompanion.padMap.party.cfg()').spells.values()]
sid = spells[0]['id'] if spells else None
check(sid is not None and a(L, 'WowCompanion.padMap.party.put("b", %d)' % sid) is True, '5. Party mode\'s B: a party spell', spells[:2])
pc = last(L, 'partycfg', n0)
check((pc.get('c') or {}).get('bd') == {'dt': 1}, '5. partycfg says B\'s Back is a double tap (bd)', (pc.get('c') or {}).get('bd'))
L.execute('clickName("WowCompanionPartyToggle", true); clickName("WowCompanionPartyToggle", false); advance(0.3)')
PON = 'rawget(_G, "WowCompanionPartyPad").a["wc-party"]'
check(a(L, PON) is True, '5. Party mode on')
L.execute('WowCompanion.padMapHold().tick(true)')
hm = last(L, 'holdmap')
check(hm.get('why') == 'party' and (hm.get('md') or {}).get('bare:7') == {'p': 1, 'd': 1, 'w': 300},
      '5. the holdmap in Party mode: bare:7 with its md (no ring for B there either)', hm)
d = edge(L, 'PAD2', True)
cs = [x for x in d['acts'] if x.get('kind') in ('spell', 'cast')]
check(d['kind'] == 'bcast' and cs and a(L, PON) is True, '5. B\'s key-down: the party spell on the pick AT ONCE; Party mode stays on', d)
u = edge(L, 'PAD2', False)
check(not [x for x in u['acts'] if x.get('kind') in ('spell', 'cast')] and a(L, PON) is True and bopen() == 'wc-b-dt',
      '5. its release: nothing more, the window opens', u)
L.execute('LOOK(1)')
d = edge(L, 'PAD2', True)
check(not [x for x in d['acts'] if x.get('kind') in ('spell', 'cast')] and a(L, PON) is None,
      '5. a second B inside the window: Party mode off (its own B), no second cast', d)
edge(L, 'PAD2', False)
L.execute('LOOK(4)')
L.execute('clickName("WowCompanionPartyToggle", true); clickName("WowCompanionPartyToggle", false); advance(0.3)')
check(a(L, PON) is True, '5. (Party mode on again)')
edge(L, 'PAD2', True); edge(L, 'PAD2', False)
L.execute('LOOK(3)')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bcast' and a(L, PON) is True, '5. a B after the window: the spell again, Party mode on', d)
edge(L, 'PAD2', False)
L.execute('LOOK(4)')
# Hold in Party mode: as test 1667 (kept, a hold turns it off)
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 3))' % PMX) is True, '5. (Hold)')
d = edge(L, 'PAD2', True)
u = edge(L, 'PAD2', False)
check(d['kind'] == 'holdkeep' and u['kind'] == 'bcast' and a(L, PON) is True, '5. Hold in Party mode: kept, a tap casts at the release', (d, u))
d, u = hold(L, 'PAD2', 3)
check(a(L, PON) is None, '5. ... a hold: Party mode off', u)
check(a(L, '(%s.holdMode(1, 1, 7, "combat", 4))' % PMX) is True, '5. (Double tap)')
check(a(L, 'WowCompanion.padMap.party.put("b", false)') is True, '5. (Party mode\'s B cleared)')
L.execute('clickName("WowCompanionPartyToggle", true); clickName("WowCompanionPartyToggle", false); advance(0.3)')
d = edge(L, 'PAD2', True)
check(d['kind'] != 'bcast' and a(L, PON) is None, '5. Party mode\'s B not bound: off at once, as today', d)
edge(L, 'PAD2', False)
L.execute('LOOK(4)')

# ---------------------------------------------------------------- (6) ROOM MODE
fight(True)
L.execute('local b = HB("WowCompanionFaceB"); b.a["wc-mode"] = "room"; b.a["wc-room-dest"] = "GPTop5"')
d = edge(L, 'PAD2', True)
check(d['kind'] != 'bcast' and not casts(d) and not given(), '6. room mode: the room\'s B (never the binding)', d)
edge(L, 'PAD2', False)
check(bopen() is None, '6. ... no window')
L.execute('local b = HB("WowCompanionFaceB"); b.a["wc-mode"] = nil; b.a["wc-room-dest"] = nil')
fight(False)

# ---------------------------------------------------------------- (7) THE CONTROLLER ROOM
check('local PT_SHEET = { main = 1, second = 2, time = 3, bhold = 2, btime = 3 }' in ptc
      and 'if bDt() then out[2] = "btime" end' in ptc and 'if row == "bhold" then report("locked")' not in ptc,
      '7. B\'s page: bhold (Hold | Double tap) then btime on a double tap; no longer locked')
L.execute('local ctl = WowCompanion._spellsBook.ctl; ctl.croom, ctl.ctrlTab, ctl.onTabs = true, true, true; %s.enter(); advance(0.3)' % CTL)


def tc(k):
    return a(L, '%s.state().%s' % (CTL, k))


for _ in range(6):
    if tc('view') == 'combat':
        break
    L.execute('%s.press("PADRSHOULDER"); advance(0.05)' % CTL)
check(tc('view') == 'combat', '7. (the room on its In combat tab)', tc('view'))
L.execute('%s.touchPos(7); advance(0.1)' % CTL)
check(tc('pos') == 7, '7. (B chosen)')
L.execute('local t = %s.state(); t.focus, t.sheet, t.srow = "sheet", 1, 1' % CTL)
L.execute('%s.press("PADDRIGHT"); advance(0.1)' % CTL)
# the choice is Double tap (section 5): Right stays there (the row's end)
check(a(L, '(' + PMX + '.bBack())') is True, '7. Right on the Back row: Double tap (the row\'s end)')
L.execute('%s.press("PADDLEFT"); advance(0.1)' % CTL)
check(a(L, '(' + PMX + '.bBack())') is False, '7. Left on the Back row: Hold')
L.execute('%s.press("PAD1"); advance(0.1)' % CTL)
check(a(L, '(' + PMX + '.bBack())') is True, '7. A on the Back row: the other (Double tap)')
L.execute('local t = %s.state(); t.srow = 2' % CTL)
L.execute('%s.press("PADDRIGHT"); advance(0.1)' % CTL)
check(bdw() == 350, '7. the second row on a double tap is its window: Right = 350 ms', dict(bdb()) if bdb() else None)
L.execute('%s.press("PADDLEFT"); advance(0.1)' % CTL)
check(bdw() is None, '7. Left: 300 ms again')
# a finger: Book b101's code 37, then the value, on the room's chosen button (B)


def padtab(*cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


padtab(39, 38, 0, 37)
padtab(3)
L.execute('advance(0.2)')
check(a(L, '(' + PMX + '.bBack())') is False, '7. a finger: code 37 then 3 on B = Hold')
padtab(39, 38, 0, 37)
padtab(4)
L.execute('advance(0.2)')
check(a(L, '(' + PMX + '.bBack())') is True, '7. ... code 37 then 4 = Double tap')
padtab(39, 38, 0, 37)
padtab(15)
L.execute('advance(0.2)')
check(bdw() == 400, '7. ... code 37 then 15 = a 400 ms window', dict(bdb()) if bdb() else None)
L.execute('local t = %s.state(); t.focus, t.sheet = "buttons", nil' % CTL)
L.execute('%s.touchPos(8); advance(0.1)' % CTL)
padtab(39, 38, 0, 37)
padtab(3)
L.execute('advance(0.2)')
check(a(L, '(' + PMX + '.bBack())') is True, '7. code 37 then 3 with A chosen: not B\'s (B keeps its Double tap)')
L.execute('%s.leave(); advance(0.5)' % CTL)

# ---------------------------------------------------------------- (8) THE TAINT PASS, NO TRACE
check(not clean(L), '8. no blocked call, the snippets clean', clean(L))
pre = pm[pm.index('local PRE = [=['):pm.index(']=]', pm.index('local PRE = [=['))]
check('SetBinding' not in pre and 'SetCVar' not in pre and 'CreateMacro' not in pre and 'EditMacro' not in pre,
      '8. the secure snippet writes no binding, CVar or macro')
check(len(docs(L, n0, 'error')) == 0, '8. no error documents')

print(f'\n{passes} passed, {fails} failed')
sys.exit(1 if fails else 0)

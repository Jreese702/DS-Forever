"""B BOUND (PadMap m232, PadTabCtl p72), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT laid over it (the
lockdown, the restricted snippets, the press model, the game's state drivers) - test_hold_cast.py's world.

    python -B tools/test_bind_b.py

The user, 2026-12-09: "I want to add an option to bind B in combat and Party mode, and when something gets bound to it, back becomes
the hold button, and it cannot be changed." The picks: hold-B in a fight = "Today's Back" (normal layout + stop attacking); hold-B in
Party mode = "Turn Party mode off".

Proves: (0) the tags; (1) THE STORE: the bare B takes an In combat binding (a spell, a whole-button thing; never a game binding), on
the character's faceBy[7], armed on the header ("wc-bbf"), cleared; a trigger set's B is not it; no hold on B ever (putHold); (2) OUT OF
A FIGHT: B is today's B (no keep); (3) IN A FIGHT, the fight layer live: B's key-down acts on nothing (kept); a TAP casts the binding at
the release; a HOLD (the clock's looks, or the launcher's fire code 13 on a free trigger) is today's first B: A / X / Y and the D-pad
given back, /stopattack, the target kept - and the NEXT B (given back) is today's B again (the target cleared); with a trigger held B
is today's; the holdmap lists bare:7 only while the layer is live; (4) no binding: B exactly as today; (5) PARTY MODE: B's party
binding, a tap casts it on the pick, a hold turns Party mode off (its own B); none: B = off at once as today; (6) the Controller room:
B on the In combat tab opens the chooser, its gear's page = the locked Hold: Back row, then the alert's rows; the Out of combat tab's
B stays locked; (7) the taint pass: no blocked call, the snippets clean, nothing written to CVars / bindings / macros.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
_cut = _src.index('# ---------------------------------------------------------------- (0) the tags')
exec(compile(_src[:_cut], 'test_hold_cast_preamble', 'exec'))

pm, ptc = SRC['padmap'], SRC['padtabctl']

# ---------------------------------------------------------------- (0) the tags
check('local PV = "m259"' in pm and 'm232 B BOUND' in pm and 'OV.hold.MARK_CTL = { PAD1 = 0, PAD3 = 1, PAD4 = 2, PADDUP = 3, PADDRIGHT = 4, PADDDOWN = 5, PADDLEFT = 6, PAD2 = 7 }' in pm,
      '0. PadMap m232: B BOUND; B is control 7 (its fire code 13)')
check('local CV = "p82"' in ptc and 'p72 B BOUND' in ptc, '0. PadTabCtl p72')

L = world('WowCompanion.partyOk = true')
L.execute('function clickName(n, down) doClick(rawget(_G, n), "LeftButton", down) end')
check(not clean(L), '0. the world loads clean', clean(L))
n0 = nsent(L)

# ---------------------------------------------------------------- (1) THE STORE
check(a(L, '(WowCompanion.padMap.putHold(1, 1, 7, "spell", 3))') is False, '1. B never takes a hold (its hold is Back)')
check(a(L, 'WowCompanion.padMap.putCombatFace(7, 2)') is True, '1. the bare B on the In combat tab: Healing Wave (book slot 2)')
check(a(L, 'WowCompanionSpellsDB.faceBy[WHO .. "-" .. REALM][7].n') == 'Healing Wave', '1. stored per character (faceBy[7])')
check((a(L, 'HDR("wc-bbf")') or '').endswith('/cast Healing Wave') and a(L, 'HDR("wc-hcc")') is True,
      '1. armed on the header out of combat ("wc-bbf"), Combat controls on', a(L, 'HDR("wc-bbf")'))
check(a(L, '(WowCompanion.padMap.putFight(1, 1, 7, "bind", "JUMP"))') is False and last(L, 'padack').get('why') == 'fixed',
      '1. a game binding on B: refused (fixed)', last(L, 'padack'))
check(a(L, 'WowCompanion.padMap.putFight(1, 1, 7, "command", "petattack") or WowCompanion.padMap.putCombatFace(7, 2)') is True,
      '1. a whole-button thing (or the spell again)')
check(a(L, 'WowCompanion.padMap.putCombatFace(7, 1)') is True and (a(L, 'HDR("wc-bbf")') or '').endswith('/cast Lightning Bolt'),
      '1. changed: Lightning Bolt')
sl = a(L, 'WowCompanion.padMap.slotAt(1, 1, 7)')
check(sl['kind'] == 'fixed' and sl['face'] is True and sl['bk'] is True and sl['cf'] is not None,
      '1. the room reads it: B fixed, bindable (face), its hold locked (bk), its In combat binding (cf)', dict(sl))
check(a(L, 'WowCompanion.padMap.slotAt(1, 2, 7).kind') != 'fixed', '1. LT + B is a slot as before (not B\'s binding)')
check(a(L, 'WowCompanion.padMap.clearCombatFace(7)') is True and a(L, 'HDR("wc-bbf")') is None, '1. cleared: off the header')
check(a(L, 'WowCompanion.padMap.putCombatFace(7, 1)') is True, '1. (Lightning Bolt again)')
check(a(L, 'CLOCK().refs["wc-hb-7"] == HB("WowCompanionFaceB")') and a(L, 'HB("WowCompanionFaceB").refs["wc-hclk"] == CLOCK()'),
      '1. the clock knows B (it keeps a press only while bound)')

# ---------------------------------------------------------------- (2) OUT OF A FIGHT
d = edge(L, 'PAD2', True)
check(d['kind'] != 'holdkeep', '2. out of a fight B is today\'s B (no keep)', d)
edge(L, 'PAD2', False)

# ---------------------------------------------------------------- (3) IN A FIGHT
v0 = len(lst(L, 'VIOL'))
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight"; b.a["wc-given"] = nil end end')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'holdkeep' and not d['acts'], '3. a fight, the layer live: B\'s key-down acts on nothing (kept)', d)
u = edge(L, 'PAD2', False)
check(u['kind'] == 'bcast' and (macrolines(u) or [''])[-1] == '/cast Lightning Bolt'
      and a(L, 'HB("WowCompanionCombatFace8").a["wc-given"]') is None,
      '3. a TAP: the binding (Lightning Bolt) at the release; nothing given back', u)
L.execute('UNITS.target = UNITS.target or { name = "Boar", harm = true }')
d, u = hold(L, 'PAD2', 3)
check(d['kind'] == 'holdkeep' and u['kind'] == 'bstop' and macrolines(u) == ['/stopattack']
      and a(L, 'HB("WowCompanionCombatFace8").a["wc-given"]') is True and a(L, 'HB("WowCompanionCombatFace5").a["wc-given"]') is True,
      '3. a HOLD (3 looks): today\'s first B - A / X / Y given back, /stopattack (the target kept)', u)
d = edge(L, 'PAD2', True)
check(d['kind'] != 'holdkeep', '3. given back: the next B is today\'s B again (no keep)', d)
edge(L, 'PAD2', False)
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }) do local b = HB(n); if b then b.a["wc-given"] = nil end end')
# the launcher's fire: code 13 (6 + B's control 7) on a free trigger at the release, before the looks
d = edge(L, 'PAD2', True)
L.execute('LOOK(1); PADAXES[5] = 13.0 / 255')
u = edge(L, 'PAD2', False)
L.execute('PADAXES[5] = nil')
check(u['kind'] == 'bstop' and a(L, 'HB("WowCompanionCombatFace8").a["wc-given"]') is True,
      '3. the launcher\'s fire code 13 at the release: the hold (Back) after one look', u)
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }) do local b = HB(n); if b then b.a["wc-given"] = nil end end')
d = edge(L, 'PAD2', True, lt=True)
check(d['kind'] != 'holdkeep', '3. LT + B: today\'s (never kept)', d)
edge(L, 'PAD2', False, lt=True)
L.execute('WowCompanion.padMapHold().tick(true)')
hm = last(L, 'holdmap')
check('bare:7' in (hm.get('b') or ''), '3. the holdmap (the app ring and fire): bare:7 while the layer is live', hm)
L.execute('HB("WowCompanionCombatFace8").a["wc-given"] = true; HB("WowCompanionCombatFace6").a["wc-given"] = true; HB("WowCompanionCombatFace5").a["wc-given"] = true; WowCompanion.padMapHold().tick(true)')
hm = last(L, 'holdmap')
check('bare:7' not in (hm.get('b') or ''), '3. ... given back: not listed (B is as today)', hm)
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }) do local b = HB(n); if b then b.a["wc-given"] = nil end end')
check(len(lst(L, 'VIOL')) == v0 and not clean(L), '3. nothing blocked, the snippets clean', clean(L))

# ---------------------------------------------------------------- (4) NO BINDING
L.execute('COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(1)')
check(a(L, 'WowCompanion.padMap.clearCombatFace(7)') is True, '4. (B\'s binding cleared)')
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight"; b.a["wc-given"] = nil end end')
d = edge(L, 'PAD2', True)
check(d['kind'] == 'bstop' and a(L, 'HB("WowCompanionCombatFace8").a["wc-given"]') is True,
      '4. no binding: B gives back on its press, exactly as today', d)
edge(L, 'PAD2', False)
L.execute('COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(1)')
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }) do local b = HB(n); if b then b.a["wc-given"] = nil end end')

# ---------------------------------------------------------------- (4b) A NEW TARGET BRINGS THE BUTTONS BACK (m254, issue 765)
GIVEN = 'HB("WowCompanionCombatFace8").a["wc-given"]'
L.execute('UNITS.target = { name = "Boar", foe = true, alive = true }; fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight" end end')
edge(L, 'PAD2', True); edge(L, 'PAD2', False)
L.execute('driveStates(); advance(0.3)')
check(a(L, GIVEN) is True, "4b. the first B gives back and stays so, its target kept")
L.execute('UNITS.target = nil; driveStates(); advance(0.3)')
check(a(L, GIVEN) is True, "4b. no target: still given back")
L.execute('UNITS.target = { name = "Friend", foe = false, alive = true }; driveStates(); advance(0.3)')
check(a(L, GIVEN) is True, "4b. a friend targeted: still given back")
L.execute('UNITS.target = { name = "Wolf", foe = true, alive = false }; driveStates(); advance(0.3)')
check(a(L, GIVEN) is True, "4b. a dead enemy: still given back")
nb = nsent(L)
L.execute('UNITS.target = { name = "Bear", foe = true, alive = true }; driveStates(); fire("PLAYER_TARGET_CHANGED"); advance(0.6)')
pmd = docs(L, nb, 'padmap')
check(len(pmd) > 0 and (pmd[-1].get('m') or {}).get('fight') is True, "4b. ... and the app is told at once (padmap fight)", [(x.get('m') or {}).get('fight') for x in pmd])
check(a(L, GIVEN) is None and a(L, 'HB("WowCompanionCombatFace5").a["wc-given"]') is None, "4b. a living enemy targeted in the fight: the buttons are back")
check(not clean(L), "4b. nothing blocked, the snippets clean", clean(L))
L.execute('UNITS.target = nil; COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(1)')

# ---------------------------------------------------------------- (4c) B'S PAUSE AFTER A ROOM (m255, issue 765)
FB = 'HB("WowCompanionFaceB")'
L.execute('UNITS.target = { name = "Boar", foe = true, alive = true }; fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(1)')
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceB" }) do local b = HB(n); if b then b.a["wc-state"] = "fight"; b.a["wc-given"] = nil end end')
ROOM = FB + '.a["wc-mode"] = "room"; ' + FB + '.a["wc-room-dest"] = "GPTop7"'
OUT = FB + '.a["wc-mode"] = nil; ' + FB + '.a["wc-room-dest"] = nil'
L.execute(ROOM)
d = edge(L, 'PAD2', True); edge(L, 'PAD2', False)
check(d['kind'] == 'native' and a(L, GIVEN) is None, "4c. a room open in a fight: B is the room's", d)
L.execute(OUT + '; LOOK(4)')
d = edge(L, 'PAD2', True); u = edge(L, 'PAD2', False)
check(d['kind'] == 'bquiet' and not d['acts'] and not u['acts'] and a(L, GIVEN) is None, "4c. B again 0.8 s later: nothing at all, the combat buttons stay", (d, u))
d = edge(L, 'PAD2', True, lt=True); edge(L, 'PAD2', False, lt=True)
check(d['kind'] != 'bquiet' and a(L, GIVEN) is None, "4c. LT + B in the pause: its own ability, as ever", d)
L.execute('LOOK(1)')
check(a(L, FB + '.a["wc-bq"]') is None, "4c. the pause shuts by itself at 1 s (m257, the user 2026-12-28)")
d = edge(L, 'PAD2', True); edge(L, 'PAD2', False)
check(d['kind'] == 'bstop' and a(L, GIVEN) is True, "4c. after it B is the fight's Back as today", d)
L.execute('for _, n in ipairs({ "WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8" }) do local b = HB(n); if b then b.a["wc-given"] = nil end end')
L.execute(ROOM); edge(L, 'PAD2', True); edge(L, 'PAD2', False)
L.execute(OUT + '; UNITS.target = nil; COMBAT = false; driveStates(); fire("PLAYER_REGEN_ENABLED"); advance(1)')
d = edge(L, 'PAD2', True); edge(L, 'PAD2', False)
check(d['kind'] != 'bquiet', "4c. the fight over: no pause", d)
L.execute(ROOM); edge(L, 'PAD2', True); edge(L, 'PAD2', False); L.execute(OUT)
d = edge(L, 'PAD2', True); edge(L, 'PAD2', False)
check(d['kind'] != 'bquiet', "4c. a room closed out of a fight: no pause", d)
check(not clean(L), "4c. nothing blocked, the snippets clean", clean(L))

# ---------------------------------------------------------------- (5) PARTY MODE
p = a(L, 'WowCompanion.padMap.party')
spells = [dict(x) for x in a(L, 'WowCompanion.padMap.party.cfg()').spells.values()] if p else []
sid = spells[0]['id'] if spells else None
check(sid is not None and a(L, 'WowCompanion.padMap.party.put("b", %d)' % sid) is True, '5. Party mode\'s B: a party spell', spells[:2])
check(a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-ps-b"]') is not None, '5. armed on the pad ("wc-ps-b")')
c = a(L, 'WowCompanion.padMap.party.cfg()')
check(c.b is not None and c.b.id == sid, '5. partycfg carries it (b)')
check(a(L, 'HB("WowCompanionFaceB") and HB("WowCompanionFaceB").refs["wc-ppad"] == rawget(_G, "WowCompanionPartyPad")'),
      '5. B knows the pad (its pick)')
L.execute('clickName("WowCompanionPartyToggle", true); clickName("WowCompanionPartyToggle", false); advance(0.3)')
on = a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-party"]')
check(on is True, '5. Party mode on')
if on:
    d = edge(L, 'PAD2', True)
    u = edge(L, 'PAD2', False)
    casts = [x for x in u['acts'] if x.get('kind') in ('spell', 'cast')]
    check(d['kind'] == 'holdkeep' and u['kind'] == 'bcast' and casts and a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-party"]') is True,
          '5. a TAP: the binding cast on the pick; Party mode stays on', (d, u))
    d, u = hold(L, 'PAD2', 3)
    check(d['kind'] == 'holdkeep' and a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-party"]') is None,
          '5. a HOLD: Party mode off (its own B)', (u, a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-k"]')))
    check(a(L, 'WowCompanion.padMap.party.put("b", false)') is True and a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-ps-b"]') is None,
          '5. cleared')
    L.execute('clickName("WowCompanionPartyToggle", true); clickName("WowCompanionPartyToggle", false); advance(0.3)')
    d = edge(L, 'PAD2', True)
    check(d['kind'] != 'holdkeep' and a(L, 'rawget(_G, "WowCompanionPartyPad").a["wc-party"]') is None,
          '5. no binding: B turns Party mode off at once, as today', d)
    edge(L, 'PAD2', False)

# ---------------------------------------------------------------- (6) THE CONTROLLER ROOM
check('local function bHere() return tc.pos == 7 and fightView() and shownSet() == 1 end' in ptc
      and 'out[1] = "bhold"' in ptc and 'if bDt() then out[2] = "btime" end' in ptc,
      '6. B\'s gear on the In combat tab: its Back row (p78: Hold | Double tap, test_b_back_dt.py), then the alert\'s rows')
check('if tc.view == "combat" and isFace(h) then' in ptc, '6. A on B (In combat): the chooser (B is a face there now)')

# ---------------------------------------------------------------- (6b) THE TOP BAR (ActionBar nbar50)
ab = open(os.path.join(os.path.dirname(HERE), 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion',
                       'ActionBar.lua'), encoding='utf-8').read()
check('V = "nbar60"' in ab and ('Media' + chr(92) * 2 + 'home_red_swirl"') in ab and 'pcall(NB.bBack, b, set == 1 and' in ab
      and ab.index('pcall(NB.holdShow, b, set, page)') < ab.index('pcall(NB.bBack, b, set == 1 and'),
      "6b. the top bar: B's hold badge is the red Home swirl while its binding shows (after holdShow, which hides it)")
tga = os.path.join(os.path.dirname(HERE), 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion', 'Media',
                   'home_red_swirl.tga')
hd = open(tga, 'rb').read(18) if os.path.exists(tga) else b''
check(len(hd) == 18 and hd[2] == 2 and hd[12:16] == bytes([64, 0, 64, 0]) and hd[16] == 32, "6b. Media/home_red_swirl.tga: 64 x 64, 32-bit")
check('if set == 1 and type(b) == "table" and b.id ~= nil then return { kind = "spell", id = num(b.id)' in ab,
      "6b. Party mode's B on the base layer: its spell (else Back)")

# ---------------------------------------------------------------- (7) THE TAINT PASS, NO TRACE
check(not clean(L), '7. no blocked call, the snippets clean', clean(L))
pre = pm[pm.index('local PRE = [=['):pm.index(']=]', pm.index('local PRE = [=['))]
check('SetBinding' not in pre and 'SetCVar' not in pre and 'CreateMacro' not in pre and 'EditMacro' not in pre,
      '7. the secure snippet writes no binding, CVar or macro')
check(len(docs(L, n0, 'error')) == 0, '7. no error documents')

print(f'\n{passes} passed, {fails} failed')
sys.exit(1 if fails else 0)

"""THE STALE ATTACK SWITCH LETS GO (PadMap m248; m249 the 4 s rule), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT laid over
it (the lockdown, the press model, the restricted snippets).

    python -B tools/test_stale_attack_switch.py

A player's report on 1.0.59 (a warrior): "My bar got stuck in combat mode and I could not loot. it got unstuck after finishing another
fight." The out-of-combat fight switch ("wc-pre": face.aa from PLAYER_ENTER_COMBAT, face.ar from START_AUTOREPEAT_SPELL) was cleared only
by PLAYER_LEAVE_COMBAT / STOP_AUTOREPEAT_SPELL; when the game never sent those, X stayed the In combat spell instead of Interact until the
next fight's end. Now, out of combat, the switch is checked against the game and the target.

Proves: (1) the game says Auto Attack is not current (no PLAYER_LEAVE_COMBAT): the switch lets go within about a second, wc-pre drops on
X and the D-pad, the D-pad press is the slot's own spell again, a faceswap says "attack-stale"; (2) a REAL but stale auto-attack (Auto
Attack still current) on a dead target: lets go after about 2 s, not before; (3) the target cleared (PLAYER_TARGET_CHANGED): lets go after
about 2 s; (4) m249 (a player's report on 1.0.61; the user's ruling 2026-12-19 "Let go after ~4 s"): an attack started out of combat that never
becomes a fight lets go after about 4 s (the attack itself not stopped, a faceswap "attack-nofight"); (4b) a GENUINE PULL (the fight
starts inside the window) stays on for 10 s and the D-pad casts the In combat spell; (4c) the target out of melee range for about 2 s lets
go sooner ("attack-far"); (4d) m21's re-arm out of combat after a give-back gets its own 4 s and cannot trap the bar again; (4e) the review: a cast of the
player's (a caster's opener at range) holds both clocks, the switch lets go only after it when no fight came;
(5) LOOT_READY checks at once (before the 1 s ticker); (6) in a fight nothing is changed (no lockdown breach), and after a fight with a
lost PLAYER_LEAVE_COMBAT the fight's end (+0.5 s) lets go; (7) auto-repeat: Auto Shot said not running lets go, Auto Shot running on a
living enemy stays; (8) the game cannot say (no IsCurrentSpell answer, a target it cannot judge): nothing is cleared by its word (the 4 s rule still holds); (9) the check
stops once the switch is off (no timer left running for it); (10) nothing protected from insecure code, no spied call, no snippet error.
Needs lupa. Exit code 1 on any failure."""
import sys

from wowstub import boot_world, docs, nsent

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# the game's answers this test drives: Auto Attack current (CUR), the auto-repeat spells (KNOWN / REPEAT), UnitCanAttack from UNITS
PRE = r'''
ACTIONINFO = {}
function GetActionInfo(s) local a = ACTIONINFO[s]; if a then return a[1], a[2] end end
UNITS.target = { name = "Kobold", alive = true, foe = true }
CUR, KNOWN, REPEAT, CANSAY = {}, {}, {}, true
C_Spell.IsCurrentSpell = function(id) return CUR[id] end
C_Spell.IsAutoRepeatSpell = function(id) return REPEAT[id] end
function IsPlayerSpell(id) return KNOWN[id] == true end
function UnitCanAttack(a, u) if not CANSAY then return nil end local x = UNITS[u]; return x ~= nil and x.foe == true end
local top = GamepadMainActionBarFrame.PageUnit.TopCenteredAnchor.Bar
local get = top.GetActionButtonByIndex
top.GetActionButtonByIndex = function(self, pos)
    local name = "GPTop" .. pos
    local b = rawget(_G, name)
    if b then return b end
    b = get(self, pos)
    b._tpl = ""
    b.clicks = { "AnyDown", "AnyUp" }
    b.scripts.OnClick = function(_, _, down) ACTIONS[#ACTIONS + 1] = { kind = "bar", btn = name, down = down and true or false } end
    rawset(_G, name, b)
    return b
end
'''


def world():
    L, errs = boot_world(pre=PRE)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute('WowCompanion.spellsStorageFor = function(page, set, pos) return (page - 1) * 48 + (set - 1) * 12 + pos end')
    settle(L)
    # an In-combat spell on D-pad Up (page 1, set 1, pos 2), as the In combat tab stores it
    s = int(L.eval('WowCompanion.spellsStorageFor(1, 1, 2)'))
    L.execute('''local k = WowCompanion.charKey()
WowCompanionSpellsDB.fightBy = WowCompanionSpellsDB.fightBy or {}
WowCompanionSpellsDB.fightBy[k] = WowCompanionSpellsDB.fightBy[k] or {}
WowCompanionSpellsDB.fightBy[k][%d] = { id = 331, n = "Healing Wave", i = 136052, page = 1, set = 1, pos = 2 }
fire("ACTIONBAR_SLOT_CHANGED", %d)''' % (s, s))
    settle(L)
    return L


def settle(L):
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); NOW = NOW + 2; tick(0.1); advance(0.6)')


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def press(L, key):
    a0 = int(L.eval('#ACTIONS'))
    how, log = L.eval('hwPress')(key, False, False)
    L.execute('advance(0.2)')
    acts = [dict(L.eval('ACTIONS[%d]' % i)) for i in range(a0 + 1, int(L.eval('#ACTIONS')) + 1)]
    return {"how": how, "acts": acts}


def casts(r):
    return [a.get('line') for a in r['acts'] if a.get('kind') == 'macroline']


def own(r, pos):
    bar = [a.get('btn') for a in r['acts'] if a.get('kind') == 'bar']
    return r['how'] == 'game' or ('GPTop%d' % pos) in bar


FIGHT = "/cast Healing Wave"


def pre(L):
    """wc-pre on X (None when X is not a router button) and on the D-pad Up router button (True / None)"""
    x = L.eval('rawget(_G, "WowCompanionFaceX") and WowCompanionFaceX.a["wc-pre"]')
    d = L.eval('rawget(_G, "WowCompanionFaceD2") and WowCompanionFaceD2.a["wc-pre"]')
    return x, d


def on(L):
    x, d = pre(L)
    return x in (True, None) and d is True     # X: wc-pre where X is a router button (no In-combat spell on X here: not one)


def off(L):
    x, d = pre(L)
    return not x and not d


def start(L, ev="PLAYER_ENTER_COMBAT"):
    """the attack starts (no lockdown yet), its own end event never comes in these scenarios"""
    L.execute('fire("%s"); advance(0.1)' % ev)


def wait(L, s):
    L.execute('advance(%s)' % s)


def swaps(L, n0):
    return [d.get('why') for d in docs(L, n0, 'faceswap')]


# ---------------------------------------------------------------- (1) the game says Auto Attack is not current
W = world()
W.execute('CUR[6603] = true')
start(W)
check(on(W), "(1) setup: the attack's start set wc-pre on X and the D-pad", pre(W))
r = press(W, "PADDUP")
check(casts(r) == [FIGHT], "(1) setup: the attack running, D-pad Up casts the In-combat spell", (r['how'], casts(r)))
n0 = nsent(W)
W.execute('CUR[6603] = false')            # the game stopped attacking; PLAYER_LEAVE_COMBAT never came
wait(W, 1.2)
check(off(W), "(1) Auto Attack not current: the switch let go within about a second (wc-pre gone on X and the D-pad)", pre(W))
check("attack-stale" in swaps(W, n0), "(1) a faceswap says why: attack-stale", swaps(W, n0))
settle(W)
r = press(W, "PADDUP")
check(FIGHT not in casts(r) and own(r, 2), "(1) D-pad Up is the slot's own spell again", r)
check(W.eval('WowCompanionFaceX.a["wc-state"]') != 'fight', "(1) the router's fight state is idle", W.eval('WowCompanionFaceX.a["wc-state"]'))
check(clean(W) == {}, "(1) clean", clean(W))
# the next real start still switches on (a NEW start)
W.execute('CUR[6603] = true')
start(W)
check(on(W), "(1) the next attack's start switches on again", pre(W))
W.execute('fire("PLAYER_LEAVE_COMBAT"); advance(0.3)')
check(off(W), "(1) and its own end lets go as before", pre(W))

# ---------------------------------------------------------------- (2) a real but stale auto-attack on a dead target
D = world()
D.execute('CUR[6603] = true')
start(D)
D.execute('UNITS.target.alive = false')   # the mob died; the game keeps Auto Attack current
wait(D, 1.2)
check(on(D), "(2) the target just died: not yet (under 2 s)", pre(D))
wait(D, 2.0)
check(off(D), "(2) Auto Attack still current but no living enemy for 2 s: the switch let go", pre(D))
check(clean(D) == {}, "(2) clean", clean(D))

# ---------------------------------------------------------------- (3) the target cleared
C = world()
C.execute('CUR[6603] = true')
start(C)
C.execute('UNITS.target = nil; fire("PLAYER_TARGET_CHANGED"); advance(0.5)')
check(on(C), "(3) the target cleared: not yet", pre(C))
wait(C, 2.5)
check(off(C), "(3) no target for 2 s: the switch let go", pre(C))
check(clean(C) == {}, "(3) clean", clean(C))

# ---------------------------------------------------------------- (4) m249: an attack that never becomes a fight lets go after ~4 s
P = world()
P.execute('CUR[6603] = true')
start(P)
wait(P, 2.5)
check(on(P), "(4) Auto Attack current on a living enemy, no fight yet: still on at about 2.6 s", pre(P))
r = press(P, "PADDUP")
check(casts(r) == [FIGHT], "(4) and D-pad Up casts the In-combat spell meanwhile", (r['how'], casts(r)))
n0 = nsent(P)
a0 = int(P.eval('#ACTIONS'))
wait(P, 2.0)
check(off(P), "(4) no fight within about 4 s (m249, the user's ruling \"Let go after ~4 s\"): the switch let go", pre(P))
check("attack-nofight" in swaps(P, n0), "(4) a faceswap says why: attack-nofight (the WCPAD line)", swaps(P, n0))
acts = [dict(P.eval('ACTIONS[%d]' % i)) for i in range(a0 + 1, int(P.eval('#ACTIONS')) + 1)]
check(not any('stopattack' in str(x.get('line', '')).lower() for x in acts) and lst(P, 'SPY') == [],
      "(4) the attack itself is not stopped (no /stopattack, no spied call)", acts)
check(P.eval('CUR[6603]') is True, "(4) the game still says Auto Attack is current (nothing of ours stopped it)")
settle(P)
r = press(P, "PADDUP")
check(FIGHT not in casts(r) and own(r, 2), "(4) after it: D-pad Up is the slot's own spell again", r)
check(clean(P) == {}, "(4) clean", clean(P))

# ---------------------------------------------------------------- (4b) a real pull: the fight comes inside the window and stays on
G = world()
G.execute('CUR[6603] = true')
start(G)
wait(G, 1.5)
G.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
for _ in range(10):
    wait(G, 1.0)
check(on(G), "(4b) a genuine pull (the fight began at 1.5 s): still on 10 s later", pre(G))
r = press(G, "PADDUP")
check(casts(r) == [FIGHT], "(4b) and D-pad Up still casts the In-combat spell", (r['how'], casts(r)))
check(clean(G) == {}, "(4b) clean (nothing changed in the lockdown)", clean(G))
G.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); fire("PLAYER_LEAVE_COMBAT"); advance(1)')
check(off(G), "(4b) its end lets go as before", pre(G))

# ---------------------------------------------------------------- (4c) m249: the target out of melee range for about 2 s
FR = world()
FR.execute('CUR[6603] = true')
start(FR)
FR.execute('RANGE.target = false')        # the enemy is out of reach (the game's own range answer)
wait(FR, 1.2)
check(on(FR), "(4c) out of range: not yet (under 2 s)", pre(FR))
n0 = nsent(FR)
wait(FR, 2.0)                             # the 1 s check: about 2 s after it was first seen out of range, well before 4 s
check(off(FR), "(4c) out of melee range for about 2 s: the switch let go before the 4 s", pre(FR))
check("attack-far" in swaps(FR, n0), "(4c) a faceswap says why: attack-far", swaps(FR, n0))
check(clean(FR) == {}, "(4c) clean", clean(FR))
FR2 = world()
FR2.execute('CUR[6603] = true; RANGE.target = true')
start(FR2)
wait(FR2, 3.0)
check(on(FR2), "(4c) in range, no fight yet: still on at 3 s (only the 4 s rule applies)", pre(FR2))

# ---------------------------------------------------------------- (4d) m249: m21's re-arm out of combat gets the same 4 s, no re-trap
RA = world()
RA.execute('CUR[6603] = true')
start(RA)
wait(RA, 0.5)
RA.execute('WowCompanion.padMap.giveBack(); advance(0.3)')
x, d = pre(RA)
given = RA.eval('WowCompanionFaceD2.a["wc-given"]')
check(given is True, "(4d) setup: Home's give-back (out of combat) gave A / X / Y and the D-pad back", given)
wait(RA, 2.0)
RA.execute('doClick(WowCompanionFaceRearm, "LeftButton", true); advance(0.2)')   # the start-attack line's re-arm click on a living enemy
check(on(RA) and RA.eval('WowCompanionFaceD2.a["wc-given"]') is None, "(4d) the re-arm at about 2.8 s: armed again", pre(RA))
wait(RA, 2.5)
check(on(RA), "(4d) 2.5 s after the re-arm (about 5.3 s after the start): still on (its own 4 s)", pre(RA))
n0 = nsent(RA)
wait(RA, 2.0)
check(off(RA), "(4d) about 4.5 s after the re-arm with no fight: the switch let go again", pre(RA))
check("attack-nofight" in swaps(RA, n0), "(4d) said, though the give-back had left face.swapped off", swaps(RA, n0))
RA.execute('doClick(WowCompanionFaceRearm, "LeftButton", true); advance(0.2)')
check(off(RA), "(4d) another re-arm click on the same running attack: nothing to re-arm (the switch stays off)", pre(RA))
check(clean(RA) == {}, "(4d) clean", clean(RA))

# ---------------------------------------------------------------- (4e) the review: a caster's opener - a cast holds both clocks
CA = world()
CA.execute('CUR[6603] = true; RANGE.target = false; CASTING = true; function UnitCastingInfo(u) if CASTING and u == "player" then return "Frostbolt" end end')
start(CA)                                 # "Start the attack when a spell is cast": the attack starts at once, 30 yards out
wait(CA, 5.0)
check(on(CA), "(4e) casting out of range for 5 s (a long cast): still on (no far, no 4 s while a cast runs)", pre(CA))
CA.execute('CASTING = false')             # the bolt flies
wait(CA, 1.2)
check(on(CA), "(4e) the cast just ended, the bolt in the air: still on", pre(CA))
CA.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.2)')
wait(CA, 5.0)
check(on(CA), "(4e) the bolt landed (the fight): stays on", pre(CA))
check(clean(CA) == {}, "(4e) clean", clean(CA))
CB = world()
CB.execute('CUR[6603] = true; RANGE.target = false; CASTING = true; function UnitCastingInfo(u) if CASTING and u == "player" then return "Frostbolt" end end')
start(CB)
wait(CB, 3.0)
CB.execute('CASTING = false')             # the cast went nowhere (no fight comes)
n0 = nsent(CB)
wait(CB, 3.5)
check(off(CB), "(4e) a cast that never made a fight: the switch lets go about 2-3 s after it", pre(CB))
check(swaps(CB, n0) != [], "(4e) and says why", swaps(CB, n0))
check(clean(CB) == {}, "(4e) clean", clean(CB))

# ---------------------------------------------------------------- (5) LOOT_READY checks at once
L5 = world()
L5.execute('CUR[6603] = true')
start(L5)
L5.execute('CUR[6603] = false; fire("LOOT_READY"); advance(0.3)')
check(off(L5), "(5) LOOT_READY: checked at once (0.3 s, before the 1 s ticker)", pre(L5))
check(clean(L5) == {}, "(5) clean", clean(L5))

# ---------------------------------------------------------------- (6) a fight: nothing in the lockdown; its end lets go
F = world()
F.execute('CUR[6603] = true')
start(F)
F.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')
F.execute('CUR[6603] = false; UNITS.target = nil; fire("PLAYER_TARGET_CHANGED"); fire("LOOT_READY"); advance(5)')
check(on(F), "(6) in the fight: wc-pre is not touched (the lockdown)", pre(F))
check(clean(F) == {}, "(6) in the fight: no lockdown breach", clean(F))
F.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(0.3)')
check(on(F), "(6) the fight's end: not before 0.5 s", pre(F))
F.execute('advance(0.4)')
check(off(F), "(6) the fight's end (+0.5 s) with PLAYER_LEAVE_COMBAT lost: the switch let go", pre(F))
settle(F)
r = press(F, "PADDUP")
check(FIGHT not in casts(r) and own(r, 2), "(6) after it: D-pad Up is the slot's own spell", r)
check(clean(F) == {}, "(6) clean", clean(F))

# ---------------------------------------------------------------- (7) auto-repeat (Auto Shot)
A = world()
A.execute('KNOWN[75] = true; REPEAT[75] = true')
start(A, "START_AUTOREPEAT_SPELL")
check(on(A), "(7) setup: Auto Shot's start set wc-pre", pre(A))
wait(A, 3)
check(on(A), "(7) Auto Shot running on a living enemy: stays on", pre(A))
n0 = nsent(A)
A.execute('REPEAT[75] = false')           # STOP_AUTOREPEAT_SPELL never came
wait(A, 1.2)
check(off(A), "(7) Auto Shot said not running: the switch let go", pre(A))
check("repeat-stale" in swaps(A, n0), "(7) a faceswap says why: repeat-stale", swaps(A, n0))
check(clean(A) == {}, "(7) clean", clean(A))

# ---------------------------------------------------------------- (7b) a classic Shoot Bow with Throw known (the review)
B = world()
B.execute('KNOWN[2764] = true; REPEAT[2764] = false; KNOWN[2480] = true; REPEAT[2480] = true')   # Throw known but idle, Shoot Bow running
start(B, "START_AUTOREPEAT_SPELL")
wait(B, 3)
check(on(B), "(7b) Shoot Bow running (Throw known, idle) on a living enemy: stays on", pre(B))
B.execute('REPEAT[2480] = false')
wait(B, 1.2)
check(off(B), "(7b) Shoot Bow said not running: the switch let go", pre(B))
check(clean(B) == {}, "(7b) clean", clean(B))

# ---------------------------------------------------------------- (8) the game cannot say: nothing cleared
N = world()
N.execute('CANSAY = false')               # no IsCurrentSpell answer (CUR empty) and UnitCanAttack answers nothing
start(N)
start(N, "START_AUTOREPEAT_SPELL")        # no auto-repeat spell known: nothing to ask
wait(N, 3)
check(on(N), "(8) no answer from the game: nothing is cleared by the game's word (3 s)", pre(N))
wait(N, 2)
check(off(N), "(8) m249: the 4 s rule needs no answer from the game: still no fight, so it let go", pre(N))
check(clean(N) == {}, "(8) clean", clean(N))

# ---------------------------------------------------------------- (9) the check stops once the switch is off
W.execute('advance(5)')
check(int(W.eval('#TIMERS')) == 0, "(9) the switch off: no timer left running for the check", W.eval('#TIMERS'))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

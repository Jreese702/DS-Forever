"""COMBAT BARS START (PadMap m252, Book b114; issue 757), off-device: the REAL add-on files under tools/wowstub.py's game with STRICT
laid over it (the lockdown, the press model, the restricted snippets).

    python -B tools/test_fight_start.py

A player's report: the bars went to combat mode while bashing a button at an enemy still out of reach. The owner's pick, 2026-12-23: a
setting "Combat bars start: When you attack / Only in combat", today's behaviour the default, every bar at once.

Proves: (1) the default: the padmap says "attack" and an attack out of combat switches as ever; (2) Only in combat by the app's taps
(padtab 39, 38, 0, 37, 29): stored per character, said in the padmap; an attack / an auto-repeat out of combat sets no "wc-pre" on any
router button, the padmap's `fight` and `armed`, WC.padMap.fightSw, WC.tgGrown and the holds' tab stay out of combat, and X / Y / A, the
D-pad, a trigger layer and B cast no In combat spell, no let-go clock runs; (3) PLAYER_REGEN_DISABLED switches everything in that event, before
the lockdown; (4) PLAYER_REGEN_ENABLED with the attack still on: all back at once; (5) a change in a fight is refused, nothing stored;
(6) a change while an attack runs out of combat applies at once, both ways, and the 4 s let-go still holds after it; an attack the game
says is over does not count; (7) another character keeps its own; (8) B's give-back and the same value pressed again; (9) nothing
protected from insecure code, no spied call, no snippet error; (10) m253: with the setting never touched, a character known by any ONE saved
record is still named by the shared macros' safety check, and the login clean-up deletes no shared macro it holds. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from wowstub import boot_world, docs, nsent

PADMAP = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "companion", "app", "src", "main", "assets", "companion", "addons",
                           "WowCompanionSpells", "PadMap.lua"), encoding="utf-8").read()

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
ACTIONINFO = {}
function GetActionInfo(s) local a = ACTIONINFO[s]; if a then return a[1], a[2] end end
UNITS.target = { name = "Kobold", alive = true, foe = true }
CUR = {}
C_Spell.IsCurrentSpell = function(id) return CUR[id] end
function UnitCanAttack(a, u) local x = UNITS[u]; return x ~= nil and x.foe == true end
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
# the In combat set: X / Y / A / B by position, D-pad Up on the bare set, D-pad Right on LT's
FACES = {5: "Lightning Bolt", 6: "Earth Shock", 8: "Stormstrike", 7: "Purge"}
KEYS = [("PAD3", False, "Lightning Bolt"), ("PAD4", False, "Earth Shock"), ("PAD1", False, "Stormstrike"), ("PAD2", False, "Purge"),
        ("PADDUP", False, "Healing Wave"), ("PADDRIGHT", True, "Lesser Healing Wave")]
BTNS = ["WowCompanionCombatFace5", "WowCompanionCombatFace6", "WowCompanionCombatFace8", "WowCompanionFaceD1", "WowCompanionFaceD2", "WowCompanionFaceD3",
        "WowCompanionFaceD4", "WowCompanionFaceB"]


def settle(L):
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); NOW = NOW + 2; tick(0.1); advance(0.6)')


def world():
    L, errs = boot_world(pre=PRE)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute('WowCompanion.spellsStorageFor = function(page, set, pos) return (page - 1) * 48 + (set - 1) * 12 + pos end')
    settle(L)
    L.execute('local k = WowCompanion.charKey(); local D = WowCompanionSpellsDB; D.faceBy = D.faceBy or {}; D.faceBy[k] = {%s}'
              % ', '.join('[%d] = { id = %d, n = "%s", i = 1 }' % (p, 400 + p, n) for p, n in FACES.items()))
    L.execute('''local k = WowCompanion.charKey(); local D = WowCompanionSpellsDB
D.fightBy = D.fightBy or {}; D.fightBy[k] = D.fightBy[k] or {}
D.fightBy[k][2] = { id = 331, n = "Healing Wave", i = 1, page = 1, set = 1, pos = 2 }
D.fightBy[k][15] = { id = 8004, n = "Lesser Healing Wave", i = 1, page = 1, set = 2, pos = 3 }
WowCompanion.padMap.setCombat(true); fire("ACTIONBAR_SLOT_CHANGED", 2)''')
    settle(L)
    return L


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def casts(L):
    """what each key of the In combat set casts now (its /cast lines), in KEYS' order"""
    out = []
    for key, lt, _ in KEYS:
        a0 = int(L.eval('#ACTIONS'))
        L.eval('hwPress')(key, lt, False)
        L.execute('advance(0.02)')
        acts = [dict(L.eval('ACTIONS[%d]' % i)) for i in range(a0 + 1, int(L.eval('#ACTIONS')) + 1)]
        did = [str(a.get('line'))[6:] for a in acts if a.get('kind') == 'macroline' and str(a.get('line')).startswith('/cast ')]
        did += [a.get('spell') for a in acts if a.get('kind') == 'spell']
        out.append(did[-1] if did else None)
    return out


ALL = [n for _, _, n in KEYS]
NONE = [None] * len(KEYS)


def pre(L):
    return [b for b in BTNS if L.eval('rawget(_G, "%s") and %s.a["wc-pre"]' % (b, b))]


def padmap(L, n0=0):
    return (docs(L, n0, 'padmap') or [{}])[-1].get('m') or {}


def words(L):
    """every word the bars read: the router's switch, the target glyph's / plate's, the padmap's fight and armed faces"""
    L.execute('advance(1.2)')
    m = padmap(L)
    return (L.eval('WowCompanion.padMap.fightSw()'), L.eval('WowCompanion.tgGrown()'), bool(m.get('fight')), bool((m.get('face') or {}).get('armed')))


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def choose(L, only):
    n0 = nsent(L)
    padtab(L, 39, 38, 0, 37, 29 if only else 28)
    L.execute('advance(0.1)')
    return [(d.get('ok'), d.get('why')) for d in docs(L, n0, 'padack') if d.get('op') == 'fightstart']


STORE = '(WowCompanionSpellsDB.fightStart or {})[WowCompanion.charKey()]'
ATTACK = 'CUR[6603] = true; fire("PLAYER_ENTER_COMBAT"); advance(0.1)'
STOP = 'CUR[6603] = false; fire("PLAYER_LEAVE_COMBAT"); advance(0.1)'
OFF, ON = (False, False, False, False), (True, True, True, True)

# ---------------------------------------------------------------- (1) the default: as ever
W = world()
check((padmap(W).get('face') or {}).get('start') == 'attack' and W.eval(STORE) is None, "(1) none chosen: the padmap says attack, nothing stored",
      padmap(W).get('face'))
check(casts(W) == NONE, "(1) at rest: no In combat spell on any button", casts(W))
W.execute(ATTACK)
check(len(pre(W)) >= 5, "(1) an attack out of combat sets wc-pre on the router's buttons", pre(W))
check(casts(W) == ALL, "(1) and every button casts its In combat spell", casts(W))
check(words(W) == ON, "(1) and every word says so", words(W))
W.execute(STOP)
settle(W)

# ---------------------------------------------------------------- (2) Only in combat: the attack switches nothing
got = choose(W, True)
check(got == [(True, None)], "(2) the app's taps set Only in combat", got)
check(W.eval(STORE) == 1, "(2) stored for this character", W.eval(STORE))
W.execute('advance(1)')
check((padmap(W).get('face') or {}).get('start') == 'combat', "(2) the padmap says combat", padmap(W).get('face'))
for ev, start, stop in (("an attack", ATTACK, STOP),
                        ("an auto-repeat", 'fire("START_AUTOREPEAT_SPELL"); advance(0.1)', 'fire("STOP_AUTOREPEAT_SPELL"); advance(0.1)')):
    n0 = nsent(W)
    W.execute(start)
    check(pre(W) == [], "(2) %s out of combat: no wc-pre anywhere" % ev, pre(W))
    check(casts(W) == NONE, "(2) %s: X / Y / A / B, the D-pad and LT keep the Out of combat set" % ev, casts(W))
    check(words(W) == OFF, "(2) %s: the switch, the glyph's word, the padmap's fight and armed all say no" % ev, words(W))
    check(W.eval('WowCompanion.padMapHold().tabNow()') == 'normal', "(2) %s: the holds stay on the Out of combat tab" % ev)
    W.execute('advance(6)')
    check([d.get('why') for d in docs(W, n0, 'faceswap') if str(d.get('why')).startswith(('attack-', 'repeat-'))] == [],
          "(2) %s: no let-go is said (there was nothing to let go of)" % ev, [d.get('why') for d in docs(W, n0, 'faceswap')])
    W.execute(stop)

# ---------------------------------------------------------------- (3) the fight: everything in the event itself; (4) its end
W.execute(ATTACK)
W.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates()')
check(W.eval('WowCompanion.padMap.fightSw()') is True and W.eval('WowCompanion.tgGrown()') is True, "(3) PLAYER_REGEN_DISABLED: the switch is on in that event")
check(casts(W) == ALL, "(3) every button casts its In combat spell", casts(W))
check(words(W) == ON, "(3) and every word says so", words(W))
check(clean(W) == {}, "(3) no lockdown breach", clean(W))
got = choose(W, False)
check(got == [(False, 'combat')] and W.eval(STORE) == 1, "(5) a change in the fight is refused, the choice kept", (got, W.eval(STORE)))
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates()')          # the attack still on (no PLAYER_LEAVE_COMBAT)
check(W.eval('WowCompanion.padMap.fightSw()') is False and pre(W) == [], "(4) the fight over, the attack still on: back in that event", pre(W))
check(casts(W) == NONE and words(W) == OFF, "(4) every button and word is out of combat again", (casts(W), words(W)))

# ---------------------------------------------------------------- (6) a change while the attack runs applies at once
n0 = nsent(W)
got = choose(W, False)
check(got == [(True, None)] and W.eval(STORE) == 0, "(6) back to When you attack (an explicit 0 stored)", (got, W.eval(STORE)))
check(len(pre(W)) >= 5 and casts(W) == ALL and words(W) == ON, "(6) with the attack running every bar switches at once", (pre(W), casts(W), words(W)))
W.execute('advance(4.5)')
check(pre(W) == [] and 'attack-nofight' in [d.get('why') for d in docs(W, n0, 'faceswap')], "(6) and the 4 s let-go holds after it",
      [d.get('why') for d in docs(W, n0, 'faceswap')])
W.execute(STOP)
W.execute(ATTACK)
check(casts(W) == ALL, "(6) a new attack: on as ever", casts(W))
choose(W, True)
check(pre(W) == [] and casts(W) == NONE and words(W) == OFF, "(6) Only in combat chosen while it runs: all back at once", (pre(W), casts(W)))
W.execute('CUR[6603] = false; advance(1)')                                          # the game never said the attack ended
choose(W, False)
check(pre(W) == [] and words(W) == OFF, "(6) back again with an attack the game says is over: it does not count", (pre(W), words(W)))

# ---------------------------------------------------------------- (8) B's give-back, and the same choice again
W.execute(STOP)
W.execute(ATTACK)
W.execute('WowCompanion.padMap.giveBack(); advance(0.2)')
check(W.eval('WowCompanion.padMap.fightSw()') is False, "(8) given back out of a fight: the switch is off")
choose(W, False)
check(W.eval('WowCompanion.padMap.fightSw()') is False, "(8) the same choice pressed again undoes no give-back")
W.execute(STOP)
settle(W)

# ---------------------------------------------------------------- (7) per character
choose(W, True)
W.execute('WowCompanionSpellsDB.fightStart = { ["Somebody-Elsewhere"] = 1 }')
check(W.eval('WowCompanion.padMap.fightStart()') == 'attack', "(7) another character's choice is not this one's")
W.execute(ATTACK)
check(casts(W) == ALL, "(7) this character switches at the attack", casts(W))
W.execute(STOP)
check(clean(W) == {}, "(9) no lockdown breach, no spied call, no snippet error", clean(W))

# ---------------------------------------------------------------- (10) m253: the setting never touched, the shared macros' safety check
S = world()
check(S.eval('WowCompanionSpellsDB.fightStart') is None, "(10) the setting never touched: no record of it")
S.execute('''MACS, DELS = {}, {}
GetMacroInfo = function(i) local m = MACS[i]; if m then return m[1], 1, m[2] end end
DeleteMacro = function(i) DELS[#DELS + 1] = i; MACS[i] = nil end''')
mac = re.search(r'mn = "(DS [^"]+)"[^\n]*?body = "((?:[^"\\\\]|\\\\.)*)"', PADMAP)
S.execute('MACS[1] = { "%s", "%s" }' % mac.groups())


def shared(L):
    n0 = nsent(L)
    L.execute('WowCompanion.padMap.cleanupDoc("test")')
    s = (docs(L, n0, 'padclean') or [{}])[-1].get('shared') or {}
    return s.get('names'), list(s.get('users') or []), list(s.get('unchecked') or []), bool(s.get('ok'))


check(shared(S) == ([mac.group(1)], [], [], True), "(10) nobody else known: the shared macro may go", shared(S))
for rec in ("faceBy", "attackBy", "dpad", "dpadZL", "binds", "ccOff", "fightStart", "cmdBy", "formFightBy", "smartBuffs"):
    S.execute('local D = WowCompanionSpellsDB; HAD = D.%s; D.%s = D.%s or {}; D.%s["Third-Realm"] = {}' % ((rec,) * 4))
    got = shared(S)
    S.execute('WowCompanionSpellsDB.%s["Third-Realm"] = nil; WowCompanionSpellsDB.%s = rawget(_G, "HAD")' % (rec, rec))   # rawget: the stub answers a nil global
    check(got[2] == ["Third-Realm"], "(10) a character known only by %s is named" % rec, got)
check(S.eval('WowCompanionSpellsDB.fightStart') is None, "(10) still no record of the setting")
S.execute('WowCompanionSpellsDB.genUse["Other-Realm"] = true')
check(shared(S) == ([mac.group(1)], ["Other-Realm"], [], False), "(10) a character known only by genUse holds it: named, not ok", shared(S))
S.execute('WowCompanion.padMap.autoClean("login")')
check(S.eval('#DELS') == 0, "(10) the login clean-up deletes nothing it still uses", S.eval('#DELS'))
check(S.eval('(WowCompanion.padMap.sharedRun())') is False and S.eval('#DELS') == 0, "(10) the asked-for run is refused too")
S.execute('WowCompanionSpellsDB.genUse["Other-Realm"] = false; WowCompanion.padMap.autoClean("login")')
check(S.eval('#DELS') == 1, "(10) nobody holds it any more: it goes, once", S.eval('#DELS'))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

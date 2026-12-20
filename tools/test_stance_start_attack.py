"""THE START-ATTACK LINES ONLY IN A STANCE WHERE THE SPELL WORKS (PadMap m249), off-device: the REAL add-on files under tools/wowstub.py's
game with STRICT laid over it (the lockdown, the press model, the restricted snippets).

    python -B tools/test_stance_start_attack.py

A player's report on 1.0.61 (a warrior): "hitting charge while in def stance (spell not available) does nothing but still switches to
combat action bar" (the user's pick 2026-12-19 "727 Charge stance fix"). "Start the attack when a spell is cast" ran /startattack and the
re-arm click before every harmful spell, even one the game refuses in the stance the character is in, and the attack's start switched
the bar to its In combat set.

Proves: (1) a classic warrior (Battle Stance 1, Defensive Stance 2; Berserker not learned): Charge's slot text is the start-attack lines
under [stance:1] (from the table: its tooltip has no "Requires" line here), Revenge's under [stance:2] (from its tooltip's "Requires
Defensive Stance"), Heroic Strike's as before (no stance), Intercept (Berserker Stance only, not learned) gets no lines at all;
(2) LT + X (Charge) pressed IN DEFENSIVE STANCE: the game's conditional rejects every start-attack line (no /startattack runs, no re-arm
click), only the game's own button; in Battle Stance the same press runs them; (3) X's fight spell (Charge, the In combat tab's) carries
the same condition; (4) the tooltip in another client language (SPELL_REQUIRED_FORM "Benoetigt %s", German form names) gives the same
answer; (5) a warrior whose forms are not the classic stances (another game's ids): the lines as before; no forms at all: as before;
(6) nothing protected from insecure code, no spied call (no macro, binding or CVar written), no snippet error. Needs lupa. Exit code 1 on
any failure."""
import re
import sys

from wowstub import boot_world

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


WORLD = r'''
CLASS = "WARRIOR"
SPELLNAME[100] = "Charge"; SPELLNAME[78] = "Heroic Strike"; SPELLNAME[6572] = "Revenge"; SPELLNAME[20252] = "Intercept"
SPELLNAME[2457] = "%(battle)s"; SPELLNAME[71] = "%(def)s"; SPELLNAME[2458] = "%(bers)s"
SPELLNAME[386164] = "Battle Stance"; SPELLNAME[386208] = "Defensive Stance"
HARM = { [100] = true, [78] = true, [6572] = true, [20252] = true, ["Charge"] = true, ["Heroic Strike"] = true, ["Revenge"] = true,
         ["Intercept"] = true }
C_Spell.IsSpellHarmful = function(s) return HARM[s] == true end
C_Spell.GetSpellInfo = function(s)
    for id, n in pairs(SPELLNAME) do if id == s or n == s then return { spellID = id, iconID = 130000 + id, name = n } end end
end
FORMS = %(forms)s
FORM = 2
function GetNumShapeshiftForms() return #FORMS end
function GetShapeshiftForm() return FORM end
function GetShapeshiftFormInfo(i) local f = FORMS[i]; if f then return 132000 + f, i == FORM, true, f end end
SPELL_REQUIRED_FORM = "%(fmt)s"
TIPS = { [6572] = { "Revenge", "%(revreq)s", "Instantly counterattack an enemy." }, [100] = { "Charge", "Charge an enemy." } }
TIPREADS = 0
C_TooltipInfo = { GetSpellByID = function(id)
    TIPREADS = TIPREADS + 1
    local t = TIPS[id]; if not t then return { lines = { { leftText = SPELLNAME[id] or "?" } } } end
    local lines = {}
    for i, s in ipairs(t) do lines[i] = { leftText = s } end
    return { lines = lines }
end }
ACTIONINFO = {}
function GetActionInfo(s) local a = ACTIONINFO[s]; if a then return a[1], a[2], a[3] end end
function GetActionTexture(s) local a = ACTIONINFO[s]; return a and 130000 + (tonumber(a[2]) or 0) or nil end
for _, a in ipairs({ { "TopCenteredAnchor", "GPTop" }, { "LeftCenteredAnchor", "GPLeft" }, { "RightCenteredAnchor", "GPRight" } }) do
    local bar = GamepadMainActionBarFrame.PageUnit[a[1]].Bar
    local g = bar.GetActionButtonByIndex
    bar.GetActionButtonByIndex = function(self, pos)
        local name = a[2] .. pos
        local b = rawget(_G, name)
        if b then return b end
        b = g(self, pos)
        b._tpl = ""
        b.clicks = { "AnyDown", "AnyUp" }
        b.scripts.OnClick = function(_, _, down) ACTIONS[#ACTIONS + 1] = { kind = "bar", btn = name, down = down and true or false } end
        rawset(_G, name, b)
        return b
    end
end
C_GamepadUI = { GetFirstGamepadActionStorageSlotIndex = function() return 1 end }   -- Book's storageFor: slot = (set - 1) * 12 + pos
Constants = { GamepadActionBarConstants = { NUM_SLOTS_PER_GAMEPAD_ACTION_BAR = 12, NUM_PAGEABLE_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT_STANDARD_PAGE = 48,
                                            NUM_RESERVED_SLOTS_PER_GAMEPAD_ACTION_BAR_PAGE_UNIT = 0 } }
-- LT + X = Charge (17), LT + Y = Heroic Strike (18), LT + A = Revenge (20), LT + D-pad = Intercept (13)
ACTIONINFO[17] = { "spell", 100 }
ACTIONINFO[18] = { "spell", 78 }
ACTIONINFO[20] = { "spell", 6572 }
ACTIONINFO[13] = { "spell", 20252 }
UNITS.target = { name = "Kobold", alive = true, foe = true }
'''
FACE = 'WowCompanionSpellsDB.faceBy = { [WHO .. "-" .. REALM] = { [5] = { id = 100, n = "Charge", i = 1 } } }\n'
EN = dict(battle="Battle Stance", def_="Defensive Stance", bers="Berserker Stance", fmt="Requires %s", revreq="Requires Defensive Stance")


def world(forms="{ 2457, 71 }", lang=EN, pre=''):
    p = WORLD % dict(battle=lang['battle'], bers=lang['bers'], fmt=lang['fmt'], revreq=lang['revreq'], forms=forms, **{'def': lang['def_']})
    L, errs = boot_world(pre=p + pre)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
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


def hdr(L, k):
    return L.eval('rawget(_G, "WowCompanionFaceRouter").a["%s"]' % k)


def lines_for(cond):
    if cond == "":
        return "/target [noexists][dead] softenemy\n/startattack [harm,nodead]\n/click [harm,nodead] WowCompanionFaceRearm\n"
    return ("/target [%s,noexists][%s,dead] softenemy\n/startattack [%s,harm,nodead]\n/click [%s,harm,nodead] WowCompanionFaceRearm\n"
            % (cond, cond, cond, cond))


def press(L, key, lt=False, rt=False):
    a0 = int(L.eval('#ACTIONS'))
    how, log = L.eval('hwPress')(key, lt, rt)
    L.execute('advance(0.2)')
    acts = [dict(L.eval('ACTIONS[%d]' % i)) for i in range(a0 + 1, int(L.eval('#ACTIONS')) + 1)]
    return {"how": how, "acts": acts}


def runs(line, form):
    """the game's macro conditional for one recorded line, in stance [form] (only [stance:a/b] matters here: the target is a living
    enemy, so [harm,nodead] holds and [noexists] / [dead] do not): True when a clause holds"""
    m = re.match(r'^(/\w+)\s*((?:\[[^\]]*\])*)\s*(.*)$', line)
    if not m or not m.group(2):
        return True
    for clause in re.findall(r'\[([^\]]*)\]', m.group(2)):
        ok = True
        for c in [x.strip() for x in clause.split(',') if x.strip()]:
            if c.startswith('stance:'):
                ok = ok and str(form) in c[len('stance:'):].split('/')
            elif c in ('noexists', 'dead'):
                ok = False
        if ok:
            return True
    return False


def ran(r, form):
    return [a.get('line') for a in r['acts'] if a.get('kind') == 'macroline' and runs(a.get('line'), form)]


def bar(r):
    return [a.get('btn') + ('+' if a.get('down') else '-') for a in r['acts'] if a.get('kind') == 'bar']


# ---------------------------------------------------------------- (1) the texts (a classic warrior: Battle 1, Defensive 2)
W = world(pre=FACE)
check(clean(W) == {}, "the world loads (a warrior in Defensive Stance, a living enemy targeted), strict, clean", clean(W))
check(hdr(W, "wc-sa-17") == lines_for("stance:1"), "(1) Charge (table: Battle Stance): the lines under [stance:1]", hdr(W, "wc-sa-17"))
check(hdr(W, "wc-sa-20") == lines_for("stance:2"), "(1) Revenge (its tooltip: Requires Defensive Stance): under [stance:2]", hdr(W, "wc-sa-20"))
check(hdr(W, "wc-sa-18") == lines_for(""), "(1) Heroic Strike (no stance): the lines as before", hdr(W, "wc-sa-18"))
check(hdr(W, "wc-sa-13") is None, "(1) Intercept (Berserker Stance only, not learned): no start-attack lines at all", hdr(W, "wc-sa-13"))
n = int(W.eval('TIPREADS'))
W.execute('fire("ACTIONBAR_SLOT_CHANGED", 18); advance(1)')
settle(W)
check(int(W.eval('TIPREADS')) == n, "(1) a tooltip is read once per spell (kept), not at every build", (n, W.eval('TIPREADS')))

# ---------------------------------------------------------------- (2) LT + X (Charge) in Defensive Stance: nothing starts
r = press(W, "PAD3", lt=True)
got = ran(r, 2)
check(not any(l.startswith('/startattack') or l.startswith('/target') or 'WowCompanionFaceRearm' in l for l in got),
      "(2) Charge in Defensive Stance: no /startattack, no soft target, no re-arm click runs", (got, r['acts']))
check(bar(r) == ["GPLeft5+", "GPLeft5-"], "(2) the press is the game's own button (the game refuses Charge itself)", bar(r))
r = press(W, "PAD4", lt=True)
check("/startattack [harm,nodead]" in ran(r, 2), "(2) Heroic Strike in Defensive Stance: its start attack runs as before", ran(r, 2))
W.execute('FORM = 1; fire("UPDATE_SHAPESHIFT_FORM"); advance(1)')
settle(W)
r = press(W, "PAD3", lt=True)
check("/startattack [stance:1,harm,nodead]" in ran(r, 1), "(2) Charge in Battle Stance: the start attack runs", (ran(r, 1), r['acts']))

# ---------------------------------------------------------------- (3) X's fight spell (Charge) carries the condition too
fm = W.eval('WowCompanionCombatFace5.a["wc-fight-macro"]')
check(fm == lines_for("stance:1") + "/cast Charge", "(3) X's In combat Charge: the lines under [stance:1], then the cast", fm)

# ---------------------------------------------------------------- (4) another client language: the tooltip's own words
DE = dict(battle="Kampfhaltung", def_="Verteidigungshaltung", bers="Berserkerhaltung", fmt="Benoetigt %s", revreq="Benoetigt Verteidigungshaltung")
G = world(lang=DE)
check(hdr(G, "wc-sa-20") == lines_for("stance:2"), "(4) German tooltip and form names: Revenge under [stance:2]", hdr(G, "wc-sa-20"))
check(hdr(G, "wc-sa-17") == lines_for("stance:1"), "(4) and Charge (the table, by the forms' ids) under [stance:1]", hdr(G, "wc-sa-17"))
check(clean(G) == {}, "(4) clean", clean(G))

# ---------------------------------------------------------------- (4b) a weapon's "Requires" line before the stance's (the review)
M = world(pre='TIPS[78] = { "Heroic Strike", "Requires Melee Weapon", "Requires Battle Stance" }\n')
check(hdr(M, "wc-sa-18") == lines_for("stance:1"),
      "(4b) Heroic Strike's tooltip says \"Requires Melee Weapon\" first, then \"Requires Battle Stance\": under [stance:1] (every line read)",
      hdr(M, "wc-sa-18"))
check(clean(M) == {}, "(4b) clean", clean(M))

# ---------------------------------------------------------------- (5) not the classic stances / no forms: as before
O = world(forms="{ 386164, 386208 }", lang=dict(EN, revreq="Instantly counterattack."))
check(hdr(O, "wc-sa-17") == lines_for("") and hdr(O, "wc-sa-20") == lines_for(""),
      "(5) another game's stances (other ids, no Requires line): the lines as before", (hdr(O, "wc-sa-17"), hdr(O, "wc-sa-20")))
N = world(forms="{}")
check(hdr(N, "wc-sa-17") == lines_for("") and hdr(N, "wc-sa-13") == lines_for(""), "(5) no forms read at all: the lines as before",
      (hdr(N, "wc-sa-17"), hdr(N, "wc-sa-13")))

# ---------------------------------------------------------------- (6) clean: no spied call, no snippet error, nothing in the lockdown
W.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')
r = press(W, "PAD3")
check("/cast Charge" in [a.get('line') for a in r['acts'] if a.get('kind') == 'macroline'], "(6) in a fight X casts Charge", r['acts'])
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
for L in (W, G, O, N):
    check(clean(L) == {}, "(6) no lockdown breach, no spied call (no macro / binding / CVar written), no snippet error", clean(L))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

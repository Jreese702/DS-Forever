"""THE IN MELEE ROW'S SWAP, IN COMBAT ONLY (PadMap m240, OV.ms), off-device: the REAL add-on files under tools/wowstub.py's game with
STRICT laid over it (the lockdown, the press model, the restricted snippets), the router's presses as tools/test_button_modes.py makes
them.

    python -B tools/test_melee_set.py

The user, 2026-12-13: "Wow controller forever addon managed to figure out melee vs ranged keybinds" -> "Plan our own version"; the one
exception to "add-ons write no CVars": "Allow it" (SoftTargetWithLocked, only through C_CVar.SetTempCVar, never saved, given back);
"Hunters first"; then "I want you to really think about how to integrate this for all classes and build it into our settings and
controller menus in an intuitive way"; two tabs were tried, then "No wrong this needs to be in combat ONLY" and "I actually think the way
that you originally had it makes so much more sense. The three buttons except we still need a settings button on the melee one". Plan:
C:/dsf-work/support/MELEE_SET_PLAN.md.

The stub's game for the soft enemy: SoftTargetWithLocked "2" with a living enemy targeted in front of you = that enemy is the soft enemy
(at any range); "0" = none; "1" (the game's own here) = none while a target is locked. SOFT_STUCK = a soft enemy that does not go.

Proves: (0) the version, the notes, the rule ([nocombat] 0), the only setting writes; (1) THE STORE: nothing set = nothing armed (A the
game's own, nothing written in a fight); putSwap / clearSwap / swapAt on the In combat tab only (Out of combat's, the default too,
refused "in combat only"; an Out of combat entry a test build left is never read), never on B, never in a fight, a bad spell refused; the
padmap's xc (never x) and xw / xcw; (2) OUT OF A FIGHT NOTHING SWAPS: the router holds A for the fight (the Jump) at any range, LT + A
its own bar button; Home's swap word off; nothing written; (3) A HUNTER IN A FIGHT: the In melee spell (Mongoose Bite), the ONE
temporary setting "2" / "0" as the read says, the press follows it, the swap word on; a target lost = the game's value back; the
fight's end = back, the word off; (4) /wcms off / on; the safeguard (a soft enemy that stays: stood down, said once); clearSwap; (5) A
WARRIOR (every class the same): the Jump out of a fight at any range, in a fight "0" at range, "2" in melee (Rend); an enemy behind you (no
soft enemy) = your normal bind, the safe side; (6) A MAGE (no melee spell): the 8-yard interact distance reads it, asked only of a living
enemy you can attack; the game blocking it = never asked again this session, the swap off (0) with an enemy targeted; (7) ON / OFF: Off
= nothing armed or written; an older app's At range = On (nothing stored); nil = On; refused in a fight; (9) THE IN MELEE ROW'S SKILL
ALERT (its gear's page: alertSet / alertStep side 3, refused without an In melee spell; the places' xm and its spell; the salert word;
the fight spells' states list the In melee spells); (10) THE MELEE HOLD (kept from the two tabs, no room offers it): In combat's only,
never B, never in a fight; in a fight held in melee = the Melee hold, at range = the place's hold; a place with only a Melee hold is kept
in melee (the holdmap) and acts on its key-down at range; its own settings (holdMode / holdModeStep with mel); side 4; (8) no trace: no
spied call, no SetTempCVar of any other setting, no snippet error, no blocked call.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

from wowstub import SRC, boot_world, docs, nsent

HERE = os.path.dirname(os.path.abspath(__file__))
BARS = re.search(r"\nPRE = r'''(.*?)'''", open(os.path.join(HERE, 'test_ltrt_stancebar.py'), encoding='utf-8').read(), re.S).group(1)
HC = open(os.path.join(HERE, 'test_hold_cast.py'), encoding='utf-8').read()
PADS = re.search(r"\nPADS = r'''(.*?)'''", HC, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", HC, re.S).group(1)

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# each class's book (slot order) and the spells it knows
BOOKS = {
    "HUNTER": [(2973, "Raptor Strike"), (2974, "Wing Clip"), (1495, "Mongoose Bite"), (3044, "Arcane Shot")],
    "WARRIOR": [(100, "Charge"), (2764, "Throw"), (772, "Rend"), (78, "Heroic Strike")],
    "MAGE": [(122, "Frost Nova"), (116, "Frostbolt")],
}

PRE = r'''
CLASS = "@@CLASS@@"
KNOWN = {}
BOOK = {}
for i, x in ipairs(@@BOOK@@) do BOOK[i] = x[1]; SPELLNAME[x[1]] = x[2]; KNOWN[x[1]] = true end
function IsPlayerSpell(id) return KNOWN[id] == true end
function IsSpellKnown(id) return KNOWN[id] == true end
CIDASK = {}                                      -- every CheckInteractDistance: "unit/foe" (the game's rule: a living enemy only)
function CheckInteractDistance(u, i)
    local x = UNITS[u]
    CIDASK[#CIDASK + 1] = u .. "/" .. tostring(x and x.foe and x.alive and true or false)
    return RANGE[u] == true
end
function UnitCanAttack(a, u) local x = UNITS[u]; return x ~= nil and x.foe == true end
CV = { SoftTargetWithLocked = "1" }
TEMP = {}                                        -- every SetTempCVar: "name=value"
SOFT_STUCK = false                               -- (the stub answers any unset global with a table)
SlashCmdList = {}                                -- (the stub world has none: /wcms must be a real handler here)
local function soft()
    local t = UNITS.target
    if SOFT_STUCK and UNITS.softenemy then return end
    if CV.SoftTargetWithLocked == "2" and t and t.foe and t.alive and not t.behind then UNITS.softenemy = t
    else UNITS.softenemy = nil end
end
SOFTNOW = soft
C_CVar = C_CVar or {}
C_CVar.GetCVar = function(k) return CV[k] end
C_CVar.SetTempCVar = function(k, v) TEMP[#TEMP + 1] = k .. "=" .. tostring(v); CV[k] = v; soft() end
-- THE GAME'S OPTION SYNTAX, whole (the stub's own reads one clause): clauses split by ";", each with any number of [..] groups (any group
-- true = the clause), "no" before a condition negates it ([nodead] = alive), @unit per group; the first clause that holds gives its
-- value; none = nil
local function trim(x) return (x:gsub("^%s+", ""):gsub("%s+$", "")) end
local function base(k, unit)
    local u = UNITS[unit]
    if k == "combat" then return COMBAT and true or false
    elseif k == "exists" then return u ~= nil
    elseif k == "dead" then return u ~= nil and not u.alive
    elseif k == "help" then return u ~= nil and not u.foe
    elseif k == "harm" then return u ~= nil and u.foe == true
    elseif k == "mounted" then return MOUNTED == true end
    return false
end
local function condOk(c)
    local unit, ok = "target", true
    for w in c:gmatch("[^,]+") do
        w = trim(w)
        if w:sub(1, 1) == "@" then unit = w:sub(2)
        elseif w == "nodead" then local u = UNITS[unit]; ok = ok and u ~= nil and u.alive == true
        elseif w:sub(1, 2) == "no" then ok = ok and not base(w:sub(3), unit)
        else ok = ok and base(w, unit) end
    end
    return ok
end
function SecureCmdOptionParse(s)
    for clause in (s .. ";"):gmatch("([^;]*);") do
        local rest, groups = trim(clause), {}
        while true do
            local g, r = rest:match("^%[(.-)%]%s*(.*)$")
            if not g then break end
            groups[#groups + 1] = g; rest = r
        end
        local hit = #groups == 0
        for _, g in ipairs(groups) do if condOk(g) then hit = true; break end end
        if hit then return trim(rest) end
    end
    return nil
end
PRINTS = {}
print = function(...) local t = {}; for i = 1, select("#", ...) do t[#t + 1] = tostring(select(i, ...)) end; PRINTS[#PRINTS + 1] = table.concat(t, " ") end
'''
PM = 'WowCompanion.padMap'


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def world(cls="HUNTER"):
    book = "{" + ", ".join('{ %d, "%s" }' % (i, n) for i, n in BOOKS[cls]) + "}"
    L, errs = boot_world(pre=BARS + PADS + PRE.replace("@@CLASS@@", cls).replace("@@BOOK@@", book))
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute(AFTER)
    L.execute('NOW = NOW + 2; tick(0.1); advance(0.6); driveStates()')
    return L


def press(L, key="PAD1", lt=False):
    """one tap of [key] (its down and up edges): macro lines, Forever's bar button edges, other actions"""
    out = []
    for down in (True, False):
        name, kind, acts, log = L.eval('EDGE')(key, down, lt, False)
        for a in (acts.values() if acts is not None else []):
            a = dict(a)
            if a.get('kind') == 'macroline':
                out.append(a.get('line'))
            elif a.get('kind') == 'bar':
                out.append(a.get('btn') + ('+' if a.get('down') else '-'))
            else:
                out.append(str(a.get('kind')) + ':' + str(a.get('spell')))
    L.execute('advance(0.1)')
    return out


def look(L):
    L.execute('advance(0.3); tick(0.05); tick(0.05); tick(0.05)')


def target(L, foe=True, alive=True, near=True, behind=False):
    L.execute('UNITS.target = { name = "Boar", foe = %s, alive = %s, behind = %s }; RANGE.target = %s; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()'
              % ('true' if foe else 'false', 'true' if alive else 'false', 'true' if behind else 'false', 'true' if near else 'false'))
    look(L)


def move(L, near):
    L.execute('RANGE.target = %s; SOFTNOW()' % ('true' if near else 'false'))
    look(L)


def fight(L, on=True):
    if on:
        L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(0.5)')
    else:
        L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates(); advance(1)')
    look(L)


def temp(L):
    return lst(L, 'TEMP')


def casts(r):
    return [x for x in r if x and x.startswith('/cast')]


def is_cast(r, spell):
    """the press ran the swap text: /cast <spell> its only cast, and never the button's own bar button"""
    return casts(r) == ['/cast ' + spell] and not any(x.startswith('GP') for x in r)


def put(L, page, st, pos, slot, tab="combat"):
    return L.eval('(%s.putSwap(%d, %d, %d, "spell", %d, "%s"))' % (PM, page, st, pos, slot, tab))


def answer(L, call):
    """every value [call] gives back (the refusal's reason too)"""
    t = L.eval('{ %s }' % call)
    return list(t.values()) if t is not None else []


def word(L, n0):
    """Home's swap words said since [n0]"""
    return docs(L, n0, 'swap')


JUMP = ['GPTop8+', 'GPTop8-']                    # A through the router: Forever's own button (the Jump)
LTA = ['GPLeft8+', 'GPLeft8-']                   # LT + A through the router: Forever's LT bar button
GAME = []                                        # a key the router does not hold: the game's own binding (nothing of ours)

# ---------------------------------------------------------------- (0) the version, the notes, the rule, the only writes
pm = SRC["padmap"]
check('local PV = "m240"' in pm and "m240 THE IN MELEE ROW, IN COMBAT ONLY" in pm and "m240 THE MELEE / RANGE SWAP" in pm,
      "0. PadMap m240 and its notes")
check("Plan our own version" in pm and "Allow it" in pm and "Hunters first" in pm and "integrate this for all classes" in pm
      and "No wrong this needs to be in combat ONLY" in pm and "we still need a settings button on the melee one" in pm
      and "it has no licence: every line here" in pm,
      "0. the notes quote the user's words (in combat only; the three rows, the In melee row's gear) and say the code is our own")
check('OV.ms.RULE = OV.ms.TARGET .. "[nocombat] 0; [@softenemy,exists] 1; 0"' in pm and "RULE_ON" not in pm and "RULE_OFF" not in pm,
      "0. one rule: no living enemy targeted = off; out of a fight off; in a fight the soft enemy")
CODE = "\n".join(ln.split("--")[0] for ln in pm.splitlines())          # the code alone (Lua comments dropped)
BLOCK = CODE.split("OV.ms = { EVERY")[1].split("SLASH_WCMELEESET1")[0]
check(CODE.count("SetTempCVar") == 4 and CODE.count("pcall(cv.SetTempCVar, OV.ms.CVAR, ") == 2
      and CODE.count('type(cv.SetTempCVar) ~= "function"') == 1 and CODE.count('type(cv.SetTempCVar) == "function"') == 1
      and 'CVAR = "SoftTargetWithLocked"' in CODE
      and not re.search(r"SetCVar|SaveBindings|SetBinding|CreateMacro|EditMacro|DeleteMacro|PlaceAction|PickupAction", BLOCK),
      "0. the add-on's only setting writes are SetTempCVar(OV.ms.CVAR) (the write and the give-back); never SetCVar, a binding or a macro")

# ---------------------------------------------------------------- (1) the store
W = world()
check(clean(W) == {}, "1. the world loads (a Hunter), strict, clean", clean(W))
target(W, near=True)
r0 = press(W)
check(r0 == GAME, "1. nothing set: A is the game's own (the router does not hold it)", r0)
fight(W)
move(W, False)
move(W, True)
check(temp(W) == [], "1. nothing set: a fight writes nothing", temp(W))
fight(W, False)
check(W.eval('(%s.swapWayNow())' % PM) == "near", "1. On to start (every class the same)")
check(put(W, 1, 1, 7, 1) is False, "1. never on B")
check(put(W, 1, 1, 8, 99) is False, "1. a bad spell refused")
a = answer(W, '%s.putSwap(1, 1, 8, "spell", 1, "normal")' % PM)
b = answer(W, '%s.putSwap(1, 1, 8, "spell", 1)' % PM)
check(a == [False, "in combat only"] and b == [False, "in combat only"],
      "1. the Out of combat tab's (and no tab): refused, \"in combat only\"", (a, b))
W.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
check(put(W, 1, 1, 8, 1) is False, "1. in a fight: refused")
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
check(put(W, 1, 1, 8, 3) is True, "1. the bare A's In melee spell (In combat): Mongoose Bite")
# an Out of combat entry a test build left behind (two tabs, before "in combat ONLY"): kept in the store, never read
W.execute('local t = select(2, next(WowCompanionSpellsDB.swapBy)); t.normal = {}; for k, v in pairs(t.combat) do t.normal[k] = v end')
check(put(W, 1, 2, 8, 2) is True, "1. LT + A's In melee spell: Wing Clip")
check(W.eval('%s.swapAt(1, 1, 8, "combat").n' % PM) == "Mongoose Bite" and W.eval('%s.swapAt(1, 1, 8, "normal")' % PM) is None
      and W.eval('%s.swapAt(1, 1, 8)' % PM) is None,
      "1. swapAt: In combat's; the Out of combat tab (the left entry too) has none")
n0 = nsent(W)
W.execute(PM + '.emit(true); advance(1)')
pmd = docs(W, n0, 'padmap')
d = (pmd[-1].get('m') or {}) if pmd else {}
fa = lta = None
for st in d.get('sets') or []:
    for sl in st.get('slots') or []:
        if st.get('set') == 1 and sl.get('pos') == 8:
            fa = sl
        if st.get('set') == 2 and sl.get('pos') == 8:
            lta = sl
check(fa is not None and 'x' not in fa and (fa.get('xc') or {}).get('id') == 1495
      and lta is not None and 'x' not in lta and (lta.get('xc') or {}).get('id') == 2974
      and d.get('xw') == "near" and d.get('xcw') == "near",
      "1. the padmap carries them (xc per place, never x; xw / xcw On)", (fa, lta, d.get('xw')))
W.execute('advance(1)')

# ---------------------------------------------------------------- (2) out of a fight nothing swaps
W.execute('UNITS.target = nil; fire("PLAYER_TARGET_CHANGED"); advance(0.3)')
check(press(W) == JUMP, "2. no target: the Jump (the router holds A for the fight)")
target(W, near=True)
r = press(W)
check(r == JUMP, "2. an enemy in melee range out of a fight: A is the Jump still (nothing swaps out of a fight)", r)
r = press(W, lt=True)
check(r == LTA, "2. ... LT + A its own bar button", r)
n1 = nsent(W)
W.execute('advance(6); tick(0.05); tick(0.05)')                  # (the stub's tickers run on tick only)
sw = word(W, n1)
check(len(sw) == 1 and sw[0].get('on') is False and sw[0].get('w') == "near",
      "2. Home's swap word out of a fight: off (said again while armed, once per 5 s)", sw)
move(W, False)
check(press(W) == JUMP and press(W, lt=True) == LTA, "2. at range: the same")
move(W, True)
target(W, foe=False, near=True)
check(press(W) == JUMP, "2. a friend beside you: the Jump")
target(W, foe=True, alive=False, near=True)
check(press(W) == JUMP, "2. a corpse beside you: the Jump")
check(temp(W) == [], "2. out of a fight nothing is written to any setting", temp(W))

# ---------------------------------------------------------------- (3) a Hunter in a fight
target(W, near=False)
n2 = nsent(W)
fight(W)
check(temp(W) == ["SoftTargetWithLocked=0"], "3. the fight starts at range: the temporary setting 0 at once", temp(W))
r = press(W)
check(not casts(r), "3. at range in the fight: A is not the swap", r)
move(W, True)
check(temp(W)[-1] == "SoftTargetWithLocked=2", "3. into melee: 2", temp(W))
sw = word(W, n2)
check(sw and sw[-1].get('on') is True, "3. Home's swap word: on (in a fight, in melee)", sw)
r = press(W)
check(is_cast(r, "Mongoose Bite"), "3. in melee in the fight: A = its In melee spell (Mongoose Bite)", r)
check(is_cast(press(W, lt=True), "Wing Clip"), "3. LT + A in melee in the fight: Wing Clip")
move(W, False)
check(temp(W)[-1] == "SoftTargetWithLocked=0" and not casts(press(W)), "3. back out: 0, A not the swap", temp(W))
move(W, True)
W.execute('UNITS.target = nil; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(W)
check(temp(W)[-1] == "SoftTargetWithLocked=1", "3. the target lost in the fight: the game's own value back", temp(W))
target(W, near=True)
check(temp(W)[-2:] == ["SoftTargetWithLocked=0", "SoftTargetWithLocked=2"], "3. a new target: 0 at once, 2 once its read holds", temp(W))
n3 = nsent(W)
fight(W, False)
check(temp(W)[-1] == "SoftTargetWithLocked=1" and W.eval('CV.SoftTargetWithLocked') == "1", "3. the fight's end: the game's own value back",
      temp(W))
sw = word(W, n3)
check(sw and sw[-1].get('on') is False, "3. the fight's end: Home's swap word off", sw)
check(all(t.startswith("SoftTargetWithLocked=") for t in temp(W)), "3. no other setting was ever written", temp(W))
check(press(W) == JUMP, "3. after the fight, in melee: the Jump again")

# ---------------------------------------------------------------- (4) /wcms off / on, the safeguard
W.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
check(press(W) == GAME, "4. /wcms off: A the game's own again")
W.execute('SlashCmdList.WCMELEESET("on")')
look(W)
check(press(W) == JUMP, "4. /wcms on: the router holds A again (the Jump out of a fight)")
fight(W)
check(temp(W)[-1] == "SoftTargetWithLocked=2", "4. a fight started in melee: 2 at once (the read out of the fight carried in)", temp(W))
check(is_cast(press(W), "Mongoose Bite"), "4. ... and A its In melee spell at once")
n = len(temp(W))
W.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
check(len(temp(W)) > n and temp(W)[-1] == "SoftTargetWithLocked=1", "4. /wcms off in a fight: the game's value given back at once", temp(W))
fight(W, False)
W.execute('SlashCmdList.WCMELEESET("on")')
look(W)
fight(W)
move(W, True)
W.execute('SOFT_STUCK = true')
for _ in range(3):
    move(W, False)
    W.execute('advance(0.5)')
    move(W, True)
    W.execute('advance(0.3)')
W.execute('SOFT_STUCK = false; SOFTNOW(); advance(0.3)')
pr = lst(W, 'PRINTS')
check(any("stood down" in p for p in pr), "4. a soft enemy that stayed three times: the swap stands down, said in chat", pr)
check(sum("stood down" in p for p in pr) == 1, "4. said once")
check(temp(W)[-1] == "SoftTargetWithLocked=1", "4. stood down: the game's value back", temp(W))
check(not casts(press(W)), "4. stood down: A is your normal bind in melee")
fight(W, False)
check(press(W) == GAME, "4. still down after the fight (until /wcms on): A the game's own")
W.execute('SlashCmdList.WCMELEESET("on")')
look(W)
check(press(W) == JUMP, "4. /wcms on: armed again")
fight(W)
check(is_cast(press(W), "Mongoose Bite"), "4. ... in a fight in melee: the swap again")
fight(W, False)
check(W.eval('(%s.clearSwap(1, 1, 8))' % PM) is False and W.eval('(%s.clearSwap(1, 1, 8, "combat"))' % PM) is True,
      "4. clearSwap: In combat's (no tab: nothing to clear)")
fight(W)
check(not casts(press(W)), "4. ... A in melee in a fight: no swap now", press(W))
check(is_cast(press(W, lt=True), "Wing Clip"), "4. ... LT + A's own swap stays")
fight(W, False)

# ---------------------------------------------------------------- (7) On / Off (a Hunter)
check(W.eval('(%s.swapWay("off"))' % PM) is True, "7. Off: taken")
look(W)
check(press(W, lt=True) == GAME, "7. Off: LT + A the game's own again", press(W, lt=True))
n = len(temp(W))
fight(W)
move(W, False)
move(W, True)
check(len(temp(W)) == n, "7. Off: a fight writes nothing", temp(W)[n:])
check(not casts(press(W, lt=True)), "7. Off: LT + A in melee in a fight is not the swap")
fight(W, False)
check(W.eval('(%s.swapWay("far"))' % PM) is True and W.eval('(%s.swapWayNow())' % PM) == "near"
      and W.eval('WowCompanionSpellsDB.swapWay == nil or next(WowCompanionSpellsDB.swapWay) == nil') is True,
      "7. an older app's At range: On (nothing stored; every class the same way round)")
look(W)
check(press(W, lt=True) == LTA, "7. On, out of a fight: LT + A its own bar button (held for the fight)", press(W, lt=True))
fight(W)
check(is_cast(press(W, lt=True), "Wing Clip"), "7. On, in a fight in melee: LT + A = its In melee spell again", press(W, lt=True))
move(W, False)
check(not casts(press(W, lt=True)), "7. ... at range: not the swap", press(W, lt=True))
fight(W, False)
check(W.eval('(%s.swapWay("off"))' % PM) is True and W.eval('(%s.swapWay(nil))' % PM) is True and W.eval('(%s.swapWayNow())' % PM) == "near"
      and W.eval('WowCompanionSpellsDB.swapWay == nil or next(WowCompanionSpellsDB.swapWay) == nil') is True,
      "7. nil: On again, nothing stored")
W.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
check(W.eval('(%s.swapWay("off"))' % PM) is False, "7. in a fight: refused")
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
check(clean(W) == {}, "8. no trace in the Hunter's world: no spied call, no snippet error, no blocked call", clean(W))

# ---------------------------------------------------------------- (5) a Warrior (every class the same)
S = world("WARRIOR")
check(S.eval('(%s.swapWayNow())' % PM) == "near", "5. a Warrior: On, the same In melee row as every class")
check(put(S, 1, 1, 8, 3) is True and put(S, 1, 1, 8, 4, "normal") is False,
      "5. the bare A's In melee spell: Rend (In combat); Out of combat's refused")
S.execute('advance(1)')
target(S, near=False)
check(press(S) == JUMP, "5. out of a fight at range: A = the Jump", press(S))
move(S, True)
check(press(S) == JUMP, "5. out of a fight in melee: the Jump too (nothing swaps out of a fight)", press(S))
check(temp(S) == [], "5. out of a fight: nothing written", temp(S))
move(S, False)
fight(S)
check(temp(S)[-1] == "SoftTargetWithLocked=0" and not casts(press(S)), "5. a fight at range: 0, A not the swap", temp(S))
move(S, True)
check(temp(S)[-1] == "SoftTargetWithLocked=2" and is_cast(press(S), "Rend"), "5. in melee in the fight: 2, A = Rend", temp(S))
S.execute('UNITS.target.behind = true; SOFTNOW()')
look(S)
check(not casts(press(S)), "5. in melee with the enemy behind you (no soft enemy): A is your normal bind - the safe side", temp(S))
fight(S, False)
check(temp(S)[-1] == "SoftTargetWithLocked=1", "5. the fight's end: the game's value back", temp(S))
check(clean(S) == {}, "8. no trace in the Warrior's world", clean(S))

# ---------------------------------------------------------------- (6) a Mage (no melee spell: the interact distance)
M = world("MAGE")
check(M.eval('(%s.swapWayNow())' % PM) == "near", "6. a Mage: On")
check(put(M, 1, 1, 8, 1) is True, "6. the bare A's In melee spell: Frost Nova")
M.execute('advance(1)')
target(M, near=False)
fight(M)
check(temp(M)[-1] == "SoftTargetWithLocked=0", "6. a fight, the enemy at range: 0", temp(M))
move(M, True)
check(temp(M)[-1] == "SoftTargetWithLocked=2" and is_cast(press(M), "Frost Nova"),
      "6. the enemy within the interact distance: 2, A = Frost Nova", temp(M))
asks = lst(M, 'CIDASK')
check(asks and all(a == "target/true" for a in asks), "6. the interact distance asked only of a living enemy", asks)
M.execute('CIDASK = {}')
target(M, foe=False, near=True)
target(M, foe=True, alive=False, near=True)
check(lst(M, 'CIDASK') == [], "6. a friend, a corpse: never asked", lst(M, 'CIDASK'))
target(M, near=True)
M.execute('fire("ADDON_ACTION_BLOCKED", "WowCompanionSpells", "CheckInteractDistance()"); CIDASK = {}')
move(M, False)
move(M, True)
check(lst(M, 'CIDASK') == [] and temp(M)[-1] == "SoftTargetWithLocked=0" and not casts(press(M)),
      "6. the game blocked it once: never asked again, the swap off (0) with an enemy targeted", (lst(M, 'CIDASK'), temp(M)))
fight(M, False)
check(clean(M) == {}, "8. no trace in the Mage's world", clean(M))


# ---------------------------------------------------------------- (9) THE IN MELEE ROW'S SKILL ALERT (its gear's page)
def held(L, looks, lt=True):
    """LT + A pressed, held [looks] looks of the game's clock, let go: the release's macro lines (the down's too) and bar buttons"""
    out = []
    for down in (True, False):
        name, kind, acts, log = L.eval('EDGE')("PAD1", down, lt, False)
        for x in (acts.values() if acts is not None else []):
            x = dict(x)
            if x.get('kind') == 'macroline':
                out.append(x.get('line'))
            elif x.get('kind') == 'bar':
                out.append(x.get('btn') + ('+' if x.get('down') else '-'))
        if down and looks:
            L.eval('LOOK')(looks)
    L.execute('advance(0.1)')
    return out


def last(L, typ, n0=0):
    d = docs(L, n0, typ)
    return d[-1] if d else {}


A = world()
check(A.eval('(%s.alertSet(1, 2, 8, 3, 1))' % PM) is False, "9. the In melee alert: refused without an In melee spell")
check(put(A, 1, 2, 8, 3) is True and A.eval('(%s.alertSet(1, 2, 8, 3, 1))' % PM) is True,
      "9. LT + A's In melee spell Mongoose Bite: its alert on (side 3)")
check(A.eval('(%s.alertStep(1, 2, 8, 3, "acol", 1, false))' % PM) is True, "9. its colour stepped (the page's Right)")
pl = A.eval('%s.alertPlaces()[28]' % PM)
check(pl is not None and pl['xm'] is not None and pl['xm']['c'] == 2 and pl['idx'] == 1495 and pl['m'] is None and pl['xa'] is None,
      "9. the places: LT + A's In melee look (its own colour) and its spell; the press's own none", dict(pl) if pl else None)
A.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')
sa = last(A, 'salert')
p28 = [p for p in (sa.get('pl') or []) if p.get('s') == 2 and p.get('p') == 8]
check(p28 and p28[0].get('idx') == 1495 and p28[0].get('xm'), "9. the salert word carries it (idx, xm)", p28)
check(A.eval('(%s.alertSet(1, 2, 8, 3, 0))' % PM) is False, "9. in a fight: refused")
A.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
fs = A.eval('WowCompanion.padMapFightSpells and WowCompanion.padMapFightSpells()')
ids = set()
if fs is not None:
    for v in fs.values():
        try:
            ids.add(int(v))
        except Exception:
            try:
                ids.add(int(v['id']))
            except Exception:
                pass
check(1495 in ids, "9. the fight spells' states list the In melee spells (Home's swapped faces)", sorted(ids))
check(A.eval('(%s.alertSet(1, 2, 8, 3, 0))' % PM) is True and A.eval('%s.alertPlaces()[28]' % PM) is None,
      "9. off: the place's looks gone")
check(clean(A) == {}, "8. no trace in the alert's world", clean(A))

# ---------------------------------------------------------------- (10) THE MELEE HOLD (kept from the two tabs; no room offers it)
H = world()
check(H.eval('(%s.putSwapHold(1, 1, 7, "spell", 2, "combat"))' % PM) is False, "10. a Melee hold: never on B")
check(answer(H, '%s.putSwapHold(1, 2, 8, "spell", 2, "normal")' % PM) == [False, "in combat only"],
      "10. the Out of combat tab's: refused, \"in combat only\"")
H.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
check(H.eval('(%s.putSwapHold(1, 2, 8, "spell", 2, "combat"))' % PM) is False, "10. never in a fight")
H.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1)')
check(H.eval('(%s.putHold(1, 2, 8, "spell", 4, "combat"))' % PM) is True and put(H, 1, 2, 8, 1) is True
      and H.eval('(%s.putSwapHold(1, 2, 8, "spell", 2, "combat"))' % PM) is True,
      "10. LT + A In combat: its hold Arcane Shot; its In melee spell Raptor Strike and a Melee hold Wing Clip")
check(H.eval('%s.swapHoldAt(1, 2, 8, "combat").n' % PM) == "Wing Clip" and H.eval('%s.holdAt(1, 2, 8, "combat").n' % PM) == "Arcane Shot",
      "10. swapHoldAt / holdAt: each its own")
target(H, near=True)
fight(H)
r = held(H, 0)
check(casts(r) == ['/cast Raptor Strike'], "10. in a fight in melee, LT + A tapped: the In melee spell (Raptor Strike)", r)
r = held(H, 3)
check(casts(r)[-1:] == ['/cast Wing Clip'], "10. ... held: the Melee hold (Wing Clip)", r)
move(H, False)
r = held(H, 3)
check(casts(r)[-1:] == ['/cast Arcane Shot'], "10. at range, held: the place's hold (Arcane Shot)", r)
fight(H, False)
check(H.eval('(%s.clearSwapHold(1, 2, 8, "combat"))' % PM) is True and H.eval('(%s.swapHoldAt(1, 2, 8, "combat"))' % PM) is None,
      "10. clearSwapHold: the Melee hold gone")
# a place with ONLY a Melee hold: kept in melee, as before at range
check(H.eval('(%s.clearHold(1, 2, 8, "combat"))' % PM) is True and H.eval('(%s.putSwapHold(1, 2, 8, "spell", 2, "combat"))' % PM) is True,
      "10. LT + A: no hold of its own, the Melee hold Wing Clip")
move(H, True)
fight(H)
n0 = nsent(H)
H.execute('WowCompanion.padMapHold().tick(true); advance(0.5)')
hm = last(H, 'holdmap', n0) or last(H, 'holdmap')
check('8' in str(hm.get('b') or ''), "10. in a fight in melee: the holdmap keeps LT + A (its Melee hold)", hm)
r = held(H, 3)
check(casts(r)[-1:] == ['/cast Wing Clip'], "10. ... held: Wing Clip", r)
r = held(H, 0)
check(casts(r) == ['/cast Raptor Strike'], "10. ... tapped: Raptor Strike (the press at the release)", r)
move(H, False)
n0 = nsent(H)
H.execute('WowCompanion.padMapHold().tick(true); advance(0.5)')
hm = last(H, 'holdmap', n0) or last(H, 'holdmap')
check('8' not in str(hm.get('b') or ''), "10. at range: the holdmap leaves it out (no hold there at range)", hm)
fight(H, False)
# its own settings
check(H.eval('(%s.holdMode(1, 2, 8, "combat", 4, true))' % PM) is True and H.eval('%s.swapHoldAt(1, 2, 8, "combat").dt' % PM) is True,
      "10. holdMode with mel: the Melee hold's own setting (Double tap)")
check(H.eval('(%s.putHold(1, 2, 8, "spell", 4, "combat"))' % PM) is True and H.eval('%s.holdAt(1, 2, 8, "combat").dt' % PM) is None
      and H.eval('(%s.holdModeStep(1, 2, 8, "combat", 3, 1, true))' % PM) is True
      and H.eval('%s.swapHoldAt(1, 2, 8, "combat").dw' % PM) is not None and H.eval('%s.holdAt(1, 2, 8, "combat").dw' % PM) is None,
      "10. holdModeStep with mel: the Melee hold's window, the place's hold untouched")
check(H.eval('(%s.putSwapHold(1, 2, 8, "spell", 3, "combat"))' % PM) is True and H.eval('%s.swapHoldAt(1, 2, 8, "combat").dt' % PM) is True,
      "10. a new Melee hold keeps the old one's settings")
check(H.eval('(%s.alertStep(1, 2, 8, 4, "acol", 1, false))' % PM) is True and H.eval('%s.alertPlaces()[28]' % PM)['xa'] is not None,
      "10. side 4: the Melee hold's alert (a step on an alert that is off turns it on)")
check(clean(H) == {}, "8. no trace in the Melee hold's world", clean(H))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

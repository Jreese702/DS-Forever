"""THE IN MELEE ROW'S SWAP, IN COMBAT ONLY (PadMap m240, its review m241, OV.ms), off-device: the REAL add-on files under tools/wowstub.py's game with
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
m241: STANCE / NEEDS = the stance or form now and each spell's (another stance's spell: not usable, its range read "out of range"
anywhere); POWER = only short of rage / energy / mana; NORANGE = a range read that answers nothing; TEMPFAIL = SetTempCVar refused;
CIDBLOCK = the interact distance refused in a fight (said during the call, named "UNKNOWN()"); MATCHLOCKED = the game's
SoftTargetMatchLocked (its own "1" makes the locked target the soft enemy too).

Proves: (0) the version, the notes, the rule ([nocombat] 0), the only setting writes; (1) THE STORE: nothing set = nothing armed (A the
game's own, nothing written in a fight); putSwap / clearSwap / swapAt on the In combat tab only (Out of combat's, the default too,
refused "in combat only"; an Out of combat entry a test build left is never read), never on B, never in a fight, a bad spell refused; the
padmap's xc (never x) and xw / xcw; (2) OUT OF A FIGHT NOTHING SWAPS: the router holds A for the fight (the Jump) at any range, LT + A
its own bar button; Home's swap word off; nothing written; (3) A HUNTER IN A FIGHT: the In melee spell (Mongoose Bite), the ONE
temporary setting "2" / "0" as the read says, the press follows it, the swap word on; a target lost = the game's value back; the
fight's end = back, the word off; (4) /wcms off / on (m241: in a fight "0" held to its end); the safeguard (a soft enemy that stays:
stood down, said once; in a fight "0" held, the player's value back at its end); clearSwap; (5) A
WARRIOR (every class the same): the Jump out of a fight at any range, in a fight "0" at range, "2" in melee (Rend); an enemy behind you (no
soft enemy) = your normal bind, the safe side; (6) A MAGE (no melee spell): the 8-yard interact distance reads it, asked only of a living
enemy you can attack; the game blocking OUR call (m241: said while we ask) = never asked again this session, the swap off (0) with an
enemy targeted; a block said outside our call is not ours; (7) ON / OFF: Off
= nothing armed or written; an older app's At range = On (nothing stored); nil = On; refused in a fight; (9) THE IN MELEE ROW'S SKILL
ALERT (its gear's page: alertSet / alertStep side 3, refused without an In melee spell; the places' xm and its spell; the salert word;
the fight spells' states list the In melee spells); (10) THE MELEE HOLD, m241 INERT: a put refused "unused"; the two-tabs build's
saved ones read nowhere (nothing armed, no router text, the place's own hold when held, not in the holdmap or the fight spells, its
settings and its alert none) and kept as saved; (11) m241 THE READ BY STANCE / FORM: a Berserker warrior's Rend never asked (melee by
Hamstring), short of rage still counted, Sunder Armor first; a Bear's Bash (Claw never), a caster-form Druid by the interact distance, a
spell answering nothing too; (12) m241 /wcms off IN A FIGHT: "0" held over the player's own 2 to the fight's end, a chain pull inside
the rule's last moment held too; kept on every look (the 1667 review): the game's own 1 put back after it written over, a friend that
turned hostile with no target change too; /wcms on in the same fight reads afresh (the swap at the next steady read); (13) m241 COMBAT CONTROLS OFF: nothing armed, /wcms says so, armed again at once when on;
(14) m241 A GIVE-BACK THE GAME REFUSED: kept, tried again a second later out of the fight and when leaving the world, our leftover never
taken for the player's; (15) m241 THE PRESS THAT RE-ARMS AFTER B (X, LT + A) is never the swap; (16) m241 FORBIDDEN known the same way;
(17) m241 THE HELD VALUE MOVED (the 1667 review): the game's own 1 put back (a mouse / pad switch) written over at the next look and
never counted (0.2 s apart at least; a refused write tried again a second later, not every look); something else's value written over
once a second at most, three of those = down for that fight (said once; /wcms: "off for this fight; on again after it"), its "0"
written over whatever the game shows and kept (the game's 1 too), the next fight armed again; with SoftTargetMatchLocked at range never
the swap; (18) m241 THE 1667 SECOND REVIEW: quiet with no living enemy targeted (a friend, a corpse, the target dead) ours given back at
once, never a 0 written there (the game's own 1 left), 0 again for the next living enemy; the game's own 1 put back on every look (a
machine's pace): written over 12 times, then down for that fight (said once) and no write over it again that fight, a hand's switches
0.4 s apart never; a fight's own write the game refused tried again a second later (a value put back meanwhile written over with the
read's value, never our old one; the fight's first write too), three in a row = stood down (errors); the original read out of the fight
(another add-on's write at the pull never given back as the player's own); a pull's third refused write: "0" held at once, the fight's
line; (19) m241 THE 1667 THIRD REVIEW: another add-on's value at a machine's pace, quiet (/wcms off) or driving: written over three
times in the fight at most (counted in every mode), then never again that fight (no endless war), the chat and /wcms saying a press may
still swap until it ends (the game's own value's stop too), the next fight fresh; a chain pull inside the 0.3 s after an off / a
stand-down keeps the swap texts with the rule, so /wcms on in that fight swaps; a give-back refused when leaving the world tried once
more at once; (20) m241 THE 1667 FOURTH REVIEW: our own value left by refused writes (/wcms off in melee, five refused) written again a
second apart, never counted as another writer's move (0 once accepted, A at range not the swap, /wcms "off" with no "something else"),
a refused give-back's leftover 2 under a friend turned hostile the same; one move by another writer plus refused rewrites one move
(driving: never stood down for the fight; quiet: the errors stand-down, the look not stopped); a stand-down inside a look ends it (no 2
written, Home never told on); the player's own 2 with nothing of ours recorded never counted (a friend turned hostile four times: 0 each
time); (8) no trace: no spied call, no SetTempCVar of any other setting, no snippet error, no blocked call.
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
    "HUNTER": [(2973, "Raptor Strike"), (2974, "Wing Clip"), (1495, "Mongoose Bite"), (3044, "Arcane Shot"), (75, "Auto Shot")],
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
CIDBLOCK = false                                 -- m241: "BLOCKED" / "FORBIDDEN" = in a fight the game refuses the call and says so
                                                 -- DURING it, the call named "UNKNOWN()" (a pcall'd closure's, on this client)
function CheckInteractDistance(u, i)
    local x = UNITS[u]
    CIDASK[#CIDASK + 1] = u .. "/" .. tostring(x and x.foe and x.alive and true or false)
    if CIDBLOCK and COMBAT then fire("ADDON_ACTION_" .. CIDBLOCK, "WowCompanionSpells", "UNKNOWN()"); return nil end
    if CIDNEAR ~= "range" then return CIDNEAR end    -- m243: the interact distance on its own (the hunter's dead zone)
    return RANGE[u] == true
end
function UnitCanAttack(a, u) local x = UNITS[u]; return x ~= nil and x.foe == true end
-- m241 THE STANCE / FORM NOW and each spell's rule: a spell of another stance is not usable there, and its range read answers "out of
-- range" wherever the target is (ControllerForever's in-game note); POWER = only short of rage / energy / mana (still usable for the
-- read); NORANGE = the range read answers nothing (nil); RANGEASK = every range read asked by name
STANCE = false                                   -- "battle" / "defensive" / "berserker" / "cat" / "bear"; false = none (caster form)
NEEDS, POWER, NORANGE, RANGEASK = {}, {}, {}, {}
SPELLRANGE, CIDNEAR = {}, "range"              -- m243: a spell's own range answer by name; the interact distance's own ("range" = RANGE)
local function sname(s) return type(s) == "number" and SPELLNAME[s] or s end
local function fits(n) local need = NEEDS[n]; return need == nil or (STANCE and need[STANCE] == true) or false end
C_Spell.IsSpellUsable = function(s)
    local n = sname(s)
    if n and not fits(n) then return false, false end
    if n and POWER[n] then return false, true end
    return true, false
end
C_Spell.IsSpellInRange = function(s, u)
    local n = sname(s)
    if type(s) == "string" then RANGEASK[#RANGEASK + 1] = s end      -- (by name: OV.ms.read's; the bars ask by id)
    if n and not fits(n) then return false end
    if n and NORANGE[n] then return nil end
    if n and SPELLRANGE[n] ~= nil then return SPELLRANGE[n] end    -- m243: one spell's own answer (a shot too close)
    return RANGE[u]
end
CV = { SoftTargetWithLocked = "1" }
TEMP = {}                                        -- every SetTempCVar: "name=value"
TEMPFAIL, TEMPNO = 0, {}                         -- m241: the next TEMPFAIL SetTempCVar calls refused (an error), each kept in TEMPNO
SOFT_STUCK = false                               -- (the stub answers any unset global with a table)
MATCHLOCKED = false                              -- m241: the game's SoftTargetMatchLocked - its own "1" makes the locked target the
                                                 -- soft enemy too, at any range (the 1666 review's case)
SlashCmdList = {}                                -- (the stub world has none: /wcms must be a real handler here)
local function soft()
    local t = UNITS.target
    if SOFT_STUCK and UNITS.softenemy then return end
    local v = CV.SoftTargetWithLocked
    if (v == "2" or (MATCHLOCKED and v == "1")) and t and t.foe and t.alive and not t.behind then UNITS.softenemy = t
    else UNITS.softenemy = nil end
end
SOFTNOW = soft
C_CVar = C_CVar or {}
C_CVar.GetCVar = function(k) return CV[k] end
C_CVar.SetTempCVar = function(k, v)
    if TEMPFAIL > 0 then TEMPFAIL = TEMPFAIL - 1; TEMPNO[#TEMPNO + 1] = k .. "=" .. tostring(v); error("refused") end
    TEMP[#TEMP + 1] = k .. "=" .. tostring(v); CV[k] = v; soft()
end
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


def world(cls="HUNTER", spells=None):
    """the class's world; [spells] = its book instead of BOOKS[cls] (m241: a Fury warrior, a Druid)"""
    book = "{" + ", ".join('{ %d, "%s" }' % (i, n) for i, n in (spells or BOOKS[cls])) + "}"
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
check('local PV = "m243"' in pm and "m243 THE IN MELEE LEFTOVERS" in pm and "m241 THE IN MELEE ROW'S REVIEW" in pm and "m240 THE IN MELEE ROW, IN COMBAT ONLY" in pm
      and "m240 THE MELEE / RANGE SWAP" in pm, "0. PadMap m243 (m240's and m241's notes kept)")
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
check("WARRIOR = { 7386, 772, 1715, 7384, 6552, 72, 5308 }" in CODE and "if OV.ms.usable(n) then" in BLOCK
      and "if r == false or r == 0 then return false end" not in BLOCK,
      "0. (m241) the reads: Sunder Armor (any stance) first; only the spells the stance / form can use count; no first-answer return")
check(re.search(r'local xsw = \(self:GetAttribute\("wc-state"\) == "fight" or self:GetAttribute\("wc-pre"\)\) and not '
                r'self:GetAttribute\("wc-given"\)\s*\n\s*and not rearmed\n', CODE) is not None,
      "0. (m241) the snippet's swap switch: never on the press that re-arms after B's give-back (as the fight path's)")
check('find("CheckInteractDistance"' not in CODE and "OV.ms.probing = true" in BLOCK and '"ADDON_ACTION_FORBIDDEN"' in BLOCK,
      "0. (m241) the interact distance's block: a flag around our own call (BLOCKED / FORBIDDEN), never the call's name")
check("OV.ms.armed = (OV.ms.live() and combatOn() and OV.ms.any()) or nil" in BLOCK and "function OV.ms.hdb() return {} end" in BLOCK,
      "0. (m241) armed only with Combat controls on; the Melee holds' store read nowhere")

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
check(temp(W)[n:] == ["SoftTargetWithLocked=0"],
      "4. /wcms off in a fight (2 held, in melee): 0 HELD, never the player's own value while the header still holds the rule (m241)",
      temp(W)[n:])
check(lst(W, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"], "4. ... said: off (off NOW: the quiet 0, m241)",
      lst(W, 'PRINTS')[-1:])
move(W, False)
move(W, True)
check(temp(W)[n:] == ["SoftTargetWithLocked=0"] and not casts(press(W)),
      "4. ... out and back into melee: nothing else written in the fight (no 2), A not the swap", temp(W)[n:])
fight(W, False)
check(temp(W)[n:] == ["SoftTargetWithLocked=0", "SoftTargetWithLocked=1"], "4. ... the fight's end: the player's value back", temp(W)[n:])
W.execute('SlashCmdList.WCMELEESET("off")')
check(lst(W, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"], "4. /wcms off out of a fight: off (nothing waits)",
      lst(W, 'PRINTS')[-1:])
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
check(any("stood down (the soft enemy stayed); your normal binds come back after this fight. /wcms on to try again." in p for p in pr),
      "4. a soft enemy that stayed three times: the swap stands down, said in chat (in a fight: the normal binds come back after it)", pr)
check(sum("stood down" in p for p in pr) == 1, "4. said once")
check(temp(W)[-1] == "SoftTargetWithLocked=0", "4. stood down in the fight: 0 held while the rule is up, not given back there (m241)", temp(W))
check(not casts(press(W)), "4. stood down: A is your normal bind in melee")
fight(W, False)
check(temp(W)[-1] == "SoftTargetWithLocked=1", "4. ... the fight's end: the player's value back", temp(W))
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
# m241: the block is known by the flag around our own call (the game says it DURING the call, naming a pcall'd closure's "UNKNOWN()")
M.execute('fire("ADDON_ACTION_BLOCKED", "WowCompanionSpells", "CheckInteractDistance()"); CIDASK = {}')
move(M, False)
check(lst(M, 'CIDASK') != [] and temp(M)[-1] == "SoftTargetWithLocked=0",
      "6. a block said outside our own call (by name, not while we ask): not ours - still asked (m241)", (lst(M, 'CIDASK'), temp(M)))
move(M, True)
check(temp(M)[-1] == "SoftTargetWithLocked=2", "6. ... in reach again: 2", temp(M))
M.execute('CIDBLOCK = "BLOCKED"; CIDASK = {}')
look(M)
check(lst(M, 'CIDASK') == ["target/true"] and temp(M)[-1] == "SoftTargetWithLocked=0",
      "6. the game refused our call while we asked (named UNKNOWN()): asked once, the swap off (0) with an enemy targeted",
      (lst(M, 'CIDASK'), temp(M)))
M.execute('CIDBLOCK = false; CIDASK = {}')
move(M, False)
move(M, True)
check(lst(M, 'CIDASK') == [] and temp(M)[-1] == "SoftTargetWithLocked=0" and not casts(press(M)),
      "6. ... never asked again this session, even when the game would answer", (lst(M, 'CIDASK'), temp(M)))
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

# ---------------------------------------------------------------- (10) THE MELEE HOLD: m241 INERT (the two-tabs build's, kept as saved)
def fight_ids(L):
    fs = L.eval('WowCompanion.padMapFightSpells and WowCompanion.padMapFightSpells()')
    out = set()
    for v in (fs.values() if fs is not None else []):
        try:
            out.add(int(v))
        except Exception:
            try:
                out.add(int(v['id']))
            except Exception:
                pass
    return out


def holdmap(L):
    n0 = nsent(L)
    L.execute('WowCompanion.padMapHold().tick(true); advance(0.5)')
    return str((last(L, 'holdmap', n0) or last(L, 'holdmap')).get('b') or '')


H = world()
check(answer(H, '%s.putSwapHold(1, 2, 8, "spell", 2, "combat")' % PM) == [False, "unused"]
      and answer(H, '%s.putSwapHold(1, 1, 7, "spell", 2, "combat")' % PM) == [False, "unused"],
      "10. (m241) a Melee hold: refused \"unused\", nothing stored (B too)")
check(H.eval('(%s.putHold(1, 2, 8, "spell", 4, "combat"))' % PM) is True and put(H, 1, 2, 8, 2) is True and put(H, 1, 1, 8, 2) is True,
      "10. LT + A In combat: its hold Arcane Shot; Wing Clip on LT + A and the bare A (entries as the game's own)")
# the two-tabs test build's saved Melee holds as it stored them (swapBy[name-realm].hcombat[key], a hold's entry with its own Double tap),
# then the In melee spells cleared: only the saved Melee holds left
H.execute(r"""
local r; for _, x in pairs(WowCompanionSpellsDB.swapBy) do r = x end
r.hcombat = {}
for k, e in pairs(r.combat) do local c = {}; for a, b in pairs(e) do c[a] = b end; c.dt = true; r.hcombat[k] = c end
MELHOLD = r.hcombat
function MELN() local n = 0; for _ in pairs(MELHOLD) do n = n + 1 end; return n end
function MELATTR()
    local n = 0
    for k in pairs(rawget(_G, "WowCompanionFaceRouter").a) do if type(k) == "string" and k:match("^wc%-h[tf]x?c?m%-") then n = n + 1 end end
    return n
end
""")
check(H.eval('(%s.clearSwap(1, 2, 8, "combat"))' % PM) is True and H.eval('(%s.clearSwap(1, 1, 8, "combat"))' % PM) is True
      and H.eval('MELN()') == 2, "10. the In melee spells cleared: the two saved Melee holds left")
H.execute('advance(1)')
check(H.eval('%s.swapHoldAt(1, 2, 8, "combat")' % PM) is None and H.eval('%s.swapHoldAt(1, 1, 8, "combat")' % PM) is None,
      "10. (m241) swapHoldAt: none (read nowhere)")
check(H.eval('MELATTR()') == 0, "10. (m241) the router: no Melee hold text or setting (wc-htcm / wc-hfcm / their x)", H.eval('MELATTR()'))
check(answer(H, '%s.holdMode(1, 2, 8, "combat", 3, true)' % PM) == [False, "none"]
      and answer(H, '%s.holdModeStep(1, 2, 8, "combat", 2, 1, true)' % PM) == [False, "none"]
      and answer(H, '%s.alertSet(1, 2, 8, 4, 1)' % PM) == [False, "none"]
      and answer(H, '%s.alertStep(1, 2, 8, 4, "acol", 1, false)' % PM)[:1] == [False],
      "10. (m241) its own settings (holdMode / holdModeStep with mel) and its alert (side 4): none")
target(H, near=True)
fight(H)
check(temp(H) == [], "10. (m241) only Melee holds saved: nothing armed - nothing written in a fight in melee", temp(H))
r = held(H, 3)
check(casts(r)[-1:] == ['/cast Arcane Shot'], "10. (m241) ... LT + A held in melee: the place's own hold (Arcane Shot)", r)
check(2974 not in fight_ids(H), "10. (m241) ... the fight spells: no Melee hold (Wing Clip)", sorted(fight_ids(H)))
fight(H, False)
# with an In melee spell (the swap armed): the saved Melee holds still read nowhere
check(put(H, 1, 2, 8, 1) is True, "10. LT + A's In melee spell Raptor Strike (the swap armed)")
H.execute('advance(1)')
check(H.eval('MELATTR()') == 0, "10. (m241) ... the router: still no Melee hold text", H.eval('MELATTR()'))
fight(H)
check(temp(H)[-1:] == ["SoftTargetWithLocked=2"], "10. ... a fight in melee: 2", temp(H))
r = held(H, 0)
check(casts(r) == ['/cast Raptor Strike'], "10. ... LT + A tapped: the In melee spell (Raptor Strike)", r)
r = held(H, 3)
check(casts(r)[-1:] == ['/cast Arcane Shot'], "10. (m241) ... held: the place's own hold (Arcane Shot), never the saved Melee hold", r)
hm = holdmap(H)
check('lt:8' in hm and 'bare:8' not in hm,
      "10. (m241) ... the holdmap: LT + A (its own hold), never the bare A for its saved Melee hold", hm)
ids = fight_ids(H)
check(2973 in ids and 2974 not in ids, "10. (m241) ... the fight spells: the In melee spell, no Melee hold", sorted(ids))
fight(H, False)
check(answer(H, '%s.clearSwapHold(1, 2, 8, "combat")' % PM) == [False, "none"] and H.eval('MELN()') == 2
      and H.eval('MELHOLD.f8 ~= nil and MELHOLD.f8.dt == true') is True,
      "10. (m241) the saved Melee holds kept as saved (a clear finds none; nothing deleted)")
check(clean(H) == {}, "8. no trace in the Melee hold's world", clean(H))

# ---------------------------------------------------------------- (11) m241 THE READ BY STANCE / FORM
FURY = [(100, "Charge"), (772, "Rend"), (1715, "Hamstring"), (6552, "Pummel"), (78, "Heroic Strike")]
WAR_NEEDS = ('NEEDS = { ["Charge"] = { battle = true }, ["Rend"] = { battle = true, defensive = true }, '
             '["Hamstring"] = { battle = true, berserker = true }, ["Overpower"] = { battle = true }, ["Pummel"] = { berserker = true }, '
             '["Shield Bash"] = { battle = true, defensive = true }, ["Execute"] = { battle = true, berserker = true } }')
R = world("WARRIOR", FURY)
R.execute(WAR_NEEDS + '; STANCE = "berserker"')
check(put(R, 1, 1, 8, 5) is True, "11. a Berserker Stance warrior (Rend, Hamstring, Pummel known): the bare A's In melee spell Heroic Strike")
R.execute('advance(1)')
target(R, near=False)
fight(R)
check(temp(R) == ["SoftTargetWithLocked=0"], "11. a fight at range: 0", temp(R))
R.execute('RANGEASK = {}')
move(R, True)
asked = lst(R, 'RANGEASK')
check(temp(R)[-1] == "SoftTargetWithLocked=2" and is_cast(press(R), "Heroic Strike"),
      "11. (m241) in melee: 2, A = Heroic Strike (Rend - Battle / Defensive only - no longer says \"out of range\" there)", (temp(R), asked))
check(asked and set(asked) == {"Hamstring"}, "11. (m241) ... only a spell the stance can use is asked (Hamstring); Rend never", asked)
R.execute('RANGEASK = {}')
move(R, False)
asked = lst(R, 'RANGEASK')
check(temp(R)[-1] == "SoftTargetWithLocked=0" and "Rend" not in asked and "Pummel" in asked and "Heroic Strike" not in asked,
      "11. (m241) at range: 0 (Hamstring and Pummel out of range; Rend never asked; never the next-swing spell)", (temp(R), asked))
R.execute('POWER = { ["Hamstring"] = true, ["Pummel"] = true }; RANGEASK = {}')
move(R, True)
check(temp(R)[-1] == "SoftTargetWithLocked=2" and "Hamstring" in lst(R, 'RANGEASK'),
      "11. (m241) short of rage (only short of power): still counted - 2 in melee", (temp(R), lst(R, 'RANGEASK')))
R.execute('POWER = {}')
fight(R, False)
R.execute('KNOWN[7386] = true; SPELLNAME[7386] = "Sunder Armor"; fire("SPELLS_CHANGED"); advance(1); RANGEASK = {}')
fight(R)
asked = lst(R, 'RANGEASK')
check(temp(R)[-1] == "SoftTargetWithLocked=2" and asked and set(asked) == {"Sunder Armor"},
      "11. (m241) Sunder Armor learned: asked first (any stance), melee by it alone", asked)
R.execute('STANCE = "battle"; RANGEASK = {}')
move(R, False)
asked = lst(R, 'RANGEASK')
check(temp(R)[-1] == "SoftTargetWithLocked=0" and asked[:1] == ["Sunder Armor"] and "Rend" in asked and "Pummel" not in asked,
      "11. (m241) Battle Stance at range: Sunder Armor first, then Rend; Pummel (Berserker only) never asked", asked)
fight(R, False)
check(clean(R) == {}, "8. no trace in the Berserker's world", clean(R))

DRU = [(1082, "Claw"), (5211, "Bash"), (5176, "Wrath")]
D = world("DRUID", DRU)
D.execute('NEEDS = { ["Claw"] = { cat = true }, ["Rake"] = { cat = true }, ["Shred"] = { cat = true }, ["Bash"] = { bear = true } }; '
          'STANCE = "bear"')
check(put(D, 1, 1, 8, 2) is True, "11. a Druid in Bear Form (Claw, Bash known): the bare A's In melee spell Bash")
D.execute('advance(1)')
target(D, near=False)
fight(D)
D.execute('RANGEASK = {}; CIDASK = {}')
move(D, True)
check(temp(D)[-1] == "SoftTargetWithLocked=2" and is_cast(press(D), "Bash")
      and "Claw" not in lst(D, 'RANGEASK') and "Bash" in lst(D, 'RANGEASK') and lst(D, 'CIDASK') == [],
      "11. (m241) Bear Form in melee: 2 by Bash (Claw - Cat Form only - no longer hides it)", (temp(D), lst(D, 'RANGEASK')))
move(D, False)
check(temp(D)[-1] == "SoftTargetWithLocked=0", "11. ... at range: 0", temp(D))
D.execute('STANCE = false; RANGEASK = {}; CIDASK = {}')
move(D, True)
check(temp(D)[-1] == "SoftTargetWithLocked=2" and lst(D, 'RANGEASK') == [] and lst(D, 'CIDASK') != [],
      "11. (m241) caster form (no form spell usable, none counted): the interact distance reads it - 2 in melee",
      (temp(D), lst(D, 'RANGEASK'), lst(D, 'CIDASK')))
D.execute('STANCE = "bear"; NORANGE = { ["Bash"] = true }; RANGEASK = {}; CIDASK = {}')
move(D, False)
move(D, True)
check(temp(D)[-1] == "SoftTargetWithLocked=2" and "Bash" in lst(D, 'RANGEASK') and lst(D, 'CIDASK') != [],
      "11. (m241) the counted spell answering nothing: the interact distance", (temp(D), lst(D, 'CIDASK')))
fight(D, False)
check(clean(D) == {}, "8. no trace in the Druid's world", clean(D))

# ---------------------------------------------------------------- (12) m241 QUIET IN A FIGHT: "0" HELD TO ITS END
Q = world()
Q.execute('CV.SoftTargetWithLocked = "2"')       # the player's own value: the locked target the soft enemy at any range
check(put(Q, 1, 1, 8, 3) is True, "12. the player's own value 2; the bare A's In melee spell Mongoose Bite")
Q.execute('advance(1)')
target(Q, near=False)
fight(Q)
check(temp(Q) == ["SoftTargetWithLocked=0"], "12. a fight at range: 0 over the player's 2", temp(Q))
Q.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
check(temp(Q) == ["SoftTargetWithLocked=0"] and Q.eval('CV.SoftTargetWithLocked') == "0",
      "12. (m241) /wcms off at range in the fight: 0 held (the player's 2 would swap at range while the header holds the rule)", temp(Q))
check(lst(Q, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"], "12. ... said: off (off NOW: the quiet 0, m241)",
      lst(Q, 'PRINTS')[-1:])
check(not casts(press(Q)), "12. ... A at range: not the swap")
move(Q, True)
check(temp(Q) == ["SoftTargetWithLocked=0"] and not casts(press(Q)), "12. ... in melee: nothing else written, A not the swap", temp(Q))
Q.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates()')
check(temp(Q)[-1] == "SoftTargetWithLocked=2", "12. the fight's end: the player's 2 back", temp(Q))
Q.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates()')
check(temp(Q)[-1] == "SoftTargetWithLocked=0",
      "12. (m241) a chain pull before the rule comes down (inside 0.3 s): 0 held again (a living enemy targeted)", temp(Q))
Q.execute('advance(0.5)')
look(Q)
check(not casts(press(Q)), "12. ... A in melee: not the swap")
fight(Q, False)
check(temp(Q)[-1] == "SoftTargetWithLocked=2" and Q.eval('HDR("wc-xr")') is None,
      "12. ... its end: the player's 2 back, the rule gone (off)", (temp(Q), Q.eval('HDR("wc-xr")')))
check(clean(Q) == {}, "8. no trace in the quiet world", clean(Q))
Q2 = world()
Q2.execute('MATCHLOCKED = true')                 # the review's case: the game's own 1 makes the locked target the soft enemy too
check(put(Q2, 1, 1, 8, 3) is True, "12. the game's own value 1 with SoftTargetMatchLocked; the bare A's In melee spell Mongoose Bite")
Q2.execute('advance(1)')
target(Q2, near=False)
fight(Q2)
check(temp(Q2) == ["SoftTargetWithLocked=0"] and not casts(press(Q2)), "12. a fight at range: 0, A not the swap", temp(Q2))
Q2.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(Q2)
r = press(Q2)
check(temp(Q2) == ["SoftTargetWithLocked=0"] and not casts(r),
      "12. (m241) /wcms off at range: 0 held, A still not the swap (the game's 1 given back would swap it at range)", (temp(Q2), r))
# the 1667 review: that 0 was written once and never kept - the game's own 1 put back on a mouse / pad switch swapped A at range
Q2.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')
r = press(Q2)
check(temp(Q2) == ["SoftTargetWithLocked=0"] * 2 and Q2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "12. (m241) ... the game's own 1 put back after it (a mouse / pad switch): 0 again at the next look (kept), A not the swap",
      (temp(Q2), r))
Q2.execute('UNITS.target = { name = "Guard", foe = false, alive = true }; RANGE.target = false; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(Q2)
Q2.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')
check(temp(Q2) == ["SoftTargetWithLocked=0"] * 2 + ["SoftTargetWithLocked=1"] and Q2.eval('CV.SoftTargetWithLocked') == "1",
      "12. (m241) ... a friend targeted: ours given back (the 1667 second review: no living enemy, the rule's first clause is 0), nothing "
      "written over the game's 1 after it", temp(Q2))
Q2.execute('UNITS.target.foe = true; SOFTNOW(); tick(0.05)')              # turned hostile with no target change
r = press(Q2)
check(temp(Q2) == ["SoftTargetWithLocked=0"] * 2 + ["SoftTargetWithLocked=1", "SoftTargetWithLocked=0"]
      and Q2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "12. (m241) ... the friend turned hostile with no target change: 0 at the next look, A not the swap", (temp(Q2), r))
fight(Q2, False)
check(temp(Q2)[-1] == "SoftTargetWithLocked=1", "12. ... the fight's end: the game's own 1 back", temp(Q2))
check(clean(Q2) == {}, "8. no trace in the matched-lock world", clean(Q2))
Q3 = world()
check(put(Q3, 1, 1, 8, 3) is True, "12. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
Q3.execute('advance(1)')
target(Q3, near=True)
fight(Q3)
check(temp(Q3) == ["SoftTargetWithLocked=2"] and is_cast(press(Q3), "Mongoose Bite"), "12. a fight in melee: 2, A = Mongoose Bite",
      temp(Q3))
Q3.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(Q3)
check(temp(Q3)[-1] == "SoftTargetWithLocked=0" and not casts(press(Q3)), "12. /wcms off in it: 0 held, A your normal bind", temp(Q3))
Q3.execute('SlashCmdList.WCMELEESET("on")')
check(lst(Q3, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap on"], "12. /wcms on in the same fight: said on",
      lst(Q3, 'PRINTS')[-1:])
look(Q3)
check(temp(Q3)[-1] == "SoftTargetWithLocked=2" and is_cast(press(Q3), "Mongoose Bite"),
      "12. (m241) ... and on: the read afresh - 2 in melee at the next steady read, A = Mongoose Bite (not at the next band change)",
      temp(Q3))
fight(Q3, False)
check(temp(Q3)[-1] == "SoftTargetWithLocked=1", "12. ... the fight's end: the player's 1 back", temp(Q3))
check(clean(Q3) == {}, "8. no trace in the off-and-on world", clean(Q3))

# ---------------------------------------------------------------- (13) m241 COMBAT CONTROLS OFF: NOTHING ARMED
C = world()
check(put(C, 1, 1, 8, 3) is True, "13. the bare A's In melee spell Mongoose Bite")
C.execute('advance(1)')
check(C.eval('(%s.setCombat(false))' % PM) is True and C.eval('(%s.combatOn())' % PM) is False, "13. Combat controls Off")
C.execute('advance(1)')
target(C, near=True)
fight(C)
check(temp(C) == [] and not casts(press(C)),
      "13. (m241) a fight in melee with Combat controls Off: nothing written (no press could swap), A not the swap", temp(C))
fight(C, False)
C.execute('SlashCmdList.WCMELEESET("")')
check(lst(C, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap on, but Combat controls are Off: nothing swaps"],
      "13. (m241) /wcms says so", lst(C, 'PRINTS')[-1:])
check(C.eval('(%s.setCombat(true))' % PM) is True, "13. Combat controls On again")
fight(C)
check(temp(C)[-1:] == ["SoftTargetWithLocked=2"] and is_cast(press(C), "Mongoose Bite"),
      "13. (m241) ... armed again at once: 2 in melee, A = Mongoose Bite", temp(C))
fight(C, False)
C.execute('SlashCmdList.WCMELEESET("")')
check(lst(C, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap on"], "13. ... /wcms: on", lst(C, 'PRINTS')[-1:])
check(clean(C) == {}, "8. no trace in the Combat controls' world", clean(C))

# ---------------------------------------------------------------- (14) m241 A GIVE-BACK THE GAME REFUSED
G = world()
check(put(G, 1, 1, 8, 3) is True, "14. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
G.execute('advance(1)')
target(G, near=True)
fight(G)
check(temp(G) == ["SoftTargetWithLocked=2"], "14. a fight in melee: 2", temp(G))
G.execute('TEMPFAIL = 1; COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates()')
check(lst(G, 'TEMPNO') == ["SoftTargetWithLocked=1"] and G.eval('CV.SoftTargetWithLocked') == "2",
      "14. the fight's end: the game refused the give-back (our 2 still there)", lst(G, 'TEMPNO'))
G.execute('advance(0.5); tick(0.05)')
check(temp(G) == ["SoftTargetWithLocked=2"], "14. (m241) ... kept, not tried again inside a second", temp(G))
G.execute('advance(0.6); tick(0.05)')
check(temp(G) == ["SoftTargetWithLocked=2", "SoftTargetWithLocked=1"] and G.eval('CV.SoftTargetWithLocked') == "1",
      "14. (m241) ... tried again on a later look out of the fight: the player's 1 back", temp(G))
G.execute('advance(2); tick(0.05)')
check(len(temp(G)) == 2, "14. ... once: nothing more written", temp(G))
fight(G)
n = len(temp(G))
G.execute('TEMPFAIL = 1; COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates()')
G.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(0.5)')
look(G)
check(G.eval('CV.SoftTargetWithLocked') == "2" and is_cast(press(G), "Mongoose Bite"),
      "14. refused again, then a chain pull at once: the swap in melee", temp(G)[n:])
fight(G, False)
check(temp(G)[-1] == "SoftTargetWithLocked=1" and G.eval('CV.SoftTargetWithLocked') == "1",
      "14. (m241) ... its end: the player's 1 back - our leftover 2 never taken for the player's", temp(G)[n:])
fight(G)
G.execute('TEMPFAIL = 1; COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates(); fire("PLAYER_LEAVING_WORLD")')
check(temp(G)[-1] == "SoftTargetWithLocked=1" and G.eval('CV.SoftTargetWithLocked') == "1",
      "14. (m241) refused at the fight's end, given back when leaving the world", temp(G)[-3:])
check(clean(G) == {}, "8. no trace in the refused give-back's world", clean(G))

# ---------------------------------------------------------------- (15) m241 THE PRESS THAT RE-ARMS AFTER B
X = world()
check(put(X, 1, 1, 5, 2) is True and put(X, 1, 1, 8, 3) is True and put(X, 1, 2, 8, 2) is True,
      "15. In melee spells: X Wing Clip, A Mongoose Bite, LT + A Wing Clip")
X.execute('advance(1)')
target(X, near=True)
fight(X)
check(is_cast(press(X, "PAD3"), "Wing Clip"), "15. a fight in melee: X = Wing Clip")
press(X, "PAD2")
r = press(X, "PAD3")
check(not casts(r) and r == ['GPTop5+', 'GPTop5-'],
      "15. (m241) B, then X (the press that re-arms): the attack it is (its own button), never the swap", r)
check(is_cast(press(X, "PAD3"), "Wing Clip"), "15. ... the next X: the swap again")
press(X, "PAD2")
r = press(X, "PAD1", lt=True)
check(not casts(r) and r == LTA, "15. (m241) B, then LT + A (re-arms): its own bar button, never the swap", r)
check(is_cast(press(X, "PAD1", lt=True), "Wing Clip"), "15. ... the next LT + A: the swap again")
fight(X, False)
check(clean(X) == {}, "8. no trace in the re-arm's world", clean(X))

# ---------------------------------------------------------------- (16) m241 THE INTERACT DISTANCE FORBIDDEN (the same flag)
N = world("MAGE")
check(put(N, 1, 1, 8, 1) is True, "16. a Mage: the bare A's In melee spell Frost Nova")
N.execute('advance(1)')
target(N, near=True)
fight(N)
check(temp(N)[-1:] == ["SoftTargetWithLocked=2"], "16. a fight within the interact distance: 2", temp(N))
N.execute('CIDBLOCK = "FORBIDDEN"; CIDASK = {}')
look(N)
check(lst(N, 'CIDASK') == ["target/true"] and temp(N)[-1] == "SoftTargetWithLocked=0",
      "16. (m241) ADDON_ACTION_FORBIDDEN while we ask: known the same way - asked once, 0", (lst(N, 'CIDASK'), temp(N)))
N.execute('CIDBLOCK = false; CIDASK = {}')
move(N, False)
move(N, True)
check(lst(N, 'CIDASK') == [] and temp(N)[-1] == "SoftTargetWithLocked=0", "16. ... never asked again this session", lst(N, 'CIDASK'))
fight(N, False)
check(clean(N) == {}, "8. no trace in the forbidden world", clean(N))

# ---------------------------------------------------------------- (17) m241 THE HELD VALUE MOVED BY SOMETHING ELSE
# (the 1667 review: the game's own 1, put back on every mouse / pad switch, counted - three switches stood the swap down for the fight -
# and the stand-down's 0 was written only over our 2, then never looked at again)
V = world()
check(put(V, 1, 1, 8, 3) is True, "17. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
V.execute('advance(1)')
target(V, near=True)
fight(V)
check(temp(V) == ["SoftTargetWithLocked=2"], "17. a fight in melee: 2", temp(V))
for _ in range(5):
    V.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')     # a mouse / pad switch: the game's own 1
check(temp(V) == ["SoftTargetWithLocked=2"] * 6 and V.eval('CV.SoftTargetWithLocked') == "2",
      "17. (m241) the game's own 1 put back five times (mouse / pad switches): ours again at the next look each time", temp(V))
check(is_cast(press(V), "Mongoose Bite") and not any("stood down" in x for x in lst(V, 'PRINTS')),
      "17. (m241) ... never counted: not stood down, A = Mongoose Bite")
V.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05); advance(0.05); CV.SoftTargetWithLocked = "1"; SOFTNOW(); '
          'tick(0.05)')
check(len(temp(V)) == 7 and V.eval('CV.SoftTargetWithLocked') == "1",
      "17. (m241) ... again inside 0.2 s of the last write over it: not yet (never a write every look)", temp(V))
V.execute('advance(0.2); tick(0.05)')
check(len(temp(V)) == 8 and V.eval('CV.SoftTargetWithLocked') == "2", "17. ... 0.2 s on: ours again", temp(V))
V.execute('advance(1.1); CV.SoftTargetWithLocked = "0"; SOFTNOW(); tick(0.05)')     # something else's: neither ours nor the game's 1
check(len(temp(V)) == 9 and V.eval('CV.SoftTargetWithLocked') == "2",
      "17. (m241) something else's 0 over our 2: ours again at the next look (counted)", temp(V))
V.execute('advance(0.3); CV.SoftTargetWithLocked = "0"; SOFTNOW(); tick(0.05); advance(0.3); tick(0.05)')
check(len(temp(V)) == 9 and V.eval('CV.SoftTargetWithLocked') == "0",
      "17. (m241) ... again inside a second: not written yet (once a second at most)", temp(V))
V.execute('advance(0.5); tick(0.05)')
check(len(temp(V)) == 10 and V.eval('CV.SoftTargetWithLocked') == "2", "17. ... after the second: written again (two counted)", temp(V))
check(not any("stood down" in x for x in lst(V, 'PRINTS')), "17. ... two: not stood down")
V.execute('advance(1.1); CV.SoftTargetWithLocked = "0"; SOFTNOW(); tick(0.05)')
pr = lst(V, 'PRINTS')
# m241 (the 1667 third review): nothing writes over that value again this fight, so the line says a press may still swap until it ends
DRIFT = ("|cffffd100DS Forever:|r the melee / range swap stood down for this fight (something else kept changing the setting) and "
         "tries again in the next one; until this one ends a press may still swap (said once).")
HELD = " (something else holds the setting: until this fight ends a press may still swap)"     # /wcms while a stop holds (m241)
check(len(temp(V)) == 10 and V.eval('CV.SoftTargetWithLocked') == "0" and pr[-1:] == [DRIFT],
      "17. (m241) the third in one fight: stood down for this fight, said (its 0 already there: nothing written)", (temp(V)[-2:], pr[-1:]))
check(not casts(press(V)), "17. ... A in melee: your normal bind")
V.execute('SlashCmdList.WCMELEESET("")')
check(lst(V, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off for this fight; on again after it" + HELD],
      "17. (m241) /wcms in that fight: off for this fight, on again after it (not \"off, after this fight\"); something else holds the "
      "setting: a press may still swap until it ends (the 1667 third review)", lst(V, 'PRINTS')[-1:])
V.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')
check(temp(V)[10:] == ["SoftTargetWithLocked=0"] and V.eval('CV.SoftTargetWithLocked') == "0" and not casts(press(V)),
      "17. (m241) ... down, the game's own 1 put back: 0 at the next look (the quiet 0 kept), A your normal bind", temp(V)[10:])
V.execute('advance(1.5); tick(0.05)')
check(len(temp(V)) == 11 and not casts(press(V)), "17. ... nothing moved it: nothing more written", temp(V)[10:])
fight(V, False)
check(temp(V)[-1] == "SoftTargetWithLocked=1" and V.eval('CV.SoftTargetWithLocked') == "1",
      "17. (m241) the fight's end: the player's 1 back (the value from before the first write, never a moved one)", temp(V)[-2:])
V.execute('SlashCmdList.WCMELEESET("")')
check(lst(V, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap on"], "17. ... /wcms after it: on", lst(V, 'PRINTS')[-1:])
fight(V)
check(temp(V)[-1] == "SoftTargetWithLocked=2" and is_cast(press(V), "Mongoose Bite"),
      "17. (m241) the next fight: the swap again (down for that fight only)", temp(V)[-2:])
for _ in range(3):
    V.execute('advance(1.1); CV.SoftTargetWithLocked = "0"; SOFTNOW(); tick(0.05)')
pr = lst(V, 'PRINTS')
check(not casts(press(V)) and sum("stood down" in x for x in pr) == 1,
      "17. (m241) ... three of something else's again: down for this fight too, not said again (said once)", pr[-2:])
fight(V, False)
check(temp(V)[-1] == "SoftTargetWithLocked=1", "17. ... its end: the player's 1 back", temp(V)[-2:])
check(clean(V) == {}, "8. no trace in the moved value's world", clean(V))
V2 = world()
V2.execute('MATCHLOCKED = true')                 # the review's case: the game's own 1 makes the locked target the soft enemy too
check(put(V2, 1, 1, 8, 3) is True, "17. the game's own value 1 with SoftTargetMatchLocked; the bare A's In melee spell Mongoose Bite")
V2.execute('advance(1)')
target(V2, near=False)
fight(V2)
check(temp(V2) == ["SoftTargetWithLocked=0"] and not casts(press(V2)), "17. a fight at range: 0, A not the swap", temp(V2))
for _ in range(3):
    V2.execute('advance(1.1); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')    # a mouse / pad switch: the game's own 1
r = press(V2)
check(temp(V2) == ["SoftTargetWithLocked=0"] * 4 and V2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "17. (m241) the game's own 1 put back at range three times, a second apart: 0 again at the next look each time, A not the swap",
      (temp(V2), r))
V2.execute('advance(2); tick(0.05); tick(0.05)')
check(not casts(press(V2)) and not any("stood down" in x for x in lst(V2, 'PRINTS')),
      "17. (m241) ... 2 s on: still not the swap, never stood down (the game's own 1 never counted)")
move(V2, True)
check(temp(V2)[-1] == "SoftTargetWithLocked=2" and is_cast(press(V2), "Mongoose Bite"),
      "17. (m241) ... into melee: 2, A = Mongoose Bite (the swap still on)", temp(V2))
V2.execute('TEMPFAIL = 1; advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05); advance(0.1); tick(0.05); tick(0.05)')
check(lst(V2, 'TEMPNO') == ["SoftTargetWithLocked=2"] and V2.eval('CV.SoftTargetWithLocked') == "1",
      "17. (m241) the write over it refused: not tried again at the next looks (no write every look)", lst(V2, 'TEMPNO'))
V2.execute('advance(1); tick(0.05)')
check(temp(V2)[-1] == "SoftTargetWithLocked=2" and V2.eval('CV.SoftTargetWithLocked') == "2", "17. ... a second on: ours again",
      temp(V2)[-2:])
fight(V2, False)
check(temp(V2)[-1] == "SoftTargetWithLocked=1", "17. ... the fight's end: the game's own 1 back", temp(V2))
check(clean(V2) == {}, "8. no trace in the matched-lock world", clean(V2))
V3 = world()
V3.execute('MATCHLOCKED = true')
check(put(V3, 1, 1, 8, 3) is True, "17. (SoftTargetMatchLocked) the bare A's In melee spell Mongoose Bite")
V3.execute('advance(1)')
target(V3, near=False)
fight(V3)
check(temp(V3) == ["SoftTargetWithLocked=0"], "17. a fight at range: 0", temp(V3))
for _ in range(2):
    V3.execute('advance(1.1); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')    # something else's 2: the soft enemy at any range
check(temp(V3) == ["SoftTargetWithLocked=0"] * 3 and not casts(press(V3)),
      "17. (m241) something else's 2 at range, twice: 0 again at the next look each time (counted)", temp(V3))
V3.execute('advance(1.1); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')
r = press(V3)
check(temp(V3) == ["SoftTargetWithLocked=0"] * 4 and V3.eval('CV.SoftTargetWithLocked') == "0" and not casts(r)
      and lst(V3, 'PRINTS')[-1:] == [DRIFT],
      "17. (m241) the third: down for this fight, its 0 written over that 2 at once (the game's value, not our record), A not the swap",
      (temp(V3), r))
for _ in range(2):
    V3.execute('advance(1.1); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')    # mouse / pad switches while down
r = press(V3)
check(temp(V3) == ["SoftTargetWithLocked=0"] * 6 and V3.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "17. (m241) ... down, the game's own 1 put back twice: 0 again at the next look each time (the quiet 0 kept), A not the swap",
      (temp(V3), r))
V3.execute('advance(2); tick(0.05); tick(0.05)')
check(not casts(press(V3)), "17. (m241) ... 2 s on: still not the swap")
fight(V3, False)
check(temp(V3)[-1] == "SoftTargetWithLocked=1" and V3.eval('CV.SoftTargetWithLocked') == "1",
      "17. ... the fight's end: the game's own 1 back", temp(V3)[-2:])
check(clean(V3) == {}, "8. no trace in the moved-at-range world", clean(V3))

# ---------------------------------------------------------------- (18) m241 THE 1667 SECOND REVIEW
# (a) quiet with no living enemy targeted: ours given back, as the swap's own path (the quiet "0" was kept with a corpse or a friend
# targeted, and written over the game's own 1 at a target change, where the rule's first clause is 0 whatever the value)
K = world()
check(put(K, 1, 1, 8, 3) is True, "18. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
K.execute('advance(1)')
target(K, near=True)
fight(K)
K.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(K)
check(temp(K) == ["SoftTargetWithLocked=2", "SoftTargetWithLocked=0"], "18. a fight in melee, /wcms off: 0 held", temp(K))
K.execute('UNITS.target = { name = "Guard", foe = false, alive = true }; RANGE.target = true; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(K)
check(temp(K)[2:] == ["SoftTargetWithLocked=1"] and K.eval('CV.SoftTargetWithLocked') == "1",
      "18. (m241) quiet, a friend targeted: the player's 1 given back at once (no 0 held with no living enemy targeted)", temp(K))
K.execute('advance(0.5); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')      # a mouse / pad switch: the game's own 1
K.execute('UNITS.target = { name = "Guard2", foe = false, alive = true }; RANGE.target = true; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(K)
K.execute('UNITS.target = { name = "Boar", foe = true, alive = false }; RANGE.target = true; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(K)
check(len(temp(K)) == 3 and K.eval('CV.SoftTargetWithLocked') == "1",
      "18. (m241) ... the game's own 1 put back, another friend, a corpse targeted: nothing written (never a 0 over it there)", temp(K))
K.execute('UNITS.target = { name = "Wolf", foe = true, alive = true }; RANGE.target = false; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
r = press(K)
check(temp(K)[3:] == ["SoftTargetWithLocked=0"] and K.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "18. (m241) ... a living enemy targeted again: 0 held again at once, A not the swap", (temp(K), r))
look(K)
K.execute('UNITS.target.alive = false; SOFTNOW()')                       # it dies: no target change
look(K)
K.execute('advance(5)')
look(K)
check(temp(K)[3:] == ["SoftTargetWithLocked=0", "SoftTargetWithLocked=1"] and K.eval('CV.SoftTargetWithLocked') == "1",
      "18. (m241) ... it dies (no target change): the player's 1 back at the next look, once (not 0 to the fight's end)", temp(K))
fight(K, False)
check(temp(K)[-1] == "SoftTargetWithLocked=1" and K.eval('CV.SoftTargetWithLocked') == "1", "18. ... the fight's end: the player's 1",
      temp(K))
check(clean(K) == {}, "8. no trace in the quiet-without-a-foe world", clean(K))

# (b) the game's own value put back at a machine's pace (every look): a bounded war, down for that fight
Z = world()
check(put(Z, 1, 1, 8, 3) is True, "18. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
Z.execute('advance(1)')
target(Z, near=True)
fight(Z)
n = len(temp(Z))
for _ in range(100):                             # 5 s: the game's own 1 put back on every look (another add-on, interleaved inputs)
    Z.execute('CV.SoftTargetWithLocked = "1"; SOFTNOW(); advance(0.05); tick(0.05)')
w5 = temp(Z)[n:]
pr = lst(Z, 'PRINTS')
check(pr[-1:] == [DRIFT] and len(w5) == 13 and w5[:12] == ["SoftTargetWithLocked=2"] * 12 and w5[12] == "SoftTargetWithLocked=0",
      "18. (m241) the game's own 1 put back on every look: written over 12 times (0.2 s apart), then down for this fight (said; its 0)",
      (len(w5), w5[-2:], pr[-1:]))
n = len(temp(Z))
for _ in range(200):                             # 10 s more of it
    Z.execute('CV.SoftTargetWithLocked = "1"; SOFTNOW(); advance(0.05); tick(0.05)')
check(len(temp(Z)) == n and not casts(press(Z)),
      "18. (m241) ... 10 s more: nothing written over it again this fight (the quiet path neither: no war), A not the swap", temp(Z)[n:])
Z.execute('SlashCmdList.WCMELEESET("")')
check(lst(Z, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off for this fight; on again after it" + HELD]
      and sum("stood down" in x for x in lst(Z, 'PRINTS')) == 1,
      "18. (m241) ... /wcms: off for this fight; on again after it (said once); something else holds the setting (the 1667 third review)",
      lst(Z, 'PRINTS')[-2:])
fight(Z, False)
check(temp(Z)[-1] == "SoftTargetWithLocked=1" and Z.eval('CV.SoftTargetWithLocked') == "1", "18. ... the fight's end: the player's 1",
      temp(Z)[-2:])
fight(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=2" and is_cast(press(Z), "Mongoose Bite"), "18. (m241) ... the next fight: the swap again",
      temp(Z)[-2:])
n, p = len(temp(Z)), len(lst(Z, 'PRINTS'))
for _ in range(20):                              # a hand's mouse / pad switches, 0.4 s apart for 8 s
    Z.execute('advance(0.4); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')
check(temp(Z)[n:] == ["SoftTargetWithLocked=2"] * 20 and Z.eval('CV.SoftTargetWithLocked') == "2" and is_cast(press(Z), "Mongoose Bite")
      and lst(Z, 'PRINTS')[p:] == [] and Z.eval('SlashCmdList.WCMELEESET("") or PRINTS[#PRINTS]') == "|cffffd100DS Forever:|r melee / "
      "range swap on",
      "18. (m241) ... a hand's switches 0.4 s apart for 8 s: ours again after each, never stood down (/wcms: on)", (len(temp(Z)) - n,))
fight(Z, False)
check(clean(Z) == {}, "8. no trace in the machine-pace world", clean(Z))

# (c) a fight's own write the game refused: tried again a second later (the read had moved on: it never was)
F = world()
check(put(F, 1, 1, 8, 3) is True, "18. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
F.execute('advance(1)')
target(F, near=True)
fight(F)
check(temp(F) == ["SoftTargetWithLocked=2"], "18. a fight in melee: 2", temp(F))
n0 = nsent(F)
F.execute('TEMPFAIL = 1')
move(F, False)
check(lst(F, 'TEMPNO') == ["SoftTargetWithLocked=0"] and F.eval('CV.SoftTargetWithLocked') == "2",
      "18. out of melee, the game refused the 0: our 2 still there", (lst(F, 'TEMPNO'), temp(F)))
F.execute('advance(0.5); tick(0.05)')
check(temp(F) == ["SoftTargetWithLocked=2"], "18. (m241) ... not tried again inside a second", temp(F))
F.execute('advance(0.6); tick(0.05)')
r = press(F)
sw = word(F, n0)
check(temp(F) == ["SoftTargetWithLocked=2", "SoftTargetWithLocked=0"] and not casts(r) and sw and sw[-1].get('on') is False,
      "18. (m241) ... a second on: 0 (tried again), A at range not the swap, as Home's word says", (temp(F), r))
F.execute('TEMPFAIL = 1')
move(F, True)
F.execute('advance(1.1); tick(0.05)')
check(temp(F)[-1] == "SoftTargetWithLocked=2" and is_cast(press(F), "Mongoose Bite"),
      "18. (m241) back into melee, the 2 refused: a second on, 2, A = Mongoose Bite", temp(F))
F.execute('TEMPFAIL = 1')
move(F, False)                                   # the 0 refused again ...
F.execute('advance(0.3); CV.SoftTargetWithLocked = "1"; SOFTNOW(); tick(0.05)')       # ... and the game's own 1 put back meanwhile
F.execute('advance(0.9); tick(0.05)')
r = press(F)
check(F.eval('CV.SoftTargetWithLocked') == "0" and temp(F)[-1] == "SoftTargetWithLocked=0" and not casts(r),
      "18. (m241) the 0 refused, the game's own 1 put back meanwhile: a second on, the read's 0 (never our old 2 again), A not the swap",
      (temp(F)[-3:], r))
fight(F, False)
check(temp(F)[-1] == "SoftTargetWithLocked=1", "18. ... the fight's end: the player's 1", temp(F)[-2:])
move(F, True)
F.execute('TEMPFAIL = 1')
fight(F)                                         # the fight's first write refused (in melee)
check(lst(F, 'TEMPNO')[-1] == "SoftTargetWithLocked=2", "18. a fight's first write refused (in melee)", lst(F, 'TEMPNO'))
F.execute('advance(0.5); tick(0.05)')
check(F.eval('CV.SoftTargetWithLocked') == "2" and is_cast(press(F), "Mongoose Bite"),
      "18. (m241) ... a second on: 2, A = Mongoose Bite (not the game's 1 to the band's end)", temp(F)[-2:])
F.execute('TEMPFAIL = 3')
move(F, False)
F.execute('advance(1.1); tick(0.05); advance(1.1); tick(0.05)')
pr = lst(F, 'PRINTS')
check(pr[-1:] == ["|cffffd100DS Forever:|r the melee / range swap stood down (errors); your normal binds come back after this fight. "
                  "/wcms on to try again."] and F.eval('CV.SoftTargetWithLocked') == "0" and not casts(press(F)),
      "18. (m241) refused three times in a row: stood down (errors), said; its 0 held, A not the swap", (pr[-1:], temp(F)[-2:]))
fight(F, False)
check(temp(F)[-1] == "SoftTargetWithLocked=1", "18. ... the fight's end: the player's 1", temp(F)[-2:])
check(clean(F) == {}, "8. no trace in the refused write's world", clean(F))

# (d) the original read out of the fight: another add-on whose frame runs first writes its own value at the pull (as ControllerForever's
# notes describe its gate: its value at the fight's start, the game's 1 back at its end only over a value of its own)
O = world()
O.execute(r'''
OTHER, OTHERW = CreateFrame("Frame"), nil
table.insert(EVT["PLAYER_REGEN_DISABLED"], 1, OTHER)
table.insert(EVT["PLAYER_REGEN_ENABLED"], 1, OTHER)
OTHER:SetScript("OnEvent", function(_, e)
    if e == "PLAYER_REGEN_DISABLED" then C_CVar.SetTempCVar("SoftTargetWithLocked", "0"); OTHERW = "0"
    elseif e == "PLAYER_REGEN_ENABLED" then
        if OTHERW and C_CVar.GetCVar("SoftTargetWithLocked") == OTHERW then C_CVar.SetTempCVar("SoftTargetWithLocked", "1") end
        OTHERW = nil
    end
end)
''')
check(put(O, 1, 1, 8, 3) is True, "18. the bare A's In melee spell Mongoose Bite (the player's own value 1; another add-on first)")
O.execute('advance(1)')
target(O, near=True)
fight(O)
check(temp(O) == ["SoftTargetWithLocked=0", "SoftTargetWithLocked=2"] and is_cast(press(O), "Mongoose Bite"),
      "18. a fight in melee: the other add-on's 0 at the pull, ours 2 over it, A = Mongoose Bite", temp(O))
fight(O, False)
check(O.eval('CV.SoftTargetWithLocked') == "1" and temp(O)[-1] == "SoftTargetWithLocked=1",
      "18. (m241) the fight's end: the player's 1 (read out of the fight), never the other add-on's 0 left out of a fight", temp(O))
fight(O)
fight(O, False)
check(O.eval('CV.SoftTargetWithLocked') == "1" and temp(O)[-1] == "SoftTargetWithLocked=1",
      "18. (m241) ... the next fight's end too", temp(O)[-3:])
check(clean(O) == {}, "8. no trace in the two writers' world", clean(O))

# (e) a pull's own write refused for the third time in a row: stood down inside PLAYER_REGEN_DISABLED (no lockdown there yet)
E = world()
check(put(E, 1, 1, 8, 3) is True, "18. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
E.execute('advance(1)')
target(E, near=True)
fight(E)
E.execute('TEMPFAIL = 2')
move(E, False)                                   # the 0 refused ...
E.execute('advance(1.1); tick(0.05)')            # ... and again a second later (two in a row)
check(lst(E, 'TEMPNO') == ["SoftTargetWithLocked=0"] * 2 and not any("stood down" in x for x in lst(E, 'PRINTS')),
      "18. two refused in a row, then the fight ends", lst(E, 'TEMPNO'))
fight(E, False)
E.execute('TEMPFAIL = 1; fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
pr = lst(E, 'PRINTS')
check(E.eval('CV.SoftTargetWithLocked') == "0"
      and pr[-1:] == ["|cffffd100DS Forever:|r the melee / range swap stood down (errors); your normal binds come back after this fight. "
                      "/wcms on to try again."],
      "18. (m241) the next pull's write refused (the third): stood down, its 0 held at once (the fight's line), not the value back",
      (temp(E)[-2:], pr[-1:]))
E.execute('driveStates(); advance(0.5)')
look(E)
check(not casts(press(E)), "18. ... A at range: not the swap")
fight(E, False)
check(temp(E)[-1] == "SoftTargetWithLocked=1", "18. ... the fight's end: the player's 1", temp(E)[-2:])
check(clean(E) == {}, "8. no trace in the refused pull's world", clean(E))

# ---------------------------------------------------------------- (19) m241 THE 1667 THIRD REVIEW
# (a) another add-on's 2 (neither ours, the game's own 1 nor the player's) at a machine's pace while quiet: written over once a second
# to the fight's end before (counted only while the swap drove; each 0 gone the next frame), now three times in the fight at most
P = world()
check(put(P, 1, 1, 8, 3) is True, "19. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
P.execute('advance(1)')
target(P, near=False)
fight(P)
P.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(P)
check(temp(P) == ["SoftTargetWithLocked=0"], "19. a fight at range, /wcms off: 0 held", temp(P))
P.execute('advance(1.1); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')      # another add-on's 2, once
check(temp(P) == ["SoftTargetWithLocked=0"] * 2 and P.eval('CV.SoftTargetWithLocked') == "0" and not casts(press(P)),
      "19. (m241) ... another add-on's 2 once: 0 again at the next look, A not the swap", temp(P))
n = len(temp(P))
for _ in range(200):                             # 10 s: its 2 on every look (a machine)
    P.execute('CV.SoftTargetWithLocked = "2"; SOFTNOW(); advance(0.05); tick(0.05)')
check(temp(P)[n:] == ["SoftTargetWithLocked=0"] * 2,
      "19. (m241) ... then its 2 on every look for 10 s: written over twice more (three in the fight), then never again (no endless war)",
      (len(temp(P)) - n,))
P.execute('SlashCmdList.WCMELEESET("")')
check(lst(P, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off" + HELD],
      "19. (m241) ... /wcms: off, and something else holds the setting (a press may still swap until the fight ends)",
      lst(P, 'PRINTS')[-1:])
fight(P, False)
check(temp(P)[-1] == "SoftTargetWithLocked=1" and P.eval('CV.SoftTargetWithLocked') == "1", "19. ... the fight's end: the player's 1",
      temp(P)[-2:])
P.execute('SlashCmdList.WCMELEESET("on")')
look(P)
fight(P)                                         # the next fight (a fresh count), the swap driving, at range
n = len(temp(P))
for _ in range(200):                             # 10 s: its 2 on every look
    P.execute('CV.SoftTargetWithLocked = "2"; SOFTNOW(); advance(0.05); tick(0.05)')
check(temp(P)[n:] == ["SoftTargetWithLocked=0"] * 3 and lst(P, 'PRINTS')[-1:] == [DRIFT],
      "19. (m241) the next fight, driving at range, its 2 on every look for 10 s: written over twice, the third down for this fight (its "
      "0, said: a press may still swap until it ends), then never again (before: once a second to the fight's end)",
      (len(temp(P)) - n, lst(P, 'PRINTS')[-1:]))
P.execute('SlashCmdList.WCMELEESET("")')
check(lst(P, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off for this fight; on again after it" + HELD],
      "19. (m241) ... /wcms: off for this fight, on again after it, something else holds the setting", lst(P, 'PRINTS')[-1:])
fight(P, False)
check(temp(P)[-1] == "SoftTargetWithLocked=1" and P.eval('CV.SoftTargetWithLocked') == "1", "19. ... the fight's end: the player's 1",
      temp(P)[-2:])
check(clean(P) == {}, "8. no trace in the other writer's world", clean(P))

# (b) a pull inside the 0.3 s before OV.ms.arm runs after /wcms off: the main frame's routerMacros at that pull took the swap texts away
# (gated on live) under the rule still up, so /wcms on in that fight said on, wrote 2 and told Home on while no press could swap
T = world()
check(put(T, 1, 1, 8, 3) is True, "19. the bare A's In melee spell Mongoose Bite")
T.execute('advance(1)')
target(T, near=True)
fight(T)
T.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(T)
T.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates(); advance(0.1); tick(0.05)')
T.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; driveStates(); advance(0.5)')     # the next pull 0.1 s on (arm's 0.3 s not yet)
look(T)
check(T.eval('HDR("wc-xr")') is not None and T.eval('HDR("wc-xfc-8")') is not None and T.eval('CV.SoftTargetWithLocked') == "0"
      and not casts(press(T)),
      "19. (m241) /wcms off, the fight's end, the next pull 0.1 s on: the rule and the bare A's swap text kept together, 0 held, A not "
      "the swap", (T.eval('HDR("wc-xfc-8")'), temp(T)[-2:]))
n0 = nsent(T)
T.execute('SlashCmdList.WCMELEESET("on")')
check(lst(T, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap on"], "19. ... /wcms on in that fight: said on",
      lst(T, 'PRINTS')[-1:])
look(T)
r = press(T)
sw = word(T, n0)
check(T.eval('CV.SoftTargetWithLocked') == "2" and is_cast(r, "Mongoose Bite") and sw and sw[-1].get('on') is True,
      "19. (m241) ... in melee: 2 and A = Mongoose Bite, as Home's word says (before: the Jump to the fight's end)", (temp(T)[-2:], r))
fight(T, False)
check(temp(T)[-1] == "SoftTargetWithLocked=1", "19. ... the fight's end: the player's 1", temp(T)[-2:])
check(clean(T) == {}, "8. no trace in the chain pull's world", clean(T))

# (c) a give-back refused when leaving the world: the game keeps the temporary value over a /reload and the record went with the old
# add-on (the fresh one took ours for the player's own); now tried once more at once
B = world()
check(put(B, 1, 1, 8, 3) is True, "19. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
B.execute('advance(1)')
target(B, near=True)
fight(B)
B.execute('TEMPFAIL = 1; fire("PLAYER_LEAVING_WORLD")')          # a /reload in the fight, its give-back refused once
check(lst(B, 'TEMPNO') == ["SoftTargetWithLocked=1"] and temp(B)[-1] == "SoftTargetWithLocked=1" and B.eval('CV.SoftTargetWithLocked') == "1",
      "19. (m241) a /reload in a fight, the give-back refused when leaving the world: tried once more at once, the player's 1 back",
      (lst(B, 'TEMPNO'), temp(B)[-2:]))
fight(B, False)
fight(B)
B.execute('TEMPFAIL = 2; COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveStates(); advance(0.2); tick(0.05)')
B.execute('fire("PLAYER_LEAVING_WORLD")')        # refused at the fight's end, a /reload inside the second before its retry: refused again
check(lst(B, 'TEMPNO')[-2:] == ["SoftTargetWithLocked=1"] * 2 and B.eval('CV.SoftTargetWithLocked') == "1"
      and temp(B)[-1] == "SoftTargetWithLocked=1",
      "19. (m241) refused at the fight's end and again when leaving the world: tried once more at once, the player's 1 back",
      (lst(B, 'TEMPNO'), temp(B)[-2:]))
check(clean(B) == {}, "8. no trace in the leaving world's world", clean(B))

# ---------------------------------------------------------------- (20) m241 THE 1667 FOURTH REVIEW
# (a) our own value left by a refused write counted as another writer's move: /wcms off in melee while the game refused our writes - the
# quiet 0 refused under our 2, each later try counted, three = no look writing over it again that fight: OUR 2 left to the fight's end
# with the swap off (a press at range swapped), and /wcms blamed something else
R = world()
check(put(R, 1, 1, 8, 3) is True, "20. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
R.execute('advance(1)')
target(R, near=True)
fight(R)
check(temp(R) == ["SoftTargetWithLocked=2"], "20. a fight in melee: 2", temp(R))
R.execute('TEMPFAIL = 5; SlashCmdList.WCMELEESET("off")')          # /wcms off, the game refusing our next 5 writes (about 3 s)
for _ in range(3):
    R.execute('advance(1.05); tick(0.05)')
check(lst(R, 'TEMPNO') == ["SoftTargetWithLocked=0"] * 5 and temp(R) == ["SoftTargetWithLocked=2"] and R.eval('CV.SoftTargetWithLocked') == "2",
      "20. /wcms off in melee, the game refusing: its 0 tried again a second apart (the third refusal's stand-down's too), all refused, our "
      "2 still there", (lst(R, 'TEMPNO'), temp(R)))
R.execute('advance(1.05); tick(0.05)')
check(temp(R) == ["SoftTargetWithLocked=2", "SoftTargetWithLocked=0"] and R.eval('CV.SoftTargetWithLocked') == "0",
      "20. (m241) ... a second after the last refusal: 0 (ours written again, never counted as another writer's move)", temp(R))
R.execute('RANGE.target = false; SOFTNOW()')
look(R)
R.execute('advance(10); tick(0.05)')
r = press(R)
R.execute('SlashCmdList.WCMELEESET("")')
check(R.eval('CV.SoftTargetWithLocked') == "0" and not casts(r) and lst(R, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"],
      "20. (m241) ... 10 s on at range: 0 held, A not the swap; /wcms: off (not \"something else holds the setting\": nothing else wrote)",
      (temp(R)[-2:], r, lst(R, 'PRINTS')[-1:]))
fight(R, False)
check(temp(R)[-1] == "SoftTargetWithLocked=1" and R.eval('CV.SoftTargetWithLocked') == "1", "20. ... the fight's end: the player's 1",
      temp(R)[-2:])
check(clean(R) == {}, "8. no trace in the refused quiet world", clean(R))

# (a2) a refused give-back's leftover: our 2 still there with a friend targeted that turns hostile (no target change) - counted as
# another writer's move too (with two real ones: no look writing over another add-on's value again that fight, /wcms blaming it)
R2 = world()
check(put(R2, 1, 1, 8, 3) is True, "20. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
R2.execute('advance(1)')
target(R2, near=True)
fight(R2)
for _ in range(2):                               # two real moves by another add-on (counted: two)
    R2.execute('advance(1.1); CV.SoftTargetWithLocked = "0"; SOFTNOW(); tick(0.05)')
check(temp(R2) == ["SoftTargetWithLocked=2"] * 3 and R2.eval('CV.SoftTargetWithLocked') == "2",
      "20. a fight in melee: another add-on's 0 twice, our 2 again each time (two counted)", temp(R2))
R2.execute('TEMPFAIL = 2; advance(1.1)')
R2.execute('UNITS.target = { name = "Pal", foe = false, alive = true }; RANGE.target = false; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
R2.execute('tick(0.05); SlashCmdList.WCMELEESET("off"); tick(0.05)')
check(lst(R2, 'TEMPNO') == ["SoftTargetWithLocked=1"] * 2 and R2.eval('CV.SoftTargetWithLocked') == "2",
      "20. a friend targeted at range, then /wcms off: both give-backs refused (our 2 still there)", lst(R2, 'TEMPNO'))
R2.execute('UNITS.target.foe = true; SOFTNOW(); tick(0.05)')               # the friend turns hostile (no target change)
r = press(R2)
check(temp(R2)[3:] == ["SoftTargetWithLocked=0"] and R2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "20. (m241) ... the friend turns hostile: 0 at the next look over our own 2, A at range not the swap", (temp(R2), r))
R2.execute('SlashCmdList.WCMELEESET("")')
check(lst(R2, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"],
      "20. (m241) ... /wcms: off (our own 2 never counted as another writer's: two moves, no \"something else holds the setting\")",
      lst(R2, 'PRINTS')[-1:])
R2.execute('advance(1.1); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')      # another add-on's 2: the third real move
r = press(R2)
check(temp(R2)[3:] == ["SoftTargetWithLocked=0"] * 2 and R2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "20. (m241) ... another add-on's 2 (the third real move): written over with 0, A at range not the swap", (temp(R2), r))
R2.execute('SlashCmdList.WCMELEESET("")')
check(lst(R2, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off" + HELD],
      "20. (m241) ... /wcms: now something else holds the setting (three real moves)", lst(R2, 'PRINTS')[-1:])
fight(R2, False)
check(temp(R2)[-1] == "SoftTargetWithLocked=1" and R2.eval('CV.SoftTargetWithLocked') == "1", "20. ... the fight's end: the player's 1",
      temp(R2)[-2:])
check(clean(R2) == {}, "8. no trace in the refused give-back's leftover world", clean(R2))

# (b) one move by another writer plus refused rewrites counted as three moves (each try a second apart counted again): while the swap
# drove, one move and two refusals stood it down for the fight ("something else kept changing the setting"); quiet, the look's stop
D = world()
check(put(D, 1, 1, 8, 3) is True, "20. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
D.execute('advance(1)')
target(D, near=False)
fight(D)
check(temp(D) == ["SoftTargetWithLocked=0"], "20. a fight at range: 0", temp(D))
D.execute('TEMPFAIL = 2; advance(0.3); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')     # another add-on's 2, once
for _ in range(2):
    D.execute('advance(1.05); tick(0.05)')
pr = lst(D, 'PRINTS')
r = press(D)
check(lst(D, 'TEMPNO') == ["SoftTargetWithLocked=0"] * 2 and temp(D) == ["SoftTargetWithLocked=0"] * 2 and not casts(r)
      and not any("stood down" in x for x in pr),
      "20. (m241) driving at range, another add-on's 2 once, our next two writes refused: 0 a second after each, one move (not stood down "
      "for the fight), A not the swap", (lst(D, 'TEMPNO'), temp(D), pr[-1:]))
move(D, True)
check(temp(D)[-1] == "SoftTargetWithLocked=2" and is_cast(press(D), "Mongoose Bite"), "20. (m241) ... into melee: 2, A = Mongoose Bite",
      temp(D)[-2:])
fight(D, False)
check(temp(D)[-1] == "SoftTargetWithLocked=1", "20. ... the fight's end: the player's 1", temp(D)[-2:])
D2 = world()
check(put(D2, 1, 1, 8, 3) is True, "20. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
D2.execute('advance(1)')
target(D2, near=False)
fight(D2)
D2.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(D2)
D2.execute('TEMPFAIL = 3; advance(0.3); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')    # quiet: another add-on's 2, once
for _ in range(2):
    D2.execute('advance(1.05); tick(0.05)')
pr = lst(D2, 'PRINTS')
check(lst(D2, 'TEMPNO') == ["SoftTargetWithLocked=0"] * 3 and D2.eval('CV.SoftTargetWithLocked') == "0"
      and pr[-1:] == ["|cffffd100DS Forever:|r the melee / range swap stood down (errors); your normal binds come back after this fight. "
                      "/wcms on to try again."],
      "20. (m241) quiet at range, another add-on's 2 once, our next three writes refused: stood down (errors: the game's refusals), its 0 "
      "held", (lst(D2, 'TEMPNO'), temp(D2), pr[-1:]))
D2.execute('SlashCmdList.WCMELEESET("")')
check(lst(D2, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"],
      "20. (m241) ... /wcms: off (one move, not \"something else holds the setting\")", lst(D2, 'PRINTS')[-1:])
n = len(temp(D2))
D2.execute('advance(1.1); CV.SoftTargetWithLocked = "2"; SOFTNOW(); tick(0.05)')       # another add-on's 2 again (the second move)
r = press(D2)
check(temp(D2)[n:] == ["SoftTargetWithLocked=0"] and D2.eval('CV.SoftTargetWithLocked') == "0" and not casts(r),
      "20. (m241) ... its 2 again later: written over (two moves, the look not stopped), A at range not the swap", (temp(D2)[n:], r))
fight(D2, False)
check(temp(D2)[-1] == "SoftTargetWithLocked=1", "20. ... the fight's end: the player's 1", temp(D2)[-2:])
check(clean(D) == {} and clean(D2) == {}, "8. no trace in the one-move worlds", (clean(D), clean(D2)))

# (c) a stand-down inside a look did not end it: the third refusal (the retry of a refused 0) stood the swap down and the read held in
# that same look set it on, told Home ON and wrote 2 while stood down; Home's word stayed on to the fight's end
M = world()
check(put(M, 1, 1, 8, 3) is True, "20. the bare A's In melee spell Mongoose Bite (the player's own value 1)")
M.execute('advance(1)')
target(M, near=True)
fight(M)
check(temp(M) == ["SoftTargetWithLocked=2"], "20. a fight in melee: 2", temp(M))
M.execute('TEMPFAIL = 3; RANGE.target = false; SOFTNOW(); tick(0.05); tick(0.05)')     # out of melee: the read's 0 refused
M.execute('advance(1.05); tick(0.05)')                                                  # its retry a second later: refused
check(lst(M, 'TEMPNO') == ["SoftTargetWithLocked=0"] * 2, "20. out of melee: the 0 refused, and again a second later", lst(M, 'TEMPNO'))
n0, p0 = nsent(M), len(lst(M, 'PRINTS'))
M.execute('advance(0.5); RANGE.target = true; SOFTNOW(); tick(0.05)')                   # back into melee: the read's first
M.execute('advance(0.55); tick(0.05)')                                                  # the retry refused (the third), the read held
pr = lst(M, 'PRINTS')[p0:]
check(pr == ["|cffffd100DS Forever:|r the melee / range swap stood down (errors); your normal binds come back after this fight. /wcms on "
             "to try again."] and temp(M)[1:] == ["SoftTargetWithLocked=0"] and not any(d.get('on') for d in word(M, n0))
      and word(M, 0)[-1].get('on') is False,
      "20. (m241) back in melee, the third refusal in the look where the read holds: stood down (errors), its 0 held - no 2 written, Home "
      "never told on (its word off)", (pr, temp(M), [d.get('on') for d in word(M, n0)]))
look(M)
M.execute('advance(3); tick(0.05)')
r = press(M)
check(temp(M)[1:] == ["SoftTargetWithLocked=0"] and not casts(r) and word(M, 0)[-1].get('on') is False,
      "20. (m241) ... 3 s on in melee: 0 held, A your normal bind, Home's word off", (temp(M), r, [d.get('on') for d in word(M, n0)]))
fight(M, False)
check(temp(M)[-1] == "SoftTargetWithLocked=1", "20. ... the fight's end: the player's 1", temp(M)[-2:])
check(clean(M) == {}, "8. no trace in the stood-down look's world", clean(M))

# (d) the player's own value with nothing of ours recorded (every give-back clears s.orig): quiet, a friend that turns hostile with no
# target change - the player's own 2 counted as another writer's each time, the fourth time left (the locked target the soft enemy at
# any range: A swapped with the swap off)
H = world()
H.execute('CV.SoftTargetWithLocked = "2"')       # the player's own value: the locked target the soft enemy at any range
check(put(H, 1, 1, 8, 3) is True, "20. the player's own value 2; the bare A's In melee spell Mongoose Bite")
H.execute('advance(1)')
H.execute('UNITS.target = { name = "Pal", foe = false, alive = true }; RANGE.target = false; fire("PLAYER_TARGET_CHANGED"); SOFTNOW()')
look(H)
fight(H)
H.execute('SlashCmdList.WCMELEESET("off"); advance(0.3)')
look(H)
check(temp(H) == [], "20. a fight with a friend targeted at range, /wcms off: nothing written", temp(H))
ok = True
for i in range(4):
    H.execute('advance(1.1); UNITS.target.foe = true; SOFTNOW(); tick(0.05)')        # turns hostile, no target change
    r = press(H)
    ok = ok and H.eval('CV.SoftTargetWithLocked') == "0" and not casts(r)
    H.execute('advance(1.1); UNITS.target.foe = false; SOFTNOW(); tick(0.05)')       # friendly again: the player's 2 given back
    ok = ok and H.eval('CV.SoftTargetWithLocked') == "2"
check(ok and temp(H) == ["SoftTargetWithLocked=0", "SoftTargetWithLocked=2"] * 4,
      "20. (m241) ... the friend turns hostile and back four times: 0 each time (the player's own 2 never counted), A at range not the "
      "swap; the player's 2 given back each time", temp(H))
H.execute('SlashCmdList.WCMELEESET("")')
check(lst(H, 'PRINTS')[-1:] == ["|cffffd100DS Forever:|r melee / range swap off"],
      "20. (m241) ... /wcms: off (nothing else wrote: no \"something else holds the setting\")", lst(H, 'PRINTS')[-1:])
fight(H, False)
check(H.eval('CV.SoftTargetWithLocked') == "2", "20. ... the fight's end: the player's 2", temp(H)[-2:])
check(clean(H) == {}, "8. no trace in the player's-own-2 world", clean(H))

# ---------------------------------------------------------------- (21) m243 THE HUNTER'S DEAD ZONE (the user's pick: hunters only)
# the dead zone: every melee spell "out of range" (beyond melee reach), every shot "out of range" (too close: the game's one answer for
# too close and too far), the interact distance near = in melee: the swap on (2), A = its In melee spell; a shot in range (past the
# minimum) or the interact distance far (too far) = not; the 2-read debounce kept; a Warrior / a Mage the same place: unchanged
def zone(L, melee, shots, cid):
    L.execute('SPELLRANGE = { ["Wing Clip"] = %s, ["Mongoose Bite"] = %s, ["Arcane Shot"] = %s, ["Auto Shot"] = %s }; CIDNEAR = %s; SOFTNOW()'
              % (melee, melee, shots, shots, cid))


check("SHOTS = { HUNTER = { 75, 3044, 1978, 5116 } }" in CODE and "if said then return OV.ms.deadZone(fn) end" in BLOCK
      and "return OV.ms.cid() == true" in BLOCK,
      "21. (m243) the shots are the hunter's only; the dead zone read after every melee spell said out of range, by the interact distance")
Z = world()
check(put(Z, 1, 1, 8, 3) is True, "21. a Hunter: the bare A's In melee spell Mongoose Bite")
Z.execute('advance(1)')
target(Z, near=False)
zone(Z, 'false', 'true', 'false')               # 20 yd: the shots reach
look(Z)
fight(Z)
check(temp(Z) == ["SoftTargetWithLocked=0"] and not casts(press(Z)), "21. at range (a shot in range): 0, A not the swap", temp(Z))
zone(Z, 'false', 'true', 'true')                # 9 yd: past the shots' minimum, inside the interact distance
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=0" and not casts(press(Z)), "21. a shot still in range, inside 10 yd: not the dead zone", temp(Z))
n21 = nsent(Z)
zone(Z, 'false', 'false', 'true')               # 6 yd: the dead zone
Z.execute('tick(0.05)')
check(temp(Z)[-1] == "SoftTargetWithLocked=0", "21. the dead zone's first read: nothing yet (the 2-read debounce)", temp(Z))
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=2", "21. (m243) the dead zone held 2 reads: in melee - 2", temp(Z))
sw = word(Z, n21)
check(sw and sw[-1].get('on') is True, "21. ... Home's swap word on", sw)
check(is_cast(press(Z), "Mongoose Bite"), "21. ... A = the In melee spell (Mongoose Bite)")
zone(Z, 'false', 'false', 'false')              # 40 yd: too far for the shots, far for the interact distance
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=0" and not casts(press(Z)), "21. too far for every shot: not the dead zone - 0", temp(Z))
zone(Z, 'true', 'false', 'true')                # in melee
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=2", "21. in melee: 2 as ever", temp(Z))
zone(Z, 'false', 'false', 'true')               # no shot answers (no ranged weapon): unchanged - not melee
Z.execute('NORANGE["Arcane Shot"] = true; NORANGE["Auto Shot"] = true')
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=0", "21. no shot answering: not the dead zone", temp(Z))
Z.execute('NORANGE = {}')
zone(Z, 'false', 'false', 'true')
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=2", "21. the dead zone again: 2", temp(Z))
Z.execute('CIDBLOCK = "BLOCKED"')
look(Z)
check(temp(Z)[-1] == "SoftTargetWithLocked=0", "21. the interact distance blocked: the dead zone unknown - not melee (0)", temp(Z))
fight(Z, False)
check(all(t.startswith("SoftTargetWithLocked=") for t in temp(Z)) and Z.eval('CV.SoftTargetWithLocked') == "1",
      "21. the fight's end: the player's own value back; no other setting written", temp(Z))
Z.execute('CIDBLOCK = false')
check(clean(Z) == {}, "8. no trace in the dead zone's world", clean(Z))
# a Warrior in the same place: the melee spell out of range, Throw (no shot of a hunter's) - not melee; a Mage: its interact distance
for cls, slot in (("WARRIOR", 3), ("MAGE", 1)):
    X = world(cls)
    check(put(X, 1, 1, 8, slot) is True, "21. a %s: the bare A's In melee spell" % cls)
    X.execute('advance(1)')
    target(X, near=False)
    fight(X)
    X.execute('SPELLRANGE = { ["Rend"] = false, ["Auto Shot"] = false, ["Arcane Shot"] = false }; CIDNEAR = true; SOFTNOW()')
    look(X)
    want = "SoftTargetWithLocked=0" if cls == "WARRIOR" else "SoftTargetWithLocked=2"
    check(temp(X)[-1] == want, "21. a %s at 6 yd: %s as before (the dead zone is the hunter's only)" % (cls, want), temp(X))
    fight(X, False)
    check(clean(X) == {}, "8. no trace in the %s's world" % cls, clean(X))

# ---------------------------------------------------------------- (22) m243 THE IN MELEE SPELL'S OWN COOLDOWN (holdcd's x)
C = world()
check(put(C, 1, 1, 8, 3) is True and put(C, 1, 2, 5, 2) is True, "22. the bare A's In melee spell Mongoose Bite, LT + X's Wing Clip")
n22 = nsent(C)
C.execute('CD[1495] = { isActive = true, isOnGCD = false, duration = 5, startTime = NOW }; fire("SPELL_UPDATE_COOLDOWN")')
hc = docs(C, n22, 'holdcd')
x = (hc[-1].get('x') or {}) if hc else {}
check(hc and (x.get('bare:8') or {}).get('d') == 5 and 'lt:5' not in x and not hc[-1].get('k'),
      "22. (m243) Mongoose Bite's own cooldown in x (bare:8, 5 s); none on LT + X; k (the holds') none", hc[-1:] if hc else hc)
fight(C)
n22 = nsent(C)
C.execute('CD[2974] = { isActive = true, isOnGCD = false, duration = 10, startTime = NOW }; fire("SPELL_UPDATE_COOLDOWN")')
hc = docs(C, n22, 'holdcd')
x = (hc[-1].get('x') or {}) if hc else {}
check(hc and (x.get('lt:5') or {}).get('d') == 10 and 'bare:8' in x, "22. in a fight: Wing Clip's own on LT + X (lt:5)", hc[-1:] if hc else hc)
n22 = nsent(C)
C.execute('CD[2974] = { isActive = true, isOnGCD = true, duration = 1.5, startTime = NOW }; CD[1495] = nil; NOW = NOW + 6; fire("SPELL_UPDATE_COOLDOWN")')
hc = docs(C, n22, 'holdcd')
x = (hc[-1].get('x') or {}) if hc else {}
check(hc and 'bare:8' not in x, "22. Mongoose Bite's run out: gone from x", hc[-1:] if hc else hc)
C.execute('%s.clearSwap(1, 2, 5, "combat")' % PM)
fight(C, False)
C.execute('%s.clearSwap(1, 2, 5, "combat"); CD = {}; NOW = NOW + 20' % PM)
n22 = nsent(C)
C.execute('fire("SPELL_UPDATE_COOLDOWN")')
hc = docs(C, n22, 'holdcd')
check(not hc or not hc[-1].get('x'), "22. cleared and run out: x none", hc[-1:] if hc else hc)
check(clean(C) == {}, "8. no trace in the cooldowns' world", clean(C))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

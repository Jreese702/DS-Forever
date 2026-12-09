"""Smart Y's pet rows (PadMap m210; the user, a hunter, 2026-11-30: "I dont see the revive pet in my smart y list, I also want the call
pet to be an option if my pet is alive and not summoned"), off-device, in Lua with the game stubbed:

- the router's REAL secure pre-click snippet (PRE): a "pet" pick casts the spell by its name with NO unit (Revive Pet / Call Pet take
  none) on a bare Y out of combat with nothing targeted; mounted at the press, in combat, or with a target: never;
- the pure block between PadMap.lua's PET-BEGIN / PET-END: when each row is due (the pet dead -> Revive Pet; alive but not out ->
  Call Pet; out -> nothing; a fight, a dead player, a mount, eating -> nothing; a class without pets -> nothing);
- the list: the "revive" / "callpet" kinds in the migration (a Hunter's list gets both at its end once; any other class never), the
  edits (removed stays removed; Add then select cells sel0 + 4 / + 5; refused for a class without pets), the ordered walk;
- the wiring: smartApply asks the pet step only out of combat, the events, sbDoc's pictures and kinds, no protected call.

    python tools/test_smarty_pets.py

Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

import lupa

HERE = os.path.dirname(os.path.abspath(__file__))
PADMAP = os.path.join(HERE, '..', 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanionSpells', 'PadMap.lua')
SRC = open(PADMAP, encoding='utf-8').read()
fails = 0


def check(ok, name, got=''):
    global fails
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if not ok:
        fails += 1


def block(begin, end):
    m = re.search(r'-- ' + begin + r'[^\n]*\n(.*?)-- ' + end, SRC, re.S)
    return m.group(1) if m else None


def done():
    print('ALL PASS' if fails == 0 else '%d FAILED' % fails)
    sys.exit(1 if fails else 0)


# ---------------------------------------------------------------- 0. the tag
check('local PV = "m229"' in SRC and "m210 SMART Y'S PET ROWS" in SRC and "m211 THE PET ROWS ON TOP" in SRC, "0. PadMap's tag m211 (m210's note kept)")

# ---------------------------------------------------------------- 1. the snippet
L = lupa.LuaRuntime(unpack_returned_tuples=True)
L.execute('''
function newtable(...) return {...} end
function mkframe(attrs, refs)
  local f = { a = attrs or {}, refs = refs or {} }
  function f:GetAttribute(k) return self.a[k] end
  function f:SetAttribute(k, v) self.a[k] = v end
  function f:GetFrameRef(k) return self.refs[k] end
  function f:IsShown() return true end
  function f:GetID() return 0 end
  return f
end
TRUE = {}
function SecureCmdOptionParse(s) local c = s:match("^%[(.-)%]"); if TRUE[c] then return "1" end return nil end
function GetGamePadState() return { buttons = {} } end
''')
pre = re.search(r'local PRE = \[=\[(.*?)\]=\]', SRC, re.S).group(1)
run = L.execute('return function(self, button, down) ' + pre + ' end')


def press(conds=(), val="Revive Pet", typ="pet"):
    L.execute('TRUE = {}')
    for c in conds:
        L.execute('TRUE["%s"] = true' % c)
    attrs = L.table_from({"wc-n-top": 1, "wc-dest-top-1": "ForeverInspectButton", "wc-pos": 6, "wc-state": "idle",
                          "wc-smarty": val, "wc-smarty-t": typ})
    mk = L.eval('mkframe')
    btn = mk(attrs, L.table_from({"wc-hdr": mk(L.table_from({})), "wc-bar-top-1": mk(L.table_from({}))}))
    run(btn, "LeftButton", True)
    return btn.a["wc-kind"], btn.a["type"], btn.a["spell"], btn.a["unit"]


k = press()
check(k[0] == "smarty" and k[1] == "spell" and k[2] == "Revive Pet" and k[3] is None,
      "1a. a pet pick: Y casts it by name, with no unit (Revive Pet takes none)", k)
k = press(val="Call Pet")
check(k[0] == "smarty" and k[1] == "spell" and k[2] == "Call Pet" and k[3] is None, "1b. Call Pet the same", k)
k = press(["mounted"])
check(k[0] != "smarty" and k[2] != "Revive Pet", "1c. mounted at the press: never the pet cast (Y as with no pick)", k)
k = press(["combat"])
check(k[0] != "smarty" and k[2] != "Revive Pet", "1d. in combat: never the pet cast", k)
k = press(["@target,exists"])
check(k[0] != "smarty", "1e. with a target: never (the target's radial / Inspect, Smart Y's m61 rule)", k[0])
k = press(["mounted"], val="item:4540", typ="item")
check(k[0] == "smarty" and k[1] == "item", "1f. the mount guard is the pet cast's only: food while mounted is unchanged", k)
k = press(val="Arcane Intellect", typ="spell")
check(k[0] == "smarty" and k[3] == "player", "1g. a buff still casts on yourself", k)

# ---------------------------------------------------------------- 2. the pure block
pet = block('PET-BEGIN', 'PET-END')
check(pet is not None, "2. the PET-BEGIN / PET-END block exists")
if pet is None:
    done()
P = lupa.LuaRuntime(unpack_returned_tuples=True)
P.execute('OV = {}\n' + pet)
spells = P.eval('OV.PET_SPELLS.HUNTER')
check(spells is not None and spells["revive"] == 982 and spells["call"] == 883, "2a. the Hunter's Revive Pet 982, Call Pet 883",
      (spells and spells["revive"], spells and spells["call"]))
check(P.eval('OV.PET_SPELLS.WARLOCK') is None and P.eval('OV.PET_SPELLS.MAGE') is None, "2b. the Hunter's only (default)")
due = P.eval('function(s) local k, why = OV.petDue(s); return k, why end')


def S(**k):
    base = dict(cls="HUNTER", revive=True, call=True, seen=True)
    base.update(k)
    return P.table_from(base)


k, why = due(S(out=True, petDead=True))
check(k == "revive", "2c. the pet out and dead: Revive Pet", (k, why))
k, why = due(S(out=False, died=True))
check(k == "revive", "2d. no pet out, seen dead (its unit gone): Revive Pet", (k, why))
k, why = due(S(out=False))
check(k == "callpet", "2e. no pet out, not dead (dismissed): Call Pet", (k, why))
k, why = due(S(out=True))
check(k is None and why == "pet out", "2f. the pet out and alive: nothing", (k, why))
k, why = due(S(out=False, died=True, combat=True))
check(k is None and why == "combat", "2g. in a fight: nothing", (k, why))
k, why = due(S(out=False, combat=True))
check(k is None and why == "combat", "2g2. in a fight, pet away: nothing", (k, why))
for cls in ("MAGE", "WARLOCK", "PRIEST", None):
    k, why = due(S(cls=cls, out=False, died=True))
    check(k is None and why == "no pet class", "2h. %s: no pet rows" % cls, (k, why))
k, why = due(S(out=False, died=True, revive=False))
check(k is None and why == "no revive", "2i. dead but Revive Pet not known: nothing (never Call Pet on a dead pet)", (k, why))
k, why = due(S(out=False, call=False))
check(k is None and why == "no call", "2j. away but Call Pet not known: nothing", (k, why))
k, why = due(S(out=False, seen=False))
check(k is None and why == "no pet", "2k. never had a pet out (none tamed): nothing", (k, why))
# m211 (the user's pick 2, 2026-11-30): the game said "no pet" to a pet spell: Call Pet not due until a pet is seen out again
k, why = due(S(out=False, none=True))
check(k is None and why == "no pet", "2k2. the game said no pet: Call Pet not due", (k, why))
k, why = due(S(out=False, died=True, none=True))
check(k == "revive", "2k3. ... the dead pet's Revive Pet is not held by it", (k, why))
nopet = P.eval('function(id, msg, g) return OV.petNoPetErr(id, msg, g) end') if P.eval('OV.petNoPetErr') is not None else None
check(nopet is not None, "2m. OV.petNoPetErr is in the PET block")
if nopet is not None:
    G = P.table_from({"SPELL_FAILED_NO_PET": "You do not have a pet", "ERR_OUT_OF_RANGE": "Out of range."})
    check(nopet("SPELL_FAILED_NO_PET", "whatever", G) is True, "2m1. the error's id (GetGameMessageInfo) SPELL_FAILED_NO_PET: no pet", "")
    check(nopet(None, "You do not have a pet", G) is True, "2m2. no id readable: the message equal to the client's own SPELL_FAILED_NO_PET text", "")
    check(nopet("ERR_OUT_OF_RANGE", "Out of range.", G) is False, "2m3. another error: not", "")
    check(nopet(None, "You do not have a pet to summon", P.table_from({})) is False, "2m4. no client text to compare: never a guess by our own words", "")
    check(nopet(None, None, G) is False, "2m5. nothing readable: not", "")
for cond in ("dead", "ghost", "mounted", "taxi", "vehicle", "eating", "drinking"):
    k, why = due(S(**{"out": False, "died": True, cond: True}))
    check(k is None and why == cond, "2l. %s: nothing (and said why)" % cond, (k, why))

# ---------------------------------------------------------------- 3. the list: migration, edits, walk
mg = block('SB-MIGRATE-BEGIN', 'SB-MIGRATE-END')
MG = lupa.LuaRuntime(unpack_returned_tuples=True)
MG.execute('OV = {}\n' + mg + r"""
function kinds(e) local o = {}; for _, r in ipairs(e.rows) do o[#o + 1] = r.k or ("b" .. table.concat(r.ids, "+")) end; return table.concat(o, ",") end
""")
kinds = MG.eval('kinds')
check(list(MG.eval('OV.SB_KINDS').values()) == ["food", "drink", "manners", "fire", "revive", "callpet"],
      "3a. Add's kinds: ... then Revive Pet (sel0 + 4), Call Pet (sel0 + 5)", list(MG.eval('OV.SB_KINDS').values()))
has_pet = MG.eval('OV.sbPet') is not None
check(has_pet, "3b. OV.sbPet is in the migration block")
if not has_pet:
    done()
mig = MG.eval('function(e, mn, cls) return OV.sbPet(OV.sbFire(OV.sbMigrate(e, mn), mn), cls, mn) end')   # as OV.sbdb runs them
e = mig(MG.eval('function() return { v = 2, rows = { { k = "food" }, { k = "drink" }, { ids = { 13165 } }, { k = "fire" } } } end')(), False, "HUNTER")
check(kinds(e) == "revive,callpet,food,drink,b13165,fire", "3c. m211 (the user's pick 1): a Hunter's existing list: Revive Pet then Call Pet at its TOP", kinds(e))
check(kinds(mig(e, False, "HUNTER")) == "revive,callpet,food,drink,b13165,fire", "3d. again: unchanged (one of each)", "")
e = mig(MG.eval('function() return { v = 2, rows = { { k = "food" }, { k = "revive" }, { k = "callpet" } } } end')(), False, "HUNTER")
check(kinds(e) == "food,revive,callpet,fire", "3d2. moved down by the player: kept where they put them", kinds(e))
e = mig(MG.eval('function() return { v = 2, rows = { { k = "food" } } } end')(), False, "MAGE")
check(kinds(e) == "food,fire", "3e. a Mage: no pet rows", kinds(e))
e = mig(MG.eval('function() return { v = 2, rows = { { k = "food" } } } end')(), False, None)
check(kinds(e) == "food,fire", "3e2. the class not known yet: no pet rows", kinds(e))
e = mig(MG.eval('function() return { v = 2, reviveOff = true, rows = { { k = "food" } } } end')(), False, "HUNTER")
check(kinds(e) == "callpet,food,fire", "3f. Revive Pet removed by the player: not added back (Call Pet still is, on top)", kinds(e))
e = mig(MG.eval('function() return { v = 2, callOff = true, reviveOff = true, rows = { { k = "callpet" }, { k = "food" }, { k = "callpet" } } } end')(), False, "HUNTER")
check(kinds(e) == "callpet,food,fire", "3g. moved to the top: stays; a second Call Pet row dropped", kinds(e))
full = MG.eval('function() local r = {}; for i = 1, 15 do r[i] = { ids = { i } } end; r[16] = { k = "fire" }; return { v = 2, rows = r } end')()
check(kinds(mig(full, False, "HUNTER")).count("revive") == 0, "3h. a full list (16 rows shown): no pet row added", "")
plain = MG.eval('function() return OV.sbMigrate({ v = 2, rows = { { k = "revive" }, { k = "callpet" } } }, false) end')()
check(kinds(plain) == "revive,callpet", "3i. sbMigrate keeps the pet kinds (kinds, not malformed)", kinds(plain))
check('OV.sbPet(OV.sbFire(OV.sbMigrate(db.smartBuffs[k], mn), mn), OV.petClass(), mn)' in SRC, "3j. OV.sbdb adds the pet rows after the fire row", "")

so_ = re.search(r'(function OV\.sbOp\(col\).*?\nend)\n', SRC, re.S).group(1)
ak = re.search(r'(function OV\.sbAddKind\(kind\).*?\nend)\n', SRC, re.S).group(1)
TR = lupa.LuaRuntime(unpack_returned_tuples=True)
TR.execute('OV = {}; WC = {}\n' + mg + r"""
OV.SB_SEL0, OV.SB_OPS, OV.SB_MAX = 8, { remove = 24, up = 25, down = 26, add = 27, addor = 28, out = 29 }, 16
ACKS = {}
function OV.sbAck(op, ok, why) ACKS[#ACKS + 1] = { op = op, ok = ok, why = why } end
function OV.smartApply() end
function emit() end
function WC.push() end
function GetTime() return 100 end
MN = false
CLS = "HUNTER"
function OV.mannersOn() return MN end
function OV.petClass() return CLS end
DB = { rows = {} }
function OV.sbdb() return OV.sbPet(OV.sbFire(OV.sbMigrate(DB, MN), MN), CLS, MN) end
""" + so_ + '\n' + ak + r"""
function setRows(t) DB = { v = 2, rows = t, fireOff = true }; ACKS = {}; OV.sbPick = nil; OV.sbSel = nil end
function k2() local o = {}; for _, r in ipairs(DB.rows) do o[#o + 1] = r.k or ("b" .. table.concat(r.ids, "+")) end; return table.concat(o, ",") end
function taps(...) for _, c in ipairs({ ... }) do OV.sbOp(c) end; local a = ACKS[#ACKS]; return k2() .. (a and (" " .. tostring(a.ok) .. ":" .. tostring(a.why)) or "") end
""")
TR.execute('setRows({ { k = "food" }, { k = "revive" }, { k = "callpet" } })')
got = TR.eval('taps(9, 24)')
check(got.startswith("food,callpet ") and TR.eval('DB.reviveOff == true'), "3k. Revive Pet removed: gone, marked so it is not added back", got)
got = TR.eval('taps(9, 24)')
check(got.startswith("food ") and TR.eval('DB.callOff == true'), "3l. Call Pet removed the same", got)
got = TR.eval('taps(27, 12)')
check(got.startswith("food,revive true") and TR.eval('DB.reviveOff == nil'), "3m. Add then select cell + 4: Revive Pet back", got)
got = TR.eval('taps(27, 13)')
check(got.startswith("food,revive,callpet true") and TR.eval('DB.callOff == nil'), "3n. Add then select cell + 5: Call Pet back", got)
check(TR.eval('taps(27, 12)').endswith("false:already on the list"), "3o. Add it again: refused, said", "")
check(TR.eval('taps(9, 28)').endswith("false:not a buff row"), "3p. Or on a pet row: refused (buff rows only)", "")
TR.execute('CLS = "MAGE"; setRows({ { k = "food" } })')
got = TR.eval('taps(27, 12)')
check(got.endswith("false:no pet") and "revive" not in got, "3q. a class without pets: Add Revive Pet refused", got)

oc = block('SMARTY-ORDER-BEGIN', 'SMARTY-ORDER-END')
wk = block('SMARTY-WALK-BEGIN', 'SMARTY-WALK-END')
W = lupa.LuaRuntime(unpack_returned_tuples=True)
W.execute('OV = {}\n' + oc + '\n' + wk + r"""
F, R, C = { v = "food" }, { v = "revive" }, { v = "call" }
function walk(rows, due, mana) local st, k = OV.smartWalk(rows, due, mana); return st and (st.v .. ":" .. k) or false end
""")
walk = W.eval('walk')
lua = W.execute
std = 'return { { k = "food" }, { k = "drink" }, { k = "revive" }, { k = "callpet" } }'
def wdue(**k):
    return W.execute('return { ' + ', '.join('%s = %s' % (n, v) for n, v in k.items()) + ' }')
check(walk(lua(std), wdue(revive='R'), 100) == "revive:revive", "3r. the pet dead: Y revives it", "")
check(walk(lua(std), wdue(callpet='C'), 100) == "call:callpet", "3s. the pet away: Y calls it", "")
check(walk(lua(std), wdue(food='F', revive='R'), 100) == "food:food", "3t. food due above it: food first (the player's order)", "")
check(walk(lua('return { { k = "revive" }, { k = "food" } }'), wdue(food='F', revive='R'), 100) == "revive:revive", "3u. moved to the top: it wins", "")
check(walk(lua(std), wdue(), 100) is False, "3v. the pet out: nothing", "")

# ---------------------------------------------------------------- 4. the wiring
sa = SRC[SRC.index('function OV.smartApply()'):SRC.index('OV.smartF = CreateFrame("Frame")')]
check('OV.petStep(' in sa and 'due[' in sa, "4a. smartApply: the pet rows' step", "")
check('OV.petStep(' in sa and sa.index('if inCombat() then OV.smartPending = true; return end') < sa.index('OV.petStep('),
      "4b. never armed in combat (smartApply waits for the fight's end)", "")
ev = SRC[SRC.index('OV.smartF = CreateFrame("Frame")'):SRC.index('-- m127 TRACKING NEVER ON Y')]
check('"UNIT_PET"' in ev and 'unit == "pet"' in ev, "4c. re-evaluated when the pet comes / goes / dies (UNIT_PET, the pet's UNIT_HEALTH)", "")
ps = SRC[SRC.index('function OV.petStep('):SRC.index('-- m210 END')] if 'function OV.petStep(' in SRC and '-- m210 END' in SRC else ''
check(ps != '' and 'OV.petDue(' in ps, "4d. petStep: the due check", "")
for bad in ('SetBinding', 'SetCVar', 'CreateMacro', 'EditMacro', 'SaveBindings', 'CastSpellByName', 'CastSpellByID', 'CastSpell(',
            'PetDismiss', 'TargetUnit', 'SetAttribute'):
    check(ps != '' and bad not in (ps + (pet or '')), "4e. no protected / persistent call in the pet code: no " + bad, "")
check('typ = "pet"' in ps, "4f. the step: typ pet (the snippet's no-unit spell)", "")
doc = SRC[SRC.index('function OV.sbDoc()'):SRC.index('-- m72: the vitals DIAGNOSTIC')]
check('revive = ' in doc and 'callpet = ' in doc, "4g. sbDoc: the pet rows' pictures", "")
check('OV.petClass()' in doc, "4h. sbDoc: the pet kinds offered to a pet class only", "")
# m211: the game's "no pet" answer heard (UI_ERROR_MESSAGE: read only), held per character until a live pet is seen
ne = SRC[SRC.index('-- m211 NO PET'):SRC.index('-- m211 END')] if '-- m211 NO PET' in SRC and '-- m211 END' in SRC else ''
check(ne != '' and '"UI_ERROR_MESSAGE"' in ne and 'OV.petErrKind(' in ne and 'GetGameMessageInfo' in ne, "4i. the no-pet error heard (its id, else its text; m215: OV.petErrKind)", "")
for bad in ('SetBinding', 'SetCVar', 'CreateMacro', 'EditMacro', 'CastSpell', 'SetAttribute', 'UIErrorsFrame:'):
    check(ne != '' and bad not in ne, "4j. the error is only read: no " + bad, "")
check('OV.petM.none' in ps and 'none =' in ps and 'OV.petLook()' in ps, "4k. petStep: the no-pet mark (m215: this session's, OV.petM) goes into the due check, cleared by a live pet", "")

done()

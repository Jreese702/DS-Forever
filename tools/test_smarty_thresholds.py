"""Smart Y's Food / Water "% missing" (PadMap m212; the user: "On smart y food and water i want to be able to adjust the % missing"),
off-device, in Lua with the game stubbed:

- the pure choice (SMARTY-PICK block): Food due when MORE than the row's % of health is missing, Water the same for mana; the
  defaults (no value set) are the old rule exactly (20 % missing: under 80 %); 10 - 90 in steps of 10, anything else = the default;
  each row's value moves its own row only;
- the health MODEL (health is secret since 70790): each hidden hit = HIT_SHARE (6 %) of the max off the model, and a fight's hits once
  more at its end (OV.hitDrop: 6 % a hit, at most half) - so the % decides how many hits make food due;
- the edits (sbOp): Food / Water's row picked, then Or's cell (28: on a Food / Water row it is the "% missing" mode), then a select
  cell sel0 + n = (n + 1) * 10 % - kept per character with the list (foodAt / drinkAt; the default kept as nil); out of range refused;
- the wiring: smartState reads the values, the model's 1 s check and the why line use them, sbDoc sends them (miss, ops.level).

    python tools/test_smarty_thresholds.py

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


def func(name):
    m = re.search(r'(function ' + re.escape(name) + r'\(.*?\nend)\n', SRC, re.S)
    return m.group(1) if m else ''


def done():
    print('ALL PASS' if fails == 0 else '%d FAILED' % fails)
    sys.exit(1 if fails else 0)


# ---------------------------------------------------------------- 0. the tag
check('local PV = "m227"' in SRC and "m212 SMART Y'S % MISSING" in SRC and "m211 THE PET ROWS ON TOP" in SRC,
      "0. PadMap's tag m212 (m211's note kept)")

# ---------------------------------------------------------------- 1. the choice at and around each threshold
P = lupa.LuaRuntime(unpack_returned_tuples=True)
P.execute('OV = {}\n' + block('SMARTY-PICK-BEGIN', 'SMARTY-PICK-END'))
pick = P.eval('OV.smartPick')
ITEMS = [{"id": 117, "kind": "food", "sell": 1, "minLv": 1, "n": 4}, {"id": 159, "kind": "drink", "sell": 1, "minLv": 1, "n": 5}]


def due(want, hp=100, mp=100, hpMax=100, mpMax=100, foodAt=None, drinkAt=None):
    t = {"hp": hp, "hpMax": hpMax, "mp": mp, "mpMax": mpMax, "level": 10, "items": P.table_from([P.table_from(i) for i in ITEMS])}
    if foodAt is not None:
        t["foodAt"] = foodAt
    if drinkAt is not None:
        t["drinkAt"] = drinkAt
    r = pick(P.table_from(t), want)
    if isinstance(r, tuple):
        r = r[0]
    return r is not None


# the defaults: unchanged (the old 80 % rule)
check(due("food", hp=79) and not due("food", hp=80), "1a. default Food: 21 % missing due, 20 % not (the old < 80 %)")
check(due("drink", mp=79) and not due("drink", mp=80), "1b. default Water: the same on mana")
check(P.eval('OV.MISS_DEF') == 20, "1c. the default is 20 % missing", P.eval('OV.MISS_DEF'))
for pct in range(10, 100, 10):
    left = 100 - pct
    check(due("food", hp=left - 1, foodAt=pct) and not due("food", hp=left, foodAt=pct) and not due("food", hp=left + 1, foodAt=pct),
          "1d. Food at %d %% missing: due at %d %% health, not at %d / %d" % (pct, left - 1, left, left + 1))
    check(due("drink", mp=left - 1, drinkAt=pct) and not due("drink", mp=left, drinkAt=pct) and not due("drink", mp=left + 1, drinkAt=pct),
          "1e. Water at %d %% missing: due at %d %% mana, not at %d / %d" % (pct, left - 1, left, left + 1))
# a big pool, no rounding drift: 30 % of 4123
check(due("food", hp=2886, hpMax=4123, foodAt=30) and not due("food", hp=2887, hpMax=4123, foodAt=30),
      "1f. 30 % of 4123: 2886 due (1237 missing), 2887 not (exact, no float drift)")
# each row its own value
check(not due("drink", mp=85, foodAt=10) and due("food", hp=85, foodAt=10) and not due("food", hp=85), "1g. Food's value never moves Water (and back)")
check(not due("drink", mp=60, drinkAt=50) and due("drink", mp=49, drinkAt=50) and not due("food", hp=85, drinkAt=10) and due("drink", mp=85, drinkAt=10),
      "1h. Water's value never moves Food")
# out of range / not a step: the default
for bad in (0, 5, 25, 95, 100, -10, "30"):
    check(due("food", hp=79, foodAt=bad) and not due("food", hp=80, foodAt=bad), "1i. a bad value (%r): the default" % (bad,))
mo = P.eval('OV.missOf') or (lambda x: None)
check([mo(x) for x in (None, 10, 90, 15, 100)] == [20, 10, 90, 20, 20], "1j. OV.missOf: nil / off-step / out of range -> 20",
      [mo(x) for x in (None, 10, 90, 15, 100)])
# no mana pool: Water never, whatever the value
check(not due("drink", mp=0, mpMax=0, drinkAt=10), "1k. no mana pool: Water never")
# the old food-then-drink order (no [want]) follows the values too
r = pick(P.table_from({"hp": 75, "hpMax": 100, "mp": 75, "mpMax": 100, "level": 10, "foodAt": 30, "drinkAt": 20,
                       "items": P.table_from([P.table_from(i) for i in ITEMS])}))
check(isinstance(r, tuple) and r[1] == "drink", "1l. the fixed order: Food at 30 (75 % health: not due), Water at 20 (75 %: due)", r and r[1])

# ---------------------------------------------------------------- 2. Food on the MODEL (health secret): hits -> % missing
H = lupa.LuaRuntime(unpack_returned_tuples=True)
H.execute('OV = {}\n' + block('SMARTY-MODEL-BEGIN', 'SMARTY-MODEL-END') + '\n' + block('SMARTY-PICK-BEGIN', 'SMARTY-PICK-END'))
hs = re.search(r'OV\.HIT_SHARE = ([0-9.]+)', SRC)
check(hs is not None and float(hs.group(1)) == 0.06, "2a. a hidden hit is still 6 % of the max (HIT_SHARE)", hs and hs.group(1))
hd = re.search(r'(OV\.HIT_PCT, OV\.HIT_CAP = .*?\nfunction OV\.hitDrop\(hits\).*?\nend)\n', SRC, re.S)
H.execute((hd.group(1) if hd else '') + r"""
function GetTime() return 0 end
ITEMS = { { id = 117, kind = "food", sell = 1, minLv = 1, n = 4 } }
-- [hits] hidden hits on a 271 max (the game's rule: round(max * HIT_SHARE) each), then Food's due at [at] % missing
function afterHits(hits, at)
  local m = OV.hmNew(271, 0, 0)
  for i = 1, hits do OV.hmWound(m, math.floor(m.hpMax * 0.06 + 0.5), 0) end
  return OV.smartPick({ hp = m.hp, hpMax = m.hpMax, mp = 0, mpMax = 0, level = 10, items = ITEMS, foodAt = at }, "food") ~= nil
end
-- a fight's [hits] at its end on a model that saw none (OV.hitDrop: 6 % a hit, at most half)
function afterFight(hits, at)
  OV.HM = OV.hmNew(1000, 0, 0)
  OV.hitDrop(hits)
  return OV.smartPick({ hp = OV.HM.hp, hpMax = OV.HM.hpMax, mp = 0, mpMax = 0, level = 10, items = ITEMS, foodAt = at }, "food") ~= nil
end
""")
ah, af = H.eval('afterHits'), H.eval('afterFight')
# 16 a hit on 271: 3 hits = 48 (17.7 %), 4 = 64 (23.6 %), 5 = 80 (29.5 %), 6 = 96 (35.4 %), 8 = 128 (47.2 %), 9 = 144 (53.1 %)
check(not ah(3, None) and ah(4, None), "2b. default (20 %): 3 hits not yet, the 4th makes Food due (as before m212)")
check(not ah(5, 30) and ah(6, 30), "2c. Food at 30 %: 5 hits not yet, the 6th")
check(not ah(8, 50) and ah(9, 50), "2d. Food at 50 %: 8 hits not yet, the 9th")
check(not ah(1, 10) and ah(2, 10), "2e. Food at 10 %: the 2nd hit")
check(not ah(15, 90) and ah(16, 90), "2f. Food at 90 %: the 16th hit")
# the fight's end: hits off the model once (6 % a hit, at most half)
check(not af(3, None) and af(4, None), "2g. after a fight, default: 4 hits (24 %) due, 3 (18 %) not")
check(not af(5, 30) and af(6, 30), "2h. after a fight at 30 %: 6 hits (36 %) due, 5 (30 %: not MORE than 30) not")
check(af(20, 40) and not af(20, 50), "2i. the fight's end counts half at most: due at 40 %, never by itself at 50 % or more")

# ---------------------------------------------------------------- 3. the edits: pick the row, Or's cell, then the value's select cell
mg = block('SB-MIGRATE-BEGIN', 'SB-MIGRATE-END')
TR = lupa.LuaRuntime(unpack_returned_tuples=True)
TR.execute('OV = {}; WC = {}\n' + mg + '\n' + block('SMARTY-PICK-BEGIN', 'SMARTY-PICK-END') + r"""
OV.SB_SEL0, OV.SB_OPS, OV.SB_MAX = 8, { remove = 24, up = 25, down = 26, add = 27, addor = 28, out = 29, level = 28 }, 16
OV.SB_KINDS = { "food", "drink", "manners", "fire", "revive", "callpet" }
ACKS = {}
APPLIED = 0
function OV.sbAck(op, ok, why) ACKS[#ACKS + 1] = { op = op, ok = ok, why = why } end
function OV.smartApply() APPLIED = APPLIED + 1 end
function emit() end
function WC.push() end
NOW = 100
function GetTime() return NOW end
function OV.mannersOn() return false end
function OV.petClass() return "HUNTER" end
DB = { rows = {} }
function OV.sbdb() return OV.sbPet(OV.sbFire(OV.sbMigrate(DB, false), false), "HUNTER", false) end
""" + func('OV.sbOp') + '\n' + func('OV.sbAddKind') + '\n' + func('OV.sbSetMiss') + '\n' + func('OV.sbMiss') + r"""
OV.sbMiss = OV.sbMiss or function() return nil end   -- (before m212: none; the checks fail, not crash)
function setRows(t) DB = { v = 2, rows = t, fireOff = true, reviveOff = true, callOff = true }; ACKS = {}; OV.sbPick = nil; OV.sbSel = nil; APPLIED = 0 end
function k2() local o = {}; for _, r in ipairs(DB.rows) do o[#o + 1] = r.k or ("b" .. table.concat(r.ids, "+")) end; return table.concat(o, ",") end
function taps(...) for _, c in ipairs({ ... }) do OV.sbOp(c) end; local a = ACKS[#ACKS]; return k2() .. (a and (" " .. tostring(a.op) .. ":" .. tostring(a.ok) .. ":" .. tostring(a.why)) or "") end
""")
check(func('OV.sbSetMiss') != '' and func('OV.sbMiss') != '', "3a. OV.sbSetMiss / OV.sbMiss exist")
TR.execute('setRows({ { k = "food" }, { k = "drink" }, { ids = { 1459 } } })')
got = TR.eval('taps(8, 28, 10)')                                       # Food's row, the mode, sel0 + 2 = 30 %
check(got == "food,drink,b1459 level:true:nil" and TR.eval('DB.foodAt') == 30 and TR.eval('DB.drinkAt') is None,
      "3b. Food: row 1, Or's cell, sel0 + 2 -> 30 % missing (kept in the list's entry), rows unchanged", (got, TR.eval('DB.foodAt')))
check(TR.eval('APPLIED') >= 1, "3c. Smart Y re-decided at once")
got = TR.eval('taps(9, 28, 16)')                                       # Water's row, sel0 + 8 = 90 %
check(got.endswith("level:true:nil") and TR.eval('DB.drinkAt') == 90 and TR.eval('DB.foodAt') == 30, "3d. Water: 90 %, Food kept", got)
got = TR.eval('taps(8, 28, 8)')
check(TR.eval('DB.foodAt') == 10, "3e. 10 % (sel0 + 0)", TR.eval('DB.foodAt'))
TR.eval('taps(8, 28, 9)')
check(TR.eval('DB.foodAt') is None, "3f. back to 20 %: the default kept as nil (the entry stays clean)", TR.eval('DB.foodAt'))
check(TR.eval('(OV.sbMiss(DB))') == 20 and TR.eval('select(2, OV.sbMiss(DB))') == 90, "3g. OV.sbMiss: the entry's two values")
got = TR.eval('taps(8, 28, 17)')                                      # sel0 + 9 = 100 %: never
check(got.endswith("level:false:10 to 90") and TR.eval('DB.foodAt') is None, "3h. out of range (100 %): refused, said", got)
got = TR.eval('taps(10, 28)')
check(TR.eval('OV.sbPick and OV.sbPick.op') == "or", "3i. Or's cell on a BUFF row: still the Or mode", got)
TR.execute('setRows({ { k = "food" }, { k = "fire" } })')
got = TR.eval('taps(9, 28)')
check(got.endswith("or:false:not a buff row"), "3j. on another kind row (fire): refused as before", got)
TR.execute('setRows({ { k = "drink" }, { k = "food" } })')
TR.execute('OV.sbOp(9); OV.sbOp(28); NOW = 103; OV.sbOp(12); NOW = 100')
check(TR.eval('DB.foodAt') is None and TR.eval('OV.sbSel and OV.sbSel.row') == 5, "3k. a value cell more than 2 s late: a plain row select, no change")
TR.execute('setRows({ { k = "drink" }, { k = "food" } })')
TR.eval('taps(9, 28, 12)')
check(TR.eval('DB.foodAt') == 50 and TR.eval('DB.drinkAt') is None, "3l. Food moved below Water: its own row (2nd) still sets Food", TR.eval('DB.foodAt'))
TR.execute('setRows({ { k = "food" } })')
TR.execute('DB.foodAt = 40')
TR.eval('taps(8, 24)')
check(TR.eval('k2()') == "" and TR.eval('DB.foodAt') == 40, "3m. Food removed: its value kept (Add brings it back as it was)")
check('wants' not in func('OV.sbSetMiss'), "3n. sbSetMiss: no spell follows")
ws = re.search(r'WC\.smartYWants = function\(\)(.*?)end\n', SRC)
check(ws is not None and '"level"' in ws.group(1), "3o. the % mode never claims the Spellbook's spell taps (smartYWants)", ws and ws.group(1))

# ---------------------------------------------------------------- 4. the wiring
st = func('OV.smartState')
check('OV.sbMiss(' in st and 'foodAt' in st and 'drinkAt' in st, "4a. smartState: the row values into the choice")
hm = func('OV.hmStep')
check('* 0.8' not in hm and 'OV.sbMiss(' in hm, "4b. the model's 1 s check: the rows' values (no fixed 80 %)")
why = func('OV.smartWhy')
check('< 80' not in why and '>= 80' not in why and 'missOf(' in why, "4c. the why line: the rows' values")
doc = SRC[SRC.index('function OV.sbDoc()'):SRC.index('-- m72: the vitals DIAGNOSTIC')]
check('miss = ' in doc and 'OV.sbMiss(' in doc, "4d. sbDoc sends both values (miss)")
check(re.search(r'OV\.SB_OPS = [^{\n]*\{[^}]*level = 28', SRC) is not None, "4e. ops.level = 28 (Or's cell) for the app")
check('OV.MISS_MIN, OV.MISS_MAX, OV.MISS_STEP = 10, 90, 10' in SRC, "4f. 10 to 90 in steps of 10")
for bad in ('SetBinding', 'SetCVar', 'CreateMacro', 'EditMacro', 'SaveBindings', 'CastSpell', 'SetAttribute', 'RunMacro'):
    check(bad not in func('OV.sbSetMiss') + func('OV.sbMiss'), "4g. the new code only keeps a number: no " + bad)

done()

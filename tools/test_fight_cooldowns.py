"""A FIGHT'S OWN COOLDOWN COUNTS AGAINST THE GAME'S WORD (the review of test 1690, 2026-12-22; ActionBar tcd2's `trigcd`, PadMap m250's
`facecd`), off-device: the REAL Safety, TapPad, ActionBar, Book, PadMap and PadTabCtl under tools/wowstub.py's game, loaded in the game's order.

    python -B tools/test_fight_cooldowns.py

In a fight the game hides a cooldown's times, so the add-on counts a learned length itself. The game still says two plain things: whether the
spell cools, and whether it is only the global cooldown (it names the longer of the two). Proves, for X's In combat spell (facecd), an In combat
spell on ZL and a slot of the game's own on ZR (trigcd):
  1 an ordinary cooldown runs to its end, other casts' global cooldowns in between, also in its last moment;
  2 a server that is late (the cast landed, "not cooling" for 1.3 s) does not wipe it;
  3 a cooldown the game ends early (a reset, a charge left, a length a talent had shortened) is over here too: at the next word of the game,
    and in a busy fight, where every look finds the global cooldown running, within two casts;
  4 a spell that is only on the In combat tab has its length in the FIRST fight, with no cooldown event before it and while the router's fight
    switch is still off at the fight's edge; the tooltips are read a few at a time out of fights, never at the edge, never in a fight; a talent
    asks for them again;
  5 a form (a stance) with its own spell on the button and back: the count goes on from its own start, not from the full length, and it is there
    (and the other form's gone) at the form change itself, not at the game's next cooldown event;
  6 a cooldown on hold until its buff is used up (Nature's Swiftness) stays shown - the spell can't be cast - and starts anew when it really starts;
  7 the hold circle, the In melee spell and the tap-to-cast bar go by the same rules;
  8 a talent changed a moment before a fight: the lengths known before still count.
Nothing raised, no trace. Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa            # noqa: E402
from wowstub import ADDONS, GAME          # noqa: E402

FOLDER = os.environ.get("ADDONS_UNDER_TEST") or ADDONS        # (another copy of the add-ons, to see the checks fail on it)
FORMS = open(os.path.join(HERE, "test_form_fight.py"), encoding="utf-8").read()
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", FORMS, re.S).group(1)
HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", open(os.path.join(HERE, "test_party.py"), encoding="utf-8").read(), re.S).group(1)
fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# CDS[spell id] = { start, length }, GCDT = the global cooldown's; their times are secret in a fight, the two flags never. TIP = a tooltip's seconds
GAMEBARS = r'''
SMT, RAISED = {}, 0
local function E() RAISED = RAISED + 1; error("a secret refused") end
for _, k in ipairs({ "__eq", "__lt", "__le", "__index", "__newindex", "__concat", "__len", "__call", "__add", "__sub", "__mul", "__div", "__unm", "__tostring" }) do SMT[k] = E end
function SECRET() return setmetatable({}, SMT) end
function issecretvalue(v) return rawequal(v, SECRETV) or (type(v) == "table" and rawequal(getmetatable(v), SMT)) end
CDS, GCDT, ACT, HOLD = {}, nil, {}, {}
local function rd(id)
    local c = id and CDS[id] or nil
    local own = c and NOW < c[1] + c[2] - 1e-9 and c or nil
    local g = GCDT and NOW < GCDT[1] + GCDT[2] - 1e-9 and GCDT or nil
    local pick, isg = own, false
    if g and (not own or own[1] + own[2] < g[1] + g[2]) then pick, isg = g, true end
    local s = COMBAT
    if HOLD[id] and not g then return { isActive = false, isOnGCD = false, isEnabled = false, startTime = s and SECRET() or 0, duration = s and SECRET() or 0 } end
    if not pick then return { isActive = false, isOnGCD = false, isEnabled = not HOLD[id], startTime = s and SECRET() or 0, duration = s and SECRET() or 0 } end
    return { isActive = true, isOnGCD = isg, isEnabled = not HOLD[id], startTime = s and SECRET() or pick[1], duration = s and SECRET() or pick[2] }
end
function GetActionInfo(s) local id = ACT[s]; if id then return "spell", id end; local a = ACTIONINFO[s]; if a then return a[1], a[2] end end
function HasAction(s) return ACT[s] ~= nil end
function IsUsableAction() return true, false end
function IsActionInRange() return nil end
function IsCurrentAction() return false end
function IsAutoRepeatAction() return false end
function IsEquippedAction() return false end
function IsConsumableAction() return false end
function IsStackableAction() return false end
C_ActionBar = { GetActionCooldown = function(s) return rd(ACT[s]) end, GetActionCharges = function() return nil end }
C_Spell.GetSpellCooldown = function(id) return rd(id) end
C_Spell.IsSpellUsable = function() return true, false end
C_Spell.IsSpellHarmful = function() return true end
C_Spell.IsCurrentSpell = function() return false end
C_Spell.IsAutoRepeatSpell = function() return false end
C_Spell.GetSpellInfo = function(id) return SPELLNAME[id] and { name = SPELLNAME[id], iconID = 130000 + id, spellID = id, castTime = 0, maxRange = 5 } or nil end
C_SpellActivationOverlay = { IsSpellOverlayed = function() return false end }
SPELL_RECAST_TIME_SEC, SPELL_RECAST_TIME_MIN = "%.3g sec cooldown", "%.3g min cooldown"
TIP, ASKED = {}, {}
C_TooltipInfo = { GetSpellByID = function(id)
    ASKED[#ASKED + 1] = { id = id, t = NOW, combat = COMBAT, edge = EDGE }
    if COMBAT then return { lines = { { leftText = "?" }, { leftText = SECRET() } } } end
    return { lines = { { leftText = SPELLNAME[id] or "?" }, { leftText = "Instant", rightText = TIP[id] and (TIP[id] .. " sec cooldown") or nil } } }
end }
local function bar(first)
    local b = { actionButtons = {} }
    for p = 1, 8 do
        local s = first + p - 1
        b.actionButtons[p] = { action = s, IsEnabled = function() return true end, GetID = function() return s end, GetName = function() return "B" .. s end }
    end
    b.IsBarActivelyOverridingActionBar = function() return false end
    return b
end
local PU = GamepadMainActionBarFrame.PageUnit
PU.actionBars = { topBar = bar(1), leftBar = bar(13), rightBar = bar(25), bottomBar = bar(37) }
PU.GetCurrentPage = function() return 1 end
PU.GetActiveBar = function() return PU.actionBars.topBar end
GamepadMainActionBarFrame.IsShown = function() return true end
GamepadMainActionBarFrame.GetAlpha = function() return 1 end
GamepadMainActionBarFrame.SetAlpha = function() end
GamepadMainActionBarFrame.HookScript = function() end
GamepadSharedUtility = { InputBindingManager = { IsOnlyCoreBindingSetActive = function() return true end } }
SPELLNAME[7384], SPELLNAME[5277], SPELLNAME[78], SPELLNAME[355] = "Overpower", "Evasion", "Heroic Strike", "Taunt"
TIP[7384], TIP[5277], TIP[355] = 5, 20, 10
-- the edge of a fight as the real client has it: UnitAffectingCombat true, the lockdown a moment later, handlers in the order they registered
UACV, EDGE = nil, false
function UnitAffectingCombat() if UACV ~= nil then return UACV end return COMBAT end
function pull() UACV = true; EDGE = true; fire("PLAYER_REGEN_DISABLED"); EDGE = false; COMBAT = true; driveAll(); UACV = nil; runTimers(NOW + 0.3) end
function over() COMBAT = false; fire("PLAYER_REGEN_ENABLED"); driveAll(); runTimers(NOW + 1) end
function look() fire("SPELL_UPDATE_COOLDOWN") end
function cast(id, d) fire("UNIT_SPELLCAST_SUCCEEDED", "player", "g", id); GCDT = { NOW, 1.5 }; if d then CDS[id] = { NOW, d } end
    look(); runTimers(NOW + 0.2); look() end
function gcd() GCDT = { NOW, 1.5 }; look() end
'''
AFTER = r'''
WowCompanion.spellsStorageFor = function(page, set, pos) return (page - 1) * 48 + (set - 1) * 12 + pos end
for s, id in pairs(ACT) do ACTIONINFO[s] = { "spell", id } end
function T_AURA() end
AT = {}
do
    local s = WowCompanion.send
    WowCompanion.send = function(j) if type(j) == "string" then for _, w in ipairs({ "trigcd", "facecd", "holdcd", "castcd" }) do if j:find('"type":"' .. w .. '"', 1, true) then AT[w] = NOW end end end; return s(j) end
end
function shift(n) FORM = n; driveAll(); fire("UPDATE_SHAPESHIFT_FORM"); fire("UPDATE_BONUS_ACTIONBAR"); runTimers(NOW + 1) end
'''
WARRIOR = r'''
CLASS = "WARRIOR"; FORMS = {}
BOOK = { 7384, 5277, 78, 355 }                    -- book slots 1-4
ACT[13], ACT[14], ACT[25], ACT[26] = 78, 78, 5277, 78       -- ZL's Left and Up, ZR's Left (Evasion) and Up
'''


def boot(pre=''):
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(EXTRA)
    L.execute(GAMEBARS)
    if pre:
        L.execute(pre)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for addon, f in (("WowCompanion", "Safety.lua"), ("WowCompanion", "TapPad.lua"), ("WowCompanion", "ActionBar.lua"), ("WowCompanionSpells", "Book.lua"),
                     ("WowCompanionSpells", "PadMap.lua"), ("WowCompanionSpells", "PadTabCtl.lua")):
        load(open(os.path.join(FOLDER, addon, f), encoding="utf-8").read(), "@" + f)(addon)
    L.execute(HELPERS)
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
    L.execute(AFTER)
    L.execute('driveAll(); WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    return L


def shown(L, typ, key, part="k"):
    """what the app has now for [key] of the last [typ] document: (length, left, only the global cooldown), None = nothing"""
    last = None
    for i in range(int(L.eval('#SENT')), 0, -1):
        s = L.eval('SENT[%d]' % i)
        if isinstance(s, str) and '"type":"%s"' % typ in s:
            last = json.loads(s)
            break
    e = ((last or {}).get(part) or {}).get(key)
    if not e:
        return None
    left = e["l"] - (L.eval("NOW") - (L.eval('AT["%s"]' % typ) or 0))
    return (e["d"], round(left, 2), bool(e.get("g"))) if left > 0 else None


PLACES = (("facecd", "5", "X's In combat spell"), ("trigcd", "lt3", "an In combat spell on ZL"), ("trigcd", "rt1", "ZR's own slot"))


def own(L, left, length=20):
    """all three count [length] with [left] to go (and it is not the global cooldown)"""
    got = [shown(L, t, k) for t, k, _ in PLACES]
    return all(g is not None and abs(g[0] - length) < 1e-6 and abs(g[1] - left) < 0.35 and not g[2] for g in got), got


def none(L):
    """no own cooldown on any of the three (the global one may run)"""
    got = [shown(L, t, k) for t, k, _ in PLACES]
    return all(g is None or g[2] for g in got), got


def fight():
    """Evasion (20 s) as X's In combat spell, as ZL's Right's and on ZR's own slot; its length known; in a fight"""
    L = boot(WARRIOR)
    L.execute("WowCompanion.padMap.putCombatFace(5, 2); WowCompanion.padMap.putCombat(1, 2, 3, 2); runTimers(NOW + 20)")
    L.execute("pull(); runTimers(NOW + 1)")
    return L


def clean(L, name):
    e = list(L.eval("ERRS").values())[:2]
    check(e == [] and L.eval("RAISED") == 0 and not L.eval("WowCompanion.hudErrors > 0") and L.eval("#SPY") == 0 and L.eval("#VIOL") == 0,
          name + ": no error, no secret touched, no trace", (e, L.eval("RAISED"), L.eval("WowCompanion.hudLastError"), L.eval("SPY[1]"), L.eval("VIOL[1]")))


# ================================================================ 1. an ordinary cooldown
L = fight()
L.execute("cast(5277, 20)")
check(own(L, 19.8)[0], "1. the cast lands: 20 s from now on X, on ZL and on ZR", own(L, 19.8)[1])
for t in (2.0, 4.0, 5.5):
    L.execute("runTimers(NOW + %s); gcd(); runTimers(NOW + 0.2); look()" % (2.0 if t == 2.0 else 1.8 if t == 4.0 else 1.3))
check(own(L, 14.1)[0], "1. other casts in between change nothing", own(L, 14.1)[1])
L.execute("runTimers(NOW + 13); gcd(); runTimers(NOW + 0.1); look()")
check(own(L, 1.0)[0], "1. a cast in its last second: the game names the longer global cooldown, the count stands", own(L, 1.0)[1])
L.execute("runTimers(NOW + 1.3); look(); runTimers(NOW + 1); look()")
check(none(L)[0], "1. at its end it is over", none(L)[1])
clean(L, "1")

# ================================================================ 2. a late server
L = fight()
L.execute('gcd(); runTimers(NOW + 0.3); fire("UNIT_SPELLCAST_SUCCEEDED", "player", "g", 5277); look()')
L.execute("runTimers(NOW + 1.3); look()")
check(own(L, 18.7)[0], "2. the cast landed, the game says \"not cooling\" 1.3 s later: it stands", own(L, 18.7)[1])
L.execute("CDS[5277] = { NOW, 20 }; look(); runTimers(NOW + 5); look()")
check(own(L, 13.7, 20)[0], "2. ... and goes on when the game's own comes", own(L, 13.7)[1])

# ================================================================ 3. a cooldown that ends early
L = fight()
L.execute("cast(5277, 20); runTimers(NOW + 3.8); look()")
check(own(L, 16.0)[0], "3. four seconds in: 16 to go", own(L, 16.0)[1])
L.execute("CDS[5277] = nil; look()")
check(none(L)[0], "3. reset: over at the game's next word", none(L)[1])
L.execute("runTimers(NOW + 3); cast(5277, 20)")
check(own(L, 19.8)[0], "3. cast again: a new 20 s, nothing left of the old count", own(L, 19.8)[1])
clean(L, "3")
L = fight()
L.execute("cast(5277, 20)")
for i in range(8):                                                    # a cast every 1.5 s: no look finds the game without its global cooldown
    L.execute("runTimers(NOW + 1.3); " + ("CDS[5277] = nil; " if i == 2 else "") + "gcd(); runTimers(NOW + 0.2); look()")
    if i == 1:
        check(own(L, 16.8)[0], "3. a busy fight, before the reset: counted on", own(L, 16.8)[1])
    if i == 4:
        check(none(L)[0], "3. ... after it: gone within two casts, though \"not cooling\" was never said", none(L)[1])
check(none(L)[0], "3. ... and stays gone", none(L)[1])

# ================================================================ 4. a spell that is only on the In combat tab
L = boot(WARRIOR)
L.execute("ASKED = {}; WowCompanion.padMap.putCombat(1, 2, 3, 1); WowCompanion.padMap.putCombatFace(6, 3)")      # Overpower; Y fights with Heroic Strike
L.execute('fire("SPELLS_CHANGED"); runTimers(NOW + 8)')                # out of a fight, no cooldown event at all
asked = [(a["id"], a["t"], bool(a["combat"]), bool(a["edge"])) for a in L.eval("ASKED").values()]
mine = [a for a in asked if a[0] == 7384]
per = {}
for a in asked:
    per[a[1]] = per.get(a[1], 0) + 1
check(L.eval("WowCompanion.trigCd.tips[7384]") == 5, "4. its tooltip is read out of the fight", (mine, L.eval("WowCompanion.trigCd.tips[7384]")))
# (ActionBar reads at most 4 a look; the tap-to-cast bar's and PadMap's own reads are theirs)
check(max(per.values()) <= 8, "4. a few at a time: at most a handful in one moment", per)
n = len(asked)
L.execute("pull()")
edge = [a for a in L.eval("ASKED").values() if a["edge"]]
check(edge == [], "4. nothing read in the fight's first frame", len(edge))
L.execute("runTimers(NOW + 2); cast(7384, 5)")
e = shown(L, "trigcd", "lt3")
check(e is not None and e[0] == 5 and abs(e[1] - 4.8) < 0.3 and not e[2], "4. the first cast in the first fight: its 5 s", e)
check(not [a for a in L.eval("ASKED").values() if a["combat"]], "4. no tooltip asked for in the fight")
L.execute('runTimers(NOW + 6); look(); over(); ASKED = {}; TIP[7384] = 4; fire("SPELLS_CHANGED"); runTimers(NOW + 8)')
check(L.eval("WowCompanion.trigCd.tips[7384]") == 4, "4. a talent made it shorter: asked again by itself", L.eval("WowCompanion.trigCd.tips[7384]"))
clean(L, "4")

# ================================================================ 5. another form's spell on the button, and back (a Druid; Cat Form = form 2)
L = boot('TIP[1082], TIP[5221], TIP[6807] = 10, 12, 6')               # Claw 10 s, Shred 12 s, Maul 6 s
CAT, BEAR = 768, 5487
for form, pos, book, st in ((CAT, 5, 3, 1), (CAT, 5, 2, 3), (BEAR, 5, 4, 1), (BEAR, 5, 4, 3)):
    assert L.eval("WowCompanion.padMap.putCombatForm(%d, %d, %d, %d)" % (form, pos, book, st)) is True
L.execute("shift(2); runTimers(NOW + 20); pull(); runTimers(NOW + 1)")
L.execute("cast(1082, 10); runTimers(NOW + 1.6); cast(5221, 12)")
a, b = shown(L, "facecd", "5"), shown(L, "trigcd", "rt5")
check(a and b and a[0] == 10 and b[0] == 12, "5. Cat Form: X's Claw and ZR + X's Shred count", (a, b))
L.execute("runTimers(NOW + 0.2); shift(1)")                           # about 3 s after Claw; no cooldown event of the game's yet
a, b = shown(L, "facecd", "5"), shown(L, "trigcd", "rt5")
check((a is None or a[0] != 10) and (b is None or b[0] != 12), "5. Bear Form: its own Maul is there, not cooling - at once, with no cooldown event", (a, b))
L.execute("look(); runTimers(NOW + 3); shift(2)")
want = [(L.eval("CDS[1082][1] + 10 - NOW")), (L.eval("CDS[5221][1] + 12 - NOW"))]
a, b = shown(L, "facecd", "5"), shown(L, "trigcd", "rt5")
check(a is not None and a[0] == 10 and abs(a[1] - want[0]) < 0.3 and b is not None and b[0] == 12 and abs(b[1] - want[1]) < 0.3,
      "5. back in Cat Form: both counts are there at once, with no cooldown event", (a, b, want))
L.execute("look(); runTimers(NOW + 0.1); look()")
want = [(L.eval("CDS[1082][1] + 10 - NOW")), (L.eval("CDS[5221][1] + 12 - NOW"))]
a, b = shown(L, "facecd", "5"), shown(L, "trigcd", "rt5")
check(a is not None and a[0] == 10 and abs(a[1] - want[0]) < 0.3, "5. ... and stay right at the game's next word: X's Claw", (a, want[0]))
check(b is not None and b[0] == 12 and abs(b[1] - want[1]) < 0.3, "5. ... ZR + X's Shred too", (b, want[1]))
L.execute("runTimers(NOW + 0.3); shift(1); CDS[1082], CDS[5221] = nil, nil; runTimers(NOW + 1); shift(2); look(); runTimers(NOW + 1); look()")
a, b = shown(L, "facecd", "5"), shown(L, "trigcd", "rt5")
check((a is None or a[2]) and (b is None or b[2]), "5. reset while the bear had the button: nothing when it is back", (a, b))
clean(L, "5")

# ================================================================ 6. on hold until a buff is used up (Nature's Swiftness): it can't be cast, its real count comes later
L = fight()
L.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "player", "g", 5277); HOLD[5277] = true; gcd(); runTimers(NOW + 5); look()')
check(own(L, 15.0)[0], "6. five seconds on hold: still shown as cooling (it can't be cast)", own(L, 15.0)[1])
L.execute("runTimers(NOW + 3); HOLD[5277] = nil; CDS[5277] = { NOW, 20 }; look(); runTimers(NOW + 0.2); look()")
check(own(L, 19.8)[0], "6. the buff is used: the real cooldown from its start", own(L, 19.8)[1])
clean(L, "6")

# ================================================================ 7. the hold circle, the In melee face and tap to cast go by the same rule
L = boot(WARRIOR)
PM = "WowCompanion.padMap"
put = (L.eval('(' + PM + '.putHold(1, 1, 8, "spell", 2, "combat"))'), L.eval('(' + PM + '.putCombatFace(6, 3))'),
       L.eval('(' + PM + '.putSwap(1, 1, 6, "spell", 2, "combat"))'))
L.execute('WowCompanion.castBarPick(1); NOW = NOW + 0.3; WowCompanion.castBarSpell(5277); runTimers(NOW + 20); pull(); runTimers(NOW + 1)')
MORE = (("holdcd", "bare:8", "k"), ("holdcd", "bare:6", "x"), ("castcd", "1", "k"))
L.execute("cast(5277, 20); runTimers(NOW + 3.8); look()")
got = [shown(L, *m) for m in MORE]
check(all(g is not None and g[0] == 20 and abs(g[1] - 16) < 0.35 for g in got), "7. A's hold circle, Y's In melee spell and tap to cast count too", (put, got))
L.execute("CDS[5277] = nil; look()")
got = [shown(L, *m) for m in MORE]
check(all(g is None or g[2] for g in got), "7. ... and are over at the game's word when it is reset", got)
clean(L, "7")

# ================================================================ 8. a talent changed a moment before the fight: the lengths known before still count
L = boot(WARRIOR)
L.execute("WowCompanion.padMap.putCombat(1, 2, 3, 1); WowCompanion.padMap.putCombatFace(6, 3); runTimers(NOW + 20)")
L.execute('fire("SPELLS_CHANGED"); runTimers(NOW + 0.1); pull(); runTimers(NOW + 1); cast(7384, 5)')
e = shown(L, "trigcd", "lt3")
check(e is not None and e[0] == 5, "8. SPELLS_CHANGED, then a fight at once: Overpower still has its 5 s", e)
clean(L, "8")

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

"""THE TAP-TO-CAST BAR'S CAST FEEDBACK (WowCompanion/ActionBar.lua cb18; the 1545 hunter: "After using rapid fire from my in combat tap
to cast it did not show the cooldown, and it was not even obvious that the spell had been cast. For others there's no like low mana
indicator or casting indicator"), off-device: the REAL TapPad and the REAL cast-bar block of ActionBar.lua (CASTBAR-BEGIN .. CASTBAR-END)
under tools/wowstub.py's stubbed game (a fight's cooldown times are secrets: SECRETV raises on any compare), Lua 5.1 as the game's.

    python -B tools/test_castbar_feedback.py

  A castcd IN A FIGHT FOR A SPELL NEVER CAST OUT OF ONE (Rapid Fire on the bar's In-combat layer, Show in combat on):
    a1 the tooltip's "20 sec cooldown" is read OUT of the fight (the login's pass), once per spell, and never in the fight;
    a2 the press in the fight: the GCD (estimated 1.5 s) from SPELL_UPDATE_COOLDOWN, then the cast landing: Rapid Fire's 20 s, estimated;
    a3 the GCD's end (isOnGCD false, the times still secret): the 20 s stand, counted from the press (not restarted, not dropped);
    a4 the same without the landing (SPELL_UPDATE_COOLDOWN only): the GCD then its own 20 s from the GCD's start;
    a5 a talent's override (the slot's spell replaced: its own id lands): the slot's cooldown starts;
    a6 a spell with no tooltip length and never learned: nothing guessed past the GCD (as before);
  B `castev`, the cast feedback (UNIT_SPELLCAST_* for the player, UnitCastingInfo / UnitChannelInfo answering):
    b1 Rapid Fire's channel starts: e = start, its slot, c = the slot being cast with its 2 s length, h = 1 a channel;
    b2 it goes off (SUCCEEDED): e = ok, the channel still running in c;
    b3 the channel ends: e = stop, nothing cast;
    b4 the game refuses Lightning Bolt (FAILED: not enough mana / out of range / not ready): e = fail, its slot;
    b5 a cast (Lightning Bolt) START -> c = its slot; SUCCEEDED -> ok, nothing cast after;
    b6 a spell not on the bar, nothing of the bar's cast: no document at all; a secret spell id: none, no error;
    b7 a pet's spell landing (the pet's SUCCEEDED): ok on its slot; a pet's START: nothing;
  C THE STATES: WC.castBarStateSpells() = the bar's spells (its own slots, In-combat ones with Show on; a macro's spell, a mount's summon
    spell); ActionBar's buildState puts them into hudS.fs (the In-combat spells' usable / mana / range by spell id); the castbar document
    names a macro slot's spell (`ms`);
  D no trace: no SetBinding / macro / CVar, nothing secure touched in the fight, the tag cb18.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot, docs  # noqa: E402

AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)

fails, passes = [], [0]


def check(ok, name, got=''):
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes[0] += 1
    else:
        fails.append(name)


RF, LB, AS, AS2, BITE = 257044, 403, 19434, 19435, 17253
PRE = r'''
CD = {}
C_Spell.GetSpellCooldown = function(id) return CD[id] or { isActive = false, isOnGCD = false } end
SPELLNAME[257044] = "Rapid Fire"; SPELLNAME[19434] = "Aimed Shot"; SPELLNAME[19435] = "Aimed Shot (Improved)"; SPELLNAME[17253] = "Bite"
OVERRIDE = {}
C_Spell.GetOverrideSpell = function(id) return OVERRIDE[id] or id end
-- the game's own cooldown words and the spell tooltip: plain out of a fight, secret strings in one (as the client)
SPELL_RECAST_TIME_SEC = "%.3g sec cooldown"
SPELL_RECAST_TIME_MIN = "%.3g min cooldown"
TIPS = { [257044] = "20 sec cooldown", [19434] = "12 sec cooldown" }
TIPREADS, TIPREADS_FIGHT = 0, 0
C_TooltipInfo = { GetSpellByID = function(id)
    TIPREADS = TIPREADS + 1
    if COMBAT then TIPREADS_FIGHT = TIPREADS_FIGHT + 1 end
    local t = TIPS[id]
    local function txt(s) if COMBAT then return SECRETV end return s end
    return { lines = { { leftText = txt(SPELLNAME[id] or "?") }, { leftText = txt("Instant"), rightText = t and txt(t) or nil } } }
end }
-- the player's cast / channel now: CASTING = { id, startMs, endMs, channel }
CASTING = nil
function UnitCastingInfo(u)
    local c = CASTING
    if u ~= "player" or not c or c[4] then return nil end
    return SPELLNAME[c[1]], "", 136000, c[2], c[3], false, "cast-1", false, c[1]
end
function UnitChannelInfo(u)
    local c = CASTING
    if u ~= "player" or not c or not c[4] then return nil end
    return SPELLNAME[c[1]], "", 136000, c[2], c[3], false, false, c[1]
end
function GetMacroIndexByName(n) if n == "Boom" then return 5 end return 0 end
function GetMacroBody(i) if i == 5 then return "/cast Earth Shock" end end
function GetMacroInfo(i) if i == 5 then return "Boom", 134400, "/cast Earth Shock" end end
function GetMacroSpell(i) if i == 5 then return 8042 end return nil end
SPELLNAME[8042] = "Earth Shock"
WowCompanionSpellsDB = { castBarShow = true,
    castBar = { ["Korvash-Realm"] = { [1] = { k = "spell", id = 403 }, [2] = { k = "spell", id = 19434 }, [4] = { k = "macro", n = "Boom" },
                                      [5] = { k = "spell", id = 17253 } } },
    castBarFight = { ["Korvash-Realm"] = { [3] = { k = "spell", id = 257044 } } } }
'''


def load_block(L):
    load = L.eval('function(src) local f, e = loadstring("local WC = _G.WowCompanion\\n" .. src, "@ActionBar.lua#castbar"); '
                  'if not f then error(e) end; return f end')
    load(BLOCK)()


def last(L, typ, start=0):
    d = docs(L, start, typ)
    return d[-1] if d else None


def nsent(L):
    return int(L.eval('#SENT'))


def kslot(c, s):
    return ((c or {}).get("k") or {}).get(str(s))


L = boot(["safety", "tappad"], pre=PRE)
L.execute('WowCompanion.spellsPetName = function(id) if id == 17253 then return "Bite" end end')
load_block(L)
L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
L.execute('fire("SPELL_UPDATE_COOLDOWN")')                     # out of a fight: nothing running (the cooldown pass, out of a fight)

# ================================================================ A Rapid Fire's cooldown in a fight
check(int(L.eval('TIPREADS')) >= 1, "a1 out of the fight the bar's spells' tooltips are read (Rapid Fire's 20 s known before the fight)",
      L.eval('TIPREADS'))
r0 = int(L.eval('TIPREADS'))
L.execute('for i = 1, 5 do NOW = NOW + 40; fire("SPELL_UPDATE_COOLDOWN") end')
check(int(L.eval('TIPREADS')) == r0, "a1 each tooltip read once (a spell with no cooldown line is not asked again)", (r0, L.eval('TIPREADS')))
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true')
t0 = float(L.eval('NOW'))
L.execute('CD[257044] = { isActive = true, isOnGCD = true, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
c = kslot(last(L, "castcd"), 3)
check(c is not None and c.get("g") is True and abs(c["d"] - 1.5) < 1e-6, "a2 the press in the fight: Rapid Fire's slot 3 on the GCD (1.5 s)", c)
L.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "player", "cast-1", 257044)')
c = kslot(last(L, "castcd"), 3)
check(c is not None and abs(c["d"] - 20) < 1e-6 and c.get("e") is True and not c.get("g"),
      "a2 the cast landing: Rapid Fire's own 20 s (the tooltip's), estimated", c)
L.execute('NOW = NOW + 1.5; CD[257044] = { isActive = true, isOnGCD = false, duration = SECRETV, startTime = SECRETV }; '
          'fire("SPELL_UPDATE_COOLDOWN")')
c = kslot(last(L, "castcd"), 3)
cur = L.eval('WowCompanion.castBar.cd[3]')
check(c is not None and abs(c["d"] - 20) < 1e-6 and cur is not None and abs(float(cur.t0) - t0) < 1e-6 and abs(float(cur.d) - 20) < 1e-6,
      "a3 the GCD over, the times still secret: the 20 s stand, counted from the press (18.5 s left)", (c, cur and (cur.t0, cur.d), t0))
check(int(L.eval('TIPREADS_FIGHT')) == 0, "a1 the tooltip is never read in the fight", L.eval('TIPREADS_FIGHT'))
L.execute('NOW = NOW + 19; CD[257044] = { isActive = false, isOnGCD = false }; fire("SPELL_UPDATE_COOLDOWN")')
check(kslot(last(L, "castcd"), 3) is None, "a3 ran out: gone", last(L, "castcd"))
# a4 SPELL_UPDATE_COOLDOWN only (no landing word)
L.execute('CD[257044] = { isActive = true, isOnGCD = true, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
t1 = float(L.eval('NOW'))
L.execute('NOW = NOW + 1.5; CD[257044] = { isActive = true, isOnGCD = false, duration = SECRETV, startTime = SECRETV }; '
          'fire("SPELL_UPDATE_COOLDOWN")')
c = kslot(last(L, "castcd"), 3)
check(c is not None and abs(c["d"] - 20) < 1e-6 and abs(c["l"] - 18.5) < 0.01 and c.get("e") is True
      and abs(float(L.eval('WowCompanion.castBar.cd[3].t0')) - t1) < 1e-6,
      "a4 no landing word: the GCD then Rapid Fire's own 20 s from the GCD's start (18.5 s left)", c)
L.execute('NOW = NOW + 30; CD = {}; fire("SPELL_UPDATE_COOLDOWN")')
# a5 the override: Aimed Shot (slot 2) is replaced by its improved spell, which lands by its own id
L.execute('OVERRIDE[19434] = 19435; fire("UNIT_SPELLCAST_SUCCEEDED", "player", "cast-2", 19435)')
c = kslot(last(L, "castcd"), 2)
check(c is not None and abs(c["d"] - 12) < 1e-6, "a5 an override's landing (19435 for the slot's 19434): the slot's 12 s", c)
L.execute('NOW = NOW + 13; OVERRIDE = {}; fire("SPELL_UPDATE_COOLDOWN")')
# a6 Lightning Bolt: no tooltip length, never learned
L.execute('CD[403] = { isActive = true, isOnGCD = true, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
L.execute('NOW = NOW + 1.5; CD[403] = { isActive = true, isOnGCD = false, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
check(kslot(last(L, "castcd"), 1) is None, "a6 no length anywhere: nothing guessed past the GCD", last(L, "castcd"))
L.execute('NOW = NOW + 5; CD = {}; fire("SPELL_UPDATE_COOLDOWN")')

# ================================================================ B castev
n0 = nsent(L)
L.execute('CASTING = { 257044, NOW * 1000, NOW * 1000 + 2000, true }; fire("UNIT_SPELLCAST_CHANNEL_START", "player", "cast-3", 257044)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "start" and e.get("s") == [3] and e.get("c") == [3] and e.get("h") == 1
      and abs(e.get("d", 0) - 2) < 1e-6 and abs(e.get("l", 0) - 2) < 0.01 and e.get("v") == "cb23",
      "b1 Rapid Fire's channel starts: start, slot 3, being cast (2 s, a channel)", e)
L.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "player", "cast-3", 257044)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "ok" and e.get("s") == [3] and e.get("c") == [3], "b2 it goes off: ok, the channel still in c", e)
L.execute('NOW = NOW + 2; CASTING = nil; fire("UNIT_SPELLCAST_CHANNEL_STOP", "player", "cast-3", 257044)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "stop" and e.get("s") == [3] and e.get("c") is None, "b3 the channel ends: stop, nothing cast", e)
L.execute('fire("UNIT_SPELLCAST_FAILED", "player", "cast-4", 403)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "fail" and e.get("s") == [1] and e.get("c") is None, "b4 the game refuses Lightning Bolt: fail, slot 1", e)
L.execute('CASTING = { 403, NOW * 1000, NOW * 1000 + 2500, false }; fire("UNIT_SPELLCAST_START", "player", "cast-5", 403)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "start" and e.get("c") == [1] and e.get("h") is None and abs(e.get("d", 0) - 2.5) < 1e-6,
      "b5 a cast starts: slot 1 being cast (2.5 s)", e)
L.execute('NOW = NOW + 2.5; CASTING = nil; fire("UNIT_SPELLCAST_SUCCEEDED", "player", "cast-5", 403)')
e = last(L, "castev", n0)
check(e is not None and e.get("e") == "ok" and e.get("s") == [1] and e.get("c") is None, "b5 it lands: ok, nothing cast after", e)
n1 = nsent(L)
L.execute('fire("UNIT_SPELLCAST_FAILED", "player", "cast-6", 331); fire("UNIT_SPELLCAST_SUCCEEDED", "player", "cast-7", SECRETV)')
check(last(L, "castev", n1) is None, "b6 a spell not on the bar / a secret id, nothing of the bar's cast: no document", docs(L, n1, "castev"))
L.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "pet", "cast-8", 17253)')
e = last(L, "castev", n1)
check(e is not None and e.get("e") == "ok" and e.get("s") == [5], "b7 the pet's Bite lands: ok on slot 5", e)
n2 = nsent(L)
L.execute('fire("UNIT_SPELLCAST_START", "pet", "cast-9", 17253)')
check(last(L, "castev", n2) is None, "b7 a pet's START: nothing", docs(L, n2, "castev"))

# ================================================================ C the states
ids = L.eval('WowCompanion.castBarStateSpells and WowCompanion.castBarStateSpells() or nil')
ids = sorted(int(v) for v in ids.values()) if ids is not None else None
check(ids == sorted([LB, AS, 8042, BITE, RF]), "c1 the bar's spells for hudS.fs: its slots, the macro's Earth Shock, the In-combat Rapid Fire", ids)
bs = AB[AB.index('local function buildState()'):]
bs = bs[:bs.index('\nend\n') if '\nend\n' in bs else bs.index('\r\nend\r\n')]
check('WC.castBarStateSpells' in bs and 'st.fs = fs' in bs, "c2 buildState merges the bar's spells into hudS.fs (their usable / mana / range)")
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); WowCompanion.castBar.send(true)')
d = last(L, "castbar")
m = [x for x in (d or {}).get("e", []) if x.get("k") == "macro"]
check(m and m[0].get("ms") == 8042, "c3 the castbar document names a macro slot's spell (ms = Earth Shock)", m)

# ================================================================ D no trace
check(len(L.eval('SPY')) == 0, "d1 no SetBinding / macro / CVar / Blizzard window call", list(L.eval('SPY').values()))
check(len(L.eval('VIOL')) == 0, "d1 nothing secure touched in the fight", list(L.eval('VIOL').values()))
check(len(L.eval('ERRS')) == 0, "d1 no error (no secret compared)", list(L.eval('ERRS').values()))
check('local CBV = "cb23"' in BLOCK, "d2 the tag cb18")

print('\n%d passed, %d failed' % (passes[0], len(fails)))
sys.exit(1 if fails else 0)

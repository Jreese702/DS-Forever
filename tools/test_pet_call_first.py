"""Smart Y's pet rows: Call Pet first (PadMap m215; the user on test build 1550, 2026-12-01: "revive pet gets an error when I log in
and my pet hasnet been called yet (even if it is in fact dead) call pet should be able to happen first, an then if my pet truely is
dead it will let me revive it afterwards"), off-device, in Lua with the game stubbed:

PadMap's REAL pet code (the PET-BEGIN / PET-END block, OV.petSeen .. OV.petStep and the m211 / m215 error listener) run as a session:
- a login with no pet out (even with Party mode's kept "dead" record and m211's old stored "no pet"): Call Pet;
- Call Pet answered by the game's "your pet is dead": Revive Pet; the revive done (a live pet out): nothing (normal);
- a live pet out: nothing; a dead pet unit out: Revive Pet; the pet seen dying in a fight: Revive Pet after it;
- a /reload (a fresh session, the saved variables kept) with no pet out: Call Pet again (no dead belief carried);
- Revive Pet answered "no pet": back to Call Pet; Call Pet answered "no pet": held (m211's stop), cleared by a live pet;
- no protected or persistent call in the new code.

    python tools/test_pet_call_first.py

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


def done():
    print('ALL PASS' if fails == 0 else '%d FAILED' % fails)
    sys.exit(1 if fails else 0)


check('local PV = "m217"' in SRC and 'm215 CALL PET FIRST' in SRC, "0. PadMap's tag m215 and its note")

pet = re.search(r'-- PET-BEGIN[^\n]*\n(.*?)-- PET-END', SRC, re.S)
glue = re.search(r'(-- the character\'s class token \(plain\).*?)-- m211 END', SRC, re.S)
check(pet is not None and glue is not None, "0b. the pet block and its glue (petSeen .. the error listener) found")
if pet is None or glue is None:
    done()
PET, GLUE = pet.group(1), glue.group(1)

STUBS = r'''
OV = {}; WC = {}; PV = "test"; SENT = {}
G = { pet = false, petDead = false, combat = false, err = nil }
function whoKey() return "Someone-Realm" end
function inCombat() return G.combat end
local function plain(f) local ok, v = pcall(f); if ok then return v end return nil end
function TS(f) local v = plain(f); return type(v) == "string" and v or nil end
function TB(f) local v = plain(f); return type(v) == "boolean" and v or nil end
function TN(f) local v = plain(f); return type(v) == "number" and v or nil end
function UnitClass() return "Hunter", "HUNTER" end
function UnitExists(u) return u == "pet" and G.pet end
function UnitIsDead(u) if u == "pet" then return G.pet and G.petDead end return false end
function UnitIsGhost() return false end
function IsMounted() return false end
function UnitOnTaxi() return false end
function UnitInVehicle() return false end
function GetSpellTexture(id) return id end
NAMES = { [982] = "Revive Pet", [883] = "Call Pet" }
function OV.sbName(id) return NAMES[id] end
function WC.spellsBindableList() return { { id = 982 }, { id = 883 } } end
function WC.isPlain(s) return true end
function WC.encode(t) return t end
function WC.send(t) SENT[#SENT + 1] = t end
LATER = 0
function OV.smartLater() LATER = LATER + 1 end
ERRF = nil
function CreateFrame() local f = {}; function f:RegisterEvent() end; function f:SetScript(_, h) ERRF = h end; return f end
function GetGameMessageInfo(t) return G.err end
OV.PET_ROWS = { HUNTER = true }
OV.pm = nil
function step() local s = OV.petStep({}); local k = next(s); return k and (k .. ":" .. s[k].val) or ("none:" .. tostring(OV.petWhy)) end
function gameSays(id) G.err = id; ERRF(nil, "UI_ERROR_MESSAGE", 1, "x"); G.err = nil end
'''


def session(db=None, pm=None):
    """a fresh Lua state = a login or a /reload; [db] = the saved variables kept from before (Lua source, as the game writes
    them); [pm] = Party mode's record"""
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(STUBS)
    if db is not None:
        L.execute('WowCompanionSpellsDB = ' + db)
    L.execute(PET + '\n' + GLUE)
    if pm:
        L.execute('OV.pm = { petDied = true, petLast = { n = "Pet" }, petDiedLoad = function() end }')
    return L


# ---------------------------------------------------------------- 1. a login with no pet out
L = session()
L.execute('WowCompanionSpellsDB = { petSeenBy = { ["Someone-Realm"] = true } }')
check(L.eval('step()') == "callpet:Call Pet", "1a. a login, no pet out, the pet had before: Call Pet", L.eval('step()'))
# the user's case: Party mode kept its "seen dead" record over the logout (m151's petDeadBy) and m211 stored "no pet" (the old
# Revive Pet's refusal): neither holds Call Pet off now
L = session(pm=True)
L.execute('WowCompanionSpellsDB = { petSeenBy = { ["Someone-Realm"] = true }, petNoneBy = { ["Someone-Realm"] = true }, '
          'petDeadBy = { ["Someone-Realm"] = { n = "Pet" } } }')
check(L.eval('step()') == "callpet:Call Pet", "1b. a login with Party mode's kept dead record and the old stored no-pet: Call Pet, never Revive Pet",
      L.eval('step()'))
check(L.eval('WowCompanionSpellsDB.petNoneBy') is None, "1c. m211's old stored no-pet mark dropped (it held Call Pet off)", "")
check(L.eval('WowCompanionSpellsDB.petDeadBy ~= nil'), "1d. Party mode's own record is left to Party mode", "")

# ---------------------------------------------------------------- 2. Call Pet -> "your pet is dead" -> Revive Pet -> normal
for eid in ("ERR_PET_SPELL_DEAD", "PETTAME_DEAD"):
    L = session(pm=True)
    check(L.eval('step()') == "callpet:Call Pet", "2a. %s: first Call Pet" % eid, L.eval('step()'))
    L.execute('gameSays("%s")' % eid)
    check(L.eval('step()') == "revive:Revive Pet", "2b. the game said %s to Call Pet: Revive Pet" % eid, L.eval('step()'))
    check(L.eval('LATER') >= 1, "2c. ... Smart Y looked again (out of combat)", L.eval('LATER'))
    L.execute('G.pet = true; G.petDead = false')
    check(L.eval('step()') == "none:pet out", "2d. revived (a live pet out): nothing, the button back to normal", L.eval('step()'))
    L.execute('G.pet = false')
    check(L.eval('step()') == "callpet:Call Pet", "2e. that pet dismissed later: Call Pet (the dead belief is gone)", L.eval('step()'))
# the client's own text, no id readable
L = session(pm=True)
L.execute('ERR_PET_SPELL_DEAD = "Your pet is dead."; function GetGameMessageInfo() return nil end; ERRF(nil, "UI_ERROR_MESSAGE", 1, "Your pet is dead.")')
check(L.eval('step()') == "revive:Revive Pet", "2f. no id readable: the message equal to the client's own text: Revive Pet", L.eval('step()'))
L = session(pm=True)
L.execute('gameSays("ERR_OUT_OF_RANGE")')
check(L.eval('step()') == "callpet:Call Pet", "2g. another error: still Call Pet", L.eval('step()'))

# ---------------------------------------------------------------- 3. the pet out
L = session()
L.execute('G.pet = true')
check(L.eval('step()') == "none:pet out", "3a. a live pet out: nothing (normal)", L.eval('step()'))
check(L.eval('WowCompanionSpellsDB.petSeenBy["Someone-Realm"]') is True, "3b. ... and it is remembered as had (petSeenBy)", "")
L.execute('G.petDead = true')
check(L.eval('step()') == "revive:Revive Pet", "3c. the pet unit out and dead: Revive Pet", L.eval('step()'))
L = session()
L.execute('WowCompanionSpellsDB = { petSeenBy = { ["Someone-Realm"] = true } }; G.pet = true; G.combat = true; G.petDead = true; OV.petLook(); '
          'G.pet = false; OV.petLook(); G.combat = false')
check(L.eval('step()') == "revive:Revive Pet", "3d. the pet seen dying in a fight (its unit gone after): Revive Pet after the fight", L.eval('step()'))
L.execute('G.combat = true')
check(L.eval('step()') == "none:combat", "3e. in a fight: nothing (the button changes only out of combat)", L.eval('step()'))

# ---------------------------------------------------------------- 4. /reload
L = session()
L.execute('WowCompanionSpellsDB = { petSeenBy = { ["Someone-Realm"] = true } }; gameSays("ERR_PET_SPELL_DEAD")')
check(L.eval('step()') == "revive:Revive Pet", "4a. before the /reload: the game said dead, Revive Pet", L.eval('step()'))
L.execute(r'''
function ser(v)
  if type(v) == "table" then local o = {}; for k, x in pairs(v) do o[#o + 1] = "[" .. ser(k) .. "] = " .. ser(x) end; return "{ " .. table.concat(o, ", ") .. " }" end
  if type(v) == "string" then return string.format("%q", v) end
  return tostring(v)
end''')
db = L.eval('ser(WowCompanionSpellsDB)')   # the saved variables as the game writes them at the /reload
R = session(db=db, pm=True)
check(R.eval('step()') == "callpet:Call Pet", "4b. a /reload with no pet out: Call Pet (no dead belief carried)", R.eval('step()'))
check(not re.search(r'petM\w*\s*=\s*[^\n]*WowCompanionSpellsDB', GLUE) and 'db.petM' not in GLUE, "4c. the belief is never written to the saved variables", "")

# ---------------------------------------------------------------- 5. the game's other answers
L = session(pm=True)
L.execute('gameSays("ERR_PET_SPELL_DEAD")')
check(L.eval('step()') == "revive:Revive Pet", "5a. dead: Revive Pet", "")
L.execute('gameSays("SPELL_FAILED_NO_PET")')
check(L.eval('step()') == "callpet:Call Pet", "5b. Revive Pet answered no pet: the belief was wrong, Call Pet next", L.eval('step()'))
L.execute('gameSays("SPELL_FAILED_NO_PET")')
check(L.eval('step()') == "none:no pet", "5c. Call Pet answered no pet: held (m211's stop)", L.eval('step()'))
L.execute('G.pet = true; step(); G.pet = false')
check(L.eval('step()') == "callpet:Call Pet", "5d. a live pet seen: the hold cleared, Call Pet when it is away", L.eval('step()'))
L = session(pm=True)
L.execute('gameSays("ERR_PET_SPELL_DEAD"); step(); gameSays("SPELL_FAILED_TARGET_NOT_DEAD")')
check(L.eval('step()') == "callpet:Call Pet", "5e. Revive Pet answered not dead: Call Pet next", L.eval('step()'))
L = session(pm=True)
L.execute('step(); gameSays("SPELL_FAILED_TARGET_NOT_DEAD")')
check(L.eval('step()') == "callpet:Call Pet", "5f. a 'not dead' while Y offers Call Pet (someone's resurrection): ignored", L.eval('step()'))

# ---------------------------------------------------------------- 6. the rules
new = SRC[SRC.index('-- m215 CALL PET FIRST'):SRC.index('-- PET-END')] + GLUE
for bad in ('SetBinding', 'SetCVar', 'CreateMacro', 'EditMacro', 'SaveBindings', 'CastSpell', 'SetAttribute', 'RunMacro',
            'UIErrorsFrame:', 'GetPixel', 'petDeadBy[', 'petNoneBy[k] = true'):
    check(bad not in new, "6a. no protected / persistent / screen call in the pet code: no " + bad, "")
ev = SRC[SRC.index('OV.smartF:SetScript("OnEvent"'):SRC.index('-- m127 TRACKING NEVER ON Y')]
check('pcall(OV.petLook)' in ev and ev.index('pcall(OV.petLook)') < ev.index('if e == "PLAYER_REGEN_DISABLED"'),
      "6b. the pet's death seen when it happens (UNIT_HEALTH / UNIT_PET, before the fight's early return)", "")
sa = SRC[SRC.index('function OV.smartApply()'):SRC.index('OV.smartF = CreateFrame("Frame")')]
check(sa.index('if inCombat() then OV.smartPending = true; return end') < sa.index('OV.petStep('), "6c. the button armed out of combat only", "")

done()

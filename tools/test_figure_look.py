"""THE CHARACTER PICTURE'S FACTS from the add-on (Character.lua c22, Bags.lua bags-look3; the owner, 2026-12-22: "Yes, build it"),
off-device: the REAL Safety / TapPad / Bags / Character files in Lua 5.1 with stand-in game functions.
  A  who: raceId, sex, helm, cloak as numbers / flags; each worn row a figure shows carries `look`; neck, rings, trinkets are never asked
  B  hidden values: a secret raises when compared, indexed or written out, and says "number" to type(); left out, nothing raised
  C  missing calls, calls that error, nil, a table without the number: the field is left out, the rest of the document stays; an answered
     0 ("no other look") goes out as 0
  D  a fight: nothing is read; a changed piece has no look, the others keep theirs; after the fight it is read and sent, once
  E  nothing sent twice: the same gear again sends nothing; the helm switched is sent with the next heartbeat
  F  the log line: once, not in a fight, no name in it
  H  two shoulder looks: the left one's own goes out as `look2`, on slot 3 only, with the same checks and the same rests as `look`
  G  no CVar, binding or macro written; the added bytes and the cost of a collect (printed)
Run: python -B tools/test_figure_look.py
"""
import json
import os
import re
import sys
import lupa.lua51 as lupa

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, F, GAME, SRC, docs, nsent  # noqa: E402

for key, path in (("bags", ("WowCompanion", "Bags.lua")), ("character", ("WowCompanionCharacter", "Character.lua"))):
    F[key] = os.path.join(ADDONS, *path)
    SRC[key] = open(F[key], encoding="utf-8").read()

passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


WORLD = r'''
WORNC = { [1] = 100, [2] = 200, [5] = 500, [11] = 1100, [13] = 1300, [15] = 1500, [16] = 1600 }
LOOKC = { [1] = 9001, [5] = 9005, [15] = 9015, [16] = 9016 }
ASKED, READS, LEFTC = {}, 0, {}
function GetInventoryItemID(u, slot) return WORNC[slot] end
function GetInventoryItemLink(u, slot) return WORNC[slot] and ("|Hitem:" .. WORNC[slot] .. "|h") end
ItemLocation = { CreateFromEquipmentSlot = function(self, slot) return { equipmentSlotIndex = slot } end }
C_Item = { GetItemNameByID = function(id) return "Item " .. id end, GetItemInfoInstant = function(id) return id, "Armor", "Cloth", "", 1, 4, 1 end,
           GetItemSpell = function() end }
C_Item.GetCurrentItemTransmogInfo = function(loc)
    READS = READS + 1; ASKED[loc.equipmentSlotIndex] = true
    if LOOKMODE == "throw" then error("no") end
    if LOOKMODE == "nil" then return nil end
    if LOOKMODE == "secret" then return { appearanceID = SEC } end
    if LOOKMODE == "secretinfo" then return SEC end
    if LOOKMODE == "empty" then return {} end
    if LOOKMODE == "zero" then return { appearanceID = 0, secondaryAppearanceID = 0, illusionID = 0 } end
    if LOOKMODE == "secondraises" and loc.equipmentSlotIndex == 3 then
        return setmetatable({ appearanceID = LOOKC[3] }, { __index = function() error("no") end })
    end
    return { appearanceID = LOOKC[loc.equipmentSlotIndex], secondaryAppearanceID = LEFTC[loc.equipmentSlotIndex] or 0, illusionID = 0 }
end
LOOKMODE = "ok"
RACE, SEX, HELM, CLOAK, WHOREADS = 95, 3, true, false, 0
function UnitRace(u) return "Skyborne", "HighOrderSkyborne", RACE end
function UnitSex(u) return SEX end
function ShowingHelm() WHOREADS = WHOREADS + 1; return HELM end
function ShowingCloak() WHOREADS = WHOREADS + 1; return CLOAK end
-- a hidden value: any use of it raises; to type() it is what it hides
SEC = newproxy(true)
do
    local m = getmetatable(SEC)
    local function bad() SECUSED = (SECUSED or 0) + 1; error("secret used") end
    for _, k in ipairs({ "__index", "__lt", "__le", "__eq", "__tostring", "__concat", "__add", "__len", "__call", "__unm" }) do m[k] = bad end
end
SECUSED, SECTYPE = 0, "number"
local rawtype = type
function type(v) if rawequal(v, SEC) then return SECTYPE end return rawtype(v) end
function issecretvalue(v) return rawequal(v, SEC) end
WRITES = 0
for _, n in ipairs({ "SetCVar", "SetBinding", "SetBindingClick", "SaveBindings", "CreateMacro", "EditMacro", "ShowHelm", "ShowCloak" }) do
    _G[n] = function() WRITES = WRITES + 1 end
end
'''


def boot(pre=''):
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(WORLD)
    if pre:
        L.execute(pre)
    ld = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "bags", "character"):
        ld(SRC[k], '@' + os.path.basename(F[k]))(os.path.basename(F[k]))
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
    return L


def eq(L):
    return json.loads(L.eval('WowCompanion.encode(WowCompanion.collectEquipped())'))


def looks(e):
    return {r['slot']: r['look'] for r in e['slots'] if 'look' in r}


def who(L, start=0):
    w = [d['c']['who'] for d in docs(L, start, 'character') if 'who' in d.get('c', {})]
    return w[-1] if w else None


def bags(L, start=0):
    return [d for d in docs(L, start, 'full') if 'bags' in d]


def equipped(ds):
    return looks(ds[-1]['bags']['equipped']) if ds else None


OK = {1: 9001, 5: 9005, 15: 9015, 16: 9016}
# --------------------------------------------------------------- A
L = boot()
w = who(L)
check(w and (w.get('raceId'), w.get('sex'), w.get('helm'), w.get('cloak')) == (95, 3, True, False), "A. who: race 95, sex 3, helm shown, cloak not", w)
check(w and w.get('race') == 'Skyborne', "A. the race's name as before", w)
check(equipped(bags(L)) == OK, "A. the bags document's worn rows carry the looks", equipped(bags(L)))
check(not any(L.eval('ASKED[%d]' % s) for s in (2, 11, 12, 13, 14)), "A. neck, rings and trinkets never asked")
r0 = L.eval('READS')
for _ in range(5):
    L.execute('fire("BAG_UPDATE_DELAYED"); NOW = NOW + 61; runTimers(NOW + 1); WowCompanion.collectEquipped()')
check(L.eval('READS') == r0 == 4, "A. five more collects over five minutes ask nothing again", (r0, L.eval('READS')))
# another look on the same piece
n = nsent(L)
L.execute('LOOKC[5] = 9555; fire("TRANSMOGRIFY_SUCCESS"); runTimers(NOW + 1)')
check(equipped(bags(L, n)) == {**OK, 5: 9555} and len(bags(L, n)) == 1, "A. another look on the same piece: one document with it", equipped(bags(L, n)))

n = nsent(L)
L.execute('LOOKC[1] = 9111; fire("TRANSMOG_DISPLAYED_OUTFIT_CHANGED"); runTimers(NOW + 1)')
check((equipped(bags(L, n)) or {}).get(1) == 9111 and len(bags(L, n)) == 1, "A. another outfit shown, the same gear: one document with it", equipped(bags(L, n)))

# --------------------------------------------------------------- E nothing twice, the helm switch
n = nsent(L)
L.execute('fire("PLAYER_EQUIPMENT_CHANGED", 5, false); runTimers(NOW + 1); fire("BAG_UPDATE_DELAYED"); runTimers(NOW + 1)')
check(len(bags(L, n)) == 0, "E. the same gear read again: no document", len(bags(L, n)))
n = nsent(L)
L.execute('WowCompanion.character.emit(false); fire("PLAYER_TALENT_UPDATE"); runTimers(NOW + 1)')
check(who(L, n) is None, "E. who read again, nothing changed: not sent", who(L, n))
check('dirty.who = true' in SRC["character"].split('local RIDE = { heartbeat', 1)[1][:1500], "E. a ride marks who for a new read")

# --------------------------------------------------------------- B hidden
for mode in ("secret", "secretinfo"):
    B = boot('LOOKMODE = "%s"; RACE = SEC; SEX = SEC; HELM = SEC; CLOAK = SEC%s' % (mode, '; SECTYPE = "table"' if mode == "secretinfo" else ''))
    e, w = eq(B), who(B)
    check(looks(e) == {} and len([r for r in e['slots'] if 'id' in r]) == 7, "B. %s: no look, the rows whole" % mode, looks(e))
    check(w is not None and not any(k in w for k in ('raceId', 'sex', 'helm', 'cloak')), "B. %s: no race, sex, helm, cloak" % mode, w)
    check(B.eval('SECUSED') == 0, "B. %s: the hidden value never used" % mode, B.eval('SECUSED'))
# the race becomes readable: it comes with the next read
n = nsent(B)
B.execute('RACE, SEX, HELM, CLOAK = 1, 2, true, true; fire("PLAYER_TALENT_UPDATE"); runTimers(NOW + 1)')
check((who(B, n) or {}).get('raceId') == 1 and who(B, n).get('sex') == 2, "B. readable again: sent", who(B, n))

# --------------------------------------------------------------- C missing / errors / nothing
for name, pre in (("no calls", 'C_Item.GetCurrentItemTransmogInfo = false; UnitSex = false; ShowingHelm = false; ShowingCloak = false; UnitRace = false'),
                  ("no ItemLocation", 'ItemLocation = false; UnitSex = false; ShowingHelm = false; ShowingCloak = false; UnitRace = false'),
                  ("errors", 'LOOKMODE = "throw"; UnitSex = error; ShowingHelm = error; ShowingCloak = error; UnitRace = error'),
                  ("nil", 'LOOKMODE = "nil"; RACE = nil; SEX = nil; HELM = nil; CLOAK = nil'),
                  ("no number", 'LOOKMODE = "empty"; RACE = "x"; SEX = true; HELM = 1; CLOAK = "y"'),
                  ("zero", 'LOOKMODE = "zero"; RACE = nil; SEX = nil; HELM = nil; CLOAK = nil')):
    # (a global set to nil reads as the stub world's callable STUB: false is a missing call)
    C = boot(pre if "RACE = nil" not in pre else pre.replace('RACE = nil; SEX = nil; HELM = nil; CLOAK = nil',
             'function UnitRace() return "Skyborne", "X" end; function UnitSex() end; function ShowingHelm() end; function ShowingCloak() end'))
    e, w = eq(C), who(C)
    check(looks(e) == ({k: 0 for k in OK} if name == "zero" else {}) and len([r for r in e['slots'] if 'id' in r]) == 7,
          "C. %s: %s, the rows whole" % (name, "said as 0" if name == "zero" else "no look"), looks(e))
    check(w is not None and w.get('name') and not any(k in w for k in ('raceId', 'sex', 'helm', 'cloak')), "C. %s: who without them" % name, w)
    for _ in range(12):
        C.execute('NOW = NOW + 6; WowCompanion.collectEquipped()')
    check(C.eval('READS') <= 12, "C. %s: a piece without an answer is asked at most three times" % name, C.eval('READS'))
# still loading at login: the answer comes with a later collect
C = boot('LOOKMODE = "nil"')
C.execute('LOOKMODE = "ok"; NOW = NOW + 6')
check(looks(eq(C)) == OK, "C. an item still loading at login: its look with a later collect")

# "no other look" first, the real one at the next try: the document changes with it; in a fight the last answer stays
C = boot('LOOKMODE = "zero"')
check(looks(eq(C)) == {k: 0 for k in OK}, "C. answered with 0: said at once", looks(eq(C)))
C.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); LOOKMODE = "ok"; NOW = NOW + 6')
check(looks(eq(C)) == {k: 0 for k in OK}, "C. ...the same in a fight", looks(eq(C)))
C.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 6)')
check(looks(eq(C)) == OK, "C. ...and the look when the game has one", looks(eq(C)))

# --------------------------------------------------------------- D a fight
D = boot()
r0, h0, n = D.eval('READS'), D.eval('WHOREADS'), nsent(D)
D.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); WORNC[16] = 1666; LOOKC[16] = 9666; '
          'fire("PLAYER_EQUIPMENT_CHANGED", 16, false); fire("PLAYER_LEVEL_UP", 2); runTimers(NOW + 2)')
check(D.eval('READS') == r0 and D.eval('WHOREADS') == h0, "D. in a fight nothing is read", (D.eval('READS'), D.eval('WHOREADS')))
check(equipped(bags(D, n)) == {1: 9001, 5: 9005, 15: 9015}, "D. the piece put on in it has no look, the others keep theirs", equipped(bags(D, n)))
w = who(D, n) or who(D)
check(w.get('raceId') == 95 and w.get('helm') is True, "D. who keeps the facts from before the fight", w)
n = nsent(D)
D.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
check(len(bags(D, n)) == 1 and equipped(bags(D, n)) == {**OK, 16: 9666}, "D. after it: one document with the new look", (len(bags(D, n)), equipped(bags(D, n))))
n = nsent(D)
D.execute('fire("BAG_UPDATE_DELAYED"); runTimers(NOW + 2)')
check(len(bags(D, n)) == 0, "D. ...and not again")
# the add-ons loaded in a fight (a /reload in one)
D = boot('COMBAT = true')
check('raceId' not in (who(D) or {}) and D.eval('READS') == 0 and D.eval('WHOREADS') == 0, "D. loaded in a fight: nothing read", who(D))
n = nsent(D)
D.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
check((who(D, n) or {}).get('raceId') == 95 and equipped(bags(D, n)) == OK, "D. ...all of it after the fight", (who(D, n), equipped(bags(D, n))))

# --------------------------------------------------------------- H two shoulder looks
def left(e):
    return {r['slot']: r['look2'] for r in e['slots'] if 'look2' in r}


H = boot('WORNC[3] = 300; LOOKC[3] = 9003; LEFTC = { [3] = 9103, [5] = 9105, [16] = 9116 }')
check(left(eq(H)) == {3: 9103} and looks(eq(H)) == {**OK, 3: 9003}, "H. the left shoulder's own look, on slot 3 only", left(eq(H)))
r0 = H.eval('READS')
H.execute('LEFTC[3] = 9203; COMBAT = true; fire("PLAYER_REGEN_DISABLED"); fire("TRANSMOGRIFY_SUCCESS"); runTimers(NOW + 1)')
check(left(eq(H)) == {3: 9103} and H.eval('READS') == r0, "H. in a fight: the last one, nothing read", left(eq(H)))
n = nsent(H)
H.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
d = bags(H, n)
check(len(d) == 1 and left(d[-1]['bags']['equipped']) == {3: 9203}, "H. only the left one changed: one document with it", len(d))
check(left(eq(H)) == {3: 9203} and H.eval('READS') == r0 + 5, "H. ...and not read again", H.eval('READS') - r0)
for what, pre in (("the same on both", 'LEFTC = { [3] = 9003 }'), ("none", 'LEFTC = {}'), ("a negative number", 'LEFTC = { [3] = -1 }'),
                  ("text", 'LEFTC = { [3] = "9103" }'), ("a hidden value", 'LEFTC = { [3] = SEC }'), ("an error", 'LOOKMODE = "secondraises"')):
    X = boot('WORNC[3] = 300; LOOKC[3] = 9003; ' + pre)
    check(left(eq(X)) == {} and looks(eq(X)).get(3) == 9003 and X.eval('SECUSED') == 0, "H. %s: no second look, the first stays" % what, eq(X))
X = boot('WORNC[3] = 300; LOOKC[3] = 0; LEFTC = { [3] = 9103 }')
check(left(eq(X)) == {3: 9103} and looks(eq(X)).get(3) == 0, "H. only the left one has another look", eq(X))

# --------------------------------------------------------------- F the log line, with the heartbeat's ride
CATCH = 'WowCompanion.snapshot = function() end; WowCompanion.onSnapshot = function(n, fn) if n == "character" then RIDER = fn end end'


def boot_ride(pre=''):
    # the rider's registration is caught here instead of Sink.lua's queue
    return boot(CATCH + '; ' + pre)


R = boot_ride()
if not R.eval('type(RIDER) == "function"'):
    check(False, "F. Character.lua registered its heartbeat rider")
else:
    fig = lambda X, s=0: [d for d in docs(X, s, 'cap') if d.get('probe') == 'figure']
    check(fig(R) == [], "F. nothing before the first heartbeat")
    R.execute('COMBAT = true; RIDER("heartbeat"); COMBAT = false')
    check(fig(R) == [], "F. not in a fight")
    R.execute('RIDER("heartbeat"); RIDER("heartbeat"); RIDER("zone")')
    f = fig(R)
    check(len(f) == 1 and f[0]['how'] == {'raceId': 'ok', 'sex': 'ok', 'helm': 'ok', 'cloak': 'ok'} and f[0]['look']['ok'] == 4
          and f[0]['look']['worn'] == 4, "F. one line: every call answered, 4 of 4 looks", f)
    print('     ', json.dumps(f[0]) if f else '')
    check(not re.search(r'Skyborne|Korvash|Realm', json.dumps(f)), "F. no name in it")
    n = nsent(R)
    R.execute('HELM = false; RIDER("heartbeat")')
    ws = [d for d in docs(R, n, 'character') if 'who' in d['c']]
    check(len(ws) == 1 and ws[0]['c']['who']['helm'] is False, "E. the helm switched off: in the next heartbeat's document, once", len(ws))
    X = boot_ride('LOOKMODE = "secret"; HELM = SEC; ShowingCloak = false; UnitSex = error')
    X.execute('RIDER("heartbeat")')
    f = fig(X)
    check(f and f[0]['how'] == {'raceId': 'ok', 'sex': 'threw', 'helm': 'secret', 'cloak': 'missing'} and f[0]['look'].get('secret') == 4,
          "F. it says which did not answer, and how", f)

    X = boot_ride('LOOKMODE = "zero"')
    X.execute('RIDER("heartbeat")')
    f = fig(X)
    check(f and f[0]['look'].get('zero') == 4 and 'none' not in f[0]['look'], "F. a call that answers 0 is told apart from one that answers nothing", f)

# --------------------------------------------------------------- G no writes; size and cost
check(all(x.eval('WRITES') == 0 for x in (L, B, C, D, H, R)), "G. no CVar, binding, macro or helm / cloak write")
G = boot('for i = 1, 19 do WORNC[i] = 10000 + i; LOOKC[i] = 100000 + i end')
e = eq(G)
nb = [r for r in e['slots'] if 'look' in r]
size = lambda o: len(json.dumps(o, separators=(',', ':')))
bare = {**e, 'slots': [{k: v for k, v in r.items() if k != 'look'} for r in e['slots']]}
w = who(G)
print('      worn list: +%d bytes for %d looks (a full snapshot holds the list twice); who: +%d bytes' % (
    size(e) - size(bare), len(nb), size(w) - size({k: v for k, v in w.items() if k not in ('raceId', 'sex', 'helm', 'cloak')})))
check(len(nb) == 14 and size(e) - size(bare) <= 14 * 16, "G. at most 16 bytes a look", size(e) - size(bare))
G.execute('''function cost(n, fn) collectgarbage(); local t = os.clock(); for _ = 1, n do fn() end; return (os.clock() - t) / n * 1e6 end
same = cost(2000, function() WowCompanion.collectEquipped() end)
fresh = cost(2000, function() WowCompanion._bagsWornDirty(); NOW = NOW + 0; WowCompanion.collectEquipped() end)
C_Item.GetCurrentItemTransmogInfo = false
nolook = cost(2000, function() WowCompanion._bagsWornDirty(); WowCompanion.collectEquipped() end)
whoc = cost(5000, WowCompanion.character.collect.who)''')
print('      cost on this PC in microseconds (stub calls): collect, gear unchanged %.0f; gear changed %.0f (%.0f with the look call missing); who %.1f'
      % (G.eval('same'), G.eval('fresh'), G.eval('nolook'), G.eval('whoc')))
print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

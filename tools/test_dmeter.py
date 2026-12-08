"""Home's damage meter feed (the `do ... end` block at the end of WowCompanionCharacter/Auras.lua: a9, d5), off-device: the REAL
Safety.lua and the WHOLE Auras.lua (the buff list's code runs beside it) under a stubbed game, Lua 5.1 as the game's.

    python tools/test_dmeter.py

The game's meter is C_DamageMeter (EllesmereUIDamageMeters' reading of it on this client): in a fight every other source's name and
amounts are SECRET (here SECRETV, whose tostring throws, as the client's secret strings fail WC.isPlain); your own row reads plain
on some clients, and on the Thor (d5, measured 2026-11-28) its name and amounts are secret too, only isLocalPlayer plain; and
the list's order is the engine's rank; out of a fight the list is plain, but only after a lag. Groups: in a fight with secret others;
leaving it while rows are still secret (the retries); the full list out of a fight; no data / no meter; a sealed (secret) session;
the events' coalescing, the heartbeat ride and the static checks; d4: a client with no meter keeps no ticker in a fight, and no
error leaves the block's event handler (the buff list's frames share the events). Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

from lupa import lua51 as lupa                    # the game's Lua is 5.1

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
F_SAFETY = os.path.join(ADDONS, "WowCompanion", "Safety.lua")
F_AURAS = os.path.join(ADDONS, "WowCompanionCharacter", "Auras.lua")
F_TOC = os.path.join(ADDONS, "WowCompanionCharacter", "WowCompanionCharacter.toc")
SAFETY = open(F_SAFETY, encoding="utf-8").read()
AURAS = open(F_AURAS, encoding="utf-8").read()
MARK = "-- ================================================================ HOME'S DAMAGE METER"
BLOCK = AURAS[AURAS.index(MARK):] if MARK in AURAS else ''
fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


GAME = r'''
NOW = 1000
COMBAT = false
function GetTime() return NOW end
function InCombatLockdown() return COMBAT end

-- a secret: type() says what it is, tostring / indexing / arithmetic / concatenation throw (Safety.lua's MEASURED facts)
local function boom() error("attempt to use a secret value") end
SECRETV = setmetatable({}, { __tostring = boom, __index = boom, __concat = boom, __add = boom, __lt = boom, __le = boom })
-- a secret TABLE: type() says "table", indexing it throws (MythicTimer's note)
SEALED = setmetatable({}, { __index = boom })

-- ---------------------------------------------------------------- frames and events
FRAMES = {}
UNKNOWN = {}                       -- event names this "client" does not have (RegisterEvent throws)
function CreateFrame()
    local f = { ev = {} }
    function f:RegisterEvent(e) if UNKNOWN[e] then error("unknown event " .. e) end; self.ev[e] = true; return true end
    function f:UnregisterEvent(e) self.ev[e] = nil end
    function f:SetScript(k, fn) self[k] = fn end
    FRAMES[#FRAMES + 1] = f
    return f
end
function fire(e, ...) for _, f in ipairs(FRAMES) do if f.ev[e] and f.OnEvent then f.OnEvent(f, e, ...) end end end
function hooksecurefunc(t, k, post)
    local orig = t[k]
    t[k] = function(...) local r = { orig(...) }; post(...); return unpack(r) end
end

-- ---------------------------------------------------------------- timers on a clock the test moves
TIMERS, TICKERS = {}, {}
C_Timer = {
    After = function(s, fn) TIMERS[#TIMERS + 1] = { at = NOW + s, fn = fn } end,
    NewTicker = function(s, fn)
        local t = { s = s, fn = fn, nxt = NOW + s, dead = false }
        function t:Cancel() self.dead = true end
        TICKERS[#TICKERS + 1] = t
        return t
    end,
}
function advance(s)
    local target = NOW + s
    for _ = 1, 100000 do
        local best, bt, kind, idx = nil, nil, nil, nil
        for i, t in ipairs(TIMERS) do if t.at <= target and (not best or t.at < best) then best, bt, kind, idx = t.at, t, "after", i end end
        for i, t in ipairs(TICKERS) do
            if not t.dead and t.nxt <= target and (not best or t.nxt < best) then best, bt, kind, idx = t.nxt, t, "tick", i end
        end
        if not best then break end
        if best > NOW then NOW = best end
        if kind == "after" then table.remove(TIMERS, idx); bt.fn() else bt.nxt = bt.nxt + bt.s; bt.fn() end
    end
    NOW = target
end
function liveTickers() local n = 0; for _, t in ipairs(TICKERS) do if not t.dead then n = n + 1 end end; return n end

-- ---------------------------------------------------------------- the game's meter
Enum = { DamageMeterSessionType = { Overall = 0, Current = 1 }, DamageMeterType = { DamageDone = 0, HealingDone = 1 },
         AddOnRestrictionType = { Combat = 1, Encounter = 2 } }
DMG, HEAL = {}, {}
DUR = 42.4
AVAILABLE = true
SEAL = false                       -- the whole session secret (indexing it throws)
READS = { [0] = 0, [1] = 0 }       -- session reads per meter type
FIELDS = {}                        -- every field read on a spied (someone else's) row
function src(name, cls, tot, aps, own)
    return { name = name, classFilename = cls, totalAmount = tot, amountPerSecond = aps, isLocalPlayer = own }
end
-- someone else's row, every field read recorded
function spy(row)
    return setmetatable({}, { __index = function(_, k) FIELDS[#FIELDS + 1] = k; return row[k] end })
end
METER = {
    GetCombatSessionFromType = function(st, kind)
        if st ~= Enum.DamageMeterSessionType.Current then error("not the Current session") end
        READS[kind] = READS[kind] + 1
        if SEAL then return SEALED end
        return { combatSources = (kind == 0) and DMG or HEAL }
    end,
    GetSessionDurationSeconds = function(st) return DUR end,
    IsDamageMeterAvailable = function() return AVAILABLE end,
}
C_DamageMeter = METER
'''


def boot(pre=''):
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    if pre:
        L.execute(pre)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    load(SAFETY, '@Safety.lua')('WowCompanion')
    # the core's sink: every line kept; the pushes counted
    L.execute('''
        SENT, PUSHES, PUSHAT = {}, 0, {}
        WowCompanion.send = function(s) SENT[#SENT + 1] = s end
        WowCompanion.push = function() PUSHES = PUSHES + 1; PUSHAT[#SENT] = true end
        WowCompanion.snapshot = function(reason) end
    ''')
    load(AURAS, '@Auras.lua')('WowCompanionCharacter')
    return L


def docs(L, start=0, typ='dmeter'):
    out = []
    for i in range(start + 1, int(L.eval('#SENT')) + 1):
        s = L.eval('SENT[%d]' % i)
        try:
            d = json.loads(s)
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == typ:
            out.append(d)
    return out


def raw(L, start=0):
    """the dmeter lines as sent (the buff list's own documents left out)"""
    return [s for s in (L.eval('SENT[%d]' % i) for i in range(start + 1, int(L.eval('#SENT')) + 1)) if '"type":"dmeter"' in s]


def pushed_each(L, start=0):
    """every dmeter line sent after [start] was followed by a push before the next line"""
    idx = [i for i in range(start + 1, int(L.eval('#SENT')) + 1) if '"type":"dmeter"' in L.eval('SENT[%d]' % i)]
    return bool(idx) and all(L.eval('PUSHAT[%d]' % i) is True for i in idx)


def n_sent(L):
    return int(L.eval('#SENT'))


def clean(L, start=0):
    """no sentinel (secret / absent / threw) and no guarded encode in anything sent"""
    lines = raw(L, start)
    return all(not any(c in s for c in ('\x01', '\x02', '\x03')) for s in lines) and L.eval('WowCompanion.encStats.guarded') == 0


# ================================================================ STATIC
SL = lupa.LuaRuntime()
comp = SL.eval('function(s, n) local f, e = loadstring(s, n); return e end')
check(comp(AURAS, 'Auras.lua') is None, "Lua 5.1 compiles Auras.lua with the meter in it (200 locals, 60 upvalues)")
check(re.search(r'^local AV = "a11"', AURAS, re.M) is not None and re.search(r'^    local DV = "d5"', BLOCK, re.M) is not None,
      "the version stamps: Auras a11 (a9 the meter; a10 the aura sheet's fields; a11 the Collections room's keys), the meter's own d5 (its documents' v)")
toc = open(F_TOC, encoding='utf-8').read().splitlines()
check(toc[-2:] == ['Character.lua', 'Auras.lua'] and any(ln.startswith('## Version: Set ') for ln in toc),
      "no new add-on file and no .toc edit (the project's rule): the Character add-on's file list is as it was", toc[-3:])
blk = [ln for ln in BLOCK.splitlines() if ln.strip() and not ln.lstrip().startswith('--')]
check(BLOCK.endswith('end\n') and blk[0] == 'do' and blk[-1] == 'end' and all(ln.startswith('    ') for ln in blk[1:-1]),
      "the meter is ONE `do ... end` block at the end of Auras.lua")
before = AURAS[:AURAS.index(MARK)]
check(len(re.findall(r'^local ', before, re.M)) == 45 and not re.findall(r'^local ', BLOCK, re.M),
      "it adds no top-level local (Auras.lua keeps its 45 of the 200: a10's aura sheet added TIP_LINES and kindOf)")
code = '\n'.join(re.sub(r'--.*$', '', ln) for ln in BLOCK.splitlines())
check('..' not in code.replace('...', ''), "nothing is concatenated (no '..' outside comments): no game value can poison a string")
BAD = [r'\bSetBinding\b', r'\bSaveBindings\b', r'\bSetCVar\b', r'\bPlaceAction\b', r'\bPickup\w*\b', r'\bShowUIPanel\b',
       r'\bHideUIPanel\b', r'\bResetAllCombatSessions\b', r'\bSetOverrideBinding\w*\b', r'\bSlashCmdList\b', r'\bOnUpdate\b']
hits = [p for p in BAD if re.search(p, code)]
check(not hits, "read-only: no binding, no setting, no reset of the player's meter, no slash command, no OnUpdate", hits)

# ================================================================ NO DATA, NO METER
L = boot()
L.execute('fire("PLAYER_ENTERING_WORLD")')
d = docs(L)
check(len(d) == 1 and d[0]['st'] == 'none' and d[0]['v'] == 'd5', "logged in out of a fight with an empty meter: one 'none' document", d)
check(L.eval('liveTickers()') == 0, "no ticker out of a fight")
L.execute('fire("PLAYER_REGEN_ENABLED")')
check(len(docs(L)) == 1, "the same 'none' again is not re-sent")

L = boot('C_DamageMeter = nil')
L.execute('fire("PLAYER_ENTERING_WORLD")')
d = docs(L)
check(len(d) == 1 and d[0]['st'] == 'off' and d[0]['why'] == 'api', "no C_DamageMeter on the client: 'off' (api), nothing invented", d)
L = boot('Enum.DamageMeterType = nil')
L.execute('fire("PLAYER_ENTERING_WORLD")')
check(docs(L)[-1].get('why') == 'api', "no DamageMeterType enum: 'off' (api)")
L = boot('AVAILABLE = false')
L.execute('fire("PLAYER_ENTERING_WORLD")')
check(docs(L)[-1] == {'type': 'dmeter', 'v': 'd5', 'st': 'off', 'why': 'unavailable'}, "the game says its meter is unavailable: 'off'",
      docs(L))
L = boot('AVAILABLE = false; COMBAT = true')
L.execute('fire("PLAYER_REGEN_DISABLED"); advance(3)')
check([x['st'] for x in docs(L)] == ['off'] and L.eval('READS[0]') == 0 and L.eval('liveTickers()') == 0,
      "... and in a fight (d4): 'off' at its start, no ticker, the sessions never read", [x['st'] for x in docs(L)])
L = boot('C_DamageMeter = nil')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); advance(3); COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check([x['st'] for x in docs(L)] == ['off'] and L.eval('liveTickers()') == 0,
      "no C_DamageMeter, a whole fight: one 'off', no ticker", [x['st'] for x in docs(L)])

# ================================================================ IN A FIGHT: the others secret, your own row plain
FIGHT = '''
    DMG = { spy(src(SECRETV, "WARRIOR", SECRETV, SECRETV, false)), src("Korvash", "SHAMAN", 12000, 300.4, true),
            spy(src(SECRETV, "MAGE", SECRETV, SECRETV, false)) }
    HEAL = { spy(src(SECRETV, "PRIEST", SECRETV, SECRETV, false)), src("Korvash", "SHAMAN", 1500, 37.6, true) }
'''
L = boot(FIGHT)
L.execute('fire("PLAYER_ENTERING_WORLD"); advance(2)')
n0 = n_sent(L)
L.execute('COMBAT = true; READS = { [0] = 0, [1] = 0 }; FIELDS = {}; fire("PLAYER_REGEN_DISABLED")')
d = docs(L, n0)
check(len(d) == 1 and d[0] == {'type': 'dmeter', 'v': 'd5', 'st': 'fight'},
      "the fight starts: the fight line at once, nothing read on the edge (Current may not have rolled yet)", d)
check(L.eval('READS[0]') == 0 and L.eval('liveTickers()') == 1, "one ticker, no read yet")
L.execute('advance(1)')
d = docs(L, n0)
me = d[-1].get('me') if d else None
check(len(d) == 2 and d[-1]['st'] == 'fight' and me == {'d': 300, 't': 12000, 'r': 2, 'n': 3, 'hd': 38, 'ht': 1500},
      "a tick later: your DPS and total, your place (2nd of 3) and your healing", d[-1:])
check('g' not in d[-1] and 'h' not in d[-1], "no group list in a fight (the others are secret)")
fields = set(L.eval('FIELDS').values())
check(fields == {'isLocalPlayer'}, "the others' rows: only isLocalPlayer read (never a name or an amount)", fields)
check(L.eval('READS[0]') == 1 and L.eval('READS[1]') == 1, "one damage and one healing read per tick")
check(pushed_each(L, n0), "each new document is pushed (the bottom screen sees it now, not at the next heartbeat)")
n1 = n_sent(L)
L.execute('advance(3)')
check(not docs(L, n1) and L.eval('READS[0]') == 4, "three more ticks with the same numbers: read, but nothing sent")
L.execute('DMG[2].totalAmount = 15000; DMG[2].amountPerSecond = 310; advance(1)')
d = docs(L, n1)
check(len(d) == 1 and d[0]['me']['t'] == 15000 and d[0]['me']['d'] == 310, "your numbers moved: one new document", d)
t0 = int(L.eval('#TIMERS'))
L.execute('''for i = 1, 20 do fire("DAMAGE_METER_CURRENT_SESSION_UPDATED"); fire("DAMAGE_METER_COMBAT_SESSION_UPDATED") end''')
check(int(L.eval('#TIMERS')) == t0, "the meter's own events in a fight queue nothing (the ticker reads)")
check(clean(L), "nothing secret, absent or threw ever reached the wire; the encoder's guard never ran")


# ================================================================ LEAVING THE FIGHT: the lag, then the full list
L.execute('COMBAT = false; READS = { [0] = 0, [1] = 0 }; n2 = #SENT; fire("PLAYER_REGEN_ENABLED")')
n2 = int(L.eval('n2'))
check(L.eval('liveTickers()') == 0, "the fight ended: the ticker is gone")
d = docs(L, n2)
check(len(d) == 1 and d[0]['st'] == 'done', "out of the fight: a 'done' document at once", d)
done = d[0]
check(done.get('hid') == 3 and [r['n'] for r in done.get('g', [])] == ['Korvash'] and done['g'][0].get('me') is True
      and done['g'][0]['r'] == 2, "the others still read secret (the declassification lag): only your row, 3 hidden", done)
check(done.get('dur') == 42 and done['me']['r'] == 2, "the fight's seconds and your place")
check(all('s' not in r for r in done['g'] + done['h']), "no share while anything in the list is hidden (never of a partial whole)")
L.execute('''
    DMG = { src("Grimtusk", "WARRIOR", 30000, 714.2, false), src("Korvash", "SHAMAN", 15000, 310, true),
            src("Ellie-Stormrage", "MAGE", 9000, 214, false), src("Wolf", nil, 1200, 28.6, false), src("Totem", nil, 0, 0, false) }
    HEAL = { src("Mender", "PRIEST", 22000, 523.8, false), src("Korvash", "SHAMAN", 1500, 37.6, true), src("Grimtusk", "WARRIOR", 0, 0, false) }
    advance(0.5)
''')
d = docs(L, n2)
full = d[-1]
check(len(d) == 2 and 'hid' not in full, "half a second later (the first retry) the list reads plain: nothing hidden", d[-1:])
check([(r['n'], r.get('c'), r['d'], r['t'], r['r']) for r in full['g']] ==
      [('Grimtusk', 'WARRIOR', 714, 30000, 1), ('Korvash', 'SHAMAN', 310, 15000, 2), ('Ellie-Stormrage', 'MAGE', 214, 9000, 3),
       ('Wolf', None, 29, 1200, 4)],
      "the group's damage, largest first: name, class, DPS, total, place (a pet without a class kept; a 0 row left out)",
      [(r['n'], r.get('c'), r['d'], r['t'], r['r']) for r in full['g']])
check([r.get('me') for r in full['g']] == [None, True, None, None], "your row marked, no other")
check([r.get('s') for r in full['g']] == [54, 27, 16, 2] and [r.get('s') for r in full['h']] == [94, 6],
      "each row's share of the whole list, in whole percent (30000 of 55200 = 54)", ([r.get('s') for r in full['g']], [r.get('s') for r in full['h']]))
check([(r['n'], r['t']) for r in full['h']] == [('Mender', 22000), ('Korvash', 1500)], "the healing list: who healed, largest first",
      full.get('h'))
check(full['me'] == {'d': 310, 't': 15000, 'r': 2, 'n': 5, 'hd': 38, 'ht': 1500}, "your own numbers again", full['me'])
reads = L.eval('READS[0]')
L.execute('advance(20)')
check(L.eval('READS[0]') == reads and len(docs(L, n2)) == 2, "nothing hidden: no more retries, nothing more sent")
check(clean(L), "still nothing secret on the wire")

# the heartbeat: the last document again, inside the snapshot's own flush
n3 = n_sent(L); p3 = L.eval('PUSHES')
L.execute('WowCompanion.snapshot("heartbeat")')
check(raw(L, n3) == [raw(L, n2)[-1]] and L.eval('PUSHES') == p3, "the core heartbeat re-sends the last document, with no push of its own")
n3b = n_sent(L)
L.execute('WowCompanion.snapshot("ACTIONBAR_UPDATE_STATE")')
check(not raw(L, n3b), "... and only on the heartbeat-like reasons")

# ================================================================ THE RETRIES ARE BOUNDED, AND A NEW FIGHT ENDS THEM
L = boot(FIGHT)
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); advance(2)')
L.execute('COMBAT = false; READS = { [0] = 0, [1] = 0 }; fire("PLAYER_REGEN_ENABLED"); advance(60)')
check(L.eval('READS[0]') == 5, "rows that stay secret: the read at the end and 4 retries (0.5, 1.5, 3.5, 7.5 s), then it stops",
      L.eval('READS[0]'))
L = boot(FIGHT)
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); advance(2)')
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); n4 = #SENT')
L.execute('COMBAT = true; FIELDS = {}; fire("PLAYER_REGEN_DISABLED"); READS = { [0] = 0, [1] = 0 }; advance(10)')
d = docs(L, int(L.eval('n4')))
check(all(x['st'] == 'fight' for x in d) and L.eval('READS[0]') == 10, "a new pull within the retries: they never run (only the fight's ticks)",
      [x['st'] for x in d])
check(set(L.eval('FIELDS').values()) == {'isLocalPlayer'}, "... and the new fight reads no one else's fields either")

# the restriction lifting: the exact moment to read again (Combat only)
L = boot(FIGHT)
L.execute('fire("PLAYER_ENTERING_WORLD"); READS = { [0] = 0, [1] = 0 }')
L.execute('fire("ADDON_RESTRICTION_STATE_CHANGED", Enum.AddOnRestrictionType.Encounter)')
check(L.eval('READS[0]') == 0, "another restriction lifting: no read")
L.execute('fire("ADDON_RESTRICTION_STATE_CHANGED", Enum.AddOnRestrictionType.Combat)')
check(L.eval('READS[0]') == 1, "the Combat restriction lifting out of a fight: one read")
L.execute('fire("ADDON_RESTRICTION_STATE_CHANGED", SECRETV)')
check(L.eval('READS[0]') == 1, "a secret restriction type is not compared (no read, no error)")

# ================================================================ OUT OF A FIGHT: coalesced reads, solo, a raid
L = boot('''
    DMG = { src("Korvash", "WARRIOR", 5000, 125, true) }
    HEAL = { src("Korvash", "WARRIOR", 0, 0, true) }
''')
L.execute('fire("PLAYER_ENTERING_WORLD"); READS = { [0] = 0, [1] = 0 }; n5 = #SENT')
check(docs(L)[-1].get('h') is None and docs(L)[-1]['me'] == {'d': 125, 't': 5000, 'r': 1, 'n': 1},
      "solo, a warrior: the damage line only, no healing list, no healing numbers", docs(L)[-1])
L.execute('for i = 1, 30 do fire("DAMAGE_METER_CURRENT_SESSION_UPDATED") end; fire("DAMAGE_METER_COMBAT_SESSION_UPDATED")')
check(L.eval('READS[0]') == 0, "the meter's events out of a fight: nothing read at once")
L.execute('advance(1.0)')
check(L.eval('READS[0]') == 1, "... one read a second later for the whole burst (you died and the group fights on)")
L.execute('DMG = {}; HEAL = {}; fire("DAMAGE_METER_RESET"); advance(1.0)')
check(docs(L)[-1]['st'] == 'none', "the meter reset: 'none'")

raid = ['src("P%d", "ROGUE", %d, %d, false)' % (i, 100000 - i * 1000, 2000 - i * 10) for i in range(1, 14)]
raid.insert(13, 'src("Korvash", "SHAMAN", 500, 9, true)')
raid.append('src("P99", "ROGUE", 100, 2, false)')
L = boot('DMG = { %s }' % ', '.join(raid))
L.execute('fire("PLAYER_ENTERING_WORLD")')
g = docs(L)[-1]['g']
check(len(g) == 10 and g[-1].get('me') is True and g[-1]['r'] == 14 and [r['r'] for r in g[:9]] == list(range(1, 10)),
      "a raid of 15: the top nine, and you (14th) in the tenth place", [(r['n'], r['r']) for r in g])
check(g[0]['s'] == 8 and g[-1]['s'] == 0, "... the shares are of all 15 rows, not of the ten sent (99000 of 1209600 = 8%)", (g[0]['s'], g[-1]['s']))

# ================================================================ IN A FIGHT ON THE THOR (d5): your own row's numbers secret too
# measured 2026-11-28 (1.60.1): in a fight isLocalPlayer and classFilename read plain, your row's name, totalAmount and
# amountPerSecond secret, GetSessionDurationSeconds plain. So the fight line is your place and the fight's length, no numbers.
THOR = '''
    DMG = { spy(src(SECRETV, "WARRIOR", SECRETV, SECRETV, false)), src(SECRETV, "DRUID", SECRETV, SECRETV, true),
            spy(src(SECRETV, "MAGE", SECRETV, SECRETV, false)) }
    HEAL = { src(SECRETV, "DRUID", SECRETV, SECRETV, true) }
'''
L = boot(THOR)
L.execute('fire("PLAYER_ENTERING_WORLD"); advance(2)')
n0 = n_sent(L)
L.execute('COMBAT = true; FIELDS = {}; fire("PLAYER_REGEN_DISABLED"); advance(1)')
d = docs(L, n0)
check(len(d) == 2 and d[-1] == {'type': 'dmeter', 'v': 'd5', 'st': 'fight', 'me': {'r': 2, 'n': 3}, 'dur': 42},
      "the Thor's fight: your place (2nd of 3, from isLocalPlayer alone) and the fight's length, none of your secret numbers", d[-1:])
check(set(L.eval('FIELDS').values()) == {'isLocalPlayer'}, "... and the others' rows: only isLocalPlayer read",
      set(L.eval('FIELDS').values()))
n1 = n_sent(L)
L.execute('advance(3)')
check(not docs(L, n1), "the same place and length: nothing more sent")
L.execute('DUR = 45.2; advance(1)')
check([x.get('dur') for x in docs(L, n1)] == [45], "the fight's length moved: one new line", docs(L, n1))
check(clean(L), "the Thor's secret row never reached the wire")
L = boot('''
    DMG = { src(SECRETV, "DRUID", SECRETV, SECRETV, true) }
    HEAL = {}
''')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); advance(1)')
check(docs(L)[-1] == {'type': 'dmeter', 'v': 'd5', 'st': 'fight', 'me': {'r': 1, 'n': 1}, 'dur': 42},
      "solo on the Thor: 1st of 1 (the app says only the fight and its length)", docs(L)[-1])

# ================================================================ A SEALED (SECRET) SESSION, A RELOAD MID-FIGHT, MISSING EVENTS
L = boot(FIGHT + 'SEAL = true')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); advance(3)')
check([x['st'] for x in docs(L)] == ['fight', 'fight'] and 'me' not in docs(L)[-1] and docs(L)[-1].get('dur') == 42,
      "a fight with the whole session secret: the fight line, then its length (d5), no numbers", docs(L))
L.execute('COMBAT = false; READS = { [0] = 0, [1] = 0 }; fire("PLAYER_REGEN_ENABLED")')
check(docs(L)[-1]['st'] == 'done' and docs(L)[-1].get('hid') == 2 and 'g' not in docs(L)[-1],
      "after it, still sealed: 'done' with the lists hidden (one per meter type), so it retries", docs(L)[-1])
L.execute('SEAL = false; advance(0.5)')
check(docs(L)[-1].get('hid') == 3 and docs(L)[-1]['g'][0]['n'] == 'Korvash', "unsealed but the rows still secret: your row, 3 hidden")
check(clean(L), "a sealed session never put a sentinel on the wire")

L = boot(FIGHT + 'COMBAT = true')
L.execute('fire("PLAYER_ENTERING_WORLD"); advance(1)')
check(L.eval('liveTickers()') == 1 and docs(L)[-1]['me']['t'] == 12000, "a /reload in the middle of a fight: the ticker starts again")
L.execute('COMBAT = false; fire("PLAYER_ENTERING_WORLD")')
check(L.eval('liveTickers()') == 0 and docs(L)[-1]['st'] == 'done', "... and a zone-in after it ends the fight")

L = boot('UNKNOWN.ADDON_RESTRICTION_STATE_CHANGED = true')
caps = docs(L, 0, 'cap')
check(any(c.get('dmeter') == 'd5' and c.get('missingEvents') == ['ADDON_RESTRICTION_STATE_CHANGED'] for c in caps),
      "an event this client does not have is reported (cap), not guessed", caps)

# d3 (the first Thor run): after a login the game's "current" session said 4264597 s - an old fight, not this play's: 'none'
L = boot('DUR = 4264597')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); COMBAT = false; n3 = #SENT; fire("PLAYER_REGEN_ENABLED")')
d = docs(L, int(L.eval('n3')))
check(d and d[-1]['st'] == 'none', "a 49-day session (a stale one after a login): nothing to show ('none')", d)

# d4: every event inside one pcall - an error in the meter's code never reaches the frame's caller (the buff list's frames share the
# client's events): a C_Timer that throws on a fight's start and its end
L = boot(FIGHT + 'C_Timer.NewTicker = function() error("no ticker") end; C_Timer.After = function() error("no timer") end')
ok = L.eval('pcall(function() COMBAT = true; fire("PLAYER_REGEN_DISABLED"); COMBAT = false; fire("PLAYER_REGEN_ENABLED"); '
            'fire("DAMAGE_METER_RESET") end)')
check(ok is True and docs(L) and docs(L)[0]['st'] == 'fight', "a timer that throws: the events raise nothing (the fight line still went)",
      [x['st'] for x in docs(L)])

print('ALL PASS (%d checks)' % passes if fails == 0 else '%d FAILED (of %d)' % (fails, fails + passes))
sys.exit(1 if fails else 0)

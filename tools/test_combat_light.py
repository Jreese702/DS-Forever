"""LIGHTER ADD-ONS IN FIGHTS (test build 1529; the user's pick 2026-11-24, "Lighter add-ons + log (Recommended)" = "Slower log polling,
fewer add-on flushes in fights, no 15 s snapshot mid-fight, less per-frame Lua work"). Runs the REAL Safety.lua, Sink.lua (sink2) and
Core.lua (core2) in Lua 5.1 (lupa) under the shared stubbed game (wowstub.GAME), C_Log.LogMessage captured as the log's lines:
  - sink2: the throttle's interval 0.2 s out of a fight, 0.3 s in one (InCombatLockdown); measured: the flushes a second of a stream of
    pushes every 0.1 s (the position ticker while walking), out of a fight and in one
  - sink2: WC.push makes no closure per call (the end-of-frame callback is the same function every time)
  - core2: the 15 s heartbeat out of a fight = the full snapshot (as before); in a fight = one tiny {"type":"beat"} and NO snapshot;
    the snapshot owed goes out at PLAYER_REGEN_ENABLED, once; a fight's end with nothing owed = the usual (deduped) snapshot
  - core3 (PR 615, based on a pull request by RenaeTheRaven): the heartbeat in stages (WC.heartbeatStaged), one collect per frame (bar,
    equipment, player + map, bags, then the emit), the same "full" document, a second heartbeat while one runs dropped; and our two
    fixes: a full snapshot sent mid-chain makes the last stage send nothing (no older bar after the newer one, lastBar kept), and a
    fight that starts mid-chain stops it at the next stage (heartOwed set, nothing more collected)
  - core4 (test build 1550, the user: "I dont see the buffs in my party bar?"): a sixth stage, its own frame, calls
    WC.snapshot("heartbeat") with WC.hbRiding set, so every add-on riding the heartbeat (Auras, Character, Quests, Chat, Hub, ...)
    resends again; Core's own body returns at once there (no second "full", nothing collected); it runs after a mid-chain race too
  - core5 (issue 657, the fight-edge stutter): the fight's edges build nothing in their frame (the start no full document at all, the end
    its snapshot EDGE_QUIET later, one collect per frame, its riders last); ACTIONBAR_SLOT_CHANGED / _PAGE_CHANGED / UPDATE_BINDINGS /
    BAG_UPDATE_DELAYED coalesced into one snapshot a second (trailing edge kept), checked first by a cheap bar signature (our own
    override bindings change nothing there: no collect); ACTIONBAR_UPDATE_USABLE / _STATE / GET_ITEM_INFO_RECEIVED no longer Core's
  - PadMap m218 in the stubbed world (wowstub.boot_world): at the pull and at the fight's end no padmap collected in the edge frame and
    ONE for the edge (the frame after), the router's bindings still set in the edge frame, nothing left for the lockdown, the fight
    start's 360-slot macro walk the kept one; 15 UPDATE_BINDINGS = one lbmap
  - nothing of the game written (wowstub's spies)
Run: python -B tools/test_combat_light.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import GAME, lupa, docs  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADDON = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion')
FILES = ['Safety.lua', 'Sink.lua', 'Core.lua']
passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


L = lupa.LuaRuntime(unpack_returned_tuples=True)
L.execute(GAME)
L.execute(r'''
LOG = {}
C_Log = { LogMessage = function(s) LOG[#LOG + 1] = s; return true end }
''')
load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
for n in FILES:
    load(open(os.path.join(ADDON, n), encoding='utf-8').read(), '@' + n)('WowCompanion')
L.execute(r'''
SNAPS2 = {}
REAL_SNAP = WowCompanion.snapshot
WowCompanion.snapshot = function(r) SNAPS2[#SNAPS2 + 1] = r; return false end
REAL_HB = WowCompanion.heartbeatStaged
WowCompanion.heartbeatStaged = function() SNAPS2[#SNAPS2 + 1] = "heartbeat" end
''')

sink = open(os.path.join(ADDON, 'Sink.lua'), encoding='utf-8').read()
core = open(os.path.join(ADDON, 'Core.lua'), encoding='utf-8').read()
check('WC.SINKV = "sink2"' in sink, 'Sink.lua carries sink2')
check('local COREV = "core6"' in core, 'Core.lua carries core6 (int/1577: core5 router + the fb1 rider queue; core4 kept: the heartbeat in stages, its riders in a sixth)')

W = L.eval('WowCompanion')
L.execute('COMBAT = false')
check(abs(W.flushInterval() - 0.2) < 1e-9, 'out of a fight: 0.2 s, as before', W.flushInterval())
L.execute('COMBAT = true')
check(abs(W.flushInterval() - 0.3) < 1e-9, 'in a fight: 0.3 s', W.flushInterval())
L.execute('COMBAT = false')


def nlog():
    return int(L.eval('#LOG'))


def pad_bursts(start):
    """the flushes since [start]: runs of pad lines"""
    n, inrun = 0, False
    for i in range(start + 1, nlog() + 1):
        p = L.eval('LOG[%d]' % i).startswith('WCB1|pad|')
        if p and not inrun: n += 1
        inrun = p
    return n


def flushes_per_second(combat, secs=10):
    L.execute('COMBAT = %s' % ('true' if combat else 'false'))
    L.execute('runTimers(NOW + 5)')
    n0 = nlog()
    steps = int(secs / 0.1)
    for _ in range(steps):
        # the position ticker's push: a document written, then the throttled push
        L.execute('WowCompanion.send(WowCompanion.encode({ type = "pos", map = { x = NOW } })); WowCompanion.pushThrottled(); runTimers(NOW + 0.1)')
    L.execute('runTimers(NOW + 1)')
    return pad_bursts(n0) / float(secs)


calm = flushes_per_second(False)
fight = flushes_per_second(True)
print('MEASURED: walking, a push every 0.1 s: %.1f flushes/s out of a fight, %.1f in a fight (%d%% fewer)' % (calm, fight, round(100 - 100 * fight / calm)))
check(4.0 <= calm <= 5.2, 'out of a fight: ~5 flushes a second as before', calm)
check(2.4 <= fight <= 3.6, 'in a fight: ~3 flushes a second (the 0.1 s ticker lands on 0.3 or 0.4 s)', fight)
L.execute('COMBAT = false')

# sink2: WC.push's end-of-frame callback is one function, not a new closure per call
L.execute(r'''
PUSHFN = {}
local after = C_Timer.After
C_Timer.After = function(s, fn) if s == 0 then PUSHFN[#PUSHFN + 1] = fn end; return after(s, fn) end
for i = 1, 3 do WowCompanion.send("{}"); WowCompanion.push(); runTimers(NOW + 0.5) end
C_Timer.After = after
''')
check(int(L.eval('#PUSHFN')) == 3 and L.eval('PUSHFN[1] == PUSHFN[2] and PUSHFN[2] == PUSHFN[3]'),
      'WC.push: the same callback every time (no closure per push)', int(L.eval('#PUSHFN')))

# ------------------------------------------------------------------ core2: the heartbeat
L.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 1)')
hb = L.eval('(function() for _, t in ipairs(TICKERS) do if t.s == 15.0 then return t end end end)()')
check(hb is not None, 'the 15 s heartbeat ticker is there')


def docs_since(start):
    out = []
    for i in range(start + 1, nlog() + 1):
        s = L.eval('LOG[%d]' % i)
        parts = s.split('|', 3)
        if len(parts) == 4 and parts[0] == 'WCB1' and parts[2] == '1/1':
            try:
                out.append(json.loads(parts[3]))
            except Exception:
                pass
    return out


L.execute('SNAPS2 = {}; COMBAT = false')
hb.fn()
check(list(L.eval('SNAPS2').values()) == ['heartbeat'], 'out of a fight: the full heartbeat snapshot, as before', list(L.eval('SNAPS2').values()))

L.execute('SNAPS2 = {}; COMBAT = true')
n0 = nlog()
hb.fn(); L.execute('runTimers(NOW + 1)')
hb.fn(); L.execute('runTimers(NOW + 1)')
d = docs_since(n0)
check(int(L.eval('#SNAPS2')) == 0, 'in a fight: no full snapshot built', list(L.eval('SNAPS2').values()))
check(d == [{'type': 'beat', 'v': 'core6'}, {'type': 'beat', 'v': 'core6'}], 'in a fight: one tiny beat a heartbeat (the app\'s live clock)', d)
check(pad_bursts(n0) >= 1, 'the beat is flushed (it reaches the app)', pad_bursts(n0))

L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(list(L.eval('SNAPS2').values()) == [], 'core5: the fight ends: nothing built in the edge frame', list(L.eval('SNAPS2').values()))
L.execute('runTimers(NOW + 0.5)')
check(list(L.eval('SNAPS2').values()) == ['heartbeat'], 'the fight ends: the owed heartbeat snapshot, once (core5: EDGE_QUIET later)', list(L.eval('SNAPS2').values()))

# ------------------------------------------------------------------ core3: the staged heartbeat, one stage per frame
L.execute(r'''
WC = WowCompanion
ORDER = {}
BARN = 1
WC.collectActionBar = function() ORDER[#ORDER + 1] = "bar"; return { { slot = BARN } } end
WC.collectEquipped = function() ORDER[#ORDER + 1] = "equipped"; return { head = 1 } end
WC.collectPlayer = function() ORDER[#ORDER + 1] = "player"; return { hp = 1 } end
WC.collectMapSafe = function() ORDER[#ORDER + 1] = "map"; return { ok = true } end
WC.collectBags = function() ORDER[#ORDER + 1] = "bags"; return { n = 1 } end
EMITS = {}
REAL_EMIT = WC.emit
WC.emit = function(d) EMITS[#EMITS + 1] = d end
-- one frame: the earliest timer that is due now, and only that one
function oneFrame()
    local best, bi = nil, nil
    for i, t in ipairs(TIMERS) do if t.at <= NOW and (not best or t.at < best.at) then best, bi = t, i end end
    if best then table.remove(TIMERS, bi); best.fn() end
end
function orderText() local t = {} for i, v in ipairs(ORDER) do t[i] = v end return table.concat(t, ",") end
-- core4: an add-on riding the heartbeat, as Auras.lua does (hooksecurefunc(WC, "snapshot", ...)): the real Core body, then the rider
RIDES = {}
WC.snapshot = function(r, ...) local v = REAL_SNAP(r, ...); RIDES[#RIDES + 1] = r; return v end
function rideText() local t = {} for i, v in ipairs(RIDES) do t[i] = v end return table.concat(t, ",") end
''')
L.execute('COMBAT = false; runTimers(NOW + 60); TIMERS = {}; REAL_HB()')
check(L.eval('orderText()') == '', 'staged: nothing collected in the frame the heartbeat fires', L.eval('orderText()'))
L.execute('REAL_HB()')
frames = []
rides = []
for _ in range(6):
    L.execute('oneFrame()'); frames.append(L.eval('orderText()')); rides.append(L.eval('rideText()'))
check(frames == ['bar', 'bar,equipped', 'bar,equipped,player,map', 'bar,equipped,player,map,bags', 'bar,equipped,player,map,bags',
                 'bar,equipped,player,map,bags'],
      'staged: one collect per frame (bar / equipment / player + map / bags / emit / riders), nothing collected by the riders\' frame', frames)
check(rides == ['', '', '', '', '', 'heartbeat'],
      'core4: the heartbeat\'s riders run (WC.snapshot("heartbeat") hooks), in the sixth frame alone, once', rides)
check(L.eval('WC.hbRiding') is False, 'core4: the riding flag is down after the riders')
check(int(L.eval('#EMITS')) == 1 and L.eval('EMITS[1].type') == 'full' and L.eval('EMITS[1].reason') == 'heartbeat'
      and L.eval('EMITS[1].bags.n') == 1 and L.eval('EMITS[1].map.ok') and L.eval('EMITS[1].equipped.head') == 1,
      'staged: one "full" heartbeat document with everything, sent in the last frame (and a second call while busy dropped)',
      int(L.eval('#EMITS')))
L.execute('oneFrame(); ORDER = {}; REAL_HB(); for i = 1, 6 do oneFrame() end')
check(L.eval('orderText()') == 'bar,equipped,player,map,bags' and int(L.eval('#EMITS')) == 2, 'staged: the next heartbeat runs again once done',
      L.eval('orderText()'))

# fix (a): an event's snapshot mid-chain (a newer bar): the last stage sends nothing, and the dedup key stays the NEWER bar
L.execute('EMITS = {}; ORDER = {}; BARN = 1; REAL_HB(); oneFrame(); oneFrame()')     # stage 1 collected the OLD bar (slot 1)
L.execute('BARN = 2; REAL_SNAP("ACTIONBAR_SLOT_CHANGED")')                          # the newer bar goes out now
check(int(L.eval('#EMITS')) == 1 and L.eval('EMITS[1].reason') == 'ACTIONBAR_SLOT_CHANGED' and L.eval('EMITS[1].actionbar[1].slot') == 2,
      'race: the event snapshot mid-chain sends the newer bar', int(L.eval('#EMITS')))
L.execute('RIDES = {}; for i = 1, 4 do oneFrame() end')
check(int(L.eval('#EMITS')) == 1, 'race: the chain\'s last stage sends NOTHING after it (no older bar after the newer one)', int(L.eval('#EMITS')))
check(L.eval('rideText()') == 'heartbeat', 'core4 race: the riders still run after a mid-chain race', L.eval('rideText()'))
check(L.eval('REAL_SNAP("ACTIONBAR_SLOT_CHANGED")') is False and int(L.eval('#EMITS')) == 1,
      'race: lastBar is still the newer bar (the same bar again is deduped, not resent)', int(L.eval('#EMITS')))
L.execute('BARN = 1; REAL_HB(); for i = 1, 6 do oneFrame() end')
check(int(L.eval('#EMITS')) == 2 and L.eval('EMITS[2].reason') == 'heartbeat', 'race: the next heartbeat with nothing in between sends as usual',
      int(L.eval('#EMITS')))

# fix (b): a fight that starts mid-chain stops it at the next stage; the heartbeat is owed and goes out at the fight's end
L.execute('EMITS = {}; ORDER = {}; RIDES = {}; WC.heartOwed = false; COMBAT = false; REAL_HB(); oneFrame(); oneFrame()')
L.execute('COMBAT = true; for i = 1, 6 do oneFrame() end')
check(L.eval('orderText()') == 'bar,equipped' and int(L.eval('#EMITS')) == 0,
      'combat mid-chain: nothing more collected and nothing sent once the fight began', L.eval('orderText()'))
check(L.eval('rideText()') == '', 'core4: no riders in a fight (core2: nothing rides mid-fight)', L.eval('rideText()'))
check(L.eval('WC.heartOwed') is True, 'combat mid-chain: the heartbeat is owed (core2: it goes out at PLAYER_REGEN_ENABLED)')
L.execute('SNAPS2 = {}; COMBAT = false; WC.heartbeatStaged = function() SNAPS2[#SNAPS2 + 1] = "heartbeat" end; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 0.5)')
check(list(L.eval('SNAPS2').values()) == ['heartbeat'] and L.eval('WC.heartOwed') is False, 'combat mid-chain: the fight ends, the owed heartbeat starts',
      list(L.eval('SNAPS2').values()))
L.execute('runTimers(NOW + 1); ORDER = {}; REAL_HB(); for i = 1, 6 do oneFrame() end')
check(L.eval('orderText()') == 'bar,equipped,player,map,bags' and int(L.eval('#EMITS')) == 1, 'combat mid-chain: a stopped chain frees the next one',
      L.eval('orderText()'))
L.execute('EMITS = {}; ORDER = {}; WC.hbRiding = true')
check(L.eval('REAL_SNAP("heartbeat")') is False and int(L.eval('#EMITS')) == 0 and L.eval('orderText()') == '',
      'core4: WC.snapshot("heartbeat") while riding returns at once (no second full document, nothing collected)')
L.execute('WC.hbRiding = false; WC.emit = REAL_EMIT')

# ------------------------------------------------------------------ core5 (issue 657): the fight's edges and the bar's events
# the game's action slots / keys / page as plain getters (the bar's cheap signature reads these); the collectors are core3's stubs above
L.execute(r"""
ACT_T, KEYS_T = { [1] = { k = "spell", id = 100, tex = 11 } }, { ACTIONBUTTON1 = "PAD1" }
function GetActionInfo(i) local a = ACT_T[i]; if a then return a.k, a.id end end
function GetActionTexture(i) local a = ACT_T[i]; return a and a.tex or nil end
function GetBindingKey(cmd) return KEYS_T[cmd] end
function GetActionBarPage() return 1 end
WC.emit = function(d) EMITS[#EMITS + 1] = d end
-- one game frame: NOW moves on, every timer due by then runs once (a timer made in this frame waits for the next)
function frame(dt)
    NOW = NOW + (dt or 0.02)
    local due = {}
    for i = #TIMERS, 1, -1 do local t = TIMERS[i]; if t.at <= NOW then due[#due + 1] = t; table.remove(TIMERS, i) end end
    table.sort(due, function(a, b) return a.at < b.at end)
    for _, t in ipairs(due) do t.fn() end
end
function nBar() local n = 0 for _, v in ipairs(ORDER) do if v == "bar" then n = n + 1 end end return n end
-- the most collects any one frame paid, over n frames
function frames(n) local worst, before = 0, #ORDER
    for _ = 1, n do local b = #ORDER; frame(); local c = #ORDER - b; if c > worst then worst = c end end
    return worst, #ORDER - before end
function reset() ORDER, EMITS, RIDES = {}, {}, {} end
""")
L.execute('COMBAT = false; WC.heartOwed = false; runTimers(NOW + 5); TIMERS = {}; reset()')

# a bar change: ONE coalesced snapshot (the first of a quiet spell the next frame), one collect per frame, the riders last
L.execute('BARN = 10; ACT_T[2] = { k = "spell", id = 200, tex = 22 }; for i = 1, 10 do fire("ACTIONBAR_SLOT_CHANGED", i) end')
check(L.eval('orderText()') == '' and int(L.eval('#EMITS')) == 0, 'core5: ten ACTIONBAR_SLOT_CHANGED: nothing collected in their frame',
      L.eval('orderText()'))
worst, total = L.eval('frames')(12)
check(int(L.eval('nBar()')) == 1 and int(L.eval('#EMITS')) == 1 and L.eval('EMITS[1].reason') == 'ACTIONBAR_SLOT_CHANGED',
      'core5: ten slot changes in one frame = one bar collect and one "full" document', (int(L.eval('nBar()')), int(L.eval('#EMITS'))))
check(worst <= 2, 'core5: the coalesced snapshot is collected one piece a frame (at most player + map in one frame)', worst)
check(L.eval('rideText()') == 'ACTIONBAR_SLOT_CHANGED', 'core5: the add-ons riding WC.snapshot still run, once, after the document',
      L.eval('rideText()'))

# the trailing edge: another change inside the 1 s window waits for the window's end, then goes (never dropped)
L.execute('reset(); BARN = 11; ACT_T[3] = { k = "item", id = 300, tex = 33 }; fire("ACTIONBAR_SLOT_CHANGED", 3)')
L.eval('frames')(10)
check(int(L.eval('nBar()')) == 0, 'core5: a second change inside the 1 s window: nothing yet', int(L.eval('nBar()')))
L.eval('frames')(60)
check(int(L.eval('nBar()')) == 1 and int(L.eval('#EMITS')) == 1, 'core5: ... it goes at the window\'s end (the trailing edge kept)',
      (int(L.eval('nBar()')), int(L.eval('#EMITS'))))

# the cheap check: a BAG_UPDATE_DELAYED / UPDATE_BINDINGS that changed nothing the bar shows costs no bar collect at all
L.execute('runTimers(NOW + 5); reset(); n0 = WC.barSigs; fire("BAG_UPDATE_DELAYED"); fire("UPDATE_BINDINGS")')
L.eval('frames')(20)
check(int(L.eval('nBar()')) == 0 and int(L.eval('#EMITS')) == 0 and int(L.eval('WC.barSigs - n0')) == 1,
      'core5: BAG_UPDATE_DELAYED + UPDATE_BINDINGS with the bar unchanged: one signature read, no collect, no document',
      (int(L.eval('nBar()')), int(L.eval('WC.barSigs - n0'))))
# the bar's state events and the item-info bursts are not Core's any more (ActionBar's state document / Bags carry them)
L.execute('runTimers(NOW + 5); reset(); for i = 1, 30 do fire("GET_ITEM_INFO_RECEIVED", i) end; for i = 1, 10 do fire("ACTIONBAR_UPDATE_USABLE"); fire("ACTIONBAR_UPDATE_STATE") end')
L.eval('frames')(80)
check(int(L.eval('nBar()')) == 0 and int(L.eval('#EMITS')) == 0,
      'core5: 30 GET_ITEM_INFO_RECEIVED + 10 ACTIONBAR_UPDATE_USABLE / _STATE: no bar collect from Core', int(L.eval('nBar()')))
check(int(L.eval('#(EVT["GET_ITEM_INFO_RECEIVED"] or {})')) == 0 and int(L.eval('#(EVT["ACTIONBAR_UPDATE_USABLE"] or {})')) == 0
      and int(L.eval('#(EVT["ACTIONBAR_UPDATE_STATE"] or {})')) == 0, 'core5: Core no longer registers them')
# a real key change of the player's (the game's Key Bindings) still reaches the app
L.execute('runTimers(NOW + 5); reset(); BARN = 12; KEYS_T.ACTIONBUTTON2 = "PAD2"; fire("UPDATE_BINDINGS")')
L.eval('frames')(12)
check(int(L.eval('nBar()')) == 1 and int(L.eval('#EMITS')) == 1, 'core5: the player\'s own key change: the snapshot as before',
      (int(L.eval('nBar()')), int(L.eval('#EMITS'))))

# THE FIGHT'S START: nothing built in the edge frame, nothing for our own router's rebinding (its UPDATE_BINDINGS), no full document
L.execute('runTimers(NOW + 5); reset(); COMBAT = false; WC.heartOwed = false')
L.execute('fire("PLAYER_REGEN_DISABLED"); for i = 1, 15 do SetOverrideBindingClick(UIParent, true, "PAD" .. i, "X"); fire("UPDATE_BINDINGS") end')
check(L.eval('orderText()') == '' and int(L.eval('#EMITS')) == 0, 'core5: PLAYER_REGEN_DISABLED + our 15 override bindings: nothing collected in the edge frame',
      L.eval('orderText()'))
L.execute('COMBAT = true')
L.eval('frames')(150)
check(int(L.eval('nBar()')) == 0 and int(L.eval('#EMITS')) == 0 and L.eval('rideText()') == '',
      'core5: the fight\'s start: no full document and no bar collect at all (our rebinding changes no ACTIONBUTTON key)',
      (int(L.eval('nBar()')), int(L.eval('#EMITS')), L.eval('rideText()')))

# THE FIGHT'S END: nothing in the edge frame nor for EDGE_QUIET; then the snapshot one piece a frame, its riders last
L.execute('reset(); COMBAT = false; BARN = 13; fire("PLAYER_REGEN_ENABLED")')
check(L.eval('orderText()') == '', 'core5: PLAYER_REGEN_ENABLED: nothing collected in the edge frame', L.eval('orderText()'))
L.eval('frames')(int(0.3 / 0.02))
check(L.eval('orderText()') == '', 'core5: ... nor in the 0.3 s after it (the app\'s band moves then)', L.eval('orderText()'))
worst, total = L.eval('frames')(20)
check(L.eval('orderText()') == 'bar,equipped,player,map,bags' and int(L.eval('#EMITS')) == 1 and L.eval('EMITS[1].reason') == 'PLAYER_REGEN_ENABLED',
      'core5: then the fight-end snapshot, the same document as before', (L.eval('orderText()'), int(L.eval('#EMITS'))))
check(worst <= 2, 'core5: the fight-end snapshot one piece a frame', worst)
check(L.eval('rideText()') == 'PLAYER_REGEN_ENABLED', 'core5: the fight end\'s riders (the rooms take the controller back) still run', L.eval('rideText()'))
check(L.eval('WC.evErr') is None, 'core5: no error in a chain', L.eval('WC.evErr'))

# core6 (int/1577): the fight end's riders go through Sink.lua's queue (fb1): each rider once, one per frame, never in the edge frame
if L.eval('type(WC.onSnapshot)') == 'function' and L.eval('type(WC.runRiders)') == 'function':
    L.execute(r"""
    RQ = {}
    for _, n in ipairs({ "rq1", "rq2", "rq3" }) do
        WC.onSnapshot(n, function(reason) RQ[#RQ + 1] = { n = n, r = reason, at = NOW } end)
    end
    """)
    L.execute('runTimers(NOW + 5); TIMERS = {}; reset(); RQ = {}; COMBAT = false; WC.heartOwed = false; BARN = 21; fire("PLAYER_REGEN_ENABLED")')
    check(int(L.eval('#RQ')) == 0, 'core6: no rider in the fight end\'s edge frame', int(L.eval('#RQ')))
    L.eval('frames')(int(0.3 / 0.02) + 25)
    rq = [(L.eval('RQ[%d].n' % i), L.eval('RQ[%d].r' % i), L.eval('RQ[%d].at' % i)) for i in range(1, int(L.eval('#RQ')) + 1)]
    names = [x[0] for x in rq]
    check(sorted(names) == ['rq1', 'rq2', 'rq3'] and all(x[1] == 'PLAYER_REGEN_ENABLED' for x in rq),
          'core6: the fight end runs each rider once, with its reason (not twice: Core body + riders)', rq)
    check(len(set(x[2] for x in rq)) == len(rq), 'core6: the fight end\'s riders one per frame (Sink.lua queue)', rq)
    # a fight that starts while they drain: the rest wait (dropped, the heartbeat owed), as a heartbeat's riders do
    L.execute('runTimers(NOW + 5); TIMERS = {}; reset(); RQ = {}; COMBAT = false; WC.heartOwed = false; BARN = 22; fire("PLAYER_REGEN_ENABLED")')
    n = 0
    while int(L.eval('#RQ')) == 0 and n < 80:
        L.execute('frame()'); n += 1
    L.execute('COMBAT = true')
    L.eval('frames')(10)
    check(int(L.eval('#RQ')) == 1 and L.eval('WC.heartOwed') is True,
          'core6: a fight that begins mid-drain holds the rest (the heartbeat owed)', (int(L.eval('#RQ')), L.eval('WC.heartOwed')))
    L.execute('COMBAT = false; WC.heartOwed = false; runTimers(NOW + 5); TIMERS = {}')
else:
    check(False, 'core6: Sink.lua rider queue loaded in the stub world')
L.execute('WC.emit = REAL_EMIT')

spy = [L.eval('SPY[%d]' % i) for i in range(1, int(L.eval('#SPY')) + 1)]
check(not spy, 'nothing of the game written (no binding, CVar, macro, Blizzard window)', spy)

# ------------------------------------------------------------------ PadMap m218 (issue 657): the fight's edge in the world (wowstub)
from wowstub import boot_world  # noqa: E402

W, werrs = boot_world()
check(not werrs, 'PadMap world: loads clean', werrs)
W.execute(r"""
PMC = 0
local real = WowCompanion.collectPadMap
WowCompanion.collectPadMap = function(...) PMC = PMC + 1; return real(...) end
GAI = 0
local gai = GetActionInfo
GetActionInfo = function(...) GAI = GAI + 1; return gai(...) end
function wframe(dt)
    NOW = NOW + (dt or 0.02)
    local due = {}
    for i = #TIMERS, 1, -1 do local t = TIMERS[i]; if t.at <= NOW then due[#due + 1] = t; table.remove(TIMERS, i) end end
    table.sort(due, function(a, b) return a.at < b.at end)
    for _, t in ipairs(due) do t.fn() end
end
function wframes(n) local worst, total = 0, 0
    for _ = 1, n do local b = PMC; wframe(); local c = PMC - b; total = total + c; if c > worst then worst = c end end
    return worst, total end
""")
W.execute('advance(5); fire("ACTIONBAR_SLOT_CHANGED", 1); advance(1)')        # out of combat: the router's walk refreshed (routerMacrosSoon)


def edge(start):
    W.execute('PMC, GAI, B0, V0 = 0, 0, BSEQ, #VIOL')
    if start:
        W.execute('fire("PLAYER_REGEN_DISABLED")')                            # BEFORE the lockdown, as the game fires it
    else:
        W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
    inframe = (int(W.eval('PMC')), int(W.eval('GAI')), int(W.eval('BSEQ - B0')))
    if start:
        W.execute('COMBAT = true')                                            # the lockdown from the next frame on
    w1, early = W.eval('wframes')(int(0.6 / 0.02))                           # the app's band moves in here
    w2, late = W.eval('wframes')(int(0.9 / 0.02))
    return inframe, max(w1, w2), (early, early + late), int(W.eval('#VIOL - V0'))


(pm0, gai0, binds0), worst, total, viol = edge(True)
print('MEASURED: the pull: %d padmap collects and %d GetActionInfo calls in the edge frame, %d binding writes; then %s collects in 0.6 / 1.5 s (worst frame %d)'
      % (pm0, gai0, binds0, total, worst))
check(pm0 == 0, 'm218 the pull: no padmap collected in the edge frame', pm0)
check(total == (1, 1) and worst == 1, 'm218 the pull: ONE padmap collect for the edge (the frame after), none 0.3 s later', (total, worst))
check(binds0 > 0, 'm218 the pull: the router\'s bindings are still set IN the edge frame (before the lockdown)', binds0)
check(gai0 < 360, 'm218 the pull: the 360-slot macro walk is the kept one (no walk in the edge frame)', gai0)
check(viol == 0, 'm218 the pull: nothing secure left for the lockdown (no ADDON_ACTION_BLOCKED)', viol)
pm = docs(W, 0, 'padmap')
check(pm and pm[-1]['m'].get('combat') is True, 'm218 the pull: the padmap that went says the fight (Home\'s D-pad picture)',
      pm[-1]['m'].get('combat') if pm else None)

(pm1, gai1, binds1), worst, total, viol = edge(False)
print('MEASURED: the fight end: %d padmap collects in the edge frame, %d binding writes; then %s collects in 0.6 / 1.5 s (worst frame %d)'
      % (pm1, binds1, total, worst))
check(pm1 == 0, 'm218 the fight end: no padmap collected in the edge frame', pm1)
check(total[0] == 1 and total[1] <= 3 and worst == 1,
      'm218 the fight end: one padmap for the edge while the band moves (later: the 1 s resend of the face swap, the rebuilt lists), one a frame',
      (total, worst))
check(binds1 > 0 and viol == 0, 'm218 the fight end: the router binds again in the edge frame', (binds1, viol))
pm = docs(W, 0, 'padmap')
check(pm and not pm[-1]['m'].get('combat'), 'm218 the fight end: the last padmap says no fight', pm[-1]['m'].get('combat') if pm else None)

# the router's own override bindings fire UPDATE_BINDINGS: the lbmap goes once for the burst, not once per binding
W.execute('advance(5)')
n0 = len(docs(W, 0, 'lbmap'))
W.execute('for i = 1, 15 do fire("UPDATE_BINDINGS") end; advance(3)')
n1 = len(docs(W, 0, 'lbmap'))
check(n1 - n0 == 1, 'm218: 15 UPDATE_BINDINGS in a frame = one lbmap two seconds later', n1 - n0)
werr = list(W.eval('ERRS').values())
check(not werr, 'PadMap world: no Lua error', werr)


print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

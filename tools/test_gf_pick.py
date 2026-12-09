"""GroupFinder g11 (issue 672, "Unable to select deadmimes in LFG - Only dungeon out of the full list that is unable to select as an option
for LFG"), off-device: the REAL GroupFinder.lua under a small stub of the game and of TapPad (40 columns a row, a freed column kept
from reuse as TapPad's quarantine does).

This game's Dungeons category (GroupFinderActivity.db2, read from the PC's own client 2026-12-09): 32 activities, all in the activity
group 285, so the Create Listing row needed 33 tick keys beside its 10 fixed keys - 43 of 40 columns. With the suggested-level filter
off (the "full list") three keys had no column and their touch did nothing. Proven here:
  a every Dungeons tick has a column of its own or a number (ix) the PICK reaches; none is left with neither;
  b the PICK's keys (q0-q4, x0-x9) have columns, next to the ten fixed keys;
  c Deadmines (799) ticked by its column or by its page + place, and ticked off again the same way;
  d every activity and the group line reachable: each tick key toggles exactly its own activity;
  e a place with no page before it (or a page older than 3 s) ticks nothing;
  f at most 40 columns are ever used on the row.
Needs lupa. Exit code 1 on any failure."""
import json, os, sys
import lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = open(os.environ.get("GF_SRC") or os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanionGroupFinder",
                        "GroupFinder.lua"), encoding="utf-8").read()
fails = 0


def check(ok, name, got=''):
    global fails
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if (got != '' and not ok) else ''))
    if not ok:
        fails += 1


DUNGEONS = [(796, "Wailing Caverns"), (797, "Scholomance"), (798, "Ragefire Chasm"), (799, "Deadmines"), (800, "Shadowfang Keep"),
            (801, "Blackfathom Deeps"), (802, "Stormwind Stockades"), (803, "Gnomeregan"), (804, "Razorfen Kraul"),
            (805, "Scarlet Monastery - Graveyard"), (806, "Razorfen Downs"), (807, "Uldaman"), (808, "Zul'Farrak"), (809, "Maraudon"),
            (810, "Sunken Temple"), (811, "Blackrock Depths"), (812, "Lower Blackrock Spire"), (813, "Dire Maul (East)"),
            (814, "Dire Maul (West)"), (815, "Dire Maul (North)"), (816, "Stratholme (Main Gate)"), (827, "Scarlet Monastery - Armory"),
            (828, "Scarlet Monastery - Cathedral"), (829, "Scarlet Monastery - Library"), (837, "Upper Blackrock Spire"),
            (1603, "Stratholme (Service Gate)"), (1607, "Demon Fall Canyon"), (1693, "Karazhan Crypts"),
            (1981, "Excavation Site: Wetlands"), (1982, "Ruins of Lordaeron"), (1983, "City of Dalaran"), (1984, "Hall of Thanes")]

GAME = r'''
unpack = table.unpack
loadstring = load
NOW = 1000
function GetTime() return NOW end
function InCombatLockdown() return false end
function UnitLevel() return 20 end
function GetCVarBool(k) return k == "disableSuggestedLevelActivityFilter" end     -- the "full list"
function IsInGroup() return false end
function UnitIsGroupLeader() return false end
function GetNumSavedInstances() return 0 end
function hooksecurefunc() end
local frameMT = { __index = function(t, k) return function() end end }
function CreateFrame() return setmetatable({}, frameMT) end
C_Timer = { After = function() end, NewTicker = function() return { Cancel = function() end } end }
ACTS = {}
C_LFGList = {
    GetAvailableCategories = function() return { 2 } end,
    GetLfgCategoryInfo = function(c) return { name = "Dungeons" } end,
    GetAvailableActivities = function(c) local o = {} for _, a in ipairs(ACT_ORDER) do o[#o + 1] = a end return o end,
    GetActivityInfoTable = function(id) return ACTS[id] end,
    GetActivityGroupInfo = function(g) return "Dungeons", 1 end,
    HasActiveEntryInfo = function() return false end,
    GetActiveEntryInfo = function() return nil end,
    GetSearchResults = function() return 0, {} end,
}
C_LFGInfo = { CanPlayerUsePremadeGroup = function() return true end }
SENT = {}
-- TapPad in short: 40 columns a row, a key keeps its column while it lives, a freed column rests (TapPad's quarantine)
ROWS, OPS, USED = {}, {}, {}
local function row(ns) ROWS[ns] = ROWS[ns] or { col = {}, key = {}, rest = {} }; return ROWS[ns] end
local pad = {}
function pad.slotFor(ns, key)
    local r = row(ns)
    if r.col[key] then return r.col[key] end
    for c = 0, 39 do
        if r.key[c] == nil and not r.rest[c] then r.col[key], r.key[c] = c, key; return c end
    end
    return nil
end
function pad.retain(ns, keep)
    local r = row(ns)
    for k, c in pairs(r.col) do if not keep[k] then r.col[k], r.key[c], r.rest[c] = nil, nil, true end end
end
function pad.op(name, ns, h) OPS[name] = h; return 1 end
function pad.secureRow() return 1 end
function pad.describe() return {} end
setmetatable(pad, { __index = function() return function() end end })
function TAP(ns, col) local r = row(ns); return OPS[ns](r.key[col]) end
function TAPKEY(ns, key) return OPS[ns](key) end
WowCompanion = {
  S = function(fn) local ok, v = pcall(fn); if ok then return v end end,
  SN = function(fn) local ok, v = pcall(fn); if ok and type(v) == "number" then return v end end,
  CALL = function(fn, ...) return pcall(fn, ...) end,
  isPlain = function() return true end,
  send = function(t) SENT[#SENT + 1] = t end, encode = function(t) return t end,
  push = function() end, onSnapshot = function() end, snapshot = function() end,
  ABSENT = {}, SECRET = {}, THREW = {}, pad = pad,
}
'''
L = lupa.LuaRuntime(unpack_returned_tuples=True)
L.execute(GAME)
L.execute('ACT_ORDER = {}')
for aid, name in DUNGEONS:
    L.execute('ACTS[%d] = { fullName = %s, shortName = %s, groupFinderActivityGroupID = 285, categoryID = 2, minLevelSuggestion = 15, '
              'maxLevelSuggestion = 24, maxNumPlayers = 5 }; ACT_ORDER[#ACT_ORDER + 1] = %d' % (aid, json.dumps(name), json.dumps(name), aid))
src = SRC.replace("local ADDON = ...", "local ADDON = 'WowCompanionGroupFinder'", 1)
src += "\n_G.__GF = { LOPS = LOPS, draft = draft, draftDoc = draftDoc }\n"
L.execute(src)
L.execute('WowCompanion.collectGfCatalogue()')


def doc():
    L.execute('WowCompanion.collectGfCatalogue(); __D = WowCompanion.collectGf()')
    return L.eval('__D')


def acts():
    return set(L.eval('__GF.draft.acts').keys())


L.execute('__GF.LOPS.cat(2, "c2")')
d = doc()
dr = d['draft']
keys = dict(dr['keys'].items())
ticks = [dict(t.items()) for t in dr['ticks'].values()]
gticks = [dict(t.items()) for t in (dr['gticks'] or {}).values()] if dr['gticks'] else []
check(len(ticks) == 32 and len(gticks) == 1, "the Dungeons category: 32 activities and one group line", (len(ticks), len(gticks)))
lost = [t for t in ticks + gticks if t.get('slot') is None and t.get('ix') is None]
check(not lost, "a every tick has a column or a number", lost)
pk = ['q%d' % p for p in range(5)] + ['x%d' % x for x in range(10)]
check(all(keys.get(k) is not None for k in pk), "b the PICK's 15 keys have columns", {k: keys.get(k) for k in pk})
check(all(keys.get(k) is not None for k in ("c2", "rt", "rh", "rd", "ln", "lp")), "b the fixed keys keep their columns")
used = len(L.eval('ROWS.gfl').col.values()) if False else sum(1 for _ in L.eval('ROWS.gfl').col.values())
check(used <= 40, "f at most 40 columns on the row", used)


def press(t):
    """the app's press on a tick: its column, else its page then its place (GroupFinderModel.tickTaps)"""
    if t.get('slot') is not None:
        L.execute('TAP("gfl", %d)' % t['slot'])
        return 1
    ix = t['ix']
    L.execute('TAP("gfl", %d)' % keys['q%d' % (ix // 10)])
    L.execute('NOW = NOW + 0.05')
    L.execute('TAP("gfl", %d)' % keys['x%d' % (ix % 10)])
    return 2


dm = [t for t in ticks if t['id'] == 799][0]
press(dm)
check(acts() == {799}, "c Deadmines ticked (%s)" % ("its column" if dm.get('slot') is not None else "page + place"), acts())
press(dm)
check(acts() == set(), "c Deadmines ticked off again", acts())

# d: every key toggles exactly its own activity (the last ones ride the PICK)
bad, picked = [], 0
for t in ticks:
    d = doc()
    keys = dict(d['draft']['keys'].items())
    cur = {dict(x.items())['id']: dict(x.items()) for x in d['draft']['ticks'].values()}[t['id']]
    picked += press(cur) == 2
    if acts() != {t['id']}:
        bad.append((t['id'], sorted(acts())))
    press(cur)
check(not bad, "d every activity's tick toggles exactly its own activity", bad)
check(picked >= 3, "d the ticks past the columns went through the PICK (%d of them)" % picked, picked)
g = gticks[0]
press(g)
check(acts() == {a for a, _ in DUNGEONS}, "d the group line ticks all 32", len(acts()))
press(g)
check(acts() == set(), "d ... and all off again")

# e: a place alone, or after a stale page, ticks nothing
far = [t for t in ticks if t.get('slot') is None][0]
L.execute('TAP("gfl", %d)' % keys['x%d' % (far['ix'] % 10)])
check(acts() == set(), "e a place with no page before it ticks nothing", acts())
L.execute('TAP("gfl", %d)' % keys['q%d' % (far['ix'] // 10)])
L.execute('NOW = NOW + 5')
L.execute('TAP("gfl", %d)' % keys['x%d' % (far['ix'] % 10)])
check(acts() == set(), "e a page older than 3 s ticks nothing", acts())

print("failed: %d" % fails)
sys.exit(1 if fails else 0)

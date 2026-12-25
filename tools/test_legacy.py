"""THE LEGACY ROOM, THE ADD-ON'S HALF (Talents t9 / TalentsCtl c6 / Book b104, feat/legacy-room, Set 498; the user, 2026-12-08: "We need
to develope the collection and legacy talent pages."; the picks: Legacy = "Own room" (Trees / Challenges / Rewards), "All 3 pages, in
steps"), off-device: the REAL add-on files (Safety, TapPad, Book, Talents, TalentsCtl) under tools/wowstub.py's stubbed game, with a stub
of the game's Legacy data (this client's three trees, as read offline from the PC's WoW Forever DB2s: ids, positions, ranks, edges) and a
C_Traits that keeps a staged config the way the game does.

    python -B tools/test_legacy.py

  A THE FILES: Lua 5.1 compiles them; the versions; the old PET_TREES probe is gone; main-chunk locals stay within their budgets.
  B OPEN (Book's page-4 code 6, op 0): the controller taken by touch on the "legacy" page, no game window opened; the `legacy` document
    names the three trees with the game's own strings, places the 21 visible talents on their 4 x 4 grids, the pool, the cap.
  C LOCKED (renown 0): `u` false with the game's own line; every action refused "not yet"; the controller swallows all but B.
  D TOUCH ON THE TREES (the shared `talents` / `talentn` rows on the Legacy page): a tree tab, a cell pick, Add / Remove / Apply - each
    ONE C_Traits call; the game's commit event answers "applied"; Undo = RollbackConfig; column 9 (once Reset) is unknown; Remove never
    takes an applied point, also right after the last pending one; a choice node takes SetSelection. The same rows on the Talents page still reach the Talents room.
  E THE CONTROLLER: sections -> trees -> grid (nearest talent), A Add, Y Remove, X the Apply box (A = CommitConfig, B = cancel), the foot.
  F A FIGHT (the user's pick "Allow staging, block Apply"): Add, Remove of a staged point and Undo still make their ONE call;
    Apply is refused "combat" with no write and one red pulse, Remove of an applied point "applied" as ever; X opens no Apply box.
  G CHALLENGES: the class's own category open first (Shaman), its challenges with done (earned by THIS character) and progress; a row pick
    folds / opens; no character name anywhere on the wire; the game's search string is never set.
  H REWARDS: the renown track's levels with each reward's name, icon and text.
  I THE PROBE: nothing before op 14; after it read-only WCPROBE LEGACY lines (each tree's config and plain fields, the pool, CanEditConfig,
    every action's answer, a refused call's error, the commit event, ADDON_ACTION_BLOCKED); still no trace.
  J B leaves Home (the capture let go "B"); a box open: B cancels it instead.
Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

from lupa import lua51 as lupa

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from wowstub import GAME  # noqa: E402

ROOT = os.path.dirname(HERE)
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
F = {
    "safety": os.path.join(ADDONS, "WowCompanion", "Safety.lua"),
    "tappad": os.path.join(ADDONS, "WowCompanion", "TapPad.lua"),
    "book": os.path.join(ADDONS, "WowCompanionSpells", "Book.lua"),
    "talents": os.path.join(ADDONS, "WowCompanionSpells", "Talents.lua"),
    "talentsctl": os.path.join(ADDONS, "WowCompanionSpells", "TalentsCtl.lua"),
    "padmap": os.path.join(ADDONS, "WowCompanionSpells", "PadMap.lua"),
    "padtabctl": os.path.join(ADDONS, "WowCompanionSpells", "PadTabCtl.lua"),
}
SRC = {k: open(p, encoding="utf-8").read() for k, p in F.items()}
fails = []
passes = 0


def chk(name, ok, got=""):
    global passes
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if ok:
        passes += 1
    else:
        fails.append(name)


# the game's Legacy data (this client's: TraitNode posX 2400 + 900 col, posY 850 + 900 row; ranks / icons / edges from its DB2s;
# the player's ranks are made up). Hidden nodes (isVisible false) are in each tree's node list as the game's are.
LEGACY = r'''
CLASS = "SHAMAN"
LEGACY_TREE_PROFESSIONS, LEGACY_TREE_ADVENTURE, LEGACY_TREE_PROGRESSION = "Professions", "Adventure", "Resourcefulness"
LEGACY_MICRO_BUTTON_LOCKED_TOOLTIP = "This feature becomes available when your first character reaches level 25."
Constants = { LevelConstsExposed = { MIN_TALENT_LEVEL = 10 }, LegacyConsts = {
    LEGACY_REWARD_TRACK_FACTION_ID = 2802, LEGACY_POINTS_TRAIT_CURRENCY_ID = 4225,
    LEGACY_TREE_PROFESSIONS_ID = 1187, LEGACY_TREE_ADVENTURE_ID = 1188, LEGACY_TREE_PROGRESSION_ID = 1189,
    LEGACY_TREE_ADVENTURE_TALENTED_NODE_ID = 110298,
    LEGACY_DEFAULT_CATEGORY_SHAMAN = 15583, LEGACY_DEFAULT_CATEGORY_WARRIOR = 15585 } }
Enum = { TraitNodeType = { Single = 0, Tiered = 1, Selection = 2 }, TraitConfigType = { Invalid = 0, Combat = 1, Profession = 2, Generic = 3 } }
CFG = 8615040
REFUSE = false                                     -- (the stub's _G answers STUB for an unset global)
RENOWN, CAP, POOL_MAX = 23, 60, 60
EDITABLE, NOREFUND = true, {}
CALLS = {}                                         -- every C_Traits WRITE, in order
local function W(n) CALLS[#CALLS + 1] = n end
-- id = { tree, col, row, max, rank, icon, name, hidden, selection }
N = {
  [110305] = { 1188, 1, 0, 2, 2, 136153, "High Alert" }, [110301] = { 1188, 0, 1, 5, 3, 136090, "Well Rested" },
  [110298] = { 1188, 1, 1, 1, 0, 132222, "Talented", false, true }, [110296] = { 1188, 0, 2, 5, 1, 236180, "Thrill of Adventure" },
  [110304] = { 1188, 1, 2, 3, 1, 132930, "Field Guide" }, [110300] = { 1188, 2, 2, 1, 0, 648840, "Frequent Flier" },
  [110303] = { 1188, 1, 3, 2, 0, 133675, "Field Medicine" }, [113510] = { 1188, 3, 1, 1, 0, 0, "x", true }, [113511] = { 1188, 2, 1, 1, 0, 0, "x", true },
  [110284] = { 1187, 3, 1, 1, 0, 133740, "Dedicated Study" }, [110286] = { 1187, 1, 1, 2, 0, 133789, "Bartering" },
  [110289] = { 1187, 1, 0, 5, 2, 236571, "Master Chef" }, [110290] = { 1187, 0, 1, 5, 2, 134378, "Working Overtime" },
  [110291] = { 1187, 0, 2, 5, 0, 133651, "Bountiful Harvest" }, [110292] = { 1187, 1, 2, 3, 0, 135725, "Performance Bonus" },
  [110293] = { 1187, 1, 3, 2, 0, 237270, "Luremaster" }, [113506] = { 1187, 3, 2, 1, 0, 0, "x", true }, [113508] = { 1187, 2, 2, 1, 0, 0, "x", true },
  [110309] = { 1189, 2, 2, 1, 0, 133751, "Reagent Economy" }, [110313] = { 1189, 0, 1, 3, 0, 134020, "Gourmand" },
  [110314] = { 1189, 1, 3, 5, 0, 134939, "Diplomat" }, [110315] = { 1189, 0, 2, 2, 0, 136143, "The Quick and the Dead" },
  [110316] = { 1189, 1, 1, 2, 0, 237554, "Permanence" }, [110318] = { 1189, 0, 3, 5, 0, 133611, "Reinforce" },
  [110319] = { 1189, 1, 0, 5, 0, 236396, "For Great Honor" }, [113512] = { 1189, 3, 1, 1, 0, 0, "x", true }, [113513] = { 1189, 2, 1, 1, 0, 0, "x", true },
}
EDGES = { [110301] = 110298, [110304] = 110300, [110291] = 110292, [110286] = 110284, [110313] = 110316, [110315] = 110309 }
STAGED, SEL = {}, {}
local function spentAll() local s = 0; for id, n in pairs(N) do s = s + n[5] + (STAGED[id] or 0) end; return s end
local function spentTree(t) local s = 0; for id, n in pairs(N) do if n[1] == t then s = s + n[5] + (STAGED[id] or 0) end end; return s end
function HAVE() return RENOWN - spentAll() end
local function rank(id) return N[id][5] + (STAGED[id] or 0) end
local function edgeMet(id) for a, b in pairs(EDGES) do if b == id and rank(a) < N[a][4] then return false end end; return true end
C_MajorFactions = {
    GetCurrentRenownLevel = function(f) if f == 2802 then return RENOWN end end,
    GetRenownLevels = function(f) if f == 2802 then return { { level = 15 }, { level = 25 }, { level = 40 }, { level = 55 } } end end,
    GetRenownRewardsForLevel = function(f, lv)
        local r = { [15] = { "Replica Ironforge Air Rifle", 135614 }, [25] = { "Spectral Bear Cub", 294471 },
                    [40] = { "Spectral Bear Tabard", 7941423 }, [55] = { "Reins of the Spectral Bear", 3753812 } }
        local x = r[lv]; if not x then return {} end
        return { { name = x[1], icon = x[2], description = "Visit Innkeeper Wiley in Ratchet to claim your reward.", toastDescription = x[1] } }
    end,
}
C_Traits = {
    GetConfigIDByTreeID = function(t) if t == 1187 or t == 1188 or t == 1189 then return CFG end end,
    GetConfigInfo = function(c) if c == CFG then return { ID = CFG, type = 3, name = "Legacy", treeIDs = { 1187, 1188, 1189 }, usesSharedActionBars = false } end end,
    CanEditConfig = function(c) if EDITABLE then return true end return false, "Not now" end,
    ConfigHasStagedChanges = function(c) for _, v in pairs(STAGED) do if v ~= 0 then return true end end; return false end,
    GetStagedChanges = function(c) local b, r = {}, {}; for id, v in pairs(STAGED) do if v > 0 then b[#b + 1] = id elseif v < 0 then r[#r + 1] = id end end; table.sort(b); table.sort(r); return b, r, {} end,
    GetTreeCurrencyInfo = function(c, t) return { { traitCurrencyID = 4225, quantity = HAVE(), maxQuantity = POOL_MAX, spent = spentAll(), spentInTree = spentTree(t) } } end,
    GetTreeInfo = function(c, t) return { ID = t, cannotRefund = NOREFUND[t] == true } end,
    GetTreeNodes = function(t) local o = {}; for id, n in pairs(N) do if n[1] == t then o[#o + 1] = id end end; table.sort(o); return o end,
    GetNodeInfo = function(c, id)
        local n = N[id]; if not n then return nil end
        local r = rank(id)
        local edges = {}
        if EDGES[id] then edges[1] = { targetNode = EDGES[id], isActive = r >= n[4], type = 1 } end
        return { ID = id, isVisible = not n[8], posX = 2400 + 900 * n[2], posY = 850 + 900 * n[3], currentRank = r, activeRank = n[5],
                 ranksPurchased = r, maxRanks = n[4], canPurchaseRank = r < n[4] and HAVE() > 0 and edgeMet(id), canRefundRank = r > 0,
                 isAvailable = edgeMet(id), meetsEdgeRequirements = edgeMet(id), activeEntry = { entryID = id * 10 },
                 entryIDs = n[9] and { id * 10 + 1, id * 10 + 2 } or { id * 10 }, visibleEdges = edges, groupIDs = {}, conditionIDs = {},
                 type = n[9] and 2 or 0 }
    end,
    GetNodeCost = function() return {} end,
    GetEntryInfo = function(c, e) return { definitionID = e, isAvailable = (e % 10) ~= 1 } end,
    GetDefinitionInfo = function(d) local id = math.floor(d / 10); local n = N[id]; return n and { overrideName = n[7], overrideIcon = n[6] } end,
    GetTraitDescription = function(e, r) return "The game's text for entry " .. e .. " rank " .. r end,
    GetConditionInfo = function() return nil end,
    GetMaxAvailableTraitCurrency = function(cur, lim) if cur == 4225 then return CAP end end,
    PurchaseRank = function(c, id) W("PurchaseRank " .. id); if REFUSE then error(REFUSE) end
        if rank(id) >= N[id][4] or HAVE() <= 0 then return false end; STAGED[id] = (STAGED[id] or 0) + 1; return true end,
    RefundRank = function(c, id) W("RefundRank " .. id); if rank(id) <= 0 then return false end; STAGED[id] = (STAGED[id] or 0) - 1; return true end,
    SetSelection = function(c, id, e) W("SetSelection " .. id .. " " .. tostring(e)); if e then STAGED[id] = 1 - N[id][5]; SEL[id] = e else STAGED[id] = -N[id][5]; SEL[id] = nil end; return true end,
    RollbackConfig = function(c) W("RollbackConfig"); STAGED = {}; return true end,
    ResetTree = function(c, t) W("ResetTree " .. t); for id, n in pairs(N) do if n[1] == t then STAGED[id] = -n[5] end end; return true end,
    CommitConfig = function(c) W("CommitConfig"); for id, v in pairs(STAGED) do N[id][5] = N[id][5] + v end; STAGED = {}
        C_Timer.After(0.2, function() fire("TRAIT_CONFIG_UPDATED", CFG) end); return true end,
}
C_SpecializationInfo = { GetActiveSpecGroup = function() return 1 end, GetCombatConfigIDForSpecGroup = function() return nil end,
                         HasPlayerEarnedATalentPoint = function() return true end }
C_ClassTalents = { GetActiveConfigID = function() return nil end }
function UnitClass() return "Shaman", CLASS, 7 end
function UnitLevel() return 31 end
-- the achievements (Forever's own categories; the player's are made up). earnedBy is a character's NAME: it must never reach the wire
CATS = { 15568, 15577, 15583, 15585, 15586, 15587, 15593, 15596 }
CATINFO = { [15568] = { "Classes", -1 }, [15577] = { "Druid", 15568 }, [15583] = { "Shaman", 15568 }, [15585] = { "Warrior", 15568 },
            [15586] = { "Tradeskills", -1 }, [15587] = { "Alchemy", 15586 }, [15593] = { "Dungeons", -1 }, [15596] = { "Adventure", -1 } }
ACH = { [15583] = { { 61500, "Novice Shaman", "Reach level 25 for the first time on a Shaman.", true }, { 61501, "Experienced Shaman",
          "Reach level 45 for the first time on a Shaman.", false, 31, 45 }, { 61502, "Master Shaman", "Reach level 60 for the first time on a Shaman.", false, 31, 60 } },
        [15585] = { { 61499, "Novice Warrior", "Reach level 25 for the first time on a Warrior.", false, 0, 0, "Otheralt" } },
        [15577] = {}, [15587] = { { 61600, "Apprentice Alchemist", "Reach 75 skill in Alchemy.", true } }, [15593] = {},
        [15596] = { { 61700, "Explorer", "Explore three zones.", false, -3 } } }
function GetCategoryList() return CATS end
function GetCategoryInfo(id) local c = CATINFO[id]; if c then return c[1], c[2], 0 end end
function GetCategoryNumAchievements(id) local l = ACH[id] or {}; local d = 0; for _, a in ipairs(l) do if a[4] then d = d + 1 end end; return #l, d, #l - d end
function GetAchievementInfo(cat, i)
    local a = (ACH[cat] or {})[i]; if not a then return nil end
    -- id, name, points, completed, month, day, year, description, flags, icon, rewardText, isGuild, wasEarnedByMe, earnedBy
    return a[1], a[2], 0, a[4] or a[7] ~= nil, 1, 1, 26, a[3], 0, 136243, "", false, a[4] == true, a[7] or (a[4] and WHO) or ""
end
function GetAchievementNumCriteria(id)
    for _, l in pairs(ACH) do for _, a in ipairs(l) do if a[1] == id then if a[5] and a[5] < 0 then return -a[5] end; return a[6] and 1 or 0 end end end
    return 0
end
function GetAchievementCriteriaInfo(id, i)
    for _, l in pairs(ACH) do for _, a in ipairs(l) do if a[1] == id then
        if a[5] and a[5] < 0 then return "Zone " .. i, 0, i == 1, i == 1 and 1 or 0, 1, WHO end
        return "Level", 0, false, a[5], a[6], WHO end end end
end
SEARCHES = 0
function SetAchievementSearchString() SEARCHES = SEARCHES + 1 end
-- the shared capture: Book's guest takes and lets go
CAPS = {}
WowCompanion.capture.take = function(g, spec) HOLDER = g; CAPS[#CAPS + 1] = "take " .. g; return true end
WowCompanion.capture.release = function(g, why) if HOLDER == g then HOLDER = nil end; CAPS[#CAPS + 1] = "release " .. g .. " " .. tostring(why); return true end
PULSES = 0
'''


# every C_Traits function, the reads too, counts from now on (ASKED)
COUNT_ALL = r'''
ASKED = 0
for k, f in pairs(C_Traits) do if type(f) == "function" then C_Traits[k] = function(...) ASKED = ASKED + 1; return f(...) end end end
'''


# test_combat_top_flag.py's world (the page-4 pick needs PadTabCtl's one-shot pick, PadMap the router): test_party.py's helpers and
# test_fight_layer.py's EXTRA, as test_edit_preview.py's tct.boot
_PARTY = open(os.path.join(HERE, "test_party.py"), encoding="utf-8").read()
_FIGHT = open(os.path.join(HERE, "test_fight_layer.py"), encoding="utf-8").read()
HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", _PARTY, re.S).group(1)
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", _FIGHT, re.S).group(1)


def boot(renown=23):
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(EXTRA)
    L.execute(LEGACY)
    L.execute('RENOWN = %d' % renown)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "book", "talents", "talentsctl", "padmap", "padtabctl"):
        load(SRC[k], '@' + os.path.basename(F[k]))(os.path.basename(F[k]))
    L.execute(HELPERS)
    L.execute('local f = WowCompanion.spellsRefusedCombat; WowCompanion.spellsRefusedCombat = function(...) PULSES = PULSES + 1; return f(...) end')
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 10)')
    L.execute('BK = WowCompanion._spellsBook')
    return L


def docs(L, typ, start=0):
    out = []
    for i in range(start + 1, int(L.eval('#SENT')) + 1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == typ:
            out.append(d)
    return out


def raw(L, start=0):
    return [L.eval('SENT[%d]' % i) for i in range(start + 1, int(L.eval('#SENT')) + 1)]


def last(L, typ):
    d = docs(L, typ)
    return d[-1] if d else {}


def n(L):
    return int(L.eval('#SENT'))


def calls(L):
    return [L.eval('CALLS[%d]' % i) for i in range(1, int(L.eval('#CALLS')) + 1)]


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def row(L, name, col):
    L.execute('WowCompanion.pad.rows["%s"].handler(nil, %d); runTimers(NOW + 1)' % (name, col))


def press(L, *keys):
    for k in keys:
        L.execute('BK.press("%s"); runTimers(NOW + 1)' % k)


def errs(L):
    e = L.eval('ERRS')
    return list(e.values()) if e is not None else []


def docs_first_u(M):
    M.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)')
    d = docs(M, 'legacy')
    return d[0]['l'].get('u') if d else None


def nodeOf(doc, nid):
    for x in doc.get('l', {}).get('nodes', []):
        if x.get('id') == nid:
            return x
    return {}


def open_room(L):
    padtab(L, 39, 38, 0, 6, 0)
    L.execute('runTimers(NOW + 1)')


# ------------------------------------------------------------------------------------------------------------ A the files
def part_a():
    print("\n-- A the files")
    comp = lupa.LuaRuntime().eval('function(s, n) local f, e = loadstring(s, n); return e end')
    for k in ("book", "talents", "talentsctl"):
        e = comp(SRC[k], k)
        chk("A1. Lua 5.1 compiles " + os.path.basename(F[k]), e is None, e or "")
    chk("A2. versions: Talents t11 + Legacy l3, TalentsCtl c9 + Legacy c8, Book b104",
        'local TV = "t11"' in SRC["talents"] and 'local LV = "l3"' in SRC["talents"] and 'local CV = "c9"' in SRC["talentsctl"]
        and 'local LCV = "c8"' in SRC["talentsctl"] and 'local BV = "b114"' in SRC["book"] and "b104 THE LEGACY PAGE" in SRC["book"])
    chk("A3. the old PET_TREES probe is gone (they are the Legacy trees)", "local PET_TREES" not in SRC["talents"]
        and "petCfg" not in SRC["talents"])
    chk("A4. the user's words quoted in the new blocks", "We need to develope the collection and legacy talent pages" in SRC["talents"]
        and "Own room" in SRC["talentsctl"])
    # the user's pick 2026-12-08 "Legacy gives back 4": page-4 code 6 is Legacy's only code; 7-10 are free for the Collections room
    chk("A4b. Book routes page-4 code 6 to Legacy and nothing to codes 7-10", "P2.P4[6] = function() P2.p4l = GetTime() end" in SRC["book"]
        and not re.search(r'P2\.P4\[(7|8|9|10)\]', SRC["book"]) and "codes 7-10 stay free" in SRC["book"])
    L = boot()
    for code in (7, 8, 9, 10):
        padtab(L, 39, 38, 0, code, 0)
        L.execute('runTimers(NOW + 1)')
    chk("A4c. page-4 codes 7-10 then op 0 do not open the Legacy room", not docs(L, 'legacyctl') and L.eval('rawget(_G, "HOLDER")') is None,
        (len(docs(L, 'legacyctl')), L.eval('rawget(_G, "HOLDER")')))

    # A1 checks Lua's hard limit. Keep headroom by counting column-zero declarations,
    # including every name in a grouped declaration (e.g. local S, SN, CALL).
    declaration = re.compile(r'(?m)^local (?:function )?([A-Za-z_]\w*(?:[ \t]*,[ \t]*[A-Za-z_]\w*)*)')
    with open(os.path.join(HERE, "fixtures", "legacy_locals.json"), encoding="utf-8") as fh:
        baseline = json.load(fh)
    entries = {"book": set(), "talents": {"legacyPage", "legacyMain"}, "talentsctl": {"legacyCtlMain"}}
    for k, required in entries.items():
        names = [name.strip() for group in declaration.findall(SRC[k]) for name in group.split(",")]
        added = set(names).difference(baseline[k])
        limit = len(baseline[k]) + len(required)
        chk("A5. %s: at most %d main-chunk locals, only Legacy entry points added" % (k, limit),
            len(names) <= limit and added == required, (len(names), added))


# ------------------------------------------------------------------------------------------------------------ B open
def part_b():
    print("\n-- B open by touch (page-4 code 6, op 0)")
    L = boot()
    n0 = n(L)
    open_room(L)
    chk("B1. the controller taken by touch on the legacy page", L.eval('rawget(_G, "HOLDER")') is not None and L.eval('BK.ctl.on') is True
        and L.eval('BK.ctl.pg') == "legacy" and L.eval('BK.ctl.via') == "touch", (L.eval('rawget(_G, "HOLDER")'), L.eval('BK.ctl.pg')))
    ctl = [d for d in docs(L, 'spellsctl', n0)]
    chk("B2. Book's report says pg legacy", bool(ctl) and ctl[-1]['ctl'].get('pg') == "legacy", ctl[-1]['ctl'].get('pg') if ctl else None)
    d = last(L, 'legacy')
    lg = d.get('l', {})
    chk("B3. the legacy document: unlocked, the three trees by the game's own names",
        lg.get('u') is True and [t.get('n') for t in lg.get('trees', [])] == ["Professions", "Adventure", "Resourcefulness"]
        and [t.get('id') for t in lg.get('trees', [])] == [1187, 1188, 1189], lg.get('trees'))
    nodes = lg.get('nodes', [])
    chk("B4. the 21 visible talents, none of the 6 hidden ones", len(nodes) == 21 and all(x['id'] not in (113506, 113508, 113510, 113511, 113512, 113513) for x in nodes), len(nodes))
    fg = nodeOf(d, 110304)
    chk("B5. a talent placed on its grid (Field Guide: tree 2, column 1, row 2, rank 1 / 3)",
        fg.get('t') == 2 and fg.get('c') == 1 and fg.get('r') == 2 and fg.get('rk') == 1 and fg.get('max') == 3 and fg.get('n') == "Field Guide", fg)
    chk("B6. the pool and the cap (one config, one pool)", lg.get('pool', {}).get('have') == 23 - 11 and lg.get('cap') == 60
        and lg.get('cfg') == 8615040 and lg.get('renown') == 23, (lg.get('pool'), lg.get('cap')))
    chk("B7. a choice node is marked (Talented)", nodeOf(d, 110298).get('sl') is True)
    chk("B8. the tree tabs carry the first-row talent's icon", [t.get('i') for t in lg.get('trees', [])] == [236571, 136153, 236396],
        [t.get('i') for t in lg.get('trees', [])])
    c = last(L, 'legacyctl').get('c', {})
    chk("B9. the controller's cursor starts on the section tabs", c.get('focus') == "sections" and c.get('sec') == 1, c)
    chk("B10. no game window opened, no trace, no error", L.eval('#SPY') == 0 and errs(L) == [], (L.eval('SPY[1]'), errs(L)[:2]))
    return L


# ------------------------------------------------------------------------------------------------------------ C locked
def part_c():
    print("\n-- C locked (renown 0)")
    L = boot(renown=0)
    open_room(L)
    lg = last(L, 'legacy').get('l', {})
    chk("C1. u false with the game's own line", lg.get('u') is False
        and lg.get('lockw') == "This feature becomes available when your first character reaches level 25.", (lg.get('u'), lg.get('lockw')))
    row(L, "talents", 7)
    row(L, "talentn", 9)
    row(L, "talents", 2)
    a = last(L, 'legacyack')
    chk("C2. Add refused 'not yet', no C_Traits write", a.get('op') == "add" and a.get('ok') is False and a.get('why') == "not yet" and calls(L) == [], (a, calls(L)))
    k0 = len(docs(L, 'legacyctl'))
    press(L, "PADDDOWN", "PAD1", "PAD3")
    chk("C3. the controller moves nothing (no new cursor, no box)", len(docs(L, 'legacyctl')) == k0
        and last(L, 'legacyctl').get('c', {}).get('lock') is True and calls(L) == [])
    press(L, "PAD2")
    chk("C4. B still leaves (the capture let go 'B')", L.eval('rawget(_G, "HOLDER")') is None and L.eval('CAPS[#CAPS]') == "release spells B", L.eval('CAPS[#CAPS]'))


# ------------------------------------------------------------------------------------------------------------ D touch on the trees
def part_d():
    print("\n-- D touch on the trees")
    L = boot()
    open_room(L)
    row(L, "talents", 7)                       # tree 2: Adventure
    chk("D1. a tree tab by touch", last(L, 'legacy').get('l', {}).get('tree') == 2)
    row(L, "talentn", 1 + 4 * 2)               # column 1, row 2: Field Guide
    s = last(L, 'legacysel').get('sel', {})
    chk("D2. a cell pick selects the talent and sends its own text", s.get('id') == 110304 and s.get('n') == "Field Guide"
        and "rank 1" in (s.get('d') or "") and "rank 2" in (s.get('dn') or ""), s)
    c0 = len(calls(L))
    row(L, "talents", 2)                       # Add
    chk("D3. Add = ONE PurchaseRank", calls(L)[c0:] == ["PurchaseRank 110304"], calls(L)[c0:])
    a = last(L, 'legacyack')
    d = last(L, 'legacy')
    chk("D4. answered ok, the node staged '+', the pool one less", a.get('op') == "add" and a.get('ok') is True
        and nodeOf(d, 110304).get('pend') == "+" and nodeOf(d, 110304).get('rk') == 2 and d['l'].get('staged') is True
        and d['l']['pool']['have'] == 11, (a, nodeOf(d, 110304), d['l'].get('pool')))
    c0 = len(calls(L))
    row(L, "talents", 3)                       # Remove
    chk("D5. Remove = ONE RefundRank", calls(L)[c0:] == ["RefundRank 110304"], calls(L)[c0:])
    row(L, "talents", 2)
    c0 = len(calls(L))
    row(L, "talents", 5)                       # Apply (after the app's own box)
    chk("D6. Apply = ONE CommitConfig", calls(L)[c0:] == ["CommitConfig"], calls(L)[c0:])
    L.execute('runTimers(NOW + 1)')
    acks = docs(L, 'legacyack')
    chk("D7. the game's commit event answers 'applied' ok", any(x.get('op') == "applied" and x.get('ok') is True for x in acks), acks[-2:])
    chk("D8. the applied rank shows, nothing staged", nodeOf(last(L, 'legacy'), 110304).get('rk') == 2
        and not last(L, 'legacy')['l'].get('staged'), nodeOf(last(L, 'legacy'), 110304))
    # Undo
    row(L, "talents", 2)
    c0 = len(calls(L))
    row(L, "talents", 4)
    chk("D9. Undo = ONE RollbackConfig", calls(L)[c0:] == ["RollbackConfig"], calls(L)[c0:])
    c0 = len(calls(L))
    row(L, "talents", 4)
    chk("D10. Undo with nothing staged: refused 'nothing', no call", calls(L)[c0:] == [] and last(L, 'legacyack').get('why') == "nothing")
    # column 9 was Reset (l3): nothing is asked of the game at all
    L.execute(COUNT_ALL)
    c0 = len(calls(L))
    L.execute('ASKED = 0; WowCompanion.pad.rows["talents"].handler(nil, 9)')
    chk("D11. column 9: 'unknown column', no C_Traits function called, no write", int(L.eval('ASKED')) == 0 and calls(L)[c0:] == []
        and last(L, 'legacyack').get('why') == "unknown column", (L.eval('ASKED'), calls(L)[c0:], last(L, 'legacyack')))
    chk("D12. no Reset in the room's API", L.eval('WowCompanion.legacy.reset') is None)
    # Remove takes a point not applied yet only, also within the 0.3 s before the next document (Field Guide: 2 applied of 3)
    tap = 'WowCompanion.pad.rows["talents"].handler(nil, %d)'
    row(L, "talentn", 1 + 4 * 2)
    c0 = len(calls(L))
    row(L, "talents", 2)
    L.execute(tap % 3)
    a1 = last(L, 'legacyack')
    L.execute(tap % 3)
    a2 = last(L, 'legacyack')
    chk("D13. two Removes at once after one Add: ONE RefundRank, the second refused 'applied'", calls(L)[c0:] == ["PurchaseRank 110304", "RefundRank 110304"]
        and a1.get('ok') is True and a2.get('why') == "applied", (calls(L)[c0:], a1, a2))
    L.execute('runTimers(NOW + 1)')
    # a finger on the talent already chosen is echoed (the app's buttons wait for it)
    k0 = len(docs(L, 'legacysel'))
    row(L, "talentn", 1 + 4 * 2)
    chk("D13b. a pick of the talent already chosen is echoed", len(docs(L, 'legacysel')) == k0 + 1 and last(L, 'legacysel')['sel'].get('id') == 110304)
    # a choice node: SetSelection with the available entry (the first is not available for this class)
    L.execute('N[110301][5] = 5')               # Well Rested full: its arrow opens Talented
    row(L, "talents", 6); row(L, "talents", 7)
    row(L, "talentn", 1 + 4 * 1)               # Talented
    c0 = len(calls(L))
    row(L, "talents", 2)
    chk("D14. a choice node: ONE SetSelection with the entry the game says is available", calls(L)[c0:] == ["SetSelection 110298 1102982"], calls(L)[c0:])
    # an empty cell
    row(L, "talentn", 3 + 4 * 3)
    chk("D15. an empty cell: refused 'empty', the selection kept", last(L, 'legacyack').get('why') == "empty"
        and last(L, 'legacysel').get('sel', {}).get('id') == 110298)
    # the same rows on the TALENTS page still reach the Talents room
    L.execute('BK.setPage("talents"); runTimers(NOW + 1)')
    c0 = len(calls(L)); a0 = len(docs(L, 'legacyack'))
    row(L, "talents", 2)
    chk("D16. on the Talents page the talents row is the Talents room's again", calls(L)[c0:] == [] and len(docs(L, 'legacyack')) == a0
        and last(L, 'talentsack').get('op') == "add", last(L, 'talentsack'))
    chk("D17. leaving the Legacy page stops its heartbeat ride", L.eval('WowCompanion.legacy.isOpen()') is False)
    chk("D18. no trace, no error", L.eval('#SPY') == 0 and errs(L) == [], (L.eval('SPY[1]'), errs(L)[:2]))


# ------------------------------------------------------------------------------------------------------------ E the controller
def part_e():
    print("\n-- E the controller")
    L = boot()
    open_room(L)
    press(L, "PADDRIGHT")
    chk("E1. Right on the sections opens Challenges at once", last(L, 'legacy')['l'].get('sec') == 2)
    press(L, "PADDLEFT", "PADDDOWN")
    c = last(L, 'legacyctl')['c']
    chk("E2. Trees, Down: the tree tabs", c.get('focus') == "trees" and c.get('sec') == 1, c)
    press(L, "PADDRIGHT")
    chk("E3. Right on the tree tabs shows Adventure", last(L, 'legacy')['l'].get('tree') == 2)
    press(L, "PADDDOWN")
    s = last(L, 'legacysel').get('sel', {})
    chk("E4. Down: the grid, on the tree's first talent (High Alert)", last(L, 'legacyctl')['c'].get('focus') == "grid" and s.get('id') == 110305, s)
    press(L, "PADDDOWN")
    chk("E5. the D-pad goes to the nearest talent (Talented below)", last(L, 'legacysel')['sel'].get('id') == 110298)
    press(L, "PADDDOWN")
    chk("E6. and on (Field Guide)", last(L, 'legacysel')['sel'].get('id') == 110304)
    c0 = len(calls(L))
    press(L, "PAD1")
    chk("E7. A = ONE PurchaseRank", calls(L)[c0:] == ["PurchaseRank 110304"], calls(L)[c0:])
    c0 = len(calls(L))
    press(L, "PAD4")
    chk("E8. Y = ONE RefundRank", calls(L)[c0:] == ["RefundRank 110304"], calls(L)[c0:])
    press(L, "PAD1")
    c0 = len(calls(L))
    press(L, "PAD3")
    chk("E9. X opens the Apply box, no call yet", last(L, 'legacyctl')['c'].get('box') == "apply" and calls(L)[c0:] == [])
    chk("E10. a box open: Book keeps B for the box (not the game's close)", L.eval('WowCompanion.legacyCtl.boxOpen()') is True)
    press(L, "PADDUP", "PAD4")
    chk("E11. in the box only A / B do anything", calls(L)[c0:] == [] and last(L, 'legacyctl')['c'].get('box') == "apply")
    press(L, "PAD2")
    chk("E12. B cancels the box, the room stays held", last(L, 'legacyctl')['c'].get('box') is None and L.eval('rawget(_G, "HOLDER")') is not None)
    press(L, "PAD3", "PAD1")
    chk("E13. X then A = ONE CommitConfig", calls(L)[c0:] == ["CommitConfig"], calls(L)[c0:])
    L.execute('runTimers(NOW + 1)')
    # the foot: Undo with nothing staged opens nothing; two stops, on the wire 1 and 3 as when Reset stood between them
    press(L, "PADDDOWN", "PADDDOWN")
    c = last(L, 'legacyctl')['c']
    chk("E14. Down past the last talent: the foot (Undo)", c.get('focus') == "foot" and c.get('foot') == 1, c)
    press(L, "PAD1")
    chk("E15. Undo with nothing staged: no box", last(L, 'legacyctl')['c'].get('box') is None)
    c0 = len(calls(L))
    press(L, "PADDRIGHT")
    f1 = last(L, 'legacyctl')['c'].get('foot')
    press(L, "PADDRIGHT")
    chk("E16. two foot stops: Right is Apply, and the end", f1 == 3 and last(L, 'legacyctl')['c'].get('foot') == 3
        and L.eval('WowCompanion.legacyCtl.state().foot') == 2 and calls(L)[c0:] == [], (f1, last(L, 'legacyctl')['c']))
    press(L, "PADDUP", "PAD1", "PADDDOWN")
    c0 = len(calls(L))
    press(L, "PADDLEFT", "PAD1")
    chk("E17. Undo box (staged now)", last(L, 'legacyctl')['c'].get('box') == "undo")
    c0 = len(calls(L))
    press(L, "PAD1")
    chk("E18. A in the Undo box = ONE RollbackConfig", calls(L)[c0:] == ["RollbackConfig"], calls(L)[c0:])
    # a touch closes the controller's box too
    press(L, "PADUP" if False else "PADDUP")
    row(L, "talentn", 1 + 4 * 2)
    row(L, "talents", 2)
    press(L, "PAD3")
    row(L, "talents", 10)
    chk("E19. a touch on Cancel closes the controller's box", last(L, 'legacyctl')['c'].get('box') is None)
    press(L, "PAD3")
    row(L, "talents", 5)
    chk("E20. Apply by touch closes the controller's box as well", last(L, 'legacyctl')['c'].get('box') is None)
    # another tree by finger while the controller is on the talents: no talent is chosen, the first press only places the cursor
    first = {1: 7, 2: 6, 3: 6}                                # (a tree tab beside the one asked for, so the tree really changes)
    for key in ("PAD1", "PAD4", "PADDDOWN"):
        for tree in (1, 2, 3):
            row(L, "talents", first[tree]); press(L, "PADDDOWN")
            L.execute('WowCompanion.legacyCtl.state().focus = "grid"')
            row(L, "talents", 5 + tree)
            none = last(L, 'legacysel')['sel']
            c0 = len(calls(L))
            press(L, key)
            got = last(L, 'legacysel')['sel']
            top = sorted((x['r'], x['c'], x['id']) for x in last(L, 'legacy')['l']['nodes'] if x['t'] == tree)[0][2]
            chk("E22. tree %d by finger, then %s: the cursor stands on its first talent, no call" % (tree, key), none.get('none') is True
                and calls(L)[c0:] == [] and got.get('id') == top and last(L, 'legacyctl')['c'].get('note') == "place", (none, calls(L)[c0:], got.get('id'), top))
    chk("E21. no trace, no error", L.eval('#SPY') == 0 and errs(L) == [], (L.eval('SPY[1]'), errs(L)[:2]))


# ------------------------------------------------------------------------------------------------------------ F a fight
def part_f():
    print("\n-- F a fight (the user's pick 2026-12-08: \"Allow staging, block Apply\")")
    L = boot()
    open_room(L)
    row(L, "talents", 7)                                     # Adventure
    row(L, "talentn", 1 + 4 * 2)                             # Field Guide (1 applied of 3)
    row(L, "talents", 2)                                     # +1 staged before the fight
    L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED")')

    def step(col):
        p0, c0 = int(L.eval('PULSES')), len(calls(L))
        row(L, "talents", col)
        return calls(L)[c0:], docs(L, 'legacyack')[-1], int(L.eval('PULSES')) - p0

    got, ack, pulse = step(3)
    chk("F1. a fight: Remove of a point not yet applied unstages it (ONE RefundRank)", got == ["RefundRank 110304"] and ack.get('ok') is True
        and pulse == 0, (got, ack, pulse))
    got, ack, pulse = step(3)
    chk("F2. a fight: Remove of an APPLIED point is refused 'applied', as ever, no write", got == [] and ack.get('why') == "applied"
        and pulse == 0, (got, ack, pulse))
    got, ack, pulse = step(2)
    chk("F3. a fight: Add stages (ONE PurchaseRank)", got == ["PurchaseRank 110304"] and ack.get('ok') is True and pulse == 0, (got, ack, pulse))
    got, ack, pulse = step(5)
    chk("F4. a fight: Apply is refused 'combat', no CommitConfig, one red pulse", got == [] and ack.get('why') == "combat" and pulse == 1,
        (got, ack, pulse))
    p0 = int(L.eval('PULSES'))
    press(L, "PAD3")
    chk("F5. X in a fight opens no Apply box (the red pulse instead)", last(L, 'legacyctl')['c'].get('box') is None
        and int(L.eval('PULSES')) - p0 == 1, (last(L, 'legacyctl')['c'], int(L.eval('PULSES')) - p0))
    got, ack, pulse = step(4)
    chk("F6. a fight: Undo of the staged changes goes (ONE RollbackConfig)", got == ["RollbackConfig"] and ack.get('ok') is True and pulse == 0,
        (got, ack, pulse))
    got, ack, pulse = step(9)
    chk("F7. a fight: column 9 is unknown there too", got == [] and ack.get('why') == "unknown column" and pulse == 0, (got, ack, pulse))
    c0 = len(calls(L))
    press(L, "PAD1")
    chk("F8. a fight: the controller's A on a talent stages it (ONE PurchaseRank)", calls(L)[c0:] == ["PurchaseRank 110304"], calls(L)[c0:])
    chk("F9. the document says combat", last(L, 'legacy')['l'].get('combat') is True, last(L, 'legacy')['l'].get('combat'))
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')
    c0 = len(calls(L))
    row(L, "talents", 5)
    chk("F10. after the fight Apply works again (ONE CommitConfig)", calls(L)[c0:] == ["CommitConfig"], calls(L)[c0:])
    chk("F11. no trace, no error", L.eval('#SPY') == 0 and errs(L) == [], (L.eval('SPY[1]'), errs(L)[:2]))


# ------------------------------------------------------------------------------------------------------------ G challenges
def part_g():
    print("\n-- G challenges")
    L = boot()
    open_room(L)
    s0 = n(L)
    row(L, "talents", 12)
    lg = last(L, 'legacy')['l']
    names = [r.get('n') for r in lg.get('cats', [])]
    chk("G1. the categories: tops, the class's top open with its children that have challenges (Classes > Shaman, Warrior)",
        names == ["Classes", "Shaman", "Warrior", "Tradeskills", "Adventure"], names)
    chk("G2. a category with no challenge (Dungeons, Druid) is hidden, the game's HasChallenges", "Dungeons" not in names and "Druid" not in names, names)
    chk("G3. the Shaman's own category first", lg.get('cat') == 15583)
    ach = lg.get('ach', [])
    chk("G4. its challenges: done by THIS character, progress on the others", [a.get('n') for a in ach] == ["Novice Shaman", "Experienced Shaman", "Master Shaman"]
        and ach[0].get('done') is True and ach[1].get('pr') == {"q": 31, "r": 45} and ach[0].get('i') == 136243, ach[:2])
    i = names.index("Warrior")
    row(L, "talentn", 16 + i)
    lg = last(L, 'legacy')['l']
    ach = lg.get('ach', [])
    chk("G5. a leaf row picked: its challenges; earned by ANOTHER character is not done here",
        lg.get('cat') == 15585 and len(ach) == 1 and not ach[0].get('done'), ach)
    row(L, "talentn", 16 + 0)                  # Classes: folds
    names2 = [r.get('n') for r in last(L, 'legacy')['l'].get('cats', [])]
    chk("G6. a parent row folds its children", names2 == ["Classes", "Tradeskills", "Adventure"], names2)
    row(L, "talentn", 16 + names2.index("Adventure"))
    ach = last(L, 'legacy')['l'].get('ach', [])
    chk("G7. several criteria: the count done (1 / 3)", ach and ach[0].get('pr') == {"q": 1, "r": 3}, ach)
    wire = "".join(raw(L, s0))
    chk("G8. no character name anywhere on the wire (earnedBy is never kept)", "Korvash" not in wire and "Otheralt" not in wire)
    chk("G9. the game's search string never set (shared state)", int(L.eval('SEARCHES')) == 0)
    # the controller on the challenges
    press(L, "PADDDOWN")
    c = last(L, 'legacyctl')['c']
    chk("G10. Down from the sections: the category rows", c.get('focus') == "cats" and c.get('row') == 1, c)
    press(L, "PAD1")
    chk("G11. A on Classes opens it again", [r.get('n') for r in last(L, 'legacy')['l'].get('cats', [])][1] == "Shaman")
    press(L, "PADDDOWN", "PAD1", "PADDRIGHT")
    c = last(L, 'legacyctl')['c']
    chk("G12. Down to Shaman, A, Right: the challenge list", c.get('focus') == "list" and c.get('item') == 1
        and last(L, 'legacy')['l'].get('cat') == 15583, c)
    press(L, "PADDDOWN", "PADDDOWN", "PADDDOWN")
    chk("G13. the list cursor stops at the last challenge", last(L, 'legacyctl')['c'].get('item') == 3)
    chk("G14. no C_Traits write on this page, no error", calls(L) == [] and errs(L) == [], errs(L)[:2])


# ------------------------------------------------------------------------------------------------------------ H rewards
def part_h():
    print("\n-- H rewards")
    L = boot()
    open_room(L)
    row(L, "talents", 13)
    rw = last(L, 'legacy')['l'].get('rw', [])
    chk("H1. the renown track's four levels with each reward", [r.get('lv') for r in rw] == [15, 25, 40, 55]
        and rw[1].get('n') == "Spectral Bear Cub" and rw[1].get('i') == 294471
        and rw[1].get('d') == "Visit Innkeeper Wiley in Ratchet to claim your reward.", rw[:2])
    press(L, "PADDDOWN", "PADDRIGHT", "PADDRIGHT", "PADDRIGHT", "PADDRIGHT")
    c = last(L, 'legacyctl')['c']
    chk("H2. the cards: Left / Right, stops at the last", c.get('focus') == "cards" and c.get('card') == 4, c)
    chk("H3. no C_Traits write, no error", calls(L) == [] and errs(L) == [])


# ------------------------------------------------------------------------------------------------------------ I the probe
def part_i():
    print("\n-- I the probe (test builds)")
    L = boot()
    open_room(L)
    row(L, "talents", 7); row(L, "talentn", 9); row(L, "talents", 2)
    chk("I1. nothing on the probe path before op 14", docs(L, 'wcprobe') == [])
    s0 = n(L)
    padtab(L, 39, 38, 0, 6, 14)
    lines = [d['w'] for d in docs(L, 'wcprobe', s0)]
    chk("I2. a start line with the class and level, no name", lines and lines[0].startswith("WCPROBE LEGACY start v=l3 class=SHAMAN level=31")
        and all("Korvash" not in w for w in lines), lines[:1])
    cfg = [w for w in lines if w.startswith("WCPROBE LEGACY cfg ")]
    chk("I3. each tree's config id and its plain fields (no strings)", len(cfg) == 3 and all("cfg=8615040" in w and "ID=8615040" in w
        and "type=3" in w and "treeIDs=#3" in w and "Legacy" not in w for w in cfg), cfg)
    chk("I4. CanEditConfig and the pool per tree", sum(1 for w in lines if w.startswith("WCPROBE LEGACY edit ")) == 3
        and sum(1 for w in lines if w.startswith("WCPROBE LEGACY pool ") and "quantity=" in w) == 3)
    chk("I5. the config types and the cap", any(w.startswith("WCPROBE LEGACY configtypes ") and "Generic=3" in w for w in lines)
        and "WCPROBE LEGACY cap 60" in lines)
    chk("I6. the probe calls nothing", calls(L) == ["PurchaseRank 110304"], calls(L))
    s0 = n(L)
    row(L, "talents", 5)
    L.execute('runTimers(NOW + 1)')
    lines = [d['w'] for d in docs(L, 'wcprobe', s0)]
    chk("I7. an action's answer and the commit event", "WCPROBE LEGACY act apply ok=true ret=true" in lines
        and any(w.startswith("WCPROBE LEGACY event TRAIT_CONFIG_UPDATED") for w in lines), lines)
    s0 = n(L)
    L.execute('REFUSE = "Interface action failed because of an AddOn"')
    row(L, "talents", 2)
    lines = [d['w'] for d in docs(L, 'wcprobe', s0)]
    chk("I8. a refused call's error reaches the probe, the room says refused", any(w.startswith("WCPROBE LEGACY act add ok=false err=") and "AddOn" in w for w in lines)
        and last(L, 'legacyack').get('why') == "refused", lines)
    L.execute('REFUSE = nil')
    s0 = n(L)
    L.execute('fire("ADDON_ACTION_BLOCKED", "WowCompanionSpells", "C_Traits.CommitConfig()")')
    lines = [d['w'] for d in docs(L, 'wcprobe', s0)]
    chk("I9. ADDON_ACTION_BLOCKED said", lines == ["WCPROBE LEGACY event ADDON_ACTION_BLOCKED addon=WowCompanionSpells fn=C_Traits.CommitConfig()"], lines)
    s0 = n(L)
    padtab(L, 39, 38, 0, 6, 14)
    chk("I10. a second op 14 only says again", [d['w'] for d in docs(L, 'wcprobe', s0)] == ["WCPROBE LEGACY again"])
    chk("I11. no trace, no error", L.eval('#SPY') == 0 and errs(L) == [], (L.eval('SPY[1]'), errs(L)[:2]))
    # a fresh world: ADDON_ACTION_BLOCKED before the probe says nothing
    M = boot()
    M.execute('fire("ADDON_ACTION_BLOCKED", "x", "y")')
    chk("I12. without the probe nothing goes on the probe path", docs(M, 'wcprobe') == [])
    # t10: a game that names no cap (the read gives no value): the last line comes all the same
    M.execute('C_Traits.GetMaxAvailableTraitCurrency = function() end')
    padtab(M, 39, 38, 0, 6, 14)
    chk("I13. no cap known: said so", [d['w'] for d in docs(M, 'wcprobe')][-1:] == ["WCPROBE LEGACY cap nil"], [d['w'] for d in docs(M, 'wcprobe')][-1:])


# ------------------------------------------------------------------------------------------------------------ J leaving
def part_j():
    print("\n-- J leaving")
    L = boot()
    open_room(L)
    press(L, "PAD2")
    chk("J1. B leaves: the capture let go 'B' (the app goes Home)", L.eval('rawget(_G, "HOLDER")') is None and L.eval('CAPS[#CAPS]') == "release spells B"
        and L.eval('WowCompanion.legacy.isOpen()') is False, L.eval('CAPS[#CAPS]'))
    open_room(L)
    padtab(L, 39, 38, 0, 6, 1)
    chk("J2. op 1 closes (the room's close)", L.eval('rawget(_G, "HOLDER")') is None and L.eval('BK.ctl.pg') == "book", (L.eval('rawget(_G, "HOLDER")'), L.eval('BK.ctl.pg')))
    open_room(L)
    L.execute('WowCompanion.spellsRoom.open("talents"); runTimers(NOW + 1)')
    chk("J3. the Talents door from Legacy moves the page, the controller kept", L.eval('BK.ctl.pg') == "talents" and L.eval('rawget(_G, "HOLDER")') is not None)
    L.execute('WowCompanion.spellsRoom.setPage("legacy"); runTimers(NOW + 1)')
    chk("J4. and back to Legacy", L.eval('BK.ctl.pg') == "legacy" and L.eval('WowCompanion.legacy.isOpen()') is True)
    chk("J5. login sends the small legacy document once (the wheel knows the lock before the room opens)",
        (lambda M: (M.execute('WowCompanion.snapshot("login"); runTimers(NOW + 1)'), docs(M, 'legacy'))[1])(boot(renown=0))[:1]
        and docs_first_u(boot(renown=0)) is False)


def main():
    for p in (part_a, part_b, part_c, part_d, part_e, part_f, part_g, part_h, part_i, part_j):
        try:
            p()
        except Exception as e:  # noqa: BLE001
            import traceback
            traceback.print_exc()
            fails.append(p.__name__ + " raised " + repr(e))
    print("\n%d passed, %d failed" % (passes, len(fails)))
    for f in fails:
        print("  FAIL", f)
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()

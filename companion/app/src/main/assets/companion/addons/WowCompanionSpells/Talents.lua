-- WowCompanionSpells / Talents.lua
-- The TALENTS room's data and actions: the character's class talent tree as the game's own talent window reads it, and the
-- four ways the room may change it (Add Point, Remove Point, Undo, Apply).
--
-- USER RULINGS (2026-09-30, relayed as the user's answers): layout "A, one school at a time"; the first build "See and learn";
-- Legacy is "Its own room, later" (nothing of it here). Earlier: two rooms (Spellbook, Talents), the Talents door in the Spellbook,
-- B goes Home, and nothing drawn from memory: Forever's trees are its own (9 class trees, 3 schools x 4 columns, one point pool).
--
-- WHAT THE GAME DOES, read in this client's source (blizzard_sharedtalentui, blizzard_playerspells/camelot/classtalents):
--   * the class tree is the active spec group's combat config (C_SpecializationInfo.GetCombatConfigIDForSpecGroup); its first tree
--   * the three schools are the tree's display groups (C_Traits.GetGroupDisplayInfoByTreeID), each with the points spent in it
--   * a node shows when isVisible; Add Point = C_Traits.PurchaseRank, Remove = C_Traits.RefundRank, Undo = C_Traits.RollbackConfig,
--     Apply = C_Traits.CommitConfig. Every change is STAGED until Apply; closing the window keeps it. The game stages the refund of an
--     APPLIED point too, but such points only come out at a class trainer: Remove here takes a point NOT APPLIED YET, nothing else (t11).
--   * the requirement lines under a talent come from its conditions: the best gate, the lowest unmet level, an unmet condition left
--     out when a sufficient one of its type is met (TalentFrameBaseMixin:AddConditionsToTooltip)
-- NO RESET (t11, the user 2026-12-24: "you can only fully reset talents at a class trainer, so today when you hit that button they all
-- clear, but only the available points should clear"; "honestly I dont really get the point of the undo and the reset, it seemes redundant"):
-- Undo is the one way back, for the points not applied yet.
--
-- TAINT (the bags lesson of 2026-09-28): this file never opens, closes, shows or hides a game window and runs none of the game's UI
-- code that writes shared state. Its changes are C API calls. Two reads may be the game's Lua: once the game's talent code has loaded
-- it REPLACES C_Traits.GetEntryInfo and C_Traits.GetConditionInfo with wrappers (blizzard_sharedtalentutil.lua) that only read and
-- return (a cost table added, a tooltip text formatted). Whether PurchaseRank / CommitConfig from addon code are accepted is reasoned
-- (no restriction in the API documentation), NOT proven: the first device run watches for refused actions.
--
-- Every value goes through S() / SN() (the T* wrappers), so nothing raw is ever concatenated or formatted.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

local TV = "t11"                -- bump on every change; the app shows it, so a stale build is visible (t11: no Reset, Remove takes only a point not applied yet; t10: a finger on Primary / Secondary, issue 743; t9: the Legacy block, feat/legacy-room)
local MAX_NODES = 160           -- nodes read per tree (a class tree has 50-54; a margin for hidden ones)
local MAX_DESC = 600            -- characters of a rank's description
local MAX_GRID = 16             -- a node further than this many steps from its school's corner is odd: listed, not placed
-- feat/legacy-room: the old PET_TREES probe (1187-1189) was never the pet's: those are the LEGACY trees (one config for the three on the
-- device, b113). They are read by the Legacy block at the end of this file now; the pet probe keeps only the game's pet tree name.

local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end

-- S() that also counts sentinel hits, so a change in what the game keeps secret shows on the wire (`sec`)
local tally = { secret = 0, threw = 0 }
local function T(fn)
    local v = S(fn)
    if v == WC.SECRET then tally.secret = tally.secret + 1
    elseif v == WC.THREW then tally.threw = tally.threw + 1 end
    return v
end
local function TS(fn) local v = T(fn); if type(v) == "string" and real(v) then return v end end
local function TN(fn) local v = T(fn); if type(v) == "number" then return v end end
local function TB(fn) local v = T(fn); if type(v) == "boolean" then return v end end
local function TT(fn) local ok, v = CALL(fn); if ok and type(v) == "table" then return v end end
local function yes(b) if b then return true end end
local function clip(s, n) if type(s) == "string" and #s > n then return s:sub(1, n) end return s end

-- a plain list of plain numbers out of an API table (node ids, group ids, condition ids), or {}
local function ids(t)
    local out = {}
    if type(t) ~= "table" then return out end
    for i = 1, MAX_NODES do
        local v = TN(function() return t[i] end)
        if v == nil then break end
        out[#out + 1] = v
    end
    return out
end

local function inCombat() return TB(function() return InCombatLockdown() end) == true end

-- t11: does [nodeID] hold a point NOT APPLIED YET? Asked of the game at the press (its own staged list), never of the last document: that
-- one is up to 0.3 s old, and a second Remove in that time took an applied point. Without the list: the rank shown over the one in force.
function WC.traitPointPending(cfg, nodeID)
    local function has(list)
        for _, id in ipairs(ids(list)) do if id == nodeID then return true end end
        return false
    end
    local function raised()
        local info = TT(function() return C_Traits.GetNodeInfo(cfg, nodeID) end)
        local now, was = info and TN(function() return info.currentRank end), info and TN(function() return info.activeRank end)
        return now ~= nil and was ~= nil and now > was
    end
    local okS, bought, refunded, swapped = CALL(function() return C_Traits.GetStagedChanges(cfg) end)
    if not (okS and type(bought) == "table") then return raised() end
    if has(refunded) then return false end
    return has(bought) or (has(swapped) and raised())       -- (a choice talent's first pick may stand in the third list)
end

-- ---------------------------------------------------------------- the config

-- the active spec group's class-talent config and its tree (the camelot frame: SetTab -> GetCombatConfigIDForSpecGroup)
local function current()
    local group = TN(function() return C_SpecializationInfo.GetActiveSpecGroup() end)
    local cfg = group and TN(function() return C_SpecializationInfo.GetCombatConfigIDForSpecGroup(group) end)
    if not cfg then cfg = TN(function() return C_ClassTalents.GetActiveConfigID() end) end
    if not cfg then return nil end
    local info = TT(function() return C_Traits.GetConfigInfo(cfg) end)
    local tree = info and TN(function() return info.treeIDs[1] end)
    return cfg, tree, group
end

-- ---------------------------------------------------------------- one node

local function nameAndIcon(cfg, entryID)
    if not entryID then return nil end
    local entry = TT(function() return C_Traits.GetEntryInfo(cfg, entryID) end)
    local defID = entry and TN(function() return entry.definitionID end)
    local def = defID and TT(function() return C_Traits.GetDefinitionInfo(defID) end)
    if not def then return nil end
    local spell = TN(function() return def.spellID end)
    local name = TS(function() return def.overrideName end)
    if name == "" then name = nil end
    if not name and spell then name = TS(function() return C_Spell.GetSpellName(spell) end) end
    local icon = TN(function() return def.overrideIcon end)
    if (not icon or icon == 0) and spell then icon = TN(function() return C_Spell.GetSpellTexture(spell) end) end
    return name, icon, spell
end

-- t8 (the user 2026-10-09 after t7: "I have no points to spend but green still showing"): the node's canPurchaseRank does NOT count
-- the points. The game's own button (blizzard_talentbuttonbase / blizzard_talentbuttonspend: CanPurchaseRank = nodeInfo.canPurchaseRank
-- and CanAfford(); IsSelectable = not maxed, not locked, CanAfford) checks the cost against the tree's currency itself
-- (TalentFrameBaseMixin:CanAfford: every cost's amount <= that currency's quantity). [qty] = currency id -> quantity left.
local function affordable(cfg, nodeID, qty)
    if not qty then return true end
    local cost = TT(function() return C_Traits.GetNodeCost(cfg, nodeID) end)
    if type(cost) ~= "table" then
        -- no cost list readable: the first pool decides (Forever's class tree has one)
        for _, q in pairs(qty) do if q <= 0 then return false end end
        return true
    end
    for i = 1, 8 do
        local c = TT(function() return cost[i] end)
        if not c then break end
        local id, amount = TN(function() return c.ID end), TN(function() return c.amount end) or 0
        if not id or (qty[id] or 0) < amount then return false end
    end
    return true
end

local function readNode(cfg, nodeID, qty)
    local info = TT(function() return C_Traits.GetNodeInfo(cfg, nodeID) end)
    if not info then return nil end
    if TB(function() return info.isVisible end) ~= true then return nil end
    local n = {
        id = nodeID,
        x = TN(function() return info.posX end), y = TN(function() return info.posY end),
        rk = TN(function() return info.currentRank end) or 0,      -- what the window shows, staged changes included
        a = TN(function() return info.activeRank end),             -- the rank in force (to be confirmed on the device)
        p = TN(function() return info.ranksPurchased end),
        max = TN(function() return info.maxRanks end) or 1,
        cp = yes(TB(function() return info.canPurchaseRank end)),     -- t8: and affordable (below)
        cr = yes(TB(function() return info.canRefundRank end)),
        av = yes(TB(function() return info.isAvailable end)),
        me = yes(TB(function() return info.meetsEdgeRequirements end)),
    }
    if n.cp and not affordable(cfg, nodeID, qty) then n.cp = nil end   -- t8: the game's CanPurchaseRank (CanAfford)
    n.e = TN(function() return info.activeEntry.entryID end) or TN(function() return info.entryIDs[1] end)
    n.ne = TN(function() return info.nextEntry.entryID end)          -- the game's tooltip reads an unlearnt talent's text from it
    n.n, n.i, n.s = nameAndIcon(cfg, n.e)
    n.groups = ids(TT(function() return info.groupIDs end))
    n.conds = ids(TT(function() return info.conditionIDs end))
    -- where its arrows go (the talents it opens), and whether each arrow is lit
    local edges = TT(function() return info.visibleEdges end)
    if edges then
        for i = 1, 8 do
            local ed = TT(function() return edges[i] end)
            if not ed then break end
            local to = TN(function() return ed.targetNode end)
            if to then
                n.to = n.to or {}
                n.to[#n.to + 1] = to
                n.lit = n.lit or {}
                n.lit[#n.lit + 1] = TB(function() return ed.isActive end) == true
                n.edgeTypes = n.edgeTypes or {}
                n.edgeTypes[#n.edgeTypes + 1] = TN(function() return ed.type end)
            end
        end
    end
    -- t6 (the user 2026-10-09: "in the Talents menu, they show Green, even when there is not points available to spend"): the game's own
    -- order (blizzard_sharedtalentui TalentButtonBaseMixin:CalculateVisualState): Maxed, then SELECTABLE (green: not maxed, not locked
    -- AND affordable = canPurchaseRank), then progress (partly learnt: the normal look), else grey. An unlocked tier with no point to
    -- spend is NOT green any more (it was "available and its arrows met", which ignored the points).
    -- t7 (UI Art's kit Talent.GREY, the game's "Disabled"): reachable (available, its arrows met) but nothing to spend and nothing learnt
    -- is the game's grey frame, apart from "locked" (row or arrow not met)
    if n.rk >= n.max then n.st = "full"
    elseif n.cp then n.st = "open"
    elseif n.rk > 0 then n.st = "part"
    elseif n.av and n.me then n.st = "grey"
    else n.st = "locked" end
    return n
end

-- ---------------------------------------------------------------- the grid

-- The positions are the game's own units (this client's data: a school's four columns 600 apart, the schools 2200 apart, the rows
-- 600 apart, one node 10 units off its row). Step = the smallest gap between distinct values that is more than a nudge; a column
-- counts from its school's own left edge, a row from the top of the whole tree (the tiers line up across the schools).
local NUDGE = 100
local function stepOf(values)
    table.sort(values)
    local step
    for i = 2, #values do
        local gap = values[i] - values[i - 1]
        if gap > NUDGE and (not step or gap < step) then step = gap end
    end
    return step
end

local function place(nodes, groupOf)
    local xs, ys, minX, minY = {}, {}, {}, nil
    for _, n in ipairs(nodes) do
        if n.x and n.y then
            xs[#xs + 1] = n.x; ys[#ys + 1] = n.y
            local g = groupOf[n] or 0
            if not minX[g] or n.x < minX[g] then minX[g] = n.x end
            if not minY or n.y < minY then minY = n.y end
        end
    end
    local sx, sy = stepOf(xs), stepOf(ys)
    local odd = {}
    for _, n in ipairs(nodes) do
        if n.x and n.y and sx and sy then
            local c = math.floor((n.x - minX[groupOf[n] or 0]) / sx + 0.5)
            local r = math.floor((n.y - minY) / sy + 0.5)
            if c >= 0 and c < MAX_GRID and r >= 0 and r < MAX_GRID then n.c, n.r = c, r
            else odd[#odd + 1] = n.id end
        end
    end
    return sx, sy, odd
end

-- ---------------------------------------------------------------- the requirement lines (the game's own rules)

local function condText(ci, schoolName)
    local fmt = TS(function() return ci.tooltipFormat end)
    if not fmt then return nil end
    local ok, text
    if TB(function() return ci.isAlwaysMet end) then return fmt end
    local level = TN(function() return ci.playerLevel end)
    local spent = TN(function() return ci.spentAmountRequired end)
    if level then ok, text = pcall(string.format, fmt, level)
    elseif spent then ok, text = pcall(string.format, fmt, spent, schoolName or "")
    else return nil end    -- a quest, an achievement or a spec condition: not expected on a class tree; left out, not guessed
    if ok and type(text) == "string" then return text end
end

local RANKS_ALLOWED = 5         -- Enum.TraitConditionType.RanksAllowed (read from the enum when it exists)
local function ranksAllowed()
    local v = TN(function() return Enum.TraitConditionType.RanksAllowed end)
    return v or RANKS_ALLOWED
end

local function requirements(cfg, node, schoolName)
    local infos = {}
    for _, condID in ipairs(node.conds or {}) do
        -- the game's wrapper (when loaded) takes (configID, condID, ignoreFontColor, traitTreeName); the C function the first two
        local ci = TT(function() return C_Traits.GetConditionInfo(cfg, condID) end)
        if ci then infos[#infos + 1] = { id = condID, ci = ci } end
    end
    local metTypes, bestGate, bestGateSpent, bestLevel, minLevel = {}, nil, nil, nil, nil
    local RA = ranksAllowed()
    for _, it in ipairs(infos) do
        local ci = it.ci
        it.met = TB(function() return ci.isMet end) == true
        it.type = TN(function() return ci.type end)
        it.gate = TB(function() return ci.isGate end) == true
        it.level = TN(function() return ci.playerLevel end)
        it.spent = TN(function() return ci.spentAmountRequired end)
        if TB(function() return ci.isSufficient end) and it.met and it.type then metTypes[it.type] = true end
        if it.gate and it.spent and (not bestGate or it.spent > bestGateSpent) then bestGate, bestGateSpent = it.id, it.spent end
        -- RanksAllowed: several level locks on one node, only the lowest UNMET one is shown (met ones are not shown either)
        it.lock = it.level and it.type == RA
        if it.lock and not it.met and (not bestLevel or it.level < minLevel) then bestLevel, minLevel = it.id, it.level end
    end
    local out = {}
    for _, it in ipairs(infos) do
        local show = true
        if not it.met and it.type and metTypes[it.type] then show = false end
        if it.gate and it.id ~= bestGate then show = false end
        if it.lock and it.id ~= bestLevel then show = false end
        if show then
            local text = condText(it.ci, schoolName)
            if text then out[#out + 1] = { t = text, met = it.met or nil } end
        end
    end
    return out
end

-- ---------------------------------------------------------------- the document

local sel = nil                 -- the selected node's id (the controller or a touch picks it)
local school = 1                -- the school on screen (1-based, the game's order): a touch pick is a cell of THIS school
local ROWS = { talents = false, talentn = false }   -- the pad rows, true once registered (false = the pad had no room)
local open = false              -- the room is open (the heartbeat re-sends only then)
local last = nil                -- the last collected tree, for the detail and the actions

-- THE GAME'S OWN GATE (its talent button, blizzard_micromenu PlayerSpellsMicroButtonMixin:UpdateMicroButton): talents can be used once the
-- player HAS EARNED A TALENT POINT; until then the button is disabled and says FEATURE_BECOMES_AVAILABLE_AT_LEVEL with the unlock level, which
-- ranks in the Legacy Adventure tree LOWER (camelot's GetTalentUnlockLevel override: MIN_TALENT_LEVEL minus the talented node's rank, at least 1).
-- The same reads here, never a call into the game's Lua.
local function unlockLevel()
    local base = TN(function() return Constants.LevelConstsExposed.MIN_TALENT_LEVEL end) or 10
    local lt = TN(function() return Constants.LegacyConsts.LEGACY_TREE_ADVENTURE_ID end)
    local ln = TN(function() return Constants.LegacyConsts.LEGACY_TREE_ADVENTURE_TALENTED_NODE_ID end)
    if not (lt and ln) then return base end
    local lcfg = TN(function() return C_Traits.GetConfigIDByTreeID(lt) end)
    if not lcfg then return base end
    local info = TT(function() return C_Traits.GetNodeInfo(lcfg, ln) end)
    local rank = info and TN(function() return info.activeRank end) or 0
    return math.max(1, base - rank)
end

local function talentGate(level)
    local unlock = unlockLevel()
    local earned = TB(function() return C_SpecializationInfo.HasPlayerEarnedATalentPoint() end)
    if earned == nil then earned = (level or 0) >= unlock end     -- the call missing: the level rule
    return earned, unlock
end

function WC.collectTalents()
    local doc = { kind = "class", lvl = TN(function() return UnitLevel("player") end), combat = yes(inCombat()) }
    -- `use` false = the game's talent button is disabled: the room greys its page (the user 2026-09-30: "they should just be Greyed out until
    -- its actually available in the game"), with the game's own line (`lockw`) and the unlock level (`unlock`)
    local use, unlock = talentGate(doc.lvl)
    doc.use, doc.unlock = use and true or false, unlock
    if not use then doc.lockw = TS(function() return string.format(FEATURE_BECOMES_AVAILABLE_AT_LEVEL, unlock) end) end
    -- the class token (the school pictures are talentbg_<class>_<school>); UnitClass returns name, token, id
    local okC, _, token = CALL(function() return UnitClass("player") end)
    if okC and WC.isPlain(token) and type(token) == "string" then doc.cls = token end
    tally.secret, tally.threw = 0, 0
    local cfg, tree, group = current()
    doc.cfg, doc.tree, doc.g = cfg, tree, group
    doc.ng = TN(function() return GetNumSpecGroups() end)
    local byID, groupOf, list = {}, {}, {}
    if cfg and tree then
        local okE, canEdit, why = CALL(function() return C_Traits.CanEditConfig(cfg) end)
        if okE and WC.isPlain(canEdit) and type(canEdit) == "boolean" then
            doc.edit = canEdit
            if not canEdit and WC.isPlain(why) and type(why) == "string" and why ~= "" then doc.why = why end
        end
        doc.staged = yes(TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end))
        -- the pool: what is left to spend (staged changes counted), the most there can be, what is spent
        local cur = TT(function() return C_Traits.GetTreeCurrencyInfo(cfg, tree, false) end)
        local c1 = cur and TT(function() return cur[1] end)
        local qty
        for i = 1, 4 do
            local ci = cur and TT(function() return cur[i] end)
            local id = ci and TN(function() return ci.traitCurrencyID end)
            if not id then break end
            qty = qty or {}
            qty[id] = TN(function() return ci.quantity end) or 0           -- t8: what is left of each (staged changes counted)
        end
        if c1 then
            doc.pool = { have = TN(function() return c1.quantity end), max = TN(function() return c1.maxQuantity end),
                         spent = TN(function() return c1.spent end) }
        end
        -- the schools, in the game's order, with the points spent in each
        doc.groups = {}
        local disp = TT(function() return C_Traits.GetGroupDisplayInfoByTreeID(tree) end)
        local gIndex, gids = {}, {}
        for i = 1, 8 do
            local d = disp and TT(function() return disp[i] end)
            if not d then break end
            local gid = TN(function() return d.groupID end)
            if gid then
                doc.groups[#doc.groups + 1] = { id = gid, n = TS(function() return d.displayName end),
                                                i = TN(function() return d.icon end) }
                gIndex[gid] = #doc.groups
                gids[#gids + 1] = gid
            end
        end
        local gcur = #gids > 0 and TT(function() return C_Traits.GetGroupCurrencyInfo(cfg, gids) end)
        for i = 1, #gids do
            local gc = gcur and TT(function() return gcur[i] end)
            local gid = gc and TN(function() return gc.traitNodeGroupID end)
            local spent = gc and TN(function() return gc.currencyInfos[1].spent end)
            if gid and gIndex[gid] then doc.groups[gIndex[gid]].spent = spent end
        end
        -- what is staged, node by node (the game's own list)
        local okS, bought, refunded = CALL(function() return C_Traits.GetStagedChanges(cfg) end)
        local plus, minus = {}, {}
        if okS then
            for _, id in ipairs(ids(bought)) do plus[id] = true end
            for _, id in ipairs(ids(refunded)) do minus[id] = true end
        end
        -- the nodes
        for _, nodeID in ipairs(ids(TT(function() return C_Traits.GetTreeNodes(tree) end))) do
            local n = readNode(cfg, nodeID, qty)
            if n then
                for _, gid in ipairs(n.groups) do if gIndex[gid] then n.g = gIndex[gid] break end end
                groupOf[n] = n.g
                if plus[nodeID] then n.pend = "+" elseif minus[nodeID] then n.pend = "-" end
                list[#list + 1] = n
                byID[nodeID] = n
            end
        end
        local sx, sy, odd = place(list, groupOf)
        doc.step = (sx or sy) and { x = sx, y = sy } or nil
        doc.odd = #odd > 0 and odd or nil
        doc.nodes = {}
        for _, n in ipairs(list) do
            -- the raw position travels only for a node that could not be placed (`odd`): step + column + row are the check
            local unplaced = n.c == nil or nil
            doc.nodes[#doc.nodes + 1] = { id = n.id, g = n.g, c = n.c, r = n.r, x = unplaced and n.x, y = unplaced and n.y,
                rk = n.rk, a = n.a, p = n.p, max = n.max, st = n.st, cp = n.cp, cr = n.cr, n = n.n, i = n.i, to = n.to,
                lit = n.lit, pend = n.pend }
        end
    end
    -- hunter pets: the pet's tree name (read-only)
    local petTree = TS(function() return C_PetInfo.GetPetTalentTree() end)
    if petTree then doc.pet = { tree = petTree } end
    if type(WC.pad) == "table" and type(WC.pad.describe) == "function" then
        local okd, d = pcall(WC.pad.describe)
        if okd and type(d) == "table" then doc.pad = d end
    end
    doc.rows = { talents = ROWS.talents, talentn = ROWS.talentn }
    if tally.secret > 0 or tally.threw > 0 then doc.sec = { s = tally.secret, t = tally.threw } end
    last = { cfg = cfg, byID = byID, list = list, groups = doc.groups, staged = doc.staged, use = doc.use }
    if sel and not byID[sel] then sel = nil end
    return doc
end

-- THE TEXT THE GAME HAS NOT LOADED YET (b-locked-talents, Thor batch2: "I have to move off and then back to that talent to read it"):
-- a talent the player never learnt has a spell whose text the client loads only when asked, so the FIRST read is empty and a later one
-- has it (the game's own tooltip refreshes itself when the data comes). Asked here, and the detail is sent again when it lands
-- (SPELL_DATA_LOAD_RESULT, below) and, should that event not come on this client, a few times a quarter second apart.
local emitDetail                -- below
local textWait = { id = nil, tries = 0 }
local TEXT_TRIES = 6
local function waitForText(n)
    if textWait.id ~= n.id then textWait.id, textWait.tries = n.id, 0 end
    if textWait.tries >= TEXT_TRIES then return end
    textWait.tries = textWait.tries + 1
    if n.s then pcall(function() C_Spell.RequestLoadSpellData(n.s) end) end
    C_Timer.After(0.25, function()
        if sel == n.id and emitDetail(false) then WC.push() end
    end)
end

-- the selected talent's detail: this rank's text and the next one's, and what it still needs
-- nothing selected travels as { none = true }: an empty table would be encoded as a JSON list, and the app would never see the clear
local function collectDetail()
    if not (last and last.cfg and sel) then return { none = true } end
    local n = last.byID[sel]
    if not n then return { none = true } end
    local d = { id = n.id, n = n.n, i = n.i, rk = n.rk, max = n.max, cp = n.cp, cr = n.cr, pend = n.pend, st = n.st }
    -- A LOCKED TALENT SAYS WHAT IT DOES TOO (b-locked-talents; the game's talent tooltip shows a locked one's text, its unmet
    -- requirements in red under it): the entry's own text; else the node's NEXT entry (what the game's tooltip reads for a talent
    -- with no rank yet, TalentDisplayMixin:AddTooltipDescription); else the talent's spell's own description
    local function said(s) return type(s) == "string" and s ~= "" and s or nil end
    local function textAt(rank)
        local t = n.e and said(TS(function() return C_Traits.GetTraitDescription(n.e, rank) end))
        if not t and n.ne then t = said(TS(function() return C_Traits.GetTraitDescription(n.ne, rank) end)) end
        if not t and n.s then t = said(TS(function() return C_Spell.GetSpellDescription(n.s) end)) end
        return clip(t, MAX_DESC)
    end
    if n.e or n.ne or n.s then
        d.d = textAt(math.max(1, n.rk))
        if n.rk > 0 and n.rk < n.max then d.dn = textAt(n.rk + 1) end
        if not d.d or (n.rk > 0 and n.rk < n.max and not d.dn) then waitForText(n) end
    end
    local school = n.g and last.groups[n.g] and last.groups[n.g].n
    local req = requirements(last.cfg, n, school)
    d.req = #req > 0 and req or nil
    -- the talents whose arrows lead here, and whether each is met (the window's arrows; the words are the room's)
    for _, other in ipairs(last.list) do
        for k, to in ipairs(other.to or {}) do
            if to == n.id then
                d.from = d.from or {}
                d.from[#d.from + 1] = { id = other.id, n = other.n, met = other.lit and other.lit[k] or nil }
            end
        end
    end
    return d
end

-- ---------------------------------------------------------------- emission

local lastKey, lastSelKey = nil, nil
local function emitTree(force)
    local doc = WC.collectTalents()
    local key = WC.encode(doc)
    if key == lastKey and not force then return false end
    lastKey = key
    local fbOut = { type = "talents", v = TV, t = doc }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { t = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
    return true
end
function emitDetail(force)          -- the local declared above (waitForText's)
    local d = collectDetail()
    local key = WC.encode(d)
    if key == lastSelKey and not force then return false end
    lastSelKey = key
    -- `sch` = the school the addon counts touch picks in: the app holds Add / Remove until this echoes its pick (pad owner's note)
    local fbOut = { type = "talentsel", v = TV, sch = school, sel = d }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { sel = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
    return true
end

-- trait events come in bursts (one purchase changes several nodes), so coalesce
local queued = false
local function soon()
    if queued then return end
    queued = true
    C_Timer.After(0.3, function()
        queued = false
        local a = emitTree(false)
        local b = emitDetail(false)
        if a or b then WC.push() end
    end)
end

local function ack(op, ok, why, id)
    WC.send(WC.encode({ type = "talentsack", v = TV, op = op, ok = ok and true or false, why = why, id = id }))
    WC.push()
end

-- ---------------------------------------------------------------- the actions (called by the room's controller half and its pad row)

-- The checks every change makes first. The answer names why a change was refused.
local function canChange()
    if inCombat() then
        if type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end    -- capture v8: Home's red pulse
        return nil, "combat"
    end
    if last and last.use == false then return nil, "not yet" end      -- the game's talent button is still disabled
    local cfg = current()
    if not cfg then return nil, "no config" end
    local okE, canEdit = CALL(function() return C_Traits.CanEditConfig(cfg) end)
    if okE and WC.isPlain(canEdit) and canEdit == false then return nil, "locked" end
    return cfg
end

WC.talents = {
    version = 1,
    -- the room is open / closed: while open, the heartbeat re-sends the tree (a new app start sees it at once)
    setOpen = function(on) open = on and true or false; if open then emitTree(true); emitDetail(true); WC.push() end end,
    isOpen = function() return open end,
    selected = function() return sel end,
    -- read-only views for the room's controller half (TalentsCtl.lua)
    nodes = function() if not last then WC.collectTalents() end return last and last.list or {} end,
    school = function() return school end,
    -- (review of issue 743, 2026-12-22: a spec the game keeps no tree for yet has no schools; #nil threw, so the D-pad was dead on its page)
    schools = function() return last and #(last.groups or {}) or 0 end,
    staged = function() return last and last.staged == true or false end,
    -- t11: the chosen talent, when it is one of the school ON SCREEN (nil otherwise). A school tab keeps the talent chosen before (the way
    -- back finds it again), and Add Point / Remove acted on it unseen.
    onScreen = function()
        local n = last and sel and last.byID[sel]
        if n and n.g and n.g ~= school then return nil end
        return sel
    end,
    -- (t11) the chosen talent holds a point not applied yet, asked of the game now: Remove would take it
    removable = function()
        local cfg = WC.talents.onScreen() and current()
        return cfg ~= nil and WC.traitPointPending(cfg, sel)
    end,
    busy = function() return WC.talents.pending ~= nil end,
    -- the game's talent button is disabled (no talent point earned yet): the page is greyed, nothing on it answers
    locked = function() if not last then WC.collectTalents() end; return last ~= nil and last.use == false end,
    -- select a talent (no game action): its detail is sent
    select = function(nodeID)
        if type(nodeID) ~= "number" then return false, "bad id" end
        if not (last and last.byID[nodeID]) then WC.collectTalents() end
        if not (last and last.byID[nodeID]) then return false, "unknown" end
        local g = last.byID[nodeID].g or school
        local again = sel == nodeID or school ~= g    -- t11: nothing new in its words, but the app waits for the echo (or the school moved)
        sel, school = nodeID, g
        if emitDetail(again) then WC.push() end
        return true
    end,
    -- the school on screen (1-based): touch picks count in it
    showSchool = function(index)
        if type(index) ~= "number" or index < 1 or index > 3 then return false, "bad school" end
        school = index
        emitDetail(true)
        WC.push()
        return true
    end,
    -- a touch pick: the talent at a cell (column + 4 x row) of the school on screen. No game action.
    pick = function(cell)
        if type(cell) ~= "number" or cell < 0 or cell > 35 then ack("pick", false, "bad cell") return false end
        if not last then WC.collectTalents() end
        local c, r = cell % 4, math.floor(cell / 4)
        for _, n in ipairs(last and last.list or {}) do
            if n.g == school and n.c == c and n.r == r then return WC.talents.select(n.id) end
        end
        ack("pick", false, "empty")
        return false
    end,
    -- ONE point onto the selected talent, staged (the game's Add Point)
    add = function()
        local cfg, why = canChange()
        if not cfg then ack("add", false, why, sel) return false, why end
        if not WC.talents.onScreen() then ack("add", false, "none", nil) return false, "none" end
        local n = last and last.byID[sel]
        local okC, can = CALL(function() return C_Traits.CanPurchaseRank(cfg, sel, n and n.e) end)
        if okC and WC.isPlain(can) and can == false then ack("add", false, "cannot", sel) return false, "cannot" end
        local ok, done = CALL(function() return C_Traits.PurchaseRank(cfg, sel) end)
        local good = ok and done == true
        ack("add", good, not good and "refused" or nil, sel)
        soon()
        return good
    end,
    -- ONE point NOT APPLIED YET off the selected talent (t11; an applied one only comes out at a class trainer: refused "applied")
    remove = function()
        local cfg, why = canChange()
        if not cfg then ack("remove", false, why, sel) return false, why end
        if not WC.talents.onScreen() then ack("remove", false, "none", nil) return false, "none" end
        if not WC.traitPointPending(cfg, sel) then ack("remove", false, "applied", sel) return false, "applied" end
        local info = TT(function() return C_Traits.GetNodeInfo(cfg, sel) end)
        if not info or TB(function() return info.canRefundRank end) ~= true then ack("remove", false, "cannot", sel) return false, "cannot" end
        local ok, done = CALL(function() return C_Traits.RefundRank(cfg, sel) end)
        local good = ok and done == true
        ack("remove", good, not good and "refused" or nil, sel)
        soon()
        return good
    end,
    -- throw every change not applied yet away (the game's Undo); refused "nothing" while there is none
    undo = function()
        local cfg, why = canChange()
        if not cfg then ack("undo", false, why) return false, why end
        if TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end) ~= true then ack("undo", false, "nothing") return false, "nothing" end
        local ok, done = CALL(function() return C_Traits.RollbackConfig(cfg) end)
        local good = ok and done == true
        ack("undo", good, not good and "refused" or nil)
        soon()
        return good
    end,
    -- SPEC SWITCH (issue 694, a player: "cant ... change talent spec"): make spec group [g] the active one, the game's own
    -- "Activate Primary / Secondary Spec" (its cast runs in the game). Out of a fight only, only with two groups learned, never the
    -- active one, and never over staged changes (they would be lost: Apply or Undo first). ONE game call per press.
    spec = function(g)
        if inCombat() then
            if type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
            ack("spec", false, "combat", g) return false, "combat"
        end
        local n = TN(function() return GetNumSpecGroups() end) or 1
        if type(g) ~= "number" or g < 1 or g > n then ack("spec", false, "not learned", g) return false, "not learned" end
        local cfg = current()
        -- the active group read on its own (current() answers nothing at all when the group has no config yet)
        local active = TN(function() return C_SpecializationInfo.GetActiveSpecGroup() end)
            or TN(function() return GetActiveTalentGroup() end)
        if active == g then ack("spec", false, "already", g) return false, "already" end
        if cfg and TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end) == true then
            ack("spec", false, "staged", g) return false, "staged"
        end
        local ok = false
        local SI = _G.C_SpecializationInfo
        if type(SI) == "table" and type(SI.SetActiveSpecGroup) == "function" then
            ok = CALL(function() return SI.SetActiveSpecGroup(g) end)
        elseif type(_G.SetActiveTalentGroup) == "function" then
            ok = CALL(function() return _G.SetActiveTalentGroup(g) end)
        end
        ack("spec", ok and true or false, not ok and "refused" or nil, g)
        soon()
        return ok and true or false
    end,
    -- make the staged changes the character's (the game's Apply). The room asks first, naming the changes; this is called after the yes.
    -- The request is answered at once ("apply"), the game's verdict later ("applied": TRAIT_CONFIG_UPDATED or CONFIG_COMMIT_FAILED).
    apply = function()
        local cfg, why = canChange()
        if not cfg then ack("apply", false, why) return false, why end
        if TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end) ~= true then ack("apply", false, "nothing") return false, "nothing" end
        local ok, done = CALL(function() return C_Traits.CommitConfig(cfg) end)
        local good = ok and done == true
        ack("apply", good, not good and "refused" or nil)
        if good then WC.talents.pending = cfg end
        soon()
        return good
    end,
}

-- ---------------------------------------------------------------- the pad rows (touch)
-- Pad owner's YES (quests, AGENT_LOG 9f7202e): two rows of FIXED columns.
--   `talents`  (namespace "talent"):     0 open, 1 close, 2 Add Point, 3 Remove Point, 4 Undo, 5 Apply (sent only after the room's own
--                                         confirmation), 6-8 show school 1 / 2 / 3, 9 was Reset (gone with t11: refused "unknown
--                                         column", not to be used again),
--                                         10 close the controller's box (a touch on its Cancel; no game action),
--                                         11 / 12 the Primary / Secondary tab (t10), while the Talents page is the one open
--   `talentn`  (namespace "talentcell"): 0-35 pick the talent at cell (column + 4 x row) of the school on screen: a no-action pick tap
-- The namespaces are never keyed (no slotFor): the handler reads the column. A row the pad had no room for is reported in `rows`.
local OPS = {
    -- open / close go through the Spells room's pages (Book.lua): opening takes the controller by touch as the Spellbook's own column 0 does
    [0] = function()
        if type(WC.spellsRoom) == "table" then WC.spellsRoom.open("talents") else WC.talents.setOpen(true) end
    end,
    [1] = function()
        if type(WC.spellsRoom) == "table" and WC.spellsRoom.page() == "talents" then WC.spellsRoom.close()
        else WC.talents.setOpen(false) end
    end,
    [2] = function() WC.talents.add() end,
    [3] = function() WC.talents.remove() end,
    [4] = function() WC.talents.undo() end,
    [5] = function() WC.talents.apply() end,
    [6] = function() WC.talents.showSchool(1) end,
    [7] = function() WC.talents.showSchool(2) end,
    [8] = function() WC.talents.showSchool(3) end,
    -- (9 was Reset: an older app's finger on it is answered "unknown column" and nothing happens)
    -- a touch on Cancel in a box the controller opened (no game action)
    [10] = function() if type(WC.talentsCtl) == "table" then WC.talentsCtl.closeBox() end end,
}
-- t9: the Spells room shows its Legacy page (Book.lua `pg` "legacy"): the two rows below are the Legacy room's then
local function legacyPage()
    return type(WC.legacy) == "table" and type(WC.spellsRoom) == "table" and type(WC.spellsRoom.page) == "function" and WC.spellsRoom.page() == "legacy"
end
if type(WC.pad) == "table" and type(WC.pad.op) == "function" then
    local okA, rowA = pcall(WC.pad.op, "talents", "talent", function(_, col)
        -- t9 (feat/legacy-room): while the Spells room shows its LEGACY page, columns 2-13 are the Legacy room's (the pad is full: the
        -- page shares this row; WC.legacy.op, the Legacy block below). Columns 0 (open Talents) and 1 (close) stay as they are.
        if type(col) == "number" and col >= 2 and col <= 13 and legacyPage() then WC.legacy.op(col) return end
        local fn = type(col) == "number" and OPS[col]
        if fn then fn() return end
        -- t10 (2026-12-21, issue 743: the Primary / Secondary tabs did not answer a finger): on the Talents page columns 11 / 12 are those two
        -- tabs, the very call A on them makes (TalentsCtl). Anywhere else they stay the Controller tab's first two codes: Book.lua closes
        -- that tab before this page opens, so a late tap of its never switches a spec
        -- (review of test 1690, 2026-12-22: and never while the app puts the In combat spells back - CombatKeep: columns 11 / 12 say "layer 1 / 2"
        -- then, also with this page open; the spec was switched with no press at all, and those layers' spells were not put back)
        local spec = (col == 11 or col == 12) and col - 10 or nil
        local ptc = WC.padTabCtl
        if spec and type(ptc) == "table" and type(ptc.keepOn) == "function" and ptc.keepOn() then spec = nil end
        if spec and type(WC.spellsRoom) == "table" and WC.spellsRoom.page() == "talents" then WC.talents.spec(spec) return end
        -- columns 11-39: the Spellbook's Controller tab (the pad owner's YES 2026-09-30: one owner sharing its own row)
        if type(col) == "number" and col >= 11 and col <= 39 and type(WC.padTabTouch) == "function" then
            local ok, done = pcall(WC.padTabTouch, col - 11)
            if ok and done then return end
        end
        -- (t10: neither page is open - a fight or another room keeps the controller - and a finger on the tab still hears that nothing came of it)
        if spec then ack("spec", false, inCombat() and "combat" or "page", spec) return end
        ack("pad", false, "unknown column")
    end)
    local okB, rowB = pcall(WC.pad.op, "talentn", "talentcell", function(_, col)
        -- t9: on the Legacy page columns 0-35 are the Legacy room's no-action picks (0-15 a tree's cell, 16-35 a challenge category row)
        if type(col) == "number" and col >= 0 and col <= 35 and legacyPage() then WC.legacy.cell(col) return end
        -- columns 36 / 37: the Spellbook's Controller tab learns the app's button layout (plain / Nintendo), a no-action pick; my own row
        if (col == 36 or col == 37) and type(WC.padTabCtl) == "table" and type(WC.padTabCtl.setLayout) == "function" then
            pcall(WC.padTabCtl.setLayout, col == 37)
            return
        end
        -- column 38: the Controller tab's next command code counts from command 12 (a no-action pick before ONE action, the same touch)
        if col == 38 and type(WC.padTabCtl) == "table" and type(WC.padTabCtl.commandsFrom12) == "function" then
            pcall(WC.padTabCtl.commandsFrom12)
            return
        end
        -- column 39: the Controller tab's next spell / clear is for the COMBAT layer (a no-action pick before ONE action, the same touch)
        if col == 39 and type(WC.padTabCtl) == "table" and type(WC.padTabCtl.combatLayer) == "function" then
            pcall(WC.padTabCtl.combatLayer)
            return
        end
        WC.talents.pick(col)
    end)
    ROWS.talents = okA and type(rowA) == "number" or false
    ROWS.talentn = okB and type(rowB) == "number" or false
end

-- ---------------------------------------------------------------- events

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, event, a1)
    if event == "CONFIG_COMMIT_FAILED" then
        if WC.talents.pending then WC.talents.pending = nil; ack("applied", false, "failed") end
    elseif event == "TRAIT_CONFIG_UPDATED" then
        local cfg = WC.isPlain(a1) and type(a1) == "number" and a1 or nil
        if WC.talents.pending and (cfg == nil or cfg == WC.talents.pending) then WC.talents.pending = nil; ack("applied", true) end
    elseif event == "UNIT_PET" and a1 ~= "player" then
        return
    elseif event == "SPELL_DATA_LOAD_RESULT" then
        -- only the selected talent's own spell is worth a new detail (every spell anything loads fires this)
        local n = last and sel and last.byID[sel]
        if not (n and n.s and WC.isPlain(a1) and a1 == n.s) then return end
        if emitDetail(false) then WC.push() end
        return
    end
    soon()
end)

local WANT = {
    "PLAYER_ENTERING_WORLD", "PLAYER_LEVEL_UP", "SPELLS_CHANGED",
    "TRAIT_CONFIG_UPDATED", "TRAIT_CONFIG_LIST_UPDATED", "TRAIT_NODE_CHANGED", "TRAIT_NODE_CHANGED_PARTIAL",
    "TRAIT_TREE_CURRENCY_INFO_UPDATED", "CONFIG_COMMIT_FAILED", "TRAIT_COND_INFO_CHANGED",
    "ACTIVE_PLAYER_SPECIALIZATION_CHANGED", "PLAYER_TALENT_UPDATE", "UNIT_PET",
    "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "SPELL_DATA_LOAD_RESULT",
}
local missing = {}
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", talents = TV, missingEvents = missing })) end)
end

-- RIDE THE CORE HEARTBEAT only while the room is open: the tree is a few kilobytes and the log's buffer is shared
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "talents", function(reason)
        if RIDE[reason] and (open or reason == "login" or reason == "manual") then emitTree(true); emitDetail(true) end
    end)
end

-- ================================================================ THE LEGACY ROOM'S DATA AND ACTIONS (t9, feat/legacy-room, Set 498)
-- The user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the picks: Legacy = "Own room" (Trees / Challenges /
-- Rewards), opened from the pause wheel's Legacy slice (greyed with the game's line until Legacy is unlocked) and a door in the Talents
-- room; "All 3 pages, in steps". Plan: C:/dsf-work/support/COLLECTIONS_LEGACY_PLAN.md.
--
-- WHAT THE GAME DOES (this client's Blizzard_LegacySystem, read offline, never copied):
--   * unlocked when C_MajorFactions.GetCurrentRenownLevel(LEGACY_REWARD_TRACK_FACTION_ID) > 0 (the micro button's rule); until then the
--     button says LEGACY_MICRO_BUTTON_LOCKED_TOOLTIP. The renown level IS the Legacy Points earned.
--   * TREES: LegacyTreeData's three trees (Professions, Adventure, Progression), each config by C_Traits.GetConfigIDByTreeID (the device
--     showed ONE config for all three: one pool, trait currency LEGACY_POINTS_TRAIT_CURRENCY_ID). Add = C_Traits.PurchaseRank (a choice
--     node: SetSelection), Remove = RefundRank, Undo = RollbackConfig, Apply = CommitConfig. All STAGED until Apply, as the class talents.
--     No Reset, and Remove takes only a point not applied yet (l3; the user, 2026-12-24: applied Legacy points come out "only at a trainer").
--   * CHALLENGES: GetCategoryList() / GetCategoryInfo / GetCategoryNumAchievements / GetAchievementInfo(category, index) (wasEarnedByMe:
--     earned by another character counts as not done here); one Legacy Point each; the bar = renown of
--     C_Traits.GetMaxAvailableTraitCurrency(currency, false). The player's class category opens first (LEGACY_DEFAULT_CATEGORY_<CLASS>).
--   * REWARDS: C_MajorFactions.GetRenownLevels / GetRenownRewardsForLevel of the faction (a static track of four cards).
-- Nothing here opens, shows or hides a game window or runs the game's UI code; no CVar, binding or macro; no search string is set (the
-- game's SetAchievementSearchString is shared state: the room lists every challenge, the game's default filters). Each action is ONE C_Traits
-- call for ONE press (the app's touch, or the controller through Book.lua's Legacy page), refused while the game says the config cannot be
-- edited. IN A FIGHT (l2, the user's pick 2026-12-08: "Allow staging, block Apply"): staging and unstaging (Remove of a point not yet
-- applied, Undo of the staged changes) stay allowed; Apply refuses with the combat answer. No character or account name is ever read or sent (GetAchievementInfo's earnedBy is not kept).
--
-- THE FIRST-RUN PROBE (TEST BUILDS ONLY): the app's test build sends op 14 once a run, the first time the room opens; a release app never
-- does. From then until a /reload, read-only "wcprobe" lines ("WCPROBE LEGACY ...") say what the device must confirm: each tree's config id
-- and its plain fields (per character or per account: the same id on two characters = per account), the pool, CanEditConfig, and every
-- action's answer (accepted or refused from add-on code), the commit events and any ADDON_ACTION_BLOCKED / FORBIDDEN. It calls nothing.
local function legacyMain()
    local LV = "l3"                 -- bump on every change of this block; l3 no Reset, Remove takes only a point not applied yet; l2 fights: staging allowed, Apply refused
    local function K(name, fallback) return TN(function() return Constants.LegacyConsts[name] end) or fallback end
    local FACTION = K("LEGACY_REWARD_TRACK_FACTION_ID", 2802)
    local CURRENCY = K("LEGACY_POINTS_TRAIT_CURRENCY_ID", 4225)
    local TREES = {
        { id = K("LEGACY_TREE_PROFESSIONS_ID", 1187), key = "LEGACY_TREE_PROFESSIONS" },
        { id = K("LEGACY_TREE_ADVENTURE_ID", 1188), key = "LEGACY_TREE_ADVENTURE" },
        { id = K("LEGACY_TREE_PROGRESSION_ID", 1189), key = "LEGACY_TREE_PROGRESSION" },
    }
    local MAX_CATS, MAX_ACH, MAX_REWARDS = 40, 40, 8
    local CELLS, CAT_ROW0, CAT_ROWS = 16, 16, 20          -- talentn on the Legacy page: 0-15 a tree's cell, 16-35 a category row

    local st = { open = false, sec = 1, tree = 1, sel = nil, cat = nil, top = nil, pending = nil, catDefault = false,
                 probe = false, pn = 0, last = nil, rows = {} }

    -- ------------------------------------------------------------ the probe (test builds only, read-only)
    local function say(w)
        if not st.probe then return end
        st.pn = st.pn + 1
        pcall(function() WC.send(WC.encode({ type = "wcprobe", w = "WCPROBE LEGACY " .. w, n = st.pn, t = GetTime() })); WC.push() end)
    end
    local function plainFields(t)
        local ks, out = {}, {}
        if type(t) ~= "table" then return "" end
        for k in pairs(t) do if type(k) == "string" then ks[#ks + 1] = k end end
        table.sort(ks)
        for _, k in ipairs(ks) do
            local v = T(function() return t[k] end)
            if type(v) == "number" or type(v) == "boolean" then out[#out + 1] = k .. "=" .. tostring(v)
            elseif type(v) == "table" then out[#out + 1] = k .. "=#" .. #ids(v) end
        end
        return table.concat(out, " ")
    end

    -- ------------------------------------------------------------ reads
    local function unlocked()
        local lvl = TN(function() return C_MajorFactions.GetCurrentRenownLevel(FACTION) end)
        return (lvl or 0) > 0, lvl or 0
    end
    local function lockLine() return TS(function() return LEGACY_MICRO_BUTTON_LOCKED_TOOLTIP end) end
    local function cfgOf(i) local t = TREES[i]; return t and TN(function() return C_Traits.GetConfigIDByTreeID(t.id) end) end

    local function readTree(i, doc, byID, list)
        local t = TREES[i]
        local cfg = cfgOf(i)
        local out = { id = t.id, n = TS(function() return _G[t.key] end) }
        if not cfg then return out end
        local cur = TT(function() return C_Traits.GetTreeCurrencyInfo(cfg, t.id, false) end)
        local c1 = cur and TT(function() return cur[1] end)
        local qty
        if c1 then
            local id = TN(function() return c1.traitCurrencyID end) or CURRENCY
            qty = { [id] = TN(function() return c1.quantity end) or 0 }
            out.spent = TN(function() return c1.spentInTree end) or TN(function() return c1.spent end)
            if not doc.pool then
                doc.pool = { have = TN(function() return c1.quantity end), max = TN(function() return c1.maxQuantity end),
                             spent = TN(function() return c1.spent end) }
            end
        end
        local okS, bought, refunded = CALL(function() return C_Traits.GetStagedChanges(cfg) end)
        local plus, minus = {}, {}
        if okS then
            for _, id in ipairs(ids(bought)) do plus[id] = true end
            for _, id in ipairs(ids(refunded)) do minus[id] = true end
        end
        local mine = {}
        for _, nodeID in ipairs(ids(TT(function() return C_Traits.GetTreeNodes(t.id) end))) do
            local n = readNode(cfg, nodeID, qty)
            if n then
                n.t = i
                if plus[nodeID] then n.pend = "+" elseif minus[nodeID] then n.pend = "-" end
                local info = TT(function() return C_Traits.GetNodeInfo(cfg, nodeID) end)
                local ty = info and TN(function() return info.type end)
                local SEL = TN(function() return Enum.TraitNodeType.Selection end) or 2
                if ty == SEL then n.sl = true; n.entries = ids(TT(function() return info.entryIDs end)) end
                mine[#mine + 1] = n
            end
        end
        place(mine, {})
        for _, n in ipairs(mine) do
            list[#list + 1] = n
            byID[n.id] = n
            if not out.i and n.r == 0 then out.i = n.i end
        end
        if not out.i and mine[1] then out.i = mine[1].i end
        out.cfg = cfg
        return out
    end

    -- the category rows on show: every top category with challenges (or a child with some), the open top's children under it
    local function readCats()
        local all, byId, tops = {}, {}, {}
        local list = TT(function() return GetCategoryList() end)
        for _, id in ipairs(ids(list)) do
            if #all >= 200 then break end
            local ok, name, parent = CALL(function() return GetCategoryInfo(id) end)
            local okN, na, nc = CALL(function() return GetCategoryNumAchievements(id) end)
            local e = { id = id, n = ok and WC.isPlain(name) and type(name) == "string" and name or nil,
                        p = ok and WC.isPlain(parent) and type(parent) == "number" and parent or -1,
                        na = okN and WC.isPlain(na) and type(na) == "number" and na or 0,
                        nc = okN and WC.isPlain(nc) and type(nc) == "number" and nc or 0 }
            all[#all + 1] = e
            byId[id] = e
        end
        -- a category shows when it or a child has challenges (the game's HasChallenges walk, both filters on)
        local shown = {}
        for _, e in ipairs(all) do
            if e.na > 0 then
                local cur, guard = e, 0
                while cur and not shown[cur.id] and guard < 8 do
                    shown[cur.id] = true
                    guard = guard + 1
                    cur = cur.p ~= -1 and byId[cur.p] or nil
                end
            end
        end
        local kids = {}
        for _, e in ipairs(all) do
            if shown[e.id] then
                if e.p == -1 or not byId[e.p] then tops[#tops + 1] = e
                else kids[e.p] = kids[e.p] or {}; table.insert(kids[e.p], e) end
            end
        end
        -- the class's own category first (the game's default), once a session
        if not st.catDefault then
            st.catDefault = true
            local okC, _, token = CALL(function() return UnitClass("player") end)
            local def = okC and WC.isPlain(token) and type(token) == "string" and K("LEGACY_DEFAULT_CATEGORY_" .. token, nil) or nil
            if def and byId[def] then st.cat = def; st.top = byId[def].p ~= -1 and byId[def].p or def end
        end
        local rows = {}
        for _, e in ipairs(tops) do
            if #rows >= MAX_CATS then break end
            local k = kids[e.id]
            rows[#rows + 1] = { id = e.id, n = e.n, d = 0, na = e.na, nc = e.nc, kids = k and #k or nil, open = (k and st.top == e.id) or nil }
            if k and st.top == e.id then
                for _, c in ipairs(k) do
                    if #rows >= MAX_CATS then break end
                    rows[#rows + 1] = { id = c.id, n = c.n, d = 1, na = c.na, nc = c.nc }
                end
            end
        end
        if st.cat and not byId[st.cat] then st.cat = nil end
        st.rows = rows
        return rows
    end

    local function progressOf(achID)
        local okN, num = CALL(function() return GetAchievementNumCriteria(achID) end)
        num = okN and WC.isPlain(num) and type(num) == "number" and num or 0
        if num <= 0 then return nil end
        if num == 1 then
            local ok, _, _, done, q, req = CALL(function() return GetAchievementCriteriaInfo(achID, 1) end)
            if ok and WC.isPlain(q) and WC.isPlain(req) and type(q) == "number" and type(req) == "number" and req > 1 then
                return { q = math.min(q, req), r = req }
            end
            return nil
        end
        local got = 0
        for i = 1, math.min(num, 40) do
            local ok, _, _, done = CALL(function() return GetAchievementCriteriaInfo(achID, i) end)
            if ok and WC.isPlain(done) and done == true then got = got + 1 end
        end
        return { q = got, r = num }
    end

    local function readAch(cat)
        local out = {}
        if not cat then return out end
        local okN, na = CALL(function() return GetCategoryNumAchievements(cat) end)
        na = okN and WC.isPlain(na) and type(na) == "number" and na or 0
        for i = 1, math.min(na, MAX_ACH) do
            local ok, id, name, _, _, _, _, _, desc, _, icon, _, _, mine = CALL(function() return GetAchievementInfo(cat, i) end)
            if ok and WC.isPlain(id) and type(id) == "number" then
                local a = { id = id, n = WC.isPlain(name) and type(name) == "string" and name or nil,
                            d = WC.isPlain(desc) and type(desc) == "string" and clip(desc, 300) or nil,
                            i = WC.isPlain(icon) and type(icon) == "number" and icon or nil,
                            done = (WC.isPlain(mine) and mine == true) or nil }
                if not a.done then a.pr = progressOf(id) end
                out[#out + 1] = a
            end
        end
        return out
    end

    local function readRewards()
        local out = {}
        local levels = TT(function() return C_MajorFactions.GetRenownLevels(FACTION) end)
        for i = 1, MAX_REWARDS do
            local lv = levels and TT(function() return levels[i] end)
            if not lv then break end
            local level = TN(function() return lv.level end)
            if level then
                local r = { lv = level }
                local rw = TT(function() return C_MajorFactions.GetRenownRewardsForLevel(FACTION, level) end)
                local one = rw and TT(function() return rw[1] end)
                if one then
                    r.n = TS(function() return one.name end)
                    r.i = TN(function() return one.icon end)
                    r.d = clip(TS(function() return one.description end), 300)
                    r.td = clip(TS(function() return one.toastDescription end), 300)
                end
                out[#out + 1] = r
            end
        end
        return out
    end

    local function collect()
        local u, renown = unlocked()
        local doc = { u = u, combat = yes(inCombat()), sec = st.sec, tree = st.tree, renown = renown, sel = st.sel }
        if not u then doc.lockw = lockLine() end
        local byID, list, trees = {}, {}, {}
        for i = 1, #TREES do trees[i] = readTree(i, doc, byID, list) end
        local cfg = trees[1] and trees[1].cfg
        doc.cfg = cfg
        doc.cap = TN(function() return C_Traits.GetMaxAvailableTraitCurrency(CURRENCY, false) end)
        if cfg then
            local okE, canEdit, why = CALL(function() return C_Traits.CanEditConfig(cfg) end)
            if okE and WC.isPlain(canEdit) and type(canEdit) == "boolean" then
                doc.edit = canEdit
                if not canEdit and WC.isPlain(why) and type(why) == "string" and why ~= "" then doc.why = why end
            end
            doc.staged = yes(TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end))
        end
        doc.trees = {}
        for i, t in ipairs(trees) do doc.trees[i] = { id = t.id, n = t.n, i = t.i, spent = t.spent } end
        doc.nodes = {}
        for _, n in ipairs(list) do
            doc.nodes[#doc.nodes + 1] = { t = n.t, id = n.id, c = n.c, r = n.r, rk = n.rk, a = n.a, p = n.p, max = n.max, st = n.st,
                cp = n.cp, cr = n.cr, n = n.n, i = n.i, to = n.to, lit = n.lit, pend = n.pend, sl = n.sl }
        end
        if st.sec == 2 then
            doc.cats = readCats()
            doc.cat = st.cat
            doc.ach = readAch(st.cat)
        end
        if st.sec == 3 then doc.rw = readRewards() end
        st.last = { cfg = cfg, byID = byID, list = list, trees = trees, staged = doc.staged, use = u }
        if st.sel and not byID[st.sel] then st.sel = nil end
        return doc
    end

    -- the selected talent's words (the game's own text, the Talents room's rules)
    local function detail()
        local L = st.last
        local n = L and st.sel and L.byID[st.sel]
        if not n then return { none = true } end
        local d = { id = n.id, n = n.n, i = n.i, rk = n.rk, max = n.max, t = n.t }
        local function said(s) return type(s) == "string" and s ~= "" and s or nil end
        local function textAt(rank)
            local t = n.e and said(TS(function() return C_Traits.GetTraitDescription(n.e, rank) end))
            if not t and n.ne then t = said(TS(function() return C_Traits.GetTraitDescription(n.ne, rank) end)) end
            if not t and n.s then t = said(TS(function() return C_Spell.GetSpellDescription(n.s) end)) end
            return clip(t, MAX_DESC)
        end
        d.d = textAt(math.max(1, n.rk))
        if n.rk > 0 and n.rk < n.max then d.dn = textAt(n.rk + 1) end
        if not d.d and n.s then pcall(function() C_Spell.RequestLoadSpellData(n.s) end) end
        local tree = L.trees[n.t]
        local req = requirements(L.cfg, n, tree and tree.n)
        d.req = #req > 0 and req or nil
        return d
    end

    local lastKey, lastSelKey = nil, nil
    local function emit(force)
        local doc = collect()
        local key = WC.encode(doc)
        if key == lastKey and not force then return false end
        lastKey = key
        WC.send(WC.encode({ type = "legacy", v = LV, l = doc }))
        return true
    end
    local function emitSel(force)
        local d = detail()
        local key = WC.encode(d)
        if key == lastSelKey and not force then return false end
        lastSelKey = key
        WC.send(WC.encode({ type = "legacysel", v = LV, sel = d }))
        return true
    end
    local queued = false
    local function soon()
        if queued then return end
        queued = true
        C_Timer.After(0.3, function()
            queued = false
            local a = emit(false)
            local b = emitSel(false)
            if a or b then WC.push() end
        end)
    end
    local function now() local a = emit(false); local b = emitSel(false); if a or b then WC.push() end end

    local function ack(op, ok, why, id)
        WC.send(WC.encode({ type = "legacyack", v = LV, op = op, ok = ok and true or false, why = why, id = id }))
        WC.push()
    end

    -- ------------------------------------------------------------ the actions (each ONE C_Traits call)
    local function refuseFight()
        if type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
        return nil, "combat"
    end
    -- [fightOk]: the action only stages (the user's pick "Allow staging, block Apply"); else a fight refuses it
    local function canChange(fightOk)
        if not fightOk and inCombat() then return refuseFight() end
        if not unlocked() then return nil, "not yet" end
        local cfg = cfgOf(1)
        if not cfg then return nil, "no config" end
        local okE, canEdit = CALL(function() return C_Traits.CanEditConfig(cfg) end)
        if okE and WC.isPlain(canEdit) and canEdit == false then return nil, "locked" end
        return cfg
    end
    local function node() if not st.last then collect() end; return st.last and st.sel and st.last.byID[st.sel] end
    -- the one call, its answer said to the probe (test builds) whatever it was
    local function one(op, fn)
        local ok, ret = pcall(fn)                     -- pcall, not CALL: a refusal's words reach the probe
        local plain = WC.isPlain(ret)
        local good = ok and plain and ret == true
        say("act " .. op .. " ok=" .. tostring(ok) .. (ok and (" ret=" .. tostring(plain and ret or "?")) or (" err=" .. tostring(plain and clip(tostring(ret), 120) or "?"))))
        return good
    end

    local A = {}
    function A.add()
        local cfg, why = canChange(true)
        if not cfg then ack("add", false, why, st.sel) return false, why end
        local n = node()
        if not n then ack("add", false, "none") return false, "none" end
        if not n.cp then ack("add", false, "cannot", n.id) return false, "cannot" end
        local good
        if n.sl and (n.rk or 0) == 0 then
            -- a choice node: the first entry the game says is available (the room has no flyout; one entry shows per class)
            local pick
            for _, e in ipairs(n.entries or {}) do
                local ei = TT(function() return C_Traits.GetEntryInfo(cfg, e) end)
                if ei and TB(function() return ei.isAvailable end) ~= false then pick = e break end
            end
            if not pick then ack("add", false, "cannot", n.id) return false, "cannot" end
            good = one("select", function() return C_Traits.SetSelection(cfg, n.id, pick) end)
        else
            good = one("add", function() return C_Traits.PurchaseRank(cfg, n.id) end)
        end
        ack("add", good, not good and "refused" or nil, n.id)
        soon()
        return good
    end
    function A.remove()
        local cfg, why = canChange(true)
        if not cfg then ack("remove", false, why, st.sel) return false, why end
        local n = node()
        if not n then ack("remove", false, "none") return false, "none" end
        -- l3: only a point NOT APPLIED YET comes back, in a fight too (WC.traitPointPending asks the game now, never the last document)
        if not WC.traitPointPending(cfg, n.id) then ack("remove", false, "applied", n.id) return false, "applied" end
        local info = TT(function() return C_Traits.GetNodeInfo(cfg, n.id) end)
        if not info or TB(function() return info.canRefundRank end) ~= true then ack("remove", false, "cannot", n.id) return false, "cannot" end
        local good
        if n.sl then good = one("unselect", function() return C_Traits.SetSelection(cfg, n.id, nil) end)
        else good = one("remove", function() return C_Traits.RefundRank(cfg, n.id) end) end
        ack("remove", good, not good and "refused" or nil, n.id)
        soon()
        return good
    end
    function A.undo()
        local cfg, why = canChange(true)
        if not cfg then ack("undo", false, why) return false, why end
        if TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end) ~= true then ack("undo", false, "nothing") return false, "nothing" end
        local good = one("undo", function() return C_Traits.RollbackConfig(cfg) end)
        ack("undo", good, not good and "refused" or nil)
        soon()
        return good
    end
    function A.apply()
        local cfg, why = canChange()
        if not cfg then ack("apply", false, why) return false, why end
        if TB(function() return C_Traits.ConfigHasStagedChanges(cfg) end) ~= true then ack("apply", false, "nothing") return false, "nothing" end
        local good = one("apply", function() return C_Traits.CommitConfig(cfg) end)
        ack("apply", good, not good and "refused" or nil)
        if good then st.pending = cfg end
        soon()
        return good
    end

    -- ------------------------------------------------------------ the room's own picks (no game action)
    local function showTree(i)
        if type(i) ~= "number" or i < 1 or i > #TREES then return false end
        st.tree = i
        if st.last then
            local n = st.sel and st.last.byID[st.sel]
            if not (n and n.t == i) then st.sel = nil end
        end
        now()
        return true
    end
    local function showSection(k)
        if type(k) ~= "number" or k < 1 or k > 3 then return false end
        st.sec = k
        emit(true); emitSel(true); WC.push()
        return true
    end
    local function pickNode(id)
        if not st.last then collect() end
        local n = st.last and st.last.byID[id]
        if not n then return false end
        local same = st.sel == id
        st.sel, st.tree = id, n.t
        now()
        if same then emitSel(true); WC.push() end       -- l3: chosen already: said again, the app waits for the echo of its finger
        return true
    end
    -- a cell (column + 4 x row) of the tree on show
    local function pickCell(cell)
        if not st.last then collect() end
        local c, r = cell % 4, math.floor(cell / 4)
        for _, n in ipairs(st.last and st.last.list or {}) do
            if n.t == st.tree and n.c == c and n.r == r then return WC.legacy.select(n.id) end
        end
        ack("pick", false, "empty")
        return false
    end
    -- a category row: a top with children opens / folds them (and shows its own challenges when it has some), a leaf is chosen
    local function pickCat(row)
        local r = st.rows[row + 1]
        if not r then ack("cat", false, "empty") return false end
        if r.kids then
            if st.top == r.id then st.top = nil else st.top = r.id end
            if r.na > 0 then st.cat = r.id end
        else
            st.cat = r.id
        end
        emit(true); WC.push()
        return true
    end

    local function startProbe()
        if st.probe then say("again") return end
        st.probe = true
        local okC, _, token = CALL(function() return UnitClass("player") end)
        local lvl = TN(function() return UnitLevel("player") end)
        local u, renown = unlocked()
        say("start v=" .. LV .. " class=" .. tostring(okC and WC.isPlain(token) and token or "?") .. " level=" .. tostring(lvl)
            .. " unlocked=" .. tostring(u) .. " renown=" .. tostring(renown) .. " faction=" .. FACTION .. " currency=" .. CURRENCY)
        for i, t in ipairs(TREES) do
            local cfg = cfgOf(i)
            local info = cfg and TT(function() return C_Traits.GetConfigInfo(cfg) end)
            say("cfg tree=" .. t.id .. " cfg=" .. tostring(cfg) .. " " .. plainFields(info))
            if cfg then
                local okE, canEdit, why = CALL(function() return C_Traits.CanEditConfig(cfg) end)
                say("edit tree=" .. t.id .. " ok=" .. tostring(okE) .. " can=" .. tostring(WC.isPlain(canEdit) and canEdit or "?")
                    .. " why=" .. tostring(WC.isPlain(why) and why or ""))
                local cur = TT(function() return C_Traits.GetTreeCurrencyInfo(cfg, t.id, false) end)
                say("pool tree=" .. t.id .. " " .. plainFields(cur and TT(function() return cur[1] end)))
            end
        end
        local types = {}
        local et = TT(function() return Enum.TraitConfigType end)
        if et then for k, v in pairs(et) do if type(k) == "string" and type(v) == "number" then types[#types + 1] = k .. "=" .. v end end end
        table.sort(types)
        say("configtypes " .. table.concat(types, " "))
        -- (or nil: TN may give no value at all, and tostring() throws on that)
        say("cap " .. tostring(TN(function() return C_Traits.GetMaxAvailableTraitCurrency(CURRENCY, false) end) or nil))
    end

    -- ------------------------------------------------------------ the API (the controller half, the pad rows, Book.lua's page)
    -- op codes (the `talents` row's columns on the Legacy page, and Book's page-4 code 6 + the next padtab column):
    --   0 open the room (take the controller by touch, the Legacy page), 1 close, 2 Add, 3 Remove, 4 Undo, 5 Apply (after the app's own box),
    --   6-8 show tree 1-3, 9 was Reset (gone with l3: "unknown column", not to be used again), 10 close the controller's box, 11-13 section Trees / Challenges / Rewards,
    --   14 the first-run probe (test builds only)
    local OPS = {
        [0] = function() if type(WC.spellsRoom) == "table" then WC.spellsRoom.open("legacy") end end,
        [1] = function() if type(WC.spellsRoom) == "table" and WC.spellsRoom.page() == "legacy" then WC.spellsRoom.close() end end,
        -- through WC.legacy, so the controller half's hooks (TalentsCtl.lua) see a finger's choice too
        [2] = function() WC.legacy.add() end, [3] = function() WC.legacy.remove() end, [4] = function() WC.legacy.undo() end,
        [5] = function() WC.legacy.apply() end,
        [6] = function() WC.legacy.showTree(1) end, [7] = function() WC.legacy.showTree(2) end, [8] = function() WC.legacy.showTree(3) end,
        [10] = function() if type(WC.legacyCtl) == "table" then WC.legacyCtl.closeBox() end end,
        [11] = function() WC.legacy.showSection(1) end, [12] = function() WC.legacy.showSection(2) end,
        [13] = function() WC.legacy.showSection(3) end,
        [14] = startProbe,
    }

    WC.legacy = {
        version = 1,
        setOpen = function(on) st.open = on and true or false; if st.open then emit(true); emitSel(true); WC.push() end end,
        isOpen = function() return st.open end,
        op = function(col) local f = type(col) == "number" and OPS[col]; if f then f() else ack("pad", false, "unknown column") end end,
        cell = function(col)
            if type(col) ~= "number" then return end
            if col < CELLS then if st.sec == 1 then pickCell(col) end return end
            if col >= CAT_ROW0 and col < CAT_ROW0 + CAT_ROWS and st.sec == 2 then WC.legacy.pickCat(col - CAT_ROW0) end
        end,
        -- read-only views for the controller half (TalentsCtl.lua's Legacy block)
        nodes = function() if not st.last then collect() end return st.last and st.last.list or {} end,
        trees = function() return #TREES end,
        tree = function() return st.tree end,
        section = function() return st.sec end,
        selected = function() return st.sel end,
        rows = function() return st.rows end,
        cat = function() return st.cat end,
        achCount = function() local ok, na = CALL(function() return GetCategoryNumAchievements(st.cat) end); return (st.cat and ok and type(na) == "number") and math.min(na, MAX_ACH) or 0 end,
        rewardCount = function()
            local lv = TT(function() return C_MajorFactions.GetRenownLevels(FACTION) end)
            local n = 0
            while lv and n < MAX_REWARDS and TT(function() return lv[n + 1] end) do n = n + 1 end
            return n
        end,
        staged = function() if not st.last then collect() end return st.last and st.last.staged == true or false end,
        -- (l3) the chosen talent holds a point not applied yet, asked of the game now: Remove would take it
        removable = function()
            local cfg = st.sel and cfgOf(1)
            return cfg ~= nil and WC.traitPointPending(cfg, st.sel)
        end,
        busy = function() return st.pending ~= nil end,
        locked = function() return not unlocked() end,
        select = pickNode, showTree = showTree, showSection = showSection, pickCat = pickCat,
        add = A.add, remove = A.remove, undo = A.undo, apply = A.apply,
        probeOn = function() return st.probe end,
    }

    -- ------------------------------------------------------------ events
    local f = CreateFrame("Frame")
    f:SetScript("OnEvent", function(_, event, a1, a2)
        if event == "CONFIG_COMMIT_FAILED" then
            say("event CONFIG_COMMIT_FAILED cfg=" .. tostring(WC.isPlain(a1) and a1 or "?"))
            if st.pending then st.pending = nil; ack("applied", false, "failed") end
        elseif event == "TRAIT_CONFIG_UPDATED" then
            local cfg = WC.isPlain(a1) and type(a1) == "number" and a1 or nil
            if st.pending and (cfg == nil or cfg == st.pending) then
                say("event TRAIT_CONFIG_UPDATED cfg=" .. tostring(cfg))
                st.pending = nil; ack("applied", true)
            end
        elseif event == "ADDON_ACTION_BLOCKED" or event == "ADDON_ACTION_FORBIDDEN" then
            say("event " .. event .. " addon=" .. tostring(WC.isPlain(a1) and a1 or "?") .. " fn=" .. tostring(WC.isPlain(a2) and a2 or "?"))
            return
        elseif event == "MAJOR_FACTION_RENOWN_LEVEL_CHANGED" or event == "MAJOR_FACTION_UNLOCKED" then
            if WC.isPlain(a1) and a1 ~= FACTION then return end
            emit(true); WC.push()                       -- the wheel's grey follows at once
            return
        end
        if st.open then soon() end
    end)
    for _, e in ipairs({ "TRAIT_CONFIG_UPDATED", "TRAIT_NODE_CHANGED", "TRAIT_TREE_CURRENCY_INFO_UPDATED", "CONFIG_COMMIT_FAILED",
                         "ACHIEVEMENT_EARNED", "CRITERIA_UPDATE", "MAJOR_FACTION_RENOWN_LEVEL_CHANGED", "MAJOR_FACTION_UNLOCKED",
                         "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "ADDON_ACTION_BLOCKED", "ADDON_ACTION_FORBIDDEN" }) do
        pcall(function() f:RegisterEvent(e) end)
    end

    -- the room's document rides the core heartbeat only while open; at login / a zone / a manual snapshot it goes once anyway (small: the
    -- three trees), so the wheel's Legacy slice knows the lock before the room is ever opened
    local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
    if type(WC.snapshot) == "function" then
        pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "legacy", function(reason)
            if RIDE[reason] and (st.open or reason ~= "heartbeat") then emit(true); if st.open then emitSel(true) end end
        end)
    end
end
legacyMain()

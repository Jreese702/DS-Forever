-- WowCompanion / Map.lua
-- The MAP room: hide the minimap on the top screen, and rebuild a navigation display from
-- real data on the bottom screen.
--
-- WHAT IS AVAILABLE (verified present in the client binary):
--   GetPlayerFacing · C_Map.GetPlayerMapPosition/GetBestMapForUnit/GetMapInfo
--   C_AreaPoiInfo.GetAreaPOIForMap/GetAreaPOIInfo · C_TaxiMap.GetTaxiNodesForMap
--   C_QuestLog.GetQuestsOnMap/GetNextWaypoint/GetDistanceSqToQuest
--   C_QuestLog.ReadyForTurnIn/GetNextWaypointForMap (turn-in markers)
--   C_QuestLine.RequestQuestLinesForMap/GetAvailableQuestLines + QUESTLINE_UPDATE (available
--   quests; present in the string table, UNPROVEN on the device -- map.availN is the probe)
--   C_SuperTrack.GetSuperTrackedQuestID (C_SuperTrack's, not C_QuestLog's, on this build)
--   C_VignetteInfo.GetVignettes/GetVignetteInfo/GetVignettePosition
--   C_GossipInfo.GetPoiForUiMapID/GetPoiInfo + DYNAMIC_GOSSIP_POI_UPDATED (gp1, the guard's flag; the user, 2026-11-13: "when
--   asking a guard for directions, it does not put the arrow and flag to what I am looking for on our map") -- see THE GUARD'S FLAG
-- mr8 (the user, 2026-11-17: "when using map controls it should function just like the map room with the sticks"): the Map room's
--   stick catch also holds while Home's map controls page holds the controller (guest "pad:home", the app's op 3) -- see mr8 below
--
-- WHAT IS NOT, AND CANNOT BE REBUILT:
--   Minimap tracking blips (herbs, ore, vendors, trainers). GetMinimapBlip,
--   GetMapLandmarkInfo and the gathering-node APIs do not exist. The client draws those
--   straight onto the minimap texture and never exposes them. Hiding the minimap loses them.
--   Say so in the UI rather than pretending the radar is a full replacement.

local ADDON = ...
local WC = _G.WowCompanion
local S, SN, CALL = WC.S, WC.SN, WC.CALL
-- a string the game really gave, else nil (S hands back WC.ABSENT / THREW / SECRET as marker strings: never sent as data)
function WC.plainStr(v)
    if type(v) == "string" and v ~= WC.ABSENT and v ~= WC.THREW and v ~= WC.SECRET then return v end
end

-- Candidate frames, most-specific first. MinimapCluster is the modern wrapper; plain Minimap
-- is the fallback. Both are probed at runtime because frame names live in FrameXML (inside
-- CASC), NOT in the binary -- so the string table cannot tell us which exist.
local CANDIDATES = { "MinimapCluster", "MinimapBackdrop", "Minimap" }

function WC.probeMinimapFrames()
    local found = {}
    for _, name in ipairs(CANDIDATES) do
        local fr = _G[name]
        if fr then
            found[#found + 1] = {
                name = name,
                shown = S(function() return fr:IsShown() end),
                hasHide = type(fr.Hide) == "function",
                protected = S(function() return fr:IsProtected() end),
            }
        end
    end
    return found
end

-- HIDE = ALPHA ONLY. These used to call fr:Hide() / fr:Show(). Hide() runs Blizzard's OnHide
-- handlers in the addon's taint, and MinimapCluster is an Edit Mode managed frame whose layout also
-- places the quest tracker: the same kind of call (bags' CloseAllBags / OpenAllBags from addon code)
-- was MEASURED at 2,049 ADDON_ACTION_FORBIDDEN in under a minute on 2026-09-28. So the frame stays
-- shown and laid out, and only its alpha changes -- the same contract as WC.hudHide. No Hide, no
-- Show, no field written on a Blizzard frame; the state lives in this file.
-- The cost: an invisible minimap still takes a click on the top screen, like every alpha hide.
-- Refused in combat, as before, so nothing here can ever be a blocked action.
local hiddenFrame = nil
-- THE DEATH PEEK (see "THE CORPSE" below): while dead with no corpse position at all, the minimap is DRAWN although the hub
-- wants it hidden. hiddenFrame keeps saying what the hub asked; only the alpha, icons and shading follow the peek, so the
-- hub's layout is never touched or fought, and the hide comes back at revive.
local peek = false

local function minimapFrame()
    for _, name in ipairs(CANDIDATES) do
        local fr = _G[name]
        if fr and type(fr.SetAlpha) == "function" then return fr, name end
    end
end

--- true while the minimap is hidden by WC.hideMinimap. The frame itself stays SHOWN (alpha 0), so
--- IsShown() no longer says anything: ask this instead.
function WC.minimapIsHidden() return hiddenFrame ~= nil end

-- THE MINIMAP'S OWN MARKERS (the user, 2026-09-30, LATER.md 20: "the minimap itself is hidden but all of its content like
-- the player and quests and markers are all showing with an invisible background"). The engine draws the blips (quest
-- marks, tracking, the player) on the Minimap widget itself, and the cluster's alpha does not reach them (measured
-- 2026-09-29). The widget has a setter for their size, Minimap:SetIconScale (MinimapFrameAPI; the game's own Edit Mode
-- calls it on mainline, camelot never does, so here it sits at the engine's 1). Hiding sets it to 0, showing puts back
-- the game's value. A property setter like SetAlpha: no Hide, no Show, no field written, refused in combat as before.
local ICONS_OFF = 0
local function minimapWidget()
    local mm = _G.Minimap
    if mm and type(mm.SetIconScale) == "function" then return mm end
end
--- the game's own icon scale: Edit Mode's setting where the game has one (mainline), else the engine's 1
local function gameIconScale()
    local v = SN(function()
        local mc = _G.MinimapCluster
        local en = Enum and Enum.EditModeMinimapSetting and Enum.EditModeMinimapSetting.IconScale
        if mc and en and type(mc.GetSettingValue) == "function" then return mc:GetSettingValue(en) end
    end)
    if type(v) == "number" and v > 0 then return v / 100 end
    return 1
end
local function setIcons(scale)
    local mm = minimapWidget()
    if not mm then return false end
    if pcall(function() mm:SetIconScale(scale) end) then return true end
    -- a client that refuses 0: the smallest it may take
    return scale == ICONS_OFF and pcall(function() mm:SetIconScale(0.01) end) or false
end
WC.minimapIconsOff = false     -- what the last hide / show did to the markers (for the probe line and the tests)

-- THE QUEST-AREA LINES (b-quest-area-minimap; the user, 2026-09-30 and again 2026-10-13 with Game UI Off: "the blue bubbles from
-- quests is still appearing in the minimap"). The engine draws the quest / bonus-objective / dig-site area borders on the Minimap
-- widget, and neither the cluster's alpha nor the icon scale reaches them. Measured on the Thor (v1.0.4's rounds): the nine blob
-- alpha setters, the three ring scalars, the nine blob textures and the widget's own alpha all TAKE and change nothing visible;
-- the line the user saw is the focused quest's outline (interface/minimap/ui-questblobminimap-outsideselected, which no setter
-- reaches). What works is the MASK, which clips everything the widget draws: while hidden it is MASK_OFF, the client's own fully
-- transparent minimap picture (533894, ui-questblobminimap-inside: alpha 0 on every pixel); shown again it is MASK_ON, the atlas
-- camelot's Skin.lua sets in both rotate modes. With the markers' icon scale beside it. A property setter, runtime only.
-- KEEPING IT: the hub hides the minimap ONCE (Hub.lua's apply never asks again while it says hidden), and Skin.lua puts its own
-- mask back on a rotateMinimap change, so while the hub's hide stands (not the death peek; mh1: in fights too) both are said again on
-- the quest / zone / POI / loading events, at combat's end and every REASSERT_S on WC.mmp's frame. The map document carries
-- mmk / mmi (the mask / icon scale taken) and mmf (the frame the hub hid) while hidden. In WC (Map.lua's main chunk is at Lua
-- 5.1's 200-local limit).
-- THE RIM ARC (b-minimap-edge-effect; the user, 1.0.8-test1, at a quest area's edge: "a subtle white, lattice-looking cloud arc"
-- on the hidden minimap's rim). It is the blob RING, the client's interface/minimap/ui-questblob-minimapring (533893, a grey-white
-- diamond lattice; bonus objectives 1117898, dig sites 533890), which the engine draws on the rim where an area runs past the
-- minimap, so the mask does not clip it. While hidden each ring's picture is the client's fully transparent 533894; shown again it
-- is the client's own again (exact: no scalar or alpha is touched). mmg = the ring pictures taken (0..3).
-- mh1 (a player, 2026-12-15: "I have the mini map disabled on the top screen but it still shows the layout of the quest area on my
-- top screen"; the user's pick: fix + log it): IN FIGHTS TOO and THE PUT-BACK HOOKS. Every re-assert was refused in a fight, and
-- the 1 s tick never said the rings, so a mask / ring the game (Skin.lua) or another add-on put back stayed until the next quest /
-- zone event or the fight's end. Now, while the hub's hide stands and no death peek is on: (1) the re-assert says the mask, the
-- three rings and the icon scale in fights too (these runtime texture / scale setters only: the cluster's alpha hide and
-- showMinimap stay refused in a fight, as before), the rings on the 1 s tick too; (2) a post-hook (hooksecurefunc) on the
-- widget's SetMaskTexture and the three ring setters puts the transparent picture back at once when anyone else sets another
-- (H.busy: our own calls, the show path's and the put-back's, never loop); (3) each put-back is counted by setter, out of / in a
-- fight (H.pb: k = the mask, q / t / a = the quest / bonus-objective / dig-site ring), and the map document carries the counts as
-- mmpb beside mmk / mmg, so the app's log names which layer came back and when. Every setter under pcall. Nothing saved, no CVar,
-- binding or macro.
WC.mmHide = { V = "mh1", REASSERT_S = 1.0, at = -1000, i = false, k = false, g = 0, busy = false, hooked = false,
              MASK_OFF = 533894, MASK_ON = "ui-hud-minimap-frame-generic-mask",
              RINGS = { { "SetQuestBlobRingTexture", 533893, "q" }, { "SetTaskBlobRingTexture", 1117898, "t" },
                        { "SetArchBlobRingTexture", 533890, "a" } },
              pb = { k = { 0, 0 }, q = { 0, 0 }, t = { 0, 0 }, a = { 0, 0 } } }      -- put-backs: [1] out of a fight, [2] in one

-- the minimap's engine-drawn layers off ([off]) or back to the game's own; [rings] false: not the ring pictures. Busy meanwhile, so
-- the put-back hooks (WC.mmHide.hook) leave our own calls alone
function WC.mmHide.layers(off, rings)
    local H = WC.mmHide
    local was = H.busy
    H.busy = true
    local ok = pcall(H.apply, off, rings)
    H.busy = was
    return ok
end

function WC.mmHide.apply(off, rings)
    local H, mm = WC.mmHide, _G.Minimap
    H.i = setIcons(off and ICONS_OFF or gameIconScale())
    H.k = false
    if mm and type(mm.SetMaskTexture) == "function" then
        H.k = pcall(mm.SetMaskTexture, mm, off and H.MASK_OFF or H.MASK_ON)
    end
    if rings ~= false and mm then
        local n = 0
        for _, e in ipairs(H.RINGS) do
            local fn = mm[e[1]]
            if type(fn) == "function" and pcall(fn, mm, off and H.MASK_OFF or e[2]) then n = n + 1 end
        end
        H.g = n
    end
    if off then WC.minimapIconsOff = H.i elseif H.i then WC.minimapIconsOff = false end
end

-- mh1: in fights too (only these texture / scale setters; the alpha hide stays out of fights), the rings on the 1 s tick too
function WC.mmHide.reassert(force)
    local H = WC.mmHide
    if not hiddenFrame or peek then return false end
    local t = (type(GetTime) == "function") and GetTime() or 0
    if not force and t - H.at < H.REASSERT_S then return false end
    H.at = t
    H.layers(true, true)
    return true
end

-- mh1 THE PUT-BACK: someone else set the mask / ring [key] (setter [name]) to [tex] while the hub's hide stands and no peek is on:
-- the transparent picture again at once, counted
function WC.mmHide.onSet(key, name, tex)
    local H = WC.mmHide
    if H.busy or not hiddenFrame or peek then return false end
    if tex == H.MASK_OFF then return false end
    local mm = _G.Minimap
    local fn = mm and mm[name]
    if type(fn) ~= "function" then return false end
    H.busy = true
    local ok = pcall(fn, mm, H.MASK_OFF)
    H.busy = false
    local c = H.pb[key]
    if c then
        local fight = type(InCombatLockdown) == "function" and InCombatLockdown() and 2 or 1
        c[fight] = c[fight] + 1
    end
    if key == "k" then H.k = ok and true or false end
    return ok
end

-- the post-hooks, once (hooksecurefunc: the game's own call runs untouched, ours after it)
function WC.mmHide.hook()
    local H, mm = WC.mmHide, _G.Minimap
    if H.hooked or not mm or type(hooksecurefunc) ~= "function" then return false end
    H.hooked = true
    if type(mm.SetMaskTexture) == "function" then
        pcall(hooksecurefunc, mm, "SetMaskTexture", function(_, tex) pcall(WC.mmHide.onSet, "k", "SetMaskTexture", tex) end)
    end
    for _, e in ipairs(H.RINGS) do
        local name, key = e[1], e[3]
        if type(mm[name]) == "function" then
            pcall(hooksecurefunc, mm, name, function(_, tex) pcall(WC.mmHide.onSet, key, name, tex) end)
        end
    end
    return true
end

-- the map document's put-back counts (mmpb): k / q / t / a out of a fight, kc / qc / tc / ac in one
function WC.mmHide.counts()
    local p, out = WC.mmHide.pb, {}
    for _, key in ipairs({ "k", "q", "t", "a" }) do out[key], out[key .. "c"] = p[key][1], p[key][2] end
    return out
end

function WC.hideMinimap()
    if InCombatLockdown() then return false, "in combat" end
    local fr, name = minimapFrame()
    if not fr then return false, "no minimap frame found" end
    -- dead with no corpse to show: the hub's hide is kept as its state, and the minimap stays drawn until the peek ends
    if peek then hiddenFrame = name; return true, name end
    local ok = pcall(function() fr:SetAlpha(0) end)
    if not ok then return false, "could not hide" end
    hiddenFrame = name
    WC.mmHide.layers(true)                          -- the engine-drawn markers and the quest-area lines too
    WC.mmHide.at = (type(GetTime) == "function") and GetTime() or 0
    return true, name
end

function WC.showMinimap()
    if InCombatLockdown() then return false, "in combat" end
    local fr, name = nil, hiddenFrame
    if name then fr = _G[name] end
    if not (fr and type(fr.SetAlpha) == "function") then fr, name = minimapFrame() end
    if not fr then return false, "could not show" end
    local ok = pcall(function() fr:SetAlpha(1) end)
    if not ok then return false, "could not show" end
    hiddenFrame = nil
    WC.mmHide.layers(false)
    return true, name
end

-- ---------------------------------------------------------------- the navigation payload
local function mapID()
    local ok, id = CALL(function() return C_Map.GetBestMapForUnit("player") end)
    if ok then return id end
end

local function playerXY(id)
    local ok, p = CALL(function() return C_Map.GetPlayerMapPosition(id, "player") end)
    if not ok or not p then return nil, nil end
    local okx, x, y = CALL(function() return p:GetXY() end)
    if okx then return x, y end
    return SN(function() return p.x end), SN(function() return p.y end)
end

-- The super-tracked quest (the one the player chose to follow), or nil.
-- On this build the call lives in C_SuperTrack. Reading C_QuestLog.GetSuperTrackedQuestID alone
-- made superTracked null on every snapshot; it stays only as a fallback for a client that has
-- that one and not the other. The lookup is INSIDE SN(), so a missing namespace or a throwing
-- call is just nil, and a secret answer never reaches the line. 0 is the API's "none", and it IS sent (mp1, the user on test24:
-- "after unfocusing a quest on the minimap, I cant re-focus it": with the key left out for "none" the app kept the old focus, so A
-- kept offering Unfocus); nil means unknown.
local function superTrackedQuest()
    -- while the route's pin stands (b-route-waypoint) the game super-tracks the pin; the quest it stands for is still the focus
    local R = WC.routeWp
    if R and R.active and R.qid and R.qid > 0 then return R.qid end
    local id = SN(function()
        local get = C_SuperTrack and C_SuperTrack.GetSuperTrackedQuestID
        if type(get) ~= "function" then get = C_QuestLog and C_QuestLog.GetSuperTrackedQuestID end
        return get()
    end)
    if id and id > 0 then return id end
    if id == 0 then return 0 end
end

-- ---------------------------------------------------------------- quest markers
-- Two layers besides the objective blobs (user ruling 2026-09-27: "we are missing the nearby
-- available quests and completed quests"):
--  * TURN-INS. A map.quests row gains done = true when C_QuestLog.ReadyForTurnIn says so, and
--    tx / ty, the turn-in spot ON THIS MAP from C_QuestLog.GetNextWaypointForMap. The app draws
--    "?" there, or at x / y when tx / ty are absent.
--  * AVAILABLE quests, "!" at the giver: map.avail, from C_QuestLine.GetAvailableQuestLines.
--    That call only has an answer after RequestQuestLinesForMap and a QUESTLINE_UPDATE, so it
--    cannot be read inside a snapshot: the answers are cached here (the last AVAIL_MAPS maps)
--    and the snapshot copies this map's. The rows are sorted (id, then x, then y), so neither
--    the wire nor the change key depends on the order the client answers in.
--    map.availN is the raw count before filtering, or -1 until an answer for THIS map arrived
--    (an EMPTY answer counts only once a second one, to a later request, confirms it), when the
--    map has fallen out of the cache, and forever when the API is missing. It is the probe for
--    whether Forever's Classic-era quests belong to quest lines at all.
--
-- FRAME BUDGET. Nothing here runs per frame. QUEST_LOG_UPDATE (every kill credit) costs one flag
-- test; at most once a second it buys a readiness check, and a snapshot only when the set of
-- ready quests on this map really changed. Any number of QUESTLINE_UPDATEs in one frame cost one
-- read, on the next frame. Quest lines are requested on a map change, on accept / turn-in /
-- abandon, on level-up, and otherwise at most once a minute (riding the heartbeat); the two
-- re-requests the CLIENT's own answers trigger are capped (see CAPS). And no snapshot is forced
-- for a map Core's ticker is about to snapshot anyway (see WHO FLUSHES A NEW MAP).
local QL_REFRESH = 60       -- s: re-ask this often at most when nothing else asked
local QL_EVENT_DELAY = 0.5  -- s: a turn-in fires QUEST_TURNED_IN and QUEST_REMOVED; ask once
local RR_GAP = 5            -- s: QUESTLINE_UPDATE(requestRequired) re-asks at most this often
local READY_GAP = 1.0       -- s: at most one readiness check per this, however many events
local AVAIL_MAX = 50        -- available quests on the wire; availN still says how many there were
local AVAIL_SCAN = 200      -- QuestLineInfo rows read per answer at most: bounds one read's cost
local AVAIL_MAPS = 4        -- maps whose answer is kept, most recently used first

local function plainNum(v)
    if type(v) == "number" and WC.isPlain(v) then return v end
end

-- THE GAME'S OWN MINIMAP TRACKING (Map, 2026-10-06): QuestieDB's node spots (Quests' "qdbnodes") show on the companion's map
-- only while the matching tracking is ON, as the game's own minimap shows its herb / ore / treasure blips. This build has
-- C_Minimap.GetTrackingInfo(i) but no count getter, so the index is read until it answers nothing (TRACK_SCAN at most). The
-- spell ids are classic's: Find Herbs 2383, Find Minerals 2580, Find Treasure 2481. -> {h=1|0, m=1|0, t=1|0}, a key only for
-- a tracking the character has; a secret / missing field counts as nothing.
local TRACK_SPELLS = { [2383] = "h", [2580] = "m", [2481] = "t" }
local TRACK_SCAN = 40
local function trackingState()
    local t = {}
    for i = 1, TRACK_SCAN do
        local ok, info = CALL(function() return C_Minimap.GetTrackingInfo(i) end)
        if not ok or type(info) ~= "table" then break end
        local sid = SN(function() return info.spellID end)
        local key = sid and TRACK_SPELLS[sid]
        if key then
            local oka, a = CALL(function() return info.active end)
            t[key] = (oka and type(a) == "boolean" and WC.isPlain(a) and a == true) and 1 or 0
        end
    end
    return t
end
WC.trackingState = trackingState

local function onMap01(x, y)
    return x ~= nil and y ~= nil and x >= 0 and x <= 1 and y >= 0 and y <= 1
end

-- The player's map as a PLAIN number, or nil. These ids get compared, so a secret must never
-- get this far.
local function currentMap()
    return SN(function() return C_Map.GetBestMapForUnit("player") end)
end

-- Missing, throwing and secret all read as "not ready". S() hands back a plain value or a
-- sentinel string, so the comparison can never touch a secret.
local function readyForTurnIn(qid)
    return S(function() return C_QuestLog.ReadyForTurnIn(qid) end) == true
end

local function after(delay, fn)
    local T = C_Timer
    if type(T) ~= "table" or type(T.After) ~= "function" then return false end
    return (pcall(T.After, delay, fn))
end

local function snapshotSoon(reason)
    if type(WC.snapshotSoon) == "function" then WC.snapshotSoon(reason) end
end

-- ---------------------------------------------------------------- THE CORPSE
-- The user, 2026-10-01: "when dying the Gravestone and marker back to it needs to show up on the minimap. I think this can be
-- done by marking it on the map when releasing, but if I happen to log into a dead charactor, then if we cant parse this then
-- we will need to temporarily show the minimap while dead (only in the scenario that we dont have it stored)".
-- While the player is a GHOST the map document carries `ghost` and `corpse` = the corpse on THIS map {x, y, src}; x / y may
-- lie outside 0..1 when the corpse is on another map, which is all the rim arrow needs. Sources, in order:
--   "api"   C_DeathInfo.GetCorpseMapPosition -- the game's own world map (DeathMapDataProvider) draws the corpse from this
--           alone, with nothing stored, so it covers logging in dead. Its documentation marks no secret return; the values
--           still go through plainNum. Not on this map: the parent maps are asked, and a hit is carried to this map through
--           world space (C_Map.GetWorldPosFromMapPos / GetMapPosFromWorldPos).
--   "died"  where the player stood at PLAYER_DEAD, this session (the corpse is where you fell).
--   none    the minimap PEEKS: drawn on the top screen while dead (alpha only), hidden again at revive.
local died = nil            -- {map, x, y}: the player's spot at PLAYER_DEAD; cleared when alive again
local peekWant = false      -- a peek change that combat held back (applied at PLAYER_REGEN_ENABLED)

local function isGhost()
    local ok, g = CALL(UnitIsGhost, "player")
    return ok and type(g) == "boolean" and WC.isPlain(g) and g == true
end
local function isDeadOrGhost()
    local ok, g = CALL(UnitIsDeadOrGhost, "player")
    return ok and type(g) == "boolean" and WC.isPlain(g) and g == true
end

-- a Vector2D's x, y as plain numbers, or nil
local function vecXY(fn)
    local ok, x, y = CALL(function()
        local v = fn()
        if type(v) == "table" then return v.x, v.y end
    end)
    if not ok then return end
    x, y = plainNum(x), plainNum(y)
    if x and y then return x, y end
end

local function parentMap(id)
    return SN(function() local i = C_Map.GetMapInfo(id); return i and i.parentMapID end)
end

-- (x, y) on map [from] carried to map [to] through world space; nil when the two do not share a continent
local function mapToMap(from, x, y, to)
    if from == to then return x, y end
    if type(CreateVector2D) ~= "function" then return end
    local ok, cont, wpos = CALL(function() return C_Map.GetWorldPosFromMapPos(from, CreateVector2D(x, y)) end)
    if not ok or type(wpos) ~= "table" then return end
    local cid = plainNum(cont)
    if not cid then return end
    return vecXY(function() local _, mp = C_Map.GetMapPosFromWorldPos(cid, wpos, to); return mp end)
end

-- the corpse on map [id] from the game: on it, else on a parent map carried here
local function corpseFromApi(id)
    local x, y = vecXY(function() return C_DeathInfo.GetCorpseMapPosition(id) end)
    if x then return x, y end
    local p = id
    for _ = 1, 6 do
        p = parentMap(p)
        if not p or p == 0 then return end
        local px, py = vecXY(function() return C_DeathInfo.GetCorpseMapPosition(p) end)
        if px then return mapToMap(p, px, py, id) end
    end
end

--- the corpse on map [id]: x, y, source ("api" / "died"), or nil
local function corpseOn(id)
    local x, y = corpseFromApi(id)
    if x then return x, y, "api" end
    if died then
        x, y = mapToMap(died.map, died.x, died.y, id)
        if x then return x, y, "died" end
    end
end
WC.corpseOn = corpseOn          -- for the tests

-- the peek's visuals: drawn while peeking, back to the hub's hide when it ends (nothing to do when the hub shows it anyway)
local function setPeek(on)
    peekWant = on
    if on == peek then return true end
    if InCombatLockdown() then return false end       -- PLAYER_REGEN_ENABLED applies peekWant
    peek = on
    local fr = hiddenFrame and _G[hiddenFrame]
    if not (fr and type(fr.SetAlpha) == "function") then return true end
    if on then
        pcall(function() fr:SetAlpha(1) end)
        WC.mmHide.layers(false)
    else
        pcall(function() fr:SetAlpha(0) end)
        WC.mmHide.layers(true)
    end
    return true
end
WC.minimapPeeking = function() return peek end

--- the map document's death fields for map [id] (collectMap): ghost, corpse; and the peek decided here
local function deathFields(id, out)
    if not isGhost() then
        if peek or peekWant then setPeek(false) end
        return
    end
    out.ghost = true
    local x, y, src = corpseOn(id)
    if x then out.corpse = { x = x, y = y, src = src } end
    setPeek(x == nil)
    if peek then out.minimapPeek = true end
end
WC.deathFields = deathFields    -- for the tests

-- WHO FLUSHES A NEW MAP. Core's 0.1 s position ticker takes a "zone" snapshot as soon as it sees a
-- map it did not see last -- but only where the player has a position on it: collectPos answers
-- nil where GetPlayerMapPosition does (an instance), and the ticker skips that tick. A "turnin" or
-- "questlines" snapshot forced for a map no full snapshot has carried yet, while the ticker can see
-- it, is a second full 48 KiB flush right behind the "zone" one, with the same data: walking over
-- a border would cost two. So there the state (the readiness baseline, the cache) is updated and
-- the flush left to the ticker. Still forced where the ticker is blind, and once the map has had
-- its full snapshot: then nothing else would carry the change before the 15 s heartbeat.
-- tickMap is the case fullMap alone gets wrong: back out of an instance onto the map the ticker
-- last saw. That map is not new TO THE TICKER, so no "zone" snapshot comes; waiting for one would
-- leave the change to the heartbeat.
local fullMap = nil     -- the map the last full snapshot carried (collectMap); nil: none
local tickMap = nil     -- the map the ticker last saw WITH a position (collectPos)
local function zoneSnapshotDue(id)
    if id == fullMap or id == tickMap then return false end
    if playerXY(id) then return true end    -- a truth test, as the ticker makes: never a compare
    return false
end

-- AVAILABLE QUESTS. The answers of the last AVAIL_MAPS maps are kept, so walking back into one
-- ships its "!" markers in the very "zone" snapshot that notices the change: no blink, and no
-- second full snapshot when the fresh answer turns out the same. A map not cached ships -1.
local reqMap = nil                  -- the map the last RequestQuestLinesForMap was for
local reqAt = -math.huge            -- and when
local availCache = {}               -- uiMapID -> { n =, list =, key = } (key: the encoded list)
local availOrder = {}               -- the cached uiMapIDs, most recently used first
local heldEmpty = nil               -- the map whose first EMPTY answer is held (see readLines)
local reqN = 0                      -- requests made so far
local evReqN = 0                    -- reqN when the last QUESTLINE_UPDATE ARRIVED (not when read)
local heldReqN = 0                  -- reqN when the empty answer being held was READ

-- Most recently used first; the one past AVAIL_MAPS is dropped with its answer.
local function cacheTouch(id)
    local at
    for i = 1, #availOrder do
        if availOrder[i] == id then at = i break end
    end
    if at == 1 then return end
    if at then table.remove(availOrder, at) end
    table.insert(availOrder, 1, id)
    while #availOrder > AVAIL_MAPS do
        availCache[table.remove(availOrder)] = nil
    end
end

local function cacheStore(id, n, list, key)
    local e = availCache[id]
    if not e then
        e = {}
        availCache[id] = e
    end
    e.n, e.list, e.key = n, list, key
    cacheTouch(id)
end

-- CAPS. Accept / turn-in / abandon, a level-up and a map change ask whenever they happen: the
-- player causes those, a few a minute at most. The other two re-requests are caused by the
-- CLIENT's answers -- a QUESTLINE_UPDATE(requestRequired), and a held empty answer -- and a client
-- that answered every request that way would have this ask about twice a second for ever, each
-- ask buying a read. So, per map: requestRequired re-asks at most once per RR_GAP (one that comes
-- sooner is put off to then, not dropped), a held empty answer at most once per QL_REFRESH (after
-- that the minute's refresh is the re-ask). Both caps start over on accept / turn-in / abandon, a
-- level-up and a map change.
local capMap = nil                          -- the map the caps are counting for
local rrLast, heldLast = -math.huge, -math.huge
local rrOwed = false                        -- a requestRequired re-ask the cap put off

local function capsFor(id)
    if capMap ~= id then capMap, rrLast, heldLast = id, -math.huge, -math.huge end
end
local function resetCaps() capMap = nil end

local function heldMayAsk(id)
    capsFor(id)
    local now = GetTime()
    if now - heldLast < QL_REFRESH then return false end
    heldLast = now
    return true
end

local function requestLines(id)
    if id ~= reqMap then
        heldEmpty = nil                         -- a held empty answer was about the old request
        -- A map change starts the caps over. One already counting for THIS map was counted by
        -- the very re-ask going out now (a requestRequired on a map not noticed yet): kept.
        if capMap ~= id then capMap = nil end
    end
    rrOwed = false                              -- any request answers a requestRequired
    reqMap, reqAt, reqN = id, GetTime(), reqN + 1
    CALL(function() return C_QuestLine.RequestQuestLinesForMap(id) end)
end

-- A new map, or nothing asked for QL_REFRESH: ask. Called by collectMap, which is how a map
-- change is noticed (Core's position ticker takes a "zone" snapshot within 0.1 s of one), and
-- by the zone events below for the places that ticker does not reach.
local function noteMap(id)
    if id ~= reqMap or GetTime() - reqAt >= QL_REFRESH then requestLines(id) end
end

local reqQueued = false
local function requestFromEvent()
    reqQueued = false
    local id = currentMap()
    if id then requestLines(id) end
end
local function requestSoon()
    if reqQueued then return end
    reqQueued = after(QL_EVENT_DELAY, requestFromEvent)
end

-- QUESTLINE_UPDATE(requestRequired): the client dropped what it held and must be asked again (its
-- own world map re-asks here). A request already on its way answers it for free; otherwise one
-- re-ask per RR_GAP per map, and one that comes sooner is owed until then (rrDue, made once: a
-- burst of these arms at most one timer). Any request that goes out meanwhile pays it
-- (requestLines clears rrOwed).
-- rrDue pays WITHOUT measuring the cap again: it was armed for exactly when the cap allows, and a
-- clock read against rrLast + RR_GAP can land a hair short and re-arm, again and again, at no
-- wait. (A reset and a fresh re-ask while it is armed can make it pay early: once per reset.)
local rrQueued = false
local function rrDue()
    rrQueued = false
    if not rrOwed then return end
    rrOwed = false
    rrLast = GetTime()
    requestSoon()
end
local function onRequestRequired()
    if reqQueued then return end
    local id = currentMap()
    if not id then return end
    capsFor(id)
    local wait = rrLast + RR_GAP - GetTime()
    if wait > 0 then
        rrOwed = true
        if not rrQueued then rrQueued = after(wait, rrDue) end
        return
    end
    rrLast = GetTime()
    requestSoon()
end

-- Wire order: id (a row whose id could not be read first), then x, then y. x / y are always
-- plain numbers in 0..1 here (onMap01), and a NaN id never gets this far, so the order is total
-- and table.sort cannot throw "invalid order function".
local function availLess(a, b)
    local ai, bi = a.id, b.id
    if ai ~= bi then
        if ai == nil then return true end
        if bi == nil then return false end
        return ai < bi
    end
    if a.x ~= b.x then return a.x < b.x end
    return a.y < b.y
end

-- QuestLineInfo rows -> raw count, wire rows. Fields go through S() / SN() one by one: a secret
-- field drops that field (or, for x / y, the row), never the line. isHidden is the client's
-- trivial / grey flag; one that cannot be read does not hide the quest.
-- Sorted BEFORE the AVAIL_MAX cut, so which rows make the wire does not depend on order either.
local function buildAvail(lines)
    local n = #lines
    local list = {}
    for i = 1, (n < AVAIL_SCAN and n or AVAIL_SCAN) do
        local info = lines[i]
        if type(info) == "table" and S(function() return info.isHidden end) ~= true then
            local x = SN(function() return info.x end)
            local y = SN(function() return info.y end)
            if onMap01(x, y) then
                local qid = SN(function() return info.questID end)
                if qid ~= qid then qid = nil end            -- NaN: unsortable, and no id anyway
                local e = { id = qid, x = x, y = y }
                local name = S(function() return info.questName end)
                if type(name) == "string" and name ~= "" and name ~= WC.SECRET
                   and name ~= WC.ABSENT and name ~= WC.THREW then
                    e.name = name
                end
                if S(function() return info.isDaily end) == true then e.daily = true end
                if S(function() return info.isCampaign end) == true then e.campaign = true end
                list[#list + 1] = e
            end
        end
    end
    table.sort(list, availLess)
    for i = #list, AVAIL_MAX + 1, -1 do list[i] = nil end
    return n, list
end

-- QUESTLINE_UPDATE carries no map id, so an answer is only taken while the player is still on
-- the map it was asked for. One that lands after they left is dropped, and the map they are on
-- now is asked for instead.
-- AN EMPTY ANSWER IS BELIEVED THE SECOND TIME. The client answers {} for a map it holds nothing
-- for yet, so a stray or early QUESTLINE_UPDATE (the last map's answer landing just after a map
-- change) reads as "no quest lines here". Taken at its word it would blank a cached map's "!"
-- markers, and on a map not answered yet set availN 0, the probe's "Forever's quests are not in
-- quest lines". So an empty answer that would change what is cached is held and the map asked
-- again (see CAPS); the next answer brings the quests, or, empty again, confirms it. "The next"
-- means an answer that can be to a request made AFTER the hold: a second {} before that re-ask
-- went out is just another stray, so it confirms nothing (and asks nothing more). Without that,
-- two strays in a row blanked the markers and the re-ask put them back: two snapshots for nothing.
-- It is judged by when the QUESTLINE_UPDATE ARRIVED (evReqN), not by when it is read: the read
-- waits a frame, and a stray that arrived just BEFORE a request (the minute's refresh, riding the
-- heartbeat in the same frame) is read just after it -- by the read's time, "an answer".
-- ONE snapshot when what the map SHOWS differs from what THIS map last shipped (its cached list;
-- "[]" for a map not cached) -- unless the ticker is about to snapshot this map anyway
-- (zoneSnapshotDue): that snapshot ships the cache. availN alone (a confirmed empty answer, a
-- hidden quest appearing) rides the next heartbeat instead: it is a diagnostic, and a forced
-- snapshot costs a whole 48 KiB flush.
local qlQueued = false
local function readLines()
    qlQueued = false
    local id = currentMap()
    if not id then return end
    if id ~= reqMap then noteMap(id) return end
    local ok, lines = CALL(function() return C_QuestLine.GetAvailableQuestLines(id) end)
    if not ok or type(lines) ~= "table" then return end        -- no usable answer: keep the last
    local okB, n, list = pcall(buildAvail, lines)
    if not okB then return end
    local cached = availCache[id]
    if n == 0 and not (cached and cached.n == 0) then
        if heldEmpty ~= id then
            -- the baseline is the request count at the READ, not at the stray's arrival: a request for
            -- this map can go out between the two, and an older answer for the OTHER map still in flight
            -- would otherwise count as its answer (a border flicker blanked the markers, round-3 review)
            heldEmpty, heldReqN = id, reqN
            -- Ask again, unless a request is on its way already (it goes out after this hold, so
            -- its answer counts) or the cap leaves the re-ask to the minute's refresh.
            if not reqQueued and heldMayAsk(id) then requestSoon() end
            return
        end
        if evReqN <= heldReqN then return end   -- not an answer to a later ask: still held
    end
    heldEmpty = nil
    local key = WC.encode(list)
    local shipped = cached and cached.key or "[]"
    cacheStore(id, n, list, key)
    if key ~= shipped and not zoneSnapshotDue(id) then snapshotSoon("questlines") end
end

-- The callback is made once, here: a QUESTLINE_UPDATE burst allocates nothing and arms one timer.
-- Every event notes how many requests had gone out when it ARRIVED (see readLines): one upvalue
-- write. A burst read once carries its last event's count: if any came after a request, that did.
local function onQuestLines()
    evReqN = reqN
    if qlQueued then return end
    qlQueued = after(0, readLines)
end

-- TURN-INS. What the last full snapshot (or check) carried: which quests on which map were
-- ready, as a count, a sum and a sum of squares of their ids -- order-free and allocation-free.
local rdy = { map = nil, n = 0, sum = 0, sq = 0 }

local function readySignature(id)
    local n, sum, sq = 0, 0, 0
    local ok, qs = CALL(function() return C_QuestLog.GetQuestsOnMap(id) end)
    if ok and type(qs) == "table" then
        for _, q in ipairs(qs) do
            local qid = SN(function() return q.questID end)
            if qid and readyForTurnIn(qid) then
                n, sum, sq = n + 1, sum + qid, sq + qid * qid
            end
        end
    end
    return n, sum, sq
end

-- A quest becoming ready changes nothing on the action bar, so without this it would wait for
-- the 15 s heartbeat. The callbacks are made once, here: a QUEST_LOG_UPDATE storm allocates
-- nothing, and arms at most one timer per READY_GAP. The first event after a quiet spell is
-- checked on the next frame, so a turn-in shows up promptly.
local rdyQueued, rdyAt = false, -math.huge
local function checkReady()
    rdyQueued = false
    rdyAt = GetTime()
    local id = currentMap()
    if not id then return end
    local ok, n, sum, sq = pcall(readySignature, id)
    if not ok then return end
    if id == rdy.map and n == rdy.n and sum == rdy.sum and sq == rdy.sq then return end
    local sameMap = (id == rdy.map)
    rdy.map, rdy.n, rdy.sum, rdy.sq = id, n, sum, sq
    -- A MAP CHANGE this check saw before any snapshot of the new map did. With nothing ready on
    -- it there is no "?" to draw that the ticker's "zone" snapshot (or, where the ticker is
    -- blind, the heartbeat) will not carry anyway: adopt it as the baseline and flush nothing.
    if not sameMap and n == 0 then return end
    -- A map the ticker is about to snapshot: its "zone" snapshot carries these "?" (collectMap
    -- reads them again), so forcing one here would flush the same 48 KiB twice. The baseline is
    -- adopted all the same.
    if zoneSnapshotDue(id) then return end
    snapshotSoon("turnin")
end
local function onQuestLog()
    if rdyQueued then return end
    local wait = READY_GAP - (GetTime() - rdyAt)
    rdyQueued = after(wait > 0 and wait or 0, checkReady)
end

-- ---- WHO IS ASKING (map.me). The "!" layer comes from the app's bundled quest database, because
-- C_QuestLine.GetAvailableQuestLines answers 0 on this client (59 of 59 snapshots, 2026-09-28) and
-- the game exposes no "this NPC has a quest for you". The database needs to know who is asking:
-- level, race, class, what is in the quest log and what is already done. PROVEN on the device
-- 2026-09-28: IsQuestFlaggedCompleted / IsOnQuest / GetAllCompletedQuestIDs return real data.
--   me = { lvl, race, cls, g = the character's GUID, on = {ids}, done = {ids}? }
-- `done` can run to thousands of ids, so it is read and shipped only when it may have changed
-- (login, a turn-in) and otherwise every DONE_REFRESH seconds, so an app that started late still
-- gets it. The app keeps the last list it saw. `on` is at most 25 ids and rides every full snapshot.
local DONE_REFRESH = 300
local doneDirty, doneAt = true, -1e9
local function collectMe()
    local me = {
        lvl = SN(function() return UnitLevel("player") end),
        race = SN(function() return (select(3, UnitRace("player"))) end),
        cls = SN(function() return (select(3, UnitClass("player"))) end),
        -- the character (unique per character and realm): the app keeps the completed list PER CHARACTER by it (Quests' pick,
        -- 2026-10-07: a new character ran on the old one's list and lost its starting quests' "!")
        g = S(function() return UnitGUID("player") end),
    }
    local on = {}
    pcall(function()
        for i = 1, 60 do
            local q = C_QuestLog.GetQuestIDForLogIndex(i)
            if q == nil then break end
            if WC.isPlain(q) and type(q) == "number" and q > 0 then on[#on + 1] = q end
        end
    end)
    me.on = on
    local now = SN(function() return GetTime() end) or 0
    if doneDirty or now - doneAt >= DONE_REFRESH then
        local ok, t = pcall(function() return C_QuestLog.GetAllCompletedQuestIDs() end)
        if ok and type(t) == "table" then
            local done = {}
            for i = 1, #t do
                local q = t[i]
                if WC.isPlain(q) and type(q) == "number" then done[#done + 1] = q end
            end
            me.done = done
            doneDirty, doneAt = false, now
        end
    end
    return me
end
function WC.questDoneDirty() doneDirty = true end

-- ---------------------------------------------------------------- the quest-area tracer
-- Forever's OWN quests (ids 90000 and up) are in no offline source for their objective areas: the
-- server sends the shape to the client and no call hands it over. But the client will say whether
-- the player is INSIDE it: C_Minimap.IsInsideQuestBlob(questID), a plain boolean (minimap docs; the
-- game's own objective tracker asks it). Sampled with the player's position while walking, the
-- answers trace the real area from the user's own play (user 2026-09-29 14:40: "that sounds really
-- really good actually"); the app keeps the traced shape. Budget: at most one sample every
-- TRACE_EVERY s and only after TRACE_STEP yd of walking, only for Forever quests on THIS map that
-- are not ready to hand in, never in combat. Read-only: one getter per quest per sample.
local TRACE_MIN_ID = 90000       -- the classic quests ship with baked shapes (the app's quest_areas.json)
local TRACE_EVERY = 0.5          -- s between samples at least
local TRACE_STEP = 4             -- yd walked between samples at least
local TRACE_MAX = 25             -- quests asked per sample at most
local traceIds, traceMap = {}, nil
local traceAt, traceX, traceY = -1e9, nil, nil

-- collectMap hands over this map's quests (plain ids only)
local function traceNote(mapId, rows)
    local ids = {}
    for _, r in ipairs(rows) do
        local q = r.questID
        if type(q) == "number" and q >= TRACE_MIN_ID and not r.done and #ids < TRACE_MAX then
            ids[#ids + 1] = q
        end
    end
    traceIds, traceMap = ids, mapId
end

-- one sample, or nil: { {questID, 1|0}, ... } for the position update that carries wx / wy
local function traceSample(mapId, wx, wy)
    if not mapId or mapId ~= traceMap or #traceIds == 0 then return nil end
    if type(wx) ~= "number" or type(wy) ~= "number" then return nil end
    if InCombatLockdown() then return nil end
    local okc, fighting = CALL(UnitAffectingCombat, "player")
    if okc and fighting == true then return nil end
    local now = SN(GetTime) or 0
    if now - traceAt < TRACE_EVERY then return nil end
    if traceX and (wx - traceX) ^ 2 + (wy - traceY) ^ 2 < TRACE_STEP * TRACE_STEP then return nil end
    local isIn = C_Minimap and C_Minimap.IsInsideQuestBlob
    if type(isIn) ~= "function" then return nil end
    local out = {}
    for i = 1, #traceIds do
        local ok, v = CALL(isIn, traceIds[i])
        if ok and type(v) == "boolean" and WC.isPlain(v) then out[#out + 1] = { traceIds[i], v and 1 or 0 } end
    end
    traceAt, traceX, traceY = now, wx, wy
    if #out > 0 then return out end
end
WC.traceSample = traceSample          -- for the test harness only

-- ---------------------------------------------------------------- THE GUARD'S FLAG (gp1)
-- gp1 (the user, 2026-11-13: "when asking a guard for directions, it does not put the arrow and flag to what I am looking for on
-- our map"). A guard's directions make the SERVER hold one map flag (C_GossipInfo's gossip POI); the game's world map draws it
-- (GossipDataProviderMixin: on DYNAMIC_GOSSIP_POI_UPDATED, GetPoiForUiMapID(the map shown) -> ONE id -> GetPoiInfo -> one pin,
-- Interface/Minimap/POIIcons cut by C_Minimap.GetPOITextureCoords(textureIndex), 16 x 16) and its engine draws it on the minimap,
-- which DS Forever hides. So the map document carries it: map.gpoi = {m (the map it was read on), x, y, n (its name), id, tex
-- (textureIndex), tc = {x1, x2, y1, y2} (the game's own cut), hx / hy (carried to the player's map h when m is a parent)}.
-- No timer of ours: it is whatever the game holds at each snapshot (DYNAMIC_GOSSIP_POI_UPDATED asks for one), so it goes when the
-- game clears it. Plain values only (a secret answer is dropped); reads, never a write. In a table: the main chunk is at Lua 5.1's
-- 200-local limit. Harvest.lua's guard probe (/wcpoi) reads through WC.gpoi.read too.
WC.gpoi = { V = "gp2", UP = 6 }
-- 1e-5 of the map: an unchanged flag stays byte-identical across snapshots
function WC.gpoi.r5(v) return v and math.floor(v * 100000 + 0.5) / 100000 end

-- the flag on map [m]: ok (the call ran), what it returned, and the pins read {id, name, x, y, tex} (plain values only; a pin
-- without a plain position is left out). MEASURED FROM THE BINARY: GetPoiForUiMapID returns ONE id, not a list.
function WC.gpoi.read(m)
    local ok, res = CALL(function() return C_GossipInfo.GetPoiForUiMapID(m) end)
    local ids = {}
    if ok and plainNum(res) then ids[1] = res
    elseif ok and type(res) == "table" and WC.isPlain(res) then for _, v in ipairs(res) do if plainNum(v) then ids[#ids + 1] = v end end end
    local pins = {}
    for _, poiID in ipairs(ids) do
        local oki, info = CALL(function() return C_GossipInfo.GetPoiInfo(m, poiID) end)
        if oki and type(info) == "table" and WC.isPlain(info) then
            local px, py
            local okxy, a, b = CALL(function() return info.position:GetXY() end)
            if okxy then px, py = plainNum(a), plainNum(b) end
            if not (px and py) then
                px = plainNum(SN(function() return info.position and info.position.x end))
                py = plainNum(SN(function() return info.position and info.position.y end))
            end
            if px and py then
                pins[#pins + 1] = { id = poiID, name = WC.plainStr(S(function() return info.name end)),
                                    x = WC.gpoi.r5(px), y = WC.gpoi.r5(py), tex = plainNum(SN(function() return info.textureIndex end)) }
            end
        end
    end
    return ok, res, pins
end

-- map.gpoi for the player's map [id]: read there, else on its parent maps (the game's map asks whatever map it shows; opened, that
-- is the player's), the first answer kept
function WC.gpoi.collect(id, out)
    local pid = plainNum(id)
    if not pid or not (C_GossipInfo and type(C_GossipInfo.GetPoiForUiMapID) == "function") then return end
    local m, pin = pid, nil
    for _ = 0, WC.gpoi.UP do
        local _, _, pins = WC.gpoi.read(m)
        pin = pins[1]
        if pin then break end
        m = parentMap(m)
        if not m or m == 0 then return end
    end
    if not pin then return end
    local g = { m = m, x = pin.x, y = pin.y, n = pin.name, id = plainNum(pin.id), tex = pin.tex }
    if m ~= pid then
        local hx, hy = mapToMap(m, pin.x, pin.y, pid)
        -- h: the map hx / hy are on (a position tick can change the document's mapID before the next snapshot: gp2)
        if hx then g.hx, g.hy, g.h = WC.gpoi.r5(hx), WC.gpoi.r5(hy), pid end
    end
    if pin.tex and C_Minimap and type(C_Minimap.GetPOITextureCoords) == "function" then
        local okT, a, b, c, d = CALL(function() return C_Minimap.GetPOITextureCoords(pin.tex) end)
        a, b, c, d = plainNum(a), plainNum(b), plainNum(c), plainNum(d)
        if okT and a and b and c and d then g.tc = { a, b, c, d } end
    end
    out.gpoi = g
end

function WC.collectMap()
    local id = mapID()
    if not id then
        fullMap = nil                   -- this snapshot carried no map (see zoneSnapshotDue)
        return { ok = false }
    end

    local x, y = playerXY(id)
    local out = {
        mapID = id,
        x = x, y = y,
        facing = SN(GetPlayerFacing),          -- radians; the radar rotates with this
        zone = S(GetZoneText),
        subzone = S(GetSubZoneText),
        viewRadius = SN(function() return C_Minimap.GetViewRadius() end),
        superTracked = superTrackedQuest(),
        me = collectMe(),
        minimapHidden = (hiddenFrame ~= nil),
        quests = {}, pois = {}, taxi = {}, vignettes = {},
    }
    deathFields(plainNum(id) or id, out)        -- THE CORPSE: ghost, corpse {x, y, src}, minimapPeek
    -- indoors rides on the POSITION tick too, but that tick emits only when the position key
    -- changes -- so a player standing still inside a building never sends it, and the app,
    -- which had only the heartbeat snapshot to go on, framed as if they were outdoors. Put it
    -- on the full snapshot as well so standing still is not a blind spot.
    local okI2, ind2 = CALL(IsIndoors)
    if okI2 then out.indoors = ind2 and true or false end
    local okN2, inst2 = CALL(IsInInstance)
    if okN2 then out.inst = inst2 and true or false end

    -- THE ZONE RECT, and the player's WORLD position.
    -- This is what lets the app place the bundled service-POI dataset, which ships WORLD
    -- coordinates. Five numbers replace a 3.3.5a-areaId-to-uiMapID mapping table that does not
    -- exist anywhere on this machine: a POI belongs on this map exactly when its world position
    -- is inside this map's world rect, so containment IS the zone test.
    -- Read from the LIVE client, so it is correct for whatever map art this build ships -- an
    -- offline-baked rect would silently drift if Blizzard ever re-cut the art.
    local rect = WC.zoneRect(id)
    if rect then
        out.rect = { c = rect.continent, t = rect.top, b = rect.bottom,
                     l = rect.left, r = rect.right }
    end
    -- World position too: distances belong in world space. Zone maps are exactly 3:2, so a
    -- distance measured in 0..1 is wrong by up to 50% depending on bearing, and a range ring
    -- drawn there is an ellipse on the ground.
    local okw, wx, wy, wz, wcont = CALL(UnitPosition, "player")
    if okw then
        out.cont = (type(wcont) == "number" and WC.isPlain(wcont)) and wcont or nil     -- the continent (UnitPosition's instance id)
        out.wx = (type(wx) == "number" and WC.isPlain(wx)) and wx or nil
        out.wy = (type(wy) == "number" and WC.isPlain(wy)) and wy or nil
        out.wz = (type(wz) == "number" and WC.isPlain(wz)) and wz or nil
    end
    -- on a flight (b-route-city-exits): a map crossed in the air is no way out on foot, so the app learns no exit from it
    local okt, onTaxi = CALL(UnitOnTaxi, "player")
    out.onTaxi = (okt and onTaxi == true) and 1 or 0     -- NOT `taxi`: that key is this document's list of flight nodes
    -- Services the player has actually interacted with here. Authoritative, unlike the bundle.
    out.svc = WC.collectServices and WC.collectServices(id) or nil

    -- THE SELF TEST, carried on every full snapshot.
    -- Round-trips the player's own UnitPosition through the rect and compares against the
    -- client's own GetPlayerMapPosition. It catches a mirrored or transposed map the moment the
    -- player enters the zone, which eyeballing a landmark cannot: Innkeeper Farley transposed is
    -- 65.8/43.8 instead of 43.8/65.8 and is still inside Elwynn, still next to a road.
    -- The app SUPPRESSES the bundled layer when this fails, because a displaced pin that looks
    -- confident is worse than no pin.
    if WC.checkCoords then
        local chk = WC.checkCoords()
        if chk then
            out.chk = { ok = chk.ok and 1 or 0,
                        e = type(chk.errYards) == "number" and math.floor(chk.errYards + 0.5) or nil,
                        why = chk.why }
        end
    end

    -- quest objectives on this map, with live distance
    local plainId = plainNum(id)
    local rn, rsum, rsq = 0, 0, 0
    local okq, qs = CALL(function() return C_QuestLog.GetQuestsOnMap(id) end)
    if okq and type(qs) == "table" then
        for _, q in ipairs(qs) do
            local qid = SN(function() return q.questID end)
            local row = {
                questID = qid,
                x = SN(function() return q.x end),
                y = SN(function() return q.y end),
            }
            if qid then
                row.title = S(function() return C_QuestLog.GetTitleForQuestID(qid) end)
                local okd, d = CALL(function() return C_QuestLog.GetDistanceSqToQuest(qid) end)
                if okd and type(d) == "number" then row.dist = math.floor(math.sqrt(d)) end
                -- READY TO HAND IN: done, and where on THIS map. The waypoint is asked only for
                -- a ready quest, and kept only when it is on the map (0..1); else the app uses x/y.
                if readyForTurnIn(qid) then
                    row.done = true
                    rn, rsum, rsq = rn + 1, rsum + qid, rsq + qid * qid
                    local okw, wx, wy = CALL(function()
                        return C_QuestLog.GetNextWaypointForMap(qid, id)
                    end)
                    if okw then
                        wx, wy = plainNum(wx), plainNum(wy)
                        if onMap01(wx, wy) then row.tx, row.ty = wx, wy end
                    end
                end
            end
            out.quests[#out.quests + 1] = row
        end
    end
    -- THE FOCUSED QUEST'S WAY when it is not on this map (the user, 2026-09-29: "the focused quest
    -- arrow on the mini map"). On this map the app points at the quest's own row; off it, the
    -- game's next waypoint FOR this map (a road out, a portal) is what its own minimap arrow
    -- follows. Kept even outside 0..1: an arrow needs only the direction.
    if out.superTracked and out.superTracked > 0 and plainId then
        local st, onThis = out.superTracked, false
        for _, r in ipairs(out.quests) do if r.questID == st then onThis = true; break end end
        if not onThis then
            local okw, wx, wy = CALL(function() return C_QuestLog.GetNextWaypointForMap(st, id) end)
            if okw then
                wx, wy = plainNum(wx), plainNum(wy)
                if wx and wy then out.stWay = { x = wx, y = wy } end
            end
        end
    end
    -- QuestTrail's planned path, when its API gives one (b-route-questtrail; the arrow itself rides every position tick)
    local okQP, qpath = pcall(WC.qtrailPath)
    if okQP and qpath then out.qtrailPath = qpath end
    -- THE MAP PIN (the Map room's waypoint, 2026-10-07): the game's own user waypoint, wherever it was placed (the game's map,
    -- the Map room), so the room and Home draw the pin the game holds. uwp = {m = its map, x, y, st = 1 while super-tracked}.
    local okU, wp = CALL(function() return C_Map.GetUserWaypoint() end)
    if okU and type(wp) == "table" then
        local okP, wm, wx, wy = CALL(function() return wp.uiMapID, wp.position:GetXY() end)
        wm, wx, wy = plainNum(okP and wm or nil), plainNum(wx), plainNum(wy)
        if wm and wx and wy then
            out.uwp = { m = wm, x = wx, y = wy }
            if WC.routeWp and WC.routeWp.active then out.uwp.ours = 1 end      -- the route's pin, not the player's own
            local okS, st = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
            if okS and type(st) == "boolean" and WC.isPlain(st) and st then out.uwp.st = 1 end   -- proven plain first
        end
    end
    out.mpo = WC.mmp and WC.mmp.opt or nil              -- mp3: the options taken (sparkles = 4), for the app to re-send after a reload
    -- THE GUARD'S FLAG (gp1): the gossip POI the game holds now, for Home's map, the Map room and the arrow (see WC.gpoi)
    pcall(WC.gpoi.collect, id, out)
    if plainId then traceNote(plainId, out.quests) end   -- the quest-area tracer's list
    -- This snapshot now carries this readiness, so the QUEST_LOG_UPDATE check need not.
    if plainId then rdy.map, rdy.n, rdy.sum, rdy.sq = plainId, rn, rsum, rsq end

    -- AVAILABLE quests: whatever the cache holds for THIS map, shipped at once (so the "zone"
    -- snapshot of a map walked back into already has its markers). Seeing a new map (or a stale
    -- answer) still asks; the answer arrives as QUESTLINE_UPDATE and forces its own snapshot
    -- only when it differs from what this map last shipped.
    out.availN = -1
    if plainId then
        noteMap(plainId)
        local cached = availCache[plainId]
        if cached then
            cacheTouch(plainId)
            out.availN = cached.n
            if #cached.list > 0 then out.avail = cached.list end
        end
    end

    -- area points of interest
    local okp, ps = CALL(function() return C_AreaPoiInfo.GetAreaPOIForMap(id) end)
    if okp and type(ps) == "table" then
        for _, poiID in ipairs(ps) do
            local oki, info = CALL(function() return C_AreaPoiInfo.GetAreaPOIInfo(id, poiID) end)
            if oki and type(info) == "table" then
                out.pois[#out.pois + 1] = {
                    id = SN(function() return poiID end),
                    name = S(function() return info.name end),
                    x = SN(function() return info.position and info.position.x end),
                    y = SN(function() return info.position and info.position.y end),
                    atlas = S(function() return info.atlasName end),
                }
            end
        end
    end

    -- Flight points.
    -- MEASURED: GetTaxiNodesForMap returns CONTINENT-WIDE nodes, not just this map's. In
    -- Elwynn Forest it returned ~40 nodes spanning all of the Eastern Kingdoms, with
    -- coordinates well outside 0..1 (y = -4.41, x = 1.98) -- which bloated one snapshot to
    -- five fragments. Only nodes that actually fall on THIS map belong on the radar.
    local okt, ts = CALL(function() return C_TaxiMap.GetTaxiNodesForMap(id) end)
    if okt and type(ts) == "table" then
        -- THE KNOWN FLIGHT POINTS of the whole continent, in THIS map's coordinates (outside 0..1 for the other zones' nodes), for
        -- the app's flight suggestion (the user, 2026-10-07: "if the quest was far or another zone ... a marker to a flight master";
        -- their picks: the edge arrow wears the step's icon, a flight only when clearly faster). Known = isUndiscovered is a plain
        -- false (MapTaxiNodeInfo on this build; the rows carry no state); the player's own faction or neutral when it can tell.
        -- -> fly = {{x, y}, ...} (4 decimals), at most 60; a node with a secret or missing field is left out.
        local okf, fg = CALL(function() return UnitFactionGroup("player") end)
        local mine = (okf and type(fg) == "string" and WC.isPlain(fg)) and ({ Alliance = 2, Horde = 1 })[fg] or nil
        -- the character's faction for the app's rides (b-route-faction: a ride from or to a hostile town is skipped)
        if mine then out.fac = fg end
        out.fly = {}
        for _, n in ipairs(ts) do
            local fx = SN(function() return n.position and n.position.x end)
            local fy = SN(function() return n.position and n.position.y end)
            local oku, und = CALL(function() return n.isUndiscovered end)
            local fac = SN(function() return n.faction end)
            if fx and fy and oku and type(und) == "boolean" and WC.isPlain(und) and und == false
                and (mine == nil or fac == nil or fac == 0 or fac == mine) and #out.fly < 60 then
                -- id: the node's own id (b-route-unknown-taxi: the app flies only between nodes a flight master showed connected)
                -- name: the node's own words, for the cursor line's "Flight to <name>" (the agreed route design, 2026-10-16)
                out.fly[#out.fly + 1] = { x = math.floor(fx * 10000 + 0.5) / 10000, y = math.floor(fy * 10000 + 0.5) / 10000,
                                          id = SN(function() return n.nodeID end),
                                          name = (function() local v = S(function() return n.name end)
                                              if type(v) == "string" and v ~= WC.ABSENT and v ~= WC.THREW then return v end end)() }
            end
        end
        for _, n in ipairs(ts) do
            local nx = SN(function() return n.position and n.position.x end)
            local ny = SN(function() return n.position and n.position.y end)
            if nx and ny and nx >= 0 and nx <= 1 and ny >= 0 and ny <= 1 then
                out.taxi[#out.taxi + 1] = {
                    name = S(function() return n.name end),
                    x = nx, y = ny,
                    state = SN(function() return n.state end),
                    -- probe (b-route-transports, 2026-10-16): does the game mark a boat / zeppelin / tram node? (read only)
                    kit = WC.plainStr(S(function() return n.textureKit end)),   -- absent: left out (test20 sent the absent marker)
                    sp = SN(function() return n.useSpecialIcon and 1 or 0 end),
                }
            end
        end
    end

    -- vignettes: rares, treasure, events
    local okv, vs = CALL(function() return C_VignetteInfo.GetVignettes() end)
    if okv and type(vs) == "table" then
        for _, guid in ipairs(vs) do
            local oki, info = CALL(function() return C_VignetteInfo.GetVignetteInfo(guid) end)
            local okp2, pos = CALL(function() return C_VignetteInfo.GetVignettePosition(guid, id) end)
            local row = { name = oki and type(info) == "table" and S(function() return info.name end) or nil }
            if okp2 and pos then
                row.x = SN(function() return pos.x end)
                row.y = SN(function() return pos.y end)
            end
            out.vignettes[#out.vignettes + 1] = row
        end
    end

    -- probe (b-route-transports; the user, 2026-10-16: "Read them from the game"): the map's links to other maps
    -- (C_Map.GetMapLinksForMap, in this client's binary; boats / zeppelins / the tram are expected here if anywhere).
    -- Reads only; at most 20 rows; a missing API leaves links absent.
    local okl, ls = CALL(function() return C_Map.GetMapLinksForMap(id) end)
    if okl and type(ls) == "table" then
        out.links = {}
        for _, l in ipairs(ls) do
            if #out.links >= 20 then break end
            out.links[#out.links + 1] = {
                name = WC.plainStr(S(function() return l.name end)),
                atlas = WC.plainStr(S(function() return l.atlasName end)),
                to = SN(function() return l.linkedUiMapID end),
                x = SN(function() return l.position and l.position.x end),
                y = SN(function() return l.position and l.position.y end),
            }
        end
    end

    -- DUNGEON AND RAID ENTRANCES on this map, the game's own (b-dungeon-entrances; the user, 2026-10-17, from OpenMap's list: the
    -- game files are the source): C_Map.GetDungeonEntrancesForMap, read only. dent = {{n, x, y, j}} (j the journal instance), <= 30
    local okD, ents = CALL(function() return C_Map.GetDungeonEntrancesForMap(id) end)
    if okD and type(ents) == "table" then
        out.dent = {}
        for _, e in ipairs(ents) do
            if #out.dent >= 30 then break end
            local ex = SN(function() return e.position and e.position.x end)
            local ey = SN(function() return e.position and e.position.y end)
            if ex and ey then
                out.dent[#out.dent + 1] = { n = WC.plainStr(S(function() return e.name end)), x = math.floor(ex * 10000 + 0.5) / 10000,
                                            y = math.floor(ey * 10000 + 0.5) / 10000, j = SN(function() return e.journalInstanceID end) }
            end
        end
    end

    out.track = trackingState()          -- Find Herbs / Minerals / Treasure on or off (see trackingState)
    -- the hidden minimap at the last re-assert (WC.mmHide; absent = shown): the mask and the icon scale taken (1 / 0), the frame
    if hiddenFrame and not peek then
        out.mmk, out.mmi, out.mmf, out.mmg = WC.mmHide.k and 1 or 0, WC.mmHide.i and 1 or 0, hiddenFrame, WC.mmHide.g
        out.mmpb, out.mmv = WC.mmHide.counts(), WC.mmHide.V          -- mh1: the put-backs so far (WC.mmHide.onSet)
    end

    out.ok = true
    fullMap = plainId                   -- the map this snapshot carries (see zoneSnapshotDue)
    return out
end

-- ---------------------------------------------------------------- the object beside the player
-- The user's pick (2026-09-29 13:58): the minimap's ore / herb / chest dots cannot be read (they
-- are drawn by the engine, measured with the minimap probe), so the map marks the node the player
-- is STANDING NEXT TO. The game names the object in front of the player: its "soft interact"
-- target, unit token "softinteract". This build has it (unitdocumentation: UnitTokenType
-- SoftInteract, event PLAYER_SOFT_INTERACT_CHANGED) and the Controller UI turns it on by itself:
-- Blizzard_Gamepad sets the temp CVars SoftTargetInteract 1, SoftTargetInteractRange 20 and
-- SoftTargetIconGameObject 1 whenever the gamepad is the input. With keyboard and mouse it is
-- Options > Controls > "Enable Interact Key". THIS FILE NEVER SETS A CVAR.
-- Read-only: Unit* getters, plus SetUnitCursorTexture on a texture of our own -- the very call
-- the Controller UI makes to choose its Interact button's icon. The icon it picks IS the kind:
-- the mining pick, the herb glove, the loot bag... so no database says what a node is.
-- Position: the game gives none for an object (UnitPosition answers for group members; it is
-- tried and reported anyway). "In interact range" means the player is beside it, so the app
-- puts the mark where the player stands.
-- Identity rules (secretpredicates): name and GUID go secret when "the unit isn't player-
-- controlled or in the party/raid" -- MEASURED plain for a creature target out of combat on
-- 2026-09-25, unmeasured for an object. Every value passes S()/isPlain; a secret is dropped and
-- flagged (sec = true), never sent.
local CURSOR_KIND = {
    mine = "ore", gatherherbs = "herb", lootall = "loot", pickup = "loot", picklock = "lock",
    questinteract = "quest", interact = "use", fishing = "fish", fishingcursor = "fish",
    skin = "skin", skinalliance = "skin", skinhorde = "skin", engineerskin = "skin",
}
-- the same files by fileDataID (GetTexture answers with an id once a texture is set by id)
local CURSOR_FID = {
    [131025] = "mine", [131052] = "unablemine", [131018] = "gatherherbs", [131045] = "unablegatherherbs",
    [131023] = "lootall", [131050] = "unablelootall", [131027] = "pickup", [131054] = "unablepickup",
    [131026] = "picklock", [131053] = "unablepicklock", [1006596] = "questinteract",
    [1006597] = "unablequestinteract", [131021] = "interact", [131048] = "unableinteract",
    [303902] = "fishing", [303903] = "unablefishing", [252300] = "fishingcursor",
    [131035] = "skin", [131062] = "unableskin", [131036] = "skinalliance", [131063] = "unableskinalliance",
    [131037] = "skinhorde", [131064] = "unableskinhorde", [235498] = "engineerskin",
    [235501] = "unableengineerskin",
}

local softTex                           -- our own texture, never shown: SetUnitCursorTexture's target
local function softTexture()
    if softTex == nil then
        softTex = false
        local okF, f = CALL(CreateFrame, "Frame")
        if okF and f then
            local okT, t = CALL(function() return f:CreateTexture() end)
            if okT and t then softTex = t end
        end
    end
    return softTex or nil
end

-- a plain boolean or nil (a secret boolean must never reach an `if`)
local function plainBool(fn, ...)
    local ok, v = CALL(fn, ...)
    if ok and type(v) == "boolean" and WC.isPlain(v) then return v end
end
-- a plain non-sentinel string or nil, and whether it was secret
local function plainStr(fn, ...)
    local v = S(fn, ...)
    if v == WC.SECRET then return nil, true end
    if type(v) ~= "string" or v == WC.ABSENT or v == WC.THREW or v == "" then return nil end
    return v
end

-- the cursor the game would show for the soft-interact target -> "mine", "unablegatherherbs"...
local function softCursor()
    local t = softTexture()
    if not t then return nil end
    local ok, has = CALL(SetUnitCursorTexture, t, "softinteract", nil, nil, false)
    if not ok or has ~= true then return nil end
    local v = S(function() return t:GetTexture() end)
    if type(v) == "number" then return CURSOR_FID[v] or ("fid" .. v) end
    if type(v) == "string" and v ~= WC.SECRET and v ~= WC.ABSENT and v ~= WC.THREW then
        return (v:lower():gsub("\\", "/"):match("([^/]+)$") or v):gsub("%.blp$", "")
    end
end

-- The soft-interact target, or nil when there is none. Called from collectPos (10 Hz).
function WC.collectSoft()
    local exists = plainBool(UnitExists, "softinteract")
    local isGO = plainBool(UnitIsGameObject, "softinteract")
    if not exists and not isGO then return nil end
    local out = { go = isGO and true or false }
    local guid, gSec = plainStr(UnitGUID, "softinteract")
    if guid then
        local kind, entry, spawn = guid:match("^(%a+)%-%d+%-%d+%-%d+%-%d+%-(%d+)%-(%x+)$")
        out.t, out.e, out.s = kind, tonumber(entry), spawn
    end
    local name, nSec = plainStr(UnitName, "softinteract")
    out.n = name
    if gSec or nSec then out.sec = true end
    local cur = softCursor()
    if cur then
        out.cur = cur
        local base = cur:gsub("^unable", "")
        out.k = CURSOR_KIND[base]
        if base ~= cur then out.u = true end        -- the game's "Unable..." icon: too far, or no skill
    end
    out.r = plainBool(UnitIsInInteractRange, "softinteract")
    out.l = plainBool(UnitHasLootInteraction, "softinteract")
    local okw, wx, wy = CALL(UnitPosition, "softinteract")
    if okw and type(wx) == "number" and type(wy) == "number" and WC.isPlain(wx) and WC.isPlain(wy) then
        out.wx, out.wy = wx, wy
    end
    return out
end

-- what the movement ticker compares, so a new target or a step into range is sent while standing
function WC.softKey(s)
    if not s then return "" end
    return tostring(s.s or s.n or "?") .. "|" .. tostring(s.cur) .. "|" .. tostring(s.r)
end

-- Cheap position-only payload for the movement ticker. Deliberately does NOT re-walk quests,
-- POIs or taxi nodes: those change rarely, and re-sending them at 4 Hz would be most of the
-- byte budget for no benefit.
function WC.collectPos()
    local id = mapID()
    if not id then return nil end
    local x, y = playerXY(id)
    if not x then return nil end
    tickMap = plainNum(id)              -- the ticker takes this tick: it has seen this map
    local out = {
        mapID = id, x = x, y = y,
        facing = SN(GetPlayerFacing),
        zone = S(GetZoneText),
        subzone = S(GetSubZoneText),
    }
    -- the object beside the player (see collectSoft); pcall'd so it can never cost the position
    local okS, soft = pcall(WC.collectSoft)
    if okS and soft then out.soft = soft end
    -- INDOORS drives the app's auto-framing: inside a cave or a building the useful view is a
    -- tight local one, not the whole zone. Both calls are present in this build's binary.
    -- IsIndoors is the client's own roof test, the same one that governs mounting, so it is
    -- true in buildings AND in most caves; it is cheap enough for the 0.1 s ticker.
    local okI, ind = CALL(IsIndoors)
    if okI then out.indoors = ind and true or false end
    local okN, inInst = CALL(IsInInstance)
    if okN then out.inst = inInst and true or false end
    -- World position on the cheap update too. The app needs it to measure distance to bundled
    -- POIs in YARDS; it can invert the normalised position through the rect instead, but sending
    -- the real numbers is exact and, per Sink.lua, extra bytes make the push FASTER not slower.
    -- wz (height) too: indoors it is the ONLY thing that says which FLOOR you are on, and a
    -- two-storey building drawn on the wrong floor is worse than no floorplan at all.
    local okw, wx, wy, wz, wcont = CALL(UnitPosition, "player")
    if okw then
        if type(wx) == "number" and WC.isPlain(wx) then out.wx = wx end
        if type(wy) == "number" and WC.isPlain(wy) then out.wy = wy end
        if type(wcont) == "number" and WC.isPlain(wcont) then out.cont = wcont end
    end
    -- the learner's two other words on the cheap tick too (b-learn-exits): on a flight, and (above) the continent
    local okt2, onTaxi2 = CALL(UnitOnTaxi, "player")
    out.onTaxi = (okt2 and onTaxi2 == true) and 1 or 0   -- NOT `taxi` (the full document's flight-node list)
    -- the quest-area tracer rides the position it was taken at (see traceSample)
    local okQ, qb = pcall(traceSample, plainNum(id), out.wx, out.wy)
    if okQ and qb then out.qb = qb end
    -- QuestTrail's arrow, read (b-route-questtrail; absent = QuestTrail not there or its arrow hidden)
    local okT, qt = pcall(WC.qtrailRead)
    if okT and qt then out.qtrail = qt end
    -- the group's members (b-group-map), once a second at most: absent between, grpN = 0 for 5 reads on leaving the group (issue #30)
    local okG, grp, grpN = pcall(WC.grpRead)
    if okG and grpN then out.grpN = grpN; out.grp = grp end
    -- NO HEIGHT IS AVAILABLE. Measured: UnitPosition returns 4 values here and the third
    -- (posZ) is 0 while the player stands ~56 yd up -- Blizzard zeroed it years ago. There is
    -- no other Lua source for player height, so the app CANNOT pick a floor by altitude; it
    -- matches the building footprint and lets the player cycle floors.
    return out
end

-- ---------------------------------------------------------------- the map-menu probe (read-only, once a session)
-- The user, 2026-10-07: "We also really need to make the actual in game map menu for the map room." Before the room mirrors the
-- game's world map window, this says what THIS client's map window really has. It only READS: which of the game's "Show:" map
-- filters exist here (their CVars, read, never set), the game rules that switch the pin / filter / maximize buttons off, whether the
-- window's parts and its open / close buttons exist (Interact: the game's controller radial opens the map with QuestLogMicroButton;
-- the close is WorldMapFrame.BorderFrame.CloseButton), and whether a waypoint may be set on the player's map. Nothing is shown,
-- hidden, clicked or called on a Blizzard frame. One {"type":"mapmenuprobe"} ~10 s after the first world entry of a session.
local MAPMENU_CVARS = { "questPOI", "showQuestLevel", "showQuestDifficultyColor", "showDungeonEntrancesOnMap", "trivialQuests",
    "contentTrackingFilter", "digSites", "showTamers", "showDelveEntrancesOnMap", "questPOIWQ", "questPOILocalStory",
    "showAccountCompletedQuests", "dragonRidingRacesFilter" }
local MAPMENU_RULES = { "WorldMapTrackingPinDisabled", "WorldMapTrackingOptionsDisabled", "MaximizeWorldMapDisabled" }

local function plainFlag(ok, v)        -- 1 / 0 for a plain boolean, -1 for anything else (missing, secret, an error)
    if ok and type(v) == "boolean" and WC.isPlain(v) then return v and 1 or 0 end
    return -1
end

local function hasField(t, ...)       -- does t.a.b... exist? (a read only: indexing a Blizzard table taints nothing)
    local keys = { ... }                -- Lua 5.1: the varargs cannot be used inside the closure below
    local ok, v = CALL(function()
        local cur = t
        for _, k in ipairs(keys) do
            if type(cur) ~= "table" then return nil end
            cur = cur[k]
        end
        return cur
    end)
    return (ok and v ~= nil) and 1 or 0
end

local function mapMenuProbe()
    local out = { type = "mapmenuprobe", v = "mm1", cvars = {}, rules = {} }
    for _, name in ipairs(MAPMENU_CVARS) do
        local ok, info = CALL(function() return C_CVar.GetCVarInfo(name) end)
        if ok and info ~= nil then out.cvars[name] = plainFlag(CALL(function() return C_CVar.GetCVarBool(name) end)) end
    end
    for _, r in ipairs(MAPMENU_RULES) do
        out.rules[r] = plainFlag(CALL(function() return C_GameRules.IsGameRuleActive(Enum.GameRule[r]) end))
    end
    local wm = _G.WorldMapFrame
    out.frames = {
        worldMap = wm ~= nil and 1 or 0,
        navBar = hasField(wm, "NavBar"),
        pinButton = hasField(wm, "WorldMapTrackingPinButton"),
        filterButton = hasField(wm, "WorldMapTrackingOptionsButton"),
        sidePanelToggle = hasField(wm, "SidePanelToggle"),
        closeButton = hasField(wm, "BorderFrame", "CloseButton"),
        questLogMicroButton = _G.QuestLogMicroButton ~= nil and 1 or 0,
        miniMapWorldMapButton = _G.MiniMapWorldMapButton ~= nil and 1 or 0,
    }
    out.maximized = plainFlag(CALL(function() return wm and wm.isMaximized end))
    local id = currentMap()
    if id then
        out.mapID = id
        out.waypointHere = plainFlag(CALL(function() return C_Map.CanSetUserWaypointOnMap(id) end))
    end
    return out
end
WC.mapMenuProbe = mapMenuProbe

local mapMenuProbed = false
local function mapMenuProbeOnce()
    if mapMenuProbed then return end
    mapMenuProbed = true
    CALL(function()
        C_Timer.After(10, function() pcall(function() WC.send(WC.encode(mapMenuProbe())) end) end)
    end)
end

-- ---------------------------------------------------------------- the Map room's world map: exploration, zone rects, levels
-- The user, 2026-10-07: the Map room works like the game's own world map, on "the normal zone maps", and unexplored areas
-- "Like the game: only what I've explored". The app holds the painted art (a base parchment + one picture per WorldMapOverlay)
-- and draws an overlay only when THIS character has explored it: C_MapExplorationInfo.GetExploredMapTextures(map) answers
-- with the explored overlays' tile fileDataIDs, and the app matches an overlay by its FIRST tile fdid. For the continent view
-- the doc also carries each map's rect on its parent (C_Map.GetMapRectOnMap) and its level range (C_Map.GetMapLevels).
-- {"type":"mapexpl", all = true, maps = {[id] = {e = {fid...}, r = {minX, maxX, minY, maxY}, p = parent, lv = {min, max}}}}
-- once a session ~15 s after the first world entry (MAPEXPL_PER_TICK maps a tick, so no frame does the whole sweep), and
-- {all = false, maps = {[current] = ...}} again on MAP_EXPLORATION_UPDATED. Reads only; no Blizzard frame is touched.
local MAPEXPL_MAPS = { 947, 1411, 1412, 1413, 1414, 1415, 1416, 1417, 1418, 1419, 1420, 1421, 1422, 1423, 1424, 1425, 1426,
    1427, 1428, 1429, 1430, 1431, 1432, 1433, 1434, 1435, 1436, 1437, 1438, 1439, 1440, 1441, 1442, 1443, 1444, 1445, 1446, 1447,
    1448, 1449, 1450, 1451, 1452, 1453, 1454, 1455, 1456, 1457, 1458, 1459, 1460, 1461, 1463, 1464, 2482, 2521, 2524, 2548, 2652,
    2665 }        -- the maps the app's art set has (60; built from the client's own map art)
local MAPEXPL_PER_TICK = 10

local function mapExplOne(id)
    local row = {}
    local okE, expl = CALL(function() return C_MapExplorationInfo.GetExploredMapTextures(id) end)
    if okE and type(expl) == "table" then
        local e = {}
        for i = 1, #expl do
            local okF, first = CALL(function() return expl[i].fileDataIDs[1] end)
            local v = plainNum(okF and first or nil)
            if v then e[#e + 1] = v end
        end
        row.e = e
    end
    local okI, parent = CALL(function() return C_Map.GetMapInfo(id).parentMapID end)
    local par = plainNum(okI and parent or nil)
    if par and par > 0 then
        row.p = par
        local okR, a, b, c, d = CALL(function() return C_Map.GetMapRectOnMap(id, par) end)
        a, b, c, d = plainNum(a), plainNum(b), plainNum(c), plainNum(d)
        if okR and a and b and c and d then row.r = { a, b, c, d } end
    end
    local okL, lo, hi = CALL(function() return C_Map.GetMapLevels(id) end)
    lo, hi = plainNum(lo), plainNum(hi)
    if okL and lo and hi then row.lv = { lo, hi } end
    return row
end
WC.mapExplOne = mapExplOne

local function sendMapExpl(all, maps)
    pcall(function() WC.send(WC.encode({ type = "mapexpl", v = "x1", all = all, maps = maps })) end)
end

-- THE ZONE HIGHLIGHTS (the Map room's continent view; UI Art's review + the user's yes to the pictures, 2026-10-07): on the world
-- map and a continent the game lights the zone under the cursor with that zone art's own highlight picture, drawn ADD at the box
-- C_Map.GetMapHighlightInfoAtPosition answers (the game's MapHighlightDataProvider: texCoord 0..texPct, size texture x/y and
-- top-left scrollChild x/y, all fractions of the map). The app has the pictures (by fileDataID); the BOX is the game's: a grid of
-- MAPHL_COLS x MAPHL_ROWS points over each map in MAPHL_MAPS, one grid row a tick, right after the mapexpl sweep, each picture's
-- placement kept once. {"type":"maphl", v = "h1", maps = {[id] = {{fid, atlas, texPctX, texPctY, texW, texH, x, y}, ...}}}
-- (atlas 0 when the game answers a file; a fid 0 + atlas name when it answers an atlas). Reads only; no Blizzard frame is touched.
local MAPHL_MAPS = { 947, 1414, 1415 }
local MAPHL_COLS, MAPHL_ROWS = 40, 27
local function r4(v)
    v = plainNum(v)
    return v and math.floor(v * 10000 + 0.5) / 10000
end
local function mapHlRow(id, j, seen, out)
    local y = (j - 0.5) / MAPHL_ROWS
    for i = 1, MAPHL_COLS do
        local x = (i - 0.5) / MAPHL_COLS
        local ok, fid, atlas, tpx, tpy, tx, ty, sx, sy = CALL(function() return C_Map.GetMapHighlightInfoAtPosition(id, x, y) end)
        if ok then
            fid = plainNum(fid) or 0
            local a = (type(atlas) == "string" and WC.isPlain(atlas) and atlas ~= "" and atlas) or plainNum(atlas) or 0
            local key = (fid > 0 and fid) or (a ~= 0 and ("a" .. tostring(a))) or nil
            if key and not seen[key] then
                local p = { fid, a, r4(tpx), r4(tpy), r4(tx), r4(ty), r4(sx), r4(sy) }
                if p[3] and p[4] and p[5] and p[6] and p[7] and p[8] then
                    seen[key] = true
                    out[#out + 1] = p
                end
            end
        end
    end
end
WC.mapHlRow = mapHlRow

local function mapHlSweep()
    local maps, m, j = {}, 1, 0
    local seen, out = {}, {}
    local function step()
        j = j + 1
        if j > MAPHL_ROWS then
            maps[tostring(MAPHL_MAPS[m])] = out
            m, j, seen, out = m + 1, 1, {}, {}
            if not MAPHL_MAPS[m] then
                pcall(function() WC.send(WC.encode({ type = "maphl", v = "h1", maps = maps })) end)
                return
            end
        end
        mapHlRow(MAPHL_MAPS[m], j, seen, out)
        CALL(function() C_Timer.After(0.05, step) end)
    end
    step()
end

-- THE QUESTS OF EVERY ZONE (the user, b101: "I dont really like that I cant see the quests on the map"). The map document carries the
-- quest markers of the map the player STANDS on only; the game's own map asks C_QuestLog.GetQuestsOnMap for whatever map it shows.
-- So the room gets them for every map of its art set but the world / continents: {"type":"mapquests", v = "q1",
-- maps = {[id] = {{q, x, y, t title, d = 1 ready, tx, ty its turn-in on this map}}}} (only maps with a quest; each doc is the whole set).
-- Once after the exploration sweep, then on the quest log's changes, coalesced (MQ_DELAY) and at most every MQ_EVERY seconds,
-- MQ_PER_TICK maps a tick. Reads only.
local MQ_SKIP = { [947] = true, [1414] = true, [1415] = true }
local MQ_PER_TICK, MQ_DELAY, MQ_EVERY = 10, 1.0, 5.0
local function mapQuestsOne(id)
    local out = {}
    local okq, qs = CALL(function() return C_QuestLog.GetQuestsOnMap(id) end)
    if not okq or type(qs) ~= "table" then return out end
    for _, q in ipairs(qs) do
        local qid = plainNum(SN(function() return q.questID end))
        local x, y = plainNum(SN(function() return q.x end)), plainNum(SN(function() return q.y end))
        if qid and x and y then
            local row = { q = qid, x = x, y = y }
            -- its title, so the room's quest panel has a row for every marker (UI Art: the panel and the markers are ONE list)
            local okT, t = CALL(function() return C_QuestLog.GetTitleForQuestID(qid) end)
            if okT and type(t) == "string" and WC.isPlain(t) and t ~= "" then row.t = t:sub(1, 60) end
            if readyForTurnIn(qid) then
                row.d = 1
                local okw, wx, wy = CALL(function() return C_QuestLog.GetNextWaypointForMap(qid, id) end)
                if okw then
                    wx, wy = plainNum(wx), plainNum(wy)
                    if onMap01(wx, wy) then row.tx, row.ty = wx, wy end
                end
            end
            out[#out + 1] = row
        end
    end
    return out
end
WC.mapQuestsOne = mapQuestsOne

local mq = { running = false, queued = false, lastAt = -1000 }
local mapQuestsSoon
local function mapQuestsSweep()
    if mq.running then mq.queued = true; return end
    mq.running, mq.queued = true, false
    mq.lastAt = (type(GetTime) == "function") and GetTime() or 0
    local maps, i = {}, 0
    local function step()
        for _ = 1, MQ_PER_TICK do
            i = i + 1
            local id = MAPEXPL_MAPS[i]
            if not id then
                pcall(function() WC.send(WC.encode({ type = "mapquests", v = "q1", maps = maps })) end)
                mq.running = false
                if mq.queued then mapQuestsSoon() end
                return
            end
            if not MQ_SKIP[id] then
                local rows = mapQuestsOne(id)
                if #rows > 0 then maps[tostring(id)] = rows end
            end
        end
        CALL(function() C_Timer.After(0.05, step) end)
    end
    step()
end
-- coalesced: one sweep MQ_DELAY after the first change, never sooner than MQ_EVERY after the last one
local mqTimer = false
mapQuestsSoon = function()
    if mqTimer then return end
    mqTimer = true
    local now = (type(GetTime) == "function") and GetTime() or 0
    local wait = math.max(MQ_DELAY, MQ_EVERY - (now - mq.lastAt))
    CALL(function() C_Timer.After(wait, function() mqTimer = false; mapQuestsSweep() end) end)
end
WC.mapQuestsSoon = mapQuestsSoon

local mapExplSwept = false
local function mapExplSweep()
    if mapExplSwept then return end
    mapExplSwept = true
    local maps, i = {}, 0
    local function step()
        for _ = 1, MAPEXPL_PER_TICK do
            i = i + 1
            local id = MAPEXPL_MAPS[i]
            if not id then
                sendMapExpl(true, maps)
                CALL(function() C_Timer.After(0.05, mapHlSweep) end)      -- then the zone highlights' boxes
                mapQuestsSoon()                                            -- and every zone's quests
                return
            end
            maps[tostring(id)] = mapExplOne(id)
        end
        CALL(function() C_Timer.After(0.05, step) end)
    end
    CALL(function() C_Timer.After(15, step) end)
end
WC.mapExplSweep = mapExplSweep

local function onExplorationUpdated()
    local id = currentMap()
    if id then sendMapExpl(false, { [tostring(id)] = mapExplOne(id) }) end
end

-- ---------------------------------------------------------------- the flight network (b-route-unknown-taxi)
-- The user, 2026-10-16: "my current quest is telling me to take a flight path, however I dont have any flight paths connected to where
-- I am at". Which known flight points CONNECT is readable only at a flight master: its map (C_TaxiMap.GetAllTaxiNodes, the client's
-- own FlightMapFrame source) gives each node's state - Current (here), Reachable (a flight from here, known and connected) or
-- Unreachable. At TAXIMAP_OPENED this sends {"type":"taxinet", cur = the node here, reach = {ids}}; the app keeps, per character,
-- the groups of nodes that connect, and suggests a flight only inside one. Reads only. In WC (the main chunk's 200-local limit).
function WC.taxiNet()
    local okm, mid = CALL(function() return (type(GetTaxiMapID) == "function") and GetTaxiMapID() or nil end)
    if not okm or type(mid) ~= "number" or not WC.isPlain(mid) then return end
    local okn, nodes = CALL(function() return C_TaxiMap.GetAllTaxiNodes(mid) end)
    if not okn or type(nodes) ~= "table" then return end
    local cur, reach = nil, {}
    local CURRENT = Enum and Enum.FlightPathState and Enum.FlightPathState.Current or 0
    local REACHABLE = Enum and Enum.FlightPathState and Enum.FlightPathState.Reachable or 1
    for _, n in ipairs(nodes) do
        local id = SN(function() return n.nodeID end)
        local st = SN(function() return n.state end)
        if id and st then
            if st == CURRENT then cur = id elseif st == REACHABLE and #reach < 80 then reach[#reach + 1] = id end
        end
    end
    if not cur then return end
    WC.send(WC.encode({ type = "taxinet", v = "tn1", m = mid, cur = cur, reach = reach }))
    pcall(WC.push)
end

-- ---------------------------------------------------------------- quest-marker events
-- Map.lua's OWN frame, not Core's WANT list: Core's router hands every event it does not know
-- to WC.snapshot, and QUEST_LOG_UPDATE must never cost a snapshot per kill credit.
-- Registered under pcall; a name this build lacks is reported as a `cap` line, like Core does.
-- The zone events only make sure a map change is noticed where Core's position ticker is blind
-- (no map position, e.g. an instance); everywhere else the "zone" snapshot has already asked.
local QUEST_MARKER_EVENTS = {
    "QUEST_LOG_UPDATE", "QUESTLINE_UPDATE",
    "QUEST_ACCEPTED", "QUEST_TURNED_IN", "QUEST_REMOVED", "PLAYER_LEVEL_UP",
    "PLAYER_ENTERING_WORLD", "ZONE_CHANGED_NEW_AREA",
    "SUPER_TRACKING_CHANGED",   -- the focused quest changed: the map's arrow follows at once
    "MINIMAP_UPDATE_TRACKING",  -- Find Herbs / Minerals switched: the node spots follow at once
    "MAP_EXPLORATION_UPDATED",  -- a new area discovered: the Map room's painted overlays follow (mapexpl)
    "USER_WAYPOINT_UPDATED",    -- the map pin placed / moved / cleared: uwp rides the map snapshot
    "DYNAMIC_GOSSIP_POI_UPDATED", -- gp1: a guard's directions set / cleared the flag: gpoi rides the map snapshot
    "TAXIMAP_OPENED",           -- a flight master's map: which known nodes connect (taxinet; b-route-unknown-taxi)
}

local function onQuestMarkerEvent(_, event, a1)
    -- the hidden minimap's mask may have been put back: said again (throttled; at once on a world / zone entry)
    pcall(WC.mmHide.reassert, event == "PLAYER_ENTERING_WORLD" or event == "ZONE_CHANGED_NEW_AREA")
    if event == "QUEST_LOG_UPDATE" then
        onQuestLog()                -- the hot one: a flag test until a check is due
        if mapExplSwept then mapQuestsSoon() end    -- every zone's quests: coalesced, at most every MQ_EVERY s
    elseif event == "QUESTLINE_UPDATE" then
        -- a1 is requestRequired: the client dropped what it held and must be asked again (its
        -- own world map re-requests here). A read now would only get the {} it holds meanwhile.
        -- Proven plain before it is compared: a secret must never be.
        if type(a1) == "boolean" and WC.isPlain(a1) and a1 == true then
            onRequestRequired()     -- capped per map: see CAPS
        else
            onQuestLines()          -- coalesced: one read next frame, however many events
        end
    elseif event == "QUEST_ACCEPTED" or event == "QUEST_TURNED_IN" or event == "QUEST_REMOVED" then
        if event == "QUEST_TURNED_IN" then doneDirty = true end   -- map.me.done ships again
        if mapExplSwept then mapQuestsSoon() end
        resetCaps()                 -- the player's doing: the caps start over
        requestSoon()
        onQuestLog()
    elseif event == "SUPER_TRACKING_CHANGED" then
        snapshotSoon("supertrack")  -- superTracked (and stWay) ride the map snapshot
    elseif event == "MINIMAP_UPDATE_TRACKING" then
        snapshotSoon("tracking")    -- map.track rides the map snapshot
    elseif event == "MAP_EXPLORATION_UPDATED" then
        onExplorationUpdated()      -- the current map's explored overlays again
    elseif event == "TAXIMAP_OPENED" then
        pcall(WC.taxiNet)           -- read only: the flight master's own answer on what connects
    elseif event == "USER_WAYPOINT_UPDATED" then
        snapshotSoon("waypoint")    -- map.uwp rides the map snapshot
    elseif event == "DYNAMIC_GOSSIP_POI_UPDATED" then
        snapshotSoon("gossip")      -- gp1: map.gpoi rides the map snapshot (the game's world map refreshes its pin on this)
    elseif event == "PLAYER_LEVEL_UP" then
        resetCaps()
        requestSoon()               -- new givers appear on level-up (and low ones turn grey)
    else                            -- PLAYER_ENTERING_WORLD, ZONE_CHANGED_NEW_AREA
        if event == "PLAYER_ENTERING_WORLD" then mapMenuProbeOnce(); mapExplSweep() end
        local id = currentMap()
        if id then noteMap(id) end
    end
end

-- THE CORPSE's events: a death records where it happened; a release, a revive or the corpse coming into range re-sends the
-- map document (the ghost / corpse fields); combat's end applies a peek change it held back
local DEATH_EVENTS = { "PLAYER_DEAD", "PLAYER_ALIVE", "PLAYER_UNGHOST", "CORPSE_IN_RANGE", "CORPSE_OUT_OF_RANGE",
                       "PLAYER_REGEN_ENABLED" }
local function onDeathEvent(_, event)
    if event == "PLAYER_REGEN_ENABLED" then
        if peekWant ~= peek then setPeek(peekWant) end
        return
    end
    if event == "PLAYER_DEAD" then
        local id = currentMap()
        if id then
            local x, y = playerXY(id)
            x, y = plainNum(x), plainNum(y)
            if x and y then died = { map = id, x = x, y = y } end
        end
    elseif (event == "PLAYER_ALIVE" or event == "PLAYER_UNGHOST") and not isDeadOrGhost() then
        died = nil                  -- alive again (a resurrection, the corpse, the spirit healer)
    end
    snapshotSoon("death")
end
WC.onDeathEvent = onDeathEvent  -- for the tests

if type(CreateFrame) == "function" then
    local okD, df = pcall(CreateFrame, "Frame")
    if okD and df then
        pcall(function() df:SetScript("OnEvent", onDeathEvent) end)
        local missing = {}
        for _, e in ipairs(DEATH_EVENTS) do
            local ok, registered = pcall(function() return df:RegisterEvent(e) end)
            if not ok or registered == false then missing[#missing + 1] = e end
        end
        if #missing > 0 then
            pcall(function() WC.send(WC.encode({ type = "cap", corpse = true, missingEvents = missing })) end)
        end
    end
end

if type(CreateFrame) == "function" then
    local okF, qf = pcall(CreateFrame, "Frame")
    if okF and qf then
        pcall(function() qf:SetScript("OnEvent", onQuestMarkerEvent) end)
        local missing = {}
        for _, e in ipairs(QUEST_MARKER_EVENTS) do
            local ok, registered = pcall(function() return qf:RegisterEvent(e) end)
            if not ok or registered == false then missing[#missing + 1] = e end
        end
        if #missing > 0 then
            pcall(function()
                WC.send(WC.encode({ type = "cap", questMarkers = true, missingEvents = missing }))
            end)
        end
    end
end

-- ---------------------------------------------------------------- THE MAP ROOM: the controller and the game's world map window
-- The user, 2026-10-07: the Map room "should function like wows in game maps"; and (2026-10-01) every room opens the game's own
-- window behind it and acts "the EXACT same" however it was entered. Like Character and Social, the room holds the shared capture
-- (Interact's WC.capture) under ONE id of its own, "map", for both ways in:
--   "touch"   the app's `hold` cell (the bar, a touch): the controller; the app then taps the `open` cell (a secure click of the
--             game's QuestLogMicroButton, its controller radial's map entry) once the hold is real, and the window's OnShow
--             takes again as "window" (a second take with the same id replaces the spec in place)
--   "window"  WorldMapFrame shown (M, the radial, the open cell): the window made invisible (spec.hide, alpha), the take pre-empts
--             a room that holds (spec.window, capture v9); a game-made open counts in `openN`, so the app shows the Map room
-- B: while the room's next B leads Home (`bh`) and the window shows, spec.back = WowCompanionMapClose (the game's own close button,
-- by reference): the player's own B clicks it through the capture's binding, the game closes its window, and the OnHide lets go
-- with "B" and tells the app (mappad k "BACK"). While B leads back (`bb`: the room's own browse history), B is relayed as a key.
-- THIS FILE NEVER OPENS OR CLOSES THE MAP ITSELF: secure clicks of the game's own buttons (the pad's cells, B's binding) and alpha
-- only; never ToggleWorldMap / ShowUIPanel / HideUIPanel, and C_Map.OpenWorldMap is RESTRICTED. The pin calls only engine
-- functions (C_Map.SetUserWaypoint / ClearUserWaypoint, C_SuperTrack), exactly what the game's own map runs for its pin.
-- Documents: mapwin (the room's state, at once on every change), mappad {k, n | lost} (the presses), mapack {op, ok, why}.
local MR_V = "mr1"
local MR_ID = "map"
local MR_ROW = "mapw"
local MR_CLOSE = "WowCompanionMapClose"
local MR_COLS = 40
local MRC = { hold = 0, free = 1, bh = 2, bb = 3, open = 4, close = 5 }
-- the pin's digits: two lanes of 17 cells, a pin sent in alternating lanes A, B, A, ... so two taps in a row never land on the same
-- cell (the pad drops a repeat within 0.25 s): op (A: 0 = place or remove at a spot, the game's GamepadTryPlaceWaypoint; 1 = clear),
-- then the uiMapID as 3 base-17 digits and x, y as 2 each (1/289 steps). A gap over WP_GAP or a wrong lane starts again.
local WP_A, WP_B, WP_BASE, WP_GAP = 6, 23, 17, 3
-- the keys beyond the eight the capture gives a guest: the shoulders zoom; L3 = the game's own map pin; Select / View = its
-- filters (Show:; Start until the user's 2026-10-09 ruling: Start is now the app's pause wheel in every room, still HELD here so
-- the game behind the room ignores it). Held by the room, the invisible game map behind it never places a pin at its own hidden
-- cursor.
local MR_EXTRA = { "PADLSHOULDER", "PADRSHOULDER", "PADLSTICK", "PADFORWARD", "PADBACK" }
local MR_LEFT = { B = true, left = true, taken = true }   -- lost for these = the room was left: never taken again by itself
local MR_REMOVE_NEAR = 0.03                               -- the game's own: a pin this near the old one removes it

local mr = { want = false, held = false, via = nil, pend = false, backOn = false, leaveOn = false, bnext = "home", n = 0,
             open = false, stayOff = false, note = nil, why = nil, openN = 0, ownOpenAt = -1000, ownOpenFor = nil,
             closeTapAt = -1000, openArmed = false, cells = {}, wp = { buf = {}, at = -1000 } }
-- THE QUEST LOG IS THE QUESTS ROOM'S (the user, 2026-10-07: the quest-log key brings up the Quests room, M the Map room). Both open
-- this same WorldMapFrame. The Quests session stamps WC.questLogAt in a post-hook on ToggleQuestLog (the quest-log key and
-- QuestLogMicroButton's OnClick both run it), right AFTER the OnShow inside it, so a game-made open is decided one frame later:
-- the room's own open cell first (whoever held when it was clicked), then a quest-log stamp (-> WC.questsWindow.opened), else the
-- Map room. The open / close cells also serve the Quests room's touch route while "pad:quests" holds (no second row: 42/48).
local QUESTS_HOLDER = "pad:quests"
local QUESTLOG_WINDOW = 0.3
WC.mapRoom = mr                                           -- for tools/test_map_room.py

local function mrCap()
    local c = WC.capture                                  -- looked up when called: Interact loads after this file
    if type(c) == "table" and type(c.take) == "function" and type(c.release) == "function" then return c end
end
local function mrVer(c) return tonumber(c and c.version) or 1 end
local function mrIsHolder()
    local c = mrCap()
    if not c or type(c.state) ~= "function" then return false end
    local ok, st = CALL(c.state)
    return (ok and type(st) == "table" and st.holder == MR_ID) and true or false
end
local function holderNow()
    local c = mrCap()
    if not c or type(c.state) ~= "function" then return nil end
    local ok, st = CALL(c.state)
    if ok and type(st) == "table" and type(st.holder) == "string" and WC.isPlain(st.holder) then return st.holder end
end
-- #584's review: a pending / queued take the capture no longer has. Interact drops a fight's pending ENTER at the fight's end (or a
-- newer fight take replaces it) without a lost(), so the room stayed held + pend with the capture naming NOBODY: every hold ask then
-- answered "ok, waits" and nothing took again. Out of a fight with nobody holding there is nothing to wait for (a fight's ENTER waits
-- only in a fight; a queued take waits behind a holder): the pend is stale and the next take is a real one. (A table field, not a local:
-- the main chunk is at Lua's 200-local limit.)
function mr.stalePend()
    if not (mr.held and mr.pend) then return false end
    if type(InCombatLockdown) == "function" and InCombatLockdown() then return false end
    local c = mrCap()
    if not c or type(c.state) ~= "function" then return false end
    local ok, st = CALL(c.state)
    return (ok and type(st) == "table" and st.holder == nil) and true or false
end
local function mapShown()
    local f = _G.WorldMapFrame
    if type(f) ~= "table" then return false end
    local ok, s = pcall(f.IsShown, f)
    return ok and s == true
end
local function now() return (type(GetTime) == "function") and GetTime() or 0 end

local function mrSend()
    pcall(function()
        WC.send(WC.encode({ type = "mapwin", v = MR_V, held = mr.held or nil, via = mr.via, pend = mr.pend or nil,
            note = mr.note, why = mr.why, open = mr.open or nil, openN = mr.openN, armed = mr.openArmed or nil,
            bnext = mr.bnext, back = mr.backOn or nil, row = MR_ROW, fade = mr.fadeN, stick = mr.stickShown or nil }))
        WC.push()
    end)
end
local function mrNote(why) mr.note = why; mrSend() end
local function mrAck(op, ok, why, extra)
    pcall(function()
        local d = { type = "mapack", v = MR_V, op = op, ok = ok and true or false, why = why }
        if type(extra) == "table" then for k, v in pairs(extra) do d[k] = v end end
        WC.send(WC.encode(d))
        WC.push()
    end)
end

-- the game's own close button, by reference (its global name is not known offline: Social so11's route), behind a named secure
-- button the capture can click (spec.back / spec.leave must name a global button). Made and set out of a fight only.
local mrClose
local function mapCloseButton()
    local ok, cb = CALL(function() return WorldMapFrame.BorderFrame.CloseButton end)
    if ok and type(cb) == "table" then return cb end
end
local function mrArmClose()
    if type(InCombatLockdown) == "function" and InCombatLockdown() then return end
    if not mrClose then
        local ok, b = pcall(CreateFrame, "Button", MR_CLOSE, UIParent, "SecureActionButtonTemplate")
        if not ok or type(b) ~= "table" then return end
        pcall(b.RegisterForClicks, b, "AnyDown", "AnyUp")    -- a binding click fires it once per press
        mrClose = b
    end
    local cb = mapCloseButton()
    pcall(mrClose.SetAttribute, mrClose, "type", cb and "click" or nil)
    pcall(mrClose.SetAttribute, mrClose, "clickbutton", cb)
end
local function closeReady() return mrClose ~= nil and mapCloseButton() ~= nil end

-- the row's cells (the pad makes them and re-runs this on every refresh; attributes are set out of a fight only)
local function mrInitCell(btn, col)
    mr.cells[col] = btn
    if col == MRC.open or col == MRC.close then
        if not btn.wcMapHooked and type(btn.HookScript) == "function" then
            btn.wcMapHooked = true
            -- PreClick runs before the secure action, so the window's OnShow / OnHide in the same click sees the mark
            pcall(btn.HookScript, btn, "PreClick", function()
                if col == MRC.open and mr.openArmed then mr.ownOpenAt = now(); mr.ownOpenFor = holderNow() end
                if col == MRC.close then mr.closeTapAt = now() end
            end)
        end
    end
    local cb = nil
    if col == MRC.open then
        -- the game's button TOGGLES (and one tap is two presses): armed only while the room really holds and the map is closed;
        -- the window's OnShow re-arms it at once (inside the same click), so the second press clicks nothing
        local b = _G.QuestLogMicroButton
        local h = holderNow()
        local forUs = (mr.held and h == MR_ID) or h == QUESTS_HOLDER      -- the Quests room's touch route uses it too
        -- mr12: only while the capture can keep the map dark (Interact i203: WC.roomWindowOk); the apps wait for `armed`
        if forUs and type(b) == "table" and not mapShown() and (type(WC.roomWindowOk) ~= "function" or WC.roomWindowOk()) then cb = b end
        mr.openArmed = cb ~= nil
    elseif col == MRC.close then
        if mapShown() then cb = mapCloseButton() end
    end
    pcall(btn.SetAttribute, btn, "type", cb and "click" or nil)
    pcall(btn.SetAttribute, btn, "clickbutton", cb)
end

local mrOnCell                                             -- below
local mrRegistered = false
-- mr7 THE STICK CATCH (the user on RC4, 2026-10-09: "the control stick with the map open is letting me walk around"; MEASURED in
-- Home's 19:30 read: 19:26:14-16 the character walked and turned all the while the Map room held). The capture never takes the sticks
-- for a room (the user's 09-30 ruling: in the rooms the stick still moves the character), but in the Map room the left stick IS the
-- map's cursor (the app reads it on the Android side), as on the game's own map. So the radial's pattern (Spells' Radial r3 / r4): an
-- invisible frame of ours with EnableGamePadStick(true) whose handler answers FALSE (handled: the game does not get the stick), SHOWN
-- while the Map room holds (not under the pause wheel: the wheel's own catch holds then), hidden otherwise. EnableGamePadStick is a
-- protected call: made once, out of a fight; Show / Hide work in fights too. No CVar. A field of `mr`: the main chunk is at Lua's
-- 200-local limit. Run from mrRefresh (every take / let-go / holder change), before its fight return.
mr.stickSync = function()
    local f = mr.stickFrame
    if not f then
        if type(CreateFrame) ~= "function" then return end
        local ok, nf = pcall(CreateFrame, "Frame", "WowCompanionMapStickCatch", UIParent)
        if not ok or type(nf) ~= "table" then return end
        f = nf
        mr.stickFrame = f
        pcall(f.Hide, f)
        pcall(f.SetAllPoints, f, UIParent)
        pcall(f.EnableMouse, f, false)
        pcall(f.SetScript, f, "OnGamePadStick", function() return false end)
    end
    if not mr.stickOn and not (type(InCombatLockdown) == "function" and InCombatLockdown()) then
        local ok = pcall(f.EnableGamePadStick, f, true)
        local okE, en = pcall(f.IsGamePadStickEnabled, f)
        mr.stickOn = (ok and okE and en == true) and true or false
    end
    local h = holderNow()
    -- mr8: Home's map controls' hold lapses when Home's guest no longer holds, or HOME_TTL s after the app last said so
    if mr.homeAt and (h ~= mr.HOME_ID or now() - mr.homeAt > mr.HOME_TTL) then mr.homeAt = nil end
    local want = (mr.stickOn and (h == MR_ID or (mr.homeAt ~= nil and h == mr.HOME_ID))) and true or false
    if want ~= (mr.stickShown and true or false) then
        if want then pcall(f.Show, f) else pcall(f.Hide, f) end
        mr.stickShown = want
        mrSend()
    end
end
-- mr8 HOME'S MAP CONTROLS HOLD THE STICKS (the user, 2026-11-17: "when opening the map, pressing to the right should open some map
-- controls ... when using map controls it should function just like the map room with the sticks"). Home's open map module has a map
-- controls page where the app reads the sticks (the cursor, the zoom), as the Map room does; without the catch the same push walked
-- the character and the map recentred on it. The app's op 3 on the pin lanes (A: 3, then B: 1 = hold, 0 = let go) shows THIS catch
-- (mr7's frame, nothing new) while Home's guest "pad:home" holds the controller. It lets go by itself: at "0", whenever Home's guest
-- stops holding (stickSync runs on every holder change), and HOME_TTL s after the last "1" (the app says it again every 4 s), so a
-- lost "0" or a gone app never leaves the character unable to walk. Show / Hide only (they work in fights); EnableGamePadStick stays
-- mr7's one out-of-fight call; no binding, no CVar. Fields of `mr`: the main chunk is at Lua's 200-local limit.
mr.HOME_ID, mr.HOME_TTL = "pad:home", 10
mr.homeSticks = function(on)
    mr.homeAt = on and now() or nil
    pcall(mr.stickSync)
end

local function mrRefresh()
    pcall(mr.stickSync)
    local pad = WC.pad
    if not mrRegistered or type(pad) ~= "table" or type(pad.secureRow) ~= "function" then return end
    if type(InCombatLockdown) == "function" and InCombatLockdown() then return end    -- the pad queues it; ours re-runs after
    local was = mr.openArmed
    pcall(pad.secureRow, MR_ROW, MR_COLS, mrInitCell, function(col) mrOnCell(col) end, { onPress = true })
    -- the open cell armed or not changes with the holder (the Quests room's touch route taps it too): the apps read `armed`
    if mr.openArmed ~= was then mrSend() end
end

-- mr12 (Interact i203): the open cell alone follows WC.roomWindowOk (the proof, the app, a fight's two edges); the app hears `armed`
mr.armNow = function()
    local o = mr.cells[MRC.open]
    if not o or (type(InCombatLockdown) == "function" and InCombatLockdown()) then return end
    local was = mr.openArmed
    pcall(mrInitCell, o, MRC.open)
    if mr.openArmed ~= was then mrSend() end
end
WC.roomArms = type(WC.roomArms) == "table" and WC.roomArms or {}
WC.roomArms[#WC.roomArms + 1] = function() mr.armNow() end

local mrTake                                               -- below (the spec's lost asks again through it)
local function mrPress(k)
    if mr.pend then mr.pend = false; mrNote("taken") end   -- only the holder gets presses: the queue / the fight's ENTER granted us
    mr.n = mr.n + 1
    pcall(function()
        WC.send(WC.encode({ type = "mappad", v = MR_V, k = (type(k) == "string" and WC.isPlain(k)) and k or nil, n = mr.n }))
        WC.push()
    end)
end
local function mrLost(why)
    why = (type(why) == "string" and WC.isPlain(why)) and why or "lost"
    if MR_LEFT[why] then
        mr.want = false
        if mr.open then mr.stayOff = true end              -- stay off until the window shows again (Character's LEFT rule)
    end
    mr.held, mr.via, mr.pend, mr.backOn, mr.leaveOn = false, nil, false, false, false
    pcall(function()
        WC.send(WC.encode({ type = "mappad", v = MR_V, lost = why, n = mr.n }))
        WC.push()
    end)
    mrNote("lost-" .. why)
    if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) end
    -- capture v11: the room still wants it (an NPC window or a fight took it): queue again, one frame later
    if mr.want and mrVer(mrCap()) >= 11 and C_Timer and C_Timer.After then
        C_Timer.After(0, function() if mr.want and not mr.held then mrTake(mr.open and "window" or "touch") end end)
    end
end

local function mrSpec(via, cap)
    local spec = { press = mrPress, lost = mrLost, extra = MR_EXTRA }
    if via == "window" then
        spec.hide = { "WorldMapFrame" }
        mrArmClose()
        local v = mrVer(cap)
        local fight = type(InCombatLockdown) == "function" and InCombatLockdown()
        if v >= 9 and closeReady() then spec.leave = MR_CLOSE end
        if v >= 9 and not fight then spec.window = true end
        if v >= 2 and closeReady() and mr.bnext == "home" then spec.back = MR_CLOSE end
    end
    return spec
end

-- [force] = take again even while held with this via (a new spec: B's close switched on / off)
mrTake = function(via, force)
    via = via or "touch"
    if mr.stalePend() then mr.held, mr.pend = false, false end    -- #584's review: a stale pend takes for real (the app's hold ask)
    if mr.held and not force and (mr.via == via or via == "touch") then return true end   -- a touch hold changes no window hold
    local c = mrCap()
    if not c then mr.why = "no controller capture"; mrNote("take-skip-nocapture"); return false, mr.why end
    local spec = mrSpec(via, c)
    local okC, ok, why = pcall(c.take, MR_ID, spec)
    if okC and not ok and why == "bad spec" and (spec.leave or spec.window or spec.back) then
        spec.leave, spec.window, spec.back = nil, nil, nil
        okC, ok, why = pcall(c.take, MR_ID, spec)
    end
    if okC and ok then
        mr.takeN = (mr.takeN or 0) + 1
        mr.held, mr.via, mr.why = true, via, nil
        mr.pend = not mrIsHolder()                         -- ok but not the holder = queued behind another (v11) or a fight's ENTER
        mr.backOn, mr.leaveOn = spec.back ~= nil, spec.leave ~= nil
        if mrVer(c) >= 3 and type(c.bnext) == "function" then CALL(c.bnext, MR_ID, mr.bnext) end
        mrNote(mr.pend and "taken-pending" or (via == "touch" and "taken-touch" or "taken"))
    else
        why = (okC and type(why) == "string" and WC.isPlain(why)) and why or "error"
        mr.why = why
        mrNote("take-refused-" .. why)
        if why == "combat" and type(c.refused) == "function" then CALL(c.refused, MR_ID) end
    end
    if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) else mrRefresh() end
    return mr.held, mr.why
end

-- let go through the capture. False only when it answers "tap leave" (a fight: only Interact's secure leave gives the pad back)
local function mrRelease(why)
    local c = mrCap()
    if c then
        local okC, ok, rwhy = pcall(c.release, MR_ID, why)
        if okC and ok == false and rwhy == "tap leave" then return false end
    end
    mr.held, mr.via, mr.pend, mr.backOn, mr.leaveOn = false, nil, false, false, false
    if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) end
    return true
end

-- THE GAME'S WINDOW (hooks only, after the game's own code)
local function questsOpened(own)
    local q = WC.questsWindow
    if type(q) ~= "table" or type(q.opened) ~= "function" then return false end      -- an older Quests.lua: the Map room keeps it
    CALL(q.opened, own and true or false)
    return true
end
local function mapOpen()
    mr.want = true
    mrTake("window", mr.held and mr.via ~= "window")
    mrSend()
end
local function onMapShown()
    mr.open, mr.stayOff = true, false
    local own = now() - mr.ownOpenAt < 0.5
    local ownFor = mr.ownOpenFor
    mr.ownOpenAt, mr.ownOpenFor = -1000, nil
    -- the open cell disarms at once (this may run inside its own click); the row is refreshed one frame later
    local o = mr.cells[MRC.open]
    if o and not (type(InCombatLockdown) == "function" and InCombatLockdown()) then pcall(o.SetAttribute, o, "type", nil) end
    mr.openArmed = false
    if own then
        if ownFor == QUESTS_HOLDER and questsOpened(true) then                        -- the Quests room's own open
            -- mr12 (the user, 2026-12-18: "Why is tapping on rooms also opening it up top?"): the CLOSE cell is armed by the row's refresh
            -- only, and nothing refreshed it on this way. The app's close on leaving Quests clicked nothing: the quest log stayed open
            -- and stood on the top screen under the next room, or kept the controller for a room already left
            if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) else mrRefresh() end
            mrSend(); return
        end
        return mapOpen()
    end
    -- the GAME opened it: which key decides one frame later (the quest-log stamp lands after this OnShow)
    local function decide()
        if not mapShown() then return end
        local ql = tonumber(WC.questLogAt)
        if ql and now() - ql < QUESTLOG_WINDOW and questsOpened(false) then mrRefresh(); mrSend(); return end     -- mr12: as above
        mr.openN = mr.openN + 1                            -- M, the radial's map: the app brings the Map room up
        mapOpen()
    end
    if C_Timer and C_Timer.After then C_Timer.After(0, decide) else decide() end
end
local function onMapHidden()
    mr.open = false
    local ours = now() - mr.closeTapAt < 1.0               -- the app's own close cell (its PreClick mark), used once
    mr.closeTapAt = -1000
    if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) else mrRefresh() end   -- the open cell armed again
    if not mr.held or mr.via ~= "window" then mrSend(); return end
    if ours then
        if not mrRelease("closed") then mrNote("closed-in-fight"); return end
        mr.want = false
        mrNote("closed-app")
        return
    end
    -- closed by the player's own B (spec.back) or the game itself: let go "B" and tell the app to go Home
    if not mrRelease("B") then mrNote("closed-in-fight"); return end
    mr.want = false
    mr.n = mr.n + 1
    pcall(function()
        WC.send(WC.encode({ type = "mappad", v = MR_V, k = "BACK", n = mr.n }))
        WC.push()
    end)
    mrNote("released-B")
end

-- where the room's next B leads (the app says): "home" = B closes the game's window and leaves; "back" = B is the room's own
local function setBNext(where)
    mr.bnext = where
    local c = mrCap()
    if mr.held and not (type(InCombatLockdown) == "function" and InCombatLockdown()) and mr.via == "window" then
        local wantBack = (where == "home" and closeReady() and mapShown()) and true or false
        if wantBack ~= mr.backOn then mrTake("window", true); return end
    end
    if mr.held and mrVer(c) >= 3 and type(c.bnext) == "function" then CALL(c.bnext, MR_ID, where) end
    mrSend()
end

-- THE PIN: the game's own gamepad pin (Blizzard_WorldMap GamepadTryPlaceWaypoint): place it at the spot, or remove it when the old
-- one is within MR_REMOVE_NEAR there; refused where the game refuses a pin. NEVER super-tracked (the game's own gamepad call sets
-- false; and the game has ONE super-track, so tracking the pin would take the focused quest's: Quests' review). Every outcome is
-- answered (mapack op "pin": placed / removed / cleared / restarted / refused), so the app shows it and may retry once.
-- the game has ONE super-track: a pin must never take the focused quest's (Quests' review). If this client super-tracks a placed
-- pin by itself, the pin is let go and the quest tracked before is tracked again (the same engine call the Quests focus uses);
-- a remove / clear touches the super-track only while the PIN holds it.
local function stQuest()
    local ok, q = CALL(function() return C_SuperTrack.GetSuperTrackedQuestID() end)
    return plainNum(ok and q or nil) or 0
end
local function stPin()
    local ok, v = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
    return (ok and type(v) == "boolean" and WC.isPlain(v) and v) and true or false
end
-- test66: WHO changed the game's super-track last, for the route pin's log (WC.stBy within ST_BY_S of the change; else "the game")
WC.ST_BY_S = 1.5
function WC.stTag(by) WC.stBy, WC.stByAt = by, GetTime() end
function WC.stSource()
    if WC.stBy and GetTime() - (WC.stByAt or -100) <= WC.ST_BY_S then return WC.stBy end
    return "the game"
end
local function pinUntracked()
    if stPin() then CALL(function() C_SuperTrack.SetSuperTrackedUserWaypoint(false) end) end
end
local function pinClear()
    pinUntracked()
    CALL(function() C_Map.ClearUserWaypoint() end)
end

local function pinAt(m, x, y)
    local okR, off = CALL(function() return C_GameRules.IsGameRuleActive(Enum.GameRule.WorldMapTrackingPinDisabled) end)
    if okR and off == true then return mrAck("pin", false, "pins are off in this game") end
    local okC, can = CALL(function() return C_Map.CanSetUserWaypointOnMap(m) end)
    if not okC or can ~= true then return mrAck("pin", false, "no pin on this map", { m = m }) end
    local remove = false
    local okP, px, py = CALL(function() return C_Map.GetUserWaypointPositionForMap(m):GetXY() end)
    px, py = plainNum(okP and px or nil), plainNum(py)
    if px and py and math.abs(px - x) <= MR_REMOVE_NEAR and math.abs(py - y) <= MR_REMOVE_NEAR then remove = true end
    if remove then
        pinClear()
        CALL(function() PlaySound(SOUNDKIT.UI_MAP_WAYPOINT_REMOVE) end)
        return mrAck("pin", true, nil, { m = m, removed = true })
    end
    local prev = stQuest()
    local okS = CALL(function()
        local pt = (UiMapPoint and UiMapPoint.CreateFromCoordinates) and UiMapPoint.CreateFromCoordinates(m, x, y)
            or { uiMapID = m, position = CreateVector2D(x, y) }
        C_Map.SetUserWaypoint(pt)
    end)
    if not okS then return mrAck("pin", false, "the game refused the pin", { m = m }) end
    pinUntracked()
    if prev ~= 0 and stQuest() ~= prev then WC.stTag("the map room's pin"); CALL(function() C_SuperTrack.SetSuperTrackedQuestID(prev) end) end
    CALL(function() PlaySound(SOUNDKIT.UI_MAP_WAYPOINT_CLICK_TO_PLACE) end)
    mrAck("pin", true, nil, { m = m, x = x, y = y })
end
local function onDigit(col)
    local w = mr.wp
    local lane = (col < WP_B) and 0 or 1
    local d = col - ((lane == 0) and WP_A or WP_B)
    if now() - w.at > WP_GAP and #w.buf > 0 then w.buf = {}; mrAck("pin", false, "restarted") end
    w.at = now()
    if #w.buf % 2 ~= lane then                             -- a wrong lane: a new pin starts only on lane A
        local had = #w.buf > 0
        w.buf = {}
        if had then mrAck("pin", false, "restarted") end
        if lane ~= 0 then return end
    end
    w.buf[#w.buf + 1] = d
    local b = w.buf
    if b[1] == 1 then
        w.buf = {}
        pinClear()
        return mrAck("pin", true, nil, { cleared = true })
    end
    if b[1] == 2 then                                      -- mp1 / mp3: the map's options (WC.mmp: sparkles), the next digit their bits
        if #b < 2 then return end
        w.buf = {}
        return WC.mmp.setOpt(b[2])
    end
    if b[1] == 3 then                                      -- mr8: Home's map controls hold the sticks (1) or let them go (0)
        if #b < 2 then return end
        w.buf = {}
        return mr.homeSticks(b[2] == 1)
    end
    if b[1] ~= 0 then w.buf = {}; return mrAck("pin", false, "unknown pin op") end
    if #b < 8 then return end
    w.buf = {}
    local m = (b[2] * WP_BASE + b[3]) * WP_BASE + b[4]
    local n2 = WP_BASE * WP_BASE
    pinAt(m, (b[5] * WP_BASE + b[6] + 0.5) / n2, (b[7] * WP_BASE + b[8] + 0.5) / n2)
end

-- the cells' taps (after the game's own click ran, once per tap)
mrOnCell = function(col)
    if col == MRC.hold then
        mr.want = true
        local ok, why = mrTake(mr.open and "window" or "touch")
        mrAck("hold", ok, why, { waits = (ok and not mrIsHolder()) or nil })
    elseif col == MRC.free then
        local named = mrIsHolder()
        if not mr.held and not named then return mrAck("free", true, "not holding") end
        mr.want = false
        if mr.via == "window" or mr.open then mr.stayOff = true end
        if not mrRelease("closed") then mrNote("close-fight-leave"); return mrAck("free", false, "tap leave") end
        mrNote("closed-touch")
        mrAck("free", true)
    elseif col == MRC.bh then
        setBNext("home")
    elseif col == MRC.bb then
        setBNext("back")
    elseif col == MRC.open then
        -- Quests' review: disarm right after the click, in the cell's own post-hook (out of a fight): the tap's DUPLICATE press, up
        -- to ~0.24 s later, would click the toggle again and shut the map. Re-armed on the map's OnHide / after a fight.
        local o = mr.cells[MRC.open]
        if o and not (type(InCombatLockdown) == "function" and InCombatLockdown()) then pcall(o.SetAttribute, o, "type", nil) end
        mr.openArmed = false
        -- a tap that opened nothing (a fight froze the cell, or the click failed): the room keeps the controller without the window
        if not mapShown() then mrNote("open-tap-none") end
    elseif col == MRC.close then
        -- mr12: only the hold this tap leaves: a room entered meanwhile (the Map again, or from Quests: its close works now) has its own, and
        -- lost it 0.2 s after its take
        local seq = mr.held and mr.takeN or nil
        if seq and C_Timer and C_Timer.After then
            C_Timer.After(0.2, function()
                if mr.held and mr.takeN == seq and not mapShown() then
                    mr.want = false
                    if mrRelease("closed") then mrNote("closed-touch") end
                end
            end)
        end
    elseif col >= WP_A and col < WP_B + WP_BASE then
        onDigit(col)
    end
end

-- the 1 s tick: a queued / pending take that was granted; the window open, nobody holding and the room not left: take it again
local function mrTick()
    if mr.homeAt and now() - mr.homeAt > mr.HOME_TTL then pcall(mr.stickSync) end     -- mr8: a lapsed hold lets the sticks go (fights too)
    if mr.pend and mrIsHolder() then mr.pend = false; mrNote("taken") end
    if mr.want and mr.stalePend() then mrTake(mr.open and "window" or "touch") end    -- #584's review: nobody holds, nothing to wait for
    if type(InCombatLockdown) == "function" and InCombatLockdown() then return end
    -- the window is shared with the Quests room's quest log: only a map the Map room wanted is taken again
    if not mr.want or not mr.open or mr.stayOff or (mr.held and mr.via == "window") then return end
    local c = mrCap()
    local okS, st = CALL(function() return c and c.state() end)
    if okS and type(st) == "table" and (st.holder == nil or st.holder == MR_ID) then mrTake("window", mr.held) end
end

-- a fight: the open cell goes idle before the lockdown; after it, the row is armed again and the room squared with the capture
local function mrAfterFight()
    if type(InCombatLockdown) == "function" and InCombatLockdown() then return end
    mrArmClose()
    mrRefresh()
    if mr.held and not mrIsHolder() and (not mr.pend or mr.stalePend()) then     -- #584's review: the fight's ENTER dropped unsaid
        mr.held, mr.pend = false, false
        mrTake(mr.open and "window" or "touch")
    elseif mr.held and mr.via == "window" and not mr.open then
        mrTake("touch", true)                              -- the window closed in the fight: B is the room's own again
    end
    if mr.want and mr.open and not mr.held and not mr.stayOff then mrTake("window") end
end

local mrHooked = false
local function mrHookMap()
    if mrHooked then return end
    local f = _G.WorldMapFrame
    if type(f) ~= "table" or type(f.HookScript) ~= "function" then return end
    mrHooked = true
    pcall(f.HookScript, f, "OnShow", onMapShown)
    pcall(f.HookScript, f, "OnHide", onMapHidden)
    -- THE MOVEMENT FADER (measured on the Thor 2026-10-09; the user: "opening the map room is opening the mapm on the top screen").
    -- The game's map joins PlayerMovementFrameFader on every show (Blizzard_WorldMap OnShow: AddDeferredFrame, alpha .5 moving / 1
    -- still): from the player's next start or stop of moving, the fader's OnUpdate moves WorldMapFrame's alpha toward that EVERY
    -- frame, over the capture's one alpha 0 (spec.hide), and the map stood on the top screen. It is the only frame the fader drives.
    -- So while a room that hides the game's map holds the controller (the Map room through the game's window; the Quests room, whose
    -- quest log IS this window) and the capture hides (proven or trusted: its own rule), every alpha the game sets on WorldMapFrame
    -- is put back to 0 at once: a post-hook on the frame's own SetAlpha. Nothing of the game's is called and no CVar is touched. The
    -- capture's let-go clears its holder BEFORE it puts the alpha back, so its restore is never undone. mapwin's `fade` counts the
    -- alphas put back. (Inside this function: the file's main chunk is at Lua's 200-local limit.)
    -- mr6 (Quests, 2026-10-09; capture v20, Interact i107): the pause wheel opens OVER a holding room as an overlay; the room is
    -- SUSPENDED (state().under) and its windows stay hidden, so it counts while the overlay holds. Only while something holds:
    -- the capture's guestLost clears the holder, puts the alpha back and only then drops `under`.
    if type(hooksecurefunc) == "function" and type(f.SetAlpha) == "function" then
        pcall(hooksecurefunc, f, "SetAlpha", function(fr, a)
            if type(a) ~= "number" or a <= 0 then return end
            local c = mrCap()
            if not c or type(c.state) ~= "function" then return end
            local ok, st = CALL(c.state)
            if not (ok and type(st) == "table") or not (st.proven or st.trusted) then return end
            -- mr12: the capture's own word where it has one (Interact i203): the holder's, a suspended room's, one its room left open
            if type(c.isDark) == "function" then
                local okD, dark = CALL(c.isDark, "WorldMapFrame")
                if okD and dark == true and pcall(fr.SetAlpha, fr, 0) then mr.fadeN = (mr.fadeN or 0) + 1 end
                return
            end
            local h, u = st.holder, st.under
            local hides = (h == MR_ID and mr.via == "window") or h == QUESTS_HOLDER
                or (h ~= nil and ((u == MR_ID and mr.via == "window") or u == QUESTS_HOLDER))
            if hides and pcall(fr.SetAlpha, fr, 0) then mr.fadeN = (mr.fadeN or 0) + 1 end
        end)
    end
    if mapShown() then onMapShown() end
end

if type(CreateFrame) == "function" then
    local okF, rf = pcall(CreateFrame, "Frame")
    if okF and rf then
        for _, e in ipairs({ "ADDON_LOADED", "PLAYER_LOGIN", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED" }) do
            pcall(function() rf:RegisterEvent(e) end)
        end
        pcall(function()
            rf:SetScript("OnEvent", function(_, event)
                if event == "PLAYER_REGEN_DISABLED" then
                    -- before the lockdown: the toggle cell carries no action through the fight (one tap = two presses)
                    local o = mr.cells[MRC.open]
                    if o then pcall(o.SetAttribute, o, "type", nil) end
                    mr.openArmed = false
                    return
                end
                if event == "PLAYER_REGEN_ENABLED" then
                    if C_Timer and C_Timer.After then C_Timer.After(0, mrAfterFight) else mrAfterFight() end
                    return
                end
                mrHookMap()
                mrArmClose()
                -- the row: after login, so every row the add-ons made at load keeps its place (rows 0-37 never move)
                if event == "PLAYER_LOGIN" and not mrRegistered and type(WC.pad) == "table" and type(WC.pad.secureRow) == "function" then
                    mrRegistered = true
                    local c = mrCap()
                    if c and type(c.onChange) == "function" then
                        CALL(c.onChange, function() if C_Timer and C_Timer.After then C_Timer.After(0, mrRefresh) end end)
                    end
                    mrRefresh()
                    if type(WC.pad.onLayout) == "function" then pcall(WC.pad.onLayout, function() mrSend() end) end
                    mrSend()
                end
            end)
        end)
        if C_Timer and C_Timer.NewTicker then pcall(C_Timer.NewTicker, 1.0, mrTick) end
    end
end
WC.mapRoomCell = function(col) return mrOnCell(col) end   -- for tools/test_map_room.py


-- ================================================================ SPARKLES + THE HIDDEN MINIMAP'S TICK (WC.mmp, mp3)
-- mp3 (issue #87, the user's ruling 2026-11-19: "accept that the live dots are gone"): THE MINIMAP PROBE IS REMOVED. Since game
-- build 1.60.1.70862 (2026-11-08) the minimap answers the pretend mouse (Minimap:UpdateMouseoverAtPoint + C_TooltipInfo.
-- GetMinimapMouseover) with zero-line tooltips, so its scans named nothing: the live herb / ore / chest dots, the probe's seen
-- NPCs, the Find Herbs / Find Minerals auto-switch that rode its scans and the "mmprobe" document are gone (mp2's diagnostics with
-- them; its "busy" check read Minimap:IsUsingSoftCursor, which this client does not have). The game's top-screen minimap is never
-- forced on; players use the game's own minimap tracking (Find Herbs / Find Minerals). WHAT STAYS:
--   SPARKLES (option bit 4; op digit 2 on the pin lane, onDigit): the soft-target icons over nearby herbs / ore / chests. The user,
--   2026-10-12: "its fine to change game settings" FOR THIS FEATURE: each game setting changed is REMEMBERED and PUT BACK when the
--   option goes off and at logout (so a disabled add-on leaves the game as it was), unless the player changed it since; the
--   Controller UI's own SoftTargetInteract is left alone when it is on. Bars, bindings and macros are never touched. Bits 1 / 2 (the
--   old probe / auto-switch) are read as nothing. The option rides the map snapshot as `mpo` (the app re-sends it after a reload).
--   THE HIDDEN MINIMAP'S RE-ASSERT (WC.mmHide) on this frame's OnUpdate and its events.
-- mp4 (a player, 2026-12-15: PC controls changed until DS Forever was disabled; the user's pick "Idle until DS Forever", Safety dr1):
-- SPARKLES' settings are never turned on before this session's hello (WC.onDriven): an option that came first is applied at the hello.
-- mp5 (Safety dr2): at the goodbye the sparkle settings go back to the player's own; the option is applied again at the next hello.
-- All of it lives in WC.mmp: Map.lua's main chunk is at Lua 5.1's 200-local limit (no new top-level local).
WC.mmp = {
    V = "mp5",
    SPARKLE_BIT = 4,
    SPARKLES = { { "SoftTargetIconGameObject", "1" }, { "SoftTargetInteractArc", "2" }, { "SoftTargetInteractRange", "30" } },
    opt = 0,                  -- sparkles off until the app says otherwise
    saved = {}, applied = {}, pend = false,
}

-- ---------------------------------------------------------------- SPARKLES (option 4): the soft-target settings, remembered
function WC.mmp.same(a, b) return a == b or (tonumber(a) ~= nil and tonumber(a) == tonumber(b)) end

function WC.mmp.cvar(name)
    local ok, v = CALL(function() return C_CVar.GetCVar(name) end)
    if ok and v ~= nil and WC.isPlain(v) then return v end
end

function WC.mmp.sparkles(on)
    local P = WC.mmp
    if type(C_CVar) ~= "table" or type(C_CVar.SetCVar) ~= "function" then return end
    if type(InCombatLockdown) == "function" and InCombatLockdown() then P.pend = true; return end
    if on and WC.driven == false then P.helloPend = true; return end           -- mp4: not before the hello (WC.mmp.init's WC.onDriven)
    P.pend = false
    if on then
        -- the Controller UI turns SoftTargetInteract on itself: only when it is off is it turned on (and remembered)
        local list = { unpack(P.SPARKLES) }
        local si = P.cvar("SoftTargetInteract")
        if si ~= nil and P.same(si, "0") then list[#list + 1] = { "SoftTargetInteract", "1" } end
        for _, e in ipairs(list) do
            local name, want = e[1], e[2]
            local old = P.cvar(name)
            if old ~= nil and not P.same(old, want) then
                CALL(function() C_CVar.SetCVar(name, want) end)
                if P.same(P.cvar(name), want) then
                    if P.saved[name] == nil then P.saved[name] = old end
                    P.applied[name] = want
                end
            elseif old ~= nil and P.saved[name] == nil and P.applied[name] == nil then
                -- already ours from an earlier session (no memory across a reload): put back the game's default later
                local okD, def = CALL(function() return C_CVar.GetCVarDefault(name) end)
                if okD and def ~= nil and WC.isPlain(def) and not P.same(def, want) and name ~= "SoftTargetInteract" then
                    P.saved[name], P.applied[name] = def, want
                end
            end
        end
    else
        for name, old in pairs(P.saved) do
            local mine = P.applied[name]
            if mine ~= nil and P.same(P.cvar(name), mine) then CALL(function() C_CVar.SetCVar(name, old) end) end
        end
        P.saved, P.applied = {}, {}
    end
end

-- the options from the app (op digit 2 on the pin lane): bit 4 sparkles (1 / 2, the removed probe's, are dropped)
function WC.mmp.setOpt(bits)
    local P = WC.mmp
    if type(bits) ~= "number" or bits < 0 or bits > 7 then return mrAck("opt", false, "bad options") end
    local was = P.opt
    P.opt = (bits >= P.SPARKLE_BIT) and P.SPARKLE_BIT or 0
    if (was >= P.SPARKLE_BIT) ~= (P.opt >= P.SPARKLE_BIT) then P.sparkles(P.opt >= P.SPARKLE_BIT) end
    mrAck("opt", true, nil, { o = P.opt })
    snapshotSoon("options")                                        -- map.mpo: the app sees the option taken
end

function WC.mmp.tick()
    pcall(WC.mmHide.reassert, false)                               -- the hidden minimap's mask and rings stay on (see WC.mmHide)
end

function WC.mmp.init()
    local P = WC.mmp
    if P.frame or type(CreateFrame) ~= "function" then return end
    local ok, f = pcall(CreateFrame, "Frame")
    if not ok or not f then return end
    P.frame = f
    pcall(WC.onDriven or pcall, function()                                         -- mp4: an option the app set before its hello, applied now
        if P.helloPend then P.helloPend = nil; P.sparkles(P.opt >= P.SPARKLE_BIT) end
    end)
    pcall(WC.onBye or type, function()                                            -- mp5
        if P.opt >= P.SPARKLE_BIT then P.sparkles(false); P.helloPend = true end
    end)
    pcall(WC.mmHide.hook)                                          -- mh1: the put-back hooks on the minimap's setters
    pcall(function()
        f:SetScript("OnUpdate", function() pcall(WC.mmp.tick) end)
        f:RegisterEvent("PLAYER_REGEN_ENABLED")
        f:RegisterEvent("PLAYER_LOGOUT")
        -- a quest's area changed: the hidden minimap's layers off again at once (WC.mmHide); a name this build lacks is skipped
        for _, ev in ipairs({ "QUEST_POI_UPDATE", "QUEST_WATCH_LIST_CHANGED", "AREA_POIS_UPDATED", "LOADING_SCREEN_DISABLED" }) do
            pcall(f.RegisterEvent, f, ev)
        end
        f:SetScript("OnEvent", function(_, event)
            if event ~= "PLAYER_REGEN_ENABLED" and event ~= "PLAYER_LOGOUT" then
                pcall(WC.mmHide.reassert, true)
            elseif event == "PLAYER_REGEN_ENABLED" then
                pcall(WC.mmHide.reassert, true)                    -- the fight's end: said again (mh1: fights no longer hold it)
                if WC.mmp.pend then WC.mmp.sparkles(WC.mmp.opt >= WC.mmp.SPARKLE_BIT) end
            elseif event == "PLAYER_LOGOUT" then
                -- the game as it was: a disabled add-on (or a changed option) leaves nothing behind for the next session
                WC.mmp.sparkles(false)
            end
        end)
    end)
end
WC.mmp.init()

-- ---------------------------------------------------------------- THE ROUTE'S PIN (b-route-waypoint)
-- The user's pick (2026-10-17, via tracking: "(b), the game user waypoint"; an explicit exception to leave-no-trace for this only): the
-- GAME's own arrow (the top screen's minimap / navigation) points at the route's next way - the tram, a gate, a flight master - while
-- the focused quest's route goes through one. The app works the route out and taps the pad row "uwp":
--   36, xh, xl, yh, yl   SET the pin at (x, y) on the player's map (base-36 digits: 1296 steps across); super-track it
--   37                   KEEP: the app is still routing (without one in KEEP_S the pin is cleared: an app that went away leaves none).
--                        ag5: it also says "the app ROUTES the focused quest" with NO pin up (a direct route, a refused pin): the live
--                        aggro layer's wish (WC.routeWp.routing()) is the pin OR a KEEP / SET within KEEP_S; CLEAR ends both
--   39                   CLEAR: the pin goes and the quest's own super-track comes back
--   cp20: a SET or a further checkpoint may carry 2 more digits, zh zl: its ground height RELATIVE to the player when sent, in
--   0.25 yd steps offset by 648 (1295 = unknown; Map's terrain heights, a hint). Stored on the point at once, the height when it
--   comes (an older app sends none: the point stands without a height)
--   38, xh, xl, yh, yl   cp19: a FURTHER checkpoint after the pin's (up to 3, in order; the world marker draws them); 38, 38 drops
--                        them all. A new SET drops them too (the app sends the ones after it again).
-- Plain engine calls only (C_Map / C_SuperTrack, not protected; no Blizzard frame touched). NEVER STALE: cleared on the CLEAR tap, on
-- the KEEP timeout, when the player focuses something else in the game, at log out; and a pin of ours found at log in (the game kept
-- it through a crash) is cleared then (WowCompanionDB.routeWp names it). Never takes over the player's OWN pin.
-- While it stands, the map / quests documents keep reporting the quest it stands for as the focus (WC.routeWp.qid), and map.uwp
-- carries ours = 1. Every tap answers {"type":"routewp", op, ok, why}.
WC.routeWp = { active = false, qid = nil, m = nil, x = nil, y = nil, keepAt = 0, digits = nil, digitsAt = 0, ours = false,
               more = {}, mdigits = nil, MORE_MAX = 3 }
local RWP = WC.routeWp
RWP.KEEP_S, RWP.DIGITS_S = 60, 2
-- ag5 (test45: the app routed quest 92840 for minutes, no pin was up, and the live layer read route=false and never started): the app
-- is routing while the pin stands or while its KEEP / SET came within KEEP_S
function RWP.routing()
    if RWP.active then return true end
    return RWP.routeAt ~= nil and GetTime() - RWP.routeAt <= RWP.KEEP_S
end

function RWP.say(op, ok, why)
    pcall(function() WC.send(WC.encode({ type = "routewp", v = "rw1", op = op, ok = ok and true or false, why = why })); WC.push() end)
end

local function pinHere(x, y)
    local okH, has = CALL(function() return C_Map.HasUserWaypoint() end)
    if not okH or has ~= true then return false end
    local okG, p = CALL(function() return C_Map.GetUserWaypoint() end)
    if not okG or type(p) ~= "table" then return false end
    local okP, px, py = pcall(function() return p.position.x, p.position.y end)
    return okP and type(px) == "number" and math.abs(px - x) < 0.002 and math.abs(py - y) < 0.002
end

-- test69: the map the APP plans on - the one the position ticker last reported to it (its map doc's mapID); the game's best map this
-- instant only when none was reported yet (near a town's edge GetBestMapForUnit flips to a micro-map, and 0..1 means another place)
function RWP.frame()
    local ok, t = pcall(function() return tickMap end)
    return (ok and type(t) == "number" and t) or currentMap()
end

function RWP.set(x, y)
    local m = RWP.frame()
    if not m then return RWP.say("set", false, "no map") end
    -- the player's own pin is theirs: never moved or replaced
    local okH, has = CALL(function() return C_Map.HasUserWaypoint() end)
    if okH and has == true and not (RWP.active and pinHere(RWP.x, RWP.y)) then return RWP.say("set", false, "the player's own pin") end
    local okC, can = CALL(function() return C_Map.CanSetUserWaypointOnMap(m) end)
    if okC and can == false then return RWP.say("set", false, "no pins on this map") end
    if not RWP.active then RWP.qid = superTrackedQuest() end              -- the quest it stands for (given back at the end)
    RWP.ours = true
    local ok = pcall(function()
        local pt = (UiMapPoint and UiMapPoint.CreateFromCoordinates) and UiMapPoint.CreateFromCoordinates(m, x, y)
            or { uiMapID = m, position = CreateVector2D(x, y) }
        C_Map.SetUserWaypoint(pt)
        C_SuperTrack.SetSuperTrackedUserWaypoint(true)
    end)
    RWP.ours = false
    if not ok then return RWP.say("set", false, "the game refused") end
    RWP.active, RWP.m, RWP.x, RWP.y, RWP.keepAt = true, m, x, y, GetTime()
    -- cp26: the old further checkpoints kept a moment (Trail.lua's markers read them until the new ones come in the same SET)
    RWP.moreOld, RWP.moreOldAt = RWP.more, GetTime()
    RWP.more = {}
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
    WowCompanionDB.routeWp = { m = m, x = x, y = y, qid = RWP.qid }
    RWP.say("set", true)
    snapshotSoon("waypoint")
end

-- [restore]: give the quest its super-track back (not when the player has just focused something else)
function RWP.clear(restore, why)
    if not RWP.active then
        if type(WowCompanionDB) == "table" then WowCompanionDB.routeWp = nil end
        return
    end
    RWP.ours = true
    pcall(function()
        if pinHere(RWP.x, RWP.y) then C_Map.ClearUserWaypoint() end
        C_SuperTrack.SetSuperTrackedUserWaypoint(false)
        if restore and RWP.qid and RWP.qid > 0 then C_SuperTrack.SetSuperTrackedQuestID(RWP.qid) end
    end)
    RWP.ours = false
    RWP.active, RWP.qid, RWP.m, RWP.x, RWP.y = false, nil, nil, nil, nil
    RWP.more, RWP.pinZ, RWP.moreOld = {}, nil, nil
    if type(WowCompanionDB) == "table" then WowCompanionDB.routeWp = nil end
    RWP.say("clear", true, why)
    snapshotSoon("waypoint")
end

-- test66: our pin super-tracked again while the route runs and the game is on the route's own quest (a flip that was no choice, or one a
-- KEEP finds); [why] said in a "retrack" answer and counted (RWP.flips)
function RWP.retrack(why)
    if not RWP.active or not pinHere(RWP.x, RWP.y) then return end
    local okU, onPin = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
    if okU and onPin == true then return end
    local q = stQuest()
    if q ~= 0 and RWP.qid and q ~= RWP.qid then return end                -- another quest: the player's choice (the handler ends it)
    RWP.ours = true
    local ok = pcall(function() C_SuperTrack.SetSuperTrackedUserWaypoint(true) end)
    RWP.ours = false
    RWP.flips = (RWP.flips or 0) + 1
    RWP.say("retrack", ok, why .. "; flip " .. RWP.flips)
end

-- test69: a further flag this far from the point before it is refused (the app's checkpoints are at most ~100 yd apart: its waymarks)
RWP.MORE_JUMP_YD = 300
function RWP.worldOf(m, x, y)
    local ok, _, v = pcall(function() return C_Map.GetWorldPosFromMapPos(m, CreateVector2D(x, y)) end)
    if not ok or type(v) ~= "table" then return nil end
    local okX, wx, wy = pcall(function() return v.x, v.y end)
    if not okX or type(wx) ~= "number" or type(wy) ~= "number" then return nil end
    return wx, wy
end
-- the yards from [p] (a further flag being decoded) to the point before it: the pin, or the last flag; nil when not known
function RWP.jumpYd(p)
    local prev = (#RWP.more > 0) and RWP.more[#RWP.more] or (RWP.active and { m = RWP.m, x = RWP.x, y = RWP.y }) or nil
    if not prev or not prev.m then return nil end
    local ax, ay = RWP.worldOf(prev.m, prev.x, prev.y)
    local bx, by = RWP.worldOf(p.m, p.x, p.y)
    if not ax or not bx then return nil end
    return math.sqrt((ax - bx) ^ 2 + (ay - by) ^ 2)
end

-- a pin of ours the game kept through a crash or a kill: cleared at log in, the quest's super-track given back
function RWP.stale()
    local s = type(WowCompanionDB) == "table" and WowCompanionDB.routeWp or nil
    if type(s) ~= "table" then return end
    if type(s.x) == "number" and type(s.y) == "number" and pinHere(s.x, s.y) then
        RWP.active, RWP.qid, RWP.m, RWP.x, RWP.y = true, s.qid, s.m, s.x, s.y
        RWP.clear(true, "left from before")
    else
        WowCompanionDB.routeWp = nil
    end
end

if WC.pad and type(WC.pad.op) == "function" then
    WC.pad.op("uwp", "uwp", function(_, col)
        if type(col) ~= "number" then return end
        if col >= 36 then RWP.zFor, RWP.zd = nil, nil end                     -- (any op ends a height's window)
        if col == 39 then RWP.digits, RWP.mdigits, RWP.routeAt = nil, nil, nil; return RWP.clear(true, "asked") end
        if col == 37 then RWP.keepAt = GetTime(); RWP.routeAt = GetTime(); pcall(RWP.retrack, "keep"); return end
        if col == 36 then RWP.digits = {}; RWP.digitsAt = GetTime(); RWP.mdigits = nil; RWP.routeAt = GetTime(); return end
        if col == 38 then
            RWP.digits = nil
            if RWP.mdigits and #RWP.mdigits == 0 and GetTime() - RWP.digitsAt <= RWP.DIGITS_S then
                RWP.moreOld, RWP.moreOldAt = RWP.more, GetTime()                   -- (cp26: kept a moment, as on a SET)
                RWP.mdigits, RWP.more = nil, {}                                    -- 38, 38: the further checkpoints go
            else
                RWP.mdigits, RWP.digitsAt = {}, GetTime()
            end
            return
        end
        -- cp20: the 2 height digits after a point's 4
        if col <= 35 and RWP.zFor and GetTime() - RWP.digitsAt <= RWP.DIGITS_S then
            local zd = RWP.zd
            zd[#zd + 1] = col
            if #zd == 2 then
                local n = zd[1] * 36 + zd[2]
                local okP, _, _, pz = pcall(UnitPosition, "player")
                pz = (okP and type(pz) == "number" and not (type(issecretvalue) == "function" and issecretvalue(pz))) and pz or nil
                if n < 1295 then RWP.zFor.dz, RWP.zFor.zAt = (n - 648) * 0.25, pz end
                RWP.zFor, RWP.zd = nil, nil
            end
            return
        end
        if col <= 35 and RWP.mdigits and GetTime() - RWP.digitsAt <= RWP.DIGITS_S then
            local d = RWP.mdigits
            d[#d + 1] = col
            if #d == 4 then
                RWP.mdigits = nil
                -- test69 (a further flag 1500 yd off on a 541 yd route): the app sends them in the PIN'S map frame - decoded on the pin's
                -- own map (RWP.m), never on whatever map the game names this instant (GetBestMapForUnit flips to a town's or a building's
                -- micro-map near its edge, and the same 0..1 lands far away on another map)
                local m = RWP.m or RWP.frame()
                local p = m and { m = m, x = (d[1] * 36 + d[2]) / 1295, y = (d[3] * 36 + d[4]) / 1295 } or nil
                -- and a flag more than MORE_JUMP_YD from the point before it (the pin, or the flag before it) is refused, logged
                local far = p and RWP.jumpYd(p) or nil
                if p and far and far > RWP.MORE_JUMP_YD then
                    -- (test72: the decoded point said too - a lost tap shifts the digits, and the app sends the list again)
                    RWP.say("more", false, string.format("refused: %d yd from the point before it (map %s, read %.4f,%.4f)", math.floor(far),
                        tostring(m), p.x, p.y))
                elseif p and #RWP.more < RWP.MORE_MAX then
                    RWP.more[#RWP.more + 1] = p
                    RWP.zFor, RWP.zd = p, {}
                    RWP.say("more", true, tostring(#RWP.more))
                else
                    RWP.say("more", m ~= nil, m and tostring(#RWP.more) or "no map")
                end
            end
            return
        end
        if col <= 35 and RWP.digits and GetTime() - RWP.digitsAt <= RWP.DIGITS_S then
            local d = RWP.digits
            d[#d + 1] = col
            if #d == 4 then
                RWP.digits = nil
                RWP.set((d[1] * 36 + d[2]) / 1295, (d[3] * 36 + d[4]) / 1295)
                if RWP.active then RWP.pinZ = {}; RWP.zFor, RWP.zd = RWP.pinZ, {} end     -- cp20: the pin's own height may follow
            end
        end
    end)
end

do
    local f = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "PLAYER_LOGOUT", "SUPER_TRACKING_CHANGED" }) do pcall(function() f:RegisterEvent(e) end) end
    f:SetScript("OnEvent", function(_, e)
        if e == "PLAYER_ENTERING_WORLD" then
            C_Timer.After(1, function() pcall(RWP.stale) end)
        elseif e == "PLAYER_LOGOUT" then
            pcall(RWP.clear, true, "log out")
        elseif e == "SUPER_TRACKING_CHANGED" and RWP.active and not RWP.ours then
            local okU, onPin = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
            if okU and onPin == true then return end
            -- test66 (st=false mid-route, the game on the quest itself): a flip to the SAME quest the route stands for is no choice - the
            -- game's own auto-track on an objective update, a focus push - the route stays and our pin is tracked again; only another
            -- quest, another waypoint or nothing at all is the player's choice and ends it. Each flip logged with its source
            local q = stQuest()
            local src = WC.stSource()
            if q ~= 0 and RWP.qid and q == RWP.qid then
                pcall(RWP.retrack, "flip to quest " .. q .. " by " .. src)
            else
                pcall(RWP.clear, false, "the player chose another (" .. (q ~= 0 and ("quest " .. q) or "none") .. ", by " .. src .. ")")
            end
        end
    end)
    -- the KEEP timeout: an app that stopped routing (closed, killed) leaves no pin
    C_Timer.NewTicker(10, function()
        if RWP.active and GetTime() - RWP.keepAt > RWP.KEEP_S then pcall(RWP.clear, true, "no word from the app") end
    end)
end

-- ---------------------------------------------------------------- POLESTAR AS THE ROUTER (b-route-polestar)
-- The user (2026-10-17): "Quest tracking: Vanilla | QuestTrail | Polestar", the setting deciding what the map's line and arrows follow;
-- with Polestar (downloaded on opt-in, never bundled; GPL-3) the focused quest's goal is handed to Polestar's PUBLIC Nav API
-- (docs/ARCHITECTURE.md "Nav API", version 1: Navigate(owner, uiMapID, x, y, title) / Cancel(owner) / Active()) and its walking route
-- read back (Polestar.Nav.GetRouteGeometry(): each leg's kind and points {c, wx, wy}) for the app to draw. Polestar draws its own
-- arrow as always; nothing of the game is changed by this. The app taps the pad row "pnav":
--   36, m1, m2, m3, x1, x2, y1, y2   GO: the target (uiMapID in three base-36 digits, x / y in two each: 1296 steps)
--   37                                KEEP: the app still wants it (none for KEEP_S: cancelled)
--   39                                CANCEL
--   38, 8 / 38, 9                     pn4 / ps4: the light blue Polestar row holds / not (WC.pnav.psOn; see below)
--   38, 12, op, s1, s2, args, k       pn8 / pg1: a framed command of the Polestar tab (WC.pg, POLESTAR TAB below)
-- Answers {"type":"pnav", op, ok, why, have} (have = Polestar's API is there); the route as {"type":"pnavroute", legs = {{k, c, p}}}
-- (p = wx, wy pairs, at most PTS points in all), sent when it changes.
-- pn4 (the user, 2026-11-11: "Okay now I actually do have a polestar objective that is not in my bag and not telling me where to go",
-- then: Polestar's own arrow stays hidden, DS Forever's compass leads): the app SAYS when its light blue Polestar row holds -
--   38, 8                             PS ON: the row holds (re-sent every 20 s while it does; none for KEEP_S: off)
--   38, 9                             PS OFF
-- (38's next tap within 2 s; 0-7 stay pq1's mask, an older add-on ignores 8 / 9). While on (WC.pnav.psOn) the compass follows
-- Polestar's own waypoint whatever the GO (Trail.lua C.targets cp37: cp35 only guessed it from the GO matching the step within
-- 0.002, which the app re-sends only past 0.004), and Polestar's route is read whoever owns its target: Polestar drops our GO at
-- every step change (Polestar Nav/Nav.lua stepMoved: STEP_CHANGED / GUIDE_CHANGED clear its override) and guides its own step
-- itself, whose route geom() refused as not ours - no pnavroute (no line on the bottom map) and no WC.pnav.legs (no path marker).
WC.pnav = { active = false, keepAt = 0, digits = nil, digitsAt = 0, sig = nil, sentAt = 0, KEEP_S = 60, PTS = 240, PTS_FULL = 2000, OWNER = "DSForever" }
-- pn8 / pg1 (the user, 2026-11-16: "if Polestar is active it should have its own tab at the top of the quests tab"): 38 then 12 = a
-- framed command of the Polestar tab follows (WC.pg, POLESTAR TAB below); 38's 0-11 unchanged; every pnav doc says pn8.
-- pn6 / ps5 (int/1429): ps-compass pn3-pn5 / ps4 and ps-noloc-guide ps4 in one file, the two signals one.
-- pn7 / ps6 / pk1 (the user, 2026-11-12: "we need to make a way to skip a polestar objective, idealy in the home map moduale with X or
-- Y, maybe we also add a previous step button? idk"; the picks: X Skip, Y Previous = "Undo my last skip", no confirm, Home's map + the
-- Map room + the pause wheel): 38 then 10 = SKIP Polestar's shown step, 38 then 11 = PREVIOUS (the last skip undone); see WC.pskip.
-- int/1429: ONE signal for both (ps-compass pn4's "row holds" and ps-noloc-guide ps4's "row picked"): 38 then 8 / 9, sent by the
-- app's PolestarNav.tick only (at every change and every 20 s while on), forgotten after KEEP_S (60 s); ONE reader, WC.pnav.psOn(),
-- used by the compass / geom code here and Trail.lua and by PadMap's starter-item arming (an item-started quest's item on Y only
-- while the row holds)
function WC.pnav.api()
    local P = _G.Polestar
    if type(P) == "table" and type(P.Nav) == "table" and type(P.Nav.API) == "table" and type(P.Nav.API.Navigate) == "function" then
        return P.Nav.API
    end
end
function WC.pnav.say(op, ok, why)
    pcall(function()
        WC.send(WC.encode({ type = "pnav", v = "pn9", op = op, ok = ok and true or false, why = why, have = WC.pnav.api() ~= nil }))
        WC.push()
    end)
end
function WC.pnav.go(m, x, y)
    local api = WC.pnav.api()
    if not api then return WC.pnav.say("go", false, "no Polestar") end
    local okN, res = pcall(api.Navigate, WC.pnav.OWNER, m, x, y, "DS Forever")
    if not okN or res == false then return WC.pnav.say("go", false, okN and "refused" or tostring(res):sub(1, 120)) end
    -- ps3 (the user, 2026-11-11: "also the compass is still tracking my focused wow quest"): the GO kept (m, x, y, goAt), so the
    -- top-screen compass (Trail.lua C.targets) can tell when it IS Polestar's own step
    WC.pnav.active, WC.pnav.keepAt, WC.pnav.sig = true, GetTime(), nil
    WC.pnav.m, WC.pnav.x, WC.pnav.y, WC.pnav.goAt = m, x, y, GetTime()
    WC.pnav.say("go", true)
end
-- pn4: the app's light blue row holds (its 38, 8 within KEEP_S)
function WC.pnav.psOn()
    local at = WC.pnav.psAt
    return type(at) == "number" and GetTime() - at <= WC.pnav.KEEP_S
end
function WC.pnav.cancel(why)
    if not WC.pnav.active then return end
    local api = WC.pnav.api()
    if api and type(api.Cancel) == "function" then pcall(api.Cancel, WC.pnav.OWNER) end
    WC.pnav.active, WC.pnav.sig, WC.pnav.m = false, nil, nil
    WC.pnav.legs, WC.pnav.legSig, WC.pnav.legsAt = nil, nil, nil       -- pn3: the compass's path marker goes with it
    WC.pnav.say("cancel", true, why)
end
-- cd1 THE CORPSE RUN THROUGH POLESTAR (r1664; the user, 2026-12-09: "would it be possible to have the dead pathing use polestars paths
-- instead of pointing straight to my body?"; their pick: follow Polestar and say why). As a ghost Polestar's own death helper (its
-- QoL/Death.lua, on by default) holds its arrow on the faster of the corpse and the nearest Spirit Healer (Polestar.Nav.Hold, over
-- every other target, our GO included): Active() then names no owner, and geom() refused that route as not ours - the corpse path
-- fell back to the straight dots. While a ghost with Polestar holding, its route IS the way back: read whoever set it. Read only
-- (UnitIsGhost, Polestar.Nav.IsHeld); nothing of Polestar's or the game's is changed.
function WC.pnav.ghostHeld()
    local okG, g = pcall(UnitIsGhost, "player")
    if not okG or g ~= true then return false end
    local N = type(_G.Polestar) == "table" and _G.Polestar.Nav or nil
    if type(N) ~= "table" or type(N.IsHeld) ~= "function" then return false end
    local okH, h = pcall(N.IsHeld)
    return okH and h == true
end
-- cd1: Polestar's death advice (its public Polestar.QoL.GetDeathAdvice()) for the app's line and the route's end:
--   {"type":"pdeath", v = "cd1", c = "corpse" | "healer" | "inside", s = resurrection sickness (s), via = 1 (the corpse is inside a
--   dungeon: its entrance stands for it), x / y / cn = where the walk ends (Polestar's world yards and continent: the corpse, the
--   entrance or the Spirit Healer; none for "inside" with no entrance known), hy / cy = the Spirit Healer's / the corpse's yards}
--   or {"type":"pdeath", v = "cd1", none = true} once there is none (alive again, the helper off, no Polestar).
function WC.pnav.death()
    local Q = type(_G.Polestar) == "table" and _G.Polestar.QoL or nil
    if type(Q) ~= "table" or type(Q.GetDeathAdvice) ~= "function" then return nil end
    local ok, a = pcall(Q.GetDeathAdvice)
    if not ok or type(a) ~= "table" then return nil end
    local function n(v)
        if type(v) ~= "number" or v ~= v then return nil end
        if type(issecretvalue) == "function" and issecretvalue(v) then return nil end
        return v
    end
    local c = a.choice
    if c ~= "corpse" and c ~= "healer" and c ~= "inside" then return nil end
    local d = { type = "pdeath", v = "cd1", c = c }
    if n(a.sickness) then d.s = math.floor(a.sickness + 0.5) end
    if a.via then d.via = 1 end
    local ex, ey, ec
    if c == "healer" then ex, ey, ec = a.healerWX, a.healerWY, a.healerC
    elseif c == "corpse" then ex, ey, ec = a.corpseWX, a.corpseWY, a.corpseC end
    if n(ex) and n(ey) then d.x, d.y = math.floor(ex * 10 + 0.5) / 10, math.floor(ey * 10 + 0.5) / 10 end
    if n(ec) then d.cn = ec end
    if n(a.healerYards) then d.hy = math.floor(a.healerYards + 0.5) end
    if n(a.corpseYards) then d.cy = math.floor(a.corpseYards + 0.5) end
    return d
end
-- cd1: the advice sent when it changes (and every 10 s while it stands), "none" once after it goes
function WC.pnav.deathTick()
    local P = WC.pnav
    local d = P.death()
    if d then
        local sig = table.concat({ d.c, tostring(d.s), tostring(d.via), tostring(d.x), tostring(d.y), tostring(d.cn) }, ",")
        if sig ~= P.dSig or GetTime() - (P.dAt or 0) > 10 then
            P.dSig, P.dAt = sig, GetTime()
            pcall(function() WC.send(WC.encode(d)); WC.push() end)
        end
    elseif P.dSig then
        P.dSig, P.dAt = nil, nil
        pcall(function() WC.send(WC.encode({ type = "pdeath", v = "cd1", none = true })); WC.push() end)
    end
end
-- the route Polestar is guiding now, as legs of world points (only while the guidance is ours).
-- pn3 (the user, 2026-11-11: "keep players on path so that they don't resort to walking at the final objective"): full = the
-- compass's copy (Trail.lua C.pathAhead steers by it): every point Polestar gave (its walk paths are corner points; thinned to PTS
-- for the app, a long journey lost the current walk's corners and the 30 yd look-ahead cut across them - through a building, over
-- a cliff edge). Only past PTS_FULL points in all (a safety cap) is it thinned. raw = Polestar's legs already read (the ticker's
-- one read for both copies); else read here.
function WC.pnav.geom()
    local P = _G.Polestar
    local api = WC.pnav.api()
    WC.pnav.geomWhy = "noapi"                                           -- pn5: why geom() gave nothing (the pnavt diag's gw)
    if not (P and api and type(P.Nav.GetRouteGeometry) == "function") then return nil end
    if type(api.Active) == "function" then
        local okA, act, owner = pcall(api.Active)
        -- pn4: while the app's Polestar row holds, Polestar's own target (its step, after it dropped our GO) is the one we want too
        if okA and not act then WC.pnav.geomWhy = "inactive"; return nil end
        -- cd1: as a ghost, Polestar's held corpse run (or Spirit Healer) is read whoever set it
        if okA and owner ~= WC.pnav.OWNER and not WC.pnav.psOn() and not WC.pnav.ghostHeld() then WC.pnav.geomWhy = "owner"; return nil end
    end
    local okG, legs = pcall(P.Nav.GetRouteGeometry)
    if not okG or type(legs) ~= "table" then WC.pnav.geomWhy = okG and "none" or "err"; return nil end
    WC.pnav.geomWhy = "ok"
    -- pn2 (the user, 2026-11-11: "the polestar option in quest tracking in home should also show the path on the bottom map"): Polestar
    -- answers { legs = { ... } } (Nav/Walk.lua), not the legs themselves - read as a list it gave no route at all
    if type(legs.legs) == "table" then legs = legs.legs end
    return legs
end
-- pn5 (the user, 2026-11-11: "Okay now I actually do have a polestar objective that is not in my bag and not telling me where to go";
-- the device's no-goal / no-line case was not reproduced off-device): one line every 10 s while a GO of ours, the app's word or a
-- Polestar step with a spot stands - what Polestar's Nav says (API.Active: act, its owner; Nav.GetTarget's map and 0-100 point),
-- what geom() gave (gm: "nil", "err" or the legs and points), our GO (m, x, y), the word (on, said) and the step read (ps: nil /
-- none / nl / loc, its frame fr). It rides the next flush: no push of its own. Read only.
WC.pnav.DIAG_S = 10
function WC.pnav.diag(okG, raw)
    local P = WC.pnav
    local S = type(WC.pstep) == "table" and WC.pstep.last or nil
    local psLoc = type(S) == "table" and not S.none and not S.nl and type(S.m) == "number"
    if not (P.active or P.psOn() or psLoc) then return end
    local now = GetTime()
    if P.diagAt and now - P.diagAt < P.DIAG_S then return end
    P.diagAt = now
    local api = P.api()
    local act, own
    if api and type(api.Active) == "function" then
        local okA, a, o = pcall(api.Active)
        if okA then act, own = a and true or false, type(o) == "string" and o or nil else act = "err" end
    end
    local tm, tx, ty
    local PN = type(_G.Polestar) == "table" and _G.Polestar.Nav or nil
    if type(PN) == "table" and type(PN.GetTarget) == "function" then
        local okT, t = pcall(PN.GetTarget)
        if okT and type(t) == "table" and type(t.map) == "number" and type(t.x) == "number" and type(t.y) == "number" then
            tm, tx, ty = t.map, math.floor(t.x * 10 + 0.5) / 10, math.floor(t.y * 10 + 0.5) / 10
        end
    end
    local gm = "nil"
    if not (P.active or P.psOn()) then gm = "-"
    elseif not okG then gm = "err"
    elseif type(raw) == "table" then
        local nl, np = 0, 0
        for _, leg in ipairs(raw) do
            if type(leg) == "table" and type(leg.pts) == "table" then nl = nl + 1; np = np + #leg.pts end
        end
        gm = nl .. "/" .. np
    end
    local ps = S == nil and "nil" or (S.none and "none") or (S.nl and "nl") or (psLoc and "loc") or "?"
    -- pn10 (the user, 2026-12-05: "We are still missing the path on the quest"; 1596's diag: act true, own ours, gw ok, gm 0/0 - Polestar
    -- answers an EMPTY route): is its walking router there? Read only: the client's loaded flags and Polestar's own getters
    local function loadedA(name)
        local f = C_AddOns and C_AddOns.IsAddOnLoaded
        if type(f) ~= "function" then return "-" end
        local ok, a, b = pcall(f, name)
        if not ok then return "err" end
        local v = (b ~= nil) and b or a
        return (v == true and 1) or 0
    end
    local PS = type(_G.Polestar) == "table" and _G.Polestar or nil
    local nr, ho, ta, eng, nwhy
    if PS then
        if type(PS.Get) == "function" then local ok, v = pcall(PS.Get, "nav.navRouting"); if ok then nr = (v == false) and 0 or 1 end end
        if type(PN) == "table" then
            if type(PN.HandedOff) == "function" then local ok, v = pcall(PN.HandedOff); if ok then ho = v and 1 or 0 end end
            eng = (PN.Path ~= nil) and 1 or 0
            local T = PN.travel
            if type(T) == "table" and type(T.Active) == "function" then local ok, v = pcall(T.Active); if ok then ta = v and 1 or 0 end end
        end
        if loadedA("Polestar_Nav") == 0 and type(PS.Data) == "table" and type(PS.Data.Info) == "function" then
            local ok, i = pcall(PS.Data.Info, "Polestar_Nav")
            if ok and type(i) == "table" then nwhy = type(i.reason) == "string" and i.reason or "none" end
        end
    end
    pcall(function()
        WC.send(WC.encode({ type = "cap", probe = "pnavt", v = "pn9", act = act, own = own, tm = tm, tx = tx, ty = ty, gm = gm,
            a = P.active and true or false, gom = P.m, gox = P.x and math.floor(P.x * 10000 + 0.5) / 10000 or nil,
            goy = P.y and math.floor(P.y * 10000 + 0.5) / 10000 or nil, on = P.psOn(), said = P.psSaid == true,
            legs = type(P.legs) == "table" and #P.legs or 0, ps = ps, fr = type(S) == "table" and S.fr or nil,
            psm = psLoc and S.m or nil, gw = P.geomWhy,
            nv = loadedA("Polestar_Nav"), ek = loadedA("Polestar_Nav_EK"), ka = loadedA("Polestar_Nav_Kalimdor"),
            gl = (_G.Polestar_NavEngine ~= nil) and 1 or 0, eng = eng, nr = nr, ho = ho, ta = ta, nwhy = nwhy,
            fo = P.following and 1 or 0 }))
    end)
end
function WC.pnav.route(full, raw)
    local legs = raw
    if type(legs) ~= "table" then
        legs = WC.pnav.geom()
        if not legs then return nil end
    end
    local n = 0
    for _, leg in ipairs(legs) do if type(leg) == "table" and type(leg.pts) == "table" then n = n + #leg.pts end end
    local step = math.max(1, math.ceil(n / (full and WC.pnav.PTS_FULL or WC.pnav.PTS)))
    local out, sig = {}, {}
    for _, leg in ipairs(legs) do
        if type(leg) == "table" and type(leg.pts) == "table" then
            local p, c = {}, nil
            local cnt = #leg.pts
            for i = 1, cnt do
                if i == 1 or i == cnt or (i - 1) % step == 0 then
                    local pt = leg.pts[i]
                    if type(pt) == "table" then
                        local wx, wy = pt.wx or pt[2], pt.wy or pt[3]
                        c = c or pt.c or pt[1]
                        if type(wx) == "number" and type(wy) == "number" then
                            p[#p + 1] = math.floor(wx * 10 + 0.5) / 10; p[#p + 1] = math.floor(wy * 10 + 0.5) / 10
                        end
                    end
                end
            end
            local k = type(leg.kind) == "string" and leg.kind or "walk"
            if #p >= 4 then
                out[#out + 1] = { k = k, c = type(c) == "number" and c or nil, p = p }
                sig[#sig + 1] = k .. #p .. ":" .. p[1] .. "," .. p[#p]
            end
        end
    end
    return out, table.concat(sig, "|")
end

-- ---------------------------------------------------------------- THE APP'S CUSTOM PIN ON THE COMPASS (cpin1, pnav docs pn9)
-- The user (2026-11-30: "On both maps I want to be able to press A in an empty space to set and focus a custom pin", then for the top
-- screen: "Yes, add it"): while DS Forever's own custom pin is the focus, the top-screen compass (Trail.lua C.targets) leads to it - its
-- arrow and distance, our own frames only. Nothing of the game is touched: no user waypoint, no super-track, no CVar; only this state.
-- The app taps the pad row "pnav" after 38 (CustomPinTell; 38's 0-12 unchanged, an older add-on ignores 13-15):
--   38, 13, m1, m2, m3, x1, x2, x3, y1, y2, y3   the pin: its uiMapID (three base-36 digits) and its spot on that map, three each
--                                                 ((d1 * 36 + d2) * 36 + d3) / 46655 * 3 - 1: -1..2, a spot past the map's edge too)
--   38, 15                                       keep: still the focus (every 20 s; no word for KEEP_S: forgotten)
--   38, 14                                       none: cleared, reached or unfocused
-- each digit within TAP_S of the tap before it; a late or other tap drops a half-said pin (the pin before it stays).
WC.cpin = { KEEP_S = 60, TAP_S = 2, N = 9 }
function WC.cpin.start() WC.cpin.d, WC.cpin.dAt = {}, GetTime() end
function WC.cpin.taking() return WC.cpin.d ~= nil end
-- one tap while a pin is being said: true = it was the pin's digit
function WC.cpin.tap(col)
    local K = WC.cpin
    local d = K.d
    if not d then return false end
    if type(col) ~= "number" or col > 35 or GetTime() - (K.dAt or 0) > K.TAP_S then K.d = nil; return false end
    K.dAt = GetTime()
    d[#d + 1] = col
    if #d == K.N then
        K.d = nil
        local function v(i) return ((d[i] * 36 + d[i + 1]) * 36 + d[i + 2]) / 46655 * 3 - 1 end
        K.m, K.x, K.y, K.at = (d[1] * 36 + d[2]) * 36 + d[3], v(4), v(7), GetTime()
    end
    return true
end
function WC.cpin.keep() if WC.cpin.m then WC.cpin.at = GetTime() end end
function WC.cpin.clear() WC.cpin.m, WC.cpin.x, WC.cpin.y, WC.cpin.at, WC.cpin.d = nil, nil, nil, nil, nil end
-- the pin the compass leads to: uiMapID, x, y on it; nothing when none (or no word from the app for KEEP_S)
function WC.cpin.get()
    local K = WC.cpin
    if not K.m or not K.at then return end
    if GetTime() - K.at > K.KEEP_S then K.clear(); return end
    return K.m, K.x, K.y
end

if WC.pad and type(WC.pad.op) == "function" then
    WC.pad.op("pnav", "pnav", function(_, col)
        if type(col) ~= "number" then return end
        local P = WC.pnav
        local desk = P.deskAt and GetTime() - P.deskAt <= 2
        P.deskAt = nil
        -- pg1 (the Polestar tab): a framed command in progress takes its taps 0-35, each within 2 s of the one before it; any tap 36-39
        -- (or a late one) ends it unfinished - nothing called - and goes on below as before
        if P.fr then
            local fr = P.fr
            P.fr = nil
            if col <= 35 and GetTime() - fr.at <= WC.pg.TAP_S then
                fr.at = GetTime()
                fr.d[#fr.d + 1] = col
                if not WC.pg.frameTap(fr) then P.fr = fr end
                return
            end
        end
        -- cpin1: the custom pin's digits (38, 13 then nine), each within TAP_S; anything else ends it unfinished and goes on below
        if type(WC.cpin) == "table" and WC.cpin.taking() and WC.cpin.tap(col) then return end
        -- pq1: 38 = Polestar's automation mask follows (WC.pqol), the next tap 0-7 within 2 s is it
        if col == 38 then P.digits = nil; P.qolAt = GetTime(); return end
        if P.qolAt and col <= 7 and GetTime() - P.qolAt <= 2 then P.qolAt = nil; return pcall(WC.pqol.choose, col) end
        if P.qolAt and (col == 8 or col == 9) and GetTime() - P.qolAt <= 2 then             -- pn4 / ps4: the Polestar row holds / not (WC.pnav.psOn)
            P.qolAt = nil
            P.psAt, P.psSaid = (col == 8) and GetTime() or nil, true             -- (psSaid: this app says; Trail.lua stops guessing)
            return
        end
        if P.qolAt and (col == 10 or col == 11) and GetTime() - P.qolAt <= 2 then           -- pk1 / pk3: skip / previous (WC.pskip), in a fight too
            P.qolAt = nil
            if type(WC.pskip) == "table" then pcall(col == 10 and WC.pskip.skip or WC.pskip.prev) end
            return
        end
        if P.qolAt and col == 12 and GetTime() - P.qolAt <= 2 then                         -- pg1: a framed command follows (WC.pg)
            P.qolAt = nil
            if type(WC.pg) == "table" then P.fr = { at = GetTime(), d = {} } end
            return
        end
        if P.qolAt and col >= 13 and col <= 15 and GetTime() - P.qolAt <= 2 then          -- cpin1: the custom pin / none / keep
            P.qolAt = nil
            if type(WC.cpin) ~= "table" then return end
            if col == 13 then WC.cpin.start() elseif col == 14 then WC.cpin.clear() else WC.cpin.keep() end
            return
        end
        -- DS Forever Desktop's word (Safety dr2): 38, 37, then 16 = the handheld is here, 17 = it has gone. Not behind the 38 alone: 16 and
        -- 17 are Polestar commands too (38, 12, op), and one lost 12 would say the goodbye while the player plays. No command has a 37 there
        if P.qolAt and col == 37 and GetTime() - P.qolAt <= 2 then P.deskAt = GetTime() end
        if desk and (col == 16 or col == 17) then
            P.qolAt = nil
            if type(WC.drive) == "table" and type(WC.drive.tap) == "function" then pcall(WC.drive.tap, col) end
            return
        end
        P.qolAt = nil
        if col == 39 then P.digits = nil; return P.cancel("asked") end
        if col == 37 then P.keepAt = GetTime(); return end
        if col == 36 then P.digits = {}; P.digitsAt = GetTime(); return end
        if col <= 35 and P.digits and GetTime() - P.digitsAt <= 2 then
            local d = P.digits
            d[#d + 1] = col
            if #d == 7 then
                P.digits = nil
                P.go((d[1] * 36 + d[2]) * 36 + d[3], (d[4] * 36 + d[5]) / 1295, (d[6] * 36 + d[7]) / 1295)
            end
        end
    end)
end

-- pn10 (the user, 2026-12-05: "We are still missing the path on the quest"; test 1597's diag: Polestar_Nav loaded, real paths on, no
-- hand-off, our target active, and still an EMPTY route): Polestar 0.4.4.2 searches a walk only from its arrow's samples (Nav.Sample),
-- and with the arrow hidden (DS Forever's compass leads) only while a FOLLOWER is registered or its own route lines draw (Polestar
-- Nav/Journey.lua updateSampler, #3828). DS Forever registers as one through Polestar's public API (Nav.API.Follow / Unfollow, no
-- options: the game's pin and Polestar's arrow are left as they are) while it guides through Polestar (our GO, or the app's light blue
-- row holds), and only then; nothing is saved and no setting is touched. The callback only marks the route to be read again.
function WC.pnav.follow(want)
    local P = WC.pnav
    local api = P.api()
    if not (api and type(api.Follow) == "function" and type(api.Unfollow) == "function") then P.following = false; return end
    if want and not P.following then
        local ok, res = pcall(api.Follow, P.OWNER, function() P.sig = nil end)
        P.following = ok and res ~= false
    elseif not want and P.following then
        pcall(api.Unfollow, P.OWNER)
        P.following = false
    end
end

do
    local f = CreateFrame("Frame")
    pcall(function() f:RegisterEvent("PLAYER_LOGOUT") end)
    f:SetScript("OnEvent", function() pcall(WC.pnav.cancel, "log out"); pcall(WC.pnav.follow, false) end)
    -- once a second while ours: the route when it changed (and every 10 s anyway); no word from the app for KEEP_S: cancelled
    C_Timer.NewTicker(1, function()
        local P = WC.pnav
        -- pn4: also while the app's Polestar row holds with no GO of ours in force (Polestar guiding its step itself)
        if P.active and GetTime() - P.keepAt > P.KEEP_S then pcall(P.cancel, "no word from the app") end
        -- cd1: also while a ghost with Polestar holding its corpse run (its route is the way back, whoever set it)
        local okH, gh = pcall(P.ghostHeld)
        gh = okH and gh == true
        pcall(P.deathTick)
        pcall(P.follow, P.active or P.psOn() or gh)
        local okG, raw = false, nil
        if P.active or P.psOn() or gh then okG, raw = pcall(P.geom) end
        pcall(P.diag, okG, raw)
        if not P.active and not P.psOn() and not gh then
            if P.legs then P.legs, P.legSig, P.legsAt = nil, nil, nil end
            return
        end
        local okR, legs, sig = false, nil, nil
        if okG and raw then okR, legs, sig = pcall(P.route, false, raw) end
        -- pn3 (the user, 2026-11-11: "The polestar doted line needs its own kind of marker to point on the compass to keep players on
        -- path"): the last read route kept for the top-screen compass's path marker (Trail.lua C.pathAhead), every second, UNTHINNED
        -- (route(true): every corner, the app's copy is thinned); nil when there is none (Polestar no longer guiding for us)
        local okF, full, fsig = false, nil, nil
        if okR and legs then okF, full, fsig = pcall(P.route, true, raw) end
        if okF and full then P.legs, P.legSig, P.legsAt = full, fsig, GetTime() else P.legs, P.legSig, P.legsAt = nil, nil, nil end
        if not okR or not legs then return end
        if sig ~= P.sig or GetTime() - P.sentAt > 10 then
            P.sig, P.sentAt = sig, GetTime()
            pcall(function() WC.send(WC.encode({ type = "pnavroute", v = "pn9", legs = legs })); WC.push() end)
        end
    end)
end

-- ---------------------------------------------------------------- POLESTAR'S AUTOMATION, OFF BY DEFAULT (pq1)
-- The user (2026-11-11): "there needs to be a polestar setting added that is off by default for auto quest accept and auto vendor ...
-- and auto repair"; the picks: one switch for accepting AND turning in guide quests, "auto vendor" = selling greys and buying what a
-- step needs, Polestar keeps what DS Forever set (nothing put back at log out). Polestar's own options (its public namespace, Polestar
-- = ns: Get / Set, read live by its handlers): bit 1 quest = behavior.autoAccept + behavior.autoTurnin, bit 2 vendor = qol.sellJunk +
-- qol.buyGoals, bit 4 repair = qol.autoRepair. The choice is this character's (WowCompanionDB.pqol[name-realm], 0 = all off until the
-- app says otherwise) and written into Polestar at every log in and every choice, out of combat. Pad row "pnav": 38, then the mask.
-- Answers {"type":"pqol", have, m = what Polestar does now, w = the choice}.
WC.pqol = { PATHS = { { 1, "behavior.autoAccept" }, { 1, "behavior.autoTurnin" }, { 2, "qol.sellJunk" }, { 2, "qol.buyGoals" }, { 4, "qol.autoRepair" } } }
function WC.pqol.ns()
    local P = _G.Polestar
    if type(P) == "table" and type(P.Get) == "function" and type(P.Set) == "function" then return P end
end
-- pq2 (Safety k6, the 11-20 hunter, test build 1513): WC.charKey(), nil until the realm is known (an empty realm made "Name-")
function WC.pqol.key()
    return ((function() if type(WC.charKey) == "function" then return (WC.charKey()) end; local ok, k = pcall(function() local n, r = UnitName("player"), GetRealmName(); if type(n) == "string" and type(r) == "string" and n:find("%S") and r:find("%S") and r ~= "?" and r ~= "_" then return n .. "-" .. r end end); return ok and k or nil end)())
end
function WC.pqol.want()
    local db = type(WowCompanionDB) == "table" and type(WowCompanionDB.pqol) == "table" and WowCompanionDB.pqol or nil
    local k = WC.pqol.key()
    local v = db and k and db[k]
    return type(v) == "number" and v or 0
end
-- what Polestar does now, as the mask (a bit is on only when every option of it is on)
function WC.pqol.now()
    local P = WC.pqol.ns()
    if not P then return nil end
    local m = 0
    for _, bit in ipairs({ 1, 2, 4 }) do
        local all = true
        for _, e in ipairs(WC.pqol.PATHS) do
            if e[1] == bit then
                local ok, v = pcall(P.Get, e[2])
                if not ok or v ~= true then all = false end
            end
        end
        if all then m = m + bit end
    end
    return m
end
function WC.pqol.apply()
    local P = WC.pqol.ns()
    if not P then return end
    if InCombatLockdown() then WC.pqol.pending = true; return end      -- Polestar's own listeners may touch its secure step button
    WC.pqol.pending = nil
    local w = WC.pqol.want()
    for _, e in ipairs(WC.pqol.PATHS) do
        local on = (math.floor(w / e[1]) % 2) == 1
        local ok, v = pcall(P.Get, e[2])
        if not ok or v ~= on then pcall(P.Set, e[2], on) end
    end
end
function WC.pqol.say()
    pcall(function()
        WC.send(WC.encode({ type = "pqol", v = "pq2", have = WC.pqol.ns() ~= nil, m = WC.pqol.now(), w = WC.pqol.want() }))
        WC.push()
    end)
end
function WC.pqol.choose(mask)
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
    if type(WowCompanionDB.pqol) ~= "table" then WowCompanionDB.pqol = {} end
    local k = WC.pqol.key()
    if k then WowCompanionDB.pqol[k] = mask end
    WC.pqol.apply()
    WC.pqol.say()
end
do
    local f = CreateFrame("Frame")
    pcall(function() f:RegisterEvent("PLAYER_ENTERING_WORLD") end)
    pcall(function() f:RegisterEvent("PLAYER_REGEN_ENABLED") end)
    f:SetScript("OnEvent", function(_, e)
        if e == "PLAYER_REGEN_ENABLED" and not WC.pqol.pending then return end
        pcall(WC.pqol.apply); WC.pqol.say()
    end)
    -- the state every 15 s (an app that connected later learns it); Polestar's own panel changed: ours again (it is the one switch)
    C_Timer.NewTicker(15, function()
        local n, w = WC.pqol.now(), WC.pqol.want()
        if n ~= nil and n ~= w and not InCombatLockdown() then pcall(WC.pqol.apply) end
        WC.pqol.say()
    end)
end

-- ---------------------------------------------------------------- POLESTAR'S OWN OBJECTIVE, READ (ps1)
-- The user (2026-11-11): "rather than syncing the tracked quest to polestar maybe we add a light blue objective to select from the
-- tracker list that has the polestar objective". Read only: Polestar's live guide step (Engine.GetLiveStep / GetStepView: the step's
-- title) and its waypoint (Engine.GetWaypoint: the goal the arrow leads to, its words, kind, map and point on Polestar's 0-100 scale)
-- go to the app as {"type":"pstep", t, g, k, q, m, x, y} (x / y 0..1), or {"type":"pstep", none = true} when Polestar has no step
-- (ps3: a step with no spot of its own: {t, g, k, q, nl = true}, no m / x / y; ps4: an item-started quest's accept adds it / ih / ic / itn;
-- ps7: a = the card's terse line of what to do, qt = an accept / turn-in's quest title, WC.pstep.action below; ps8: lb = Polestar is
-- looking at that done step, the doc is the live step's, WC.pstep.noLoc; ps9: a none's why);
-- sent when it changes and every 15 s. Nothing of Polestar or the game is changed.
-- ps2 (the user, 2026-11-11: "should probably be the default selection if its enabled when logging in"): every pstep carries b, this
-- login's stamp (time() when this file loaded: a new one at each login and /reload; not part of sig), so the app picks the light blue
-- row again at each login. The last read is kept (WC.pstep.last, every second) for the compass (Trail.lua C.targets).
WC.pstep = { sig = nil, sentAt = 0, boot = (type(time) == "function" and time()) or 0 }
function WC.pstep.read()
    local P = _G.Polestar
    local E = type(P) == "table" and type(P.Engine) == "table" and P.Engine or nil
    if not (E and type(E.GetWaypoint) == "function") then return nil end
    local okW, wp = pcall(E.GetWaypoint)
    if not okW or type(wp) ~= "table" or type(wp.map) ~= "number" or type(wp.x) ~= "number" or type(wp.y) ~= "number" then
        return WC.pstep.noLoc(E)
    end
    local title, quest, act, qt
    if type(E.GetStepView) == "function" and type(wp.stepIndex) == "number" then
        local okV, v = pcall(E.GetStepView, wp.stepIndex)
        if okV and type(v) == "table" then
            title = type(v.title) == "string" and v.title or nil
            local gv = type(v.goals) == "table" and type(wp.goalIndex) == "number" and v.goals[wp.goalIndex] or nil
            if type(gv) == "table" and type(gv.quest) == "number" then quest = gv.quest end
            act, qt = WC.pstep.action(gv)                               -- ps7: the terse line, an accept / turn-in's quest title
        end
    end
    -- ps4 (the user, 2026-11-11: "Okay now I actually do have a polestar objective that is not in my bag and not telling me where to
    -- go"): a guide point in Polestar's Era map frame (wp.f = "e": Engine.lua waypointOf carries posOf's frame; Compat.lua MapToWorld
    -- reads it through ns.MapFrames.era, not the live map) is NOT live map percent - read raw, the app's GO, the compass and Home's map
    -- all put it somewhere else. Polestar's own Nav.LiveCoords (Nav/Nav.lua: what its Bridges hand TomTom and the game's pin) turns it
    -- into the live frame; when it cannot, the step goes as one with no spot (no wrong GO). Read only.
    local m, x, y = wp.map, wp.x, wp.y
    if wp.f ~= nil then
        local LC = type(P.Nav) == "table" and P.Nav.LiveCoords or nil
        local okC, lm, lx, ly = false, nil, nil, nil
        if type(LC) == "function" then okC, lm, lx, ly = pcall(LC, wp) end
        if not (okC and type(lm) == "number" and type(lx) == "number" and type(ly) == "number") then
            local d = WC.pstep.noLoc(E)
            if type(d) == "table" and not d.none then d.fr = tostring(wp.f) end
            return d
        end
        m, x, y = lm, lx, ly
    end
    -- ps4: its world spot too (wx, wy yards and continent c, the game's own conversion), so Home's small map can mark a step on
    -- another map of the same continent (MapView's goal disc pinned at the rim on the way to it)
    local wx, wy, c
    pcall(function()
        local cont, v = C_Map.GetWorldPosFromMapPos(m, CreateVector2D(x / 100, y / 100))
        if type(cont) == "number" and type(v) == "table" and type(v.x) == "number" and type(v.y) == "number" then
            wx, wy, c = math.floor(v.x * 10 + 0.5) / 10, math.floor(v.y * 10 + 0.5) / 10, cont
        end
    end)
    return {
        t = title, g = type(wp.label) == "string" and wp.label or nil, k = type(wp.kind) == "string" and wp.kind or nil, q = quest,
        m = m, x = math.floor(x * 100 + 0.5) / 10000, y = math.floor(y * 100 + 0.5) / 10000,
        wx = wx, wy = wy, c = c, fr = wp.f ~= nil and tostring(wp.f) or nil, a = act, qt = qt,
    }
end
-- ps7 (the user, 2026-12-01, test 1550: "I REALLY had when we have it like sort of minimized with no objective during something
-- thats like "Accept this quest""): the card's ONE line of what to do, terse, for every step kind, from Polestar's own goal row
-- (Engine.GetStepView's goals: t, text, npcName, subject / subjectKind, progress, status). An accept reads "Accept from <NPC>" and a
-- turn-in "Turn in to <NPC>" (Polestar's own text names only the quest, the card's title then: qt); every other kind is Polestar's
-- own words (its goalText: "Talk to X", "Go to X", "Fly to X", "Use X", "Kill X", "Collect X from Y", ...), with the count still to
-- make ("Kill Cave Yeti 3/10") when Polestar tracks it as progress. Plain values only (WC.isPlain); nil when there is nothing plain.
-- Returns the line and, for an accept / turn-in, the quest's title. Read only.
function WC.pstep.action(gv)
    if type(gv) ~= "table" then return nil end
    local function plain(s)
        if type(s) ~= "string" or s == "" then return nil end
        if WC.isPlain and not WC.isPlain(s) then return nil end
        return s
    end
    local t = gv.t
    local who = plain(gv.npcName)
    local qt = (t == "accept" or t == "turnin") and gv.subjectKind == "quest" and plain(gv.subject) or nil
    local line
    if t == "accept" then line = who and ("Accept from " .. who) or plain(gv.text)
    elseif t == "turnin" then line = who and ("Turn in to " .. who) or plain(gv.text)
    else line = plain(gv.text) end
    local p = gv.progress
    -- ps9: plain first - a secret count is never compared (a comparison of one throws, and the whole step doc went with it)
    if line and type(p) == "table" and gv.status ~= "done" and type(p.cur) == "number" and type(p.max) == "number"
        and (not WC.isPlain or (WC.isPlain(p.cur) and WC.isPlain(p.max))) and p.max > 1 then
        local n = math.floor(p.cur) .. "/" .. math.floor(p.max)
        if not line:find(n, 1, true) then line = line .. " " .. n end
    end
    return line, qt
end
-- ps3 (the user, 2026-11-11: "The polestar tracked quest went missing from my quests"): a step with no fixed spot (talk / use / train /
-- recruit goals) has no waypoint (Engine.GetWaypoint nil) while Polestar still guides it, so the light blue row went away. Such a step
-- is read from Engine.GetStepIndex + GetStepView instead and sent with nl = true and no m / x / y: its title, the goal the guide marks
-- (else its first open one) - that goal's words when plain, and its quest (else the first open goal's). {none = true} only when
-- Polestar has no current step (no guide, or the guide is done). Read only, as ps1.
-- ps3 review (the user, 2026-11-11, same report): {none = true} too where Polestar's own arrow has nothing to point at
-- (Engine.lua findWaypoint): a step with no focus group (v.focus nil: every blocking goal done, e.g. a done step paged back to
-- with Prev, which GetStepIndex returns as the pin) and a Class guide this character cannot start yet (Engine.StartGate) on its
-- live step. The quest only ever comes from an open goal, so a done (turned in) quest never reaches the app's focus sync.
-- ps9 (the user, 2026-12-01, test 1552: "take a look at my screen, my polestar still shows blank" - Polestar's own window on a quest
-- step, Home's "Polestar · <zone>" header with no row under it): every none says WHY (the doc's why; the app logs each change,
-- PolestarStep.diag, no names): api / steperr / nostep / viewerr / noview / gate / done / nowords / lbdone, and the tick's err (read
-- threw). And a step is shown whenever it has an open goal: a live step with no focus group (v.focus nil: its open goals are ones
-- that do not hold the step - optional ones, a turn-in waiting on a hand-ticked objective - so Polestar's arrow has nothing) no
-- longer empties the row, nor does a GetStepIndex with no answer (the live step, Engine.GetLiveStep, is read then). Read only.
function WC.pstep.noLoc(E)
    local function none(why) return { none = true, why = why } end
    if type(E.GetStepIndex) ~= "function" or type(E.GetStepView) ~= "function" then return none("api") end
    local okI, i = pcall(E.GetStepIndex)
    if not okI or type(i) ~= "number" then
        local okL, l = false, nil
        if type(E.GetLiveStep) == "function" then okL, l = pcall(E.GetLiveStep) end
        if okL and type(l) == "number" then i = l else return none(okI and "nostep" or "steperr") end
    end
    local okV, v = pcall(E.GetStepView, i)
    if not okV then return none("viewerr") end
    if type(v) ~= "table" then return none("noview") end
    -- ps8 (the user's pick, 2026-12-01: "Keep the row, read-only: Home keeps showing the live step with a 'looking back' mark"): Polestar
    -- LOOKING at a done step (its Prev / Goto: a look, v.focus nil, the live step v.live another one) no longer empties the row - the
    -- LIVE step's view is read instead (what to do now), with lb = the step looked at; the app marks the row "Looking back" and its A
    -- is Polestar's own Back (framed op 16: Engine.Goto(live), the away banner's). Read only: nothing of Polestar is moved here. No spot
    -- (nl): Polestar's arrow follows the step looked at, so a live point read here would be a guess.
    local lb
    if v.focus == nil and type(v.live) == "number" and v.live ~= i then
        local okL, lv = pcall(E.GetStepView, v.live)
        if okL and type(lv) == "table" then lb, i, v = i, v.live, lv end
    end
    if v.live == i and type(E.StartGate) == "function" and type(E.GetGuide) == "function" then
        local okG, gd = pcall(E.GetGuide)
        local id = okG and type(gd) == "table" and gd.id or nil
        if id ~= nil then
            local okS, gate = pcall(E.StartGate, id)
            if okS and gate then return none("gate") end
        end
    end
    local goals = type(v.goals) == "table" and v.goals or {}
    local function open(gv)
        return type(gv) == "table" and not gv.folded and gv.status ~= "done" and gv.status ~= "skipped" and gv.status ~= "na"
    end
    local pick = type(v.current) == "number" and type(goals[v.current]) == "table" and goals[v.current] or nil
    if pick and not open(pick) then pick = nil end
    if not pick then for _, gv in ipairs(goals) do if open(gv) then pick = gv; break end end end
    local quest = pick and type(pick.quest) == "number" and pick.quest or nil
    if not quest then for _, gv in ipairs(goals) do if open(gv) and type(gv.quest) == "number" then quest = gv.quest; break end end end
    local words = pick and type(pick.text) == "string" and pick.text ~= "" and pick.text or nil
    if words and WC.isPlain and not WC.isPlain(words) then words = nil end
    local title = type(v.title) == "string" and v.title ~= "" and v.title or nil
    if title and WC.isPlain and not WC.isPlain(title) then title = nil end
    if lb and not pick then return none("lbdone") end                    -- ps8: the live step has nothing open either
    if v.focus == nil and not pick then return none("done") end          -- ps9: no focus and nothing open (a done step on screen)
    if not title and not words then return none("nowords") end           -- (nothing to show: the row would have no words)
    local d = { t = title, g = words, k = pick and type(pick.t) == "string" and pick.t or nil, q = quest, nl = true, lb = lb }
    d.a, d.qt = WC.pstep.action(pick)                                    -- ps7
    WC.pstep.starter(d, pick)
    return d
end
-- ps4 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): a quest STARTED BY AN
-- ITEM in the bags (Polestar's accept goal with an item and no NPC / object: GetStepView's accept row with its `starter`) has no
-- waypoint, and with Polestar's own window and arrow hidden nothing said to use the item. The step's doc carries the item: it = the
-- item id, ih = it is in the bags (the bags' own plain count; a count the game will not give plainly: Polestar's starter.held),
-- ic = its icon, itn = its name (plain only). The app's light blue row shows "Use <item>" with Y; PadMap arms it as Y's quest item
-- while that row is picked (WC.pnav.psOn). Not yet held, Polestar's step is the collect (its own waypoint): nothing here.
function WC.pstep.starter(d, pick)
    if type(pick) ~= "table" or pick.t ~= "accept" or type(pick.item) ~= "number" then return end
    local it = pick.item
    local st = type(pick.starter) == "table" and pick.starter or nil
    local okC, n = pcall(function() return (C_Item and C_Item.GetItemCount or GetItemCount)(it) end)
    local held
    if okC and type(n) == "number" and (not WC.isPlain or WC.isPlain(n)) then held = n > 0
    else held = st ~= nil and st.held == true end
    local okI, ic = pcall(function() return (C_Item and C_Item.GetItemIconByID or GetItemIcon)(it) end)
    local name = st and type(st.item) == "string" and st.item ~= "" and st.item or nil
    if not name then
        local okN, nm = pcall(function() return (C_Item and C_Item.GetItemNameByID or GetItemInfo)(it) end)
        name = okN and type(nm) == "string" and nm ~= "" and nm or nil
    end
    if name and WC.isPlain and not WC.isPlain(name) then name = nil end
    d.it, d.ih = it, held and true or false
    d.ic = okI and type(ic) == "number" and (not WC.isPlain or WC.isPlain(ic)) and ic or nil
    d.itn = name
end
-- ---------------------------------------------------------------- POLESTAR: SKIP THE STEP, UNDO THE LAST SKIP (pk1, pk3)
-- pk3 (the user's picks, 2026-11-12): "Work in fights too" - Skip / Previous run in a fight as well (they only change Polestar's
-- guide, nothing protected; every Polestar call stays plain Lua, pcall'd, never a secure frame of ours: the pnav row is a PLAIN pad
-- row, whose clicks reach us in combat as out of it); "Mark pull keeps Auto Shot" (Hub.lua hub44); "Two rows is fine" (Home's map
-- keeps the merged quest's own row, pk2, unchanged). Also pk3: an answer carries u (the skips Previous can undo after it) and the
-- step doc goes out AT ONCE after a skip / previous (no wait for the 1 s tick), so Previous is there right after a Skip.
-- The user (2026-11-12): "we need to make a way to skip a polestar objective, idealy in the home map moduale with X or Y, maybe we also
-- add a previous step button? idk"; the picks: X Skip, Y Previous; Previous = "Undo my last skip" (the step last skipped comes back as
-- the live step); no confirm; on Home's map, in the Map room and on the pause wheel. The app taps the "pnav" row: 38 then 10 = SKIP,
-- 38 then 11 = PREVIOUS (an older add-on ignores both). Polestar's own plain Lua (third-party, GPL: never changed or bundled here):
-- Engine.Skip() skips the step shown (saved by Polestar, fires PLAYER_SKIPPED_STEP(guideId, step)), Engine.Unskip(i) opens step i
-- again, Engine.Goto(i) shows it (and un-skips it). Every skip (ours, or Polestar's own window / slash command, heard through
-- Polestar.On) goes on THIS character's stack for that guide (WowCompanionDB.pskip[name-realm][guideId], at most MAX), so Previous
-- walks back one skip per press; a step no longer skipped (done, brought back in Polestar's window) is dropped from it. In combat too
-- since pk3 (pk1 refused it). Answers {"type":"pskip", op, ok, why, i, u}; the step doc (pstep ps6) carries sk = Skip is there and
-- u = how many skips Previous can undo. Nothing of the game is changed.
WC.pskip = { MAX = 20 }
function WC.pskip.engine()
    local P = _G.Polestar
    local E = type(P) == "table" and type(P.Engine) == "table" and P.Engine or nil
    if E and type(E.Skip) == "function" and type(E.GetGuide) == "function" then return E, P end
end
-- the guide shown now: its id as Polestar keys it, and as our stack's key
function WC.pskip.guide(E)
    local okG, g = pcall(E.GetGuide)
    local id = okG and type(g) == "table" and g.id or nil
    if type(id) == "string" or type(id) == "number" then return id, tostring(id) end
end
-- this character's skips for guide [gk] (create: made when missing)
function WC.pskip.stack(gk, create)
    local who = WC.pqol.key()
    if not who or not gk then return nil end
    if type(WowCompanionDB) ~= "table" then if not create then return nil end; WowCompanionDB = {} end
    local db = WowCompanionDB.pskip
    if type(db) ~= "table" then if not create then return nil end; db = {}; WowCompanionDB.pskip = db end
    local mine = db[who]
    if type(mine) ~= "table" then if not create then return nil end; mine = {}; db[who] = mine end
    local st = mine[gk]
    if type(st) ~= "table" then if not create then return nil end; st = {}; mine[gk] = st end
    return st
end
function WC.pskip.push(guideId, step)
    if type(step) ~= "number" or guideId == nil then return end
    local st = WC.pskip.stack(tostring(guideId), true)
    if not st then return end
    if st[#st] == step then return end                                  -- (the event and our own call: once)
    for i = #st, 1, -1 do if st[i] == step then table.remove(st, i) end end
    st[#st + 1] = step
    while #st > WC.pskip.MAX do table.remove(st, 1) end
end
-- step [i] of guide [gid] is still skipped: Polestar's own saved skips when readable, else its step view
function WC.pskip.still(E, P, gid, i)
    if type(P.CharState) == "function" then
        local okC, cs = pcall(P.CharState)
        if okC and type(cs) == "table" and type(cs.skipped) == "table" then
            local sk = cs.skipped[gid]
            return type(sk) == "table" and sk[i] == true
        end
    end
    if type(E.GetStepView) ~= "function" then return true end
    local okV, v = pcall(E.GetStepView, i)
    return okV and type(v) == "table" and (v.status == "skipped" or v.status == "upcoming")
end
-- every skip heard, from anywhere (once: Polestar.On is its message bus)
function WC.pskip.listen()
    if WC.pskip.heard then return end
    local P = _G.Polestar
    if type(P) ~= "table" or type(P.On) ~= "function" then return end
    local ok = pcall(P.On, "PLAYER_SKIPPED_STEP", function(guideId, step) pcall(WC.pskip.push, guideId, step) end)
    if ok then WC.pskip.heard = true end
end
-- Skip there (true / false), and how many skips Previous can undo (the stack pruned of steps no longer skipped)
function WC.pskip.state()
    local E, P = WC.pskip.engine()
    if not E then return false, 0 end
    local gid, gk = WC.pskip.guide(E)
    if not gid then return false, 0 end
    local st = WC.pskip.stack(gk)
    if not st then return true, 0 end
    for i = #st, 1, -1 do if not WC.pskip.still(E, P, gid, st[i]) then table.remove(st, i) end end
    return true, #st
end
function WC.pskip.say(op, ok, why, i)
    local okS, sk, u = pcall(WC.pskip.state)                            -- pk3: the count after this press, for the app at once
    pcall(function()
        WC.send(WC.encode({ type = "pskip", v = "pk3", op = op, ok = ok and true or false, why = why, i = i,
            u = (okS and sk and type(u) == "number") and u or nil }))
        WC.push()
    end)
end
-- pk3: the step doc now (after a skip / previous), not at the next second
function WC.pskip.now()
    WC.pstep.sig = nil
    if type(WC.pstep.tick) == "function" then pcall(WC.pstep.tick) end
    -- pg1 review: the Polestar tab's summary at once too while it is open (its Y reads u: pk3's "Previous does nothing for ~1 s
    -- right after a Skip" must not come back on the tab)
    if type(WC.pg) == "table" and type(WC.pg.isOpen) == "function" and WC.pg.isOpen() then pcall(WC.pg.flush) end
end
function WC.pskip.skip()
    local E = WC.pskip.engine()
    if not E then return WC.pskip.say("skip", false, "no Polestar") end
    local gid = WC.pskip.guide(E)
    if not gid then return WC.pskip.say("skip", false, "no guide") end
    pcall(WC.pskip.listen)
    local okS, s = pcall(E.Skip)
    if not okS then return WC.pskip.say("skip", false, tostring(s):sub(1, 120)) end
    if type(s) ~= "number" then return WC.pskip.say("skip", false, "no step") end
    WC.pskip.push(gid, s)
    pcall(WC.pskip.now)                                                 -- pk3: the new step (and its u) to the app at once
    WC.pskip.say("skip", true, nil, s)
end
function WC.pskip.prev()
    local E, P = WC.pskip.engine()
    if not E then return WC.pskip.say("prev", false, "no Polestar") end
    local gid, gk = WC.pskip.guide(E)
    if not gid then return WC.pskip.say("prev", false, "no guide") end
    local st = WC.pskip.stack(gk)
    while st and #st > 0 do
        local i = table.remove(st)
        if WC.pskip.still(E, P, gid, i) then
            local back = false
            if type(E.Unskip) == "function" then
                local okU, r = pcall(E.Unskip, i)
                back = okU and r == true
            elseif type(E.Goto) == "function" then
                back = pcall(E.Goto, i)
            end
            if back then
                -- the live step again: shown with Goto when an earlier open step would stand in front of it
                if type(E.GetStepIndex) == "function" and type(E.Goto) == "function" then
                    local okI, cur = pcall(E.GetStepIndex)
                    if okI and cur ~= i then pcall(E.Goto, i) end
                end
                pcall(WC.pskip.now)
                return WC.pskip.say("prev", true, nil, i)
            end
        end
    end
    WC.pskip.say("prev", false, "nothing")
end
-- the step doc, once a second (and at once after a skip / previous: WC.pskip.now, pk3)
function WC.pstep.tick()
    local P = WC.pstep
    local okR, d = pcall(P.read)
    if not okR then d = { none = true, why = "err" } end                 -- ps9: read threw - said (why), never silence
    if not d then P.last = nil; return end
    P.last = d
    -- pk1: Skip there (sk) and how many skips Previous can still undo (u); a step shown only (none: nothing to skip)
    if not d.none then pcall(WC.pskip.listen); local okS, sk, u = pcall(WC.pskip.state); if okS and sk then d.sk, d.u = true, u end end
    local sig = d.none and ("none|" .. tostring(d.why or "")) or table.concat({ d.t or "", d.g or "", d.k or "", tostring(d.q or 0),
        tostring(d.m or "nl"), tostring(d.x or ""), tostring(d.y or ""), tostring(d.it or ""), tostring(d.ih or ""),
        tostring(d.sk or ""), tostring(d.u or ""), d.a or "", d.qt or "", tostring(d.lb or "") }, "|")
    if sig ~= P.sig or GetTime() - P.sentAt > 15 then
        P.sig, P.sentAt = sig, GetTime()
        d.type, d.v = "pstep", "ps9"                                     -- ps7: a / qt (WC.pstep.action); ps8: lb (looking back)
        if P.boot ~= 0 then d.b = P.boot end
        pcall(function() WC.send(WC.encode(d)); WC.push() end)
    end
end
C_Timer.NewTicker(1, function() pcall(WC.pstep.tick) end)

-- ---------------------------------------------------------------- POLESTAR TAB (pg1)
-- The user (2026-11-16): "if Polestar is active it should have its own tab at the top of the quests tab" - a Polestar menu: change
-- zone and do whatever the player normally would there; and for Home's map: "I need some kind of header in the quests menu of the
-- homeroom map indicating that it is the polestar objective". The picks (design_polestar, every recommended option): A on a step =
-- LOOK at it (Polestar's own Goto: a saved look, the live step stays), goals ticked in a step's details (Polestar's ToggleGoal),
-- Change guide / Choose your path / Reset refused in a fight (Skip, Previous, Look and Back work there), a waiting path choice on
-- Home's light blue row, Change guide = open guides, Suggested, then folders, and a "Polestar · <zone>" header on Home's list.
-- Polestar's Engine is its PRIVATE namespace (Polestar = ns, Core/Init.lua), frozen by our v0.2.5 pin (ThirdPartyAddons): every name
-- used here is checked against the pinned source (tools/test_polestar_tab.py), so a pin bump must re-run that guard.
-- READS (docs): pguide (pg1, always while Polestar is loaded: the guide, its shown / live step, progress, a waiting choice, outlevelled,
-- the start gate; on change, at most once a second, and every 15 s; {have = false} once when no Polestar we know is there), and only
-- while the app says the tab is open (op 13, 60 s; the app re-says it every 20 s with stamp 469, which resends nothing) the step statuses
-- and the tabs in pguide, pgsteps (step titles in chunks of 40), pglist (the guides this character can follow: Guides.GuideMatches,
-- folders as Polestar's picker), pgstep (one step's goals) and pgroute (a path choice). The step views are read ~20 a frame (the
-- Thor's CPU). Every value goes through WC.isPlain (one secret value refuses the whole line).
-- WRITES, only on a press, only into Polestar's own per-character save, by Polestar's own Engine calls: Goto (the saved look; a skip
-- jumped to is undone), Unskip, SetGuide / SelectTab (its tabs), ChooseRoute (its route pick), ToggleGoal (its ticks), ResetProgress.
-- Never ns.Set (so Picker's / RouteChoice's ns.Set("ui.shown", true) is skipped on purpose: Polestar's window stays as the player set
-- it), never a window message (SHOW_PICKER, TOGGLE_FRAME, ...), never OfferRouteChoice / UI.Show* / RC.Hide, no slash command, no
-- Blizzard window call, nothing in WowCompanionDB. Combat: Load, Continue, Choose and Reset are refused (why = "combat"), never queued.
-- pg3: ONE write not on a press - a finished (or no longer matching) active guide hands on to the guide that fits, by Polestar's own
-- Engine.StartNext / Engine.SetGuide, out of combat (WC.pg.carryOn below: "pg3 THE GUIDE THAT FITS NOW"; pg4: again at a level up or new zone).
-- FRAMED COMMANDS on the "pnav" row: 38 then 12 = a frame follows (the old 38 then 0-11 untouched; an older add-on ignores 12+):
--   38, 12, op, s1, s2, args..., k      op 13-35 (never 36-39), s1 s2 = the stamp (the guide id's hash, 432-1295: pguide gs, a tab's
--                                       stamp, pgroute fs, or the list stamp ls for Load; op 13 / 14: 468, 469 = "still open"),
--                                       k = (op + s1 + s2 + args) mod 36
-- each tap within 2 s of the one before it (pnav's GO keeps its 2 s from 36). Any tap 36-39 ends a frame (and goes on as before), so a
-- lost tap leaves the frame unfinished and nothing is called; a wrong check digit answers "garbled", a stamp that no longer matches
-- "changed", nothing called either. Answers {"type":"pgop", op, ok, why, i}.
-- TWO LOST TAPS (pg1 review, the builder's own flag): with the 12 and the op both lost, s1 lands right behind 38, where 0-7 is the
-- automation mask (WowCompanionDB.pqol, Polestar's auto accept / turn in / sell / buy / repair), 8 / 9 the row's word and 10 / 11 Skip /
-- Previous. Every stamp is therefore 432-1295 (s1 = 12-35): the old words can never be read off a frame that lost both.
-- pg2 / pm2 (the user, 2026-11-16: "The polestar option in the map room, I want x to open the polestar menu and y to open skip options to
-- go to the next or previous step"): ops 24 = NEXT, 25 = PREVIOUS step, Polestar's own Engine.Next / Engine.Prev (Core/Engine.lua 0.2.5,
-- /polestar next / prev): one applicable step forward / back, a look that skips nothing and saves no skip (Prev never un-skips; Next
-- back onto the live step hands back to it). Stamped with the guide (pguide gs); no args; in a fight too (plain Lua, as Look). Answers
-- pgop {ok, i = the step shown now}, or why = "nothing" when the shown step did not move (the first / the last step). Skip for good and
-- "Undo my last skip" stay 38 then 10 / 11 (pk1).
WC.pg = { V = "pg4", byHand = {}, carried = {}, OPEN_S = 60, EVERY_S = 15, CHUNK = 40, PER_FRAME = 20, SUGGEST = 5, TAP_S = 2, OPEN_KEEP = 469,
          -- op -> its args' count
          LEN = { [13] = 0, [14] = 0, [15] = 2, [16] = 0, [17] = 2, [18] = 1, [19] = 0, [20] = 1, [21] = 0, [22] = 2, [23] = 3, [24] = 0, [25] = 0 },
          -- ops refused in a fight (D3): Load guide, Continue, Choose route, Reset
          FIGHT = { [17] = true, [18] = true, [20] = true, [21] = true },
          CATS = { "Leveling", "Class", "Professions", "Reputation", "Exploration", "Legacy", "Collectibles" },
          MSGS = { "STEP_CHANGED", "STEP_UPDATED", "GUIDE_CHANGED", "TABS_CHANGED", "ROUTE_CHOICE", "ROUTE_CHOSEN", "GUIDE_COMPLETED",
                   "PLAYER_SKIPPED_STEP", "PACKS_CHANGED" },
          dirtyAt = nil, stepsDirty = true, sentAt = -100, sig = nil, openAt = nil }
-- Polestar's Engine and Guides (and its namespace), or nil when this is not a Polestar we know
function WC.pg.api()
    local P = _G.Polestar
    local E = type(P) == "table" and type(P.Engine) == "table" and P.Engine or nil
    local G = type(P) == "table" and type(P.Guides) == "table" and P.Guides or nil
    if E and G and type(E.GetGuide) == "function" and type(E.GetStepView) == "function" and type(E.GetStepIndex) == "function"
        and type(G.List) == "function" and type(G.Get) == "function" then return E, G, P end
end
-- a guide id's stamp: 432-1295, so its first digit is 12-35 (TWO LOST TAPS above; djb2 kept below 864 at every step: exact in a double)
function WC.pg.hash(s)
    s = tostring(s or "")
    local h = 5381 % 864
    for i = 1, #s do h = (h * 33 + s:byte(i)) % 864 end
    return 432 + h
end
-- a plain value for the docs (a string cleaned of colour / picture escapes, cut at [cap]); a secret one is nil
function WC.pg.plain(v, cap)
    if v == nil or (WC.isPlain and not WC.isPlain(v)) then return nil end
    if type(v) == "number" then return v end
    if type(v) ~= "string" then return nil end
    v = v:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""):gsub("|T.-|t", ""):gsub("|A.-|a", ""):gsub("^%s+", ""):gsub("%s+$", "")
    if v == "" then return nil end
    cap = cap or 160
    if #v > cap then
        v = v:sub(1, cap)
        local i = #v
        while i > 0 and v:byte(i) >= 0x80 and v:byte(i) < 0xC0 do i = i - 1 end
        if i > 0 and v:byte(i) >= 0xC0 then v = v:sub(1, i - 1) end
    end
    return v
end
function WC.pg.num(v)
    if type(v) ~= "number" or (WC.isPlain and not WC.isPlain(v)) then return nil end
    return v
end
-- the tab is open in the app (op 13 within OPEN_S)
function WC.pg.isOpen()
    local at = WC.pg.openAt
    return type(at) == "number" and GetTime() - at <= WC.pg.OPEN_S
end
-- something Polestar said changed: the docs again (at most once a second); [steps]: the step statuses / titles too
function WC.pg.dirty(steps)
    if WC.pg.dirtyAt == nil then WC.pg.dirtyAt = GetTime() end
    if steps then WC.pg.stepsDirty = true end
end
function WC.pg.listen()
    if WC.pg.heard then return end
    local P = _G.Polestar
    if type(P) ~= "table" or type(P.On) ~= "function" then return end
    for _, m in ipairs(WC.pg.MSGS) do
        local steps = m ~= "STEP_UPDATED"
        pcall(P.On, m, function() WC.pg.dirty(steps) end)
    end
    WC.pg.heard = true
end
function WC.pg.player(P)
    local C = type(P.Compat) == "table" and P.Compat or nil
    if not (C and type(C.GetPlayerInfo) == "function") then return nil end
    local ok, info = pcall(C.GetPlayerInfo)
    if ok and type(info) == "table" then return info end
end
function WC.pg.mapName(P, m)
    if type(m) ~= "number" then return nil end
    local C = type(P.Compat) == "table" and P.Compat or nil
    if C and type(C.MapName) == "function" then
        local ok, n = pcall(C.MapName, m)
        if ok then return WC.pg.plain(n, 60) end
    end
end
-- where a guide happens (Polestar's UI.GuidePlace): its map's name, else its own words
function WC.pg.zoneOf(P, h)
    return WC.pg.mapName(P, h.zone) or WC.pg.plain(h.zoneName, 60)
end
-- the active guide's id, header and its stamp
function WC.pg.active(E, G)
    local okG, g = pcall(E.GetGuide)
    local id = okG and type(g) == "table" and g.id or nil
    if id == nil then return nil end
    return id, g
end
-- the suggested guide for an outlevelled character (Polestar's own rule, Engine's evaluate: level >= max + 2), cached per guide and level
function WC.pg.outlevel(G, g, level)
    if not (g and type(g.maxLevel) == "number" and type(level) == "number" and level >= g.maxLevel + 2) then return nil end
    local key = tostring(g.id) .. "@" .. level
    if WC.pg.olKey == key then return WC.pg.olTo end
    local to = nil
    if type(G.Suggest) == "function" then
        local ok, s = pcall(G.Suggest)
        if ok and s ~= nil and s ~= g.id then to = s end
    end
    WC.pg.olKey, WC.pg.olTo = key, to
    return to
end
-- the path choice the tab shows: the one waiting, else the outlevelled guide's suggestion's, else the one that offered this guide
function WC.pg.routeFrom(E, G, id, g, level)
    if type(E.PendingRouteChoice) == "function" then
        local ok, f = pcall(E.PendingRouteChoice)
        if ok and f ~= nil then return f, true end
    end
    if type(E.RouteChoiceFor) ~= "function" then return nil, false end
    local to = WC.pg.outlevel(G, g, level)
    if to ~= nil then
        local ok, f = pcall(E.RouteChoiceFor, to)
        if ok and f ~= nil then return f, false end
    end
    local ok, f = pcall(E.RouteChoiceFor, id)
    if ok and f ~= nil then return f, false end
    return nil, false
end

-- ---- the guide list (Change guide): every guide this character can follow, in Polestar's picker's folders and order
function WC.pg.band(h)
    for lo, hi in tostring(h.id or ""):gmatch("/(%d+)%-(%d+)/") do return tonumber(lo), tonumber(hi) end
    local lv = type(h.minLevel) == "number" and h.minLevel or 1
    if lv < 30 then return 1, 30 end
    local lo = math.floor(lv / 10) * 10
    return lo, lo + 10
end
function WC.pg.range(lo, hi)
    if not lo and not hi then return nil end
    lo, hi = lo or hi, hi or lo
    if lo == hi then return tostring(lo) end
    return lo .. "\226\128\147" .. hi
end
-- the folder a guide is listed under (Picker.lua folderOf) -> label, sort key
function WC.pg.folderOf(P, h, mine)
    local L = type(P.L) == "table" and P.L or {}
    local function word(k) local ok, v = pcall(function() return L[k] end); return (ok and type(v) == "string") and v or k end
    local c = (type(h.category) == "string" and h.category ~= "") and h.category or "Leveling"
    local rank = 99
    for i, x in ipairs(WC.pg.CATS) do if x == c then rank = i end end
    if type(h.folder) == "string" and h.folder ~= "" then return h.folder, string.format("%02d", rank) .. c .. "/" .. h.folder end
    if c == "Leveling" then
        local lo, hi = WC.pg.band(h)
        local f = h.faction
        local fr = f == nil and 3 or (f == mine and 0 or (({ Alliance = 1, Horde = 2 })[f] or 4))
        local fname = nil
        if f and type(P.FactionName) == "function" then local ok, n = pcall(P.FactionName, f); if ok and type(n) == "string" then fname = n end end
        return (fname or (f and tostring(f)) or word("Leveling")) .. " " .. WC.pg.range(lo, hi), string.format("%02d%d%03d", rank, fr, lo)
    end
    return word(c), string.format("%02d", rank) .. c
end
-- -> list { { h = header, label, key } }, folders { label }, stamp
function WC.pg.buildList(E, G, P)
    local okL, all = pcall(G.List)
    if not okL or type(all) ~= "table" then return {}, {}, 0 end
    local info = WC.pg.player(P)
    local mine = info and (info.faction == "Alliance" or info.faction == "Horde") and info.faction or nil
    local picked = {}
    for _, h in ipairs(all) do
        local fits = true
        if type(h) ~= "table" or h.id == nil then fits = false
        elseif info and type(G.GuideMatches) == "function" then
            local ok, m = pcall(G.GuideMatches, h, info)
            fits = ok and m and true or false
        end
        if fits then
            local label, key = WC.pg.folderOf(P, h, mine)
            picked[#picked + 1] = { h = h, label = label, key = key }
        end
    end
    local function fr(f) if f == nil then return 3 end; if f == mine then return 0 end; return ({ Alliance = 1, Horde = 2 })[f] or 4 end
    table.sort(picked, function(a, b)
        if a.key ~= b.key then return a.key < b.key end
        local fa, fb = fr(a.h.faction), fr(b.h.faction)
        if fa ~= fb then return fa < fb end
        local la, lb = a.h.minLevel or 0, b.h.minLevel or 0
        if la ~= lb then return la < lb end
        if (a.h.category or "Leveling") == "Leveling" then return tostring(a.h.id) < tostring(b.h.id) end
        return tostring(a.h.title or "") < tostring(b.h.title or "")
    end)
    local folders, ids, last = {}, {}, nil
    for _, e in ipairs(picked) do
        if e.label ~= last then folders[#folders + 1] = e.label; last = e.label end
        e.f = #folders
        ids[#ids + 1] = tostring(e.h.id)
    end
    return picked, folders, WC.pg.hash(table.concat(ids, "\n"))
end
-- the list doc: each guide's words, levels, folder, state, chips; the suggested and the open tabs
function WC.pg.listDoc(E, G, P)
    local picked, folders, ls = WC.pg.buildList(E, G, P)
    WC.pg.listIds, WC.pg.ls = {}, ls
    local index = {}
    for k, e in ipairs(picked) do WC.pg.listIds[k] = e.h.id; index[e.h.id] = k end
    local sugg = {}
    if type(G.Suggestions) == "function" then
        local ok, s = pcall(G.Suggestions)
        if ok and type(s) == "table" then
            for _, id in ipairs(s) do
                if #sugg >= WC.pg.SUGGEST then break end
                local done = false
                if type(E.GetGuideState) == "function" then local okS, st = pcall(E.GetGuideState, id); done = okS and st == "done" end
                if index[id] and not done then sugg[#sugg + 1] = id end
            end
        end
    end
    local rankOf = {}
    for i, id in ipairs(sugg) do rankOf[id] = i end
    local tabOf = {}
    if type(E.GetTabs) == "function" then
        local ok, tabs = pcall(E.GetTabs)
        if ok and type(tabs) == "table" then for i, t in ipairs(tabs) do if type(t) == "table" and t.guideId ~= nil then tabOf[t.guideId] = i end end end
    end
    local here, zone = nil, nil
    pcall(function() here = C_Map.GetBestMapForUnit("player") end)
    if not WC.pg.num(here) then here = nil end
    pcall(function() zone = GetZoneText() end)
    zone = WC.pg.plain(zone, 60)
    local out = {}
    for k, e in ipairs(picked) do
        local h = e.h
        local d = { t = WC.pg.plain(h.title, 80) or tostring(h.id), lo = WC.pg.num(h.minLevel), hi = WC.pg.num(h.maxLevel), f = e.f,
                    n = WC.pg.num(h.stepCount), zm = WC.pg.num(h.zone), sg = rankOf[h.id], tb = tabOf[h.id] }
        if (here and h.zone == here) or (zone and h.zoneName == zone) then d.h = true end
        if h.group then d.gr = true end
        if type(E.GetGuideState) == "function" then
            local ok, st, dn, tt = pcall(E.GetGuideState, h.id)
            if ok then
                d.st = st == "done" and "d" or (st == "started" and "s" or "n")
                d.dn, d.tt = WC.pg.num(dn), WC.pg.num(tt)
            end
        end
        if h.category == "Class" and type(E.StartGate) == "function" then
            local ok, gate = pcall(E.StartGate, h.id)
            if ok and type(gate) == "table" then d.gl = WC.pg.num(gate.level) end
        end
        out[k] = d
    end
    return { type = "pglist", v = WC.pg.V, ls = ls, f = folders, g = out }, index
end

-- ---- the summary (every 15 s and on change): what Home's header and the tab's top need
function WC.pg.summary()
    local E, G, P = WC.pg.api()
    if not E then return { type = "pguide", v = WC.pg.V, have = false } end
    local id, g = WC.pg.active(E, G)
    local open = WC.pg.isOpen()
    if id == nil then return { type = "pguide", v = WC.pg.V, have = true, none = true, tb = open or nil } end
    local info = WC.pg.player(P)
    local level = info and WC.pg.num(info.level) or nil
    local d = { type = "pguide", v = WC.pg.V, have = true, gid = WC.pg.plain(tostring(id), 120), gs = WC.pg.hash(id),
                t = WC.pg.plain(g.title, 80), z = WC.pg.zoneOf(P, g), zm = WC.pg.num(g.zone), lo = WC.pg.num(g.minLevel),
                hi = WC.pg.num(g.maxLevel), tb = open or nil }
    local sa = WC.pg.started                                           -- pg4: a guide we started between guides, for AS_S seconds
    if sa and GetTime() - sa.at <= WC.pg.AS_S then d.as, d.an = sa.t, sa.n end
    local okI, s = pcall(E.GetStepIndex)
    d.s = okI and WC.pg.num(s) or nil
    if type(E.GetLiveStep) == "function" then local ok, l = pcall(E.GetLiveStep); d.l = ok and WC.pg.num(l) or nil end
    if type(E.GetStepCount) == "function" then local ok, n = pcall(E.GetStepCount); d.n = ok and WC.pg.num(n) or nil end
    if type(E.GetProgress) == "function" then
        local ok, dn, tt = pcall(E.GetProgress)
        if ok then d.dn, d.tt = WC.pg.num(dn), WC.pg.num(tt) end
    end
    d.cp = (d.s == nil and d.l == nil) or nil                          -- the guide is done (no current step)
    -- the path choice: waiting (Home's "Choose your path" row) always; which one the tab would show only while it is open
    if open then
        local from, waiting = WC.pg.routeFrom(E, G, id, g, level)
        if waiting then d.rw = true end
        if from ~= nil then d.rc = true; d.fs = WC.pg.hash(from) end
    elseif d.cp and type(E.PendingRouteChoice) == "function" then
        local ok, f = pcall(E.PendingRouteChoice)
        if ok and f ~= nil then d.rw, d.rc, d.fs = true, true, WC.pg.hash(f) end
    end
    local to = WC.pg.outlevel(G, g, level)
    if to ~= nil then
        local okT, th = pcall(G.Get, to)
        d.ol = true
        d.ot = okT and type(th) == "table" and WC.pg.plain(th.title, 80) or nil
        if type(E.RouteChoiceFor) == "function" then local ok, f = pcall(E.RouteChoiceFor, to); if ok and f ~= nil then d.oc = true end end
        if open and WC.pg.listIndex then d.oi = WC.pg.listIndex[to] end
    end
    if d.cp and not d.rw and g.next ~= nil then                        -- (a waiting choice is the next step, not g.next)
        local okN, nh = pcall(G.Get, g.next)
        if okN and type(nh) == "table" then
            d.nx = WC.pg.plain(nh.title, 80)
            if open and WC.pg.listIndex then d.ni = WC.pg.listIndex[g.next] end
        end
    end
    if type(E.StartGate) == "function" then
        local ok, gate = pcall(E.StartGate, id)
        if ok and type(gate) == "table" then d.gl = WC.pg.num(gate.level) end
    end
    -- Skip there, and the skips Previous can undo (WC.pskip's own state), for the tab's X / Y
    local okK, sk, u = pcall(WC.pskip.state)
    if okK and sk then d.sk, d.u = true, u end
    if open then
        if WC.pg.st and WC.pg.stFor == id then d.st = WC.pg.st end
        if type(E.GetTabs) == "function" then
            local ok, tabs, active = pcall(E.GetTabs)
            if ok and type(tabs) == "table" then
                local out = {}
                for i, t in ipairs(tabs) do
                    if type(t) == "table" then
                        out[i] = { t = WC.pg.plain(t.title, 80) or tostring(t.guideId), s = WC.pg.hash(t.guideId), i = WC.pg.num(t.stepIndex),
                                   n = WC.pg.num(t.stepCount), dn = WC.pg.num(t.done), tt = WC.pg.num(t.total), c = t.complete and true or nil }
                    end
                end
                d.tabs, d.ta = out, WC.pg.num(active)
            end
        end
    end
    return d
end

-- ---- one step's details (pgstep): its title, note and goals (status box, words, cur / max when plain)
function WC.pg.stepDoc(E, gs, i)
    local okV, v = pcall(E.GetStepView, i)
    if not okV or type(v) ~= "table" then return nil end
    local goals = {}
    for _, gv in ipairs(type(v.goals) == "table" and v.goals or {}) do
        if type(gv) == "table" and not gv.folded and gv.status ~= "na" then
            local e = { g = WC.pg.num(gv.index), s = WC.pg.plain(gv.status, 12), x = WC.pg.plain(gv.text, 160),
                        tk = gv.tickable and true or nil, ti = gv.ticked and true or nil }
            if type(gv.progress) == "table" then
                local c, m = WC.pg.num(gv.progress.cur), WC.pg.num(gv.progress.max)
                if c and m then e.c, e.m = c, m end
            end
            if type(gv.starter) == "table" then e.it = WC.pg.plain(gv.starter.item, 60) end
            goals[#goals + 1] = e                                       -- (words the game keeps secret: the goal without them)
        end
    end
    return { type = "pgstep", v = WC.pg.V, gs = gs, i = i, t = WC.pg.plain(v.title, 120), nt = WC.pg.plain(v.note, 200),
             st = WC.pg.plain(v.status, 12), sk = v.skipped and true or nil, cur = WC.pg.num(v.current), g = goals }
end

-- ---- a path choice (pgroute): the options this character can take, Polestar's own pitch, pros and cons
function WC.pg.routeDoc(E, from)
    if from == nil or type(E.GetRouteChoice) ~= "function" then return { type = "pgroute", v = WC.pg.V, none = true } end
    local ok, rc = pcall(E.GetRouteChoice, from)
    if not ok or type(rc) ~= "table" or type(rc.options) ~= "table" then return { type = "pgroute", v = WC.pg.V, none = true } end
    local function words(list, cap)
        if type(list) ~= "table" then return nil end
        local out = {}
        for _, w in ipairs(list) do
            if #out >= cap then break end
            local p = WC.pg.plain(w, 120)
            if p then out[#out + 1] = p end
        end
        return #out > 0 and out or nil
    end
    local opts = {}
    for i, o in ipairs(rc.options) do
        if type(o) == "table" then
            opts[i] = { t = WC.pg.plain(o.title, 80) or tostring(o.id), z = WC.pg.plain(o.zoneName, 60), zm = WC.pg.num(o.zone),
                        lo = WC.pg.num(o.minLevel), hi = WC.pg.num(o.maxLevel), sec = WC.pg.num(o.seconds), q = WC.pg.num(o.quests),
                        n = WC.pg.num(o.steps), rec = o.recommended and true or nil, ch = o.chosen and true or nil,
                        ol = o.outleveled and true or nil, op = o.open and true or nil, pt = WC.pg.plain(o.pitch, 300),
                        pr = words(o.pros, 3), cn = words(o.cons, 2) }
        end
    end
    return { type = "pgroute", v = WC.pg.V, fs = WC.pg.hash(rc.from), ft = WC.pg.plain(rc.fromTitle, 80), j = WC.pg.plain(rc.joinsAt, 80),
             o = opts }
end

function WC.pg.send(d)
    pcall(function() WC.send(WC.encode(d)); WC.push() end)
end
function WC.pg.say(op, ok, why, i)
    WC.pg.send({ type = "pgop", v = WC.pg.V, op = op, ok = ok and true or false, why = why, i = i })
end

-- ---- the step pass (only while the tab is open): every step's status and title, PER_FRAME views a frame
-- status letters: d done, s skipped, n not for this character, l the live step, u to do, k to do but skipped ahead
function WC.pg.pass()
    local E, G = WC.pg.api()
    if not E then return end
    local id = WC.pg.active(E, G)
    if id == nil then WC.pg.st, WC.pg.stFor = nil, nil; return end
    local okN, n = pcall(E.GetStepCount)
    n = okN and WC.pg.num(n) or 0
    local okL, live = false, nil
    if type(E.GetLiveStep) == "function" then okL, live = pcall(E.GetLiveStep) end
    live = okL and WC.pg.num(live) or nil
    WC.pg.passN = (WC.pg.passN or 0) + 1
    local me = WC.pg.passN
    local st, titles = {}, {}
    local i = 1
    local function run()
        if WC.pg.passN ~= me then return end                             -- a newer pass took over
        local stop = math.min(n, i + WC.pg.PER_FRAME - 1)
        for s = i, stop do
            local ok, v = pcall(E.GetStepView, s)
            local c = "u"
            if ok and type(v) == "table" then
                if v.status == "na" then c = "n"
                elseif live == nil or s < live then c = v.skipped and "s" or "d"
                elseif s == live then c = "l"
                else c = v.skipped and "k" or "u" end
                local t = WC.pg.plain(v.title, 90)
                if not t and type(v.goals) == "table" then
                    for _, gv in ipairs(v.goals) do
                        if type(gv) == "table" and not gv.folded then t = WC.pg.plain(gv.text, 90); if t then break end end
                    end
                end
                titles[s] = t or ""
            else
                titles[s] = ""
            end
            st[s] = c
        end
        i = stop + 1
        if i <= n then C_Timer.After(0, function() pcall(run) end); return end
        WC.pg.st, WC.pg.stFor = table.concat(st), id
        local tsig = tostring(id) .. "#" .. table.concat(titles, "\31")
        if tsig ~= WC.pg.titlesSig then
            WC.pg.titlesSig = tsig
            local gs = WC.pg.hash(id)
            for o = 1, n, WC.pg.CHUNK do
                local chunk = {}
                for s = o, math.min(n, o + WC.pg.CHUNK - 1) do chunk[#chunk + 1] = titles[s] end
                WC.pg.send({ type = "pgsteps", v = WC.pg.V, gs = gs, n = n, o = o, t = chunk })
            end
        end
        WC.pg.flush(true)
    end
    if n == 0 then WC.pg.st, WC.pg.stFor = "", id; return end
    pcall(run)
end

-- ---- sending: the summary (on change / every EVERY_S); while open the list (on open, after a press, after a step pass: never on the
-- heartbeat alone) and the shown step's goals
function WC.pg.flush(force)
    local E, G, P = WC.pg.api()
    if not E then return end
    local open = WC.pg.isOpen()
    if open and (force or WC.pg.listSig == nil) then
        local okL, ld, index = pcall(WC.pg.listDoc, E, G, P)
        if okL and type(ld) == "table" then
            WC.pg.listIndex = index
            local lsig = WC.encode(ld)
            if lsig ~= WC.pg.listSig then WC.pg.listSig = lsig; WC.pg.send(ld) end
        end
    end
    local okS, d = pcall(WC.pg.summary)
    if not okS or type(d) ~= "table" then return end
    local sig = WC.encode(d)
    if force or sig ~= WC.pg.sig or GetTime() - WC.pg.sentAt > WC.pg.EVERY_S then
        WC.pg.sig, WC.pg.sentAt = sig, GetTime()
        WC.pg.send(d)
    end
    -- the shown step's goals (the details beside the list): when they changed
    if open and d.have and not d.none and d.s then
        local okD, sd = pcall(WC.pg.stepDoc, E, d.gs, d.s)
        if okD and type(sd) == "table" then
            local ssig = WC.encode(sd)
            if ssig ~= WC.pg.stepSig then WC.pg.stepSig = ssig; WC.pg.send(sd) end
        end
    end
end
-- the tab opened (op 13 with stamp 468: the app's first say after it opened the tab, after it started, after a "changed"): everything
-- again (an app that restarted meanwhile, a lost doc: that say heals it), the step pass from the start. The app's 20 s "still open"
-- (stamp 469, pg1 review) only keeps the open going, so the step pass runs on Polestar's own changes (the design: the Thor's CPU)
function WC.pg.opened()
    WC.pg.openAt = GetTime()
    WC.pg.listSig, WC.pg.stepSig, WC.pg.titlesSig = nil, nil, nil
    WC.pg.stepsDirty = false
    pcall(WC.pg.listen)
    pcall(WC.pg.pass)
    WC.pg.flush(true)
end

-- ---- one framed command: run it when whole, right and still meant for what Polestar shows
function WC.pg.run(op, stamp, a)
    local E, G = WC.pg.api()
    -- op 13's stamp: OPEN_KEEP (469) = the app's 20 s "still open" (the open goes on, nothing resent: the design's CPU rule, statuses
    -- only on Polestar's changes; a lapsed open is a fresh one); any other (the app's 468) = the tab opened (everything again, the pass)
    if op == 13 then
        if stamp == WC.pg.OPEN_KEEP and WC.pg.isOpen() then WC.pg.openAt = GetTime(); pcall(WC.pg.listen) else WC.pg.opened() end
        return WC.pg.say(op, true)
    end
    if op == 14 then WC.pg.openAt = nil; return WC.pg.say(op, true) end
    if not E then return WC.pg.say(op, false, "no Polestar") end
    if WC.pg.FIGHT[op] and InCombatLockdown() then return WC.pg.say(op, false, "combat") end
    pcall(WC.pg.listen)
    local id = WC.pg.active(E, G)
    local gs = id ~= nil and WC.pg.hash(id) or nil
    local function now()
        WC.pg.dirtyAt = nil
        if WC.pg.isOpen() then WC.pg.stepsDirty = false; pcall(WC.pg.pass) else WC.pg.stepsDirty = true end
        WC.pg.flush(true)
        pcall(WC.pskip.now)                                              -- (Home's light blue row: the step doc at once too)
    end
    if op == 17 then                                                     -- load guide #k of the list (stamped with the list's ls)
        local k = a[1] * 36 + a[2]
        if WC.pg.ls == nil or stamp ~= WC.pg.ls or not (WC.pg.listIds and WC.pg.listIds[k]) then return WC.pg.say(op, false, "changed") end
        if type(E.SetGuide) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
        WC.pg.picked(E, WC.pg.listIds[k])                                -- pg3: a guide the player chose by hand
        local ok, r = pcall(E.SetGuide, WC.pg.listIds[k])
        if not ok or r == false then return WC.pg.say(op, false, "refused") end
        now(); return WC.pg.say(op, true, nil, k)
    end
    if op == 18 then                                                     -- continue tab t (stamped with that tab's guide)
        local t = a[1]
        local okT, tabs = pcall(E.GetTabs)
        local tab = okT and type(tabs) == "table" and tabs[t] or nil
        if type(tab) ~= "table" or WC.pg.hash(tab.guideId) ~= stamp then return WC.pg.say(op, false, "changed") end
        if type(E.SelectTab) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
        WC.pg.picked(E, tab.guideId)
        local ok = pcall(E.SelectTab, t)
        if not ok then return WC.pg.say(op, false, "refused") end
        now(); return WC.pg.say(op, true, nil, t)
    end
    if op == 19 or op == 20 then                                         -- the path choice: read it / choose option o
        local info = WC.pg.player(_G.Polestar)
        local from = id ~= nil and WC.pg.routeFrom(E, G, id, select(2, WC.pg.active(E, G)), info and WC.pg.num(info.level)) or nil
        if op == 19 then
            if stamp ~= gs then return WC.pg.say(op, false, "changed") end
            local okR, rd = pcall(WC.pg.routeDoc, E, from)
            if okR and rd then WC.pg.send(rd) end
            return WC.pg.say(op, okR and rd and not rd.none or false, (okR and rd and not rd.none) and nil or "none")
        end
        if from == nil or WC.pg.hash(from) ~= stamp then return WC.pg.say(op, false, "changed") end
        local okC, rc = pcall(E.GetRouteChoice, from)
        local o = okC and type(rc) == "table" and type(rc.options) == "table" and rc.options[a[1]] or nil
        if type(o) ~= "table" or o.id == nil then return WC.pg.say(op, false, "changed") end
        WC.pg.picked(E, o.id)
        local ok, r = pcall(E.ChooseRoute, from, o.id)
        if not ok or r == false then return WC.pg.say(op, false, "refused") end
        now(); return WC.pg.say(op, true, nil, a[1])
    end
    if id == nil or stamp ~= gs then return WC.pg.say(op, false, "changed") end
    local okN, n = pcall(E.GetStepCount)
    n = okN and WC.pg.num(n) or 0
    if op == 24 or op == 25 then                                         -- pg2: Next / Previous step (Polestar's Engine.Next / Prev: a look)
        local fn = (op == 24) and E.Next or E.Prev
        if type(fn) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
        local okI, s0 = pcall(E.GetStepIndex)
        local ok = pcall(fn)
        if not ok then return WC.pg.say(op, false, "refused") end
        local okJ, s1 = pcall(E.GetStepIndex)
        s0, s1 = okI and WC.pg.num(s0) or nil, okJ and WC.pg.num(s1) or nil
        if s1 == nil or s1 == s0 then return WC.pg.say(op, false, "nothing", s1) end
        now(); return WC.pg.say(op, true, nil, s1)
    end
    if op == 15 or op == 22 or op == 23 then
        local i = a[1] * 36 + a[2]
        if i < 1 or i > n then return WC.pg.say(op, false, "changed") end
        if op == 22 then
            local okD, sd = pcall(WC.pg.stepDoc, E, gs, i)
            if okD and sd then WC.pg.send(sd) end
            return WC.pg.say(op, okD and sd ~= nil, (okD and sd) and nil or "none", i)
        end
        if op == 15 then
            if type(E.Goto) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
            local ok = pcall(E.Goto, i)
            if not ok then return WC.pg.say(op, false, "refused") end
            now(); return WC.pg.say(op, true, nil, i)
        end
        if type(E.ToggleGoal) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
        local ok, r = pcall(E.ToggleGoal, i, a[3])
        if not ok or r == false then
            local okD, sd = pcall(WC.pg.stepDoc, E, gs, i)              -- (the goal as it stands: done by live state, or gone)
            if okD and sd then WC.pg.send(sd) end
            return WC.pg.say(op, false, ok and "nothing" or "refused", i)
        end
        now()
        local okD, sd = pcall(WC.pg.stepDoc, E, gs, i)
        if okD and sd then WC.pg.send(sd) end
        return WC.pg.say(op, true, nil, i)
    end
    if op == 16 then                                                     -- back: the "away" banner's own two actions (GuideFrame.TakeBanner)
        local okI, s = pcall(E.GetStepIndex)
        local okL, live = false, nil
        if type(E.GetLiveStep) == "function" then okL, live = pcall(E.GetLiveStep) end
        s, live = okI and WC.pg.num(s) or nil, okL and WC.pg.num(live) or nil
        if s == nil or s == live then return WC.pg.say(op, false, "nothing") end
        local okV, v = pcall(E.GetStepView, s)
        local ok
        if okV and type(v) == "table" and v.skipped and type(E.Unskip) == "function" then ok = pcall(E.Unskip, s)
        elseif live ~= nil and type(E.Goto) == "function" then ok = pcall(E.Goto, live)
        else return WC.pg.say(op, false, "nothing") end
        if not ok then return WC.pg.say(op, false, "refused") end
        now(); return WC.pg.say(op, true, nil, s)
    end
    if op == 21 then                                                     -- reset this guide's ticks, skips and look (the app asked first)
        if type(E.ResetProgress) ~= "function" then return WC.pg.say(op, false, "no Polestar") end
        local ok = pcall(E.ResetProgress)
        if not ok then return WC.pg.say(op, false, "refused") end
        now(); return WC.pg.say(op, true)
    end
    WC.pg.say(op, false, "garbled")
end
-- one more tap of a frame [fr] ({ d = taps after 12 }): true = the frame ended (run or refused)
function WC.pg.frameTap(fr)
    local d = fr.d
    local op = d[1]
    local len = WC.pg.LEN[op]
    if not len then WC.pg.say(op, false, "garbled"); return true end
    local total = 1 + 2 + len + 1
    if #d < total then return false end
    local sum = 0
    for j = 1, total - 1 do sum = sum + d[j] end
    if sum % 36 ~= d[total] then WC.pg.say(op, false, "garbled"); return true end
    local args = {}
    for j = 1, len do args[j] = d[3 + j] end
    local ok, err = pcall(WC.pg.run, op, d[2] * 36 + d[3], args)
    if not ok then WC.pg.say(op, false, tostring(err):sub(1, 120)) end
    return true
end

-- pg3 THE GUIDE THAT FITS NOW AFTER A FINISHED ONE (the user on test 1545, 2026-11-29, Polestar 0.2.5 -> 0.4.3.1: "after updating my
-- polestar was stuck on a completed guied instead of shifting to the one that was fitting for me currently"). 0.2.5's
-- behavior.autoNextGuide (on) loaded the next guide by itself; 0.3.1 made it behavior.guideEnd, default "ask" (Core/Engine.lua: the
-- migration drops the old key, every player starts on "ask"): at a leveling guide's end the Engine loads nothing and Polestar's own
-- windows offer what comes next - the guide-end window (PolestarGuideEnd, UI/GuideEnd.lua) and the guide window's complete page and
-- banner (UI/GuideFramePlayNext.lua, GuideFrameBanner.lua: Engine.StartNext). A guide brought back by a login already at its end is
-- never asked about at all (Own.noteEnd: Own.endOpen). With Polestar's windows hidden on the top screen (Hub's switch, on by default)
-- nothing offered it, and nothing of ours did: the active guide stayed the finished one. Now, once a second out of combat, when the
-- active guide is DONE (Engine.GetGuideState "done", or its end recorded, Engine.GuideEnded, with no live step left) or no longer
-- MATCHES this character (Guides.GuideMatches), the guide that fits is chosen the way Polestar's own buttons do it: Engine.StartNext
-- (the next guide of its chain, in its tab) when Engine.NextGuide names one, else the guide Polestar suggests now (Guides.Suggest,
-- Engine.SetGuide, as its outlevel banner does) when that one is not done itself. A path choice waiting (Engine.PendingRouteChoice)
-- stays the player's (the tab's Choose your path). A guide the player chose by hand (the tab's Load / Continue / Choose) is never
-- moved off while it is in progress, nor ever when it was already done at the pick (a look back); each guide is tried once a session.
-- Only Polestar's own Engine calls, into its own per-character save; never ns.Set (behavior.guideEnd stays the player's).
function WC.pg.isDone(E, id)
    if type(E.GetGuideState) == "function" then
        local ok, st = pcall(E.GetGuideState, id)
        if ok and st == "done" then return true end
    end
    if type(E.GuideEnded) == "function" then
        local ok, e = pcall(E.GuideEnded, id)
        if ok and e == true then
            local live = nil
            if type(E.GetLiveStep) == "function" then local okL, l = pcall(E.GetLiveStep); live = okL and l or nil end
            return live == nil
        end
    end
    return false
end
-- a pick by hand: remembered with whether that guide was done then (a done one picked is a look back: never moved off)
function WC.pg.picked(E, id)
    if id == nil then return end
    WC.pg.byHand[id] = WC.pg.isDone(E, id) and "done" or "open"
end
-- pg4 BETWEEN GUIDES, THE LEVEL UP (the user, 2026-11-30: "When between polestar guides and I get into the level range of the next
-- guied it should automatically start tracking that guide"). pg3 marked a guide tried (carried) BEFORE anything was started, so a
-- finished guide whose next one was not offered yet (a `next` option's `when level>=N`: Engine.NextGuide nil) and whose suggestion was
-- the finished guide itself (still in its level range) was never looked at again: the level up into the next guide's range started
-- nothing. Now a guide is marked carried only once a guide WAS started; a look that started nothing is remembered with the level and
-- zone (Polestar's own reads, Compat.GetPlayerInfo / GetZoneText) and looked at again only when one of them changed (PLAYER_LEVEL_UP,
-- ZONE_CHANGED_NEW_AREA, or Polestar's level read catching up), at most TRIES looks for one level and zone: never a loop. Polestar's
-- suggestion is taken only when its level range holds the character's level (Guides.Levels), so an upcoming guide waits for its
-- level instead of being loaded early. No guide at all: the level / zone at the first look is only noted; a later change of either
-- looks for the suggestion that fits. In a fight nothing is looked at (no try spent); PLAYER_REGEN_ENABLED looks at once.
-- The app is told for AS_S seconds after a start: pguide's as (the guide's title), an (that start's stamp) - "Started guide: X".
WC.pg.TRIES, WC.pg.AS_S = 3, 30
WC.pg.waits = {}                                                     -- guide id (or "" = none) -> { key, n }
-- Polestar's level and zone now, as one key (nil level = not known)
function WC.pg.whereKey(P, info)
    local lv = info and WC.pg.num(info.level) or nil
    local z = nil
    local C = type(P) == "table" and type(P.Compat) == "table" and P.Compat or nil
    if C and type(C.GetZoneText) == "function" then
        local ok, zt = pcall(C.GetZoneText)
        if ok and type(zt) == "string" and (not WC.isPlain or WC.isPlain(zt)) then z = zt end
    end
    return tostring(lv) .. "@" .. tostring(z), lv
end
-- guide [to] fits the character's level [lv] (Guides.Levels, else its own min / max)
function WC.pg.fits(G, to, info, lv)
    if lv == nil then return false end
    local okG, h = pcall(G.Get, to)
    if not okG or type(h) ~= "table" then return false end
    local lo, hi
    if type(G.Levels) == "function" then
        local ok, a, b = pcall(G.Levels, h, info and info.faction)
        if ok then lo, hi = a, b end
    else
        lo, hi = h.minLevel, h.maxLevel
    end
    lo = WC.pg.num(lo) or 1
    hi = WC.pg.num(hi) or lo
    return lv >= lo and lv <= math.max(lo, hi)
end
-- a guide started by us: remembered for the app's line
function WC.pg.began(G, to)
    local okG, h = pcall(G.Get, to)
    local t = okG and type(h) == "table" and WC.pg.plain(h.title, 80) or WC.pg.plain(tostring(to), 80)
    local now = GetTime()
    WC.pg.started = { t = t, at = now, n = math.floor(now * 10) % 1000000000 }
    WC.pg.dirty(true)
end
-- -> "next" / "suggest", the guide now chosen; nil = nothing done
function WC.pg.carryOn()
    if InCombatLockdown() then return nil end
    local E, G, P = WC.pg.api()
    if not E then return nil end
    local id, g = WC.pg.active(E, G)
    if id ~= nil and (WC.pg.carried[id] or WC.pg.byHand[id] == "done") then return nil end
    local info = WC.pg.player(P)
    local done = false
    if id ~= nil then
        done = WC.pg.isDone(E, id)
        if not done then
            if WC.pg.byHand[id] then return nil end                  -- chosen by hand and in progress: the player's
            if not (info and type(G.GuideMatches) == "function") then return nil end
            local okM, m = pcall(G.GuideMatches, g, info)
            if not okM or m ~= false then return nil end
        end
        if type(E.PendingRouteChoice) == "function" then
            local ok, f = pcall(E.PendingRouteChoice)
            if ok and f ~= nil then return nil end                   -- the path is the player's to choose
        end
    end
    -- between guides: one look per level / zone (TRIES at most, for a level read that lags the event)
    local key, lv = WC.pg.whereKey(P, info)
    local wk = id ~= nil and id or ""
    local w = WC.pg.waits[wk]
    if w == nil and id == nil then WC.pg.waits[wk] = { key = key, n = WC.pg.TRIES }; return nil end   -- no guide: noted, not loaded
    if w ~= nil and w.key == key and w.n >= WC.pg.TRIES then return nil end
    if w == nil or w.key ~= key then w = { key = key, n = 0 }; WC.pg.waits[wk] = w end
    w.n = w.n + 1
    if done and type(E.NextGuide) == "function" and type(E.StartNext) == "function" then
        local okN, nx = pcall(E.NextGuide, id)
        if okN and nx ~= nil then
            local ok, r = pcall(E.StartNext, id)
            if ok and r ~= false then
                WC.pg.carried[id], WC.pg.waits[wk] = true, nil       -- once a session per guide
                WC.pg.began(G, nx); return "next", nx
            end
        end
    end
    if type(G.Suggest) == "function" and type(E.SetGuide) == "function" then
        local okS, to = pcall(G.Suggest)
        if okS and to ~= nil and to ~= id and not WC.pg.isDone(E, to) and WC.pg.fits(G, to, info, lv) then
            local ok, r = pcall(E.SetGuide, to)
            if ok and r ~= false then
                if id ~= nil then WC.pg.carried[id] = true end
                WC.pg.waits[wk] = nil
                WC.pg.began(G, to); return "suggest", to
            end
        end
    end
    return nil
end

-- pgk1 THE POLESTAR PROGRESS KEEPER (issue 644, the owner's ruling 2026-12-01, "Both": "everytime i log in my quest tracker is reset
-- back to last chapter so i have to hit marked done every time"). Polestar keeps its guide progress in its own per-character
-- SavedVariables (PolestarCharDB), which the game writes only at a clean log out / exit / reload; a low-memory kill (or any end
-- without one) brings the last saved state back at the next login: the steps marked done since are open again. DS Forever's own
-- table WowCompanionDB is kept by the app as it changes (PadMap m51's svkeep, SvKeep: written back before the next start), so
-- this keeps a MIRROR of the progress there: WowCompanionDB.pkeep[name-realm] = { g = the active guide's id, t = Polestar's ticks
-- of it ("s:g,..." where CharState().manual[g] says "tick"), k = the player's skips of it (steps where CharState().skipped[g] is
-- true; a `skipto` jump is Polestar's own), o = 1 while a session runs, 0 once the game logged out (PLAYER_LOGOUT: its save is
-- written with Polestar's). READ ONLY while it notes (Polestar's own CharState, as WC.pskip.still reads it), at every pguide pass
-- (Polestar said something changed, at most once a second, and every EVERY_S).
-- THE RESTORE, once a login, SETTLE_S after Polestar is there, out of combat, BEFORE pg3 looks at the guide (so pg3 never carries a
-- guide the keeper is about to put back), and ONLY when the last session of this character never logged out (o = 1): by Polestar's
-- own Engine calls into its own per-character save, as a press would make them - the mirrored guide made active again
-- (Engine.SetGuide, as pg3 / the tab's Load) when Polestar came back on another one and still has it not done; each mirrored tick
-- Polestar no longer has (no mark of any kind on that goal, Engine.GoalDone false): Engine.ToggleGoal; each mirrored skip it no
-- longer has: Engine.Goto(i) then Engine.Skip() (the step on screen), the view back on the live step after. Only ADDS (never an
-- untick, never an unskip, never a reset), at most MAX of each, nothing when Polestar is not one we know, never ns.Set, no window
-- message. Not kept: Polestar's latches (CharState().manual's `true` marks: the Engine sets those again from the game's state), other
-- guides' ticks (only the active guide is mirrored), what changed in the last few seconds before a kill (the app's copy is at
-- most ~5 s behind after a press, ~30 s otherwise). Answers {"type":"pkeep", v, r = restored (true / false), why, g = the guide put
-- back (true / false), t = ticks, k = skips}: counts only, no name.
WC.pg.keep = { V = "pgk1", SETTLE_S = 5, WAIT_S = 120, MAX = 120, state = nil, firstAt = nil }
-- this character's mirror (create: made when missing); nil before the character's name and realm are known
function WC.pg.keep.store(create)
    local who = WC.pqol.key()
    if not who then return nil end
    if type(WowCompanionDB) ~= "table" then if not create then return nil end; WowCompanionDB = {} end
    local db = WowCompanionDB.pkeep
    if type(db) ~= "table" then if not create then return nil end; db = {}; WowCompanionDB.pkeep = db end
    local k = db[who]
    if type(k) ~= "table" then if not create then return nil end; k = {}; db[who] = k end
    return k
end
-- Polestar's own record of guide [gid], read only: its ticks (sorted "s:g" list), the player's skips (sorted), and every goal key
-- with any mark (a tick or a latch: never toggled) and every step skipped in any way, as sets
function WC.pg.keep.read(P, gid)
    if type(P) ~= "table" or type(P.CharState) ~= "function" then return nil end
    local ok, cs = pcall(P.CharState)
    if not ok or type(cs) ~= "table" then return nil end
    local m = type(cs.manual) == "table" and cs.manual[gid] or nil
    local sk = type(cs.skipped) == "table" and cs.skipped[gid] or nil
    local ticks, skips, marked, skipped = {}, {}, {}, {}
    if type(m) == "table" then
        for key, v in pairs(m) do
            if type(key) == "string" and key:match("^%d+:%d+$") and v then
                marked[key] = true
                if v == "tick" then ticks[#ticks + 1] = key end
            end
        end
    end
    if type(sk) == "table" then
        for i, v in pairs(sk) do
            if type(i) == "number" and v then
                skipped[i] = true
                if v == true then skips[#skips + 1] = i end
            end
        end
    end
    table.sort(ticks, function(a, b)
        local as, ag = a:match("^(%d+):(%d+)$"); local bs, bg = b:match("^(%d+):(%d+)$")
        as, ag, bs, bg = tonumber(as), tonumber(ag), tonumber(bs), tonumber(bg)
        if as ~= bs then return as < bs end
        return ag < bg
    end)
    table.sort(skips)
    local cap = WC.pg.keep.MAX
    while #ticks > cap do table.remove(ticks) end
    while #skips > cap do table.remove(skips) end
    return ticks, skips, marked, skipped
end
-- the mirror brought up to Polestar's state now (only once this login's look is done: before it, Polestar's state may be the stale one)
function WC.pg.keep.note()
    local K = WC.pg.keep
    if K.state ~= "done" then return false end
    local E, G, P = WC.pg.api()
    if not E then return false end
    local k = K.store(true)
    if not k then return false end
    local id = WC.pg.active(E, G)
    local g, t, s = "", "", ""
    if id ~= nil and (type(id) == "string" or type(id) == "number") and (not WC.isPlain or WC.isPlain(id)) then
        local ticks, skips = K.read(P, id)
        if ticks then
            g, t, s = tostring(id), table.concat(ticks, ","), table.concat(skips, ",")
        end
    end
    if k.g == g and k.t == t and k.k == s and k.o == 1 then return false end
    k.g, k.t, k.k, k.o = g, t, s, 1                                  -- always four values (SvKeep's fold never reads it as thinner)
    local sv = WC.svKeep
    if type(sv) == "table" and type(sv.state) == "table" then sv.state.dirty = true end   -- the app's copy at the next 5 s pack
    return true
end
-- guide [want] (the mirror's id) as Polestar keys it: the string, else its number; nil when Polestar has no such guide
function WC.pg.keep.guide(G, want)
    local okG, h = pcall(G.Get, want)
    if okG and type(h) == "table" then return want end
    local n = tonumber(want)
    if n then
        okG, h = pcall(G.Get, n)
        if okG and type(h) == "table" then return n end
    end
    return nil
end
-- the mirror [k] put back into Polestar (only adds); [r] counts what was done
function WC.pg.keep.restore(E, G, P, k, r)
    local id = WC.pg.active(E, G)
    if id == nil or tostring(id) ~= k.g then
        local to = WC.pg.keep.guide(G, k.g)
        if to == nil then r.why = "gone"; return end
        if WC.pg.isDone(E, to) then r.why = "done"; return end
        if type(E.SetGuide) ~= "function" then r.why = "no Polestar"; return end
        local ok, res = pcall(E.SetGuide, to)
        id = WC.pg.active(E, G)
        if not ok or res == false or id == nil or tostring(id) ~= k.g then r.why = "refused"; return end
        r.g = true
    end
    local _, _, marked, skipped = WC.pg.keep.read(P, id)
    if not marked then r.why = "unreadable"; return end
    local MAX = WC.pg.keep.MAX
    if type(E.ToggleGoal) == "function" then
        for key in tostring(k.t or ""):gmatch("[^,]+") do
            local s, g = key:match("^(%d+):(%d+)$")
            if s and not marked[key] and r.t < MAX then
                s, g = tonumber(s), tonumber(g)
                local done = false
                if type(E.GoalDone) == "function" then local okD, d = pcall(E.GoalDone, s, g); done = okD and d == true end
                if not done then
                    local ok, res = pcall(E.ToggleGoal, s, g)
                    if ok and res ~= false then r.t = r.t + 1 end
                end
            end
        end
    end
    if type(E.Goto) == "function" and type(E.Skip) == "function" and type(E.GetStepIndex) == "function" then
        local n = 0
        for i in tostring(k.k or ""):gmatch("%d+") do
            i = tonumber(i)
            if i and not skipped[i] and n < MAX then
                n = n + 1
                pcall(E.Goto, i)
                local okI, cur = pcall(E.GetStepIndex)
                if okI and cur == i then
                    local okS, s = pcall(E.Skip)
                    if okS and s == i then r.k = r.k + 1 end
                end
            end
        end
        if n > 0 and type(E.GetLiveStep) == "function" then            -- the view back on the live step (a look left nowhere)
            local okL, live = pcall(E.GetLiveStep)
            local okI, cur = pcall(E.GetStepIndex)
            if okL and type(live) == "number" and okI and cur ~= live then pcall(E.Goto, live) end
        end
    end
    if not (r.g or r.t > 0 or r.k > 0) then r.why = "nothing lost" end
end
-- the login's look: true once it is done (pg3 waits for it); a fight waits for its end; no name and realm for WAIT_S: nothing restored
function WC.pg.keep.check()
    local K = WC.pg.keep
    if K.state == "done" then return true end
    local E, G, P = WC.pg.api()
    if not E then return false end
    local now = GetTime()
    K.firstAt = K.firstAt or now
    if now - K.firstAt < K.SETTLE_S then return false end
    if InCombatLockdown() then return false end                      -- a fight: the look waits for its end (pg3 does nothing in one)
    local r = { r = false, g = false, t = 0, k = 0 }
    if not WC.pqol.key() then
        if now - K.firstAt <= K.WAIT_S then return false end
        r.why = "no name"                                             -- (no store without one: pg3 no longer waits)
    else
        local k = K.store(false)
        if not (k and k.o == 1 and type(k.g) == "string" and k.g ~= "") then
            r.why = (k and k.o == 0) and "clean" or "none"
        else
            local ok, err = pcall(K.restore, E, G, P, k, r)
            if not ok then r.why = "error" end
            r.r = r.g or r.t > 0 or r.k > 0
        end
    end
    K.state = "done"
    pcall(K.note)                                                     -- the session runs (o = 1) with Polestar's state now
    WC.pg.dirty(r.r)                                                  -- the summary (and pg3's look) at once, not at the next EVERY_S
    WC.pg.send({ type = "pkeep", v = K.V, r = r.r, why = r.why, g = r.g, t = r.t, k = r.k })
    return true
end
do
    -- the game logs out (a log out, an exit, a reload): its save is written, Polestar's with it: nothing to put back next time
    local f = CreateFrame("Frame")
    pcall(function() f:RegisterEvent("PLAYER_LOGOUT") end)
    f:SetScript("OnEvent", function()
        local K = WC.pg.keep
        if K.state ~= "done" then return end                          -- (no look this session: the mirror stays as it was)
        pcall(K.note)
        local k = K.store(false)
        if k then k.o = 0 end
    end)
end

do
    -- once a second: the summary when Polestar said something changed (or every EVERY_S), the step pass while the tab is open
    local f = CreateFrame("Frame")
    pcall(function() f:RegisterEvent("PLAYER_LEVEL_UP") end)
    -- pg4: a new zone and a fight's end look between guides again too (WC.pg.carryOn: one look per level / zone)
    pcall(function() f:RegisterEvent("ZONE_CHANGED_NEW_AREA") end)
    pcall(function() f:RegisterEvent("PLAYER_REGEN_ENABLED") end)
    f:SetScript("OnEvent", function(_, e)
        if e == "PLAYER_LEVEL_UP" then WC.pg.dirty(true); WC.pg.olKey = nil else WC.pg.dirty(false) end
    end)
    C_Timer.NewTicker(1, function()
        local PG = WC.pg
        -- no Polestar we know: said ONCE ({have = false}: the app's tab and Home's header go, never a stale guide), then no doc
        if not PG.api() then
            if PG.gone ~= true then PG.gone, PG.sig = true, nil; PG.send({ type = "pguide", v = PG.V, have = false }) end
            return
        end
        PG.gone = false
        pcall(PG.listen)
        if PG.stepsDirty and PG.isOpen() then PG.stepsDirty = false; pcall(PG.pass) end
        -- pgk1 (issue 644): the login's look first (Polestar's progress put back after an end without a log out); pg3 waits for it
        local okK, kept = pcall(PG.keep.check)
        if PG.dirtyAt ~= nil or GetTime() - PG.sentAt > PG.EVERY_S then
            PG.dirtyAt = nil
            if okK and kept then pcall(PG.carryOn) end                   -- pg3: a finished guide hands on to the one that fits
            pcall(PG.flush)
            pcall(PG.keep.note)                                          -- pgk1: the mirror of Polestar's progress (after the look only)
        end
    end)
end

-- ---------------------------------------------------------------- QUESTTRAIL'S ARROW, READ (b-route-questtrail)
-- The user (2026-10-17): "(a) + (b)" - with Settings' "Quest tracking: QuestTrail" the map's line and arrow follow QuestTrail's own
-- guidance arrow (QuestTrail by Krom, MIT; player-chosen). QuestTrail has no public API (3.1.0: everything in its private
-- namespace), so this READS its compass frame: QuestTrailArrowFrame.bearing (its own, exact: 0 = north, counter-clockwise, like
-- GetPlayerFacing; toward the target or a point of its golden path ahead), the label's words and the distance's ("%d m", metres).
-- Should QuestTrail ever offer a global QuestTrail_GetTarget() (the request the user may post), its answer is taken first:
-- {kind, questID, uiMapID, x, y, text, path = {{uiMapID, x, y}, ...}}. Nothing of QuestTrail or the game is changed; read only.
-- On every position tick: {src, b, yd, t, d, api = {m, x, y, q, k, t}}; the full map document adds qtrailPath (the API's path).
WC.QTRAIL_PTS = 60
function WC.qtrailText(fs, cap)
    if type(fs) ~= "table" or type(fs.GetText) ~= "function" then return nil end
    local ok, t = pcall(fs.GetText, fs)
    if not ok or type(t) ~= "string" or (WC.isPlain and not WC.isPlain(t)) then return nil end
    t = t:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
    if t == "" then return nil end
    cap = cap or 80
    if #t > cap then
        -- cut on a character, not inside one (QuestTrail's "–" is three bytes)
        t = t:sub(1, cap)
        local i = #t
        while i > 0 and t:byte(i) >= 0x80 and t:byte(i) < 0xC0 do i = i - 1 end
        if i > 0 and t:byte(i) >= 0xC0 then t = t:sub(1, i - 1) end
    end
    return t
end
function WC.qtrailApi()
    local api = _G.QuestTrail_GetTarget
    if type(api) ~= "function" then return nil end
    local ok, t = pcall(api)
    if not ok or type(t) ~= "table" then return nil end
    local m, x, y = t.uiMapID, t.x, t.y
    if type(m) ~= "number" or type(x) ~= "number" or type(y) ~= "number" then return nil end
    if WC.isPlain and not (WC.isPlain(m) and WC.isPlain(x) and WC.isPlain(y)) then return nil end
    return {
        m = m, x = math.floor(x * 10000 + 0.5) / 10000, y = math.floor(y * 10000 + 0.5) / 10000,
        q = type(t.questID) == "number" and t.questID or nil,
        k = type(t.kind) == "string" and t.kind:sub(1, 16) or nil,
        t = type(t.text) == "string" and t.text:sub(1, 80) or nil,
    }, t.path
end
function WC.qtrailRead()
    local out = nil
    local api = WC.qtrailApi()
    if api then out = { src = "api", api = api } end
    local f = _G.QuestTrailArrowFrame
    if type(f) == "table" and type(f.IsShown) == "function" and f:IsShown() then
        out = out or { src = "arrow" }
        local b = f.bearing
        local arrowOn = type(f.arrow) == "table" and type(f.arrow.IsShown) == "function" and f.arrow:IsShown()
        if arrowOn and type(b) == "number" and (not WC.isPlain or WC.isPlain(b)) then out.b = math.floor(b * 1000 + 0.5) / 1000 end
        -- the label whole (b-qtrail-focus: the app finds its quest by title and shows its objective): "Objective" over "Title – Kolkar slain"
        out.t = WC.qtrailText(f.label, 200)
        local d = WC.qtrailText(f.dist)
        out.d = d
        local metres = d and tonumber(d:match("(%d+)%s*m$") or d:match("(%d+)%s*m%s"))
        if metres then out.yd = math.floor(metres / 0.9144 + 0.5) end
    end
    -- its golden path as drawn on the minimap (b-qtrail-golden): read back, never changed
    if out then
        local okG, gp = pcall(WC.qtrailGp)
        if okG and gp then out.gp = gp
        else
            -- why there is none (test58: never any gp on the device), every few seconds: the app logs it
            local now = GetTime()
            if now - (WC.QTGP.whyAt or -100) >= 5 then
                WC.QTGP.whyAt = now
                out.gpWhy = okG and (WC.QTGP.why or "no lines") or ("error: " .. tostring(gp):sub(1, 80))
            end
        end
    end
    return out
end

-- ---------------------------------------------------------------- QUESTTRAIL'S GOLDEN PATH, READ BACK (b-qtrail-golden)
-- The user (test55): "When using QuestTrail it should show the actual trail like it normally does on our map module instead of our
-- arrow and dots." QuestTrail keeps its path private; it draws it on the Minimap as Line regions (QuestTrail_GoldenPath.lua
-- GP.DrawMinimap: an unnamed Frame on Minimap, f:CreateLine with its Media\line_arrow.png, SetStartPoint / SetEndPoint("CENTER", f, x, y)
-- in minimap pixels: x east, y north, turned with the minimap when it rotates, clipped to its edge). Read only: the frame found once
-- (its lines' texture), each SHOWN line's two offsets and its colour's kind (QuestTrail's: gold walked, paler shared, palest straight).
-- -> {w = the minimap's width (px), yd = the yards across it at the game's zoom (indoors / outdoors), rot = the facing it turns by
-- (0 = north up), s = {{x1, y1, x2, y2, k}, ...}} in drawing order (the player outward), at most QTGP.MAX; nil = none.
-- (The minimap is hidden by alpha, WC.hideMinimap, so it stays IsVisible and QuestTrail keeps drawing.)
WC.QTGP = { MAX = 120,
            YD = { indoor = { [0] = 300, 240, 180, 120, 80, 50 }, outdoor = { [0] = 466 + 2 / 3, 400, 333 + 1 / 3, 266 + 2 / 3, 200, 133 + 1 / 3 } } }
-- a Line's picture as words: its file path when the client tells it (GetTextureFilePath), else GetTexture's answer (a path, or a
-- file id on some builds: test58 found no frame by the path alone)
function WC.qtrailTex(r)
    local t
    if type(r.GetTextureFilePath) == "function" then local ok, v = pcall(r.GetTextureFilePath, r); if ok then t = v end end
    if t == nil and type(r.GetTexture) == "function" then local ok, v = pcall(r.GetTexture, r); if ok then t = v end end
    if type(t) == "string" then return t:lower() end
    if type(t) == "number" and WC.isPlain(t) then return tostring(t) end
    return ""
end
function WC.qtrailGpFrame()
    local G, mm = WC.QTGP, _G.Minimap
    if type(mm) ~= "table" or type(mm.GetChildren) ~= "function" then G.why = "no Minimap"; return nil end
    if G.frame and G.frame.GetParent and G.frame:GetParent() == mm then return G.frame end
    G.frame = nil
    -- QuestTrail's golden path frame: an unnamed child of Minimap holding Line regions with its line_arrow texture; failing the
    -- texture (a file id), the unnamed child at the Minimap's level + 3 holding Lines (GP's MMFrame; its route's frame sits lower)
    local okL, base = pcall(mm.GetFrameLevel, mm)
    base = okL and type(base) == "number" and base or -100
    local kids, lineFrames, byLevel, firstTex = 0, 0, nil, nil
    for _, f in ipairs({ mm:GetChildren() }) do
        kids = kids + 1
        if type(f) == "table" and type(f.GetRegions) == "function" and not (f.GetName and f:GetName()) then
            for _, r in ipairs({ f:GetRegions() }) do
                if type(r) == "table" and r.GetObjectType and r:GetObjectType() == "Line" then
                    lineFrames = lineFrames + 1
                    local t = WC.qtrailTex(r)
                    firstTex = firstTex or t
                    if t:find("line_arrow", 1, true) then G.frame = f; G.why = nil; return f end
                    local okF, lv = pcall(f.GetFrameLevel, f)
                    if okF and lv == base + 3 then byLevel = byLevel or f end
                    break
                end
            end
        end
    end
    if byLevel then G.frame = byLevel; G.why = nil; return byLevel end
    G.why = string.format("frame not found (%d children, %d with lines, first texture %s)", kids, lineFrames,
        firstTex and firstTex:sub(-40) or "none")
    return nil
end
function WC.qtrailGp()
    local G, mm = WC.QTGP, _G.Minimap
    local f = WC.qtrailGpFrame()
    if not f then return nil end
    local s = {}
    local function r1(v) return math.floor(v * 10 + 0.5) / 10 end
    for _, r in ipairs({ f:GetRegions() }) do
        if #s >= G.MAX then break end
        if type(r) == "table" and r.GetObjectType and r:GetObjectType() == "Line" and r:IsShown() then
            local ok1, _, _, x1, y1 = pcall(r.GetStartPoint, r)
            local ok2, _, _, x2, y2 = pcall(r.GetEndPoint, r)
            if ok1 and ok2 and type(x1) == "number" and type(y1) == "number" and type(x2) == "number" and type(y2) == "number"
                and WC.isPlain(x1) and WC.isPlain(y1) and WC.isPlain(x2) and WC.isPlain(y2) then
                local okC, _, _, cb = pcall(r.GetVertexColor, r)
                local k = 0
                if okC and type(cb) == "number" and WC.isPlain(cb) then k = (cb < 0.2) and 0 or ((cb < 0.55) and 1 or 2) end
                s[#s + 1] = { r1(x1), r1(y1), r1(x2), r1(y2), k }
            end
        end
    end
    if #s == 0 then G.why = "frame found, 0 shown lines"; return nil end
    G.why = nil
    local okZ, zoom = pcall(mm.GetZoom, mm)
    zoom = (okZ and type(zoom) == "number" and WC.isPlain(zoom)) and zoom or 0
    local okI, ind = pcall(function() return IsIndoors and IsIndoors() end)
    local yd = ((okI and ind) and G.YD.indoor or G.YD.outdoor)[zoom] or 466
    local okR, rot = pcall(function() return GetCVarBool and GetCVarBool("rotateMinimap") end)
    local facing = 0
    if okR and rot then local okF, fa = pcall(GetPlayerFacing); if okF and type(fa) == "number" and WC.isPlain(fa) then facing = fa end end
    local okW, w = pcall(mm.GetWidth, mm)
    return { w = (okW and type(w) == "number" and WC.isPlain(w)) and r1(w) or 140, yd = r1(yd), rot = math.floor(facing * 1000 + 0.5) / 1000, s = s }
end
-- the API's path for the full map document (only when the API gives one)
function WC.qtrailPath()
    local _, path = WC.qtrailApi()
    if type(path) ~= "table" then return nil end
    local n = #path
    if n < 2 then return nil end
    local step = math.max(1, math.ceil(n / WC.QTRAIL_PTS))
    local out = {}
    for i = 1, n, step do
        local p = path[i]
        if type(p) == "table" and type(p.uiMapID or p[1]) == "number" then
            local m, x, y = p.uiMapID or p[1], p.x or p[2], p.y or p[3]
            if type(x) == "number" and type(y) == "number" then
                out[#out + 1] = { m, math.floor(x * 10000 + 0.5) / 10000, math.floor(y * 10000 + 0.5) / 10000 }
            end
        end
    end
    return #out >= 2 and out or nil
end

-- ---------------------------------------------------------------- THE GROUP ON THE MAP (b-group-map)
-- The user: party / raid members on the Map room, the map module and Home's small map, in their class colours (names in the module and
-- the room). Read only: per member (party1-4 / raid1-40, never the player) UnitPosition (world yards and its instance / continent: the
-- game gives nothing inside instances, so such members are left out), the name, the class and its colour as the game's own
-- RAID_CLASS_COLORS has it (so the app keeps no colour table), dead / offline. At most once a second; nothing while ungrouped except
-- grpN = 0 for ZERO_TICKS reads when the group goes.
-- (issue #30, the player 2026-11-06: "after leaving a party, the player dot stayed on the map at their last location"; 2026-11-11) the
-- single grpN = 0 was lost whenever the player stood still as the group went: Core's ticker sends a position document only when its
-- key changes, so the one read that said "no group" was built and dropped, and the app kept the last members for good. Now every read
-- bumps G.seq (Core's key carries it, so the document goes out standing too), and the "no group" read repeats ZERO_TICKS times, one a
-- second, so one lost document cannot keep a dot; the app also ages members out (GroupMembers.STALE_MS).
WC.grp = { at = 0, had = false, EVERY = 1.0, ZERO_TICKS = 5, zero = 0, seq = 0 }
function WC.grpRead()
    local G = WC.grp
    local now = GetTime()
    if now - G.at < G.EVERY then return nil end
    G.at = now
    local okN, n = pcall(function() return GetNumGroupMembers and GetNumGroupMembers() or 0 end)
    n = (okN and type(n) == "number" and WC.isPlain(n)) and n or 0
    if n <= 0 then
        if G.had then G.had = false; G.zero = G.ZERO_TICKS end
        if G.zero > 0 then G.zero = G.zero - 1; G.seq = G.seq + 1; return {}, 0 end
        return nil
    end
    G.had = true; G.zero = 0; G.seq = G.seq + 1
    local okR, raid = pcall(function() return IsInRaid and IsInRaid() end)
    local prefix = (okR and raid) and "raid" or "party"
    local count = (okR and raid) and n or (n - 1)
    local out = {}
    for i = 1, math.min(count, 40) do
        local u = prefix .. i
        local ok, m = pcall(function()
            if not UnitExists(u) or UnitIsUnit(u, "player") then return nil end
            local wx, wy, _, cont = UnitPosition(u)
            if type(wx) ~= "number" or type(wy) ~= "number" or not (WC.isPlain(wx) and WC.isPlain(wy)) then return nil end
            local name = UnitName(u)
            local _, cls = UnitClass(u)
            local cc = cls and RAID_CLASS_COLORS and RAID_CLASS_COLORS[cls]
            return {
                n = (type(name) == "string" and WC.isPlain(name)) and name or "?",
                c = (type(cls) == "string") and cls or nil,
                col = cc and cc.colorStr or nil,
                wx = math.floor(wx * 10 + 0.5) / 10, wy = math.floor(wy * 10 + 0.5) / 10,
                cont = (type(cont) == "number" and WC.isPlain(cont)) and cont or nil,
                dead = UnitIsDeadOrGhost(u) and true or nil,
                off = (not UnitIsConnected(u)) and true or nil,
            }
        end)
        if ok and m then out[#out + 1] = m end
    end
    return out, #out
end

-- ---------------------------------------------------------------- THE DUNGEON ATLAS (feat/dungeon-atlas, dg1; dg2 the 1613 runtime split; the user, 2026-12-07: "build our own
-- dungeon atlas ... and then making our own interface for it"; their picks: a Dungeons mode in the Map room that opens on its own
-- when the player enters a dungeon, the game's own Encounter Journal if it works, else our own table)
-- THE DUNGEON DOCUMENT {"type":"dungeon","v":"dg2"}: where the player is, from plain API values only, sent when it changes:
--   inst 0 / 1 (IsInInstance), it (its kind: "party", "raid", ...), id (GetInstanceInfo's instance map id), dn (its name), zone / sub
--   (GetZoneText / GetSubZoneText: the app's own table turns the subzone into the dungeon's floor or wing), k = this run's kills
--   [{e = encounter id, n = name}] from the game's own events (ENCOUNTER_END with success, BOSS_KILL; one kill however many fire),
--   kn = the kills counter, ev = what sent it ("enter", "zone", "kill", "leave").
-- A run's kills are kept in memory only (a reload or a new character forgets them: nothing saved) and start over when the player
-- enters ANOTHER dungeon (a different instance map); leaving and coming back to the same one keeps them (a wipe's run back).
-- Never the minimap or the screen, no position (the game gives none inside), nothing set, no CVar / binding / macro, no cell.
-- (the 1613 rework: the Encounter Journal probe the branch had is not carried: its fourth-page code went to the tooltip's stick hold,
-- Book b107, while the atlas was out)
WC.dungeonInit = function()
    local D = { V = "dg2", kills = {}, kn = 0, id = nil, last = nil, seen = {} }
    WC.dungeon = D
    -- dg2 (test 1613, the runtime split: the user's pick "Rework the atlas so those names are read from the player's own game files at
    -- runtime"): the atlas's dungeons by QuestieDB's own zone ids (its dungeons.lua keys and their alternatives: GPL-3, no map id, nothing
    -- of the game's tables); Quests' q77 groups QuestieDB's quests by them. tools/test_dungeon_atlas_data.py keeps this equal to the "qz"
    -- of companion/app/src/main/assets/dungeons/dungeons.json
    D.AREAS = { [2437] = true, [718] = true, [1581] = true, [10029] = true, [209] = true, [10014] = true, [10015] = true,
                [10016] = true, [10017] = true, [10018] = true, [10019] = true, [719] = true, [10020] = true, [10021] = true,
                [717] = true, [721] = true, [133] = true, [10030] = true, [10031] = true, [10032] = true, [491] = true, [1717] = true,
                [796] = true, [6109] = true, [6386] = true, [10008] = true, [10009] = true, [10010] = true, [722] = true,
                [1337] = true, [1517] = true, [10033] = true, [1176] = true, [978] = true, [2100] = true, [10000] = true,
                [1477] = true, [1417] = true, [1584] = true, [1585] = true, [1583] = true, [10003] = true, [10004] = true,
                [10005] = true, [10006] = true, [10007] = true, [2557] = true, [10023] = true, [10024] = true, [10025] = true,
                [10026] = true, [10027] = true, [2057] = true, [10011] = true, [10012] = true, [10013] = true, [2017] = true,
                [15475] = true, [15828] = true, [16074] = true, [16544] = true, [16611] = true, [16732] = true, [16919] = true }
    local function plainS(fn) local v = S(fn); return WC.plainStr(v) end
    function D.read()
        local okN, inInst, kind = CALL(IsInInstance)
        local out = { type = "dungeon", v = D.V, inst = (okN and inInst) and 1 or 0 }
        if okN and type(kind) == "string" and WC.isPlain(kind) then out.it = kind end
        local okG, name, itype, _, _, _, _, _, imap = CALL(GetInstanceInfo)
        if okG then
            if type(imap) == "number" and WC.isPlain(imap) then out.id = imap end
            if type(name) == "string" and WC.isPlain(name) then out.dn = name end
            if not out.it and type(itype) == "string" and WC.isPlain(itype) then out.it = itype end
        end
        out.zone = plainS(GetZoneText)
        out.sub = plainS(GetSubZoneText)
        return out
    end
    function D.send(ev)
        local d = D.read()
        if d.inst == 1 and d.id and d.id ~= D.id then
            if D.id ~= nil then D.kills = {}; D.seen = {} end     -- another dungeon: a new run
            D.id = d.id
        end
        d.k = D.kills
        d.kn = D.kn
        local key = table.concat({ d.inst, tostring(d.id), tostring(d.sub), tostring(d.zone), D.kn }, "|")
        if key == D.last and ev ~= "kill" then return false end
        D.last = key
        d.ev = ev
        pcall(function() WC.send(WC.encode(d)); WC.push() end)
        return true
    end
    function D.kill(eid, ename)
        if type(eid) == "number" and not WC.isPlain(eid) then eid = nil end
        if type(ename) == "string" and not WC.isPlain(ename) then ename = nil end
        if type(eid) ~= "number" and type(ename) ~= "string" then return false end
        local key = type(eid) == "number" and ("e" .. eid) or ("n" .. ename)
        if D.seen[key] then return false end                    -- BOSS_KILL and ENCOUNTER_END both fire for one kill
        D.seen[key] = true
        if type(eid) == "number" and type(ename) == "string" then D.seen["n" .. ename] = true end
        if #D.kills >= 40 then return false end
        D.kills[#D.kills + 1] = { e = type(eid) == "number" and eid or nil, n = type(ename) == "string" and ename or nil }
        D.kn = D.kn + 1
        return D.send("kill")
    end
    local f = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "ZONE_CHANGED", "ZONE_CHANGED_INDOORS", "ZONE_CHANGED_NEW_AREA", "ENCOUNTER_END", "BOSS_KILL" }) do
        pcall(f.RegisterEvent, f, e)
    end
    f:SetScript("OnEvent", function(_, e, a1, a2, _, _, a5)
        if e == "ENCOUNTER_END" then
            if a5 == 1 or a5 == true then D.kill(a1, a2) end
        elseif e == "BOSS_KILL" then
            D.kill(a1, a2)
        else
            local okN, inInst = CALL(IsInInstance)
            D.send((okN and inInst) and (e == "PLAYER_ENTERING_WORLD" and "enter" or "zone") or "leave")
        end
    end)
end
WC.dungeonInit()

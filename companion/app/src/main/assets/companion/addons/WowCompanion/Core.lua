-- WowCompanion / Core.lua  -- wiring: collect on change, emit, push.
local ADDON = ...
local WC = _G.WowCompanion

-- core1 THE LOADING SCREENS (memory relief 2; the user's picks, 2026-11-14: "RELIEF AT ZONE CHANGES: the add-on reports loading
-- screens (LOADING_SCREEN_ENABLED / DISABLED, plain events, a tiny doc or an existing doc field; no polling) and the app runs
-- MemWatch.relieve at each loading screen"): the issue triage's low-memory kills came while the GAME loaded (Play, the world, a zone),
-- and only Play and the world told the app. Now each loading screen is one tiny document, {"type":"load","on":true|false,"v":COREV},
-- from the game's own two events (no payload, nothing read, no timer). The start is FLUSHED in the event itself (WC.flush, not the
-- throttled push: the push's C_Timer may not run until the load is over, which is the moment the app must hear it before); the end
-- goes out with the next push. One extra pad burst per loading screen. Nothing is written to the game (no binding, CVar, macro).
-- (Core.lua had no version tag before core1; it is sent in the document so a stale build is visible in the app's log.)
-- core2 (test build 1529, the user's pick 2026-11-24: "Lighter add-ons + log" = "... no 15 s snapshot mid-fight ..."): the 15 s heartbeat's
-- FULL snapshot (the action bar, the map, the bags, the player: the heaviest Lua work the add-on does, every 15 s) is not built in a fight
-- (InCombatLockdown). In its place a tiny {"type":"beat","v":COREV} keeps the app's "the game is live" clock (InputGate: 25 s; the
-- indoor builder: 30 s) going in a long fight with no other document; the full snapshot owed goes out at the fight's end
-- (PLAYER_REGEN_ENABLED), so the app's map / bags heal at once after the fight. Out of a fight nothing changed.
-- core3 (PR 615, based on a pull request by RenaeTheRaven; the user's ruling 2026-11-27): the 15 s heartbeat's full snapshot is collected
-- over five frames (WC.heartbeatStaged), the same document; with two fixes of ours: a snapshot sent mid-chain (WC.fullSeq moved) makes
-- the last stage send nothing (the app already has a fresher bar / equipment, and lastBar / lastEquip keep the newer values), and a
-- fight that starts mid-chain stops it at the next stage (WC.heartOwed: the owed heartbeat goes out at PLAYER_REGEN_ENABLED, as core2's).
-- core4 (test build 1550, the user: "I dont see the buffs in my party bar?"): core3's chain never called WC.snapshot("heartbeat"), so
-- every add-on that RIDES the heartbeat (hooksecurefunc(WC, "snapshot") with reason "heartbeat": Auras, Character, Quests, Chat, Hub,
-- Calendar, Social, Professions, PvP, Group Finder, Interact, Dialogs, ActionBar's state wrap) lost its 15 s resend from core3 on. Home's
-- buffs (HomeAuras: 40 s without a document = not live) went blank 40 s after the last aura change. Now a SIXTH stage, its own frame,
-- calls WC.snapshot("heartbeat") with WC.hbRiding set: Core's own body returns at once (the chain already sent the document) and every
-- rider runs as before core3. It runs even when stage 5 sent nothing (a fresher full went out mid-chain); never in a fight.
-- core5 (issue 657, the user: "I want a REALLY hard look at stutters in general"; going into and out of a fight stuttered while the bottom
-- screen's band grew / shrank): the router called WC.snapshot directly on the fight's edges, on every UPDATE_BINDINGS (our own router's
-- 10-20 override bindings at each edge fire it too) and on the bar's events, and WC.snapshot always collects and encodes the action bar
-- (20-24 ms on the Thor) before its duplicate check, then the whole document (82-97 ms) when the bar changed - which it always does at a
-- fight's edge (the bar carries InCombatLockdown). Now:
--   (a) PLAYER_REGEN_DISABLED builds NO snapshot (ActionBar's WC.stateEdge state document tells the app the fight began, the frame after);
--   (b) PLAYER_REGEN_ENABLED: the owed heartbeat (core2) or the fight-end snapshot goes out EDGE_QUIET later, collected over frames
--       (one collect per frame, as core3's heartbeat), so neither lands in the edge frame nor while the app's band moves;
--   (c) ACTIONBAR_SLOT_CHANGED / ACTIONBAR_PAGE_CHANGED / UPDATE_BINDINGS / BAG_UPDATE_DELAYED go through ONE coalesced snapshot
--       (WC.snapshotLater: at most one per SNAP_WINDOW, the trailing edge kept), first checked against a cheap signature of the bar
--       (every action slot's kind / id / icon, the twelve ACTIONBUTTON keys, the page: plain getters, no encode) - an unchanged
--       signature (our own override bindings never change it: GetBindingKey without the override flag) costs no collect at all;
--   (d) ACTIONBAR_UPDATE_USABLE / ACTIONBAR_UPDATE_STATE / GET_ITEM_INFO_RECEIVED are no longer Core's: ActionBar's state document
--       (hudS, its own 0.5 s window) carries usable / state / range, Bags its own bag document (it owns GET_ITEM_INFO_RECEIVED), and the
--       app reads the legacy `slots` only when no `hud` came (CastView). A late-loading worn item's name heals on the 15 s heartbeat.
-- Read only, as before: nothing of the game is written (no binding, CVar, macro).
-- core6 (int/1577: core5 + fix/addon-frame-budget's fb1): the coalesced chain (WC.snapshotLater, the fight's end) encodes once
-- (WC.sendFull, the bags take stage 2's equipment) and its riders go through Sink.lua's queue (WC.runRiders(reason, true)): one rider
-- per frame, each once; a fight that begins mid-drain holds them (the heartbeat owed, as a heartbeat's riders), a zone's keep draining.
-- core7 (a player, 2026-12-15: PC controls changed until DS Forever was disabled; the user's pick "Idle until DS Forever", Safety dr1):
-- the F12 reload override waits for this session's hello (WC.onDriven); a hello in a fight binds it at the fight's end, as before.
-- core8 (Safety dr2): the goodbye gives F12 back; the next hello binds it again.
local COREV = "core8"
function WC.onLoadingScreen(on)
    WC.send(WC.encode({ type = "load", on = on and true or false, v = COREV }))
    if on then WC.flush() else WC.push() end
end

local function say(s)
    if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r " .. s) end
end

local lastBar = nil

-- Emit a full snapshot. Called on login, on any action-bar change, and on /wc.
local lastEquip = nil
local function snapBody(reason)
    if WC.hbRiding then return false end                             -- core4: the staged chain sent it; only the riders run (fb1: a zone's too)
    if WC.evRiding ~= nil and reason == WC.evRiding then return false end   -- core5: the same for WC.snapshotLater's chain
    local bar = WC.collectActionBar()
    local json = WC.encode(bar)
    -- EQUIPMENT HAS ITS OWN KEY. The bags session found PLAYER_EQUIPMENT_CHANGED snapshots, and
    -- the GET_ITEM_INFO_RECEIVED that follows once a new item's info arrives, both being dropped
    -- as duplicates because the action bar had not changed. Only those two events pay for
    -- collecting the equipment here: the bar events fire many times a second in combat.
    local equipped, equipJson
    if reason == "PLAYER_EQUIPMENT_CHANGED" or reason == "GET_ITEM_INFO_RECEIVED" then
        equipped = WC.collectEquipped()
        equipJson = WC.encode(equipped or {})
    end
    -- Skip an identical re-emit; the flush is what costs bytes, not the collect.
    -- The dedup key is the ACTION BAR (plus equipment, above), so anything that changes the
    -- MAP and not the bar must be listed here or it is silently swallowed -- which is exactly
    -- what happened to a freshly harvested vendor: the bar had not changed, so the snapshot
    -- carrying the new pin was dropped and the pin appeared only on the next unrelated change.
    -- Map.lua's "questlines" (the available quests changed) and "turnin" (a quest on this map
    -- became ready to hand in, or stopped being) are the same case: map-only changes. So is
    -- "supertrack": the player focused another quest, and the map's arrow must follow it. So is
    -- "tracking": Find Herbs / Minerals switched, and the map's node spots must follow it. So is
    -- "waypoint": the map pin was placed, moved or cleared (map.uwp).
    if json == lastBar and (equipJson == nil or equipJson == lastEquip)
       and reason ~= "manual" and reason ~= "zone" and reason ~= "harvest"
       and reason ~= "heartbeat" and reason ~= "questlines" and reason ~= "turnin"
       and reason ~= "supertrack" and reason ~= "tracking" and reason ~= "waypoint" then
        return false
    end
    lastBar = json
    equipped = equipped or WC.collectEquipped()
    lastEquip = equipJson or WC.encode(equipped or {})
    WC.fullSeq = (WC.fullSeq or 0) + 1                               -- core3: a staged heartbeat under way sends nothing after this
    WC.sendFull(reason, bar, json, WC.collectPlayer(), WC.collectMapSafe(), equipped, lastEquip)
    return true
end
-- fb1: the snapshot, then its riders (Sink.lua WC.runRiders: a heartbeat's and a zone's one per frame, the rest at once)
function WC.snapshot(reason)
    local evr = WC.evRiding ~= nil and reason == WC.evRiding         -- core6: WC.snapshotLater's chain (the fight's end too): queued riders
    local r = snapBody(reason)
    if WC.runRiders then WC.runRiders(reason, evr) end
    return r
end

-- fb1 ENCODE ONCE: the "full" document spliced from the parts already encoded for the dedup keys (the bar, the equipment), the bags
-- encoded with the equipment it carries spliced in too (WC.encodeWith, Safety.lua). Byte for byte what
-- WC.emit({ type = "full", v, reason, actionbar, player, map, bags, equipped }) wrote (tools/test_frame_budget.py compares them);
-- the bags take the equipment already collected (WC.collectBags(equipped)) instead of reading the 19 slots again.
function WC.sendFull(reason, bar, barJson, player, map, equipped, equipJson, bags)
    bags = bags or WC.collectBags(equipped)
    local pre = { actionbar = barJson, equipped = equipJson }
    if WC.encodeWith and type(bags) == "table" and equipJson and rawequal(bags.equipped, equipped) then
        pre.bags = WC.encodeWith(bags, { equipped = equipJson })
    end
    local doc = { type = "full", v = WC.VERSION, reason = reason, actionbar = bar, player = player, map = map, bags = bags,
                  equipped = equipped }
    WC.emit(doc, WC.encodeWith and WC.encodeWith(doc, pre) or nil)
end

-- THE MAP NEVER STOPS THE BARS (test29: an error in the map's build - a key clash, Map.lua:1004 - threw out the whole "full"
-- document every 15 s, the action bar and bags with it, and the user's bars went grey). The map is built under pcall: an error
-- sends { ok = false, err } in its place and everything else goes out as always.
function WC.collectMapSafe()
    local ok, m = pcall(WC.collectMap)
    if ok then return m end
    return { ok = false, err = tostring(m):sub(1, 200) }
end

-- core3 THE HEARTBEAT IN STAGES, one per frame (PR 615, based on a pull request by RenaeTheRaven): exactly what WC.snapshot("heartbeat")
-- emits (always sent, the dedup keys updated), split over five consecutive frames (a C_Timer.After(0) chain). In one go it was 82-97 ms
-- of Lua inside a single game frame (timed on an Adreno 740 Thor: the bar 20-24 ms, the equipment 14-30, the bags 17-18, the encode
-- 15-18, the map 3, the send 5-7), a 200-320 ms picture freeze every 15 s with frame generation; staged, the largest stage is 31-33 ms.
-- Ours: (a) a full snapshot sent while the chain runs (an event's, WC.fullSeq moved) makes the last stage send NOTHING - the app has
-- the newer document, and lastBar / lastEquip keep the newer values; (b) a fight that starts mid-chain stops it before the next stage
-- (no collecting in a fight, core2's rule): WC.heartOwed, and the owed heartbeat goes out at PLAYER_REGEN_ENABLED. A second call
-- while a chain runs is dropped; an error in a stage ends the chain (WC.hbErr keeps its first 200 characters for /dump).
-- fb1 (fix/addon-frame-budget): THE MAP CHANGE IN STAGES TOO. A new uiMap (the 0.1 s ticker below) sent the whole unsplit snapshot
-- AND every rider in the ticker's own frame (150-300 ms, with no loading screen to hide it). It now runs this same chain with the
-- reason "zone": the same document (reason "zone"), stage by stage, then its riders one per frame (Sink.lua WC.runRiders). Unlike the
-- heartbeat a zone chain is NOT stopped by a fight (the zone snapshot was sent in a fight before too), and is never dropped: one asked
-- while a chain runs is run after it (hbNext). While a zone chain runs the ticker sends no position (WC.zoneStaging): the app gets the
-- new map's document before a position on it, as before. The stages encode once: the bar's and the equipment's JSON are the dedup keys
-- and are spliced into the document (WC.sendFull); the bags take the equipment collected in stage 2 (no second read of the 19 slots).
local hbBusy, hbNext = false, nil
function WC.heartbeatStaged(reason)
    reason = reason or "heartbeat"
    if hbBusy then
        if reason == "zone" then hbNext = "zone" end                 -- a heartbeat asked mid-chain is dropped (as before); a zone is not
        return
    end
    hbBusy = true
    local zone = reason == "zone"
    if zone then WC.zoneStaging = true end
    local st = {}
    local seq = WC.fullSeq or 0
    local stages = {
        function() st.bar = WC.collectActionBar(); st.barJson = WC.encode(st.bar) end,
        function() st.equipped = WC.collectEquipped(); st.equipJson = WC.encode(st.equipped or {}) end,
        function() st.player = WC.collectPlayer(); st.map = WC.collectMapSafe() end,
        function() st.bags = WC.collectBags(st.equipped) end,
        function()
            if (WC.fullSeq or 0) ~= seq and not zone then return end -- (a) a fresher full document went out mid-chain
            lastBar = st.barJson
            lastEquip = st.equipJson
            WC.fullSeq = (WC.fullSeq or 0) + 1
            WC.zoneStaging = false
            WC.sendFull(reason, st.bar, st.barJson, st.player, st.map, st.equipped, st.equipJson, st.bags)
        end,
        function()                                                   -- core4: the riders, from their own frame (fb1: one per frame)
            WC.hbRiding = true
            local ok, err = pcall(WC.snapshot, reason)
            WC.hbRiding = false
            if not ok then error(err, 0) end
        end,
    }
    local i = 0
    local function nextStage()
        i = i + 1
        local icl = _G.InCombatLockdown
        if not zone and type(icl) == "function" and icl() then      -- (b) a fight began: owed, collected after it
            WC.heartOwed = true
            hbBusy = false
            if hbNext then local r = hbNext; hbNext = nil; WC.heartbeatStaged(r) end
            return
        end
        local ok, err = pcall(stages[i])
        if not ok then WC.hbErr = tostring(err):sub(1, 200) end
        if ok and i < #stages then C_Timer.After(0, nextStage); return end
        hbBusy = false
        if zone then WC.zoneStaging = false end
        if hbNext then local r = hbNext; hbNext = nil; WC.heartbeatStaged(r) end
    end
    C_Timer.After(0, nextStage)
end

-- A forced snapshot, coalesced. The harvester fires on MERCHANT_SHOW etc., and the player is
-- standing at the thing when it does, so the map must include it on the very next push -- but
-- three events can land in one frame (a merchant that also repairs and trains) and each must not
-- pay its own 48 KiB pad burst.
local soonQueued = false
function WC.snapshotSoon(reason)
    if soonQueued then return end
    soonQueued = true
    C_Timer.After(0, function()
        soonQueued = false
        WC.snapshot(reason or "harvest")
    end)
end

-- core5 THE BAR'S EVENTS AND THE FIGHT'S EDGES, COALESCED AND STAGED (see COREV).
local SNAP_WINDOW = 1.0         -- at most one coalesced snapshot a second (the first of a quiet spell goes the next frame)
local EDGE_QUIET = 0.35         -- nothing collected for this long after a fight's edge (the edge frame and the app's band motion)
local SIG_SLOTS = 180           -- every action slot the bar documents can show (the gamepad pages' storage too)
WC.SNAP_WINDOW, WC.EDGE_QUIET = SNAP_WINDOW, EDGE_QUIET
local function nowT()
    local ok, t = pcall(GetTime)
    return ok and type(t) == "number" and t or 0
end
local function sigPart(v)
    local tv = type(v)
    if tv == "nil" then return "" end
    if (tv == "number" or tv == "string" or tv == "boolean") and WC.isPlain(v) then return tostring(v) end
    return "?"
end
-- the bar's cheap signature: what the documented bar is built from, read with plain getters (no tables, no encode). Equal = the bar
-- document would be the same as far as these events can change it.
function WC.barSig()
    local t = {}
    local gi, gt, gk = _G.GetActionInfo, _G.GetActionTexture, _G.GetBindingKey
    for i = 1, SIG_SLOTS do
        local ok, kind, id = pcall(gi, i)
        local okT, tex = pcall(gt, i)
        t[i] = (ok and (sigPart(kind) .. ":" .. sigPart(id)) or "x") .. ":" .. (okT and sigPart(tex) or "x")
    end
    for i = 1, 12 do
        local ok, k = pcall(gk, "ACTIONBUTTON" .. i)
        t[SIG_SLOTS + i] = ok and sigPart(k) or "x"
    end
    local okP, pg = pcall(_G.GetActionBarPage)
    t[SIG_SLOTS + 13] = okP and sigPart(pg) or "x"
    WC.barSigs = (WC.barSigs or 0) + 1
    return table.concat(t, "|")
end

-- one coalesced snapshot, collected one piece per frame (bar + the duplicate check / equipment / player + map / bags / emit / riders)
local later = { reason = nil, fightEnd = false, armed = false, at = -1e9, sig = nil, busy = false }
local edgeAt = -1e9
WC.evChains = 0
local runLater
local function arm()
    if later.armed or later.busy then return end
    local t = nowT()
    local due = math.max(later.at + SNAP_WINDOW, edgeAt + EDGE_QUIET, t)
    later.armed = true
    C_Timer.After(due - t, runLater)
end
local function evChain(reason)
    later.busy = true
    WC.evChains = WC.evChains + 1
    local st, seq = {}, WC.fullSeq or 0
    local i = 0
    local stages
    stages = {
        function()
            st.bar = WC.collectActionBar(); st.barJson = WC.encode(st.bar)
            if st.barJson == lastBar then i = #stages - 1 end           -- the same bar: no document, only the riders (as before)
        end,
        function() st.equipped = WC.collectEquipped(); st.equipJson = WC.encode(st.equipped or {}) end,
        function() st.player = WC.collectPlayer(); st.map = WC.collectMapSafe() end,
        function() st.bags = WC.collectBags(st.equipped) end,           -- core6: the equipment collected above (fb1)
        function()
            if (WC.fullSeq or 0) ~= seq then return end                  -- a fresher full document went out meanwhile (core3's rule)
            lastBar = st.barJson
            lastEquip = st.equipJson
            WC.fullSeq = (WC.fullSeq or 0) + 1
            WC.sendFull(reason, st.bar, st.barJson, st.player, st.map, st.equipped, st.equipJson, st.bags)   -- core6: encode once (fb1)
        end,
        function()                                                       -- the riders (Sink.lua), queued: one per frame (core6), once
            WC.evRiding = reason
            local ok, err = pcall(WC.snapshot, reason)
            WC.evRiding = nil
            if not ok then error(err, 0) end
        end,
    }
    local function nextStage()
        i = i + 1
        local ok, err = pcall(stages[i])
        if not ok then WC.evErr = tostring(err):sub(1, 200) end
        if ok and i < #stages then C_Timer.After(0, nextStage); return end
        later.busy = false
        if later.reason then arm() end                                  -- what came in meanwhile: its own run (the window kept)
    end
    C_Timer.After(0, nextStage)
end
runLater = function()
    later.armed = false
    if later.busy then return end
    local t = nowT()
    if t < edgeAt + EDGE_QUIET - 1e-6 or t < later.at + SNAP_WINDOW - 1e-6 then arm(); return end
    local reason, fightEnd = later.reason, later.fightEnd
    later.reason, later.fightEnd = nil, false
    if not reason then return end
    local okS, sig = pcall(WC.barSig)
    if not okS then sig = nil end
    if not fightEnd and sig ~= nil and sig == later.sig then return end  -- nothing the bar shows changed: no collect at all
    later.sig = sig
    later.at = t
    evChain(fightEnd and "PLAYER_REGEN_ENABLED" or reason)
end
function WC.snapshotLater(reason)
    later.reason = reason or "later"
    arm()
end
-- the fight's edges: nothing collected in the edge frame; the start sends nothing (WC.stateEdge does), the end its snapshot later
function WC.fightEdge(starting)
    edgeAt = nowT()
    if starting then return end
    if WC.heartOwed then                                                 -- core2's owed heartbeat, EDGE_QUIET later (core3's stages)
        WC.heartOwed = false
        C_Timer.After(EDGE_QUIET, function() WC.heartbeatStaged() end)
        return
    end
    later.fightEnd = true
    WC.snapshotLater("PLAYER_REGEN_ENABLED")
end

local f = CreateFrame("Frame")
local started = false

local function start()
    if started then return end
    started = true
    WC.emit({ type = "hello", v = WC.VERSION, proto = WC.PROTO })
    WC.probeLineLengths()      -- one-shot; see Sink.lua


    -- MOVEMENT. Nothing in the event list fires when the player walks, which is why the map
    -- sat still. Poll position instead, emit only on actual change, and let the throttled
    -- flush bound the cost.
    local lastKey = ""
    local lastMapID = nil
    local moving = false
    -- 0.1 s. The map is a minimap replacement, so the sample rate is what makes the arrow
    -- glide rather than hop; 0.25 quantised movement into four steps a second.
    C_Timer.NewTicker(0.1, function()
        local okP, pos = pcall(WC.collectPos)          -- an error in the tick's build never breaks the ticker (test29)
        if not okP or not pos then return end
        WC.trailMap(pos.mapID)
        -- A NEW MAP means new quests, POIs and flight points. A position-only update would
        -- leave the old zone's markers on screen over the new zone's coordinates, which is
        -- exactly what happened walking from Elwynn Forest into Stormwind City.
        if pos.mapID ~= lastMapID then
            lastMapID = pos.mapID
            lastKey = ""
            WC.trailMap(pos.mapID)
            WC.heartbeatStaged("zone")                                -- fb1: in stages, its riders one per frame (see WC.heartbeatStaged)
            return
        end
        if WC.zoneStaging then lastKey = ""; return end               -- fb1: the new map's document first
        -- indoors is in the key: stepping through a doorway changes nothing about x/y but it
        -- does change how the map should be framed, and without it that emit is deduped away.
        -- the soft-interact target too (Map.lua collectSoft): a new node in front of the player,
        -- or stepping into its range, must reach the map while standing still.
        -- (issue #30, 2026-11-11) the group's read too (Map.lua grpRead's seq, once a second while grouped and for 5 s after it goes):
        -- standing still the members' dots still move, and the "no group" read is never built and dropped. The seq is in the key on
        -- EVERY tick (review 2026-11-11): only on the read's tick, the key went seq -> "" -> same, three sends a second standing still
        local key = string.format("%.4f|%.4f|%.2f|%s|%s|%s", pos.x or 0, pos.y or 0,
                                  pos.facing or 0, tostring(pos.indoors),
                                  WC.softKey and WC.softKey(pos.soft) or "",
                                  type(WC.grp) == "table" and tostring(WC.grp.seq) or "")
        -- Unchanged means stopped. Two things are owed to the app at that moment:
        --  * ONE MORE UPDATE whose trail shows the stop. The app projects the arrow ahead
        --    along the current velocity to hide latency, and a stop otherwise reaches it only
        --    as silence, which it has to wait out before it believes it. A trail of standing
        --    samples is zero velocity it can act on immediately.
        --  * a flush. The last update may have been written inside the throttle window, and
        --    nothing else flushes until the 15 s heartbeat.
        -- pushThrottled is a no-op when nothing is pending, so standing still stays free.
        if key == lastKey then
            if moving then
                moving = false
                pos.tr = WC.drainTrail()
                if WC.drainAggro then local okA, ag = pcall(WC.drainAggro); if okA then pos.ag = ag end end   -- the live aggro layer
                WC.send(WC.encode({ type = "pos", map = pos }))
            end
            WC.pushThrottled()
            return
        end
        lastKey = key
        moving = true
        -- The 30 Hz sample ring rides along. It costs nothing -- see Trail.lua: payload
        -- bytes displace pad bytes one for one -- and it is what lets the app draw a smooth
        -- arrow from a slow flush instead of a stepped one from a fast flush.
        pos.tr = WC.drainTrail()
        -- the live aggro layer's record (Trail.lua WC.live) rides along too, the same way: payload in place of padding
        if WC.drainAggro then local okA, ag = pcall(WC.drainAggro); if okA then pos.ag = ag end end
        pos.fms = math.floor(WC.flushMs * 100 + 0.5) / 100     -- what the last pad cost, ms
        pos.fmax = math.floor(WC.flushMax * 100 + 0.5) / 100
        WC.send(WC.encode({ type = "pos", map = pos }))
        WC.pushThrottled()
    end)

    -- HEARTBEAT. A full snapshot on a slow timer, emitted even when nothing changed.
    -- Without it the app has no way back to a drawn map after it loses the stream, and it loses
    -- the stream routinely: the log is ROTATED once it passes 48 MB (a flush is ~60 KB whatever
    -- it carries, so walking fills it in minutes), and a cold app start on an already-large log
    -- rotates immediately. Position updates alone cannot rebuild the map -- they carry no
    -- quests, POIs or services -- so the room sat on "Waiting for the game" until the player
    -- happened to change zone. 15 s costs one flush; the alternative is a blank map.
    C_Timer.NewTicker(15.0, function()
        local icl = _G.InCombatLockdown
        if type(icl) == "function" and icl() then                    -- core2: no full snapshot mid-fight (see COREV)
            WC.heartOwed = true
            WC.send(WC.encode({ type = "beat", v = COREV }))
            WC.pushThrottled()
            return
        end
        WC.heartOwed = false
        WC.heartbeatStaged()                                         -- core3: in stages, one per frame (see WC.heartbeatStaged)
    end)

    -- Chat: buffered, not per-message. The General channel alone can produce several lines a
    -- second and each emit would otherwise cost its own pad burst.
    C_Timer.NewTicker(1.0, function()
        local ch = WC.collectChat()
        if not ch then return end
        WC.send(WC.encode({ type = "chat", chat = ch }))
        WC.pushThrottled()
    end)
    say("v" .. WC.VERSION .. " ready  |cff9a8b6e/wc|r to force a snapshot")
    WC.snapshot("login")
end

-- Every event Chat.lua asked for goes to the chat buffer, whatever its name. The router used to
-- test only for the "CHAT_MSG_" prefix, so UI_ERROR_MESSAGE, registered through the same list,
-- fell through to WC.snapshot, whose action-bar dedupe dropped it: the red error text never
-- reached the Chat room. Built ONCE, at load (Chat.lua is earlier in the .toc, so the list
-- exists by now); the router pays one table lookup per event, nothing more.
local CHAT_EVENT = {}
for _, e in ipairs(WC.CHAT_EVENTS or {}) do CHAT_EVENT[e] = true end
local LATER_EVENT = { ACTIONBAR_SLOT_CHANGED = true, ACTIONBAR_PAGE_CHANGED = true, UPDATE_BINDINGS = true, BAG_UPDATE_DELAYED = true }

f:SetScript("OnEvent", function(_, event, a1, a2, a3, a4, a5, a6, a7, a8, a9, a10, a11, a12)
    if event == "PLAYER_LOGIN" or event == "PLAYER_ENTERING_WORLD" then
        start()
    elseif WC.SERVICE_EVENT and WC.SERVICE_EVENT[event] then
        -- A service interaction. Emitted on its own rather than folded into the generic
        -- snapshot path, because WC.snapshot() suppresses an identical re-emit and a newly
        -- discovered vendor must never be the thing that gets suppressed.
        WC.onInteract(event)
    elseif CHAT_EVENT[event] then
        WC.onChatRaw(event, a1, a2, a3, a4, a5, a6, a7, a8, a9, a10, a11, a12)  -- buffered
    elseif event == "LOADING_SCREEN_ENABLED" or event == "LOADING_SCREEN_DISABLED" then
        pcall(WC.onLoadingScreen, event == "LOADING_SCREEN_ENABLED")             -- core1: never a snapshot (see the top)
    elseif started then
        -- core5: the fight's edges build nothing in their frame (core2's owed heartbeat goes out after the end, in stages)
        if event == "PLAYER_REGEN_DISABLED" or event == "PLAYER_REGEN_ENABLED" then
            WC.fightEdge(event == "PLAYER_REGEN_DISABLED")
            return
        end
        if LATER_EVENT[event] then WC.snapshotLater(event); return end    -- core5: coalesced, checked by the bar's signature first
        WC.snapshot(event)                                                -- PLAYER_EQUIPMENT_CHANGED (rare; it collects the equipment)
    end
end)

-- RegisterEvent RETURNS a boolean on this client, so an event name this build does not have
-- is detectable instead of silently never firing. Report the misses rather than guessing.
local WANT = {
    "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD",
    "BAG_UPDATE_DELAYED", "PLAYER_EQUIPMENT_CHANGED",                            -- core5: not GET_ITEM_INFO_RECEIVED (see COREV)
    "ACTIONBAR_SLOT_CHANGED", "ACTIONBAR_PAGE_CHANGED",                          -- core5: not ACTIONBAR_UPDATE_USABLE / _STATE
    "UPDATE_BINDINGS", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED",
    "LOADING_SCREEN_ENABLED", "LOADING_SCREEN_DISABLED",                         -- core1 (a build without them: in missingEvents)
}
local missing = {}
for _, e in ipairs(WC.CHAT_EVENTS or {}) do WANT[#WANT + 1] = e end
WC.SERVICE_EVENT = {}
for _, e in ipairs(WC.HARVEST_EVENTS or {}) do
    WANT[#WANT + 1] = e
    WC.SERVICE_EVENT[e] = true
end
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", missingEvents = missing })) end)
end

-- RELOAD KEY. The companion's Settings > Reload sends ONE key press, and this binds that key
-- to ReloadUI(). Typing "/reload" into chat does not work reliably here. MEASURED 2026-09-27:
-- the moment the game's chat box opens, Android's keyboard system takes the injected
-- characters, so the box opened and none of the seven characters ever arrived. A single key
-- never opens a text box.
-- It is an OVERRIDE binding: nothing is written to the player's own key bindings, and it
-- disappears with the addon. Bindings cannot change in combat, so it is applied out of combat.
-- The binding is reported as a `cap` so the app side can be checked without firing a reload.
-- NOT a character key. The first try was numpad "/": GameNative delivers Android's
-- KEYCODE_NUMPAD_DIVIDE as a plain "/" CHARACTER, so WoW saw its own "/" key and opened chat
-- with a slash in it (measured 2026-09-27, binding confirmed active at the time). F12 has no
-- character, so it can only arrive as itself.
local RELOAD_KEY = "F12"                   -- Android KEYCODE_F12 (142)
local reloadBtn = CreateFrame("Button", "WowCompanionReloadButton", UIParent)
reloadBtn:SetScript("OnClick", function() ReloadUI() end)
local rk = CreateFrame("Frame")
rk:RegisterEvent("PLAYER_LOGIN")
rk:RegisterEvent("PLAYER_REGEN_ENABLED")
-- core7: not before DS Forever's hello (a plain PC session keeps its own F12)
pcall(WC.onDriven or pcall, function() if rk:GetScript("OnEvent") then pcall(rk:GetScript("OnEvent"), rk, "HELLO") end end)
pcall(WC.onBye or type, function() pcall(ClearOverrideBindings, rk); rk:RegisterEvent("PLAYER_REGEN_ENABLED") end)
rk:SetScript("OnEvent", function()
    if WC.driven == false then return end
    if InCombatLockdown() then return end
    SetOverrideBindingClick(rk, true, RELOAD_KEY, "WowCompanionReloadButton")
    rk:UnregisterEvent("PLAYER_REGEN_ENABLED")
    pcall(function()
        WC.send(WC.encode({ type = "cap", reloadKey = RELOAD_KEY,
                            reloadBound = GetBindingAction(RELOAD_KEY, true) or "" }))
        WC.push()
    end)
end)

SLASH_WOWCOMPANION1 = "/wc"
SlashCmdList["WOWCOMPANION"] = function()
    WC.snapshot("manual")
    say("snapshot pushed (seq " .. WC.seqNow() .. ")")
end

-- /wcmap  -- report which minimap frames exist and whether they are hideable
-- /wcmap hide | show  -- actually do it. Reversible, refused in combat.
SLASH_WCMAP1 = "/wcmap"
SlashCmdList["WCMAP"] = function(arg)
    arg = (arg or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    if arg == "hide" then
        local ok, which = WC.hideMinimap()
        say(ok and ("minimap hidden via " .. tostring(which)) or ("could not hide: " .. tostring(which)))
        WC.snapshot("manual")
        return
    elseif arg == "show" then
        local ok, which = WC.showMinimap()
        say(ok and ("minimap restored via " .. tostring(which)) or ("could not show: " .. tostring(which)))
        WC.snapshot("manual")
        return
    end
    local found = WC.probeMinimapFrames()
    WC.emit({ type = "cap", minimapFrames = found, map = WC.collectMapSafe() })
    if #found == 0 then
        say("|cffff5555no minimap frame found|r")
    else
        for _, f in ipairs(found) do
            say(f.name .. "  shown=" .. tostring(f.shown) .. "  hide()=" .. tostring(f.hasHide) .. "  protected=" .. tostring(f.protected))
        end
    end
    say("try |cffffd100/wcmap hide|r then |cffffd100/wcmap show|r")
end

-- /wccheck -- the coordinate self test, on demand and in chat.
-- This is the whole on-device validation: stand anywhere, run it, read errYards. Under about
-- 5 yards means the bundled world->map transform agrees with the client's own map position, so
-- the axes are right and this build's map rect matches the one the dataset was built against.
-- A failure here invalidates every bundled pin, which is why the app hides them rather than
-- drawing them dimmer.
SLASH_WCCHECK1 = "/wccheck"
SlashCmdList["WCCHECK"] = function()
    local chk = WC.checkCoords()
    local line
    if not chk or chk.ok == nil then
        line = "|cffff5555self test unavailable|r"
    elseif not chk.ok then
        line = "|cffff5555FAIL|r " .. tostring(chk.why or "") ..
               "  err " .. tostring(chk.errYards and math.floor(chk.errYards + 0.5) or "?") .. " yd"
    else
        line = "|cff8fc47aPASS|r  err " .. math.floor((chk.errYards or 0) + 0.5) .. " yd" ..
               "  uiMap " .. tostring(chk.uiMapID) .. "  continent " .. tostring(chk.continent)
    end
    if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r " .. line) end
    WC.emit({ type = "cap", coordCheck = chk })
end

-- WowCompanionCharacter / Auras.lua
-- THE PLAYER'S BUFFS AND DEBUFFS, for Home's small map (the user's ask, 2026-09-29 ~17:30, via Home: buffs top left,
-- debuffs bottom left, each group a button that opens a list to read an aura or remove it). Written by the character
-- session at Home's request; Home draws it.
-- (a9) At the END of this file, in its own block: Home's DAMAGE METER (the `dmeter` document, a player's ask of 2026-11-08).
--
-- READING is all this file does to the game, with ONE exception: REMOVING A BUFF (the user's pick, 2026-09-29 17:49,
-- relayed by Home from the tracking session: "Out of combat only": select, then ONE Remove tap). Two tap-pad rows:
--   `aurapick`   a plain row, slot key = the buff's auraInstanceID. Out of combat only, it finds that BUFF and ARMS the
--                cancel cell: our own secure button gets type "cancelaura" and spell = the buff's name. It changes
--                nothing in the game (the amended lock's no-action pick tap). Reply: {"type":"auraack","op":"pick"}.
--   `auracancel` one SECURE cell (TapPad.secureRow). A tap on it is the game's own "cancelaura" secure action
--                (CancelSpellByName on the armed name), run by the game from a real touch; never a call from this file.
--                Then the cell is disarmed again. Reply: {"type":"auraack","op":"cancel"}, ok = the buff is gone.
-- The cancel cell does NOTHING until a pick arms it, stays armed PICK_SECONDS at most, and is disarmed after its tap and
-- when a fight starts, so a stray tap on it can never remove anything. Every SetAttribute checks InCombatLockdown() first. The app sends pick + cancel for ONE touch on "Remove" (Home's side).
-- Debuffs cannot be removed (the game has no cancel for them); weapon enchants are not offered.
--
-- WHAT IT SENDS: {"type":"auras","v":AV, "b":[..], "d":[..], "e":[..], "lock":true|nil, "combat":true|nil,
--                 "now":GetTime(), "sec":{secret,threw}, "full":true|nil}
--   b  the buffs, in the game's own order (its buff frame's: C_UnitAuras index order, "HELPFUL"), at most 32
--   d  the debuffs, the game's order ("HARMFUL"), at most 16
--   e  temporary weapon enchants (poisons, stones, oils): the game shows them first in its buff row
--   one aura = { id  = auraInstanceID: plain even in combat (C_UnitAuras.GetUnitAuraInstanceIDs carries no secrecy flag)
--                x   = its index in the game's list for that filter (what a "cancelaura" cell's `index` means); out of
--                      combat only
--                n   = name;  i = icon fileDataID;  s = stacks (only when above 1);  sp = spellId
--                dur = full duration in seconds (0 = no end);  exp = when it ends, on the game's clock (GetTime);
--                      the app's time left = exp - now, counted from the log line's own time
--                t   = the dispel type ("Magic", "Curse", "Disease", "Poison"): the game colours a debuff's border by it
--                tip = the tooltip's lines after the name (out of combat, read once per aura; the "N min remaining"
--                      line is left out: the app has exp; a10: up to TIP_LINES lines, the app's sheet shows them all)
--                me  = (a10, buffs) the game's own isFromPlayerOrPlayerPet: true = yours or your pet's, false = someone
--                      else's; absent when the game hides it (the aura lock) - the app then says "Other buffs"
--                k   = (a10, buffs) "food" (the game's own Well Fed / Food / Drink names, read once with C_Spell) or
--                      "flask" (a flask's or a phial's name: FLASK_WORDS, a word list - English, Spanish, French, German) }
--   one enchant = { slot = 16 main hand / 17 off hand / 18 ranged, i = icon (the weapon's, as the game shows it),
--                   s = charges (above 0 only), exp = its end on the game's clock }
-- Sent when something changed (UNIT_AURA for the player, coalesced), plus on every core heartbeat with "full".
--
-- SECRECY (read in the game's API docs 2026-09-29, NOT yet measured on the device): GetAuraDataByIndex /
-- GetAuraDataByAuraInstanceID and the aura tooltips carry SecretWhenUnitAuraRestricted: secret "when combat,
-- encounter, challenge mode, or PvP match addon restrictions are in effect", with NO exception for the player's
-- own auras; a spell can be flagged never- or always-secret. So while C_Secrets.ShouldAurasBeSecret() says yes
-- (or, if it is missing, in combat) the list is built from the instance IDs alone and each field goes through
-- the kernel: a secret field is the SECRET sentinel, so Home can show "?" and still count them. A never-secret
-- spell keeps its name and icon in combat.

local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local CALL, isPlain = WC.CALL, WC.isPlain
local format = string.format

local AV = "a11"    -- bump on every change; the app shows it, so a stale build is visible
-- a11 (2026-12-08, THE COLLECTIONS ROOM: the user, "We need to develope the collection and legacy talent pages."): two more fixed keys
-- on this row, "copen" / "cclose", handed to Collections.lua (the room took / lets go of the controller). No game action
-- a10 (2026-12-03, the AURA SHEET: the user, "its really hard to see what im doing in it and get a good basis of what I am looking at";
-- their pick: the buffs grouped as yours / from others / weapon enchants / food & flasks): each buff says whose it is (`me`, the
-- game's isFromPlayerOrPlayerPet, plain only) and food / flask (`k`); the tooltip keeps up to TIP_LINES lines (was 8: the sheet never
-- cuts it). Out of a fight only, as every field: a fight still sends nothing (a8)
-- a9 (2026-11-27): + Home's damage meter, the `dmeter` document, in its own block at the end of this file (nothing above it changed)
-- a8 (#558 / #476, the user 2026-11-19: "Just remove them during fights"): IN A FIGHT the bottom screen's buffs / debuffs are hidden
-- entirely, so nothing is read: the document says hide = true with empty lists (no aura read, no tooltip, no enchant read, the pad's
-- aura slots kept as they were) and the app draws none of them - no frozen list, no estimate, no note. The fight: PLAYER_REGEN_DISABLED
-- until PLAYER_REGEN_ENABLED, or the game's own word (UnitAffectingCombat / InCombatLockdown). Out of it every list comes back at once
-- (REGEN_ENABLED sends). Outside a fight the reads are as before (a7), the locked route included (an encounter's aura lock).
local MAX = { HELPFUL = 32, HARMFUL = 16 }      -- the game's BUFF_MAX_DISPLAY / DEBUFF_MAX_DISPLAY

-- ---------------------------------------------------------------- safe reads (as Character.lua)

local tally = { secret = 0, threw = 0 }

local function P(v)
    if type(v) == "nil" then return nil end
    if not isPlain(v) then tally.secret = tally.secret + 1; return WC.SECRET end
    return v
end
-- a number, or the SECRET sentinel when the game hid it (so the app can tell "hidden" from "none")
local function PNs(v) v = P(v); if type(v) == "number" or v == WC.SECRET then return v end end
local function PSs(v) v = P(v); if type(v) == "string" then return v end end

local function strip(s)
    s = s:gsub("|c%x%x%x%x%x%x%x%x", "")
    s = s:gsub("|cn[^:]*:", "")
    s = s:gsub("|r", "")
    s = s:gsub("|T.-|t", "")
    s = s:gsub("|A.-|a", "")
    s = s:gsub("|n", "\n")
    return s
end

local function tenth(n) return math.floor(n * 10 + 0.5) / 10 end

-- One call whose SINGLE return is wanted, or false + the error text: the kernel's CALL drops the text, and the first
-- device fight (2026-09-29 20:40:46) threw twice with no reason recorded. Only for functions with one return value.
local function call1(fn, ...)
    if type(fn) ~= "function" then return false, "missing" end
    return pcall(fn, ...)
end

-- a failed call's error text, safe for the wire and short
local function errText(e)
    e = PSs(e)
    if not e or e == WC.SECRET then return e end
    return strip(e):sub(1, 140)
end

local function secretNow()
    local v = type(WC.oracle) == "function" and WC.oracle("ShouldAurasBeSecret") or nil
    if type(v) == "boolean" and isPlain(v) then return v end
    local ok, c = CALL(InCombatLockdown)
    return ok and c == true
end

-- ---------------------------------------------------------------- tooltips

-- The game's "N min remaining" lines (SPELL_TIME_REMAINING_*), as patterns: left out of `tip`, the app has `exp`.
local REMAINING = {}
for _, k in ipairs({ "SPELL_TIME_REMAINING_SEC", "SPELL_TIME_REMAINING_MIN", "SPELL_TIME_REMAINING_HOURS",
                     "SPELL_TIME_REMAINING_DAYS" }) do
    local g = _G[k]
    if type(g) == "string" then
        -- "%d sec remaining" / "%d |4sec:sec; remaining" -> a Lua pattern
        local p = g:gsub("|4[^;]*;", "\1"):gsub("[%^%$%(%)%.%[%]%*%+%-%?]", "%%%0"):gsub("%%d", "%%d+"):gsub("\1", ".-")
        REMAINING[#REMAINING + 1] = "^" .. p .. "$"
    end
end
local function isRemaining(line)
    for _, p in ipairs(REMAINING) do if line:find(p) then return true end end
    return false
end

-- Read once per aura instance: a tooltip is dozens of lines of work, and its text does not change for one aura.
local tipCache = {}
local TIP_LINES = 30            -- a10: the tooltip's lines kept (the game's longest aura tooltips run to a dozen or so)

-- a10: a buff's kind for the app's sheet - "food" when its name is the game's own name for Well Fed (contained: "Hearty Well Fed"),
-- Food or Drink (C_Spell.GetSpellName, so in the game's language; read once), "flask" when a word of its name starts as a flask's or a
-- phial's does in English, Spanish, French or German (FLASK_WORDS: the game has no flask flag; another language says nothing); else nil
local kindOf
do
    local foods, wellFed = nil, nil
    local FLASK_WORDS = { "Flask", "Phial", "Frasco", "Redoma", "Flacon", "Fiole", "Fläschchen", "Phiole" }
    local function names()
        if foods then return foods end
        foods = {}
        local get = type(C_Spell) == "table" and C_Spell.GetSpellName or nil
        for i, id in ipairs({ 19705, 433, 430 }) do            -- Well Fed, Food, Drink
            local ok, n = CALL(get, id)
            if ok and type(n) == "string" and isPlain(n) and n ~= "" then
                foods[n] = true
                if i == 1 then wellFed = n end
            end
        end
        return foods
    end
    kindOf = function(n)
        if type(n) ~= "string" or n == "" or n == WC.SECRET then return nil end
        if names()[n] or (wellFed and n:find(wellFed, 1, true)) then return "food" end
        local spaced = " " .. n
        for _, w in ipairs(FLASK_WORDS) do
            if spaced:find(" " .. w, 1, true) then return "flask" end
        end
        return nil
    end
end
local function tipOf(id, filter)
    if tipCache[id] ~= nil then return tipCache[id] or nil end
    local fn = C_TooltipInfo and (filter == "HELPFUL" and C_TooltipInfo.GetUnitBuffByAuraInstanceID
                                  or C_TooltipInfo.GetUnitDebuffByAuraInstanceID)
    local ok, data = CALL(fn, "player", id, filter)
    if not ok or type(data) ~= "table" then tipCache[id] = false; return nil end
    local lines, out = P(data.lines), {}
    if type(lines) ~= "table" then tipCache[id] = false; return nil end
    for k = 2, math.min(#lines, TIP_LINES) do               -- line 1 is the name
        local l = lines[k]
        local t = type(l) == "table" and PSs(l.leftText) or nil
        if t and t ~= WC.SECRET then
            t = strip(t)
            if t ~= "" and not isRemaining(t) then out[#out + 1] = t end
        elseif t == WC.SECRET then
            tipCache[id] = nil                               -- hidden right now: try again later, cache nothing
            return nil
        end
    end
    tipCache[id] = #out > 0 and out or false
    return tipCache[id] or nil
end

-- ---------------------------------------------------------------- the lists

-- One aura's fields from the game's AuraData (field names as the game's own buff frame reads them).
local function entry(d, id, x, filter, locked)
    local a = { id = id, x = x }
    d = P(d)
    if type(d) ~= "table" then return a end
    a.n = PSs(d.name)
    a.i = PNs(d.icon)
    local s = PNs(d.applications)
    if s == WC.SECRET or (type(s) == "number" and s > 1) then a.s = s end
    a.sp = PNs(d.spellId)
    local dur, exp = PNs(d.duration), PNs(d.expirationTime)
    if type(dur) == "number" then a.dur = tenth(dur) elseif dur then a.dur = dur end
    if type(exp) == "number" then
        if exp > 0 then a.exp = tenth(exp) end
    elseif exp then
        a.exp = exp
    end
    a.t = PSs(d.dispelName)
    if not locked and type(id) == "number" then a.tip = tipOf(id, filter) end
    if filter == "HELPFUL" then
        -- a10: whose it is (plain only: a hidden answer says nothing) and its kind, for the app's groups
        local me = P(d.isFromPlayerOrPlayerPet)
        if type(me) == "boolean" then a.me = me end
        a.k = kindOf(a.n)
    end
    return a
end

local function list(filter, locked)
    local out = {}
    if type(C_UnitAuras) ~= "table" then tally.threw = tally.threw + 1; return out end
    if not locked then
        -- the game's own order: index 1.. for this filter (what its buff frame shows, and what "cancelaura" means by index)
        for x = 1, MAX[filter] do
            local ok, d = CALL(C_UnitAuras.GetAuraDataByIndex, "player", x, filter)
            if not ok then tally.threw = tally.threw + 1; break end
            if type(d) == "nil" then break end
            local id = type(d) == "table" and PNs(d.auraInstanceID) or nil
            out[#out + 1] = entry(d, id, x, filter, false)
        end
        return out
    end
    -- restricted (combat and the like): the instance IDs are plain; every other field as the game allows
    local why = nil
    local ok, ids = call1(C_UnitAuras.GetUnitAuraInstanceIDs, "player", filter, MAX[filter])
    if not ok then tally.threw = tally.threw + 1; why = errText(ids) end
    ids = ok and P(ids) or nil
    if type(ids) == "table" then
        for k = 1, math.min(#ids, MAX[filter]) do
            local id = PNs(ids[k])
            if type(id) == "number" then
                local okd, d = call1(C_UnitAuras.GetAuraDataByAuraInstanceID, "player", id)
                if not okd then tally.threw = tally.threw + 1; why = why or errText(d); d = nil end
                out[#out + 1] = entry(d, id, nil, filter, true)
            end
        end
    end
    if #out > 0 then return out, "ids", why end
    -- The ID list failed or came back EMPTY (the first fight on the Thor, 20:40:46, sent b = [] while a buff may still have
    -- been on): cross-check with the index loop. Its end is a nil, which type() reads safely even under secrecy; every
    -- field goes through the kernel, so a hidden id is the SECRET sentinel and the entry still counts.
    for x = 1, MAX[filter] do
        local okx, d = call1(C_UnitAuras.GetAuraDataByIndex, "player", x, filter)
        if not okx then tally.threw = tally.threw + 1; why = why or errText(d); break end
        if type(d) == "nil" then break end
        local dd = P(d)
        local id = type(dd) == "table" and PNs(dd.auraInstanceID) or WC.SECRET
        out[#out + 1] = entry(d, id, nil, filter, true)
    end
    return out, (#out > 0) and "index" or ((type(ids) == "table") and "ids" or "none"), why
end

-- Temporary weapon enchants, as the game's buff frame reads them (C_Item.GetWeaponEnchantInfo per Enum.WeaponSlot;
-- the icon is the weapon's own, slots 16 / 17 / 18).
local SLOT = { [0] = 16, [1] = 17, [2] = 18 }
local function enchants()
    local out = {}
    if not (C_Item and type(C_Item.GetWeaponEnchantInfo) == "function" and type(Enum) == "table"
            and type(Enum.WeaponSlot) == "table") then return out end
    local now = GetTime()
    for _, slotID in pairs(Enum.WeaponSlot) do
        local ok, list = CALL(C_Item.GetWeaponEnchantInfo, slotID)
        list = ok and P(list) or nil
        if type(list) == "table" then
            for _, e in pairs(list) do
                if type(e) == "table" and P(e.hasEnchant) == true then
                    local slot = SLOT[slotID]
                    local okt, tex = CALL(GetInventoryItemTexture, "player", slot)
                    local x = { slot = slot, i = okt and PNs(tex) or nil }
                    local c = PNs(e.charges)
                    if c == WC.SECRET or (type(c) == "number" and c > 0) then x.s = c end
                    local left = PNs(e.timeLeft)                      -- milliseconds
                    if type(left) == "number" then x.exp = math.floor(now + left / 1000 + 0.5) elseif left then x.exp = left end
                    out[#out + 1] = x
                end
            end
        end
    end
    table.sort(out, function(a, b) return a.slot < b.slot end)
    return out
end

-- ---------------------------------------------------------------- sending

local lastKey = nil

-- Build the document; send it when it differs from the last one (or always when forced). `now` and `full` are
-- left out of the comparison: the app needs the clock, but a tick of it is not a change.
local fightFlag = false          -- a8: PLAYER_REGEN_DISABLED .. PLAYER_REGEN_ENABLED
local function inFight()
    if fightFlag then return true end
    local okc, c = CALL(UnitAffectingCombat, "player")
    if okc and c == true then return true end
    local okl, l = CALL(InCombatLockdown)
    return okl and l == true
end

local function emit(force)
    tally.secret, tally.threw = 0, 0
    -- a8: in a fight nothing is read; the app hides every aura display until the fight's end
    if inFight() then
        local doc = { type = "auras", v = AV, b = {}, d = {}, e = {}, hide = true, combat = true }
        if WC.pad then local okp, g = pcall(WC.pad.describe); if okp then doc.pad = g end end
        local okk, key = pcall(WC.encode, doc)
        if not okk then return false end
        if key == lastKey and not force then return false end
        lastKey = key
        doc.now = tenth(GetTime())
        doc.full = force or nil
        WC.send(WC.encode(doc))
        return true
    end
    local locked = secretNow()
    local doc = { type = "auras", v = AV }
    local vb, vd, wb, wd
    local ok = pcall(function()
        doc.b, vb, wb = list("HELPFUL", locked)
        doc.d, vd, wd = list("HARMFUL", locked)
        doc.e = enchants()
    end)
    -- while locked: which read gave each list ("ids", "index", or "none" = both failed), so a device log can tell a true
    -- empty list from a failed read
    if locked then doc.via = { b = vb, d = vd, eb = wb, ed = wd } end
    if not ok then doc.err = true end
    doc.lock = locked or nil
    local okc, c = CALL(UnitAffectingCombat, "player")
    doc.combat = (okc and c == true) or nil
    doc.sec = { secret = tally.secret, threw = tally.threw }
    -- the buffs' pad slots (out of combat only: removal is), and the grid, as Quests publishes them
    local pad = WC.pad
    if pad and not locked and doc.b then
        local present = {}
        for _, a in ipairs(doc.b) do
            if type(a.id) == "number" then a.slot = pad.slotFor("aura", a.id); present[a.id] = true end
        end
        present.open, present.close = true, true          -- the Character room's two fixed cells are never freed
        present.copen, present.cclose = true, true        -- a11: nor the Collections room's two
        pad.retain("aura", present)
    end
    if pad then local okp, g = pcall(pad.describe); if okp then doc.pad = g end end
    -- forget the tooltips of auras that are gone
    local live = {}
    for _, l in ipairs({ doc.b or {}, doc.d or {} }) do for _, a in ipairs(l) do if a.id then live[a.id] = true end end end
    for id in pairs(tipCache) do if not live[id] then tipCache[id] = nil end end
    -- fb1: each field encoded once (WC.encodeParts): the key, then the document with the clock and the full mark, from the same parts
    local okp, parts = pcall(function() return WC.encodeParts and WC.encodeParts(doc) or {} end)
    if not okp then parts = {} end
    local okk, key = pcall(function() return WC.encodeWith and WC.encodeWith(doc, parts) or WC.encode(doc) end)
    if not okk then return false end
    if key == lastKey and not force then return false end
    lastKey = key
    doc.now = tenth(GetTime())
    doc.full = force or nil
    WC.send(WC.encodeWith and WC.encodeWith(doc, parts) or WC.encode(doc))
    doc.now, doc.full = nil, nil
    return true
end

local queued = false
local function soon(delay)
    if queued then return end
    queued = true
    C_Timer.After(delay or 0.3, function()
        queued = false
        if emit(false) then WC.push() end
    end)
end

-- ---------------------------------------------------------------- events

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, e, unit)
    if e == "UNIT_AURA" or e == "UNIT_INVENTORY_CHANGED" then
        if unit ~= nil and unit ~= "player" then return end
    end
    -- a8: the fight's start hides the lists at once, its end brings them back at once
    if e == "PLAYER_REGEN_DISABLED" then fightFlag = true; if emit(false) then WC.push() end return end
    if e == "PLAYER_REGEN_ENABLED" then fightFlag = false; if emit(false) then WC.push() end return end
    soon()
end)
-- UNIT_AURA for the player only, where the client can filter it (as the game's buff frame registers it)
local okU = pcall(function() return f:RegisterUnitEvent("UNIT_AURA", "player") end)
if not okU then pcall(f.RegisterEvent, f, "UNIT_AURA") end
local okI = pcall(function() return f:RegisterUnitEvent("UNIT_INVENTORY_CHANGED", "player") end)
if not okI then pcall(f.RegisterEvent, f, "UNIT_INVENTORY_CHANGED") end
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED" }) do
    pcall(f.RegisterEvent, f, e)
end

-- ---------------------------------------------------------------- removing a buff (the user's pick 17:49)

local PICK_SECONDS = 5          -- the cancel tap must follow its pick within this
local armed = nil               -- { id, name, at } while the cancel cell holds a buff's name
local cell = nil                -- the auracancel secure button (made by TapPad, out of combat)

local function ack(op, id, ok, why, extra)
    local out = { type = "auraack", op = op, id = id, ok = ok and true or false, why = why, v = AV }
    if extra then for k, v in pairs(extra) do out[k] = v end end
    WC.send(WC.encode(out))
    soon()
    WC.push()
end

-- Our own secure button's attributes only, and only out of combat (the game forbids it in combat anyway).
local function disarm()
    armed = nil
    if cell and not InCombatLockdown() then
        pcall(cell.SetAttribute, cell, "type", nil)
        pcall(cell.SetAttribute, cell, "spell", nil)
    end
end

-- the buff with this instance ID, from the HELPFUL list (so a debuff can never be picked): its name, or nil + why
local function buffName(id)
    if type(C_UnitAuras) ~= "table" then return nil, "no aura API" end
    for x = 1, MAX.HELPFUL do
        local ok, d = CALL(C_UnitAuras.GetAuraDataByIndex, "player", x, "HELPFUL")
        if not ok then return nil, "the game refused the read" end
        d = P(d)
        if type(d) ~= "table" then break end
        if P(d.auraInstanceID) == id then
            local n = PSs(d.name)
            if not n or n == WC.SECRET then return nil, "the game hides its name" end
            return n
        end
    end
    return nil, "not a current buff"
end

local function onPick(key)
    -- the Character room's two fixed cells in this row (the pad owner's ruling 2026-09-30: the pad is full, so they share my own
    -- row): "open" / "close" take / let go of the controller for the room opened in the app (Character.lua). No game action.
    if key == "open" or key == "close" then
        local C = WC.character
        if type(C) == "table" then pcall(key == "open" and C.touchOpen or C.touchClose) end
        return
    end
    if key == "copen" or key == "cclose" then
        -- a11: the Collections room's two keys (Collections.lua claims them at load; the pad is full). No game action
        local C = WC.collections
        if type(C) == "table" then pcall(key == "copen" and C.open or C.close) end
        return
    end
    if InCombatLockdown() then return ack("pick", key, false, "in combat") end
    if type(key) ~= "number" then return ack("pick", nil, false, "unknown slot") end
    if not cell then return ack("pick", key, false, "no cancel cell") end
    local name, why = buffName(key)
    if not name then disarm(); return ack("pick", key, false, why) end
    local okT = pcall(cell.SetAttribute, cell, "type", "cancelaura")
    local okS = pcall(cell.SetAttribute, cell, "spell", name)
    if not (okT and okS) then disarm(); return ack("pick", key, false, "could not arm") end
    local mine = { id = key, name = name, at = GetTime() }
    armed = mine
    -- a pick with no cancel after it: disarm (out of combat; if combat began, at its end)
    C_Timer.After(PICK_SECONDS, function() if armed == mine and not InCombatLockdown() then disarm() end end)
    ack("pick", key, true, nil, { n = name, secs = PICK_SECONDS })
end

-- after the game's own secure action ran (or did nothing, when unarmed): say whether the buff is gone, then disarm
local checking = nil            -- the pick whose cancel is being checked: ONE answer per pick
local doneAt = -1e9             -- when the last cancel was answered: a repeat right after it gets no answer at all
local function onCancel()
    local a = armed
    -- MEASURED on the Thor (2026-09-29 20:55:08): one Remove gave TWO cancel answers (WCB1 1844 + 1845, the same ms): this
    -- hook ran twice for one tap (the secure cell's click on both press and release, or a second tap). The game's cancel
    -- itself is harmless twice; the answer must come once.
    if a and checking == a then return end
    if not a and GetTime() - doneAt < 1 then return end         -- the same tap's second call, after its answer
    if not a then return ack("cancel", nil, false, "nothing picked") end
    checking = a
    local late = GetTime() - a.at > PICK_SECONDS
    C_Timer.After(0.2, function()
        if checking == a then checking = nil end
        local still = buffName(a.id) ~= nil
        disarm()
        doneAt = GetTime()
        if late and still then return ack("cancel", a.id, false, "the pick had run out") end
        ack("cancel", a.id, not still, still and "still there" or nil, { n = a.name })
    end)
end

if WC.pad then
    -- the Character room's fixed cells FIRST (columns 0 and 1; Character.lua, loaded before this file, claims them too)
    if type(WC.pad.slotFor) == "function" then WC.pad.slotFor("aura", "open"); WC.pad.slotFor("aura", "close") end
    if type(WC.pad.slotFor) == "function" then WC.pad.slotFor("aura", "copen"); WC.pad.slotFor("aura", "cclose") end      -- a11
    WC.pad.op("aurapick", "aura", onPick)
    -- ITS SECURE CELLS (the pad is full: the Character room shares my own row, 2026-10-01; 1.0.8: its gear sets too): 0 = the buff cancel, no action
    -- until a pick arms it; 1 / 2 = the game's own Character window opened / closed the game's way (Character.lua owns them)
    -- cells 3.. (Character.lua's EQ_FIRST): the gear sets' Equip / Save / Yes / No, no secure action (a tap runs onCell only)
    local C0 = WC.character
    local eqFirst = type(C0) == "table" and C0.eqFirst or nil
    local function initCell(btn, col)
        if col == 0 or col == nil then cell = btn; pcall(btn.SetAttribute, btn, "type", nil) return end
        if eqFirst and col >= eqFirst then pcall(btn.SetAttribute, btn, "type", nil) return end
        local C = WC.character
        if type(C) ~= "table" then return end
        if col == 1 and type(C.initOpenCell) == "function" then pcall(C.initOpenCell, btn) end
        if col == 2 and type(C.initCloseCell) == "function" then pcall(C.initCloseCell, btn) end
    end
    local function onCell(col)
        if col == 0 or col == nil then return onCancel() end
        local C = WC.character
        if type(C) ~= "table" then return end
        if eqFirst and col >= eqFirst then
            if type(C.onSetCell) == "function" then pcall(C.onSetCell, col) end
            return
        end
        if col == 1 and type(C.onOpenTap) == "function" then pcall(C.onOpenTap) end
        if col == 2 and type(C.onCloseTap) == "function" then pcall(C.onCloseTap) end
    end
    WC.pad.secureRow("auracancel", (type(C0) == "table" and C0.eqCells) or 3, initCell, onCell)
    WC.pad.onLayout(function() soon() end)
end
-- A FIGHT DISARMS THE CELL AT ITS START (the pad owner's rule, 2026-09-29): PLAYER_REGEN_DISABLED runs just before the game's
-- combat lockdown, so the attributes can still be cleared there; later they cannot (a SetAttribute on a protected frame in
-- combat is ADDON_ACTION_BLOCKED; disarm() checks InCombatLockdown() before every SetAttribute anyway). PLAYER_REGEN_ENABLED
-- stays as the safety net for a start the client did not announce in time.
local g = CreateFrame("Frame")
pcall(g.RegisterEvent, g, "PLAYER_REGEN_DISABLED")
pcall(g.RegisterEvent, g, "PLAYER_REGEN_ENABLED")
g:SetScript("OnEvent", function() if armed then disarm() end end)

-- RIDE THE CORE HEARTBEAT (as Character.lua and Quests do): the whole list again, marked "full".
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "auras", function(reason)
        if RIDE[reason] then pcall(emit, true) end
    end)
end

WC.auras = { version = AV, emit = emit, tips = tipCache, armed = function() return armed end, fight = inFight }     -- for tools/test_auras.py

-- ================================================================ HOME'S DAMAGE METER (a9: the `dmeter` document)
-- THE DAMAGE METER for Home's bottom screen (a player, 2026-11-08: on the PC they play with EllesmereUIDamageMeters; on the Thor they
-- asked for (1) their own DPS live during a fight and (2) after it, the group's breakdown). Read straight from the game's own built-in
-- meter, C_DamageMeter: no dependency on EllesmereUI or any other add-on. Home draws it (DamageMeterView.kt), where Edit Home puts it.
--
-- WHAT THIS CLIENT HAS (read 2026-11-08 in EllesmereUIDamageMeters 9.8.2, whose .toc lists Interface 16001, and in EllesmereUI
-- MythicTimer's run summary; both are written against this client):
--   * C_DamageMeter.GetCombatSessionFromType(Enum.DamageMeterSessionType.Current, Enum.DamageMeterType.DamageDone / .HealingDone)
--     -> a session whose .combatSources is the meter's list, LARGEST FIRST (the engine's own order). One source = { name,
--     sourceGUID, classFilename, isLocalPlayer, totalAmount, amountPerSecond, specIconID, ... }. "Current" is the fight going
--     on, or the last one until the next pull rolls it (EUI_DamageMeters_Window.lua 2043-2048, _Appearance.lua 58).
--   * C_DamageMeter.GetSessionDurationSeconds(sessionType): the fight's seconds (one argument: no meter type).
--   * C_DamageMeter.IsDamageMeterAvailable(): asked first where it exists (MythicTimer's MeterReady).
--   * events DAMAGE_METER_COMBAT_SESSION_UPDATED, DAMAGE_METER_CURRENT_SESSION_UPDATED (can fire continuously in a fight),
--     DAMAGE_METER_RESET (EUI_DamageMeters_State.lua 524-526); ADDON_RESTRICTION_STATE_CHANGED fires AFTER a restriction lifts.
--   * The game's own meter WINDOW may be off (Settings > Top screen's Damage meter row shows or hides it: Hub.lua); the API works
--     either way. Nothing here touches the window.
-- SECRECY (EllesmereUI's field notes, EUI_DamageMeters_Format.lua 250-300, 504, 553; MythicTimer 147-150):
--   * IN A FIGHT every source's name, sourceGUID and amounts are SECRET, YOUR OWN ROW'S TOO (measured on a Thor, 1.60.1, 2026-11-28:
--     isLocalPlayer and classFilename plain; name, totalAmount and amountPerSecond secret; GetSessionDurationSeconds plain). Only
--     isLocalPlayer and classFilename are NeverSecret, so in a fight Lua learns WHICH row is yours, never its numbers (EllesmereUI
--     shows them by handing the secret to a FontString, which this feed cannot: it has to read a value to send it). A client that
--     ever reads your row plain still sends its numbers. specIconID is always secret on Forever (1.60.1), so it is never read.
--   * The list's ORDER is the engine's rank and needs no amount read ("secret sessions use the API's existing rank order"), so
--     "you are 2nd of 5" is known in a fight from isLocalPlayer alone: the rows are counted, never read.
--   * OUT OF A FIGHT the whole list reads plain, but the declassification LAGS the regen event ("a post-combat snapshot banked only
--     the own row"). So the after-fight read is tried again (RETRY) while any row is still hidden, and once more when the Combat
--     restriction lifts (ADDON_RESTRICTION_STATE_CHANGED).
--   * type() says "table" for a secret table too, and indexing one throws: every walk runs inside one pcall.
-- Every game value is tested with WC.isPlain (type() first) before it is compared, rounded or stored; a secret row is counted
-- (`hid`) and left out, never sent. Nothing is ever concatenated with a game value.
--
-- WHAT IT SENDS: {"type":"dmeter","v":DV,"st":...}
--   st = "fight"  in a fight: `me` with your place (r, n; your numbers only where they read plain) and `dur`, at most once a TICK
--                 and only when it changed
--        "done"   out of a fight (the last one): `me`, `g` (damage), `h` (healing, when anyone healed), `dur`, `hid`
--        "none"   nothing in the meter yet (a fresh login, or the meter was reset)
--        "off"    the game has no meter here: `why` = "api" (no C_DamageMeter / its enums) or "unavailable"
--   me  = { d = DPS, t = damage total, hd = HPS, ht = healing total, r = your place in the damage list, n = sources in it }
--   g/h = at most MAX_ROWS rows, largest first, yours always among them:
--         { r = place in the list, n = name, c = classFilename, d = per second, t = total, me = true on yours,
--           s = share of the whole list in whole percent: only when nothing in that list is hidden }
--   hid = rows left out because they still read secret (the app shows no shares while any is)
-- THE THOR'S CPU: no OnUpdate. A TICK-second ticker runs only between PLAYER_REGEN_DISABLED and PLAYER_REGEN_ENABLED, reading two
-- sessions (damage, healing) and only your own row's fields. Out of a fight the meter's events wake ONE coalesced read (SOON).
-- A document goes out only when its JSON changed; the core heartbeat re-sends the last one inside its own flush (no push of its own).
-- READ-ONLY: no frame shown, no key bound, no setting of the game's written, no slash command.
--
-- WHY HERE, AT THE END OF AURAS.LUA: the project's rule (PARTY_BUILD.md: "no new add-on file and no .toc edit"; a file added to
-- a .toc list is, as far as we know, only read at a full client start, not at a /reload). Its own `do ... end` block, so it adds
-- no top-level local (this file has 43 of Lua's 200) and none of its names meets the buff list's; it shares only WC, CALL,
-- isPlain and RIDE from the top of this file.
do
    local DV = "d5"            -- bump on every change; the app logs it, so a stale build is visible
                               -- d5 (2026-11-28, onto 1.0.43): in a fight your own row's numbers read secret too (the Thor), so the
                               -- fight line carries your place (found by isLocalPlayer alone) and the fight's length (`dur`);
                               -- d4 (2026-11-27, onto 1.0.42): a client with no meter says 'off' at a fight's start and runs no
                               -- ticker; every event runs inside one pcall (nothing here can break the buff list's frames);
                               -- d3: a stale session (6 h or longer) is no fight at all ('none': the module hides; the Thor showed
                               -- "0  102  100%" of it); d2: a session over 6 h has no length (the Thor, 17:02: 4264597 s after a login)
    local TICK = 1.0           -- seconds between in-fight reads of your own row
    local MAX_ROWS = 10        -- rows per list after a fight: a party and its pets, a raid's top ten (and you)
    local RETRY = { 0.5, 1.5, 3.5, 7.5 }    -- after a fight's end: read again at these seconds while any row still reads secret
    local SOON = 1.0           -- out of a fight, the meter's events coalesce into one read this long after the first
    local NAME_MAX = 40

    -- ---------------------------------------------------------------- safe reads

    -- a plain, finite number, else nil (type() first: it is the one operation measured safe on a secret)
    local function num(v)
        if type(v) ~= "number" or not isPlain(v) then return nil end
        if v ~= v or v == math.huge or v == -math.huge then return nil end
        return v
    end
    local function whole(v) v = num(v); if v then return math.floor(v + 0.5) end end
    local function str(v)
        if type(v) ~= "string" or not isPlain(v) or v == "" then return nil end
        return v:sub(1, NAME_MAX)
    end
    -- the game hid it (present, not plain): such a row is counted, never read further
    local function hidden(v) return type(v) ~= "nil" and not isPlain(v) end

    -- the meter and its enums, or nil + why. Looked up on each call: a handful of table reads, all inside one pcall.
    local function meter()
        local ok, dm, cur, dmg, heal = pcall(function()
            local E = Enum
            return C_DamageMeter, E.DamageMeterSessionType.Current, E.DamageMeterType.DamageDone, E.DamageMeterType.HealingDone
        end)
        if not ok or type(dm) ~= "table" or type(dm.GetCombatSessionFromType) ~= "function"
           or type(cur) == "nil" or type(dmg) == "nil" then
            return nil, "api"
        end
        if type(dm.IsDamageMeterAvailable) == "function" then
            local okA, avail = CALL(dm.IsDamageMeterAvailable)
            if okA and isPlain(avail) and avail == false then return nil, "unavailable" end
        end
        return dm, cur, dmg, heal
    end

    -- One session's list, walked INSIDE the caller's pcall. ownOnly (in a fight): only your row's fields are read; every other row is
    -- counted (its place is the engine's rank) and never touched.
    local function walk(s, ownOnly)
        local out = { n = 0, rows = {}, hid = 0, sum = 0 }
        local srcs = s.combatSources
        if type(srcs) ~= "table" then return out end
        local n = #srcs
        out.n = n
        for i = 1, n do
            local src = srcs[i]
            if type(src) == "table" then
                local own = src.isLocalPlayer
                own = isPlain(own) and own == true
                if own then out.mine = i end        -- d5: your place, known even while your row's numbers read secret
                if own or not ownOnly then
                    local name, t = src.name, src.totalAmount
                    if hidden(name) or hidden(t) then
                        out.hid = out.hid + 1
                    else
                        local row = { r = i, n = str(name), c = str(src.classFilename), t = whole(t), d = whole(src.amountPerSecond) }
                        if own then row.me = true end
                        out.rows[#out.rows + 1] = row
                        out.sum = out.sum + (row.t or 0)        -- plain totals only: the share's whole
                    end
                end
            end
        end
        return out
    end

    -- kind's Current session read and walked; nil when the game gave no session. A walk that threw (the whole list still secret
    -- right after a fight) is ONE hidden row, so the after-fight read tries again.
    local function read(dm, cur, kind, ownOnly)
        if type(kind) == "nil" then return nil end
        local ok, s = CALL(dm.GetCombatSessionFromType, cur, kind)
        if not ok or type(s) ~= "table" then return nil end
        local okW, r = pcall(walk, s, ownOnly)
        if not okW then return { n = 0, rows = {}, hid = 1 } end
        return r
    end

    local MAX_FIGHT_S = 6 * 3600
    -- the game's own length of the session (nil when it does not say)
    local function rawDuration(dm, cur)
        if type(dm.GetSessionDurationSeconds) ~= "function" then return nil end
        local ok, d = CALL(dm.GetSessionDurationSeconds, cur)
        return ok and num(d) or nil
    end
    local function duration(dm, cur)
        local d = rawDuration(dm, cur)
        -- d2 (the first Thor run, 2026-11-08 17:02): after a login the game's "current" session said 4264597 s (49 days) - its
        -- start is not this fight's; a fight is never 6 hours, so such a length is no length (the app draws no clock)
        if d and d > 0 and d < MAX_FIGHT_S then return math.floor(d + 0.5) end
    end

    -- your own numbers from the two lists, or nil when you are in neither; d5: your place in the damage list even while your row's
    -- numbers read secret (a fight on the Thor), so the fight line can say "2nd of 5"
    local function mine(d, h)
        local me, any = {}, false
        if d then
            me.n = d.n
            if d.mine then me.r = d.mine; any = true end
            for _, r in ipairs(d.rows) do
                if r.me then me.d, me.t, me.r = r.d, r.t, r.r; any = true; break end
            end
        end
        if h then
            for _, r in ipairs(h.rows) do
                if r.me and (r.t or 0) > 0 then me.hd, me.ht = r.d, r.t; any = true; break end
            end
        end
        if any then return me end
    end

    -- a list for the app: rows with an amount (yours always), the first MAX_ROWS, yours in the last place when it ranks below them.
    -- Each row's SHARE (s, a whole percent) of the WHOLE list, worked out here because only this side sees every row (the app gets the
    -- first MAX_ROWS); and only when nothing in that list is hidden, so a share is never of a partial whole.
    local function rowsOf(res)
        local rows = {}
        if not res then return rows end
        local all = (res.hid == 0 and res.sum > 0) and res.sum or nil
        for _, r in ipairs(res.rows) do
            if r.me or (r.t or 0) > 0 then
                if all then r.s = math.floor((r.t or 0) * 100 / all + 0.5) end
                rows[#rows + 1] = r
            end
        end
        if #rows <= MAX_ROWS then return rows end
        local out = {}
        for k = 1, MAX_ROWS do out[k] = rows[k] end
        for k = MAX_ROWS + 1, #rows do
            if rows[k].me then out[MAX_ROWS] = rows[k]; break end
        end
        return out
    end

    -- ---------------------------------------------------------------- the document

    local lastJson = nil

    -- sent (and pushed) only when it differs from the last one sent
    local function dmEmit(doc)
        doc.type, doc.v = "dmeter", DV
        local json = WC.encode(doc)
        if json == lastJson then return false end
        lastJson = json
        WC.send(json)
        if type(WC.push) == "function" then WC.push() end
        return true
    end

    local fighting = false
    local ticker = nil
    local gen = 0                  -- the fight's number: a retry scheduled for an earlier one does nothing
    local soonQueued = false

    -- IN A FIGHT: your own row (damage and healing), the others only counted
    local function fightTick()
        if not fighting then return end
        local dm, cur, dmg, heal = meter()
        if not dm then return dmEmit({ st = "off", why = cur }) end
        local d = read(dm, cur, dmg, true)
        local h = read(dm, cur, heal, true)
        return dmEmit({ st = "fight", me = mine(d, h), dur = duration(dm, cur) })
    end

    -- OUT OF A FIGHT: the whole list. [try] = which RETRY this is (nil = no retries: a coalesced event read)
    local function settle(try)
        if fighting then return end
        local dm, cur, dmg, heal = meter()
        if not dm then return dmEmit({ st = "off", why = cur }) end
        local d = read(dm, cur, dmg, false)
        local h = read(dm, cur, heal, false)
        local hid = (d and d.hid or 0) + (h and h.hid or 0)
        local g, hl = rowsOf(d), rowsOf(h)
        -- the healing list only when someone healed (a solo warrior's is empty)
        local healed = false
        for _, r in ipairs(hl) do if (r.t or 0) > 0 then healed = true; break end end
        -- d3: a session the game says is 6 h or longer is not a fight of this play (the Thor after a login: 49 days, an old
        -- fight's 102 damage at 0 a second): nothing to show until a real fight rolls the session over
        local raw = rawDuration(dm, cur)
        if (#g == 0 and not healed and hid == 0) or (raw and raw >= MAX_FIGHT_S) then
            dmEmit({ st = "none" })
        else
            dmEmit({ st = "done", me = mine(d, h), g = g[1] and g or nil, h = healed and hl or nil, dur = duration(dm, cur),
                   hid = hid > 0 and hid or nil })
        end
        -- the declassification lags the regen: while anything still reads secret, look again (a bounded few times)
        if hid > 0 and try and try < #RETRY then
            local mineGen = gen
            C_Timer.After(RETRY[try + 1] - (RETRY[try] or 0), function()
                if mineGen == gen and not fighting then pcall(settle, try + 1) end
            end)
        end
    end

    local function startFight()
        gen = gen + 1
        fighting = true
        -- d4: a client with no meter says so at once and keeps no ticker for the fight
        local dm, why = meter()
        if not dm then return dmEmit({ st = "off", why = why }) end
        -- no read on the edge itself: "Current" may not have rolled to the new fight yet (EllesmereUI's note on its timer), and the last
        -- fight's numbers must not show as this one's. The app switches to the fight line at once; the ticker fills it a TICK later.
        dmEmit({ st = "fight" })
        if not ticker then ticker = C_Timer.NewTicker(TICK, function() pcall(fightTick) end) end
    end

    local function endFight()
        fighting = false
        if ticker then pcall(ticker.Cancel, ticker); ticker = nil end
        gen = gen + 1
        pcall(settle, 0)
    end

    -- the meter's data changed out of a fight (you died and the group fights on, a reset, a late session): one read SOON after the first
    local function dmSoon()
        if fighting or soonQueued then return end
        soonQueued = true
        C_Timer.After(SOON, function()
            soonQueued = false
            if not fighting then pcall(settle, nil) end
        end)
    end

    local function inCombat()
        local ok, c = CALL(InCombatLockdown)
        return ok and isPlain(c) and c == true
    end

    -- the Combat restriction's own type, when the client names it (else every lift counts: a read out of a fight is cheap)
    local function combatLift(rType)
        local ok, want = pcall(function() return Enum.AddOnRestrictionType.Combat end)
        if not ok or type(want) == "nil" then return true end
        return isPlain(rType) and rType == want
    end

    local function onEvent(e, a1)
        if e == "PLAYER_REGEN_DISABLED" then
            if not fighting then startFight() end
        elseif e == "PLAYER_REGEN_ENABLED" then
            if fighting then endFight() else pcall(settle, 0) end
        elseif e == "PLAYER_ENTERING_WORLD" then
            -- a /reload or a zone-in in the middle of a fight: PLAYER_REGEN_DISABLED does not fire again
            if inCombat() then
                if not fighting then startFight() end
            elseif fighting then
                endFight()
            else
                pcall(settle, nil)
            end
        elseif e == "ADDON_RESTRICTION_STATE_CHANGED" then
            -- the exact moment the list reads plain again (fired after the restriction lifts)
            if not fighting and not inCombat() and combatLift(a1) then pcall(settle, nil) end
        else
            dmSoon()             -- DAMAGE_METER_*: ignored in a fight (the ticker reads), one coalesced read out of it
        end
    end
    local dmFrame = CreateFrame("Frame")
    dmFrame:SetScript("OnEvent", function(_, e, a1) pcall(onEvent, e, a1) end)

    -- RegisterEvent RETURNS a boolean on this client: an event this build does not have is reported, not guessed (as Core does)
    local WANT = { "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED", "DAMAGE_METER_COMBAT_SESSION_UPDATED",
                   "DAMAGE_METER_CURRENT_SESSION_UPDATED", "DAMAGE_METER_RESET", "ADDON_RESTRICTION_STATE_CHANGED" }
    local missing = {}
    for _, e in ipairs(WANT) do
        local ok, registered = pcall(function() return dmFrame:RegisterEvent(e) end)
        if not ok or registered == false then missing[#missing + 1] = e end
    end
    if #missing > 0 then
        pcall(function() WC.send(WC.encode({ type = "cap", dmeter = DV, missingEvents = missing })) end)
    end

    -- RIDE THE CORE HEARTBEAT (as the buff list above does): the last document again inside the snapshot's own flush, so the app gets it
    -- back after the log rotates. Nothing is read for it.
    if type(WC.snapshot) == "function" and type(hooksecurefunc) == "function" then
        pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "dmeter", function(reason)
            if RIDE[reason] and lastJson then pcall(WC.send, lastJson) end
        end)
    end
end

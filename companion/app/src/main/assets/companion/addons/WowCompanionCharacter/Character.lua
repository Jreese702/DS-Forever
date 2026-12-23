-- WowCompanionCharacter / Character.lua
-- The CHARACTER room's feed: what the game's Character window (CharacterFrame, the camelot build)
-- shows, as data. Six tabs in the game: Character (paper doll + stats), Reputation, Skills, PvP,
-- Currency, Statistics. The paper doll's worn gear is Bags' (`bags.equipped`) and the PvP tab is the
-- PVP session's (`addon/WowCompanionPvp/`), so neither is read here.
--
-- READ-ONLY. Nothing in this file changes the game: no fold / unfold, no selection, no check box, no
-- secure frame, no slash command, no pad row. It reads, and it hooks the Character window's show / hide
-- and tab switch to tell the app which tab the game has open. The one exception is the controller (below):
-- while the game's window is open the room borrows the controller through interact's shared capture; B gives
-- it back. No game window is ever opened or closed from this file. (The game's buttons come in a second
-- step, after the user has signed off the look: user ruling 2026-09-28.)
--
-- WHAT IT SENDS: {"type":"character","v":CV,"c":{<parts>}}. The parts are
--   who   name, rank title, level, class, spec, race, faction, the game's level line
--   st    the stats pane, in the game's own sections, order and TEXT
--   pet   the pet's stats (false when there is no pet UI)
--   petinfo  the pet page's left pane: name, family, level line, pet XP, loyalty; hunters: happiness, diet (or false)
--   sets  the gear sets (Equipment Manager)
--   rep   the reputation list;  sk the skills list;  cur the currency list;  sx the statistics tree
--   win   the game's Character window: open, which tab, which side pane
--   tabs  the fileDataIDs of the side tabs' icons (constant; for the room's art)
--   xp    the XP bar: shown or not (the game's rule), current / max, rested, rest state
--   watch the reputation bar: the faction shown as the experience bar, or false
--   str   the game's own words for the room's fixed labels (constant)
-- Only the parts that changed go out (each part is deduped on its encoded form), so a kill that moves
-- a statistic does not re-send the reputations. The core's heartbeat carries every part (`full`).
--
-- THE STATS ARE THE GAME'S OWN TEXT. For each row the game's own PAPERDOLL_STATINFO[..].updateFunc is
-- run against a private stand-in frame (a plain table), exactly as the game's stats pane runs it
-- against its row frame. So the labels, numbers, percentages, damage ranges, red / green and the
-- explanation lines (tooltip2) are 1:1 with the top screen, and a patch that changes a formula
-- changes it here too. Read in the source (2026-09-28): those functions write only into the frame
-- they are given; nothing of the game's is written. A row whose function throws goes out as the THREW
-- sentinel, never as a broken document.
--
-- SECRECY: every value goes through the safety kernel (S / CALL / isPlain) before it is used, so a
-- value the game makes secret (the binary has `ShouldUnitStatsBeSecret`: stats MAY go secret in combat;
-- not measured) becomes the SECRET sentinel on the wire, and nothing else is lost.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local CALL, isPlain = WC.CALL, WC.isPlain
local format = string.format

-- BARS ONLY (2026-09-29; the user on the Thor, 16:35: "the XP bar is not tracking XP like it should"): while the
-- Character room is in no installed build, this addon sends ONLY what the bottom bar draws: the XP bar (`xp`) and the
-- watched faction (`watch`). No stats, no lists, no hook on the game's Character window, no controller: plain reads
-- of UnitXP / UnitXPMax / GetXPExhaustion / GetRestState and C_Reputation.GetWatchedFactionData, on their own events
-- and the core's heartbeat. Set to false when the Character room itself goes to the device.
local BARS_ONLY = false

local CV = BARS_ONLY and "c22b" or "c22"     -- bump on every change; c22 (the character picture's first step; the owner, 2026-12-22: "Yes, build it"): who carries raceId, sex, helm and cloak (FIG), and one log line a login says which calls answered; c21 (char-popout; THE USER, 2026-11-16, picked "Allow it in fights": the hand swap works in combat; if the game refuses, the pop-out says so): wswap's swap of the TWO HANDS runs in a fight too (Bags bags-swap2: weapon Unequip's watched route; a block = ack why combat, another refusal = refused), rings / trinkets stay out of a fight; c20 (char-popout; the user, 2026-11-16: "on weapons that are both 1 hand or can actually be swapped to the offhand or vice versa then that option should be listed in the pop out options."): one more key on the eqset cells (no new pad row), wswap = the ARM of a swap between two worn slots: the app's next two bmvq columns name the slot the piece comes FROM, then the slot it goes TO (Bags.lua's WC._bagsUnequipArm("swap") -> WC.bagsSwapWorn, out of a fight only), its answer the ack `swap` (swapAck); c19 (the equip slide-out; the user, 2026-11-16: "The Y text menu stays for enchant and bind (use-effect items)."): the Y menu's Bind to a Button for a worn piece with a use effect opens the Spellbook's Bind box for it HOSTED by this room (Book b59 WC.spellsBindItem, as the Bags room hosts one): three more keys on the eqset cells (no new pad row): wbind = the arm (the next bmvq column slot - 1 names the slot, Bags' WC._bagsUnequipArm("bind") -> bindWorn), boxa / boxb = a finger's A / B in the box; while the box is up every press is the box's (B too, taken off the game's window: eqs box = true) and its end hands the room back; c18 (the user on build 1462: "pressing B in the more menu closes the character page and leaves the menu open."): the eqs part says what B does while the More menu / its lists / the save question are up (gask = the game's own question holds B; bgo = the capture refused to take B off the game's window, in a fight) so the app goes Home on B only when B really leaves; a refused B pass is tried again on the 0.25 s tick; c17 (char-more2, review of c16; the user: "we should have options there like unequip, replace and enchant"): the game's question keeps A / B until it is gone (a pass the capture refused in a fight is tried again; the menu's own B pass never overrides it); c16 (char-more, the user: "we should have options there like unequip, replace and enchant"): the More menu's lists hold B (moresub: B one step back to the menu) and the game's own questions over the room (bind it to you? Replace enchant?) get A / B; c15 (uneq2, the user: "Never let a stale bag pick equip anything"): moreon also voids a Bags drag pick; c14 (uneq1): the Unequip route's cells (see THE GEAR SETS' BUTTONS); c13: the stat pane's Blizzard code runs only while the game's stat values are plain (the user on 1.0.18-test11: errors "basically after I loot"; the taint log: PaperDollFrame's updateFuncs hit secret values as ours), else the last stats are sent again; the app shows it, so a stale build is visible

-- ---------------------------------------------------------------- safe reads

-- Counted per document, so a shift in the secrecy map under a patch shows up on the wire (`sec`).
local tally = { secret = 0, threw = 0 }

-- A value that came back from the game (inside a table, or as a later return): plain, or a sentinel.
local function P(v)
    if type(v) == "nil" then return nil end
    if not isPlain(v) then tally.secret = tally.secret + 1; return WC.SECRET end
    return v
end
local function PN(v) v = P(v); if type(v) == "number" then return v end end
local function PS(v) v = P(v); if type(v) == "string" and v ~= WC.SECRET then return v end end
local function PB(v) v = P(v); if type(v) == "boolean" then return v end end

-- One call, its first value, made safe.
local function one(fn, ...)
    local ok, v = CALL(fn, ...)
    if not ok then tally.threw = tally.threw + 1; return nil end
    return P(v)
end

-- The game's markup off a text: colours (both forms), textures, atlases; |n becomes a new line.
local function strip(s)
    s = s:gsub("|c%x%x%x%x%x%x%x%x", "")
    s = s:gsub("|cn[^:]*:", "")
    s = s:gsub("|r", "")
    s = s:gsub("|T.-|t", "")
    s = s:gsub("|A.-|a", "")
    s = s:gsub("|n", "\n")
    return s
end

-- 1 = shown green by the game, 2 = red, 0 = plain. From the first colour code in a text.
local function colourOf(s)
    local r, g = s:match("|c%x%x(%x%x)(%x%x)%x%x")
    if not r then return 0 end
    r, g = tonumber(r, 16), tonumber(g, 16)
    if r >= 0xc0 and g < 0x80 then return 2 end
    if g >= 0xc0 and r < 0x80 then return 1 end
    return 0
end

-- A game text for the wire: markup stripped; a sentinel stays a sentinel; nil stays nil.
local function text(v)
    v = P(v)
    if type(v) == "number" then return tostring(v) end
    if type(v) ~= "string" or v == WC.SECRET then return v end
    return strip(v)
end

-- format() with the game's strings, which a patch can remove: nil instead of an error.
local function fmt(pattern, ...)
    if type(pattern) ~= "string" then return nil end
    local ok, s = pcall(format, pattern, ...)
    if ok then return s end
end

local function big(n)
    if type(n) ~= "number" then return nil end
    if type(BreakUpLargeNumbers) == "function" then
        local ok, s = pcall(BreakUpLargeNumbers, n)
        if ok and isPlain(s) then return s end
    end
    return tostring(n)
end

local function inCombat()
    local v = one(UnitAffectingCombat, "player")
    return v == true
end

-- ---------------------------------------------------------------- who

-- c22 THE FIGURE'S FACTS for the app's character picture: race and sex as the game's numbers (sex 2 = male, 3 = female), helm / cloak shown.
-- Never read in a fight: the values from before it stay, and a fight met before the first read owes one (PLAYER_REGEN_ENABLED).
-- What the game hides or does not answer is left out. `how` = each call's answer in a word, for the login's log line.
local FIG = { v = {}, how = {}, owed = false, said = false }
function FIG.read(key, want, fn, nth, ...)
    local how, v = "missing", nil
    if type(fn) == "function" then
        local ok, x = CALL(function(...) return (select(nth, fn(...))) end, ...)
        if not ok then how = "threw"
        elseif type(x) == "nil" then how = "none"
        elseif not isPlain(x) then how = "secret"
        elseif type(x) ~= want then how = "odd"
        else how, v = "ok", x end
    end
    FIG.v[key], FIG.how[key] = v, how
end
function FIG.fight()
    local ok, v = pcall(InCombatLockdown)
    return ok and v == true
end
function FIG.put(w)
    if FIG.fight() then FIG.owed = true
    else
        FIG.owed = false
        FIG.read("raceId", "number", UnitRace, 3, "player")
        FIG.read("sex", "number", UnitSex, 1, "player")
        FIG.read("helm", "boolean", ShowingHelm, 1)
        FIG.read("cloak", "boolean", ShowingCloak, 1)
    end
    for k, v in pairs(FIG.v) do w[k] = v end
end
-- once a login, with the first heartbeat out of a fight (the worn pieces' data is there by then): which calls answered. No names.
function FIG.say()
    if FIG.said or FIG.fight() or not FIG.how.raceId then return end
    FIG.said = true
    local look = type(WC._bagsLookSay) == "function" and WC._bagsLookSay() or nil
    WC.send(WC.encode({ type = "cap", probe = "figure", v = CV, how = FIG.how, look = look }))
end

local function collectWho()
    local w = {}
    w.name = PS(one(UnitName, "player"))
    w.title = PS(text(one(UnitPVPName, "player")))          -- e.g. "Sergeant Ada Wren", as the title bar
    w.lvl = PN(one(UnitLevel, "player"))
    local el = PN(one(UnitEffectiveLevel, "player"))
    if el and w.lvl and el ~= w.lvl then w.elvl = el end
    local ok, cls, file, classID = CALL(UnitClass, "player")
    if ok then w.cls, w.clsFile, w.classID = PS(cls), PS(file), PN(classID) end
    local sex = PN(one(UnitSex, "player"))
    local spec = PN(one(function() return C_SpecializationInfo.GetSpecialization() end))
    if spec and w.classID then
        local on = PB(one(function() return C_SpecializationInfo.IsSpecSelectionEnabled(w.classID) end))
        if on then
            local ok2, _, name = CALL(function()
                return C_SpecializationInfo.GetSpecializationInfo(spec, false, false, nil, sex)
            end)
            if ok2 then w.spec = PS(name) end
            if w.spec == "" then w.spec = nil end
        end
    end
    w.race = PS(one(UnitRace, "player"))
    w.faction = PS(one(UnitFactionGroup, "player"))
    -- The game's level line (PaperDollFrame_SetLevel), with its class colour stripped: the app
    -- colours the class part itself from clsFile.
    if w.lvl and w.cls then
        local lvlText = w.lvl
        if w.elvl then lvlText = fmt(_G.EFFECTIVE_LEVEL_FORMAT, w.elvl, w.lvl) or w.lvl end
        local line
        if w.spec then line = fmt(_G.PLAYER_LEVEL, lvlText, "ffffffff", w.spec, w.cls)
        else line = fmt(_G.PLAYER_LEVEL_NO_SPEC, lvlText, "ffffffff", w.cls) end
        if line then w.line = strip(line) end
    end
    FIG.put(w)
    return w
end

-- ---------------------------------------------------------------- stats (the game's own functions)

local function fontString()
    local fs = {}
    function fs:SetText(s) self.text = s end
    function fs:GetText() return self.text end
    function fs:SetFormattedText(f, ...) self.text = fmt(f, ...) end
    function fs:SetTextColor() end
    function fs:Show() end
    function fs:Hide() end
    function fs:SetShown() end
    return fs
end
local NOOP = function() end
local DUMMY = setmetatable({}, { __index = function() return NOOP end })

-- The private stand-in for one of the stats pane's row frames.
local function standIn()
    local fr = { Label = fontString(), Value = fontString(), shown = true }
    function fr:Show() self.shown = true end
    function fr:Hide() self.shown = false end
    function fr:SetShown(v) self.shown = v and true or false end
    function fr:IsShown() return self.shown end
    function fr:GetParent() return DUMMY end
    function fr:SetScript() end
    function fr:GetScript() end
    return fr
end

-- The explanation lines the game shows when the pointer rests on a row (tooltip, tooltip2, tooltip3).
local function tipOf(fr)
    local t = {}
    for _, k in ipairs({ "tooltip", "tooltip2", "tooltip3" }) do
        local v = text(fr[k])
        if type(v) == "string" and v ~= WC.SECRET and v ~= "" then t[#t + 1] = v end
    end
    if #t > 0 then return t end
end

local function row(key, fr)
    local r = { k = key }
    local l = text(fr.Label.text)
    if l then r.l = l end
    local raw = P(fr.Value.text)
    if type(raw) == "string" and raw ~= WC.SECRET then
        local c = colourOf(raw)
        if c ~= 0 then r.c = c end
        r.v = strip(raw)
    elseif type(raw) == "number" then
        r.v = tostring(raw)
    else
        r.v = raw or WC.ABSENT
    end
    r.t = tipOf(fr)
    return r
end

-- The game drops a row whose number equals its hideAt (0). A secret number cannot be compared: keep it.
local function hides(num, hideAt)
    if hideAt == nil or type(num) == "nil" or not isPlain(num) then return false end
    return num == hideAt
end

-- characterframe.lua's RESISTANCE_STAT_ENTRIES (a local there), in its order.
local RESIST = {
    { "DAMAGE_SCHOOL7", "Arcane", "arcane" }, { "DAMAGE_SCHOOL3", "Fire", "fire" },
    { "DAMAGE_SCHOOL5", "Frost", "frost" }, { "DAMAGE_SCHOOL4", "Nature", "nature" },
    { "DAMAGE_SCHOOL6", "Shadow", "shadow" },
}

-- c13 (the game's taint log on 1.0.18-test11, 2026-11-08; the user: the errors start "basically after I loot"): the stat pane's rows
-- are Blizzard's own PAPERDOLL_STATINFO updateFuncs, run here as OUR code. Around a fight (and the loot right after it) this client
-- makes the values they read SECRET, and each of their arithmetic / compares on one is a blocked action blamed on this add-on: an
-- error pop-up per row. So they run only while the game says the values they read are plain; else the last stats go again, and a
-- re-check follows a little later (the inventory / stat events also ask again).
local lastStats = {}
local function statsHidden(unit)
    local okc, fight = pcall(InCombatLockdown)
    if okc and fight == true then return true end
    if type(issecretvalue) ~= "function" then return false end
    local probes = {
        function() return UnitStat(unit, 1) end, function() return UnitStat(unit, 3) end, function() return UnitArmor(unit) end,
        function() return UnitHealthMax(unit) end, function() return UnitAttackPower(unit) end,
        function() return UnitLevel(unit) end,
    }
    for _, fn in ipairs(probes) do
        local ok, v = pcall(fn)
        if ok and v ~= nil then
            local okq, q = pcall(issecretvalue, v)
            if not okq or q ~= false then return true end
        end
    end
    return false
end
-- the movement speed row reads GetUnitSpeed, which may stay secret (never run its updateFunc then: the row is left out)
local function speedHidden(unit)
    if type(issecretvalue) ~= "function" then return false end
    local ok, v = pcall(GetUnitSpeed, unit)
    if not ok or v == nil then return false end
    local okq, q = pcall(issecretvalue, v)
    return not okq or q ~= false
end
local statsRetry = false
local function statsLater(fn)
    if statsRetry or type(C_Timer) ~= "table" then return end
    statsRetry = true
    C_Timer.After(3, function() statsRetry = false; pcall(fn) end)
end

-- CharacterStatsPaneScrollBoxMixin:UpdateStats, as data.
local collectStatsNow
local function collectStats(unit)
    if statsHidden(unit) then
        statsLater(function() if type(WC.characterStatsAgain) == "function" then WC.characterStatsAgain() end end)
        return lastStats[unit] or false
    end
    local r = collectStatsNow(unit)
    if r then lastStats[unit] = r end
    return r
end
collectStatsNow = function(unit)
    local cats, info = _G.PAPERDOLL_STATCATEGORIES, _G.PAPERDOLL_STATINFO
    if type(cats) ~= "table" or type(info) ~= "table" then return false end
    local out = {}
    for _, cat in ipairs(cats) do
        if not cat.unit or cat.unit == unit then
            local pick = {}
            for _, st in ipairs(cat.stats or {}) do
                -- `primary` / `roles` need the game's spec logic; camelot's table uses neither (read
                -- 2026-09-28). Leave such a row out rather than guess.
                local show = not st.primary and not st.roles
                if show and st.unit and st.unit ~= unit then show = false end
                if show and st.showFunc then
                    local ok, r = pcall(st.showFunc)
                    show = ok and isPlain(r) and r and true or false
                end
                local entry = info[st.stat]
                if show and st.stat == "MOVESPEED" and speedHidden(unit) then show = false end      -- c13
                if show and type(entry) == "table" and type(entry.updateFunc) == "function" then
                    pick[#pick + 1] = st
                end
            end
            if #pick > 0 then
                local sec = { h = text(cat.categoryName) or "", r = {} }
                for _, st in ipairs(pick) do
                    local fr = standIn()
                    local ok, num = pcall(info[st.stat].updateFunc, fr, unit, st.id)
                    if not ok then
                        tally.threw = tally.threw + 1
                        sec.r[#sec.r + 1] = { k = st.stat, v = WC.THREW }
                    elseif fr.shown ~= false and not hides(num, st.hideAt) then
                        sec.r[#sec.r + 1] = row(st.stat, fr)
                    end
                end
                out[#out + 1] = sec
            end
        end
    end
    -- Resistances: characterframe.lua adds them after the table, for the player and the pet.
    local dc = type(Enum) == "table" and Enum.Damageclass
    local sec = { h = text(_G.STAT_CATEGORY_RESISTANCE) or "Resistance", r = {} }
    for _, e in ipairs(RESIST) do
        local cls = type(dc) == "table" and dc[e[2]]
        if cls then
            local name = PS(_G[e[1]]) or e[2]
            local r = { k = e[3], l = fmt(_G.STAT_FORMAT, name) or name }
            local ok, _, eff = CALL(UnitResistance, unit, cls)
            eff = P(eff)
            if not ok then
                tally.threw = tally.threw + 1
                r.v = WC.THREW
            elseif type(eff) == "number" then
                r.v = big(eff)
                if type(_G.PaperDollFrame_SetResistanceTooltips) == "function" then
                    local tip = {}
                    if pcall(_G.PaperDollFrame_SetResistanceTooltips, tip, name, eff, unit, cls) then r.t = tipOf(tip) end
                end
            else
                r.v = eff or WC.ABSENT
            end
            sec.r[#sec.r + 1] = r
        end
    end
    if #sec.r > 0 then out[#out + 1] = sec end
    return out
end

local function collectPet()
    local has = PB(one(HasPetUI))
    if not has then return false end
    return collectStats("pet")
end

-- THE PET PAGE (user ruling ~22:15: "the pet page for hunters should be under the charactor tab"). In this client it is
-- the Character tab's third small tab: the left pane swaps the doll for the pet (paperdollframe.lua PaperDollFrame_ShowSidebar,
-- PaperDollFrame_SetPetLevel; blizzard_framexml pethappiness.lua), the right pane shows the pet's stats (part `pet`).
-- Read-only: the page has no button in the game. Happiness, loyalty and diet are the hunter's (HasPetUI's second return);
-- a warlock's demon has level, family and stats only. The texts are the game's own words.
local function collectPetInfo()
    local ok, has, hunter = CALL(HasPetUI)
    if not ok or PB(has) ~= true then return false end
    local p = { hunter = PB(hunter) or nil }
    p.name = PS(one(UnitName, "pet"))
    p.family = PS(one(UnitCreatureFamily, "pet"))
    p.lvl = PN(one(UnitLevel, "pet"))
    if p.lvl then p.line = fmt(_G.UNIT_TYPE_LEVEL_TEMPLATE, p.lvl, p.family or "") end
    p.icon = PN(one(GetPetIcon))                        -- the pet's icon (fileDataID): the room cannot draw its 3D model
    local okx, xp, need = CALL(GetPetExperience)
    xp, need = PN(xp), PN(need)
    if okx and need and need > 0 and xp then
        p.xp, p.xpMax = xp, need
        p.xpText = format("XP %s/%s", xp, need)       -- PetExpColoredProgressBarMixin:OnUpdate, the game's literal
    end
    p.loyalty = PS(text(one(function() return C_PetInfo.GetPetLoyalty() end)))
    -- PET TALENTS (user 23:00: "There is also pet talent trees ... in wow forever"). This client's UI source shows no pet talent
    -- window and no door to one (AGENT_LOG), but the API has both reads: the device says what the game really keeps.
    local tree = PS(one(function() return C_PetInfo.GetPetTalentTree() end))
    if tree and tree ~= "" then p.tree = tree end
    local okt, total, used = CALL(function() return C_PetInfo.GetPetTrainingPoints() end)
    total, used = PN(total), PN(used)
    if okt and total then p.tp, p.tpUsed = total, used end
    if p.hunter then
        local okh, happy, dmg, rate = CALL(function() return C_PetInfo.GetPetHappiness() end)
        happy, dmg, rate = PN(happy), PN(dmg), PN(rate)
        if okh and happy then
            p.happy = happy                             -- 1 unhappy, 2 content, 3 happy (the game's atlas by it)
            p.happyText = PS(_G["PET_HAPPINESS" .. happy])
            if dmg then p.dmgText = fmt(_G.PET_DAMAGE_PERCENTAGE, dmg) end
            if rate and rate < 0 then p.loyaltyNote = PS(_G.LOSING_LOYALTY)
            elseif rate and rate > 0 then p.loyaltyNote = PS(_G.GAINING_LOYALTY) end
        end
        local okd, diet = CALL(function() return C_PetInfo.GetPetFoodTypes() end)
        if okd and type(diet) == "table" then
            local foods = {}
            for _, d in ipairs(diet) do local v = PS(d); if v then foods[#foods + 1] = v end end
            local list = #foods > 0 and table.concat(foods, PS(_G.PET_FOOD_DELIMIT) or ", ") or (PS(_G.NONE) or "")
            p.diet = fmt(_G.PET_DIET_TEMPLATE, list)
        end
    end
    for _, k in ipairs({ "line", "dmgText", "diet" }) do if p[k] then p[k] = strip(p[k]) end end
    return p
end

-- ---------------------------------------------------------------- gear sets

-- THE GEAR SETS' CELLS (f-equipment-manager) live on Auras.lua's own SECURE row "auracancel", in its cells EQ_FIRST.. (cells 0..2 are
-- the buff cancel and the game window's open / close), NOT on a row of their own: the pad has 54 rows and every one counts (1.0.8:
-- the dialogs' row, asked for last, got none). Those cells carry no secure action, so a tap only runs Auras' onClick, which hands it
-- here (WC.character.onSetCell). Each key keeps its cell as a plain row's would (pad.slotFor's "eqset" namespace, its quarantine).
local EQ_ROW, EQ_FIRST, EQ_CELLS = "auracancel", 3, 40
local function eqCell(key)
    if not (WC.pad and type(WC.pad.slotFor) == "function") then return nil end
    local s = WC.pad.slotFor("eqset", key)
    if type(s) == "number" and EQ_FIRST + s < EQ_CELLS then return EQ_FIRST + s end
end

local function collectSets()
    local ok, ids = CALL(function() return C_EquipmentSet.GetEquipmentSetIDs() end)
    if not ok or type(ids) ~= "table" then return false end
    local out = {}
    for _, id in ipairs(ids) do
        id = PN(id)
        if id then
            -- name, iconFileID, setID, isEquipped, numItems, numEquipped, numInInventory, numLost
            local ok2, name, icon, _, eq, _, _, _, lost = CALL(function() return C_EquipmentSet.GetEquipmentSetInfo(id) end)
            if ok2 then
                local row = { id = id, n = PS(name), icon = PN(icon), eq = PB(eq) or false, lost = PN(lost) }
                -- the set's two cells on the `eqset` row (f-equipment-manager): Equip and Save
                if WC.pad and type(WC.pad.slotFor) == "function" then
                    row.ce = eqCell("equip:" .. id)
                    row.cs = eqCell("save:" .. id)
                end
                out[#out + 1] = row
            end
        end
    end
    -- a deleted set's cells go back to the row (after the pad's quarantine, so a stale tap can never reach another set)
    if WC.pad and type(WC.pad.retain) == "function" then
        local keep = { yes = true, no = true, uneq = true, moreon = true, moreoff = true, moresub = true,
                       wbind = true, boxa = true, boxb = true, wswap = true }   -- c19: the Bind box's arm and its finger's A / B; c20: the swap's arm
        for _, r in ipairs(out) do keep["equip:" .. r.id] = true; keep["save:" .. r.id] = true end
        pcall(WC.pad.retain, "eqset", keep)
    end
    return out
end

-- ---------------------------------------------------------------- reputation

local MAX_REACTION = 8
local REPKEYS = {
    "name", "factionID", "isHeader", "isChild", "isCollapsed", "isHeaderWithRep", "reaction",
    "currentReactionThreshold", "nextReactionThreshold", "currentStanding", "hasBonusRepGain",
    "atWarWith", "canToggleAtWar", "canSetInactive", "isWatched", "description",
}

local function progress(cur, max)
    local s = fmt(_G.REPUTATION_PROGRESS_FORMAT, big(cur), big(max))
    return s and strip(s)
end

local function standing(reaction, sex)
    if type(GetText) ~= "function" or type(reaction) ~= "number" then return nil end
    local ok, s = pcall(GetText, "FACTION_STANDING_LABEL" .. reaction, sex)
    if ok then return PS(s) end
end

-- reputationframe.lua's three bar initialisers: friendship first, then renown, then standard.
-- `col` = FACTION_BAR_COLORS index (1..8), or "blue" for renown. Values are already normalised to 0..max.
local function repBar(f, sex)
    local id = PN(f.factionID)
    if id then
        local okf, fr = CALL(function() return C_GossipInfo.GetFriendshipReputation(id) end)
        if okf and type(fr) == "table" and (PN(fr.friendshipFactionID) or 0) > 0 then
            local lo, st, nt = PN(fr.reactionThreshold) or 0, PN(fr.standing) or 0, PN(fr.nextThreshold)
            local b = { kind = "friend", st = PS(text(fr.reaction)), col = 5, cur = 1, max = 1 }
            if nt then b.cur, b.max = st - lo, nt - lo; b.p = progress(b.cur, b.max) end
            return b
        end
        if PB(one(function() return C_Reputation.IsMajorFaction(id) end)) then
            local okm, m = CALL(function() return C_MajorFactions.GetMajorFactionData(id) end)
            local maxed = PB(one(function() return C_MajorFactions.HasMaximumRenown(id) end))
            local lvl = okm and type(m) == "table" and PN(m.renownLevel) or 0
            local b = { kind = "major", ren = lvl, st = fmt(_G.RENOWN_LEVEL_LABEL, lvl), col = "blue", cur = 0, max = 0 }
            if maxed then b.cur, b.max = 1, 1
            elseif okm and type(m) == "table" then
                b.cur, b.max = PN(m.renownReputationEarned) or 0, PN(m.renownLevelThreshold) or 0
            end
            if not maxed then b.p = progress(b.cur, b.max) end
            return b
        end
    end
    local r = PN(f.reaction)
    local b = { st = standing(r, sex), col = r }
    if r == MAX_REACTION then b.cur, b.max = 1, 1; return b end
    local lo, hi, cur = PN(f.currentReactionThreshold), PN(f.nextReactionThreshold), PN(f.currentStanding)
    if lo and hi and cur then
        b.cur, b.max = cur - lo, hi - lo
        b.p = progress(b.cur, b.max)
    end
    return b
end

-- The list as the game's Reputation tab has it. A header the player folded IN THE GAME comes without
-- its factions (the game's list does not return them); this addon never unfolds one (read-only).
local function collectRep()
    local n = PN(one(function() return C_Reputation.GetNumFactions() end))
    if not n then return false end
    local sex = PN(one(UnitSex, "player"))
    local out = {}
    for i = 1, n do
        local ok, d = CALL(function() return C_Reputation.GetFactionDataByIndex(i) end)
        if ok and type(d) == "table" then
            local f = {}
            for _, k in ipairs(REPKEYS) do f[k] = P(d[k]) end
            local e = {
                n = PS(f.name), id = PN(f.factionID),
                h = f.isHeader == true or nil, ch = f.isChild == true or nil, hb = f.isHeaderWithRep == true or nil,
                fold = f.isCollapsed == true or nil, war = f.atWarWith == true or nil,
                cw = f.canToggleAtWar == true or nil, ci = f.canSetInactive == true or nil,
                watch = f.isWatched == true or nil, bonus = f.hasBonusRepGain == true or nil,
                desc = PS(text(f.description)),
            }
            if e.desc == "" then e.desc = nil end
            if e.id then
                e.acct = PB(one(function() return C_Reputation.IsAccountWideReputation(e.id) end)) or nil
            end
            if PB(one(function() return C_Reputation.IsFactionActive(i) end)) == false then e.inact = true end
            if not e.h or e.hb then e.bar = repBar(f, sex) end
            out[#out + 1] = e
        end
    end
    return out
end

-- ---------------------------------------------------------------- the XP and reputation bars

-- For the companion's bottom bar (user request 2026-09-28 ~20:40, relayed: "the xp bar and reputation bar
-- live ... at the bottom of the page, behind the home button"; UI Art draws it, Home places it). The same
-- reads the game's own status bars make (blizzard_statustrackingbar shared/expbar.lua, reputationbar.lua)
-- and the same rule for which bar shows (statustrackingmanageroverrides.lua CanShowBar): the XP bar unless
-- the player is at the level cap, has XP switched off or a game rule hides it; the reputation bar while a
-- faction is set to "Show as Experience Bar". In the game's own API documentation neither UnitXP, UnitXPMax,
-- PLAYER_XP_UPDATE nor FactionData carries a secrecy flag (UnitHealth, MEASURED secret, carries
-- SecretReturns; the stat functions carry SecretWhenUnitStatsRestricted). Not yet measured on the device.
local function collectXp()
    local x = {}
    local ok, v = pcall(function() return GameRulesUtil.CanShowExperienceBar() end)
    local show = nil
    if ok then show = PB(v) end
    if show == nil then                         -- the game's helper is missing: its rule, by hand
        local lvl, cap = PN(one(UnitLevel, "player")), PN(one(GetMaxLevelForPlayerExpansion))
        show = PB(one(IsXPUserDisabled)) ~= true and not (lvl and cap and lvl >= cap)
    end
    x.show = show and true or false
    x.lvl = PN(one(UnitLevel, "player"))
    x.cur, x.max = PN(one(UnitXP, "player")), PN(one(UnitXPMax, "player"))
    x.rest = PN(one(GetXPExhaustion)) or 0     -- rested XP still to earn; 0 when none (UI Art's shape)
    x.state = PN(one(GetRestState))            -- 1 rested, 2 normal: the game colours the bar by it
    if PB(one(IsResting)) then x.resting = true end
    -- The numbers the Character room shows (user 22:05: no numbers on the bars, "Numbers can be seen in the charactor
    -- page"), in the game's own words: the
    -- bar's text (ExpBarOverrides UpdateCurrentText) and the lines of its rested tooltip (ExhaustionToolTipText).
    if x.cur and x.max then
        x.text = fmt(_G.XP_STATUS_BAR_TEXT, x.cur, x.max)
        local lines = {}
        local pct = x.max > 0 and math.ceil(x.cur / x.max * 100) or 0
        lines[#lines + 1] = fmt(_G.XP_TEXT, big(x.cur), big(x.max), pct)
        local okr, _, stateName, mult = CALL(GetRestState)
        stateName, mult = PS(stateName), PN(mult)
        if okr and stateName and mult then lines[#lines + 1] = fmt(_G.EXHAUST_TOOLTIP1, stateName, mult * 100) end
        if not x.resting and (x.state == 4 or x.state == 5) then lines[#lines + 1] = PS(_G.EXHAUST_TOOLTIP2) end
        local clean = {}
        for _, l in ipairs(lines) do if type(l) == "string" then clean[#clean + 1] = strip(l) end end
        if #clean > 0 then x.lines = clean end
        if x.text then x.text = strip(x.text) end
    end
    return x
end

-- The faction the player set to "Show as Experience Bar" (the game's watched faction), or false.
local function collectWatch()
    local ok, d = CALL(function() return C_Reputation.GetWatchedFactionData() end)
    if not ok or type(d) ~= "table" then return false end
    local f = {}
    for _, k in ipairs(REPKEYS) do f[k] = P(d[k]) end
    local name, id = PS(f.name), PN(f.factionID)
    if not name or name == "" or not id or id == 0 then return false end
    -- r = the standing 1..8 (Hated .. Exalted), as UI Art asked; the bar is the Reputation tab's
    local w = { n = name, id = id, r = PN(f.reaction), bar = repBar(f, PN(one(UnitSex, "player"))) }
    -- The bar's text as the game writes it (reputationbar.lua Update): "Name 1200 / 6000", the name alone at the top
    -- of the track, with the account-wide label when the reputation is shared.
    local label = name
    if PB(one(function() return C_Reputation.IsAccountWideReputation(id) end)) then
        local acct = PS(_G.REPUTATION_STATUS_BAR_LABEL_ACCOUNT_WIDE)
        if acct then label = label .. " " .. acct end
    end
    local b = w.bar
    if b and b.p and type(b.cur) == "number" and type(b.max) == "number" then
        w.text = format("%s %d / %d", label, b.cur, b.max)
    else
        w.text = label
    end
    return w
end

-- ---------------------------------------------------------------- skills

-- skillsframe.lua's WEAPON_SKILL_LINES (true = ranged) and HIDDEN_SKILL_LINE_CATEGORIES.
local WEAPON = {
    [43] = false, [44] = false, [45] = true, [46] = true, [54] = false, [55] = false, [136] = false,
    [160] = false, [172] = false, [173] = false, [176] = true, [226] = true, [228] = true, [229] = false,
    [162] = false, [3014] = false,
}
local HIDDEN = { [7] = true }       -- Class Skills
local DEFENSE = 95
local SKKEYS = {
    "name", "skillID", "isHeader", "isCollapsed", "parentSkillLineID", "skillLineCategoryID",
    "rank", "maxRank", "modifier", "description",
}

-- The skill details' weapon rows (skillsframe.lua, AddWeaponSkillRows and the local helpers above it).
local function weaponRows(rank, mod, ranged)
    local lvl = PN(one(UnitLevel, "player"))
    if not lvl then return nil end
    local skill = rank + mod
    local function diff(off, s) return (lvl + off) * 5 - s end
    local function hit(off) return diff(off, skill) * -0.04 end
    local function signed(v)
        if v == 0 then v = 0.0 end                           -- no "-0.00%"
        local t = format("%.2f%%", v)
        if v > 0 then t = "+" .. t end
        return t
    end
    local function pct(v) return format("%.0f%%", v) end
    local function glanceChance(off)
        local s = math.min(lvl * 5, skill)
        return math.max(-100.0, math.min(100.0, (0.02 * diff(off, s) + 0.1) * 100.0))
    end
    local function glancePenalty(off)
        local d = diff(off, skill)
        local low = 1.30 - 0.05 * d
        if d > 10 then low = low + 0.1 end
        low = math.max(math.min(low, 0.91), 0.01)
        local high = 1.20 - 0.03 * d
        if d > 10 then high = high + 0.1 end
        high = math.min(math.max(high, 0.20), 0.99)
        return 100.0 - math.max(0.0, math.min(1.0, (low + high) / 2.0)) * 100.0
    end
    local w = {}
    w.h1 = PS(_G.WEAPON_SKILL_DETAIL_SAME_LEVEL_HEADER)
    w.same = fmt(ranged and _G.WEAPON_SKILL_DETAIL_SAME_LEVEL_RANGED or _G.WEAPON_SKILL_DETAIL_SAME_LEVEL,
        signed(hit(0)), signed(hit(0)))
    w.h2 = PS(_G.WEAPON_SKILL_DETAIL_BOSS_HEADER)
    if ranged then
        w.boss = fmt(_G.WEAPON_SKILL_DETAIL_BOSS_RANGED, signed(hit(3)), signed(hit(3)))
    else
        w.boss = fmt(_G.WEAPON_SKILL_DETAIL_BOSS, signed(hit(3)), signed(hit(3)), pct(glanceChance(3)), pct(glancePenalty(3)))
    end
    if w.same then w.same = strip(w.same) end
    if w.boss then w.boss = strip(w.boss) end
    return w
end

local function collectSkills()
    local n = PN(one(function() return C_SkillInfo.GetNumSkillLines() end))
    if not n then return false end
    local out = {}
    for i = 1, n do
        local ok, d = CALL(function() return C_SkillInfo.GetSkillLineInfo(i) end)
        if ok and type(d) == "table" then
            local f = {}
            for _, k in ipairs(SKKEYS) do f[k] = P(d[k]) end
            local isH = f.isHeader == true
            local show = f.parentSkillLineID == 0 and
                ((not isH and not HIDDEN[f.skillLineCategoryID]) or (isH and not HIDDEN[f.skillID]))
            if show then
                local e = { n = PS(f.name), id = PN(f.skillID), h = isH or nil, fold = f.isCollapsed == true or nil,
                            cat = PN(f.skillLineCategoryID), desc = PS(text(f.description)) }
                if e.desc == "" then e.desc = nil end
                if not isH then
                    e.rank, e.max, e.mod = PN(f.rank), PN(f.maxRank), PN(f.modifier)
                    if e.id == DEFENSE then
                        local okd, _, m = CALL(UnitDefenseSkill, "player")
                        m = PN(m)
                        if okd and m then e.mod = m end
                    end
                    if e.rank and e.max then
                        -- the bar's text, as SkillsEntryMixin:InitializeBarForStandardSkill writes it
                        if (e.mod or 0) == 0 then e.bt = e.rank .. " / " .. e.max
                        else e.bt = e.rank .. " (+" .. e.mod .. ") / " .. e.max end
                    end
                    if e.id and WEAPON[e.id] ~= nil and e.rank then e.w = weaponRows(e.rank, e.mod or 0, WEAPON[e.id]) end
                end
                out[#out + 1] = e
            end
        end
    end
    return out
end

-- ---------------------------------------------------------------- currency

local CURKEYS = {
    "name", "isHeader", "isHeaderExpanded", "currencyListDepth", "currencyID", "quantity", "iconFileID",
    "maxQuantity", "canEarnPerWeek", "quantityEarnedThisWeek", "maxWeeklyQuantity", "isShowInBackpack",
    "isTypeUnused", "isAccountWide", "discovered", "isAccountTransferable",
}

local function collectCur()
    local n = PN(one(function() return C_CurrencyInfo.GetCurrencyListSize() end))
    if not n then return false end
    local out = {}
    for i = 1, n do
        local ok, d = CALL(function() return C_CurrencyInfo.GetCurrencyListInfo(i) end)
        if ok and type(d) == "table" then
            local f = {}
            for _, k in ipairs(CURKEYS) do f[k] = P(d[k]) end
            local e = { n = PS(f.name), d = PN(f.currencyListDepth) }
            if f.isHeader == true then
                e.h = true
                if f.isHeaderExpanded == false then e.fold = true end
            else
                e.id, e.q, e.icon, e.max = PN(f.currencyID), PN(f.quantity), PN(f.iconFileID), PN(f.maxQuantity)
                e.wk, e.wkMax = PN(f.quantityEarnedThisWeek), PN(f.maxWeeklyQuantity)
                e.cew = f.canEarnPerWeek == true or nil
                e.bp = f.isShowInBackpack == true or nil
                e.unused = f.isTypeUnused == true or nil
                e.acct = f.isAccountWide == true or nil
                e.disc = f.discovered == true or nil
                if e.id then
                    e.desc = PS(text(one(function() return C_CurrencyInfo.GetCurrencyDescription(e.id) end)))
                    if e.desc == "" then e.desc = nil end
                end
                -- the detail pane as TokenDetailFrameMixin:Refresh writes it: the count, then label / value rows
                if e.q then e.qt = big(e.q) end
                local rows = {}
                if e.max and e.max > 0 then rows[#rows + 1] = { l = PS(_G.CURRENCY_DETAIL_TOTAL_CAP_LABEL) or "", v = big(e.max) } end
                if e.cew and e.wkMax and e.wkMax > 0 and e.wk then
                    rows[#rows + 1] = { l = PS(_G.CURRENCY_DETAIL_WEEKLY_CAP_LABEL) or "", v = big(e.wk) .. " / " .. big(e.wkMax) }
                end
                if #rows > 0 then e.rows = rows end
                if e.acct and not (f.isAccountTransferable == true) then e.note = PS(_G.ACCOUNT_LEVEL_CURRENCY) end
            end
            out[#out + 1] = e
        end
    end
    return out
end

-- ---------------------------------------------------------------- statistics

-- statisticsframe.lua (camelot), flattened: a category row, its statistics, then its sub-categories,
-- which is the order the game's tree shows. `d` is the depth. The value text is the game's: the number,
-- or "--" when the game's tonumber() gives nothing above 0.
local function collectStatistics()
    local ok, list = CALL(GetStatisticsCategoryList)
    if not ok or type(list) ~= "table" then return false end
    local keys = {}
    for k, v in pairs(list) do if type(k) == "number" and v then keys[#keys + 1] = k end end
    table.sort(keys)
    local roots, kids = {}, {}
    for _, k in ipairs(keys) do
        local id = PN(list[k])
        if id then
            local okc, _, parent = CALL(GetCategoryInfo, id)
            parent = okc and PN(parent) or nil
            if parent == nil or parent == -1 then
                roots[#roots + 1] = id
            else
                kids[parent] = kids[parent] or {}
                table.insert(kids[parent], id)
            end
        end
    end
    local out, done = {}, {}
    local function add(id, depth)
        if done[id] then return end
        done[id] = true
        out[#out + 1] = { n = PS(one(GetCategoryInfo, id)) or "?", h = true, d = depth, id = id }
        local num = PN(one(GetCategoryNumAchievements, id)) or 0
        for i = 1, num do
            local oks, q, skip, sid = CALL(GetStatistic, id, i)
            q, skip, sid = P(q), P(skip), PN(sid)
            if oks and skip ~= true and sid then
                local _, _, sname = CALL(GetAchievementInfo, sid)
                local v = (type(q) == "string" or type(q) == "number") and q ~= WC.SECRET and tonumber(q) or nil
                out[#out + 1] = { n = PS(sname) or "?", v = (v and v > 0) and tostring(v) or "--", d = depth + 1 }
            end
        end
        for _, c in ipairs(kids[id] or {}) do add(c, depth + 1) end
    end
    for _, id in ipairs(roots) do add(id, 0) end
    return out
end

-- ---------------------------------------------------------------- the game's window

-- the controller's state (see "the controller" below); read by collectWin
local ctl = { on = false, open = false, seq = 0, note = nil }

local TABKEY = {
    PaperDollFrame = "char", ReputationFrame = "rep", SkillsFrame = "skills",
    PVPRankFrame = "pvp", TokenFrame = "cur", StatisticsFrame = "stats",
}

local function shown(fr)
    if type(fr) ~= "table" then return false end
    return PB(one(function() return fr:IsShown() end)) == true
end

local function collectWin()
    local cf = _G.CharacterFrame
    if type(cf) ~= "table" then return false end
    local w = { open = shown(cf) }
    w.tab = TABKEY[PS(cf.activeSubframe) or ""]
    if ctl.on then w.ctl = true; w.via = ctl.via; w.pend = ctl.pend end
    if ctl.note then w.note = ctl.note end
    local pd = _G.PaperDollFrame
    if shown(_G.CharacterStatsPaneScrollBox) then w.side = "stats"
    elseif type(pd) == "table" and shown(pd.EquipmentManagerPane) then w.side = "sets"
    elseif shown(_G.CharacterStatsPanePetScrollBox) then w.side = "pet" end
    return w
end

-- The six side tabs' icons as fileDataIDs (characterframe.lua CHARACTER_MODE_TAB_ICONS; the Character tab is
-- the player's portrait, PvP the faction's crest). The _c60 icons are new in this game and not in the community
-- listfile, so the PC cannot name their IDs; the client can. For the room's art (UI Art).
local TAB_ICONS = {
    rep = "Interface/ICONS/INV_SideTab_Reputation2_c60", skills = "Interface/ICONS/Ability_Racial_JackofAllTrades",
    pvpA = "Interface/ICONS/INV_SideTab_Honor_Alliance_c60", pvpH = "Interface/ICONS/INV_SideTab_Honor_Horde_c60",
    cur = "Interface/ICONS/INV_SideTab_Currency_c60", stats = "Interface/ICONS/INV_SideTab_Stats_c60",
}
local function collectTabs()
    local t = {}
    for k, path in pairs(TAB_ICONS) do t[k] = PN(one(GetFileIDFromPath, path)) end
    return t
end

-- The game's own words for the room's fixed labels (titles, tab names, check boxes, the detail panes' prompts
-- and rows), read from the client so the room says what the top screen says, in the player's language. Constant.
local STRINGS = {
    "CHARACTER", "REPUTATION", "SKILLS", "PVP", "CURRENCY", "STATISTICS",
    "CHARACTER_FRAME_TAB_CHARACTER", "CHARACTER_FRAME_TAB_REPUTATION", "CHARACTER_FRAME_TAB_SKILLS",
    "CHARACTER_FRAME_TAB_PVP", "CHARACTER_FRAME_TAB_CURRENCY", "CHARACTER_FRAME_TAB_STATISTICS",
    "PAPERDOLL_SIDEBAR_STATS", "PAPERDOLL_EQUIPMENTMANAGER", "PET",
    "AT_WAR", "MOVE_TO_INACTIVE", "SHOW_FACTION_ON_MAINSCREEN", "REPUTATION_DETAIL_SELECT_PROMPT",
    "REPUTATION_TOOLTIP_ACCOUNT_WIDE_LABEL", "SKILL_DETAIL_SELECT_PROMPT", "TOKEN_DETAIL_SELECT_PROMPT",
    "UNUSED", "SHOW_ON_BACKPACK", "CURRENCY_DETAIL_TOTAL_CAP_LABEL", "CURRENCY_DETAIL_WEEKLY_CAP_LABEL",
    "ACCOUNT_LEVEL_CURRENCY",
    -- the gear sets' buttons and question (f-equipment-manager): the game's Equipment Manager pane and its save dialog
    "EQUIPSET_EQUIP", "SAVE", "YES", "NO", "CONFIRM_SAVE_EQUIPMENT_SET", "ERR_NOT_IN_COMBAT",
}
-- where the app taps to open / close the room's controller: the pad's published grid and the two fixed columns of `aurapick`
local function collectGrid()
    local pad = WC.pad
    if type(pad) ~= "table" or type(pad.describe) ~= "function" then return false end
    local ok, d = pcall(pad.describe)
    if not ok or type(d) ~= "table" then return false end
    return { row = "aurapick", open = pad.slotFor("aura", "open"), close = pad.slotFor("aura", "close"), pad = d,
             -- the game's own window, opened / closed the game's way: SECURE cells 1 / 2 of my own `auracancel` row (below)
             secure = { row = "auracancel", open = 1, close = 2 } }
end

local function collectStrings()
    local t = {}
    for _, k in ipairs(STRINGS) do
        local v = PS(_G[k])
        if v then t[k] = strip(v) end
    end
    return t
end

-- ---------------------------------------------------------------- emission

local PARTS = BARS_ONLY and { "xp", "watch" }
    or { "win", "xp", "watch", "who", "st", "pet", "petinfo", "sets", "rep", "sk", "cur", "sx", "tabs", "str", "grid" }
local COLLECT = {
    win = collectWin, who = collectWho, st = function() return collectStats("player") end,
    pet = collectPet, petinfo = collectPetInfo, sets = collectSets, rep = collectRep, sk = collectSkills, cur = collectCur,
    sx = collectStatistics, tabs = collectTabs, xp = collectXp, watch = collectWatch, str = collectStrings, grid = collectGrid,
}

local last, cache = {}, {}          -- per part: the encoded form last sent, and the value
local dirty = {}
for _, p in ipairs(PARTS) do dirty[p] = true end

-- The statistics tree is hundreds of calls and CRITERIA_UPDATE fires on every kill: at most one
-- collection per SX_EVERY seconds; a change inside that window is picked up at its end.
local SX_EVERY = 10
local sxAt, sxLater = -1e9, false

-- Collect the dirty parts, send those that changed (all known parts when forced). Does NOT push:
-- callers decide, so a heartbeat ride-along costs no flush of its own. True when something was sent.
local function emit(force)
    tally.secret, tally.threw = 0, 0
    local c, any, errs = {}, false, nil
    for _, p in ipairs(PARTS) do
        -- fb10 (fix/addon-frame-budget): the statistics tree (hundreds of calls) is not walked in a fight: kept dirty, it is
        -- read when the fight ends (PLAYER_REGEN_ENABLED marks st / pet, and this pass picks the dirty sx up then).
        local hold = p == "sx" and cache[p] ~= nil and inCombat()
        if (dirty[p] or cache[p] == nil) and not hold then
            dirty[p] = nil
            if p == "sx" then sxAt = GetTime() end
            local ok, v = pcall(COLLECT[p])
            if ok then
                if v == nil then v = false end
                local okk, key = pcall(WC.encode, v)
                if okk then
                    cache[p] = v
                    if key ~= last[p] then last[p] = key; c[p] = v; any = true end
                end
            else
                errs = errs or {}
                errs[#errs + 1] = p
                if cache[p] == nil then cache[p] = false end
            end
        end
        local again = force == true or (type(force) == "table" and force[p])
        if again and c[p] == nil and cache[p] ~= nil then c[p] = cache[p]; any = true end
    end
    if not any and not errs then return false end
    WC.send(WC.encode({
        type = "character", v = CV, c = c, full = (force == true) or nil, combat = inCombat() or nil,
        sec = { secret = tally.secret, threw = tally.threw }, err = errs,
    }))
    return true
end

local queued = false
local function soon(delay)
    if queued then return end
    queued = true
    C_Timer.After(delay or 0.5, function()
        queued = false
        if emit(false) then WC.push() end
    end)
end

local function mark(parts)
    for _, p in ipairs(parts) do
        if p == "sx" then
            local wait = SX_EVERY - (GetTime() - sxAt)
            if wait > 0 then
                if not sxLater then
                    sxLater = true
                    C_Timer.After(wait, function() sxLater = false; dirty.sx = true; soon() end)
                end
            else
                dirty.sx = true
            end
        else
            dirty[p] = true
        end
    end
    soon()
end

-- ---------------------------------------------------------------- events

local ALL = PARTS
local STATS = { "st" }
-- event -> parts. Unit events are filtered to the player (and the pet for `pet`) below.
local EVENTS = {
    PLAYER_ENTERING_WORLD = ALL,
    PLAYER_LEVEL_UP = { "who", "st", "pet", "sk", "xp" },
    UNIT_LEVEL = { "who", "st", "sk", "xp" },
    PLAYER_XP_UPDATE = { "xp" }, UPDATE_EXHAUSTION = { "xp" }, PLAYER_UPDATE_RESTING = { "xp" },
    ENABLE_XP_GAIN = { "xp" }, DISABLE_XP_GAIN = { "xp" }, PLAYER_MAX_LEVEL_UPDATE = { "xp" },
    UNIT_NAME_UPDATE = { "who" },
    PLAYER_PVP_RANK_CHANGED = { "who" },
    PLAYER_TALENT_UPDATE = { "who", "st" },
    ACTIVE_TALENT_GROUP_CHANGED = { "who", "st" },
    -- the paper doll's own list (paperdollframe.lua OnLoad), less the model / portrait / title ones
    UNIT_STATS = STATS, UNIT_RANGEDDAMAGE = STATS, UNIT_RANGED_ATTACK_POWER = STATS, UNIT_ATTACK = STATS,
    UNIT_SPELL_HASTE = STATS, UNIT_RESISTANCES = STATS, UNIT_DAMAGE = STATS, UNIT_ATTACK_SPEED = STATS,
    UNIT_MAXHEALTH = STATS, UNIT_AURA = STATS, COMBAT_RATING_UPDATE = STATS, SPEED_UPDATE = STATS,
    SPELL_POWER_CHANGED = STATS, PLAYER_DAMAGE_DONE_MODS = STATS, UNIT_MAXPOWER = STATS,
    UNIT_DISPLAYPOWER = STATS, PLAYER_EQUIPMENT_CHANGED = { "st", "pet", "sets" },
    SKILL_LINES_CHANGED = { "st", "sk" },
    PLAYER_REGEN_DISABLED = { "st", "pet", "eqs" }, PLAYER_REGEN_ENABLED = { "st", "pet" },
    UNIT_PET = { "pet", "petinfo" }, PET_STATS_UPDATE = { "pet" }, PET_UI_UPDATE = { "pet", "petinfo" },
    UNIT_PET_EXPERIENCE = { "petinfo" }, UNIT_HAPPINESS = { "petinfo" }, PET_BAR_UPDATE = { "petinfo" },
    EQUIPMENT_SETS_CHANGED = { "sets" }, EQUIPMENT_SWAP_FINISHED = { "sets" },
    UPDATE_FACTION = { "rep", "watch" }, MAJOR_FACTION_RENOWN_LEVEL_CHANGED = { "rep", "watch" },
    CURRENCY_DISPLAY_UPDATE = { "cur" }, ACCOUNT_CHARACTER_CURRENCY_DATA_RECEIVED = { "cur" },
    CRITERIA_UPDATE = { "sx" }, ACHIEVEMENT_EARNED = { "sx" },
}
-- bars only: keep just the events that move the XP bar or the watched faction, and just those two parts
if BARS_ONLY then
    local BAR = { xp = true, watch = true }
    for e, parts in pairs(EVENTS) do
        local only = {}
        for _, p in ipairs(parts) do if BAR[p] then only[#only + 1] = p end end
        EVENTS[e] = #only > 0 and only or nil
    end
end
-- unit events that name a unit as their first argument
local UNIT_EVENT = {
    UNIT_LEVEL = true, UNIT_NAME_UPDATE = true, UNIT_STATS = true, UNIT_RANGEDDAMAGE = true,
    UNIT_RANGED_ATTACK_POWER = true, UNIT_ATTACK = true, UNIT_SPELL_HASTE = true, UNIT_RESISTANCES = true,
    UNIT_DAMAGE = true, UNIT_ATTACK_SPEED = true, UNIT_MAXHEALTH = true, UNIT_AURA = true,
    UNIT_MAXPOWER = true, UNIT_DISPLAYPOWER = true, UNIT_PET = true, PLAYER_XP_UPDATE = true,
}

-- c13: the stats again once the game's values are plain (collectStats' re-check)
WC.characterStatsAgain = function() mark({ "st", "pet" }) end

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, e, unit)
    local parts = EVENTS[e]
    if not parts then return end
    if UNIT_EVENT[e] and e ~= "UNIT_PET" then
        if unit == "pet" then
            if BARS_ONLY then return end
            parts = { "pet", "petinfo" }
        elseif unit ~= "player" then return end
    end
    if e == "PLAYER_REGEN_ENABLED" and FIG.owed and not BARS_ONLY then dirty.who = true end      -- c22: the figure's read the fight held back
    mark(parts)
end)
local missing = {}
for e in pairs(EVENTS) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
table.sort(missing)
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", character = CV, missingEvents = missing })) end)
end

-- ---------------------------------------------------------------- the controller (SPEC 8)
-- While the game's Character window is open, the controller moves to the bottom screen: the room takes it through the
-- interact session's SHARED CAPTURE (WowCompanion.capture, one holder at a time; it never takes in combat, lets go on
-- PLAYER_REGEN_DISABLED, and an NPC window takes it over), exactly as Bags does for the bag windows. While held, the capture
-- puts the game's window to alpha 0 (only once the capture is proven or trusted: interact's rule).
-- The room's LAYOUT is the app's (two columns, the doll, the side tabs), so the presses go to the app as they are: the
-- D-pad and A / X / Y in a `pad` part, one document per press. B (user ruling: B leaves the cursor and goes Home):
--   capture version 2 (interact, AGENT_LOG 2c60f6c): B is PASSED to the game (`pass = {"PAD2"}`), the game's own B closes its
--   own window in its own code, and the window's OnHide gives the controller back with `release("character", "B")`: interact's
--   shared "B let go -> Home" takes the bottom screen Home. Not yet proven on the device: that the game's B closes the window
--   while it is invisible and the capture holds the other keys.
--   older captures: B is ours; it lets the controller go (note "back": the room's own way Home), and the game's window stays
--   open until the game's own B (two presses: the fallback).
-- THIS FILE NEVER OPENS OR CLOSES A GAME WINDOW (tracking session's safety fact, 2026-09-28 23:05: Bags' CloseAllBags() /
-- OpenAllBags() called from addon code tainted the game's bag code and its controller action bar hit a protected function
-- 2,049 times in a minute). So B does NOT call HideUIPanel: the capture's release gives the window its alpha back and the
-- keys back to the game, and the game's own B closes its own window, untainted.
local function capture() return WC.capture end        -- set by WowCompanionInteract when it loads

-- an NPC or interaction window owns the controller (the same list as Bags'): the room does not take it then
local NPC_FRAMES = { "MerchantFrame", "GossipFrame", "QuestFrame", "BankFrame", "MailFrame", "TradeFrame",
                     "AuctionHouseFrame", "GuildBankFrame", "ClassTrainerFrame" }
local function npcWindowOpen()
    for _, n in ipairs(NPC_FRAMES) do
        if PB(one(function() local f = _G[n]; return f and f:IsShown() end)) then return true end
    end
    return false
end

-- tell the app the controller's state at once (the `win` part)
local function note(why) ctl.note = why; dirty.win = true; soon(0) end

local PAD_KEYS = { PADDUP = true, PADDDOWN = true, PADDLEFT = true, PADDRIGHT = true, PAD1 = true, PAD3 = true, PAD4 = true }
local function sendPad(key)
    ctl.seq = ctl.seq + 1
    WC.send(WC.encode({ type = "character", v = CV, c = { pad = { seq = ctl.seq, k = key } } }))
    WC.push()
end

-- B: the user's ruling (2026-09-28 ~23:14, every room): "Pressing be to leave the cursor should take me back to the home by
-- default for everything". The note "back" (not "closed", which any other close gives) tells the app to go to Home.
-- Let go through the capture. False ONLY when the capture answers "tap leave" (capture v10, interact i81: a room holding through
-- a fight is let go by Interact's leave alone, which the app taps; nothing of ours retries it). A take still PENDING in a fight is
-- given up by the same release. True otherwise (let go, or not held at all).
local function release(why)
    local cap = capture()
    if not cap then return true end
    local ok, done, msg = pcall(cap.release, "character", why)
    return not (ok and done == false and msg == "tap leave")
end
local function holderIsMe(cap)
    cap = cap or capture()
    local st = cap and cap.state and select(2, pcall(cap.state))
    return type(st) == "table" and st.holder == "character"
end

local function letGo()
    if not release("B") then note("back-fight-leave"); return end
    ctl.on, ctl.via, ctl.pend = false, nil, nil
    note("back")
end

-- ---------------------------------------------------------------- THE GEAR SETS' BUTTONS (f-equipment-manager)
-- The user's pick (15 Oct, "Equip + Save"): the game's Equipment Manager pane has Equip and Save under its list of sets; the room
-- gets the same two for the sets the character already has. New / rename / delete stay in the game's own window for now.
--   equip:<id>  C_EquipmentSet.UseEquipmentSet(id): what the game's Equip button does (EquipmentManager_EquipSet), called on the
--               game's engine directly, never through the game's UI code (taint: TapPad's rule).
--   save:<id>   the game ASKS first (CONFIRM_SAVE_EQUIPMENT_SET, a yes / no); so does the room: the question is ours (`eqs.ask`),
--               the app draws it, `yes` saves (C_EquipmentSet.SaveEquipmentSet(id): the set takes the gear worn now, its icon kept),
--               `no` or B forgets it. While it asks, B is the room's (the capture's pass is lifted), so B is one step back.
-- Both refused in a fight, as the game refuses changing armour then (its words: ERR_NOT_IN_COMBAT). Every tap is answered
-- (`eqs.ack`, numbered) so the app can say why nothing happened.
--
-- c14 / uneq1 (the user's picks, 2026-11-13: "Unequip lives in the Character room: choose a worn slot, Y = More opens a small menu with
-- 'Unequip' first (A does it, B back, Up/Down moves; touch: a More card button with the Y glyph)"; "WEAPONS (slots 16,17,18) MAY be
-- unequipped in combat, armor is refused in combat"): three more keys on the same `eqset` cells (no new pad row; 5 fixed keys + 2 per
-- set, well inside the row's 37):
--   moreon / moreoff  the app's More menu opened / closed: while it is open B is the room's (as for the save question), so B is one
--                     step back (the menu closes: `eqs.more` false), then the game's / Home's as before
--   uneq              the ARM of Bags.lua's unequip (WC._bagsUnequipArm): the app's next tap, bmvq column slot - 1, names the worn
--                     slot; Bags does the move and its answer comes back here as the ack `unequip` (unequipAck). Not refused here in a
--                     fight: Bags refuses armour then and tries a weapon (the user's pick)
-- c19 (the equip slide-out; the user, 2026-11-16: "The Y text menu stays for enchant and bind (use-effect items)."): three more keys,
-- 9 fixed + 2 per set, still inside the row's 37 (the game keeps at most 10 sets):
--   wbind             the ARM of a worn piece's Bind to a Button: the app's next tap, bmvq column slot - 1, names the slot (Bags.lua's
--                     arm, kind "bind"), which opens the Spellbook's Bind box for that piece, hosted here (bindWorn, HOST below)
--   boxa / boxb       a finger's Keep / Undo / Back in that box: its own A / B
-- c20 (char-popout; the user, 2026-11-16: "on weapons that are both 1 hand or can actually be swapped to the offhand or vice versa then that
-- option should be listed in the pop out options."): one more key, 10 fixed + 2 per set, still inside the row's 37:
--   wswap             the ARM of a swap between two worn slots (the other hand's one-hander, the other ring, the other trinket): the app's
--                     next two bmvq columns (slot - 1) name the slot the piece comes FROM, then the slot it goes TO; Bags.lua's
--                     WC.bagsSwapWorn moves it the game's own way (PickupInventoryItem, EquipCursorItem) and answers here (swapAck).
--                     Out of a fight only (Bags refuses one: the room greys it then); c21 (THE USER, 2026-11-16, picked "Allow it in
--                     fights"): the two hands' swap is tried in a fight too, watched as weapon Unequip is (Bags bags-swap2)
local eqs ={ ask = nil, ack = nil, seq = 0, more = nil }
local function eqWords(g, fallback) local v = PS(_G[g]); return (v and v ~= "") and v or fallback end
local function eqAck(op, id, ok, why)
    eqs.seq = eqs.seq + 1
    eqs.ack = { seq = eqs.seq, op = op, id = id, ok = ok and true or false, why = why }
    dirty.eqs = true
    soon(0)
end
local function setName(id)
    local ok, name = CALL(function() return C_EquipmentSet.GetEquipmentSetInfo(id) end)
    return ok and PS(name) or nil
end
-- c17 (char-more2): the game's own question over the room (gameAsks, below) holds A / B while it shows: passB leaves them alone then
local gameAsked, gamePassed = nil, false
-- c18 (the user on 1462: "pressing B in the more menu closes the character page and leaves the menu open"): whether the capture
-- really took B off the game (its pass is refused in a fight): the app reads it (eqs `bgo`) so it goes Home on B only when B does reach
-- the game's window; the 0.25 s tick tries a refused one again
local passOff = false
-- B is ours while the question is up (capture v2+ passes it to the game while the game's window is open)
local function passB(on)
    if gameAsked then return end
    local cap = capture()
    if not (cap and type(cap.pass) == "function" and holderIsMe(cap) and ctl.via == "window") then return end
    if (tonumber(cap.version) or 1) < 2 then return end
    local ok, done = pcall(cap.pass, "character", on and { "PAD2" } or {})
    if ok and done then passOff = not on end
end
-- c19 THE BIND BOX FOR A WORN PIECE, HOSTED HERE (the user, 2026-11-16: "The Y text menu stays for enchant and bind (use-effect
-- items)."): the Spellbook's own box (Book b59 WC.spellsBindItem: Normal | In combat, keep / undo, its refusals), this room keeping the
-- controller as the Bags room does: every press goes to the box (WC.spellsBindHosted.press), its extra keys (Select / L3 / R3) are asked
-- of the capture under this room's name (HOST.extra), and its end (kept, cancelled, its answer closed) hands the room back (HOST.done).
-- Out of a fight only (the box refuses one); the piece by its worn slot, named by Bags' arm (bindWorn below). Nothing of the game's is
-- called from here but the box's own (its PickupItem / PlaceAction on the slot the player's press names, as for a bag item).
local BOX = { up = false }
local HOST = {
    name = "character",
    extra = function(list)
        local cap = capture()
        if not (cap and type(cap.extra) == "function" and (tonumber(cap.version) or 1) >= 4) then return false end
        local ok, got = pcall(cap.extra, "character", list)
        return ok and got and true or false
    end,
    done = function()
        if not BOX.up then return end
        BOX.up = false
        if not eqs.ask and not eqs.more then passB(true) end   -- B to the game's window again (when the window holds)
        dirty.eqs = true
        soon(0)
    end,
}
local function boxAbort(why)
    if not BOX.up then return end
    BOX.up = false
    if type(WC.spellsBindHosted) == "table" and type(WC.spellsBindHosted.abort) == "function" then
        pcall(WC.spellsBindHosted.abort, why or "left")
    end
    dirty.eqs = true
    soon(0)
end
local function eqForget()
    if not eqs.ask and not eqs.more then return false end
    eqs.ask, eqs.more = nil, nil
    if not BOX.up then passB(true) end
    dirty.eqs = true
    soon(0)
    return true
end
-- c19: Bags' arm named worn [slot] (its bmvq column after `wbind`); [late] = the column came after the arm's TTL (nothing opens)
local function bindWorn(slot, late)
    if late then return eqAck("bind", slot, false, "late") end
    if type(slot) ~= "number" or slot < 1 or slot > 19 then return eqAck("bind", slot, false, "bad") end
    if not ctl.on or ctl.pend then return eqAck("bind", slot, false, "lost") end
    if BOX.up then return eqAck("bind", slot, false, "busy") end
    if inCombat() then return eqAck("bind", slot, false, "combat") end
    local id = PN(one(GetInventoryItemID, "player", slot))
    if not id then return eqAck("bind", slot, false, "empty") end
    if type(WC.spellsBindItem) ~= "function" then return eqAck("bind", slot, false, "unsupported") end
    local ok, opened, why = pcall(WC.spellsBindItem, id, HOST)
    if not (ok and opened) then return eqAck("bind", slot, false, ok and tostring(why) or "error") end
    BOX.up = true
    passB(false)                                            -- B is the box's (Back / Undo), not the game's window's
    eqAck("bind", slot, true)
end
local function onSetTap(key)
    if type(key) ~= "string" then return eqAck("?", nil, false, "nothing on that cell") end
    local op, sid = key:match("^(%a+):(%d+)$")
    sid = tonumber(sid)
    -- c19: a finger's Keep / Undo / Back in the Bind box: the box's own A / B
    if key == "boxa" or key == "boxb" then
        local hb = WC.spellsBindHosted
        if BOX.up and type(hb) == "table" and type(hb.press) == "function" then
            local okP, took = pcall(hb.press, key == "boxa" and "PAD1" or "PAD2")
            if not (okP and took) then HOST.done() end
        end
        return
    end
    -- c19: the Bind arm: the app's next tap (bmvq column slot - 1) names the worn piece (Bags.lua -> bindWorn)
    if key == "wbind" then
        eqForget()
        if type(WC._bagsUnequipArm) ~= "function" then return eqAck("bind", nil, false, "unsupported") end
        WC._bagsUnequipArm("bind")
        return
    end
    -- c20: the swap's arm: the app's next two taps (bmvq columns slot - 1) name the worn slot FROM, then TO (Bags.lua -> bagsSwapWorn)
    if key == "wswap" then
        eqForget()
        if type(WC._bagsUnequipArm) ~= "function" then return eqAck("swap", nil, false, "unsupported") end
        WC._bagsUnequipArm("swap")
        return
    end
    if key == "no" then if not eqForget() then eqAck("no", nil, false, "nothing asked") end return end
    if key == "moreon" then
        if type(WC._bagsVoidPick) == "function" then pcall(WC._bagsVoidPick) end      -- c15: a lost arm can't make the slot tap a drop
        if eqs.ask then return end                          -- the save question is up: its own buttons answer
        eqs.more = true; passB(false); dirty.eqs = true; soon(0); return
    end
    if key == "moreoff" then eqForget(); return end
    -- c16 (char-more): a list of the menu (Replace / Enchant) is open over it: B goes back to the menu first (onPress), then closes it
    if key == "moresub" then
        if type(WC._bagsVoidPick) == "function" then pcall(WC._bagsVoidPick) end
        if eqs.ask then return end
        eqs.more = "sub"; passB(false); dirty.eqs = true; soon(0); return
    end
    if key == "uneq" then
        eqForget()
        if type(WC._bagsUnequipArm) ~= "function" then return eqAck("unequip", nil, false, "unsupported") end
        WC._bagsUnequipArm()
        return
    end
    if inCombat() then eqForget(); return eqAck(op or key, sid, false, eqWords("ERR_NOT_IN_COMBAT", "You can't do that while in combat")) end
    if key == "yes" then
        local a = eqs.ask
        if not a then return eqAck("yes", nil, false, "nothing asked") end
        eqForget()
        local ok, done = CALL(function() return C_EquipmentSet.SaveEquipmentSet(a.id) end)
        dirty.sets = true
        return eqAck("save", a.id, ok and done ~= false, (not ok) and "the game refused" or nil)
    end
    if not sid or not setName(sid) then return eqAck(op or key, sid, false, "no such set") end
    if op == "equip" then
        eqForget()
        local ok, done = CALL(function() return C_EquipmentSet.UseEquipmentSet(sid) end)
        dirty.sets = true
        return eqAck("equip", sid, ok and done ~= false, (not ok) and "the game refused" or nil)
    elseif op == "save" then
        local name = setName(sid)
        local fmtd = fmt(_G.CONFIRM_SAVE_EQUIPMENT_SET, name)
        eqs.ask = { id = sid, n = name, text = fmtd and strip(fmtd) or ('Save "' .. name .. '"?') }
        passB(false)
        dirty.eqs = true
        soon(0)
        return
    end
    eqAck(op or key, sid, false, "unknown")
end
local function collectEqs()
    local pad = WC.pad
    if eqs.ask and inCombat() then eqs.ask = nil end        -- a fight drops the question (the game refuses the save then)
    local row = { ask = eqs.ask or false, ack = eqs.ack, more = eqs.more and true or false, msub = eqs.more == "sub" }
    -- c18: gask = the game's own question is up (B answers it, the room stays); bgo = something of ours is open but B still goes to the
    -- game's window (the capture refused to take it off, in a fight): B leaves the room then, as before
    row.gask = gameAsked ~= nil
    row.bgo = (ctl.on and ctl.via == "window" and (eqs.ask or eqs.more or BOX.up) and not passOff and not gameAsked) and true or false
    row.box = BOX.up                                                                            -- c19: the hosted Bind box is up
    if pad and type(pad.slotFor) == "function" then
        row.row = EQ_ROW; row.yes = eqCell("yes"); row.no = eqCell("no")
        row.uq = eqCell("uneq"); row.mon = eqCell("moreon"); row.moff = eqCell("moreoff")      -- c14: the Unequip route
        row.msb = eqCell("moresub")                                                             -- c16: a list of the More menu
        row.wb = eqCell("wbind"); row.ba = eqCell("boxa"); row.bb = eqCell("boxb")              -- c19: the Bind box's arm, its A / B
        row.ws = eqCell("wswap")                                                                -- c20: the swap's arm
    end
    return row
end
COLLECT.eqs = collectEqs
if not BARS_ONLY then PARTS[#PARTS + 1] = "eqs"; dirty.eqs = true end
-- a tap on one of the gear sets' cells of "auracancel" (Auras.lua's onClick hands it here): the key that cell holds
-- c14: Bags.lua's answer to an unequip (UQ.reply): one ack; its later confirm only when the slot did not empty after all
local function unequipAck(t)
    if type(t) ~= "table" then return end
    local at = type(t.to) == "table" and t.to.inv or (type(t.from) == "table" and t.from.inv) or (type(t.at) == "table" and t.at.inv) or nil
    if t.confirm ~= nil then
        if t.confirm == false then eqAck("unequip", at, false, "refused") end
        return
    end
    eqAck("unequip", at, t.ok == true, t.ok == true and nil or t.why)
end
-- c20: Bags.lua's answer to a swap between two worn slots (WC.bagsSwapWorn): one ack; its later confirm only when the piece did not land
local function swapAck(t)
    if type(t) ~= "table" then return end
    local at = type(t.to) == "table" and t.to.inv or nil
    if t.confirm ~= nil then
        if t.confirm == false then eqAck("swap", at, false, "refused") end
        return
    end
    eqAck("swap", at, t.ok == true, t.ok == true and nil or t.why)
end
local function onSetCell(col)
    local t = WC.pad and WC.pad.ns and WC.pad.ns.eqset
    local key = t and type(col) == "number" and t.byCol[col - EQ_FIRST] or nil
    onSetTap(key)
end

local function onPress(key)
    if ctl.pend then ctl.pend = nil; note("taken") end      -- a press reaches us: the app's ENTER landed
    -- c19: the hosted Bind box takes every press while it is up (B too: its Back / Undo); a box gone meanwhile: the room again
    if BOX.up then
        local hb = WC.spellsBindHosted
        local ok, took = false, false
        if type(hb) == "table" and type(hb.press) == "function" then ok, took = pcall(hb.press, key) end
        if not (ok and took) then HOST.done() end
        return
    end
    if key == "PAD2" then
        -- c16: a list of the More menu open: back to the menu (the app closes the list when `msub` goes false), the menu stays
        if eqs.more == "sub" then eqs.more = true; dirty.eqs = true; soon(0); return end
        if eqForget() then return end                       -- the question first: B is one step back
        letGo(); return
    end
    if PAD_KEYS[key] then sendPad(key) end
end
-- c16 (char-more, the user: "we should have options there like unequip, replace and enchant"): THE GAME'S OWN QUESTION over the room
-- (a piece being equipped: "bind it to you?"; a kit's pick: "Replace enchant?" and its kin; read only, StaticPopup1..4's `which`): while
-- it shows, A and B go to the game (capture pass), whose own controller answers it, as the Bags room does (its bindask / kit asks); once
-- it is gone the pass is what it was (B to the game while the window holds and nothing of ours asks, else none).
local GAME_ASKS = { REPLACE_ENCHANT = true, TRADE_REPLACE_ENCHANT = true, BIND_ENCHANT = true, ACTION_WILL_BIND_ITEM = true,
                    REPLACE_TRADESKILL_ENCHANT = true }
local function gameAsks()
    for i = 1, 4 do
        local f = _G["StaticPopup" .. i]
        local okS, shown = pcall(function() return f:IsShown() end)
        if type(f) == "table" and okS and PB(shown) == true then
            local okW, which = pcall(function() return f.which end)
            which = okW and PS(which) or nil
            if type(which) == "string" and (GAME_ASKS[which] or which:find("^EQUIP_BIND")) then return which end
        end
    end
    return nil
end
-- c17 (char-more2, review): the pass is kept as a state, not a toggle: the capture refuses a pass in a fight ("combat"), so a refused
-- one is tried again on the next tick (before, the room kept A / B for the whole question), and the way back is tried until it lands
local function syncAsk()
    local cap = capture()
    if not (ctl.on and not ctl.pend and cap and type(cap.pass) == "function" and (tonumber(cap.version) or 1) >= 2 and holderIsMe(cap)) then
        gameAsked, gamePassed = nil, false; return
    end
    local w = gameAsks()
    if w then
        gameAsked = w
        if gamePassed then return end
        local ok, done = pcall(cap.pass, "character", { "PAD1", "PAD2" })
        if ok and done then gamePassed = true; passOff = false; dirty.eqs = true; note("game-asks-" .. w) end
        return
    end
    if not gameAsked and not gamePassed then return end
    gameAsked = nil
    if gamePassed then
        local give = ctl.via == "window" and not eqs.ask and not eqs.more
        local ok, done = pcall(cap.pass, "character", give and { "PAD2" } or {})
        if not (ok and done) then return end                 -- refused (a fight): tried again next tick; passB waits for it too
        gamePassed = false
        passOff = not give
    end
    dirty.eqs = true
    note("game-answered")
end
-- c18: the question / menu's B taken off the game when the capture refused it (a fight) or a new take gave it back (the window's
-- spec passes B): tried again on the tick; and the app told whenever what B does changes (eqs gask / bgo)
local bSent = nil
local function syncB()
    local open = eqs.ask or eqs.more or BOX.up                        -- c19: the Bind box holds B as the menu does
    if ctl.on and not ctl.pend and ctl.via == "window" and not gameAsked then
        if open and not passOff then passB(false)
        elseif not open and passOff then passB(true) end   -- closed while the way back was refused: B to the window again
    end
    local now = tostring(gameAsked ~= nil) .. tostring((ctl.on and ctl.via == "window" and open and not passOff and not gameAsked) and true or false)
    if now ~= bSent then bSent = now; dirty.eqs = true; soon(0) end
end
if not BARS_ONLY and C_Timer and C_Timer.NewTicker then C_Timer.NewTicker(0.25, function() pcall(syncAsk); pcall(syncB) end) end
-- capture v8 (interact, the user's ruling: a room KEEPS the controller through a fight; leaving it gives the next press to the game):
-- a B left to the game becomes the capture's own leave in a fight, lost("B"), and the game's window stays open. The player LEFT:
-- stay off until that window closes, or the 1 s retake would pull the controller (and the app) back after the fight.
-- c12 (Home's consistency pass; Social's LEFT rule, Group Finder g10): lost for "left" (Interact's generic leave) or "taken" (another
-- room's or window's take) is the room LEFT as well: never taken again by itself. Before, only "B" stayed off, so with the game's
-- window still open the 1 s tick re-took the controller once the other holder let go, and the app jumped back into this room
-- (MainActivity shows CHARACTER on a new hold by the window). The window's next show, or the app's next way in (touchOpen), clears it.
local LEFT = { B = true, left = true, taken = true }
local function onLost(why)
    eqForget()
    boxAbort(why)                                           -- c19: the hosted Bind box goes quietly with the controller
    passOff = false
    if LEFT[why] and ctl.open then ctl.stayOff = true end
    ctl.on, ctl.via, ctl.pend = false, nil, nil
    note("lost-" .. tostring(why))
end

-- WHAT THE CAPTURE MAKES INVISIBLE (alpha only, given back on release): the game's Character window, and the bag windows,
-- because the game opens the BAGS WITH the Character window (measured on the Thor 2026-09-30 12:17:29). The user's ruling
-- (12:2x, via tracking): the Character room gets the controller then, the bags stay reachable by touch in the Bags room; so
-- they leave the top screen too. The same names as Bags' own list (Bags.lua BAG_FRAMES).
local HIDE = { "CharacterFrame", "ContainerFrameCombinedBags" }
for i = 1, 13 do HIDE[#HIDE + 1] = "ContainerFrame" .. i end

-- THE GAME'S OWN WINDOW, OPENED AND CLOSED THE GAME'S WAY (the user, 2026-10-01 via Home: "Every room opens the game's own window
-- behind it, as Professions does"; "it should act the EXACT same for all rooms"). Two SECURE cells of my own `auracancel` row
-- (columns 1 and 2; column 0 stays the buff cancel; Auras.lua owns the row and hands these two here):
--   open  = a secure CLICK on the game's own Character button (CharacterMicroButton). It TOGGLES the window, so the cell carries no
--           action while the window is open (set out of combat; the app also taps it only while the window is closed).
--   close = a secure CLICK on the window's own close button (CharacterFrameCloseButton: hidden in controller mode, a click by name
--           still reaches it; on a closed window it does nothing). A PreClick marks it, so the OnHide that follows lets go "closed".
-- This file only hands the game's buttons to the template: it never calls anything on them (no Toggle / Show / Hide from here).
local openCell, closeCell = nil, nil
local closingAt = -1e9
local function armOpen()
    if not openCell or InCombatLockdown() then return end
    local b = _G.CharacterMicroButton
    -- co4: only while the capture can keep the window dark (Interact i203: WC.roomWindowOk) - else the room takes the controller without it
    local on = type(b) == "table" and not shown(_G.CharacterFrame) and (type(WC.roomWindowOk) ~= "function" or WC.roomWindowOk())
    pcall(openCell.SetAttribute, openCell, "type", on and "click" or nil)
    pcall(openCell.SetAttribute, openCell, "clickbutton", on and b or nil)
end
local function initOpenCell(btn) openCell = btn; armOpen() end
WC.roomArms = type(WC.roomArms) == "table" and WC.roomArms or {}
WC.roomArms[#WC.roomArms + 1] = armOpen
local function initCloseCell(btn)
    closeCell = btn
    local b = _G.CharacterFrameCloseButton
    local on = type(b) == "table"
    pcall(btn.SetAttribute, btn, "type", on and "click" or nil)
    pcall(btn.SetAttribute, btn, "clickbutton", on and b or nil)
    pcall(btn.HookScript, btn, "PreClick", function() closingAt = GetTime() end)
end

-- TWO WAYS TO HOLD THE CONTROLLER (the user, 2026-09-30 via tracking: "On the charactor sheet the dpad doesn't do anything,
-- its using my normal dpad stuff on the home"):
--   "window"  the GAME's Character window is open: its window and the bags are made invisible (alpha), and B goes to the game,
--             which closes its own window (capture v2+); our OnHide then lets go with "B" -> Home.
--   "touch"   the room was opened in the APP (the bar): the app taps the `open` cell (Spellbook's pattern; the cell is a fixed
--             key in my own `aurapick` row, the pad owner's ruling: the pad is full). Nothing to hide; B reaches us and lets go
--             with "B" -> Home. The `close` cell (the app leaving the room) lets go without "B".
-- The game's window opening while the room holds by touch takes again with the window's spec (the holder may take again).
local function specFor(via, cap)
    local spec = { press = onPress, lost = onLost }
    if via == "window" then
        local hide = {}
        for _, n in ipairs(HIDE) do if _G[n] then hide[#hide + 1] = n end end
        spec.hide = hide
        if (tonumber(cap.version) or 1) >= 2 then spec.pass = { "PAD2" } end     -- B goes to the game untouched
        -- capture v9 (interact i78): `leave` = the window's own close, which interact's generic leave and fight leave click first
        -- (validated: it must name an existing button, so only once the game has made it); `window` = this take is because the
        -- GAME's window opened: it pre-empts a room that still holds (that room gets lost("taken")); never in a fight
        if (tonumber(cap.version) or 1) >= 9 then
            if type(_G.CharacterFrameCloseButton) == "table" then spec.leave = "CharacterFrameCloseButton" end
            spec.window = true
        end
    end
    return spec
end

-- THE ROOM IN A FIGHT (SPEC_COMBAT items 4-12, the user's sign-off 2026-10-01; capture v10 = interact i81): no combat gate of
-- our own. A take in a fight is ok + PENDING until the app taps the capture's ENTER cell (doc.enter); the room counts as held
-- meanwhile (the app shows it; a leave gives the pending take up) and becomes real when the capture names us. A capture that
-- cannot hold in a fight refuses "combat": its `refused` pulses Home's red flash (capture v8), so the player sees why.
-- Capture v11 (interact i82, the TAKE QUEUE): a take that finds another holder (a room or an NPC window) answers ok and WAITS
-- (out of a fight too), granted when that holder lets go; a later requester wins (we get lost("taken")); our release gives the wait
-- up. So any ok that does not make us the holder is a wait: the same `pend` as a fight's pending ENTER.
-- [force] = take again even while held (the holder may: a new spec), e.g. a window closed in a fight -> the touch spec after it.
local function tryTake(via, force)
    via = via or "window"
    if ctl.on and not force and (ctl.via == via or via == "touch") then return end    -- held already; a touch-open changes nothing
    local cap = capture()
    if not cap then note("take-skip-nocapture"); return end       -- interact's addon absent or older
    if npcWindowOpen() then note("take-skip-window"); return end
    local ok, got, why = pcall(cap.take, "character", specFor(via, cap))
    if ok and got then
        ctl.on, ctl.via = true, via
        passOff = false                                     -- c18: a new take's spec (the window's passes B)
        ctl.pend = (not holderIsMe(cap)) or nil
        note(ctl.pend and "taken-pending" or (via == "touch" and "taken-touch" or "taken"))
    else
        why = ok and why or "error"
        note("take-refused-" .. tostring(why))
        if why == "combat" and type(cap.refused) == "function" then pcall(cap.refused, "character") end
    end
end

-- The game opens the bags WITH this window, and Bags may win the capture by a few ms (the Thor 2026-09-30 12:17:29); Bags then
-- hands it back on this window's OnShow (its rule since the user's ruling). Whichever hook runs first, one retry on the NEXT
-- frame takes it, so the bags given back their alpha by Bags' release are hidden again within one frame, not at the 1 s tick.
local function onWindowShown()
    ctl.open, ctl.stayOff = true, nil
    closingAt = -1e9
    armOpen()
    tryTake("window")
    if ctl.via ~= "window" and not InCombatLockdown() and C_Timer and C_Timer.After then
        C_Timer.After(0, function() if ctl.open and ctl.via ~= "window" and not InCombatLockdown() then tryTake("window") end end)
    end
end
local function onWindowHidden()
    ctl.open, ctl.stayOff = false, nil
    -- the app's close cell (its PreClick marks the time) = the app left the room; the mark is used once, so a later B is a B
    local ours = GetTime() - closingAt < 1.0
    closingAt = -1e9
    armOpen()
    if not ctl.on or ctl.via ~= "window" then return end    -- B already let go, or the room holds by touch (it keeps it)
    local cap = capture()
    local v2 = cap and (tonumber(cap.version) or 1) >= 2
    -- ours: "closed", so Home does not take the bottom screen; otherwise, version 2: while held, only the game's own B (passed
    -- through) can close its window from the controller: "B". In a fight (capture v10) the hold stays: Interact's leave lets it
    -- go (its lost("B") follows this OnHide in the same click), and a window closed any other way leaves the room usable
    if not release(ours and "closed" or (v2 and "B" or nil)) then note("closed-in-fight"); return end
    boxAbort("closed")                                      -- c19
    ctl.on, ctl.via, ctl.pend = false, nil, nil
    note(ours and "closed-app" or (v2 and "released-B" or "closed"))
end

-- an NPC or a fight took the keys: take them back once the capture is free and the window is still open
if not BARS_ONLY and C_Timer and C_Timer.NewTicker then
    C_Timer.NewTicker(1.0, function()
        if ctl.pend then
            if holderIsMe() then ctl.pend = nil; note("taken") end
            return
        end
        if InCombatLockdown() then return end
        if not ctl.open or ctl.via == "window" or ctl.stayOff then return end
        local cap = capture()
        local st = cap and cap.state and select(2, pcall(cap.state))
        if type(st) == "table" and (st.holder == nil or st.holder == "character") then tryTake("window") end
    end)
end

local function touchOpen()
    -- the game's window is open already (the player left the room in the app and it stayed off since): coming back takes it the
    -- window's way (its frames hidden, B passed), so the room is the same however it was entered
    if ctl.open then ctl.stayOff = nil; tryTake("window"); return ctl.on end
    tryTake("touch")
    return ctl.on
end
local function touchClose()
    -- Home's ONE RULE (2026-09-30): the app's `close` must free the capture whenever it names us, even if this file's own flag
    -- says otherwise (a guest once kept the controller after its room was left), and never by a game action
    local cap0 = capture()
    local st = cap0 and cap0.state and select(2, pcall(cap0.state))
    local named = type(st) == "table" and st.holder == "character"
    if not ctl.on and not named then return false end
    -- not "B": the app changed room itself. In a fight a real hold is Interact's leave's to end (the app taps it): no retry here
    if not release("closed") then note("close-fight-leave"); return false end
    boxAbort("closed")                                      -- c19: the room left: its hosted Bind box with it
    -- the player left the room in the APP while the game's window is still open: stay off until that window closes (else the
    -- 1 s retake would pull the controller, and the app with it, straight back into the room)
    if ctl.via == "window" then ctl.stayOff = true end
    ctl.on, ctl.via, ctl.pend = false, nil, nil
    note("closed-touch")
    return true
end
-- the secure cells' taps (TapPad's post-hook, after the game's own click ran): the window's OnShow takes the controller, as for the
-- game's own key; the window's OnHide lets go. A room still held without the window (an older touch hold) lets go on close too.
-- A tap that changed nothing says so (the window's own notes say what a tap that worked did).
-- The open cell carries NO action in a fight (disarmed before the lockdown, below): one Thor tap fires a secure cell twice (Auras
-- a4, measured), and with its attribute frozen a click of the game's TOGGLE would open the window and shut it again. So a tap
-- that opened nothing (in a fight, or a click that failed) gives the room the controller without the game's window: the room is
-- usable all the same, never a dead button (SPEC_COMBAT 11).
local function onOpenTap() if not ctl.open then note("open-tap-none"); touchOpen() end end
local function onCloseTap()
    if ctl.open then note("close-tap-none") end
    C_Timer.After(0.2, function() if ctl.on and not ctl.open then touchClose() end end)
end
-- A FIGHT STARTS (before the lockdown): the open cell drops its action (see onOpenTap). IT ENDS: the cell is set right again, and
-- one frame later (after the capture's own fight end) the room's state is squared with the capture's:
--   * a take still waiting (a fight's pending ENTER, which the capture drops at the fight's end; or a v11 queued wait, which it
--     keeps): the room was not left (a leave lets go), so it asks again: held at once, queued again (the same id: no loss), or
--     refused (then not held)
--   * held "window" but the window closed in the fight: take again as "touch", so B is the room's own way Home (a B passed to
--     the game would close nothing)
--   * the window open and nobody holding (and the player did not leave it): take it, as the 1 s tick would
local function afterFight()
    if InCombatLockdown() then return end
    armOpen()
    if ctl.on then
        if not holderIsMe() then
            local via = ctl.via
            if via ~= "window" or not ctl.open then via = "touch" end
            ctl.on, ctl.via, ctl.pend = false, nil, nil
            tryTake(via)
            if not ctl.on then note("lost-fight-end") end
        elseif ctl.via == "window" and not ctl.open then
            tryTake("touch", true)
        end
    end
    if ctl.open and not ctl.on and not ctl.stayOff then tryTake("window") end
end
if not BARS_ONLY then
    local fr = CreateFrame("Frame")
    pcall(fr.RegisterEvent, fr, "PLAYER_REGEN_DISABLED")
    pcall(fr.RegisterEvent, fr, "PLAYER_REGEN_ENABLED")
    fr:SetScript("OnEvent", function(_, event)
        if event == "PLAYER_REGEN_DISABLED" then
            if openCell and not InCombatLockdown() then pcall(openCell.SetAttribute, openCell, "type", nil) end
        elseif C_Timer and C_Timer.After then
            C_Timer.After(0, afterFight)
        else
            afterFight()
        end
    end)
end

if not BARS_ONLY and type(WC.pad) == "table" and type(WC.pad.slotFor) == "function" then
    WC.pad.slotFor("aura", "open")
    WC.pad.slotFor("aura", "close")
    -- a new UI scale moves every cell: the app must tap the new place
    if type(WC.pad.onLayout) == "function" then WC.pad.onLayout(function() dirty.grid = true; soon() end) end
end

-- THE GAME'S WINDOW: which tab is open goes out at once (the app follows it), not after the 0.5 s
-- coalescing. Hooks only: HookScript and hooksecurefunc run after the game's own code and change nothing.
local hooked = false
local function hookWindow()
    if hooked then return end
    local cf = _G.CharacterFrame
    if type(cf) ~= "table" or type(cf.HookScript) ~= "function" then return end
    hooked = true
    local function now() dirty.win = true; soon(0) end
    pcall(cf.HookScript, cf, "OnShow", function() dirty.win = true; dirty.st = true; onWindowShown(); soon(0) end)
    pcall(cf.HookScript, cf, "OnHide", function() onWindowHidden(); now() end)
    if type(cf.ShowSubFrame) == "function" then pcall(hooksecurefunc, cf, "ShowSubFrame", now) end
    if type(_G.PaperDollFrame_SetSidebar) == "function" then pcall(hooksecurefunc, "PaperDollFrame_SetSidebar", now) end
end
if not BARS_ONLY then                       -- bars only: the game's Character window is not touched at all
    hookWindow()
    if not hooked then
        local w = CreateFrame("Frame")
        w:RegisterEvent("ADDON_LOADED")
        w:RegisterEvent("PLAYER_LOGIN")
        w:SetScript("OnEvent", function(self)
            hookWindow()
            if hooked then self:UnregisterAllEvents() end
        end)
    end
end

-- RIDE THE CORE HEARTBEAT (as Quests does): anything sent in this post-hook lands in the snapshot's own
-- pad burst, so re-sending every part every 15 s costs no flush of its own.
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
local HEAVY_EVERY = 4
local beats = 0
local LIGHT = { win = true, xp = true, watch = true, who = true, st = true, pet = true, petinfo = true, sets = true,
                tabs = true, str = true, grid = true, eqs = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "character", function(reason)
        if not RIDE[reason] then return end
        -- c22: no event tells of the helm / cloak switch: who is read again with each ride (out of a fight; about 15 plain calls)
        if not BARS_ONLY and not FIG.fight() then
            dirty.who = true
            if reason == "heartbeat" then pcall(FIG.say) end
        end
        -- the heartbeat heals a restarted app: the small parts every time; the long lists (statistics, reputations,
        -- skills, currency) every HEAVY_EVERY-th beat only (a real statistics tree is hundreds of rows), and all of it
        -- on login / zone / manual. A change still goes out at once, whatever the beat.
        if reason == "heartbeat" then
            beats = beats + 1
            if beats % HEAVY_EVERY ~= 0 then pcall(emit, LIGHT) return end
        end
        pcall(emit, true)
    end)
end

WC.character = { version = CV, barsOnly = BARS_ONLY, emit = emit, collect = COLLECT, standIn = standIn, ctl = ctl,
                  touchOpen = touchOpen, touchClose = touchClose,
                  initOpenCell = initOpenCell, initCloseCell = initCloseCell, onOpenTap = onOpenTap, onCloseTap = onCloseTap,
                  onSetCell = onSetCell, unequipAck = unequipAck, swapAck = swapAck, eqFirst = EQ_FIRST, eqCells = EQ_CELLS, syncAsk = syncAsk, syncB = syncB,
                  bindWorn = bindWorn, box = BOX }   -- standIn / ctl for tools/test_character.py; the touch pair for Auras.lua

-- ==== COLLECTIONS ROOM BEGIN (co: its own function, so its locals stay apart; a new .toc file would load only on a game restart) ====
-- THE COLLECTIONS ROOM'S FEED (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the picks: "Own room,
-- all tabs" and "List + details"). The game's Collections window (CollectionsJournal, the camelot tab set: Mounts, Pet Journal, Toy Box,
-- Heirlooms when the game shows that tab, Appearances) read as data, so the bottom screen shows it without the game's window. The game's
-- own window stays one button away in the room (the pause wheel's GameWindows route).
--
-- co2 THE ACTIONS (step 2; the user's picks: "view first, then Summon / Favorite / Use toy"): see THE ROOM'S ROW below. Each is ONE
-- call for ONE tap of the player's (a plain call: summon / dismiss a mount or a pet, the game's random favorite mount, a favorite
-- toggled), refused in a fight and wherever the game's own check refuses (GetMountUsabilityByID with indoors, GetPetSummonInfo); Use
-- toy is protected, so it is a SECURE cell of ours armed with the picked toy (the radial's way): the tap is the hardware press.
-- Everything else below stays as step 1 had it:
-- READ-ONLY (step 1, co1). Nothing in this file changes the game: no filter, no favorite, no summon, no CVar, no binding, no macro. The
-- journal's filters are SAVED settings of the game's window (C_MountJournal.SetCollectedFilterSetting, C_PetJournal.SetFilterChecked,
-- C_ToyBox.SetCollectedShown, C_TransmogCollection.SetCollectedShown ...): never called; the room filters on the APP side only, from
-- unfiltered reads. ONE exception the game imposes: the toy list is only readable through the game's filtered index
-- (C_ToyBox.GetNumFilteredToys / GetToyFromIndex), so the `t` part says the total (GetNumToys) beside what the filter shows and the
-- room says so when they differ.
--
-- THE CONTROLLER (as the Calendar room): while the room is on the bottom screen it holds the controller as a guest of interact's shared
-- capture ("collections"), every press relayed as {"type":"collpad"}; the room's cursor is the app's. The app opens / closes the hold by
-- the Spells guest's fourth-page codes 7 / 8 (Book b104: padtab 39, 38, 0, 7 / 8; the user: "Legacy gives back 4"; 9-10 kept for this
-- room). No game action either way.
--
-- WHAT IT SENDS: {"type":"coll","v":CV,"c":{<parts>}}, only the parts that changed (each deduped on its encoded form):
--   m    mounts collected and shown for this character: { id, n name, i icon, sp spell, f favorite, s source, d description },
--        by name
--   ms   the mounts' state now: a = the active mount's id (0 none), mtd = IsMounted(), x = { {id, the game's own reason}, ... } for
--        each collected mount the game's own usability check refuses here (GetMountUsabilityByID, indoors checked)
--   p    pets owned (GetOwnedPetIDs, unfiltered): { g guid, n name (the custom name when one), sn the species' name under a custom
--        one, i icon, f favorite, lv level, s source, d description }, by name
--   ps   the pets' state: a = the summoned pet's guid, ul = the journal's favorites unlocked, x = { {guid, the game's reason}, ... }
--   t    toys: n = GetNumToys(), fl = what the game's toy filter shows (GetNumFilteredToys), l = { id, n, i, f, h has, tl tooltip
--        lines (read once per toy, out of a fight) }, in the filter's order
--   h    heirlooms: on = C_HeirloomInfo.HeirloomsAvailable() (the game's tab shows only then), l = { id, n, i, h has, s source }
--   a    appearances, by the game's own category: { c category, n its name, k collected count, w = worn visuals, l = { {v, icon} } }
--   ctl  the controller: held, want, why, n
--   door the pad's grid and the door's two fourth-page codes (open 7 / close 8, Book b104) for the app's taps
--   str  the game's own words for the tab names and labels
-- Heavy parts are never walked in a fight (kept dirty, read at its end). The core heartbeat re-sends: the light parts every beat, the
-- heavy ones every HEAVY_EVERY-th beat while the room wants the controller (else every IDLE_EVERY-th), everything on login / zone.

(function()
    if BARS_ONLY then return end
    local WC = _G.WowCompanion
    if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
    local S, CALL = WC.S, WC.CALL

    -- ONE table for the file's state and helpers (the main chunk keeps few locals)
    local K = {
        P4_OPEN = 7, P4_CLOSE = 8,     -- Book b104's fourth-page codes for the door (open / close)
        V = "co4",            -- bump on every change; co4 the pets' state with no pet out; co3 the random favorite PET (cell rp, the user's pick "Add random pet"); co2 the actions (row "coll"); co1 THE COLLECTIONS ROOM, READ-ONLY (the user, 2026-12-08)
        GUEST = "collections",
        HEAVY_EVERY = 4, IDLE_EVERY = 16,
        MAX_LOOKS = 120,      -- visuals per category at most (a weapon class may hold hundreds)
        TIP_LINES = 8,
        PARTS = { "m", "ms", "p", "ps", "t", "h", "a", "ctl", "door", "str", "sel", "keys" },
        HEAVY = { m = true, p = true, t = true, h = true, a = true },
        -- the worn slots whose item's look is marked "worn" (head .. tabard, the weapons)
        WORN = { 1, 3, 4, 5, 6, 7, 8, 9, 10, 15, 16, 17, 18, 19 },
        WORDS = { "MOUNTS", "PETS", "TOY_BOX", "HEIRLOOMS", "WARDROBE", "COLLECTIONS", "BATTLE_PET_SUMMON", "PET_DISMISS",
                  "BATTLE_PET_FAVORITE", "BATTLE_PET_UNFAVORITE", "MOUNT_JOURNAL_SUMMON_RANDOM_FAVORITE_MOUNT", "MOUNT", "DISMISS",
                  "TOY", "USE", "ERR_NOT_IN_COMBAT" },
        dirty = {}, cache = {}, last = {}, beats = 0, queued = false,
        tips = {},            -- toy id -> its tooltip lines (read once)
        ctlr = { want = false, held = false, why = nil, n = 0 },
    }
    WC.collections = K

    local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
    local function TS(fn) local v = S(fn); if type(v) == "string" and real(v) then return v end end
    local function TN(fn) local v = S(fn); if type(v) == "number" then return v end end
    local function P(v) if v ~= nil and WC.isPlain(v) then return v end end
    K.TS, K.TN, K.P = TS, TN, P
    function K.inCombat() return InCombatLockdown() == true end

    -- the game's text without its markup: colours, textures, links; |n is a new line
    function K.clean(s)
        s = P(s)
        if type(s) ~= "string" then return nil end
        s = s:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""):gsub("|T.-|t", ""):gsub("|A.-|a", ""):gsub("|H.-|h", ""):gsub("|h", "")
        s = s:gsub("|n", "\n"):gsub("^%s+", ""):gsub("%s+$", "")
        if s == "" then return nil end
        return s
    end

    local function byName(a, b)
        local x, y = (a.n or ""):lower(), (b.n or ""):lower()
        if x ~= y then return x < y end
        return tostring(a.id or a.g or "") < tostring(b.id or b.g or "")
    end
    K.byName = byName

    -- ---------------------------------------------------------------- MOUNTS

    local function mountApi() return type(C_MountJournal) == "table" and type(C_MountJournal.GetMountIDs) == "function" end

    function K.collect_m()
        if not mountApi() then return false end
        local ok, ids = CALL(C_MountJournal.GetMountIDs)
        if not ok or type(ids) ~= "table" then return false end
        local out = {}
        for _, raw in ipairs(ids) do
            local id = P(raw)
            if type(id) == "number" then
                local okI, name, spellID, icon, _, _, _, fav, _, _, hide, got = CALL(C_MountJournal.GetMountInfoByID, id)
                name = okI and K.clean(name) or nil
                if name and P(got) == true and P(hide) ~= true then
                    local e = { id = id, n = name, i = TN(function() return icon end), sp = TN(function() return spellID end),
                                f = P(fav) == true or nil }
                    local okE, _, desc, src = CALL(C_MountJournal.GetMountInfoExtraByID, id)
                    if okE then e.d = K.clean(desc); e.s = K.clean(src) end
                    out[#out + 1] = e
                end
            end
        end
        table.sort(out, byName)
        return out
    end

    function K.collect_ms()
        if not mountApi() then return false end
        local st = { a = 0, mtd = P(IsMounted and IsMounted()) == true or nil, x = {} }
        local list = K.cache.m
        if type(list) ~= "table" then list = K.collect_m() end
        if type(list) ~= "table" then return st end
        for _, e in ipairs(list) do
            local okI, _, _, _, active = CALL(C_MountJournal.GetMountInfoByID, e.id)
            if okI and P(active) == true then st.a = e.id end
            local okU, usable, err = CALL(C_MountJournal.GetMountUsabilityByID, e.id, true)
            if okU and P(usable) == false then st.x[#st.x + 1] = { e.id, K.clean(err) or "" } end
        end
        return st
    end

    -- ---------------------------------------------------------------- PETS (the Classic pet journal: companions, no battles)

    local function petApi() return type(C_PetJournal) == "table" and type(C_PetJournal.GetOwnedPetIDs) == "function" end

    function K.collect_p()
        if not petApi() then return false end
        local ok, ids = CALL(C_PetJournal.GetOwnedPetIDs)
        if not ok or type(ids) ~= "table" then return false end
        local out = {}
        for _, raw in ipairs(ids) do
            local g = P(raw)
            if type(g) == "string" then
                local okI, info = CALL(C_PetJournal.GetPetInfoTableByPetID, g)
                if okI and type(info) == "table" then
                    local species = K.clean(info.name)
                    local custom = K.clean(info.customName)
                    local n = custom or species
                    if n then
                        out[#out + 1] = { g = g, n = n, sn = custom and species or nil, i = TN(function() return info.icon end),
                                          f = P(info.isFavorite) == true or nil, lv = TN(function() return info.petLevel end),
                                          s = K.clean(info.sourceText), d = K.clean(info.description) }
                    end
                end
            end
        end
        table.sort(out, byName)
        return out
    end

    function K.collect_ps()
        if not petApi() then return false end
        local st = { x = {} }
        local okS, g = CALL(C_PetJournal.GetSummonedPetGUID)
        -- co4 (2026-12-21): through a local. With no pet out P(g) gives NO value, and Lua 5.1's type() throws on that: the whole part never came
        -- (Favorite and Random favorite stayed grey, a pet put away still said Summoned)
        local cur = P(g)
        st.a = okS and type(cur) == "string" and cur or nil
        local okU, ul = CALL(C_PetJournal.IsJournalUnlocked)
        st.ul = okU and P(ul) == true or nil
        local list = K.cache.p
        if type(list) ~= "table" then list = K.collect_p() end
        if type(list) ~= "table" then return st end
        for _, e in ipairs(list) do
            local okI, can, _, why = CALL(C_PetJournal.GetPetSummonInfo, e.g)
            if okI and P(can) == false then st.x[#st.x + 1] = { e.g, K.clean(why) or "" } end
        end
        return st
    end

    -- ---------------------------------------------------------------- TOYS (through the game's filtered index: see the header)

    local function toyApi()
        return type(C_ToyBox) == "table" and type(C_ToyBox.GetNumFilteredToys) == "function" and type(C_ToyBox.GetToyFromIndex) == "function"
    end

    -- the toy's own tooltip lines after its name (read once per toy, out of a fight; the cooldown line too as the game wrote it then)
    function K.toyTip(id)
        if K.tips[id] then return K.tips[id] end
        if K.inCombat() or type(C_TooltipInfo) ~= "table" or type(C_TooltipInfo.GetToyByItemID) ~= "function" then return nil end
        local ok, data = CALL(C_TooltipInfo.GetToyByItemID, id)
        local lines = ok and type(data) == "table" and data.lines
        if type(lines) ~= "table" then return nil end
        local out = {}
        for k = 2, #lines do
            local ln = lines[k]
            local t = type(ln) == "table" and K.clean(ln.leftText) or nil
            if t then out[#out + 1] = t end
            if #out >= K.TIP_LINES then break end
        end
        K.tips[id] = out
        return out
    end

    function K.collect_t()
        if not toyApi() then return false end
        local total = TN(function() return C_ToyBox.GetNumToys() end)
        local n = TN(function() return C_ToyBox.GetNumFilteredToys() end) or 0
        local out = { n = total, fl = n, l = {} }
        for k = 1, math.min(n, 400) do
            local id = TN(function() return C_ToyBox.GetToyFromIndex(k) end)
            if id and id > 0 then
                local okI, _, name, icon, fav = CALL(C_ToyBox.GetToyInfo, id)
                name = okI and K.clean(name) or nil
                if name then
                    local has = S(function() return PlayerHasToy(id) end) == true
                    out.l[#out.l + 1] = { id = id, n = name, i = TN(function() return icon end), f = P(fav) == true or nil,
                                          h = has or nil, tl = K.toyTip(id) }
                end
            end
        end
        return out
    end

    -- ---------------------------------------------------------------- HEIRLOOMS (the tab only when the game shows it)

    function K.collect_h()
        local on = type(C_HeirloomInfo) == "table" and S(function() return C_HeirloomInfo.HeirloomsAvailable() end) == true
        if not on then return { on = false } end
        if type(C_Heirloom) ~= "table" then return { on = true, l = {} } end
        local ids = nil
        if type(C_Heirloom.GetHeirloomItemIDs) == "function" then
            local ok, t = CALL(C_Heirloom.GetHeirloomItemIDs)
            if ok and type(t) == "table" then ids = t end
        end
        local out = { on = true, l = {} }
        if not ids then
            -- an older client: only the game's displayed (filtered) list, said so (`fl`)
            ids = {}
            local n = TN(function() return C_Heirloom.GetNumDisplayedHeirlooms() end) or 0
            for k = 1, math.min(n, 400) do ids[#ids + 1] = TN(function() return C_Heirloom.GetHeirloomItemIDFromDisplayedIndex(k) end) end
            out.fl = true
        end
        for _, raw in ipairs(ids) do
            local id = P(raw)
            if type(id) == "number" then
                local okI, name, _, _, icon, _, src = CALL(C_Heirloom.GetHeirloomInfo, id)
                name = okI and K.clean(name) or nil
                if name then
                    out.l[#out.l + 1] = { id = id, n = name, i = TN(function() return icon end),
                                          h = S(function() return C_Heirloom.PlayerHasHeirloom(id) end) == true or nil, s = K.clean(src) }
                end
            end
        end
        table.sort(out.l, byName)
        return out
    end

    -- ---------------------------------------------------------------- APPEARANCES (collected looks only, as camelot's window)

    local function lookApi()
        return type(C_TransmogCollection) == "table" and type(C_TransmogCollection.GetCategoryAppearances) == "function"
    end

    function K.worn()
        local set = {}
        if type(C_TransmogCollection.GetItemInfo) ~= "function" then return set end
        for _, slot in ipairs(K.WORN) do
            local item = TN(function() return GetInventoryItemID("player", slot) end)
            if item then
                local ok, look = CALL(C_TransmogCollection.GetItemInfo, item)
                look = ok and P(look) or nil
                if type(look) == "number" then set[look] = true end
            end
        end
        return set
    end

    function K.collect_a()
        if not lookApi() then return false end
        local worn = K.worn()
        local out = {}
        for c = 1, 29 do
            local name = TS(function() return C_TransmogCollection.GetCategoryInfo(c) end)
            local got = TN(function() return C_TransmogCollection.GetCategoryCollectedCount(c) end) or 0
            if name and got > 0 then
                local ok, list = CALL(C_TransmogCollection.GetCategoryAppearances, c)
                local looks = {}
                if ok and type(list) == "table" then
                    for _, v in ipairs(list) do
                        if type(v) == "table" and P(v.isCollected) == true and P(v.isHideVisual) ~= true then
                            local vid = P(v.visualID)
                            if type(vid) == "number" then looks[#looks + 1] = { vid, P(v.uiOrder) or 0 } end
                        end
                    end
                end
                table.sort(looks, function(x, y) if x[2] ~= y[2] then return x[2] < y[2] end return x[1] < y[1] end)
                local e = { c = c, n = name, k = got, l = {} }
                for k = 1, math.min(#looks, K.MAX_LOOKS) do
                    local vid = looks[k][1]
                    local icon = nil
                    local okS, srcs = CALL(C_TransmogCollection.GetAppearanceSources, vid, c)
                    if okS and type(srcs) == "table" then
                        for _, s in ipairs(srcs) do
                            if type(s) == "table" and P(s.isCollected) == true then
                                local sid = P(s.sourceID)
                                icon = sid and TN(function() return C_TransmogCollection.GetSourceIcon(sid) end)
                                if icon then break end
                            end
                        end
                    end
                    e.l[#e.l + 1] = { vid, icon or 0 }
                    if worn[vid] then e.w = e.w or {}; e.w[#e.w + 1] = vid end
                end
                out[#out + 1] = e
            end
        end
        return out
    end

    -- ---------------------------------------------------------------- the light parts

    function K.collect_ctl()
        local c = K.ctlr
        return { held = c.held or nil, want = c.want or nil, why = c.why, n = c.n }
    end

    function K.collect_door()
        local pad = WC.pad
        if type(pad) ~= "table" or type(pad.describe) ~= "function" or type(pad.slotFor) ~= "function" then return false end
        local ok, d = pcall(pad.describe)
        if not ok or type(d) ~= "table" then return false end
        return { p4 = true, open = K.P4_OPEN, close = K.P4_CLOSE, pad = d }
    end

    function K.collect_str()
        local t = {}
        for _, k in ipairs(K.WORDS) do t[k] = TS(function() return _G[k] end) end
        return t
    end

    -- ---------------------------------------------------------------- the document

    function K.emit(force)
        local c, any, errs = {}, false, nil
        local fight = K.inCombat()
        for _, p in ipairs(K.PARTS) do
            local hold = K.HEAVY[p] and K.cache[p] ~= nil and fight      -- a fight: the long lists wait (still dirty) for its end
            if (K.dirty[p] or K.cache[p] == nil) and not hold then
                K.dirty[p] = nil
                local ok, v = pcall(K["collect_" .. p])
                if ok then
                    if v == nil then v = false end
                    local okk, key = pcall(WC.encode, v)
                    if okk then
                        K.cache[p] = v
                        if key ~= K.last[p] then K.last[p] = key; c[p] = v; any = true end
                    end
                else
                    errs = errs or {}
                    errs[#errs + 1] = p
                    if K.cache[p] == nil then K.cache[p] = false end
                end
            end
            local again = force == true or (type(force) == "table" and force[p])
            if again and c[p] == nil and K.cache[p] ~= nil then c[p] = K.cache[p]; any = true end
        end
        if not any and not errs then return false end
        WC.send(WC.encode({ type = "coll", v = K.V, c = c, full = (force == true) or nil, combat = fight or nil, err = errs }))
        return true
    end

    function K.soon(delay)
        if K.queued then return end
        K.queued = true
        C_Timer.After(delay or 0.5, function()
            K.queued = false
            if K.emit() then WC.pushThrottled() end
        end)
    end
    function K.mark(...) for _, p in ipairs({ ... }) do K.dirty[p] = true end; K.soon() end

    -- ---------------------------------------------------------------- the controller (a guest of interact's shared capture)

    local function capture()
        local c = WC.capture
        if type(c) == "table" and (c.version or 0) >= 1 and type(c.take) == "function" and type(c.release) == "function" then return c end
    end
    K.capture = capture

    function K.press(k)
        local c = K.ctlr
        -- a press proves the hold (a take in a fight is real only once Home's enter tap lands, with no word to us)
        if not c.held then c.held, c.why = true, nil; K.mark("ctl") end
        c.n = c.n + 1
        WC.send(WC.encode({ type = "collpad", v = K.V, k = P(k), n = c.n }))
        WC.push()
    end
    function K.lost(why)
        local c = K.ctlr
        c.held = false
        c.why = P(why)
        if c.why == "B" then c.want = false end
        WC.send(WC.encode({ type = "collpad", v = K.V, lost = c.why or "lost", n = c.n }))
        K.mark("ctl")
    end

    function K.spec(cap)
        local spec = { press = K.press, lost = K.lost }
        if (cap.version or 1) >= 4 then spec.extra = { "PADLSHOULDER", "PADRSHOULDER" } end      -- L / R: the tabs
        return spec
    end

    function K.take()
        local cap, c = capture(), K.ctlr
        if not cap then c.held, c.why = false, "no controller capture" return false end
        local okT, ok, why = CALL(cap.take, K.GUEST, K.spec(cap))
        if okT and not ok and P(why) == "bad spec" then okT, ok, why = CALL(cap.take, K.GUEST, { press = K.press, lost = K.lost }) end
        ok = okT and ok
        c.held = ok and true or false
        c.why = (not ok) and (P(why) or "refused") or nil
        -- an ok that does not name us yet is a wait: queued behind another holder, or pending in a fight (capture v10 / v11)
        if ok then
            local okS, st = CALL(cap.state)
            if okS and type(st) == "table" and st.holder ~= K.GUEST then
                c.held, c.why = false, K.inCombat() and "pending" or "queued"
            end
        end
        return c.held
    end

    function K.release(why)
        local cap, c = capture(), K.ctlr
        if not cap then c.held = false return end
        local okR, done, rwhy = CALL(cap.release, K.GUEST, why)
        -- in a fight only Interact's leave gives the pad back (Home taps it): still held, said so; at its end a room not wanted lets go
        if okR and done == false and P(rwhy) == "tap leave" then c.why = "tap leave" return end
        c.held = false
    end

    -- who REALLY holds, by the capture's own word
    function K.syncHeld()
        local cap = capture(); if not cap then return false end
        local okS, st = CALL(cap.state)
        if not (okS and type(st) == "table") then return false end
        local mine = st.holder == K.GUEST
        if mine == K.ctlr.held then return false end
        K.ctlr.held = mine
        if mine then K.ctlr.why = nil end
        return true
    end

    -- asked for again by itself only when nobody holds the capture (the capture's own rule for a guest)
    function K.retake()
        local c = K.ctlr
        if not c.want or c.held or K.inCombat() then return end
        local cap = capture(); if not cap then return end
        local okS, st = CALL(cap.state)
        if okS and type(st) == "table" and st.holder ~= nil then return end
        if K.take() then K.mark("ctl") end
    end

    -- the door (Book b104's fourth-page codes 7 / 8): the room came on the screen / was left. No game action.
    function K.open()
        local c = K.ctlr
        c.want = true
        if not c.held then K.take() end
        -- the room shows: everything once more, fresh (an app started after the last change still gets the lists)
        for _, p in ipairs(K.PARTS) do K.dirty[p] = true end
        K.ensureRow()
        if K.emit(true) then WC.push() end
    end
    function K.close()
        K.ctlr.want = false
        K.release()
        -- co2: the pick ends with the room; an armed toy is disarmed (out of a fight: in one it already was, at its start)
        K.sel, K.pk = nil, nil
        K.armToy(nil)
        K.mark("ctl", "sel")
    end

    -- ---------------------------------------------------------------- THE ROOM'S ROW (co2, the actions)
    -- "coll": a secure row made lazily (out of a fight) as the GUEST of the Calendar's row (TapPad pad21, as the Macros room's "mac"),
    -- so it costs no row of the pad; leased to the room on every open (fourth-page code 7: taps on padtab, never on this row). Its cells:
    --   sum 0  A: the pick summoned, or dismissed when it is the one out (a mount / a pet)     plain, on the press
    --   fav 1  Y: the pick's favorite toggled (mount / pet / toy)                              plain
    --   rnd 2  X: the game's own random favorite mount (SummonByID 0)                          plain
    --   rp 32  X on Pets (co3, the user's pick "Add random pet"): the game's own random favorite pet (SummonRandomPet false)  plain
    --   use 3  A on a toy: the game's own toy use, type "toy" armed with the PICKED toy        secure, on the release
    --   km 4 / kp 5 / kt 6: a pick starts (mount / pet / toy), then ONE hundreds cell (h0 + 0..4), ONE tens cell (t0 + 0..9) and ONE
    --   ones cell (o0 + 0..9) name the entry: index + 1 in the list as this file last sent it. The pick is echoed (`sel` {k, id, armed})
    --   so the app enables an action only when the echo names the entry under its cursor; a lost tap cancels the pick, never guesses.
    K.ROW, K.SHARE, K.NCOLS = "coll", "cal", 33
    K.COL = { sum = 0, fav = 1, rnd = 2, use = 3, km = 4, kp = 5, kt = 6, h0 = 7, t0 = 12, o0 = 22, rp = 32 }
    K.cells, K.sel, K.pk, K.armed = {}, nil, nil, nil

    function K.ack(op, id, ok, why, did)
        WC.send(WC.encode({ type = "collack", v = K.V, op = op, id = id, ok = ok and true or false, why = why, did = did }))
        WC.push()
    end

    function K.cellInit(btn, col)
        K.cells[col] = btn
        if col == K.COL.use and K.armed then
            btn:SetAttribute("type", "toy"); btn:SetAttribute("toy", K.armed)
        else
            btn:SetAttribute("type", nil); btn:SetAttribute("toy", nil)
        end
    end

    -- the use cell armed with toy [id] (nil = disarmed); out of a fight only (a secure attribute)
    function K.armToy(id)
        if K.inCombat() then return false end
        local btn = K.cells[K.COL.use]
        K.armed = id
        if btn then
            if id then btn:SetAttribute("type", "toy"); btn:SetAttribute("toy", id)
            else btn:SetAttribute("type", nil); btn:SetAttribute("toy", nil) end
        end
        return true
    end

    function K.ensureRow()
        local pad = WC.pad
        if not (type(pad) == "table" and type(pad.secureRow) == "function") then return false end
        if not (pad.rows and pad.rows[K.ROW]) then
            if K.inCombat() then return false end
            local ok, row = pcall(pad.secureRow, K.ROW, K.NCOLS, K.cellInit, K.onCell, { onPress = true, share = K.SHARE })
            if not (ok and type(row) == "number") then return false end
        end
        if type(pad.lease) == "function" then pcall(pad.lease, K.ROW) end
        K.dirty.keys, K.dirty.door = true, true
        return true
    end

    function K.collect_keys()
        local pad = WC.pad
        local made = type(pad) == "table" and pad.rows and pad.rows[K.ROW]
        if not made then return { row = K.ROW, on = false } end
        local on = type(pad.holds) ~= "function" or pad.holds(K.ROW) == true
        return { row = K.ROW, on = on, cols = K.COL }
    end
    function K.collect_sel()
        local s = K.sel
        if not s then return false end
        return { k = s.k, id = s.id, armed = K.armed }
    end

    -- the list a pick names, as last sent
    function K.listOf(k)
        if k == "m" then return type(K.cache.m) == "table" and K.cache.m or nil end
        if k == "p" then return type(K.cache.p) == "table" and K.cache.p or nil end
        if k == "t" then local t = K.cache.t; return type(t) == "table" and t.l or nil end
    end

    function K.pick(k, i)
        local l = K.listOf(k)
        local e = l and l[i]
        if not e then K.sel = nil; K.armToy(nil); K.mark("sel"); return K.ack("pick", nil, false, "gone") end
        local id = k == "p" and e.g or e.id
        K.sel = { k = k, id = id }
        K.armToy(k == "t" and e.h and id or nil)
        K.dirty.sel = true
        if K.emit() then WC.push() end
        return K.ack("pick", id, true, (k == "t" and K.armed ~= id) and (K.inCombat() and "combat" or "not collected") or nil)
    end

    function K.summon()
        local s = K.sel
        if not s then return K.ack("sum", nil, false, "nothing picked") end
        if K.inCombat() then return K.ack("sum", s.id, false, "combat") end
        if s.k == "m" then
            local okI, _, _, _, active = CALL(C_MountJournal.GetMountInfoByID, s.id)
            if okI and P(active) == true then CALL(C_MountJournal.Dismiss); K.mark("ms"); return K.ack("sum", s.id, true, nil, "dismiss") end
            local okU, usable, err = CALL(C_MountJournal.GetMountUsabilityByID, s.id, true)
            if okU and P(usable) == false then return K.ack("sum", s.id, false, K.clean(err) or "refused") end
            CALL(C_MountJournal.SummonByID, s.id)
            K.mark("ms")
            return K.ack("sum", s.id, true, nil, "summon")
        elseif s.k == "p" then
            local okS, cur = CALL(C_PetJournal.GetSummonedPetGUID)
            if okS and P(cur) == s.id then
                if type(C_PetJournal.DismissSummonedPet) == "function" then CALL(C_PetJournal.DismissSummonedPet, s.id)
                else CALL(C_PetJournal.SummonPetByGUID, s.id) end         -- the game's own toggle
                K.mark("ps")
                return K.ack("sum", s.id, true, nil, "dismiss")
            end
            local okI, can, _, why = CALL(C_PetJournal.GetPetSummonInfo, s.id)
            if okI and P(can) == false then return K.ack("sum", s.id, false, K.clean(why) or "refused") end
            CALL(C_PetJournal.SummonPetByGUID, s.id)
            K.mark("ps")
            return K.ack("sum", s.id, true, nil, "summon")
        end
        return K.ack("sum", s.id, false, "not a mount or pet")
    end

    function K.random()
        if K.inCombat() then return K.ack("rnd", 0, false, "combat") end
        CALL(C_MountJournal.SummonByID, 0)            -- the game's own "summon random favorite mount" (its window's button)
        K.mark("ms")
        return K.ack("rnd", 0, true, nil, "summon")
    end

    -- co3: the game's own "summon random favorite pet" (its pet journal's button: SummonRandomPet with allPets false); refused in a
    -- fight as Summon is, and while the journal is locked (the game's own refusal)
    function K.randomPet()
        if K.inCombat() then return K.ack("rp", 0, false, "combat") end
        local okU, ul = CALL(C_PetJournal.IsJournalUnlocked)
        if not (okU and P(ul) == true) then return K.ack("rp", 0, false, "locked") end
        CALL(C_PetJournal.SummonRandomPet, false)
        K.mark("ps")
        return K.ack("rp", 0, true, nil, "summon")
    end

    function K.favorite()
        local s = K.sel
        if not s then return K.ack("fav", nil, false, "nothing picked") end
        if K.inCombat() then return K.ack("fav", s.id, false, "combat") end
        if s.k == "m" then
            -- the game favorites by the DISPLAYED index (its window's list, after its own filter): found, never guessed
            local n = TN(function() return C_MountJournal.GetNumDisplayedMounts() end) or 0
            for i = 1, n do
                if TN(function() return C_MountJournal.GetDisplayedMountID(i) end) == s.id then
                    local okF, isFav, canFav = CALL(C_MountJournal.GetIsFavorite, i)
                    if not okF or P(canFav) == false then return K.ack("fav", s.id, false, "cannot") end
                    CALL(C_MountJournal.SetIsFavorite, i, P(isFav) ~= true)
                    K.mark("m")
                    return K.ack("fav", s.id, true, nil, P(isFav) == true and "off" or "on")
                end
            end
            return K.ack("fav", s.id, false, "filtered")
        elseif s.k == "p" then
            local okU, ul = CALL(C_PetJournal.IsJournalUnlocked)
            if not (okU and P(ul) == true) then return K.ack("fav", s.id, false, "locked") end
            local okI, info = CALL(C_PetJournal.GetPetInfoTableByPetID, s.id)
            local was = okI and type(info) == "table" and P(info.isFavorite) == true
            CALL(C_PetJournal.SetFavorite, s.id, was and 0 or 1)
            K.mark("p")
            return K.ack("fav", s.id, true, nil, was and "off" or "on")
        elseif s.k == "t" then
            local okI, _, _, _, fav = CALL(C_ToyBox.GetToyInfo, s.id)
            local was = okI and P(fav) == true
            CALL(C_ToyBox.SetIsFavorite, s.id, not was)
            K.mark("t")
            return K.ack("fav", s.id, true, nil, was and "off" or "on")
        end
        return K.ack("fav", s.id, false, "unknown")
    end

    -- a tap on a cell of the row (plain cells on the press; the use cell after the game's own toy use, on the release)
    function K.onCell(col)
        local C = K.COL
        if col == C.km or col == C.kp or col == C.kt then
            K.pk = { k = (col == C.km and "m") or (col == C.kp and "p") or "t", step = 1 }
            return
        end
        if col >= C.h0 and col < C.t0 then
            local pk = K.pk
            if pk and pk.step == 1 then pk.h, pk.step = col - C.h0, 2 else K.pk = nil end
            return
        end
        if col >= C.t0 and col < C.o0 then
            local pk = K.pk
            if pk and pk.step == 2 then pk.t, pk.step = col - C.t0, 3 else K.pk = nil end
            return
        end
        if col >= C.o0 and col < C.o0 + 10 then
            local pk = K.pk
            K.pk = nil
            if not (pk and pk.step == 3) then return K.ack("pick", nil, false, "lost tap") end
            return K.pick(pk.k, pk.h * 100 + pk.t * 10 + (col - C.o0) + 1)
        end
        if col == C.sum then return K.summon() end
        if col == C.fav then return K.favorite() end
        if col == C.rnd then return K.random() end
        if col == C.rp then return K.randomPet() end
        if col == C.use then
            K.mark("t")
            return K.ack("use", K.armed, K.armed ~= nil, K.armed == nil and "not armed" or nil)
        end
    end

    -- ---------------------------------------------------------------- events

    if type(WC.pad) == "table" and type(WC.pad.onLayout) == "function" then
        WC.pad.onLayout(function() K.mark("door", "keys") end)          -- a new UI scale moves every cell: the app taps the new place
    end

    K.EVENTS = {
        NEW_MOUNT_ADDED = { "m", "ms" }, MOUNT_JOURNAL_USABILITY_CHANGED = { "ms" }, COMPANION_LEARNED = { "m", "ms", "p", "ps" },
        COMPANION_UNLEARNED = { "m", "ms", "p", "ps" }, COMPANION_UPDATE = { "ms", "ps" }, PLAYER_MOUNT_DISPLAY_CHANGED = { "ms" },
        ZONE_CHANGED = { "ms" }, ZONE_CHANGED_INDOORS = { "ms" }, ZONE_CHANGED_NEW_AREA = { "ms" },
        PET_JOURNAL_LIST_UPDATE = { "p", "ps" }, NEW_PET_ADDED = { "p", "ps" }, PET_JOURNAL_PET_DELETED = { "p", "ps" },
        TOYS_UPDATED = { "t" }, NEW_TOY_ADDED = { "t" }, HEIRLOOMS_UPDATED = { "h" },
        TRANSMOG_COLLECTION_UPDATED = { "a" }, TRANSMOG_COLLECTION_SOURCE_ADDED = { "a" }, PLAYER_EQUIPMENT_CHANGED = { "a" },
        PLAYER_REGEN_DISABLED = { "ms", "ctl" }, PLAYER_REGEN_ENABLED = { "ms", "ps", "ctl" },
        PLAYER_ENTERING_WORLD = { "m", "ms", "p", "ps", "t", "h", "a", "door", "str" },
    }
    K.frame = CreateFrame("Frame")
    K.frame:SetScript("OnEvent", function(_, event)
        local parts = K.EVENTS[event]
        -- co2: a fight starts (the event comes before the lockdown): the toy cell is disarmed now, its pick no longer armed
        if event == "PLAYER_REGEN_DISABLED" then K.armToy(nil); K.dirty.sel = true end
        if event == "PLAYER_REGEN_ENABLED" then
            -- the fight's end: who holds now; a room no longer wanted lets go; one still wanted asks again
            K.syncHeld()
            if not K.ctlr.want and K.ctlr.held then K.release() end
            K.retake()
        end
        if parts then K.mark(unpack(parts)) end
    end)
    K.missing = {}
    for e in pairs(K.EVENTS) do
        local ok, registered = pcall(function() return K.frame:RegisterEvent(e) end)
        if not ok or registered == false then K.missing[#K.missing + 1] = e end
    end
    if #K.missing > 0 then
        table.sort(K.missing)
        pcall(function() WC.send(WC.encode({ type = "cap", collections = K.V, missingEvents = K.missing })) end)
    end

    -- RIDE THE CORE HEARTBEAT (as Character.lua): the light parts every beat, the lists less often (see the header)
    local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
    if type(WC.snapshot) == "function" then
        pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "collections", function(reason)
            if not RIDE[reason] then return end
            K.retake()                                  -- after an NPC window let the capture go, the room asks again (only while wanted)
            if reason == "heartbeat" then
                K.beats = K.beats + 1
                local every = K.ctlr.want and K.HEAVY_EVERY or K.IDLE_EVERY
                if K.beats % every ~= 0 then pcall(K.emit, { ctl = true, door = true, ms = true, ps = true, sel = true, keys = true }) return end
            end
            pcall(K.emit, true)
        end)
    end
end)()
-- ==== COLLECTIONS ROOM END ====

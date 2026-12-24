-- WowCompanion / Chat.lua
-- The CHAT room: mirror the chat log to the bottom screen.
--
-- Chat is the highest-volume thing the addon touches -- the General channel alone can produce
-- several lines a second -- so it is deliberately NOT emitted per message. New lines go into a
-- ring buffer and are flushed on the same throttled cadence as movement. Latency is
-- 48 KiB / rate, so emitting each line separately would cost a pad burst per line for no gain.
--
-- All text goes through S() or isPlain(), because chat carries player-authored strings and, on
-- this build, some unit identity can be secret. A secret reaching the wire would make C_Log
-- refuse the whole line silently.
--
-- THIS FILE OWNS ITS EVENTS, on its own frame, the way Bags.lua does. It used to hand Core.lua a
-- list to register, and two things went wrong there (measured on the Thor, 2026-09-27):
--   * UI_ERROR_MESSAGE never reached the room. Core routes only "CHAT_MSG_*" here and sends
--     everything else to WC.snapshot(), whose action-bar dedupe dropped it.
--   * Core passes a fixed a1..a12. Nothing here may depend on how many arguments that is.
-- WC.CHAT_EVENTS is therefore EMPTY, so Core registers nothing for chat, and WC.collectChat()
-- returns nil, so Core's own chat ticker sends nothing. No Core.lua edit is needed.

local ADDON = ...
local WC = _G.WowCompanion
local S, SN, isPlain = WC.S, WC.SN, WC.isPlain

local CHATV = "chat49"     -- chat49 (issue 754: a reply to a Battle.net whisper went to the character by an ordinary whisper): see WC.bnTell; chat48 (issue 747: a chat link's tooltip stayed empty): an item the game has no data for yet is asked for and read again, the app can ask for the links' tips again (chcmd 4), a crafted item's and a quality item's link opens too: see TIP; chat47 (issues 739 and 734, "bgs errr": in battlegrounds the game hands the chat frame SECRET system-message text; the "No player named" chat filter (WC.notFound.hide, chat25) checked only type(text) == "string" and then indexed it, so it threw "attempt to index local 'text' (a secret string value)" inside the game's own chat frame, for every player, and the game's buff row broke in the same second, blamed on our taint): hide() reads the text through str() first (type, then isPlain, as bounce() always did) and matches inside a pcall; the filter is put in the game's chat frame ONLY while QuestTrail is loaded (at our load, else at QuestTrail's own ADDON_LOADED or the login), because without QuestTrail it never hid anything - so for everyone else none of our code runs in the game's chat frame at all; the whisper post-hook reads its target through str() too. Nothing written, nothing saved; chat46 (issues 716 and 712): 716 - a whisper this add-on sent that the game answers "No player named ..." is told to the app through the chatt op "bounce", and the app marks that whisper's row "Not delivered" (no name on the wire; runtime only); 712 - quest / item links: the app types plain "[Name]" tokens and sendLine swaps each for the game's own link of that name at Send (Bags "Link in Chat" picks, the quest log, the bags, worn gear), sent once inside the player's press; no match keeps the text; chat45 (issue 709: a player hit errors on the loot roll window and the report showed none of them): every Lua error the error-frame hook sees also goes to the app (a "cap" { luaErr = { msg, addon, n } }: the first 200 bytes, the add-on its path names, at most 10 a UI load, as ActionBar's blocked reports); chat44 (a player, 2026-12-15: PC controls changed until DS Forever was disabled; the user's pick "Idle until DS Forever", Safety dr1): chat29's one-time chat style switch and its probe wait for this session's hello (WC.onDriven); chat43 (issue #477, voice typing in Russian): typed chat carries UTF-8. Two prefix cells on the command row (chcmd 2 / 3, plain press cells like 1, no secure action; no new row, the pad is full): the NEXT letter cell (code 32..95) types the byte 0x80 / 0xC0 + its code - 32 instead of its letter, so the app spells another script's character (Cyrillic, Greek, CJK ...) as its UTF-8 bytes. The buffer was always bytes (len / hash over bytes, the limits Lua lengths); a delete now takes the whole last UTF-8 character (its continuation bytes and its lead); any typed pick (delete, clear, 14 / 15, send) drops a prefix still waiting, a spacer (chs 36 / 39) does not; chat42 (the user, 2026-11-16: "There is a little white flash animation that happens whenever someone comes online in battlenet. We need to hit that on the top screen and make something similar on the bottom"): the flash is the toast's own glow (SocialToastTemplate's $parentGlowFrame = frame.glow, UI-Toast-Flair, alphaMode ADD; its animIn fades 0 -> 1 in 0.2 s, 1 -> 0 in 0.5 s, played by AlertFrame_PlayIntroAnimation AFTER the frame's show). That animation drives the glow's alpha itself, so the alpha 0 chat40 gave it (and its vertex alpha) did not hold while it played; the veil now also turns the glow's vertex colour black (an added black adds nothing; no animation touches the colour) and is put back on at the glow's own play (a post-hook); its colour comes back with the rest when a toast is the game's again. Alpha / colour only, as before: never Hide / Show / SetScript / a CVar; chat41 (the user's picks, 2026-11-16: "Red in the last minute" and "Yes, all of them"): every other Battle.net toast BNToastFrame shows is veiled on the top screen too and copied over Home's chat, as online / offline are: friend requests (BN_FRIEND_INVITE_ADDED; BN_FRIEND_INVITE_LIST_INITIALIZED = the pending count), broadcasts (BN_CUSTOM_MESSAGE_CHANGED: the text only when it is a plain string, else none and the app says the friend posted a broadcast), community invites (CLUB_INVITATION_ADDED_FOR_SELF: the community's name when plain) and the community-finder invite (CLUB_FINDER_APPLICANT_INVITE_RECIEVED, bnet.lua's toast 7, which the game shows whatever its toast settings say); each only when the game itself would toast it (its CVars, read only; online / offline / broadcast also only when the game can read the friend, as its toast does), the name as before (the character, else the BattleTag before "#", never the account name), the game's toast time (toastDuration, read only) sent as hold; {type "notice", kind "bnet", t = "on" | "off" | "invite" | "pending" | "bcast" | "club"}. Nothing is accepted or declined: the toast only informs. The countdown's red in the last minute is the app's (the add-on's urgent, as sent since chat21); chat40 (the user, 2026-11-16: "the Bnet friends coming online pop ups should appear over my chat similar to the world refreesh prompt. both of those should be getting hidden from the top screen. the world refresh prompt should have blue text and the ! notice part should be a button to trigger the refresh."): the game's shard-transfer toast (ShardTransferImminentFrame + its minimize button) and the Battle.net online / offline toasts (BNToastFrame, toastType 1 / 2 only) are veiled on the top screen (alpha 0 on the frame and its pieces, the glow's vertex alpha 0, the mouse off out of combat; never Hide / Show / a CVar); a Battle.net friend's login / logout is a `notice` {kind "bnet", who = the character or the BattleTag's name, never the account name} when the game itself would toast it (its CVars, read only); chcmd's new column 1 is the refresh notice's "!": the game's own Refresh now (C_PlayerInteractionManager.ShardTransferConfirm, not protected) on the player's press (run on the press itself, TapPad pad6b onPress: a release-only cell can be lost after a controller press), answered {kind "shard", op "go"}; chat39 THE 11-16 TEST BUILD MERGE: feat/big-layout tagged chat37 as well (the top chat strip in the layout editor), kept on top of chat38; chat37 THE TOP CHAT STRIP IN THE LAYOUT EDITOR (the user, 2026-11-16: "we need to make a way to basically edit the UI locations on the top screen from our UI menu"): the strip (chat13, shown while the chat module types) stands at its own place PLUS the layout's offset (TapPad pad22 WC.lay.get("chat"), dx / dy in 1080-line pixels, per character; no size: it is laid out for the screen), and WC.chatTop.lay is the piece Hub's editor gathers (its anchor the strip's TOP-centre: the bottom-centre stood 16 px under the screen's edge, where no tap can reach, so the strip could not be moved sideways from its own place - the review of 2026-11-16); chat38 THE 1.0.33 TEST BUILD MERGE (code 1475): fix/t16-singles and feat/wk-chat both tagged chat37, both kept (the QuestTrail filter of issue #400 = chat37n, the message-type checklist = chat37c); chat37n (issue #400, 2026-11-16: "The chat is constantly spammed with 'No player named (name) (realm) is currently playing'"; its report: QuestTrail installed until that start): the chat25 filter asked for QuestTrail's mode (WC.qtMode), which the app no longer turns on since QuestTrail was retired as a quest-tracking mode (2026-11-12), so a QuestTrail still installed whispered its offline peers unfiltered again. The filter now needs only QuestTrail loaded; nothing of QuestTrail is touched (a chat filter on the game's system lines, registered as before), and an answer to your own whisper still shows; chat37c (the user, 2026-11-16: "the messages filter should work different, instead of filtering to one message type I want it to open a menu where I can check a radio box for all of the message types that I care about seeing so that I can mix and match my preferences"): the app's filter is a checklist of the game's Chat Settings boxes, so the game's experience, honor and reputation lines are mirrored too (CHAT_MSG_COMBAT_XP_GAIN / _HONOR_GAIN / _FACTION_CHANGE as "xp" / "honor" / "rep", plain sentences) and skill-ups are their own "skill" (were "system"), each in the game's ChatTypeInfo colour on the top-screen chat; nothing else changes and nothing is written; chat36 (issue #29 review: "the new error-frame hook is tried only when Chat.lua loads and at the login probe, so early load errors (Interact.lua) can be missed while eh still reads 'hook'"): the hook is tried again at every ADDON_LOADED (the error frame's own add-on may load after ours), and the probe tells "hooked before Interact.lua ran" (eh hook) from "hooked after it started" (eh late: an Interact load error may be missed) and counts every message the hook saw, anyone's (ehN: 0 with errors on screen = the hooked method is not the one the game calls); chat35 (issue #29, streaming: "WowCompanion has been blocked from an action only available to the Blizzard UI" - SetPreferredGamepadInteractTarget(), after a Lua error opened the game's error frame): the game's error handler is NOT wrapped any more. chat33's wrapper made the game's own handler run inside a WowCompanion function for EVERY Lua error (anyone's), so the error frame it opens took the gamepad UI's focus as our code - the chain #29's reporter traced to the blocked gamepad bar. Our errors are now read with a secure post-hook on the error frame's own method (hooksecurefunc: the game's code stays the game's); the probe's eh says "hook" (caught) or "none" (no such method on this client: errors not caught); chat34 (#183 review): the "ours" probe also says how far Interact.lua ran (istage: none / top / guard / cap / end, Interact i153) and its version, and whether the error handler is still ours (eh: ours / other / unset), so "loaded, no capture, no errors" is no longer one answer; chat33 (#183, 1.0.25: "Not able to send messages in chat/guild/whisper/party/etc"; its log: every key, type and send answered ok=0, every room's hold "no controller capture", no Interact document in 15 min): the game never ran DS Forever: Interact, so no room could hold the controller and the chat refused all with "the chat is not open". A refusal now says so ("Interact add-on not running"), and one probe per login ("ours") names each DS Forever add-on the game did not load, with the game's reason, and the first Lua errors from our own files (why it did not load is not in that report); chat32: any /command from the composer runs (the secure cell chcmd, armed at the check); chat31: the stand-alone edit box hidden again (BOX_HIDE, the user's pick); chat30: slash commands from the composer (chat prefixes, /w, the game's emotes); chat29: the chat style switch tried again (any value but classic), what it then is reported; chat28: Battle.net whispers mirrored (CHAT_MSG_BN_WHISPER / _INFORM), the sender by character or BattleTag; chat27: the chat style set to Classic once (the user's ruling 2026-11-04); chat26: that only with QuestTrail mode on (WC.qtMode, test61); chat25: "No player named ... is currently playing" kept out while QuestTrail is loaded (WC.notFound); chat24: the edit box's hiding OFF again (BOX_HIDE), its report kept; chat23: it hid the edit box that stands on its own (b-top-chat-bar)
local MAX_KEEP = 60          -- ring buffer depth; every document re-sends the whole ring
local ring, ringN = {}, 0
local dirty = false

-- The ring restarts at 1 on every /reload, so a line number alone does not identify a line.
-- The app keeps its own history and appends by (s, i); a new s tells it the numbering restarted.
local session = SN(function() return time() end) or math.floor(GetTime())

-- chat33 (#183): THE FIRST LUA ERRORS FROM OUR OWN FILES, kept for the login's "ours" probe (below). Only messages naming a WowCompanion
-- file are kept, three at most, 300 bytes each; nothing is saved.
-- chat35 (issue #29): the game's error handler is never replaced or wrapped. A wrapper ran the game's own handler - and the error frame
-- it opens, which takes the gamepad UI's focus - as OUR code, and the gamepad bar's SetPreferredGamepadInteractTarget() was blocked from
-- then on. Instead a secure post-hook (hooksecurefunc) on the error frame's own method sees each message after the game handled it.
WC.ourErrors = WC.ourErrors or {}
local ehHook       -- chat35: the error frame's method we hook ("OnError" ...), nil = not hooked (yet)
local ehLate       -- chat36: true = hooked only after Interact.lua had started (WC.interactStage set), so its load errors may be missed
local ehN = 0      -- chat36: messages the hook saw, anyone's
-- chat45 (issue 709: errors on the loot roll window, and the report's log had rolled past them): EVERY Lua error the hook sees (anyone's:
-- the game's own roll frame broke there) also goes to the app as one capped "cap" document, which logs it (WCLUAERR) and keeps it for the
-- whole game run. The first 200 bytes of the message and the add-on its file path names ("Blizzard_..." for the game's own); at most
-- luaErr.CAP a UI load (ActionBar onBlocked's rule: a storm must not become a flush storm); never while one is being sent (no loop).
-- (one chunk local: this file is near Lua's 200)
local luaErr = { CAP = 10, n = 0, busy = false }
function luaErr.addon(msg)
    return msg:match("[Aa]dd[Oo]ns[/\\]([%w_%-%.]+)[/\\]") or msg:match("(Blizzard_[%w_]+)") or "?"
end
function luaErr.send(msg)
    if luaErr.busy or luaErr.n >= luaErr.CAP or type(msg) ~= "string" or not isPlain(msg) then return end
    luaErr.n = luaErr.n + 1
    luaErr.busy = true
    pcall(function()
        WC.emit({ type = "cap", luaErr = { msg = msg:sub(1, 200), addon = luaErr.addon(msg):sub(1, 60), n = luaErr.n, v = CHATV } })
    end)
    luaErr.busy = false
end
local function keepError(_, msg)
    ehN = ehN + 1
    pcall(function()
        local e = WC.ourErrors
        if #e < 3 and type(msg) == "string" and isPlain(msg) and msg:find("WowCompanion", 1, true) then e[#e + 1] = msg:sub(1, 300) end
    end)
    pcall(luaErr.send, msg)
end
local function hookErrors()
    if ehHook then return end
    local fr = rawget(_G, "ScriptErrorsFrame")
    if type(fr) ~= "table" or type(hooksecurefunc) ~= "function" then return end
    for _, m in ipairs({ "OnError", "DisplayMessage", "DisplayMessageInternal" }) do
        local okM, fn = pcall(function() return fr[m] end)
        if okM and type(fn) == "function" then
            if pcall(hooksecurefunc, fr, m, keepError) then ehHook = m; ehLate = WC.interactStage ~= nil end
            return
        end
    end
end
pcall(hookErrors)

-- event -> the short channel tag the room displays
local CHANNELS = {
    CHAT_MSG_SAY = "say",
    CHAT_MSG_YELL = "yell",
    CHAT_MSG_PARTY = "party",
    CHAT_MSG_PARTY_LEADER = "party",
    CHAT_MSG_RAID = "raid",
    CHAT_MSG_RAID_LEADER = "raid",
    CHAT_MSG_RAID_WARNING = "raid",
    CHAT_MSG_INSTANCE_CHAT = "party",
    CHAT_MSG_INSTANCE_CHAT_LEADER = "party",
    CHAT_MSG_GUILD = "guild",
    CHAT_MSG_OFFICER = "officer",
    CHAT_MSG_WHISPER = "whisper",
    CHAT_MSG_WHISPER_INFORM = "whisper",
    -- chat28 (the user, 2026-11-04: "someone whispered me and I cant see it at all"): Forever's friends are Battle.net / title friends,
    -- whose whispers come as BN whispers, never registered before
    CHAT_MSG_BN_WHISPER = "whisper",
    CHAT_MSG_BN_WHISPER_INFORM = "whisper",
    CHAT_MSG_CHANNEL = "channel",
    CHAT_MSG_EMOTE = "emote",
    CHAT_MSG_TEXT_EMOTE = "emote",
    CHAT_MSG_SYSTEM = "system",
    CHAT_MSG_LOOT = "loot",
    CHAT_MSG_MONEY = "money",               -- chat17: money and currency in the game's own colours (UI Art: ChatTypeInfo)
    CHAT_MSG_CURRENCY = "currency",
    CHAT_MSG_SKILL = "skill",               -- chat37: its own box in the app's checklist (the game's Skill-ups)
    -- chat37 (the user's checklist, 2026-11-16): the game's Combat group of chat messages, each its own box
    CHAT_MSG_COMBAT_XP_GAIN = "xp",
    CHAT_MSG_COMBAT_HONOR_GAIN = "honor",
    CHAT_MSG_COMBAT_FACTION_CHANGE = "rep",
    -- what NPCs say: quest givers, bosses, the guard who answers a question
    CHAT_MSG_MONSTER_SAY = "npc",
    CHAT_MSG_MONSTER_YELL = "npc",
    CHAT_MSG_MONSTER_EMOTE = "npc",
    CHAT_MSG_MONSTER_WHISPER = "npc",
    CHAT_MSG_MONSTER_PARTY = "npc",
    -- The game's own red UI errors ("You have no target", "Not enough mana", "Out of range").
    -- On a second screen these are genuinely useful -- they are the feedback you miss when
    -- you are looking down -- AND they make the CAST room self-verifying: if a tap fires a
    -- keybind and the cast fails, the reason appears here instead of vanishing on the top
    -- screen after three seconds.
    UI_ERROR_MESSAGE = "error",
    -- the yellow ones: objective progress, "Discovered: ...", and the like
    UI_INFO_MESSAGE = "info",
    -- CHAT_MSG_TRADESKILLS deliberately NOT registered: it is other players' crafting
    -- ("X creates Linen Bandage"), which completely drowned real conversation in testing.
}

-- How the room should print a row. Default is "who: text".
--   plain = the text is already a whole sentence ("Bob waves at you.", "You receive loot: ...")
--   emote = "who text" with no colon ("Bob dances around")
local STYLE = {
    CHAT_MSG_TEXT_EMOTE = "plain", CHAT_MSG_SYSTEM = "plain", CHAT_MSG_SKILL = "plain",
    CHAT_MSG_LOOT = "plain", CHAT_MSG_MONEY = "plain", CHAT_MSG_CURRENCY = "plain", CHAT_MSG_MONSTER_EMOTE = "plain",
    CHAT_MSG_COMBAT_XP_GAIN = "plain", CHAT_MSG_COMBAT_HONOR_GAIN = "plain", CHAT_MSG_COMBAT_FACTION_CHANGE = "plain",
    UI_ERROR_MESSAGE = "plain", UI_INFO_MESSAGE = "plain",
    CHAT_MSG_EMOTE = "emote",
}

-- Core.lua reads this list to register chat events on ITS frame. Empty on purpose: see the top.
WC.CHAT_EVENTS = {}

-- Strip WoW's inline markup so the bottom screen renders readable text rather than escape
-- soup: |cAARRGGBB ... |r colour spans, |Hitem:...|h[Name]|h hyperlinks, |T...|t textures.
local function clean(s)
    if type(s) ~= "string" then return s end
    local ok, out = pcall(function()
        local t = s
        t = t:gsub("|c%x%x%x%x%x%x%x%x", "")
        -- This client also uses the NEWER named-colour form, e.g. "|cnIQ1:[Iron Shield]|r"
        -- for item-quality colours. The old 8-hex pattern does not match it, so item links in
        -- Trade chat were rendering as "WTS |cnIQ1:[Iron Shield".
        t = t:gsub("|cn[%w_]+:", "")
        t = t:gsub("|r", "")
        t = t:gsub("|H.-|h(.-)|h", "%1")
        t = t:gsub("|T.-|t", "")
        t = t:gsub("|A.-|a", "")
        t = t:gsub("|K.-|k", "")
        t = t:gsub("|n", " ")
        t = t:gsub("||", "|")
        return t
    end)
    return ok and out or s
end

-- THE LINKS IN A LINE (the user's Chat rework, 2026-10-07: "the ability to view various things linked in chat when selecting
-- a message"; first round, the user's pick: items, spells, quests and players). [clean] keeps only a link's shown name, so the
-- links are read from the raw text first: |H<kind>:<payload>|h[<name>]|h. Each becomes { k = kind, id = the first number, n =
-- the name as shown (no brackets), p = the inner payload for items and spells (the tooltip key), the name for a player }.
-- At most LINK_MAX a line (Trade spam), payloads longer than LINK_LEN dropped. Only plain strings (a secret text never gets here).
local LINK_KINDS = { item = true, spell = true, quest = true, player = true }
local LINK_MAX, LINK_LEN = 8, 160

-- THE LINKS' OWN COLOURS (chat16; the user: "the links in chat should have the different colors like they normally do"). The game
-- colours a link by the code just before it: |cAARRGGBB, or a NAMED colour |cnNAME: (an item's quality: IQ0 .. IQ8, or one of
-- the game's colour objects). A link with no code gets its kind's usual colour; one the game leaves plain stays the line's.
local KIND_HEX = { item = "ffffff", spell = "71d5ff", quest = "ffff00", achievement = "ffff00", currency = "00aaff",
                   trade = "ffd000", enchant = "ffd000", talent = "4e96f7", instancelock = "ff8000" }
local function namedHex(name)
    local q = tonumber(name:match("^IQ(%d+)$"))
    if q then
        if type(C_Item) == "table" and type(C_Item.GetItemQualityColor) == "function" then
            local ok, _, _, _, hex = pcall(C_Item.GetItemQualityColor, q)
            if ok and type(hex) == "string" and #hex >= 6 then return hex:sub(-6):lower() end
        end
        local c = type(ITEM_QUALITY_COLORS) == "table" and ITEM_QUALITY_COLORS[q]
        if type(c) == "table" and type(c.hex) == "string" then return c.hex:sub(-6):lower() end
        return nil
    end
    local g = _G[name]
    if type(g) == "table" and type(g.GenerateHexColor) == "function" then
        local ok, hex = pcall(g.GenerateHexColor, g)
        if ok and type(hex) == "string" and #hex >= 6 then return hex:sub(-6):lower() end
    end
    return nil
end

-- returns links (the ones a line's cursor can open: items, spells, quests, players; with their colour) and lc (EVERY link's
-- name and colour, in order, for drawing the line as the game draws it)
local function linksOf(raw)
    if type(raw) ~= "string" or not raw:find("|H", 1, true) then return nil, nil end
    local ok, out, lc = pcall(function()
        local list, colours = {}, {}
        local pos = 1
        while #colours < LINK_MAX do
            local s, e, payload, shown = raw:find("|H([^|]+)|h(.-)|h", pos)
            if not s then break end
            pos = e + 1
            local before = raw:sub(math.max(1, s - 64), s - 1)
            local hex = before:match("|c%x%x(%x%x%x%x%x%x)$")
            if not hex then
                local nm = before:match("|cn([%w_]+):$")
                if nm then hex = namedHex(nm) end
            end
            local kind = payload:match("^(%a+):")
            hex = hex and hex:lower() or (kind and KIND_HEX[kind]) or nil
            local name = clean(shown)                               -- as the line's text has it: a quality icon left in was never found there
            name = name:match("^%[(.*)%]$") or name
            if hex and name ~= "" then colours[#colours + 1] = { n = name, c = hex } end
            if kind and LINK_KINDS[kind] and #payload <= LINK_LEN and #list < LINK_MAX then
                local l = { k = kind, n = name, c = hex }
                if kind == "player" then
                    l.p = payload:match("^player:([^:]+)")
                else
                    l.id = tonumber(payload:match("^%a+:(%-?%d+)"))
                    l.p = payload                                   -- the tooltip key (WC.tipOf "link <payload>")
                end
                if (kind == "player" and l.p) or l.id then list[#list + 1] = l end    -- an item / spell / quest needs its id
            end
        end
        return #list > 0 and list or nil, #colours > 0 and colours or nil
    end)
    if not ok then return nil, nil end
    return out, lc
end

-- Varargs with their real count. {...} loses trailing nils and #t is undefined across holes,
-- and chat events are full of nils.
local function pack(...) return { n = select("#", ...), ... } end

-- type() is safe on a secret; every other operation on one throws. So: type first, then
-- isPlain, and only then compare or index.
local function str(v) return type(v) == "string" and isPlain(v) and v or nil end
local function num(v) return type(v) == "number" and isPlain(v) and v or nil end

local function isPlayerGUID(v)
    local s = str(v)
    return s ~= nil and s:sub(1, 7) == "Player-"
end

-- CHAT_MSG_* ARGUMENT ORDER, as documented for the retail lineage:
--   1 text · 2 sender · 3 language · 4 channelName ("2. Trade - City") · 5 target · 6 flags
--   7 zoneChannelID · 8 channelIndex · 9 channelBaseName · 10 languageID · 11 lineID · 12 guid
-- The first version read the channel index from 7 and the guid from 11. It got the zone channel
-- id (LookingForGroup = 26, not 4) and a line number, so it never asked for a class: 0 of 34
-- lines on the Thor carried one. Rather than trust a position twice:
--   * the guid is whichever argument LOOKS like a player guid, 12 first;
--   * the channel number is the one printed in the channel's own name, then argument 8.
-- reportArgs() puts what the event really carried on the wire, once per event name.
local function findGuid(a)
    if isPlayerGUID(a[12]) then return a[12], 12 end
    for i = 1, a.n do
        if isPlayerGUID(a[i]) then return a[i], i end
    end
    return nil, 0
end

local function channelIndex(a, chan)
    if chan then
        local n = tonumber(chan:match("^(%d+)%."))
        if n then return n end
    end
    local n = num(a[8])
    if n and n > 0 then return n end      -- say, whisper, system: argument 8 is 0
    return nil
end

local reported = {}
local function reportArgs(event, a, guidAt)
    if reported[event] then return end
    reported[event] = true
    local types = {}
    for i = 1, a.n do
        types[i] = type(a[i]) .. (isPlain(a[i]) and "" or "!")     -- "!" = secret
    end
    -- no push: it rides out with the chat document this same event produces
    WC.send(WC.encode({ type = "cap", probe = "chatargs", v = CHATV, event = event,
                        count = a.n, types = types, guidAt = guidAt }))
end

-- One-shot raw-arg dump, by hand. /wcargs arms it; the next chat line's arguments are sent
-- with their values (first 42 characters), which reportArgs() deliberately leaves out.
local dumpNext = false
SLASH_WCARGS1 = "/wcargs"
SlashCmdList["WCARGS"] = function()
    dumpNext = true
    if DEFAULT_CHAT_FRAME then
        DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r armed: next chat line's raw args will be dumped")
    end
end

local function dumpArgs(event, a)
    local args = {}
    for i = 1, a.n do
        local v = a[i]
        local shown = "?"
        if isPlain(v) then shown = tostring(v):sub(1, 42) end
        args[#args + 1] = { i = i, ty = type(v), v = shown }
    end
    WC.emit({ type = "cap", probe = "chatargs", v = CHATV, event = event, count = a.n, args = args })
end

-- sender's class, for the class-coloured name. A class never changes, so ask once per guid.
local classOf, classN = {}, 0
local function classFor(guid)
    local known = classOf[guid]
    if known ~= nil then return known or nil end
    local r = pack(pcall(GetPlayerInfoByGUID, guid))
    -- r[1] = pcall ok, r[2] = localised class, r[3] = ENGLISH class ("PRIEST")
    local cls = r[1] and str(r[3]) or nil
    if cls == "" then cls = nil end
    -- The client may not know a sender yet; only a real answer is remembered.
    if cls then
        if classN >= 400 then classOf, classN = {}, 0 end
        classOf[guid] = cls
        classN = classN + 1
    end
    return cls
end

local myGuid = nil
local function isMe(guid)
    if not myGuid then
        local ok, g = pcall(UnitGUID, "player")
        myGuid = ok and str(g) or nil
    end
    return myGuid ~= nil and guid == myGuid
end

local wantTips          -- the links' tooltips, further down
local topRefresh        -- the chat on the top screen, further down
local function add(row)
    if row.links and wantTips then wantTips(row.links) end
    ringN = ringN + 1
    row.i = ringN
    row.t = GetTime()
    local ok, hm = pcall(date, "%H:%M")         -- the wall clock, for the room's time marks
    row.hm = ok and str(hm) or nil
    ring[(ringN - 1) % MAX_KEEP + 1] = row
    dirty = true
    if topRefresh then topRefresh() end
end

-- The red and yellow screen-centre messages. Holding a button down repeats "Out of range" many
-- times a second, so an identical message inside 3 s is one row, not twenty.
local lastUi = { text = nil, at = 0 }
local function onUiMessage(event, a)
    -- (messageType, message): the text is the second argument; take the first string otherwise
    local text = str(a[2])
    if not text then
        for i = 1, a.n do
            text = str(a[i])
            if text then break end
        end
    end
    if not text or text == "" then return end
    text = clean(text)
    local now = GetTime()
    if text == lastUi.text and now - lastUi.at < 3 then return end
    lastUi.text, lastUi.at = text, now
    add({ ch = CHANNELS[event], text = text, style = "plain" })
end

-- WHERE THE PLAYER CAN TALK. The room's channel row offers only what can be used right now
-- (user ruling 2026-09-27: no Guild for a player in no guild, no Party for a player alone).
local function yes(fn)
    if type(fn) ~= "function" then return false end
    local ok, v = pcall(function() return fn() == true end)
    return ok and v == true
end

-- the channels the player has joined (General, Trade, LocalDefense, LookingForGroup, custom ones): GetChannelList gives
-- id, name, disabled for each (id, name on clients that give pairs)
local function chans()
    if type(GetChannelList) ~= "function" then return nil end
    local ok, t = pcall(function() return { GetChannelList() } end)
    if not ok or type(t) ~= "table" or #t == 0 then return nil end
    local step = (type(t[3]) == "number") and 2 or 3
    local out = {}
    for k = 1, #t, step do
        local id, name = num(t[k]), str(t[k + 1])
        if id and name and not (step == 3 and t[k + 2] == true) then out[#out + 1] = { i = id, n = name } end
    end
    return #out > 0 and out or nil
end

local function talk()
    return { guild = yes(IsInGuild), party = yes(IsInGroup), raid = yes(IsInRaid), chans = chans() }
end

local lastTalk = nil
local function talkChanged()
    local key = WC.encode(talk())
    if key == lastTalk then return false end
    lastTalk = key
    return true
end

-- joining or leaving a guild or a group sends a document even when nobody has spoken
local STATE_EVENTS = { PLAYER_GUILD_UPDATE = true, GROUP_ROSTER_UPDATE = true, PLAYER_ENTERING_WORLD = true,
                       CHANNEL_UI_UPDATE = true, ZONE_CHANGED_NEW_AREA = true }      -- chat16: a city's channels come and go
local BLOCKED_EVENTS = { ADDON_ACTION_BLOCKED = true, ADDON_ACTION_FORBIDDEN = true }

-- test60 (the user: "when I log in it's randomly telling me in chat 'no player named <name> is online'"): QuestTrail's Shared Trail
-- whispers its peers (add-on messages, WHISPER); one gone offline answers with the game's ERR_CHAT_PLAYER_NOT_FOUND_S. QuestTrail keeps
-- out the ones it can tie to its own whispers, not all. While QuestTrail is loaded, those lines are kept out of both chats (this one and,
-- by a chat filter, the game's), unless the player whispered that name themselves in the last 2 minutes. Runtime only: nothing saved.
WC.notFound = { own = {} }
do
    local g = rawget(_G, "ERR_CHAT_PLAYER_NOT_FOUND_S")       -- the game's own words, localised
    if type(g) == "string" then
        WC.notFound.pat = "^" .. g:gsub("([%(%)%.%%%+%-%*%?%[%]%^%$])", "%%%1"):gsub("%%%%s", "(.+)") .. "$"
    end
end
function WC.notFound.key(name) name = str(name); return name and (name:match("^[^-]+") or name):lower() or nil end
-- issue 716: the last whisper THIS add-on sent (sendLine: the composer, a preset, /w, Reply), so the game's "No player named ..." answer
-- to it is told to the app (op "bounce") and its row shows whatever the app's checklist says. Runtime only: nothing saved, nothing written.
local BOUNCE_S = 5
function WC.notFound.sent(target)
    if type(GetTime) ~= "function" then return end
    local k = WC.notFound.key(target)
    WC.notFound.last = k and { k = k, at = GetTime() } or nil
end
function WC.notFound.bounce(text)
    local nf = WC.notFound
    local l = nf.last
    text = str(text)
    if not l or not nf.pat or not text then return false end
    local ok, who = pcall(string.match, text, nf.pat)
    if not ok or not who or nf.key(who) ~= l.k then return false end
    nf.last = nil                                  -- one answer per send
    return type(GetTime) == "function" and GetTime() - l.at <= BOUNCE_S
end
function WC.notFound.qt()
    -- chat37 (#400): QuestTrail loaded is enough. test61 kept this to the app's QuestTrail mode, which is retired (never on again)
    local f = type(C_AddOns) == "table" and C_AddOns.IsAddOnLoaded
    if type(f) ~= "function" then f = rawget(_G, "IsAddOnLoaded") end
    if type(f) ~= "function" then return false end
    local ok, r = pcall(f, "QuestTrail")
    return ok and r and true or false
end
-- chat47 (issues 739 / 734, battlegrounds): the game hands secret system lines there. type() says "string" for a secret and indexing one
-- throws, so the text goes through str() (type, then isPlain) before anything touches it, as bounce() does; QuestTrail is asked first
-- (without it this never hides anything, so no string work at all), and the match itself runs in a pcall.
function WC.notFound.hide(text)
    local nf = WC.notFound
    text = str(text)
    if not nf.pat or not text or not nf.qt() then return false end
    local ok, who = pcall(string.match, text, nf.pat)
    if not ok or not who then return false end
    local at = nf.own[nf.key(who)]
    if at and type(GetTime) == "function" and GetTime() - at < 120 then return false end   -- the player's own whisper: its answer kept
    return true
end
-- chat47 (issues 739 / 734): the filter goes into the game's chat frame only while QuestTrail is loaded. Without QuestTrail hide() never
-- hides a line, yet the filter ran inside the game's own chat code for every system line, for every player - and in a battleground that
-- (insecure) call into a secret line is what threw and left the game's chat execution tainted. QuestTrail cannot unload without a
-- /reload, so once in is in for the session; it is tried at our load, at every ADDON_LOADED (QuestTrail may load after us) and at the
-- login. Our own chat document (onChatEvent) still asks hide() itself, which is safe on any line.
function WC.notFound.join()
    local nf = WC.notFound
    if nf.joined or not nf.qt() then return end
    local add = rawget(_G, "ChatFrame_AddMessageEventFilter")
    if type(add) ~= "function" then return end
    if pcall(add, "CHAT_MSG_SYSTEM", function(_, _, text)
        local ok, r = pcall(nf.hide, text)
        return ok and r == true
    end) then nf.joined = true end
end
do
    local function own(_, chatType, _, target)
        local k = chatType == "WHISPER" and WC.notFound.key(target) or nil
        if k and type(GetTime) == "function" then WC.notFound.own[k] = GetTime() end
    end
    if type(hooksecurefunc) == "function" then
        if type(rawget(_G, "SendChatMessage")) == "function" then pcall(hooksecurefunc, "SendChatMessage", own) end
        if type(C_ChatInfo) == "table" and type(C_ChatInfo.SendChatMessage) == "function" then pcall(hooksecurefunc, C_ChatInfo, "SendChatMessage", own) end
    end
    pcall(WC.notFound.join)
end

-- chat49 (issue 754): A REPLY TO A BATTLE.NET WHISPER STAYS ONE. Each friend who whispers (or is whispered) that way gets a KEY for the
-- app's rows (`bn`) and for the whisper target ("bn:<key>", spelt as any name is): the hash of their BattleTag, never the tag itself, so
-- it outlives a /reload and a client restart, which the game's own account id does not. No tag readable = this load's number for the id.
-- The send is C_BattleNet.SendWhisper(account id, text), the call the game's own chat box makes, inside the same press as
-- SendChatMessage. The names in the rows are for reading only. Session memory: nothing saved, nothing written.
WC.bnTell = { ids = {}, last = nil, sent = nil }
function WC.bnTell.tagKey(info)
    local tag = type(info) == "table" and str(info.battleTag) or nil
    return tag and tag ~= "" and not tag:find("|K", 1, true) and tostring(WC.chatHash(tag)) or nil
end
function WC.bnTell.info(id)
    local ok, info = pcall(function() return C_BattleNet.GetAccountInfoByID(id) end)
    return ok and type(info) == "table" and info or nil
end
-- the friend's key, kept with the id the event gave (a secret id = none: that whisper cannot be answered)
function WC.bnTell.keep(id, info)
    id = num(id)
    if not id then return nil end
    local key = WC.bnTell.tagKey(info) or (tostring(session % 1000000) .. "." .. id)
    WC.bnTell.ids[key] = id
    return key
end
-- a friend's key from their account info (the Social room's Whisper); the id is kept only when no tag names them
function WC.bnTell.key(info)
    return WC.bnTell.tagKey(info) or (type(info) == "table" and WC.bnTell.keep(info.bnetAccountID, info)) or nil
end
-- key -> the account id now: the kept one while its tag still agrees, else the one friend whose tag has this key (nobody or two: nil)
function WC.bnTell.find(key)
    local bt = WC.bnTell
    local id = bt.ids[key]
    if id then
        local k = bt.tagKey(bt.info(id))
        if k == nil or k == key or key:find(".", 1, true) then return id end
    end
    local ok, n = pcall(function() return (BNGetNumFriends()) end)
    local hit = nil
    for i = 1, ok and num(n) or 0 do
        local okA, a = pcall(function() return C_BattleNet.GetFriendAccountInfo(i) end)
        if okA and bt.tagKey(a) == key then
            if hit then return nil end
            hit = num(a.bnetAccountID)
        end
    end
    if hit then bt.ids[key] = hit end
    return hit
end
-- the send: ok, why
function WC.bnTell.send(key, text)
    local bt = WC.bnTell
    local fn = type(C_BattleNet) == "table" and C_BattleNet.SendWhisper or nil
    if type(fn) ~= "function" then return false, "this build cannot send" end
    local id = bt.find(key)
    if not id then return false, "that friend was not found" end
    bt.sent = { id = id, at = GetTime() }            -- before the call: the game may answer inside it
    local ok, went = pcall(fn, id, text)
    if ok and not (isPlain(went) and went == false) then return true end
    bt.sent = nil
    local info = bt.info(id)
    local okO, off = pcall(function() local v = info.gameAccountInfo.isOnline; return isPlain(v) and v == false end)
    if ok and okO and off then return false, "that friend isn't online" end
    return false, "the game refused it"
end
-- CHAT_MSG_BN_WHISPER_PLAYER_OFFLINE: true when it answers the whisper THIS add-on just sent (one answer a send, as notFound.bounce)
function WC.bnTell.offline(id)
    local s = WC.bnTell.sent
    id = num(id)                                     -- 0 = the game left it empty: not known, as a secret one (its own chat reads the name only)
    if not s or (id and id ~= 0 and id ~= s.id) then return false end
    WC.bnTell.sent = nil
    return GetTime() - s.at <= BOUNCE_S
end

local function onChatEvent(event, ...)
    if event == "CHAT_MSG_BN_WHISPER_PLAYER_OFFLINE" then         -- chat49: the app's "Not delivered" note; the game's line stays its own
        if WC.bnTell.offline((select(13, ...))) then
            WC.send(WC.encode({ type = "chatt", v = CHATV, op = "bounce", ok = false, why = "offline" })); WC.push()
        end
        return
    end
    local bounced = event == "CHAT_MSG_SYSTEM" and WC.notFound.bounce((...)) or false     -- issue 716
    if event == "CHAT_MSG_SYSTEM" and not bounced and WC.notFound.hide((...)) then return end
    if STATE_EVENTS[event] then
        if talkChanged() then dirty = true end
        return
    end
    local a = pack(...)
    if dumpNext and event:sub(1, 9) == "CHAT_MSG_" then
        dumpNext = false
        dumpArgs(event, a)
    end
    if event == "UI_ERROR_MESSAGE" or event == "UI_INFO_MESSAGE" then
        return onUiMessage(event, a)
    end

    local guid, guidAt = findGuid(a)
    reportArgs(event, a, guidAt)

    -- A row whose text is secret or missing cannot be shown at all. A secret SENDER only costs
    -- the name, so that row stays.
    local text = str(a[1])
    if not text then return end
    local who = str(a[2])
    if who == "" then who = nil end
    -- chat28: a BN whisper's sender is the account's protected name (a |K escape the bottom screen cannot show): the character they
    -- play, else their BattleTag's name, from the sender's id (arg 13)
    local bnKey = nil
    if event == "CHAT_MSG_BN_WHISPER" or event == "CHAT_MSG_BN_WHISPER_INFORM" then
        local id = SN(function() return a[13] end)
        local info = id and WC.bnTell.info(id)
        bnKey = WC.bnTell.keep(id, info)
        if info then
            local bnChar = str(type(info.gameAccountInfo) == "table" and info.gameAccountInfo.characterName or nil)
            if bnChar == "" then bnChar = nil end
            local tag = str(info.battleTag)
            if tag then tag = tag:match("^[^#]+") end
            who = bnChar or tag or who
        end
        if type(who) == "string" and who:find("|K", 1, true) then who = "Battle.net friend" end
    end
    local chan = str(a[4])
    if chan == "" then chan = nil end

    local links, lc = linksOf(text)
    text = clean(text)
    -- NPC emotes carry the speaker as a placeholder: "%s goes into a frenzy!"
    if event == "CHAT_MSG_MONSTER_EMOTE" and who then
        local ok, out = pcall(function() return (text:gsub("%%s", function() return who end)) end)
        if ok then text = out end
    end

    local row = {
        ch = CHANNELS[event] or "other",
        who = who,
        text = text,
        chan = chan,
        idx = channelIndex(a, chan),
        style = STYLE[event],
        links = links,
        lc = lc,
    }
    if event == "CHAT_MSG_WHISPER_INFORM" or event == "CHAT_MSG_BN_WHISPER_INFORM" then row.dir = "out" end      -- "who" is the recipient
    row.bn = bnKey                                                          -- chat49: a Battle.net whisper, and with whom
    if event == "CHAT_MSG_WHISPER" and who then WC.chatLastTell = who end   -- quick chat's Reply goes here
    -- chat49: Reply goes to the friend's account; a name set after it (a whisper, Quests' Whisper) wins again
    if event == "CHAT_MSG_BN_WHISPER" and bnKey then WC.chatLastTell, WC.bnTell.last = nil, bnKey end
    if guid then
        row.cls = classFor(guid)
        if row.dir ~= "out" and isMe(guid) then row.me = true end
    end
    if bounced then row.bounce = true end        -- issue 716: the answer to the player's own whisper shows whatever the checklist says
    add(row)
    if bounced then
        -- issue 716: the app's "Not delivered" note; no name on the wire (the game's own line above carries it, as every system line)
        pcall(function() WC.send(WC.encode({ type = "chatt", v = CHATV, op = "bounce", ok = false, why = "offline" })); WC.push() end)
    end
end

-- Core.lua still calls these two names. Neither is reached once WC.CHAT_EVENTS is empty, but an
-- older Core.lua may be on the device, so they stay and do the right thing.
function WC.onChat(event, ...) return onChatEvent(event, ...) end
function WC.onChatRaw(event, ...) return onChatEvent(event, ...) end

local function document()
    local out, n = {}, math.min(ringN, MAX_KEEP)
    local start = ringN - n
    for k = 1, n do
        local r = ring[(start + k - 1) % MAX_KEEP + 1]
        if r then out[#out + 1] = r end
    end
    return { type = "chat", chat = { v = CHATV, s = session, n = ringN, lines = out, can = talk() } }
end

--- Core.lua's chat ticker asks for this every second and sends whatever it returns. This file
--- sends its own documents (below), so the answer is always "nothing new".
function WC.collectChat() return nil end
function WC.chatDirty() return dirty end

-- EMIT: at most one document a second, and only when a line arrived.
-- pushThrottled() refuses when another flush happened inside the last 0.2 s and nothing re-arms
-- it, which would strand this document until the 15 s heartbeat. So a send is followed by two
-- more asks, a second apart; an ask with nothing pending is free.
-- ---------------------------------------------------------------- the world-refresh notice (chat21)
-- The user (2026-10-09): "a world notification ... the world is going to refresh in 5 minutes ... make it a notification above
-- my chat in the home". It is the game's SHARD TRANSFER (UI Art, from this build's UI source, Blizzard_StaticPopup_Game
-- GameDialogDefs.lua): the pop-up "SHARD_TRANSFER_IMMINENT_EVENT", its time GetEvictionTimeRemaining(), its words
-- SHARD_TRANSFER_COUNTDOWN_STATIC_POPUP_MESSAGE (minutes, then seconds in the last minute) and SHARD_TRANSFER_ANYTIME at 0;
-- "SHARD_TRANSFER_IMMEDIATE" says SHARD_TRANSFER_NOW. It is not a chat message. This only READS (the time, whether the game's
-- pop-up shows, the game's own strings): nothing is pressed, opened or closed, and nothing is kept (the accessory ruling).
-- Home draws the strip: {type "notice", kind "shard", id, left (s), text, urgent} when it starts, when its wording changes
-- (minutes -> seconds -> "any time" -> "now") and every NOTICE_EVERY s between; {id, ended = true} once when it is gone.
local NOTICE_EVERY = 10
local notice = nil          -- the one running: { id, phase, at }
local noticeN = 0

local function popupShown(which)
    local fn = _G.StaticPopup_Visible
    if type(fn) ~= "function" then return false end
    local ok, v = pcall(fn, which)
    return ok and v ~= nil and v ~= false
end

-- the time left, and whether it could be read at all (a value the game keeps secret is not "nothing left")
local function evictionLeft()
    local fn = _G.GetEvictionTimeRemaining
    if type(fn) ~= "function" then return nil, false end
    local ok, v = pcall(fn)
    if not ok then return nil, false end
    if v == nil then return 0, true end
    v = num(v)
    return v, v ~= nil
end

-- the pop-up's own words, as GameDialogDefs.lua builds them
local function noticeText(left, now)
    if now then return str(_G.SHARD_TRANSFER_NOW) end
    if left <= 0 then return str(_G.SHARD_TRANSFER_ANYTIME) end
    local fmt = str(_G.SHARD_TRANSFER_COUNTDOWN_STATIC_POPUP_MESSAGE)
    if not fmt then return nil end
    local ok, out
    if left < 60 then
        ok, out = pcall(string.format, fmt, math.ceil(left), str(_G.SECONDS) or "seconds")
    else
        ok, out = pcall(string.format, fmt, math.ceil(left / 60), str(_G.MINUTES) or "minutes")
    end
    return ok and str(out) or nil
end

local function noticeTick()
    local left, readable = evictionLeft()
    local now = popupShown("SHARD_TRANSFER_IMMEDIATE")
    local shown = now or popupShown("SHARD_TRANSFER_IMMINENT_EVENT")
    if not readable and not shown then return end          -- nothing to go by: the running one stays as it is
    left = (left and left > 0) and left or 0
    if not (shown or left > 0) then
        if notice then
            WC.emit({ type = "notice", v = CHATV, id = notice.id, kind = "shard", ended = true })
            notice = nil
        end
        return
    end
    local phase = now and "now" or (left <= 0 and "any") or (left < 60 and "sec") or "min"
    local t = GetTime()
    if not notice then
        noticeN = noticeN + 1
        notice = { id = tostring(session) .. "-" .. noticeN }
    end
    if phase == notice.phase and t - notice.at < NOTICE_EVERY then return end
    notice.phase, notice.at = phase, t
    WC.emit({ type = "notice", v = CHATV, id = notice.id, kind = "shard", left = math.ceil(left), urgent = phase ~= "min",
              text = noticeText(left, now) })
end

-- ---------------------------------------------------------------- chat40: the toasts over the top-screen chat, on the bottom screen
-- The user (2026-11-16): "the Bnet friends coming online pop ups should appear over my chat similar to the world refreesh prompt.
-- both of those should be getting hidden from the top screen. the world refresh prompt should have blue text and the ! notice part
-- should be a button to trigger the refresh."
-- THE GAME'S TOASTS (this build's UI source): ShardTransferImminentFrame (+ its ShardTransferImminentMinimizeButton) and BNToastFrame,
-- SocialToastTemplate alert frames over the chat. They are VEILED, never closed: the frame's alpha 0 AND each of its pieces' (the toast's
-- fade-in drives the frame's own alpha, so the pieces keep the picture away; Interact's loot rule), the glow's vertex alpha 0 (it has a
-- fade of its own), and the mouse off out of combat (an invisible toast must not take a click: the BN toast's click whispers, the shard
-- toast's opens the pop-up). Never Hide / Show / SetParent, never a CVar, never a protected frame. The BN toast is veiled only for the
-- toasts this file mirrors (its own field toastType): chat40 online / offline (1 / 2); chat41 every one bnet.lua has (1 .. 7: broadcast,
-- pending and new friend requests, community and community-finder invites), so a toast type the game adds later stays the game's.
-- Nothing is saved: a /reload shows the game's toasts as they were.
local VEIL = { ShardTransferImminentFrame = "shard", ShardTransferImminentMinimizeButton = "shard", BNToastFrame = "bnet" }
local veiled = {}           -- frame -> { pieces = { piece -> its alpha before }, glow = { r, g, b, a }, mouse = bool }
local veilHooked = {}
local veilN = 0             -- toasts veiled since the login (the probe)

local function veilWanted(fr, kind)
    if kind ~= "bnet" then return true end
    local ok, t = pcall(function() return fr.toastType end)
    -- chat41: every toast bnet.lua knows (BN_TOAST_TYPE_ONLINE 1 .. _CLUB_FINDER_INVITATION 7), all mirrored; an unknown one stays the game's
    return ok and type(t) == "number" and t >= 1 and t <= 7
end

local function veil(fr, on)
    local v = veiled[fr]
    if on then
        if not v then
            v = { pieces = {} }
            local okM, m = pcall(function() return fr:IsMouseEnabled() end)
            v.mouse = okM and m or nil
            veiled[fr] = v
            veilN = veilN + 1
        end
        local function dim(p)
            if type(p) ~= "table" or type(p.SetAlpha) ~= "function" then return end
            if v.pieces[p] == nil then
                local okA, a = pcall(function() return p:GetAlpha() end)
                v.pieces[p] = (okA and type(a) == "number") and a or 1
            end
            pcall(p.SetAlpha, p, 0)
        end
        pcall(function() for _, ch in ipairs({ fr:GetChildren() }) do dim(ch) end end)
        pcall(function() for _, rg in ipairs({ fr:GetRegions() }) do dim(rg) end end)
        local g = rawget(fr, "glow")
        if type(g) == "table" and type(g.SetVertexColor) == "function" then
            if not v.glow then
                local okG, r, gg, b, a = pcall(function() return g:GetVertexColor() end)
                v.glow = okG and { r or 1, gg or 1, b or 1, a or 1 } or { 1, 1, 1, 1 }
            end
            -- chat42: black as well as clear: the glow's animIn drives its alpha while it plays (the white flash), never its colour
            pcall(g.SetVertexColor, g, 0, 0, 0, 0)
            pcall(g.SetAlpha, g, 0)
        end
        pcall(fr.SetAlpha, fr, 0)
        if not InCombatLockdown() then pcall(fr.EnableMouse, fr, false) end
        return
    end
    if not v then return end
    veiled[fr] = nil
    for p, a in pairs(v.pieces) do pcall(p.SetAlpha, p, a) end
    local g = rawget(fr, "glow")
    if v.glow and type(g) == "table" then pcall(g.SetVertexColor, g, v.glow[1], v.glow[2], v.glow[3], v.glow[4]) end
    pcall(fr.SetAlpha, fr, 1)
    if v.mouse ~= nil and not InCombatLockdown() then pcall(fr.EnableMouse, fr, v.mouse) end
end

local function veilCheck(fr, kind)
    local okP, prot = pcall(function() return fr:IsProtected() end)
    if okP and prot then return end
    veil(fr, veilWanted(fr, kind))
end

local function veilJoin()
    for name, kind in pairs(VEIL) do
        local fr = not veilHooked[name] and rawget(_G, name) or nil
        if type(fr) == "table" and type(fr.HookScript) == "function" then
            local okP, prot = pcall(function() return fr:IsProtected() end)
            if not (okP and prot) then
                veilHooked[name] = true
                -- a post-hook (HookScript, never SetScript): the game's own show runs, then the veil; the fade-in's start and end too
                pcall(fr.HookScript, fr, "OnShow", function(self) veilCheck(self, kind) end)
                local anim = rawget(fr, "animIn")
                if type(anim) == "table" and type(anim.HookScript) == "function" then
                    pcall(anim.HookScript, anim, "OnPlay", function() veilCheck(fr, kind) end)
                    pcall(anim.HookScript, anim, "OnFinished", function() if veiled[fr] then veil(fr, true) end end)
                end
                -- chat42: the glow's own flash (played after the show, by AlertFrame_PlayIntroAnimation): the veil again at its play
                local g = rawget(fr, "glow")
                local ganim = type(g) == "table" and rawget(g, "animIn") or nil
                if type(ganim) == "table" and type(ganim.HookScript) == "function" then
                    pcall(ganim.HookScript, ganim, "OnPlay", function() if veiled[fr] then veil(fr, true) end end)
                end
                local okS, shown = pcall(function() return fr:IsShown() end)
                if okS and shown then veilCheck(fr, kind) end
            end
        end
    end
end
pcall(veilJoin)

-- THE BATTLE.NET FRIEND NOTICE: the game's BN_FRIEND_ACCOUNT_ONLINE / _OFFLINE (friend id, isCompanionApp), only when the game itself
-- would toast it (its own settings, READ only: showToastWindow and showToastOnline / showToastOffline; a companion-app login is never
-- toasted). The name: the character they play, else their BattleTag's name; never the account name (a protected |K string on this
-- client); none readable = no name (the app says "A friend"). {type "notice", kind "bnet", id, who, bt, on}, once; nothing is kept.
-- chat41 (the user's pick, 2026-11-16: "Yes, all of them"): EVERY toast bnet.lua's BNToastMixin shows, by its own events and settings
-- (BNToastEvents: showToastOnline / Offline / ClubInvitation / Broadcast / FriendRequest, under showToastWindow; the club-finder invite
-- is registered at OnLoad and shown whatever the settings say). t = "on" | "off" (toast 1 / 2), "bcast" (3: who + text, the text only
-- when the API gives a plain string), "pending" (4: n = the count the game formats), "invite" (5: no data), "club" (6 / 7: name = the
-- community's name when plain). As the game's ShowToast: online / offline / broadcast only when the friend can be read (its "don't
-- display a toast if we didn't get the data in time"), a broadcast only with a message ("" = none). hold = the game's toast time
-- (toastDuration, read only; AlertFrame_SetDuration). Information only: nothing is accepted, declined or opened.
local bnN = 0
local function cvarOn(name)
    local fn = (type(C_CVar) == "table" and C_CVar.GetCVarBool) or _G.GetCVarBool
    if type(fn) ~= "function" then return true end
    local ok, v = pcall(fn, name)
    if not ok or v == nil then return true end   -- unreadable: as the game's default (on)
    return v and true or false
end
local function toastHold()
    local fn = (type(C_CVar) == "table" and C_CVar.GetCVar) or _G.GetCVar
    if type(fn) ~= "function" then return nil end
    local ok, v = pcall(fn, "toastDuration")
    if not ok then return nil end
    v = tonumber(str(v) or num(v))
    return (v and v > 0) and v or nil
end
local function bnInfo(id)
    id = num(id)
    if not id then return nil end
    local ok, info = pcall(function() return C_BattleNet.GetAccountInfoByID(id) end)
    return (ok and type(info) == "table") and info or nil
end
local function bnName(info)
    if type(info) ~= "table" then return nil, nil end
    local ch = str(type(info.gameAccountInfo) == "table" and info.gameAccountInfo.characterName or nil)
    if ch and (ch == "" or ch:find("|K", 1, true)) then ch = nil end
    if ch then return ch, nil end
    local tag = str(info.battleTag)
    if tag then tag = tag:match("^[^#]+") end
    if tag and tag ~= "" and not tag:find("|K", 1, true) then return tag, true end
    return nil, nil
end
-- a value the player wrote (a broadcast, a community's name): only a plain string, never a protected one
local function plainText(v)
    v = str(v)
    if not v or v == "" or v:find("|K", 1, true) then return nil end
    return v
end
local function bnEmit(t, fields)
    bnN = bnN + 1
    local d = { type = "notice", v = CHATV, kind = "bnet", id = tostring(session) .. "-bn" .. bnN, t = t, hold = toastHold() }
    for k, v in pairs(fields or {}) do d[k] = v end
    WC.emit(d)
end
-- the setting each event's toast hangs on (bnet.lua BNToastEvents)
local BN_CVAR = {
    BN_FRIEND_ACCOUNT_ONLINE = "showToastOnline", BN_FRIEND_ACCOUNT_OFFLINE = "showToastOffline",
    CLUB_INVITATION_ADDED_FOR_SELF = "showToastClubInvitation", BN_CUSTOM_MESSAGE_CHANGED = "showToastBroadcast",
    BN_FRIEND_INVITE_ADDED = "showToastFriendRequest", BN_FRIEND_INVITE_LIST_INITIALIZED = "showToastFriendRequest",
}
-- bnet.lua's CLUB_FINDER_APPLICANT_INVITE_RECIEVED: a toast for each community that approved the player's application and that the
-- player is not in yet (C_ClubFinder reads only)
local function clubFinderInvites(guids)
    if type(guids) ~= "table" or type(C_ClubFinder) ~= "table" then return end
    local approved = type(Enum) == "table" and type(Enum.PlayerClubRequestStatus) == "table" and Enum.PlayerClubRequestStatus.Approved
    if approved == nil then return end
    for _, guid in ipairs(guids) do
        local okB, belongs = pcall(C_ClubFinder.DoesPlayerBelongToClubFromClubGUID, guid)
        if okB and not belongs then
            local okI, info = pcall(C_ClubFinder.GetRecruitingClubInfoFromFinderGUID, guid)
            if okI and type(info) == "table" then
                local okS, st = pcall(C_ClubFinder.GetPlayerClubApplicationStatus, info.clubFinderGUID)
                if okS and st ~= nil and st == approved then bnEmit("club", { name = plainText(info.name) }) end
            end
        end
    end
end
local function onBnFriend(event, a, b)
    if event == "CLUB_FINDER_APPLICANT_INVITE_RECIEVED" then return clubFinderInvites(a) end
    if not cvarOn("showToastWindow") or not cvarOn(BN_CVAR[event] or "showToastWindow") then return end
    if event == "BN_FRIEND_ACCOUNT_ONLINE" or event == "BN_FRIEND_ACCOUNT_OFFLINE" then
        if b then return end                                   -- isCompanionApp: never toasted
        local info = bnInfo(a)
        if not info then return end                            -- the game's toast needs the friend too
        local on = event == "BN_FRIEND_ACCOUNT_ONLINE"
        local who, bt = bnName(info)
        bnEmit(on and "on" or "off", { who = who, bt = bt, on = on })
    elseif event == "BN_CUSTOM_MESSAGE_CHANGED" then
        if a == nil then return end                            -- the player's own broadcast: no toast
        local info = bnInfo(a)
        if not info then return end
        local okE, empty = pcall(function() return info.customMessage == nil or info.customMessage == "" end)
        if okE and empty then return end                       -- as the game's: no message, no toast
        local who, bt = bnName(info)
        bnEmit("bcast", { who = who, bt = bt, text = plainText(info.customMessage) })
    elseif event == "BN_FRIEND_INVITE_ADDED" then
        bnEmit("invite")
    elseif event == "BN_FRIEND_INVITE_LIST_INITIALIZED" then
        bnEmit("pending", { n = num(a) })
    elseif event == "CLUB_INVITATION_ADDED_FOR_SELF" then
        local okN, name = pcall(function() return a.club.name end)
        bnEmit("club", { name = okN and plainText(name) or nil })
    end
end

-- THE "!" OF THE WORLD-REFRESH NOTICE: the player's press on the bottom screen (Chat's chcmd row, column 1, below) is the game's own
-- "Refresh now" (SHARD_TRANSFER_NOW_BUTTON: C_PlayerInteractionManager.ShardTransferConfirm, the pop-up's button1; not a protected
-- call, no /reload). Only while a world refresh is on; answered {type "notice", kind "shard", op "go", ok, why}.
function WC.shardConfirm()
    local live = notice ~= nil or popupShown("SHARD_TRANSFER_IMMINENT_EVENT") or popupShown("SHARD_TRANSFER_IMMEDIATE")
    local ok, why = false, nil
    local api = type(C_PlayerInteractionManager) == "table" and C_PlayerInteractionManager.ShardTransferConfirm or nil
    if not live then why = "no world refresh"
    elseif type(api) ~= "function" then why = "the game has no refresh"
    else
        ok = pcall(api)
        if not ok then why = "the game refused" end
    end
    WC.emit({ type = "notice", v = CHATV, kind = "shard", id = notice and notice.id or nil, op = "go", ok = ok, why = why })
    return ok
end

local owed = 0
local blockedDue            -- the refusal reporter's counts, further down
local linkTips              -- the links' tooltips, further down
local topCheck              -- the chat on the top screen, further down
C_Timer.NewTicker(1.0, function()
    blockedDue()
    linkTips()
    topCheck()
    pcall(noticeTick)
    pcall(veilJoin)             -- chat40: a toast's add-on that loads late
    if dirty then
        dirty = false
        WC.send(WC.encode(document()))
        owed = 3
    end
    if owed > 0 then
        owed = owed - 1
        WC.pushThrottled()
    end
end)

-- ---------------------------------------------------------------- events

local f = CreateFrame("Frame")
local missing = {}
for e in pairs(CHANNELS) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
for _, set in ipairs({ STATE_EVENTS, BLOCKED_EVENTS, { CHAT_MSG_BN_WHISPER_PLAYER_OFFLINE = true } }) do
    for e in pairs(set) do
        local ok, registered = pcall(function() return f:RegisterEvent(e) end)
        if not ok or registered == false then missing[#missing + 1] = e end
    end
end
table.sort(missing)
pcall(function() f:RegisterEvent("PLAYER_LOGIN") end)
pcall(function() f:RegisterEvent("PLAYER_REGEN_ENABLED") end)
pcall(function() f:RegisterEvent("ADDON_LOADED") end)      -- the hub is an addon of its own
pcall(function() f:RegisterEvent("PLAYER_LOGOUT") end)     -- a /reload too: the top chat's last lines are kept (chat14)
-- chat40: a Battle.net friend's login / logout, for the notice over Home's chat (onBnFriend)
-- chat41: every other Battle.net toast too (onBnFriend)
local BN_EVENTS = { BN_FRIEND_ACCOUNT_ONLINE = true, BN_FRIEND_ACCOUNT_OFFLINE = true, BN_CUSTOM_MESSAGE_CHANGED = true,
                    BN_FRIEND_INVITE_ADDED = true, BN_FRIEND_INVITE_LIST_INITIALIZED = true, CLUB_INVITATION_ADDED_FOR_SELF = true,
                    CLUB_FINDER_APPLICANT_INVITE_RECIEVED = true }
for e in pairs(BN_EVENTS) do pcall(function() f:RegisterEvent(e) end) end

-- RIDE THE CORE HEARTBEAT, the way the Quests feed does. WC.snapshot() emits and schedules its
-- push for the end of the frame; a document sent in this post-hook lands in that same pad
-- burst, so re-sending the ring every 15 s costs nothing extra. It is what refills the room
-- after the app restarts or the log is rotated. Only on reasons that always emit.
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
local riding = false
local function ride()
    if riding or type(WC.snapshot) ~= "function" or type(hooksecurefunc) ~= "function" then return end
    riding = true
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "chat", function(reason)
        if RIDE[reason] then
            dirty = false
            WC.send(WC.encode(document()))
        end
    end)
end

-- WHICH MODIFIER KEYS THE GAME BELIEVES ARE HELD: 1 = Alt, 2 = Ctrl, 4 = Shift, added up. In
-- the load report. On 2026-09-27 a running game stopped taking typed letters and the controller
-- with them, and only a restart cured it; if it happens again, this is the first thing to read.
local function modifiers()
    local n = 0
    if yes(IsAltKeyDown) then n = n + 1 end
    if yes(IsControlKeyDown) then n = n + 2 end
    if yes(IsShiftKeyDown) then n = n + 4 end
    return n
end

-- ---------------------------------------------------------------- closing the box: NOT from here
-- THE GAME LEAVES ITS CHAT BOX OPEN. Measured on the Thor, 2026-09-27, in a healthy instance:
-- after a send the box kept focus for 49 s, and after Esc it emptied the box and kept focus.
-- A focused box puts the controller in "Focus/Unfocus Interface" mode.
--
-- chat5 closed it from here with ClearFocus(), 0.2 s after Esc or Enter. IT WORKED AND IT MUST NOT
-- BE DONE: the box closed and the controller went back to play, and the game at once raised
-- "WowCompanion has been blocked from an action only available to the Blizzard UI", with
-- Disable on the A button. Whatever the game runs when the box loses focus, it ran inside this
-- addon's call and was refused. An addon cannot close this box cleanly. Do not add it back.

-- ---------------------------------------------------------------- sending: NOT from here
-- The composer on the bottom screen sends by TYPED CHAT: the app types the line into the game's
-- own chat box (user ruling 2026-09-28). chat7 took letters as taps on the shared pad and sent
-- them with C_ChatInfo.SendChatMessage. On the Thor every one of those taps took the keyboard
-- away from the bottom screen, and none of them arrived here. It is gone, rows and all.

-- ---------------------------------------------------------------- the game's Chat Style: READ, NEVER WRITTEN
-- chat8-chat19 set the CVar "chatStyle" to Classic at login, so that the game's own chat box closed after the old typed-chat
-- route's Enter. That route is gone (the rework sends from this file, SendChatMessage, and never opens the box), and the
-- setting is the PLAYER'S: the game keeps it for the account, so the PC took the change too. User ruling 2026-10-09: the
-- companion must not change the player's normal setup. chat20 only reports what it is, once per login; nothing here works
-- differently under IM or Classic.
local STYLE_CVAR = "chatStyle"
local styleDone = false

local function styleInfo()
    if type(C_CVar) ~= "table" or type(C_CVar.GetCVarInfo) ~= "function" then return nil end
    -- ok, value, default, ...
    local r = pack(pcall(C_CVar.GetCVarInfo, STYLE_CVAR))
    if not r[1] then return nil end
    return { value = str(r[2]), default = str(r[3]) }
end

local function reportStyle()
    if styleDone then return end
    styleDone = true
    local out = { type = "cap", probe = "chatstyle", v = CHATV }
    local info = styleInfo()
    if not info or not info.value then
        out.why = "the game did not say what it is"
    else
        out.now, out.default = info.value, info.default
        -- chat27 (the user's ruling 2026-11-04, "Let DS Forever set it", an exception to the 10-09 no-change rule): the IM style keeps
        -- the game's chat box on the top screen; it is switched to Classic ONCE (WowCompanionDB.chatStyleSet), out of combat, and
        -- never again, so a player who sets IM back keeps it
        if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end
        -- chat29: chat27 set nothing on the Thor (its flag set, no chatStyle saved): any value but "classic" is switched (once, by a
        -- new flag), and what the game then says is reported (now2)
        if not WowCompanionDB.chatStyleSet2 and not InCombatLockdown() then
            WowCompanionDB.chatStyleSet2 = true
            if type(info.value) == "string" and info.value:lower() ~= "classic" and type(C_CVar.SetCVar) == "function" then
                out.set = pcall(C_CVar.SetCVar, STYLE_CVAR, "classic") and "classic" or "refused"
                local after = styleInfo()
                out.now2 = after and after.value or nil
            end
        end
    end
    WC.emit(out)
end

-- WHAT THE GAME REFUSES. Both events name the addon and the function, so a refusal that a
-- player sees as a dialog is on the wire as well, whichever file of this addon caused it.
--
-- CAPPED, BECAUSE IT FROZE THE GAME. chat8 sent one message per refusal and pushed each one.
-- On 2026-09-28 at 11:06 Blizzard's gamepad action bar was tainted and the game refused
-- SetPreferredGamepadInteractTarget() about 20 times a second, 4,012 times in three minutes.
-- Every report asked for a flush, a flush is a ~61 KB burst of padding, and the game stalled for
-- minutes at a time until it was restarted. The reporter made a bad moment much worse.
--   * the FIRST refusal of a function is reported at once;
--   * after that it is COUNTED, and the count goes out at most every BLOCK_EVERY seconds;
--   * a count never asks for a flush. It rides out with whatever flushes next, at the latest the
--     15 s heartbeat. Even a first report asks for one at most every BLOCK_PUSH seconds, so a
--     hundred different functions refused in one frame are one flush, not a hundred;
--   * no more than BLOCK_KEYS functions are told apart. The rest are counted together.
-- A refusal now costs a table lookup and two additions.
local BLOCK_EVERY, BLOCK_PUSH, BLOCK_KEYS = 10, 2, 40
local blocked, blockedN = {}, 0
local lastBlockPush = -math.huge

local function blockedReport(b, now, first)
    WC.send(WC.encode({ type = "cap", probe = "blocked", v = CHATV, event = b.event, addon = b.addon,
                        fn = b.fn, n = b.unsent, total = b.total, combat = yes(InCombatLockdown) }))
    b.unsent, b.at = 0, now
    if first and now - lastBlockPush >= BLOCK_PUSH then
        lastBlockPush = now
        WC.push()
    end
end

local alphaRefused           -- the chat hide's off switch, further down

local function onBlocked(event, addon, fn)
    local a, f = str(addon) or "?", str(fn) or "?"
    if f:find("SetAlpha", 1, true) then alphaRefused() end
    local key = event .. "|" .. a .. "|" .. f
    local b = blocked[key]
    if not b then
        if blockedN >= BLOCK_KEYS then
            key, a, f = event .. "|*", "*", "*"         -- too many to tell apart
            b = blocked[key]
        end
        if not b then
            b = { event = event, addon = a, fn = f, total = 0, unsent = 0, at = -math.huge }
            blocked[key] = b
            blockedN = blockedN + 1
        end
    end
    b.total, b.unsent = b.total + 1, b.unsent + 1
    local now = GetTime()
    if b.total == 1 then
        blockedReport(b, now, true)
    elseif now - b.at >= BLOCK_EVERY then
        blockedReport(b, now, false)
    end
end

-- once a second, from the chat ticker: the count of a flood that has STOPPED still has to go out
blockedDue = function()
    if blockedN == 0 then return end
    local now = GetTime()
    for _, b in pairs(blocked) do
        if b.unsent > 0 and now - b.at >= BLOCK_EVERY then blockedReport(b, now, false) end
    end
end

-- ---------------------------------------------------------------- the game's own chat, hidden
-- USER RULING 2026-09-28 (the tracking session's picker): "Yes, hide them while Home shows", the
-- game's quest tracker, chat and controller bars. WHEN is the hub's business (WowCompanionHub):
-- this file registers the element "chat" there and does what the hub asks.
--
-- ALPHA ONLY, AND ONLY ON FRAMES WHOSE ALPHA BLIZZARD NEVER TOUCHES. Read from this build's own
-- UI source (chat, controller UI, Edit Mode, UIParent):
--   ChatFrame1 .. ChatFrameN   Blizzard never sets and never reads the alpha of the window itself.
--                              It fades the window's textures, scroll bar and button frame all
--                              the time; those are children, so they go invisible WITH the window
--                              and are not touched here.
--   GeneralDockManager         holds the tabs of the docked windows. The same: never set, never
--                              read. The tabs themselves are faded by Blizzard and not touched.
-- Blizzard reads back the alpha of everything it fades. An addon's number in there would be read
-- by Blizzard's code on its way to the controller UI, which is how the flood of 11:06 began. So:
--   * NEVER the edit box's focus, its text or a hook on it. Its ALPHA only in one case (b-top-chat-bar, below at `boxes`): a box
--     that still SHOWS once its window is hidden (it stands on its own) and does not have the keyboard; its own alpha is kept and
--     given back the moment it takes the keyboard. A box that goes with its window is never touched. (The 11:06 flood was a
--     `/wcpad show` typed into the chat, TapPad.lua's record, not an alpha.)
--   * never a tab, a texture, the scroll bar or the button frame.
--   * never Hide(), SetParent() or a field written into a Blizzard table. IsShown() is what the
--     controller's chat shortcut asks before it gives the window the focus.
-- A /reload brings everything back: the alpha lives in memory only.
--
-- THE BOX IS A CHILD OF THE WINDOW, so it is invisible with it. A box that is open and cannot be
-- seen holds the keyboard and the controller, and the player cannot see why. So while a chat box
-- has the keyboard the windows are SHOWN, and hidden again when it lets go. That is read with
-- GetCurrentKeyBoardFocus(), four times a second, only while the chat is hidden; the box is
-- compared, never called.
--
-- WHAT STAYS VISIBLE: the tab of a window the player dragged OUT of the dock (its parent is the
-- whole screen and Blizzard fades it).
--
-- ONE ATTEMPT PER CHANGE. Nothing here retries on a timer, so a refusal cannot repeat itself.
-- IT FAILS TOWARDS A VISIBLE CHAT. If the game ever refuses a SetAlpha to an addon, or anything in
-- here throws, the chat is given back, hiding is OFF until the next reload, and only showing is
-- still done.
local HIDE_POLL = 0.25
local chatHidden = false        -- what the hub asked for
local chatOpen = false          -- hidden was asked for, and the windows are shown for an open box
local hideOff = false           -- the game refused an alpha change: no more hiding
local lastTyping = nil          -- what the poll saw last, so that a change is tried once
local lastCount = 0

local function chatNames()
    local names, seen = {}, {}
    local function add(n)
        if type(n) == "string" and isPlain(n) and not seen[n] then
            seen[n] = true
            names[#names + 1] = n
        end
    end
    for i = 1, math.min(num(NUM_CHAT_WINDOWS) or 10, 40) do add("ChatFrame" .. i) end
    pcall(function()
        if type(CHAT_FRAMES) ~= "table" then return end     -- the game's own list: temporary windows too
        for i = 1, 40 do
            local n = CHAT_FRAMES[i]
            if n == nil then break end
            add(n)
        end
    end)
    return names
end

local function chatCount()
    local ok, n = pcall(function() return type(CHAT_FRAMES) == "table" and #CHAT_FRAMES or 0 end)
    return ok and n or 0
end

local function chatBoxHasFocus()
    if type(GetCurrentKeyBoardFocus) ~= "function" then return false end
    local ok, focus = pcall(GetCurrentKeyBoardFocus)
    if not ok or type(focus) ~= "table" then return false end
    for _, n in ipairs(chatNames()) do
        if rawequal(_G[n .. "EditBox"], focus) then return true end
    end
    return false
end

local function chatTargets()
    local out = {}
    local names = chatNames()
    names[#names + 1] = "GeneralDockManager"
    for _, n in ipairs(names) do
        local fr = _G[n]
        if type(fr) == "table" and type(fr.SetAlpha) == "function" then out[#out + 1] = fr end
    end
    return out
end

-- In combat the game locks protected frames. The chat windows are not protected in this build's
-- source; the game is asked anyway, and a frame that cannot say counts as protected.
local function locked(fr)
    if type(fr.IsProtected) ~= "function" then return true end
    local ok, p = pcall(fr.IsProtected, fr)
    return not ok or p ~= false
end

-- THE EDIT BOX THAT STAYS ON THE TOP SCREEN (b-top-chat-bar; players' screenshots, 15 Oct: "their message bars are still showing on
-- the top screen", the thin dark bar at the bottom left). Everything above hides with its window, but a chat window's edit box
-- can stand on its own: it ignores its window's alpha, or the game gave it another parent (the Edit Mode chat). Nothing is assumed
-- about which: AFTER the windows are hidden, a box that still SHOWS (its effective alpha) and does not have the keyboard is put to
-- alpha 0, its own alpha kept and given back the moment it takes the keyboard (the poll below shows the chat then) or the hiding
-- ends. Alpha only: never Hide (the controller's chat shortcut asks IsShown), never its focus, its text or a hook on it; a box that
-- already goes with its window is never touched. The game re-showing it (its own alpha) is caught by the poll. Each box's state
-- rides the `chathide` report (`boxes`), so the device says which piece it was.
-- chat24 (1.0.8-test7, a release blocker): OFF. The test build that first wrote this box's alpha also opened the game's bags over
-- the Bags room and broke that room (the user: "the Bag room now opens the bags again and bugs out"), the pattern of a tainted
-- controller UI, the risk this file's rule above was written for. Until the device's `blocked` reports say otherwise, the box is
-- never written again; the `boxes` report still says which box stands on its own. true = hide it (chat23's behaviour).
-- chat31 (the user's pick 2026-11-05, "Try it again": the probe named ChatFrame1EditBox as the bottom-left bar; the chat style does not
-- move it on Forever): ON again; if the Bags room breaks as in 1.0.8, it goes back to false
local BOX_HIDE = true
local boxes = { saved = {} }
function boxes.each(fn)
    for _, n in ipairs(chatNames()) do
        local b = _G[n .. "EditBox"]
        if type(b) == "table" and type(b.SetAlpha) == "function" then fn(n .. "EditBox", b) end
    end
end
local function boxShows(b)
    if S(function() return b:IsShown() end) ~= true then return false end
    local a = num(S(function() return b:GetEffectiveAlpha() end))
    return a ~= nil and a > 0.01
end
local function boxFocused(b)
    local ok, focus = pcall(GetCurrentKeyBoardFocus)
    return ok and rawequal(focus, b)
end
function boxes.hide()
    if not BOX_HIDE then return end
    boxes.each(function(name, b)
        if boxFocused(b) or not boxShows(b) then return end
        if boxes.saved[name] == nil then
            local ok, a = pcall(b.GetAlpha, b)
            boxes.saved[name] = (ok and num(a)) and a or 1
        end
        pcall(b.SetAlpha, b, 0)
    end)
end
function boxes.show()
    for name, a in pairs(boxes.saved) do
        local b = _G[name]
        if type(b) == "table" and type(b.SetAlpha) == "function" then pcall(b.SetAlpha, b, a) end
        boxes.saved[name] = nil
    end
end
function boxes.report()
    local out = {}
    boxes.each(function(name, b)
        local par = S(function() local pr = b:GetParent(); return pr and pr:GetName() end)
        out[#out + 1] = { n = name, a = num(S(function() return b:GetEffectiveAlpha() end)),
                          ipa = S(function() return b:IsIgnoringParentAlpha() end) == true or nil,
                          p = (type(par) == "string" and isPlain(par)) and par or nil, z = boxes.saved[name] and true or nil }
    end)
    return #out > 0 and out or nil
end

local function chatReport(n, of, why)
    pcall(function()
        WC.send(WC.encode({ type = "cap", probe = "chathide", v = CHATV, hidden = chatHidden, open = chatOpen,
                            n = n, of = of, off = hideOff or nil, why = why, boxes = boxes.report() }))
    end)
end

-- Returns ok[, why]. ALL the frames or none: in combat one locked frame refuses the whole change.
local function setChatAlpha(a)
    if a == 0 and hideOff then return false, "the game refused it" end
    local frames = chatTargets()
    if #frames == 0 then return false, "no chat window" end
    if yes(InCombatLockdown) then
        for _, fr in ipairs(frames) do
            if locked(fr) then return false, "in combat" end
        end
    end
    local done = 0
    for _, fr in ipairs(frames) do
        pcall(fr.SetAlpha, fr, a)
        local ok, now = pcall(fr.GetAlpha, fr)
        if ok and num(now) and math.abs(now - a) < 0.01 then done = done + 1 end
    end
    -- the edit boxes that do not go with their windows (see `boxes`): after the windows, the same way
    if a == 0 then pcall(boxes.hide) else pcall(boxes.show) end
    lastCount = chatCount()
    if done == 0 then return false, "the game kept its own value", 0, #frames end
    return true, nil, done, #frames
end

local function hideChat()
    local typing = chatBoxHasFocus()
    local ok, why, n, of = setChatAlpha(typing and 1 or 0)
    if not ok then
        chatReport(n or 0, of or 0, why)
        return false, why
    end
    chatHidden, chatOpen, lastTyping = true, typing, typing
    chatReport(n, of)
    return true
end

local function showChat()
    local ok, why, n, of = setChatAlpha(1)
    if not ok then
        chatReport(n or 0, of or 0, why)
        return false, why
    end
    chatHidden, chatOpen, lastTyping = false, false, nil
    chatReport(n, of)
    return true
end

-- Stop hiding and give the chat back. If even that fails the element stays "hidden", so the
-- hub's next "show" tries once more.
local function giveBack(why)
    if hideOff then return end
    hideOff = true
    pcall(boxes.show)
    if not chatHidden then return end
    local ok, res, _, n, of = pcall(setChatAlpha, 1)
    if ok and res then chatHidden, chatOpen, lastTyping = false, false, nil end
    chatReport(n or 0, of or 0, why)
end

-- the game refused a SetAlpha to an addon (from the refusal reporter)
alphaRefused = function() giveBack("the game refused it") end

local function poll()
    local typing = chatBoxHasFocus()
    if typing ~= lastTyping then
        lastTyping = typing                 -- tried once, whatever comes of it
        if typing ~= chatOpen then
            local ok, why, n, of = setChatAlpha(typing and 1 or 0)
            if ok then chatOpen = typing end
            chatReport(n or 0, of or 0, why)
        end
    elseif chatCount() ~= lastCount then    -- the game made a new chat window
        setChatAlpha(chatOpen and 1 or 0)
    elseif not chatOpen then
        boxes.hide()                        -- a box the game showed again by itself (its own alpha back)
    end
end

C_Timer.NewTicker(HIDE_POLL, function()
    if not chatHidden or hideOff then return end
    if not pcall(poll) then giveBack("the poll threw") end
end)

local hubbed = false
local function joinHub()
    if hubbed or type(WC.hub) ~= "table" or type(WC.hub.element) ~= "function" then return end
    local ok, bit = pcall(WC.hub.element, "chat", {
        hide = hideChat, show = showChat,
        hidden = function() return chatHidden end,
        combatOk = true,        -- alpha, which combat does not lock; hide and show ask the game
    })
    hubbed = ok and bit ~= nil
end

-- ---------------------------------------------------------------- the links' tooltips
-- A NEW item / spell / quest link's tooltip goes out ONCE, in its own document {"type":"chatlink", key, k, id, tip}, cached by the
-- app; the chat document itself carries only the link. The game's own tooltip lines through Interact's reader (WC.tipOf "link
-- <payload>", i100; read-only, nothing happens in the game). At most TIP.PER_TICK a second, and not in a fight (Interact asked:
-- one call per new link, out of combat when it can be); what a fight holds back goes after it. WC.send only: it rides a flush.
-- chat48 (issue 747, "Links in chat do not populate tooltip of item"): it was read once and never again. Most linked items are not the
-- player's, so the game had no data for them on that first read, and what it gave (nothing, or the name alone) was final. Now an item
-- the game does not have yet is asked for and read again (TIP.WAIT), and the app can ask for the links' tips again (chcmd 4: it starts
-- with none while the game, on a PC, runs on and had sent them all). The worn items' compare is not read: the app never drew it here.
local TIP = { PER_TICK = 2, KEEP = 400, QUEUE = 80, WAIT = { 1, 1, 1, 2, 3, 5, 10 }, want = {}, seen = {}, n = 0 }

wantTips = function(links)
    if type(links) ~= "table" then return end
    for _, l in ipairs(links) do
        if l.p and l.k ~= "player" and not TIP.seen[l.p] then
            if TIP.n >= TIP.KEEP then TIP.seen, TIP.n = {}, 0 end      -- a long session: start the cache again
            TIP.seen[l.p] = true
            TIP.n = TIP.n + 1
            TIP.want[#TIP.want + 1] = { l = l, tries = 0, at = 0 }
            if #TIP.want > TIP.QUEUE then TIP.seen[table.remove(TIP.want, 1).l.p] = nil end     -- a long fight in a busy city
        end
    end
end

-- false = the game says it has no data for [l] yet (nil: it cannot say); [ask]: it is asked for it too. Not at every look: each answer is
-- an event every item list listens to
function TIP.load(l, ask)
    local has
    if l.k == "item" then
        if type(C_Item) ~= "table" then return nil end
        has = S(function() return C_Item.IsItemDataCachedByID(l.id) end)
        if ask and has ~= true then pcall(function() C_Item.RequestLoadItemDataByID(l.id) end) end
    elseif l.k == "spell" then
        if type(C_Spell) ~= "table" then return nil end
        has = S(function() return C_Spell.IsSpellDataCached(l.id) end)
        if ask and has ~= true then pcall(function() C_Spell.RequestLoadSpellData(l.id) end) end
    elseif ask and l.k == "quest" and type(C_QuestLog) == "table" then
        pcall(function() C_QuestLog.RequestLoadQuestByID(l.id) end)
    end
    if type(has) ~= "boolean" then return nil end
    return has
end

-- [l]'s tooltip lines, and whether they are the whole of it (an item's name alone is what the game gives before its data)
function TIP.read(l)
    -- Interact's reader takes numbers only: a crafted item's link names its maker (Player-...), a field the tooltip does not need
    local kind, rest = l.p:match("^(%a+):(.*)$")
    if not kind then return nil, false end
    local ok, tip = pcall(WC.tipOf, "link " .. kind .. ":" .. rest:gsub("[^:]*[^%d:%-][^:]*", ""), { nw = true })
    local lines = ok and type(tip) == "table" and type(tip.lines) == "table" and tip.lines or nil
    if not lines or not lines[1] then return nil, false end
    local wait = str(_G.RETRIEVING_ITEM_INFO)
    for _, ln in ipairs(lines) do if wait and ln.t == wait then return nil, false end end
    return lines, l.k ~= "item" or #lines > 1
end

-- [one]: one link, of those the player waits for (TIP.drain)
linkTips = function(one)
    if #TIP.want == 0 or type(WC.tipOf) ~= "function" then return end
    local fight, now, left, k, sent = yes(InCombatLockdown), GetTime(), TIP.PER_TICK, 1, false
    if fight or one then left = 1 end
    while left > 0 and TIP.want[k] do
        local w = TIP.want[k]
        if w.at > now or ((fight or one) and not w.asked) then             -- in a fight only what the player opened
            k = k + 1
        else
            left = left - 1
            local l, has, lines, whole = w.l, TIP.load(w.l, w.tries % 4 == 0), nil, false
            if w.tries >= 3 then has = nil end                 -- a build whose "cached" never turns true: the tooltip itself decides
            if has ~= false then lines, whole = TIP.read(l) end
            w.tries = w.tries + 1
            if lines and has and w.tries > 1 then whole = true end      -- loaded, and still its name alone: that is all of it
            local wait = TIP.WAIT[w.tries]
            if (whole and has ~= false) or not wait then
                table.remove(TIP.want, k)
                if not lines then lines = TIP.read(l) end          -- the last try: whatever the game has
                if not lines then TIP.seen[l.p] = nil end          -- a later line, or the app's ask, tries again
                WC.send(WC.encode({ type = "chatlink", v = CHATV, key = l.p, k = l.k, id = l.id,
                                    tip = { key = "link " .. l.p, lines = lines, none = (not lines) or nil } }))
                sent = sent or w.asked
            else
                w.at = now + wait
                k = k + 1
            end
        end
    end
    if sent then                                                   -- the player waits for it; the others ride the next flush
        TIP.due = true
        if not one or now - (TIP.pushed or 0) >= 1 then TIP.due, TIP.pushed = false, now; WC.push() end
    end
end

-- what the player waits for goes one link at a time, ten a second (four in a fight): at the ticker's pace a full ring took half a
-- minute, longer than the app waits. What still loads is the ticker's
function TIP.drain()
    TIP.draining = false
    linkTips(true)
    local now = GetTime()
    for _, w in ipairs(TIP.want) do
        if w.asked and w.at <= now then
            TIP.draining = true
            C_Timer.After(yes(InCombatLockdown) and 0.25 or 0.1, TIP.drain)
            return
        end
    end
    if TIP.due then TIP.due, TIP.pushed = false, now; WC.push() end
end

-- the app misses the tooltip of a link the player opened: what still waits comes first and at once, then every link of the ring,
-- the newest line first. An ask while the last one still runs only wakes what waits
function TIP.ask()
    local busy, had = false, {}
    for _, w in ipairs(TIP.want) do
        if w.asked then busy = true end
        w.asked, w.at, w.tries = true, 0, 0
        had[w.l.p] = true
    end
    if not busy then
        for i = ringN, math.max(1, ringN - MAX_KEEP + 1), -1 do
            local r = ring[(i - 1) % MAX_KEEP + 1]
            for _, l in ipairs(r and r.links or {}) do
                if l.p and l.k ~= "player" and not had[l.p] then
                    had[l.p] = true
                    if not TIP.seen[l.p] then TIP.seen[l.p] = true; TIP.n = TIP.n + 1 end
                    TIP.want[#TIP.want + 1] = { l = l, tries = 0, at = 0, asked = true }
                end
            end
        end
    end
    if not TIP.draining then TIP.drain() end
end

-- ---------------------------------------------------------------- THE CHAT ON THE TOP SCREEN (chat13)
-- The user (2026-10-07): "When typing, it would be really nice if the chat window kind of had an animation where it expanded up and
-- showed centered in the top screen above where I am typing, not including my typing bar, just showing the current chat", and
-- then: "can we make it part of the wow addon instead of an overlay?". So THIS add-on draws it: its own plain frame (no secure
-- template, no mouse: clicks and touches go through to the game), never the game's chat windows. UI Art's geometry (ChatTopSample):
-- centred, 62.5% of the screen wide and a third of it high, 3.7% over its bottom; FIVE lines (the chat font, its shadow), the newest at the bottom, the older
-- ones fading upward; a soft black gradient behind. The text is this file's own ring (plain strings only), drawn as the app draws
-- it (the channel tags, the class colours). The app shows it while its board (quick chat or the keyboard) is up, by the pad
-- (chs 39 / 36); it goes by itself the moment the chat module no longer holds the controller. A plain frame may show and hide in
-- a fight too.
local TOP_LINES = 12         -- chat16: ten lines high, lines wrap: as many whole ones as fit (up to 12)
local topFrame, topShown = nil, false
local TOP_COLOUR = { say = "ffffff", yell = "ff4040", party = "aaabfe", raid = "ff7f00", guild = "40ff40", officer = "40c040",
                     whisper = "ff80ff", emote = "ff8040", npc = "ffff9f", loot = "00aa00", money = "ffff00", currency = "00aa00", system = "ffff00", info = "ffff00",
                     error = "ff5050",
                     -- chat37: the game's ChatTypeInfo colours (COMBAT_XP_GAIN, COMBAT_HONOR_GAIN, COMBAT_FACTION_CHANGE, SKILL)
                     xp = "6f6fff", honor = "e0ca0a", rep = "8080ff", skill = "5555ff" }
local TOP_NUMBERED = { [1] = "ffc0c0", [2] = "f5a97a", [3] = "b6d7a8", [4] = "9fc5e8", [5] = "d5a6bd" }
local TOP_GROUP = { party = "Party", raid = "Raid", guild = "Guild", officer = "Officer" }

local function topOn() return topShown end

-- THE TOP CHAT REMEMBERS (chat14; the user on b119: the panel was "blank"). The game clears its chat at a /reload and this file's
-- ring starts empty, so right after one the panel had nothing to show. Its last TOP_KEEP lines are kept in the add-on's saved
-- variables (WowCompanionDB.chatTop: plain strings only; saved at PLAYER_LOGOUT, which a /reload fires too, read at PLAYER_LOGIN)
-- and fill the panel under the new ones. Only the panel uses them: the chat documents never send them again, so the app (which
-- keeps its own history) gets no second copy.
local TOP_KEEP = 12
local topSaved = {}         -- oldest first
local TOP_FIELDS = { "ch", "who", "text", "chan", "idx", "cls", "style", "dir" }

local function topRow(k)    -- k = 1: the newest
    local n = math.min(ringN, MAX_KEEP)
    if k <= n then return ring[(ringN - k) % MAX_KEEP + 1] end
    return topSaved[#topSaved - (k - n) + 1]
end

local function topSave()
    local out = {}
    for k = TOP_KEEP, 1, -1 do
        local r = topRow(k)
        if r then
            local c = {}
            for _, key in ipairs(TOP_FIELDS) do
                local v = r[key]
                if key == "idx" then c[key] = tonumber(v) else c[key] = str(v) end
            end
            if type(r.lc) == "table" then
                c.lc = {}
                for _, l in ipairs(r.lc) do if str(l.n) and str(l.c) then c.lc[#c.lc + 1] = { n = l.n, c = l.c } end end
            end
            if c.text and c.ch then out[#out + 1] = c end
        end
    end
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end      -- the table is everyone's: only the one key is ours
    WowCompanionDB.chatTop = out
end

local function topRestore()
    topSaved = {}
    local t = type(WowCompanionDB) == "table" and WowCompanionDB.chatTop or nil
    if type(t) ~= "table" then return end
    for _, r in ipairs(t) do
        if type(r) == "table" and str(r.text) and str(r.ch) then
            local c = {}
            for _, key in ipairs(TOP_FIELDS) do
                if key == "idx" then c[key] = tonumber(r[key]) else c[key] = str(r[key]) end
            end
            if type(r.lc) == "table" then
                c.lc = {}
                for _, l in ipairs(r.lc) do
                    if type(l) == "table" and str(l.n) and str(l.c) then c.lc[#c.lc + 1] = { n = l.n, c = l.c } end
                end
            end
            topSaved[#topSaved + 1] = c
        end
    end
    while #topSaved > TOP_KEEP do table.remove(topSaved, 1) end
end

local function classHex(cls)
    local c = cls and type(RAID_CLASS_COLORS) == "table" and RAID_CLASS_COLORS[cls] or nil
    if type(c) ~= "table" or type(c.r) ~= "number" or type(c.g) ~= "number" or type(c.b) ~= "number" then return nil end
    return string.format("%02x%02x%02x", math.floor(c.r * 255 + 0.5), math.floor(c.g * 255 + 0.5), math.floor(c.b * 255 + 0.5))
end

-- "2. Trade - City" -> "Trade"
local function tagOf(r)
    local c = r.chan or ""
    local b = c:match("^%d+%.%s*(.*)$") or c
    b = b:match("^(.-)%s+%-%s+") or b
    if b == "" then b = "ch" .. tostring(r.idx or 0) end
    return b
end

-- one line as the app draws it; every | of the text doubled, so nothing in it can be read as a code
local function topLine(r)
    local body = r.ch == "channel" and (TOP_NUMBERED[r.idx or 0] or "c5b9a0") or TOP_COLOUR[r.ch] or "d4c9b0"
    local parts = {}
    local function put(t, hex) parts[#parts + 1] = "|cff" .. hex .. (tostring(t):gsub("|", "||")) .. "|r" end
    if r.ch == "channel" then put("[" .. tagOf(r) .. "] ", body) end
    if TOP_GROUP[r.ch] then put("[" .. TOP_GROUP[r.ch] .. "] ", body) end
    if r.who and r.style ~= "plain" then
        local nameHex = classHex(r.cls) or body
        if r.dir == "out" then put("To ", body); put(r.who, nameHex); put(": ", body)
        elseif r.ch == "whisper" then put(r.who, nameHex); put(" whispers: ", body)
        elseif r.style == "emote" then put(r.who, nameHex); put(" ", body)
        else put(r.who, nameHex); put(": ", body) end
    end
    -- the text, its links in their own colours (chat16)
    local text, pos = r.text or "", 1
    if type(r.lc) == "table" then
        for _, l in ipairs(r.lc) do
            local a, b = text:find("[" .. tostring(l.n) .. "]", pos, true)
            if a then
                if a > pos then put(text:sub(pos, a - 1), body) end
                put(text:sub(a, b), (type(l.c) == "string" and l.c:match("^%x%x%x%x%x%x$")) and l.c or body)
                pos = b + 1
            end
        end
    end
    if pos <= #text then put(text:sub(pos), body) end
    return table.concat(parts)
end

-- THE PANEL (chat16; the user on b123: "I want it to look connected to the bottom screen, no gap. rather than a fade out on the
-- top, give it a border. try to make the text size match. the bottom screen shows much more"). UI Art's SHEET_chat_top_v2, in px
-- of the 1080 px screen: FLUSH, its bottom 16 px under the screen's edge so its own bottom border lies off-screen (no gap, no line
-- at the hinge); 1240 wide and centred (the bottom screen's own width); the game's TOOLTIP border tinted bronze round a solid ink
-- ground; the bottom log's text (35 px on a 65 px pitch, 30 px in, 26 px over and under the lines); TEN lines high (702 px). The
-- lines WRAP (as the game's chat does), stand one on another, the newest at the bottom; only whole lines that fit are shown. The
-- WHOLE panel rises from below as the input opens (the ground with the lines: it reads as the bottom screen carrying on upward)
-- and drops away as it closes.
local TOP_IN, TOP_OUT = 0.24, 0.20
local function px(n) return (UIParent:GetHeight() or 1080) * n / 1080 end
local topW, topH, topGap, topBase, topX, topY = 0, 0, 0, 0, 0, 0
local topAnim = nil             -- { from, to, t, dur, hide }

local function topPlace(y)
    topY = y
    local c = topFrame.content
    c:ClearAllPoints()
    c:SetPoint("BOTTOMLEFT", topFrame, "BOTTOMLEFT", 0, y)
    c:SetSize(topW, topH)
end

local function topMake()
    local f = CreateFrame("Frame", nil, UIParent)
    f:SetFrameStrata("HIGH")
    f:EnableMouse(false)
    f:Hide()
    if f.SetClipsChildren then f:SetClipsChildren(true) end
    local ok, c = pcall(CreateFrame, "Frame", nil, f, "BackdropTemplate")
    if not ok or not c then c = CreateFrame("Frame", nil, f) end
    c:EnableMouse(false)
    f.content = c
    -- the tooltip's border in bronze round the ink ground (UI Art); a build without backdrops gets the ground alone
    local framed = type(c.SetBackdrop) == "function" and pcall(c.SetBackdrop, c, {
        bgFile = "Interface\\Buttons\\WHITE8x8", edgeFile = "Interface\\Tooltips\\UI-Tooltip-Border", edgeSize = 16,
        insets = { left = 4, right = 4, top = 4, bottom = 4 } })
    if framed then
        pcall(c.SetBackdropColor, c, 0.055, 0.043, 0.031, 0.9)
        pcall(c.SetBackdropBorderColor, c, 0.78, 0.67, 0.43, 1)
    else
        c.bg = c:CreateTexture(nil, "BACKGROUND")
        c.bg:SetAllPoints()
        c.bg:SetColorTexture(0.055, 0.043, 0.031, 0.9)
    end
    f.lines = {}
    for k = 1, TOP_LINES do
        local fs = c:CreateFontString(nil, "OVERLAY")
        fs:SetJustifyH("LEFT")
        if fs.SetWordWrap then fs:SetWordWrap(true) end
        if fs.SetNonSpaceWrap then fs:SetNonSpaceWrap(true) end
        if fs.SetMaxLines then fs:SetMaxLines(4) end
        f.lines[k] = fs
    end
    f:SetScript("OnUpdate", function(self, dt)
        local a = topAnim
        if not a then return end
        a.t = a.t + (tonumber(dt) or 0)
        local k = math.min(1, a.t / a.dur)
        local e = 1 - (1 - k) ^ 3                       -- fast out, gentle in (the app's curve, near enough)
        topPlace(a.from + (a.to - a.from) * e)
        if k >= 1 then
            topAnim = nil
            if a.hide then self:Hide() end
        end
    end)
    return f
end

local function topLayout()
    local W, H = UIParent:GetWidth(), UIParent:GetHeight()
    if not (W and H and W > 0 and H > 0) then return end
    -- chat18 (UI Art, measured on the Thor): the messages close together as the game's chat sets them (6 px apart, not the
    -- bottom log's 65 px touch pitch), so the same ten messages need ~230 px less: the game shows again above the panel
    -- chat19 (UI Art, the Thor pair v3): 425 px, so its top (y >= 655) clears the game's player frame, and the empty band over
    -- the first line goes: ten one-row messages still fit (16 px under the last, ~9 over the first)
    topW, topH = W * 1240 / 1920, px(16 + 425)
    topFrame:SetSize(topW, topH)
    topFrame:ClearAllPoints()
    -- chat37: plus the layout's offset (none: its own place)
    local L = WC.lay
    local e = type(L) == "table" and type(L.get) == "function" and L.get("chat") or nil
    local ox, oy = e and tonumber(e.dx) or 0, e and tonumber(e.dy) or 0
    topFrame:SetPoint("BOTTOM", UIParent, "BOTTOM", px(ox), -px(16) - px(oy))      -- its bottom border under the screen's edge
    local font = STANDARD_TEXT_FONT
    if ChatFontNormal and ChatFontNormal.GetFont then
        local ok, f = pcall(ChatFontNormal.GetFont, ChatFontNormal)
        if ok and type(f) == "string" then font = f end
    end
    local size = px(34.6)                               -- the bottom log's text
    topGap = px(6)                                      -- 6 px between messages (a wrapped message's rows sit closer still)
    topBase = px(16 + 16)                               -- 16 px over the screen's edge
    topX = px(30)
    for k, fs in ipairs(topFrame.lines) do            -- k = 1: the newest, at the bottom
        -- the game's chat look (UI Art): ChatFontNormal's 1, -1 black shadow, no outline
        pcall(fs.SetFont, fs, font, size, "")
        if fs.SetShadowOffset then fs:SetShadowOffset(1, -1) end
        if fs.SetShadowColor then fs:SetShadowColor(0, 0, 0, 1) end
        fs:SetWidth(topW - 2 * topX)
    end
    topPlace(topY)
end

topRefresh = function()
    if not (topFrame and topShown) then return end
    local y, room, full = topBase, topH - px(8), false
    for k = 1, TOP_LINES do
        local fs = topFrame.lines[k]
        local r = not full and topRow(k) or nil
        local ok = r and pcall(fs.SetText, fs, topLine(r))
        if not ok then
            fs:SetText(""); fs:Hide(); full = true
        else
            local hh = fs.GetStringHeight and tonumber(fs:GetStringHeight()) or 0
            local at = y + (k > 1 and topGap or 0)
            if at + hh > room then fs:SetText(""); fs:Hide(); full = true      -- only whole lines: none cut at the top
            else
                fs:Show()
                fs:ClearAllPoints()
                fs:SetPoint("BOTTOMLEFT", topFrame.content, "BOTTOMLEFT", topX, at)
                y = at + hh
            end
        end
    end
end

local function setTop(on)
    if on == topShown then return end
    topShown = on
    if on then
        if not topFrame then topFrame = topMake() end
        local fresh = not topFrame:IsShown()
        topLayout()
        topFrame:Show()
        topRefresh()
        topAnim = { from = fresh and -topH or topY, to = 0, t = 0, dur = TOP_IN }
        topPlace(topAnim.from)
    elseif topFrame then
        topAnim = { from = topY, to = -topH, t = 0, dur = TOP_OUT, hide = true }
    end
end

-- chat37 THE STRIP AS A LAYOUT PIECE (Hub's editor gathers it): its anchor is the strip's TOP-centre (always on the screen, so a tap
-- reaches it; the dx / dy saved are the same either way), 1080-line pixels from the top-left;
-- moved only (smin = smax = 100)
WC.chatTop = WC.chatTop or {}
WC.chatTop.lay = {
    id = "chat", sn = 100, sx = 100, ss = 10,
    base = function()
        local W = type(WC.lay) == "table" and WC.lay.screen() or 1920
        return W / 2, 1080 + 16 - (16 + 425)                         -- (its bottom border 16 under the edge: the top 425 above it)
    end,
    size = function()
        local W = type(WC.lay) == "table" and WC.lay.screen() or 1920
        return W * 1240 / 1920, 16 + 425
    end,
    off = function(w) return -w / 2, 0 end,
    on = function() return topShown == true end,
    apply = function() if topFrame then pcall(topLayout) end end,
}

local chatHolds          -- the quick chat block's, below
topCheck = function()
    if topShown and chatHolds and not chatHolds() then setTop(false) end
end

-- ---------------------------------------------------------------- QUICK CHAT AND TYPED CHAT, sent from here
-- The user's Chat rework (2026-10-07): quick chat (Q4 "From the add-on on the press") AND, since the Android keyboard was found
-- popping up over the companion whenever letters were typed into the game (Gboard shows itself on injected keys), the typed
-- message too ("Send from the add-on, like quick chat", 10-07; it replaces the 09-28 "typed chat" route). A line is sent by
-- THIS addon inside the tap on its pad cell: a plain cell's handler runs in the cell's OnClick on the tap's mouse-down, a real
-- hardware event, which is what SendChatMessage needs for Say / Yell / channels outdoors.
-- The rows (namespace "chat"; Quests' rules and budget, 2026-10-07):
--   chq  0-10   send preset k on the current type (11: refused, no phrase) (a game action: ONE line per tap)
--        12     typed: delete the last character      13 clear            (no game action, nor any of the picks below)
--        14     the letters now spell the WHISPER TARGET                  15 ... the message again
--        16-22  the type: SAY / PARTY / RAID / GUILD / YELL / REPLY / WHISPER (to the spelt target)
--        23     SEND the typed message on the current type                (a game action: ONE line per tap)
--        24-39  the characters 32-47 (space ! " # $ % & ' ( ) * + , - . /)
--   chr  0-39   the characters 48-87                  chs  0-38  the characters 88-126, but 36 ("|")
--   chs  36     HIDE the chat on the top screen (display only: taken whoever holds the controller)
--   chs  39     SHOW it. Both are also the SPACER: a cell swallows a second press within 0.25 s (TapPad's repeat guard) and the
--               app's taps queue, so a doubled letter ("ll") goes as one spaced batch [spacer, letter]; the app uses the one
--               that matches what shows (39 while the board is up, 36 otherwise), so a spacer changes nothing
-- "|" is not typed any more (chat13): its cell went to the top screen, and the game's escape character was never proven here.
-- Every tap is answered, and anything while the chat module does not hold the controller is refused with nothing done.
-- Presets and types answer {"type":"chatq"} (pushed); typed picks answer {"type":"chatt"} with THE ADD-ON'S BUFFERS as length
-- + hash: they are the truth (a tap can land on the sink and a lost letter is silent), the app shows and re-sends against them,
-- and Send sends only them. Letters ride the throttled flush (a push per letter would pad the log ~60 KB a key); Send and Clear
-- push at once. The presets live here AND in the app (ChatLinks.PRESETS), by index; so does the hash (ChatLinks.hash).
-- chat14, the user (2026-10-07): "Replace Good game with GG", "replace be right back with BRB", and Inviting gave its place to the
-- app's Keyboard button (the grid's bottom right): 11 phrases, chq 0-10 (11 is refused: the app's button opens its keyboard)
WC.CHAT_PRESETS = { "Hello!", "Thanks!", "On my way", "Ready", "One moment", "Need help?", "GG", "BRB", "Yes", "No", "lol" }
-- chq 11 (no phrase there) = CHANNEL (chat16): the channel's NUMBER is spelt into the target buffer (14 / letters / 15), as a
-- whisper's name is
local QTYPES = { [11] = "CHANNEL", [16] = "SAY", [17] = "PARTY", [18] = "RAID", [19] = "GUILD", [20] = "YELL", [21] = "REPLY",
                 [22] = "WHISPER" }
local TYPED_COL = { [12] = "back", [13] = "clear", [14] = "tgt", [15] = "body", [23] = "send" }
local TYPED_MAX, TARGET_MAX = 255, 48
local qtype = "SAY"
local qn, tn = 0, 0
local typed = { body = "", tgt = "", into = "body" }

-- the short hash both ends compute (Kotlin: ChatLinks.hash): every product stays far below 2^53, so a double holds it exactly
local function hashOf(s)
    local h = 0
    for k = 1, #s do h = (h * 31 + s:byte(k)) % 16777213 end
    return h
end
WC.chatHash = hashOf

local function qack(op, col, ok, why)
    qn = qn + 1
    WC.send(WC.encode({ type = "chatq", v = CHATV, op = op, col = col, ok = ok and true or false, why = why, ty = qtype, n = qn }))
    WC.push()
end

-- Letters and deletes are NOT flushed one by one: Sink's throttle (0.2 s) is faster than typing, and a flush pads the log ~60 KB.
-- They ride whatever flush comes next, and ONE flush follows a pause in typing (LETTER_REST after the last key). Anything else
-- typed (clear, send, the target switches) flushes at once: the app taps "15" as a "report now" before it sends.
local LETTER_REST = 1.5
local letterGen = 0
local field = nil          -- chat22: a typed field another add-on borrows (WC.chatField below)
-- chat32 (the user, 2026-11-07: "why on EARTH does our chat not let me send /commands ... just let it send"): ANY /command typed in the
-- composer runs as the game's own chat box would run it - a secure cell ("chcmd") whose macrotext is the typed line, armed at the
-- send's check (out of combat only: a secure attribute cannot change in a fight) and pressed by the app instead of Send
local cmdBtn, cmdArmed = nil, false
local function tack(op, row, col, ok, why, now)
    tn = tn + 1
    WC.send(WC.encode({ type = "chatt", v = CHATV, op = op, row = row, col = col, ok = ok and true or false, why = why,
                        len = #typed.body, h = hashOf(typed.body), tlen = #typed.tgt, th = hashOf(typed.tgt),
                        into = typed.into, ty = field and "FIELD" or qtype, field = field and field.name or nil, top = topOn(), n = tn,
                        cmd = (op == "body" and cmdArmed) or nil }))
    letterGen = letterGen + 1
    if now then return WC.push() end
    local g = letterGen
    C_Timer.After(LETTER_REST, function() if g == letterGen then WC.push() end end)
end

-- chat33 (#183): why the chat cannot take a key. No capture at all = Interact.lua never ran (it sets WC.capture), so no room can hold
local function notOpen()
    local c = WC.capture
    if type(c) ~= "table" or type(c.take) ~= "function" then return "Interact add-on not running" end
    return "the chat is not open"
end
WC.chatNotOpen = notOpen

chatHolds = function()
    local c = WC.capture
    if type(c) ~= "table" or type(c.state) ~= "function" then return false end
    local ok, st = pcall(c.state)
    return ok and type(st) == "table" and st.holder == "pad:chat"
end

-- chat22, A BORROWED FIELD (Interact's Send Mail and auction-house search, 1.0.8): the typed rows above, the same letters, deletes,
-- report (15) and hash check, fill ONE field of another add-on while THAT add-on holds the controller, and Send (23) hands the text
-- to it instead of the chat. The chat's own buffers are kept aside meanwhile and put back after, so a half-written message survives.
-- No preset, type or whisper target while a field is open. The app's side is ChatStream(field = true).
--   WC.chatField.open{ name, text, max, holds = fn() -> bool, done = fn(text) -> ok, why }   (replaces an open field)
--   WC.chatField.close()      the field goes (done or cancelled); the chat's buffers come back
--   WC.chatField.name()       the open field's name, or nil
local function fieldHolds() return field ~= nil and type(field.holds) == "function" and field.holds() == true end
WC.chatField = {
    open = function(spec)
        if type(spec) ~= "table" or type(spec.done) ~= "function" then return false end
        if not field then field = { saved = { body = typed.body, tgt = typed.tgt, into = typed.into } } end
        field.name, field.holds, field.done = spec.name or "field", spec.holds, spec.done
        field.max = math.min(tonumber(spec.max) or TYPED_MAX, TYPED_MAX)
        typed.body, typed.tgt, typed.into = (type(spec.text) == "string" and spec.text or ""):sub(1, field.max), "", "body"
        tack("field", "chq", nil, true, nil, true)
        return true
    end,
    close = function()
        if not field then return end
        local sv = field.saved
        field = nil
        typed.body, typed.tgt, typed.into = sv.body, sv.tgt, sv.into
        tack("unfield", "chq", nil, true, nil, true)
    end,
    name = function() return field and field.name or nil end,
}

-- issue 712 (a player: link a quest or an item in chat, to ask General or Guild for help with an elite quest): the app types a plain
-- token "[Exact Name]" like any other text (so the buffer's length + hash check is unchanged and no new wire message exists); at Send,
-- sendLine swaps each token for the game's own hyperlink of that name and sends ONCE, inside the player's press. A link is never typed
-- by a simulated key and never sits in the buffer. Where a name's link comes from, in order: the Bags room's recent "Link in Chat"
-- picks (WC.chatLinkKeep: so a picked item still links after it moved or was sold; this session only, never saved), the quest log
-- (GetQuestLink: the quest ID form, else the log index form; the link's own text must equal the title), the bags, then worn gear (the
-- link's text equals the name). No match: the text stays as typed. A player can also type "[Exact Name]" by hand. At most MAX links a
-- message; the 255 limit counts the links ("too long with the links": nothing sent, the text kept). Never builds a link by hand; every
-- game call in a pcall; no CVar, binding or macro. (A WC field, not a chunk local: this file is near Lua's 200.)
WC.chatLink = { keep = {}, order = {}, KEEP = 8, MAX = 5 }
-- a link's plain name: retail puts a crafting quality icon inside the brackets ("[Ore |A:...Tier2...|a]"); the icon is dropped, so
-- keep keys, compares and the app's "[Name]" are the plain name (the swap still sends the whole link, icon included)
function WC.chatLink.text(link)
    if type(link) ~= "string" then return nil end
    local n = link:match("|h%[(.-)%]|h")
    if not n then return nil end
    n = n:gsub("%s*|A.-|a", ""):gsub("%s*|T.-|t", "")
    return (n:match("^%s*(.-)%s*$"))
end
-- remember a link the player picked (Bags "Link in Chat"); true when it had a name
function WC.chatLinkKeep(link)
    local L = WC.chatLink
    local name = L.text(link)
    if not name or name == "" then return false end
    L.keep[name] = link
    for i = #L.order, 1, -1 do if L.order[i] == name then table.remove(L.order, i) end end
    table.insert(L.order, 1, name)
    while #L.order > L.KEEP do L.keep[table.remove(L.order)] = nil end
    return true
end
function WC.chatLink.quest(title)
    local L = WC.chatLink
    if type(C_QuestLog) ~= "table" then return nil end
    local okN, n = pcall(C_QuestLog.GetNumQuestLogEntries)
    if not okN or type(n) ~= "number" then return nil end
    for i = 1, n do
        local ok, info = pcall(C_QuestLog.GetInfo, i)
        if ok and type(info) == "table" and not info.isHeader then
            local qid = info.questID
            local t = info.title
            if type(t) ~= "string" and qid and type(C_QuestLog.GetTitleForQuestID) == "function" then
                local okT, tt = pcall(C_QuestLog.GetTitleForQuestID, qid); t = okT and tt or nil
            end
            if t == title and type(GetQuestLink) == "function" then
                for _, arg in ipairs({ qid or false, i }) do
                    if arg then
                        local okL, l = pcall(GetQuestLink, arg)
                        if okL and L.text(l) == title then return l end
                    end
                end
            end
        end
    end
    return nil
end
function WC.chatLink.item(name)
    local L = WC.chatLink
    local C = type(C_Container) == "table" and C_Container or nil
    if C and type(C.GetContainerItemLink) == "function" and type(C.GetContainerNumSlots) == "function" then
        local bags = {}
        for b = 0, tonumber(NUM_BAG_SLOTS) or 4 do bags[#bags + 1] = b end
        local ok5, n5 = pcall(C.GetContainerNumSlots, 5)
        if ok5 and type(n5) == "number" and n5 > 0 then bags[#bags + 1] = 5 end
        for _, b in ipairs(bags) do
            local okN, n = pcall(C.GetContainerNumSlots, b)
            for s = 1, (okN and type(n) == "number") and n or 0 do
                local ok, l = pcall(C.GetContainerItemLink, b, s)
                if ok and L.text(l) == name then return l end
            end
        end
    end
    if type(GetInventoryItemLink) == "function" then
        for s = 1, 19 do
            local ok, l = pcall(GetInventoryItemLink, "player", s)
            if ok and L.text(l) == name then return l end
        end
    end
    return nil
end
function WC.chatLink.resolve(name)
    local L = WC.chatLink
    return L.keep[name] or L.quest(name) or L.item(name)
end
-- out (its | already escaped) -> out with up to MAX tokens swapped for links, and how many
function WC.chatLinkSwap(out)
    local L = WC.chatLink
    if type(out) ~= "string" or not out:find("[", 1, true) then return out, 0 end
    local count = 0
    out = out:gsub("%[([^%[%]|]+)%]", function(n)
        if count >= L.MAX then return nil end
        local ok, l = pcall(L.resolve, n)
        if ok and type(l) == "string" then count = count + 1; return l end
        return nil
    end)
    return out, count
end

-- returns ok, why
local function sendLine(text, kind)
    local target, bnKey = nil, nil
    if kind == "REPLY" then
        target = str(WC.chatLastTell)
        bnKey = not target and WC.bnTell.last or nil                    -- chat49
        if not target and not bnKey then return false, "nobody to reply to" end
        kind = "WHISPER"
    elseif kind == "WHISPER" then
        if typed.tgt == "" then return false, "nobody to whisper" end
        target = typed.tgt
        bnKey = target:match("^bn:([%d%.]+)$")                          -- chat49: a friend's key, not a name
    elseif kind == "CHANNEL" then
        local n = tonumber(typed.tgt)
        if not n then return false, "no channel" end
        local ok, id = pcall(function() return (GetChannelName(n)) end)
        if not ok or type(id) ~= "number" or id == 0 then return false, "not in that channel" end
        target = n
    end
    if kind == "PARTY" and not yes(IsInGroup) then return false, "not in a group" end
    if kind == "RAID" and not yes(IsInRaid) then return false, "not in a raid" end
    if kind == "GUILD" and not yes(IsInGuild) then return false, "not in a guild" end
    -- a lone | starts an escape code in chat; || is the character itself (UNMEASURED on this build: the harness only)
    local out = text:gsub("|", "||")
    local nl; out, nl = WC.chatLinkSwap(out)        -- issue 712: after the escape, so a link's own | is never doubled
    if #out > TYPED_MAX then return false, nl > 0 and "too long with the links" or "too long" end
    if bnKey then return WC.bnTell.send(bnKey, out) end
    local fn = (type(C_ChatInfo) == "table" and C_ChatInfo.SendChatMessage) or SendChatMessage
    if type(fn) ~= "function" then return false, "this build cannot send" end
    local ok = pcall(fn, out, kind, nil, target)
    if ok and kind == "WHISPER" then WC.notFound.sent(target) end      -- issue 716: its "No player named ..." answer bounces
    return ok, (not ok) and "the game refused it" or nil
end

local function charOf(row, col)
    if row == "chq" and col >= 24 and col <= 39 then return string.char(8 + col) end      -- 32..47
    if row == "chr" and col >= 0 and col <= 39 then return string.char(48 + col) end     -- 48..87
    if row == "chs" and col >= 0 and col <= 38 and col ~= 36 then return string.char(88 + col) end     -- 88..126 but |
    return nil
end

-- chat43 (#477): the byte prefix waiting for its letter (0x80 / 0xC0 from chcmd 2 / 3), nil = none
local hiByte = nil

local function typeChar(row, col)
    local ch = charOf(row, col)
    if not ch then return tack("key", row, col, false, "not a letter cell") end
    if hiByte then
        local c = ch:byte()
        local base = hiByte
        hiByte = nil
        if c < 32 or c > 95 then return tack("key", row, col, false, "not a byte letter") end
        ch = string.char(base + c - 32)
    end
    local cur = typed[typed.into]
    local max = field and field.max or (typed.into == "tgt" and TARGET_MAX or TYPED_MAX)
    if #cur >= max then return tack("key", row, col, false, "full") end
    typed[typed.into] = cur .. ch
    tack("key", row, col, true)
end

-- chat43: [s] without its last UTF-8 character (its continuation bytes 0x80-0xBF and the byte before them; ASCII: one byte)
local function dropLast(s)
    local i = #s
    while i > 1 do
        local b = s:byte(i)
        if b < 0x80 or b > 0xBF then break end
        i = i - 1
    end
    return s:sub(1, i - 1)
end
WC.chatDropLast = dropLast

local function typedPick(op, col)
    hiByte = nil
    if op == "back" then
        local cur = typed[typed.into]
        if cur == "" then return tack("back", "chq", col, false, "nothing to delete") end
        typed[typed.into] = dropLast(cur)
        return tack("back", "chq", col, true)
    elseif op == "clear" then
        typed[typed.into] = ""
        return tack("clear", "chq", col, true, nil, true)
    elseif op == "tgt" or op == "body" then
        typed.into = op
        -- chat32: the send's check (15) arms the command cell with the typed /command (out of combat; never a borrowed field's text)
        cmdArmed = false
        if op == "body" and not field and typed.body:sub(1, 1) == "/" and cmdBtn and not InCombatLockdown() then
            cmdArmed = pcall(cmdBtn.SetAttribute, cmdBtn, "macrotext", typed.body) and true or false
        end
        return tack(op, "chq", col, true, nil, true)
    end
    -- SEND: only what THIS addon holds; a borrowed field's text goes to its owner (chat22)
    if field then
        local ok, done, why = pcall(field.done, typed.body)
        if not ok then done, why = false, "the field's owner failed" end
        return tack("send", "chq", col, done and true or false, why, true)
    end
    local body = typed.body
    if not body:find("%S") then return tack("send", "chq", col, false, "nothing to send", true) end
    if body:sub(1, 1) == "/" then
        -- chat30 (the user, 2026-11-04: "im trying to send /sit and its stopping me"): the chat's own prefixes go to their channel
        -- (/s /p /g /y /ra /i /e /me, /w name text); any other word is tried as the game's emote (C_ChatInfo.PerformEmote, the
        -- radial's own call: /sit, /dance, /wave ...); anything else is still refused
        local cmd, rest = body:match("^/(%S+)%s*(.-)%s*$")
        cmd = (cmd or ""):lower()
        local CH = { s = "SAY", say = "SAY", p = "PARTY", party = "PARTY", g = "GUILD", guild = "GUILD", y = "YELL", yell = "YELL",
                     ra = "RAID", raid = "RAID", i = "INSTANCE_CHAT", instance = "INSTANCE_CHAT", e = "EMOTE", em = "EMOTE",
                     me = "EMOTE", emote = "EMOTE" }
        local ok, why
        if CH[cmd] and rest ~= "" then
            ok, why = sendLine(rest, CH[cmd])
        elseif (cmd == "w" or cmd == "whisper" or cmd == "t" or cmd == "tell") and rest:find("%S") then
            local who, text = rest:match("^(%S+)%s+(.+)$")
            if not who then ok, why = false, "write: /w name message"
            else local keep = typed.tgt; typed.tgt = who; ok, why = sendLine(text, "WHISPER"); typed.tgt = keep end
        elseif rest == "" and cmd ~= "" and type(C_ChatInfo) == "table" and type(C_ChatInfo.PerformEmote) == "function" then
            local token = cmd:upper()
            local okE, res = pcall(C_ChatInfo.PerformEmote, token)
            ok = okE and res ~= false
            if not ok then
                local title = cmd:sub(1, 1):upper() .. cmd:sub(2)
                okE, res = pcall(C_ChatInfo.PerformEmote, title)
                ok = okE and res ~= false
            end
            why = (not ok) and ("/" .. cmd .. " is not an emote this can send") or nil
        else
            ok, why = false, "only chat (/s /p /g /y /w ...) and emotes (/sit, /dance ...) can be sent from here"
        end
        if ok then typed.body = "" end
        return tack("send", "chq", col, ok, why, true)
    end
    local ok, why = sendLine(body, qtype)
    if ok then typed.body = "" end
    tack("send", "chq", col, ok, why, true)
end

local function onQuick(_, col)
    if type(col) ~= "number" then return qack("?", nil, false, "no column") end
    local op = TYPED_COL[col]
    local isTyped = op ~= nil or (col >= 24 and col <= 39)
    if field then
        -- chat22: a borrowed field takes the typed picks only (no preset, type or target) while its owner holds the controller
        if not fieldHolds() then return tack(op or "key", "chq", col, false, "the field is not open", true) end
        if op == "tgt" then return tack("tgt", "chq", col, false, "no target in a field", true) end
        if op then return typedPick(op, col) end
        if isTyped then return typeChar("chq", col) end
        return qack("send", col, false, "a field is open")
    end
    if not chatHolds() then
        if isTyped then return tack(op or "key", "chq", col, false, notOpen(), true) end
        return qack("send", col, false, notOpen())
    end
    if QTYPES[col] then
        qtype = QTYPES[col]
        return qack("type", col, true)
    end
    if col >= 0 and col <= 11 then
        local text = WC.CHAT_PRESETS[col + 1]
        if not text then return qack("send", col, false, "no such preset") end
        local ok, why = sendLine(text, qtype)
        return qack("send", col, ok, why)
    end
    if op then return typedPick(op, col) end
    if isTyped then return typeChar("chq", col) end
    qack("send", col, false, "no such preset")              -- 12-15 are typed picks, so only a column past 39 lands here
end

local function onLetters(row)
    return function(_, col)
        if type(col) ~= "number" then return tack("key", row, nil, false, "no column") end
        if field then
            if not fieldHolds() then return tack("key", row, col, false, "the field is not open", true) end
            -- 36 / 39 are only the field stream's spacers here: nothing typed, the chat on the top screen left as it is
            if row == "chs" and (col == 36 or col == 39) then return tack("key", row, col, true) end
            return typeChar(row, col)
        end
        if row == "chs" and col == 36 then setTop(false); return tack("topoff", row, col, true) end   -- display only, always
        if not chatHolds() then return tack("key", row, col, false, notOpen(), true) end
        if row == "chs" and col == 39 then setTop(true); return tack("topon", row, col, true) end
        typeChar(row, col)
    end
end

local padRows = {}
local capHooked = false
local function joinPad()
    if not capHooked and type(WC.capture) == "table" and type(WC.capture.onChange) == "function" then
        local ok, r = pcall(WC.capture.onChange, function() topCheck() end)
        capHooked = ok and r == true
    end
    if type(WC.pad) ~= "table" or type(WC.pad.op) ~= "function" then return end
    for _, r in ipairs({ { "chq", onQuick }, { "chr", onLetters("chr") }, { "chs", onLetters("chs") } }) do
        if not padRows[r[1]] then
            local ok, row = pcall(WC.pad.op, r[1], "chat", r[2])
            padRows[r[1]] = ok and row or nil
        end
    end
    -- chat32: the /command cell (one secure cell, type macro); its press is the send: the line is spent, Send's answer goes back
    -- chat40: column 1 = the world-refresh notice's "!" (no secure action; no new row, the pad is full). opts.onPress (TapPad pad6b): it
    -- runs WC.shardConfirm on the PRESS, as a plain cell (a release-only cell can be lost after a controller press, pad5); column 0
    -- keeps its macro on the release (hasAction)
    if not padRows.chcmd and type(WC.pad.secureRow) == "function" then
        -- chat43 (#477): columns 2 / 3 = the UTF-8 byte prefixes (plain press cells like 1): the next letter types 0x80 / 0xC0 + code - 32
        -- chat48: column 4 = the app asks for the links' tooltips (display only: whoever holds the controller)
        local ok, row = pcall(WC.pad.secureRow, "chcmd", 5,
            function(btn, col)
                if col >= 1 then btn:SetAttribute("type", nil) return end
                cmdBtn = btn; btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", nil)
            end,
            function(col)
                if col == 1 then return WC.shardConfirm() end
                if col == 4 then return TIP.ask() end
                if col == 2 or col == 3 then
                    if field then
                        if not fieldHolds() then return tack("key", "chcmd", col, false, "the field is not open", true) end
                    elseif not chatHolds() then return tack("key", "chcmd", col, false, notOpen(), true) end
                    hiByte = col == 2 and 0x80 or 0xC0
                    return tack("hi", "chcmd", col, true)
                end
                local ran = cmdArmed
                cmdArmed = false
                if ran then typed.body = "" end
                if not InCombatLockdown() and cmdBtn then pcall(cmdBtn.SetAttribute, cmdBtn, "macrotext", nil) end
                tack("send", "chq", 23, ran, (not ran) and "the command was not ready" or nil, true)
            end, { onPress = true })
        padRows.chcmd = ok and row or nil
    end
end
joinPad()

-- ---------------------------------------------------------------- chat33 (#183): OUR ADD-ONS AS THE GAME LOADED THEM
-- One probe a login (2 s after PLAYER_LOGIN: every add-on that loads has loaded): each DS Forever add-on the game did NOT load, with
-- the game's own reason (C_AddOns.GetAddOnInfo: DISABLED, DEP_MISSING, INTERFACE_VERSION, CORRUPT ...), the shared capture's version
-- (0: none, Interact never ran) and the first Lua errors from our files. Read-only: nothing enabled, loaded or saved here.
local OURS = { "WowCompanionSpells", "WowCompanionHub", "WowCompanionQuests", "WowCompanionInteract", "WowCompanionCharacter",
               "WowCompanionSocial", "WowCompanionCalendar", "WowCompanionGroupFinder", "WowCompanionProfessions", "WowCompanionPvp" }
function WC.oursProbe()
    local A = type(C_AddOns) == "table" and C_AddOns or {}
    local isLoaded = A.IsAddOnLoaded or rawget(_G, "IsAddOnLoaded")
    local info = A.GetAddOnInfo or rawget(_G, "GetAddOnInfo")
    local off, loaded = {}, 0
    for _, a in ipairs(OURS) do
        local okL, l = pcall(function() return isLoaded and isLoaded(a) end)
        if okL and l then loaded = loaded + 1
        else
            local okI, _, _, _, loadable, reason = pcall(function() if info then return info(a) end end)
            local r = okI and str(reason) or nil
            off[#off + 1] = a .. ":" .. (r or (okI and loadable and "LOADABLE") or "?")
        end
    end
    local c = WC.capture
    local capv = (type(c) == "table" and type(c.take) == "function") and (num(c.version) or 1) or 0
    -- chat34: how far Interact.lua ran (nil = never: unreadable, or a copy older than i153); chat35: whether our errors are caught
    pcall(hookErrors)
    local eh = (ehHook and (ehLate and "late" or "hook")) or "none"
    return { type = "cap", probe = "ours", v = CHATV, loaded = loaded, missing = #off, off = off, capv = capv,
             errN = #WC.ourErrors, errs = WC.ourErrors, istage = str(WC.interactStage) or "none", iv = str(WC.interactIV), eh = eh, ehN = ehN, ehM = ehHook }
end

-- ---------------------------------------------------------------- start

f:SetScript("OnEvent", function(_, event, ...)
    if event == "ADDON_LOADED" then pcall(hookErrors); pcall(joinHub); pcall(veilJoin); pcall(WC.notFound.join) return end   -- chat36: the error frame's add-on may load after ours; chat47: QuestTrail's too
    if BN_EVENTS[event] then pcall(onBnFriend, event, ...) return end
    if event == "PLAYER_LOGOUT" then pcall(topSave) return end
    if event == "PLAYER_LOGIN" then
        pcall(topRestore)
        pcall(joinHub)
        pcall(WC.notFound.join)                                  -- chat47
        pcall(veilJoin)
        joinPad()
        ride()
        WC.send(WC.encode({ type = "cap", probe = "chat", v = CHATV, s = session,
                            missingEvents = missing, mods = modifiers(), hub = hubbed, chq = padRows.chq ~= nil,
                            typing = padRows.chr ~= nil and padRows.chs ~= nil, veils = veilN,
                            veiled = (function() local t = {} for n in pairs(veilHooked) do t[#t + 1] = n end table.sort(t) return t end)() }))
        pcall(WC.onDriven or pcall, reportStyle)                -- chat44: the chat style switch not on a plain PC session
        talkChanged()
        C_Timer.After(2, function() pcall(function() WC.send(WC.encode(WC.oursProbe())); WC.push() end) end)
        return
    end
    if event == "PLAYER_REGEN_ENABLED" then
        lastTyping = nil        -- a change that combat held back is tried again, once
        return
    end
    if BLOCKED_EVENTS[event] then return onBlocked(event, ...) end
    onChatEvent(event, ...)
end)

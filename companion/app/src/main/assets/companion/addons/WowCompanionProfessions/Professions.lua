-- WowCompanionProfessions / Professions.lua
-- The PROFESSIONS room: your professions, the open profession's recipes, how many of each can be
-- made now, and the actions the user picked on 2026-09-28: OPEN a profession, CREATE (a count is
-- chosen first) / CREATE ALL, and TRACK a recipe. Casting the book's spells and Unlearn were NOT
-- picked and are not here.
--
-- THE GAME'S WINDOW in this client is the modern ProfessionsFrame with camelot overrides (AGENT_LOG,
-- "Professions: SURVEY done"). NOTHING HERE TOUCHES THAT FRAME: every read and every action goes
-- through C_TradeSkillUI, so no Blizzard frame is ever tainted by this file.
--
-- A SEPARATE ADDON FOLDER, like Quests: it never touches the shared .toc or Core.lua, and it uses the
-- core addon's safety kernel, sink and tap pad (## Dependencies guarantees the load order).
--
-- WHAT IT SENDS (each document only when it changed; encode() is the dedupe key):
--   {"type":"prof"}     always: the professions with their skill bars, which one is open in the
--                       game, the recipe the addon has selected, crafting progress, the pad keys.
--                       Small. Rides the core heartbeat like Quests.
--   {"type":"profrec"}  only while a profession is OPEN in the game: its learned recipes with
--                       reagents, requirements, cooldowns and how many can be made now. The game
--                       hands recipes to add-ons only while the profession is open (its own list code
--                       reads "the open profession"), so the APP keeps the last one per profession.
--   {"type":"profack"}  the answer to every pad tap.
--   {"type":"profmade"} one line per result the game reports crafted.
--
-- THE PAD (two rows on the shared tap pad, TapPad.lua; the pad owner is asked for them in AGENT_LOG):
--   "prof"    CONTROL keys, one column each, fixed for the session and published as `ctl`:
--             make:1 .. make:26, all, track, untrack, and the controller's book / page / free.
--   "profopen" a SECURE row (user, 2026-09-28 23:12: "The game's own way, clicked securely"): one cell per profession with
--             a crafting page, each casting that profession's own spell, the way the game's book opens it. Published per
--             profession as `oslot`. The game opens its window in its own code; this file calls no open function.
--             p28: and two cells per GATHERING TRACKING a card shows (Find Herbs, Find Minerals...), ON and OFF, published on
--             the card's button as `ton` / `toff`; they carry no secure action (see TRK below).
--   "profsel" SELECTS a recipe of the open profession. No game action. Its 40 columns are mapped by
--             this file and published per recipe as `slot`. A stale tap can only select a different
--             recipe; the ack names it, and the app enables Create only once `sel` in the prof doc is
--             the recipe the player picked. The confirm the player reads is the addon's own
--             understanding of the target, as with Quests' abandon.
-- ONE TAP = AT MOST ONE GAME ACTION: select = none; make / all = one CraftRecipe; track / untrack =
-- one SetRecipeTracked; an open cell = one cast of the profession's spell, by the secure template (not by this file);
-- a tracking cell (p28) = one C_Minimap.SetTracking to that cell's explicit on / off, out of a fight.
-- NOTHING HERE OPENS OR CLOSES A GAME WINDOW BY A FUNCTION CALL (user's answer 23:12, after Bags' taint flood): open = the
-- secure cell above; close = the game's own close button, clicked by the capture (version 2 `spec.back`) when B is pressed
-- on the room's book.
-- In combat nothing is refused here: the user's lock allows in-combat use where the game allows the
-- action, so the game decides and its red error text reaches the app through the chat route.
--
-- Every value goes through S()/SN() or the V* checks below, so nothing raw is ever concatenated.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

local PV = "p35"          -- bump on every change; p34 A LEVEL IS NOT THE KEYBOARD (the review of p33): the app taps `page` while the room holds for an open category or recipe (and a card or the filter's menu) and `kbd` only for its search keyboard, so a level opened, or the keyboard closed, WHILE a craft runs keeps B the craft's cancel and the room's after it, never the game's close; no new key; the room left by touch from there lets the controller go with the window's close, as from the first page; p33 B IN THE ROOM'S LEVELS (issue 752; the user, 2026-12-24, on B while crafting in an open category or recipe: "Cancel the craft"): the app also taps `kbd` while a category or a recipe is open, so B goes back a level there and never closes the game's window; while a craft runs that B is the craft's cancel, as on the first page (the same secure button), and the room's again when the craft ends; no new key, and an older app sees no difference; p32 A COMPANION ADD-ON'S BUTTONS (LevelSmith's Guide tab: another recipe, another trainer, its shopping list): WC.professionKeys(owner, keys, fn), one action-less cell per key on the "profopen" row (TRK.gk), published as `gkeys`, answered with the ack `guide`; p31 REAGENT TOOLTIPS (a player's report on 1.0.60, "profession tooltips dont appear"; the user's pick 2026-12-19 "732 profession tooltips"): the room shows the game's tooltip of a reagent (and of the made item) in a card when it is tapped or the cursor is on it, as Bags does; so the book now also sends `rtip`, the reagents' own tooltip lines by item id (C_TooltipInfo.GetItemByID, read once per item and kept for the session, in the same queue and per-tick budget as the made items' lines, retried the same way while the item loads), and `tipw` (how many tooltips are still being read), so the app's WCPROF line can say whether they arrived; tipTick sends the book again whenever its queue empties after ANY new tooltip was read (before: only when the last tick read one, so lines read earlier could wait for the next event); the app taps `kbd` while that card is up too, so B closes the card (B the room's, as for the keyboard) and never the game's window; p30 NO TOP-SCREEN FLASH (fix/professions-1610, the user on test 1609 2026-12-08: "The leather working button works but it opens it on the top screen for like 3 seconds first"): a profession the game opens that the room will show (the player's own, listed: what the app follows) asks the capture (v24 preHide) to keep the game's window dark from its first frame, at TRADE_SKILL_SHOW and in the window's OnShow, until the room's take holds it (PRE below). p29 also FAVORITES (the user, 2026-12-07, on the list's new category rail: "a but also let me mark favorites"): ctl `fav` marks / unmarks the selected recipe, kept per character (name-realm) and per profession in WowCompanionDB.profFav[who][profession] (the per-character stores' way, no new SavedVariables); the book sends `fav` (its marked recipes); Select (PADBACK) is relayed while held (spec.extra) as the room's favorite press. p29 FULL BAGS BEFORE A CRAFT (feat/professions-pass, the user 2026-12-07: "when inventory is full it breaks the menu a bit, we need to make a smare inventory management for if I go to craft and there isnt enough space ton then prompt the make inventory space screen and then go on to craft after the space it made"): Create / Create All first look for room for what the recipe makes (SPACE.room: free general slots, room on a stack of the same item, a special bag that holds it); no room = NO CraftRecipe, the ack says "bags full" and Interact's Make Space opens over the room (capture v23 space; the room suspended under it); when it ends the room is told (spec.resumed "craft") and the ack op "space" says why: "room" (the app shows the recipe with Create ready: the craft itself is the player's next A, one hardware press per protected cast), "back", "de" (Make Space's Disenchant button: the Disenchant grid, then ctl space asks again), "fight". THE BREAKAGE: CraftRecipe with full bags returns without a Lua error, so `busy` was set though the game refused ("Inventory is full.") and no cast came: the room drew its crafting bar, refused every Create "already crafting" and B was the craft's cancel for up to BUSY_GRACE + 6 s per item; now the game's refusal of a craft that never started (any red text in its first seconds) or "Inventory is full." ends `busy` at once; p28 the app shows it, so a stale build is visible; p28 GATHERING TRACKING FROM THE CARDS (issue 87's follow-up, the player 2026-11-23: "is there any to enable herb/ore tracking? Option seems greyed out in my professions tab"; the developer: "Yeah I can turn that back on"): a card button whose spell is one of the game's minimap tracking types (Find Herbs, Find Minerals, any other the character knows) is live again: two cells per tracking on the secure open row, ON and OFF, with no secure action; the tap's own click calls the game's C_Minimap.SetTracking (the call the game's minimap tracking menu makes), on the PRESS (the open row's onPress), out of a fight only; the button carries trk (1 on / 0 off) and its ton / toff columns; MINIMAP_UPDATE_TRACKING re-sends the document; p27 ENCHANTING FROM THE ROOM (#541, "cant enchant": every Enchanting recipe was refused, "needs an item to enchant"): ctl ench casts the selected enchant once (the game's own CraftRecipe, as Create) and the game asks for its item; the ack says pick = true and the app opens the Bags room's "Choose an item" (Bags.lua's pick: what the enchant can go on, worn first; its Replace question answered there); p26 NO PARTIAL CHARACTER KEY (the 11-20 hunter, test build 1513: an empty GetRealmName() keyed the books under "Name-?"): who() is Safety k6's WC.charKey(), nil until the realm is known; p25 (voice1 review, the user 2026-11-16: voice to text must be "intuitive and slick", "A opens the keyboard, X opens our own voice prompt"): while the app's search keyboard (or its voice page) is up, Start is held from the game too (the keyboard's Search key, as Bags' search holds it), so the game's own Start never opens its wheel over it; p24 (voice1, the user 2026-11-16: voice to text in ALL search boxes, "A opens the keyboard, X opens our own voice prompt"; the pick: "Professions search (which gets controller A and X)"): ctl kbd / nokbd - while the app's keyboard (or its voice page) types the room's search, B is the ROOM's (no back button, nothing passed to the game), so B closes the keyboard and never the game's window; refused in a fight (bindings cannot change); p23: FORGET a main profession (ctl forget:1 / forget:2)
local MAKE_MAX = 26      -- make:1 .. make:26 on the control row; more than that is Create All
local SEL_COLS = 40      -- columns of the "profsel" row (TapPad's COLS)
local BASIC = 1          -- Enum.CraftingReagentType.Basic (profession constants documentation)

-- ---------------------------------------------------------------- safe reads

local function real(v)
    return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW
end

-- S() that also counts sentinel hits, so a shift in the secrecy map shows on the wire (`sec`).
local tally = { secret = 0, threw = 0 }
local function T(fn)
    local v = S(fn)
    if v == WC.SECRET then tally.secret = tally.secret + 1
    elseif v == WC.THREW then tally.threw = tally.threw + 1 end
    return v
end
local function TS(fn) local v = T(fn); if type(v) == "string" and real(v) and v ~= "" then return v end end
local function TN(fn) local v = T(fn); if type(v) == "number" then return v end end
local function TB(fn) local v = T(fn); if type(v) == "boolean" then return v end end

-- The same for a value already in hand (a table field or a multi-return): plain, or nil.
local function V(v)
    if type(v) == "nil" then return nil end
    if not WC.isPlain(v) then tally.secret = tally.secret + 1 return nil end
    return v
end
local function VN(v) v = V(v); if type(v) == "number" then return v end end
local function VS(v) v = V(v); if type(v) == "string" and v ~= "" then return v end end
local function VB(v) v = V(v); if type(v) == "boolean" then return v end end

-- THE CHARACTER (b-recipes-per-char): name-realm, the key every per-character store uses (Bags' BB.charKey). The app keeps each
-- character's books under it, so an alt never sees another character's recipes
local function who()                                                    -- p26: nil until the realm is known (never "Name-?")
    return ((function() if type(WC.charKey) == "function" then return (WC.charKey()) end; local ok, k = pcall(function() local n, r = UnitName("player"), GetRealmName(); if type(n) == "string" and type(r) == "string" and n:find("%S") and r:find("%S") and r ~= "?" and r ~= "_" then return n .. "-" .. r end end); return ok and k or nil end)())
end

-- The game's text markup (colours, links, textures) out of prose; |n is a line break.
local function clean(s)
    if type(s) ~= "string" then return nil end
    local ok, t = pcall(function()
        local x = s:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|cn[%w_]+:", ""):gsub("|r", "")
        x = x:gsub("|H.-|h(.-)|h", "%1"):gsub("|T.-|t", ""):gsub("|A.-|a", ""):gsub("|n", "\n")
        return x
    end)
    if ok and type(t) == "string" and t ~= "" then return t end
end

-- ---------------------------------------------------------------- state

local padFull = nil     -- the pad rows that did not register (the pad was full), set at load
-- the controller (see "the controller" below): held = we are the capture's guest now; want = the room asked for it
local ctlr = { held = false, want = false, n = 0, why = nil, mode = "book", backOn = false, stopOn = false, waiting = false,
               awaitWin = false, kbd = false, typing = false, noStop = false }
local retake            -- defined with the controller half; the event handler calls it after a fight
local padWindow         -- the controller half's answer to the game's window opening / closing (defined there)
local fightRefused      -- capture v8: the room refused a protected action because of the fight (defined there)
local diagNote          -- p8's look-only diagnostics (end of file): a note when the room takes the controller
local stopNote          -- the same: a note when B becomes the craft's cancel, or the close again

local st = {
    open = false,       -- between TRADE_SKILL_SHOW and TRADE_SKILL_CLOSE
    win = false,        -- the game's professions window is shown (its book or a page), read on a timer
    openID = nil,       -- the open profession's skill line
    sel = nil,          -- the recipe the addon has selected (profsel)
    busy = nil,         -- { id = recipe, n = count asked } while the game crafts
    cast = nil,         -- { s, e } the player's current cast (ms, the game's clock) while crafting: the room's bar fills with it
    castEnd = nil,      -- GetTime() when the player's last cast ended (between two items of one Create there is no cast)
    made = 0,           -- results reported since the last make
    known = {},         -- recipeID -> true for the open profession's learned recipes
    selMap = {},        -- profsel column -> recipeID
    itemsWaiting = false,
}

-- ---------------------------------------------------------------- the pad keys

local CTL_STATIC = {}
for n = 1, MAKE_MAX do CTL_STATIC[#CTL_STATIC + 1] = "make:" .. n end
for _, k in ipairs({ "all", "track", "untrack", "book", "page", "free", "enter" }) do CTL_STATIC[#CTL_STATIC + 1] = k end
-- p23: forget the main profession in place 1 / 2 (appended: the columns before keep theirs)
for _, k in ipairs({ "forget:1", "forget:2" }) do CTL_STATIC[#CTL_STATIC + 1] = k end
-- p24: the app's search keyboard up / down (appended: the columns before keep theirs)
for _, k in ipairs({ "kbd", "nokbd" }) do CTL_STATIC[#CTL_STATIC + 1] = k end
-- p27 (#541): enchant, then pick the item (appended: the columns before keep theirs)
CTL_STATIC[#CTL_STATIC + 1] = "ench"
-- p29: ask for Make Space again for the craft waiting on it (back from the Disenchant grid) (appended: the columns before keep theirs)
CTL_STATIC[#CTL_STATIC + 1] = "space"
-- p29 favorites: mark / unmark the selected recipe (the 40th and last column of the row: appended, the columns before keep theirs)
CTL_STATIC[#CTL_STATIC + 1] = "fav"
-- p29 FAVORITES, per character and per profession: WowCompanionDB.profFav[name-realm][profession id][recipe id] = true
local FAV = {}
function FAV.of(me, prof, create)
    if not (me and prof) then return nil end
    if type(WowCompanionDB) ~= "table" then if not create then return nil end; WowCompanionDB = {} end
    local db = WowCompanionDB.profFav
    if type(db) ~= "table" then if not create then return nil end; db = {}; WowCompanionDB.profFav = db end
    local mine = db[me]
    if type(mine) ~= "table" then if not create then return nil end; mine = {}; db[me] = mine end
    local k = tostring(prof)
    local set = mine[k]
    if type(set) ~= "table" then if not create then return nil end; set = {}; mine[k] = set end
    return set
end
-- the marked recipes the book still has, in id order (nil when none)
function FAV.list(me, prof, known)
    local set = FAV.of(me, prof, false)
    if not set then return nil end
    local out = {}
    for k, on in pairs(set) do local rid = tonumber(k); if on == true and rid and known[rid] then out[#out + 1] = rid end end
    table.sort(out)
    return out[1] and out or nil
end
-- p29 FULL BAGS BEFORE A CRAFT (see the tag): the craft waiting for room (want), the checks and the hand-over to Make Space. One table
local SPACE = { MAX_NEED = 8, want = nil }
-- p30 THE GAME'S WINDOW DARK FROM ITS FIRST FRAME (see the tag; defined with the controller half): S = how long the capture keeps it dark
-- waiting for the room's take (the app's round trip was ~3 s on the Thor); hooked = the window's OnShow hook is on
local PRE = { S = 6, hooked = false }

-- the secure "profopen" row: a stable column per profession for the session, and the spell each column casts
local openCols, openSpell, openLine, openDirty = {}, {}, {}, false
-- column 0 of that row is the CLOSE cell (user ruling 2026-09-30: leaving the room by touch closes the profession): a secure
-- "click" on the game's own close button, set once the game has loaded its window. The professions take columns 1 and up.
local CLOSE_COL = 0
openLine[CLOSE_COL] = "close"
local builtClose = false
-- column 1 is the BOOK cell (2026-09-30, the fix for the game's TabIndicators error that popped its Lua error window on every
-- room open): a secure CLICK on the game's own Professions button (ProfessionMicroButton → ToggleProfessionsBook). Opened that
-- way the game's window shows its BOOK first, so its controller tab list gets filled (FocusGamepad) before any recipe page is
-- chosen. The app sends it only while the window is not shown (the game's button toggles). The professions take columns 2 and up.
local BOOK_COL = 1
openLine[BOOK_COL] = "book"
local builtBook = false
local MICRO_BUTTON = "ProfessionMicroButton"
-- the game's professions window, READ only (is it shown?): never shown, hidden or changed from here (p30: its OnShow is hooked only to
-- ask the capture's preHide, which keeps it dark until the room's take: PRE)
local WIN = "ProfessionsFrame"
local function gameWin()
    local f = _G[WIN]
    if type(f) == "table" then return f end
end
local function winShown()
    local f = gameWin()
    return f ~= nil and (TB(function() return f:IsShown() end) or false)
end
local closeSlot                -- below, with the document
local castNow                  -- below, with the document
-- what each cell REALLY carries (set when TapPad runs our init, out of combat): the doc gives a profession its `oslot` only when
-- its cell casts its spell, so a tap can never open another profession while a rebuild waits for the end of a fight (pad owner)
local builtSpell = {}

-- p28 GATHERING TRACKING ON THE CARDS (issue 87's follow-up; the player, 2026-11-23: "is there any to enable herb/ore tracking? Option
-- seems greyed out in my professions tab"; the developer: "Yeah I can turn that back on"). The game's book draws Find Herbs / Find
-- Minerals as buttons on the Herbalism / Mining cards, and the room showed them inert. A card button whose spell is one of the game's
-- MINIMAP TRACKING types (matched by spell id, else by name, against C_Minimap.GetTrackingInfo) now switches that tracking:
--   * two cells per tracking on the secure "profopen" row, ON and OFF (one explicit want per tap, never a toggle), each with NO secure
--     action (type nil: the secure template does nothing); TapPad's post-hook runs onOpenTap inside the tap's own hardware click, and
--     that calls C_Minimap.SetTracking(index, want), the plain engine call the game's own minimap tracking menu makes;
--   * out of a fight only (refused, "not in a fight": nothing is called then);
--   * no CVar, binding or macro; nothing written on a Blizzard frame; nothing remembered or put back (the player's own switch, as in
--     the game's menu). A button the character has no tracking for stays inert (greyed).
-- The dots it turns on are the game's TOP-SCREEN minimap's (issue 87: add-ons cannot read them for the bottom map).
-- One table: the main chunk keeps clear of Lua 5.1's 200-local limit.
local TRK = {
    SCAN = 40,
    col = {},       -- key (spell id, else name) -> { on = column, off = column } on the "profopen" row, for the session
    at = {},        -- column -> { key, sid, n = name, want }
    built = {},     -- column -> key, once TapPad's init has put the cell on the row (only then is it published)
    bk = {},        -- a card button's table (this collect) -> its key
    now = nil,      -- the last read of the game's tracking list: { bySpell = {}, byName = {} } of { i, on, name }
}
-- the setter the game has (C_Minimap.SetTracking; the old global SetTracking), or nil
function TRK.setter()
    if type(C_Minimap) == "table" and type(C_Minimap.SetTracking) == "function" then return C_Minimap.SetTracking end
    if type(_G.SetTracking) == "function" then return _G.SetTracking end
end
-- the game's tracking list now (a table per index, or the old name, texture, active returns); a secret field counts as nothing
function TRK.read()
    local out = { bySpell = {}, byName = {} }
    local get = (type(C_Minimap) == "table" and C_Minimap.GetTrackingInfo) or _G.GetTrackingInfo
    if type(get) ~= "function" then TRK.now = out return out end
    local n = TRK.SCAN
    if type(C_Minimap) == "table" and type(C_Minimap.GetNumTrackingTypes) == "function" then
        local okN, c = CALL(C_Minimap.GetNumTrackingTypes)
        c = okN and VN(c) or nil
        if c then n = math.min(c, TRK.SCAN) end
    end
    for i = 1, n do
        local ok, a, _, c = CALL(get, i)
        if not ok or a == nil then break end
        local name, act, sid
        if type(a) == "table" then
            name = TS(function() return a.name end)
            act = TB(function() return a.active end)
            sid = TN(function() return a.spellID end)
        else
            name, act = VS(a), VB(c)
        end
        local e = { i = i, on = act == true, name = name }
        if sid then out.bySpell[sid] = e end
        if name then out.byName[name] = e end
    end
    TRK.now = out
    return out
end
-- the tracking a card button stands for: its entry in the last read, by spell id first, then by name
function TRK.entry(sid, name)
    local now = TRK.now
    if not now then return nil end
    return (sid and now.bySpell[sid]) or (name and now.byName[name]) or nil
end
-- the button's cells (made once per tracking, for the session: a column is never given to anything else)
function TRK.cells(key, sid, name)
    local c = TRK.col[key]
    if c then return c end
    local function free()
        local col = 0
        while openLine[col] ~= nil do col = col + 1 end
        return col
    end
    c = {}
    c.on = free(); openLine[c.on] = "trk"; TRK.at[c.on] = { key = key, sid = sid, n = name, want = true }
    c.off = free(); openLine[c.off] = "trk"; TRK.at[c.off] = { key = key, sid = sid, n = name, want = false }
    TRK.col[key] = c
    openDirty = true
    return c
end

-- p32 A COMPANION ADD-ON'S BUTTONS IN THIS ROOM (LevelSmith's Guide tab). THE PUBLIC HOOK for another add-on:
--     WC.professionKeys(owner, keys, fn)   owner = its name; keys = its press names, fixed for the session (24 at most);
--                                          fn(key) -> ok, why, run once per tap; returns false when there is no place for them
-- Each key gets a cell of its own on the secure "profopen" row (the pad's rows and the "prof" row's 40 columns are all taken), with NO
-- secure action, as the tracking cells: the press runs fn as add-on code, so fn must never call a game window or anything protected
-- (TapPad's rule for plain rows). The document says where they are (`gkeys`, only cells really on the row); the ack `guide` names the
-- key. One owner: the first to ask. Asking again with the same owner only replaces fn.
TRK.gk = { MAX = 24, COLS = 40, KEEP = 14, at = {}, built = {} }        -- KEEP: columns left for close / book, the professions and tracking
function WC.professionKeys(owner, keys, fn)
    local g = TRK.gk
    if type(owner) ~= "string" or owner == "" or type(keys) ~= "table" or type(fn) ~= "function" then return false end
    if g.owner then
        if g.owner ~= owner then return false end
        g.fn = fn
        return true
    end
    local n = 0
    for _, k in ipairs(keys) do
        if type(k) ~= "string" or k == "" or #k > 32 then return false end
        n = n + 1
    end
    if n == 0 or n > g.MAX then return false end
    -- from the row's end down: the professions and the tracking cells take theirs from the start
    local cols, col = {}, g.COLS - 1
    for i = 1, n do
        while col >= g.KEEP and openLine[col] ~= nil do col = col - 1 end
        if col < g.KEEP then return false end
        cols[i] = col
        col = col - 1
    end
    g.owner, g.fn = owner, fn
    for i, k in ipairs(keys) do openLine[cols[i]] = "guide"; g.at[cols[i]] = k end
    openDirty = true
    if WC.professionsOpenRow then WC.professionsOpenRow() end
    return true
end
-- the keys whose cells are on the row now (the pad publishes it), or nil
function TRK.gk.doc()
    local g = TRK.gk
    if not g.owner then return nil end
    local d = WC.pad and WC.pad.describe() or nil
    if not (d and d.rows and d.rows.profopen) then return nil end
    local out, any = {}, false
    for col, k in pairs(g.at) do if g.built[col] then out[k] = col; any = true end end
    return any and out or nil
end

-- The "profsel" row's columns are mapped here, not by TapPad's slot namespace: key c = column c,
-- claimed once at load so the namespace never frees or quarantines anything.
local function claimSelColumns()
    if not WC.pad then return end
    for c = 0, SEL_COLS - 1 do WC.pad.slotFor("profsel", c) end
end

local function ctlSlot(key)
    return WC.pad and WC.pad.slotFor("profctl", key) or nil
end

-- ---------------------------------------------------------------- professions (the Overview)

local cardButtons              -- below: the card's buttons, as the game's book draws them
local function spellIDAt(offset)
    local ok, info = CALL(function()
        return C_SpellBook.GetSpellBookItemInfo(offset + 1, Enum.SpellBookSpellBank.Player)
    end)
    if ok and type(info) == "table" then return SN(function() return info.spellID end) end
end

-- THE CARD BUTTONS (user ruling 2026-09-30, "Copy the game"): the game's book draws each profession's spells as square buttons
-- on its card (camelot ProfessionsBookFrameMixin:FormatProfession: 1..numSpells, at most 2). A button whose spell has a recipe
-- window opens it (ProfessionSpellButtonMixin:OnClick casts it); the others do their own thing in the game (Fishing, Find
-- Minerals) and stay inert in the room (the user's "no spell casting" ruling). `o` marks the one the secure open cell casts.
-- p28: except a TRACKING button (Find Herbs, Find Minerals...): `trk` 1 / 0, and `ton` / `toff` = its cells (see TRK above).
local BTN_MAX = 2
cardButtons = function(off, n, openSpellID)
    local out = {}
    for k = 1, math.min(n, BTN_MAX) do
        local sp = spellIDAt(off + k - 1)
        local b = { n = TS(function() return C_SpellBook.GetSpellBookItemName(off + k, Enum.SpellBookSpellBank.Player) end),
                    icon = TN(function() return C_SpellBook.GetSpellBookItemTexture(off + k, Enum.SpellBookSpellBank.Player) end) }
        b.rec = (sp and TB(function() return C_TradeSkillUI.CanTradeSkillShowCraftingUI(sp) end)) or false
        b.o = (openSpellID ~= nil and sp == openSpellID) or nil
        -- p28: a tracking the character has (and a setter the game has): trk 1 on / 0 off, and its ON / OFF cells once on the row
        local te = (not b.rec) and TRK.setter() and TRK.entry(sp, b.n) or nil
        if te then
            local key = sp or b.n
            TRK.cells(key, sp, b.n)
            b.trk = te.on and 1 or 0
            TRK.bk[b] = key             -- its cells are published after the row's rebuild (collectProfessions' end)
        end
        out[#out + 1] = b
    end
    return out
end

-- The game's order (GetProfessions): 1-2 the main professions, then the secondary ones. The
-- camelot book reads them as prof1, prof2, firstAid, fishing, cooking; its tabs take up to 7.
function WC.collectProfessions()
    local list = {}
    local ok, p1, p2, p3, p4, p5, p6, p7 = CALL(GetProfessions)
    if not ok then return list end
    TRK.read()                          -- p28: the game's tracking list, once per collect (the card buttons read it)
    TRK.bk = {}
    local idx = { p1, p2, p3, p4, p5, p6, p7 }
    for pos = 1, 7 do
        local i = VN(idx[pos])
        if i then
            local okI, name, icon, rank, maxRank, numSpells, spellOffset, skillLine, rankModifier =
                CALL(GetProfessionInfo, i)
            local id = okI and VN(skillLine) or nil
            if id then
                local e = {
                    pos = pos, main = pos <= 2, id = id,
                    name = VS(name), icon = VN(icon) or VS(icon),
                    rank = VN(rank), max = VN(maxRank), mod = VN(rankModifier),
                }
                if e.mod == 0 then e.mod = nil end
                local off = VN(spellOffset)
                local spell = off and spellIDAt(off)
                -- the game's own test for "this profession has a crafting page" (its tab code)
                e.craft = (spell and TB(function()
                    return C_TradeSkillUI.CanTradeSkillShowCraftingUI(spell) end)) or false
                if e.craft and spell then
                    local col = openCols[id]
                    if not col then
                        col = 0
                        while openLine[col] ~= nil do col = col + 1 end
                        openCols[id] = col
                    end
                    if openSpell[col] ~= spell or openLine[col] ~= id then openSpell[col], openLine[col], openDirty = spell, id, true end
                    e.oslot, e.ospell = col, spell
                end
                e.btn = off and cardButtons(off, VN(numSpells) or 0, e.craft and spell or nil) or nil
                list[#list + 1] = e
            end
        end
    end
    -- an unlearned profession's cell casts nothing any more (its column is not given to another for the session)
    local listed = {}
    for _, e in ipairs(list) do if e.oslot then listed[e.oslot] = true end end
    for col in pairs(openSpell) do if not listed[col] and openSpell[col] ~= false then openSpell[col], openDirty = false, true end end
    if openDirty and WC.professionsOpenRow then WC.professionsOpenRow() end
    for _, e in ipairs(list) do
        if e.oslot ~= nil and builtSpell[e.oslot] ~= e.ospell then e.oslot = nil end
        -- p28: a tracking button's ON / OFF cells, only once they really sit on the row (a fight's rebuild waits)
        for _, b in ipairs(e.btn or {}) do
            local key = TRK.bk[b]
            local c = key and TRK.col[key]
            if c then
                b.ton = (TRK.built[c.on] == key) and c.on or nil
                b.toff = (TRK.built[c.off] == key) and c.off or nil
            end
        end
    end
    return list
end

-- ---------------------------------------------------------------- the open profession

local function foreign()
    -- a linked profession (from chat), a guild view or an NPC crafting window is not the player's
    -- own list: the app must not store it as "last seen", and no action applies to it
    return TB(function() return C_TradeSkillUI.IsTradeSkillLinked() end)
        or TB(function() return C_TradeSkillUI.IsTradeSkillGuild() end)
        or TB(function() return C_TradeSkillUI.IsNPCCrafting() end)
        or false
end

local function baseInfo()
    local ok, info = CALL(function() return C_TradeSkillUI.GetBaseProfessionInfo() end)
    if ok and type(info) == "table" then return info end
end

-- The line the game's own list and rank bar use (Professions.GetProfessionInfo): the CHILD
-- profession, or the base one when there is no child (professionID 0, some NPC windows).
local function listInfo(base)
    local ok, info = CALL(function() return C_TradeSkillUI.GetChildProfessionInfo() end)
    local cid = ok and type(info) == "table" and SN(function() return info.professionID end) or nil
    if cid and cid ~= 0 then return info, cid end
    return base, base and SN(function() return base.professionID end) or nil
end

local function itemBits(itemID)
    local name = TS(function() return C_Item.GetItemNameByID(itemID) end)
    if not name then
        -- not cached yet: ask for it; GET_ITEM_INFO_RECEIVED brings a new document
        st.itemsWaiting = true
        CALL(function() C_Item.RequestLoadItemDataByID(itemID) end)
    end
    return name,
        TN(function() return C_Item.GetItemIconByID(itemID) end),
        TN(function() return C_Item.GetItemQualityByID(itemID) end)
end

local function schematic(rid, r)
    local ok, sc = CALL(C_TradeSkillUI.GetRecipeSchematic, rid, false)
    if not ok or type(sc) ~= "table" then return end
    local out = SN(function() return sc.outputItemID end)
    if out then
        local name, icon, q = itemBits(out)
        r.out = { item = out, name = name, icon = icon, q = q,
                  min = SN(function() return sc.quantityMin end),
                  max = SN(function() return sc.quantityMax end) }
    end
    local reag = {}
    local okS, slots = CALL(function() return sc.reagentSlotSchematics end)
    if okS and type(slots) == "table" then
        for _, slot in ipairs(slots) do
            local kind = SN(function() return slot.reagentType end)
            local required = S(function() return slot.required end)
            -- basic reagents only: camelot has no optional / finishing reagents in its window
            if kind == BASIC and required ~= false then
                local need = SN(function() return slot.quantityRequired end)
                local item = SN(function() return slot.reagents[1].itemID end)
                local cur = SN(function() return slot.reagents[1].currencyID end)
                if item then
                    local name, icon, q = itemBits(item)
                    reag[#reag + 1] = { item = item, need = need, name = name, icon = icon, q = q }
                elseif cur then
                    reag[#reag + 1] = { cur = cur, need = need }
                end
            end
        end
    end
    r.reag = reag
end

local function requirements(rid)
    local out = {}
    local ok, list = CALL(C_TradeSkillUI.GetRecipeRequirements, rid)
    if ok and type(list) == "table" then
        for _, q in ipairs(list) do
            local name = TS(function() return q.name end)
            if name then out[#out + 1] = { name = name, met = TB(function() return q.met end) or false } end
        end
    end
    if #out > 0 then return out end
end

-- Seconds left, only while the recipe cannot be crafted because of it (the game's own test:
-- a cooldown with no charge left).
local function cooldown(rid)
    local ok, cd, _, charges = CALL(C_TradeSkillUI.GetRecipeCooldown, rid)
    if not ok then return nil end
    cd, charges = VN(cd), VN(charges)
    if cd and cd > 0 and not (charges and charges > 0) then return math.floor(cd + 0.5) end
end

local function categories(recipes)
    local cats, seen = {}, {}
    local function add(cid)
        if not cid or seen[cid] then return end
        seen[cid] = true
        local ok, info = CALL(C_TradeSkillUI.GetCategoryInfo, cid)
        if not ok or type(info) ~= "table" then return end
        local parent = SN(function() return info.parentCategoryID end)
        cats[#cats + 1] = { id = cid, name = TS(function() return info.name end), parent = parent,
                            ord = SN(function() return info.uiOrder end) }
        add(parent)
    end
    for _, r in ipairs(recipes) do add(r.cat) end
    return cats
end

-- Which recipes get a "profsel" column: every one while they fit. When there are more than 40,
-- the ones Create and Track need come first (can be made now, tracked, selected); a recipe keeps its
-- column while it is present, and one without a column is shown by the app as not selectable.
local function mapSelColumns(recipes)
    local present, rank = {}, {}
    for i, r in ipairs(recipes) do
        present[r.id] = true
        local p = 3
        if r.id == st.sel then p = 0 elseif (r.n or 0) > 0 then p = 1 elseif r.track then p = 2 end
        rank[r.id] = p * 10000 + i
    end
    local byRecipe = {}
    for c = 0, SEL_COLS - 1 do
        local rid = st.selMap[c]
        if rid and not present[rid] then st.selMap[c] = nil; rid = nil end
        if rid then byRecipe[rid] = c end
    end
    local order = {}
    for _, r in ipairs(recipes) do order[#order + 1] = r.id end
    table.sort(order, function(a, b) return rank[a] < rank[b] end)
    for _, rid in ipairs(order) do
        if not byRecipe[rid] then
            local free
            for c = 0, SEL_COLS - 1 do if not st.selMap[c] then free = c break end end
            if not free then
                -- full: take the column of the lowest-ranked holder, if it ranks below this one
                local worst, worstRank
                for c = 0, SEL_COLS - 1 do
                    local holder = st.selMap[c]
                    if not worstRank or rank[holder] > worstRank then worst, worstRank = c, rank[holder] end
                end
                if worst and worstRank > rank[rid] and math.floor(worstRank / 10000) > math.floor(rank[rid] / 10000) then
                    byRecipe[st.selMap[worst]] = nil
                    free = worst
                end
            end
            if free == nil then break end
            st.selMap[free] = rid
            byRecipe[rid] = free
        end
    end
    for _, r in ipairs(recipes) do r.slot = byRecipe[r.id] end
end

-- THE CRAFTED ITEM'S OWN TOOLTIP (the user, 2026-09-30: "for half the Items in professions, I have no idea what I am crafting
-- because theirs no description on them either- which honestly could just be above the reagents"): the game's tooltip lines for
-- what a recipe makes, the same the game's crafting page shows on its output icon (GameTooltip:SetRecipeResultItem), READ through
-- C_TooltipInfo (else the output item's own, by id). Read once per recipe and kept for the session, a few per tick while a
-- profession is open (a whole book at once would be a hitch). Same line format as Bags / Interact: t / c = left text and its
-- colour "rrggbb", r / rc = right text and colour. A secret or unreadable line is left out, never guessed; an item the client
-- has not loaded yet ("Retrieving item information") is asked again when the game loads it, at most TIP_TRIES times.
local TIP_MAX, TIP_PER_TICK, TIP_TRIES = 16, 6, 5
local tipCache = {}                 -- recipe id -> lines, or false (the game has no tooltip for it)
-- p31 THE REAGENTS' OWN TOOLTIPS (a player's report on 1.0.60, "profession tooltips dont appear"; the user's pick 2026-12-19): the
-- room shows a reagent's tooltip in a card when it is tapped or the cursor is on it, as Bags does. Read the same way as the made
-- item's (the game's C_TooltipInfo.GetItemByID, the same lines, the same retries while the client loads the item), in the SAME queue
-- and per-tick budget, once per ITEM (a reagent is shared by many recipes) and kept for the session. Their queue keys are "i" .. id
-- (a recipe's key is its number), so the two never meet in tipQueued / tipTries.
local itemTipCache = {}             -- reagent item id -> lines, or false
local tipQueue, tipQueued, tipTries = {}, {}, {}
local tipFresh = false              -- p31: a tooltip was read since the book was last sent for one (tipTick)
local function hexOf(col)
    if type(col) ~= "table" then return nil end
    local r = TN(function() return col.r end); local g = TN(function() return col.g end); local b = TN(function() return col.b end)
    if not (r and g and b) then return nil end
    local function h(v) return math.max(0, math.min(255, math.floor(v * 255 + 0.5))) end
    return string.format("%02x%02x%02x", h(r), h(g), h(b))
end
local function tipText(v)
    local t = TS(function() return v end)
    if t and t:byte(1) and t:byte(1) > 3 then return t end
    return nil
end
-- lines, false (none), or nil (not loaded yet: ask again later)
local function linesOf(fn, wait)
    local ok, data = CALL(fn)
    if not ok or type(data) ~= "table" then return false end
    local n = SN(function() return #data.lines end) or 0
    local out, pending = {}, false
    for i = 1, math.min(n, TIP_MAX) do
        local okL, ln = CALL(function() return data.lines[i] end)
        if okL and type(ln) == "table" then
            local t = tipText(ln.leftText)
            if t then
                if wait and t == wait then pending = true end
                local row = { t = t, c = hexOf(ln.leftColor) }
                local rt = tipText(ln.rightText)
                if rt then row.r = rt; row.rc = hexOf(ln.rightColor) end
                out[#out + 1] = row
            end
        end
    end
    if pending then return nil end
    return #out > 0 and out or false
end
local function readTip(q)
    local api = C_TooltipInfo
    if type(api) ~= "table" then return false end
    local wait = TS(function() return RETRIEVING_ITEM_INFO end)
    if q.reag then                  -- p31: a reagent, by its item id
        if type(api.GetItemByID) ~= "function" then return false end
        return linesOf(function() return api.GetItemByID(q.reag) end, wait)
    end
    local lines = false
    if type(api.GetRecipeResultItem) == "function" then
        lines = linesOf(function() return api.GetRecipeResultItem(q.id) end, wait)
    end
    if lines == false and q.item and type(api.GetItemByID) == "function" then
        lines = linesOf(function() return api.GetItemByID(q.item) end, wait)
    end
    return lines
end
local function queueTip(rid, item)
    if tipQueued[rid] or (tipTries[rid] or 0) >= TIP_TRIES then return end
    tipQueued[rid] = true
    tipQueue[#tipQueue + 1] = { id = rid, item = item }
end
-- p31: a reagent's tooltip into the same queue; true while it is still to be read (queued or retrying), for the book's `tipw`
local function queueItemTip(item)
    local k = "i" .. item
    if (tipTries[k] or 0) >= TIP_TRIES then return false end
    if not tipQueued[k] then
        tipQueued[k] = true
        tipQueue[#tipQueue + 1] = { id = k, reag = item }
    end
    return true
end
-- p31: the map as sent: only the reagents with lines (false = none, or not read yet: left out)
local function rtipOut(m)
    local out = {}
    for k, v in pairs(m) do if v then out[k] = v end end
    return out
end
-- The open profession's recipe book. nil while nothing is open or the data is not ready.
function WC.collectRecipes()
    if not st.open then return nil end
    if TB(function() return C_TradeSkillUI.IsTradeSkillReady() end) == false then return nil end
    local base = baseInfo()
    local id = base and SN(function() return base.professionID end)
    if not id then return nil end
    local info, lineID = listInfo(base)
    tally = { secret = 0, threw = 0 }
    st.itemsWaiting, st.tipsWaiting = false, false

    local recipes = {}
    local rtip, rtipN, tipWait = {}, 0, 0       -- p31: the reagents' tooltips (by item id, as a string key) and what is still read
    local ok, ids = CALL(function() return C_TradeSkillUI.GetAllRecipeIDs() end)
    if ok and type(ids) == "table" then
        for _, raw in ipairs(ids) do
            local rid = VN(raw)
            local okR, ri = false, nil
            if rid then okR, ri = CALL(C_TradeSkillUI.GetRecipeInfo, rid) end
            if okR and type(ri) == "table"
               and TB(function() return ri.learned end) == true
               -- a higher rank of a recipe the list already has (the game shows the first rank)
               and not SN(function() return ri.previousRecipeID end)
               and TB(function() return C_TradeSkillUI.IsRecipeInSkillLine(rid, lineID) end) ~= false then
                local r = {
                    id = rid,
                    name = TS(function() return ri.name end),
                    cat = SN(function() return ri.categoryID end),
                    icon = SN(function() return ri.icon end),
                    diff = SN(function() return ri.relativeDifficulty end),
                    ups = SN(function() return ri.numSkillUps end),
                    -- the game sorts a category's recipes by these (its SortCategoryData): the
                    -- level at which it turns grey (higher first), the item level, then the name
                    triv = SN(function() return ri.maxTrivialLevel end),
                    ilvl = SN(function() return ri.itemLevel end),
                    multi = TB(function() return ri.canCreateMultiple end),
                    ench = TB(function() return ri.isEnchantingRecipe end) or nil,
                    dis = TB(function() return ri.disabled end) or nil,
                    why = TS(function() return ri.disabledReason end),
                    n = SN(function() return C_TradeSkillUI.GetCraftableCount(rid) end),
                    track = TB(function() return C_TradeSkillUI.IsRecipeTracked(rid, false) end) or nil,
                    req = requirements(rid),
                    cd = cooldown(rid),
                    desc = clean(TS(function() return C_TradeSkillUI.GetRecipeDescription(rid, {}, nil) end)),
                }
                if r.ups and r.ups <= 1 then r.ups = nil end
                schematic(rid, r)
                local tip = tipCache[rid]
                if tip then r.tip = tip
                elseif tip == nil then
                    queueTip(rid, r.out and r.out.item)
                    if (tipTries[rid] or 0) < TIP_TRIES then tipWait = tipWait + 1 end
                end
                -- p31: each reagent's own tooltip, once per item for the whole book
                for _, g in ipairs(r.reag or {}) do
                    local key = g.item and tostring(g.item)
                    if key and rtip[key] == nil then
                        local lines = itemTipCache[g.item]
                        if lines then rtip[key] = lines; rtipN = rtipN + 1
                        elseif lines == nil then
                            rtip[key] = false               -- seen in this book (left out of the document below)
                            if queueItemTip(g.item) then tipWait = tipWait + 1 end
                        else rtip[key] = false end
                    end
                end
                recipes[#recipes + 1] = r
            end
        end
    end

    st.known = {}
    for _, r in ipairs(recipes) do st.known[r.id] = r end
    st.bookId = id                  -- p29 favorites: the profession they are kept under
    if st.sel and not st.known[st.sel] then st.sel = nil end
    mapSelColumns(recipes)

    local mod = SN(function() return info.skillModifier end)
    return {
        v = PV,
        who = who(),                -- whose book this is: the app keeps it per character
        id = id,                    -- the base skill line: the Overview's `id`, what open:<id> opens
        line = (lineID ~= id) and lineID or nil,
        name = TS(function() return base.professionName end),
        rank = SN(function() return info.skillLevel end),
        max = SN(function() return info.maxSkillLevel end),
        mod = (mod and mod ~= 0) and mod or nil,
        foreign = foreign() or nil,
        n = #recipes,
        cats = categories(recipes),
        r = recipes,
        fav = (not foreign()) and FAV.list(who(), id, st.known) or nil,      -- p29: this character's favorites here
        rtip = rtipN > 0 and rtipOut(rtip) or nil,                           -- p31: the reagents' tooltips, item id -> lines
        tipw = tipWait > 0 and tipWait or nil,                               -- p31: tooltips still being read (made items and reagents)
        waiting = st.itemsWaiting or nil,
        sec = { secret = tally.secret, threw = tally.threw },
    }
end

-- THE GAME'S OWN WORDS for the room (UI Art's SPEC: the title, the search hint, the buttons, the filter
-- lines, the book's empty places), read from the client's global strings so they are in the player's
-- language. Names read from Blizzard's professions source (camelot); a missing one is simply left out.
local WORDS = {
    title = "TRADE_SKILLS", search = "SEARCH", create = "CREATE_PROFESSION", createAll = "PROFESSIONS_CREATE_ALL",
    createAllFmt = "PROFESSIONS_CREATE_ALL_FORMAT", track = "PROFESSIONS_TRACK_RECIPE", reagents = "REAGENTS", cancel = "CANCEL",
    requires = "PROFESSIONS_REQUIRED_TOOLS", cooldown = "COOLDOWN_REMAINING", skillUp = "TRADESKILL_FILTER_HAS_SKILL_UP",
    makeable = "CRAFT_IS_MAKEABLE", slots = "TRADESKILL_FILTER_SLOTS", first = "PROFESSIONS_FIRST_PROFESSION",
    second = "PROFESSIONS_SECOND_PROFESSION", missing = "PROFESSIONS_MISSING_PROFESSION", combat = "ERR_NOT_IN_COMBAT",
    enchant = "ENSCRIBE",           -- p27: the button's word for an enchant (the game's "Enchant")
    -- the book's EMPTY small places, as the game fills them (camelot book templates: missingHeader / missingText)
    cookName = "PROFESSIONS_COOKING", cookMissing = "PROFESSIONS_COOKING_MISSING",
    fishName = "PROFESSIONS_FISHING", fishMissing = "PROFESSIONS_FISHING_MISSING",
    faidName = "PROFESSIONS_FIRST_AID", faidMissing = "PROFESSIONS_FIRST_AID_MISSING",
}
local function words()
    local out = {}
    -- plain text: the game's colour markup out ("|cnNORMAL_FONT_COLOR:Requires:|r %s" drew raw in a room: Home, 2026-09-30)
    for k, g in pairs(WORDS) do out[k] = clean(TS(function() return _G[g] end)) end
    return out
end

-- the close cell's column, only while it really clicks the game's button and the pad publishes the row
closeSlot = function()
    local d = builtClose and WC.pad and WC.pad.describe() or nil
    if d and d.rows and d.rows.profopen then return CLOSE_COL end
end
-- the book cell's column, the same way
local function bookSlot()
    local d = builtBook and WC.pad and WC.pad.describe() or nil
    if d and d.rows and d.rows.profopen then return BOOK_COL end
end

-- The cast the game is running for the craft (the user, 2026-09-30: "the actual crafting timer did not fill at all"): its
-- length and how far in it is, in ms, when this document is written. The app starts its bar at (now - el) and fills it over d.
castNow = function()
    local c = st.cast
    if not c then return nil end
    local now = SN(function() return GetTime() end)
    if not now then return nil end
    local el = math.floor(now * 1000 - c.s)
    if el < 0 then el = 0 end
    return { d = c.e - c.s, el = el }
end

-- The small, always-sent document.
function WC.collectProf()
    tally = { secret = 0, threw = 0 }
    local list = WC.collectProfessions()
    local ctl = {}
    for _, k in ipairs(CTL_STATIC) do ctl[k] = ctlSlot(k) end
    -- CLASS-ONLY LINES (user ruling 2026-09-28 22:15): nothing here is per class. The list is what the game
    -- returns for THIS character, so a rogue's Poisons appears for a rogue only. A line the game opens in
    -- this window but does not list (a hunter's Beast Training, if Forever opens it here) is still named,
    -- so the room can tell instead of showing a book it cannot place.
    local openName, openListed
    if st.open and st.openID then
        local b = baseInfo()
        openName = b and TS(function() return b.professionName end) or nil
        openListed = false
        for _, e in ipairs(list) do if e.id == st.openID then openListed = true end end
    end
    local doc = {
        who = who(),
        v = PV,
        list = list,
        open = st.open and st.openID or nil,
        openName = openName,
        openListed = openListed,
        foreign = (st.open and foreign()) or nil,
        sel = st.sel,
        selName = st.sel and st.known[st.sel] and st.known[st.sel].name or nil,
        busy = st.busy and { id = st.busy.id, n = st.busy.n, made = st.made, cast = castNow(),
                             left = SN(function() return C_TradeSkillUI.GetRemainingRecasts() end) } or nil,
        cb = TB(function() return UnitAffectingCombat("player") end),
        ctl = ctl,
        pad = WC.pad and WC.pad.describe() or nil,
        padFull = padFull,
        held = ctlr.held or nil,
        tabs = (ctlr.held and ctlr.tabs) or nil,
        cslot = closeSlot(),
        bslot = bookSlot(),
        gkeys = TRK.gk.doc(),                              -- p32: a companion add-on's buttons (WC.professionKeys)
        win = st.win or nil,
        mode = ctlr.want and ctlr.mode or nil,
        back = (ctlr.held and ctlr.backOn) or nil,
        bstop = (ctlr.held and ctlr.stopOn) or nil,        -- B cancels the craft now (the room shows B Cancel)
        kbd = (ctlr.held and ctlr.kbd) or nil,             -- p24: the app's keyboard types the search (B is the room's)
        heldWhy = (not ctlr.held) and ctlr.want and ctlr.why or nil,
        str = words(),
        sec = { secret = tally.secret, threw = tally.threw },
    }
    return doc
end

-- ---------------------------------------------------------------- emission

local lastProf, lastRec = nil, nil

-- Collect both documents and send what changed. Returns true when something was written.
-- Does NOT push: callers decide, so a heartbeat ride-along costs no flush of its own.
local function emit(force)
    local wrote = false
    local rec = WC.collectRecipes()
    if rec then
        local key = WC.encode(rec)
        if key ~= lastRec or force then
            lastRec = key
            local fbOut = { type = "profrec", p = rec }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { p = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
            wrote = true
        end
    end
    local prof = WC.collectProf()
    local key = WC.encode(prof)
    if key ~= lastProf or force then
        lastProf = key
        local fbOut = { type = "prof", p = prof }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { p = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
        wrote = true
    end
    return wrote
end
WC.emitProfessions = emit

-- Trade skill events come in bursts (a bag update per reagent used), so coalesce.
local queued = false
local function soon()
    if queued then return end
    queued = true
    C_Timer.After(0.25, function()
        queued = false
        if emit(false) then WC.push() end
    end)
end

-- the crafted items' and the reagents' tooltips (above): a few per tick (the 0.1 s window ticker); when the queue empties and ANY
-- tooltip was read since the book was last sent for one, the book is sent again. p31: before, only a read in the LAST tick sent it,
-- so a queue that ended on items still loading held back every line read in the ticks before (until the next event re-sent the book)
local function tipTick()
    if #tipQueue == 0 then return end
    if not st.open then tipQueue, tipQueued, tipFresh = {}, {}, false return end
    for _ = 1, TIP_PER_TICK do
        local q = table.remove(tipQueue, 1)
        if not q then break end
        tipQueued[q.id] = nil
        local lines = readTip(q)
        if lines == nil then
            tipTries[q.id] = (tipTries[q.id] or 0) + 1      -- not loaded yet: GET_ITEM_INFO_RECEIVED asks again
            st.tipsWaiting = true
        else
            if q.reag then itemTipCache[q.reag] = lines else tipCache[q.id] = lines end
            tipFresh = true
        end
    end
    if tipFresh and #tipQueue == 0 then tipFresh = false; soon() end
end

local function refreshOpen()
    local info = baseInfo()
    st.openID = info and SN(function() return info.professionID end) or nil
end

local BLOCKED_CAP = 5
local blockedCount = 0
local ERROR_WINDOW = 5          -- seconds after a room action in which the game's error text is the room's
local lastActionAt = -1000

local function closed()
    st.open, st.openID, st.busy = false, nil, nil
    st.sel, st.known, st.selMap = nil, {}, {}
    lastRec = nil                   -- the next open always sends its list, even if unchanged
end

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, event, ...)
    if event == "TRADE_SKILL_SHOW" then
        st.open = true
        refreshOpen()
        if PRE.now then PRE.now("show") end        -- p30: before the game draws its window (this event, or its OnShow below)
        padWindow(true)
        if not builtClose and WC.professionsOpenRow then WC.professionsOpenRow() end   -- TapPad queues it in combat
    elseif event == "TRADE_SKILL_CLOSE" then
        closed()
        if PRE.cancel then PRE.cancel() end         -- p30: the window back to its own alpha for the next open
        padWindow(false)
    elseif event == "TRADE_SKILL_DATA_SOURCE_CHANGED" then
        local before = st.openID
        refreshOpen()
        if st.openID ~= before then
            -- another profession: its recipes are new keys, and a stale select tap only selects
            st.selMap, st.sel, st.known, lastRec = {}, nil, {}, nil
        end
    elseif event == "UPDATE_TRADESKILL_CAST_STOPPED" then
        st.busy, st.cast = nil, nil
    elseif event == "UNIT_SPELLCAST_START" then
        -- the craft's cast began (one per item): its start and end, the game's own numbers (UnitCastingInfo, ms)
        if not st.busy or V((...)) ~= "player" then return end
        local ok, _, _, _, startMS, endMS = CALL(UnitCastingInfo, "player")
        startMS, endMS = VN(startMS), VN(endMS)
        st.cast = (ok and startMS and endMS and endMS > startMS) and { s = startMS, e = endMS } or nil
    elseif event == "UNIT_SPELLCAST_STOP" or event == "UNIT_SPELLCAST_SUCCEEDED" then
        if V((...)) ~= "player" then return end
        st.cast, st.castEnd = nil, GetTime()
    elseif event == "UNIT_SPELLCAST_INTERRUPTED" or event == "UNIT_SPELLCAST_FAILED" then
        -- these fire for every unit in sight: only the player's own, and only while crafting
        if not st.busy or V((...)) ~= "player" then return end
        st.busy, st.cast = nil, nil
    elseif event == "TRADE_SKILL_ITEM_CRAFTED_RESULT" then
        local data = ...
        if type(data) == "table" then
            st.made = st.made + 1
            local item = SN(function() return data.itemID end)
            WC.send(WC.encode({ type = "profmade", v = PV, item = item,
                                qty = SN(function() return data.quantity end),
                                name = item and TS(function() return C_Item.GetItemNameByID(item) end) or nil }))
            if st.busy and st.made >= st.busy.n then st.busy = nil end
        end
    elseif event == "TRADE_SKILL_CRAFT_BEGIN" then
        if st.busy then st.busy.started = true end
    elseif event == "ADDON_ACTION_BLOCKED" or event == "ADDON_ACTION_FORBIDDEN" then
        -- A protected call from this file is refused silently (no Lua error), so this is the only
        -- proof. CAPPED: on 2026-09-28 an uncapped reporter turned a taint flood into freezes.
        local who, fn = V((...)), V((select(2, ...)))
        if who ~= ADDON then return end
        blockedCount = blockedCount + 1
        if blockedCount <= BLOCKED_CAP then
            WC.send(WC.encode({ type = "profack", op = "blocked", ok = false, v = PV,
                                why = type(fn) == "string" and fn:sub(1, 80) or nil,
                                n = blockedCount, last = blockedCount == BLOCKED_CAP or nil }))
            WC.push()
        end
        return
    elseif event == "UI_ERROR_MESSAGE" then
        -- The game's red error text, for the room's foot (SPEC 4.3: "refused by the game", 3 s). Only in
        -- the few seconds after one of the room's own actions: the rest is the Chat room's.
        if GetTime() - lastActionAt > ERROR_WINDOW then return end
        local _, msg = ...
        msg = V(msg)
        if type(msg) == "string" and msg ~= "" and SPACE.refused then SPACE.refused(msg) end     -- p29: a refused craft is no craft
        if type(msg) == "string" and msg ~= "" then
            WC.send(WC.encode({ type = "profack", op = "error", ok = false, v = PV, why = msg:sub(1, 120) }))
            WC.push()
            -- refused because of the fight (the game's own words for it): the capture's red flash (v8)
            if fightRefused and (msg == TS(function() return ERR_NOT_IN_COMBAT end)
                                 or msg == TS(function() return SPELL_FAILED_AFFECTING_COMBAT end)) then
                fightRefused()
            end
        end
        return
    elseif event == "PLAYER_REGEN_ENABLED" then
        retake()
    elseif event == "PLAYER_INTERACTION_MANAGER_FRAME_HIDE" then
        -- an NPC window took the controller from us (lost "npc"); when it closes, ask again, a moment later so the
        -- capture has let it go first
        C_Timer.After(0.3, function() retake() end)
        return
    elseif event == "GET_ITEM_INFO_RECEIVED" then
        -- fires for every item the client loads: only when a recipe of ours is waiting for a name
        if not (st.open and (st.itemsWaiting or st.tipsWaiting)) then return end
    elseif event == "BAG_UPDATE_DELAYED" then
        if not st.open then return end          -- only the open list's counts depend on the bags
    end
    soon()
end)
local WANT = {
    "PLAYER_ENTERING_WORLD", "SKILL_LINES_CHANGED", "NEW_RECIPE_LEARNED",
    "TRADE_SKILL_SHOW", "TRADE_SKILL_CLOSE", "TRADE_SKILL_LIST_UPDATE",
    "TRADE_SKILL_DATA_SOURCE_CHANGED", "TRACKED_RECIPE_UPDATE",
    "UPDATE_TRADESKILL_CAST_STOPPED", "TRADE_SKILL_ITEM_CRAFTED_RESULT", "TRADE_SKILL_CRAFT_BEGIN",
    "ADDON_ACTION_BLOCKED", "ADDON_ACTION_FORBIDDEN", "UI_ERROR_MESSAGE", "PLAYER_INTERACTION_MANAGER_FRAME_HIDE",
    "UNIT_SPELLCAST_INTERRUPTED", "UNIT_SPELLCAST_FAILED",
    "UNIT_SPELLCAST_START", "UNIT_SPELLCAST_STOP", "UNIT_SPELLCAST_SUCCEEDED",
    "BAG_UPDATE_DELAYED", "GET_ITEM_INFO_RECEIVED",
    "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED",
    "MINIMAP_UPDATE_TRACKING",          -- p28: a tracking switched (from the room or the game's own menu): the cards' trk again
}
local missing = {}
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", professions = PV, missingEvents = missing })) end)
end

-- RIDE THE CORE HEARTBEAT, as Quests does: re-sending both documents every 15 s costs no flush of
-- its own, and it is how the app gets them back after it restarts.
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "professions", function(reason)
        if RIDE[reason] then emit(true) end
    end)
end

-- ---------------------------------------------------------------- the controller (a guest of the shared capture)
-- While the room is on the bottom screen the controller belongs to it (UI Art's SPEC 5): the app taps `hold` when the room
-- shows and `free` when it is left. We are a GUEST of interact's WowCompanion.capture (version 1): it takes the eight
-- buttons from the game, gives them to us (the D-pad on the press, A / B / X / Y on the release) and puts the game's own
-- professions window to alpha 0 by NAME (spec.hide). This file never touches that frame itself. The app owns the glow (the
-- list's order, the search and the filter are its own), so every press is relayed as {"type":"profpad"} and the app sends
-- at most one tap for it. The capture is never held in combat; after a fight or an NPC window it is asked for again, only
-- while the room still wants it.
local GUEST = "professions"

local function capture()
    local c = WC.capture
    if type(c) == "table" and (c.version or 0) >= 1 and type(c.take) == "function" and type(c.release) == "function" then return c end
end

local CAP_SPEC_HIDE = { WIN }                         -- the game's window the capture keeps dark while the room holds it (spec.hide)
local CLOSE_BUTTON = "ProfessionsFrameCloseButton"   -- the game's own close button (PortraitFrameTemplate's $parentCloseButton)

-- p30 NO TOP-SCREEN FLASH. A profession cast from the tap-to-cast bar, a pad binding or the Spellbook opens the game's window while the
-- room is not up: the app follows (CompanionHost "prof": ProfessionsModel.follows - the player's own profession, listed by the game),
-- shows the room and taps `page`, and only that take put the window to alpha 0 (spec.hide), ~3 s later. Now the window is dark from its
-- first frame: the capture's preHide (v24) at TRADE_SKILL_SHOW and in the window's OnShow (whichever comes first; both run before the
-- game draws it). The same gates the app follows by: the open line is one GetProfessions lists, and not foreign (linked, guild, an NPC's).
-- The capture does the alpha (and its shields), as for the take; ALPHA ONLY (a fight allows it), nothing is called on the game, no CVar,
-- binding or macro; the window comes back by itself if the room's take does not come within PRE.S s (the app not there), when it
-- closes, or when the capture's proof is lost. This file still never sets anything on the game's frame itself; the hook only asks.
function PRE.listed(id)
    if not id then return false end
    local ok, p1, p2, p3, p4, p5, p6, p7 = CALL(GetProfessions)
    if not ok then return false end
    for _, i in ipairs({ p1, p2, p3, p4, p5, p6, p7 }) do
        i = VN(i)
        if i then
            local okI, _, _, _, _, _, _, line = CALL(GetProfessionInfo, i)
            if okI and VN(line) == id then return true end
        end
    end
    return false
end
-- the room will show this window: the player's own profession, listed (nil = no: why, for the diagnostics)
function PRE.wanted()
    if not st.open then return false, "not open" end
    if not st.openID then refreshOpen() end
    if not st.openID then return false, "no line" end
    if foreign() then return false, "foreign" end
    if not PRE.listed(st.openID) then return false, "not listed" end
    return true
end
function PRE.now(why)
    PRE.hook()
    local c = capture()
    if not (c and type(c.preHide) == "function") then return end
    if ctlr.held then return end                                 -- the take's own hide (spec.hide) has it already
    local want, no = PRE.wanted()
    PRE.last = { why = why, want = want or false, no = no }
    if not want then return end
    local ok, res, r2 = CALL(c.preHide, GUEST, CAP_SPEC_HIDE, PRE.S)
    PRE.last.ok, PRE.last.res = ok and res or false, V(r2)
    PRE.n = (PRE.n or 0) + 1
end
function PRE.cancel()
    local c = capture()
    if c and type(c.preHide) == "function" then CALL(c.preHide, GUEST, nil) end
end
-- the window's OnShow (it runs inside the game's Show, before the first draw): once the game has made the window
function PRE.hook()
    if PRE.hooked then return end
    local fr = gameWin()
    if not fr then return end
    PRE.hooked = true
    pcall(function() fr:HookScript("OnShow", function() if st.open then PRE.now("onshow") end end) end)
end

-- USER (2026-09-30 16:4x, via tracking): "while crafting pressing B should cancel the craft, but now it goes home and then cancles
-- if I push b again". The game's cancel is its own SECURE slash command /stopcasting (Blizzard's slashcommands.lua: SpellStopCasting).
-- While a craft runs, B is a click (the capture's `back` binding) on THIS secure button, and the template runs that command in the
-- game's own code, on the player's own press: nothing in this file calls the game, and no chat is typed. The game's own B on its
-- window clicks the close button instead (SmartNavigation:AttemptClose), which does NOT cancel: measured 16:38, the craft ran on
-- until a second B reached the game's base Back. A secure button registered for both fires once per press (TapPad secureCell).
local STOP_BUTTON = "WowCompanionProfessionsStop"
local STOP_MACRO = "/stopcasting"
local stopBtn
local function buildStop()
    if stopBtn then return true end
    if InCombatLockdown() then return false end            -- a secure button's attributes are set out of combat only
    local ok, b = pcall(CreateFrame, "Button", STOP_BUTTON, UIParent, "SecureActionButtonTemplate")
    if not ok or type(b) ~= "table" then return false end
    b:RegisterForClicks("AnyDown", "AnyUp")                 -- no size, no place: only B's binding can click it
    b:SetAttribute("type", "macro")
    b:SetAttribute("macrotext", STOP_MACRO)
    stopBtn = b
    return true
end
buildStop()

-- B cancels while the craft runs: during its cast, and for a moment between two items of one Create (the game has no cast then).
-- Past that moment with no cast (a craft that ended without the game's word), B is the close again.
local STOP_GAP = 1.5
local function crafting()
    if not st.busy then return false end
    if st.cast then return true end
    return GetTime() - math.max(st.castEnd or 0, st.busy.at or 0) < STOP_GAP
end
local function wantStop() return crafting() and (stopBtn ~= nil or buildStop()) end

local CAP_SPEC = {
    hide = CAP_SPEC_HIDE,
    press = function(k)
        ctlr.n = ctlr.n + 1
        WC.send(WC.encode({ type = "profpad", v = PV, k = V(k), n = ctlr.n }))
        WC.push()
    end,
    -- p29 (capture v23): Make Space for the craft has ended and the room holds again as it was (see SPACE.resumed)
    resumed = function(why, res) if SPACE.resumed then SPACE.resumed(why, res) end end,
    lost = function(why)
        ctlr.held, ctlr.waiting, ctlr.why = false, false, V(why)
        WC.send(WC.encode({ type = "profpad", v = PV, lost = ctlr.why, n = ctlr.n }))
        WC.push()
        soon()                  -- the prof doc's `held` follows
    end,
}

-- USER RULING 2026-09-30 ("Copy the game"): while a profession is open in the game, B is the GAME'S OWN close button on BOTH
-- pages, clicked by the capture (version 2 `spec.back`), so the game closes its window in its own code and the room goes Home.
-- With nothing open B stays ours (the room just goes Home). The button exists only once the game has loaded its window: before
-- that take() answers "bad spec", and we take without it.
local function wantBack(c)
    return (st.open or st.win) and (c.version or 1) >= 2
end

-- LB / RB change the tabs, as the game's own tab indicators do (capture version 4 `spec.extra`). Never a button the player's
-- setup uses as its emulated Shift / Ctrl / Alt (taking it would break that modifier: Interact's note).
-- p29: Select (PADBACK) too: the room's favorite press (the app's Select is the secondary press elsewhere: Map, Home edit's swap)
local SHOULDERS = { "PADLSHOULDER", "PADRSHOULDER", "PADBACK" }
local function extraKeys(c)
    if (c.version or 1) < 4 then return nil end
    local used = {}
    for _, cv in ipairs({ "GamePadEmulateShift", "GamePadEmulateCtrl", "GamePadEmulateAlt" }) do
        local v = TS(function() return C_CVar.GetCVar(cv) end)
        if v then used[v] = true end
    end
    local out = {}
    for _, k in ipairs(SHOULDERS) do if not used[k] then out[#out + 1] = k end end
    return out
end

-- p20 (Home as integrator, the user's pick 2026-10-06 "Home makes it as integrator"): B is the game's close button ONLY while that
-- button is itself visible. In controller mode the game HIDES ProfessionsFrameCloseButton; capture v17 (i95+) then still bound B to
-- it (its window shows), and that B, which the game's gamepad navigation ALSO hears, closed the window with the navigation half
-- reset: the next open threw the game's own SmartNavigation.lua:611 'activeInfo' error (b94 23:42:02.903). With the button hidden, B
-- stays the room's (as on b92): the app's B leaves the room and its close cell closes the window by a tap the navigation never hears
-- p21 (b95 23:54:15, the same error on p20): ANY click-close (that binding, the room's close cell, a second toggle of the game's
-- button) while the game's gamepad navigation has its focus inside the window leaves it half set, and the next open throws. The
-- one clean close is the game's OWN gamepad B (its navigation's back). So with the close button hidden, B goes to the GAME untouched
-- (capture `pass`, contract v2): the game closes its window in its own code, padWindow sees it hide and lets go with "B" (Home)
-- READ only: the one call on the game's button is IsVisible (no taint path). true / false = shown / HIDDEN by the game; nil = the game
-- has not made it yet (its window never loaded)
local function closeVis() return TB(function() return _G[CLOSE_BUTTON]:IsVisible() end) end
local function closeVisible() return closeVis() == true end

local function takePad()
    local c = capture()
    if not c then ctlr.held, ctlr.why = false, "no controller capture" return false, ctlr.why end
    local spec = { hide = CAP_SPEC.hide, press = CAP_SPEC.press, lost = CAP_SPEC.lost, extra = extraKeys(c), resumed = CAP_SPEC.resumed }
    -- p24: the app's keyboard types the search: B is the room's (no back button, nothing passed), so it closes the keyboard; and Start
    -- is held from the game meanwhile (the keyboard's Search key, as Bags' search holds it: the game's own Start would open its wheel)
    -- p33: `kbd` also holds B for an open category or recipe. While a craft runs B is its cancel there too, as on the first page; only a
    -- `kbd` that came DURING the craft (the keyboard went up over it: ctlr.typing) keeps B the room's, or B could not close the keyboard
    local stopping = wantBack(c) and wantStop() and not ctlr.typing and not ctlr.noStop
    if ctlr.kbd and spec.extra and not stopping then spec.extra[#spec.extra + 1] = "PADFORWARD" end
    local back = wantBack(c) and (not ctlr.kbd or stopping)
    if back then spec.back = (stopping or (wantStop() and not ctlr.kbd)) and STOP_BUTTON or (closeVisible() and CLOSE_BUTTON or nil) end
    -- p21: no back button to name (the game hid it): B is the GAME's own (its navigation closes the window); `back` stays on, so
    -- the window's hide lets the controller go with "B"
    if back and spec.back == nil then
        if closeVis() == false then spec.pass = { "PAD2" } else back = false end   -- not loaded yet: B the room's, as before
    end
    -- CAPTURE CONTRACT v9 (Interact i78, 2026-10-01; the user's ruling: every room opens the game's own window behind it, as this
    -- one does): `leave` = what the generic leave (touch / the bar) and the fight's leave click: ALWAYS the window's close button,
    -- never the craft's cancel (a leave closes the window; the craft runs on). `window` = this take is for the game's window: it
    -- takes the controller over from a room that kept it (that room hears lost "taken") instead of "busy"; never in a fight.
    if (c.version or 1) >= 9 then
        spec.window = true
        if builtClose then spec.leave = CLOSE_BUTTON end              -- the button exists once the game has loaded its window
    end
    local ok, why = c.take(GUEST, spec)
    if not ok and spec.leave and V(why) == "bad spec" then              -- a capture that refuses it: the old leave (the close cell)
        spec.leave = nil
        ok, why = c.take(GUEST, spec)
    end
    if not ok and spec.back == STOP_BUTTON and V(why) == "bad spec" then  -- a capture that refuses the cancel: B closes, as before
        ctlr.noStop = true
        if ctlr.kbd then spec.back, back = nil, false else spec.back = CLOSE_BUTTON end    -- p33: never the close in an open category
        ok, why = c.take(GUEST, spec)
    end
    if not ok and spec.pass and V(why) == "bad spec" then                -- p21: a capture without `pass`: B the room's (p20)
        spec.pass, back = nil, false
        ok, why = c.take(GUEST, spec)
    end
    if not ok and back and V(why) == "bad spec" then
        spec.back, back = nil, false
        ok, why = c.take(GUEST, spec)
    end
    if not ok and spec.extra and V(why) == "bad spec" then          -- a capture that refuses the shoulders: take without them
        spec.extra = nil
        ok, why = c.take(GUEST, spec)
    end
    -- CAPTURE v11 (Interact i82): a take that finds another holder is QUEUED and answers true like a granted one. Out of a fight the
    -- room does not hold until the grant (the capture then takes for it): it WAITS, says "queued", and the app opens the game's
    -- window only once `held` comes (else the window shows un-hidden on the top screen). A fight's pending take counts as holding.
    local waiting = false
    if ok and (c.version or 1) >= 11 and not InCombatLockdown() then
        local okS, state = CALL(c.state)
        if okS and type(state) == "table" and state.holder ~= GUEST then waiting = true end
    end
    ctlr.held = ok and not waiting or false
    ctlr.waiting = waiting
    ctlr.backOn = ok and back or false
    ctlr.stopOn = ok and back and spec.back == STOP_BUTTON or false
    -- the shoulders (the tab keys) taken; Select alone (p29) is no tab key
    ctlr.tabs = false
    if ok and spec.extra then for _, k in ipairs(spec.extra) do if k ~= "PADBACK" then ctlr.tabs = true end end end
    ctlr.why = waiting and "queued" or (not ok) and V(why) or nil
    return ctlr.held, ctlr.why
end

local function freePad(why)
    local c = capture()
    if c and (ctlr.held or ctlr.waiting) then CALL(c.release, GUEST, why) end    -- a queued take is given up the same way (v11)
    ctlr.held, ctlr.waiting, ctlr.backOn, ctlr.stopOn = false, false, false, false
    ctlr.kbd, ctlr.typing = false, false                  -- p34: the next take begins with B the game's close again
end

-- capture version 3: say what B does next, so Home knows (it shows B on its button for "home"). Copying the game (2026-09-30): B
-- leaves the room on both pages; while a craft runs it cancels the craft instead, and the room stays.
local function sayNext()
    local c = capture()
    if ctlr.held and c and (c.version or 1) >= 3 and type(c.bnext) == "function" then
        CALL(c.bnext, GUEST, (ctlr.stopOn or ctlr.kbd) and "back" or "home")
    end
end

-- CAPTURE CONTRACT v8 (Interact, 2026-10-01; the user's ruling: a room KEEPS the controller through a fight and flashes red):
-- where the room refuses a protected action because of the fight, the capture is told; Home pulses the red flash. Safe outside
-- a fight (it answers false, "no fight"); an older capture has no `refused`, and nothing happens.
fightRefused = function()
    local c = capture()
    if c and type(c.refused) == "function" then CALL(c.refused, GUEST) end
end

-- v11: the queued take was granted (the capture took for this room when the holder let go): the room holds from now on
local function waitTick()
    if not ctlr.waiting then return end
    if not ctlr.want then ctlr.waiting = false return end
    local c = capture(); if not c then return end
    local okS, state = CALL(c.state)
    if okS and type(state) == "table" and state.holder == GUEST then
        ctlr.waiting, ctlr.held, ctlr.why = false, true, nil
        sayNext()
        soon()
    end
end

-- A craft began or ended while the room holds the controller: B becomes the cancel, or the close again (the holder's re-take
-- replaces `back`; bindings cannot change in combat, so it waits for the fight to end).
local function stopTick()
    if ctlr.typing and not crafting() then ctlr.typing = false end                  -- p33: that craft is over; the next one is B's again
    if not ctlr.want or not ctlr.held or InCombatLockdown() then return end
    if ctlr.typing or ctlr.noStop or not (ctlr.backOn or ctlr.kbd) then return end  -- p33: an open category or recipe (kbd) too
    if wantStop() == (ctlr.stopOn or false) then return end
    takePad()
    sayNext()
    if stopNote then stopNote(ctlr.stopOn) end
    soon()
end

-- The game's window opened or closed while the room holds the controller. Opened: B becomes the game's own close button.
-- Closed while that was so: EITHER the player pressed B (the game closed its window: the room goes HOME, user ruling 23:12, so
-- the controller goes back with the word "B" and the app is told), OR the room's own close cell did it because the player left
-- the room by touch (then the controller goes back quietly: the player chose where to go). Which one is decided a moment later,
-- so the close cell's report (it runs at the end of the same click) counts in whatever order the game fires its event.
local closeTapAt = -1000
padWindow = function(opened)
    if not ctlr.want or not ctlr.held then return end
    if opened then
        if not ctlr.backOn and wantBack(capture() or {}) then takePad() end
        return
    end
    -- p34: B the room's (an open category or recipe): only the close cell's click means the room was left; any other close keeps it
    local byB = ctlr.backOn
    if not byB and not ctlr.kbd then return end
    C_Timer.After(0, function()
        if not ctlr.want or not ctlr.held then return end
        local tapped = GetTime() - closeTapAt < 2
        if not byB and not tapped then return end
        ctlr.want = false
        if tapped then freePad() return end   -- the close cell's click (same click, a frame apart)
        freePad("B")
        ctlr.n = ctlr.n + 1
        WC.send(WC.encode({ type = "profpad", v = PV, k = "BACK", n = ctlr.n }))
        WC.push()
    end)
end

local winNote              -- the diagnostics' note when the window comes or goes (end of file)
local awaitTake            -- the entry's take once the game's window has shown (with the actions)
local function winTick()
    waitTick()
    stopTick()
    tipTick()
    if not PRE.hooked then PRE.hook() end
    local now = winShown()
    if now == st.win then return end
    st.win = now
    if now and not builtClose and WC.professionsOpenRow then WC.professionsOpenRow() end    -- its close button exists now
    if now and ctlr.awaitWin and awaitTake then C_Timer.After(0, awaitTake) end            -- the entry's take, after the show
    if winNote then winNote(now) end
    padWindow(now)
    soon()
end
C_Timer.NewTicker(0.1, winTick)
WC.professionsWinTick = winTick          -- for the harness only (its ticker is a stub)

-- asked for again by itself only when nobody holds the capture (the capture's own rule for a guest)
-- In a fight too (SPEC_COMBAT 9, the user's agreed spec; capture i81: a take in a fight answers ok + pending until Home taps
-- enter): the capture decides, not this file.
retake = function()
    if not ctlr.want or ctlr.held then return end
    local c = capture(); if not c then return end
    local okS, state = CALL(c.state)
    if okS and type(state) == "table" and state.holder ~= nil then return end
    if takePad() then sayNext() end
    soon()                      -- the prof doc's `held`: the app opens the game's window only once the room holds (p14)
end

-- ---------------------------------------------------------------- actions (pad taps)

local function ack(op, id, ok, why, extra)
    local out = { type = "profack", op = op, id = id, ok = ok and true or false, why = why, v = PV }
    if extra then for k, v in pairs(extra) do out[k] = v end end
    WC.send(WC.encode(out))
    soon()
    WC.push()
end

local function nameOf(rid)
    local r = rid and st.known[rid]
    return r and r.name or nil
end

-- the checks every recipe action shares; returns the recipe or nil after refusing
local function target(op)
    if not st.open then ack(op, nil, false, "no profession open") return nil end
    if foreign() then ack(op, nil, false, "not your own profession") return nil end
    local rid = st.sel
    if not rid or not st.known[rid] then ack(op, rid, false, "no recipe selected") return nil end
    return rid
end

local BUSY_GRACE = 15       -- seconds past a generous cast time after which "busy" is dropped

local function craft(op, rid, count)
    if st.known[rid].ench then return ack(op, rid, false, "needs an item to enchant") end
    -- a safety net in case the game's stop event never comes: a queue cannot outlast this
    if st.busy and GetTime() - st.busy.at > BUSY_GRACE + 6 * st.busy.n then st.busy = nil end
    if st.busy then return ack(op, rid, false, "already crafting") end
    local can = SN(function() return C_TradeSkillUI.GetCraftableCount(rid) end) or 0
    if count == nil then count = can end
    if count < 1 or can < 1 then return ack(op, rid, false, "nothing can be made", { can = can }) end
    if count > can then return ack(op, rid, false, "only " .. can .. " can be made", { can = can }) end
    -- p29: room for what it makes, BEFORE the game is asked (no room: Make Space, never the craft)
    local room, need = SPACE.room(st.known[rid], count)
    if not room then return SPACE.ask(op, rid, count, need) end
    SPACE.want = nil
    local ok = CALL(C_TradeSkillUI.CraftRecipe, rid, count)
    if ok then st.busy, st.made = { id = rid, n = count, at = GetTime() }, 0 end
    if ok then stopTick() end                              -- p33: B is the cancel from here on, not from the next tick
    ack(op, rid, ok, (not ok) and "the game refused" or nil, { n = count, name = nameOf(rid) })
end

local CTL = {}
for n = 1, MAKE_MAX do
    CTL["make:" .. n] = function()
        local rid = target("make"); if rid then craft("make", rid, n) end
    end
end
CTL.all = function()
    local rid = target("all"); if rid then craft("all", rid, nil) end
end
-- p27 ENCHANT, THEN PICK THE ITEM (#541, the player: "cant enchant"; the triage's plan): an enchant goes on an item, so Create
-- refuses it (craft above); this casts it ONCE with the game's own CraftRecipe (the same call Create makes, from the same pad tap)
-- and the game asks for its item - its pick (SpellIsTargeting), which the Bags room's "Choose an item" answers (Bags.lua KIT: only
-- what C_Item.DoesItemMatchTargetEnchantingSpell allows, worn first; the game's Replace question; B there is its /stopspelltarget).
-- Nothing is targeted or applied here. The ack: ok + pick = true once the game asks for the item (looked at once more 0.3 s later:
-- the ask may come a frame after the cast); a cast with no ask (the game chose the item itself) is ok without pick.
local PICK_LOOK = 0.3
local function enchant(op, rid)
    if not st.known[rid].ench then return ack(op, rid, false, "not an enchant") end
    if st.busy and GetTime() - st.busy.at > BUSY_GRACE + 6 * st.busy.n then st.busy = nil end
    if st.busy then return ack(op, rid, false, "already crafting") end
    local function picking() return TB(function() return SpellIsTargeting() end) == true end
    if picking() then return ack(op, rid, false, "already choosing an item") end
    local can = SN(function() return C_TradeSkillUI.GetCraftableCount(rid) end) or 0
    if can < 1 then return ack(op, rid, false, "nothing can be made", { can = can }) end
    local ok = CALL(C_TradeSkillUI.CraftRecipe, rid, 1)
    if not ok then return ack(op, rid, false, "the game refused") end
    local extra = { n = 1, name = nameOf(rid), ench = true }
    if picking() then extra.pick = true; return ack(op, rid, true, nil, extra) end
    C_Timer.After(PICK_LOOK, function()
        local on = picking()
        local casting = TB(function() return UnitCastingInfo("player") ~= nil end) == true
        extra.pick = on or nil
        ack(op, rid, on or casting, (not on and not casting) and "the game asked for no item" or nil, extra)
    end)
end
CTL.ench = function()
    local rid = target("ench"); if rid then enchant("ench", rid) end
end
-- p29 FULL BAGS BEFORE A CRAFT. SPACE.room(r, count): room for [count] crafts of recipe [r]'s item? READ ONLY. The general bags' free
-- slots (bag family 0), a special bag's free slots when its family takes the item (C_Item.GetItemFamily), the reagent bag (5) only for a
-- crafting reagent, and the room left on stacks of the same item. A recipe that makes no item (an enchant) needs none. Returns true, or
-- false and the slots still needed (1 .. MAX_NEED).
-- p35 (issue 771: "Whereas on my pc I need as little as 2 inventory spaces free to cook ~900 items"): the batch is played through one
-- craft at a time: each finds room for what it makes BEFORE its reagents go (the game's order is not known: the careful one), and a
-- reagent's stack that runs out is a free slot from then on. The fullest stacks are used first (the latest a slot can come free), and
-- stacks where the made item cannot lie (a special bag) before all others. Wrong all the same: the game's own refusal opens Make Space
-- for what is left (SPACE.refused)
function SPACE.room(r, count)
    local out = r and r.out
    local item = out and out.item
    if not item then return true, 0 end
    local per = math.max(out.max or out.min or 1, 1)
    local total = per * math.max(count or 1, 1)
    local stack = math.max(TN(function() return C_Item.GetItemMaxStackSizeByID(item) end) or 1, 1)
    local fam = TN(function() return C_Item.GetItemFamily(item) end) or 0
    local reagent = TB(function() return (select(17, C_Item.GetItemInfo(item))) end) == true
    local free, onStacks = 0, 0
    local uses, left = {}, {}             -- the reagents by item: what one craft takes; their stacks here, in the order they are used
    for _, g in ipairs(r.reag or {}) do
        if g.item and (g.need or 0) > 0 then uses[g.item] = (uses[g.item] or 0) + g.need; left[g.item] = left[g.item] or {} end
    end
    for bag = 0, 5 do
        local okF, nfree, bfam = CALL(function() return C_Container.GetContainerNumFreeSlots(bag) end)
        nfree, bfam = okF and VN(nfree) or 0, okF and VN(bfam) or 0
        local takes
        if bag == 5 then takes = reagent
        elseif bfam == 0 then takes = true
        else
            local okB, both = pcall(function() return bit.band(fam, bfam) end)
            takes = fam ~= 0 and okB and both ~= 0
        end
        if takes then free = free + nfree end
        for sl = 1, math.min(TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0, 40) do
            local okI, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
            local id = okI and type(it) == "table" and TN(function() return it.itemID end) or nil
            if id then
                local c = TN(function() return it.stackCount end) or 1
                if takes and id == item and c < stack then onStacks = onStacks + (stack - c) end
                if left[id] then table.insert(left[id], { n = c, frees = takes and true or false }) end
            end
        end
    end
    if free * stack + onStacks >= total then return true, 0 end
    for _, l in pairs(left) do
        table.sort(l, function(a, b) if a.frees ~= b.frees then return not a.frees end return a.n > b.n end)
    end
    local open, most = onStacks, 0        -- the room on the made item's stacks; the slots short at the worst moment
    local slots = free
    for _ = 1, math.max(count or 1, 1) do
        while open < per do slots = slots - 1; open = open + stack end
        open = open - per
        if -slots > most then most = -slots end
        for id, n in pairs(uses) do
            local l = left[id]
            while n > 0 and l[1] do
                local s = l[1]
                local k = math.min(n, s.n)
                s.n, n = s.n - k, n - k
                if s.n == 0 then
                    if s.frees then slots = slots + 1 end
                    table.remove(l, 1)
                end
            end
        end
    end
    if most == 0 then return true, 0 end
    return false, math.max(1, math.min(most, SPACE.MAX_NEED))
end
-- no room: the craft waits (want) and Interact's Make Space opens over the room (capture v23), only while the room holds the controller.
-- Never a game action. The ack: ok false, "bags full", space = true when Make Space is up (the app draws nothing of its own then)
function SPACE.ask(op, rid, count, need)
    local r = st.known[rid] or {}
    local out = r.out or {}
    SPACE.want = { rid = rid, count = count, op = op, need = need, at = GetTime() }
    local c = capture()
    local up, why = false, "no make-space screen"
    if c and (c.version or 0) >= 23 and type(c.space) == "function" and ctlr.held and not InCombatLockdown() then
        local b = baseInfo()
        local okC, a, w = CALL(c.space, GUEST, { name = out.name or r.name, icon = out.icon or r.icon, q = out.q,
            count = math.max(out.max or out.min or 1, 1) * math.max(count or 1, 1), need = need, title = r.name,
            prof = b and TS(function() return b.professionName end) or nil })
        up, why = okC and a == true, okC and V(w) or "refused"
    end
    ack(op, rid, false, "bags full", { space = up or nil, need = need, n = count, name = nameOf(rid), spaceWhy = (not up) and why or nil })
end
-- Make Space ended (capture v23 calls spec.resumed("craft", res)): the room holds again. "room" = the space is made, the craft waits for
-- the player's next press; "de" = the Disenchant grid first (the craft keeps waiting: ctl space asks again); "back" / "fight" = given up
function SPACE.resumed(why, res)
    if why ~= "craft" then return end
    local w = SPACE.want
    res = V(res)
    if res ~= "de" then SPACE.want = nil end
    ack("space", w and w.rid, res == "room", (res ~= "room") and res or nil,
        { res = res, n = w and w.count, was = w and w.op, name = w and nameOf(w.rid) })
    sayNext()
end
-- the game's red text: a craft it refused before any cast (the craft never started) or "Inventory is full." (the queue stops) is no craft
-- any more: `busy` ends at once (the breakage: the room's crafting bar, "already crafting" and B = cancel for up to a minute); a
-- refusal for room opens Make Space for what was left, as a press on Create would have
function SPACE.refused(msg)
    local b = st.busy
    if not b then return end
    local full = msg == (TS(function() return ERR_INV_FULL end) or "Inventory is full.")
    local early = not b.started and not st.cast and GetTime() - (b.at or 0) < 2
    if not (full or early) then return end
    st.busy, st.cast = nil, nil
    if full and st.known[b.id] then
        local left = math.max((b.n or 1) - (st.made or 0), 1)
        local _, need = SPACE.room(st.known[b.id], left)
        SPACE.ask("make", b.id, left, math.max(need or 1, 1))
    end
end
-- ctl space: back from the Disenchant grid (Make Space's button): room now = the recipe with Create ready, else Make Space again
CTL.space = function()
    local w = SPACE.want
    if not w or not st.open or not st.known[w.rid] then SPACE.want = nil; return ack("space", w and w.rid, false, "nothing waits") end
    local room, need = SPACE.room(st.known[w.rid], w.count)
    if room then
        SPACE.want = nil
        return ack("space", w.rid, true, nil, { res = "room", n = w.count, was = w.op, name = nameOf(w.rid) })
    end
    SPACE.ask("space", w.rid, w.count, need)
end
-- p23 FORGET (the user, 2026-11-09: "buttons to forget professions"; the pick "Forget, then Tap again": the app asks twice before it
-- taps). The game's own Unlearn (the camelot book's UnlearnButton, MAIN professions only) ends in its UNLEARN_SKILL pop-up's accept,
-- C_SkillInfo.AbandonSkill(skillLine): this calls that same API with the skill line of the main profession in place n. The game's
-- pop-up and window are never opened or called (no Blizzard UI code runs as ours). Out of combat only.
for n = 1, 2 do
    CTL["forget:" .. n] = function()
        if InCombatLockdown() then return ack("forget", nil, false, "not in combat") end
        local okP, p1, p2 = CALL(GetProfessions)
        local i = okP and VN(n == 1 and p1 or p2) or nil
        local okI, name, _, _, _, _, _, skillLine = false, nil, nil, nil, nil, nil, nil, nil
        if i then okI, name, _, _, _, _, _, skillLine = CALL(GetProfessionInfo, i) end
        local id = okI and VN(skillLine) or nil
        if not id then return ack("forget", nil, false, "no profession there") end
        local okA = CALL(function() C_SkillInfo.AbandonSkill(id) end)
        ack("forget", id, okA, (not okA) and "the game refused" or nil, { name = VS(name), pos = n })
    end
end
local function setTrack(op, want)
    local rid = target(op); if not rid then return end
    CALL(C_TradeSkillUI.SetRecipeTracked, rid, want, false)
    local now = TB(function() return C_TradeSkillUI.IsRecipeTracked(rid, false) end) or false
    ack(op, rid, now == want, now ~= want and "did not take" or nil, { name = nameOf(rid) })
end
CTL.track = function() setTrack("track", true) end
-- p29 favorites: mark / unmark the selected recipe for this character and profession. No game action; the book goes again with it
CTL.fav = function()
    local rid = target("fav"); if not rid then return end
    local me = who()
    if not me or not st.bookId then return ack("fav", rid, false, "not ready") end
    local set = FAV.of(me, st.bookId, true)
    local k = tostring(rid)
    local on = set[k] ~= true
    set[k] = on or nil
    ack("fav", rid, true, nil, { on = on, name = nameOf(rid) })
end
CTL.untrack = function() setTrack("untrack", false) end
-- the room shows its book / a page: hold the controller in that mode (the holder's re-take replaces the spec, `back` included)
local function takeNow()
    local ok, why = takePad()
    if ok then sayNext() end
    -- refused because another room's guest still holds it (2026-09-30 22:49: the Calendar room kept it after it was left): ask
    -- again a moment later, never taking it from a holder (retake checks); the app waits for `held` before opening the window
    if not ok and V(why) == "busy" then
        C_Timer.After(0.5, function() retake() end)
        C_Timer.After(1.5, function() retake() end)
    end
    return ok, why
end
local function hold(mode)
    ctlr.want, ctlr.mode, ctlr.awaitWin = true, mode, false
    local ok, why = takeNow()
    ack(mode, nil, ok, why, { back = ctlr.backOn or nil, tabs = ctlr.tabs or nil })
    if diagNote then diagNote(mode) end
end
-- THE ENTRY, IN THE ORDER EVERY ROOM USES SINCE R1 (Home, 2026-10-02, after SmartNavigation.lua:611 "activeInfo a nil value" on a
-- fast room switch: the game's window OnShow asks the game's controller navigation to focus a button before the navigation has made
-- the window its active frame; a take already up when the window shows is the suspect): out of a fight, with nobody holding the
-- controller and the game's window not up yet, the room answers "open now" (the app's ONE book tap: the game's own Professions
-- button) and takes the controller ONE FRAME AFTER the window has shown. Never opened while the take would only queue or be pending:
-- then it takes at once and says `noopen`. If the window never shows (a lost tap), it takes anyway after a moment: never a dead B.
local AWAIT_MAX = 1.5
awaitTake = function()
    if not ctlr.awaitWin then return end
    ctlr.awaitWin = false
    if not ctlr.want or ctlr.held then return end
    takeNow()
    soon()
end
CTL.enter = function()
    ctlr.want, ctlr.mode, ctlr.awaitWin = true, "book", false
    local c = capture()
    local fight = InCombatLockdown()
    local okS, state = false, nil
    if c then okS, state = CALL(c.state) end
    local holder = okS and type(state) == "table" and state.holder or nil
    -- p22 (Home's bar NO-GAP hand-over, AGENT_LOG b79 "pre-empts pad:bar"): Home's bar cursor ("pad:bar") now KEEPS the controller
    -- until the opened room takes it; every room's take pre-empts it (capture v7, in a fight v12). So it counts as NOBODY here: the
    -- entry still opens the game's window first, and awaitTake's take one frame after the show pre-empts the bar (lost "taken").
    -- Without this, a bar pick answered `noopen` and the game's window was never opened behind the room
    if holder == "pad:bar" then holder = nil end
    if c and not fight and not st.win and builtBook and holder == nil then
        ctlr.awaitWin = true
        ack("book", nil, true, nil, { await = true })
        C_Timer.After(AWAIT_MAX, function() awaitTake() end)
        if diagNote then diagNote("book") end
        return
    end
    local ok, why = takeNow()
    ack("book", nil, ok, why, { back = ctlr.backOn or nil, tabs = ctlr.tabs or nil, noopen = (fight or holder ~= nil) or nil })
    if diagNote then diagNote("book") end
end
-- p24: the app's search keyboard (and its voice page) is up / down. Up: the re-take with B the room's; out of a fight only (the
-- bindings cannot change in one: the app keeps its keyboard closed then). Down: B the game's close again (as the window says)
-- p31: the app taps these too while a reagent's (or the made item's) tooltip card is up, so B closes the card, not the game's window
-- (the control row's 40 columns are all used: the same B-the-room's take, no new key); never in a fight (the app does not ask then)
-- p34: an open category or recipe, a card and the filter's menu ask with `page` (below); a `kbd` during a craft is the keyboard's
CTL.kbd = function()
    if InCombatLockdown() then fightRefused(); return ack("kbd", nil, false, "combat") end
    if not ctlr.held then return ack("kbd", nil, false, "not held") end
    ctlr.kbd = true
    ctlr.typing = crafting()                               -- p33: B closes the keyboard, the craft runs on
    local ok, why = takePad()
    sayNext()
    ack("kbd", nil, ok, why)
    soon()
end
CTL.nokbd = function()
    local was = ctlr.kbd
    ctlr.kbd, ctlr.typing = false, false
    if was and ctlr.held and not InCombatLockdown() then takePad(); sayNext() end
    ack("nokbd", nil, true)
    soon()
end
CTL.book = function() hold("book") end
-- p34: `page` while the room already holds = something is open on the page that B leads back from: B the room's, as with `kbd`, but never
-- "typing": a craft running (or begun later) has B as its cancel until it ends. Also what the app taps when its keyboard closes there. An
-- app before p34 asks `page` only to take the hold; one that did while holding sees `kbd` in the doc and gives B back
-- In a fight a room that already holds is refused, as `kbd` is: a re-take there is refused by the capture, and the room would think it
-- lost a controller it still has. The app asks again after the fight
CTL.page = function()
    if ctlr.held and InCombatLockdown() then return ack("page", nil, false, "combat") end
    if ctlr.held then ctlr.kbd, ctlr.typing = true, false end
    hold("page")
end
CTL.free = function()
    ctlr.want, ctlr.awaitWin, ctlr.kbd, ctlr.typing = false, false, false, false
    freePad()
    ack("free", nil, true)
end
-- THE SECURE OPEN ROW. Its cells are SecureActionButtonTemplate buttons whose attributes are set out of combat (TapPad queues the
-- work in combat); a tap on one is a hardware click, and the template casts the spell in the game's own code. The post-hook below
-- only reports the tap: the game's TRADE_SKILL_SHOW tells whether the window really opened.
local function initOpen(btn, col)
    if col == BOOK_COL then
        -- a secure CLICK on the game's own Professions button (a frame the game made; only handed to the template)
        local b = _G[MICRO_BUTTON]
        builtBook = type(b) == "table"
        btn:SetAttribute("type", builtBook and "click" or nil)
        btn:SetAttribute("clickbutton", builtBook and b or nil)
        return
    end
    if col == CLOSE_COL then
        -- a secure CLICK on the game's own close button (a frame the game made; this file only hands it to the template, never
        -- calls anything on it). Before the game has loaded its window there is nothing to click, and the cell does nothing.
        local b = _G[CLOSE_BUTTON]
        builtClose = type(b) == "table"
        btn:SetAttribute("type", builtClose and "click" or nil)
        btn:SetAttribute("clickbutton", builtClose and b or nil)
        return
    end
    local spell = openSpell[col]
    builtSpell[col] = spell or false
    TRK.gk.built[col] = TRK.gk.at[col] ~= nil or nil            -- p32: a companion add-on's button (no secure action)
    TRK.built[col] = TRK.at[col] and TRK.at[col].key or nil     -- p28: a tracking cell (no secure action) is on the row now
    if spell then
        btn:SetAttribute("type", "spell")
        btn:SetAttribute("spell", spell)
    else
        btn:SetAttribute("type", nil)
        btn:SetAttribute("spell", nil)
    end
end

-- p28: a TRACKING cell's tap (no secure action: this runs inside the tap's own hardware click). ONE SetTracking to the cell's want,
-- out of a fight; already so = nothing called, ok. The answer names the tracking; MINIMAP_UPDATE_TRACKING re-sends the document.
function TRK.tap(col)
    local a = TRK.at[col]
    lastActionAt = GetTime()        -- the game's error text in the next seconds answers this tap
    if InCombatLockdown() then return ack("gather", a.sid, false, "not in a fight", { on = a.want, name = a.n }) end
    TRK.read()
    local e = TRK.entry(a.sid, a.n)
    if not e then return ack("gather", a.sid, false, "not known", { on = a.want, name = a.n }) end
    if e.on == a.want then return ack("gather", a.sid, true, nil, { on = a.want, name = e.name or a.n }) end
    local set = TRK.setter()
    local ok = set ~= nil and CALL(set, e.i, a.want)
    ack("gather", a.sid, ok, (not ok) and "the game refused" or nil, { on = a.want, name = e.name or a.n })
end

-- p32: a companion add-on's button: its own fn, once, and its answer
function TRK.gk.tap(col)
    local g = TRK.gk
    local key = g.at[col]
    local okC, ok, why = CALL(g.fn, key)
    ok = okC and ok == true
    ack("guide", nil, ok, (not ok) and (okC and VS(why) or "the add-on refused") or nil, { key = key })
end

local function onOpenTap(col)
    if TRK.gk.at[col] then return TRK.gk.tap(col) end
    if TRK.at[col] then return TRK.tap(col) end
    if col == BOOK_COL then
        lastActionAt = GetTime()
        ack("win", nil, builtBook, (not builtBook) and "the game's Professions button is not there" or nil)
        return
    end
    if col == CLOSE_COL then
        -- leaving the room by touch: the game's own button has closed its window; the controller goes back quietly (see padWindow)
        closeTapAt = GetTime()
        ack("close", nil, builtClose, (not builtClose) and "the game's window is not loaded" or nil)
        C_Timer.After(0.3, function()
            if ctlr.want and not st.open and not st.win then ctlr.want = false; freePad() end
        end)
        return
    end
    lastActionAt = GetTime()        -- the game's error text in the next seconds answers this tap
    ack("open", openLine[col] or nil, openSpell[col] and true or false, (not openSpell[col]) and "nothing in that column" or nil)
end

-- p28: a cell with NO secure action (a tracking cell; an empty one) answers on the PRESS (TapPad pad6b), as every other room's
-- action-less secure cells do: its whole action is onOpenTap, and a release can land off the cell when controller freelook puts the
-- hidden cursor back (TapPad pad5: 2 taps in 10 lost). Cells with a secure action (the casts, close, book) keep the template's phase.
TRK.OPEN_OPTS = { onPress = true }      -- in TRK: the main chunk keeps clear of the 200-local limit

local function ncolsOpen()
    local n = math.max(CLOSE_COL, BOOK_COL) + 1
    for col in pairs(openSpell) do if col + 1 > n then n = col + 1 end end
    for col in pairs(TRK.at) do if col + 1 > n then n = col + 1 end end          -- p28: the tracking cells
    for col in pairs(TRK.gk.at) do if col + 1 > n then n = col + 1 end end       -- p32
    return n
end

WC.professionsOpenRow = function()
    if not WC.pad then return end
    openDirty = false
    WC.pad.secureRow("profopen", ncolsOpen(), initOpen, onOpenTap, TRK.OPEN_OPTS)
end

if WC.pad then
    local rowCtl = WC.pad.op("prof", "profctl", function(key)
        lastActionAt = GetTime()        -- the game's error text in the next seconds answers this tap
        if type(key) ~= "string" then return ack("ctl", nil, false, "empty column") end
        local fn = CTL[key]
        if fn then fn() else ack("ctl", nil, false, "unknown key") end
    end)
    local rowSel = WC.pad.op("profsel", "profsel", function(col)
        local rid = type(col) == "number" and st.selMap[col] or nil
        if not st.open or not rid then return ack("select", nil, false, "nothing in that column") end
        st.sel = rid
        ack("select", rid, true, nil, { name = nameOf(rid) })
    end)
    -- The pad has a fixed number of rows and the rooms that load last get none (pad owner,
    -- 2026-09-28: demand is over pad4's cap). Say so once, and in every prof doc, so the room
    -- can tell the player "the tap pad is full" instead of waiting for an answer that never comes.
    -- the secure open row is reserved now, empty, so its place in the pad is fixed; its cells come with the professions
    local rowOpen = WC.pad.secureRow("profopen", 0, initOpen, onOpenTap, TRK.OPEN_OPTS)
    if not rowCtl or not rowSel or not rowOpen then
        padFull = {}
        if not rowCtl then padFull[#padFull + 1] = "prof" end
        if not rowSel then padFull[#padFull + 1] = "profsel" end
        if not rowOpen then padFull[#padFull + 1] = "profopen" end
        pcall(function() WC.send(WC.encode({ type = "cap", professions = PV, padRowsMissing = padFull })) end)
    end
    -- claim the columns now, in a fixed order, so every key keeps its column for the session
    for _, k in ipairs(CTL_STATIC) do ctlSlot(k) end
    claimSelColumns()
    WC.pad.onLayout(function() soon() end)
end

-- ---------------------------------------------------------------- p8: LOOK-ONLY diagnostics (device run 2026-09-30)
-- WHY: on the Thor, B on a page made the app tap this room's `book` cell (the Android log shows the tap) and the tap never
-- reached the cell; the game's keyboard focus went to a text box for 0.9 s instead (AGENT_LOG, "FIRST DEVICE RUN"). The user
-- asked for a look-only diagnostic and one retest. So, only while the room uses the controller or a profession is open,
-- this says WHERE each mouse press really landed and WHAT was under it, and WHICH text box takes the keyboard.
-- LOOK ONLY: it calls Get* / Is* on the frames the game hands back (GetMouseFoci, GetCurrentKeyBoardFocus) and on this
-- room's own pad cells. It sets nothing, calls no Blizzard Lua, names no game frame, and is capped per session.
local DIAG_MAX = 150
local diagN = 0

local function diagOn() return ctlr.want or ctlr.held or st.open or st.win end

-- the game's controller focus for its professions window (Interact's list, 2026-09-30): fields READ only, no function of the
-- game's is called but IsShown
local function gpFocus()
    local f = gameWin()
    local out = {}
    local ok = pcall(function()
        local m = GamepadMode and GamepadMode.FrameControlsManager
        if type(m) == "table" then
            local sf = m.shownFrames
            if type(sf) == "table" then
                out.sf = #sf
                out.inSF = false
                for _, x in ipairs(sf) do if f and x == f then out.inSF = true end end
            end
            out.foc = (f ~= nil and m.focusedFrame == f) or false
            out.uif = m.isUIFocused and true or false
        end
        local ti = f and f.TabIndicators
        if type(ti) == "table" then
            out.ti = TB(function() return ti:IsShown() end)
            out.vt = type(ti.visibleTabs) == "table" and #ti.visibleTabs or nil
            out.ci = VN(ti.currentIndex)
        end
        local bp = f and f.BookPage
        if type(bp) == "table" then out.book = TB(function() return bp:IsShown() end) end
    end)
    if not ok then out.err = true end
    return out
end
local function r1(v) return math.floor(v * 10 + 0.5) / 10 end

-- the pad's own units (describe(): physical pixels from the screen's top-left), so a rect compares with a cell directly
local function units()
    local i = WC.pad and WC.pad.info
    local us = SN(function() return UIParent:GetEffectiveScale() end)
    local uh = SN(function() return UIParent:GetHeight() end)
    if type(i) ~= "table" or not us or us <= 0 or not uh then return nil end
    return i, us, uh
end

-- a frame's rect as { left, top, width, height } in pad pixels, or nil
local function pxRect(fr)
    local i, us, uh = units()
    if not i or type(fr) ~= "table" then return nil end
    local l = SN(function() return fr:GetLeft() end)
    local b = SN(function() return fr:GetBottom() end)
    local w = SN(function() return fr:GetWidth() end)
    local h = SN(function() return fr:GetHeight() end)
    local es = SN(function() return fr:GetEffectiveScale() end)
    if not (l and b and w and h and es) then return nil end
    local k = es / us
    return { r1(l * k * i.sx), r1((uh - (b + h) * k) * i.sy), r1(w * k * i.sx), r1(h * k * i.sy) }
end

local function dname(fr)
    if type(fr) ~= "table" then return nil end
    local n = TS(function() return fr:GetDebugName() end) or TS(function() return fr:GetName() end)
    return n and n:sub(1, 100) or "(no name)"
end

local function frameInfo(fr)
    if type(fr) ~= "table" then return nil end
    return { n = dname(fr), r = pxRect(fr),
             s = TS(function() return fr:GetFrameStrata() end), l = TN(function() return fr:GetFrameLevel() end),
             vis = TB(function() return fr:IsVisible() end), m = TB(function() return fr:IsMouseEnabled() end) }
end

-- where the pointer is, in pad pixels
local function cursorPx()
    local i, us, uh = units()
    if not i then return nil end
    local ok, x, y = CALL(GetCursorPosition)
    x, y = VN(x), VN(y)
    if not ok or not x or not y then return nil end
    return { r1(x / us * i.sx), r1((uh - y / us) * i.sy) }
end

-- what the game says is under the pointer, top first (at most three)
local function underPointer()
    local ok, a, b, c
    if type(GetMouseFoci) == "function" then
        local okT, t = CALL(GetMouseFoci)
        if okT and type(t) == "table" then ok, a, b, c = true, t[1], t[2], t[3] end
    elseif type(GetMouseFocus) == "function" then
        ok, a = CALL(GetMouseFocus)
    end
    if not ok then return nil end
    local out = {}
    for _, fr in ipairs({ a, b, c }) do out[#out + 1] = frameInfo(fr) end
    return out
end

local function focusNow()
    local ok, fr = CALL(GetCurrentKeyBoardFocus)
    if ok and type(fr) == "table" then return fr end
end

-- this room's own cells that matter for the missed tap: are they there, where, and on top?
local function cells()
    local r = WC.pad and WC.pad.rows and WC.pad.rows.prof
    if type(r) ~= "table" or type(r.cells) ~= "table" then return nil end
    local out = {}
    for _, k in ipairs({ "book", "page", "free" }) do
        local col = ctlSlot(k)
        local btn = col and r.cells[col]
        if btn then local info = frameInfo(btn); info.n = nil; info.col = col; out[k] = info end
    end
    return out
end

local function diag(ev, extra)
    if diagN >= DIAG_MAX then return end
    diagN = diagN + 1
    local d = { type = "profdiag", v = PV, ev = ev, n = diagN, last = diagN == DIAG_MAX or nil,
                t = r1(GetTime()), held = ctlr.held or nil, mode = ctlr.want and ctlr.mode or nil, open = st.open or nil,
                cur = cursorPx(), under = underPointer(),
                gp = { on = TB(function() return C_CVar.GetCVarBool("GamePadEnable") end),
                       cursor = TB(function() return IsGamePadCursorControlEnabled() end),
                       free = TB(function() return IsGamePadFreelookEnabled() end) } }
    if extra then for k, v in pairs(extra) do d[k] = v end end
    WC.send(WC.encode(d))       -- no push of its own: the next ack / heartbeat flushes it (t = when it happened)
end

-- the room took the controller (book / page): where its cells are right now
diagNote = function(mode)
    diag("hold", { cells = cells(), fc = gpFocus() })
end

local lastFocus = nil
local function focusTick()
    if not diagOn() and not lastFocus then return end
    local fr = focusNow()
    if fr == lastFocus then return end
    lastFocus = fr
    diag("focus", { focus = frameInfo(fr) or false })
end

local df = CreateFrame("Frame")
df:SetScript("OnEvent", function(_, event, button)
    if event == "GLOBAL_MOUSE_DOWN" then
        if diagOn() then diag("down", { btn = VS(button) }) end
    elseif event == "TRADE_SKILL_SHOW" then
        C_Timer.After(0.5, function() if diagOn() then diag("shown", { cells = cells(), fc = gpFocus() }) end end)
    end
end)
for _, e in ipairs({ "GLOBAL_MOUSE_DOWN", "TRADE_SKILL_SHOW" }) do pcall(function() df:RegisterEvent(e) end) end
C_Timer.NewTicker(0.1, focusTick)
WC.professionsDiagTick = focusTick      -- for the harness only (its ticker is a stub)
-- the game's window came or went: its controller focus now, and again half a second later (after the game's own callbacks)
-- B became the craft's cancel, or the close again
stopNote = function(on) diag(on and "stop" or "nostop") end

winNote = function(shown)
    diag(shown and "win" or "nowin", { fc = gpFocus() })
    C_Timer.After(0.5, function() diag(shown and "win+" or "nowin+", { fc = gpFocus() }) end)
end

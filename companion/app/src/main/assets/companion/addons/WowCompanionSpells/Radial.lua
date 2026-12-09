-- WowCompanionSpells / Radial.lua
-- THE CONSUMABLES RADIAL (the user's signed design; Home's D-pad up, 2026-10-06). The add-on's half:
--   1. the `radial` document: the bags' usable consumables in the USER'S groups and order -- 1 food & drink, 2 potions / elixirs /
--      flasks, 3 bandages, 4 other usable (the Hearthstone, scrolls, quest items with a Use) -- by Bags' filters (food 0/5; potion
--      0/1, elixir 0/2, flask 0/3; bandage 0/7; other = a Use and (class 12 Quest, a quest item, or any class but 2 Weapon / 4
--      Armor)); within a group, bag order; ONE entry per item id (its stacks counted together); at most 24 (3 pages of 8, LB / RB),
--      the rest counted in `more`. Each entry: col (its tap cell), id, n, i, c (count), g (group), st (r20: it stacks / gets used up: the
--      app shows its count; nil = not known yet). r20: no `cd`: the cooldowns ride the `itemcd` document (below).
--   2. ONE TAP = ONE USE, IN FIGHTS TOO: the secure pad row "radial" (TapPad's secureRow): each cell a SecureActionButton with
--      type "item" / item "item:<id>". Using an item is a PROTECTED action: only a secure click with a hardware event does it, and
--      the app's tap is one (a real touch). Cells are set OUT of combat only, so the set FREEZES at a fight's start: an item used up
--      in the fight leaves a dead cell (c 0), one looted in it has no cell yet (col nil) until the fight ends.
-- The app (Home) reads the stick itself, draws the pointed slice and taps its cell; the guest "radial" (Quests' generic guests)
-- holds the controller while it shows. Columns are STABLE per item (a freed one waits 30 s) so a tap made from a slightly old
-- document never lands on a different item. No game window, no Blizzard UI call, nothing written but our own cells.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

local RV = "r35"                -- bump on every change; r35 THE DUNGEON JOURNAL TAB'S TOOLTIPS (feat/dj-pad, its second part; the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"): the pause row's columns 16-19 + 28-39 ask for one dungeon's item tooltips (Quests q84 WC.djt.tips); r34 THE DUNGEON JOURNAL'S WINDOW BY THE PAD (feat/dj-pad; the user, 2026-12-08: "What about dungeon journal?", their pick "Make its own window pad-friendly"): the `gwin` document's `dj` part and the pause row's columns 12-15 (djPad at the end of this file); r33 THE SHOP SLICE (feat/shop-slice; the user, 2026-12-08: "make the shop button link to the shop menu on the top screen"): the "radial" row has 2 more secure cells (CELLS + 4 / + 5, both a click on StoreMicroButton: open armed while the shop is closed, close armed while it shows - the game's micro button toggles its own Shop), the `gwin` document (w2) says has / shown / why not for "store" (below at "r33"); no CVar, binding, macro, ToggleStoreUI or StoreFrame_SetShown; r32 THE TARGET WHEEL WALKS (fix/player-menu-move; the user, 2026-12-07: "I need to be able to move still"): while the guest "radial" hold is the app's TARGET wheel's (a bare Y on a target, its read src "radial" less than 4 s before the hold), the stick catch passes the LEFT stick (Left / Movement) on to the game and keeps the right one (catch.mode "walk"); the item / spell / pause / class / party wheels unchanged; no CVar, binding or macro; r31 THE PAUSE WHEEL'S GAME WINDOWS (feat/wheel-game-windows; the owner's ruling 2026-12-02, issue 651: Collections, Clock and Minimap Settings open the game's own windows): the "radial" row has 4 more secure cells after the 24 items (CELLS + 0 / 1 = a click on CollectionsMicroButton / TimeManagerClockButton, + 2 / 3 = a click on their windows' own close buttons; set out of combat, no action while the window shows), the row is built even with no item, and the `gwin` document (below at "r31") says the cells, what the game has and shows, and the minimap tracking button's box (the app presses it as a finger: a menu button opens on the press); the pause row's column 11 "wininfo" (pr4) asks for it fresh; no CVar, binding, macro or Blizzard toggle; r30 THE CHOSEN ICON ON THE BUTTON (spell radials q10, below at "q10 THE CHOSEN ICON"; r29's last-cast pick dropped); r29 THE PICKED SPELL ON THE BUTTON (spell radials q9); r28 THE PET'S HAPPINESS ON HOME (feat/extras-polish; the user, 2026-11-23: "we should add pet happiness to this and remove it from the top screen HUD"): the itemcd doc carries pet = { h } (GetPetHappiness: 1 unhappy, 2 content, 3 happy - a plain read, nothing written) while a pet with happiness is out, re-sent change-only on UNIT_HAPPINESS / UNIT_PET / PET_UI_UPDATE; the HUD's face is gone (Trail prd22); r27 NO PARTIAL CHARACTER KEY (the 11-20 hunter, test build 1513: an empty GetRealmName() put the radial pins and the spell radials under "Name-?"): both whoKey()s are Safety k6's WC.charKey(), nil until the realm is known (SRV q8); r26 RESET TO DEFAULTS (the user, 2026-11-19): the pause row's columns 20-27 are PadMap m175's WC.dsfReset (pr3); nothing else changed; r25 PET RECALL ONLY (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious"): r24's Smart pet casts on the spell radials are gone (sradial q7 = q5's cells: a harmful spell is the plain spell cell again, no /petattack text, no WC.spResync); r23 THE 11-16 TEST BUILD MERGE: fix/party-radials and feat/class-wheel-sticks both tagged r22, both kept (r22p = the party wheels, r22c = the class wheels); r22c CLASS WHEELS AIM WITH BOTH STICKS (feat/class-wheel-sticks; the user 2026-11-16: "one other thing to note on this would be its awkward only working from the right stick. I think that either stick should work those wheels.", pick: "Both sticks aim, no walking"): while the class wheel's guest "pad:class" holds, the stick catch keeps BOTH sticks, Left / Movement too, as the item / spell / pause wheels do -- this REPLACES r15's class-only pass ("On the class radial only the right control stick should be locked"); r22p THE PARTY WHEELS (the user, 2026-11-16: "the control sticks arent working on the party inspect radials, they are still walking and looking around"): the stick catch also shows while a Party mode wheel is open (the party pad's wc-pmenu, read only; or MENU HOLD clicked, until MENU DONE), both sticks kept, at most 60 s; r21 PET SPELLS (#234, the user: "build it"): the spell radials' cells cast a PET spell by its NAME (q5); r20a (review of feat/item-cooldowns; the user 2026-11-13: "honour enable=0 (held potion: dim, no number)", "Persist the hearthstone end time per name-realm"): held only with a length (the game's duration > 0 and enable 0; an item with no cooldown never dims), the itemcd doc says whose it is (`who`, name-realm: the app never keeps one character's Hearthstone under another's name); r20: ITEM COOLDOWNS (feat/item-cooldowns; the user's picks 2026-11-13: "cooldowns on radial slices AND bag slots: dark pie sweep + seconds"; "LEARNED LENGTHS in the style of the existing facecd"; "Counts only on stackable consumables/reagents/ammo/items with charges"): the `itemcd` document (event-driven only, change-only, never collect / pad.retain / buildCells), BAG_UPDATE_COOLDOWN off the radial's rebuild list, the radial doc's items / pins carry `st` (stackable) and no `cd`; r19: SEVERAL SPELL RADIALS back (feat/multi-radial-v2): q3 = 1.0.18's q2 (6 radials x 8, 40 shared cells, the radial buttons 2..6 armed) with r17e's guard (the row rebuilt only on a change) and NO cooldown sweep (r18 / q1b: one sradialcd per cast); r18: the spell radial (q1b) has NO cooldown sweep (no SPELL_UPDATE_COOLDOWN): its cooldowns come once per cast (sradialcd); r17 (1.0.18, reverted): the spell radials (q2); r16: the gamemenu row widened to 40, cols 6-39 Smart buffs' (PadMap m62)
local ROW, CELLS = "radial", 24 -- the secure pad row: 24 cells = 3 pages of 8
local PLAYER_BAGS = { 0, 1, 2, 3, 4 }
local QUARANTINE = 30           -- seconds a freed column stays unused (as the pad's own columns)

local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
local function TS(fn) local v = S(fn); if type(v) == "string" and real(v) and v ~= "" and v:byte(1) > 3 then return v end end
local function TN(fn) local v = S(fn); if type(v) == "number" then return v end end
local function inCombat() return S(function() return InCombatLockdown() end) == true end
local function field(t, k)
    if type(t) == "table" then local v = S(function() return t[k] end); if real(v) then return v end end
    return nil                                  -- an explicit nil: type(field(...)) must never get NO value (Lua 5.1 errors)
end

-- the user's groups by Bags' filters (see the header); nil = not on the radial
-- r14 (the user's ruling on 1.0.9-test18: "Recipes should not be an option to assign to the quick radial"): a recipe (Enum.ItemClass
-- .Recipe, 9) is never on the radial, auto-filled or pinned
local RECIPE = 9
local function groupOf(cls, sub, use, quest)
    if cls == RECIPE then return nil end
    if cls == 0 and sub == 5 then return 1 end
    if cls == 0 and (sub == 1 or sub == 2 or sub == 3) then return 2 end
    if cls == 0 and sub == 7 then return 3 end
    if use and (cls == 12 or quest or (cls ~= 2 and cls ~= 4)) then return 4 end
    return nil
end

local classOf, useOf = {}, {}   -- per item id: { class, subclass } (never changes); true once a Use was seen (an uncached item: asked again)

local function itemClass(id)
    local cs = classOf[id]
    if cs then return cs end
    local ok, _, _, _, _, _, classID, subclassID = CALL(function() return C_Item.GetItemInfoInstant(id) end)
    if not ok then return nil end
    cs = { SN(function() return classID end), SN(function() return subclassID end) }
    if cs[1] ~= nil then classOf[id] = cs end
    return cs
end
local useItemOf = {}            -- r20: an item's Use spell id -> the item id (a cast of it = that item used: the learned length starts)
local function hasUse(id)
    if useOf[id] then return true end
    local ok, sp, sid = CALL(function() return C_Item.GetItemSpell(id) end)
    if ok and type(sp) == "string" and WC.isPlain(sp) then
        useOf[id] = true
        if type(sid) == "number" and WC.isPlain(sid) then useItemOf[sid] = id end
        return true
    end
    return false
end

-- r20 THE COUNT RULE (the user's pick 2026-11-13: "Counts only on stackable consumables/reagents/ammo/items with charges"; rule 1d):
-- an item shows its count when the game calls it consumable (C_Item.IsConsumableItem, or the old global), or it stacks (GetItemInfo's
-- 8th return above 1), or its class is 0 Consumable / 5 Reagent / 6 Projectile. Gear, the Hearthstone, toys and single quest tools: none.
-- true / false once known (kept per item id: never changes); nil = not known yet (the item not cached): the count shows, asked again
local stackOf = {}
local function consumableFn()
    if type(C_Item) == "table" and type(C_Item.IsConsumableItem) == "function" then return C_Item.IsConsumableItem end
    if type(_G.IsConsumableItem) == "function" then return _G.IsConsumableItem end
end
local function itemInfoFn()
    if type(C_Item) == "table" and type(C_Item.GetItemInfo) == "function" then return C_Item.GetItemInfo end
    if type(_G.GetItemInfo) == "function" then return _G.GetItemInfo end
end
local function stackable(id)
    local v = stackOf[id]
    if v ~= nil then return v end
    local cs = itemClass(id)
    if cs and (cs[1] == 0 or cs[1] == 5 or cs[1] == 6) then stackOf[id] = true return true end
    local cf = consumableFn()
    if cf and S(function() return cf(id) end) == true then stackOf[id] = true return true end
    local gi = itemInfoFn()
    if gi then
        local ok, _, _, _, _, _, _, _, maxStack = CALL(function() return gi(id) end)
        local ms = ok and SN(function() return maxStack end) or nil
        if ms then stackOf[id] = ms > 1 return ms > 1 end
    end
    return nil
end

-- the bags, in bag order: every radial item once (stacks counted together), sorted by group then first place
local function scan()
    local byId, list = {}, {}
    for _, bag in ipairs(PLAYER_BAGS) do
        local n = TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0
        for slot = 1, n do
            local id = TN(function() return C_Container.GetContainerItemID(bag, slot) end)
            if id then
                local okI, info = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
                if not okI then info = nil end
                local cnt = field(info, "stackCount")
                cnt = type(cnt) == "number" and cnt or 1
                local e = byId[id]
                if e then
                    e.c = e.c + cnt
                elseif e == nil then
                    local cs = itemClass(id)
                    local quest = false
                    local okQ, qi = CALL(function() return C_Container.GetContainerItemQuestInfo(bag, slot) end)
                    if okQ and type(qi) == "table" and (field(qi, "isQuestItem") == true or type(field(qi, "questID")) == "number") then quest = true end
                    local g = cs and groupOf(cs[1], cs[2], hasUse(id), quest)
                    if g then
                        local icon = field(info, "iconFileID")
                        e = { id = id, g = g, c = cnt, seq = #list + 1, i = type(icon) == "number" and icon or nil }
                        byId[id] = e
                        list[#list + 1] = e
                    else
                        byId[id] = false                          -- not a radial item (asked once per scan)
                    end
                end
            end
        end
    end
    table.sort(list, function(a, b) if a.g ~= b.g then return a.g < b.g end return a.seq < b.seq end)
    return list
end

-- ---------------------------------------------------------------- the stable columns
local colOf, itemAt, freedAt = {}, {}, {}  -- id -> col; col -> id; col -> when it was freed (0-based columns, as the pad's)
local kindOf = {}               -- r7: id -> "item" / "toy" (how its cell uses it)
local function assign(shown)
    if inCombat() then return false end                 -- the cells are frozen in a fight
    local now = GetTime()
    local want, changed = {}, false
    for _, e in ipairs(shown) do want[e.id] = true end
    for id, col in pairs(colOf) do
        if not want[id] then colOf[id] = nil; itemAt[col] = nil; freedAt[col] = now; changed = true end
    end
    for _, e in ipairs(shown) do
        if e.kind and kindOf[e.id] ~= e.kind then kindOf[e.id] = e.kind; changed = true end
        if colOf[e.id] == nil then
            for col = 0, CELLS - 1 do
                if itemAt[col] == nil and (freedAt[col] == nil or now - freedAt[col] >= QUARANTINE) then
                    colOf[e.id], itemAt[col], freedAt[col] = col, e.id, nil
                    changed = true
                    break
                end
            end
        end
    end
    return changed
end

-- ---------------------------------------------------------------- r31 THE PAUSE WHEEL'S GAME WINDOWS
-- The owner's ruling (2026-12-02, issue 651: "no collections tab at all"): the pause wheel's Collections, Clock and Minimap Settings stop
-- being greyed and open the GAME'S OWN windows, the way the game's own radial does (gamepadradial.lua: CollectionsMicroButton:Click(),
-- TimeManager_Toggle(), MinimapCluster.Tracking.Button:OpenMenu()) and the way the other rooms already open theirs (Character's
-- CharacterMicroButton cell): this row's cells past the items (CELLS .. CELLS + GW.N - 1, 4 more on the same secure row) are SECURE
-- CLICKS on the game's own buttons, their attributes set out of combat only (static in a fight):
--   CELLS + 0  open Collections = a click on CollectionsMicroButton (it toggles: no action while CollectionsJournal shows)
--   CELLS + 1  open the Clock   = a click on TimeManagerClockButton (the minimap clock: its own OnClick toggles the stopwatch / alarm
--              window, TimeManagerFrame; no action while that shows)
--   CELLS + 2  close Collections = a click on the journal's own close button (once the game has loaded it)
--   CELLS + 3  close the Clock   = a click on TimeManagerFrame's own close button
-- Minimap Settings has NO cell: the game's tracking button is a menu button that opens on the mouse's PRESS, which a secure click does
-- not make. The `gwin` document carries its box instead (game px, the pad's, while it is drawn), and the app presses it as a finger does
-- (Spells' gm3 Menu-button route). This block only hands the game's buttons to the template and READS frames (shown, a box); it never
-- calls a Blizzard toggle, writes no field on a Blizzard frame, no CVar, no binding, no macro. The doc:
--   { type = "gwin", v, why, row (nil = no pad row), cols = { collections, time }, x = { collections, time } (the close cells),
--     has = { collections, time, tracking } (the game has that button; a micro button also enabled), shown = { collections, time },
--     trk = the tracking button's box or nil, fight }
-- One table, one local: the main chunk keeps clear of Lua 5.1's 200-local limit.
-- r33 THE SHOP (feat/shop-slice; the user, 2026-12-08: "make the shop button link to the shop menu on the top screen"): the game's own
-- radial picks its Shop slice with StoreMicroButton:Click() (gamepadradial.lua); the Shop is the game's protected store, so it opens ONLY
-- through that button's own click (its OnClick: the game's ToggleStoreUI with the button's context), made here by two more secure cells:
--   CELLS + 4  open the Shop  = a click on StoreMicroButton, armed while the Shop is closed
--   CELLS + 5  close the Shop = a click on StoreMicroButton again (the micro button toggles: the game keeps it enabled while its Shop
--              shows), armed only while the Shop shows, so a stale B never opens it
-- The Shop's frame is the game's own (forbidden to add-ons): "shown" is read off the micro button, which the game PUSHES while its Shop
-- shows (StoreMicroButtonMixin:UpdateMicroButton: SetPushed / SetNormal), a plain widget read, watched twice a second (no hook on the
-- game's frames). "has" = the micro button is there, shown and enabled, the game's shop is on (C_StorePublic.IsEnabled or
-- C_CatalogShop.IsShop2Enabled) and no kiosk; else `off.store` says why ("kiosk", "unavailable", "hidden") and `offt.store` carries the
-- game's own words for it when it has them (the button's disabledTooltip). Never ToggleStoreUI, never StoreFrame_SetShown, nothing set
-- on the game's button. The doc's version is w2 from here (w1 = no "store" at all: the app says the add-on update line).
local GW = { V = "w2", N = 6, KEYS = { "collections", "time", "store" }, cell = {}, xcell = {},
             OPEN = { collections = "CollectionsMicroButton", time = "TimeManagerClockButton", store = "StoreMicroButton" },
             WIN = { collections = "CollectionsJournal", time = "TimeManagerFrame" },
             CLOSE = { collections = "CollectionsJournalCloseButton", time = "TimeManagerFrameCloseButton", store = "StoreMicroButton" } }
GW.COL = { collections = CELLS, time = CELLS + 1, store = CELLS + 4 }
GW.XCOL = { collections = CELLS + 2, time = CELLS + 3, store = CELLS + 5 }
-- a frame the game made (a widget answers GetObjectType), never a stand-in table
function GW.isFrame(v) return type(v) == "table" and S(function() return type(v.GetObjectType) == "function" end) == true end
function GW.frame(name) local v = _G[name]; if GW.isFrame(v) then return v end end
function GW.shown(key)
    if key == "store" then                                       -- r33: the game pushes its micro button while its Shop shows
        local b = GW.frame(GW.OPEN.store)
        return b ~= nil and S(function() return b:GetButtonState() end) == "PUSHED"
    end
    local w = GW.frame(GW.WIN[key])
    return w ~= nil and S(function() return w:IsShown() end) == true
end
function GW.closeButton(key)
    local b = GW.frame(GW.CLOSE[key])
    if key == "store" then return (b and GW.shown(key)) and b or nil end   -- r33: the toggle, only while the Shop shows
    if b then return b end
    local w = GW.frame(GW.WIN[key])
    local c = w and S(function() return w.CloseButton end)
    if GW.isFrame(c) then return c end
end
function GW.opener(key)
    local b = GW.frame(GW.OPEN[key])
    if not b then return nil end
    -- a micro button greys itself where the game says no (the game's radial greys its slice by IsEnabled too)
    if key == "collections" and S(function() return b:IsEnabled() end) == false then return nil end
    if key == "store" and GW.storeOff() then return nil end
    return b
end
-- r33: why the game's Shop cannot open now (nil = it can): "kiosk" (Kiosk mode: the button's OnClick does nothing), "unavailable" (the
-- game's shop is off, or the game disabled its button), "hidden" (no button drawn: the game's rules hide it); reads only
function GW.storeOff()
    local b = GW.frame(GW.OPEN.store)
    if not b then return "hidden" end
    if S(function() return Kiosk.IsEnabled() end) == true then return "kiosk" end
    if S(function() return b:IsShown() end) == false then return "hidden" end
    if S(function() return b:IsEnabled() end) == false then return "unavailable" end
    local on = S(function() return C_StorePublic.IsEnabled() end) == true or S(function() return C_CatalogShop.IsShop2Enabled() end) == true
    if not on then return "unavailable" end
    return nil
end
-- r33: the game's own words for a disabled Shop (its button's tooltip line), plain text only, else nil
function GW.storeWords()
    local b = GW.frame(GW.OPEN.store)
    local t = b and S(function() return b.disabledTooltip end)
    if type(t) == "string" and t ~= "" and #t <= 120 and (type(WC.isPlain) ~= "function" or WC.isPlain(t)) then return t end
end
-- the tracking menu's button, read only (this client's names, newest first)
function GW.trkButton()
    local mc = GW.frame("MinimapCluster")
    local t = mc and S(function() return mc.Tracking end)
    local b = type(t) == "table" and S(function() return t.Button end) or nil
    if GW.isFrame(b) then return b end
    return GW.frame("MiniMapTrackingButton") or GW.frame("MiniMapTracking")
end
-- arm the cells (OUT OF COMBAT only; in a fight a cell keeps what it was at its start)
function GW.arm()
    if inCombat() then return end
    for _, key in ipairs(GW.KEYS) do
        local c = GW.cell[key]
        if c then
            local b = (not GW.shown(key)) and GW.opener(key) or nil
            pcall(c.SetAttribute, c, "type", b and "click" or nil)
            pcall(c.SetAttribute, c, "clickbutton", b)
        end
        local x = GW.xcell[key]
        if x then
            local b = GW.closeButton(key)
            pcall(x.SetAttribute, x, "type", b and "click" or nil)
            pcall(x.SetAttribute, x, "clickbutton", b)
        end
    end
end
function GW.init(btn, col)
    for _, key in ipairs(GW.KEYS) do
        if col == GW.COL[key] then GW.cell[key] = btn end
        if col == GW.XCOL[key] then GW.xcell[key] = btn end
    end
    btn:SetAttribute("item", nil); btn:SetAttribute("toy", nil)
    GW.arm()
end

-- ---------------------------------------------------------------- the secure cells
local pad = WC.pad
local secureOk = type(pad) == "table" and type(pad.secureRow) == "function"
local frozen = {}               -- col -> id as the cells were last set (what a tap really uses)
local function cellInit(btn, col)
    if col >= CELLS then return GW.init(btn, col) end              -- r31: the pause wheel's game windows
    local id = itemAt[col]
    if id and kindOf[id] == "toy" then                           -- r7: a pinned toy (the game's own toy use)
        btn:SetAttribute("type", "toy")
        btn:SetAttribute("toy", id)
        btn:SetAttribute("item", nil)
    else
        btn:SetAttribute("type", id and "item" or nil)
        btn:SetAttribute("item", id and ("item:" .. id) or nil)
        btn:SetAttribute("toy", nil)
    end
    frozen[col] = id
end
local usedAt = {}               -- r20: item id -> when it was used (our cell's tap, or its Use spell's cast): a secret read then starts its learned length
local function onCell(col)
    -- a tap landed (after the game's own use): said, for the app and for the proof. r5 (Home's latency study: item use -> radialuse
    -- ~1.08 s): flushed AT ONCE, not at the next frame through the 0.2 s throttle -- the player is waiting on it (Sink's own rule), and
    -- a use comes at most about once a second
    if frozen[col] then usedAt[frozen[col]] = GetTime() end
    WC.send(WC.encode({ type = "radialuse", v = RV, col = col, id = frozen[col], fight = inCombat() or nil }))
    if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
end
-- the cells differ from the columns (a build refused or not run yet): built again at the next chance, out of combat
local function cellsStale()
    for id, col in pairs(colOf) do if frozen[col] ~= id then return true end end
    for col, id in pairs(frozen) do if colOf[id] ~= col then return true end end
    return false
end
-- r2 (the pad owner, 10-06: "NO ROW IS FREE" on pad6c; pad8 adds rows 38-47 that fit WoW Forever's 1080p): the row number the pad gave,
-- nil = no row (then no item has a cell and the document says `nopad`, so the app can say the radial cannot use items yet)
local padRow = nil
local function buildCells()
    if not secureOk or inCombat() then return false end
    local ok, row = pcall(pad.secureRow, ROW, CELLS + GW.N, cellInit, function(col) if col < CELLS then onCell(col) else GW.onCell(col) end end)
    padRow = (ok and type(row) == "number") and row or nil
    if not padRow then for col in pairs(frozen) do frozen[col] = nil end end   -- no row = no cell can be tapped
    return padRow ~= nil
end

-- r31: the game windows' document (see GW above): sent on a change of what it says, on the pause row's "wininfo" tap (fresh), at login
function GW.box(fr)
    if type(fr) ~= "table" then return nil end
    local ok, r = pcall(function()
        if not fr:IsVisible() then return nil end                   -- drawn (an alpha hide still takes a press, as every alpha hide)
        local pw, ph = GetPhysicalScreenSize()
        local uw, uh = UIParent:GetWidth(), UIParent:GetHeight()
        local l, t, w, h = fr:GetLeft(), fr:GetTop(), fr:GetWidth(), fr:GetHeight()
        if not (pw and ph and uw and uh and l and t and w and h) or uw <= 0 or uh <= 0 or w <= 0 or h <= 0 then return nil end
        local es = fr:GetEffectiveScale() / UIParent:GetEffectiveScale()
        local sx, sy = pw / uw, ph / uh
        local function r1(v) return math.floor(v * 10 + 0.5) / 10 end
        local x, y = r1(l * es * sx), r1((uh - t * es) * sy)
        if x < 0 or y < 0 or x > pw or y > ph then return nil end   -- off the screen: nothing to press
        return { x = x, y = y, w = r1(w * es * sx), h = r1(h * es * sy) }
    end)
    return ok and r or nil
end
function GW.doc(why, force)
    local d = { type = "gwin", v = GW.V, why = why, row = padRow and ROW or nil, cols = {}, x = {}, has = {}, shown = {},
                fight = inCombat() or nil }
    for _, key in ipairs(GW.KEYS) do
        if padRow and GW.cell[key] then d.cols[key] = GW.COL[key] end
        if padRow and GW.xcell[key] and GW.closeButton(key) then d.x[key] = GW.XCOL[key] end
        d.has[key] = GW.opener(key) ~= nil or nil
        d.shown[key] = GW.shown(key) or nil
    end
    d.trk = GW.box(GW.trkButton())
    d.has.tracking = d.trk ~= nil or nil
    -- r33: why the Shop cannot open (and the game's own words for it)
    local soff = (not d.has.store) and GW.storeOff() or nil
    if soff then d.off = { store = soff }; local w = GW.storeWords(); if w then d.offt = { store = w } end end
    -- r34: the DungeonJournal add-on's window (djPad below): `dj` only while that add-on is loaded (absent = not installed: nothing shown)
    if type(WC.djPad) == "table" and type(WC.djPad.into) == "function" then pcall(WC.djPad.into, d) end
    local parts = { tostring(d.row), tostring(d.fight), tostring(d.has.tracking), tostring(soff), tostring(d.offt and d.offt.store),
                    d.dj and (tostring(d.dj.shown) .. ":" .. tostring(d.dj.held)) or "-" }
    for _, key in ipairs(GW.KEYS) do
        parts[#parts + 1] = key .. ":" .. tostring(d.cols[key]) .. ":" .. tostring(d.x[key]) .. ":" .. tostring(d.has[key]) .. ":" .. tostring(d.shown[key])
    end
    local sig = table.concat(parts, "|")
    if not force and sig == GW.sig then return end
    GW.sig = sig
    WC.send(WC.encode(d))
    if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
end
-- a tap on one of the four cells (after the game's own click): the doc follows (the window's show / hide sends it too)
function GW.onCell(col)
    C_Timer.After(0.2, function() pcall(GW.doc, "tap") end)
end
-- the game's windows shown / hidden (post-hooks, read only): the cells re-armed out of combat, the doc sent
function GW.hook()
    for _, key in ipairs(GW.KEYS) do
        local w = GW.frame(GW.WIN[key])
        if w and not GW["hooked_" .. key] then
            GW["hooked_" .. key] = pcall(function()
                w:HookScript("OnShow", function() C_Timer.After(0, function() pcall(GW.arm); pcall(GW.doc, "show") end) end)
                w:HookScript("OnHide", function() C_Timer.After(0, function() pcall(GW.arm); pcall(GW.doc, "hide") end) end)
            end)
        end
    end
end
-- the row with no item at all still exists for the windows (out of combat; the item cells stay empty)
function GW.ensureRow() if not padRow and not inCombat() then buildCells() end end
-- r33: the Shop has no window of ours to hook: its micro button's push and its availability are read twice a second; a change re-arms the
-- two cells (out of combat) and sends the doc (change-only: GW.doc's own signature)
function GW.storeWatch()
    local st = tostring(GW.shown("store")) .. ":" .. tostring(GW.storeOff())
    if st == GW.storeSt then return end
    GW.storeSt = st
    pcall(GW.arm)
    pcall(GW.doc, "store")
end

local stickOn = false           -- r3: the stick catch's EnableGamePadStick(true) took (declared here: the document reads it)

-- ---------------------------------------------------------------- r7: PINS
-- The user 2026-10-06 (signed off via Home; "First page only"): any usable item -- consumables, the Hearthstone, quest items, worn
-- items with a Use (trinkets), toys -- can be PINNED to a slice of the wheel's FIRST page (slices 0-7; 4 is Home's "+" slice, never a
-- pin); pins stay put, the free slices fill by themselves, a pin that ran out is shown greyed and keeps its slice. The pins live HERE,
-- per character (SavedVariables: they survive an app reinstall), and every pinned item that is in the bags or worn gets a secure use
-- cell FIRST. Set from the app by ONE plain pad row "radialpin" (Quests' yes): the fixed keys s0-s7 (pick a slice, kept 2 s) and
-- "unpin" (columns 0-8, claimed first, kept through every retain), then each candidate item by its id (columns 9-39, the doc's k).
-- The app sends the pair as ONE call (TapBridge.taps). One pick = one action; a tap on an empty / stale column refuses and drops the
-- pick. Answer: `radialpinack` {op, slice, id, ok, why}. SavedVariables only: fine in fights (the new cell waits for the fight's end).
local PIN_NS, PIN_SLICES, PLUS_SLICE, PICK_S = "radialpin", 8, 4, 2
local PIN_FIXED = { "s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7", "unpin" }
local function whoKey()
    return (WC.charKey())                                               -- r27: nil until the realm is known (never "Name-?")
end
local function pinsFor(create)
    local k = whoKey()
    if not k then return nil end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.radialPins) ~= "table" then db.radialPins = {} end
    if type(db.radialPins[k]) ~= "table" then
        if not create then return nil end
        db.radialPins[k] = {}
    end
    return db.radialPins[k]
end

-- every usable item: the bags (any item with a Use), what is worn (with a Use), the toys (when this client has them)
local function toysHere() return type(C_ToyBox) == "table" and type(C_ToyBox.GetNumFilteredToys) == "function"
    and type(C_ToyBox.GetToyFromIndex) == "function" and type(PlayerHasToy) == "function" end
local function scanUsable()
    local list, by = {}, {}
    local function add(id, src, c, icon)
        local e = by[id]
        if e then e.c = e.c + (c or 0) return end
        e = { id = id, src = src, c = c or 0, i = icon }
        by[id] = e
        list[#list + 1] = e
    end
    for _, bag in ipairs(PLAYER_BAGS) do
        local n = TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0
        for slot = 1, n do
            local id = TN(function() return C_Container.GetContainerItemID(bag, slot) end)
            if id and hasUse(id) then
                local okI, info = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
                local cnt = okI and field(info, "stackCount")
                add(id, "bag", type(cnt) == "number" and cnt or 1, okI and field(info, "iconFileID") or nil)
            end
        end
    end
    for slot = 1, 19 do
        local id = TN(function() return GetInventoryItemID("player", slot) end)
        if id and hasUse(id) and not by[id] then add(id, "worn", 1, TN(function() return GetInventoryItemTexture("player", slot) end)) end
    end
    if toysHere() then
        local n = TN(function() return C_ToyBox.GetNumFilteredToys() end) or 0
        for k = 1, math.min(n, 200) do
            local id = TN(function() return C_ToyBox.GetToyFromIndex(k) end)
            if id and id > 0 and S(function() return PlayerHasToy(id) end) == true and not by[id] then add(id, "toy", 1, nil) end
        end
    end
    return list, by
end

-- the pick and the actions (the plain row's handler)
local pick = nil                -- { slice, t }: the last slice picked, for PICK_S seconds
local pinRow = nil
local soonPin                   -- below: the doc again after a change
local function pinAck(op, ok, why, slice, id)
    WC.send(WC.encode({ type = "radialpinack", v = RV, op = op, ok = ok and true or false, why = why, slice = slice, id = id }))
    if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
end
local function onPinTap(key)
    if key == nil then pick = nil; pinAck("tap", false, "empty column") return end
    if type(key) == "string" and key:match("^s%d$") then
        local sl = tonumber(key:sub(2))
        if sl == PLUS_SLICE then pick = nil; pinAck("pick", false, "plus slice", sl) return end
        pick = { slice = sl, t = GetTime() }
        return                                                       -- a no-action pick: no answer
    end
    local p = pick
    pick = nil                                                       -- one pick = one action
    local op = key == "unpin" and "unpin" or "pin"
    if key ~= "unpin" and type(key) ~= "number" then pinAck("tap", false, "unknown key") return end
    if not p or GetTime() - p.t > PICK_S then pinAck(op, false, "no slice picked", nil, type(key) == "number" and key or nil) return end
    local pins = pinsFor(true)
    if not pins then pinAck(op, false, "no character", p.slice) return end
    if key == "unpin" then
        local was = pins[p.slice]
        pins[p.slice] = nil
        pinAck("unpin", true, nil, p.slice, was)
    else
        local cs = itemClass(key)
        if cs and cs[1] == RECIPE then pinAck("pin", false, "a recipe", p.slice, key) if soonPin then soonPin() end return end   -- r14
        for sl, id in pairs(pins) do if id == key then pins[sl] = nil end end   -- one slice per item: a re-pin moves it
        pins[p.slice] = key
        pinAck("pin", true, nil, p.slice, key)
    end
    if soonPin then soonPin() end
end
if type(pad) == "table" and type(pad.op) == "function" and type(pad.slotFor) == "function" then
    local okR, row = pcall(pad.op, PIN_NS, PIN_NS, function(key) pcall(onPinTap, key) end)
    pinRow = okR and row or nil
    for _, k in ipairs(PIN_FIXED) do pcall(pad.slotFor, PIN_NS, k) end   -- claimed FIRST: columns 0-8
end
-- the candidates' columns (pinned first, then the auto list, the other usable items, worn, toys): kept through every retain with the
-- fixed keys; at most 31 have one (9-39); the rest come with k nil (the app shows them as not pinnable)
local function pinColumns(cand)
    if not pinRow then return end
    local keep = {}
    for _, k in ipairs(PIN_FIXED) do keep[k] = true end
    for _, c in ipairs(cand) do keep[c.id] = true end
    pcall(pad.retain, PIN_NS, keep)
    for _, k in ipairs(PIN_FIXED) do pcall(pad.slotFor, PIN_NS, k) end
    for _, c in ipairs(cand) do
        local ok, col = pcall(pad.slotFor, PIN_NS, c.id)
        c.k = (ok and type(col) == "number") and col or nil
    end
end

-- ---------------------------------------------------------------- the document
local lastKey
local HEARTH = 6948             -- r20: the Hearthstone (Home's clock extra; always watched)
local cdWatch = { [HEARTH] = true } -- r20: the item ids the `itemcd` document reads: set by collect() (usable bag items, worn, toys, pins)
-- r20: ONE item's cooldown read (C_Container.GetItemCooldown through CALL / S: a secret value is never compared or used):
-- { t0, d } running | "held" (enable = 0: a potion held until the fight ends) | "secret" | nil (ready / none / unreadable)
local function itemRead(id)
    local okC, st, dur, en = CALL(function() return C_Container.GetItemCooldown(id) end)
    if not okC then return nil end
    local sv, dv, ev = S(function() return st end), S(function() return dur end), S(function() return en end)
    -- r20a (review; the user's pick "honour enable=0 (held potion: dim, no number)"): HELD the game's own way (ContainerFrame: duration > 0
    -- and enable 0): an item with no cooldown can say enable 0 too, and was dimmed for good; a secret length with enable 0 = "heldq"
    -- (held only when we know it was used / is counting: cdScan)
    if ev == false or ev == 0 then
        if type(dv) == "number" and dv > 0 then return "held" end
        if dv == WC.SECRET then return "heldq" end
    end
    if sv == WC.SECRET or dv == WC.SECRET then return "secret" end
    if type(sv) == "number" and type(dv) == "number" and dv > 1.5 and sv > 0 and sv + dv > GetTime() then return { t0 = sv, d = dv } end
    return nil
end
local function collect()
    local all = scan()
    local usable, byUse = scanUsable()
    local pins = pinsFor(false) or {}
    -- r20: the ids the itemcd document reads (it never calls this function: it reads only this set)
    for id in pairs(cdWatch) do if id ~= HEARTH then cdWatch[id] = nil end end
    for _, u in ipairs(usable) do cdWatch[u.id] = true end
    for _, id in pairs(pins) do if type(id) == "number" then cdWatch[id] = true end end
    -- r7: the pinned items first (those in the bags or worn get the cells first), then the auto list without them
    local pinned, pinnedSet = {}, {}
    for sl = 0, PIN_SLICES - 1 do
        local id = pins[sl]
        -- r14: a recipe pinned before the ruling is cleared quietly (no dead slice)
        if type(id) == "number" then local cs = itemClass(id); if cs and cs[1] == RECIPE then pins[sl] = nil; id = nil end end
        if type(id) == "number" then
            pinnedSet[id] = true
            local u = byUse[id]
            pinned[#pinned + 1] = { s = sl, id = id, c = u and u.c or 0, src = u and u.src or nil, i = u and u.i or nil }
        end
    end
    local auto = {}
    for _, e in ipairs(all) do if not pinnedSet[e.id] then auto[#auto + 1] = e end end
    local shown = {}
    for _, p in ipairs(pinned) do
        if p.c > 0 then shown[#shown + 1] = { id = p.id, kind = p.src == "toy" and "toy" or "item" } end
    end
    local autoShown = {}
    for _, e in ipairs(auto) do
        if #shown >= CELLS then break end
        shown[#shown + 1] = { id = e.id, kind = "item" }
        autoShown[#autoShown + 1] = e
    end
    if (assign(shown) or cellsStale()) and not inCombat() then buildCells() end
    pcall(GW.ensureRow)                                                -- r31: the game windows' cells need the row even with no item
    local function cellFor(id)
        local col = colOf[id]
        if col ~= nil and frozen[col] ~= id then col = nil end        -- no cell for it yet (looted / pinned in a fight)
        return col
    end
    local pinDoc = {}
    for _, p in ipairs(pinned) do
        local d = { id = p.id, c = p.c, have = p.c > 0, src = p.src, i = p.i, col = p.c > 0 and cellFor(p.id) or nil, st = stackable(p.id) }
        d.n = TS(function() return C_Item.GetItemNameByID(p.id) end)
        if not d.i then d.i = TN(function() return C_Item.GetItemIconByID(p.id) end) end
        pinDoc[tostring(p.s)] = d
    end
    -- the candidates: pinned, then the auto list, then every other usable item (bag order), worn, toys
    local cand, seen = {}, {}
    local function addCand(id, src, icon)
        if seen[id] then return end
        seen[id] = true
        cand[#cand + 1] = { id = id, src = src or "bag", i = icon }
    end
    for _, p in ipairs(pinned) do addCand(p.id, p.src, p.i) end
    for _, e in ipairs(all) do addCand(e.id, "bag", e.i) end
    for _, u in ipairs(usable) do addCand(u.id, u.src, u.i) end
    pinColumns(cand)
    for _, c in ipairs(cand) do
        c.n = TS(function() return C_Item.GetItemNameByID(c.id) end)
        if not c.i then c.i = TN(function() return C_Item.GetItemIconByID(c.id) end) end
    end
    local items = {}
    for _, e in ipairs(autoShown) do
        local d = { col = cellFor(e.id), id = e.id, c = e.c, g = e.g, i = e.i, st = stackable(e.id) }
        d.n = TS(function() return C_Item.GetItemNameByID(e.id) end)
        if not d.i then d.i = TN(function() return C_Item.GetItemIconByID(e.id) end) end
        items[#items + 1] = d
    end
    -- frozen cells whose item is gone (used up in a fight): said as dead, so the app never offers them
    local live = {}
    for _, d in ipairs(items) do live[d.id] = true end
    for _, p in ipairs(pinned) do if p.c > 0 then live[p.id] = true end end
    local dead = {}
    for col = 0, CELLS - 1 do
        local id = frozen[col]
        if id and not live[id] then dead[#dead + 1] = col end
    end
    local noK = 0
    for _, c in ipairs(cand) do if c.k == nil then noK = noK + 1 end end
    return { items = items, more = (#auto > #autoShown) and (#auto - #autoShown) or nil, dead = next(dead) and dead or nil,
             fight = inCombat() or nil, row = ROW, cells = CELLS, pad = padRow ~= nil or nil,
             nopad = (padRow == nil) or nil, sticks = stickOn or nil,
             pins = next(pinDoc) and pinDoc or nil, cand = cand, prow = pinRow and PIN_NS or nil, nok = noK > 0 and noK or nil,
             toys = toysHere() or nil }
end
local function emit(force, now)
    local doc = collect()
    local key = WC.encode(doc)
    if key == lastKey and not force then return false end
    lastKey = key
    local fbOut = { type = "radial", v = RV, r = doc }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { r = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
    if now and type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
    return true
end
soonPin = function() pcall(emit, true, true) end
local queued = false
local function soon(force)
    if queued then return end
    queued = true
    C_Timer.After(0.3, function() queued = false; pcall(emit, force) end)
end

-- ---------------------------------------------------------------- r20: THE ITEM COOLDOWNS (`itemcd`)
-- The user's picks 2026-11-13 (feat/item-cooldowns): "cooldowns on radial slices AND bag slots: dark pie sweep + seconds"; the clock
-- extras on Home ("Hearthstone, class teleport (Astral Recall etc., only once known), gold, free bag slots"); in combat "LEARNED LENGTHS
-- in the style of the existing facecd ... if never learned, show the never-secret isActive dim only. Also: a countdown that started before
-- the fight keeps running"; "itemcd document per 1a: event-driven only ... 0.3 s merge, change-only, NEVER calls collect()/pad.retain/
-- buildCells"; "honour enable=0 (held potion: dim, no number)".
--   { type = "itemcd", v, t = { ["<item id>"] = { d, l, e? } | { h = true } (held) | { x = true } (running, length unknown) },
--     hs = { have, i } (the Hearthstone), tp = { id, n, i, cd = { d, l, e? } | x } (the class teleport the player knows),
--     pet = { h } (r28: the pet's happiness, 1 unhappy / 2 content / 3 happy, only while a pet with happiness is out), fight }
-- An id that is not in `t` is ready (out of a fight; in a fight the app keeps what it counts). It reads ONLY the ids collect() left in
-- cdWatch (and the Hearthstone): no bag walk, no cell, no pad call. Sent on BAG_UPDATE_COOLDOWN / PLAYER_REGEN_ENABLED / _DISABLED /
-- PLAYER_ENTERING_WORLD, and on the player's cast of an item's Use spell or the teleport (the read that starts a learned length), 0.3 s
-- merged, and only when an (id, start, length, state) changed. Nothing ticks.
-- LEARNED LENGTHS (facecd's way, PadMap m81): every plain read learns the cooldown's length, per character (name-realm), in
-- WowCompanionSpellsDB.cdLearn[who]: ["i<item id>"] / ["s<spell name>"] = seconds. A secret read right after a use starts the learned
-- length (e = true, estimated); never learned = { x = true } (dimmed, no number); a countdown already running is kept.
local function learnDb()
    local k = whoKey()
    if not k then return nil end
    if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
    local db = _G.WowCompanionSpellsDB
    if type(db.cdLearn) ~= "table" then db.cdLearn = {} end
    if type(db.cdLearn[k]) ~= "table" then db.cdLearn[k] = {} end
    return db.cdLearn[k]
end
local TELEPORTS = { 556, 18960, 193753, 50977, 126892 }   -- Astral Recall, Teleport: Moonglade, Dreamwalk, Death Gate, Zen Pilgrimage
local function knows(id)
    return S(function() return IsPlayerSpell(id) end) == true or S(function() return IsSpellKnown(id) end) == true
end
local function teleportNow()
    for _, id in ipairs(TELEPORTS) do if knows(id) then return id end end
    return nil
end
local itemRun = {}              -- item id -> { t0, d, e? } | { held = true } | { dim = true }
local tpRun = nil               -- the teleport's: { id, t0, d, e? } | { id, dim = true }
local tpCastAt = nil            -- when the teleport was last cast (a secret read then starts its learned length)
local function r1(v) return math.floor(v * 10 + 0.5) / 10 end
local function cdScan(now)
    local fight = inCombat()
    local learn = learnDb()
    for id in pairs(cdWatch) do
        local cur = itemRun[id]
        if cur and cur.d and now >= cur.t0 + cur.d then itemRun[id] = nil; cur = nil end
        local r = itemRead(id)
        if type(r) == "table" then
            itemRun[id] = { t0 = r.t0, d = r.d }
            if learn then learn["i" .. id] = r1(r.d) end
        elseif r == "held" or (r == "heldq" and ((cur and cur.held) or (usedAt[id] and now - usedAt[id] < 3))) then
            itemRun[id] = { held = true }
        elseif r == "secret" or r == "heldq" then
            -- the game keeps it secret (a fight): a running countdown stays; a use just now starts its learned length, else the dim
            local used = usedAt[id]
            if used and now - used < 3 and not (cur and cur.d and cur.t0 >= used - 0.5) then
                local d = learn and learn["i" .. id]
                itemRun[id] = (type(d) == "number" and d > 0) and { t0 = used, d = d, e = true } or { dim = true }
            end
        elseif not (fight and cur) then
            itemRun[id] = nil                                       -- a plain "ready" (in a fight a missing read keeps what runs)
        end
    end
    for id in pairs(itemRun) do if not cdWatch[id] then itemRun[id] = nil end end
    -- the class teleport (a spell): its own read; the same learned / secret rule by its name
    local tp = teleportNow()
    if not tp then tpRun = nil
    else
        if tpRun and (tpRun.id ~= tp or (tpRun.d and now >= tpRun.t0 + tpRun.d)) then tpRun = nil end
        local ok, cd = CALL(function() return C_Spell.GetSpellCooldown(tp) end)
        local st = ok and type(cd) == "table" and S(function() return cd.startTime end) or nil
        local du = ok and type(cd) == "table" and S(function() return cd.duration end) or nil
        local nm = TS(function() return C_Spell.GetSpellName(tp) end)
        if st == WC.SECRET or du == WC.SECRET then
            if tpCastAt and now - tpCastAt < 3 and not (tpRun and tpRun.d and tpRun.t0 >= tpCastAt - 0.5) then
                local d = learn and nm and learn["s" .. nm]
                local active = S(function() return cd.isActive end) == true                 -- isActive is never secret
                if type(d) == "number" and d > 0 then tpRun = { id = tp, t0 = tpCastAt, d = d, e = true }
                elseif active then tpRun = { id = tp, dim = true } end
            end
        elseif type(st) == "number" and type(du) == "number" and du > 1.5 and st > 0 and st + du > now then
            tpRun = { id = tp, t0 = st, d = du }
            if learn and nm then learn["s" .. nm] = r1(du) end
        elseif not (fight and tpRun) then
            tpRun = nil
        end
    end
    return tp, fight
end
local cdLastKey = nil
local function cdEmit(force)
    local now = GetTime()
    local tp, fight = cdScan(now)
    local t, sig = {}, {}
    for id, e in pairs(itemRun) do
        local k = tostring(id)
        if e.held then t[k] = { h = true }; sig[#sig + 1] = k .. "h"
        elseif e.dim then t[k] = { x = true }; sig[#sig + 1] = k .. "x"
        else
            local left = e.t0 + e.d - now
            if left > 0 then
                t[k] = { d = r1(e.d), l = r1(left), e = e.e or nil }
                sig[#sig + 1] = k .. ":" .. r1(e.t0) .. ":" .. r1(e.d)
            end
        end
    end
    table.sort(sig)
    local tpDoc = nil
    if tp then
        tpDoc = { id = tp, n = TS(function() return C_Spell.GetSpellName(tp) end), i = TN(function() return C_Spell.GetSpellTexture(tp) end) }
        if tpRun and tpRun.dim then tpDoc.x = true; sig[#sig + 1] = "tpx"
        elseif tpRun and tpRun.d and tpRun.t0 + tpRun.d > now then
            tpDoc.cd = { d = r1(tpRun.d), l = r1(tpRun.t0 + tpRun.d - now), e = tpRun.e or nil }
            sig[#sig + 1] = "tp:" .. r1(tpRun.t0) .. ":" .. r1(tpRun.d)
        end
        sig[#sig + 1] = "tp" .. tp
    end
    local have = TN(function()
        if type(C_Item) == "table" and type(C_Item.GetItemCount) == "function" then return C_Item.GetItemCount(HEARTH) end
        return GetItemCount(HEARTH)
    end)
    local hs = { i = TN(function() return C_Item.GetItemIconByID(HEARTH) end) }
    if have ~= nil then hs.have = have > 0 end                       -- nil = not readable now (the app shows it)
    sig[#sig + 1] = "hs" .. tostring(hs.have) .. (fight and "f" or "")
    -- r28: the pet's happiness (Home's clock extras; the HUD's face moved there, Trail prd22): a plain number 1..3 only (a secret, none,
    -- a pet without happiness - a warlock's demon - or no pet: no `pet`); read-only, the same calls the HUD's face made
    local happy = TN(function()
        if type(C_PetInfo) == "table" and type(C_PetInfo.GetPetHappiness) == "function" then return C_PetInfo.GetPetHappiness() end
        if type(GetPetHappiness) == "function" then return GetPetHappiness() end
    end)
    local petDoc = nil
    if happy and happy >= 1 and happy <= 3 then
        petDoc = { h = math.floor(happy) }
        sig[#sig + 1] = "pet" .. petDoc.h
    end
    local key = table.concat(sig, ",")
    if key == cdLastKey and not force then return false end
    cdLastKey = key
    WC.send(WC.encode({ type = "itemcd", v = RV, who = whoKey(), t = next(t) and t or nil, hs = hs, tp = tpDoc, pet = petDoc,
        fight = fight or nil }))
    WC.push()
    return true
end
local cdQueued, cdForce = false, false
local function cdSoon(force)
    if force then cdForce = true end
    if cdQueued then return end
    cdQueued = true
    C_Timer.After(0.3, function() cdQueued = false; local fo = cdForce; cdForce = false; pcall(cdEmit, fo) end)
end
local cdFrame = CreateFrame("Frame")
for _, e in ipairs({ "BAG_UPDATE_COOLDOWN", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "PLAYER_ENTERING_WORLD" }) do
    pcall(function() cdFrame:RegisterEvent(e) end)
end
pcall(function() cdFrame:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
-- r28: the pet's happiness (and a pet called / dismissed) - the same change-only doc, nothing else read
for _, e in ipairs({ "UNIT_HAPPINESS", "UNIT_PET", "PET_UI_UPDATE" }) do pcall(function() cdFrame:RegisterEvent(e) end) end
cdFrame:SetScript("OnEvent", function(_, e, unit, _, spellID)
    if e == "UNIT_SPELLCAST_SUCCEEDED" then
        if unit ~= "player" then return end
        local sid = SN(function() return spellID end)
        if not sid then return end
        local item = useItemOf[sid]
        if item then usedAt[item] = GetTime(); cdSoon(false)
        else
            for _, tp in ipairs(TELEPORTS) do if tp == sid then tpCastAt = GetTime(); cdSoon(false) end end
        end
        return
    end
    -- r28: the pet's events only when something changed (change-only: UNIT_PET fires for party members' pets too)
    if e == "UNIT_HAPPINESS" or e == "UNIT_PET" or e == "PET_UI_UPDATE" then cdSoon(false); return end
    cdSoon(e ~= "BAG_UPDATE_COOLDOWN")
end)
if type(WC.snapshot) == "function" and type(hooksecurefunc) == "function" then
    pcall(hooksecurefunc, WC, "snapshot", function(reason) if reason == "login" or reason == "manual" then cdSoon(true) end end)
end

-- ---------------------------------------------------------------- r3: THE STICK CATCH
-- v2 (the user: TAP Up / HOLD Up, BOTH sticks aim; MEASURED on the first run: the right stick turned the camera while the wheel was open):
-- an invisible frame of ours with EnableGamePadStick(true) -- while SHOWN it captures BOTH sticks: the character does not walk, the camera
-- does not turn (ControllerForever's wheel and Blizzard's soft cursor do the same; its older CVar route was dropped). Shown while the
-- shared capture's holder is the radial's guest, hidden otherwise. EnableGamePadStick is a protected call: made ONCE, out of combat; a
-- plain frame's Show / Hide works in fights too. NO CVar is changed (nothing to restore after a crash or a reload). The app aims with
-- its own reading of the controller (Android side), which this does not touch.
local GUEST_HOLDER = "pad:radial"
local catch = CreateFrame("Frame", "WowCompanionRadialStickCatch", UIParent)
catch:Hide()
pcall(function() catch:SetAllPoints(UIParent) end)
pcall(function() catch:EnableMouse(false) end)
-- r15 (the user on 1.0.9-test20: "The control sticks are not locking on the dpad up radial"): the catch sits over every window's strata (a
-- frame of ours higher in the stick's order than a window's own), and counts what it caught while shown (the radialstick doc's n / pass)
pcall(function() catch:SetFrameStrata("TOOLTIP") end)
catch.n, catch.pass, catch.mode = 0, 0, nil
-- r4, MEASURED on b59 (13:48-13:49): the frame was shown with its sticks enabled, yet "the camera is taking over again on the top".
-- The handler's ANSWER decides: Blizzard's own soft cursor (blizzard_gamepadsoftcursor/softcursor.lua) and stick listener
-- (inputbindingstack/inputaxisbinding.lua) return FALSE for a stick they use ("handled": the game does not get it) and TRUE to pass it
-- on ("unhandled"). r3's handler returned nothing, which passed both sticks on. Now both are kept: false for every stick.
-- r15 (the user: "On the class radial only the right control stick should be locked") passed Left / Movement on for the CLASS wheel.
-- r22 REPLACES it (the user 2026-11-16: "I think that either stick should work those wheels.", pick: "Both sticks aim, no walking"): the
-- class wheel aims with either stick (the app reads both), so it keeps both, as the item / spell / pause wheels do: the character does
-- not walk while a class wheel is open. catch.mode still says "class" (the radialstick doc); `pass` stays 0 for it
-- r32 THE TARGET WHEEL WALKS (fix/player-menu-move; the user, 2026-12-07: "when opening another players interact menu sometimes they
-- move out of range and I cant follow them because my left stick is stopped when its open, I need to be able to move still"): the app's
-- TARGET wheel (a bare Y on a target: PadMap's OV.tg.read -> WC.pmenu.read("target", "radial")) holds the same guest "radial" as the
-- item / spell / pause wheels, so this catch kept both sticks and the character could not follow. While the "radial" hold is the
-- target wheel's, catch.mode is "walk": the LEFT stick (Left / Movement) goes on to the game (the character walks, r15's pattern,
-- counted in `pass`) and the right one stays kept (the camera; the app aims that wheel with the right stick and the D-pad only). The
-- hold is the target wheel's when that read came less than TARGET_S before it (catch.tAt, by a post-hook on WC.pmenu.read: a re-read
-- after a run, src "party" and the portrait's read never count); any other wheel's button (the arm hooks) ends it at once, and it ends
-- when the guest stops holding. Show / Hide and a hook on our own table only: no CVar, binding or macro, nothing of the game's written.
catch.TARGET_S, catch.tAt, catch.walk = 4, nil, nil
catch:SetScript("OnGamePadStick", function(_, stick, x, y, len)
    catch.lastStick = stick
    if catch.mode == "walk" and (stick == "Left" or stick == "Movement") then catch.pass = catch.pass + 1 return true end
    catch.n = catch.n + 1
    return false
end)
-- r32: the target wheel's read stamps catch.tAt (WC.pmenu lives in WowCompanionQuests: hooked once it exists)
catch.hookRead = function()
    local P = WC.pmenu
    if catch.readHooked or type(P) ~= "table" or type(P.read) ~= "function" or type(hooksecurefunc) ~= "function" then return end
    catch.readHooked = pcall(hooksecurefunc, P, "read", function(_, src, again)
        if src == "radial" and not again then catch.tAt = GetTime() end
    end) and true or false
end
local function enableSticks()
    if stickOn or inCombat() then return stickOn end
    local ok = pcall(function() catch:EnableGamePadStick(true) end)
    stickOn = ok and S(function() return catch:IsGamePadStickEnabled() end) == true
    return stickOn
end
-- r5 PRE-ARM (Home's latency study: Up -> the frame shown = 260 ms median, 2.9 s worst, waiting for the guest's hold): the moment the
-- router clicks Home's WowCompanionPadRadial (~24 ms after the press) the frame shows. It stays while (the guest holds) OR (armed less
-- than 1.5 s ago and nobody holds yet); the guest's hold ENDS the arm, so its free hides the frame at once (a quick HOLD and let go).
local ARM_S = 1.5
local armedAt = nil
local hubHooked = false
local stickSync
-- r8: the SPELL RADIAL's button (Hub hub8, SpellRadial.lua) arms it too: the same guest "radial" holds both wheels
-- r11: the PAUSE wheel's button too (Hub hub9, Home's radial pause menu: Start on plain Home): every wheel shares the guest
-- r17 / r19: the other spell radials' buttons too (Hub hub47, q3: WowCompanionPadSpellRadial2..6)
local EXTRA_ARM = { "WowCompanionPadSpellRadial", "WowCompanionPadPause", "WowCompanionPadSpellRadial2", "WowCompanionPadSpellRadial3",
                    "WowCompanionPadSpellRadial4", "WowCompanionPadSpellRadial5", "WowCompanionPadSpellRadial6" }
local extraHooked = {}
-- r22 (the user, 2026-11-16: "the control sticks arent working on the party inspect radials, they are still walking and looking around"):
-- a Party mode wheel (a member's or the pet's) holds no guest (a hold would end Party mode), so the catch also shows while the party
-- pad's own menu sub-state is on (PadMap's wc-pmenu: Y's menu, or a hold's MENU HOLD with Party mode on; a plain attribute READ) or
-- since a hold's MENU HOLD with Party mode off, until MENU DONE (the wheel's close). Both are the player's own presses. PARTY_MAX: a lost
-- MENU DONE never keeps the sticks
local PARTY_HOOK = { WowCompanionPartyMenuHold = true, WowCompanionPartyMenuDone = false }
local PARTY_MAX = 60
local partyHeldAt, pmenuSince = nil, nil
local wheelSent = false   -- r22: the lists go out on the REAL wheel's opening edge, even with the party catch already shown
local function allHooked()
    for _, n in ipairs(EXTRA_ARM) do if not extraHooked[n] then return false end end
    for n in pairs(PARTY_HOOK) do if not extraHooked[n] then return false end end
    return true
end
local function partyMenu()
    local pp = _G.WowCompanionPartyPad
    if type(pp) ~= "table" or type(pp.GetAttribute) ~= "function" then return false end
    return S(function() return pp:GetAttribute("wc-pmenu") end) == true
end
local function hookHub()
    for n, held in pairs(PARTY_HOOK) do
        local sb = not extraHooked[n] and _G[n]
        if type(sb) == "table" and type(sb.HookScript) == "function" then
            extraHooked[n] = pcall(function() sb:HookScript("OnClick", function() partyHeldAt = held and GetTime() or nil; pcall(stickSync) end) end)
        end
    end
    for _, n in ipairs(EXTRA_ARM) do
        local sb = not extraHooked[n] and _G[n]
        if type(sb) == "table" and type(sb.HookScript) == "function" then
            extraHooked[n] = pcall(function() sb:HookScript("OnClick", function()
                armedAt = GetTime(); catch.tAt = nil; catch.walk = false; pcall(stickSync)     -- r32: another wheel: no walking
            end) end)
        end
    end
    if hubHooked then return true end
    local b = _G.WowCompanionPadRadial
    if type(b) ~= "table" or type(b.HookScript) ~= "function" then return false end
    hubHooked = pcall(function() b:HookScript("OnClick", function()
        armedAt = GetTime(); catch.tAt = nil; catch.walk = false; pcall(stickSync)             -- r32: the item wheel: no walking
    end) end)
    return hubHooked
end
local function holderNow()
    local cap = WC.capture
    if type(cap) ~= "table" or type(cap.state) ~= "function" then return nil end
    local ok, st = pcall(cap.state)
    return ok and type(st) == "table" and st.holder or nil
end
stickSync = function()
    if not stickOn then enableSticks() end
    if not hubHooked or not allHooked() then hookHub() end
    if not catch.readHooked then catch.hookRead() end
    local holder = holderNow()
    -- r32: the "radial" hold is the target wheel's (its read came less than TARGET_S ago), another wheel's, or nobody's
    if holder ~= GUEST_HOLDER then catch.walk = nil
    elseif catch.tAt and GetTime() - catch.tAt < catch.TARGET_S then catch.walk = true
    elseif catch.walk == nil then catch.walk = false end
    if holder == GUEST_HOLDER then catch.tAt = nil end
    if holder == GUEST_HOLDER then armedAt = nil end              -- the hold has come: the arm has done its job
    local armed = armedAt ~= nil and holder == nil and (GetTime() - armedAt) < ARM_S
    -- r13 (b-class-takeover, Quests q44): the app's CLASS wheel's guest holds the camera still the same way while it aims
    local wheel = holder == GUEST_HOLDER or holder == "pad:class" or armed
    -- r22: a Party mode wheel is open (see PARTY_HOOK)
    local now = GetTime()
    if partyMenu() then pmenuSince = pmenuSince or now else pmenuSince = nil end
    if partyHeldAt and now - partyHeldAt >= PARTY_MAX then partyHeldAt = nil end
    local party = (pmenuSince ~= nil and now - pmenuSince < PARTY_MAX) or partyHeldAt ~= nil
    local want = (wheel or party) and stickOn
    catch.mode = holder == "pad:class" and "class" or (holder == GUEST_HOLDER and catch.walk and not party and "walk") or nil
    local realWheel = (want and wheel) and true or false
    if realWheel and not wheelSent then
        -- r6 (the user, b65: "A sometimes doesn't use it" -- MEASURED: after an app restart every wheel had 0 items, because this doc is
        -- sent only on a change and the app's log replay no longer held the last one): the FULL list again on every opening (the arm or
        -- the hold), flushed at once, so the app always has it before any A
        pcall(emit, true, true)
        -- r10 (Home: "so the wheel never opens on a stale list"): the SPELL radial's full list too, at the same opening (the two wheels
        -- share the guest, so the edge cannot tell which one opens; its list is small), flushed at once
        if type(WC.spellRadial) == "table" and type(WC.spellRadial.emit) == "function" then pcall(WC.spellRadial.emit, true) end
    end
    wheelSent = realWheel
    if want ~= (catch:IsShown() and true or false) then
        local caught, passed = catch.n, catch.pass
        catch.n, catch.pass = 0, 0
        if want then catch:Show() else catch:Hide() end
        WC.send(WC.encode({ type = "radialstick", v = RV, on = want or false, ok = stickOn or nil, fight = inCombat() or nil,
                            arm = (want and armed and holder == nil) or nil, holder = holder, party = (want and party) or nil,
                            mode = catch.mode, n = (not want) and caught or nil, pass = (not want and passed > 0) and passed or nil }))
        WC.push()
    end
end
pcall(enableSticks)
if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
    pcall(C_Timer.NewTicker, 0.1, function() pcall(stickSync) end)
    pcall(C_Timer.NewTicker, 0.5, function() pcall(GW.storeWatch) end)          -- r33: the Shop's push and availability
end

-- ---------------------------------------------------------------- events
local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, e, a1)
    -- r31: the game windows' cells and document (the journal loads on demand; the clock with the game's UI)
    if e == "ADDON_LOADED" then
        if a1 == "Blizzard_Collections" or a1 == "Blizzard_TimeManager" then pcall(GW.hook); pcall(GW.arm); pcall(GW.doc, "loaded") end
        return
    end
    if e == "PLAYER_ENTERING_WORLD" or e == "PLAYER_REGEN_ENABLED" or e == "PLAYER_REGEN_DISABLED" then
        pcall(GW.hook); pcall(GW.arm)
        C_Timer.After(0.5, function() pcall(GW.doc, e == "PLAYER_ENTERING_WORLD" and "login" or "fight") end)
    end
    if e == "PLAYER_ENTERING_WORLD" then soon(true); pcall(enableSticks); pcall(hookHub)
    elseif e == "PLAYER_REGEN_ENABLED" then soon(true); pcall(enableSticks)   -- the cells catch up; r3: the stick catch if a fight delayed it
    else soon(false) end
end)
pcall(function() f:RegisterEvent("ADDON_LOADED") end)
-- r20: NO BAG_UPDATE_COOLDOWN here (the user's pick 2026-11-13, rule 1a: a cooldown event never rebuilds the list or the cells, the
-- class of v2's ADDON_ACTION_FORBIDDEN): the cooldowns ride the `itemcd` document above
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "BAG_UPDATE_DELAYED", "GET_ITEM_INFO_RECEIVED",
                     "PLAYER_EQUIPMENT_CHANGED", "TOYS_UPDATED",
                     "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED" }) do
    pcall(function() f:RegisterEvent(e) end)
end

WC.gameWin = { version = GW.V, doc = function(why) return GW.doc(why or "manual", true) end, gw = GW }   -- r31: the pause row's "wininfo"; r33: the Shop too
WC.radial = { version = RV, emit = function(force) return emit(force) end, collect = collect, groupOf = groupOf,
              colOf = colOf, frozen = frozen, catch = catch, stickSync = function() return stickSync() end,
              pinTap = function(key) return onPinTap(key) end,
              -- r20: the item cooldowns (Home's clock extras, the item wheel, the bags) and the count rule
              itemcd = function(force) return cdEmit(force) end, cdWatch = cdWatch, stackable = function(id) return stackable(id) end }

-- ==================================================================== THE SPELL RADIALS (q2) =====
-- r9 (Home, 2026-10-07: WoW loads a NEW file of a TOC only when the game starts, never on /reload): the spell radial rides this
-- file, so one /reload brings it. Its own function: its own locals, nothing shared with the consumables radial above.
-- q2 SEVERAL SPELL RADIALS (the user's picks 2026-11-08: "create new radial on that tab of the controller page and then be able to select
-- them from a list to edit each"; "Each its own button"; "Up to 8, no pages"; "The radials should not have empty slots, but instead have
-- things evenly distributed by how many items are in it"): up to MAX (6) radials per character, in FIXED SLOTS 1..6 (slot n = the bar
-- command DSSRADIAL / DSSRADIAL<n>, Hub's WowCompanionPadSpellRadial / ...<n>), each an ORDERED list of at most PER (8) spells, no gaps:
-- Home spreads them evenly. A radial's name, icon and Hold / Tap are the app's (per character, per slot); the spells are here because
-- each needs a secure cell. q1's single radial (24 places, 3 pages) moves over once: each page with spells becomes a radial, in order.
--   1. the `sradial` document: r = { list = [{ u = slot, items = [{ id, col, n, i, cd }] }], row, cells, pad / nopad, dead, fight }.
--   2. ONE TAP = ONE CAST, IN FIGHTS TOO: the secure pad row "sradial", CELLS (40) cells shared by every radial (a spell on two radials
--      has one cell): each a SecureActionButton type "spell", spell <id>. Cells are set OUT of combat only (the set FREEZES at a fight's
--      start). Columns are STABLE per spell (a freed one waits 30 s). A 41st different spell is refused ("full").
--   3. The Controller room's "Spell radial" tab (PadTabCtl) fills them through WC.spellRadial (out of combat).
-- No game window, no Blizzard UI call, nothing written but our own cells and the character's choice.
local function spellRadial()
    local WC = _G.WowCompanion
    if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
    local S, SN, CALL = WC.S, WC.SN, WC.CALL

    local SRV = "q10"               -- bump on every change; q10 THE CHOSEN ICON ON THE BUTTON (RV r30; the user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast" - the icon CHOSEN for the radial in the Controller room): the app tells each radial's chosen icon (Book b91: padtab page 4, codes 16-21 + six digits; WC.spellRadial.setIcon), kept per character in our own store (`ic`); shown(r) = that icon (its spell when one of the radial's spells wears it, else none), else the first spell; the list says `ic` per radial (the app re-sends a differing one); q9's last-cast pick (`p`) is gone; q9 THE PICKED SPELL ON THE BUTTON (RV r29); q8 (RV r27): whoKey() is WC.charKey(), never a partial "Name-?" key; q7 PET RECALL ONLY (RV r25): q6's Smart pet cast text gone, q5's cells; q5 PET SPELLS (#234, the user: "build it"): a pet's spell on a radial (the Controller room's chooser lists them, Spells s10) is cast by its NAME - type "spell" with the name is CastSpellByName, the call the game's own /cast makes, and the pet's best rank; a number would be CastSpellByID (WC.spellsPetName, kept per character so a pet that is not out keeps its cell); the frozen record and the use answer keep the spell id; q4 (feat/item-cooldowns; the user 2026-11-13: "LEARNED LENGTHS in the style of the existing facecd ... if never learned, show the never-secret isActive dim only"): every plain read learns the spell's length (per character, Radial r20's cdLearn), a secret read after a cast starts it (cd.e), never learned = act (dim); q3: q2 back with r17e's row guard and no SPELL_UPDATE_COOLDOWN sweep (q1b's sradialcd)
    local ROW, CELLS = "sradial", 40 -- the secure pad row: 40 cells, shared by every radial
    local MAX, PER = 6, 8
    local QUARANTINE = 30           -- seconds a freed column stays unused (as the consumables radial's)

    local function real(v) return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW end
    local function TS(fn) local v = S(fn); if type(v) == "string" and real(v) and v ~= "" then return v end end
    local function TN(fn) local v = S(fn); if type(v) == "number" then return v end end
    local function inCombat() return S(function() return InCombatLockdown() end) == true end

    -- ---------------------------------------------------------------- the character's radials: slot -> { ids = { spell id, ... } }
    local function whoKey()
        return (WC.charKey())                                           -- q8: nil until the realm is known (never "Name-?")
    end
    local function store()
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        local db = _G.WowCompanionSpellsDB
        if type(db.sradials) ~= "table" then db.sradials = {} end
        local k = whoKey()
        if not k then return {} end
        if type(db.sradials[k]) ~= "table" then
            -- q1 -> q2, once: each of the old radial's pages that holds spells becomes a radial (its places in order); none = one empty
            local out, n = {}, 0
            local old = type(db.sradial) == "table" and type(db.sradial[k]) == "table" and db.sradial[k] or {}
            for page = 1, 3 do
                local ids = {}
                for p = 1, 8 do
                    local id = old[(page - 1) * 8 + p]
                    if type(id) == "number" and id > 0 then ids[#ids + 1] = id end
                end
                if #ids > 0 and n < MAX then n = n + 1; out[n] = { ids = ids } end
            end
            if n == 0 then out[1] = { ids = {} } end
            db.sradials[k] = out
        end
        return db.sradials[k]
    end
    local function okSlot(r) return type(r) == "number" and r >= 1 and r <= MAX and r == math.floor(r) end
    local function rad(r) local st = store(); local v = okSlot(r) and st[r]; if type(v) == "table" then if type(v.ids) ~= "table" then v.ids = {} end return v end end
    local function slots() local out = {}; for r = 1, MAX do if rad(r) then out[#out + 1] = r end end return out end
    -- every spell on any radial, once
    local function wanted()
        local want, n = {}, 0
        for r = 1, MAX do
            local v = rad(r)
            if v then for _, id in ipairs(v.ids) do if type(id) == "number" and not want[id] then want[id] = true; n = n + 1 end end end
        end
        return want, n
    end

    -- ---------------------------------------------------------------- the stable columns
    local colOf, spellAt, freedAt = {}, {}, {}      -- spell id -> col; col -> spell id; col -> when it was freed
    local function assign()
        local now = GetTime()
        local want = wanted()
        local changed = false
        for id, col in pairs(colOf) do
            if not want[id] then colOf[id] = nil; spellAt[col] = nil; freedAt[col] = now; changed = true end
        end
        for r = 1, MAX do
            local v = rad(r)
            if v then
                for _, id in ipairs(v.ids) do
                    if colOf[id] == nil then
                        for col = 0, CELLS - 1 do
                            if spellAt[col] == nil and (freedAt[col] == nil or now - freedAt[col] >= QUARANTINE) then
                                colOf[id], spellAt[col], freedAt[col] = col, id, nil
                                changed = true
                                break
                            end
                        end
                    end
                end
            end
        end
        return changed
    end

    -- ---------------------------------------------------------------- the secure cells
    local pad = WC.pad
    local secureOk = type(pad) == "table" and type(pad.secureRow) == "function"
    local frozen = {}               -- col -> spell id as the cells were last set (what a tap really casts)
    local function cellInit(btn, col)
        local id = spellAt[col]
        local pn = id and type(WC.spellsPetName) == "function" and WC.spellsPetName(id) or nil     -- q5: a pet's spell, by its name
        btn:SetAttribute("type", id and "spell" or nil)
        btn:SetAttribute("spell", pn or id)
        frozen[col] = id
    end
    local function onCell(col)
        -- a cast landed (after the game's own): said, for the app and for the proof, flushed AT ONCE (the player is waiting on it)
        WC.send(WC.encode({ type = "sradialuse", v = SRV, col = col, id = frozen[col], fight = inCombat() or nil }))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
    end
    local function cellsStale()
        for id, col in pairs(colOf) do if frozen[col] ~= id then return true end end
        for col, id in pairs(frozen) do if colOf[id] ~= col then return true end end
        return false
    end
    local padRow = nil              -- the row number the pad gave; nil = no row (the document says `nopad`)
    local function buildCells()
        if not secureOk or inCombat() then return false end
        local ok, row = pcall(pad.secureRow, ROW, CELLS, cellInit, function(col) onCell(col) end)
        padRow = (ok and type(row) == "number") and row or nil
        if not padRow then for col in pairs(frozen) do frozen[col] = nil end end
        return padRow ~= nil
    end

    -- ---------------------------------------------------------------- q10 THE CHOSEN ICON
    -- q10 THE CHOSEN ICON ON THE BUTTON (the user: "My spell radials show books instead of the picked spell icon on the action bars and
    -- tap to cast"; the coordinator's word: the icon CHOSEN for the radial in the Controller room): a radial's buttons (its command on
    -- Home's circle, the top bar, the tap-to-cast bar, the Controller room) wear its chosen icon (`ic`, the app's choice told by touch,
    -- kept in the character's own store: our saved table, nothing of the game's written) - with the spell of the radial that wears that
    -- icon (its cooldown, state and rank), none when no spell of the radial wears it; no chosen icon = its first spell; an empty radial
    -- with none = the command's own icon. Display only: no cell, binding or attribute follows it, and it is no secure row's key (the
    -- r17 lesson): the cells are still built from the spells alone (assign / cellsStale).
    local function iconOf(id)
        local ok, si = CALL(function() return C_Spell.GetSpellInfo(id) end)
        local i = ok and type(si) == "table" and TN(function() return si.iconID end) or nil
        return i or TN(function() return C_Spell.GetSpellTexture(id) end)
    end
    -- radial r's buttons -> spell id (nil = none: the icon alone), icon (nil = nothing to show: the command's own)
    local function shownOf(r)
        local v = rad(r)
        if not v then return nil end
        if type(v.ic) == "number" and v.ic > 0 then
            for _, id in ipairs(v.ids) do if type(id) == "number" and iconOf(id) == v.ic then return id, v.ic end end
            return nil, v.ic
        end
        local first = v.ids[1]
        if type(first) == "number" then return first, iconOf(first) end
    end

    -- ---------------------------------------------------------------- the document
    -- q4: the spell's name (the learned length's key: every rank shares it, as facecd's)
    local function nameOf(id) return TS(function() return C_Spell.GetSpellName(id) end) end
    -- -> cd { d, l } or nil; secret (the game keeps the value from us now); active (isActive, never secret)
    local function cdOf(id, now)
        local ok, cd = CALL(function() return C_Spell.GetSpellCooldown(id) end)
        if not ok or type(cd) ~= "table" then return nil end
        local sv, dv = S(function() return cd.startTime end), S(function() return cd.duration end)
        if sv == WC.SECRET or dv == WC.SECRET then return nil, true, S(function() return cd.isActive end) == true end
        local st, dur = type(sv) == "number" and sv or nil, type(dv) == "number" and dv or nil
        if st and dur and dur > 1.5 and st > 0 then                -- the global cooldown is not a cooldown worth a sweep
            local left = st + dur - now
            if left > 0 then
                -- q4: a plain read LEARNS the length (per character; the facecd way)
                local n, learn = nameOf(id), learnDb()
                if n and learn then learn["s" .. n] = math.floor(dur * 10 + 0.5) / 10 end
                return { d = math.floor(dur * 10 + 0.5) / 10, l = math.floor(left * 10 + 0.5) / 10 }
            end
        end
    end
    -- r17e (the loot-close taint hunt, 1.0.19-test11): the row is rebuilt ONLY when its spells / cells change; a row the pad has no place
    -- for is tried ONCE per change, not at every document (TapPad's buildSecure re-places EVERY secure row of every add-on as our code)
    local triedNoRow = false
    local function collect()
        -- the row is built at the first document too (an empty radial still says `pad`: Home's view tells a missing row apart)
        local changed = assign() or cellsStale()
        if changed then triedNoRow = false end
        if (changed or (padRow == nil and secureOk and not triedNoRow)) and not inCombat() then
            if padRow == nil then triedNoRow = true end
            buildCells()
        end
        local now = GetTime()
        local list, live, info = {}, {}, {}
        local function one(id)
            if info[id] == nil then
                local d = { id = id, cd = cdOf(id, now) }
                local col = colOf[id]
                if col ~= nil and frozen[col] == id then d.col = col end      -- no cell yet (chosen in a fight): none until it ends
                local ok, si = CALL(function() return C_Spell.GetSpellInfo(id) end)
                if ok and type(si) == "table" then
                    d.n = TS(function() return si.name end)
                    d.i = TN(function() return si.iconID end)
                end
                info[id] = d
            end
            return info[id]
        end
        for r = 1, MAX do
            local v = rad(r)
            if v then
                local items = {}
                for _, id in ipairs(v.ids) do
                    if type(id) == "number" then items[#items + 1] = one(id); live[id] = true end
                end
                list[#list + 1] = { u = r, items = items, ic = v.ic }                -- q10: the chosen icon the add-on holds
            end
        end
        local dead = {}
        for col = 0, CELLS - 1 do
            local id = frozen[col]
            if id and not live[id] then dead[#dead + 1] = col end
        end
        return { list = list, max = MAX, per = PER, row = ROW, cells = CELLS, pad = padRow ~= nil or nil, nopad = (padRow == nil) or nil,
                 dead = next(dead) and dead or nil, fight = inCombat() or nil }
    end
    local lastKey = nil
    local function emit(force, now)
        local doc = collect()
        local key = WC.encode(doc)
        if key == lastKey and not force then return false end
        lastKey = key
        local fbOut = { type = "sradial", v = SRV, r = doc }; WC.send(WC.encodeWith and WC.encodeWith(fbOut, { r = key }) or WC.encode(fbOut))   -- fb1: the key spliced in
        -- `now` (an opening, Radial r10): flushed at once, so the app has the list before any press
        if now and type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end
        -- q9 / q10: the buttons' pictures follow the list (an edit, a chosen icon): PadMap's views and the cast bar, each sent only when it changed
        if type(WC.padMap) == "table" and type(WC.padMap.emit) == "function" then pcall(WC.padMap.emit, false) end
        if type(WC.castBar) == "table" and type(WC.castBar.send) == "function" then pcall(WC.castBar.send, false) end
        return true
    end
    local queued = false
    local function soon(force)
        if queued then return end
        queued = true
        C_Timer.After(0.3, function() queued = false; pcall(emit, force) end)
    end
    -- a radial made or deleted: the padmap's commands list follows (each radial's own command shows only while it exists)
    local function commandsChanged()
        if type(WC.padMap) == "table" and type(WC.padMap.emit) == "function" then pcall(WC.padMap.emit, true) end
    end

    -- ---------------------------------------------------------------- the Controller room's tab (PadTabCtl)
    -- each change is out of combat only (the cells must follow it); `why` answers a refusal: "combat", "radial", "place", "spell",
    -- "full" (a 41st different spell), "max" (a 7th radial)
    WC.spellRadial = {
        version = 2,
        max = MAX, per = PER,
        has = function(r) return rad(r) ~= nil end,
        slots = slots,
        count = function(r) local v = rad(r); return v and #v.ids or 0 end,
        ids = function(r) local v = rad(r); local out = {}; if v then for i, id in ipairs(v.ids) do out[i] = id end end return out end,
        get = function(r, i) local v = rad(r); return v and v.ids[i] or nil end,
        -- a spell onto place i of radial r: i = count + 1 adds it at the end; the same spell elsewhere on THIS radial moves here
        put = function(r, i, id)
            if inCombat() then return false, "combat" end
            local v = rad(r)
            if not v then return false, "radial" end
            if type(id) ~= "number" or id <= 0 then return false, "spell" end
            if type(i) ~= "number" or i < 1 or i > #v.ids + 1 or i > PER or i ~= math.floor(i) then return false, "place" end
            local want, n = wanted()
            if not want[id] and n >= CELLS then return false, "full" end
            local at = nil
            for p, x in ipairs(v.ids) do if x == id then at = p end end
            if at == i then return true end
            if at then
                -- already on this radial: the two places swap (one place per spell, no gap left)
                if i <= #v.ids then v.ids[at], v.ids[i] = v.ids[i], v.ids[at] end
            elseif i == #v.ids + 1 then v.ids[i] = id
            else v.ids[i] = id end
            soon(true)
            return true
        end,
        -- take place i off radial r: the ones after it close up (no empty slots)
        clear = function(r, i)
            if inCombat() then return false, "combat" end
            local v = rad(r)
            if not v then return false, "radial" end
            if type(i) ~= "number" or not v.ids[i] then return false, "place" end
            table.remove(v.ids, i)
            soon(true)
            return true
        end,
        -- Move: place `from` to `to` on radial r; a taken `to` SWAPS
        move = function(r, from, to)
            if inCombat() then return false, "combat" end
            local v = rad(r)
            if not v then return false, "radial" end
            if not (v.ids[from] and v.ids[to]) or from == to then return false, "place" end
            v.ids[from], v.ids[to] = v.ids[to], v.ids[from]
            soon(true)
            return true
        end,
        -- a new, empty radial in the first free slot: its slot, or nil + why
        new = function()
            if inCombat() then return nil, "combat" end
            local st = store()
            for r = 1, MAX do
                if type(st[r]) ~= "table" then
                    st[r] = { ids = {} }
                    soon(true); commandsChanged()
                    return r
                end
            end
            return nil, "max"
        end,
        -- delete radial r: its spells and its slot; its own command comes off every button (PadMap)
        drop = function(r)
            if inCombat() then return false, "combat" end
            if not rad(r) then return false, "radial" end
            store()[r] = nil
            if type(WC.padMapDropCommand) == "function" then pcall(WC.padMapDropCommand, r == 1 and "DSSRADIAL" or ("DSSRADIAL" .. r)) end
            soon(true); commandsChanged()
            return true
        end,
        emit = function(now) return emit(true, now) end,
        -- q10: the spell radial r's buttons wear -> spell id (nil: the chosen icon is none of its spells), icon (nil: nothing to show)
        shown = function(r) return shownOf(r) end,
        -- q10: the app's chosen icon for radial r (a file id; 0 = none chosen): kept per character, display only, any time (nothing secure)
        setIcon = function(r, fid)
            local v = rad(r)
            if not v then return false, "radial" end
            if type(fid) ~= "number" or fid < 0 or fid ~= math.floor(fid) then return false, "icon" end
            local want = fid > 0 and fid or nil
            if v.ic ~= want then v.ic = want; soon(true) end
            return true
        end,
    }

    -- ---------------------------------------------------------------- one cooldown per cast (q1b)
    -- q1b NO COOLDOWN SWEEP (the user's pick 2026-11-13, after the 1.0.19 bisect: q2's re-send at every SPELL_UPDATE_COOLDOWN was the
    -- line behind the loot window's ADDON_ACTION_FORBIDDEN SetPreferredGamepadInteractTarget): the list is sent on EVENTS only (login,
    -- an edit, a spell learned, a fight's start / end). A cooldown is sent ONCE per cast of a spell on the radial: the player's
    -- UNIT_SPELLCAST_SUCCEEDED, a moment later, ONE read of that spell's cooldown -> { type = "sradialcd", id, cd = { d, l } }; the app
    -- counts it down by itself. A value the game keeps secret (a fight) is never used: no `cd`, the app shows no countdown.
    -- q4 LEARNED LENGTHS (the user's pick 2026-11-13, facecd's way): a secret read after a cast starts the length learned from the
    -- spell's last plain read (cd.e = true, estimated, counted from the cast); never learned: `act` = true when the never-secret isActive
    -- says one runs, read once more past the global cooldown (GCD_S) so the GCD alone never dims a spell (the app dims it, no number)
    local GCD_S = 1.6
    local cdQ = {}                  -- spell id -> when it was cast: casts waiting for their one read
    local cdQueued = false
    local actQ = {}                 -- spell id -> when it was cast: secret, never learned, waiting for the read past the GCD
    local function actSend()
        local now = GetTime()
        for id, at in pairs(actQ) do
            if now - at >= GCD_S - 0.05 then
                actQ[id] = nil
                local cd, secret, active = cdOf(id, now)
                WC.send(WC.encode({ type = "sradialcd", v = SRV, id = id, cd = cd, act = (not cd and secret and active) or nil, fight = inCombat() or nil }))
            end
        end
        WC.push()
    end
    local function cdSend()
        cdQueued = false
        local now = GetTime()
        for id, at in pairs(cdQ) do
            cdQ[id] = nil
            local cd, secret = cdOf(id, now)
            if not cd and secret then
                local n, learn = nameOf(id), learnDb()
                local d = n and learn and learn["s" .. n]
                if type(d) == "number" and d > 1.5 then
                    local left = d - (now - (type(at) == "number" and at or now))
                    if left > 0 then cd = { d = d, l = math.floor(left * 10 + 0.5) / 10, e = true } end
                else
                    actQ[id] = type(at) == "number" and at or now            -- never learned: the dim's read comes past the GCD
                    C_Timer.After(GCD_S, function() pcall(actSend) end)
                end
            end
            if cd or not actQ[id] then
                WC.send(WC.encode({ type = "sradialcd", v = SRV, id = id, cd = cd, fight = inCombat() or nil }))
            end
        end
        WC.push()
    end
    local function onCast(id)
        if type(id) ~= "number" or not (WC.isPlain == nil or WC.isPlain(id)) then return end
        if not wanted()[id] then return end
        cdQ[id] = GetTime()
        if cdQueued then return end
        cdQueued = true
        C_Timer.After(0.2, function() pcall(cdSend) end)
    end
    WC.spellRadialCdQueued = function() local n = 0; for _ in pairs(cdQ) do n = n + 1 end return n end     -- for the tests

    -- ---------------------------------------------------------------- events
    local f = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "SPELLS_CHANGED" }) do
        pcall(function() f:RegisterEvent(e) end)
    end
    pcall(function() f:RegisterUnitEvent("UNIT_SPELLCAST_SUCCEEDED", "player") end)
    f:SetScript("OnEvent", function(_, e, unit, _, spellID)
        if e == "UNIT_SPELLCAST_SUCCEEDED" then
            if unit == "player" then pcall(onCast, spellID) end
            return
        end
        soon(e ~= "PLAYER_REGEN_DISABLED")
    end)
    -- the document on login and on a manual snapshot (the app asks after a start)
    if type(WC.snapshot) == "function" then
        hooksecurefunc(WC, "snapshot", function(reason) if reason == "login" or reason == "manual" then pcall(emit, true) end end)
    end
end
spellRadial()
-- ==================================================================== end of the spell radials =====

-- ==================================================================== THE PAUSE ROW (r11) =====
-- Home's RADIAL PAUSE MENU (the user's sign-off 2026-10-08; wow-companion-pulse/RADIAL_PAUSE_MENU.md): Start on plain Home opens OUR rebuild of
-- the game's GamepadRadial (PadMap m37 routes the key). Its one-shot actions ride ONE plain pad row "pause" (the pad owner's count: 46 of 54),
-- fixed columns, fired on the press, fine in fights, each answered at once with { type = "pauseack", col, cmd, ok, why | restricted }:
--    0 sit    the game's ToggleSit (the radial's own D-pad Down). If this client blocks it from add-on code (ADDON_ACTION_BLOCKED), the
--             game's Sit / Stand emotes from then on (remembered), the companion keeping its own sitting flag (moving stands you up)
--    1 pvp    C_PvP.TogglePVP (the radial's PvP slice); the app confirms first
--    2-9      the radial's Emotes page, C_ChatInfo.PerformEmote with the game's own tokens (Dance, Point, Wave, Kneel, Train, Chicken,
--             Angry, Cheer); `restricted` when the game refused it (the call answers false, or throws)
--   11 wininfo  (pr4, r31) the game windows' `gwin` document, fresh: the Minimap Settings slice's box read (no pauseack)
--   10 menu   Start's NEXT press opens the game's own Game Menu (PadMap m37 menuArm: the TOGGLEGAMEMENU binding, the secure way); out of
--             combat only (a binding change)
-- Its own function: its own locals. Nothing of Blizzard's UI Lua is called (the two game functions above are the radial's own actions).
local function pauseRow()
    local WC = _G.WowCompanion
    if type(WC) ~= "table" or type(WC.send) ~= "function" or type(WC.encode) ~= "function" then return end
    local pad = WC.pad
    if type(pad) ~= "table" or type(pad.op) ~= "function" then return end
    local PRV = "pr6"   -- pr6: columns 16-19 then 28-39 = the Dungeon Journal tab's item tooltips for dungeon k (two taps: the bank 16 + (k-1) / 12, then 28 + (k-1) % 12; Quests q84 WC.djt.tips(k)); pr5: columns 12-15 = the DungeonJournal window (djPad: 12 open, 13 close, 14 LB, 15 LT, the app's reader's bumper / trigger); pr4: column 11 "wininfo" = the game windows' `gwin` document, fresh (r31; its own answer, never a pauseack); pr3: columns 20-27 = PadMap m175 RESET TO DEFAULTS (WC.dsfReset answers itself: {type = "dsfreset"})
    local EMOTES = { [2] = "Dance", [3] = "Point", [4] = "Wave", [5] = "Kneel", [6] = "Train", [7] = "Chicken", [8] = "Angry", [9] = "Cheer" }
    local CMDS = { [0] = "sit", [1] = "pvp", [10] = "menu", [11] = "wininfo", [12] = "djopen", [13] = "djclose", [14] = "djlb", [15] = "djlt" }
    for c = 16, 19 do CMDS[c] = "djtipbank" end
    for c = 28, 39 do CMDS[c] = "djtip" end
    for c, t in pairs(EMOTES) do CMDS[c] = "emote_" .. t:lower() end
    local function inCombat() local ok, v = pcall(function() return InCombatLockdown() end); return ok and v == true end
    local function db()
        if type(_G.WowCompanionSpellsDB) ~= "table" then _G.WowCompanionSpellsDB = {} end
        return _G.WowCompanionSpellsDB
    end
    local function ack(col, t)
        t.type, t.v, t.col, t.cmd = "pauseack", PRV, col, CMDS[col]
        WC.send(WC.encode(t))
        if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end      -- the player is waiting on it
    end
    -- the game says what it blocked (an add-on's call of a protected function): seen during our own call, or right after it
    local blocked, sitting = nil, false
    local djBank, djBankAt = nil, nil      -- pr6: the Dungeon Journal tab's tooltip ask, its first tap
    local watch = CreateFrame("Frame")
    for _, e in ipairs({ "ADDON_ACTION_BLOCKED", "ADDON_ACTION_FORBIDDEN", "PLAYER_STARTED_MOVING" }) do pcall(function() watch:RegisterEvent(e) end) end
    watch:SetScript("OnEvent", function(_, e, _, fn)
        if e == "PLAYER_STARTED_MOVING" then sitting = false return end
        blocked = tostring(fn or "?")
    end)
    local function emote(token)
        local ok, res = pcall(function() return C_ChatInfo.PerformEmote(token) end)
        return ok and res ~= false
    end
    local function sitEmote()
        local token = sitting and "Stand" or "Sit"
        local ok = emote(token)
        if ok then sitting = not sitting end
        return ok, token
    end
    -- a game function from add-on code: answered a beat later (a block may be reported after the call returns)
    local function guarded(col, fn, onBlocked)
        blocked = nil
        local ok = pcall(fn)
        C_Timer.After(0.1, function()
            if blocked then
                if onBlocked then onBlocked() else ack(col, { ok = false, why = "blocked" }) end
            else
                ack(col, ok and { ok = true } or { ok = false, why = "error" })
            end
            blocked = nil
        end)
    end
    local function act(col)
        if col == 0 then
            -- pr2 (the user, streaming 2026-11-10: "I got a lua error when logging out" = ADDON_ACTION_FORBIDDEN ToggleSit() from this
            -- cell): this client forbids ToggleSit from add-on code, and a fresh saved file (a new PC, a new character) tried it once
            -- before falling back. The game's Sit / Stand emotes always; ToggleSit is never called
            local ok, token = sitEmote()
            ack(col, { ok = ok, via = token, restricted = (not ok) or nil })
        elseif col == 1 then
            guarded(col, function() C_PvP.TogglePVP() end)
        elseif EMOTES[col] then
            local ok = emote(EMOTES[col])
            ack(col, { ok = ok, restricted = (not ok) or nil })
        elseif col == 11 then
            -- pr4 (r31): the pause wheel's Minimap Settings asks where the game's tracking button is now (its own answer: the doc)
            if type(WC.gameWin) == "table" and type(WC.gameWin.doc) == "function" then pcall(WC.gameWin.doc, "info")
            else ack(col, { ok = false, why = "no windows" }) end
        elseif col >= 12 and col <= 15 then
            -- pr5 (r34): the DungeonJournal add-on's window (djPad); its own answer (the `gwin` document), never a pauseack
            if type(WC.djPad) == "table" and type(WC.djPad.cell) == "function" then pcall(WC.djPad.cell, col)
            else ack(col, { ok = false, why = "no journal" }) end
        elseif col >= 16 and col <= 19 then
            -- pr6: the Dungeon Journal tab's tooltips, the first of two taps (the bank of twelve dungeons); answers nothing
            djBank, djBankAt = col - 16, GetTime()
        elseif col >= 28 and col <= 39 then
            -- pr6: the second tap: dungeon k's item tooltips (Quests q84); a lone tap (no bank within a second) does nothing
            local b = (djBank and GetTime() - (djBankAt or 0) <= 1.5) and djBank or nil
            djBank = nil
            if b and type(WC.djt) == "table" and type(WC.djt.tips) == "function" then pcall(WC.djt.tips, b * 12 + (col - 28) + 1) end
        elseif col >= 20 and col <= 27 then
            -- pr3: Settings > General > Reset (PadMap m175); its own answer, never a pauseack
            if type(WC.dsfReset) == "function" then WC.dsfReset(col) else ack(col, { ok = false, why = "no reset" }) end
        elseif col == 10 then
            if inCombat() then ack(col, { ok = false, why = "combat" }) return end
            local pm = WC.padMap
            if type(pm) ~= "table" or type(pm.menuArm) ~= "function" then ack(col, { ok = false, why = "no router" }) return end
            local okc, ok, why = pcall(pm.menuArm)
            ack(col, { ok = okc and ok == true, why = (not okc and "error") or (ok ~= true and why) or nil })
        else
            ack(col, { ok = false, why = "unknown column" })
        end
    end
    pcall(pad.op, "pause", "pause", function(_, col) if type(col) == "number" then act(col) end end)
    WC.pauseRow = { version = PRV, act = act, cmds = CMDS }
end
pauseRow()
-- ==================================================================== end of the pause row =====

-- ==================================================================== THE GAME MENU ROW (r12) =====
-- Home's bottom-screen GAME MENU (the user's pick 2026-10-09; the routes in wow-companion-pulse/GAME_MENU_ROUTES.md, read from this client's
-- own source): ONE SECURE pad row "gamemenu" (the pad owner's pad6b mix), 6 fixed cells, their attributes set out of combat (static):
--   0 gm_logout    type macro "/logout"    } the game's own SECURE slash commands, run by the hardware tap (Logout() / Quit()).
--   1 gm_quit      type macro "/quit"      } NEVER ForceQuit: the QUIT popup's own "Quit Now" stays the player's
--   2 gm_macro     type macro "/macro"     } the game's slash handlers in the secure macro context (the Macro frame; Edit Mode,
--   3 gm_editmode  type macro "/editmode"  } which says the game's own error line when it cannot open)
--   4 gm_info      no action (on the press): the "gamemenu" document
--   5 gm_cancel    no action (on the press): CancelLogout() (a plain API; it cancels both countdowns)
-- Every tap is answered at once: { type = "gmack", v, col, cmd, ok, why }.
-- THE DOCUMENT { type = "gamemenu", v = "gm1", why, mode (C_GameRules.GetActiveGameMode), kiosk, cells = { name -> col },
--   items = the buttons the GAME would show, in its order (GameMenuFrameMixin:InitButtons), each { key, t = the game's own label,
--   on = false when the game would grey it, col = its cell (Log Out, Exit, Macros, Edit Mode) },
--   binds = the client's binding commands that could open Options / AddOns / Support / Shop / Rewards / What's New / Ratings / the menu
--   (read once, GetNumBindings / GetBinding; none expected: those open through Escape, the game's own menu),
--   count = "logout" | "quit" and left = whole seconds while the CAMP / QUIT popup shows (once a second), and once more when it ends
--   (ended = "cancelled" | "gone") }.
-- Only plain reads and the game's own read-only helpers (StaticPopup_Visible runs through securecallfunction); no Blizzard UI is opened
-- or closed from here.
local function gameMenuRow()
    local WC = _G.WowCompanion
    if type(WC) ~= "table" or type(WC.send) ~= "function" or type(WC.S) ~= "function" then return end
    local pad = WC.pad
    if type(pad) ~= "table" or type(pad.secureRow) ~= "function" then return end
    local S, SN = WC.S, WC.SN
    local GMV = "gm3"
    -- gm3 (the user on 1.0.9-test18: "The options and addons button in the game menu don't actually open the options or the addons
    -- menus", "Same with the support"; the user's pick A): those three have no slash command, only the GAME's own menu buttons (a pool
    -- GameMenuFrame:InitButtons fills when IT opens, Blizzard_GameMenu GameMenuFrame.lua). So the APP clicks the game's own buttons, as a
    -- finger would: every document carries `micro`, the game's Menu micro button's box in game px (top-left, the pad's px) while it
    -- shows; the app taps it (a real click: MainMenuMicroButton's OnClick wants the mouse over it) and the game opens its menu; its
    -- OnShow (a post-hook: nothing of ours runs inside it) sends a "shown" document with `targets` = the boxes of its Options / AddOns /
    -- Support buttons, and the app taps the one it wants. Nothing here opens, closes or clicks a game window; only reads.
    -- gm2 (the map session, test15's safe close: the Exit cell answered but no QUIT countdown came): after a Log Out / Exit tap the row
    -- reports what the GAME did with it: its own refusal line (UI_ERROR_MESSAGE within EXIT_ERR_S: in combat, falling, ...) as a
    -- "gamemenu" doc why "refused" with err = the game's words, and its quitting / camping event as why "event" with ev = the event
    local EXIT_ERR_S = 5
    local exitAt = -100
    local CELLS = { [0] = { "gm_logout", "/logout" }, [1] = { "gm_quit", "/quit" }, [2] = { "gm_macro", "/macro" },
                    [3] = { "gm_editmode", "/editmode" }, [4] = { "gm_info" }, [5] = { "gm_cancel" } }
    local COL = {}
    for c, x in pairs(CELLS) do COL[x[1]] = c end
    local function TB(fn) return S(fn) == true end
    local function word(g)
        local v = _G[g]
        if type(v) == "string" and (type(WC.isPlain) ~= "function" or WC.isPlain(v)) then return v end
        return g
    end
    local function flush() if type(WC.flush) == "function" then pcall(WC.flush) else WC.push() end end
    -- gm3: a shown frame's box in game px (the pad's: physical px, top-left origin), or nil (hidden, see-through, unreadable)
    local function rectOf(fr)
        if type(fr) ~= "table" then return nil end
        local ok, r = pcall(function()
            if not fr:IsVisible() or fr:GetEffectiveAlpha() < 0.05 then return nil end
            local pw, ph = GetPhysicalScreenSize()
            local uw, uh = UIParent:GetWidth(), UIParent:GetHeight()
            local l, t, w, h = fr:GetLeft(), fr:GetTop(), fr:GetWidth(), fr:GetHeight()
            if not (pw and ph and uw and uh and l and t and w and h) or uw <= 0 or uh <= 0 or w <= 0 or h <= 0 then return nil end
            local es = fr:GetEffectiveScale() / UIParent:GetEffectiveScale()
            local sx, sy = pw / uw, ph / uh
            local function r1(v) return math.floor(v * 10 + 0.5) / 10 end
            return { x = r1(l * es * sx), y = r1((uh - t * es) * sy), w = r1(w * es * sx), h = r1(h * es * sy) }
        end)
        return ok and r or nil
    end
    -- gm3: the game's own menu buttons the app clicks, by their own words (GAMEMENU_OPTIONS / ADDONS / GAMEMENU_SUPPORT)
    local OPEN_KEYS = { options = "GAMEMENU_OPTIONS", addons = "ADDONS", support = "GAMEMENU_SUPPORT" }
    local function targets()
        local out = {}
        local ok, kids = pcall(function() return { GameMenuFrame:GetChildren() } end)
        if not ok or type(kids) ~= "table" then return out end
        for _, b in ipairs(kids) do
            local okT, txt = pcall(function() return b:GetText() end)
            local okE, en = pcall(function() return b:IsEnabled() end)
            if okT and type(txt) == "string" then
                for key, g in pairs(OPEN_KEYS) do
                    if txt == _G[g] and okE and en then out[key] = rectOf(b) end
                end
            end
        end
        return out
    end
    local function popup(which)
        local ok, name, dialog = pcall(function() return StaticPopup_Visible(which) end)
        if ok and name then return type(dialog) == "table" and dialog or true end
    end
    local function items()
        local kiosk = TB(function() return Kiosk.IsEnabled() end)
        local out = {}
        local function add(key, label, on, col) out[#out + 1] = { key = key, t = word(label), on = on and true or false, col = col } end
        if TB(function() return C_ExternalEventURL.HasURL() end) then add("external", "GAMEMENU_EXTERNALEVENT", true) end
        add("options", "GAMEMENU_OPTIONS", true)
        if TB(function() return C_StorePublic.IsEnabled() end) or TB(function() return C_CatalogShop.IsShop2Enabled() end) then
            add("shop", "BLIZZARD_STORE", not kiosk)
        end
        local store = S(function() return GameRulesUtil.GetActiveAccountStore() end)
        if store ~= nil and store ~= false and store ~= WC.ABSENT and store ~= WC.THREW then add("rewards", "GAME_MENU_SHOW_REWARDS", true) end
        if TB(function() return GameRulesUtil.ShouldShowAddOns() end) then
            add("addons", "ADDONS", not (kiosk or TB(function() return C_AddOns.GetScriptsDisallowedForBeta() end)))
        end
        if TB(function() return GameRulesUtil.ShouldShowSplashScreen() end) then add("whatsnew", "GAMEMENU_NEW_BUTTON", not kiosk) end
        if TB(function() return EditModeManagerFrame:CanEnterEditMode() end) then add("editmode", "HUD_EDIT_MODE_MENU", true, COL.gm_editmode) end
        if TB(function() return GameMenuFrame:GetRatingsButtonShown() end) then add("ratings", "RATINGS_MENU", true) end
        add("support", "GAMEMENU_SUPPORT", not kiosk)
        if not TB(function() return C_GameRules.IsGameRuleActive(Enum.GameRule.MacrosDisabled) end) then
            add("macros", "MACROS", not kiosk, COL.gm_macro)
        end
        local exitOff = kiosk or popup("CAMP") ~= nil or popup("PLUNDERSTORM_LEAVE") ~= nil or popup("QUIT") ~= nil
        add("logout", "LOG_OUT", not exitOff, COL.gm_logout)
        add("quit", "EXIT_GAME", not exitOff, COL.gm_quit)
        add("return", "RETURN_TO_GAME", true)
        return out, kiosk
    end
    -- the binding commands that could open one of the menu's other windows (read once)
    local binds = nil
    local BIND_HINTS = { "GAMEMENU", "OPTION", "SETTING", "ADDON", "HELP", "SUPPORT", "STORE", "SHOP", "REWARD", "SPLASH", "WHATSNEW",
                         "RATING", "MACRO" }
    local function bindList()
        if binds then return binds end
        local n = SN(function() return GetNumBindings() end) or 0
        if n <= 0 then return {} end                                    -- not readable yet (before login): asked again next time
        binds = {}
        for i = 1, n do
            local cmd = S(function() return (GetBinding(i)) end)
            if type(cmd) == "string" and (type(WC.isPlain) ~= "function" or WC.isPlain(cmd)) then
                for _, h in ipairs(BIND_HINTS) do
                    if cmd:find(h, 1, true) then binds[#binds + 1] = cmd; break end
                end
            end
        end
        return binds
    end
    local function doc(why, extra)
        local list, kiosk = items()
        local d = { type = "gamemenu", v = GMV, why = why, mode = SN(function() return C_GameRules.GetActiveGameMode() end),
                    kiosk = kiosk or nil, items = list, cells = COL, binds = bindList(), micro = rectOf(_G.MainMenuMicroButton),
                    fight = (S(function() return InCombatLockdown() end) == true) or nil }
        for k, v in pairs(extra or {}) do d[k] = v end
        WC.send(WC.encode(d))
        flush()
    end
    -- THE COUNTDOWN
    local counting, ticker, endedHow = nil, nil, nil
    local function countNow()
        local d = popup("CAMP")
        if d then return "logout", d end
        d = popup("QUIT")
        if d then return "quit", d end
    end
    local function tick()
        local c, d = countNow()
        if c then
            counting = c
            local left = type(d) == "table" and SN(function() return d.timeleft end) or nil
            doc("count", { count = c, left = left and math.ceil(left) or nil })
        else
            if counting then
                local was = counting
                counting = nil
                doc("count", { ended = endedHow or "gone", was = was })
            end
            endedHow = nil
            if ticker and type(ticker.Cancel) == "function" then ticker:Cancel() end
            ticker = nil
        end
    end
    local function watch()
        if not ticker and type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then
            ticker = C_Timer.NewTicker(1, function() pcall(tick) end)
        end
        pcall(tick)
    end
    local function ack(col, t)
        t.type, t.v, t.col, t.cmd = "gmack", GMV, col, CELLS[col] and CELLS[col][1]
        WC.send(WC.encode(t))
        flush()
    end
    local function onCell(col)
        if col == COL.gm_info then
            ack(col, { ok = true })
            doc("info")
        elseif col == COL.gm_cancel then
            local ok = pcall(function() CancelLogout() end)
            endedHow = "cancelled"
            ack(col, { ok = ok, why = (not ok) and "error" or nil })
            C_Timer.After(0.2, function() pcall(tick) end)
        elseif CELLS[col] then
            -- a secure cell: the game ran its own slash command on this tap (Logout / Quit: its countdown popup follows)
            ack(col, { ok = true })
            if col == COL.gm_logout or col == COL.gm_quit then exitAt = GetTime(); C_Timer.After(0.3, watch) end
        end
    end
    local function cellInit(btn, col)
        -- r16: the row's cells past the Game Menu's six are Smart buffs' (PadMap m62; the pad is full: 54 of 54)
        if col >= 6 then
            if type(WC.smartyCellInit) == "function" then pcall(WC.smartyCellInit, btn, col)
            else btn:SetAttribute("type", nil) end
            return
        end
        local c = CELLS[col]
        btn:SetAttribute("type", (c and c[2]) and "macro" or nil)
        btn:SetAttribute("macrotext", c and c[2] or nil)
    end
    local function onAny(col)
        if col >= 6 then if type(WC.smartyCell) == "function" then pcall(WC.smartyCell, col) end return end
        pcall(onCell, col)
    end
    -- the Game Menu's cells 0-5 exactly as before; Smart buffs rebuilds the row (out of combat) when its cast cells change
    WC.gameMenuRowBuild = function()
        local ok, row = pcall(pad.secureRow, "gamemenu", 40, cellInit, onAny, { onPress = true })
        return ok and row or nil
    end
    WC.gameMenuRowBuild()
    local f = CreateFrame("Frame")
    for _, e in ipairs({ "PLAYER_CAMPING", "PLAYER_QUITING", "LOGOUT_CANCEL", "PLAYER_ENTERING_WORLD", "UI_ERROR_MESSAGE" }) do
        pcall(function() f:RegisterEvent(e) end)
    end
    f:SetScript("OnEvent", function(_, e, a1, a2)
        if e == "UI_ERROR_MESSAGE" then
            -- only right after our own Log Out / Exit tap, and only a plain line of the game's
            if GetTime() - exitAt <= EXIT_ERR_S then
                local msg = (type(a2) == "string" and a2) or (type(a1) == "string" and a1) or nil
                if msg and (type(WC.isPlain) ~= "function" or WC.isPlain(msg)) then pcall(doc, "refused", { err = msg }) end
            end
            return
        end
        if (e == "PLAYER_QUITING" or e == "PLAYER_CAMPING") then pcall(doc, "event", { ev = e }) end
        if e == "LOGOUT_CANCEL" then endedHow = "cancelled"; pcall(tick)
        elseif e == "PLAYER_ENTERING_WORLD" then C_Timer.After(2, function() pcall(doc, "login") end)
        else watch() end
    end)
    -- gm3: the game's menu opened (by the app's tap on its Menu button, or by the player): where its buttons are, once laid out
    local hookedShow = false
    local function hookShow()
        if hookedShow or type(GameMenuFrame) ~= "table" or type(GameMenuFrame.HookScript) ~= "function" then return end
        hookedShow = pcall(function()
            GameMenuFrame:HookScript("OnShow", function()
                C_Timer.After(0.05, function() pcall(doc, "shown", { targets = targets() }) end)
            end)
        end)
    end
    pcall(hookShow)
    if not hookedShow and type(C_Timer) == "table" then C_Timer.After(2, function() pcall(hookShow) end) end
    WC.gameMenu = { version = GMV, doc = function(why) return doc(why or "manual") end, tick = function() return tick() end, cells = COL }
end
gameMenuRow()
-- ==================================================================== end of the game menu row =====

-- ==================================================================== THE DUNGEON JOURNAL'S WINDOW BY THE PAD (r34) =====
-- The user, 2026-12-08: "What about dungeon journal?" (the third-party add-on DungeonJournal, folder ForeverDungeonJournal, /dj), their pick
-- "Make its own window pad-friendly": its window stays on the top screen, the pause wheel opens it, the controller drives it. A SOFT
-- dependency like Polestar / Questie: with that add-on absent nothing is made, hooked or sent (the `gwin` document has no `dj` part, the
-- app hides the slice). Nothing of it is copied here: only its global names are referenced - ForeverDungeonJournalFrame (its window),
-- ForeverDungeonJournal_Toggle (the function its own key binding and /dj run) and, while its window shows, the controller entry its own
-- namespace offers (ForeverDungeonJournal_NS.GamePadPress: its cursor over its tabs, lists, loot and quests, A / B / Y / LB / RB / LT /
-- RT, its own hint line under the window). What this adds:
--   * OPEN / CLOSE: the pause row's column 12 (open, only while it is closed) and 13 (close, only while it shows), each one call of its
--     own toggle - an insecure window, no protected action, one press = one call. Not in a fight (the app greys the slice then).
--   * THE CONTROLLER: while the window shows (out of a fight) the shared capture holds for guest "dj" (Interact's WC.capture, the way
--     every room and game window takes the pad: our grab frame hears the buttons first, the game gets none of them) and every press goes
--     to the journal's own controller entry. LB and LT are the game's emulated Ctrl / Shift here (no frame ever hears them), so the app's
--     reader sends them: column 14 = LB, 15 = LT, acted on only while "dj" holds. The capture lets go at a fight's start (noFight) and
--     takes again after it while the window still shows; the window's hide lets go.
--   * THE RIGHT STICK scrolls its long lists: an invisible frame of ours with stick input (Interact i190's stick catch, the same shape):
--     the RIGHT stick answered handled (the camera holds) and stepped as LT / RT presses (up / down, one now, then every STICK_EVERY s
--     while pushed), the LEFT passed on (the character still walks). EnableGamePadStick once, out of a fight; Show / Hide after.
-- No CVar, no binding, no macro, nothing saved; nothing of the journal's is changed (post-hooks on its window's show / hide only).
local function djPad()
    local WC = _G.WowCompanion
    if type(WC) ~= "table" or type(WC.send) ~= "function" or type(WC.encode) ~= "function" then return end
    local DJ = { ID = "dj", OPEN = 12, CLOSE = 13, LB = 14, LT = 15, STICK_EVERY = 0.15, held = false, hooked = false,
                 stickF = nil, stickOn = false, stickDir = 0 }
    DJ.EXTRA = { "PADLSHOULDER", "PADRSHOULDER", "PADLTRIGGER", "PADRTRIGGER" }
    local function inCombat() local ok, v = pcall(function() return InCombatLockdown() end); return ok and v == true end
    function DJ.frame()
        local f = rawget(_G, "ForeverDungeonJournalFrame")
        if type(f) == "table" and type(f.IsShown) == "function" then return f end
    end
    function DJ.toggleFn()
        local t = rawget(_G, "ForeverDungeonJournal_Toggle")
        if type(t) == "function" then return t end
    end
    function DJ.present() return DJ.frame() ~= nil and DJ.toggleFn() ~= nil end
    function DJ.shown()
        local f = DJ.frame()
        if not f then return false end
        local ok, v = pcall(f.IsShown, f)
        return ok and v == true
    end
    -- the journal's own controller entry (nil: a journal without one: B still closes it)
    function DJ.entry()
        local ns = rawget(_G, "ForeverDungeonJournal_NS")
        if type(ns) == "table" then
            local ok, fn = pcall(function() return ns.GamePadPress end)
            if ok and type(fn) == "function" then return fn end
        end
    end
    function DJ.holds()
        local cap = WC.capture
        if type(cap) ~= "table" or type(cap.state) ~= "function" then return false end
        local ok, st = pcall(cap.state)
        return ok and type(st) == "table" and st.holder == DJ.ID
    end
    -- the `gwin` document's part (GW.doc): only while the journal is there
    function DJ.into(d)
        if not DJ.present() then return end
        d.dj = { open = DJ.OPEN, close = DJ.CLOSE, shown = DJ.shown() or nil, held = DJ.holds() or nil,
                 pad = DJ.entry() ~= nil or nil }
    end
    function DJ.doc(why)
        if type(WC.gameWin) == "table" and type(WC.gameWin.doc) == "function" then pcall(WC.gameWin.doc, why) end
    end

    -- the right stick (see the header): stepped as the journal's own scroll presses
    function DJ.stickStep(d)
        if not (DJ.held and DJ.shown()) then return end
        local fn = DJ.entry()
        if fn then pcall(fn, d < 0 and "PADLTRIGGER" or "PADRTRIGGER") end
    end
    function DJ.onStick(_, stick, _, y)
        if type(stick) ~= "string" or not (stick:find("Right") or stick:find("Camera") or stick:find("Look")) then return true end
        local d = (type(y) == "number" and y > 0.5) and -1 or ((type(y) == "number" and y < -0.5) and 1 or 0)
        if d == DJ.stickDir then return false end
        DJ.stickDir = d
        if d == 0 then return false end
        DJ.stickStep(d)
        local function again()
            if DJ.stickDir ~= d or not DJ.held then return end
            DJ.stickStep(d)
            pcall(C_Timer.After, DJ.STICK_EVERY, again)
        end
        pcall(C_Timer.After, DJ.STICK_EVERY * 2, again)
        return false
    end
    function DJ.stick(on)
        if on and not DJ.stickF then
            local ok, f = pcall(CreateFrame, "Frame", "WowCompanionDjStick", UIParent)
            if not (ok and type(f) == "table") then return end
            DJ.stickF = f
            pcall(f.Hide, f)
            pcall(f.EnableMouse, f, false)
            pcall(f.SetScript, f, "OnGamePadStick", DJ.onStick)
        end
        local f = DJ.stickF
        if not f then return end
        if on and not DJ.stickOn and not inCombat() then
            local ok = pcall(f.EnableGamePadStick, f, true)
            DJ.stickOn = ok and true or false
        end
        DJ.stickDir = 0
        if on and DJ.stickOn then pcall(f.Show, f) else pcall(f.Hide, f) end
    end

    -- a press the capture hands the guest (a direction on its press, a face button / extra on its release)
    function DJ.press(key)
        if not DJ.shown() then return end
        local fn = DJ.entry()
        if fn then
            pcall(fn, key)
        elseif key == "PAD2" then
            local t = DJ.toggleFn()
            if t then pcall(t) end
        end
    end
    function DJ.lost(why)
        DJ.held = false
        DJ.stick(false)
        if C_Timer and C_Timer.After then C_Timer.After(0, function() DJ.doc("dj") end) end
    end
    function DJ.take()
        local cap = WC.capture
        if type(cap) ~= "table" or type(cap.take) ~= "function" then return end
        local ok, r = pcall(cap.take, DJ.ID, { press = DJ.press, extra = DJ.EXTRA, noFight = true, window = true, lost = DJ.lost })
        DJ.held = (ok and r) and true or false
        if DJ.held then DJ.stick(true) end
    end
    function DJ.release()
        if not DJ.held then return end
        DJ.held = false
        DJ.stick(false)
        local cap = WC.capture
        if type(cap) == "table" and type(cap.release) == "function" then pcall(cap.release, DJ.ID, "closed") end
    end
    -- the window shown / hidden (its own toggle, its close button, its own B, /dj, Escape): the capture follows, the doc is sent
    function DJ.sync(why)
        if DJ.shown() and not inCombat() then
            if not DJ.held then DJ.take() end
        elseif not DJ.shown() then
            DJ.release()
        end
        DJ.doc(why or "dj")
    end
    function DJ.hook()
        if DJ.hooked then return end
        local f = DJ.frame()
        if not f or type(f.HookScript) ~= "function" then return end
        DJ.hooked = pcall(function()
            f:HookScript("OnShow", function() C_Timer.After(0, function() pcall(DJ.sync, "djshow") end) end)
            f:HookScript("OnHide", function() C_Timer.After(0, function() pcall(DJ.sync, "djhide") end) end)
        end)
    end
    -- the pause row's columns 12-15 (Radial's pauseRow hands them here)
    function DJ.cell(col)
        if not DJ.present() then DJ.doc("dj") return end
        DJ.hook()
        local t = DJ.toggleFn()
        if col == DJ.OPEN then
            if not inCombat() and not DJ.shown() then pcall(t) end
            pcall(DJ.sync, "djopen")
        elseif col == DJ.CLOSE then
            if DJ.shown() then pcall(t) end
            pcall(DJ.sync, "djclose")
        elseif (col == DJ.LB or col == DJ.LT) and DJ.held and DJ.holds() then
            DJ.press(col == DJ.LB and "PADLSHOULDER" or "PADLTRIGGER")
        end
    end

    local ev = CreateFrame("Frame")
    for _, e in ipairs({ "ADDON_LOADED", "PLAYER_LOGIN", "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED" }) do
        pcall(function() ev:RegisterEvent(e) end)
    end
    ev:SetScript("OnEvent", function(_, e, a1)
        if e == "ADDON_LOADED" and a1 ~= "ForeverDungeonJournal" then return end
        if not DJ.present() then return end
        if e == "PLAYER_REGEN_DISABLED" then
            -- the capture lets go by itself (noFight); the stick catch hides now (Hide works in a fight)
            DJ.held = false
            DJ.stick(false)
            return
        end
        DJ.hook()
        pcall(DJ.sync, e == "PLAYER_REGEN_ENABLED" and "djfight" or "djload")
    end)
    DJ.hook()
    WC.djPad = { version = "dj1", into = DJ.into, cell = DJ.cell, dj = DJ }
end
djPad()
-- ==================================================================== end of the dungeon journal =====

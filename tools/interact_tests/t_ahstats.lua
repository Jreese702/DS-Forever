-- i185 (feat/text-input, the user 2026-12-07: "when looking at certain gear peices you cant see the actual stats on that gear until you go
-- in and look at the prices. thats turbo shit, let me see the stats please."): a browse result is an item key; its tooltip by the key is
-- the base item (a random-suffix piece: no stats). A gear result the cursor rests on: its listings asked for once (SendSearchQuery, the
-- throttle respected) and then its first listing's own link is the tooltip (the stats, the compare). Not for commodities or non-gear, not
-- twice for one item key, nothing when the cursor moved on.
local N, ACT, ON, build, AH = __N, __ACT, __ON, __build, __AH
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local TIMERS = {}
C_Timer.After = function(s, fn) TIMERS[#TIMERS + 1] = { s = s, fn = fn } end
local function fire() local t = TIMERS; TIMERS = {}; for _, x in ipairs(t) do x.fn() end end
GAME.t = 1000

local function ln(t) return { leftText = t, leftColor = { r = 1, g = 1, b = 1 } } end
local LOC = { [601] = "INVTYPE_WAIST", [602] = "", [603] = "", [604] = "INVTYPE_WAIST" }
local NAME = { [601] = "Runed Copper Belt", [602] = "Copper Ore", [603] = "Recipe: Copper Belt", [604] = "Bandit Belt" }
local function idOf(x) return tonumber(x) or tonumber(tostring(x):match("item:(%d+)")) end
C_Item = setmetatable({
    GetItemInfoInstant = function(x) local id = idOf(x); if id then return id, "Armor", "Leather", LOC[id] or "" end end,
    RequestLoadItemDataByID = function() end,
}, { __index = function() return function() end end })
C_TooltipInfo = {
    -- the key's tooltip: the base item, no stats (a random suffix)
    GetItemKey = function(id) return { lines = { ln(NAME[id]), ln("Waist"), ln("<Random enchantment>") } } end,
    GetItemByID = function(id) return { lines = { ln(NAME[id]) } } end,
    -- a listing's own link: the piece itself
    GetHyperlink = function(link)
        local id = idOf(link)
        return { hyperlink = link, lines = { ln(NAME[id] .. " of the Bear"), ln("Waist"), ln("+5 Stamina"), ln("+4 Strength") } }
    end,
    GetInventoryItem = function() return { lines = { ln("Worn Belt"), ln("+2 Stamina") } } end,
}
GetInventoryItemID = function(_, sl) if sl == 6 then return 700 end end
GetInventoryItemLink = function(_, sl) if sl == 6 then return "|cff|Hitem:700|h[Worn Belt]|h|r" end end

local function keyOf(id) return { itemID = id, itemLevel = 12, itemSuffix = (id == 601) and 1034 or 0, battlePetSpeciesID = 0 } end
local calls = {}
local SEARCHED = {}                       -- item keys the game holds listings for
local AHS = { ready = true }
local shown = {}
AuctionCategories = { { name = "Armor", subCategories = {} } }
C_AuctionHouse = setmetatable({
    IsThrottledMessageSystemReady = function() return AHS.ready end,
    SendBrowseQuery = function() shown = {}; for k, id in ipairs({ 601, 602, 603, 604 }) do shown[k] = { itemKey = keyOf(id), minPrice = 100 * k, totalQuantity = 3 } end end,
    GetBrowseResults = function() return shown end,
    GetItemKeyInfo = function(k) return { itemName = NAME[k.itemID], iconFileID = 1, quality = 2, isCommodity = k.itemID == 602 } end,
    GetItemKeyRequiredLevel = function() return 10 end,
    HasFavorites = function() return false end,
    IsFavoriteItem = function() return false end,
    SendSearchQuery = function(k) calls[#calls + 1] = "search " .. k.itemID; SEARCHED[k.itemID] = true end,
    GetNumCommoditySearchResults = function() return 0 end,
    GetNumItemSearchResults = function(k) return SEARCHED[k.itemID] and 2 or 0 end,
    GetItemSearchResultInfo = function(k, i)
        if not SEARCHED[k.itemID] or i > 2 then return nil end
        return { auctionID = 7000 + i, buyoutAmount = 5000, quantity = 1, timeLeft = 2,
                 itemLink = "|cff1eff00|Hitem:" .. k.itemID .. "::::::1034:::::|h[" .. NAME[k.itemID] .. " of the Bear]|h|r" }
    end,
    GetNumOwnedAuctions = function() return 0 end,
    GetFilterGroups = function() return {} end,
}, { __index = function() return function() end end })
Enum = { AuctionHouseSortOrder = { Price = 0, Name = 1, Level = 2, Buyout = 3, Bid = 4 }, AuctionHouseFilter = {} }
local function words(tip) local t = {}; for _, l in ipairs(tip and tip.lines or {}) do t[#t + 1] = l.t end; return table.concat(t, " / ") end
local function has(tip, w) return words(tip):find(w, 1, true) ~= nil end

N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.AUCTION_HOUSE_SHOW()
ACT.ahcat("1")
build()

-- 1. the cursor on the belt: the key's tooltip first (no stats), its listings asked once the cursor rests
N.cur = "ahres 1"
local d = build()
chk("the belt's tooltip before: the base item, no stats", d.tip and has(d.tip, "Runed Copper Belt") and not has(d.tip, "Stamina"), words(d.tip))
chk("nothing asked before the cursor rests", #calls == 0, #calls)
chk("a short wait", #TIMERS == 1 and TIMERS[1].s == N.AH_PEEK_S, #TIMERS)
fire()
chk("the belt's listings asked for (the game's own search)", calls[1] == "search 601", calls[1])
chk("the item stays closed (the browse list)", AH.key == nil)
d = build()
chk("now its stats: the listing's own link", d.tip and has(d.tip, "+5 Stamina") and has(d.tip, "of the Bear"), words(d.tip))
chk("the compare as before (the worn belt)", d.tip and d.tip.cmp ~= nil and #d.tip.cmp == 1, d.tip and d.tip.cmp and #d.tip.cmp)
chk("the browse results still shown", d.auction.results and #d.auction.results == 4)
fire()
build(); fire()
chk("asked once for that item key", #calls == 1, #calls)

-- 2. a commodity and a non-gear result: never asked
N.cur = "ahres 2"; build(); fire()
N.cur = "ahres 3"; build(); fire()
chk("ore (a commodity) and a recipe (not gear): nothing asked", #calls == 1, calls[#calls])

-- 3. the cursor moved on before the wait ended: nothing asked
N.cur = "ahres 4"; build()
N.cur = "ahres 3"; build()
fire()
chk("moved on: nothing asked", #calls == 1, calls[#calls])

-- 4. the throttle busy: asked once it is ready
N.cur = "ahres 4"; build()
AHS.ready = false
fire()
chk("throttle busy: not yet", #calls == 1)
AHS.ready = true
ON.AUCTION_HOUSE_THROTTLED_SYSTEM_READY()
chk("throttle ready: asked", calls[#calls] == "search 604", calls[#calls])
d = build()
chk("the bandit belt's stats", d.tip and has(d.tip, "+5 Stamina"), words(d.tip))

-- 5. a finger's look works the same (no controller cursor)
N.holding = false
N.look = "ahres 1"
d = build()
chk("a finger on the belt: its stats", d.tip and has(d.tip, "+5 Stamina"), words(d.tip))
N.holding = true

-- 6. an item opened: its listings page as before (its rows' own links)
ACT.ahres("1")
d = build()
chk("the opened item: its listings", d.auction.item and #d.auction.item.rows == 2)
N.cur = "ahrow 1"
d = build()
chk("a listing's own stats as before", d.tip and has(d.tip, "+5 Stamina"), words(d.tip))

chk("the version is i185 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 185, WowCompanion.interactIV)
ON.AUCTION_HOUSE_CLOSED()
return table.concat(out, "\n")

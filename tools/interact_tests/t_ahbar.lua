-- i183 (feat/text-input, the user 2026-12-07: "we whould move the search bar in the AH to be above the reset, its so awkward to get to
-- right now"): the auction house's search bar is a row of its own under the tabs, its box over Reset. The D-pad: Down from the tabs is
-- the search box, Left / Right walk the bar, Down from the box (or Filter) is Reset, Down from Search the results, Up from Reset the box,
-- Up from the results' top Search, Up from the bar the open tab.
local N, ACT, ON, build, AH, padPress = __N, __ACT, __ON, __build, __AH, __padPress
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- the pad rows as TapPad keeps them: what each build asks for, per row
local asked = {}
WowCompanion.pad.retain = function(ns, present) local n = 0; for _ in pairs(present) do n = n + 1 end; asked[ns] = n end

local FAV = {}                       -- itemID -> true: the game's favourites
local calls = {}
local function keyOf(id) return { itemID = id, itemLevel = 0, itemSuffix = 0 } end
local BROWSE = { 101, 102, 103 }     -- what SendBrowseQuery finds
local shown = {}                     -- the browse results the game holds now
local AHS = { ready = true, max = false, avail = true }
local top = {}
for i = 1, 17 do top[i] = { name = "C" .. i, subCategories = {} } end
for j = 1, 9 do top[2].subCategories[j] = { name = "S" .. j, subCategories = {} } end
for j = 1, 12 do top[2].subCategories[1].subCategories[j] = { name = "T" .. j } end
AuctionCategories = top
local function results(ids) local t = {}; for i, id in ipairs(ids) do t[i] = { itemKey = keyOf(id), minPrice = 100 * i, totalQuantity = i } end; return t end
C_AuctionHouse = setmetatable({
    IsThrottledMessageSystemReady = function() return AHS.ready end,
    SendBrowseQuery = function(q) calls[#calls + 1] = "browse"; shown = results(BROWSE) end,
    SearchForFavorites = function(sorts)
        calls[#calls + 1] = "favorites " .. tostring(type(sorts) == "table" and #sorts)
        local ids = {}; for id in pairs(FAV) do ids[#ids + 1] = id end; table.sort(ids); shown = results(ids)
    end,
    GetBrowseResults = function() return shown end,
    GetItemKeyInfo = function(k) return { itemName = "Item " .. k.itemID, iconFileID = 1, quality = 2, isCommodity = k.itemID == 103 } end,
    HasFavorites = function() return next(FAV) ~= nil end,
    HasMaxFavorites = function() return AHS.max end,
    FavoritesAreAvailable = function() return AHS.avail end,
    IsFavoriteItem = function(k) return FAV[k.itemID] == true end,
    SetFavoriteItem = function(k, on) calls[#calls + 1] = "set " .. k.itemID .. " " .. tostring(on); FAV[k.itemID] = on or nil end,
    SendSearchQuery = function(k) calls[#calls + 1] = "search " .. k.itemID end,
    GetNumCommoditySearchResults = function() return 0 end, GetNumItemSearchResults = function() return 0 end,
    GetNumOwnedAuctions = function() return 0 end,
    GetFilterGroups = function() return {} end,
}, { __index = function() return function() end end })
Enum = { AuctionHouseSortOrder = { Price = 0, Name = 1, Level = 2, Buyout = 3, Bid = 4 }, AuctionHouseFilter = {} }
local function last() return calls[#calls] end


N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.AUCTION_HOUSE_SHOW()
ACT.ahcat("1")
local d = build()
local function press(k) N.busy = nil; padPress(k, true, "frame"); padPress(k, false, "frame") end
local function zoneOf(id) for _, z in ipairs(N.zones) do for _, it in ipairs(z.items) do if it.id == id then return z.name end end end end
chk("the bar is its own zone: box, Filter, Search", zoneOf("ahedit text") == "ahbar" and zoneOf("ahfilters on") == "ahbar" and zoneOf("ahsearch") == "ahbar")
N.cur = "ahtab browse"
press("PADDDOWN")
chk("Down from the tabs: the search box", N.cur == "ahedit text", N.cur)
press("PADDRIGHT")
chk("Right: Filter", N.cur == "ahfilters on", N.cur)
press("PADDDOWN")
chk("Down from Filter: Reset", N.cur == "ahreset", N.cur)
press("PADDUP")
chk("Up from Reset: the search box", N.cur == "ahedit text", N.cur)
press("PADDRIGHT"); press("PADDRIGHT")
chk("Right twice: Search", N.cur == "ahsearch", N.cur)
press("PADDDOWN")
chk("Down from Search: the first result", N.cur == "ahres 1", N.cur)
press("PADDUP")
chk("Up from the results' top: Search", N.cur == "ahsearch", N.cur)
press("PADDUP")
chk("Up from the bar: the open tab", N.cur == "ahtab browse", N.cur)
N.cur = "ahedit text"
press("PADDDOWN")
chk("Down from the box: Reset", N.cur == "ahreset", N.cur)
press("PADDDOWN")
chk("Reset's Down: Favorites, as before", N.cur == "ahcat fav", N.cur)
N.cur = "ahcat 1"
press("PADDRIGHT")
chk("Right from the categories: the results, as before", N.cur == "ahres 1", N.cur)
chk("the version is i183 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)$")) >= 183, WowCompanion.interactIV)
return table.concat(out, "\n")

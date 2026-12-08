-- i186 (fix/ah-cursor-after-buy, the user 2026-12-08: "After buying something on the AH the cursor is defaulting to the favorites bar on
-- the left. That shits mega annoying. If it needs to refresh please just hold the cursor until an item repopulated."): after any buy
-- (bought, Already sold, refused, no answer; an item's listing or a commodity) and the list refresh that follows, the cursor stays in
-- the list. While the list is empty it is HELD (never on Favorites or anywhere else); rows back: the same listing / item if still
-- there, else the row at its place (the next one), the last when the list got shorter. The cause reproduced first: the game's list
-- empty a moment after the buy took the cursor to the category browsed - Favorites.
local N, ACT, ON, build, AH = __N, __ACT, __ON, __build, __AH
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local TIMERS = {}
C_Timer.After = function(s, fn) TIMERS[#TIMERS + 1] = { s = s, fn = fn } end
ERR_ITEM_NOT_FOUND = "Item not found."
GAME.t = 2000

local function keyOf(id, lvl) return { itemID = id, itemLevel = lvl or 0, itemSuffix = 0 } end
local calls = {}
local LIST = {}                          -- the game's listings of the item opened now (auction IDs, the game's order)
local function fill(n, from) LIST = {}; for i = 1, n do LIST[i] = (from or 9000) + i end end
fill(6)
local TIERS = { { p = 50, q = 20 }, { p = 60, q = 40 } }     -- a commodity's price tiers now
local KEYINFO = true                     -- the game's item-key info at hand (false: on its way)
local FAV = { 501, 502, 777 }            -- the favourites; 777 a commodity
local shown = {}
local function favResults() local t = {}; for i, id in ipairs(FAV) do t[i] = { itemKey = keyOf(id), minPrice = 100 * i, totalQuantity = 6 } end; return t end
AuctionCategories = { { name = "Armor", subCategories = {} }, { name = "Trade Goods", subCategories = {} } }
C_AuctionHouse = setmetatable({
    IsThrottledMessageSystemReady = function() return true end,
    HasFavorites = function() return true end,
    IsFavoriteItem = function(k) for _, id in ipairs(FAV) do if id == k.itemID then return true end end; return false end,
    SearchForFavorites = function() calls[#calls + 1] = "favorites"; shown = favResults() end,
    SendBrowseQuery = function() shown = favResults() end,
    GetBrowseResults = function() return shown end,
    GetItemKeyInfo = function(k)
        if not KEYINFO then return nil end
        return { itemName = "Item " .. k.itemID, iconFileID = 1, quality = 2, isCommodity = k.itemID == 777 }
    end,
    SendSearchQuery = function(k) calls[#calls + 1] = "search " .. k.itemID end,
    GetNumCommoditySearchResults = function() return #TIERS end,
    GetCommoditySearchResultInfo = function(id, i) local t = TIERS[i]; return t and { unitPrice = t.p, quantity = t.q, containsOwnerItem = false } end,
    StartCommoditiesPurchase = function(id, q) calls[#calls + 1] = "start " .. id .. " " .. q end,
    ConfirmCommoditiesPurchase = function(id, q) calls[#calls + 1] = "confirm " .. id .. " " .. q end,
    GetNumItemSearchResults = function() return #LIST end,
    GetItemSearchResultInfo = function(k, i)
        local id = LIST[i]
        if not id then return nil end
        return { auctionID = id, buyoutAmount = 1000 + (id % 1000), bidAmount = 0, quantity = 1, containsOwnerItem = false, timeLeft = 2,
                 itemLink = "|cff|Hitem:" .. k.itemID .. "|h[x]|h|r" }
    end,
    PlaceBid = function(id, price) calls[#calls + 1] = "bid " .. id .. " " .. price end,
    GetNumOwnedAuctions = function() return 0 end,
    GetFilterGroups = function() return {} end,
}, { __index = function() return function() end end })
Enum = { AuctionHouseSortOrder = { Price = 0, Name = 1, Level = 2, Buyout = 3, Bid = 4 }, AuctionHouseFilter = {},
         AuctionHouseError = { NotEnoughMoney = 0, HigherBid = 1, ItemNotFound = 4, DatabaseError = 10 },
         AuctionHouseNotification = { BidPlaced = 0, AuctionOutbid = 1, AuctionWon = 2 } }
GetMoney = function() return 10000000 end
local function bids() local n = 0; for _, c in ipairs(calls) do if c:match("^bid ") then n = n + 1 end end; return n end
local function rowOf(id) local d = build(); for k, r in ipairs(d.auction.item and d.auction.item.rows or {}) do if "ahrow " .. r.i == id then return k, r end end end
local function aucAt(id) local _, r = rowOf(id); return r and r.auction end
local function navCur(d) return d.nav and d.nav.cur end
local function buyHere()                  -- the player's two presses on the row under the cursor
    local i = tostring(N.cur):match("^ahrow (%d+)$")
    ACT.ahrow(i); ACT.ahrow(i)
end
local function down(n) for _ = 1, n do N.move("down"); build() end end

N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.AUCTION_HOUSE_SHOW()                   -- with favourites the window opens on them
local d = build()
chk("the window opens on Favorites", d.auction.fav == true and #d.auction.results == 3, #(d.auction.results or {}))
N.move("right"); build()
chk("the cursor on the first favourite", N.cur == "ahres 1", N.cur)

-- 0. opening an item whose listings are on their way: the cursor waits in the list, not on Favorites
local keep = LIST
LIST = {}
ACT.ahres("1")
d = build()
chk("opened, listings not here yet: the cursor is not on Favorites", N.cur ~= "ahcat fav" and navCur(d) ~= "ahcat fav", N.cur)
LIST = keep
d = build()
chk("the listings came: the cursor on the first", N.cur == "ahrow 1" and navCur(d) == "ahrow 1", N.cur)
if not tostring(N.cur):match("^ahrow ") then N.move("right"); build() end      -- (the old add-on: the player's own move into the list)

-- 1. BOUGHT, then the game's list empty while it is asked again, then back one shorter
down(2)
chk("the cursor on the third listing", N.cur == "ahrow 3", N.cur)
buyHere()
chk("press 2 bought listing 9003", calls[#calls] == "bid 9003 1003", calls[#calls])
ON.AUCTION_HOUSE_PURCHASE_COMPLETED(9003)
LIST = {}                                -- the game's listings asked again: none held until they come
for _ = 1, 3 do d = build() end
chk("THE CAUSE: list empty after the buy - the cursor is not on Favorites", N.cur ~= "ahcat fav" and navCur(d) ~= "ahcat fav", N.cur)
chk("held on its place (no other stop chosen)", N.cur == "ahrow 3", N.cur)
chk("nothing highlighted elsewhere: the held id is in no zone", (function() for _, z in ipairs(N.zones) do for _, it in ipairs(z.items) do if it.id == N.cur then return false end end end; return true end)())
GAME.t = GAME.t + 30                     -- a slow answer: still held, however long it is empty
d = build()
chk("still held 30 s on", N.cur == "ahrow 3", N.cur)
fill(5); table.remove(LIST, 3); table.insert(LIST, 9007)   -- 9001 9002 9004 9005 9007
d = build()
local p, r = rowOf(N.cur)
chk("rows back: the 3rd row, the next listing under it", p == 3 and r.auction == 9004, tostring(p) .. " " .. tostring(r and r.auction))
chk("the document's cursor says so", navCur(d) == N.cur)

-- 2. ALREADY SOLD on the last row; the list comes back shorter: the last row
down(2)
chk("the cursor on the last listing", N.cur == "ahrow 5", N.cur)
buyHere()
local b0 = bids()
ON.AUCTION_HOUSE_SHOW_ERROR(Enum.AuctionHouseError.ItemNotFound)
LIST = {}
d = build()
chk("Already sold, list empty: held, not Favorites", N.cur == "ahrow 5" and navCur(d) ~= "ahcat fav", N.cur)
LIST = { 9001, 9002, 9004 }
d = build()
chk("shorter list: the last row", N.cur == "ahrow 3" and aucAt(N.cur) == 9004, N.cur)
chk("never bought again", bids() == b0)

-- 3. NO ANSWER: the same listing is still there but moved (a cheaper one came first): the cursor stays on IT
fill(4)                                   -- 9001..9004
build()
N.move("up"); build()
d = build()
chk("on listing 9002 (row 2)", N.cur == "ahrow 2", N.cur)
buyHere()
for k = #TIMERS, 1, -1 do if TIMERS[k].s == AH.BUY_WAIT then TIMERS[k].fn(); break end end
LIST = {}
build()
LIST = { 9100, 9001, 9002, 9008, 9004 }
d = build()
chk("no answer: the cursor follows the same listing", aucAt(N.cur) == 9002 and N.cur == "ahrow 3", N.cur)

-- 4. A refusal: the game did not buy it, its list emptied: held too
N.move("down"); build()
buyHere()
ON.AUCTION_HOUSE_SHOW_ERROR(Enum.AuctionHouseError.HigherBid)
LIST = {}
d = build()
chk("refused, list empty: held", N.cur == "ahrow 4" and navCur(d) ~= "ahcat fav", N.cur)
LIST = { 9100, 9001, 9002, 9008, 9004 }
d = build()
chk("refused: back on the same listing", aucAt(N.cur) == 9008, N.cur)

-- 5. a move of the player's own from a held cursor: theirs. Left = the categories (they asked), up = Search, down = nothing
buyHere()
ON.AUCTION_HOUSE_PURCHASE_COMPLETED(9008)
LIST = {}
build()
N.move("down"); d = build()
chk("down from a held cursor on an empty list: stays", N.cur == "ahrow 4", N.cur)
N.move("up"); d = build()
chk("up from a held cursor: the search", N.cur == "ahsearch", N.cur)
N.move("down"); d = build()
chk("down from Search: no rows yet, the categories (the player's own move)", N.cur ~= "ahsearch", N.cur)
local mine = N.cur
LIST = { 9100, 9001, 9002, 9004 }
d = build()
chk("the player moved: the list coming does not pull the cursor", N.cur == mine and AH.hold == nil, N.cur)
N.move("right"); build()
chk("back into the listings", tostring(N.cur):match("^ahrow ") ~= nil, N.cur)
buyHere()
ON.AUCTION_HOUSE_PURCHASE_COMPLETED(LIST[1])
LIST = {}
build()
N.move("left"); d = build()
chk("left from a held cursor: Favorites, because the player moved it there", N.cur == "ahcat fav", N.cur)
LIST = { 9001, 9002 }
d = build()
chk("and it stays there when the rows come", N.cur == "ahcat fav", N.cur)

-- 6. back to the Favorites results while the game refreshes them: held on the result opened, then on it (it moved up)
N.move("right"); build()
ACT.ahback()
shown = {}
d = build()
chk("back, results empty: held on the result opened", N.cur == "ahres 1" and navCur(d) ~= "ahcat fav", N.cur)
FAV = { 333, 501, 502, 777 }              -- a new favourite first: item 501 is now the 2nd
shown = favResults()
d = build()
chk("results back: on the same item (now 2nd)", N.cur == "ahres 2", N.cur)

-- 7. the browse list emptied under the cursor by any refresh (no buy): held, then the same row
down(1)
chk("on result 3", N.cur == "ahres 3", N.cur)
shown = {}
d = build()
chk("results emptied: held", N.cur == "ahres 3" and navCur(d) ~= "ahcat fav", N.cur)
shown = favResults()
d = build()
chk("results back: the same item", N.cur == "ahres 3", N.cur)

-- 8. a COMMODITY: confirmed; the key info a moment away (its tiers drawn as an empty listing list): held on Buy
down(1)
chk("on the commodity", N.cur == "ahres 4", N.cur)
ACT.ahres("4")
d = build()
chk("its page: the cursor on Buy", N.cur == "ahbuy", N.cur)
ACT.ahbuy()
ON.COMMODITY_PRICE_UPDATED(50, 50)
ACT.ahbuy()
chk("confirmed", calls[#calls] == "confirm 777 1", calls[#calls])
ON.COMMODITY_PURCHASE_SUCCEEDED()
LIST = {}                                -- (the game holds no item listings for a commodity's key)
KEYINFO = false
d = build()
chk("commodity, the page empty a moment: held, not Favorites", N.cur == "ahbuy" and navCur(d) ~= "ahcat fav", N.cur)
KEYINFO = true
d = build()
chk("commodity back: on Buy", N.cur == "ahbuy" and navCur(d) == "ahbuy", N.cur)

chk("the version is i186 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 186, WowCompanion.interactIV)
ON.AUCTION_HOUSE_CLOSED()
return table.concat(out, "\n")

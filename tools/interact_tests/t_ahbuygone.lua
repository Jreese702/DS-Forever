-- i184 (feat/text-input, the user 2026-12-07: "when buying something on the AH sometimes I think someone else buys the same thing so it
-- just kinda sits there and looks like you buy something when you dont. I want it to drop that entry or refresh the list where your cursor
-- is currently at so that you can keep going as normal"): after a listing's PlaceBid the game's answer ends the buy. Its ItemNotFound
-- (the event or its red text) = "Already sold", that listing dropped at once; PURCHASE_COMPLETED = "Bought"; no answer = "No answer from
-- the game". Every ending asks for the listings again (after the throttle when it is busy) and the cursor keeps its place in the list.
-- Never a second PlaceBid from an answer or the timer: one press, one buy.
local N, ACT, ON, build, AH = __N, __ACT, __ON, __build, __AH
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local TIMERS = {}
C_Timer.After = function(s, fn) TIMERS[#TIMERS + 1] = { s = s, fn = fn } end
ERR_ITEM_NOT_FOUND = "Item not found."
GAME.t = 1000

local function keyOf(id) return { itemID = id, itemLevel = 0, itemSuffix = 0 } end
local calls = {}
local LIST = {}                          -- the game's listings now: auction IDs, the game's order
for i = 1, 6 do LIST[i] = 9000 + i end
local AHS = { ready = true }
local shown = {}
AuctionCategories = { { name = "Armor", subCategories = {} } }
C_AuctionHouse = setmetatable({
    IsThrottledMessageSystemReady = function() return AHS.ready end,
    SendBrowseQuery = function() shown = { { itemKey = keyOf(501), minPrice = 100, totalQuantity = 6 } } end,
    GetBrowseResults = function() return shown end,
    GetItemKeyInfo = function(k) return { itemName = "Runed Copper Belt", iconFileID = 1, quality = 2, isCommodity = false } end,
    HasFavorites = function() return false end,
    IsFavoriteItem = function() return false end,
    SendSearchQuery = function(k) calls[#calls + 1] = "search " .. k.itemID end,
    GetNumCommoditySearchResults = function() return 0 end,
    GetNumItemSearchResults = function() return #LIST end,
    GetItemSearchResultInfo = function(k, i)
        local id = LIST[i]
        if not id then return nil end
        return { auctionID = id, buyoutAmount = 1000 + (id - 9000), bidAmount = 0, quantity = 1, containsOwnerItem = false, timeLeft = 2,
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
local function last() return calls[#calls] end
-- the last no-answer timer the buy set (other timers of the file's own come here too)
local function buyTimer() for k = #TIMERS, 1, -1 do if TIMERS[k].s == AH.BUY_WAIT then return TIMERS[k] end end end
local function bids() local n = 0; for _, c in ipairs(calls) do if c:match("^bid ") then n = n + 1 end end; return n end
local function rowAt(d, id) for k, r in ipairs(d.auction.item.rows) do if "ahrow " .. r.i == id then return k, r end end end

N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.AUCTION_HOUSE_SHOW()
ACT.ahcat("1")
build()
ACT.ahres("1")
local d = build()
chk("the belt's six listings", d.auction.item and #d.auction.item.rows == 6, d.auction.item and #d.auction.item.rows)
N.cur = "ahrow 3"
d = build()

-- 1. someone else bought listing 3 first: the game's ItemNotFound
ACT.ahrow("3")
chk("press 1 arms row 3, nothing bought", AH.buy and AH.buy.row == 3 and bids() == 0)
local ok = ACT.ahrow("3")
chk("press 2: the game's PlaceBid on listing 9003", ok == true and last() == "bid 9003 1003", last())
chk("the buy waits for the game's answer", AH.placed and AH.placed.auction == 9003)
local tm1 = buyTimer()
chk("a timer for no answer", tm1 ~= nil, #TIMERS)
local n0 = #calls
ON.AUCTION_HOUSE_SHOW_ERROR(Enum.AuctionHouseError.ItemNotFound)
chk("the answer ended the buy", AH.placed == nil)
chk("the listings asked for again", #calls == n0 + 1 and last() == "search 501", last())
d = build()
chk("the sold listing is dropped at once", #d.auction.item.rows == 5 and rowAt(d, "ahrow 3") == nil)
chk("the strip says Already sold", d.auction.buyMsg and d.auction.buyMsg.words == "Already sold" and d.auction.buyMsg.ok == false)
local place = rowAt(d, N.cur)
chk("the cursor keeps its place in the list (3rd row: the next listing)", place == 3 and N.cur == "ahrow 4", tostring(place) .. " " .. tostring(N.cur))
-- the game's fresh list: listing 9003 gone, the rest moved up
table.remove(LIST, 3)
d = build()
local p2, r2 = rowAt(d, N.cur)
chk("the fresh list: still the 3rd row, listing 9004 under it", p2 == 3 and r2 and r2.auction == 9004, tostring(p2) .. " " .. tostring(r2 and r2.auction))
tm1.fn()
chk("the late timer does nothing (no search, no buy)", #calls == n0 + 1 and bids() == 1)
chk("nothing bought again by itself", bids() == 1)

-- 2. the game's red text instead of the event
N.move("down"); N.move("up")
chk("a move of the player's own: the cursor is theirs again", AH.keepAt == nil)
GAME.t = 1010
N.cur = "ahrow 2"; build()
ACT.ahrow("2"); ACT.ahrow("2")
chk("listing 9002 bid", last() == "bid 9002 1002", last())
ON.UI_ERROR_MESSAGE(nil, "Item not found.")
d = build()
chk("Item not found. = Already sold, dropped", d.auction.buyMsg and d.auction.buyMsg.words == "Already sold" and rowAt(d, "ahrow 2") == nil)
chk("still one PlaceBid per confirm", bids() == 2)
table.remove(LIST, 2)

-- 3. bought: the game's PURCHASE_COMPLETED for this auction
GAME.t = 1020
N.cur = "ahrow 1"; build()
ACT.ahrow("1"); ACT.ahrow("1")
ON.AUCTION_HOUSE_PURCHASE_COMPLETED(12345)
chk("another auction's answer is not ours", AH.placed ~= nil)
ON.AUCTION_HOUSE_PURCHASE_COMPLETED(9001)
d = build()
chk("Bought (gold)", d.auction.buyMsg and d.auction.buyMsg.words == "Bought" and d.auction.buyMsg.ok == true)
chk("the bought one leaves the list, which is asked again", rowAt(d, "ahrow 1") == nil and last() == "search 501", last())
table.remove(LIST, 1)

-- 4. no answer: the timer; the list asked again, nothing dropped, nothing bought again
GAME.t = 1030
build()
N.cur = "ahrow 1"; build()
ACT.ahrow("1"); ACT.ahrow("1")
local before = #build().auction.item.rows
buyTimer().fn()
d = build()
chk("no answer: said", d.auction.buyMsg and d.auction.buyMsg.words == "No answer from the game")
chk("no answer: nothing dropped, the list asked again", #d.auction.item.rows == before and last() == "search 501", last())
chk("no answer: never bought again", bids() == 4)

-- 5. the throttle busy: the listings asked once it is ready
GAME.t = 1040
N.cur = "ahrow 1"; build()
ACT.ahrow("1"); ACT.ahrow("1")
AHS.ready = false
n0 = #calls
ON.AUCTION_HOUSE_SHOW_ERROR(Enum.AuctionHouseError.ItemNotFound)
chk("throttle busy: not asked yet", #calls == n0 and AH.requeryWait == true)
AHS.ready = true
ON.AUCTION_HOUSE_THROTTLED_SYSTEM_READY()
chk("throttle ready: asked", last() == "search 501" and AH.requeryWait == nil, last())

-- 6. other refusals; the line fades
GAME.t = 1050
N.cur = "ahrow 1"; build()
ACT.ahrow("1"); ACT.ahrow("1")
local function goneN() local n = 0; for _ in pairs(AH.gone) do n = n + 1 end; return n end
local g0 = goneN()
ON.AUCTION_HOUSE_SHOW_ERROR(Enum.AuctionHouseError.HigherBid)
d = build()
chk("another refusal: the game did not buy it, nothing dropped", d.auction.buyMsg.words == "The game did not buy it" and goneN() == g0)
GAME.t = 1050 + AH.BUY_MSG_S + 1
d = build()
chk("the line fades", d.auction.buyMsg == nil)
ON.COMMODITY_PURCHASE_FAILED()
d = build()
chk("a commodity refused: said", d.auction.buyMsg and d.auction.buyMsg.words == "The game did not buy it")
chk("an answer with no buy waiting changes nothing", (function() local c = #calls; ON.AUCTION_HOUSE_SHOW_ERROR(4); ON.AUCTION_HOUSE_PURCHASE_COMPLETED(1); return #calls == c end)())

chk("the version is i184 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 184, WowCompanion.interactIV)
ON.AUCTION_HOUSE_CLOSED()
chk("closing forgets it all", AH.placed == nil and next(AH.gone) == nil)
return table.concat(out, "\n")

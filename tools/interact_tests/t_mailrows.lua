-- i180 (the user's pick after i179: "Yes, fix the letters"): the mailbox's letters on two shared cells. Each letter had its own ibuy
-- cell: right after a busy AH every ibuy column rested (the AH's 40 results, TapPad's 30 s rest), so a finger's Open drew grey, and
-- letters 41-50 (the add-on lists 50, a row has 40 columns) never had one. Now "mailrow lo" (letters 1..40) and "mailrow hi" (41..80)
-- on isell for the session; a press names its letter through the iqty cell first (ACT.qty), as the i174 AH listings do. The pad is
-- TapPad's own slotFor / retain.
local N, ACT, ON, build, AH, MAIL = __N, __ACT, __ON, __build, __AH, __MAIL
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- TapPad's slot functions, from its own source
local src
for _, p in ipairs({ "../companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua",
                     "companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua" }) do
    local f = io.open(p, "r"); if f then src = f:read("a"); f:close(); break end
end
chk("TapPad.lua read", src ~= nil)
local cols = tonumber(src:match("\nlocal COLS = (%d+)"))
local rest = tonumber(src:match("\nlocal QUARANTINE = (%d+)"))
local body = src:match("(function pad%.slotFor.-\nend)\n") .. "\n" .. src:match("(function pad%.retain.-\nend)\n")
local realPad = {}
load("local pad, COLS, QUARANTINE = ...\n" .. body)(realPad, cols, rest)
realPad.ns = {}
chk("TapPad: 40 columns, a 30 s rest", cols == 40 and rest == 30, tostring(cols) .. " " .. tostring(rest))
WowCompanion.pad.slotFor, WowCompanion.pad.retain = realPad.slotFor, realPad.retain
WowCompanion.pad.ns = realPad.ns
GAME.t = 1000
-- the AH's own cells, every build of the visit: how many it asked for got none (the reservation below must not cost the AH any)
local ahMiss, ahMissWhat = 0, {}
local AH_KEYS = { "browse", "owned", "back", "buy", "less", "more", "sell", "list", "reset", "search", "edit_text", "filters_on", "filters_off",
                  "edit_min", "edit_max", "fclear" }
local function tick(s)
    GAME.t = GAME.t + (s or 1)
    local d = build()
    local a = d.auction and d.auction.act
    if a then
        for _, k in ipairs(AH_KEYS) do
            if a[k] == nil and not ((k == "edit_min" or k == "edit_max" or k == "fclear") and not (d.auction.search and d.auction.search.open)) then
                ahMiss = ahMiss + 1; ahMissWhat[k] = true
            end
        end
        for name, c in pairs(a.sort or {}) do if c == nil then ahMiss = ahMiss + 1 end end
        local want = 0; for _ in pairs(a.sort or {}) do want = want + 1 end
    end
    return d
end

-- the player's add-ons as on the Thor: QuestTrail and Spoken loaded (their always-on cells); the aggro layer's taps only while a
-- route is followed (off here: a walk in town to the AH and the mailbox)
SlashCmdList = { QUESTTRAIL = function() end }
WowCompanion.qtMode = true
Spoken = { StopAll = function() end }
local ROUTE = false
WowCompanion.live = { tapsWanted = function() return ROUTE end }

-- the auction house (a browse list, an item's listings, the Auctions tab)
local function keyOf(id) return { itemID = id, itemLevel = 0, itemSuffix = 0 } end
local shown = {}
AuctionCategories = { { name = "Weapons", subCategories = {} }, { name = "Armor", subCategories = {} }, { name = "Trade Goods", subCategories = {} } }
C_AuctionHouse = setmetatable({
    IsThrottledMessageSystemReady = function() return true end,
    SendBrowseQuery = function() local t = {}; for i = 1, 60 do t[i] = { itemKey = keyOf(500 + i), minPrice = 100 * i, totalQuantity = 1 } end; shown = t end,
    GetBrowseResults = function() return shown end,
    GetItemKeyInfo = function(k) return { itemName = "Sword " .. k.itemID, iconFileID = 1, quality = 2, isCommodity = false } end,
    HasFavorites = function() return false end, IsFavoriteItem = function() return false end,
    SendSearchQuery = function() end,
    GetNumCommoditySearchResults = function() return 0 end,
    GetNumItemSearchResults = function() return 20 end,
    GetItemSearchResultInfo = function(k, i)
        if i > 20 then return nil end
        return { auctionID = 9000 + i, buyoutAmount = 1000 * i, bidAmount = 0, quantity = 1, timeLeft = 2, itemLink = "|cff|Hitem:" .. k.itemID .. "|h[x]|h|r" }
    end,
    PlaceBid = function() end,
    GetNumOwnedAuctions = function() return 3 end,
    GetOwnedAuctionInfo = function(i) return { auctionID = 7000 + i, itemKey = keyOf(800 + i), itemLink = "|cff|Hitem:" .. (800 + i) .. "|h[y]|h|r",
                                               buyoutAmount = 500, quantity = 1, status = 0, timeLeftSeconds = 3600 } end,
    GetFilterGroups = function() return { { category = 1, filters = { 1, 2, 3 } } } end,
}, { __index = function() return function() end end })
Enum = { AuctionHouseSortOrder = { Price = 0, Name = 1, Level = 2, Buyout = 3, Bid = 4, TimeRemaining = 5 }, AuctionHouseFilter = {} }

-- the inbox: NMAIL letters from the auction house (won items: an attachment, no money; sold: money; an outbid: money)
local NMAIL = 50
function GetInboxNumItems() return NMAIL end
function GetInboxHeaderInfo(i)
    if i > NMAIL then return nil end
    local won = (i % 3) ~= 0
    -- packageIcon, stationeryIcon, sender, subject, money, CODAmount, daysLeft, itemCount, wasRead, wasReturned, textCreated, canReply, isGM, qty
    return 133, 134, "Stormwind Auction House", won and "Auction won: Sword" or "Auction successful: Axe", won and 0 or 2500, 0, 29.9,
           won and 1 or nil, false, false, false, false, false, won and 1 or nil
end
function GetInboxText() return "" end
function GetInboxItem() return nil end

N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
local d = tick()

-- a busy AH visit (its 60 results: every ibuy column used), then the mailbox 8 s after it
ON.AUCTION_HOUSE_SHOW()
ACT.ahcat("1"); d = tick()
for k = 1, 6 do ACT.ahres(tostring(k)); d = tick(); ACT.ahback(); d = tick() end
local ibuyUsed = 0
for _ in pairs(realPad.ns.ibuy.byKey) do ibuyUsed = ibuyUsed + 1 end
chk("the AH's results hold every ibuy column", ibuyUsed == 40, ibuyUsed)
ON.AUCTION_HOUSE_CLOSED()
d = tick(3); d = tick(3)
ON.MAIL_SHOW(); d = tick(2)
local ml = d.mail
chk("50 letters listed", ml and #ml.mails == NMAIL, ml and #ml.mails)
chk("the letters' two cells right after the AH (a finger's Open lit)", ml.act.rowLo ~= nil and ml.act.rowHi ~= nil,
    tostring(ml.act.rowLo) .. " " .. tostring(ml.act.rowHi))
chk("... on isell, kept for the session", realPad.ns.isell.byKey["mailrow lo"] == ml.act.rowLo and realPad.ns.isell.byKey["mailrow hi"] == ml.act.rowHi)
local own = 0
for _, l in ipairs(ml.mails) do if l.slot ~= nil then own = own + 1 end end
for k in pairs(realPad.ns.ibuy.byKey) do if k:match("^mail ") then own = own + 1 end end
chk("no letter asks a cell of its own any more", own == 0, own)
chk("Open All still has its cell", ml.act.openall ~= nil)

-- every one of the 50 letters opens through the shared cells: the iqty number (k-1 = k), then lo (1..40) or hi (41..)
local opened = 0
for i = 1, NMAIL do
    MAIL.open = nil
    local hi = i > 40
    local okq = ACT.qty(tostring(hi and (i - 40) or i))
    local ok, why = ACT.mailrow(hi and "hi" or "lo")
    if okq and ok and MAIL.open == i then opened = opened + 1 else out[#out + 1] = "INFO letter " .. i .. ": " .. tostring(why) end
end
chk("all 50 letters open by a finger (41-50 included)", opened == NMAIL, opened)
d = tick()
chk("the opened letter is in the document", d.mail.open and d.mail.open.i == NMAIL, d.mail.open and d.mail.open.i)
ACT.mailback(); d = tick()

-- the number is used once; an old one, or none, is refused (never a wrong letter)
MAIL.open = nil
local okN, whyN = ACT.mailrow("lo")
chk("no number first: refused, nothing opened", okN == false and MAIL.open == nil, whyN)
ACT.qty("5"); GAME.t = GAME.t + 4
local okO = ACT.mailrow("lo")
chk("a number too old: refused", okO == false and MAIL.open == nil)
ACT.qty("5"); ACT.mailrow("lo")
local okT = ACT.mailrow("lo")
chk("the number is used once", MAIL.open == 5 and okT == false)
MAIL.open = nil
ACT.qty("20"); local okH = ACT.mailrow("hi")
chk("hi past the inbox (60): refused", okH == false and MAIL.open == nil)
-- the controller's A is unchanged (its own press, no cell)
chk("the controller's mail 7 still opens it", ACT.mail("7") == true and MAIL.open == 7)
ON.MAIL_CLOSED(); d = tick()
local okC = (function() ACT.qty("3"); return ACT.mailrow("lo") end)()
chk("no mailbox: refused", okC == false)
chk("the version is i180 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 180, WowCompanion.interactIV)
return table.concat(out, "\n")

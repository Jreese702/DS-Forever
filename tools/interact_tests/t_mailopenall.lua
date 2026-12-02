-- i179 (the user, 2026-12-02: "The mailbox open all button stays gray" and "I think it happens when I buy a ton off of the AH. when
-- there is only a few it works fine"): the mailbox opened right after a busy auction house visit. The pad here is TapPad's own
-- slotFor / retain, read out of TapPad.lua (40 columns a namespace, a freed column rests 30 s). An AH visit with buying (results,
-- an item's listings and their sorts, the search's filters, the Auctions tab) holds ~20 iact columns beside the ~17-24 always-on
-- ones (more with QuestTrail and Spoken loaded); when the AH closes they all go into the 30 s rest, and on the walk to the mailbox
-- the aggro layer's 12 "ag" cells take what was left. The mailbox then asked its tabs and Open All last and got no column: the app
-- drew Open All grey (oaCol < 0). The inbox itself was fine (every auction mail has money or an item: canAll true).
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
local NMAIL = 40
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

-- the quiet world first: the always-on cells
local d = tick()

-- a busy AH visit: browse, open items (their sorts), back, the filters open, the Auctions tab, buy
ON.AUCTION_HOUSE_SHOW()
ACT.ahcat("1"); d = tick()
AH.search.open = true; pcall(ACT.ahfilters, "on"); d = tick()
for k = 1, 6 do
    ACT.ahres(tostring(k)); d = tick()
    ACT.ahback(); d = tick()
end
ACT.ahtab("owned"); d = tick()
ACT.ahtab("browse"); d = tick()
ACT.ahcat("2"); d = tick()
local iactUsed = 0
for _ in pairs(realPad.ns.iact.byKey) do iactUsed = iactUsed + 1 end
out[#out + 1] = "INFO iact columns held at the AH: " .. iactUsed
if os and os.getenv and os.getenv("DUMP") then
    local ks = {}; for k, c in pairs(realPad.ns.iact.byKey) do ks[#ks + 1] = c .. "=" .. k end; table.sort(ks); out[#out + 1] = "INFO " .. table.concat(ks, " | ")
    local q = {}; for c, t in pairs(realPad.ns.iact.freedAt) do q[#q + 1] = c .. "@" .. t end; out[#out + 1] = "INFO rest " .. table.concat(q, " ")
end
local missed = {}; for k in pairs(ahMissWhat) do missed[#missed + 1] = k end; table.sort(missed)
-- (with QuestTrail, Spoken and the filters open the AH's own Max level box and Clear already go short: 32 misses before i179 and
-- after; the mailbox's reservation is on isell and costs iact nothing)
out[#out + 1] = "INFO the AH's own iact cells missed during the visit: " .. ahMiss .. " " .. table.concat(missed, ",")
chk("the mailbox's reserved cells are on isell, none on iact", realPad.ns.isell.byKey["mailopenall"] ~= nil
    and realPad.ns.isell.byKey["mailtab inbox"] ~= nil and realPad.ns.isell.byKey["mailtab send"] ~= nil
    and realPad.ns.iact.byKey["mailopenall"] == nil and realPad.ns.iact.byKey["mailtab inbox"] == nil)
local closeAtAH = realPad.ns.iact.byKey["close"]
ON.AUCTION_HOUSE_CLOSED()

-- the walk to the mailbox (a few seconds; no window open)
d = tick(3)
d = tick(3)
-- the mailbox, 8 s after the AH
ON.MAIL_SHOW()
d = tick(2)
local ml = d.mail
chk("the window's Close kept its column from the AH to the mailbox (never rested)", d.act and d.act.close ~= nil and d.act.close == closeAtAH,
    d.act and tostring(d.act.close))
chk("the mailbox document is there with its letters", ml and #ml.mails == NMAIL, ml and #ml.mails)
local canAll = false
for _, l in ipairs(ml.mails) do if (l.cod or 0) <= 0 and ((l.money or 0) > 0 or (l.items or 0) > 0) then canAll = true end end
chk("the app's canAll is true for the auction mails (not the cause)", canAll)
chk("Open All has its cell right after the AH (the app's button not grey)", ml.act and ml.act.openall ~= nil, ml.act and tostring(ml.act.openall))
chk("the Inbox tab has its cell", ml.act and ml.act.tabInbox ~= nil)
chk("the Send Mail tab has its cell", ml.act and ml.act.tabSend ~= nil)
local withCell = 0
for _, l in ipairs(ml.mails) do if l.slot then withCell = withCell + 1 end end
out[#out + 1] = "INFO letters with a cell right after the AH: " .. withCell
-- Open All pressed: the add-on's paced takes start
local okA, whyA = ACT.mailopenall()
chk("Open All pressed: it starts", okA == true, whyA)
d = tick()
chk("... the strip shows Stop (ml.all) and keeps its cell", d.mail.all ~= nil and d.mail.act.openall ~= nil)
-- the same columns while the mailbox stays open, and after it closes (no reshuffle; nothing else takes them)
local oa = d.mail.act.openall
ON.MAIL_CLOSED(); d = tick(40)
chk("closed: no mail document, the reservation kept", d.mail == nil and realPad.ns.isell.byKey["mailopenall"] == oa)
ON.MAIL_SHOW(); d = tick()
chk("the next mailbox: Open All on the same column", d.mail and d.mail.act.openall == oa, d.mail and tostring(d.mail.act.openall))
-- again with a route followed (the aggro layer's 12 iact cells taken on the walk, freed into the rest at the mailbox): a second busy AH
-- visit, then the mailbox 6 s later
ON.MAIL_CLOSED(); d = tick(40)
ON.AUCTION_HOUSE_SHOW(); ACT.ahcat("1"); d = tick()
for k = 1, 4 do ACT.ahres(tostring(k)); d = tick(); ACT.ahback(); d = tick() end
ON.AUCTION_HOUSE_CLOSED()
ROUTE = true
d = tick(3)
local agN = 0; for _ in pairs(d.aggro and d.aggro.cells or {}) do agN = agN + 1 end
out[#out + 1] = "INFO the aggro layer's cells with a column on the walk right after the AH: " .. agN .. " of 12"
d = tick(3)
ON.MAIL_SHOW(); d = tick(1)
chk("with the aggro layer on too: Open All and both tabs have their cells", d.mail and d.mail.act.openall == oa and d.mail.act.tabInbox ~= nil
    and d.mail.act.tabSend ~= nil and d.act and d.act.close ~= nil)
ROUTE = false
chk("the version is i179 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 179, WowCompanion.interactIV)
ON.MAIL_CLOSED()
return table.concat(out, "\n")

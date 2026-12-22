-- i204 (issue 748, a player on 1.0.62: "when you switch the merchants tab with tactile controls and then use the arrow to navigate, it
-- switches back to the previous tab"): a finger's Buy / Sell / Buyback is the controller's tab too, whichever moved last. The pad here is
-- TapPad's own slotFor / retain, read out of TapPad.lua (40 columns, the 30 s rest).
local N, ACT, ON, build, AH, padPress = __N, __ACT, __ON, __build, __AH, __padPress
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local src
for _, p in ipairs({ "../companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua",
                     "companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua" }) do
    local f = io.open(p, "r"); if f then src = f:read("a"); f:close(); break end
end
chk("TapPad.lua read", src ~= nil)
local realPad = {}
load("local pad, COLS, QUARANTINE = ...\n" .. src:match("(function pad%.slotFor.-\nend)\n") .. "\n" .. src:match("(function pad%.retain.-\nend)\n"))(realPad,
    tonumber(src:match("\nlocal COLS = (%d+)")), tonumber(src:match("\nlocal QUARANTINE = (%d+)")))
realPad.ns = {}
WowCompanion.pad.slotFor, WowCompanion.pad.retain, WowCompanion.pad.ns = realPad.slotFor, realPad.retain, realPad.ns
GAME.t = 1000

-- a vendor with ten items, 28 things of the player's to sell, two to buy back: more look cells than the ipick row has
local calls = {}
C_Container = {
    GetContainerNumSlots = function(bag) return bag == 0 and 28 or 0 end,
    GetContainerItemInfo = function(bag, s) if bag == 0 then
        return { itemID = 700 + s, iconFileID = 133, stackCount = 1, quality = 1, hyperlink = "|Hitem:" .. (700 + s) .. "|h[x]|h" } end end,
    UseContainerItem = function(bag, s) calls[#calls + 1] = "sell " .. bag .. " " .. s end,
}
local function info(id) return "Thing " .. id, nil, 1, nil, nil, nil, nil, nil, nil, nil, 25 end
C_Item = setmetatable({ GetItemInfo = info, GetItemInfoInstant = function(x) return tonumber(tostring(x):match("item:(%d+)")) or tonumber(x) end },
    { __index = function() return function() end end })
C_MerchantFrame = setmetatable({ GetItemInfo = function(i)
    return { name = "Ware " .. i, texture = 134, price = 10, stackCount = 1, numAvailable = -1, isPurchasable = true, isUsable = true } end },
    { __index = function() return function() end end })
function GetMerchantNumItems() return 10 end
function GetMerchantItemInfo(i) return "Ware " .. i, 134, 10, 1, -1, true, true end
function GetMerchantItemID(i) return 800 + i end
function GetMerchantItemLink(i) return "|Hitem:" .. (800 + i) .. "|h[x]|h" end
function GetMerchantItemMaxStack() return 1 end
function GetNumBuybackItems() return 2 end
function GetBuybackItemInfo(i) return "Old " .. i, 135, 20, 1, -1, true end
function GetBuybackItemLink(i) return "|Hitem:" .. (900 + i) .. "|h[x]|h" end
C_MerchantFrame.GetBuybackItemID = function(i) return 900 + i end
function CanMerchantRepair() return false end
function BuyMerchantItem(i) calls[#calls + 1] = "buy " .. i end
function BuybackItem(i) calls[#calls + 1] = "back " .. i end

local function press(k) padPress(k, true, "frame"); padPress(k, false, "frame") end
local function doc() GAME.t = GAME.t + 1; return build() end
-- the finger: the cell the document names, run as TapPad runs it; false = the document names none
local function touch(d, t)
    local a = d.merchant.act.tabs
    local key = a and a[t] and realPad.ns.ipick.byCol[a[t]]
    if not key then return false end
    ROWS.ipick(key, a[t])
    return true
end

N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.MERCHANT_SHOW()
local d = doc()
chk("the vendor opens on Buy, the cursor on its tab", d.nav and d.nav.tab == "buy" and d.nav.cur == "tab buy", d.nav and d.nav.cur)
chk("its lists are there", #d.merchant.items == 10 and #d.merchant.sell == 28 and #d.merchant.buyback == 2,
    #d.merchant.items .. " " .. #d.merchant.sell .. " " .. #d.merchant.buyback)

-- 1. the report: the finger opens Sell, the arrows go on in Sell
chk("1. the finger's Sell has a cell", touch(d, "sell"))
d = doc()
chk("1. the add-on is on Sell, its cursor on the tab", d.nav.tab == "sell" and d.nav.cur == "tab sell", d.nav.tab .. " / " .. tostring(d.nav.cur))
chk("1. nothing is selected by it", d.nav.sel == nil, d.nav.sel)
chk("1. the document counts the finger's tab", d.nav.tt == 1, d.nav.tt)
press("PADDDOWN"); d = doc()
chk("1. Down after it: Sell's first item, still on Sell", d.nav.tab == "sell" and d.nav.cur == "sell 0 1 701", d.nav.tab .. " / " .. tostring(d.nav.cur))

-- 2. from an item of the old tab: the cursor goes to the touched tab, so an A at once buys and sells nothing
chk("2. Buyback", touch(d, "back"))
d = doc()
chk("2. from an item: the cursor on Buyback's tab", d.nav.tab == "back" and d.nav.cur == "tab back", d.nav.tab .. " / " .. tostring(d.nav.cur))
GAME.t = GAME.t + 10
press("PAD1")
chk("2. A at once: no purchase, no sale", #calls == 0, calls[1])

-- 3. the controller moves last: its tab stands, and the finger after it again
press("PADDLEFT"); d = doc()
chk("3. Left on the row: Sell", d.nav.tab == "sell" and d.nav.cur == "tab sell", d.nav.tab .. " / " .. tostring(d.nav.cur))
touch(d, "buy"); d = doc()
press("PADDRIGHT"); d = doc()
chk("3. the finger's Buy, then Right: Sell, the tab beside it", d.nav.tab == "sell" and d.nav.cur == "tab sell", d.nav.tab .. " / " .. tostring(d.nav.cur))
chk("3. each touch counted once, no press counted", d.nav.tt == 3, d.nav.tt)
touch(d, "buy"); touch(d, "back"); d = doc()
chk("3. two quick touches: the last one", d.nav.tab == "back" and d.nav.tt == 5, d.nav.tab .. " / " .. tostring(d.nav.tt))

-- 4. the vendor closed and opened again at once: every other ipick column rests, the tabs' stay
local cols = d.merchant.act.tabs or {}
local b0, s0, k0 = cols.buy, cols.sell, cols.back
ON.MERCHANT_CLOSED(); doc()
chk("4. no vendor: a late touch is refused", (ACT.mertab or type)("sell") == false)
ON.MERCHANT_SHOW(); d = doc()
chk("4. opened again: on Buy, the tabs on their own columns", d.nav.tab == "buy" and (d.merchant.act.tabs or {}).buy == b0 and b0 ~= nil
    and (d.merchant.act.tabs or {}).sell == s0 and s0 ~= nil and (d.merchant.act.tabs or {}).back == k0 and k0 ~= nil)
chk("4. no such tab", (ACT.mertab or type)("repair") == false and N.tab == "buy")
ON.MERCHANT_CLOSED(); doc()

-- 5. the auction house: Sell / Auctions with the Filter list open take the controller with them (it stayed in the list, unseen)
C_AuctionHouse = setmetatable({ GetBrowseResults = function() return {} end, GetNumOwnedAuctions = function() return 0 end,
    GetFilterGroups = function() return {} end, IsThrottledMessageSystemReady = function() return true end }, { __index = function() return function() end end })
AuctionCategories = {}
GAME.t = GAME.t + 31                 -- (the vendor's own columns have rested)
ON.AUCTION_HOUSE_SHOW()
ACT.ahfilters("on"); d = doc()
chk("5. the vendor's tabs leave their columns to the auction house's lists", realPad.ns.ipick.byKey["mertab sell"] == nil)
chk("5. the Filter list has the cursor", N.sig == "ah|filters", N.sig)
ACT.ahtab("owned"); d = doc()
chk("5. Auctions: the cursor is on that page", N.sig == "ah|owned" and AH.filtersOpen == false, N.sig)
ON.AUCTION_HOUSE_CLOSED(); doc(); ON.MERCHANT_SHOW(); d = doc()
chk("5. a vendor right after it: the tabs have cells", touch(d, "sell") and doc().nav.tab == "sell")
chk("the version is i204 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)$")) >= 204, WowCompanion.interactIV)
return table.concat(out, "\n")

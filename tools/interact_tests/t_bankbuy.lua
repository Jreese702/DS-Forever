-- i192 (issue 667, the player on 1.0.46: "Cannot Purchase Bank Slot"; their log: "WowCompanionInteract forbidden: PurchaseBankTab()"):
-- C_Bank.PurchaseBankTab belongs to the game (ADDON_ACTION_FORBIDDEN from any add-on). The room's Purchase is now one secure click of the
-- game's own Purchase button (its OnClick shows the game's confirm, which Dialogs mirrors); the player's Yes there buys. Our code never
-- calls PurchaseBankTab, and the cells are aimed only when the click would buy the tab the room shows, with the money for it.
local N, ACT, ON, build = __N, __ACT, __ON, __build
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- the game's bank, as far as the test needs it
Enum = { BankType = { Character = 0, Account = 2 }, BagIndex = { ReagentBag = 4 } }
BOUGHT = 0
GAME_TY = 0
NEXT = { tabCost = 50000 }
C_Bank = {
    PurchaseBankTab = function() BOUGHT = BOUGHT + 1 end,
    FetchNextPurchasableBankTabData = function() return NEXT end,
    FetchPurchasedBankTabData = function() return { { ID = 6, icon = 1, name = "Tab 1" } } end,
    FetchMaxNumBankTabs = function() return 6 end,
    CanViewBank = function() return false end,
}
GAME.money = 100000
local PURCHASE = { name = "the game's Purchase" }
local FrameMT = { __index = { IsShown = function() return true end, IsVisible = function() return true end, GetAlpha = function() return 1 end,
    SetAlpha = function() end, HookScript = function() end, GetEffectiveScale = function() return 1 end, GetRect = function() return 0, 0, 1, 1 end } }
rawset(_G, "BankFrame", setmetatable({ BankPanel = { PurchaseButton = PURCHASE, GetActiveBankType = function() return GAME_TY end } }, FrameMT))
-- secure buttons record their attributes; a named one is a global, as the game makes it
local function newButton(name)
    local b = { a = {} }
    b.SetAttribute = function(self, k, v) self.a[k] = v end
    b.RegisterForClicks = function() end
    if name then rawset(_G, name, b) end
    return b
end
CreateFrame = function(_, name) return newButton(name) end
InCombatLockdown = function() return FIGHT == true end

local SR = SECROWS.itrain
chk("the itrain row has a third cell for the bank (i199: and a fourth, the trade's seventh slot; i203: six more, the left windows' closes)", SR and SR.n == 10, SR and SR.n)
local CELL = newButton()
if SR then SR.init(CELL, 2) end
chk("the bank cell starts with no action", CELL.a.type == nil)

ON.BANKFRAME_OPENED()
local d = build()
local bk = d.bank
chk("a bank document", bk ~= nil)
chk("Purchase is offered (bank.buy)", bk and bk.buy == true, bk and bk.buy)
chk("the touch cell clicks the game's own Purchase", CELL.a.type == "click" and CELL.a.clickbutton == PURCHASE, CELL.a.type)
local X = rawget(_G, "WowCompanionBankBuy")
chk("X's named button clicks the game's own Purchase", X and X.a.type == "click" and X.a.clickbutton == PURCHASE)
pcall(N.build, d)
chk("X is bound to it (the nav build)", N.petX == "WowCompanionBankBuy", N.petX)

-- the old route (an older app: our box, then its Yes) never buys from our code any more
ACT.bkbox()
local ok, why = ACT.bkbuy()
chk("bkbuy never calls PurchaseBankTab", BOUGHT == 0 and ok == false, why)

-- not enough money: nothing aimed
GAME.money = 100
bk = build().bank
chk("no money: Purchase not offered", bk and bk.buy == nil, bk and bk.buy)
chk("no money: the cell is disarmed", CELL.a.type == nil and CELL.a.clickbutton == nil)
GAME.money = 100000

-- the game's panel on another bank type than the room shows: the click would buy the wrong tab, so nothing is aimed
GAME_TY = 2
bk = build().bank
chk("the game's panel on another type: not offered", bk and bk.buy == nil and CELL.a.type == nil)
GAME_TY = 0

-- every tab bought
NEXT = nil
bk = build().bank
chk("nothing to buy: not offered", bk and bk.buy == nil and CELL.a.type == nil)
NEXT = { tabCost = 50000 }

-- in a fight the attributes stay as they were (secure frames cannot change)
build()
FIGHT = true
GAME.money = 100
build()
chk("in a fight the aim is left alone", CELL.a.type == "click")
FIGHT = false

-- the bank closed: disarmed
GAME.money = 100000
ON.BANKFRAME_CLOSED()
rawset(_G, "BankFrame", setmetatable({ BankPanel = BankFrame.BankPanel }, { __index = { IsShown = function() return false end,
    IsVisible = function() return false end } }))
if N.bkArm then N.bkArm() end
chk("closed: the cell is disarmed", CELL.a.type == nil)
chk("our code never bought", BOUGHT == 0)
return table.concat(out, "\n")

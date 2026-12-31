-- i212: issue 781 (a player: "i currently don't see any item descriptions when moving items in the bank"): the bank's slots have the tooltip
-- the other windows' items have. Issue 782 (a player: "it's easier to open all mail from 1 certain item"): Y on a letter lists only the
-- letters with its item, and Open All then takes those alone.
local N, ACT, ON, build, MAIL = __N, __ACT, __ON, __build, __MAIL
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- ---- the bank
Enum = { BankType = { Character = 0, Account = 2 }, BagIndex = { ReagentBag = 4 } }
C_Bank = { FetchPurchasedBankTabData = function() return { { ID = 6, icon = 1, name = "Tab 1" } } end, FetchMaxNumBankTabs = function() return 6 end,
    CanViewBank = function() return false end, FetchNextPurchasableBankTabData = function() return nil end }
local ITEMS = { ["6 2"] = 2589, ["0 1"] = 4306 }
C_Container = setmetatable({
    GetContainerNumSlots = function(b) return (b == 6 or b == 0) and 4 or 0 end,
    GetContainerItemInfo = function(b, s) local id = ITEMS[b .. " " .. s]; return id and { itemID = id, stackCount = 5, quality = 1, iconFileID = 9 } or nil end,
}, { __index = function() return function() end end })
local READ = {}
C_TooltipInfo = setmetatable({ GetBagItem = function(b, s) READ[#READ + 1] = b .. " " .. s; return { lines = { { leftText = "Item " .. b .. " " .. s }, { leftText = "Words" } } } end },
    { __index = function() return function() end end })
N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
ON.BANKFRAME_OPENED()
N.cur = "bkslot 6 2"
local d = build()
N.cur = "bkslot 6 2"; d = build()
chk("the bank slot under the cursor has its description", d.tip and d.tip.key == "bkslot 6 2" and d.tip.lines and d.tip.lines[1].t == "Item 6 2", d.tip and d.tip.key)
chk("... with no compare (X is Purchase)", d.tip and d.tip.cmp == nil and N.tipCmp == false)
N.cur = "bkslot 0 1"; d = build()
chk("a slot of your bags too", d.tip and d.tip.key == "bkslot 0 1", d.tip and d.tip.key)
N.cur = "bkslot 6 1"; d = build()
chk("an empty slot has none", d.tip == nil, d.tip and d.tip.key)
chk("every container has a finger's look cell", d.bank.cells["6"].look ~= nil and d.bank.cells["0"].look ~= nil)
ACT.qty("2"); chk("a finger's slot: taken", ACT.bklook("6") == true)
N.cur = nil; N.mode = false; d = build()
chk("... its description comes", d.tip and d.tip.key == "bkslot 6 2", d.tip and d.tip.key)
ACT.qty("2"); ACT.bkpick("6"); d = build()
chk("an item in the hand: no description over the slots", d.bank.hand ~= nil and d.tip == nil)
ACT.bkcancel()
ON.BANKFRAME_CLOSED()
chk("a closed bank: nothing to look at", ACT.bklook("6") == false and N.canLook("bkslot 6 2") == false)

-- ---- the mailbox
local BOX = { { 2589, "Linen Cloth" }, { 2592, "Wool Cloth" }, { 2589, "Linen Cloth" }, {}, { 2589, "Linen Cloth" } }
local TOOK = {}
function GetInboxNumItems() return #BOX end
function GetInboxHeaderInfo(i) local b = BOX[i]; return 1, nil, "Auction House", "Won: " .. (b[2] or "x"), 0, 0, 29, b[1] and 1 or 0, false, false, false, false, false, 1 end
function GetInboxItem(i, a) local b = BOX[i]; if a == 1 and b and b[1] then return b[2], b[1], 9, 5, 1 end end
function TakeInboxItem(i, a) TOOK[#TOOK + 1] = BOX[i][2]; table.remove(BOX, i) end
function TakeInboxMoney() TOOK[#TOOK + 1] = "money" end
local TIMERS = {}
C_Timer = { After = function(_, f) TIMERS[#TIMERS + 1] = f end, NewTicker = function() return {} end, NewTimer = function() return {} end }
MAIL.fits = function() return true end
N.mode = true
local function ids(x) local t = {}; for _, l in ipairs(x.mail.mails) do t[#t + 1] = l.i end; return table.concat(t, " ") end
ON.MAIL_SHOW()
d = build()
chk("every letter", ids(d) == "1 2 3 4 5", ids(d))
chk("the mailbox carries the one-item cell", d.mail.act.only ~= nil and d.mail.act.onlyHi == nil)
local ok, why = ACT.mailonly("4")
chk("a letter with no item: refused, in words", ok == false and why == "no item in this letter", why)
chk("Y's press on letter 3", ACT.mailonly("3") == true)
d = build()
chk("only its item's letters, with the item named", ids(d) == "1 3 5" and d.mail.only and d.mail.only.n == "Linen Cloth" and d.mail.only.id == 2589, ids(d))
chk("B shows every letter again first", N.bOwn() == true)
ACT.mailopenall()
for _ = 1, 20 do local t = TIMERS; TIMERS = {}; for _, f in ipairs(t) do pcall(f) end end
chk("Open All took that item's letters alone", table.concat(TOOK, ",") == "Linen Cloth,Linen Cloth,Linen Cloth", table.concat(TOOK, ","))
d = build()
chk("... then every letter shows again", d.mail.only == nil and #d.mail.mails == 2 and MAIL.only == nil, #d.mail.mails)
ACT.qty("1"); chk("a finger's: the letter's number first", ACT.mailonly("pick") == true)
d = build(); chk("... Wool Cloth", d.mail.only and d.mail.only.n == "Wool Cloth")
ACT.mailonly("pick"); d = build(); chk("again: every letter", d.mail.only == nil and #d.mail.mails == 2)
ACT.mailonly("1"); N.back(); d = build(); chk("B: every letter", d.mail.only == nil)
chk("a finger with no number: refused", ACT.mailonly("pick") == false)
MAIL.only = { id = 2592, n = "Wool Cloth" }; ON.MAIL_SHOW(); d = build()
chk("the mailbox opened again: every letter", d.mail.only == nil)
return table.concat(out, "\n")

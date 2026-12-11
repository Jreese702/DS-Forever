"""i194 (fix/trade-currency), off-device: the REAL Interact.lua (with Dialogs and the rest of tools/wowstub.py's strict world) on two
player reports:

  "when I tried to trade a loot piece that was looted from a dungeon that is eligible to trade but is soul bound the trade ui doesn't let
   you select the item. I'm referring to an item that can be eligible to trade within the [few] hours of looting"
  "Unable to spend undermine reals in booty bay"

  0  the tag: Interact i194, its note; i193's note kept
  A  the trade's bag list (i139 kept: no soulbound items) keeps a BOUND item whose tooltip carries the game's BIND_TRADE_TIME_REMAINING
     line (matched round the global's %s: an English and a French-shaped client), with the time left (`lt`); a bound item without it
     stays out; an unbound item is in, unread
  B  the tooltips are read for bound items only and kept: a second collect reads none; BAG_UPDATE_DELAYED (or LT_TTL s) reads again
  C  the vendor's row for an extended-cost item carries its costs (icon, amount, name, currency id / item id, what the player has)
  D  the buy: short of a currency = refused with its name; enough = the game's own MerchantFrame_ConfirmExtendedItemCost is called (index,
     stack, price, link; the count path's quantity), never BuyMerchantItem of ours; the game's question up = ack "asks"; a client without
     that function = BuyMerchantItem; not enough money for the money part = refused
  E  no pop-up is ever pressed or shown by us (no StaticPopup_Show / _OnClick / button click in the source), the trade's ACT.tradein has no
     bound refusal, and no trace: no binding / macro / CVar

    python -B tools/test_trade_currency.py
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import SRC, boot_world  # noqa: E402

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
mkwin("StaticPopup1", false)
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
BIND_TRADE_TIME_REMAINING = "You may trade this item with players that were also eligible to loot this item for the next %s."
-- THE BAGS: bag 0; BAG[s] = { id, bound }; TIPS[s] = the tooltip's lines; TIPREADS = the tooltip reads made
BAG, TIPS, TIPREADS = {}, {}, 0
C_Container = fallback({
    GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerItemID = function(b, s) if b == 0 and BAG[s] then return BAG[s].id end end,
    GetContainerItemInfo = function(b, s) local x = b == 0 and BAG[s]
        if x then return { itemID = x.id, stackCount = 1, quality = 4, iconFileID = 100 + s, isBound = x.bound, isLocked = false,
                           hyperlink = "|cffa335ee|Hitem:" .. x.id .. "::|h[Item " .. x.id .. "]|h|r" } end end,
    GetContainerItemLink = function() return nil end, PickupContainerItem = function() end,
})
C_TooltipInfo = fallback({
    GetBagItem = function(b, s)
        TIPREADS = TIPREADS + 1
        local lines = {}
        for _, t in ipairs(TIPS[s] or {}) do lines[#lines + 1] = { leftText = t } end
        return { lines = lines }
    end,
})
-- THE VENDOR: ITEMS[i] = { id, price, ext, stack, costs = { { tex, n, link, cname } } }; HAVE[curID] = quantity; ICOUNT[itemID]
ITEMS, HAVE, ICOUNT, MONEY = {}, {}, {}, 0
BOUGHT, CONFIRMS = {}, {}
function GetMoney() return MONEY end
function GetMerchantNumItems() return #ITEMS end
function GetMerchantItemID(i) return ITEMS[i] and ITEMS[i].id end
function GetMerchantItemLink(i) return ITEMS[i] and ("|Hitem:" .. ITEMS[i].id .. "|h[Vendor " .. ITEMS[i].id .. "]|h") end
function GetMerchantItemMaxStack(i) return 20 end
function GetMerchantItemCostInfo(i) return ITEMS[i] and #(ITEMS[i].costs or {}) or 0 end
function GetMerchantItemCostItem(i, k) local c = ITEMS[i] and ITEMS[i].costs and ITEMS[i].costs[k]
    if c then return c[1], c[2], c[3], c[4] end end
function GetNumBuybackItems() return 0 end
function BuyMerchantItem(i, n) BOUGHT[#BOUGHT + 1] = { i = i, n = n } end
C_MerchantFrame = fallback({
    GetItemInfo = function(i) local x = ITEMS[i]
        if x then return { name = "Vendor " .. x.id, texture = 900 + i, price = x.price, stackCount = x.stack or 1, numAvailable = -1,
                           isPurchasable = true, isUsable = true, hasExtendedCost = x.ext } end end,
    IsMerchantItemRefundable = function(i) return true end,
})
C_CurrencyInfo = fallback({
    GetCurrencyInfo = function(id) if HAVE[id] then return { quantity = HAVE[id], name = "Cur " .. id } end end,
    GetCurrencyInfoFromLink = function(link) local id = tonumber(link:match("currency:(%d+)")); if id and HAVE[id] then return { quantity = HAVE[id] } end end,
})
C_Item = fallback({
    GetItemCount = function(id) return ICOUNT[id] or 0 end,
    GetItemQualityByID = function() return 1 end,
    GetItemInfoInstant = function(id) return id, "Armor", "Plate", "INVTYPE_CHEST", 1, 4, 4 end,
    GetItemNameByID = function(id) return "Item " .. id end,
})
-- the game's own function (MerchantFrame.lua): what it was handed; ASK = it shows its question
ASK = true
function MerchantFrame_ConfirmExtendedItemCost(button, n)
    CONFIRMS[#CONFIRMS + 1] = { id = button:GetID(), count = button.count, price = button.price, link = button.link, n = n,
                                nonref = button.showNonrefundablePrompt }
    if ASK then StaticPopup1.which = "CONFIRM_PURCHASE_TOKEN_ITEM"; StaticPopup1:Show() end
end
'''

L, errs = boot_world(pre=PRE)
check(not errs, 'the world loads', errs)
IN = L.eval('__IN')
N, ACT = IN.N, IN.ACT
src = SRC['interact']

# ---- 0: the tag
check(re.search(r'local IV = "i194"', src) is not None, '0 Interact is i194')
check('i193 MAKE SPACE DELETES' in src, "0 i193's note kept")

# ---- A: the trade's bags
L.execute(r'''
BAG[1] = { id = 5001, bound = false }
BAG[2] = { id = 5002, bound = true }      -- loot-trade window open
BAG[3] = { id = 5003, bound = true }      -- plain soulbound
TIPS[2] = { "Item 5002", "Soulbound", "Chest   Plate",
            "You may trade this item with players that were also eligible to loot this item for the next 1 hour 52 min." }
TIPS[3] = { "Item 5003", "Soulbound", "Chest   Plate" }
''')


def bag_ids(t):
    return [int(b.id) for b in t.bags.values()]


t = N.trd.collect()
ids = bag_ids(t)
check(ids == [5001, 5002], 'A the unbound item and the loot-trade item are listed, the soulbound one is not', ids)
row2 = [b for b in t.bags.values() if int(b.id) == 5002][0]
check(row2.lt == '1 hour 52 min', "A the loot-trade row says the time left", row2.lt)
check(row2.bound is None, 'A the loot-trade row is not marked bound', row2.bound)
check(int(L.eval('TIPREADS')) == 2, 'A only the two BOUND items had their tooltips read', L.eval('TIPREADS'))

# ---- B: kept until the bags change or LT_TTL passes
N.trd.collect()
check(int(L.eval('TIPREADS')) == 2, 'B a second collect reads no tooltip', L.eval('TIPREADS'))
L.execute('fire("BAG_UPDATE_DELAYED")')
N.trd.collect()
check(int(L.eval('TIPREADS')) == 4, 'B BAG_UPDATE_DELAYED: read again', L.eval('TIPREADS'))
L.execute('NOW = NOW + 61')
N.trd.collect()
check(int(L.eval('TIPREADS')) == 6, 'B LT_TTL passed: read again', L.eval('TIPREADS'))
# the window closed (the line gone): out of the list at the next read
L.execute('TIPS[2] = { "Item 5002", "Soulbound" }; fire("BAG_UPDATE_DELAYED")')
check(bag_ids(N.trd.collect()) == [5001], 'B the loot-trade window over: the item leaves the list')
# a French-shaped client (the %s in the middle, a different tail)
L.execute(r'''
BIND_TRADE_TIME_REMAINING = "Vous pouvez \195\169changer cet objet avec les joueurs pendant encore %s avec ceux qui pouvaient le ramasser."
TIPS[2] = { "Item 5002", "Li\195\169", "Vous pouvez \195\169changer cet objet avec les joueurs pendant encore 1 h 10 min avec ceux qui pouvaient le ramasser." }
fire("BAG_UPDATE_DELAYED")''')
t = N.trd.collect()
check(bag_ids(t) == [5001, 5002], 'A another language: the line matched round its %s', bag_ids(t))
check([b.lt for b in t.bags.values() if int(b.id) == 5002] == ['1 h 10 min'], 'A another language: the time left', [b.lt for b in t.bags.values()])
parts = N.trd.ltParts()
check(N.trd.ltMatch('Soulbound', parts[0], parts[1]) is None, 'A an unrelated line is no match')
L.execute('BIND_TRADE_TIME_REMAINING = nil; fire("BAG_UPDATE_DELAYED")')
check(bag_ids(N.trd.collect()) == [5001], 'A a client without the global: bound items stay out (i139)')

# ---- C: the vendor row's costs
L.execute(r'''
MONEY = 50000
ITEMS[1] = { id = 7001, price = 1000 }                                      -- money only
ITEMS[2] = { id = 7002, price = 0, ext = true, costs = { { 4600001, 250, "|cff00ccff|Hcurrency:3149:0|h[Undermine Real]|h|r", "Undermine Real" } } }
ITEMS[3] = { id = 7003, price = 20000, ext = true, stack = 5, costs = {
    { 4600001, 10, "|Hcurrency:3149:0|h[Undermine Real]|h", "Undermine Real" },
    { 133784, 2, "|cffffffff|Hitem:8888::|h[Gold Token]|h|r", nil } } }
HAVE[3149] = 300; ICOUNT[8888] = 1
fire("MERCHANT_SHOW")
''')
m = N.mer.collect()
items = {int(r.i): r for r in m['items'].values()}
check(items[1].costs is None and items[1].ext is None, 'C a money-only row has no costs')
c2 = list(items[2].costs.values())
check(len(c2) == 1 and int(c2[0].n) == 250 and c2[0].name == 'Undermine Real' and int(c2[0].cur) == 3149 and int(c2[0].have) == 300
      and int(c2[0].icon) == 4600001, 'C the currency cost: amount, name, currency id, what the player has, icon',
      [(x.n, x.name, x.cur, x.have, x.icon) for x in c2])
c3 = list(items[3].costs.values())
check(len(c3) == 2 and int(c3[1].id) == 8888 and c3[1].name == 'Gold Token' and int(c3[1].have) == 1 and c3[1].cur is None,
      'C an item cost: item id, its name from the link, the count the player has', [(x.id, x.name, x.have) for x in c3])

# ---- D: the buy
def act(name, *a):
    r = L.eval('function(f, ...) return __IN.ACT[f](...) end')(name, *a)
    return r if isinstance(r, tuple) else (r,)


r = act('buy', '2', '7002')
check(r[0] is True and r[1] == 'asks', "D enough Undermine Reals: the game's question is up (ack asks)", r)
cf = L.eval('CONFIRMS[1]')
check(cf is not None and int(cf.id) == 2 and int(cf.count) == 1 and int(cf.price) == 0 and 'item:7002' in (cf.link or '') and cf.n is None,
      "D the game's MerchantFrame_ConfirmExtendedItemCost got the item (index, stack, price, link; no count)", cf and (cf.id, cf.count, cf.price, cf.link, cf.n))
check(int(L.eval('#BOUGHT')) == 0, 'D nothing bought by us: the player answers the game')
L.execute('StaticPopup1:Hide(); HAVE[3149] = 100')
r = act('buy', '2', '7002')
check(r[0] is False and r[1] == 'not enough Undermine Real', 'D short of the currency: refused with its name', r)
check(int(L.eval('#CONFIRMS')) == 1, 'D a refused buy calls nothing of the game')
L.execute('HAVE[3149] = 300; ICOUNT[8888] = 0')
r = act('buy', '3', '7003')
check(r[0] is False and r[1] == 'not enough Gold Token', 'D short of an item cost: refused with its name', r)
L.execute('ICOUNT[8888] = 4; MONEY = 100')
r = act('buy', '3', '7003')
check(r[0] is False and r[1] == 'not enough money', 'D the money part counts too', r)
L.execute('MONEY = 100000; ASK = false')
act('qty', '2')
r = act('buy', '3', '7003')
cf = L.eval('CONFIRMS[#CONFIRMS]')
check(r[0] is True and r[1] is None and int(r[2]) == 10, 'D the count path: two purchases of the stack of 5 = 10', r)
check(int(cf.n) == 10 and int(cf.count) == 5, "D the count path hands the game the quantity (10) and the stack (5)", (cf.n, cf.count))
L.execute('ICOUNT[8888] = 3')
act('qty', '2')
r = act('buy', '3', '7003')
check(r[0] is False and r[1] == 'not enough Gold Token', 'D the count path multiplies the costs (2 x 2 > 3)', r)
L.execute('MerchantFrame_ConfirmExtendedItemCost = nil')
r = act('buy', '2', '7002')
check(r[0] is True and int(L.eval('#BOUGHT')) == 1 and int(L.eval('BOUGHT[1].i')) == 2, 'D a client without the function: BuyMerchantItem', r)
r = act('buy', '1', '7001')
check(r[0] is True and int(L.eval('#BOUGHT')) == 2, 'D a money-only item: bought as before', r)

# ---- E: never a pop-up pressed or shown by us; tradein has no bound refusal; no trace
for bad in ('StaticPopup_Show(', 'StaticPopup_OnClick', 'costs more than money'):
    check(bad not in src, 'E the source has no ' + bad)
body = src[src.index('function ACT.tradein('):src.index('function ACT.tradeout(')]
check('bound' not in body.lower(), 'E ACT.tradein has no bound refusal')
check(int(L.eval('#SPY')) == 0, 'E no binding / macro / CVar / window call', [L.eval('SPY[%d]' % i) for i in range(1, int(L.eval('#SPY')) + 1)])
check(int(L.eval('#ERRS')) == 0, 'E no event errors', [L.eval('ERRS[%d]' % i) for i in range(1, int(L.eval('#ERRS')) + 1)])

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

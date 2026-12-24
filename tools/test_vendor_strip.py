"""issue 756 (a player: "hitting repair all in the merchant ui hides the sell all junk button"), the add-on's half, off-device: the REAL
Interact.lua in tools/wowstub.py's strict world, a vendor who repairs, grey items in the bags.
  a  the document after Repair all still says junk, its value and its tap cell; after Sell junk still needsRepair and its cell
  b  the controller's cursor on the button that goes stands on the open tab, never on the other button: a second A runs nothing
  c  an item sold keeps the cursor's place (the ruling of 2026-09-30)
  d  no binding / macro / CVar
    python -B tools/test_vendor_strip.py"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import boot_world  # noqa: E402

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
-- BAG[s] = { id, quality }; DUE = the repair's cost
BAG, DUE, MONEY, REPAIRS, JUNKS = {}, 0, 100000, 0, 0
C_Container = fallback({
    GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerItemID = function(b, s) if b == 0 and BAG[s] then return BAG[s][1] end end,
    GetContainerItemInfo = function(b, s) local x = b == 0 and BAG[s]
        if x then return { itemID = x[1], stackCount = 1, quality = x[2], iconFileID = 100 + s, hasNoValue = false, isLocked = false } end end,
    GetContainerItemLink = function() return nil end,
})
C_Item = fallback({
    GetItemInfo = function(id) return "Item " .. id, "|Hitem:" .. id .. "|h", 0, 1, 1, "Misc", "Junk", 20, "", 1, 50 end,
    GetItemQualityByID = function() return 1 end,
    GetItemInfoInstant = function(id) return id, "Misc", "Junk", "", 1, 15, 0 end,
    GetItemNameByID = function(id) return "Item " .. id end,
})
function GetMoney() return MONEY end
function CanMerchantRepair() return true end
function GetRepairAllCost() return DUE, DUE > 0 end
function RepairAllItems() REPAIRS = REPAIRS + 1; MONEY = MONEY - DUE; DUE = 0 end
function GetMerchantNumItems() return 1 end
function GetMerchantItemID(i) return 7001 end
function GetMerchantItemLink(i) return "|Hitem:7001|h[Water]|h" end
function GetMerchantItemMaxStack(i) return 20 end
function GetNumBuybackItems() return 0 end
C_MerchantFrame = fallback({
    GetItemInfo = function(i) return { name = "Water", texture = 900, price = 10, stackCount = 1, numAvailable = -1, isPurchasable = true,
                                       isUsable = true, hasExtendedCost = false } end,
    SellAllJunkItems = function() JUNKS = JUNKS + 1; for s, x in pairs(BAG) do if x[2] == 0 then BAG[s] = nil end end end,
})
'''

L, errs = boot_world(pre=PRE)
check(not errs, 'the world loads', errs)
IN = L.eval('__IN')
N, ACT = IN.N, IN.ACT
build = L.eval('function() local d = { merchant = __IN.N.mer.collect() }; __IN.N.build(d); return d end')


def vendor():
    L.execute('BAG = { { 11, 0 }, { 12, 1 }, { 13, 0 }, { 14, 1 } }; DUE, MONEY = 500, 100000; __IN.N.sig = nil; fire("MERCHANT_SHOW")')
    build()


# ---- a
vendor()
m = build().merchant
check(m.needsRepair is True and int(m.junk) == 2 and int(m.junkValue) == 100, 'a both are due', (m.needsRepair, m.junk))
check(ACT.repair() is True, 'a Repair all runs')
m = build().merchant
check(not m.needsRepair and int(m.junk) == 2 and int(m.junkValue) == 100, 'a repaired: Sell junk is still in the document', (m.needsRepair, m.junk))
vendor()
check(ACT.junk() is True, 'a Sell junk runs')
m = build().merchant
check(m.needsRepair is True and int(m.junk) == 0, 'a sold: Repair all is still due', (m.needsRepair, m.junk))

# ---- b
for tab in ('buy', 'sell'):
    for mine in ('repair', 'junk'):
        vendor()
        N.tab = tab
        N.cur = mine
        build()
        check(N.cur == mine, 'b the cursor stands on %s (%s tab)' % (mine, tab), N.cur)
        L.execute('REPAIRS, JUNKS = 0, 0; NOW = NOW + 5')
        N.act()
        build()
        ran = (int(L.eval('REPAIRS')), int(L.eval('JUNKS')))
        check(ran == ((1, 0) if mine == 'repair' else (0, 1)), 'b A runs it', ran)
        check(N.cur == 'tab ' + tab, 'b done and gone: the cursor on the open tab', N.cur)
        N.act()
        build()
        check((int(L.eval('REPAIRS')), int(L.eval('JUNKS'))) == ran and N.tab == tab, 'b a second A runs nothing', N.cur)

# ---- c
vendor()
N.tab = 'sell'
build()
N.cur = 'sell 0 2 12'
build()
L.execute('BAG[2] = nil')
build()
check(N.cur == 'sell 0 3 13', 'c an item sold: the next one, in its place', N.cur)

# ---- d
check(int(L.eval('#SPY')) == 0, 'd no binding / macro / CVar / window call', [L.eval('SPY[%d]' % i) for i in range(1, int(L.eval('#SPY')) + 1)])
check(int(L.eval('#ERRS')) == 0, 'd no event errors', [L.eval('ERRS[%d]' % i) for i in range(1, int(L.eval('#ERRS')) + 1)])

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

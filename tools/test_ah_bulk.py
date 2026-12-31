#!/usr/bin/env python3
"""BUYING MANY AT THE AUCTION HOUSE (Interact i210, issue 772: "I need to manually press x to increase purchase amount, where I would like
to just click on a stack (or multiple) and purchase the whole bunch"): X / Y held on a commodity step by ten, then by a hundred; a finger
on a price tier takes everything up to it. Nothing is bought by any of it: no StartCommoditiesPurchase, no ConfirmCommoditiesPurchase.

    python -B tools/test_ah_bulk.py
"""
import sys

from wowstub import boot_world, docs

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
mkwin("AuctionHouseFrame", false); mkwin("StaticPopup1", false)
CreateFrame("Frame", "GamepadPersistentInputLegend", UIParent); CreateFrame("Frame", "GameTooltip", UIParent)
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
KEY = { itemID = 2672, itemLevel = 1, itemSuffix = 0, battlePetSpeciesID = 0 }
-- the meat: 30 at 1 silver, 20 of the player's own, 500 at 2 silver, 1000 at 3
TIERS = { { quantity = 30, unitPrice = 100 }, { quantity = 20, unitPrice = 150, containsOwnerItem = true }, { quantity = 500, unitPrice = 200 },
          { quantity = 1000, unitPrice = 300 } }
BUYS = 0
C_AuctionHouse = fallback({
    IsThrottledMessageSystemReady = function() return true end,
    GetBrowseResults = function() return { { itemKey = KEY, totalQuantity = 1530, minPrice = 100, containsOwnerItem = false } } end,
    HasFullBrowseResults = function() return true end,
    GetItemKeyInfo = function() return { itemName = "Stringy Wolf Meat", iconFileID = 1, quality = 1, isCommodity = true, isEquipment = false, isPet = false } end,
    GetNumCommoditySearchResults = function() return #TIERS end,
    GetCommoditySearchResultInfo = function(_, i) return TIERS[i] end,
    SendBrowseQuery = function() end, SendSearchQuery = function() end, CancelCommoditiesPurchase = function() end,
    StartCommoditiesPurchase = function() BUYS = BUYS + 1 end, ConfirmCommoditiesPurchase = function() BUYS = BUYS + 1 end,
    GetNumOwnedAuctions = function() return 0 end, GetFilterGroups = function() return {} end, IsFavoriteItem = function() return false end,
})
function Frame:SetPropagateKeyboardInput(on) self._prop = on and true or false end
function hwPad(key, down)
    local g = rawget(_G, "WowCompanionInteractGrab")
    local fn = g and g._shown ~= false and g.scripts[down and "OnGamePadButtonDown" or "OnGamePadButtonUp"]
    if not fn then return hwEdge(key, down) end
    g._prop = true
    fn(g, key)
    if g._prop then return hwEdge(key, down) end
    return "frame"
end
'''


def last(L):
    for d in reversed(docs(L, 0, 'interact')):
        if d.get('auction'):
            return d['auction']
    return {}


def qty(L):
    L.execute('advance(0.4)')
    return int(last(L).get('qty') or 0)


def world():
    L, errs = boot_world(pre=PRE)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    L.execute('AuctionHouseFrame:Show(); fire("AUCTION_HOUSE_SHOW"); advance(1)')
    L.execute('__IN.ACT.ahsearch(); fire("AUCTION_HOUSE_BROWSE_RESULTS_UPDATED"); advance(1)')
    return L, errs


def hold(L, key, s):
    L.eval('hwPad')(key, True)
    L.execute('advance(%f)' % s)
    L.eval('hwPad')(key, False)


def tier(L, k):
    slot = L.eval('WowCompanion.pad.slotFor')
    L.eval('hwTap')("iqty", slot("iqty", "qty %d" % k))
    L.eval('hwTap')("iact", slot("iact", "ahlist"))


W, errs = world()
au = last(W)
check(len(au.get('results') or []) == 1 or au.get('item'), "the auction house is open with the meat among the results", au)
W.execute('RES = { __IN.ACT.ahres("1") }; fire("COMMODITY_SEARCH_RESULTS_UPDATED", 2672); advance(1)')
au = last(W)
check((au.get('item') or {}).get('commodity') and (au['item']).get('tier') == 1 and len(au['item']['rows']) == 4,
      "the meat's price tiers are up, and the app is told a finger may choose one", au.get('item'))
check(qty(W) == 1, "it starts at one", qty(W))
hold(W, "PAD3", 0.1)
check(qty(W) == 2, "X pressed: one more, as before", qty(W))
hold(W, "PAD3", 1.6)
q = qty(W)
check(q > 30 and (q - 3) % 10 == 0, "X held: tens after half a second", q)
W.execute('advance(2)')
check(qty(W) == q, "let go: it stays", qty(W))
hold(W, "PAD4", 1.0)
check(qty(W) < q - 10, "Y held: down by tens", qty(W))
hold(W, "PAD4", 6.0)
check(qty(W) == 1, "never below one", qty(W))
hold(W, "PAD3", 12.0)
check(qty(W) == 1530, "X held long: by hundreds, never past what the others sell", qty(W))
tier(W, 1)
check(qty(W) == 30, "a finger on the cheapest price: all 30", qty(W))
tier(W, 3)
check(qty(W) == 530, "on the third row: everything up to it, your own 20 left out", qty(W))
n = qty(W)
W.eval('hwTap')("iact", W.eval('WowCompanion.pad.slotFor')("iact", "ahlist"))
check(qty(W) == n, "no row named: nothing changes", qty(W))
check(int(W.eval('BUYS')) == 0, "nothing was bought or armed by any of it", W.eval('BUYS'))

# i211: the game's tiers out of order (the player's picture: 3s 24c, 3s 83c, 3s 25c)
W.execute('TIERS = { { quantity = 192, unitPrice = 324 }, { quantity = 1910, unitPrice = 383 }, { quantity = 33, unitPrice = 325 }, { quantity = 5, unitPrice = 300, containsOwnerItem = true } }')
W.execute('fire("COMMODITY_SEARCH_RESULTS_UPDATED", 2672); advance(1)')
rows = last(W)['item']['rows']
check([int(r['price']) for r in rows] == [300, 324, 325, 383] and [int(r['i']) for r in rows] == [1, 2, 3, 4], "the tiers by price, numbered as shown", rows)
tier(W, 3)
check(qty(W) == 225, "a finger on the third row: the 192 and the 33, not the dear 1910", qty(W))
# a purchase: the tiers asked for again, one again, said
W.execute('ASKED = 0; C_AuctionHouse.SendSearchQuery = function() ASKED = ASKED + 1 end')
W.execute('GetMoney = function() return 10000000 end')
W.execute('__IN.ACT.ahbuy(); fire("COMMODITY_PRICE_UPDATED", 324, 72933); __IN.ACT.ahbuy()')
check(int(W.eval('BUYS')) == 2 and int(W.eval('ASKED')) == 0, "Buy Now and its confirm: the game's two calls", (W.eval('BUYS'), W.eval('ASKED')))
W.execute('fire("COMMODITY_PURCHASE_SUCCEEDED"); advance(0.5)')
au = last(W)
check(int(W.eval('ASKED')) == 1 and int(au.get('qty')) == 1 and (au.get('buyMsg') or {}).get('words') == 'Bought' and not au.get('buy'),
      "bought: the list asked for again, the quantity at one", (W.eval('ASKED'), au.get('qty'), au.get('buyMsg')))
# the throttle busy at that moment: asked once it is ready
W.execute('READY = false; C_AuctionHouse.IsThrottledMessageSystemReady = function() return READY end')
W.execute('fire("COMMODITY_PURCHASE_SUCCEEDED"); advance(0.5)')
check(int(W.eval('ASKED')) == 1, "the auction house busy: not asked yet", W.eval('ASKED'))
W.execute('READY = true; fire("AUCTION_HOUSE_THROTTLED_SYSTEM_READY"); advance(0.5)')
check(int(W.eval('ASKED')) == 2, "asked as soon as it is ready", W.eval('ASKED'))

# i211: opened right after a window that used up the rows (issue 772: "the game gave this no tap cell")
L, errs2 = boot_world(pre=PRE)
L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
L.execute("""local p = WowCompanion.pad
for _, ns in ipairs({ "iact", "ibuy", "ipick" }) do
    for k = 1, 40 do p.slotFor(ns, "old " .. k) end
    local keep = {}
    for key in pairs(p.ns[ns].byKey) do if not key:match("^old") then keep[key] = true end end
    p.retain(ns, keep)
end""")
L.execute('AuctionHouseFrame:Show(); fire("AUCTION_HOUSE_SHOW"); __IN.ACT.ahsearch(); fire("AUCTION_HOUSE_BROWSE_RESULTS_UPDATED"); advance(1)')
au = last(L)
act = au['act']
check(au['results'][0].get('slot') is None, "the rows are resting: a result has no cell of its own", au['results'][0])
check(0 <= int(act.get('rowCell', -1)) < 40 and 0 <= int(act.get('doCell', -1)) < 40, "the two shared cells are there", act)
none = [k for k in ('browse', 'sell', 'owned', 'back', 'buy', 'less', 'more', 'reset', 'favs', 'search', 'edit_text', 'filters_on', 'filters_off') if act.get(k) is None]
check(not none and int(act['search']) == 109, "every button can be pressed: its cell or its number", (none, act))


def numbered(n, cmd):
    slot = L.eval('WowCompanion.pad.slotFor')
    L.eval('hwTap')("iqty", slot("iqty", "qty %d" % n))
    L.eval('hwTap')("isell", slot("isell", cmd))
    L.execute('advance(0.5)')


L.execute('SEARCHED = 0; C_AuctionHouse.SendBrowseQuery = function() SEARCHED = SEARCHED + 1 end')
numbered(int(act['search']) - 100, 'ahdo')
check(int(L.eval('SEARCHED')) == 1, "Search by its number searches, once", L.eval('SEARCHED'))
L.execute('fire("AUCTION_HOUSE_BROWSE_RESULTS_UPDATED"); advance(0.5)')
numbered(1, 'ahpick')
L.execute('fire("COMMODITY_SEARCH_RESULTS_UPDATED", 2672); advance(0.5)')
check((last(L).get('item') or {}).get('commodity'), "the first result by its number opens", last(L).get('item'))
numbered(3, 'ahpick')
check(qty(L) == 530, "with the item open the same cell is a price tier", qty(L))
n = int(L.eval('BUYS'))
L.eval('hwTap')("isell", L.eval('WowCompanion.pad.slotFor')("isell", "ahdo"))
L.execute('advance(4)')
check(int(L.eval('BUYS')) == n and last(L).get('item'), "no number named: nothing happens")
numbered(int(act['back']) - 100 if int(act['back']) > 100 else 4, 'ahdo')
check(not last(L).get('item'), "Back by its number: the results again")
cmds = [L.eval('__IN.AH and __IN.AH.CMDS[%d]' % k) for k in range(1, 41)] if L.eval('__IN.AH ~= nil') else []
if cmds:
    check(len(set(cmds)) == 40 and None not in cmds, "forty numbers, forty commands", cmds)

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

-- i201 (issue 733, the owner's pick 12-19 "Quick bugs"; the player: "doesnt show components bag"): the mail attachment chooser
-- (MAIL.bags) lists the backpack, bags 1-4 AND the reagent bag when this client's Enum.BagIndex.ReagentBag is a number above 4 (Bags.lua's
-- PLAYER_BAGS rule); a client without the enum (5+ = the bank) still lists 0-4 only. The vendor's sell guard (ACT.sell) takes the reagent
-- bag too, never a bank bag.
local ACT, MAIL = __ACT, __MAIL
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- the player's bags: two items in the backpack, one in bag 4, one in the reagent bag (5), one in a bank bag (6, must never show)
local BAGS = {
    [0] = { [1] = { id = 101, name = "Linen Cloth" }, [2] = { id = 102, name = "Hearthstone", bound = true } },
    [4] = { [3] = { id = 104, name = "Silk Cloth" } },
    [5] = { [1] = { id = 105, name = "Peacebloom" } },
    [6] = { [1] = { id = 106, name = "Bank Thing" } },
}
C_Container.GetContainerNumSlots = function(bag) return BAGS[bag] and 16 or 0 end
C_Container.GetContainerItemInfo = function(bag, s)
    local it = BAGS[bag] and BAGS[bag][s]
    if it then return { itemID = it.id, iconFileID = 133, stackCount = 1, quality = 1, hyperlink = "|cff|Hitem:" .. it.id .. "|h[" .. it.name .. "]|h|r",
                        isBound = it.bound } end
end
local function listed(list)
    local by = {}
    for _, e in ipairs(list) do by[e.bag .. ":" .. e.s] = e end
    return by
end

-- 1. a client WITHOUT the reagent bag enum: 0-4 only (as before)
Enum = { BagIndex = {} }
local l = MAIL.bags()
local by = listed(l)
chk("no enum: backpack + bag 4 listed", by["0:1"] and by["0:2"] and by["4:3"] and true, #l)
chk("no enum: no bag 5, no bank bag", by["5:1"] == nil and by["6:1"] == nil and #l == 3, #l)

-- 2. this client: Enum.BagIndex.ReagentBag = 5
Enum = { BagIndex = { ReagentBag = 5 } }
l = MAIL.bags()
by = listed(l)
chk("reagent bag listed in the mail chooser", by["5:1"] ~= nil and by["5:1"].id == 105 and by["5:1"].name == "Peacebloom")
chk("listed after bag 4 (the Bags room's order)", l[#l] and l[#l].bag == 5, l[#l] and l[#l].bag)
chk("the bank bag never", by["6:1"] == nil and #l == 4, #l)
chk("soulbound still marked", by["0:2"] and by["0:2"].bound == true)

-- 3. an enum that says 4 or less (or not a number) adds nothing
Enum = { BagIndex = { ReagentBag = 3 } }
chk("an enum of 3 adds nothing", #MAIL.bags() == 3)
Enum = { BagIndex = { ReagentBag = "5" } }
chk("a non-number enum adds nothing", #MAIL.bags() == 3)

-- 4. the vendor's sell guard: the reagent bag is carried, a bank bag is not
Enum = { BagIndex = { ReagentBag = 5 } }
local ok, why = ACT.sell("5", "1", "105")
chk("sell from the reagent bag passes the carried-bag guard", why ~= "not a carried bag", why)
ok, why = ACT.sell("6", "1", "106")
chk("sell from a bank bag still refused", ok == false and why == "not a carried bag", why)
Enum = { BagIndex = {} }
ok, why = ACT.sell("5", "1", "105")
chk("no enum: bag 5 refused (the bank on that client)", ok == false and why == "not a carried bag", why)

return table.concat(out, "\n")

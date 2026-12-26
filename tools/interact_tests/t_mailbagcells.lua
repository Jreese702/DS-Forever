-- i209 (issue 763, a player: "UI to add items to a mail is bugged - grayed items block the cursor and some are unresponsive to the touch"):
-- a bag list's items each took a column of the 40 on ibuy, the greyed ones too, so with full bags the last ones had none; and Left / Right
-- stopped at a greyed item. Now greyed items ask for none, the ones past ibuy go to ipick / isell (xr / xc, never `slot`), and the cursor
-- steps over greyed cells. The pad is TapPad's own slotFor / retain.
local N, ACT, ON, build, MAIL = __N, __ACT, __ON, __build, __MAIL
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end
local src
for _, p in ipairs({ "../companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua",
                     "companion/app/src/main/assets/companion/addons/WowCompanion/TapPad.lua" }) do
    local f = io.open(p, "r"); if f then src = f:read("a"); f:close(); break end
end
local cols, rest = tonumber(src:match("\nlocal COLS = (%d+)")), tonumber(src:match("\nlocal QUARANTINE = (%d+)"))
local realPad = {}
load("local pad, COLS, QUARANTINE = ...\n" .. src:match("(function pad%.slotFor.-\nend)\n") .. "\n" .. src:match("(function pad%.retain.-\nend)\n"))(realPad, cols, rest)
realPad.ns = {}
WowCompanion.pad.slotFor, WowCompanion.pad.retain, WowCompanion.pad.ns = realPad.slotFor, realPad.retain, realPad.ns
GAME.t = 1000

-- a backpack of 16 and four bags of 18 = 88 items; every third one soulbound, two of the rest locked
local SIZE = { [0] = 16, 18, 18, 18, 18 }
local function idOf(b, s) return 1000 * (b + 1) + s end
local LOCKED = { [idOf(1, 1)] = true, [idOf(4, 17)] = true }
local BOUND_EVERY = 3
C_Container = setmetatable({
    GetContainerNumSlots = function(b) return SIZE[b] or 0 end,
    GetContainerItemInfo = function(b, s)
        if not SIZE[b] or s > SIZE[b] then return nil end
        local id = idOf(b, s)
        return { itemID = id, stackCount = 1, quality = 1, iconFileID = 1, isLocked = LOCKED[id] or false,
                 isBound = BOUND_EVERY > 0 and s % BOUND_EVERY == 0, hyperlink = "|cff|Hitem:" .. id .. "|h[Item " .. id .. "]|h|r" }
    end,
}, { __index = function() return function() end end })
function GetInboxNumItems() return 0 end
N.mode, N.holding, N.stale, N.fight, N.frameSeen = true, true, nil, nil, true
local function tick(s) GAME.t = GAME.t + (s or 1); return build() end
ON.MAIL_SHOW(); tick()
MAIL.tab = "send"; MAIL.pick = true

local function count(d)
    local r = { free = 0, first = 0, second = 0, none = 0, greyCell = 0, keys = {}, dup = 0 }
    for _, b in ipairs(d.mail.send.bags) do
        local grey = b.bound or b.locked
        if grey then
            if b.slot or b.xc then r.greyCell = r.greyCell + 1 end
        else
            r.free = r.free + 1
            local row, c = b.slot and "ibuy" or b.xr, b.slot or b.xc
            if b.slot then r.first = r.first + 1 elseif b.xc then r.second = r.second + 1 else r.none = r.none + 1 end
            if c then
                local k = row .. c
                if r.keys[k] then r.dup = r.dup + 1 end
                r.keys[k] = true
                -- the column names this very item on its row
                if realPad.ns[row].byCol[c] ~= "mailattach " .. b.bag .. " " .. b.s .. " " .. b.id then r.dup = r.dup + 1 end
            end
        end
    end
    return r
end
local d = tick()
chk("88 items listed", #d.mail.send.bags == 88, #d.mail.send.bags)
local r = count(d)
chk("more than one row of items can be mailed", r.free > 40, r.free)
chk("every one of them has a tap", r.none == 0, r.none)
chk("... 40 on the first row, the rest on a second", r.first == 40 and r.second == r.free - 40, r.first .. " " .. r.second)
chk("... no two the same, each the item's own", r.dup == 0, r.dup)
chk("a greyed item takes none", r.greyCell == 0, r.greyCell)
local a = d.mail.act
chk("the window's own buttons have theirs", a.send and a.unpick and a.edit_to and a.tabInbox ~= nil)

-- nothing bound: 86 of 88 can be mailed
MAIL.pick = false; tick(); tick(40); MAIL.pick = true
BOUND_EVERY = 0
r = count(tick())
chk("86 items that can go: a tap each", r.free == 86 and r.none == 0 and r.dup == 0, r.free .. " " .. r.none .. " " .. r.dup)

-- the first row resting (a busy auction house just before)
MAIL.pick = false; tick(); MAIL.pick = true; BOUND_EVERY = 3
r = count(tick())
chk("the first row resting: the second rows take them", r.first == 0 and r.second > 0 and r.dup == 0, r.first .. " " .. r.second)
MAIL.pick = false; tick(); tick(40); MAIL.pick = true
d = tick()

-- the cursor: Right / Left step over the greyed ones, and stop at the row's ends
local function at(k) local b = d.mail.send.bags[k]; return "mailattach " .. b.bag .. " " .. b.s .. " " .. b.id end
N.cur = at(1); N.move("right"); N.move("right")
chk("Right over a greyed item (2 -> 4)", N.cur == at(4), N.cur)
N.move("left")
chk("Left back over it", N.cur == at(2), N.cur)
N.cur = at(8); N.move("right")
chk("Right stops at the row's end", N.cur == at(8), N.cur)
N.cur = at(17 + 0); d = tick()
out[#out + 1] = "INFO item 17 greyed: " .. tostring(d.mail.send.bags[17].locked)
N.cur = at(18); N.move("left")
chk("Left with only a greyed item before the row's end: stays", N.cur == at(18), N.cur)
return table.concat(out, "\n")

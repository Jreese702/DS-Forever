-- i199 (issue 713; the owner's pick 12-17: "713 enchant the other player's slot"): while a spell waits for its target in a trade, the
-- partner's "Will not be traded" slot is a cursor stop whose A is a SECURE CLICK of the game's own slot button (the new named
-- WowCompanionTradeEnchant, bound through PAD1) and whose touch cell is itrain col 3, aimed the same way. B stops the pick (the
-- document's `stop` moves: the app taps Bags' /stopspelltarget), never the trade; your own slots / bags refuse while it waits. The WCINT
-- log (cap probe "trade") carries no names. Never a CVar, binding call or macro from the add-on's code.
local N, ACT, ON, build = __N, __ACT, __ON, __build
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

-- the game's trade, as far as the test needs it (t_trade.lua's, with the sixth return: the enchant waiting in a slot)
TRADE = { p = {}, t = {}, pm = 0, tm = 0 }
GAME.bags = { { id = 2589, name = "Linen Cloth", n = 20 } }
function GetTradePlayerItemInfo(k) local it = TRADE.p[k]; if it then return it.name, 134, it.n, 1, true, it.enc end end
function GetTradeTargetItemInfo(k) local it = TRADE.t[k]; if it then return it.name, 135, it.n, 3, true, it.enc end end
function GetTradePlayerItemLink(k) return nil end
function GetTradeTargetItemLink(k) return nil end
CLICKS = 0
function ClickTradeButton(k) CLICKS = CLICKS + 1 end
function ClickTargetTradeButton(k) CLICKS = CLICKS + 1 end
function GetPlayerTradeMoney() return TRADE.pm end
function GetTargetTradeMoney() return TRADE.tm end
function UnitName(u) if u == "NPC" then return "Brannoc" end return "Me" end
function UnitLevel(u) return 12 end
function UnitClass(u) return "Warrior", "WARRIOR" end
-- the waiting spell
TGT, ENCH = false, true
SpellIsTargeting = function() return TGT end
-- what the waiting spell can land on: an item (SCT / SCTI) or not (a ground-target or unit-target spell)
SCT, SCTI = true, false
SpellCanTargetItem = function() return SCT end
SpellCanTargetItemID = function() return SCTI end
C_Spell = { TargetSpellIsEnchanting = function() return ENCH end }
local SLOT7 = { name = "the game's TradeRecipientItem7ItemButton" }
rawset(_G, "TradeRecipientItem7ItemButton", SLOT7)
rawset(_G, "WowCompanionTradeAccept", { name = "accept" })
-- secure buttons record their attributes and hooks; a named one is a global, as the game makes it
local function newButton(name)
    local b = { a = {}, hooks = {} }
    b.SetAttribute = function(self, k, v) self.a[k] = v end
    b.RegisterForClicks = function() end
    b.HookScript = function(self, ev, fn) self.hooks[ev] = fn end
    if name then rawset(_G, name, b) end
    return b
end
CreateFrame = function(_, name) return newButton(name) end
InCombatLockdown = function() return FIGHT == true end

local function probes()
    local r = {}
    for _, m in ipairs(SENT) do if type(m) == "table" and m.type == "cap" and m.probe == "trade" then r[#r + 1] = m end end
    return r
end
local function lastProbe() local p = probes(); return p[#p] end

-- (a) the itrain row has the fourth cell
local SR = SECROWS.itrain
chk("(a) the itrain row has 10 cells (col 3: the partner's seventh slot; i203: from col 4 on)", SR and SR.n == 10, SR and SR.n)
local CELL = newButton()
if SR then SR.init(CELL, 3) end
chk("the seventh-slot cell starts with no action", CELL.a.type == nil)

-- the trade opens; the partner puts an item in the "Will not be traded" slot
local n0 = #probes()
ON.TRADE_SHOW()
chk("(i) TRADE_SHOW sends a trade probe (show)", #probes() == n0 + 1 and lastProbe().t.ev == "show", lastProbe() and lastProbe().t.ev)
TRADE.t[7] = { name = "Iron Sword", n = 1 }
local d = build()
local td = d.trade
-- (b) nothing waits: nothing armed
chk("(b) no spell waits: no tgt, no e7", td and td.tgt == nil and td.e7 == nil, td and tostring(td.tgt))
chk("(b) ... the cell has no action", CELL.a.type == nil)
chk("(b) ... the stop count starts at 0", td.stop == 0, td.stop)
pcall(N.build, d)
chk("(b) ... A is no binding (petA nil), B the trade's Cancel", N.petA == nil and N.petB == "WowCompanionTradeCancel", tostring(N.petA) .. " " .. tostring(N.petB))

-- (b2) a spell waits for a target that is no item (ground / unit): nothing armed, your own slots still work, B still Cancel
TGT, SCT, SCTI = true, false, false
d = build(); td = d.trade
chk("(b2) a non-item pick: no tgt, no e7", td.tgt == nil and td.e7 == nil, tostring(td.tgt) .. " " .. tostring(td.e7))
chk("(b2) ... the cell has no action", CELL.a.type == nil, CELL.a.type)
N.cur = "tslot p 1"
pcall(N.build, d)
chk("(b2) ... no jump, A no binding, B the trade's Cancel", N.cur == "tslot p 1" and N.petA == nil and N.petB == "WowCompanionTradeCancel",
    tostring(N.cur) .. " " .. tostring(N.petA) .. " " .. tostring(N.petB))
local okb2, whyb2 = ACT.tradeout("1")
chk("(b2) ... your own slots do not refuse with Stop the spell first", whyb2 ~= "Stop the spell first", whyb2)
-- SpellCanTargetItemID alone is an item pick too
SCTI = true
chk("(b2) SpellCanTargetItemID true: tgt", build().trade.tgt == "ench")
SCT, SCTI = true, false
TGT = false
build()

-- (c) an enchant waits for its target
TGT = true
d = build(); td = d.trade
chk("(c) a spell waits: tgt ench, e7", td.tgt == "ench" and td.e7 == true, tostring(td.tgt) .. " " .. tostring(td.e7))
chk("(c) the touch cell clicks the game's own slot button", CELL.a.type == "click" and CELL.a.clickbutton == SLOT7, CELL.a.type)
local E = rawget(_G, "WowCompanionTradeEnchant")
chk("(c) the named WowCompanionTradeEnchant clicks it too", E and E.a.type == "click" and E.a.clickbutton == SLOT7)
local tg = lastProbe()
chk("(c) the pick's start is logged (tgt on, t7, armed)", tg and tg.t.ev == "tgt" and tg.t.on == true and tg.t.t7 == true and tg.t.armed == true)
ENCH = false
chk("a spell that is no enchant: tgt use", build().trade.tgt == "use")
ENCH = true

-- (d) the nav build: the cursor jumps to their seventh slot; A is the enchant button, B ours, X still Trade
N.cur = "tslot p 1"
pcall(N.build, d)
chk("(d) the cursor jumps to their seventh slot", N.cur == "tslot t 7", N.cur)
chk("(d) A = WowCompanionTradeEnchant", N.petA == "WowCompanionTradeEnchant", N.petA)
chk("(d) B is not the trade's Cancel (it stops the pick)", N.petB == nil, N.petB)
chk("(d) X stays the trade's Trade", N.petX == "WowCompanionTradeAccept", N.petX)
-- the cursor moved off by the player: no jump back, A no longer the enchant button
N.cur = "tslot p 2"
pcall(N.build, build())
chk("no second jump while the same pick waits", N.cur == "tslot p 2", N.cur)
chk("off the seventh slot: A is not the enchant button", N.petA == nil, N.petA)
N.cur = "tslot t 7"
pcall(N.build, build())

-- (g) your own items refuse while it waits; the game is never called
local ok, why = ACT.tradein("0", "1", "2589")
chk("(g) tradein while a spell waits: Stop the spell first", ok == false and why == "Stop the spell first", why)
ok, why = ACT.tradeout("1")
chk("(g) tradeout too", ok == false and why == "Stop the spell first", why)
ok, why = ACT.tradeench("bag", "0", "1", "2589")
chk("(g) tradeench too", ok == false and why == "Stop the spell first", why)
chk("(g) no trade click from our code", CLICKS == 0, CLICKS)

-- (h) the touch cell's click is logged
SR.onClick(3)
local h = lastProbe()
chk("(h) the cell's click: an act ench7 via touch", h and h.t.ev == "act" and h.t.c == "ench7" and h.t.via == "touch",
    h and (tostring(h.t.c) .. " " .. tostring(h.t.via)))
chk("(h) ... and no trade click from our code", CLICKS == 0)
-- the named button's PostClick (the binding click of A), once per press
local np = #probes()
if E and E.hooks.PostClick then E.hooks.PostClick(E, "LeftButton", true); E.hooks.PostClick(E, "LeftButton", false) end
chk("A's binding click: one act ench7 via a per press", #probes() == np + 1 and lastProbe().t.via == "a", #probes() - np)

-- (f) B while it waits: the stop count moves, the trade stays
local s0 = build().trade.stop
N.back()
d = build()
chk("(f) B: stop goes up by 1", d.trade and d.trade.stop == s0 + 1, d.trade and d.trade.stop)
chk("(f) ... the trade is still open", d.trade ~= nil)

-- (j) a fight: the attributes stay as they were
FIGHT = true
TGT = false
build()
chk("(j) in a fight the aim is left alone", CELL.a.type == "click" and E.a.type == "click")
FIGHT = false

-- (e) the pick ended: disarmed, A no binding
d = build()
chk("(e) the pick ended: no tgt, no e7, the cell cleared", d.trade.tgt == nil and d.trade.e7 == nil and CELL.a.type == nil and E.a.type == nil)
pcall(N.build, d)
chk("(e) ... A no binding, B the Cancel again", N.petA == nil and N.petB == "WowCompanionTradeCancel", tostring(N.petA) .. " " .. tostring(N.petB))
-- (e) their slot empty while a spell waits: nothing armed
TGT = true
TRADE.t[7] = nil
d = build()
chk("(e) their seventh slot empty: tgt but no e7, cell cleared", d.trade.tgt == "ench" and d.trade.e7 == nil and CELL.a.type == nil)
pcall(N.build, d)
chk("(e) ... A no binding", N.petA == nil, N.petA)
-- an A that reaches the frame on their slot with nothing armed: logged, nothing called
TRADE.t[7] = { name = "Iron Sword", n = 1, enc = "Crusader" }
TGT = false
d = build()
chk("an enchant waiting in their slot: theirs[7].enc", d.trade.theirs[7].enc == true)

-- (l) i200, the receiver's side. A game dialog shown while the trade is open: its NAME only, never its text
local nl = #probes()
N.trd.askLog("TRADE_POTENTIAL_BIND_ENCHANT")
local l1 = lastProbe()
chk("(l) a dialog during the trade: an ask line with its name", #probes() == nl + 1 and l1.t.ev == "ask"
    and l1.t.ask == "TRADE_POTENTIAL_BIND_ENCHANT" and tonumber(l1.v:match("^i(%d+)")) >= 208, l1 and tostring(l1.t.ask))
nl = #probes()
N.trd.askLog("Are you sure you want Iron Sword?"); N.trd.askLog(nil); N.trd.askLog({})
chk("(l) ... anything that is not a constant name is never logged", #probes() == nl, #probes() - nl)
-- the game's trade warnings, listen-only: a flag argument only, never a link or an enchant name
chk("(l) the three events are in ON", type(ON.TRADE_POTENTIAL_BIND_ENCHANT) == "function"
    and type(ON.TRADE_POTENTIAL_REMOVE_TRANSMOG) == "function" and type(ON.TRADE_REPLACE_ENCHANT) == "function")
local c0 = CLICKS
ON.TRADE_POTENTIAL_BIND_ENCHANT(true)
local g = lastProbe()
chk("(l) TRADE_POTENTIAL_BIND_ENCHANT: game c=bind on=true", g.t.ev == "game" and g.t.c == "bind" and g.t.on == true, g.t.c)
ON.TRADE_POTENTIAL_REMOVE_TRANSMOG("|cff1eff00|Hitem:1|h[Iron Sword]|h|r", 7)
g = lastProbe()
chk("(l) TRADE_POTENTIAL_REMOVE_TRANSMOG: c=xmog, the link left out", g.t.ev == "game" and g.t.c == "xmog" and g.t.on == nil, tostring(g.t.on))
ON.TRADE_REPLACE_ENCHANT("Crusader", "Fiery Weapon")
g = lastProbe()
chk("(l) TRADE_REPLACE_ENCHANT: c=replace, the enchant names left out", g.t.ev == "game" and g.t.c == "replace" and g.t.on == nil, tostring(g.t.on))
chk("(l) ... nothing called from the events", CLICKS == c0, CLICKS - c0)
-- the receiver's tradepick through the dispatcher (/wci, as the pad's navRun): the act line carries the slot (k)
local WCI = SlashCmdList and SlashCmdList.WCI
chk("(l) the /wci dispatcher is there", type(WCI) == "function")
nl = #probes()
if type(WCI) == "function" then WCI("tradepick 7") end
local pk
for i = nl + 1, #probes() do local m = probes()[i]; if m.t.ev == "act" and m.t.c == "tradepick" then pk = m end end
chk("(l) tradepick 7: an act line with k=7, ok", pk and pk.t.k == 7 and pk.t.ok == true, pk and tostring(pk.t.k))
chk("(l) ... the slot-7 list is open", N.trd.pick7 == true)
-- while the list is open: how long the room took (ms) and the list's size (len), first and then only a new worst
CLOCK = 100
debugprofilestop = function() CLOCK = CLOCK + 7; return CLOCK end
local function collects(from) local r = {}; for i = from + 1, #probes() do if probes()[i].t.ev == "collect" then r[#r + 1] = probes()[i] end end; return r end
nl = #probes()
d = build()
local cl = collects(nl)
chk("(l) the list open: one collect line (ms, len, first)", #cl == 1 and cl[1].t.ms == 7 and cl[1].t.len == #d.trade.enchant and cl[1].t.first == true,
    cl[1] and (tostring(cl[1].t.ms) .. " " .. tostring(cl[1].t.len)))
nl = #probes()
build()
chk("(l) ... the next document as fast: no line", #collects(nl) == 0, #collects(nl))
debugprofilestop = function() CLOCK = CLOCK + 60; return CLOCK end
nl = #probes()
build()
cl = collects(nl)
chk("(l) ... a new worst by 20 ms or more: one more line (not first)", #cl == 1 and cl[1].t.ms == 60 and cl[1].t.first == nil, #cl)
nl = #probes()
if type(WCI) == "function" then WCI("tradeench off") end
local off
for i = nl + 1, #probes() do local m = probes()[i]; if m.t.ev == "act" and m.t.c == "tradeench" then off = m end end
chk("(l) tradeench off: an act line a=off", off and off.t.a == "off" and off.t.k == nil, off and tostring(off.t.a))
nl = #probes()
build()
chk("(l) the list closed: no collect line", #collects(nl) == 0, #collects(nl))
debugprofilestop = nil
nl = #probes()
if type(WCI) == "function" then WCI("tradepick 9") end
pk = nil
for i = nl + 1, #probes() do local m = probes()[i]; if m.t.ev == "act" and m.t.c == "tradepick" then pk = m end end
chk("(l) a slot out of range: no k", pk and pk.t.k == nil, pk and tostring(pk.t.k))
N.trd.pick7 = nil

-- (i) accept and close each logged; no names anywhere in the log
n0 = #probes()
ON.TRADE_ACCEPT_UPDATE("1", "0")
local a = lastProbe()
chk("(i) TRADE_ACCEPT_UPDATE: an accept line (p 1, t 0)", #probes() == n0 + 1 and a.t.ev == "accept" and a.t.p == 1 and a.t.t == 0)
ON.TRADE_CLOSED()
local c = lastProbe()
chk("(i) TRADE_CLOSED: a closed line, the enchant click remembered", c.t.ev == "closed" and c.t.e7 == true and c.v:match("^i%d+$") ~= nil)
chk("closed: the cells back to no action", CELL.a.type == nil and E.a.type == nil)
local leak = nil
for _, m in ipairs(probes()) do
    for k, v in pairs(m.t) do
        if type(v) == "string" and (v:find("Brannoc") or v:find("Iron Sword") or v:find("Crusader") or v:find("Fiery") or v:find("Linen") or v:find("Hitem")) then leak = k end
        if type(v) == "table" then leak = k end
    end
end
chk("(i) no probe carries a name (partner, item, enchant) or a table", leak == nil, leak)

-- (k) the code writes no CVar, binding or macro
local fh = io.open("companion/app/src/main/assets/companion/addons/WowCompanionInteract/Interact.lua", "r")
local src = fh and fh:read("*a") or ""
if fh then fh:close() end
chk("(k) the source was read", #src > 1000)
chk("(l) the census's StaticPopup_Show post-hook logs the name in a trade", src:find("pcall(censusAdd, \"d:\", which)\n            pcall(N.trd.askLog, which)", 1, true) ~= nil)
chk("(k) no SetCVar / SetBinding( / CreateMacro / EditMacro", not (src:find("SetCVar", 1, true) or src:find("SetBinding(", 1, true)
    or src:find("CreateMacro", 1, true) or src:find("EditMacro", 1, true)))
return table.concat(out, "\n")

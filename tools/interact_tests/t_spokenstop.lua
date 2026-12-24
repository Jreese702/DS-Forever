-- Our stop of Spoken's voice (N.spk.stop). Spoken 3.13.2 (VoiceOver.lua) looks at the open quest every 0.1 s, reads a page once it has
-- stood 0.4 s, and reads a page that closed before that at its next look with no quest open: after our stop. Modelled here on a clock.
local N, ACT, ON = __N, __ACT, __ON
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
GAME.t = 5000
local timers = {}
C_Timer.After = function(s, fn) timers[#timers + 1] = { at = GAME.t + s, fn = fn } end
local Q = { id = 0, title = "" }                -- the game's open quest
local V = { page = nil, age = 0, playing = nil, stops = 0, log = {} }
Spoken = { StopAll = function() V.playing = nil; V.stops = V.stops + 1 end }
local function read(id) V.playing = id; V.log[#V.log + 1] = id end
local function poll()
    if V.page and Q.id ~= V.page then read(V.page); V.page = nil
    elseif V.page then V.age = V.age + 0.1; if V.age >= 0.4 then read(V.page); V.page = nil end end
end
local nextPoll = GAME.t + 0.1
local function wait(s)
    local stop = GAME.t + s
    while GAME.t < stop - 1e-6 do
        GAME.t = GAME.t + 0.01
        if GAME.t >= nextPoll - 1e-6 then nextPoll = nextPoll + 0.1; poll() end
        for i = #timers, 1, -1 do local w = timers[i]; if w.at <= GAME.t + 1e-6 then table.remove(timers, i); w.fn() end end
    end
end
GetQuestID = function() return Q.id end
GetTitleText = function() return Q.title end
GetQuestText = function() return "Words." end
QuestGetAutoAccept = function() return false end
local FM = { __index = { IsShown = function(s) return s.shown end, IsVisible = function(s) return s.shown end, GetAlpha = function() return 1 end,
    SetAlpha = function() end, HookScript = function() end, GetRect = function() return 0, 0, 100, 100 end, GetEffectiveScale = function() return 1 end,
    GetChildren = function() end, GetRegions = function() end, GetParent = function() end } }
rawset(_G, "QuestFrame", setmetatable({ shown = false }, FM))
rawset(_G, "GossipFrame", setmetatable({ shown = false }, FM))
rawset(_G, "MerchantFrame", setmetatable({ shown = false }, FM))
local function open(id) QuestFrame.shown, Q.id, Q.title = true, id, "Quest " .. id; V.page, V.age = id, 0; ON.QUEST_DETAIL() end
local function gone() QuestFrame.shown, Q.id, Q.title = false, 0, ""; ON.QUEST_FINISHED() end
CloseQuest, DeclineQuest = gone, gone
local lag = 0
AcceptQuest = function() C_Timer.After(lag, gone) end
CloseMerchant = function() MerchantFrame.shown = false; ON.MERCHANT_CLOSED() end
__LOOT.qfLogFull = function() return false end
__LOOT.freeGeneral = function() return 5 end
local function fresh(close, accept) wait(3); V.page, V.playing, V.log, V.stops = nil, nil, {}, 0; N.spk.close, N.spk.accept = close, accept end

-- closed / declined before the voice began
for _, how in ipairs({ "close", "decline 11" }) do
    for _, after in ipairs({ 0.03, 0.2, 0.37 }) do
        fresh(true, false); open(11); wait(after)
        local ok = ACT[how:match("^%a+")](how:match("%d+"))
        wait(1)
        chk(how .. " after " .. after .. " s: queued late, stopped", ok and #V.log == 1 and V.playing == nil)
    end
end
-- closed while it reads
fresh(true, false); open(12); wait(0.8); chk("the page is read", V.playing == 12); ACT.close(); chk("a close stops it at once", V.playing == nil)
-- the option off: nothing is stopped, now or later
fresh(false, true); open(13); wait(0.1); ACT.close(); wait(1); chk("'stop on close' off: the late line plays", V.playing == 13 and V.stops == 0)
-- Accept: its own option; the window closes on the server's answer
for _, l in ipairs({ 0, 0.12, 0.2, 0.6 }) do
    fresh(true, true); lag = l; open(14); wait(0.1); ACT.accept("14"); wait(1.5)
    chk("'stop on accept' on, the answer after " .. l .. " s: silent", V.playing == nil and #V.log >= 1)
    fresh(true, false); open(15); wait(0.1); ACT.accept("15"); wait(1.5)
    chk("'stop on accept' off, the answer after " .. l .. " s: the line plays", V.playing == 15 and V.stops == 0)
end
lag = 0
-- a new quest's line is never cut, whatever its moment
for _, gap in ipairs({ 0.02, 0.1, 0.2, 0.24, 0.3 }) do
    fresh(true, false); open(16); wait(0.1); ACT.close(); wait(gap); V.page = nil; V.playing = nil
    open(17); wait(0.05); read(17); local was = V.stops; wait(1.5)
    chk("the next quest opened " .. gap .. " s after a close keeps its line", V.playing == 17 and V.stops == was)
end
-- the next quest opened and accepted at once (its window gone again before our look): 'stop on accept' off, its line plays on
fresh(true, false); open(18); ACT.decline("18"); wait(0.05); open(19); wait(0.05); ACT.accept("19"); wait(1.5)
chk("the next quest accepted at once keeps its line", V.playing == 19)
-- an offer another add-on took inside the game's event (i143): no window, id 0
fresh(true, false); open(20); ACT.close(); V.page = nil; wait(0.05); ON.QUEST_FINISHED(); ON.QUEST_DETAIL(); read(21); wait(1)
chk("an offer another add-on took keeps its line", V.playing == 21)
-- the NPC's own page back after a decline
fresh(true, false); open(22); ACT.decline("22"); V.page = nil; GossipFrame.shown = true; ON.GOSSIP_SHOW(); read(23); wait(1)
chk("the NPC's page that comes back keeps its line", V.playing == 23)
GossipFrame.shown = false; ON.GOSSIP_CLOSED()
-- a close with nothing open
fresh(true, true); read(24)
local ok, why = ACT.close(); wait(1)
chk("a close that finds nothing open leaves the line playing", ok == false and why == "nothing open" and V.playing == 24 and V.stops == 0)
MerchantFrame.shown = true; ON.MERCHANT_SHOW(); ok = ACT.close()
chk("a close of a vendor still stops it", ok == true and V.playing == nil)
-- the controller's secure close: its button's own hooks, pressed as the game does (PreClick, the window's close, PostClick; down, then up)
local hooks = {}
CreateFrame = function() return { SetAttribute = function() end, RegisterForClicks = function() end, HookScript = function(_, k, fn) hooks[k] = fn end } end
local function press() for _, down in ipairs({ true, false }) do hooks.PreClick(nil, "LeftButton", down); if QuestFrame.shown then gone() end; hooks.PostClick(nil, "LeftButton", down) end end
fresh(true, false); N.closeBtn, N.closeAt = nil, nil
QuestFrame.CloseButton = { GetObjectType = function() return "Button" end }
open(25); chk("the secure close is aimed at the quest window", N.closeAim() == "WowCompanionNpcClose" and hooks.PreClick ~= nil)
wait(0.1); press(); wait(1); chk("B on a quest just opened: queued late, stopped", #V.log == 1 and V.playing == nil)
fresh(true, false); read(27); press(); wait(1); chk("B with nothing open leaves the line playing", V.playing == 27)
-- no Spoken: nothing happens, no error
fresh(true, true); Spoken = false; open(26); chk("no Spoken: a close still works", ACT.close() == true); wait(1)
return table.concat(out, "\n")

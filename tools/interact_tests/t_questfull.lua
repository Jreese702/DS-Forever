-- i175 (the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that pops up similar to our
-- delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that are low level"):
-- the detection (our Accept counts the log first; the game's own Accept by its "Your quest log is full."), the sort (grey first, then
-- the level against the player's), the abandon calls (the game's own three, the abandon slot checked) and the rule that nothing is
-- abandoned without A HELD 1 s (i176, the user's pick: "Confirm like delete-item"; a short A only hints), nor in a fight; then the offer accepted again, or the words that its window closed.
local N, ACT, ON, LOOT, build, press = __N, __ACT, __ON, __LOOT, __build, __padPress
local out = {}
local function chk(n, c, extra) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. (((not c) and extra ~= nil) and (" (" .. tostring(extra) .. ")") or "") end
if type(LOOT) ~= "table" or type(LOOT.QF) ~= "table" then
    chk("Interact has the quest-log-full screen (LOOT.QF)", false)
    return table.concat(out, "\n")
end
local FrameMT = { __index = {
    GetAlpha = function(self) return self.alpha or 1 end, SetAlpha = function(self, a) self.alpha = a end,
    IsShown = function(self) return self.shown ~= false end, HookScript = function() end, GetRect = function() return 0, 0, 100, 100 end,
    GetEffectiveScale = function() return 1 end, GetChildren = function() end, GetRegions = function() end,
    GetParent = function() return nil end,
} }
rawset(_G, "QuestFrame", setmetatable({ alpha = 1, shown = true }, FrameMT))
WowCompanionDB = { lootTop = false }
GAME.t = 3000
N.setMode(true)
ACT.trust()
ERR_QUEST_LOG_FULL = "Your quest log is full."
local Q = { id = 0, title = "" }
GetQuestID = function() return Q.id end
GetTitleText = function() return Q.title end
GetQuestText = function() return "Some words." end
GetObjectiveText = function() return "" end
QuestGetAutoAccept = function() return false end
UnitName = function() return "Marshal Dughan" end
UnitLevel = function() return 20 end
UnitQuestTrivialLevelRange = function() return 5 end
C_Container.GetContainerNumFreeSlots = function() return 4, 0 end          -- room in the bags: Make Space never comes into it
local accepted = 0
AcceptQuest = function() accepted = accepted + 1 end
-- THE LOG: zone headers and quests (lv, trivial, abandonable, objectives)
local LOG, MAX = {}, 6
local calls = {}
local selected, slot = nil, nil
local function reset()
    LOG = {
        { h = "Elwynn Forest" },
        { id = 11, t = "Kobold Camp Cleanup", lv = 7, ob = { { text = "Kobold Vermin slain: 3/10", finished = false } } },
        { id = 12, t = "Wolves Across the Border", lv = 14, triv = true },               -- the game's own trivial word
        { h = "Westfall" },
        { id = 13, t = "The Defias Brotherhood", lv = 22, ob = { { text = "Talk to Gryan", finished = true }, { text = "Defias slain: 0/8", finished = false } } },
        { id = 14, t = "Red Linen Goods", lv = 18, done = true },
        { id = 15, t = "A Class Quest", lv = 10, nope = true },                         -- the game says it cannot be abandoned
        { id = 16, t = "Murloc Menace", lv = 18 },
    }
    calls, selected, slot = {}, nil, nil
end
local function find(id) for _, e in ipairs(LOG) do if e.id == id then return e end end end
C_QuestLog = {
    GetNumQuestLogEntries = function() local q = 0; for _, e in ipairs(LOG) do if e.id then q = q + 1 end end; return #LOG, q end,
    GetInfo = function(i) local e = LOG[i]; if not e then return nil end
        if e.h then return { title = e.h, isHeader = true } end
        return { title = e.t, questID = e.id, level = e.lv, isHeader = false, isHidden = false } end,
    GetMaxNumQuestsCanAccept = function() return MAX end,
    CanAbandonQuest = function(id) local e = find(id); return e ~= nil and not e.nope end,
    GetQuestDifficultyLevel = function(id) local e = find(id); return e and e.lv end,
    IsQuestTrivial = function(id) local e = find(id); return e and e.triv or false end,
    ReadyForTurnIn = function(id) local e = find(id); return e and e.done or false end,
    IsComplete = function(id) local e = find(id); return e and e.done or false end,
    IsFailed = function() return false end,
    GetQuestObjectives = function(id) local e = find(id); return e and e.ob or {} end,
    GetLogIndexForQuestID = function(id) for i, e in ipairs(LOG) do if e.id == id then return i end end end,
    GetTitleForQuestID = function(id) local e = find(id); return e and e.t end,
    SetSelectedQuest = function(id) calls[#calls + 1] = "select " .. id; selected = id end,
    SetAbandonQuest = function() calls[#calls + 1] = "set"; slot = selected end,
    GetAbandonQuest = function() return slot end,
    AbandonQuest = function() calls[#calls + 1] = "abandon " .. tostring(slot) end,
}
local timers = {}
C_Timer.After = function(s, fn) timers[#timers + 1] = fn end
local function runTimers() local t = timers; timers = {}; for _, fn in ipairs(t) do fn() end end
-- the server takes the quest out of the log
local function serverRemoves(id)
    for i, e in ipairs(LOG) do if e.id == id then table.remove(LOG, i); break end end
    ON.QUEST_REMOVED(id)
end
local function offer(id, title)
    GAME.t = GAME.t + 1
    QuestFrame.shown = true
    Q.id, Q.title = id, title
    ON.QUEST_DETAIL(0)
    accepted = 0
end
local function abandons() local n = 0; for _, c in ipairs(calls) do if c:match("^abandon") then n = n + 1 end end; return n end
local function A() press("PAD1", true, "frame"); press("PAD1", false, "frame"); build() end
local function B() press("PAD2", true, "frame"); press("PAD2", false, "frame"); build() end
local function D() press("PADDDOWN", true, "frame"); press("PADDDOWN", false, "frame"); build() end

-- 1. not full: our Accept accepts at once, no screen
reset(); MAX = 20
offer(901, "Report to Goldshire")
local ok = ACT.accept("901")
chk("1. a log with room: accepted at once", ok and accepted == 1 and not LOOT.QF.on)

-- 2. DETECTION (ours): the log at the limit -> the screen, the game NOT asked
reset(); MAX = 6
offer(902, "The Fargodeep Mine")
ok = ACT.accept("902")
chk("2. a full log: our Accept opens the screen instead", ok and accepted == 0 and LOOT.QF.on == true, accepted)
local d = build()
chk("2. the document carries it, over the open offer", d.qfull ~= nil and d.quest ~= nil and d.qfull.open == true)
chk("2. it names the quest to accept and the count", d.qfull and d.qfull.quest.id == 902 and d.qfull.quest.title == "The Fargodeep Mine"
    and d.qfull.n == 6 and d.qfull.max == 6)

-- 3. THE SORT: grey / trivial first (the game's word, then the rule plv - lv > range), then the level against the player's, lowest first
local ids = {}
for _, e in ipairs(d.qfull.list) do ids[#ids + 1] = e.id end
chk("3. sorted lowest first: trivial 11 (lv 7, grey by the rule) and 12 (the game's word), then 16, 14 (lv 18, by name), 13 (lv 22)",
    table.concat(ids, ",") == "11,12,16,14,13", table.concat(ids, ","))
chk("3. a quest the game will not let go is not listed (kept = 1)", d.qfull.kept == 1)
local r1 = d.qfull.list[1]
chk("3. a row: name, level, zone, grey, its next objective and done / all",
    r1.title == "Kobold Camp Cleanup" and r1.lv == 7 and r1.zone == "Elwynn Forest" and r1.triv == true
    and r1.step == "Kobold Vermin slain: 3/10" and r1.ob[1] == 0 and r1.ob[2] == 1)
local r13 = d.qfull.list[5]
chk("3. the hint is the first objective NOT done", r13.step == "Defias slain: 0/8" and r13.ob[1] == 1 and r13.ob[2] == 2, r13.step)
chk("3. a finished quest says so", d.qfull.list[4].id == 14 and d.qfull.list[4].ready == true)

-- 4. THE PAD: the cursor on the lowest; a SHORT A abandons nothing (the hint); A HELD 1 s abandons the quest under the cursor
chk("4. the cursor starts on the lowest quest", d.nav and d.nav.cur == "qfdel 11", d.nav and d.nav.cur)
chk("4. A on an offer is no longer Accept (nav.offer off)", d.nav and d.nav.offer == nil)
D()
d = build()
chk("4. down moves to the next quest", d.nav.cur == "qfdel 12", d.nav.cur)
local hint0 = d.qfull.hint or 0
A()
d = build()
chk("4. a short A abandons nothing, no game call", #calls == 0 and LOOT.QF.on)
chk("4. ... and shows the hint 'Hold A to abandon'", (d.qfull.hint or 0) == hint0 + 1, d.qfull.hint)
press("PAD1", true, "frame"); d = build()
chk("4. A held: the document says which quest the hold is on (the fill)", d.qfull.hold and d.qfull.hold.id == "qfdel 12")
GAME.t = GAME.t + 0.6
press("PAD1", false, "frame"); d = build()
chk("4. let go after 0.6 s: nothing abandoned, the fill gone", #calls == 0 and d.qfull.hold == nil)
press("PAD1", true, "frame"); D(); GAME.t = GAME.t + 1.2
press("PAD1", false, "frame"); d = build()
chk("4. a hold that moved to another quest abandons nothing", #calls == 0 and d.nav.cur == "qfdel 16", d.nav.cur)
B()
d = build()
chk("4. B closes the screen, nothing abandoned", d.qfull == nil and #calls == 0 and not LOOT.QF.on)

-- 5. NEVER A QUEST THE GAME KEEPS, NOR ONE NOT IN THE LOG (the touch's cell is the same act)
reset(); MAX = 6
offer(909, "The Jasperlode Mine")
ACT.accept("909")
build()
ok = ACT.qfdel("15")
chk("5. a quest the game will not let go is refused, no game call", not ok and #calls == 0)
ok = ACT.qfdel("999")
chk("5. a quest not in the log is refused", not ok and #calls == 0)
ok = ACT.qfdel(nil)
chk("5. no quest named: refused", not ok and #calls == 0)

-- 6. NOT IN A FIGHT
InCombatLockdown = function() return true end
ok = ACT.qfdel("11")
InCombatLockdown = function() return false end
chk("6. in a fight the abandon is refused", not ok and #calls == 0 and LOOT.QF.on)

-- 7. the abandon slot must hold exactly the quest the hold finished on
local realSet = C_QuestLog.SetAbandonQuest
C_QuestLog.SetAbandonQuest = function() calls[#calls + 1] = "set"; slot = 16 end       -- a selection quirk
ok = ACT.qfdel("11")
chk("7. another quest in the abandon slot: refused, AbandonQuest never called", not ok and abandons() == 0)
C_QuestLog.SetAbandonQuest = realSet
calls = {}

-- 8. THE HOLD ABANDONS: the game's own three calls on the quest the hold finished on, then the retry on the still-open offer
d = build()
chk("8. (the cursor on the lowest)", d.nav.cur == "qfdel 11", d.nav.cur)
press("PAD1", true, "frame"); build(); GAME.t = GAME.t + 1.05
press("PAD1", false, "frame"); build()
chk("8. A held 1 s: SetSelectedQuest, SetAbandonQuest, AbandonQuest, once, that quest",
    table.concat(calls, ",") == "select 11,set,abandon 11", table.concat(calls, ","))
chk("8. not accepted before the server answers", accepted == 0 and LOOT.QF.on)
d = build()
chk("8. the screen says it waits", d.qfull and d.qfull.wait and d.qfull.wait.id == 11)
press("PAD1", true, "frame"); GAME.t = GAME.t + 1.2; press("PAD1", false, "frame")
ok = ACT.qfdel("12")
chk("8. another hold or touch while one waits abandons nothing more", not ok and abandons() == 1)
serverRemoves(11)
chk("8. gone from the log: the offer is accepted again, once, and the screen closes", accepted == 1 and not LOOT.QF.on, accepted)
runTimers()
chk("8. the deadline after it changes nothing", accepted == 1 and not LOOT.QF.on)

-- 9. the giver's window CLOSED meanwhile: no accept, the words say so
reset(); MAX = 6
offer(903, "Princess Must Die!")
ACT.accept("903")
ACT.qfdel("12")
QuestFrame.shown = false; Q.id, Q.title = 0, ""; ON.QUEST_FINISHED()
serverRemoves(12)
d = build()
chk("9. the window closed: nothing accepted, the screen stays and says so", accepted == 0 and d.qfull and d.qfull.said
    and d.qfull.said.k == "gone" and d.qfull.said.title == "Wolves Across the Border", d.qfull and d.qfull.said and d.qfull.said.k)
chk("9. the screen is still a window of ours (the controller held)", d.nav ~= nil and d.nav.on == true)
B()
chk("9. B closes it", not LOOT.QF.on)

-- 10. the server never took it: the 3 s look says it is still there
reset(); MAX = 6
offer(904, "Lost Necklace")
ACT.accept("904")
ACT.qfdel("12")
runTimers()
d = build()
chk("10. still in the log after the wait: said 'still', nothing accepted", accepted == 0 and d.qfull.said and d.qfull.said.k == "still")
A()
chk("10. a short A then is no Okay: the screen stays", LOOT.QF.on and abandons() == 1)

-- 11. B: the screen goes, the offer stays (no Decline)
local declined = 0
DeclineQuest = function() declined = declined + 1 end
LOOT.qfClose()
offer(905, "Bounty on Murlocs")
ACT.accept("905")
build()
B()
d = build()
chk("11. B closes the screen back to the offer: not declined, not accepted", not LOOT.QF.on and declined == 0 and accepted == 0 and d.quest ~= nil)

-- 12. DETECTION (the game's own Accept): its "Your quest log is full." opens the screen for the quest last offered
reset(); MAX = 6
offer(906, "Goldtooth")
QuestFrame.shown = false; Q.id, Q.title = 0, ""; ON.QUEST_FINISHED()          -- the game closes its window as it asks the server
ON.UI_ERROR_MESSAGE(0, "Your quest log is full.")
d = build()
chk("12. the game's refusal opens the screen", LOOT.QF.on and d.qfull ~= nil and d.qfull.via == "game")
chk("12. it names the quest the game refused", d.qfull and d.qfull.quest.id == 906 and d.qfull.quest.title == "Goldtooth")
chk("12. the controller is ours for it (no NPC window open)", d.nav and d.nav.on == true and d.nav.cur == "qfdel 11", d.nav and d.nav.cur)
A(); A()
chk("12. short presses abandon nothing", abandons() == 0)
press("PAD1", true, "frame"); GAME.t = GAME.t + 1.0; press("PAD1", false, "frame"); build()
chk("12. A held 1 s abandons the lowest", abandons() == 1 and calls[#calls] == "abandon 11")
serverRemoves(11)
d = build()
chk("12. no window to accept in: said 'gone'", accepted == 0 and d.qfull.said and d.qfull.said.k == "gone")
A()
chk("12. A on the words (Okay) closes the screen", not LOOT.QF.on)

-- 13. the cells: a row's abandon (a finger's 1 s hold) on ipick, the Back on iact; the old two-step box is gone
reset(); MAX = 6
offer(907, "Furlbrow's Deed")
ACT.accept("907")
d = build()
chk("13. every row has its abandon cell", d.qfull.list[1].slot ~= nil and CELLS["ipick:qfdel 11"] == d.qfull.list[1].slot)
chk("13. the Back cell", d.qfull.act and d.qfull.act.back == CELLS["iact:qfback"])
chk("13. no arm / confirm commands any more", ACT.qfask == nil and ACT.qfyes == nil and ACT.qfno == nil)
ACT.qfback()
chk("13. Back closes", not LOOT.QF.on)

-- 14. an auto-accepted quest (already in the log) never opens it
reset(); MAX = 6
QuestGetAutoAccept = function() return true end
offer(908, "Auto Quest")
ACT.accept("908")
chk("14. an auto-accept is not stopped", not LOOT.QF.on)
QuestGetAutoAccept = function() return false end

chk("the version is i176 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 176, WowCompanion.interactIV)
return table.concat(out, "\n")

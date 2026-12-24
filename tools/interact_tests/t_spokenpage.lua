-- i207 READ ALOUD ON THE NPC'S QUEST PAGE (the owner, 2026-12-23: "at the NPC (Y). It appears only when the quest has a recording, and turns
-- into Stop while reading."): the document's q.spk (1 / 2 / absent), its cell on Quests' pfocus row, Y, the finger's tap, the refusals.
-- Spoken here: its queue as 3.13.2 keeps it (a line asked for waits behind the one speaking), its reader of the page on screen.
local N, ACT, ON, build, press, LOOT = __N, __ACT, __ON, __build, __padPress, __LOOT
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local QID, PAGE, SOUND, ASKED, Q, CB, pokes = 33, {}, true, 0, {}, {}, 0
C_Timer.After = function(_, fn) pokes = pokes + 1; fn() end
hooksecurefunc = function() end
function GetQuestID() return QID end
function GetTitleText() return "Wolves" end
function QuestGetAutoAccept() return false end
QuestFrame = { IsShown = function() return true end }
WowCompanion.pmenu = { SPK = { read = 33, book = 34, page = 35 } }
local function fire(e) for _, f in ipairs(CB[e] or {}) do f() end end
Spoken = {
    IsPaused = function() return false end, GetNowPlaying = function() return Q[1] end, GetQueue = function() return Q end,
    StopAll = function() Q = {}; fire("AUDIO_CHANGED") end,
    RegisterCallback = function(_, e, f) CB[e] = CB[e] or {}; table.insert(CB[e], f) end,
}
local ad = { IsAutoplayOn = function() return true end, SetAutoplay = function() end,
    GetVisibleLine = function(_, e) ASKED = ASKED + 1; local f = PAGE[QID .. e]; if f then return { fileName = f }, e end end }
local stage = "QUEST_DETAIL"
ad.ReadVisibleQuest = function() if SOUND then Q[#Q + 1] = { key = PAGE[QID .. stage] }; fire("AUDIO_CHANGED") end return true end
VoiceOver = { AddonFolder = "Spoken_Quests", Addon = ad }
N.spk.hear(); N.spk.hear()
chk("one listener", #CB.AUDIO_CHANGED == 1)
local function open(e, id) QID, stage = id or QID, e; ON[e](0) end
local function acked()
    for i = #SENT, 1, -1 do local a = SENT[i]; if a.type == "interactack" then return a.cmd, a.ok, a.why end end
end
-- (the stub takes no controller: a document lets go of it)
local function y() N.holding = true; press("PAD4", true, "bind"); press("PAD4", false, "bind") end

-- no recording
open("QUEST_DETAIL")
local d = build()
chk("no recording: nothing said, no cell", d.quest and d.quest.spk == nil and (d.quest.act == nil or d.quest.act.spkpage == nil))
local n = #SENT
y()
chk("... Y does nothing", #SENT == n and #Q == 0)
GAME.t = 1002
-- a recording on each page
for e, f in pairs({ QUEST_DETAIL = "33-accept", QUEST_PROGRESS = "33-progress", QUEST_COMPLETE = "33-complete" }) do PAGE["33" .. e] = f end
for _, e in ipairs({ "QUEST_PROGRESS", "QUEST_COMPLETE", "QUEST_DETAIL" }) do
    GAME.t = GAME.t + 2
    open(e); d = build()
    chk(e .. ": the button, its cell on Quests' row", d.quest.spk == 1 and d.quest.act.spkpage == 35, d.quest.spk)
end
chk("no column of ours for it", CELLS["iact:spkpage"] == nil and CELLS["isell:spkpage"] == nil)
n = ASKED
for _ = 1, 5 do build() end
chk("the answer is kept for the page", ASKED == n, ASKED - n)
-- Y: on the release, one press = one read
n = #SENT
N.holding = true
press("PAD4", true, "bind")
chk("nothing on the press", #SENT == n and #Q == 0)
press("PAD4", false, "bind")
local cmd, ok = acked()
chk("Y reads the page", cmd == "spkpage" and ok == true and #Q == 1 and Q[1].key == "33-accept", cmd)
chk("it says it is reading", build().quest.spk == 2)
y()
chk("Y again stops it", #Q == 0 and build().quest.spk == 1)
-- something else speaks: it makes way
Q = { { key = "a book" } }
WowCompanion.spkTap("spkpage")
cmd, ok = acked()
chk("a finger's tap (Quests' column): read now, not behind the book", cmd == "spkpage" and ok == true and #Q == 1 and Q[1].key == "33-accept")
-- its end is told, another line's comings and goings are not
build(); pokes = 0
Q = {}; fire("AUDIO_CHANGED")
chk("its end: a document", pokes >= 1)
build(); pokes = 0
Q = { { key = "a book" } }; fire("AUDIO_CHANGED")
chk("another line: none", pokes == 0, pokes)
Q = {}
SOUND = false
ACT.spkpage()
local okr, why = ACT.spkpage()
chk("no sound: said so", okr == false and why == "Spoken could not play it", why)
SOUND = true
-- our own screen over the offer: no button, and Y is not taken
LOOT.QF.on = true
chk("the quest log full screen: none", N.spk.state() == nil and N.spk.said == nil)
LOOT.QF.on = false
-- the quests part off (Spoken's reader says so), an older Quests add-on, no Spoken
local was = PAGE
PAGE = {}; fire("PART_SWITCHED")
chk("the part switched off: gone at once", build().quest.spk == nil)
PAGE = was; fire("PART_SWITCHED")
chk("... and back", build().quest.spk == 1)
WowCompanion.pmenu = {}
chk("an older Quests add-on (no such cell): none", build().quest.spk == nil)
WowCompanion.pmenu = { SPK = { read = 33, book = 34, page = 35 } }
VoiceOver = nil
chk("no Spoken_Quests: none, a press is refused", build().quest.spk == nil and ACT.spkpage() == false)
ON.QUEST_FINISHED()
chk("no quest open: refused", ACT.spkpage() == false)
return table.concat(out, "\n")

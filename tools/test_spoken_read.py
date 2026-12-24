"""READ ALOUD IN THE QUESTS ROOM (WowCompanionQuests/Quests.lua q87; the owner, 2026-12-23: "A speaker button on quests in the Quests room (X)
and at the NPC (Y). It appears only when the quest has a recording, and turns into Stop while reading."), off-device: the REAL Safety /
TapPad / Quests files under the shared stub game with a small Spoken: its public story API as 3.13.2 has it (a queue; PlayStory waits
behind the line speaking; StopAll; the callbacks).

    python tools/test_spoken_read.py

Checks: `spk` per quest (absent / 1 / 2), the pair qpick + pfocus 33 reads and stops, a press reads at once whatever speaks, no recording /
stale pick / no sound refused, in a fight too with no lockdown violation, HasStory asked once per quest and again only after its
event, a line that is not of the log asks nothing and one that is asks one quest, columns 34 / 35 handed to Interact, nothing of it without Spoken, no CVar / binding / macro. Needs lupa."""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import SRC, boot, docs, nsent   # noqa: E402

fails = 0


def check(ok, name, got=''):
    global fails
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if not ok:
        fails += 1


PRE = r'''
LOG = { {id = 33, title = "Wolves Across the Border"}, {id = 7, title = "Kobold Camp Cleanup"}, {id = 99, title = "No voice"} }
C_QuestLog = setmetatable({
    GetNumQuestLogEntries = function() return #LOG end,
    GetInfo = function(i) local q = LOG[i]; if q then return { questID = q.id, title = q.title, isHeader = false, isHidden = false, level = 10 } end end,
    GetLogIndexForQuestID = function(id) for i, q in ipairs(LOG) do if q.id == id then return i end end end,
    GetQuestObjectives = function() return {} end, GetQuestsOnMap = function() return {} end,
    IsComplete = function() return false end, ShouldShowQuestRewards = function() return false end,
}, { __index = function() return function() return nil end end })
function GetQuestLogSpecialItemInfo() end
function GetQuestLogQuestText() return nil end
C_Item = setmetatable({}, { __index = function() return function() return nil end end })
'''
SPOKEN = r'''
PLAYASKED = 0
VOICED, ASKED, SQ, CB, READY, SOUND, QID = { [33] = true, [7] = true }, 0, {}, {}, true, true, true
local function fire(e, ...) for _, f in ipairs(CB[e] or {}) do f(...) end end
FIRE = fire
Spoken = {
    Supports = function(_, f) return READY and f == "story:quest" end,
    HasStory = function(_, k, id) ASKED = ASKED + 1; return k == "quest" and VOICED[id] == true end,
    GetNowPlaying = function() return SQ[1] end,
    IsPlayingStory = function(_, k, id) PLAYASKED = PLAYASKED + 1; return SQ[1] ~= nil and SQ[1].id == id end,
    PlayStory = function(_, k, id) if not VOICED[id] or not SOUND then return false end SQ[#SQ + 1] = { id = id, questID = QID and id or nil, story = { kind = k, id = id } }; fire("AUDIO_CHANGED"); return true end,
    StopStory = function(_, k, id) local hit = false; for i = #SQ, 1, -1 do if SQ[i].id == id then table.remove(SQ, i); hit = true end end
        fire("AUDIO_CHANGED"); return hit end,
    StopAll = function() SQ = {}; fire("AUDIO_CHANGED") end,
    RegisterCallback = function(_, e, f) CB[e] = CB[e] or {}; table.insert(CB[e], f); return {} end,
}
'''
TAP = '''function tapCell(row, col)
    local c = WowCompanion.pad.rows[row] and WowCompanion.pad.rows[row].cells[col]
    if not c then return false end
    doClick(c, "LeftButton", true); doClick(c, "LeftButton", false)
    NOW = NOW + 0.3
    return true
end'''


def game(spoken=True):
    q = boot(["safety", "tappad", "quests"], pre=PRE + (SPOKEN if spoken else ''))
    q.execute(TAP)
    q.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); advance(3)')
    return q


def lst(q):
    return json.loads(q.eval('WowCompanion.encode(WowCompanion.collectQuests())'))['list']


def spk(q):
    return {x['id']: x.get('spk') for x in lst(q)}


def press(q, qid, wait=0):
    n0 = nsent(q)
    if qid:
        q.eval('tapCell')('qpick', next(x['slot'] for x in lst(q) if x['id'] == qid))
    if wait:
        q.execute('advance(%d)' % wait)
    q.eval('tapCell')('pfocus', 33)
    a = [d for d in docs(q, n0, 'questack') if d.get('op') == 'read']
    return (a[-1].get('ok'), a[-1].get('why'), a[-1].get('id')) if len(a) == 1 else a


Q = game()
heads = lambda: [x['id'] for x in Q.eval('SQ').values()]     # noqa: E731
check(int(Q.eval('#(CB.AUDIO_CHANGED or {})')) == 1, 'one listener on Spoken')
check(spk(Q) == {33: 1, 7: 1, 99: None}, 'a recording: 1; none: nothing said', spk(Q))
n = Q.eval('ASKED')
for _ in range(5):
    lst(Q)
check(Q.eval('ASKED') == n, 'HasStory is not asked again on every document', (n, Q.eval('ASKED')))
c = Q.eval('WowCompanion.pad.rows.pfocus.cells[33]')
check(c is not None and c.a['type'] is None and Q.eval('WowCompanion.pad.rows.pfocus.cells[34].a["type"]') is None
      and Q.eval('WowCompanion.pad.rows.pfocus.cells[35].a["type"]') is None, "Spoken's three cells have no secure action")

check(press(Q, 33) == (True, None, 33) and heads() == [33], 'a press reads the quest', heads())
check(spk(Q)[33] == 2 and spk(Q)[7] == 1, 'it says it is reading', spk(Q))
check(press(Q, 7) == (True, None, 7) and heads() == [7], 'another quest: read at once, not behind the first', heads())
check(spk(Q) == {33: 1, 7: 2, 99: None}, 'the word moves with it', spk(Q))
check(press(Q, 7) == (True, None, 7) and heads() == [] and spk(Q)[7] == 1, 'pressed again: stopped', heads())
check(press(Q, 99)[:2] == (False, 'No recording'), 'no recording: refused')
check(press(Q, None)[:2] == (False, 'No quest picked'), 'no pick: refused')
check(press(Q, 33, wait=5)[:2] == (False, 'No quest picked') and heads() == [], 'a stale pick: refused, silent')
Q.execute('SOUND = false')
check(press(Q, 33)[:2] == (False, 'Spoken could not play it'), 'no sound: said so')
Q.execute('SOUND = true')

# the line ends by itself: told by Spoken's callback, no press
press(Q, 33)
Q.execute('advance(1)')
n0 = nsent(Q)
Q.execute('SQ = {}; FIRE("AUDIO_CHANGED"); advance(1)')
d = docs(Q, n0, 'quests')
check(len(d) == 1 and all(x.get('spk') != 2 for x in d[-1]['q']['list']), 'its end sends one document', len(d))
n0 = nsent(Q)
p0 = Q.eval('PLAYASKED')
Q.execute('SQ = { { id = 5555 } }; FIRE("AUDIO_CHANGED"); advance(1); SQ = {}; FIRE("AUDIO_CHANGED"); advance(1)')
check(len(docs(Q, n0, 'quests')) == 0, "another line of Spoken's: no document")
Q.execute('SQ = { { id = 5555, questID = 5555 } }; FIRE("AUDIO_CHANGED"); advance(1)')
check(Q.eval('PLAYASKED') == p0, "a greeting, a quest not in the log: no quest is looked up", Q.eval('PLAYASKED') - p0)
Q.execute('SQ = { { id = 7, questID = 7 } }; FIRE("AUDIO_CHANGED"); advance(1)')
check(spk(Q) == {33: 1, 7: 2, 99: None} and Q.eval('PLAYASKED') == p0 + 1, "a log quest's line Spoken started itself: that one asked, Stop shows",
      (spk(Q), Q.eval('PLAYASKED') - p0))
Q.execute('SQ = {}; FIRE("AUDIO_CHANGED"); advance(1); QID = false')
check(press(Q, 33) == (True, None, 33) and spk(Q)[33] == 2 and press(Q, 33)[0] is True and spk(Q)[33] == 1,
      "a clip without a questID: known by PlayStory's own tag", spk(Q))
Q.execute('QID = true')

# a fight
Q.execute('COMBAT = true; VIOL = {}')
check(press(Q, 33)[0] is True and heads() == [33] and press(Q, 33)[0] is True and heads() == [], 'in a fight: reads and stops')
check(int(Q.eval('#VIOL')) == 0, 'no lockdown violation', list(Q.eval('VIOL').values()))
Q.execute('COMBAT = false')

# the kept answers: a quest's own event asks that quest again, a part switched asks all
n = Q.eval('ASKED')
Q.execute('VOICED[99] = true; fire("QUEST_ACCEPTED", 99); advance(3)')
lst(Q)
check(spk(Q)[99] == 1 and Q.eval('ASKED') - n <= 2, 'an accepted quest is asked again, the others are not', Q.eval('ASKED') - n)
n = Q.eval('ASKED')
Q.execute('fire("PLAYER_ENTERING_WORLD", false, false); advance(3)')
lst(Q)
check(Q.eval('ASKED') == n, 'a loading screen asks nothing')
Q.execute('WAS = VOICED; VOICED = {}; FIRE("PART_SWITCHED", "quests", false); advance(1)')
check(set(spk(Q).values()) == {None}, 'the quests part switched off: no button', spk(Q))
Q.execute('VOICED = WAS; FIRE("VOICE_PACKS_LOADED"); advance(1)')
check(spk(Q)[33] == 1, 'the voice packs loaded late: the button comes', spk(Q))
# an offer read at the NPC goes on after Accept
Q.execute('SQ = { { id = 12 } }; VOICED[12] = true; LOG[#LOG + 1] = { id = 12, title = "New" }; fire("QUEST_ACCEPTED", 12); advance(3)')
check(spk(Q)[12] == 2, 'a quest accepted while it is read: Stop at once', spk(Q))

# Interact's two columns
Q.execute('GOT = {}; WowCompanion.spkTap = function(c) GOT[#GOT + 1] = c end; tapCell("pfocus", 34); tapCell("pfocus", 35)')
check(list(Q.eval('GOT').values()) == ['spkbook', 'spkpage'], "columns 34 / 35 are Interact's", list(Q.eval('GOT').values()))
spy = list(Q.eval('SPY').values())
check(not [s for s in spy if s in ("CreateMacro", "EditMacro", "SetBinding", "SaveBindings", "SetCVar", "PlaceAction")], "no macro, binding or CVar", spy)
check(int(Q.eval('#ERRS') or 0) == 0, 'no error', list(Q.eval('ERRS').values()))

# Spoken's quests register later than the first document; no Spoken at all
Q.execute('READY = false; FIRE("PART_SWITCHED", "quests", true); advance(1)')
n = Q.eval('ASKED')
check(set(spk(Q).values()) == {None} and Q.eval('ASKED') == n, 'its quests part not registered: nothing asked, nothing kept')
Q.execute('READY = true')
check(spk(Q)[33] == 1, '... and known once it is', spk(Q))
Q = game(spoken=False)
check(set(spk(Q).values()) == {None}, 'no Spoken: nothing said', spk(Q))
check(press(Q, 33)[:2] == (False, 'Spoken is not loaded'), 'no Spoken: a press is refused')
check('local QV = "q87"' in SRC['quests'], 'Quests.lua says q87')

print("ALL PASS" if fails == 0 else ("%d FAILED" % fails))
sys.exit(1 if fails else 0)

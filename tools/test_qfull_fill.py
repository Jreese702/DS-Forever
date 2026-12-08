"""Interact i188 FIRE WHEN FULL (fix/hold-delete-anim; the user on test 1610: "its like freezing and then just abanaoning the quest", then,
asked whether the controller's hold should fire when the bar fills or on the release: "Fire when full"). Off-device, the REAL Interact.lua
under tools/wowstub.py's STRICT game: the Quest log full screen's A (LOOT.qfPad, from the PAD1 edges) -

  - A pressed on a quest row and HELD: the abandon runs the moment HOLD_SECONDS have passed, A still down (the press's own hold, nothing
    pressed for the player), ONCE; the release after it does nothing more (no second abandon, no hint);
  - let go sooner: no abandon, only the hint (hintN), and the timer of that press never fires later;
  - the cursor moved off the row before the fill: nothing;
  - pressed again quickly: only the latest hold can fire (an old press's timer is void);
  - a quest already under way (the add-on's wait): a press holds nothing;
  - the real abandon behind it (ACT.qfdel -> LOOT.qfAbandon): ONE AbandonQuest per hold, the wait set (the app's burn starts from it);
  - no Lua error, no lockdown breach.

    python -B tools/test_qfull_fill.py
"""
import sys

from wowstub import boot_world

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
ABANDONED = {}
local SEL, ARMED = nil, nil
local LOG = { 11, 12, 18 }
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
C_QuestLog = fallback({
    GetNumQuestLogEntries = function() return #LOG end,
    GetInfo = function(i) local id = LOG[i]; if id then return { questID = id, title = "Quest " .. id, level = 10 } end end,
    GetMaxNumQuestsCanAccept = function() return 3 end,
    GetLogIndexForQuestID = function(id) for i, q in ipairs(LOG) do if q == id then return i end end end,
    CanAbandonQuest = function() return true end,
    GetTitleForQuestID = function(id) return "Quest " .. id end,
    SetSelectedQuest = function(id) SEL = id end,
    SetAbandonQuest = function() ARMED = SEL end,
    GetAbandonQuest = function() return ARMED end,
    AbandonQuest = function() ABANDONED[#ABANDONED + 1] = ARMED end,
    GetQuestDifficultyLevel = function() return 10 end,
    IsQuestTrivial = function() return false end,
    ReadyForTurnIn = function() return false end, IsComplete = function() return false end, IsFailed = function() return false end,
    GetQuestObjectives = function() return {} end,
})
InCombatLockdown = function() return false end
'''

L, errs = boot_world(pre=PRE)
check(not errs, "the add-ons load", errs)
L.execute('''
CUR = "qfdel 12"
RUNS = {}
function cur() return CUR end
function run(cmd) RUNS[#RUNS + 1] = cmd end
Q = __IN.LOOT.QF
__IN.LOOT.qfOpen("ours", 902, "The Fargodeep Mine", "Marshal Dughan")
function pad(down) __IN.LOOT.qfPad(down, cur, run) end
''')
n = lambda: int(L.eval('#RUNS'))
hint = lambda: int(L.eval('Q.hintN or 0'))

# 1. held to the fill: it fires at the fill, A still down, once
L.execute('pad(true); advance(0.5)')
check(n() == 0, "1a. half a second held: nothing yet", n())
L.execute('advance(0.55)')
check(n() == 1 and L.eval('RUNS[1]') == "qfdel 12", "1b. the fill: the abandon runs while A is still held", n())
check(L.eval('Q.hold') is None, "1c. the hold is spent at the fill (the app's bar ends, its burn starts)")
L.execute('advance(2); pad(false)')
check(n() == 1 and hint() == 0, "1d. the release after the fill does nothing more (no second abandon, no hint)", (n(), hint()))

# 2. let go sooner: only the hint, and that press's timer never fires later
L.execute('RUNS = {}; pad(true); advance(0.6); pad(false); advance(2)')
check(n() == 0 and hint() == 1, "2. let go at 0.6 s: no abandon, the hint; nothing fires later", (n(), hint()))

# 3. the cursor moved off before the fill: nothing
L.execute('RUNS = {}; pad(true); advance(0.4); CUR = "qfdel 18"; advance(1)')
check(n() == 0, "3. moved to another row before the fill: nothing", n())
L.execute('pad(false); CUR = "qfdel 12"')

# 4. a quick re-press: only the latest hold fires (the first press's timer is void)
L.execute('RUNS = {}; pad(true); advance(0.5); pad(false); pad(true); advance(0.6)')
check(n() == 0, "4a. 0.6 s into the second press (1.1 s after the first): nothing (the first press's timer is void)", n())
L.execute('advance(0.5)')
check(n() == 1, "4b. the second press's own fill: once", n())
L.execute('pad(false)')

# 5. a quest already under way (the add-on's wait): a press holds nothing
L.execute('RUNS = {}; Q.wait = { id = 12, title = "Quest 12" }; pad(true); advance(1.5)')
check(n() == 0 and L.eval('Q.hold') is None, "5. an abandon under way: the press holds nothing, nothing fires", n())
L.execute('pad(false); Q.wait = nil')

# 6. the real abandon behind it: navRun -> ACT.qfdel -> LOOT.qfAbandon: ONE AbandonQuest, the wait set
L.execute('''RUNS = {}; function run(cmd) RUNS[#RUNS + 1] = cmd; __IN.ACT.qfdel(cmd:match("^qfdel (%d+)$")) end
pad(true); advance(1.05)''')
check(int(L.eval('#ABANDONED')) == 1 and int(L.eval('ABANDONED[1]')) == 12, "6a. one AbandonQuest, for that quest", L.eval('#ABANDONED'))
check(L.eval('Q.wait and Q.wait.id') == 12, "6b. the add-on's wait names it (the app's burn starts from it)")
L.execute('advance(1); pad(false)')
check(int(L.eval('#ABANDONED')) == 1, "6c. the release: still one", L.eval('#ABANDONED'))

check(int(L.eval('#VIOL')) == 0, "no lockdown breach", L.eval('#VIOL'))
print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

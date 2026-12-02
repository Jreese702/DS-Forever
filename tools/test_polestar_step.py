"""ps3 (the user, 2026-11-11: "The polestar tracked quest went missing from my quests"): Map.lua's Polestar step read.

Runs Map.lua's WC.pstep section under a stubbed Polestar Engine (read only):
- a waypoint: the step with m / x / y (0..1);
- no waypoint but a current step (a talk / use / train goal): t / g / q / nl, no none, no m;
- no guide (no current step): none;
- review: a done step (no focus) -> none; a quest only from an open goal; a gated Class guide's live step -> none;
- the 1 s ticker sends each of them (doc tag ps4) without an error, and WC.pstep.last carries no location for an nl step;
- ps4 (the user, 2026-11-11: "Okay now I actually do have a polestar objective that is not in my bag and not telling me where to go"):
  the waypoint's world spot (wx, wy, c); a waypoint in Polestar's Era map frame (f = "e") turned into the live frame by Polestar's own
  Nav.LiveCoords (ps3 sent the Era percent as if it were live: these checks fail on ps3), and sent with no spot when it cannot be;
- ps4 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): an item-started quest's
  accept goal carries it / ih / ic / itn (held by the bags' count; Polestar's starter.held when the count is not plain); the pad row's
  38, 8 / 38, 9 pick tell (int/1429: the one "row holds" word, WC.pnav.psOn, forgotten after KEEP_S).
"""
import os
import sys

import lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAPLUA = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanion", "Map.lua")

STUB = r'''
SAID = {}
WC = { send = function(s) SAID[#SAID + 1] = s end, encode = function(t) return t end, push = function() end,
       isPlain = function(v) return type(v) == "string" or type(v) == "number" end }
T = 0; function GetTime() return T end; function time() return 12345 end
TICK = nil
C_Timer = { After = function() end, NewTicker = function(_, fn) TICK = fn end }
WP = nil; IDX = nil; VIEWS = {}
Polestar = { Engine = {
    GetWaypoint = function() return WP end,
    GetStepIndex = function() return IDX end,
    GetStepView = function(i) return VIEWS[i] end,
} }
-- ps4: the game's map -> world (map 2521: x 0..1 -> world y 1000..0, y 0..1 -> world x 2000..1000, continent 1) and Polestar's
-- Nav.LiveCoords (an Era point on 2521: live x = era x / 2 + 10, live y = era y / 2 + 20; LC_FAIL: it cannot)
function CreateVector2D(x, y) return { x = x, y = y } end
C_Map = { GetWorldPosFromMapPos = function(m, v)
    if m ~= 2521 then return nil end
    return 1, { x = 2000 - 1000 * v.y, y = 1000 - 1000 * v.x }
end }
LC_FAIL = false
Polestar.Nav = { LiveCoords = function(p)
    if not p.f then return p.map, p.x, p.y end
    if LC_FAIL then return nil end
    return p.map, p.x / 2 + 10, p.y / 2 + 20
end }
'''

fails = []


def chk(name, ok):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok:
        fails.append(name)


def run():
    src = open(MAPLUA, encoding="utf-8").read()
    a0 = src.index("WC.pstep = {")
    b0 = src.index("-- ---------------------------------------------------------------- POLESTAR TAB (pg1)", a0)     # (pg1: the tab's own section follows)
    M = lupa.LuaRuntime()
    M.execute(STUB + src[a0:b0])
    read = lambda: M.eval("WC.pstep.read()")
    tick = lambda: M.eval("TICK")()
    said = lambda: M.eval("SAID[#SAID]")

    # a waypoint: the step's location
    M.execute('''
        VIEWS[3] = { title = "Wolves", goals = { { text = "Kill wolves", quest = 33, status = "active" } } }
        IDX = 3
        WP = { map = 1429, x = 40, y = 60, label = "Kill wolves", kind = "kill", stepIndex = 3, goalIndex = 1 }
    ''')
    d = read()
    chk("a waypoint: m / x / y", d.m == 1429 and abs(d.x - 0.4) < 1e-9 and abs(d.y - 0.6) < 1e-9 and d.q == 33 and d.nl is None
        and d.none is None)
    tick()
    s = said()
    chk("... sent as ps9 (pk1; ps7: a / qt; ps8: lb; ps9: why) with its stamp", s is not None and s.type == "pstep" and s.v == "ps9" and s.b == 12345 and s.m == 1429)

    # ps4: the waypoint's world spot (map 2521, 54 / 39 -> world (1610, 460), continent 1)
    M.execute('''
        VIEWS[8] = { title = "The Strange Hermit", focus = 1, goals = { { text = "Accept The Strange Hermit", t = "accept", status = "active" } } }
        WP = { map = 2521, x = 54, y = 39, label = "Accept The Strange Hermit", kind = "accept", stepIndex = 8, goalIndex = 1 }
    ''')
    d = read()
    chk("ps4: a live waypoint: m / x / y as before, its world spot and continent", d.m == 2521 and abs(d.x - 0.54) < 1e-9
        and abs(d.y - 0.39) < 1e-9 and d.wx == 1610 and d.wy == 460 and d.c == 1 and d.fr is None and d.q is None)
    # an Era-frame point (f = "e"): Polestar's own Nav.LiveCoords gives the live percent (ps3 sent 0.54 / 0.39 as if live)
    M.execute("WP.f = 'e'")
    d = read()
    chk("ps4: an Era-frame waypoint: the live frame through Nav.LiveCoords (%s / %s)" % (d.x, d.y), d.m == 2521
        and abs(d.x - 0.37) < 1e-9 and abs(d.y - 0.395) < 1e-9 and d.fr == "e" and d.wx == 1605 and d.wy == 630)
    # it cannot be turned: a step with no spot (no wrong GO), the frame said
    M.execute("LC_FAIL = true; IDX = 8")
    d = read()
    chk("ps4: an Era-frame waypoint Polestar cannot turn: no spot (nl), fr said", d.nl is True and d.m is None and d.x is None
        and d.fr == "e" and d.t == "The Strange Hermit")
    M.execute("LC_FAIL = false; WP.map = 1429; WP.f = nil")
    d = read()
    chk("ps4: a map the game gives no world spot for: m / x / y, no wx / wy / c", d.m == 1429 and d.wx is None and d.c is None)
    M.execute("WP = nil; IDX = nil")

    # no waypoint, a current step (a talk goal; the first goal done, the marked one = 2)
    M.execute('''
        T = 1; WP = nil
        VIEWS[4] = { title = "Train at Kandris", status = "current", focus = 1, live = 4, current = 2, goals = {
            { text = "Go to Thunder Bluff", status = "done" },
            { text = "Talk to Kandris Dreamseeker", t = "talk", quest = 77, status = "active" } } }
        IDX = 4
    ''')
    d = read()
    chk("no waypoint but a step: t / g / q / nl (%s / %s / %s)" % (d.t, d.g, d.q),
        d.none is None and d.nl is True and d.m is None and d.x is None and d.t == "Train at Kandris"
        and d.g == "Talk to Kandris Dreamseeker" and d.q == 77 and d.k == "talk")
    n = M.eval("#SAID")
    ok = True
    try:
        tick()
    except Exception as e:      # noqa: BLE001
        ok = False
        print("  tick error:", e)
    s = said()
    chk("... the ticker sends it without an error", ok and M.eval("#SAID") == n + 1 and s.nl is True and s.v == "ps9" and s.m is None)
    last = M.eval("WC.pstep.last")
    chk("... WC.pstep.last has no location (the compass shows no Polestar point)", last.nl is True and last.m is None and last.none is None)

    # no marked goal: the first open one; a goal's quest from the first open goal that has one
    M.execute('''
        VIEWS[5] = { title = "Use the totem", status = "current", focus = 1, goals = {
            { text = "Done one", status = "done", quest = 1 },
            { text = "Use the Totem of Hawkwind", t = "use", status = "active" },
            { text = "Hand in", t = "turnin", status = "pending", quest = 88 } } }
        IDX = 5
    ''')
    d = read()
    chk("the first open goal's words, the first open goal's quest", d.g == "Use the Totem of Hawkwind" and d.q == 88 and d.nl is True)

    # review: a done step paged back to with Prev (the pin; GetStepView: status current, no focus, no marked goal, all done)
    M.execute('''
        VIEWS[2] = { title = "Turned in", status = "current", live = 4, goals = {
            { text = "Hand in Wolves", t = "turnin", quest = 33, status = "done" } } }
        IDX = 2
    ''')
    d = read()
    # ps8 (the user's pick, 2026-12-01: "Keep the row, read-only: Home keeps showing the live step with a 'looking back' mark"): the
    # live step's doc (step 4, the talk), lb = 2; never the done step's quest (33)
    chk("ps8 a done step looked at: the LIVE step's doc with lb (%s / %s / %s)" % (d.t, d.q, d.lb), d.none is None and d.lb == 2
        and d.t == "Train at Kandris" and d.g == "Talk to Kandris Dreamseeker" and d.q == 77 and d.nl is True and d.m is None)
    M.execute("VIEWS[2].live = 99")
    d = read()
    chk("ps8 ... a live step with no view: none, no stale quest", d.none is True and d.q is None and d.lb is None)
    M.execute("VIEWS[2].live = 2")
    chk("ps8 ... the done step is the live one (no look): none as before", read().none is True)
    M.execute('''
        VIEWS[12] = { title = "All done here", status = "upcoming", live = 12, goals = {
            { text = "Hand in Wolves", t = "turnin", quest = 33, status = "done" } } }
        VIEWS[2].live = 12
    ''')
    chk("ps8 ... a live step with nothing open: none", read().none is True)
    M.execute("VIEWS[2].live = 4")
    d = read()
    n = M.eval("#SAID")
    M.execute("T = 50")
    tick()
    s = said()
    chk("ps8 ... sent as ps9 with lb", M.eval("#SAID") == n + 1 and s.v == "ps9" and s.lb == 2 and s.q == 77)
    M.execute("IDX = 4; T = 51")
    tick()
    chk("ps8 ... back on the live step: re-sent at once without lb", M.eval("#SAID") == n + 2 and said().lb is None)
    M.execute("IDX = 2")
    # a focus group but every goal closed: never a done goal's quest
    M.execute('''
        VIEWS[6] = { title = "Odd", status = "current", focus = 1, current = 1, goals = {
            { text = "Hand in Wolves", t = "turnin", quest = 33, status = "done" } } }
        IDX = 6
    ''')
    d = read()
    chk("no open goal: no quest, no done goal's words", d.q is None and d.g is None and d.t == "Odd")
    # a Class guide this character cannot start yet, on its live step: none (Polestar's arrow has nothing either)
    M.execute('''
        VIEWS[7] = { title = "Class start", status = "current", focus = 1, live = 7, goals = {
            { text = "Talk to the trainer", t = "talk", quest = 90, status = "active" } } }
        IDX = 7; GATE = { level = 10 }
        Polestar.Engine.GetGuide = function() return { id = "cls" } end
        Polestar.Engine.StartGate = function(id) return id == "cls" and GATE or nil end
    ''')
    chk("a gated Class guide's live step: none", read().none is True)
    M.execute("GATE = nil")
    d = read()
    chk("... once it can start: the step", d.nl is True and d.q == 90)

    # ps4: an item-started quest (Polestar's accept row with its item and starter; no waypoint), the item in the bags
    M.execute('''
        T = 3; WP = nil; COUNT = { [20310] = 1 }
        C_Item = { GetItemCount = function(id) return COUNT[id] or 0 end, GetItemIconByID = function(id) return 134939 end,
                   GetItemNameByID = function(id) return "Ripped Missive (game)" end }
        VIEWS[8] = { title = "Vayn Moongaze", status = "current", focus = 1, live = 8, current = 2, goals = {
            { text = "Collect Ripped Missive", t = "collect", item = 20310, status = "done", folded = true },
            { text = "Accept Ripped Missive", t = "accept", item = 20310, quest = 8460, status = "active",
              starter = { item = "Ripped Missive", held = true } } } }
        IDX = 8
    ''')
    d = read()
    chk("ps4: a held starter item: it / ih / ic / itn (%s %s %s %s)" % (d.it, d.ih, d.ic, d.itn),
        d.nl is True and d.it == 20310 and d.ih is True and d.ic == 134939 and d.itn == "Ripped Missive" and d.q == 8460
        and d.k == "accept")
    tick()
    s = said()
    chk("... sent with the item (ps4, doc tag ps9)", s.v == "ps9" and s.it == 20310 and s.ih is True)
    n = M.eval("#SAID")
    M.execute("T = 4; COUNT = {}")
    tick()
    chk("... the item gone from the bags: re-sent at once, ih false", M.eval("#SAID") == n + 1 and said().ih is False)
    M.execute("C_Item.GetItemCount = function() error('secret') end")
    chk("... a count the game will not give: Polestar's starter.held", read().ih is True)
    M.execute("VIEWS[8].goals[2].starter = { item = 'Ripped Missive' }")
    chk("... and no held from Polestar either: not held", read().ih is False)
    M.execute('''
        VIEWS[9] = { title = "Wolves", status = "current", focus = 1, current = 1, goals = {
            { text = "Talk to Vayn", t = "talk", quest = 33, status = "active", item = 999 } } }
        IDX = 9
    ''')
    d = read()
    chk("... a talk goal with an item field: no it (only an accept)", d.it is None and d.ih is None)

    # ps4: the pick tell (pad row pnav 38, then 8 / 9) and its time-out
    src2 = src[src.index("WC.pnav = {"):src.index("function WC.pnav.api()")]
    M.execute(src2)
    # int/1429: the pick tell IS ps-compass's "row holds" word: ONE reader, WC.pnav.psOn (KEEP_S 60 s, the stricter of 60 / 75)
    p1 = src.index("function WC.pnav.psOn()")
    M.execute(src[p1:src.index("\nend\n", p1) + 5])
    M.execute('''
        WC.pad = nil; OPS = {}
        WC.pad = { op = function(_, _, fn) OPS[#OPS + 1] = fn end }
    ''')
    a1 = src.index('if WC.pad and type(WC.pad.op) == "function" then\n    WC.pad.op("pnav"')
    a2 = src.index("\nend\n", a1) + 5
    M.execute(src[a1:a2])
    M.execute("WC.pqol = WC.pqol or { choose = function() end }; WC.pnav.cancel = function() end; WC.pnav.go = function() end")
    tap = lambda c: M.eval("OPS[1]")(None, c)
    picked = lambda: M.eval("WC.pnav.psOn()")
    chk("pick: none said: not picked", picked() is False)
    M.execute("T = 100"); tap(38); tap(8)
    chk("pick: 38, 8 = picked", picked() is True)
    chk("int/1429: PadMap's reader is the same function (no second 'picked' reader)", M.eval("WC.pnav.picked") is None
        and M.eval("WC.pnav.KEEP_S") == 60)
    M.execute("T = 159")
    chk("... still within KEEP_S (60 s)", picked() is True)
    M.execute("T = 161")
    chk("... no word for KEEP_S: not picked", picked() is False)
    M.execute("T = 200"); tap(38); tap(8); M.execute("T = 201"); tap(38); tap(9)
    chk("pick: 38, 9 = not picked", picked() is False)
    M.execute("T = 300"); tap(38); M.execute("T = 303"); tap(8)
    chk("pick: an 8 more than 2 s after 38 is no pick", picked() is False)
    # int/1429: ONE Lua reader - PadMap's starter-item arming (OV.qiStarter's callers) reads WC.pnav.psOn, the compass's own
    padmap = open(os.path.join(os.path.dirname(os.path.dirname(MAPLUA)), "WowCompanionSpells", "PadMap.lua"), encoding="utf-8").read()
    padmap = "\n".join(ln.split("--", 1)[0] for ln in padmap.splitlines())          # the code only (the history comments name it)
    chk("int/1429: PadMap reads the one 'row holds' word (WC.pnav.psOn), never a second reader",
        padmap.count("WC.pnav.psOn()") >= 2 and "WC.pnav.picked" not in padmap and "pickAt" not in src and "PICK_S" not in src)

    # ps7 (the user, 2026-12-01, test 1550: "I REALLY had when we have it like sort of minimized with no objective during something
    # thats like "Accept this quest""): the card's ONE terse line for every step kind (a) and an accept / turn-in's quest title (qt),
    # from Polestar's own goal row (GetStepView goals: t, text, npcName, subject / subjectKind, progress, status). Made-up names.
    act = lambda row: M.eval("function(r) local a, q = WC.pstep.action(r); return { a = a, q = q } end")(M.eval(row))
    cases = [
        ("accept", '{ t = "accept", text = \'Accept "A Cloak of Wolf Fur"\', npcName = "Fennick Ashgrove", subject = "A Cloak of Wolf Fur", '
                   'subjectKind = "quest", status = "active" }', "Accept from Fennick Ashgrove", "A Cloak of Wolf Fur"),
        ("turn in", '{ t = "turnin", text = \'Turn in "A Cloak of Wolf Fur"\', npcName = "Fennick Ashgrove", subject = "A Cloak of Wolf Fur", '
                    'subjectKind = "quest", status = "active" }', "Turn in to Fennick Ashgrove", "A Cloak of Wolf Fur"),
        ("talk", '{ t = "talk", text = "Talk to Marla Pinecrest", npcName = "Marla Pinecrest", subject = "Marla Pinecrest", subjectKind = "npc", '
                 'status = "active" }', "Talk to Marla Pinecrest", None),
        ("go to", '{ t = "goto", text = "Go to Brackwater Landing", subject = "Brackwater Landing", subjectKind = "place", status = "active" }',
         "Go to Brackwater Landing", None),
        ("kill, counted", '{ t = "kill", text = "Kill Moss Stalker", subject = "Moss Stalker", subjectKind = "npc", status = "active", '
                          'progress = { cur = 3, max = 10, kind = "count" } }', "Kill Moss Stalker 3/10", None),
        ("collect, counted", '{ t = "collect", text = "Kill Moss Stalker for Stalker Hide", status = "pending", '
                             'progress = { cur = 0, max = 6 } }', "Kill Moss Stalker for Stalker Hide 0/6", None),
        ("collect, the count already in the words", '{ t = "collect", text = "Collect 0/6 Stalker Hide", status = "active", '
                                                    'progress = { cur = 0, max = 6 } }', "Collect 0/6 Stalker Hide", None),
        ("use", '{ t = "use", text = "Use Old Signal Horn", subject = "Old Signal Horn", subjectKind = "item", status = "active" }',
         "Use Old Signal Horn", None),
        ("fly", '{ t = "fly", text = "Fly to Brackwater Landing", subject = "Brackwater Landing", subjectKind = "place", status = "active" }',
         "Fly to Brackwater Landing", None),
        ("an accept with no NPC (an object / item)", '{ t = "accept", text = \'Accept "Dusty Letter"\', subject = "Dusty Letter", '
                                                     'subjectKind = "quest", status = "active" }', 'Accept "Dusty Letter"', "Dusty Letter"),
        ("a single kill (max 1): no 0/1", '{ t = "kill", text = "Kill Old Grizzlemaw", status = "active", progress = { cur = 0, max = 1 } }',
         "Kill Old Grizzlemaw", None),
    ]
    for name, row, want_a, want_q in cases:
        r = act(row)
        chk("ps7 %s: %r (%r)" % (name, r.a, r.q), r.a == want_a and r.q == want_q)
    r = act('{ t = "kill", text = "Kill Moss Stalker", status = "done", progress = { cur = 10, max = 10 } }')
    chk("ps7 a done count: no progress tail", r.a == "Kill Moss Stalker")
    chk("ps7 no row: nil", act("nil").a is None)
    M.execute('WC.isPlain_was = WC.isPlain; WC.isPlain = function(v) return v ~= "Fennick Ashgrove" and v ~= 7 end')
    r = act('{ t = "accept", text = "Accept it", npcName = "Fennick Ashgrove", subject = "Q", subjectKind = "quest", status = "active" }')
    chk("ps7 a name the game will not give plainly: Polestar's own words instead (%r)" % r.a, r.a == "Accept it" and r.q == "Q")
    r = act('{ t = "kill", text = "Kill X", status = "active", progress = { cur = 7, max = 10 } }')
    chk("ps7 a count that is not plain: no tail", r.a == "Kill X")
    M.execute("WC.isPlain = WC.isPlain_was")
    # through the step doc: a waypoint step (read) and a step with no spot (noLoc), and the ticker re-sends a changed line
    M.execute('''
        T = 500
        VIEWS[11] = { title = "Fennick Ashgrove", status = "current", focus = 1, live = 11, current = 1, goals = {
            { t = "accept", text = 'Accept "A Cloak of Wolf Fur"', npcName = "Fennick Ashgrove", subject = "A Cloak of Wolf Fur",
              subjectKind = "quest", quest = 9901, status = "active" } } }
        IDX = 11
        WP = { map = 1429, x = 49, y = 55, label = 'Accept "A Cloak of Wolf Fur"', kind = "accept", stepIndex = 11, goalIndex = 1 }
    ''')
    d = read()
    chk("ps7 read(): a waypoint accept step carries a / qt", d.a == "Accept from Fennick Ashgrove" and d.qt == "A Cloak of Wolf Fur"
        and d.g == 'Accept "A Cloak of Wolf Fur"' and d.m == 1429)
    M.execute("WP = nil")
    d = read()
    chk("ps7 noLoc(): the same step with no spot carries a / qt", d.nl is True and d.a == "Accept from Fennick Ashgrove"
        and d.qt == "A Cloak of Wolf Fur" and d.q == 9901)
    n = M.eval("#SAID")
    tick()
    s = said()
    chk("ps7 the doc goes as ps9 with a / qt", M.eval("#SAID") == n + 1 and s.v == "ps9" and s.a == "Accept from Fennick Ashgrove"
        and s.qt == "A Cloak of Wolf Fur")
    M.execute('T = 501; VIEWS[11].goals[1].t = "turnin"; VIEWS[11].goals[1].text = \'Turn in "A Cloak of Wolf Fur"\'')
    tick()
    chk("ps7 a changed line is re-sent at once", M.eval("#SAID") == n + 2 and said().a == "Turn in to Fennick Ashgrove")

    # ps9 (the user, 2026-12-01, test 1552: "take a look at my screen, my polestar still shows blank"): a quest step whatever the
    # zone; every none says why; a read that throws is said too (never silence). Made-up names.
    M.execute('''
        T = 600; WP = nil
        VIEWS[13] = { title = "Dun Algaz Road", status = "current", live = 13, goals = {
            { t = "turnin", text = 'Turn in "Pelts for the Mountaineer"', npcName = "Brannoc Hillgrave", subject = "Pelts for the Mountaineer",
              subjectKind = "quest", quest = 9902, status = "active" } } }
        IDX = 13
    ''')
    d = read()
    chk("ps9 a live step with no focus group but an open turn-in: shown (%s / %s)" % (d.none, d.a), d.none is None
        and d.a == "Turn in to Brannoc Hillgrave" and d.qt == "Pelts for the Mountaineer" and d.q == 9902 and d.nl is True)
    M.execute('VIEWS[13].goals[1].status = "done"')
    d = read()
    chk("ps9 ... every goal done, no focus: none, why done", d.none is True and d.why == "done" and d.q is None)
    M.execute('VIEWS[13].goals[1].status = "active"; IDX = nil; Polestar.Engine.GetLiveStep = function() return 13 end')
    d = read()
    chk("ps9 GetStepIndex with no answer: the live step (GetLiveStep)", d.none is None and d.q == 9902)
    M.execute("Polestar.Engine.GetLiveStep = function() return nil end")
    chk("ps9 ... no live step either: none, why nostep", read().why == "nostep")
    M.execute("Polestar.Engine.GetStepIndex = function() error('boom') end; Polestar.Engine.GetLiveStep = nil")
    chk("ps9 a GetStepIndex that throws: none, why steperr", read().why == "steperr")
    M.execute("Polestar.Engine.GetStepIndex = function() return IDX end; IDX = 13")
    M.execute("Polestar.Engine.GetStepView_was = Polestar.Engine.GetStepView; Polestar.Engine.GetStepView = function() error('boom') end")
    chk("ps9 a GetStepView that throws: none, why viewerr", read().why == "viewerr")
    M.execute("Polestar.Engine.GetStepView = Polestar.Engine.GetStepView_was")
    # a secret count is never compared (it threw, and the whole doc with it)
    M.execute('''
        WC.isPlain_was = WC.isPlain
        SECRET = setmetatable({}, { __lt = function() error("secret compare") end, __le = function() error("secret compare") end })
        WC.isPlain = function(v) return v ~= SECRET end
        VIEWS[14] = { title = "Raptor Hides", status = "current", focus = 1, live = 14, current = 1, goals = {
            { t = "collect", text = "Collect Thicket Hide", quest = 9903, status = "active", progress = { cur = 1, max = 4 } } } }
        IDX = 14
    ''')
    M.execute("type_was = type; VIEWS[14].goals[1].progress.max = SECRET")
    M.execute("local real = type; type = function(v) if v == SECRET then return 'number' end return real(v) end")
    ok = True
    try:
        d = read()
    except Exception as e:      # noqa: BLE001
        ok = False
        print("  read error:", e)
    M.execute("type = type_was; WC.isPlain = WC.isPlain_was")
    chk("ps9 a secret count: no throw, the line without a tail", ok and d.a == "Collect Thicket Hide" and d.q == 9903)
    # the tick: a read that throws is said as {none, why = err}; each none's why change is re-sent at once
    M.execute("T = 700; WC.pstep.read_was = WC.pstep.read; WC.pstep.read = function() error('boom') end")
    n = M.eval("#SAID")
    tick()
    s = said()
    chk("ps9 a read that throws: sent as none, why err", M.eval("#SAID") == n + 1 and s.none is True and s.why == "err" and s.v == "ps9")
    M.execute("WC.pstep.read = WC.pstep.read_was; T = 701; IDX = nil")
    tick()
    chk("ps9 ... then a none for another reason: re-sent at once with its why", M.eval("#SAID") == n + 2 and said().why == "nostep")

    # no guide: none
    M.execute("T = 2; IDX = nil")
    d = read()
    chk("no guide: none (why nostep)", d.none is True and d.nl is None and d.why == "nostep")
    tick()
    chk("... sent as none", said().none is True)
    M.execute("IDX = 99")
    chk("a step index with no view: none (why noview)", read().why == "noview")

    # Polestar not loaded: nothing
    M.execute("Polestar = nil")
    chk("no Polestar: nil", read() is None)

    if fails:
        print("%d FAIL" % len(fails))
        sys.exit(1)
    print("all ok")


if __name__ == "__main__":
    run()

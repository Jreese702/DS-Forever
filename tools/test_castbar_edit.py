"""THE CAST BAR'S OWN EDITS FROM HOME, THE ADD-ON'S HALF (feat/castbar-add-move: Book b100; the app's CastBarArrange; the user,
2026-12-06: "The tap + add skill and hold to move a skill"; the picks: "Hold, then drag to a new slot ... the two swap places. Dropping
it off the bar removes it from the bar", "Out of combat only"), off-device: the REAL add-on files (Safety, TapPad, Book, PadMap,
PadTabCtl and the cast bar block of ActionBar.lua) under the stubbed game, as tools/test_controller_tap_tabs.py boots them.

    python -B tools/test_castbar_edit.py

  A THE CHANNEL: the app's drop is padtab 39, 38, 0, 15, then the slot (1-8), then 20 + the slot it went to (21-28) = ActionBar's
    CB.move (a swap when both hold something, a move onto an empty slot), or 20 = CB.clear (off the bar); each answered by the add-on's
    castbarack and a new castbar document; the out-of-combat bar only (the In combat layer untouched); the app's own cells
    (CastBarArrange.cells) are exactly these.
  B THE EDGES: a stale step (more than 2 s) or a foreign column ends it and does nothing; a slot column outside 1-8 or a target outside
    20-28 does nothing; dropped on itself (21 + its own) changes nothing; an empty slot's move is refused "empty".
  C THE + : the room's put on slot N (39 then 29, the slot's touch pick, then the chooser's put: PadTabCtl p53) lands on that slot as
    the castbarack `put` the app waits for (CastBarArrange.addDone).
  D NO TRACE: Book adds no main-chunk local; the new code calls no SetCVar / SetBinding / macro API / secure attribute; nothing but
    the bar's own store changes (the saved variables otherwise as they were).
No device is read. Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lupa import lua51 as lupa  # noqa: E402

from wowstub import GAME  # noqa: E402

ROOT = os.path.dirname(HERE)
ADDONS = os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
F = {
    "safety": os.path.join(ADDONS, "WowCompanion", "Safety.lua"),
    "tappad": os.path.join(ADDONS, "WowCompanion", "TapPad.lua"),
    "book": os.path.join(ADDONS, "WowCompanionSpells", "Book.lua"),
    "padmap": os.path.join(ADDONS, "WowCompanionSpells", "PadMap.lua"),
    "padtabctl": os.path.join(ADDONS, "WowCompanionSpells", "PadTabCtl.lua"),
}
SRC = {k: open(p, encoding="utf-8").read() for k, p in F.items()}
AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)
PARTY = open(os.path.join(HERE, "test_party.py"), encoding="utf-8").read()
WORLD_HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", PARTY, re.S).group(1)
STICKS = open(os.path.join(HERE, "test_stick_binds.py"), encoding="utf-8").read()
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", STICKS, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", STICKS, re.S).group(1)
MORE = r'''
C_MountJournal = { GetMountInfoByID = function(id) if id == 6 then return "Brown Horse", 458, 132261 end end,
                   GetNumDisplayedMounts = function() return 0 end }
SPELLNAME[458] = "Brown Horse"
ITEMCOUNT = { [6948] = 1, [118] = 7 }
C_Item.GetItemNameByID = function(id) if id == 6948 then return "Hearthstone" elseif id == 118 then return "Minor Healing Potion" end end
C_Item.GetItemCount = function(id) return ITEMCOUNT[id] or 0 end
C_Item.IsConsumableItem = function(id) return id == 118 end
'''
SPY_API = r'''
SPYN = 0
for _, n in ipairs({ "SetCVar", "SetBinding", "SetBindingClick", "SetBindingSpell", "SetBindingMacro", "SaveBindings", "CreateMacro",
                     "EditMacro", "DeleteMacro", "PickupAction", "PlaceAction", "SetOverrideBinding", "SetOverrideBindingClick" }) do
    local f = rawget(_G, n)
    _G[n] = function(...) SPYN = SPYN + 1; if type(f) == "function" then return f(...) end end
end
'''
fails = []
passes = 0


def chk(name, ok, got=""):
    global passes
    print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != "" and not ok else ""))
    if ok:
        passes += 1
    else:
        fails.append(name)


def boot():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(EXTRA)
    L.execute(MORE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "book", "padmap", "padtabctl"):
        load(SRC[k], '@' + os.path.basename(F[k]))(os.path.basename(F[k]))
    load("local WC = _G.WowCompanion\n" + BLOCK, "@ActionBar.lua#castbar")()
    L.execute(WORLD_HELPERS)
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 10)')
    L.execute(AFTER)
    L.execute('WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    L.execute(SPY_API)
    return L


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def docs(L, typ):
    out = []
    for i in range(1, int(L.eval('#SENT')) + 1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == typ:
            out.append(d)
    return out


def store(L, field="castBar"):
    t = L.eval('(WowCompanionSpellsDB.%s or {})[WHO .. "-" .. REALM]' % field)
    out = {}
    if t is None:
        return out
    for k, v in t.items():
        out[int(k)] = (v['k'], v['key'] if v['k'] == 'command' else (v['n'] if v['k'] == 'macro' else int(v['id'])))
    return out


def edit(L, slot, to):
    """the app's drop: 39, 38, 0, 15, the slot (1-8), then 20 (off) or 20 + the slot it went to"""
    padtab(L, 39, 38, 0, 15, slot, to)


def ser(L, bars=False):
    """the saved variables but the bar's store (bars: and bars 2 / 3's, b111)"""
    skip = '(k ~= "castBar" and k ~= "castBar2" and k ~= "castBar3")' if bars else 'k ~= "castBar"'
    return L.eval('(function() local function s(v, d) if type(v) ~= "table" then return tostring(v) end; if d > 8 then return "?" end; '
                  'local ks = {}; for k in pairs(v) do ks[#ks + 1] = tostring(k) end; table.sort(ks); local o = {}; '
                  'for _, k in ipairs(ks) do local x = v[k]; if x == nil then x = v[tonumber(k)] end; '
                  'if ' + skip + ' then o[#o + 1] = k .. "=" .. s(x, d + 1) end end; '
                  'return "{" .. table.concat(o, ",") .. "}" end; return s(WowCompanionSpellsDB, 0) end)()')


def part_a(W):
    print("\n-- A the channel (Book b100)")
    bk = SRC["book"]
    chk("A0. Book b100 and its note", 'local BV = "b114"' in bk and "b100 THE CAST BAR'S OWN EDITS FROM HOME" in bk)
    W.execute('WowCompanion.castBar.put(1, "spell", 403)')                  # Lightning Bolt
    W.execute('WowCompanion.castBar.put(2, "item", 118)')                    # a potion
    W.execute('WowCompanion.castBar.put(4, "command", "TARGETNEARESTENEMY")')
    W.execute('WowCompanion.castBar.put(1, "spell", 331, "f")')              # the In combat layer's slot 1 (must stay)
    chk("A1. the bar: 1 Lightning Bolt, 2 a potion, 4 a command", store(W) == {1: ('spell', 403), 2: ('item', 118),
        4: ('command', 'TARGETNEARESTENEMY')}, store(W))
    f0 = store(W, "castBarFight")
    db0 = ser(W)
    n_acks = len(docs(W, 'castbarack'))
    edit(W, 1, 22)
    chk("A2. slot 1 dropped on slot 2: the two swap (CB.move)", store(W) == {1: ('item', 118), 2: ('spell', 403),
        4: ('command', 'TARGETNEARESTENEMY')}, store(W))
    acks = docs(W, 'castbarack')[n_acks:]
    chk("A3. ... answered: castbarack op swap ok, slot 2, no layer", len(acks) == 1 and acks[0].get('op') == 'swap' and acks[0].get('ok') is True
        and acks[0].get('s') == 2 and acks[0].get('f') is None and acks[0].get('p') is None, acks)
    e = {x['s']: x for x in docs(W, 'castbar')[-1].get('e', [])}
    chk("A4. ... and a new castbar document says it (slot 1 the potion, slot 2 Lightning Bolt)",
        e.get(1, {}).get('k') == 'item' and e.get(1, {}).get('id') == 118 and e.get(2, {}).get('id') == 403, e)
    edit(W, 4, 28)
    chk("A5. slot 4 dropped on the empty slot 8: a move", store(W) == {1: ('item', 118), 2: ('spell', 403),
        8: ('command', 'TARGETNEARESTENEMY')}, store(W))
    edit(W, 2, 20)
    chk("A6. slot 2 dropped off the bar (20): it comes off (CB.clear)", store(W) == {1: ('item', 118),
        8: ('command', 'TARGETNEARESTENEMY')}, store(W))
    a = docs(W, 'castbarack')[-1]
    chk("A7. ... answered: castbarack op clear ok, slot 2", a.get('op') == 'clear' and a.get('ok') is True and a.get('s') == 2, a)
    chk("A8. the In combat layer untouched (the slot's own thing only)", store(W, "castBarFight") == f0, store(W, "castBarFight"))
    chk("A9. nothing else saved (the saved variables but the bar's store as they were)", ser(W) == db0)
    chk("A10. no SetCVar / binding / macro call", W.eval('SPYN') == 0, W.eval('SPYN'))


def part_b(W):
    print("\n-- B the edges")
    s0 = store(W)
    padtab(W, 39, 38, 0, 15, 1)
    W.execute('NOW = NOW + 3')
    padtab(W, 22)
    chk("B1. a target more than 2 s after the slot: nothing", store(W) == s0, store(W))
    padtab(W, 39, 38, 0, 15)
    W.execute('NOW = NOW + 3')
    padtab(W, 1, 22)
    chk("B2. a slot more than 2 s after the pick: nothing", store(W) == s0, store(W))
    padtab(W, 39, 38, 0, 15, 25, 1, 22)
    chk("B3. a slot column outside 1-24 (b111: the global slots) ends it (the next two are their own): nothing", store(W) == s0, store(W))
    padtab(W, 39, 38, 0, 15, 1, 29, 22)
    chk("B4. a target outside 20-28 / 30-31 ends it: nothing", store(W) == s0, store(W))
    edit(W, 1, 21)
    a = docs(W, 'castbarack')[-1]
    chk("B5. dropped on itself: nothing (refused 'same')", store(W) == s0 and a.get('ok') is False and a.get('why') == 'same', a)
    edit(W, 5, 23)
    a = docs(W, 'castbarack')[-1]
    chk("B6. an empty slot's move: refused 'empty'", store(W) == s0 and a.get('ok') is False and a.get('why') == 'empty', a)
    # the other fourth-page codes stay their own (35 / 36 Cooldown numbers)
    pm = 'WowCompanion.padMap'
    if W.eval('type(%s.cdNumbersOn) == "function"' % pm):
        padtab(W, 39, 38, 0, 36)
        chk("B7. the other fourth-page codes still their own (36: Cooldown numbers on)", W.eval(pm + '.cdNumbersOn()') is True)


def part_c(W):
    print("\n-- C the + (the room's put on that slot)")
    padtab(W, 39, 30)                                                        # the bar setting on (the app tells it)
    W.execute('WowCompanion.padTabCtl.enter("tabs")')
    padtab(W, 39, 29)                                                        # WoW Defaults > Tap to cast by touch
    W.execute('WowCompanion.padTabCtl.touchPos(6); NOW = NOW + 0.1')        # the slot's pick (the talents row's code 4 + 6: colPos)
    c = docs(W, 'padtabctl')[-1]['c']
    chk("C1. the room on the bar, slot 6 picked (the chooser's put goes there)", c.get('view') == 'castbar' and c.get('pos') == 6, c)
    n = len(docs(W, 'castbarack'))
    W.execute('WowCompanion.padTabCtl.touchSpell(324)')                      # the chooser's pick by touch (the spells row's taps)
    a = docs(W, 'castbarack')[n:]
    chk("C2. the put on slot 6: castbarack op put ok s 6 (what the app's addDone waits for)",
        len(a) == 1 and a[0].get('op') == 'put' and a[0].get('ok') is True and a[0].get('s') == 6 and a[0].get('f') is None, a)
    chk("C3. ... on the out-of-combat bar", store(W).get(6) == ('spell', 324), store(W))


def part_d():
    print("\n-- D no trace (the source)")
    bk = SRC["book"]
    n_loc = len(re.findall(r'(?m)^local ', bk))
    chk("D1. Book's main chunk adds no local (114, as b99)", n_loc == 114, n_loc)
    body = bk.split("P2.P4[15] = function()", 1)[1].split("\nend", 1)[0]
    chk("D2. the new code: no CVar, binding, macro or secure attribute",
        not re.search(r'SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro|SetAttribute|RunMacro', body), body[:200])
    chk("D3. it calls the bar's existing edits only (clear / move; b111: the bar's layer, nil for bar 1, 2 / 3 for bars 2 / 3)",
        'pcall(cb.clear, s, layer)' in body and 'pcall(cb.move, s, col - 20, layer)' in body and 'local layer = b > 1 and b or nil' in body)
    raw = open(F["book"], 'rb').read()
    new = raw.split(b"P2.P4[15] = function()", 1)[1].split(b"\nend", 1)[0]
    chk("D4. the new lines keep CRLF", new.count(b'\n') == new.count(b'\r\n') and new.count(b'\n') > 5)


def xstore(L, b):
    return store(L, "castBar%d" % b)


def part_e(W):
    print("\n-- E b111 bars 2 / 3 (global slots 9-24), More bars (code 15, first operand 25-27), the room by code 15 then 30 / 31")
    W.execute('WowCompanion.castBar.put(1, "spell", 403)')
    W.execute('WowCompanion.castBar.put(1, "spell", 331, 2); WowCompanion.castBar.put(3, "item", 118, 2)')
    W.execute('WowCompanion.castBar.put(8, "spell", 324, 3)')
    s1, db0 = store(W), ser(W, True)
    n_acks = len(docs(W, 'castbarack'))
    edit(W, 9, 23)
    chk("E1. global slot 9 (bar 2's slot 1) dropped on 23: a swap on bar 2 (slots 1 / 3)",
        xstore(W, 2) == {1: ('item', 118), 3: ('spell', 331)} and store(W) == s1, (xstore(W, 2), store(W)))
    a = docs(W, 'castbarack')[n_acks:]
    chk("E2. ... answered: castbarack swap ok, slot 3, b = 2", len(a) == 1 and a[0].get('op') == 'swap' and a[0].get('s') == 3 and a[0].get('b') == 2, a)
    edit(W, 11, 20)
    chk("E3. global 11 (bar 2's slot 3) off the bar (20): cleared on bar 2 only", xstore(W, 2) == {1: ('item', 118)} and store(W) == s1, xstore(W, 2))
    edit(W, 24, 21)
    chk("E4. global 24 (bar 3's slot 8) onto 21: moved to bar 3's slot 1 (never another bar)",
        xstore(W, 3) == {1: ('spell', 324)} and xstore(W, 2) == {1: ('item', 118)} and store(W) == s1, xstore(W, 3))
    x = {b['b']: {e['s']: e for e in b['e']} for b in (docs(W, 'castbar')[-1].get('x') or [])}
    chk("E5. the document's x: bar 2 slot 1 (cell 25), bar 3 slot 1 (cell 33)", x.get(2, {}).get(1, {}).get('c') == 25 and x.get(3, {}).get(1, {}).get('c') == 33, x)
    chk("E6. nothing else saved but the bars' stores", ser(W, True) == db0, ser(W, True))
    # code 15, first operand 25-27: More bars 0-2, ONE operand, no room needed (codes 7-10 stay the Collections room's)
    s2, x2, x3 = store(W), xstore(W, 2), xstore(W, 3)
    padtab(W, 39, 38, 0, 15, 27)
    chk("E7. code 15 then 27: the add-on keeps More bars = 2 (in memory)", int(W.eval('WowCompanion.padTabCtl.cbMore()')) == 2)
    padtab(W, 39, 38, 0, 15, 25)
    chk("E7b. code 15 then 25: More bars = 0", int(W.eval('WowCompanion.padTabCtl.cbMore()')) == 0)
    padtab(W, 39, 38, 0, 15, 26, 20)
    chk("E7c. code 15 then 26: More bars = 1; ONE operand: the 20 after it is no edit (no bar touched)",
        int(W.eval('WowCompanion.padTabCtl.cbMore()')) == 1
        and store(W) == s2 and xstore(W, 2) == x2 and xstore(W, 3) == x3, (store(W), xstore(W, 2), xstore(W, 3)))
    padtab(W, 39, 38, 0, 15, 27)
    padtab(W, 39, 38, 0, 15, 28)
    chk("E8. code 15 then 28 (no slot, no count): ignored (still 2), no bar touched",
        int(W.eval('WowCompanion.padTabCtl.cbMore()')) == 2 and store(W) == s2 and xstore(W, 2) == x2 and xstore(W, 3) == x3)
    padtab(W, 39, 38, 0, 9, 1)
    chk("E8b. page-4 code 9 is no More bars (codes 7-10 are the Collections room's)", int(W.eval('WowCompanion.padTabCtl.cbMore()')) == 2)
    chk("E9. More bars is never saved", 'cbMore' not in ser(W) and 'cbmore' not in ser(W))
    # 30 / 31 without the room held: nothing opens
    W.execute('WowCompanion._spellsBook.ctl.croom = false')
    view0 = (docs(W, 'padtabctl') or [{'c': {}}])[-1]['c'].get('view')
    padtab(W, 39, 38, 0, 15, 10, 30)
    view1 = (docs(W, 'padtabctl') or [{'c': {}}])[-1]['c'].get('view')
    chk("E10. code 15, global 10, then 30 without the Controller room: no page opened", view1 == view0 and view1 != 'castbar2', (view0, view1))
    W.execute('WowCompanion._spellsBook.ctl.croom = true; WowCompanion.padTabCtl.enter("tabs")')
    padtab(W, 39, 38, 0, 15, 10, 30)
    c = docs(W, 'padtabctl')[-1]['c']
    chk("E11. ... with the room: bar 2's page at slot 2, no chooser", c.get('view') == 'castbar2' and c.get('pos') == 2 and not c.get('chooser'), c)
    padtab(W, 39, 38, 0, 15, 18, 31)
    c = docs(W, 'padtabctl')[-1]['c']
    chk("E12. code 15, global 18, then 31: bar 3's page at slot 2, its chooser open (Home's +)",
        c.get('view') == 'castbar3' and c.get('pos') == 2 and (c.get('chooser') or {}).get('list') == 'spells', c)
    n = len(docs(W, 'castbarack'))
    W.execute('WowCompanion.padTabCtl.touchSpell(403)')
    a = docs(W, 'castbarack')[n:]
    chk("E13. the chooser's put lands on bar 3's slot 2 (castbarack put, s 2, b 3)",
        xstore(W, 3).get(2) == ('spell', 403) and len(a) == 1 and a[0].get('op') == 'put' and a[0].get('s') == 2 and a[0].get('b') == 3, (xstore(W, 3), a))
    chk("E14. no SetCVar / binding / macro call", W.eval('SPYN') == 0, W.eval('SPYN'))


W = boot()
part_a(W)
part_b(W)
part_c(boot())
part_e(boot())
part_d()
print("\n%d passed, %d failed" % (passes, len(fails)))
for f in fails:
    print("  FAILED: " + f)
sys.exit(1 if fails else 0)

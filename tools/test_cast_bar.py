"""THE TAP-TO-CAST BAR (GitHub #43; WowCompanion/ActionBar.lua cb1 / cb2 / cb3 / cb6, WowCompanionSpells/Book.lua b53 / b55 / b56 / b57), off-device: the REAL TapPad and the
REAL cast-bar block of ActionBar.lua (CASTBAR-BEGIN .. CASTBAR-END) under tools/wowstub.py's stubbed game, Lua 5.1 as the game's.

    python tools/test_cast_bar.py

  a the row: "castbar", 9 secure cells (cb6: 8 slots + the pick), within TapPad's ROWS_MAX; cb2 THE LAZY ROW: NOT registered at the login
    with an empty bar (the document: no pick cell, nopad, pp = padtab 39 then 19), registered by the first edit (the padtab pick,
    WC.castBarPick), a login with stored slots registers it at once; emptied later it stays (TapPad cannot give a row back);
  b an edit out of combat: the Spellbook's pick then the spell -> the first free slot, stored per character (name-realm), the cell a
    type=spell cast of that id on OUR button; the same spell again takes it off; 8 full refuses the 9th; passives / unknown refused;
  c a tap on a slot's cell casts the game's own spell (one secure action), the pick cell casts nothing;
  d in a fight: no secure call at all (the lockdown would refuse it), the edit queued, its slot dimmed (q) with no cell; after
    PLAYER_REGEN_ENABLED the queue is in the store and the cells are rebuilt;
  e another character has its own bar;
  f the cooldowns ("castcd"): the GCD / a cooldown from isActive / isOnGCD only; a secret length is never read (the learned one, else
    1.5 s for the GCD); a cooldown that ran out is gone;
  g the pick is stale after 2 s; Book hands the spell to the bar first (b53), in a full world load; Book b55: padtab 39 then 19 is the
    pick with no castbar row yet (the row then registered), 39 then another code spends the pick;
  h no trace: no SetBinding / SaveBindings / macro / CVar / PlaceAction, no Blizzard window call;
  i cb3: an old 12-slot store keeps its first 6 spells; the slot pick (WC.castBarPick(k)) puts a spell on slot k (moved off another,
    the same spell there comes off), queued in a fight; Book b56: the Bind box's third tab (padtab 39 then 26), its D-pad cursor and A,
    padtab 39 then 20-25 with the box waiting, bf-on leaves the tab, no button bound meanwhile;
  j cb6 / b57 EIGHT SLOTS (the user: "8 total, 4 per side"): a cb3 store of 6 is kept as it is, an old 12-slot one keeps its first 8;
    slots 7-8 by the slot pick and by padtab 39 then 27-28; the Bind box's D-pad walks all 8 and stops at 8.
Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, SRC, boot, boot_world, docs  # noqa: E402

AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)
BOOK = SRC["book"]

fails = 0
passes = 0
N, PICK = 8, 8                                  # cb6: 8 slots, the row's pick cell 8


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
CD = {}                                        -- spell id -> the cooldown table C_Spell.GetSpellCooldown answers
C_Spell.GetSpellCooldown = function(id) return CD[id] or { isActive = false, isOnGCD = false } end
PASSIVE = { [9999] = true }
SPELLNAME[9999] = "Some Passive"
C_Spell.IsSpellPassive = function(id) return PASSIVE[id] == true end
for i = 1, 13 do SPELLNAME[50000 + i] = "Spell " .. i end
'''


def load_block(L):
    load = L.eval('function(src) local f, e = loadstring("local WC = _G.WowCompanion\\n" .. src, "@ActionBar.lua#castbar"); '
                  'if not f then error(e) end; return f end')
    load(BLOCK)()


def tap(L, col, combat=None):
    L.execute('local c = WowCompanion.pad.rows.castbar.cells[%d]; doClick(c, "LeftButton", true); doClick(c, "LeftButton", false); '
              'NOW = NOW + 0.3' % col)


def store(L, who="Korvash-Realm"):
    t = L.eval('(WowCompanionSpellsDB.castBar or {})["%s"]' % who)
    if t is None:
        return {}
    out = {}
    for k, v in t.items():
        if isinstance(v, (int, float)):
            out[int(k)] = int(v)                    # a cb1-cb8 number (not migrated yet)
        elif v["k"] == "spell":
            out[int(k)] = int(v["id"])              # cb9: { k = "spell", id }
        else:
            out[int(k)] = (v["k"], v["key"] if v["k"] == "command" else int(v["id"]))
    return out


def last(L, typ):
    d = docs(L, 0, typ)
    return d[-1] if d else None


def edit(L, sid, cell=False, slot=None):
    """the Spellbook's route: the pick (cb2: padtab 39 + 19 -> WC.castBarPick; cell=True the row's own pick cell 8), then the spell
    (what Book hands on after the spell's two taps); slot = cb3's slot pick (padtab 39 + 20-25 -> WC.castBarPick(slot))"""
    if cell:
        tap(L, PICK)
    else:
        L.execute('WowCompanion.castBarPick(%s); NOW = NOW + 0.3' % ('' if slot is None else str(slot)))
    L.execute('WowCompanion.castBarSpell(%d)' % sid if L.eval('WowCompanion.castBarWants()') else 'STALE = true')


# ================================================================ a the row
check(len(re.findall(r'local function \w+', BLOCK)) < 60 and BLOCK.strip().startswith('--'), "the block is one do ... end (its locals scoped)")
check('\ndo\n' in BLOCK and BLOCK.rstrip().endswith('end'), "the block is wrapped in do ... end")
L = boot(["safety", "tappad"], pre=PRE)
load_block(L)
L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
nrows0 = int(L.eval('WowCompanion.pad.nrows'))
NREG = 'select(2, (function() local n = 0 for _ in pairs(WowCompanion.pad.rows) do n = n + 1 end return nil, n end)())'
nreg0 = int(L.eval(NREG))
check(L.eval('WowCompanion.pad.rows.castbar') is None, "cb2: an empty bar at the login registers NO castbar row")
d = last(L, "castbar")
check(d is not None and d.get("pick") is None and d.get("nopad") == 1 and d.get("pp") == [39, 19] and d.get("e") in ([], {})
      and d.get("v") == "cb24" and d.get("n") == N and d.get("xl") == 1 and d.get("x") is None,
      "the first document: an empty bar, no pick cell (nopad), the padtab pick 39 then 19; cb24: xl = 1, no extra bar (x)", d)
check(L.eval('WowCompanion.pad.describe().rows.castbar') is None, "describe() has no castbar row yet")
L.execute('WowCompanion.castBar.sync(); fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 5)')
check(L.eval('WowCompanion.pad.rows.castbar') is None, "a sync / fight's end with an empty bar: still no row")

# ================================================================ b edits out of combat
L.execute('QSOON = 0; WowCompanion.questsSoon = function() QSOON = QSOON + 1 end')
edit(L, 403)
check(int(L.eval('QSOON')) == 1, "cb2b: the row registered mid-session asks for the quests document again once (Home's pad copy)", L.eval('QSOON'))
row = L.eval('WowCompanion.pad.rows.castbar')
check(row is not None and bool(row.secure) and int(row.n) == 5 * N, "cb6 / cb14 / cb15 / cb24: the first edit registers the row 'castbar': 40 secure cells (8 + cell 8 + the 8 fight + the 8 party + bars 2 / 3)", row and (row.secure, row.n))
# (TapPad pad26: a ranked row takes its own row - ORDER - so the pad's nrows need not grow; the count of rows does, by one)
check(row is not None and int(row.row) < int(L.eval('WowCompanion.pad.nrows')) <= 56 and int(L.eval(NREG)) == nreg0 + 1
      and (L.eval('WowCompanion.pad.SLOT') is None or int(row.row) == int(L.eval('WowCompanion.pad.SLOT.castbar'))),
      "within ROWS_MAX (56), one row more than before (on its own row: pad26's ORDER)")
desc = L.eval('WowCompanion.pad.describe()')
check(desc['rows']['castbar'] is not None, "describe() publishes the castbar row (the app's TapBridge finds it)")
check(L.eval('WowCompanion.pad.rows.castbar.cells[1].a["type"]') is None, "an empty slot's cell has no action")
check(store(L) == {1: 403}, "the pick then Lightning Bolt: slot 1, the character's store (name-realm)", store(L))
check(L.eval('WowCompanion.pad.rows.castbar.cells[0].a["type"]') == "spell"
      and L.eval('WowCompanion.pad.rows.castbar.cells[0].a["spell"]') == 403, "slot 1's cell: type spell, the spell's id")
d = last(L, "castbar")
check(d["e"] == [{"s": 1, "id": 403, "i": 130403, "c": 0}] and d.get("pick") is None and d.get("nopad") is None,
      "the document: slot 1, its icon and its cell; cb24: no pick cell (retired)", d)
a = last(L, "castbarack")
check(a and a["ok"] is True and a["op"] == "add" and a["s"] == 1, "answered: added on slot 1", a)
edit(L, 331)
edit(L, 324)
check(int(L.eval('QSOON')) == 1, "cb2b: later edits (the row already there) do not ask again", L.eval('QSOON'))
check(store(L) == {1: 403, 2: 331, 3: 324}, "two more: slots 2 and 3", store(L))
edit(L, 331)
check(store(L) == {1: 403, 3: 324}, "Healing Wave again: taken off (the slot left empty, the others stay)", store(L))
check(L.eval('WowCompanion.pad.rows.castbar.cells[1].a["type"]') is None, "its cell has no action any more")
edit(L, 331)
check(store(L) == {1: 403, 2: 331, 3: 324}, "and on again: the first free slot", store(L))
for i in range(4, 9):
    edit(L, 50000 + i)
check(len(store(L)) == N and store(L)[8] == 50008, "cb6: 8 slots full", store(L))
edit(L, 50013)
a = last(L, "castbarack")
check(a["ok"] is False and a["why"] == "full" and 50013 not in store(L).values(), "a 9th: refused (full)", a)
check(L.eval('WowCompanion.pad.rows.castbar.cells[8].a["type"]') is None, "cell 8 (cb24: bar 3's slot 8, empty) has no action")
check(L.eval('WowCompanion.pad.rows.castbar.cells[7].a["spell"]') == 50008, "cb6: slot 8's cell (7) casts its spell")
edit(L, 9999)
check(last(L, "castbarack")["why"] == "passive", "a passive: refused (spells you cast only)")
edit(L, 123456)
check(last(L, "castbarack")["why"] == "spell", "an unknown id: refused")

# ================================================================ c taps
L.execute('ACTIONS = {}')
tap(L, 0)
acts = [dict(x) for x in L.eval('ACTIONS').values()]
check(len(acts) == 1 and acts[0]["kind"] == "spell" and acts[0]["spell"] == 403, "a tap on slot 1: one cast of Lightning Bolt", acts)
L.execute('ACTIONS = {}')
tap(L, PICK)
check(len(L.eval('ACTIONS')) == 0 and L.eval('WowCompanion.castBarWants()') is False, "cb24: cell 8 (bar 3's empty slot 8): no game action, no pick armed")
L.execute('WowCompanion.castBarPick(); NOW = NOW + 2.5')
check(L.eval('WowCompanion.castBarWants()') is False, "the pick is stale after 2 s")

# ================================================================ d in a fight
L.execute('COMBAT = true; VIOL = {}; fire("PLAYER_REGEN_DISABLED")')
edit(L, 331)                                       # off slot 2, queued
a = last(L, "castbarack")
check(a["ok"] is True and a["op"] == "remove" and a["q"] == 1 and a["s"] == 2, "in a fight: Healing Wave off, queued", a)
check(store(L).get(2) == 331, "the store unchanged until the fight ends", store(L))
d = last(L, "castbar")
s2 = [e for e in d["e"] if e["s"] == 2]
check(s2 == [{"s": 2, "q": 1}] and d.get("fight") is True, "its slot dimmed (q), no cell to tap", s2)
check(all("c" in e for e in d["e"] if e["s"] != 2), "the other slots keep their cells (frozen, still casting)")
tap(L, 0)
check(len(L.eval('VIOL')) == 0, "no secure call in the fight (the lockdown refuses none)", list(L.eval('VIOL').values()))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(2 not in store(L) and L.eval('WowCompanion.pad.rows.castbar.cells[1].a["type"]') is None,
      "after the fight: the queue in the store, the cell rebuilt", store(L))
d = last(L, "castbar")
check(not any(e.get("q") for e in d["e"]) and d.get("fight") is None, "nothing dimmed any more", d["e"])
# a full bar in a fight: an add is refused at once (nothing queued that cannot apply)
L.execute('COMBAT = true')
edit(L, 331)
edit(L, 50013)
a = last(L, "castbarack")
check(a["ok"] is False and a["why"] == "full", "in a fight: the queued add fills slot 2, a further add is refused", a)
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(store(L).get(2) == 331, "the queued add applied after the fight", store(L))

# ================================================================ e per character
L.execute('WHO = "Alt"; fire("PLAYER_ENTERING_WORLD", true, false)')
d = last(L, "castbar")
check(d["e"] == [], "another character: its own (empty) bar", d["e"])
edit(L, 324)
check(store(L, "Alt-Realm") == {1: 324} and store(L).get(3) == 324, "its edit goes to its own store", store(L, "Alt-Realm"))
L.execute('WHO = "Korvash"; fire("PLAYER_ENTERING_WORLD", true, false)')
check(len(last(L, "castbar")["e"]) == N, "back: the first character's 8")
# cb2: a bar emptied keeps its row (TapPad has no release), every cell without action
E = boot(["safety", "tappad"], pre=PRE)
load_block(E)
E.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
edit(E, 403)
edit(E, 403)
check(store(E) == {} and E.eval('WowCompanion.pad.rows.castbar') is not None and E.eval('WowCompanion.pad.rows.castbar.cells[0].a["type"]') is None,
      "cb2: emptied again: the row stays (until a reload), its cells have no action", store(E))
d = last(E, "castbar")
check(d.get("pick") is None and d.get("nopad") is None and d["e"] == [], "its document: the row there, no slots (cb24: no pick cell)", d)
# cb2: a login with stored slots registers the row at once
R = boot(["safety", "tappad"], pre=PRE + '\nWowCompanionSpellsDB = { castBar = { ["Korvash-Realm"] = { [1] = 403 } } }\n')
load_block(R)
R.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
check(R.eval('WowCompanion.pad.rows.castbar') is not None and R.eval('WowCompanion.pad.rows.castbar.cells[0].a["spell"]') == 403,
      "cb2: a login with a stored spell: the row at once, slot 1 casting it")

# ================================================================ f cooldowns
L.execute('CD[403] = { isActive = true, isOnGCD = true, duration = 1.5, startTime = NOW }; fire("SPELL_UPDATE_COOLDOWN")')
c = last(L, "castcd")
check(c and c["k"]["1"]["g"] is True and abs(c["k"]["1"]["d"] - 1.5) < 1e-6 and "e" not in c["k"]["1"], "out of a fight: the GCD, its plain length", c)
L.execute('NOW = NOW + 2; CD[403] = { isActive = false, isOnGCD = false }; fire("SPELL_UPDATE_COOLDOWN")')
c = last(L, "castcd")
check(c.get("k") is None, "ran out: nothing running", c)
L.execute('CD[331] = { isActive = true, isOnGCD = false, duration = 8, startTime = NOW }; fire("SPELL_UPDATE_COOLDOWN")')
L.execute('NOW = NOW + 9; CD[331] = { isActive = false }; fire("SPELL_UPDATE_COOLDOWN")')
L.execute('COMBAT = true; CD[403] = { isActive = true, isOnGCD = true, duration = SECRETV, startTime = SECRETV }; '
          'CD[331] = { isActive = true, isOnGCD = false, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
c = last(L, "castcd")
check(c["k"]["1"]["e"] is True and abs(c["k"]["1"]["d"] - 1.5) < 1e-6, "in a fight: the GCD's length is the learned one, marked estimated", c)
check(c["k"]["2"]["e"] is True and abs(c["k"]["2"]["d"] - 8) < 1e-6, "a secret cooldown: the length learned out of the fight (8 s)", c)
check(len(L.eval('ERRS')) == 0, "no error (a secret value was never compared)", list(L.eval('ERRS').values()))
L.execute('CD[324] = { isActive = true, isOnGCD = false, duration = SECRETV, startTime = SECRETV }; fire("SPELL_UPDATE_COOLDOWN")')
c = last(L, "castcd")
check("3" not in c["k"], "a secret cooldown never learned: nothing drawn rather than a guess", c)
L.execute('COMBAT = false')

# ================================================================ g Book hands the spell over (b53), in a full world load
check(BOOK.index('WC.castBarWants()') < BOOK.index('WC.rankUpWants()') < BOOK.index('WC.smartYWants()'),
      "Book b53: the cast bar's pick is asked first, before rank up and Smart buffs")
W, errs = boot_world(pre=PRE)
check(not errs, "the world loads", errs)
load_block(W)
W.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
check(W.eval('WowCompanion.pad.rows.castbar') is None, "the world: an empty bar, no castbar row")
W.execute('WowCompanion.pad.rows["padtab"].handler(nil, 39); WowCompanion.pad.rows["padtab"].handler(nil, 19); NOW = NOW + 0.3')
check(W.eval('WowCompanion.castBarWants()') is True and W.eval('WowCompanion.padTabCtl.srWants()') is False,
      "Book b55: padtab 39 then 19 = the cast bar's pick (the one-shot pick spent)")
W.execute('WowCompanion._spellsBookKey(403)')
check(store(W) == {1: 403}, "the pick, then the spells row's tap for Lightning Bolt: on the cast bar (not a Bind)", store(W))
check(W.eval('WowCompanion.pad.rows.castbar') is not None, "the castbar row registered by that first spell")
W.execute('NOW = NOW + 3; WowCompanion.pad.rows["padtab"].handler(nil, 39); WowCompanion.pad.rows["padtab"].handler(nil, 3); NOW = NOW + 0.3')
check(W.eval('WowCompanion.castBarWants()') is False, "39 then another code: not the cast bar's pick")
W.execute('NOW = NOW + 3; local c = WowCompanion.pad.rows.castbar.cells[8]; doClick(c, "LeftButton", true); doClick(c, "LeftButton", false); NOW = NOW + 0.3')
check(W.eval('WowCompanion.castBarWants()') is False, "cb24: a tap on cell 8 (the retired pick cell) arms no pick")
W.execute('WowCompanion.pad.rows["padtab"].handler(nil, 39); WowCompanion.pad.rows["padtab"].handler(nil, 19); NOW = NOW + 0.3')
W.execute('WowCompanion._spellsBookKey(331)')
check(store(W) == {1: 403, 2: 331}, "the padtab pick (39 then 19) still works once the row exists", store(W))
check(W.eval('WowCompanion._spellsBook.ctl.mode') != "bind", "no Bind box opened")
W.execute('NOW = NOW + 3; WowCompanion._spellsBookKey(403)')
check(store(W) == {1: 403, 2: 331}, "a later tap with no fresh pick: the book's own (the bar untouched)", store(W))

# ================================================================ i cb3: migration, the slot pick, Book b56's Bind box tab
M = boot(["safety", "tappad"], pre=PRE + '\nWowCompanionSpellsDB = { castBar = { ["Korvash-Realm"] = { [2] = 403, [4] = 331, [5] = 403, '
         '[7] = 324, [9] = 50001, [10] = 50002, [11] = 50003, [12] = 50004 }, ["Alt-Realm"] = { [1] = 324, [3] = 331 } } }\n')
load_block(M)
M.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
check(store(M) == {1: 403, 2: 331, 3: 324, 4: 50001, 5: 50002, 6: 50003, 7: 50004},
      "cb6 migration: an old 12-slot store keeps its first 8 spells (slot order, a repeat dropped) on slots 1-8", store(M))
check(store(M, "Alt-Realm") == {1: 324, 3: 331}, "another character's store (nothing past 8) is left as it was (until its own login)", store(M, "Alt-Realm"))
check(M.eval('WowCompanion.pad.rows.castbar.cells[6].a["spell"]') == 50004, "the migrated slot 7 casts its spell")
check(len(last(M, "castbar")["e"]) == 7, "its document: 7 slots")
# ================================================================ j cb6: a cb3 store of 6 kept as it is
K = boot(["safety", "tappad"], pre=PRE + '\nWowCompanionSpellsDB = { castBar = { ["Korvash-Realm"] = { [1] = 403, [2] = 331, [3] = 324, '
         '[4] = 50001, [5] = 50002, [6] = 50003 } } }\n')
load_block(K)
K.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
check(store(K) == {1: 403, 2: 331, 3: 324, 4: 50001, 5: 50002, 6: 50003}, "cb6: a cb3 store of 6 keeps its spells on their slots", store(K))
d = last(K, "castbar")
check(d.get("n") == N and len(d["e"]) == 6 and K.eval('WowCompanion.pad.rows.castbar.cells[5].a["spell"]') == 50003
      and K.eval('WowCompanion.pad.rows.castbar.cells[6].a["type"]') is None, "its document: n 8, six slots, slots 7-8 empty", d)
edit(K, 50004)
edit(K, 50005)
check(store(K).get(7) == 50004 and store(K).get(8) == 50005, "the next two go on slots 7 and 8", store(K))
edit(K, 50006, slot=7)
check(store(K).get(7) == 50006 and K.eval('WowCompanion.pad.rows.castbar.cells[6].a["spell"]') == 50006, "the slot pick on slot 7: replaced", store(K))
# the slot pick
P = boot(["safety", "tappad"], pre=PRE)
load_block(P)
P.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
edit(P, 403, slot=4)
check(store(P) == {4: 403} and P.eval('WowCompanion.pad.rows.castbar.cells[3].a["spell"]') == 403, "the slot pick: Lightning Bolt on slot 4", store(P))
a = last(P, "castbarack")
check(a["ok"] is True and a["op"] == "add" and a["s"] == 4, "answered: added on slot 4", a)
edit(P, 331)
check(store(P) == {1: 331, 4: 403}, "a pick without a slot: the first free slot as before", store(P))
edit(P, 403, slot=2)
check(store(P) == {1: 331, 2: 403} and P.eval('WowCompanion.pad.rows.castbar.cells[3].a["type"]') is None,
      "on slot 2: moved off slot 4 (one spell, one slot)", store(P))
edit(P, 324, slot=1)
check(store(P) == {1: 324, 2: 403}, "slot 1 taken: replaced", store(P))
edit(P, 324, slot=1)
check(store(P) == {2: 403}, "the same spell on its own slot: off it", store(P))
P.execute('WowCompanion.castBarPick(9); NOW = NOW + 0.3; WowCompanion.castBarSpell(331)')
check(store(P) == {1: 331, 2: 403}, "a slot past 8 is no slot: the first free one", store(P))
P.execute('COMBAT = true; VIOL = {}; fire("PLAYER_REGEN_DISABLED")')
edit(P, 324, slot=2)
a = last(P, "castbarack")
d = last(P, "castbar")
check(a["ok"] is True and a["q"] == 1 and a["s"] == 2 and store(P) == {1: 331, 2: 403}, "in a fight: the slot pick queued, the store unchanged", a)
check([e for e in d["e"] if e["s"] == 2] == [{"s": 2, "id": 324, "i": 130324, "q": 1}], "its slot dimmed, no cell", d["e"])
check(len(P.eval('VIOL')) == 0, "no secure call in the fight")
P.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(store(P) == {1: 331, 2: 324} and P.eval('WowCompanion.pad.rows.castbar.cells[1].a["spell"]') == 324, "after the fight: on slot 2", store(P))
# Book b56: the Bind box's third tab, in a full world load
B, errs = boot_world(pre=PRE)
check(not errs, "the world loads (b56)", errs)
load_block(B)
B.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
B.execute('WowCompanion._spellsBook.ctl.on = true; WowCompanion._spellsBook.ctl.mode = "bind"; '
          'WowCompanion._spellsBook.ctl.bind = { id = 403 }')
PT = 'WowCompanion.pad.rows["padtab"].handler(nil, %d); '
B.execute(PT % 39 + PT % 26 + 'NOW = NOW + 0.3')
ctl = last(B, "spellsctl")
check(B.eval('WowCompanion._spellsBook.ctl.bind.cb') is True and ctl and ctl["ctl"].get("bcb") == 1,
      "b56: padtab 39 then 26 = the box's Cast bar tab, its cursor on slot 1 (bcb)", ctl and ctl["ctl"])
B.execute('SPY = {}; WowCompanion._spellsBook.press("PADDRIGHT"); WowCompanion._spellsBook.press("PADDRIGHT"); WowCompanion._spellsBook.press("PADDUP")')
check(last(B, "spellsctl")["ctl"].get("bcb") == 3 and B.eval('WowCompanion._spellsBook.ctl.mode') == "bind",
      "the D-pad right walks the slots; up binds nothing (the box still waits)", last(B, "spellsctl")["ctl"])
check([x for x in B.eval('SPY').values()] == [], "no button bound meanwhile (no PlaceAction)", [x for x in B.eval('SPY').values()])
B.execute('WowCompanion._spellsBook.press("PAD1")')
check(store(B) == {3: 403} and B.eval('WowCompanion._spellsBook.ctl.mode') == "book" and last(B, "spellsctl")["ctl"].get("note") == "castbar-placed",
      "A: the box's spell on slot 3, the box closed to the book", store(B))
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 331 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 25 + 'NOW = NOW + 0.3')
check(store(B) == {3: 403, 6: 331} and B.eval('WowCompanion._spellsBook.ctl.mode') == "book",
      "a finger: padtab 39 then 25 with the box waiting = its spell on slot 6 at once", store(B))
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 324 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 26 + 'NOW = NOW + 0.3')
B.execute('WowCompanion._spellsBookKey("bf-on")')
check(B.eval('WowCompanion._spellsBook.ctl.bind.cb') is None and B.eval('WowCompanion._spellsBook.ctl.bind.fight') is True,
      "bf-on leaves the Cast bar tab (In combat lit)")
B.execute('WowCompanion._spellsBook.ctl.mode = "book"; WowCompanion._spellsBook.ctl.bind = nil; NOW = NOW + 3')
B.execute(PT % 39 + PT % 26 + 'NOW = NOW + 0.3')
check(B.eval('WowCompanion._spellsBook.ctl.bind') is None, "26 with no box waiting: nothing")
B.execute(PT % 39 + PT % 21 + 'NOW = NOW + 0.3; WowCompanion._spellsBookKey(324)')
check(store(B) == {2: 324, 3: 403, 6: 331}, "no box: 39 then 21 is the slot pick for the spell's two taps that follow (slot 2)", store(B))
# b56b (review): the box hands the bar the book item's ACTION id (`a`, what the spell's two taps carry), not its spell id: an overridden
# spell (spellID != actionID) would otherwise land as a second copy of itself
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 99403, a = 403 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 23 + 'NOW = NOW + 0.3')
check(store(B) == {2: 324, 4: 403, 6: 331}, "b56b: the action id goes on the bar (403 moved from slot 3 to 4, no 99403)", store(B))
# b57: slots 7-8 by padtab 39 then 27-28; the D-pad walks to slot 8 and stops there
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 50001 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 27 + 'NOW = NOW + 0.3')
check(store(B) == {2: 324, 4: 403, 6: 331, 7: 50001} and B.eval('WowCompanion._spellsBook.ctl.mode') == "book",
      "b57: padtab 39 then 27 with the box waiting = its spell on slot 7", store(B))
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 50002 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 28 + 'NOW = NOW + 0.3')
check(store(B) == {2: 324, 4: 403, 6: 331, 7: 50001, 8: 50002}, "b57: 39 then 28 = slot 8", store(B))
B.execute('WowCompanion._spellsBook.ctl.mode = "bind"; WowCompanion._spellsBook.ctl.bind = { id = 50003 }; NOW = NOW + 3')
B.execute(PT % 39 + PT % 26 + 'NOW = NOW + 0.3')
B.execute('for i = 1, 9 do WowCompanion._spellsBook.press("PADDRIGHT") end')
check(last(B, "spellsctl")["ctl"].get("bcb") == 8, "b57: the D-pad right walks all 8 and stops at 8", last(B, "spellsctl")["ctl"])
B.execute('WowCompanion._spellsBook.press("PAD1")')
check(store(B).get(8) == 50003 and B.eval('WowCompanion._spellsBook.ctl.mode') == "book", "A on slot 8: placed there", store(B))
B.execute('WowCompanion._spellsBook.ctl.mode = "book"; WowCompanion._spellsBook.ctl.bind = nil; NOW = NOW + 3')
B.execute(PT % 39 + PT % 28 + 'NOW = NOW + 0.3; WowCompanion._spellsBookKey(50004)')
check(store(B).get(8) == 50004, "no box: 39 then 28 is the slot pick for the spell's two taps that follow (slot 8)", store(B))
B.execute('NOW = NOW + 3; ' + PT % 27 + 'NOW = NOW + 0.3')
check(B.eval('WowCompanion.castBarWants()') is False, "27 without the pick: not a cast bar slot pick (Party mode's own code)")

# ================================================================ k cb24 MORE TAP-TO-CAST BARS (issue 653; the user, 2026-12-15: "I want to
# entertain that user request for multiple tap to cast bars"): bars 2 / 3 on the same row, one set each, their own per-character stores
X = boot(["safety", "tappad"], pre=PRE + '\nWowCompanionPartyPad = CreateFrame("Frame", "WowCompanionPartyPad")\n')
load_block(X)
X.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')


def xstore(L, b, who="Korvash-Realm"):
    t = L.eval('((WowCompanionSpellsDB or {})["castBar%d"] or {})["%s"]' % (b, who))
    return {} if t is None else {int(k): (int(v["id"]) if v["k"] == "spell" else (v["k"], v.get("key") or v.get("id"))) for k, v in t.items()}


def xcell(L, col, k):
    return L.eval('(function() local r = WowCompanion.pad.rows.castbar; local c = r and r.cells[%d]; return c and c.a["%s"] end)()' % (col, k))


def xdoc(L):
    L.execute('WowCompanion.castBar.send(true)')
    d = last(L, "castbar")
    return d, {x["b"]: {e["s"]: e for e in x["e"]} for x in (d.get("x") or [])}


check([int(X.eval('WowCompanion.castBar.xcol(2, %d)' % i)) for i in range(1, 9)] == list(range(25, 33))
      and [int(X.eval('WowCompanion.castBar.xcol(3, %d)' % i)) for i in range(1, 9)] == [33, 34, 35, 36, 37, 38, 39, 8],
      "k. the cells: bar 2 = 25-32, bar 3 = 33-39 then cell 8")
X.execute('WowCompanion.castBar.put(1, "spell", 403, 2)')
a = last(X, "castbarack")
check(xstore(X, 2) == {1: 403} and store(X) == {} and a["ok"] is True and a.get("b") == 2 and a["s"] == 1,
      "k. a put on bar 2 (layer 2, no Show in combat needed): its own store castBar2, bar 1 untouched, the ack says b = 2", (xstore(X, 2), store(X), a))
check(X.eval('WowCompanion.pad.rows.castbar') is not None and int(X.eval('WowCompanion.pad.rows.castbar.n')) == 40,
      "k. bar 2 alone registers the lazy row (40 cells)")
check(xcell(X, 25, "type") == "spell" and xcell(X, 25, "spell") == 403 and xcell(X, 25, "wc-n-type") == "spell"
      and xcell(X, 25, "wc-own") is None and xcell(X, 25, "wc-f-type") is None and xcell(X, 25, "wc-p-type") is None,
      "k. bar 2 slot 1's cell (25): its own spell, wc-n-* only, wc-own none (not taken for a party cell)",
      [xcell(X, 25, k) for k in ("type", "spell", "wc-n-type", "wc-own", "wc-f-type", "wc-p-type")])
check(xcell(X, 30, "wc-own") is None and xcell(X, 0, "type") is None, "k. an empty bar-2 cell (30) has no layer either; bar 1's slot 1 empty")
d, xs = xdoc(X)
check(d["e"] == [] and list(xs) == [2] and xs[2] == {1: {"s": 1, "id": 403, "i": 130403, "c": 25}} and d.get("xl") == 1,
      "k. the document: x = [{b = 2, e = [slot 1, cell 25]}], bar 3 absent (empty)", d.get("x"))
X.execute('WowCompanion.castBar.put(8, "spell", 331, 3); WowCompanion.castBar.put(1, "spell", 324, 3)')
check(xstore(X, 3) == {8: 331, 1: 324} and xcell(X, 8, "spell") == 331 and xcell(X, 33, "spell") == 324,
      "k. bar 3: slot 8 on cell 8, slot 1 on cell 33", (xstore(X, 3), xcell(X, 8, "spell"), xcell(X, 33, "spell")))
d, xs = xdoc(X)
check(sorted(xs) == [2, 3] and xs[3][8]["c"] == 8 and xs[3][1]["c"] == 33, "k. the document: bar 3's slots and their cells", d.get("x"))
# a tap = one cast of the cell's own thing
X.execute('ACTIONS = {}')
tap(X, 25)
tap(X, 8)
acts = [dict(x) for x in X.eval('ACTIONS').values()]
check([(x["kind"], x["spell"]) for x in acts] == [("spell", 403), ("spell", 331)], "k. a tap on cell 25 / cell 8: one cast each, the cell's own spell", acts)
# Party mode on: an extra cell still casts its own thing (no party layer)
X.execute('WowCompanionPartyPad:SetAttribute("wc-party", true); WowCompanionPartyPad:SetAttribute("wc-u", "party1"); ACTIONS = {}')
tap(X, 25)
acts = [dict(x) for x in X.eval('ACTIONS').values()]
check(len(acts) == 1 and acts[0]["spell"] == 403 and acts[0].get("unit") is None, "k. Party mode on: bar 2's cell casts its own spell (no unit)", acts)
X.execute('WowCompanionPartyPad:SetAttribute("wc-party", nil)')
# move / clear within a bar
X.execute('WowCompanion.castBar.move(1, 4, 2)')
check(xstore(X, 2) == {4: 403} and xcell(X, 28, "spell") == 403 and xcell(X, 25, "type") is None and store(X) == {},
      "k. a move on bar 2: slot 1 -> 4 (cell 28), bar 1 untouched", xstore(X, 2))
X.execute('WowCompanion.castBar.clear(4, 2)')
d, xs = xdoc(X)
check(xstore(X, 2) == {} and xcell(X, 28, "type") is None and list(xs) == [3], "k. cleared: bar 2 empty, gone from x (bar 3 stays)", d.get("x"))
X.execute('WowCompanion.castBar.put(1, "spell", 403, 4)')
check(store(X) == {1: 403} and xstore(X, 2) == {}, "k. an unknown layer is the bar's own (as before)", store(X))
# global slots: castcd / castev / slotsOf, the glow on both bars
X.execute('WowCompanion.castBar.put(3, "spell", 403, 2)')
check(sorted(int(v) for v in X.eval('WowCompanion.castBar.slotsOf(403)').values()) == [1, 11], "k. slotsOf: bar 1's slot 1 and bar 2's slot 3 (global 11)")
X.execute('CD[403] = { isActive = true, isOnGCD = true, duration = 1.5, startTime = NOW }; CD[324] = { isActive = true, isOnGCD = true, duration = 1.5, startTime = NOW }; fire("SPELL_UPDATE_COOLDOWN")')
c = last(X, "castcd")
check(sorted((c.get("k") or {}).keys(), key=int) == ["1", "11", "17"], "k. castcd: global slots 1 (bar 1), 11 (bar 2 slot 3), 17 (bar 3 slot 1)", c)
X.execute('NOW = NOW + 2; CD[403] = { isActive = false }; CD[324] = { isActive = false }; fire("SPELL_UPDATE_COOLDOWN")')
X.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "player", "Cast-1", 403)')
e = last(X, "castev")
check(e and e["e"] == "ok" and e["s"] == [1, 11], "k. castev: the same spell on two bars = both global slots", e)
sp = [int(v) for v in X.eval('WowCompanion.castBarStateSpells()').values()]
check(403 in sp and 331 in sp and 324 in sp, "k. the bar states' spells: bars 2 / 3 too", sp)
# in a fight: queued per bar, applied at its end (CB.flushQueue: layers 2 / 3 too)
X.execute('COMBAT = true; VIOL = {}; fire("PLAYER_REGEN_DISABLED")')
X.execute('WowCompanion.castBar.put(2, "spell", 324, 2); WowCompanion.castBar.clear(8, 3)')
a = last(X, "castbarack")
check(a["ok"] is True and a.get("q") == 1 and a.get("b") == 3, "k. in a fight: a bar-3 clear queued (q, b = 3)", a)
check(xstore(X, 2) == {3: 403} and xstore(X, 3) == {8: 331, 1: 324}, "k. the stores unchanged until the fight ends", (xstore(X, 2), xstore(X, 3)))
d, xs = xdoc(X)
check(xs[2][2] == {"s": 2, "id": 324, "i": 130324, "q": 1} and xs[3][8] == {"s": 8, "q": 1} and "c" in xs[2][3],
      "k. the queued slots dimmed (q, no cell), the others keep their cells", d.get("x"))
check(len(X.eval('VIOL')) == 0, "k. no secure call in the fight")
X.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(xstore(X, 2) == {2: 324, 3: 403} and xstore(X, 3) == {1: 324} and xcell(X, 26, "spell") == 324 and xcell(X, 8, "type") is None
      and store(X) == {1: 403}, "k. after the fight: both bars' queued edits applied (cell 26 built, cell 8 emptied), bar 1 as it was",
      (xstore(X, 2), xstore(X, 3), store(X)))
check(len(X.eval('ERRS')) == 0 and [x for x in X.eval('SPY').values()] == [], "k. no error, no trace", list(X.eval('ERRS').values()))
# a login with only bar 3 stored registers the row at once
R3 = boot(["safety", "tappad"], pre=PRE + '\nWowCompanionSpellsDB = { castBar3 = { ["Korvash-Realm"] = { [8] = { k = "spell", id = 403 } } } }\n')
load_block(R3)
R3.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
check(R3.eval('WowCompanion.pad.rows.castbar') is not None and xcell(R3, 8, "spell") == 403, "k. a login with bar 3's slot 8 stored: the row at once, cell 8 casting it")

# ================================================================ h no trace
spy = [x for x in L.eval('SPY').values()]
check(spy == [], "no trace: no SetBinding / SaveBindings / macro / CVar / PlaceAction / window call", spy)
check(not re.search(r'\b(SetBinding|SaveBindings|CreateMacro|EditMacro|SetCVar|PlaceAction|PickupSpell|ShowUIPanel|HideUIPanel)\s*\(', BLOCK),
      "the block calls none of them")
check(AB.count('pad.secureRow, "castbar"') == 1 and AB.replace(BLOCK, '').count('secureRow, "castbar"') == 0,
      "the row is built in the block only")
# ================================================================ cb12 PET RECALL ONLY (PadMap m174; the user, 2026-11-18: "I like the pet
# recall but I think we need to remove the pet smart attack, its obnoxious"): cb11's Smart pet casts are gone. Even with a padMap that
# still offered the old hooks (an add-on mix that cannot happen in one set, the worst case), a harmful spell's cell is the plain spell
# and the Start Attack cell runs its own line - nothing reads smartPetCast / smartPetCmd, no "/petattack" anywhere in ActionBar.lua
SPSTUB = r'''
WowCompanion.padMap = {
    smartPetCast = function(id) if id == 403 then return "/petattack [pet,harm,nodead]\n/cast Lightning Bolt" end end,
    smartPetCmd = function(k, b) return "/petattack [pet,harm,nodead]\n" .. b end,
    castBarCmd = function(k) if k == "STARTATTACK" then return { key = k, n = "Start Attack", i = 1, body = "/startattack" } end end,
}
'''
P = boot(["safety", "tappad"], pre=PRE + SPSTUB)
load_block(P)
P.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')
P.execute('WowCompanionSpellsDB.castBar = { ["Korvash-Realm"] = { [1] = { k = "spell", id = 403 }, [2] = { k = "spell", id = 331 }, '
          '[3] = { k = "command", key = "STARTATTACK" } } }; WowCompanion.castBar.sync(); runTimers(NOW + 1)')


def cell(i, k):
    return P.eval('WowCompanion.pad.rows.castbar.cells[%d].a["%s"]' % (i, k))


check(cell(0, "type") == "spell" and cell(0, "spell") == 403 and cell(0, "macrotext") is None,
      "cb12: a harmful spell's cell is the plain spell (no Smart pet cast)", (cell(0, "type"), cell(0, "macrotext")))
check(cell(1, "type") == "spell" and cell(1, "spell") == 331, "cb12: a helpful spell's cell: the plain spell", (cell(1, "type"), cell(1, "spell")))
check(cell(2, "macrotext") == "/startattack", "cb12: the Start Attack cell runs its own line (never the pet's)", cell(2, "macrotext"))
ABC = re.sub(r'--[^\n]*', '', AB)               # the code without its comments (the notes name what is gone)
check("/petattack" not in ABC and "smartPet" not in ABC and "spResync" not in ABC,
      "cb12: ActionBar.lua's code has no /petattack, no smartPet hook, no spResync")
CL = boot([])
check(CL.eval('function(s) local f, e = loadstring(s, "ActionBar.lua"); return e end')(AB) is None,
      "ActionBar.lua compiles as Lua 5.1 (200 locals, 60 upvalues)")

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

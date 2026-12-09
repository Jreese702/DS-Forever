"""WHAT IS SHOWN IS WHAT IS CAST (fix/attack-start-set, ActionBar cb23). The user on 1.0.49: "When I start my attack but don't actually
enter combat yet my tap to cast bar shows in combat which is good but casts the out of combat stuff which is bad".

    python tools/test_castbar_attack_start.py

The app's bar shows the In-combat set on Home's fight (an auto-attack / auto-repeat armed, the router's switch or the fight word) and
then taps a set fight slot's own FIGHT CELL (9 + slot; CastStripModel.tapCell); cb14's pre-click snippet turned that press back into
the out-of-combat thing until [combat] (the game's lockdown) held. Off-device, the REAL cast bar block of ActionBar.lua (with TapPad,
Book, PadMap, PadTabCtl) under the stubbed game, the app modelled by the document (`f`'s / `e`'s cells, the same rule as tapCell):

  a the tag cb23 + its note; the snippet reads the cell's own layer (wc-own) before [combat]; no write of the player's in the code;
  b THE CELLS: a fight cell carries wc-own "f", a party cell "p", a slot cell none;
  c THE RACES, event by event (PLAYER_ENTER_COMBAT / PLAYER_REGEN_DISABLED / _ENABLED / PLAYER_LEAVE_COMBAT, the lockdown flipped
    as the game does): the attack started before the pull casts the fight thing at once; the pull a split second later changes
    nothing (no rebuild, no attribute written); the fight's end while still swinging keeps casting the fight thing; the target's death
    (the attack over, no fight) = the slots' own; a target dying mid-fight keeps the fight set until the fight's end; an attack
    stopped with no fight; the display not yet switched (or B's give-back) taps the slot's own cell = its own thing, as shown;
    combat starting before the bar switches (the user's pick "Bar decides always") = the out-of-combat thing, as shown;
    a slot with no fight thing keeps its own; an empty slot under a fight command runs the command; Party mode still first;
  d no protected call from insecure code in a fight, no snippet error, nothing of the player's written; the attack events build
    nothing (the row's signature and every cell attribute unchanged).
Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

from lupa import lua51 as lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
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
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import GAME  # noqa: E402
PARTY = open(os.path.join(ROOT, "tools", "test_party.py"), encoding="utf-8").read()
WORLD_HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", PARTY, re.S).group(1)
STICKS = open(os.path.join(ROOT, "tools", "test_stick_binds.py"), encoding="utf-8").read()
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", STICKS, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", STICKS, re.S).group(1)
MORE = r'''
C_MountJournal = { GetMountInfoByID = function(id) return nil end, GetNumDisplayedMounts = function() return 0 end }
ITEMCOUNT = { [118] = 7 }
C_Item.GetItemNameByID = function(id) if id == 118 then return "Minor Healing Potion" end end
C_Item.GetItemCount = function(id) return ITEMCOUNT[id] or 0 end
C_Item.IsConsumableItem = function(id) return id == 118 end
-- the game's attack edges, as it orders them (the lockdown is the game's: PLAYER_REGEN_DISABLED fires just before it holds)
function attackOn() fire("PLAYER_ENTER_COMBAT"); runTimers(NOW + 0.05) end
function attackOff() fire("PLAYER_LEAVE_COMBAT"); runTimers(NOW + 0.05) end
'''
fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


def boot():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(EXTRA)
    L.execute(MORE)
    L.execute('WowCompanion = WowCompanion or {}')
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "book", "padmap", "padtabctl"):
        load(SRC[k], '@' + os.path.basename(F[k]))(os.path.basename(F[k]))
    load("local WC = _G.WowCompanion\n" + BLOCK, "@ActionBar.lua#castbar")()
    L.execute('WowCompanion.partyOk = true')
    L.execute(WORLD_HELPERS)
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 10)')
    L.execute(AFTER)
    L.execute('WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    return L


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


def bar(L):
    L.execute('WowCompanion.castBar.send(true)')
    return docs(L, 'castbar')[-1]


def cell(L, col, attr):
    return L.eval('(function() local r = WowCompanion.pad.rows.castbar; local c = r and r.cells[%d]; return c and c.a["%s"] end)()'
                  % (col, attr))


def padtab(L, *cols):
    for c in cols:
        L.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % c)


def tapcell(L, col):
    L.execute('local n0 = #ACTIONS; local c = WowCompanion.pad.rows.castbar.cells[%d]; doClick(c, "LeftButton", true); '
              'doClick(c, "LeftButton", false); RAN = (#ACTIONS > n0) and ACTIONS[n0 + 1] or false; NOW = NOW + 0.3' % col)
    if L.eval('RAN') is False:
        return None
    return L.eval('RAN.spell') or L.eval('RAN.item') or L.eval('RAN.line')


def app_cell(d, slot, shows_fight):
    """the app's CastStripModel.tapCell: a shown fight (Show on) with a set fight slot = its fight cell, else the slot's own cell"""
    f = {x['s']: x for x in d.get('f', [])}
    e = {x['s']: x for x in d.get('e', [])}
    if shows_fight and d.get('show') == 1 and slot in f:
        return f[slot].get('c')
    return e.get(slot, {}).get('c')


def app_tap(L, slot, shows_fight):
    c = app_cell(bar(L), slot, shows_fight)
    return None if c is None else tapcell(L, c)


def attrs(L):
    """every cell attribute of the castbar row (the snippet's own type / spell / ... copies left out), to prove nothing is rebuilt"""
    t = L.eval('(function() local r = WowCompanion.pad.rows.castbar; local o = {}; for col = 0, 24 do local c = r.cells[col]; '
               'if c then for k, v in pairs(c.a) do if type(k) == "string" and k:sub(1, 3) == "wc-" then '
               'o[#o + 1] = col .. ":" .. k .. "=" .. tostring(v) end end end end; table.sort(o); return table.concat(o, ";") end)()')
    return t


def clean(L, name):
    check(L.eval('#SPY') == 0 and L.eval('#VIOL') == 0 and L.eval('#SNIPERR') == 0 and list(L.eval('ERRS').values()) == [],
          name + ": no spied call (no trace), no lockdown breach, no snippet error",
          (L.eval('SPY[1]'), L.eval('VIOL[1]'), L.eval('SNIPERR[1]'), list(L.eval('ERRS').values())[:2]))


# ================================================================ a. the tag, the snippet
check('local CBV = "cb23"' in BLOCK and "cb23 WHAT IS SHOWN IS WHAT IS CAST" in BLOCK and "When I start my attack" in BLOCK,
      "a. ActionBar cast bar cb23 and its note (the user's words)")
swap = re.search(r'CB\.SWAP = \[=\[(.*?)\]=\]', BLOCK, re.S).group(1)
check('self:GetAttribute("wc-own") == "f"' in swap and 'SecureCmdOptionParse' not in swap
      and swap.index('wc-p-') < swap.index('wc-own'), "a. the snippet: Party first, then the cell's own layer; no [combat] read")
code = "\n".join(l.split("--", 1)[0] for l in BLOCK.splitlines())
check(not re.search(r'(?<![\w.:])SetBinding\s*\(', code) and 'SaveBindings' not in code and 'CreateMacro' not in code
      and 'SetCVar' not in code and 'PlaceAction' not in code and 'SetOverrideBinding' not in code,
      "a. the cast bar code writes nothing of the player's")
check('PLAYER_ENTER_COMBAT' not in code and 'PLAYER_LEAVE_COMBAT' not in code,
      "a. no swap timed on the attack events in the cast bar block (the app's display picks the cell)")

# ================================================================ b. the cells
W = boot()
check(list(W.eval('ERRS').values()) == [], "b. the world loads", list(W.eval('ERRS').values())[:2])
padtab(W, 39, 30, 39, 2)                                                   # the bar on, Show in combat on
W.execute('WowCompanion.castBar.put(1, "spell", 403)')                     # slot 1: Lightning Bolt
W.execute('WowCompanion.castBar.put(1, "spell", 331, "f")')                # fight slot 1: Healing Wave
W.execute('WowCompanion.castBar.put(2, "command", "TARGETNEARESTENEMY", "f")')   # fight slot 2 over an empty slot
W.execute('WowCompanion.castBar.put(3, "item", 118)')                      # slot 3: a potion, no fight thing
d = bar(W)
check(d.get('v') == 'cb23' and d.get('show') == 1 and app_cell(d, 1, True) == 9 and app_cell(d, 1, False) == 0
      and app_cell(d, 2, True) == 10 and app_cell(d, 2, False) is None and app_cell(d, 3, True) == 2,
      "b. the document: fight cells 9 / 10 built out of combat, slot 3 its own cell in both views", (d.get('e'), d.get('f')))
check(cell(W, 9, "wc-own") == "f" and cell(W, 10, "wc-own") == "f" and cell(W, 0, "wc-own") is None and cell(W, 2, "wc-own") is None,
      "b. wc-own: \"f\" on the fight cells, none on the slot cells", (cell(W, 9, "wc-own"), cell(W, 0, "wc-own")))
clean(W, "b")

# ================================================================ c. the races
before = attrs(W)
sig0 = W.eval('WowCompanion.castBar.sig')
check(app_tap(W, 1, False) == 403 and app_tap(W, 3, False) == "item:118" and app_tap(W, 2, False) is None,
      "c1. at rest: the slots' own (slot 2 has none)")
# 0 COMBAT STARTS BEFORE THE BAR SWITCHES (a mob pulls, no attack of ours; PLAYER_REGEN_DISABLED not yet through to the app): the bar
#   still shows the out-of-combat set and its tap casts the out-of-combat thing - as shown; once it switches, the fight thing
W.execute('fightOn()')
check(W.eval('InCombatLockdown()') is True and app_tap(W, 1, False) == 403 and app_tap(W, 3, False) == "item:118",
      "c0. combat started, the bar not switched yet: the out-of-combat thing, as shown (cb23 (b): the bar decides)")
check(app_tap(W, 1, True) == 331 and app_tap(W, 2, True) == "/targetenemy", "c0. the bar switched (the fight word arrived): the fight set")
W.execute('fightOff()')
check(app_tap(W, 1, False) == 403, "c0. the fight over: its own")
# 1 the attack started before the pull: the app shows the fight set at once (hudS aa)
W.execute('attackOn()')
check(W.eval('InCombatLockdown()') is False, "c2. (the attack armed, no lockdown yet)")
check(app_tap(W, 1, True) == 331, "c2. attack started, no combat yet: slot 1 casts its FIGHT spell (Healing Wave), as shown",
      app_tap(W, 1, True))
check(app_tap(W, 2, True) == "/targetenemy", "c2. ... fight slot 2 over an empty slot runs its command", app_tap(W, 2, True))
check(app_tap(W, 3, True) == "item:118", "c2. ... slot 3 (no fight thing) keeps its own (the potion)")
check(app_tap(W, 1, False) == 403, "c2. the display not switched yet (or B gave it back): the slot's own cell = its own thing, as shown")
# 2 the pull a split second later: nothing to swap, nothing written
W.execute('NOW = NOW + 0.2; fightOn()')
check(W.eval('InCombatLockdown()') is True and app_tap(W, 1, True) == 331 and app_tap(W, 2, True) == "/targetenemy",
      "c3. the pull 0.2 s later: still the fight set (no double swap)")
check(app_tap(W, 1, False) == 403, "c3. in the lockdown the slot's own cell (the bar still showing its own set) casts its own spell")
check(W.eval('WowCompanion.castBar.sig') == sig0 and attrs(W) == before, "c3. no rebuild, no attribute written on the attack / pull edges")
# 3 the fight ends while still swinging
W.execute('fightOff()')
check(W.eval('InCombatLockdown()') is False and app_tap(W, 1, True) == 331,
      "c4. the fight over, the attack still on (the app still shows In combat): the fight spell")
# 4 the target dies: the attack stops, no fight
W.execute('attackOff()')
check(app_tap(W, 1, False) == 403 and app_tap(W, 2, False) is None, "c5. the target died (PLAYER_LEAVE_COMBAT, no fight): the slots' own")
# 5 an attack stopped with no fight at all
W.execute('attackOn()')
check(app_tap(W, 1, True) == 331, "c6. a new attack: the fight spell")
W.execute('attackOff()')
check(app_tap(W, 1, False) == 403, "c6. stopped before any fight: the own spell again")
# 6 the target dies mid-fight (the attack stops, the lockdown holds: the app keeps the fight word), then the fight ends
W.execute('attackOn(); fightOn(); attackOff()')
check(W.eval('InCombatLockdown()') is True and app_tap(W, 1, True) == 331, "c7. a target died mid-fight: the fight set to the fight's end")
W.execute('fightOff()')
check(app_tap(W, 1, False) == 403, "c7. ... then its own")
check(W.eval('WowCompanion.castBar.sig') == sig0 and attrs(W) == before, "c8. after every sequence: the same cells, nothing rebuilt")
clean(W, "c")

# Party mode keeps its first word on a fight cell (Party > In combat > own)
W.execute('WowCompanion.castBar.put(1, "spell", 8004, "p")')               # party slot 1: Lesser Healing Wave
W.execute('party({ { "Thrall", "SHAMAN" }, { "Elyse", "PRIEST" } }); advance(0.5)')
W.execute('clickName("WowCompanionPartyOn", true); clickName("WowCompanionPartyOn", false); advance(0.3)')
W.execute('attackOn()')
check(tapcell(W, 9) == 8004, "c9. Party mode on: a fight cell still casts the party thing first", tapcell(W, 9))
W.execute('attackOff()')
clean(W, "c9")

print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

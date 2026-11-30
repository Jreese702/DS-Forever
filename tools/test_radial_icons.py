"""A SPELL RADIAL'S BUTTONS WEAR ITS PICKED SPELL (Radial.lua q9, PadMap m210, ActionBar cb19 / nbar37), off-device: the REAL add-on
files under tools/wowstub.py's stubbed game (Lua 5.1, lupa).

    python tools/test_radial_icons.py            (RADIAL_ICONS_ADDONS=<dir> runs it against another copy of the add-ons)

The user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast". Proven here:
  1 the sradial list says each radial's shown spell (`p`): its first spell until one is cast from its wheel, then that one; a spell taken
    off the radial falls back to the first; an empty radial has none;
  2 a radial's command on a button (the padmap's slot, PadMap's slotAt view) carries that spell (`sid`) and wears its icon - never the
    book (133741) while the radial holds a spell; a cast from the wheel moves it at once (the padmap is sent again);
  3 the tap-to-cast bar: the command's slot carries the spell (`ms`) and its icon; CB.cdSpell gives it (its cooldown, its state);
  4 padMapFightSpells lists it (the state by spell id: usable / mana / range);
  5 the top bar (NB.resolve): a radial command is that spell (kind spell: its picture, sweeps, tints, trigcd's place), an In-combat entry
    over it keeps it as its Otherwise, any other command stays its icon;
  6 a pick in a fight changes no cell (the secure row is not built again) and writes nothing of the game's.
Exit code 1 on a failure."""
import json
import os
import re
import sys

from lupa import lua51 as lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADDONS = os.environ.get("RADIAL_ICONS_ADDONS") or os.path.join(ROOT, "companion", "app", "src", "main", "assets", "companion", "addons")
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import GAME  # noqa: E402
PARTY = open(os.path.join(ROOT, "tools", "test_party.py"), encoding="utf-8").read()
WORLD_HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", PARTY, re.S).group(1)
STICKS = open(os.path.join(ROOT, "tools", "test_stick_binds.py"), encoding="utf-8").read()
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", STICKS, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", STICKS, re.S).group(1)
FILES = [("WowCompanion", "Safety.lua"), ("WowCompanion", "TapPad.lua"), ("WowCompanionSpells", "Book.lua"),
         ("WowCompanionSpells", "PadMap.lua"), ("WowCompanionSpells", "PadTabCtl.lua"), ("WowCompanionSpells", "Radial.lua")]
AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)
BOOK_ICON = 133741
SR = 'WowCompanion.spellRadial'
fails = passes = 0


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
    L.execute('WowCompanion.partyOk = true')
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for d, f in FILES:
        load(open(os.path.join(ADDONS, d, f), encoding="utf-8").read(), '@' + f)(f)
    load("local WC = _G.WowCompanion\n" + BLOCK, "@ActionBar.lua#castbar")()
    L.execute(WORLD_HELPERS)
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 10)')
    L.execute(AFTER)
    return L


def ev(L, expr):
    """an expression's value, None when it throws (an add-on without the hook: a FAIL, not a stop)"""
    try:
        return L.eval(expr)
    except Exception:
        return None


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


def last(L, typ):
    d = docs(L, typ)
    return d[-1] if d else None


def radial_list(L):
    d = last(L, 'sradial')
    return {x['u']: x for x in d['r']['list']} if d else {}


def icon_of(L, sid):
    """the spell's icon as the game says it (its info's iconID, else its texture)"""
    for x in radial_list(L).values():
        for it in x.get('items', []):
            if it.get('id') == sid and it.get('i'):
                return it.get('i')
    return L.eval('C_Spell.GetSpellTexture(%d)' % sid)


def pad_slot(L, set_, pos):
    d = last(L, 'padmap')
    if not d:
        return None
    for row in d['m']['sets']:
        if row and row.get('set') == set_:
            sl = row['slots']
            for v in (sl.values() if isinstance(sl, dict) else sl):
                if isinstance(v, dict) and v.get('pos') == pos:
                    return v
    return None


def cast_from_wheel(L, sid):
    """the player's tap on the spell's cell (the secure row's click: the add-on's own callback after the game's cast)"""
    col = None
    for x in radial_list(L).values():
        for it in x.get('items', []):
            if it.get('id') == sid and it.get('col') is not None:
                col = it['col']
    if col is None:
        return False
    L.execute('WowCompanion.pad.rows.sradial.onClick(%d)' % col)
    return True


def cb_entry(L, slot):
    L.execute('WowCompanion.castBar.send(true)')
    d = last(L, 'castbar')
    for e in d.get('e', []):
        if e.get('s') == slot:
            return e
    return None


# ---------------------------------------------------------------- 1-4: the add-on's documents carry the pick
W = boot()
W.execute(SR + '.put(1, 1, 403); ' + SR + '.put(1, 2, 331); ' + SR + '.put(1, 3, 324); runTimers(NOW + 5); ' + SR + '.emit(true)')
ok = W.eval('WowCompanion.padMap.putCommand(1, 2, 1, "DSSRADIAL")')
W.execute('runTimers(NOW + 2); WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
check(ok is True, "the radial's command goes on ZL + Left (the overlay)", ok)
rl = radial_list(W)
check(rl.get(1, {}).get('p') == 403, "1a. the list says radial 1's shown spell: its first (403) before any cast", rl.get(1, {}).get('p'))
v = pad_slot(W, 2, 1)
i403 = icon_of(W, 403)
check(v is not None and v.get('kind') == 'command' and v.get('key') == 'DSSRADIAL' and v.get('sid') == 403,
      "2a. the padmap's slot: the radial's command carries its shown spell (sid 403)", v)
check(v is not None and i403 and v.get('i') == i403 and v.get('i') != BOOK_ICON, "2b. ... and wears that spell's icon, not the book",
      (v and v.get('i'), i403))
sh = ev(W, SR + '.shown(1)')
check(sh is not None and sh[0] == 403 and sh[1] == i403, "1b. WC.spellRadial.shown(1) = its first spell and its icon", sh)

n_pad = len(docs(W, 'padmap'))
cast_ok = cast_from_wheel(W, 331)
W.execute('runTimers(NOW + 1)')
check(cast_ok and radial_list(W).get(1, {}).get('p') == 331, "1c. a cast of 331 from the wheel: the list's pick is 331",
      (cast_ok, radial_list(W).get(1, {}).get('p')))
v = pad_slot(W, 2, 1)
check(len(docs(W, 'padmap')) > n_pad and v is not None and v.get('sid') == 331 and v.get('i') == icon_of(W, 331),
      "2c. the padmap is sent again at once: the button wears 331 (its id and icon)", (len(docs(W, 'padmap')) - n_pad, v and v.get('sid'), v and v.get('i')))
view = ev(W, 'WowCompanion.padMap.slotAt(1, 2, 1)')
check(view is not None and view['sid'] == 331 and view['i'] == icon_of(W, 331), "2d. PadMap's slotAt view (the top bar's read) says the same",
      view and (view['sid'], view['i']))
check(W.eval('WowCompanionSpellsDB.sradials[WHO .. "-" .. REALM][1].p') == 331, "1d. the pick is kept in the character's own store",
      W.eval('WowCompanionSpellsDB.sradials[WHO .. "-" .. REALM][1].p'))

# 3: the tap-to-cast bar
W.execute('WowCompanion.castBar.put(2, "command", "DSSRADIAL"); runTimers(NOW + 1)')
e = cb_entry(W, 2)
check(e is not None and e.get('k') == 'command' and e.get('key') == 'DSSRADIAL' and e.get('ms') == 331 and e.get('i') == icon_of(W, 331),
      "3a. the cast bar's slot: the radial's command carries the pick (ms 331) and its icon", e)
check(ev(W, 'WowCompanion.castBar.cdSpell({ k = "command", key = "DSSRADIAL" })') == 331,
      "3b. CB.cdSpell of the radial's command = the pick (its cooldown and state)")
check(ev(W, 'WowCompanion.castBar.cdSpell({ k = "command", key = "DSMAP" })') is None, "3c. any other command still has none")
sp = W.eval('WowCompanion.castBarStateSpells()')
check(331 in [sp[i] for i in range(1, len(sp) + 1)], "3d. the cast bar's state spells list the pick", [sp[i] for i in range(1, len(sp) + 1)])

# 4: the states by spell id
fs = W.eval('WowCompanion.padMapFightSpells()')
check(331 in [fs[i] for i in range(1, len(fs) + 1)], "4. padMapFightSpells lists the pick (hudS.fs: its usable / mana / range)",
      [fs[i] for i in range(1, len(fs) + 1)])

# 6: a pick in a fight: no cell built again, nothing of the game's written
cells_before = [W.eval('(function() local c = WowCompanion.pad.rows.sradial.cells[%d]; return c and c.a.spell end)()' % c) for c in range(0, 4)]
W.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); runTimers(NOW + 1)')
cast_from_wheel(W, 324)
W.execute('runTimers(NOW + 1)')
cells_after = [W.eval('(function() local c = WowCompanion.pad.rows.sradial.cells[%d]; return c and c.a.spell end)()' % c) for c in range(0, 4)]
check(radial_list(W).get(1, {}).get('p') == 324 and (pad_slot(W, 2, 1) or {}).get('sid') == 324,
      "6a. in a fight a cast from the wheel still moves the picture (display only)", (radial_list(W).get(1, {}).get('p'), pad_slot(W, 2, 1)))
check(cells_before == cells_after, "6b. ... and the secure cells are untouched", (cells_before, cells_after))
check(W.eval('#VIOL') == 0 and W.eval('#SPY') == 0, "6c. no lockdown breach, no spied game write", (W.eval('VIOL[1]'), W.eval('SPY[1]')))
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')

# 1e / 1f: the pick taken off the radial -> the first; an empty radial -> the command's own icon
idx = [W.eval(SR + '.get(1, %d)' % i) for i in (1, 2, 3)].index(324) + 1
W.execute(SR + '.clear(1, %d); runTimers(NOW + 1)' % idx)
check(radial_list(W).get(1, {}).get('p') == 403 and (pad_slot(W, 2, 1) or {}).get('sid') == 403,
      "1e. the pick taken off the radial: back to its first spell", (radial_list(W).get(1, {}).get('p'), pad_slot(W, 2, 1)))
W.execute(SR + '.clear(1, 1); ' + SR + '.clear(1, 1); runTimers(NOW + 1)')
v = pad_slot(W, 2, 1) or {}
check(radial_list(W).get(1, {}).get('p') is None and v.get('sid') is None and v.get('i') == BOOK_ICON,
      "1f. an empty radial: no shown spell, the command's own icon", (radial_list(W).get(1, {}).get('p'), v.get('sid'), v.get('i')))

# ---------------------------------------------------------------- 5: the top bar (NB.resolve over PadMap's view)
try:
    import test_nintendo_bar as NBT  # noqa: E402
    NBT.AB = os.path.join(ADDONS, "WowCompanion", "ActionBar.lua")
    NBT.SAFETY = os.path.join(ADDONS, "WowCompanion", "Safety.lua")
    T = NBT.boot(with_hub=False)
    T.execute('PADMAP[3] = { [4] = { kind = "command", key = "DSSRADIAL", i = 136052, sid = 331 }, '
              '[5] = { kind = "command", key = "DSMAP", i = 134269 }, '
              '[6] = { kind = "combat", ov = true, base = "command", c = { n = "Flame Shock", id = 8050, i = 135813 }, '
              '        o = { n = "Spell Radial", i = 136052, sid = 331 } } }')
    res = T.eval('function(set, p, fight) local e = WowCompanion.nbar.resolve(set, p, nil, 1, fight, false, false, nil); '
                 'return e.kind, e.id, e.icon end')
    k, i, ic = res(3, 4, False)
    check(k == 'spell' and i == 331 and ic == 136052, "5a. the top bar: a radial command is its shown spell (kind spell, id, icon)", (k, i, ic))
    k, i, ic = res(3, 5, False)
    check(k == 'icon' and ic == 134269, "5b. any other command stays its icon", (k, i, ic))
    k, i, ic = res(3, 6, False)
    check(k == 'spell' and i == 331, "5c. an In-combat entry over a radial command: out of a fight its Otherwise is the radial's spell", (k, i, ic))
    k, i, ic = res(3, 6, True)
    check(k == 'spell' and i == 8050, "5d. ... in a fight the In-combat spell, as before", (k, i, ic))
except Exception as ex:                                          # the Nintendo bar's own harness is needed for this part
    check(False, "5. the top bar's harness ran", repr(ex)[:200])

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

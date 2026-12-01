"""A SPELL RADIAL'S BUTTONS WEAR ITS CHOSEN ICON (Radial.lua q10, PadMap m213, Book b91, ActionBar cb19 / nbar37), off-device: the REAL
add-on files under tools/wowstub.py's stubbed game (Lua 5.1, lupa).

    python tools/test_radial_icons.py            (RADIAL_ICONS_ADDONS=<dir> runs it against another copy of the add-ons)

The user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast" - the icon CHOSEN for the
radial in the Controller room. Proven here:
  1 the app tells a radial's chosen icon by touch (padtab page 4: 39, 38, 0, then 15 + the radial, then six base-16 digits alternating
    columns 0-15 / 16-31); the add-on keeps it per character and the list says it (`ic`); a late or foreign tap ends the digits;
  2 a radial's command on a button (the padmap's slot, slotAt) wears that icon, with the spell of the radial wearing it (`sid`: its
    state, cooldown, rank), or none when no spell of the radial wears it; no chosen icon = its first spell; never the book while the
    radial holds a spell; a cast from the wheel changes nothing (no last-cast pick);
  3 the tap-to-cast bar: the same icon, `ms` = that spell or none; CB.cdSpell the same;
  4 padMapFightSpells lists the spell (its state by spell id);
  5 the top bar (NB.resolve): a radial command with a spell is that spell, with the icon alone a plain icon, any other command its icon;
  6 nothing secure: the cells untouched, no lockdown breach, no game write.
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
OTHER = 134400                 # an icon no spell of the radial wears (the question mark)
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
        return {}
    for row in d['m']['sets']:
        if row and row.get('set') == set_:
            sl = row['slots']
            for v in (sl.values() if isinstance(sl, dict) else sl):
                if isinstance(v, dict) and v.get('pos') == pos:
                    return v
    return {}


def cb_entry(L, slot):
    L.execute('WowCompanion.castBar.send(true)')
    d = last(L, 'castbar')
    for e in d.get('e', []):
        if e.get('s') == slot:
            return e
    return {}


def tap(L, col, dt=0.3):
    L.execute('WowCompanion.pad.rows.padtab.handler(nil, %d); NOW = NOW + %s' % (col, dt))


def set_icon(L, r, fid, cols=None):
    """the app's taps: padtab 39, 38, 0, 15 + r, then the six digits (or [cols] as given)"""
    for c in (39, 38, 0, 15 + r):
        tap(L, c)
    if cols is None:
        cols = [((fid >> (4 * (5 - n))) & 15) + (0 if n % 2 == 0 else 16) for n in range(6)]
    for c in cols:
        tap(L, c)
    L.execute('runTimers(NOW + 1)')


def shown(L, r=1):
    v = ev(L, SR + '.shown(%d)' % r)
    return tuple(v) if isinstance(v, tuple) else (v, None)


def ids(t):
    return [t[i] for i in range(1, len(t) + 1)] if t is not None else []


W = boot()
W.execute(SR + '.put(1, 1, 403); ' + SR + '.put(1, 2, 331); ' + SR + '.put(1, 3, 324); runTimers(NOW + 5); ' + SR + '.emit(true)')
ok = W.eval('WowCompanion.padMap.putCommand(1, 2, 1, "DSSRADIAL")')
W.execute('WowCompanion.castBar.put(2, "command", "DSSRADIAL"); runTimers(NOW + 2); WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
check(ok is True, "the radial's command goes on ZL + Left (the overlay) and on cast bar slot 2", ok)
i403, i331, i324 = icon_of(W, 403), icon_of(W, 331), icon_of(W, 324)

# 2a / 2b: no chosen icon -> the first spell
v = pad_slot(W, 2, 1)
check(v.get('kind') == 'command' and v.get('sid') == 403 and v.get('i') == i403 and v.get('i') != BOOK_ICON,
      "2a. no chosen icon: the button wears the radial's first spell (sid 403, its icon), not the book", (v.get('sid'), v.get('i')))
check(shown(W) == (403, i403), "2b. WC.spellRadial.shown(1) = the first spell and its icon", shown(W))

# 1a-1c / 2c-4: the chosen icon by touch (Healing Wave's: one of the radial's spells)
n_pad = len(docs(W, 'padmap'))
set_icon(W, 1, i331)
ack = [a for a in docs(W, 'padack') if a.get('op') == 'ricon']
check(bool(ack) and ack[-1].get('ok') is True and ack[-1].get('r') == 1 and ack[-1].get('i') == i331,
      "1a. page 4, code 16, six digits: the add-on takes radial 1's icon (padack ricon)", ack[-1] if ack else None)
check(radial_list(W).get(1, {}).get('ic') == i331, "1b. the list says the icon the add-on holds (ic)", radial_list(W).get(1, {}).get('ic'))
check(ev(W, 'WowCompanionSpellsDB.sradials[WHO .. "-" .. REALM][1].ic') == i331, "1c. kept in the character's own store")
v = pad_slot(W, 2, 1)
check(len(docs(W, 'padmap')) > n_pad and v.get('i') == i331 and v.get('sid') == 331,
      "2c. the padmap is sent again: the chosen icon, with the spell wearing it (sid 331: its state / cooldown / rank)", (v.get('i'), v.get('sid')))
view = ev(W, 'WowCompanion.padMap.slotAt(1, 2, 1)')
check(view is not None and view['sid'] == 331 and view['i'] == i331, "2d. PadMap's slotAt (the top bar's read) says the same",
      view and (view['sid'], view['i']))
e = cb_entry(W, 2)
check(e.get('k') == 'command' and e.get('i') == i331 and e.get('ms') == 331, "3a. the cast bar's slot: the chosen icon, ms 331", e)
check(ev(W, 'WowCompanion.castBar.cdSpell({ k = "command", key = "DSSRADIAL" })') == 331, "3b. CB.cdSpell = 331 (its cooldown, its state)")
check(ev(W, 'WowCompanion.castBar.cdSpell({ k = "command", key = "DSMAP" })') is None, "3c. any other command still has none")
check(331 in ids(ev(W, 'WowCompanion.padMapFightSpells()')), "4a. padMapFightSpells lists 331 (hudS.fs)", ids(ev(W, 'WowCompanion.padMapFightSpells()')))

# 2e: a cast from the wheel changes nothing (no last-cast pick)
col403 = [it['col'] for it in radial_list(W)[1]['items'] if it['id'] == 403][0]
W.execute('WowCompanion.pad.rows.sradial.onClick(%d); runTimers(NOW + 1)' % col403)
check(pad_slot(W, 2, 1).get('sid') == 331 and 'p' not in radial_list(W).get(1, {}),
      "2e. a cast of 403 from the wheel: the button keeps the chosen icon's spell (no last-cast pick)", pad_slot(W, 2, 1))

# 2f / 3d / 4b: an icon no spell of the radial wears: the icon alone, no state
set_icon(W, 1, OTHER)
v = pad_slot(W, 2, 1)
check(v.get('i') == OTHER and v.get('sid') is None, "2f. an icon none of its spells wears: that icon, no spell (no cooldown, no state)",
      (v.get('i'), v.get('sid')))
e = cb_entry(W, 2)
check(e.get('i') == OTHER and e.get('ms') is None and ev(W, 'WowCompanion.castBar.cdSpell({ k = "command", key = "DSSRADIAL" })') is None,
      "3d. the cast bar: that icon, no ms, no cdSpell", e)
check(not any(x in ids(ev(W, 'WowCompanion.padMapFightSpells()')) for x in (403, 331, 324)), "4b. ... and no radial spell's state is asked for")

# 1e / 1f: the digits' guards
set_icon(W, 1, 0, cols=[0, 3])                                          # a 3 where 16-31 was wanted: the digits end there
check(radial_list(W).get(1, {}).get('ic') == OTHER, "1e. a digit on the wrong half ends the digits (nothing set)", radial_list(W).get(1, {}).get('ic'))
for c in (39, 38, 0, 16, 0):
    tap(W, c)
tap(W, 16, 3)
tap(W, 0, 3)
W.execute('runTimers(NOW + 1)')
check(radial_list(W).get(1, {}).get('ic') == OTHER, "1f. a digit later than 2 s ends the digits (nothing set)", radial_list(W).get(1, {}).get('ic'))

# 1g: 0 clears it -> the first spell again
set_icon(W, 1, 0)
v = pad_slot(W, 2, 1)
check(radial_list(W).get(1, {}).get('ic') is None and v.get('sid') == 403 and v.get('i') == i403,
      "1g. icon 0 clears the choice: the first spell again", (radial_list(W).get(1, {}).get('ic'), v.get('sid')))

# 6: in a fight the icon may still be told (display only); the cells stay as they were
cell = '(function() local c = WowCompanion.pad.rows.sradial.cells[%d]; return c and c.a.spell end)()'
cells_before = [W.eval(cell % c) for c in range(0, 4)]
W.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); runTimers(NOW + 1)')
set_icon(W, 1, i324)
cells_after = [W.eval(cell % c) for c in range(0, 4)]
check(pad_slot(W, 2, 1).get('sid') == 324, "6a. in a fight a chosen icon still changes the picture (display only)", pad_slot(W, 2, 1))
check(cells_before == cells_after, "6b. ... the secure cells untouched", (cells_before, cells_after))
check(W.eval('#VIOL') == 0 and W.eval('#SPY') == 0, "6c. no lockdown breach, no spied game write", (W.eval('VIOL[1]'), W.eval('SPY[1]')))
W.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 1)')

# 2g / 2h: an empty radial: its chosen icon, else the command's own
W.execute(SR + '.clear(1, 1); ' + SR + '.clear(1, 1); ' + SR + '.clear(1, 1); runTimers(NOW + 1)')
v = pad_slot(W, 2, 1)
check(v.get('i') == i324 and v.get('sid') is None, "2g. an empty radial with a chosen icon: that icon, no spell", (v.get('i'), v.get('sid')))
set_icon(W, 1, 0)
v = pad_slot(W, 2, 1)
check(v.get('i') == BOOK_ICON and v.get('sid') is None, "2h. an empty radial, no chosen icon: the command's own icon", (v.get('i'), v.get('sid')))

# ---------------------------------------------------------------- 5: the top bar (NB.resolve over PadMap's view)
try:
    import test_nintendo_bar as NBT  # noqa: E402
    NBT.AB = os.path.join(ADDONS, "WowCompanion", "ActionBar.lua")
    NBT.SAFETY = os.path.join(ADDONS, "WowCompanion", "Safety.lua")
    T = NBT.boot(with_hub=False)
    T.execute('PADMAP[3] = { [4] = { kind = "command", key = "DSSRADIAL", i = 136052, sid = 331 }, '
              '[5] = { kind = "command", key = "DSMAP", i = 134269 }, [7] = { kind = "command", key = "DSSRADIAL", i = %d }, '
              '[6] = { kind = "combat", ov = true, base = "command", c = { n = "Flame Shock", id = 8050, i = 135813 }, '
              '        o = { n = "Spell Radial", i = 136052, sid = 331 } } }' % OTHER)
    res = T.eval('function(set, p, fight) local e = WowCompanion.nbar.resolve(set, p, nil, 1, fight, false, false, nil); '
                 'return e.kind, e.id, e.icon end')
    k, i, ic = res(3, 4, False)
    check(k == 'spell' and i == 331 and ic == 136052, "5a. the top bar: a radial command with its spell is that spell (kind spell, id, icon)", (k, i, ic))
    k, i, ic = res(3, 7, False)
    check(k == 'icon' and ic == OTHER, "5b. a radial command with an icon none of its spells wears: that icon alone (no state)", (k, i, ic))
    k, i, ic = res(3, 5, False)
    check(k == 'icon' and ic == 134269, "5c. any other command stays its icon", (k, i, ic))
    k, i, ic = res(3, 6, False)
    check(k == 'spell' and i == 331, "5d. an In-combat entry over a radial command: out of a fight its Otherwise is the radial's spell", (k, i, ic))
    k, i, ic = res(3, 6, True)
    check(k == 'spell' and i == 8050, "5e. ... in a fight the In-combat spell, as before", (k, i, ic))
except Exception as ex:                                          # the Nintendo bar's own harness is needed for this part
    check(False, "5. the top bar's harness ran", repr(ex)[:200])

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

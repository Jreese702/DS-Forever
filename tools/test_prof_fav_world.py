"""Professions p29 FAVORITES END TO END (feat/professions-pass; the user, 2026-12-07, picking the list's category rail: "a but also let me
mark favorites"). The REAL Professions.lua / Interact.lua / Bags.lua under tools/wowstub.py's STRICT game, the world of
tools/test_prof_space_world.py (its setup, shared):

  - the control row has `fav` (its last free column) and the room holds Select (PADBACK) as an extra key, the shoulders as before (tabs);
  - ctl fav with a recipe selected marks it: ack fav ok on; WowCompanionDB.profFav[name-realm]["165"][rid] = true; the book's `fav` lists it;
    again unmarks it (the store cleared, no `fav`);
  - PER CHARACTER: another character's book has none of them; the first character's come back;
  - no recipe selected: refused, nothing stored;
  - Select while the room holds is the room's press (profpad k = PADBACK), never the game's;
  - Select set as an emulated modifier (GamePadEmulateShift): not taken, the shoulders still are;
  - no game action at all (no CraftRecipe, no protected call), no lockdown breach, no spied call, no Lua error.

    python -B tools/test_prof_fav_world.py
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
# the world's setup (files, stubs, helpers) is test_prof_space_world.py's, up to its first section
_src = open(os.path.join(HERE, "test_prof_space_world.py"), encoding="utf-8").read()
exec(compile(_src.split("# ---------------------------------------------------------------- 1.")[0], "test_prof_space_world.py", "exec"))

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


def book(L):
    return last(L, 'profrec').get('p') or {}


def favs(L):
    return list((book(L).get('fav') or {}).values()) if isinstance(book(L).get('fav'), dict) else (book(L).get('fav') or [])


def stored(L, who, rid):
    return L.eval('(function(w, r) local d = WowCompanionDB and WowCompanionDB.profFav; d = d and d[w]; d = d and d["165"]; '
                  'return d and d[tostring(r)] end)')(who, rid)


W = world()
me = W.eval('WowCompanion.charKey and WowCompanion.charKey() or (UnitName("player") .. "-" .. GetRealmName())')
check(slot(W, "profctl", "fav") is not None, "the control row has `fav`", slot(W, "profctl", "fav"))
ex = lst(W, 'WowCompanion.capture.state().spec and WowCompanion.capture.state().spec.extra') if W.eval('WowCompanion.capture.state().spec ~= nil') else None
prof = last(W, 'prof').get('p') or {}
check(prof.get('tabs') is True, "the shoulders still taken (tabs)", prof.get('tabs'))
check(not favs(W), "no favorites at first", favs(W))

# no recipe selected: refused
rtap(W, "prof", slot(W, "profctl", "fav"))
a = ack(W, 'fav')
check(a.get('ok') is False and a.get('why') == 'no recipe selected', "no recipe selected: refused", a)

# mark
check(select_recipe(W), "Light Armor Kit selected")
rtap(W, "prof", slot(W, "profctl", "fav"))
W.execute('advance(1)')
a = ack(W, 'fav')
check(a.get('ok') is True and a.get('on') is True and a.get('id') == 2152, "ctl fav: marked (ack on)", a)
check(stored(W, me, 2152) is True, "kept under this character and Leatherworking (WowCompanionDB.profFav)", stored(W, me, 2152))
check(favs(W) == [2152], "the book lists it (fav)", favs(W))

# per character
W.execute('WowCompanion.charKey = function() return "Alt-Realm" end; WowCompanion.__testEmit = true')
W.execute('fire("TRADE_SKILL_LIST_UPDATE"); advance(2)')
check(not favs(W), "PER CHARACTER: another character's book has none", favs(W))
check(stored(W, "Alt-Realm", 2152) is None, "... and nothing stored for it", stored(W, "Alt-Realm", 2152))
W.execute('WowCompanion.charKey = function() return "%s" end' % me)
W.execute('fire("TRADE_SKILL_LIST_UPDATE"); advance(2)')
check(favs(W) == [2152], "the first character's favorite comes back", favs(W))

# unmark
rtap(W, "prof", slot(W, "profctl", "fav"))
W.execute('advance(1)')
a = ack(W, 'fav')
check(a.get('ok') is True and a.get('on') is False, "ctl fav again: unmarked (ack on = false)", a)
check(stored(W, me, 2152) is None and not favs(W), "the store cleared, no fav in the book", (stored(W, me, 2152), favs(W)))

# Select is the room's press while it holds
n0 = len(docs(W, 0, 'profpad'))
pad(W, "PADBACK")
pp = [d for d in docs(W, 0, 'profpad')[n0:] if d.get('k') == 'PADBACK']
check(len(pp) == 1, "Select while the room holds: relayed to the app (profpad PADBACK)", docs(W, 0, 'profpad')[n0:])
check(crafts(W) == 0, "no game action (no craft)", crafts(W))
check(clean(W) == {}, "no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))

# Select as the player's emulated Shift: not taken
W2_pre = PRE + 'C_CVar = setmetatable({ GetCVar = function(n) if n == "GamePadEmulateShift" then return "PADBACK" end end }, { __index = function() return STUB end })\n'
L2, errs = boot_world(files=FILES, pre=W2_pre, login=LOGIN)
L2.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1); fire("TRADE_SKILL_SHOW"); advance(1)')
rtap(L2, "prof", slot(L2, "profctl", "page"))
n0 = len(docs(L2, 0, 'profpad'))
pad(L2, "PADBACK")
pp = [d for d in docs(L2, 0, 'profpad')[n0:] if d.get('k') == 'PADBACK']
check(holder(L2) == 'professions' and not pp, "Select as an emulated modifier: never taken (the game keeps it)", (holder(L2), pp))
check((last(L2, 'prof').get('p') or {}).get('tabs') is True, "... the shoulders still are (tabs)", (last(L2, 'prof').get('p') or {}).get('tabs'))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

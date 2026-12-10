"""GENERAL, PROFESSIONS AND MOUNTS AS ONE TAB (PadTabCtl p70, Book b103; the user, 2026-12-07: "the binding menu in general is feeling
congested, maybe we should combine the general, professions and mounts into one tab similar to the other menu?", then "Yes, build it"),
off-device: the REAL add-on files under the stubbed game (test_chooser_grid's world, with General's spells, two professions and three
mounts added).

    python tools/test_chooser_general_merged.py

Proven here:
  a the tags; the chooser's tabs are Spells, General, Extra, Macros; a spells-only chooser (a combat button's Otherwise) has Spells and
    General; an older word ("professions", "mounts") lands on General;
  b THE SECTIONS: General lists General, Professions, Mounts under their headers (h:gen, h:prof, h:mount), all open at first, each
    section's entries in the add-on's order; a spells-only chooser has no Mounts section;
  c THE WALK (as the app draws it: a header a row of its own, a section's entries 4 a row): Down from a header = its first entry, Down
    off a section's last row = the next header, Right / Left within a row, Right past a row's end = the neighbour tab (Extra), Up off
    the first header = the tab row;
  d FOLDING: A on a header folds it (the doc's `gf`, the cursor stays on it), A again opens it; by touch padtab 39, 38, 0 then 2 + k
    (Book b103) folds / opens section k;
  e A on an entry puts it as before: a General spell (putSpell), a profession (putSpell), a mount (the mount's own put);
plus no spied call outside the puts (no SetBinding, SaveBindings, macro, CVar or bar write). Needs lupa."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
_GRID = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "test_chooser_grid.py"), encoding="utf-8").read()
exec(compile(_GRID.split("# ================================================================ a. tags")[0], "test_chooser_grid.py", "exec"))

# General's two spells, two professions, the class's three: WC.spellsBindableList's flags (gen / prof)
WORLD = r'''
local WC = WowCompanion
local base = WC.spellsBindableList
WC.spellsBindableList = function()
    local out = {}
    for _, e in ipairs(base()) do out[#out + 1] = e end
    out[#out + 1] = { id = 6603, slot = 40, gen = true }
    out[#out + 1] = { id = 8690, slot = 41, gen = true }
    out[#out + 1] = { id = 2550, slot = 42, prof = true }
    out[#out + 1] = { id = 3273, slot = 43, prof = true }
    return out
end
local pm = WC.padMap
local xl = pm.extraList
pm.extraList = function()
    local out = {}
    for _, x in ipairs(xl()) do out[#out + 1] = x end
    for _, id in ipairs({ 6, 7, 9 }) do out[#out + 1] = { kind = "mount", id = id, n = "Mount " .. id } end
    return out
end
'''


def world():
    L = boot()
    L.execute(WORLD)
    return L


# ================================================================ a. tags and tabs
src = SRC["padtabctl"]
check('local CV = "p74"' in src and "p70 GENERAL, PROFESSIONS AND MOUNTS AS ONE TAB" in src and "p69 A FINGER'S BIND" in src,
      "a. PadTabCtl p70 and its note (p69's kept)")
check('local BV = "b108"' in SRC["book"] and "b103 GENERAL'S SECTIONS BY TOUCH" in SRC["book"] and "b102 A FINGER'S BIND" in SRC["book"],
      "a. Book b103 and its note (b102's kept)")
check('local CTABS = { "spells", "general", "extra", "macros" }' in src, "a. CTABS: Spells, General, Extra, Macros")

# p74: A on a button = its skills (focus "skills"), A there = the chooser (the old A on the button); from the skills (a chooser just
# closed) the one A opens it
A2 = 'pp("PAD1"); if WowCompanion.padTabCtl.state().focus == "skills" and not WowCompanion.padTabCtl.state().chooser then pp("PAD1") end'

W = world()
check(list(W.eval('ERRS').values()) == [], "a. the world loads", list(W.eval('ERRS').values())[:2])
NAV = Nav(W, ctl)
W.execute('WowCompanion.padTabCtl.enter("tabs"); WowCompanion.padTabCtl.touchTab(1); WowCompanion.padTabCtl.touchPos(2)')
W.execute(A2)
NAV.to_tabs()
seen = []
for i in range(6):
    seen.append(ch(W).get('list'))
    W.execute('pp("PADDRIGHT")')
seen = list(dict.fromkeys(seen))
check(seen == ["spells", "general", "extra", "macros"], "a. the tabs: Spells, General, Extra, Macros", seen)

# ================================================================ b. the sections
NAV.tab("general")
rows = NAV.rows()
want = ['h:gen', 6603, 8690, 'h:prof', 2550, 3273, 'h:mount', 'm:6', 'm:7', 'm:9']
check(rows == want and ctl(W).get('gf') is None, "b. General: three sections under their headers, all open at first", rows)
check(ch(W).get('id') == 'h:gen' and ch(W).get('row') == 1, "b. Down from the tab row: General's header", ch(W))
W.execute('WowCompanion.padTabCtl.touchChooserTab(2)')
check(ch(W).get('list') == 'general', "b. the second tab by touch is General", ch(W))

# ================================================================ c. the walk
NAV.tab("general")


def walk(key):
    W.execute('pp("%s")' % key)
    return ch(W).get('id')


check(walk("PADDDOWN") == 6603, "c. Down from a header: its first entry", ch(W))
check(walk("PADDRIGHT") == 8690, "c. Right: the next entry in the row", ch(W))
check(walk("PADDDOWN") == 'h:prof', "c. Down off the section's last row: the next header", ch(W))
check(walk("PADDDOWN") == 2550, "c. Down: Professions' first", ch(W))
check(walk("PADDRIGHT") == 3273, "c. Right", ch(W))
check(walk("PADDUP") == 'h:prof', "c. Up: its header", ch(W))
check(walk("PADDUP") == 6603, "c. Up from a header: the section above's last row (its first column)", ch(W))
W.execute('pp("PADDUP"); pp("PADDUP")')
check(ch(W).get('tabs') is True and ch(W).get('list') == 'general', "c. Up off the first header: the tab row", ch(W))
W.execute('pp("PADDDOWN")')
NAV.goto('m:9')
check(ch(W).get('id') == 'm:9', "c. the walk reaches the last mount", ch(W))
W.execute('pp("PADDRIGHT")')
check(ch(W).get('list') == 'extra' and ch(W).get('row') == 1, "c. Right past a row's end: the neighbour tab (Extra)", ch(W))
W.execute('pp("PADDLEFT")')
check(ch(W).get('list') == 'general', "c. Left from Extra's list: back to General", ch(W))

# ================================================================ d. folding
spy_puts(W)
NAV.tab("general")
NAV.goto('h:prof')
W.execute('pp("PAD1")')
rows = NAV.rows()
check(ctl(W).get('gf') == 'prof' and ch(W).get('id') == 'h:prof' and 2550 not in rows and 'h:mount' in rows and puts(W) == [],
      "d. A on Professions' header: folded (gf = prof), the cursor stays, nothing put", (ctl(W).get('gf'), rows))
W.execute('pp("PADDDOWN")')
check(ch(W).get('id') == 'h:mount', "d. Down from a folded header: the next header", ch(W))
W.execute('pp("PADDUP"); pp("PAD1")')
check(ctl(W).get('gf') is None and 2550 in NAV.rows(), "d. A again: open", ctl(W).get('gf'))
padtab(W, 39, 38, 0, 5)                                            # b103: code 2 + k, k = 3 (Mounts)
check(ctl(W).get('gf') == 'mount' and 'm:6' not in NAV.rows(), "d. by touch: padtab 39, 38, 0 then 5 folds Mounts", ctl(W).get('gf'))
padtab(W, 39, 38, 0, 5)
check(ctl(W).get('gf') is None, "d. ... and again opens it", ctl(W).get('gf'))

# ================================================================ e. picks
NAV.goto(8690)
W.execute('pp("PAD1")')
check(len(puts(W)) == 1 and puts(W)[0].startswith('putSpell(') and ch(W) == {}, "e. A on a General spell: put (putSpell), the chooser closes", puts(W))
W.execute('WowCompanion.padTabCtl.touchPos(3); ' + A2)
NAV.tab("general")
NAV.goto(3273)
W.execute('pp("PAD1")')
check(len(puts(W)) == 2 and puts(W)[1].startswith('putSpell('), "e. a profession: put the same way", puts(W))
W.execute('WowCompanion.padTabCtl.touchPos(4); ' + A2)
NAV.tab("general")
NAV.goto('m:7')
W.execute('pp("PAD1")')
check(len(puts(W)) == 3 and puts(W)[2].startswith('putMount(') and ',7' in puts(W)[2], "e. a mount: its own put", puts(W))

# ================================================================ a / b. spells only: no Mounts, and the older words
S = world()
S.execute('WowCompanion.padTabCtl.enter("tabs"); WowCompanion.padTabCtl.touchTab(1); WowCompanion.padTabCtl.touchPos(2)')
S.execute('local pm = WowCompanion.padMap; local f = pm.slotAt; '
          'pm.slotAt = function(pg, st, ps) if st == 1 and ps == 2 then return { kind = "combat", id = 403, c = { id = 403 }, o = { id = 331 } } end '
          'return f(pg, st, ps) end')
S.execute(A2)
SN = Nav(S, ctl)
SN.to_tabs()
seen = []
for i in range(4):
    seen.append(ch(S).get('list'))
    S.execute('pp("PADDRIGHT")')
seen = list(dict.fromkeys(seen))
check(seen == ["spells", "general"], "a. a combat button's chooser (spells only): Spells and General", seen)
SN.tab("general")
check(SN.rows() == ['h:gen', 6603, 8690, 'h:prof', 2550, 3273, 'clear'], "b. spells only: General and Professions, no Mounts (the button's Clear pinned)", SN.rows())
S.execute('WowCompanion.padTabCtl.touchChooserTab(3)')
check(ch(S).get('list') == 'general', "a. a tab it has not: nothing changes", ch(S))
check('if list == "professions" or list == "mounts" then list = "general" end' in src, "a. an older word lands on General")

clean(W, "plus")
print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

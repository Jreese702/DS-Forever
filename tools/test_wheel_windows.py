"""THE PAUSE WHEEL'S GAME WINDOWS AND THE CHOOSER'S MOUNTS TAB (feat/wheel-game-windows; the owner's ruling 2026-12-02, issue 651: "Open
game windows" - Collections, Clock and Minimap Settings open the GAME'S OWN windows - and "Also mounds should be options in controller
bindings"), off-device: the REAL add-on files (Safety, TapPad, Map, Quests, Hub, Interact, Dialogs, Book, PadMap, PadTabCtl and Radial)
under tools/wowstub.py's strict game, Lua 5.1 as the game's.

    python -B tools/test_wheel_windows.py

Proves: (0) the tags (Radial r31 / pause row pr4, PadTabCtl p67, Book b96) and the app's constants agree with the add-on's (the "radial"
row's columns 24-27, the pause row's "wininfo" 11, the sixth tab's fourth-page code 34); (1) the "radial" secure row has 28 cells with
NO item in the bags (the windows need it) and the `gwin` document says the cells, what the game has, the tracking button's box;
(2) a tap on the Collections cell is a secure CLICK on CollectionsMicroButton (the journal loads and shows), the open cell is disarmed
while it shows, the close cell clicks the journal's own close button; the Clock the same with TimeManagerClockButton; (3) the pause
row's column 11 answers a fresh `gwin` ("info") and no pauseack; (4) a fight: nothing is set or armed (no blocked call), the Clock's
cell still clicks (the game's own button), the doc says fight; (5) leave no trace: no SetBinding / macro / CVar / Blizzard toggle
spied, no ADDON_ACTION_BLOCKED; (6) the chooser's Mounts tab: CTABS has it fourth, its rows are the character's mounts (kind mount,
key m:<id>), Extra lost its Mounts category, a pick puts the mount on the button the same way Extra did, touchChooserTab(6) is Macros
and code 34 reaches it. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub      # noqa: E402
from wowstub import ADDONS, ROOT, WORLD_FILES, boot_world, docs, nsent      # noqa: E402

wowstub.F["radial"] = os.path.join(ADDONS, "WowCompanionSpells", "Radial.lua")
wowstub.SRC["radial"] = open(wowstub.F["radial"], encoding="utf-8").read()
wowstub.ADDON_OF["radial"] = "WowCompanionSpells"
SRC = wowstub.SRC
KT = os.path.join(ROOT, "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion")

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if (got != '' and not ok) else ''))
    if ok:
        passes += 1
    else:
        fails += 1


def kt(name):
    return open(os.path.join(KT, name), encoding="utf-8").read()


# the game's own buttons: the micro button loads the journal on its first click (Blizzard_Collections is load-on-demand), each toggles
# its window; the clock button is the minimap clock's; the tracking menu's button sits on the minimap cluster
PRE = r'''
function UIParent:GetEffectiveScale() return 1 end
local function toggle(w) if w._shown ~= false then w:Hide() else w:Show() end end
local function micro(name, onClick)
    local b = CreateFrame("Button", name, UIParent)
    b:RegisterForClicks("AnyDown", "AnyUp")
    b._enabled = true
    function b:IsEnabled() return self._enabled end
    b:SetScript("OnClick", function() GAMECLICKS[#GAMECLICKS + 1] = name; onClick() end)
    return b
end
GAMECLICKS = {}
micro("CollectionsMicroButton", function()
    if not rawget(_G, "CollectionsJournal") then mkwin("CollectionsJournal", false); fire("ADDON_LOADED", "Blizzard_Collections") end
    toggle(CollectionsJournal)
end)
mkwin("TimeManagerFrame", false)
micro("TimeManagerClockButton", function() toggle(TimeManagerFrame) end)
MinimapCluster = CreateFrame("Frame", "MinimapCluster", UIParent)
local trk = CreateFrame("Button", "TrackingTestButton", UIParent)
function trk:GetLeft() return 900 end
function trk:GetTop() return 1000 end
function trk:GetWidth() return 20 end
function trk:GetHeight() return 20 end
function trk:GetEffectiveScale() return 1 end
MinimapCluster.Tracking = { Button = trk }
'''


def world(pre_extra=''):
    L, errs = boot_world(files=tuple(WORLD_FILES) + ("radial",), pre=PRE + pre_extra, strict=True)
    check(not errs, "the add-on files load (Radial.lua with them), strict", errs[:3])
    L.execute('runTimers(NOW + 5)')
    return L


def gwin(L, n0=0):
    return docs(L, n0, 'gwin')


def cell(L, col):
    return L.eval('(function() local r = WowCompanion.pad.rows.radial; local c = r and r.cells[%d]; '
                  'return c and c.a["type"], c and c.a["clickbutton"] and c.a["clickbutton"]._name end)()' % col)


# ---------------------------------------------------------------- (0) the tags and the constants
rad, ptc, book = SRC["radial"], SRC["padtabctl"], SRC["book"]
check(int(re.search(r'local RV = "r(\d+)"', rad).group(1)) >= 31, "Radial says r31 or later (the game windows)")
check('local PRV = "pr4"' in rad and '[11] = "wininfo"' in rad, "the pause row says pr4, column 11 = wininfo")
check(int(re.search(r'local CV = "p(\d+)"', ptc).group(1)) >= 67, "PadTabCtl says p67 or later (the Mounts tab)")
check(int(re.search(r'local BV = "b(\d+)"', book).group(1)) >= 95, "Book says b96 or later (the sixth tab's code 34)")
gw = kt("GameWindows.kt")
check('const val INFO_COL = 11' in gw and 'const val INFO_CMD = "wininfo"' in gw, "the app's wininfo column is the add-on's (11)")
check('const val P4_CHOOSER_TAB6 = 34' in kt("PadMapModel.kt") and 'P2.P4[34]' in book, "the sixth tab's code is 34 on both sides")
ct = kt("ChooserTabs.kt")
check('val MERGED_TABS = listOf("spells", "general", "extra", "macros")' in ct
      and 'local CTABS = { "spells", "general", "extra", "macros" }' in ptc,
      "the chooser's tabs (p70: General holds Professions and Mounts): the same four, the same order, in the app and the add-on")
check('val CATS = listOf("cmd", "ds", "bind", "item")' in ct and 'CATS = { "cmd", "ds", "bind", "item" }' in ptc,
      "Extra's categories: the same four (no Mounts) on both sides")
code = "\n".join(l.split("--", 1)[0] for l in rad.splitlines())
for bad in ("SetBinding", "SetCVar", "CreateMacro", "ToggleCollectionsJournal", "TimeManager_Toggle", "OpenMenu", "ShowUIPanel"):
    check(bad not in code, "Radial.lua's code calls no %s (comments may name it)" % bad)

# ---------------------------------------------------------------- (1) the row with no item, the document
L = world()
n = L.eval('WowCompanion.pad.rows.radial and WowCompanion.pad.rows.radial.n')
check(n == 28, "the radial row exists with no item in the bags: 24 item cells + 4 window cells", n)
ds = gwin(L)
check(ds, "a gwin document is sent at login", len(ds))
d = ds[-1] if ds else {}
check(d.get('row') == 'radial' and d.get('cols') == {'collections': 24, 'time': 25}, "it names the row and the open cells", d)
check((d.get('has') or {}).get('collections') and (d.get('has') or {}).get('time') and (d.get('has') or {}).get('tracking'),
      "it says the game has all three (the micro button, the clock button, the tracking button)", d.get('has'))
check((d.get('x') or {}).get('time') == 27 and 'collections' not in (d.get('x') or {}),
      "the Clock's close cell is 27; Collections has none until the journal is loaded", d.get('x'))
t = d.get('trk') or {}
check(t.get('w', 0) > 0 and t.get('h', 0) > 0 and t.get('x', -1) >= 0, "the tracking button's box (game px)", t)
check(cell(L, 24) == ('click', 'CollectionsMicroButton') and cell(L, 25) == ('click', 'TimeManagerClockButton'),
      "cells 24 / 25 are secure clicks on the game's own buttons", (cell(L, 24), cell(L, 25)))

# ---------------------------------------------------------------- (2) Collections and the Clock open and close the game's way
n0 = nsent(L)
ok = L.eval('hwTap("radial", 24)')
L.execute('runTimers(NOW + 1)')
check(ok and L.eval('CollectionsJournal and CollectionsJournal:IsShown()') is True,
      "a tap on cell 24 opens the game's Collections journal (its micro button's own click)")
check(list(L.eval('GAMECLICKS').values()) == ['CollectionsMicroButton'], "exactly one click on CollectionsMicroButton",
      list(L.eval('GAMECLICKS').values()))
d = (gwin(L, n0) or [{}])[-1]
check((d.get('shown') or {}).get('collections') and (d.get('x') or {}).get('collections') == 26,
      "the doc says Collections shows, its close cell 26 (the journal's own close button)", d)
check(cell(L, 24)[0] is None, "the open cell is disarmed while the journal shows (the micro button toggles)", cell(L, 24))
check(cell(L, 26) == ('click', 'CollectionsJournalCloseButton'), "cell 26 clicks the journal's own close button", cell(L, 26))
L.execute('hwTap("radial", 26); runTimers(NOW + 1)')
check(L.eval('CollectionsJournal:IsShown()') is False, "a tap on cell 26 closes the journal (B on Home)")
check(cell(L, 24) == ('click', 'CollectionsMicroButton'), "the open cell is armed again once it closed", cell(L, 24))
L.execute('hwTap("radial", 25); runTimers(NOW + 1)')
check(L.eval('TimeManagerFrame:IsShown()') is True, "a tap on cell 25 opens the game's clock window (TimeManagerClockButton)")
L.execute('hwTap("radial", 27); runTimers(NOW + 1)')
check(L.eval('TimeManagerFrame:IsShown()') is False, "a tap on cell 27 closes it (its own close button)")

# ---------------------------------------------------------------- (3) the pause row's wininfo
n0 = nsent(L)
L.execute('WowCompanion.pad.rows.pause.handler(nil, 11); runTimers(NOW + 1)')
fresh = [x for x in gwin(L, n0) if x.get('why') == 'info']
check(len(fresh) == 1 and (fresh[0].get('trk') or {}).get('w'), "pause column 11 answers one fresh gwin (why info) with the box",
      [x.get('why') for x in gwin(L, n0)])
check(not docs(L, n0, 'pauseack'), "and no pauseack (the document is the answer)")

# ---------------------------------------------------------------- (4) a fight
n0 = nsent(L)
# every blocked call's stack, kept (Map.lua's own REGEN_DISABLED work is not this feature's: only Radial.lua's count here)
L.execute('BLOCKED_AT = {}; local ob = blocked; blocked = function(w) if COMBAT and not IN_SECURE then '
          'BLOCKED_AT[#BLOCKED_AT + 1] = debug.traceback(w, 2) end return ob(w) end')
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); runTimers(NOW + 2)')
d = (gwin(L, n0) or [{}])[-1]
check(d.get('fight') is True, "the doc says the fight", d)
L.execute('hwTap("radial", 25); runTimers(NOW + 1)')
check(L.eval('TimeManagerFrame:IsShown()') is True, "in a fight the Clock's cell still clicks the game's own button")
check(cell(L, 25) == ('click', 'TimeManagerClockButton'), "and keeps its attributes (nothing set in the fight)", cell(L, 25))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
check(cell(L, 25)[0] is None, "after the fight the cells catch up (the clock shows: its open cell disarmed)", cell(L, 25))

# ---------------------------------------------------------------- (5) no trace
mine = [t for t in L.eval('BLOCKED_AT').values() if 'Radial.lua' in t]
check(mine == [], "no ADDON_ACTION_BLOCKED from Radial.lua (nothing protected from insecure code in the fight)", mine[:2])
spied = [s for s in L.eval('SPY').values()]
check(not spied, "nothing spied: no SetBinding, SetCVar, macro, ShowUIPanel / ToggleFrame / ToggleGameMenu", spied[:5])
check(list(L.eval('ERRS').values()) == [], "no Lua error", list(L.eval('ERRS').values())[:2])

# an older client with no micro button: has says no, no cell armed
L2 = world('CollectionsMicroButton = nil')
d = (gwin(L2) or [{}])[-1]
check(not (d.get('has') or {}).get('collections') and cell(L2, 24)[0] is None,
      "no CollectionsMicroButton in the game: has.collections absent, cell 24 unarmed", (d.get('has'), cell(L2, 24)))

# ---------------------------------------------------------------- (6) the chooser's Mounts tab, walked as a player walks it
# test_chooser_grid.py's world (Safety, TapPad, Book, PadMap, PadTabCtl, the cast bar block; test_stick_binds' book and pad), two mounts
import json  # noqa: E402
from lupa import lua51 as lupa  # noqa: E402
from chooser_nav import Nav  # noqa: E402
_PARTY = open(os.path.join(ROOT, "tools", "test_party.py"), encoding="utf-8").read()
_STICKS = open(os.path.join(ROOT, "tools", "test_stick_binds.py"), encoding="utf-8").read()
_AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
Q3 = "'" * 3
WORLD_HELPERS = re.search(r"\nWORLD_HELPERS = r" + Q3 + "(.*?)" + Q3, _PARTY, re.S).group(1)
EXTRA = re.search(r"\nEXTRA = r" + Q3 + "(.*?)" + Q3, _STICKS, re.S).group(1)
AFTER = re.search(r"\nAFTER = r" + Q3 + "(.*?)" + Q3, _STICKS, re.S).group(1)
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', _AB, re.S).group(1)
MOUNTS = r"""
C_MountJournal = { GetMountIDs = function() return { 7, 9 } end,
    GetMountInfoByID = function(id) if id == 7 then return "Brown Horse", 458, 132261, false, true, 0, false, false, 0, false, true end
                                     if id == 9 then return "Swift Gryphon", 32242, 132265, false, true, 0, false, false, 0, false, true end end }
SPELLNAME[458] = "Brown Horse"; SPELLNAME[32242] = "Swift Gryphon"
"""


def cboot():
    C = lupa.LuaRuntime(unpack_returned_tuples=True)
    C.execute(wowstub.GAME)
    C.execute(EXTRA)
    C.execute(MOUNTS)
    load = C.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "book", "padmap", "padtabctl"):
        load(SRC[k], '@' + os.path.basename(wowstub.F[k]))(os.path.basename(wowstub.F[k]))
    load("local WC = _G.WowCompanion\n" + BLOCK, "@ActionBar.lua#castbar")()
    C.execute(WORLD_HELPERS)
    C.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 10)')
    C.execute(AFTER)
    C.execute('WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    return C


def cctl(C):
    out = []
    for i in range(1, int(C.eval('#SENT')) + 1):
        try:
            d = json.loads(C.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == 'padtabctl':
            out.append(d)
    return out[-1]['c'] if out else {}


C = cboot()
check(list(C.eval('ERRS').values()) == [], "(6) the chooser's world loads", list(C.eval('ERRS').values())[:2])
NAV = Nav(C, cctl)
C.execute('WowCompanion.padTabCtl.enter("tabs"); WowCompanion.padTabCtl.touchTab(1); WowCompanion.padTabCtl.touchPos(2)')
C.execute('pp("PAD1")')
check((cctl(C).get('chooser') or {}).get('list') == 'spells', "(6) A on an empty button: the chooser opens on Spells", cctl(C).get('chooser'))
check(NAV.tab("general"), "(6) Right along the tab row reaches General (p70: Mounts is its section)", (cctl(C).get('chooser') or {}).get('list'))
rows = NAV.rows()
mi = rows.index('h:mount') if 'h:mount' in rows else -1
check(mi >= 0 and rows[mi + 1:mi + 3] == ['m:7', 'm:9'],
      "(6) General's Mounts section lists the character's mounts (key m:<id>) under its header", rows)
NAV.tab("extra")
NAV.open_all()
xrows = NAV.rows()
check('h:mount' not in xrows and not any(isinstance(r, str) and r.startswith('m:') for r in xrows),
      "(6) Extra has no Mounts category and no mount any more", [r for r in xrows if isinstance(r, str) and r.startswith('h:')])
NAV.tab("mounts")
C.execute('PUTS = {}; local pm = WowCompanion.padMap; for _, n in ipairs({ "putMount", "putThing", "putItem", "putFight" }) do local f = pm[n]; '
          'if f then pm[n] = function(...) local a = { ... }; local t = {}; for i = 1, select("#", ...) do t[#t + 1] = tostring(a[i]) end; '
          'PUTS[#PUTS + 1] = n .. "(" .. table.concat(t, ",") .. ")"; return f(...) end end end')
NAV.goto('m:9')
C.execute('pp("PAD1"); runTimers(NOW + 1)')
puts = [C.eval('PUTS[%d]' % (i + 1)) for i in range(int(C.eval('#PUTS')))]
check(any(',9' in p or '(9' in p for p in puts), "(6) A on Swift Gryphon puts the mount on the button (PadMap's mount put, as from Extra)", puts)
spy = [C.eval('SPY[%d]' % (i + 1)) for i in range(int(C.eval('#SPY')))]
bad = [x for x in spy if x in ("SetBinding", "SaveBindings", "CreateMacro", "EditMacro", "DeleteMacro", "SetCVar", "ShowUIPanel")]
check(bad == [] and C.eval('#VIOL') == 0, "(6) no SetBinding, macro or CVar, no lockdown breach (the bar slot is the game's own cursor "
      "road, PickupSpell + PlaceAction, as Extra's mounts always were)", (spy, C.eval('VIOL[1]')))
# the last tab by touch (p70: the fourth, padtab 39, 38 then 9; b96's code 34 has no sixth tab left), with the chooser open again
C.execute('WowCompanion.padTabCtl.touchPos(3); pp("PAD1")')
for col in (39, 38, 9):
    C.execute('WowCompanion.pad.rows["padtab"].handler(nil, %d); NOW = NOW + 0.1' % col)
C.execute('runTimers(NOW + 0.5)')
check((cctl(C).get('chooser') or {}).get('list') == 'macros', "(6) padtab 39, 38, 9 = a finger on the last tab (Macros)",
      cctl(C).get('chooser'))


print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

"""THE LEADER'S UNINVITE / PROMOTE ON SECURE CELLS (Quests.lua q77, fix/player-menu-move; the user, 2026-12-07: "I tried to remove
someone from the group and promote someone in the context menu and it didnt work when I was the leader"), off-device: the REAL Safety /
TapPad / Quests files under the shared stub game (wowstub.py: its secure buttons, PreClick / PostClick, macro lines and lockdown).

    python tools/test_leader_cells.py

Checks: the player menu's Uninvite and Promote to Party Leader are no longer plain calls from the add-on (no run id, no
UninviteUnit / PromoteToLeader call from our code) but pfocus's secure cells 31 / 32, still asking first (cf); at rest both cells have
no action; one tap on a cell (one hardware click) runs exactly one line of the game's own slash command for THE MENU'S player - the
/uninvite of the full name (Name-Realm for another realm's player, as GetUnitName(unit, true)), the /promote of the unit - and the cell
is empty again after it; the answer is pmenurun ok with whom, and the menu is read again (again = 1). A tap with no menu, a menu whose
player changed (another GUID on the unit) or a tap in a fight runs nothing and answers why ("Menu changed" / "Not in combat"); a menu read
in a fight greys both ("Not in combat") and the lockdown is never broken. The target wheel on a party member acts on that member's party
unit. An assistant's promote is not Promote to Leader. No binding, no CVar, no saved macro. Exit code 1 on a failure. Needs lupa."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import SRC, boot, docs, nsent   # noqa: E402

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


PRE = r'''
CALLS, CLICKED = {}, {}
local function mixin(name, text)
    local m = { GetText = function() return text end, CanShow = function() return true end, IsEnabled = function() return true end }
    m.OnClick = function() CLICKED[#CLICKED + 1] = name end
    rawset(_G, "UnitPopup" .. name .. "ButtonMixin", m)
    return m
end
ENTRIES = { mixin("Whisper", "Whisper"), mixin("Promote", "Promote to Party Leader"), mixin("Uninvite", "Uninvite"),
            mixin("PromoteAssistant", "Promote to Assistant"), mixin("Follow", "Follow") }
UnitPopupManager = { GetMenu = function(_, which) MENUWHICH = which; return { GetEntries = function() return ENTRIES end } end }
for _, n in ipairs({ "PromoteToLeader", "UninviteUnit", "FollowUnit", "PromoteToAssistant" }) do
    _G[n] = function(...) CALLS[#CALLS + 1] = { n, ... } end
end
C_PartyInfo = { UninviteUnit = function(...) CALLS[#CALLS + 1] = { "C_PartyInfo.UninviteUnit", ... } end,
                PromoteToLeader = function(...) CALLS[#CALLS + 1] = { "C_PartyInfo.PromoteToLeader", ... } end }
UNITS.party1 = { name = "Brannoc", alive = true, guid = "Player-1-Brannoc" }
UNITS.party2 = { name = "Iselle", alive = true, guid = "Player-2-Iselle", realm = "Faerlina" }
local was = UnitName
function UnitName(u) local x = UNITS[u]; if x and x.realm then return x.name, x.realm end; return was(u) end
function UnitIsUnit(a, b) local x, y = UNITS[a], UNITS[b]; return x ~= nil and x == y end
function UnitInParty(u) local x = UNITS[u]; return x ~= nil and (x == UNITS.party1 or x == UNITS.party2) end
function UnitIsPlayer(u) return UNITS[u] ~= nil end
function GetRaidTargetIndex() return 0 end
'''
Q = boot(["safety", "tappad", "quests"], pre=PRE)
Q.execute('''function tapCell(row, col)
    local c = WowCompanion.pad.rows[row] and WowCompanion.pad.rows[row].cells[col]
    if not c then return false end
    doClick(c, "LeftButton", true); doClick(c, "LeftButton", false)
    NOW = NOW + 0.1
    return true
end
function macroLines() local o = {}; for _, a in ipairs(ACTIONS) do if a.kind == "macroline" then o[#o + 1] = a.line end end; return o end''')
Q.execute('advance(1)')
src = SRC["quests"]


def lines():
    t = Q.eval('macroLines()')
    return [t[i] for i in range(1, len(t) + 1)]


def cell(col):
    return Q.eval('(function() local b = WowCompanion.pad.rows.pfocus.cells[%d]; return b and { type = b.a["type"], m = b.a["macrotext"] } end)()' % col)


def read(unit, srcname):
    n0 = nsent(Q)
    Q.eval('WowCompanion.pmenu.read')(unit, srcname)
    d = [x for x in docs(Q, n0, 'pmenu')]
    return {x['t']: x for x in d[-1]['items']} if d else {}


def runs(n0):
    return [d for d in docs(Q, n0, 'guestack') if d.get('op') == 'pmenurun']


# ---------------------------------------------------------------- 0. the tag and the row
check('local QV = "q80"' in src and "it didnt work when I was the leader" in src, "Quests says q77 and quotes the user")
check(Q.eval('WowCompanion.pmenu.LEAD.kick') == 31 and Q.eval('WowCompanion.pmenu.LEAD.promote') == 32
      and Q.eval('WowCompanion.pad.rows.pfocus.n') == 33, "pfocus has 33 cells: 31 Uninvite, 32 Promote (no new pad row)")
for col in (31, 32):
    c = cell(col)
    check(c is not None and c['type'] is None and c['m'] is None, "at rest cell %d has no action" % col, c and dict(c))

# ---------------------------------------------------------------- 1. the menu: secure cells that still ask first
it = read("party2", "party")
un, pr, asst = it.get('Uninvite', {}), it.get('Promote to Party Leader', {}), it.get('Promote to Assistant', {})
check(un.get('sc') == 31 and 'i' not in un and un.get('cf') == 'Uninvite?' and un.get('en') == 1, "Uninvite = pfocus 31, asks first, no run id", un)
check(pr.get('sc') == 32 and 'i' not in pr and pr.get('cf') == 'Promote to Party Leader?' and pr.get('en') == 1,
      "Promote to Party Leader = pfocus 32, asks first, no run id", pr)
check(asst.get('sc') != 32, "an assistant's promote is not Promote to Leader", asst)

# ---------------------------------------------------------------- 2. one tap = one slash line for the menu's player
n0 = nsent(Q)
a0 = len(lines())
Q.eval('tapCell')("pfocus", 31)
got = lines()[a0:]
check(got == ["/uninvite Iselle-Faerlina"], "Uninvite: one line, the game's /uninvite with the full Name-Realm", got)
r = runs(n0)
check(r and r[-1]['ok'] is True and r[-1].get('to') == 'Iselle-Faerlina', "the answer: pmenurun ok, to the full name", r)
c = cell(31)
check(c['type'] is None and c['m'] is None, "the cell is empty again after the click", dict(c))
Q.execute('advance(1)')
again = docs(Q, n0, 'pmenu')
check(again and again[-1].get('again') == 1 and again[-1].get('unit') == 'party2', "the same menu is read again (again = 1)",
      again and again[-1].get('again'))

it = read("party1", "party")
a0 = len(lines())
n0 = nsent(Q)
Q.eval('tapCell')("pfocus", 32)
got = lines()[a0:]
check(got == ["/promote party1"], "Promote: one line, the game's /promote of the menu's unit", got)
check(runs(n0) and runs(n0)[-1]['ok'] is True and runs(n0)[-1].get('to') == 'Brannoc', "the answer names the member", runs(n0))

# a second, separate tap = a second line (one press per action, never more)
a0 = len(lines())
Q.eval('tapCell')("pfocus", 32)
check(len(lines()[a0:]) == 1, "each tap runs exactly one line")
check(int(Q.eval('#CALLS')) == 0, "no UninviteUnit / PromoteToLeader call from the add-on's own code", Q.eval('#CALLS'))
check(int(Q.eval('#CLICKED')) == 0, "no Blizzard menu code (an entry's OnClick) ran")

# ---------------------------------------------------------------- 3. the target wheel on a party member: that member's unit
Q.execute('UNITS.target = UNITS.party1')
it = read("target", "radial")
check(it.get('Promote to Party Leader', {}).get('sc') == 32, "the target wheel's Promote is the secure cell too")
a0 = len(lines())
Q.eval('tapCell')("pfocus", 32)
check(lines()[a0:] == ["/promote party1"], "the target wheel acts on the member's party unit", lines()[a0:])
Q.execute('UNITS.target = nil')

# ---------------------------------------------------------------- 4. refusals: nothing runs, the answer says why
it = read("party1", "party")
Q.execute('UNITS.party1 = { name = "Someone", alive = true, guid = "Player-1-Someone" }')     # the roster moved: another player there
a0 = len(lines())
n0 = nsent(Q)
Q.eval('tapCell')("pfocus", 31)
check(lines()[a0:] == [] and runs(n0) and runs(n0)[-1]['ok'] is False and runs(n0)[-1].get('why') == 'Menu changed',
      "another player on the unit since the read: nothing runs, 'Menu changed'", runs(n0))
Q.execute('UNITS.party1 = { name = "Brannoc", alive = true, guid = "Player-1-Brannoc" }')

it = read("party1", "party")
Q.execute('COMBAT = true')
a0 = len(lines())
n0 = nsent(Q)
Q.eval('tapCell')("pfocus", 32)
check(lines()[a0:] == [] and runs(n0) and runs(n0)[-1].get('why') == 'Not in combat', "a tap in a fight: nothing runs, 'Not in combat'", runs(n0))
it = read("party1", "party")
check(it.get('Uninvite', {}).get('en') == 0 and it.get('Uninvite', {}).get('wy') == 'Not in combat'
      and it.get('Promote to Party Leader', {}).get('en') == 0, "a menu read in a fight greys both, saying why",
      (it.get('Uninvite'), it.get('Promote to Party Leader')))
Q.execute('COMBAT = false')
check(int(Q.eval('#VIOL')) == 0, "the lockdown was never broken (no attribute written in the fight)", Q.eval('#VIOL'))

# ---------------------------------------------------------------- 5. nothing of the game's written
bad = [n for n in ("SetBinding", "SetBindingClick", "SetOverrideBindingMacro", "CreateMacro", "EditMacro", "SetCVar") if n + "(" in src.split('q77 THE LEADER')[1][:6000]]
check(bad == [], "the q77 code writes no binding, macro or CVar", bad)
check(list(Q.eval('ERRS').values()) == [], "no Lua error", list(Q.eval('ERRS').values())[:2])

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

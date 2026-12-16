"""Safety dr1, IDLE UNTIL DS FOREVER SAYS HELLO (a player, 2026-12-15: "When I switch to my pc I notice my controls are messed up until I
disable wow ds forever"; the user's pick "Idle until DS Forever": nothing for the player to press, no command). The REAL add-on files under
tools/wowstub.py's stubbed game (strict: the lockdown where it bites), Lua 5.1 as the game's, the session NOT started driven.

    python tools/test_drive_hello.py

A. a plain PC login (no tap of the app): no override binding at all (the router's A / X / Y / B / Start / D-pad / chords, TapPad's
   CTRL-SHIFT keys, Bags' Bind to a Button), no CVar written (gxCursor, the friendly / enemy nameplates, Advanced Combat Logging, the chat
   style, sparkles), no add-on switched on, no cursor blanked; the grid, the keytest row and Hub's restore cell are there; the app is told
   {"type":"drive","on":false}.
B. the app's restore tap (Hub "ui" column 34) is the hello: every override binding a session that started driven has is bound now,
   the same set; the held CVar / add-on work runs once; {"type":"drive","on":true,"via":"restore"}.
C. a repeat hello runs nothing twice (counted only).
D. a hello in a fight: nothing bound in the fight, no blocked action; the fight's end binds the same set.
E. the keytest cell 0 click (the app's fallback) is a hello too, and its answer says the keys are bound.
F. Core.lua's F12 reload override: not at a plain login, bound at the hello; a hello in a fight binds it at the fight's end.
G. sparkles asked for before the hello wait for it.
H. (the dr1 review) the GIVE-BACKS still run on a plain PC session: values of ours left from before (a crash; WowSvSync copies the records
   to the PC) - the enemy plates (Trail npEnemies), On's friendly plates (npFriends), Off's 0s (npFriendsOff), Advanced Combat Logging
   (PadMap aclOurs, at every world entry, a fight's one at the next) - go back to the player's own; nothing of ours is set.
Exit code 1 on a failure."""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wowstub   # noqa: E402
from wowstub import GAME, boot_world, docs, lupa   # noqa: E402

ADDONS = wowstub.ADDONS
for k, rel in (("trail", ("WowCompanion", "Trail.lua")), ("chat", ("WowCompanion", "Chat.lua")), ("bags", ("WowCompanion", "Bags.lua"))):
    wowstub.F[k] = os.path.join(ADDONS, *rel)
    wowstub.SRC[k] = open(wowstub.F[k], encoding="utf-8").read()
    wowstub.ADDON_OF[k] = rel[0]
FILES = ("safety", "tappad", "maproom", "trail", "chat", "bags", "quests", "hub", "interact", "dialogs", "book", "padmap", "padtabctl")

# the game's settings and add-on list, every write kept
PRE = r'''
CV = { gxCursor = "1", nameplateShowFriendlyPlayers = "1", nameplateShowFriendlyNPCs = "1", nameplateShowEnemies = "0",
       advancedCombatLogging = "1", chatStyle = "im", SoftTargetInteract = "0", SoftTargetIconGameObject = "0",
       SoftTargetInteractArc = "0", SoftTargetInteractRange = "10", autoRangedCombat = "1" }
CVW = {}
local function setcv(n, v) CVW[#CVW + 1] = n .. "=" .. tostring(v); CV[n] = tostring(v); return true end
C_CVar = { GetCVar = function(n) return CV[n] end, SetCVar = setcv, SetTempCVar = setcv,
           GetCVarBool = function(n) return CV[n] == "1" end, GetCVarDefault = function() return "0" end,
           GetCVarInfo = function(n) if CV[n] then return CV[n], "classic" end end, AreCVarsLoaded = function() return true end }
SetCVar = setcv
GetCVar = function(n) return CV[n] end
ENABLED = {}
C_AddOns = { EnableAddOn = function(a) ENABLED[#ENABLED + 1] = a end, SaveAddOns = function() end,
             GetAddOnEnableState = function(a) if a == "WowCompanionPvp" then return 0 end; return 2 end,
             GetAddOnInfo = function(a) return a, a, "", true, a == "WowCompanionPvp" and "DISABLED" or "" end,
             IsAddOnLoaded = function() return true end }
CURSORS = 0
SetCursor = function() CURSORS = CURSORS + 1 end
ResetCursor = function() end
GetCursorPosition = function() return 960, 600 end
GetMouseFocus = function() return nil end
WowCompanionDB = { bagBinds = { ["Korvash-Realm"] = { ["SHIFT-PAD1"] = 6948 } } }
WowCompanionSpellsDB = { aclReset1 = true }      -- (1.0.17's one-time Advanced Combat Logging reset seen long ago: H covers the give-back)
'''


fails = []


def chk(name, ok, got=''):
    print(("ok   " if ok else "FAIL ") + name + ("" if ok else "  got: %s" % (got,)))
    if not ok:
        fails.append(name)


def world(driven, extra=''):
    pre = PRE + extra + ('\nWowCompanion.driven = true' if driven else '\nWowCompanion.driven = nil')
    L, errs = boot_world(files=FILES, pre=pre)
    L.execute('fire("VARIABLES_LOADED"); runTimers(NOW + 10); for _ = 1, 30 do tick(0.2); tick(1.0); advance(0.25) end')
    return L, errs


def binds(L):
    s = L.eval('(function() local t = {} for k, v in pairs(BIND) do t[#t + 1] = k .. "=" .. v end return table.concat(t, "\\n") end)()')
    return dict(x.split("=", 1) for x in s.split("\n") if x)


def cvw(L):
    n = int(L.eval('#CVW'))
    return [L.eval('CVW[%d]' % i) for i in range(1, n + 1)]


def enabled(L):
    return [L.eval('ENABLED[%d]' % i) for i in range(1, int(L.eval('#ENABLED')) + 1)]


def drive_docs(L, start=0):
    return docs(L, start, "drive")


def settle(L):
    L.execute('runTimers(NOW + 10); for _ = 1, 30 do tick(0.2); tick(1.0); advance(0.25) end')


def run():
    # ---------------------------------------------------------------- the reference: a session that starts driven (as before dr1)
    R, rerrs = world(True)
    chk("ref: the files load", rerrs == [], rerrs)
    ref = binds(R)
    ref_cv = cvw(R)
    chk("ref: a driven session binds the router / keys / Bags (the reference is not empty)", len(ref) > 10, sorted(ref))

    # ---------------------------------------------------------------- A. the plain PC login
    L, errs = world(False)
    chk("A: the files load", errs == [], errs)
    chk("A: idle (WC.driven false)", L.eval('WowCompanion.driven') is False)
    b = binds(L)
    chk("A: no override binding at all", b == {}, sorted(b))
    chk("A: no CVar written", cvw(L) == [], cvw(L))
    chk("A: no add-on switched on", enabled(L) == [], enabled(L))
    L.execute('for _ = 1, 20 do for _, f in ipairs(ALLF) do local u = f.scripts.OnUpdate; if u then pcall(u, f, 0.2) end end; advance(0.2) end')
    chk("A: the cursor is never blanked", int(L.eval('CURSORS')) == 0, L.eval('CURSORS'))
    chk("A: the grid, the keytest row and Hub's ui row are there",
        L.eval('WowCompanion.pad.rows.keytest ~= nil and WowCompanion.pad.rows.ui ~= nil') is True)
    d = drive_docs(L)
    chk("A: the app is told: drive on false", len(d) >= 1 and d[-1].get("on") is False, d)
    chk("A: no blocked action, no error", int(L.eval('#VIOL')) == 0 and int(L.eval('#ERRS')) == 0, (L.eval('VIOL[1]'), L.eval('ERRS[1]')))

    # ---------------------------------------------------------------- B. the restore tap is the hello
    n0 = wowstub.nsent(L)
    ok = L.eval('(hwTap("ui", 34))')
    settle(L)
    chk("B: the restore cell takes the tap", ok is True)
    chk("B: driven, via the restore tap", L.eval('WowCompanion.driven') is True and L.eval('WowCompanion.drive.via') == "restore")
    d = drive_docs(L, n0)
    chk("B: the app is told: drive on, via restore", len(d) == 1 and d[0].get("on") is True and d[0].get("via") == "restore", d)
    b = binds(L)
    chk("B: the same override bindings as a session that started driven", b == ref,
        {"missing": sorted(set(ref) - set(b)), "extra": sorted(set(b) - set(ref)),
         "differs": sorted(k for k in ref if k in b and b[k] != ref[k])})
    after = cvw(L)
    chk("B: the held setting work ran (the same writes as a driven session)", sorted(after) == sorted(ref_cv), (after, ref_cv))
    chk("B: pad15's add-ons switched on at the hello", enabled(L) == enabled(R), (enabled(L), enabled(R)))
    chk("B: no blocked action, no error", int(L.eval('#VIOL')) == 0 and int(L.eval('#ERRS')) == 0, (L.eval('VIOL[1]'), L.eval('ERRS[1]')))

    # ---------------------------------------------------------------- C. a repeat hello
    nw, ne = len(cvw(L)), len(enabled(L))
    L.execute('hwTap("ui", 34); WowCompanion.hello("restore")')
    settle(L)
    chk("C: a repeat hello is counted only", int(L.eval('WowCompanion.drive.n')) == 3 and len(cvw(L)) == nw and len(enabled(L)) == ne,
        (L.eval('WowCompanion.drive.n'), cvw(L)[nw:], enabled(L)[ne:]))
    chk("C: the bindings unchanged", binds(L) == ref)

    # ---------------------------------------------------------------- D. a hello in a fight
    L, errs = world(False)
    L.execute('COMBAT = true')
    L.execute('hwTap("ui", 34)')
    L.execute('runTimers(NOW + 3)')
    chk("D: a hello in a fight: driven", L.eval('WowCompanion.driven') is True)
    chk("D: nothing bound in the fight", binds(L) == {}, sorted(binds(L)))
    chk("D: no blocked action in the fight", int(L.eval('#VIOL')) == 0, L.eval('VIOL[1]'))
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
    settle(L)
    b = binds(L)
    chk("D: the fight's end binds the same set", b == ref, {"missing": sorted(set(ref) - set(b)), "extra": sorted(set(b) - set(ref))})

    # ---------------------------------------------------------------- E. the keytest cell 0 (the app's fallback)
    L, errs = world(False)
    n0 = wowstub.nsent(L)
    L.execute('hwTap("keytest", 0)')
    settle(L)
    chk("E: keytest cell 0 is a hello", L.eval('WowCompanion.driven') is True and L.eval('WowCompanion.drive.via') == "keytest")
    ans = docs(L, n0, "padkeytest")
    chk("E: its answer says the keys are bound (after the hello)", any(a.get("on") is True and a.get("bound") is True for a in ans), ans)
    chk("E: the same bindings as a driven session", binds(L) == ref)

    # ---------------------------------------------------------------- G. sparkles before the hello wait for it
    L, errs = world(False)
    L.execute('WowCompanion.mmp.setOpt(4)')
    chk("G: sparkles asked before the hello: nothing written", cvw(L) == [], cvw(L))
    L.execute('WowCompanion.hello("restore")')
    settle(L)
    chk("G: at the hello the sparkle settings are on", "SoftTargetIconGameObject=1" in cvw(L), cvw(L))

    # ---------------------------------------------------------------- H. the give-backs on a plain PC session
    LEFT = r'''
CV.nameplateShowEnemies = "1"; WowCompanionDB.npEnemies = { orig = "0", at = 1 }
CV.nameplateShowFriendlyNPCs = "1"; CV.nameplateNotSelectedAlpha = "0"
WowCompanionDB.npFriends = { orig = { nameplateShowFriendlyNPCs = "0", nameplateNotSelectedAlpha = "1" } }
CV.nameplateShowFriendlyPlayers = "0"; WowCompanionDB.npFriendsOff = { orig = { nameplateShowFriendlyPlayers = "1" } }
WowCompanionSpellsDB.aclOurs = true
'''
    L, errs = world(False, LEFT)
    chk("H: the files load", errs == [], errs)
    L.execute('for _ = 1, 100 do for _, f in ipairs(ALLF) do local u = f.scripts.OnUpdate; if u then pcall(u, f, 0.2) end end; '
              'advance(0.2); runTimers(NOW) end')
    cv = {k: L.eval('CV.%s' % k) for k in ("nameplateShowEnemies", "nameplateShowFriendlyNPCs", "nameplateNotSelectedAlpha",
                                          "nameplateShowFriendlyPlayers", "advancedCombatLogging")}
    chk("H: still idle", L.eval('WowCompanion.driven') is False)
    chk("H: every value of ours left from before is the player's own again",
        cv == {"nameplateShowEnemies": "0", "nameplateShowFriendlyNPCs": "0", "nameplateNotSelectedAlpha": "1",
               "nameplateShowFriendlyPlayers": "1", "advancedCombatLogging": "0"}, cv)
    chk("H: the records are gone", L.eval('WowCompanionDB.npEnemies == nil and WowCompanionDB.npFriends == nil and '
                                          'WowCompanionDB.npFriendsOff == nil and WowCompanionSpellsDB.aclOurs == nil') is True)
    chk("H: no override binding", binds(L) == {}, sorted(binds(L)))
    chk("H: no blocked action, no error", int(L.eval('#VIOL')) == 0 and int(L.eval('#ERRS')) == 0, (L.eval('VIOL[1]'), L.eval('ERRS[1]')))
    # nothing of ours set afterwards (the give-backs only): the player turns friendly players off again, enemy plates off - left so
    w0 = len(cvw(L))
    L.execute('CV.nameplateShowFriendlyPlayers = "1"; for _ = 1, 50 do for _, f in ipairs(ALLF) do local u = f.scripts.OnUpdate; '
              'if u then pcall(u, f, 0.2) end end; advance(0.2) end; fire("PLAYER_LOGOUT")')
    chk("H: after them nothing is written (Off's 0s are not set before the hello; log out has nothing to give back)",
        cvw(L)[w0:] == [], cvw(L)[w0:])
    # a world entry in a fight: the Advanced Combat Logging give-back at the next world entry out of one (every entry, as before m244)
    L, errs = world(False, 'COMBAT = true\nWowCompanionSpellsDB.aclOurs = true')
    chk("H: a login in a fight: Advanced Combat Logging untouched", L.eval('CV.advancedCombatLogging') == "1")
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); fire("PLAYER_ENTERING_WORLD", false, false); runTimers(NOW + 5)')
    chk("H: ... given back at the next world entry (still idle)", L.eval('CV.advancedCombatLogging') == "0"
        and L.eval('WowCompanion.driven') is False, L.eval('CV.advancedCombatLogging'))

    core_world()


def core_world():
    """F. Core.lua's F12 (Safety, Sink and Core under the stubbed game, as tools/test_loading_screens.py)."""
    ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ADDON = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanion')

    def boot():
        L = lupa.LuaRuntime(unpack_returned_tuples=True)
        L.execute(GAME)
        L.execute('WowCompanion.driven = nil; C_Log = { LogMessage = function() return true end }')
        load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
        for n in ('Safety.lua', 'Sink.lua', 'Core.lua'):
            load(open(os.path.join(ADDON, n), encoding='utf-8').read(), '@' + n)('WowCompanion')
        L.execute('WowCompanion.snapshot = function() return false end; fire("PLAYER_LOGIN"); runTimers(NOW + 5)')
        return L

    L = boot()
    chk("F: a plain login: F12 is the player's own", L.eval('BIND["F12"]') is None, L.eval('BIND["F12"]'))
    L.execute('WowCompanion.hello("restore")')
    chk("F: at the hello F12 reloads", L.eval('BIND["F12"]') == "CLICK WowCompanionReloadButton:LeftButton", L.eval('BIND["F12"]'))
    L = boot()
    L.execute('COMBAT = true; WowCompanion.hello("restore")')
    chk("F: a hello in a fight binds nothing", L.eval('BIND["F12"]') is None)
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
    chk("F: ... the fight's end binds F12", L.eval('BIND["F12"]') == "CLICK WowCompanionReloadButton:LeftButton", L.eval('BIND["F12"]'))


run()
print("%d failure(s)" % len(fails))
sys.exit(1 if fails else 0)

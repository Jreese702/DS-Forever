"""Manners' module chooser put away (PadMap m209), off-device: PadMap.lua's OV.mannersWelcome (between its MANNERS-WELCOME-BEGIN /
END markers) and OV.mannersWelcomeTick, run in Lua against a stub of Manners 1.12.6's own shapes (unchanged in 1.15.6, 1.15.14 and 1.15.21).

    python tools/test_manners_welcome.py

The user on test 1545 (2026-11-29): "After updating manners there is a top screen window that is popping up"; "I went in combat and
it went away. I think it happened with a new install". Manners 1.12.5+ (Modules.lua) opens MannersOptions on its Modules page once per
profile a second after the login, through ns.OpenOptions; MannersAPI:ModuleWelcomeOpen() is true while that showing is the chooser's,
and DismissModuleWelcome() is its own Done. Checked: the chooser's window is closed out of combat (Manners' Dismiss, then Hide), never
in a fight (it waits for the fight's end), never a window the player opened, never a protected frame, at most once per session, and
nothing of MannersDB written by us. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

import lupa

HERE = os.path.dirname(os.path.abspath(__file__))
PADMAP = os.path.join(HERE, '..', 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons', 'WowCompanionSpells', 'PadMap.lua')
SRC = open(PADMAP, encoding='utf-8').read()
fails = 0


def check(ok, name, got=''):
    global fails
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if not ok:
        fails += 1


m = re.search(r'-- MANNERS-WELCOME-BEGIN.*?\n(.*?)-- MANNERS-WELCOME-END\n(.*?)\nif type\(C_Timer\)', SRC, re.S)
check(m is not None, 'PadMap.lua has the MANNERS-WELCOME markers and the tick after them')
if m is None:
    sys.exit(1)
PURE, TICK = m.group(1), m.group(2)


def fresh():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute('''
        OV = {}; FIGHT = false; LATER = {}
        local function inCombat() return FIGHT end
        _G.inCombatStub = inCombat
        C_Timer = { After = function(_, fn) LATER[#LATER + 1] = fn end }
        function RUNLATER() local l = LATER; LATER = {}; for _, fn in ipairs(l) do fn() end end
        -- Manners 1.12.6's shapes (1.15.6: the same, Modules.lua:726-737): the profile with its marker, the API's welcome flag, its Dismiss
        MannersDB = { profile = {} }
        WELCOME, PRESENTED, DISMISSED = false, false, 0
        MannersAPI = {}
        function MannersAPI:ModuleWelcomeOpen() return WELCOME end
        function MannersAPI:DismissModuleWelcome()
            if not PRESENTED then return false end
            WELCOME = false; DISMISSED = DISMISSED + 1; MannersDB.profile.moduleWelcome1125 = true; return true
        end
        -- the options window (Options/Window/Window.lua UI.Build: a plain frame), its OnShow hooks run at Show
        MannersOptions = { shown = false, hides = 0, prot = false, hooks = {} }
        function MannersOptions:IsShown() return self.shown end
        function MannersOptions:IsProtected() return self.prot end
        function MannersOptions:Hide() self.shown = false; self.hides = self.hides + 1 end
        function MannersOptions:HookScript(k, fn) self.hooks[k] = self.hooks[k] or {}; table.insert(self.hooks[k], fn) end
        function MannersOptions:Show() self.shown = true; for _, fn in ipairs(self.hooks.OnShow or {}) do fn(self) end end
        -- Manners' Attempt (Modules.lua:715-734): the flag up, the window opened, THEN marked presented and its marker written
        function CHOOSER()
            WELCOME = true
            MannersOptions:Show()
            PRESENTED = true
            MannersDB.profile.moduleWelcome1125 = true
        end
        function PLAYER_OPENS() MannersOptions:Show() end
    ''')
    L.execute(PURE.replace('inCombat()', '_G.inCombatStub()'))
    L.execute('local inCombat = _G.inCombatStub\n' + TICK)
    return L, L.globals()


# 1. the chooser after the login, out of combat: put away the next frame, by Manners' own Dismiss then Hide
L, G = fresh()
G.OV.mannersWelcomeTick()                    # the 1 s tick before Manners opened anything: hooks the window, closes nothing
L.execute('CHOOSER()')
check(G.MannersOptions.shown is True, 'the chooser just shown: still up inside its own open (Manners marks it presented after)')
L.execute('RUNLATER()')
check(G.MannersOptions.shown is False and G.MannersOptions.hides == 1, 'the next frame: the chooser\'s window put away',
      '%s %s' % (G.MannersOptions.shown, G.MannersOptions.hides))
check(G.DISMISSED == 1 and G.WELCOME is False, 'closed through Manners\' own DismissModuleWelcome (its Done)', G.DISMISSED)
sv = L.eval('(function() local n = 0; for _ in pairs(MannersDB.profile) do n = n + 1 end; return n end)()')
check(sv == 1, 'MannersDB: only Manners\' own marker, which Manners itself wrote at the showing', sv)

# 2. the player opens Manners later the same session: left alone
L.execute('PLAYER_OPENS()')
L.execute('RUNLATER()')
G.OV.mannersWelcomeTick()
check(G.MannersOptions.shown is True and G.MannersOptions.hides == 1, 'a window the player opened later: never closed')

# 3. in a fight: nothing; the fight over, the next tick puts it away
L, G = fresh()
G.OV.mannersWelcomeTick()
L.execute('FIGHT = true; CHOOSER(); RUNLATER()')
G.OV.mannersWelcomeTick()
check(G.MannersOptions.shown is True and G.MannersOptions.hides == 0 and G.DISMISSED == 0, 'in a fight: never touched')
L.execute('FIGHT = false')
G.OV.mannersWelcomeTick()
check(G.MannersOptions.shown is False and G.DISMISSED == 1, 'the fight over: put away at the next tick')

# 4. the welcome flag down (the player's own /manners at the login): never closed
L, G = fresh()
G.OV.mannersWelcomeTick()
L.execute('PLAYER_OPENS(); RUNLATER()')
G.OV.mannersWelcomeTick()
check(G.MannersOptions.shown is True and G.MannersOptions.hides == 0, 'no chooser (the player\'s own opening): never closed')

# 5. a protected window (never, but if a later Manners made it secure): never touched
L, G = fresh()
L.execute('MannersOptions.prot = true')
G.OV.mannersWelcomeTick()
L.execute('CHOOSER(); RUNLATER()')
G.OV.mannersWelcomeTick()
check(G.MannersOptions.shown is True and G.MannersOptions.hides == 0, 'a protected window: never touched')

# 6. no Manners: nothing runs, nothing breaks
L, G = fresh()
L.execute('MannersAPI = nil; MannersOptions = nil')
ok = True
try:
    G.OV.mannersWelcomeTick()
except Exception:  # noqa: BLE001
    ok = False
check(ok, 'no Manners installed: the tick does nothing')
check(G.OV.mannersWelcome(None, None, False) is False, 'the pure check without Manners: false')

print('failed: %d' % fails)
sys.exit(1 if fails else 0)

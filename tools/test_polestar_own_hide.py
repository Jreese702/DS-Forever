"""POLESTAR'S OWN HIDE (WowCompanionHub/Hub.lua hub92), off-device: Hub.lua under the hud-switches stub with a Polestar 0.4.3.1 shape.

The user, 2026-12-02: "those same polestar pop ups come back for like half a second when killing a quest objectives. is there a way
for us to just disable that setting or something instead of fighting with hiding it?"; the pick: "Use Polestar's own Hide".
Polestar 0.4.3.1's own hide (Core/Init.lua:480-600): Polestar.SetHidden(on) / Polestar.Hidden(), per character in
PolestarCharDB.hidden, POLESTAR_HIDDEN(on) on its message bus (Polestar.On). Checks:

  A  on, then off: SetHidden(true) once, our record (WowCompanionDB.psOwnHide[name-realm] = true), Off hands it back and forgets it;
     the alpha code still runs as the backup (a target row made later is at 0)
  B  the player had hidden Polestar already: never recorded, never called, Off leaves it hidden
  C  the player shows Polestar while the switch is on (its minimap button): no fight - the record says "no", no SetHidden(true) again
     (ticks, a reload's restore tap), the alpha backup still hides the frames; an explicit Off forgets "no" and the next On hides again
  D  a fight: the On waits (no Polestar call, the alpha code covers), PLAYER_REGEN_ENABLED does it; an Off in a fight waits too
  E  an older Polestar (0.2.5: no SetHidden): the alpha code alone, no record, no error
  F  reset: /wcui reset and the app's Reset (WC.dsfReset Layouts / Everything) hand back our hide; Settings (code 0) does not;
     Everything for every character forgets every "no"
  G  logout: our hide handed back before Polestar's file is written (a fight: kept, and the next login hands it back); the player's
     own hide is never touched
  H  the reads: WowCompanion/Map.lua's Polestar tab never asks GuideShown or a target row; no CVar / binding / macro in hub92

Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_compass as tc  # noqa: E402
from test_hud_switches import STUB, HUB  # noqa: E402

ADDONS = os.path.join(os.path.dirname(HUB), "..")
MAP = os.path.join(ADDONS, "WowCompanion", "Map.lua")

WORLD = r"""
    MADE = {}; TICKERS = {}; FIGHT = false; KEY = "Me-Realm"
    function InCombatLockdown() return FIGHT end
    local base = CreateFrame
    function CreateFrame(kind, name, parent)
        local f = base(); f.alpha = 1; f.kind = kind; f.parent = parent; f.hooks = {}; f.kids = {}; f.name = name; MADE[#MADE + 1] = f
        if name then _G[name] = f end
        if type(parent) == "table" and parent.kids then table.insert(parent.kids, f) end
        return f
    end
    function Frame:GetParent() return self.parent end
    function Frame:GetObjectType() return rawget(self, "kind") or "Frame" end
    function Frame:IsProtected() return rawget(self, "prot") == true end
    function Frame:GetChildren() return (table.unpack or unpack)(self.kids or {}) end
    function Frame:HookScript(k, fn) self.hooks[k] = self.hooks[k] or {}; table.insert(self.hooks[k], fn) end
    function hooksecurefunc(t, k, fn)
        if type(t) == "string" then return end
        local orig = t[k]
        rawset(t, k, function(...) local r = orig(...); fn(...); return r end)
    end
    C_Timer = { After = function() end, NewTicker = function(s, fn) if not TICKERS[s] then TICKERS[s] = fn end end }
    UIParent = setmetatable({ hooks = {}, kids = {} }, Frame)
    WowCompanion.charKey = function() return KEY end
    RESETS = {}
    WowCompanion.dsfReset = function(col) RESETS[#RESETS + 1] = col end        -- PadMap m175's (its stores; the hook is Hub's)
    -- Polestar 0.4.3.1's shapes: the target row (QoL/Buttons.lua newRow :2986, a secure button on UIParent) and the guide window
    ROW = CreateFrame("Button", "PolestarTargetRow1", UIParent); ROW.prot = true
    GF = CreateFrame("Frame", "PolestarGuideFrame", UIParent)
    function FIRE(ev) for i = 1, #MADE do local f = MADE[i]; if rawget(f, "OnEvent") then pcall(f.OnEvent, f, ev) end end end
"""

# Polestar 0.4.3.1's own hide (Core/Init.lua:508-573), its bus (ns.On / ns.Fire :730 / :759); OURS = the calls not made by the player
POLESTAR = r"""
    PolestarCharDB = PolestarCharDB or {}
    OURS, PLAYER = {}, false
    local hidden, keep = PolestarCharDB.hidden == true, false
    local listeners = {}
    Polestar = {
        Hidden = function() return hidden end,
        HideKeepsArrow = function() return keep end,
        On = function(msg, fn) listeners[msg] = listeners[msg] or {}; table.insert(listeners[msg], fn); return {} end,
        SetHidden = function(on)
            on = on and true or false
            if not PLAYER then OURS[#OURS + 1] = on end
            if on == hidden then return end
            hidden = on
            PolestarCharDB.hidden = on or nil
            for _, fn in ipairs(listeners.POLESTAR_HIDDEN or {}) do fn(on) end
        end,
    }
    -- the player's minimap button / addon compartment / /polestar hide: Polestar's own call, not ours
    function PLAYER_SET(on) PLAYER = true; Polestar.SetHidden(on); PLAYER = false end
"""


def boot(pre="", polestar=True):
    L = tc.lupa.LuaRuntime()
    L.execute(STUB + WORLD + pre + (POLESTAR if polestar else ""))
    L.execute(open(HUB, encoding="utf-8").read().replace("local ADDON = ...", "local ADDON = 'WowCompanionHub'", 1))
    G = L.globals()
    L.execute('FIRE("PLAYER_LOGIN")')
    return L, G


def main():
    fails = []

    def chk(name, ok):
        print(("PASS " if ok else "FAIL ") + name)
        if not ok:
            fails.append(name)

    def rec(L):
        return L.eval("WowCompanionDB and WowCompanionDB.psOwnHide and WowCompanionDB.psOwnHide[KEY]")

    def ours(L):
        return [L.eval("OURS[%d]" % i) for i in range(1, int(L.eval("#OURS")) + 1)]

    hub_src = open(HUB, encoding="utf-8").read()
    chk("the tag: Hub hub93, hub92's note kept (hub91's too)", re.search(r'local HV = "hub100"', hub_src) is not None
        and "hub92 POLESTAR'S OWN HIDE" in hub_src and "hub91 THE OPEN WORLD / CITY PRESETS" in hub_src)

    # A ON, THEN OFF
    L, G = boot()
    SW, sw, q, tick = G.WowCompanion.hub.SW, G.ROWS.uisw, G.TICKERS[0.25], G.TICKERS[1]
    chk("A0. the app's Reset hooked at login (WC.dsfReset)", G.WowCompanion.hub.ps.own.resetHooked is True)
    sw(None, SW.PS_HIDE)
    chk("A1. on: Polestar.SetHidden(true) once (%s), Polestar hidden, saved in ITS file (%s)" % (ours(L), G.PolestarCharDB.hidden),
        ours(L) == [True] and G.Polestar.Hidden() is True and G.PolestarCharDB.hidden is True)
    chk("A2. on: our record says we hid it (%s)" % rec(L), rec(L) is True)
    tick(); tick(); q()
    chk("A3. the 1 s looks call nothing more (%s)" % ours(L), ours(L) == [True])
    L.execute('ROW2 = CreateFrame("Button", "PolestarTargetRow2", UIParent); ROW2.prot = true; ROW2:SetAlpha(1)')
    q()
    chk("A4. the alpha backup still runs: a row made later at 0 (%s), the guide window at 0 (%s)" % (G.ROW2.alpha, G.GF.alpha),
        G.ROW2.alpha == 0 and G.GF.alpha == 0)
    sw(None, SW.PS_SHOW)
    chk("A5. off: handed back - SetHidden(false) (%s), shown, Polestar's file clean (%s), our record gone (%s)"
        % (ours(L), G.PolestarCharDB.hidden, rec(L)),
        ours(L) == [True, False] and G.Polestar.Hidden() is False and G.PolestarCharDB.hidden is None and rec(L) is None)
    chk("A6. off: the frames' alpha back (%s, %s)" % (G.ROW2.alpha, G.GF.alpha), G.ROW2.alpha == 1 and G.GF.alpha == 1)
    chk("A7. our saved table left empty-free (%s)" % L.eval("WowCompanionDB and WowCompanionDB.psOwnHide"),
        L.eval("WowCompanionDB == nil or WowCompanionDB.psOwnHide == nil"))

    # B THE PLAYER HAD HIDDEN POLESTAR ALREADY
    L, G = boot(pre="PolestarCharDB = { hidden = true }")
    SW, sw, tick = G.WowCompanion.hub.SW, G.ROWS.uisw, G.TICKERS[1]
    sw(None, SW.PS_HIDE); tick()
    chk("B1. already hidden by the player: no call of ours (%s), no record (%s)" % (ours(L), rec(L)), ours(L) == [] and rec(L) is None)
    sw(None, SW.PS_SHOW); tick()
    chk("B2. off: the player's hide stays (%s, file %s), no call (%s)" % (G.Polestar.Hidden(), G.PolestarCharDB.hidden, ours(L)),
        G.Polestar.Hidden() is True and G.PolestarCharDB.hidden is True and ours(L) == [])

    # C THE PLAYER SHOWS POLESTAR WHILE THE SWITCH IS ON
    L, G = boot()
    SW, sw, q, tick = G.WowCompanion.hub.SW, G.ROWS.uisw, G.TICKERS[0.25], G.TICKERS[1]
    sw(None, SW.PS_HIDE)
    L.execute("PLAYER_SET(false)")
    chk("C1. the player shows it: the record says \"no\" (%s)" % rec(L), rec(L) == "no")
    tick(); tick(); sw(None, SW.PS_HIDE); tick()
    chk("C2. no fight: not hidden again by the ticks or a repeated tap (%s, %s)" % (ours(L), G.Polestar.Hidden()),
        ours(L) == [True] and G.Polestar.Hidden() is False)
    L.execute("ROW:SetAlpha(1)")
    q()
    chk("C3. the alpha backup does the job as before (row %s)" % G.ROW.alpha, G.ROW.alpha == 0)
    # a reload: the record is saved; the app's restore tap brings our switch back on - still no Polestar call
    db = L.eval("WowCompanionDB")
    L2, G2 = boot(pre="WowCompanionDB = { psOwnHide = { ['Me-Realm'] = 'no' } }")
    G2.ROWS.uisw(None, G2.WowCompanion.hub.SW.PS_HIDE); G2.TICKERS[1]()
    chk("C4. after a reload the player's word holds (%s, %s)" % (ours(L2), G2.Polestar.Hidden()),
        db is not None and ours(L2) == [] and G2.Polestar.Hidden() is False)
    G2.TICKERS[1]()
    chk("C5. the reload's ticks before any tap keep \"no\" (%s)" % rec(L2), rec(L2) == "no")
    sw(None, SW.PS_SHOW)
    chk("C6. an explicit Off forgets \"no\" (%s), no call (%s)" % (rec(L), ours(L)), rec(L) is None and ours(L) == [True])
    sw(None, SW.PS_HIDE)
    chk("C7. the next On uses Polestar's own hide again (%s, %s)" % (ours(L), rec(L)), ours(L) == [True, True] and rec(L) is True)
    # the player hides it themselves while ours holds, then shows it: theirs either way
    L.execute("PLAYER_SET(false)")
    L.execute("PLAYER_SET(true)")
    sw(None, SW.PS_SHOW)
    chk("C8. the player's own hide after showing it stays at Off (%s)" % G.Polestar.Hidden(), G.Polestar.Hidden() is True and ours(L) == [True, True])

    # D A FIGHT
    L, G = boot()
    SW, sw, q, tick = G.WowCompanion.hub.SW, G.ROWS.uisw, G.TICKERS[0.25], G.TICKERS[1]
    L.execute("FIGHT = true")
    sw(None, SW.PS_HIDE); tick(); q()
    chk("D1. on in a fight: no Polestar call (%s), the alpha code covers (row %s, window %s)" % (ours(L), G.ROW.alpha, G.GF.alpha),
        ours(L) == [] and G.ROW.alpha == 0 and G.GF.alpha == 0 and G.WowCompanion.hub.ps.own.q is True)
    L.execute('FIGHT = false; FIRE("PLAYER_REGEN_ENABLED")')
    chk("D2. the fight's end: Polestar's own hide (%s), recorded (%s)" % (ours(L), rec(L)), ours(L) == [True] and rec(L) is True)
    L.execute("FIGHT = true")
    sw(None, SW.PS_SHOW); tick()
    chk("D3. off in a fight: Polestar's hide waits (%s, still hidden %s), the frames' alpha back at once (%s)"
        % (ours(L), G.Polestar.Hidden(), G.GF.alpha), ours(L) == [True] and G.Polestar.Hidden() is True and G.GF.alpha == 1)
    L.execute("FIGHT = false")
    tick()
    chk("D4. after the fight (the 1 s look): handed back (%s, %s)" % (ours(L), rec(L)),
        ours(L) == [True, False] and G.Polestar.Hidden() is False and rec(L) is None)

    # E AN OLDER POLESTAR WITH NO SetHidden (0.2.5)
    L, G = boot(pre="Polestar = { Engine = {} }", polestar=False)
    SW, sw, q, tick = G.WowCompanion.hub.SW, G.ROWS.uisw, G.TICKERS[0.25], G.TICKERS[1]
    ok = True
    try:
        sw(None, SW.PS_HIDE); tick(); q()
        L.execute('FIRE("PLAYER_REGEN_ENABLED"); FIRE("PLAYER_LOGOUT")')
    except Exception as e:  # noqa: BLE001
        ok = False
        print(e)
    chk("E1. Polestar 0.2.5: no error, the alpha code alone (row %s, window %s), no record (%s)" % (G.ROW.alpha, G.GF.alpha, rec(L)),
        ok and G.ROW.alpha == 0 and G.GF.alpha == 0 and rec(L) is None)
    sw(None, SW.PS_SHOW)
    chk("E2. Polestar 0.2.5: off gives the alpha back (%s)" % G.GF.alpha, G.GF.alpha == 1)

    # F RESET
    L, G = boot()
    SW, sw = G.WowCompanion.hub.SW, G.ROWS.uisw
    sw(None, SW.PS_HIDE)
    G.SlashCmdList.WCUI("reset")
    chk("F1. /wcui reset: our switch off and Polestar's hide handed back (%s, %s, %s)" % (G.WowCompanion.hub.ps.hidden, ours(L), rec(L)),
        G.WowCompanion.hub.ps.hidden is False and ours(L) == [True, False] and G.Polestar.Hidden() is False and rec(L) is None)
    sw(None, SW.PS_HIDE)
    G.WowCompanion.dsfReset(20)                                   # Settings: not the switches
    chk("F2. the app's Reset > Settings leaves the switch (%s)" % G.Polestar.Hidden(), G.Polestar.Hidden() is True and rec(L) is True)
    G.WowCompanion.dsfReset(21)                                   # Layouts, this character
    chk("F3. the app's Reset > Layouts hands it back (%s, %s), PadMap's own reset still ran (%s)"
        % (ours(L), rec(L), [G.RESETS[i] for i in range(1, len(G.RESETS) + 1)]),
        G.Polestar.Hidden() is False and rec(L) is None and list(G.RESETS.values()) == [20, 21])
    sw(None, SW.PS_HIDE)
    L.execute("FIGHT = true")
    G.WowCompanion.dsfReset(23)                                   # refused by PadMap in a fight: nothing of ours either
    chk("F4. a Reset in a fight (refused) changes nothing (%s)" % G.Polestar.Hidden(), G.Polestar.Hidden() is True and rec(L) is True)
    L.execute("FIGHT = false; WowCompanionDB.psOwnHide['Alt-Realm'] = 'no'; WowCompanionDB.psOwnHide['Other-Realm'] = true")
    G.WowCompanion.dsfReset(27)                                   # Everything, every character
    chk("F5. Everything for every character: ours handed back, every \"no\" forgotten, another character's hide kept for its login "
        "(%s)" % L.eval("WowCompanionDB.psOwnHide and WowCompanionDB.psOwnHide['Other-Realm']"),
        G.Polestar.Hidden() is False and rec(L) is None and L.eval("WowCompanionDB.psOwnHide['Alt-Realm']") is None
        and L.eval("WowCompanionDB.psOwnHide['Other-Realm']") is True)

    # G LOGOUT
    L, G = boot()
    SW, sw = G.WowCompanion.hub.SW, G.ROWS.uisw
    sw(None, SW.PS_HIDE)
    L.execute('FIRE("PLAYER_LOGOUT")')
    chk("G1. logout: our hide handed back before Polestar's file is written (%s, file %s, record %s)"
        % (ours(L), G.PolestarCharDB.hidden, rec(L)), ours(L) == [True, False] and G.PolestarCharDB.hidden is None and rec(L) is None)
    L, G = boot()
    G.ROWS.uisw(None, G.WowCompanion.hub.SW.PS_HIDE)
    L.execute('FIGHT = true; FIRE("PLAYER_LOGOUT")')
    chk("G2. logout in a fight: kept (%s, record %s)" % (G.PolestarCharDB.hidden, rec(L)), G.PolestarCharDB.hidden is True and rec(L) is True)
    # the next login (no tap yet: WoW on the PC without the app): handed back by the first 1 s look
    L2, G2 = boot(pre="PolestarCharDB = { hidden = true }; WowCompanionDB = { psOwnHide = { ['Me-Realm'] = true } }")
    G2.TICKERS[1]()
    chk("G3. the next login hands it back (%s, %s, record %s)" % (ours(L2), G2.Polestar.Hidden(), rec(L2)),
        ours(L2) == [False] and G2.Polestar.Hidden() is False and rec(L2) is None)
    L3, G3 = boot(pre="PolestarCharDB = { hidden = true }")
    G3.ROWS.uisw(None, G3.WowCompanion.hub.SW.PS_HIDE)
    L3.execute('FIRE("PLAYER_LOGOUT")')
    chk("G4. logout: the player's own hide never touched (%s, %s)" % (ours(L3), G3.PolestarCharDB.hidden),
        ours(L3) == [] and G3.PolestarCharDB.hidden is True)

    # H THE READS, NO GAME SETTING
    msrc = open(MAP, encoding="utf-8").read()
    chk("H1. Map.lua's Polestar reads never ask GuideShown, Hidden or a target row",
        not re.search(r"GuideShown|TargetRow|PolestarUIParent|\.Hidden\(", msrc))
    blk = hub_src.split("-- hub92 POLESTAR'S OWN HIDE (the user", 1)[-1].split("local function hmCheck()", 1)[0]
    chk("H2. hub92 writes no CVar, binding or macro", "function hub.psOwnSync" in blk and not re.search(r"SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro", blk))
    print("failed: %d" % len(fails))
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()

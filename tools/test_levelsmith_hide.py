"""LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN (WowCompanionHub/Hub.lua hub98; feat/levelsmith-hide), off-device: the REAL Hub.lua under
test_polestar_own_hide's world (the hud-switches stub, Polestar 0.4.3.1's shapes) with LevelSmith 1.13.0's shapes: its panel
(LevelSmithFrame, its own OnShow fade), the welcome card (LevelSmithWelcome, whose OnHide writes welcomed / newsSeen into LevelSmithDB),
the trainer arrow (LevelSmithArrow, made at the first /ls go), the windows its commands open (LevelSmithOptionsFrame, LevelSmithShopFrame),
its public API (LevelSmithAPI: RegisterCallback, WindowOpen, Refresh) and a refresh shaped like its DoRefresh (panel shown while a
profession window is open, then the welcome once, then the callbacks).

The user, 2026-12-10, after test 1644: "Level smith opens a window on the top screen. it should not do that it should be hidden and
integrated into a tab on the bottom screen." The pick: "Hide it + a Guide tab".

  0  the tag: Hub hub98, its note; hub97's note kept
  A  the panel: a refresh with a profession window open shows it and it is hidden in the same call (LevelSmith's own OnShow still ran);
     LevelSmith's refresh callback (the bridge's lsguide) still runs
  B  the welcome card: hidden, and LevelSmithDB's welcomed / newsSeen exactly as before (nothing counted as seen)
  C  the bridge is told no window is open (LevelSmithAPI.WindowOpen -> false): Polestar is not stepped aside (its window at alpha 1, the
     player's switch untouched)
  D  the arrow: /ls go makes and shows it, hidden at once (the slash hook); made by a key binding in a fresh session: hidden too
  E  the windows the player opens with LevelSmith's commands (/ls advice, /ls shop) stay shown
  F  LevelSmith loaded after the Hub: ADDON_LOADED hooks it; an arrow shown by another path is hidden by the look (hub.ls.tick)
  G  off (hub.ls.set(false)): WindowOpen is LevelSmith's own again, a refresh shows the panel and it stays
  H  without LevelSmith: nothing happens, no error
  I  leave no trace: the block writes no CVar, binding or macro and nothing of ours is saved

Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_polestar_own_hide as po  # noqa: E402

# LevelSmith 1.13.0's shapes (UI.lua:16 / :939, Welcome.lua:9 / :77, Nav.lua:70, Options.lua:17, Shop.lua:12, Main.lua:48-99 / :611)
LEVELSMITH = r"""
    -- the string form of hooksecurefunc (a global function), as the game has it
    local hsf = hooksecurefunc
    function hooksecurefunc(t, k, fn)
        if type(t) == "string" then
            local orig = _G[t]
            if type(orig) ~= "function" then return end
            _G[t] = function(...) local r = orig(...); k(...); return r end
            return
        end
        return hsf(t, k, fn)
    end
    local M = {}
    M.__index = M
    function M:Show() if self.shown then return end; self.shown = true; self.shows = self.shows + 1
        if self.scripts.OnShow then self.scripts.OnShow(self) end
        for _, fn in ipairs(self.hooks.OnShow or {}) do fn(self) end end
    function M:Hide() if not self.shown then return end; self.shown = false
        if self.scripts.OnHide then self.scripts.OnHide(self) end
        for _, fn in ipairs(self.hooks.OnHide or {}) do fn(self) end end
    function M:IsShown() return self.shown end
    function M:HookScript(k, fn) self.hooks[k] = self.hooks[k] or {}; table.insert(self.hooks[k], fn) end
    function M:SetScript(k, fn) self.scripts[k] = fn end
    function M:SetAlpha(a) self.alpha = a end
    function M:GetAlpha() return self.alpha end
    function LSMK(name) local f = setmetatable({ shown = false, shows = 0, hooks = {}, scripts = {}, alpha = 1, name = name }, M); _G[name] = f; return f end
    function LOAD_LS()
        LevelSmithDB = LevelSmithDB or { newsSeen = "1.12.0" }
        PANEL = LSMK("LevelSmithFrame"); PANEL:SetScript("OnShow", function(self) self.alpha = 0; self.faded = true end)
        WEL = LSMK("LevelSmithWelcome")
        WEL:SetScript("OnHide", function() LevelSmithDB.welcomed = "1.13.0"; LevelSmithDB.newsSeen = "1.13.0" end)
        OPTS = LSMK("LevelSmithOptionsFrame"); SHOP = LSMK("LevelSmithShopFrame")
        OPEN, CBS, CALLED, REFRESHES = true, {}, 0, 0
        LevelSmithAPI = { version = 4, RegisterCallback = function(fn) CBS[#CBS + 1] = fn end,
                          WindowOpen = function() return OPEN end, Refresh = function() REFRESH() end, GetState = function() return {} end }
        LS_OWN_WO = LevelSmithAPI.WindowOpen
        SlashCmdList.LEVELSMITH = function(msg)
            if msg == "go" then if not rawget(_G, "LevelSmithArrow") then LSMK("LevelSmithArrow") end; LevelSmithArrow:Show()
            elseif msg == "advice" then OPTS:Show() elseif msg == "shop" then SHOP:Show() end
        end
        function LevelSmith_Binding(what) if what == "go" then SlashCmdList.LEVELSMITH("go") end end
        -- the bridge's StepAside (LevelSmith_DSForever/Bridge.lua:105-123): Polestar hidden while a window is open
        BRIDGE = { on = false, seen = {} }
        LevelSmithAPI.RegisterCallback(function()
            CALLED = CALLED + 1
            local open = LevelSmithAPI.WindowOpen() and true or false
            BRIDGE.seen[#BRIDGE.seen + 1] = open
            if open and not BRIDGE.on then BRIDGE.on = true; WowCompanion.hub.psSet(true)
            elseif not open and BRIDGE.on then BRIDGE.on = false; WowCompanion.hub.psSet(false) end
        end)
    end
    -- LevelSmith's DoRefresh, its shape: the panel while a window is open, the welcome after it, the callbacks
    function REFRESH()
        REFRESHES = REFRESHES + 1
        if OPEN then
            PANEL:Show()
            if not LevelSmithDB.welcomed or LevelSmithDB.newsSeen ~= "1.13.0" then if not WEL:IsShown() then WEL:Show() end end
        else PANEL:Hide() end
        for _, fn in ipairs(CBS) do fn({}) end
    end
"""


def main():
    fails = []

    def chk(name, ok):
        print(("PASS " if ok else "FAIL ") + name)
        if not ok:
            fails.append(name)

    hub_src = open(po.HUB, encoding="utf-8").read()
    block = hub_src.rsplit("-- hub98 LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN", 1)[-1].split("\nlocal function hmCheck()", 1)[0]
    chk("0. the tag: Hub hub99 now (hub98 made this), its note, hub97's kept", re.search(r'local HV = "hub100"', hub_src) is not None
        and "-- hub98 LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN" in hub_src and "hub97 A GUIDE ADD-ON STEPS POLESTAR ASIDE" in hub_src)

    # A THE PANEL (LevelSmith loaded before the Hub)
    L, G = po.boot(pre=LEVELSMITH + "LOAD_LS()")
    chk("A0. hooked at load: the panel and the welcome card", G.WowCompanion.hub.ls.hooked["LevelSmithFrame"] is True
        and G.WowCompanion.hub.ls.hooked["LevelSmithWelcome"] is True)
    L.execute("REFRESH()")
    chk("A1. a refresh with a window open: the panel shown and hidden in the same call (%s, shows %s)" % (G.PANEL.shown, G.PANEL.shows),
        G.PANEL.shown is False and G.PANEL.shows == 1)
    chk("A2. LevelSmith's own OnShow still ran (its fade)", G.PANEL.faded is True)
    chk("A3. its refresh callbacks still run (the bridge's lsguide): %s" % G.CALLED, G.CALLED >= 1)

    # B THE WELCOME CARD
    chk("B1. the welcome card hidden (%s)" % G.WEL.shown, G.WEL.shown is False and G.WEL.shows >= 1)
    chk("B2. LevelSmithDB as before: welcomed %s, newsSeen %s" % (G.LevelSmithDB.welcomed, G.LevelSmithDB.newsSeen),
        G.LevelSmithDB.welcomed is None and G.LevelSmithDB.newsSeen == "1.12.0")
    L.execute("REFRESH(); REFRESH()")
    chk("B3. every refresh: hidden again, still not counted as seen", G.WEL.shown is False and G.LevelSmithDB.welcomed is None
        and G.LevelSmithDB.newsSeen == "1.12.0" and G.PANEL.shown is False)

    # C THE BRIDGE AND POLESTAR
    chk("C1. the bridge is told no window is open (%s)" % [G.BRIDGE.seen[i] for i in range(1, len(G.BRIDGE.seen) + 1)],
        all(G.BRIDGE.seen[i] is False for i in range(1, len(G.BRIDGE.seen) + 1)) and len(G.BRIDGE.seen) >= 1)
    chk("C2. Polestar not stepped aside: its window at %s, the player's switch %s, its own hide never called (%s)"
        % (G.GF.alpha, G.WowCompanion.hub.ps.hidden, int(L.eval("#OURS"))),
        G.GF.alpha == 1 and G.WowCompanion.hub.ps.hidden is None and int(L.eval("#OURS")) == 0)

    # D THE ARROW
    L.execute('SlashCmdList.LEVELSMITH("go")')
    chk("D1. /ls go: the arrow made, shown and hidden at once (%s, shows %s)" % (G.LevelSmithArrow.shown, G.LevelSmithArrow.shows),
        G.LevelSmithArrow.shown is False and G.LevelSmithArrow.shows == 1 and G.WowCompanion.hub.ls.hooked["LevelSmithArrow"] is True)
    L.execute('SlashCmdList.LEVELSMITH("go")')
    chk("D2. again: its OnShow hook hides it", G.LevelSmithArrow.shown is False and G.LevelSmithArrow.shows == 2)
    L2, G2 = po.boot(pre=LEVELSMITH + "LOAD_LS()")
    L2.execute('LevelSmith_Binding("go")')
    chk("D3. a fresh session, the arrow made by a key binding: hidden (%s)" % G2.LevelSmithArrow.shown, G2.LevelSmithArrow.shown is False)

    # E THE PLAYER'S OWN WINDOWS
    L.execute('SlashCmdList.LEVELSMITH("advice"); SlashCmdList.LEVELSMITH("shop")')
    chk("E. /ls advice and /ls shop: shown and left alone (%s, %s)" % (G.OPTS.shown, G.SHOP.shown), G.OPTS.shown is True and G.SHOP.shown is True)

    # F LEVELSMITH LOADED AFTER THE HUB
    L3, G3 = po.boot(pre=LEVELSMITH)
    chk("F0. no LevelSmith yet: nothing hooked", not any(G3.WowCompanion.hub.ls.hooked[n] for n in
                                                          ("LevelSmithFrame", "LevelSmithWelcome", "LevelSmithArrow")))
    L3.execute('LOAD_LS(); FIRE("ADDON_LOADED")')
    L3.execute("REFRESH()")
    chk("F1. ADDON_LOADED: hooked, the panel hidden (%s), the bridge told no window (%s)" % (G3.PANEL.shown, G3.BRIDGE.seen[1]),
        G3.PANEL.shown is False and G3.BRIDGE.seen[1] is False)
    L3.execute('LSMK("LevelSmithArrow"); LevelSmithArrow:Show()')
    G3.WowCompanion.hub.ls.tick()
    chk("F2. an arrow shown by another path: the look hides it (%s)" % G3.LevelSmithArrow.shown, G3.LevelSmithArrow.shown is False)
    L3.execute("LevelSmithArrow:Show()")
    chk("F3. ... and hooks it: the next show is hidden at once", G3.LevelSmithArrow.shown is False)

    # G OFF
    G.WowCompanion.hub.ls.set(False)
    chk("G1. off: WindowOpen is LevelSmith's own again", L.eval("LevelSmithAPI.WindowOpen == LS_OWN_WO") is True)
    chk("G2. off: LevelSmith's refresh shows the panel and it stays (%s)" % G.PANEL.shown, G.PANEL.shown is True)
    G.WowCompanion.hub.ls.set(True)
    chk("G3. on again: hidden at once, WindowOpen wrapped again", G.PANEL.shown is False
        and L.eval("LevelSmithAPI.WindowOpen ~= LS_OWN_WO") is True and L.eval("LevelSmithAPI.WindowOpen()") is False)

    # H WITHOUT LEVELSMITH
    ok = True
    try:
        L4, G4 = po.boot()
        G4.WowCompanion.hub.ls.tick()
        L4.execute('FIRE("ADDON_LOADED")')
    except Exception as e:  # noqa: BLE001
        ok = False
        print(e)
    chk("H. without LevelSmith: no error, nothing hooked", ok and not any(G4.WowCompanion.hub.ls.hooked[n] for n in
                                                                          ("LevelSmithFrame", "LevelSmithWelcome", "LevelSmithArrow")))

    # I LEAVE NO TRACE
    chk("I1. no CVar, binding or macro written by the block", re.search(r"SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro", block) is None)
    chk("I2. nothing of ours saved (no WowCompanionDB in the block)", "WowCompanionDB" not in block)

    print("%d failed" % len(fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
